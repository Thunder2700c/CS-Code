#!/usr/bin/env python3
"""Lossless converter from design/cscode_icon_foreground.svg to Android Adaptive Icon XMLs
and strict VectorDrawable validator. Zero RGB flattening — alpha transparency preserved.
"""
from __future__ import annotations

import pathlib
import re
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC_SVG = ROOT / "design" / "cscode_icon_foreground.svg"
RES = ROOT / "android-app" / "app" / "src" / "main" / "res"

SVG_NS = "{http://www.w3.org/2000/svg}"
ALLOWED_SVG_TAGS = {
    "svg", "defs", "linearGradient", "radialGradient", "stop", "path",
}
FORBIDDEN_SVG_TAGS = {"filter", "mask", "clipPath", "style", "text", "image"}

BASE_SILHOUETTE_PATHS = [
    # Left bracket "<" base underlay
    "M 21.5 51 L 38.5 34 L 40.5 34 L 40.5 43.5 L 31 53 L 31 55 L 40.5 64.5 L 40.5 74 L 38.5 74 L 21.5 57 Z",
    # Right bracket ">" base underlay
    "M 86.5 51 L 69.5 34 L 67.5 34 L 67.5 43.5 L 77 53 L 77 55 L 67.5 64.5 L 67.5 74 L 69.5 74 L 86.5 57 Z",
    # Center slash "/" base underlay
    "M 57.2 26 L 59.2 24 L 65.3 24 L 50.8 82 L 48.8 84 L 42.7 84 Z",
]


def strip_ns(tag: str) -> str:
    return tag.split("}", 1)[1] if "}" in tag else tag


def fmt_offset(raw: str) -> str:
    raw = raw.strip()
    if raw.endswith("%"):
        val = float(raw[:-1]) / 100.0
    else:
        val = float(raw)
    if val == 0.0:
        return "0.0"
    if val == 1.0:
        return "1.0"
    return f"{val:.4g}"


def color_with_opacity(hex_color: str, opacity_raw: str | None) -> str:
    c = hex_color.strip().lstrip("#").upper()
    if len(c) != 6:
        raise ValueError(f"Expected 6-digit hex color, got {hex_color!r}")
    if opacity_raw is None or float(opacity_raw) >= 1.0:
        return f"#{c}"
    alpha = max(0, min(255, round(float(opacity_raw) * 255)))
    return f"#{alpha:02X}{c}"


def check_safe_zone(path_d: str) -> tuple[float, float, float, float]:
    nums = [float(n) for n in re.findall(r"-?\d+(?:\.\d+)?", path_d)]
    xs = nums[0::2]
    ys = nums[1::2]
    return min(xs), min(ys), max(xs), max(ys)


def build_gradient_xml(grad_el: ET.Element, indent: str = "        ") -> str:
    kind = strip_ns(grad_el.tag)
    stops = []
    for st in grad_el:
        if strip_ns(st.tag) != "stop":
            raise ValueError(f"Unexpected child inside gradient: {st.tag}")
        offset = fmt_offset(st.attrib["offset"])
        color = color_with_opacity(st.attrib["stop-color"], st.attrib.get("stop-opacity"))
        stops.append(f'{indent}    <item android:color="{color}" android:offset="{offset}" />')
    stops_str = "\n".join(stops)

    if kind == "linearGradient":
        x1, y1 = grad_el.attrib["x1"], grad_el.attrib["y1"]
        x2, y2 = grad_el.attrib["x2"], grad_el.attrib["y2"]
        return (
            f'{indent}<aapt:attr name="android:fillColor">\n'
            f'{indent}    <gradient\n'
            f'{indent}        android:type="linear"\n'
            f'{indent}        android:startX="{x1}"\n'
            f'{indent}        android:startY="{y1}"\n'
            f'{indent}        android:endX="{x2}"\n'
            f'{indent}        android:endY="{y2}">\n'
            f'{stops_str}\n'
            f'{indent}    </gradient>\n'
            f'{indent}</aapt:attr>'
        )
    if kind == "radialGradient":
        cx, cy, r = grad_el.attrib["cx"], grad_el.attrib["cy"], grad_el.attrib["r"]
        return (
            f'{indent}<aapt:attr name="android:fillColor">\n'
            f'{indent}    <gradient\n'
            f'{indent}        android:type="radial"\n'
            f'{indent}        android:centerX="{cx}"\n'
            f'{indent}        android:centerY="{cy}"\n'
            f'{indent}        android:gradientRadius="{r}">\n'
            f'{stops_str}\n'
            f'{indent}    </gradient>\n'
            f'{indent}</aapt:attr>'
        )
    raise ValueError(f"Unsupported gradient tag: {kind}")


def main() -> None:
    tree = ET.parse(SRC_SVG)
    svg = tree.getroot()
    assert svg.attrib.get("viewBox") == "0 0 108 108", f"Bad viewBox: {svg.attrib.get('viewBox')}"

    # Audit source SVG tags
    raw_text = SRC_SVG.read_text()
    assert "rgba(" not in raw_text.lower(), "Found forbidden rgba() in SVG"
    for el in svg.iter():
        t = strip_ns(el.tag)
        if t in FORBIDDEN_SVG_TAGS:
            raise ValueError(f"Forbidden SVG tag found: <{t}>")
        if t not in ALLOWED_SVG_TAGS:
            raise ValueError(f"Unexpected SVG tag found: <{t}>")

    gradients: dict[str, ET.Element] = {}
    paths: list[ET.Element] = []
    for child in svg:
        t = strip_ns(child.tag)
        if t == "defs":
            for g in child:
                gt = strip_ns(g.tag)
                assert gt in ("linearGradient", "radialGradient")
                assert g.attrib.get("gradientUnits") == "userSpaceOnUse"
                gradients[g.attrib["id"]] = g
        elif t == "path":
            paths.append(child)

    # Verify all artwork stays within Android Adaptive Icon safe zone (21..87)
    gmin_x, gmin_y, gmax_x, gmax_y = 108.0, 108.0, 0.0, 0.0
    path_blocks: list[str] = []
    grad_refs = 0
    for p in paths:
        d = p.attrib["d"]
        x0, y0, x1, y1 = check_safe_zone(d)
        gmin_x, gmin_y = min(gmin_x, x0), min(gmin_y, y0)
        gmax_x, gmax_y = max(gmax_x, x1), max(gmax_y, y1)
        fill = p.attrib["fill"].strip()
        fill_opacity = p.attrib.get("fill-opacity")

        if fill.startswith("url(#") and fill.endswith(")"):
            gid = fill[5:-1]
            grad_el = gradients[gid]
            grad_refs += 1
            alpha_attr = f'\n        android:fillAlpha="{fill_opacity}"' if fill_opacity else ""
            path_blocks.append(
                f'    <path\n'
                f'        android:pathData="{d}"{alpha_attr}>\n'
                f'{build_gradient_xml(grad_el)}\n'
                f'    </path>'
            )
        else:
            alpha_attr = f'\n        android:fillAlpha="{fill_opacity}"' if fill_opacity else ""
            path_blocks.append(
                f'    <path\n'
                f'        android:fillColor="{fill.upper()}"{alpha_attr}\n'
                f'        android:pathData="{d}" />'
            )

    assert 21.0 <= gmin_x and gmax_x <= 87.0 and 21.0 <= gmin_y and gmax_y <= 87.0, (
        f"Artwork outside 21..87 safe zone: x=({gmin_x}, {gmax_x}) y=({gmin_y}, {gmax_y})"
    )

    fg_xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    xmlns:aapt="http://schemas.android.com/aapt"\n'
        '    android:width="108dp"\n'
        '    android:height="108dp"\n'
        '    android:viewportWidth="108"\n'
        '    android:viewportHeight="108">\n'
        + "\n".join(path_blocks)
        + "\n</vector>\n"
    )

    # Crimson-obsidian radial studio backdrop (#320A14 -> #1B060B -> #0D0306) matching CrimsonFS
    bg_xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    xmlns:aapt="http://schemas.android.com/aapt"\n'
        '    android:width="108dp"\n'
        '    android:height="108dp"\n'
        '    android:viewportWidth="108"\n'
        '    android:viewportHeight="108">\n'
        '    <path android:pathData="M 0 0 L 108 0 L 108 108 L 0 108 Z">\n'
        '        <aapt:attr name="android:fillColor">\n'
        '            <gradient\n'
        '                android:type="radial"\n'
        '                android:centerX="54"\n'
        '                android:centerY="50"\n'
        '                android:gradientRadius="72">\n'
        '                <item android:color="#320A14" android:offset="0.0" />\n'
        '                <item android:color="#1B060B" android:offset="0.55" />\n'
        '                <item android:color="#0D0306" android:offset="1.0" />\n'
        '            </gradient>\n'
        '        </aapt:attr>\n'
        '    </path>\n'
        '</vector>\n'
    )

    mono_paths = "\n".join(
        f'    <path\n        android:fillColor="#FFFFFF"\n        android:pathData="{d}" />'
        for d in BASE_SILHOUETTE_PATHS
    )
    mono_xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="108dp"\n'
        '    android:height="108dp"\n'
        '    android:viewportWidth="108"\n'
        '    android:viewportHeight="108">\n'
        f'{mono_paths}\n'
        '</vector>\n'
    )

    adaptive_xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@drawable/ic_launcher_background" />\n'
        '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
        '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n'
        '</adaptive-icon>\n'
    )

    splash_xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<resources>\n'
        '    <color name="cscode_splash_bg">#140609</color>\n'
        '    <style name="Theme.CSCode.Splash" parent="@android:style/Theme.DeviceDefault.NoActionBar">\n'
        '        <item name="android:windowSplashScreenBackground">@color/cscode_splash_bg</item>\n'
        '        <item name="android:windowSplashScreenAnimatedIcon">@drawable/ic_launcher_foreground</item>\n'
        '    </style>\n'
        '</resources>\n'
    )

    outputs = {
        RES / "drawable" / "ic_launcher_foreground.xml": fg_xml,
        RES / "drawable" / "ic_launcher_background.xml": bg_xml,
        RES / "drawable" / "ic_launcher_monochrome.xml": mono_xml,
        RES / "mipmap-anydpi-v26" / "ic_launcher.xml": adaptive_xml,
        RES / "mipmap-anydpi-v26" / "ic_launcher_round.xml": adaptive_xml,
        RES / "values-v31" / "themes_splash.xml": splash_xml,
    }

    for path, content in outputs.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")

    # Strict validation of all generated XMLs
    allowed_vd_tags = {"vector", "path", "gradient", "item", "attr"}
    for path in outputs:
        parsed = ET.parse(path).getroot()
        root_tag = strip_ns(parsed.tag)
        if root_tag == "vector":
            for el in parsed.iter():
                t = strip_ns(el.tag)
                if t not in allowed_vd_tags:
                    raise ValueError(f"Unsupported VectorDrawable tag <{t}> in {path}")
                for k, v in el.attrib.items():
                    if "stop-opacity" in k or "%" in v:
                        raise ValueError(f"Invalid VectorDrawable attr {k}={v!r} in {path}")

    print(
        f"OK: converted {len(paths)} paths ({grad_refs} gradient fills, "
        f"{len(gradients)} gradient defs) | bounds x=[{gmin_x}, {gmax_x}] y=[{gmin_y}, {gmax_y}]"
    )
    print(f"OK: validated {len(outputs)} XML files cleanly")


if __name__ == "__main__":
    main()
