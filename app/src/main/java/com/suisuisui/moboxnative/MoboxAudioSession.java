package com.suisuisui.moboxnative;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;

import io.github.mekhontsev.magicdesk.audio.AudioEngine;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * App-UID PipeWire/AAudio host for the Linux guest.
 * Guest clients connect through filesystem Unix sockets bind-mounted into PRoot.
 */
final class MoboxAudioSession implements AutoCloseable {
    static final String GUEST_RUNTIME = "/tmp/mobox-audio";

    static final class SessionInfo {
        final File directory;
        final String ownerId;
        SessionInfo(File directory, String ownerId) {
            this.directory = directory;
            this.ownerId = ownerId;
        }
    }

    private final File directory;
    private final String ownerId;
    private final ParcelFileDescriptor pipeWireServer;
    private final ParcelFileDescriptor pulseServer;
    private final AudioEngine engine;
    private final AudioManager audioManager;
    private final AudioFocusRequest focusRequest;
    private final HandlerThread controlThread;
    private final Handler control;
    private final ExecutorService acceptors = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "Mobox-Audio-Acceptor");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile boolean paused;
    private boolean focusRequested;
    private boolean focusHeld;
    private boolean interrupted;
    private boolean ducked;
    private boolean outputFailed;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            updateAudio();
            if (!closed.get()) control.postDelayed(this, 250L);
        }
    };

    private MoboxAudioSession(File directory, String ownerId,
                              ParcelFileDescriptor pipeWireServer, ParcelFileDescriptor pulseServer,
                              AudioEngine engine, AudioManager audioManager,
                              AudioFocusRequest focusRequest,
                              HandlerThread controlThread, Handler control) {
        this.directory = directory;
        this.ownerId = ownerId;
        this.pipeWireServer = pipeWireServer;
        this.pulseServer = pulseServer;
        this.engine = engine;
        this.audioManager = audioManager;
        this.focusRequest = focusRequest;
        this.controlThread = controlThread;
        this.control = control;
    }

    static MoboxAudioSession start(Context context) throws Exception {
        File root = new File(context.getFilesDir(), "audio");
        if (!root.isDirectory() && !root.mkdirs()) {
            throw new IOException("Cannot create private audio runtime directory");
        }
        File directory = new File(root, "session-" + UUID.randomUUID());
        if (!directory.mkdir()) throw new IOException("Cannot create audio session directory");
        Os.chmod(directory.getAbsolutePath(), 0700);

        ParcelFileDescriptor pipeWire = null;
        ParcelFileDescriptor pulse = null;
        AudioEngine engine = null;
        HandlerThread controlThread = null;
        try {
            copyConfiguration(context, directory);
            String pipeWirePath = new File(directory, "pipewire-0").getAbsolutePath();
            String pulsePath = new File(directory, "pulse-native").getAbsolutePath();
            if (pipeWirePath.length() >= 104 || pulsePath.length() >= 104) {
                throw new IOException("Audio Unix socket path is too long");
            }

            pipeWire = createServerSocket(pipeWirePath);
            pulse = createServerSocket(pulsePath);
            engine = new AudioEngine(directory.getAbsolutePath(),
                    context.getApplicationInfo().nativeLibraryDir);

            AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (manager == null) throw new IOException("Android AudioManager is unavailable");
            controlThread = new HandlerThread("Mobox-Audio-Control");
            controlThread.start();
            Handler handler = new Handler(controlThread.getLooper());
            final MoboxAudioSession[] holder = new MoboxAudioSession[1];
            AudioAttributes attributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();
            AudioFocusRequest request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener(change -> {
                        MoboxAudioSession session = holder[0];
                        if (session != null) session.onFocusChange(change);
                    }, handler)
                    .build();

            MoboxAudioSession session = new MoboxAudioSession(directory,
                    "mobox-" + UUID.randomUUID(), pipeWire, pulse, engine, manager, request,
                    controlThread, handler);
            holder[0] = session;
            ParcelFileDescriptor pipeWireSocket = pipeWire;
            ParcelFileDescriptor pulseSocket = pulse;
            session.acceptors.execute(() -> session.acceptLoop(pipeWireSocket, 0));
            session.acceptors.execute(() -> session.acceptLoop(pulseSocket, 1));
            handler.post(session.poll);
            return session;
        } catch (Exception error) {
            if (engine != null) {
                try { engine.close(); } catch (Exception ignored) { }
            }
            closeQuietly(pipeWire);
            closeQuietly(pulse);
            if (controlThread != null) controlThread.quitSafely();
            deleteTree(directory);
            throw error;
        }
    }

    SessionInfo sessionInfo() {
        return new SessionInfo(directory, ownerId);
    }

    void pause() {
        if (closed.get()) return;
        paused = true;
        control.post(this::updateAudio);
    }

    void resume() {
        if (closed.get()) return;
        paused = false;
        interrupted = false;
        control.post(this::updateAudio);
    }

    private void onFocusChange(int change) {
        if (closed.get()) return;
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            focusHeld = true;
            interrupted = false;
            ducked = false;
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            ducked = true;
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            focusHeld = false;
        } else if (change == AudioManager.AUDIOFOCUS_LOSS) {
            focusHeld = false;
            focusRequested = false;
            interrupted = true;
        }
        updateAudio();
    }

    private void updateAudio() {
        if (closed.get()) return;
        long[] state;
        try {
            state = engine.snapshot();
        } catch (RuntimeException error) {
            android.util.Log.w("MoboxAudio", "PipeWire status is unavailable", error);
            return;
        }
        boolean active = state.length > 0 && state[0] != 0;
        if (state.length > 1 && state[1] != 0) {
            outputFailed = true;
            android.util.Log.w("MoboxAudio", "AAudio output error: " + state[1]);
        }
        if (!active || paused) {
            if (focusRequested) audioManager.abandonAudioFocusRequest(focusRequest);
            focusRequested = false;
            focusHeld = false;
            interrupted = false;
            ducked = false;
            outputFailed = false;
            engine.playback(false, false);
            return;
        }
        if (!focusRequested && !interrupted) {
            int result = audioManager.requestAudioFocus(focusRequest);
            focusRequested = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                    || result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED;
            focusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            interrupted = !focusRequested;
        }
        engine.playback(focusHeld && !outputFailed, ducked);
    }

    private void acceptLoop(ParcelFileDescriptor server, int protocol) {
        while (!closed.get()) {
            ParcelFileDescriptor accepted = null;
            try {
                int acceptedFd = NativeEngine.acceptUnixSocket(server.getFd());
                if (acceptedFd < 0) {
                    int errno = -acceptedFd;
                    if (closed.get() || errno == OsConstants.EBADF || errno == OsConstants.EINVAL) return;
                    if (errno == OsConstants.EINTR || errno == OsConstants.EAGAIN) continue;
                    android.util.Log.w("MoboxAudio", "Audio socket accept failed, errno=" + errno);
                    return;
                }
                accepted = ParcelFileDescriptor.adoptFd(acceptedFd);
                int detached = accepted.detachFd();
                accepted = null;
                // AudioEngine owns and closes the detached descriptor for both success and failure.
                engine.accept(protocol, detached, ownerId);
            } catch (Exception error) {
                closeQuietly(accepted);
                if (closed.get()) return;
                android.util.Log.w("MoboxAudio", "Guest audio connection rejected", error);
            }
        }
    }

    private static ParcelFileDescriptor createServerSocket(String path) throws Exception {
        int descriptor = NativeEngine.createUnixServerSocket(path);
        if (descriptor < 0) {
            throw new IOException("Cannot create audio Unix socket; errno=" + (-descriptor));
        }
        return ParcelFileDescriptor.adoptFd(descriptor);
    }

    private static void copyConfiguration(Context context, File directory) throws IOException {
        File config = new File(directory, "pipewire.conf");
        try (InputStream input = context.getAssets().open("audio/pipewire.conf");
             FileOutputStream output = new FileOutputStream(config, false)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            output.getFD().sync();
        }
        try {
            Os.chmod(config.getAbsolutePath(), 0600);
        } catch (android.system.ErrnoException error) {
            throw new IOException("Cannot secure PipeWire configuration", error);
        }
    }

    private static void closeQuietly(ParcelFileDescriptor descriptor) {
        if (descriptor == null) return;
        try { descriptor.close(); } catch (Exception ignored) { }
    }

    private static void shutdownSocket(ParcelFileDescriptor descriptor) {
        if (descriptor == null) return;
        try { Os.shutdown(descriptor.getFileDescriptor(), OsConstants.SHUT_RDWR); }
        catch (Exception ignored) { }
        closeQuietly(descriptor);
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        shutdownSocket(pipeWireServer);
        shutdownSocket(pulseServer);
        acceptors.shutdownNow();
        try {
            if (!acceptors.awaitTermination(2, TimeUnit.SECONDS)) {
                android.util.Log.w("MoboxAudio", "Audio acceptors did not stop within the cleanup window");
            }
        } catch (InterruptedException interruptedError) {
            Thread.currentThread().interrupt();
        }
        control.removeCallbacksAndMessages(null);
        control.post(() -> {
            if (focusRequested) audioManager.abandonAudioFocusRequest(focusRequest);
            focusRequested = false;
            focusHeld = false;
            try { engine.revoke(ownerId); } catch (Exception ignored) { }
            try { engine.close(); } catch (Exception ignored) { }
        });
        controlThread.quitSafely();
        try { controlThread.join(1500L); }
        catch (InterruptedException interruptedError) { Thread.currentThread().interrupt(); }
        deleteTree(directory);
    }
}
