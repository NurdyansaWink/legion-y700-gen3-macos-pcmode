package com.legion.macos.menubar;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Looper;
import android.os.Parcel;
import android.os.StrictMode;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MacMenuBarService extends AccessibilityService {
    private static final String TAG = "MacMenuBar";
    private static final String PKG_MATERIAL_FILES = "me.zhanghai.android.files";
    private static final String CLS_MATERIAL_FILES = "me.zhanghai.android.files.filelist.FileListActivity";
    private static final String PKG_GOOGLE_FILES = "com.google.android.apps.nbu.files";
    private static final String KEY_PC_MODE_DPI = "legion_pc_mode_dpi";
    private static final int DEFAULT_PC_MODE_DPI = 360;
    private static final int TABLET_BASELINE_DPI = 440;
    private volatile int lastAppliedDpi = -1;

    private WindowManager wm;
    private LinearLayout barRoot;
    private WindowManager.LayoutParams barParams;
    private LinearLayout popupMenu;
    private WindowManager.LayoutParams popupParams;
    private String activePopupTag = null;

    private TextView tvAppName;
    private TextView tvMenuFile;
    private TextView tvMenuView;
    private TextView tvMenuWindow;
    private TextView tvBatteryPct;
    private TextView tvClock;
    private BatteryPillView batteryView;
    private WifiIconView wifiView;
    private RotateIconView rotateView;
    private boolean isCompactPortrait = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean isBarAttached = false;
    private boolean isPopupAttached = false;
    private boolean darkWallpaper = true;
    private String currentAppName = "Finder";

    private final BroadcastReceiver sysReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            String act = intent.getAction();
            if (Intent.ACTION_TIME_TICK.equals(act) || Intent.ACTION_TIME_CHANGED.equals(act) || Intent.ACTION_DATE_CHANGED.equals(act)) {
                updateClock();
            } else if (Intent.ACTION_BATTERY_CHANGED.equals(act)) {
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 100);
                int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                int pct = Math.max(0, Math.min(100, (level * 100) / Math.max(1, scale)));
                boolean charging = (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL);
                updateBattery(pct, charging);
            } else if (ConnectivityManager.CONNECTIVITY_ACTION.equals(act)) {
                updateWifi();
            } else if (Intent.ACTION_USER_PRESENT.equals(act) || Intent.ACTION_SCREEN_OFF.equals(act) || Intent.ACTION_SCREEN_ON.equals(act)) {
                refreshPcModeVisibility();
                refreshActiveAppFromWindows(null);
            }
        }
    };

    private final ContentObserver pcModeObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean selfChange) {
            syncPcModeDensity(false);
            refreshPcModeVisibility();
            updateRotateIndicator();
        }
    };

    private final Runnable periodicRefresh = new Runnable() {
        @Override
        public void run() {
            syncPcModeDensity(false);
            refreshPcModeVisibility();
            refreshActiveAppFromWindows(null);
            updateClock();
            updateWifi();
            updateRotateIndicator();
            handler.postDelayed(this, 1500);
        }
    };

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        // Allow file:// directory intents when opening specific folders in Material Files
        try {
            StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        } catch (Throwable ignored) {}

        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        buildBarUi();

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(sysReceiver, f);

        try {
            getContentResolver().registerContentObserver(Settings.System.getUriFor("zui_pc_mode"), false, pcModeObserver);
            getContentResolver().registerContentObserver(Settings.System.getUriFor(KEY_PC_MODE_DPI), false, pcModeObserver);
            getContentResolver().registerContentObserver(Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, pcModeObserver);
        } catch (Throwable t) {
            Log.w(TAG, "Observer err", t);
        }

        syncPcModeDensity(true);
        refreshPcModeVisibility();
        applyResponsiveLayout();
        updateClock();
        updateWifi();
        updateRotateIndicator();
        Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (bat != null) sysReceiver.onReceive(this, bat);
        handler.postDelayed(periodicRefresh, 3000);
        Log.i(TAG, "MacMenuBarService v2.1.1 connected (Auto-DPI PC Mode active)");
    }

    private boolean isRawPcModeOn() {
        try {
            return Settings.System.getInt(getContentResolver(), "zui_pc_mode", 0) == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    private int getPreferredPcModeDpi() {
        try {
            int v = Settings.System.getInt(getContentResolver(), KEY_PC_MODE_DPI, DEFAULT_PC_MODE_DPI);
            if (v < 300 || v > 480) return DEFAULT_PC_MODE_DPI;
            return v;
        } catch (Throwable t) {
            return DEFAULT_PC_MODE_DPI;
        }
    }

    private int getCurrentForcedDensity() {
        try {
            String s = Settings.Secure.getString(getContentResolver(), "display_density_forced");
            if (s != null && !s.isEmpty()) return Integer.parseInt(s.trim());
        } catch (Throwable ignored) {}
        try {
            return getResources().getDisplayMetrics().densityDpi;
        } catch (Throwable ignored) {
            return TABLET_BASELINE_DPI;
        }
    }

    private void setPreferredPcModeDpi(int dpi) {
        try {
            Settings.System.putInt(getContentResolver(), KEY_PC_MODE_DPI, dpi);
            syncPcModeDensity(true);
            Toast.makeText(this, "Skala PC Mode: " + dpi + " dpi", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Log.e(TAG, "setPreferredPcModeDpi err", t);
            Toast.makeText(this, "Gagal mengatur skala DPI", Toast.LENGTH_SHORT).show();
        }
    }

    private void syncPcModeDensity(boolean force) {
        try {
            boolean pc = isRawPcModeOn();
            int desired = pc ? getPreferredPcModeDpi() : TABLET_BASELINE_DPI;
            int actual = getCurrentForcedDensity();
            if (!force && desired == lastAppliedDpi && actual == desired) return;
            if (actual == desired) {
                lastAppliedDpi = desired;
                return;
            }
            applyDisplayDensity(desired);
        } catch (Throwable t) {
            Log.e(TAG, "syncPcModeDensity err", t);
        }
    }

    private static final int TX_SET_FORCED_DISPLAY_DENSITY_FOR_USER = 12; // Verified from TB321FU ZUI 17.5 framework.jar classes4.dex

    private void applyDisplayDensity(int targetDpi) {
        Parcel data = null;
        Parcel reply = null;
        try {
            Class<?> wmg = Class.forName("android.view.WindowManagerGlobal");
            Object iwm = wmg.getMethod("getWindowManagerService").invoke(null);
            if (!(iwm instanceof IInterface)) {
                Log.w(TAG, "WindowManagerService not IInterface: " + iwm);
                return;
            }
            IBinder binder = ((IInterface) iwm).asBinder();
            data = Parcel.obtain();
            reply = Parcel.obtain();
            data.writeInterfaceToken("android.view.IWindowManager");
            data.writeInt(0);          // displayId = DEFAULT_DISPLAY
            data.writeInt(targetDpi);  // density
            data.writeInt(0);          // userId = 0
            binder.transact(TX_SET_FORCED_DISPLAY_DENSITY_FOR_USER, data, reply, 0);
            reply.readException();
            lastAppliedDpi = targetDpi;
            Log.i(TAG, "Applied display density=" + targetDpi + " via IBinder.transact (pcMode=" + isRawPcModeOn() + ")");
        } catch (Throwable t) {
            Log.w(TAG, "applyDisplayDensity(" + targetDpi + ") failed: " + t);
        } finally {
            if (reply != null) try { reply.recycle(); } catch (Throwable ignored) {}
            if (data != null) try { data.recycle(); } catch (Throwable ignored) {}
        }
    }

    private boolean isPcModeActive() {
        try {
            KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            if (km != null && km.isKeyguardLocked()) return false;
            return Settings.System.getInt(getContentResolver(), "zui_pc_mode", 0) == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean isAutoRotateOn() {
        try {
            return Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean isPortraitNow() {
        try {
            Configuration cfg = getResources().getConfiguration();
            return cfg.orientation == Configuration.ORIENTATION_PORTRAIT || cfg.screenHeightDp > cfg.screenWidthDp;
        } catch (Throwable t) {
            return false;
        }
    }

    private void togglePortraitLandscape() {
        try {
            boolean wantLandscape = isPortraitNow();
            Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            Settings.System.putInt(getContentResolver(), Settings.System.USER_ROTATION,
                    wantLandscape ? Surface.ROTATION_90 : Surface.ROTATION_0);
            updateRotateIndicator();
        } catch (Throwable t) {
            Toast.makeText(this, "Izin WRITE_SETTINGS diperlukan untuk rotasi", Toast.LENGTH_SHORT).show();
        }
    }

    private void setOrientationExplicit(boolean portrait) {
        try {
            Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            Settings.System.putInt(getContentResolver(), Settings.System.USER_ROTATION,
                    portrait ? Surface.ROTATION_0 : Surface.ROTATION_90);
            updateRotateIndicator();
        } catch (Throwable t) {
            Toast.makeText(this, "Gagal mengatur orientasi layar", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleAutoRotate() {
        try {
            boolean next = !isAutoRotateOn();
            Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, next ? 1 : 0);
            updateRotateIndicator();
            Toast.makeText(this, next ? "Auto-Rotate Aktif" : "Auto-Rotate Dikunci", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Izin WRITE_SETTINGS diperlukan", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean shouldAutoHideForFullscreenOrTopWindow() {
        try {
            List<AccessibilityWindowInfo> wins = getWindows();
            if (wins == null) return false;
            int topGuardPx = dp(48);
            Rect r = new Rect();
            for (AccessibilityWindowInfo w : wins) {
                if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;
                CharSequence pkgCs = root.getPackageName();
                root.recycle();
                if (pkgCs == null) continue;
                String pkg = pkgCs.toString();
                if (isIgnoredPackage(pkg)) continue;
                if ("com.zui.desktoplauncher".equals(pkg) || "com.zui.launcher".equals(pkg)) continue;

                w.getBoundsInScreen(r);
                if (r.isEmpty() || r.width() < dp(120) || r.height() < dp(120)) continue;
                if (r.top < topGuardPx) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void refreshPcModeVisibility() {
        boolean active = isPcModeActive() && !shouldAutoHideForFullscreenOrTopWindow();
        if (active && !isBarAttached) {
            try {
                wm.addView(barRoot, barParams);
                isBarAttached = true;
            } catch (Throwable t) {
                Log.e(TAG, "addView failed", t);
            }
        } else if (!active && isBarAttached) {
            dismissPopup();
            try {
                wm.removeView(barRoot);
                isBarAttached = false;
            } catch (Throwable ignored) {}
        }
    }

    private void buildBarUi() {
        barRoot = new LinearLayout(this);
        barRoot.setOrientation(LinearLayout.HORIZONTAL);
        barRoot.setGravity(Gravity.CENTER_VERTICAL);
        barRoot.setPadding(dp(12), 0, dp(12), 0);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#D916161C"));
        barRoot.setBackground(bg);

        // Left group: Apple logo + Active App Name + macOS Menu Items
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.HORIZONTAL);
        left.setGravity(Gravity.CENTER_VERTICAL);

        AppleLogoView appleLogo = new AppleLogoView(this);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(26), dp(22));
        logoLp.rightMargin = dp(6);
        appleLogo.setLayoutParams(logoLp);
        appleLogo.setOnClickListener(v -> toggleAppleMenu());
        left.addView(appleLogo);

        tvAppName = makeMenuText("Finder", true);
        tvAppName.setSingleLine(true);
        tvAppName.setEllipsize(TextUtils.TruncateAt.END);
        tvAppName.setOnClickListener(v -> openFinder(null));
        left.addView(tvAppName);

        tvMenuFile = makeMenuText("File", false);
        tvMenuFile.setOnClickListener(v -> toggleFileMenu());
        left.addView(tvMenuFile);

        tvMenuView = makeMenuText("View", false);
        tvMenuView.setOnClickListener(v -> toggleViewMenu());
        left.addView(tvMenuView);

        tvMenuWindow = makeMenuText("Window", false);
        tvMenuWindow.setOnClickListener(v -> toggleWindowMenu());
        left.addView(tvMenuWindow);

        barRoot.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        // Right group: Spotlight + Quick Rotate + Control Center + Wi-Fi + Battery + Clock
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setGravity(Gravity.CENTER_VERTICAL);

        SpotlightIconView spotIcon = new SpotlightIconView(this);
        LinearLayout.LayoutParams spotLp = new LinearLayout.LayoutParams(dp(22), dp(19));
        spotLp.rightMargin = dp(8);
        spotIcon.setLayoutParams(spotLp);
        spotIcon.setOnClickListener(v -> openLaunchpad());
        right.addView(spotIcon);

        rotateView = new RotateIconView(this);
        LinearLayout.LayoutParams rotLp = new LinearLayout.LayoutParams(dp(22), dp(19));
        rotLp.rightMargin = dp(8);
        rotateView.setLayoutParams(rotLp);
        rotateView.setOnClickListener(v -> togglePortraitLandscape());
        right.addView(rotateView);

        ControlCenterIconView ccIcon = new ControlCenterIconView(this);
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(dp(22), dp(19));
        ccLp.rightMargin = dp(8);
        ccIcon.setLayoutParams(ccLp);
        ccIcon.setOnClickListener(v -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS));
        right.addView(ccIcon);

        wifiView = new WifiIconView(this);
        LinearLayout.LayoutParams wifiLp = new LinearLayout.LayoutParams(dp(20), dp(17));
        wifiLp.rightMargin = dp(8);
        wifiView.setLayoutParams(wifiLp);
        wifiView.setOnClickListener(v -> openSettings("android.settings.WIFI_SETTINGS"));
        right.addView(wifiView);

        tvBatteryPct = new TextView(this);
        tvBatteryPct.setTextColor(Color.parseColor("#E6FFFFFF"));
        tvBatteryPct.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvBatteryPct.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams bpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bpLp.rightMargin = dp(4);
        right.addView(tvBatteryPct, bpLp);

        batteryView = new BatteryPillView(this);
        LinearLayout.LayoutParams batLp = new LinearLayout.LayoutParams(dp(24), dp(14));
        batLp.rightMargin = dp(10);
        batteryView.setLayoutParams(batLp);
        right.addView(batteryView);

        tvClock = new TextView(this);
        tvClock.setTextColor(Color.parseColor("#F5FFFFFF"));
        tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tvClock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvClock.setOnClickListener(v -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS));
        right.addView(tvClock);

        barRoot.addView(right, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        barParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                dp(26),
                type,
                flags,
                PixelFormat.TRANSLUCENT);
        barParams.gravity = Gravity.TOP | Gravity.START;
        barParams.x = 0;
        barParams.y = 0;
    }

    private TextView makeMenuText(String label, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.parseColor(bold ? "#FFFFFFFF" : "#DEFFFFFF"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        tv.setPadding(dp(8), dp(2), dp(8), dp(2));
        tv.setGravity(Gravity.CENTER_VERTICAL);
        return tv;
    }

    private boolean beginPopup(String tag, int xDp, int widthDp) {
        if (isPopupAttached) {
            boolean same = tag.equals(activePopupTag);
            dismissPopup();
            if (same) return false;
        }
        activePopupTag = tag;
        popupMenu = new LinearLayout(this);
        popupMenu.setOrientation(LinearLayout.VERTICAL);
        popupMenu.setPadding(dp(5), dp(5), dp(5), dp(5));

        GradientDrawable card = new GradientDrawable();
        card.setColor(Color.parseColor("#F2202026"));
        card.setCornerRadius(dp(11));
        card.setStroke(dp(1), Color.parseColor("#3DFFFFFF"));
        popupMenu.setBackground(card);
        popupMenu.setElevation(dp(12));

        popupParams = new WindowManager.LayoutParams(
                dp(widthDp),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        popupParams.gravity = Gravity.TOP | Gravity.START;
        popupParams.x = dp(xDp);
        popupParams.y = dp(30);
        return true;
    }

    private void showPopup() {
        popupMenu.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_OUTSIDE) {
                dismissPopup();
                return true;
            }
            return false;
        });
        try {
            wm.addView(popupMenu, popupParams);
            isPopupAttached = true;
        } catch (Throwable t) {
            Log.e(TAG, "popup failed", t);
            activePopupTag = null;
        }
    }

    private void toggleAppleMenu() {
        if (!beginPopup("apple", 10, 245)) return;
        addPopupItem("Tentang Legion Mac (TB321FU)", () ->
                Toast.makeText(this, "Legion Tab Y700 Gen 3 • ZUI 17.5 macOS v2.0", Toast.LENGTH_SHORT).show());
        addPopupDivider();
        addPopupItem("System Settings...", () -> openSettings(Settings.ACTION_SETTINGS));
        addPopupItem("Finder (Material Files)", () -> openFinder(null));
        addPopupItem("Launchpad (Semua Aplikasi)", this::openLaunchpad);
        addPopupItem("Terminal (Termux)", () -> launchPackage("com.termux"));
        addPopupDivider();
        addPopupItem(isPortraitNow() ? "Putar ke Landscape" : "Putar ke Portrait", this::togglePortraitLandscape);
        addPopupItem(isAutoRotateOn() ? "Auto-Rotate: Aktif (Matikan)" : "Auto-Rotate: Mati (Aktifkan)", this::toggleAutoRotate);
        addPopupItem(darkWallpaper ? "Wallpaper: Sonoma Light" : "Wallpaper: Sonoma Dark", () -> applyWallpaper(!darkWallpaper));
        addPopupItem("Control Center", () -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS));
        addPopupDivider();
        addPopupItem("Kunci Layar", () -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN));
        showPopup();
    }

    private void toggleFileMenu() {
        if (!beginPopup("file", 96, 235)) return;
        addPopupItem("Buka Finder (Material Files)", () -> openFinder(null));
        addPopupDivider();
        addPopupItem("Folder Download", () -> openFinder("/storage/emulated/0/Download"));
        addPopupItem("Folder Documents", () -> openFinder("/storage/emulated/0/Documents"));
        addPopupItem("Folder Pictures", () -> openFinder("/storage/emulated/0/Pictures"));
        addPopupItem("Penyimpanan Internal", () -> openFinder("/storage/emulated/0"));
        addPopupDivider();
        addPopupItem("Files by Google (Cadangan)", () -> launchPackage(PKG_GOOGLE_FILES));
        showPopup();
    }

    private void toggleViewMenu() {
        if (!beginPopup("view", 142, 255)) return;
        addPopupItem("Mode Portrait (Vertikal)", () -> setOrientationExplicit(true));
        addPopupItem("Mode Landscape (Horizontal)", () -> setOrientationExplicit(false));
        addPopupItem(isAutoRotateOn() ? "✓ Auto-Rotate Aktif" : "Auto-Rotate Mati (Aktifkan)", this::toggleAutoRotate);
        addPopupDivider();
        int curDpi = getPreferredPcModeDpi();
        addPopupItem((curDpi == 340 ? "✓ " : "") + "Skala PC: 340 dpi (Padat 13\")", () -> setPreferredPcModeDpi(340));
        addPopupItem((curDpi == 360 ? "✓ " : "") + "Skala PC: 360 dpi (Seimbang)", () -> setPreferredPcModeDpi(360));
        addPopupItem((curDpi == 380 ? "✓ " : "") + "Skala PC: 380 dpi (Sedang)", () -> setPreferredPcModeDpi(380));
        addPopupItem((curDpi == 400 ? "✓ " : "") + "Skala PC: 400 dpi (Native)", () -> setPreferredPcModeDpi(400));
        addPopupItem((curDpi == 440 ? "✓ " : "") + "Skala PC: 440 dpi (Bawaan ZUI)", () -> setPreferredPcModeDpi(440));
        addPopupDivider();
        addPopupItem("Wallpaper: Sonoma Dark", () -> applyWallpaper(true));
        addPopupItem("Wallpaper: Sonoma Light", () -> applyWallpaper(false));
        showPopup();
    }

    private void toggleWindowMenu() {
        int x = isCompactPortrait ? 110 : 192;
        if (!beginPopup("window", x, 245)) return;
        addPopupItem("Mission Control (Recent Apps)", () -> performGlobalAction(GLOBAL_ACTION_RECENTS));
        addPopupItem("Tampilkan Desktop (Home)", () -> performGlobalAction(GLOBAL_ACTION_HOME));
        addPopupDivider();
        addPopupItem(isPortraitNow() ? "Putar ke Landscape" : "Putar ke Portrait", this::togglePortraitLandscape);
        addPopupItem(isAutoRotateOn() ? "✓ Auto-Rotate Aktif" : "Aktifkan Auto-Rotate", this::toggleAutoRotate);
        int curDpi = getPreferredPcModeDpi();
        addPopupItem(curDpi == 360 ? "✓ Skala PC: 360 dpi (Beralih 440)" : "Aktifkan Skala PC: 360 dpi",
                () -> setPreferredPcModeDpi(curDpi == 360 ? 440 : 360));
        addPopupDivider();
        addPopupItem("Navigasi Kembali (Back)", () -> performGlobalAction(GLOBAL_ACTION_BACK));
        addPopupItem("Launchpad (Semua Aplikasi)", this::openLaunchpad);
        showPopup();
    }

    private void addPopupItem(String text, Runnable action) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#F5FFFFFF"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setPadding(dp(10), dp(7), dp(10), dp(7));

        GradientDrawable pressedBg = new GradientDrawable();
        pressedBg.setColor(Color.parseColor("#0A84FF"));
        pressedBg.setCornerRadius(dp(6));
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed}, pressedBg);
        tv.setBackground(sld);
        tv.setClickable(true);
        tv.setOnClickListener(v -> {
            dismissPopup();
            action.run();
        });
        popupMenu.addView(tv);
    }

    private void addPopupDivider() {
        View d = new View(this);
        d.setBackgroundColor(Color.parseColor("#2BFFFFFF"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(4);
        lp.leftMargin = dp(6);
        lp.rightMargin = dp(6);
        popupMenu.addView(d, lp);
    }

    private void dismissPopup() {
        if (isPopupAttached && popupMenu != null) {
            try { wm.removeView(popupMenu); } catch (Throwable ignored) {}
            isPopupAttached = false;
        }
        activePopupTag = null;
    }

    private void openFinder(String folderPath) {
        try {
            if (folderPath != null) {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setComponent(new ComponentName(PKG_MATERIAL_FILES, CLS_MATERIAL_FILES));
                i.setDataAndType(Uri.fromFile(new File(folderPath)), "resource/folder");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            }
            Intent i = getPackageManager().getLaunchIntentForPackage(PKG_MATERIAL_FILES);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            }
        } catch (Throwable t) {
            Log.w(TAG, "Material Files launch fallback", t);
        }
        launchPackage(PKG_GOOGLE_FILES);
    }

    private void openLaunchpad() {
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName("com.zui.desktoplauncher", "com.zui.desktoplauncher.workmode.pcallapps.PcAllAppsActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            performGlobalAction(GLOBAL_ACTION_HOME);
        }
    }

    private void openSettings(String action) {
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {}
    }

    private void launchPackage(String pkg) {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            }
        } catch (Throwable ignored) {}
    }

    private void applyWallpaper(boolean dark) {
        darkWallpaper = dark;
        final String path = dark
                ? "/sdcard/Pictures/macOS_Wallpapers/Sonoma-dark-2560x1600.jpg"
                : "/sdcard/Pictures/macOS_Wallpapers/Sonoma-light-2560x1600.jpg";
        new Thread(() -> {
            try {
                File f = new File(path);
                if (f.exists()) {
                    Bitmap bmp = BitmapFactory.decodeFile(path);
                    WallpaperManager.getInstance(this).setBitmap(bmp, null, true,
                            WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
                }
            } catch (Throwable t) {
                Log.e(TAG, "wallpaper err", t);
            }
        }).start();
    }

    private void applyResponsiveLayout() {
        try {
            Configuration cfg = getResources().getConfiguration();
            boolean compact = cfg.screenWidthDp < 700 || cfg.orientation == Configuration.ORIENTATION_PORTRAIT;
            isCompactPortrait = compact;
            if (tvMenuFile != null) tvMenuFile.setVisibility(compact ? View.GONE : View.VISIBLE);
            if (tvMenuView != null) tvMenuView.setVisibility(compact ? View.GONE : View.VISIBLE);
            if (tvAppName != null) tvAppName.setMaxWidth(dp(compact ? 140 : 260));
            if (barRoot != null) barRoot.setPadding(dp(compact ? 8 : 12), 0, dp(compact ? 8 : 12), 0);
            if (barParams != null) {
                int wantH = dp(cfg.densityDpi <= 380 ? 28 : 26);
                if (barParams.height != wantH) {
                    barParams.height = wantH;
                    if (isBarAttached && barRoot != null) {
                        try { wm.updateViewLayout(barRoot, barParams); } catch (Throwable ignored) {}
                    }
                }
            }
            updateClock();
            updateRotateIndicator();
        } catch (Throwable ignored) {}
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        dismissPopup();
        handler.post(this::applyResponsiveLayout);
    }

    private void updateClock() {
        if (tvClock == null) return;
        String pattern = isCompactPortrait ? "d MMM  HH.mm" : "EEE d MMM  HH.mm";
        SimpleDateFormat fmt = new SimpleDateFormat(pattern, new Locale("id", "ID"));
        tvClock.setText(fmt.format(new Date()));
    }

    private void updateBattery(int pct, boolean charging) {
        if (tvBatteryPct != null) tvBatteryPct.setText(pct + "%");
        if (batteryView != null) batteryView.setState(pct, charging);
    }

    private void updateRotateIndicator() {
        if (rotateView != null) {
            rotateView.setState(isPortraitNow(), isAutoRotateOn());
        }
    }

    private void updateWifi() {
        if (wifiView == null) return;
        boolean connected = false;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network net = cm.getActiveNetwork();
            if (net != null) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                connected = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            }
        } catch (Throwable ignored) {}
        wifiView.setConnected(connected);
    }

    private boolean isIgnoredPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return true;
        String p = pkg.toLowerCase(Locale.US);
        return p.equals("com.android.systemui")
                || p.equals("com.legion.macos.menubar")
                || p.equals("com.lenovo.penservice")
                || p.equals("com.zui.stylus")
                || p.equals("com.zui.pen")
                || p.equals("com.zui.screenshot")
                || p.equals("com.zui.floatball")
                || p.equals("com.zui.edge")
                || p.equals("android")
                || p.contains("penservice")
                || p.contains("stylus")
                || p.contains("inputmethod")
                || p.contains("keyboard")
                || p.contains("floatball")
                || p.contains("screenshot");
    }

    private void refreshActiveAppFromWindows(AccessibilityEvent fallbackEvent) {
        String resolvedPkg = null;
        String resolvedWinTitle = null;
        try {
            List<AccessibilityWindowInfo> wins = getWindows();
            if (wins != null) {
                int bestLayer = Integer.MIN_VALUE;
                String bestFocusedPkg = null;
                String bestFocusedTitle = null;
                int bestFocusedLayer = Integer.MIN_VALUE;
                for (AccessibilityWindowInfo w : wins) {
                    if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root == null) continue;
                    CharSequence pkgCs = root.getPackageName();
                    root.recycle();
                    if (pkgCs == null) continue;
                    String pkg = pkgCs.toString();
                    if (isIgnoredPackage(pkg)) continue;
                    String wTitle = w.getTitle() != null ? w.getTitle().toString() : null;
                    int layer = w.getLayer();
                    if (w.isFocused() || w.isActive()) {
                        if (layer >= bestFocusedLayer) {
                            bestFocusedLayer = layer;
                            bestFocusedPkg = pkg;
                            bestFocusedTitle = wTitle;
                        }
                    } else if (layer >= bestLayer) {
                        bestLayer = layer;
                        resolvedPkg = pkg;
                        resolvedWinTitle = wTitle;
                    }
                }
                if (bestFocusedPkg != null) {
                    resolvedPkg = bestFocusedPkg;
                    resolvedWinTitle = bestFocusedTitle;
                }
            }
        } catch (Throwable ignored) {}

        if (resolvedPkg == null && fallbackEvent != null
                && fallbackEvent.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && fallbackEvent.getPackageName() != null) {
            String evPkg = fallbackEvent.getPackageName().toString();
            if (!isIgnoredPackage(evPkg)) resolvedPkg = evPkg;
        }
        if (resolvedPkg == null) return;

        String label = "Finder";
        if (PKG_MATERIAL_FILES.equals(resolvedPkg)) {
            label = "Finder";
        } else if (!resolvedPkg.equals("com.zui.desktoplauncher") && !resolvedPkg.equals("com.zui.launcher")) {
            if ("com.google.android.googlequicksearchbox".equals(resolvedPkg)
                    && resolvedWinTitle != null
                    && resolvedWinTitle.toLowerCase(Locale.US).contains("gemini")) {
                label = "Gemini";
            } else {
                try {
                    PackageManager pm = getPackageManager();
                    ApplicationInfo ai = pm.getApplicationInfo(resolvedPkg, 0);
                    CharSequence cs = pm.getApplicationLabel(ai);
                    if (cs != null && cs.length() > 0) label = cs.toString();
                } catch (Throwable ignored) {}
            }
        }
        if (!label.equals(currentAppName)) {
            currentAppName = label;
            final String show = label;
            handler.post(() -> {
                if (tvAppName != null) tvAppName.setText(show);
            });
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        refreshPcModeVisibility();
        refreshActiveAppFromWindows(event);
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        handler.removeCallbacks(periodicRefresh);
        try { unregisterReceiver(sysReceiver); } catch (Throwable ignored) {}
        try { getContentResolver().unregisterContentObserver(pcModeObserver); } catch (Throwable ignored) {}
        dismissPopup();
        if (isBarAttached && barRoot != null) {
            try { wm.removeView(barRoot); } catch (Throwable ignored) {}
            isBarAttached = false;
        }
        super.onDestroy();
    }

    private static class AppleLogoView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        AppleLogoView(Context c) { super(c); p.setColor(Color.WHITE); p.setStyle(Paint.Style.FILL); }
        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h) * 0.72f;
            float ox = (w - s) / 2f, oy = (h - s) / 2f;
            canvas.save();
            canvas.translate(ox, oy);
            float u = s / 24f;
            Path leaf = new Path();
            leaf.moveTo(15.2f * u, 2.2f * u);
            leaf.cubicTo(13.2f * u, 2.5f * u, 11.7f * u, 4.3f * u, 11.9f * u, 6.2f * u);
            leaf.cubicTo(13.9f * u, 6.3f * u, 15.5f * u, 4.4f * u, 15.2f * u, 2.2f * u);
            leaf.close();
            canvas.drawPath(leaf, p);
            Path body = new Path();
            body.moveTo(18.6f * u, 13.0f * u);
            body.cubicTo(18.6f * u, 10.6f * u, 20.6f * u, 9.4f * u, 20.7f * u, 9.3f * u);
            body.cubicTo(19.5f * u, 7.6f * u, 17.7f * u, 7.4f * u, 17.1f * u, 7.3f * u);
            body.cubicTo(15.6f * u, 7.1f * u, 14.1f * u, 8.2f * u, 13.3f * u, 8.2f * u);
            body.cubicTo(12.5f * u, 8.2f * u, 11.3f * u, 7.3f * u, 10.0f * u, 7.3f * u);
            body.cubicTo(8.3f * u, 7.3f * u, 6.7f * u, 8.3f * u, 5.8f * u, 9.9f * u);
            body.cubicTo(4.0f * u, 13.0f * u, 5.3f * u, 17.6f * u, 7.1f * u, 20.1f * u);
            body.cubicTo(7.9f * u, 21.3f * u, 9.0f * u, 22.7f * u, 10.3f * u, 22.6f * u);
            body.cubicTo(11.6f * u, 22.6f * u, 12.1f * u, 21.8f * u, 13.6f * u, 21.8f * u);
            body.cubicTo(15.1f * u, 21.8f * u, 15.5f * u, 22.6f * u, 16.9f * u, 22.6f * u);
            body.cubicTo(18.3f * u, 22.6f * u, 19.2f * u, 21.3f * u, 20.0f * u, 20.1f * u);
            body.cubicTo(21.0f * u, 18.7f * u, 21.4f * u, 17.3f * u, 21.4f * u, 17.2f * u);
            body.cubicTo(21.3f * u, 17.2f * u, 18.6f * u, 16.1f * u, 18.6f * u, 13.0f * u);
            body.close();
            canvas.drawPath(body, p);
            canvas.restore();
        }
    }

    private static class SpotlightIconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        SpotlightIconView(Context c) { super(c); p.setColor(Color.parseColor("#E8FFFFFF")); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); }
        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            p.setStrokeWidth(Math.max(1.8f, s * 0.11f));
            float r = s * 0.27f;
            float cx = w * 0.44f, cy = h * 0.44f;
            canvas.drawCircle(cx, cy, r, p);
            canvas.drawLine(cx + r * 0.72f, cy + r * 0.72f, cx + r * 1.48f, cy + r * 1.48f, p);
        }
    }

    /** Crisp macOS-style Screen Rotation toggle icon (highlights soft cyan when Auto-Rotate is ON). */
    private static class RotateIconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcRect = new RectF();
        private boolean autoRotate = false;
        private boolean portrait = false;

        RotateIconView(Context c) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        void setState(boolean isPort, boolean isAuto) {
            if (this.portrait != isPort || this.autoRotate != isAuto) {
                this.portrait = isPort;
                this.autoRotate = isAuto;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            p.setColor(autoRotate ? Color.parseColor("#64D2FF") : Color.parseColor("#E8FFFFFF"));
            p.setStrokeWidth(Math.max(1.5f, s * 0.095f));
            float r = s * 0.34f;
            float cx = w * 0.5f, cy = h * 0.5f;
            arcRect.set(cx - r, cy - r, cx + r, cy + r);
            // Smooth 270-degree rotation arc ending cleanly at 3 o'clock
            canvas.drawArc(arcRect, 40f, 275f, false, p);
            // Crisp tangent arrow head at ~315 deg (top-right)
            float rad = (float) Math.toRadians(315.0);
            float ax = cx + r * (float) Math.cos(rad);
            float ay = cy + r * (float) Math.sin(rad);
            float a = s * 0.16f;
            canvas.drawLine(ax, ay, ax - a * 1.0f, ay - a * 0.10f, p);
            canvas.drawLine(ax, ay, ax - a * 0.12f, ay - a * 0.95f, p);
            // Clean minimal tablet orientation outline in center
            p.setStrokeWidth(Math.max(1.2f, s * 0.08f));
            float rw = portrait ? s * 0.14f : s * 0.24f;
            float rh = portrait ? s * 0.24f : s * 0.14f;
            canvas.drawRoundRect(new RectF(cx - rw / 2f, cy - rh / 2f, cx + rw / 2f, cy + rh / 2f), 2f, 2f, p);
        }
    }

    private static class ControlCenterIconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        ControlCenterIconView(Context c) { super(c); }
        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float pw = w * 0.72f, ph = h * 0.30f;
            float ox = (w - pw) / 2f;
            float r = ph / 2f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.4f, h * 0.08f));
            p.setColor(Color.parseColor("#E6FFFFFF"));
            canvas.drawRoundRect(new RectF(ox, h * 0.16f, ox + pw, h * 0.16f + ph), r, r, p);
            p.setStyle(Paint.Style.FILL);
            canvas.drawCircle(ox + r, h * 0.16f + r, r * 0.72f, p);
            canvas.drawRoundRect(new RectF(ox, h * 0.56f, ox + pw, h * 0.56f + ph), r, r, p);
            p.setColor(Color.parseColor("#D916161C"));
            canvas.drawCircle(ox + pw - r, h * 0.56f + r, r * 0.72f, p);
        }
    }

    private static class WifiIconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean connected = true;
        WifiIconView(Context c) { super(c); }
        void setConnected(boolean v) { connected = v; invalidate(); }
        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            p.setColor(connected ? Color.parseColor("#F0FFFFFF") : Color.parseColor("#55FFFFFF"));
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(1.6f, h * 0.11f));
            float cx = w / 2f, cy = h * 0.80f;
            for (float frac : new float[]{0.62f, 0.42f, 0.22f}) {
                float r = h * frac;
                canvas.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r), 225, 90, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, Math.max(1.6f, h * 0.08f), p);
        }
    }

    private static class BatteryPillView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int pct = 100;
        private boolean charging = false;
        BatteryPillView(Context c) { super(c); }
        void setState(int pVal, boolean chg) { pct = pVal; charging = chg; invalidate(); }
        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float bodyW = w * 0.86f;
            float pad = Math.max(1.5f, h * 0.12f);
            float r = h * 0.24f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.3f, h * 0.10f));
            p.setColor(Color.parseColor("#D8FFFFFF"));
            canvas.drawRoundRect(new RectF(pad, pad, bodyW, h - pad), r, r, p);
            p.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(new RectF(bodyW + pad * 0.5f, h * 0.30f, w - pad * 0.4f, h * 0.70f), 2f, 2f, p);
            float innerL = pad * 2.1f, innerT = pad * 2.1f, innerR = bodyW - pad * 1.1f, innerB = h - pad * 2.1f;
            float fillW = (innerR - innerL) * (pct / 100f);
            if (charging) p.setColor(Color.parseColor("#30D158"));
            else if (pct <= 20) p.setColor(Color.parseColor("#FF453A"));
            else p.setColor(Color.parseColor("#E6FFFFFF"));
            canvas.drawRoundRect(new RectF(innerL, innerT, innerL + Math.max(2f, fillW), innerB), r * 0.45f, r * 0.45f, p);
        }
    }
}
