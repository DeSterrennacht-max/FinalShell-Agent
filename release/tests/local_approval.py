"""Supervised RC2 local test. Never signs with the real Agent unless explicitly run with 'touch'."""
import asyncio, hashlib, json, os, re, shutil, struct, subprocess, sys, tempfile, time, uuid
from pathlib import Path
from contextlib import AsyncExitStack
sys.path.insert(0,str(Path(__file__).resolve().parent))
import gui
from gui import asyncssh, envroot, jre, project, resources, rt

REL=Path('Library/Group Containers/2BUA8C4S2C.com.1password/t/agent.sock')
LIVE=Path.home()/REL
NAME='FinalShell-Agent-1.0.0-rc.2-macOS-arm64'
BINDINGS=envroot/'rc2-pair.v1'
def report(msg): print(msg,flush=True)
def check(ok,reason):
    if not ok:raise RuntimeError(reason)
def sha(file):return hashlib.sha256(file.read_bytes()).hexdigest()
def verify():
    check(sys.platform=='darwin' and os.getuid()!=0,'Mac account required')
    check(re.fullmatch(r'/private/tmp/fsa\.[A-Za-z0-9]+',str(envroot)) and envroot.resolve()==envroot and
          envroot.stat().st_uid==os.getuid() and envroot.stat().st_mode&0o077==0,'Private staging directory required')
    app=Path((envroot/'extracted').read_text().strip())/'FinalShell Agent.app'
    check(app.resolve()==app and app.is_relative_to(envroot) and app.parent.name==NAME,'Wrong test bundle')
    check(resources==app/'Contents/Resources' and jre==resources/'runtime','Extracted bundle required')
    subprocess.run(['/usr/bin/codesign','--verify','--deep','--strict',app],check=True,capture_output=True)
    check(sha(resources/'FSAgent.jar')=='81afb6235f4746adba5f6de9fa84be5ba15a45e78dc9fb9d7ec36f661e090b5f','Unverified plugin')
    check(sha(rt/'appinput/client.bin')=='0454247139b3355d603b5039f19aca5b2300aa8841108e1e2696272d04cbe3b1','Unverified client')
    check(sha(rt/'appinput/lib-run/bcprov.jar')=='ad3ae628f4459a8fecb5c1a142b5525ce5118817414f97efd92f5448a69180ff','Unverified dependency')
    check(LIVE.is_socket() and not LIVE.is_symlink() and LIVE.stat().st_uid==os.getuid(),'No 1Password socket')
def public_identity():
    env={'HOME':str(envroot/'home'),'CFFIXED_USER_HOME':str(envroot/'home'),'PATH':'/usr/bin:/bin','SSH_AUTH_SOCK':str(LIVE)}
    p=subprocess.run(['/usr/bin/ssh-add','-L'],env=env,timeout=10,capture_output=True)
    lines=[row.split() for row in p.stdout.splitlines() if row.startswith((b'ssh-ed25519 ',b'ssh-rsa '))]
    check(p.returncode==0 and len(lines)==1 and lines[0][0]==b'ssh-ed25519','Stop: inventory changed')
    return asyncssh.import_public_key(b' '.join(lines[0][:2]))
def pair(ident):
    check(BINDINGS.is_file() and not BINDINGS.is_symlink() and BINDINGS.stat().st_uid==os.getuid(),'No supervised enrollment')
    header,one,two=BINDINGS.read_text().splitlines()
    check(header=='FinalShell Agent routes v1' and one=='\t'.join(['127.0.0.1','54982','fstest',ident.get_fingerprint('sha256'),'ssh-ed25519','']),'Wrong live target')
    check(two.startswith('127.0.0.1\t54983\tfstest\t') and two.split('\t')[3]!=one.split('\t')[3],'Wrong temporary target')
    return BINDINGS.read_bytes()

# Only the disposable key can sign in the mixed phase. The 1Password entry is public only.
def number(n):return struct.pack('>I',n)
def field(b):return number(len(b))+b
async def read_message(reader):
    n=int.from_bytes(await reader.readexactly(4),'big')
    check(0<n<65536,'Bad frame')
    return await reader.readexactly(n)
async def mixed_agent(stack,alias,root,env,ident,events):
    temp=asyncssh.generate_private_key('ssh-ed25519')
    sock=root/'temporary.sock'
    local=subprocess.Popen(['/usr/bin/ssh-agent','-D','-a',sock],env=env,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    def finish():
        if local.poll() is None:local.terminate();local.wait(timeout=5)
    stack.callback(finish)
    for i in range(120):
        if sock.is_socket():break
        await asyncio.sleep(.025)
    subprocess.run(['/usr/bin/ssh-add','-t','100','-'],env={**env,'SSH_AUTH_SOCK':str(sock)},input=temp.export_private_key(),capture_output=True,check=True,timeout=8)
    fixture=temp.convert_to_public()
    del temp
    async def handle(reader,writer):
        try:
            while True:
                data=await read_message(reader)
                if data==b'\x0b':
                    events.append('list')
                    keys=[ident.public_data,fixture.public_data]
                    if events.count('list')%2==0:keys.reverse()
                    reply=b'\x0c'+number(2)+b''.join(field(k)+field(b'') for k in keys)
                elif data.startswith(b'\x0d'+field(fixture.public_data)) and 'temporary signature' not in events and 'offer' in events:
                    events.append('temporary signature')
                    r,w=await asyncio.open_unix_connection(str(sock))
                    try:
                        w.write(field(data));await w.drain()
                        reply=await read_message(r)
                    finally:w.close()
                else:
                    events.append('unexpected');return
                writer.write(field(reply));await writer.drain()
        except (asyncio.IncompleteReadError,OSError):pass
        finally:writer.close()
    await stack.enter_async_context(await asyncio.start_unix_server(handle,str(alias)))
    return fixture

async def run(mode,stack):
    verify()
    ident=public_identity()
    gui.compile_pilot()
    root=Path(tempfile.mkdtemp(prefix='fa-',dir='/private/tmp'))
    state=root/'Library/Application Support/FinalShellAgent'
    home=state/'Profile'
    inp,tmp,files=root/'input',root/'temp',root/'files'
    conn=home/'Library/FinalShell/conn'
    alias=root/REL
    for folder in [conn,tmp,inp/'lib-run',files,alias.parent.parent]:folder.mkdir(parents=True)
    (root/'blocked').write_text('Sandbox test')
    (files/'loop-only.txt').write_text('Local file')
    for a,b in [(rt/'appinput/client.bin',inp/'finalshell.jar'),(rt/'appinput/lib-run/bcprov.jar',inp/'lib-run/bcprov.jar'),(envroot/'Pilot.jar',inp/'Pilot.jar')]:
        shutil.copyfile(a,b)
    env={'HOME':str(home),'CFFIXED_USER_HOME':str(home),'USER':'fstest','LOGNAME':'fstest',
         'TMPDIR':str(tmp)+'/', 'PATH':'/usr/bin:/bin:/sbin:/usr/sbin','LANG':'en_US.UTF-8'}
    host=asyncssh.generate_private_key('ssh-ed25519')
    (inp/'host.pub').write_bytes(host.export_public_key())
    events=[]
    mixed=mode=='mixed'
    inspect=mode=='inspect'
    port=54983 if mixed else 54982
    if mixed:
        alias.parent.mkdir()
        selected=await mixed_agent(stack,alias,root,env,ident,events)
        (state/'fixture.id').write_text(selected.get_fingerprint('sha256'))
    else:
        selected=ident
        (state/'bindings.v1').write_bytes(pair(ident))
        # Temporary parent alias, never a copy of an Agent or of any 1Password file.
        alias.parent.symlink_to(LIVE.parent,target_is_directory=True)
        def detach():
            if alias.parent.is_symlink() and alias.parent.readlink()==LIVE.parent:alias.parent.unlink()
        stack.callback(detach)
        check(alias.samefile(LIVE),'Wrong socket')
    class Loopback(asyncssh.SSHServer):
        def begin_auth(self,user):return True
        def public_key_auth_supported(self):return True
        def validate_public_key(self,user,key):
            ok=user=='fstest' and key.public_data==selected.public_data
            events.append('offer' if ok else 'unexpected')
            if ok and events.count('offer')==1:report('MATCHED expected key for local target')
            return ok
        def auth_completed(self):
            events.append('authenticated');report('VERIFIED local SSH authentication')
        def connection_lost(self,exc):
            if 'offer' in events and 'authenticated' not in events:events.append('closed before auth')
    async def terminal(p):
        if not p.command:
            events.append('terminal')
            p.stdout.write('FINALSHELL AGENT RC2 - LOCAL TEST ONLY\r\n')
            await asyncio.sleep(20)
        else:await asyncio.sleep(.3)
        p.exit(0)
    class Files(asyncssh.SFTPServer):
        def __init__(self,ch):super().__init__(ch,chroot=str(files))
        async def scandir(self,path):
            events.append('sftp')
            async for e in super().scandir(path):yield e
    if not inspect:
        rid=uuid.uuid4().hex
        row={'id':rid,'name':'RC2 Local Only','conection_type':100,'host':'127.0.0.1','user_name':'fstest','password':'',
             'port':port,'authentication_type':2,'auto_login':True,'encoding':'UTF-8','create_time':int(time.time()*1000),
             'accelerate':False,'enable_exec_channel':True}
        (conn/(rid+'_connect_config.json')).write_text(json.dumps(row))
        await stack.enter_async_context(await asyncssh.listen('127.0.0.1',port,config=None,server_factory=Loopback,
            server_host_keys=[host],process_factory=terminal,sftp_factory=Files,allow_scp=False,login_timeout=145))
    java=jre/'bin/java'
    policy=(project/'mac-loop/client.sb').read_text()
    policy=policy.replace('localhost:54982',f'localhost:{port}').replace('(subpath (param "HOME"))','(subpath (param "STATE"))')
    if inspect:policy=policy.replace('(remote tcp "localhost:54982")','')
    params={'ROOT':root,'INPUT':inp,'TEMP':tmp,'JDK':resources,'JAVA':java,'SOCK':alias if mixed else LIVE,'STATE':state}
    if not mixed:
        policy=policy.replace('(remote unix-socket (path (param "SOCK")))','(remote unix-socket (path (param "SOCK"))) (remote unix-socket (path (param "ALIAS")))')
        params['ALIAS']=alias
    args=[v for k,x in params.items() for v in ('-D',k+'='+str(x))]
    cp=':'.join(map(str,[resources/'FSAgent.jar',resources/'asm-9.8.jar',resources/'jsch-2.28.9.jar',inp/'finalshell.jar',inp/'lib-run/bcprov.jar']))
    cmd=['/usr/bin/sandbox-exec',*args,'-p',policy,java,'-XX:-UsePerfData','-Xmx768m','-Duser.home='+str(home),
         '-Djava.io.tmpdir='+str(tmp),'-Djava.util.prefs.userRoot='+str(home),'-Duser.language=zh','-Duser.country=CN',
         '-Dfsagent.client='+str(inp/'finalshell.jar'),'-Dfsagent.base='+str(root),'-Dit.mode='+mode,
         '-Xdock:name=FinalShell Agent RC2 Local Test','-javaagent:'+str(inp/'Pilot.jar'),
         '-javaagent:'+str(resources/'FSAgent.jar'),'-cp',cp,'AgentEntry']
    report('START '+mode+' (private test profile)')
    proc=await asyncio.create_subprocess_exec(*cmd,env=env,cwd=home,stdout=asyncio.subprocess.PIPE,stderr=asyncio.subprocess.STDOUT,limit=1024*1024)
    checks=[]
    async def monitor():
        while line:=await proc.stdout.readline():
            msg=line.decode(errors='replace').strip()
            if msg.startswith(('CHECK ','RESULT ','APPROVAL ')) and not msg.startswith('CHECK window'):
                checks.append(msg)
                if re.fullmatch('[A-Za-z0-9 ,.-]{1,100}',msg):report(msg)
    try:
        await asyncio.wait_for(monitor(),145 if mode=='touch' else 40)
        await proc.wait()
    finally:
        if proc.returncode is None:proc.kill();await proc.wait()
    report('EVENTS '+' '.join(events))
    check(proc.returncode==0 and {'CHECK sandbox','CHECK native extension menu'}.issubset(checks),'Client did not finish')
    if inspect:
        check(not events and 'RESULT inspected' in checks and 'CHECK editor direct 1Password selection' in checks,'Inspection failed')
        return
    check({'CHECK native double click','CHECK ephemeral host verified','CHECK first host verified','CHECK native SFTP file shown','RESULT connected'}.issubset(checks),'Incomplete native session')
    check(events.count('authenticated')==1 and 'unexpected' not in events and {'terminal','sftp'}.issubset(events),'Unexpected key or incomplete session')
    current=state/'bindings.v1'
    check(host.get_fingerprint('sha256') in current.read_text(),'Host not pinned')
    if mixed:
        check(events.count('temporary signature')==1 and events.count('list')==2,'Unexpected temporary identity flow')
        with BINDINGS.open('xb') as f:f.write(current.read_bytes())
        pair(ident)
    else:
        check('CHECK editor direct 1Password selection' in checks and 'closed before auth' not in events,'Live target not verified')
async def main(mode):
    async with AsyncExitStack() as stack:await run(mode,stack)
    report('PASS '+mode+'; stopped')
if __name__=='__main__':
    if sys.argv[1:] not in (['mixed'],['inspect'],['touch']):sys.exit('Choose mixed, inspect or touch')
    try:asyncio.run(main(sys.argv[1]))
    except Exception as e:
        print('STOP',type(e).__name__,str(e) if type(e)==RuntimeError else '',flush=True)
        sys.exit(1)
