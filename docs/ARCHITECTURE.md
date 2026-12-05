# Mobox Native All-in-One architecture

## Runtime stack

1. **Android application host** — app lifecycle, storage, UI, container settings, log collection, process supervision and launcher.
2. **Android/Bionic native layer** — ARM64 PRoot shipped as an APK native executable.
3. **Linux guest userspace** — app-private ARM64/glibc root filesystem; its own executable Box64 and glibc loader run together inside the guest.
4. **Windows compatibility** — Wine 11.0 WoW64 x86_64 runtime, extracted from the APK asset into app-private storage; each container owns an isolated Wine prefix.
5. **Display/input/audio** — embedded X11 integration sourced from the pinned MagicDesk submodule, Android SurfaceView host, touch/keyboard/gamepad mapping and PipeWire/AAudio host path.
6. **Graphics** — WineD3D from Wine, plus the packaged DXVK 2.7 and VKD3D-Proton 3.2 DLL assets. Renderer selection must be gated by the measured host and guest capabilities.

## One-APK startup path

- The first app launch validates and initializes the embedded System Core archive.
- After the System Core is ready, the app opens the embedded `wine11-wow64-x86_64.tar.zst` asset.
- The archive is copied to a staging file in app-private storage while calculating SHA-256 and enforcing the exact expected byte count.
- Only an exact match is promoted to the verified archive name.
- TAR.ZST extraction is staged separately; the extractor rejects traversal, unsafe symlink targets, unsupported hard links and special device/FIFO entries. Repeated directory headers and repeated regular-file headers are handled using archive order.
- Wine's manifest and required executables are checked before the installed marker is committed.
- Failed extraction removes the partial root but preserves a verified package copy for retry. A successful install removes the temporary package copy.
- Later launches reuse the marked runtime after revalidating its structure.

Box64 is executed from the Linux/glibc guest rootfs. The launcher does not bind an Android/Bionic Box64 over `/usr/local/bin/box64`; the guest loader and libraries stay paired with that executable.

The runtime is stored in app-private storage. The APK embeds the base payload; it does not store game files or individual container prefixes inside the APK.

## How this relates to upstream Mobox

The original Mobox project uses a Termux-hosted glibc environment with Box64/Box86 and selectable Wine packages. This project carries over the Wine + Box64 + glibc + PRoot concepts but replaces the Termux process/package-manager and companion-app assumptions with an Android app-owned implementation.

This target uses the WoW64 + Box64 path. It does not currently include the classic Box86 path. It is therefore an Android-native Mobox-inspired implementation, not an exact clone of all upstream Mobox runtime modes.

## Build inputs

- PRoot source commit: `c0b2d098469a64a88c0a7e240b1a1dc252988cdb`
- Box64 source commit: `76a690cf67ccdfd45900751873d972954001b12c`
- Wine 11.0 WoW64 archive: existing release `wine11-v11.0-b4aceff`, exact size and digest pinned by the application and CI.
- DXVK 2.7 and VKD3D-Proton 3.2: verified by the graphics packaging script.
- Embedded X11 source: pinned Git submodule under `third_party/magicdesk-source`.

Wine 11 is reused from a verified existing package; this build path does not compile Wine again.

## GPU constraints

A bundled DXVK or VKD3D DLL is not a host Vulkan driver. DXVK/VKD3D require a functional x86_64 guest Vulkan path through the Linux guest, Box64, and the device's actual Vulkan driver. Mali drivers are vendor/device-specific. Do not select Turnip for Mali as a generic fallback. WineD3D has a separate OpenGL/GLX path which also needs physical-device validation.

## Definition of done

A release is not final until a physical ARM64 Android device demonstrates:

- clean install and launch without Termux or companion APKs;
- successful first-launch System Core and Wine 11 installation from APK assets;
- recovery after interrupted copy/extraction and app restart;
- Wine prefix initialization and container create/edit/delete;
- desktop/window presentation, audio, touch, keyboard and gamepad behavior;
- actual WineD3D output and a measured guest Vulkan route before enabling DXVK/VKD3D;
- a Windows application or game launching with captured logs and a repeatable test result.

CI compilation and unit tests are necessary, but they do not replace device testing.
