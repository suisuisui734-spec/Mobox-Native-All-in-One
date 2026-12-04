package com.suisuisui.moboxnative;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Wine Explorer virtual desktop hosted in the embedded X11 session. */
public final class DesktopModeActivity extends Activity {
    static final String EXTRA_CONTAINER_ID = "mobox.container.id";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r ->
            new Thread(r, "Mobox-Desktop-Launch"));
    private final AtomicBoolean closing = new AtomicBoolean();
    private TextView status;
    private LinearLayout keyboardPanel;
    private SurfaceView surface;
    private EmbeddedX11Display display;
    private volatile Process desktopProcess;
    private volatile MoboxAudioSession audioSession;
    private ContainerConfig container;
    private File desktopLog;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xFF080D16);
        getWindow().setNavigationBarColor(0xFF080D16);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF080D16);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(6), dp(8), dp(6));

        TextView heading = new TextView(this);
        heading.setText("Mobox Desktop  •  Wine 11");
        heading.setTextColor(0xFFEAF1FF);
        heading.setTextSize(14);
        heading.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1f));

        Button keyboard = new Button(this);
        keyboard.setText("KEYBOARD");
        keyboard.setOnClickListener(v -> {
            if (keyboardPanel != null) {
                keyboardPanel.setVisibility(keyboardPanel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            }
        });
        header.addView(keyboard, new LinearLayout.LayoutParams(-2, -2));

        Button exit = new Button(this);
        exit.setText("EXIT");
        exit.setOnClickListener(v -> finish());
        header.addView(exit, new LinearLayout.LayoutParams(-2, -2));
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        status = new TextView(this);
        status.setTextColor(0xFFB8C7DE);
        status.setTextSize(11);
        status.setPadding(dp(12), dp(5), dp(12), dp(5));
        status.setText("Preparing Wine desktop session…");
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout desktopFrame = new FrameLayout(this);
        surface = new SurfaceView(this);
        surface.setFocusable(true);
        surface.setFocusableInTouchMode(true);
        surface.setOnTouchListener(this::onDesktopTouch);
        desktopFrame.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        root.addView(desktopFrame, new LinearLayout.LayoutParams(-1, 0, 1f));
        keyboardPanel = createKeyboardPanel();
        keyboardPanel.setVisibility(View.GONE);
        root.addView(keyboardPanel, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);

        String containerId = getIntent().getStringExtra(EXTRA_CONTAINER_ID);
        if (containerId == null || !containerId.matches("[a-f0-9-]{36}")) {
            fail("Invalid container ID.");
            return;
        }

        worker.execute(() -> {
            try {
                ContainerConfig selected = ContainerManager.open(this, containerId);
                if (!RuntimeBundle.RUNTIME_ID.equals(selected.runtimeId)) {
                    selected = ContainerManager.assignFullRuntime(this, selected);
                }
                if (RuntimeBundle.find(this) == null) {
                    throw new IllegalStateException("The verified Wine 11 runtime is not installed.");
                }
                if (!WinePrefixManager.STATE_READY.equals(WinePrefixManager.getState(this, selected))) {
                    main.post(() -> status.setText("Initializing Wine 11 prefix…"));
                    WinePrefixManager.initialize(this, selected);
                }
                if (!WinePrefixManager.STATE_READY.equals(WinePrefixManager.getState(this, selected))) {
                    throw new IllegalStateException("Wine prefix initialization did not complete.");
                }
                File containerRoot = new File(new File(getFilesDir(), "containers"), selected.id)
                        .getCanonicalFile();
                File logs = new File(containerRoot, "logs");
                if (!logs.isDirectory() && !logs.mkdirs()) {
                    throw new IllegalStateException("Cannot create the container log directory.");
                }
                EmbeddedKeyboardData.ensure(this);
                ContainerConfig readyConfig = selected;
                main.post(() -> prepareDesktop(readyConfig, logs));
            } catch (Exception error) {
                main.post(() -> fail(useful(error)));
            }
        });
    }

    private void prepareDesktop(ContainerConfig selected, File logs) {
        if (closing.get() || isFinishing()) return;
        container = selected;
        desktopLog = new File(logs, "wine-desktop-" + System.currentTimeMillis() + ".log");
        try {
            display = new EmbeddedX11Display(this, surface, main, new EmbeddedX11Display.Listener() {
                @Override public void onReady(EmbeddedX11Display.DisplayInfo info) {
                    if (closing.get()) return;
                    status.setText("X11 ready. Starting Wine Explorer desktop…");
                    surface.requestFocus();
                    EmbeddedX11Display current = display;
                    if (current != null) current.focus();
                    launchDesktop(info);
                }

                @Override public void onError(String message) {
                    fail("Desktop display failed: " + message);
                }

                @Override public void onServerExit(int exitCode, String logPath) {
                    if (!closing.get()) {
                        Process running = desktopProcess;
                        if (running != null && running.isAlive()) {
                            ProcessTreeTerminator.terminate(running, 1000L);
                        }
                        status.setText("X11 server exited (" + exitCode + "). Log: " + logPath);
                    }
                }
            }, logs, selected.width, selected.height, selected.graphicsBackend);
            display.start();
            status.setText("Starting embedded X11 display…");
        } catch (Exception error) {
            fail("Cannot prepare Desktop Mode: " + useful(error));
        }
    }

    private void launchDesktop(EmbeddedX11Display.DisplayInfo info) {
        if (closing.get()) return;
        worker.execute(() -> {
            try {
                MoboxAudioSession audio = null;
                try {
                    audio = MoboxAudioSession.start(this);
                    audioSession = audio;
                } catch (Exception audioError) {
                    main.post(() -> {
                        if (!closing.get()) status.setText("Audio unavailable; desktop will continue without audio. "
                                + useful(audioError));
                    });
                }
                List<String> args = WineDesktopMode.buildArguments(container.width, container.height);
                Process started = WineProcessSupervisor.startWineCommand(
                        this, container, args, desktopLog, info,
                        audio == null ? null : audio.sessionInfo());
                if (closing.get()) {
                    ProcessTreeTerminator.terminate(started, 1000L);
                    closeAudioSession();
                    return;
                }
                desktopProcess = started;
                main.post(() -> {
                    if (!closing.get()) {
                        status.setText("Wine Explorer desktop is running. Use the Start button inside the desktop. "
                                + "Log: " + desktopLog.getAbsolutePath());
                    }
                });
                int exit = started.waitFor();
                closeAudioSession();
                main.post(() -> {
                    if (!closing.get()) {
                        status.setText("Wine desktop process ended (exit " + exit + "). "
                                + "Log: " + desktopLog.getAbsolutePath());
                    }
                });
            } catch (InterruptedException interrupted) {
                closeAudioSession();
                Thread.currentThread().interrupt();
            } catch (Exception error) {
                closeAudioSession();
                main.post(() -> fail("Cannot start Wine Explorer desktop: " + useful(error)));
            }
        });
    }

    private boolean onDesktopTouch(View view, MotionEvent event) {
        EmbeddedX11Display current = display;
        if (current == null) return false;
        int action = event.getActionMasked();
        int index = event.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                current.touch(event.getX(index), event.getY(index), event.getPointerId(index),
                        0, event.getPressure(index));
                return true;
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < event.getPointerCount(); i++) {
                    current.touch(event.getX(i), event.getY(i), event.getPointerId(i),
                            1, event.getPressure(i));
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                current.touch(event.getX(index), event.getY(index), event.getPointerId(index),
                        2, event.getPressure(index));
                return true;
            case MotionEvent.ACTION_CANCEL:
                for (int i = 0; i < event.getPointerCount(); i++) {
                    current.touch(event.getX(i), event.getY(i), event.getPointerId(i), 2, 0f);
                }
                return true;
            default:
                return false;
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        EmbeddedX11Display current = display;
        if (current != null && event.getKeyCode() != KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                current.key(event.getKeyCode(), event.getScanCode(), true);
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                current.key(event.getKeyCode(), event.getScanCode(), false);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void closeAudioSession() {
        MoboxAudioSession current = audioSession;
        audioSession = null;
        if (current != null) current.close();
    }

    @Override protected void onPause() {
        MoboxAudioSession current = audioSession;
        if (current != null) current.pause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        MoboxAudioSession current = audioSession;
        if (current != null) current.resume();
    }

    private LinearLayout createKeyboardPanel() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(6), dp(5), dp(6), dp(5));
        addVirtualKey(row, "ESC", KeyEvent.KEYCODE_ESCAPE);
        addVirtualKey(row, "TAB", KeyEvent.KEYCODE_TAB);
        addVirtualKey(row, "CTRL", KeyEvent.KEYCODE_CTRL_LEFT);
        addVirtualKey(row, "ALT", KeyEvent.KEYCODE_ALT_LEFT);
        addVirtualKey(row, "SHIFT", KeyEvent.KEYCODE_SHIFT_LEFT);
        addVirtualKey(row, "WIN", KeyEvent.KEYCODE_META_LEFT);
        addVirtualKey(row, "ENTER", KeyEvent.KEYCODE_ENTER);
        addVirtualKey(row, "BACK", KeyEvent.KEYCODE_DEL);
        addVirtualKey(row, "SPACE", KeyEvent.KEYCODE_SPACE);
        addVirtualKey(row, "←", KeyEvent.KEYCODE_DPAD_LEFT);
        addVirtualKey(row, "↑", KeyEvent.KEYCODE_DPAD_UP);
        addVirtualKey(row, "↓", KeyEvent.KEYCODE_DPAD_DOWN);
        addVirtualKey(row, "→", KeyEvent.KEYCODE_DPAD_RIGHT);
        scroll.addView(row);
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setBackgroundColor(0xFF172338);
        holder.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        return holder;
    }

    private void addVirtualKey(LinearLayout parent, String label, int keyCode) {
        Button key = new Button(this);
        key.setText(label);
        key.setTextSize(10);
        key.setMinWidth(dp(46));
        key.setMinHeight(dp(42));
        key.setPadding(dp(6), 0, dp(6), 0);
        key.setOnTouchListener((view, event) -> {
            EmbeddedX11Display current = display;
            if (current == null) return true;
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                current.key(keyCode, 0, true);
                return true;
            }
            if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                current.key(keyCode, 0, false);
                return true;
            }
            return true;
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(42));
        params.rightMargin = dp(4);
        parent.addView(key, params);
    }

    private void fail(String message) {
        if (closing.get() || isFinishing()) return;
        status.setText(message);
        new AlertDialog.Builder(this)
                .setTitle("Desktop Mode unavailable")
                .setMessage(message)
                .setPositiveButton("CLOSE", (dialog, which) -> finish())
                .show();
    }

    @Override protected void onDestroy() {
        closing.set(true);
        Process running = desktopProcess;
        desktopProcess = null;
        if (running != null) ProcessTreeTerminator.terminate(running, 1000L);
        closeAudioSession();
        EmbeddedX11Display current = display;
        display = null;
        if (current != null) current.close();
        worker.shutdownNow();
        super.onDestroy();
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private static String useful(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank()
                ? error.getClass().getSimpleName() : message;
    }
}
