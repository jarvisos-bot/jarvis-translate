from contextlib import closing
import json,sqlite3,tempfile,unittest,secrets,threading,urllib.request,urllib.error
from pathlib import Path
from http.server import ThreadingHTTPServer
from gateway import Projection,CompositeProjection,handler,digest,opaque

class GatewayTest(unittest.TestCase):
    def test_scope_and_ingest(self):
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp);db=p/'source.sqlite';media=p/'media';media.mkdir();(media/'sample.jpg').write_bytes(b'fake-image-test');(media/'voice.wav').write_bytes(b'fake-audio-test');
            with closing(sqlite3.connect(db)) as c, c:
                c.executescript('''CREATE TABLE groups(jid,subject,description,avatar_path); CREATE TABLE contacts(id,push_name,jid); CREATE TABLE messages(id,chat_jid,ts,kind,body,edit_count,is_deleted,sender_id); CREATE TABLE attachments(id,message_id,kind,media_status,disk_path,sha256);''')
                for group in ['a@g.us','b@g.us','outside@g.us']:c.execute('INSERT INTO groups VALUES(?,?,?,?)',(group,group,'Synthetic description','/data/media/sample.jpg'))
                c.execute('INSERT INTO contacts VALUES(1,?,?)',('Mock sender','fake'));c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',('outside','outside@g.us',1,'audio','',0,0,1));c.execute('INSERT INTO attachments VALUES(?,?,?,?,?,?)',(1,'outside','audio','saved','/data/media/voice.wav','test'))
            key=secrets.token_urlsafe(32);cfg={'source_db':str(db),'media_root':str(media),'cache_db':str(p/'cache.sqlite'),'keys':[{'sha256':digest(key),'groups':['a@g.us','b@g.us']}]};projection=Projection(cfg)
            srv=ThreadingHTTPServer(('127.0.0.1',0),handler(projection));thread=threading.Thread(target=srv.serve_forever,daemon=True);thread.start()
            base='http://127.0.0.1:'+str(srv.server_port)
            def req(path,token=key,method='GET'):
                try:
                    with urllib.request.urlopen(urllib.request.Request(base+path,headers={'Authorization':'Bearer '+token},method=method),timeout=3) as r:return r.status,r.read()
                except urllib.error.HTTPError as e:
                    with e:return e.code,e.read()
            try:
                self.assertEqual(req('/v1/groups','invalid')[0],401)
                data=json.loads(req('/v1/groups')[1]);self.assertEqual(len(data['groups']),2)
                self.assertEqual(req('/v1/groups/'+opaque('group','outside@g.us')+'/messages')[0],404)
                self.assertEqual(req('/v1/groups/'+opaque('group','outside@g.us')+'/avatar')[0],404)
                self.assertEqual(req('/v1/audio/'+opaque('audio',1))[0],404)
                self.assertEqual(req('/api/send',method='POST')[0],405)
                self.assertEqual(req('/v1/groups',method='DELETE')[0],405)
                before=json.loads(req('/v1/updates')[1])['revision']
                # Newly arriving synthetic source records, not bundled transcript output.
                with closing(sqlite3.connect(db)) as c, c:
                    c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',('new','a@g.us',123,'text','Buenos dias',0,0,1))
                    c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',('voice','a@g.us',124,'audio','',0,0,1));c.execute('INSERT INTO attachments VALUES(?,?,?,?,?,?)',(2,'voice','audio','saved','/data/media/voice.wav','fixture'))
                after=json.loads(req('/v1/updates')[1])['revision'];self.assertNotEqual(before,after)
                path='/v1/groups/'+opaque('group','a@g.us')+'/messages';items=json.loads(req(path)[1])['messages'];self.assertEqual([x['status'] for x in items],['translation_pending','transcription_pending']);self.assertEqual([x['timestamp_ms'] for x in items],[123,124]);self.assertEqual(items[0]['timestamp'],'1970-01-01 00:00 UTC')
                self.assertEqual(req('/v1/audio/'+opaque('audio',2))[0],200)
                self.assertEqual(req('/v1/groups/'+opaque('group','a@g.us')+'/avatar')[0],200)
                # A stub result tests cache/display contract ONLY, not inference.
                row=projection.rows({'a@g.us'})[0];projection.save(row,'Buenos dias','Good morning','es','ready');items=json.loads(req(path)[1])['messages'];self.assertEqual(items[0]['english'],'Good morning')
                old_version=items[0]['content_version'];self.assertEqual(len(old_version),64)
                with closing(sqlite3.connect(db)) as c, c:c.execute("UPDATE messages SET body=?,edit_count=1 WHERE id='new'",('Buenas tardes',))
                edited=json.loads(req(path)[1])['messages'][0];self.assertNotEqual(edited['content_version'],old_version);self.assertEqual(edited['status'],'translation_pending')
                with closing(projection.db()) as connection, self.assertRaises(sqlite3.OperationalError):connection.execute('DELETE FROM messages')
                mockdb=p/'mock.sqlite'
                with closing(sqlite3.connect(db)) as src, closing(sqlite3.connect(mockdb)) as dst, src, dst:src.backup(dst)
                with closing(sqlite3.connect(mockdb)) as c, c:
                    c.execute('DELETE FROM messages');c.execute('DELETE FROM attachments');c.execute('DELETE FROM groups');c.execute('INSERT INTO groups VALUES(?,?,?,?)',('mock-only@g.us','Synthetic test group','',''))
                mockmedia=p/'mockmedia';mockmedia.mkdir()
                mockcfg={**cfg,'namespace':'mock','media_root':str(mockmedia),'source_db':str(mockdb),'cache_db':str(p/'mockcache.sqlite'),'keys':[{'sha256':digest(key),'groups':['mock-only@g.us']}],'mock_groups':['mock-only@g.us']}
                composite=CompositeProjection(projection,Projection(mockcfg));sc=composite.scope('Bearer '+key);listed=composite.listing(sc)['groups'];self.assertEqual(len(listed),3);self.assertEqual(sum(x['is_mock'] for x in listed),1)
                self.assertIsNone(composite.messages(sc,opaque('group','outside@g.us')))
                self.assertIsNotNone(composite.messages(sc,opaque('mock:group','mock-only@g.us')))
                self.assertIsNone(composite.scope('Bearer invalid'))
            finally:srv.shutdown();srv.server_close();thread.join()

    def test_mock_group_selector_activity_briefing_and_images(self):
        import time,os
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp);db=p/'source.db';media=p/'media';media.mkdir();image=media/'sample.png';image.write_bytes(b'synthetic-image')
            now=int(time.time()*1000);scope={'recent@g.us','older@g.us','empty@g.us'}
            with closing(sqlite3.connect(db)) as c,c:
                c.executescript('CREATE TABLE groups(jid,subject,description,avatar_path); CREATE TABLE contacts(id,push_name,jid); CREATE TABLE messages(id,chat_jid,ts,kind,body,edit_count,is_deleted,sender_id); CREATE TABLE attachments(id,message_id,kind,media_status,disk_path,sha256);')
                for gid,name,desc,pic in [('recent@g.us','Zeta','Exact synthetic description','/data/media/sample.png'),('older@g.us','Alpha','',''),('empty@g.us','Empty','',''),('outside@g.us','Excluded','Private fixture','')]:c.execute('INSERT INTO groups VALUES(?,?,?,?)',(gid,name,desc,pic))
                c.execute('INSERT INTO contacts VALUES(1,?,?)',('Synthetic sender','fixture'))
                for mid,gid,ts,text,deleted in [('owner','recent@g.us',now-2000,'Casey, please approve the stock order.',0),('greeting','recent@g.us',now-1000,'Good morning.',0),('pending','recent@g.us',now-500,'Pending translation',0),('older','older@g.us',now-5000,'Tomorrow we open at eight.',0),('stale','recent@g.us',now-25*3600*1000,'Old urgent problem.',0),('deleted','older@g.us',now,'Deleted newest',1),('outside','outside@g.us',now,'Excluded text',0)]:c.execute('INSERT INTO messages VALUES(?,?,?,?,?,?,?,?)',(mid,gid,ts,'text',text,0,deleted,1))
            proj=Projection({'source_db':str(db),'media_root':str(media),'cache_db':str(p/'cache.db'),'namespace':'mock','mock_groups':list(scope),'keys':[{'sha256':digest(secrets.token_urlsafe(32)),'groups':list(scope)}],'briefing_owner_name':'Casey'})
            for row in proj.rows(scope):
                if row['id']!='pending':proj.save(row,row['body'],row['body'],'en','ready')
            groups=proj.listing(scope)['groups'];self.assertEqual([x['name'] for x in groups],['Zeta','Alpha','Empty']);self.assertEqual(groups[0]['latest_message_ms'],now-500);self.assertEqual(groups[1]['latest_message_ms'],now-5000);self.assertIsNone(groups[2]['latest_message_ms'])
            self.assertEqual(groups[0]['description'],'Exact synthetic description');self.assertEqual(groups[1]['description'],'');self.assertTrue(groups[0]['avatar_available']);self.assertEqual(proj.avatar(scope,groups[0]['id']),image)
            brief=groups[0]['briefing'];self.assertEqual(brief['title'],'Briefing for Casey');self.assertIn('please approve the stock order',brief['summary']);self.assertNotIn('Old urgent problem',brief['summary']);self.assertNotIn('Good morning',brief['summary']);self.assertTrue(brief['sources'][0]['owner_mentioned']);self.assertEqual(brief['sources'][0]['message_id'],proj.opaque_id('message','owner'));self.assertIn('await completed English processing',brief['caveat']);self.assertEqual(groups[2]['briefing']['status'],'no_recent_activity')
            self.assertEqual(proj.messages(scope,groups[0]['id'])['briefing']['summary'],brief['summary']);self.assertIsNone(proj.owner_briefing(scope,'outside@g.us'));self.assertNotIn('Excluded text',json.dumps(groups))
            old=proj.updates(scope);image.write_bytes(b'synthetic-image-revised');new=proj.updates(scope);self.assertNotEqual(old['revision'],new['revision']);self.assertEqual(old['arrivals'],new['arrivals']);self.assertNotEqual(groups[0]['avatar_version'],proj.listing(scope)['groups'][0]['avatar_version'])
            with closing(sqlite3.connect(db)) as c,c:c.execute("UPDATE messages SET ts=? WHERE id='older'",(now+1,))
            self.assertEqual(proj.listing(scope)['groups'][0]['name'],'Alpha')

if __name__=='__main__':unittest.main(verbosity=2)
