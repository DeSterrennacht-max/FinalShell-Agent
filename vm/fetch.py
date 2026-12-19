"""Download signed Alpine indexes and verified aarch64 guest packages. No host install."""
import base64, concurrent.futures, hashlib, io, os, pathlib, re, subprocess, tarfile, zlib
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding
root=pathlib.Path(os.environ["LAB"])/"apk"
mirror='https://dl-cdn.alpinelinux.org/alpine/v3.22'
def get(path,url):
    if not path.exists():
        path.parent.mkdir(mode=0o700,parents=True,exist_ok=True)
        subprocess.run(['/usr/bin/curl','-q','--fail','--silent','--show-error','--location','--proto','=https','--proto-redir','=https','--retry','3','--max-time','160',url,'-o',str(path)+'.part'],check=True)
        pathlib.Path(str(path)+'.part').rename(path)
    return path.read_bytes()
def section(data):
    z=zlib.decompressobj(31)
    plain=z.decompress(data)
    if not z.eof: raise ValueError("truncated member")
    return plain,z.unused_data
def archive(data):return tarfile.open(fileobj=io.BytesIO(data),mode='r:')
pub=get(root/'alpine.pub','https://alpinelinux.org/keys/alpine-devel@lists.alpinelinux.org-616ae350.rsa.pub')
if hashlib.sha256(pub).hexdigest()!='d11f6b21c61b4274e182eb888883a8ba8acdbf820dcc7a6d82a7d9fc2fd2836d': raise ValueError("unexpected Alpine key")
key=serialization.load_pem_public_key(pub)
pkgs={};providers={}
for repo in ('main','community'):
    sig,body=section(get(root/repo/'APKINDEX.tar.gz',f'{mirror}/{repo}/aarch64/APKINDEX.tar.gz'))
    signature=archive(sig).extractfile('.SIGN.RSA.alpine-devel@lists.alpinelinux.org-616ae350.rsa.pub').read()
    key.verify(signature,body,padding.PKCS1v15(),hashes.SHA1())
    for block in archive(section(body)[0]).extractfile("APKINDEX").read().decode().split('\n\n'):
        r=dict(i.split(':',1) for i in block.splitlines() if ':' in i)
        if 'P' not in r:continue
        k=r['P'];r['repo']=repo;pkgs[k]=r
        for name in r.get('p','').split():
            providers.setdefault(name.split('=')[0],k)
wanted={}
def want(name):
    d=re.split('[~=<>]',name,1)[0]
    if d.startswith('!') or d in {'initramfs-generator','openjdk21-jmods','java-cacerts'}:return
    k=d if d in pkgs else providers.get(d)
    if not k:raise KeyError(d)
    if k in wanted:return
    rec=pkgs[k];wanted[k]=rec
    for n in rec.get('D','').split():want(n)
for item in 'linux-virt busybox alpine-baselayout openjdk21-jdk py3-asyncssh openssh-client-default font-dejavu font-wqy-zenhei xvfb xdotool fluxbox xwininfo libxtst libxrender libpcap xkbcomp fontconfig'.split():want(item)
def fetch(r):
    f=r['P']+'-'+r['V']+'.apk'
    path=root/r['repo']/f
    data=get(path,f"{mirror}/{r['repo']}/aarch64/{f}")
    if len(data)!=int(r['S']):raise ValueError('size: '+f)
    _,rest=section(data)
    info,payload=section(rest)
    if 'Q1'+base64.b64encode(hashlib.sha1(rest[:len(rest)-len(payload)]).digest()).decode()!=r['C']:raise ValueError('metadata: '+f)
    ctrl=archive(info).extractfile('.PKGINFO').read().decode()
    if 'datahash = '+hashlib.sha256(payload).hexdigest() not in ctrl:raise ValueError('payload: '+f)
    return str(path)
print("Alpine packages",len(wanted),sum(int(p['S']) for p in wanted.values())//1048576,'MiB',flush=True)
with concurrent.futures.ThreadPoolExecutor(7) as pool:
    files=list(pool.map(fetch,wanted.values()))
(root/'verified').write_text('\n'.join(files)+'\n')
print("Verified",len(files))
