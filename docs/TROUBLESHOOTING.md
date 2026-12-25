# Troubleshooting & Recovery Guide

## 1. Emergency Recovery (Bootloop or SystemUI Crash)

### Automatic Safe-Mode Boot Guard
Wait 25 seconds after boot. If `com.android.systemui` is not running, `service.sh` automatically:
1. Resets display density back to `440 dpi`.
2. Disables all 3 RRO overlays.
3. Disables `com.legion.macos.hook` in Vector.
4. Marks `/data/adb/modules/zui_macos_pcmode/disable` so the next reboot starts clean.

### Manual Recovery via ADB
If the device boots with a black screen or crashing SystemUI:

```bash
adb shell "su -c 'wm density 440; touch /data/adb/modules/zui_macos_pcmode/disable; /data/adb/modules/zygisk_vector/cli modules disable com.legion.macos.hook; reboot'"
```

### Magisk Safe Mode (Without ADB)
Trigger Magisk Core-Only / Safe Mode (hardware key combo or Magisk recovery boot), then remove `zui_macos_pcmode` from Magisk Manager and uninstall `com.legion.macos.hook`.

---

## 2. Common Issues & Fixes

| Symptom | Cause | Fix |
|---|---|---|
| **Display stays at `360 dpi` in Tablet Mode** | `MacMenuBarService` AccessibilityService was killed or lacks `WRITE_SECURE_SETTINGS` | Run `adb shell "su -c 'pm grant com.legion.macos.menubar android.permission.WRITE_SECURE_SETTINGS; wm density 440'"` and verify AccessibilityService is enabled in Android Settings. |
| **Material Files crashes immediately after live RRO replacement** | Stale `/data/resource-cache/*MaterialFilesMacOSOverlay*idmap` after replacing a mounted overlay without regenerating idmap | Regenerate live without reboot: `adb shell "su -c 'cmd overlay disable com.legion.macos.materialfiles.overlay && cmd overlay enable com.legion.macos.materialfiles.overlay'"` or reboot once. |
| **Traffic Lights stay on the right / Dock not centered** | Vector hook scope missing `com.android.systemui` or tablet was not rebooted after enabling hook | Verify `/data/adb/modules/zygisk_vector/cli scope ls com.legion.macos.hook` lists `system`, `com.android.systemui`, and `me.zhanghai.android.files`, then reboot. |
| **Top Menu Bar covers fullscreen video or game controls** | App window top coordinate is below `48dp` guard or window reported as Freeform | Tap the green Maximize button or enter true fullscreen; the Top Menu Bar automatically hides whenever any foreground window touches `r.top < 48dp`. |
| **Material Files shows old icon or folders** | RRO overlay disabled or lower priority than OEM overlay | Run `adb shell "su -c 'cmd overlay enable com.legion.macos.materialfiles.overlay && cmd overlay set-priority com.legion.macos.materialfiles.overlay highest'"` and force-stop Material Files. |
| **Fonts or UI look too small at `360 dpi`** | Personal viewing distance preference on 8.8-inch display | Tap **`View`** on the Top Menu Bar and pick **`380 dpi`** or **`400 dpi`** (takes effect immediately without reboot). For more workspace, pick **`320`**, **`300`** or **`280 dpi`** (MenuBar v2.6.1+, also in Control Center). |
