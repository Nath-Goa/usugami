# Usugami

**Scan a document, sign a form or make a PDF small enough to email.** Usugami runs on your
Android phone. Your files stay there. No ads, tracking, account or uploads.

Make a PDF from photos, an ID card, Word, PowerPoint, Excel or EPUB. Read and annotate it,
reorder pages, merge files, redact private details or turn a PDF into images, text, an e-book
or a Word document.

*Usugami* (薄紙, oo-soo-GAH-mee) is Japanese for "thin paper": a light app for making light PDFs.
It was called PDFer before version 1.2.0.

[![Latest release](https://img.shields.io/github/v/release/Nath-Goa/usugami?label=latest&logo=github)](https://github.com/Nath-Goa/usugami/releases/latest)
[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](LICENSE)
[![CI](https://github.com/Nath-Goa/usugami/actions/workflows/ci.yml/badge.svg)](https://github.com/Nath-Goa/usugami/actions/workflows/ci.yml)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)

⭐ **Like Usugami?** Please star the repository, or rate it on
[Google Play](https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami). Both are
free and help other people find the app.

## Download

<a href="https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami"><img src="docs/badges/get-it-on-google-play.png" alt="Get it on Google Play" height="80"></a>
<a href="https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami.apk"><img src="docs/badges/get-it-on-github.png" alt="Get Usugami on GitHub" height="80"></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.nath_goa.usugami%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FNath-Goa%2Fusugami%22%2C%22author%22%3A%22Nath-Goa%22%2C%22name%22%3A%22Usugami%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EUsugami%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%226F%3A4F%3A23%3AAD%3AE0%3A3E%3A63%3A6A%3A7C%3AC3%3A68%3A16%3A89%3A44%3AD0%3ACC%3AFC%3A81%3A32%3AEF%3A34%3AC5%3A0B%3AC5%3AA4%3A6B%3A0C%3AA4%3ACB%3ABD%3AF4%3AED%5C%22%7D%22%7D"><img src="docs/badges/badge_obtainium.png" alt="Get it on Obtainium" height="80"></a>

**Usugami is on Google Play.** On your phone, tap **Get it on Google Play** and install it like any
other app; Google Play keeps it up to date. The Usugami there is the Usugami OCR edition: text
recognition built in, no Translate PDF. If you want Translate PDF, take **Usugami.apk** instead:
the two can't be installed over each other, so moving from one to the other later means
uninstalling first (see **Google Play** below).

Or tap **Get it on GitHub** to download **Usugami.apk** (about 19 MB), the main edition, then
follow the [install steps](#install). Usugami comes in three editions, compared below; if you're
not sure which APK to take, take this one.

Use Obtainium? Its badge adds Usugami.apk, the main edition, with automatic updates. On Android 8.0
or 8.1, [add it by hand](#automatic-updates-with-obtainium) instead.

### Which edition?

- **Usugami OCR** for searchable scans without a download when you scan. This is the edition
  on Google Play and in the project's F-Droid repository.
- **Usugami Lite** for the smallest download if you don't need text recognition or translation.
- **Usugami** for Translate PDF. Download a language pack once before translating offline.

With [Obtainium](#automatic-updates-with-obtainium), choose the APK for that edition so updates
keep the tools you picked. Google Play signs its copy separately. See **Google Play** below
before switching between it and an APK.

| | **Usugami** (recommended) | **Usugami Lite** | **Usugami OCR** |
|---|---|---|---|
| Download | **[Usugami.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami.apk)**, about 19 MB: the translation engine is inside | **[Usugami-lite.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-lite.apk)**, about 5.0 MB | **[Usugami-ocr.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-ocr.apk)**, about 16 MB: the recognition engine and models are inside |
| On Google Play | No | No | **Yes: [Usugami on Google Play](https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami) is this edition**, under the name Usugami |
| Downloads | [![Usugami downloads](https://img.shields.io/github/downloads/Nath-Goa/usugami/Usugami.apk?logo=github&label=all%20versions)](https://github.com/Nath-Goa/usugami/releases) | [![Usugami Lite downloads](https://img.shields.io/github/downloads/Nath-Goa/usugami/Usugami-lite.apk?logo=github&label=all%20versions)](https://github.com/Nath-Goa/usugami/releases) | [![Usugami OCR downloads](https://img.shields.io/github/downloads/Nath-Goa/usugami/Usugami-ocr.apk?logo=github&label=all%20versions)](https://github.com/Nath-Goa/usugami/releases) |
| The reader, images, Word, PowerPoint, Excel and EPUB to PDF, and every other PDF tool | Fully offline | Fully offline | Fully offline |
| [Translate PDF](#translate-pdf) | On your phone, with Google's ML Kit. Each language's pack (about 40 MB) downloads once; after that, translating needs no internet. | Not included | Not included |
| Text recognition (OCR) for searchable PDFs and scanned pages | Runs on your phone through Google Play services, which downloads Google's text-recognition model the first time you use it. | Not included | Open source and built into the app ([PaddleOCR](#how-usugami-ocr-reads-text) models). Works with no internet, forever. |
| Internet needed | Only to download a language pack for Translate PDF (once per language), and for text recognition the first time you use it (and the first time you use Hindi) | Never | Never |
| Internet permission | Yes, only so that Android's download manager can fetch Translate PDF's language packs. Usugami's own code opens no connection. | No | No |
| Needs Google Play services | For text recognition (Translate PDF has only been tried with them) | No | No |
| Google code inside | Google's ML Kit and Play services libraries, for text recognition and Translate PDF | None | None |
| Works on | Android 8.0 or newer, ARM phones (virtually all phones) | Android 8.0 or newer | Android 8.0 or newer, ARM phones (virtually all phones) |
| Pick it if | You're not sure, or you want Translate PDF | You don't need text recognition and want the smallest app, with no Google code at all | Your phone has no Google services (for example Huawei or a de-Googled phone), or you want text recognition with no network use at all, or you want Usugami from Google Play or F-Droid |

> [!NOTE]
> **About internet access:** no edition uploads your files or anything made from them. Usugami
> Lite and Usugami OCR have **no internet permission**. The main **Usugami.apk** has it for one
> reason: so that Android's download manager can fetch a language pack for Translate PDF from
> Google, once per language, after you say yes to the download. Usugami's own code opens no
> connection (see [Privacy](#privacy)). Usugami.apk also needs an internet connection for text
> recognition (OCR) the first time you use it: Google Play services downloads its recognition model
> (one model reads English, French, Spanish, German, Portuguese, Indonesian and Italian, and Hindi
> has a second one), and again if Play services has removed it since. Everything else works
> offline. If you want text recognition built in, with no download ever, get **[Usugami-ocr.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-ocr.apk)**
> instead, or Usugami from Google Play, which is that edition.
> If you don't need text recognition at all, **[Usugami-lite.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-lite.apk)**
> is the smallest. None of them has Translate PDF.

The three APKs are signed with the same key. Usugami.apk and Usugami-ocr.apk are the same app
(package name `io.github.nath_goa.usugami`), so you can switch between them at any time by
installing one over the other; your files and settings are kept. (Usugami from Google Play is
signed with another key and can't be switched this way: see **Google Play** below.) Usugami Lite is
an app of its own (`io.github.nath_goa.usugami.lite`, since version 1.5.1), so it installs next to
them. Every [release](https://github.com/Nath-Goa/usugami/releases) also has a `SHA256SUMS.txt`
file for [checking your download](#verify-your-download).

**Google Play:** [Usugami on Google Play](https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami)
is Usugami OCR, under the name Usugami (About, in the app, says Usugami OCR): text recognition
built in, no Translate PDF, no internet permission and no Google code. Each version there is made
from the `Usugami-ocr.aab` of a release here, and can come a little later, since Google reviews it
first. Google Play signs the app it delivers with its own key for Usugami, not with the key the
APKs here are signed with. So Usugami from Google Play and an APK from GitHub, F-Droid or Obtainium
can't be installed over each other, and neither can update the other: to move from one to the
other, save any PDFs you need to Downloads, uninstall the one you have, then install the other.
Uninstalling removes Usugami's settings, its Recent files list, any PDF you made but haven't saved
and, with Usugami.apk, Translate PDF's language packs; the PDFs you saved to Downloads or another
folder stay. Usugami Lite is an app of its own and installs next to either.

**F-Droid:** add Usugami's own F-Droid repository, easiest from **[nathank.me/usugami](https://nathank.me/usugami/)**
on your phone (one tap in F-Droid, Droid-ify or Neo Store), or by hand: address
`https://nathank.me/usugami/fdroid/repo`, fingerprint
`8D92FFB46DB5C052B334438D8E012974D3969A27EACFF4AEEE687B99A4760DA8`. It serves Usugami, which is
Usugami-ocr.apk (no Translate PDF, no internet permission and no Google code), and Usugami Lite:
exactly the APKs published here, signed with the same key, so you can switch between F-Droid,
GitHub and Obtainium without reinstalling. Installing Usugami.apk over F-Droid's Usugami makes it
the main edition, with Translate PDF and the internet permission. A listing in the main F-Droid
repository is planned; the builds are
[reproducible](https://f-droid.org/docs/Reproducible_Builds/) for that.

## What's new in 4.3.0

**Italian and Arabic.** Pick either on the first-launch screen, in Settings → Language, or on
Android 13 and newer in the phone's own language settings for Usugami. Every screen and message is
translated, Home's search knows the words Italian and Arabic speakers use for each tool, and the
store texts come in both, so Usugami now has nine languages. **Arabic screens read right to
left**: the screens turn round, and a PDF's pages, crop handles and pictures stay as they are.
Numbers are written 0-9 in Arabic too, so a file size or page count matches the page numbers drawn
next to it. Home's search finds an Arabic tool typed without vowel marks, with another form of the
hamza, with ه for ة, or as a noun without its article, and a page list typed with the digits an
Arabic or Hindi keyboard writes, or with an Arabic comma or semicolon, is read as the pages it
names.

**Text recognition in Italian**, accents included (à, è, é, ì, ò, ù): in Usugami with the same
download as English, French or German, in Usugami OCR built in, and it starts on the app's
language. The download sizes stay as they were. There is no text recognition in Arabic, because
neither Google's ML Kit nor the models inside Usugami OCR have an Arabic reader: a scanned page or
a photo of Arabic writing is not read, Arabic is not in the text language menu, and with the app in
Arabic text recognition starts on English. Text that a PDF already holds as real text is not
affected. Translate PDF needed no change: it already offered Arabic and Italian. The
[changelog](CHANGELOG.md) lists every change.

4.2.0, two days before, brought **web links in PDF to EPUB and PDF to Word** (a PDF's link to a web
page, an e-mail address or a phone number becomes a real link on the words it covers; links to
another place in the PDF and links on pages read with text recognition stay plain text, and
Usugami never opens a link itself), **Redact PDF: Black out the whole line** following the writing
under a box you drew yourself, top to bottom for text in columns, **Redact PDF numbering more kinds
of font again**, so the pages you keep give less away, and **damaged comments, stamps and form
fields** no longer costing a tool the whole PDF.

4.1.0, two days before, brought **two new tools: PDF to EPUB and PDF to Word**, in all three
editions, under Convert from PDF on Home. They make an e-book whose text fits any screen, or a Word
document (.docx) you can edit, of a PDF: its text in reading order, with headings, lists, tables,
bold and italic, the pictures the pages show, and a table of contents from its bookmarks or
headings. Drawings such as charts, colours and the exact fonts aren't carried over, and headers,
footers and page numbers repeated on the pages are left out; notes under the result say what was.
Usugami and Usugami OCR read scanned pages with text recognition; in Usugami Lite they go in as
pictures. See [PDF to EPUB](#pdf-to-epub), [PDF to Word](#pdf-to-word) and *What can't PDF to EPUB
and PDF to Word do?* under [Questions and troubleshooting](#questions-and-troubleshooting).

**Redact PDF leaves less behind.** A page with a box was already saved as a picture, so its text
was gone from the page. What the rest of the file still said of it goes too now:

- The fonts a redacted page shares with pages that stay forget the letters only that page used:
  their shapes, widths and names, in TrueType, CFF, Type 1 and Type 3 fonts. Before, a font could
  still list them, in LibreOffice PDFs in the order the text first used them.
- Pictures, emoji, gradients, films and sounds only redacted pages used are emptied, also in a
  list every page shares, as LibreOffice writes PDFs with a form or a signature.
- Form fields and comments of a redacted page leave nothing where a button or a link on another
  page still named them; fields no page shows lose what they hold.
- Layer names, the words in front of page numbers and the names of places links jump to are
  replaced by plain ones, tags and article threads are emptied, and the file gets a new ID.
- Find text also looks at what a page holds without showing it (a comment's author, a link's
  address or script, a hidden field or barcode value), follows an e-mail address or a number over
  the end of a line, and finds Arabic and Hebrew with or without their marks.
- The redacted PDF isn't named after a file name that holds what you searched for, and the words
  you type into Find text aren't offered to the keyboard for learning.
- Two new switches hide more than the boxes alone. **Black out the whole line** stretches every
  box along its line to both edges of the page, so the other words on its line are hidden too and
  the size of a box can't give the hidden words away. **Save every page as a picture** turns the
  pages without boxes into pictures too, so nothing of the PDF's fonts and text is left. Both are
  off again whenever Redact PDF starts for another PDF.

In a PDF from LibreOffice a font numbers its letters in the order the document first used them;
Redact PDF now numbers them again, so the pages you didn't box no longer tell that order, and they
look and copy out as before. Where it can't, it tells you. See **How does Redact PDF work?** under
[Questions and troubleshooting](#questions-and-troubleshooting) for that and the other limits.

Pages left out in **Reorganize PDF**, **Merge PDF** and **Split PDF** lose their fonts' letters
and their pictures the same way. Usugami also asks, at most once each time it is started and only
after you saved or shared a result, whether you would rate it; **Don't ask again** ends that.

Also fixed: a part of **Split PDF** keeps the PDF's layers, so what a hidden layer holds stays
hidden; **Translate PDF** reads text set in narrow columns, as in a newsletter, in whole
paragraphs; and after **Start over**, a new PDF in PDF to images or text or Page layout starts
with its own pages and name. The [changelog](CHANGELOG.md) lists every change.

4.0.3, eight days before, put **Usugami on Google Play:** [get it there](https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami).
The Usugami on Google Play is Usugami OCR. Google Play signs it with its own key, so it can't be
installed over an APK from here, or the other way round (see **Google Play** under
[Download](#download)). In Settings, **Donate** no longer has "Buy Me a Coffee" written
under it, since its page leads to GitHub Sponsors as well, and the privacy policy says which
figures and reports Google Play shows the developer when you install Usugami there.

4.0.2, two days before, fixed **Scan document**: after **Start over** on a scan's PDF, the images
you pick for the next one are cropped and given their filters again, like the first ones. Before,
they went onto the pages screen as they were, unless you went back to Home first.

4.0.1, the day before that: the optional **Usugami watermark** writes the word as the app's banners
do, in the logo's deep purple, with the app's logo to its right. The opacity slider fades both
together.

4.0.0, earlier that day, brought:

- **Translate PDF**, in Usugami.apk: a new tool under Convert from PDF that makes a copy of a PDF
  in another language, on your phone, with Google's ML Kit. Usugami works out the PDF's language
  from its text, and you choose the one to translate to, from 59. Each language's pack, about
  40 MB, downloads once, after Usugami asks; then translating needs no internet. Scanned pages are
  read with text recognition first. The new PDF shows each page as it was, with the translation written
  over the original text as real text you can search and copy. See [Translate PDF](#translate-pdf)
  for what it does and what it can't. Usugami Lite and Usugami OCR don't have it.
- **A new way to scan**, in all three editions. **Scan document** takes all the photos first: the
  **Photos** screen shows those taken so far, with **Take another** and **Done**. Then each one is
  cropped in the order taken, with **Next**, and one **Filters** screen gives the pages their
  looks: tap a page to give it its own, or turn on **Same filter for all pages**. **Save** puts
  them in Images to PDF.
- Settings → **Donate** now shows how to donate through
  [Buy Me a Coffee](https://buymeacoffee.com/usugami), in four steps. A button under the steps
  opens the steps for [GitHub Sponsors](https://github.com/sponsors/Nath-Goa).
- **Usugami.apk** is about 19 MB now (it was 5.1 MB), because the translation engine is inside,
  and it is for ARM phones (virtually all phones), like Usugami OCR. It has the internet permission,
  only so that Android's download manager can fetch Translate PDF's language packs; Usugami's own
  code still opens no connection, and your files never leave your phone. Usugami Lite and Usugami
  OCR still have no internet permission and no Google code.

3.0.1, a week before that: the About screen writes the app's name with its trademark sign: Usugami™
(Usugami™ Lite and Usugami™ OCR in those editions).

3.0.0, the day before that, brought **a new look.** Usugami now looks like the thin paper it is
named after: a pale lilac ground with lighter sheets on it and ink purple in place of red, in a
light and a dark theme. Every tool and feature is still there and works as before.

- **Home** shows its tools as rows on one sheet under each heading, with Scan document on top.
- **Every PDF tool** keeps its main button at the foot of the screen, and a page is shown as real
  white paper wherever one appears.
- **The result screen** says what was made in a large headline, with the file lying on its pages
  under a round seal.
- **The reader's page count** gives every page showing: "1-3 of 3" with three whole pages on the
  screen.
- **A new app icon:** a deep-purple disc, like a moon, partly covered by a tilted sheet of thin
  paper.

2.0.1, four days before that: Settings → **Donate** shows how to donate through
[GitHub Sponsors](https://github.com/sponsors/Nath-Goa), in four steps.

2.0.0, the day before that, was the biggest update yet:

- **Read and annotate:** Usugami is now in Android's "Open with" list for PDF, Word, Excel,
  PowerPoint and EPUB files, and opens them in its own reader: pages in one scroll, pinch or
  double-tap to zoom, go to a page, find text, select and copy text, share and print.
  **Annotate**, in the reader, does everything Edit PDF did (text, drawings, highlights, shapes and
  pictures) and saves what you add as a new PDF.
- **PDF to images or text:** save pages as JPG or PNG pictures, or get a PDF's text as a .txt file
  with a Copy button. Usugami and Usugami OCR read scanned pages with text recognition.
- **Page layout:** crop pages, or put 2, 4, 6 or 9 pages on each sheet.
- **Document info:** see, change or remove a PDF's title, author, subject and keywords, or remove
  all of its info.
- **Black and white** in Compress PDF turns every colour into a shade of gray, while text stays
  sharp, selectable text.
- **ID card scan:** both sides of a card on one page, at the card's real size.
- **Reorganize PDF** turns and removes several pages at once, and takes over from Rotate PDF and
  Delete pages.
- **Documents to PDF:** one tile for Word, PowerPoint, Excel and EPUB files, which opens the right
  converter.
- **Print** any PDF from the result screen, Recent files or the reader, through Android's own print
  screen.
- **App shortcuts:** long-press Usugami's icon for Scan document, Images to PDF, Merge PDF and
  Compress PDF.
- **Redact PDF** finds Chinese, Japanese and Korean text as it is written, also down the page, and
  says which pages it couldn't read.
- **German, Brazilian Portuguese and Indonesian**, for the app and for text recognition.
- **Donate:** Settings has a Donate link.
- Still no permissions, and nothing leaves your phone. The tables that read Chinese, Japanese and
  Korean fonts add about 1.2 MB to each app.

1.6.0 to 1.6.5, before it: Scan document at the top of Home with seven page looks, Excel to PDF,
Recent files, HEIC, AVIF, WebP, BMP and GIF images, the optional Usugami watermark, footnotes and
endnotes in Word to PDF, a steadier crop step, and many fixes.

1.5.0 to 1.5.3: three editions (Usugami, Usugami Lite and Usugami OCR), camera scans, batch mode,
sharing files straight to Usugami, safer redaction, Usugami's own
[F-Droid repository](https://nathank.me/usugami/), and well over 100 fixes.

[Full changelog](CHANGELOG.md)

## Screenshots

<p>
  <img src="docs/screenshots/home.png" width="200" alt="Usugami home screen with search and its tools in sections">
  <img src="docs/screenshots/editor.png" width="200" alt="Arranging images before making a PDF">
  <img src="docs/screenshots/convert.png" width="200" alt="Options for creating the PDF">
  <img src="docs/screenshots/tools.png" width="200" alt="One of the PDF tools">
</p>

## Install

**From Google Play:** open [Usugami on Google Play](https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami)
on your phone and tap **Install**. That is all: Google Play installs Usugami OCR and keeps it up to
date, and you don't need the steps below.

**From an APK file:** for Usugami (the main edition, with Translate PDF) or Usugami Lite, or if you
don't use Google Play, you install the APK file yourself. It takes about a minute and works on
Android 8.0 or newer; Usugami.apk and Usugami-ocr.apk need an ARM phone (virtually all phones are).
Menu names differ a little between phones. If Usugami from Google Play is on your phone, uninstall
it before you install Usugami.apk or Usugami-ocr.apk (see **Google Play** under
[Download](#download)); Usugami Lite installs next to it.

1. **Download.** On your phone, open this page and tap **[Usugami.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami.apk)**
   (or **[Usugami-lite.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-lite.apk)** or **[Usugami-ocr.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-ocr.apk)**).
   Your browser may warn that *this type of file can harm your device*. That's a general warning
   for all APK files; tap **Download anyway**.
2. **Open the file.** When the download finishes, tap **Open**. If you missed it, open the
   **Files** app (or **My Files** on Samsung), go to **Downloads** and tap the APK.
3. **Allow installing.** The first time, Android says something like *For your security, your
   phone currently isn't allowed to install unknown apps from this source*. Tap **Settings**,
   turn on **Allow from this source**, then go back. This permission is per app: it only lets the
   app you used (for example Chrome or Files) install apps.
4. **Install.** Tap **Install**.
5. **Google Play Protect.** Play Protect may say it hasn't seen this app before, or that it
   doesn't recognize the developer, and offer to **Scan app**. Scanning is safe: it sends details
   about the app to Google and then lets you install. If Play Protect ever says Usugami is
   *harmful*, don't install it; please [open an issue](https://github.com/Nath-Goa/usugami/issues)
   instead.
6. **Optional:** turn **Allow from this source** off again for that app.

Once it's installed, Usugami is also in other apps' **Share** menu: share images, PDFs, Word,
PowerPoint, Excel or EPUB files to it from Files, Photos, a mail app or a chat, and they open in the
right tool (see *Share to Usugami* under [Features](#features)). It is in their **Open with** list
too, for PDF, Word, Excel, PowerPoint and EPUB files, which open in its reader.

<details>
<summary><b>Where is "Install unknown apps"? (Samsung and other phones)</b></summary>

If you skipped step 3 or want to change it later:

- **Samsung:** Settings → Apps → ⋮ (top right) → Special access → Install unknown apps → pick your
  browser or My Files → Allow from this source.
- **Pixel and most other phones:** Settings → Apps → Special app access → Install unknown apps →
  pick the app → Allow from this source.
- Or search for "unknown apps" in the Settings app.

</details>

**Updating:** Google Play updates the Usugami it installed. If you installed an APK, update it
yourself: download the new APK and install it over the old one, the same way. Your files and
settings are kept. To get an APK's updates automatically, use
[Obtainium](#automatic-updates-with-obtainium).

**Switching editions:** if your Usugami came from GitHub, F-Droid or Obtainium, install Usugami.apk
over Usugami OCR, or Usugami-ocr.apk over Usugami. No need to uninstall first. Usugami.apk brings
Translate PDF and the internet permission. Usugami OCR keeps any language packs Translate PDF
downloaded, but can't show or delete them: delete them under Language packs first if you don't want
them. If your Usugami came from Google Play, it can't be switched this way, because Google Play
signs it with its own key: to get Usugami.apk (for Translate PDF, say), save any PDFs you need to
Downloads, uninstall Usugami, then install the APK (see **Google Play** under
[Download](#download)). Usugami Lite is a separate app: install it next to the others, and
uninstall the one you no longer want (save any PDFs you need to Downloads first).

**Had Usugami Lite 1.5.0?** It was still the same app as Usugami. Since 1.5.1, Usugami Lite has a
package name of its own, so **[Usugami-lite.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-lite.apk)**
installs as a new app, "Usugami Lite", next to your old one, which is called "Usugami". Save any
PDFs you need from the old one, then uninstall it. If Obtainium updates it, remove it there and
[add Usugami Lite](#automatic-updates-with-obtainium) again: the old entry can't update to the new app.

**Had Usugami Offline?** Since version 1.5.0 it is Usugami OCR, with open-source text recognition
built in instead of Google's, and there is no Usugami-offline.apk any more. Install
**[Usugami-ocr.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-ocr.apk)**
over it: your files and settings are kept. If Obtainium updates it, change the app's APK filter
there to `^Usugami-ocr\.apk$`, or remove it from Obtainium and
[add Usugami OCR](#automatic-updates-with-obtainium) again; until then Obtainium finds no update.

**Had PDFer 1.0 or 1.1?** That was Usugami's old name. Those were private test builds with a
different package name, so Usugami installs as a separate app. Install Usugami, then uninstall the
old "PDFer".

## Features

**Scan document**

- The large card at the top of Home. **Take photo** opens your phone's own camera app; **Upload
  images** picks one or more images from your gallery. Usugami still asks for no permissions: the
  camera app saves just that photo for Usugami.
- A scan goes in three steps. **Photos** (after Take photo): all the photos first. After each one,
  Usugami shows the photos taken so far, numbered in the order taken, each with a button that
  removes it. **Take another** opens the camera again; **Done** goes on to cropping. Leaving with
  photos taken asks first whether to discard them.
- **Crop page:** each photo, or each uploaded image, in turn ("Page 2 of 5" under the title), with
  **Next** on every one (see *Crop and straighten* below). Back goes to the image before, with the
  corners it was given. From the first photo it goes back to the photos; from the first uploaded
  image it goes on to Filters with the images left whole, as Stop cropping does. **Discard photo**
  (the bin at the top) takes a photo out of the scan; for uploaded images, **Stop cropping** (the ✕
  at the top) leaves the rest whole and goes on to Filters.
- **Filters:** one screen for the whole scan. The page chosen is shown large, in its look, with the
  scan's pages in a row under it, then the looks, **Brightness** and **Contrast** (see *A look for
  each page* below). Every page starts on Enhanced. Tap a page in the row to give it a look of its
  own, or turn on **Same filter for all pages** to give every page of the scan the chosen page's
  look, brightness and contrast, and whatever you choose after; turning it off changes nothing. A
  scan of one page has no row and no switch. Back goes to the last page's crop screen.
- **Save** puts the scan's pages in Images to PDF, after any pages already there, where you reorder
  them and make the PDF as usual. After **Start over** on that PDF, Images to PDF is empty and
  still the scan's: the images you pick there with Photos or Files are cropped and given their
  filters the same way, until you go back to Home.
- If Android stops Usugami in the background during a scan, the scan comes back where it was: the
  photos (also one taken while Usugami was stopped), the page being cropped with its corners, the
  looks and the page chosen. Uploaded images that were still being added don't come back: Usugami
  says so, and you add the missing ones again.
- **ID card: both sides on one page**, the quieter button under Take photo and Upload images: take a
  photo of the card's front with the camera app or choose one image, crop it and give it a look
  (it starts on Original), then the same for the back, which starts with the front's look. **No
  back side** keeps a card with one side, and its page has **Add back side** to add the back later.
  Leaving a side's crop screen asks for that side again; Cancel on the front's screen goes back
  without adding anything.
- Both sides go on one page of the PDF, the front above the back, at the card's real size (85.6 mm
  wide; a passport page at its own, 125 mm), centred on the page size and margin chosen, and kept
  sharp enough for small print. In Images to PDF the card is one tile showing the sheet as it will
  print: it moves as one page, its crop button crops either side again, and its remove button
  removes the whole card. With text recognition on, the text of both sides can be searched and
  copied. Made one PDF per image, a card is one PDF, named after its front.

**Images to PDF**

- Add JPG, PNG, HEIC, AVIF, WebP, BMP and GIF images from **Photos** (the system photo picker),
  **Files**, or by **sharing** them to Usugami from another app. HEIC needs Android 9 or newer, and
  AVIF Android 12 or newer; an animated GIF gives its first frame. A photo from Photos, which hides
  its file name, is named Photo_ and the date and time it was taken.
- **Take photo** scans more pages with your phone's own camera app, as Scan document does: the
  photos, then each one cropped, then Filters. Save adds them after the pages already there.
- **Crop and straighten** each page of a scan, or any page later with its crop button (which opens
  Crop page, then Filters): drag its four corners onto the page's corners, or a side by the handle
  in its middle (a magnifier shows what's under your finger, and buttons move a corner or side a
  step at a time), and the page comes out straight, as if scanned. **Rotate left** and **Rotate
  right** turn it a quarter at a time. Usugami looks for the page by itself, as document scanners
  do: by how it stands out from the table, and by its edges and colours, so it can find even a white
  page on a white or light desk, a page on a brighter table or a pale coloured desk, or one held in
  a hand. **Reset** goes back to the page it found, **Whole image** keeps the whole picture, and the
  picture as added is kept, so a page can be cropped again from scratch.
- A **look** for each page, chosen on **Filters**, which shows the page large, as it will be in the
  PDF, and each look on the page itself: **Original**; **Lighten** (brighter, shadows softened, the
  colours kept close to the photo's); **Enhanced** (the paper made white, the lamp's colour and
  shadows taken out, the print darker); **Super enhanced** (whiter paper, darker and sharper print,
  richer colours); **Grayscale**; **Black & white**, which keeps print crisp and turns the paper
  white, in a shadow too; and **Ink saver**, black and white that leaves large dark areas hollow, to
  save ink or toner. **Brightness** and **Contrast** sliders change any look.
- Every page of a scan starts on Enhanced, and **Same filter for all pages** gives every page of
  the scan one look. A page cropped again opens on its own look; there, **Apply to all pages**
  gives every page in Images to PDF its look, brightness and contrast, and each page keeps its own
  turn.
- Black-and-white and Ink saver pages are stored one bit a pixel (CCITT Group 4, as scanners store
  pages), so a page of print takes about 10 KB instead of the 50 to 350 KB of a photo; grayscale
  pages are stored in grey.
- Live page previews. Long-press and drag to **reorder**; **rotate**, **remove**, or **sort** by
  name or reverse the order.
- Page size **Fit** (same as the image), **A4**, **US Letter**, **US Legal**, **A3** or **A5**;
  orientation Auto, Portrait or Landscape; no margin, a small one or a big one.
- Make **one PDF** with every image, or **one PDF per image**.
- **Compress pictures** starts on at **Recommended** (150 dpi). Choose **Less** (200 dpi)
  or **Extreme** (100 dpi) to change how much detail is kept. Each picture is sized for its
  space on the page and saved as JPEG if that helps. Black-and-white pages use one bit per pixel.
- Switch it off to keep the original resolution in images, scans and both sides of an ID card.
  Usugami embeds suitable JPEGs without re-encoding, straightens crops from their original
  corners and saves changed pixels losslessly. The PDF can be much larger. If Android has
  cleared the original, add it again or turn compression back on. The switch and level are
  remembered together.
- Phone photos come out the **right way up** (EXIF orientation).
- **Private by default:** location (GPS), camera details and other hidden metadata, and the video
  part of "motion photos", are removed from the images.
- Optional **searchable PDF** with text recognition (OCR) in **English**, **French**,
  **Spanish**, **Hindi**, **German**, **Portuguese**, **Indonesian** or **Italian**, chosen from a
  menu. Hindi mode also keeps any English text. Text is read from your
  original images (cropped pages as cropped, in colour whatever their look), not the compressed
  copies, so small print is found even at Extreme. (In Usugami and Usugami OCR; Usugami Lite has
  no text recognition.)

**Documents to PDF**

- One tile on Home for Word (.docx), PowerPoint (.pptx), Excel (.xlsx) and EPUB (.epub) files. It
  opens the file picker with all four kinds at once; pick one file or several, and Usugami opens the
  right converter (below) by itself. Picked together, files of several kinds: the kind most of them
  are is converted, and the others are named as left out, as are files Usugami can't convert. A file
  whose type the phone doesn't know is recognised by its content.
- Opened in the reader (see *Read and annotate*), these files show as Usugami lays them out, with
  **Save as PDF** one tap away.
- **Compress pictures** starts on at **Recommended**. Choose **Less** or **Extreme**, or turn
  it off to keep full-resolution pictures. Documents share this setting, including **Save as PDF**
  in the reader, separately from images and scans.
- With compression off, a suitable JPEG goes into the PDF without another JPEG pass. Other
  supported pictures are stored losslessly, including transparency. This can make the PDF much
  larger. **A crop in a document hides the edges, but the whole picture can still be extracted.**
  Remove private areas from the original picture before putting it in a document.
- With compression off, the first picture of a strip-based TIFF is supported for 8-bit grey
  and RGB images (raw, LZW, Deflate or PackBits) and single-strip fax images. Other TIFF layouts
  can be missing from the PDF. HEIC and AVIF support depends on the phone.

**Word to PDF**

- Turns **.docx** documents into PDFs on your phone. Nothing is uploaded. Pick them with Documents
  to PDF, or share them to Usugami from another app.
- Keeps the page size and margins, headings and other styles, bold, italic, underlined, colored and
  highlighted text, bulleted and numbered lists, tables (split across pages, with their header row
  repeated), pictures, page breaks, landscape pages, and headers and footers with page numbers.
- **Footnotes** at the foot of their page, going on to the next page when they don't fit, and
  **endnotes** at the end of the document or of each section, numbered as the document says.
- The text stays real text, so you can search and select it in the PDF.
- Only the letters used from your phone's fonts go into the PDF, whatever the picture setting.
- **Several at once:** pick several documents, or add more later, for one PDF of each, each named
  as you like.

**PowerPoint to PDF**

- Turns **.pptx** presentations into PDFs: one page per slide, in order, the size of the slides.
  Hidden slides are left out. Pick them with Documents to PDF, or share them to Usugami from
  another app.
- Keeps backgrounds, text and bullets in the presentation's own styles, shapes, pictures and tables.
  Text too long for its box is shrunk to fit, as PowerPoint does.
- Only the letters used from your phone's fonts go into the PDF, whatever the picture setting.
- Some things are simplified: see *What converts from Word and PowerPoint?* under
  [Questions and troubleshooting](#questions-and-troubleshooting).
- **Several at once:** pick several presentations for one PDF of each, each named as you like.

**Excel to PDF**

- Turns **.xlsx** workbooks into PDFs on your phone, each visible sheet on pages as Excel prints it.
  Pick them with Documents to PDF, or share them to Usugami from another app.
- Follows each sheet's print setup: its print area (or everything from A1), title rows and columns
  repeated on every page, page breaks, paper size, orientation, margins, scale and Fit to. Pages
  are numbered through the whole workbook, and pages with nothing on them are left out.
- Cells show their numbers, currencies, percentages, fractions, dates and times as Excel shows
  them, red negatives included, with their fonts, colors, fills, borders, alignment, wrapped and
  merged cells, column widths and row heights. Pictures, headers and footers come along; hidden
  sheets, rows and columns are left out.
- **Page size** and **Orientation** stay as each sheet was set to print (US Letter when a sheet
  names no paper), or choose one for every sheet. **Fit columns to page width** (on at first)
  shrinks a wide sheet so its columns fit across the page, but never below half size; a sheet set
  to fit its own way keeps that. **Gridlines** (off at first, as in Excel) adds light gray lines on
  the sheets that show them on screen; a sheet set to print its gridlines always gets them.
- The text stays real text, so you can search and select it in the PDF.
- Some things are left out or simplified: see *What converts from an Excel workbook?* under
  [Questions and troubleshooting](#questions-and-troubleshooting).
- **Several at once:** pick several workbooks for one PDF of each, each named as you like.

**EPUB to PDF**

- Turns **.epub** e-books into PDFs on your phone, on **A5** pages (about the size of a paperback)
  or **A4** for printing. Pick them with Documents to PDF, or share them to Usugami from another
  app.
- The cover comes first, then the chapters in the book's reading order, each on a new page.
- Keeps headings, paragraphs, bold, italic and underlined text, lists, quotes, simple tables and
  pictures, and the simple parts of the book's style: alignment, indents, spacing, font sizes and
  page breaks.
- The table of contents becomes the PDF's **bookmarks**, and the book's title and author go into
  the PDF.
- Only the letters used from your phone's fonts go into the PDF, whatever the picture setting.
- Books with DRM (copy protection) can't be converted: see *What converts from an EPUB e-book?*
  under [Questions and troubleshooting](#questions-and-troubleshooting).
- **Several at once:** pick several books for one PDF of each, all on the page size you choose, each
  named as you like.

**Read and annotate**

- **Open with Usugami:** Usugami is in Android's "Open with" list, once, for PDF, Word (.docx),
  Excel (.xlsx), PowerPoint (.pptx) and EPUB files, also when the app that has them gives them no
  telling type but their name ends that way (in small letters or capitals, such as .pdf or .PDF).
  What a file is is told by its content, so a PDF called scan.bin still opens. Inside Usugami, open
  one with **Read and annotate** on Home, tap a PDF in **Recent files**, or choose Read and annotate
  in Choose a tool for a PDF shared to Usugami.
- The pages show one under another in one scroll, at the screen's width, in their own colours (white
  in the dark theme too), turned and cropped as viewers show them, with comments and filled-in form
  fields drawn. "3 of 12" at the bottom says where you are; when several pages show, as zoomed out,
  it gives them all ("1-3 of 12"), counting each page at least half on the screen (or, zoomed in,
  filling at least half of it). Tap it to go to a page. A password-protected PDF asks for its
  password once.
- **Zoom:** pinch with two fingers, from half size to five times, or double-tap to zoom in on a spot
  and again to go back. Zoomed in, one finger moves the page any way, and once it stops the part on
  the screen is drawn again sharp, so small print can be read at any zoom.
- **Find text** (the magnifier) searches from the page showing and marks every match in yellow, the
  current one in orange ("3 of 17"), with arrows to go round them. It ignores capitals and accents,
  finds phrases across line breaks, reads Hebrew and Arabic the right way, and finds Chinese,
  Japanese and Korean as written, also down the page. A long PDF is searched a few pages at a time,
  with matches showing as they are found; Usugami says when it kept only the first 2,000 matches,
  and how many pages had text it couldn't read.
- **Select and copy text:** long-press a word (the phone ticks), drag the round handles over lines
  and on to other pages (held near the top or bottom of the screen, the pages scroll under them),
  and tap **Copy**. Words keep their spaces (none between Chinese or Japanese characters), each
  line its own line, right-to-left text its reading order, and ligatures come out as plain letters.
  Up to 200,000 characters go in one copy. A page with no text, such as a scan, says so when
  long-pressed: PDF to images or text can read it with text recognition (not in Usugami Lite).
- **More** has **Share**, **Print**, **Tools** (Choose a tool, with this PDF), **Go to page** and
  **Open with another app**. Share and Open with another app hand over the file as it was opened,
  under its own name and with its password if it has one.
- **Word, Excel, PowerPoint and EPUB files** show as Usugami lays them out as a PDF, under their own
  name, with a note that they may look different in the app that made them, and **Save as PDF** one
  tap away.
- **Annotate**, at the top of the reader, opens on the page you're reading. It adds **text**,
  **drawings** with your finger, **highlights**, **shapes** (rectangles, filled or not, ellipses,
  lines and arrows) and **pictures** from your phone on top of any page. **Back to reading** shows
  what you added on the pages.
- Each addition goes in the middle of the page, ready to drag into place, resize with its handles or
  the size slider, or move a step at a time with arrow buttons. Six colors, and a thickness for
  lines.
- Tap something you added to change or delete it. **Undo** and **Redo** take back or redo one
  change at a time.
- Everything lands exactly where the screen shows it, also on pages turned sideways or cropped.
  Text stays real, searchable text in any language your phone has fonts for, Hindi included;
  drawings and shapes stay sharp at any zoom; photos are compressed. Pages you don't change are left
  exactly as they were.
- Annotate adds to the page; it doesn't change the text already there. A filled box only hides
  what's under it: see *Can Annotate change or remove the text already in a PDF?* under
  [Questions and troubleshooting](#questions-and-troubleshooting).
- Once something is added, **Save PDF** shows at the bottom. It makes a new PDF (such as
  Report_annotated.pdf) and shows the result screen, with Share, Save and Print for it; the file you
  opened is never changed. Until then, More has no Share, Print or Open with another app, which
  would hand over the file without your additions, and a Word, Excel, PowerPoint or EPUB file's
  Save as PDF is hidden.
- **Back** returns to the app that opened the file, or to Home. A file opened while you have
  something unsaved asks first.
- Files you open are copied into Usugami first, which takes a moment, and that much free storage,
  for a very large one (and once more when you share it or open it in another app). They are never
  changed and aren't added to Recent files. Links, bookmarks and form fields don't work in the
  reader, and Find text and selecting read the PDF's own text, so a scan needs PDF to images or
  text.

**Split PDF**

- Pick pages by tapping previews or typing numbers like `1,3,5-8`.
- Enter separate ranges like `1-3;5;7-9`, split into chunks of a fixed size, or make one PDF per
  page.
- Combine the selection into one PDF, or save each part as its own file.
- Each PDF is named by the pages it holds: from Report.pdf, Report_p3.pdf for page 3 and
  Report_p3-5.pdf for pages 3 to 5. A name of your own takes Report's place (Chosen_p1.pdf, and so
  on), and a single PDF given a name of your own keeps just that name. Their ZIP file is
  Report_split.zip, or named as you typed (Chosen.zip).

**Merge PDF**

- Add PDFs and put them in order, or sort them by name.
- Switch to page mode to reorder, rotate and remove individual pages before merging.

**Reorganize PDF**

- See a PDF's pages in a grid. Tap pages to select them, type them like `2,5-7`, or use
  **Select all**.
- Turn the selected pages left or right and watch them turn, or remove them; Usugami shows how
  many are selected ("Selected: 3 of 12"). A PDF keeps at least one page.
- With one page selected, move it earlier or later with the buttons; or long-press any page and
  drag it.
- **Add pages** after the last selected page (or at the end): the pages of another PDF, which you
  can then arrange like the rest, or a blank page the size of the page before it.
- **Undo** takes back one change at a time.
- Pages you only turn look and copy out exactly as before: only the way each is shown changes,
  not its text, images or quality.
- Removed pages are really gone: their text, pictures, form fields and bookmarks aren't left
  hidden in the file. (This is also true of the pages you remove in Merge PDF.)
- The bookmarks, links and form fields of the pages you keep stay as they were.
- This is also where to rotate pages or delete them: searching Home for "rotate", "turn",
  "delete" or "remove" finds Reorganize PDF.

**Page layout**

- Two modes at the top: **Crop** and **Pages per sheet**.
- **Crop:** drag the sides or corners of a box on a preview of a page, or move them a step at a time
  with buttons (**Whole page** starts again). The box is used on all pages or on the ones you type,
  like `2,5-7`, and takes the same share of each page, so pages of different sizes, and pages turned
  sideways, are cropped alike.
- Cropping only hides what is outside the box: it stays in the file, and bookmarks, links and form
  fields stay as they were. To remove something for good, use Redact PDF.
- **Pages per sheet:** 2, 4, 6 or 9 pages on each A4 or US Letter sheet (US Letter first when the
  PDF's first page is), across then down, with an optional thin border. Usugami turns the sheet
  whichever way the pages come out bigger and shows the first sheet, and how many sheets there will
  be, as you choose.
- The pages are placed on the sheets as they are, not as pictures: text stays sharp and can be
  selected and searched. Comments and filled-in form fields are drawn as they look; links, bookmarks
  and fillable fields don't work on the sheets.
- The new PDF is named like Report_layout.pdf.

**Compress PDF**

- Choose **Less**, **Recommended** or **Extreme**, or set a **Target size**. Pick 1, 2, 5 or
  10 MB, or type your own limit in MB, down to 0.001 MB. An upload limit of 1 MB means fewer
  than 1,000,000 bytes. A PDF that already fits keeps its pictures as they are.
- To reach a size, Usugami tries a range of picture settings, each time from the original.
  It stops at the first copy under the limit. If none fits, you get the smallest copy it found,
  with a note on that PDF. The size check includes a watermark you turn on after compression.
- Text stays selectable and drawings stay sharp; only images are reduced.
- Never makes a PDF bigger: if compressing can't save space, you keep the original. (Except
  for password-protected PDFs, which are always saved again without the password, and with **Black
  and white** on, which gives you the gray PDF whenever the PDF had color.)
- **Black and white**, a switch under the levels (off each time you open the tool), turns every
  colour into a shade of gray, at any level, and for all the PDFs when you compress several. Text
  stays real, sharp, selectable text and drawings stay drawings; pages are never turned into
  pictures. Pictures, gradients, patterns, form fields and comments turn gray too, and a photo
  Compress PDF shrinks comes out as a smaller gray JPEG. If part of a PDF can't be turned gray (a
  rare kind of gradient or picture), Usugami says so, that part stays in colour, and the PDF's card
  names the pages ("Page 3 is still partly in color").
- **Many PDFs at once:** pick several, then add more or remove one at any time. Set the level or size
  for all of them in one go, or give a PDF a limit of its own, and name each new PDF as you like.
  They're compressed one after another; if one can't be read, Usugami names it and still makes the
  others.
- Each new PDF says how much smaller it got, or that its original was kept, and has its own
  **Open**, **Share** and **Save** buttons. **Save to Downloads** and **Save to folder…** save
  them all, each as its own file.

**Flatten PDF**

- Makes filled-in form fields, comments, highlights, drawings and stamps part of the page, so
  nothing can be changed or filled in any more, and every PDF viewer shows them the same way.
- A field whose text the form's own font can't show (Hindi typed into a form made for English,
  say) and that no app has drawn yet stays a field instead of losing its text, and Usugami tells you.
- Links keep working.
- If a PDF has nothing to flatten, Usugami tells you instead of saving a copy.
- **Many PDFs at once:** each is flattened into a PDF of its own, named as you like. One with
  nothing to flatten is left out, and Usugami names it.

**Add page numbers**

- At the top or bottom, on the left, in the center or on the right; small, medium or large.
- The numbers, and their distance from the edges, grow and shrink with the page as it is shown,
  turned and cropped, so they stay small on a small label and can be seen on a poster.
- Skip pages, such as a cover (`1`) or `1-2,5`. Each page keeps its own number, so after a skipped
  cover the next page is numbered 2.
- Numbers go where you see the bottom (or top) of the page, even on pages turned sideways.
- **Many PDFs at once:** each is numbered the same way, into a PDF of its own named as you like.
  Pages to skip are skipped in each PDF that has them; a PDF with every page skipped is left out,
  and Usugami says so.

**Add watermark**

- Write any text, such as DRAFT or CONFIDENTIAL, large and diagonally across every page.
- Gray, black, red, blue or green; translucent, semi-opaque or opaque. A preview shows the first
  page with the watermark.
- Works in any language your phone has fonts for, accents and Hindi included. The watermark is
  real text, not a picture.
- **Many PDFs at once:** the same watermark goes on each (the preview shows the first), each into a
  PDF of its own named as you like.

**Fill PDF form**

- Open a standard PDF form (AcroForm) and tap a highlighted text field or check box. The same
  fields are listed below the page. A dot marks each page with fields you can fill in.
- Save a copy with the fields still editable. You can sign it with Sign PDF or use Flatten PDF
  to make the answers part of the page. A change invalidates digital signatures in the copy.
- If the form's font lacks a character you type, Usugami draws the answer with a font from
  your phone and keeps the text in the field.
- XFA forms aren't supported. Password fields, read-only fields, choice lists and radio buttons
  are left alone. For a scan or a PDF without fields, use Read and annotate to add text.

**Sign PDF**

- Draw your signature with a finger, in black or blue ink.
- Pick the page, then drag the signature into place on a preview of it and choose its size. Arrow
  buttons move it a step at a time, too.
- It goes on the page as a sharp picture with a see-through background, exactly where the preview
  shows it, also on pages turned sideways or cropped.
- Usugami keeps your signature only while it is open, so you can sign another PDF without drawing
  it again. It isn't saved anywhere else.
- It's a picture of your handwritten signature, not a certified digital signature.

**Redact PDF**

- Black out names, numbers or anything else for good. Drag on a page to draw a box over it, or type
  a word or phrase in **Find text** to box it on every page (capitals and accents don't matter;
  Chinese, Japanese and Korean are found across line ends and in writing down the page, with a box
  down each column).
- When Find text can't read some of the text, a notice under it names the pages, so you can look
  through them yourself and draw boxes where needed.
- Check the boxes before saving: they're see-through on the screen, and solid black in the PDF.
  Tap a box to move, resize or delete it, also with buttons, or add one with **Add box**.
- **True removal, not a black box on top:** each page with a box is saved as a picture of itself
  with the boxes painted in, so what was under them is no longer in the file at all. Pages without
  boxes look and copy out exactly as before, unless they keep part of what a box hides out of sight
  or you turn on **Save every page as a picture**.
- **Black out the whole line** stretches every box along its line to the edges of the page, so the
  length of a box can't give the hidden words away (not in a scan of writing in columns, where
  Usugami can't tell which way it runs). It stays as thick as you drew it, so a box lower than its
  line leaves the part of the line above or below it readable. **Save every page as a picture**
  turns the pages without boxes into pictures too (their text can't be selected then, and the file
  is bigger).
- Also removes what could give the hidden text away elsewhere in the file: the title, author and
  other document details, bookmarks, accessibility tags, attached files, scripts the PDF runs by
  itself, the comments and form fields of the redacted pages, the names of layers and of the
  places links jump to, and the words in front of page numbers (a page numbered "Smith-3" is
  numbered 3). The saved PDF also gets a new file ID, so it can't be matched to the original by
  it, and it isn't named after the original when that name holds what you searched for.
- Find text follows an e-mail address, a web address or a number that runs on over the end of a
  line, and reads Arabic and Hebrew with or without their vowel marks. It also looks where a page
  doesn't show: in comments, link addresses and scripts, and form field values.
- Redacted pages are pictures at 200 dpi, sharp enough for small print, so their text can't be
  selected or searched any more. See *How does Redact PDF work?* under
  [Questions and troubleshooting](#questions-and-troubleshooting).

**Document info**

- See a PDF's title, author, subject and keywords, when it was created and last changed (in your
  phone's time zone), the apps that made it, its pages, PDF version and file size.
- Change or empty the title, author, subject or keywords, in any language. **Save PDF**, on once
  something differs, makes a new PDF (Report_info.pdf) in which only what you changed is written:
  everything else stays exactly as it was.
- **Remove all info** clears them all, with the dates and app names, along with the hidden details
  other apps keep in a PDF (extra metadata on the document, its pages and pictures, editing apps'
  private data, the file's ID), so the PDF's own info no longer says who made the file or with
  what. Pages, comments, form fields, attachments and signatures aren't touched: a comment still
  names its author, a digital signature its signer. **Undo** takes it back, and a new title or the
  like can still be typed.
- A digitally signed PDF says before saving that its signature won't be valid in the new PDF.
  Usugami adds no name or date of its own.

**PDF to images or text**

- **Images:** save pages as **JPG** or **PNG** pictures, **Small**, **Medium** or **Large** (100,
  200 or 300 dpi; a very large page gets fewer pixels, and Usugami says so), drawn as PDF viewers
  show them, with comments, stamps and filled-in forms, and turned and cropped pages as you see
  them. Each is named after the PDF with its page number (Report_p3.jpg), to open, share or save one
  by one, or all together as a ZIP file (Report_images.zip).
- **Text:** the text of the pages in reading order, as one .txt file, shown on the result screen
  with **Show more** and a **Copy** button (up to 200,000 characters). Right-to-left text reads from
  the right, Chinese and Japanese come without stray spaces, and writing down the page comes a
  column to a line.
- **Read pages without text** (Usugami and Usugami OCR; on at first) reads scanned pages with text
  recognition, in the text language you choose; notes under the result say which pages it read (it
  can make mistakes). Usugami Lite takes the text the PDF holds and says which pages had none.
- Choose the pages by typing them (such as `1,3,5-8`) or tapping their previews; with none chosen,
  every page is converted.
- Text in form fields and comments isn't included: Flatten PDF first to include what the pages
  show of it.

<a id="pdf-to-epub"></a>
**PDF to EPUB**

- Makes an e-book (.epub) of a PDF, whose text fits any screen as an e-reader sets it: the text
  flows, so it isn't a picture of each page. It is under **Convert from PDF** on Home, and in
  Choose a tool for a PDF shared to Usugami or opened in the reader.
- **What comes over:** the text in reading order, a page's columns one after another and
  right-to-left text in its order; headings, found by their size (up to three levels); bold,
  italic and raised text such as note numbers; lists with their bullets or numbers as written;
  tables where the rows line up; the pictures the pages show, in their place; and links to web
  pages, e-mail addresses and phone numbers, as links on the words they cover. A paragraph cut by
  a page's end is joined again where that is certain.
- The table of contents comes from the PDF's bookmarks, or else from its headings, and a new
  chapter starts at each top heading or bookmark. The PDF's title and author go into the book (a
  PDF without a title gives the book the file's name). It is an EPUB 3 book with an EPUB 2 table
  of contents as well, for older readers.
- **Left out:** headers, footers and page numbers repeated on the pages (in a PDF of 4 pages or
  more), drawings made of lines and shapes such as charts, colours, the exact fonts and the page's
  layout, and text in form fields and comments. Links that jump to another place in the PDF keep
  their words as plain text. Notes under the result say what was left out; see
  *What can't PDF to EPUB and PDF to Word do?* under
  [Questions and troubleshooting](#questions-and-troubleshooting).
- **Read pages without text** (Usugami and Usugami OCR; on at first) reads scanned pages with text
  recognition, in the text language you choose, and notes name the pages it read (it can make
  mistakes). A page it finds no text on, or fails on, goes in as a picture of itself, as every
  such page does with the switch off. Usugami Lite has no text recognition: there scanned pages go in as
  pictures.
- Choose the pages as in PDF to images or text, or none for all. The book is named after the PDF
  (Report.epub), and the working dialog says which page is being read. **Open** offers the e-book
  apps on your phone (Usugami's own EPUB to PDF isn't among them).

<a id="pdf-to-word"></a>
**PDF to Word**

- Makes a Word document (.docx) of a PDF, to edit in Word or another app that opens Word
  documents: the text runs on from page to page, so it isn't a picture of each page. It is beside
  PDF to EPUB on Home and in Choose a tool.
- It carries over what PDF to EPUB does: the text in reading order, headings (in Word's Heading 1,
  2 and 3 styles), bold, italic and raised text, lists under a hanging indent, tables and
  pictures, web links (blue and underlined, in Word's Hyperlink style), and the PDF's title and
  author. It leaves out the same, and reads scanned pages, or
  puts them in as pictures, the same way in each edition.
- **The pages** are the size of the PDF's first page, with margins of 2.54 cm (less on a small
  page); a page wider than Word allows (22 inches) is narrowed, and one too long is cut shorter.
  Only a page that went in as a picture stands on a page of its own.
- Text is set in Times New Roman, Arial or Courier New, by the kind of typeface the PDF used
  (serif, sans-serif or monospace). Tables have equal columns and thin borders; pictures sit in
  the text, no wider than it.
- The document is named after the PDF (Report.docx). **Open** offers the apps on your phone that
  open Word documents (Usugami's own Word to PDF isn't among them).

<a id="translate-pdf"></a>
**Translate PDF** (Usugami.apk only)

- Makes a copy of a PDF in another language, on your phone, with Google's ML Kit. It is under
  **Convert from PDF** on Home, and in Choose a tool for a PDF shared to Usugami.
- **From** is the PDF's language, worked out on the phone from its text; if Usugami can't tell,
  choose it. **To** starts on the app's language (on English when the PDF is already in that, and
  on Spanish when the app and the PDF are both in English). Both menus list the 59 languages
  Google's ML Kit translates, among them all nine of Usugami's, Chinese, Japanese, Korean and
  Russian. Choose the pages to translate as in PDF to images or text, or leave the field empty
  for all.
- **Language packs:** each language but English, which is built in, needs its pack: French to
  English needs French's, French to German both. A pack is about 40 MB and downloads once, the
  first time a translation needs it: Usugami asks first, then Android's download manager fetches it
  from Google, with Android's own download notification. After that, translating needs no internet.
  Cancel stops the download, and a pack that hadn't finished is removed (the next try starts it
  again). **Language packs**, on the tool's screen, lists the packs on the phone; delete one there
  and it downloads again when a translation needs it.
- **Scanned pages** (pictures of text) are read with text recognition first, which Google Play
  services downloads the first time (it needs an internet connection then). It reads languages
  written in the Latin alphabet, and Hindi and Marathi; a scanned page in another language is left
  as it was.
- **The new PDF** (such as Report_translated.pdf) shows each page as a picture of itself, at 150 dpi,
  with the original text painted out and the translation written in its place as real text, which
  you can search, select and copy: in the colour of the original, at about its size, and bold where
  it was bold. Text that is only a number, a date, an amount, a code, a file's name or an e-mail or
  web address stays as it was, on the picture, and so does text the translator gives back
  unchanged, such as a name on its own or text already in the language you chose. Inside a
  translated sentence, codes and references, postcodes, IBANs and BICs, phone numbers, and e-mail
  and web addresses come back as written. Names of people, companies and places, and a lone number
  or year, can still be changed by the translator: check them in the result. The PDF's title and
  bookmarks are translated too. Notes under the result name the pages
  left as they were (no text to translate, or scanned and couldn't be read) and those where some
  text couldn't be translated or the phone has no font for the language.
- It is machine translation, with limits: see *What can't Translate PDF do?* under
  [Questions and troubleshooting](#questions-and-troubleshooting).

**Everywhere**

- Home starts with **Scan document** and, once you've saved a file, **Recent files**, then groups
  the tools under **View**, **Create PDF**, **Organize**, **Edit and sign**, **Optimize and
  protect** and **Convert from PDF**.
- **Search** on Home finds a tool as you type, by its name, what it does or a word you
  might use for it ("combine", "shrink", "scan"), in the app's language. Case and accents don't
  matter. "Batch", "many" or "several" finds the tools that work on several files at once.
- **Several files at once:** Compress PDF, Add page numbers, Add watermark, Flatten PDF, and Word,
  PowerPoint, Excel and EPUB to PDF take several files: the same choices for all of them (Compress
  PDF can also give one a level of its own), a name of your own for each new PDF, and a PDF of each,
  made one after another with "PDF 2 of 5" and the file's name in the progress. If one can't be
  made, Usugami names it, says why, and still makes the others. One file works just as before.
- **Share to Usugami** from another app (Files, a mail app, a chat): images open Images to PDF,
  Word, PowerPoint, Excel and EPUB files their converter, and PDFs **Choose a tool**, which lists
  Read and annotate and every PDF tool for one PDF, and Merge PDF and the tools for several files
  for more. The tool you
  choose opens with them in it, and goes back to Choose a tool when you leave it. They're copied in
  at once, so they're still there if Android stops Usugami in the background (if it stops Usugami
  while they're still being copied in, Usugami tells you to share them again).
- Shared together, files of different kinds: Usugami takes the kind most of them are (PDFs first
  when it's a tie) and names the files it left out, and those it can't open. If a tool has work you
  haven't saved, Usugami asks first; while a PDF is being made, the shared files wait for it. Images
  shared while Choose a tool, a tool opened from it, or the converter shared files opened shows wait
  in Images to PDF until you leave.
- A message about more than four files left out or that couldn't be used names the first three and
  says how many more there are, such as "a.pdf, b.pdf, c.pdf and 247 more".
- While a job shows its progress, such as making a PDF, reading its text or a PDF tool at work, the
  screen stays on; it goes off as usual once the job ends, fails or is cancelled.
- Password-protected PDFs can be opened with their password. The new files Usugami makes from them
  have no password, and Usugami tells you so.
- **Open**, **Share**, **Save to Downloads** (Android 10 and newer) or **Save as…** to any
  folder. When a PDF tool makes several PDFs, each one also has its own **Open**, **Share** and
  **Save**. **Open** shows a new PDF inside Usugami, with Find text, Go to page and **Open with
  another app**; Back returns to the result as it was. Images, text files, e-books and Word
  documents are opened, shared and saved as what they are (galleries list the images saved to
  Downloads).
- **Print** every PDF on the result screen (each PDF has its own Print when there are several), in
  Recent files and in the reader, through Android's own print screen, with its preview, printer,
  copies, paper size, pages and "Save as PDF". The PDF is sent as it is, so text stays text and
  forms and signatures print as they look. No permission is needed, and nothing leaves the phone
  except to the printer you choose. A phone that can't print shows no Print button.
- **App shortcuts:** long-press Usugami's icon on the home screen for **Scan document**, **Images to
  PDF**, **Merge PDF** and **Compress PDF** (they appear once Usugami has been opened after
  installing or updating, and can be dragged to the home screen). A shortcut opens its tool wherever
  Usugami is; over changes or a new PDF you haven't saved, Usugami asks first, and while Usugami is
  making something, it says so and the work goes on. In Images to PDF, Scan document starts a scan
  whose pages join the images there, and a scan still going on comes back instead of a new one
  starting.
- **Usugami watermark**, off unless you turn it on: to support the app, the switch at the top of the
  result screen, above Open, Share and Save, puts the word "Usugami", as the app's banners write it
  in its deep purple, with the app's logo to its right, in the bottom-right corner of every page of
  the PDFs just made, small and faint unless you change it, upright and in the corner you see,
  also on turned or cropped pages. Turn it off and the mark comes off those same
  PDFs, without making them again. The arrow on the switch opens **Size** (from barely visible up to
  half the page's width) and **Opacity** (from faint to solid) sliders, with a live preview. Usugami
  remembers the switch and the sliders, so once it's on, every PDF you make gets the mark until you
  turn it off. It goes on every page, also those a tool otherwise leaves as they were, such as the
  original Compress PDF keeps or pages Reorganize PDF only turns. It is offered only for PDFs, not
  for images, text files, e-books or Word documents. A copy you saved before a change stays as it was; save again to keep the
  new version. With the switch off, nothing is added. The mark is drawn as the shapes of its
  letters, not written as text, so searching, selecting or copying the PDF's text doesn't find it,
  and screen readers don't read it out. On a digitally signed PDF it is added after the signed part,
  so the signatures stay valid, and turning it off gives back the PDF exactly as it was signed. A
  PDF whose certification allows no changes gets no mark, and Usugami says so.
- **A request to rate Usugami**, at most once each time Usugami is started: a moment after you save
  the first file a tool made or open the share screen for it, never before. Usugami from Google
  Play asks for a rating there and opens its page in the Play Store app; every other copy asks for a
  star on GitHub and opens the repository in your browser. **Not now** leaves it for the next time;
  **Don't ask again** ends it, and so does opening the page to rate or star. To know which page to
  offer, Usugami asks Android which app installed it; the answer stays on the phone, and no Google
  code is involved.
- When a tool makes several PDFs (Split PDF in parts, a tool working on several files, or one PDF
  per image), **Share or save as ZIP** puts them all in one ZIP file, named after them, to share
  or save in one go.
- **Recent files** lists the files you save from any tool (PDFs, images, text files, e-books, Word
  documents and ZIP files, each with its own icon), newest first: the last three on Home, and all of them (up to 50) under
  **See all**. Tap one to open it (a PDF opens in Usugami's reader), or use its menu to **Share**
  it, **Print** it (a PDF) or **Remove from list**; **Clear list** empties the list. The files
  themselves stay where you saved them. A file you delete in another app leaves the list by itself,
  and one renamed in Downloads shows its new name. Files you only share aren't listed.
- Comes in nine languages: **English**, **French**, **Spanish**, **Hindi**, **German**,
  **Brazilian Portuguese**, **Indonesian**, **Italian** and **Arabic**. Pick one the first time you
  open Usugami, and change it any time in **Settings** (on Android 13 and newer, also in the
  phone's own language settings for Usugami). A phone set to any Portuguese gets the Portuguese
  texts. **Arabic** screens read right to left. Text recognition starts on the same language,
  except in Arabic, which no recognition engine reads: it starts on English.
- Light and dark theme follow your phone, or pick **Light** or **Dark** in **Settings** →
  **Appearance**.

## Privacy

- **Your files never leave your phone.** Usugami Lite and Usugami OCR have no internet permission,
  so Android doesn't let them connect to the internet. Usugami.apk has it only so that Android's
  download manager, a part of Android outside Usugami, can fetch Translate PDF's language packs
  from Google. Usugami itself opens no connection: from the moment it starts, it refuses to open
  any web address, and nothing else in it, Google's libraries included, opens one (checked in the
  app's code and by recording, on an emulator, the network traffic of its release build). The
  packs' downloads count as Usugami's in Android's data usage.
- **No ads, no analytics of its own, no tracking, no accounts, no in-app purchases.**
- **Only the files you pick.** Usugami asks for no permissions (Usugami.apk's two, internet access
  and seeing whether the phone is online, are ones Android grants when it installs an app, without
  asking); Android gives it access to just the
  images, PDFs and documents you choose, share or open with Usugami. **Take photo** opens your
  phone's camera app, which Usugami lets save just that one photo into its private storage; Usugami
  can't use the camera itself.
- **Temporary copies are cleaned up.** While you work, copies live in Usugami's private cache and
  are deleted automatically.
- **Recent files stays on your phone.** To open the files on the list again, Usugami keeps read
  access only to them (at most 50) and to a folder you saved into while one of its files is listed,
  and gives it back once they leave the list. It can always read what it saved to Downloads.
- **Usugami (the main edition) and Google Play services:** text recognition runs on your phone,
  through Google Play services (a separate Google app), which downloads the model for each
  language the first time you use it. Translate PDF runs inside Usugami, with Google's ML Kit. For
  both, Google's libraries inside Usugami talk to Play services on your phone, and Play services
  may report to Google how these Google APIs were used, along with diagnostics and usage metrics
  about ML Kit. According to
  [Google's ML Kit data disclosure](https://developers.google.com/ml-kit/android-data-disclosure),
  these can include the phone's model and Android version, identifiers for the device and for this
  installation and, for Translate PDF, the languages translated from and to and the language
  detected. Your images, your PDFs, their text and the translations never leave your phone.
  Usugami also disables ML Kit's own metrics uploader inside the app.
- **Translate PDF and the system log:** Google's translation library writes the text it translates,
  and the translation, into the phone's system log. Other apps you install can't read that log,
  but a computer connected to the phone for USB debugging can, and so can a bug report made on the
  phone. Android keeps the log in memory, where newer lines replace older ones, and on most phones
  a restart clears it. Usugami keeps the Java code of Google's libraries from writing their debug
  and info messages there, but these lines come from the translation library's native code, which
  Usugami doesn't silence: that would take native code of its own, and only Android 11 and newer
  allow it.
- **Usugami Lite and Usugami OCR** contain no Google code, don't need Google Play services and
  make no network connections. Usugami OCR has text recognition built in; Usugami Lite has none.
- **Usugami from Google Play:** Google Play, not Usugami, shows the developer totals of installs and
  uninstalls and, from phones set to share usage and diagnostics with Google, reports of crashes
  and freezes and figures on how the app runs. Google collects them itself, with no code in
  Usugami, and the contents of your files are never part of them. The
  [privacy policy](PRIVACY.md) lists them.

Read the full [privacy policy](PRIVACY.md). It's also inside the app.

## Verify your download

You don't have to do this, but you can check that an APK really comes from this project. The
signing certificate is what matters: Android only installs updates signed with the same
certificate, and only the developer has the key.

| | |
|---|---|
| Package name | `io.github.nath_goa.usugami` (Usugami and Usugami OCR) or `io.github.nath_goa.usugami.lite` (Usugami Lite) |
| Signing certificate SHA-256, APKs from GitHub, F-Droid and Obtainium | `6F:4F:23:AD:E0:3E:63:6A:7C:C3:68:16:89:44:D0:CC:FC:81:32:EF:34:C5:0B:C5:A4:6B:0C:A4:CB:BD:F4:ED` |
| Signing certificate SHA-256, Usugami from Google Play | `7B:E5:1C:5A:67:E3:F8:12:2F:76:09:55:6B:AC:20:EE:98:A3:7C:FE:03:35:A2:87:33:B3:8F:93:BC:98:F4:5C` |

The first is the certificate of the APKs from GitHub, Usugami's F-Droid repository and Obtainium.
Usugami installed from Google Play carries the second: Google Play signs that copy with its own key
for Usugami, and this is the certificate Google Play's developer console shows for it.

- **On your phone (Android 9 or newer):** install
  [AppVerifier](https://github.com/soupslurpr/AppVerifier), then paste these two lines into it
  after installing Usugami or Usugami OCR from an APK (for Usugami Lite, the first line is
  `io.github.nath_goa.usugami.lite`):

  ```text
  io.github.nath_goa.usugami
  6F:4F:23:AD:E0:3E:63:6A:7C:C3:68:16:89:44:D0:CC:FC:81:32:EF:34:C5:0B:C5:A4:6B:0C:A4:CB:BD:F4:ED
  ```

  For Usugami from Google Play, paste these instead:

  ```text
  io.github.nath_goa.usugami
  7B:E5:1C:5A:67:E3:F8:12:2F:76:09:55:6B:AC:20:EE:98:A3:7C:FE:03:35:A2:87:33:B3:8F:93:BC:98:F4:5C
  ```

  AppVerifier doesn't run on Android 8.0 or 8.1; use a computer (below) instead.

<details>
<summary><b>On a computer: apksigner, checksums and build provenance</b></summary>

**Signing certificate** with `apksigner` from the Android SDK build-tools:

```sh
apksigner verify --print-certs Usugami.apk
```

The `certificate SHA-256 digest` line must read
`6f4f23ade03e636a7cc368168944d0ccfc8132ef34c50bc5a46b0ca4cbbdf4ed`. The `certificate DN` line
says `CN=Nathan Kumtakar, O=Usugami`, but anyone can put any name in a certificate, so only the
digest proves who signed the APK. (`keytool -printcert -jarfile` doesn't work here: Usugami uses
the newer APK signature schemes, which keytool can't read.)

**Checksums:** download `SHA256SUMS.txt` from the same release, put it next to the APK you
downloaded and run:

```sh
sha256sum -c --ignore-missing SHA256SUMS.txt          # Linux
shasum -a 256 -c --ignore-missing SHA256SUMS.txt      # macOS
Get-FileHash Usugami.apk -Algorithm SHA256            # Windows PowerShell: compare with the file
```

Your APK must show `OK`. (`SHA256SUMS.txt` lists all three editions and the app bundle;
`--ignore-missing` skips the ones you didn't download.)

GitHub also shows each file's SHA-256 next to it on the release page.

**Build provenance:** release APKs are built from this repository's source by the
[release workflow](.github/workflows/release.yml) on GitHub Actions, which publishes a signed
build-provenance attestation for each one. Check it with the [GitHub CLI](https://cli.github.com/):

```sh
gh attestation verify Usugami.apk --repo Nath-Goa/usugami
```

</details>

## Automatic updates with Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) is a free app that installs and updates apps
straight from their GitHub releases. These links add Usugami to Obtainium with the right file and
the signing certificate already set, so Obtainium refuses any APK that wasn't signed with Usugami's
key:

- [Add **Usugami** to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.nath_goa.usugami%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FNath-Goa%2Fusugami%22%2C%22author%22%3A%22Nath-Goa%22%2C%22name%22%3A%22Usugami%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EUsugami%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%226F%3A4F%3A23%3AAD%3AE0%3A3E%3A63%3A6A%3A7C%3AC3%3A68%3A16%3A89%3A44%3AD0%3ACC%3AFC%3A81%3A32%3AEF%3A34%3AC5%3A0B%3AC5%3AA4%3A6B%3A0C%3AA4%3ACB%3ABD%3AF4%3AED%5C%22%7D%22%7D) (the main edition)
- [Add **Usugami Lite** to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.nath_goa.usugami.lite%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FNath-Goa%2Fusugami%22%2C%22author%22%3A%22Nath-Goa%22%2C%22name%22%3A%22Usugami%20Lite%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EUsugami-lite%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%226F%3A4F%3A23%3AAD%3AE0%3A3E%3A63%3A6A%3A7C%3AC3%3A68%3A16%3A89%3A44%3AD0%3ACC%3AFC%3A81%3A32%3AEF%3A34%3AC5%3A0B%3AC5%3AA4%3A6B%3A0C%3AA4%3ACB%3ABD%3AF4%3AED%5C%22%7D%22%7D)
- [Add **Usugami OCR** to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.nath_goa.usugami%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FNath-Goa%2Fusugami%22%2C%22author%22%3A%22Nath-Goa%22%2C%22name%22%3A%22Usugami%20OCR%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EUsugami-ocr%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%226F%3A4F%3A23%3AAD%3AE0%3A3E%3A63%3A6A%3A7C%3AC3%3A68%3A16%3A89%3A44%3AD0%3ACC%3AFC%3A81%3A32%3AEF%3A34%3AC5%3A0B%3AC5%3AA4%3A6B%3A0C%3AA4%3ACB%3ABD%3AF4%3AED%5C%22%7D%22%7D)

Open the link on your phone with Obtainium installed, and confirm. Usugami and Usugami OCR share a
package name, so add only one of those two; Usugami Lite is an app of its own and can be added next
to either. (Added Usugami Lite before version 1.5.1? Remove it and add it again with its link
above, which has its new package name.) Obtainium can't update a Usugami that came from Google
Play, which is signed with another key: leave that one to Google Play, or uninstall it before you
add Usugami here.

On Android 8.0 and 8.1, Obtainium can't read signing certificates, so it refuses to install an
app that has a certificate set. On those versions, add Usugami by hand (below) and leave the
certificate field empty.

<details>
<summary><b>Adding it by hand</b></summary>

In Obtainium, tap **Add app**, enter `https://github.com/Nath-Goa/usugami` as the app source URL,
and set:

- **Filter links by regex:** `^Usugami\.apk$` (or `^Usugami-lite\.apk$` for Usugami Lite,
  `^Usugami-ocr\.apk$` for Usugami OCR)
- **Expected signing certificate hashes:** the SHA-256 fingerprint from
  [Verify your download](#verify-your-download) (leave empty on Android 8.0 and 8.1)

Setting names can differ slightly between Obtainium versions.

</details>

## Questions and troubleshooting

**Missing a tool?** Choose **Tell us what's missing** in Settings or About, or **Ask for this
tool** after a search with no results. Edit the draft in your [email app](mailto:support@usugami.com)
or [GitHub Discussions](https://github.com/Nath-Goa/usugami/discussions/categories/ideas).
Discussions are public. Leave out personal details and private files.

Can't find your answer below? Ask in [Discussions](https://github.com/Nath-Goa/usugami/discussions/categories/q-a)
(questions and [ideas](https://github.com/Nath-Goa/usugami/discussions/categories/ideas) are welcome there), or
[open an issue](https://github.com/Nath-Goa/usugami/issues) if something is broken.

<details>
<summary><b>"App not installed" or "the package conflicts with an existing package"</b></summary>

- **Usugami from Google Play is installed, and you're installing an APK from this page,** or the
  other way round. Google Play signs its Usugami with a key of its own, and Android only puts one
  app over another when both are signed with the same key. Save any PDFs you need to Downloads,
  uninstall the one you have (its settings and Recent files list go), then install the other.
- **A Usugami from somewhere else is installed.** Android only updates an app with an APK signed by
  the same key. If you got Usugami from another site, uninstall it first (save any PDFs you need to
  Downloads before you do), then install the APK from this page.
- **You're installing an older version** over a newer one. Android doesn't allow that; download
  the [latest release](https://github.com/Nath-Goa/usugami/releases/latest).
- **The download is incomplete or the phone is low on storage.** Free some space, download the APK
  again and try once more.
- The old PDFer 1.0 and 1.1 test builds don't conflict: they have a different package name and
  install side by side.

</details>

<details>
<summary><b>My phone doesn't have Google Play services</b></summary>

For example Huawei phones, or phones running LineageOS or /e/OS without Google apps. The reader,
Images to PDF and all the PDF tools but Translate PDF work in every edition. Text recognition in
the main edition (Usugami.apk) needs Google Play services; without it, Usugami tells you that text
recognition isn't available, and you can still create the PDF with OCR turned off (or, in PDF to
images or text, get the text the PDF holds with "Read pages without text" turned off; in PDF to
EPUB and PDF to Word, turned off, it puts pages without text in as pictures). Translate
PDF has only been tried on phones with Google Play services; without them, its scanned pages
can't be read.

For text recognition on such a phone, install
**[Usugami-ocr.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-ocr.apk)**
over your current Usugami: it has text recognition built in.

</details>

<details>
<summary><b>Text recognition is stuck downloading, or I have no internet</b></summary>

In Usugami (the main edition), Google Play services downloads text recognition the first time
you use it (English, French, Spanish, German, Portuguese, Indonesian and Italian share one
download; Hindi is a second one), and again if it has removed it since.
If it doesn't finish:

- Check that you have a working Wi-Fi or mobile data connection.
- Make sure the phone has some free storage.
- Update Google Play services: open the Play Store, search for "Google Play services" and update
  it if you can.
- Try again in a few minutes. Your images stay in Usugami, and you can also create the PDF with OCR
  turned off.

Going somewhere without internet? Run text recognition once while you're still online (once in
Hindi too, if you need it).

If you often have no internet, or want no download at all, install
**[Usugami OCR](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-ocr.apk)**
over your current Usugami.

</details>

<details>
<summary><b>Translate PDF: a language pack won't download</b></summary>

Translate PDF (in Usugami.apk) downloads each language's pack, about 40 MB, the first time a
translation needs it, through Android's download manager. Usugami says why when it can't:

- **Not connected:** with no internet, it says so at once. If the connection goes while a pack
  downloads, it says so after about a minute.
- **No progress:** if a pack gets nowhere for two minutes, Usugami says it couldn't be downloaded.
- **Not enough storage:** each pack needs about 45 MB once unpacked; free some space.

A pack that didn't finish is removed, so the next try starts it again. Going somewhere without
internet? Translate something once while you're online in each language you need (and, for scanned
pages, let text recognition download too): then it works offline.

</details>

<details>
<summary><b>Recognizing text in other languages</b></summary>

When you create the PDF, turn on **Make text searchable (OCR)** and choose the text language from
the menu: English, French, Spanish, Hindi, German, Portuguese, Indonesian or Italian. It starts on
the language you picked for the app (on English if that is Arabic). Accents and umlauts are kept: é,
ç and ñ in French and Spanish, ä, ö, ü and ß in German, ã, õ and ç in Portuguese, à, è, é, ì, ò and
ù in Italian. Hindi mode reads Devanagari and also keeps English words and numbers, so mixed text
works. PDF to images or text, PDF to EPUB and PDF to Word read scanned pages in the text language
you choose there, in the same way.

**Arabic can't be read.** The app comes in Arabic, and Translate PDF translates from and to Arabic,
but neither text recognition engine has an Arabic model, so a scanned page or a photo of Arabic
writing is not read, and the text language menu has no Arabic. Text that a PDF already holds as
real text is not affected.

In Usugami (the main edition), English, French, Spanish, German, Portuguese, Indonesian and Italian
use one model and Hindi another, so the first recognition with each of those two needs an internet
connection. Usugami Lite has no text recognition.

</details>

<details>
<summary><b>How Usugami OCR reads text</b></summary>

<a id="how-usugami-ocr-reads-text"></a>
Usugami OCR has its own text recognition, open source and inside the app: the
[PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) PP-OCRv5 mobile models, run on your phone's
processor by Tencent's [ncnn](https://github.com/Tencent/ncnn). One model finds the lines of text
on each page; then English, French, Spanish, German, Portuguese, Indonesian and Italian are read
by PaddleOCR's Latin-script model, and Hindi by its Devanagari model, which also reads English
words.
Nothing is downloaded and nothing leaves your phone, so it works in flight mode too. The engine and
models are what make Usugami-ocr.apk about 11 MB bigger than Usugami-lite.apk.

- It reads printed text best: worksheets, letters, book pages, notices, including photos taken at an
  angle. Columns are read one after the other.
- A page photographed upside down or sideways is read the right way up.
- Handwriting, very small or blurred print, tables and maths are read less reliably. A sharp,
  well-lit photo taken straight on helps the most.
- Each page takes a few seconds, longer on older phones. You can cancel at any time.
- Its results differ from Google's text recognition in the main edition: sometimes better, sometimes
  worse.

</details>

<details>
<summary><b>What converts from Word and PowerPoint?</b></summary>

Usugami reads the file itself, on your phone, and lays it out again. The PDF is close to the
original, but not always identical:

- **Converts:** text and its formatting, headings and other styles, lists, tables, pictures, page
  and slide sizes, slide backgrounds and shapes, headers and footers, and a Word document's
  footnotes and endnotes.
- **Simplified:** your phone's fonts stand in for the document's (such as Calibri or Times New
  Roman), so lines can break in slightly different places. Text doesn't wrap around floating
  pictures, and several columns become one. Charts become gray boxes with their title, and so does
  SmartArt in Word documents. Shadows, 3-D effects, animations and videos are left out, as are
  comments and speaker notes.
- **Not converted:** old **.doc** and **.ppt** files (save them as .docx or .pptx in Word,
  PowerPoint or another office app first), and password-protected files (remove the password
  first). Excel workbooks have a tool of their own: see *What converts from an Excel workbook?*
- The text in the PDF is real text you can search and copy. In Hindi and other scripts with joined
  letters, copied text can come out jumbled, even though it looks right on the page.

</details>

<details>
<summary><b>What converts from an Excel workbook?</b></summary>

Usugami reads the workbook itself, on your phone, and lays out each sheet as Excel prints it:

- **Converts:** every visible sheet with something on it, each starting a new page; cell values as
  their number formats show them (dates, times, currencies, percentages, fractions, red
  negatives); fonts, colors, fills, borders, alignment, wrapped, shrunk and turned text, and merged
  cells; column widths and row heights; pictures placed on the sheet; and the print setup: print
  area, title rows and columns, page breaks, paper size, orientation, margins, scale, Fit to, and
  headers and footers with page numbers, dates and sheet names.
- **Simplified:** your phone's fonts stand in for the workbook's, at the same widths, so text can
  wrap a little differently and a number right at its column's width may show as ####. Patterned
  and gradient fills become one color, and an accounting format's currency sign sits next to the
  number instead of at the cell's left edge. Right-to-left sheets aren't mirrored.
- **Left out:** charts, shapes and text boxes, comments, conditional formatting (the values a data
  bar hides stay hidden), table styles, sparklines and pictures in headers.
- **Formulas aren't recalculated:** each cell shows the value the file saved. A formula the file
  kept no value for (a few apps save formulas without one) shows itself, such as `=A2*2`.
- **Not converted:** old **.xls** files (save them as .xlsx in Excel or another app first),
  password-protected workbooks (remove the password first), and workbooks that would make more
  than 5,000 pages (set a print area for the part you need).
- The text in the PDF is real text you can search and copy. In Hindi and other scripts with joined
  letters, copied text can come out jumbled, even though it looks right on the page.

</details>

<details>
<summary><b>What does Flatten PDF do with XFA forms and signed PDFs?</b></summary>

- **XFA forms**: some forms, often from government offices, are made with Adobe's XFA format,
  which only some PDF apps can show. Usugami can't read the XFA part, so it removes it and
  flattens the ordinary form fields the PDF also has, and tells you so. If the form is XFA only,
  Usugami says it can't flatten it and makes no file.
- **Digitally signed PDFs**: changing a signed PDF in any way, flattening included, breaks its
  digital signature. Keep the original if the signature matters.

</details>

<details>
<summary><b>What converts from an EPUB e-book?</b></summary>

Usugami reads the book itself and lays its pages out again, as an e-reader does:

- **Converts:** EPUB 2 and EPUB 3 books: the cover, the chapters in reading order, headings,
  paragraphs and line breaks, bold, italic, underlined and struck-through text, lists, quotes,
  simple tables, pictures, and the table of contents as bookmarks. From the book's style sheet:
  alignment, indents, spacing, font sizes, hidden parts and page breaks.
- **Simplified:** your phone's serif, sans-serif or monospace font stands in for the book's own
  fonts. Colors, backgrounds, borders, floating pictures and columns are left out, and links stay as
  plain text. Footnotes stay where the book puts them. SVG drawings are left out (their description
  is shown, if they have one).
- **Fixed-layout books**, such as comics and picture books, get one PDF page per page of the book,
  as best Usugami can: a page that is a single picture fills the PDF page, and anything else is
  laid out in order and shrunk to fit, so text the book places over a picture comes after it.
- **Not converted:** books protected with DRM (copy protection), as many bought from online stores
  are. Usugami can't remove DRM; books without it, such as free public-domain books, convert fine.
  Kindle files (.mobi, .azw) aren't EPUB books.
- The text in the PDF is real text you can search and copy. In Hindi and other scripts with joined
  letters, copied text can come out jumbled, even though it looks right on the page.

</details>

<details>
<summary><b>Can Annotate change or remove the text already in a PDF?</b></summary>

No. Annotate, in the reader, adds text, drawings, shapes and pictures on top of the page (it is what
Edit PDF did before 2.0.0); the PDF's own text stays as it was. You can cover something with a
filled rectangle (white, say) and write over it, but the covered text is still in the file: anyone
can select, copy or search it, or remove the rectangle in another app. To remove text or pictures
for good, use Redact PDF instead.

</details>

<details>
<summary><b>How does Redact PDF work?</b></summary>

Covering text with a black shape isn't enough: the text is still in the PDF underneath, and anyone
can copy it out. So Usugami saves each page that has a box as a picture of the page, with the boxes
painted solid black into the picture. What was under a box is gone from the file, and so is the
text of the rest of that page (it is still there to read, as a picture).

- **Pages without boxes** look and copy out as before, with their text, links, form fields and
  the scripts of their buttons. Only a page that keeps, out of sight, part of what a box hides
  becomes a picture too, of what it shows: say, two pages cut from one scanned spread, each still
  holding the whole scan, a page with a hidden copy of a form field you boxed, or a scan that
  shares its table of letter shapes with a redacted page (JBIG2 compression, as some scanner and
  archive software writes it). A link there still jumps to the page it did (to the page as a
  whole, not to a spot on it, where that page was redacted); only the name of the place it jumps
  to is replaced by a plain one (d0000001), as that name is often the heading itself. With
  **Save every page as a picture** turned on, every page becomes one: no text can be selected
  then, links and form fields are gone, and the file is bigger.
- **Pages with boxes** become pictures at 200 dpi. Their text can't be selected, searched or read
  aloud any more, links on them stop working, and their comments and form fields become part of
  the picture. The PDF usually gets bigger: each redacted page takes a few hundred KB.
- **Also removed:** the document's title, author and other details (and its XMP metadata),
  bookmarks, accessibility tags, article threads, attached files, JavaScript the PDF runs by
  itself, application data some apps hide in PDFs, form fields that were only on redacted pages,
  what form fields with no place on any page hold (no box could cover those), and images,
  gradients, films and hidden notes on content that only redacted pages used. Layers are renamed Layer 1, Layer 2 and so on, the
  places links jump to by name get plain names, page numbers lose the words in front of them,
  and the file gets a new ID. Of the PDF's own list of
  contents (its catalog) only what is needed to show the pages is kept, so an entry some other
  app added for itself goes too.
- **Fonts:** a font the redacted pages share with pages that stay forgets the letters only the
  redacted pages used, so the font can't tell which letters were there. That works for the fonts
  Usugami understands fully. A font it can't cut safely stays whole (some Chinese, Japanese and
  Korean fonts in older PDFs, and fonts on a page whose content it can't read): such a font can
  still say which letters were used somewhere in the document, though not the words or where they
  stood. In PDFs from LibreOffice (and from apps that draw with cairo) a font numbers its letters
  in the order the document first used them, and puts its glyphs in that order. Left so, a letter
  that a page without boxes uses too would keep its number there, and from those numbers the
  order in which a redacted page first used letters could be worked out: the start of a name,
  say, with its repeated letters left out. Usugami numbers such a font's letters and glyphs
  again, in an order that depends only on the letters left, and writes the text of the pages
  without boxes again to match: they look and copy out exactly as before, only the bytes of their
  text change. That includes the fonts LibreOffice writes for OpenType files with PostScript
  outlines (David, Inter), cairo's copies of them and its own fonts for such files, LibreOffice's
  emoji that are pictures (from a bitmap emoji font such as Noto Color Emoji), and a font a form
  only lists. Where it can't do that beyond doubt, it leaves the font as it is and tells you: for
  older PostScript fonts in the Type 1 format (such as Charter), for fonts with PostScript
  outlines (the CFF format) that aren't of the shape cairo writes, for Type 3 fonts other than
  those emoji pictures (cairo's, and LibreOffice's emoji from a colour-layer font such as Segoe UI
  Emoji), for a font a form field may be written in, for some fonts for Indian scripts, for some
  of cairo's fonts for Chinese, Japanese, Greek or Cyrillic letters, for a font whose box still
  says how big a letter only a redacted page showed was, and for a TrueType font whose name tag
  begins with DF or DLC (another PDF reader, MuPDF, would draw it differently under a new tag).
  It also tells you when a font still holds the text a redacted page typed for a letter that a
  page you didn't box shows: a letter set only inside text that stands for other text, or one
  that copies out as the text of a group of letters that a redacted page typed first (a letter
  and its accent typed apart, the letters of a script that joins them). Numbering again can't
  change that. LibreOffice writes a font with more than 255 letters as several subsets of up to
  255 letters, numbering the letters by when the whole PDF first used them. Usugami can't move a
  letter from one subset to another, so where a redacted page may have shaped that split it tells
  you of that too (not again where you redact the PDF it saved after telling you). Turning on
  **Save every page as a picture** rules these out (so does a box on every page): every page is
  then a picture, and the fonts the pages used are emptied. Left as it is, and not said: how
  another app, cairo for one, splits a font into subsets; the name of a font Usugami cuts but
  doesn't number again (cairo makes its six capital letters from the letters the font held, so
  they can depend on a redacted page); and a font only redacted pages used, which is emptied but
  can stay in the lists of fonts of the pages that stay. Where nearly all of a font's letters
  were taken out and the font was numbered again, Poppler (one PDF reader) can also draw the
  edge pixels of a few letters on the pages that stay with different anti-aliasing at some zoom
  levels (seen at 250 and 300 dpi, not at 100, in a PDF from LibreOffice 24); the letters are the
  same.
- **What a box can't hide:** anything you didn't box, on any page. The length of a black bar from
  Find text is the length of the text under it, so a short name and a long one look different:
  turn on **Black out the whole line** where that matters, and every box is saved from edge to
  edge of the page, at its own thickness, with the other words on its line hidden too (along
  writing that runs down the page, from the top edge to the bottom one, for a box you drew as for
  one Find text made; a box on writing that runs both ways is saved both ways; where Usugami
  can't tell which way the writing runs, as in a scan with no text, from left to right, so a box
  along a column of such a scan still shows how long it is). A box from Find text is as tall as
  the font says its letters are, so in writing with very tall or deep strokes (Urdu in Nastaliq,
  Khmer, Tibetan) a stroke can reach out of the box: check such a box and draw a bigger one where
  needed.
- **Your original file isn't changed.** Redact PDF saves a new PDF. Share that one, and delete the
  original yourself if nobody should find it.
- **Find text** finds text the PDF stores as text, and what comments say (a comment that has it
  gets a box over it, only a small one at the corner of a highlight or drawing, so it goes with its
  page). It also reads what a page holds without showing it: the author of a comment, the address
  or script of a link or button, and the values of form fields, hidden ones and barcodes too. Each gets a box, so its page is redacted; a page that
  already has boxes over its text gets one small box more for all of them. It can't find words in
  scans or photos (draw boxes over those yourself). When a page has text it can't read as letters,
  it tells you which pages to look through yourself. It may also miss a word whose letters are
  set wide apart, a word that starts on one page and ends on the next, and text in PDFs whose
  text doesn't copy out correctly, such as some PDFs in Hindi and other scripts with joined
  letters. Chinese, Japanese and Korean are found as they are written: across
  the end of a line, down the page, with or without the space in a name, and in full-width or
  half-width letters. Always look through the pages before you save.
- A digital (certificate) signature in the PDF no longer matches once anything is redacted, so
  what it says of the signer (name, reason, certificate) is removed too.

</details>

<details>
<summary><b>What can't PDF to EPUB and PDF to Word do?</b></summary>

A PDF says where each letter goes on a page, not which lines make a paragraph, a heading or a
table. PDF to EPUB and PDF to Word work that out from the page, so the e-book or document holds the
PDF's text and pictures, not its look, and it has limits:

- **Drawings aren't carried over.** Charts, diagrams and other drawings made of lines and shapes are
  left out, and their labels may come in as text. Pictures, such as photos, do come over.
- **Not the page's look:** colours, the exact fonts and the page's layout aren't kept. A Word
  document gets Times New Roman, Arial or Courier New, by the kind of typeface the PDF used.
- **Tables:** a table whose rows line up comes over as a table. Where that isn't certain, its rows
  become paragraphs, each row's cells one after another, so a table may come out as lines of text.
  In Word, a table of more than 63 columns becomes paragraphs.
- **Headers, footers and page numbers** repeated on the pages are left out, in a PDF of 4 pages or
  more, and a note says so. A heading that starts each page at the same place, such as
  "Question 1", "Question 2", is taken for a header and left out too: check such a document
  against the PDF.
- **Headings** are found by their size, at most three levels. A paragraph cut by a page's end is
  joined again only where that is certain; otherwise it stays two.
- **Form fields and comments:** their text isn't included, and a note says so; Flatten PDF first
  to include what the pages show of it. A page that went in as a picture shows them.
- **Left out with no note:** text tilted on the page, such as a watermark or a stamp (text running
  up or down the page is kept); blank pages; pictures smaller than 8 points a side; a picture
  covering nearly the whole of a page that has text, such as the scan under a scanned page's text
  layer, or a background; the same picture at the same place on half the pages or more, such as a logo
  in a header; and stencil masks (a shape filled with a colour).
- **Links:** a link to a web page, an e-mail address or a phone number (an http, https, mailto or
  tel address) is a link in the e-book and a blue, underlined hyperlink in Word, on the words it
  covers. A full stop or comma right after it, and a bracket or quote around it, stay out of it.
  Links that jump to another place in the PDF, such as a contents page's, stay plain text, and so
  do links to anything else (a script, a file), hidden links, links over pictures, links on pages
  read with text recognition and a link whose box covers more than half the page. Where a PDF draws
  a link's box off its words, the link covers the letters under the box, so it can start or end
  inside a word.
- **Japanese or Chinese written down the page** comes out across the page, in reading order.
- **Scanned pages** (Usugami and Usugami OCR) are read with text recognition, whose paragraphs and
  tables are rougher than those of a PDF's own text. A page it finds no text on, or fails on, goes
  in as a picture of itself, and a note names it. Usugami Lite puts every scanned page in as a
  picture.
- **A very large scan** needs free storage of about its own size plus 256 MB beyond the copy
  Usugami makes of it when you pick it. Otherwise Usugami stops and says there isn't enough free
  storage: free up some space, or choose fewer pages.

</details>

<details>
<summary><b>What can't Translate PDF do?</b></summary>

Translate PDF (in Usugami.apk) keeps each page as a picture and writes the translation over the
original text. That keeps the page's look, but it has limits:

- **It is machine translation**, made on your phone by Google's ML Kit, and it makes mistakes: in a
  test it turned "six heures trente" (half past six) into "six minutes". It can also leave a
  sentence in the original language, which the notes under the result don't mention. Check
  anything that matters against the original.
- **Names and some numbers can change.** The translator can change names of people, companies and
  places: in a test, Claire Delorme became Delicate and Atelier Lumière became WORKSHOP. It can
  also change a lone number or year (Hindi wrote 1987 as 1 9 87), numbers in groups of three
  (412 678 903), a code joined to a word by an apostrophe (l'INV-2026-0412), and a web address
  whose path isn't in Latin letters. Check names and numbers in the result.
- **Codes are held back from the translator.** When it changes a code, a reference, a postcode, an
  IBAN or BIC, a phone number or an e-mail or web address, the sentence is translated again with
  that item held back, then put back as written. The words right around it then have less context
  (No. INV-2026-0412 became Nein. INV-2026-0412). If the translator keeps losing the item, the
  sentence is translated as before, and the item may come out changed.
- **Only the translation is text.** Everything left as it was, such as a number or a name on its
  own, is part of the picture, so it can't be selected or searched any more.
- **Only the phone's own font.** The translation is drawn in the phone's sans-serif font, bold
  where the original was bold. Italic and the original typeface aren't kept.
- **The text is set ragged**, never justified, with tighter line spacing than many originals, and
  a paragraph's indented first line isn't kept. A translation much longer than its original is set
  smaller, a single line down to about 55 %, so paragraphs next to each other can come out in
  different sizes; a shorter one leaves a gap. A translation grows only where the page around it
  is clear, never over a box, a line, a frame, a photo or a chart; a short label in a form,
  translated much longer, can run on under its line.
- **Very short labels** are translated without context: in a form, "Fait à" and "le" became "In"
  and "the", and the date hint JJ became AA.
- **A contents page** keeps its leader dots inside the translated lines, so the page numbers no
  longer stand in a straight column.
- **Right-to-left pages aren't mirrored.** Arabic, Hebrew, Persian and Urdu translations read right
  to left within each paragraph, but columns stay where they were, and short lines such as a
  greeting stay in their place on the left. Codes and numbers kept in them read left to right.
- **Narrow columns,** such as a CV's sidebar: a paragraph that ends a sentence at a line's end
  before a line starting with a capital, or a fragment with no full stop, is translated in pieces.
  Two lines of labels or of an address that end at about the same place, with a sentence under
  them, can be translated together.
- **Links, form fields and comments aren't kept.** What the page shows of them is in the picture,
  and a filled-in field's text is translated with the rest of the page.
- **Turned and tilted text is left as it is:** text turned more than a little (about 10 degrees),
  upside down or running down the page, such as a stamp, a watermark or vertical Japanese. Where
  such a stamp lies over a paragraph that is translated, the part over its lines is painted out
  with them.
- **Over a photo or a colour gradient**, the patch under the translation is blended from what is
  around it, and can show streaks.
- **A footnote number** raised after a word stays where it was, in its original small type, and
  the translation is drawn over the paragraph without it, so the number can sit inside or over a
  translated word. After a word of one or two letters or a short number (m², 10⁶), it is read as
  part of the text.
- **A clause's number** (3.1) stays as it was, in the original typeface, with the translation
  beside it. A one-line clause whose translation is longer is set smaller instead of wrapping.
- **Light grey text**, such as a form's small hint, can come out black: when its grey has less
  than 3:1 contrast with the paper, the translation is drawn black.
- **Scanned pages** are read with text recognition, so their translation is never bold, grey small
  print comes out black and near body size, sizes are estimated and can differ between
  neighbouring blocks, a code or a phone number text recognition misread comes back as it was
  read, and a letter it missed can stay visible. On a tilted photo of a page, a rule next to a
  translated line can be painted over, and grey smears can appear behind lines near other tilted
  text. A scanned page in a language text recognition can't read (it reads the Latin alphabet,
  Hindi and Marathi) is left as it was.
- **If Android clears Usugami's cache** to free space while the new PDF is being written, the run
  fails: start it again.

</details>

<details>
<summary><b>Where are my PDFs saved?</b></summary>

Nowhere until you choose. When a PDF is ready you can:

- **Save to Downloads** (Android 10 and newer): it appears in the Downloads folder of your Files app.
- **Save as…**: choose any folder, on any Android version.
- **Share** it to another app, or **Open** it in a PDF viewer.

Several PDFs at once (from Split PDF, or one PDF per image) can also go into one **ZIP** file, to
share or save with **Share or save as ZIP**. The PDFs go in exactly as they are. The images and
text files PDF to images or text makes, and the e-books and Word documents of PDF to EPUB and PDF
to Word, are saved and shared the same way, under their own names and types.

Until you save or share it, the PDF stays in Usugami's private storage and is cleaned up
automatically. Every file you save also shows under **Recent files** on Home, to open or share
again.

</details>

<details>
<summary><b>How much storage does Usugami use?</b></summary>

Usugami takes about 19 MB to download, most of it the translation engine, and about 37 MB on the
phone, because Android unpacks the engine when it installs the app. Usugami Lite takes about
5.0 MB, and Usugami OCR about 16 MB, since its recognition engine and models are inside (from
Google Play its download is smaller, as Google Play leaves out what your phone doesn't need). A file
you open in the reader is copied into Usugami's cache while it is open, so a very large one needs
that much free storage.
While you work, Usugami keeps temporary copies of your files in its cache and deletes them
automatically; you can also clear it in Settings → Apps → Usugami → Storage. In the main edition,
each language pack Translate PDF downloads takes about 45 MB in Usugami's own storage, until you
delete it under Language packs on the tool's screen; the text-recognition models are stored and
managed by Google Play services, not by Usugami.

</details>

<details>
<summary><b>How do I make Usugami my PDF app, or stop it being that?</b></summary>

Open a PDF from the Files app, a mail app or a chat, choose **Usugami** in the "Open with" list and
tap **Always**: from then on PDFs open in Usugami's reader. The same goes for Word, Excel,
PowerPoint and EPUB files. **Open with another app**, in the reader's More menu, still offers your
other apps.

To stop it, go to the phone's **Settings → Apps → Usugami → Open by default** and tap **Clear
defaults** (the names differ a little between phones). Android then asks again the next time you
open such a file.

</details>

<details>
<summary><b>Will Android's new developer verification stop me installing Usugami?</b></summary>

Not today. On certified phones with Android 8 or newer, Google's developer verification checks
that an app comes from a developer who has registered the app's name and signing key with Google.
As of December 2026 it is enforced only for installs from some app stores, in Brazil, Indonesia,
Singapore and Thailand; it doesn't apply to APK files downloaded from GitHub, or to installs
through F-Droid or Obtainium, so you can install Usugami as described above. Usugami from Google
Play isn't held back by it either.

Google has said that from January 2027 it will extend the checks, over several months, to all
countries and all the ways of installing an app. If a check ever stops an APK from this page,
Android's setting for apps from unverified developers (in Developer options: a one-time setup with
a one-day wait) still lets you install it, and so does installing from a computer with adb. Google
keeps the current rules at
[developer.android.com/developer-verification](https://developer.android.com/developer-verification).

</details>

<details>
<summary><b>Does Usugami put a watermark on my PDFs?</b></summary>

Not unless you turn it on. The **Usugami watermark** switch at the top of the result screen, above
Open, Share and Save, is off at first. If you'd like to support Usugami, turn it on: a small
"Usugami" with the app's logo goes in the bottom-right corner of each page, and the arrow on the
switch sets its size and opacity. Turn it off again and the mark comes off the PDFs you just made;
Usugami remembers your choice. This is separate from **Add watermark**, which writes your own text across the pages.

The mark is drawn, not written as text, so it doesn't turn up when you search or copy the PDF's
text. A digitally signed PDF keeps its signatures: the mark is added after the signed part, as
signed PDFs take later changes, and taking it off gives back the PDF exactly as it was signed.
Signature checkers show the mark as a change made after signing, and a PDF certified to allow only
form filling or comments may show its certification as broken. A PDF whose certification allows no
changes at all gets no mark, and Usugami says so.

</details>

<details>
<summary><b>Is it really free? Can I use it at work?</b></summary>

Yes. Usugami is free and open source, with no ads or paid features. You can use it for any purpose,
including commercial work. See [License](#license).

</details>

## Build from source

<details>
<summary><b>Requirements, commands and signing</b></summary>

You need JDK 17 or newer (Android Studio's bundled JBR works; CI uses Temurin 21) and the Android
SDK, with its location in `local.properties` (`sdk.dir=...`; Android Studio creates it).

Usugami OCR also needs its text-recognition engine's source, Tencent's ncnn, which is a git
submodule, and the Android NDK 28.2.13676358 with CMake 3.22.1 to build it (Android Studio's SDK
Manager installs both, or `sdkmanager "ndk;28.2.13676358" "cmake;3.22.1"`). Gradle wants the NDK
even when you only build Usugami or Usugami Lite, and downloads it by itself if it's missing; those
two editions don't need the submodule or CMake.

```sh
git clone --recurse-submodules https://github.com/Nath-Goa/usugami.git
# or, in a clone you already have:
git submodule update --init third_party/ncnn
```

```sh
./gradlew :core:test                    # PDF engine unit tests (JVM)
./gradlew :app:assembleStandardRelease  # Usugami
./gradlew :app:assembleLiteRelease      # Usugami Lite
./gradlew :app:assembleOcrRelease       # Usugami OCR
./gradlew :app:connectedStandardDebugAndroidTest  # device tests (phone or emulator)
./gradlew :app:connectedLiteDebugAndroidTest
./gradlew :app:connectedOcrDebugAndroidTest
```

The APKs end up in:

- `app/build/outputs/apk/standard/release/app-standard-release.apk`
- `app/build/outputs/apk/lite/release/app-lite-release.apk`
- `app/build/outputs/apk/ocr/release/app-ocr-release.apk`

The three editions are product flavors (`standard`, `lite` and `ocr`, dimension `edition`). Usugami
and Usugami OCR have the same application ID; Usugami Lite adds `.lite` to it, so it is an app of
its own. Without a signing key, release builds come out unsigned
(`app-<flavor>-release-unsigned.apk`). To sign them, set these environment variables:

```sh
USUGAMI_KEYSTORE_PATH=/path/to/release.keystore
USUGAMI_KEYSTORE_PASSWORD=...
USUGAMI_KEY_ALIAS=...
USUGAMI_KEY_PASSWORD=...
```

or create a `keystore.properties` file in the project root (it is git-ignored):

```properties
storeFile=/path/to/release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

APKs you sign with your own key can't update the official ones, and the other way round.
[docs/TESTING.md](docs/TESTING.md) explains how Usugami is tested.

Release builds are shrunk and obfuscated by R8. Each release also has a `mapping-<version>.zip`
with the three editions' R8 mapping files, for turning stack traces in crash reports back into
readable code.

Each release has `Usugami-ocr.aab` as well: Usugami OCR as an Android App Bundle, the file
[Usugami on Google Play](https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami)
is made from (`gradlew :app:bundleOcrRelease`). It is signed with the same key as the APKs and
carries its own R8 mapping and native debug symbols, which Google Play reads. Google Play then
signs the app it delivers to phones with its own key.

Usugami OCR's and Usugami Lite's release builds are reproducible: the same commit gives the same
APK byte for byte, wherever and by whoever it is built (apart from the signature). This is how
F-Droid can ship the APKs signed by the developer; see *Reproducible builds and F-Droid* in
[CONTRIBUTING.md](CONTRIBUTING.md).

</details>

## Project structure

```text
app/                  Android app (Kotlin, Jetpack Compose, Material 3)
  src/main/           shared code: screens, the reader, PDF tools, Word, PowerPoint, Excel and
                      EPUB conversion, OCR text layer, saving, sharing and printing, Recent
                      files, app shortcuts, and PDF to EPUB and PDF to Word (PdfToDocument.kt,
                      with DocumentPictures.kt for the pages' pictures, PageLineReader.kt and
                      ScannedLines.kt for the lines of a page or a scan, which Translate PDF
                      shares, and PdfToDocumentOptions.kt for the tools' choices)
  src/standard/       Usugami: text recognition with Google ML Kit through Google Play services,
                      and Translate PDF (ML Kit's translation, the pages written again, and
                      NoConnections.kt, which keeps the app's own process off the network)
  src/lite/           Usugami Lite: no text recognition
  src/ocr/            Usugami OCR: built-in, open-source text recognition (PaddleOCR's models
                      in assets/ocr, and the pipeline that runs them)
  src/androidTest/    device tests (src/androidTestStandard: Google ML Kit's text recognition;
                      src/androidTestOcr: Usugami OCR's)
core/                 plain-Kotlin PDF engine with JVM unit tests: PDF writer, page layout,
                      JPEG/PNG handling, metadata removal, compression sizing, page ranges,
                      where stamps, signatures and Annotate's additions go on a page, the
                      Word and PowerPoint helpers (units, colors, list numbers), the Excel
                      helpers (number, date and time formats, cell references, pages,
                      headers and footers), the EPUB helpers (links, HTML characters,
                      simple CSS), font subsetting, the letters a font keeps and the order of
                      its glyphs and codes for Redact PDF, the Recent files list,
                      Usugami OCR's post-processing (text boxes, reading order, decoding),
                      finding a page on a photo and where its corners go to crop it, the
                      page looks with their CCITT G4 and grey JPEG encoders, the reader's
                      zoom and text selection, page images and text for PDF to images or
                      text, crop boxes and pages per sheet, where an ID card's sides go,
                      Document info's metadata reader and writer, Black and white's
                      colour maths, Translate PDF's helpers (lines grouped into
                      paragraphs, what is worth translating, a translation fitted into its
                      place, the colours of paper and ink, the size of a page's picture),
                      and PDF to EPUB and PDF to Word's document whose text flows: a
                      page's lines made into headings, lists, tables and paragraphs, with
                      running headers and footers left out (FlowDocument.kt, FlowBuilder.kt),
                      the web links it keeps on their words (WebLinks.kt), and its EPUB and
                      Word writers (EpubWriter.kt, DocxWriter.kt, FlowWriting.kt)
ocr-native/           Usugami OCR's native library: ncnn built from source with a small JNI
                      bridge (only the ocr edition contains it)
tools/                validate_pdfs.py (checks output with independent PDF tools),
                      make_ocr_font.py (builds the OCR font), make_ocr_models.py (converts
                      Usugami OCR's models), make_ocr_test_fixtures.py, make_office_fixtures.py
                      (the made-up Word and PowerPoint test files), make_gray_fixtures.py
                      (Black and white's JPEG 2000 and CMYK JPEG test pictures),
                      google_notices.py
third_party/          ncnn (git submodule) and the license notices that Google ships in its
                      libraries
docs/                 testing guide, badges, screenshots, icon
fastlane/             Usugami's store texts and graphics for F-Droid (src/lite/fastlane: Usugami
                      Lite's texts, which replace them for that app)
.fdroid.yml           F-Droid's build recipe for Usugami (fdroid/: Usugami Lite's)
.github/              CI, release and F-Droid check workflows
```

The PDF tools use [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android);
text recognition in Usugami uses [Google ML Kit](https://developers.google.com/ml-kit/vision/text-recognition/v2),
and so does Translate PDF ([ML Kit's translation](https://developers.google.com/ml-kit/language/translation));
text recognition in Usugami OCR uses [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR)'s models run by
[ncnn](https://github.com/Tencent/ncnn).
Word, PowerPoint and Excel files and EPUB books are read with Android's own XML parser and drawn
with its built-in PDF writer, so they need no extra library.

## Contributing

Bug reports and pull requests are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md). Questions and ideas go
to [Discussions](https://github.com/Nath-Goa/usugami/discussions). Usugami
won't accept ads, tracking, or features that send your files or anything about you anywhere. To
report a security problem privately, see [SECURITY.md](SECURITY.md).

## License

Usugami is free software: you can redistribute it and/or modify it under the terms of the
[GNU General Public License](LICENSE), version 3 or (at your option) any later version.
Copyright (C) 2026 Nathan Kumtakar.

Because text recognition and Translate PDF in the main edition use Google ML Kit, which isn't open
source, the license includes an [additional permission](LICENSE-EXCEPTION.md) (GPL section 7) that
allows combining Usugami with Google ML Kit and Google Play services libraries. Usugami Lite and
Usugami OCR contain no Google libraries.

You may use Usugami for any purpose, including commercial use. If you share Usugami or a modified
version of it, the GPL applies: you must make the source code available under the same license.
Components by others are listed, with their licenses, in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Acknowledgements

- [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) by Tom Roush and contributors, a
  port of [Apache PDFBox](https://pdfbox.apache.org/), for reading and writing PDFs.
- [Google ML Kit](https://developers.google.com/ml-kit) for on-device text recognition and
  translation.
- [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) by PaddlePaddle for the PP-OCRv5 models and
  [ncnn](https://github.com/Tencent/ncnn) by Tencent for running them, in Usugami OCR.
- [Noto Sans and Noto Sans Devanagari](https://fonts.google.com/noto), from which Usugami's
  invisible OCR font is made.
- [Reorderable](https://github.com/Calvin-LL/Reorderable) by Calvin Liang, for drag-to-reorder.
- [Jetpack Compose](https://developer.android.com/compose) and the AndroidX libraries.
- Badge artwork: "Get it on GitHub" from [Kunzisoft/Github-badge](https://github.com/Kunzisoft/Github-badge)
  (CC BY-SA 3.0, based on the F-Droid badge by flocke), the Obtainium badge from
  [Obtainium](https://github.com/ImranR98/Obtainium) (GPL-3.0), and Google's "Get it on Google Play"
  badge, used under Google's badge guidelines. See [docs/badges](docs/badges/README.md).

Usugami is not affiliated with or endorsed by Google, Microsoft, GitHub or Obtainium. Android,
Google Play and the Google Play logo are trademarks of Google LLC.
