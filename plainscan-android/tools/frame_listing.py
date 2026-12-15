"""Frames the raw app screens into Google Play listing images.

The raw screens come from the StoreScreenshots test (run it with -PscreenshotsDir=<dir>).

Usage: python3 tools/frame_listing.py <shots dir> <icon 512 png> <out dir>
"""
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

SHOTS, ICON, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
os.makedirs(OUT, exist_ok=True)

FONT_DIR = "/usr/share/fonts/opentype/inter/"
TITLE = FONT_DIR + "InterDisplay-ExtraBold.otf"
if not os.path.exists(TITLE):
    TITLE = FONT_DIR + "Inter-ExtraBold.otf"
BODY = FONT_DIR + "Inter-Medium.otf"
BOLD = FONT_DIR + "Inter-Bold.otf"

TOP = (0x2C, 0x01, 0x56)
BOTTOM = (0x14, 0x3B, 0x9B)
SOFT = (0xD9, 0xD3, 0xFF)
W, H = 1080, 1920


def gradient(w, h):
    """The icon's purple-to-blue gradient, running from the top-left corner."""
    img = Image.new("RGB", (w, h))
    px = img.load()
    span = w + h
    for y in range(h):
        for x in range(w):
            t = (x * 0.35 + y) / (w * 0.35 + h)
            px[x, y] = tuple(round(TOP[i] + (BOTTOM[i] - TOP[i]) * t) for i in range(3))
    # A soft glow so the page doesn't look flat.
    glow = Image.new("L", (w, h), 0)
    ImageDraw.Draw(glow).ellipse((w * 0.1, h * 0.35, w * 0.9, h * 1.05), fill=90)
    glow = glow.filter(ImageFilter.GaussianBlur(w / 6))
    light = Image.new("RGB", (w, h), (0x5B, 0x6C, 0xFF))
    return Image.composite(light, img, glow)


def wrap(draw, text, font, width):
    words, lines, line = text.split(), [], ""
    for word in words:
        trial = (line + " " + word).strip()
        if draw.textlength(trial, font=font) <= width or not line:
            line = trial
        else:
            lines.append(line)
            line = word
    lines.append(line)
    return lines


def captions(img, title, subtitle, top=78):
    d = ImageDraw.Draw(img)
    tf = ImageFont.truetype(TITLE, 68)
    sf = ImageFont.truetype(BODY, 38)
    y = top
    lines = [l for part in title.split("\n") for l in wrap(d, part, tf, W - 120)]
    for line in lines:
        d.text((W / 2, y), line, font=tf, fill="white", anchor="ma")
        y += 80
    y += 14
    for line in wrap(d, subtitle, sf, W - 160):
        d.text((W / 2, y), line, font=sf, fill=SOFT, anchor="ma")
        y += 50
    return y


def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, img.width - 1, img.height - 1), radius, fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask)
    return out


def shadow(canvas, box, radius, blur=36, offset=24, alpha=150):
    layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    x0, y0, x1, y1 = box
    ImageDraw.Draw(layer).rounded_rectangle((x0, y0 + offset, x1, y1 + offset), radius, fill=(8, 0, 30, alpha))
    canvas.alpha_composite(layer.filter(ImageFilter.GaussianBlur(blur)))


def status_bar(width, color):
    """A plain phone status bar: the time on the left, signal and battery on the right."""
    h = round(width * 0.058)
    bar = Image.new("RGB", (width, h), color)
    d = ImageDraw.Draw(bar)
    ink = (28, 27, 31)
    d.text((round(width * 0.07), h / 2), "9:41", font=ImageFont.truetype(BOLD, round(h * 0.5)), fill=ink, anchor="lm")
    right = width - round(width * 0.07)
    bh = round(h * 0.36)
    cy = h / 2
    # Battery.
    d.rounded_rectangle((right - bh * 1.9, cy - bh / 2, right, cy + bh / 2), 4, outline=ink, width=2)
    d.rectangle((right - bh * 1.9 + 4, cy - bh / 2 + 4, right - bh * 0.5, cy + bh / 2 - 4), fill=ink)
    # Signal bars.
    x = right - bh * 1.9 - 22
    for i in range(4):
        bar_h = bh * (0.35 + 0.22 * i)
        d.rectangle((x - (3 - i) * 9 - 6, cy + bh / 2 - bar_h, x - (3 - i) * 9, cy + bh / 2), fill=ink)
    # Wi-Fi as a simple wedge.
    wx = x - 4 * 9 - 22
    d.pieslice((wx - bh * 1.2, cy - bh * 0.7, wx + bh * 0.2, cy + bh * 0.9), 225, 315, fill=ink)
    return bar


def phone(screen, width):
    """Puts a screen in a slim dark phone body."""
    scale = width / screen.width
    shot = screen.convert("RGB").resize((width, round(screen.height * scale)), Image.LANCZOS)
    bar = status_bar(width, shot.getpixel((4, 4)))
    display = Image.new("RGB", (width, bar.height + shot.height))
    display.paste(bar, (0, 0))
    display.paste(shot, (0, bar.height))
    bezel = round(width * 0.022)
    radius = round(width * 0.085)
    body = Image.new("RGBA", (width + 2 * bezel, display.height + 2 * bezel), (0, 0, 0, 0))
    ImageDraw.Draw(body).rounded_rectangle((0, 0, body.width - 1, body.height - 1), radius, fill=(14, 11, 31, 255))
    ImageDraw.Draw(body).rounded_rectangle((1, 1, body.width - 2, body.height - 2), radius, outline=(70, 64, 110, 255), width=2)
    body.alpha_composite(rounded(display, radius - bezel), (bezel, bezel))
    # Camera hole.
    cam = round(width * 0.022)
    cx = body.width // 2
    cy = bezel + bar.height // 2
    ImageDraw.Draw(body).ellipse((cx - cam, cy - cam, cx + cam, cy + cam), fill=(10, 8, 20, 255))
    return body, radius


def screen_frame(name, title, subtitle):
    canvas = gradient(W, H).convert("RGBA")
    bottom = captions(canvas, title, subtitle)
    screen = Image.open(os.path.join(SHOTS, name + ".png"))
    room = H - (bottom + 34) - 44
    width = 720
    while True:
        body, radius = phone(screen, width)
        if body.height <= room:
            break
        width -= 8
    x = (W - body.width) // 2
    y = H - body.height - 44
    shadow(canvas, (x, y, x + body.width, y + body.height), radius)
    canvas.alpha_composite(body, (x, y))
    return canvas.convert("RGB")


def paper_card(path, width, angle):
    page = Image.open(path).convert("RGB")
    page = page.resize((width, round(page.height * width / page.width)), Image.LANCZOS)
    card = rounded(page, 14)
    return card.rotate(angle, resample=Image.BICUBIC, expand=True)


def pill(canvas, xy, text, fill, ink, icon=None):
    d = ImageDraw.Draw(canvas)
    f = ImageFont.truetype(BOLD, 40)
    tw = d.textlength(text, font=f)
    pad = 30
    extra = 46 if icon else 0
    x, y = xy
    box = (x, y, x + tw + 2 * pad + extra, y + 74)
    shadow(canvas, box, 37, blur=14, offset=8, alpha=110)
    d = ImageDraw.Draw(canvas)
    d.rounded_rectangle(box, 37, fill=fill)
    if icon == "check":
        cx, cy = x + pad + 16, y + 37
        d.line((cx - 14, cy, cx - 4, cy + 11, cx + 16, cy - 12), fill=ink, width=7, joint="curve")
    d.text((x + pad + extra, y + 37), text, font=f, fill=ink, anchor="lm")


def before_after_frame(title, subtitle):
    canvas = gradient(W, H).convert("RGBA")
    bottom = captions(canvas, title, subtitle)
    before = paper_card(os.path.join(SHOTS, "antes.png"), 560, 5)
    after = paper_card(os.path.join(SHOTS, "despues.png"), 640, -3)
    bx, by = 34, bottom + 80
    ax, ay = W - after.width - 30, H - after.height - 50
    for card, (x, y) in ((before, (bx, by)), (after, (ax, ay))):
        shadow(canvas, (x + 20, y + 20, x + card.width - 20, y + card.height - 20), 20, blur=30, offset=26, alpha=170)
        canvas.alpha_composite(card, (x, y))
    pill(canvas, (bx + 70, by - 4), "Antes", (255, 255, 255), (60, 52, 90))
    pill(canvas, (ax + 30, ay - 20), "Después", (0x2E, 0xD1, 0x8C), (6, 40, 26), icon="check")
    # A curved arrow from before to after.
    d = ImageDraw.Draw(canvas)
    pts = []
    for i in range(41):
        t = i / 40
        x = (1 - t) ** 2 * 640 + 2 * (1 - t) * t * 1010 + t * t * 930
        y = (1 - t) ** 2 * (by + 200) + 2 * (1 - t) * t * (by + 260) + t * t * (ay - 60)
        pts.append((x, y))
    d.line(pts, fill=(255, 255, 255, 235), width=12, joint="curve")
    ex, ey = pts[-1]
    px, py = pts[-4]
    ang = math.atan2(ey - py, ex - px)
    head = [
        (ex + 30 * math.cos(ang), ey + 30 * math.sin(ang)),
        (ex + 30 * math.cos(ang + 2.4), ey + 30 * math.sin(ang + 2.4)),
        (ex + 30 * math.cos(ang - 2.4), ey + 30 * math.sin(ang - 2.4)),
    ]
    d.polygon(head, fill=(255, 255, 255, 235))
    return canvas.convert("RGB")


FRAMES = [
    ("1-biblioteca", "Sin anuncios\nni marca de agua", "Gratis, y tus documentos se quedan en tu teléfono"),
    (None, "Escaneos que se\nven como copia", "Endereza, quita sombras y deja el papel blanco"),
    ("2-ine", "Tu INE por los dos\nlados en una hoja", "A tamaño real, con la marca «Solo para trámite»"),
    ("3-documento", "Mándalo directo\npor WhatsApp", "PDF ligero para el SAT, el IMSS o tu correo"),
    ("4-datos", "Copia tu CURP,\nRFC y CLABE", "Los encuentra solos en tus documentos"),
    ("5-mejorar", "Recibos viejos,\notra vez legibles", "Aclara lo desteñido sin inventar nada"),
]

for i, (name, title, subtitle) in enumerate(FRAMES, 1):
    img = before_after_frame(title, subtitle) if name is None else screen_frame(name, title, subtitle)
    path = os.path.join(OUT, f"captura-{i}.png")
    img.save(path, optimize=True)
    print(path, img.size)


def feature_graphic():
    fw, fh = 1024, 500
    canvas = gradient(fw, fh).convert("RGBA")
    icon = Image.open(ICON).convert("RGB").resize((112, 112), Image.LANCZOS)
    icon = rounded(icon, 26)
    shadow(canvas, (64, 52, 176, 164), 26, blur=14, offset=8, alpha=120)
    canvas.alpha_composite(icon, (64, 52))
    d = ImageDraw.Draw(canvas)
    d.text((62, 262), "EscaneaYA", font=ImageFont.truetype(TITLE, 92), fill="white", anchor="ls")
    d.text((66, 322), "Escanea, limpia y manda", font=ImageFont.truetype(BOLD, 36), fill=SOFT, anchor="ls")
    d.text((66, 366), "por WhatsApp en segundos", font=ImageFont.truetype(BOLD, 36), fill=SOFT, anchor="ls")
    f = ImageFont.truetype(BOLD, 24)
    x = 66
    chips = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    cd = ImageDraw.Draw(chips)
    for chip in ("Sin anuncios", "INE", "PDF para SAT"):
        tw = d.textlength(chip, font=f)
        cd.rounded_rectangle((x, 400, x + tw + 36, 444), 22, fill=(255, 255, 255, 46), outline=(255, 255, 255, 110), width=2)
        x += tw + 52
    canvas.alpha_composite(chips)
    d = ImageDraw.Draw(canvas)
    x = 66
    for chip in ("Sin anuncios", "INE", "PDF para SAT"):
        tw = d.textlength(chip, font=f)
        d.text((x + 18, 422), chip, font=f, fill="white", anchor="lm")
        x += tw + 52
    before = paper_card(os.path.join(SHOTS, "antes.png"), 250, 6)
    after = paper_card(os.path.join(SHOTS, "despues.png"), 290, -4)
    for card, (cx, cy) in ((before, (590, 40)), (after, (700, 110))):
        shadow(canvas, (cx + 10, cy + 10, cx + card.width - 10, cy + card.height - 10), 14, blur=20, offset=16, alpha=170)
        canvas.alpha_composite(card, (cx, cy))
    pill_font = ImageFont.truetype(BOLD, 24)
    d = ImageDraw.Draw(canvas)
    px, py = 730, 96
    d.rounded_rectangle((px, py, px + d.textlength("Después", font=pill_font) + 70, py + 46), 23, fill=(0x2E, 0xD1, 0x8C))
    d.line((px + 18, py + 23, px + 26, py + 31, px + 40, py + 15), fill=(6, 40, 26), width=5, joint="curve")
    d.text((px + 50, py + 23), "Después", font=pill_font, fill=(6, 40, 26), anchor="lm")
    path = os.path.join(OUT, "grafico-destacado-1024x500.png")
    canvas.convert("RGB").save(path, optimize=True)
    print(path)


feature_graphic()
