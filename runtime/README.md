# ARM64 runtime payload contract

No runtime binary payload is currently included in this repository.

The Android APK shell is not a functioning emulator until a verified ARM64 runtime bundle is supplied. Do not replace missing binaries with empty files or placeholder executables.

## Expected source payload directory

runtime/payload/arm64-v8a/

Required files are described by manifest.json. The initial schema is:

    {
      "schema_version": 1,
      "abi": "arm64-v8a",
      "files": {
        "rootfs": "rootfs.tar.zst",
        "box64": "bin/box64",
        "wine": "wine/bin/wine"
      }
    }

The archive must contain the relocatable glibc userspace needed by the selected Box64 and Wine builds. The Box64 and Wine paths must be executable ARM64-compatible files with all required shared libraries resolvable within the runtime.

## Before adding a payload

For every component, record:

- upstream project and exact release/commit;
- download/build source and SHA-256;
- license and redistribution obligations;
- target ABI and minimum Android/API assumptions;
- build flags and patches;
- loader and shared-library dependencies;
- device-level startup/test results.

Graphics components must be a separately validated set for the target GPU/API. A generic DXVK archive is not a graphics driver, and Turnip must not be treated as a Mali driver.

## Installation policy

The app must stage extraction in a temporary directory, validate the manifest and required files, verify checksums, then activate the runtime atomically. Interrupted or failed installs must leave the previous working runtime untouched.

Do not commit large runtime bundles or proprietary/vendor GPU libraries without checking their redistribution terms. A small source manifest is not evidence that the actual payload is complete.
