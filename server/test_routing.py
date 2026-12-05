import unittest
from dataclasses import replace
from routing import Candidate,Job,rank,next_route

class RoutingTest(unittest.TestCase):
    def setUp(self):
        self.now=1000
        self.job=Job('speech-es-en',3,100000,True,30)
        self.gpu=Candidate('gpu',True,True,frozenset({'speech-es-en'}),self.now,True,18,0,.5,1000000,.1)
        self.phone=replace(self.gpu,name='phone',local=True,network_seconds=0,load_seconds=3,realtime_factor=.5)
    def test_warm_and_cold(self):
        self.assertEqual(rank(self.job,[self.phone,self.gpu],self.now)['ordered'][0]['name'],'gpu')
        self.assertEqual(rank(self.job,[self.phone,replace(self.gpu,warm=False)],self.now)['ordered'][0]['name'],'phone')
    def test_offline_stale_and_unapproved(self):
        for bad in (replace(self.gpu,available=False),replace(self.gpu,observed_at=950),replace(self.gpu,approved=False),replace(self.gpu,capabilities=frozenset())):
            self.assertEqual(rank(self.job,[self.phone,bad],self.now)['ordered'][0]['name'],'phone')
    def test_background_and_battery(self):
        self.assertEqual(rank(replace(self.job,foreground=False),[self.phone,self.gpu],self.now)['ordered'][0]['name'],'gpu')
        self.assertEqual(rank(self.job,[replace(self.phone,battery_ok=False),self.gpu],self.now)['ordered'][0]['name'],'gpu')
        self.assertEqual(rank(self.job,[replace(self.phone,model_installed=False)],self.now)['ordered'],[])
    def test_network_queue_and_failover(self):
        slow=replace(self.gpu,network_seconds=6,queue_seconds=4)
        plan=rank(self.job,[slow,self.phone],self.now)
        self.assertEqual(next_route(plan,[],30),'phone')
        self.assertEqual(next_route(plan,['phone'],30),'gpu')
        self.assertIsNone(next_route(plan,['phone'],1))
    def test_server_failure_local_backup_and_recovery(self):
        initial=rank(self.job,[self.gpu,self.phone],self.now)
        self.assertEqual(next_route(initial,[],30),'gpu')
        failed=rank(self.job,[replace(self.gpu,available=False),self.phone],self.now)
        self.assertEqual(next_route(failed,['gpu'],20),'phone')
        self.assertIsNone(next_route(failed,['gpu','phone'],20))
        recovered=rank(self.job,[self.gpu,self.phone],self.now)
        self.assertEqual(next_route(recovered,[],30),'gpu')
    def test_backup_requires_fresh_approved_and_safe_route(self):
        for bad in (replace(self.phone,approved=False),replace(self.phone,thermal_ok=False),replace(self.phone,model_installed=False),replace(self.phone,observed_at=950)):
            plan=rank(self.job,[replace(self.gpu,available=False),bad],self.now)
            self.assertIsNone(next_route(plan,['gpu'],30))
    def test_no_guessing(self):
        plan=rank(self.job,[replace(self.gpu,realtime_factor=float('nan'))],self.now)
        self.assertEqual(plan['ordered'],[])
        self.assertEqual(plan['excluded']['gpu'],'missing_measurement')

if __name__=='__main__':unittest.main(verbosity=2)
