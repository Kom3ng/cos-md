#!/usr/bin/env python3
"""Generate an inventory JSON summary of all decompiled ColorOS APKs."""

from __future__ import annotations

import argparse
import json
import re
import xml.etree.ElementTree as ET
from collections import Counter
from pathlib import Path

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


def default_workspace_root() -> Path:
    """Resolve the workspace root assuming script lives in .agents/skills/<skill>/scripts/."""
    return Path(__file__).resolve().parents[4]


def parse_apktool_yml(path: Path) -> dict[str, str]:
    """Extract scalar metadata fields from apktool.yml without external YAML deps."""
    info: dict[str, str] = {}
    if not path.is_file():
        return info
    section = ""
    for raw_line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        if not raw_line.strip() or raw_line.lstrip().startswith("#"):
            continue
        indent = len(raw_line) - len(raw_line.lstrip(" "))
        stripped = raw_line.strip()
        if indent == 0 and stripped.endswith(":"):
            section = stripped[:-1]
            continue
        if ":" in stripped and not stripped.startswith("-"):
            key, val = stripped.split(":", 1)
            key = key.strip()
            val = val.strip().strip("'\"")
            if indent == 0:
                section = ""
                info[key] = val
            elif section in {"sdkInfo", "versionInfo", "resourcesInfo"}:
                info[f"{section}.{key}"] = val
    return info


def parse_manifest(path: Path) -> dict:
    """Extract package, SDK, processes, component counts, and UI activities from AndroidManifest.xml."""
    if not path.is_file():
        return {}
    tree = ET.parse(path)
    root = tree.getroot()

    package = root.attrib.get("package", "")
    compile_sdk = root.attrib.get(f"{ANDROID_NS}compileSdkVersion", "")
    compile_codename = root.attrib.get(f"{ANDROID_NS}compileSdkVersionCodename", "")
    shared_uid = root.attrib.get(f"{ANDROID_NS}sharedUserId", "")

    app = root.find("application")
    processes: set[str] = set()
    app_theme = ""
    app_class = ""
    counts = Counter()
    ui_activities: list[dict] = []

    if app is not None:
        app_theme = app.attrib.get(f"{ANDROID_NS}theme", "")
        app_class = app.attrib.get(f"{ANDROID_NS}name", "")
        app_proc = app.attrib.get(f"{ANDROID_NS}process", "")
        if app_proc:
            processes.add(app_proc)

        for tag in ("activity", "activity-alias", "service", "receiver", "provider"):
            elems = app.findall(tag)
            counts[tag] = len(elems)
            for elem in elems:
                proc = elem.attrib.get(f"{ANDROID_NS}process", "")
                if proc:
                    processes.add(proc)

        for tag in ("activity", "activity-alias"):
            for elem in app.findall(tag):
                name = elem.attrib.get(f"{ANDROID_NS}name", "")
                exported = elem.attrib.get(f"{ANDROID_NS}exported", "")
                theme = elem.attrib.get(f"{ANDROID_NS}theme", "")
                proc = elem.attrib.get(f"{ANDROID_NS}process", "")
                actions = [
                    act.attrib.get(f"{ANDROID_NS}name", "")
                    for act in elem.findall("./intent-filter/action")
                    if act.attrib.get(f"{ANDROID_NS}name")
                ]
                categories = [
                    cat.attrib.get(f"{ANDROID_NS}name", "")
                    for cat in elem.findall("./intent-filter/category")
                    if cat.attrib.get(f"{ANDROID_NS}name")
                ]
                is_main = "android.intent.action.MAIN" in actions
                if exported == "true" or is_main or actions:
                    ui_activities.append(
                        {
                            "tag": tag,
                            "name": name,
                            "exported": exported or ("implicit" if actions else "false"),
                            "theme": theme,
                            "process": proc,
                            "actions": actions,
                            "categories": categories,
                        }
                    )

    return {
        "package": package,
        "compileSdkVersion": compile_sdk,
        "compileSdkVersionCodename": compile_codename,
        "sharedUserId": shared_uid,
        "applicationClass": app_class,
        "applicationTheme": app_theme,
        "processes": sorted(processes),
        "componentCounts": dict(counts),
        "uiActivitiesCount": len(ui_activities),
        "uiActivities": ui_activities,
    }


def parse_public_xml(path: Path) -> dict:
    """Extract resource package prefix and per-type resource counts from public.xml."""
    if not path.is_file():
        return {"resourcePrefix": None, "counts": {}}
    prefix = None
    counts = Counter()
    # Stream-parse to handle large public.xml files quickly
    for _, elem in ET.iterparse(path, events=("end",)):
        if elem.tag == "public":
            rtype = elem.attrib.get("type", "")
            rid = elem.attrib.get("id", "")
            if rtype:
                counts[rtype] += 1
            if prefix is None and rid.startswith("0x") and len(rid) >= 4:
                prefix = rid[:4].lower()
            elem.clear()
    return {"resourcePrefix": prefix, "counts": dict(sorted(counts.items()))}


def scan_jadx_sources(jadx_dir: Path, apktool_res_dir: Path) -> dict:
    """Count Java files and detect COUI/Oplus/Material UI packages and version clues."""
    sources_dir = jadx_dir / "sources"
    if not sources_dir.is_dir():
        return {"hasSources": False, "javaFileCount": 0}

    java_count = 0
    ui_packages: set[str] = set()
    coui_versions: list[str] = []

    for path in sources_dir.rglob("*.java"):
        java_count += 1
        rel = path.relative_to(sources_dir)
        parts = rel.parts
        if len(parts) >= 3:
            top3 = ".".join(parts[:3])
            if top3.startswith(("com.coui.", "com.oplus.", "com.google.android.material", "com.android.systemui", "com.android.settings", "com.android.launcher")):
                ui_packages.add(top3)
            elif len(parts) >= 2 and ".".join(parts[:2]) in {"com.coui", "com.oplus"}:
                ui_packages.add(".".join(parts[:2]))

    # Check resource strings for COUI version hints
    if apktool_res_dir.is_dir():
        for strings_file in apktool_res_dir.glob("values*/strings.xml"):
            text = strings_file.read_text(encoding="utf-8", errors="replace")
            for match in re.finditer(r'name="([^"]*(?:coui|support_component)[^"]*version[^"]*)"[^>]*>([^<]+)<', text, re.I):
                coui_versions.append(f"{match.group(1)}={match.group(2)}")

    # Also check BuildConfig in com/coui if present
    coui_dir = sources_dir / "com" / "coui"
    if coui_dir.is_dir():
        for bc in coui_dir.rglob("BuildConfig.java"):
            txt = bc.read_text(encoding="utf-8", errors="replace")
            ver_m = re.search(r'VERSION_NAME\s*=\s*"([^"]+)"', txt)
            if ver_m:
                coui_versions.append(f"{bc.relative_to(sources_dir)}:{ver_m.group(1)}")

    return {
        "hasSources": True,
        "javaFileCount": java_count,
        "hasCoui": (sources_dir / "com" / "coui").is_dir(),
        "hasMaterial": (sources_dir / "com" / "google" / "android" / "material").is_dir(),
        "uiPackagePrefixes": sorted(ui_packages),
        "couiVersionHints": sorted(set(coui_versions)),
    }


def build_inventory(root: Path) -> dict:
    """Build inventory dictionary across all decoded APKs."""
    apktool_root = root / "decompiled" / "apktool"
    jadx_root = root / "decompiled" / "jadx"

    apks: dict[str, dict] = {}
    for apk_dir in sorted(apktool_root.iterdir()):
        if not apk_dir.is_dir():
            continue
        stem = apk_dir.name
        yml = parse_apktool_yml(apk_dir / "apktool.yml")
        manifest = parse_manifest(apk_dir / "AndroidManifest.xml")
        public_info = parse_public_xml(apk_dir / "res" / "values" / "public.xml")
        jadx_info = scan_jadx_sources(jadx_root / stem, apk_dir / "res")

        apks[stem] = {
            "stem": stem,
            "package": manifest.get("package") or stem,
            "versionName": yml.get("versionInfo.versionName", ""),
            "versionCode": yml.get("versionInfo.versionCode", ""),
            "minSdkVersion": yml.get("sdkInfo.minSdkVersion", ""),
            "targetSdkVersion": yml.get("sdkInfo.targetSdkVersion", ""),
            "compileSdkVersion": manifest.get("compileSdkVersion", ""),
            "compileSdkVersionCodename": manifest.get("compileSdkVersionCodename", ""),
            "sharedUserId": manifest.get("sharedUserId", ""),
            "resourcePrefix": public_info.get("resourcePrefix"),
            "packageIdDecimal": yml.get("resourcesInfo.packageId", ""),
            "applicationClass": manifest.get("applicationClass", ""),
            "applicationTheme": manifest.get("applicationTheme", ""),
            "processes": manifest.get("processes", []),
            "componentCounts": manifest.get("componentCounts", {}),
            "resourceCounts": public_info.get("counts", {}),
            "jadx": jadx_info,
            "uiActivitiesCount": manifest.get("uiActivitiesCount", 0),
            "uiActivities": manifest.get("uiActivities", []),
        }

    return {"workspaceRoot": str(root), "apkCount": len(apks), "apks": apks}


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate inventory.json from decompiled ColorOS APKs.")
    parser.add_argument("--root", type=Path, default=default_workspace_root(), help="Workspace root directory")
    parser.add_argument("--out", type=Path, default=None, help="Output JSON path (default: <root>/decompiled/inventory.json)")
    args = parser.parse_args()

    root = args.root.resolve()
    out_path = (args.out or (root / "decompiled" / "inventory.json")).resolve()
    inventory = build_inventory(root)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(json.dumps(inventory, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    print(f"Wrote {out_path} ({inventory['apkCount']} APKs):")
    for stem, info in inventory["apks"].items():
        rc = info["resourceCounts"]
        java_cnt = info["jadx"].get("javaFileCount", 0)
        print(
            f"  - {stem:30s} pkg={info['package']} ver={info['versionName']}({info['versionCode']}) "
            f"sdk={info['minSdkVersion']}/{info['targetSdkVersion']} prefix={info['resourcePrefix']} "
            f"layouts={rc.get('layout', 0)} styles={rc.get('style', 0)} colors={rc.get('color', 0)} java={java_cnt}"
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
