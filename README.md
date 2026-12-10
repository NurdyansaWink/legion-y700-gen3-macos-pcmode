# Legion Y700 Gen 3 macOS PC Mode

[![Verify Build](https://github.com/NurdyansaWink/legion-y700-gen3-macos-pcmode/actions/workflows/verify-build.yml/badge.svg)](https://github.com/NurdyansaWink/legion-y700-gen3-macos-pcmode/actions/workflows/verify-build.yml)
![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)
![Target: TB321FU ZUI 17.5](https://img.shields.io/badge/Target-TB321FU%20ZUI%2017.5%20(Android%2016)-1f2937.svg)

Systemless macOS Sequoia desktop transformation for **Lenovo Legion Tab Y700 Gen 3 (`TB321FU`, ZUI 17.5 / Android 16)** PC Mode, keeping Tablet Mode stock and banking/Play Integrity scopes untouched.

*Bahasa Indonesia: baca [README.id.md](README.id.md).*

---

## Risk Notice (DWYOR - Do With Your Own Risk)

> [!CAUTION]
> **Read carefully before installing.** This project modifies system-level Android UI, window management (`system_server`), `com.android.systemui`, and display density on a rooted device.
>
> * **Proceed entirely at your own risk (DWYOR).** The author is not responsible for bootloops, SystemUI crashes, data loss, voided warranty, or incompatibilities after ZUI OTA firmware updates.
> * **Always back up important data** and know how to boot Magisk Safe Mode or remove `/data/adb/modules/zui_macos_pcmode` via ADB/recovery before flashing.
> * **Tested strictly on one firmware:** Lenovo Legion Tab Y700 Gen 3 (`TB321FU`) running **ZUI `17.5.10.319` (Android 16 / API 36)**. Do **not** flash on Gen 1 (`TB-9707F`), Gen 2 (`TB320FC`), Gen 4, or other Android versions without verifying hook signatures first.
> * **ZUI OTA updates:** Disable the Magisk module and Xposed hook before installing any ZUI system update, because bytecode offsets or obfuscated method names in `services.jar` / `ZuiSystemUI.apk` may change.
> * **Built-in safety net:** `service.sh` includes a 15-second **Safe-Mode Boot Guard** that restores `440 dpi`, disables all 3 RRO overlays and the hook module, and creates `disable` automatically if `com.android.systemui` fails to run after boot.

---

## Strict Prerequisites & Compatibility

| Requirement | Verified Version / Value | Notes |
|---|---|---|
| **Device Model** | Lenovo Legion Tab Y700 Gen 3 (`TB321FU`) | Verified via `ro.product.model == TB321FU` |
| **Firmware / OS** | ZUI `17.5.10.319` (Android 16 / SDK `36`) | Required for ZUI 17.5 `OVDesktopController`, `WindowDecoration`, and Binder TX code `12` |
| **Root Manager** | Magisk `28+` (tested on `31.1`) | Zygisk enabled |
| **Xposed Framework** | JingMatrix Vector `v2.2` (API 102) or LSPosed supporting Android 16 | Must hook only 3 scopes (`system`, `com.android.systemui`, `me.zhanghai.android.files`) |
| **File Manager** | [Material Files](https://github.com/zhanghai/MaterialFiles) `v1.7.5` (`me.zhanghai.android.files`) | Required for the PC-Mode-only macOS Finder / GNOME Nautilus layout |
| **PC Tooling (Optional)** | ADB (`android-tools`), JDK 17+, Android SDK `build-tools 34+` | Only needed for 1-command ADB install or rebuilding from source |

---

## Visual Showcase

Captured directly from a Lenovo Legion Tab Y700 Gen 3 (`TB321FU`, `2560 × 1600`, `360 dpi` PC Mode / `440 dpi` Tablet Mode).

| Fullscreen macOS Launchpad (GPU Blur + Search Pill) | macOS Quick Look & Floating Notification Banner |
|---|---|
| ![Fullscreen macOS Launchpad](docs/screenshots/10_launchpad_fullscreen_blur.png) | ![Quick Look & Notification Banner](docs/screenshots/11_notification_banner_macos.png) |

| Finder Quick Look Preview (`Spacebar` / Eye Button) | Desktop PC Mode (`360 dpi`, Freeform & Finder Status Bar) |
|---|---|
| ![Finder Quick Look Preview](docs/screenshots/12_finder_quicklook_preview.png) | ![Desktop PC Mode Overview](docs/screenshots/01_desktop_overview_360dpi.png) |

| macOS Control Center Popover (Top-Right Glass Grid) | Spotlight Search Modal (GPU Blur + Inline Calculator) |
|---|---|
| ![macOS Control Center Popover](docs/screenshots/07_control_center_popover.png) | ![Spotlight Search Modal](docs/screenshots/08_spotlight_search_modal.png) |

| About This Legion Glass Modal (Adreno 750 Blur) | Material Files Maximized (Traffic Lights + Status Bar) |
|---|---|
| ![About This Legion Modal](docs/screenshots/09_about_this_legion.png) | ![Finder Maximized](docs/screenshots/03_finder_nautilus_maximized.png) |

| Material Files Nautilus / Finder (Freeform) | Top Menu Bar `View` DPI & Orientation Picker |
|---|---|
| ![Finder Nautilus Freeform](docs/screenshots/02_finder_nautilus_freeform.png) | ![Menu Bar View DPI Picker](docs/screenshots/04_menubar_view_dpi_picker.png) |

| Portrait PC Mode (`1600 × 2560`, 4-Way Rotation) | Tablet Mode Isolation (`440 dpi`, Stock UI) |
|---|---|
| ![Portrait PC Mode](docs/screenshots/05_portrait_pcmode.png) | ![Tablet Mode Isolation](docs/screenshots/06_tablet_mode_isolation.png) |

---

## Features

* **Portrait & 4-Way Rotation in PC Mode:** Removes ZUI's hardcoded `SCREEN_ORIENTATION_LANDSCAPE` lock in `DisplayContent.getOrientation` and `PcModeBlackAnimation.fixOrientation`, while preserving fullscreen landscape games and external DisplayPort monitors.
* **macOS Traffic Lights, Hover Glyphs & Sequoia Window Tiling:** Moves `[Close, Minimize, Maximize]` to the left with synchronized hover glyphs (`×`, `−`, `⤢`), dimmed unfocused state, Freeform window defaults, preserved Traffic Lights when maximized, and a long-press Green button menu (`Tile Left/Right Half`, `Fill Safe Desktop`, `Center Window`) powered natively via WM Shell `WindowContainerTransaction`.
* **Deduplicated Floating Glass Dock & Fullscreen Blurred Launchpad:** Uniform `36dp` icons centered in Landscape and Portrait, permanent **Finder** (live active dot, deduplicated against running Material Files), native SystemUI `BackgroundBlurDrawable` frosted glass (`72px` blur + `1px` specular rim), hover magnification (`1.15x`) + tooltips, and a **Launchpad** Dock icon opening a fullscreen GPU-blurred macOS app grid (`6` columns Landscape / `4` Portrait + top search pill).
* **True Scoped Frosted Glass Blur, Spotlight, Control Center, Notification Banners & About Dialog (`MacMenuBarCompanion v2.4.0`):** Unlocks native Snapdragon 8 Gen 3 SurfaceFlinger GPU blur (`ro.surface_flinger.supports_background_blur=1`) with true **scoped `Window.setBackgroundBlurRadius` (`64–88px`)** + `Theme_Translucent_NoTitleBar` + `1px` specular rims across the Top Menu Bar, all dropdown menus (`Apple`, `File`, `View`, `Window`), top-right **macOS Control Center**, PC-Mode-only **Notification Banners** & **Notification Center Drawer**, **Spotlight Search** modal, and **About This Legion** hardware card. Physical keyboard shortcuts remain untouched (stock Android/Windows bindings).
* **Universal PC-Mode-Only Auto-DPI (`360 dpi` ↔ `440 dpi`) & Auto-Hide Stylus Pill:** Automatically switches display density to `360 dpi` (`1138 × 711dp`, `sw711dp`) and hides Lenovo's edge stylus pill (`pen_floating_all=0`) in PC Mode, then restores `440 dpi` and `pen_floating_all=1` in Tablet Mode. Uses public `IBinder.transact(12)` with `WRITE_SECURE_SETTINGS` (zero polling, zero lockscreen flicker, zero Xposed injection into user/banking apps).
* **GNOME Nautilus / macOS Finder Layout + Frosted Glass Quick Look & Right-Click Menu (`ZuiMacOSHook v2.6.0`, PC Mode Only):** Enables Material Files' native `PersistentDrawerLayout` (`206dp` split-pane left sidebar), clean single-line `44dp` headerbar with 4 vector buttons (`Up`, `New`, `Grid/List`, `Quick Look Eye`), GTK4-style Pathbar pills, hidden mobile FAB, `48 × 39dp` Sky-Blue 3D folders (`3-8` columns), `46dp` List View, bottom **Finder Status Bar** (`item count · available storage`), mouse **Right-Click Context Menu** (`BUTTON_SECONDARY`), and dual-layer frosted glass **Quick Look** (`Spacebar` or Eye button) supporting images, native `PdfRenderer` PDFs, and monospace code/text previews. Reverts cleanly to stock Material Files in Tablet Mode.
* **Typography & 18-State macOS Cursor Set:** Bundles 18 weights of the open-source **Inter** font family (`SIL OFL 1.1`) and 18 macOS vector pointer states (`arrow`, `hand`, `text`, `grab`, `grabbing`, 4 resize arrows, `all_scroll`, `crosshair`, `copy`, `alias`, `context_menu`, `nodrop`, `help`, `zoom_in`, `zoom_out`; `20/20` framework idmap).
* **Play Integrity & Banking Friendly:** Xposed scope is restricted strictly to `system`, `com.android.systemui`, and `me.zhanghai.android.files`.

---

## System Architecture

```mermaid
flowchart TD
    Boot["Magisk Module: zui_macos_pcmode v1.4.0"] --> RRO["3 Systemless RROs (SystemUI, 18-State Cursor, Material Files)"]
    Boot --> Blur["system.prop: SurfaceFlinger GPU Blur (Adreno 750) + Inter Fonts"]
    Boot --> Guard["service.sh: RROs, NotificationListener, Boot DPI/Stylus Sync, Safe-Mode Guard"]

    Hook["ZuiMacOSHook v2.6.0 (Vector / Xposed)"] --> WM["system_server: 4-Way PC Rotation, Freeform Default, Safe Bounds"]
    Hook --> SysUI["com.android.systemui: Traffic Lights + Tiling, Blurred Glass Dock + Launchpad"]
    Hook --> Finder["me.zhanghai.android.files: Nautilus Sidebar, Glass Quick Look, Right-Click, Status Bar"]

    Companion["MacMenuBarCompanion v2.4.0 (Accessibility + NotificationListener)"] --> Bar["Scoped Frosted Glass Menu Bar + Control Center + Spotlight + Launchpad + Notifications"]
    Companion --> DPI["Auto-DPI (360 <-> 440 dpi) & Auto-Hide Stylus Pill Observer"]
```

Detailed technical notes on the ZUI 17.5 hooks and bytecode findings live in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## Quickstart Installation

### Method 1: One-Command ADB Install (Recommended)

1. Connect your Legion Tab Y700 Gen 3 (`TB321FU`) via USB or Wireless ADB and ensure Magisk + Vector + Material Files are installed.
2. Download the latest release assets from **GitHub Releases** into `dist/` (or let `install.sh` build them automatically if JDK 17 + Android SDK are installed):

```bash
git clone https://github.com/NurdyansaWink/legion-y700-gen3-macos-pcmode.git
cd legion-y700-gen3-macos-pcmode
./scripts/install.sh
```

### Method 2: Manual On-Device Install (No PC Required)

1. Download these 3 files from **GitHub Releases** and verify `SHA256SUMS.txt`:
   * `zui_macos_pcmode_v1.4.0.zip`
   * `ZuiMacOSHook_v2.6.0.apk`
   * `MacMenuBarCompanion_v2.4.0.apk`
2. Open **Magisk Manager** → **Modules** → **Install from storage** → select `zui_macos_pcmode_v1.4.0.zip` (do not reboot yet).
3. Install `ZuiMacOSHook_v2.6.0.apk` and `MacMenuBarCompanion_v2.4.0.apk`.
4. Open **Vector / LSPosed Manager** → enable **Legion macOS PC Hook** → select **ONLY** these 3 scopes:
   * `System Framework` (`system`)
   * `System UI` (`com.android.systemui`)
   * `Material Files` (`me.zhanghai.android.files`)
5. Reboot the tablet. `service.sh` automatically enables all 3 RRO overlays, grants `WRITE_SECURE_SETTINGS` and `WRITE_SETTINGS`, activates the Top Menu Bar AccessibilityService, and syncs `360 dpi` when you enter PC Mode.

### Optional: Custom Wallpapers & WhiteSur App Icons

* **Wallpapers:** Place your preferred Dark and Light wallpapers at `/sdcard/Pictures/macOS_Wallpapers/Sonoma-dark-2560x1600.jpg` and `/sdcard/Pictures/macOS_Wallpapers/Sonoma-light-2560x1600.jpg` to use the 1-tap theme toggle in the `View` menu. Apple wallpapers are intentionally not bundled in this repository.
* **WhiteSur Icons:** Clone [WhiteSur-icon-theme](https://github.com/vinceliuice/WhiteSur-icon-theme) and run `python3 scripts/patch_zui_icons.py --whitesur-dir /path/to/WhiteSur-icon-theme/src/apps/scalable` to patch your device's local ZUI theme pack with automatic `.orig` backup.

---

## Building from Source

Requires Python 3.10+, JDK 17+, and Android SDK (`build-tools;34.0.0` + `platforms;android-34`):

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
python3 scripts/build_all.py
```

All signed APKs, the flashable Magisk ZIP, and `SHA256SUMS.txt` are generated under `dist/`.

---

## Rollback / Uninstall

From a PC via ADB:

```bash
./scripts/uninstall.sh
```

Or on-device via root terminal:

```bash
su -c 'wm density 440; touch /data/adb/modules/zui_macos_pcmode/remove; /data/adb/modules/zygisk_vector/cli modules disable com.legion.macos.hook; reboot'
```

See [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) for recovery procedures if you encounter display or SystemUI issues.

---

## License & Credits

* Source code, RRO overlays, hook module, companion app, and scripts: **MIT License** ([LICENSE](LICENSE)).
* Bundled **Inter** font family (18 weights): **SIL Open Font License 1.1** ([LICENSES/OFL-1.1-Inter.txt](LICENSES/OFL-1.1-Inter.txt)).
* Compatible third-party upstream tools (not bundled): [Material Files](https://github.com/zhanghai/MaterialFiles), [Magisk](https://github.com/topjohnwu/Magisk), [JingMatrix Vector](https://github.com/JingMatrix/Vector), and [WhiteSur Icon Theme](https://github.com/vinceliuice/WhiteSur-icon-theme).
