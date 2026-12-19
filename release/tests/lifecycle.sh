#!/bin/sh
set -eu
umask 077
dir=$(mktemp -d "$M/lifecycle.XXXXXXXX")
APP="$CANDIDATE/FinalShell Agent.app"
mkdir "$dir/prior" "$dir/broken" "$dir/input" "$dir/input/lib-run"
cp -c "$RT/appinput/client.bin" "$dir/input/finalshell.jar"
cp -c "$RT/appinput/lib-run/bcprov.jar" "$dir/input/lib-run/bcprov.jar"
cp -Rc "$APP" "$dir/prior/FinalShell Agent.app"
cp -Rc "$APP" "$dir/broken/FinalShell Agent.app"
plutil -replace CFBundleShortVersionString -string 0.9.9 "$dir/prior/FinalShell Agent.app/Contents/Info.plist"
codesign --force --sign - --timestamp=none "$dir/prior/FinalShell Agent.app"
printf 'broken' >> "$dir/broken/FinalShell Agent.app/Contents/Resources/FSAgent.jar"
xcrun swiftc -target arm64-apple-macos14.0 -module-cache-path "$CACHE" release/mac/Lifecycle.swift release/tests/LifecycleTests.swift -o "$dir/testing"
export HOME="$dir" CFFIXED_USER_HOME="$dir" TMPDIR="$dir/"
/usr/bin/sandbox-exec -D TEMP="$dir" -p '(version 1)(allow default)
    (deny file-write* network* user-preference-write user-preference-read appleevent-send)
    (deny file-read* (subpath "/Users") (subpath "/Applications") (subpath "/Volumes"))
    (allow file-write* (subpath (param "TEMP")) (literal "/dev/null"))' \
  "$dir/testing" "$dir" "$APP" "$dir/prior/FinalShell Agent.app" "$dir/broken/FinalShell Agent.app"
