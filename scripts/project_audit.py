"""Deterministic, cross-platform QA report. No secrets, network or production writes."""
import argparse,datetime,json,os,subprocess,sys,tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]

def main(record=False):
    checks=[]
    def add(name,status,detail):checks.append(dict(name=name,status=status,detail=detail))
    board=json.loads((ROOT/'docs/project-board.json').read_text(encoding='utf-8'))
    items=board['outstanding']+board['recommendations'];ids=[x['id'] for x in items]
    add('Board integrity','PASS' if len(ids)==len(set(ids)) and all(x['priority'] in ('P0','P1','P2','P3') for x in items) else 'FAIL',f'{len(ids)} unique issue and recommendation records')
    for name in ('README.md','CHANGELOG.md','docs/device-acceptance.md','docs/deployment-readiness.md'):
        p=ROOT/name;add(name,'PASS' if p.is_file() and p.stat().st_size else 'FAIL','Repository documentation')
    try:
        r=subprocess.run([sys.executable,'-m','unittest','-q','test_gateway.py','test_worker.py','test_routing.py','test_service.py','test_device_enrolment.py'],cwd=ROOT/'server',capture_output=True,text=True,timeout=40,env={**os.environ,'PYTHONDONTWRITEBYTECODE':'1'})
        add('Backend regression tests','PASS' if r.returncode==0 else 'FAIL',(r.stdout+r.stderr).strip()[-1400:])
    except subprocess.TimeoutExpired:add('Backend regression tests','FAIL','Timeout')
    decision=ROOT/'.project-decisions.json';valid=0
    if decision.exists():
        try:
            data=json.loads(decision.read_text(encoding='utf-8-sig'))['decisions'];recs={x['id']:x['revision'] for x in board['recommendations']};valid=sum(k in recs and v.get('revision')==recs[k] and v.get('decision') in ('Approved','Deferred','Rejected') for k,v in data.items());add('Local decisions','PASS',f'{valid}/{len(recs)} current decisions; not deployment authorisation')
        except (ValueError,KeyError,TypeError,AttributeError):add('Local decisions','FAIL','Unreadable decision document')
    else:add('Local decisions','PASS','No recommendations decided yet')
    add('Connected release gate','OUTSTANDING','Synthetic model acceptance is not full application acceptance; see project board for actual blockers.')
    status='FAIL' if any(x['status']=='FAIL' for x in checks) else 'PASS WITH RELEASE GATES OUTSTANDING'
    report=dict(status=status,recorded_at=datetime.datetime.now(datetime.timezone.utc).isoformat(),checks=checks)
    if record:
        fd,tmp=tempfile.mkstemp(prefix='.project-audit-',dir=ROOT,text=True)
        with os.fdopen(fd,'w',encoding='utf-8') as f:json.dump(report,f,indent=2);f.write('\n')
        os.replace(tmp,ROOT/'.project-audit.json')
    print(json.dumps(report,ensure_ascii=True));return int(status=='FAIL')
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--record',action='store_true');raise SystemExit(main(p.parse_args().record))
