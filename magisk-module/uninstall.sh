#!/system/bin/sh
# Runs automatically when user uninstalls zui_macos_pcmode via Magisk Manager
wm density 440 >/dev/null 2>&1 || true
settings put secure pen_floating_all 1 >/dev/null 2>&1 || true
cmd notification disallow_listener com.legion.macos.menubar/com.legion.macos.menubar.MacNotificationListener 0 >/dev/null 2>&1 || true
for OVL in com.legion.macos.systemui.overlay com.legion.macos.cursor.overlay com.legion.macos.materialfiles.overlay; do
    cmd overlay disable --user 0 "$OVL" >/dev/null 2>&1 || true
done
rm -rf /data/system/package_cache/* >/dev/null 2>&1 || true
