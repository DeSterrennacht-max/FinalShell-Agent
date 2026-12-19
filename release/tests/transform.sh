#!/bin/sh
# Static check only. Compiles the plugin and inspects the transformed session class.
# Starts no client and opens no window, socket or agent connection.
set -eu
umask 077
cd "$(dirname "$0")/../.."
unset SSH_AUTH_SOCK JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS CLASSPATH
RT="$PWD/.offline/mac/rt"
JDK="$RT/jdk/Contents/Home"
W="$(/usr/bin/mktemp -d "${FSA_TMP:-/private/tmp}/fsa-static.XXXXXXXX")"
mkdir "$W/home" "$W/tmp" "$W/classes"
cp "$RT/appinput/client.bin" "$W/finalshell.jar"
echo "0454247139b3355d603b5039f19aca5b2300aa8841108e1e2696272d04cbe3b1  $W/finalshell.jar" | /usr/bin/shasum -a 256 -c - >/dev/null
export HOME="$W/home" CFFIXED_USER_HOME="$W/home" TMPDIR="$W/tmp/"
"$JDK/bin/javac" -J-Duser.home="$W/home" -J-Djava.io.tmpdir="$W/tmp" -J-XX:-UsePerfData \
    --release 21 -encoding UTF-8 -proc:none -cp "$W/finalshell.jar:$RT/lib/*" -d "$W/classes" \
    release/java/*.java release/tests/TransformCheck.java
# The client jar is deliberately absent from the runtime class path.
"$JDK/bin/java" -XX:-UsePerfData -Djava.awt.headless=true -Duser.home="$W/home" -Djava.io.tmpdir="$W/tmp" \
    -Dfsagent.client="$W/finalshell.jar" -cp "$W/classes:$RT/lib/asm-9.8.jar" TransformCheck
