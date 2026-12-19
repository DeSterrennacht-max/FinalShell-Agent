#!/bin/sh
set -eu
umask 077
export HOME="$M/home" TMPDIR="$M/tmp/" CFFIXED_USER_HOME="$M/home"
OUTPUT="$(/usr/bin/mktemp -d "$M/compile.XXXXXXXX")"
mkdir "$OUTPUT/classes"
export JAVA_TOOL_OPTIONS="-Duser.home=$M/home -Djava.io.tmpdir=$M/tmp -XX:-UsePerfData"
"$JDK/bin/javac" --release 21 -encoding UTF-8 -proc:none -cp "$M/finalshell.jar:$RT/lib/*" -d "$OUTPUT/classes" release/java/*.java
printf 'Premain-Class: NativeAgent\nImplementation-Version: 1.0.0-rc.3\n' > "$OUTPUT/manifest.mf"
"$JDK/bin/jar" --create --file "$M/FSAgent.jar" --date=2026-12-18T00:00:00Z --manifest "$OUTPUT/manifest.mf" -C "$OUTPUT/classes" .
/usr/bin/shasum -a 256 "$M/FSAgent.jar"
