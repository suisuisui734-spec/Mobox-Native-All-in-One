# Runtime manager

The application uses a self-contained Wine 11 runtime package shipped inside the APK. There is no first-run Wine download and no Termux package-manager setup.

## Pinned Wine 11 package

- Runtime ID: `wine11-wow64`
- Version: `11.0`
- Guest ABI: `x86_64-linux-gnu`
- Android target ABI: `arm64-v8a`
- APK asset: `assets/wine11-wow64-x86_64.tar.zst`
- Exact archive size: `693214606` bytes
- SHA-256: `ed22af40b1a393f12703bd0a26dafb8ac5d0f36124892f6daebdc0ad05931bd1`

The package is reused from the already-published Wine 11 release in the former development repository. The CI pipeline downloads that exact archive and refuses to stage it unless size, SHA-256, Zstandard integrity and required Wine paths pass. Gradle independently verifies the same size and SHA-256 before packaging the APK.

## First launch installation

After validating the APK-bundled System Core, the app:

1. Opens the Wine 11 asset directly from the APK.
2. Copies it to a temporary app-private file while calculating SHA-256 and enforcing the exact package size.
3. Promotes the package to the verified filename only after digest validation.
4. Extracts into a staging directory using the safe TAR.ZST extractor.
5. Validates `mobox-runtime.json`, the x86_64 `wine64` ELF, the PE32+ `wineboot.exe`, and the expected Wine library directory.
6. Writes the installed marker only after validation, then deletes the temporary verified archive.

On failure the partial extracted root is removed and no ready marker is committed. A retry revalidates the archive before using it. Later launches validate and reuse the existing runtime.

## System Core

The app bundles Android/Bionic PRoot as its host executable. The `system-core.tar.zst` asset contains the ARM64/glibc guest rootfs and the matching guest Box64 executable, loader and libraries. The runtime manager does not download this base system.

## Graphics

The APK includes the packaged DXVK 2.7 and VKD3D-Proton 3.2 DLL assets. WineD3D is part of Wine 11. Presence of these DLLs does not certify the guest Vulkan/GLX path or a particular GPU's compatibility.

## Development-only online catalog

`runtime-catalog.json` and the online repository reader remain for compatibility and diagnostics. The first-run path and Settings repair action use the pinned APK asset, not the online catalog. The normal setup path therefore does not depend on network connectivity.
