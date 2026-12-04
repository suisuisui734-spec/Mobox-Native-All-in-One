package com.suisuisui.moboxnativeallinone;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private static final int BACKGROUND = Color.rgb(11, 16, 32);
    private static final int PANEL = Color.rgb(22, 30, 50);
    private static final int TEXT = Color.rgb(238, 243, 255);
    private static final int MUTED = Color.rgb(157, 171, 196);
    private static final int ACCENT = Color.rgb(121, 169, 255);
    private static final int WARNING = Color.rgb(255, 190, 92);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        setContentView(createScreen());
    }

    private ScrollView createScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(30), dp(22), dp(28));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        page.addView(text("ANDROID-NATIVE WINDOWS COMPATIBILITY", 11, ACCENT, true));

        TextView title = text("Mobox Native", 31, TEXT, true);
        LinearLayout.LayoutParams titleParams = params();
        titleParams.topMargin = dp(9);
        page.addView(title, titleParams);

        TextView subtitle = text("All-in-One foundation", 16, MUTED, false);
        LinearLayout.LayoutParams subParams = params();
        subParams.topMargin = dp(3);
        page.addView(subtitle, subParams);

        LinearLayout notice = panel();
        LinearLayout.LayoutParams noticeParams = params();
        noticeParams.topMargin = dp(24);
        page.addView(notice, noticeParams);
        notice.addView(text("DEVELOPMENT BUILD", 11, WARNING, true));

        TextView noticeBody = text(
                "Aplikasi Android dasarnya sudah dibuat, tetapi runtime Mobox belum dibundel. " +
                "Build ini belum dapat membuat container Wine atau menjalankan game Windows.",
                14, TEXT, false);
        LinearLayout.LayoutParams noticeBodyParams = params();
        noticeBodyParams.topMargin = dp(9);
        notice.addView(noticeBody, noticeBodyParams);

        TextView section = text("Runtime readiness", 18, TEXT, true);
        LinearLayout.LayoutParams sectionParams = params();
        sectionParams.topMargin = dp(26);
        page.addView(section, sectionParams);

        addStatus(page, "Android application shell", "READY", true);
        addStatus(page, "ARM64 Linux userspace / glibc", "NOT BUNDLED", false);
        addStatus(page, "Box64 translation layer", "NOT BUNDLED", false);
        addStatus(page, "Wine runtime and WoW64 support", "NOT BUNDLED", false);
        addStatus(page, "Graphics translation and Vulkan path", "NOT VERIFIED", false);
        addStatus(page, "Container and desktop session", "NOT IMPLEMENTED", false);

        TextView footer = text(
                "Runtime status will only change to ready after payload, ABI and startup checks pass.",
                12, MUTED, false);
        LinearLayout.LayoutParams footerParams = params();
        footerParams.topMargin = dp(22);
        page.addView(footer, footerParams);

        return scroll;
    }

    private void addStatus(LinearLayout parent, String name, String status, boolean ready) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setBackground(roundPanel(PANEL));
        row.addView(text(name, 14, TEXT, true));

        TextView state = text(status, 10, ready ? ACCENT : WARNING, true);
        LinearLayout.LayoutParams stateParams = params();
        stateParams.topMargin = dp(5);
        row.addView(state, stateParams);

        LinearLayout.LayoutParams rowParams = params();
        rowParams.topMargin = dp(9);
        parent.addView(row, rowParams);
    }

    private LinearLayout panel() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(16), dp(16), dp(16), dp(16));
        layout.setBackground(roundPanel(PANEL));
        return layout;
    }

    private android.graphics.drawable.GradientDrawable roundPanel(int color) {
        android.graphics.drawable.GradientDrawable drawable =
                new android.graphics.drawable.GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(16));
        drawable.setStroke(dp(1), Color.rgb(42, 54, 79));
        return drawable;
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        view.setLineSpacing(dp(3), 1.0f);
        return view;
    }

    private LinearLayout.LayoutParams params() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
