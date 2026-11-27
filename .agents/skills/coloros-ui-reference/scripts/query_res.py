#!/usr/bin/env python3
"""Query Android/Oplus/APK resource names, hex IDs (public.xml), and values XML definitions."""

from __future__ import annotations

import argparse
import re
import xml.etree.ElementTree as ET
from pathlib import Path


def default_workspace_root() -> Path:
    """Resolve workspace root from script location."""
    return Path(__file__).resolve().parents[4]


def normalize_hex_id(raw: str) -> str:
    """Normalize a resource hex ID to lowercase 0xXXXXXXXX."""
    cleaned = raw.strip().lower()
    if not cleaned.startswith("0x"):
        cleaned = "0x" + cleaned
    return f"0x{int(cleaned, 16):08x}"


def iter_apk_dirs(apktool_root: Path, apks: list[str]) -> list[Path]:
    """Return target APK directories sorted by name."""
    if not apks or "all" in apks:
        return sorted(p for p in apktool_root.iterdir() if p.is_dir())
    dirs: list[Path] = []
    for name in apks:
        candidate = apktool_root / name
        if candidate.is_dir():
            dirs.append(candidate)
        else:
            raise SystemExit(f"Unknown APK stem: {name}")
    return dirs


def search_public_xml(
    public_xml: Path,
    name_regex: re.Pattern[str] | None,
    target_id: str | None,
    rtype: str | None,
    limit: int,
) -> list[dict[str, str]]:
    """Stream-search res/values/public.xml for matching resource declarations."""
    matches: list[dict[str, str]] = []
    if not public_xml.is_file():
        return matches
    for _, elem in ET.iterparse(public_xml, events=("end",)):
        if elem.tag == "public":
            etype = elem.attrib.get("type", "")
            ename = elem.attrib.get("name", "")
            eid = elem.attrib.get("id", "").lower()
            ok = True
            if rtype and etype != rtype:
                ok = False
            if ok and target_id and eid != target_id:
                ok = False
            if ok and name_regex and not name_regex.search(ename):
                ok = False
            if ok:
                matches.append({"type": etype, "name": ename, "id": eid})
                if len(matches) >= limit:
                    elem.clear()
                    break
            elem.clear()
    return matches


def find_resource_values(res_dir: Path, rtype: str, rname: str) -> list[str]:
    """Find matching value definitions or file paths across res/values* and resource subdirs."""
    results: list[str] = []
    if rtype in {"layout", "drawable", "anim", "animator", "xml", "raw", "mipmap", "color"}:
        for file_path in sorted(res_dir.glob(f"{rtype}*/{rname}.*")):
            results.append(f"file:{file_path.parent.name}/{file_path.name}")

    # Also inspect values* XMLs (handles color, dimen, style, attr, bool, integer, string, array)
    tag_map = {
        "integer": "integer",
        "bool": "bool",
        "color": "color",
        "dimen": "dimen",
        "style": "style",
        "string": "string",
        "attr": "attr",
        "array": "array",
        "integer-array": "integer-array",
        "string-array": "string-array",
    }
    target_tag = tag_map.get(rtype)
    pattern = re.compile(rf'name="{re.escape(rname)}"')
    for values_dir in sorted(res_dir.glob("values*")):
        if not values_dir.is_dir():
            continue
        for xml_file in sorted(values_dir.glob("*.xml")):
            if xml_file.name == "public.xml":
                continue
            text = xml_file.read_text(encoding="utf-8", errors="replace")
            if not pattern.search(text):
                continue
            try:
                root = ET.fromstring(text)
            except ET.ParseError:
                continue
            for child in root:
                if child.attrib.get("name") != rname:
                    continue
                if target_tag and child.tag != target_tag and not (rtype == "array" and child.tag.endswith("array")):
                    continue
                snippet = ET.tostring(child, encoding="unicode").strip()
                if len(snippet) > 600:
                    snippet = snippet[:600] + " ... (truncated)"
                results.append(f"{values_dir.name}/{xml_file.name}: {snippet}")
    return results


def main() -> int:
    parser = argparse.ArgumentParser(description="Search resource IDs and values across decompiled APKs.")
    parser.add_argument("--root", type=Path, default=default_workspace_root(), help="Workspace root directory")
    parser.add_argument("--apk", nargs="+", default=["all"], help="APK stem(s) (e.g. com.android.systemui oplus) or 'all'")
    parser.add_argument("--name", default=None, help="Regex to match resource name")
    parser.add_argument("--id", default=None, help="Exact hex resource ID (e.g. 0x7f0a0001)")
    parser.add_argument("--type", default=None, help="Resource type (layout, color, dimen, style, attr, id, etc.)")
    parser.add_argument("--values", action="store_true", help="Include value definitions from res/values* and file paths")
    parser.add_argument("--limit", type=int, default=50, help="Max matches per APK (default: 50)")
    args = parser.parse_args()

    if not args.name and not args.id:
        parser.error("Provide at least --name or --id")

    name_regex = re.compile(args.name, re.I) if args.name else None
    target_id = normalize_hex_id(args.id) if args.id else None

    apktool_root = args.root.resolve() / "decompiled" / "apktool"
    total_hits = 0
    for apk_dir in iter_apk_dirs(apktool_root, args.apk):
        hits = search_public_xml(apk_dir / "res" / "values" / "public.xml", name_regex, target_id, args.type, args.limit)
        if not hits:
            continue
        print(f"=== {apk_dir.name} ({len(hits)} match{'es' if len(hits) != 1 else ''}) ===")
        for h in hits:
            total_hits += 1
            print(f"  {h['id']}  @{h['type']}/{h['name']}")
            if args.values or target_id:
                defs = find_resource_values(apk_dir / "res", h["type"], h["name"])
                for d in defs:
                    print(f"      -> {d}")

    if total_hits == 0:
        print("No matching resources found.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
