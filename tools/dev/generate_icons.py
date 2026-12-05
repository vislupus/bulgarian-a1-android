#!/usr/bin/env python3
"""Generate the app's icon resources from Lucide SVG sources.

OPTIONAL developer tool - the generated files are checked in, the build never runs this.

    python3 tools/dev/generate_icons.py <path to lucide-static/icons>

Writes:
  app/src/main/res/drawable/ic_*.xml                      (Android vector drawables)
  app/src/main/res/drawable/ic_launcher_foreground.xml    (adaptive launcher icon foreground)
  app/src/main/java/.../domain/lesson/LessonIcons.kt      (inline SVG markup for lesson pages)

Lucide is ISC-licensed; see LICENSES/lucide-LICENSE.txt.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "app/src/main/res/drawable"
KOTLIN = ROOT / "app/src/main/java/com/vislupus/bulgariana1/domain/lesson/LessonIcons.kt"

# Android drawable name -> Lucide icon name (only icons that are actually used)
NATIVE = {
    "ic_arrow_left": "arrow-left",
    "ic_settings": "settings",
    "ic_chevron_left": "chevron-left",
    "ic_chevron_right": "chevron-right",
    "ic_more_vertical": "ellipsis-vertical",
    "ic_circle_check": "circle-check",
    "ic_book_open": "book-open",
}
# Kotlin constant -> Lucide icon name (inline SVG inside lesson pages)
INLINE = {
    "CIRCLE_CHECK": "circle-check",
    "CLIPBOARD_CHECK": "clipboard-check",
    "PENCIL": "pencil",
    "BOOK_OPEN": "book-open",
    "NOTEBOOK_PEN": "notebook-pen",
    "LIGHTBULB": "lightbulb",
    "LIST_CHECKS": "list-checks",
    "CHECK": "check",
    "EYE": "eye",
}
LAUNCHER_ICON = "book-open"


def num(v: float) -> str:
    s = f"{v:.3f}".rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def element_to_path(el) -> str:
    tag = el.tag.split("}")[-1]
    a = el.attrib
    f = lambda k, d=0.0: float(a.get(k, d))
    if tag == "path":
        return a["d"]
    if tag == "circle":
        cx, cy, r = f("cx"), f("cy"), f("r")
        return f"M{num(cx - r)},{num(cy)}a{num(r)},{num(r)} 0 1,0 {num(2 * r)},0a{num(r)},{num(r)} 0 1,0 {num(-2 * r)},0"
    if tag == "ellipse":
        cx, cy, rx, ry = f("cx"), f("cy"), f("rx"), f("ry")
        return f"M{num(cx - rx)},{num(cy)}a{num(rx)},{num(ry)} 0 1,0 {num(2 * rx)},0a{num(rx)},{num(ry)} 0 1,0 {num(-2 * rx)},0"
    if tag == "line":
        return f"M{num(f('x1'))},{num(f('y1'))}L{num(f('x2'))},{num(f('y2'))}"
    if tag in ("polyline", "polygon"):
        nums = [float(n) for n in re.split(r"[\s,]+", a["points"].strip()) if n]
        pts = list(zip(nums[0::2], nums[1::2]))
        d = "M" + " L".join(f"{num(x)},{num(y)}" for x, y in pts)
        return d + ("Z" if tag == "polygon" else "")
    if tag == "rect":
        x, y, w, h = f("x"), f("y"), f("width"), f("height")
        rx = f("rx", a.get("ry", 0))
        ry = f("ry", rx)
        rx, ry = min(rx, w / 2), min(ry, h / 2)
        if rx == 0:
            return f"M{num(x)},{num(y)}h{num(w)}v{num(h)}h{num(-w)}Z"
        return (f"M{num(x + rx)},{num(y)}h{num(w - 2 * rx)}a{num(rx)},{num(ry)} 0 0 1 {num(rx)},{num(ry)}"
                f"v{num(h - 2 * ry)}a{num(rx)},{num(ry)} 0 0 1 {num(-rx)},{num(ry)}"
                f"h{num(-(w - 2 * rx))}a{num(rx)},{num(ry)} 0 0 1 {num(-rx)},{num(-ry)}"
                f"v{num(-(h - 2 * ry))}a{num(rx)},{num(ry)} 0 0 1 {num(rx)},{num(-ry)}Z")
    raise ValueError(f"unsupported SVG element <{tag}>")


def load(icons: Path, name: str):
    tree = ET.parse(icons / f"{name}.svg")
    return [el for el in tree.getroot() if el.tag.split("}")[-1] != "title"]


def vector_xml(paths, size_dp=24, viewport=24, group=None, color="#FF000000") -> str:
    body = []
    for d in paths:
        body.append(
            f'        <path\n            android:fillColor="#00000000"\n            android:pathData="{d}"\n'
            f'            android:strokeColor="{color}"\n            android:strokeLineCap="round"\n'
            f'            android:strokeLineJoin="round"\n            android:strokeWidth="2" />')
    inner = "\n".join(body)
    if group:
        inner = f'    <group\n{group}>\n{inner}\n    </group>'
    else:
        inner = inner.replace("\n        ", "\n    ").replace("        <path", "    <path", 1)
    return (f'<?xml version="1.0" encoding="utf-8"?>\n<!-- Generated from Lucide "{{name}}" (ISC License, see LICENSES/lucide-LICENSE.txt). -->\n'
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            f'    android:width="{size_dp}dp"\n    android:height="{size_dp}dp"\n'
            f'    android:viewportWidth="{viewport}"\n    android:viewportHeight="{viewport}">\n{inner}\n</vector>\n')


def inline_svg(elements) -> str:
    parts = []
    for el in elements:
        tag = el.tag.split("}")[-1]
        attrs = " ".join(f'{k}="{v}"' for k, v in el.attrib.items())
        parts.append(f"<{tag} {attrs}/>")
    return ('<svg class="ico" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" '
            'stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" focusable="false">'
            + "".join(parts) + "</svg>")


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    icons = Path(sys.argv[1])
    for res_name, lucide in NATIVE.items():
        paths = [element_to_path(e) for e in load(icons, lucide)]
        (RES / f"{res_name}.xml").write_text(vector_xml(paths).replace("{name}", lucide), encoding="utf-8")
    # Launcher foreground: 108 dp adaptive canvas, icon scaled into the 66 dp safe zone.
    paths = [element_to_path(e) for e in load(icons, LAUNCHER_ICON)]
    group = ('        android:scaleX="2.25"\n        android:scaleY="2.25"\n'
             '        android:translateX="27"\n        android:translateY="27"')
    (RES / "ic_launcher_foreground.xml").write_text(
        vector_xml(paths, 108, 108, group, "#FFFFFFFF").replace("{name}", LAUNCHER_ICON), encoding="utf-8")
    lines = [
        "// GENERATED by tools/dev/generate_icons.py from lucide-static - do not edit by hand.",
        "// Lucide icons are ISC-licensed; see LICENSES/lucide-LICENSE.txt.",
        "package com.vislupus.bulgariana1.domain.lesson",
        "",
        "/** Inline SVG icons used inside lesson pages (stroke = currentColor). */",
        "internal object LessonIcons {",
    ]
    for const, lucide in INLINE.items():
        svg = inline_svg(load(icons, lucide)).replace("$", "${'$'}")
        lines.append(f'    const val {const} = """{svg}"""')
    lines.append("}")
    KOTLIN.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("icons generated")


if __name__ == "__main__":
    main()
