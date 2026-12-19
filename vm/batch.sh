#!/bin/sh
set -eu
umask 077
: "${LAB:?need staging path}"
cd "$(dirname "$0")/.."
for scenario in "$@"; do
   export SCENARIO="$scenario"
   python3 -IB vm/image.py
   log="$LAB/build/$scenario.log"
   "$LAB/build/boot" "$LAB/build/Image" "$LAB/build/guest.img" > "$log"
   grep -E '^(VMTEST|FIXTURE|PLUGIN|CHECK|GUEST_EXIT|VM_STOP)|error:|Exception:|Error:' "$log" | grep -v 'config.json' | tail -28
done
