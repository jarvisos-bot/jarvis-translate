from contextlib import closing
"""Actual inference smoke test: inserts a new synthetic audio source record.
Only artificial audio is read; no WhatsApp source or external credentials.
"""
import json,sqlite3,tempfile,shutil,time,secrets,threading,urllib.request
from pathlib import Path
from http.server import ThreadingHTTPServer
from gateway import Projection,handler,digest,opaque
from worker import Processor

def validate(item,language):
    assert item['status']=='ready' and item['language']==language and item['original'] and item['english']
    if language=='en':
        assert item['english']==item['original'] and 'tomorrow' in item['original'].lower()
    else:
        import re
        assert ('ocho' in item['original'].lower() or re.search(r'\b8\b',item['original'])) and ('eight' in item['english'].lower() or re.search(r'\b8\b',item['english']))
        assert 'mañana' in item['original'].lower() and 'tomorrow' in item['english'].lower()

def main(language="en"):
    with tempfile.TemporaryDirectory() as tmp:
        p=Path(tmp);db=p/'source.sqlite';media=p/'media';media.mkdir();group='mock@g.us';key=secrets.token_urlsafe(32)
        with closing(sqlite3.connect(db)) as c, c:
            c.executescript('CREATE TABLE groups(jid,subject,description,avatar_path); CREATE TABLE contacts(id,push_name,jid); CREATE TABLE messages(id,chat_jid,ts,kind,body,edit_count,is_deleted,sender_id); CREATE TABLE attachments(id,message_id,kind,media_status,disk_path,sha256);')
            c.execute('INSERT INTO groups VALUES(?,?,?,?)',(group,'Test group','Synthetic only',''));c.execute('INSERT INTO contacts VALUES(1,?,?)',('Mock speaker','mock'))
        projection=Projection({'source_db':str(db),'media_root':str(media),'cache_db':str(p/'cache.sqlite'),'keys':[{'sha256':digest(key),'groups':[group]}]});srv=ThreadingHTTPServer(('127.0.0.1',0),handler(projection));thread=threading.Thread(target=srv.serve_forever,daemon=True);thread.start();base='http://127.0.0.1:'+str(srv.server_port)
        def get(path):
            with urllib.request.urlopen(urllib.request.Request(base+path,headers={'Authorization':'Bearer '+key}),timeout=5) as response:return json.load(response)
        try:
            endpoint='/v1/groups/'+opaque('group',group)+'/messages';assert not get(endpoint)['messages'];before=get('/v1/updates')['revision'];started=time.monotonic()
            fixture=Path(__file__).resolve().parents[1]/('app/src/debug/res/raw/mock_'+language+'.wav');shutil.copyfile(fixture,media/'new.wav')
            with closing(sqlite3.connect(db)) as c, c:
                c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',('new-audio',group,int(time.time()*1000),'audio','',0,0,1));c.execute('INSERT INTO attachments VALUES(?,?,?,?,?,?)',(1,'new-audio','audio','saved','/data/media/new.wav','synthetic'))
            pending=get(endpoint)['messages'][0];assert pending['status']=='transcription_pending';assert get('/v1/updates')['revision']!=before
            print(json.dumps({'stage':'received','seconds':round(time.monotonic()-started,3),'status':pending['status']}),flush=True)
            result=Processor(projection).once({group});print(json.dumps({'stage':'processing','result':result}),flush=True)
            item=get(endpoint)['messages'][0];print(json.dumps({'stage':'retrieved','seconds':round(time.monotonic()-started,2),'status':item['status'],'language':item['language'],'original':item['original'],'english':item['english']}),flush=True)
            validate(item,language)
        finally:srv.shutdown();srv.server_close();thread.join()
if __name__=='__main__':
    import sys
    main(sys.argv[1] if len(sys.argv)>1 else 'en')
