# Target architecture

## Objective

Deliver one Android APK that embeds and supervises the components needed to run Windows x86/x86_64 software on ARM64 Android. The APK must not require a separately installed Termux, Termux:X11, or input-bridge application.

This is a porting and packaging project. The upstream Mobox shell scripts cannot simply be copied into an Android Activity: their assumptions about Termux paths, package manager, process environment, display server, permissions, and package installation have to be replaced by app-owned services.

## Runtime layers

1. **Android host app** — lifecycle, permissions, storage locations, process supervision, logs and UI.
2. **Linux userspace** — an app-private ARM64 userspace with a compatible glibc loader and libraries. It must be reproducible and relocatable.
3. **CPU translation** — Box64 for x86_64 programs. Box86 is a separate optional path for 32-bit x86 where required; do not assume it can be mixed into every WoW64 layout.
4. **Windows compatibility** — Wine runtime, Wine prefix creation, registry/configuration, wineserver lifecycle and architecture-aware library paths.
5. **Display and input** — app-owned display/session integration and touch/gamepad/keyboard input. A companion Termux:X11 APK must not be a runtime requirement.
6. **Graphics** — a validated Vulkan/OpenGL route per GPU family, plus matching DXVK, VKD3D and/or WineD3D components. Do not package a driver from a different GPU vendor as a generic solution.
7. **Container manager** — each container owns its prefix, environment variables, display settings, runtime selection and logs.

## Android-native packaging requirements

- Install immutable runtime files under app-private storage or a read-only packaged asset image; keep mutable prefixes and user data outside the APK.
- Extract large archives transactionally: stage, verify checksums, validate required paths, then atomically activate. Never leave a half-installed runtime as the active runtime.
- Record architecture, version, source URL, license, build flags and SHA-256 for every payload.
- Keep a component manifest and verify it at startup. UI status must reflect actual checks, not hard-coded success.
- Use process/session ownership so app shutdown does not leave Wine or display processes orphaned.
- Capture stdout/stderr and persist bounded logs for installation, wineboot and game launch.
- Avoid assuming root access. The primary execution path must work under Android's app sandbox.
- Do not assume Turnip is suitable for Mali GPUs. Select the graphics backend based on verified device capabilities.

## Container lifecycle

1. Validate that the base runtime is installed and complete.
2. Create a unique container directory and prefix configuration.
3. Initialize the prefix with the selected Wine runtime.
4. Save runtime and graphics selections per container.
5. Start the display/session service, then wineserver and the requested Windows executable.
6. Collect process exit status and logs; stop owned child processes on exit.
7. Preserve the prefix unless the user explicitly removes the container.

## Definition of done

A release is not complete until all of the following are demonstrated on a real ARM64 Android device:

- clean install and first launch without Termux or companion APKs;
- runtime extraction and checksum verification;
- successful Wine loader invocation and wineboot/prefix initialization;
- create, edit, start, stop and delete container flows;
- display, audio, touch, keyboard and gamepad paths;
- at least one DirectX 9/10/11 test through the selected graphics backend;
- recovery from interrupted runtime installation;
- logs that identify the failing layer without crashing the app.

A Gradle build or a screenshot of the UI alone does not satisfy these requirements.
