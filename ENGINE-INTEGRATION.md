# Native engine integration status

## Integrated in the repository

- Android ARM64 app shell, runtime manager, container lifecycle, EXE selection and per-container Wine prefix workspace.
- Published composite Wine 11 + Box64 + Android PRoot runtime v0.1.0. The APK workflow downloads it and verifies the exact SHA-256 before the bundled build.
- Java PRoot argument-vector builder and bind-mount API.
- Wine prefix initializer invoking `wineboot -u`, checking its exit status and registry hive before marking a prefix.
- Windows EXE supervisor using PRoot → Box64 → Wine 11.
- Runtime CLI smoke test that attempts PRoot guest-shell, Box64 version, and Wine version commands on the installed device.
- JNI Vulkan probe enumerating Android physical-device properties, graphics queue availability, BC/ETC2/ASTC texture-compression feature bits, and swapchain-extension visibility.
- Android host EGL/OpenGL ES pbuffer probe reporting GLES vendor, renderer, and version (host capability only; it does not expose guest GLX).
- Embedded X11/hosted graphics source from a recursively pinned GPL-3.0 submodule.
- Experimental `EmbeddedX11Display` lifecycle: app_process server, same-UID Binder startup handshake, per-session Xauthority cookie, X11 connection, Android `SurfaceView`, and basic touch/keyboard forwarding.
- Experimental `GameDisplayActivity` starts the X11 session before invoking Wine and binds the display socket/authority path into the PRoot guest.
- SAF game-folder importer copies nested game data/DLLs into a container with bounded size/entry count and lists discovered `.exe` files.
- Wine starts with the selected executable's directory as PRoot working directory; relative path traversal is rejected.
- Embedded X11 screen dimensions follow the container's configured resolution.
- Game display includes an optional basic overlay mapping WASD, E/Q, Space, Shift, Ctrl and Tab touch buttons to X11 keyboard events; active virtual keys are released on teardown.
- A basic physical gamepad fallback maps left-stick/D-pad movement and common face/shoulder buttons to keyboard events, with dead-zone handling and release on Activity pause. This is not native XInput or DirectInput.
- In-app open-source license notice display.

## Not yet proven or still missing

- No physical-device test result is recorded for the complete app_process → X11 → PRoot → Box64 → Wine chain.
- The runtime smoke test is a command-line diagnostic only; it does not initialize a Wine prefix or run a GUI game.
- Wine prefix initialization is implemented in source but not verified on the target phone.
- Embedded X11 server startup, Binder authentication, display number allocation, socket path, and Surface presentation need physical-device validation.
- The embedded X11 renderer is not Wine's Direct3D backend. There is no validated WineD3D/OpenGL or DXVK/Vulkan graphics translation path yet.
- VKD3D-Proton/Direct3D 12 support is not integrated.
- The app now creates filesystem Unix-domain audio server sockets through a small JNI/POSIX bridge and forwards accepted descriptors to the embedded PipeWire/AAudio engine. This resolves the Android Java API mismatch in the previous socket implementation, but audio playback, guest-client interoperability, suspend/resume and device behavior still require physical-device validation.
- Native XInput/DirectInput devices, remappable controller profiles and haptics remain incomplete. The current controller support is a keyboard fallback for games that accept keyboard input.
- Game and X11 shutdown now attempts bounded descendant termination via the owning process PID; this still needs stress testing on Android to catch orphan processes.
- No compatibility list, benchmark, FPS/frame-pacing, thermal, or memory results exist for the Infinix Hot 50 4G.


## Mali graphics route decision

The Android host diagnostics are intentionally separated from the Wine guest graphics stack:

- Upstream Mesa Panfrost documents OpenGL ES 3.1 support for Mali-G57, but its current supported Vulkan table does not list G57 as a Vulkan target: https://docs.mesa3d.org/drivers/panfrost.html
- A community PanVK-on-Android/kbase effort advertises Mali-G57 coverage, but labels the driver experimental and requests device testing: https://github.com/zenithblue-oss/panvk-kbase-android
- Therefore this repository does not bundle that experimental driver or select it as a default DXVK backend.
- The Android app's own Vulkan loader and GLES context cannot simply be assumed to be available to the glibc Wine guest. A compatible guest bridge/driver and a working X11/GLX presentation path must be demonstrated first.
- Do not substitute Qualcomm Turnip for Mali. It is not a generic Mali Vulkan driver.

The next valid graphics milestone is an on-device X11 test client, followed by a WineD3D/OpenGL test on the target device. DXVK is a separate milestone and must be enabled only after guest Vulkan and required device features are proven. VKD3D-Proton remains out of scope until a distinct D3D12 test succeeds.

## Required validation gates

1. Install the bundled APK on physical ARM64 Android and inspect the PRoot, Box64 and Wine smoke-test logs.
2. Initialize a Wine prefix and confirm registry state persists across app restarts.
3. Start the embedded X server; verify its same-UID app_process context, Binder handshake, display allocation, socket and Xauthority files.
4. Launch a small X11 test client in the guest and confirm rendering to the app SurfaceView. Then test a simple Wine GUI program.
5. Verify the GPU, host EGL/GLES renderer, Vulkan graphics queue, BC texture-compression feature, and required extensions on the actual Mali device before selecting a Direct3D translation route.
6. Confirm whether the Wine guest can access a real desktop OpenGL/GLX or Vulkan implementation. Host GLES/Vulkan enumeration alone is not a translation bridge.
7. Integrate and validate one Direct3D 9/10/11 path end-to-end (WineD3D/OpenGL or DXVK/Vulkan); do not enable it from a version string alone.
8. Add and validate audio output, full touch/gamepad controls, window handling, crash logs, and repeated clean shutdown.
9. Run a repeatable game compatibility and performance matrix before describing the emulator as comparable to Winlator.


## Launch policy

A passing structural preflight or CLI smoke test must never be presented as `Engine Ready`. The game path is experimental until the display, graphics, input, audio and real game launch pass on the target device.
