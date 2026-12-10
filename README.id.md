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

| Desktop PC Mode (`360 dpi`, Jendela Freeform) | Material Files Gaya Nautilus / Finder (Freeform) |
|---|---|
| ![Desktop PC Mode Overview](docs/screenshots/01_desktop_overview_360dpi.png) | ![Finder Nautilus Freeform](docs/screenshots/02_finder_nautilus_freeform.png) |

| Material Files Maximized (Traffic Lights Tetap Tampil) | Dropdown `View` Top Menu Bar (Pemilih Skala DPI) |
|---|---|
| ![Finder Maximized](docs/screenshots/03_finder_nautilus_maximized.png) | ![Menu Bar View DPI Picker](docs/screenshots/04_menubar_view_dpi_picker.png) |

| Mode PC Portrait (`1600 × 2560`, Rotasi 4-Arah) | Isolasi Mode Tablet (`440 dpi`, Tampilan Standar) |
|---|---|
| ![Portrait PC Mode](docs/screenshots/05_portrait_pcmode.png) | ![Tablet Mode Isolation](docs/screenshots/06_tablet_mode_isolation.png) |

---

## Fitur Utama

* **Rotasi Portrait & 4-Arah di PC Mode:** Menghapus penguncian lanskap ZUI pada `DisplayContent.getOrientation` dan `PcModeBlackAnimation.fixOrientation`, sambil tetap menjaga game lanskap layar penuh dan monitor eksternal DisplayPort.
* **Traffic Lights di Kiri & Default Freeform:** Menempatkan `[Close, Minimize, Maximize]` di sisi kiri dengan judul rata tengah optik, membuka aplikasi standar di jendela Freeform terpusat yang aman dari Menu Bar dan Dock, serta mempertahankan tombol jendela tetap tampil saat Maximized (tetap auto-hide pada game dan video layar penuh).
* **Floating Centered Glassmorphic Dock:** Ukuran ikon seragam `36dp` dilengkapi ikon vektor **Finder** (Material Files) dan **Launchpad** permanen di tengah layar, baik Landscape maupun Portrait.
* **Top Menu Bar macOS (`MacMenuBarCompanion v2.1.1`):** Menu dropdown `Apple`, `File`, `View`, dan `Window`, tombol rotasi cepat 1-ketuk, indikator Wi-Fi/Baterai/Jam, tanpa *Dim Layer*, dan otomatis sembunyi saat aplikasi layar penuh maupun Mode Tablet.
* **Auto-DPI Universal Khusus PC Mode (`360 dpi` ↔ `440 dpi`):** Otomatis beralih ke `360 dpi` (`1138 × 711dp`, `sw711dp`) saat masuk PC Mode agar seluruh aplikasi Android (WhatsApp, Chrome, Docs, Settings, Material Files, dll.) tampil ramping ala desktop 2-kolom, lalu otomatis kembali ke `440 dpi` di Mode Tablet. Dilengkapi pemilih cepat `340 / 360 / 380 / 400 / 440 dpi` di menu `View`.
* **Material Files Gaya GNOME Nautilus / macOS Finder (Khusus PC Mode):** Mengaktifkan *split-pane* native `PersistentDrawerLayout` (sidebar kiri permanen `206dp`), headerbar datar `44dp` dengan 3 tombol vektor (`‹` Induk, `+` Folder/Berkas Baru, `⊞/☰` Grid/List), *Pathbar Pill* GTK4, menyembunyikan tombol FAB `+` mobile, folder 3D biru macOS `48 × 39dp` (`3–8` kolom), dan List View desktop `46dp`. Saat keluar ke Mode Tablet, Material Files kembali 100% normal.
* **Tipografi & Kursor:** 18 bobot font **Inter** (`SIL OFL 1.1`) dan kursor panah hitam bergaris tepi putih ala macOS via RRO.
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
   * `zui_macos_pcmode_v1.2.1.zip`
   * `ZuiMacOSHook_v2.3.2.apk`
   * `MacMenuBarCompanion_v2.1.1.apk`
2. Buka **Magisk Manager** → **Modul** → **Pasang dari penyimpanan** → pilih `zui_macos_pcmode_v1.2.1.zip` (jangan reboot dulu).
3. Pasang `ZuiMacOSHook_v2.3.2.apk` dan `MacMenuBarCompanion_v2.1.1.apk`.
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
