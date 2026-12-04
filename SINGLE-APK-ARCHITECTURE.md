# Single-APK modular system architecture

Mobox Native ships as **one APK**. There are no separate Online and Bundle APK flavors.

## APK-bundled System Core

The Android build embeds `app/src/main/assets/system-core.tar.zst`. On first launch,
System Initialization extracts it to app-private storage and validates the manifest,
Android ARM64 PRoot, ARM64/glibc Box64 and Linux rootfs before marking it ready.

The System Core package contains:
- Android-Bionic ARM64 PRoot, stored in the APK native-library directory so Android extracts it with executable permissions
- Android/Bionic ARM64 Box64 host executable, also stored in the APK native-library directory
- ARM64/glibc Linux root filesystem, including its guest Box64 executable and required loader

It deliberately excludes Wine and Proton. The build must generate this archive from
pinned, license-audited component outputs; a placeholder archive or empty marker is
not acceptable. If the asset is absent, the app must report System Core unavailable
and must not claim the engine is ready.

## Downloadable runtimes and components

Wine 11 is installed through Runtime Manager as a separately versioned package.
Proton and alternative graphics/translation components may be offered only after
their packages, ABI requirements, checksums, licenses and compatibility constraints
are published in the catalog. The built-in defaults are the versions physically
shipped in the APK; the UI must distinguish installed, downloadable and unavailable
components instead of showing fake installed states.

## Container lifecycle

A container stores its own configuration and Wine prefix. Runtime assignment is
per-container. A prefix is not considered initialized until the real Wine
initializer succeeds. Windows launching remains disabled until the actual
PRoot -> Box64 -> Wine process chain and physical-device smoke tests pass.

## Build integration gate

The release workflow must assemble System Core from the pinned PRoot and Box64/rootfs
artifacts, copy the resulting archive to `app/src/main/assets/system-core.tar.zst`,
then build exactly one APK artifact. Wine 11 is published separately as a verified
runtime asset with immutable URL, exact byte size and SHA-256. Until that release
asset exists, the runtime catalog stays empty and Wine 11 must be shown as unavailable.
