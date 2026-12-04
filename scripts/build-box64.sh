#!/usr/bin/env bash
set -euo pipefail

SOURCE_DIR="${1:-upstream/box64}"
OUTPUT_DIR="${2:-dist/box64}"
BUILD_DIR="${BUILD_DIR:-${SOURCE_DIR}/build}"

if [[ ! -f "${SOURCE_DIR}/CMakeLists.txt" ]]; then
  echo "Box64 source not found at ${SOURCE_DIR}" >&2
  exit 2
fi
if [[ "$(uname -m)" != "aarch64" ]]; then
  echo "This first reproducible build target must run on native AArch64 Linux (glibc)." >&2
  exit 2
fi
command -v cmake >/dev/null
command -v make >/dev/null
command -v readelf >/dev/null

cmake -S "${SOURCE_DIR}" -B "${BUILD_DIR}" \
  -DARM_DYNAREC=ON \
  -DBOX32=ON \
  -DBOX32_BINFMT=OFF \
  -DCMAKE_BUILD_TYPE=RelWithDebInfo

make -C "${BUILD_DIR}" -j"${BUILD_JOBS:-2}" box64

BINARY="${BUILD_DIR}/box64"
if [[ ! -x "${BINARY}" ]]; then
  echo "Expected executable missing: ${BINARY}" >&2
  exit 3
fi
readelf -h "${BINARY}" | grep -Eq 'Machine:.*AArch64' || {
  echo "Box64 output is not an AArch64 ELF executable." >&2
  exit 4
}
readelf -l "${BINARY}" | grep -q 'Requesting program interpreter' || {
  echo "Expected a dynamically linked Linux ELF with a program interpreter." >&2
  exit 5
}

mkdir -p "${OUTPUT_DIR}"
install -m 0755 "${BINARY}" "${OUTPUT_DIR}/box64"
install -m 0644 "${SOURCE_DIR}/LICENSE" "${OUTPUT_DIR}/LICENSE"
git -C "${SOURCE_DIR}" rev-parse HEAD > "${OUTPUT_DIR}/UPSTREAM-COMMIT.txt"
{
  echo "Target: AArch64 Linux/glibc"
  echo "Dynarec: ARM_DYNAREC=ON"
  echo "Box32: ON (binfmt registration OFF)"
  echo "Build type: RelWithDebInfo"
  echo "Build host: $(uname -a)"
  echo "Compiler: $(cc --version | head -n 1)"
  echo "CMake: $(cmake --version | head -n 1)"
  echo "ELF:"
  readelf -h "${OUTPUT_DIR}/box64" | grep -E 'Class:|Data:|Machine:'
  echo "Dynamic dependencies:"
  readelf -d "${OUTPUT_DIR}/box64" | grep NEEDED || true
} > "${OUTPUT_DIR}/BUILD-INFO.txt"

"${OUTPUT_DIR}/box64" --version
