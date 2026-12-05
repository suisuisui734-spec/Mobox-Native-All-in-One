package com.suisuisui.moboxnative;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int BG = 0xFF0B1220;
    private static final int SURFACE = 0xFF151F32;
    private static final int SURFACE_ALT = 0xFF1B2940;
    private static final int TEXT = 0xFFF2F6FF;
    private static final int MUTED = 0xFF9BAAC3;
    private static final int ACCENT = 0xFF55B9FF;
    private static final int BLUE = 0xFF3478F6;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LinearLayout content;
    private LinearLayout containerArea;
    private ContainerConfig pendingLaunchContainer;
    private TextView engineStatusText;
    private TextView runtimeStatusText;
    private LinearLayout navigationBar;
    private TextView toolbarTitle;
    private Button toolbarBack;
    private Button toolbarAdd;
    private int currentPage = 0;
    private String selectedContainerId;
    private int containerSettingsTab = 0;
    private EditText createNameInput;
    private Spinner createResolutionPicker;
    private Spinner createRendererPicker;
    private Spinner createPresetPicker;
    private final int[][] createResolutionValues = {{960,540},{1280,720},{1600,900},{1920,1080}};
    private final String[] createResolutionLabels = {"960 × 540", "1280 × 720", "1600 × 900", "1920 × 1080"};
    private volatile boolean runtimeSmokePassed = false;
    private volatile boolean bundledWineInstallationRunning = false;
    private String engineDiagnosticDetails = "Run the runtime test to see technical details.";
    // A game display backend must exist before GUI launches can be enabled.
    // Source integration is present; physical-device rendering remains unvalidated.
    private static final boolean GAME_DISPLAY_BACKEND_INTEGRATED = true;

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable shape(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private TextView text(String value, float size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(TEXT);
        view.setIncludeFontPadding(true);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private TextView muted(String value, float size) {
        TextView view = text(value, size, false);
        view.setTextColor(MUTED);
        return view;
    }

    private LinearLayout verticalCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(15), dp(16), dp(15));
        card.setBackground(shape(SURFACE, 20));
        return card;
    }

    private void addCard(LinearLayout parent, View card, int bottomMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(bottomMargin);
        parent.addView(card, params);
    }

    private void addGap(LinearLayout parent, int height) {
        View gap = new View(this);
        parent.addView(gap, new LinearLayout.LayoutParams(1, dp(height)));
    }

    private Button button(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(TEXT);
        b.setTextSize(13);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        b.setBackground(shape(BLUE, 14));
        b.setStateListAnimator(null);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void section(LinearLayout parent, String title, String desc) {
        LinearLayout card = verticalCard();
        card.addView(text(title, 16, true));
        TextView description = muted(desc, 12);
        description.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(5);
        card.addView(description, p);
        addCard(parent, card, 12);
    }

    private LinearLayout brandHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(LinearLayout.HORIZONTAL);

        ImageView mark = new ImageView(this);
        mark.setImageResource(com.suisuisui.moboxnative.R.drawable.ic_mobox_symbol);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(44), dp(44));
        row.addView(mark, iconParams);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = text("MOBOX NATIVE", 16, true);
        TextView subtitle = muted("PC GAME ENVIRONMENT", 9);
        subtitle.setLetterSpacing(0.12f);
        labels.addView(name);
        labels.addView(subtitle);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1f);
        labelParams.leftMargin = dp(10);
        row.addView(labels, labelParams);

        TextView abi = text("ARM64", 10, true);
        abi.setTextColor(ACCENT);
        abi.setGravity(Gravity.CENTER);
        abi.setPadding(dp(11), dp(7), dp(11), dp(7));
        abi.setBackground(shape(0x222F9DFF, 30));
        row.addView(abi);
        return row;
    }

    private LinearLayout heroCard() {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(20), dp(19), dp(20), dp(19));
        hero.setBackground(getDrawable(R.drawable.hero_cover));

        TextView eyebrow = text("WINDOWS COMPATIBILITY • ANDROID", 9, true);
        eyebrow.setTextColor(0xFFB8DFFF);
        eyebrow.setLetterSpacing(0.08f);
        hero.addView(eyebrow);

        TextView headline = text("Windows runtime,\nbuilt for Android.", 27, true);
        headline.setLineSpacing(dp(1), 1f);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(12);
        hero.addView(headline, titleParams);

        TextView description = text(
            "Wine 11  •  Box64  •  ARM64",
            12, false);
        description.setTextColor(0xFFD6E7F8);
        description.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(-1, -2);
        descParams.topMargin = dp(9);
        hero.addView(description, descParams);

        TextView runtimePill = text("WINE 11  •  BOX64  •  PRoot", 10, true);
        runtimePill.setTextColor(TEXT);
        runtimePill.setGravity(Gravity.CENTER);
        runtimePill.setPadding(dp(12), dp(8), dp(12), dp(8));
        runtimePill.setBackground(shape(0x334FC3FF, 30));
        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(-2, -2);
        pillParams.topMargin = dp(16);
        hero.addView(runtimePill, pillParams);
        return hero;
    }

    private void addSectionTitle(LinearLayout parent, String title, String subtitle) {
        TextView heading = text(title, 17, true);
        parent.addView(heading);
        TextView desc = muted(subtitle, 11);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(4);
        p.bottomMargin = dp(11);
        parent.addView(desc, p);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(14), dp(7), dp(14), dp(7));
        toolbar.setBackgroundColor(SURFACE);

        toolbarBack = button("‹", this::onBackPressed);
        toolbarBack.setTextSize(25);
        toolbarBack.setVisibility(View.GONE);
        toolbarBack.setBackground(shape(SURFACE_ALT, 12));
        toolbar.addView(toolbarBack, new LinearLayout.LayoutParams(dp(42), dp(42)));

        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_mobox_symbol);
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(dp(34), dp(34));
        markParams.leftMargin = dp(9);
        toolbar.addView(mark, markParams);

        toolbarTitle = text("Containers", 18, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1f);
        titleParams.leftMargin = dp(10);
        toolbar.addView(toolbarTitle, titleParams);

        toolbarAdd = button("+", this::createContainer);
        toolbarAdd.setTextSize(24);
        toolbarAdd.setBackground(shape(BLUE, 12));
        toolbar.addView(toolbarAdd, new LinearLayout.LayoutParams(dp(46), dp(42)));
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        containerArea = new LinearLayout(this);
        containerArea.setOrientation(LinearLayout.VERTICAL);
        containerArea.setPadding(dp(14), dp(16), dp(14), dp(20));
        scroll.addView(containerArea);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        navigationBar = new LinearLayout(this);
        navigationBar.setOrientation(LinearLayout.HORIZONTAL);
        navigationBar.setGravity(Gravity.CENTER);
        navigationBar.setPadding(dp(8), dp(7), dp(8), dp(7));
        navigationBar.setBackgroundColor(SURFACE);
        root.addView(navigationBar, new LinearLayout.LayoutParams(-1, -2));
        navigationBar.addView(navItem("CONTAINERS", 0), new LinearLayout.LayoutParams(0, dp(48), 1f));
        navigationBar.addView(navItem("SHORTCUTS", 1), new LinearLayout.LayoutParams(0, dp(48), 1f));
        navigationBar.addView(navItem("INPUT", 2), new LinearLayout.LayoutParams(0, dp(48), 1f));
        navigationBar.addView(navItem("SETTINGS", 3), new LinearLayout.LayoutParams(0, dp(48), 1f));

        setContentView(root);
        showMainPage(0);
        refreshRuntimeStatus();
        initializeSystemCoreOnFirstLaunch();
    }

    private View navItem(String label, int page) {
        TextView item = text(label, 10, true);
        item.setGravity(Gravity.CENTER);
        item.setPadding(dp(5), 0, dp(5), 0);
        item.setBackground(shape(page == currentPage ? 0xFF253A59 : SURFACE, 12));
        item.setTextColor(page == currentPage ? ACCENT : MUTED);
        item.setOnClickListener(v -> showMainPage(page));
        return item;
    }

    private void showMainPage(int page) {
        currentPage = page;
        selectedContainerId = null;
        toolbarBack.setVisibility(View.GONE);
        toolbarAdd.setVisibility(page == 0 ? View.VISIBLE : View.GONE);
        navigationBar.setVisibility(View.VISIBLE);
        toolbarTitle.setText(page == 0 ? "Containers" : page == 1 ? "Shortcuts" : page == 2 ? "Input Controls" : "Settings");
        navigationBar.removeAllViews();
        navigationBar.addView(navItem("CONTAINERS", 0), new LinearLayout.LayoutParams(0, dp(48), 1f));
        navigationBar.addView(navItem("SHORTCUTS", 1), new LinearLayout.LayoutParams(0, dp(48), 1f));
        navigationBar.addView(navItem("INPUT", 2), new LinearLayout.LayoutParams(0, dp(48), 1f));
        navigationBar.addView(navItem("SETTINGS", 3), new LinearLayout.LayoutParams(0, dp(48), 1f));
        if (page == 0) refreshContainers();
        else if (page == 1) renderLibraryPage();
        else if (page == 2) renderInputPage();
        else renderSettingsPage();
    }

    private void renderInputPage() {
        containerArea.removeAllViews();
        addSectionTitle(containerArea, "Input controls", "Configure touch controls and review connected input support.");
        android.content.SharedPreferences prefs = getSharedPreferences("mobox.native", MODE_PRIVATE);
        LinearLayout controls = settingsGroup("Touch controls", "On-screen buttons for games that use keyboard input");
        CheckBox showControls = new CheckBox(this);
        showControls.setText("Show on-screen game controls");
        showControls.setTextColor(TEXT);
        showControls.setTextSize(13);
        showControls.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        showControls.setChecked(prefs.getBoolean("show_touch_controls", true));
        showControls.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("show_touch_controls", checked).apply());
        controls.addView(showControls);
        TextView controlLayout = muted("Current layout: WASD directional pad, E / Q, SPACE, SHIFT, CTRL and TAB. The overlay can also be hidden during a game session.", 11);
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, -2);
        layoutParams.topMargin = dp(6);
        controls.addView(controlLayout, layoutParams);
        addCard(containerArea, controls, 12);

        LinearLayout external = settingsGroup("External input", "Input devices supported by the game session");
        addComponentStatus(external, "Physical keyboard", true);
        addComponentStatus(external, "Touchscreen pointer", true);
        addComponentStatus(external, "Physical mouse pointer", false);
        addComponentStatus(external, "Android gamepad buttons", true);
        addComponentStatus(external, "Gamepad analog axes", true);
        TextView note = muted("Input events are forwarded to the embedded X11 session. Individual games may require their own key or controller configuration.", 10);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(-1, -2);
        noteParams.topMargin = dp(8);
        external.addView(note, noteParams);
        addCard(containerArea, external, 12);
    }

    private void renderSettingsPage() {
        containerArea.removeAllViews();
        addSectionTitle(containerArea, "Settings", "Application, runtime components and default container options.");

        LinearLayout system = settingsGroup("System Core", "Included in the single APK; initialized locally on first launch.");
        SystemCoreManager.Report coreReport = SystemCoreManager.inspect(this);
        TextView coreStatus = muted(coreReport.detail, 11);
        system.addView(coreStatus);
        Button repairSystem = button("INITIALIZE / REPAIR SYSTEM", this::initializeSystemCoreOnFirstLaunch);
        LinearLayout.LayoutParams repairParams = new LinearLayout.LayoutParams(-1, -2);
        repairParams.topMargin = dp(10);
        system.addView(repairSystem, repairParams);
        addCard(containerArea, system, 12);

        LinearLayout runtime = settingsGroup("Runtime", "Wine 11 WoW64 is bundled in this APK and installed locally on first launch.");
        runtimeStatusText = muted("Checking runtime installation…", 12);
        runtime.addView(runtimeStatusText);
        Button runtimeButton = button("CHECK / REPAIR BUNDLED WINE 11", this::openRuntimeManager);
        LinearLayout.LayoutParams runtimeButtonParams = new LinearLayout.LayoutParams(-1, -2);
        runtimeButtonParams.topMargin = dp(10);
        runtime.addView(runtimeButton, runtimeButtonParams);
        addCard(containerArea, runtime, 12);

        LinearLayout components = settingsGroup("Installed components", "System Core and optional runtime components");
        boolean coreReady = coreReport.ready;
        File androidProotFile = SystemCoreManager.hostProot(this);
        boolean androidProot = androidProotFile.isFile() && androidProotFile.canExecute()
                && ElfBinaryInspector.isAarch64Executable(androidProotFile);
        File guestBox64File = SystemCoreManager.guestBox64(this);
        boolean guestBox64 = guestBox64File.isFile() && guestBox64File.canRead()
                && guestBox64File.canExecute()
                && ElfBinaryInspector.isAarch64Executable(guestBox64File);
        File glibcLoaderFile = SystemCoreManager.guestGlibcLoader(this);
        boolean glibcLoader = glibcLoaderFile.isFile() && glibcLoaderFile.canRead()
                && glibcLoaderFile.canExecute()
                && ElfBinaryInspector.isAarch64Executable(glibcLoaderFile);
        File wineRoot = WineRuntimeManager.find(this);
        boolean wineInstalled = wineRoot != null;
        addComponentStatus(components, "System Core", coreReady);
        addComponentStatus(components, "PRoot Android ARM64", coreReady && androidProot);
        addComponentStatus(components, "Box64 ARM64/glibc guest", coreReady && guestBox64);
        addComponentStatus(components, "glibc ARM64 loader", coreReady && glibcLoader);
        addComponentStatus(components, "Wine 11 WoW64", wineInstalled);
        addComponentStatus(components, "Embedded X11 display", true);
        addComponentStatus(components, "PipeWire / AAudio host", true);
        boolean graphicsBundle = GraphicsRuntimeManager.isBundled(this);
        addComponentStatus(components, "WineD3D (built into Wine 11)", wineInstalled);
        addComponentStatus(components, "DXVK 2.7 DLL payload", graphicsBundle);
        addComponentStatus(components, "VKD3D-Proton 3.2 DLL payload", graphicsBundle);
        TextView componentNote = muted("WineD3D is part of Wine 11. DXVK 2.7 and VKD3D-Proton 3.2 are bundled in the APK, so they do not need separate downloads. Vulkan renderer use is gated by the Android host feature check; this does not certify actual Mali/Box64 game rendering.", 10);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(-1, -2);
        noteParams.topMargin = dp(7);
        components.addView(componentNote, noteParams);
        addCard(containerArea, components, 12);

        LinearLayout defaults = settingsGroup("Default container setup", "Applied to newly created containers; each container can be changed individually.");
        String[] presetIds = Box64PresetConfig.ids();
        String[] presetLabels = {"Stability", "Conservative", "Intermediate", "Performance"};
        Spinner preset = new Spinner(this);
        preset.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, presetLabels));
        android.content.SharedPreferences prefs = getSharedPreferences("mobox.native", MODE_PRIVATE);
        String savedPreset = prefs.getString("default_box64_preset", Box64PresetConfig.PERFORMANCE);
        for (int i = 0; i < presetIds.length; i++) if (presetIds[i].equals(savedPreset)) preset.setSelection(i);
        addFormField(defaults, "Default Box64 preset", preset);
        String[] resolutionLabels = {"960 × 540", "1280 × 720", "1600 × 900", "1920 × 1080"};
        int[][] resolutionValues = {{960,540},{1280,720},{1600,900},{1920,1080}};
        Spinner resolution = new Spinner(this);
        resolution.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, resolutionLabels));
        int selectedResolution = prefs.getInt("default_resolution_index", 1);
        resolution.setSelection(Math.max(0, Math.min(resolutionLabels.length - 1, selectedResolution)));
        addFormField(defaults, "Default display resolution", resolution);
        Button saveDefaults = button("SAVE DEFAULTS", () -> {
            prefs.edit().putString("default_box64_preset", presetIds[preset.getSelectedItemPosition()])
                    .putInt("default_resolution_index", resolution.getSelectedItemPosition()).apply();
            Toast.makeText(this, "Default container settings saved", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(-1, -2);
        saveParams.topMargin = dp(12);
        defaults.addView(saveDefaults, saveParams);
        addCard(containerArea, defaults, 12);

        LinearLayout engine = settingsGroup("Diagnostics", "Optional technical checks. These do not need to be run before opening a game list.");
        engineStatusText = muted("Runtime diagnostics have not been run in this session.", 12);
        engineStatusText.setLineSpacing(dp(2), 1f);
        engine.addView(engineStatusText);
        Button test = button("RUN RUNTIME CHECK", this::refreshEngineStatus);
        LinearLayout.LayoutParams testParams = new LinearLayout.LayoutParams(-1, -2);
        testParams.topMargin = dp(9);
        engine.addView(test, testParams);
        Button graphics = button("CHECK GRAPHICS CAPABILITIES", this::showGraphicsDetails);
        graphics.setBackground(shape(SURFACE_ALT, 12));
        engine.addView(graphics, new LinearLayout.LayoutParams(-1, -2));
        Button details = button("VIEW ENGINE LOG DETAILS", this::showEngineDetails);
        details.setBackground(shape(SURFACE_ALT, 12));
        engine.addView(details, new LinearLayout.LayoutParams(-1, -2));
        addCard(containerArea, engine, 12);

        LinearLayout app = settingsGroup("Application", "Mobox Native information and open-source notices");
        Button licenses = button("OPEN SOURCE LICENSES", this::showOpenSourceLicenses);
        licenses.setBackground(shape(SURFACE_ALT, 12));
        app.addView(licenses, new LinearLayout.LayoutParams(-1, -2));
        addCard(containerArea, app, 12);
        refreshRuntimeStatus();
    }

    private void addComponentStatus(LinearLayout parent, String name, boolean installed) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = text(name, 12, true);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView state = text(installed ? "INSTALLED" : "NOT AVAILABLE", 9, true);
        state.setTextColor(installed ? 0xFF79D6A1 : 0xFFFFC47D);
        row.addView(state);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        parent.addView(row, params);
    }

    private void showGraphicsDetails() {
        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("Graphics capabilities");
        progress.setMessage("Querying Android Vulkan and OpenGL ES…");
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.show();
        worker.execute(() -> {
            GraphicsCompatibility.Report report = GraphicsCompatibility.inspect(this);
            runOnUiThread(() -> {
                if (progress.isShowing()) progress.dismiss();
                if (isFinishing()) return;
                String message = report.detail + "\\n\\nThis probe does not install GPU drivers or guarantee guest Direct3D compatibility.";
                TextView body = muted(message, 12);
                body.setTextIsSelectable(true);
                ScrollView scroll = new ScrollView(this);
                scroll.setPadding(dp(12), dp(8), dp(12), dp(8));
                scroll.addView(body);
                new AlertDialog.Builder(this).setTitle("Graphics report").setView(scroll)
                        .setPositiveButton("Close", null).show();
            });
        });
    }

    private void renderLibraryPage() {
        containerArea.removeAllViews();
        addSectionTitle(containerArea, "Shortcuts", "Windows applications discovered in your containers.");
        worker.execute(() -> {
            try {
                List<ContainerConfig> containers = ContainerManager.list(this);
                java.util.Map<String, List<GameLibraryManager.GameEntry>> gamesByContainer = new java.util.LinkedHashMap<>();
                for (ContainerConfig cfg : containers) gamesByContainer.put(cfg.id, GameLibraryManager.list(this, cfg));
                runOnUiThread(() -> {
                    if (isFinishing() || currentPage != 1) return;
                    containerArea.removeAllViews();
                    addSectionTitle(containerArea, "Shortcuts", "Launch an imported Windows application or manage its container.");
                    if (containers.isEmpty()) {
                        LinearLayout empty = verticalCard();
                        empty.addView(text("No containers yet", 16, true));
                        empty.addView(muted("Create a container before importing a Windows game.", 12));
                        addCard(containerArea, empty, 12);
                        return;
                    }
                    for (ContainerConfig cfg : containers) {
                        LinearLayout card = verticalCard();
                        card.addView(text(cfg.name, 15, true));
                        List<GameLibraryManager.GameEntry> games = gamesByContainer.get(cfg.id);
                        if (games == null || games.isEmpty()) {
                            card.addView(muted("No games imported", 11));
                        } else {
                            for (GameLibraryManager.GameEntry game : games) {
                                Button launch = button("▶  " + game.displayName, () -> launchGameDisplay(cfg, game.relativePath));
                                launch.setBackground(shape(SURFACE_ALT, 12));
                                LinearLayout.LayoutParams gameParams = new LinearLayout.LayoutParams(-1, -2);
                                gameParams.topMargin = dp(6);
                                card.addView(launch, gameParams);
                            }
                        }
                        Button importFolder = button("＋  IMPORT GAME FOLDER", () -> selectWindowsGameFolder(cfg));
                        LinearLayout.LayoutParams importParams = new LinearLayout.LayoutParams(-1, -2);
                        importParams.topMargin = dp(9);
                        card.addView(importFolder, importParams);
                        addCard(containerArea, card, 10);
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> Toast.makeText(this, "Library error: " + error.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void showOpenSourceLicenses() {
        try {
            String gpl;
            String notices;
            try (InputStream in = getAssets().open("licenses/magicdesk/GPL-3.0.txt")) {
                gpl = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            try (InputStream in = getAssets().open("licenses/magicdesk/THIRD_PARTY_NOTICES.md")) {
                notices = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }

            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(dp(12), dp(8), dp(12), dp(8));
            TextView attribution = muted(
                "Embedded X11 and hosted graphics source: MagicDesk, pinned in this repository. "
                    + "The source library is GPL-3.0; the corresponding source is included as a pinned submodule.",
                12);
            attribution.setLineSpacing(dp(2), 1f);
            panel.addView(attribution);

            TextView source = text(
                "Source: github.com/suisuisui734-spec/Mobox-Native\\n"
                    + "Embedded library: github.com/mekhontsev/magicdesk",
                11, true);
            LinearLayout.LayoutParams sourceParams = new LinearLayout.LayoutParams(-1, -2);
            sourceParams.topMargin = dp(12);
            panel.addView(source, sourceParams);

            TextView licenseText = text(gpl + "\\n\\n" + notices, 10, false);
            licenseText.setTextIsSelectable(true);
            licenseText.setLineSpacing(dp(2), 1f);
            LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(-1, -2);
            bodyParams.topMargin = dp(14);
            panel.addView(licenseText, bodyParams);

            ScrollView scroll = new ScrollView(this);
            scroll.addView(panel);
            new AlertDialog.Builder(this).setTitle("Open-source licenses")
                .setView(scroll).setPositiveButton("Close", null).show();
        } catch (Exception error) {
            new AlertDialog.Builder(this).setTitle("License notices unavailable")
                .setMessage("The bundled license asset could not be read: " + error.getMessage())
                .setPositiveButton("OK", null).show();
        }
    }

    private void refreshRuntimeStatus() {
        worker.execute(() -> {
            boolean coreReady = SystemCoreManager.inspect(this).ready;
            boolean wineInstalled = WineRuntimeManager.find(this) != null;
            runOnUiThread(() -> {
                if (isFinishing() || runtimeStatusText == null) return;
                String status = !coreReady
                        ? "○  System Core needs initialization"
                        : (wineInstalled ? "●  Wine 11 installed" : "○  Wine 11 not installed");
                runtimeStatusText.setText(status);
                runtimeStatusText.setTextColor(coreReady && wineInstalled ? 0xFF79D6A1 : MUTED);
            });
        });
    }

    private void initializeSystemCoreOnFirstLaunch() {
        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("System initialization");
        progress.setMessage("Checking the APK-bundled System Core…");
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.setCanceledOnTouchOutside(false);
        progress.show();

        worker.execute(() -> {
            SystemCoreManager.Report report = SystemCoreManager.initialize(this);
            runOnUiThread(() -> {
                if (progress.isShowing()) progress.dismiss();
                if (isFinishing()) return;
                if (report.ready) {
                    Toast.makeText(this, "System Core is ready", Toast.LENGTH_LONG).show();
                    initializeBundledWineOnFirstLaunch();
                } else {
                    new AlertDialog.Builder(this)
                            .setTitle("System Core initialization failed")
                            .setMessage(report.detail)
                            .setPositiveButton("OK", null)
                            .show();
                }
                refreshRuntimeStatus();
                refreshEngineStatus();
                if (currentPage == 3) renderSettingsPage();
            });
        });
    }

    private String runtimeAssignmentLabel(ContainerConfig cfg) {
        boolean installed = RuntimeBundle.find(this) != null;
        if (!installed) return "Wine 11 or System Core not ready";
        if (RuntimeBundle.RUNTIME_ID.equals(cfg.runtimeId)) return "Wine 11 linked";
        if (cfg.runtimeId == null || cfg.runtimeId.isEmpty()) return "Wine 11 ready, not linked";
        return "Legacy runtime ID — repair required";
    }

    private static String formatMegabytes(long bytes) {
        return String.format(java.util.Locale.ROOT, "%.1f", bytes / (1024.0 * 1024.0));
    }

    private void createContainer() {
        currentPage = -2;
        selectedContainerId = null;
        toolbarTitle.setText("New container");
        toolbarBack.setVisibility(View.VISIBLE);
        toolbarAdd.setVisibility(View.GONE);
        navigationBar.setVisibility(View.GONE);
        containerArea.removeAllViews();

        LinearLayout intro = verticalCard();
        intro.addView(text("Create Windows container", 20, true));
        TextView description = muted("Set up a separate Wine 11 environment. Each container keeps its own prefix, games and settings.", 12);
        LinearLayout.LayoutParams introParams = new LinearLayout.LayoutParams(-1, -2);
        introParams.topMargin = dp(5);
        intro.addView(description, introParams);
        addCard(containerArea, intro, 12);

        LinearLayout general = settingsGroup("General", "Container identity and display size");
        createNameInput = new EditText(this);
        createNameInput.setSingleLine(true);
        createNameInput.setHint("Container name");
        createNameInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        createNameInput.setText("Container-" + (System.currentTimeMillis() % 10000));
        addFormField(general, "Name", createNameInput);

        createResolutionPicker = new Spinner(this);
        createResolutionPicker.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, createResolutionLabels));
        android.content.SharedPreferences defaults = getSharedPreferences("mobox.native", MODE_PRIVATE);
        createResolutionPicker.setSelection(Math.max(0, Math.min(createResolutionValues.length - 1,
                defaults.getInt("default_resolution_index", 1))));
        addFormField(general, "Screen resolution", createResolutionPicker);
        addCard(containerArea, general, 12);

        LinearLayout graphics = settingsGroup("Graphics", "Select a renderer available in this build");
        createRendererPicker = new Spinner(this);
        createRendererPicker.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                GraphicsBackendConfig.labels()));
        addFormField(graphics, "Renderer", createRendererPicker);
        TextView graphicsNote = muted("WineD3D uses Wine 11's built-in DLLs. DXVK 2.7 and VKD3D-Proton 3.2 are included in this APK; their use is checked against the phone's Vulkan API and required extensions before installation into a prefix.", 10);
        LinearLayout.LayoutParams graphicsNoteParams = new LinearLayout.LayoutParams(-1, -2);
        graphicsNoteParams.topMargin = dp(7);
        graphics.addView(graphicsNote, graphicsNoteParams);
        addCard(containerArea, graphics, 12);

        LinearLayout performance = settingsGroup("Performance", "Box64 x86_64 translation preset");
        createPresetPicker = new Spinner(this);
        String[] presetIds = Box64PresetConfig.ids();
        String[] presetLabels = {"Stability", "Conservative", "Intermediate", "Performance"};
        createPresetPicker.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, presetLabels));
        String savedPreset = defaults.getString("default_box64_preset", Box64PresetConfig.PERFORMANCE);
        for (int i = 0; i < presetIds.length; i++) if (presetIds[i].equals(savedPreset)) createPresetPicker.setSelection(i);
        addFormField(performance, "Box64 preset", createPresetPicker);
        addCard(containerArea, performance, 12);

        LinearLayout runtime = settingsGroup("Wine environment", "Wine 11 runtime and isolated prefix");
        addComponentStatus(runtime, "Wine 11 runtime", RuntimeBundle.find(this) != null);
        addComponentStatus(runtime, "Private container prefix", true);
        TextView runtimeNote = muted("If Wine 11 is installed, the prefix is initialized during setup. If initialization fails, the container remains saved and can be retried from its Wine tab.", 10);
        LinearLayout.LayoutParams runtimeNoteParams = new LinearLayout.LayoutParams(-1, -2);
        runtimeNoteParams.topMargin = dp(7);
        runtime.addView(runtimeNote, runtimeNoteParams);
        addCard(containerArea, runtime, 12);

        Button create = button("CREATE CONTAINER", this::saveNewContainer);
        addCard(containerArea, create, 16);
    }

    private void saveNewContainer() {
        if (createNameInput == null || createResolutionPicker == null
                || createRendererPicker == null || createPresetPicker == null) return;
        String name = createNameInput.getText().toString().trim();
        int[] size = createResolutionValues[createResolutionPicker.getSelectedItemPosition()];
        String graphics = GraphicsBackendConfig.idForSelection(createRendererPicker.getSelectedItemPosition());
        String[] presetIds = Box64PresetConfig.ids();
        String preset = presetIds[createPresetPicker.getSelectedItemPosition()];
        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("Creating container");
        progress.setMessage("Preparing container workspace…");
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.setCanceledOnTouchOutside(false);
        progress.show();

        worker.execute(() -> {
            try {
                ContainerConfig created = ContainerManager.create(this, name, size[0], size[1], graphics, preset);
                String prefixError = null;
                boolean ready = false;
                if (RuntimeBundle.RUNTIME_ID.equals(created.runtimeId)) {
                    try {
                        runOnUiThread(() -> { if (progress.isShowing()) progress.setMessage("Initializing Wine 11 prefix…"); });
                        WinePrefixManager.initialize(this, created);
                        ready = true;
                    } catch (Exception error) {
                        prefixError = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                    }
                }
                final ContainerConfig result = created;
                final boolean prefixReady = ready;
                final String failure = prefixError;
                runOnUiThread(() -> {
                    if (progress.isShowing()) progress.dismiss();
                    if (isFinishing()) return;
                    selectedContainerId = result.id;
                    containerSettingsTab = 0;
                    createNameInput = null;
                    createResolutionPicker = null;
                    createRendererPicker = null;
                    createPresetPicker = null;
                    if (prefixReady) Toast.makeText(this, "Container created and Wine 11 prefix initialized", Toast.LENGTH_LONG).show();
                    else if (failure != null) new AlertDialog.Builder(this).setTitle("Container created")
                            .setMessage("Container settings were saved, but Wine prefix initialization failed. Retry it from the Wine tab.\\n\\n" + failure)
                            .setPositiveButton("OK", null).show();
                    else Toast.makeText(this, "Container created. Install Wine 11 to initialize its prefix.", Toast.LENGTH_LONG).show();
                    showMainPage(0);
                    selectedContainerId = result.id;
                    refreshContainers();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (progress.isShowing()) progress.dismiss();
                    if (!isFinishing()) new AlertDialog.Builder(this).setTitle("Container creation failed")
                            .setMessage(error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage())
                            .setPositiveButton("OK", null).show();
                });
            }
        });
    }

    private void addFormField(LinearLayout parent, String label, View field) {
        TextView heading = muted(label, 12);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, -2);
        headingParams.topMargin = dp(12);
        parent.addView(heading, headingParams);
        LinearLayout.LayoutParams fieldParams = new LinearLayout.LayoutParams(-1, -2);
        fieldParams.topMargin = dp(3);
        parent.addView(field, fieldParams);
    }

    private void refreshContainers() {
        worker.execute(() -> {
            try {
                List<ContainerConfig> list = ContainerManager.list(this);
                runOnUiThread(() -> {
                    if (currentPage == 1) renderLibraryPage();
                    else if (currentPage == 2) renderInputPage();
                    else if (currentPage == 3) renderSettingsPage();
                    else renderContainers(list);
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Container list error: " + e.getMessage(),
                    Toast.LENGTH_LONG).show());
            }
        });
    }

    private void renderContainers(List<ContainerConfig> list) {
        if (isFinishing() || containerArea == null) return;
        if (selectedContainerId != null) {
            for (ContainerConfig cfg : list) if (cfg.id.equals(selectedContainerId)) {
                showContainer(cfg);
                return;
            }
            selectedContainerId = null;
        }
        containerArea.removeAllViews();
        addSectionTitle(containerArea, "Containers  (" + list.size() + ")", "Your isolated Windows environments.");
        if (list.isEmpty()) {
            LinearLayout empty = verticalCard();
            TextView icon = text("▣", 34, true);
            icon.setTextColor(ACCENT);
            icon.setGravity(Gravity.CENTER);
            empty.addView(icon);
            TextView heading = text("No containers created", 16, true);
            heading.setGravity(Gravity.CENTER);
            empty.addView(heading);
            TextView desc = muted("Create a container to configure a Windows environment, Wine prefix and display settings.", 12);
            desc.setGravity(Gravity.CENTER);
            empty.addView(desc);
            Button create = button("＋  CREATE CONTAINER", this::createContainer);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = dp(12);
            empty.addView(create, cp);
            addCard(containerArea, empty, 12);
            return;
        }
        for (ContainerConfig cfg : list) {
            LinearLayout item = verticalCard();
            item.setPadding(dp(13), dp(13), dp(13), dp(13));
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView icon = text("▣", 25, true);
            icon.setTextColor(ACCENT);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(shape(SURFACE_ALT, 12));
            row.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView name = text(cfg.name, 15, true);
            TextView details = muted(cfg.width + " × " + cfg.height + "  •  Box64 " + cfg.box64Preset, 10);
            TextView runtime = muted(runtimeAssignmentLabel(cfg), 10);
            info.addView(name);
            info.addView(details);
            info.addView(runtime);
            LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(0, -2, 1f);
            infoParams.leftMargin = dp(11);
            row.addView(info, infoParams);
            item.addView(row);
            item.setOnClickListener(v -> showContainer(cfg));

            LinearLayout actions = new LinearLayout(this);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            Button run = button("▶  RUN", () -> launchDesktopMode(cfg));
            run.setTextSize(11);
            LinearLayout.LayoutParams runParams = new LinearLayout.LayoutParams(0, dp(43), 1f);
            runParams.topMargin = dp(11);
            runParams.rightMargin = dp(5);
            actions.addView(run, runParams);
            Button menu = button("⋮", () -> showContainerMenu(cfg));
            menu.setTextSize(20);
            menu.setBackground(shape(SURFACE_ALT, 12));
            LinearLayout.LayoutParams menuParams = new LinearLayout.LayoutParams(dp(48), dp(43));
            menuParams.topMargin = dp(11);
            actions.addView(menu, menuParams);
            item.addView(actions);
            addCard(containerArea, item, 10);
        }
    }

    private void showContainerMenu(ContainerConfig cfg) {
        String[] actions = {"Run container", "Container settings", "Container file manager",
                "Import game folder", "Select Windows EXE", "Duplicate container", "Delete container"};
        new AlertDialog.Builder(this).setTitle(cfg.name).setItems(actions, (dialog, which) -> {
            switch (which) {
                case 0: launchDesktopMode(cfg); break;
                case 1: containerSettingsTab = 0; showContainer(cfg); break;
                case 2: openContainerFileManager(cfg); break;
                case 3: selectWindowsGameFolder(cfg); break;
                case 4: selectWindowsGame(cfg); break;
                case 5: duplicateContainer(cfg); break;
                case 6: deleteContainer(cfg); break;
            }
        }).show();
    }

    private void showContainer(ContainerConfig cfg) {
        if (selectedContainerId == null || !selectedContainerId.equals(cfg.id)) {
            containerSettingsTab = 0;
        }
        selectedContainerId = cfg.id;
        currentPage = -1;
        toolbarTitle.setText(cfg.name);
        toolbarBack.setVisibility(View.VISIBLE);
        toolbarAdd.setVisibility(View.GONE);
        navigationBar.setVisibility(View.GONE);
        containerArea.removeAllViews();

        LinearLayout summary = verticalCard();
        TextView heading = text(cfg.name, 21, true);
        summary.addView(heading);
        TextView sub = muted("Wine 11  •  " + cfg.width + " × " + cfg.height + "  •  Box64 " + cfg.box64Preset, 11);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-1, -2);
        subParams.topMargin = dp(5);
        summary.addView(sub, subParams);
        TextView runtime = text(runtimeAssignmentLabel(cfg), 11, true);
        runtime.setTextColor(RuntimeBundle.RUNTIME_ID.equals(cfg.runtimeId) ? 0xFF79D6A1 : 0xFFFFC47D);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(7);
        summary.addView(runtime, rp);
        addCard(containerArea, summary, 12);

        LinearLayout start = new LinearLayout(this);
        start.setOrientation(LinearLayout.HORIZONTAL);
        Button run = button("▶  RUN GAME", () -> showInstalledGames(cfg));
        Button desktop = button("DESKTOP", () -> launchDesktopMode(cfg));
        desktop.setBackground(shape(SURFACE_ALT, 12));
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(48), 1f);
        half.rightMargin = dp(5);
        start.addView(run, half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        half2.leftMargin = dp(5);
        start.addView(desktop, half2);
        addCard(containerArea, start, 12);

        String[] tabs = {"GENERAL", "GRAPHICS", "WINE", "ADVANCED", "GAMES"};
        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < tabs.length; i++) {
            final int tabIndex = i;
            TextView tab = text(tabs[i], 10, true);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(15), dp(11), dp(15), dp(11));
            tab.setTextColor(containerSettingsTab == i ? ACCENT : MUTED);
            tab.setBackground(shape(containerSettingsTab == i ? 0xFF253A59 : SURFACE, 10));
            LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(-2, -2);
            tabParams.rightMargin = dp(6);
            tabBar.addView(tab, tabParams);
            tab.setOnClickListener(v -> {
                containerSettingsTab = tabIndex;
                showContainer(cfg);
            });
        }
        tabScroll.addView(tabBar);
        LinearLayout.LayoutParams tabScrollParams = new LinearLayout.LayoutParams(-1, -2);
        tabScrollParams.bottomMargin = dp(12);
        containerArea.addView(tabScroll, tabScrollParams);

        if (containerSettingsTab == 0) {
            LinearLayout general = settingsGroup("Container", "Basic environment and Wine setup");
            addSettingRow(general, "Name", cfg.name, () -> renameContainer(cfg));
            addSettingRow(general, "Screen size", cfg.width + " × " + cfg.height, () -> showResolutionPicker(cfg));
            addSettingRow(general, "Wine runtime", runtimeAssignmentLabel(cfg), () -> assignRuntimeToContainer(cfg));
            String prefixState;
            try { prefixState = WinePrefixManager.STATE_READY.equals(WinePrefixManager.getState(this, cfg)) ? "Initialized" : "Not initialized"; }
            catch (Exception error) { prefixState = "Unavailable"; }
            addSettingRow(general, "Wine prefix", prefixState, () -> initializeWinePrefix(cfg));
            addCard(containerArea, general, 10);
        } else if (containerSettingsTab == 1) {
            LinearLayout graphics = settingsGroup("Graphics", "Display backend configuration");
            addSettingRow(graphics, "Renderer", GraphicsBackendConfig.labelFor(cfg.graphicsBackend),
                    () -> showGraphicsRendererPicker(cfg));
            TextView note = muted(GraphicsBackendConfig.descriptionFor(cfg.graphicsBackend)
                    + " DLL payloads are bundled in the APK; host feature checks do not guarantee game compatibility on this GPU.", 11);
            LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(-1, -2);
            noteParams.topMargin = dp(7);
            graphics.addView(note, noteParams);
            addCard(containerArea, graphics, 10);
        } else if (containerSettingsTab == 2) {
            LinearLayout wine = settingsGroup("Wine environment", "Runtime assignment and Windows prefix");
            addSettingRow(wine, "Runtime", runtimeAssignmentLabel(cfg), () -> assignRuntimeToContainer(cfg));
            String prefixState;
            try { prefixState = WinePrefixManager.STATE_READY.equals(WinePrefixManager.getState(this, cfg)) ? "Initialized" : "Not initialized"; }
            catch (Exception error) { prefixState = "Unavailable"; }
            addSettingRow(wine, "Wine prefix", prefixState, () -> initializeWinePrefix(cfg));
            addSettingRow(wine, "Open Wine desktop", "Start Explorer desktop session", () -> launchDesktopMode(cfg));
            addCard(containerArea, wine, 10);
        } else if (containerSettingsTab == 3) {
            LinearLayout advanced = settingsGroup("Performance and environment", "Box64 runtime preferences");
            addSettingRow(advanced, "Box64 preset", cfg.box64Preset, () -> showBox64PresetPicker(cfg));
            addSettingRow(advanced, "Environment variables", cfg.environmentMap().size() + " custom overrides", () -> showEnvironmentVariablesEditor(cfg));
            Button delete = button("DELETE CONTAINER", () -> deleteContainer(cfg));
            delete.setBackground(shape(0xFF7A3038, 12));
            LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(-1, -2);
            deleteParams.topMargin = dp(14);
            advanced.addView(delete, deleteParams);
            addCard(containerArea, advanced, 10);
        } else {
            LinearLayout games = settingsGroup("Windows games", "Import and launch applications in this container");
            addSettingRow(games, "Container file manager", "Browse container files and executables", () -> openContainerFileManager(cfg));
            addSettingRow(games, "Import game folder", "Copy a complete game directory", () -> selectWindowsGameFolder(cfg));
            addSettingRow(games, "Select Windows EXE", "Choose one executable", () -> selectWindowsGame(cfg));
            addSettingRow(games, "Installed games", "Browse this container's game list", () -> showInstalledGames(cfg));
            addCard(containerArea, games, 10);
        }
    }

    private LinearLayout settingsGroup(String title, String subtitle) {
        LinearLayout card = verticalCard();
        card.addView(text(title, 15, true));
        TextView desc = muted(subtitle, 10);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(3);
        p.bottomMargin = dp(7);
        card.addView(desc, p);
        return card;
    }

    private void addSettingRow(LinearLayout parent, String title, String value, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(text(title, 13, true));
        TextView current = muted(value, 10);
        current.setMaxLines(2);
        labels.addView(current);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView arrow = text("›", 24, true);
        arrow.setTextColor(ACCENT);
        row.addView(arrow);
        row.setOnClickListener(v -> action.run());
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        View divider = new View(this);
        divider.setBackgroundColor(0xFF29364B);
        parent.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private void renameContainer(ContainerConfig cfg) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(cfg.name);
        new AlertDialog.Builder(this).setTitle("Container name").setView(input)
            .setNegativeButton("Cancel", null).setPositiveButton("Save", (d, w) -> worker.execute(() -> {
                try {
                    ContainerConfig current = ContainerManager.open(this, cfg.id);
                    ContainerManager.update(this, current.withName(input.getText().toString().trim()));
                    runOnUiThread(this::refreshContainers);
                } catch (Exception error) {
                    runOnUiThread(() -> new AlertDialog.Builder(this).setTitle("Name update failed")
                            .setMessage(error.getMessage()).setPositiveButton("OK", null).show());
                }
            })).show();
    }

    private void assignRuntimeToContainer(ContainerConfig cfg) {
        worker.execute(() -> {
            try {
                ContainerConfig current = ContainerManager.open(this, cfg.id);
                ContainerManager.assignFullRuntime(this, current);
                runOnUiThread(() -> { Toast.makeText(this, "Wine 11 linked", Toast.LENGTH_SHORT).show(); refreshContainers(); });
            } catch (Exception error) {
                runOnUiThread(() -> new AlertDialog.Builder(this).setTitle("Runtime assignment failed")
                        .setMessage(error.getMessage()).setPositiveButton("OK", null).show());
            }
        });
    }

    private void initializeWinePrefix(ContainerConfig cfg) {
        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("Wine prefix setup");
        progress.setMessage("Initializing Windows environment…");
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.show();
        worker.execute(() -> {
            try {
                ContainerConfig current = ContainerManager.open(this, cfg.id);
                WinePrefixManager.initialize(this, current);
                runOnUiThread(() -> { if (progress.isShowing()) progress.dismiss(); Toast.makeText(this, "Wine prefix initialized", Toast.LENGTH_LONG).show(); refreshContainers(); });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (progress.isShowing()) progress.dismiss();
                    new AlertDialog.Builder(this).setTitle("Wine prefix setup failed")
                        .setMessage(error.getMessage()).setPositiveButton("OK", null).show();
                });
            }
        });
    }

    private void duplicateContainer(ContainerConfig cfg) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText((cfg.name + " Copy").substring(0, Math.min(40, (cfg.name + " Copy").length())));
        input.setHint("New container name");
        new AlertDialog.Builder(this).setTitle("Duplicate container")
                .setMessage("Copy this container's Wine prefix, settings, imported games and files. This can require significant storage.")
                .setView(input).setNegativeButton("Cancel", null)
                .setPositiveButton("Duplicate", (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    ProgressDialog progress = new ProgressDialog(this);
                    progress.setTitle("Duplicating container");
                    progress.setMessage("Copying container files…");
                    progress.setIndeterminate(true);
                    progress.setCancelable(false);
                    progress.show();
                    worker.execute(() -> {
                        try {
                            ContainerConfig duplicate = ContainerManager.duplicate(this, cfg, name);
                            runOnUiThread(() -> {
                                if (progress.isShowing()) progress.dismiss();
                                if (isFinishing()) return;
                                selectedContainerId = null;
                                Toast.makeText(this, "Container duplicated", Toast.LENGTH_LONG).show();
                                refreshContainers();
                            });
                        } catch (Exception error) {
                            runOnUiThread(() -> {
                                if (progress.isShowing()) progress.dismiss();
                                if (!isFinishing()) new AlertDialog.Builder(this)
                                        .setTitle("Duplication failed")
                                        .setMessage(error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage())
                                        .setPositiveButton("OK", null).show();
                            });
                        }
                    });
                }).show();
    }

    private void openContainerFileManager(ContainerConfig cfg) {
        File root = new File(new File(getFilesDir(), "containers"), cfg.id);
        browseContainerDirectory(cfg, root, root);
    }

    private void browseContainerDirectory(ContainerConfig cfg, File containerRoot, File directory) {
        try {
            File canonicalRoot = containerRoot.getCanonicalFile();
            File current = directory.getCanonicalFile();
            if (!current.toPath().startsWith(canonicalRoot.toPath()) || !current.isDirectory())
                throw new SecurityException("Folder is outside the selected container");
            File[] children = current.listFiles();
            if (children == null) children = new File[0];
            java.util.Arrays.sort(children, (a, b) -> {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            });
            java.util.ArrayList<File> entries = new java.util.ArrayList<>();
            if (!current.equals(canonicalRoot)) entries.add(current.getParentFile());
            for (File child : children) {
                File safe = child.getCanonicalFile();
                if (safe.toPath().startsWith(canonicalRoot.toPath()) && !java.nio.file.Files.isSymbolicLink(child.toPath()))
                    entries.add(safe);
            }
            String[] labels = new String[entries.size()];
            for (int i = 0; i < entries.size(); i++) {
                File entry = entries.get(i);
                if (i == 0 && !current.equals(canonicalRoot)) {
                    labels[i] = "‹  ..";
                } else if (entry.isDirectory()) {
                    labels[i] = "▰  " + entry.getName() + "/";
                } else {
                    long bytes = entry.length();
                    labels[i] = (entry.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".exe") ? "▣  " : "▫  ")
                            + entry.getName() + "  •  " + formatMegabytes(bytes) + " MB";
                }
            }
            String relative = canonicalRoot.toPath().relativize(current.toPath()).toString();
            String title = cfg.name + (relative.isEmpty() ? "  /" : "  /" + relative.replace(File.separatorChar, '/'));
            new AlertDialog.Builder(this).setTitle(title).setItems(labels, (dialog, which) -> {
                File selected = entries.get(which);
                if (!current.equals(canonicalRoot) && which == 0) {
                    browseContainerDirectory(cfg, canonicalRoot, selected);
                } else if (selected.isDirectory()) {
                    browseContainerDirectory(cfg, canonicalRoot, selected);
                } else if (selected.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".exe")) {
                    String gamePath = canonicalRoot.toPath().relativize(selected.toPath())
                            .toString().replace(File.separatorChar, '/');
                    launchGameDisplay(cfg, gamePath);
                } else {
                    new AlertDialog.Builder(this).setTitle(selected.getName())
                            .setMessage("File size: " + formatMegabytes(selected.length()) + " MB\\n\\n" + selected.getAbsolutePath())
                            .setPositiveButton("OK", null).show();
                }
            }).setPositiveButton("Import game folder", (dialog, which) -> selectWindowsGameFolder(cfg))
                    .setNegativeButton("Close", null).show();
        } catch (Exception error) {
            new AlertDialog.Builder(this).setTitle("File manager error")
                    .setMessage(error.getMessage()).setPositiveButton("OK", null).show();
        }
    }

    private void deleteContainer(ContainerConfig cfg) {
        new AlertDialog.Builder(this).setTitle("Delete " + cfg.name + "?")
            .setMessage("Container settings, installed games and its private Wine prefix will be removed.")
            .setNegativeButton("Cancel", null).setPositiveButton("Delete", (dialog, which) -> worker.execute(() -> {
                try {
                    ContainerManager.delete(this, cfg.id);
                    runOnUiThread(() -> { selectedContainerId = null; showMainPage(0); Toast.makeText(this, "Container deleted", Toast.LENGTH_SHORT).show(); });
                } catch (Exception error) {
                    runOnUiThread(() -> Toast.makeText(this, "Delete failed: " + error.getMessage(), Toast.LENGTH_LONG).show());
                }
            })).show();
    }

    private void openGameLibrary() {
        worker.execute(() -> {
            try {
                List<ContainerConfig> list = ContainerManager.list(this);
                runOnUiThread(() -> {
                    if (list.isEmpty()) {
                        new AlertDialog.Builder(this).setTitle("No containers")
                            .setMessage("Create a container before adding a Windows game.")
                            .setPositiveButton("CREATE", (d, w) -> createContainer())
                            .setNegativeButton("CANCEL", null).show();
                        return;
                    }
                    String[] names = new String[list.size()];
                    for (int i = 0; i < list.size(); i++) names[i] = list.get(i).name;
                    new AlertDialog.Builder(this).setTitle("Choose a container")
                        .setItems(names, (d, which) -> selectWindowsGameFolder(list.get(which)))
                        .setNegativeButton("CANCEL", null).show();
                });
            } catch (Exception ex) {
                runOnUiThread(() -> Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }


    private void showGraphicsRendererPicker(ContainerConfig cfg) {
        String[] labels = GraphicsBackendConfig.labels();
        int selected = GraphicsBackendConfig.selectionFor(cfg.graphicsBackend);
        new AlertDialog.Builder(this)
            .setTitle("Container graphics renderer")
            .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                dialog.dismiss();
                String renderer = GraphicsBackendConfig.idForSelection(which);
                worker.execute(() -> {
                    try {
                        ContainerConfig current = ContainerManager.open(this, cfg.id);
                        ContainerManager.update(this, current.withGraphicsBackend(renderer));
                        runOnUiThread(() -> {
                            Toast.makeText(this, "Graphics renderer saved. Restart the game session to apply.",
                                    Toast.LENGTH_LONG).show();
                            refreshContainers();
                        });
                    } catch (Exception error) {
                        runOnUiThread(() -> new AlertDialog.Builder(this)
                            .setTitle("Graphics renderer update failed")
                            .setMessage(error.getMessage())
                            .setPositiveButton("OK", null).show());
                    }
                });
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void showResolutionPicker(ContainerConfig cfg) {
        String[] options = {
            "640 × 480  •  Low",
            "960 × 540  •  Balanced",
            "1280 × 720  •  Standard",
            "1600 × 900  •  High",
            "1920 × 1080  •  Very high"
        };
        int[][] sizes = {
            {640, 480}, {960, 540}, {1280, 720}, {1600, 900}, {1920, 1080}
        };
        int selected = 2;
        for (int i = 0; i < sizes.length; i++) {
            if (cfg.width == sizes[i][0] && cfg.height == sizes[i][1]) {
                selected = i;
                break;
            }
        }
        new AlertDialog.Builder(this).setTitle("Container display resolution")
            .setSingleChoiceItems(options, selected, (dialog, which) -> {
                int width = sizes[which][0];
                int height = sizes[which][1];
                dialog.dismiss();
                worker.execute(() -> {
                    try {
                        ContainerManager.update(this, cfg.withResolution(width, height));
                        runOnUiThread(() -> {
                            Toast.makeText(this, "Resolution set to " + width + " × " + height,
                                    Toast.LENGTH_SHORT).show();
                            refreshContainers();
                        });
                    } catch (Exception error) {
                        runOnUiThread(() -> new AlertDialog.Builder(this)
                            .setTitle("Resolution update failed")
                            .setMessage(error.getMessage())
                            .setPositiveButton("OK", null).show());
                    }
                });
            }).setNegativeButton("Close", null).show();
    }

    private void showBox64PresetPicker(ContainerConfig cfg) {
        String[] ids = Box64PresetConfig.ids();
        String[] labels = {"Stability", "Conservative", "Intermediate", "Performance"};
        int selected = 0;
        for (int i = 0; i < ids.length; i++) {
            if (ids[i].equals(cfg.box64Preset)) selected = i;
        }
        new AlertDialog.Builder(this)
            .setTitle("Box64 preset")
            .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                dialog.dismiss();
                worker.execute(() -> {
                    try {
                        ContainerConfig updated = cfg.withBox64Preset(ids[which]);
                        ContainerManager.update(this, updated);
                        runOnUiThread(() -> {
                            Toast.makeText(this, "Box64 preset saved: " + labels[which],
                                    Toast.LENGTH_SHORT).show();
                            refreshContainers();
                        });
                    } catch (Exception error) {
                        runOnUiThread(() -> new AlertDialog.Builder(this)
                            .setTitle("Preset update failed")
                            .setMessage(error.getMessage())
                            .setPositiveButton("OK", null).show());
                    }
                });
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void showEnvironmentVariablesEditor(ContainerConfig cfg) {
        EditText input = new EditText(this);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMinLines(5);
        input.setMaxLines(10);
        input.setText(ContainerConfig.environmentEditorText(
                cfg.box64Preset, cfg.environmentVariables));
        input.setHint("Add or change KEY=VALUE entries here");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        ScrollView scroll = new ScrollView(this);
        scroll.setPadding(dp(12), dp(6), dp(12), dp(6));
        scroll.addView(input);
        new AlertDialog.Builder(this)
            .setTitle("Environment variables")
            .setMessage("Box64 preset defaults are filled automatically. Change a value to save it as a custom override. Launcher-managed paths are protected.")
            .setView(scroll)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", (dialog, which) -> {
                try {
                    String editorValues = input.getText().toString();
                    worker.execute(() -> {
                        try {
                            ContainerConfig current = ContainerManager.open(this, cfg.id);
                            String overrides = ContainerConfig.customOverridesFromEnvironmentEditor(
                                    editorValues, current.box64Preset);
                            ContainerManager.update(this, current.withEnvironmentVariables(overrides));
                            runOnUiThread(() -> {
                                Toast.makeText(this, "Environment variables saved",
                                        Toast.LENGTH_SHORT).show();
                                refreshContainers();
                            });
                        } catch (Exception error) {
                            runOnUiThread(() -> new AlertDialog.Builder(this)
                                .setTitle("Environment save failed")
                                .setMessage(error.getMessage())
                                .setPositiveButton("OK", null).show());
                        }
                    });
                } catch (IllegalArgumentException invalid) {
                    new AlertDialog.Builder(this).setTitle("Invalid environment variables")
                        .setMessage(invalid.getMessage()).setPositiveButton("OK", null).show();
                }
            })
            .show();
    }

    private void showInstalledGames(ContainerConfig cfg) {
        EngineStatus.Report report = EngineStatus.inspect(this);
        if (!report.ready() || !GAME_DISPLAY_BACKEND_INTEGRATED) {
            showLaunchBlockedDialog();
            return;
        }
        worker.execute(() -> {
            try {
                List<GameLibraryManager.GameEntry> games = GameLibraryManager.list(this, cfg);
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    if (games.isEmpty()) {
                        new AlertDialog.Builder(this).setTitle("No installed games")
                            .setMessage("Import a Windows game folder or an .exe into this container first.")
                            .setPositiveButton("Import folder", (dialog, which) -> selectWindowsGameFolder(cfg))
                            .setNeutralButton("Import EXE", (dialog, which) -> selectWindowsGame(cfg))
                            .setNegativeButton("Close", null).show();
                        return;
                    }
                    String[] labels = new String[games.size()];
                    for (int i = 0; i < games.size(); i++) {
                        GameLibraryManager.GameEntry game = games.get(i);
                        labels[i] = game.displayName + " — " + game.relativePath;
                    }
                    new AlertDialog.Builder(this).setTitle("Installed Windows games")
                        .setItems(labels, (dialog, which) ->
                            launchGameDisplay(cfg, games.get(which).relativePath))
                        .setNegativeButton("Close", null).show();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (!isFinishing()) new AlertDialog.Builder(this)
                        .setTitle("Game library error")
                        .setMessage(error.getMessage())
                        .setPositiveButton("OK", null).show();
                });
            }
        });
    }

    private void selectWindowsGameFolder(ContainerConfig cfg) {
        pendingLaunchContainer = cfg;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(pick, 4103);
    }

    private void selectWindowsGame(ContainerConfig cfg) {
        pendingLaunchContainer = cfg;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("*/*");
        startActivityForResult(pick, 4102);
    }

    private void launchDesktopMode(ContainerConfig cfg) {
        if (isFinishing()) return;
        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("Windows desktop");
        progress.setMessage("Preparing Wine 11 environment…");
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.setCanceledOnTouchOutside(false);
        progress.show();

        worker.execute(() -> {
            try {
                ContainerConfig current = ContainerManager.open(this, cfg.id);
                if (!RuntimeBundle.RUNTIME_ID.equals(current.runtimeId)) {
                    current = ContainerManager.assignFullRuntime(this, current);
                }
                if (RuntimeBundle.find(this) == null) {
                    throw new IllegalStateException("The verified Wine 11 runtime is not installed.");
                }
                if (!WinePrefixManager.STATE_READY.equals(WinePrefixManager.getState(this, current))) {
                    runOnUiThread(() -> {
                        if (progress.isShowing()) progress.setMessage("Initializing Wine 11 prefix for this container…");
                    });
                    WinePrefixManager.initialize(this, current);
                }
                if (!WinePrefixManager.STATE_READY.equals(WinePrefixManager.getState(this, current))) {
                    throw new IllegalStateException("Wine prefix initialization did not produce a ready prefix.");
                }
                Intent desktop = new Intent(this, DesktopModeActivity.class);
                desktop.putExtra(DesktopModeActivity.EXTRA_CONTAINER_ID, current.id);
                runOnUiThread(() -> {
                    if (progress.isShowing()) progress.dismiss();
                    if (!isFinishing()) startActivity(desktop);
                });
            } catch (Exception error) {
                String detail = error.getMessage() == null
                        ? error.getClass().getSimpleName() : error.getMessage();
                runOnUiThread(() -> {
                    if (progress.isShowing()) progress.dismiss();
                    if (!isFinishing()) new AlertDialog.Builder(this)
                            .setTitle("Wine setup failed")
                            .setMessage(detail)
                            .setPositiveButton("OK", null)
                            .show();
                });
            }
        });
    }

    private void launchGameDisplay(ContainerConfig cfg, String relativePath) {
        if (isFinishing() || relativePath == null) return;
        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("Preparing Windows game");
        progress.setMessage("Checking Wine 11 prefix…");
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.show();
        worker.execute(() -> {
            try {
                ContainerConfig current = ContainerManager.open(this, cfg.id);
                if (!RuntimeBundle.RUNTIME_ID.equals(current.runtimeId)) {
                    current = ContainerManager.assignFullRuntime(this, current);
                }
                if (!WinePrefixManager.STATE_READY.equals(WinePrefixManager.getState(this, current))) {
                    runOnUiThread(() -> { if (progress.isShowing()) progress.setMessage("Initializing Wine 11 prefix…"); });
                    WinePrefixManager.initialize(this, current);
                }
                Intent gameDisplay = new Intent(this, GameDisplayActivity.class);
                gameDisplay.putExtra(GameDisplayActivity.EXTRA_CONTAINER_ID, current.id);
                gameDisplay.putExtra(GameDisplayActivity.EXTRA_GAME_PATH, relativePath);
                runOnUiThread(() -> {
                    if (progress.isShowing()) progress.dismiss();
                    if (!isFinishing()) startActivity(gameDisplay);
                });
            } catch (Exception error) {
                String message = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                runOnUiThread(() -> {
                    if (progress.isShowing()) progress.dismiss();
                    if (!isFinishing()) new AlertDialog.Builder(this).setTitle("Game setup failed")
                            .setMessage(message).setPositiveButton("OK", null).show();
                });
            }
        });
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != 4102 && requestCode != 4103) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null
                || pendingLaunchContainer == null) {
            pendingLaunchContainer = null;
            return;
        }
        ContainerConfig cfg = pendingLaunchContainer;
        pendingLaunchContainer = null;
        Uri uri = data.getData();

        if (requestCode == 4103) {
            ProgressDialog progress = new ProgressDialog(this);
            progress.setTitle("Importing game folder");
            progress.setMessage("Copying game files into this container…");
            progress.setIndeterminate(true);
            progress.setCancelable(false);
            progress.show();
            worker.execute(() -> {
                try {
                    File containerRoot = new File(new File(getFilesDir(), "containers"), cfg.id);
                    GameFolderImporter.Result result = GameFolderImporter.importTree(this, uri, containerRoot);
                    runOnUiThread(() -> {
                        if (progress.isShowing()) progress.dismiss();
                        if (isFinishing()) return;
                        Toast.makeText(this,
                            "Imported " + result.entriesCopied + " items (" + formatMegabytes(result.bytesCopied) + " MB)",
                            Toast.LENGTH_LONG).show();
                        String[] choices = new String[result.executablePaths.size()];
                        for (int i = 0; i < choices.length; i++) choices[i] = result.executablePaths.get(i);
                        new AlertDialog.Builder(this).setTitle("Choose the game's Windows executable")
                            .setItems(choices, (dialog, which) ->
                                launchGameDisplay(cfg, result.executablePaths.get(which)))
                            .setNegativeButton("Cancel", null).show();
                    });
                } catch (Exception error) {
                    runOnUiThread(() -> {
                        if (progress.isShowing()) progress.dismiss();
                        if (!isFinishing()) new AlertDialog.Builder(this).setTitle("Game folder import failed")
                            .setMessage(error.getMessage() == null ? "Unknown import error" : error.getMessage())
                            .setPositiveButton("OK", null).show();
                    });
                }
            });
            return;
        }

        worker.execute(() -> {
            try {
                String displayName = null;
                try (Cursor cursor = getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst())
                        displayName = cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME));
                }
                if (displayName == null || !displayName.toLowerCase(java.util.Locale.ROOT).endsWith(".exe"))
                    throw new IllegalArgumentException("The selected document is not a Windows .exe file");

                File dir = new File(new File(new File(getFilesDir(), "containers"), cfg.id), "games");
                if (!dir.isDirectory() && !dir.mkdirs())
                    throw new IllegalStateException("Cannot create game library");
                File exe = GameLibraryManager.uniqueExecutableDestination(dir, displayName);
                try (InputStream in = getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(exe, false)) {
                    if (in == null) throw new IllegalStateException("Cannot read selected file");
                    byte[] buffer = new byte[65536];
                    int n;
                    while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                    out.getFD().sync();
                }
                String relativePath = "games/" + exe.getName();
                runOnUiThread(() -> launchGameDisplay(cfg, relativePath));
            } catch (Exception error) {
                runOnUiThread(() -> new AlertDialog.Builder(this).setTitle("Windows EXE import failed")
                    .setMessage(error.getMessage()).setPositiveButton("OK", null).show());
            }
        });
    }

    private void refreshEngineStatus() {
        if (engineStatusText != null) {
            engineStatusText.setText("Testing PRoot → Box64 → Wine…");
            engineStatusText.setTextColor(MUTED);
        }
        worker.execute(() -> {
            EngineStatus.Report preflight = EngineStatus.inspect(this);
            RuntimeSmokeTest.Report smoke = preflight.ready() ? RuntimeSmokeTest.run(this) : null;
            GraphicsCompatibility.Report graphics = GraphicsCompatibility.inspect(this);
            runtimeSmokePassed = smoke != null && smoke.passed;
            String smokeDetail = smoke == null
                ? "Runtime command test was not run because required files are missing."
                : smoke.detail;
            String displayDetail = GAME_DISPLAY_BACKEND_INTEGRATED
                ? "X11 display code is integrated, but rendering on this phone is not verified."
                : "X11 display backend is not integrated.";
            String inputAudioDetail =
                "Touch/keyboard forwarding is implemented. Gamepad, audio and Direct3D translation are not verified.";
            String summary = !preflight.ready()
                ? "Runtime files are incomplete or cannot execute."
                : (!runtimeSmokePassed
                    ? "Runtime test failed. Open Detail to see the first failing step."
                    : "PRoot, Box64 and Wine passed. Graphics and game launch still need testing.");
            String details = preflight.detail + "\n\n" + smokeDetail
                + "\n\n" + displayDetail
                + "\n" + inputAudioDetail
                + "\n\nGraphics: " + graphics.detail;
            runOnUiThread(() -> {
                if (isFinishing() || engineStatusText == null) return;
                engineDiagnosticDetails = details;
                engineStatusText.setText(summary);
                engineStatusText.setTextColor(runtimeSmokePassed ? 0xFFFFC47D : 0xFFFF8A80);
            });
        });
    }

    private void showEngineDetails() {
        ScrollView scroll = new ScrollView(this);
        TextView details = muted(engineDiagnosticDetails, 12);
        details.setTextIsSelectable(true);
        details.setLineSpacing(dp(3), 1f);
        details.setPadding(dp(8), dp(8), dp(8), dp(8));
        scroll.addView(details);
        new AlertDialog.Builder(this)
            .setTitle("Engine details")
            .setView(scroll)
            .setPositiveButton("Close", null)
            .show();
    }

    private void showLaunchBlockedDialog() {
        new AlertDialog.Builder(this)
            .setTitle("Runtime is not ready")
            .setMessage("The required Wine 11, Box64 or PRoot files are missing or not executable. Check Runtime Manager and engine details. The optional runtime test is not required to unlock the game list.")
            .setNegativeButton("Close", null)
            .setPositiveButton("Details", (dialog, which) -> showEngineDetails())
            .show();
    }


    private void openRuntimeManager() {
        if (bundledWineInstallationRunning) {
            new AlertDialog.Builder(this).setTitle("Wine 11 installation")
                .setMessage("The bundled Wine 11 runtime is already being verified and installed.")
                .setPositiveButton("OK", null).show();
            return;
        }
        try {
            RuntimeCatalog.PackageEntry entry = RuntimeRepository.bundledWine11();
            if (RuntimeInstaller.isInstalled(this, entry)) {
                new AlertDialog.Builder(this).setTitle("Wine 11 ready")
                    .setMessage("The Wine 11 WoW64 runtime included in this APK is installed and passed its file and executable checks.")
                    .setPositiveButton("OK", null).show();
                refreshRuntimeStatus();
                return;
            }
            new AlertDialog.Builder(this).setTitle("Install bundled Wine 11")
                .setMessage("Wine 11 WoW64 is already inside this APK. The app will verify its SHA-256 and install it into private storage. No runtime download or Termux setup is required. The extracted runtime needs additional free storage.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Install locally", (dialog, which) -> startBundledWineInstallation(entry))
                .show();
        } catch (Exception error) {
            new AlertDialog.Builder(this).setTitle("Bundled Wine 11 unavailable")
                .setMessage(error.getMessage() == null ? "Cannot read the embedded Wine 11 package metadata." : error.getMessage())
                .setPositiveButton("OK", null).show();
        }
    }

    private void initializeBundledWineOnFirstLaunch() {
        try {
            RuntimeCatalog.PackageEntry entry = RuntimeRepository.bundledWine11();
            if (!RuntimeInstaller.isInstalled(this, entry)) startBundledWineInstallation(entry);
        } catch (Exception error) {
            new AlertDialog.Builder(this).setTitle("Bundled Wine 11 unavailable")
                .setMessage(error.getMessage() == null ? "Cannot read the embedded Wine 11 package metadata." : error.getMessage())
                .setPositiveButton("OK", null).show();
        }
    }

    private void startBundledWineInstallation(RuntimeCatalog.PackageEntry entry) {
        synchronized (this) {
            if (bundledWineInstallationRunning) return;
            bundledWineInstallationRunning = true;
        }

        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("Installing bundled Wine 11");
        progress.setMessage("Verifying the Wine 11 package embedded in the APK...");
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setMax(1000);
        progress.setProgress(0);
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.setCanceledOnTouchOutside(false);
        progress.show();

        worker.execute(() -> {
            try (InputStream bundled = getAssets().open(RuntimeRepository.WINE11_ASSET)) {
                File installedRoot = RuntimeInstaller.installBundled(this, entry, bundled,
                    (stage, current, total) -> runOnUiThread(() -> {
                        if (isFinishing() || !progress.isShowing()) return;
                        progress.setMessage(stage);
                        if (total > 0) {
                            progress.setIndeterminate(false);
                            int percent = (int) Math.min(100, Math.max(0, (current * 100L) / total));
                            progress.setProgress(percent * 10);
                            progress.setMessage(stage + " | " + formatMegabytes(current)
                                + " / " + formatMegabytes(total) + " MB | " + percent + "%");
                        } else {
                            progress.setIndeterminate(true);
                        }
                    }));
                runOnUiThread(() -> {
                    if (progress.isShowing()) progress.dismiss();
                    if (isFinishing()) return;
                    new AlertDialog.Builder(this).setTitle("Wine 11 installed")
                        .setMessage("The Wine 11 WoW64 package embedded in this APK passed SHA-256, manifest, wine64 and wineboot checks. Installed location: "
                            + installedRoot.getAbsolutePath())
                        .setPositiveButton("OK", null).show();
                    refreshRuntimeStatus();
                    refreshEngineStatus();
                    if (currentPage == 3) renderSettingsPage();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (progress.isShowing()) progress.dismiss();
                    if (!isFinishing()) new AlertDialog.Builder(this).setTitle("Bundled Wine 11 installation failed")
                        .setMessage(error.getMessage() == null ? "Unknown installation error" : error.getMessage())
                        .setPositiveButton("OK", null).show();
                    refreshRuntimeStatus();
                });
            } finally {
                bundledWineInstallationRunning = false;
            }
        });
    }

    private void install(RuntimeCatalog.PackageEntry entry) {
        new AlertDialog.Builder(this).setTitle("Install " + entry.displayName)
            .setMessage("Download " + entry.version + " (" + (entry.sizeBytes / (1024 * 1024))
                + " MB), verify SHA-256, and extract the runtime?")
            .setNegativeButton("Cancel", null).setPositiveButton("Download", (d, w) -> {
                ProgressDialog progress = new ProgressDialog(this);
                progress.setTitle("Installing " + entry.displayName);
                progress.setMessage("Preparing download…");
                progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
                progress.setMax(1000);
                progress.setProgress(0);
                progress.setIndeterminate(true);
                progress.setCancelable(false);
                progress.setCanceledOnTouchOutside(false);
                progress.show();
                worker.execute(() -> {
                    try {
                        File extracted = RuntimeInstaller.install(this, entry, (stage, current, total) ->
                            runOnUiThread(() -> {
                                if (isFinishing() || !progress.isShowing()) return;
                                progress.setMessage(stage);
                                if (total > 0) {
                                    progress.setIndeterminate(false);
                                    int percent = (int) Math.min(100, Math.max(0, (current * 100L) / total));
                                    progress.setProgress(percent * 10);
                                    progress.setMessage(stage + "\n" + formatMegabytes(current) + " / "
                                        + formatMegabytes(total) + " MB  •  " + percent + "%");
                                } else {
                                    progress.setIndeterminate(true);
                                }
                            }));
                        runOnUiThread(() -> {
                            if (progress.isShowing()) progress.dismiss();
                            if (!isFinishing()) new AlertDialog.Builder(this).setTitle("Runtime installed")
                                .setMessage("Download, SHA-256 verification, extraction, and runtime validation completed.\n\n"
                                    + "Location:\n" + extracted.getAbsolutePath())
                                .setPositiveButton("OK", null).show();
                            refreshRuntimeStatus();
                            refreshEngineStatus();
                        });
                    } catch (Exception ex) {
                        runOnUiThread(() -> {
                            if (progress.isShowing()) progress.dismiss();
                            if (!isFinishing()) new AlertDialog.Builder(this).setTitle("Runtime installation failed")
                                .setMessage(ex.getMessage() == null ? "Unknown installation error" : ex.getMessage())
                                .setPositiveButton("OK", null).show();
                        });
                    }
                });
            }).show();
    }

    @Override public void onBackPressed() {
        if (selectedContainerId != null || currentPage == -1) {
            selectedContainerId = null;
            showMainPage(0);
            return;
        }
        if (currentPage != 0) {
            showMainPage(0);
            return;
        }
        super.onBackPressed();
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
