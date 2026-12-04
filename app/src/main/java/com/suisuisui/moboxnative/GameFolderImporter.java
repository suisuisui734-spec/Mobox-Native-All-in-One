package com.suisuisui.moboxnative;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;

import androidx.documentfile.provider.DocumentFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Copies a user-selected document-tree into one container without losing game data files.
 * Import is bounded and only reads content the user explicitly selected through SAF.
 */
public final class GameFolderImporter {
    private static final int MAX_ENTRIES = 50000;
    private static final long MAX_TOTAL_BYTES = 20L * 1024L * 1024L * 1024L;
    private static final int BUFFER_SIZE = 65536;

    private GameFolderImporter() {}

    public static final class Result {
        public final File importedDirectory;
        public final List<String> executablePaths;
        public final int entriesCopied;
        public final long bytesCopied;

        Result(File directory, List<String> executables, int entries, long bytes) {
            importedDirectory = directory;
            executablePaths = Collections.unmodifiableList(new ArrayList<>(executables));
            entriesCopied = entries;
            bytesCopied = bytes;
        }
    }

    private static final class PendingDirectory {
        final DocumentFile source;
        final File destination;
        final String relativePath;

        PendingDirectory(DocumentFile source, File destination, String relativePath) {
            this.source = source;
            this.destination = destination;
            this.relativePath = relativePath;
        }
    }

    public static Result importTree(Context context, Uri treeUri, File containerRoot) throws IOException {
        if (context == null || treeUri == null || containerRoot == null) {
            throw new IllegalArgumentException("A selected folder and container are required");
        }
        DocumentFile sourceRoot = DocumentFile.fromTreeUri(context, treeUri);
        if (sourceRoot == null || !sourceRoot.exists() || !sourceRoot.isDirectory()) {
            throw new IOException("The selected document is not a readable folder");
        }

        File canonicalContainer = containerRoot.getCanonicalFile();
        File gamesRoot = new File(canonicalContainer, "games").getCanonicalFile();
        if (!gamesRoot.toPath().startsWith(canonicalContainer.toPath())) {
            throw new SecurityException("Invalid container game directory");
        }
        if (!gamesRoot.isDirectory() && !gamesRoot.mkdirs()) {
            throw new IOException("Cannot create the container game directory");
        }

        String folderName = safeName(sourceRoot.getName());
        File destinationRoot = uniqueDirectory(gamesRoot, folderName);
        if (!destinationRoot.mkdir()) throw new IOException("Cannot create imported game folder");

        ContentResolver resolver = context.getContentResolver();
        Deque<PendingDirectory> pending = new ArrayDeque<>();
        List<String> executables = new ArrayList<>();
        pending.push(new PendingDirectory(sourceRoot, destinationRoot, "games/" + destinationRoot.getName()));
        int entries = 0;
        long totalBytes = 0;
        byte[] buffer = new byte[BUFFER_SIZE];
        boolean success = false;

        try {
            while (!pending.isEmpty()) {
                PendingDirectory current = pending.pop();
                DocumentFile[] children = current.source.listFiles();
                for (DocumentFile child : children) {
                    if (++entries > MAX_ENTRIES) {
                        throw new IOException("Selected game folder contains too many entries (limit "
                                + MAX_ENTRIES + ")");
                    }
                    String childName = safeName(child.getName());
                    File target = uniqueChild(current.destination, childName).getCanonicalFile();
                    if (!target.toPath().startsWith(current.destination.getCanonicalFile().toPath())) {
                        throw new SecurityException("Imported path escapes its destination directory");
                    }
                    String relative = current.relativePath + "/" + target.getName();

                    if (child.isDirectory()) {
                        if (!target.mkdir()) throw new IOException("Cannot create imported directory: " + relative);
                        pending.push(new PendingDirectory(child, target, relative));
                    } else if (child.isFile()) {
                        try (InputStream input = resolver.openInputStream(child.getUri());
                             FileOutputStream output = new FileOutputStream(target, false)) {
                            if (input == null) throw new IOException("Cannot read selected file: " + relative);
                            int count;
                            while ((count = input.read(buffer)) != -1) {
                                totalBytes += count;
                                if (totalBytes > MAX_TOTAL_BYTES) {
                                    throw new IOException("Selected game folder exceeds the 20 GiB import limit");
                                }
                                output.write(buffer, 0, count);
                            }
                            output.getFD().sync();
                        } catch (Exception error) {
                            // Remove a partial file before propagating an import failure.
                            //noinspection ResultOfMethodCallIgnored
                            target.delete();
                            if (error instanceof IOException) throw (IOException) error;
                            throw new IOException("Unable to import " + relative + ": " + error.getMessage(), error);
                        }
                        if (target.getName().toLowerCase(Locale.ROOT).endsWith(".exe")) {
                            executables.add(relative);
                        }
                    }
                }
            }

            if (executables.isEmpty()) {
                throw new IOException("No Windows .exe files were found in the selected folder");
            }
            Collections.sort(executables, String.CASE_INSENSITIVE_ORDER);
            success = true;
            return new Result(destinationRoot, executables, entries, totalBytes);
        } finally {
            if (!success) deleteTree(destinationRoot);
        }
    }

    private static File uniqueDirectory(File parent, String name) throws IOException {
        File candidate = new File(parent, name);
        int suffix = 1;
        while (candidate.exists()) candidate = new File(parent, name + " (" + suffix++ + ")");
        if (!candidate.getCanonicalFile().getParentFile().equals(parent.getCanonicalFile())) {
            throw new SecurityException("Invalid import directory name");
        }
        return candidate;
    }

    private static File uniqueChild(File parent, String name) throws IOException {
        File candidate = new File(parent, name);
        int suffix = 1;
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        while (candidate.exists()) {
            candidate = new File(parent, stem + " (" + suffix++ + ")" + extension);
        }
        return candidate;
    }

    static String safeName(String input) {
        if (input == null || input.trim().isEmpty()) return "unnamed";
        String name = input.trim().replace('/', '_').replace('\\', '_').replace(':', '_');
        StringBuilder safe = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (ch >= 0x20 && ch != 0x7f) safe.append(ch);
        }
        String value = safe.toString().trim();
        while (value.equals(".") || value.equals("..")) value = "_" + value;
        if (value.isEmpty()) return "unnamed";
        return value.length() > 180 ? value.substring(0, 180) : value;
    }

    private static void deleteTree(File root) throws IOException {
        if (!root.exists()) return;
        File[] children = root.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        if (!root.delete() && root.exists()) {
            throw new IOException("Cannot clean incomplete game import: " + root.getAbsolutePath());
        }
    }
}
