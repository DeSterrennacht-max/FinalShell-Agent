#!/bin/sh
set -eu
umask 077
: "${JDK:?}" "${M:?}"
export HOME="$M/home" CFFIXED_USER_HOME="$M/home" TMPDIR="$M/tmp/"
"$JDK/bin/jlink" -J-Duser.home="$HOME" -J-XX:-UsePerfData \
   --add-modules java.se,jdk.crypto.ec,jdk.charsets,jdk.localedata,jdk.unsupported,jdk.net,jdk.security.auth,jdk.zipfs,jdk.naming.dns,jdk.management,jdk.crypto.cryptoki,jdk.unsupported.desktop \
   --no-man-pages --no-header-files --strip-debug --compress=zip-6 \
   --output "$M/runtime"
du -sh "$M/runtime"
