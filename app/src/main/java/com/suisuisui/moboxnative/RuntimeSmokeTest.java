package com.suisuisui.moboxnative;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Executes a bounded, non-game smoke test of the packaged PRoot -> Box64 -> Wine chain.
 * Passing this test proves only that the command-line runtime layers start on this device.
 * It does not provide an X display, audio, input, DirectX translation, or game compatibility.
 */
public final class RuntimeSmokeTest {
    private static final long STAGE_TIMEOUT_SECONDS = 20;
    private static final int MAX_LOG_CHARS = 4096;

    private RuntimeSmokeTest() {}

    public static final class Stage {
        public final String name;
        public final boolean passed;
        public final int exitCode;
        public final String detail;
        public final String logPath;

        Stage(String name, boolean passed, int exitCode, String detail, String logPath) {
            this.name = name;
            this.passed = passed;
            this.exitCode = exitCode;
            this.detail = detail;
            this.logPath = logPath;
        }
    }

    public static final class Report {
        public final Stage proot;
        public final Stage box64;
        public final Stage wine;
        public final boolean passed;
        public final String detail;

        Report(Stage proot, Stage box64, Stage wine) {
            this.proot = proot;
            this.box64 = box64;
            this.wine = wine;
            this.passed = proot.passed && box64.passed && wine.passed;
            this.detail = "PRoot: " + proot.detail
                    + " | Box64: " + box64.detail
                    + " | Wine: " + wine.detail
                    + ". This is a command-line smoke test, not proof that Windows GUI games can run.";
        }
    }

    static List<String> prootSmokeCommand() {
        return Arrays.asList("/bin/sh", "-c",
                "test -x /bin/sh && test -x /usr/local/bin/box64 "
                        + "&& test -x /wine-rootfs/usr/lib/wine/wine64 "
                        + "&& printf 'Mobox Native PRoot smoke test OK\\n'");
    }

    static List<String> box64SmokeCommand() {
        return Arrays.asList("/usr/local/bin/box64", "--version");
    }

    static List<String> wineSmokeCommand() {
        return Arrays.asList("/usr/local/bin/box64",
                "/wine-rootfs/usr/lib/wine/wine64", "--version");
    }

    static boolean outputMatchesExpected(String stage, String output) {
        if (stage == null || output == null) return false;
        String normalized = output.toLowerCase(java.util.Locale.ROOT);
        switch (stage) {
            case "proot-smoke":
                return normalized.contains("mobox native proot smoke test ok");
            case "box64-version":
                return normalized.contains("box64");
            case "wine-version":
                return normalized.contains("wine-11");
            default:
                return false;
        }
    }

    public static Report run(Context context) {
        EngineStatus.Report preflight = EngineStatus.inspect(context);
        if (!preflight.ready()) {
            Stage missing = new Stage("runtime", false, -1, preflight.detail, "");
            return new Report(missing, missing, missing);
        }

        RuntimeBundle bundle = RuntimeBundle.find(context);
        if (bundle == null) {
            Stage missing = new Stage("runtime", false, -1,
                    "Composite runtime package is missing", "");
            return new Report(missing, missing, missing);
        }

        File logDirectory = new File(context.getFilesDir(), "engine-diagnostics");
        if (!logDirectory.isDirectory() && !logDirectory.mkdirs()) {
            Stage failed = new Stage("runtime", false, -1,
                    "Cannot create diagnostics log directory", logDirectory.getAbsolutePath());
            return new Report(failed, failed, failed);
        }

        List<PRootLauncher.BindMount> binds = Arrays.asList(
                new PRootLauncher.BindMount(new File("/system"), "/system"),
                new PRootLauncher.BindMount(new File("/apex"), "/apex"),
                new PRootLauncher.BindMount(bundle.wineRoot(), "/wine-rootfs"),
                new PRootLauncher.BindMount(bundle.box64(), "/usr/local/bin/box64"));

        File prootTempDirectory = context.getDir("proot-tmp", Context.MODE_PRIVATE);
        Stage proot = runStage(bundle, binds, "proot-smoke",
                prootSmokeCommand(), logDirectory, prootTempDirectory);
        if (!proot.passed) return new Report(proot, skipped("box64"), skipped("wine"));

        Stage box64 = runStage(bundle, binds, "box64-version",
                box64SmokeCommand(), logDirectory, prootTempDirectory);
        if (!box64.passed) return new Report(proot, box64, skipped("wine"));

        Stage wine = runStage(bundle, binds, "wine-version",
                wineSmokeCommand(), logDirectory, prootTempDirectory);
        return new Report(proot, box64, wine);
    }

    private static Stage skipped(String name) {
        return new Stage(name, false, -1, "Not run because the previous stage failed", "");
    }

    private static Stage runStage(RuntimeBundle bundle, List<PRootLauncher.BindMount> binds,
                                  String name, List<String> guestCommand, File logDirectory,
                                  File prootTempDirectory) {
        File log = new File(logDirectory, name + ".log");
        Process process = null;
        try {
            List<String> invocation = PRootLauncher.buildCommand(
                    bundle.proot(), bundle.linuxRoot(), "/", binds, guestCommand);
            ProcessBuilder builder = new ProcessBuilder(invocation);
            builder.redirectErrorStream(true);
            builder.redirectOutput(log);
            PRootLauncher.configureHostEnvironment(builder, prootTempDirectory);
            Map<String, String> env = builder.environment();
            env.put("HOME", "/tmp");
            env.put("TMPDIR", "/tmp");
            env.put("PATH", "/usr/local/bin:/usr/bin:/bin:/wine-rootfs/usr/bin");
            env.put("WINEDEBUG", "-all");
            env.put("BOX64_LOG", "0");
            env.put("BOX64_DYNAREC", "1");
            env.put("BOX64_LD_LIBRARY_PATH",
                    "/wine-rootfs/lib/x86_64-linux-gnu"
                    + ":/wine-rootfs/usr/lib/x86_64-linux-gnu"
                    + ":/wine-rootfs/usr/lib/wine/x86_64-unix"
                    + ":/wine-rootfs/usr/lib/wine");
            env.remove("DISPLAY");

            process = TrackedProcessLauncher.start(builder);
            boolean finished = process.waitFor(STAGE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                ProcessTreeTerminator.terminate(process, 500L);
                process.waitFor(3, TimeUnit.SECONDS);
                return new Stage(name, false, -1,
                        "Timed out after " + STAGE_TIMEOUT_SECONDS + " seconds; " + readLog(log),
                        log.getAbsolutePath());
            }
            int exit = process.exitValue();
            String output = readLog(log);
            boolean markerPresent = outputMatchesExpected(name, output);
            boolean passed = exit == 0 && markerPresent;
            String detail;
            if (passed) {
                detail = "passed (exit 0; expected output confirmed): " + output;
            } else if (exit == 0) {
                detail = "process exited 0 but expected output marker was missing: " + output;
            } else {
                detail = "failed (exit " + exit + "): " + output;
            }
            return new Stage(name, passed, exit, detail, log.getAbsolutePath());
        } catch (InterruptedException interrupted) {
            if (process != null) ProcessTreeTerminator.terminate(process, 500L);
            Thread.currentThread().interrupt();
            return new Stage(name, false, -1, "Interrupted", log.getAbsolutePath());
        } catch (Exception error) {
            if (process != null) ProcessTreeTerminator.terminate(process, 500L);
            String message = error.getMessage() == null
                    ? error.getClass().getSimpleName() : error.getMessage();
            return new Stage(name, false, -1, message, log.getAbsolutePath());
        }
    }

    private static String readLog(File log) {
        if (!log.isFile()) return "No log file was produced";
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new FileReader(log))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (result.length() >= MAX_LOG_CHARS) {
                    result.append(" [truncated]");
                    break;
                }
                if (result.length() > 0) result.append(" | ");
                int remaining = MAX_LOG_CHARS - result.length();
                result.append(line, 0, Math.min(line.length(), remaining));
            }
        } catch (IOException error) {
            return "Could not read log: " + error.getMessage();
        }
        return result.length() == 0 ? "Process produced no output" : result.toString();
    }
}
