# Upstream Mobox inspection

Repository inspected: https://github.com/olegos2/mobox  
Default branch: main  
Repository state at inspection: archived/read-only.

## What the upstream project actually is

The upstream README describes Mobox as a project for running Windows x86 applications in Termux using Box64 and Wine. Its documented installation requires separate Termux, Termux:X11 and Input Bridge Android apps, then runs an install script from inside Termux.

The install script performs Termux package setup, prepares a glibc directory under the Termux prefix, downloads a package-manager script, synchronizes packages, and links the Mobox launcher command into the Termux path.

## Runtime variants shown by the upstream installer

The installer presents two choices:

- previous Mobox using Box86;
- a newer WoW64 installation path.

The package synchronization names in the inspected installer are wine-ge-custom-8-25 for the older path and wine-9.3-vanilla-wow64 for the newer path.

Therefore, it is inaccurate to describe upstream Mobox as requiring Wine 11 or as being based on Proton. Wine is selected/managed through the Mobox package-management path. Runtime variants can change over time, so the exact package names above describe the inspected installer, not a promise that they remain current.

## Consequences for this project

A true one-APK implementation has to replace several external-app assumptions:

- Termux app process and prefix directories;
- Termux package manager and package repositories;
- Termux:X11 app and its session lifecycle;
- Input Bridge companion app;
- Termux-specific paths, environment and service commands.

The target app may preserve Mobox's useful runtime concepts and menu workflows, but it needs Android-native process, storage, display and input integration.

## Upstream dependencies referenced by Mobox

The upstream Indonesian README lists Box64, Box86, DXVK, DXVK-ASYNC, VKD3D, D8VK, Termux app, Termux:X11, Wine, Wine-GE, Mesa/VirGL and other third-party components. They have separate upstreams and licenses. Each payload must be reviewed individually before redistribution.

## Scope and limitations of this audit

This note is based on the upstream repository's README and its top-level install script. It is not a full audit of every package-manager repository, binary artifact, patch or runtime build.
