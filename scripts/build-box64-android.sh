#!/usr/bin/env bash
# Build the pinned Box64 revision for Android/Bionic and statically link the
# AOSP System V semaphore compatibility shim required by Box64's TERMUX path.
set -euo pipefail

: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to an installed Android NDK}"
: "${BOX64_SOURCE:?Set BOX64_SOURCE to the pinned Box64 source checkout}"
: "${BOX64_COMMIT:?Set BOX64_COMMIT to the expected Box64 commit}"
: "${OUTPUT_BINARY:?Set OUTPUT_BINARY to the APK jniLibs destination}"

ANDROID_API="${ANDROID_API:-34}"
TERMUX_PACKAGES_COMMIT="815aa2fc2b68e080df15c10659a133a20a6e8c89"
TERMUX_RAW="https://raw.githubusercontent.com/termux/termux-packages/${TERMUX_PACKAGES_COMMIT}/packages/libandroid-sysv-semaphore"
SUPPORT_DIR="${PWD}/build/android-sysv-semaphore"
SUPPORT_LIB_DIR="${SUPPORT_DIR}/lib"
SUPPORT_ASSET_DIR="${PWD}/app/src/main/assets/licenses/box64-android-sysv-semaphore"
BUILD_DIR="${PWD}/build/box64-android"
HOST_TAG="linux-x86_64"
TOOLCHAIN="${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/${HOST_TAG}"
CC="${TOOLCHAIN}/bin/aarch64-linux-android${ANDROID_API}-clang"
LLVM_AR="${TOOLCHAIN}/bin/llvm-ar"
LLVM_RANLIB="${TOOLCHAIN}/bin/llvm-ranlib"
LLVM_STRIP="${TOOLCHAIN}/bin/llvm-strip"
LLVM_NM="${TOOLCHAIN}/bin/llvm-nm"

test -x "$CC"
test -x "$LLVM_AR"
test -x "$LLVM_RANLIB"
test -x "$LLVM_STRIP"
test -x "$LLVM_NM"
test -f "$BOX64_SOURCE/CMakeLists.txt"
test "$(git -C "$BOX64_SOURCE" rev-parse HEAD)" = "$BOX64_COMMIT"

mkdir -p "$SUPPORT_DIR/source" "$SUPPORT_LIB_DIR" "$SUPPORT_ASSET_DIR" "$(dirname "$OUTPUT_BINARY")"

fetch_pinned_termux_file() {
  local name="$1"
  local expected_blob="$2"
  curl --fail --location --retry 4 --retry-all-errors \
    "$TERMUX_RAW/$name" --output "$SUPPORT_DIR/source/$name"
  local actual_blob
  actual_blob="$(git hash-object "$SUPPORT_DIR/source/$name")"
  if [[ "$actual_blob" != "$expected_blob" ]]; then
    echo "Pinned Termux source mismatch for $name: $actual_blob" >&2
    exit 10
  fi
}

# These Git blob IDs are from the pinned Termux-Packages commit above.
fetch_pinned_termux_file "sys_sem.c" "cbd6984c76843164ab2d6ee0d5e4a36c8fea392c"
fetch_pinned_termux_file "sys_sem.h" "a2bb3543bcfa81c19f9f40bad1a88376e97e046a"
fetch_pinned_termux_file "LICENSE" "1b1afecfdca2d7d3bf5e037f729afe0ea7c30e00"

# Build the exact upstream AOSP-derived shim as a PIC static archive so the
# resulting Box64 executable has no extra Android shared-library dependency.
"$CC" -D__USE_GNU -fPIC -I"$SUPPORT_DIR/source" \
  -c "$SUPPORT_DIR/source/sys_sem.c" -o "$SUPPORT_DIR/sys_sem.o"
"$LLVM_AR" rcs "$SUPPORT_LIB_DIR/libandroid-sysv-semaphore.a" "$SUPPORT_DIR/sys_sem.o"
"$LLVM_RANLIB" "$SUPPORT_LIB_DIR/libandroid-sysv-semaphore.a"

cmake -S "$BOX64_SOURCE" -B "$BUILD_DIR" \
  -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM="android-${ANDROID_API}" \
  -DANDROID=ON \
  -DARM_DYNAREC=ON \
  -DTERMUX=ON \
  -DBOX32=OFF \
  -DBOX32_BINFMT=OFF \
  -DCI=ON \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_EXE_LINKER_FLAGS="-L${SUPPORT_LIB_DIR}"

cmake --build "$BUILD_DIR" --parallel "${BUILD_JOBS:-2}" --target box64
BINARY="$BUILD_DIR/box64"
test -x "$BINARY"

readelf -h "$BINARY" | grep -Eq 'Machine:.*AArch64'
readelf -l "$BINARY" | grep -q '/system/bin/linker64'
if readelf -d "$BINARY" | grep -q 'android-sysv-semaphore'; then
  echo "Box64 unexpectedly has a dynamic dependency on android-sysv-semaphore." >&2
  exit 11
fi

# Verify the pinned Android compatibility archive exports every required
# implementation. The successful Box64 executable link above proves its
# unresolved semaphore references were satisfied by this archive. Do not
# require local implementation symbols to remain in the final executable's
# symbol table: linker visibility/stripping may legitimately hide them.
for symbol in libandroid_semctl libandroid_semget libandroid_semop libandroid_semtimedop; do
  if ! "$LLVM_NM" --defined-only "$SUPPORT_LIB_DIR/libandroid-sysv-semaphore.a" | awk '{print $NF}' | grep -Fxq "$symbol"; then
    echo "Android semaphore archive is missing required symbol: $symbol" >&2
    exit 12
  fi
done

install -m 0755 "$BINARY" "$OUTPUT_BINARY"
install -m 0644 "$SUPPORT_DIR/source/LICENSE" "$SUPPORT_ASSET_DIR/LICENSE"
{
  echo "Box64 upstream commit: $BOX64_COMMIT"
  echo "Target: Android ARM64 / Bionic, API $ANDROID_API"
  echo "Box64 options: ANDROID=ON TERMUX=ON ARM_DYNAREC=ON BOX32=OFF"
  echo "System V semaphore shim: libandroid-sysv-semaphore, statically linked"
  echo "Termux-Packages commit: $TERMUX_PACKAGES_COMMIT"
  echo "Termux source Git blobs:"
  git hash-object "$SUPPORT_DIR/source/sys_sem.c"
  git hash-object "$SUPPORT_DIR/source/sys_sem.h"
  git hash-object "$SUPPORT_DIR/source/LICENSE"
  readelf -h "$OUTPUT_BINARY" | grep -E 'Class:|Data:|Machine:'
  readelf -l "$OUTPUT_BINARY" | grep 'Requesting program interpreter'
  readelf -d "$OUTPUT_BINARY" | grep NEEDED || true
} > "$SUPPORT_ASSET_DIR/BUILD-INFO.txt"

# This is a cross-compiled Android/Bionic executable. The GitHub runner is
# Linux x86_64, so executing it here would fail with Exec format error.
# Validate its ELF ABI and dynamic dependencies statically instead.
readelf -h "$OUTPUT_BINARY" | grep -Eq 'Class:.*ELF64'
readelf -h "$OUTPUT_BINARY" | grep -Eq 'Data:.*little endian'
readelf -h "$OUTPUT_BINARY" | grep -Eq 'Machine:.*AArch64'
readelf -l "$OUTPUT_BINARY" | grep -q '/system/bin/linker64'
