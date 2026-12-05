# Single APK architecture

## Distribution requirement

The distributable application is one APK containing:

- Android UI and native host libraries;
- Android/Bionic PRoot;
- the ARM64/glibc guest System Core containing its matching guest Box64 and loader;
- the Wine 11.0 WoW64 runtime archive;
- DXVK/VKD3D DLL payloads and the X11 keyboard/display assets.

Users do not install Termux, Termux:X11, Input Bridge or a separate Wine package.

## First launch

The APK stores immutable payloads as uncompressed assets where required. System Core is initialized first. Wine 11 is then copied from its APK asset, verified against pinned size/SHA-256, extracted to a staging directory and activated only after manifest and executable validation. Per-container Wine prefixes and game data remain mutable app-private data outside the APK.

## Build pipeline

The full runtime workflow builds pinned PRoot and Box64 components, packages the glibc rootfs and graphics DLLs, downloads the previously published Wine 11 archive without recompiling Wine, checks its byte count and SHA-256, stages it under `app/src/main/assets`, and builds the APK.

Wine 11 remains the same previously validated payload. The build does not compile Wine 11 again.

## Practical limits

The APK is large because it includes the Wine archive. First launch requires enough app-private storage to hold the verified archive temporarily and its extracted runtime. The extracted prefix and game files use additional storage.

A single APK and a successful CI build do not guarantee that a game will render. Guest Vulkan/GLX, Mali driver behavior, audio, input, thermal behavior and game compatibility still require physical-device tests.
