from contextlib import closing
"""Managed-service tests use synthetic sources and injected model fixtures only."""
import json,os,secrets,sqlite3,tempfile,time,unittest,urllib.request,urllib.error
from pathlib import Path
from gateway import Projection,CompositeProjection,digest,opaque
from service import ManagedRuntime,read_private_config
from worker import Processor

class FakeTranslation:
    def translate(self,text,language=None):return 'es','Tomorrow we open at eight.'

class ServiceTest(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.addCleanup(self.tmp.cleanup);self.p=Path(self.tmp.name);self.key=secrets.token_urlsafe(32)
    def source(self,name,namespace='primary',expiry=None,enabled=True):
        p=self.p/name;p.mkdir();media=p/'media';media.mkdir();db=p/'source.db';group=name+'@g.us';record={'sha256':digest(self.key),'groups':[group],'enabled':enabled}
        if expiry is not None:record['expires_at']=expiry
        with closing(sqlite3.connect(db)) as c, c:
            c.executescript('CREATE TABLE groups(jid,subject,description,avatar_path); CREATE TABLE contacts(id,push_name,jid); CREATE TABLE messages(id,chat_jid,ts,kind,body,edit_count,is_deleted,sender_id); CREATE TABLE attachments(id,message_id,kind,media_status,disk_path,sha256);')
            c.execute('INSERT INTO groups VALUES(?,?,?,?)',(group,name,'Synthetic',''));c.execute('INSERT INTO contacts VALUES(1,?,?)',('Synthetic sender','mock'));c.execute('INSERT INTO groups VALUES(?,?,?,?)',('outside@g.us','Unapproved','',''))
        cfg={'source_db':str(db),'media_root':str(media),'cache_db':str(p/'cache.db'),'keys':[record],'namespace':namespace,'mock_groups':[group] if namespace=='mock' else []}
        return Projection(cfg),group,db
    def request(self,runtime,path,token=None,method='GET'):
        try:
            with urllib.request.urlopen(urllib.request.Request(f'http://127.0.0.1:{runtime.port}'+path,headers={'Authorization':'Bearer '+(token or self.key)},method=method),timeout=3) as r:return r.status,json.load(r)
        except urllib.error.HTTPError as e:
            with e:return e.code,json.load(e)
    def test_managed_composite(self):
        primary,pg,pdb=self.source('primary');mock,mg,mdb=self.source('mock','mock');p=CompositeProjection(primary,mock);provider=FakeTranslation();r=ManagedRuntime(p,[(Processor(primary,text_provider=provider),{pg}),(Processor(mock,text_provider=provider),{mg})],interval=.1);r.start();self.addCleanup(r.close)
        self.assertEqual(self.request(r,'/v1/groups','bad')[0],401);self.assertEqual(self.request(r,'/api/send',method='POST')[0],405);self.assertEqual(self.request(r,'/v1/groups/'+opaque('group','outside@g.us')+'/messages')[0],404);self.assertEqual(len(self.request(r,'/v1/groups')[1]['groups']),2)
        for g,db in ((pg,pdb),(mg,mdb)):
            with closing(sqlite3.connect(db)) as c, c:c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',('same-id',g,100,'text','Mañana abrimos a las ocho.',0,0,1))
        deadline=time.monotonic()+3
        while time.monotonic()<deadline:
            a=self.request(r,'/v1/groups/'+primary.opaque_id('group',pg)+'/messages')[1]['messages'];b=self.request(r,'/v1/groups/'+mock.opaque_id('group',mg)+'/messages')[1]['messages']
            if a and b and a[0]['status']==b[0]['status']=='ready':break
            time.sleep(.05)
        self.assertEqual(a[0]['status'],'ready');self.assertEqual(b[0]['status'],'ready');self.assertNotEqual(a[0]['id'],b[0]['id']);self.assertTrue(r.close());self.assertFalse(r.failed.is_set())
    def test_mock_queue_prioritises_text_without_starving_voice(self):
        primary,pg,pdb=self.source('primary');mock,mg,mdb=self.source('mock','mock')
        provider=FakeTranslation();reports=[]
        class SpeechFixture:
            def speech(self,path,translate=False):return {'text':'Mañana abrimos a las ocho.','language':'es'}
        (mock.media_root/'fixture.wav').write_bytes(b'synthetic audio fixture')
        # Inject into the separate mock database only; primary stays empty.
        with closing(sqlite3.connect(mdb)) as c,c:
            c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',('voice',mg,1,'audio','',0,0,1))
            c.execute('INSERT INTO attachments VALUES(?,?,?,?,?,?)',(1,'voice','audio','saved','/data/media/fixture.wav','synthetic'))
            for i in range(4):c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',('text-'+str(i),mg,10+i,'text','Mañana abrimos a las ocho.',0,0,1))
        r=ManagedRuntime(CompositeProjection(primary,mock),[(Processor(primary,text_provider=provider),{pg}),(Processor(mock,text_provider=provider,speech_provider=SpeechFixture()),{mg})],interval=.1,report=reports.append)
        r.start();self.addCleanup(r.close)
        deadline=time.monotonic()+4
        while len(reports)<5 and time.monotonic()<deadline:time.sleep(.05)
        self.assertEqual([x['kind'] for x in reports if x.get('ready')],['text','text','text','audio','text'])
        self.assertEqual(primary.rows({pg}),[])
        self.assertTrue(all(m['status']=='ready' for m in mock.messages({mg},mock.opaque_id('group',mg))['messages']))
        self.assertTrue(r.close());self.assertFalse(r.failed.is_set())
    def test_expired_and_disabled_keys(self):
        for name,expiry,enabled in [('expired',time.time()-1,True),('disabled',time.time()+60,False),('valid',time.time()+60,True)]:
            p,g,db=self.source(name,expiry=expiry,enabled=enabled);expected=name=='valid';self.assertEqual(bool(p.scope('Bearer '+self.key)),expected);self.assertEqual(bool(p.active_groups()),expected)
    def test_non_expiring_key_still_revocable_and_scoped(self):
        p,g,db=self.source('non-expiring')
        self.assertNotIn('expires_at',p.keys[0])
        from unittest.mock import patch
        with patch('gateway.time.time',return_value=4102444800):
            self.assertEqual(p.scope('Bearer '+self.key),{g})
            self.assertEqual(p.active_groups(),{g})
            self.assertIsNone(p.scope('Bearer '+'x'*43))
            self.assertIsNone(p.messages({g},p.opaque_id('group','outside@g.us')))
            p.keys[0]['enabled']=False
            self.assertIsNone(p.scope('Bearer '+self.key))
            self.assertEqual(p.active_groups(),set())
    @unittest.skipUnless(os.name=="posix" and hasattr(os,"O_NOFOLLOW"),"POSIX private-config permission and symlink semantics")
    def test_reject_insecure_config(self):
        p=self.p/'config.json';p.write_text('{}');p.chmod(0o644)
        with self.assertRaises(ValueError):read_private_config(p)
        p.chmod(0o600);self.assertEqual(read_private_config(p),{})
        link=self.p/'symlink';link.symlink_to(p)
        with self.assertRaises(OSError):read_private_config(link)
    @unittest.skipIf(os.name=="posix" and hasattr(os,"O_NOFOLLOW"),"Non-POSIX rejection tested on non-POSIX hosts")
    def test_private_config_rejected_on_non_posix(self):
        p=self.p/"config.json";p.write_text("{}")
        with self.assertRaises(ValueError):read_private_config(p)
    def test_worker_outside_scope_rejected(self):
        p,g,db=self.source('primary')
        with self.assertRaises(ValueError):ManagedRuntime(p,[(Processor(p),{'outside@g.us'})])
if __name__=='__main__':unittest.main(verbosity=2)
