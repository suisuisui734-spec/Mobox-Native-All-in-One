#!/usr/bin/env bash
# Runtime packaging pipeline: keep this script as the single source of bundle assembly behavior.
set -euo pipefail

PROOT_ARCHIVE="${1:?usage: assemble-runtime-bundle.sh proot.tar.zst box64-rootfs.tar.zst wine-rootfs.tar.zst output.tar.zst}"
BOX64_ARCHIVE="${2:?missing Box64 ARM64 glibc rootfs archive}"
WINE_ARCHIVE="${3:?missing Wine 11 x86_64 rootfs archive}"
OUTPUT="${4:?missing output archive}"

for f in "$PROOT_ARCHIVE" "$BOX64_ARCHIVE" "$WINE_ARCHIVE"; do
  [[ -s "$f" ]] || { echo "Missing component archive: $f" >&2; exit 2; }
done
for tool in tar zstd sha256sum python3 readelf; do command -v "$tool" >/dev/null; done

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK/proot" "$WORK/bundle/bin" "$WORK/bundle/linux-rootfs" "$WORK/bundle/wine-rootfs" "$(dirname "$OUTPUT")"

tar --zstd -xf "$PROOT_ARCHIVE" -C "$WORK/proot"

# Guest /dev entries are supplied by Android through PRoot bind mounts. Exclude
# them during extraction: removing device nodes afterwards is too late because
# unprivileged GitHub runners cannot create character/block devices.
extract_guest_rootfs() {
  local archive="$1"
  local destination="$2"
  tar --zstd -xf "$archive" -C "$destination" \
    --exclude='./dev/*' \
    --exclude='dev/*'
  mkdir -p "$destination/dev"
}
extract_guest_rootfs "$BOX64_ARCHIVE" "$WORK/bundle/linux-rootfs"
extract_guest_rootfs "$WINE_ARCHIVE" "$WORK/bundle/wine-rootfs"

PROOT_BIN="$WORK/proot/bin/proot"
BOX64_BIN="$WORK/bundle/linux-rootfs/usr/local/bin/box64"
WINE_BIN="$WORK/bundle/wine-rootfs/usr/lib/wine/wine64"
[[ -x "$PROOT_BIN" ]] || { echo "PRoot executable missing from component archive" >&2; exit 3; }
[[ -x "$BOX64_BIN" ]] || { echo "Box64 executable missing from ARM64 rootfs" >&2; exit 3; }
[[ -x "$WINE_BIN" ]] || { echo "Wine executable missing from x86_64 rootfs" >&2; exit 3; }
readelf -h "$PROOT_BIN" | grep -Eq 'Machine:.*AArch64'
readelf -h "$BOX64_BIN" | grep -Eq 'Machine:.*AArch64'
readelf -h "$WINE_BIN" | grep -Eiq 'Machine:.*(Advanced Micro Devices X86-64|x86-64)'

install -m 0755 "$PROOT_BIN" "$WORK/bundle/bin/proot"
install -m 0644 "$WORK/proot/BUILD-INFO.txt" "$WORK/bundle/PROOT-BUILD-INFO.txt"
install -m 0644 "$WORK/bundle/linux-rootfs/usr/share/doc/mobox-native/BUILD-INFO.txt" "$WORK/bundle/BOX64-BUILD-INFO.txt"
install -m 0644 "$WORK/bundle/wine-rootfs/usr/share/doc/mobox-native/BUILD-INFO.txt" "$WORK/bundle/WINE-BUILD-INFO.txt"

# Carry the upstream license texts into a top-level, auditable directory.
# The guest rootfs trees also retain their distro package copyright notices.
mkdir -p "$WORK/bundle/LICENSES"
install -m 0644 "$WORK/proot/COPYING" "$WORK/bundle/LICENSES/PROOT-COPYING"
# talloc's source archive does not ship a standalone COPYING file.
# Preserve its declared SPDX license and canonical upstream source reference.
cat > "$WORK/bundle/LICENSES/TALLOC-LICENSE.txt" <<'EOF'
talloc 2.5.0
SPDX-License-Identifier: LGPL-3.0-or-later
Upstream source: https://www.samba.org/ftp/talloc/
The talloc component is built statically into PRoot. Consult the upstream
Samba talloc source distribution and its licensing metadata for the complete
license terms.
EOF
install -m 0644 "$WORK/bundle/linux-rootfs/usr/share/doc/mobox-native/BOX64-LICENSE" "$WORK/bundle/LICENSES/BOX64-LICENSE"
for notice in WINE-COPYING WINE-COPYING.LIB WINE-LICENSE; do
  if [[ -f "$WORK/bundle/wine-rootfs/usr/share/doc/mobox-native/$notice" ]]; then
    install -m 0644 "$WORK/bundle/wine-rootfs/usr/share/doc/mobox-native/$notice" "$WORK/bundle/LICENSES/$notice"
  fi
done
for notice in PROOT-COPYING TALLOC-LICENSE.txt BOX64-LICENSE; do
  [[ -s "$WORK/bundle/LICENSES/$notice" ]] || { echo "Missing required license notice: $notice" >&2; exit 6; }
done
[[ -s "$WORK/bundle/LICENSES/WINE-COPYING" || -s "$WORK/bundle/LICENSES/WINE-LICENSE" ]] || {
  echo "Missing Wine license notice" >&2; exit 6;
}
cat > "$WORK/bundle/LICENSES/README.txt" <<'EOF'
Direct upstream notices for PRoot, talloc, Box64 and Wine are included here.
Ubuntu package copyright notices remain in each guest rootfs under
usr/share/doc/<package>/copyright. Review all notices and applicable source,
redistribution and attribution obligations before redistributing this bundle.
EOF

# Android's safe extractor rejects absolute symlink targets. Convert only links
# whose absolute targets resolve within their own guest root into equivalent
# relative links; reject links that would escape a guest root.
python3 - "$WORK/bundle/linux-rootfs" "$WORK/bundle/wine-rootfs" <<'PY'
import os, pathlib, stat, sys, shutil
for root_arg in sys.argv[1:]:
    root = pathlib.Path(root_arg).resolve()
    # Android supplies these virtual devices through PRoot bind mounts; never
    # ship device nodes/FIFOs/sockets in an installable app runtime archive.
    dev = root / "dev"
    if dev.is_symlink() or (dev.exists() and not dev.is_dir()):
        dev.unlink()
    if dev.exists():
        for child in dev.iterdir():
            if child.is_dir() and not child.is_symlink():
                shutil.rmtree(child)
            else:
                child.unlink()
    dev.mkdir(exist_ok=True)
    for current, dirs, files in os.walk(root, followlinks=False):
        for name in dirs + files:
            p = pathlib.Path(current) / name
            if p.is_symlink():
                target = os.readlink(p)
                if target.startswith("/"):
                    candidate = pathlib.Path(os.path.normpath(os.fspath(root / target.lstrip("/"))))
                else:
                    candidate = pathlib.Path(os.path.normpath(os.fspath(p.parent / target)))
                if candidate != root and root not in candidate.parents:
                    kind = "absolute" if target.startswith("/") else "relative"
                    raise SystemExit(f"{kind} symlink escapes root: {p} -> {target}")
                if target.startswith("/"):
                    p.unlink()
                    p.symlink_to(os.path.relpath(candidate, p.parent))
            else:
                mode = p.lstat().st_mode
                if not (stat.S_ISDIR(mode) or stat.S_ISREG(mode)):
                    p.unlink()
PY

cat > "$WORK/bundle/manifest.json" <<'EOF'
{
  "schema_version": 1,
  "runtime_id": "mobox-native-full",
  "runtime_version": "0.1.0",
  "target_abi": "arm64-v8a",
  "host_userspace": "Ubuntu Noble ARM64 glibc",
  "translation": "Box64 ARM64 DynaRec",
  "windows_compatibility": "Wine 11.0 WoW64 x86_64",
  "layout": {
    "proot": "bin/proot",
    "linux_rootfs": "linux-rootfs",
    "wine_rootfs": "wine-rootfs"
  },
  "status": "component-bundle; physical Android execution and Wine smoke test required"
}
EOF

# Preserve executable bits and symbolic links, and make ownership deterministic.
tar --zstd --hard-dereference --numeric-owner --owner=0 --group=0 -cf "$OUTPUT" \
  -C "$WORK/bundle" bin linux-rootfs wine-rootfs manifest.json \
  PROOT-BUILD-INFO.txt BOX64-BUILD-INFO.txt WINE-BUILD-INFO.txt LICENSES
sha256sum "$OUTPUT" | tee "$OUTPUT.sha256"
printf 'Bundle: %s\nSize: %s bytes\n' "$OUTPUT" "$(stat -c '%s' "$OUTPUT")"
