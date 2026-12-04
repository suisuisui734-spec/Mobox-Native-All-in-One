#!/usr/bin/env bash
set -euo pipefail

ROOTFS="${1:-dist/rootfs}"
BOX64_DIR="${2:-dist/box64}"
OUTPUT="${3:-dist/mobox-box64-glibc-arm64.tar.zst}"
SUITE="${UBUNTU_SUITE:-noble}"
MIRROR="${UBUNTU_MIRROR:-http://ports.ubuntu.com/ubuntu-ports}"

if [[ "$(uname -m)" != "aarch64" ]]; then
  echo "Rootfs packaging must run on native AArch64 Linux." >&2
  exit 2
fi
for tool in debootstrap chroot tar zstd sha256sum readelf; do
  command -v "$tool" >/dev/null || { echo "Missing tool: $tool" >&2; exit 2; }
done
BOX64="${BOX64_DIR}/box64"
[[ -x "$BOX64" ]] || { echo "Missing executable: $BOX64" >&2; exit 2; }
readelf -h "$BOX64" | grep -Eq 'Machine:.*AArch64' || { echo "Box64 is not AArch64." >&2; exit 3; }

mkdir -p "$(dirname "$ROOTFS")" "$(dirname "$OUTPUT")"
if [[ ! -x "$ROOTFS/bin/sh" ]]; then
  debootstrap --arch=arm64 --variant=minbase --components=main,universe "$SUITE" "$ROOTFS" "$MIRROR"
fi

install -d "$ROOTFS/usr/local/bin" "$ROOTFS/usr/share/doc/mobox-native"
install -m 0755 "$BOX64" "$ROOTFS/usr/local/bin/box64"
install -m 0644 "$BOX64_DIR/LICENSE" "$ROOTFS/usr/share/doc/mobox-native/BOX64-LICENSE"

# Resolve the native Box64 dependency closure inside the target glibc userspace.
chroot "$ROOTFS" /bin/sh -c 'export DEBIAN_FRONTEND=noninteractive; apt-get update; apt-get install -y --no-install-recommends libstdc++6 zlib1g ca-certificates; apt-get clean; rm -rf /var/lib/apt/lists/*'
chroot "$ROOTFS" /usr/local/bin/box64 --version
chroot "$ROOTFS" /usr/bin/ldd /usr/local/bin/box64 | tee "$ROOTFS/usr/share/doc/mobox-native/BOX64-LDD.txt"
if grep -q 'not found' "$ROOTFS/usr/share/doc/mobox-native/BOX64-LDD.txt"; then
  echo "Unresolved Box64 shared library dependency." >&2
  exit 4
fi

BOX64_SHA="$(sha256sum "$BOX64" | awk '{print $1}')"
BOX64_COMMIT="$(cat "$BOX64_DIR/UPSTREAM-COMMIT.txt")"
cat > "$ROOTFS/usr/share/doc/mobox-native/BUILD-INFO.txt" <<EOF
Mobox-Native Box64 Linux userspace component
Target: AArch64 Linux / glibc
Base: Ubuntu $SUITE arm64
Box64 upstream commit: $BOX64_COMMIT
Box64 binary SHA-256: $BOX64_SHA
Box64 DynaRec: ARM_DYNAREC=ON
Box32: compiled in; runtime compatibility remains experimental
This package does not include Wine or graphics translation layers.
EOF

tar --zstd --numeric-owner --owner=0 --group=0 -cf "$OUTPUT" -C "$ROOTFS" .
sha256sum "$OUTPUT" | tee "$OUTPUT.sha256"
printf 'Package: %s\n' "$OUTPUT"
printf 'Size: %s bytes\n' "$(stat -c '%s' "$OUTPUT")"
