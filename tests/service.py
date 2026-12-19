"""Fixtures are created only in the disposable VM. No remote shell or real agent."""
import asyncio, os, json, time, uuid, subprocess, itertools, pathlib, sys
from pathlib import Path
import asyncssh
base=Path('/work')
if (os.uname().nodename!='fsvm' or os.getuid()!=1000 or Path.cwd()!=base or
        {p.name for p in Path('/sys/class/net').iterdir()}!={'lo'}):sys.exit('Guest only')
home=Path('/home/test')
case=Path('/lab/scenario').read_text().strip()
def event(tag):
    print('FIXTURE',tag,flush=True)
    with (base/'events').open('a') as f:f.write(tag+'\n')
keys=set()
class Server(asyncssh.SSHServer):
    def begin_auth(self,user):
        event('BEGIN' if user=='fstest' else 'WRONG_ACCOUNT')
        return True
    def public_key_auth_supported(self): return True
    def validate_public_key(self,user,key):
        if case=='server-refusal':
            event('SERVER_REJECT')
            return False
        allowed=user=='fstest' and key.public_data in keys
        event('OFFER' if allowed else 'WRONG_KEY')
        return allowed
    def auth_completed(self): event('AUTH')
    def connection_lost(self,exc):event('CLOSE' if exc is None else 'DROP_'+type(exc).__name__)
async def shell(p):
    if p.command:
        await asyncio.sleep(.4)  # ignore every exec request, including monitoring
    else:
        event('SHELL')
        p.stdout.write('NATIVE_VM_OK\r\n')
        buf=''
        while True:
            try: more=await p.stdin.read(64)
            except asyncssh.TerminalSizeChanged:continue
            if not more: break
            buf=(buf+more)[-80:]
            if 'vmecho' in buf:
                event('TERMINAL_INPUT');p.stdout.write('VM_ECHO_OK\r\n');buf=''
    p.exit(0)
class Sftp(asyncssh.SFTPServer):
    def __init__(self,ch):
        event('SFTP')
        super().__init__(ch,chroot='/work/data')
    async def scandir(self,path):
        event('READDIR')
        async for e in super().scandir(path):yield e
    def open(self,path,flags,attrs):
        event('SFTP_OPEN')
        return super().open(path,flags,attrs)
async def msg(reader):
    h=await reader.readexactly(4)
    n=int.from_bytes(h,'big')
    if not 0<n<=262144:raise ValueError()
    return h+await reader.readexactly(n)
async def trace(r,w):
    other=None
    try:
        resp,other=await asyncio.open_unix_connection('/run/agent/local.sock')
        while True:
            q=await msg(r)
            if q[4] not in (11,13):
                event('UNEXPECTED_AGENT_REQUEST');break
            if q[4]==13:
                if (base/'policy').read_text().strip()!='allow':
                    event('DENY')
                    w.write(bytes([0,0,0,1,5]));await w.drain();continue
                event('SIGN')
            else:event('LIST')
            other.write(q);await other.drain()
            ans=await msg(resp)
            w.write(ans);await w.drain()
    except (asyncio.IncompleteReadError,OSError,ValueError):pass
    finally:
        w.close()
        if other:other.close()
async def main():
    (base/'data').mkdir()
    (base/'data'/'vm-proof.txt').write_text('VM_SAMPLE\n')
    host=asyncssh.generate_private_key('ssh-ed25519')
    pin=asyncssh.generate_private_key('ssh-ed25519') if case=='host-miss' else host
    (base/'host.pub').write_bytes(pin.export_public_key())
    (base/'fingerprints').write_text('\n'.join(host.get_fingerprint(k) for k in ['sha256','md5']))
    (home/'.ssh'/'known_hosts').write_bytes(b'[127.0.0.1]:54982 '+host.export_public_key())
    proc=subprocess.Popen(['/usr/bin/ssh-agent','-D','-a','/run/agent/local.sock'],stdout=subprocess.DEVNULL)
    try:
        for i in range(80):
            if os.path.exists('/run/agent/local.sock'):break
            await asyncio.sleep(.03)
        for nm in ('other','chosen'):
            k=asyncssh.generate_private_key('ssh-ed25519')
            if nm=='chosen':keys.add(k.public_data)
            subprocess.run(['/usr/bin/ssh-add','-t','250','-'],env={'SSH_AUTH_SOCK':'/run/agent/local.sock','HOME':str(home)},input=k.export_private_key(),stdout=subprocess.DEVNULL,stderr=subprocess.PIPE,check=True)
            (base/(nm+'.pub')).write_bytes(k.export_public_key())
            del k
        if case=='key-miss':
            (base/'chosen.pub').write_bytes(asyncssh.generate_private_key('ssh-ed25519').export_public_key())
        if case!='offline':
            agent=await asyncio.start_unix_server(trace,'/run/agent/lab.sock')
        server=await asyncssh.listen('127.0.0.1',54982,config=None,server_factory=Server,server_host_keys=[host],process_factory=shell,sftp_factory=Sftp,allow_scp=False,login_timeout=50)
        (base/'policy').write_text('deny' if case=='deny' else 'allow')
        rid=uuid.uuid4().hex
        data={'id':rid,'name':'VM-Native','host':'127.0.0.1','port':54982,'user_name':'fstest','create_time':int(time.time()*1000),'type':100,'connect_type':1,'encoding':'UTF-8','authentication_type':2,'auto_login':True,'accelerate':False,'password':'','enable_exec_channel':True}
        if case=='excluded':data['user_name']='out-of-scope'
        (home/'.finalshell'/'conn'/(rid+'_connect_config.json')).write_text(json.dumps(data))
        event('READY')
        await asyncio.sleep(125)
    finally:
        proc.terminate()
asyncio.run(main())
