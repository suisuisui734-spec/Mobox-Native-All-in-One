#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PAYLOAD="$ROOT/runtime/payload/arm64-v8a"
MANIFEST="$PAYLOAD/manifest.json"

if [[ ! -f "$MANIFEST" ]]; then
  echo "MISSING: $MANIFEST"
  echo "No ARM64 runtime payload is checked into this repository."
  exit 2
fi

python3 - "$PAYLOAD" "$MANIFEST" <<'PY'
import json
import pathlib
import sys

payload = pathlib.Path(sys.argv[1])
manifest_path = pathlib.Path(sys.argv[2])

try:
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
except Exception as exc:
    print(f"INVALID: cannot parse manifest: {exc}")
    sys.exit(3)

if manifest.get("schema_version") != 1:
    print("INVALID: schema_version must be 1")
    sys.exit(3)
if manifest.get("abi") != "arm64-v8a":
    print("INVALID: abi must be arm64-v8a")
    sys.exit(3)

files = manifest.get("files")
if not isinstance(files, dict):
    print("INVALID: files must be an object")
    sys.exit(3)

required = ("rootfs", "box64", "wine")
missing = []
for name in required:
    relative = files.get(name)
    if not isinstance(relative, str) or not relative.strip():
        missing.append(f"{name}: no path in manifest")
        continue
    candidate = (payload / relative).resolve()
    try:
        candidate.relative_to(payload.resolve())
    except ValueError:
        missing.append(f"{name}: path escapes payload directory")
        continue
    if not candidate.is_file():
        missing.append(f"{name}: missing file {relative}")

if missing:
    print("INCOMPLETE: runtime payload did not pass validation")
    for item in missing:
        print(f" - {item}")
    sys.exit(4)

print("PASS: required payload paths exist.")
print("NOTE: this structural check does not prove ABI compatibility or runtime startup.")
PY
