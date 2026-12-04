package com.suisuisui.moboxnative;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Installs the pinned XKB data asset into private storage for the embedded X server. */
final class EmbeddedKeyboardData {
    private static final String ASSET = "xkeyboard-config-2.48.zip";
    private static final String VERSION = "xkeyboard-config-2.48";

    private EmbeddedKeyboardData() {}

    static File ensure(Context context) throws Exception {
        File parent = new File(context.getNoBackupFilesDir(), "x11");
        if (!parent.isDirectory() && !parent.mkdirs()) {
            throw new IllegalStateException("Cannot create X11 private data directory");
        }
        File destination = new File(parent, VERSION);
        File rules = new File(destination, "rules/evdev");
        if (rules.isFile()) return destination;

        File archive = new File(context.getCacheDir(), ASSET);
        try (InputStream input = context.getAssets().open(ASSET);
             FileOutputStream output = new FileOutputStream(archive, false)) {
            byte[] buffer = new byte[65536];
            for (int count; (count = input.read(buffer)) != -1;) output.write(buffer, 0, count);
            output.getFD().sync();
        }
        try {
            if (destination.exists()) {
                deleteTree(destination.toPath());
            }
            RuntimeArchiveExtractor.extractZip(archive, destination);
            if (!rules.isFile()) throw new IllegalStateException("XKB keyboard data is incomplete");
            return destination;
        } finally {
            Files.deleteIfExists(archive.toPath());
        }
    }

    private static void deleteTree(Path root) throws Exception {
        if (!Files.exists(root)) return;
        try (var stream = Files.walk(root)) {
            for (Path path : stream.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
