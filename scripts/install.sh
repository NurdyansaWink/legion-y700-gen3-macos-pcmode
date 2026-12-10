#!/usr/bin/env bash
# Safe 1-command ADB installer for Lenovo Legion Tab Y700 Gen 3 (TB321FU, ZUI 17.5 / Android 16).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIST="$ROOT/dist"

YES=0
NO_REBOOT=0
SERIAL=""

while [[ $# -gt 0 ]]; do
    case "$1" in
        -y|--yes) YES=1; shift ;;
        --no-reboot) NO_REBOOT=1; shift ;;
        -s|--serial) SERIAL="$2"; shift 2 ;;
        -h|--help)
            echo "Usage: $0 [-s <adb-serial>] [-y|--yes] [--no-reboot]"
            exit 0
            ;;
        *) echo "Unknown option: $1" >&2; exit 1 ;;
    esac
done

ADB=(adb)
if [[ -n "$SERIAL" ]]; then
    ADB=(adb -s "$SERIAL")
fi

echo "======================================================================"
echo " Lenovo Legion Tab Y700 Gen 3 (TB321FU): macOS PC Mode Installer"
echo " WARNING (DWYOR): This installs a Magisk module, 3 systemless RROs,"
echo " an Xposed/Vector hook (system, SystemUI, Material Files), and a"
echo " Top Menu Bar companion with WRITE_SECURE_SETTINGS (Auto-DPI)."
echo " Tested ONLY on TB321FU ZUI 17.5 (Android 16 / API 36)."
echo " Proceed at your own risk. Rollback anytime via scripts/uninstall.sh."
echo "======================================================================"

if [[ "$YES" -ne 1 ]]; then
    read -r -p "Continue installation? [y/N]: " ans
    [[ "$ans" =~ ^[Yy]$ ]] || { echo "Aborted."; exit 0; }
fi

# 1. Verify ADB connection & strict device/OS prerequisites
"${ADB[@]}" get-state >/dev/null 2>&1 || { echo "[ERROR] No ADB device connected." >&2; exit 1; }

MODEL=$("${ADB[@]}" shell getprop ro.product.model | tr -d '\r')
SDK=$("${ADB[@]}" shell getprop ro.build.version.sdk | tr -d '\r')
ZUI=$("${ADB[@]}" shell getprop ro.com.zui.version | tr -d '\r')

echo "[INFO] Detected device: model=${MODEL} sdk=${SDK} zui=${ZUI}"
if [[ "$MODEL" != "TB321FU" ]]; then
    echo "[ERROR] Unsupported device '$MODEL'. This package targets Lenovo Legion Tab Y700 Gen 3 (TB321FU) only." >&2
    exit 1
fi
if [[ "$SDK" != "36" ]]; then
    echo "[WARN] Expected Android 16 (SDK 36), detected SDK ${SDK}."
    if [[ "$YES" -ne 1 ]]; then
        read -r -p "Continue anyway (DWYOR)? [y/N]: " ans2
        [[ "$ans2" =~ ^[Yy]$ ]] || exit 1
    fi
fi

"${ADB[@]}" shell "su -c 'id'" | grep -q "uid=0" || { echo "[ERROR] Magisk root (su) is required." >&2; exit 1; }
"${ADB[@]}" shell "su -c 'test -x /data/adb/modules/zygisk_vector/cli'" || {
    echo "[WARN] JingMatrix Vector CLI not found at /data/adb/modules/zygisk_vector/cli."
    echo "       You must manually enable ZuiMacOSHook and check scopes (system, com.android.systemui, me.zhanghai.android.files) in your Xposed manager."
}

if ! "${ADB[@]}" shell "pm path me.zhanghai.android.files" >/dev/null 2>&1; then
    echo "[WARN] Material Files (me.zhanghai.android.files) is not installed yet."
    echo "       Install it from Play Store / F-Droid / GitHub to use the macOS Finder / Nautilus mode."
fi

# 2. Ensure artifacts exist in dist/ (build automatically if absent)
MAGISK_ZIP=$(ls "$DIST"/zui_macos_pcmode_*.zip 2>/dev/null | head -n 1 || true)
HOOK_APK=$(ls "$DIST"/ZuiMacOSHook_*.apk 2>/dev/null | head -n 1 || true)
MENUBAR_APK=$(ls "$DIST"/MacMenuBarCompanion_*.apk 2>/dev/null | head -n 1 || true)

if [[ -z "$MAGISK_ZIP" || -z "$HOOK_APK" || -z "$MENUBAR_APK" ]]; then
    echo "[INFO] Artifacts missing in dist/, running scripts/build_all.py..."
    python3 "$ROOT/scripts/build_all.py"
    MAGISK_ZIP=$(ls "$DIST"/zui_macos_pcmode_*.zip | head -n 1)
    HOOK_APK=$(ls "$DIST"/ZuiMacOSHook_*.apk | head -n 1)
    MENUBAR_APK=$(ls "$DIST"/MacMenuBarCompanion_*.apk | head -n 1)
fi

# 3. Install Magisk module (systemless)
echo "[1/4] Installing Magisk module: $(basename "$MAGISK_ZIP")"
"${ADB[@]}" push "$MAGISK_ZIP" /data/local/tmp/zui_macos_pcmode.zip >/dev/null
"${ADB[@]}" shell "su -c 'magisk --install-module /data/local/tmp/zui_macos_pcmode.zip && rm -f /data/local/tmp/zui_macos_pcmode.zip'"

# 4. Install Hook & MenuBar APKs
echo "[2/4] Installing $(basename "$HOOK_APK") and $(basename "$MENUBAR_APK")"
"${ADB[@]}" install -r "$HOOK_APK"
"${ADB[@]}" install -r "$MENUBAR_APK"

# 5. Configure Vector scopes (4 strict scopes only: preserves Play Integrity / banking safety)
echo "[3/4] Configuring Vector module & scopes (system, com.android.systemui, me.zhanghai.android.files, com.zui.desktoplauncher)"
"${ADB[@]}" shell "su -c '
if [ -x /data/adb/modules/zygisk_vector/cli ]; then
    /data/adb/modules/zygisk_vector/cli modules enable com.legion.macos.hook || true
    /data/adb/modules/zygisk_vector/cli scope set com.legion.macos.hook system/0 com.android.systemui/0 me.zhanghai.android.files/0 com.zui.desktoplauncher/0 || true
fi
'"

# 6. Grant permissions & enable AccessibilityService for MacMenuBarCompanion
echo "[4/4] Granting companion permissions & setting default PC Mode scale (360 dpi)"
"${ADB[@]}" shell "su -c '
pm grant com.legion.macos.menubar android.permission.WRITE_SECURE_SETTINGS 2>/dev/null || true
appops set com.legion.macos.menubar SYSTEM_ALERT_WINDOW allow 2>/dev/null || true
appops set com.legion.macos.menubar WRITE_SETTINGS allow 2>/dev/null || true
CUR_DPI=\$(settings get secure legion_pc_mode_dpi)
case \"\$CUR_DPI\" in \"\"|null) settings put secure legion_pc_mode_dpi 360 ;; esac
SVC=com.legion.macos.menubar/com.legion.macos.menubar.MacMenuBarService
CUR=\$(settings get secure enabled_accessibility_services)
if [ \"\$CUR\" = \"null\" ] || [ -z \"\$CUR\" ]; then
    settings put secure enabled_accessibility_services \"\$SVC\"
elif ! echo \"\$CUR\" | grep -q \"\$SVC\"; then
    settings put secure enabled_accessibility_services \"\$CUR:\$SVC\"
fi
settings put secure accessibility_enabled 1
cmd notification allow_listener com.legion.macos.menubar/com.legion.macos.menubar.MacNotificationListener 0 2>/dev/null || true
cmd package compile -m speed -f com.legion.macos.hook com.legion.macos.menubar >/dev/null 2>&1 || true
if [ -f /data/adb/modules_update/zui_macos_pcmode/unlock_pcmode_windows.sh ]; then
    sh /data/adb/modules_update/zui_macos_pcmode/unlock_pcmode_windows.sh 2>/dev/null || true
elif [ -f /data/adb/modules/zui_macos_pcmode/unlock_pcmode_windows.sh ]; then
    sh /data/adb/modules/zui_macos_pcmode/unlock_pcmode_windows.sh 2>/dev/null || true
fi
'"

echo "[DONE] Installation complete."
if [[ "$NO_REBOOT" -eq 1 ]]; then
    echo "[INFO] --no-reboot specified. Reboot your tablet manually so Magisk RROs & system_server hooks take effect."
else
    echo "[INFO] Rebooting tablet in 3 seconds to activate Magisk overlays & system_server hooks..."
    sleep 3
    "${ADB[@]}" reboot
fi
