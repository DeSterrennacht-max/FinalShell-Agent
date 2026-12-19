"""One supervised, loopback-only macOS test. Never starts or modifies an installed client."""
import os, sys, asyncio, subprocess, time, stat, hashlib, base64, json, uuid, tempfile, shutil, re, resource
from pathlib import Path
HERE=Path(__file__).resolve().parent
SOURCE=HERE.parent/'src'
OLD=Path(os.environ['OLD']).resolve()
TARGET=Path(os.environ['TARGET']).resolve()
if sys.platform!='darwin' or not re.fullmatch('/private/tmp/fs-direct\\.[a-zA-Z0-9]+',str(TARGET)):
    sys.exit('Private staging directory required')
if (TARGET.stat().st_mode&0o077) or TARGET.stat().st_uid!=os.getuid():sys.exit('Insecure staging')
if sys.argv[1:] not in (['fixture'],['onepassword']):sys.exit('Choose fixture or onepassword')
live=sys.argv[1:]==['onepassword']
resource.setrlimit(resource.RLIMIT_CORE,(0,0))
os.umask(0o077)
root=Path(tempfile.mkdtemp(dir=TARGET,prefix='case-'))
inputs=root/'input'
home=root/'home'
temp=root/'tmp'
jdk=OLD/'jdk/Contents/Home'
for d in (inputs,home,temp,root/'server',root/'build',root/'extension',root/'compile',inputs/'driver'):d.mkdir()
(root/'blocked').write_text('sandbox canary')
sock=(Path.home()/'Library/Group Containers/2BUA8C4S2C.com.1password/t/agent.sock') if live else root/'fixture.sock'
safeenv={'PATH':'/usr/bin:/bin:/usr/sbin:/sbin','HOME':str(home),'TMPDIR':str(temp)+'/', 'CFFIXED_USER_HOME':str(home),'USER':'fstest','LOGNAME':'fstest','LANG':'en_US.UTF-8'}
assert os.getuid()!=0
events=[]
def report(msg):
    labels={
        "CHECK host adapter built":"已构建本机专用测试插件",
        "CHECK sandbox active and temporary home verified":"已核验沙盒和临时目录",
        "CHECK ephemeral host verified":"已核对本机临时服务的主机指纹",
        "CHECK signature requested":"请查看 1Password 的授权请求，用 Touch ID 批准本次签名。" if live else "正在使用一次性测试密钥",
        "CHECK signature response":"Agent 已返回签名",
        "CHECK no signature":"Agent 没有返回签名",
        "SERVER authenticated":"本机 SSH 服务认证成功",
        "CHECK native SFTP file shown":"原生文件面板已显示测试文件",
        "CHECK stopped":"临时测试已结束",
    }
    print(msg,labels.get(msg,''),flush=True)
    events.append(msg)
def build():
    for f,dest,digest in [
            ('appinput/client.bin','finalshell.jar','0454247139b3355d603b5039f19aca5b2300aa8841108e1e2696272d04cbe3b1'),
            ('appinput/lib-run/bcprov.jar','bcprov.jar','ad3ae628f4459a8fecb5c1a142b5525ce5118817414f97efd92f5448a69180ff'),
            ('lib/asm-9.8.jar','asm.jar','876eab6a83daecad5ca67eb9fcabb063c97b5aeb8cf1fca7a989ecde17522051'),
            ('lib/jsch-2.28.9.jar','jsch.jar','c474d2eaebc8b7d9ff019d9bec37ede5d8d9a102ceae5fcec39b79cee0402c98')]:
        data=(OLD/f).read_bytes()
        if hashlib.sha256(data).hexdigest()!=digest:sys.exit('Input digest mismatch')
        (inputs/dest).write_bytes(data)
    # Generate a distinct lab variant. Leave the Linux-only build and its guard intact.
    gen=root/'compile'
    s=(SOURCE/'NativeAgent.java').read_text()
    s=s.replace('Path.of("/lab/app/finalshell.jar")','com.MacGuard.INPUT.resolve("finalshell.jar")')
    s=s[:s.index('        if (!"Linux"')]+'''        com.MacGuard.verify();
        if(!HASH.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(APP)))))
            throw new SecurityException("Unknown application jar");
'''+s[s.index('        runtime.addTransformer'):]
    (gen/'NativeAgent.java').write_text(s)
    s=(SOURCE/'AgentKeys.java').read_text().replace('Path.of("/run/agent/lab.sock")','MacGuard.SOCKET')
    s=s.replace('Path.of("/work", name)','MacGuard.INPUT.resolve(name)')
    s=s.replace('Base64.getDecoder().decode(pin("chosen.pub"))','Base64.getDecoder().decode(Files.readString(MacGuard.INPUT.resolve("selection")))')
    s=s.replace('Arrays.equals(id.getPublicKeyBlob(), selected)','MacGuard.matches(id.getPublicKeyBlob(), selected)')
    s=s.replace('byte[] reply = id.getSignature(request, alg);','MacGuard.beforeSign(); byte[] reply = id.getSignature(request, alg);')
    s=s.replace('if (reply == null || reply.length == 0) throw new SecurityException("Agent declined");','''if (reply == null || reply.length == 0) {
                System.out.println("CHECK no signature");
                throw new SecurityException("Agent declined");
            }
            System.out.println("CHECK signature response");''')
    (gen/'AgentKeys.java').write_text(s)
    def run(cmd):
        subprocess.run(cmd,cwd=root,stdout=subprocess.DEVNULL,stderr=subprocess.PIPE,env={**safeenv,'JAVA_TOOL_OPTIONS':'-Duser.home='+str(root/'build')+' -Djava.io.tmpdir='+str(temp)+' -XX:-UsePerfData'},check=True,timeout=45)
    javac=[jdk/'bin/javac','-proc:none','-cp',str(inputs)+'/*']
    run(javac+['-d',root/'extension',gen/'NativeAgent.java',gen/'AgentKeys.java',SOURCE/'AgentPublicKey.java',HERE/'MacGuard.java'])
    (gen/'manifest.mf').write_text('Premain-Class: NativeAgent\n')
    run([jdk/'bin/jar','cfm',inputs/'mac-test.jar',gen/'manifest.mf','-C',root/'extension','.'])
    run(javac+['-d',inputs/'driver',HERE/'LocalDriver.java'])
    report('CHECK host adapter built')
def command():
    java=jdk/'bin/java'
    cfg={'ROOT':root,'INPUT':inputs,'JDK':jdk.parent.parent,'JAVA':java,'SOCK':sock,'HOME':home,'TEMP':temp}
    params=[v for k,x in cfg.items() for v in ('-D',k+'='+str(x))]
    return ['/usr/bin/sandbox-exec',*params,'-f',HERE/'client.sb',java,'-Xmx768m','-XX:-UsePerfData','-Duser.home='+str(home),'-Djava.io.tmpdir='+str(temp),'-Djava.util.prefs.userRoot='+str(home),'-Duser.name=fstest','-Duser.language=zh','-Duser.country=CN','-Djava.net.preferIPv4Stack=true','-Dapple.awt.application.name=FinalShell Local Test','-Xdock:name=FinalShell Local Test','-javaagent:'+str(inputs/'mac-test.jar'),'-cp',str(inputs)+'/*:'+str(inputs/'driver'),'LocalDriver']
def setup():
    if not sock.is_socket() or sock.is_symlink() or sock.stat().st_uid!=os.getuid():raise RuntimeError('Agent is not available')
    result=subprocess.run(['/usr/bin/ssh-add','-L'],capture_output=True,env={**safeenv,'SSH_AUTH_SOCK':str(sock)},timeout=10)
    rows=result.stdout.splitlines()
    if result.returncode or len(rows)!=1 or not rows[0].startswith(b'ssh-ed25519 '):raise RuntimeError('Requires exactly one Ed25519 identity')
    key=asyncssh.import_public_key(rows[0])
    (inputs/'selection').write_bytes(base64.b64encode(hashlib.sha256(key.public_data).digest()))
    (inputs/'socket.path').write_text(str(sock))
    (inputs/'allow-once').write_text('loopback')
    config=home/'Library/FinalShell/conn'
    config.mkdir(parents=True)
    rid=uuid.uuid4().hex
    profile={'id':rid,'name':'Local-Agent-Test','host':'127.0.0.1','port':54982,'user_name':'fstest','authentication_type':2,'auto_login':True,'create_time':int(time.time()*1000),'conection_type':100,'encoding':'UTF-8','accelerate':False,'password':'','enable_exec_channel':True}
    (config/(rid+'_connect_config.json')).write_text(json.dumps(profile))
    (root/'server'/'loop-only.txt').write_text('Local agent test\n')
    return key.public_data
sys.path.insert(0,str(HERE.parent/'.offline'/'mac'/'lib'))
import asyncssh
class Server(asyncssh.SSHServer):
    def __init__(self,identity):
        self.selected=identity
    def begin_auth(self,user):return True
    def public_key_auth_supported(self):return True
    def validate_public_key(self,user,key):
        ok=user=='fstest' and key.public_data==self.selected
        report('SERVER selected key' if ok else 'SERVER refused unexpected key')
        return ok
    def auth_completed(self):report('SERVER authenticated')
    def connection_lost(self,exc):
        report('SERVER closed')
        if 'SERVER authenticated' not in events:
            (inputs/'session-ended').touch()
async def shell(p):
    if p.command:
        await asyncio.sleep(.4)
    else:
        report('SERVER terminal')
        p.stdout.write('LOCAL_AGENT_LOGIN_OK\r\n')
        while True:
            try:more=await p.stdin.read(64)
            except asyncssh.TerminalSizeChanged:continue
            if not more:break
            p.stdout.write('LOCAL_ECHO_OK\r\n')
    p.exit(0)
class SampleFiles(asyncssh.SFTPServer):
    def __init__(self,ch):
        super().__init__(ch,chroot=str(root/'server'))
    async def scandir(self,path):
        report('SERVER SFTP list')
        async for entry in super().scandir(path):yield entry
async def consume(proc):
    while True:
        data=await proc.stdout.readline()
        if not data:return
        msg=data.decode(errors='replace').strip()
        if msg.startswith(('PLUGIN ','CHECK ')) and not msg.startswith('CHECK window'):
            report(msg[:160])
async def test():
    identity=setup()
    host=asyncssh.generate_private_key('ssh-ed25519')
    (inputs/'host.pub').write_bytes(host.export_public_key())
    listener=await asyncssh.listen('127.0.0.1',54982,config=None,server_factory=lambda:Server(identity),server_host_keys=[host],process_factory=shell,sftp_factory=SampleFiles,allow_scp=False,login_timeout=135)
    report('SERVER loopback only')
    try:
        proc=await asyncio.create_subprocess_exec(*command(),cwd=root,env={**safeenv,'SSH_AUTH_SOCK':str(sock)},stdout=asyncio.subprocess.PIPE,stderr=asyncio.subprocess.STDOUT,limit=1024*1024)
        try:
            await asyncio.wait_for(consume(proc),150)
            rc=await proc.wait()
        finally:
            if proc.returncode is None:proc.kill();await proc.wait()
    finally:
        listener.close()
        await listener.wait_closed()
    required=['CHECK sandbox active and temporary home verified','CHECK native double click','CHECK ephemeral host verified','CHECK signature requested','CHECK signature response','SERVER authenticated','PLUGIN native authentication accepted','SERVER terminal','SERVER SFTP list','CHECK native SFTP file shown','CHECK client finish']
    if rc or not all(s in events for s in required) or events.count('CHECK signature requested')!=1 or events.count('SERVER authenticated')!=1:
        print('未通过完整验证。没有自动重试。',flush=True);return 1
    print('通过：本机 SSH 签名认证和 SFTP 目录读取。授权是否用了指纹请以本人所见为准。',flush=True)
    report('PASS '+('1PASSWORD' if live else 'FIXTURE')+' native terminal and SFTP')
    return 0
def main():
    build()
    tmp=None
    try:
        if not live:
            tmp=subprocess.Popen(['/usr/bin/ssh-agent','-D','-a',sock],cwd=root,env=safeenv,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
            for _ in range(100):
                if sock.is_socket():break
                time.sleep(.025)
            k=asyncssh.generate_private_key('ssh-ed25519')
            subprocess.run(['/usr/bin/ssh-add','-t','180','-'],input=k.export_private_key(),env={**safeenv,'SSH_AUTH_SOCK':str(sock)},capture_output=True,timeout=8,check=True)
            del k
        return asyncio.run(test())
    finally:
        if tmp and tmp.poll() is None:tmp.terminate();tmp.wait(timeout=4)
        report('CHECK stopped')
if __name__=='__main__':
    try:sys.exit(main())
    except KeyboardInterrupt:sys.exit(130)
    except Exception as e:
        print('测试终止，请检查 1Password 是否运行、仅提供一把 Ed25519 公钥，以及测试端口是否空闲。',type(e).__name__)
        sys.exit(1)
