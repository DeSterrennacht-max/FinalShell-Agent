#!/bin/sh
# This launcher never opens the installed FinalShell application.
set -eu
umask 077
unset SSH_AUTH_SOCK JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS CLASSPATH PYTHONPATH PYTHONHOME
cd "$(dirname "$0")"
test "$(uname -s)" = Darwin
case "$#" in
    0) mode=onepassword ;;
    1) [ "$1" = fixture ] || exit 2; mode=fixture ;;
    *) exit 2 ;;
esac
printf '\nFinalShell · 本机回环签名测试\n'
printf '临时服务只在 127.0.0.1:54982 监听，不执行任何系统命令。\n'
if [ "$mode" = onepassword ]; then
    printf '将使用 1Password Agent 唯一提供的 Ed25519 公钥，请先确认你愿意用这把密钥测试。\n'
    printf '仅批准本次预期的请求。若密钥或请求方异常，请拒绝。请勿在此输入任何密码。\n'
    printf '准备好按指纹后按回车启动，按 Control-C 取消。'
    IFS= read -r ready
    [ -z "$ready" ] || exit 1
    /usr/bin/open -g -a /Applications/1Password.app
    sleep 2
fi
export TARGET="$(/usr/bin/mktemp -d /private/tmp/fs-direct.XXXXXXXX)"
export OLD="$TARGET/runtime"
[ -f ../.offline/mac/rt/appinput/client.bin ] || exit 3
/bin/cp -Rc ../.offline/mac/rt "$OLD"
/usr/bin/codesign --verify --strict "$OLD/jdk/Contents/Home/bin/java"
/usr/bin/codesign --verify --strict "$OLD/jdk/Contents/Home/bin/javac"
exec /Library/Frameworks/Python.framework/Versions/3.12/bin/python3 -IBS run.py "$mode"
