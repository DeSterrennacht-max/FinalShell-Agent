"""Check UI, SSH server, and agent observations against each other. Export no credentials."""
import base64, hashlib, io, os, pathlib, re, sys, zipfile
P=pathlib.Path
root=P(os.environ['LAB'])/'build'
cases=['control','excluded','host-miss','offline','key-miss','deny','server-refusal','allow']
def check(ok,reason):
    if not ok:raise ValueError(reason)
def block(text,kind):
    data=text.split(kind+'_BEGIN\n',1)[1].split('\n'+kind+'_END',1)[0]
    return base64.b64decode(''.join(data.splitlines()),validate=True)
def validate(case):
    text=(root/(case+'.log')).read_text()
    lines=text.splitlines()
    check('VM_START arm64, 4 GiB, network=0 shares=0 disks=0 sockets=0' in lines and
          'INTERFACES: lo' in lines and 'VMTEST '+case in lines,'guest')
    check('DOUBLE_CLICK' in lines and 'CHECK host fingerprint match=true' in lines,'connection manager')
    check('GUEST_EXIT=0' in lines and 'CHECK UI complete' in lines and 'VM_STOP' in lines,'exit')
    check(('PLUGIN isolated build verified' in lines)==(case!='control'),'load')
    check(('PLUGIN session bound' in lines)==(case not in ('control','excluded')),'scope')
    check('CHECK file='+str(case=='allow').lower()+' chooser='+str(case in ('excluded','control')).lower()+' password=false' in lines,'dialog')
    ev=[s.removeprefix('FIXTURE ') for s in lines if s.startswith('FIXTURE ')]
    check('WRONG_KEY' not in ev and 'WRONG_ACCOUNT' not in ev and 'UNEXPECTED_AGENT_REQUEST' not in ev,'foreign identity')
    want={'deny':'DENY','server-refusal':'SERVER_REJECT','key-miss':'LIST'}
    reason={'excluded':'out of scope','offline':'socket unavailable','key-miss':'no matching identity','host-miss':'host pin rejected'}
    if case in want:check(want[case] in ev,'missing negative signal')
    if case in reason:check('PLUGIN '+reason[case] in lines,'missing guard')
    check(('LIST' in ev)==(case in ('allow','deny','key-miss','server-refusal')),'agent contacted')
    check(('DENY' in ev)==(case=='deny'),'agent refusal')
    if case=='allow':
        check(ev.count('SIGN')==1 and ev.count('AUTH')==1 and 'PLUGIN native authentication accepted' in lines,'approval')
        order=[ev.index(e) for e in ('LIST','OFFER','SIGN','AUTH','SHELL','TERMINAL_INPUT')]
        check(order==sorted(order) and ev.index('AUTH')<ev.index('SFTP')<ev.index('READDIR'),'protocol sequence')
        closing=lines.index('CHECK closing tab')
        ended=[i for i,v in enumerate(lines) if v.startswith(('FIXTURE CLOSE','FIXTURE DROP_'))]
        check('CHECK tab closed' in lines and len(ended)==1 and closing<ended[0]<lines.index('CHECK UI complete'),'tab close')
        check(lines.index('FIXTURE TERMINAL_INPUT')<closing and lines.index('FIXTURE READDIR')<closing,'early disconnect')
    else:
        check(not set(ev).intersection({'SIGN','AUTH','SFTP','READDIR','SHELL','TERMINAL_INPUT'}),'unexpected login')
        check('PLUGIN native authentication accepted' not in lines,'unexpected success')
    sha=re.search(r'^([0-9a-f]{64})  native.jar$',text,re.M)[1]
    print('PASS',case,'list',ev.count('LIST'),'sign',ev.count('SIGN'),'deny',ev.count('DENY'),'auth',ev.count('AUTH'),'input',ev.count('TERMINAL_INPUT'),'readdir',ev.count('READDIR'))
    return sha

def export(digest):
    text=(root/'allow.log').read_text()
    png=block(text,'PROOF')
    check(png.startswith(b'\x89PNG\r\n\x1a\n') and png.endswith(b'IEND\xaeB\x60\x82'),'screen image')
    plugin=block(text,'ARTIFACT')
    check(hashlib.sha256(plugin).hexdigest()==digest,'binary mismatch')
    with zipfile.ZipFile(io.BytesIO(plugin)) as jar:
        names=jar.namelist()
        check('com/AgentPublicKey.class' in names and 'NativeAgent.class' in names,'classes')
        check(all(re.fullmatch(r'(META-INF/|META-INF/MANIFEST.MF|com/|(?:NativeAgent|com/AgentKeys|com/AgentPublicKey)(?:\$[a-zA-Z0-9]+)*\.class)',n) for n in names),'unexpected jar entry')
    print('VM plugin SHA256',digest)
    dest=root/'verified'
    dest.mkdir(exist_ok=True)
    (dest/'native-vm.jar').write_bytes(plugin)
    (dest/'terminal.png').write_bytes(png)
    (dest/'SHA256SUMS').write_text(digest+'  native-vm.jar\n')
if __name__=='__main__':
    chosen=sys.argv[1:] or cases
    hashes={validate(c) for c in chosen}
    check(len(hashes)==1,'build drift')
    if set(chosen)==set(cases):export(hashes.pop())
