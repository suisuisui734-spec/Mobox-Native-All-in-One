# Engine architecture decision

## Project goal

Mobox-Native is an independent Android ARM64 Windows compatibility environment. Its app UI, runtime management, container model and direct-game workflow are developed in this repository. It does not use or repackage the Winlator APK. Upstream libraries may be integrated from source with pinned revisions and retained licenses.

## CPU and Windows compatibility path

1. Android Java UI and process lifecycle on ARM64.
2. Android-Bionic PRoot is the host executable and provides a rootless Linux guest view using ptrace.
3. The pinned Ubuntu ARM64/glibc rootfs supplies the executable ARM64 Box64 binary, its AArch64 glibc loader/libraries, and the Wine 11 x86_64 WoW64 runtime mounted at `/wine-rootfs`.
4. Guest Box64 uses ARM DynaRec to translate x86_64 Linux code. It is executed as a Linux/glibc guest program, not replaced by a Bionic binary from the Android host.
5. Wine 11 implements Windows APIs and loads Windows PE programs.
6. Wine's Windows process connects to the embedded Linux/X11 display server through the guest's DISPLAY, XAUTHORITY and Unix socket path.

Box64 does not directly execute Windows PE files; Wine remains required.

## Display and input

The repository pins the MagicDesk source tree (GPL-3.0) as a recursive source submodule. Its X11 runtime and hosted graphics library are compiled as Android library modules and embedded into the Mobox-Native APK. The app launches its X11 server under the same app UID, authenticates its Binder startup handshake, creates an X11 session, and presents the output on an Android SurfaceView.

The experimental app bridge currently forwards basic touch and Android key events to the X11 output. This is an initial display architecture, not yet a device-validated graphics environment. The native X11 renderer's ability to present the desktop must be tested separately from Wine's Direct3D compatibility.

## Graphics translation boundary

There are two different graphics problems:

- X11 output rendering: drawing the guest X server's screen into an Android Surface.
- Windows game graphics translation: translating Direct3D calls made by Wine applications into Android-compatible OpenGL/Vulkan operations.

The JNI Vulkan diagnostic enumerates the Android physical device and selected feature properties. WineD3D is supplied by the Wine 11 runtime. DXVK 2.7 (D3D9/10/11) and VKD3D-Proton 3.2 (D3D12) Windows DLL payloads are bundled in the APK and installed into each selected Wine prefix. The app gates their use on the host Vulkan API/extension checks, but this does not prove the x86_64 Box64 guest can render correctly through the phone's Mali driver. End-to-end graphics and game compatibility still require physical-device testing. Turnip is not a generic driver for Mali GPUs.

## Runtime package boundaries

The app ships as one APK. It embeds Android-Bionic PRoot in `jniLibs/arm64-v8a` plus the ARM64/glibc guest rootfs containing the guest Box64 executable, its loader and dependencies. First launch extracts and validates the System Core from `assets/system-core.tar.zst`.

Wine 11 WoW64 is a separately downloaded package with a versioned `mobox-runtime.json` manifest. The downloader verifies HTTPS, exact size and SHA-256; installation validates the Wine ELF and wineboot PE32+ launcher before writing the installed marker. The v0.1.0 composite release is reused only as the pinned source input for creating the standalone Wine archive. Routine APK builds do not rebuild Wine 11.

## Validation status

Source integration and CI compilation are not physical-device validation. The PRoot → Box64 → Wine chain, Wine prefix, app_process X server, Binder/Unix socket handshake, X11 Surface presentation, graphics translation, audio, input and actual Windows-game compatibility must all be tested on physical ARM64/Mali hardware.

A CLI smoke test only proves commands start and return; a Vulkan probe only proves Android can enumerate a physical device. Neither proves game compatibility.
