"""Managed loopback runtime. Requires an existing approved private configuration.
Does not issue credentials, register groups, expose ports or install a service.
"""
import json,os,signal,sqlite3,stat,threading,time
from http.server import ThreadingHTTPServer
from pathlib import Path
from gateway import Projection,CompositeProjection,handler
from worker import Processor,TEXT_BURST_LIMIT
from local_inference import LocalTranslation,LocalWhisper

class LimitedServer(ThreadingHTTPServer):
    daemon_threads=True
    def __init__(self,address,request_handler,max_requests=8):
        self.slots=threading.BoundedSemaphore(max_requests)
        super().__init__(address,request_handler)
    def get_request(self):
        conn,addr=super().get_request();conn.settimeout(10);return conn,addr
    def process_request(self,request,client_address):
        if not self.slots.acquire(blocking=False):
            try:request.sendall(b'HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n')
            except OSError:pass
            self.shutdown_request(request);return
        try:super().process_request(request,client_address)
        except BaseException:self.slots.release();raise
    def process_request_thread(self,*args):
        try:super().process_request_thread(*args)
        finally:self.slots.release()

class ManagedRuntime:
    def __init__(self,projection,workers,port=0,interval=2,report=None):
        if not workers:raise ValueError('Explicit worker required')
        if not 0.1<=interval<=60:raise ValueError('Invalid poll interval')
        for worker,scope in workers:
            allowed={g for k in worker.projection.keys for g in k['groups']}
            if not scope or not set(scope)<=allowed:raise ValueError('Worker scope not approved')
        self.stop=threading.Event();self.failed=threading.Event();self.server=LimitedServer(('127.0.0.1',port),handler(projection));self.threads=[];self.workers=workers;self.interval=interval;self.report=report
    @property
    def port(self):return self.server.server_port
    def _guard(self,fn,*args,**kwargs):
        try:fn(*args,**kwargs)
        except Exception as exc:
            self.failed.set();self.stop.set()
            if self.report:self.report({'status':'runtime_failed','error_type':type(exc).__name__})
    def start(self):
        if self.threads:raise RuntimeError('Already started')
        self.http=threading.Thread(target=self._guard,args=(self.server.serve_forever,),name='gateway',daemon=True);self.http.start();self.threads.append(self.http)
        t=threading.Thread(target=self._guard,args=(self._process_sources,),name='processor',daemon=True);t.start();self.threads.append(t)
    def _process_sources(self):
        # One shared inference lane, globally prioritising short text. After
        # three attempted texts, give eligible audio a turn. Rotate sources
        # within each kind; no extra model instance or concurrent inference.
        retry={};failures={};cursor=0;text_streak=0
        while not self.stop.is_set():
            completed=False
            order=('audio','text') if text_streak>=TEXT_BURST_LIMIT else ('text','audio')
            for kind in order:
                for offset in range(len(self.workers)):
                    if self.stop.is_set():break
                    i=(cursor+offset)%len(self.workers);worker,scope=self.workers[i]
                    if retry.get(i,0)>time.monotonic():continue
                    active=worker.projection.active_groups() & set(scope)
                    if not active:continue
                    try:
                        results=worker.once(active,limit=1,kind=kind);failures[i]=0
                        if not results:continue
                        cursor=(i+1)%len(self.workers);completed=True
                        text_streak=min(TEXT_BURST_LIMIT,text_streak+1) if kind=='text' else 0
                        if self.report:self.report({'attempted':len(results),'kind':kind,'ready':sum(r['status']=='ready' for r in results),'retry':sum(r['status']=='retry_scheduled' for r in results)})
                        break
                    except (OSError,sqlite3.Error):
                        failures[i]=failures.get(i,0)+1;delay=min(60,self.interval*2**min(failures[i],6));retry[i]=time.monotonic()+delay
                        if self.report:self.report({'status':'source_unavailable','retry_in_seconds':delay})
                if completed or self.stop.is_set():break
            # Drain an existing backlog without the full idle wait, but never
            # busy-spin. The normal polling interval still applies when idle.
            self.stop.wait(min(self.interval,.2) if completed else self.interval)
    def close(self,timeout=15):
        self.stop.set()
        if self.threads:self.server.shutdown()
        self.server.server_close();deadline=time.monotonic()+timeout
        for t in self.threads:t.join(max(0,deadline-time.monotonic()))
        return not any(t.is_alive() for t in self.threads)

def read_private_config(path):
    if os.name!="posix" or not hasattr(os,"O_NOFOLLOW"):raise ValueError("Private deployment configuration requires POSIX file protections")
    fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW|os.O_NONBLOCK)
    with os.fdopen(fd,'r') as f:
        st=os.fstat(f.fileno())
        if not stat.S_ISREG(st.st_mode) or st.st_mode&0o077 or st.st_size>65536:raise ValueError('Configuration must be a private regular file')
        return json.load(f)

def make_runtime(config,port,report=None):
    # Configuration is supplied by the authorised deployment process, not this service.
    # The runtime deliberately supports local inference only; no outbound message or cloud API.
    p=Projection(config['projection']);source_configs=[(p,config['processing'])];projection=p
    if config.get('mock_source'):
        m=Projection(config['mock_source']['projection']);projection=CompositeProjection(p,m);source_configs.append((m,config['mock_source']['processing']))
    workers=[];processing=config['processing'];threads=processing.get('threads',2)
    speech=LocalWhisper(processing['speech_model_dir'],threads);text=LocalTranslation(processing['text_model_dir'],threads)
    for source,settings in source_configs:
        # Both sources share the same provider; source-specific processing group scopes stay disjoint.
        if settings.get('speech_model_dir',processing['speech_model_dir'])!=processing['speech_model_dir'] or settings.get('text_model_dir',processing['text_model_dir'])!=processing['text_model_dir'] or settings.get('threads',threads)!=threads:raise ValueError('Sources must share configured local models')
        scope=set(settings['groups']);worker=Processor(source,text_provider=text,speech_provider=speech);workers.append((worker,scope))
    return ManagedRuntime(projection,workers,port=port,report=report)

def main():
    import argparse
    ap=argparse.ArgumentParser();ap.add_argument('--config',required=True);ap.add_argument('--port',type=int,default=8928);args=ap.parse_args()
    runtime=None
    def report(value):print(json.dumps(value),flush=True)
    try:
        config=read_private_config(args.config);runtime=make_runtime(config,args.port,report)
        for sig in (signal.SIGINT,signal.SIGTERM):signal.signal(sig,lambda *_:runtime.stop.set())
        runtime.start();report({'status':'started','bind':'loopback','port':runtime.port});runtime.stop.wait();clean=runtime.close();report({'status':'stopped','clean':clean});return 1 if runtime.failed.is_set() or not clean else 0
    except Exception as exc:
        report({'status':'startup_failed','error_type':type(exc).__name__})
        if runtime:runtime.close()
        return 1
if __name__=='__main__':raise SystemExit(main())
