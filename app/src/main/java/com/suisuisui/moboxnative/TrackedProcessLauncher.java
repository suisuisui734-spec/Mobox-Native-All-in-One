package com.suisuisui.moboxnative;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Starts a child process and records its Android PID without relying on Java SE Process.pid(),
 * which is not part of Android's Process API. The child is matched against /proc cmdline.
 */
final class TrackedProcessLauncher {
    private static final Object START_LOCK = new Object();
    private static final Map<Process, Integer> PROCESS_IDS = new WeakHashMap<>();

    private TrackedProcessLauncher() {}

    static Process start(ProcessBuilder builder) throws IOException {
        if (builder == null) throw new IllegalArgumentException("ProcessBuilder is required");
        synchronized (START_LOCK) {
            Set<Integer> before = readChildPids(android.os.Process.myPid());
            List<String> expectedCommand = new ArrayList<>(builder.command());
            Process process = builder.start();
            Set<Integer> after = readChildPids(android.os.Process.myPid());
            after.removeAll(before);
            int pid = findMatchingPid(after, expectedCommand);
            if (pid > 1) {
                synchronized (PROCESS_IDS) {
                    PROCESS_IDS.put(process, pid);
                }
            }
            return process;
        }
    }

    static int pidOf(Process process) {
        if (process == null) return -1;
        synchronized (PROCESS_IDS) {
            Integer pid = PROCESS_IDS.get(process);
            return pid == null ? -1 : pid;
        }
    }

    static void forget(Process process) {
        if (process == null) return;
        synchronized (PROCESS_IDS) {
            PROCESS_IDS.remove(process);
        }
    }

    static List<String> parseCommandLine(byte[] bytes) {
        List<String> result = new ArrayList<>();
        if (bytes == null || bytes.length == 0) return result;
        int start = 0;
        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] == 0) {
                if (i > start) {
                    result.add(new String(bytes, start, i - start, StandardCharsets.UTF_8));
                }
                start = i + 1;
            }
        }
        if (start < bytes.length) {
            result.add(new String(bytes, start, bytes.length - start, StandardCharsets.UTF_8));
        }
        return result;
    }

    private static int findMatchingPid(Set<Integer> candidates, List<String> expectedCommand) {
        int match = -1;
        for (int pid : candidates) {
            List<String> actual = readCommandLine(pid);
            if (expectedCommand.equals(actual)) {
                if (match != -1) return -1; // Ambiguous: never signal an unverified process.
                match = pid;
            }
        }
        return match;
    }

    private static Set<Integer> readChildPids(int parentPid) {
        Set<Integer> children = new LinkedHashSet<>();
        File taskDirectory = new File("/proc/" + parentPid + "/task");
        File[] tasks = taskDirectory.listFiles(File::isDirectory);
        if (tasks == null) return children;
        for (File task : tasks) {
            File childList = new File(task, "children");
            if (!childList.isFile()) continue;
            StringBuilder value = new StringBuilder();
            try (java.io.BufferedReader reader =
                         new java.io.BufferedReader(new java.io.FileReader(childList))) {
                String line;
                while ((line = reader.readLine()) != null) value.append(line).append(' ');
            } catch (IOException ignored) {
                continue;
            }
            children.addAll(ProcessTreeTerminator.parseChildPids(value.toString()));
        }
        return children;
    }

    private static List<String> readCommandLine(int pid) {
        File cmdline = new File("/proc/" + pid + "/cmdline");
        if (!cmdline.isFile()) return new ArrayList<>();
        try (FileInputStream input = new FileInputStream(cmdline);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[2048];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > 131072) return new ArrayList<>();
                output.write(buffer, 0, count);
            }
            return parseCommandLine(output.toByteArray());
        } catch (IOException ignored) {
            return new ArrayList<>();
        }
    }
}
