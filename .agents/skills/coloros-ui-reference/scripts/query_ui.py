#!/usr/bin/env python3
"""Query Activities, XML layouts/widgets, and Java UI classes across decompiled ColorOS APKs."""

from __future__ import annotations

import argparse
import re
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


def default_workspace_root() -> Path:
    """Resolve workspace root from script location."""
    return Path(__file__).resolve().parents[4]


def iter_apk_stems(apktool_root: Path, apks: list[str]) -> list[str]:
    """Return sorted APK stems to inspect."""
    if not apks or "all" in apks:
        return sorted(p.name for p in apktool_root.iterdir() if p.is_dir())
    for name in apks:
        if not (apktool_root / name).is_dir():
            raise SystemExit(f"Unknown APK stem: {name}")
    return apks


def query_activities(apktool_root: Path, stems: list[str], pattern: re.Pattern[str], limit: int) -> None:
    """Search Activity / activity-alias entries in AndroidManifest.xml."""
    for stem in stems:
        manifest = apktool_root / stem / "AndroidManifest.xml"
        if not manifest.is_file():
            continue
        tree = ET.parse(manifest)
        app = tree.getroot().find("application")
        if app is None:
            continue
        hits: list[str] = []
        for tag in ("activity", "activity-alias"):
            for elem in app.findall(tag):
                name = elem.attrib.get(f"{ANDROID_NS}name", "")
                theme = elem.attrib.get(f"{ANDROID_NS}theme", "")
                exported = elem.attrib.get(f"{ANDROID_NS}exported", "")
                proc = elem.attrib.get(f"{ANDROID_NS}process", "")
                actions = [a.attrib.get(f"{ANDROID_NS}name", "") for a in elem.findall("./intent-filter/action")]
                blob = " ".join([name, theme, proc, *actions])
                if pattern.search(blob):
                    act_str = f" actions={actions}" if actions else ""
                    hits.append(f"  [{tag}] {name} exported={exported or 'default'} theme={theme or 'inherit'} proc={proc or 'default'}{act_str}")
                    if len(hits) >= limit:
                        break
            if len(hits) >= limit:
                break
        if hits:
            print(f"=== {stem} ({len(hits)} manifest matches) ===")
            print("\n".join(hits))


def query_layouts(apktool_root: Path, stems: list[str], pattern: re.Pattern[str], limit: int) -> None:
    """Search layout filenames and XML contents across res/layout*."""
    for stem in stems:
        res_dir = apktool_root / stem / "res"
        if not res_dir.is_dir():
            continue
        hits: list[str] = []
        for layout_dir in sorted(res_dir.glob("layout*")):
            if not layout_dir.is_dir():
                continue
            for xml_file in sorted(layout_dir.glob("*.xml")):
                matched_lines: list[str] = []
                name_match = bool(pattern.search(xml_file.name))
                text = xml_file.read_text(encoding="utf-8", errors="replace")
                for idx, line in enumerate(text.splitlines(), 1):
                    if pattern.search(line):
                        matched_lines.append(f"L{idx}: {line.strip()}")
                        if len(matched_lines) >= 3:
                            break
                if name_match or matched_lines:
                    rel = f"{layout_dir.name}/{xml_file.name}"
                    detail = " | ".join(matched_lines) if matched_lines else "(filename match)"
                    hits.append(f"  {rel}: {detail}")
                    if len(hits) >= limit:
                        break
            if len(hits) >= limit:
                break
        if hits:
            print(f"=== {stem} ({len(hits)} layout matches) ===")
            print("\n".join(hits))


def query_java(jadx_root: Path, stems: list[str], pattern_str: str, limit: int) -> None:
    """Search JADX Java sources using ripgrep (fallback to Python regex scan)."""
    for stem in stems:
        src_dir = jadx_root / stem / "sources"
        if not src_dir.is_dir():
            continue
        try:
            proc = subprocess.run(
                ["rg", "-n", "-i", "--max-count", "3", pattern_str, str(src_dir)],
                capture_output=True,
                text=True,
                check=False,
            )
            lines = [line for line in proc.stdout.splitlines() if line.strip()]
            if lines:
                print(f"=== {stem} (Java matches, showing up to {limit}) ===")
                for line in lines[:limit]:
                    if line.startswith(str(src_dir) + "/"):
                        line = line[len(str(src_dir)) + 1 :]
                    print(f"  {line}")
        except FileNotFoundError:
            regex = re.compile(pattern_str, re.I)
            lines = []
            for jf in src_dir.rglob("*.java"):
                for idx, txt in enumerate(jf.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
                    if regex.search(txt):
                        lines.append(f"{jf.relative_to(src_dir)}:{idx}:{txt.strip()}")
                        if len(lines) >= limit:
                            break
                if len(lines) >= limit:
                    break
            if lines:
                print(f"=== {stem} (Java matches) ===")
                for line in lines:
                    print(f"  {line}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Search Activities, layouts, and Java UI code across decompiled APKs.")
    parser.add_argument("--root", type=Path, default=default_workspace_root(), help="Workspace root directory")
    parser.add_argument("--apk", nargs="+", default=["all"], help="APK stem(s) or 'all'")
    parser.add_argument("--activity", default=None, help="Regex to search AndroidManifest activities/themes/actions")
    parser.add_argument("--layout", default=None, help="Regex to search res/layout* filenames and widget/attr XML")
    parser.add_argument("--java", default=None, help="Regex to search decompiled Java sources")
    parser.add_argument("--limit", type=int, default=40, help="Max matches per APK per mode (default: 40)")
    args = parser.parse_args()

    if not any([args.activity, args.layout, args.java]):
        parser.error("Provide at least one of --activity, --layout, or --java")

    root = args.root.resolve()
    apktool_root = root / "decompiled" / "apktool"
    jadx_root = root / "decompiled" / "jadx"
    stems = iter_apk_stems(apktool_root, args.apk)

    if args.activity:
        query_activities(apktool_root, stems, re.compile(args.activity, re.I), args.limit)
    if args.layout:
        query_layouts(apktool_root, stems, re.compile(args.layout, re.I), args.limit)
    if args.java:
        query_java(jadx_root, stems, args.java, args.limit)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
