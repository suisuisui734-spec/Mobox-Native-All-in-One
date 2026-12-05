package com.suisuisui.moboxnative;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashSet;
import java.util.Set;

/** Bounded extractors for ZIP and TAR.ZST runtime archives. */
public final class RuntimeArchiveExtractor {
    private static final int MAX_ENTRIES=100000;
    private static final long MAX_TOTAL_BYTES=8L*1024*1024*1024;
    private static final long MAX_ENTRY_BYTES=2L*1024*1024*1024;
    private RuntimeArchiveExtractor() {}

    public static synchronized File extractZip(File archive, File destination) throws IOException {
        if (archive==null || !archive.isFile()) throw new IOException("Verified archive is missing");
        return extractInto(destination, root -> {
            try (java.util.zip.ZipInputStream in=new java.util.zip.ZipInputStream(new FileInputStream(archive))) {
                Set<String> names=new HashSet<>(); int count=0; long total=0;
                byte[] buffer=new byte[65536]; java.util.zip.ZipEntry entry;
                while ((entry=in.getNextEntry())!=null) {
                    if (++count>MAX_ENTRIES) throw new IOException("Too many archive entries");
                    String name=validateName(entry.getName(),entry.isDirectory());
                    if (!names.add(name)) throw new IOException("Duplicate archive entry: "+name);
                    File out=new File(root.toFile(),name).getCanonicalFile();
                    if (!out.toPath().startsWith(root)) throw new IOException("Archive path escapes destination: "+name);
                    try {
                        if (entry.isDirectory()) {
                            if (!out.isDirectory() && !out.mkdirs()) throw new IOException("Cannot create directory");
                        } else {
                            File p=out.getParentFile();
                            if (p==null || (!p.isDirectory() && !p.mkdirs())) throw new IOException("Cannot create parent");
                            if (out.exists()) throw new IOException("Archive entry collision");
                            long size=0;
                            try (FileOutputStream file=new FileOutputStream(out)) {
                                int n; while ((n=in.read(buffer))!=-1) {
                                    size+=n; total+=n; checkSize(size,total); file.write(buffer,0,n);
                                }
                                file.getFD().sync();
                            }
                        }
                    } catch (IOException error) {
                        throw new IOException("ZIP extraction failed at "+name+": "+error.getMessage(),error);
                    }
                    in.closeEntry();
                }
                if (count==0) throw new IOException("Archive is empty or invalid");
            }
        });
    }

    public static synchronized File extractTarZstd(File archive, File destination) throws IOException {
        if (archive==null || !archive.isFile()) throw new IOException("Verified archive is missing");
        return extractInto(destination, root -> {
            try (InputStream raw=new BufferedInputStream(new FileInputStream(archive));
                 InputStream zstd=new ZstdCompressorInputStream(raw)) {
                extractTarStream(zstd,root);
            }
        });
    }

    // Package-private TAR entry point also lets JVM tests exercise extraction without native Zstd.
    static synchronized File extractTar(File archive, File destination) throws IOException {
        if (archive==null || !archive.isFile()) throw new IOException("Archive is missing");
        return extractInto(destination, root -> {
            try (InputStream raw=new BufferedInputStream(new FileInputStream(archive))) {
                extractTarStream(raw,root);
            }
        });
    }

    private interface Extraction { void run(Path root) throws IOException; }

    private static File extractInto(File destination, Extraction action) throws IOException {
        if (destination==null) throw new IOException("Missing destination");
        File parentFile=destination.getCanonicalFile().getParentFile();
        if (parentFile==null || (!parentFile.isDirectory() && !parentFile.mkdirs()))
            throw new IOException("Cannot create extraction parent");
        Path parent=parentFile.toPath().toRealPath();
        Path target=parent.resolve(destination.getName()).normalize();
        if (!parent.equals(target.getParent())) throw new IOException("Invalid extraction target");
        Path staging=parent.resolve(destination.getName()+".staging");
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Extraction target already exists: "+target);
        // A process may have been killed while extracting. The staging directory
        // is private to this app and is safe to discard before a serialized retry.
        if (Files.exists(staging, LinkOption.NOFOLLOW_LINKS)) deleteTree(staging,parent);
        Files.createDirectory(staging);
        boolean success=false;
        try {
            action.run(staging.toRealPath());
            Files.move(staging,target);
            success=true;
            return target.toFile();
        } catch (IOException error) {
            throw new IOException("Runtime archive extraction failed: "+error.getMessage(),error);
        } finally {
            if (!success) deleteTree(staging,parent);
        }
    }

    private static void extractTarStream(InputStream source, Path root) throws IOException {
        Set<String> names=new HashSet<>(); int count=0; long total=0;
        byte[] buffer=new byte[65536];
        try (TarArchiveInputStream tar=new TarArchiveInputStream(source)) {
            TarArchiveEntry entry;
            while ((entry=tar.getNextTarEntry())!=null) {
                if (++count>MAX_ENTRIES) throw new IOException("Too many archive entries");
                String name=validateName(entry.getName(),entry.isDirectory());
                // TAR streams may legitimately repeat directory headers (for example
                // var/lock in merged/overlay Linux rootfs archives). Regular files may
                // also be updated by a later header; extraction follows TAR order.
                // Type conflicts and unsafe symlink replacements remain rejected below.
                Path out=root.resolve(name).normalize();
                if (!out.startsWith(root)) throw new IOException("TAR path escapes destination: "+name);
                try {
                    if (entry.isSymbolicLink()) {
                        createSafeGuestSymlink(root,out,entry.getLinkName(),name);
                        continue;
                    }
                    if (entry.isLink()) {
                        // The pinned Wine archive has a duplicate GNU tar header:
                        // var/lock first appears as a valid symlink, then as a
                        // self-referential hard-link header (var/lock -> var/lock).
                        // It adds no filesystem content, so ignore it only when the
                        // exact same path already exists and its symlink remains safe.
                        // Do not generalize this into arbitrary hard-link extraction.
                        if (isRedundantSelfHardLink(root, out, name, entry.getLinkName())) {
                            continue;
                        }
                        throw new IOException("Unsupported TAR hard-link entry: "
                                + name + " -> " + entry.getLinkName());
                    }
                    if (entry.isCharacterDevice() || entry.isBlockDevice() || entry.isFIFO()
                            || (!entry.isDirectory() && !entry.isFile()))
                        throw new IOException("Unsupported TAR entry type at " + name
                                + " (typeflag=" + (char) entry.getLinkFlag() + ")");
                    Path safe = resolveGuestPath(root, out, false);
                    if (!safe.startsWith(root)) throw new IOException("TAR path resolves outside runtime root");
                    if (entry.isDirectory()) {
                        if (Files.exists(safe, LinkOption.NOFOLLOW_LINKS)
                                && (!Files.isDirectory(safe, LinkOption.NOFOLLOW_LINKS)
                                    || Files.isSymbolicLink(safe))) {
                            throw new IOException("TAR directory collides with an existing non-directory entry");
                        }
                        Files.createDirectories(safe);
                        if ((entry.getMode() & 0111) != 0) {
                            safe.toFile().setExecutable(true, false);
                            if (!Files.isExecutable(safe)) {
                                throw new IOException("Cannot restore execute/search permission on guest directory");
                            }
                        }
                        continue;
                    }
                    Files.createDirectories(safe.getParent());
                    if (Files.exists(safe, LinkOption.NOFOLLOW_LINKS)) {
                        // POSIX tar extraction semantics are last-entry-wins for a
                        // repeated regular file. Never follow or replace a symlink,
                        // directory, device, or other non-regular object here.
                        if (!Files.isRegularFile(safe, LinkOption.NOFOLLOW_LINKS)) {
                            throw new IOException("TAR entry type collision");
                        }
                        Files.delete(safe);
                    }
                    long size=0;
                    try (OutputStream file=Files.newOutputStream(safe,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)) {
                        int n; while ((n=tar.read(buffer))!=-1) {
                            size+=n; total+=n; checkSize(size,total); file.write(buffer,0,n);
                        }
                    }
                    if ((entry.getMode() & 0111) != 0) {
                        safe.toFile().setExecutable(true, false);
                        if (!Files.isExecutable(safe)) {
                            throw new IOException("Cannot restore executable permission on guest file");
                        }
                    }
                } catch (IOException error) {
                    throw new IOException("TAR extraction failed at "+out+": "+error.getMessage(),error);
                }
            }
        }
        if (count==0) throw new IOException("TAR archive is empty or invalid");
    }

    /**
     * Accept the known self-referential hard-link header only as a no-op when
     * the same path was already extracted. If the prior entry is a symlink,
     * validate its resolved target remains inside the guest root. This is not
     * general hard-link extraction.
     */
    private static boolean isRedundantSelfHardLink(Path root, Path entryPath,
                                                    String entryName, String linkName)
            throws IOException {
        if (linkName == null || linkName.isEmpty()) return false;
        String targetName = linkName;
        while (targetName.startsWith("./")) targetName = targetName.substring(2);
        while (targetName.startsWith("/")) targetName = targetName.substring(1);
        try {
            targetName = validateName(targetName, false);
        } catch (IOException invalid) {
            return false;
        }
        if (!entryName.equals(targetName)) return false;

        Path existing = resolveGuestPath(root, entryPath, false);
        if (Files.isSymbolicLink(existing)) {
            Path linkTarget = Files.readSymbolicLink(existing);
            Path guestTarget;
            if (linkTarget.isAbsolute()) {
                String raw = linkTarget.toString();
                while (raw.startsWith("/")) raw = raw.substring(1);
                guestTarget = root.resolve(raw).normalize();
            } else {
                guestTarget = existing.getParent().resolve(linkTarget).normalize();
            }
            Path resolvedTarget = resolveGuestPath(root, guestTarget, true);
            if (!resolvedTarget.startsWith(root)) {
                throw new IOException("Existing symlink for repeated self-hard-link escapes guest root");
            }
            return true;
        }
        return Files.isRegularFile(existing, LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * TAR archives for Linux guests sometimes store absolute links such as
     * /var/run. Those paths are guest-root absolute, not Android host absolute.
     * Rebase them into this extracted root and store a relative link so it remains
     * valid after the staging directory is atomically renamed to its final path.
     */
    /**
     * Resolve a logical guest path through every already-created guest symlink.
     * Unlike File.getCanonicalFile(), this also handles dangling links such as
     * /var -> /usr/var before the target directory has been created.
     */
    private static Path resolveGuestPath(Path root, Path path, boolean followFinalSymlink)
            throws IOException {
        return resolveGuestPath(root, path, followFinalSymlink, 0);
    }

    private static Path resolveGuestPath(Path root, Path path, boolean followFinalSymlink, int depth)
            throws IOException {
        if (depth > 40) throw new IOException("Too many nested guest symbolic links");
        Path normalized = path.normalize();
        if (!normalized.isAbsolute()) normalized = root.resolve(normalized).normalize();
        if (!normalized.startsWith(root)) throw new IOException("Guest path escapes runtime root");

        Path relative = root.relativize(normalized);
        Path resolved = root;
        for (int i = 0; i < relative.getNameCount(); i++) {
            Path candidate = resolved.resolve(relative.getName(i)).normalize();
            if (!candidate.startsWith(root)) throw new IOException("Guest path escapes runtime root");
            boolean finalComponent = i == relative.getNameCount() - 1;

            if (Files.isSymbolicLink(candidate) && (!finalComponent || followFinalSymlink)) {
                Path linkTarget = Files.readSymbolicLink(candidate);
                Path targetPath;
                if (linkTarget.isAbsolute()) {
                    String guestTarget = linkTarget.toString();
                    while (guestTarget.startsWith("/")) guestTarget = guestTarget.substring(1);
                    targetPath = root.resolve(guestTarget).normalize();
                } else {
                    targetPath = resolved.resolve(linkTarget).normalize();
                }
                if (!targetPath.startsWith(root) || targetPath.equals(candidate)) {
                    throw new IOException("Guest symbolic link escapes runtime root or points to itself");
                }
                resolved = resolveGuestPath(root, targetPath, true, depth + 1);
            } else {
                if (!finalComponent && Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)
                        && !Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IOException("Guest path component is not a directory: " + candidate);
                }
                resolved = candidate;
            }
        }
        return resolved;
    }

    /**
     * TAR archives for Linux guests sometimes store absolute links such as
     * /var/run. Those paths are guest-root absolute, not Android host absolute.
     * The physical parent must be resolved first: entries may be nested below an
     * earlier alias such as /var -> /usr/var, including while that link is dangling.
     */
    private static void createSafeGuestSymlink(Path root, Path linkPath, String target, String entryName)
            throws IOException {
        if (target == null || target.isEmpty() || target.indexOf('\\') >= 0 || target.indexOf('\0') >= 0) {
            throw new IOException("Invalid symbolic link target");
        }

        Path actualParent = resolveGuestPath(root, linkPath.getParent(), true);
        if (!actualParent.startsWith(root)) throw new IOException("Symbolic link parent escapes runtime root");
        Files.createDirectories(actualParent);
        actualParent = actualParent.toRealPath();
        if (!actualParent.startsWith(root)) throw new IOException("Symbolic link parent resolves outside runtime root");

        Path targetPath;
        try {
            Path raw = Paths.get(target);
            if (raw.isAbsolute()) {
                String guestTarget = target;
                while (guestTarget.startsWith("/")) guestTarget = guestTarget.substring(1);
                targetPath = root.resolve(guestTarget).normalize();
            } else {
                // Relative TAR symlink targets are relative to the directory in
                // which the physical link is created, after resolving its aliases.
                targetPath = actualParent.resolve(raw).normalize();
            }
        } catch (InvalidPathException invalid) {
            throw new IOException("Invalid symbolic link target", invalid);
        }
        if (!targetPath.startsWith(root)) {
            throw new IOException("Symbolic link escapes runtime root");
        }

        Path actualTarget = resolveGuestPath(root, targetPath, true);
        if (!actualTarget.startsWith(root)) throw new IOException("Symbolic link target resolves outside runtime root");
        Path actualLink = actualParent.resolve(linkPath.getFileName()).normalize();
        if (!actualLink.startsWith(root) || actualTarget.equals(actualLink)) {
            throw new IOException("Symbolic link escapes runtime root or points to itself");
        }
        if (Files.exists(actualLink, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.isSymbolicLink(actualLink)) {
                Path priorTarget = actualParent.resolve(Files.readSymbolicLink(actualLink)).normalize();
                Path priorResolved = resolveGuestPath(root, priorTarget, true);
                if (priorResolved.equals(actualTarget)) {
                    // Repeated identical symlink headers are harmless and can occur
                    // when a rootfs is assembled from multiple filesystem layers.
                    return;
                }
            }
            throw new IOException("Symbolic link destination collision");
        }

        Path relative = actualParent.relativize(actualTarget);
        Files.createSymbolicLink(actualLink, relative);
    }

    private static void checkSize(long entry,long total) throws IOException {
        if (entry>MAX_ENTRY_BYTES || total>MAX_TOTAL_BYTES)
            throw new IOException("Archive expands beyond configured limit");
    }

    private static String validateName(String name,boolean directory) throws IOException {
        if (name==null || name.isEmpty() || name.startsWith("/") || name.startsWith("\\")
                || name.indexOf('\\')>=0 || name.indexOf('\0')>=0 || name.matches("^[A-Za-z]:.*"))
            throw new IOException("Unsafe archive entry path: "+name);
        if (name.endsWith("/")) {
            if (!directory) throw new IOException("Non-directory archive entry has a trailing separator: "+name);
            name=name.substring(0,name.length()-1);
        }
        if (name.isEmpty()) throw new IOException("Unsafe archive entry path");
        for (String part:name.split("/"))
            if (part.isEmpty() || part.equals(".") || part.equals(".."))
                throw new IOException("Unsafe archive path component: "+name);
        return name;
    }

    private static void deleteTree(Path target,Path parent) throws IOException {
        Path normalized=target.toAbsolutePath().normalize();
        if (!normalized.startsWith(parent) || normalized.equals(parent))
            throw new IOException("Refusing cleanup outside staging parent");
        if (!Files.exists(normalized,LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(normalized,new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file,BasicFileAttributes attrs) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir,IOException error) throws IOException {
                if (error!=null) throw error;
                Files.deleteIfExists(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
