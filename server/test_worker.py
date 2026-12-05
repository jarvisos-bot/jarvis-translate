from contextlib import closing
"""Integration checks with a synthetic SQLite source and fake inference transport.
Actual model correctness and latency are measured by test_real_audio.py, not here.
"""
import sqlite3,tempfile,unittest,secrets,threading,time
from pathlib import Path
from gateway import Projection,digest,opaque
from worker import Processor,run_loop

class StubProcessor(Processor):
    def __init__(self,projection,clock):
        super().__init__(projection,ai_url='http://example.invalid',ai_token='synthetic-not-a-live-key',model='fixture',clock=clock)
        self.speech_calls=0;self.translation_calls=0;self.fail=False
    def speech(self,path,translate=False):
        self.speech_calls+=1
        return {'text':'Mañana abrimos a las ocho.','language':'es'}
    def translate_text(self,text):
        self.translation_calls+=1
        if self.fail:raise TimeoutError('synthetic transport failure')
        return 'es','Tomorrow we open at eight.'

class WorkerTest(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.addCleanup(self.tmp.cleanup);p=Path(self.tmp.name);self.db=p/'source.db';media=p/'media';media.mkdir();(media/'fixture.wav').write_bytes(b'synthetic-audio')
        with closing(sqlite3.connect(self.db)) as c, c:
            c.executescript('CREATE TABLE groups(jid,subject,description,avatar_path); CREATE TABLE contacts(id,push_name,jid); CREATE TABLE messages(id,chat_jid,ts,kind,body,edit_count,is_deleted,sender_id); CREATE TABLE attachments(id,message_id,kind,media_status,disk_path,sha256);')
            c.execute('INSERT INTO groups VALUES(?,?,?,?)',('test@g.us','Test group','',''));c.execute('INSERT INTO groups VALUES(?,?,?,?)',('outside@g.us','Excluded','',''));c.execute('INSERT INTO contacts VALUES(1,?,?)',('Synthetic sender','fixture'))
        self.scope={'test@g.us'};self.cfg={'source_db':str(self.db),'media_root':str(media),'cache_db':str(p/'cache.db'),'keys':[{'sha256':digest(secrets.token_urlsafe(32)),'groups':list(self.scope)}]};self.p=Projection(self.cfg);self.now=1000;self.w=StubProcessor(self.p,lambda:self.now)
    def insert(self,mid,kind='audio',group='test@g.us',ts=100):
        with closing(sqlite3.connect(self.db)) as c, c:
            c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',(mid,group,ts,kind,'Mañana abrimos a las ocho.' if kind=='text' else '',0,0,1))
            if kind=='audio':c.execute('INSERT INTO attachments VALUES(?,?,?,?,?,?)',(mid,mid,'audio','saved','/data/media/fixture.wav','synthetic'))
    def messages(self):return self.p.messages(self.scope,opaque('group','test@g.us'))['messages']
    def test_arrival_to_processed(self):
        baseline=self.p.updates(self.scope);self.insert('new','text');self.insert('voice',ts=101);self.insert('excluded','text','outside@g.us');incoming=self.p.updates(self.scope)
        self.assertNotEqual(baseline['revision'],incoming['revision']);self.assertEqual(len(incoming['arrivals'][0]['ids']),2)
        self.assertEqual([x['status'] for x in self.messages()],['translation_pending','transcription_pending']);self.assertEqual(len(self.w.once(self.scope)),2)
        ready=self.p.updates(self.scope);self.assertNotEqual(incoming['revision'],ready['revision']);self.assertEqual(incoming['arrivals'],ready['arrivals']);self.assertEqual([x['status'] for x in self.messages()],['ready','ready']);self.assertEqual(self.w.once(self.scope),[]);self.assertEqual(self.w.translation_calls,2);self.assertEqual(self.w.speech_calls,1)
        with self.assertRaises(ValueError):self.w.once({'outside@g.us'})
    def test_retry_and_restart(self):
        self.insert('voice');self.w.fail=True;result=self.w.once(self.scope);self.assertEqual(result[0]['retry_in_seconds'],15);self.assertEqual(self.w.speech_calls,1);self.assertEqual(self.messages()[0]['original'],'Mañana abrimos a las ocho.');self.assertEqual(self.messages()[0]['status'],'translation_pending')
        self.p=Projection(self.cfg);new=StubProcessor(self.p,lambda:self.now);new.fail=True;self.assertEqual(new.once(self.scope),[]);self.now+=15;self.assertEqual(new.once(self.scope)[0]['retry_in_seconds'],30);self.assertEqual(new.speech_calls,0);self.now+=30;new.fail=False;self.assertEqual(new.once(self.scope)[0]['status'],'ready');self.assertEqual(new.speech_calls,0);self.assertEqual(self.messages()[0]['status'],'ready')
    def test_edit_and_batch(self):
        self.insert('one','text');self.insert('two','text',ts=101);self.assertEqual(len(self.w.once(self.scope,limit=1)),1);self.assertEqual(len(self.w.once(self.scope,limit=1)),1);a=self.p.updates(self.scope)['arrivals']
        with closing(sqlite3.connect(self.db)) as c, c:c.execute("UPDATE messages SET body='Cambio',edit_count=1 WHERE id='one'")
        self.assertEqual(self.messages()[0]['status'],'translation_pending');self.assertEqual(len(self.w.once(self.scope)),1);self.assertEqual(a,self.p.updates(self.scope)['arrivals'])
    def test_automatic_new_arrivals(self):
        stop=threading.Event();done=threading.Event();reports=[]
        def report(result):
            reports.append(result)
            if sum(r.get('ready',0) for r in reports)>=2:done.set()
        thread=threading.Thread(target=run_loop,args=(self.w,self.scope,stop),kwargs={'interval':.1,'batch_size':1,'report':report});thread.start()
        try:
            self.assertEqual(self.messages(),[]);started=time.monotonic();self.insert('new','text');self.insert('voice',ts=101)
            self.assertTrue(done.wait(3),'New messages were not automatically processed');elapsed=time.monotonic()-started
            self.assertEqual([x['status'] for x in self.messages()],['ready','ready']);self.assertLess(elapsed,3)
        finally:stop.set();thread.join(3)
        self.assertFalse(thread.is_alive());self.assertEqual(self.w.speech_calls,1)
    def test_local_text_provider_without_token(self):
        calls=[]
        class LocalStub:
            def translate(self,text,language=None):
                calls.append(language);return 'es','Tomorrow we open at eight.'
        self.insert('text','text');self.insert('voice',ts=101)
        worker=Processor(self.p,text_provider=LocalStub(),clock=lambda:self.now)
        speech_calls=[]
        def speech(path,translate=False):
            speech_calls.append(translate);return {'text':'Mañana abrimos a las ocho.','language':'es'}
        worker.speech=speech
        self.assertEqual([r['status'] for r in worker.once(self.scope)],['ready','ready'])
        self.assertEqual(speech_calls,[False]);self.assertEqual(calls,[None,'es']);self.assertIsNone(worker.ai_token)
        self.assertEqual([m['english'] for m in self.messages()],['Tomorrow we open at eight.']*2)
    def test_text_priority_and_bounded_audio_fairness(self):
        self.insert('voice-old',ts=10);self.insert('voice-next',ts=11)
        for i in range(5):self.insert('text-'+str(i),'text',ts=20+i)
        order=[]
        for _ in range(7):order.extend(r['kind'] for r in self.w.once(self.scope,limit=1))
        self.assertEqual(order,['text','text','text','audio','text','text','audio'])
        self.assertTrue(all(m['status']=='ready' for m in self.messages()))
        self.assertEqual(self.w.once(self.scope),[])
    def test_priority_is_fair_within_one_batch(self):
        self.insert('voice',ts=10)
        for i in range(4):self.insert('text-'+str(i),'text',ts=20+i)
        self.assertEqual([r['kind'] for r in self.w.once(self.scope)],['text','text','text','audio','text'])
    def test_missing_audio_does_not_block_text(self):
        self.insert('voice');self.insert('text','text',ts=101)
        with closing(sqlite3.connect(self.db)) as c,c:c.execute("UPDATE attachments SET media_status='pending'")
        self.assertEqual([r['kind'] for r in self.w.once(self.scope,kind='audio')],[])
        self.assertEqual([r['kind'] for r in self.w.once(self.scope)],['text'])
    def test_late_audio(self):
        self.insert('voice')
        with closing(sqlite3.connect(self.db)) as c, c:c.execute("UPDATE attachments SET media_status='pending'")
        self.assertEqual(self.w.once(self.scope),[]);a=self.p.updates(self.scope)['arrivals']
        with closing(sqlite3.connect(self.db)) as c, c:c.execute("UPDATE attachments SET media_status='saved'")
        self.assertEqual(self.w.once(self.scope)[0]['status'],'ready');self.assertEqual(a,self.p.updates(self.scope)['arrivals'])
if __name__=='__main__':unittest.main(verbosity=2)
