# Legion Y700 Gen 3 macOS PC Mode (Panduan Bahasa Indonesia)

[![Verify Build](https://github.com/NurdyansaWink/legion-y700-gen3-macos-pcmode/actions/workflows/verify-build.yml/badge.svg)](https://github.com/NurdyansaWink/legion-y700-gen3-macos-pcmode/actions/workflows/verify-build.yml)
![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)
![Target: TB321FU ZUI 17.5](https://img.shields.io/badge/Target-TB321FU%20ZUI%2017.5%20(Android%2016)-1f2937.svg)

Modifikasi systemless untuk mengubah **PC Mode** pada **Lenovo Legion Tab Y700 Gen 3 (`TB321FU`, ZUI 17.5 / Android 16)** menyerupai desktop **macOS Sequoia**, sambil menjaga Mode Tablet tetap standar dan aman bagi aplikasi perbankan serta Play Integrity.

*English documentation: [README.md](README.md).*

---

## Catatan Risiko (DWYOR - Do With Your Own Risk)

> [!CAUTION]
> **Baca dengan teliti sebelum memasang.** Proyek ini memodifikasi antarmuka sistem Android, manajemen jendela (`system_server`), `com.android.systemui`, dan kepadatan layar (`wm density`) pada perangkat berstatus root.
>
> * **Segala risiko ditanggung pengguna (DWYOR).** Pengembang tidak bertanggung jawab atas *bootloop*, *crash* SystemUI, kehilangan data, hangusnya garansi, maupun ketidakcocokan setelah pembaruan OTA ZUI.
> * **Selalu cadangkan data penting terlebih dahulu** dan pastikan Anda memahami cara masuk *Magisk Safe Mode* atau menghapus `/data/adb/modules/zui_macos_pcmode` via ADB/recovery sebelum memasang.
> * **Hanya diuji pada 1 perangkat & firmware:** Lenovo Legion Tab Y700 Gen 3 (`TB321FU`) dengan **ZUI `17.5.10.319` (Android 16 / API 36)**. Jangan dipasang pada Y700 Gen 1 (`TB-9707F`), Gen 2 (`TB320FC`), Gen 4, atau versi Android lain tanpa memverifikasi kecocokan kelas sistem terlebih dahulu.
> * **Pembaruan OTA ZUI:** Nonaktifkan modul Magisk dan modul Xposed/Vector sebelum memasang pembaruan sistem ZUI karena metode internal di `services.jar` atau `ZuiSystemUI.apk` dapat berubah.
> * **Pengaman otomatis bawaan (*Safe-Mode Boot Guard*):** Jika `com.android.systemui` tidak berjalan dalam 15 detik pasca-boot, `service.sh` otomatis memulihkan kepadatan layar ke `440 dpi`, menonaktifkan seluruh 3 RRO dan hook Vector, lalu menandai modul `disable`.

---

## Syarat Wajib & Kompatibilitas

| Syarat | Versi / Nilai Teruji | Keterangan |
|---|---|---|
| **Model Perangkat** | Lenovo Legion Tab Y700 Gen 3 (`TB321FU`) | Dicek otomatis oleh `install.sh` via `ro.product.model` |
| **Firmware & OS** | ZUI `17.5.10.319` (Android 16 / SDK `36`) | Dibutuhkan untuk hook ZUI 17.5 & kode transaksi Binder `12` |
| **Akses Root** | Magisk `28+` (teruji di `31.1`) | Wajib mengaktifkan Zygisk |
| **Framework Xposed** | JingMatrix Vector `v2.2` (API 102) atau LSPosed Android 16 | Scope ketat hanya 3 paket (`system`, `com.android.systemui`, `me.zhanghai.android.files`) |
| **Manajer Berkas** | [Material Files](https://github.com/zhanghai/MaterialFiles) `v1.7.5` (`me.zhanghai.android.files`) | Wajib untuk tampilan Finder / GNOME Nautilus khusus PC Mode |
| **Perangkat PC (Opsional)** | ADB (`android-tools`), JDK 17+, Android SDK `build-tools 34+` | Hanya diperlukan untuk instalasi 1-perintah dari PC atau build mandiri |

---

## Galeri Hasil

Tangkapan layar asli langsung dari Lenovo Legion Tab Y700 Gen 3 (`TB321FU`, `2560 × 1600`, `360 dpi` PC Mode dan `440 dpi` Mode Tablet).

| Fullscreen macOS Launchpad (GPU Blur + Search Pill) | macOS Quick Look & Floating Notification Banner |
|---|---|
| ![Fullscreen macOS Launchpad](docs/screenshots/10_launchpad_fullscreen_blur.png) | ![Quick Look & Notification Banner](docs/screenshots/11_notification_banner_macos.png) |

| Finder Quick Look Preview (`Spacebar` / Tombol Mata) | Desktop PC Mode (`360 dpi`, Freeform & Finder Status Bar) |
|---|---|
| ![Finder Quick Look Preview](docs/screenshots/12_finder_quicklook_preview.png) | ![Desktop PC Mode Overview](docs/screenshots/01_desktop_overview_360dpi.png) |

| Popover macOS Control Center (Kanan-Atas) | Spotlight Search Modal (GPU Blur + Kalkulator Inline) |
|---|---|
| ![macOS Control Center Popover](docs/screenshots/07_control_center_popover.png) | ![Spotlight Search Modal](docs/screenshots/08_spotlight_search_modal.png) |

| Dialog Kaca About This Legion (Adreno 750 Blur) | Material Files Maximized (Traffic Lights + Status Bar) |
|---|---|
| ![About This Legion Modal](docs/screenshots/09_about_this_legion.png) | ![Finder Maximized](docs/screenshots/03_finder_nautilus_maximized.png) |

| Material Files Gaya Nautilus / Finder (Freeform) | Dropdown `View` Top Menu Bar (Pemilih Skala DPI) |
|---|---|
| ![Finder Nautilus Freeform](docs/screenshots/02_finder_nautilus_freeform.png) | ![Menu Bar View DPI Picker](docs/screenshots/04_menubar_view_dpi_picker.png) |

| Mode PC Portrait (`1600 × 2560`, Rotasi 4-Arah) | Isolasi Mode Tablet (`440 dpi`, Tampilan Standar) |
|---|---|
| ![Portrait PC Mode](docs/screenshots/05_portrait_pcmode.png) | ![Tablet Mode Isolation](docs/screenshots/06_tablet_mode_isolation.png) |

---

## Fitur Utama

* **Rotasi Portrait & 4-Arah di PC Mode:** Menghapus penguncian lanskap ZUI pada `DisplayContent.getOrientation` dan `PcModeBlackAnimation.fixOrientation`, sambil tetap menjaga game lanskap layar penuh dan monitor eksternal DisplayPort.
* **Traffic Lights di Kiri, Hover Glyphs & Sequoia Window Tiling:** Menempatkan `[Close, Minimize, Maximize]` di sisi kiri dengan simbol hover serentak (`×`, `−`, `⤢`), default Freeform aman dari Menu Bar dan Dock, Traffic Lights tetap tampil saat Maximized, serta menu tekan-tahan tombol Hijau (`Tile Left/Right Half`, `Fill Safe Desktop`, `Center Window`) via WM Shell `WindowContainerTransaction`.
* **Floating Glass Dock Tanpa Duplikasi & Fullscreen Launchpad:** Ukuran ikon seragam `36dp` di tengah layar (Landscape dan Portrait) dengan ikon **Finder** permanen berindikator titik aktif (tanpa duplikasi ikon Material Files), hover magnification (`1.15x`) + tooltip, serta tombol **Launchpad** yang membuka grid aplikasi kaca ber-blur layar penuh (`6` kolom Landscape / `4` Portrait + bilah pencarian atas).
* **SurfaceFlinger GPU Blur, Spotlight, Control Center, Notification Banners & About Dialog (`MacMenuBarCompanion v2.3.0`):** Mengaktifkan hardware GPU blur native Snapdragon 8 Gen 3 (`ro.surface_flinger.supports_background_blur=1`), adaptasi otomatis tema Light/Dark, **Spotlight Search** ber-blur (pencarian aplikasi instan + kalkulator inline + perintah cepat), popover **Control Center** kanan-atas, **Notification Banners** melayang kanan-atas & **Notification Center Drawer** khusus PC Mode (via `MacNotificationListener`), dan kartu spesifikasi **About This Legion**. Pintasan keyboard fisik tetap standar bawaan Android/Windows tanpa remapping `Cmd`.
* **Auto-DPI Universal (`360 dpi` ↔ `440 dpi`) & Auto-Hide Tombol Stylus:** Otomatis beralih ke `360 dpi` (`1138 × 711dp`, `sw711dp`) dan menyembunyikan tombol stylus tepi kanan (`pen_floating_all=0`) saat masuk PC Mode, lalu memulihkan `440 dpi` dan `pen_floating_all=1` di Mode Tablet.
* **Material Files Gaya GNOME Nautilus / macOS Finder + Quick Look & Klik-Kanan (`ZuiMacOSHook v2.5.0`, Khusus PC Mode):** Mengaktifkan *split-pane* native `PersistentDrawerLayout` (sidebar kiri permanen `206dp`), headerbar bersih 1 baris `44dp` dengan 4 tombol vektor (`‹`, `+`, `⊞/☰`, `👁` Quick Look), *Pathbar Pill* GTK4, menonaktifkan FAB `+` mobile, folder biru macOS `48 × 39dp` (`3–8` kolom), List View `46dp`, **Finder Bottom Status Bar** (`jumlah item · sisa penyimpanan`), **Menu Konteks Klik-Kanan Mouse** (`BUTTON_SECONDARY`), serta **Quick Look** (`Spacebar` atau tombol mata) untuk pratinjau cepat gambar, PDF (`PdfRenderer`), dan teks/kode monospace. Saat keluar ke Mode Tablet, Material Files kembali 100% normal.
* **Tipografi & 18 State Kursor macOS:** 18 bobot font **Inter** (`SIL OFL 1.1`) dan 18 state vektor kursor macOS (`arrow`, `hand`, `text`, `grab`, `grabbing`, 4 arah resize, `all_scroll`, `crosshair`, `copy`, `alias`, `context_menu`, `nodrop`, `help`, `zoom_in`, `zoom_out`; `20/20` idmap framework).
* **Aman bagi Play Integrity & Banking:** Scope Vector dibatasi ketat pada 3 paket (`system`, `com.android.systemui`, `me.zhanghai.android.files`) tanpa menyentuh aplikasi perbankan atau game.

---

## Cara Pemasangan

### Jalur 1: Otomatis 1-Perintah via ADB (Direkomendasikan)

1. Hubungkan Legion Tab Y700 Gen 3 (`TB321FU`) melalui ADB (USB atau Wi-Fi) dan pastikan Magisk, Vector, serta Material Files sudah terpasang.
2. Unduh berkas rilis ke folder `dist/` (atau biarkan `install.sh` mengompilasi otomatis jika JDK 17 + Android SDK tersedia):

```bash
git clone https://github.com/NurdyansaWink/legion-y700-gen3-macos-pcmode.git
cd legion-y700-gen3-macos-pcmode
./scripts/install.sh
```

### Jalur 2: Pemasangan Manual Langsung di Tablet (Tanpa PC)

1. Unduh 3 berkas berikut dari halaman **GitHub Releases** dan verifikasi `SHA256SUMS.txt`:
   * `zui_macos_pcmode_v1.4.0.zip`
   * `ZuiMacOSHook_v2.5.0.apk`
   * `MacMenuBarCompanion_v2.3.0.apk`
2. Buka **Magisk Manager** → **Modul** → **Pasang dari penyimpanan** → pilih `zui_macos_pcmode_v1.4.0.zip` (jangan reboot dulu).
3. Pasang `ZuiMacOSHook_v2.5.0.apk` dan `MacMenuBarCompanion_v2.3.0.apk`.
4. Buka **Vector / LSPosed Manager** → aktifkan **Legion macOS PC Hook** → centang **HANYA** 3 scope berikut:
   * `System Framework` (`system`)
   * `System UI` (`com.android.systemui`)
   * `Material Files` (`me.zhanghai.android.files`)
5. Reboot tablet. Skrip `service.sh` otomatis mengaktifkan seluruh overlay RRO, memberikan izin `WRITE_SECURE_SETTINGS` & `WRITE_SETTINGS`, menghidupkan layanan Aksesibilitas Top Menu Bar, dan menyinkronkan skala `360 dpi` di PC Mode.

---

## Pengembalian ke Bawaan (Rollback)

Dari PC via ADB:

```bash
./scripts/uninstall.sh
```

Atau dari terminal root langsung di tablet:

```bash
su -c 'wm density 440; touch /data/adb/modules/zui_macos_pcmode/remove; /data/adb/modules/zygisk_vector/cli modules disable com.legion.macos.hook; reboot'
```

Panduan penanganan kendala tersedia di [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) dan rincian arsitektur teknis di [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
