"""Run the exact release JVM, provider and client against loopback-only fixtures."""
import asyncio,base64,hashlib,os,sys,resource,subprocess,shutil,socket,tempfile,time,uuid,json
from pathlib import Path as P
project=P(__file__).resolve().parents[2]
envroot=P(os.environ["M"])
jdk=P(os.environ["JDK"])
rt=P(os.environ["RT"])
resources=P(os.environ.get("BUNDLE_RESOURCES",envroot/"start"))
jre=resources/"runtime" if (resources/"runtime").exists() else envroot/"runtime"
sys.path.insert(0,str(project/".offline/mac/lib"))
import asyncssh
os.umask(0o077)
resource.setrlimit(resource.RLIMIT_CORE,(0,0))
def compile_pilot():
    classes=P(tempfile.mkdtemp(dir=envroot))
    en={'HOME':str(envroot/'home'),'PATH':'/usr/bin:/bin','TMPDIR':str(envroot/'tmp')+'/',
        'JAVA_TOOL_OPTIONS':f'-Duser.home={envroot}/home -XX:-UsePerfData'}
    subprocess.run([jdk/'bin/javac','-proc:none','-cp',resources/'FSAgent.jar','-d',classes,project/'release/tests/Pilot.java',project/'release/tests/Editor.java'],env=en,check=True)
    mf=envroot/'pilot.mf';mf.write_text('Premain-Class: Pilot\n')
    subprocess.run([jdk/'bin/jar','cfm',envroot/'Pilot.jar',mf,'-C',classes,'.'],env=en,check=True)
    global secret,stored
    secret='fixture-'+uuid.uuid4().hex[:12]
    stored=subprocess.run([jdk/'bin/java','-XX:-UsePerfData',project/'release/tests/Encode.java',secret],env=en,capture_output=True,check=True).stdout.decode()
async def case(mode):
    root=P(tempfile.mkdtemp(prefix='fa-',dir='/private/tmp'))
    profile=root/'Library/Application Support/FinalShellAgent/Profile'
    state=profile.parent
    inp=root/'input'
    tmp=root/'tmp'
    agent=root/'Library/Group Containers/2BUA8C4S2C.com.1password/t/agent.sock'
    real=root/'test.sock'
    # 'shared': the client data lives outside the profile, which only holds a link to it.
    data=root/'Library/FinalShell' if mode=='shared' else profile/'Library/FinalShell'
    conn=data/'conn'
    # Saved as a password connection. 'password' is not bound, 'password-block' is.
    saved=mode in ('password','password-block')
    # 'alias': the agent folder is a symlink to another folder. The plugin must refuse it.
    elsewhere=root/'elsewhere'
    for p in (agent.parent.parent if mode=='alias' else agent.parent,conn,tmp,root/'files',inp/'lib-run'):p.mkdir(parents=True)
    if mode=='alias':
        elsewhere.mkdir()
        agent.parent.symlink_to(elsewhere,target_is_directory=True)
    if mode=='shared':
        (profile/'Library').mkdir(parents=True)
        (profile/'Library/FinalShell').symlink_to(data,target_is_directory=True)
    (root/'blocked').write_text('deny')
    (root/'files/loop-only.txt').write_text('loop')
    shutil.copyfile(rt/'appinput/client.bin',inp/'finalshell.jar')
    shutil.copyfile(rt/'appinput/lib-run/bcprov.jar',inp/'lib-run/bcprov.jar')
    shutil.copyfile(envroot/'Pilot.jar',inp/'Pilot.jar')
    jars=inp/'Plugin Bundle.app/Contents/Resources'
    jars.mkdir(parents=True)
    for name in ('FSAgent.jar','asm-9.8.jar','jsch-2.28.9.jar'):shutil.copyfile(resources/name,jars/name)
    env={'HOME':str(profile),'CFFIXED_USER_HOME':str(profile),'USER':'fstest','LOGNAME':'fstest',
         'TMPDIR':str(tmp)+'/', 'PATH':'/usr/bin:/bin:/sbin:/usr/sbin','LANG':'en_US.UTF-8'}
    events=[]
    keys=[asyncssh.generate_private_key('ssh-ed25519'),asyncssh.generate_private_key('ssh-rsa',key_size=3072)]
    host=asyncssh.generate_private_key('ssh-ed25519')
    hostkeys=[host]
    if mode.startswith('known-rsa'):
        # The client already trusts this server's RSA host key. 'known-rsa' pins the Ed25519 key
        # in the binding, 'known-rsa-pinned' pins the RSA key the client will actually see.
        older=asyncssh.generate_private_key('ssh-rsa',key_size=3072)
        hostkeys.append(older)
        (data/'knownhosts.json').write_text(json.dumps({'host_list':[{'marker':'','host':'[127.0.0.1]:54982','type':'ssh-rsa',
            'key':older.export_public_key().split()[1].decode()}]},separators=(',',':')))
    (inp/'host.pub').write_bytes(host.export_public_key())
    port=54983 if mode=='rsa' else 54982
    account='second' if mode=='rsa' else 'fstest'
    chosen=keys[port-54982]
    name=uuid.uuid4().hex
    profileRow={'id':name,'name':'Fixture','conection_type':100,'host':'127.0.0.1','user_name':account,'password':stored if saved else '',
        'port':port,'authentication_type':1 if saved else 2,'auto_login':True,'encoding':'UTF-8',
        'create_time':int(time.time()*1000),'accelerate':False,'enable_exec_channel':True}
    (conn/(name+'_connect_config.json')).write_text(json.dumps(profileRow))
    text='FinalShell Agent routes v1\n'
    for n,key in enumerate(keys):
        fp=key.get_fingerprint('sha256') if mode!='missing' else asyncssh.generate_private_key('ssh-ed25519').get_fingerprint('sha256')
        hp=host.get_fingerprint('sha256') if mode!='bad-pin' else keys[0].get_fingerprint('sha256')
        who=('fstest','second')[n] if mode not in ('unbound','password') else 'unrelated'
        if mode=='editor':continue
        if mode=='cancel-pin':hp=''
        if mode=='known-rsa-pinned':hp=older.get_fingerprint('sha256')
        text+=f'127.0.0.1\t{54982+n}\t{who}\t{fp}\t{key.algorithm.decode()}\t{hp}\n'
    (state/'bindings.v1').write_text(text)
    class Server(asyncssh.SSHServer):
        def begin_auth(self,user):return True
        def public_key_auth_supported(self):return True
        def validate_public_key(self,user,key):
            ok=user==account and key.public_data==chosen.public_data
            events.append('offer' if ok else 'WRONG')
            return ok and mode!='rejected'
        def password_auth_supported(self):return saved
        def validate_password(self,user,word):
            ok=mode=='password' and user==account and word==secret
            events.append('pw' if ok else 'WRONG')
            return ok
        def auth_completed(self):events.append('auth')
    async def terminal(p):
        if p.command:await asyncio.sleep(.35)
        else:
            events.append('shell');p.stdout.write('FINAL SHELL AGENT · LOCAL TEST\r\n')
            await asyncio.sleep(18)
        p.exit(0)
    class Files(asyncssh.SFTPServer):
        def __init__(self,ch):super().__init__(ch,chroot=str(root/'files'))
        async def scandir(self,p):
            events.append('sftp')
            async for e in super().scandir(p):yield e
    async def packet(reader):
        header=await reader.readexactly(4)
        n=int.from_bytes(header,'big')
        if not 0<n<131072:raise ValueError()
        return header+await reader.readexactly(n)
    async def proxy(reader,writer):
        other=None
        try:
            back,other=await asyncio.open_unix_connection(str(real))
            while True:
                q=await packet(reader)
                if q[4] not in (11,13):
                    events.append('INVALID');return
                if q[4]==13 and mode.startswith('stall'):
                    # 1Password never answers. Wait for the client to give up and hang up.
                    events.append('stalled');await reader.read(1);events.append('hangup');return
                if q[4]==13 and mode=='denied':
                    events.append('denied');writer.write(bytes([0,0,0,1,5]));await writer.drain();continue
                events.append('list' if q[4]==11 else 'sign')
                other.write(q);await other.drain();writer.write(await packet(back));await writer.drain()
        except (asyncio.IncompleteReadError,OSError):pass
        finally:
            writer.close()
            if other:other.close()
    p=subprocess.Popen(['/usr/bin/ssh-agent','-D','-a',real],env=env,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    try:
        for _ in range(90):
            if real.is_socket():break
            await asyncio.sleep(.02)
        for key in keys:
            subprocess.run(['/usr/bin/ssh-add','-t','90','-'],input=key.export_private_key(),env={**env,'SSH_AUTH_SOCK':str(real)},capture_output=True,check=True)
        # 'offline' and 'wake': nothing listens on the agent socket, as when 1Password is not running.
        # In 'wake' the agent comes up once the plugin has asked for 1Password to be opened.
        asleep=mode in ('offline','wake')
        upstream=await asyncio.start_unix_server(proxy,str(real.with_name('disabled.sock') if asleep else agent))
        late=[]
        async def waker():
            while not (state/'wake.requested').exists():await asyncio.sleep(.1)
            late.append(await asyncio.start_unix_server(proxy,str(agent)))
        waking=asyncio.create_task(waker()) if mode=='wake' else None
        server=await asyncssh.listen('127.0.0.1',port,config=None,server_factory=Server,server_host_keys=hostkeys,
            process_factory=terminal,sftp_factory=Files,allow_scp=False,login_timeout=28)
        java=jre/'bin/java'
        policy=(project/'mac-loop/client.sb').read_text().replace('localhost:54982',f'localhost:{port}').replace('(subpath (param "HOME"))','(subpath (param "STATE"))')
        vars={'ROOT':root,'INPUT':inp,'TEMP':tmp,'JDK':jre,'JAVA':java,'SOCK':agent,'STATE':state}
        if mode=='alias':
            # Let the sandbox reach the redirected socket, so only the plugin's own check can stop it.
            vars['SOCK']=elsewhere/'agent.sock';vars['ALIAS']=agent
            policy=policy.replace('(remote unix-socket (path (param "SOCK")))','(remote unix-socket (path (param "SOCK"))) (remote unix-socket (path (param "ALIAS")))')
            assert '(param "ALIAS")' in policy
        if mode=='shared':
            vars['DATA']=data;policy+='\n(allow file-read* file-write* (subpath (param "DATA")))\n'
        params=[v for k,x in vars.items() for v in ('-D',k+'='+str(x))]
        cp=':'.join(str((inp if 'finalshell' in k or 'bcprov' in k else jars)/k) for k in ('FSAgent.jar','asm-9.8.jar','jsch-2.28.9.jar','finalshell.jar','lib-run/bcprov.jar'))
        cmd=['/usr/bin/sandbox-exec',*params,'-p',policy,java,'-XX:-UsePerfData','-Xmx768m','-Duser.home='+str(profile),
            '-Djava.io.tmpdir='+str(tmp),'-Djava.util.prefs.userRoot='+str(profile),'-Duser.language=zh','-Duser.country=CN',
            '-Dfsagent.client='+str(inp/'finalshell.jar'),'-Dfsagent.base='+str(root),
            '-Dit.mode='+mode,'-Xdock:name=FS Agent · 隔离测试','-javaagent:'+str(inp/'Pilot.jar'),
            '-javaagent:'+str(jars/'FSAgent.jar'),'-cp',cp,'AgentEntry']
        proc=await asyncio.create_subprocess_exec(*cmd,env=env,cwd=profile,stdout=asyncio.subprocess.PIPE,stderr=asyncio.subprocess.STDOUT)
        try:out=(await asyncio.wait_for(proc.communicate(),34))[0].decode(errors='replace')
        finally:
            if proc.returncode is None:proc.kill();await proc.wait()
            if waking:waking.cancel()
            for extra in late:extra.close()
            server.close();upstream.close();await server.wait_closed();await upstream.wait_closed()
        (envroot/(mode+'.log')).write_text(out)
        ok=mode in ('ed','rsa','editor','shared','known-rsa-pinned','wake')
        # 'known-rsa': the client keeps using the host key type it already trusts, so the pinned
        # Ed25519 fingerprint does not match and nothing is sent to the agent.
        expect='connected' if ok or mode=='password' else 'bad-pin' if mode=='known-rsa' else mode
        passed=(proc.returncode==0 and 'CHECK sandbox' in out and 'CHECK native extension menu' in out and
                ('CHECK ephemeral host verified' in out)==(not mode.startswith('known-rsa')) and 'RESULT '+expect in out and not {'WRONG','INVALID'}.intersection(events))
        # 1Password is asked to open exactly once when nothing answers, and never otherwise.
        passed=passed and out.count('CHECK wake requested')==(1 if asleep else 0)
        if ok:
            passed=passed and events.count('auth')==1 and events.count('sign')==1 and {'shell','sftp'}.issubset(events)
        elif mode=='password':
            # Not bound: the saved password logs in as before and the agent is never asked.
            passed=passed and events.count('pw')==1 and events.count('auth')==1 and {'shell','sftp'}.issubset(events)
            passed=passed and not {'list','sign','offer'}.intersection(events)
        else:
            passed=passed and not {'sign','auth','shell','sftp'}.intersection(events)
            # 'password-block': bound, but the connection still says password. It is stopped with a
            # notice; neither the agent nor the saved password is used.
            if mode in ('bad-pin','unbound','known-rsa','password-block'):passed=passed and not events
            if mode.startswith('stall'):
                passed=passed and events.count('stalled')==1 and 'CHECK waiting hint shown' in out and 'CHECK signing request stopped' in out
            if mode=='denied':passed=passed and events.count('denied')==1
            if mode=='missing':passed=passed and events==['list']
            if mode in ('offline','alias'):passed=passed and not events
            if mode=='rejected':passed=passed and events[0:2]==['list','offer'] and set(events)=={'list','offer'}
        if mode=='editor':
            if (state/'editor.png').exists():shutil.copyfile(state/'editor.png',envroot/'editor.png')
            passed=passed and 'CHECK editor unbind only selected' in out and 'CHECK first host verified' in out and events.count('list')==3
            passed=passed and (state/'bindings.v1').read_text().endswith(host.get_fingerprint('sha256')+'\n')
        if mode=='cancel-pin':passed=passed and not events and (state/'bindings.v1').read_text()==text
        if mode=='shared':passed=passed and (profile/'Library/FinalShell').is_symlink() and (data/'config.json').is_file()
        print('PASS' if passed else 'FAIL',mode,'rc',proc.returncode,events[:16],flush=True)
        if not passed:
            print('\n'.join(l[:180] for l in out.splitlines() if l.startswith(('CHECK','RESULT','Caused by','Exception','Error','sandbox-exec:')))[:1000])
        return passed
    finally:
        if p.poll() is None:p.terminate();p.wait(timeout=4)
if __name__=='__main__':
    compile_pilot()
    tests=sys.argv[1:] or ['editor','cancel-pin','ed','rsa','rejected','offline','unbound','missing','bad-pin','password-block','denied','alias','shared','password','stall','stall-stop','known-rsa','known-rsa-pinned','wake']
    sys.exit(0 if all([asyncio.run(case(s)) for s in tests]) else 1)
