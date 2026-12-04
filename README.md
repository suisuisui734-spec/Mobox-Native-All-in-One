# Mobox Native All-in-One

Android-native packaging project inspired by the upstream Mobox architecture. The goal is a single installable APK that owns its Linux userspace, Wine prefix management, display/input integration, and graphics configuration without requiring the user to install Termux or companion APKs.

**Current status: bootstrap only.** This repository currently contains the Android build shell and engineering documentation. It does not yet contain a working Linux userspace, glibc rootfs, Box64/Box86 binaries, Wine runtime, graphics stack, or a functioning Windows container. The first APK produced by CI is a development shell, not a playable emulator.

## Project rules

- Use the original Mobox repository as the architectural reference, not as source to copy blindly.
- Keep runtime components traceable to upstream projects, versions, build options, and licenses.
- Do not mix unrelated forks or silently substitute binaries.
- Reuse an existing Wine 11 payload only after validating its ABI, loader, libraries, prefix behavior, and license/provenance.
- Keep the APK self-contained for its base runtime. Game files and per-game data remain user supplied.
- Never show a component as installed until its payload and runtime checks pass.
- A successful Gradle build is not proof that Wine or a Windows game runs.

## Build

The repository uses Android Gradle Plugin 8.7.3 and Java 17. GitHub Actions builds a debug APK on pushes, pull requests, and manual dispatch.

    gradle --no-daemon :app:assembleDebug

Artifact path: app/build/outputs/apk/debug/app-debug.apk

## Runtime payload

The actual ARM64 runtime is intentionally not fabricated or replaced with placeholder binaries. See runtime/README.md and docs/ARCHITECTURE.md for the required integration contract.

Run the payload structure validator with:

    bash scripts/verify-runtime-payload.sh

It will report missing payload files until a verified bundle is added.

## Upstream references

- https://github.com/olegos2/mobox
- https://github.com/ptitSeb/box64
- https://github.com/ptitSeb/box86
- https://www.winehq.org/
- https://github.com/doitsujin/dxvk
- https://github.com/HansKristian-Work/vkd3d-proton
- https://github.com/termux/termux-x11

See docs/UPSTREAM_MOBOX_AUDIT.md for the repository inspection notes.
