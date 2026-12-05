"""Isolated reference implementation of device enrolment.

No HTTP listener, production administrator adapter, or live gateway integration.
Callers must provide a separate private registry database and an independently
validated administrator authorizer. Never use the collector database here.
"""
import base64,hashlib,json,re,secrets,sqlite3,time,uuid
from contextlib import closing,contextmanager
from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives import hashes,serialization
from cryptography.hazmat.primitives.asymmetric import ec

REQUEST_TTL=1800
CLAIM_TTL=600
MAX_PENDING=128
MAX_RECORDS=4096
TOKEN_RE=re.compile(r'[A-Za-z0-9_-]{43}\Z')

class EnrolmentDenied(Exception):
    pass

def sha(value):return hashlib.sha256(value).hexdigest()

def canonical_uuid(value):
    if not isinstance(value,str):raise EnrolmentDenied('Invalid installation identifier')
    try:parsed=uuid.UUID(value)
    except (ValueError,AttributeError):raise EnrolmentDenied('Invalid installation identifier') from None
    if parsed.version!=4 or str(parsed)!=value:raise EnrolmentDenied('Invalid installation identifier')
    return value

def public_key(der):
    if not isinstance(der,bytes) or not 64<=len(der)<=256:raise EnrolmentDenied('Invalid public key')
    try:k=serialization.load_der_public_key(der)
    except (ValueError,TypeError):raise EnrolmentDenied('Invalid public key') from None
    if not isinstance(k,ec.EllipticCurvePublicKey) or not isinstance(k.curve,ec.SECP256R1):raise EnrolmentDenied('P-256 key required')
    if k.public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)!=der:raise EnrolmentDenied('Non-canonical public key')
    return k

def proof_bytes(purpose,request_id,installation_id,fingerprint,challenge):
    if purpose not in ('register','claim'):raise EnrolmentDenied('Invalid proof purpose')
    return '\n'.join(('jarvis-translate-device-v1',purpose,request_id,installation_id,fingerprint,challenge)).encode('ascii')

class EnrollmentRegistry:
    def __init__(self,db_path,scopes,authorize_admin,clock=time.time):
        if not callable(authorize_admin):raise ValueError('Explicit administrator authorizer required')
        self.db_path=db_path;self.scopes={name:frozenset(groups) for name,groups in scopes.items()};self.authorize_admin=authorize_admin;self.clock=clock
        if not self.scopes or any(not re.fullmatch(r'[a-z0-9_-]{1,40}',name) or not groups or not all(isinstance(g,str) and g.endswith('@g.us') for g in groups) for name,groups in self.scopes.items()):raise ValueError('Explicit named group scopes required')
        with self.transaction() as c:
            c.execute('''CREATE TABLE IF NOT EXISTS device_enrolment_v1 (request_id TEXT PRIMARY KEY, installation_id TEXT NOT NULL, device_label TEXT NOT NULL, public_key BLOB NOT NULL, fingerprint TEXT NOT NULL, state TEXT NOT NULL, challenge TEXT, deadline REAL, created REAL NOT NULL, scope_name TEXT, scope_json TEXT, token_hash TEXT UNIQUE, approved_at REAL, issued_at REAL, last_seen REAL, revoked_at REAL)''')
    @contextmanager
    def transaction(self):
        with closing(sqlite3.connect(self.db_path,timeout=3)) as c,c:
            c.row_factory=sqlite3.Row;c.execute('BEGIN IMMEDIATE');yield c
    def row(self,c,request_id):
        row=c.execute('SELECT * FROM device_enrolment_v1 WHERE request_id=?',(request_id,)).fetchone()
        if row is None:raise EnrolmentDenied('Request unavailable')
        return row
    def state(self,row):
        if row['state'] in ('challenge','pending','approved') and row['deadline']<=self.clock():return 'expired'
        return row['state']
    def require_state(self,row,state):
        if self.state(row)!=state:raise EnrolmentDenied('Request unavailable for this action')
    def require_admin(self,principal,action,scope_name,request_id):
        if self.authorize_admin(principal,action,scope_name,request_id) is not True:raise EnrolmentDenied('Administrator approval required')
    def start(self,installation_id,label,der):
        canonical_uuid(installation_id);public_key(der)
        if not isinstance(label,str) or not label.strip() or len(label)>80 or any(ord(c)<32 or ord(c)==127 for c in label):raise EnrolmentDenied('Invalid device label')
        now=self.clock();request_id=str(uuid.uuid4());fingerprint=sha(der);challenge=secrets.token_urlsafe(32)
        with self.transaction() as c:
            if c.execute('SELECT COUNT(*) FROM device_enrolment_v1').fetchone()[0]>=MAX_RECORDS:raise EnrolmentDenied('Registry capacity reached')
            if c.execute("SELECT COUNT(*) FROM device_enrolment_v1 WHERE state IN ('challenge','pending','approved') AND deadline>?",(now,)).fetchone()[0]>=MAX_PENDING:raise EnrolmentDenied('Too many pending requests')
            if c.execute("SELECT 1 FROM device_enrolment_v1 WHERE installation_id=? AND (state='issued' OR (state IN ('challenge','pending','approved') AND deadline>?))",(installation_id,now)).fetchone():raise EnrolmentDenied('Installation already registered or pending')
            c.execute('INSERT INTO device_enrolment_v1(request_id,installation_id,device_label,public_key,fingerprint,state,challenge,deadline,created) VALUES(?,?,?,?,?,?,?,?,?)',(request_id,installation_id,label.strip(),der,fingerprint,'challenge',challenge,now+REQUEST_TTL,now))
        return {'request_id':request_id,'fingerprint':fingerprint,'challenge':challenge,'state':'challenge'}
    def verify(self,row,purpose,signature):
        if not isinstance(signature,bytes) or not 8<=len(signature)<=80:raise EnrolmentDenied('Invalid device proof')
        payload=proof_bytes(purpose,row['request_id'],row['installation_id'],row['fingerprint'],row['challenge'])
        try:public_key(row['public_key']).verify(signature,payload,ec.ECDSA(hashes.SHA256()))
        except (InvalidSignature,ValueError):raise EnrolmentDenied('Invalid device proof') from None
    def prove(self,request_id,signature):
        with self.transaction() as c:
            row=self.row(c,request_id);self.require_state(row,'challenge');self.verify(row,'register',signature)
            c.execute("UPDATE device_enrolment_v1 SET state='pending',challenge=NULL WHERE request_id=?",(request_id,))
        return {'request_id':request_id,'state':'pending'}
    def status(self,request_id):
        with self.transaction() as c:
            row=self.row(c,request_id);state=self.state(row)
            result={'request_id':request_id,'state':state}
            if state=='approved':result['challenge']=row['challenge']
            return result
    def admin_list(self,principal):
        self.require_admin(principal,'list',None,None)
        with self.transaction() as c:
            return [{'request_id':r['request_id'],'installation_id':r['installation_id'],'device_label':r['device_label'],'fingerprint':r['fingerprint'],'state':self.state(r),'scope_name':r['scope_name'],'created':r['created'],'approved_at':r['approved_at'],'last_seen':r['last_seen']} for r in c.execute("SELECT * FROM device_enrolment_v1 WHERE state!='challenge' ORDER BY created DESC").fetchall()]
    def decide(self,principal,request_id,approve,scope_name=None):
        if type(approve) is not bool:raise EnrolmentDenied('Invalid decision')
        if approve and scope_name not in self.scopes:raise EnrolmentDenied('Unknown approved scope')
        self.require_admin(principal,'approve' if approve else 'deny',scope_name,request_id)
        with self.transaction() as c:
            row=self.row(c,request_id);self.require_state(row,'pending')
            if approve:c.execute("UPDATE device_enrolment_v1 SET state='approved',challenge=?,deadline=?,scope_name=?,scope_json=?,approved_at=? WHERE request_id=?",(secrets.token_urlsafe(32),self.clock()+CLAIM_TTL,scope_name,json.dumps(sorted(self.scopes[scope_name])),self.clock(),request_id))
            else:c.execute("UPDATE device_enrolment_v1 SET state='denied',challenge=NULL,deadline=NULL WHERE request_id=?",(request_id,))
        return {'request_id':request_id,'state':'approved' if approve else 'denied'}
    def claim(self,request_id,signature):
        with self.transaction() as c:
            row=self.row(c,request_id);self.require_state(row,'approved');self.verify(row,'claim',signature)
            approved=frozenset(json.loads(row['scope_json']))
            if not approved or not approved<=self.scopes.get(row['scope_name'],frozenset()):raise EnrolmentDenied('Approved scope unavailable')
            token=secrets.token_urlsafe(32);now=self.clock()
            c.execute("UPDATE device_enrolment_v1 SET state='issued',challenge=NULL,deadline=NULL,token_hash=?,issued_at=? WHERE request_id=?",(sha(token.encode('ascii')),now,request_id))
        return token
    def scope_for(self,token):
        if not isinstance(token,str) or not TOKEN_RE.fullmatch(token):return None
        with self.transaction() as c:
            row=c.execute("SELECT * FROM device_enrolment_v1 WHERE token_hash=? AND state='issued'",(sha(token.encode('ascii')),)).fetchone()
            if row is None:return None
            approved=frozenset(json.loads(row['scope_json']));scope=approved&self.scopes.get(row['scope_name'],frozenset())
            if not scope:return None
            now=self.clock()
            if row['last_seen'] is None or now-row['last_seen']>=60:c.execute('UPDATE device_enrolment_v1 SET last_seen=? WHERE request_id=?',(now,row['request_id']))
            return scope
    def revoke(self,principal,request_id):
        self.require_admin(principal,'revoke',None,request_id)
        with self.transaction() as c:
            row=self.row(c,request_id);self.require_state(row,'issued')
            c.execute("UPDATE device_enrolment_v1 SET state='revoked',token_hash=NULL,revoked_at=? WHERE request_id=?",(self.clock(),request_id))
        return {'request_id':request_id,'state':'revoked'}
