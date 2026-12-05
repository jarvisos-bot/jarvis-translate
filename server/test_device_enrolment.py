"""Genuine cryptographic checks on a temporary, synthetic-only registry."""
import tempfile,unittest,uuid,sqlite3,threading
from contextlib import closing
from pathlib import Path
from cryptography.hazmat.primitives import hashes,serialization
from cryptography.hazmat.primitives.asymmetric import ec
from device_enrolment import EnrollmentRegistry,EnrolmentDenied,proof_bytes,REQUEST_TTL,CLAIM_TTL

class EnrollmentTest(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.addCleanup(self.tmp.cleanup);self.path=Path(self.tmp.name)/'fixture-registry.sqlite';self.now=1000;self.admin=object();self.reader=object();self.scopes={'qa':{'mock@g.us'},'owner':{'mock@g.us','fixture-a@g.us','fixture-b@g.us','fixture-c@g.us'}}
        self.r=self.registry();self.key=ec.generate_private_key(ec.SECP256R1());self.installation=str(uuid.uuid4())
    def registry(self):return EnrollmentRegistry(self.path,self.scopes,lambda principal,action,scope,rid:principal is self.admin,lambda:self.now)
    def start(self):return self.r.start(self.installation,'Synthetic phone',self.key.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo))
    def sign(self,request,purpose,key=None):
        return (key or self.key).sign(proof_bytes(purpose,request['request_id'],self.installation,request['fingerprint'],request['challenge']),ec.ECDSA(hashes.SHA256()))
    def pending(self):
        req=self.start();self.r.prove(req['request_id'],self.sign(req,'register'));return req
    def approve(self,req,scope='qa'):
        self.r.decide(self.admin,req['request_id'],True,scope);return {**req,**self.r.status(req['request_id'])}
    def test_real_proofs_pending_approval_claim_and_revocation(self):
        req=self.start();rid=req['request_id'];self.assertEqual(self.r.admin_list(self.admin),[])
        with self.assertRaises(EnrolmentDenied):self.r.decide(self.admin,rid,True,'qa')
        signature=self.sign(req,'register');self.assertEqual(self.r.prove(rid,signature)['state'],'pending')
        with self.assertRaises(EnrolmentDenied):self.r.prove(rid,signature)
        self.assertEqual(self.r.admin_list(self.admin)[0]['device_label'],'Synthetic phone')
        with self.assertRaises(EnrolmentDenied):self.r.decide(self.reader,rid,True,'owner')
        with self.assertRaises(EnrolmentDenied):self.r.claim(rid,signature)
        approved=self.approve(req);claim=self.sign(approved,'claim');token=self.r.claim(rid,claim)
        self.assertEqual(self.r.scope_for(token),{'mock@g.us'});self.assertIsNone(self.r.scope_for(self.installation));self.assertIsNone(self.r.scope_for('x'*43))
        with self.assertRaises(EnrolmentDenied):self.r.claim(rid,claim)
        self.now=4102444800;self.r=self.registry();self.assertEqual(self.r.scope_for(token),{'mock@g.us'})
        with closing(sqlite3.connect(self.path)) as c:self.assertNotIn(token,str(c.execute('SELECT * FROM device_enrolment_v1').fetchall()))
        with self.assertRaises(EnrolmentDenied):self.r.revoke(self.reader,rid)
        self.r.revoke(self.admin,rid);self.assertIsNone(self.r.scope_for(token));self.assertEqual(self.r.status(rid)['state'],'revoked')
    def test_wrong_device_signature_and_separate_claim_challenge(self):
        req=self.start();rid=req['request_id'];wrong=ec.generate_private_key(ec.SECP256R1());sig=self.sign(req,'register')
        with self.assertRaises(EnrolmentDenied):self.r.prove(rid,self.sign(req,'register',wrong))
        self.r.prove(rid,sig);approved=self.approve(req)
        for invalid in (sig,self.sign(approved,'register'),self.sign(approved,'claim',wrong)):
            with self.assertRaises(EnrolmentDenied):self.r.claim(rid,invalid)
        self.assertEqual(self.r.status(rid)['state'],'approved')
    def test_expired_and_denied_requests(self):
        req=self.pending();rid=req['request_id'];self.r.decide(self.admin,rid,False);self.assertEqual(self.r.status(rid)['state'],'denied')
        with self.assertRaises(EnrolmentDenied):self.r.claim(rid,b'invalid-proof')
        self.installation=str(uuid.uuid4());req=self.pending();self.now+=REQUEST_TTL
        with self.assertRaises(EnrolmentDenied):self.approve(req)
        self.installation=str(uuid.uuid4());req=self.pending();approved=self.approve(req);self.now+=CLAIM_TTL
        with self.assertRaises(EnrolmentDenied):self.r.claim(req['request_id'],self.sign(approved,'claim'))
    def test_approved_scope_does_not_silently_widen(self):
        req=self.pending();approved=self.approve(req);token=self.r.claim(req['request_id'],self.sign(approved,'claim'))
        self.scopes['qa'].add('fixture-new@g.us');self.r=self.registry();self.assertEqual(self.r.scope_for(token),{'mock@g.us'})
        self.scopes['qa']={'fixture-new@g.us'};self.r=self.registry();self.assertIsNone(self.r.scope_for(token))
    def test_concurrent_claim_is_single_use(self):
        req=self.pending();approved=self.approve(req);sig=self.sign(approved,'claim');result=[]
        def claim():
            try:self.r.claim(req['request_id'],sig);result.append('issued')
            except EnrolmentDenied:result.append('denied')
        threads=[threading.Thread(target=claim) for _ in range(2)]
        for t in threads:t.start()
        for t in threads:t.join(5)
        self.assertCountEqual(result,['issued','denied'])
    def test_reader_cannot_list_and_duplicate_installation_rejected(self):
        self.start()
        with self.assertRaises(EnrolmentDenied):self.start()
        with self.assertRaises(EnrolmentDenied):self.r.admin_list(self.reader)
    def test_approval_explicit_scope_and_reject_unsupported_key(self):
        req=self.pending()
        with self.assertRaises(EnrolmentDenied):self.approve(req,'unknown')
        approved=self.approve(req,'owner');token=self.r.claim(req['request_id'],self.sign(approved,'claim'));self.assertEqual(self.r.scope_for(token),self.scopes['owner'])
        with self.assertRaises(EnrolmentDenied):self.r.start(str(uuid.uuid4()),'Invalid fixture',b'not-a-public-key')
if __name__=='__main__':unittest.main(verbosity=2)
