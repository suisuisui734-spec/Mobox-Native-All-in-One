# Runtime payload contract

The large runtime archives are generated/downloaded by the GitHub Actions workflow and staged into the APK at build time. They are not committed as multi-hundred-megabyte Git blobs.

## Wine 11 WoW64

The build reuses the existing published archive:

- Asset path inside APK: `assets/wine11-wow64-x86_64.tar.zst`
- Package ID: `wine11-wow64`
- Version: `11.0`
- ABI: `arm64-v8a`
- Archive: `tar.zst`
- Exact size: `693214606` bytes
- SHA-256: `ed22af40b1a393f12703bd0a26dafb8ac5d0f36124892f6daebdc0ad05931bd1`
- Upstream package release: https://github.com/suisuisui734-spec/Mobox-Native/releases/download/wine11-v11.0-b4aceff/mobox-wine11-wow64-x86_64.tar.zst

The APK build fails if the Wine archive is missing, has the wrong byte count, or fails SHA-256. The app verifies the same values again when importing the asset on first launch. No Wine download is required after installing the APK.

## System Core

The workflow builds Android/Bionic PRoot and Box64 host executables, then creates an ARM64/glibc guest rootfs with Box64. The resulting `system-core.tar.zst` is bundled as an APK asset. The app stages and validates it before activating the guest root.

## Graphics runtime

The workflow downloads pinned DXVK 2.7 and VKD3D-Proton 3.2 archives, validates their upstream hashes, and packages the DLLs and license notices into `graphics-runtime.zip`. WineD3D comes from Wine 11.

Bundled DLL availability is not proof of a working guest Vulkan/OpenGL path. The Mali driver, guest Vulkan bridge, GLX path and actual game rendering need physical-device tests.

## Safety of installation

- Exact byte count and SHA-256 are checked before extraction.
- Archives are staged before activation.
- Archive extraction rejects absolute/traversal paths, duplicate files, hard links and special device entries.
- Guest-root symlinks are validated and rebased safely.
- The previous valid runtime is never replaced by a partially extracted root.
- App-private storage is used for extracted runtime files and mutable Wine prefixes.
