#!/usr/bin/env bash
# Clean 1-command rollback to stock Lenovo ZUI 17.5 PC Mode.
set -euo pipefail

SERIAL=""
NO_REBOOT=0

while [[ $# -gt 0 ]]; do
    case "$1" in
        -s|--serial) SERIAL="$2"; shift 2 ;;
        --no-reboot) NO_REBOOT=1; shift ;;
        -h|--help)
            echo "Usage: $0 [-s <adb-serial>] [--no-reboot]"
            exit 0
            ;;
        *) echo "Unknown option: $1" >&2; exit 1 ;;
    esac
done

ADB=(adb)
if [[ -n "$SERIAL" ]]; then
    ADB=(adb -s "$SERIAL")
fi

"${ADB[@]}" get-state >/dev/null 2>&1 || { echo "[ERROR] No ADB device connected." >&2; exit 1; }

echo "[1/4] Restoring stock ZUI display density (440 dpi) and stylus pill..."
"${ADB[@]}" shell "su -c 'wm density 440; settings put system peak_refresh_rate 120.0 2>/dev/null || true; settings put system user_refresh_rate 120 2>/dev/null || true; settings put global disable_window_blurs 0 2>/dev/null || true; settings put secure pen_floating_all 1 2>/dev/null || true; settings delete secure legion_pc_mode_dpi 2>/dev/null || true; settings delete secure legion_hide_stylus_pill 2>/dev/null || true; settings delete secure legion_desktop_icon_size 2>/dev/null || true; settings delete secure legion_pc_power_profile 2>/dev/null || true; settings delete secure legion_tablet_nav_mode 2>/dev/null || true; settings delete system legion_pc_mode_dpi 2>/dev/null || true; settings delete system legion_hide_stylus_pill 2>/dev/null || true'"

echo "[2/4] Disabling RRO overlays & removing Magisk module..."
"${ADB[@]}" shell "su -c '
for OVL in com.legion.macos.systemui.overlay com.legion.macos.cursor.overlay com.legion.macos.materialfiles.overlay; do
    cmd overlay disable --user 0 \"\$OVL\" 2>/dev/null || true
done
if [ -f /data/adb/modules/zui_macos_pcmode/backup/mostbeautiful_res.zip.orig ]; then
    cp /data/adb/modules/zui_macos_pcmode/backup/mostbeautiful_res.zip.orig /data/system/theme/icons/mostbeautiful/res.zip
    chown system:system /data/system/theme/icons/mostbeautiful/res.zip
    chmod 664 /data/system/theme/icons/mostbeautiful/res.zip
fi
if [ -f /data/system/zui/pcmode/pcmode_app_window_config.xml ] && grep -q \"zui_macos_pcmode_selective_unlock\" /data/system/zui/pcmode/pcmode_app_window_config.xml 2>/dev/null; then
    rm -f /data/system/zui/pcmode/pcmode_app_window_config.xml 2>/dev/null || true
fi
touch /data/adb/modules/zui_macos_pcmode/remove 2>/dev/null || true
rm -rf /data/adb/modules/zui_macos_pcmode /data/system/package_cache/*
'"

echo "[3/4] Disabling Vector hook & uninstalling companion APKs..."
"${ADB[@]}" shell "su -c '
cmd notification disallow_listener com.legion.macos.menubar/com.legion.macos.menubar.MacNotificationListener 0 2>/dev/null || true
if [ -x /data/adb/modules/zygisk_vector/cli ]; then
    /data/adb/modules/zygisk_vector/cli modules disable com.legion.macos.hook 2>/dev/null || true
fi
'"
"${ADB[@]}" uninstall com.legion.macos.hook >/dev/null 2>&1 || true
"${ADB[@]}" uninstall com.legion.macos.menubar >/dev/null 2>&1 || true

echo "[4/4] Rollback complete."
if [[ "$NO_REBOOT" -eq 0 ]]; then
    echo "Rebooting tablet in 3 seconds..."
    sleep 3
    "${ADB[@]}" reboot
else
    echo "Reboot manually to finish restoring stock ZUI 17.5."
fi
