# EscaneaYA

Gets paperwork ready on the phone, for Mexico, the rest of Latin America, Brazil and the United States: an ID copy ready to hand in, a
PDF of the size upload portals ask for, a bank statement in Excel. Under it is an ad-free
document scanner: no ads, no account, no watermark. The app is in Spanish, English and Brazilian
Portuguese. Scanning is free; everything else is EscaneaYA Pro, a Google Play subscription.

The app id on Google Play is `com.escaneaya.app`. The code still uses the working name
`plainscan` (Kotlin package `app.plainscan`). Builds up to 1.2.0 used the id `app.plainscan`,
so 1.2.1 and later install as a separate app next to them.

## What it does

### Free

- **Home page**: the app opens on "¿Qué trámite traes hoy?" with the errands people come for, their
  documents and the scan button. It can open straight into the scanner instead (in Ajustes).
- **Scan**: live edge detection and automatic capture come from Google's on-device ML Kit document
  scanner, which runs inside Google Play services.
- **Automatic crop**: whatever the page came from (the scanner, the camera, a photo from the
  gallery), the app then finds the sheet's edges itself, cuts away the table, undoes the
  perspective in the sheet's true proportions, straightens curved sides and levels lines of print
  bent by folds. A page that already fills its picture is left alone. A dark stripe or a block of colour
  printed on it (the back of a licence, a letterhead) isn't taken for the sheet. White paper on a white table
  and chequered cloths are the hard cases; there it leaves the photo whole.
- **Recortar**: on any page, drag the four corners by hand with a magnifier. The untouched photo is
  kept, so a page can be cut again at any time.
- **Automatic clean-up**: every new scan comes out like a clean copy: white, even paper
  (no shadows, yellowing or stains), darker and sharper ink, a crooked page turned straight,
  and dark slivers of table along the edges wiped. It all runs on the phone and only lightens or
  darkens what is in the photo, so it never invents a letter or digit. Photos that aren't
  paper are left alone. Can be turned off in Ajustes.
- **WhatsApp first**: the main button sends the PDF straight to WhatsApp (or WhatsApp
  Business); without WhatsApp it opens the share sheet. Also save to the phone and print.
- **Clean names**: `Escaneo_15Dic2026`, then, once the text is read, `INE_Dic2026`,
  `Recibo_Luz_Dic2026`, `Constancia_SAT_Dic2026`… (no accents or spaces, so portals accept them;
  the app shows them with spaces). Receipts and business cards are told apart too, and named after
  whose they are: `Recibo_Oxxo_Dic2026`, `Tarjeta_Ana_Lopez`. The rename dialog offers one-tap names.
- **Batch scanning** into one ordered PDF, reorder, rotate and delete pages, search by name,
  filter by kind (identity, bills, bank, tax, work, contacts).
- **Widget** for the phone's home screen: the scan button and, with Pro and no lock, what has been spent
  this month. It can be placed from Ajustes. See `widget/ScanWidget.kt`.
- **Languages**: follows the phone's (Spanish, English or Portuguese; English for any other) or the
  one picked in Ajustes.
- **Made for each country**, not just translated. The phone's country decides what an ID is called
  (INE, cédula o DNI, RG ou CNH, driver's license) and its real size, whether sheets are letter or
  A4, which papers are suggested as names, and how dates and amounts are written. Mexico's wording
  is in `values-es-rMX` over neutral Spanish in `values-es`. Papers and numbers from every country
  are recognised whatever the language.
- **Private by design**: the app has **no internet permission**, so it can't show ads or
  upload anything (an optional build has two small ads; see [below](#with-or-without-ads)). Documents live in the app's private storage.

### EscaneaYA Pro

- **Knows what was scanned**: with the usual scan button, from the home page, a receipt or a service
  bill opens the expense with its total, a business card the contact ready to save, a bank statement
  its table, and an ID or passport is put at real size on one page. Going back leaves just the
  document, one tap undoes it, and it can be turned off in Ajustes. It goes by the text, read on the
  phone, plus the shape of the page and the size of its print (so the photocopy of an ID stays a
  sheet). While it reads, a line of light goes down the person's own page and stops on what it finds
  (`ui/look/`); it never takes longer than the reading does. When it isn't sure (no clear total, two people's cards in one scan) it only offers it; see
  `ocr/Recognizer.kt`.
- **Bank statements to Excel**: scan a statement or import the bank's PDF. Movements come out as
  Fecha, Descripción, Referencia, Cargo, Abono, Saldo, Página and Revisar, with real dates and
  numbers, totals, and a check that opening balance − charges + credits = closing balance. Rows
  that don't add up are marked. Several statements can go into one workbook. It reads Spanish
  (Mexican, Argentine and Chilean ways of writing amounts), Brazilian (C/D marks, balances per day)
  and US statements (month first, a table each for deposits and withdrawals).
- **Business cards to contacts**: scan the front (and back) of a card, or pick a photo of one. Name,
  company, job title, phones with their kind and extension, e-mail, web page and address are read off
  it and shown next to its picture to be corrected; then the phone's own Contacts app opens with
  everything filled in. No contacts permission. The contact can also be sent as a .vcf file.
- **Mejorar / restore**: on any page, pick *Original*, *Color* or *B/N* and *Suave*, *Normal*
  or *Fuerte*, with a live preview (hold to compare with the photo). *B/N, Fuerte* brings back
  faded thermal receipts and pale photocopies. The untouched photo is kept, so a page can always
  go back to how it was taken.
- **INE / ID mode**: scan the front and back of an INE, licence, cédula or passport; both sides
  are laid out at real size (also Brazil's RG and CNH) on one letter or A4 page, like a
  photocopier's ID-copy mode. Prints true to size at 100%.
- **«Solo para trámite» mark**: one switch stamps a see-through mark with today's date across
  the card, to make clear what the copy is for. The text can be changed.
- **Portal-size PDFs**: from the home page, scan or pick a PDF that is too heavy; or pick *SAT / IMSS* (under 2 MB) or *Correo* (under 1 MB)
  and the PDF is shrunk just enough: the best-looking resolution and quality step that fits,
  stopping where printed text is still readable.
- **Copy CURP, RFC, CLABE**: the text screen lists the numbers found on the pages and copies one
  with a tap: CURP, RFC, CLABE, NSS and clave de elector; CPF, CNPJ (also the new ones with
  letters), PIS and the line that pays a boleto; RUT, NIT, RUC and CUIT; routing numbers. Each is
  checked against its check digit. EIN and SSN have none, so they only count next to their name.
- **Finger signature**: draw a signature once, then drag it into place on any page, in black or blue
  ink. A slider, its corner or two fingers make it larger or smaller; it never leaves the page.
- **Editar página**: highlighter, pen, typed text, black boxes over private data, stains erased.
  Saving burns the marks into the page and drops the old picture and its text, so what was
  covered can't be recovered from the document.
- **Pasaporte**: the data page at real size on one letter page.
- **Import, join, split**: PDFs and photos become documents; several documents become one; each
  scanned page can become its own document.
- **Candado**: opens with the phone's own fingerprint, face or PIN.
- **Proteger documento**: after scanning an ID or a bank statement the app asks whether to protect it;
  any other document can be protected from its menu. Its pages, text and PDF are kept encrypted
  (AES-256-GCM, with a key of its own wrapped by the Android Keystore), it shows no picture on the home
  page, and it opens only after Android checks the owner. Shared, it is an ordinary PDF.
- **Also**: search inside the text, export to Word (.docx), share as JPG.

Needs Android 7.0 or newer with Google Play services (the scanner runs there).

**The free trial** is laid out day by day where Pro is offered: today, the notice, the charge. The phone
itself gives that notice two days before the charge, if it is allowed to and the trial hasn't been
cancelled (`pro/Trial.kt`). Pro is shown without being asked for once in a lifetime, after the first scan.

## Install

Copy `app-release.apk` to the phone and open it. Android will ask you to allow installs from
the app you opened it with (Files, Chrome, Drive…).

## Build

Requires JDK 17+ and the Android SDK (compile SDK 37.2).

```sh
cd plainscan-android
export ANDROID_HOME=/path/to/android-sdk
./gradlew testDebugUnitTest     # unit tests + app flows in Robolectric
./gradlew connectedDebugAndroidTest  # PDF drawing and the Contacts app, on a connected phone or emulator
./gradlew assembleRelease       # app/build/outputs/apk/release/app-release.apk
```

`./gradlew assembleRelease -PproUnlocked=true` builds an APK with Pro open, to try everything
without a subscription. Never publish it; bundles with that flag are refused.

### With or without ads

By default there are no ads, no ads library and no internet permission. A file `admob.properties`
next to `settings.gradle.kts`, with `appId`, `nativeId` and `interstitialId` from AdMob, turns on the
version with two small ads (`app/src/ads/`, against `app/src/noAds/`) and changes the version number.
`-PtestAds=true` builds that version with Google's sample ads, to try it; bundles with that flag are
refused. The rules for when an ad may show are in `…/ads/Ads.kt`. What changes on Google Play is in
[`docs/con-anuncios/`](docs/con-anuncios/README.md).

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

### Icon

`python3 tools/make_icon.py` draws the icon (a sheet with a folded corner, a tick and two lines of
scanner light) in every form it is needed: the adaptive one, the one-colour one for themed icons, the
plain ones for Android 7 and Google Play's. Then run `tools/frame_listing.py` and
`tools/build_privacy.py`, whose images carry it.

## Code map

| Path | What's there |
| --- | --- |
| `app/src/main/kotlin/app/plainscan/pdf/` | Plain-Kotlin PDF writer that embeds JPEGs as-is |
| `…/data/Vault.kt` | Encrypts the files of protected documents, with a key per document that only this phone can unwrap |
| `…/backup/CopyLock.kt` | The backup file with a password: PBKDF2-HMAC-SHA512 and AES-GCM in 64 KB pieces |
| `…/data/DocumentStore.kt` | Documents on disk (`files/docs/<id>/meta.json` + page JPEGs), exports, signatures, ID pages |
| `…/data/PageEnhancer.kt` | On-device clean-up: paper flattening, faint-ink recovery, straightening, edge wiping |
| `…/data/PageFinder.kt`, `PageOutline.kt` | Finds the sheet in a photo: four corners and how its sides bend |
| `…/data/PageCutter.kt`, `PageFlattener.kt` | Lays the sheet flat, and levels lines of print bent by folds |
| `…/data/PageMaker.kt` | Photo → page: cut, flatten, clean up; and `PageSource`, how each page was made |
| `…/data/AppLanguage.kt`, `Paper.kt` | The app's languages and the country it is used in, and the paperwork it knows by name |
| `…/ui/crop/` | The *Recortar página* screen |
| `…/ui/enhance/` | The *Mejorar página* screen |
| `…/statement/` | Reads bank statement movements from the OCR word layout, checks that they add up, builds the workbook |
| `…/contact/`, `…/share/Contacts.kt` | Works out whose business card it is, and hands it to the Contacts app or a .vcf file |
| `…/data/Importer.kt` | Turns PDFs and photos into pages |
| `…/data/PageMark.kt`, `…/ui/edit/` | What can be drawn on a page, and the page editor |
| `…/pro/ProFeature.kt` | The list of what needs Pro; the gates are the `withPro(…)` calls in `Navigation.kt` |
| `…/pro/PlayProStore.kt` | Google Play subscription `escaneaya_pro`: weekly, monthly and yearly plans and the free trial (prices always come from Play) |
| `…/pro/Trial.kt` | Remembers the free trial and gives the notice before it is charged |
| `…/widget/` | The home screen widget, in three shapes |
| `…/ui/look/`, `…/ocr/Sighting.kt` | The light over the page while it is read, and what it stops on |
| `…/ads/` | When the version with ads may show one |
| `…/AppLock.kt` | The lock, with Android's own unlock screen |
| `…/ui/common/Brand.kt`, `…/ui/theme/` | EscaneaYA's look: ink header with the scan line, folded-corner documents, Archivo type |
| `…/export/XlsxWriter.kt` | Minimal Excel (.xlsx) writer |
| `…/data/PageCompressor.kt` | The resolution/quality ladder used to fit portal size limits |
| `…/data/IdCardSheet.kt` | Lays out ID card sides at real size, draws the «Solo para trámite» mark |
| `…/data/DocNames.kt` | `INE_Dic2026`-style names and document type detection |
| `…/ocr/DataFinder.kt` | Finds and validates official numbers: CURP, RFC, CLABE, CPF, CNPJ, boletos, RUT, routing numbers… |
| `…/export/DocxWriter.kt` | Writes the recognised text as a Word document |
| `…/scan/DocumentScanner.kt` | Opens the ML Kit document scanner |
| `…/ocr/TextExtractor.kt` | On-device text recognition |
| `…/ocr/Recognizer.kt` | Tells what was scanned (receipt, card, ID, statement…) and what the app can go on to do with it |
| `…/share/Sharing.kt` | WhatsApp, share sheet, clipboard and printing |
| `…/ui/` | Compose screens: home, document, page viewer, editor, signing, text, statement, tools, Pro, settings |
| `app/src/test/` | PDF, Excel, statement, crop, storage, naming and data-finder tests, and Robolectric app flows (free and Pro) |
| `app/src/test/…/StoreScreenshots.kt` | Saves the Play Store screens with made-up documents (`-PscreenshotsDir=…`) |
| `tools/frame_listing.py` | Frames those screens into 1080×1920 listing images and the 1024×500 feature graphic |
| `docs/diseno.md` | The rules for how the app looks, speaks and charges; read it before adding a screen |
| `docs/play-store-es.md` | Spanish Play Store listing (Mexico, and a variant for the rest of Latin America), screenshots, data safety answers, free/Pro table |
| `docs/play-store-pt-BR.md`, `docs/play-store-en-US.md` | Listings for Brazil and the United States |
| `docs/publicar-en-play.md` | Step-by-step guide (Spanish) to publish on Google Play, including the subscription and the closed test |
| `docs/privacidad.md`, `docs/privacy-policy.md`, `docs/politica-de-privacidade.md` | Privacy policy in Spanish, English and Portuguese |
| `docs/privacidad.html` | The three of them on one page; rebuild it with `python3 tools/build_privacy.py` |
| `docs/play/` | Listing images for each market: eight phone screenshots and the feature graphic |

## Third-party

The [Archivo](https://github.com/Omnibus-Type/Archivo) typeface (`app/src/main/res/font/`) is under
the SIL Open Font License 1.1. Scanning and text recognition are Google ML Kit through Google Play
services; payments use the Google Play Billing Library.
