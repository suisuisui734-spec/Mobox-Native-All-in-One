# Mobox Native All-in-One

An independent Android ARM64 Windows-compatibility environment based on the useful runtime concepts of the original Mobox project. The distribution target is **one APK**: no separately installed Termux, Termux:X11, Input Bridge, or post-install Wine download.

This is not a byte-for-byte port of upstream Mobox. The app owns its Android process lifecycle, private Linux userspace, display/input integration, runtime installer, and per-container Wine prefixes.

## Single-APK distribution

The configured CI build embeds these components in one APK:

- **Android host:** Android app, ARM64 native PRoot executable and UI/runtime integration.
- **System Core:** ARM64/glibc guest root filesystem containing the matching guest Box64 executable, AArch64 glibc loader and dependencies.
- **Windows runtime:** the already-published Wine 11.0 WoW64 archive, copied into the APK unchanged after SHA-256 and size verification.
- **Graphics payload:** packaged DXVK 2.7 and VKD3D-Proton 3.2 Windows DLLs and notices. WineD3D is provided by Wine itself.
- **Display and audio:** embedded X11 source integration and the app's PipeWire/AAudio host path.

On first launch, the app initializes the bundled System Core, then copies the embedded Wine 11 archive into app-private storage, verifies its SHA-256, extracts it transactionally, and validates the Wine manifest, `wine64`, and `wineboot`. Subsequent launches reuse the validated local installation. Runtime setup does not require network access.

The pinned Wine 11 package is reused from the existing published release; this pipeline does **not** rebuild Wine 11:
https://github.com/suisuisui734-spec/Mobox-Native/releases/tag/wine11-v11.0-b4aceff

The Wine package is 693,214,606 bytes and its expected SHA-256 is recorded in `RuntimeRepository.java`, the Gradle pre-build verifier, and the CI download step. The workflow refuses to build if the embedded file does not match.

## Architecture choices and limits

- Wine 11 WoW64 + Box64 is the selected x86_64 path. The classic Box86-based legacy Mobox path is not currently bundled.
- The Linux guest uses its own glibc Box64 binary and loader; Android/Bionic PRoot is the only separately packaged host runtime executable. Do not bind Android `/system` or a Bionic Box64 over guest paths.
- PRoot provides the guest filesystem view without requiring root.
- The app embeds its display/input integration rather than requiring a separate Termux:X11 APK.
- DXVK/VKD3D DLL payloads can be included in the APK, but that alone does not prove an operational guest Vulkan path. Mali support must be measured on the target device. Turnip is not a generic Mali driver.
- WineD3D uses Wine's built-in implementation; its guest OpenGL/GLX path still requires device validation.
- Current physical-device testing is not claimed. A successful CI APK build is not proof that Wine boot, desktop rendering, audio, input, DirectX translation, or a Windows game works on a particular phone.

## Build

GitHub Actions workflow: [Build single Mobox Native APK](.github/workflows/build-full-runtime.yml)

The workflow builds pinned PRoot and Box64 components, packages the glibc System Core, retrieves and verifies the existing Wine 11 package without rebuilding it, packages the graphics DLLs, and runs:

```bash
gradle --no-daemon --console=plain :app:testDebugUnitTest :app:assembleDebug
```

The APK artifact is named `mobox-native-single-apk`. The pipeline uses JDK 17, Android SDK 36, and the pinned Gradle version in the workflow.

## Device validation still required

Before calling a release final, install it on a physical ARM64 Android device and verify: first-launch extraction, restart/recovery, Wine prefix creation, create/edit/delete container, desktop session, display orientation/resolution, audio, touch/keyboard/gamepad input, WineD3D rendering, Vulkan capability checks, and at least one real Windows application. Record device model, Android build, GPU, logs, and SHA-256 with the test report.

See:
- [Architecture](docs/ARCHITECTURE.md)
- [Original Mobox audit](docs/UPSTREAM_MOBOX_AUDIT.md)
- [Runtime packaging](runtime/README.md)
- [Third-party notices](THIRD-PARTY-NOTICES.md)
