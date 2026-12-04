# Mobox Native

Mobox-Native is an independent Android ARM64 Windows-compatibility environment. It is built from pinned upstream components and does **not** copy, repackage, or require the Winlator APK.

## Distribution model

The target distribution is **one APK only**. The APK bundles System Core, Wine graphics DLL payloads (DXVK 2.7 and VKD3D-Proton 3.2), and WineD3D through the Wine runtime's built-in implementation. First launch extracts and validates the System Core locally. The Windows compatibility runtime—currently Wine 11 WoW64—is installed separately through Runtime Manager as a verified `.tar.zst` package. Therefore the only large runtime download required for the current configuration is Wine 11; DXVK/VKD3D do not need a separate download.

The existing Wine 11 payload from release `v0.1.0` is reused as a verified CI input to make the separate Wine archive. Routine APK builds do not rebuild Wine 11:
https://github.com/suisuisui734-spec/Mobox-Native/releases/tag/v0.1.0

## Current status

The app includes container setup, per-container settings, Wine prefix initialization, Wine Explorer desktop mode, game-library workflows, embedded X11 display integration and a PipeWire/AAudio host path. It remains experimental: source integration and CI compilation do not prove that PRoot, Wine, graphics or Windows games work on a physical phone. No physical-device compatibility result is claimed.

## Implemented in source

- Native Android dashboard, runtime manager, container workspace lifecycle, complete Windows game-folder import (including nested data/DLL files), EXE selection, and container-sized X11 output.
- Winlator-inspired container-first navigation: container list with Run and context actions, Shortcuts, Input Controls and Settings pages.
- Container setup wizard with per-container display resolution, available renderer profile and Box64 preset; tabbed General, Graphics, Wine, Advanced and Games configuration.
- Container file browser, game folder/EXE import, discovered game shortcuts, safe container duplication/deletion, and persistent app defaults for new containers.
- Wine Explorer virtual desktop through embedded X11, automatic Wine-prefix initialization before opening Desktop Mode or a Windows game, and a touch keyboard panel for desktop sessions.
- Optional PipeWire/AAudio host session in both desktop and game sessions; touch controls can be enabled or hidden from Input Controls.
- Runtime smoke test is optional diagnostics in Settings; it is not a prerequisite for opening the game list. Android emulator/instrumentation tests are intentionally absent from CI.
- Single APK distribution with APK-bundled System Core and separately installed Wine 11.
- Runtime archive download/import, digest verification, bounded extraction, manifest and ELF checks.
- Java PRoot argument-vector builder, Wine prefix initialization flow and Wine process supervisor.
- Runtime preflight validates the Wineboot PE32+ x86_64 launcher in addition to PRoot, Box64 and Wine ELF files.
- A Wine prefix is marked ready only after `system.reg`, `user.reg`, `userdef.reg`, and `drive_c/windows` are present; stale readiness markers are rejected.
- Device-side command smoke test attempting PRoot guest shell, Box64 `--version`, and Wine `--version`.
- JNI Android-host Vulkan diagnostics (GPU identity, API/driver version, graphics-queue visibility, BC/ETC2/ASTC texture-compression features, swapchain, maintenance5, descriptor-indexing API/extension visibility, robustness2 and push-descriptor extension visibility. Descriptor-indexing feature bits are not yet queried). These are host-side observations, not guest Vulkan support certification.
- Per-container graphics selection: WineD3D (built into Wine 11), APK-bundled DXVK 2.7 for D3D9/10/11, VKD3D-Proton 3.2 for D3D12, or both. Native DLLs are installed into the container's Wine prefix with backup/restore handling; renderer use is gated by Android Vulkan host feature checks.
- Android host EGL/OpenGL ES pbuffer probe (vendor, renderer and GLES version); this does not claim guest desktop OpenGL/GLX support.
- Bounded process-tree termination for the PRoot game process and embedded X11 app_process session.
- Embedded X11 server source integration from a pinned GPL-3.0 source submodule.
- Experimental X11 session bridge: app_process launch, session/authentication handshake, X11 connection, Android `SurfaceView`, per-container resolution, Xauthority/socket bind mounts, direct touch/keyboard forwarding, a basic optional on-screen WASD/action-key overlay, and a basic physical gamepad-to-keyboard fallback (left stick/D-pad plus common face/shoulder buttons). This is not XInput/DirectInput emulation.
- Game EXEs launch with the containing folder as Wine's working directory, so relative DLL and game-data lookups have the correct base path.
- In-app display of open-source license notices.

## Remaining blockers before claiming game compatibility

- PRoot, Box64, Wine prefix initialization, and the embedded X11 server have not been proven together on the target physical Android device.
- The X11 server's Android process startup, Unix socket, Binder handshake, and Vulkan/software surface presentation still require device testing.
- The WineD3D profile selects Wine's built-in Direct3D DLLs, but the guest OpenGL/GLX rendering path still needs validation on the target device.
- VKD3D-Proton/Direct3D 12 has not been integrated or validated.
- The Mali Vulkan driver and required extensions must be measured on the target phone. Turnip is not a generic Mali driver.
- DXVK/Vulkan and VKD3D-Proton/Direct3D 12 are not integrated. Mali host Vulkan diagnostics do not provide the x86_64 guest Vulkan bridge required by DXVK/VKD3D. The renderer selector therefore exposes only Automatic and WineD3D; unsupported translation layers are not shown.
- The audio host session is integrated but audio playback, latency and stability require physical-device verification. Gamepad input is mapped to keyboard events, not native XInput/DirectInput emulation; physical mouse pointer events are not yet mapped.
- Frame pacing, memory pressure, thermal behavior, and a real Windows game compatibility matrix have not been measured.

The launcher checks that the packaged runtime files are present and executable before starting Wine. The optional runtime smoke test is diagnostic only. A successful APK build, Vulkan enumeration, or runtime command smoke test is not a successful game test.

## Build

The `.github/workflows/build-full-runtime.yml` pipeline builds pinned Android PRoot, Android/Bionic Box64, the ARM64/glibc guest rootfs and the standalone Wine 11 package input. It also downloads and SHA-256 verifies the pinned upstream DXVK 2.7 and VKD3D-Proton 3.2 release archives, packages their Windows DLLs and license files, and stages the resulting graphics asset into the APK. It stages the host executables under `jniLibs/arm64-v8a`, embeds the System Core asset, runs unit tests and emits **one debug APK artifact**. After the PR is merged, a successful build on `main` publishes Wine 11 as a separate immutable release asset and writes its URL, exact size and SHA-256 to `runtime-catalog.json`. A manual workflow dispatch on `main` can also run the publisher.

Until that release catalog entry exists, Runtime Manager must show Wine 11 as unavailable. The catalog is intentionally empty by default.

## Source and licenses

The embedded X11 source is included as a recursively pinned submodule under `third_party/magicdesk-source`. It is GPL-3.0; the corresponding source, root license, third-party notices, and in-app license screen are provided. Wine is LGPL-2.1-or-later, PRoot is GPL-2.0, and Box64 is MIT. See [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

