# Technical Architecture & ZUI 17.5 Findings

This document summarizes the engineering root causes identified on **Lenovo Legion Tab Y700 Gen 3 (`TB321FU`, ZUI `17.5.10.319`, Android 16 / API 36)** and how each layer of this project addresses them without modifying `/system` permanently.

---

## 1. Layer Breakdown

1. **Systemless Magisk Module (`zui_macos_pcmode v1.2.1`)**
   * Mounts 3 Runtime Resource Overlays (RROs) under `/system/product/overlay/`:
     * `ZuiSystemUIMacOSOverlay.apk`: Traffic Lights drawables (104×104 supersampled), `14dp` window corner radius, `34dp` caption bar height, `5dp` circular Dock running indicator, and uniform `36dp` Dock icons (`44dp` slot width).
     * `FrameworkMacOSCursorOverlay.apk`: macOS black arrow pointer with crisp white border.
     * `MaterialFilesMacOSOverlay.apk`: macOS Sequoia Finder adaptive vector icon, 3D Sky-Blue folder vectors, `208dp` sidebar max width, and Sequoia/Libadwaita Light & Dark surface/accent colors (`#1B1D20`, `#FFFFFF`, `#0A84FF`, `#007AFF`).
   * Mounts 18 TrueType weights of **Inter** (`SIL OFL 1.1`) mapped in `fonts.xml` and `font_fallback.xml`.
   * Executes `post-fs-data.sh` (one-time package cache flush per version) and `service.sh` (RRO enablement, `WRITE_SECURE_SETTINGS` grant, AccessibilityService persistence, boot DPI sync, and a 15-second SystemUI Safe-Mode Boot Guard).

2. **Vector / Xposed Module (`ZuiMacOSHook v2.3.2`)**
   * **Scope `system` (`system_server`):**
     * *Portrait PC Mode Enablement:* ZUI 17.5 hardcodes `SCREEN_ORIENTATION_LANDSCAPE (0)` in `DisplayContent.getOrientation()` when `OVDesktopController.isUnderPcDesktopMode()` is true, and calls `freezeDisplayRotation(0, ROTATION_90)` inside `PcModeBlackAnimation.fixOrientation()`. Hooking both methods restores full 4-way rotation on internal display `0` while respecting fullscreen games and external DisplayPort displays.
     * *Default Freeform & Safe Bounds:* Persisted `/data/system_ce/0/launch_params/*.xml` entries inherit `windowing_mode=1` (Fullscreen) from Tablet Mode. `LaunchParamsController.calculate` converts stale fullscreen launches for resizable desktop apps into centered `WINDOWING_MODE_FREEFORM (5)` windows clamped below the Top Menu Bar (`top >= 140px`) and above the Floating Dock (`bottom <= dh - 156px`).
   * **Scope `com.android.systemui`:**
     * *Left Traffic Lights & Maximized Visibility:* Reorders window caption buttons to `[Close, Minimize, Maximize]` on the left with optically centered titles. Hooks concrete (non-abstract) `WindowDecoration.relayout`, `setCaptionVisibility`, and `updateCaptionInsets` overloads so Traffic Lights remain visible on maximized desktop windows while still auto-hiding for immersive video and games (`(requestedVisibleTypes & statusBars) == 0`).
     * *Floating Centered Dock:* Collapses hidden taskbar slots with `View.GONE`, injects permanent vector `FinderDockIcon` and `LaunchpadDockIcon` views, and dynamically centers `WorkNavLayout` in both Landscape and Portrait.
   * **Scope `me.zhanghai.android.files` (Strictly Gated by `isPcMode(ctx)`):**
     * *Persistent Split-Pane Sidebar:* `TB321FU` at stock `440dpi` reports `sw582dp` (`< 600dp`), preventing Android from loading `res/layout-sw600dp-land-v13/file_list_fragment_include.xml` (`PersistentDrawerLayout`). Overriding `smallestScreenWidthDp = 600` exclusively inside `me.zhanghai.android.files` during Landscape PC Mode activates the native desktop split-pane sidebar (`206dp`), styled with `38dp` rounded-pill rows (`0px` clipping).
     * *Nautilus Headerbar & Pathbar:* Styles `CoordinatorAppBarLayout` (`44dp` flat surface), hides `ThemedSpeedDialView` (`View.GONE`), injects 3 vector `NautilusActionButton` controls (`Up`, `New Folder/File`, `Grid/List`), and renders `BreadcrumbLayout` segments as GTK4-style Pathbar pills.
     * *Zero-Flash Grid & List Tiles:* Hooks `LinearLayout.onMeasure` synchronously before measurement to size folder thumbnails to `48 × 39dp` (`Gravity.CENTER`, `AspectRatioFrameLayout 1.82`, `3-8` adaptive columns), soften `thumbnailOutlineView` cards, and compact List View rows to `46dp`.

3. **Companion Service (`MacMenuBarCompanion v2.1.1`)**
   * Renders a `26-28dp` macOS Top Menu Bar (`TYPE_ACCESSIBILITY_OVERLAY`, zero Dim Layer) with `Apple`, `File`, `View`, and `Window` dropdowns, 1-tap Rotate button, and auto-hide on fullscreen windows (`r.top < 48dp`), lockscreen, and Tablet Mode.
   * *Universal PC-Mode-Only Auto-DPI:* Stock ZUI 17.5 overrides `400dpi` physical density up to `440dpi` (`sw582dp`), forcing Android apps into phone layouts. `MacMenuBarService` observes `Settings.System.zui_pc_mode` (ignoring lockscreen state to eliminate lock/unlock flicker) and calls `IWindowManager.setForcedDisplayDensityForUser(0, dpi, 0)` directly through public SDK `IBinder.transact(12)` (verified from `TB321FU` `framework.jar` `classes4.dex`) with `WRITE_SECURE_SETTINGS`. Entering PC Mode activates `360dpi` (`1138 × 711dp`, `sw711dp`), enabling native 2-pane tablet/desktop layouts across all apps without injecting Xposed into them; exiting PC Mode restores `440dpi`.

---

## 2. Security & Play Integrity Isolation

* Xposed/Vector hooks are strictly scoped to 3 packages (`system`, `com.android.systemui`, `me.zhanghai.android.files`). No third-party banking, e-commerce, or game packages are injected.
* `MacMenuBarCompanion` requires `WRITE_SECURE_SETTINGS` solely for Binder display density switching and `WRITE_SETTINGS` for orientation control; it holds no `INTERNET` permission.
