package com.suisuisui.moboxnative;

import android.content.Context;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Installs and validates the APK-bundled ARM64 System Core. Wine is separate. */
public final class SystemCoreManager {
    public static final String ASSET_NAME = "system-core.tar.zst";
    private static final String CORE_DIR = "system/core";
    private static final String READY_MARKER = "mobox-system-core-v1";
    private SystemCoreManager() {}

    public static final class Report {
        public final boolean ready;
        public final String detail;
        Report(boolean ready, String detail) { this.ready = ready; this.detail = detail; }
    }

    public static File root(Context context) {
        return new File(context.getFilesDir(), CORE_DIR);
    }

    /** Executables stored under nativeLibraryDir are extracted by Android and can be launched. */
    public static File hostProot(Context context) {
        return new File(context.getApplicationInfo().nativeLibraryDir, "libproot.so");
    }

    public static File guestBox64(Context context) {
        return new File(linuxRoot(context), "usr/local/bin/box64");
    }

    public static File guestGlibcLoader(Context context) {
        return new File(linuxRoot(context), "lib/ld-linux-aarch64.so.1");
    }

    public static File linuxRoot(Context context) {
        return new File(root(context), "linux-rootfs");
    }

    public static Report inspect(Context context) {
        File root = root(context);
        if (!root.isDirectory()) return new Report(false, "APK-bundled System Core has not been initialized.");
        try {
            JSONObject manifest = readManifest(root);
            if (manifest.optInt("schema_version", -1) != 1
                    || !"mobox-system-core".equals(manifest.optString("system_id"))
                    || !"arm64-v8a".equals(manifest.optString("target_abi"))
                    || manifest.optBoolean("wine_included", true)) {
                return new Report(false, "System Core manifest is incompatible or contains a Wine payload.");
            }

            File packagedProot = new File(root, "bin/proot");
            File linuxRoot = new File(root, "linux-rootfs");
            File guestBox64 = guestBox64(context);
            File glibcLoader = guestGlibcLoader(context);
            File androidProot = hostProot(context);
            if (!ElfBinaryInspector.isAarch64Executable(packagedProot) || !packagedProot.canExecute()) {
                return new Report(false, "System Core PRoot component is missing, invalid or not executable.");
            }
            if (!linuxRoot.isDirectory() || !guestBox64.isFile() || !guestBox64.canRead()
                    || !guestBox64.canExecute() || !ElfBinaryInspector.isAarch64Executable(guestBox64)
                    || !glibcLoader.isFile() || !glibcLoader.canRead() || !glibcLoader.canExecute()
                    || !ElfBinaryInspector.isAarch64Executable(glibcLoader)) {
                return new Report(false, "ARM64 glibc rootfs, executable Box64 or executable glibc loader is missing.");
            }
            if (!androidProot.isFile() || !androidProot.canExecute()
                    || !ElfBinaryInspector.isAarch64Executable(androidProot)) {
                return new Report(false, "APK Android/Bionic PRoot executable is missing or invalid.");
            }

            File marker = new File(root, ".system-core-ready");
            if (!marker.isFile() || marker.length() > 64) {
                return new Report(false, "System Core validation marker is missing.");
            }
            try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(marker))) {
                if (!READY_MARKER.equals(reader.readLine()) || reader.readLine() != null) {
                    return new Report(false, "System Core validation marker is invalid.");
                }
            }
            return new Report(true, "System Core ready: Android PRoot + ARM64 glibc rootfs + Box64.");
        } catch (Exception error) {
            return new Report(false, "System Core validation failed: " + error.getMessage());
        }
    }

    /** First-launch initialization. Extraction uses the APK asset; no network access is needed. */
    public static synchronized Report initialize(Context context) {
        Report current = inspect(context);
        if (current.ready) return current;

        File parent = root(context).getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) {
            return new Report(false, "Cannot create private System Core directory.");
        }

        File archive = new File(context.getCacheDir(), ASSET_NAME);
        File staging = new File(parent, "core.installing");
        try {
            deleteTree(staging);
            try (InputStream in = context.getAssets().open(ASSET_NAME);
                 FileOutputStream out = new FileOutputStream(archive, false)) {
                byte[] buffer = new byte[65536];
                int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                out.getFD().sync();
            }

            RuntimeArchiveExtractor.extractTarZstd(archive, staging);
            JSONObject manifest = readManifest(staging);
            if (manifest.optInt("schema_version", -1) != 1
                    || !"mobox-system-core".equals(manifest.optString("system_id"))
                    || !"arm64-v8a".equals(manifest.optString("target_abi"))
                    || manifest.optBoolean("wine_included", true)) {
                throw new IllegalStateException("Bundled System Core manifest is incompatible.");
            }

            File packagedProot = new File(staging, "bin/proot");
            File linuxRoot = new File(staging, "linux-rootfs");
            File guestBox64 = new File(linuxRoot, "usr/local/bin/box64");
            File glibcLoader = new File(linuxRoot, "lib/ld-linux-aarch64.so.1");
            if (!ElfBinaryInspector.isAarch64Executable(packagedProot) || !packagedProot.canExecute()
                    || !guestBox64.isFile() || !guestBox64.canRead() || !guestBox64.canExecute()
                    || !ElfBinaryInspector.isAarch64Executable(guestBox64)
                    || !glibcLoader.isFile() || !glibcLoader.canRead() || !glibcLoader.canExecute()
                    || !ElfBinaryInspector.isAarch64Executable(glibcLoader)) {
                throw new IllegalStateException(
                        "System Core PRoot, executable ARM64/glibc Box64 or executable glibc loader validation failed.");
            }

            File marker = new File(staging, ".system-core-ready");
            try (FileOutputStream out = new FileOutputStream(marker, false)) {
                out.write((READY_MARKER + "\n").getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }

            File destination = root(context);
            File previous = new File(parent, "core.previous");
            deleteTree(previous);
            if (destination.exists() && !destination.renameTo(previous)) {
                throw new IllegalStateException("Cannot preserve the existing System Core before replacement.");
            }
            if (!staging.renameTo(destination)) {
                if (previous.exists()) previous.renameTo(destination);
                throw new IllegalStateException("Cannot commit the initialized System Core.");
            }
            Report installed = inspect(context);
            if (!installed.ready) {
                deleteTree(destination);
                if (previous.exists()) previous.renameTo(destination);
                return installed;
            }
            deleteTree(previous);
            return installed;
        } catch (Exception error) {
            deleteTree(staging);
            return new Report(false, "System Core initialization failed: "
                    + (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage()));
        } finally {
            if (archive.exists()) archive.delete();
        }
    }

    private static JSONObject readManifest(File root) throws Exception {
        File file = new File(root, "manifest.json");
        if (!file.isFile() || file.length() <= 0 || file.length() > 65536) {
            throw new IllegalStateException("System Core manifest is missing or too large.");
        }
        byte[] data = new byte[(int) file.length()];
        try (FileInputStream in = new FileInputStream(file)) {
            int offset = 0;
            int count;
            while (offset < data.length && (count = in.read(data, offset, data.length - offset)) > 0) {
                offset += count;
            }
            if (offset != data.length) throw new IllegalStateException("Cannot read complete System Core manifest.");
        }
        return new JSONObject(new String(data, StandardCharsets.UTF_8));
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }
}
