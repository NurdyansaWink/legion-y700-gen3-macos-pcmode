#!/usr/bin/env python3
"""Reproducible build pipeline for Legion Y700 Gen 3 macOS PC Mode.

Produces in dist/:
  - ZuiSystemUIMacOSOverlay.apk
  - FrameworkMacOSCursorOverlay.apk
  - MaterialFilesMacOSOverlay.apk
  - zui_macos_pcmode_v1.2.1.zip   (Magisk flashable module bundling all 3 RROs + Inter fonts)
  - ZuiMacOSHook_v2.3.2.apk       (Xposed / JingMatrix Vector module)
  - MacMenuBarCompanion_v2.1.1.apk (Top Menu Bar + Auto-DPI PC Mode companion)
  - SHA256SUMS.txt
"""

from __future__ import annotations

import hashlib
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BUILD = ROOT / "build"
DIST = ROOT / "dist"

MODULE_VERSION = "v1.4.1"
HOOK_VERSION = "v2.6.2"
MENUBAR_VERSION = "v2.4.4"


def run(cmd: list[str]) -> str:
    res = subprocess.run(cmd, text=True, capture_output=True)
    if res.returncode != 0:
        raise RuntimeError(
            f"Command failed ({res.returncode}): {' '.join(cmd)}\n"
            f"STDOUT:\n{res.stdout}\nSTDERR:\n{res.stderr}"
        )
    return res.stdout


def locate_android_sdk() -> tuple[Path, Path]:
    candidates = [
        os.environ.get("ANDROID_HOME"),
        os.environ.get("ANDROID_SDK_ROOT"),
        str(Path.home() / "Android" / "Sdk"),
        "/usr/local/lib/android/sdk",
    ]
    sdk = next((Path(c) for c in candidates if c and Path(c).is_dir()), None)
    if sdk is None:
        raise RuntimeError("Android SDK not found. Set ANDROID_HOME or install build-tools + android-34 platform.")

    bt_root = sdk / "build-tools"
    bt_versions = sorted(
        (p for p in bt_root.iterdir() if p.is_dir() and (p / "aapt2").exists()),
        key=lambda p: [int(x) if x.isdigit() else 0 for x in p.name.split(".")],
    )
    if not bt_versions:
        raise RuntimeError(f"No Android build-tools with aapt2 found in {bt_root}")
    build_tools = bt_versions[-1]

    plat_root = sdk / "platforms"
    plats = sorted(
        (p for p in plat_root.iterdir() if p.is_dir() and (p / "android.jar").exists()),
        key=lambda p: int(p.name.replace("android-", "")) if p.name.replace("android-", "").isdigit() else 0,
    )
    if not plats:
        raise RuntimeError(f"No Android platform android.jar found in {plat_root}")
    # Prefer API 34+ so targetSdk 34-36 resource/API symbols compile cleanly
    android_jar = plats[-1] / "android.jar"
    return build_tools, android_jar


def ensure_keystore() -> tuple[Path, str, str, str]:
    env_ks = os.environ.get("KEYSTORE_PATH")
    if env_ks and Path(env_ks).is_file():
        return (
            Path(env_ks),
            os.environ.get("KEYSTORE_PASS", "android"),
            os.environ.get("KEY_PASS", "android"),
            os.environ.get("KEY_ALIAS", "androiddebugkey"),
        )
    default_debug = Path.home() / ".android" / "debug.keystore"
    if default_debug.is_file():
        return default_debug, "android", "android", "androiddebugkey"

    ephemeral = BUILD / "ephemeral.keystore"
    ephemeral.parent.mkdir(parents=True, exist_ok=True)
    if not ephemeral.exists():
        run([
            "keytool", "-genkeypair", "-v",
            "-keystore", str(ephemeral),
            "-storepass", "android",
            "-keypass", "android",
            "-alias", "legionmacos",
            "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
            "-dname", "CN=LegionMacOS, O=Community, C=ID",
        ])
    return ephemeral, "android", "android", "legionmacos"


def sign_apk(bt: Path, unaligned: Path, out_apk: Path, ks_info: tuple[Path, str, str, str]) -> None:
    ks, store_pass, key_pass, alias = ks_info
    aligned = unaligned.with_suffix(".aligned.apk")
    run([str(bt / "zipalign"), "-f", "-p", "4", str(unaligned), str(aligned)])
    out_apk.parent.mkdir(parents=True, exist_ok=True)
    run([
        str(bt / "apksigner"), "sign",
        "--ks", str(ks),
        "--ks-pass", f"pass:{store_pass}",
        "--key-pass", f"pass:{key_pass}",
        "--ks-key-alias", alias,
        "--v4-signing-enabled", "false",
        "--out", str(out_apk),
        str(aligned),
    ])
    idsig = Path(f"{out_apk}.idsig")
    if idsig.exists():
        idsig.unlink()
    run([str(bt / "apksigner"), "verify", str(out_apk)])


def build_rro(bt: Path, android_jar: Path, ks_info: tuple[Path, str, str, str],
              src_dir: Path, out_apk: Path, min_sdk: int) -> None:
    work = BUILD / f"rro_{src_dir.name}"
    if work.exists():
        shutil.rmtree(work)
    work.mkdir(parents=True)

    flat_zip = work / "res.zip"
    unaligned = work / "unaligned.apk"
    run([str(bt / "aapt2"), "compile", "--dir", str(src_dir / "res"), "-o", str(flat_zip)])
    run([
        str(bt / "aapt2"), "link",
        "--no-resource-deduping",
        "--min-sdk-version", str(min_sdk),
        "--target-sdk-version", "36",
        "-I", str(android_jar),
        "--manifest", str(src_dir / "AndroidManifest.xml"),
        "-o", str(unaligned),
        str(flat_zip),
    ])
    sign_apk(bt, unaligned, out_apk, ks_info)
    print(f"[OK] RRO {out_apk.name} ({out_apk.stat().st_size:,} bytes)")


def build_hook_apk(bt: Path, android_jar: Path, ks_info: tuple[Path, str, str, str]) -> Path:
    src = ROOT / "hook"
    work = BUILD / "hook"
    if work.exists():
        shutil.rmtree(work)
    stub_cls = work / "stub_cls"
    mod_cls = work / "mod_cls"
    dex_dir = work / "dex"
    for d in (stub_cls, mod_cls, dex_dir):
        d.mkdir(parents=True)

    stub_files = [str(p) for p in sorted((src / "stubs").rglob("*.java"))]
    run(["javac", "--release", "11", "-cp", str(android_jar), "-d", str(stub_cls)] + stub_files)

    mod_files = [str(p) for p in sorted((src / "src").rglob("*.java"))]
    run(["javac", "--release", "11", "-cp", f"{android_jar}:{stub_cls}", "-d", str(mod_cls)] + mod_files)

    class_files = [str(p) for p in sorted(mod_cls.rglob("*.class"))]
    run([
        str(bt / "d8"), "--min-api", "31",
        "--lib", str(android_jar),
        "--classpath", str(stub_cls),
        "--output", str(dex_dir),
    ] + class_files)

    flat_zip = work / "res.zip"
    unaligned = work / "unaligned.apk"
    run([str(bt / "aapt2"), "compile", "--dir", str(src / "res"), "-o", str(flat_zip)])
    run([
        str(bt / "aapt2"), "link",
        "--min-sdk-version", "31",
        "--target-sdk-version", "36",
        "-I", str(android_jar),
        "--manifest", str(src / "AndroidManifest.xml"),
        "-o", str(unaligned),
        str(flat_zip),
    ])
    with zipfile.ZipFile(unaligned, "a", zipfile.ZIP_DEFLATED) as z:
        z.write(dex_dir / "classes.dex", "classes.dex")
        z.write(src / "assets" / "xposed_init", "assets/xposed_init")

    out_apk = DIST / f"ZuiMacOSHook_{HOOK_VERSION}.apk"
    sign_apk(bt, unaligned, out_apk, ks_info)
    print(f"[OK] APK {out_apk.name} ({out_apk.stat().st_size:,} bytes)")
    return out_apk


def build_menubar_apk(bt: Path, android_jar: Path, ks_info: tuple[Path, str, str, str]) -> Path:
    src = ROOT / "menubar"
    work = BUILD / "menubar"
    if work.exists():
        shutil.rmtree(work)
    cls_dir = work / "cls"
    dex_dir = work / "dex"
    gen_dir = work / "gen"
    for d in (cls_dir, dex_dir, gen_dir):
        d.mkdir(parents=True)

    flat_zip = work / "res.zip"
    unaligned = work / "unaligned.apk"
    run([str(bt / "aapt2"), "compile", "--dir", str(src / "res"), "-o", str(flat_zip)])
    run([
        str(bt / "aapt2"), "link",
        "--min-sdk-version", "31",
        "--target-sdk-version", "34",
        "-I", str(android_jar),
        "--manifest", str(src / "AndroidManifest.xml"),
        "--java", str(gen_dir),
        "-o", str(unaligned),
        str(flat_zip),
    ])

    java_files = [str(p) for p in sorted((src / "src").rglob("*.java"))]
    run(["javac", "--release", "11", "-cp", str(android_jar), "-d", str(cls_dir)] + java_files)
    class_files = [str(p) for p in sorted(cls_dir.rglob("*.class"))]
    run([str(bt / "d8"), "--min-api", "31", "--lib", str(android_jar), "--output", str(dex_dir)] + class_files)

    with zipfile.ZipFile(unaligned, "a", zipfile.ZIP_DEFLATED) as z:
        z.write(dex_dir / "classes.dex", "classes.dex")

    out_apk = DIST / f"MacMenuBarCompanion_{MENUBAR_VERSION}.apk"
    sign_apk(bt, unaligned, out_apk, ks_info)
    print(f"[OK] APK {out_apk.name} ({out_apk.stat().st_size:,} bytes)")
    return out_apk


def build_magisk_zip(rro_apks: list[Path]) -> Path:
    stage = BUILD / "magisk_stage"
    if stage.exists():
        shutil.rmtree(stage)
    shutil.copytree(ROOT / "magisk-module", stage)

    ovl_dir = stage / "system" / "product" / "overlay"
    ovl_dir.mkdir(parents=True, exist_ok=True)
    for apk in rro_apks:
        shutil.copy2(apk, ovl_dir / apk.name)

    out_zip = DIST / f"zui_macos_pcmode_{MODULE_VERSION}.zip"
    with zipfile.ZipFile(out_zip, "w", zipfile.ZIP_DEFLATED) as z:
        for p in sorted(stage.rglob("*")):
            if p.is_file():
                arc = p.relative_to(stage).as_posix()
                info = zipfile.ZipInfo(arc)
                info.compress_type = zipfile.ZIP_DEFLATED
                mode = 0o755 if (arc.endswith(".sh") or arc.endswith("update-binary")) else 0o644
                info.external_attr = (mode & 0xFFFF) << 16
                z.writestr(info, p.read_bytes())

    print(f"[OK] Magisk ZIP {out_zip.name} ({out_zip.stat().st_size:,} bytes)")
    return out_zip


def write_checksums(artifacts: list[Path]) -> Path:
    lines = []
    for p in artifacts:
        digest = hashlib.sha256(p.read_bytes()).hexdigest()
        lines.append(f"{digest}  {p.name}")
    sums = DIST / "SHA256SUMS.txt"
    sums.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"[OK] Checksums written to {sums}")
    return sums


def main() -> int:
    if BUILD.exists():
        shutil.rmtree(BUILD)
    if DIST.exists():
        shutil.rmtree(DIST)
    BUILD.mkdir(parents=True)
    DIST.mkdir(parents=True)

    bt, android_jar = locate_android_sdk()
    ks_info = ensure_keystore()
    print(f"Using Android build-tools={bt.name}, platform={android_jar.parent.name}")

    rro_sysui = DIST / "ZuiSystemUIMacOSOverlay.apk"
    rro_cursor = DIST / "FrameworkMacOSCursorOverlay.apk"
    rro_mf = DIST / "MaterialFilesMacOSOverlay.apk"

    build_rro(bt, android_jar, ks_info, ROOT / "overlays" / "systemui", rro_sysui, min_sdk=34)
    build_rro(bt, android_jar, ks_info, ROOT / "overlays" / "cursor", rro_cursor, min_sdk=34)
    build_rro(bt, android_jar, ks_info, ROOT / "overlays" / "materialfiles", rro_mf, min_sdk=31)

    magisk_zip = build_magisk_zip([rro_sysui, rro_cursor, rro_mf])
    hook_apk = build_hook_apk(bt, android_jar, ks_info)
    menubar_apk = build_menubar_apk(bt, android_jar, ks_info)

    write_checksums([magisk_zip, hook_apk, menubar_apk, rro_sysui, rro_cursor, rro_mf])
    return 0


if __name__ == "__main__":
    sys.exit(main())
