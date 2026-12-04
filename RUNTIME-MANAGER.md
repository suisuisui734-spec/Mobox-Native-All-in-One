# Online Runtime Manager

The Android app reads the versioned JSON catalog from this repository's raw HTTPS endpoint. Each catalog item must include:

- `id`: stable package identifier (letters, digits, dot, underscore, hyphen)
- `version`: package version using the same safe identifier rules
- `name`: display name
- `abi`: currently `arm64-v8a`
- `url`: HTTPS download URL; same-host redirects are allowed, and GitHub Release downloads may redirect only to GitHub's asset hosts (`release-assets.githubusercontent.com` or `objects.githubusercontent.com`)
- `size_bytes`: exact archive size
- `sha256`: trusted 64-character SHA-256 digest
- `archive_format`: `zip`, `tar.zst`, or `tzst`

The downloader stores the package under the app-private directory `files/runtimes/<id>/<version>/package.verified`. It enforces HTTPS, exact size, a 4 GiB package ceiling, and SHA-256 verification. Redirects are followed manually with a five-hop limit; cross-host redirects are restricted to the known GitHub Release asset hosts, and non-HTTPS or untrusted destinations are rejected.

Extraction re-hashes the stored archive and uses a staging directory promoted only after successful completion. ZIP rejects unsafe paths, duplicate entries and excessive expansion. TAR.ZST uses Apache Commons Compress with the Android Zstandard JNI AAR; it rejects unsafe paths, hard links and special device/FIFO entries, allows only relative symlinks contained within the runtime root, preserves executable bits and enforces entry/expansion limits.

## Reproducible component packaging

The workflow `.github/workflows/build-box64-rootfs.yml` builds pinned Box64 for native AArch64 Linux/glibc, bootstraps an Ubuntu Noble ARM64 glibc userspace, installs and resolves Box64's shared-library dependencies inside that userspace, runs Box64's version and dynamic-linker smoke checks, and emits a `.tar.zst` component package with a SHA-256 sidecar and upstream license notice.

This package is a **Linux userspace + Box64 component only**. It does not contain Wine, DXVK/VKD3D, Android process supervision, or a usable Windows-game launcher. The Box32 option is compiled in but remains experimental. Do not publish this component in the production catalog as a complete Windows runtime.

## Current limitations

The catalog currently contains the published composite Wine 11 + Box64 + PRoot runtime release v0.1.0, with a pinned HTTPS URL, exact size and SHA-256. The release is a component runtime package; physical-device Windows-game compatibility is not implied. TAR.ZST extraction does not make a Linux userspace runnable: this app still does not execute extracted binaries, initialize Wine prefixes, or launch Windows games. Hard links, device nodes and FIFOs are deliberately rejected.


## Runtime execution boundary

After installation, the app can structurally inspect the runtime and run a command smoke test for PRoot, Box64 and Wine. This checks command startup only. It does not include an Android game display server, graphics translation, audio or controls. The app must keep game launch disabled until those pieces and physical-device tests are complete.
