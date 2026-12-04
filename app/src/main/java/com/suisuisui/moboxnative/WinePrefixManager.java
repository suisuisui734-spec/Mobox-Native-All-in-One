package com.suisuisui.moboxnative;

import android.content.Context;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Initializes and tracks a real Wine prefix using Wine 11's wineboot command. */
public final class WinePrefixManager {
    private WinePrefixManager() {}

    public static final String STATE_PENDING="pending_wine_initialization";
    public static final String STATE_READY="ready";
    private static final long INITIALIZATION_TIMEOUT_SECONDS=180;
    private static final String READY_MARKER_CONTENT = "wine-prefix-v1";

    public static File prefixDirectory(Context context,ContainerConfig config) throws Exception {
        File base=new File(new File(context.getFilesDir(),"containers"),config.id).getCanonicalFile();
        File prefix=new File(base,"prefix").getCanonicalFile();
        if(!prefix.getParentFile().equals(base) || !prefix.isDirectory())
            throw new IllegalArgumentException("Container prefix workspace is missing");
        return prefix;
    }

    public static String getState(Context context,ContainerConfig config) throws Exception {
        return hasValidReadyMarker(prefixDirectory(context,config)) ? STATE_READY : STATE_PENDING;
    }

    /** Runs Box64 -> Wine 11 -> wineboot -u and verifies the registry hive before marking ready. */
    public static synchronized void initialize(Context context,ContainerConfig config) throws Exception {
        if(config==null) throw new IllegalArgumentException("Container is required");
        if(!RuntimeBundle.RUNTIME_ID.equals(config.runtimeId)) {
            ContainerConfig current = ContainerManager.open(context, config.id);
            config = ContainerManager.assignFullRuntime(context, current);
        }
        File prefix=prefixDirectory(context,config);
        if(STATE_READY.equals(getState(context,config))) return;
        File staleMarker=new File(prefix,".wine-prefix-ready");
        if(staleMarker.exists() && !staleMarker.delete())
            throw new IllegalStateException("Cannot clear an invalid Wine prefix readiness marker");

        RuntimeBundle bundle=RuntimeBundle.find(context);
        if(bundle==null || !bundle.proot().canExecute() || !bundle.box64().canExecute()
                || !bundle.wine64().isFile() || !bundle.wineboot().isFile())
            throw new IllegalStateException("Verified PRoot, Box64, Wine 11 and its wineboot launcher are required");

        File logs=new File(prefix.getParentFile(),"logs");
        if(!logs.isDirectory() && !logs.mkdirs())
            throw new IllegalStateException("Cannot create container log directory");
        File log=new File(logs,"wineboot-init.log");

        List<String> args=Arrays.asList("wineboot","-u");
        Process process=WineProcessSupervisor.startWineCommand(context,config,args,log);
        boolean finished;
        try {
            finished=process.waitFor(INITIALIZATION_TIMEOUT_SECONDS,TimeUnit.SECONDS);
        } catch(InterruptedException interrupted) {
            ProcessTreeTerminator.terminate(process, 750L);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Wine prefix initialization was interrupted",interrupted);
        }
        if(!finished) {
            ProcessTreeTerminator.terminate(process, 750L);
            throw new IllegalStateException("Wine prefix initialization timed out; log: "+log.getAbsolutePath());
        }
        if(process.exitValue()!=0)
            throw new IllegalStateException("wineboot exited with code "+process.exitValue()
                    +"; log: "+log.getAbsolutePath()+"\n\nLast output:\n"+readLogTail(log));
        if(!hasInitializedPrefixLayout(prefix))
            throw new IllegalStateException("wineboot exited successfully but the prefix registry hives or Windows directory are incomplete; log: "
                    +log.getAbsolutePath()+"\n\nLast output:\n"+readLogTail(log));

        // Install the selected bundled renderer while the prefix is initialized,
        // but before recording it as ready for normal game launches.
        GraphicsRuntimeManager.apply(context, config);
        markReadyForNativeInitializer(prefix);
    }

    private static String readLogTail(File log) {
        if (!log.isFile()) return "No log file was created.";
        java.util.ArrayDeque<String> tail = new java.util.ArrayDeque<>();
        int characters = 0;
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(log))) {
            String line;
            while ((line = reader.readLine()) != null) {
                tail.addLast(line);
                characters += line.length();
                while (tail.size() > 45 || characters > 6000) {
                    characters -= tail.removeFirst().length();
                }
            }
        } catch (java.io.IOException error) {
            return "Could not read log: " + error.getMessage();
        }
        return tail.isEmpty() ? "wineboot produced no output." : String.join("\n", tail);
    }

    static boolean hasInitializedPrefixLayout(File prefix) {
        if (prefix == null || !prefix.isDirectory()) return false;
        for (String hive : new String[] {"system.reg", "user.reg", "userdef.reg"}) {
            File file = new File(prefix, hive);
            if (!file.isFile() || file.length() == 0L) return false;
        }
        return new File(prefix, "drive_c/windows").isDirectory();
    }

    static boolean hasValidReadyMarker(File prefix) {
        if (!hasInitializedPrefixLayout(prefix)) return false;
        File marker = new File(prefix, ".wine-prefix-ready");
        if (!marker.isFile() || marker.length() > 64) return false;
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(marker))) {
            return READY_MARKER_CONTENT.equals(reader.readLine()) && reader.readLine() == null;
        } catch (java.io.IOException ignored) {
            return false;
        }
    }

    static void markReadyForNativeInitializer(File prefix) throws Exception {
        if (!hasInitializedPrefixLayout(prefix))
            throw new IllegalStateException("Cannot mark an incomplete Wine prefix as ready");
        File marker=new File(prefix,".wine-prefix-ready");
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(marker,false)) {
            out.write((READY_MARKER_CONTENT + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.getFD().sync();
        }
    }
}
