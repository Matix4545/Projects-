"""Draws EscaneaYA's icon everywhere it is needed, from the one set of shapes below.

A sheet of paper with its corner folded over, a tick, and two lines of scanner light. Writes the
adaptive icon (vector drawables), the plain ones for Android 7 and the 512 px one for Google Play.

Usage: python3 tools/make_icon.py
"""
import math
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"

# The app's own colours (ui/theme/Theme.kt).
INK, INK_RAISED, LIGHT, PINK, WHITE = "#1B0F57", "#2E1E7D", "#3FE3FF", "#FF4FA3", "#FFFFFF"

# Everything is measured on a square this wide.
SIZE = 1932
LEFT, TOP, RIGHT, BOTTOM, FOLD = 459, 258, 1473, 1674, 288
BEAM_LEFT, BEAM_RIGHT, BEAMS, BEAM, GLOW = 322, 1610, (620, 1364), 54, 210
GLOW_ALPHA = 0.5

SHEET = [(LEFT, TOP), (RIGHT - FOLD, TOP), (RIGHT, TOP + FOLD), (RIGHT, BOTTOM), (LEFT, BOTTOM)]
CORNER = [(RIGHT - FOLD, TOP), (RIGHT, TOP + FOLD), (RIGHT - FOLD, TOP + FOLD)]
# Each glow, from the beam inwards: (y at the beam, y where it has faded).
GLOWS = [(BEAMS[0], BEAMS[0] + GLOW), (BEAMS[1] + BEAM, BEAMS[1] + BEAM - GLOW)]


def tick(start=(659, 990), turn=(867, 1197), end=(1273, 792), width=165):
    """The outline of a tick drawn with a square-ended pen."""

    def side(a, b, s):
        length = math.dist(a, b)
        n = ((a[1] - b[1]) / length * s, (b[0] - a[0]) / length * s)
        return (a[0] + n[0], a[1] + n[1]), (b[0] + n[0], b[1] + n[1])

    def cross(p, q, r, s):
        d = (q[0] - p[0]) * (s[1] - r[1]) - (q[1] - p[1]) * (s[0] - r[0])
        t = ((r[0] - p[0]) * (s[1] - r[1]) - (r[1] - p[1]) * (s[0] - r[0])) / d
        return p[0] + t * (q[0] - p[0]), p[1] + t * (q[1] - p[1])

    out = []
    for s in (width / 2, -width / 2):
        a, b = side(start, turn, s), side(turn, end, s)
        points = [a[0], cross(*a, *b), b[1]]
        out += points if s > 0 else points[::-1]
    return out


# ---- Vector drawables. The launcher shows the middle 72 of 108, which is the whole square. ----


def at(x, y):
    return f"{18 + x * 72 / SIZE:.2f},{18 + y * 72 / SIZE:.2f}"


def path(*shapes):
    return "".join("M" + "L".join(at(x, y) for x, y in shape) + "z" for shape in shapes)


def box(x0, y0, x1, y1):
    return [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]


def plain(color, *shapes, even_odd=False):
    rule = '\n      android:fillType="evenOdd"' if even_odd else ""
    return f'  <path\n      android:fillColor="{color}"{rule}\n      android:pathData="{path(*shapes)}" />\n'


def fading(shape, y0, y1, stops):
    (_, a), (_, b) = (at(0, y).split(",") for y in (y0, y1))
    items = "".join(f'        <item android:offset="{i}" android:color="{c}" />\n' for i, c in enumerate(stops))
    return (
        f'  <path android:pathData="{shape}">\n    <aapt:attr name="android:fillColor">\n'
        f'      <gradient android:type="linear" android:startX="54" android:startY="{a}" android:endX="54" android:endY="{b}">\n'
        f"{items}      </gradient>\n    </aapt:attr>\n  </path>\n"
    )


def vector(name, note, body):
    (RES / "drawable").mkdir(exist_ok=True)
    (RES / f"drawable/{name}.xml").write_text(
        f'<?xml version="1.0" encoding="utf-8"?>\n<!-- {note} Made by tools/make_icon.py. -->\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        + ('    xmlns:aapt="http://schemas.android.com/aapt"\n' if "aapt:" in body else "")
        + '    android:width="108dp"\n    android:height="108dp"\n    android:viewportWidth="108"\n    android:viewportHeight="108">\n'
        + body
        + "</vector>\n"
    )


def drawables():
    vector("ic_launcher_background", "The icon's backdrop.", fading("M0,0h108v108h-108z", 0, SIZE, (INK, INK_RAISED)))
    alpha = f"#{round(GLOW_ALPHA * 255):02X}"
    glows = "".join(
        fading(path(box(BEAM_LEFT, min(a, b), BEAM_RIGHT, max(a, b))), a, b, (alpha + LIGHT[1:], "#00" + LIGHT[1:])) for a, b in GLOWS
    )
    beams = [box(BEAM_LEFT, y, BEAM_RIGHT, y + BEAM) for y in BEAMS]
    vector(
        "ic_launcher_foreground",
        "A sheet with its corner folded, a tick and two lines of scanner light.",
        plain(WHITE, SHEET) + plain(PINK, CORNER) + glows + plain(INK, tick()) + plain(LIGHT, *beams),
    )
    # In one colour the light can only be told from the paper by the gaps it leaves in it.
    gap = 40
    upper, lower = BEAMS
    top_part = box(LEFT, TOP, RIGHT - FOLD - gap, upper)
    corner = [(RIGHT - FOLD, TOP), (RIGHT, TOP + FOLD), (RIGHT, upper), (RIGHT - FOLD, upper)]
    ends = [box(x0, y, x1, y + BEAM) for y in BEAMS for x0, x1 in ((BEAM_LEFT, LEFT - gap), (RIGHT + gap, BEAM_RIGHT))]
    middle = box(LEFT, upper + BEAM, RIGHT, lower)
    vector(
        "ic_launcher_monochrome",
        "The icon in one colour, for Android's themed icons.",
        plain("#FF000000", top_part, corner, middle, tick(), box(LEFT, lower + BEAM, RIGHT, BOTTOM), *ends, even_odd=True),
    )


# ---- Pictures ----


def picture(size):
    """The whole square, drawn large and scaled down so its edges come out smooth."""
    big = 2048 if size <= 512 else size * 4
    k = big / SIZE
    img = Image.new("RGB", (big, big), INK)
    fade = Image.linear_gradient("L")
    img.paste(INK_RAISED, (0, 0), fade.resize((big, big)))
    d = ImageDraw.Draw(img)

    def fill(shape, color):
        d.polygon([(x * k, y * k) for x, y in shape], fill=color)

    fill(SHEET, WHITE)
    fill(CORNER, PINK)
    for a, b in GLOWS:
        x0, x1, y0, y1 = (round(v * k) for v in (BEAM_LEFT, BEAM_RIGHT, min(a, b), max(a, b)))
        mask = fade.resize((x1 - x0, y1 - y0)).point(lambda v: round(v * GLOW_ALPHA))
        img.paste(LIGHT, (x0, y0), mask if a > b else mask.transpose(Image.Transpose.FLIP_TOP_BOTTOM))
    fill(tick(), INK)
    for y in BEAMS:
        fill(box(BEAM_LEFT, y, BEAM_RIGHT, y + BEAM), LIGHT)
    return img.resize((size, size), Image.LANCZOS)


def pictures():
    picture(512).save(ROOT / "docs/play-store-icon-512.png", optimize=True)
    for density, size in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
        for name, share, radius in (("ic_launcher", 0.92, 0.2), ("ic_launcher_round", 0.95, 0.5)):
            inner = round(size * share / 2) * 2
            mask = Image.new("L", (inner * 8, inner * 8), 0)
            ImageDraw.Draw(mask).rounded_rectangle((0, 0, inner * 8 - 1, inner * 8 - 1), inner * 8 * radius, fill=255)
            icon = Image.new("RGBA", (size, size), INK + "00")
            icon.paste(picture(inner), ((size - inner) // 2,) * 2, mask.resize((inner, inner), Image.LANCZOS))
            icon.save(RES / f"mipmap-{density}/{name}.png", optimize=True)


if __name__ == "__main__":
    drawables()
    pictures()
