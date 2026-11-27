#!/usr/bin/env python3
"""
Builds ColorOS 17 (API 37) Magisk / KernelSU RRO Overlay Module from
Material-You-for-ColorOS_v0.1.2-beta.zip against locally decompiled ColorOS 17 APKs.
"""

from __future__ import annotations

import os
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path("/home/ast/projects/cos-md")
BASE_ZIP = ROOT / "Material You For ColorOS" / "Material-You-for-ColorOS_v0.1.2-beta.zip"
APKTOOL_C17 = ROOT / "decompiled" / "apktool"
APKTOOL_JAR = ROOT / "apktool_3.0.3.jar"
BUILD_ROOT = ROOT / "rro-module" / "build"
KEYSTORE_DIR = ROOT / "rro-module" / ".keystore"
DIST_ZIP = ROOT / "dist" / "Material-You-for-ColorOS17.zip"

TARGET_MAP: dict[str, str] = {
    "SystemUI_dual_monet.apk": "com.android.systemui",
    "SystemUI_dual_blur.apk": "com.android.systemui",
    "SystemUI_single_monet.apk": "com.android.systemui",
    "SystemUI_single_blur.apk": "com.android.systemui",
    "NotificationSidePadding.apk": "com.android.systemui",
    "Wirelesssetting.apk": "com.oplus.wirelesssettings",
    "Setting.apk": "com.android.settings",
    "Battery.apk": "com.oplus.battery",
    "EyeProtect.apk": "com.oplus.eyeprotect",
    "Notificationmanager.apk": "com.oplus.notificationmanager",
    "Permission.apk": "com.oplus.securitypermission",
    "Launcher.apk": "com.android.launcher",
    "Oplus.apk": "oplus",
}

SYSUI_RRO_NAMES = {
    "SystemUI_dual_monet.apk",
    "SystemUI_dual_blur.apk",
    "SystemUI_single_monet.apk",
    "SystemUI_single_blur.apk",
}

# New ColorOS 17 SystemUI resources that should also receive M3 Monet mappings
C17_SYSUI_LIGHT_COLORS: dict[str, str] = {
    "status_bar_qs_tile_bg_color_active": "@android:color/system_primary_light",
    "status_bar_qs_tile_bg_color_inactive": "@android:color/system_surface_container_high_light",
    "qs_detail_bg_low_gaussian": "@android:color/system_surface_container_high_light",
    "qs_detail_bg_normal_gaussian": "@android:color/system_surface_container_high_light",
    "qs_detail_bg_low_gaussian_dark": "@android:color/system_surface_container_high_dark",
    "qs_detail_bg_normal_gaussian_night": "@android:color/system_surface_container_high_dark",
    "status_bar_qs_detail_empty_title": "@android:color/system_on_surface_light",
    "status_bar_qs_detail_empty_title_night": "@android:color/system_on_surface_dark",
    "status_bar_qs_detail_header_divider_color_night": "#00000000",
    "status_bar_qs_detail_item_icon": "@android:color/system_on_surface_variant_light",
    "status_bar_qs_detail_item_icon_night": "@android:color/system_on_surface_variant_dark",
    "status_bar_qs_detail_item_summary_color": "@android:color/system_on_surface_variant_light",
    "status_bar_qs_detail_items_title_color_night": "@android:color/system_on_surface_variant_dark",
    "status_bar_qs_detail_sub_title_text_color_night": "@android:color/system_on_surface_variant_dark",
    "status_bar_qs_detail_title_color": "@android:color/system_on_surface_light",
    "notification_material_blur_bg": "@android:color/system_surface_container_high_light",
    "notification_material_blur_text_color_common": "@android:color/system_on_surface_light",
    "notification_material_blur_action_btn_bg": "@android:color/system_secondary_container_light",
    "notification_material_blur_expand_button_area": "@android:color/system_secondary_container_light",
    "notification_material_blur_color_button_text": "@android:color/system_on_secondary_container_light",
    "notification_material_blur_progress_color": "@android:color/system_primary_light",
    "notification_material_blur_progress_background_color": "@android:color/system_surface_container_highest_light",
    "notification_material_blur_input_text_hint": "@android:color/system_on_surface_variant_light",
}

C17_SYSUI_NIGHT_COLORS: dict[str, str] = {
    "status_bar_qs_tile_bg_color_active": "@android:color/system_primary_dark",
    "status_bar_qs_tile_bg_color_inactive": "@android:color/system_surface_container_high_dark",
    "qs_detail_bg_low_gaussian": "@android:color/system_surface_container_high_dark",
    "qs_detail_bg_normal_gaussian": "@android:color/system_surface_container_high_dark",
    "status_bar_qs_detail_empty_title": "@android:color/system_on_surface_dark",
    "status_bar_qs_detail_item_icon": "@android:color/system_on_surface_variant_dark",
    "status_bar_qs_detail_item_summary_color": "@android:color/system_on_surface_variant_dark",
    "status_bar_qs_detail_title_color": "@android:color/system_on_surface_dark",
    "notification_material_blur_bg": "@android:color/system_surface_container_high_dark",
    "notification_material_blur_text_color_common": "@android:color/system_on_surface_dark",
    "notification_material_blur_action_btn_bg": "@android:color/system_secondary_container_dark",
    "notification_material_blur_expand_button_area": "@android:color/system_secondary_container_dark",
    "notification_material_blur_color_button_text": "@android:color/system_on_secondary_container_dark",
    "notification_material_blur_progress_color": "@android:color/system_primary_dark",
    "notification_material_blur_progress_background_color": "@android:color/system_surface_container_highest_dark",
    "notification_material_blur_input_text_hint": "@android:color/system_on_surface_variant_dark",
}

REF_RE = re.compile(r"@([a-zA-Z0-9_]+)/([a-zA-Z0-9_.$]+)")

VALUE_TAG_TO_TYPE = {
    "color": "color",
    "dimen": "dimen",
    "bool": "bool",
    "integer": "integer",
    "string": "string",
    "drawable": "drawable",
    "style": "style",
    "array": "array",
    "string-array": "array",
    "integer-array": "array",
}


def find_build_tools() -> tuple[Path, Path]:
    sdk_dir = Path(os.environ.get("ANDROID_HOME", "/home/ast/Android/Sdk"))
    bt_root = sdk_dir / "build-tools"
    if not bt_root.is_dir():
        raise FileNotFoundError(f"Android build-tools directory missing: {bt_root}")
    versions = sorted(bt_root.iterdir(), reverse=True)
    for ver in versions:
        zipalign = ver / "zipalign"
        apksigner = ver / "apksigner"
        if zipalign.is_file() and apksigner.is_file():
            return zipalign, apksigner
    raise FileNotFoundError(f"zipalign/apksigner not found under {bt_root}")


def ensure_keystore() -> tuple[Path, str, str, str]:
    debug_ks = Path.home() / ".android" / "debug.keystore"
    if debug_ks.is_file():
        return debug_ks, "android", "androiddebugkey", "android"
    KEYSTORE_DIR.mkdir(parents=True, exist_ok=True)
    local_ks = KEYSTORE_DIR / "rro-release.keystore"
    if not local_ks.is_file():
        subprocess.run(
            [
                "keytool",
                "-genkeypair",
                "-v",
                "-keystore",
                str(local_ks),
                "-storepass",
                "android",
                "-alias",
                "cos17rro",
                "-keypass",
                "android",
                "-keyalg",
                "RSA",
                "-keysize",
                "2048",
                "-validity",
                "10000",
                "-dname",
                "CN=moe.okay.cosmd, O=CosM3E, C=CN",
            ],
            check=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
        )
    return local_ks, "android", "cos17rro", "android"


def load_public_xml(path: Path) -> set[tuple[str, str]]:
    res: set[tuple[str, str]] = set()
    if not path.is_file():
        return res
    tree = ET.parse(path)
    for elem in tree.getroot().findall("public"):
        t = elem.attrib.get("type")
        n = elem.attrib.get("name")
        if t and n:
            res.add((t, n))
    return res


def collect_internal_refs(rro_dir: Path) -> set[tuple[str, str]]:
    refs: set[tuple[str, str]] = set()
    res_dir = rro_dir / "res"
    for p in res_dir.rglob("*.xml"):
        txt = p.read_text(encoding="utf-8", errors="ignore")
        for m in REF_RE.finditer(txt):
            refs.add((m.group(1), m.group(2)))
    return refs


def collect_values_drawables_paths(rro_dir: Path) -> set[Path]:
    kept: set[Path] = set()
    for p in (rro_dir / "res").glob("values*/drawables.xml"):
        try:
            root = ET.parse(p).getroot()
        except ET.ParseError:
            continue
        for elem in root:
            if elem.text and elem.text.strip().startswith("res/"):
                kept.add(rro_dir / elem.text.strip())
    return kept


def inject_colors(colors_path: Path, additions: dict[str, str], c17_valid: set[tuple[str, str]]) -> int:
    added = 0
    if colors_path.is_file():
        tree = ET.parse(colors_path)
        root = tree.getroot()
    else:
        colors_path.parent.mkdir(parents=True, exist_ok=True)
        root = ET.Element("resources")
        tree = ET.ElementTree(root)

    existing = {e.attrib.get("name") for e in root if e.tag == "color"}
    for name, value in additions.items():
        if ("color", name) not in c17_valid:
            continue
        if name in existing:
            continue
        el = ET.SubElement(root, "color", {"name": name})
        el.text = value
        existing.add(name)
        added += 1

    if added > 0:
        ET.indent(tree, space="    ")
        tree.write(colors_path, encoding="utf-8", xml_declaration=True)
    return added


def prune_rro(rro_dir: Path, c17_valid: set[tuple[str, str]], is_sysui: bool) -> tuple[int, int]:
    res_dir = rro_dir / "res"
    # Fix nested drawables.xml paths if present before apktool b?
    # Iteratively prune until convergence because removing an unused XML can remove references to $<name>
    # Wait: internal refs from OTHER kept resources must survive. Collect refs ONLY from XMLs whose own resource survives,
    # or simply run 2 passes of ref collection + pruning.
    pruned_values = 0
    pruned_files = 0

    for pub in res_dir.glob("values*/public.xml"):
        pub.unlink()

    # Pass 1: Determine kept resource files & value entries, keeping internal refs
    refs = collect_internal_refs(rro_dir)
    keep_set = c17_valid | refs

    # Prune values*/*.xml
    for xml_path in sorted(res_dir.glob("values*/*.xml")):
        try:
            tree = ET.parse(xml_path)
        except ET.ParseError:
            continue
        root = tree.getroot()
        to_remove = []
        for elem in list(root):
            res_type = VALUE_TAG_TO_TYPE.get(elem.tag)
            if elem.tag == "item":
                res_type = elem.attrib.get("type")
            res_name = elem.attrib.get("name")
            if not res_type or not res_name:
                continue
            if res_type == "id":
                continue
            if (res_type, res_name) not in keep_set:
                to_remove.append(elem)
        if to_remove:
            for elem in to_remove:
                root.remove(elem)
                pruned_values += 1
            ET.indent(tree, space="    ")
            tree.write(xml_path, encoding="utf-8", xml_declaration=True)

    # Remove dead top-level resource files whose (type, stem) is not in keep_set
    kept_drawable_relpaths = collect_values_drawables_paths(rro_dir)
    for folder in sorted(res_dir.iterdir()):
        if not folder.is_dir():
            continue
        dir_base = folder.name.split("-", 1)[0]
        if dir_base == "values":
            continue
        for fpath in sorted(folder.rglob("*")):
            if not fpath.is_file():
                continue
            if fpath in kept_drawable_relpaths:
                continue
            fname = fpath.name
            if fname.endswith(".9.png"):
                stem = fname[:-6]
            else:
                stem = fpath.stem
            if (dir_base, stem) not in keep_set:
                fpath.unlink()
                pruned_files += 1

    if is_sysui:
        inject_colors(res_dir / "values" / "colors.xml", C17_SYSUI_LIGHT_COLORS, c17_valid)
        inject_colors(res_dir / "values-night" / "colors.xml", C17_SYSUI_NIGHT_COLORS, c17_valid)

    return pruned_values, pruned_files


def fix_nested_drawables_for_apktool(rro_dir: Path) -> None:
    """
    `apktool d` emits <item type="drawable" format="string">res/drawable/sub/foo.xml</item>
    for nested paths, which aapt2 rejects during `apktool b` unless moved/flattened.
    Flatten nested files referenced by `drawables.xml` directly into `res/drawable/<name>` and
    drop their alias entry from `drawables.xml`.
    """
    res_dir = rro_dir / "res"
    for dxml in res_dir.glob("values*/drawables.xml"):
        tree = ET.parse(dxml)
        root = tree.getroot()
        changed = False
        for elem in list(root):
            if elem.tag == "item" and elem.attrib.get("type") == "drawable" and elem.text:
                rel = elem.text.strip()
                src = rro_dir / rel
                name = elem.attrib.get("name")
                if src.is_file() and name:
                    ext = ".9.png" if src.name.endswith(".9.png") else src.suffix
                    dest = res_dir / "drawable" / f"{name}{ext}"
                    dest.parent.mkdir(parents=True, exist_ok=True)
                    if src.resolve() != dest.resolve():
                        shutil.move(str(src), str(dest))
                    root.remove(elem)
                    changed = True
                elif rel.startswith("res/") and not src.is_file():
                    root.remove(elem)
                    changed = True
        if changed:
            if len(root) == 0:
                dxml.unlink()
            else:
                ET.indent(tree, space="    ")
                tree.write(dxml, encoding="utf-8", xml_declaration=True)
    # Remove any empty nested directories inside res/drawable*
    for folder in res_dir.glob("drawable*"):
        if folder.is_dir():
            for sub in sorted(folder.rglob("*"), reverse=True):
                if sub.is_dir():
                    try:
                        sub.rmdir()
                    except OSError:
                        pass


def run_cmd(cmd: list[str], label: str) -> None:
    proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if proc.returncode != 0:
        print(f"[ERROR] {label} failed:\n{proc.stdout}", file=sys.stderr)
        raise subprocess.CalledProcessError(proc.returncode, cmd)


def main() -> int:
    if not BASE_ZIP.is_file():
        print(f"Base zip not found: {BASE_ZIP}", file=sys.stderr)
        return 1

    zipalign, apksigner = find_build_tools()
    ks_path, ks_pass, key_alias, key_pass = ensure_keystore()

    if BUILD_ROOT.exists():
        shutil.rmtree(BUILD_ROOT)
    stage_dir = BUILD_ROOT / "module"
    fw_dir = BUILD_ROOT / "fw"
    dec_root = BUILD_ROOT / "decoded"
    stage_dir.mkdir(parents=True, exist_ok=True)
    fw_dir.mkdir(parents=True, exist_ok=True)
    dec_root.mkdir(parents=True, exist_ok=True)

    with zipfile.ZipFile(BASE_ZIP, "r") as zf:
        zf.extractall(stage_dir)

    # Update module.prop & customize.sh for ColorOS 17
    (stage_dir / "module.prop").write_text(
        "id=material_you_for_coloros17\n"
        "name=Material You for ColorOS 17\n"
        "version=v0.2.0-cos17\n"
        "versionCode=261127\n"
        "author=moe.okay (migrated from Acardia)\n"
        "description=Material You / M3 Expressive RRO Overlay for ColorOS 17 (API 37)\n",
        encoding="utf-8",
    )
    cust_path = stage_dir / "customize.sh"
    cust_txt = cust_path.read_text(encoding="utf-8")
    cust_txt = cust_txt.replace(
        "/data/adb/modules/material_you_for_coloros/config.conf",
        "/data/adb/modules/material_you_for_coloros17/config.conf",
    )
    cust_path.write_text(cust_txt, encoding="utf-8")

    overlay_dir = stage_dir / "system" / "product" / "overlay"
    public_cache: dict[str, set[tuple[str, str]]] = {}

    for apk_name, target_pkg in TARGET_MAP.items():
        apk_path = overlay_dir / apk_name
        if not apk_path.is_file():
            print(f"[SKIP] Missing overlay in base zip: {apk_name}")
            continue

        if target_pkg not in public_cache:
            pub_file = APKTOOL_C17 / target_pkg / "res" / "values" / "public.xml"
            public_cache[target_pkg] = load_public_xml(pub_file)
        c17_valid = public_cache[target_pkg]

        dec_dir = dec_root / apk_path.stem
        run_cmd(
            ["java", "-jar", str(APKTOOL_JAR), "d", "-f", "-s", "-p", str(fw_dir), "-o", str(dec_dir), str(apk_path)],
            f"apktool d {apk_name}",
        )

        # Keep existing values if NotificationSidePadding etc. match 100% and need no rebuild
        pruned_v, pruned_f = prune_rro(dec_dir, c17_valid, is_sysui=(apk_name in SYSUI_RRO_NAMES))
        fix_nested_drawables_for_apktool(dec_dir)

        unsigned_apk = BUILD_ROOT / f"{apk_path.stem}-unsigned.apk"
        aligned_apk = BUILD_ROOT / f"{apk_path.stem}-aligned.apk"
        run_cmd(
            ["java", "-jar", str(APKTOOL_JAR), "b", "-p", str(fw_dir), "-o", str(unsigned_apk), str(dec_dir)],
            f"apktool b {apk_name}",
        )
        run_cmd(
            [str(zipalign), "-f", "-p", "4", str(unsigned_apk), str(aligned_apk)],
            f"zipalign {apk_name}",
        )
        run_cmd(
            [
                str(apksigner),
                "sign",
                "--v4-signing-enabled",
                "false",
                "--ks",
                str(ks_path),
                "--ks-pass",
                f"pass:{ks_pass}",
                "--ks-key-alias",
                key_alias,
                "--key-pass",
                f"pass:{key_pass}",
                "--out",
                str(apk_path),
                str(aligned_apk),
            ],
            f"apksigner sign {apk_name}",
        )
        run_cmd([str(apksigner), "verify", str(apk_path)], f"apksigner verify {apk_name}")
        print(f"[OK] {apk_name:28s} -> {target_pkg:28s} (pruned values={pruned_v}, files={pruned_f})")

    DIST_ZIP.parent.mkdir(parents=True, exist_ok=True)
    if DIST_ZIP.exists():
        DIST_ZIP.unlink()
    with zipfile.ZipFile(DIST_ZIP, "w", compression=zipfile.ZIP_DEFLATED) as out_zf:
        for p in sorted(stage_dir.rglob("*")):
            if p.is_file():
                rel = p.relative_to(stage_dir)
                out_zf.write(p, arcname=str(rel))

    print(f"\n[DONE] Generated ColorOS 17 RRO zip: {DIST_ZIP} ({DIST_ZIP.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
