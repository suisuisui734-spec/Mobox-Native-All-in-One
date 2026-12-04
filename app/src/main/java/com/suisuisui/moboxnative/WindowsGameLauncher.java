package com.suisuisui.moboxnative;

import android.content.Context;
import java.io.File;

/** Validates a container and starts its selected Windows executable through Box64 and Wine 11. */
public final class WindowsGameLauncher {
    private WindowsGameLauncher() {}

    public static final class LaunchResult {
        public final Process process;
        public final File logFile;
        LaunchResult(Process process,File logFile) {
            this.process=process;
            this.logFile=logFile;
        }
    }

    public static void validateLaunch(Context context,ContainerConfig container,File executable)
            throws Exception {
        if(container==null) throw new IllegalArgumentException("Container is required");
        if(!RuntimeBundle.RUNTIME_ID.equals(container.runtimeId))
            throw new IllegalStateException("Assign the verified Wine 11 runtime to this container");
        if(executable==null || !executable.isFile()
                || !executable.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".exe"))
            throw new IllegalArgumentException("Select a Windows .exe file");

        File base=new File(new File(context.getFilesDir(),"containers"),container.id).getCanonicalFile();
        File game=executable.getCanonicalFile();
        if(!game.toPath().startsWith(base.toPath()))
            throw new SecurityException("Game executable must be stored inside this container");
        RuntimeBundle bundle=RuntimeBundle.find(context);
        if(bundle==null || !ElfBinaryInspector.isAarch64Executable(bundle.proot())
                || !ElfBinaryInspector.isAarch64Executable(bundle.box64())
                || !ElfBinaryInspector.isWineExecutable(bundle.wine64()))
            throw new IllegalStateException("Verified PRoot, Box64 and Wine 11 runtime is not installed correctly");
        if(!WinePrefixManager.STATE_READY.equals(WinePrefixManager.getState(context,container)))
            throw new IllegalStateException("Initialize the Wine prefix before launching Windows programs");
    }

    public static LaunchResult launch(Context context,ContainerConfig container,File executable)
            throws Exception {
        return launch(context, container, executable, null);
    }

    public static LaunchResult launch(Context context, ContainerConfig container, File executable,
                                      EmbeddedX11Display.DisplayInfo display) throws Exception {
        return launch(context, container, executable, display, null);
    }

    static LaunchResult launch(Context context, ContainerConfig container, File executable,
                               EmbeddedX11Display.DisplayInfo display,
                               MoboxAudioSession.SessionInfo audio) throws Exception {
        validateLaunch(context,container,executable);
        if (display == null) throw new IllegalStateException("An initialized embedded X11 display is required");
        File containerRoot=new File(new File(context.getFilesDir(),"containers"),container.id);
        File logs=new File(containerRoot,"logs");
        if(!logs.isDirectory() && !logs.mkdirs())
            throw new IllegalStateException("Cannot create container log directory");
        File log=new File(logs,"windows-process-"+System.currentTimeMillis()+".log");
        Process process=WineProcessSupervisor.start(context,container,executable,log,display,audio);
        return new LaunchResult(process,log);
    }
}
