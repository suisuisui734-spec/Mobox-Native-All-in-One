package com.suisuisui.moboxnative;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Discovers imported Windows executables from the selected container's persistent game folder. */
public final class GameLibraryManager {
    private static final int MAX_ENTRIES = 50000;
    private static final int MAX_DEPTH = 48;

    private GameLibraryManager() {}

    public static final class GameEntry {
        public final String displayName;
        public final String relativePath;
        public final File executable;

        GameEntry(String displayName, String relativePath, File executable) {
            this.displayName = displayName;
            this.relativePath = relativePath;
            this.executable = executable;
        }
    }

    private static final class PendingDirectory {
        final File directory;
        final int depth;
        PendingDirectory(File directory, int depth) {
            this.directory = directory;
            this.depth = depth;
        }
    }

    public static List<GameEntry> list(Context context, ContainerConfig container) throws IOException {
        if (context == null || container == null) throw new IllegalArgumentException("Container is required");
        File containersRoot = new File(context.getFilesDir(), "containers").getCanonicalFile();
        File containerRoot = new File(containersRoot, container.id).getCanonicalFile();
        if (!containerRoot.getParentFile().equals(containersRoot) || !containerRoot.isDirectory()) {
            throw new SecurityException("Invalid container directory");
        }
        File gamesRoot = new File(containerRoot, "games").getCanonicalFile();
        if (!gamesRoot.toPath().startsWith(containerRoot.toPath())) {
            throw new SecurityException("Invalid game library path");
        }
        if (!gamesRoot.isDirectory()) return Collections.emptyList();

        List<GameEntry> games = new ArrayList<>();
        Deque<PendingDirectory> pending = new ArrayDeque<>();
        Set<String> visitedDirectories = new HashSet<>();
        pending.push(new PendingDirectory(gamesRoot, 0));
        int entries = 0;

        while (!pending.isEmpty()) {
            PendingDirectory current = pending.pop();
            if (current.depth > MAX_DEPTH) throw new IOException("Game library folder nesting is too deep");
            String canonicalDirectory = current.directory.getCanonicalPath();
            if (!canonicalDirectory.startsWith(gamesRoot.getCanonicalPath())) {
                throw new SecurityException("Game library entry resolves outside its container");
            }
            if (!visitedDirectories.add(canonicalDirectory)) continue;

            File[] children = current.directory.listFiles();
            if (children == null) continue;
            for (File child : children) {
                if (++entries > MAX_ENTRIES) throw new IOException("Game library contains too many entries");
                String canonicalPath = child.getCanonicalPath();
                if (!canonicalPath.startsWith(gamesRoot.getCanonicalPath() + File.separator)) continue;
                if (child.isDirectory()) {
                    pending.push(new PendingDirectory(child, current.depth + 1));
                } else if (child.isFile()
                        && child.getName().toLowerCase(Locale.ROOT).endsWith(".exe")) {
                    String relative = containerRoot.toPath().relativize(child.getCanonicalFile().toPath())
                            .toString().replace(File.separatorChar, '/');
                    String name = child.getName();
                    int dot = name.lastIndexOf('.');
                    if (dot > 0) name = name.substring(0, dot);
                    games.add(new GameEntry(name, relative, child.getCanonicalFile()));
                }
            }
        }

        games.sort(Comparator.comparing((GameEntry game) -> game.displayName.toLowerCase(Locale.ROOT))
                .thenComparing(game -> game.relativePath.toLowerCase(Locale.ROOT)));
        return Collections.unmodifiableList(games);
    }

    /** Returns a non-existing destination while preserving the original executable's filename. */
    public static File uniqueExecutableDestination(File directory, String requestedName) throws IOException {
        if (directory == null || requestedName == null
                || !requestedName.toLowerCase(Locale.ROOT).endsWith(".exe")) {
            throw new IllegalArgumentException("A Windows .exe filename is required");
        }
        String safe = GameFolderImporter.safeName(requestedName);
        if (!safe.toLowerCase(Locale.ROOT).endsWith(".exe")) {
            throw new IllegalArgumentException("Invalid Windows executable filename");
        }
        File canonicalDirectory = directory.getCanonicalFile();
        if (!canonicalDirectory.isDirectory() && !canonicalDirectory.mkdirs()) {
            throw new IOException("Cannot create game library directory");
        }
        File candidate = new File(canonicalDirectory, safe);
        int suffix = 1;
        int dot = safe.lastIndexOf('.');
        String stem = safe.substring(0, dot);
        String extension = safe.substring(dot);
        while (candidate.exists()) candidate = new File(canonicalDirectory, stem + " (" + suffix++ + ")" + extension);
        if (!candidate.getCanonicalFile().getParentFile().equals(canonicalDirectory)) {
            throw new SecurityException("Executable destination escapes game library");
        }
        return candidate;
    }
}
