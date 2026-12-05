package com.suisuisui.moboxnative;

import android.content.Context;
import java.io.File;

/**
 * Compatibility facade for the existing container/process code.
 * The System Core is APK-bundled; Wine 11 is installed separately.
 */
public final class RuntimeBundle {
    public static final String RUNTIME_ID = WineRuntimeManager.RUNTIME_ID;

    private final File wineRoot;
    private final File linuxRoot;
    private final File nativeLibraryDirectory;

    private RuntimeBundle(File wineRoot, File linuxRoot, File nativeLibraryDirectory) {
        this.wineRoot = wineRoot;
        this.linuxRoot = linuxRoot;
        this.nativeLibraryDirectory = nativeLibraryDirectory;
    }

    /** Returns the installed Wine component root (the historic API name is retained). */
    public File root() { return wineRoot; }
    public File proot() { return new File(nativeLibraryDirectory, "libproot.so"); }
    public File linuxRoot() { return linuxRoot; }
    public File wineRoot() { return wineRoot; }
    /** ARM64/glibc Box64 executable supplied by the Linux guest rootfs. */
    public File box64() { return new File(linuxRoot, "usr/local/bin/box64"); }
    public File wine64() { return new File(wineRoot, "usr/lib/wine/wine64"); }
    public File wineboot() { return new File(wineRoot, "usr/lib/wine/x86_64-windows/wineboot.exe"); }

    public static RuntimeBundle find(Context context) {
        SystemCoreManager.Report core = SystemCoreManager.inspect(context);
        if (!core.ready) return null;
        File wineRoot = WineRuntimeManager.find(context);
        if (wineRoot == null) return null;
        String nativePath = context.getApplicationInfo().nativeLibraryDir;
        if (nativePath == null || nativePath.isEmpty()) return null;
        RuntimeBundle bundle = new RuntimeBundle(wineRoot, SystemCoreManager.linuxRoot(context),
                new File(nativePath));
        return bundle.isCompleteLayout() ? bundle : null;
    }

    private boolean isCompleteLayout() {
        File guestLoader = new File(linuxRoot, "lib/ld-linux-aarch64.so.1");
        return linuxRoot.isDirectory()
                && proot().isFile() && proot().canRead() && proot().canExecute()
                && ElfBinaryInspector.isAarch64Executable(proot())
                && box64().isFile() && box64().canRead() && box64().canExecute()
                && ElfBinaryInspector.isAarch64Executable(box64())
                && guestLoader.isFile() && guestLoader.canRead() && guestLoader.canExecute()
                && ElfBinaryInspector.isAarch64Executable(guestLoader)
                && WineRuntimeManager.isValidRoot(wineRoot, wineRoot.getParentFile().getName())
                && wine64().canExecute()
                && ElfBinaryInspector.isPeX64Executable(wineboot());
    }
}
