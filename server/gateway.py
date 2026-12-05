"""Scoped, read-only projection. Local testing only until deployment approval.
No WhatsApp client, send methods, or collector mutation endpoints.
"""
import hashlib,hmac,json,math,mimetypes,os,re,sqlite3,time
from contextlib import closing
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit,parse_qs,quote
from owner_briefing import make_briefing, WINDOW_MS, MAX_ROWS

ID=re.compile(r'[A-Za-z0-9_-]{1,128}\Z')

def digest(value):
    return hashlib.sha256(value.encode()).hexdigest()

def opaque(kind,value):
    return digest(kind+':'+str(value))[:32]

def sort_groups(groups):
    return sorted(groups,key=lambda g:(g["latest_message_ms"] is None,-(g["latest_message_ms"] or 0),g["name"].casefold(),g["id"]))

class Projection:
    def __init__(self, config):
        self.cfg=config
        self.namespace=config.get("namespace","primary")
        if self.namespace not in {"primary","mock"}:raise ValueError("Invalid source namespace")
        self.source=Path(config['source_db']).resolve(strict=True)
        self.media_root=Path(config['media_root']).resolve(strict=True)
        self.media_prefix=config.get('media_prefix','/data/media/')
        self.keys=config['keys']
        if not self.keys: raise ValueError('No explicitly scoped keys')
        for key in self.keys:
            if not re.fullmatch(r'[a-f0-9]{64}',key['sha256']) or not key.get('groups'): raise ValueError('Invalid key scope')
            if not all(isinstance(g,str) and g.endswith('@g.us') for g in key['groups']): raise ValueError('Only explicit group IDs allowed')
            if 'expires_at' in key and (type(key['expires_at']) not in (int,float) or not math.isfinite(key['expires_at'])):raise ValueError('Invalid key expiry')
            if 'enabled' in key and type(key['enabled']) is not bool:raise ValueError('Invalid key enabled state')
        self.cache=Path(config['cache_db'])
        if self.cache.resolve()==self.source: raise ValueError('Cache must not be the collector database')
        with closing(sqlite3.connect(self.cache)) as db:
            db.execute('CREATE TABLE IF NOT EXISTS processed (id TEXT, fingerprint TEXT, original TEXT, english TEXT, language TEXT, status TEXT, PRIMARY KEY(id,fingerprint))');db.execute('CREATE TABLE IF NOT EXISTS retry_state (id TEXT, fingerprint TEXT, attempts INTEGER NOT NULL, retry_at REAL NOT NULL, PRIMARY KEY(id,fingerprint))');db.commit()
    def opaque_id(self,kind,value):
        return opaque(kind if self.namespace=="primary" else self.namespace+":"+kind,value)
    def db(self):
        c=sqlite3.connect(self.source.as_uri()+'?mode=ro',uri=True,timeout=3)
        c.row_factory=sqlite3.Row;c.execute('PRAGMA query_only=ON');return c
    def key_active(self,key):
        return key.get('enabled',True) and key.get('expires_at',float('inf'))>time.time()
    def active_groups(self):
        return {g for key in self.keys if self.key_active(key) for g in key['groups']}
    def scope(self,header):
        if not header.startswith('Bearer '):return None
        candidate=header[7:]
        if not (32<=len(candidate)<=256):return None
        hashed=digest(candidate)
        for key in self.keys:
            if hmac.compare_digest(key['sha256'],hashed) and self.key_active(key):return set(key['groups'])
        return None
    def groups(self,scope):
        if not scope:return []
        with closing(self.db()) as c:
            rows=c.execute('SELECT jid,subject,description,avatar_path FROM groups WHERE jid IN ('+','.join('?' for _ in scope)+') ORDER BY subject',tuple(scope)).fetchall()
        return rows
    def group(self,scope,gid):
        return next((r for r in self.groups(scope) if hmac.compare_digest(self.opaque_id('group',r['jid']),gid)),None)
    def safe_media(self,raw):
        if not raw or not raw.startswith(self.media_prefix):return None
        p=(self.media_root/raw[len(self.media_prefix):]).resolve()
        if not p.is_relative_to(self.media_root) or not p.is_file():return None
        return p
    def latest_times(self,scope):
        if not scope:return {}
        with closing(self.db()) as c:
            return dict(c.execute("SELECT chat_jid, MAX(ts) FROM messages WHERE is_deleted=0 AND kind IN ('text','audio') AND chat_jid IN ("+','.join('?' for _ in scope)+') GROUP BY chat_jid',tuple(scope)).fetchall())
    def avatar_version(self,raw):
        path=self.safe_media(raw)
        if path is None:return ''
        try:
            info=path.stat();return digest(str(path)+':'+str(info.st_mtime_ns)+':'+str(info.st_size))[:32]
        except OSError:return ''
    def owner_briefing(self,scope,group,now_ms=None):
        if group not in scope:return None
        now_ms=int(time.time()*1000) if now_ms is None else now_ms
        rows=self.rows(scope,group,since=now_ms-WINDOW_MS,until=now_ms,limit=MAX_ROWS)
        with closing(sqlite3.connect(self.cache)) as db:
            def processed(row):return db.execute('SELECT original,english,language,status FROM processed WHERE id=? AND fingerprint=?',(row['id'],self.fingerprint(row))).fetchone()
            return make_briefing(rows,processed,self.opaque_id,self.cfg.get('briefing_owner_name',''),now_ms)
    def listing(self,scope):
        latest=self.latest_times(scope);now_ms=int(time.time()*1000);result=[]
        for r in self.groups(scope):
            gid=r['jid'];version=self.avatar_version(r['avatar_path']);last=latest.get(gid)
            result.append({'id':self.opaque_id('group',gid),'name':r['subject'] or 'Unnamed group','description':r['description'] or '', 'context':self.cfg.get('context',{}).get(gid,''),'avatar_available':bool(version),'avatar_version':version,'is_mock':gid in self.cfg.get('mock_groups',[]),'latest_message_ms':last,'briefing':self.owner_briefing(scope,gid,now_ms)})
        return {'groups':sort_groups(result)}
    def rows(self,scope,group=None,kind=None,since=None,until=None,limit=None):
        if kind not in (None,'text','audio'):raise ValueError('Invalid message kind')
        if not scope:return []
        if group is not None and group not in scope:return []
        with closing(self.db()) as c:
            ids=[group] if group else sorted(scope)
            kind_clause=' AND m.kind=?' if kind else ''
            args=ids+([kind] if kind else [])
            for bound,value in (('>=',since),('<=',until)):
                if value is not None:kind_clause+=' AND m.ts'+bound+'?';args.append(value)
            if limit is not None and (not isinstance(limit,int) or not 1<=limit<=1000):raise ValueError('Invalid row limit')
            tail=' ORDER BY m.ts DESC,m.id DESC LIMIT ?' if limit else ' ORDER BY m.ts,m.id'
            if limit:args.append(limit)
            rows=c.execute('''SELECT m.id,m.chat_jid,m.ts,m.kind,m.body,m.edit_count,c.push_name,c.jid AS sender_jid,a.id AS aid,a.disk_path,a.sha256 FROM messages m LEFT JOIN contacts c ON m.sender_id=c.id LEFT JOIN attachments a ON a.message_id=m.id AND a.kind='audio' AND a.media_status='saved' WHERE m.is_deleted=0 AND m.kind IN ('text','audio') AND m.chat_jid IN ('''+','.join('?' for _ in ids)+')'+kind_clause+tail,args).fetchall()
            return list(reversed(rows)) if limit else rows
    def fingerprint(self,r):
        return digest(json.dumps([r['body'],r['edit_count'],r['sha256'],r['disk_path']],ensure_ascii=False))
    def processed(self,r):
        with closing(sqlite3.connect(self.cache)) as c:
            return c.execute('SELECT original,english,language,status FROM processed WHERE id=? AND fingerprint=?',(r['id'],self.fingerprint(r))).fetchone()
    def save(self,r,original,english,language,status):
        with closing(sqlite3.connect(self.cache)) as c:
            c.execute('INSERT OR REPLACE INTO processed VALUES(?,?,?,?,?,?)',(r['id'],self.fingerprint(r),original,english,language,status));c.commit()
    def retry(self,r):
        with closing(sqlite3.connect(self.cache)) as c:
            return c.execute('SELECT attempts,retry_at FROM retry_state WHERE id=? AND fingerprint=?',(r['id'],self.fingerprint(r))).fetchone()
    def retry_later(self,r,now,base=15,maximum=900):
        previous=self.retry(r);attempts=(previous[0] if previous else 0)+1
        delay=min(maximum,base*2**min(attempts-1,16))
        with closing(sqlite3.connect(self.cache)) as c:
            c.execute('INSERT OR REPLACE INTO retry_state VALUES(?,?,?,?)',(r['id'],self.fingerprint(r),attempts,now+delay));c.commit()
        return delay
    def clear_retry(self,r):
        with closing(sqlite3.connect(self.cache)) as c:
            c.execute('DELETE FROM retry_state WHERE id=? AND fingerprint=?',(r['id'],self.fingerprint(r)));c.commit()
    def messages(self,scope,gid,before=None):
        group=self.group(scope,gid)
        if group is None:return None
        rows=self.rows(scope,group['jid'])
        if before is not None:rows=[r for r in rows if r['ts']<before]
        output=[]
        for r in rows[-100:]:
            p=self.processed(r)
            original,english,lang,status=p if p else (r['body'] if r['kind']=='text' else '', '', '', 'translation_pending' if r['kind']=='text' else 'transcription_pending')
            result={'id':self.opaque_id('message',r['id']),'content_version':self.fingerprint(r),'sender':r['push_name'] or 'Unknown sender','sender_id':self.opaque_id('sender',r['sender_jid'] or r['id']),'timestamp':time.strftime('%Y-%m-%d %H:%M UTC',time.gmtime(r['ts']/1000)), 'timestamp_ms':r['ts'], 'kind':r['kind'],'original':original or '', 'english':english or '', 'language':lang or '', 'status':status}
            if r['aid'] is not None and self.safe_media(r['disk_path']):result['audio_id']=self.opaque_id('audio',r['aid'])
            output.append(result)
        return {'messages':output,'next_before':str(rows[-100]['ts']) if len(rows)>100 else None,'briefing':self.owner_briefing(scope,group['jid'])}
    def avatar(self,scope,gid):
        r=self.group(scope,gid);return self.safe_media(r['avatar_path']) if r else None
    def audio(self,scope,aid):
        return next((self.safe_media(r['disk_path']) for r in self.rows(scope) if r['aid'] is not None and hmac.compare_digest(self.opaque_id('audio',r['aid']),aid)),None)
    def updates(self,scope):
        rows=self.rows(scope)
        # Recent opaque arrival IDs are independent of translation/transcription changes.
        # The bounded list is for notification deduplication, not a guaranteed push queue.
        arrivals=[]
        for group in self.groups(scope):
            group_rows=[r for r in rows if r['chat_jid']==group['jid']]
            arrivals.append({'group_id':self.opaque_id('group',group['jid']),'is_mock':group['jid'] in self.cfg.get('mock_groups',[]),'ids':list(dict.fromkeys(self.opaque_id('message',r['id']) for r in group_rows))[-100:]})
        metadata=[(g['jid'],g['subject'],g['description'],self.avatar_version(g['avatar_path'])) for g in self.groups(scope)]
        return {'revision':digest(json.dumps([metadata,[(r['id'],self.fingerprint(r),self.processed(r)) for r in rows]],ensure_ascii=False)), 'has_new_messages':bool(rows),'arrivals':arrivals}

class CompositeProjection:
    """A live read-only source plus a separate synthetic source. Never inject into the collector."""
    def __init__(self,primary,mock):
        self.primary=primary;self.mock=mock
        if primary.source==mock.source or primary.cache.resolve()==mock.cache.resolve():raise ValueError('Separate source and cache required')
        if primary.namespace!="primary" or mock.namespace!="mock":raise ValueError("Separate source namespaces required")
        if primary.media_root.is_relative_to(mock.media_root) or mock.media_root.is_relative_to(primary.media_root):raise ValueError("Separate media roots required")
        real_ids={g for k in primary.keys for g in k['groups']};mock_ids={g for k in mock.keys for g in k['groups']}
        if real_ids & mock_ids or set(mock.cfg.get('mock_groups',[]))!=mock_ids:raise ValueError('Disjoint explicit synthetic groups required')
    def scope(self,header):
        a=self.primary.scope(header);b=self.mock.scope(header)
        return (a or set(),b or set()) if a or b else None
    def listing(self,scope):
        return {'groups':sort_groups(self.primary.listing(scope[0])['groups']+self.mock.listing(scope[1])['groups'])}
    def messages(self,scope,gid,before=None):
        return self.primary.messages(scope[0],gid,before) or self.mock.messages(scope[1],gid,before)
    def avatar(self,scope,gid):
        return self.primary.avatar(scope[0],gid) or self.mock.avatar(scope[1],gid)
    def audio(self,scope,aid):
        return self.primary.audio(scope[0],aid) or self.mock.audio(scope[1],aid)
    def updates(self,scope):
        a=self.primary.updates(scope[0]);b=self.mock.updates(scope[1]);return {'revision':digest(a['revision']+b['revision']),'has_new_messages':a['has_new_messages'] or b['has_new_messages'],'arrivals':a['arrivals']+b['arrivals']}

def handler(projection):
    class Handler(BaseHTTPRequestHandler):
        def log_message(self,*args):pass
        def send_json(self,status,payload):
            b=json.dumps(payload,ensure_ascii=False).encode();self.send_response(status);self.send_header('Content-Type','application/json');self.send_header('Cache-Control','private, no-store');self.send_header('Content-Length',str(len(b)));self.end_headers();self.wfile.write(b)
        def do_POST(self):self.send_json(405,{'error':'Read only'})
        do_PUT=do_PATCH=do_DELETE=do_POST
        def do_GET(self):
            scope=projection.scope(self.headers.get('Authorization',''))
            if not scope:return self.send_json(401,{'error':'Unauthorised'})
            try:
                u=urlsplit(self.path);p=u.path.split('/')
                if u.path=='/v1/groups':return self.send_json(200,projection.listing(scope))
                if u.path=='/v1/updates':return self.send_json(200,projection.updates(scope))
                if len(p)==5 and p[1:3]==['v1','groups'] and ID.fullmatch(p[3]):
                    if p[4]=='messages':
                        before=parse_qs(u.query).get('before',[None])[0];result=projection.messages(scope,p[3],int(before) if before else None)
                        return self.send_json(200,result) if result is not None else self.send_json(404,{'error':'Not found'})
                    if p[4]=='avatar':return self.media(projection.avatar(scope,p[3]),'image/')
                if len(p)==4 and p[1:3]==['v1','audio'] and ID.fullmatch(p[3]):return self.media(projection.audio(scope,p[3]),'audio/')
                self.send_json(404,{'error':'Not found'})
            except (ValueError,TypeError):self.send_json(400,{'error':'Invalid request'})
            except Exception:self.send_json(503,{'error':'Temporarily unavailable'})
        def media(self,path,prefix):
            if path is None:return self.send_json(404,{'error':'Not found'})
            kind=mimetypes.guess_type(path.name)[0] or ''
            if not kind.startswith(prefix) or path.stat().st_size>25*1024*1024:return self.send_json(404,{'error':'Not found'})
            b=path.read_bytes();self.send_response(200);self.send_header('Content-Type',kind);self.send_header('Cache-Control','private, no-store');self.send_header('Content-Length',str(len(b)));self.end_headers();self.wfile.write(b)
    return Handler

if __name__=='__main__':
    import argparse
    ap=argparse.ArgumentParser();ap.add_argument('--config',required=True);ap.add_argument('--port',type=int,default=8928);args=ap.parse_args()
    config=json.loads(Path(args.config).read_text());p=Projection(config)
    if config.get("mock_source"):p=CompositeProjection(p,Projection(config["mock_source"]))
    ThreadingHTTPServer(('127.0.0.1',args.port),handler(p)).serve_forever()
