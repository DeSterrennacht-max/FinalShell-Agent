set -eu
test "$(hostname)" = fsvm
test "$(ls /sys/class/net)" = lo
test "$(id -u)" = 1000
test "$HOME" = /home/test
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
export SSH_AUTH_SOCK=/run/agent/lab.sock
export DISPLAY=:51
umask 077
Xvfb :51 -nolisten tcp -screen 0 1440x900x24 >/work/x.log 2>&1 &
sleep .3
fluxbox >/work/wm.log 2>&1 &
export CLASSPATH='/lab/app/*:/lab/lib/*:/work/classes'
mkdir -p classes ~/.finalshell/conn ~/.ssh
python3 -IB /lab/tests/service.py &
for i in $(seq 1 60); do if grep -qs READY events; then break; fi; sleep .1; done
grep -q READY events

mkdir extension
javac -proc:none -d extension /lab/src/*.java
echo 'Premain-Class: NativeAgent' > manifest.mf
jar --create --file native.jar --manifest manifest.mf --date=2026-12-18T00:00:00Z -C extension .
scenario=$(cat /lab/scenario)
echo "VMTEST $scenario"
sha256sum native.jar
agent="-javaagent:/work/native.jar"
if [ "$scenario" = "control" ]; then agent=""; fi
if [ "$scenario" = "allow" ]; then
  echo "ARTIFACT_BEGIN"
  base64 native.jar
  echo "ARTIFACT_END"
fi
javac -proc:none -d classes /lab/tests/*.java
timeout 38 java $agent -Duser.language=zh -Duser.country=CN -Djava.net.preferIPv4Stack=true -Duser.home=/home/test -Djava.awt.headless=false -Dsun.java2d.opengl=false -XX:ActiveProcessorCount=3 Driver
