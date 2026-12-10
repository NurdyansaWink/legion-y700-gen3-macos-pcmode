package com.legion.macos.menubar;

import android.app.ActivityOptions;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MacNotificationListener extends NotificationListenerService {
    private static final String TAG = "MacNotifListener";

    public static class NotifItem {
        public final String key;
        public final String pkg;
        public final String appName;
        public final String title;
        public final String body;
        public final long postTime;
        public final boolean clearable;
        public final boolean autoCancel;
        public final Drawable icon;
        public final PendingIntent contentIntent;

        NotifItem(String key, String pkg, String appName, String title, String body,
                  long postTime, boolean clearable, boolean autoCancel, Drawable icon, PendingIntent contentIntent) {
            this.key = key;
            this.pkg = pkg;
            this.appName = appName;
            this.title = title;
            this.body = body;
            this.postTime = postTime;
            this.clearable = clearable;
            this.autoCancel = autoCancel;
            this.icon = icon;
            this.contentIntent = contentIntent;
        }
    }

    public interface Callback {
        void onNotificationPostedUi(NotifItem item);
        void onNotificationsChangedUi();
    }

    private static volatile MacNotificationListener sInstance;
    private static volatile Callback sCallback;
    private static final Map<String, NotifItem> sActive = new LinkedHashMap<>();

    public static void setCallback(Callback cb) {
        sCallback = cb;
    }

    public static boolean isConnected() {
        return sInstance != null;
    }

    public static List<NotifItem> getSnapshot() {
        synchronized (sActive) {
            List<NotifItem> list = new ArrayList<>(sActive.values());
            Collections.sort(list, Comparator.comparingLong((NotifItem n) -> n.postTime).reversed());
            return list;
        }
    }

    public static void dismissKey(String key) {
        if (key == null) return;
        synchronized (sActive) {
            sActive.remove(key);
        }
        MacNotificationListener inst = sInstance;
        if (inst != null) {
            try { inst.cancelNotification(key); } catch (Throwable ignored) {}
        }
        Callback cb = sCallback;
        if (cb != null) cb.onNotificationsChangedUi();
    }

    public static void clearAllDismissible() {
        List<String> keys = new ArrayList<>();
        synchronized (sActive) {
            for (NotifItem n : sActive.values()) {
                if (n.clearable) keys.add(n.key);
            }
            for (String k : keys) sActive.remove(k);
        }
        MacNotificationListener inst = sInstance;
        if (inst != null) {
            for (String k : keys) {
                try { inst.cancelNotification(k); } catch (Throwable ignored) {}
            }
        }
        Callback cb = sCallback;
        if (cb != null) cb.onNotificationsChangedUi();
    }

    private static Bundle makeBalAllowedOptions() {
        ActivityOptions opts = ActivityOptions.makeBasic();
        if (Build.VERSION.SDK_INT >= 34) {
            // Android 14–16 requires explicit sender opt-in on PendingIntent.send() so ActivityTaskManager
            // grants BAL_ALLOW_NON_APP_VISIBLE_WINDOW instead of blocking with MODE_BACKGROUND_ACTIVITY_START_SYSTEM_DEFINED.
            int allowMode = ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED;
            try {
                allowMode = ActivityOptions.class
                        .getField("MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS")
                        .getInt(null);
            } catch (Throwable ignored) {}
            try {
                opts.setPendingIntentBackgroundActivityStartMode(allowMode);
            } catch (Throwable t) {
                opts.setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
            }
        }
        return opts.toBundle();
    }

    public static void openNotification(Context ctx, NotifItem item) {
        if (item == null) return;
        boolean launched = false;
        if (item.contentIntent != null) {
            try {
                item.contentIntent.send(ctx, 0, null, null, null, null, makeBalAllowedOptions());
                launched = true;
            } catch (Throwable t) {
                Log.w(TAG, "contentIntent.send failed for " + item.pkg + ": " + t);
            }
        }
        if (!launched) {
            try {
                Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(item.pkg);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    ctx.startActivity(launch);
                    launched = true;
                }
            } catch (Throwable t) {
                Log.w(TAG, "fallback launch failed for " + item.pkg + ": " + t);
            }
        }
        if (launched && item.autoCancel && item.clearable) {
            final String keyToDismiss = item.key;
            new Handler(Looper.getMainLooper()).postDelayed(() -> dismissKey(keyToDismiss), 250);
        }
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        sInstance = this;
        rebuildFromActive();
        Log.i(TAG, "MacNotificationListener connected");
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        if (sInstance == this) sInstance = null;
    }

    private void rebuildFromActive() {
        try {
            StatusBarNotification[] sbns = getActiveNotifications();
            synchronized (sActive) {
                sActive.clear();
                if (sbns != null) {
                    for (StatusBarNotification sbn : sbns) {
                        NotifItem item = extract(sbn);
                        if (item != null) sActive.put(item.key, item);
                    }
                }
            }
            Callback cb = sCallback;
            if (cb != null) cb.onNotificationsChangedUi();
        } catch (Throwable t) {
            Log.w(TAG, "rebuildFromActive err", t);
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            NotifItem item = extract(sbn);
            if (item == null) return;
            boolean isUpdate;
            synchronized (sActive) {
                NotifItem prev = sActive.get(item.key);
                isUpdate = (prev != null && TextUtils.equals(prev.title, item.title) && TextUtils.equals(prev.body, item.body));
                sActive.put(item.key, item);
            }
            Callback cb = sCallback;
            if (cb != null) {
                if (!isUpdate && item.clearable) {
                    cb.onNotificationPostedUi(item);
                } else {
                    cb.onNotificationsChangedUi();
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "onNotificationPosted err", t);
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null) return;
        synchronized (sActive) {
            sActive.remove(sbn.getKey());
        }
        Callback cb = sCallback;
        if (cb != null) cb.onNotificationsChangedUi();
    }

    private NotifItem extract(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) return null;
        String pkg = sbn.getPackageName();
        if (pkg == null || "android".equals(pkg) || "com.android.systemui".equals(pkg)
                || "com.legion.macos.menubar".equals(pkg) || "com.lenovo.penservice".equals(pkg)) {
            return null;
        }
        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        Bundle extras = n.extras;
        if (extras == null) return null;

        CharSequence titleCs = extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence textCs = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (TextUtils.isEmpty(textCs)) textCs = extras.getCharSequence(Notification.EXTRA_TEXT);
        String title = titleCs != null ? titleCs.toString().trim() : "";
        String body = textCs != null ? textCs.toString().trim() : "";
        if (title.isEmpty() && body.isEmpty()) return null;

        String appName = pkg;
        Drawable icon = null;
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence lbl = pm.getApplicationLabel(ai);
            if (lbl != null && lbl.length() > 0) appName = lbl.toString();
            icon = pm.getApplicationIcon(ai);
        } catch (Throwable ignored) {}

        if (title.isEmpty()) title = appName;
        boolean clearable = sbn.isClearable() && (n.flags & Notification.FLAG_ONGOING_EVENT) == 0;
        boolean autoCancel = (n.flags & Notification.FLAG_AUTO_CANCEL) != 0;
        return new NotifItem(sbn.getKey(), pkg, appName, title, body, sbn.getPostTime(), clearable, autoCancel, icon, n.contentIntent);
    }
}
