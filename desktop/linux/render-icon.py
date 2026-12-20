#!/usr/bin/env python3
"""Render the Android launcher foreground vector as a 256x256 PNG for jpackage.

Usage: render-icon.py <ic_launcher_foreground.xml> <out.svg> <out.png>

Mirrors desktop/package.ps1: a rounded #100D14 tile with the vector paths scaled 4x and
offset (-81, -91), drawn in coral #FFB4A8. Rendering uses the first available tool:
rsvg-convert, magick or convert (ImageMagick). Exits non-zero when no renderer exists.
"""
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ANDROID = "{http://schemas.android.com/apk/res/android}"
NIGHT = "#100D14"
CORAL = "#FFB4A8"
SIZE = 256


def attr(element, name):
    return element.get(f"{ANDROID}{name}") or element.get(name)


def build_svg(source):
    vector = ET.parse(source).getroot()
    if not vector.tag.endswith("vector"):
        raise ValueError(f"{source}: not an Android <vector> drawable")
    paths = []
    for path in vector.findall("path"):
        data = attr(path, "pathData")
        if not data:
            continue
        fill = CORAL if attr(path, "fillColor") else "none"
        stroke = CORAL if attr(path, "strokeColor") else "none"
        parts = [f'd="{data}"', f'fill="{fill}"', f'stroke="{stroke}"']
        if stroke != "none":
            width = attr(path, "strokeWidth")
            if width:
                parts.append(f'stroke-width="{width}"')
            parts.append('stroke-linecap="round" stroke-linejoin="round"')
        paths.append("      <path " + " ".join(parts) + " />")
    if not paths:
        raise ValueError(f"{source}: no <path> elements")
    return "\n".join([
        '<?xml version="1.0" encoding="UTF-8"?>',
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{SIZE}" height="{SIZE}" viewBox="0 0 {SIZE} {SIZE}">',
        f'  <rect x="0" y="0" width="{SIZE}" height="{SIZE}" rx="65" ry="65" fill="{NIGHT}" />',
        '  <g transform="matrix(4 0 0 4 -81 -91)">',
        *paths,
        '  </g>',
        '</svg>',
        '',
    ])


def render(svg, png):
    renderers = []
    if shutil.which("rsvg-convert"):
        renderers.append(["rsvg-convert", "--width", str(SIZE), "--height", str(SIZE), "--output", str(png), str(svg)])
    if shutil.which("magick"):
        renderers.append(["magick", "-background", "none", str(svg), str(png)])
    elif shutil.which("convert"):
        renderers.append(["convert", "-background", "none", str(svg), str(png)])
    if not renderers:
        raise RuntimeError("no SVG renderer found (install librsvg's rsvg-convert or ImageMagick)")
    failures = []
    for command in renderers:
        try:
            completed = subprocess.run(command, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        except OSError as error:
            failures.append(f"{command[0]}: {error}")
            continue
        if completed.returncode != 0:
            failures.append(f"{command[0]} exited {completed.returncode}: {completed.stderr.strip()}")
            continue
        header = png.read_bytes()[:24] if png.is_file() else b""
        if (len(header) < 24 or header[:8] != b"\x89PNG\r\n\x1a\n"
                or int.from_bytes(header[16:20], "big") != SIZE
                or int.from_bytes(header[20:24], "big") != SIZE):
            failures.append(f"{command[0]} did not produce a {SIZE}x{SIZE} PNG")
            continue
        return command[0]
    raise RuntimeError("; ".join(failures))


def main():
    if len(sys.argv) != 4:
        print(__doc__.strip(), file=sys.stderr)
        return 2
    source, svg_out, png_out = (Path(arg) for arg in sys.argv[1:4])
    try:
        svg = build_svg(source)
        svg_out.write_text(svg, encoding="utf-8")
        png_out.parent.mkdir(parents=True, exist_ok=True)
        tool = render(svg_out, png_out)
    except (OSError, ValueError, ET.ParseError, RuntimeError) as error:
        print(f"Icon rendering failed: {error}", file=sys.stderr)
        return 1
    print(f"Icon rendered with {tool}: {png_out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
