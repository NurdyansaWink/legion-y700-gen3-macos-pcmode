#!/system/bin/sh
MODDIR=${0%/*}

while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
done
sleep 5

# 1. Enable macOS RRO overlays for user 0
for OVL in com.legion.macos.systemui.overlay com.legion.macos.cursor.overlay com.legion.macos.materialfiles.overlay; do
    cmd overlay enable --user 0 "$OVL" >/dev/null 2>&1
    cmd overlay set-priority --user 0 "$OVL" highest >/dev/null 2>&1
done

# 2. Keep MacMenuBarCompanion permissions & AccessibilityService enabled across reboots
SVC="com.legion.macos.menubar/com.legion.macos.menubar.MacMenuBarService"
if pm path com.legion.macos.menubar >/dev/null 2>&1; then
    pm grant com.legion.macos.menubar android.permission.WRITE_SECURE_SETTINGS >/dev/null 2>&1
    appops set com.legion.macos.menubar SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1
    appops set com.legion.macos.menubar WRITE_SETTINGS allow >/dev/null 2>&1
    CUR=$(settings get secure enabled_accessibility_services)
    if [ "$CUR" = "null" ] || [ -z "$CUR" ]; then
        settings put secure enabled_accessibility_services "$SVC"
    elif ! echo "$CUR" | grep -q "$SVC"; then
        settings put secure enabled_accessibility_services "$CUR:$SVC"
    fi
    settings put secure accessibility_enabled 1
    cmd notification allow_listener com.legion.macos.menubar/com.legion.macos.menubar.MacNotificationListener 0 >/dev/null 2>&1
fi

# 3. Ensure window blurs enabled, apply selective non-game PC Mode Maximize unlock, and sync DPI + stylus pill
settings put global disable_window_blurs 0 >/dev/null 2>&1
if [ -f "$MODDIR/unlock_pcmode_windows.sh" ]; then
    sh "$MODDIR/unlock_pcmode_windows.sh" >/dev/null 2>&1
fi
PC_MODE=$(settings get system zui_pc_mode)
PC_DPI=$(settings get secure legion_pc_mode_dpi)
case "$PC_DPI" in ""|null) PC_DPI=$(settings get system legion_pc_mode_dpi) ;; esac
HIDE_STYLUS=$(settings get secure legion_hide_stylus_pill)
case "$HIDE_STYLUS" in ""|null) HIDE_STYLUS=$(settings get system legion_hide_stylus_pill) ;; esac
case "$PC_DPI" in ""|null) PC_DPI=360 ;; esac
case "$HIDE_STYLUS" in ""|null) HIDE_STYLUS=1 ;; esac
if [ "$PC_MODE" = "1" ]; then
    wm density "$PC_DPI" >/dev/null 2>&1
    if [ "$HIDE_STYLUS" = "1" ]; then
        settings put secure pen_floating_all 0 >/dev/null 2>&1
    fi
else
    wm density 440 >/dev/null 2>&1
    settings put secure pen_floating_all 1 >/dev/null 2>&1
fi

# 4. Safe-Mode Boot Guard: if SystemUI fails to stay up 15s later, restore 440dpi and self-disable
sleep 15
if ! pidof com.android.systemui >/dev/null 2>&1; then
    wm density 440 >/dev/null 2>&1
    settings put secure pen_floating_all 1 >/dev/null 2>&1
    cmd overlay disable --user 0 com.legion.macos.systemui.overlay >/dev/null 2>&1
    cmd overlay disable --user 0 com.legion.macos.cursor.overlay >/dev/null 2>&1
    cmd overlay disable --user 0 com.legion.macos.materialfiles.overlay >/dev/null 2>&1
    if [ -x /data/adb/modules/zygisk_vector/cli ]; then
        /data/adb/modules/zygisk_vector/cli modules disable com.legion.macos.hook >/dev/null 2>&1
    fi
    touch "$MODDIR/disable"
fi
