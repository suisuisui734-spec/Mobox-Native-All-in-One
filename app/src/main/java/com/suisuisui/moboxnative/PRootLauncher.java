package com.suisuisui.moboxnative;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Builds shell-free PRoot invocations for a Linux guest and explicit bind mounts. */
public final class PRootLauncher {
    private PRootLauncher() {}

    /** Creates and validates an app-owned host directory for PRoot's temporary glue files. */
    public static File prepareHostTempDirectory(File directory) throws IOException {
        if (directory == null) throw new IOException("PRoot temporary directory is not configured");
        if (!directory.isDirectory() && !directory.mkdirs())
            throw new IOException("Cannot create PRoot temporary directory: " + directory);
        File canonical = directory.getCanonicalFile();
        if (!canonical.isDirectory() || !canonical.canWrite() || !canonical.canExecute())
            throw new IOException("PRoot temporary directory is not writable/searchable: " + canonical);
        return canonical;
    }

    /** Sets PRoot's host-side temporary directory; TMPDIR alone is not a substitute. */
    public static void configureHostEnvironment(ProcessBuilder builder, File directory) throws IOException {
        if (builder == null) throw new IOException("PRoot process builder is required");
        File temp = prepareHostTempDirectory(directory);
        builder.environment().put("PROOT_TMP_DIR", temp.getAbsolutePath());
    }

    private static File defaultHostTempDirectory() throws IOException {
        String path = System.getProperty("java.io.tmpdir");
        if (path == null || path.trim().isEmpty())
            throw new IOException("Android host temporary directory is unavailable");
        return new File(path);
    }

    public static final class BindMount {
        public final File source;
        public final String destination;
        public BindMount(File source,String destination) {
            if(source==null) throw new IllegalArgumentException("Bind source is required");
            if(destination==null || !destination.startsWith("/") || destination.indexOf(':')>=0
                    || destination.indexOf('\0')>=0 || destination.contains("/../")
                    || destination.endsWith("/.."))
                throw new IllegalArgumentException("Invalid bind destination");
            this.source=source;
            this.destination=destination;
        }
    }

    public static List<String> buildCommand(File proot,File guestRoot,String guestWorkingDirectory,
                                             List<String> guestCommand) throws IOException {
        return buildCommand(proot,guestRoot,guestWorkingDirectory,Collections.emptyList(),guestCommand);
    }

    public static List<String> buildCommand(File proot,File guestRoot,String guestWorkingDirectory,
                                             List<BindMount> binds,List<String> guestCommand) throws IOException {
        if(proot==null || !proot.isFile() || !proot.canExecute())
            throw new IOException("PRoot executable is missing or not executable");
        if(guestRoot==null || !guestRoot.isDirectory())
            throw new IOException("Linux guest root filesystem is missing");
        if(guestWorkingDirectory==null || !guestWorkingDirectory.startsWith("/")
                || guestWorkingDirectory.indexOf('\0')>=0)
            throw new IllegalArgumentException("Guest working directory must be an absolute path");
        if(guestCommand==null || guestCommand.isEmpty())
            throw new IllegalArgumentException("Guest command is empty");
        if(binds==null) throw new IllegalArgumentException("Bind list is required");
        for(String arg:guestCommand)
            if(arg==null || arg.isEmpty() || arg.indexOf('\0')>=0)
                throw new IllegalArgumentException("Invalid guest command argument");

        File canonicalProot=proot.getCanonicalFile();
        File canonicalRoot=guestRoot.getCanonicalFile();
        List<String> args=new ArrayList<>();
        args.add(canonicalProot.getAbsolutePath());
        args.add("-0");
        args.add("-r");
        args.add(canonicalRoot.getAbsolutePath());
        args.add("-w");
        args.add(guestWorkingDirectory);
        args.add("-b");
        args.add("/dev");
        args.add("-b");
        args.add("/proc");
        // Android/Bionic programs launched from inside the glibc guest still use
        // the host Android linker and its system libraries. Expose only existing
        // host OS mounts; Linux CI/desktop environments simply skip them.
        for (String hostPath : new String[] {
                "/system", "/apex", "/vendor", "/odm", "/product", "/system_ext", "/linkerconfig"
        }) {
            File hostMount = new File(hostPath);
            if (hostMount.isDirectory()) {
                args.add("-b");
                args.add(hostMount.getAbsolutePath() + ":" + hostPath);
            }
        }
        for(BindMount bind:binds) {
            if(bind==null || !bind.source.exists())
                throw new IOException("Bind source is missing");
            args.add("-b");
            args.add(bind.source.getCanonicalPath()+":"+bind.destination);
        }
        // The pinned PRoot CLI stops parsing options at the first non-option argument.
        // It does not implement the GNU-style "--" option terminator.
        args.addAll(guestCommand);
        return Collections.unmodifiableList(args);
    }

    public static Process start(File proot,File guestRoot,String guestWorkingDirectory,
                                List<String> guestCommand) throws IOException {
        return start(buildCommand(proot, guestRoot, guestWorkingDirectory, guestCommand),
                defaultHostTempDirectory());
    }

    public static Process start(File proot,File guestRoot,String guestWorkingDirectory,
                                List<BindMount> binds,List<String> guestCommand) throws IOException {
        return start(buildCommand(proot, guestRoot, guestWorkingDirectory, binds, guestCommand),
                defaultHostTempDirectory());
    }

    private static Process start(List<String> invocation, File hostTempDirectory) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(invocation).redirectErrorStream(true);
        configureHostEnvironment(builder, hostTempDirectory);
        return TrackedProcessLauncher.start(builder);
    }
}
