from contextlib import closing
"""Actual automatic-ingestion benchmark, using only bundled synthetic recordings.
Runs inside an isolated CPU test container, with a cached public model and no network.
"""
import json,os,sqlite3,tempfile,shutil,time,secrets,threading,urllib.request
from pathlib import Path
from http.server import ThreadingHTTPServer
from gateway import Projection,handler,digest,opaque
from worker import Processor,run_loop
from test_real_audio import validate

class InProcessWhisper(Processor):
    def __init__(self,projection,model_path,threads,text_provider=None):
        super().__init__(projection,text_provider=text_provider);self.path=model_path;self.threads=threads;self.engine=None;self.load_seconds=None;self.calls=[]
    def speech(self,path,translate=False):
        if self.engine is None:
            from faster_whisper import WhisperModel
            t=time.monotonic();self.engine=WhisperModel(self.path,device='cpu',compute_type='int8',cpu_threads=self.threads,num_workers=1,local_files_only=True);self.load_seconds=round(time.monotonic()-t,3)
        t=time.monotonic();segments,info=self.engine.transcribe(str(path),task='translate' if translate else 'transcribe',beam_size=1,vad_filter=False,condition_on_previous_text=False,temperature=0.0)
        result={'text':' '.join(s.text.strip() for s in segments).strip(),'language':info.language};self.calls.append({'task':'translate' if translate else 'transcribe','seconds':round(time.monotonic()-t,3)});return result

def main(model,fixtures,threads=2,mt_model=None):
    with tempfile.TemporaryDirectory() as tmp:
        p=Path(tmp);db=p/'source.sqlite';media=p/'media';media.mkdir();group='synthetic@g.us';key=secrets.token_urlsafe(32)
        with closing(sqlite3.connect(db)) as c, c:
            c.executescript('CREATE TABLE groups(jid,subject,description,avatar_path); CREATE TABLE contacts(id,push_name,jid); CREATE TABLE messages(id,chat_jid,ts,kind,body,edit_count,is_deleted,sender_id); CREATE TABLE attachments(id,message_id,kind,media_status,disk_path,sha256);')
            c.execute('INSERT INTO groups VALUES(?,?,?,?)',(group,'Test group','Synthetic only',''));c.execute('INSERT INTO contacts VALUES(1,?,?)',('Mock speaker','mock'))
        projection=Projection({'source_db':str(db),'media_root':str(media),'cache_db':str(p/'cache.sqlite'),'keys':[{'sha256':digest(key),'groups':[group]}]});srv=ThreadingHTTPServer(('127.0.0.1',0),handler(projection));http_thread=threading.Thread(target=srv.serve_forever,daemon=True);http_thread.start();base='http://127.0.0.1:'+str(srv.server_port);processor=InProcessWhisper(projection,model,threads);
        if mt_model:
            from local_inference import LocalTranslation
            processor.text_provider=LocalTranslation(mt_model,threads)
        stop=threading.Event();reports=[];quality_failures=[]
        worker=threading.Thread(target=run_loop,args=(processor,{group},stop),kwargs={'interval':.1,'batch_size':1,'report':reports.append},daemon=True)
        def get(path):
            with urllib.request.urlopen(urllib.request.Request(base+path,headers={'Authorization':'Bearer '+key}),timeout=5) as response:return json.load(response)
        def emit(value):print(json.dumps(value,ensure_ascii=False),flush=True)
        endpoint='/v1/groups/'+opaque('group',group)+'/messages'
        try:
            assert not get(endpoint)['messages'];worker.start()
            for i,lang in enumerate(('en','es','es'),1):
                file=media/f'voice-{i}.wav';shutil.copyfile(Path(fixtures)/f'mock_{lang}.wav',file);before=get('/v1/updates');started=time.monotonic();mid=f'synthetic-{i}'
                with closing(sqlite3.connect(db)) as c, c:
                    c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',(mid,group,int(time.time()*1000),'audio','',0,0,1));c.execute('INSERT INTO attachments VALUES(?,?,?,?,?,?)',(i,mid,'audio','saved','/data/media/'+file.name,digest(mid)))
                incoming=get('/v1/updates');assert incoming['arrivals']!=before['arrivals'];emit({'stage':'received','trial':i,'language':lang,'seconds':round(time.monotonic()-started,3)})
                deadline=started+45;item=None
                while time.monotonic()<deadline:
                    item=next((m for m in get(endpoint)['messages'] if m['id']==opaque('message',mid)),None)
                    if item and item['status']=='ready':break
                    if reports and reports[-1].get('retry'):raise RuntimeError('Actual inference scheduled retry')
                    time.sleep(.1)
                assert item is not None;assert incoming['arrivals']==get('/v1/updates')['arrivals'];emit({'stage':'ready','trial':i,'language':lang,'seconds':round(time.monotonic()-started,3),'original':item['original'],'english':item['english'],'model_load_seconds':processor.load_seconds,'inference_calls':processor.calls[:], 'text_calls':list(processor.text_provider.calls) if processor.text_provider else []});processor.calls.clear()
                try:validate(item,lang)
                except AssertionError:quality_failures.append(i);emit({'stage':'quality_failed','trial':i,'language':lang})
                if processor.text_provider:processor.text_provider.calls.clear()
            if processor.text_provider:
                import re
                for lang,original in [('es','Mañana abrimos a las ocho.'),('en','Thank you, I will see everyone tomorrow morning.')]:
                    mid='text-'+lang;started=time.monotonic();before=get('/v1/updates')['arrivals']
                    with closing(sqlite3.connect(db)) as c, c:c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',(mid,group,int(time.time()*1000),'text',original,0,0,1))
                    item=None
                    while time.monotonic()-started<15:
                        item=next((m for m in get(endpoint)['messages'] if m['id']==opaque('message',mid)),None)
                        if item and item['status']=='ready':break
                        time.sleep(.05)
                    assert item and item['status']=='ready' and item['language']==lang and item['original']==original
                    if lang=='en':assert item['english']==original
                    else:assert 'tomorrow' in item['english'].lower() and re.search(r'(?i)\b(eight|8)\b',item['english'])
                    assert before!=get('/v1/updates')['arrivals'];emit({'stage':'text_ready','language':lang,'seconds':round(time.monotonic()-started,3),'original':item['original'],'english':item['english']})
            emit({'status':'FAIL' if quality_failures else 'PASS','quality_failures':quality_failures,'trials':3,'automatic_ingestion':True,'transport':'in-process INT8 CPU','threads':threads,'actual_text_translation':bool(mt_model)})
            if quality_failures:raise AssertionError('Speech quality gates failed')
        finally:
            stop.set();worker.join(10);srv.shutdown();srv.server_close();http_thread.join(3)

if __name__=='__main__':
    import argparse
    p=argparse.ArgumentParser();p.add_argument('--model',required=True);p.add_argument('--fixtures',required=True);p.add_argument('--threads',type=int,default=2);p.add_argument('--mt-model');a=p.parse_args();main(a.model,a.fixtures,a.threads,a.mt_model)
