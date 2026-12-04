package com.suisuisui.moboxnative;

import android.content.Context;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;

/** Locates and validates the separately installed Wine 11 WoW64 runtime. */
public final class WineRuntimeManager {
    public static final String RUNTIME_ID = "wine11-wow64";
    private WineRuntimeManager() {}

    public static File find(Context context) {
        File versions = new File(new File(context.getFilesDir(), "runtimes"), RUNTIME_ID);
        File[] dirs = versions.listFiles(File::isDirectory);
        if (dirs == null) return null;
        Arrays.sort(dirs, Comparator.comparing(File::getName).reversed());
        for (File version : dirs) {
            File root = new File(version, "root");
            if (new File(root, ".mobox-installed").isFile() && isValidRoot(root, version.getName())) {
                return root;
            }
        }
        return null;
    }

    /** Validates the extracted payload before the installer creates its installed marker. */
    static boolean isValidRoot(File root, String expectedVersion) {
        if (root == null || !root.isDirectory()) return false;
        try {
            File manifestFile = new File(root, "mobox-runtime.json");
            if (!manifestFile.isFile() || manifestFile.length() <= 0 || manifestFile.length() > 65536) {
                return false;
            }
            byte[] data = new byte[(int) manifestFile.length()];
            try (FileInputStream in = new FileInputStream(manifestFile)) {
                int offset = 0;
                int count;
                while (offset < data.length && (count = in.read(data, offset, data.length - offset)) > 0) {
                    offset += count;
                }
                if (offset != data.length) return false;
            }
            JSONObject manifest = new JSONObject(new String(data, StandardCharsets.UTF_8));
            String version = manifest.optString("runtime_version");
            if (manifest.optInt("schema_version", -1) != 1
                    || !RUNTIME_ID.equals(manifest.optString("runtime_id"))
                    || (expectedVersion != null && !expectedVersion.equals(version))
                    || !"arm64-v8a".equals(manifest.optString("target_abi"))
                    || !"x86_64-linux-gnu".equals(manifest.optString("guest_abi"))
                    || !manifest.optBoolean("wine_included", false)) {
                return false;
            }

            File wine = new File(root, "usr/lib/wine/wine64");
            File wineboot = new File(root, "usr/lib/wine/x86_64-windows/wineboot.exe");
            File unixLibs = new File(root, "usr/lib/wine/x86_64-unix");
            return wine.isFile() && wine.canRead() && wine.canExecute()
                    && ElfBinaryInspector.isElf64(wine, ElfBinaryInspector.EM_X86_64)
                    && wineboot.isFile() && wineboot.canRead()
                    && ElfBinaryInspector.isPeX64Executable(wineboot)
                    && unixLibs.isDirectory();
        } catch (Exception ignored) {
            return false;
        }
    }

    public static File wine64(Context context) {
        File root = find(context);
        return root == null ? null : new File(root, "usr/lib/wine/wine64");
    }
}
