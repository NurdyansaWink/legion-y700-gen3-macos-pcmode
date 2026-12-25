#!/system/bin/sh
MODDIR=${0%/*}

while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
done
sleep 5

# Boot reached boot_completed: clear the libinputservice boot guard (see post-fs-data.sh)
rm -f "$MODDIR/.xcross_pending"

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

# 3. Systemless PC Mode performance & power tuning (16GB LPDDR5X + Wi-Fi only TB321FU)
settings put global mobile_data_always_on 0 >/dev/null 2>&1
settings put global cached_apps_freezer enabled >/dev/null 2>&1
settings put global app_standby_enabled 1 >/dev/null 2>&1
settings put global adaptive_battery_management_enabled 1 >/dev/null 2>&1
settings put global window_animation_scale 0.5 >/dev/null 2>&1
settings put global transition_animation_scale 0.5 >/dev/null 2>&1
settings put global animator_duration_scale 0.5 >/dev/null 2>&1
[ -w /proc/sys/vm/swappiness ] && echo 20 > /proc/sys/vm/swappiness 2>/dev/null || true
[ -w /proc/sys/vm/vfs_cache_pressure ] && echo 50 > /proc/sys/vm/vfs_cache_pressure 2>/dev/null || true
[ -w /proc/sys/vm/page-cluster ] && echo 0 > /proc/sys/vm/page-cluster 2>/dev/null || true

if [ -f "$MODDIR/unlock_pcmode_windows.sh" ]; then
    sh "$MODDIR/unlock_pcmode_windows.sh" >/dev/null 2>&1
fi

PC_MODE=$(settings get system zui_pc_mode)
PC_DPI=$(settings get secure legion_pc_mode_dpi)
case "$PC_DPI" in ""|null) PC_DPI=$(settings get system legion_pc_mode_dpi) ;; esac
HIDE_STYLUS=$(settings get secure legion_hide_stylus_pill)
case "$HIDE_STYLUS" in ""|null) HIDE_STYLUS=$(settings get system legion_hide_stylus_pill) ;; esac
PWR_PROFILE=$(settings get secure legion_pc_power_profile)
case "$PC_DPI" in ""|null) PC_DPI=360 ;; esac
case "$HIDE_STYLUS" in ""|null) HIDE_STYLUS=1 ;; esac
case "$PWR_PROFILE" in eco|balanced|max) ;; *) PWR_PROFILE=balanced ;; esac

if [ "$PC_MODE" = "1" ]; then
    wm density "$PC_DPI" >/dev/null 2>&1
    if [ "$HIDE_STYLUS" = "1" ]; then
        settings put secure pen_floating_all 0 >/dev/null 2>&1
    fi
    case "$PWR_PROFILE" in
        eco)
            settings put system peak_refresh_rate 60.0 >/dev/null 2>&1
            settings put system min_refresh_rate 60.0 >/dev/null 2>&1
            settings put system user_refresh_rate 60 >/dev/null 2>&1
            settings put global disable_window_blurs 1 >/dev/null 2>&1
            ;;
        max)
            settings put system peak_refresh_rate 120.0 >/dev/null 2>&1
            settings put system min_refresh_rate 60.0 >/dev/null 2>&1
            settings put system user_refresh_rate 120 >/dev/null 2>&1
            settings put global disable_window_blurs 0 >/dev/null 2>&1
            ;;
        *)
            settings put system peak_refresh_rate 90.0 >/dev/null 2>&1
            settings put system min_refresh_rate 60.0 >/dev/null 2>&1
            settings put system user_refresh_rate 90 >/dev/null 2>&1
            settings put global disable_window_blurs 0 >/dev/null 2>&1
            ;;
    esac
    TAB_NAV=$(settings get secure legion_tablet_nav_mode)
    if [ "$TAB_NAV" = "2" ]; then
        settings put system zui_navi_mode_prev 2 >/dev/null 2>&1
    fi
else
    wm density 440 >/dev/null 2>&1
    settings put secure pen_floating_all 1 >/dev/null 2>&1
    settings put global disable_window_blurs 0 >/dev/null 2>&1
    TAB_NAV=$(settings get secure legion_tablet_nav_mode)
    CUR_NAV=$(settings get secure navigation_mode)
    if [ "$TAB_NAV" = "2" ] && [ "$CUR_NAV" != "2" ]; then
        cmd overlay enable-exclusive --user 0 com.android.internal.systemui.navbar.gestural >/dev/null 2>&1
        settings put secure navigation_mode 2 >/dev/null 2>&1
        settings put system zui_navi_mode_prev 2 >/dev/null 2>&1
        settings put system launcher_navigation_mode 2 >/dev/null 2>&1
    fi
fi

# Ensure suite APKs run AOT-compiled ARM64 code (eliminates recurring JIT CPU overhead)
(
    for PKG in com.legion.macos.hook com.legion.macos.menubar; do
        if dumpsys package "$PKG" 2>/dev/null | grep -q "status=verify"; then
            cmd package compile -m speed "$PKG" >/dev/null 2>&1 || true
        fi
    done
) &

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
