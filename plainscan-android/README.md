# EscaneaYA

An ad-free document scanner for Android, built for Mexican and Latin American paperwork. Open
the app, scan, and send: no ads, no account, no watermark. The app is in Spanish.

The app id on Google Play is `com.escaneaya.app`. The code still uses the working name
`plainscan` (Kotlin package `app.plainscan`). Builds up to 1.2.0 used the id `app.plainscan`,
so 1.2.1 and later install as a separate app next to them.

## What it does

- **Open and scan**: the app opens straight into the scanner (can be turned off in Ajustes).
  Live edge detection, automatic capture, crop, straighten and clean-up come from Google's
  on-device ML Kit document scanner, which runs inside Google Play services.
- **Automatic clean-up**: every new scan comes out like a clean copy: white, even paper
  (no shadows, yellowing or stains), darker and sharper ink, a crooked page turned straight,
  and dark slivers of table along the edges wiped. It all runs on the phone and only lightens or
  darkens what is in the photo, so it never invents a letter or digit. Photos that aren't
  paper are left alone. Can be turned off in Ajustes.
- **Mejorar / restore**: on any page, pick *Original*, *Color* or *B/N* and *Suave*, *Normal*
  or *Fuerte*, with a live preview (hold to compare with the photo). *B/N, Fuerte* brings back
  faded thermal receipts and pale photocopies. The untouched photo is kept, so a page can always
  go back to how it was taken.
- **INE / ID mode**: scan the front and back of an INE, licence, cédula or passport; both sides
  are laid out at real size on one letter-size page (A4 if that's the paper setting), like a
  photocopier's ID-copy mode. Prints true to size at 100%.
- **«Solo para trámite» mark**: one switch stamps a see-through mark with today's date across
  the card, so a copy can't be reused. The text can be changed.
- **Portal-size PDFs**: pick *Portal SAT / IMSS* (under 2 MB) or *Correo / WhatsApp* (under 1 MB)
  and the PDF is shrunk just enough: the best-looking resolution and quality step that fits,
  stopping where printed text is still readable.
- **WhatsApp first**: the main button sends the PDF straight to WhatsApp (or WhatsApp
  Business); without WhatsApp it opens the share sheet.
- **Clean names**: `Escaneo_15Dic2026`, then, once the text is read, `INE_Dic2026`,
  `Recibo_Luz_Dic2026`, `Constancia_SAT_Dic2026`… (no accents or spaces, so portals accept them).
  The rename dialog offers one-tap names.
- **Copy CURP, RFC, CLABE**: the text screen lists CURP, RFC, CLABE, NSS and clave de elector
  found on the pages, each checked against its official check digit, and copies one with a tap.
- **Finger signature**: draw a signature once, then drag and pinch it into place on any page,
  in black or blue ink.
- **Batch scanning**: many pages into one ordered PDF, or one document per page.
- **Also**: search by text inside scans, export the text to Word (.docx), share as pictures,
  save to the phone, print, home-screen shortcuts.
- **Private by design**: the app has **no internet permission**, so it can't show ads or
  upload anything. Documents live in the app's private storage.

Needs Android 7.0 or newer with Google Play services (the scanner runs there).

## Install

Copy `app-release.apk` to the phone and open it. Android will ask you to allow installs from
the app you opened it with (Files, Chrome, Drive…).

## Build

Requires JDK 17+ and the Android SDK (compile SDK 37.2).

```sh
cd plainscan-android
export ANDROID_HOME=/path/to/android-sdk
./gradlew testDebugUnitTest     # unit tests + app flows in Robolectric
./gradlew assembleRelease       # app/build/outputs/apk/release/app-release.apk
```

Release builds are shrunk with R8. Without a signing key they are signed with your local
debug key, which is fine for installing by hand. Android only installs an update over an
existing install if both are signed with the same key, so for the Play Store or long-term use,
create your own key and add a git-ignored `keystore.properties` next to `settings.gradle.kts`:

```properties
storeFile=/absolute/path/to/tramite-listo.jks
storePassword=…
keyAlias=…
keyPassword=…
```

## Code map

| Path | What's there |
| --- | --- |
| `app/src/main/kotlin/app/plainscan/pdf/` | Plain-Kotlin PDF writer that embeds JPEGs as-is |
| `…/data/DocumentStore.kt` | Documents on disk (`files/docs/<id>/meta.json` + page JPEGs), exports, signatures, ID pages |
| `…/data/PageEnhancer.kt` | On-device clean-up: paper flattening, faint-ink recovery, straightening, edge wiping |
| `…/ui/enhance/` | The *Mejorar página* screen |
| `…/statement/` | Reads bank statement movements from the OCR word layout (Excel export comes next) |
| `…/export/XlsxWriter.kt` | Minimal Excel (.xlsx) writer |
| `…/data/PageCompressor.kt` | The resolution/quality ladder used to fit portal size limits |
| `…/data/IdCardSheet.kt` | Lays out ID card sides at real size, draws the «Solo para trámite» mark |
| `…/data/DocNames.kt` | `INE_Dic2026`-style names and document type detection |
| `…/ocr/DataFinder.kt` | Finds and validates CURP, RFC, CLABE, NSS and clave de elector |
| `…/export/DocxWriter.kt` | Writes the recognised text as a Word document |
| `…/scan/DocumentScanner.kt` | Opens the ML Kit document scanner |
| `…/ocr/TextExtractor.kt` | On-device text recognition |
| `…/share/Sharing.kt` | WhatsApp, share sheet, clipboard and printing |
| `…/ui/` | Compose screens: library, document, page viewer, signing, text, tools, settings |
| `app/src/test/` | PDF, storage, naming and data-finder tests, and Robolectric app-flow tests |
| `app/src/test/…/StoreScreenshots.kt` | Saves the Play Store screens with made-up documents (`-PscreenshotsDir=…`) |
| `tools/frame_listing.py` | Frames those screens into 1080×1920 listing images and the 1024×500 feature graphic |
| `docs/play-store-es.md` | Spanish Play Store listing, screenshots, data safety answers and pricing notes |
| `docs/publicar-en-play.md` | Step-by-step guide (Spanish) to publish on Google Play, including the closed test |
| `docs/privacidad.md`, `docs/privacidad.html` | Privacy policy (Spanish) |
| `docs/play/` | Listing images: six phone screenshots and the feature graphic |
