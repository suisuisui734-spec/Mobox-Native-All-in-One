package com.suisuisui.moboxnative;

import android.content.Context;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Starts Wine 11 programs inside the ARM64 Box64 guest using PRoot bind mounts. */
public final class WineProcessSupervisor {
    private WineProcessSupervisor() {}

    static String guestWorkingDirectoryFor(String relativeExecutablePath) {
        if (relativeExecutablePath == null || relativeExecutablePath.isEmpty()
                || relativeExecutablePath.startsWith("/")
                || relativeExecutablePath.indexOf('\\') >= 0
                || relativeExecutablePath.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Executable path must be relative to its container");
        }
        String[] components = relativeExecutablePath.split("/", -1);
        for (String component : components) {
            if (component.isEmpty() || component.equals(".") || component.equals("..")) {
                throw new SecurityException("Executable path contains an unsafe component");
            }
        }
        if (!relativeExecutablePath.toLowerCase(java.util.Locale.ROOT).endsWith(".exe")) {
            throw new IllegalArgumentException("Windows executable path must end in .exe");
        }
        int separator = relativeExecutablePath.lastIndexOf('/');
        return separator < 0
                ? "/container" : "/container/" + relativeExecutablePath.substring(0, separator);
    }

    static List<String> buildGuestCommand(List<String> wineArguments) {
        if(wineArguments==null || wineArguments.isEmpty())
            throw new IllegalArgumentException("Wine program arguments are required");
        boolean wineboot = "wineboot".equals(wineArguments.get(0));
        List<String> command = new ArrayList<>(Arrays.asList(
                "/usr/local/bin/box64",
                "/wine-rootfs/usr/lib/wine/wine64"));
        if (wineboot) {
            command.add("/wine-rootfs/usr/lib/wine/x86_64-windows/wineboot.exe");
        }
        for (int i = wineboot ? 1 : 0; i < wineArguments.size(); i++) {
            String arg = wineArguments.get(i);
            if (arg == null || arg.isEmpty() || arg.indexOf('\0') >= 0)
                throw new IllegalArgumentException("Invalid Wine argument");
            command.add(arg);
        }
        return command;
    }

    static List<String> buildGuestCommand(String guestExecutable) {
        if(guestExecutable==null || !guestExecutable.startsWith("/container/")
                || guestExecutable.contains("/../") || guestExecutable.endsWith("/..")
                || guestExecutable.indexOf('\0')>=0)
            throw new IllegalArgumentException("Windows executable must be inside the container");
        return buildGuestCommand(java.util.Collections.singletonList(guestExecutable));
    }

    public static Process start(Context context,ContainerConfig container,File executable) throws Exception {
        return start(context,container,executable,null);
    }

    static Process start(Context context,ContainerConfig container,File executable,File outputLog) throws Exception {
        return start(context, container, executable, outputLog, null);
    }

    static Process start(Context context, ContainerConfig container, File executable,
                         File outputLog, EmbeddedX11Display.DisplayInfo display) throws Exception {
        return start(context, container, executable, outputLog, display, null);
    }

    static Process start(Context context, ContainerConfig container, File executable,
                         File outputLog, EmbeddedX11Display.DisplayInfo display,
                         MoboxAudioSession.SessionInfo audio) throws Exception {
        if(container==null) throw new IllegalArgumentException("Container is required");
        if(!WinePrefixManager.STATE_READY.equals(WinePrefixManager.getState(context,container)))
            throw new IllegalStateException("Wine prefix has not been initialized");
        File canonicalExecutable=validateContainerExecutable(context,container,executable);
        File containerRoot=new File(new File(context.getFilesDir(),"containers"),container.id).getCanonicalFile();
        String relative=containerRoot.toPath().relativize(canonicalExecutable.toPath())
                .toString().replace(File.separatorChar,'/');
        String guestWorkingDirectory = guestWorkingDirectoryFor(relative);
        return startWineCommand(context,container,containerRoot,
                java.util.Collections.singletonList("/container/"+relative),outputLog,display,
                audio, guestWorkingDirectory);
    }

    static Process startWineCommand(Context context,ContainerConfig container,
                                    List<String> wineArguments) throws Exception {
        File containerRoot=new File(new File(context.getFilesDir(),"containers"),container.id).getCanonicalFile();
        return startWineCommand(context,container,containerRoot,wineArguments,null);
    }

    static Process startWineCommand(Context context,ContainerConfig container,
                                    List<String> wineArguments,File outputLog) throws Exception {
        File containerRoot=new File(new File(context.getFilesDir(),"containers"),container.id).getCanonicalFile();
        return startWineCommand(context,container,containerRoot,wineArguments,outputLog);
    }

    static Process startWineCommand(Context context,ContainerConfig container,
                                    List<String> wineArguments,File outputLog,
                                    EmbeddedX11Display.DisplayInfo display) throws Exception {
        File containerRoot=new File(new File(context.getFilesDir(),"containers"),container.id).getCanonicalFile();
        return startWineCommand(context,container,containerRoot,wineArguments,outputLog,display);
    }

    /** Starts a Wine command with the embedded X11 display and an optional Android audio session. */
    static Process startWineCommand(Context context, ContainerConfig container,
                                    List<String> wineArguments, File outputLog,
                                    EmbeddedX11Display.DisplayInfo display,
                                    MoboxAudioSession.SessionInfo audio) throws Exception {
        if (container == null) throw new IllegalArgumentException("Container is required");
        File containerRoot = new File(new File(context.getFilesDir(), "containers"), container.id)
                .getCanonicalFile();
        return startWineCommand(context, container, containerRoot, wineArguments,
                outputLog, display, audio, "/container");
    }

    private static Process startWineCommand(Context context,ContainerConfig container,File containerRoot,
                                            List<String> wineArguments,File outputLog) throws Exception {
        return startWineCommand(context, container, containerRoot, wineArguments, outputLog, null);
    }

    private static Process startWineCommand(Context context,ContainerConfig container,File containerRoot,
                                            List<String> wineArguments,File outputLog,
                                            EmbeddedX11Display.DisplayInfo display) throws Exception {
        return startWineCommand(context, container, containerRoot, wineArguments, outputLog,
                display, "/container");
    }

    private static Process startWineCommand(Context context,ContainerConfig container,File containerRoot,
                                            List<String> wineArguments,File outputLog,
                                            EmbeddedX11Display.DisplayInfo display,
                                            String guestWorkingDirectory) throws Exception {
        return startWineCommand(context, container, containerRoot, wineArguments, outputLog,
                display, null, guestWorkingDirectory);
    }

    private static Process startWineCommand(Context context,ContainerConfig container,File containerRoot,
                                            List<String> wineArguments,File outputLog,
                                            EmbeddedX11Display.DisplayInfo display,
                                            MoboxAudioSession.SessionInfo audio,
                                            String guestWorkingDirectory) throws Exception {
        if(container==null) throw new IllegalArgumentException("Container is required");
        if(!RuntimeBundle.RUNTIME_ID.equals(container.runtimeId))
            throw new IllegalStateException("Container is not assigned to the separate Wine 11 runtime");
        File containersRoot=new File(context.getFilesDir(),"containers").getCanonicalFile();
        containerRoot=containerRoot.getCanonicalFile();
        if(!containerRoot.getParentFile().equals(containersRoot) || !containerRoot.isDirectory())
            throw new SecurityException("Invalid container directory");

        RuntimeBundle bundle=RuntimeBundle.find(context);
        if(bundle==null) throw new IllegalStateException("Verified System Core and separate Wine 11 runtime are required");
        if(!bundle.proot().canExecute() || !bundle.box64().canExecute()
                || !bundle.wine64().isFile())
            throw new IllegalStateException("Runtime executables are missing or not executable");

        File home=new File(containerRoot,"home");
        if(!home.isDirectory() && !home.mkdirs())
            throw new IllegalStateException("Cannot create container HOME directory");

        List<PRootLauncher.BindMount> binds=new ArrayList<>(Arrays.asList(
                new PRootLauncher.BindMount(new File("/system"),"/system"),
                new PRootLauncher.BindMount(new File("/apex"),"/apex"),
                new PRootLauncher.BindMount(bundle.wineRoot(),"/wine-rootfs"),
                new PRootLauncher.BindMount(bundle.box64(),"/usr/local/bin/box64"),
                new PRootLauncher.BindMount(containerRoot,"/container")));
        if (audio != null) {
            if (audio.directory == null || !audio.directory.isDirectory()
                    || audio.ownerId == null || audio.ownerId.isEmpty()) {
                throw new IllegalStateException("Embedded audio session is incomplete");
            }
            binds.add(new PRootLauncher.BindMount(audio.directory, MoboxAudioSession.GUEST_RUNTIME));
        }
        if (display != null) {
            if (display.display == null || !display.display.matches("[0-9]{1,5}")
                    || !display.directory.isDirectory() || !display.authority.isFile()) {
                throw new IllegalStateException("Embedded X11 display credentials are incomplete");
            }
            File socketDirectory = new File(display.directory, ".X11-unix");
            if (!socketDirectory.isDirectory()) {
                throw new IllegalStateException("Embedded X11 Unix socket directory is missing");
            }
            binds.add(new PRootLauncher.BindMount(display.directory, "/tmp/mobox-x11"));
            binds.add(new PRootLauncher.BindMount(socketDirectory, "/tmp/.X11-unix"));
        }
        if (guestWorkingDirectory == null || !guestWorkingDirectory.startsWith("/container/")
                && !"/container".equals(guestWorkingDirectory)) {
            throw new SecurityException("Guest working directory must stay inside the selected container");
        }
        // wineboot creates the prefix itself; renderer DLLs are applied after that
        // step and checked again before any normal Windows application launch.
        if (wineArguments != null && !wineArguments.isEmpty()
                && !"wineboot".equals(wineArguments.get(0))) {
            GraphicsRuntimeManager.apply(context, container);
        }
        List<String> command=PRootLauncher.buildCommand(bundle.proot(),bundle.linuxRoot(),
                guestWorkingDirectory,binds,buildGuestCommand(wineArguments));

        ProcessBuilder builder=new ProcessBuilder(command).redirectErrorStream(true);
        PRootLauncher.configureHostEnvironment(builder,
                new File(context.getDir("proot-tmp", Context.MODE_PRIVATE), container.id));
        if(outputLog!=null) builder.redirectOutput(outputLog);
        Map<String,String> env=builder.environment();
        env.put("HOME","/container/home");
        env.put("PATH","/wine-rootfs/usr/bin:/usr/bin:/bin");
        env.put("WINEPREFIX","/container/prefix");
        env.put("WINEARCH","win64");
        env.put("WINEDEBUG","-all");
        env.put("BOX64_LOG","0");
        env.put("BOX64_DYNAREC","1");
        env.put("BOX64_LD_LIBRARY_PATH",
                "/wine-rootfs/lib/x86_64-linux-gnu:/wine-rootfs/usr/lib/x86_64-linux-gnu"
                +":/wine-rootfs/usr/lib/wine/x86_64-unix:/wine-rootfs/usr/lib/wine");
        applyContainerSettings(env, container);
        if (audio != null) {
            env.put("XDG_RUNTIME_DIR", MoboxAudioSession.GUEST_RUNTIME);
            env.put("PIPEWIRE_RUNTIME_DIR", MoboxAudioSession.GUEST_RUNTIME);
            env.put("PIPEWIRE_REMOTE", MoboxAudioSession.GUEST_RUNTIME + "/pipewire-0");
            env.put("PULSE_RUNTIME_PATH", MoboxAudioSession.GUEST_RUNTIME);
            env.put("PULSE_SERVER", "unix:" + MoboxAudioSession.GUEST_RUNTIME + "/pulse-native");
        }
        if (display != null) {
            env.put("DISPLAY", ":" + display.display);
            env.put("XAUTHORITY", "/tmp/mobox-x11/Xauthority");
            env.put("MAGICDESK_X11_RUNTIME", "/tmp/mobox-x11");
            env.put("MAGICDESK_X11_TMPDIR", "/tmp/mobox-x11");
            env.put("TMPDIR", "/tmp");
        }
        return TrackedProcessLauncher.start(builder);
    }

    static void applyContainerSettings(Map<String, String> environment, ContainerConfig container) {
        if (environment == null || container == null) {
            throw new IllegalArgumentException("Runtime environment and container are required");
        }
        environment.putAll(Box64PresetConfig.environmentFor(container.box64Preset));
        environment.putAll(container.environmentMap());
        String dllOverrides = GraphicsBackendConfig.wineDllOverrides(container.graphicsBackend);
        if (!dllOverrides.isEmpty()) environment.put("WINEDLLOVERRIDES", dllOverrides);
    }

    private static File validateContainerExecutable(Context context,ContainerConfig container,
                                                    File executable) throws Exception {
        if(container==null) throw new IllegalArgumentException("Container is required");
        if(executable==null || !executable.isFile()
                || !executable.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".exe"))
            throw new IllegalArgumentException("Select a Windows .exe file");
        File containersRoot=new File(context.getFilesDir(),"containers").getCanonicalFile();
        File containerRoot=new File(containersRoot,container.id).getCanonicalFile();
        if(!containerRoot.getParentFile().equals(containersRoot) || !containerRoot.isDirectory())
            throw new SecurityException("Invalid container directory");
        File canonical=executable.getCanonicalFile();
        if(!canonical.toPath().startsWith(containerRoot.toPath()))
            throw new SecurityException("Game executable must be stored inside this container");
        return canonical;
    }
}
