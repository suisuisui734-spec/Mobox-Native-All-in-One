package com.suisuisui.moboxnative;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.system.Os;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import io.github.mekhontsev.magicdesk.hosted.HostedRenderer;
import io.github.mekhontsev.magicdesk.x11.IX11Server;
import io.github.mekhontsev.magicdesk.x11.X11Session;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Owns one embedded X11 server and an Android Surface output.
 * Uses the pinned X11 source library; it does not launch or depend on another emulator APK.
 */
final class EmbeddedX11Display implements SurfaceHolder.Callback, AutoCloseable {
    static final String ACTION = X11ServerAction.ACTION;
    private static final String SERVER_CLASS = "io.github.mekhontsev.magicdesk.x11.X11Server";
    private final Activity activity;
    private final SurfaceView view;
    private final Handler main;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> new Thread(r, "Mobox-X11-IO"));
    private final AtomicBoolean closed = new AtomicBoolean();
    private final IBinder owner = new Binder();
    private final String id = "mobox-x11-" + UUID.randomUUID();
    private final String token = randomToken(32);
    private final File directory;
    private final File authority;
    private final File logFile;
    private final File keyboardRoot;
    private final Listener listener;
    private final int displayWidth;
    private final int displayHeight;
    private final HostedRenderer renderer;
    private final BroadcastReceiver receiver = new ServerReceiver();
    private volatile Process process;
    private volatile IX11Server server;
    private volatile X11Session session;
    private volatile X11Session.Output output;
    private volatile boolean receiverRegistered;
    private volatile Surface surface;
    private volatile int surfaceWidth;
    private volatile int surfaceHeight;
    private volatile String displayNumber = "";

    interface Listener {
        void onReady(DisplayInfo info);
        void onError(String message);
        void onServerExit(int exitCode, String logPath);
    }

    static final class DisplayInfo {
        final File directory;
        final File authority;
        final String display;
        DisplayInfo(File directory, File authority, String display) {
            this.directory = directory;
            this.authority = authority;
            this.display = display;
        }
    }

    EmbeddedX11Display(Activity activity, SurfaceView view, Handler main, Listener listener,
                       File gameLogDirectory, int displayWidth, int displayHeight, String graphicsBackend) throws Exception {
        if (displayWidth < 640 || displayWidth > 3840 || displayHeight < 480 || displayHeight > 2160) {
            throw new IllegalArgumentException("Invalid X11 display resolution");
        }
        this.activity = activity;
        this.view = view;
        this.main = main;
        this.listener = listener;
        this.displayWidth = displayWidth;
        this.displayHeight = displayHeight;
        this.renderer = "software".equals(graphicsBackend)
                ? HostedRenderer.SOFTWARE : HostedRenderer.AUTOMATIC;
        this.keyboardRoot = EmbeddedKeyboardData.ensure(activity);
        File root = new File(activity.getFilesDir(), "x11");
        if (!root.isDirectory() && !root.mkdirs()) throw new IOException("Cannot create X11 session directory");
        this.directory = new File(root, id);
        if (!directory.mkdir()) throw new IOException("Cannot create private X11 session directory");
        Os.chmod(directory.getAbsolutePath(), 0700);
        File content = new File(directory, "content");
        if (!content.mkdir()) throw new IOException("Cannot create X11 content directory");
        this.authority = new File(directory, "Xauthority");
        writeAuthority(authority);
        Os.chmod(authority.getAbsolutePath(), 0600);
        this.logFile = new File(gameLogDirectory, "x11-server-" + id + ".log");
        view.getHolder().addCallback(this);
    }

    void start() {
        if (closed.get()) throw new IllegalStateException("X11 display is closed");
        try {
            IntentFilter filter = new IntentFilter(ACTION);
            if (Build.VERSION.SDK_INT >= 33) {
                activity.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                activity.registerReceiver(receiver, filter);
            }
            receiverRegistered = true;
            worker.execute(this::startServerProcess);
        } catch (Exception error) {
            fail("Cannot register or start the embedded X11 server: " + useful(error));
        }
    }

    private void startServerProcess() {
        if (closed.get()) return;
        try {
            String nativeDirectory = activity.getApplicationInfo().nativeLibraryDir;
            File x11Library = new File(nativeDirectory, "libXlorie.so");
            if (!x11Library.isFile()) throw new IOException("Embedded X11 native library is missing");
            String[] args = {
                "/system/bin/app_process", "-Xnoimage-dex2oat", "/",
                "--nice-name=" + id, SERVER_CLASS,
                "-displayfd", "1", "-dpi", "160", "-screen", "0",
                displayWidth + "x" + displayHeight + "x24",
                "-noreset", "-nolisten", "tcp", "-auth", authority.getAbsolutePath()
            };
            ProcessBuilder builder = new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(logFile);
            MapEnvironment.put(builder, "CLASSPATH", activity.getApplicationInfo().sourceDir);
            MapEnvironment.put(builder, "MAGICDESK_X11_LIBRARY", x11Library.getAbsolutePath());
            MapEnvironment.put(builder, "MAGICDESK_X11_PACKAGE", activity.getPackageName());
            MapEnvironment.put(builder, "MAGICDESK_X11_EXECUTOR", activity.getPackageName());
            MapEnvironment.put(builder, "MAGICDESK_X11_CONTENT_DIR", new File(directory, "content").getAbsolutePath());
            MapEnvironment.put(builder, "MAGICDESK_X11_SHARED_FILES", "0");
            MapEnvironment.put(builder, "MAGICDESK_X11_DISABLE_VULKAN_COPY", "0");
            MapEnvironment.put(builder, "MAGICDESK_X11_XSETTINGS", "1");
            MapEnvironment.put(builder, "MAGICDESK_X11_HOST_WM", "1");
            MapEnvironment.put(builder, "MAGICDESK_X11_SESSION", id);
            MapEnvironment.put(builder, "MAGICDESK_X11_TOKEN", token);
            MapEnvironment.put(builder, "TMPDIR", directory.getAbsolutePath());
            MapEnvironment.put(builder, "XKB_CONFIG_ROOT", keyboardRoot.getAbsolutePath());
            MapEnvironment.remove(builder, "LD_PRELOAD");
            MapEnvironment.remove(builder, "LD_LIBRARY_PATH");
            Process started = TrackedProcessLauncher.start(builder);
            started.getOutputStream().close();
            process = started;
            if (closed.get()) {
                ProcessTreeTerminator.terminate(started, 500L);
                return;
            }
            Thread monitorThread = new Thread(() -> monitor(started), "Mobox-X11-Monitor");
            monitorThread.start();
        } catch (Exception error) {
            fail("Cannot launch embedded X11: " + useful(error));
        }
    }

    private void monitor(Process watched) {
        try {
            int code = watched.waitFor();
            if (!closed.get()) {
                main.post(() -> listener.onServerExit(code, logFile.getAbsolutePath()));
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }

    private final class ServerReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (closed.get() || !ACTION.equals(intent.getAction())) return;
            Bundle extras = intent.getExtras();
            if (extras == null || !id.equals(extras.getString("session"))
                    || !token.equals(extras.getString("token"))) return;
            Bundle safeCopy = new Bundle(extras);
            worker.execute(() -> handleServerEvent(safeCopy));
        }
    }

    private void handleServerEvent(Bundle extras) {
        if (closed.get()) return;
        try {
            String phase = extras.getString("phase", "");
            IBinder binder = extras.getBinder("server");
            if (binder == null) throw new IllegalStateException("X11 server did not provide its owner Binder");
            IX11Server remote = IX11Server.Stub.asInterface(binder);
            if ("attach".equals(phase)) {
                if (server != null && server.asBinder().equals(binder)) return;
                remote.retain(owner);
                server = remote;
                return;
            }
            if (!"ready".equals(phase)) return;
            if (server == null || !server.asBinder().equals(binder)) {
                throw new SecurityException("X11 ready notification has no matching owner Binder");
            }
            String number = extras.getString("display", "");
            if (!number.matches("[0-9]{1,5}") || Integer.parseInt(number) > 65535) {
                throw new IllegalStateException("X11 server returned an invalid display number");
            }
            ParcelFileDescriptor connection = remote.openConnection();
            X11Session created = new X11Session(renderer, command -> main.post(command),
                    new X11Session.Listener() {
                        @Override public void onFrame(X11Session.Output output, int width, int height, boolean available) { }
                        @Override public void onDisconnected() {
                            if (!closed.get()) main.post(() -> fail("Embedded X11 connection was disconnected"));
                        }
                    });
            created.connect(connection);
            X11Session.Output screen = created.openOutput(0);
            session = created;
            output = screen;
            displayNumber = number;
            Surface currentSurface = surface;
            if (currentSurface != null && currentSurface.isValid()) {
                screen.setSurface(currentSurface, Math.max(1, surfaceWidth), Math.max(1, surfaceHeight));
            }
            main.post(() -> {
                if (!closed.get()) listener.onReady(new DisplayInfo(directory, authority, displayNumber));
            });
        } catch (Exception error) {
            fail("Embedded X11 initialization failed: " + useful(error));
        }
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        surface = holder.getSurface();
    }

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        surface = holder.getSurface();
        surfaceWidth = width;
        surfaceHeight = height;
        X11Session.Output current = output;
        if (current != null && surface != null && surface.isValid()) current.setSurface(surface, width, height);
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        surface = null;
        X11Session.Output current = output;
        if (current != null) current.setSurface(null, 0, 0);
    }

    void touch(float x, float y, int pointerId, int phase, float pressure) {
        X11Session.Output current = output;
        if (current == null) return;
        float nx = surfaceWidth <= 0 ? 0 : Math.max(0f, Math.min(1f, x / surfaceWidth));
        float ny = surfaceHeight <= 0 ? 0 : Math.max(0f, Math.min(1f, y / surfaceHeight));
        io.github.mekhontsev.magicdesk.hosted.HostedTouchPhase touchPhase =
                phase == 0 ? io.github.mekhontsev.magicdesk.hosted.HostedTouchPhase.BEGIN
                : phase == 1 ? io.github.mekhontsev.magicdesk.hosted.HostedTouchPhase.UPDATE
                : io.github.mekhontsev.magicdesk.hosted.HostedTouchPhase.END;
        current.touch(Math.max(0, Math.min(31, pointerId)), touchPhase, nx, ny,
                Math.max(0f, Math.min(1f, pressure)));
    }

    void key(int androidKeyCode, int scanCode, boolean down) {
        X11Session.Output current = output;
        if (current != null) current.key(Math.max(0, androidKeyCode), Math.max(0, scanCode), down);
    }

    void focus() {
        X11Session.Output current = output;
        if (current != null) current.focus();
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        view.getHolder().removeCallback(this);
        if (receiverRegistered) {
            try { activity.unregisterReceiver(receiver); } catch (IllegalArgumentException ignored) { }
            receiverRegistered = false;
        }
        IX11Server remote = server;
        if (remote != null) {
            try { remote.stop(); } catch (RemoteException ignored) { }
        }
        X11Session current = session;
        if (current != null) current.close();
        Process running = process;
        ProcessTreeTerminator.terminate(running, 1000L);
        worker.shutdownNow();
        deleteTree(directory);
    }

    private void fail(String message) {
        if (closed.get()) return;
        main.post(() -> { if (!closed.get()) listener.onError(message); });
    }

    private static void writeAuthority(File target) throws IOException {
        byte[] cookie = new byte[16];
        new SecureRandom().nextBytes(cookie);
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(target, false))) {
            out.writeShort(0xffff);
            out.writeShort(0);
            out.writeShort(0);
            byte[] protocol = "MIT-MAGIC-COOKIE-1".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            out.writeShort(protocol.length);
            out.write(protocol);
            out.writeShort(cookie.length);
            out.write(cookie);
            out.flush();
        }
    }

    private static String randomToken(int count) {
        byte[] bytes = new byte[count];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static void deleteTree(File path) {
        if (!path.exists()) return;
        File[] children = path.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        // The file owner is this process; cleanup failure is non-fatal during teardown.
        //noinspection ResultOfMethodCallIgnored
        path.delete();
    }

    private static String useful(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    private static final class MapEnvironment {
        static void put(ProcessBuilder builder, String key, String value) { builder.environment().put(key, value); }
        static void remove(ProcessBuilder builder, String key) { builder.environment().remove(key); }
    }

    private static final class X11ServerAction {
        static final String ACTION = "io.github.mekhontsev.magicdesk.x11.SERVER_READY";
    }
}
