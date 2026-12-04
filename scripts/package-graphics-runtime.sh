#!/usr/bin/env bash
set -euo pipefail

: "${OUTPUT:?Set OUTPUT to the APK asset graphics-runtime.zip path}"
WORK="${WORK_DIR:-$(pwd)/build/graphics-runtime}"
DXVK_URL="https://github.com/doitsujin/dxvk/releases/download/v2.7/dxvk-2.7.tar.gz"
DXVK_SHA256="1e569b0f7a1121d9fcee1614314fcb0c22e71c51d0b9df121e3eb81ae8c0346d"
VKD3D_URL="https://github.com/HansKristian-Work/vkd3d-proton/releases/download/v3.2/vkd3d-proton-3.2.tar.zst"
VKD3D_SHA256="48c7bec7ce0846d045d97998a66a9d1a34bc7643ef6dae75a3cb81e810d08d9b"

for tool in curl sha256sum tar zstd python3 unzip; do
  command -v "$tool" >/dev/null || { echo "Missing tool: $tool" >&2; exit 2; }
done
rm -rf "$WORK"
mkdir -p "$WORK/download" "$WORK/dxvk" "$WORK/vkd3d" "$(dirname "$OUTPUT")"
curl --fail --location --retry 4 --retry-all-errors "$DXVK_URL" -o "$WORK/download/dxvk-2.7.tar.gz"
echo "$DXVK_SHA256  $WORK/download/dxvk-2.7.tar.gz" | sha256sum --check -
curl --fail --location --retry 4 --retry-all-errors "$VKD3D_URL" -o "$WORK/download/vkd3d-proton-3.2.tar.zst"
echo "$VKD3D_SHA256  $WORK/download/vkd3d-proton-3.2.tar.zst" | sha256sum --check -
tar -xzf "$WORK/download/dxvk-2.7.tar.gz" -C "$WORK/dxvk"
tar --zstd -xf "$WORK/download/vkd3d-proton-3.2.tar.zst" -C "$WORK/vkd3d"

mkdir -p "$WORK/upstream-licenses"
DXVK_LICENSE="$WORK/upstream-licenses/DXVK-LICENSE.txt"
VKD3D_LICENSE="$WORK/upstream-licenses/VKD3D-PROTON-LICENSE.txt"
curl --fail --location --retry 4 --retry-all-errors \
  "https://raw.githubusercontent.com/doitsujin/dxvk/v2.7/LICENSE" -o "$DXVK_LICENSE"
curl --fail --location --retry 4 --retry-all-errors \
  "https://raw.githubusercontent.com/HansKristian-Work/vkd3d-proton/v3.2/LICENSE" -o "$VKD3D_LICENSE"
test "$(git hash-object "$DXVK_LICENSE")" = "35d56c0baa980b10aa25e494a3c944a1e8dd04b7"
test "$(git hash-object "$VKD3D_LICENSE")" = "4362b49151d7b34ef83b3067a8f9c9f877d72a0e"

python3 - "$WORK/dxvk" "$WORK/vkd3d" "$WORK/staged" "$DXVK_LICENSE" "$VKD3D_LICENSE" <<'PY'
import hashlib, json, pathlib, shutil, sys, zipfile
dxvk_root = pathlib.Path(sys.argv[1]).resolve()
vkd3d_root = pathlib.Path(sys.argv[2]).resolve()
staged = pathlib.Path(sys.argv[3]).resolve()
if staged.exists():
    shutil.rmtree(staged)
staged.mkdir(parents=True)

def architecture(path, root):
    parts = [part.lower() for part in path.relative_to(root).parts[:-1]]
    if any(part in {"x64", "x86_64", "amd64", "win64"} for part in parts):
        return "x64"
    if any(part in {"x32", "x86", "i386", "win32"} for part in parts):
        return "x32"
    return None

files = []
def collect(source_root, component):
    dlls = sorted(path for path in source_root.rglob("*")
                  if path.is_file() and path.suffix.lower() == ".dll")
    if not dlls:
        raise SystemExit(f"No Windows DLLs found in {component} release")
    for source in dlls:
        arch = architecture(source, source_root)
        if arch is None:
            continue
        destination = staged / component / arch / source.name.lower()
        destination.parent.mkdir(parents=True, exist_ok=True)
        if destination.exists():
            raise SystemExit(f"Duplicate DLL name in {component}/{arch}: {source.name}")
        shutil.copyfile(source, destination)
        digest = hashlib.sha256(destination.read_bytes()).hexdigest()
        files.append({"path": destination.relative_to(staged).as_posix(), "sha256": digest})

collect(dxvk_root, "dxvk")
collect(vkd3d_root, "vkd3d")
by_path = {item["path"] for item in files}
for arch in ("x64", "x32"):
    for dll in ("d3d9.dll", "d3d10core.dll", "d3d11.dll", "dxgi.dll"):
        if f"dxvk/{arch}/{dll}" not in by_path:
            raise SystemExit(f"DXVK package is missing {arch}/{dll}")
if "dxvk/x32/d3d8.dll" not in by_path:
    raise SystemExit("DXVK package is missing x32/d3d8.dll")
for arch in ("x64", "x32"):
    for dll in ("d3d12.dll", "d3d12core.dll"):
        if f"vkd3d/{arch}/{dll}" not in by_path:
            raise SystemExit(f"VKD3D-Proton package is missing {arch}/{dll}")

licenses = staged / "licenses"
licenses.mkdir()
shutil.copyfile(pathlib.Path(sys.argv[4]), licenses / "DXVK-LICENSE.txt")
shutil.copyfile(pathlib.Path(sys.argv[5]), licenses / "VKD3D-PROTON-LICENSE.txt")
manifest = {
    "schema_version": 1,
    "dxvk": {
        "version": "2.7",
        "upstream": "https://github.com/doitsujin/dxvk/releases/tag/v2.7",
        "asset_sha256": "1e569b0f7a1121d9fcee1614314fcb0c22e71c51d0b9df121e3eb81ae8c0346d"
    },
    "vkd3d_proton": {
        "version": "3.2",
        "upstream": "https://github.com/HansKristian-Work/vkd3d-proton/releases/tag/v3.2",
        "asset_sha256": "48c7bec7ce0846d045d97998a66a9d1a34bc7643ef6dae75a3cb81e810d08d9b"
    },
    "files": sorted(files, key=lambda item: item["path"])
}
(staged / "graphics-runtime.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
import os
output = pathlib.Path(os.environ["OUTPUT"])
output.parent.mkdir(parents=True, exist_ok=True)
with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_STORED) as archive:
    for path in sorted(staged.rglob("*")):
        if path.is_file():
            archive.write(path, path.relative_to(staged).as_posix())
print(f"Packaged {len(files)} Windows DLLs into {output} ({output.stat().st_size} bytes)")
PY
unzip -t "$OUTPUT"
