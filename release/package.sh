#!/bin/sh
# Build in a new workspace; never install from this script.
set -eu
umask 077
cd "$(dirname "$0")/.."
unset SSH_AUTH_SOCK JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS CLASSPATH
: "${M:?provide an empty staging directory}"
export RT="$PWD/.offline/mac/rt" JDK="$PWD/.offline/mac/rt/jdk/Contents/Home"
export HOME="$M/home" CFFIXED_USER_HOME="$M/home" TMPDIR="$M/tmp/"
mkdir -p "$M/home" "$M/tmp" "$M/cache"
export CACHE="${CACHE:-$M/cache}"
if [ ! -f "$M/finalshell.jar" ]; then cp "$RT/appinput/client.bin" "$M/finalshell.jar"; fi
check() { echo "$1  $2" | /usr/bin/shasum -a 256 -c -; }
check 0454247139b3355d603b5039f19aca5b2300aa8841108e1e2696272d04cbe3b1 "$M/finalshell.jar"
check c474d2eaebc8b7d9ff019d9bec37ede5d8d9a102ceae5fcec39b79cee0402c98 "$RT/lib/jsch-2.28.9.jar"
check 876eab6a83daecad5ca67eb9fcabb063c97b5aeb8cf1fca7a989ecde17522051 "$RT/lib/asm-9.8.jar"
sh release/plugin.sh
if [ ! -d "$M/runtime" ];then sh release/runtime.sh;fi
if [ ! -f "$M/Agent.icns" ];then
    mkdir "$M/Agent.iconset"
    xcrun swiftc -module-cache-path "$CACHE" release/mac/Icon.swift -o "$M/icon"
    "$M/icon" "$M/Agent.iconset"
    iconutil --convert icns "$M/Agent.iconset" -o "$M/Agent.icns"
fi
OUT="$(mktemp -d "$M/candidate.XXXXXXXX")"
PAYLOAD="$OUT/FinalShell Agent.app/Contents"
RES="$PAYLOAD/Resources"
mkdir -p "$PAYLOAD/MacOS" "$RES"
xcrun swiftc -O -target arm64-apple-macos14.0 -module-cache-path "$CACHE" release/mac/Lifecycle.swift release/mac/main.swift -o "$PAYLOAD/MacOS/Manager"
xcrun swiftc -emit-library -O -target arm64-apple-macos14.0 -module-cache-path "$CACHE" release/mac/AgentFocus.swift -o "$RES/AgentFocus.dylib"
codesign --force --sign - --timestamp=none "$RES/AgentFocus.dylib"
cp "$M/FSAgent.jar" "$RT/lib/asm-9.8.jar" "$RT/lib/jsch-2.28.9.jar" "$M/Agent.icns" "$RES/"
cp -Rc "$M/runtime" "$RES/runtime"
cp -Rc release/notices "$RES/Notices"
# Use the notices from the verified jar, normalizing trailing spaces.
for notice in LICENSE.txt LICENSE.jBCrypt.txt LICENSE.JZlib.txt; do
    /usr/bin/unzip -p "$RT/lib/jsch-2.28.9.jar" "META-INF/$notice" | sed -E 's/[[:blank:]]+$//' > "$RES/Notices/JSch-$notice"
    test -s "$RES/Notices/JSch-$notice"
done
cp "$RT/jdk/Contents/Home/NOTICE" "$RES/Notices/Temurin.txt"
cat > "$PAYLOAD/Info.plist" <<'INFO'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleIdentifier</key><string>local.fsagent.manager</string>
<key>CFBundleExecutable</key><string>Manager</string>
<key>CFBundleIconFile</key><string>Agent</string>
<key>CFBundleName</key><string>FinalShell Agent</string>
<key>CFBundleDisplayName</key><string>FinalShell Agent</string>
<key>CFBundleVersion</key><string>10002</string>
<key>CFBundleShortVersionString</key><string>1.0.0</string>
<key>FSAgentProduct</key><string>FSAgent.local.v1</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>LSMinimumSystemVersion</key><string>14.0</string>
<key>CFBundleDevelopmentRegion</key><string>zh_CN</string>
<key>NSHighResolutionCapable</key><true/>
</dict></plist>
INFO
/usr/bin/plutil -lint "$PAYLOAD/Info.plist"
/usr/bin/codesign --sign - --timestamp=none "$OUT/FinalShell Agent.app"
/usr/bin/codesign --verify --deep --strict "$OUT/FinalShell Agent.app"
echo "$OUT" > "$M/current"
echo "Local package verified: $OUT"
