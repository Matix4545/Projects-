"""Frames the raw app screens into Google Play listing images.

The raw screens come from the StoreScreenshots test (run it with -PscreenshotsDir=<dir>), in a
folder per place. The images come out in a folder per Google Play listing: es-419 (Mexico), latam (the
custom listing for the rest of Latin America), pt-BR and en-US.

Usage: python3 tools/frame_listing.py <shots dir> <icon 512 png> <out dir>
"""
import multiprocessing
import os
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT, ICON, OUT_ROOT = sys.argv[1], sys.argv[2], sys.argv[3]

# The app's own typeface and colours (ui/theme/Theme.kt).
FONT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../app/src/main/res/font/")
TITLE = FONT_DIR + "archivo_display.ttf"
BODY = FONT_DIR + "archivo_medium.ttf"
BOLD = FONT_DIR + "archivo_bold.ttf"

INK = (0x1B, 0x0F, 0x57)
INK_RAISED = (0x2E, 0x1E, 0x7D)
LIGHT = (0x3F, 0xE3, 0xFF)
PINK = (0xFF, 0x7A, 0xB9)
MARIGOLD = (0xFF, 0xB2, 0x1A)
GREEN = (0x35, 0xD3, 0x99)
VIOLET = (0xB8, 0x9B, 0xFF)
LILAC = (0xE2, 0xDD, 0xFF)
WHITE = (255, 255, 255)
W, H = 1080, 1920
MARGIN = 72


def mix(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))


def smooth_mask(w, h, paint):
    """A mask drawn at four times the size, so its edges come out smooth."""
    big = Image.new("L", (round(w) * 4, round(h) * 4), 0)
    paint(ImageDraw.Draw(big))
    return big.resize((round(w), round(h)), Image.LANCZOS)


def smooth_box(img, box, radius, fill):
    x0, y0, x1, y1 = (round(v) for v in box)
    w, h = x1 - x0, y1 - y0
    mask = smooth_mask(w, h, lambda d: d.rounded_rectangle((0, 0, w * 4 - 1, h * 4 - 1), radius * 4, fill=255))
    img.paste(tuple(fill[:3]), (x0, y0, x1, y1), mask)


def sheet(w, h, color, fold):
    """A flat sheet of colour with its top-right corner folded, like the app's document cards."""
    img = Image.new("RGBA", (w, h), color + (255,))
    behind = LIGHT if color == INK else INK
    img.paste(mix(color, WHITE, 0.45), (w - fold, 0, w, fold))
    f = fold * 4
    img.paste(behind, (w - fold, 0, w, fold), smooth_mask(fold, fold, lambda d: d.polygon([(0, 0), (f, 0), (f, f)], fill=255)))
    return img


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


def fitted(draw, lines, path, size, width):
    font = ImageFont.truetype(path, size)
    while max(draw.textlength(l, font=font) for l in lines) > width:
        size -= 2
        font = ImageFont.truetype(path, size)
    return font, size


def captions(img, color, title, subtitle, pro, top=92):
    """Left-aligned title and subtitle; returns where they end."""
    d = ImageDraw.Draw(img)
    ink, soft = (WHITE, (0xC3, 0xBC, 0xEE)) if color == INK else (INK, mix(INK, color, 0.12))
    lines = title.split("\n")
    # The first line must clear the folded corner.
    font, size = fitted(d, lines, TITLE, 82, W - MARGIN - 190)
    y = top
    for line in lines:
        d.text((MARGIN, y), line, font=font, fill=ink, anchor="la")
        y += round(size * 1.12)
    y += 16
    sf = ImageFont.truetype(BODY, 38)
    for line in wrap(d, subtitle, sf, W - 2 * MARGIN):
        d.text((MARGIN, y), line, font=sf, fill=soft, anchor="la")
        y += 48
    if pro:
        # Says plainly which screens need the subscription.
        f = ImageFont.truetype(BOLD, 28)
        text = TEXTS["pro"]
        w = d.textlength(text, font=f)
        y += 12
        smooth_box(img, (MARGIN, y, MARGIN + w + 40, y + 50), 14, INK if color != INK else MARIGOLD)
        d.text((MARGIN + 20, y + 25), text, font=f, fill=WHITE if color != INK else INK, anchor="lm")
        y += 50
    return y


def rounded(img, radius):
    w, h = img.size
    mask = smooth_mask(w, h, lambda d: d.rounded_rectangle((0, 0, w * 4 - 1, h * 4 - 1), radius * 4, fill=255))
    out = img.convert("RGBA")
    out.putalpha(mask)
    return out


def shadow(canvas, box, radius, blur=30, offset=20, alpha=90):
    layer = Image.new("RGBA", canvas.size, INK + (0,))
    x0, y0, x1, y1 = box
    ImageDraw.Draw(layer).rounded_rectangle((x0, y0 + offset, x1, y1 + offset), radius, fill=(8, 0, 30, alpha))
    canvas.alpha_composite(layer.filter(ImageFilter.GaussianBlur(blur)))


def status_bar(width, color):
    """A plain phone status bar: the time on the left, signal and battery on the right."""
    h = round(width * 0.058)
    bar = Image.new("RGB", (width, h), color)
    d = ImageDraw.Draw(bar)
    ink = WHITE if sum(color) < 380 else (28, 27, 31)
    d.text((round(width * 0.07), h / 2), "9:41", font=ImageFont.truetype(BOLD, round(h * 0.5)), fill=ink, anchor="lm")
    right = width - round(width * 0.07)
    bh = round(h * 0.36)
    cy = h / 2
    d.rounded_rectangle((right - bh * 1.9, cy - bh / 2, right, cy + bh / 2), 4, outline=ink, width=2)
    d.rectangle((right - bh * 1.9 + 4, cy - bh / 2 + 4, right - bh * 0.5, cy + bh / 2 - 4), fill=ink)
    x = right - bh * 1.9 - 22
    for i in range(4):
        bar_h = bh * (0.35 + 0.22 * i)
        d.rectangle((x - (3 - i) * 9 - 6, cy + bh / 2 - bar_h, x - (3 - i) * 9, cy + bh / 2), fill=ink)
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
    body = rounded(Image.new("RGB", (width + 2 * bezel, display.height + 2 * bezel), (10, 6, 26)), radius)
    body.alpha_composite(rounded(display, radius - bezel), (bezel, bezel))
    cam = round(width * 0.022)
    cx = body.width // 2
    cy = bezel + bar.height // 2
    ImageDraw.Draw(body).ellipse((cx - cam, cy - cam, cx + cam, cy + cam), fill=(10, 8, 20, 255))
    return body, radius


def screen_frame(name, color, title, subtitle, pro):
    canvas = sheet(W, H, color, 150)
    bottom = captions(canvas, color, title, subtitle, pro)
    screen = Image.open(os.path.join(SHOTS, name + ".png"))
    room = H - (bottom + 46) - 56
    width = 760
    while True:
        body, radius = phone(screen, width)
        if body.height <= room:
            break
        width -= 6
    x = (W - body.width) // 2
    y = H - body.height - 56
    shadow(canvas, (x, y, x + body.width, y + body.height), radius)
    canvas.alpha_composite(body, (x, y))
    return canvas.convert("RGB")


def paper_card(path, width, angle):
    page = Image.open(path).convert("RGB")
    page = page.resize((width, round(page.height * width / page.width)), Image.LANCZOS)
    return rounded(page, 10).rotate(angle, resample=Image.BICUBIC, expand=True)


def pill(canvas, xy, text, fill, ink, size=40, check=False):
    d = ImageDraw.Draw(canvas)
    f = ImageFont.truetype(BOLD, size)
    pad, tall = size * 0.75, round(size * 1.85)
    extra = size * 1.1 if check else 0
    x, y = xy
    smooth_box(canvas, (x, y, x + d.textlength(text, font=f) + 2 * pad + extra, y + tall), size * 0.5, fill)
    if check:
        cx, cy, u = x + pad + size * 0.35, y + tall / 2, size / 40
        d.line((cx - 14 * u, cy, cx - 4 * u, cy + 11 * u, cx + 16 * u, cy - 12 * u), fill=ink, width=round(7 * u), joint="curve")
    d.text((x + pad + extra, y + tall / 2), text, font=f, fill=ink, anchor="lm")


def before_after_frame(color, title, subtitle):
    canvas = sheet(W, H, color, 150)
    bottom = captions(canvas, color, title, subtitle, pro=False)
    before = paper_card(os.path.join(SHOTS, "antes.png"), 580, 5)
    after = paper_card(os.path.join(SHOTS, "despues.png"), 660, -3)
    bx, by = 34, bottom + 70
    ax, ay = W - after.width - 30, H - after.height - 50
    for card, (x, y) in ((before, (bx, by)), (after, (ax, ay))):
        shadow(canvas, (x + 20, y + 20, x + card.width - 20, y + card.height - 20), 20, blur=24, offset=18, alpha=110)
        canvas.alpha_composite(card, (x, y))
    pill(canvas, (bx + 70, by - 4), TEXTS["before"], WHITE, INK)
    pill(canvas, (ax + 30, ay - 20), TEXTS["after"], INK, WHITE, check=True)
    return canvas.convert("RGB")


# For each listing: the folder with its screens, small texts, and the images in the order Play shows
# them (screen, colour, title, subtitle, whether it needs Pro). No screen means the before and after.
LISTINGS = {
    "es-419": {
        "shots": "es",
        "pro": "Con EscaneaYA Pro",
        "before": "Antes",
        "after": "Después",
        "slogan": ("Resuelve tu trámite", "desde el celular"),
        "pills": ("INE", "Portales", "Excel", "Firma"),
        "frames": [
            ("1-inicio", INK, "Resuelve tu trámite\ndesde el celular", "INE, portales y banco: tus papeles como te los piden", False),
            ("3-ine", PINK, "Tu INE lista\npara entregar", "Los dos lados a tamaño real, con «Solo para trámite»", True),
            ("7-portales", MARIGOLD, "El PDF del tamaño\nque pide el portal", "Menos de 2 MB, con el texto legible", True),
            ("2-excel", GREEN, "Tu estado de\ncuenta en Excel", "Del PDF del banco a columnas, y revisa que cuadre", True),
            (None, LIGHT, "Recorta y\nendereza sola", "Quita la mesa y las sombras. Gratis, sin marca de agua", False),
            ("4-rescatar", LILAC, "Recibos viejos,\notra vez legibles", "Oscurece lo desteñido sin inventar nada", True),
            ("5-editar", VIOLET, "Tapa tus datos\nantes de mandar", "También marcador, pluma, texto y firma", True),
            ("6-datos", PINK, "Copia tu CURP,\nRFC y CLABE", "Los encuentra solos en tus documentos", True),
        ],
    },
    "latam": {
        "shots": "latam",
        "pro": "Con EscaneaYA Pro",
        "before": "Antes",
        "after": "Después",
        "slogan": ("Resuelve tu trámite", "desde el celular"),
        "pills": ("Cédula o DNI", "Portales", "Excel", "Firma"),
        "frames": [
            ("1-inicio", INK, "Resuelve tu trámite\ndesde el celular", "Cédula, portales y banco, como te los piden", False),
            ("3-ine", PINK, "Cédula o DNI\npara entregar", "Los dos lados a tamaño real, con «Solo para trámite»", True),
            ("7-portales", MARIGOLD, "El PDF del tamaño\nque pide el portal", "Menos de 2 MB, con el texto legible", True),
            ("2-excel", GREEN, "Tu estado de\ncuenta en Excel", "Del PDF del banco a columnas, y revisa que cuadre", True),
            (None, LIGHT, "Recorta y\nendereza sola", "Quita la mesa y las sombras. Gratis, sin marca de agua", False),
            ("4-rescatar", LILAC, "Recibos viejos,\notra vez legibles", "Oscurece lo desteñido sin inventar nada", True),
            ("5-editar", VIOLET, "Tapa tus datos\nantes de mandar", "También marcador, lápiz, texto y firma", True),
            ("6-datos", PINK, "Copia tu RUT,\nNIT, RUC o CUIT", "Los encuentra solos en tus documentos", True),
        ],
    },
    "pt-BR": {
        "shots": "pt",
        "pro": "Com o EscaneaYA Pro",
        "before": "Antes",
        "after": "Depois",
        "slogan": ("Resolva sua papelada", "pelo celular"),
        "pills": ("RG e CNH", "Portais", "Excel", "Assinar"),
        "frames": [
            ("1-inicio", INK, "Resolva sua papelada\npelo celular", "RG, portais e banco: seus papéis do jeito que pedem", False),
            ("3-ine", PINK, "RG ou CNH pronto\npara entregar", "Frente e verso em tamanho real, na mesma folha", True),
            ("7-portales", MARIGOLD, "O PDF no tamanho\nque o portal pede", "Menos de 2 MB, com o texto legível", True),
            ("2-excel", GREEN, "Seu extrato do\nbanco no Excel", "Do PDF do banco para colunas, e confere se bate", True),
            (None, LIGHT, "Recorta e\nendireita sozinho", "Tira a mesa e as sombras. Grátis, sem marca d’água", False),
            ("4-rescatar", LILAC, "Recibos velhos,\nlegíveis de novo", "Escurece o que desbotou, sem inventar nada", True),
            ("5-editar", VIOLET, "Oculte seus dados\nantes de enviar", "Também marcador, caneta, texto e assinatura", True),
            ("6-datos", PINK, "Copie CPF, CNPJ\ne linha digitável", "Encontra sozinho nos seus documentos", True),
        ],
    },
    "en-US": {
        "shots": "en",
        "pro": "With EscaneaYA Pro",
        "before": "Before",
        "after": "After",
        "slogan": ("Get paperwork done", "from your phone"),
        "pills": ("ID copies", "Uploads", "Excel", "Sign"),
        "frames": [
            ("1-inicio", INK, "Get paperwork done\nfrom your phone", "IDs, upload forms and bank statements, ready to send", False),
            ("2-excel", GREEN, "Your bank statement\nin Excel", "From bank PDF to columns, and it checks the math", True),
            (None, LIGHT, "Crops and\nstraightens itself", "No table, no shadows. Free, with no watermark", False),
            ("7-portales", MARIGOLD, "PDFs small enough\nto upload", "Under 2 MB, with the text still readable", True),
            ("3-ine", PINK, "An ID copy,\nready to hand in", "Both sides at real size, marked “For verification only”", True),
            ("4-rescatar", LILAC, "Old receipts,\nreadable again", "Darkens faded ink without making anything up", True),
            ("5-editar", VIOLET, "Hide private details\nbefore you send", "Plus marker, pen, text and signature", True),
            ("6-datos", PINK, "Copy routing\nnumbers and EINs", "It finds them in your documents", True),
        ],
    },
}


def feature_graphic():
    fw, fh = 1024, 500
    canvas = sheet(fw, fh, INK, 84)
    icon = rounded(Image.open(ICON).convert("RGB").resize((108, 108), Image.LANCZOS), 26)
    # The icon's backdrop is this same ink, so a thin edge says where it ends.
    smooth_box(canvas, (59, 51, 173, 165), 29, mix(INK_RAISED, WHITE, 0.3) + (255,))
    canvas.alpha_composite(icon, (62, 54))
    d = ImageDraw.Draw(canvas)
    font = ImageFont.truetype(TITLE, 82)
    d.text((60, 262), "Escanea", font=font, fill=WHITE, anchor="ls")
    d.text((60 + d.textlength("Escanea", font=font), 262), "YA", font=font, fill=LIGHT, anchor="ls")
    d.text((62, 318), TEXTS["slogan"][0], font=ImageFont.truetype(BOLD, 34), fill=WHITE, anchor="ls")
    d.text((62, 360), TEXTS["slogan"][1], font=ImageFont.truetype(BOLD, 34), fill=WHITE, anchor="ls")
    x = 62
    for text, color in zip(TEXTS["pills"], (PINK, MARIGOLD, GREEN, VIOLET)):
        pill(canvas, (x, 400), text, color, INK, size=24)
        x += d.textlength(text, font=ImageFont.truetype(BOLD, 24)) + 36 + 14
    before = paper_card(os.path.join(SHOTS, "antes.png"), 250, 6)
    after = paper_card(os.path.join(SHOTS, "despues.png"), 290, -4)
    for card, (cx, cy) in ((before, (590, 44)), (after, (690, 128))):
        shadow(canvas, (cx + 10, cy + 10, cx + card.width - 10, cy + card.height - 10), 14, blur=16, offset=12, alpha=150)
        canvas.alpha_composite(card, (cx, cy))
    pill(canvas, (700, 116), TEXTS["after"], LIGHT, INK, size=24, check=True)
    path = os.path.join(OUT, "grafico-destacado-1024x500.png")
    canvas.convert("RGB").save(path, optimize=True)
    print(path)


def make(listing):
    global TEXTS, SHOTS, OUT
    TEXTS = LISTINGS[listing]
    SHOTS = os.path.join(ROOT, TEXTS["shots"])
    OUT = os.path.join(OUT_ROOT, listing)
    os.makedirs(OUT, exist_ok=True)
    for i, (name, color, title, subtitle, pro) in enumerate(TEXTS["frames"], 1):
        img = before_after_frame(color, title, subtitle) if name is None else screen_frame(name, color, title, subtitle, pro)
        path = os.path.join(OUT, f"captura-{i}.png")
        img.save(path, optimize=True)
        print(path, img.size, flush=True)
    feature_graphic()


if __name__ == "__main__":
    # One process per listing: each takes the better part of a minute.
    with multiprocessing.Pool() as pool:
        pool.map(make, LISTINGS, chunksize=1)
