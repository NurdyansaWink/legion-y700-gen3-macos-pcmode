#!/usr/bin/env python3
"""Optional: patch the user's local ZUI icon pack with open-source WhiteSur SVGs.

Does NOT redistribute Lenovo OEM icons. Pulls the user's own
/data/system/theme/icons/mostbeautiful/res.zip, backs it up once to
/data/adb/modules/zui_macos_pcmode/backup/mostbeautiful_res.zip.orig,
replaces mapped app icons with rasterized WhiteSur macOS SVGs, and pushes it back.

Requires: Pillow, cairosvg (or rsvg-convert), and a local clone of WhiteSur-icon-theme.
"""

from __future__ import annotations

import argparse
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path

ICON_MAP = {
    "me_zhanghai_android_files__launcher_icon.png": "system-file-manager.svg",
    "com_android_chrome__main.png": "safari.svg",
    "com_termux__app_termuxactivity.png": "utilities-terminal.svg",
    "com_zui_notes__notesactivity.png": "knotes.svg",
    "com_zui_deskclock__deskclock.png": "clock.svg",
    "com_zui_calculator__calculator.png": "calc.svg",
    "com_zui_calendar__allinoneactivity.png": "calendar.svg",
    "com_google_android_gm__conversationlistactivitygmail.png": "internet-mail.svg",
    "com_google_android_apps_docs__app_newmainproxyactivity.png": "google-drive.svg",
}


def adb_cmd(serial: str | None) -> list[str]:
    return ["adb", "-s", serial] if serial else ["adb"]


def rasterize_svg(svg_path: Path, out_png: Path, size: int = 180) -> bool:
    if shutil.which("rsvg-convert"):
        subprocess.run(
            ["rsvg-convert", "-w", str(size), "-h", str(size), str(svg_path), "-o", str(out_png)],
            check=True,
        )
        return True
    try:
        import cairosvg  # type: ignore
        cairosvg.svg2png(url=str(svg_path), write_to=str(out_png), output_width=size, output_height=size)
        return True
    except ImportError:
        return False


def main() -> int:
    ap = argparse.ArgumentParser(description="Patch local ZUI icon res.zip with WhiteSur SVGs")
    ap.add_argument("--whitesur-dir", required=True, type=Path, help="Path to WhiteSur-icon-theme apps/scalable dir")
    ap.add_argument("-s", "--serial", default=None, help="ADB device serial")
    args = ap.parse_args()

    adb = adb_cmd(args.serial)
    with tempfile.TemporaryDirectory() as td:
        td_path = Path(td)
        orig_zip = td_path / "res.orig.zip"
        out_zip = td_path / "res.patched.zip"

        subprocess.run(adb + ["shell", "su -c 'mkdir -p /data/adb/modules/zui_macos_pcmode/backup && "
                              "[ -f /data/adb/modules/zui_macos_pcmode/backup/mostbeautiful_res.zip.orig ] || "
                              "cp /data/system/theme/icons/mostbeautiful/res.zip /data/adb/modules/zui_macos_pcmode/backup/mostbeautiful_res.zip.orig && "
                              "cp /data/system/theme/icons/mostbeautiful/res.zip /data/local/tmp/zui_res.zip && chmod 644 /data/local/tmp/zui_res.zip'"], check=True)
        subprocess.run(adb + ["pull", "/data/local/tmp/zui_res.zip", str(orig_zip)], check=True)

        rendered: dict[str, bytes] = {}
        for zui_name, svg_name in ICON_MAP.items():
            svg = args.whitesur_dir / svg_name
            if not svg.is_file():
                continue
            png = td_path / zui_name
            if rasterize_svg(svg, png, size=180):
                rendered[zui_name] = png.read_bytes()

        if not rendered:
            raise RuntimeError("No icons rendered. Install rsvg-convert or cairosvg and verify --whitesur-dir.")

        replaced = 0
        with zipfile.ZipFile(orig_zip, "r") as zin, zipfile.ZipFile(out_zip, "w", zipfile.ZIP_DEFLATED) as zout:
            existing = set(zin.namelist())
            for item in zin.infolist():
                base = Path(item.filename).name
                if base in rendered:
                    zout.writestr(item, rendered[base])
                    replaced += 1
                else:
                    zout.writestr(item, zin.read(item.filename))
            for zui_name, data in rendered.items():
                if f"icons/{zui_name}" not in existing and zui_name not in existing:
                    zout.writestr(f"icons/{zui_name}", data)
                    replaced += 1

        subprocess.run(adb + ["push", str(out_zip), "/data/local/tmp/zui_res_patched.zip"], check=True)
        subprocess.run(adb + ["shell", "su -c 'cp /data/local/tmp/zui_res_patched.zip /data/system/theme/icons/mostbeautiful/res.zip && "
                              "chown system:system /data/system/theme/icons/mostbeautiful/res.zip && "
                              "chmod 664 /data/system/theme/icons/mostbeautiful/res.zip && "
                              "rm -f /data/local/tmp/zui_res.zip /data/local/tmp/zui_res_patched.zip'"], check=True)
        print(f"[OK] Patched {replaced} icon entries in ZUI theme res.zip. Reboot to apply.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
