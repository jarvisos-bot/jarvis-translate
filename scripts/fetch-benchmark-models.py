"""Fetch public benchmark assets only. Verify pinned Git/LFS hashes and sizes.
No credentials, collector access, or service configuration changes.
"""
import hashlib,json,os,sys,urllib.request,concurrent.futures,zipfile
from pathlib import Path
MODELS={
 'tiny':('Systran/faster-whisper-tiny','d90ca5fe260221311c53c58e660288d3deb8d356',{'config.json','model.bin','tokenizer.json','vocabulary.txt'}),
 'mt':('Prukario/opus-mt-es-en-ct2-int8','ad91ad1697ea1761111ff4c179400796d085b347',{'config.json','model.bin','shared_vocabulary.json','source.spm','target.spm','tokenizer_config.json'}),
}
WHEELS=[('sentencepiece','0.2.1','sentencepiece-0.2.1-cp312-cp312-manylinux_2_27_x86_64.manylinux_2_28_x86_64.whl','0cdfecef430d985f1c2bcbfff3defd1d95dae876fbd0173376012d2d7d24044b'),('py3langid','0.3.0','py3langid-0.3.0-py3-none-any.whl','38f022eec31cf9a2bf6f142acb2a9b350fd7d0d5ae7762b1392c6d3567401fd3')]
def read_json(url):
 with urllib.request.urlopen(url,timeout=20) as f:return json.load(f)
def fetch(url,dest,size,expected,git_blob=False):
 def verify(path):
  if not path.is_file() or path.stat().st_size!=size:return False
  h=hashlib.sha1() if git_blob else hashlib.sha256()
  if git_blob:h.update(f'blob {size}\0'.encode())
  with path.open('rb') as f:
   for chunk in iter(lambda:f.read(1048576),b''):h.update(chunk)
  return h.hexdigest()==expected
 if verify(dest):return
 dest.parent.mkdir(parents=True,exist_ok=True);part=dest.with_suffix(dest.suffix+'.part')
 with urllib.request.urlopen(url,timeout=35) as r,part.open('wb') as f:
  count=0
  while True:
   b=r.read(1048576)
   if not b:break
   count+=len(b)
   if count>size:raise ValueError('Unexpected download size')
   f.write(b)
 if not verify(part):raise ValueError('Model checksum mismatch: '+dest.name)
 part.replace(dest);print('Verified',dest.parent.name,dest.name,size,flush=True)
def main(root):
 root.mkdir(parents=True,exist_ok=True);jobs=[]
 for folder,(repo,rev,names) in MODELS.items():
  d=read_json(f'https://huggingface.co/api/models/{repo}/revision/{rev}?blobs=true');assert d['sha']==rev
  files=[f for f in d['siblings'] if f['rfilename'] in names];assert {f['rfilename'] for f in files}==names
  for f in files:
   name=f['rfilename'];expected=f.get('lfs',{}).get('sha256') or f['blobId'];jobs.append((f'https://huggingface.co/{repo}/resolve/{rev}/{name}',root/folder/name,f['size'],expected,'lfs' not in f))
 for pkg,version,name,sha in WHEELS:
  d=read_json(f'https://pypi.org/pypi/{pkg}/{version}/json');f=next(x for x in d['urls'] if x['filename']==name);assert f['digests']['sha256']==sha;jobs.append((f['url'],root/'wheels'/name,f['size'],sha,False))
 with concurrent.futures.ThreadPoolExecutor(max_workers=2) as executor:list(executor.map(lambda a:fetch(*a),jobs))
 deps=root/'deps';deps.mkdir(exist_ok=True)
 for _,_,name,_ in WHEELS:
  with zipfile.ZipFile(root/'wheels'/name) as z:
   for member in z.infolist():
    p=(deps/member.filename).resolve();assert p.is_relative_to(deps.resolve())
    z.extract(member,deps)
 print('PUBLIC_BENCHMARK_ASSETS_READY',flush=True)
if __name__=='__main__':main(Path(sys.argv[1]))
