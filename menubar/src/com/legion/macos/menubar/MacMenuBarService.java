package com.legion.macos.menubar;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityManager;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.app.UiModeManager;
import android.app.WallpaperManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Looper;
import android.os.Parcel;
import android.os.PowerManager;
import android.os.StrictMode;
import android.provider.Settings;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MacMenuBarService extends AccessibilityService {
    private static final String TAG = "MacMenuBar";
    private static final String SUITE_VERSION = "v1.6.0 / Hook v2.9.5 / Bar v2.8.4";
    private static final String ACTION_ZUI_PC_QUICK_PANEL = "com.legion.macos.hook.ACTION_TOGGLE_PC_QUICK_PANEL";
    private static final String ACTION_ZUI_PC_NOTIF_PANEL = "com.legion.macos.hook.ACTION_TOGGLE_PC_NOTIF_PANEL";
    private static final String ACTION_ZUI_EXIT_PC_MODE = "com.legion.macos.hook.ACTION_EXIT_PC_MODE";
    private static final String ACTION_ZUI_REFRESH_DOCK_BLUR = "com.legion.macos.hook.ACTION_REFRESH_DOCK_BLUR";
    private static final String ACTION_ZUI_SET_DESKTOP_ICON_SIZE = "com.legion.macos.hook.ACTION_SET_DESKTOP_ICON_SIZE";
    private static final String ACTION_ZUI_SET_EXT_DISPLAY_MODE = "com.legion.macos.hook.ACTION_SET_EXT_DISPLAY_MODE";
    private static final String KEY_EXT_DISPLAY_MODE = "legion_pc_external_display";
    // ZUI Settings.Global: side of the tablet the external display sits on, for pointer crossing.
    private static final String KEY_EXTEND_SCREEN_POSITION = "extend_screen_position";
    private static final String PREFS_NAME = "legion_macos_menubar";
    public static final String ACTION_TOGGLE_LAUNCHPAD = "com.legion.macos.menubar.ACTION_TOGGLE_LAUNCHPAD";
    public static final String ACTION_TOGGLE_SPOTLIGHT = "com.legion.macos.menubar.ACTION_TOGGLE_SPOTLIGHT";
    public static final String ACTION_TOGGLE_NOTIF_CENTER = "com.legion.macos.menubar.ACTION_TOGGLE_NOTIF_CENTER";
    public static final String ACTION_SYNC_DESKTOP_ICON_SIZE = "com.legion.macos.menubar.ACTION_SYNC_DESKTOP_ICON_SIZE";
    private static final String PKG_MATERIAL_FILES = "me.zhanghai.android.files";
    private static final String CLS_MATERIAL_FILES = "me.zhanghai.android.files.filelist.FileListActivity";
    private static final String PKG_GOOGLE_FILES = "com.google.android.apps.nbu.files";
    private static final String KEY_PC_MODE_DPI = "legion_pc_mode_dpi";
    private static final String KEY_HIDE_STYLUS_PILL = "legion_hide_stylus_pill";
    private static final String KEY_DESKTOP_ICON_SIZE = "legion_desktop_icon_size";
    private static final String KEY_PC_POWER_PROFILE = "legion_pc_power_profile";
    private static final String KEY_TABLET_SAVED_HZ = "legion_tablet_saved_hz";
    private static final int DEFAULT_PC_MODE_DPI = 360;
    private static final int TABLET_BASELINE_DPI = 440;
    private static final int TX_SET_FORCED_DISPLAY_DENSITY_FOR_USER = 12; // Verified from TB321FU ZUI 17.5 framework.jar classes4.dex

    private volatile int lastAppliedDpi = -1;
    private volatile int lastStylusState = -1;
    private volatile String lastAppliedPowerState = "";
    private volatile boolean screenInteractive = true;
    private volatile boolean periodicScheduled = false;
    private volatile long lastA11yRefreshMs = 0L;
    // Bounded 4 MB downscaled (96x96px) icon cache so idle RAM stays ~15-22 MB instead of 124-221 MB
    private final LruCache<String, Bitmap> appIconCache = new LruCache<String, Bitmap>(4 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };
    private final Runnable iconCacheTrimRunnable = () -> appIconCache.evictAll();
    private final Runnable deferredA11yRefresh = () -> {
        if (!screenInteractive || !isRawPcModeOn()) return;
        refreshPcModeVisibility();
        refreshActiveAppFromWindows(null);
    };

    private WindowManager wm;
    private Dialog barDialog;
    private LinearLayout barRoot;
    private WindowManager.LayoutParams barParams;

    private Dialog activeOverlayDialog;
    private View activeOverlayView;
    private WindowManager.LayoutParams activeOverlayParams;
    private String activePopupTag = null;
    private boolean isOverlayAttached = false;

    private Dialog activeBannerDialog;
    private View activeBannerView;
    private boolean isBannerAttached = false;
    private final Runnable bannerAutoHide = this::dismissNotificationBanner;
    private LinearLayout notifCenterListBox;

    private AppleLogoView appleLogoView;
    private SpotlightIconView spotlightIconView;
    private ControlCenterIconView controlCenterIconView;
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
    private boolean isBarAttached = false;
    private boolean darkWallpaper = true;
    private String currentAppName = "Finder";
    private String currentAppPkg;
    private ExternalDesktop extDesktop;
    final List<AppEntry> cachedApps = new ArrayList<>();

    private final Handler handler = new Handler(Looper.getMainLooper());

    static class AppEntry {
        final String label;
        final String labelLower;
        final String pkg;

        AppEntry(String label, String pkg) {
            this.label = label;
            this.labelLower = label.toLowerCase(Locale.US);
            this.pkg = pkg;
        }
    }

    private Bitmap getAppIconBitmap(String pkg) {
        if (pkg == null) return null;
        Bitmap cached = appIconCache.get(pkg);
        if (cached != null && !cached.isRecycled()) return cached;
        try {
            Drawable d = getPackageManager().getApplicationIcon(pkg);
            if (d == null) return null;
            int sz = 96; // Crisp at 54dp Launchpad & 24dp Spotlight (~36 KB vs 270 KB raw AdaptiveIcon)
            Bitmap bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            d.setBounds(0, 0, sz, sz);
            d.draw(c);
            appIconCache.put(pkg, bmp);
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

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
            } else if (Intent.ACTION_SCREEN_OFF.equals(act)) {
                screenInteractive = false;
                stopPeriodicRefresh();
                dismissPopup();
                dismissNotificationBanner();
                appIconCache.evictAll();
                refreshPcModeVisibility();
            } else if (Intent.ACTION_SCREEN_ON.equals(act) || Intent.ACTION_USER_PRESENT.equals(act)) {
                screenInteractive = true;
                syncPcModeDensity(false);
                syncStylusPill(false);
                syncPcPowerProfile(false);
                refreshPcModeVisibility();
                if (isRawPcModeOn()) {
                    refreshActiveAppFromWindows(null);
                    updateClock();
                    updateWifi();
                    updateRotateIndicator();
                    ensurePeriodicRefresh();
                } else {
                    stopPeriodicRefresh();
                }
            } else if (ACTION_TOGGLE_LAUNCHPAD.equals(act)) {
                if (isPcModeActive()) handler.post(MacMenuBarService.this::toggleLaunchpadOverlay);
            } else if (ACTION_TOGGLE_SPOTLIGHT.equals(act)) {
                if (isPcModeActive()) handler.post(MacMenuBarService.this::toggleSpotlightModal);
            } else if (ACTION_TOGGLE_NOTIF_CENTER.equals(act)) {
                if (isPcModeActive()) handler.post(MacMenuBarService.this::toggleNotificationCenterDrawer);
            } else if (ACTION_SYNC_DESKTOP_ICON_SIZE.equals(act)) {
                String sz = intent.getStringExtra("size");
                if (sz != null) {
                    String norm = normalizeDesktopIconSize(sz);
                    prefs().edit().putString(KEY_DESKTOP_ICON_SIZE, norm).apply();
                    try { Settings.Secure.putString(getContentResolver(), KEY_DESKTOP_ICON_SIZE, norm); } catch (Throwable ignored) {}
                }
            }
        }
    };

    private final ContentObserver pcModeObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean selfChange) {
            syncPcModeDensity(false);
            syncStylusPill(false);
            syncPcPowerProfile(false);
            refreshPcModeVisibility();
            updateRotateIndicator();
            if (screenInteractive && isRawPcModeOn()) {
                ensurePeriodicRefresh();
            } else {
                stopPeriodicRefresh();
            }
        }
    };

    private void ensurePeriodicRefresh() {
        if (periodicScheduled || !screenInteractive || !isRawPcModeOn()) return;
        periodicScheduled = true;
        handler.postDelayed(periodicRefresh, 15000);
    }

    private void stopPeriodicRefresh() {
        periodicScheduled = false;
        handler.removeCallbacks(periodicRefresh);
        handler.removeCallbacks(deferredA11yRefresh);
    }

    // Event-driven architecture: 15s low-frequency safety heartbeat ONLY while screen is ON in PC Mode (0 wakeups when screen off or in Tablet Mode)
    private final Runnable periodicRefresh = new Runnable() {
        @Override
        public void run() {
            periodicScheduled = false;
            if (!screenInteractive || !isRawPcModeOn()) return;
            syncPcModeDensity(false);
            syncStylusPill(false);
            syncPcPowerProfile(false);
            refreshPcModeVisibility();
            refreshActiveAppFromWindows(null);
            updateClock();
            updateWifi();
            updateRotateIndicator();
            periodicScheduled = true;
            handler.postDelayed(this, 15000);
        }
    };

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    boolean isDarkTheme() {
        try {
            int ui = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return ui == Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable ignored) {
            return true;
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        try {
            StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        } catch (Throwable ignored) {}

        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        buildBarUi();
        applyBarTheme();

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(ACTION_TOGGLE_LAUNCHPAD);
        f.addAction(ACTION_TOGGLE_SPOTLIGHT);
        f.addAction(ACTION_TOGGLE_NOTIF_CENTER);
        f.addAction(ACTION_SYNC_DESKTOP_ICON_SIZE);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(sysReceiver, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(sysReceiver, f);
        }

        MacNotificationListener.setCallback(new MacNotificationListener.Callback() {
            @Override
            public void onNotificationPostedUi(MacNotificationListener.NotifItem item) {
                handler.post(() -> {
                    if (isPcModeActive()) showNotificationBanner(item);
                    if (isOverlayAttached && "notif_center".equals(activePopupTag)) refreshNotificationCenterList();
                });
            }

            @Override
            public void onNotificationsChangedUi() {
                handler.post(() -> {
                    if (isOverlayAttached && "notif_center".equals(activePopupTag)) refreshNotificationCenterList();
                });
            }
        });

        try {
            getContentResolver().registerContentObserver(Settings.System.getUriFor("zui_pc_mode"), false, pcModeObserver);
            getContentResolver().registerContentObserver(Settings.Secure.getUriFor(KEY_PC_MODE_DPI), false, pcModeObserver);
            getContentResolver().registerContentObserver(Settings.Secure.getUriFor(KEY_HIDE_STYLUS_PILL), false, pcModeObserver);
            getContentResolver().registerContentObserver(Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, pcModeObserver);
        } catch (Throwable t) {
            Log.w(TAG, "Observer err", t);
        }

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        screenInteractive = (pm == null || pm.isInteractive());
        syncPcModeDensity(true);
        syncStylusPill(true);
        syncPcPowerProfile(true);
        refreshPcModeVisibility();
        applyResponsiveLayout();
        updateClock();
        updateWifi();
        updateRotateIndicator();
        Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (bat != null) sysReceiver.onReceive(this, bat);
        preloadAppIndexAsync();
        if (screenInteractive && isRawPcModeOn()) {
            ensurePeriodicRefresh();
        }
        extDesktop = new ExternalDesktop(this, handler);
        extDesktop.start();
        Log.i(TAG, "MacMenuBarService v2.8.0 connected (Lazy Icon LruCache + Event-Driven 0-Wakeup Idle + PC Power Profiles + External Display macOS Desktop)");
    }

    // -------------------------------------------------------------------------
    // System State & Auto-DPI / Auto-Stylus Sync
    // -------------------------------------------------------------------------

    private boolean isRawPcModeOn() {
        try {
            return Settings.System.getInt(getContentResolver(), "zui_pc_mode", 0) == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
    }

    private int getPreferredPcModeDpi() {
        try {
            // Custom keys must live in Settings.Secure (Settings.System rejects non-AOSP keys on API 23+)
            String sec = Settings.Secure.getString(getContentResolver(), KEY_PC_MODE_DPI);
            if (sec != null && !sec.trim().isEmpty()) {
                int v = Integer.parseInt(sec.trim());
                if (v >= 280 && v <= 480) return v;
            }
        } catch (Throwable ignored) {}
        int local = prefs().getInt(KEY_PC_MODE_DPI, -1);
        if (local >= 280 && local <= 480) return local;
        try {
            int legacy = Settings.System.getInt(getContentResolver(), KEY_PC_MODE_DPI, DEFAULT_PC_MODE_DPI);
            if (legacy >= 280 && legacy <= 480) return legacy;
        } catch (Throwable ignored) {}
        return DEFAULT_PC_MODE_DPI;
    }

    private boolean isHideStylusInPcMode() {
        try {
            String sec = Settings.Secure.getString(getContentResolver(), KEY_HIDE_STYLUS_PILL);
            if (sec != null && !sec.trim().isEmpty()) {
                return Integer.parseInt(sec.trim()) == 1;
            }
        } catch (Throwable ignored) {}
        if (prefs().contains(KEY_HIDE_STYLUS_PILL)) {
            return prefs().getBoolean(KEY_HIDE_STYLUS_PILL, true);
        }
        try {
            return Settings.System.getInt(getContentResolver(), KEY_HIDE_STYLUS_PILL, 1) == 1;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void setHideStylusInPcMode(boolean hide) {
        prefs().edit().putBoolean(KEY_HIDE_STYLUS_PILL, hide).apply();
        try {
            Settings.Secure.putInt(getContentResolver(), KEY_HIDE_STYLUS_PILL, hide ? 1 : 0);
        } catch (Throwable t) {
            Log.w(TAG, "setHideStylusInPcMode secure put failed: " + t);
        }
        syncStylusPill(true);
        Toast.makeText(this, hide ? "Tombol Stylus Disembunyikan (PC Mode)" : "Tombol Stylus Ditampilkan", Toast.LENGTH_SHORT).show();
    }

    private void syncStylusPill(boolean force) {
        try {
            boolean pc = isRawPcModeOn();
            int want = (pc && isHideStylusInPcMode()) ? 0 : 1;
            int actual = Settings.Secure.getInt(getContentResolver(), "pen_floating_all", 1);
            if (!force && want == lastStylusState && actual == want) return;
            if (actual != want) {
                Settings.Secure.putInt(getContentResolver(), "pen_floating_all", want);
            }
            lastStylusState = want;
        } catch (Throwable ignored) {}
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
        if (dpi < 280 || dpi > 480) return;
        prefs().edit().putInt(KEY_PC_MODE_DPI, dpi).apply();
        try {
            Settings.Secure.putInt(getContentResolver(), KEY_PC_MODE_DPI, dpi);
        } catch (Throwable t) {
            Log.w(TAG, "setPreferredPcModeDpi secure put failed: " + t);
        }
        try {
            syncPcModeDensity(true);
            Toast.makeText(this, "Skala PC Mode: " + dpi + " dpi", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Log.e(TAG, "setPreferredPcModeDpi err", t);
            Toast.makeText(this, "Gagal mengatur skala DPI", Toast.LENGTH_SHORT).show();
        }
    }

    private String normalizeDesktopIconSize(String raw) {
        if (raw == null) return "small";
        String v = raw.trim().toLowerCase(Locale.US);
        if ("medium".equals(v) || "large".equals(v) || "small".equals(v)) return v;
        return "small";
    }

    private String getPreferredDesktopIconSize() {
        try {
            String s = Settings.Secure.getString(getContentResolver(), KEY_DESKTOP_ICON_SIZE);
            if (s != null && !s.trim().isEmpty()) return normalizeDesktopIconSize(s);
        } catch (Throwable ignored) {}
        return normalizeDesktopIconSize(prefs().getString(KEY_DESKTOP_ICON_SIZE, "small"));
    }

    private void setPreferredDesktopIconSize(String size) {
        String norm = normalizeDesktopIconSize(size);
        prefs().edit().putString(KEY_DESKTOP_ICON_SIZE, norm).apply();
        try {
            Settings.Secure.putString(getContentResolver(), KEY_DESKTOP_ICON_SIZE, norm);
        } catch (Throwable t) {
            Log.w(TAG, "setPreferredDesktopIconSize secure put failed: " + t);
        }
        try {
            Intent i = new Intent(ACTION_ZUI_SET_DESKTOP_ICON_SIZE);
            i.setPackage("com.zui.desktoplauncher");
            i.putExtra("size", norm);
            sendBroadcast(i);
            String label = "small".equals(norm) ? "Kecil (Small)"
                    : ("medium".equals(norm) ? "Sedang (Medium)" : "Besar (Large)");
            Toast.makeText(this, "Ikon Desktop: " + label, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Log.e(TAG, "setPreferredDesktopIconSize broadcast err", t);
        }
    }

    private String normalizePcPowerProfile(String raw) {
        if (raw == null) return "balanced";
        String v = raw.trim().toLowerCase(Locale.US);
        if ("eco".equals(v) || "balanced".equals(v) || "max".equals(v)) return v;
        return "balanced";
    }

    private String getPreferredPcPowerProfile() {
        try {
            String s = Settings.Secure.getString(getContentResolver(), KEY_PC_POWER_PROFILE);
            if (s != null && !s.trim().isEmpty()) return normalizePcPowerProfile(s);
        } catch (Throwable ignored) {}
        return normalizePcPowerProfile(prefs().getString(KEY_PC_POWER_PROFILE, "balanced"));
    }

    private void setPreferredPcPowerProfile(String profile) {
        String norm = normalizePcPowerProfile(profile);
        prefs().edit().putString(KEY_PC_POWER_PROFILE, norm).apply();
        try {
            Settings.Secure.putString(getContentResolver(), KEY_PC_POWER_PROFILE, norm);
        } catch (Throwable t) {
            Log.w(TAG, "setPreferredPcPowerProfile secure put failed: " + t);
        }
        syncPcPowerProfile(true);
        String label = "eco".equals(norm) ? "Hemat (60Hz · Tanpa Blur)"
                : ("max".equals(norm) ? "Maksimal (120Hz · Blur Penuh)" : "Seimbang (90Hz · Optimal)");
        Toast.makeText(this, "Daya PC Mode: " + label, Toast.LENGTH_SHORT).show();
    }

    private void syncPcPowerProfile(boolean force) {
        try {
            boolean pc = isRawPcModeOn();
            String profile = getPreferredPcPowerProfile();
            String stateKey = (pc ? "pc:" : "tab:") + profile;
            if (!force && stateKey.equals(lastAppliedPowerState)) return;

            float wantHz;
            int wantDisableBlur;
            if (pc) {
                // Save stock Tablet refresh rate once before lowering for PC Mode
                if (!prefs().contains(KEY_TABLET_SAVED_HZ)) {
                    float curPeak = Settings.System.getFloat(getContentResolver(), "peak_refresh_rate", 120.0f);
                    prefs().edit().putFloat(KEY_TABLET_SAVED_HZ, curPeak >= 60f ? curPeak : 120.0f).apply();
                }
                if ("eco".equals(profile)) {
                    wantHz = 60.0f;
                    wantDisableBlur = 1;
                } else if ("max".equals(profile)) {
                    wantHz = 120.0f;
                    wantDisableBlur = 0;
                } else {
                    wantHz = 90.0f;
                    wantDisableBlur = 0;
                }
            } else {
                wantHz = prefs().getFloat(KEY_TABLET_SAVED_HZ, 120.0f);
                wantDisableBlur = 0;
            }

            try {
                Settings.System.putFloat(getContentResolver(), "peak_refresh_rate", wantHz);
                Settings.System.putFloat(getContentResolver(), "min_refresh_rate", 60.0f);
                Settings.System.putInt(getContentResolver(), "user_refresh_rate", Math.round(wantHz));
            } catch (Throwable ignored) {}
            try {
                int curBlurOff = Settings.Global.getInt(getContentResolver(), "disable_window_blurs", 0);
                if (curBlurOff != wantDisableBlur) {
                    Settings.Global.putInt(getContentResolver(), "disable_window_blurs", wantDisableBlur);
                }
            } catch (Throwable ignored) {}

            lastAppliedPowerState = stateKey;
            applyBarTheme();
            try {
                Intent refreshDock = new Intent(ACTION_ZUI_REFRESH_DOCK_BLUR);
                refreshDock.setPackage("com.android.systemui");
                refreshDock.putExtra("hz", wantHz);
                refreshDock.putExtra("disable_blur", wantDisableBlur);
                sendBroadcast(refreshDock);
            } catch (Throwable ignored) {}
        } catch (Throwable t) {
            Log.w(TAG, "syncPcPowerProfile err", t);
        }
    }

    boolean isWindowBlurActive() {
        try {
            return Settings.Global.getInt(getContentResolver(), "disable_window_blurs", 0) == 0;
        } catch (Throwable ignored) {
            return true;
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

    private void applyDisplayDensity(int targetDpi) {
        Parcel data = null;
        Parcel reply = null;
        try {
            Class<?> wmg = Class.forName("android.view.WindowManagerGlobal");
            Object iwm = wmg.getMethod("getWindowManagerService").invoke(null);
            if (!(iwm instanceof IInterface)) return;
            IBinder binder = ((IInterface) iwm).asBinder();
            data = Parcel.obtain();
            reply = Parcel.obtain();
            data.writeInterfaceToken("android.view.IWindowManager");
            data.writeInt(0);
            data.writeInt(targetDpi);
            data.writeInt(0);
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

    boolean isPcModeActive() {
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

    boolean isWifiConnected() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network net = cm.getActiveNetwork();
            if (net != null) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private boolean isBluetoothEnabled() {
        try {
            BluetoothManager bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
            BluetoothAdapter ba = (bm != null) ? bm.getAdapter() : BluetoothAdapter.getDefaultAdapter();
            return ba != null && ba.isEnabled();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void toggleDarkMode() {
        try {
            boolean nextDark = !isDarkTheme();
            UiModeManager umm = (UiModeManager) getSystemService(UI_MODE_SERVICE);
            if (umm != null) {
                umm.setNightMode(nextDark ? UiModeManager.MODE_NIGHT_YES : UiModeManager.MODE_NIGHT_NO);
                return;
            }
        } catch (Throwable ignored) {}
        try {
            boolean nextDark = !isDarkTheme();
            Settings.Secure.putInt(getContentResolver(), "ui_night_mode", nextDark ? 2 : 1);
            Toast.makeText(this, nextDark ? "Dark Mode" : "Light Mode", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            openSettings(Settings.ACTION_DISPLAY_SETTINGS);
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

    private Dialog createGlassOverlayDialog(View content, int widthPx, int heightPx, int gravity,
                                            int xPx, int yPx, Drawable winBg, int bgBlurRadiusPx,
                                            boolean focusable, boolean watchOutside, boolean dimBackdrop,
                                            int backdropBlurPx, float dimAmount) {
        Context themed = new ContextThemeWrapper(this, android.R.style.Theme_Translucent_NoTitleBar);
        Dialog dlg = new Dialog(themed, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(content);
        dlg.setCancelable(watchOutside);
        dlg.setCanceledOnTouchOutside(watchOutside);

        Window win = dlg.getWindow();
        if (win != null) {
            win.setWindowAnimations(0);
            win.setFormat(PixelFormat.TRANSLUCENT);
            if (Build.VERSION.SDK_INT >= 31 && bgBlurRadiusPx > 0) {
                try {
                    win.setBackgroundBlurRadius(bgBlurRadiusPx);
                } catch (Throwable ignored) {}
            }
            win.setBackgroundDrawable(winBg != null ? winBg : new ColorDrawable(Color.TRANSPARENT));
            win.setGravity(gravity);
            win.setLayout(widthPx, heightPx);

            WindowManager.LayoutParams lp = win.getAttributes();
            lp.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
            lp.x = xPx;
            lp.y = yPx;
            lp.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            if (!focusable) {
                lp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
            }
            if (watchOutside) {
                lp.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
            }
            if (dimBackdrop) {
                lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                lp.dimAmount = dimAmount;
                if (Build.VERSION.SDK_INT >= 31 && backdropBlurPx > 0) {
                    try {
                        lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                        lp.setBlurBehindRadius(backdropBlurPx);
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

    private void refreshPcModeVisibility() {
        boolean active = isPcModeActive() && !shouldAutoHideForFullscreenOrTopWindow();
        if (active && !isBarAttached) {
            try {
                if (barDialog == null) {
                    int h = (barParams != null) ? barParams.height : dp(28);
                    barDialog = createGlassOverlayDialog(
                            barRoot,
                            WindowManager.LayoutParams.MATCH_PARENT,
                            h,
                            Gravity.TOP | Gravity.START,
                            0, 0,
                            makeGlassBarBackground(isDarkTheme()),
                            64,
                            false, false, false, 0, 0f);
                    Window w = barDialog.getWindow();
                    if (w != null) {
                        w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
                    }
                }
                barDialog.show();
                isBarAttached = true;
            } catch (Throwable t) {
                Log.w(TAG, "barDialog glass fallback to wm.addView", t);
                try {
                    wm.addView(barRoot, barParams);
                    isBarAttached = true;
                } catch (Throwable t2) {
                    Log.e(TAG, "addView failed", t2);
                }
            }
        } else if (!active && isBarAttached) {
            dismissPopup();
            dismissNotificationBanner();
            try {
                if (barDialog != null && barDialog.isShowing()) {
                    barDialog.dismiss();
                } else if (barRoot.getParent() != null) {
                    wm.removeView(barRoot);
                }
                isBarAttached = false;
            } catch (Throwable ignored) {}
        }
        updateTabletDockAutoHide();
    }

    // ---- Tablet Dock auto-hide (ZuiMacOSHook hides the ZUI Dock window in SystemUI) ----
    // An app covering the whole tablet screen (presenter view, fullscreen video, games) hides the
    // Dock; touching the bottom screen edge with the pointer shows it again, like macOS.
    private static final String KEY_TABLET_DOCK_AUTOHIDE = "legion_tablet_dock_autohide";
    private static final String KEY_TABLET_DOCK_PEEK = "legion_tablet_dock_peek";
    private Boolean dockAutoHideState = null;
    private View dockEdgeStrip;
    private long lastDockPeek;

    private boolean appCoversWholeScreen() {
        try {
            List<AccessibilityWindowInfo> wins = getWindows();
            if (wins == null) return false;
            android.graphics.Point size = new android.graphics.Point();
            wm.getDefaultDisplay().getRealSize(size);
            Rect r = new Rect();
            for (AccessibilityWindowInfo w : wins) {
                if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;
                CharSequence pkgCs = root.getPackageName();
                if (pkgCs == null) continue;
                String pkg = pkgCs.toString();
                if (isIgnoredPackage(pkg) || "com.zui.desktoplauncher".equals(pkg) || "com.zui.launcher".equals(pkg)) continue;
                w.getBoundsInScreen(r);
                if (r.top <= dp(48) && r.bottom >= size.y - dp(24) && r.width() >= size.x - dp(8)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void updateTabletDockAutoHide() {
        boolean hide = isPcModeActive() && appCoversWholeScreen();
        if (dockAutoHideState == null || dockAutoHideState != hide) {
            dockAutoHideState = hide;
            try {
                Settings.Global.putInt(getContentResolver(), KEY_TABLET_DOCK_AUTOHIDE, hide ? 1 : 0);
            } catch (Throwable t) {
                Log.w(TAG, "dock autohide write err", t);
            }
        }
        setDockEdgeStrip(hide);
    }

    private void setDockEdgeStrip(boolean show) {
        if (show && dockEdgeStrip == null) {
            View strip = new View(this);
            strip.setOnHoverListener((v, e) -> {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_HOVER_ENTER || a == MotionEvent.ACTION_HOVER_MOVE) {
                    long now = SystemClock.uptimeMillis();
                    if (now - lastDockPeek > 500) {
                        lastDockPeek = now;
                        try {
                            Settings.Global.putLong(getContentResolver(), KEY_TABLET_DOCK_PEEK, System.currentTimeMillis());
                        } catch (Throwable ignored) {}
                    }
                }
                return true;
            });
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, dp(2),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.BOTTOM | Gravity.START;
            lp.setTitle("LegionDockEdge");
            try {
                wm.addView(strip, lp);
                dockEdgeStrip = strip;
            } catch (Throwable t) {
                Log.w(TAG, "dock edge strip err", t);
            }
        } else if (!show && dockEdgeStrip != null) {
            try { wm.removeView(dockEdgeStrip); } catch (Throwable ignored) {}
            dockEdgeStrip = null;
        }
    }

    // -------------------------------------------------------------------------
    // Top Menu Bar UI (Adaptive Light & Dark Frosted Glass)
    // -------------------------------------------------------------------------

    private void buildBarUi() {
        barRoot = new LinearLayout(this);
        barRoot.setOrientation(LinearLayout.HORIZONTAL);
        barRoot.setGravity(Gravity.CENTER_VERTICAL);
        barRoot.setPadding(dp(12), 0, dp(12), 0);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.HORIZONTAL);
        left.setGravity(Gravity.CENTER_VERTICAL);

        appleLogoView = new AppleLogoView(this);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(26), dp(22));
        logoLp.rightMargin = dp(6);
        appleLogoView.setLayoutParams(logoLp);
        appleLogoView.setOnClickListener(v -> toggleAppleMenu());
        left.addView(appleLogoView);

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

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setGravity(Gravity.CENTER_VERTICAL);

        spotlightIconView = new SpotlightIconView(this);
        LinearLayout.LayoutParams spotLp = new LinearLayout.LayoutParams(dp(22), dp(19));
        spotLp.rightMargin = dp(8);
        spotlightIconView.setLayoutParams(spotLp);
        spotlightIconView.setOnClickListener(v -> toggleSpotlightModal());
        right.addView(spotlightIconView);

        rotateView = new RotateIconView(this);
        LinearLayout.LayoutParams rotLp = new LinearLayout.LayoutParams(dp(22), dp(19));
        rotLp.rightMargin = dp(8);
        rotateView.setLayoutParams(rotLp);
        rotateView.setOnClickListener(v -> togglePortraitLandscape());
        right.addView(rotateView);

        controlCenterIconView = new ControlCenterIconView(this);
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(dp(22), dp(19));
        ccLp.rightMargin = dp(8);
        controlCenterIconView.setLayoutParams(ccLp);
        controlCenterIconView.setOnClickListener(v -> toggleControlCenterPopover());
        right.addView(controlCenterIconView);

        wifiView = new WifiIconView(this);
        LinearLayout.LayoutParams wifiLp = new LinearLayout.LayoutParams(dp(20), dp(17));
        wifiLp.rightMargin = dp(8);
        wifiView.setLayoutParams(wifiLp);
        wifiView.setOnClickListener(v -> toggleControlCenterPopover());
        right.addView(wifiView);

        tvBatteryPct = new TextView(this);
        tvBatteryPct.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvBatteryPct.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams bpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bpLp.rightMargin = dp(4);
        right.addView(tvBatteryPct, bpLp);

        batteryView = new BatteryPillView(this);
        LinearLayout.LayoutParams batLp = new LinearLayout.LayoutParams(dp(24), dp(14));
        batLp.rightMargin = dp(10);
        batteryView.setLayoutParams(batLp);
        batteryView.setOnClickListener(v -> toggleControlCenterPopover());
        right.addView(batteryView);

        tvClock = new TextView(this);
        tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tvClock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvClock.setOnClickListener(v -> toggleNotificationCenterDrawer());
        right.addView(tvClock);

        barRoot.addView(right, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        barParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                dp(28),
                type,
                flags,
                PixelFormat.TRANSLUCENT);
        barParams.gravity = Gravity.TOP | Gravity.START;
        barParams.x = 0;
        barParams.y = 0;
    }

    private Drawable makeGlassBarBackground(boolean dark) {
        boolean blur = isWindowBlurActive();
        int barFill = blur
                ? Color.parseColor(dark ? "#7614161E" : "#96F4F6FC")
                : Color.parseColor(dark ? "#E414161E" : "#EEF4F6FC");
        int border = Color.parseColor(dark ? "#30FFFFFF" : "#22000000");
        GradientDrawable borderLayer = new GradientDrawable();
        borderLayer.setColor(border);
        GradientDrawable fillLayer = new GradientDrawable();
        fillLayer.setColor(barFill);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{borderLayer, fillLayer});
        ld.setLayerInset(1, 0, 0, 0, Math.max(1, dp(0.8f)));
        return ld;
    }

    private void applyBarTheme() {
        boolean dark = isDarkTheme();
        Drawable barBg = makeGlassBarBackground(dark);
        if (barDialog != null && barDialog.getWindow() != null) {
            barDialog.getWindow().setBackgroundDrawable(barBg);
            if (barRoot != null) barRoot.setBackground(null);
        } else if (barRoot != null) {
            barRoot.setBackground(barBg);
        }

        int fgPrimary = Color.parseColor(dark ? "#FFFFFFFF" : "#FF16161A");
        int fgSecondary = Color.parseColor(dark ? "#E0FFFFFF" : "#D816161A");
        if (tvAppName != null) tvAppName.setTextColor(fgPrimary);
        if (tvMenuFile != null) tvMenuFile.setTextColor(fgSecondary);
        if (tvMenuView != null) tvMenuView.setTextColor(fgSecondary);
        if (tvMenuWindow != null) tvMenuWindow.setTextColor(fgSecondary);
        if (tvBatteryPct != null) tvBatteryPct.setTextColor(fgSecondary);
        if (tvClock != null) tvClock.setTextColor(fgPrimary);
        if (appleLogoView != null) appleLogoView.setDark(dark);
        if (spotlightIconView != null) spotlightIconView.setDark(dark);
        if (rotateView != null) rotateView.setDark(dark);
        if (controlCenterIconView != null) controlCenterIconView.setDark(dark);
        if (wifiView != null) wifiView.setDark(dark);
        if (batteryView != null) batteryView.setDark(dark);
    }

    private TextView makeMenuText(String label, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.parseColor(bold ? "#FFFFFFFF" : "#DEFFFFFF"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        tv.setTypeface(Typeface.create(bold ? "sans-serif" : "sans-serif-medium", bold ? Typeface.BOLD : Typeface.NORMAL));
        tv.setPadding(dp(8), dp(2), dp(8), dp(2));
        tv.setGravity(Gravity.CENTER_VERTICAL);
        return tv;
    }

    private GradientDrawable makeGlassPanelDrawable(float radiusDp) {
        boolean dark = isDarkTheme();
        boolean blur = isWindowBlurActive();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(blur
                ? Color.parseColor(dark ? "#96181A24" : "#AEF5F7FC")
                : Color.parseColor(dark ? "#EA181A24" : "#F2F5F7FC"));
        bg.setCornerRadius(dp(radiusDp));
        bg.setStroke(Math.max(1, dp(1)), Color.parseColor(dark ? "#4CFFFFFF" : "#44FFFFFF"));
        return bg;
    }

    private GradientDrawable makeSubCardDrawable(float radiusDp, boolean active) {
        boolean dark = isDarkTheme();
        GradientDrawable bg = new GradientDrawable();
        if (active) {
            bg.setColor(Color.parseColor("#E60A84FF"));
        } else {
            bg.setColor(Color.parseColor(dark ? "#24FFFFFF" : "#34FFFFFF"));
        }
        bg.setCornerRadius(dp(radiusDp));
        bg.setStroke(Math.max(1, dp(0.8f)), Color.parseColor(dark ? "#2EFFFFFF" : "#22000000"));
        return bg;
    }

    private void enableModalBlur(WindowManager.LayoutParams lp, int blurRadiusPx, float dimAmount) {
        lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        lp.dimAmount = dimAmount;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                lp.setBlurBehindRadius(blurRadiusPx);
            } catch (Throwable ignored) {}
        }
    }

    // -------------------------------------------------------------------------
    // Generic Overlay / Popup Lifecycle
    // -------------------------------------------------------------------------

    private LinearLayout beginDropdownPopup(String tag, int xDp, int widthDp) {
        if (isOverlayAttached && tag.equals(activePopupTag)) {
            dismissPopup();
            return null;
        }
        dismissPopup();
        activePopupTag = tag;

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(6), dp(6), dp(6), dp(6));

        int type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(widthDp),
                ViewGroup.LayoutParams.WRAP_CONTENT,
                type,
                flags,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = dp(xDp);
        lp.y = (barParams != null ? barParams.height : dp(28)) + dp(4);

        activeOverlayView = panel;
        activeOverlayParams = lp;
        return panel;
    }

    private void attachGlassOverlay(View content, int widthPx, int heightPx, int gravity,
                                    int xPx, int yPx, Drawable winBg, int bgBlurRadiusPx,
                                    boolean focusable, boolean dimBackdrop, int backdropBlurPx,
                                    float dimAmount, String tag) {
        activePopupTag = tag;
        try {
            Dialog dlg = createGlassOverlayDialog(
                    content, widthPx, heightPx, gravity, xPx, yPx,
                    winBg, bgBlurRadiusPx, focusable, true,
                    dimBackdrop, backdropBlurPx, dimAmount);
            dlg.setOnDismissListener(d -> {
                if (activeOverlayDialog == d) {
                    activeOverlayDialog = null;
                    activeOverlayView = null;
                    activeOverlayParams = null;
                    activePopupTag = null;
                    isOverlayAttached = false;
                }
            });
            Window w = dlg.getWindow();
            if (w != null && focusable) {
                w.setSoftInputMode("spotlight".equals(tag)
                        ? WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                        : WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            }
            if (w != null && "launchpad".equals(tag)) {
                w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            }
            activeOverlayDialog = dlg;
            activeOverlayView = content;
            dlg.show();
            isOverlayAttached = true;
        } catch (Throwable t) {
            Log.e(TAG, "attachGlassOverlay failed (" + tag + ")", t);
        }
    }

    private void attachOverlay(View view, WindowManager.LayoutParams lp, String tag) {
        boolean focusable = (lp.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0;
        boolean dim = (lp.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0;
        int backdropBlur = 0;
        if (Build.VERSION.SDK_INT >= 31 && (lp.flags & WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0) {
            try { backdropBlur = lp.getBlurBehindRadius(); } catch (Throwable ignored) {}
        }
        Drawable winBg = view.getBackground();
        int scopedBlur = 78;
        if ("launchpad".equals(tag)) {
            scopedBlur = 0; // Launchpad uses full-screen backdropBlur=56
        } else if ("cc".equals(tag)) {
            scopedBlur = 84;
            if (winBg == null) winBg = makeGlassPanelDrawable(18);
            view.setBackground(null);
        } else if ("spotlight".equals(tag) || "about".equals(tag)) {
            scopedBlur = 88;
            if (winBg == null) winBg = makeGlassPanelDrawable(18);
            view.setBackground(null);
        } else {
            if (winBg == null) winBg = makeGlassPanelDrawable(14);
            view.setBackground(null);
        }
        if ("launchpad".equals(tag)) {
            Drawable lpBg = view.getBackground();
            view.setBackground(null);
            attachGlassOverlay(view, lp.width, lp.height, lp.gravity, lp.x, lp.y,
                    lpBg, 0, focusable, true, 56, 0.16f, tag);
        } else {
            attachGlassOverlay(view, lp.width, lp.height, lp.gravity, lp.x, lp.y,
                    winBg, scopedBlur, focusable, dim, backdropBlur, dim ? lp.dimAmount : 0f, tag);
        }
    }

    private void showDropdownPopup() {
        if (activeOverlayView != null && activeOverlayParams != null) {
            View content = activeOverlayView;
            int height = activeOverlayParams.height;
            // Long menus (View at a high DPI) scroll instead of running off the bottom of the screen.
            int maxH = getResources().getDisplayMetrics().heightPixels - activeOverlayParams.y - dp(8);
            content.measure(View.MeasureSpec.makeMeasureSpec(activeOverlayParams.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            if (maxH > 0 && content.getMeasuredHeight() > maxH) {
                ScrollView scroll = new ScrollView(this);
                scroll.setVerticalScrollBarEnabled(false);
                scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                content = scroll;
                height = maxH;
            }
            attachGlassOverlay(
                    content,
                    activeOverlayParams.width,
                    height,
                    activeOverlayParams.gravity,
                    activeOverlayParams.x,
                    activeOverlayParams.y,
                    makeGlassPanelDrawable(13),
                    76,
                    false, false, 0, 0f,
                    activePopupTag);
        }
    }

    private void dismissPopup() {
        if (activeOverlayDialog != null) {
            Dialog d = activeOverlayDialog;
            activeOverlayDialog = null;
            try { if (d.isShowing()) d.dismiss(); } catch (Throwable ignored) {}
        } else if (isOverlayAttached && activeOverlayView != null) {
            try { wm.removeView(activeOverlayView); } catch (Throwable ignored) {}
        }
        isOverlayAttached = false;
        activeOverlayView = null;
        activeOverlayParams = null;
        activePopupTag = null;
        // Trim downscaled app icon cache 30s after Spotlight/Launchpad closes so idle RAM stays minimal
        handler.removeCallbacks(iconCacheTrimRunnable);
        handler.postDelayed(iconCacheTrimRunnable, 30000);
    }

    // -------------------------------------------------------------------------
    // Dropdown Menus (Apple, File, View, Window)
    // -------------------------------------------------------------------------

    private void toggleAppleMenu() {
        LinearLayout menu = beginDropdownPopup("apple", 8, 260);
        if (menu == null) return;
        addPopupItem(menu, "About This Legion", this::showAboutThisLegionDialog);
        addPopupDivider(menu);
        addPopupItem(menu, "System Settings...", () -> openSettings(Settings.ACTION_SETTINGS));
        addPopupItem(menu, "App Store (Play Store)", () -> launchPackage("com.android.vending"));
        addPopupDivider(menu);
        addPopupItem(menu, "Finder (Material Files)", () -> openFinder(null));
        addPopupItem(menu, "Spotlight Search...", this::toggleSpotlightModal);
        addPopupItem(menu, "Launchpad (Semua Aplikasi)", this::openLaunchpad);
        addPopupItem(menu, "Terminal (Termux)", () -> launchPackage("com.termux"));
        addPopupDivider(menu);
        addPopupItem(menu, "Control Center...", this::toggleControlCenterPopover);
        addPopupItem(menu, "Mission Control", () -> performGlobalAction(GLOBAL_ACTION_RECENTS));
        addPopupDivider(menu);
        addPopupItem(menu, "Sleep / Lock Screen", () -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN));
        addPopupItem(menu, "Matikan Mode PC (Mode Tablet)", this::exitPcModeToTablet);
        showDropdownPopup();
    }

    private void exitPcModeToTablet() {
        if (!isRawPcModeOn()) return;
        try {
            // Route through ZuiMacOSHook inside SystemUI (invokes PcModeManager.switchPcMode(LAUNCHER)
            // and self-heals zui_pc_mode split-brain if OVDesktopController was already in normal mode).
            Intent hookExit = new Intent(ACTION_ZUI_EXIT_PC_MODE);
            hookExit.setPackage("com.android.systemui");
            sendBroadcast(hookExit);
            Log.i(TAG, "Sent ACTION_EXIT_PC_MODE to switch to Tablet Mode");
            handler.postDelayed(() -> {
                if (isRawPcModeOn()) {
                    Intent fallback = new Intent("com.zui.intent.action.SWITCH_PC_MODE");
                    fallback.setPackage("com.android.systemui");
                    sendBroadcast(fallback);
                    handler.postDelayed(() -> {
                        if (isRawPcModeOn()) {
                            openSettings("com.zui.settings.PC_MODE_SETTINGS");
                        }
                    }, 1200);
                }
            }, 900);
        } catch (Throwable t) {
            Log.w(TAG, "exitPcModeToTablet err", t);
            openSettings("com.zui.settings.PC_MODE_SETTINGS");
        }
    }

    private void toggleFileMenu() {
        LinearLayout menu = beginDropdownPopup("file", 96, 235);
        if (menu == null) return;
        addPopupItem(menu, "Buka Finder (Material Files)", () -> openFinder(null));
        addPopupDivider(menu);
        addPopupItem(menu, "Folder Download", () -> openFinder("/storage/emulated/0/Download"));
        addPopupItem(menu, "Folder Documents", () -> openFinder("/storage/emulated/0/Documents"));
        addPopupItem(menu, "Folder Pictures", () -> openFinder("/storage/emulated/0/Pictures"));
        addPopupItem(menu, "Penyimpanan Internal", () -> openFinder("/storage/emulated/0"));
        addPopupDivider(menu);
        addPopupItem(menu, "Files by Google (Cadangan)", () -> launchPackage(PKG_GOOGLE_FILES));
        showDropdownPopup();
    }

    private void toggleViewMenu() {
        LinearLayout menu = beginDropdownPopup("view", 142, 260);
        if (menu == null) return;
        addPopupItem(menu, "Mode Portrait (Vertikal)", () -> setOrientationExplicit(true));
        addPopupItem(menu, "Mode Landscape (Horizontal)", () -> setOrientationExplicit(false));
        addPopupItem(menu, isAutoRotateOn() ? "✓ Auto-Rotate Aktif" : "Auto-Rotate Mati (Aktifkan)", this::toggleAutoRotate);
        addPopupDivider(menu);
        int curDpi = getPreferredPcModeDpi();
        addPopupItem(menu, (curDpi == 280 ? "✓ " : "") + "Skala PC: 280 dpi (Ekstra Padat)", () -> setPreferredPcModeDpi(280));
        addPopupItem(menu, (curDpi == 300 ? "✓ " : "") + "Skala PC: 300 dpi (Sangat Padat)", () -> setPreferredPcModeDpi(300));
        addPopupItem(menu, (curDpi == 320 ? "✓ " : "") + "Skala PC: 320 dpi (Lebih Padat)", () -> setPreferredPcModeDpi(320));
        addPopupItem(menu, (curDpi == 340 ? "✓ " : "") + "Skala PC: 340 dpi (Padat 13\")", () -> setPreferredPcModeDpi(340));
        addPopupItem(menu, (curDpi == 360 ? "✓ " : "") + "Skala PC: 360 dpi (Seimbang)", () -> setPreferredPcModeDpi(360));
        addPopupItem(menu, (curDpi == 380 ? "✓ " : "") + "Skala PC: 380 dpi (Sedang)", () -> setPreferredPcModeDpi(380));
        addPopupItem(menu, (curDpi == 400 ? "✓ " : "") + "Skala PC: 400 dpi (Native)", () -> setPreferredPcModeDpi(400));
        addPopupItem(menu, (curDpi == 440 ? "✓ " : "") + "Skala PC: 440 dpi (Bawaan ZUI)", () -> setPreferredPcModeDpi(440));
        addPopupDivider(menu);
        String curIconSz = getPreferredDesktopIconSize();
        addPopupItem(menu, ("small".equals(curIconSz) ? "✓ " : "") + "Ikon Desktop: Kecil (Small)", () -> setPreferredDesktopIconSize("small"));
        addPopupItem(menu, ("medium".equals(curIconSz) ? "✓ " : "") + "Ikon Desktop: Sedang (Medium)", () -> setPreferredDesktopIconSize("medium"));
        addPopupItem(menu, ("large".equals(curIconSz) ? "✓ " : "") + "Ikon Desktop: Besar (Large)", () -> setPreferredDesktopIconSize("large"));
        addPopupDivider(menu);
        String curPwr = getPreferredPcPowerProfile();
        addPopupItem(menu, ("eco".equals(curPwr) ? "✓ " : "") + "Daya PC: Hemat (60Hz · Tanpa Blur)", () -> setPreferredPcPowerProfile("eco"));
        addPopupItem(menu, ("balanced".equals(curPwr) ? "✓ " : "") + "Daya PC: Seimbang (90Hz · Optimal)", () -> setPreferredPcPowerProfile("balanced"));
        addPopupItem(menu, ("max".equals(curPwr) ? "✓ " : "") + "Daya PC: Maksimal (120Hz · Penuh)", () -> setPreferredPcPowerProfile("max"));
        addPopupDivider(menu);
        boolean hideStylus = isHideStylusInPcMode();
        addPopupItem(menu, hideStylus ? "✓ Sembunyikan Tombol Stylus" : "Sembunyikan Tombol Stylus", () -> setHideStylusInPcMode(!hideStylus));
        addPopupItem(menu, isDarkTheme() ? "Beralih ke Light Mode" : "Beralih ke Dark Mode", this::toggleDarkMode);
        addPopupItem(menu, "Wallpaper: Sonoma Dark", () -> applyWallpaper(true));
        addPopupItem(menu, "Wallpaper: Sonoma Light", () -> applyWallpaper(false));
        showDropdownPopup();
    }

    private void toggleWindowMenu() {
        int x = isCompactPortrait ? 110 : 192;
        LinearLayout menu = beginDropdownPopup("window", x, 300);
        if (menu == null) return;
        addPopupItem(menu, "Mission Control (Recent Apps)", () -> performGlobalAction(GLOBAL_ACTION_RECENTS));
        addPopupItem(menu, "Tampilkan Desktop (Home)", () -> performGlobalAction(GLOBAL_ACTION_HOME));
        addPopupDivider(menu);
        addPopupItem(menu, isPortraitNow() ? "Putar ke Landscape" : "Putar ke Portrait", this::togglePortraitLandscape);
        addPopupItem(menu, isAutoRotateOn() ? "✓ Auto-Rotate Aktif" : "Aktifkan Auto-Rotate", this::toggleAutoRotate);
        int curDpi = getPreferredPcModeDpi();
        addPopupItem(menu, curDpi == 360 ? "✓ Skala PC: 360 dpi (Beralih 440)" : "Aktifkan Skala PC: 360 dpi",
                () -> setPreferredPcModeDpi(curDpi == 360 ? 440 : 360));
        addPopupDivider(menu);
        addPopupItem(menu, "Navigasi Kembali (Back)", () -> performGlobalAction(GLOBAL_ACTION_BACK));
        addPopupItem(menu, "Launchpad (Semua Aplikasi)", this::openLaunchpad);
        addPopupDivider(menu);
        boolean extend = isExtDisplayExtendPreferred();
        addPopupItem(menu, (extend ? "✓ " : "") + "Layar Eksternal: Extended (Desktop Kedua)", () -> setExtDisplayMode(true));
        addPopupItem(menu, (!extend ? "✓ " : "") + "Layar Eksternal: Mirror (Cermin)", () -> setExtDisplayMode(false));
        addPopupItem(menu, "Posisi Layar Eksternal: " + extScreenPositionLabel(getExtScreenPosition()) + " ▸",
                this::cycleExtScreenPosition);
        final String movePkg = currentAppPkg;
        if (extend && extDesktop != null && extDesktop.isShown() && movePkg != null
                && !movePkg.equals("com.zui.desktoplauncher") && !movePkg.equals("com.zui.launcher")) {
            addPopupItem(menu, "Pindahkan " + currentAppName + " ke Layar Eksternal",
                    () -> extDesktop.launchOnDisplay(movePkg, extDesktop.getDisplayId()));
        }
        boolean extMac = !"0".equals(Settings.Secure.getString(getContentResolver(), ExternalDesktop.KEY_EXT_MACOS));
        addPopupItem(menu, (extMac ? "✓ " : "") + "Desktop macOS di Layar Eksternal", () -> {
            try {
                Settings.Secure.putString(getContentResolver(), ExternalDesktop.KEY_EXT_MACOS, extMac ? "0" : "1");
            } catch (Throwable ignored) {}
        });
        showDropdownPopup();
    }

    // --- PC Mode Extended Display (TV / projector over HDMI or USB-C DP) ---

    private boolean isExtDisplayExtendPreferred() {
        try {
            String v = Settings.Secure.getString(getContentResolver(), KEY_EXT_DISPLAY_MODE);
            return v == null || !"mirror".equals(v.trim());
        } catch (Throwable t) {
            return true;
        }
    }

    // The preference is stored here; the hook in SystemUI applies it live (zui_dp_display_pc_mode is
    // a system setting this app cannot write).
    void setExtDisplayMode(boolean extend) {
        String mode = extend ? "extend" : "mirror";
        try { Settings.Secure.putString(getContentResolver(), KEY_EXT_DISPLAY_MODE, mode); } catch (Throwable ignored) {}
        try {
            Intent i = new Intent(ACTION_ZUI_SET_EXT_DISPLAY_MODE);
            i.setPackage("com.android.systemui");
            i.putExtra("mode", mode);
            sendBroadcast(i);
        } catch (Throwable t) {
            Log.w(TAG, "setExtDisplayMode err", t);
        }
    }

    private int getExtScreenPosition() {
        try {
            return Settings.Global.getInt(getContentResolver(), KEY_EXTEND_SCREEN_POSITION, 3);
        } catch (Throwable t) {
            return 3;
        }
    }

    private static String extScreenPositionLabel(int pos) {
        switch (pos) {
            case 0: return "Kanan";
            case 1: return "Kiri";
            case 2: return "Bawah";
            default: return "Atas";
        }
    }

    // Atas -> Kanan -> Bawah -> Kiri -> Atas (ZUI values: 0 right, 1 left, 2 down, 3 up)
    private void cycleExtScreenPosition() {
        int next;
        switch (getExtScreenPosition()) {
            case 3: next = 0; break;
            case 0: next = 2; break;
            case 2: next = 1; break;
            default: next = 3; break;
        }
        try {
            Settings.Global.putInt(getContentResolver(), KEY_EXTEND_SCREEN_POSITION, next);
        } catch (Throwable t) {
            Log.w(TAG, "cycleExtScreenPosition err", t);
        }
    }

    private void addPopupItem(LinearLayout host, String text, Runnable action) {
        boolean dark = isDarkTheme();
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor(dark ? "#F5FFFFFF" : "#FF16161A"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setPadding(dp(10), dp(7), dp(10), dp(7));

        GradientDrawable pressedBg = new GradientDrawable();
        pressedBg.setColor(Color.parseColor("#FF0A84FF"));
        pressedBg.setCornerRadius(dp(6));
        GradientDrawable hoverBg = new GradientDrawable();
        hoverBg.setColor(Color.parseColor("#CC0A84FF"));
        hoverBg.setCornerRadius(dp(6));

        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed}, pressedBg);
        sld.addState(new int[]{android.R.attr.state_hovered}, hoverBg);
        tv.setBackground(sld);
        tv.setClickable(true);
        tv.setOnClickListener(v -> {
            dismissPopup();
            action.run();
        });
        host.addView(tv);
    }

    private void addPopupDivider(LinearLayout host) {
        boolean dark = isDarkTheme();
        View d = new View(this);
        d.setBackgroundColor(Color.parseColor(dark ? "#26FFFFFF" : "#1C000000"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(4);
        lp.leftMargin = dp(6);
        lp.rightMargin = dp(6);
        host.addView(d, lp);
    }

    // -------------------------------------------------------------------------
    // Authentic macOS Control Center Popover (Top-Right Glass Grid)
    // -------------------------------------------------------------------------

    private void toggleControlCenterPopover() {
        if (isOverlayAttached && "cc".equals(activePopupTag)) {
            dismissPopup();
            return;
        }
        dismissPopup();

        boolean dark = isDarkTheme();
        int fg = Color.parseColor(dark ? "#F5FFFFFF" : "#FF16161A");
        int fgMuted = Color.parseColor(dark ? "#99FFFFFF" : "#8C16161A");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(12));
        root.setBackground(makeGlassPanelDrawable(16));
        root.setElevation(dp(18));

        // Row 1: 2x2 Connectivity & System Mode Tiles
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(makeControlTile("Wi-Fi", isWifiConnected() ? "Terhubung" : "Mati", isWifiConnected(), () -> {
            dismissPopup();
            openSettings(Settings.ACTION_WIFI_SETTINGS);
        }), makeWeightedLp(0, 1f, 0, 0, dp(8), 0));
        row1.addView(makeControlTile("Bluetooth", isBluetoothEnabled() ? "Aktif" : "Mati", isBluetoothEnabled(), () -> {
            dismissPopup();
            openSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
        }), makeWeightedLp(0, 1f, 0, 0, 0, 0));
        root.addView(row1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = dp(8);
        row2.addView(makeControlTile("Auto-Rotate", isAutoRotateOn() ? "Aktif" : "Terkunci", isAutoRotateOn(), () -> {
            toggleAutoRotate();
            dismissPopup();
            toggleControlCenterPopover();
        }), makeWeightedLp(0, 1f, 0, 0, dp(8), 0));
        row2.addView(makeControlTile(dark ? "Dark Mode" : "Light Mode", dark ? "Gelap" : "Terang", dark, () -> {
            dismissPopup();
            toggleDarkMode();
        }), makeWeightedLp(0, 1f, 0, 0, 0, 0));
        root.addView(row2, r2Lp);

        // Row 3: Display Brightness Slider Card
        LinearLayout brightCard = makeSliderCard("Display", fg, fgMuted);
        SeekBar brightSeek = new SeekBar(this);
        brightSeek.setMax(255);
        int curBright = 140;
        try { curBright = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 140); } catch (Throwable ignored) {}
        brightSeek.setProgress(Math.max(10, Math.min(255, curBright)));
        brightSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                try {
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.max(10, progress));
                } catch (Throwable ignored) {}
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        brightCard.addView(brightSeek, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(10);
        root.addView(brightCard, cardLp);

        // Row 4: Sound Volume Slider Card
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        int maxVol = (am != null) ? Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) : 15;
        int curVol = (am != null) ? am.getStreamVolume(AudioManager.STREAM_MUSIC) : 8;
        LinearLayout volCard = makeSliderCard("Sound", fg, fgMuted);
        SeekBar volSeek = new SeekBar(this);
        volSeek.setMax(maxVol);
        volSeek.setProgress(curVol);
        volSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser || am == null) return;
                try { am.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0); } catch (Throwable ignored) {}
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        volCard.addView(volSeek, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams volLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        volLp.topMargin = dp(8);
        root.addView(volCard, volLp);

        // Row 5: PC Mode DPI Scale Segmented Bar
        LinearLayout dpiCard = makeSliderCard("PC Mode Scale (DPI)", fg, fgMuted);
        LinearLayout dpiRow = new LinearLayout(this);
        dpiRow.setOrientation(LinearLayout.HORIZONTAL);
        int curDpi = getPreferredPcModeDpi();
        int[] dpis = new int[]{280, 300, 320, 340, 360, 380, 400, 440};
        final int dpiPerRow = 4;
        for (int i = 0; i < dpis.length; i++) {
            if (i > 0 && i % dpiPerRow == 0) {
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > dpiPerRow) rowLp.topMargin = dp(4);
                dpiCard.addView(dpiRow, rowLp);
                dpiRow = new LinearLayout(this);
                dpiRow.setOrientation(LinearLayout.HORIZONTAL);
            }
            final int d = dpis[i];
            boolean sel = (d == curDpi);
            TextView chip = new TextView(this);
            chip.setText(String.valueOf(d));
            chip.setGravity(Gravity.CENTER);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setTypeface(Typeface.create("sans-serif-medium", sel ? Typeface.BOLD : Typeface.NORMAL));
            chip.setTextColor(sel ? Color.WHITE : fg);
            chip.setPadding(0, dp(6), 0, dp(6));
            chip.setBackground(makeSubCardDrawable(8, sel));
            chip.setOnClickListener(v -> {
                dismissPopup();
                setPreferredPcModeDpi(d);
            });
            dpiRow.addView(chip, makeWeightedLp(0, 1f, 0, 0, (i % dpiPerRow) < dpiPerRow - 1 ? dp(4) : 0, 0));
        }
        LinearLayout.LayoutParams lastDpiRowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (dpis.length > dpiPerRow) lastDpiRowLp.topMargin = dp(4);
        dpiCard.addView(dpiRow, lastDpiRowLp);
        LinearLayout.LayoutParams dpiLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dpiLp.topMargin = dp(8);
        root.addView(dpiCard, dpiLp);

        // Row 5b: Desktop Icon Size Segmented Bar (Small / Medium / Large)
        LinearLayout iconCard = makeSliderCard("Ikon Desktop", fg, fgMuted);
        LinearLayout iconRow = new LinearLayout(this);
        iconRow.setOrientation(LinearLayout.HORIZONTAL);
        String curIconSz = getPreferredDesktopIconSize();
        String[][] iconPresets = new String[][]{
                {"small", "Kecil"},
                {"medium", "Sedang"},
                {"large", "Besar"}
        };
        for (int i = 0; i < iconPresets.length; i++) {
            final String key = iconPresets[i][0];
            final String label = iconPresets[i][1];
            boolean sel = key.equals(curIconSz);
            TextView chip = new TextView(this);
            chip.setText(label);
            chip.setGravity(Gravity.CENTER);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setTypeface(Typeface.create("sans-serif-medium", sel ? Typeface.BOLD : Typeface.NORMAL));
            chip.setTextColor(sel ? Color.WHITE : fg);
            chip.setPadding(0, dp(6), 0, dp(6));
            chip.setBackground(makeSubCardDrawable(8, sel));
            chip.setOnClickListener(v -> {
                setPreferredDesktopIconSize(key);
                dismissPopup();
                toggleControlCenterPopover();
            });
            iconRow.addView(chip, makeWeightedLp(0, 1f, 0, 0, i < iconPresets.length - 1 ? dp(6) : 0, 0));
        }
        iconCard.addView(iconRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        iconLp.topMargin = dp(8);
        root.addView(iconCard, iconLp);

        // Row 5c: PC Mode Power & Refresh Rate Profile (Eco 60Hz / Balanced 90Hz / Max 120Hz)
        LinearLayout pwrCard = makeSliderCard("Mode Daya PC", fg, fgMuted);
        LinearLayout pwrRow = new LinearLayout(this);
        pwrRow.setOrientation(LinearLayout.HORIZONTAL);
        String curPwr = getPreferredPcPowerProfile();
        String[][] pwrPresets = new String[][]{
                {"eco", "Hemat 60Hz"},
                {"balanced", "Optimal 90Hz"},
                {"max", "Maks 120Hz"}
        };
        for (int i = 0; i < pwrPresets.length; i++) {
            final String key = pwrPresets[i][0];
            final String label = pwrPresets[i][1];
            boolean sel = key.equals(curPwr);
            TextView chip = new TextView(this);
            chip.setText(label);
            chip.setGravity(Gravity.CENTER);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            chip.setTypeface(Typeface.create("sans-serif-medium", sel ? Typeface.BOLD : Typeface.NORMAL));
            chip.setTextColor(sel ? Color.WHITE : fg);
            chip.setPadding(0, dp(6), 0, dp(6));
            chip.setBackground(makeSubCardDrawable(8, sel));
            chip.setOnClickListener(v -> {
                setPreferredPcPowerProfile(key);
                dismissPopup();
                toggleControlCenterPopover();
            });
            pwrRow.addView(chip, makeWeightedLp(0, 1f, 0, 0, i < pwrPresets.length - 1 ? dp(5) : 0, 0));
        }
        pwrCard.addView(pwrRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams pwrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pwrLp.topMargin = dp(8);
        root.addView(pwrCard, pwrLp);

        // Row 6: Desktop Utilities (Stylus Pill Toggle + Android Quick Settings fallback)
        LinearLayout utilRow = new LinearLayout(this);
        utilRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams utilLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        utilLp.topMargin = dp(8);
        boolean hideStylus = isHideStylusInPcMode();
        utilRow.addView(makeControlTile("Stylus Pill", hideStylus ? "Tersembunyi" : "Tampil", hideStylus, () -> {
            setHideStylusInPcMode(!hideStylus);
            dismissPopup();
            toggleControlCenterPopover();
        }), makeWeightedLp(0, 1f, 0, 0, dp(8), 0));
        utilRow.addView(makeControlTile("Quick Panel", "ZUI PC Panel ↗", false, () -> {
            dismissPopup();
            openZuiPcQuickPanel();
        }), makeWeightedLp(0, 1f, 0, 0, 0, 0));
        root.addView(utilRow, utilLp);

        int type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(316),
                ViewGroup.LayoutParams.WRAP_CONTENT,
                type,
                flags,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = dp(10);
        lp.y = (barParams != null ? barParams.height : dp(28)) + dp(6);

        root.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_OUTSIDE) {
                dismissPopup();
                return true;
            }
            return false;
        });

        attachOverlay(root, lp, "cc");
    }

    private LinearLayout makeControlTile(String title, String subtitle, boolean active, Runnable onClick) {
        boolean dark = isDarkTheme();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(10), dp(8), dp(10), dp(8));
        box.setBackground(makeSubCardDrawable(11, active));
        box.setClickable(true);
        box.setOnClickListener(v -> onClick.run());

        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t1.setTextColor(active ? Color.WHITE : Color.parseColor(dark ? "#F5FFFFFF" : "#FF16161A"));
        t1.setSingleLine(true);

        TextView t2 = new TextView(this);
        t2.setText(subtitle);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        t2.setTextColor(active ? Color.parseColor("#E6FFFFFF") : Color.parseColor(dark ? "#99FFFFFF" : "#8C16161A"));
        t2.setSingleLine(true);

        box.addView(t1);
        box.addView(t2);
        return box;
    }

    private LinearLayout makeSliderCard(String title, int fg, int fgMuted) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(10), dp(8), dp(10), dp(8));
        card.setBackground(makeSubCardDrawable(11, false));

        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(fgMuted);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.bottomMargin = dp(4);
        card.addView(tv, tLp);
        return card;
    }

    private LinearLayout.LayoutParams makeWeightedLp(int w, float weight, int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    // -------------------------------------------------------------------------
    // Authentic macOS Spotlight Search Modal (Apps + Inline Math + Quick Actions)
    // -------------------------------------------------------------------------

    void preloadAppIndexAsync() {
        new Thread(() -> {
            try {
                PackageManager pm = getPackageManager();
                Intent main = new Intent(Intent.ACTION_MAIN);
                main.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> infos = pm.queryIntentActivities(main, 0);
                List<AppEntry> built = new ArrayList<>();
                for (ResolveInfo ri : infos) {
                    if (ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    CharSequence lbl = ri.loadLabel(pm);
                    String name = (lbl != null && lbl.length() > 0) ? lbl.toString() : pkg;
                    // Metadata only (~40 KB total); icons are lazy-loaded into bounded 4 MB LruCache on demand
                    built.add(new AppEntry(name, pkg));
                }
                Collections.sort(built, Comparator.comparing(a -> a.labelLower));
                synchronized (cachedApps) {
                    cachedApps.clear();
                    cachedApps.addAll(built);
                }
            } catch (Throwable t) {
                Log.w(TAG, "App index err", t);
            }
        }).start();
    }

    private void toggleSpotlightModal() {
        if (isOverlayAttached && "spotlight".equals(activePopupTag)) {
            dismissPopup();
            return;
        }
        dismissPopup();
        if (cachedApps.isEmpty()) preloadAppIndexAsync();

        boolean dark = isDarkTheme();
        int fg = Color.parseColor(dark ? "#F5FFFFFF" : "#FF16161A");
        int fgMuted = Color.parseColor(dark ? "#88FFFFFF" : "#8016161A");

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(makeGlassPanelDrawable(16));
        card.setElevation(dp(24));

        // Search Input Row
        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        SpotlightIconView icon = new SpotlightIconView(this);
        icon.setDark(dark);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        icLp.rightMargin = dp(10);
        inputRow.addView(icon, icLp);

        EditText et = new EditText(this);
        et.setHint("Spotlight Search (apps, math e.g. 250*1.11, commands...)");
        et.setHintTextColor(fgMuted);
        et.setTextColor(fg);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        et.setSingleLine(true);
        et.setBackground(null);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setImeOptions(EditorInfo.IME_ACTION_GO);
        inputRow.addView(et, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeBtn = new TextView(this);
        closeBtn.setText("✕");
        closeBtn.setTextColor(fgMuted);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        closeBtn.setPadding(dp(8), dp(4), dp(4), dp(4));
        closeBtn.setOnClickListener(v -> dismissPopup());
        inputRow.addView(closeBtn);

        card.addView(inputRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View div = new View(this);
        div.setBackgroundColor(Color.parseColor(dark ? "#22FFFFFF" : "#18000000"));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        dLp.topMargin = dp(8);
        dLp.bottomMargin = dp(6);
        card.addView(div, dLp);

        ScrollView scroll = new ScrollView(this);
        LinearLayout resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(resultsBox);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        card.addView(scroll, scLp);

        final Runnable[] topAction = new Runnable[]{null};
        Runnable populate = () -> {
            resultsBox.removeAllViews();
            topAction[0] = null;
            String raw = et.getText() != null ? et.getText().toString().trim() : "";
            String q = raw.toLowerCase(Locale.US);

            // 1. Inline Math Calculator
            Double calc = tryEvalMath(raw);
            if (calc != null && !Double.isNaN(calc) && !Double.isInfinite(calc)) {
                String formatted = new DecimalFormat("#.######").format(calc);
                Runnable copyAct = () -> {
                    try {
                        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Spotlight", formatted));
                        Toast.makeText(this, "Disalin: " + formatted, Toast.LENGTH_SHORT).show();
                    } catch (Throwable ignored) {}
                };
                if (topAction[0] == null) topAction[0] = copyAct;
                addSpotlightRow(resultsBox, null, "= " + formatted, "Kalkulator · Ketuk untuk menyalin", true, copyAct);
            }

            // 2. Quick System Actions matching query (or defaults when empty)
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Finder (Material Files)", "Folder & Berkas", "finder files berkas folder", () -> openFinder(null));
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Downloads", "/sdcard/Download", "download unduhan", () -> openFinder("/storage/emulated/0/Download"));
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Documents", "/sdcard/Documents", "documents dokumen", () -> openFinder("/storage/emulated/0/Documents"));
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Control Center", "Wi-Fi, Brightness, Volume, DPI", "control center wifi bluetooth volume brightness", this::toggleControlCenterPopover);
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Skala 360 dpi (Seimbang)", "Atur kepadatan PC Mode", "360 dpi skala", () -> setPreferredPcModeDpi(360));
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Skala 340 dpi (Padat 13\")", "Atur kepadatan PC Mode", "340 dpi skala", () -> setPreferredPcModeDpi(340));
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Skala 320 dpi (Lebih Padat)", "Atur kepadatan PC Mode", "320 dpi skala", () -> setPreferredPcModeDpi(320));
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Skala 300 dpi (Sangat Padat)", "Atur kepadatan PC Mode", "300 dpi skala", () -> setPreferredPcModeDpi(300));
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Skala 280 dpi (Ekstra Padat)", "Atur kepadatan PC Mode", "280 dpi skala", () -> setPreferredPcModeDpi(280));
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Matikan Mode PC (Mode Tablet)", "Beralih kembali ke antarmuka tablet ZUI", "tablet mode pc matikan keluar exit", this::exitPcModeToTablet);
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Mode Portrait / Landscape", "Putar layar PC Mode", "portrait landscape rotasi putar", this::togglePortraitLandscape);
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Dark / Light Mode", "Ganti tema sistem", "dark light tema mode", this::toggleDarkMode);
            addSpotlightActionIfMatch(resultsBox, topAction, q, "About This Legion", "Spesifikasi perangkat keras", "about tentang legion spek", this::showAboutThisLegionDialog);
            addSpotlightActionIfMatch(resultsBox, topAction, q, "Lock Screen", "Kunci layar perangkat", "lock kunci sleep", () -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN));

            // 3. Installed Apps Search
            List<AppEntry> matches = new ArrayList<>();
            synchronized (cachedApps) {
                for (AppEntry app : cachedApps) {
                    if (q.isEmpty()) {
                        if (matches.size() < 6) matches.add(app);
                    } else if (app.labelLower.startsWith(q)) {
                        matches.add(0, app);
                    } else if (app.labelLower.contains(q) || app.pkg.toLowerCase(Locale.US).contains(q)) {
                        matches.add(app);
                    }
                }
            }
            int limit = Math.min(matches.size(), 10);
            for (int i = 0; i < limit; i++) {
                AppEntry app = matches.get(i);
                Runnable act = () -> launchPackage(app.pkg);
                boolean first = (topAction[0] == null);
                if (first) topAction[0] = act;
                addSpotlightRow(resultsBox, getAppIconBitmap(app.pkg), app.label, "Aplikasi", first, act);
            }
            int rowCount = resultsBox.getChildCount();
            ViewGroup.LayoutParams slp = scroll.getLayoutParams();
            if (slp != null) {
                int wantH = (rowCount > 5) ? dp(240) : ViewGroup.LayoutParams.WRAP_CONTENT;
                if (slp.height != wantH) {
                    slp.height = wantH;
                    scroll.setLayoutParams(slp);
                }
            }
        };

        populate.run();
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { populate.run(); }
        });
        et.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                if (topAction[0] != null) {
                    Runnable run = topAction[0];
                    dismissPopup();
                    run.run();
                }
                return true;
            }
            return false;
        });
        et.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_ESCAPE || keyCode == KeyEvent.KEYCODE_BACK) {
                dismissPopup();
                return true;
            }
            return false;
        });

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int modalW = Math.min(dp(540), (int) (dm.widthPixels * 0.90f));
        int type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        int flags = WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                modalW,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                type,
                flags,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(isCompactPortrait ? 84 : 110);
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
        enableModalBlur(lp, 26, 0.24f);

        card.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_OUTSIDE) {
                dismissPopup();
                return true;
            }
            return false;
        });

        attachOverlay(card, lp, "spotlight");
        et.requestFocus();
    }

    private void addSpotlightActionIfMatch(LinearLayout host, Runnable[] topAction, String q,
                                           String title, String subtitle, String keywords, Runnable action) {
        if (!q.isEmpty() && !title.toLowerCase(Locale.US).contains(q) && !keywords.contains(q)) return;
        if (q.isEmpty() && host.getChildCount() >= 4) return;
        boolean first = (topAction[0] == null);
        if (first) topAction[0] = action;
        addSpotlightRow(host, null, title, subtitle, first, action);
    }

    private void addSpotlightRow(LinearLayout host, Bitmap iconBmp, String title, String subtitle, boolean highlight, Runnable action) {
        boolean dark = isDarkTheme();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(7), dp(10), dp(7));
        row.setClickable(true);

        if (highlight) {
            row.setBackground(makeSubCardDrawable(9, true));
        } else {
            GradientDrawable hover = new GradientDrawable();
            hover.setColor(Color.parseColor(dark ? "#1FFFFFFF" : "#14000000"));
            hover.setCornerRadius(dp(9));
            StateListDrawable sld = new StateListDrawable();
            sld.addState(new int[]{android.R.attr.state_pressed}, hover);
            sld.addState(new int[]{android.R.attr.state_hovered}, hover);
            row.setBackground(sld);
        }

        if (iconBmp != null && !iconBmp.isRecycled()) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(iconBmp);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(24), dp(24));
            ilp.rightMargin = dp(10);
            row.addView(iv, ilp);
        } else {
            TextView badge = new TextView(this);
            badge.setText("⌘");
            badge.setGravity(Gravity.CENTER);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            badge.setTextColor(highlight ? Color.WHITE : Color.parseColor(dark ? "#CCFFFFFF" : "#CC16161A"));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(24), dp(24));
            blp.rightMargin = dp(10);
            row.addView(badge, blp);
        }

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setSingleLine(true);
        t1.setEllipsize(TextUtils.TruncateAt.END);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t1.setTextColor(highlight ? Color.WHITE : Color.parseColor(dark ? "#F5FFFFFF" : "#FF16161A"));

        TextView t2 = new TextView(this);
        t2.setText(subtitle);
        t2.setSingleLine(true);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        t2.setTextColor(highlight ? Color.parseColor("#E0FFFFFF") : Color.parseColor(dark ? "#88FFFFFF" : "#8016161A"));

        texts.addView(t1);
        texts.addView(t2);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.setOnClickListener(v -> {
            dismissPopup();
            action.run();
        });
        host.addView(row);
    }

    /** Lightweight safe arithmetic evaluator for Spotlight inline math (e.g., 250*1.11, (1920+640)/2). */
    private static Double tryEvalMath(String expr) {
        if (expr == null || expr.isEmpty()) return null;
        boolean hasOp = false;
        for (int i = 0; i < expr.length(); i++) {
            char c = expr.charAt(i);
            if (c == '+' || c == '-' || c == '*' || c == '/' || c == '(' || c == ')') hasOp = true;
            else if (!Character.isDigit(c) && c != '.' && c != ' ') return null;
        }
        if (!hasOp) return null;
        try {
            return new Object() {
                int pos = -1, ch;
                void nextChar() { ch = (++pos < expr.length()) ? expr.charAt(pos) : -1; }
                boolean eat(int target) {
                    while (ch == ' ') nextChar();
                    if (ch == target) { nextChar(); return true; }
                    return false;
                }
                double parse() {
                    nextChar();
                    double x = parseExpression();
                    if (pos < expr.length()) throw new RuntimeException("Unexpected");
                    return x;
                }
                double parseExpression() {
                    double x = parseTerm();
                    for (;;) {
                        if (eat('+')) x += parseTerm();
                        else if (eat('-')) x -= parseTerm();
                        else return x;
                    }
                }
                double parseTerm() {
                    double x = parseFactor();
                    for (;;) {
                        if (eat('*')) x *= parseFactor();
                        else if (eat('/')) x /= parseFactor();
                        else return x;
                    }
                }
                double parseFactor() {
                    if (eat('+')) return parseFactor();
                    if (eat('-')) return -parseFactor();
                    double x;
                    int start = this.pos;
                    if (eat('(')) {
                        x = parseExpression();
                        if (!eat(')')) throw new RuntimeException("Unclosed");
                    } else if ((ch >= '0' && ch <= '9') || ch == '.') {
                        while ((ch >= '0' && ch <= '9') || ch == '.') nextChar();
                        x = Double.parseDouble(expr.substring(start, this.pos));
                    } else {
                        throw new RuntimeException("Bad token");
                    }
                    return x;
                }
            }.parse();
        } catch (Throwable ignored) {
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // Authentic "About This Legion" macOS Glass Dialog
    // -------------------------------------------------------------------------

    private void showAboutThisLegionDialog() {
        dismissPopup();
        boolean dark = isDarkTheme();
        int fg = Color.parseColor(dark ? "#F5FFFFFF" : "#FF16161A");
        int fgMuted = Color.parseColor(dark ? "#99FFFFFF" : "#8C16161A");

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(16));
        card.setBackground(makeGlassPanelDrawable(16));
        card.setElevation(dp(22));

        // Emblem icon
        AboutTabletBadgeView badge = new AboutTabletBadgeView(this);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(64), dp(46));
        bLp.bottomMargin = dp(10);
        card.addView(badge, bLp);

        TextView title = new TextView(this);
        title.setText("Legion Tab Y700");
        title.setTextColor(fg);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        card.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Gen 3 (TB321FU) · macOS PC Mode");
        sub.setTextColor(fgMuted);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.bottomMargin = dp(14);
        card.addView(sub, subLp);

        String ramStr = "12/16 GB LPDDR5X";
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                double rawGb = mi.totalMem / (1024.0 * 1024.0 * 1024.0);
                int tier = (rawGb <= 9.0) ? 8 : (rawGb <= 13.0) ? 12 : (rawGb <= 17.0) ? 16 : 24;
                ramStr = tier + " GB LPDDR5X";
            }
        } catch (Throwable ignored) {}

        Rect maxB = wm.getMaximumWindowMetrics().getBounds();
        int longSide = Math.max(maxB.width(), maxB.height());
        int shortSide = Math.min(maxB.width(), maxB.height());
        String dispStr = longSide + " × " + shortSide + " @ " + getCurrentForcedDensity() + " dpi";

        addSpecRow(card, "Chip", "Snapdragon 8 Gen 3 (SM8650)", fg, fgMuted);
        addSpecRow(card, "Memory", ramStr, fg, fgMuted);
        addSpecRow(card, "Display", dispStr, fg, fgMuted);
        addSpecRow(card, "System", "ZUI 17.5 · Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")", fg, fgMuted);
        addSpecRow(card, "Suite", SUITE_VERSION, fg, fgMuted);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = dp(14);

        TextView moreBtn = makeDialogButton("System Settings...", false);
        moreBtn.setOnClickListener(v -> {
            dismissPopup();
            openSettings(Settings.ACTION_DEVICE_INFO_SETTINGS);
        });
        TextView okBtn = makeDialogButton("Tutup", true);
        okBtn.setOnClickListener(v -> dismissPopup());

        btnRow.addView(moreBtn, makeWeightedLp(0, 1f, 0, 0, dp(8), 0));
        btnRow.addView(okBtn, makeWeightedLp(0, 1f, 0, 0, 0, 0));
        card.addView(btnRow, brLp);

        int type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(320),
                ViewGroup.LayoutParams.WRAP_CONTENT,
                type,
                flags,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER;
        enableModalBlur(lp, 26, 0.24f);

        card.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_OUTSIDE) {
                dismissPopup();
                return true;
            }
            return false;
        });
        attachOverlay(card, lp, "about");
    }

    private void addSpecRow(LinearLayout host, String key, String val, int fg, int fgMuted) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, dp(3), 0, dp(3));

        TextView tk = new TextView(this);
        tk.setText(key);
        tk.setGravity(Gravity.END);
        tk.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tk.setTextColor(fgMuted);
        tk.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams kLp = new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT);
        kLp.rightMargin = dp(10);

        TextView tv = new TextView(this);
        tv.setText(val);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTextColor(fg);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);

        r.addView(tk, kLp);
        r.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        host.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private TextView makeDialogButton(String label, boolean primary) {
        boolean dark = isDarkTheme();
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setGravity(Gravity.CENTER);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setTextColor(primary ? Color.WHITE : Color.parseColor(dark ? "#E8FFFFFF" : "#FF16161A"));
        btn.setPadding(dp(10), dp(7), dp(10), dp(7));
        btn.setBackground(makeSubCardDrawable(8, primary));
        btn.setClickable(true);
        return btn;
    }

    // -------------------------------------------------------------------------
    // App Launching, Wallpapers, Responsive Layout & Active App Tracking
    // -------------------------------------------------------------------------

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
        toggleLaunchpadOverlay();
    }

    // -------------------------------------------------------------------------
    // Fullscreen Frosted-Glass macOS Launchpad Overlay
    // -------------------------------------------------------------------------

    private void toggleLaunchpadOverlay() {
        if (isOverlayAttached && "launchpad".equals(activePopupTag)) {
            dismissPopup();
            return;
        }
        dismissPopup();
        dismissNotificationBanner();
        if (cachedApps.isEmpty()) preloadAppIndexAsync();

        boolean dark = isDarkTheme();
        int fg = Color.parseColor(dark ? "#F5FFFFFF" : "#FF16161A");
        int fgMuted = Color.parseColor(dark ? "#99FFFFFF" : "#8016161A");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(Color.parseColor(dark ? "#C40E1017" : "#D2E8EAF2"));
        int padH = dp(isCompactPortrait ? 20 : 64);
        root.setPadding(padH, dp(isCompactPortrait ? 48 : 54), padH, dp(36));
        root.setClickable(true);
        root.setOnClickListener(v -> dismissPopup());

        // Centered macOS Launchpad search pill
        LinearLayout searchPill = new LinearLayout(this);
        searchPill.setOrientation(LinearLayout.HORIZONTAL);
        searchPill.setGravity(Gravity.CENTER_VERTICAL);
        searchPill.setPadding(dp(14), dp(8), dp(12), dp(8));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(Color.parseColor(dark ? "#28FFFFFF" : "#80FFFFFF"));
        pillBg.setCornerRadius(dp(20));
        pillBg.setStroke(Math.max(1, dp(1)), Color.parseColor(dark ? "#44FFFFFF" : "#26000000"));
        searchPill.setBackground(pillBg);
        searchPill.setClickable(true);

        SpotlightIconView sIcon = new SpotlightIconView(this);
        sIcon.setDark(dark);
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(dp(16), dp(16));
        siLp.rightMargin = dp(9);
        searchPill.addView(sIcon, siLp);

        EditText et = new EditText(this);
        et.setHint("Cari aplikasi...");
        et.setHintTextColor(fgMuted);
        et.setTextColor(fg);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        et.setSingleLine(true);
        et.setIncludeFontPadding(false);
        et.setGravity(Gravity.CENTER_VERTICAL);
        et.setPadding(0, 0, 0, 0);
        et.setBackground(null);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchPill.addView(et, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeX = new TextView(this);
        closeX.setText("✕");
        closeX.setTextColor(fgMuted);
        closeX.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        closeX.setPadding(dp(8), 0, dp(2), 0);
        closeX.setOnClickListener(v -> {
            if (et.getText() != null && et.getText().length() > 0) et.setText("");
            else dismissPopup();
        });
        searchPill.addView(closeX);

        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(dp(isCompactPortrait ? 280 : 320), ViewGroup.LayoutParams.WRAP_CONTENT);
        pillLp.bottomMargin = dp(26);
        root.addView(searchPill, pillLp);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout gridHost = new LinearLayout(this);
        gridHost.setOrientation(LinearLayout.VERTICAL);
        gridHost.setClickable(true);
        gridHost.setOnClickListener(v -> dismissPopup());
        scroll.addView(gridHost, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final int cols = isCompactPortrait ? 4 : 6;
        Runnable renderGrid = () -> {
            gridHost.removeAllViews();
            String q = (et.getText() != null) ? et.getText().toString().trim().toLowerCase(Locale.US) : "";
            List<AppEntry> items = new ArrayList<>();
            synchronized (cachedApps) {
                for (AppEntry app : cachedApps) {
                    if (q.isEmpty() || app.labelLower.contains(q) || app.pkg.toLowerCase(Locale.US).contains(q)) {
                        items.add(app);
                    }
                }
            }
            for (int i = 0; i < items.size(); i += cols) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.bottomMargin = dp(18);
                for (int c = 0; c < cols; c++) {
                    int idx = i + c;
                    if (idx < items.size()) {
                        AppEntry app = items.get(idx);
                        LinearLayout cell = new LinearLayout(this);
                        cell.setOrientation(LinearLayout.VERTICAL);
                        cell.setGravity(Gravity.CENTER_HORIZONTAL);
                        cell.setPadding(dp(6), dp(8), dp(6), dp(8));
                        cell.setClickable(true);

                        GradientDrawable hoverBg = new GradientDrawable();
                        hoverBg.setColor(Color.parseColor(dark ? "#22FFFFFF" : "#18000000"));
                        hoverBg.setCornerRadius(dp(14));
                        StateListDrawable sld = new StateListDrawable();
                        sld.addState(new int[]{android.R.attr.state_pressed}, hoverBg);
                        sld.addState(new int[]{android.R.attr.state_hovered}, hoverBg);
                        cell.setBackground(sld);

                        ImageView iv = new ImageView(this);
                        Bitmap icBmp = getAppIconBitmap(app.pkg);
                        if (icBmp != null && !icBmp.isRecycled()) iv.setImageBitmap(icBmp);
                        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(54), dp(54));
                        ivLp.bottomMargin = dp(6);
                        cell.addView(iv, ivLp);

                        TextView tv = new TextView(this);
                        tv.setText(app.label);
                        tv.setTextColor(fg);
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
                        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                        tv.setGravity(Gravity.CENTER);
                        tv.setSingleLine(true);
                        tv.setEllipsize(TextUtils.TruncateAt.END);
                        if (dark) tv.setShadowLayer(4f, 0f, 1.5f, Color.parseColor("#88000000"));
                        cell.addView(tv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                        cell.setOnClickListener(v -> {
                            dismissPopup();
                            launchPackage(app.pkg);
                        });
                        row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    } else {
                        row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
                    }
                }
                gridHost.addView(row, rLp);
            }
        };

        renderGrid.run();
        if (cachedApps.isEmpty()) {
            handler.postDelayed(renderGrid, 450);
        }

        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { renderGrid.run(); }
        });
        et.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_ESCAPE || keyCode == KeyEvent.KEYCODE_BACK) {
                dismissPopup();
                return true;
            }
            return false;
        });

        int type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        int flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                flags,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
        enableModalBlur(lp, 48, 0.16f);

        attachOverlay(root, lp, "launchpad");
    }

    // -------------------------------------------------------------------------
    // macOS Top-Right Floating Notification Banner & Notification Center Drawer
    // -------------------------------------------------------------------------

    private void showNotificationBanner(MacNotificationListener.NotifItem item) {
        if (item == null || !isPcModeActive()) return;
        dismissNotificationBanner();

        boolean dark = isDarkTheme();
        int fg = Color.parseColor(dark ? "#F5FFFFFF" : "#FF16161A");
        int fgMuted = Color.parseColor(dark ? "#99FFFFFF" : "#8C16161A");

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(10), dp(10), dp(10));
        card.setClickable(true);

        if (item.icon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(item.icon);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(34), dp(34));
            ilp.rightMargin = dp(10);
            card.addView(iv, ilp);
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tTitle = new TextView(this);
        tTitle.setText(item.title);
        tTitle.setTextColor(fg);
        tTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tTitle.setSingleLine(true);
        tTitle.setEllipsize(TextUtils.TruncateAt.END);
        topRow.addView(tTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tTime = new TextView(this);
        tTime.setText("sekarang");
        tTime.setTextColor(fgMuted);
        tTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        LinearLayout.LayoutParams tmLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tmLp.leftMargin = dp(6);
        topRow.addView(tTime, tmLp);
        col.addView(topRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (!TextUtils.isEmpty(item.body)) {
            TextView tBody = new TextView(this);
            tBody.setText(item.body);
            tBody.setTextColor(Color.parseColor(dark ? "#DCFFFFFF" : "#D416161A"));
            tBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
            tBody.setMaxLines(2);
            tBody.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(tBody, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        card.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnX = new TextView(this);
        btnX.setText("✕");
        btnX.setTextColor(fgMuted);
        btnX.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btnX.setPadding(dp(8), dp(4), dp(4), dp(4));
        btnX.setOnClickListener(v -> dismissNotificationBanner());
        card.addView(btnX);

        card.setOnClickListener(v -> {
            MacNotificationListener.openNotification(this, item);
            dismissNotificationBanner();
        });

        int yPx = (barParams != null ? barParams.height : dp(28)) + dp(10);
        try {
            Dialog dlg = createGlassOverlayDialog(
                    card,
                    dp(344),
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.END,
                    dp(12), yPx,
                    makeGlassPanelDrawable(16),
                    76,
                    false, false, false, 0, 0f);
            activeBannerDialog = dlg;
            activeBannerView = card;
            dlg.show();
            isBannerAttached = true;
            handler.removeCallbacks(bannerAutoHide);
            handler.postDelayed(bannerAutoHide, 5500);
        } catch (Throwable t) {
            Log.w(TAG, "showNotificationBanner err", t);
        }
    }

    private void dismissNotificationBanner() {
        handler.removeCallbacks(bannerAutoHide);
        if (activeBannerDialog != null) {
            Dialog d = activeBannerDialog;
            activeBannerDialog = null;
            try { if (d.isShowing()) d.dismiss(); } catch (Throwable ignored) {}
        } else if (isBannerAttached && activeBannerView != null) {
            try { wm.removeView(activeBannerView); } catch (Throwable ignored) {}
        }
        isBannerAttached = false;
        activeBannerView = null;
    }

    private void toggleNotificationCenterDrawer() {
        if (isOverlayAttached && "notif_center".equals(activePopupTag)) {
            dismissPopup();
            return;
        }
        dismissPopup();
        dismissNotificationBanner();

        boolean dark = isDarkTheme();
        int fg = Color.parseColor(dark ? "#F5FFFFFF" : "#FF16161A");
        int fgMuted = Color.parseColor(dark ? "#99FFFFFF" : "#8C16161A");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(12));
        root.setBackground(makeGlassPanelDrawable(16));
        root.setElevation(dp(18));

        // Header: Date + Clear All button
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE, d MMMM", new Locale("id", "ID"));
        TextView tvDate = new TextView(this);
        tvDate.setText(dateFmt.format(new Date()));
        tvDate.setTextColor(fg);
        tvDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tvDate.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        header.addView(tvDate, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView clearBtn = new TextView(this);
        clearBtn.setText("Bersihkan");
        clearBtn.setTextColor(Color.parseColor("#FF0A84FF"));
        clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        clearBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        clearBtn.setPadding(dp(8), dp(4), dp(4), dp(4));
        clearBtn.setOnClickListener(v -> MacNotificationListener.clearAllDismissible());
        header.addView(clearBtn);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = dp(10);
        root.addView(header, hLp);

        // Compact Status Widget Pill
        LinearLayout widget = new LinearLayout(this);
        widget.setOrientation(LinearLayout.HORIZONTAL);
        widget.setGravity(Gravity.CENTER_VERTICAL);
        widget.setPadding(dp(10), dp(8), dp(10), dp(8));
        widget.setBackground(makeSubCardDrawable(11, false));
        TextView wTxt = new TextView(this);
        String batTxt = (tvBatteryPct != null && tvBatteryPct.getText() != null) ? tvBatteryPct.getText().toString() : "100%";
        wTxt.setText("Legion Y700 · " + getCurrentForcedDensity() + " dpi · Baterai " + batTxt);
        wTxt.setTextColor(fgMuted);
        wTxt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        widget.addView(wTxt);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wLp.bottomMargin = dp(10);
        root.addView(widget, wLp);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        notifCenterListBox = new LinearLayout(this);
        notifCenterListBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(notifCenterListBox);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int maxListH = Math.min(dp(380), (int) (dm.heightPixels * 0.52f));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxListH));

        refreshNotificationCenterList();

        // Bottom link to native ZUI PC Mode Notification List Window (avoids stuck Tablet NotificationShade)
        TextView shadeLink = new TextView(this);
        shadeLink.setText("ZUI Notification Panel ↗");
        shadeLink.setGravity(Gravity.CENTER);
        shadeLink.setTextColor(fgMuted);
        shadeLink.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        shadeLink.setPadding(dp(8), dp(8), dp(8), dp(4));
        shadeLink.setBackground(makeSubCardDrawable(9, false));
        shadeLink.setOnClickListener(v -> {
            dismissPopup();
            openZuiPcNotificationPanel();
        });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = dp(10);
        root.addView(shadeLink, sLp);

        int type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(344),
                ViewGroup.LayoutParams.WRAP_CONTENT,
                type,
                flags,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = dp(10);
        lp.y = (barParams != null ? barParams.height : dp(28)) + dp(6);

        root.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_OUTSIDE) {
                dismissPopup();
                return true;
            }
            return false;
        });

        attachOverlay(root, lp, "notif_center");
    }

    private void refreshNotificationCenterList() {
        if (notifCenterListBox == null) return;
        notifCenterListBox.removeAllViews();
        boolean dark = isDarkTheme();
        int fg = Color.parseColor(dark ? "#F5FFFFFF" : "#FF16161A");
        int fgMuted = Color.parseColor(dark ? "#99FFFFFF" : "#8C16161A");

        List<MacNotificationListener.NotifItem> items = MacNotificationListener.getSnapshot();
        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(MacNotificationListener.isConnected()
                    ? "Tidak ada notifikasi baru"
                    : "Aktifkan izin Notification Access untuk banner macOS");
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(fgMuted);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            empty.setPadding(dp(12), dp(36), dp(12), dp(36));
            notifCenterListBox.addView(empty);
            return;
        }

        long now = System.currentTimeMillis();
        for (MacNotificationListener.NotifItem n : items) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(10), dp(9), dp(8), dp(9));
            card.setBackground(makeSubCardDrawable(12, false));
            card.setClickable(true);

            if (n.icon != null) {
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(n.icon);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(28), dp(28));
                ilp.rightMargin = dp(9);
                card.addView(iv, ilp);
            }

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            TextView t1 = new TextView(this);
            t1.setText(n.title);
            t1.setTextColor(fg);
            t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            t1.setSingleLine(true);
            t1.setEllipsize(TextUtils.TruncateAt.END);
            top.addView(t1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tAge = new TextView(this);
            long mins = Math.max(0, (now - n.postTime) / 60000L);
            tAge.setText(mins == 0 ? "baru" : (mins < 60 ? mins + "m" : (mins / 60) + "j"));
            tAge.setTextColor(fgMuted);
            tAge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
            top.addView(tAge);
            col.addView(top);

            if (!TextUtils.isEmpty(n.body)) {
                TextView t2 = new TextView(this);
                t2.setText(n.body);
                t2.setTextColor(Color.parseColor(dark ? "#D0FFFFFF" : "#C816161A"));
                t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.3f);
                t2.setMaxLines(2);
                t2.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(t2);
            }
            card.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (n.clearable) {
                TextView x = new TextView(this);
                x.setText("✕");
                x.setTextColor(fgMuted);
                x.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                x.setPadding(dp(8), dp(4), dp(4), dp(4));
                x.setOnClickListener(v -> MacNotificationListener.dismissKey(n.key));
                card.addView(x);
            }

            card.setOnClickListener(v -> {
                MacNotificationListener.openNotification(this, n);
                dismissPopup();
            });

            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.bottomMargin = dp(7);
            notifCenterListBox.addView(card, cLp);
        }
    }

    private void openZuiPcQuickPanel() {
        try {
            // Route through ZuiMacOSHook inside SystemUI to open ZUI's floating NavPanelManager
            // instead of GLOBAL_ACTION_QUICK_SETTINGS, which opens the stuck non-focusable Tablet shade.
            Intent i = new Intent(ACTION_ZUI_PC_QUICK_PANEL);
            i.setPackage("com.android.systemui");
            sendBroadcast(i);
        } catch (Throwable t) {
            Log.w(TAG, "openZuiPcQuickPanel err", t);
        }
    }

    private void openZuiPcNotificationPanel() {
        try {
            Intent i = new Intent(ACTION_ZUI_PC_NOTIF_PANEL);
            i.setPackage("com.android.systemui");
            sendBroadcast(i);
        } catch (Throwable t) {
            Log.w(TAG, "openZuiPcNotificationPanel err", t);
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
                    if (barDialog != null && barDialog.getWindow() != null) {
                        barDialog.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, wantH);
                    } else if (isBarAttached && barRoot != null) {
                        try { wm.updateViewLayout(barRoot, barParams); } catch (Throwable ignored) {}
                    }
                }
            }
            applyBarTheme();
            updateClock();
            updateRotateIndicator();
        } catch (Throwable ignored) {}
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (extDesktop != null) extDesktop.onConfigChanged();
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
        if (wifiView != null) wifiView.setConnected(isWifiConnected());
    }

    boolean isIgnoredPackage(String pkg) {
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
        currentAppPkg = resolvedPkg;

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
        if (event != null && extDesktop != null) extDesktop.onA11yEvent();
        if (event == null || !screenInteractive || !isRawPcModeOn()) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastA11yRefreshMs >= 120L) {
            lastA11yRefreshMs = now;
            refreshPcModeVisibility();
            refreshActiveAppFromWindows(event);
        } else {
            handler.removeCallbacks(deferredA11yRefresh);
            handler.postDelayed(deferredA11yRefresh, 120L);
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            appIconCache.evictAll();
        }
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        if (extDesktop != null) extDesktop.stop();
        stopPeriodicRefresh();
        handler.removeCallbacks(iconCacheTrimRunnable);
        appIconCache.evictAll();
        MacNotificationListener.setCallback(null);
        try { unregisterReceiver(sysReceiver); } catch (Throwable ignored) {}
        try { getContentResolver().unregisterContentObserver(pcModeObserver); } catch (Throwable ignored) {}
        dismissPopup();
        dismissNotificationBanner();
        if (barDialog != null) {
            try { if (barDialog.isShowing()) barDialog.dismiss(); } catch (Throwable ignored) {}
            barDialog = null;
            isBarAttached = false;
        } else if (isBarAttached && barRoot != null) {
            try { wm.removeView(barRoot); } catch (Throwable ignored) {}
            isBarAttached = false;
        }
        super.onDestroy();
    }

    // -------------------------------------------------------------------------
    // Vector Menu Bar Icons (Theme-Adaptive Light & Dark)
    // -------------------------------------------------------------------------

    static class AppleLogoView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean dark = true;
        AppleLogoView(Context c) { super(c); p.setStyle(Paint.Style.FILL); }
        void setDark(boolean d) { dark = d; invalidate(); }
        @Override
        protected void onDraw(Canvas canvas) {
            p.setColor(dark ? Color.WHITE : Color.parseColor("#FF16161A"));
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
        private boolean dark = true;
        SpotlightIconView(Context c) { super(c); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); }
        void setDark(boolean d) { dark = d; invalidate(); }
        @Override
        protected void onDraw(Canvas canvas) {
            p.setColor(Color.parseColor(dark ? "#E8FFFFFF" : "#D816161A"));
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            p.setStrokeWidth(Math.max(1.8f, s * 0.11f));
            float r = s * 0.27f;
            float cx = w * 0.44f, cy = h * 0.44f;
            canvas.drawCircle(cx, cy, r, p);
            canvas.drawLine(cx + r * 0.72f, cy + r * 0.72f, cx + r * 1.48f, cy + r * 1.48f, p);
        }
    }

    private static class RotateIconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcRect = new RectF();
        private boolean autoRotate = false;
        private boolean portrait = false;
        private boolean dark = true;

        RotateIconView(Context c) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        void setDark(boolean d) { dark = d; invalidate(); }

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
            int normal = Color.parseColor(dark ? "#E8FFFFFF" : "#D816161A");
            p.setColor(autoRotate ? Color.parseColor(dark ? "#64D2FF" : "#007AFF") : normal);
            p.setStrokeWidth(Math.max(1.5f, s * 0.095f));
            float r = s * 0.34f;
            float cx = w * 0.5f, cy = h * 0.5f;
            arcRect.set(cx - r, cy - r, cx + r, cy + r);
            canvas.drawArc(arcRect, 40f, 275f, false, p);
            float rad = (float) Math.toRadians(315.0);
            float ax = cx + r * (float) Math.cos(rad);
            float ay = cy + r * (float) Math.sin(rad);
            float a = s * 0.16f;
            canvas.drawLine(ax, ay, ax - a * 1.0f, ay - a * 0.10f, p);
            canvas.drawLine(ax, ay, ax - a * 0.12f, ay - a * 0.95f, p);
            p.setStrokeWidth(Math.max(1.2f, s * 0.08f));
            float rw = portrait ? s * 0.14f : s * 0.24f;
            float rh = portrait ? s * 0.24f : s * 0.14f;
            canvas.drawRoundRect(new RectF(cx - rw / 2f, cy - rh / 2f, cx + rw / 2f, cy + rh / 2f), 2f, 2f, p);
        }
    }

    private static class ControlCenterIconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean dark = true;
        ControlCenterIconView(Context c) { super(c); }
        void setDark(boolean d) { dark = d; invalidate(); }
        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float pw = w * 0.72f, ph = h * 0.30f;
            float ox = (w - pw) / 2f;
            float r = ph / 2f;
            int fg = Color.parseColor(dark ? "#E6FFFFFF" : "#D816161A");
            int bg = Color.parseColor(dark ? "#D916161C" : "#DDF3F4F8");
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.4f, h * 0.08f));
            p.setColor(fg);
            canvas.drawRoundRect(new RectF(ox, h * 0.16f, ox + pw, h * 0.16f + ph), r, r, p);
            p.setStyle(Paint.Style.FILL);
            canvas.drawCircle(ox + r, h * 0.16f + r, r * 0.72f, p);
            canvas.drawRoundRect(new RectF(ox, h * 0.56f, ox + pw, h * 0.56f + ph), r, r, p);
            p.setColor(bg);
            canvas.drawCircle(ox + pw - r, h * 0.56f + r, r * 0.72f, p);
        }
    }

    static class WifiIconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean connected = true;
        private boolean dark = true;
        WifiIconView(Context c) { super(c); }
        void setConnected(boolean v) { connected = v; invalidate(); }
        void setDark(boolean d) { dark = d; invalidate(); }
        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            int onC = Color.parseColor(dark ? "#F0FFFFFF" : "#E016161A");
            int offC = Color.parseColor(dark ? "#55FFFFFF" : "#4416161A");
            p.setColor(connected ? onC : offC);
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

    static class BatteryPillView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int pct = 100;
        private boolean charging = false;
        private boolean dark = true;
        BatteryPillView(Context c) { super(c); }
        void setState(int pVal, boolean chg) { pct = pVal; charging = chg; invalidate(); }
        void setDark(boolean d) { dark = d; invalidate(); }
        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float bodyW = w * 0.86f;
            float pad = Math.max(1.5f, h * 0.12f);
            float r = h * 0.24f;
            int outline = Color.parseColor(dark ? "#D8FFFFFF" : "#B816161A");
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.3f, h * 0.10f));
            p.setColor(outline);
            canvas.drawRoundRect(new RectF(pad, pad, bodyW, h - pad), r, r, p);
            p.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(new RectF(bodyW + pad * 0.5f, h * 0.30f, w - pad * 0.4f, h * 0.70f), 2f, 2f, p);
            float innerL = pad * 2.1f, innerT = pad * 2.1f, innerR = bodyW - pad * 1.1f, innerB = h - pad * 2.1f;
            float fillW = (innerR - innerL) * (pct / 100f);
            if (charging) p.setColor(Color.parseColor("#30D158"));
            else if (pct <= 20) p.setColor(Color.parseColor("#FF453A"));
            else p.setColor(Color.parseColor(dark ? "#E6FFFFFF" : "#D816161A"));
            canvas.drawRoundRect(new RectF(innerL, innerT, innerL + Math.max(2f, fillW), innerB), r * 0.45f, r * 0.45f, p);
        }
    }

    /** Crisp vector tablet illustration for the About This Legion glass modal. */
    private static class AboutTabletBadgeView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        AboutTabletBadgeView(Context c) { super(c); }
        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float pad = 3f;
            RectF bezel = new RectF(pad, pad, w - pad, h - pad);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.parseColor("#FF1C1E24"));
            canvas.drawRoundRect(bezel, 12f, 12f, p);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.4f);
            p.setColor(Color.parseColor("#88A2B0C4"));
            canvas.drawRoundRect(bezel, 12f, 12f, p);

            RectF screen = new RectF(pad + 5f, pad + 5f, w - pad - 5f, h - pad - 5f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(screen.left, screen.top, screen.right, screen.bottom,
                    new int[]{Color.parseColor("#FF1E64C8"), Color.parseColor("#FF39A0ED"), Color.parseColor("#FF48C774")},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(screen, 8f, 8f, p);
            p.setShader(null);
        }
    }
}
