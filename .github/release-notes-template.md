---

## Which file should I download?

| File | Size | Pick it if… | Text recognition (OCR) |
|---|---|---|---|
| **[Usugami.apk](https://github.com/${GITHUB_REPOSITORY}/releases/download/${TAG}/Usugami.apk)** (recommended) | ${STANDARD_MB} MB | You're not sure, or you want Translate PDF. ARM phones (virtually all phones). | Runs through Google Play services. The first time you use it, Play services downloads the text-recognition model (one for English, French, Spanish, German, Portuguese, Indonesian and Italian, one for Hindi), which needs internet then. |
| [Usugami-lite.apk](https://github.com/${GITHUB_REPOSITORY}/releases/download/${TAG}/Usugami-lite.apk) | ${LITE_MB} MB | You don't need text recognition, and want the smallest app with no Google code at all. | None. |
| [Usugami-ocr.apk](https://github.com/${GITHUB_REPOSITORY}/releases/download/${TAG}/Usugami-ocr.apk) | ${OCR_MB} MB | Your phone has no Google Play services, or you want text recognition with no network use at all. ARM phones (virtually all phones). | Open source and built into the app (PaddleOCR's models, run by ncnn). Works without internet, ever. |

Usugami OCR is also on Google Play, under the name Usugami:
[Usugami on Google Play](https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami).
Google Play signs it with its own key, so it and Usugami.apk or Usugami-ocr.apk can't be installed
over each other: save any PDFs you need to Downloads, then uninstall the one you have before you
install the other. Usugami-lite.apk is an app of its own and installs next to it.

Translate PDF is in Usugami.apk only: Android's download manager fetches each language's pack from
Google once (about 40 MB), after Usugami asks, and then Usugami translates on your phone without
internet. Every other tool works offline in all three, except that text recognition in Usugami.apk
needs internet the first time (see the table). Usugami Lite and Usugami OCR have no internet
permission; Usugami.apk has it only for those downloads, and Usugami's own code opens no
connection. The pack downloads count as Usugami's in Android's data usage. While Translate PDF
works, Google's translation library writes the text it translates into the phone's system log, and
hands records of its use to Google Play services, which may send them to Google; see the
[privacy policy](https://github.com/${GITHUB_REPOSITORY}/blob/${TAG}/PRIVACY.md). In Usugami.apk,
text recognition and translating use Google's ML Kit, which runs on your phone but is closed
source; Usugami Lite and Usugami OCR contain no Google code. The rest of Usugami is
GPL-3.0-or-later. All three files are signed with the same key. Usugami.apk and Usugami-ocr.apk are
the same app: install one over the other to switch. Usugami.apk brings Translate PDF and the
internet permission; Usugami OCR keeps any language packs, but can't show or delete them, so delete
them under Language packs first if you don't want them. Usugami Lite is an app of its own (package
name `io.github.nath_goa.usugami.lite`) that installs next to them.

Had Usugami Lite 1.5.0? It was still the same app as Usugami, so Usugami-lite.apk now installs as a
new app, "Usugami Lite", next to it. Save any PDFs you need from the old one, then uninstall it (it
is called "Usugami"). In Obtainium, remove the old Usugami Lite and
[add it again](https://github.com/${GITHUB_REPOSITORY}#automatic-updates-with-obtainium).

Had Usugami Offline? It is now Usugami OCR: install Usugami-ocr.apk over it, and your files and
settings are kept. In Obtainium, change its APK filter to `^Usugami-ocr\.apk$`.

Needs Android 8.0 or newer. New to installing APKs? Follow the
[step-by-step guide](https://github.com/${GITHUB_REPOSITORY}#install).

## Verify your download (optional)

- Package name: `io.github.nath_goa.usugami` (Usugami and Usugami OCR) or
  `io.github.nath_goa.usugami.lite` (Usugami Lite)
- Signing certificate SHA-256: `${CERT_SHA256}`

On a phone with Android 9 or newer, paste the package name and the certificate into
[AppVerifier](https://github.com/soupslurpr/AppVerifier). On a computer:

```sh
sha256sum -c --ignore-missing SHA256SUMS.txt
apksigner verify --print-certs Usugami.apk
gh attestation verify Usugami.apk --repo ${GITHUB_REPOSITORY}
```

SHA256SUMS.txt:

```text
${SHA256SUMS}
```

The mapping zip file is only for developers: it holds the R8 mapping files that turn stack
traces in crash reports back into readable code. You don't need it to install Usugami.

Usugami-ocr.aab is Usugami OCR as an Android App Bundle, the file Usugami on Google Play is made
from. Phones can't install it: download one of the APKs above, or get Usugami on Google Play.
