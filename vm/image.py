"""Build Linux initrd in memory. Never unpack guest paths onto the host."""
import os, pathlib, sys, stat, hashlib, tarfile, zlib, io, gzip, subprocess
P=pathlib.Path
lab=P(os.environ['LAB'])
old=P(os.environ['OLD'])
out=lab/'build'
def entry(f,name,data=b'',mode=0o100644,rdev=(0,0)):
    if name.startswith('/') or '..' in name.split('/'):raise ValueError(name)
    n=name.encode()+b'\x00'
    f.write(b'070701'+b''.join(b'%08x'%v for v in [1,mode,0,0,1,1,len(data),0,0,*rdev,len(n),0]))
    f.write(n);f.write(bytes(-(110+len(n))%4));f.write(data);f.write(bytes((-len(data))%4))
def writebase():
    tree={}
    def add(name,data=b'',mode=0o040755):
        for p in reversed(P(name).parents):
            if p!=P('.'):tree.setdefault(str(p),(b'',0o040755))
        tree[name]=(data,mode)
    for pkg in (lab/'apk/verified').read_text().splitlines():
        with tarfile.open(pkg) as t:
            for item in t:
                name=item.name
                if name.startswith('.') or name.startswith(('usr/share/man/','usr/share/doc/','usr/share/licenses/','usr/lib/jvm/java-21-openjdk/lib/src.zip')):continue
                if name=='boot/vmlinuz-virt':
                    data=t.extractfile(item).read()
                    if data[4:8]==b'zimg' or data[24:28]==b'gzip':
                        pos=int.from_bytes(data[8:12],'little')
                        data=zlib.decompress(data[pos:],31)
                    if data[56:60]!=b'ARM\x64':raise ValueError('Linux ARM64 image')
                    (out/'Image').write_bytes(data)
                if name.startswith('boot/'):continue
                if name.startswith('lib/modules/'):
                    if name.endswith(('/rng-core.ko.gz','/virtio-rng.ko.gz')):add(P(name).stem,gzip.decompress(t.extractfile(item).read()),0o100600)
                    continue
                if item.isdir():add(name,b'',stat.S_IFDIR|item.mode)
                elif item.issym():add(name,item.linkname.encode(),0o120777)
                elif item.isreg() or item.islnk():add(name,t.extractfile(item).read(),stat.S_IFREG|(item.mode&0o777))
    for d in 'dev proc sys work lab lab/app lab/lib lab/src lab/tests home/test run/agent'.split():add(d)
    add('tmp',b'',0o041777)
    add('etc/hosts',b'127.0.0.1 localhost fsvm\n',0o100644)
    add('etc/passwd',b'root:x:0:0:root:/root:/bin/sh\nfstest:x:1000:1000:fstest:/home/test:/bin/sh\n',0o100644)
    add('etc/group',b'root:x:0:\nfstest:x:1000:\n',0o100644)
    checks={
      'appinput/finalshell.jar':('app/finalshell.jar','0454247139b3355d603b5039f19aca5b2300aa8841108e1e2696272d04cbe3b1'),
      'appinput/lib-run/bcprov.jar':('app/bcprov.jar','ad3ae628f4459a8fecb5c1a142b5525ce5118817414f97efd92f5448a69180ff'),
      'lib/asm-9.8.jar':('lib/asm.jar','876eab6a83daecad5ca67eb9fcabb063c97b5aeb8cf1fca7a989ecde17522051'),
      'lib/jsch-2.28.9.jar':('lib/jsch.jar','c474d2eaebc8b7d9ff019d9bec37ede5d8d9a102ceae5fcec39b79cee0402c98')}
    for src,(dest,digest) in checks.items():
        data=(old/src).read_bytes()
        if hashlib.sha256(data).hexdigest()!=digest:raise ValueError(src)
        add('lab/'+dest,data,0o100644)
    with open(out/'base.zst','wb') as w:
        p=subprocess.Popen(['zstd','-T4','-q','-2','-c'],stdin=subprocess.PIPE,stdout=w)
        with p.stdin as f:
            entry(f,'dev',mode=0o040755)
            entry(f,'dev/console',mode=0o020600,rdev=(5,1))
            for name,(data,mode) in tree.items():
                if name!='dev':entry(f,name,data,mode)
            entry(f,'TRAILER!!!',mode=0)
        if p.wait()!=0:raise RuntimeError('zstd')
    print('base initrd MiB',(out/'base.zst').stat().st_size//1048576)
if '--base' in sys.argv:writebase()
with open(out/'guest.img','wb') as f:
    f.write((out/'base.zst').read_bytes());f.write(bytes(-f.tell()%4))
    case=os.environ.get('SCENARIO','allow')
    if case not in {'allow','deny','offline','key-miss','host-miss','control','excluded','server-refusal'}:raise ValueError('scenario')
    entry(f,'lab/scenario',case.encode())
    entry(f,'init',P('vm/init').read_bytes(),0o100755)
    for pattern in ('src/*.java','tests/*.java','tests/*.py','tests/*.sh'):
        for p in P('.').glob(pattern):
            if p.is_symlink(): raise ValueError('symlink')
            entry(f,'lab/'+str(p),p.read_bytes(),0o100644)
    entry(f,'TRAILER!!!',mode=0)
