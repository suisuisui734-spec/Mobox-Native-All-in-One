package com.suisuisui.moboxnative;

import android.system.Os;
import android.system.OsConstants;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Stops the PRoot/app_process parent and the Linux processes it spawned.
 * This is deliberately scoped to descendants discovered under /proc for the supplied PID.
 */
final class ProcessTreeTerminator {
    private static final int MAX_DESCENDANTS = 4096;
    private static final int MAX_DEPTH = 64;

    private ProcessTreeTerminator() {}

    static List<Integer> parseChildPids(String value) {
        LinkedHashSet<Integer> result = new LinkedHashSet<>();
        if (value == null || value.isEmpty()) return new ArrayList<>();
        for (String token : value.trim().split("\\s+")) {
            if (token.isEmpty()) continue;
            try {
                long parsed = Long.parseLong(token);
                if (parsed > 1 && parsed <= Integer.MAX_VALUE) result.add((int) parsed);
            } catch (NumberFormatException ignored) {
                // Ignore malformed /proc tokens rather than risking a signal to an invalid PID.
            }
        }
        return new ArrayList<>(result);
    }

    static void terminate(Process root, long graceMillis) {
        if (root == null) return;
        int rootPid = TrackedProcessLauncher.pidOf(root);
        if (rootPid <= 1) {
            root.destroy();
            forceRootIfNeeded(root);
            return;
        }

        List<Integer> descendants = descendantsOf(rootPid);
        for (int pid : descendants) signal(pid, OsConstants.SIGTERM);

        root.destroy();
        long waitMillis = Math.max(0L, Math.min(graceMillis, 2500L));
        try {
            if (waitMillis > 0) root.waitFor(waitMillis, java.util.concurrent.TimeUnit.MILLISECONDS);
            if (waitMillis > 0) Thread.sleep(Math.min(300L, waitMillis));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }

        for (int pid : descendants) {
            if (new File("/proc/" + pid).exists()) signal(pid, OsConstants.SIGKILL);
        }
        forceRootIfNeeded(root);
        TrackedProcessLauncher.forget(root);
    }

    private static void forceRootIfNeeded(Process root) {
        if (root.isAlive()) {
            root.destroyForcibly();
            try {
                root.waitFor(750L, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static List<Integer> descendantsOf(int rootPid) {
        Set<Integer> visited = new LinkedHashSet<>();
        visited.add(rootPid);
        List<Integer> ordered = new ArrayList<>();
        collect(rootPid, 0, visited, ordered);
        return ordered;
    }

    private static void collect(int parentPid, int depth, Set<Integer> visited,
                                List<Integer> ordered) {
        if (depth >= MAX_DEPTH || ordered.size() >= MAX_DESCENDANTS) return;
        for (int childPid : readChildren(parentPid)) {
            if (!visited.add(childPid)) continue;
            collect(childPid, depth + 1, visited, ordered);
            if (ordered.size() < MAX_DESCENDANTS) ordered.add(childPid);
        }
    }

    private static List<Integer> readChildren(int pid) {
        List<Integer> children = new ArrayList<>();
        File taskDirectory = new File("/proc/" + pid + "/task");
        File[] tasks = taskDirectory.listFiles(File::isDirectory);
        if (tasks == null) return children;
        for (File task : tasks) {
            File childList = new File(task, "children");
            if (!childList.isFile()) continue;
            StringBuilder value = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new FileReader(childList))) {
                String line;
                while ((line = reader.readLine()) != null) value.append(line).append(' ');
            } catch (Exception ignored) {
                continue;
            }
            for (int child : parseChildPids(value.toString())) {
                if (!children.contains(child)) children.add(child);
            }
        }
        return children;
    }

    private static void signal(int pid, int signal) {
        if (pid <= 1 || !new File("/proc/" + pid).exists()) return;
        try {
            Os.kill(pid, signal);
        } catch (Exception ignored) {
            // The process may have exited between the /proc check and kill().
        }
    }
}
