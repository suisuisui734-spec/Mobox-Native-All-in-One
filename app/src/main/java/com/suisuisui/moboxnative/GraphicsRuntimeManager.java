package com.suisuisui.moboxnative;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** Installs the APK-bundled DXVK/VKD3D Windows DLLs into an isolated Wine prefix. */
public final class GraphicsRuntimeManager {
    private static final String ASSET = "graphics-runtime.zip";
    private static final String RUNTIME_DIR = "graphics-runtime";
    private static final String RUNTIME_VERSION = "1";
    private static final String BACKUP_DIR = ".mobox-graphics-backup";

    private GraphicsRuntimeManager() {}

    public static boolean isBundled(Context context) {
        if (context == null) return false;
        try (InputStream input = context.getAssets().open(ASSET)) {
            return input.read() >= 0;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** Restores any previously managed files, then applies only the selected backend. */
    public static synchronized void apply(Context context, ContainerConfig config) throws Exception {
        if (context == null || config == null) throw new IllegalArgumentException("Context and container are required");
        File prefix = WinePrefixManager.prefixDirectory(context, config);
        if (!WinePrefixManager.hasInitializedPrefixLayout(prefix)) return;
        restoreManagedFiles(prefix);
        if (GraphicsBackendConfig.AUTO.equals(config.graphicsBackend)
                || GraphicsBackendConfig.WINE_D3D.equals(config.graphicsBackend)) return;

        GraphicsCompatibility.Report compatibility = GraphicsCompatibility.inspect(context);
        boolean wantsDxvk = GraphicsBackendConfig.usesDxvk(config.graphicsBackend);
        boolean wantsVkd3d = GraphicsBackendConfig.usesVkd3d(config.graphicsBackend);
        if (wantsDxvk && (!compatibility.vulkanDeviceEnumerated || !compatibility.dxvk27HostFloorObserved)) {
            throw new IllegalStateException("DXVK 2.7 is bundled, but this Android Vulkan driver did not pass "
                    + "the Vulkan/maintenance5 host check. Select WineD3D or test a compatible driver first. "
                    + compatibility.detail);
        }
        if (wantsVkd3d && (!compatibility.vulkanDeviceEnumerated
                || !compatibility.vkd3dHostExtensionMarkersObserved)) {
            throw new IllegalStateException("VKD3D-Proton 3.2 is bundled, but the Android Vulkan driver did not "
                    + "expose all required host feature markers. Select WineD3D or test a compatible driver first. "
                    + compatibility.detail);
        }

        File runtimeRoot = bundledRuntimeRoot(context);
        List<InstallFile> selected = selectFiles(runtimeRoot, wantsDxvk, wantsVkd3d);
        if (selected.isEmpty()) throw new IllegalStateException("The selected graphics package contains no Windows DLLs.");
        installFiles(prefix, selected);
    }

    private static File bundledRuntimeRoot(Context context) throws Exception {
        File base = new File(context.getFilesDir(), RUNTIME_DIR).getCanonicalFile();
        if (!base.isDirectory() && !base.mkdirs()) throw new IllegalStateException("Cannot create graphics runtime storage");
        File root = new File(base, "root");
        File marker = new File(root, ".mobox-graphics-ready");
        if (marker.isFile() && RUNTIME_VERSION.equals(readSmallText(marker).trim())) {
            try {
                validateRuntimeRoot(root);
                return root;
            } catch (Exception invalidCache) {
                // A damaged extracted cache must not block a clean re-extraction.
                deleteTree(root);
            }
        }
        deleteTree(new File(base, "root.staging"));
        deleteTree(root);
        File archive = new File(base, "graphics-runtime.zip");
        File temporary = new File(base, "graphics-runtime.zip.part");
        try (InputStream input = context.getAssets().open(ASSET);
             FileOutputStream output = new FileOutputStream(temporary, false)) {
            byte[] buffer = new byte[65536];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            output.getFD().sync();
        }
        if (archive.exists() && !archive.delete()) throw new IllegalStateException("Cannot replace graphics runtime archive");
        if (!temporary.renameTo(archive)) throw new IllegalStateException("Cannot finalize graphics runtime archive");
        File extracted = RuntimeArchiveExtractor.extractZip(archive, root);
        validateRuntimeRoot(extracted);
        File ready = new File(extracted, ".mobox-graphics-ready");
        try (FileOutputStream output = new FileOutputStream(ready, false)) {
            output.write((RUNTIME_VERSION + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            output.getFD().sync();
        }
        if (!archive.delete()) throw new IllegalStateException("Cannot remove temporary graphics runtime archive");
        return extracted;
    }

    private static void validateRuntimeRoot(File root) throws Exception {
        File manifestFile = new File(root, "graphics-runtime.json");
        if (!manifestFile.isFile() || manifestFile.length() <= 0 || manifestFile.length() > 1024 * 1024) {
            throw new IllegalStateException("Bundled graphics runtime manifest is missing or invalid");
        }
        JSONObject manifest = new JSONObject(readSmallText(manifestFile));
        if (manifest.optInt("schema_version", -1) != 1
                || !"2.7".equals(manifest.getJSONObject("dxvk").optString("version"))
                || !"3.2".equals(manifest.getJSONObject("vkd3d_proton").optString("version"))) {
            throw new IllegalStateException("Bundled graphics runtime versions do not match the supported manifest");
        }
        JSONArray files = manifest.getJSONArray("files");
        if (files.length() == 0 || files.length() > 256) throw new IllegalStateException("Invalid graphics DLL manifest");
        for (int i = 0; i < files.length(); i++) {
            JSONObject item = files.getJSONObject(i);
            String relative = item.getString("path");
            if (relative.startsWith("/") || relative.contains("\\") || relative.contains("\0")) {
                throw new SecurityException("Unsafe graphics DLL path in manifest");
            }
            Path rootPath = root.getCanonicalFile().toPath();
            Path path = rootPath.resolve(relative).normalize();
            if (!path.startsWith(rootPath) || !path.toFile().isFile()) {
                throw new SecurityException("Graphics DLL is missing or outside its bundle: " + relative);
            }
            String expected = item.getString("sha256");
            if (!expected.matches("(?i)[0-9a-f]{64}") || !expected.equalsIgnoreCase(sha256(path.toFile()))) {
                throw new SecurityException("Graphics DLL checksum mismatch: " + relative);
            }
        }
    }

    private static List<InstallFile> selectFiles(File root, boolean dxvk, boolean vkd3d) throws Exception {
        JSONObject manifest = new JSONObject(readSmallText(new File(root, "graphics-runtime.json")));
        JSONArray files = manifest.getJSONArray("files");
        List<InstallFile> selected = new ArrayList<>();
        for (int i = 0; i < files.length(); i++) {
            String relative = files.getJSONObject(i).getString("path");
            boolean use = (dxvk && relative.startsWith("dxvk/"))
                    || (vkd3d && relative.startsWith("vkd3d/"));
            if (!use) continue;
            String[] parts = relative.split("/");
            if (parts.length != 3 || !parts[2].toLowerCase(java.util.Locale.ROOT).endsWith(".dll")) {
                throw new SecurityException("Unexpected graphics DLL layout: " + relative);
            }
            String windowsDirectory;
            if ("x64".equals(parts[1])) windowsDirectory = "system32";
            else if ("x32".equals(parts[1])) windowsDirectory = "syswow64";
            else throw new SecurityException("Unsupported graphics DLL architecture: " + relative);
            selected.add(new InstallFile(new File(root, relative),
                    "drive_c/windows/" + windowsDirectory + "/" + parts[2]));
        }
        return selected;
    }

    private static final class InstallFile {
        final File source;
        final String targetRelative;
        InstallFile(File source, String targetRelative) {
            this.source = source;
            this.targetRelative = targetRelative;
        }
    }

    private static void installFiles(File prefix, List<InstallFile> files) throws Exception {
        File backupRoot = new File(prefix, BACKUP_DIR);
        if (backupRoot.exists()) throw new IllegalStateException("Graphics backup state was not restored");
        if (!backupRoot.mkdirs()) throw new IllegalStateException("Cannot create graphics rollback directory");
        JSONArray states = new JSONArray();
        try {
            for (InstallFile item : files) {
                Path target = safePrefixPath(prefix, item.targetRelative);
                Files.createDirectories(target.getParent());
                JSONObject state = new JSONObject();
                state.put("target", item.targetRelative);
                state.put("existed", Files.exists(target, LinkOption.NOFOLLOW_LINKS));
                state.put("symlink", Files.isSymbolicLink(target));
                if (Files.isSymbolicLink(target)) {
                    state.put("link_target", Files.readSymbolicLink(target).toString());
                    state.put("backup", "");
                } else if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                    if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                        throw new SecurityException("Refusing to replace a non-file Windows DLL target: " + target);
                    }
                    String backupRelative = "files/" + item.targetRelative;
                    Path backup = backupRoot.toPath().resolve(backupRelative).normalize();
                    if (!backup.startsWith(backupRoot.toPath())) throw new SecurityException("Invalid graphics backup path");
                    Files.createDirectories(backup.getParent());
                    Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
                    state.put("backup", backupRelative);
                    state.put("link_target", "");
                } else {
                    state.put("backup", "");
                    state.put("link_target", "");
                }
                states.put(state);
            }
            JSONObject stateRoot = new JSONObject();
            stateRoot.put("schema_version", 1);
            stateRoot.put("files", states);
            File stateTemporary = new File(backupRoot, "state.json.tmp");
            try (FileOutputStream output = new FileOutputStream(stateTemporary, false)) {
                output.write(stateRoot.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            if (!stateTemporary.renameTo(new File(backupRoot, "state.json"))) {
                throw new IllegalStateException("Cannot save graphics rollback state");
            }

            for (InstallFile item : files) {
                Path target = safePrefixPath(prefix, item.targetRelative);
                Path temporary = target.resolveSibling(target.getFileName().toString() + ".mobox-new");
                Files.deleteIfExists(temporary);
                Files.copy(item.source.toPath(), temporary, StandardCopyOption.REPLACE_EXISTING);
                try {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (Exception failure) {
            try { restoreManagedFiles(prefix); } catch (Exception rollback) { failure.addSuppressed(rollback); }
            throw failure;
        }
    }

    private static void restoreManagedFiles(File prefix) throws Exception {
        File backupRoot = new File(prefix, BACKUP_DIR);
        File stateFile = new File(backupRoot, "state.json");
        if (!stateFile.isFile()) {
            if (backupRoot.exists()) deleteTree(backupRoot);
            return;
        }
        JSONObject state = new JSONObject(readSmallText(stateFile));
        JSONArray files = state.getJSONArray("files");
        for (int i = files.length() - 1; i >= 0; i--) {
            JSONObject item = files.getJSONObject(i);
            String relative = item.getString("target");
            Path target = safePrefixPath(prefix, relative);
            Files.deleteIfExists(target);
            if (!item.optBoolean("existed", false)) continue;
            Files.createDirectories(target.getParent());
            if (item.optBoolean("symlink", false)) {
                String link = item.getString("link_target");
                if (link.isEmpty() || link.indexOf('\0') >= 0) throw new SecurityException("Invalid saved DLL symbolic link");
                Files.createSymbolicLink(target, Paths.get(link));
            } else {
                String backupRelative = item.getString("backup");
                if (backupRelative.isEmpty() || backupRelative.startsWith("/") || backupRelative.contains("..")) {
                    throw new SecurityException("Invalid graphics rollback file path");
                }
                Path backup = backupRoot.toPath().resolve(backupRelative).normalize();
                if (!backup.startsWith(backupRoot.toPath()) || !Files.isRegularFile(backup)) {
                    throw new IllegalStateException("Graphics rollback file is missing: " + backupRelative);
                }
                Files.copy(backup, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        deleteTree(backupRoot);
    }

    private static Path safePrefixPath(File prefix, String relative) throws Exception {
        if (relative == null || relative.isEmpty() || relative.startsWith("/")
                || relative.contains("\\") || relative.contains("\0")) {
            throw new SecurityException("Invalid graphics path inside Wine prefix");
        }
        Path root = prefix.getCanonicalFile().toPath();
        Path result = root.resolve(relative).normalize();
        if (!result.startsWith(root)) throw new SecurityException("Graphics path escaped the Wine prefix");
        File parent = result.getParent().toFile().getCanonicalFile();
        if (!parent.toPath().startsWith(root)) throw new SecurityException("Graphics parent resolves outside the Wine prefix");
        return result;
    }

    private static String readSmallText(File file) throws Exception {
        if (!file.isFile() || file.length() > 1024 * 1024) throw new IllegalStateException("Invalid graphics metadata file");
        byte[] data = new byte[(int) file.length()];
        try (FileInputStream input = new FileInputStream(file)) {
            int offset = 0, count;
            while (offset < data.length && (count = input.read(data, offset, data.length - offset)) > 0) offset += count;
            if (offset != data.length) throw new IllegalStateException("Incomplete graphics metadata file");
        }
        return new String(data, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[65536]; int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        StringBuilder value = new StringBuilder();
        for (byte item : digest.digest()) value.append(String.format(java.util.Locale.ROOT, "%02x", item & 255));
        return value.toString();
    }

    private static void deleteTree(File file) throws Exception {
        if (file == null || !Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(file.toPath(), new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path path, BasicFileAttributes attributes) throws java.io.IOException {
                Files.deleteIfExists(path);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path path, java.io.IOException error) throws java.io.IOException {
                if (error != null) throw error;
                Files.deleteIfExists(path);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
