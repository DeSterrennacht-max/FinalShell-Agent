"""Loopback-only fixture for supervised real-usage tests. It never runs a command.

Listens on 127.0.0.1 only. Accepts public-key logins for one fixed test account, shows a
fixed greeting, echoes typed characters and serves one sample folder over SFTP. Any key is
accepted for that account because nothing behind the login is real; the signature is still
verified, so a login proves that the client obtained a valid signature for the offered key.
"""
import asyncio, os, stat, sys, time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / '.offline' / 'mac' / 'lib'))
import asyncssh

HOST, PORT, ACCOUNT = '127.0.0.1', 54982, 'fstest'
work = Path(os.environ['FSA_WORK']).resolve()
seconds = int(os.environ.get('FSA_SECONDS', '2400'))
info = work.stat()
if (sys.platform != 'darwin' or os.getuid() == 0 or info.st_uid != os.getuid()
        or stat.S_IMODE(info.st_mode) & 0o077 or not 0 < seconds <= 7200):
    sys.exit('Private work folder and a bounded run time are required')
os.umask(0o077)
files = work / 'files'
files.mkdir(exist_ok=True)
(files / 'loop-only.txt').write_text('Local test file\n')
count = 0


def log(text):
    print(time.strftime('%H:%M:%S'), text, flush=True)


class Server(asyncssh.SSHServer):
    def connection_made(self, conn):
        global count
        count += 1
        self.number, self.done = count, False
        log(f'#{self.number} CONNECT')

    def begin_auth(self, username):
        log(f'#{self.number} BEGIN ' + ('test account' if username == ACCOUNT else 'other account'))
        return True

    def public_key_auth_supported(self):
        return True

    def password_auth_supported(self):
        return False

    def kbdint_auth_supported(self):
        return False

    def validate_public_key(self, username, key):
        accepted = username == ACCOUNT
        # Only the key type and a short tail of its fingerprint are logged.
        tail = key.get_fingerprint('sha256')[-6:]
        log(f'#{self.number} ' + (f'OFFER {key.get_algorithm()} ...{tail}' if accepted else 'REFUSED account'))
        return accepted

    def auth_completed(self):
        self.done = True
        log(f'#{self.number} AUTH ok')

    def connection_lost(self, exc):
        state = 'CLOSED' if self.done else 'CLOSED before login'
        log(f'#{self.number} {state}' + (f' ({type(exc).__name__})' if exc else ''))


async def terminal(process):
    if process.command is not None:
        await asyncio.sleep(.4)  # every exec request is ignored, including client monitoring
        process.exit(0)
        return
    log('SHELL opened')
    process.stdout.write('LOCAL TEST SERVER - LOGIN OK\r\n'
                         '本机测试服务：这里不执行任何命令。\r\n'
                         '输入 drop 再按回车，可以模拟一次断线。\r\n')
    typed = ''
    while True:
        try:
            data = await process.stdin.read(64)
        except (asyncssh.TerminalSizeChanged, asyncssh.BreakReceived, asyncssh.SignalReceived):
            continue
        if not data:
            break
        process.stdout.write(data.replace('\r', '\r\n'))
        typed = (typed + data)[-16:]
        if data.endswith(('\r', '\n')):
            if typed.strip().endswith('drop'):
                # Cut the connection without a clean SSH goodbye, like a network failure.
                log('DROP requested from the terminal')
                process.get_extra_info('connection').abort()
                return
            typed = ''
    process.exit(0)


class Files(asyncssh.SFTPServer):
    def __init__(self, channel):
        log('SFTP opened')
        super().__init__(channel, chroot=str(files))

    def open(self, path, pflags, attrs):
        name = os.path.basename(path.decode('utf-8', 'replace'))
        log('SFTP ' + ('write ' if pflags & asyncssh.constants.FXF_WRITE else 'read ') + name)
        return super().open(path, pflags, attrs)


async def main():
    stored = work / 'host_key'
    if stored.exists():
        host = asyncssh.read_private_key(str(stored))
    else:
        host = asyncssh.generate_private_key('ssh-ed25519')
        host.write_private_key(str(stored))
    server = await asyncssh.listen(HOST, PORT, config=None, server_factory=Server, server_host_keys=[host],
                                   process_factory=terminal, sftp_factory=Files, allow_scp=False,
                                   agent_forwarding=False, x11_forwarding=False, login_timeout=180)
    prints = host.get_fingerprint('sha256') + '\n' + host.get_fingerprint('md5') + '\n'
    (work / 'fingerprint.txt').write_text(prints)
    log(f'READY {HOST}:{PORT} account {ACCOUNT}, stops after {seconds} s')
    print(prints, end='', flush=True)
    try:
        await asyncio.sleep(seconds)
    finally:
        server.close()
        await server.wait_closed()
        log('STOPPED')


if __name__ == '__main__':
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        sys.exit(130)
