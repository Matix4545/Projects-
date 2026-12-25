"""Builds docs/privacidad.html, one page in three languages, from the three policy texts.

It also writes docs/con-anuncios/, the same policy for the version with ads: the same three texts
with what ADS changes in them, so the two never drift apart.

Usage: python3 tools/build_privacy.py
"""
import base64
import html
import io
import re
from pathlib import Path

from PIL import Image

DOCS = Path(__file__).resolve().parent.parent / "docs"
PAGE = DOCS / "privacidad.html"
WITH_ADS = DOCS / "con-anuncios"
LANGUAGES = [
    ("es", "Español", "privacidad.md"),
    ("en", "English", "privacy-policy.md"),
    ("pt-BR", "Português", "politica-de-privacidade.md"),
]

# What the policy says differently when the free version has ads: (text to replace, new text).
ADS = {
    "es": [
        (
            """- **No hay anuncios ni rastreo.** La app ni siquiera tiene permiso para usar internet.""",
            """- **La versión gratis muestra unos pocos anuncios de Google.** La app usa internet solo para eso, y los
  anuncios nunca reciben tus documentos ni lo que dicen. Con EscaneaYA Pro no hay anuncios.""",
        ),
        (
            """## Servicios de Google que usa la app
""",
            """## Anuncios en la versión gratis

La versión gratis muestra unos pocos anuncios de **Google AdMob**. Para elegirlos, medirlos y evitar
fraudes, Google recopila en tu celular y recibe por una conexión cifrada:

- tu **dirección IP**, con la que puede estimar tu ubicación general (por ejemplo, la ciudad);
- los **identificadores del dispositivo**, como el ID de publicidad de Android;
- tus **interacciones con los anuncios y la app**, como abrirla o tocar un anuncio;
- **datos de diagnóstico**, como tiempos de carga y errores.

Google puede compartir parte de esos datos con las empresas que se anuncian, según su
[Política de privacidad](https://policies.google.com/privacy) y lo que explica en
[cómo usa la información de las apps que usan sus servicios](https://policies.google.com/technologies/partner-sites).
**Nunca recibe tus documentos, su texto, tu firma ni tus contactos.**

Tú decides:

- **Sin anuncios:** con EscaneaYA Pro no se muestran ni se piden.
- **Sin anuncios personalizados:** en los ajustes de tu celular, Google → Anuncios, puedes eliminar tu ID
  de publicidad.
- **Donde la ley pide tu permiso,** la app te pregunta antes de mostrar anuncios, y puedes cambiar tu
  respuesta en Ajustes → «Opciones de privacidad de los anuncios».

## Servicios de Google que usa la app
""",
        ),
        (
            """- **Internet:** la app **no** tiene este permiso.
""",
            """- **Internet, tipo de conexión y trabajo en segundo plano:** solo para los anuncios de la versión gratis.
- **ID de publicidad:** lo usan los anuncios de Google en la versión gratis.
""",
        ),
        (
            """Como no guardamos nada en servidores, no hay datos tuyos que podamos borrar por ti.""",
            """Nosotros no guardamos nada en servidores, así que no hay datos tuyos que podamos borrar por ti. Los que
Google usa para los anuncios se controlan desde tu cuenta de Google y los ajustes de tu celular.""",
        ),
        (
            """La app no está dirigida a menores de 13 años y no recopila información de nadie, de ninguna edad.""",
            """La app no está dirigida a menores de 18 años.""",
        ),
    ],
    "en": [
        (
            """- **There are no ads and no tracking.** The app doesn't even have permission to use the internet.""",
            """- **The free version shows a few ads from Google.** The app uses the internet only for that, and the ads
  never get your documents or what they say. With EscaneaYA Pro there are no ads.""",
        ),
        (
            """## Google services the app uses
""",
            """## Ads in the free version

The free version shows a few ads from **Google AdMob**. To choose them, measure them and prevent fraud,
Google collects the following on your phone and receives it over an encrypted connection:

- your **IP address**, which it can use to estimate your general location (for example, your city);
- **device identifiers**, such as Android's advertising ID;
- your **interactions with the ads and the app**, such as opening it or tapping an ad;
- **diagnostic data**, such as loading times and errors.

Google may share some of that data with the companies that advertise, under its
[Privacy Policy](https://policies.google.com/privacy) and as it explains in
[how it uses information from apps that use its services](https://policies.google.com/technologies/partner-sites).
**It never gets your documents, their text, your signature or your contacts.**

It's up to you:

- **No ads:** with EscaneaYA Pro they are neither shown nor requested.
- **No personalized ads:** in your phone's settings, Google → Ads, you can delete your advertising ID.
- **Where the law asks for your consent,** the app asks before showing ads, and you can change your answer
  in Settings → “Ad privacy choices”.

## Google services the app uses
""",
        ),
        (
            """- **Internet:** the app does **not** have this permission.
""",
            """- **Internet, connection type and background work:** only for the ads in the free version.
- **Advertising ID:** used by Google's ads in the free version.
""",
        ),
        (
            """Since we keep nothing on servers, there is no data of yours that we could delete for you.""",
            """We keep nothing on servers, so there is no data of yours that we could delete for you. What Google uses
for ads is controlled from your Google account and your phone's settings.""",
        ),
        (
            """The app isn't directed at children under 13 and collects no information from anyone, of any age.""",
            """The app isn't directed at anyone under 18.""",
        ),
    ],
    "pt-BR": [
        (
            """- **Não há anúncios nem rastreamento.** O app nem tem permissão para usar a internet.""",
            """- **A versão grátis mostra alguns poucos anúncios do Google.** O app usa a internet só para isso, e os
  anúncios nunca recebem seus documentos nem o que eles dizem. Com o EscaneaYA Pro não há anúncios.""",
        ),
        (
            """## Serviços do Google que o app usa
""",
            """## Anúncios na versão grátis

A versão grátis mostra alguns poucos anúncios do **Google AdMob**. Para escolhê-los, medi-los e evitar
fraudes, o Google coleta no seu celular e recebe por uma conexão criptografada:

- seu **endereço IP**, com o qual pode estimar sua localização geral (por exemplo, a cidade);
- os **identificadores do dispositivo**, como o ID de publicidade do Android;
- suas **interações com os anúncios e o app**, como abri-lo ou tocar em um anúncio;
- **dados de diagnóstico**, como tempos de carregamento e erros.

O Google pode compartilhar parte desses dados com as empresas que anunciam, conforme a
[Política de Privacidade](https://policies.google.com/privacy) dele e o que explica em
[como usa as informações de apps que usam seus serviços](https://policies.google.com/technologies/partner-sites).
**Ele nunca recebe seus documentos, o texto deles, sua assinatura nem seus contatos.**

Você decide:

- **Sem anúncios:** com o EscaneaYA Pro eles não são mostrados nem solicitados.
- **Sem anúncios personalizados:** nas configurações do celular, Google → Anúncios, você pode excluir seu
  ID de publicidade.
- **Onde a lei pede sua permissão,** o app pergunta antes de mostrar anúncios, e você pode mudar a
  resposta em Configurações → “Opções de privacidade dos anúncios”.

## Serviços do Google que o app usa
""",
        ),
        (
            """- **Internet:** o app **não** tem essa permissão.
""",
            """- **Internet, tipo de conexão e trabalho em segundo plano:** só para os anúncios da versão grátis.
- **ID de publicidade:** usado pelos anúncios do Google na versão grátis.
""",
        ),
        (
            """Como não guardamos nada em servidores, não há dados seus que possamos apagar por você.""",
            """Nós não guardamos nada em servidores, então não há dados seus que possamos apagar por você. Os que o
Google usa para os anúncios são controlados na sua conta do Google e nas configurações do celular.""",
        ),
        (
            """O app não é destinado a menores de 13 anos e não coleta informações de ninguém, de nenhuma idade.""",
            """O app não é destinado a menores de 18 anos.""",
        ),
    ],
}


def with_ads(code, text):
    for old, new in ADS[code]:
        if text.count(old) != 1:
            raise SystemExit(f"{code}: the policy no longer says:\n{old}")
        text = text.replace(old, new)
    return text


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


def page(icon, texts, about):
    links = "\n".join(f'<a href="#{code}" lang="{code}" hreflang="{code}">{name}</a>' for code, name, _ in LANGUAGES)
    articles = "\n".join(f'<article id="{code}" lang="{code}">\n{body(texts[code])}\n</article>' for code, _, _ in LANGUAGES)
    return TEMPLATE.replace("@ICON@", icon).replace("@ABOUT@", about).replace("@LINKS@", links).replace("@ARTICLES@", articles)


def main():
    small = io.BytesIO()
    Image.open(DOCS / "play-store-icon-512.png").resize((144, 144), Image.LANCZOS).save(small, "PNG", optimize=True)
    icon = "data:image/png;base64," + base64.b64encode(small.getvalue()).decode()
    texts = {code: (DOCS / file).read_text() for code, _, file in LANGUAGES}
    PAGE.write_text(page(icon, texts, "que la app no tiene permiso de internet"))
    texts = {code: with_ads(code, text) for code, text in texts.items()}
    WITH_ADS.mkdir(exist_ok=True)
    for code, _, file in LANGUAGES:
        (WITH_ADS / file).write_text(texts[code])
    (WITH_ADS / PAGE.name).write_text(page(icon, texts, "qué datos usan los anuncios de la versión gratis"))


TEMPLATE = """<!DOCTYPE html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Aviso de privacidad de EscaneaYA</title>
<meta name="claude:search" content="Aviso de privacidad de la app EscaneaYA, un escáner de documentos para Android, en español, inglés y portugués. Explica que los documentos se quedan en el celular, @ABOUT@ y qué información técnica envían los servicios de Google. Página de texto con enlaces de idioma arriba.">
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
