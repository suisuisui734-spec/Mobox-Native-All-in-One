#!/usr/bin/env bash
set -euo pipefail

NDK="${ANDROID_NDK_HOME:-${1:-}}"
OUTPUT="${2:-dist/proot-aarch64}"
PACKAGE_ARCHIVE="${3:-dist/mobox-proot-android-arm64.tar.zst}"
PROOT_SOURCE="${PROOT_SOURCE:-upstream/proot}"
TALLOC_VERSION="2.5.0"
TALLOC_SHA256="912afa237510ae542a7733998eb18a12bcda35ab6729c8e2ddb43e8d0ebab007"
PROOT_COMMIT="c0b2d098469a64a88c0a7e240b1a1dc252988cdb"

if [[ -z "$NDK" || ! -d "$NDK/toolchains/llvm" ]]; then
  echo "Set ANDROID_NDK_HOME to an installed Android NDK." >&2
  exit 2
fi
for tool in curl tar zstd sha256sum readelf; do command -v "$tool" >/dev/null; done
HOST_TAG="linux-x86_64"
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/$HOST_TAG"
[[ -x "$TOOLCHAIN/bin/aarch64-linux-android26-clang" ]] || { echo "NDK ARM64 compiler missing." >&2; exit 2; }
CC="$TOOLCHAIN/bin/aarch64-linux-android26-clang"
PREFIX="$(pwd)/build/proot-prefix"
WORK="$(pwd)/build/proot"
mkdir -p "$PREFIX/lib" "$PREFIX/include" "$WORK" "$OUTPUT" "$(dirname "$PACKAGE_ARCHIVE")"
# PRoot is built from a nested source directory; normalize the install prefix
# so make install writes into the intended dist directory, not upstream/proot/dist.
OUTPUT="$(realpath -m "$OUTPUT")"

# Build the pinned Samba talloc dependency as a static Android library.
TALLOC_ARCHIVE="$WORK/talloc-$TALLOC_VERSION.tar.gz"
curl -fL --retry 3 "https://www.samba.org/ftp/talloc/talloc-$TALLOC_VERSION.tar.gz" -o "$TALLOC_ARCHIVE"
echo "$TALLOC_SHA256  $TALLOC_ARCHIVE" | sha256sum -c -
mkdir -p "$WORK/talloc-src"
tar -xzf "$TALLOC_ARCHIVE" -C "$WORK/talloc-src" --strip-components=1
cp "$WORK/talloc-src/talloc.h" "$PREFIX/include/talloc.h"
cat > "$WORK/talloc-src/cross-answers.txt" <<'ANSWERS'
Checking uname sysname type: "Linux"
Checking uname machine type: "dontcare"
Checking uname release type: "dontcare"
Checking uname version type: "dontcare"
Checking simple C program: OK
building library support: OK
Checking for large file support: OK
Checking for -D_FILE_OFFSET_BITS=64: OK
Checking for WORDS_BIGENDIAN: OK
Checking for C99 vsnprintf: OK
Checking for HAVE_SECURE_MKSTEMP: OK
rpath library support: OK
-Wl,--version-script support: FAIL
Checking correct behavior of strtoll: OK
Checking correct behavior of strptime: OK
Checking for HAVE_IFACE_GETIFADDRS: OK
Checking for HAVE_IFACE_IFCONF: OK
Checking for HAVE_IFACE_IFREQ: OK
Checking getconf LFS_CFLAGS: OK
Checking for large file support without additional flags: OK
Checking for working strptime: OK
Checking for HAVE_SHARED_MMAP: OK
Checking for HAVE_MREMAP: OK
Checking for HAVE_INCOHERENT_MMAP: OK
Checking getconf large file support flags work: OK
ANSWERS
(
  cd "$WORK/talloc-src"
  export CC AR="$TOOLCHAIN/bin/llvm-ar" RANLIB="$TOOLCHAIN/bin/llvm-ranlib"
  export CFLAGS="-O2 -fPIC"
  ./configure --prefix="$PREFIX" --disable-rpath --disable-python --cross-compile --cross-answers=cross-answers.txt
  make -j"${BUILD_JOBS:-2}"
  "$TOOLCHAIN/bin/llvm-ar" rcs "$PREFIX/lib/libtalloc.a" bin/default/talloc*.o
)

if [[ ! -f "$PROOT_SOURCE/src/GNUmakefile" ]]; then
  echo "Pinned Termux PRoot source missing at $PROOT_SOURCE" >&2
  exit 2
fi
ACTUAL_COMMIT="$(git -C "$PROOT_SOURCE" rev-parse HEAD)"
[[ "$ACTUAL_COMMIT" == "$PROOT_COMMIT" ]] || { echo "Unexpected PRoot source revision: $ACTUAL_COMMIT" >&2; exit 3; }

# Android NDK 27 declares basename() in string.h; PRoot's loader has a private
# word-address helper with the same name. Rename only that private helper.
python3 - "$PROOT_SOURCE/src/loader/loader.c" <<'PY'
from pathlib import Path
import sys
path = Path(sys.argv[1])
source = path.read_text()
if source.count("static inline word_t basename(") != 1 or source.count("name = basename(") != 1:
    raise SystemExit("Unexpected upstream loader.c; refusing an unreviewed compatibility patch")
source = source.replace("static inline word_t basename(", "static inline word_t proot_basename(")
source = source.replace("name = basename(", "name = proot_basename(")
path.write_text(source)
PY

# NDK's strict C mode requires the declarations used by this source file.
python3 - "$PROOT_SOURCE/src/extension/ashmem_memfd/ashmem_memfd.c" <<'PY'
from pathlib import Path
import sys
path = Path(sys.argv[1])
source = path.read_text()
if "#include <string.h>" not in source:
    path.write_text("#include <string.h>" + chr(10) + source)
PY

# Standalone talloc 2.5.0 expects Samba's rep_memset_explicit compatibility
# symbol. Provide the equivalent volatile-byte implementation in the PRoot
# executable so the static dependency has no unresolved libreplace symbol.
python3 - "$PROOT_SOURCE/src/GNUmakefile" "$PROOT_SOURCE/src/compat/rep_memset_explicit.c" <<'PY'
from pathlib import Path
import sys
makefile = Path(sys.argv[1])
source = Path(sys.argv[2])
text = makefile.read_text()
anchor = "extension/fix_symlink_size/fix_symlink_size.o"
if text.count(anchor) != 1 or "compat/rep_memset_explicit.o" in text:
    raise SystemExit("Unexpected upstream PRoot object list; refusing compatibility patch")
text = text.replace(anchor, anchor + chr(10) + "OBJECTS += compat/rep_memset_explicit.o")
makefile.write_text(text)
source.parent.mkdir(parents=True, exist_ok=True)
source.write_text("""#include <stddef.h>

/* Match Samba libreplace's rep_memset_explicit contract without libreplace. */
void *rep_memset_explicit(void *block, int value, size_t size) {
    volatile unsigned char *bytes = (volatile unsigned char *) block;
    for (size_t i = 0; i < size; ++i) {
        bytes[i] = (unsigned char) value;
    }
    return block;
}
""")
PY

(
  cd "$PROOT_SOURCE/src"
  export CC AR="$TOOLCHAIN/bin/llvm-ar" RANLIB="$TOOLCHAIN/bin/llvm-ranlib"
  export STRIP="$TOOLCHAIN/bin/llvm-strip"
  export OBJCOPY="$TOOLCHAIN/bin/llvm-objcopy"
  export OBJDUMP="$TOOLCHAIN/bin/llvm-objdump"
  [[ -x "$OBJCOPY" && -x "$OBJDUMP" ]] || { echo "NDK LLVM objcopy/objdump tools missing." >&2; exit 2; }
  export CPPFLAGS="-I$PREFIX/include -DARG_MAX=131072 -DVERSION=\\"5.1.107.104\\""
  export CFLAGS="-O2 -fPIC"
  export LDFLAGS="-L$PREFIX/lib"
  make -j"${BUILD_JOBS:-2}"
  make install PREFIX="$OUTPUT"
)
install -m 0644 "$PROOT_SOURCE/COPYING" "$OUTPUT/COPYING"
if [[ -f "$WORK/talloc-src/COPYING" ]]; then install -m 0644 "$WORK/talloc-src/COPYING" "$OUTPUT/TALLOC-COPYING"; fi
printf '%s\n' "$PROOT_COMMIT" > "$OUTPUT/UPSTREAM-COMMIT.txt"
{
  echo "Target: Android arm64-v8a / Bionic"
  echo "NDK API: 26"
  echo "PRoot upstream: $PROOT_COMMIT"
  echo "talloc version: $TALLOC_VERSION"
  echo "talloc SHA-256: $TALLOC_SHA256"
  echo "PRoot is a rootless ptrace-based Linux userspace launcher."
  echo "NDK binutils: use matching LLVM objcopy/objdump from the Android NDK toolchain."
  echo "Local compatibility patches: loader basename rename; ashmem string.h; talloc rep_memset_explicit shim."
  echo "Android device execution and SELinux/ptrace behavior still require physical-device validation."
  readelf -h "$OUTPUT/bin/proot" | grep -E 'Class:|Data:|Machine:'
  echo "Dynamic dependencies:"
  readelf -d "$OUTPUT/bin/proot" | grep NEEDED || true
} > "$OUTPUT/BUILD-INFO.txt"
readelf -h "$OUTPUT/bin/proot" | grep -Eq 'Machine:.*AArch64'
if readelf -d "$OUTPUT/bin/proot" | grep -q 'libtalloc'; then
  echo "talloc must be statically linked into PRoot." >&2
  exit 4
fi

# Publish a directly consumable, checksummed runtime component archive.
tar --zstd --numeric-owner --owner=0 --group=0 -cf "$PACKAGE_ARCHIVE" -C "$OUTPUT" .
sha256sum "$PACKAGE_ARCHIVE" | tee "$PACKAGE_ARCHIVE.sha256"
printf 'Package: %s\n' "$PACKAGE_ARCHIVE"
printf 'Size: %s bytes\n' "$(stat -c '%s' "$PACKAGE_ARCHIVE")"
