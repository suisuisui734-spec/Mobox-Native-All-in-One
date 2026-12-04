package com.suisuisui.moboxnative;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;

/** Installs verified standalone runtime components into app-private storage. */
public final class RuntimeInstaller {
    public interface ProgressListener {
        void onProgress(String stage, long current, long total);
    }

    private RuntimeInstaller() {}

    public static File install(Context context, RuntimeCatalog.PackageEntry entry) throws Exception {
        return install(context, entry, null);
    }

    public static synchronized File install(Context context, RuntimeCatalog.PackageEntry entry,
                                            ProgressListener progress) throws Exception {
        if (context == null || entry == null || !WineRuntimeManager.RUNTIME_ID.equals(entry.id)) {
            throw new IllegalArgumentException("Only the verified Wine 11 standalone runtime is supported.");
        }
        File versionDirectory = versionDirectory(context, entry);
        File existing = installedRoot(context, entry);
        if (existing != null) {
            notifyProgress(progress, "Wine 11 already installed and validated", 1, 1);
            return existing;
        }

        // Recover from a previous process death or failed upgrade. Never delete a
        // valid marked runtime; invalid root/root.staging are app-private and stale.
        deleteRuntimeChild(versionDirectory, "root.staging");
        deleteRuntimeChild(versionDirectory, "root");

        notifyProgress(progress, "Downloading and verifying Wine 11", 0, entry.sizeBytes);
        RuntimeManager.downloadAndVerify(context, entry,
                (downloaded, total) -> notifyProgress(progress, "Downloading and verifying Wine 11", downloaded, total));
        notifyProgress(progress, "Extracting Wine 11", 0, 0);
        File root = null;
        boolean committed = false;
        try {
            root = RuntimeManager.extractVerified(context, entry);
            notifyProgress(progress, "Validating Wine 11 manifest and executables", 0, 0);
            if (!WineRuntimeManager.isValidRoot(root, entry.version)) {
                throw new IllegalStateException("Wine 11 package manifest, wine64 or wineboot validation failed.");
            }

            File marker = new File(root, ".mobox-installed");
            File markerTemporary = new File(root, ".mobox-installed.tmp");
            try (FileOutputStream out = new FileOutputStream(markerTemporary, false)) {
                out.write("mobox-runtime-installed-v1\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!markerTemporary.renameTo(marker)) {
                throw new IllegalStateException("Cannot commit Wine 11 installation marker.");
            }
            if (!WineRuntimeManager.isValidRoot(root, entry.version) || !marker.isFile()) {
                throw new IllegalStateException("Wine 11 installation did not pass its final validation.");
            }

            // Mark committed before deleting the cached archive: a cache-cleanup
            // failure must not erase a runtime that has already passed validation.
            committed = true;
            RuntimeManager.deleteVerifiedArchive(context, entry);
            notifyProgress(progress, "Wine 11 runtime ready", 1, 1);
            return root;
        } finally {
            if (!committed) {
                deleteRuntimeChild(versionDirectory, "root");
                deleteRuntimeChild(versionDirectory, "root.staging");
                // Keep package.verified so a retry can reuse the already downloaded
                // archive after its SHA-256 is checked again.
            }
        }
    }


    /** Installs the Wine 11 asset already embedded in the APK (no network request). */
    public static synchronized File installBundled(Context context, RuntimeCatalog.PackageEntry entry,
                                                    InputStream bundled, ProgressListener progress) throws Exception {
        if (context == null || entry == null || !WineRuntimeManager.RUNTIME_ID.equals(entry.id)) {
            throw new IllegalArgumentException("Only the pinned bundled Wine 11 runtime is supported.");
        }
        if (bundled == null) throw new IllegalArgumentException("Bundled Wine 11 asset is missing.");

        File versionDirectory = versionDirectory(context, entry);
        File existing = installedRoot(context, entry);
        if (existing != null) {
            bundled.close();
            notifyProgress(progress, "Wine 11 already installed and validated", 1, 1);
            return existing;
        }

        deleteRuntimeChild(versionDirectory, "root.staging");
        deleteRuntimeChild(versionDirectory, "root");

        notifyProgress(progress, "Copying and verifying bundled Wine 11", 0, entry.sizeBytes);
        RuntimeManager.importBundledAndVerify(context, entry, bundled,
                (copied, total) -> notifyProgress(progress,
                        "Copying and verifying bundled Wine 11", copied, total));
        notifyProgress(progress, "Extracting Wine 11 into app-private storage", 0, 0);

        File root = null;
        boolean committed = false;
        try {
            root = RuntimeManager.extractVerified(context, entry);
            notifyProgress(progress, "Validating Wine 11 manifest, wine64 and wineboot", 0, 0);
            if (!WineRuntimeManager.isValidRoot(root, entry.version)) {
                throw new IllegalStateException("Bundled Wine 11 manifest, wine64 or wineboot validation failed.");
            }

            File marker = new File(root, ".mobox-installed");
            File markerTemporary = new File(root, ".mobox-installed.tmp");
            try (FileOutputStream out = new FileOutputStream(markerTemporary, false)) {
                out.write("mobox-runtime-installed-v1\\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!markerTemporary.renameTo(marker)) {
                throw new IllegalStateException("Cannot commit Wine 11 installation marker.");
            }
            if (!WineRuntimeManager.isValidRoot(root, entry.version) || !marker.isFile()) {
                throw new IllegalStateException("Bundled Wine 11 failed final installation validation.");
            }

            committed = true;
            RuntimeManager.deleteVerifiedArchive(context, entry);
            notifyProgress(progress, "Bundled Wine 11 runtime ready", 1, 1);
            return root;
        } finally {
            if (!committed) {
                deleteRuntimeChild(versionDirectory, "root");
                deleteRuntimeChild(versionDirectory, "root.staging");
                // Keep the verified copy for a safe retry; its digest is checked again.
            }
        }
    }

    private static File versionDirectory(Context context, RuntimeCatalog.PackageEntry entry) throws Exception {
        File runtimes = new File(context.getFilesDir(), "runtimes").getCanonicalFile();
        File runtimeId = new File(runtimes, entry.id).getCanonicalFile();
        File version = new File(runtimeId, entry.version).getCanonicalFile();
        if (!runtimeId.getParentFile().equals(runtimes) || !version.getParentFile().equals(runtimeId)) {
            throw new SecurityException("Runtime installation path escaped app-private storage.");
        }
        if (!version.isDirectory() && !version.mkdirs()) {
            throw new IllegalStateException("Cannot create Wine 11 version directory.");
        }
        return version;
    }

    private static void deleteRuntimeChild(File versionDirectory, String childName) throws Exception {
        if (versionDirectory == null || !versionDirectory.isDirectory()
                || !("root".equals(childName) || "root.staging".equals(childName))) {
            return;
        }
        Path parent = versionDirectory.getCanonicalFile().toPath();
        Path child = parent.resolve(childName).normalize();
        if (!parent.equals(child.getParent())) {
            throw new SecurityException("Refusing to clean a path outside the Wine runtime version directory.");
        }
        if (!Files.exists(child, LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(child, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws java.io.IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path directory, java.io.IOException error)
                    throws java.io.IOException {
                if (error != null) throw error;
                Files.deleteIfExists(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static File installedRoot(Context context, RuntimeCatalog.PackageEntry entry) throws Exception {
        File root = new File(versionDirectory(context, entry), "root");
        return new File(root, ".mobox-installed").isFile()
                && WineRuntimeManager.isValidRoot(root, entry.version) ? root : null;
    }

    public static boolean isInstalled(Context context, RuntimeCatalog.PackageEntry entry) {
        if (context == null || entry == null || !WineRuntimeManager.RUNTIME_ID.equals(entry.id)) return false;
        try {
            return installedRoot(context, entry) != null;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static void notifyProgress(ProgressListener listener, String stage, long current, long total) {
        if (listener != null) listener.onProgress(stage, current, total);
    }
}
