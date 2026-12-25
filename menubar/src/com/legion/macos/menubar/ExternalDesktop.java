package com.legion.macos.menubar;

import android.app.ActivityOptions;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.hardware.display.DisplayManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * macOS desktop (menu bar + Dock + Launchpad) on the external HDMI/DP display while PC Mode runs
 * on the tablet and ZUI is in "extended" projection (zui_dp_display_pc_mode=1).
 *
 * ZuiMacOSHook hides ZUI's own StatusBar2 / Taskbar_dp windows there (alpha 0, not touchable) under
 * the same conditions, so their insets stay reserved: the bar here covers the 52 px status inset
 * (39 dp at 213 dpi) and the Dock sits inside the 80 px taskbar inset (60 dp).
 *
 * All windows are TYPE_ACCESSIBILITY_OVERLAY created from createDisplayContext(display); the
 * overlay token for that display is read once from a 0x0 probe window and set on every dialog,
 * because Dialog's local WindowManager does not carry the AccessibilityContext default token.
 */
final class ExternalDesktop implements DisplayManager.DisplayListener {
    static final String KEY_EXT_MACOS = "legion_pc_ext_macos"; // Secure: "0" = ZUI stock bars on the external display
    private static final String TAG = "MacMenuBarExt";
    private static final String PREF_DOCK = "ext_dock_pinned";
    private static final String PKG_FINDER = "me.zhanghai.android.files";
    private static final String[] DEFAULT_DOCK = {
            "com.android.chrome", "com.google.android.youtube", "com.google.android.apps.photos",
            "com.whatsapp", "com.android.vending", "com.android.settings"};
    private static final float BAR_DP = 39f;
    private static final float DOCK_H_DP = 54f;

    private final MacMenuBarService svc;
    private final Handler h;
    private final DisplayManager dm;
    private final SharedPreferences prefs;

    private boolean started;
    private int dispId = -1;
    private Context ctx;
    private IBinder overlayToken;
    private boolean lastDark;
    private boolean lastBlur;
    private Dialog barDlg, dockDlg, popDlg, padDlg;
    private LinearLayout dockRow;
    private TextView tvApp, tvClock, tvBatt;
    private MacMenuBarService.AppleLogoView logo;
    private MacMenuBarService.WifiIconView wifi;
    private MacMenuBarService.BatteryPillView batt;
    private boolean hiddenForFullscreen;
    // Settings.Global, set by ZuiMacOSHook while a slide show (android.app.Presentation, e.g. WPS /
    // PowerPoint presenter mode) is on an external display: that display id, else 0.
    private static final String KEY_EXT_PRESENTATION = "legion_ext_presentation";
    private final ContentObserver presentationObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange) {
            scanWindows();
        }
    };
    private String activePkg;
    private final LinkedHashSet<String> running = new LinkedHashSet<>();
    private String dockSignature = "";
    private final Map<String, Drawable> iconCache = new HashMap<>();

    private final Runnable refreshRunnable = this::refreshNow;
    private final Runnable scanRunnable = this::scanWindows;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateClock();
            updateStatus();
            if (barDlg != null) h.postDelayed(this, 20000);
        }
    };

    private final ContentObserver observer;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i != null ? i.getAction() : null;
            if (Intent.ACTION_BATTERY_CHANGED.equals(a)) {
                updateStatus();
            } else if (Intent.ACTION_TIME_TICK.equals(a) || Intent.ACTION_TIME_CHANGED.equals(a)) {
                updateClock();
            } else {
                refresh();
            }
        }
    };

    ExternalDesktop(MacMenuBarService svc, Handler h) {
        this.svc = svc;
        this.h = h;
        this.dm = (DisplayManager) svc.getSystemService(Context.DISPLAY_SERVICE);
        this.prefs = svc.getSharedPreferences("legion_macos_ext_desktop", Context.MODE_PRIVATE);
        this.observer = new ContentObserver(h) {
            @Override
            public void onChange(boolean selfChange) {
                refresh();
            }
        };
    }

    void start() {
        if (started) return;
        started = true;
        try {
            if (dm != null) dm.registerDisplayListener(this, h);
            android.content.ContentResolver cr = svc.getContentResolver();
            cr.registerContentObserver(Settings.System.getUriFor("zui_pc_mode"), false, observer);
            cr.registerContentObserver(Settings.System.getUriFor("zui_dp_display_pc_mode"), false, observer);
            cr.registerContentObserver(Settings.Secure.getUriFor(KEY_EXT_MACOS), false, observer);
            cr.registerContentObserver(Settings.Secure.getUriFor("ui_night_mode"), false, observer);
            cr.registerContentObserver(Settings.Global.getUriFor("disable_window_blurs"), false, observer);
            cr.registerContentObserver(Settings.Global.getUriFor(KEY_EXT_PRESENTATION), false, presentationObserver);
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_USER_PRESENT);
            f.addAction(Intent.ACTION_BATTERY_CHANGED);
            f.addAction(Intent.ACTION_TIME_TICK);
            f.addAction(Intent.ACTION_TIME_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) {
                svc.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
            } else {
                svc.registerReceiver(receiver, f);
            }
        } catch (Throwable t) {
            Log.w(TAG, "start err", t);
        }
        refresh();
    }

    void stop() {
        if (!started) return;
        started = false;
        try { if (dm != null) dm.unregisterDisplayListener(this); } catch (Throwable ignored) {}
        try { svc.getContentResolver().unregisterContentObserver(observer); } catch (Throwable ignored) {}
        try { svc.getContentResolver().unregisterContentObserver(presentationObserver); } catch (Throwable ignored) {}
        try { svc.unregisterReceiver(receiver); } catch (Throwable ignored) {}
        teardown();
    }

    boolean isShown() {
        return barDlg != null;
    }

    int getDisplayId() {
        return dispId;
    }

    void refresh() {
        h.removeCallbacks(refreshRunnable);
        h.postDelayed(refreshRunnable, 250);
    }

    void onConfigChanged() {
        refresh();
    }

    void onA11yEvent() {
        if (barDlg == null) return;
        h.removeCallbacks(scanRunnable);
        h.postDelayed(scanRunnable, 150);
    }

    @Override public void onDisplayAdded(int displayId) { refresh(); }
    @Override public void onDisplayRemoved(int displayId) { refresh(); }
    @Override public void onDisplayChanged(int displayId) { if (displayId != Display.DEFAULT_DISPLAY) refresh(); }

    // ------------------------------------------------------------------------------------------

    private Display findExternalDisplay() {
        if (dm == null) return null;
        try {
            for (Display d : dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
                if (d == null || d.getDisplayId() == Display.DEFAULT_DISPLAY || !d.isValid()) continue;
                if ((d.getFlags() & Display.FLAG_PRIVATE) != 0) continue;
                return d;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private boolean wanted() {
        if (!started) return false;
        try {
            if ("0".equals(Settings.Secure.getString(svc.getContentResolver(), KEY_EXT_MACOS))) return false;
            if (Settings.System.getInt(svc.getContentResolver(), "zui_dp_display_pc_mode", 0) != 1) return false;
        } catch (Throwable t) {
            return false;
        }
        if (!svc.isPcModeActive()) return false;
        PowerManager pm = (PowerManager) svc.getSystemService(Context.POWER_SERVICE);
        return pm == null || pm.isInteractive();
    }

    private void refreshNow() {
        Display d = wanted() ? findExternalDisplay() : null;
        if (d == null) {
            teardown();
            return;
        }
        boolean dark = svc.isDarkTheme();
        boolean blur = svc.isWindowBlurActive();
        if (barDlg != null && d.getDisplayId() == dispId && dark == lastDark && blur == lastBlur) {
            scanWindows();
            return;
        }
        teardown();
        build(d);
    }

    private void build(Display d) {
        try {
            Context dc = svc.createDisplayContext(d);
            overlayToken = obtainOverlayToken(dc);
            if (overlayToken == null) {
                Log.w(TAG, "no accessibility overlay token for display " + d.getDisplayId());
                return;
            }
            ctx = new ContextThemeWrapper(dc, android.R.style.Theme_Translucent_NoTitleBar);
            dispId = d.getDisplayId();
            lastDark = svc.isDarkTheme();
            lastBlur = svc.isWindowBlurActive();
            buildBar();
            buildDock();
            running.clear();
            dockSignature = "";
            activePkg = null;
            hiddenForFullscreen = false;
            scanWindows();
            rebuildDockItems();
            updateClock();
            updateStatus();
            h.removeCallbacks(tick);
            h.postDelayed(tick, 20000);
            Log.i(TAG, "macOS desktop shown on display " + dispId);
        } catch (Throwable t) {
            Log.w(TAG, "build err", t);
            teardown();
        }
    }

    private void teardown() {
        h.removeCallbacks(tick);
        h.removeCallbacks(scanRunnable);
        dismiss(popDlg);
        popDlg = null;
        dismiss(padDlg);
        padDlg = null;
        dismiss(dockDlg);
        dockDlg = null;
        boolean wasShown = barDlg != null;
        dismiss(barDlg);
        barDlg = null;
        dockRow = null;
        tvApp = tvClock = tvBatt = null;
        logo = null;
        wifi = null;
        batt = null;
        overlayToken = null;
        ctx = null;
        dispId = -1;
        running.clear();
        dockSignature = "";
        if (wasShown) Log.i(TAG, "macOS desktop removed from external display");
    }

    private static void dismiss(Dialog d) {
        if (d == null) return;
        try { if (d.isShowing()) d.dismiss(); } catch (Throwable ignored) {}
    }

    // The AccessibilityContext of createDisplayContext() puts the overlay token of that display on
    // its WindowManager as default token; adding a 0x0 window copies it into the LayoutParams.
    private IBinder obtainOverlayToken(Context dc) {
        WindowManager wm = (WindowManager) dc.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return null;
        View probe = new View(dc);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(0, 0,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSPARENT);
        lp.setTitle("LegionExtProbe");
        try {
            wm.addView(probe, lp);
            return lp.token;
        } catch (Throwable t) {
            Log.w(TAG, "overlay probe err", t);
            return null;
        } finally {
            try { wm.removeViewImmediate(probe); } catch (Throwable ignored) {}
        }
    }

    private int dp(float v) {
        Context c = ctx != null ? ctx : svc;
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    private Point displaySize() {
        Point p = new Point();
        try {
            Display d = dm.getDisplay(dispId);
            if (d != null) d.getRealSize(p);
        } catch (Throwable ignored) {}
        if (p.x <= 0 || p.y <= 0) p.set(1920, 1080);
        return p;
    }

    private Dialog makeOverlay(View content, int w, int hgt, int gravity, int x, int y, Drawable bg,
                               int blurPx, boolean focusable, boolean dismissOutside, float dim, String title) {
        Dialog dlg = new Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(content);
        dlg.setCancelable(dismissOutside || focusable);
        dlg.setCanceledOnTouchOutside(dismissOutside);
        Window win = dlg.getWindow();
        if (win != null) {
            win.setWindowAnimations(0);
            win.setFormat(PixelFormat.TRANSLUCENT);
            if (Build.VERSION.SDK_INT >= 31 && blurPx > 0 && lastBlur) {
                try { win.setBackgroundBlurRadius(blurPx); } catch (Throwable ignored) {}
            }
            win.setBackgroundDrawable(bg != null ? bg : new ColorDrawable(Color.TRANSPARENT));
            win.setGravity(gravity);
            win.setLayout(w, hgt);
            WindowManager.LayoutParams lp = win.getAttributes();
            lp.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
            lp.token = overlayToken;
            lp.x = x;
            lp.y = y;
            lp.setTitle(title);
            lp.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            if (!focusable) {
                lp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
            }
            if (dismissOutside) lp.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
            if (dim > 0f) {
                lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                lp.dimAmount = dim;
                if (Build.VERSION.SDK_INT >= 31 && lastBlur) {
                    try {
                        lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                        lp.setBlurBehindRadius(dp(24));
                    } catch (Throwable ignored) {}
                }
            } else {
                lp.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                lp.dimAmount = 0f;
            }
            win.setAttributes(lp);
        }
        return dlg;
    }

    private int fg() {
        return Color.parseColor(lastDark ? "#FFFFFFFF" : "#FF16161A");
    }

    private int fgMuted() {
        return Color.parseColor(lastDark ? "#E0FFFFFF" : "#D816161A");
    }

    private Drawable barBackground() {
        int fill = lastBlur
                ? Color.parseColor(lastDark ? "#7614161E" : "#96F4F6FC")
                : Color.parseColor(lastDark ? "#E414161E" : "#EEF4F6FC");
        GradientDrawable border = new GradientDrawable();
        border.setColor(Color.parseColor(lastDark ? "#30FFFFFF" : "#22000000"));
        GradientDrawable body = new GradientDrawable();
        body.setColor(fill);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{border, body});
        ld.setLayerInset(1, 0, 0, 0, Math.max(1, dp(0.8f)));
        return ld;
    }

    private GradientDrawable panelBackground(float radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(lastBlur
                ? Color.parseColor(lastDark ? "#96181A24" : "#AEF5F7FC")
                : Color.parseColor(lastDark ? "#EA181A24" : "#F2F5F7FC"));
        bg.setCornerRadius(dp(radiusDp));
        bg.setStroke(Math.max(1, dp(0.8f)), Color.parseColor(lastDark ? "#33FFFFFF" : "#22000000"));
        return bg;
    }

    // --- Menu bar ---------------------------------------------------------------------------

    private void buildBar() {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(dp(14), 0, dp(14), 0);

        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.HORIZONTAL);
        left.setGravity(Gravity.CENTER_VERTICAL);
        logo = new MacMenuBarService.AppleLogoView(ctx);
        logo.setDark(lastDark);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(28), dp(24));
        logoLp.rightMargin = dp(8);
        left.addView(logo, logoLp);
        logo.setOnClickListener(v -> showAppleMenu());

        tvApp = menuText("Finder", true);
        tvApp.setSingleLine(true);
        tvApp.setEllipsize(TextUtils.TruncateAt.END);
        tvApp.setOnClickListener(v -> showAppMenu());
        left.addView(tvApp);

        TextView tvWindow = menuText("Window", false);
        tvWindow.setOnClickListener(v -> showWindowMenu(v));
        left.addView(tvWindow);
        root.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        LinearLayout right = new LinearLayout(ctx);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setGravity(Gravity.CENTER_VERTICAL);
        wifi = new MacMenuBarService.WifiIconView(ctx);
        wifi.setDark(lastDark);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(dp(22), dp(18));
        wLp.rightMargin = dp(10);
        right.addView(wifi, wLp);
        tvBatt = new TextView(ctx);
        tvBatt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tvBatt.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvBatt.setTextColor(fgMuted());
        LinearLayout.LayoutParams bpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bpLp.rightMargin = dp(5);
        right.addView(tvBatt, bpLp);
        batt = new MacMenuBarService.BatteryPillView(ctx);
        batt.setDark(lastDark);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(26), dp(15));
        bLp.rightMargin = dp(14);
        right.addView(batt, bLp);
        tvClock = new TextView(ctx);
        tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tvClock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvClock.setTextColor(fg());
        right.addView(tvClock);
        root.addView(right, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        barDlg = makeOverlay(root, WindowManager.LayoutParams.MATCH_PARENT, dp(BAR_DP),
                Gravity.TOP | Gravity.START, 0, 0, barBackground(), dp(48), false, false, 0f,
                "LegionMacMenuBarExt");
        barDlg.show();
    }

    private TextView menuText(String label, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(bold ? fg() : fgMuted());
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setTypeface(Typeface.create(bold ? "sans-serif" : "sans-serif-medium", bold ? Typeface.BOLD : Typeface.NORMAL));
        tv.setPadding(dp(9), dp(2), dp(9), dp(2));
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setMaxWidth(dp(260));
        return tv;
    }

    private void updateClock() {
        if (tvClock == null) return;
        SimpleDateFormat fmt = new SimpleDateFormat("EEE d MMM  HH.mm", new Locale("id", "ID"));
        tvClock.setText(fmt.format(new Date()));
    }

    private void updateStatus() {
        if (tvBatt == null) return;
        try {
            Intent b = svc.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                int pct = (level >= 0 && scale > 0) ? Math.round(level * 100f / scale) : 0;
                boolean chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
                tvBatt.setText(pct + "%");
                if (batt != null) batt.setState(pct, chg);
            }
        } catch (Throwable ignored) {}
        if (wifi != null) wifi.setConnected(svc.isWifiConnected());
    }

    // --- Popup menus ------------------------------------------------------------------------

    private LinearLayout beginPopup() {
        dismiss(popDlg);
        popDlg = null;
        LinearLayout menu = new LinearLayout(ctx);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(5), dp(5), dp(5), dp(5));
        return menu;
    }

    private void addItem(LinearLayout menu, String text, Runnable action) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.parseColor(lastDark ? "#F5FFFFFF" : "#FF16161A"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setPadding(dp(11), dp(7), dp(11), dp(7));
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(Color.parseColor("#FF0A84FF"));
        pressed.setCornerRadius(dp(6));
        GradientDrawable hover = new GradientDrawable();
        hover.setColor(Color.parseColor("#CC0A84FF"));
        hover.setCornerRadius(dp(6));
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed}, pressed);
        sld.addState(new int[]{android.R.attr.state_hovered}, hover);
        tv.setBackground(sld);
        tv.setClickable(true);
        tv.setOnClickListener(v -> {
            dismiss(popDlg);
            popDlg = null;
            if (action != null) action.run();
        });
        menu.addView(tv);
    }

    private void addDivider(LinearLayout menu) {
        View d = new View(ctx);
        d.setBackgroundColor(Color.parseColor(lastDark ? "#26FFFFFF" : "#1C000000"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(4);
        menu.addView(d, lp);
    }

    private void showPopupTop(LinearLayout menu, int xPx, int widthDp) {
        popDlg = makeOverlay(menu, dp(widthDp), WindowManager.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START, xPx, dp(BAR_DP) + dp(4), panelBackground(10), dp(40),
                false, true, 0f, "LegionMacMenuExt");
        popDlg.show();
    }

    private void showAppleMenu() {
        LinearLayout m = beginPopup();
        addItem(m, "Launchpad", this::toggleLaunchpad);
        addItem(m, "Finder", () -> launchOnDisplay(PKG_FINDER, dispId));
        addItem(m, "Pengaturan Sistem", () -> launchOnDisplay("com.android.settings", dispId));
        addDivider(m);
        addItem(m, "Layar Eksternal: Mirror (Cermin)", () -> svc.setExtDisplayMode(false));
        addItem(m, "Tampilan ZUI di Layar Ini (matikan macOS)", () -> {
            try { Settings.Secure.putString(svc.getContentResolver(), KEY_EXT_MACOS, "0"); } catch (Throwable ignored) {}
        });
        showPopupTop(m, dp(8), 290);
    }

    private void showAppMenu() {
        final String pkg = activePkg;
        LinearLayout m = beginPopup();
        if (pkg != null) {
            String label = labelOf(pkg);
            addItem(m, "Pindahkan " + label + " ke Tablet", () -> launchOnDisplay(pkg, Display.DEFAULT_DISPLAY));
            boolean pinned = getPinned().contains(pkg);
            addItem(m, pinned ? "Hapus dari Dock" : "Simpan di Dock", () -> setPinned(pkg, !pinned));
            addDivider(m);
        }
        addItem(m, "Launchpad", this::toggleLaunchpad);
        showPopupTop(m, dp(40), 290);
    }

    private void showWindowMenu(View anchor) {
        final String pkg = activePkg;
        LinearLayout m = beginPopup();
        if (pkg != null) {
            addItem(m, "Pindahkan Jendela ke Tablet", () -> launchOnDisplay(pkg, Display.DEFAULT_DISPLAY));
            addDivider(m);
        }
        addItem(m, "Layar Eksternal: Mirror (Cermin)", () -> svc.setExtDisplayMode(false));
        int[] loc = new int[2];
        try { anchor.getLocationOnScreen(loc); } catch (Throwable ignored) {}
        showPopupTop(m, Math.max(dp(8), loc[0]), 270);
    }

    // --- Dock -------------------------------------------------------------------------------

    private void buildDock() {
        dockRow = new LinearLayout(ctx);
        dockRow.setOrientation(LinearLayout.HORIZONTAL);
        dockRow.setGravity(Gravity.CENTER_VERTICAL);
        dockRow.setPadding(dp(7), 0, dp(7), 0);
        dockDlg = makeOverlay(dockRow, WindowManager.LayoutParams.WRAP_CONTENT, dp(DOCK_H_DP),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, dp(3), panelBackground(18), dp(48),
                false, false, 0f, "LegionMacDockExt");
        dockDlg.show();
    }

    private List<String> getPinned() {
        List<String> out = new ArrayList<>();
        String raw = prefs.getString(PREF_DOCK, null);
        if (raw == null) {
            for (String p : DEFAULT_DOCK) if (isLaunchable(p)) out.add(p);
            return out;
        }
        for (String p : raw.split(",")) {
            p = p.trim();
            if (!p.isEmpty() && !out.contains(p) && isLaunchable(p)) out.add(p);
        }
        return out;
    }

    private void setPinned(String pkg, boolean pin) {
        List<String> cur = getPinned();
        cur.remove(pkg);
        if (pin) cur.add(pkg);
        prefs.edit().putString(PREF_DOCK, TextUtils.join(",", cur)).apply();
        dockSignature = "";
        rebuildDockItems();
    }

    private boolean isLaunchable(String pkg) {
        try {
            return svc.getPackageManager().getLaunchIntentForPackage(pkg) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private void rebuildDockItems() {
        if (dockRow == null) return;
        List<String> pinned = getPinned();
        List<String> extra = new ArrayList<>();
        for (String p : running) {
            if (!pinned.contains(p) && !PKG_FINDER.equals(p)) extra.add(p);
        }
        String sig = pinned + "|" + extra + "|" + running;
        if (sig.equals(dockSignature)) return;
        dockSignature = sig;
        dockRow.removeAllViews();
        addDockApp(PKG_FINDER);
        addDockLaunchpad();
        addDockSeparator();
        for (String p : pinned) {
            if (!PKG_FINDER.equals(p)) addDockApp(p);
        }
        if (!extra.isEmpty()) {
            addDockSeparator();
            for (String p : extra) addDockApp(p);
        }
        if (dockDlg != null && dockDlg.getWindow() != null) {
            dockDlg.getWindow().setLayout(WindowManager.LayoutParams.WRAP_CONTENT, dp(DOCK_H_DP));
        }
    }

    private FrameLayout dockCell() {
        FrameLayout cell = new FrameLayout(ctx);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(50), dp(DOCK_H_DP));
        dockRow.addView(cell, lp);
        GradientDrawable hover = new GradientDrawable();
        hover.setColor(Color.parseColor(lastDark ? "#22FFFFFF" : "#18000000"));
        hover.setCornerRadius(dp(10));
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed}, hover);
        sld.addState(new int[]{android.R.attr.state_hovered}, hover);
        cell.setBackground(sld);
        return cell;
    }

    private void addDockApp(final String pkg) {
        FrameLayout cell = dockCell();
        ImageView iv = new ImageView(ctx);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER);
        ilp.bottomMargin = dp(2);
        cell.addView(iv, ilp);
        Drawable icon = iconOf(pkg);
        if (icon != null) iv.setImageDrawable(icon);
        if (running.contains(pkg)) {
            View dot = new View(ctx);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Color.parseColor(lastDark ? "#E6FFFFFF" : "#CC16161A"));
            dot.setBackground(g);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dp(4), dp(4), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            dlp.bottomMargin = dp(1);
            cell.addView(dot, dlp);
        }
        cell.setContentDescription(labelOf(pkg));
        cell.setOnClickListener(v -> launchOnDisplay(pkg, dispId, v));
        cell.setOnLongClickListener(v -> {
            showDockMenu(v, pkg);
            return true;
        });
    }

    private void addDockLaunchpad() {
        FrameLayout cell = dockCell();
        View iv = new LaunchpadGlyph(ctx);
        cell.addView(iv, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
        cell.setContentDescription("Launchpad");
        cell.setOnClickListener(v -> toggleLaunchpad());
    }

    private void addDockSeparator() {
        View sep = new View(ctx);
        sep.setBackgroundColor(Color.parseColor(lastDark ? "#40FFFFFF" : "#30000000"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, dp(1)), dp(34));
        lp.leftMargin = dp(5);
        lp.rightMargin = dp(5);
        dockRow.addView(sep, lp);
    }

    private void showDockMenu(View anchor, final String pkg) {
        LinearLayout m = beginPopup();
        boolean pinned = getPinned().contains(pkg);
        boolean isRunning = running.contains(pkg);
        addItem(m, "Buka di Layar Ini", () -> launchOnDisplay(pkg, dispId));
        if (isRunning) addItem(m, "Pindahkan ke Tablet", () -> launchOnDisplay(pkg, Display.DEFAULT_DISPLAY));
        if (!PKG_FINDER.equals(pkg)) {
            addDivider(m);
            addItem(m, pinned ? "Hapus dari Dock" : "Simpan di Dock", () -> setPinned(pkg, !pinned));
        }
        int[] loc = new int[2];
        try { anchor.getLocationOnScreen(loc); } catch (Throwable ignored) {}
        int w = dp(230);
        int x = Math.max(dp(8), loc[0] + anchor.getWidth() / 2 - w / 2);
        popDlg = makeOverlay(m, w, WindowManager.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START,
                x, dp(DOCK_H_DP) + dp(12), panelBackground(10), dp(40), false, true, 0f, "LegionMacDockMenuExt");
        popDlg.show();
    }

    // --- Launchpad --------------------------------------------------------------------------

    private void toggleLaunchpad() {
        if (padDlg != null) {
            dismiss(padDlg);
            padDlg = null;
            return;
        }
        if (ctx == null) return;
        List<MacMenuBarService.AppEntry> apps;
        synchronized (svc.cachedApps) {
            apps = new ArrayList<>(svc.cachedApps);
        }
        if (apps.isEmpty()) {
            svc.preloadAppIndexAsync();
            h.postDelayed(() -> { if (padDlg == null && barDlg != null) toggleLaunchpad(); }, 700);
            return;
        }
        Point size = displaySize();
        FrameLayout root = new FrameLayout(ctx);
        root.setOnClickListener(v -> {
            dismiss(padDlg);
            padDlg = null;
        });
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        FrameLayout.LayoutParams svLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        svLp.topMargin = dp(BAR_DP) + dp(28);
        svLp.bottomMargin = dp(72);
        root.addView(sv, svLp);

        int cellW = dp(118);
        int cols = Math.max(4, Math.min(9, (size.x - dp(160)) / cellW));
        GridLayout grid = new GridLayout(ctx);
        grid.setColumnCount(cols);
        FrameLayout gridWrap = new FrameLayout(ctx);
        gridWrap.addView(grid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        sv.addView(gridWrap, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        gridWrap.setOnClickListener(v -> {
            dismiss(padDlg);
            padDlg = null;
        });

        final List<ImageView> views = new ArrayList<>();
        final List<String> pkgs = new ArrayList<>();
        for (MacMenuBarService.AppEntry a : apps) {
            if (a == null || a.pkg == null || pkgs.contains(a.pkg) || "com.legion.macos.menubar".equals(a.pkg)) continue;
            LinearLayout cell = new LinearLayout(ctx);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(dp(6), dp(10), dp(6), dp(10));
            ImageView iv = new ImageView(ctx);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            Drawable cached = iconCache.get(a.pkg);
            if (cached != null) iv.setImageDrawable(cached);
            cell.addView(iv, new LinearLayout.LayoutParams(dp(62), dp(62)));
            TextView tv = new TextView(ctx);
            tv.setText(a.label);
            tv.setTextColor(Color.WHITE);
            tv.setShadowLayer(dp(3), 0, dp(1), Color.parseColor("#99000000"));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            tv.setGravity(Gravity.CENTER_HORIZONTAL);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(cellW - dp(12), ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = dp(6);
            cell.addView(tv, tlp);
            final String pkg = a.pkg;
            cell.setOnClickListener(v -> {
                dismiss(padDlg);
                padDlg = null;
                launchOnDisplay(pkg, dispId);
            });
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = cellW;
            grid.addView(cell, glp);
            views.add(iv);
            pkgs.add(pkg);
        }

        padDlg = makeOverlay(root, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                Gravity.TOP | Gravity.START, 0, 0, new ColorDrawable(Color.parseColor("#33000000")), 0,
                true, false, 0.35f, "LegionLaunchpadExt");
        padDlg.setOnDismissListener(d -> { if (padDlg == d) padDlg = null; });
        padDlg.show();

        final PackageManager pm = svc.getPackageManager();
        new Thread(() -> {
            for (int i = 0; i < pkgs.size(); i++) {
                final String p = pkgs.get(i);
                if (iconCache.containsKey(p)) continue;
                Drawable d = null;
                try { d = pm.getApplicationIcon(p); } catch (Throwable ignored) {}
                if (d == null) continue;
                final Drawable dd = d;
                final ImageView iv = views.get(i);
                h.post(() -> {
                    iconCache.put(p, dd);
                    iv.setImageDrawable(dd);
                });
            }
        }, "ext-launchpad-icons").start();
    }

    // --- Apps -------------------------------------------------------------------------------

    private Drawable iconOf(String pkg) {
        Drawable d = iconCache.get(pkg);
        if (d != null) return d;
        try {
            d = svc.getPackageManager().getApplicationIcon(pkg);
            iconCache.put(pkg, d);
        } catch (Throwable ignored) {}
        return d;
    }

    private String labelOf(String pkg) {
        if (PKG_FINDER.equals(pkg)) return "Finder";
        try {
            PackageManager pm = svc.getPackageManager();
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            if (cs != null && cs.length() > 0) return cs.toString();
        } catch (Throwable ignored) {}
        return pkg;
    }

    private static final String ACTION_MOVE_TASK_TO_DISPLAY = "com.legion.macos.hook.ACTION_MOVE_TASK_TO_DISPLAY";

    /** Display that currently shows an app window of pkg, or -1. */
    private int displayOfPackage(String pkg) {
        try {
            SparseArray<List<AccessibilityWindowInfo>> all = svc.getWindowsOnAllDisplays();
            if (all == null) return -1;
            for (int i = 0; i < all.size(); i++) {
                List<AccessibilityWindowInfo> wins = all.valueAt(i);
                if (wins == null) continue;
                for (AccessibilityWindowInfo w : wins) {
                    if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root == null) continue;
                    CharSequence pc = root.getPackageName();
                    if (pc != null && pkg.equals(pc.toString())) return all.keyAt(i);
                }
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    /**
     * Shows the app on the given display. A window already open on the other display is moved by
     * ZuiMacOSHook in SystemUI through the WM Shell's animated move-to-display transition;
     * otherwise the launcher activity is started there.
     */
    void launchOnDisplay(String pkg, int displayId) {
        launchOnDisplay(pkg, displayId, null);
    }

    /** anchor: Dock icon on displayId that asked for it; a moved window opens just above it. */
    void launchOnDisplay(String pkg, int displayId, View anchor) {
        if (pkg == null || displayId < 0) return;
        int cur = displayOfPackage(pkg);
        if (cur >= 0 && cur != displayId) {
            try {
                Intent m = new Intent(ACTION_MOVE_TASK_TO_DISPLAY);
                m.setPackage("com.android.systemui");
                m.putExtra("pkg", pkg);
                m.putExtra("display", displayId);
                if (anchor != null && anchor.isAttachedToWindow() && displayId == dispId) {
                    int[] loc = new int[2];
                    anchor.getLocationOnScreen(loc);
                    m.putExtra("ax", loc[0] + anchor.getWidth() / 2f);
                    m.putExtra("ay", (float) loc[1]);
                }
                svc.sendBroadcast(m);
                return;
            } catch (Throwable t) {
                Log.w(TAG, "move broadcast err", t);
            }
        }
        try {
            Intent i = svc.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setLaunchDisplayId(displayId);
            svc.startActivity(i, o.toBundle());
        } catch (Throwable t) {
            Log.w(TAG, "launch " + pkg + " on display " + displayId + " err", t);
        }
    }

    private void scanWindows() {
        if (barDlg == null || dispId < 0) return;
        String top = null;
        String focused = null;
        int topLayer = Integer.MIN_VALUE;
        int focusedLayer = Integer.MIN_VALUE;
        boolean topIsFullscreen = false;
        LinkedHashSet<String> now = new LinkedHashSet<>();
        Point size = displaySize();
        try {
            SparseArray<List<AccessibilityWindowInfo>> all = svc.getWindowsOnAllDisplays();
            List<AccessibilityWindowInfo> wins = all != null ? all.get(dispId) : null;
            if (wins != null) {
                Rect b = new Rect();
                for (AccessibilityWindowInfo w : wins) {
                    if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root == null) continue;
                    CharSequence pc = root.getPackageName();
                    if (pc == null) continue;
                    String pkg = pc.toString();
                    if (svc.isIgnoredPackage(pkg) || pkg.equals("com.zui.launcher") || pkg.equals("com.zui.desktoplauncher")) continue;
                    now.add(pkg);
                    int layer = w.getLayer();
                    if (layer > topLayer) {
                        topLayer = layer;
                        top = pkg;
                        w.getBoundsInScreen(b);
                        topIsFullscreen = b.left <= 0 && b.top <= 0 && b.width() >= size.x && b.height() >= size.y;
                    }
                    if ((w.isFocused() || w.isActive()) && layer > focusedLayer) {
                        focusedLayer = layer;
                        focused = pkg;
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "scan err", t);
        }
        // keep Dock order stable: known apps keep their slot, new ones are appended
        running.retainAll(now);
        running.addAll(now);
        String act = focused != null ? focused : top;
        activePkg = act;
        if (tvApp != null) tvApp.setText(act != null ? labelOf(act) : "Finder");
        setHiddenForFullscreen(topIsFullscreen || presentationShown());
        rebuildDockItems();
    }

    private boolean presentationShown() {
        try {
            return dispId > 0 && Settings.Global.getInt(svc.getContentResolver(), KEY_EXT_PRESENTATION, 0) == dispId;
        } catch (Throwable t) {
            return false;
        }
    }

    private void setHiddenForFullscreen(boolean hide) {
        if (hide == hiddenForFullscreen) return;
        hiddenForFullscreen = hide;
        try {
            if (hide) {
                if (barDlg != null) barDlg.hide();
                if (dockDlg != null) dockDlg.hide();
            } else {
                if (barDlg != null) barDlg.show();
                if (dockDlg != null) dockDlg.show();
            }
        } catch (Throwable ignored) {}
    }

    /** Launchpad glyph: 3x3 rounded tiles in macOS Launchpad colours. */
    private static final class LaunchpadGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private static final int[] COLORS = {
                0xFFFF5F57, 0xFFFEBC2E, 0xFF28C840,
                0xFF0A84FF, 0xFFBF5AF2, 0xFFFF9F0A,
                0xFF64D2FF, 0xFFFF375F, 0xFF30D158};

        LaunchpadGlyph(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), hh = getHeight();
            float s = Math.min(w, hh);
            float ox = (w - s) / 2f, oy = (hh - s) / 2f;
            p.setColor(0xFF2C2C34);
            canvas.drawRoundRect(new RectF(ox, oy, ox + s, oy + s), s * 0.23f, s * 0.23f, p);
            float pad = s * 0.18f, gap = s * 0.07f;
            float cell = (s - 2 * pad - 2 * gap) / 3f;
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    p.setColor(COLORS[r * 3 + c]);
                    float x = ox + pad + c * (cell + gap);
                    float y = oy + pad + r * (cell + gap);
                    canvas.drawRoundRect(new RectF(x, y, x + cell, y + cell), cell * 0.3f, cell * 0.3f, p);
                }
            }
        }
    }
}
