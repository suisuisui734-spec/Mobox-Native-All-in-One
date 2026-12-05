package com.suisuisui.moboxnative;

import android.content.Context;
import java.io.File;

/**
 * Structural preflight for the Java ProcessBuilder -> PRoot -> Box64 -> Wine path.
 * This is not proof that a Windows program or game will run successfully.
 */
public final class EngineStatus {
    private EngineStatus() {}

    public static final class Report {
        public final boolean bridgePresent;
        public final boolean prootPresent;
        public final boolean box64Present;
        public final boolean winePresent;
        public final boolean winebootPresent;
        public final boolean launcherSupported;
        public final String detail;

        Report(boolean bridge, boolean proot, boolean box64, boolean wine,
               boolean wineboot, boolean launcher, String detail) {
            this.bridgePresent = bridge;
            this.prootPresent = proot;
            this.box64Present = box64;
            this.winePresent = wine;
            this.winebootPresent = wineboot;
            this.launcherSupported = launcher;
            this.detail = detail;
        }

        public boolean ready() {
            return prootPresent && box64Present && winePresent && winebootPresent && launcherSupported;
        }
    }

    public static Report inspect(Context context) {
        String buildId = "";
        boolean bridge = false;
        try {
            bridge = NativeEngine.isLoaded() && "arm64-v8a".equals(NativeEngine.targetAbi());
            if (bridge) {
                buildId = NativeEngine.buildId();
                bridge = !buildId.isEmpty();
            }
        } catch (LinkageError | RuntimeException ignored) {
            bridge = false;
        }

        SystemCoreManager.Report core = SystemCoreManager.inspect(context);
        File prootFile = SystemCoreManager.hostProot(context);
        File box64File = SystemCoreManager.guestBox64(context);
        boolean proot = core.ready && prootFile.isFile() && prootFile.canExecute()
                && ElfBinaryInspector.isAarch64Executable(prootFile);
        boolean box64 = core.ready && box64File.isFile() && box64File.canRead()
                && box64File.canExecute() && ElfBinaryInspector.isAarch64Executable(box64File);

        File wineRoot = WineRuntimeManager.find(context);
        File wineFile = WineRuntimeManager.wine64(context);
        File winebootFile = wineRoot == null ? null
                : new File(wineRoot, "usr/lib/wine/x86_64-windows/wineboot.exe");
        boolean wine = wineFile != null && ElfBinaryInspector.isElf64(wineFile, ElfBinaryInspector.EM_X86_64);
        boolean wineboot = winebootFile != null && ElfBinaryInspector.isPeX64Executable(winebootFile);
        boolean launcher = core.ready && proot && box64 && wine && wineboot
                && SystemCoreManager.linuxRoot(context).isDirectory();

        String detail = (bridge
                ? "Optional JNI diagnostics bridge loaded (" + buildId + "); "
                : "Optional JNI diagnostics bridge unavailable (not required by the Java launcher); ")
                + (core.ready ? core.detail + "; " : "System Core unavailable: " + core.detail + "; ")
                + (proot ? "Android ARM64 PRoot valid; " : "Android ARM64 PRoot missing or invalid; ")
                + (box64 ? "ARM64/glibc guest Box64 executable valid; "
                    : "ARM64/glibc guest Box64 missing, invalid or not executable; ")
                + (wine ? "separately installed Wine 11 ELF valid; " : "Wine 11 runtime not installed or invalid; ")
                + (wineboot ? "Wineboot PE32+ x86_64 launcher valid; " : "Wineboot launcher missing or invalid; ")
                + (launcher
                    ? "ProcessBuilder launch prerequisites are present; actual Wine/game execution still needs device testing."
                    : "ProcessBuilder launch prerequisites are incomplete.");
        return new Report(bridge, proot, box64, wine, wineboot, launcher, detail);
    }

    public static boolean isAvailable(Context context) {
        return inspect(context).ready();
    }

    @Deprecated
    public static boolean isAvailable() {
        return false;
    }

    public static String message() {
        return "The Java launcher requires APK System Core and a verified separate Wine 11 runtime.";
    }
}
