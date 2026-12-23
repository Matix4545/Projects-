"""Builds docs/privacidad.html, one page in three languages, from the three policy texts.

Usage: python3 tools/build_privacy.py
"""
import html
import re
from pathlib import Path

DOCS = Path(__file__).resolve().parent.parent / "docs"
PAGE = DOCS / "privacidad.html"
LANGUAGES = [
    ("es", "Español", "privacidad.md"),
    ("en", "English", "privacy-policy.md"),
    ("pt-BR", "Português", "politica-de-privacidade.md"),
]


def inline(text):
    text = html.escape(text, quote=False)
    text = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", text)
    return re.sub(r"\[(.+?)\]\((https://.+?)\)", r'<a href="\2">\1</a>', text)


def body(markdown):
    """The policy texts only use headings, paragraphs and flat lists."""
    out = []
    for block in re.split(r"\n\s*\n", markdown.strip()):
        if block.startswith("# "):
            out.append(f"<h1>{inline(block[2:])}</h1>")
        elif block.startswith("## "):
            out.append(f"<h2>{inline(block[3:])}</h2>")
        elif block.startswith("- "):
            items = [" ".join(item.split()) for item in re.split(r"\n- ", block[2:])]
            out.append("<ul>\n" + "\n".join(f"<li>{inline(i)}</li>" for i in items) + "\n</ul>")
        else:
            out.append(f"<p>{inline(' '.join(block.split()))}</p>")
    return "\n".join(out)


def main():
    old = PAGE.read_text()
    icon = re.search(r'<img alt="" src="(data:image/png;base64,[^"]+)"', old)[1]
    links = "\n".join(f'<a href="#{code}" lang="{code}" hreflang="{code}">{name}</a>' for code, name, _ in LANGUAGES)
    articles = "\n".join(
        f'<article id="{code}" lang="{code}">\n{body((DOCS / file).read_text())}\n</article>' for code, _, file in LANGUAGES
    )
    PAGE.write_text(TEMPLATE.replace("@ICON@", icon).replace("@LINKS@", links).replace("@ARTICLES@", articles))


TEMPLATE = """<!DOCTYPE html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Aviso de privacidad de EscaneaYA</title>
<meta name="claude:search" content="Aviso de privacidad de la app EscaneaYA, un escáner de documentos para Android, en español, inglés y portugués. Explica que los documentos se quedan en el celular, que la app no tiene permiso de internet y qué información técnica envían los servicios de Google. Página de texto con enlaces de idioma arriba.">
<link rel="preconnect" href="https://fonts.googleapis.com">
<link href="https://fonts.googleapis.com/css2?family=Archivo:wght@400;600;800&display=swap" rel="stylesheet">
<style>
:root{color-scheme:light dark;--bg:light-dark(#ffffff,#0f1117);--ink:light-dark(#16151d,#ecebf3);--soft:light-dark(#55536a,#a9a7bd);--band:#1b0f57;--line:light-dark(#e4e2ee,#2a2938);--accent:light-dark(#2b4fd8,#8ea6ff)}
:root[data-theme=light]{color-scheme:light}:root[data-theme=dark]{color-scheme:dark}
*{box-sizing:border-box;min-width:0}
body{margin:0;background:var(--bg);color:var(--ink);font:17px/1.6 Archivo,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;overflow-x:clip}
header{background:var(--band);color:#fff;padding:20px;border-bottom:4px solid #3fe3ff}
.wrap{max-width:760px;margin:0 auto}
header .wrap{display:flex;flex-wrap:wrap;align-items:center;gap:12px 28px}
.brand{display:flex;align-items:center;gap:14px;font-weight:800;font-size:20px;margin-right:auto}
.brand img{width:48px;height:48px;border-radius:12px;flex:none}
nav{display:flex;flex-wrap:wrap;gap:0 20px}
nav a{color:#fff;font-weight:600;padding:10px 0}
main{padding:0 20px 40px}
article{padding:40px 0 48px;scroll-margin-top:0}
article+article{border-top:4px solid var(--line)}
h1{font-size:clamp(30px,6vw,42px);line-height:1.1;margin:0 0 12px;font-weight:800;text-wrap:balance}
h2{font-size:22px;line-height:1.25;margin:36px 0 8px}
p,li{max-width:68ch}
ul{padding-left:1.2em}
li{margin:6px 0}
a{color:var(--accent)}
footer{color:var(--soft);font-size:14px;padding:0 20px 40px}
</style>
</head>
<body>
<header>
<div class="wrap">
<div class="brand"><img alt="" src="@ICON@">EscaneaYA</div>
<nav aria-label="Idioma / Language / Idioma">
@LINKS@
</nav>
</div>
</header>
<main>
<div class="wrap">
@ARTICLES@
</div>
</main>
<footer><div class="wrap">EscaneaYA</div></footer>
</body>
</html>
"""

if __name__ == "__main__":
    main()
