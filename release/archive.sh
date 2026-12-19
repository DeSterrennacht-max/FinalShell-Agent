#!/bin/sh
set -eu
umask 077
cd "$(dirname "$0")/.."
: "${M:?set private staging directory}"
source_dir=$(cat "$M/current")
name="FinalShell-Agent-1.0.0-rc.2-macOS-arm64"
drop=$(mktemp -d "$M/drop.XXXXXXXX")
root="$drop/$name"
mkdir "$root" "$drop/extracted"
cp -Rc "$source_dir/FinalShell Agent.app" "$root/FinalShell Agent.app"
cp release/使用说明.md "$root/"
codesign --verify --deep --strict "$root/FinalShell Agent.app"
ditto -c -k --keepParent --norsrc --noextattr "$root" "$drop/$name.zip"
ditto -x -k "$drop/$name.zip" "$drop/extracted"
tested="$drop/extracted/$name"
codesign --verify --deep --strict "$tested/FinalShell Agent.app"
cmp "$root/使用说明.md" "$tested/使用说明.md"
cmp "$M/FSAgent.jar" "$tested/FinalShell Agent.app/Contents/Resources/FSAgent.jar"
python3 -IBS - "$drop/$name.zip" "$tested" <<'PY'
import sys,pathlib,zipfile
z=zipfile.ZipFile(sys.argv[1])
assert z.testzip() is None
assert len(z.namelist())==len(set(z.namelist()))
assert not any(name.startswith("/") or ".." in name.split("/") for name in z.namelist())
root=pathlib.Path(sys.argv[2])
assert all(f.resolve().is_relative_to(root) for f in root.rglob('*'))
res=root/'FinalShell Agent.app/Contents/Resources'
assert set(f.name for f in res.iterdir())=={'Agent.icns','AgentFocus.dylib','Notices','FSAgent.jar','jsch-2.28.9.jar','asm-9.8.jar','runtime'}
assert set(f.name for f in root.iterdir())=={'FinalShell Agent.app','使用说明.md'}
assert not any(f.name.lower().endswith(('.pem','.key','.sock','.log','bindings.v1','config.json','bcprov.jar','finalshell.jar','pilot.jar','client.bin')) for f in root.rglob('*'))
with zipfile.ZipFile(res/'FSAgent.jar') as plugin:
    assert not any('Pilot' in f or 'Editor' in f for f in plugin.namelist())
    assert 'fsagent/KeyDialog.class' in plugin.namelist()
print("Archive content and extraction verified")
PY
(cd "$drop" && shasum -a 256 "$name.zip" > "$name.zip.sha256" && shasum -a 256 -c "$name.zip.sha256")
printf '%s\n' "$tested" > "$M/extracted"
printf '%s\n' "$drop" > "$M/drop"
cat "$drop/$name.zip.sha256"
du -h "$drop/$name.zip"
