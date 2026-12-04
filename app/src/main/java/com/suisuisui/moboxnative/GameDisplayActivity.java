package com.suisuisui.moboxnative;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Experimental direct-game screen backed by the embedded X11 server. */
public final class GameDisplayActivity extends Activity {
    static final String EXTRA_CONTAINER_ID = "mobox.container.id";
    static final String EXTRA_GAME_PATH = "mobox.game.path";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r ->
            new Thread(r, "Mobox-Game-Launch"));
    private TextView status;
    private SurfaceView surface;
    private LinearLayout touchControls;
    private final Set<Integer> virtualKeysDown = new HashSet<>();
    private final Set<Integer> gamepadAxisKeysDown = new HashSet<>();
    private final Map<Integer, Integer> physicalKeysDown = new HashMap<>();
    private EmbeddedX11Display display;
    private final Object processLock = new Object();
    private volatile Process gameProcess;
    private volatile MoboxAudioSession audioSession;
    private File gameLog;
    private ContainerConfig container;
    private File executable;
    private boolean launchStarted;
    private volatile boolean closing;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xFF080D16);
        getWindow().setNavigationBarColor(0xFF080D16);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF080D16);
        status = new TextView(this);
        status.setTextColor(0xFFEAF1FF);
        status.setTextSize(12);
        status.setPadding(16, 10, 16, 10);
        status.setText("Preparing Windows game session…");
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout gameFrame = new FrameLayout(this);
        surface = new SurfaceView(this);
        surface.setFocusable(true);
        surface.setFocusableInTouchMode(true);
        gameFrame.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        surface.setOnTouchListener(this::onGameTouch);
        touchControls = buildTouchControls(gameFrame);
        boolean showTouchControls = getSharedPreferences("mobox.native", MODE_PRIVATE)
                .getBoolean("show_touch_controls", true);
        touchControls.setVisibility(showTouchControls ? View.VISIBLE : View.GONE);
        root.addView(gameFrame, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        String containerId = getIntent().getStringExtra(EXTRA_CONTAINER_ID);
        String relativePath = getIntent().getStringExtra(EXTRA_GAME_PATH);
        if (containerId == null || relativePath == null || !safeRelativeGamePath(relativePath)) {
            failAndClose("Invalid container or game path.");
            return;
        }

        worker.execute(() -> {
            try {
                ContainerConfig selected = ContainerManager.open(this, containerId);
                // Older app builds could leave a non-empty but incompatible runtime ID.
                // Re-link the container to the installed, verified composite Wine 11 runtime.
                if (!RuntimeBundle.RUNTIME_ID.equals(selected.runtimeId)) {
                    selected = ContainerManager.assignFullRuntime(this, selected);
                }
                File rootDirectory = new File(new File(getFilesDir(), "containers"), selected.id)
                        .getCanonicalFile();
                File selectedGame = new File(rootDirectory, relativePath).getCanonicalFile();
                if (!selectedGame.toPath().startsWith(rootDirectory.toPath()) || !selectedGame.isFile()) {
                    throw new SecurityException("The selected game is outside this container or no longer exists.");
                }
                WindowsGameLauncher.validateLaunch(this, selected, selectedGame);
                File logs = new File(rootDirectory, "logs");
                if (!logs.isDirectory() && !logs.mkdirs()) {
                    throw new IllegalStateException("Cannot create game log directory.");
                }
                EmbeddedKeyboardData.ensure(this);
                ContainerConfig launchConfig = selected;
                main.post(() -> prepareDisplay(launchConfig, selectedGame, logs));
            } catch (Exception error) {
                main.post(() -> failAndClose(useful(error)));
            }
        });
    }

    private void prepareDisplay(ContainerConfig selected, File selectedGame, File logs) {
        if (isFinishing() || closing) return;
        container = selected;
        executable = selectedGame;
        try {
            display = new EmbeddedX11Display(this, surface, main, new EmbeddedX11Display.Listener() {
                @Override public void onReady(EmbeddedX11Display.DisplayInfo info) {
                    status.setText("Embedded X11 is ready. Starting Wine 11…\\nDirect3D translation and game audio are not validated.");
                    surface.requestFocus();
                    EmbeddedX11Display current = display;
                    if (current != null) current.focus();
                    launchGame(info);
                }

                @Override public void onError(String message) {
                    failAndClose(message);
                }

                @Override public void onServerExit(int exitCode, String logPath) {
                    if (!closing && !isFinishing()) {
                        releaseVirtualKeys();
                        Process running = gameProcess;
                        if (running != null && running.isAlive()) {
                            Thread stopper = new Thread(() -> {
                                ProcessTreeTerminator.terminate(running, 1000L);
                                synchronized (processLock) {
                                    if (gameProcess == running) gameProcess = null;
                                }
                            }, "Mobox-Game-Process-Stop");
                            stopper.setDaemon(true);
                            stopper.start();
                        }
                        status.setText("X11 server exited (" + exitCode + "). Log: " + logPath);
                    }
                }
            }, logs, selected.width, selected.height, selected.graphicsBackend);
            display.start();
            status.setText("Starting embedded X11 display…");
        } catch (Exception error) {
            failAndClose("Cannot prepare embedded X11 display: " + useful(error));
        }
    }

    private void launchGame(EmbeddedX11Display.DisplayInfo info) {
        if (launchStarted || closing) return;
        launchStarted = true;
        worker.execute(() -> {
            try {
                MoboxAudioSession audio = null;
                try {
                    audio = MoboxAudioSession.start(this);
                    audioSession = audio;
                    main.post(() -> {
                        if (!closing) status.setText("PipeWire/AAudio session ready. Starting Wine 11…");
                    });
                } catch (Exception audioError) {
                    main.post(() -> {
                        if (!closing) status.setText("Audio unavailable; continuing without audio. "
                                + useful(audioError));
                    });
                }
                WindowsGameLauncher.LaunchResult result =
                        WindowsGameLauncher.launch(this, container, executable, info,
                                audio == null ? null : audio.sessionInfo());
                synchronized (processLock) {
                    if (closing) {
                        ProcessTreeTerminator.terminate(result.process, 1000L);
                        return;
                    }
                    gameProcess = result.process;
                }
                gameLog = result.logFile;
                main.post(() -> {
                    if (!closing) status.setText("Wine process started. Game display is experimental.\nLog: "
                            + gameLog.getAbsolutePath());
                });
                int exit = result.process.waitFor();
                closeAudioSession();
                main.post(() -> {
                    if (!closing) status.setText("Windows process ended (exit " + exit + ").\nLog: "
                            + result.logFile.getAbsolutePath());
                });
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception error) {
                closeAudioSession();
                main.post(() -> failAndClose("Game launch failed: " + useful(error)));
            }
        });
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private LinearLayout buildTouchControls(FrameLayout parent) {
        LinearLayout overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.HORIZONTAL);
        overlay.setGravity(Gravity.BOTTOM | Gravity.CENTER_VERTICAL);
        overlay.setPadding(dp(8), dp(8), dp(8), dp(8));
        overlay.setAlpha(0.82f);

        LinearLayout dpad = new LinearLayout(this);
        dpad.setOrientation(LinearLayout.VERTICAL);
        dpad.setGravity(Gravity.CENTER);
        dpad.addView(keyButton("▲", KeyEvent.KEYCODE_W));
        LinearLayout middle = new LinearLayout(this);
        middle.setOrientation(LinearLayout.HORIZONTAL);
        middle.addView(keyButton("◀", KeyEvent.KEYCODE_A));
        middle.addView(keyButton("▶", KeyEvent.KEYCODE_D));
        dpad.addView(middle);
        dpad.addView(keyButton("▼", KeyEvent.KEYCODE_S));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setGravity(Gravity.CENTER);
        LinearLayout actionTop = new LinearLayout(this);
        actionTop.addView(keyButton("E", KeyEvent.KEYCODE_E));
        actionTop.addView(keyButton("Q", KeyEvent.KEYCODE_Q));
        actions.addView(actionTop);
        LinearLayout actionMiddle = new LinearLayout(this);
        actionMiddle.addView(keyButton("SPACE", KeyEvent.KEYCODE_SPACE));
        actionMiddle.addView(keyButton("SHIFT", KeyEvent.KEYCODE_SHIFT_LEFT));
        actions.addView(actionMiddle);
        LinearLayout actionBottom = new LinearLayout(this);
        actionBottom.addView(keyButton("CTRL", KeyEvent.KEYCODE_CTRL_LEFT));
        actionBottom.addView(keyButton("TAB", KeyEvent.KEYCODE_TAB));
        actions.addView(actionBottom);

        overlay.addView(dpad, new LinearLayout.LayoutParams(-2, -2, 1f));
        overlay.addView(actions, new LinearLayout.LayoutParams(-2, -2, 1f));
        FrameLayout.LayoutParams overlayParams = new FrameLayout.LayoutParams(
                -1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        parent.addView(overlay, overlayParams);

        TextView toggle = new TextView(this);
        toggle.setText("Hide controls");
        toggle.setTextColor(0xFFFFFFFF);
        toggle.setTextSize(11);
        toggle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        toggle.setGravity(Gravity.CENTER);
        toggle.setPadding(dp(10), dp(7), dp(10), dp(7));
        toggle.setBackground(touchButtonBackground());
        FrameLayout.LayoutParams toggleParams = new FrameLayout.LayoutParams(
                -2, -2, Gravity.TOP | Gravity.END);
        toggleParams.setMargins(0, dp(8), dp(8), 0);
        parent.addView(toggle, toggleParams);
        toggle.setOnClickListener(v -> {
            boolean show = overlay.getVisibility() != View.VISIBLE;
            overlay.setVisibility(show ? View.VISIBLE : View.GONE);
            toggle.setText(show ? "Hide controls" : "Show controls");
        });
        return overlay;
    }

    private TextView keyButton(String label, int keyCode) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextColor(0xFFFFFFFF);
        button.setTextSize(label.length() > 2 ? 10 : 16);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(dp(47));
        button.setMinHeight(dp(47));
        button.setPadding(dp(5), dp(5), dp(5), dp(5));
        button.setBackground(touchButtonBackground());
        button.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    sendVirtualKey(keyCode, true);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    sendVirtualKey(keyCode, false);
                    return true;
                default:
                    return true;
            }
        });
        return button;
    }

    private GradientDrawable touchButtonBackground() {
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xAA1B2940);
        background.setCornerRadius(dp(12));
        background.setStroke(dp(1), 0xFF75BFFF);
        return background;
    }

    private void sendVirtualKey(int keyCode, boolean down) {
        EmbeddedX11Display current = display;
        if (current == null) return;
        if (down) {
            if (virtualKeysDown.add(keyCode)) current.key(keyCode, 0, true);
        } else if (virtualKeysDown.remove(keyCode)) {
            current.key(keyCode, 0, false);
        }
    }

    private void closeAudioSession() {
        MoboxAudioSession current = audioSession;
        audioSession = null;
        if (current != null) current.close();
    }

    private void releaseVirtualKeys() {
        EmbeddedX11Display current = display;
        if (current != null) {
            for (int keyCode : new HashSet<>(virtualKeysDown)) current.key(keyCode, 0, false);
        }
        virtualKeysDown.clear();
        gamepadAxisKeysDown.clear();
        if (current != null) {
            for (Map.Entry<Integer, Integer> entry : new HashMap<>(physicalKeysDown).entrySet()) {
                current.key(entry.getKey(), entry.getValue(), false);
            }
        }
        physicalKeysDown.clear();
    }

    private boolean onGameTouch(View view, MotionEvent event) {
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

    private static boolean isGamepadSource(int source) {
        return (source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    private float centeredAxis(MotionEvent event, int axis) {
        InputDevice device = event.getDevice();
        if (device == null) return 0f;
        InputDevice.MotionRange range = device.getMotionRange(axis, event.getSource());
        if (range == null) range = device.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK);
        if (range == null) return 0f;
        float value = event.getAxisValue(axis);
        float deadZone = Math.max(0.25f, range.getFlat());
        return Math.abs(value) < deadZone ? 0f : value;
    }

    private void updateGamepadAxisKeys(Set<Integer> next) {
        for (int key : new HashSet<>(gamepadAxisKeysDown)) {
            if (!next.contains(key)) sendVirtualKey(key, false);
        }
        for (int key : next) {
            if (!gamepadAxisKeysDown.contains(key)) sendVirtualKey(key, true);
        }
        gamepadAxisKeysDown.clear();
        gamepadAxisKeysDown.addAll(next);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (display != null && isGamepadSource(event.getSource())
                && event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            Set<Integer> next = GamepadKeyMapper.axisKeys(
                    centeredAxis(event, MotionEvent.AXIS_X),
                    centeredAxis(event, MotionEvent.AXIS_Y),
                    centeredAxis(event, MotionEvent.AXIS_HAT_X),
                    centeredAxis(event, MotionEvent.AXIS_HAT_Y), 0.25f);
            updateGamepadAxisKeys(next);
            return true;
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        EmbeddedX11Display current = display;
        if (current != null && event.getKeyCode() != KeyEvent.KEYCODE_BACK) {
            if (isGamepadSource(event.getSource())) {
                int mapped = GamepadKeyMapper.keyForButton(event.getKeyCode());
                if (mapped != KeyEvent.KEYCODE_UNKNOWN) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) sendVirtualKey(mapped, true);
                    else if (event.getAction() == KeyEvent.ACTION_UP) sendVirtualKey(mapped, false);
                    return true;
                }
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                physicalKeysDown.put(event.getKeyCode(), event.getScanCode());
                current.key(event.getKeyCode(), event.getScanCode(), true);
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                Integer originalScanCode = physicalKeysDown.remove(event.getKeyCode());
                current.key(event.getKeyCode(),
                        originalScanCode == null ? event.getScanCode() : originalScanCode, false);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private static boolean safeRelativeGamePath(String path) {
        if (path.isEmpty() || path.startsWith("/") || path.indexOf('\\') >= 0
                || path.indexOf('\0') >= 0 || path.contains(":")) return false;
        for (String part : path.split("/")) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) return false;
        }
        return path.toLowerCase(java.util.Locale.ROOT).endsWith(".exe");
    }

    private void failAndClose(String message) {
        if (isFinishing() || closing) return;
        status.setText(message);
        new AlertDialog.Builder(this)
                .setTitle("Mobox Native — Game session")
                .setMessage(message)
                .setPositiveButton("Close", (dialog, which) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    @Override protected void onPause() {
        releaseVirtualKeys();
        MoboxAudioSession audio = audioSession;
        if (audio != null) audio.pause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        MoboxAudioSession audio = audioSession;
        if (audio != null) audio.resume();
    }

    @Override protected void onDestroy() {
        Process running;
        synchronized (processLock) {
            closing = true;
            running = gameProcess;
            gameProcess = null;
        }
        releaseVirtualKeys();
        EmbeddedX11Display current = display;
        if (running != null || current != null) {
            Thread cleanup = new Thread(() -> {
                ProcessTreeTerminator.terminate(running, 1500L);
                closeAudioSession();
                if (current != null) current.close();
            }, "Mobox-Game-Session-Shutdown");
            cleanup.setDaemon(true);
            cleanup.start();
        }
        worker.shutdownNow();
        super.onDestroy();
    }

    private static String useful(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }
}
