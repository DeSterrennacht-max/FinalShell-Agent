#!/bin/sh
# Host entry point. No Java or SSH executable is invoked on macOS.
set -eu
umask 077
cd "$(dirname "$0")/.."
[ "$(uname -s)" = Darwin ] && [ "$(uname -m)" = arm64 ] || exit 2
unset SSH_AUTH_SOCK JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS CLASSPATH
export LAB="$(mktemp -d /private/tmp/fs-vm.XXXXXXXX)"
mkdir -m 700 "$LAB/build"
echo "VM work area $LAB"
if [ -n "${INCLUDE_INPUTS:-}" ]; then
    # Optional rebuild from four known input files. No config directories in the image.
    export OLD="$INCLUDE_INPUTS"
    python3 -IB vm/fetch.py
    python3 -IB vm/image.py --base
else
    (cd .offline && /usr/bin/shasum -a 256 -c ../vm/guest.sha256)
    cp .offline/Image .offline/base.zst "$LAB/build/"
    export OLD=/nonexistent
fi
/usr/bin/xcrun swiftc -module-cache-path "$LAB/build/cache" vm/Isolated.swift -o "$LAB/build/boot"
/usr/bin/codesign --sign - --entitlements vm/entitlements.plist "$LAB/build/boot"
if [ "$#" = 0 ]; then set -- control excluded host-miss offline key-miss deny server-refusal allow; fi
sh vm/batch.sh "$@"
python3 -IB vm/verify.py "$@"
