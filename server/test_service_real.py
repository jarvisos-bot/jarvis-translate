from contextlib import closing
"""Actual service-process acceptance, isolated synthetic records only.
Run in a network-disabled CPU test container with pinned local model files.
"""
import argparse,json,os,secrets,select,shutil,sqlite3,subprocess,sys,tempfile,time,urllib.request,urllib.error
from pathlib import Path
from gateway import digest,opaque
from test_real_audio import validate

def main(speech_model,text_model,fixtures):
    with tempfile.TemporaryDirectory(prefix='synthetic-service-') as tmp:
        root=Path(tmp);key=secrets.token_urlsafe(32)
        def emit(value):print(json.dumps(value,ensure_ascii=False),flush=True)
        def source(name,namespace):
            d=root/name;d.mkdir();media=d/'media';media.mkdir();db=d/'source.sqlite';group=name+'@g.us'
            with closing(sqlite3.connect(db)) as c, c:
                c.executescript('CREATE TABLE groups(jid,subject,description,avatar_path); CREATE TABLE contacts(id,push_name,jid); CREATE TABLE messages(id,chat_jid,ts,kind,body,edit_count,is_deleted,sender_id); CREATE TABLE attachments(id,message_id,kind,media_status,disk_path,sha256);')
                c.execute('INSERT INTO groups VALUES(?,?,?,?)',(group,'Synthetic '+name,'Test only',''));c.execute('INSERT INTO groups VALUES(?,?,?,?)',('excluded@g.us','Excluded','',''));c.execute('INSERT INTO contacts VALUES(1,?,?)',('Fictional speaker','synthetic'))
            cfg={'source_db':str(db),'media_root':str(media),'cache_db':str(d/'cache.sqlite'),'namespace':namespace,'mock_groups':[group] if namespace=='mock' else [],'keys':[{'sha256':digest(key),'groups':[group],'expires_at':time.time()+300}]}
            return cfg,group,db,media
        p,pg,pdb,pm=source('primary','primary');m,mg,mdb,mm=source('mock','mock');cfg={'projection':p,'processing':{'groups':[pg],'speech_model_dir':speech_model,'text_model_dir':text_model,'threads':2},'mock_source':{'projection':m,'processing':{'groups':[mg]}}}
        path=root/'synthetic.json';fd=os.open(path,os.O_CREAT|os.O_EXCL|os.O_WRONLY,0o600)
        with os.fdopen(fd,'w') as f:json.dump(cfg,f)
        # The temporary key is never printed or passed as an argument.
        proc=subprocess.Popen([sys.executable,str(Path(__file__).with_name('service.py')),'--config',str(path),'--port','0'],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
        try:
            assert select.select([proc.stdout],[],[],10)[0],'Service startup timed out';start=json.loads(proc.stdout.readline());assert start['status']=='started';port=start['port'];emit({'stage':'startup','status':'PASS'})
            def request(route,token=key,method='GET'):
                req=urllib.request.Request('http://127.0.0.1:'+str(port)+route,headers={'Authorization':'Bearer '+token},method=method)
                try:
                    with urllib.request.urlopen(req,timeout=4) as r:return r.status,json.load(r)
                except urllib.error.HTTPError as e:
                    with e:return e.code,json.load(e)
            assert request('/v1/groups','invalid')[0]==401;assert request('/api/send',method='POST')[0]==405;assert request('/v1/groups/'+opaque('group','excluded@g.us')+'/messages')[0]==404
            groups=request('/v1/groups')[1]['groups'];assert len(groups)==2 and sum(g['is_mock'] for g in groups)==1;emit({'stage':'scope_and_write_protection','status':'PASS'})
            baseline=request('/v1/updates')[1];started=time.monotonic();file=mm/'voice.wav';shutil.copyfile(Path(fixtures)/'mock_es.wav',file)
            # All new synthetic arrivals go into the isolated mock source.
            # Deliberately make the voice note older than both text messages.
            with closing(sqlite3.connect(mdb)) as c, c:
                c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',('voice-es',mg,100,'audio','',0,0,1));c.execute('INSERT INTO attachments VALUES(?,?,?,?,?,?)',(1,'voice-es','audio','saved','/data/media/voice.wav','synthetic'))
                c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',('text-es',mg,101,'text','Mañana abrimos a las ocho.',0,0,1));c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',('text-en',mg,102,'text','Thank you, I will see everyone tomorrow morning.',0,0,1))
            incoming=request('/v1/updates')[1];assert incoming['arrivals']!=baseline['arrivals'];ready={};end=started+45
            while time.monotonic()<end:
                assert proc.poll() is None,'Service exited unexpectedly'
                for g in groups:
                    messages=request('/v1/groups/'+g['id']+'/messages')[1]['messages']
                    for item in messages:
                        if item['status']=='ready' and item['id'] not in ready:
                            ready[item['id']]=item;emit({'stage':'message_ready','kind':item['kind'],'language':item['language'],'seconds':round(time.monotonic()-started,3),'original':item['original'],'english':item['english']})
                if len(ready)==3:break
                time.sleep(.15)
            assert len(ready)==3
            assert [item['kind'] for item in ready.values()]==['text','text','audio'],'Text priority was not observed'
            assert not request('/v1/groups/'+opaque('group',pg)+'/messages')[1]['messages']
            voice=next(r for r in ready.values() if r['kind']=='audio');validate(voice,'es');texts=[r for r in ready.values() if r['kind']=='text'];assert any(r['language']=='es' and 'tomorrow' in r['english'].lower() and 'eight' in r['english'].lower() for r in texts);assert any(r['language']=='en' and r['english']==r['original'] for r in texts)
            assert request('/v1/updates')[1]['arrivals']==incoming['arrivals'];emit({'stage':'actual_inference_and_arrival_dedup','status':'PASS','messages':3})
            proc.terminate();out,_=proc.communicate(timeout=20);assert proc.returncode==0;assert any(json.loads(l).get('status')=='stopped' and json.loads(l).get('clean') for l in out.splitlines() if l.startswith('{'));emit({'stage':'shutdown','status':'PASS'});emit({'status':'PASS','actual_model_messages':3,'sources':2,'injected_source':'mock','text_priority':True})
        finally:
            if proc.poll() is None:
                proc.terminate()
                try:proc.communicate(timeout=20)
                except subprocess.TimeoutExpired:proc.kill();proc.communicate()
if __name__=='__main__':
    ap=argparse.ArgumentParser();ap.add_argument('--speech-model',required=True);ap.add_argument('--text-model',required=True);ap.add_argument('--fixtures',required=True);a=ap.parse_args();main(a.speech_model,a.text_model,a.fixtures)
