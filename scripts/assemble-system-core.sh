#!/usr/bin/env bash
set -euo pipefail
PROOT_ARCHIVE="${1:?usage: assemble-system-core.sh proot.tar.zst box64-rootfs.tar.zst output.tar.zst}"
BOX64_ARCHIVE="${2:?missing Box64/rootfs archive}"
OUTPUT="${3:?missing output path}"
for f in "$PROOT_ARCHIVE" "$BOX64_ARCHIVE"; do [[ -s "$f" ]] || { echo "Missing input: $f" >&2; exit 2; }; done
for tool in tar zstd sha256sum python3 readelf; do command -v "$tool" >/dev/null; done
WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK/proot" "$WORK/core/bin" "$WORK/core/linux-rootfs" "$(dirname "$OUTPUT")"
tar --zstd -xf "$PROOT_ARCHIVE" -C "$WORK/proot"
tar --zstd -xf "$BOX64_ARCHIVE" -C "$WORK/core/linux-rootfs" --exclude='./dev/*' --exclude='dev/*'
mkdir -p "$WORK/core/linux-rootfs/dev"
install -m 0755 "$WORK/proot/bin/proot" "$WORK/core/bin/proot"
install -m 0644 "$WORK/proot/BUILD-INFO.txt" "$WORK/core/PROOT-BUILD-INFO.txt"
BOX64="$WORK/core/linux-rootfs/usr/local/bin/box64"
[[ -x "$BOX64" ]] || { echo "Box64 missing" >&2; exit 3; }
[[ -e "$WORK/core/linux-rootfs/lib/ld-linux-aarch64.so.1" ]] || { echo "ARM64 glibc loader missing from rootfs" >&2; exit 3; }
readelf -h "$WORK/core/bin/proot" | grep -Eq 'Machine:.*AArch64'
readelf -h "$BOX64" | grep -Eq 'Machine:.*AArch64'
python3 - "$WORK/core/linux-rootfs" <<'PY'
import os,pathlib,stat,sys,shutil
root=pathlib.Path(sys.argv[1]).resolve()
dev=root/'dev'
if dev.is_symlink() or (dev.exists() and not dev.is_dir()): dev.unlink()
if dev.exists():
    for child in dev.iterdir():
        shutil.rmtree(child) if child.is_dir() and not child.is_symlink() else child.unlink()
dev.mkdir(exist_ok=True)
for current,dirs,files in os.walk(root,followlinks=False):
    for name in dirs+files:
        p=pathlib.Path(current)/name
        if p.is_symlink():
            target=os.readlink(p)
            candidate = pathlib.Path(os.path.normpath(os.fspath((root / target.lstrip('/')) if target.startswith('/') else (p.parent / target))))
            if candidate!=root and root not in candidate.parents: raise SystemExit(f"symlink escapes root: {p} -> {target}")
            if target.startswith('/'):
                p.unlink(); p.symlink_to(os.path.relpath(candidate,p.parent))
        elif not (stat.S_ISDIR(p.lstat().st_mode) or stat.S_ISREG(p.lstat().st_mode)):
            p.unlink()
PY
cat > "$WORK/core/manifest.json" <<'EOF'
{
  "schema_version": 1,
  "system_id": "mobox-system-core",
  "system_version": "1.0.0",
  "target_abi": "arm64-v8a",
  "host_userspace": "Ubuntu ARM64 glibc",
  "translation": "Box64 ARM64 DynaRec",
  "layout": {"proot":"bin/proot","linux_rootfs":"linux-rootfs","box64":"linux-rootfs/usr/local/bin/box64"},
  "wine_included": false
}
EOF
tar --zstd --hard-dereference --numeric-owner --owner=0 --group=0 -cf "$OUTPUT" -C "$WORK/core" bin linux-rootfs manifest.json PROOT-BUILD-INFO.txt
sha256sum "$OUTPUT" | tee "$OUTPUT.sha256"
printf 'System Core: %s bytes\n' "$(stat -c '%s' "$OUTPUT")"
