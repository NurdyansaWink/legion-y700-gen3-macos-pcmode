package com.legion.macos.hook;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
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
import android.graphics.pdf.PdfRenderer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.SurfaceControl;
import android.view.SurfaceControlViewHost;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {
    private static final String TAG = "ZuiMacOSHook";
    private static final String ACTION_TOGGLE_PC_QUICK_PANEL = "com.legion.macos.hook.ACTION_TOGGLE_PC_QUICK_PANEL";
    private static final String ACTION_TOGGLE_PC_NOTIF_PANEL = "com.legion.macos.hook.ACTION_TOGGLE_PC_NOTIF_PANEL";
    private static final String ACTION_EXIT_PC_MODE = "com.legion.macos.hook.ACTION_EXIT_PC_MODE";
    private static final String ACTION_REFRESH_DOCK_BLUR = "com.legion.macos.hook.ACTION_REFRESH_DOCK_BLUR";
    private static final String ACTION_SET_EXT_DISPLAY_MODE = "com.legion.macos.hook.ACTION_SET_EXT_DISPLAY_MODE";
    // extras: "pkg" (String), "display" (int target display id)
    private static final String ACTION_MOVE_TASK_TO_DISPLAY = "com.legion.macos.hook.ACTION_MOVE_TASK_TO_DISPLAY";
    // Settings.Secure: "extend" (default) keeps PC Mode on the tablet and makes an HDMI/DP display a second
    // desktop; "mirror" restores ZUI stock behaviour (PC Mode always mirrored).
    private static final String KEY_EXT_DISPLAY_MODE = "legion_pc_external_display";
    // Settings.Secure: "0" keeps ZUI StatusBar2/Taskbar_dp on the external display (no macOS desktop there).
    private static final String KEY_EXT_MACOS = "legion_pc_ext_macos";
    private static final String PKG_ZUI_TABLET_LAUNCHER = "com.zui.launcher";
    private static final String ACTION_SET_DESKTOP_ICON_SIZE = "com.legion.macos.hook.ACTION_SET_DESKTOP_ICON_SIZE";
    private static final String ACTION_SYNC_DESKTOP_ICON_SIZE = "com.legion.macos.menubar.ACTION_SYNC_DESKTOP_ICON_SIZE";
    private static final String KEY_DESKTOP_ICON_SIZE = "legion_desktop_icon_size";
    private static final String KEY_TABLET_NAV_MODE = "legion_tablet_nav_mode";
    private static final String PKG_DESKTOP_LAUNCHER = "com.zui.desktoplauncher";
    private static final String PKG_MATERIAL_FILES = "me.zhanghai.android.files";
    private static final String PKG_GOOGLE_FILES = "com.google.android.apps.nbu.files";
    private static final int TAG_WINDOW_DONE = 0x5A4D0001;
    private static final int TAG_MACOS_DOCK_ITEM = 0x5A4D0009;
    private static final int TAG_CENTER_LISTENER = 0x5A4D000A;
    private static final int TAG_ROOT_CENTER_LISTENER = 0x5A4D000B;
    private static final int TAG_TRAFFIC_GROUP = 0x5A4D000C;
    private static final int TAG_WIN_DECOR_REF = 0x5A4D000D;
    private static final int TAG_DOCK_HOVER_DONE = 0x5A4D000E;
    private static final int TAG_TRAFFIC_VIEWS = 0x5A4D000F;
    private static final int TAG_MF_STATUS_BAR = 0x5A4D0026;
    private static final int TAG_MF_FILE_OBJ = 0x5A4D0027;
    private static final int TAG_MF_CTX_MENU_WIRED = 0x5A4D0028;
    private static final int TAG_DESKTOP_MENU_ADDED = 0x5A4D0029;
    private static final int TAG_DESKTOP_BUBBLE_RESIZING = 0x5A4D002A;
    private static final int TAG_DOCK_BG_STATE = 0x5A4D002B;

    private static volatile WeakReference<Activity> sDesktopLauncherRef = null;
    private static volatile boolean sDesktopBridgeRegistered = false;
    private static volatile String sCurrentDesktopIconSize = "small";
    private static volatile int sOrigDesktopIconPx = 150;
    private static volatile int sOrigDesktopTextPx = 35;
    private static volatile int sOrigDesktopFolderPx = 150;

    private static volatile Context sSysUiContext = null;
    private static volatile View sWorkNavDock = null;
    private static volatile FinderDockIcon sFinderDockIcon = null;
    private static volatile TextView sFinderStatusBar = null;
    private static volatile String sLastMfSubtitle = "";
    private static volatile List<?> sCurrentMfFileItems = null;
    private static volatile WeakReference<Object> sCurrentMfAdapterRef = null;
    private static volatile WeakReference<Activity> sCurrentMfActivityRef = null;
    private static volatile File sLastHoveredFile = null;
    private static volatile Dialog sActiveQuickLookDialog = null;
    private static volatile boolean sPcObserverRegistered = false;
    private static volatile boolean sPcPanelBridgeRegistered = false;
    private static volatile Class<?> sOvDesktopCls = null;
    private static volatile Class<?> sOvcPcModeUtilsCls = null;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if ("android".equals(lpparam.packageName) || "system".equals(lpparam.packageName)) {
            XposedBridge.log(TAG + " v2.9.8: Loaded inside system_server (" + lpparam.packageName + ")");
            hookSystemServerPcRotation(lpparam.classLoader);
            hookExternalDisplayInput(lpparam.classLoader);
            return;
        }
        if ("com.android.systemui".equals(lpparam.packageName)) {
            XposedBridge.log(TAG + " v2.9.8: Loaded inside com.android.systemui");
            hookProjectionExtend(lpparam.classLoader);
            hookExternalDisplayBars();
            hookCrossDisplayWindowDrag(lpparam.classLoader);
            hookWindowDecor(lpparam.classLoader);
            hookBarBackground(lpparam.classLoader);
            hookPcDock(lpparam.classLoader);
            hookTabletNavModeGuard(lpparam.classLoader);
            hookTabletDockAutoHide();
            return;
        }
        if (lpparam.packageName != null && lpparam.packageName.startsWith("cn.wps.moffice")) {
            // slide shows run in the ":presentation1".. processes
            XposedBridge.log(TAG + " v2.9.8: Loaded inside " + lpparam.processName + " (presenter on external HDMI display)");
            hookWpsExternalDisplay(lpparam.classLoader);
            return;
        }
        if (PKG_MATERIAL_FILES.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + " v2.9.8: Loaded inside " + PKG_MATERIAL_FILES + " (PC-Mode-Only Nautilus / macOS Finder + Glass Quick Look)");
            hookMaterialFilesFinderGrid(lpparam.classLoader);
            return;
        }
        if (PKG_ZUI_TABLET_LAUNCHER.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + " v2.9.8: Loaded inside " + PKG_ZUI_TABLET_LAUNCHER + " (hide Taskbar_dp under external macOS desktop)");
            hookExternalDisplayBars();
            return;
        }
        if (PKG_DESKTOP_LAUNCHER.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + " v2.9.8: Loaded inside " + PKG_DESKTOP_LAUNCHER + " (PC Desktop Icon Size: Small/Medium/Large)");
            hookDesktopLauncher(lpparam.classLoader);
        }
    }

    // =========================================================================
    // PART A: system_server (android) — Unlock Portrait & Smart Freeform Bounds
    // =========================================================================

    private static boolean isUnderPcDesktopMode(ClassLoader cl) {
        try {
            if (sOvDesktopCls == null) {
                sOvDesktopCls = XposedHelpers.findClassIfExists("com.android.server.wm.OVDesktopController", cl);
            }
            if (sOvDesktopCls == null) return false;
            Object res = XposedHelpers.callStaticMethod(sOvDesktopCls, "isUnderPcDesktopMode");
            return Boolean.TRUE.equals(res);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void hookSystemServerPcRotation(ClassLoader cl) {
        // 1. DisplayContent.getOrientation(): remove hardcoded SCREEN_ORIENTATION_LANDSCAPE in PC Mode
        try {
            Class<?> dcCls = XposedHelpers.findClassIfExists("com.android.server.wm.DisplayContent", cl);
            if (dcCls != null) {
                XposedHelpers.findAndHookMethod(dcCls, "getOrientation", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (!isUnderPcDesktopMode(cl)) return;
                            Object dc = param.thisObject;
                            if (dc == null) return;
                            int displayId = (Integer) XposedHelpers.callMethod(dc, "getDisplayId");
                            if (displayId != 0) return;

                            Object top = null;
                            try {
                                top = XposedHelpers.callMethod(dc, "topRunningActivity", true);
                            } catch (Throwable ignored) {
                                try { top = XposedHelpers.callMethod(dc, "topRunningActivity"); } catch (Throwable ignored2) {}
                            }

                            if (top == null) {
                                param.setResult(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                                return;
                            }

                            String pkg = null;
                            try { pkg = (String) XposedHelpers.getObjectField(top, "packageName"); } catch (Throwable ignored) {}
                            int winMode = 0;
                            try { winMode = (Integer) XposedHelpers.callMethod(top, "getWindowingMode"); } catch (Throwable ignored) {}
                            int reqOri = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
                            try { reqOri = (Integer) XposedHelpers.callMethod(top, "getRequestedOrientation"); } catch (Throwable ignored) {}

                            // Desktop launcher, Launchpad, or Freeform windows: always allow full Portrait/Landscape
                            if ("com.zui.desktoplauncher".equals(pkg)
                                    || "com.zui.launcher".equals(pkg)
                                    || winMode == 5 /* WINDOWING_MODE_FREEFORM */) {
                                param.setResult(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                                return;
                            }

                            // Fullscreen app: honor explicit SENSOR_LANDSCAPE / REVERSE_LANDSCAPE (e.g. games),
                            // but unlock ZUI's blanket PC Mode SCREEN_ORIENTATION_LANDSCAPE (0) override!
                            if (reqOri == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                    || reqOri == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                                    || reqOri == ActivityInfo.SCREEN_ORIENTATION_USER
                                    || reqOri == ActivityInfo.SCREEN_ORIENTATION_BEHIND
                                    || reqOri == ActivityInfo.SCREEN_ORIENTATION_SENSOR
                                    || reqOri == ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                                    || reqOri == ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                                    || reqOri == -2 /* SCREEN_ORIENTATION_UNSET */) {
                                param.setResult(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                            } else {
                                param.setResult(reqOri);
                            }
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + " DisplayContent.getOrientation hook err: " + t);
                        }
                    }
                });
                XposedBridge.log(TAG + ": Hooked DisplayContent.getOrientation (Portrait PC Mode unlocked)");

                // Auto-clamp ALREADY-OPEN Freeform windows cleanly inside new display bounds when rotating Landscape <-> Portrait
                XposedBridge.hookAllMethods(dcCls, "applyRotation", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (!isUnderPcDesktopMode(cl)) return;
                            Object dc = param.thisObject;
                            if (dc == null) return;
                            int displayId = (Integer) XposedHelpers.callMethod(dc, "getDisplayId");
                            if (displayId != 0) return;
                            Object dbObj = XposedHelpers.callMethod(dc, "getBounds");
                            if (!(dbObj instanceof Rect)) return;
                            Rect db = (Rect) dbObj;
                            int dw = db.width();
                            int dh = db.height();
                            if (dw <= 0 || dh <= 0) return;

                            Object tda = XposedHelpers.callMethod(dc, "getDefaultTaskDisplayArea");
                            if (tda == null) return;
                            int childCount = (Integer) XposedHelpers.callMethod(tda, "getChildCount");
                            int safeLeft = 28;
                            int safeRight = dw - 28;
                            int safeTop = 140;
                            int safeBottom = dh - 156;
                            int maxW = (dh > dw) ? Math.round(dw * 0.90f) : (safeRight - safeLeft);
                            int maxH = safeBottom - safeTop;
                            if (maxW <= 200 || maxH <= 200) return;

                            for (int i = 0; i < childCount; i++) {
                                Object child = XposedHelpers.callMethod(tda, "getChildAt", i);
                                if (child == null) continue;
                                Object isFf = null;
                                try { isFf = XposedHelpers.callMethod(child, "inFreeformWindowingMode"); } catch (Throwable ignored) {}
                                if (!Boolean.TRUE.equals(isFf)) continue;
                                Object curBoundsObj = XposedHelpers.callMethod(child, "getBounds");
                                if (!(curBoundsObj instanceof Rect)) continue;
                                Rect orig = (Rect) curBoundsObj;
                                if (orig.isEmpty()) continue;
                                Rect r = new Rect(orig);
                                if (r.width() > maxW) r.right = r.left + maxW;
                                if (r.height() > maxH) r.bottom = r.top + maxH;
                                if (r.right > safeRight) r.offset(safeRight - r.right, 0);
                                if (r.left < safeLeft) r.offset(safeLeft - r.left, 0);
                                if (r.bottom > safeBottom) r.offset(0, safeBottom - r.bottom);
                                if (r.top < safeTop) r.offset(0, safeTop - r.top);
                                if (!r.equals(orig)) {
                                    XposedHelpers.callMethod(child, "setBounds", r);
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked DisplayContent.applyRotation (auto-clamp live Freeform bounds on rotation)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " DisplayContent hook init err: " + t);
        }

        // 2. PcModeBlackAnimation: stop freezing rotation to ROTATION_90 and prevent black-surface stall when entering from Portrait
        try {
            Class<?> animCls = XposedHelpers.findClassIfExists("com.android.server.wm.PcModeBlackAnimation", cl);
            if (animCls != null) {
                XposedBridge.hookAllMethods(animCls, "fixOrientation", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        // Preserve user's Auto-Rotate and Portrait/Landscape orientation across PC Mode transitions
                        param.setResult(null);
                    }
                });
                XposedBridge.hookAllMethods(animCls, "showSurfaceAnimation", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (param.args != null && param.args.length > 0 && Boolean.TRUE.equals(param.args[0])) {
                                // Hide mBlackSurfaceControl immediately when entering from Portrait (no landscape snap wait)
                                XposedHelpers.callMethod(param.thisObject, "updateDisplayRotation", 1);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.hookAllMethods(animCls, "hideSurfaceAnimation", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Object tx = XposedHelpers.getObjectField(param.thisObject, "mTransaction");
                            Object blackSc = XposedHelpers.getObjectField(param.thisObject, "mBlackSurfaceControl");
                            if (tx != null && blackSc != null) {
                                Object resTx = XposedHelpers.callMethod(tx, "hide", blackSc);
                                if (resTx != null) XposedHelpers.callMethod(resTx, "apply");
                                else XposedHelpers.callMethod(tx, "apply");
                            }
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked PcModeBlackAnimation (no forced landscape freeze / safe portrait entry)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " PcModeBlackAnimation hook init err: " + t);
        }

        // 3. OVDesktopController: Portrait-safe & Dock-safe Freeform window sizing/clamping
        try {
            Class<?> ovCls = XposedHelpers.findClassIfExists("com.android.server.wm.OVDesktopController", cl);
            if (ovCls != null) {
                sOvDesktopCls = ovCls;
                XposedBridge.hookAllMethods(ovCls, "getDefaultFreeformSizeInternal", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (!isUnderPcDesktopMode(cl)) return;
                            if (param.args == null || param.args.length < 4) return;
                            Object tda = param.args[0];
                            if (!(param.args[3] instanceof Rect) || tda == null) return;
                            Rect out = (Rect) param.args[3];
                            Rect stable = new Rect();
                            try {
                                XposedHelpers.callMethod(tda, "getStableRect", stable);
                            } catch (Throwable ignored) {
                                Object b = XposedHelpers.callMethod(tda, "getBounds");
                                if (b instanceof Rect) stable.set((Rect) b);
                            }
                            int sw = stable.width();
                            int sh = stable.height();
                            if (sw <= 0 || sh <= 0) return;

                            int w = out.width();
                            int h = out.height();
                            if (sh > sw) {
                                // Portrait PC Mode (e.g. 1600x2560): prevent landscape-wide overflow
                                int maxW = Math.round(sw * 0.90f);
                                int minW = Math.round(sw * 0.72f);
                                int maxH = Math.round(sh * 0.66f);
                                int minH = Math.round(sh * 0.44f);
                                w = Math.max(minW, Math.min(w > 0 ? w : maxW, maxW));
                                h = Math.max(minH, Math.min(h > 0 ? h : maxH, maxH));
                                out.set(0, 0, w, h);
                            } else {
                                // Landscape PC Mode: keep comfortable height so window clears Menu Bar & Dock
                                int maxH = Math.round(sh * 0.74f);
                                if (h > maxH) {
                                    out.set(0, 0, w, maxH);
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                });

                XposedBridge.hookAllMethods(ovCls, "getPcModeFreeformTaskBounds", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (!isUnderPcDesktopMode(cl)) return;
                            Object res = param.getResult();
                            if (!(res instanceof Rect)) return;
                            Rect r = (Rect) res;
                            Object rwc = XposedHelpers.getObjectField(param.thisObject, "mRootWindowContainer");
                            if (rwc == null) return;
                            Object dc = XposedHelpers.callMethod(rwc, "getDisplayContent", 0);
                            if (dc == null) return;
                            Object dbObj = XposedHelpers.callMethod(dc, "getBounds");
                            if (!(dbObj instanceof Rect)) return;
                            Rect db = (Rect) dbObj;
                            int dw = db.width();
                            int dh = db.height();
                            if (dw <= 0 || dh <= 0) return;

                            int safeLeft = 28;
                            int safeRight = dw - 28;
                            int safeTop = 140;        // clears 26dp macOS Top Menu Bar + 48dp auto-hide guard
                            int safeBottom = dh - 156; // clear 124px Floating macOS Dock + breathing room
                            int maxW = safeRight - safeLeft;
                            int maxH = safeBottom - safeTop;
                            if (maxW <= 200 || maxH <= 200) return;

                            if (r.width() > maxW) r.right = r.left + maxW;
                            if (r.height() > maxH) r.bottom = r.top + maxH;
                            if (r.right > safeRight) r.offset(safeRight - r.right, 0);
                            if (r.left < safeLeft) r.offset(safeLeft - r.left, 0);
                            if (r.bottom > safeBottom) r.offset(0, safeBottom - r.bottom);
                            if (r.top < safeTop) r.offset(0, safeTop - r.top);
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked OVDesktopController freeform sizing & workspace clamping");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " OVDesktopController hook init err: " + t);
        }

        // 4. LaunchParamsController.calculate:
        //    (a) Prevent stale Tablet-Mode / previous-maximize windowing_mode=1 XML from trapping newly opened apps in Fullscreen without window frame
        //    (b) Clamp ALL persisted & calculated freeform bounds into Portrait/Landscape & MenuBar/Dock-safe workspace
        try {
            Class<?> lpcCls = XposedHelpers.findClassIfExists("com.android.server.wm.LaunchParamsController", cl);
            if (lpcCls != null) {
                XposedBridge.hookAllMethods(lpcCls, "calculate", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (!isUnderPcDesktopMode(cl)) return;
                            if (param.args == null || param.args.length < 8) return;
                            Object task = param.args[0];
                            Object activity = param.args[2];
                            Object options = param.args[4];
                            int phase = (param.args[6] instanceof Integer) ? (Integer) param.args[6] : 3;
                            Object outParams = param.args[7];
                            if (outParams == null) return;

                            Object tda = XposedHelpers.getObjectField(outParams, "mPreferredTaskDisplayArea");
                            if (tda == null) return;
                            Object dc = null;
                            try { dc = XposedHelpers.getObjectField(tda, "mDisplayContent"); } catch (Throwable ignored) {}
                            int dispId = 0;
                            if (dc != null) dispId = (Integer) XposedHelpers.callMethod(dc, "getDisplayId");
                            Object dbObj = XposedHelpers.callMethod(tda, "getBounds");
                            if (!(dbObj instanceof Rect)) return;
                            Rect db = (Rect) dbObj;
                            int dw = db.width();
                            int dh = db.height();
                            if (dw <= 0 || dh <= 0) return;

                            int[] safe = pcSafeArea(dispId, dc, dw, dh);
                            int safeLeft = safe[0];
                            int safeTop = safe[1];
                            int safeRight = safe[2];
                            int safeBottom = safe[3];
                            int maxW = safe[4];
                            int maxH = safe[5];
                            if (maxW <= 200 || maxH <= 200) return;

                            // (a) Fresh app launch in PC Mode: convert stale inherited FULLSCREEN (1) into FREEFORM (5)
                            //     unless it's Home/Recents, unresizable, game, ZUI forced-fullscreen, or explicit ActivityOptions fullscreen.
                            int winMode = XposedHelpers.getIntField(outParams, "mWindowingMode");
                            if (phase >= 1 && task == null && activity != null && (winMode == 1 || winMode == 0)) {
                                if (shouldDefaultOpenFreeformInPcMode(cl, activity, options)) {
                                    XposedHelpers.setIntField(outParams, "mWindowingMode", 5 /* WINDOWING_MODE_FREEFORM */);
                                    winMode = 5;
                                }
                            }

                            // (b) If resolving a Freeform task with empty bounds (e.g. converted from stale 0,0-0,0 fullscreen XML),
                            //     assign clean centered macOS floating window bounds clearing Top Menu Bar and Floating Dock!
                            Object boundsObj = XposedHelpers.getObjectField(outParams, "mBounds");
                            if (!(boundsObj instanceof Rect)) return;
                            Rect r = (Rect) boundsObj;

                            boolean isFreeform = (winMode == 5);
                            if (!isFreeform && winMode == 0 && task != null) {
                                try {
                                    isFreeform = Integer.valueOf(5).equals(XposedHelpers.callMethod(task, "getWindowingMode"));
                                } catch (Throwable ignored) {}
                            }
                            if (isFreeform && phase >= 3 && r.isEmpty()) {
                                int targetW = (dh > dw) ? Math.round(dw * 0.88f) : Math.round(dw * 0.72f);
                                int targetH = (dh > dw) ? Math.round(dh * 0.60f) : Math.round(dh * 0.74f);
                                targetW = Math.min(targetW, maxW);
                                targetH = Math.min(targetH, maxH);
                                int left = Math.max(safeLeft, (dw - targetW) / 2);
                                int top = Math.max(safeTop, safeTop + Math.max(0, (maxH - targetH) / 2));
                                r.set(left, top, left + targetW, top + targetH);
                            }

                            // (c) Clamp non-empty freeform bounds into safe workspace
                            if (r.isEmpty()) return;

                            if (r.width() > maxW) r.right = r.left + maxW;
                            if (r.height() > maxH) r.bottom = r.top + maxH;
                            if (r.right > safeRight) r.offset(safeRight - r.right, 0);
                            if (r.left < safeLeft) r.offset(safeLeft - r.left, 0);
                            if (r.bottom > safeBottom) r.offset(0, safeBottom - r.bottom);
                            if (r.top < safeTop) r.offset(0, safeTop - r.top);
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked LaunchParamsController.calculate (Freeform default + Portrait/Dock-safe bounds)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " LaunchParamsController hook init err: " + t);
        }

        // 5. Task.reparent: a freeform window moved between tablet and external display keeps the
        //    bounds of the old display (e.g. 2560x1600 tablet bounds overflow a 1920x1080 TV).
        //    Fit it into the new display's menu-bar/Dock-safe area.
        try {
            Class<?> taskCls = XposedHelpers.findClassIfExists("com.android.server.wm.Task", cl);
            if (taskCls != null) {
                // display id before each (possibly nested) reparent call, per thread
                final ThreadLocal<java.util.ArrayDeque<int[]>> dispStack =
                        ThreadLocal.withInitial(java.util.ArrayDeque::new);
                XposedBridge.hookAllMethods(taskCls, "reparent", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        int[] d = {-1, 0};
                        try {
                            d[0] = (Integer) XposedHelpers.callMethod(param.thisObject, "getDisplayId");
                            d[1] = XposedHelpers.getIntField(XposedHelpers.callMethod(param.thisObject, "getDisplayContent"), "mBaseDisplayDensity");
                        } catch (Throwable ignored) {}
                        dispStack.get().push(d);
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            java.util.ArrayDeque<int[]> st = dispStack.get();
                            int[] before = st.isEmpty() ? null : st.pop();
                            if (!isUnderPcDesktopMode(cl)) return;
                            Object after = XposedHelpers.callMethod(param.thisObject, "getDisplayId");
                            if (before == null || before[0] < 0 || !(after instanceof Integer) || before[0] == (Integer) after) return;
                            fitFreeformTaskToDisplay(cl, param.thisObject, before[1]);
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + " Task.reparent fit err: " + t);
                        }
                    }
                });
                XposedBridge.log(TAG + ": Hooked Task.reparent (fit windows moved between tablet and external display)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " Task.reparent hook init err: " + t);
        }

        // 6. Cache the SystemUI move hint (Settings.Global legion_move_hint) through an observer on
        //    a background thread, so Task.reparent never reads Settings while holding the WM lock.
        try {
            Class<?> wmsCls = XposedHelpers.findClassIfExists("com.android.server.wm.WindowManagerService", cl);
            if (wmsCls != null) {
                XposedHelpers.findAndHookMethod(wmsCls, "systemReady", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            final Context ctx = (Context) XposedHelpers.getObjectField(param.thisObject, "mContext");
                            sWms = param.thisObject;
                            sSysCtx = ctx;
                            android.os.HandlerThread ht = new android.os.HandlerThread("LegionMoveHint");
                            ht.start();
                            Handler h = new Handler(ht.getLooper());
                            sSysHandler = h;
                            ContentObserver obs = new ContentObserver(h) {
                                @Override
                                public void onChange(boolean selfChange) {
                                    try {
                                        sMoveHint = Settings.Global.getString(ctx.getContentResolver(), KEY_MOVE_HINT);
                                    } catch (Throwable ignored) {}
                                }
                            };
                            ctx.getContentResolver().registerContentObserver(
                                    Settings.Global.getUriFor(KEY_MOVE_HINT), false, obs);
                            XposedBridge.log(TAG + ": move-hint observer registered");
                            // a presentation still running at shutdown leaves its display id behind
                            h.post(() -> {
                                try {
                                    synchronized (sPresentationWins) {
                                        if (!sPresentationWins.isEmpty()) return;
                                    }
                                    String p = Settings.Global.getString(ctx.getContentResolver(), KEY_EXT_PRESENTATION);
                                    if (p != null && !"0".equals(p.trim())) {
                                        Settings.Global.putInt(ctx.getContentResolver(), KEY_EXT_PRESENTATION, 0);
                                        XposedBridge.log(TAG + ": cleared stale external presentation (" + p + ")");
                                    }
                                } catch (Throwable ignored) {}
                            });
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + " move-hint observer err: " + t);
                        }
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " WMS.systemReady hook err: " + t);
        }
    }

    // Settings.Global, written by SystemUI right before a Shell move-to-display:
    // "taskId,mode,a,b,grabFrac,grabDy,targetEdge,wallMillis"
    //   mode drag:   a,b = cursor exit point on the source display as fractions of its size;
    //                grabFrac = cursor x within the window (0..1); grabDy = cursor y below the
    //                window top in source px (-1 unknown); targetEdge = edge it enters through.
    //   mode anchor: a,b = target-display px of a Dock icon; the window opens just above it.
    private static final String KEY_MOVE_HINT = "legion_move_hint";
    private static volatile Object sWms = null;
    private static volatile Context sSysCtx = null;
    private static volatile Handler sSysHandler = null;
    private static volatile String sMoveHint = null;
    private static String sMoveHintUsed = null;

    // Mouse cursor on displayId, or null. ZUI keeps one PointerController (keyed by display 0)
    // that crosses screens, so display 0 is asked as well; any answer must sit near the edge the
    // window entered through, which rules out coordinates of the other display.
    private static android.graphics.PointF cursorNearEdge(ClassLoader cl, int dispId, int dw, int dh, int edge) {
        try {
            Class<?> ls = XposedHelpers.findClass("com.android.server.LocalServices", cl);
            Class<?> imi = XposedHelpers.findClass("com.android.server.input.InputManagerInternal", cl);
            Object im = XposedHelpers.callStaticMethod(ls, "getService", imi);
            if (im == null) return null;
            int[] ask = dispId == 0 ? new int[]{0} : new int[]{dispId, 0};
            android.graphics.Point size = new android.graphics.Point(dw, dh);
            float slop = 0.25f * ((edge == EDGE_LEFT || edge == EDGE_RIGHT) ? dw : dh);
            for (int q : ask) {
                try {
                    Object o = XposedHelpers.callMethod(im, "getCursorPosition", q);
                    if (!(o instanceof android.graphics.PointF)) continue;
                    android.graphics.PointF p = (android.graphics.PointF) o;
                    if (Float.isNaN(p.x) || Float.isNaN(p.y) || p.x < 0 || p.y < 0 || p.x > dw || p.y > dh) continue;
                    if (edge >= 0 && !nearEdge(edge, p.x, p.y, size, slop)) continue;
                    XposedBridge.log(TAG + ": cursor via display " + q + " = " + p.x + "," + p.y);
                    return p;
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " cursor query err: " + t);
        }
        return null;
    }

    // {left, top} for a w*h window that just moved to display dispId, next to the cursor (or the
    // Dock icon that moved it), or null without a fresh hint for this task.
    private static int[] hintedPlacement(ClassLoader cl, Object task, int dispId, Rect db, int[] safe,
                                         int w, int h, float scale, float dens) {
        String hint = sMoveHint;
        if (hint == null || hint.equals(sMoveHintUsed)) return null;
        String[] p = hint.split(",");
        if (p.length < 8) return null;
        try {
            int taskId = Integer.parseInt(p[0]);
            if (taskId != XposedHelpers.getIntField(task, "mTaskId")) return null;
            if (Math.abs(System.currentTimeMillis() - Long.parseLong(p[7])) > 3000) return null;
            sMoveHintUsed = hint;
            float a = Float.parseFloat(p[2]), b = Float.parseFloat(p[3]);
            float grab = Float.parseFloat(p[4]), grabDy = Float.parseFloat(p[5]);
            int edge = Integer.parseInt(p[6]);
            int dw = db.width(), dh = db.height();
            int left, top;
            String how;
            if ("anchor".equals(p[1])) {
                left = Math.round(a - w / 2f);
                top = b > dh / 2f ? Math.round(b - h - 10 * dens) : Math.round(b + 10 * dens);
                how = "dock icon " + Math.round(a) + "," + Math.round(b);
            } else {
                float cx, cy;
                android.graphics.PointF c = cursorNearEdge(cl, dispId, dw, dh, edge);
                if (c != null) {
                    cx = c.x;
                    cy = c.y;
                    how = "cursor";
                } else {
                    // the exit point, carried along the shared edge in proportion
                    switch (edge) {
                        case EDGE_TOP: cx = a * dw; cy = 0; break;
                        case EDGE_BOTTOM: cx = a * dw; cy = dh - 1; break;
                        case EDGE_LEFT: cx = 0; cy = b * dh; break;
                        default: cx = dw - 1; cy = b * dh; break;
                    }
                    how = "edge map";
                }
                left = Math.round(cx - grab * w);
                top = Math.round(cy - (grabDy >= 0 ? grabDy * scale : 18 * dens));
                how += " " + Math.round(cx) + "," + Math.round(cy);
            }
            left = Math.max(safe[0], Math.min(left, safe[2] - w));
            top = Math.max(safe[1], Math.min(top, safe[3] - h));
            XposedBridge.log(TAG + ": place task " + taskId + " near " + how);
            return new int[]{left, top};
        } catch (Throwable t) {
            XposedBridge.log(TAG + " move hint err: " + t);
            return null;
        }
    }

    // Safe workspace {left, top, right, bottom, maxW, maxH} for freeform windows in PC Mode.
    // Display 0: macOS menu bar (+ auto-hide guard) and floating Dock of the tablet.
    // External display: ZUI StatusBar2 (39 dp) and Taskbar_dp (60 dp) insets, which the external
    // macOS menu bar / Dock of MacMenuBarCompanion occupy.
    private static int[] pcSafeArea(int dispId, Object dc, int dw, int dh) {
        if (dispId == 0) {
            int safeLeft = 28;
            int safeRight = dw - 28;
            int safeTop = 140;       // clears 26dp macOS Top Menu Bar + 48dp auto-hide guard so Menu Bar stays visible
            int safeBottom = dh - 156;
            int maxW = (dh > dw) ? Math.round(dw * 0.90f) : (safeRight - safeLeft);
            return new int[]{safeLeft, safeTop, safeRight, safeBottom, maxW, safeBottom - safeTop};
        }
        float dens = 213f / 160f;
        try {
            int dpi = XposedHelpers.getIntField(dc, "mBaseDisplayDensity");
            if (dpi > 0) dens = dpi / 160f;
        } catch (Throwable ignored) {}
        int safeLeft = Math.round(12 * dens);
        int safeRight = dw - safeLeft;
        int safeTop = Math.round((39 + 8) * dens);
        int safeBottom = dh - Math.round((60 + 6) * dens);
        return new int[]{safeLeft, safeTop, safeRight, safeBottom, safeRight - safeLeft, safeBottom - safeTop};
    }

    // srcDensity > 0: the task just came from a display with that density; keep its size in dp
    // (scaled to the target density), like macOS keeps a window's point size, and put it next to
    // the cursor / Dock icon that moved it (centered without a hint).
    private static void fitFreeformTaskToDisplay(ClassLoader cl, Object task, int srcDensity) {
        Object wm = XposedHelpers.callMethod(task, "getWindowingMode");
        if (!Integer.valueOf(5).equals(wm)) return;
        Object dc = XposedHelpers.callMethod(task, "getDisplayContent");
        if (dc == null) return;
        int dispId = (Integer) XposedHelpers.callMethod(dc, "getDisplayId");
        Object dbObj = XposedHelpers.callMethod(dc, "getBounds");
        Object tbObj = XposedHelpers.callMethod(task, "getBounds");
        if (!(dbObj instanceof Rect) || !(tbObj instanceof Rect)) return;
        Rect db = (Rect) dbObj;
        int[] safe = pcSafeArea(dispId, dc, db.width(), db.height());
        Rect r = new Rect((Rect) tbObj);
        int dstDensity = 0;
        try { dstDensity = XposedHelpers.getIntField(dc, "mBaseDisplayDensity"); } catch (Throwable ignored) {}
        float scale = (srcDensity > 0 && dstDensity > 0) ? dstDensity / (float) srcDensity : 1f;
        int w = r.isEmpty() ? Math.round(db.width() * 0.72f) : Math.round(r.width() * scale);
        int h = r.isEmpty() ? Math.round(db.height() * 0.74f) : Math.round(r.height() * scale);
        w = Math.min(w, safe[4]);
        h = Math.min(h, safe[5]);
        int left = safe[0] + Math.max(0, (safe[4] - w) / 2);
        int top = safe[1] + Math.max(0, (safe[5] - h) / 2);
        float dens = (dstDensity > 0 ? dstDensity : 213) / 160f;
        int[] near = hintedPlacement(cl, task, dispId, db, safe, w, h, scale, dens);
        if (near != null) {
            left = near[0];
            top = near[1];
        }
        r.set(left, top, left + w, top + h);
        XposedHelpers.callMethod(task, "setBounds", r);
        XposedBridge.log(TAG + ": fitted task to display " + dispId + " -> " + r.toShortString());
    }

    private static boolean shouldDefaultOpenFreeformInPcMode(ClassLoader cl, Object activity, Object options) {
        try {
            if (options != null) {
                int optMode = (Integer) XposedHelpers.callMethod(options, "getLaunchWindowingMode");
                if (optMode == 1 /* explicit FULLSCREEN */ || optMode == 2 /* PIP */) return false;
            }
            String pkg = (String) XposedHelpers.getObjectField(activity, "packageName");
            if (pkg == null
                    || "com.zui.desktoplauncher".equals(pkg)
                    || "com.zui.launcher".equals(pkg)
                    || "com.android.systemui".equals(pkg)
                    || "com.legion.macos.menubar".equals(pkg)) {
                return false;
            }
            try {
                if (Boolean.TRUE.equals(XposedHelpers.callMethod(activity, "isActivityTypeHomeOrRecents"))) return false;
            } catch (Throwable ignored) {}
            try {
                int actType = (Integer) XposedHelpers.callMethod(activity, "getActivityType");
                if (actType != 0 /* UNDEFINED */ && actType != 1 /* STANDARD */) return false;
            } catch (Throwable ignored) {}
            try {
                if (!Boolean.TRUE.equals(XposedHelpers.callMethod(activity, "isResizeable"))) return false;
            } catch (Throwable ignored) {}

            // Never force games into Freeform
            try {
                Object aiObj = XposedHelpers.getObjectField(activity, "info");
                if (aiObj instanceof ActivityInfo) {
                    ApplicationInfo appInfo = ((ActivityInfo) aiObj).applicationInfo;
                    if (appInfo != null) {
                        if (appInfo.category == ApplicationInfo.CATEGORY_GAME
                                || (appInfo.flags & ApplicationInfo.FLAG_IS_GAME) != 0) {
                            return false;
                        }
                    }
                }
            } catch (Throwable ignored) {}

            // Respect ZUI's own forced-fullscreen list (camera, games, system overlays)
            try {
                if (sOvDesktopCls != null) {
                    Object internal = XposedHelpers.callStaticMethod(sOvDesktopCls, "getOVDesktopControllerInternal");
                    if (internal != null) {
                        Object forced = XposedHelpers.callMethod(internal, "isForcedFullScreenApp", activity);
                        if (Boolean.TRUE.equals(forced)) return false;
                    }
                }
            } catch (Throwable ignored) {}

            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // =========================================================================
    // PART B: com.android.systemui — Traffic Lights Left + Floating Finder Dock
    // =========================================================================

    private void ensurePcModeObserver(Context ctx) {
        if (ctx == null || sPcObserverRegistered) return;
        sPcObserverRegistered = true;
        try {
            Context appCtx = ctx.getApplicationContext();
            appCtx.getContentResolver().registerContentObserver(
                    Settings.System.getUriFor("zui_pc_mode"),
                    false,
                    new ContentObserver(new Handler(Looper.getMainLooper())) {
                        @Override
                        public void onChange(boolean selfChange) {
                            if (sWorkNavDock != null) {
                                sWorkNavDock.post(() -> applyCenterTranslation(sWorkNavDock.getContext(), sWorkNavDock));
                            }
                        }
                    });
        } catch (Throwable ignored) {}
    }

    private static int dp(Context ctx, float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics()));
    }

    private static String idName(Resources res, int id) {
        if (id == View.NO_ID || id == 0) return "";
        try {
            return res.getResourceEntryName(id);
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean isPcMode(Context ctx) {
        if (ctx == null) return false;
        try {
            return Settings.System.getInt(ctx.getContentResolver(), "zui_pc_mode", 0) == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    // =========================================================================
    // PC Mode Extended Display (SystemUI): stop ZUI from forcing Mirror while PC Mode is on
    // =========================================================================

    private static boolean isPcExtendPreferred(Context ctx) {
        try {
            String v = Settings.Secure.getString(ctx.getContentResolver(), KEY_EXT_DISPLAY_MODE);
            return v == null || !"mirror".equals(v.trim());
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean hasExternalDisplay(Context ctx) {
        try {
            android.hardware.display.DisplayManager dm =
                    (android.hardware.display.DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
            if (dm == null) return false;
            // Same test as ZUI ProjectionManager.isHasExternalDisplay(): Display.TYPE_EXTERNAL (2) = HDMI/DP.
            for (android.view.Display d : dm.getDisplays()) {
                if (d == null || d.getDisplayId() == android.view.Display.DEFAULT_DISPLAY) continue;
                Object type = XposedHelpers.callMethod(d, "getType");
                if (type instanceof Integer && (Integer) type == 2) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    // ZUI SystemUI ProjectionManager calls changeToMirrorMode() when an HDMI/DP display is added while
    // PC Mode is on, and when PC Mode is switched on with a display attached. system_server
    // (OVDesktopController) itself only reads zui_dp_display_pc_mode, so writing 1 here gives
    // PC Mode on the tablet + a second ZUI desktop on the external display.
    private void hookProjectionExtend(ClassLoader cl) {
        try {
            Class<?> pmCls = XposedHelpers.findClassIfExists("com.android.systemui.projection.ProjectionManager", cl);
            if (pmCls == null) {
                XposedBridge.log(TAG + ": ProjectionManager not found, PC Mode extend hook skipped");
                return;
            }
            XposedBridge.hookAllMethods(pmCls, "changeToMirrorMode", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Context ctx = (Context) XposedHelpers.getObjectField(param.thisObject, "mContext");
                        if (ctx == null || !isPcMode(ctx) || !isPcExtendPreferred(ctx)) return;
                        if (!hasExternalDisplay(ctx)) return;
                        Settings.System.putInt(ctx.getContentResolver(), "projection_mode_last_value", 1);
                        Settings.System.putInt(ctx.getContentResolver(), "zui_dp_display_pc_mode", 1);
                        param.setResult(null);
                        XposedBridge.log(TAG + ": PC Mode + external display -> Extended (ZUI forced mirror skipped)");
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + " changeToMirrorMode hook err: " + t);
                    }
                }
            });
            XposedBridge.log(TAG + ": Hooked ProjectionManager.changeToMirrorMode (PC Mode Extended Display)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + " hookProjectionExtend err: " + t);
        }
    }

    // =========================================================================
    // External display macOS desktop: hide ZUI StatusBar2 (SystemUI) and Taskbar_dp (com.zui.launcher)
    // =========================================================================
    // The windows stay attached (alpha 0 + not touchable), so the status/taskbar insets they provide
    // keep apps clear of the macOS menu bar and Dock that MacMenuBarCompanion draws there.

    private static volatile boolean sExtBarsHooked = false;
    private static volatile boolean sExtBarsObserverRegistered = false;
    private static final java.util.List<WeakReference<View>> sExtBarViews = new java.util.concurrent.CopyOnWriteArrayList<>();
    // view -> {original alpha, original NOT_TOUCHABLE (1/0)} while hidden by us
    private static final java.util.Map<View, float[]> sExtBarHidden = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static boolean isExtBarTitle(CharSequence t) {
        if (t == null) return false;
        String s = t.toString();
        return "StatusBar2".equals(s) || "Taskbar_dp".equals(s);
    }

    private static boolean shouldHideExtBars(Context c) {
        try {
            if (c == null) return false;
            android.content.ContentResolver cr = c.getContentResolver();
            if (Settings.System.getInt(cr, "zui_pc_mode", 0) != 1) return false;
            if ("0".equals(Settings.Secure.getString(cr, KEY_EXT_MACOS))) return false;
            String a11y = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return a11y != null && a11y.contains("com.legion.macos.menubar/");
        } catch (Throwable t) {
            return false;
        }
    }

    private static void applyExtBarState(View v, WindowManager.LayoutParams lp, boolean hide) {
        float[] orig = sExtBarHidden.get(v);
        if (hide) {
            if (orig == null) {
                sExtBarHidden.put(v, new float[]{lp.alpha,
                        (lp.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0 ? 1f : 0f});
            }
            lp.alpha = 0f;
            lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        } else if (orig != null) {
            sExtBarHidden.remove(v);
            lp.alpha = orig[0] > 0f ? orig[0] : 1f;
            if (orig[1] == 0f) lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
    }

    private void hookExternalDisplayBars() {
        if (sExtBarsHooked) return;
        sExtBarsHooked = true;
        try {
            Class<?> wmg = XposedHelpers.findClass("android.view.WindowManagerGlobal", null);
            XC_MethodHook h = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length < 2) return;
                        if (!(param.args[0] instanceof View) || !(param.args[1] instanceof WindowManager.LayoutParams)) return;
                        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) param.args[1];
                        if (!isExtBarTitle(lp.getTitle())) return;
                        View v = (View) param.args[0];
                        boolean known = false;
                        for (WeakReference<View> r : sExtBarViews) {
                            View k = r.get();
                            if (k == null) sExtBarViews.remove(r);
                            else if (k == v) known = true;
                        }
                        if (!known) sExtBarViews.add(new WeakReference<>(v));
                        ensureExtBarsObserver(v.getContext());
                        applyExtBarState(v, lp, shouldHideExtBars(v.getContext()));
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + " ext bar hook err: " + t);
                    }
                }
            };
            XposedBridge.hookAllMethods(wmg, "addView", h);
            XposedBridge.hookAllMethods(wmg, "updateViewLayout", h);
            XposedBridge.log(TAG + ": Hooked WindowManagerGlobal for external display bars (StatusBar2 / Taskbar_dp)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + " hookExternalDisplayBars err: " + t);
        }
    }

    private static void ensureExtBarsObserver(Context ctx) {
        if (sExtBarsObserverRegistered || ctx == null) return;
        sExtBarsObserverRegistered = true;
        try {
            final Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
            ContentObserver obs = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    for (WeakReference<View> r : sExtBarViews) {
                        final View v = r.get();
                        if (v == null) {
                            sExtBarViews.remove(r);
                            continue;
                        }
                        v.post(() -> {
                            try {
                                if (!v.isAttachedToWindow()) return;
                                ViewGroup.LayoutParams raw = v.getLayoutParams();
                                if (!(raw instanceof WindowManager.LayoutParams)) return;
                                WindowManager wm = (WindowManager) v.getContext().getSystemService(Context.WINDOW_SERVICE);
                                if (wm != null) wm.updateViewLayout(v, raw); // re-enters the hook above
                            } catch (Throwable t) {
                                XposedBridge.log(TAG + " ext bar refresh err: " + t);
                            }
                        });
                    }
                }
            };
            android.content.ContentResolver cr = app.getContentResolver();
            cr.registerContentObserver(Settings.System.getUriFor("zui_pc_mode"), false, obs);
            cr.registerContentObserver(Settings.Secure.getUriFor(KEY_EXT_MACOS), false, obs);
            cr.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, obs);
        } catch (Throwable t) {
            XposedBridge.log(TAG + " ext bar observer err: " + t);
        }
    }

    // =========================================================================
    // Cross-display window moves (SystemUI / WM Shell)
    // =========================================================================
    // ===== WPS Office: slide show on an external HDMI display =====
    // WPS sends slides to a second screen only through its Miracast player, and its
    // MiracastDeviceUitl.b()/c() accept a presentation display only when Display.getFlags() is
    // exactly FLAG_PRESENTATION (a Wi-Fi display). A wired / dongle HDMI display also carries
    // FLAG_SECURE | FLAG_SUPPORTS_PROTECTED_BUFFERS | FLAG_TRUSTED, so WPS never offers it. Accept
    // any public presentation display that MediaRouter reports for live video.
    private void hookWpsExternalDisplay(ClassLoader cl) {
        try {
            Class<?> u = XposedHelpers.findClassIfExists("cn.wps.moffice.util.MiracastDeviceUitl", cl);
            if (u == null) {
                XposedBridge.log(TAG + ": WPS MiracastDeviceUitl not found");
                return;
            }
            XC_MethodHook relax = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (Boolean.TRUE.equals(param.getResult())) return;
                        if (param.args.length != 1 || !(param.args[0] instanceof Context)) return;
                        if (wpsHasExternalPresentationDisplay((Context) param.args[0])) param.setResult(true);
                    } catch (Throwable ignored) {}
                }
            };
            for (java.lang.reflect.Method m : u.getDeclaredMethods()) {
                if (!java.lang.reflect.Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length != 1 || pt[0] != Context.class) continue;
                if ("b".equals(m.getName()) || "c".equals(m.getName())) XposedBridge.hookMethod(m, relax);
            }
            XposedBridge.log(TAG + ": Hooked WPS MiracastDeviceUitl (HDMI presentation display accepted)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + " WPS hook err: " + t);
        }
        hookWpsPlayRedirect(cl);
        hookWpsPresentationInsets();
    }

    // The hidden ZUI Taskbar_dp / StatusBar2 on the external display still provide their insets
    // (they keep maximized windows clear of the macOS bar / Dock and cannot be removed after the
    // window is added). WPS lays its slide out above the 80 px navigation inset and paints that
    // strip dark grey. A WPS Presentation on an external display therefore sees no system insets.
    private void hookWpsPresentationInsets() {
        try {
            XposedHelpers.findAndHookMethod(android.app.Dialog.class, "show", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (!(param.thisObject instanceof android.app.Presentation)) return;
                        android.app.Presentation p = (android.app.Presentation) param.thisObject;
                        android.view.Display d = p.getDisplay();
                        if (d == null || d.getDisplayId() == android.view.Display.DEFAULT_DISPLAY) return;
                        android.view.Window w = p.getWindow();
                        if (w == null) return;
                        View decor = w.getDecorView();
                        final int bars = android.view.WindowInsets.Type.systemBars()
                                | android.view.WindowInsets.Type.tappableElement()
                                | android.view.WindowInsets.Type.mandatorySystemGestures();
                        decor.setOnApplyWindowInsetsListener((v, ins) -> {
                            android.view.WindowInsets s = new android.view.WindowInsets.Builder(ins)
                                    .setInsets(bars | android.view.WindowInsets.Type.systemGestures(), android.graphics.Insets.NONE)
                                    .setInsetsIgnoringVisibility(bars, android.graphics.Insets.NONE)
                                    .build();
                            return v.onApplyWindowInsets(s);
                        });
                        decor.requestApplyInsets();
                        XposedBridge.log(TAG + ": WPS presentation on display " + d.getDisplayId() + ": system insets ignored");
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + " WPS presentation insets err: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + " WPS Dialog.show hook err: " + t);
        }
    }

    // WPS (tablet layout) switches modes through PadSetup.b0(int mode, boolean). Play modes are
    // bits of 0x1ff00: 0x100 slide show, 0x10000 presenter view, 0x8000 Miracast (slides on the
    // external display, controls + notes on the tablet). The Miracast entry is hidden in the
    // international build, so while an HDMI presentation display is attached, "Dari Awal" /
    // "Dari Slide Saat Ini" / "Tampilan Presenter" are sent to the Miracast player instead.
    // Settings.Global legion_wps_tv_play=0 turns this off.
    private static final int WPS_MODE_PLAY = 0x100;
    private static final int WPS_MODE_MIRACAST = 0x8000;
    private static final int WPS_MODE_PRESENTER = 0x10000;

    private void hookWpsPlayRedirect(ClassLoader cl) {
        try {
            Class<?> pad = XposedHelpers.findClassIfExists("cn.wps.moffice.presentation.setup.PadSetup", cl);
            if (pad == null) return; // not the presentation process
            XposedHelpers.findAndHookMethod(pad, "b0", int.class, boolean.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        int mode = (Integer) param.args[0];
                        if (mode != WPS_MODE_PLAY && mode != WPS_MODE_PRESENTER) return;
                        Context ctx = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
                        if (ctx == null) return;
                        if ("0".equals(android.provider.Settings.Global.getString(ctx.getContentResolver(), "legion_wps_tv_play"))) return;
                        if (!wpsHasExternalPresentationDisplay(ctx)) {
                            XposedBridge.log(TAG + ": WPS play mode 0x" + Integer.toHexString(mode) + " (no external presentation display)");
                            return;
                        }
                        try {
                            Class<?> h = XposedHelpers.findClassIfExists("cn.wps.moffice.presentation.PptVariableHoster", cl);
                            if (h != null) { java.lang.reflect.Field f = h.getDeclaredField("U0"); f.setAccessible(true); f.setBoolean(null, false); }
                        } catch (Throwable ignored) {}
                        param.args[0] = WPS_MODE_MIRACAST;
                        XposedBridge.log(TAG + ": WPS play mode 0x" + Integer.toHexString(mode) + " -> Miracast player (slides on HDMI display)");
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + " WPS play redirect err: " + t);
                    }
                }
            });
            XposedBridge.log(TAG + ": Hooked WPS PadSetup.b0 (slide show -> external display)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + " WPS PadSetup hook err: " + t);
        }
    }

    private static boolean wpsHasExternalPresentationDisplay(Context ctx) {
        try {
            android.media.MediaRouter mr = (android.media.MediaRouter) ctx.getSystemService(Context.MEDIA_ROUTER_SERVICE);
            android.media.MediaRouter.RouteInfo r = mr != null ? mr.getSelectedRoute(android.media.MediaRouter.ROUTE_TYPE_LIVE_VIDEO) : null;
            android.view.Display d = r != null ? r.getPresentationDisplay() : null;
            return d != null && d.getDisplayId() != android.view.Display.DEFAULT_DISPLAY
                    && (d.getFlags() & android.view.Display.FLAG_PRESENTATION) != 0
                    && (d.getFlags() & android.view.Display.FLAG_PRIVATE) == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    // ===== Tablet Dock (ZUI WorkNavLayout) auto-hide behind fullscreen apps =====
    // MacMenuBarCompanion sets Settings.Global legion_tablet_dock_autohide=1 while an app covers
    // the whole tablet screen (e.g. WPS presenter view), and writes legion_tablet_dock_peek (a
    // timestamp) when the pointer touches the bottom screen edge. The Dock window is then made
    // transparent and click-through, and shown again while the pointer is over it, like macOS.
    private static final String KEY_TABLET_DOCK_AUTOHIDE = "legion_tablet_dock_autohide";
    private static final String KEY_TABLET_DOCK_PEEK = "legion_tablet_dock_peek";
    private static volatile boolean sDockAutoHide = false;
    private static volatile boolean sDockPeek = false;
    private static long sDockLastHover = 0;
    private static boolean sDockAutoHideHooked = false;
    private static final Runnable sDockPeekEnd = () -> {
        if (android.os.SystemClock.uptimeMillis() - sDockLastHover < 600) {
            scheduleDockPeekEnd(700);
            return;
        }
        sDockPeek = false;
        applyTabletDockWindowState();
    };

    private static View tabletDockWindowRoot() {
        View dock = sWorkNavDock;
        return dock != null && dock.isAttachedToWindow() ? dock.getRootView() : null;
    }

    private static void scheduleDockPeekEnd(long delay) {
        View root = tabletDockWindowRoot();
        if (root == null) return;
        root.removeCallbacks(sDockPeekEnd);
        root.postDelayed(sDockPeekEnd, delay);
    }

    private static void applyTabletDockWindowState() {
        final View root = tabletDockWindowRoot();
        if (root == null) return;
        root.post(() -> {
            try {
                ViewGroup.LayoutParams raw = root.getLayoutParams();
                if (!(raw instanceof WindowManager.LayoutParams)) return;
                WindowManager.LayoutParams lp = (WindowManager.LayoutParams) raw;
                boolean hide = sDockAutoHide && !sDockPeek && isPcMode(root.getContext());
                float alpha = hide ? 0f : 1f;
                boolean noTouch = (lp.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0;
                if (lp.alpha == alpha && noTouch == hide) return;
                lp.alpha = alpha;
                if (hide) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                else lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                WindowManager wm = (WindowManager) root.getContext().getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) wm.updateViewLayout(root, lp);
            } catch (Throwable t) {
                XposedBridge.log(TAG + " tablet dock state err: " + t);
            }
        });
    }

    private void hookTabletDockAutoHide() {
        if (sDockAutoHideHooked) return;
        sDockAutoHideHooked = true;
        try {
            // pointer over the Dock window keeps a peek open
            XposedHelpers.findAndHookMethod(ViewGroup.class, "dispatchHoverEvent", MotionEvent.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!sDockPeek || param.thisObject != tabletDockWindowRoot()) return;
                    MotionEvent e = (MotionEvent) param.args[0];
                    sDockLastHover = android.os.SystemClock.uptimeMillis();
                    if (e.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT) scheduleDockPeekEnd(700);
                }
            });
            // ZUI re-applying the Dock window's layout must not undo the hidden state
            Class<?> wmg = XposedHelpers.findClass("android.view.WindowManagerGlobal", null);
            XposedBridge.hookAllMethods(wmg, "updateViewLayout", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args.length < 2 || param.args[0] != tabletDockWindowRoot()
                                || !(param.args[1] instanceof WindowManager.LayoutParams)) return;
                        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) param.args[1];
                        boolean hide = sDockAutoHide && !sDockPeek && isPcMode(((View) param.args[0]).getContext());
                        lp.alpha = hide ? 0f : 1f;
                        if (hide) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                        else lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                    } catch (Throwable ignored) {}
                }
            });
            XposedBridge.log(TAG + ": Hooked tablet Dock auto-hide (fullscreen apps)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + " tablet dock auto-hide hook err: " + t);
        }
    }

    // called once the Dock view exists (SystemUI)
    private static boolean sDockObserverRegistered = false;
    private static void ensureTabletDockObserver(Context ctx) {
        if (sDockObserverRegistered || ctx == null) return;
        sDockObserverRegistered = true;
        try {
            final android.content.ContentResolver cr = ctx.getContentResolver();
            ContentObserver obs = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange, android.net.Uri uri) {
                    boolean peekChanged = uri != null && uri.toString().endsWith(KEY_TABLET_DOCK_PEEK);
                    sDockAutoHide = Settings.Global.getInt(cr, KEY_TABLET_DOCK_AUTOHIDE, 0) == 1;
                    if (!sDockAutoHide) sDockPeek = false;
                    if (peekChanged && sDockAutoHide && !sDockPeek) {
                        sDockPeek = true;
                        sDockLastHover = 0;
                        scheduleDockPeekEnd(1500);
                    }
                    applyTabletDockWindowState();
                }
            };
            cr.registerContentObserver(Settings.Global.getUriFor(KEY_TABLET_DOCK_AUTOHIDE), false, obs);
            cr.registerContentObserver(Settings.Global.getUriFor(KEY_TABLET_DOCK_PEEK), false, obs);
            sDockAutoHide = Settings.Global.getInt(cr, KEY_TABLET_DOCK_AUTOHIDE, 0) == 1;
            applyTabletDockWindowState();
        } catch (Throwable t) {
            XposedBridge.log(TAG + " tablet dock observer err: " + t);
        }
    }

    // ===== External display input (system_server) =====
    // 1. Mouse -> touch for touch-only apps (games) on an external display. The TV has no touch
    //    screen and Unity/Unreal games ignore mouse buttons, so a primary-button press inside such a
    //    window is re-sent as a one-finger touch (drag = swipe). It runs in the accessibility input
    //    filter of system_server (installed because MacMenuBarCompanion can perform gestures):
    //    nothing is injected into the game's process. The window caption (top 44 dp of a freeform
    //    task) keeps real mouse events, so moving windows between displays still works.
    //    Settings.Global legion_mouse_to_touch "0" turns it off; legion_mouse_to_touch_apps /
    //    legion_mouse_native_apps (comma lists) force packages on / off.
    // 2. Presentation windows (WPS/PowerPoint slide show via android.app.Presentation) on an
    //    external display are announced in Settings.Global legion_ext_presentation (display id, or
    //    0) so the external macOS menu bar / Dock step aside.

    private static final String KEY_MOUSE_TOUCH = "legion_mouse_to_touch";
    private static final String KEY_MOUSE_TOUCH_APPS = "legion_mouse_to_touch_apps";
    private static final String KEY_MOUSE_NATIVE_APPS = "legion_mouse_native_apps";
    private static final String KEY_EXT_PRESENTATION = "legion_ext_presentation";
    private static final java.util.concurrent.ConcurrentHashMap<String, Boolean> sGamePkgCache =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.regex.Pattern GAME_ACTIVITY = java.util.regex.Pattern.compile(
            "(?i).*(unity|unreal|epicgames|nativeactivity|gameactivity|cocos|godot|sdlactivity).*");
    // input filter thread only
    private static boolean sMtActive = false;
    private static long sMtDownTime = 0;
    private static int sMtDisplay = -1;
    private static final java.util.Set<Object> sPresentationWins =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private void hookExternalDisplayInput(ClassLoader cl) {
        try {
            Class<?> f = XposedHelpers.findClassIfExists("com.android.server.accessibility.AccessibilityInputFilter", cl);
            if (f != null) {
                XposedBridge.hookAllMethods(f, "onInputEvent", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args.length < 2 || !(param.args[0] instanceof MotionEvent)) return;
                        try {
                            if (mouseToTouch(cl, param.thisObject, (MotionEvent) param.args[0], (Integer) param.args[1])) {
                                param.setResult(null);
                            }
                        } catch (Throwable t) {
                            sMtActive = false;
                            XposedBridge.log(TAG + " mouse->touch err: " + t);
                        }
                    }
                });
                XposedBridge.log(TAG + ": Hooked AccessibilityInputFilter (mouse -> touch for games on external display)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " mouse->touch hook err: " + t);
        }
        try {
            Class<?> ws = XposedHelpers.findClassIfExists("com.android.server.wm.WindowState", cl);
            if (ws != null) {
                XposedBridge.hookAllConstructors(ws, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            int type = XposedHelpers.getIntField(XposedHelpers.getObjectField(param.thisObject, "mAttrs"), "type");
                            if (type != 2037 /* TYPE_PRESENTATION (hidden) */
                                    && type != WindowManager.LayoutParams.TYPE_PRIVATE_PRESENTATION) return;
                            int disp = (Integer) XposedHelpers.callMethod(param.thisObject, "getDisplayId");
                            if (disp == android.view.Display.DEFAULT_DISPLAY) return;
                            sPresentationWins.add(param.thisObject);
                            postPresentationState(disp);
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.hookAllMethods(ws, "removeImmediately", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (sPresentationWins.remove(param.thisObject) && sPresentationWins.isEmpty()) {
                            postPresentationState(0);
                        }
                    }
                });
                XposedBridge.log(TAG + ": Hooked WindowState (presentation on external display)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " presentation hook err: " + t);
        }
    }

    // called under the WM lock: write Settings on the background thread
    private static void postPresentationState(final int disp) {
        final Handler h = sSysHandler;
        final Context ctx = sSysCtx;
        if (h == null || ctx == null) return;
        h.post(() -> {
            try {
                Settings.Global.putInt(ctx.getContentResolver(), KEY_EXT_PRESENTATION, disp);
                XposedBridge.log(TAG + ": external presentation -> " + disp);
            } catch (Throwable ignored) {}
        });
    }

    // true: the event was replaced (converted touch sent) or swallowed
    private static boolean mouseToTouch(ClassLoader cl, Object filter, MotionEvent e, int policy) {
        int a = e.getActionMasked();
        boolean mouse = e.isFromSource(android.view.InputDevice.SOURCE_MOUSE);
        if (sMtActive) {
            if (!mouse) return false;
            switch (a) {
                case MotionEvent.ACTION_MOVE:
                    sendTouch(filter, e, MotionEvent.ACTION_MOVE, policy);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    sendTouch(filter, e, a, policy);
                    sMtActive = false;
                    return true;
                case MotionEvent.ACTION_BUTTON_PRESS:
                case MotionEvent.ACTION_BUTTON_RELEASE:
                    return true;
                default:
                    return false;
            }
        }
        if (a != MotionEvent.ACTION_DOWN || !mouse || e.getPointerCount() != 1
                || (e.getButtonState() & MotionEvent.BUTTON_PRIMARY) == 0) return false;
        int disp = displayIdOf(e);
        if (disp == android.view.Display.DEFAULT_DISPLAY) return false;
        Context ctx = sSysCtx;
        if (ctx == null || "0".equals(Settings.Global.getString(ctx.getContentResolver(), KEY_MOUSE_TOUCH))) return false;
        if (!isUnderPcDesktopMode(cl)) return false;
        String pkg = touchOnlyAppAt(ctx, disp, e.getX(), e.getY());
        if (pkg == null) return false;
        sMtActive = true;
        sMtDownTime = e.getEventTime();
        sMtDisplay = disp;
        sendTouch(filter, e, MotionEvent.ACTION_DOWN, policy);
        return true;
    }

    private static void sendTouch(Object filter, MotionEvent e, int action, int policy) {
        MotionEvent.PointerProperties pp = new MotionEvent.PointerProperties();
        pp.id = 0;
        pp.toolType = MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords pc = new MotionEvent.PointerCoords();
        pc.x = e.getX();
        pc.y = e.getY();
        pc.pressure = action == MotionEvent.ACTION_UP ? 0f : 1f;
        pc.size = 0.05f;
        MotionEvent t = MotionEvent.obtain(sMtDownTime, e.getEventTime(), action, 1,
                new MotionEvent.PointerProperties[]{pp}, new MotionEvent.PointerCoords[]{pc},
                e.getMetaState(), 0, 1f, 1f, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                android.view.InputDevice.SOURCE_TOUCHSCREEN, 0);
        try { XposedHelpers.callMethod(t, "setDisplayId", sMtDisplay); } catch (Throwable ignored) {}
        XposedHelpers.callMethod(filter, "sendInputEvent", t, policy);
    }

    // package of a touch-only app whose window content is under (x, y) on displayId, else null
    private static String touchOnlyAppAt(Context ctx, int displayId, float x, float y) {
        Object wms = sWms;
        if (wms == null) return null;
        String pkg = null, cls = null;
        Object lock = XposedHelpers.getObjectField(wms, "mGlobalLock");
        synchronized (lock) {
            Object root = XposedHelpers.getObjectField(wms, "mRoot");
            Object dc = XposedHelpers.callMethod(root, "getDisplayContent", displayId);
            if (dc == null) return null;
            Object win = XposedHelpers.callMethod(dc, "getTouchableWinAtPointLocked", x, y);
            if (win == null) return null;
            int type = XposedHelpers.getIntField(XposedHelpers.getObjectField(win, "mAttrs"), "type");
            if (type < WindowManager.LayoutParams.FIRST_APPLICATION_WINDOW
                    || type > WindowManager.LayoutParams.LAST_APPLICATION_WINDOW) return null;
            Object task = XposedHelpers.callMethod(win, "getTask");
            if (task != null && Integer.valueOf(5).equals(XposedHelpers.callMethod(task, "getWindowingMode"))) {
                Object tb = XposedHelpers.callMethod(task, "getBounds");
                float dens = 213f / 160f;
                try { dens = XposedHelpers.getIntField(dc, "mBaseDisplayDensity") / 160f; } catch (Throwable ignored) {}
                if (tb instanceof Rect && y < ((Rect) tb).top + 44 * dens) return null; // caption
            }
            pkg = (String) XposedHelpers.callMethod(win, "getOwningPackage");
            Object ar = XposedHelpers.getObjectField(win, "mActivityRecord");
            if (ar != null) {
                Object cn = XposedHelpers.getObjectField(ar, "mActivityComponent");
                if (cn instanceof ComponentName) cls = ((ComponentName) cn).getClassName();
            }
        }
        return pkg != null && isTouchOnlyApp(ctx, pkg, cls) ? pkg : null;
    }

    private static boolean inList(String list, String pkg) {
        if (list == null || list.isEmpty()) return false;
        for (String p : list.split(",")) if (pkg.equals(p.trim())) return true;
        return false;
    }

    private static boolean isTouchOnlyApp(Context ctx, String pkg, String cls) {
        android.content.ContentResolver cr = ctx.getContentResolver();
        if (inList(Settings.Global.getString(cr, KEY_MOUSE_NATIVE_APPS), pkg)) return false;
        if (inList(Settings.Global.getString(cr, KEY_MOUSE_TOUCH_APPS), pkg)) return true;
        Boolean c = sGamePkgCache.get(pkg);
        if (c == null) {
            boolean game = false;
            try {
                android.content.pm.ApplicationInfo ai = ctx.getPackageManager().getApplicationInfo(pkg, 0);
                game = ai.category == android.content.pm.ApplicationInfo.CATEGORY_GAME
                        || (ai.flags & android.content.pm.ApplicationInfo.FLAG_IS_GAME) != 0;
            } catch (Throwable ignored) {}
            if (!game && cls != null) game = GAME_ACTIVITY.matcher(cls).matches();
            c = game;
            sGamePkgCache.put(pkg, c);
            XposedBridge.log(TAG + ": " + pkg + " touch-only=" + game + " (" + cls + ")");
        }
        return c;
    }

    // A PC Mode window dragged by its caption onto the screen edge that faces the other display
    // (Settings.Global extend_screen_position: 0 right, 1 left, 2 below, 3 above the tablet) moves
    // there through DesktopTasksController.moveToNextDisplay(), i.e. the Shell's own animated
    // move-to-display transition. system_server's Task.reparent hook then sizes and centers it.

    private static volatile Object sDesktopTasksController = null;
    private static final java.util.Map<Object, float[]> sDragLastMove =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final java.util.Map<Object, Integer> sDragPendingCross =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final java.util.Map<Object, float[]> sDragDown =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    // see KEY_MOVE_HINT; read by the system_server Task.reparent fit
    private static void writeMoveHint(Context ctx, int taskId, String mode, float a, float b,
                                      float grabFrac, float grabDy, int targetEdge) {
        try {
            Settings.Global.putString(ctx.getContentResolver(), KEY_MOVE_HINT,
                    taskId + "," + mode + "," + a + "," + b + "," + grabFrac + "," + grabDy + ","
                            + targetEdge + "," + System.currentTimeMillis());
        } catch (Throwable t) {
            XposedBridge.log(TAG + " move hint write err: " + t);
        }
    }

    private static int oppositeEdge(int edge) {
        switch (edge) {
            case EDGE_LEFT: return EDGE_RIGHT;
            case EDGE_RIGHT: return EDGE_LEFT;
            case EDGE_TOP: return EDGE_BOTTOM;
            default: return EDGE_TOP;
        }
    }

    private static final int EDGE_LEFT = 0, EDGE_TOP = 1, EDGE_RIGHT = 2, EDGE_BOTTOM = 3;

    private static int crossEdgeForDisplay(Context ctx, int displayId) {
        int pos = 3;
        try { pos = Settings.Global.getInt(ctx.getContentResolver(), "extend_screen_position", 3); } catch (Throwable ignored) {}
        int tabletEdge;
        switch (pos) {
            case 0: tabletEdge = EDGE_RIGHT; break;
            case 1: tabletEdge = EDGE_LEFT; break;
            case 2: tabletEdge = EDGE_BOTTOM; break;
            default: tabletEdge = EDGE_TOP; break;
        }
        if (displayId == android.view.Display.DEFAULT_DISPLAY) return tabletEdge;
        switch (tabletEdge) {
            case EDGE_RIGHT: return EDGE_LEFT;
            case EDGE_LEFT: return EDGE_RIGHT;
            case EDGE_BOTTOM: return EDGE_TOP;
            default: return EDGE_BOTTOM;
        }
    }

    private static boolean isExtendedPcDesktop(Context ctx) {
        try {
            return ctx != null && isPcMode(ctx)
                    && Settings.System.getInt(ctx.getContentResolver(), "zui_dp_display_pc_mode", 0) == 1
                    && hasExternalDisplay(ctx);
        } catch (Throwable t) {
            return false;
        }
    }

    private static android.graphics.Point displaySizeOf(Context ctx, int displayId) {
        android.graphics.Point p = new android.graphics.Point();
        try {
            android.hardware.display.DisplayManager dm =
                    (android.hardware.display.DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
            android.view.Display d = dm != null ? dm.getDisplay(displayId) : null;
            if (d != null) d.getRealSize(p);
        } catch (Throwable ignored) {}
        return p;
    }

    private static boolean nearEdge(int edge, float x, float y, android.graphics.Point size, float slop) {
        if (size.x <= 0 || size.y <= 0) return false;
        switch (edge) {
            case EDGE_LEFT: return x <= slop;
            case EDGE_RIGHT: return x >= size.x - 1 - slop;
            case EDGE_TOP: return y <= slop;
            default: return y >= size.y - 1 - slop;
        }
    }

    // Copy of an ACTION_UP with its raw position pulled 22% into the display, so the Shell's own
    // drop handling at that edge (fullscreen / tiling indicator) does not run before the move.
    private static MotionEvent inwardCopy(MotionEvent e, int edge, android.graphics.Point size) {
        float dx = 0, dy = 0;
        if (edge == EDGE_LEFT) dx = size.x * 0.22f;
        else if (edge == EDGE_RIGHT) dx = -size.x * 0.22f;
        else if (edge == EDGE_TOP) dy = size.y * 0.22f;
        else dy = -size.y * 0.22f;
        int n = e.getPointerCount();
        MotionEvent.PointerProperties[] pp = new MotionEvent.PointerProperties[n];
        MotionEvent.PointerCoords[] pc = new MotionEvent.PointerCoords[n];
        for (int i = 0; i < n; i++) {
            pp[i] = new MotionEvent.PointerProperties();
            e.getPointerProperties(i, pp[i]);
            pc[i] = new MotionEvent.PointerCoords();
            e.getPointerCoords(i, pc[i]);
            pc[i].x = e.getRawX(i) + dx;
            pc[i].y = e.getRawY(i) + dy;
        }
        MotionEvent c = MotionEvent.obtain(e.getDownTime(), e.getEventTime(), e.getAction(), n, pp, pc,
                e.getMetaState(), e.getButtonState(), e.getXPrecision(), e.getYPrecision(),
                e.getDeviceId(), e.getEdgeFlags(), e.getSource(), e.getFlags());
        try { XposedHelpers.callMethod(c, "setDisplayId", displayIdOf(e)); } catch (Throwable ignored) {}
        return c;
    }

    // InputEvent.getDisplayId() is hidden in the public SDK
    private static int displayIdOf(MotionEvent e) {
        try {
            return (Integer) XposedHelpers.callMethod(e, "getDisplayId");
        } catch (Throwable t) {
            return android.view.Display.DEFAULT_DISPLAY;
        }
    }

    private static void runOnShellMain(Runnable r, long delayMs) {
        try {
            Object ctrl = sDesktopTasksController;
            Object transitions = ctrl != null ? XposedHelpers.getObjectField(ctrl, "transitions") : null;
            Object exec = transitions != null ? XposedHelpers.getObjectField(transitions, "mMainExecutor") : null;
            if (exec != null) {
                try {
                    XposedHelpers.callMethod(exec, "executeDelayed", r, delayMs);
                } catch (Throwable t) {
                    XposedHelpers.callMethod(exec, "execute", r);
                }
                return;
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " shell executor err: " + t);
        }
        new Handler(Looper.getMainLooper()).postDelayed(r, delayMs);
    }

    private static boolean moveTaskToNextDisplay(int taskId, long delayMs) {
        final Object ctrl = sDesktopTasksController;
        if (ctrl == null || taskId < 0) return false;
        runOnShellMain(() -> {
            try {
                XposedHelpers.callMethod(ctrl, "moveToNextDisplay", taskId);
                XposedBridge.log(TAG + ": moveToNextDisplay task " + taskId);
            } catch (Throwable t) {
                XposedBridge.log(TAG + " moveToNextDisplay err: " + t);
            }
        }, delayMs);
        return true;
    }

    private void hookCrossDisplayWindowDrag(ClassLoader cl) {
        try {
            Class<?> dtc = XposedHelpers.findClassIfExists("com.android.wm.shell.desktopmode.DesktopTasksController", cl);
            if (dtc != null) {
                XposedBridge.hookAllConstructors(dtc, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        sDesktopTasksController = param.thisObject;
                    }
                });
            }
            Class<?> lis = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.windowdecor.DesktopModeWindowDecorViewModel$DesktopModeTouchEventListener", cl);
            if (lis == null) {
                XposedBridge.log(TAG + ": DesktopModeTouchEventListener not found, cross-display drag skipped");
                return;
            }
            XposedBridge.hookAllMethods(lis, "handleMotionEvent", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        int idx = -1;
                        for (int i = 0; i < param.args.length; i++) {
                            if (param.args[i] instanceof MotionEvent) { idx = i; break; }
                        }
                        if (idx < 0) return;
                        MotionEvent e = (MotionEvent) param.args[idx];
                        Object l = param.thisObject;
                        int a = e.getActionMasked();
                        if (a == MotionEvent.ACTION_DOWN) {
                            sDragLastMove.remove(l);
                            sDragDown.put(l, new float[]{e.getRawX(), e.getRawY()});
                            return;
                        }
                        if (a == MotionEvent.ACTION_MOVE) {
                            sDragLastMove.put(l, new float[]{e.getRawX(), e.getRawY(), displayIdOf(e)});
                            return;
                        }
                        if (a != MotionEvent.ACTION_UP && a != MotionEvent.ACTION_CANCEL) return;
                        float[] last = sDragLastMove.remove(l);
                        if (!XposedHelpers.getBooleanField(l, "mIsDragging")) return;
                        Object vm = XposedHelpers.getObjectField(l, "this$0");
                        Context ctx = (Context) XposedHelpers.getObjectField(vm, "mContext");
                        if (!isExtendedPcDesktop(ctx)) return;
                        float x, y;
                        int disp;
                        float slop;
                        if (a == MotionEvent.ACTION_UP) {
                            x = e.getRawX();
                            y = e.getRawY();
                            disp = displayIdOf(e);
                            slop = 10f;
                        } else {
                            if (last == null) return;
                            x = last[0];
                            y = last[1];
                            disp = (int) last[2];
                            slop = 48f;
                        }
                        int edge = crossEdgeForDisplay(ctx, disp);
                        android.graphics.Point size = displaySizeOf(ctx, disp);
                        if (!nearEdge(edge, x, y, size, slop)) return;
                        int taskId = XposedHelpers.getIntField(l, "mTaskId");
                        // where the caption was grabbed, so the window lands under the cursor
                        float grab = 0.5f, grabDy = -1f;
                        float[] down = sDragDown.get(l);
                        Object ib = XposedHelpers.getObjectField(l, "mOnDragStartInitialBounds");
                        if (down != null && ib instanceof Rect && !((Rect) ib).isEmpty()) {
                            Rect b = (Rect) ib;
                            grab = Math.max(0.05f, Math.min(0.95f, (down[0] - b.left) / b.width()));
                            grabDy = Math.max(0f, Math.min(b.height() * 0.5f, down[1] - b.top));
                        }
                        writeMoveHint(ctx, taskId, "drag", x / size.x, y / size.y, grab, grabDy, oppositeEdge(edge));
                        sDragPendingCross.put(l, taskId);
                        if (a == MotionEvent.ACTION_UP) param.args[idx] = inwardCopy(e, edge, size);
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + " cross-display drag err: " + t);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Integer taskId = sDragPendingCross.remove(param.thisObject);
                    if (taskId != null) moveTaskToNextDisplay(taskId, 60);
                }
            });
            XposedBridge.log(TAG + ": Hooked DesktopModeTouchEventListener (drag window across displays)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + " hookCrossDisplayWindowDrag err: " + t);
        }
    }

    // MacMenuBarCompanion: move an app that is already open on another display to `target`
    // through the Shell (animated); open it there when it is not running.
    @SuppressWarnings("deprecation")
    // ax/ay >= 0: target-display px of the Dock icon that asked for the move.
    private static void moveAppToDisplay(Context ctx, String pkg, int target, float ax, float ay) {
        if (ctx == null || pkg == null || target < 0) return;
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            List<android.app.ActivityManager.RunningTaskInfo> tasks = am != null ? am.getRunningTasks(40) : null;
            if (tasks != null) {
                for (android.app.ActivityManager.RunningTaskInfo t : tasks) {
                    ComponentName c = t.topActivity != null ? t.topActivity : t.baseActivity;
                    if (c == null || !pkg.equals(c.getPackageName())) continue;
                    int disp = XposedHelpers.getIntField(t, "displayId");
                    if (disp == target) break; // already there: just bring it up below
                    if (ax >= 0 && ay >= 0) writeMoveHint(ctx, t.taskId, "anchor", ax, ay, 0.5f, -1f, -1);
                    if (moveTaskToNextDisplay(t.taskId, 0)) return;
                }
            }
            Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
            o.setLaunchDisplayId(target);
            ctx.startActivity(i, o.toBundle());
        } catch (Throwable t) {
            XposedBridge.log(TAG + " moveAppToDisplay err: " + t);
        }
    }

    // Live switch requested by MacMenuBarCompanion (it stores the preference itself in Settings.Secure).
    private static void applyExternalDisplayMode(Context ctx, String mode) {
        try {
            boolean extend = !"mirror".equals(mode);
            Settings.Secure.putString(ctx.getContentResolver(), KEY_EXT_DISPLAY_MODE, extend ? "extend" : "mirror");
            if (!hasExternalDisplay(ctx)) return;
            int v = extend ? 1 : 0;
            Settings.System.putInt(ctx.getContentResolver(), "projection_mode_last_value", v);
            Settings.System.putInt(ctx.getContentResolver(), "zui_dp_display_pc_mode", v);
            XposedBridge.log(TAG + ": External display mode -> " + (extend ? "extend" : "mirror"));
        } catch (Throwable t) {
            XposedBridge.log(TAG + " applyExternalDisplayMode err: " + t);
        }
    }

    private void hookWindowDecor(ClassLoader cl) {
        try {
            XposedBridge.hookAllMethods(SurfaceControlViewHost.class, "setView", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length > 0 && param.args[0] instanceof View) {
                        tryProcessDecorRoot((View) param.args[0]);
                    }
                }
            });
            XposedBridge.log(TAG + ": Hooked SurfaceControlViewHost.setView");
        } catch (Throwable t) {
            XposedBridge.log(TAG + " SCVH.setView hook err: " + t);
        }

        for (String clsName : new String[]{
                "com.android.wm.shell.windowdecor.common.viewhost.SurfaceControlViewHostAdapter",
                "com.android.wm.shell.windowdecor.common.viewhost.DefaultWindowDecorViewHost",
                "com.android.wm.shell.windowdecor.common.viewhost.ReusableWindowDecorViewHost"
        }) {
            try {
                Class<?> c = XposedHelpers.findClassIfExists(clsName, cl);
                if (c != null) {
                    XposedBridge.hookAllMethods(c, "updateView", new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (param.args != null) {
                                for (Object a : param.args) {
                                    if (a instanceof View) {
                                        tryProcessDecorRoot((View) a);
                                    }
                                }
                            }
                        }
                    });
                }
            } catch (Throwable ignored) {}
        }

        // Keep macOS Traffic Lights [Close, Minimize, Maximize/Restore] ALWAYS visible on maximized/fullscreen
        // standard desktop apps in PC Mode (with clean top caption inset so app toolbar is never overlapped),
        // while still auto-hiding for true immersive video players and games.
        sOvcPcModeUtilsCls = XposedHelpers.findClassIfExists("com.android.wm.shell.ov.utils.OvcPcModeUtils", cl);
        Class<?> wdCls = XposedHelpers.findClassIfExists("com.android.wm.shell.windowdecor.WindowDecoration", cl);
        if (wdCls != null) {
            try {
                XposedBridge.hookAllMethods(wdCls, "setCaptionVisibility", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            if (param.args == null || param.args.length < 2) return;
                            if (param.args[0] instanceof View) {
                                tryProcessDecorRoot((View) param.args[0]);
                            }
                            if (Boolean.FALSE.equals(param.args[1]) && shouldKeepFullscreenCaptionVisible(param.thisObject, null)) {
                                param.args[1] = Boolean.TRUE;
                                XposedHelpers.setBooleanField(param.thisObject, "mIsCaptionVisible", true);
                                XposedHelpers.setBooleanField(param.thisObject, "mShowCaptionInVisionForPcMode", true);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            } catch (Throwable t) {
                XposedBridge.log(TAG + " setCaptionVisibility hook err: " + t);
            }

            try {
                // Only hook concrete (non-abstract) relayout overloads on WindowDecoration
                for (Method m : wdCls.getDeclaredMethods()) {
                    if ("relayout".equals(m.getName()) && !Modifier.isAbstract(m.getModifiers())) {
                        XposedBridge.hookMethod(m, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                try {
                                    if (param.args == null) return;
                                    for (Object a : param.args) {
                                        if (a != null && "RelayoutParams".equals(a.getClass().getSimpleName())) {
                                            if (shouldKeepFullscreenCaptionVisible(param.thisObject, a)) {
                                                XposedHelpers.setBooleanField(a, "mIsCaptionVisible", true);
                                                XposedHelpers.setBooleanField(a, "mIsInsetSource", true);
                                                XposedHelpers.setBooleanField(a, "mShouldSetAppBounds", true);
                                            }
                                            break;
                                        }
                                    }
                                } catch (Throwable ignored) {}
                            }

                            @Override
                            protected void afterHookedMethod(MethodHookParam param) {
                                try {
                                    if (param.args == null) return;
                                    View rootView = null;
                                    for (Object a : param.args) {
                                        if (a != null && "RelayoutResult".equals(a.getClass().getSimpleName())) {
                                            Object rv = XposedHelpers.getObjectField(a, "mRootView");
                                            if (rv instanceof View) rootView = (View) rv;
                                            break;
                                        }
                                    }
                                    if (rootView == null) return;
                                    tryProcessDecorRoot(rootView);
                                    boolean focused = true;
                                    try {
                                        focused = XposedHelpers.getBooleanField(param.thisObject, "mHasGlobalFocus");
                                    } catch (Throwable ignored) {
                                        try {
                                            Object ti = XposedHelpers.getObjectField(param.thisObject, "mTaskInfo");
                                            if (ti != null) focused = XposedHelpers.getBooleanField(ti, "isFocused");
                                        } catch (Throwable ignored2) {}
                                    }
                                    updateCaptionDecorState(rootView, param.thisObject, focused);
                                } catch (Throwable ignored) {}
                            }
                        });
                    }
                }
            } catch (Throwable t) {
                XposedBridge.log(TAG + " relayout concrete hook err: " + t);
            }

            try {
                XposedBridge.hookAllMethods(wdCls, "updateCaptionInsets", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            if (param.args == null || param.args.length < 1 || param.args[0] == null) return;
                            Object relayoutParams = param.args[0];
                            if (shouldKeepFullscreenCaptionVisible(param.thisObject, relayoutParams)) {
                                XposedHelpers.setBooleanField(param.thisObject, "mIsCaptionVisible", true);
                                XposedHelpers.setBooleanField(param.thisObject, "mShowCaptionInVisionForPcMode", true);
                                XposedHelpers.setBooleanField(relayoutParams, "mIsInsetSource", true);
                                XposedHelpers.setBooleanField(relayoutParams, "mShouldSetAppBounds", true);
                                try {
                                    int flags = XposedHelpers.getIntField(relayoutParams, "mInsetSourceFlags");
                                    XposedHelpers.setIntField(relayoutParams, "mInsetSourceFlags", flags | 0x14);
                                } catch (Throwable ignored) {}
                            }
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked WindowDecoration.{setCaptionVisibility,relayout,updateCaptionInsets} (Always-visible macOS Traffic Lights)");
            } catch (Throwable t) {
                XposedBridge.log(TAG + " updateCaptionInsets hook err: " + t);
            }
        }

        // Hook AppHeaderViewHolder.bindData so ZUI focus/theme updates never overwrite our
        // vector TrafficLightDrawables and always sync Focused (RGB) vs Unfocused (macOS Gray).
        try {
            Class<?> ahvCls = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.windowdecor.viewholder.AppHeaderViewHolder", cl);
            if (ahvCls != null) {
                XposedBridge.hookAllMethods(ahvCls, "bindData", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Object capObj = XposedHelpers.getObjectField(param.thisObject, "captionView");
                            if (!(capObj instanceof View)) return;
                            boolean focused = true;
                            if (param.args != null && param.args.length > 0 && param.args[0] != null) {
                                Object hd = param.args[0];
                                try {
                                    focused = XposedHelpers.getBooleanField(hd, "hasGlobalFocus");
                                } catch (Throwable ignored) {
                                    try {
                                        Object ti = XposedHelpers.getObjectField(hd, "taskInfo");
                                        if (ti != null) focused = XposedHelpers.getBooleanField(ti, "isFocused");
                                    } catch (Throwable ignored2) {}
                                }
                            }
                            tryProcessDecorRoot((View) capObj);
                            updateCaptionDecorState((View) capObj, null, focused);
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked AppHeaderViewHolder.bindData (Unfocused Gray Traffic Lights)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " AppHeaderViewHolder hook err: " + t);
        }
    }

    private boolean shouldKeepFullscreenCaptionVisible(Object windowDecoration, Object relayoutParams) {
        try {
            if (sOvcPcModeUtilsCls == null) return false;
            if (!Boolean.TRUE.equals(XposedHelpers.callStaticMethod(sOvcPcModeUtilsCls, "isUnderPcMode"))) return false;

            Object taskInfo = null;
            if (relayoutParams != null) {
                try { taskInfo = XposedHelpers.getObjectField(relayoutParams, "mRunningTaskInfo"); } catch (Throwable ignored) {}
            }
            if (taskInfo == null && windowDecoration != null) {
                taskInfo = XposedHelpers.getObjectField(windowDecoration, "mTaskInfo");
            }
            if (taskInfo == null) return false;

            int dispId = XposedHelpers.getIntField(taskInfo, "displayId");
            if (dispId != 0) return false;

            int winMode = (Integer) XposedHelpers.callMethod(taskInfo, "getWindowingMode");
            if (winMode != 1 /* WINDOWING_MODE_FULLSCREEN */) return false;

            int topActType = XposedHelpers.getIntField(taskInfo, "topActivityType");
            if (topActType != 1 /* ACTIVITY_TYPE_STANDARD */) return false;

            Object topActObj = XposedHelpers.getObjectField(taskInfo, "topActivity");
            if (!(topActObj instanceof ComponentName)) return false;
            String pkg = ((ComponentName) topActObj).getPackageName();
            if (pkg == null
                    || "com.zui.desktoplauncher".equals(pkg)
                    || "com.zui.launcher".equals(pkg)
                    || "com.android.systemui".equals(pkg)) {
                return false;
            }

            // Respect true immersive fullscreen (YouTube video / games hiding statusBars bit 0x1)
            try {
                int reqVis = XposedHelpers.getIntField(taskInfo, "requestedVisibleTypes");
                if ((reqVis & 1 /* WindowInsets.Type.statusBars() */) == 0) return false;
            } catch (Throwable ignored) {}

            // Respect game category so fullscreen games stay unobstructed
            Context ctx = sSysUiContext;
            if (ctx == null && windowDecoration != null) {
                try { ctx = (Context) XposedHelpers.getObjectField(windowDecoration, "mContext"); } catch (Throwable ignored) {}
            }
            if (ctx != null) {
                try {
                    ApplicationInfo ai = ctx.getPackageManager().getApplicationInfo(pkg, 0);
                    if (ai != null && (ai.category == ApplicationInfo.CATEGORY_GAME
                            || (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0)) {
                        return false;
                    }
                } catch (Throwable ignored) {}
            }

            // Respect ZUI's shouldHasDecorCaptionViewFromWMShell(taskId)
            try {
                Object utilsInst = XposedHelpers.callStaticMethod(sOvcPcModeUtilsCls, "getInstance");
                if (utilsInst != null) {
                    Object ovMgr = XposedHelpers.getObjectField(utilsInst, "mOVDesktopManager");
                    if (ovMgr != null) {
                        int taskId = XposedHelpers.getIntField(taskInfo, "taskId");
                        Object shouldHas = XposedHelpers.callMethod(ovMgr, "shouldHasDecorCaptionViewFromWMShell", taskId);
                        if (Boolean.FALSE.equals(shouldHas)) return false;
                    }
                }
            } catch (Throwable ignored) {}

            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void tryProcessDecorRoot(View root) {
        if (root == null) return;
        Context ctx = root.getContext();
        if (ctx != null && sSysUiContext == null) sSysUiContext = ctx.getApplicationContext();
        LinearLayout cap = findCaptionLinearLayout(root);
        if (cap != null) {
            applyMacWindowLayout(cap);
        }
    }

    private LinearLayout findCaptionLinearLayout(View v) {
        if (v instanceof LinearLayout) {
            String nm = idName(v.getResources(), v.getId());
            if ("desktop_mode_caption".equals(nm) || v.getClass().getSimpleName().contains("WindowDecorLinearLayout")) {
                return (LinearLayout) v;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                LinearLayout found = findCaptionLinearLayout(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void applyMacWindowLayout(LinearLayout caption) {
        if (caption == null) return;
        if (Boolean.TRUE.equals(caption.getTag(TAG_WINDOW_DONE))) return;

        Context ctx = caption.getContext();
        Resources res = ctx.getResources();
        View vOpenMenu = null;
        View vHandle = null;
        View vMin = null;
        View vMax = null;
        View vClose = null;
        List<View> others = new ArrayList<>();

        int n = caption.getChildCount();
        if (n < 3) return;

        for (int i = 0; i < n; i++) {
            View child = caption.getChildAt(i);
            String name = idName(res, child.getId());
            String cname = child.getClass().getSimpleName();
            if ("close_window_pcmode".equals(name) || "close_window".equals(name) || name.contains("close")) {
                vClose = child;
            } else if ("mini_window_pcmode".equals(name) || "minimize_window".equals(name) || name.contains("mini")) {
                vMin = child;
            } else if ("maximize_window_pcmode".equals(name) || "maximize_window_button".equals(name) || "maximize_window".equals(name) || name.contains("max") || cname.contains("MaximizeButton")) {
                vMax = child;
            } else if ("open_menu_button_pcmode".equals(name) || "open_menu_button".equals(name) || name.contains("open_menu")) {
                vOpenMenu = child;
            } else if ("caption_handle".equals(name)) {
                vHandle = child;
            } else {
                others.add(child);
            }
        }

        if (vClose == null || vMin == null || vMax == null) return;

        caption.setTag(TAG_WINDOW_DONE, Boolean.TRUE);
        caption.setGravity(Gravity.CENTER_VERTICAL);
        caption.removeAllViews();

        // 1. Traffic Lights LEFT: Red (Close), Yellow (Minimize), Green (Maximize + Sequoia Tiling)
        boolean dark = isDarkTheme(ctx);
        TrafficLightDrawable dClose = new TrafficLightDrawable(ctx, TrafficLightDrawable.KIND_CLOSE, dark);
        TrafficLightDrawable dMin = new TrafficLightDrawable(ctx, TrafficLightDrawable.KIND_MIN, dark);
        TrafficLightDrawable dMax = new TrafficLightDrawable(ctx, TrafficLightDrawable.KIND_MAX, dark);
        applyTrafficLightDrawable(vClose, dClose);
        applyTrafficLightDrawable(vMin, dMin);
        applyTrafficLightDrawable(vMax, dMax);

        TrafficLightDrawable[] tlGroup = new TrafficLightDrawable[]{dClose, dMin, dMax};
        caption.setTag(TAG_TRAFFIC_GROUP, tlGroup);
        caption.setTag(TAG_TRAFFIC_VIEWS, new View[]{vClose, vMin, vMax});

        // Synchronized macOS hover glyphs (x, -, expand) across all 3 buttons when pointer enters any one
        View.OnHoverListener syncHover = (v, ev) -> {
            int act = ev.getActionMasked();
            boolean hov = (act == MotionEvent.ACTION_HOVER_ENTER || act == MotionEvent.ACTION_HOVER_MOVE);
            for (TrafficLightDrawable td : tlGroup) {
                td.setHovered(hov);
            }
            return false;
        };
        vClose.setOnHoverListener(syncHover);
        vMin.setOnHoverListener(syncHover);
        vMax.setOnHoverListener(syncHover);

        // macOS Sequoia Window Tiling menu on long-press of Green button
        vMax.setLongClickable(true);
        vMax.setOnLongClickListener(v -> showSequoiaTilingMenu(caption, v));

        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(ctx, 26), dp(ctx, 26));
        closeLp.gravity = Gravity.CENTER_VERTICAL;
        closeLp.setMarginStart(dp(ctx, 10));
        closeLp.setMarginEnd(dp(ctx, 1));
        caption.addView(vClose, closeLp);

        LinearLayout.LayoutParams minLp = new LinearLayout.LayoutParams(dp(ctx, 26), dp(ctx, 26));
        minLp.gravity = Gravity.CENTER_VERTICAL;
        minLp.setMarginStart(dp(ctx, 1));
        minLp.setMarginEnd(dp(ctx, 1));
        caption.addView(vMin, minLp);

        LinearLayout.LayoutParams maxLp = new LinearLayout.LayoutParams(dp(ctx, 26), dp(ctx, 26));
        maxLp.gravity = Gravity.CENTER_VERTICAL;
        maxLp.setMarginStart(dp(ctx, 1));
        maxLp.setMarginEnd(dp(ctx, 4));
        caption.addView(vMax, maxLp);

        // 2. Left flexible spacer
        caption.addView(new View(ctx), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        // 3. Optically centered App Icon + Title
        if (vOpenMenu != null) {
            vOpenMenu.setPadding(dp(ctx, 4), 0, dp(ctx, 4), 0);
            if (vOpenMenu instanceof ViewGroup) {
                ViewGroup om = (ViewGroup) vOpenMenu;
                for (int i = 0; i < om.getChildCount(); i++) {
                    View ch = om.getChildAt(i);
                    if (ch instanceof TextView) {
                        TextView tv = (TextView) ch;
                        tv.setSingleLine(true);
                        tv.setEllipsize(TextUtils.TruncateAt.END);
                    }
                }
            }
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
            titleLp.gravity = Gravity.CENTER_VERTICAL;
            caption.addView(vOpenMenu, titleLp);
        }

        // 4. Right flexible spacer
        if (vHandle != null) {
            caption.addView(vHandle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        } else {
            caption.addView(new View(ctx), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }

        // 5. Dynamic optical counterweight (adapts cleanly when resizing or rotating to Portrait)
        final View counterWeight = new View(ctx);
        int initW = (caption.getWidth() > 0 && caption.getWidth() < dp(ctx, 420)) ? dp(ctx, 32) : dp(ctx, 88);
        caption.addView(counterWeight, new LinearLayout.LayoutParams(initW, 1));
        caption.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> {
            int cw = r - l;
            if (cw <= 0) return;
            int target = (cw < dp(ctx, 420)) ? dp(ctx, 32) : dp(ctx, 88);
            ViewGroup.LayoutParams clp = counterWeight.getLayoutParams();
            if (clp != null && clp.width != target) {
                clp.width = target;
                counterWeight.setLayoutParams(clp);
            }
        });

        for (View o : others) {
            caption.addView(o);
        }
        caption.requestLayout();
    }

    private void hookBarBackground(ClassLoader cl) {
        String[] candidates = new String[] {
            "com.android.systemui.shared.statusbar.phone.BarTransitions$BarBackgroundDrawable",
            "com.android.systemui.statusbar.phone.BarTransitions$BarBackgroundDrawable",
            "com.android.systemui.navigationbar.views.NavigationBarTransitions",
            "com.android.systemui.navigationbar.NavigationBarTransitions"
        };
        for (String cname : candidates) {
            try {
                Class<?> bgCls = XposedHelpers.findClassIfExists(cname, cl);
                if (bgCls != null) {
                    if (cname.contains("BarBackgroundDrawable")) {
                        XposedBridge.hookAllMethods(bgCls, "draw", new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                if (isPcMode(sSysUiContext)) param.setResult(null);
                            }
                        });
                    } else {
                        for (Class<?> inner : bgCls.getDeclaredClasses()) {
                            try {
                                XposedBridge.hookAllMethods(inner, "draw", new XC_MethodHook() {
                                    @Override
                                    protected void beforeHookedMethod(MethodHookParam param) {
                                        if (isPcMode(sSysUiContext)) param.setResult(null);
                                    }
                                });
                            } catch (Throwable ignored) {}
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        try {
            XposedBridge.hookAllMethods(View.class, "setBackgroundDrawable", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Object self = param.thisObject;
                    if (self != null && "NavigationBarView".equals(self.getClass().getSimpleName())) {
                        if (isPcMode(((View) self).getContext())) param.args[0] = null;
                    }
                }
            });
            XposedBridge.hookAllMethods(View.class, "setBackgroundColor", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Object self = param.thisObject;
                    if (self != null && "NavigationBarView".equals(self.getClass().getSimpleName())) {
                        if (isPcMode(((View) self).getContext())) param.args[0] = Color.TRANSPARENT;
                    }
                }
            });
        } catch (Throwable ignored) {}
    }

    private void hookPcDock(ClassLoader cl) {
        try {
            Class<?> workNavCls = XposedHelpers.findClassIfExists("com.android.systemui.pcmode.nav.WorkNavLayout", cl);
            Class<?> navInflCls = XposedHelpers.findClassIfExists("com.android.systemui.navigationbar.views.NavigationBarInflaterView", cl);

            if (workNavCls != null) {
                XposedBridge.hookAllMethods(workNavCls, "onLayout", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        View v = (View) param.thisObject;
                        if (sSysUiContext == null) sSysUiContext = v.getContext().getApplicationContext();
                        ensurePcPanelBridgeRegistered(sSysUiContext, cl);
                        if (isPcMode(v.getContext())) {
                            v.post(() -> {
                                try { stylePcDockTree(v); } catch (Throwable ignored) {}
                            });
                        }
                    }
                });
            }

            if (navInflCls != null) {
                XposedBridge.hookAllMethods(navInflCls, "inflateLayout", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        View v = (View) param.thisObject;
                        if (sSysUiContext == null) sSysUiContext = v.getContext().getApplicationContext();
                        ensurePcPanelBridgeRegistered(sSysUiContext, cl);
                        v.postDelayed(() -> {
                            try {
                                if (isPcMode(v.getContext())) stylePcDockTree(v);
                            } catch (Throwable ignored) {}
                        }, 250);
                    }
                });
            }
            XposedBridge.log(TAG + ": Hooked WorkNavLayout & NavigationBarInflaterView (macOS Finder Dock + PC Quick Panel Bridge v2.6.1)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + " hookPcDock err: " + t);
        }

        // Hook WorkNavBaseAdapter.onBindViewHolder to deduplicate running Material Files icon
        // against our pinned Finder icon and add smooth macOS hover magnification + tooltips.
        try {
            Class<?> adapterCls = XposedHelpers.findClassIfExists("com.android.systemui.pcmode.nav.WorkNavBaseAdapter", cl);
            if (adapterCls != null) {
                XposedBridge.hookAllMethods(adapterCls, "onBindViewHolder", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (param.args == null || param.args.length < 2) return;
                            Context ctx = (Context) XposedHelpers.getObjectField(param.thisObject, "mContext");
                            if (ctx == null || !isPcMode(ctx)) return;
                            Object listObj = XposedHelpers.getObjectField(param.thisObject, "mNavItemBeanList");
                            if (!(listObj instanceof List<?>)) return;
                            List<?> list = (List<?>) listObj;

                            boolean mfRunning = false;
                            for (Object bean : list) {
                                if (bean == null) continue;
                                String pkg = (String) XposedHelpers.getObjectField(bean, "appPackage");
                                if (PKG_MATERIAL_FILES.equals(pkg)) {
                                    try {
                                        if (XposedHelpers.getBooleanField(bean, "isRunning")) mfRunning = true;
                                    } catch (Throwable ignored) {
                                        mfRunning = true;
                                    }
                                }
                            }
                            if (sFinderDockIcon != null) {
                                sFinderDockIcon.setRunning(mfRunning);
                            }

                            int pos = ((Integer) param.args[1]);
                            if (pos < 0 || pos >= list.size()) return;
                            Object holder = param.args[0];
                            View itemView = (View) XposedHelpers.getObjectField(holder, "itemView");
                            Object bean = list.get(pos);
                            if (itemView == null || bean == null) return;

                            String pkg = (String) XposedHelpers.getObjectField(bean, "appPackage");
                            String title = (String) XposedHelpers.getObjectField(bean, "title");

                            if (PKG_MATERIAL_FILES.equals(pkg)) {
                                itemView.setVisibility(View.GONE);
                                ViewGroup.LayoutParams lp = itemView.getLayoutParams();
                                if (lp != null && lp.width != 0) {
                                    lp.width = 0;
                                    lp.height = 0;
                                    itemView.setLayoutParams(lp);
                                }
                            } else {
                                if (itemView.getVisibility() != View.VISIBLE) {
                                    itemView.setVisibility(View.VISIBLE);
                                    ViewGroup.LayoutParams lp = itemView.getLayoutParams();
                                    if (lp != null && lp.width == 0) {
                                        lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                                        lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                                        itemView.setLayoutParams(lp);
                                    }
                                }
                                attachDockHoverPolish(itemView, title);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked WorkNavBaseAdapter.onBindViewHolder (Finder dedup + Dock hover scale)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " WorkNavBaseAdapter hook err: " + t);
        }

        // Hook FixAdapter, CommonAdapter, WorkNavLayout refresh callbacks, AND RecyclerView$Adapter.notify*
        // so opening, closing, pinning, or unpinning ANY app immediately wakes mFixRecyclerView or
        // mCommonRecyclerView's FrameLayout (preventing GONE deadlocks for WhatsApp/Facebook/Chrome).
        final Runnable scheduleDockSync = () -> {
            View dock = sWorkNavDock;
            if (dock == null) return;
            dock.post(() -> {
                try {
                    if (isPcMode(dock.getContext())) {
                        syncDockRecyclerVisibility(dock.getContext(), dock);
                        dock.requestLayout();
                        applyCenterTranslation(dock.getContext(), dock);
                    }
                } catch (Throwable ignored) {}
            });
            dock.postDelayed(() -> {
                try {
                    if (isPcMode(dock.getContext())) {
                        syncDockRecyclerVisibility(dock.getContext(), dock);
                        applyCenterTranslation(dock.getContext(), dock);
                    }
                } catch (Throwable ignored) {}
            }, 180);
        };
        XC_MethodHook dockMutationHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                scheduleDockSync.run();
            }
        };
        String[] dockAdapters = new String[] {
            "com.android.systemui.pcmode.nav.FixAdapter",
            "com.android.systemui.pcmode.nav.CommonAdapter",
            "com.android.systemui.pcmode.nav.WorkNavBaseAdapter"
        };
        String[] mutMethods = new String[] {"addItem", "addItem$1", "addShortcut", "removeItem", "onRemoveItem"};
        for (String clsName : dockAdapters) {
            try {
                Class<?> c = XposedHelpers.findClassIfExists(clsName, cl);
                if (c == null) continue;
                for (String m : mutMethods) {
                    try { XposedBridge.hookAllMethods(c, m, dockMutationHook); } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
        }
        try {
            Class<?> wn1 = XposedHelpers.findClassIfExists("com.android.systemui.pcmode.nav.WorkNavLayout$1", cl);
            if (wn1 != null) XposedBridge.hookAllMethods(wn1, "onItemNumChange", dockMutationHook);
            Class<?> wn4 = XposedHelpers.findClassIfExists("com.android.systemui.pcmode.nav.WorkNavLayout$4", cl);
            if (wn4 != null) XposedBridge.hookAllMethods(wn4, "run", dockMutationHook);
            Class<?> wn = XposedHelpers.findClassIfExists("com.android.systemui.pcmode.nav.WorkNavLayout", cl);
            if (wn != null) XposedBridge.hookAllMethods(wn, "appTransitionFinished", dockMutationHook);
        } catch (Throwable ignored) {}
        try {
            Class<?> baseAdapter = XposedHelpers.findClassIfExists("com.android.systemui.pcmode.nav.WorkNavBaseAdapter", cl);
            Class<?> rvAdapter = (baseAdapter != null) ? baseAdapter.getSuperclass() : null;
            if (rvAdapter != null && rvAdapter != Object.class) {
                XC_MethodHook notifyHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object self = param.thisObject;
                        if (self != null && self.getClass().getName().startsWith("com.android.systemui.pcmode.nav.")) {
                            scheduleDockSync.run();
                        }
                    }
                };
                int hookedNotify = 0;
                for (Method m : rvAdapter.getDeclaredMethods()) {
                    if (m.getName().startsWith("notify") && !Modifier.isAbstract(m.getModifiers())) {
                        try {
                            XposedBridge.hookMethod(m, notifyHook);
                            hookedNotify++;
                        } catch (Throwable ignored) {}
                    }
                }
                XposedBridge.log(TAG + ": Hooked " + hookedNotify + " RecyclerView$Adapter.notify* methods for Dock sync");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " RecyclerView$Adapter notify hook err: " + t);
        }
    }

    // Bridge ZUI 17.5's native floating PC Mode Quick Panel (NavPanelManager) and Notification
    // Panel (ZuiCoreImpl) so MacMenuBarCompanion never invokes the stuck Tablet NotificationShade.
    private void ensurePcPanelBridgeRegistered(Context ctx, ClassLoader cl) {
        if (sPcPanelBridgeRegistered || ctx == null) return;
        sPcPanelBridgeRegistered = true;
        try {
            final Context appCtx = ctx.getApplicationContext();
            IntentFilter filter = new IntentFilter();
            filter.addAction(ACTION_TOGGLE_PC_QUICK_PANEL);
            filter.addAction(ACTION_TOGGLE_PC_NOTIF_PANEL);
            filter.addAction(ACTION_EXIT_PC_MODE);
            filter.addAction(ACTION_REFRESH_DOCK_BLUR);
            filter.addAction(ACTION_SET_EXT_DISPLAY_MODE);
            filter.addAction(ACTION_MOVE_TASK_TO_DISPLAY);
            BroadcastReceiver rx = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    if (intent == null) return;
                    final String act = intent.getAction();
                    if (ACTION_REFRESH_DOCK_BLUR.equals(act)) {
                        final float wantHz = intent.getFloatExtra("hz", -1f);
                        final int wantBlurOff = intent.getIntExtra("disable_blur", -1);
                        new Handler(Looper.getMainLooper()).post(() -> {
                            try {
                                if (wantHz >= 60f && wantHz <= 165f) {
                                    Settings.System.putFloat(appCtx.getContentResolver(), "peak_refresh_rate", wantHz);
                                    Settings.System.putFloat(appCtx.getContentResolver(), "min_refresh_rate", 60.0f);
                                    Settings.System.putInt(appCtx.getContentResolver(), "user_refresh_rate", Math.round(wantHz));
                                }
                                if (wantBlurOff == 0 || wantBlurOff == 1) {
                                    Settings.Global.putInt(appCtx.getContentResolver(), "disable_window_blurs", wantBlurOff);
                                }
                            } catch (Throwable t) {
                                XposedBridge.log(TAG + ": applyPcPowerProfile in SystemUI err: " + t);
                            }
                            View dock = sWorkNavDock;
                            if (dock != null && dock.isAttachedToWindow()) {
                                dock.setTag(TAG_DOCK_BG_STATE, null);
                                applyFloatingGlassDock(dock.getContext(), dock);
                            }
                        });
                        return;
                    }
                    if (ACTION_MOVE_TASK_TO_DISPLAY.equals(act)) {
                        final String pkg = intent.getStringExtra("pkg");
                        final int target = intent.getIntExtra("display", -1);
                        final float ax = intent.getFloatExtra("ax", -1f), ay = intent.getFloatExtra("ay", -1f);
                        new Handler(Looper.getMainLooper()).post(() -> moveAppToDisplay(appCtx, pkg, target, ax, ay));
                        return;
                    }
                    if (ACTION_SET_EXT_DISPLAY_MODE.equals(act)) {
                        final String mode = intent.getStringExtra("mode");
                        new Handler(Looper.getMainLooper()).post(() -> applyExternalDisplayMode(appCtx, mode));
                        return;
                    }
                    if (!ACTION_EXIT_PC_MODE.equals(act) && !isPcMode(appCtx)) return;
                    new Handler(Looper.getMainLooper()).post(() -> {
                        try {
                            Class<?> pcMgrCls = XposedHelpers.findClassIfExists(
                                    "com.android.systemui.pcmode.PcModeManager", cl);
                            if (pcMgrCls == null) return;
                            Object mgr = XposedHelpers.callStaticMethod(pcMgrCls, "getInstance");
                            if (mgr == null) return;

                            if (ACTION_EXIT_PC_MODE.equals(act)) {
                                try {
                                    Class<?> entCls = XposedHelpers.findClassIfExists(
                                            "com.android.systemui.pcmode.PcModeManager$PcModeEntrance", cl);
                                    Object launcherEnt = (entCls != null)
                                            ? XposedHelpers.getStaticObjectField(entCls, "LAUNCHER") : null;
                                    if (launcherEnt != null) {
                                        XposedHelpers.callMethod(mgr, "switchPcMode", launcherEnt);
                                    }
                                } catch (Throwable ignored) {}
                                // Self-heal split-brain if OVDesktopController was already normal mode
                                // while Settings.System.zui_pc_mode remained 1 (e.g. after SystemUI restart).
                                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                                    try {
                                        if (Settings.System.getInt(appCtx.getContentResolver(), "zui_pc_mode", 0) == 1) {
                                            Settings.System.putInt(appCtx.getContentResolver(), "zui_pc_mode", 0);
                                            XposedBridge.log(TAG + ": Recovered split-brain zui_pc_mode -> 0");
                                        }
                                    } catch (Throwable ignored) {}
                                }, 600);
                                XposedBridge.log(TAG + ": Executed native exit PC Mode to Tablet Mode");
                                return;
                            }

                            Object infosObj = XposedHelpers.getObjectField(mgr, "mNavFmInfos");
                            if (!(infosObj instanceof SparseArray<?>)) return;
                            SparseArray<?> infos = (SparseArray<?>) infosObj;
                            Object bean = infos.get(0);
                            if (bean == null && infos.size() > 0) bean = infos.valueAt(0);
                            if (bean == null) return;

                            if (ACTION_TOGGLE_PC_QUICK_PANEL.equals(act)) {
                                Object panelMgr = XposedHelpers.getObjectField(bean, "mNavPanelManager");
                                if (panelMgr != null) {
                                    XposedHelpers.callMethod(panelMgr, "switchPanelWin");
                                    XposedBridge.log(TAG + ": Toggled native ZUI PC Mode Quick Panel (NavPanelManager)");
                                }
                            } else if (ACTION_TOGGLE_PC_NOTIF_PANEL.equals(act)) {
                                Object navBar = XposedHelpers.getObjectField(bean, "mNavBarFm");
                                if (navBar != null) {
                                    Object lazy = XposedHelpers.getObjectField(navBar, "mCentralSurfacesOptionalLazy");
                                    Object opt = (lazy != null) ? XposedHelpers.callMethod(lazy, "get") : null;
                                    Object cs = (opt != null && Boolean.TRUE.equals(XposedHelpers.callMethod(opt, "isPresent")))
                                            ? XposedHelpers.callMethod(opt, "get") : null;
                                    Object zuiCore = (cs != null)
                                            ? XposedHelpers.getObjectField(cs, "mZuiCoreImpl") : null;
                                    if (zuiCore != null) {
                                        Context navCtx = null;
                                        try { navCtx = (Context) XposedHelpers.getObjectField(navBar, "mContext"); } catch (Throwable ignored) {}
                                        XposedHelpers.callMethod(zuiCore,
                                                "showZuiNotificationListNormalWindowView",
                                                navCtx != null ? navCtx : appCtx);
                                        XposedBridge.log(TAG + ": Opened native ZUI PC Mode Notification List Window");
                                    }
                                }
                            }
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + " PC panel bridge err (" + act + "): " + t);
                        }
                    });
                }
            };
            if (Build.VERSION.SDK_INT >= 33) {
                appCtx.registerReceiver(rx, filter, Context.RECEIVER_EXPORTED);
            } else {
                appCtx.registerReceiver(rx, filter);
            }
            XposedBridge.log(TAG + ": Registered ZUI PC Mode Quick Panel & Notification Panel bridge receiver");
        } catch (Throwable t) {
            sPcPanelBridgeRegistered = false;
            XposedBridge.log(TAG + " ensurePcPanelBridgeRegistered err: " + t);
        }
    }

    private void stylePcDockTree(View anchor) {
        Context ctx = anchor.getContext();
        if (!isPcMode(ctx)) return;

        View root = anchor;
        while (root.getParent() instanceof View) {
            View p = (View) root.getParent();
            root = p;
            if (p.getClass().getSimpleName().equals("NavigationBarView")) break;
        }

        Resources res = ctx.getResources();
        View topRoot = root.getRootView() != null ? root.getRootView() : root;
        root.setBackground(null);
        topRoot.setBackground(null);
        if (root instanceof ViewGroup) {
            ((ViewGroup) root).setClipChildren(false);
            ((ViewGroup) root).setClipToPadding(false);
        }
        if (topRoot instanceof ViewGroup) {
            ((ViewGroup) topRoot).setClipChildren(false);
            ((ViewGroup) topRoot).setClipToPadding(false);
        }
        if (root.getParent() instanceof View) {
            View rp = (View) root.getParent();
            rp.setBackground(null);
            if (rp instanceof ViewGroup) {
                ((ViewGroup) rp).setClipChildren(false);
                ((ViewGroup) rp).setClipToPadding(false);
            }
        }

        View navInfl = findByIdName(root, res, "navigation_inflater");
        if (navInfl != null) {
            navInfl.setVisibility(View.VISIBLE);
            navInfl.setBackground(null);
        }

        View endsGroup = findByIdName(root, res, "ends_group");
        if (endsGroup instanceof ViewGroup) {
            endsGroup.setBackground(null);
            ViewGroup eg = (ViewGroup) endsGroup;
            for (int i = 0; i < eg.getChildCount(); i++) {
                View child = eg.getChildAt(i);
                String nm = idName(res, child.getId());
                if (!"tasks".equals(nm)) {
                    child.setAlpha(0f);
                    child.setVisibility(View.GONE);
                    child.setClickable(false);
                    child.setFocusable(false);
                } else {
                    child.setVisibility(View.VISIBLE);
                    ViewGroup.LayoutParams tlp = child.getLayoutParams();
                    if (tlp instanceof LinearLayout.LayoutParams) {
                        LinearLayout.LayoutParams ltlp = (LinearLayout.LayoutParams) tlp;
                        if (ltlp.width != 0 || ltlp.weight != 1f) {
                            ltlp.width = 0;
                            ltlp.weight = 1f;
                            child.setLayoutParams(ltlp);
                        }
                    }
                }
            }
        }

        View hoverFm = findByIdName(root, res, "hover_fm");
        if (hoverFm != null) {
            hoverFm.setBackground(null);
            if (hoverFm instanceof ViewGroup) {
                ((ViewGroup) hoverFm).setClipChildren(false);
                ((ViewGroup) hoverFm).setClipToPadding(false);
            }
        }

        View workNav = findByClass(root, "WorkNavLayout");
        clearBackgroundsOutsideDock(topRoot, workNav, res);
        if (workNav != null) {
            sWorkNavDock = workNav;
            ensureTabletDockObserver(workNav.getContext());
            ensurePcModeObserver(ctx);
            applyFloatingGlassDock(ctx, workNav);
            centerDockOnScreen(ctx, workNav, topRoot);
        }
    }

    private void centerDockOnScreen(Context ctx, View dock, View topRoot) {
        if (dock == null) return;
        if (!Boolean.TRUE.equals(dock.getTag(TAG_CENTER_LISTENER))) {
            dock.setTag(TAG_CENTER_LISTENER, Boolean.TRUE);
            dock.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> applyCenterTranslation(ctx, v));
        }
        if (topRoot != null && !Boolean.TRUE.equals(topRoot.getTag(TAG_ROOT_CENTER_LISTENER))) {
            topRoot.setTag(TAG_ROOT_CENTER_LISTENER, Boolean.TRUE);
            topRoot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> {
                if ((r - l) != (or2 - ol) && sWorkNavDock != null) {
                    sWorkNavDock.post(() -> applyCenterTranslation(ctx, sWorkNavDock));
                    sWorkNavDock.postDelayed(() -> applyCenterTranslation(ctx, sWorkNavDock), 150);
                }
            });
        }
        dock.post(() -> applyCenterTranslation(ctx, dock));
        dock.postDelayed(() -> applyCenterTranslation(ctx, dock), 120);
    }

    private void applyCenterTranslation(Context ctx, View dock) {
        try {
            if (!isPcMode(ctx)) {
                if (dock.getTranslationX() != 0f) dock.setTranslationX(0f);
                return;
            }
            View root = dock.getRootView();
            int screenW = (root != null && root.getWidth() > 0)
                    ? root.getWidth()
                    : ctx.getResources().getDisplayMetrics().widthPixels;
            int dockW = dock.getWidth();
            if (screenW <= 0 || dockW <= 0) return;

            if (dockW >= screenW - dp(ctx, 8)) {
                // Prevent stale Landscape translationX from pushing Dock off-screen in narrow Portrait
                if (dock.getTranslationX() != 0f) dock.setTranslationX(0f);
                return;
            }
            int[] loc = new int[2];
            dock.getLocationOnScreen(loc);
            float baseScreenLeft = loc[0] - dock.getTranslationX();
            float targetScreenLeft = (screenW - dockW) / 2f;
            float tx = targetScreenLeft - baseScreenLeft;
            if (Math.abs(dock.getTranslationX() - tx) > 0.5f) {
                dock.setTranslationX(tx);
            }
        } catch (Throwable ignored) {}
    }

    private void clearBackgroundsOutsideDock(View v, View dock, Resources res) {
        if (v == null || v == dock) return;
        if (v.getBackground() != null) v.setBackground(null);
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                clearBackgroundsOutsideDock(vg.getChildAt(i), dock, res);
            }
        }
    }

    private View findByIdName(View v, Resources res, String target) {
        if (target.equals(idName(res, v.getId()))) return v;
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View f = findByIdName(vg.getChildAt(i), res, target);
                if (f != null) return f;
            }
        }
        return null;
    }

    private View findByClass(View v, String simpleName) {
        if (v.getClass().getSimpleName().contains(simpleName)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View f = findByClass(vg.getChildAt(i), simpleName);
                if (f != null) return f;
            }
        }
        return null;
    }

    private void launchFinder(Context ctx) {
        try {
            Intent i = ctx.getPackageManager().getLaunchIntentForPackage(PKG_MATERIAL_FILES);
            if (i == null) i = ctx.getPackageManager().getLaunchIntentForPackage(PKG_GOOGLE_FILES);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isWindowBlurEnabled(Context ctx) {
        if (ctx == null) return true;
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), "disable_window_blurs", 0) == 0;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void applyFloatingGlassDock(Context ctx, View dock) {
        boolean dark = isDarkTheme(ctx);
        boolean blurOn = isWindowBlurEnabled(ctx);
        int wantState = (dark ? 2 : 0) | (blurOn ? 1 : 0);
        Object curState = dock.getTag(TAG_DOCK_BG_STATE);
        // Only recreate Dock background/blur when theme or blur-power state actually changes (eliminates SurfaceFlinger churn)
        if (!Integer.valueOf(wantState).equals(curState) || dock.getBackground() == null) {
            GradientDrawable pill = new GradientDrawable();
            if (blurOn) {
                pill.setColor(Color.parseColor(dark ? "#7A181A22" : "#9CF2F4FA"));
            } else {
                // Eco mode: crisp translucent glass with zero GPU Kawase blur cost
                pill.setColor(Color.parseColor(dark ? "#D6181A22" : "#E8F2F4FA"));
            }
            pill.setCornerRadius(dp(ctx, 20));
            pill.setStroke(Math.max(1, dp(ctx, 1)), Color.parseColor(dark ? "#54FFFFFF" : "#55FFFFFF"));
            dock.setBackground(pill);
            dock.setElevation(dp(ctx, 14));
            dock.setPadding(dp(ctx, 12), dp(ctx, 3), dp(ctx, 12), dp(ctx, 3));
            dock.setTag(TAG_DOCK_BG_STATE, Integer.valueOf(wantState));

            if (blurOn) {
                dock.post(() -> applyDockHardwareBlur(ctx, dock, dark, wantState));
            }
        }

        if (dock instanceof LinearLayout) {
            LinearLayout dg = (LinearLayout) dock;
            boolean hasMacItems = false;
            for (int i = 0; i < dg.getChildCount(); i++) {
                View ch = dg.getChildAt(i);
                if (Boolean.TRUE.equals(ch.getTag(TAG_MACOS_DOCK_ITEM))) {
                    hasMacItems = true;
                    continue;
                }
                if (ch instanceof FrameLayout) {
                    FrameLayout fl = (FrameLayout) ch;
                    for (int j = 0; j < fl.getChildCount(); j++) {
                        View inner = fl.getChildAt(j);
                        if (inner.getClass().getSimpleName().contains("RecyclerView")) {
                            ViewGroup.LayoutParams ilp = inner.getLayoutParams();
                            if (ilp != null && ilp.width != ViewGroup.LayoutParams.WRAP_CONTENT) {
                                ilp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                                ilp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                                inner.setLayoutParams(ilp);
                            }
                        }
                    }
                }
            }
            if (!hasMacItems) {
                // Index 0: macOS Finder Icon (uniform 36dp + live active indicator dot when Material Files runs)
                FinderDockIcon finderBtn = new FinderDockIcon(ctx);
                sFinderDockIcon = finderBtn;
                finderBtn.setTag(TAG_MACOS_DOCK_ITEM, Boolean.TRUE);
                LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(dp(ctx, 36), dp(ctx, 40));
                fLp.gravity = Gravity.CENTER_VERTICAL;
                fLp.setMarginEnd(dp(ctx, 8));
                finderBtn.setOnClickListener(v -> launchFinder(ctx));
                attachDockHoverPolish(finderBtn, "Finder");
                dg.addView(finderBtn, 0, fLp);

                // Index 1: macOS Launchpad Icon (uniform 36dp)
                LaunchpadDockIcon lpBtn = new LaunchpadDockIcon(ctx);
                lpBtn.setTag(TAG_MACOS_DOCK_ITEM, Boolean.TRUE);
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(dp(ctx, 36), dp(ctx, 40));
                btnLp.gravity = Gravity.CENTER_VERTICAL;
                btnLp.setMarginEnd(dp(ctx, 8));
                lpBtn.setOnClickListener(v -> {
                    try {
                        // Prefer our fullscreen GPU-blurred macOS Launchpad in MacMenuBarCompanion v2.3.0+
                        ctx.getPackageManager().getPackageInfo("com.legion.macos.menubar", 0);
                        Intent b = new Intent("com.legion.macos.menubar.ACTION_TOGGLE_LAUNCHPAD");
                        b.setPackage("com.legion.macos.menubar");
                        ctx.sendBroadcast(b);
                    } catch (Throwable fallback) {
                        try {
                            Intent intent = new Intent();
                            intent.setComponent(new ComponentName(
                                    "com.zui.desktoplauncher",
                                    "com.zui.desktoplauncher.workmode.pcallapps.PcAllAppsActivity"));
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            ctx.startActivity(intent);
                        } catch (Throwable ignored) {}
                    }
                });
                attachDockHoverPolish(lpBtn, "Launchpad");
                dg.addView(lpBtn, 1, btnLp);

                // Index 2: Translucent macOS Dock glass divider
                View div = new View(ctx);
                div.setTag(TAG_MACOS_DOCK_ITEM, Boolean.TRUE);
                div.setBackgroundColor(Color.parseColor(dark ? "#42FFFFFF" : "#2E000000"));
                LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(dp(ctx, 1), dp(ctx, 26));
                divLp.gravity = Gravity.CENTER_VERTICAL;
                divLp.setMarginEnd(dp(ctx, 8));
                dg.addView(div, 2, divLp);
            }
            syncDockRecyclerVisibility(ctx, dock);
        }

        // Tighten WorkNavLayout itself to WRAP_CONTENT so the floating glass pill hugs its icons!
        ViewGroup.LayoutParams lp = dock.getLayoutParams();
        if (lp instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) lp;
            if (flp.width != ViewGroup.LayoutParams.WRAP_CONTENT || flp.bottomMargin != dp(ctx, 6)) {
                flp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                flp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM;
                flp.bottomMargin = dp(ctx, 6);
                flp.topMargin = dp(ctx, 4);
                dock.setLayoutParams(flp);
            }
        } else if (lp instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams llp = (LinearLayout.LayoutParams) lp;
            if (llp.width != ViewGroup.LayoutParams.WRAP_CONTENT || llp.bottomMargin != dp(ctx, 6)) {
                llp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                llp.weight = 0f;
                llp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM;
                llp.bottomMargin = dp(ctx, 6);
                llp.topMargin = dp(ctx, 4);
                dock.setLayoutParams(llp);
            }
            if (dock.getParent() instanceof LinearLayout) {
                ((LinearLayout) dock.getParent()).setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            }
        }
    }

    // Count non-deduplicated Dock items directly from WorkNavLayout's ArrayList / Adapter fields
    // (R8 strips RecyclerView.getAdapter() in ZuiSystemUI, so never call rv.getAdapter() or rv.getChildCount()).
    private int countVisibleDockBeans(Object listObj) {
        if (!(listObj instanceof List<?>)) return -1;
        int visible = 0;
        for (Object bean : (List<?>) listObj) {
            if (bean == null) continue;
            try {
                String pkg = (String) XposedHelpers.getObjectField(bean, "appPackage");
                if (!PKG_MATERIAL_FILES.equals(pkg)) visible++;
            } catch (Throwable ignored) {
                visible++;
            }
        }
        return visible;
    }

    private int getDockSectionItemCount(View dock, String listField, String adapterField, View fallbackRv) {
        try {
            int n = countVisibleDockBeans(XposedHelpers.getObjectField(dock, listField));
            if (n >= 0) return n;
        } catch (Throwable ignored) {}
        try {
            Object adapter = XposedHelpers.getObjectField(dock, adapterField);
            if (adapter != null) {
                int n = countVisibleDockBeans(XposedHelpers.getObjectField(adapter, "mNavItemBeanList"));
                if (n >= 0) return n;
                Object cnt = XposedHelpers.callMethod(adapter, "getItemCount");
                if (cnt instanceof Integer) return (Integer) cnt;
            }
        } catch (Throwable ignored) {}
        return (fallbackRv instanceof ViewGroup) ? ((ViewGroup) fallbackRv).getChildCount() : 0;
    }

    private void syncDockRecyclerVisibility(Context ctx, View dock) {
        if (!(dock instanceof LinearLayout)) return;
        LinearLayout dg = (LinearLayout) dock;
        View fixRv = null;
        View commonRv = null;
        try {
            Object f = XposedHelpers.getObjectField(dock, "mFixRecyclerView");
            if (f instanceof View) fixRv = (View) f;
        } catch (Throwable ignored) {}
        try {
            Object c = XposedHelpers.getObjectField(dock, "mCommonRecyclerView");
            if (c instanceof View) commonRv = (View) c;
        } catch (Throwable ignored) {}

        // Exact ZuiSystemUI WorkNavLayout field names (note Lenovo's "LIst" capitalization on common list)
        int visibleFix = getDockSectionItemCount(dock, "mFixNavItemIconBeanList", "mFixIconBeanAdapter", fixRv);
        int visibleCommon = getDockSectionItemCount(dock, "mCommonNavItemIconBeanLIst", "mCommonAdapter", commonRv);

        for (int i = 0; i < dg.getChildCount(); i++) {
            View ch = dg.getChildAt(i);
            if (Boolean.TRUE.equals(ch.getTag(TAG_MACOS_DOCK_ITEM))) continue;
            if (ch == fixRv || (fixRv == null && ch.getClass().getSimpleName().contains("RecyclerView"))) {
                int cnt = visibleFix;
                if (cnt > 0) {
                    if (ch.getVisibility() != View.VISIBLE) ch.setVisibility(View.VISIBLE);
                    ViewGroup.LayoutParams rlp = ch.getLayoutParams();
                    if (rlp instanceof LinearLayout.LayoutParams) {
                        LinearLayout.LayoutParams lrlp = (LinearLayout.LayoutParams) rlp;
                        if (lrlp.width != ViewGroup.LayoutParams.WRAP_CONTENT
                                || lrlp.height != ViewGroup.LayoutParams.MATCH_PARENT
                                || lrlp.leftMargin != 0) {
                            lrlp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                            lrlp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                            lrlp.leftMargin = 0;
                            lrlp.setMarginStart(0);
                            ch.setLayoutParams(lrlp);
                        }
                    }
                } else {
                    if (ch.getVisibility() != View.GONE) ch.setVisibility(View.GONE);
                }
                if (i + 1 < dg.getChildCount()) {
                    View nxt = dg.getChildAt(i + 1);
                    if (nxt.getClass() == View.class && !Boolean.TRUE.equals(nxt.getTag(TAG_MACOS_DOCK_ITEM))) {
                        int wantDiv = (cnt > 0 && visibleCommon > 0) ? View.VISIBLE : View.GONE;
                        if (nxt.getVisibility() != wantDiv) nxt.setVisibility(wantDiv);
                    }
                }
            } else if (ch instanceof FrameLayout && commonRv != null && isDescendant(ch, commonRv)) {
                int wantCom = (visibleCommon > 0) ? View.VISIBLE : View.GONE;
                if (ch.getVisibility() != wantCom) ch.setVisibility(wantCom);
                if (visibleCommon > 0) {
                    if (commonRv.getVisibility() != View.VISIBLE) commonRv.setVisibility(View.VISIBLE);
                    ViewGroup.LayoutParams rlp = commonRv.getLayoutParams();
                    if (rlp != null && (rlp.width != ViewGroup.LayoutParams.WRAP_CONTENT
                            || rlp.height != ViewGroup.LayoutParams.MATCH_PARENT)) {
                        rlp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                        rlp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                        commonRv.setLayoutParams(rlp);
                    }
                    ViewGroup.LayoutParams clp = ch.getLayoutParams();
                    if (clp instanceof LinearLayout.LayoutParams) {
                        LinearLayout.LayoutParams lclp = (LinearLayout.LayoutParams) clp;
                        if (lclp.width != ViewGroup.LayoutParams.WRAP_CONTENT || lclp.weight != 0f) {
                            lclp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                            lclp.weight = 0f;
                            ch.setLayoutParams(lclp);
                        }
                    }
                }
            }
        }
    }

    private boolean isDescendant(View parent, View target) {
        if (parent == null || target == null) return false;
        View cur = target;
        while (cur != null) {
            if (cur == parent) return true;
            cur = (cur.getParent() instanceof View) ? (View) cur.getParent() : null;
        }
        return false;
    }

    private void applyDockHardwareBlur(Context ctx, View dock, boolean dark, int expectedState) {
        if (dock == null || !dock.isAttachedToWindow()) return;
        if (!isWindowBlurEnabled(ctx)) return;
        if (!Integer.valueOf(expectedState).equals(dock.getTag(TAG_DOCK_BG_STATE))) return;
        if (dock.getBackground() instanceof LayerDrawable) return; // Already upgraded for this state
        try {
            Object vri = XposedHelpers.callMethod(dock, "getViewRootImpl");
            if (vri == null) return;
            Drawable blurBg = (Drawable) XposedHelpers.callMethod(vri, "createBackgroundBlurDrawable");
            if (blurBg == null) return;
            int blurPx = dp(ctx, 32); // ~72px native Kawase frosted glass at 360dpi
            float radiusPx = dp(ctx, 20);
            XposedHelpers.callMethod(blurBg, "setBlurRadius", blurPx);
            XposedHelpers.callMethod(blurBg, "setCornerRadius", radiusPx);
            XposedHelpers.callMethod(blurBg, "setColor", Color.parseColor(dark ? "#66161820" : "#88F4F6FC"));

            GradientDrawable rim = new GradientDrawable();
            rim.setColor(Color.TRANSPARENT);
            rim.setCornerRadius(radiusPx);
            rim.setStroke(Math.max(1, dp(ctx, 1.1f)), Color.parseColor(dark ? "#54FFFFFF" : "#68FFFFFF"));

            dock.setBackground(new LayerDrawable(new Drawable[]{blurBg, rim}));
            dock.invalidate();
        } catch (Throwable ignored) {}
    }

    /**
     * Prevents ZUI 17.5 from permanently losing Tablet Mode gesture navigation (left/right edge Back)
     * when SystemUI restarts or reboots while in PC Mode (ZuiCentralSurfacesImpl.start overwrites
     * zui_navi_mode_prev with 0 during PC Mode, stranding Tablet Mode in 3-button nav on exit).
     */
    private void hookTabletNavModeGuard(ClassLoader cl) {
        // 1. Track user's genuine Tablet Mode navigation choice whenever not in PC Mode
        try {
            Class<?> nmcCls = XposedHelpers.findClassIfExists(
                    "com.android.systemui.navigationbar.NavigationModeController", cl);
            if (nmcCls != null) {
                XposedHelpers.findAndHookMethod(nmcCls, "setCurrentSystemNavigationMode", String.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Context ctx = sSysUiContext;
                            if (ctx == null) {
                                Object c = XposedHelpers.getObjectField(param.thisObject, "mContext");
                                if (c instanceof Context) ctx = (Context) c;
                            }
                            if (ctx == null || isPcMode(ctx)) return;
                            String mode = (String) param.args[0];
                            if ("system_nav_gestural".equals(mode)) {
                                Settings.Secure.putInt(ctx.getContentResolver(), KEY_TABLET_NAV_MODE, 2);
                            } else if ("system_nav_3buttons".equals(mode)) {
                                Settings.Secure.putInt(ctx.getContentResolver(), KEY_TABLET_NAV_MODE, 0);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook NavigationModeController err: " + t);
        }

        // 2. Stop ZuiCentralSurfacesImpl.start() from poisoning zui_navi_mode_prev=0 if SystemUI starts in PC Mode
        try {
            Class<?> zcsCls = XposedHelpers.findClassIfExists(
                    "com.android.systemui.statusbar.phone.ZuiCentralSurfacesImpl", cl);
            if (zcsCls != null) {
                XposedHelpers.findAndHookMethod(zcsCls, "start", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Context ctx = sSysUiContext;
                            if (ctx == null) {
                                Object c = XposedHelpers.getObjectField(param.thisObject, "mContext");
                                if (c instanceof Context) ctx = (Context) c;
                            }
                            if (ctx == null) return;
                            int savedTabNav = Settings.Secure.getInt(ctx.getContentResolver(), KEY_TABLET_NAV_MODE, -1);
                            if (isPcMode(ctx) && savedTabNav == 2) {
                                Settings.System.putInt(ctx.getContentResolver(), "zui_navi_mode_prev", 2);
                            } else if (!isPcMode(ctx) && savedTabNav == -1) {
                                int curNav = Settings.Secure.getInt(ctx.getContentResolver(), "navigation_mode", 0);
                                Settings.Secure.putInt(ctx.getContentResolver(), KEY_TABLET_NAV_MODE, curNav);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook ZuiCentralSurfacesImpl.start err: " + t);
        }

        // 3. Auto-restore gestural nav when exiting PC Mode back to Tablet Mode if ZUI stranded it in 3-button mode
        try {
            Class<?> cbCls = XposedHelpers.findClassIfExists(
                    "com.android.systemui.navigationbar.ZuiNavigationBarControllerImpl$3", cl);
            if (cbCls != null) {
                XposedHelpers.findAndHookMethod(cbCls, "onPcModeChanged", boolean.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            boolean enteringPc = Boolean.TRUE.equals(param.args[0]);
                            Object outer = XposedHelpers.getObjectField(param.thisObject, "this$0");
                            if (outer == null) return;
                            Object ctxObj = XposedHelpers.getObjectField(outer, "mContext");
                            if (!(ctxObj instanceof Context)) return;
                            final Context ctx = (Context) ctxObj;
                            final Object nmc = XposedHelpers.getObjectField(outer, "mNavigationModeController");

                            if (enteringPc) {
                                int savedTabNav = Settings.Secure.getInt(ctx.getContentResolver(), KEY_TABLET_NAV_MODE, -1);
                                if (savedTabNav == 2) {
                                    Settings.System.putInt(ctx.getContentResolver(), "zui_navi_mode_prev", 2);
                                }
                                return;
                            }

                            // Exiting PC Mode -> verify Tablet Mode gesture nav restored cleanly
                            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                                try {
                                    if (isPcMode(ctx)) return;
                                    int wantNav = Settings.Secure.getInt(ctx.getContentResolver(), KEY_TABLET_NAV_MODE, -1);
                                    int curNav = Settings.Secure.getInt(ctx.getContentResolver(), "navigation_mode", 0);
                                    if (wantNav == 2 && curNav != 2 && nmc != null) {
                                        XposedHelpers.callMethod(nmc, "setCurrentSystemNavigationMode", "system_nav_gestural");
                                        Settings.Secure.putInt(ctx.getContentResolver(), "navigation_mode", 2);
                                        Settings.System.putInt(ctx.getContentResolver(), "zui_navi_mode_prev", 2);
                                        Settings.System.putInt(ctx.getContentResolver(), "launcher_navigation_mode", 2);
                                        XposedBridge.log(TAG + ": Auto-restored Tablet Mode gestural navigation (left/right Back swipe)");
                                    }
                                } catch (Throwable ignored) {}
                            }, 450);
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked ZuiNavigationBarControllerImpl$3.onPcModeChanged (Tablet Gesture Guard)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook ZuiNavigationBarControllerImpl$3 err: " + t);
        }
    }

    // =========================================================================
    // PART C: me.zhanghai.android.files — Nautilus / macOS Finder Desktop UI
    // =========================================================================

    private static final int TAG_MF_GRID_POLISHED = 0x5A4D0021;
    private static final int TAG_MF_LIST_POLISHED = 0x5A4D0022;
    private static final int TAG_MF_NAV_POLISHED = 0x5A4D0023;
    private static final int TAG_MF_HEADER_CONTROLS = 0x5A4D0024;
    private static final int TAG_MF_NAUTILUS_STYLED = 0x5A4D0025;
    private static volatile int sLastMfSpanArg = 1;
    private static volatile boolean sPersistentSidebarOpenedOnce = false;
    private static volatile NautilusActionButton sViewToggleBtn = null;
    private static volatile Context sMfAppContext = null;

    private static boolean isDarkTheme(Context ctx) {
        if (ctx == null) return true;
        int ui = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return ui == Configuration.UI_MODE_NIGHT_YES;
    }

    private static boolean shouldEnablePersistentSidebar(Configuration cfg) {
        if (cfg == null) return false;
        return cfg.orientation == Configuration.ORIENTATION_LANDSCAPE && cfg.screenWidthDp >= 480;
    }

    private static Drawable makePillBg(Context ctx, int fillColor, int strokeColor, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(dp(ctx, radiusDp));
        gd.setColor(fillColor);
        if (strokeColor != 0) {
            gd.setStroke(Math.max(1, dp(ctx, 0.8f)), strokeColor);
        }
        return gd;
    }

    private static Drawable makeSelectablePillBg(Context ctx, int selectedColor, int pressedColor, float radiusDp) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_checked}, makePillBg(ctx, selectedColor, 0, radiusDp));
        sld.addState(new int[]{android.R.attr.state_activated}, makePillBg(ctx, selectedColor, 0, radiusDp));
        sld.addState(new int[]{android.R.attr.state_selected}, makePillBg(ctx, selectedColor, 0, radiusDp));
        sld.addState(new int[]{android.R.attr.state_pressed}, makePillBg(ctx, pressedColor, 0, radiusDp));
        sld.addState(new int[]{android.R.attr.state_hovered}, makePillBg(ctx, pressedColor, 0, radiusDp));
        sld.addState(new int[]{}, makePillBg(ctx, Color.TRANSPARENT, 0, radiusDp));
        return sld;
    }

    private static Drawable makeSidebarSurfaceBg(Context ctx, boolean dark) {
        int bg = dark ? Color.parseColor("#FF23252A") : Color.parseColor("#FFF1F2F5");
        int border = dark ? Color.parseColor("#22FFFFFF") : Color.parseColor("#18000000");
        GradientDrawable borderLayer = new GradientDrawable();
        borderLayer.setColor(border);
        GradientDrawable fillLayer = new GradientDrawable();
        fillLayer.setColor(bg);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{borderLayer, fillLayer});
        ld.setLayerInset(1, 0, 0, Math.max(1, dp(ctx, 1)), 0);
        return ld;
    }

    private static Drawable makeHeaderSurfaceBg(Context ctx, boolean dark) {
        int bg = dark ? Color.parseColor("#FF202227") : Color.parseColor("#FFF6F7F9");
        int border = dark ? Color.parseColor("#1EFFFFFF") : Color.parseColor("#16000000");
        GradientDrawable borderLayer = new GradientDrawable();
        borderLayer.setColor(border);
        GradientDrawable fillLayer = new GradientDrawable();
        fillLayer.setColor(bg);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{borderLayer, fillLayer});
        ld.setLayerInset(1, 0, 0, 0, Math.max(1, dp(ctx, 1)));
        return ld;
    }

    private void applyNautilusChrome(ClassLoader cl, Object frag) {
        try {
            Object binding = XposedHelpers.getObjectField(frag, "m3");
            if (binding == null) return;

            View appBar = (View) XposedHelpers.getObjectField(binding, "d");
            View toolbar = (View) XposedHelpers.getObjectField(binding, "e");
            View breadcrumb = (View) XposedHelpers.getObjectField(binding, "g");
            View persistBar = (View) XposedHelpers.getObjectField(binding, "c");
            View scrollFrame = (View) XposedHelpers.getObjectField(binding, "h");
            View swipeRefresh = (View) XposedHelpers.getObjectField(binding, "l");
            View recycler = (View) XposedHelpers.getObjectField(binding, "m");
            View speedDial = (View) XposedHelpers.getObjectField(binding, "q");
            View persistDrawer = (View) XposedHelpers.getObjectField(binding, "b");
            View stdDrawer = (View) XposedHelpers.getObjectField(binding, "a");

            Context ctx = (toolbar != null) ? toolbar.getContext() : (appBar != null ? appBar.getContext() : null);
            if (ctx == null) return;
            sMfAppContext = ctx.getApplicationContext();
            if (!isPcMode(ctx)) return; // Tablet Mode stays 100% stock touch-friendly Material Files
            boolean dark = isDarkTheme(ctx);
            int canvasBg = dark ? Color.parseColor("#FF1B1D20") : Color.parseColor("#FFFFFFFF");
            int pillBg = dark ? Color.parseColor("#16FFFFFF") : Color.parseColor("#0D000000");
            int pillStroke = dark ? Color.parseColor("#18FFFFFF") : Color.parseColor("#14000000");

            // 1. Canvas neutral Sequoia / Libadwaita surfaces
            if (persistBar != null) persistBar.setBackgroundColor(canvasBg);
            if (scrollFrame != null) scrollFrame.setBackgroundColor(canvasBg);
            if (swipeRefresh != null) swipeRefresh.setBackgroundColor(canvasBg);
            if (recycler != null) {
                recycler.setBackgroundColor(canvasBg);
                recycler.setPadding(dp(ctx, 8), dp(ctx, 6), dp(ctx, 8), dp(ctx, 30));
                if (recycler instanceof ViewGroup) ((ViewGroup) recycler).setClipToPadding(false);
            }

            // 2. Flat Nautilus Headerbar + hairline bottom divider
            if (appBar != null) {
                appBar.setBackground(makeHeaderSurfaceBg(ctx, dark));
                appBar.setElevation(0f);
                appBar.setStateListAnimator(null);
            }
            if (toolbar instanceof ViewGroup) {
                ViewGroup tb = (ViewGroup) toolbar;
                tb.setBackgroundColor(Color.TRANSPARENT);
                ViewGroup.LayoutParams tlp = tb.getLayoutParams();
                if (tlp != null) {
                    tlp.height = dp(ctx, 44);
                    tb.setLayoutParams(tlp);
                }
                tb.setMinimumHeight(dp(ctx, 44));
                tb.setPadding(dp(ctx, 6), 0, dp(ctx, 6), 0);

                // Hide the vertically clipped subtitle in the 44dp headerbar and mirror it into the Finder Status Bar
                installFinderBottomStatusBar(ctx, tb, scrollFrame, swipeRefresh, dark);

                // Inject Nautilus desktop action pills [ < (Up) | + (New) | Grid/List ] into Toolbar once
                if (tb.findViewWithTag(TAG_MF_HEADER_CONTROLS) == null) {
                    LinearLayout bar = new LinearLayout(ctx);
                    bar.setTag(TAG_MF_HEADER_CONTROLS);
                    bar.setOrientation(LinearLayout.HORIZONTAL);
                    bar.setGravity(Gravity.CENTER_VERTICAL);

                    int btnSize = dp(ctx, 30);
                    int gap = dp(ctx, 5);

                    // Up / Parent directory button (<)
                    NautilusActionButton upBtn = new NautilusActionButton(ctx, NautilusActionButton.TYPE_UP, dark);
                    upBtn.setContentDescription("Ke folder induk");
                    upBtn.setOnClickListener(v -> {
                        try {
                            XposedHelpers.callMethod(frag, "f0");
                            Object vm = XposedHelpers.callMethod(frag, "l0");
                            if (vm != null) XposedHelpers.callMethod(vm, "i");
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + " Nautilus Up click err: " + t);
                        }
                    });
                    LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(btnSize, btnSize);
                    uLp.setMarginEnd(gap);
                    bar.addView(upBtn, uLp);

                    // New Folder / File button (+) replacing mobile floating FAB
                    NautilusActionButton newBtn = new NautilusActionButton(ctx, NautilusActionButton.TYPE_NEW, dark);
                    newBtn.setContentDescription("Buat Folder atau Berkas Baru");
                    newBtn.setOnClickListener(v -> {
                        try {
                            PopupMenu pm = new PopupMenu(ctx, v);
                            pm.getMenu().add(0, 1, 0, "Folder Baru");
                            pm.getMenu().add(0, 2, 1, "Berkas Baru");
                            pm.setOnMenuItemClickListener((MenuItem item) -> {
                                try {
                                    Class<?> us1Cls = XposedHelpers.findClass("us1", cl);
                                    if (item.getItemId() == 1) {
                                        Object dlg = XposedHelpers.newInstance(XposedHelpers.findClass("ad0", cl));
                                        XposedHelpers.callStaticMethod(us1Cls, "N", dlg, frag);
                                    } else if (item.getItemId() == 2) {
                                        Object dlg = XposedHelpers.newInstance(XposedHelpers.findClass("cd0", cl));
                                        XposedHelpers.callStaticMethod(us1Cls, "N", dlg, frag);
                                    }
                                    return true;
                                } catch (Throwable t) {
                                    XposedBridge.log(TAG + " Nautilus New dialog err: " + t);
                                    return false;
                                }
                            });
                            pm.show();
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + " Nautilus New menu err: " + t);
                        }
                    });
                    LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(btnSize, btnSize);
                    nLp.setMarginEnd(gap);
                    bar.addView(newBtn, nLp);

                    // 1-Tap Grid <-> List view switcher
                    int initIcon = (sLastMfSpanArg <= 1) ? NautilusActionButton.TYPE_VIEW_GRID : NautilusActionButton.TYPE_VIEW_LIST;
                    NautilusActionButton viewBtn = new NautilusActionButton(ctx, initIcon, dark);
                    viewBtn.setContentDescription("Ganti Tampilan Grid / Daftar");
                    sViewToggleBtn = viewBtn;
                    viewBtn.setOnClickListener(v -> {
                        try {
                            Object vm = XposedHelpers.callMethod(frag, "l0");
                            Class<?> nc1Cls = XposedHelpers.findClass("nc1", cl);
                            if (vm != null && nc1Cls != null) {
                                boolean currentlyList = (sLastMfSpanArg <= 1);
                                Object target = XposedHelpers.getStaticObjectField(nc1Cls, currentlyList ? "d" : "c");
                                XposedHelpers.callMethod(vm, "n", target);
                                viewBtn.setIconType(currentlyList ? NautilusActionButton.TYPE_VIEW_LIST : NautilusActionButton.TYPE_VIEW_GRID);
                            }
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + " Nautilus View toggle err: " + t);
                        }
                    });
                    LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(btnSize, btnSize);
                    vLp.setMarginEnd(gap);
                    bar.addView(viewBtn, vLp);

                    // 4th Nautilus Desktop Button: macOS Quick Look (Eye preview icon)
                    NautilusActionButton qlBtn = new NautilusActionButton(ctx, NautilusActionButton.TYPE_QUICKLOOK, dark);
                    qlBtn.setContentDescription("Quick Look (Pratinjau Cepat)");
                    qlBtn.setOnClickListener(v -> triggerQuickLookForActiveContext(ctx));
                    LinearLayout.LayoutParams qlLp = new LinearLayout.LayoutParams(btnSize, btnSize);
                    qlLp.setMarginEnd(dp(ctx, 2));
                    bar.addView(qlBtn, qlLp);

                    // Place cleanly at right side of toolbar title area using reflection-free LayoutParams compatible with Toolbar
                    try {
                        Class<?> tbLpCls = XposedHelpers.findClassIfExists("androidx.appcompat.widget.Toolbar$LayoutParams", cl);
                        ViewGroup.LayoutParams lp;
                        if (tbLpCls != null) {
                            lp = (ViewGroup.LayoutParams) tbLpCls.getConstructor(int.class, int.class, int.class)
                                    .newInstance(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                                            Gravity.END | Gravity.CENTER_VERTICAL);
                        } else {
                            lp = new ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        }
                        tb.addView(bar, lp);
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + " Nautilus bar addView err: " + t);
                    }
                }
            }

            // 3. Nautilus GTK4 Pathbar Pill container on BreadcrumbLayout
            if (breadcrumb instanceof ViewGroup) {
                breadcrumb.setBackgroundColor(Color.TRANSPARENT);
                breadcrumb.setPadding(dp(ctx, 10), dp(ctx, 2), dp(ctx, 10), dp(ctx, 6));
                ViewGroup.LayoutParams blp = breadcrumb.getLayoutParams();
                if (blp != null) {
                    blp.height = dp(ctx, 38);
                    breadcrumb.setLayoutParams(blp);
                }
                Object innerObj = null;
                try { innerObj = XposedHelpers.getObjectField(breadcrumb, "x"); } catch (Throwable ignored) {}
                if (innerObj instanceof View) {
                    View inner = (View) innerObj;
                    inner.setBackground(makePillBg(ctx, pillBg, pillStroke, 8f));
                    inner.setPadding(dp(ctx, 4), dp(ctx, 2), dp(ctx, 4), dp(ctx, 2));
                }
            }

            // 4. Hide mobile floating '+' FAB (action moved cleanly to Nautilus Headerbar '+')
            if (speedDial != null) {
                speedDial.setVisibility(View.GONE);
                if (speedDial.getParent() instanceof View && !speedDial.getParent().equals(persistBar)) {
                    ((View) speedDial.getParent()).setVisibility(View.GONE);
                }
            }

            // 5. Style Persistent or Slide-out Left Sidebar (NavigationFrameLayout)
            View drawerHost = (persistDrawer != null) ? persistDrawer : stdDrawer;
            if (drawerHost instanceof ViewGroup) {
                View navFrame = findByIdName(drawerHost, ctx.getResources(), "navigationFragment");
                if (navFrame != null) {
                    navFrame.setBackground(makeSidebarSurfaceBg(ctx, dark));
                    navFrame.setElevation(0f);
                    ViewGroup.LayoutParams nlp = navFrame.getLayoutParams();
                    if (nlp != null && persistDrawer != null) {
                        nlp.width = dp(ctx, 206);
                        navFrame.setLayoutParams(nlp);
                    }
                }
            }

            // Auto-open persistent sidebar once on fresh desktop launch
            if (persistDrawer != null && !sPersistentSidebarOpenedOnce) {
                sPersistentSidebarOpenedOnce = true;
                try {
                    Class<?> pr3Cls = XposedHelpers.findClassIfExists("pr3", cl);
                    if (pr3Cls != null) {
                        Object setting = XposedHelpers.getStaticObjectField(pr3Cls, "c");
                        if (setting != null) {
                            XposedHelpers.callMethod(setting, "L", Boolean.TRUE);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " applyNautilusChrome err: " + t);
        }
    }

    private void hookMaterialFilesFinderGrid(ClassLoader cl) {
        // 0. Unlock native PersistentDrawerLayout (res/layout-sw600dp-land-v13) in Landscape PC Mode & Freeform!
        //    TB321FU base is sw582dp (<600dp) and Freeform is ~524-670dp wide; bumping smallestScreenWidthDp -> 600
        //    strictly when landscape & width >= 480dp unlocks split-pane Nautilus sidebar without changing DPI/scaling.
        try {
            XposedHelpers.findAndHookMethod(Activity.class, "attachBaseContext", Context.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.thisObject == null || !param.thisObject.getClass().getName().endsWith("FileListActivity")) return;
                        if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Context)) return;
                        Context base = (Context) param.args[0];
                        sMfAppContext = base.getApplicationContext();
                        if (!isPcMode(base)) return;
                        Configuration orig = base.getResources().getConfiguration();
                        if (shouldEnablePersistentSidebar(orig) && orig.smallestScreenWidthDp < 600) {
                            Configuration mod = new Configuration(orig);
                            mod.smallestScreenWidthDp = 600;
                            param.args[0] = base.createConfigurationContext(mod);
                        }
                    } catch (Throwable ignored) {}
                }
            });
            XposedBridge.hookAllMethods(Resources.class, "updateConfiguration", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (sMfAppContext == null || !isPcMode(sMfAppContext)) return;
                        if (param.args != null && param.args.length > 0 && param.args[0] instanceof Configuration) {
                            Configuration cfg = (Configuration) param.args[0];
                            if (shouldEnablePersistentSidebar(cfg) && cfg.smallestScreenWidthDp < 600) {
                                cfg.smallestScreenWidthDp = 600;
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });
            XposedBridge.log(TAG + ": Hooked PC-Mode-Only sw600dp-land Persistent Sidebar unlock for Material Files");
        } catch (Throwable t) {
            XposedBridge.log(TAG + " sw600dp-land hook err: " + t);
        }

        // 0b. Keep mobile floating SpeedDial FAB hidden strictly in PC Mode (restored in Tablet Mode)
        try {
            Class<?> sdCls = XposedHelpers.findClassIfExists("me.zhanghai.android.files.ui.ThemedSpeedDialView", cl);
            if (sdCls != null) {
                XposedHelpers.findAndHookMethod(View.class, "setVisibility", int.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (sdCls.isInstance(param.thisObject) && param.args != null && param.args.length > 0) {
                            Context vCtx = ((View) param.thisObject).getContext();
                            if (!isPcMode(vCtx)) return;
                            if (!Integer.valueOf(View.GONE).equals(param.args[0])) {
                                param.args[0] = View.GONE;
                            }
                        }
                    }
                });
            }
        } catch (Throwable ignored) {}

        // 0b2. Intercept Toolbar.setSubtitle in PC Mode so the 44dp Nautilus headerbar stays
        //      clean single-line and live item count flows directly into the Finder Bottom Status Bar.
        try {
            Class<?> tbCls = XposedHelpers.findClassIfExists("androidx.appcompat.widget.Toolbar", cl);
            if (tbCls != null) {
                XposedHelpers.findAndHookMethod(tbCls, "setSubtitle", CharSequence.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            View v = (View) param.thisObject;
                            if (v == null || !isPcMode(v.getContext())) return;
                            CharSequence cs = (CharSequence) param.args[0];
                            String txt = (cs != null) ? cs.toString().trim() : "";
                            if (!txt.isEmpty()) {
                                sLastMfSubtitle = txt;
                                TextView sb = sFinderStatusBar;
                                if (sb != null) {
                                    sb.post(() -> sb.setText(buildFinderStatusText(sLastMfSubtitle, formatAvailableStorageGb())));
                                }
                            }
                            param.args[0] = null;
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked Toolbar.setSubtitle (clean 44dp headerbar -> Finder Status Bar)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " Toolbar.setSubtitle hook err: " + t);
        }

        // 0c. Style BreadcrumbLayout segments as Nautilus GTK4 Pathbar Pills (PC Mode only)
        try {
            Class<?> bcCls = XposedHelpers.findClassIfExists("me.zhanghai.android.files.filelist.BreadcrumbLayout", cl);
            if (bcCls != null) {
                XposedBridge.hookAllMethods(bcCls, "setData", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            View bc = (View) param.thisObject;
                            Context ctx = bc.getContext();
                            if (!isPcMode(ctx)) return;
                            boolean dark = isDarkTheme(ctx);
                            Object innerObj = XposedHelpers.getObjectField(bc, "x");
                            if (!(innerObj instanceof LinearLayout)) return;
                            LinearLayout inner = (LinearLayout) innerObj;
                            int count = inner.getChildCount();
                            int activeBg = dark ? Color.parseColor("#2AFFFFFF") : Color.parseColor("#FFFFFFFF");
                            int activeStroke = dark ? Color.parseColor("#24FFFFFF") : Color.parseColor("#18000000");
                            int textActive = dark ? Color.parseColor("#F5FFFFFF") : Color.parseColor("#EB1C1C1E");
                            int textMuted = dark ? Color.parseColor("#A3FFFFFF") : Color.parseColor("#8C1C1C1E");
                            Resources res = ctx.getResources();

                            for (int i = 0; i < count; i++) {
                                View seg = inner.getChildAt(i);
                                if (!(seg instanceof ViewGroup)) continue;
                                boolean isLast = (i == count - 1);
                                seg.setPadding(dp(ctx, 8), dp(ctx, 2), dp(ctx, isLast ? 8 : 3), dp(ctx, 2));
                                seg.setBackground(isLast ? makePillBg(ctx, activeBg, activeStroke, 6f) : null);

                                ViewGroup vg = (ViewGroup) seg;
                                for (int j = 0; j < vg.getChildCount(); j++) {
                                    View ch = vg.getChildAt(j);
                                    if (ch instanceof TextView) {
                                        TextView tv = (TextView) ch;
                                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
                                        tv.setTextColor(isLast ? textActive : textMuted);
                                        tv.setTypeface(null, isLast ? Typeface.BOLD : Typeface.NORMAL);
                                    } else if (ch instanceof ImageView) {
                                        ch.setAlpha(0.45f);
                                    }
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked BreadcrumbLayout.setData (Nautilus GTK4 Pathbar Pills)");
            }
        } catch (Throwable ignored) {}

        // 0d. Style NavigationRecyclerView sidebar container cleanly (padding keeps 8dp rounded pill inset with zero clipping)
        try {
            Class<?> navRvCls = XposedHelpers.findClassIfExists("me.zhanghai.android.files.navigation.NavigationRecyclerView", cl);
            if (navRvCls != null) {
                XposedBridge.hookAllMethods(navRvCls, "onMeasure", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            View rv = (View) param.thisObject;
                            Context ctx = rv.getContext();
                            if (!isPcMode(ctx)) return;
                            int padH = dp(ctx, 8);
                            if (rv.getPaddingLeft() != padH || rv.getPaddingRight() != padH) {
                                rv.setPadding(padH, dp(ctx, 8), padH, dp(ctx, 12));
                            }
                            rv.setBackgroundColor(Color.TRANSPARENT);
                        } catch (Throwable ignored) {}
                    }
                });
            }
        } catch (Throwable ignored) {}

        // 1. Track GridLayoutManager spanCount changes so we only override Grid Mode (>=2), never List Mode (1)
        try {
            Class<?> glmCls = XposedHelpers.findClassIfExists("androidx.recyclerview.widget.GridLayoutManager", cl);
            if (glmCls != null) {
                for (String mName : new String[]{"t1", "setSpanCount"}) {
                    try {
                        XposedHelpers.findAndHookMethod(glmCls, mName, int.class, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                if (param.args != null && param.args.length > 0 && param.args[0] instanceof Integer) {
                                    sLastMfSpanArg = (Integer) param.args[0];
                                    NautilusActionButton vb = sViewToggleBtn;
                                    if (vb != null) {
                                        vb.post(() -> vb.setIconType(sLastMfSpanArg <= 1
                                                ? NautilusActionButton.TYPE_VIEW_GRID
                                                : NautilusActionButton.TYPE_VIEW_LIST));
                                    }
                                }
                            }
                        });
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}

        // 2. Hook FileListFragment.x (onActivityCreated) for Nautilus chrome + FileListFragment.F0() for Grid columns
        try {
            Class<?> flfCls = XposedHelpers.findClassIfExists("me.zhanghai.android.files.filelist.FileListFragment", cl);
            if (flfCls != null) {
                XposedBridge.hookAllMethods(flfCls, "x", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        applyNautilusChrome(cl, param.thisObject);
                    }
                });

                XposedBridge.hookAllMethods(flfCls, "F0", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Object frag = param.thisObject;
                            if (sMfAppContext != null && !isPcMode(sMfAppContext)) return;
                            if (sLastMfSpanArg <= 1) return; // List View stays 1 column
                            Object lm = XposedHelpers.getObjectField(frag, "r3");
                            if (lm == null) return;
                            Object resObj = XposedHelpers.callMethod(frag, "n");
                            if (!(resObj instanceof Resources)) return;
                            int widthDp = ((Resources) resObj).getConfiguration().screenWidthDp;
                            if (widthDp <= 0) return;

                            // Subtract open PersistentDrawerLayout sidebar width so grid columns stay balanced
                            int availDp = widthDp;
                            try {
                                Object binding = XposedHelpers.getObjectField(frag, "m3");
                                if (binding != null) {
                                    Object drawer = XposedHelpers.getObjectField(binding, "b");
                                    if (drawer instanceof View) {
                                        View navView = (View) XposedHelpers.callMethod(drawer, "b", 0x00800003 /* Gravity.START */);
                                        if (navView != null && navView.getVisibility() == View.VISIBLE) {
                                            Object nlp = navView.getLayoutParams();
                                            boolean isOpen = nlp != null && Boolean.TRUE.equals(XposedHelpers.getObjectField(nlp, "c"));
                                            if (isOpen) {
                                                float density = ((Resources) resObj).getDisplayMetrics().density;
                                                int sbDp = (navView.getWidth() > 0) ? Math.round(navView.getWidth() / Math.max(1f, density)) : 206;
                                                availDp = Math.max(240, widthDp - sbDp);
                                            }
                                        }
                                    }
                                }
                            } catch (Throwable ignored) {}

                            // Compact macOS Finder / Nautilus grid density for 48x39dp folders (~105dp per cell)
                            int targetSpan = Math.max(3, Math.min(8, (availDp + 40) / 105));
                            try {
                                XposedHelpers.callMethod(lm, "t1", targetSpan);
                            } catch (Throwable ignored) {
                                try { XposedHelpers.callMethod(lm, "setSpanCount", targetSpan); } catch (Throwable ignored2) {}
                            }
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + " MF F0 hook err: " + t);
                        }
                    }
                });
                XposedBridge.log(TAG + ": Hooked FileListFragment.{x,F0} (Nautilus chrome + 3-8 col compact grid)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " MF FileListFragment init err: " + t);
        }

        // 3. Adjust AspectRatioFrameLayout from 1.78 -> 1.82 (compact vertical tile height around 48x39dp Finder folder)
        try {
            Class<?> arCls = XposedHelpers.findClassIfExists("me.zhanghai.android.files.ui.AspectRatioFrameLayout", cl);
            if (arCls != null) {
                XposedBridge.hookAllMethods(arCls, "onMeasure", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            if (param.thisObject instanceof View && !isPcMode(((View) param.thisObject).getContext())) return;
                            float cur = XposedHelpers.getFloatField(param.thisObject, "c");
                            if (cur > 1.50f && cur < 1.95f && Math.abs(cur - 1.82f) > 0.01f) {
                                XposedHelpers.setFloatField(param.thisObject, "c", 1.82f);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked AspectRatioFrameLayout (1.78 -> 1.82 compact Finder ratio)");
            }
        } catch (Throwable ignored) {}

        // 4. Polish ALL 3 row/tile types synchronously before first onMeasure:
        //    (a) Grid tiles (VERTICAL, 48x39dp folders + rounded Nautilus card + macOS Blue selection pill)
        //    (b) Sidebar items (HORIZONTAL inside NavigationRecyclerView, 36dp rounded MacTahoe pills)
        //    (c) List items (HORIZONTAL with descriptionText, compact 46dp desktop Finder rows)
        try {
            XposedBridge.hookAllMethods(LinearLayout.class, "onMeasure", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        View root = (View) param.thisObject;
                        if (root == null || !root.getClass().getName().contains("CheckableForegroundLinearLayout")) return;
                        LinearLayout ll = (LinearLayout) root;
                        Context ctx = ll.getContext();
                        if (!isPcMode(ctx)) return;
                        Resources res = ctx.getResources();
                        boolean dark = isDarkTheme(ctx);
                        int selPill = dark ? Color.parseColor("#3A0A84FF") : Color.parseColor("#24007AFF");
                        int prsPill = dark ? Color.parseColor("#16FFFFFF") : Color.parseColor("#0C000000");

                        // --- (a) GRID ITEM ---
                        if (ll.getOrientation() == LinearLayout.VERTICAL) {
                            View dirThumb = findByIdName(ll, res, "directoryThumbnailImage");
                            if (dirThumb == null) return;

                            if (!Boolean.TRUE.equals(ll.getTag(TAG_MF_GRID_POLISHED))) {
                                ll.setTag(TAG_MF_GRID_POLISHED, Boolean.TRUE);
                                ll.setBackground(makeSelectablePillBg(ctx, selPill, prsPill, 10f));
                                ll.setPadding(dp(ctx, 2), dp(ctx, 2), dp(ctx, 2), dp(ctx, 2));

                                // Compact macOS Finder folder proportions (48x39dp centered icon)
                                View arFrame = ll.getChildAt(0);
                                if (arFrame != null && arFrame.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                                    ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) arFrame.getLayoutParams();
                                    mlp.topMargin = dp(ctx, 4);
                                    mlp.setMarginStart(dp(ctx, 4));
                                    mlp.setMarginEnd(dp(ctx, 4));
                                    arFrame.setLayoutParams(mlp);
                                }
                                FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(
                                        dp(ctx, 48), dp(ctx, 39), Gravity.CENTER);
                                dirThumb.setPadding(0, 0, 0, 0);
                                dirThumb.setLayoutParams(dLp);

                                // Soften clunky wireframe thumbnailOutlineView into subtle rounded Nautilus file card
                                View outline = findByIdName(ll, res, "thumbnailOutlineView");
                                if (outline != null) {
                                    int cardBg = dark ? Color.parseColor("#10FFFFFF") : Color.parseColor("#08000000");
                                    int cardStroke = dark ? Color.parseColor("#18FFFFFF") : Color.parseColor("#14000000");
                                    outline.setBackground(makePillBg(ctx, cardBg, cardStroke, 10f));
                                }

                                // Compact bottom label row
                                View bottomRow = ll.getChildCount() > 1 ? ll.getChildAt(1) : null;
                                if (bottomRow instanceof LinearLayout) {
                                    ViewGroup.LayoutParams blp = bottomRow.getLayoutParams();
                                    if (blp != null) {
                                        blp.height = dp(ctx, 32);
                                        if (blp instanceof ViewGroup.MarginLayoutParams) {
                                            ((ViewGroup.MarginLayoutParams) blp).bottomMargin = dp(ctx, 2);
                                        }
                                        bottomRow.setLayoutParams(blp);
                                    }
                                    LinearLayout br = (LinearLayout) bottomRow;
                                    br.setPadding(dp(ctx, 3), 0, dp(ctx, 1), 0);
                                    for (int i = 0; i < br.getChildCount(); i++) {
                                        View ch = br.getChildAt(i);
                                        String nm = idName(res, ch.getId());
                                        if ("iconLayout".equals(nm)) {
                                            ViewGroup.LayoutParams ilp = ch.getLayoutParams();
                                            ilp.width = dp(ctx, 18);
                                            ilp.height = dp(ctx, 18);
                                            ch.setPadding(dp(ctx, 1), dp(ctx, 1), dp(ctx, 1), dp(ctx, 1));
                                            ch.setLayoutParams(ilp);
                                        } else if (ch instanceof TextView) {
                                            TextView tv = (TextView) ch;
                                            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.0f);
                                            tv.setGravity(Gravity.CENTER);
                                            tv.setMaxLines(2);
                                            tv.setPadding(dp(ctx, 2), 0, dp(ctx, 2), 0);
                                        } else if (ch.getClass().getSimpleName().contains("ImageButton")) {
                                            ViewGroup.LayoutParams mlp2 = ch.getLayoutParams();
                                            mlp2.width = dp(ctx, 18);
                                            mlp2.height = dp(ctx, 26);
                                            if (mlp2 instanceof ViewGroup.MarginLayoutParams) {
                                                ((ViewGroup.MarginLayoutParams) mlp2).setMarginEnd(0);
                                            }
                                            ch.setPadding(dp(ctx, 1), dp(ctx, 2), dp(ctx, 1), dp(ctx, 2));
                                            ch.setAlpha(0.50f);
                                            ch.setLayoutParams(mlp2);
                                        }
                                    }
                                }
                            }

                            View iconLayout = findByIdName(ll, res, "iconLayout");
                            if (iconLayout != null) {
                                int wantVis = (dirThumb.getVisibility() == View.VISIBLE) ? View.GONE : View.VISIBLE;
                                if (iconLayout.getVisibility() != wantVis) {
                                    iconLayout.setVisibility(wantVis);
                                }
                            }
                            return;
                        }

                        // --- (b) NAUTILUS SIDEBAR ITEM (inside NavigationRecyclerView) ---
                        Object parent = ll.getParent();
                        if (parent != null && parent.getClass().getName().contains("NavigationRecyclerView")) {
                            int rowH = dp(ctx, 38);
                            if (!Boolean.TRUE.equals(ll.getTag(TAG_MF_NAV_POLISHED))) {
                                ll.setTag(TAG_MF_NAV_POLISHED, Boolean.TRUE);
                                ll.setBackground(makeSelectablePillBg(ctx, selPill, prsPill, 8f));
                                ll.setPadding(dp(ctx, 10), dp(ctx, 2), dp(ctx, 10), dp(ctx, 2));
                                ll.setMinimumHeight(rowH);
                                ViewGroup.LayoutParams lp = ll.getLayoutParams();
                                if (lp != null) {
                                    lp.height = rowH;
                                    if (lp instanceof ViewGroup.MarginLayoutParams) {
                                        ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                                        mlp.setMarginStart(0);
                                        mlp.setMarginEnd(0);
                                        mlp.topMargin = dp(ctx, 1);
                                        mlp.bottomMargin = dp(ctx, 1);
                                    }
                                    ll.setLayoutParams(lp);
                                }
                                View navIcon = findByIdName(ll, res, "iconImage");
                                if (navIcon != null && navIcon.getLayoutParams() != null) {
                                    ViewGroup.LayoutParams ilp = navIcon.getLayoutParams();
                                    ilp.width = dp(ctx, 18);
                                    ilp.height = dp(ctx, 18);
                                    if (ilp instanceof ViewGroup.MarginLayoutParams) {
                                        ((ViewGroup.MarginLayoutParams) ilp).setMarginEnd(dp(ctx, 10));
                                    }
                                    navIcon.setLayoutParams(ilp);
                                }
                                View title = findByIdName(ll, res, "titleText");
                                if (title instanceof TextView) {
                                    ((TextView) title).setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f);
                                }
                                View sub = findByIdName(ll, res, "subtitleText");
                                if (sub instanceof TextView) {
                                    ((TextView) sub).setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.2f);
                                    sub.setAlpha(0.62f);
                                }
                            }
                            if (param.args != null && param.args.length >= 2) {
                                param.args[1] = View.MeasureSpec.makeMeasureSpec(rowH, View.MeasureSpec.EXACTLY);
                            }
                            return;
                        }

                        // --- (c) DESKTOP FILE LIST ITEM (HORIZONTAL, compact 46dp Finder row) ---
                        View desc = findByIdName(ll, res, "descriptionText");
                        if (desc != null) {
                            int listH = dp(ctx, 46);
                            if (!Boolean.TRUE.equals(ll.getTag(TAG_MF_LIST_POLISHED))) {
                                ll.setTag(TAG_MF_LIST_POLISHED, Boolean.TRUE);
                                ll.setBackground(makeSelectablePillBg(ctx, selPill, prsPill, 8f));
                                ll.setPadding(dp(ctx, 6), dp(ctx, 2), dp(ctx, 4), dp(ctx, 2));
                                ll.setMinimumHeight(listH);
                                ViewGroup.LayoutParams lp = ll.getLayoutParams();
                                if (lp != null) {
                                    lp.height = listH;
                                    if (lp instanceof ViewGroup.MarginLayoutParams) {
                                        ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                                        mlp.setMarginStart(0);
                                        mlp.setMarginEnd(0);
                                        mlp.topMargin = dp(ctx, 1);
                                        mlp.bottomMargin = dp(ctx, 1);
                                    }
                                    ll.setLayoutParams(lp);
                                }
                                View iconLay = findByIdName(ll, res, "iconLayout");
                                if (iconLay != null && iconLay.getLayoutParams() != null) {
                                    ViewGroup.LayoutParams ilp = iconLay.getLayoutParams();
                                    ilp.width = dp(ctx, 34);
                                    ilp.height = dp(ctx, 34);
                                    if (ilp instanceof ViewGroup.MarginLayoutParams) {
                                        ((ViewGroup.MarginLayoutParams) ilp).setMarginStart(dp(ctx, 2));
                                        ((ViewGroup.MarginLayoutParams) ilp).setMarginEnd(dp(ctx, 10));
                                    }
                                    iconLay.setPadding(dp(ctx, 2), dp(ctx, 2), dp(ctx, 2), dp(ctx, 2));
                                    iconLay.setLayoutParams(ilp);
                                }
                                View name = findByIdName(ll, res, "nameText");
                                if (name instanceof TextView) {
                                    ((TextView) name).setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.0f);
                                }
                                if (desc instanceof TextView) {
                                    ((TextView) desc).setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.0f);
                                    desc.setAlpha(0.62f);
                                }
                                View menuBtn = findByIdName(ll, res, "menuButton");
                                if (menuBtn != null) {
                                    menuBtn.setAlpha(0.50f);
                                }
                            }
                            if (param.args != null && param.args.length >= 2) {
                                param.args[1] = View.MeasureSpec.makeMeasureSpec(listH, View.MeasureSpec.EXACTLY);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });
            XposedBridge.log(TAG + ": Hooked LinearLayout.onMeasure (Nautilus Grid/List/Sidebar zero-flash styling)");
        } catch (Throwable ignored) {}

        // 5. Material Files Adapter hook (d91.w + d91.m): Mouse Right-Click Context Menu + Quick Look target tracking
        try {
            Class<?> adapterCls = XposedHelpers.findClassIfExists("d91", cl);
            if (adapterCls != null) {
                XposedBridge.hookAllMethods(adapterCls, "w", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            sCurrentMfAdapterRef = new WeakReference<>(param.thisObject);
                            if (param.args != null && param.args.length > 0 && param.args[0] instanceof List<?>) {
                                sCurrentMfFileItems = new ArrayList<>((List<?>) param.args[0]);
                            }
                        } catch (Throwable ignored) {}
                    }
                });

                XposedBridge.hookAllMethods(adapterCls, "m", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (param.args == null || param.args.length < 2) return;
                            Object holder = param.args[0];
                            int pos = ((Integer) param.args[1]);
                            View itemView = extractViewHolderItemView(holder);
                            if (itemView == null || !isPcMode(itemView.getContext())) return;

                            List<?> list = sCurrentMfFileItems;
                            File f = null;
                            if (list != null && pos >= 0 && pos < list.size()) {
                                f = extractFileFromFileItem(list.get(pos));
                            }
                            itemView.setTag(TAG_MF_FILE_OBJ, f);
                            wireFinderItemContextAndHover(itemView);
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked FileListAdapter (d91.{w,m}) for Right-Click Context Menu & Quick Look");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " FileListAdapter hook err: " + t);
        }

        // 6. Track FileListActivity & enable Spacebar Quick Look strictly inside Material Files (PC Mode only)
        try {
            Class<?> flaCls = XposedHelpers.findClassIfExists("me.zhanghai.android.files.filelist.FileListActivity", cl);
            if (flaCls != null) {
                XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (flaCls.isInstance(param.thisObject)) {
                            sCurrentMfActivityRef = new WeakReference<>((Activity) param.thisObject);
                        }
                    }
                });
                XposedHelpers.findAndHookMethod(Activity.class, "dispatchKeyEvent", KeyEvent.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            if (!flaCls.isInstance(param.thisObject)) return;
                            Activity act = (Activity) param.thisObject;
                            if (!isPcMode(act)) return;
                            KeyEvent ev = (KeyEvent) param.args[0];
                            if (ev == null || ev.getKeyCode() != KeyEvent.KEYCODE_SPACE) return;
                            if (act.getCurrentFocus() instanceof EditText) return;
                            if (ev.getAction() == KeyEvent.ACTION_DOWN && ev.getRepeatCount() == 0) {
                                Dialog active = sActiveQuickLookDialog;
                                if (active != null && active.isShowing()) {
                                    active.dismiss();
                                } else {
                                    triggerQuickLookForActiveContext(act);
                                }
                            }
                            param.setResult(Boolean.TRUE);
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked FileListActivity Spacebar Quick Look toggle");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + " FileListActivity Quick Look hook err: " + t);
        }
    }

    /** Crisp vector macOS / GNOME Nautilus headerbar action button (Up, New+, Grid/List, Quick Look). */
    private static class NautilusActionButton extends View {
        static final int TYPE_UP = 0;
        static final int TYPE_NEW = 1;
        static final int TYPE_VIEW_GRID = 2;
        static final int TYPE_VIEW_LIST = 3;
        static final int TYPE_QUICKLOOK = 4;

        private final Paint strokeP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private int iconType;
        private final boolean dark;

        NautilusActionButton(Context c, int type, boolean dark) {
            super(c);
            this.iconType = type;
            this.dark = dark;
            setClickable(true);
            setFocusable(true);
            int bgNorm = dark ? Color.parseColor("#14FFFFFF") : Color.parseColor("#0B000000");
            int bgPress = dark ? Color.parseColor("#28FFFFFF") : Color.parseColor("#18000000");
            int stroke = dark ? Color.parseColor("#1CFFFFFF") : Color.parseColor("#14000000");
            StateListDrawable sld = new StateListDrawable();
            sld.addState(new int[]{android.R.attr.state_pressed}, makePillBg(c, bgPress, stroke, 7f));
            sld.addState(new int[]{android.R.attr.state_hovered}, makePillBg(c, bgPress, stroke, 7f));
            sld.addState(new int[]{}, makePillBg(c, bgNorm, stroke, 7f));
            setBackground(sld);

            int fg = dark ? Color.parseColor("#E6FFFFFF") : Color.parseColor("#D91C1C1E");
            strokeP.setColor(fg);
            strokeP.setStyle(Paint.Style.STROKE);
            strokeP.setStrokeCap(Paint.Cap.ROUND);
            strokeP.setStrokeJoin(Paint.Join.ROUND);
            fillP.setColor(fg);
            fillP.setStyle(Paint.Style.FILL);
        }

        void setIconType(int type) {
            if (this.iconType != type) {
                this.iconType = type;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            float cx = w * 0.5f, cy = h * 0.5f;
            strokeP.setStrokeWidth(Math.max(2f, s * 0.068f));

            if (iconType == TYPE_UP) {
                // Crisp chevron left (<)
                float dx = s * 0.14f, dy = s * 0.20f;
                canvas.drawLine(cx + dx * 0.55f, cy - dy, cx - dx * 0.85f, cy, strokeP);
                canvas.drawLine(cx - dx * 0.85f, cy, cx + dx * 0.55f, cy + dy, strokeP);
            } else if (iconType == TYPE_NEW) {
                // Crisp plus (+)
                float r = s * 0.21f;
                canvas.drawLine(cx - r, cy, cx + r, cy, strokeP);
                canvas.drawLine(cx, cy - r, cx, cy + r, strokeP);
            } else if (iconType == TYPE_VIEW_GRID) {
                // 2x2 rounded grid squares
                float box = s * 0.17f;
                float gap = s * 0.07f;
                float cr = box * 0.28f;
                float x0 = cx - box - gap * 0.5f;
                float x1 = cx + gap * 0.5f;
                float y0 = cy - box - gap * 0.5f;
                float y1 = cy + gap * 0.5f;
                rf.set(x0, y0, x0 + box, y0 + box); canvas.drawRoundRect(rf, cr, cr, strokeP);
                rf.set(x1, y0, x1 + box, y0 + box); canvas.drawRoundRect(rf, cr, cr, strokeP);
                rf.set(x0, y1, x0 + box, y1 + box); canvas.drawRoundRect(rf, cr, cr, strokeP);
                rf.set(x1, y1, x1 + box, y1 + box); canvas.drawRoundRect(rf, cr, cr, strokeP);
            } else if (iconType == TYPE_QUICKLOOK) {
                // macOS Quick Look eye icon
                float rx = s * 0.28f;
                float ry = s * 0.19f;
                Path eye = new Path();
                eye.moveTo(cx - rx, cy);
                eye.quadTo(cx, cy - ry * 1.45f, cx + rx, cy);
                eye.quadTo(cx, cy + ry * 1.45f, cx - rx, cy);
                canvas.drawPath(eye, strokeP);
                canvas.drawCircle(cx, cy, s * 0.085f, fillP);
            } else {
                // 3 horizontal list bars
                float xL = cx - s * 0.22f, xR = cx + s * 0.22f;
                float dy = s * 0.15f;
                canvas.drawLine(xL, cy - dy, xR, cy - dy, strokeP);
                canvas.drawLine(xL, cy, xR, cy, strokeP);
                canvas.drawLine(xL, cy + dy, xR, cy + dy, strokeP);
            }
        }
    }

    /** Crisp vector macOS Finder icon (squircle blue/silver split face + live running dot). */
    private static class FinderDockIcon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokeP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bgRect = new RectF();
        private final Path clipPath = new Path();
        private final Path rightFace = new Path();
        private final Path smilePath = new Path();
        private boolean running = false;

        FinderDockIcon(Context c) {
            super(c);
            strokeP.setStyle(Paint.Style.STROKE);
            strokeP.setStrokeCap(Paint.Cap.ROUND);
            strokeP.setStrokeJoin(Paint.Join.ROUND);
        }

        void setRunning(boolean isRunning) {
            if (this.running != isRunning) {
                this.running = isRunning;
                postInvalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float dotReserve = h * 0.11f;
            float iconH = h - dotReserve;
            float pad = Math.min(w, iconH) * 0.05f;
            float s = Math.min(w, iconH) - 2f * pad;
            float ox = (w - s) / 2f;
            float oy = (iconH - s) / 2f;
            float cr = s * 0.23f;

            bgRect.set(ox, oy, ox + s, oy + s);
            clipPath.reset();
            clipPath.addRoundRect(bgRect, cr, cr, Path.Direction.CW);

            canvas.save();
            canvas.clipPath(clipPath);

            // Left blue half gradient
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(ox, oy, ox, oy + s,
                    Color.parseColor("#49B6FF"), Color.parseColor("#166BFF"), Shader.TileMode.CLAMP));
            canvas.drawRect(bgRect, p);

            // Right silver-white half with Finder nose curve
            rightFace.reset();
            rightFace.moveTo(ox + s * 0.54f, oy);
            rightFace.lineTo(ox + s, oy);
            rightFace.lineTo(ox + s, oy + s);
            rightFace.lineTo(ox + s * 0.56f, oy + s);
            rightFace.cubicTo(ox + s * 0.48f, oy + s * 0.78f, ox + s * 0.47f, oy + s * 0.64f, ox + s * 0.55f, oy + s * 0.58f);
            rightFace.lineTo(ox + s * 0.45f, oy + s * 0.58f);
            rightFace.cubicTo(ox + s * 0.44f, oy + s * 0.34f, ox + s * 0.48f, oy + s * 0.16f, ox + s * 0.54f, oy);
            rightFace.close();
            p.setShader(new LinearGradient(ox + s * 0.5f, oy, ox + s, oy + s,
                    Color.parseColor("#F5F9FF"), Color.parseColor("#D5E4FF"), Shader.TileMode.CLAMP));
            canvas.drawPath(rightFace, p);
            p.setShader(null);

            // Subtle nose contour line
            strokeP.setColor(Color.parseColor("#3510386B"));
            strokeP.setStrokeWidth(Math.max(1.2f, s * 0.025f));
            canvas.drawPath(rightFace, strokeP);

            // Two vertical rounded Finder eyes
            p.setColor(Color.parseColor("#1C2536"));
            float eyeW = s * 0.068f;
            float eyeH = s * 0.145f;
            float eyeY = oy + s * 0.30f;
            canvas.drawRoundRect(new RectF(ox + s * 0.25f, eyeY, ox + s * 0.25f + eyeW, eyeY + eyeH),
                    eyeW * 0.5f, eyeW * 0.5f, p);
            canvas.drawRoundRect(new RectF(ox + s * 0.68f, eyeY, ox + s * 0.68f + eyeW, eyeY + eyeH),
                    eyeW * 0.5f, eyeW * 0.5f, p);

            // Classic Finder smile arc
            smilePath.reset();
            smilePath.moveTo(ox + s * 0.23f, oy + s * 0.68f);
            smilePath.cubicTo(ox + s * 0.38f, oy + s * 0.84f, ox + s * 0.62f, oy + s * 0.84f, ox + s * 0.77f, oy + s * 0.68f);
            strokeP.setColor(Color.parseColor("#1C2536"));
            strokeP.setStrokeWidth(Math.max(2f, s * 0.058f));
            canvas.drawPath(smilePath, strokeP);

            canvas.restore();

            // Crisp outer glass edge
            strokeP.setColor(Color.parseColor("#44FFFFFF"));
            strokeP.setStrokeWidth(Math.max(1f, s * 0.024f));
            canvas.drawRoundRect(bgRect, cr, cr, strokeP);

            // Active macOS Dock indicator dot beneath Finder when Material Files is running
            if (running) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(isDarkTheme(getContext()) ? Color.parseColor("#E6FFFFFF") : Color.parseColor("#CC1D1D1F"));
                float dotR = Math.max(2f, w * 0.055f);
                canvas.drawCircle(w / 2f, h - dotR - 1f, dotR, p);
            }
        }
    }

    // -------------------------------------------------------------------------
    // v2.4.0 Helpers: Unfocused Traffic Lights, Hover Glyphs, Sequoia Tiling,
    // Dock Hover Polish, and Finder Bottom Status Bar
    // -------------------------------------------------------------------------

    private static void applyTrafficLightDrawable(View v, TrafficLightDrawable drawable) {
        if (v == null || drawable == null) return;
        v.setAlpha(1f);
        if (v instanceof ImageView) {
            ImageView iv = (ImageView) v;
            iv.setImageTintList(null);
            iv.setImageDrawable(drawable);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackground(null);
        } else if (v instanceof ViewGroup) {
            v.setBackground(null);
            ViewGroup vg = (ViewGroup) v;
            boolean applied = false;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View ch = vg.getChildAt(i);
                if (ch instanceof ImageView) {
                    ImageView iv = (ImageView) ch;
                    iv.setAlpha(1f);
                    iv.setImageTintList(null);
                    iv.setImageDrawable(drawable);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    iv.setBackground(null);
                    applied = true;
                }
            }
            if (!applied) v.setBackground(drawable);
        } else {
            v.setBackground(drawable);
        }
    }

    private void updateCaptionDecorState(View rootView, Object windowDecoration, boolean focused) {
        LinearLayout cap = findCaptionLinearLayout(rootView);
        if (cap == null) return;
        if (windowDecoration != null) {
            cap.setTag(TAG_WIN_DECOR_REF, new WeakReference<>(windowDecoration));
        }
        Object groupObj = cap.getTag(TAG_TRAFFIC_GROUP);
        Object viewsObj = cap.getTag(TAG_TRAFFIC_VIEWS);
        if (groupObj instanceof TrafficLightDrawable[]) {
            TrafficLightDrawable[] group = (TrafficLightDrawable[]) groupObj;
            boolean dark = isDarkTheme(cap.getContext());
            for (int i = 0; i < group.length; i++) {
                group[i].setFocused(focused);
                group[i].setDark(dark);
                if (viewsObj instanceof View[] && i < ((View[]) viewsObj).length) {
                    applyTrafficLightDrawable(((View[]) viewsObj)[i], group[i]);
                }
            }
        }
    }

    private boolean showSequoiaTilingMenu(LinearLayout caption, View anchor) {
        try {
            Object refObj = caption.getTag(TAG_WIN_DECOR_REF);
            Object wd = (refObj instanceof WeakReference<?>) ? ((WeakReference<?>) refObj).get() : null;
            if (wd == null) return false;
            Context ctx = anchor.getContext();
            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            int sw = dm.widthPixels;
            int sh = dm.heightPixels;
            boolean portrait = sh > sw;
            int topBar = dp(ctx, 30);
            int dockH = dp(ctx, 56);
            int safeH = Math.max(dp(ctx, 320), sh - topBar - dockH);

            PopupMenu pm = new PopupMenu(ctx, anchor);
            if (portrait) {
                pm.getMenu().add(0, 1, 0, "Tile Top Half");
                pm.getMenu().add(0, 2, 1, "Tile Bottom Half");
            } else {
                pm.getMenu().add(0, 1, 0, "Tile Left Half");
                pm.getMenu().add(0, 2, 1, "Tile Right Half");
            }
            pm.getMenu().add(0, 3, 2, "Fill Safe Desktop");
            pm.getMenu().add(0, 4, 3, "Center Window");
            pm.setOnMenuItemClickListener(item -> {
                Rect target;
                int id = item.getItemId();
                int gap = dp(ctx, 8);
                if (id == 1) {
                    target = portrait
                            ? new Rect(gap, topBar + gap, sw - gap, topBar + safeH / 2 - gap / 2)
                            : new Rect(gap, topBar + gap, sw / 2 - gap / 2, topBar + safeH - gap);
                } else if (id == 2) {
                    target = portrait
                            ? new Rect(gap, topBar + safeH / 2 + gap / 2, sw - gap, topBar + safeH - gap)
                            : new Rect(sw / 2 + gap / 2, topBar + gap, sw - gap, topBar + safeH - gap);
                } else if (id == 3) {
                    target = new Rect(gap, topBar + gap, sw - gap, topBar + safeH - gap);
                } else {
                    int cw = (int) (sw * (portrait ? 0.88f : 0.68f));
                    int ch = (int) (safeH * (portrait ? 0.66f : 0.82f));
                    int l = (sw - cw) / 2;
                    int t = topBar + (safeH - ch) / 2;
                    target = new Rect(l, t, l + cw, t + ch);
                }
                applyTaskBoundsViaShell(wd, target);
                return true;
            });
            pm.show();
            return true;
        } catch (Throwable t) {
            XposedBridge.log(TAG + " Sequoia tiling menu err: " + t);
            return false;
        }
    }

    private void applyTaskBoundsViaShell(Object windowDecoration, Rect bounds) {
        try {
            Object taskInfo = XposedHelpers.getObjectField(windowDecoration, "mTaskInfo");
            Object organizer = XposedHelpers.getObjectField(windowDecoration, "mTaskOrganizer");
            if (taskInfo == null || organizer == null) return;
            Object token = XposedHelpers.getObjectField(taskInfo, "token");
            if (token == null) return;
            Class<?> wctCls = XposedHelpers.findClass("android.window.WindowContainerTransaction", organizer.getClass().getClassLoader());
            Object wct = XposedHelpers.newInstance(wctCls);
            XposedHelpers.callMethod(wct, "setWindowingMode", token, 5 /* WINDOWING_MODE_FREEFORM */);
            XposedHelpers.callMethod(wct, "setBounds", token, bounds);
            XposedHelpers.callMethod(organizer, "applyTransaction", wct);
        } catch (Throwable t) {
            XposedBridge.log(TAG + " applyTaskBoundsViaShell err: " + t);
        }
    }

    private static void attachDockHoverPolish(View item, String tooltip) {
        if (item == null) return;
        if (!TextUtils.isEmpty(tooltip)) {
            item.setTooltipText(tooltip);
        }
        if (Boolean.TRUE.equals(item.getTag(TAG_DOCK_HOVER_DONE))) return;
        item.setTag(TAG_DOCK_HOVER_DONE, Boolean.TRUE);
        item.setOnHoverListener((v, ev) -> {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_HOVER_ENTER) {
                v.animate().scaleX(1.15f).scaleY(1.15f).translationY(-dp(v.getContext(), 3)).setDuration(110).start();
            } else if (act == MotionEvent.ACTION_HOVER_EXIT) {
                v.animate().scaleX(1.0f).scaleY(1.0f).translationY(0f).setDuration(110).start();
            }
            return false;
        });
    }

    private static String formatAvailableStorageGb() {
        try {
            StatFs sf = new StatFs("/storage/emulated/0");
            long availBytes = sf.getAvailableBytes();
            double gb = availBytes / (1000.0 * 1000.0 * 1000.0);
            if (gb >= 100.0) return String.format(Locale.US, "%.0f GB tersedia", gb);
            return String.format(Locale.US, "%.1f GB tersedia", gb);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private void installFinderBottomStatusBar(Context ctx, ViewGroup toolbar, View scrollFrame, View swipeRefresh, boolean dark) {
        try {
            // Clear any already-set subtitle on the 44dp Nautilus headerbar
            try {
                Object sub = XposedHelpers.callMethod(toolbar, "getSubtitle");
                if (sub != null && sub.toString().trim().length() > 0) {
                    sLastMfSubtitle = sub.toString().trim();
                }
                XposedHelpers.callMethod(toolbar, "setSubtitle", new Class<?>[]{CharSequence.class}, (Object) null);
            } catch (Throwable ignored) {}

            // Attach strictly inside FrameLayout scrollFrame (bottom-pinned 24dp) so it NEVER fills a CoordinatorLayout
            ViewGroup host = null;
            if (scrollFrame instanceof FrameLayout) {
                host = (FrameLayout) scrollFrame;
            } else if (swipeRefresh != null && swipeRefresh.getParent() instanceof FrameLayout) {
                host = (FrameLayout) swipeRefresh.getParent();
            }
            if (host == null) return;

            TextView statusBar = (TextView) host.findViewWithTag(TAG_MF_STATUS_BAR);
            int barH = dp(ctx, 24);
            if (statusBar == null) {
                statusBar = new TextView(ctx);
                statusBar.setTag(TAG_MF_STATUS_BAR);
                statusBar.setGravity(Gravity.CENTER);
                statusBar.setSingleLine(true);
                statusBar.setEllipsize(TextUtils.TruncateAt.END);
                statusBar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                statusBar.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                statusBar.setPadding(dp(ctx, 12), 0, dp(ctx, 12), 0);
                FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, barH, Gravity.BOTTOM);
                host.addView(statusBar, flp);
            }
            sFinderStatusBar = statusBar;

            int bg = dark ? Color.parseColor("#FF1B1D20") : Color.parseColor("#FFF6F7F9");
            int line = dark ? Color.parseColor("#1DFFFFFF") : Color.parseColor("#16000000");
            GradientDrawable borderLayer = new GradientDrawable();
            borderLayer.setColor(line);
            GradientDrawable fillLayer = new GradientDrawable();
            fillLayer.setColor(bg);
            LayerDrawable topBorderBg = new LayerDrawable(new Drawable[]{borderLayer, fillLayer});
            topBorderBg.setLayerInset(1, 0, Math.max(1, dp(ctx, 1)), 0, 0);
            statusBar.setBackground(topBorderBg);
            statusBar.setTextColor(dark ? Color.parseColor("#99FFFFFF") : Color.parseColor("#99000000"));
            statusBar.setText(buildFinderStatusText(sLastMfSubtitle, formatAvailableStorageGb()));
            statusBar.bringToFront();
        } catch (Throwable ignored) {}
    }

    private static String buildFinderStatusText(CharSequence countText, String freeSpace) {
        String c = (countText != null) ? countText.toString().trim() : "";
        if (!c.isEmpty() && !freeSpace.isEmpty()) return c + "  ·  " + freeSpace;
        return !c.isEmpty() ? c : freeSpace;
    }

    // -------------------------------------------------------------------------
    // v2.5.0 Helpers: Finder Mouse Right-Click Context Menu & macOS Quick Look
    // -------------------------------------------------------------------------

    private static View extractViewHolderItemView(Object holder) {
        if (holder == null) return null;
        Class<?> c = holder.getClass();
        while (c != null && c != Object.class) {
            for (Field f : c.getDeclaredFields()) {
                if (View.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(holder);
                        if (v instanceof View) return (View) v;
                    } catch (Throwable ignored) {}
                }
            }
            c = c.getSuperclass();
        }
        return null;
    }

    private static File extractFileFromFileItem(Object fileItem) {
        if (fileItem == null) return null;
        try {
            Object pathObj = XposedHelpers.getObjectField(fileItem, "c");
            if (pathObj == null) return null;
            try {
                Object fObj = XposedHelpers.callMethod(pathObj, "toFile");
                if (fObj instanceof File) return (File) fObj;
            } catch (Throwable ignored) {}
            String p = pathObj.toString();
            if (p != null && p.startsWith("/")) return new File(p);
        } catch (Throwable ignored) {}
        return null;
    }

    private void wireFinderItemContextAndHover(View itemView) {
        if (Boolean.TRUE.equals(itemView.getTag(TAG_MF_CTX_MENU_WIRED))) return;
        itemView.setTag(TAG_MF_CTX_MENU_WIRED, Boolean.TRUE);

        itemView.setOnHoverListener((v, ev) -> {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_HOVER_ENTER || act == MotionEvent.ACTION_HOVER_MOVE) {
                Object tag = v.getTag(TAG_MF_FILE_OBJ);
                if (tag instanceof File) sLastHoveredFile = (File) tag;
            }
            return false;
        });

        itemView.setOnContextClickListener(v -> {
            if (!isPcMode(v.getContext())) return false;
            return showFinderItemContextMenu(v);
        });

        itemView.setOnGenericMotionListener((v, ev) -> {
            if (!isPcMode(v.getContext())) return false;
            if (ev.getActionMasked() == MotionEvent.ACTION_BUTTON_PRESS
                    && ev.getActionButton() == MotionEvent.BUTTON_SECONDARY) {
                return showFinderItemContextMenu(v);
            }
            return false;
        });
    }

    private boolean showFinderItemContextMenu(View itemView) {
        try {
            Object tag = itemView.getTag(TAG_MF_FILE_OBJ);
            final File file = (tag instanceof File) ? (File) tag : null;
            Context ctx = itemView.getContext();
            PopupMenu pm = new PopupMenu(ctx, itemView);
            if (file != null) {
                pm.getMenu().add(0, 1, 0, "Quick Look (Pratinjau)");
            }
            pm.getMenu().add(0, 2, 1, "Buka");
            pm.getMenu().add(0, 3, 2, "Opsi Berkas Lainnya...");
            pm.setOnMenuItemClickListener(item -> {
                int id = item.getItemId();
                if (id == 1 && file != null) {
                    Activity act = resolveActivity(ctx);
                    if (act != null) showQuickLookDialog(act, file);
                    return true;
                } else if (id == 2) {
                    itemView.performClick();
                    return true;
                } else if (id == 3) {
                    View menuBtn = findByIdName(itemView, ctx.getResources(), "menuButton");
                    if (menuBtn != null) menuBtn.performClick();
                    else itemView.performLongClick();
                    return true;
                }
                return false;
            });
            pm.show();
            return true;
        } catch (Throwable t) {
            XposedBridge.log(TAG + " Finder right-click menu err: " + t);
            return false;
        }
    }

    private static Activity resolveActivity(Context ctx) {
        if (ctx instanceof Activity) return (Activity) ctx;
        WeakReference<Activity> ref = sCurrentMfActivityRef;
        return (ref != null) ? ref.get() : null;
    }

    private void triggerQuickLookForActiveContext(Context ctx) {
        Activity act = resolveActivity(ctx);
        if (act == null || act.isFinishing()) return;
        File target = resolveQuickLookTargetFile();
        if (target == null) {
            Toast.makeText(act, "Pilih atau arahkan kursor ke berkas untuk Quick Look", Toast.LENGTH_SHORT).show();
            return;
        }
        showQuickLookDialog(act, target);
    }

    private static File resolveQuickLookTargetFile() {
        // 1. Selected file in Material Files FileListAdapter.p (FileItemSet)
        try {
            WeakReference<Object> ref = sCurrentMfAdapterRef;
            Object adapter = (ref != null) ? ref.get() : null;
            if (adapter != null) {
                Object sel = XposedHelpers.getObjectField(adapter, "p");
                if (sel instanceof Collection<?>) {
                    for (Object fi : (Collection<?>) sel) {
                        File f = extractFileFromFileItem(fi);
                        if (f != null) return f;
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 2. Last hovered file in the active folder
        if (sLastHoveredFile != null && sLastHoveredFile.exists()) {
            return sLastHoveredFile;
        }

        // 3. First non-empty previewable regular file in the active directory (fallback for 1-tap headerbar Quick Look)
        List<?> items = sCurrentMfFileItems;
        if (items != null) {
            File firstPreviewable = null;
            File firstAny = null;
            for (Object fi : items) {
                File f = extractFileFromFileItem(fi);
                if (f == null || !f.exists()) continue;
                if (firstAny == null) firstAny = f;
                if (f.isFile() && (isImageFile(f) || isPdfFile(f) || isTextFile(f))) {
                    if (f.length() > 0) return f;
                    if (firstPreviewable == null) firstPreviewable = f;
                }
            }
            if (firstPreviewable != null) return firstPreviewable;
            if (firstAny != null) return firstAny;
        }
        return null;
    }

    private static String extOf(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return (dot >= 0 && dot < n.length() - 1) ? n.substring(dot + 1).toLowerCase(Locale.US) : "";
    }

    private static boolean isImageFile(File f) {
        String e = extOf(f);
        return e.equals("png") || e.equals("jpg") || e.equals("jpeg") || e.equals("webp") || e.equals("gif") || e.equals("bmp");
    }

    private static boolean isPdfFile(File f) {
        return "pdf".equals(extOf(f));
    }

    private static boolean isTextFile(File f) {
        String e = extOf(f);
        return e.equals("txt") || e.equals("md") || e.equals("py") || e.equals("java") || e.equals("kt")
                || e.equals("js") || e.equals("ts") || e.equals("json") || e.equals("xml") || e.equals("sh")
                || e.equals("yml") || e.equals("yaml") || e.equals("csv") || e.equals("log") || e.equals("ini")
                || e.equals("prop") || e.equals("conf") || e.equals("html") || e.equals("css")
                || e.equals("c") || e.equals("cpp") || e.equals("h") || e.equals("rs") || e.equals("go");
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    private void showQuickLookDialog(Activity act, File file) {
        try {
            if (sActiveQuickLookDialog != null && sActiveQuickLookDialog.isShowing()) {
                sActiveQuickLookDialog.dismiss();
            }
            boolean dark = isDarkTheme(act);
            int fg = Color.parseColor(dark ? "#F5FFFFFF" : "#FF16161A");
            int fgMuted = Color.parseColor(dark ? "#99FFFFFF" : "#8C16161A");
            int bgCard = Color.parseColor(dark ? "#9E181A24" : "#B4F5F7FC");
            int border = Color.parseColor(dark ? "#4EFFFFFF" : "#44FFFFFF");

            Dialog dlg = new Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
            dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dlg.setCanceledOnTouchOutside(true);

            LinearLayout root = new LinearLayout(act);
            root.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(bgCard);
            cardBg.setCornerRadius(dp(act, 16));
            cardBg.setStroke(Math.max(1, dp(act, 1)), border);

            // Titlebar: macOS red close dot + centered filename + metadata
            LinearLayout titleBar = new LinearLayout(act);
            titleBar.setOrientation(LinearLayout.HORIZONTAL);
            titleBar.setGravity(Gravity.CENTER_VERTICAL);
            titleBar.setPadding(dp(act, 14), dp(act, 10), dp(act, 14), dp(act, 10));

            View closeDot = new View(act);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(Color.parseColor("#FFFF5F57"));
            closeDot.setBackground(dotBg);
            closeDot.setOnClickListener(v -> dlg.dismiss());
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(act, 13), dp(act, 13));
            dotLp.setMarginEnd(dp(act, 12));
            titleBar.addView(closeDot, dotLp);

            TextView tvTitle = new TextView(act);
            tvTitle.setText(file.getName());
            tvTitle.setTextColor(fg);
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            tvTitle.setGravity(Gravity.CENTER);
            tvTitle.setSingleLine(true);
            tvTitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            titleBar.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvMeta = new TextView(act);
            tvMeta.setText(file.isDirectory() ? "Folder" : formatBytes(file.length()));
            tvMeta.setTextColor(fgMuted);
            tvMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            titleBar.addView(tvMeta);
            root.addView(titleBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            View topLine = new View(act);
            topLine.setBackgroundColor(Color.parseColor(dark ? "#20FFFFFF" : "#16000000"));
            root.addView(topLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

            // Preview Body
            FrameLayout body = new FrameLayout(act);
            body.setPadding(dp(act, 14), dp(act, 12), dp(act, 14), dp(act, 12));

            final PdfRenderer[] pdfHolder = new PdfRenderer[]{null};
            final ParcelFileDescriptor[] pfdHolder = new ParcelFileDescriptor[]{null};

            if (file.isFile() && isImageFile(file)) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
                int origW = opts.outWidth, origH = opts.outHeight;
                tvMeta.setText(origW + " × " + origH + " · " + formatBytes(file.length()));
                int sample = 1;
                while (origW / sample > 1400 || origH / sample > 1000) sample *= 2;
                opts.inJustDecodeBounds = false;
                opts.inSampleSize = sample;
                Bitmap bmp = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
                ImageView iv = new ImageView(act);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                if (bmp != null) iv.setImageBitmap(bmp);
                body.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 380)));
            } else if (file.isFile() && isPdfFile(file)) {
                LinearLayout pdfWrap = new LinearLayout(act);
                pdfWrap.setOrientation(LinearLayout.VERTICAL);
                pdfWrap.setGravity(Gravity.CENTER_HORIZONTAL);
                ImageView pdfIv = new ImageView(act);
                pdfIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                pdfWrap.addView(pdfIv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 345)));

                LinearLayout pager = new LinearLayout(act);
                pager.setOrientation(LinearLayout.HORIZONTAL);
                pager.setGravity(Gravity.CENTER);
                pager.setPadding(0, dp(act, 8), 0, 0);
                TextView prevBtn = makeQuickLookBtn(act, "‹ Sebelumnya", dark, false);
                TextView pageLbl = new TextView(act);
                pageLbl.setTextColor(fgMuted);
                pageLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                pageLbl.setPadding(dp(act, 14), 0, dp(act, 14), 0);
                TextView nextBtn = makeQuickLookBtn(act, "Berikutnya ›", dark, false);
                pager.addView(prevBtn);
                pager.addView(pageLbl);
                pager.addView(nextBtn);
                pdfWrap.addView(pager);
                body.addView(pdfWrap);

                try {
                    pfdHolder[0] = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                    pdfHolder[0] = new PdfRenderer(pfdHolder[0]);
                    final int totalPages = pdfHolder[0].getPageCount();
                    final int[] curIdx = new int[]{0};
                    tvMeta.setText("PDF · " + totalPages + " hal · " + formatBytes(file.length()));
                    Runnable renderPage = () -> {
                        try {
                            PdfRenderer.Page page = pdfHolder[0].openPage(curIdx[0]);
                            int pw = Math.min(1100, Math.max(400, page.getWidth() * 2));
                            int ph = (int) (pw * (page.getHeight() / (float) Math.max(1, page.getWidth())));
                            Bitmap bmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
                            bmp.eraseColor(Color.WHITE);
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                            page.close();
                            pdfIv.setImageBitmap(bmp);
                            pageLbl.setText("Hal " + (curIdx[0] + 1) + " / " + totalPages);
                        } catch (Throwable ignored) {}
                    };
                    if (totalPages > 0) renderPage.run();
                    prevBtn.setOnClickListener(v -> {
                        if (curIdx[0] > 0) { curIdx[0]--; renderPage.run(); }
                    });
                    nextBtn.setOnClickListener(v -> {
                        if (curIdx[0] < totalPages - 1) { curIdx[0]++; renderPage.run(); }
                    });
                } catch (Throwable t) {
                    pageLbl.setText("Gagal merender PDF");
                }
            } else if (file.isFile() && isTextFile(file)) {
                ScrollView sc = new ScrollView(act);
                TextView codeTv = new TextView(act);
                codeTv.setTypeface(Typeface.MONOSPACE);
                codeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                codeTv.setTextColor(fg);
                codeTv.setTextIsSelectable(true);
                codeTv.setText(readFilePreviewText(file, 65536));
                sc.addView(codeTv);
                body.addView(sc, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 360)));
            } else {
                LinearLayout info = new LinearLayout(act);
                info.setOrientation(LinearLayout.VERTICAL);
                info.setPadding(dp(act, 8), dp(act, 14), dp(act, 8), dp(act, 14));
                String kind = file.isDirectory() ? "Folder" : ("Berkas ." + extOf(file).toUpperCase(Locale.US));
                String sizeInfo = file.isDirectory()
                        ? ((file.list() != null ? file.list().length : 0) + " item")
                        : formatBytes(file.length());
                String mod = new SimpleDateFormat("dd MMM yyyy HH:mm", Locale.US).format(new Date(file.lastModified()));
                TextView tv = new TextView(act);
                tv.setText("Jenis: " + kind + "\nUkuran: " + sizeInfo + "\nDiubah: " + mod + "\nLokasi: " + file.getAbsolutePath());
                tv.setTextColor(fg);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                tv.setLineSpacing(dp(act, 4), 1f);
                info.addView(tv);
                body.addView(info);
            }

            root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // Footer actions
            LinearLayout footer = new LinearLayout(act);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setGravity(Gravity.END);
            footer.setPadding(dp(act, 14), dp(act, 6), dp(act, 14), dp(act, 12));
            TextView closeBtn = makeQuickLookBtn(act, "Tutup (Space)", dark, true);
            closeBtn.setOnClickListener(v -> dlg.dismiss());
            footer.addView(closeBtn);
            root.addView(footer);

            dlg.setContentView(root);
            dlg.setOnKeyListener((d, keyCode, ev) -> {
                if (ev.getAction() == KeyEvent.ACTION_DOWN
                        && (keyCode == KeyEvent.KEYCODE_SPACE || keyCode == KeyEvent.KEYCODE_ESCAPE)) {
                    d.dismiss();
                    return true;
                }
                return false;
            });
            dlg.setOnDismissListener(d -> {
                if (sActiveQuickLookDialog == d) sActiveQuickLookDialog = null;
                try { if (pdfHolder[0] != null) pdfHolder[0].close(); } catch (Throwable ignored) {}
                try { if (pfdHolder[0] != null) pfdHolder[0].close(); } catch (Throwable ignored) {}
            });

            Window win = dlg.getWindow();
            if (win != null) {
                win.setFormat(PixelFormat.TRANSLUCENT);
                if (Build.VERSION.SDK_INT >= 31) {
                    try {
                        win.setBackgroundBlurRadius(84);
                    } catch (Throwable ignored) {}
                }
                win.setBackgroundDrawable(cardBg);
                DisplayMetrics dm = act.getResources().getDisplayMetrics();
                int w = Math.min(dp(act, 640), (int) (dm.widthPixels * 0.86f));
                win.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
                WindowManager.LayoutParams lp = win.getAttributes();
                lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                lp.dimAmount = 0.20f;
                if (Build.VERSION.SDK_INT >= 31) {
                    try {
                        lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                        lp.setBlurBehindRadius(22);
                    } catch (Throwable ignored) {}
                }
                win.setAttributes(lp);
            }

            sActiveQuickLookDialog = dlg;
            dlg.show();
        } catch (Throwable t) {
            XposedBridge.log(TAG + " QuickLook err: " + t);
        }
    }

    private static TextView makeQuickLookBtn(Context ctx, String text, boolean dark, boolean primary) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(primary ? Color.WHITE : Color.parseColor(dark ? "#E8FFFFFF" : "#FF16161A"));
        tv.setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6));
        tv.setBackground(makePillBg(ctx,
                primary ? Color.parseColor("#FF0A84FF") : Color.parseColor(dark ? "#1EFFFFFF" : "#14000000"),
                0, 8f));
        tv.setClickable(true);
        return tv;
    }

    private static String readFilePreviewText(File file, int maxBytes) {
        try (FileInputStream fis = new FileInputStream(file)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0, r;
            while (total < maxBytes && (r = fis.read(buf, 0, Math.min(buf.length, maxBytes - total))) > 0) {
                bos.write(buf, 0, r);
                total += r;
            }
            String s = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            if (s.trim().isEmpty()) return "(berkas kosong)";
            if (file.length() > maxBytes) s += "\n\n... [dipotong pada 64 KB]";
            return s;
        } catch (Throwable t) {
            return "Gagal membaca berkas: " + t.getMessage();
        }
    }

    /** macOS Sequoia vector Traffic Light button supporting focused, unfocused gray, and hover glyphs. */
    private static class TrafficLightDrawable extends Drawable {
        static final int KIND_CLOSE = 0;
        static final int KIND_MIN = 1;
        static final int KIND_MAX = 2;

        private final Context ctx;
        private final int kind;
        private boolean focused = true;
        private boolean hovered = false;
        private boolean dark;
        private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokeP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glyphP = new Paint(Paint.ANTI_ALIAS_FLAG);

        TrafficLightDrawable(Context ctx, int kind, boolean dark) {
            this.ctx = ctx;
            this.kind = kind;
            this.dark = dark;
            strokeP.setStyle(Paint.Style.STROKE);
            glyphP.setStyle(Paint.Style.STROKE);
            glyphP.setStrokeCap(Paint.Cap.ROUND);
            glyphP.setStrokeJoin(Paint.Join.ROUND);
        }

        void setFocused(boolean f) {
            if (this.focused != f) {
                this.focused = f;
                invalidateSelf();
            }
        }

        void setHovered(boolean h) {
            if (this.hovered != h) {
                this.hovered = h;
                invalidateSelf();
            }
        }

        void setDark(boolean d) {
            if (this.dark != d) {
                this.dark = d;
                invalidateSelf();
            }
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float r = Math.min(dp(ctx, 6.4f), Math.min(b.width(), b.height()) * 0.31f);

            boolean activeColor = focused || hovered;
            int fillColor;
            if (!activeColor) {
                fillColor = dark ? Color.parseColor("#FF58585D") : Color.parseColor("#FFC8C8CE");
            } else if (kind == KIND_CLOSE) {
                fillColor = Color.parseColor("#FFFF5F57");
            } else if (kind == KIND_MIN) {
                fillColor = Color.parseColor("#FFFEBC2E");
            } else {
                fillColor = Color.parseColor("#FF28C840");
            }

            fillP.setColor(fillColor);
            canvas.drawCircle(cx, cy, r, fillP);

            strokeP.setStrokeWidth(Math.max(1f, r * 0.11f));
            strokeP.setColor(activeColor ? Color.parseColor("#2A000000") : Color.parseColor("#1F000000"));
            canvas.drawCircle(cx, cy, r - strokeP.getStrokeWidth() * 0.5f, strokeP);

            if (hovered) {
                float d = r * 0.43f;
                glyphP.setStrokeWidth(Math.max(1.4f, r * 0.21f));
                if (kind == KIND_CLOSE) {
                    glyphP.setColor(Color.parseColor("#B54D0000"));
                    canvas.drawLine(cx - d, cy - d, cx + d, cy + d, glyphP);
                    canvas.drawLine(cx + d, cy - d, cx - d, cy + d, glyphP);
                } else if (kind == KIND_MIN) {
                    glyphP.setColor(Color.parseColor("#B56E4200"));
                    canvas.drawLine(cx - d * 1.15f, cy, cx + d * 1.15f, cy, glyphP);
                } else {
                    glyphP.setColor(Color.parseColor("#B5004D00"));
                    canvas.drawLine(cx - d, cy + d, cx + d, cy - d, glyphP);
                    canvas.drawLine(cx - d * 0.2f, cy - d, cx + d, cy - d, glyphP);
                    canvas.drawLine(cx + d, cy - d, cx + d, cy + d * 0.2f, glyphP);
                    canvas.drawLine(cx - d, cy - d * 0.2f, cx - d, cy + d, glyphP);
                    canvas.drawLine(cx - d, cy + d, cx + d * 0.2f, cy + d, glyphP);
                }
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Crisp 9-tile macOS Sequoia Launchpad icon drawn on Canvas. */
    private static class LaunchpadDockIcon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final int[] tileColors = new int[]{
            Color.parseColor("#FF5F56"), Color.parseColor("#FF9F0A"), Color.parseColor("#FFD60A"),
            Color.parseColor("#30D158"), Color.parseColor("#0A84FF"), Color.parseColor("#5E5CE6"),
            Color.parseColor("#BF5AF2"), Color.parseColor("#FF375F"), Color.parseColor("#64D2FF")
        };

        LaunchpadDockIcon(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float dotReserve = h * 0.11f;
            float iconH = h - dotReserve;
            float pad = Math.min(w, iconH) * 0.05f;
            float s = Math.min(w, iconH) - 2f * pad;
            float ox = (w - s) / 2f;
            float oy = (iconH - s) / 2f;
            rf.set(ox, oy, ox + s, oy + s);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.parseColor("#E624262E"));
            canvas.drawRoundRect(rf, s * 0.23f, s * 0.23f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, s * 0.028f));
            p.setColor(Color.parseColor("#48FFFFFF"));
            canvas.drawRoundRect(rf, s * 0.23f, s * 0.23f, p);
            p.setStyle(Paint.Style.FILL);

            float inner = s * 0.72f;
            float startX = ox + (s - inner) / 2f;
            float startY = oy + (s - inner) / 2f;
            float gap = inner * 0.11f;
            float tile = (inner - 2f * gap) / 3f;
            float cr = tile * 0.28f;
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    p.setColor(tileColors[r * 3 + c]);
                    float x = startX + c * (tile + gap);
                    float y = startY + r * (tile + gap);
                    rf.set(x, y, x + tile, y + tile);
                    canvas.drawRoundRect(rf, cr, cr, p);
                }
            }
        }
    }

    // =========================================================================
    // PART D: com.zui.desktoplauncher — PC Mode Desktop Icon Size (Small/Medium/Large)
    // =========================================================================

    private static String normalizeDesktopIconSize(String raw) {
        if (raw == null) return "small";
        String v = raw.trim().toLowerCase(Locale.US);
        if ("medium".equals(v) || "large".equals(v) || "small".equals(v)) return v;
        return "small";
    }

    private static volatile boolean sDesktopSizeOverrideActive = false;

    private static String readDesktopIconSize(Context ctx) {
        if (sDesktopSizeOverrideActive) return sCurrentDesktopIconSize;
        try {
            if (ctx != null) {
                String val = Settings.Secure.getString(ctx.getContentResolver(), KEY_DESKTOP_ICON_SIZE);
                if (val != null && !val.trim().isEmpty()) {
                    sCurrentDesktopIconSize = normalizeDesktopIconSize(val);
                    return sCurrentDesktopIconSize;
                }
            }
        } catch (Throwable ignored) {}
        return sCurrentDesktopIconSize;
    }

    private static void persistAndBroadcastDesktopIconSize(Context ctx, String size) {
        String norm = normalizeDesktopIconSize(size);
        sCurrentDesktopIconSize = norm;
        if (ctx == null) return;
        try {
            Settings.Secure.putString(ctx.getContentResolver(), KEY_DESKTOP_ICON_SIZE, norm);
        } catch (Throwable ignored) {}
        try {
            Intent sync = new Intent(ACTION_SYNC_DESKTOP_ICON_SIZE);
            sync.setPackage("com.legion.macos.menubar");
            sync.putExtra("size", norm);
            ctx.sendBroadcast(sync);
        } catch (Throwable ignored) {}
    }

    private static int calcTargetDesktopIconPx(String size) {
        int base = Math.max(100, sOrigDesktopIconPx);
        if ("large".equals(size)) return base;
        if ("medium".equals(size)) return Math.round(base * 0.79f);
        return Math.round(base * 0.64f); // small (~96px vs 150px stock)
    }

    private static float calcTargetDesktopTextPx(String size) {
        int base = Math.max(24, sOrigDesktopTextPx);
        if ("large".equals(size)) return (float) base;
        if ("medium".equals(size)) return Math.round(base * 0.83f);
        return Math.round(base * 0.72f); // small (~25px vs 35px stock)
    }

    private static int calcTargetDesktopDrawablePadPx(String size) {
        if ("large".equals(size)) return 0;
        if ("medium".equals(size)) return 6;
        return 7;
    }

    private static int calcTargetDesktopCellCapH(String size) {
        int base = Math.max(100, sOrigDesktopIconPx);
        if ("large".equals(size)) return Integer.MAX_VALUE;
        if ("medium".equals(size)) return Math.round(base * 1.28f); // ~192px
        return Math.round(base * 1.09f); // ~164px
    }

    private static boolean isWorkspaceCellLayout(View v) {
        if (v == null || v.getParent() == null) return false;
        return "Workspace".equals(v.getParent().getClass().getSimpleName());
    }

    private static boolean isWorkspaceBubbleTextView(View v) {
        if (v == null || v.getParent() == null) return false;
        android.view.ViewParent p1 = v.getParent();
        if (!"ShortcutAndWidgetContainer".equals(p1.getClass().getSimpleName())) return false;
        if (!(p1 instanceof View)) return false;
        android.view.ViewParent p2 = ((View) p1).getParent();
        if (!(p2 instanceof View)) return false;
        return isWorkspaceCellLayout((View) p2);
    }

    private static void applySizeToDesktopBubble(TextView btv, String size) {
        if (btv == null) return;
        if (Boolean.TRUE.equals(btv.getTag(TAG_DESKTOP_BUBBLE_RESIZING))) return;
        btv.setTag(TAG_DESKTOP_BUBBLE_RESIZING, Boolean.TRUE);
        try {
            int targetIcon = calcTargetDesktopIconPx(size);
            float targetText = calcTargetDesktopTextPx(size);
            int targetPad = calcTargetDesktopDrawablePadPx(size);
            boolean changed = false;

            int curIcon = -1;
            try {
                curIcon = XposedHelpers.getIntField(btv, "l");
            } catch (Throwable ignored) {}
            if (curIcon != targetIcon) {
                try {
                    XposedHelpers.callMethod(btv, "setIconSize", targetIcon);
                } catch (Throwable ignored) {
                    try { XposedHelpers.setIntField(btv, "l", targetIcon); } catch (Throwable ignored2) {}
                }
                changed = true;
            }

            if (Math.abs(btv.getTextSize() - targetText) > 0.5f) {
                btv.setTextSize(TypedValue.COMPLEX_UNIT_PX, targetText);
                changed = true;
            }
            if (btv.getCompoundDrawablePadding() != targetPad) {
                btv.setCompoundDrawablePadding(targetPad);
                changed = true;
            }
            // Keep horizontal padding slim so full app labels (e.g. "Buku catatan") fit without ellipsis
            int wantHPad = "large".equals(size) ? 12 : 6;
            if (btv.getPaddingLeft() > wantHPad || btv.getPaddingRight() > wantHPad) {
                btv.setPadding(wantHPad, btv.getPaddingTop(), wantHPad, btv.getPaddingBottom());
                changed = true;
            }
            try {
                XposedHelpers.callMethod(btv, "setCenterVertically", true);
            } catch (Throwable ignored) {}

            Object iconObj = null;
            try {
                iconObj = XposedHelpers.getObjectField(btv, "g");
            } catch (Throwable ignored) {}
            if (iconObj instanceof Drawable) {
                Drawable d = (Drawable) iconObj;
                Rect b = d.getBounds();
                if (changed || b == null || b.width() != targetIcon || b.height() != targetIcon) {
                    try {
                        XposedHelpers.callMethod(btv, "applyCompoundDrawables", d);
                    } catch (Throwable ignored) {
                        d.setBounds(0, 0, targetIcon, targetIcon);
                        btv.setCompoundDrawables(null, d, null, null);
                    }
                    changed = true;
                }
            }

            if (changed) {
                btv.requestLayout();
                btv.invalidate();
            }
        } catch (Throwable ignored) {
        } finally {
            btv.setTag(TAG_DESKTOP_BUBBLE_RESIZING, null);
        }
    }

    private static void applyDesktopIconSizeToTree(View root, String size) {
        if (root == null) return;
        String simple = root.getClass().getSimpleName();
        if ("CellLayout".equals(simple) && isWorkspaceCellLayout(root)) {
            // Reset cached cell dimensions so CellLayout.onMeasure recomputes capW/capH cleanly
            try {
                XposedHelpers.setIntField(root, "a", 0);
                XposedHelpers.setIntField(root, "b", 0);
            } catch (Throwable ignored) {}
            root.requestLayout();
            root.invalidate();
        } else if (root instanceof TextView && isWorkspaceBubbleTextView(root)) {
            applySizeToDesktopBubble((TextView) root, size);
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                applyDesktopIconSizeToTree(vg.getChildAt(i), size);
            }
        }
    }

    private static void applyDesktopIconSizeLive(Activity act, String size) {
        if (act == null) return;
        final String norm = normalizeDesktopIconSize(size);
        sCurrentDesktopIconSize = norm;
        sDesktopSizeOverrideActive = true;
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                Object dp = null;
                try {
                    dp = XposedHelpers.callMethod(act, "getDeviceProfile");
                } catch (Throwable ignored) {}
                if (dp != null) {
                    int targetIcon = calcTargetDesktopIconPx(norm);
                    int targetText = Math.round(calcTargetDesktopTextPx(norm));
                    int targetPad = calcTargetDesktopDrawablePadPx(norm);
                    int targetFolder = "large".equals(norm) ? sOrigDesktopFolderPx
                            : ("medium".equals(norm) ? Math.round(sOrigDesktopFolderPx * 0.82f)
                            : Math.round(sOrigDesktopFolderPx * 0.68f));
                    try { XposedHelpers.setIntField(dp, "iconSizePx", targetIcon); } catch (Throwable ignored) {}
                    try { XposedHelpers.setIntField(dp, "iconTextSizePx", targetText); } catch (Throwable ignored) {}
                    try { XposedHelpers.setIntField(dp, "iconDrawablePaddingPx", targetPad); } catch (Throwable ignored) {}
                    try { XposedHelpers.setIntField(dp, "folderIconSizePx", targetFolder); } catch (Throwable ignored) {}
                }
                Window w = act.getWindow();
                if (w != null && w.getDecorView() != null) {
                    applyDesktopIconSizeToTree(w.getDecorView(), norm);
                }
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": applyDesktopIconSizeLive err: " + t);
            }
        });
    }

    private void hookDesktopLauncher(ClassLoader cl) {
        // 1. DeviceProfile.updateIconSize(): capture ZUI baseline and apply selected desktop icon size
        try {
            Class<?> dpCls = XposedHelpers.findClassIfExists("com.zui.desktoplauncher.DeviceProfile", cl);
            if (dpCls != null) {
                XposedHelpers.findAndHookMethod(dpCls, "updateIconSize", float.class, Resources.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Object dp = param.thisObject;
                            int origIcon = XposedHelpers.getIntField(dp, "iconSizePx");
                            int origText = XposedHelpers.getIntField(dp, "iconTextSizePx");
                            int origFolder = XposedHelpers.getIntField(dp, "folderIconSizePx");
                            if (origIcon >= 120) sOrigDesktopIconPx = origIcon;
                            if (origText >= 28) sOrigDesktopTextPx = origText;
                            if (origFolder >= 120) sOrigDesktopFolderPx = origFolder;

                            Activity act = sDesktopLauncherRef != null ? sDesktopLauncherRef.get() : null;
                            String size = readDesktopIconSize(act);
                            if (!"large".equals(size)) {
                                int targetIcon = calcTargetDesktopIconPx(size);
                                int targetText = Math.round(calcTargetDesktopTextPx(size));
                                int targetPad = calcTargetDesktopDrawablePadPx(size);
                                int targetFolder = "medium".equals(size)
                                        ? Math.round(sOrigDesktopFolderPx * 0.82f)
                                        : Math.round(sOrigDesktopFolderPx * 0.68f);
                                XposedHelpers.setIntField(dp, "iconSizePx", targetIcon);
                                XposedHelpers.setIntField(dp, "iconTextSizePx", targetText);
                                XposedHelpers.setIntField(dp, "iconDrawablePaddingPx", targetPad);
                                XposedHelpers.setIntField(dp, "folderIconSizePx", targetFolder);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked DeviceProfile.updateIconSize (PC Desktop Icon Size)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook DeviceProfile err: " + t);
        }

        // 2. CellLayout.onMeasure(): tighten desktop workspace grid cells proportionally while keeping drag/drop coordinates in sync
        try {
            Class<?> clCls = XposedHelpers.findClassIfExists("com.zui.desktoplauncher.CellLayout", cl);
            if (clCls != null) {
                XposedHelpers.findAndHookMethod(clCls, "onMeasure", int.class, int.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            View cellLayout = (View) param.thisObject;
                            if (!isWorkspaceCellLayout(cellLayout)) return;
                            String size = readDesktopIconSize(cellLayout.getContext());
                            if ("large".equals(size)) return;

                            int cellW = XposedHelpers.getIntField(cellLayout, "a");
                            int cellH = XposedHelpers.getIntField(cellLayout, "b");
                            int capH = calcTargetDesktopCellCapH(size);
                            int newH = Math.min(cellH, capH);
                            // Keep natural cellW so column 0 stays flush with the left desktop edge and labels never truncate
                            if (cellW > 0 && newH > 0 && newH != cellH) {
                                XposedHelpers.setIntField(cellLayout, "b", newH);
                                Object sawc = XposedHelpers.getObjectField(cellLayout, "mShortcutsAndWidgets");
                                if (sawc instanceof View) {
                                    int countX = XposedHelpers.getIntField(cellLayout, "mCountX");
                                    int countY = XposedHelpers.getIntField(cellLayout, "mCountY");
                                    Object border = XposedHelpers.getObjectField(cellLayout, "mBorderSpace");
                                    XposedHelpers.callMethod(sawc, "setCellDimensions", cellW, newH, countX, countY, border);
                                    View sawcView = (View) sawc;
                                    int mw = sawcView.getMeasuredWidth();
                                    int mh = sawcView.getMeasuredHeight();
                                    if (mw > 0 && mh > 0) {
                                        sawcView.measure(
                                                View.MeasureSpec.makeMeasureSpec(mw, View.MeasureSpec.EXACTLY),
                                                View.MeasureSpec.makeMeasureSpec(mh, View.MeasureSpec.EXACTLY));
                                    }
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked CellLayout.onMeasure (PC Desktop Compact Grid)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook CellLayout err: " + t);
        }

        // 3. BubbleTextView.setIcon() & onMeasure(): ensure workspace desktop shortcuts match active preset immediately
        try {
            Class<?> btvCls = XposedHelpers.findClassIfExists("com.zui.desktoplauncher.BubbleTextView", cl);
            if (btvCls != null) {
                XposedBridge.hookAllMethods(btvCls, "setIcon", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (!(param.thisObject instanceof TextView)) return;
                            TextView btv = (TextView) param.thisObject;
                            if (!isWorkspaceBubbleTextView(btv)) return;
                            applySizeToDesktopBubble(btv, readDesktopIconSize(btv.getContext()));
                        } catch (Throwable ignored) {}
                    }
                });
                XposedHelpers.findAndHookMethod(btvCls, "onMeasure", int.class, int.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            if (!(param.thisObject instanceof TextView)) return;
                            TextView btv = (TextView) param.thisObject;
                            if (!isWorkspaceBubbleTextView(btv)) return;
                            applySizeToDesktopBubble(btv, readDesktopIconSize(btv.getContext()));
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked BubbleTextView (PC Desktop Icon Scaling)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook BubbleTextView err: " + t);
        }

        // 4. WorkLauncher.onCreate() / onResume(): register live broadcast & Settings.Secure observer
        try {
            Class<?> wlCls = XposedHelpers.findClassIfExists("com.zui.desktoplauncher.workmode.WorkLauncher", cl);
            if (wlCls != null) {
                XposedHelpers.findAndHookMethod(wlCls, "onResume", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Activity act = (Activity) param.thisObject;
                            sDesktopLauncherRef = new WeakReference<>(act);
                            if (!sDesktopBridgeRegistered) {
                                sDesktopBridgeRegistered = true;
                                Context appCtx = act.getApplicationContext();
                                IntentFilter f = new IntentFilter(ACTION_SET_DESKTOP_ICON_SIZE);
                                BroadcastReceiver rx = new BroadcastReceiver() {
                                    @Override
                                    public void onReceive(Context c, Intent intent) {
                                        String sz = intent != null ? intent.getStringExtra("size") : null;
                                        if (sz == null) sz = readDesktopIconSize(c);
                                        Activity cur = sDesktopLauncherRef != null ? sDesktopLauncherRef.get() : null;
                                        if (cur != null) applyDesktopIconSizeLive(cur, sz);
                                    }
                                };
                                if (Build.VERSION.SDK_INT >= 33) {
                                    appCtx.registerReceiver(rx, f, Context.RECEIVER_EXPORTED);
                                } else {
                                    appCtx.registerReceiver(rx, f);
                                }
                                appCtx.getContentResolver().registerContentObserver(
                                        Settings.Secure.getUriFor(KEY_DESKTOP_ICON_SIZE),
                                        false,
                                        new ContentObserver(new Handler(Looper.getMainLooper())) {
                                            @Override
                                            public void onChange(boolean selfChange) {
                                                sDesktopSizeOverrideActive = false;
                                                Activity cur = sDesktopLauncherRef != null ? sDesktopLauncherRef.get() : null;
                                                if (cur != null) applyDesktopIconSizeLive(cur, readDesktopIconSize(cur));
                                            }
                                        });
                                XposedBridge.log(TAG + ": Registered PC Desktop Icon Size live bridge");
                            }
                            applyDesktopIconSizeLive(act, readDesktopIconSize(act));
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + ": WorkLauncher.onResume err: " + t);
                        }
                    }
                });
                XposedBridge.log(TAG + ": Hooked WorkLauncher.onResume");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook WorkLauncher err: " + t);
        }

        // 5. ArrowPopup.reorderAndShow(): inject native desktop right-click/long-press options (Small / Medium / Large)
        try {
            Class<?> apCls = XposedHelpers.findClassIfExists("com.zui.desktoplauncher.popup.ArrowPopup", cl);
            if (apCls != null) {
                XposedHelpers.findAndHookMethod(apCls, "reorderAndShow", int.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object popup = param.thisObject;
                            if (!(popup instanceof LinearLayout)) return;
                            if (!"WorkPopupView".equals(popup.getClass().getSimpleName())) return;
                            // Field 'h' (RectF) is only non-null for empty desktop context menu (WorkPopupView.show)
                            Object anchorRect = null;
                            try { anchorRect = XposedHelpers.getObjectField(popup, "h"); } catch (Throwable ignored) {}
                            if (anchorRect == null) return;

                            LinearLayout popupView = (LinearLayout) popup;
                            if (Boolean.TRUE.equals(popupView.getTag(TAG_DESKTOP_MENU_ADDED))) return;
                            popupView.setTag(TAG_DESKTOP_MENU_ADDED, Boolean.TRUE);

                            Context ctx = popupView.getContext();
                            int layoutId = ctx.getResources().getIdentifier("system_shortcut_text_only", "layout", PKG_DESKTOP_LAUNCHER);
                            if (layoutId == 0) return;

                            String cur = readDesktopIconSize(ctx);
                            final String[][] opts = new String[][]{
                                    {"small", "Ikon Desktop: Kecil (Small)"},
                                    {"medium", "Ikon Desktop: Sedang (Medium)"},
                                    {"large", "Ikon Desktop: Besar (Large)"}
                            };
                            for (String[] opt : opts) {
                                final String key = opt[0];
                                final String label = (key.equals(cur) ? "✓ " : "   ") + opt[1];
                                View item = (View) XposedHelpers.callMethod(popup, "inflateAndAdd", layoutId, popupView);
                                if (item == null) continue;
                                try {
                                    View iconV = (View) XposedHelpers.callMethod(item, "getIconView");
                                    if (iconV != null) iconV.setVisibility(View.GONE);
                                } catch (Throwable ignored) {}
                                try {
                                    TextView bt = (TextView) XposedHelpers.callMethod(item, "getBubbleText");
                                    if (bt != null) bt.setText(label);
                                } catch (Throwable ignored) {}
                                item.setOnClickListener(v -> {
                                    persistAndBroadcastDesktopIconSize(ctx, key);
                                    Activity curAct = sDesktopLauncherRef != null ? sDesktopLauncherRef.get() : null;
                                    if (curAct != null) applyDesktopIconSizeLive(curAct, key);
                                    try {
                                        XposedHelpers.callMethod(popup, "close", true);
                                    } catch (Throwable ignored) {}
                                });
                            }
                            param.args[0] = popupView.getChildCount();
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + ": WorkPopupView inject err: " + t);
                        }
                    }
                });
                XposedBridge.log(TAG + ": Hooked ArrowPopup.reorderAndShow (Desktop Right-Click Icon Size Menu)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook ArrowPopup err: " + t);
        }
    }
}
