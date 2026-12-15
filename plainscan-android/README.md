# PlainScan

An ad-free document scanner for Android. Scan a page, and it's saved and ready to share
in one tap. No ads, no account, no watermark, no subscription.

## What it does

- **Scan**: live edge detection, automatic capture, crop, straighten, colour or black-and-white
  filters, and removal of stains and fingers. This is Google's on-device ML Kit document
  scanner, which runs inside Google Play services.
- **Share in one tap**: a share button on every document in the list, a big **Share PDF**
  button inside each document, an optional "share right after scanning" setting, and a
  **Scan & share** home-screen shortcut (long-press the app icon).
- **Multi-page documents**: add pages, reorder, rotate and delete them, and pinch to zoom.
- **Searchable text**: reads the words in each scan on the phone, so you can search all
  documents by their content and copy or share the text.
- **Small, sharp PDFs**: pages go into the PDF exactly as scanned (no re-compression), sized to
  fit the scan, A4 or US Letter. Also share as pictures, save to the phone, or print.
- **Private by design**: the app has **no internet permission**, so it can't show ads or
  upload anything. Documents live in the app's private storage and are kept out of cloud
  backups, but they move with you to a new phone through device-to-device transfer.
- English and Spanish.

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
storeFile=/absolute/path/to/plainscan.jks
storePassword=…
keyAlias=…
keyPassword=…
```

## Code map

| Path | What's there |
| --- | --- |
| `app/src/main/kotlin/app/plainscan/pdf/` | Plain-Kotlin PDF writer that embeds JPEGs as-is |
| `…/data/DocumentStore.kt` | Documents on disk (`files/docs/<id>/meta.json` + page JPEGs) |
| `…/scan/DocumentScanner.kt` | Opens the ML Kit document scanner |
| `…/ocr/TextExtractor.kt` | On-device text recognition |
| `…/share/Sharing.kt` | Share sheet, clipboard and printing |
| `…/ui/` | Compose screens: library, document, page viewer, text, settings |
| `app/src/test/` | PDF tests, storage tests and Robolectric app-flow tests |
