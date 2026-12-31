# Usugami

Scan a document, fill in and sign a form or make a PDF smaller to email. Usugami works on your
Android phone. Your files stay there. No ads, tracking or account.

*Usugami* (薄紙, oo-soo-GAH-mee) is Japanese for “thin paper”. Before 1.2.0 it was called PDFer.

[![Latest release](https://img.shields.io/github/v/release/Nath-Goa/usugami?label=latest&logo=github)](https://github.com/Nath-Goa/usugami/releases/latest)
[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](LICENSE)
[![CI](https://github.com/Nath-Goa/usugami/actions/workflows/ci.yml/badge.svg)](https://github.com/Nath-Goa/usugami/actions/workflows/ci.yml)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)

## Download

<a href="https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami"><img src="docs/badges/get-it-on-google-play.png" alt="Get it on Google Play" height="80"></a>
<a href="https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami.apk"><img src="docs/badges/get-it-on-github.png" alt="Get Usugami on GitHub" height="80"></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.nath_goa.usugami%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FNath-Goa%2Fusugami%22%2C%22author%22%3A%22Nath-Goa%22%2C%22name%22%3A%22Usugami%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EUsugami%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%226F%3A4F%3A23%3AAD%3AE0%3A3E%3A63%3A6A%3A7C%3AC3%3A68%3A16%3A89%3A44%3AD0%3ACC%3AFC%3A81%3A32%3AEF%3A34%3AC5%3A0B%3AC5%3AA4%3A6B%3A0C%3AA4%3ACB%3ABD%3AF4%3AED%5C%22%7D%22%7D"><img src="docs/badges/badge_obtainium.png" alt="Get it on Obtainium" height="80"></a>

### Which edition?

You need Android 8.0 or newer. Usugami and Usugami OCR need an ARM phone. All three have the
same [tools](#features) apart from text recognition and translation.

| | **Usugami** (recommended) | **Usugami Lite** | **Usugami OCR** |
|---|---|---|---|
| Download | **[Usugami.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami.apk)** | **[Usugami-lite.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-lite.apk)** | **[Usugami-ocr.apk](https://github.com/Nath-Goa/usugami/releases/latest/download/Usugami-ocr.apk)** |
| Choose it if | You're unsure which APK to take, or you want [Translate PDF](#translate-pdf). | You want the smallest app and don't need either feature. | You want searchable scans without Google Play services or a download. |
| Text recognition | Google Play services downloads the models as needed. | None | [Built in](#how-usugami-ocr-reads-text) |
| Translate PDF | Yes, after a pack download | No | No |
| Internet permission | Yes, for language packs | No | No |
| Downloads | [![Usugami downloads](https://img.shields.io/github/downloads/Nath-Goa/usugami/Usugami.apk?logo=github&label=all%20versions)](https://github.com/Nath-Goa/usugami/releases) | [![Usugami Lite downloads](https://img.shields.io/github/downloads/Nath-Goa/usugami/Usugami-lite.apk?logo=github&label=all%20versions)](https://github.com/Nath-Goa/usugami/releases) | [![Usugami OCR downloads](https://img.shields.io/github/downloads/Nath-Goa/usugami/Usugami-ocr.apk?logo=github&label=all%20versions)](https://github.com/Nath-Goa/usugami/releases) |

**[Usugami on Google Play](https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami)**
is **Usugami OCR**. Tap **Install** and Play handles updates. Releases can arrive later after
review. **Play signs its copy with a different key.** It and the main or OCR APK can't update or
install over each other. See [Install](#install) before switching.

The GitHub and Obtainium badges above are for **Usugami.apk**. On Android 8.0 and 8.1,
[add it to Obtainium by hand](#automatic-updates-with-obtainium). The
[latest release](https://github.com/Nath-Goa/usugami/releases/latest) lists file sizes and
`SHA256SUMS.txt` for [checking your download](#verify-your-download). Choose an APK to install.
`Usugami-ocr.aab` is the bundle for Google Play and the mapping ZIP is for crash reports.

**F-Droid** offers Usugami (Usugami-ocr.apk) and Usugami Lite through the project's own repository.
Open [nathank.me/usugami](https://nathank.me/usugami/) in F-Droid, Droid-ify or Neo Store, or
add the repository by hand in **Settings → Repositories → +**.

- Address `https://nathank.me/usugami/fdroid/repo`
- Fingerprint `8D92FFB46DB5C052B334438D8E012974D3969A27EACFF4AEEE687B99A4760DA8`

These are the same signed APKs as on GitHub and [Obtainium](#automatic-updates-with-obtainium).
The builds are [reproducible](https://f-droid.org/docs/Reproducible_Builds/). A listing in the
main F-Droid repository is planned.

## What's new in 4.6.0

Redact PDF has a **Find ID numbers** button that lists the Aadhaar, PAN, GSTIN and Indian mobile
numbers in a PDF, for you to pick which ones get a box. **Open** on a protected copy now asks for
its password and shows the copy in Usugami's own preview. See the [changelog](CHANGELOG.md).

## Screenshots

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4_home.png" width="200" alt="Usugami home screen with search and its tools in sections">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5_editor.png" width="200" alt="Arranging images before making a PDF">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6_convert.png" width="200" alt="Options for creating the PDF">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7_tools.png" width="200" alt="One of the PDF tools">
</p>

## Install

1. Pick an APK under [Download](#download). Your browser may warn about APK files. Check the
   source before continuing. Open the file from the download notification or **Files → Downloads**
   (**My Files** on Samsung).
2. If Android asks, tap **Settings → Allow from this source** for the browser or file manager,
   then go back. To find it later, search Settings for “Install unknown apps”, or look under
   **Apps → Special app access** (**Apps → ⋮ → Special access** on Samsung).
3. Tap **Install**. Play Protect may offer to scan the APK, sending details to Google. If it
   flags the app as harmful, stop and [report it](https://github.com/Nath-Goa/usugami/issues).
   You can turn **Allow from this source** off again.

**To update**, install the newer APK over the old one or use [Obtainium](#automatic-updates-with-obtainium).
All three APKs have the same signing key. Usugami.apk and Usugami-ocr.apk share the package
`io.github.nath_goa.usugami`. Install either over the other to switch and keep files and settings.
If you don't want the translation packs, delete them in **Language packs** first. OCR keeps
them but can't show or delete them. Lite (`io.github.nath_goa.usugami.lite`) installs alongside either.

**Moving to or from Google Play?** Save what you need to Downloads or another folder, uninstall
the old copy, then install the other. Uninstalling clears settings, Recent files, unsaved work
and language packs. Files saved outside the app stay put. Lite can stay installed.

**Lite 1.5.0** was called “Usugami”. Install Lite separately, save any work in the old app and
uninstall that one. Remove the old Obtainium entry and add Lite again.
**Usugami Offline** became Usugami OCR. Install Usugami-ocr.apk over it and change Obtainium's
filter to `^Usugami-ocr\.apk$`.

Having trouble? See [Questions and troubleshooting](#questions-and-troubleshooting).

## Features

### Scan document and Images to PDF

In **Scan document**, use **Take photo** to open your camera, then tap **Done** on the **Photos**
screen after the last shot. **Upload images** takes you straight from your gallery to cropping.
Usugami looks for the page edges. Drag corners or sides to straighten the page, rotate it or choose
**Whole image**. **Reset** returns to the outline Usugami found.

In **Filters**, choose Original, Lighten, Enhanced (the starting look), Super enhanced, Grayscale,
Black & white or Ink saver. Ink saver hollows out large dark areas. Adjust brightness and contrast
per page or use **Same filter for all pages**. **Save** adds the pages to Images to PDF.

**ID card** puts the front above the back on one sheet at actual size. Photograph or pick each
side, crop it and choose its look. You can skip the back and add it later. The pair moves,
prints and saves as one page.

**Images to PDF** takes JPG, PNG, WebP, BMP, GIF (first frame), HEIC (Android 9+) and AVIF
(Android 12+) from Photos, Files or another app. Long-press and drag to reorder, sort by name,
reverse, rotate, crop or remove pages. Choose Fit, A4, US Letter, US Legal, A3 or A5, the
orientation and margins. Make one PDF or one per image.

**Compress pictures** starts on Recommended (150 dpi). Less keeps 200 dpi and Extreme 100 dpi.
Turn it off for full resolution, including crops, filters and cards. Files can be much larger.
Location, camera details and motion-photo videos are removed either way. Turn on
**Make text searchable (OCR)** to read the [original images](#how-usugami-ocr-reads-text).

### Documents to PDF

Choose files in **Documents to PDF** to open their converter. With mixed types, Usugami takes
the most common kind and names those left out. You can also use **Save as PDF** in the reader.

Documents remember their own **Compress pictures** switch and level, separately from images
and scans. With compression off, Usugami strips metadata from suitable JPEGs without encoding
them again and stores other supported pictures losslessly.
**A crop in a document can leave the whole picture in the PDF.**
Remove private areas from the picture before putting it in the document.

- **Word to PDF** turns .docx files into searchable PDFs with styles, lists, tables, pictures,
  page sizes, headers, footers, footnotes and endnotes.
- **PowerPoint to PDF** makes one page per visible .pptx slide, with backgrounds, text, shapes,
  pictures and tables. Check charts and diagrams. Animations and speaker notes are left out.
- **Excel to PDF** prints visible .xlsx sheets with formatted values, pictures and print settings.
  Choose paper size, orientation, column fitting and gridlines. Formulas use the saved values.
- **EPUB to PDF** puts the cover and chapters on A5 or A4 pages with the contents as bookmarks.
  It reads EPUB 2 and 3 books without DRM.

Save old .doc, .ppt and .xls files in the newer formats first and remove Office passwords.
Phone fonts and simpler layouts can change line breaks. See [conversion limits](docs/FAQ.md#documents-to-pdf).

### Read and annotate

Open a PDF, Word, PowerPoint, Excel or EPUB file from Home or Android's **Open with** menu.
Documents look as they would when converted. Scroll, pinch or double-tap to zoom and tap the page
count to jump. Links, bookmarks and fields aren't interactive in the reader.

**Find text** ignores case and accents and searches across lines. It stops at 2,000 matches
and, after a full search, tells you how many pages had text it couldn't read. Long-press a
word, drag the handles across pages and tap **Copy** (up to 200,000 characters). For scans,
use PDF to images or text.

For a PDF, the download button in the top bar saves the original to Downloads (Android 10 or
newer) and lists it in Recent files. Use **More** to choose a tool. The download button and, in
**More**, **Share** (the original), **Print** and **Open with another app** disappear while you
have unsaved changes.

**Annotate** adds text, drawings, highlights, shapes and pictures on top. Move or resize them
with handles or buttons, then use **Undo** or **Redo** as needed. **Save PDF** makes a copy
you can share. The original text stays searchable under a filled shape. Use
[Redact PDF](#redact-pdf-protect-pdf-and-document-info) to remove it.

### Organize pages

- **Split PDF** by tapping previews or typing `1,3,5-8`. Combine the selection, enter separate
  ranges like `1-3;5;7-9`, split at fixed intervals or save each page separately. Filenames include
  page numbers, as in `Report_p3-5.pdf`, unless you give a single combined PDF a new name.
- **Merge PDF** joins files in your order or by name. Switch to page mode to move, rotate or
  remove individual pages first.
- **Reorganize PDF** lets you drag pages or move them with buttons. Select pages to turn or
  delete, keeping at least one. Add a blank page or another PDF after the selection or at the
  end. **Undo** takes back one change at a time. Pages you delete here or leave out of Merge PDF
  are gone from the saved file, along with any text, pictures, fields and bookmarks unique to them.
- **Page layout** crops all or selected pages by the same proportions. Cropping only hides the
  edges. Use **Redact PDF** to remove content for good.
  **Pages per sheet** fits 2, 4, 6 or 9 pages on A4 or US Letter with an optional border.
  Text stays selectable. Forms and comments print as shown, but fields, links and bookmarks stop working.

### Compress, fill in and sign

**Compress PDF** reduces pictures while keeping text selectable and drawings sharp. Choose Less,
Recommended or Extreme, or set **Target size** for all files or each separately. Pick 1, 2, 5 or
10 MB or type a limit down to 0.001 MB. A 1 MB limit means fewer than 1,000,000 bytes.

If the PDF already fits, Usugami keeps it as it is unless another change is needed.
Otherwise it tries picture settings from the original until a copy fits. If none fits, it reports
that and gives you the smallest copy it found. A watermark can put it over the limit again.
**Black and white** turns colours to gray and reports pages still partly in colour. If compression
saves no space, Usugami keeps the original unless another change, such as removing a password
or a previous mark or turning the PDF gray, requires a new file.

**Fill PDF form** highlights the fields you can fill in on standard PDF forms (AcroForms): text,
check boxes, radio buttons, drop-down lists and list boxes. Tap one on the page or choose it from
the list. The saved copy stays editable. If the form has fields Usugami can't fill in, such as
read-only fields, password fields, signatures and buttons that add a photo, it says how many. For
a flat scan, use Annotate. For XFA, ask for a standard form.

**Flatten PDF** makes answers, comments, highlights, drawings and stamps part of the page.
Links still work. Fields it can't draw stay editable to preserve their text. It skips files with
nothing to flatten. Read about [XFA and signed files](docs/FAQ.md#forms-and-signatures) first.

**Add page numbers** at the top or bottom, left, centre or right, in three sizes. Skip pages
like `1-2,5`. Skipping a cover leaves the next page numbered 2. In a batch, Usugami skips those
page numbers in each PDF and leaves out any file with no pages left to number.

**Add watermark** writes your text diagonally across every page. Preview the first page and
choose from five colours and three opacity levels. The phone needs a font for the text.

**Sign PDF** lets you draw in black or blue, choose a page, move and resize the signature.
You can reuse it while Usugami is open, or turn on **Keep my signature on this phone** to have it
next time. Anyone who can open Usugami on your phone can then use it. Turn the switch off or use
**Delete saved signature** in Settings to delete it. Sign PDF adds a picture of your handwriting.
It doesn't certify the PDF. An existing certificate signature won't be valid in an edited or flattened copy.

### Redact PDF, Protect PDF and Document info

**Redact PDF** removes the contents under boxes by saving affected pages as pictures with
the boxes painted black. Draw boxes or use **Find text** to box matches throughout the PDF.
Tap a box to move, resize or delete it. Check every page, including those named as unreadable.
Search can miss words and can't read photos or scans. A tall stroke may extend past a box.

**Find ID numbers** lists the Aadhaar, PAN, GSTIN and Indian mobile numbers in the PDF's text,
comments, links and form fields. The likelier ones start ticked and the rest are under
**Might be**; the [FAQ's table](docs/FAQ.md#what-does-find-id-numbers-look-for) says which is
which. Nothing gets a box until you tap **Add boxes**, and nothing is removed until you redact.
It can miss numbers and doesn't look for names, so check every page. It uses fixed rules on your
phone, with no AI model and no connection.

Usugami asks the keyboard not to learn your search words. If the original filename contains
what you searched for, the new file defaults to `Redacted_PDF.pdf` unless you type another name.

**Black out the whole line** extends each box along the writing, covering neighbouring words
too. It doesn't increase the box's thickness. On scans it extends horizontally, so a vertical
box can still give away the length of a name.

Pages without boxes can retain hidden content and shared fonts can give away letters or their
order. **Save every page as a picture** avoids those font traces. The file gets bigger and
loses selectable text, working links and editable fields throughout. Both switches are off
again for the next PDF. When a font still holds traces, the result says so above Share and
Save, and can redo the redaction with every page as a picture. Check the
[redaction limits](docs/FAQ.md#redact-pdf) before sharing.
**Share the new PDF. The original stays intact.**

**Protect PDF** saves a copy that needs a password to open, encrypted with AES-256. One password
covers every PDF you add. Anyone with it can open, print and change the PDF and take the password
off again, so send it separately from the file. A short password can be guessed, and Usugami can't
recover a forgotten one. The original stays as it was. **Remove password** saves a copy without
one, once you have opened the PDF with its password. Read [what the password does and doesn't
do](docs/FAQ.md#passwords).

**Document info** shows file size, pages, version, dates and apps used. Edit the title, author,
subject or keywords. **Remove all info** also clears dates, app names and hidden metadata.
Comments, attachments, form fields and signatures can still identify people.

### Convert from PDF

Tap previews, type page numbers and ranges, or leave the field empty for all pages.

**PDF to images or text** saves each page as JPG or PNG at 100, 200 or 300 dpi (less for very
large pages), including visible forms and comments. Or get one .txt file in reading order.
You can save or share it, but **Copy** won't work above 200,000 characters.
Flatten first to include visible answers and comments in text exports.

<a id="pdf-to-epub"></a>

**PDF to EPUB** makes a reflowable EPUB 3 book. Bookmarks or headings become the contents.
The title and author carry over. A missing title defaults to the filename.

<a id="pdf-to-word"></a>

**PDF to Word** makes an editable .docx with heading styles, lists, tables and pictures.
The PDF's title and author carry over here too. Page size follows the PDF's first page within
Word's limits.

Both rebuild paragraphs and keep web, email and phone links on the words they cover.
They can miss repeated headings or turn tables into lines of text. Exact layout, colours,
fonts and line drawings such as charts are lost. See [what gets left out](docs/FAQ.md#pdf-to-epub-and-word).

**Read pages without text** starts on for text, EPUB and Word exports where
[OCR is available](#how-usugami-ocr-reads-text). If recognition fails on a page or finds no text,
the page goes into EPUB and Word as a picture and adds no text to .txt. The same goes for
scans in Lite or with the switch off. Check the notes for pages or pictures that couldn't be read.

<a id="translate-pdf"></a>

**Translate PDF** is in Usugami.apk only. Choose the source if detection fails and a different
target from 59 languages. English is built in. With your approval, Android downloads each
other language pack from Google once (about 40 MB each). Translate offline after that.
**Language packs** lists and deletes packs.

The translation is selectable text over a picture of each page. Unchanged text stays in the
picture. Scans need recognition first, limited here to Latin script, Hindi and Marathi.
If other pages have text to translate, Usugami leaves unreadable scans as they are and
lists them in the notes.
Check names, numbers and skipped passages against the original. Read the
[translation limits](docs/FAQ.md#translate-pdf) and [system log warning](#privacy).

### Everywhere

- Search Home by task, such as “sign a form”. **Share** files to Usugami to open Images to PDF,
  a document converter or **Choose a tool** for PDFs. In a mixed share, the most common type
  wins, with PDFs first in a tie. Usugami names skipped files and asks before dropping unsaved work.
- **Batch jobs** work in Compress PDF, Add page numbers, Add watermark, Flatten PDF, Protect PDF
  and the four document converters. Set shared options and name each PDF. If one file fails, the
  others continue. The screen stays on during progress.
- **Password-protected PDFs** open with their password. New files made from them have no
  password unless you add one with Protect PDF. Usugami can't unlock PDFs protected by a
  certificate.
- **Open** previews a new PDF or offers apps for other formats. For a copy made with Protect PDF
  it asks for the password first. Share or save one result at a time or use **Save to folder…** or
  **Share or save as ZIP** for several PDFs or images. **Print** sends a PDF to Android's print screen from results, Recent files or the reader.
- **Recent files** shows the last three saves on Home and up to 50 under **See all**. Removing
  entries leaves files alone. Opening or sharing alone doesn't add them.
- Long-press the app icon after first use for Scan document, Images to PDF, Merge PDF and Compress PDF.
- Choose English, French, Spanish, Hindi, German, Brazilian Portuguese, Indonesian, Italian or
  Arabic on first launch or in Settings. Arabic screens read right to left. Android 13+ also
  offers app languages. **Appearance** follows the phone or stays Light or Dark.
- Choose **Tell us what's missing** in Settings, or **Ask for this tool** after an empty search.
  Edit the draft in your [email app](mailto:support@usugami.com) or on
  [GitHub Discussions](https://github.com/Nath-Goa/usugami/discussions/categories/ideas),
  which are public. The draft never includes files, form answers, search words or device details.
  Nothing is sent automatically. Leave out private details and files.

## Privacy

Usugami doesn't upload files, images, recognised text or translations. It has no advertising,
tracking, accounts, analytics of its own or in-app purchases. Android gives it the files you
choose, open or share. Your camera app can save the photo you take into Usugami's private
storage. Usugami has no camera permission.

Lite and OCR have no Google code or internet permission. Only Usugami.apk has `INTERNET` and
`ACCESS_NETWORK_STATE`. Android grants both at install time. Android's download manager fetches
translation packs and counts the data against Usugami. Usugami's own process opens no connection.

Google Play services may report ML Kit usage and diagnostics to Google, including identifiers,
device details and languages used. Usugami disables ML Kit's own uploader. See
[Google's disclosure](https://developers.google.com/ml-kit/android-data-disclosure).
For Play installs, Google also reports totals and, from phones sharing diagnostics, crashes and freezes.

**Translate PDF writes the source text and translation to the phone's system log** through
Google's library. Other ordinary apps can't read it, but a bug report or a computer connected
for USB debugging can. Newer entries replace old ones. Avoid translating sensitive text if
that matters to you. Translate PDF's screen says this before you translate. See the
[privacy policy](PRIVACY.md), also in About.

## Verify your download

On Android 9 or newer, open [AppVerifier](https://github.com/soupslurpr/AppVerifier) after
installation. Paste the package name and signing certificate SHA-256 on separate lines.
For **GitHub, F-Droid or Obtainium**, use the pair below. For Lite, change the first line to
`io.github.nath_goa.usugami.lite`.

```text
io.github.nath_goa.usugami
6F:4F:23:AD:E0:3E:63:6A:7C:C3:68:16:89:44:D0:CC:FC:81:32:EF:34:C5:0B:C5:A4:6B:0C:A4:CB:BD:F4:ED
```

For **Google Play**, use this pair.

```text
io.github.nath_goa.usugami
7B:E5:1C:5A:67:E3:F8:12:2F:76:09:55:6B:AC:20:EE:98:A3:7C:FE:03:35:A2:87:33:B3:8F:93:BC:98:F4:5C
```

On a computer (also for Android 8.0 and 8.1), download `SHA256SUMS.txt` from the same
[release](https://github.com/Nath-Goa/usugami/releases) as the APK. Run the checks below
in that folder, substituting the APK's filename. Use the Android SDK build-tools for
`apksigner` and the [GitHub CLI](https://cli.github.com/) for the
[release workflow](.github/workflows/release.yml) attestation.

```sh
apksigner verify --print-certs Usugami.apk
sha256sum -c --ignore-missing SHA256SUMS.txt          # Linux
shasum -a 256 -c --ignore-missing SHA256SUMS.txt      # macOS
Get-FileHash Usugami.apk -Algorithm SHA256            # Windows PowerShell: compare with the file
gh attestation verify Usugami.apk --repo Nath-Goa/usugami
```

The APK certificate SHA-256 digest must be
`6f4f23ade03e636a7cc368168944d0ccfc8132ef34c50bc5a46b0ca4cbbdf4ed`. A name alone proves
nothing. The file checksum must show `OK` or match the release's SHA-256 in PowerShell.

## Automatic updates with Obtainium

Install [Obtainium](https://github.com/ImranR98/Obtainium), open one of these links on your phone
and confirm. They set the APK filter and expected signing certificate for GitHub releases.
**On Android 8.0 and 8.1, add the app by hand instead.**

- [Add **Usugami** to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.nath_goa.usugami%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FNath-Goa%2Fusugami%22%2C%22author%22%3A%22Nath-Goa%22%2C%22name%22%3A%22Usugami%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EUsugami%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%226F%3A4F%3A23%3AAD%3AE0%3A3E%3A63%3A6A%3A7C%3AC3%3A68%3A16%3A89%3A44%3AD0%3ACC%3AFC%3A81%3A32%3AEF%3A34%3AC5%3A0B%3AC5%3AA4%3A6B%3A0C%3AA4%3ACB%3ABD%3AF4%3AED%5C%22%7D%22%7D) (the main edition)
- [Add **Usugami Lite** to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.nath_goa.usugami.lite%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FNath-Goa%2Fusugami%22%2C%22author%22%3A%22Nath-Goa%22%2C%22name%22%3A%22Usugami%20Lite%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EUsugami-lite%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%226F%3A4F%3A23%3AAD%3AE0%3A3E%3A63%3A6A%3A7C%3AC3%3A68%3A16%3A89%3A44%3AD0%3ACC%3AFC%3A81%3A32%3AEF%3A34%3AC5%3A0B%3AC5%3AA4%3A6B%3A0C%3AA4%3ACB%3ABD%3AF4%3AED%5C%22%7D%22%7D)
- [Add **Usugami OCR** to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.nath_goa.usugami%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FNath-Goa%2Fusugami%22%2C%22author%22%3A%22Nath-Goa%22%2C%22name%22%3A%22Usugami%20OCR%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EUsugami-ocr%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%226F%3A4F%3A23%3AAD%3AE0%3A3E%3A63%3A6A%3A7C%3AC3%3A68%3A16%3A89%3A44%3AD0%3ACC%3AFC%3A81%3A32%3AEF%3A34%3AC5%3A0B%3AC5%3AA4%3A6B%3A0C%3AA4%3ACB%3ABD%3AF4%3AED%5C%22%7D%22%7D)

Add only one of Usugami and Usugami OCR because they share a package. Lite can sit beside either.
Leave Play installs to Google Play.

To add by hand, tap **Add app**, enter `https://github.com/Nath-Goa/usugami` as the source
and set **Filter links by regex** to `^Usugami\.apk$`, `^Usugami-lite\.apk$` or `^Usugami-ocr\.apk$`.
In **Expected signing certificate hashes**, paste the [APK fingerprint](#verify-your-download).
Leave that field empty on Android 8.0 and 8.1. Obtainium can't read certificates there and
will refuse to install if you set one.

## Questions and troubleshooting

See the [full FAQ](docs/FAQ.md) for conversion limits, redaction, signed files, storage,
scans and translation. For anything else, [ask a question](https://github.com/Nath-Goa/usugami/discussions/categories/q-a).

### Why does Android say “App not installed” or “package conflicts”?

Check the [signing key](#verify-your-download) and [switching steps](#install) first. A copy
from another source can have a different key. Android also refuses a downgrade. Free some
space and download the latest APK again if the file is incomplete. Android's installation
rules can change. See [developer verification](https://developer.android.com/developer-verification).

### Can I use Usugami without Google Play services?

Yes. Use OCR for searchable scans or Lite if you don't need recognition. In Usugami.apk,
turn off OCR to make the PDF or **Read pages without text** to export existing text.
Translate PDF has only been tried with Play services and needs them to read scans.

<a id="how-usugami-ocr-reads-text"></a>

### Which languages can I make searchable?

Choose **Text language**. English, French, Spanish, German, Portuguese, Indonesian and Italian
share one model. Hindi uses another and also reads English words and numbers. The menu starts
on the app language, or English for Arabic. **Neither engine reads Arabic scans.** Existing
Arabic text in PDFs still works, including for [translation](#translate-pdf).

Usugami OCR runs PaddleOCR's line detector and both readers on the phone, even in flight mode.
OCR reads the original colour crop before compression. See [tips for scans](docs/FAQ.md#scans).

### What if text recognition is stuck downloading?

In Usugami.apk, Play services downloads each model on first use or after removing it. Check
your connection and free storage, update Google Play services and try again in a few minutes.
Your images stay put. Before travelling, try each model you need while online.

### Why won't a translation pack download?

Allow about 45 MB free per installed pack. A lost connection can take a minute to show up.
After two minutes without progress, try again. Unfinished packs are removed, so the next
attempt starts from scratch. Try each language pair and a scan before going offline.

### Where are my files saved?

Until you save, results are temporary. Choose **Save to Downloads** on Android 10 or newer or
**Save as…** to pick a folder on any supported version. Sharing alone doesn't save a copy.
See [storage and Recent files](docs/FAQ.md#storage-and-recent-files).

### How do I make Usugami my default reader or change it back?

Open a PDF from Files, choose Usugami and tap **Always**. To choose again, go to the phone's
**Settings → Apps → Usugami → Open by default → Clear defaults**. Names vary by phone.

### Can I change text already on a page?

Annotate can add text. To edit the words themselves, use [PDF to Word](#pdf-to-word) and a
word processor. For a book that reflows on a small screen, use [PDF to EPUB](#pdf-to-epub).
To remove private words from the PDF, use Redact PDF.

### Will my PDF have a watermark?

Only if you turn one on. **Usugami watermark** on the result screen adds the name and logo
in the bottom right. The arrow adjusts size and opacity. Switch it off to remove it from
the current result and save again. Usugami remembers your choice. See
[watermarks on signed PDFs](docs/FAQ.md#forms-and-signatures).

### Is Usugami free to use at work?

Yes, including for commercial work. There are no paid features. See [License](#license)
if you plan to distribute the app.

## Build from source

Use JDK 17 or newer, the Android SDK (`sdk.dir` in `local.properties`) and NDK 28.2.13676358.
Gradle can download the NDK. OCR also needs CMake 3.22.1 and the ncnn submodule. In an existing
clone run `git submodule update --init third_party/ncnn`.

```sh
git clone --recurse-submodules https://github.com/Nath-Goa/usugami.git
cd usugami
./gradlew :core:test
./gradlew :app:assembleStandardRelease :app:assembleLiteRelease :app:assembleOcrRelease
```

APKs in `app/build/outputs/apk/<flavor>/release/` are unsigned unless you set
`USUGAMI_KEYSTORE_PATH`, `USUGAMI_KEYSTORE_PASSWORD`, `USUGAMI_KEY_ALIAS` and `USUGAMI_KEY_PASSWORD`,
or `storeFile`, `storePassword`, `keyAlias` and `keyPassword` in the ignored `keystore.properties`
at the root. Your key can't update an official install or vice versa.
See [Building](CONTRIBUTING.md#building), [tests](docs/TESTING.md) and
[reproducible builds](CONTRIBUTING.md#reproducible-builds-and-f-droid).

## Contributing

[Report bugs](https://github.com/Nath-Goa/usugami/issues), bring questions and ideas to
[Discussions](https://github.com/Nath-Goa/usugami/discussions) and see [CONTRIBUTING.md](CONTRIBUTING.md)
for pull requests. Report security problems privately via [SECURITY.md](SECURITY.md).
Settings → Donate links to [Buy Me a Coffee](https://buymeacoffee.com/usugami) and
[GitHub Sponsors](https://github.com/sponsors/Nath-Goa).

## License

Copyright (C) 2026 Nathan Kumtakar. You may modify and redistribute Usugami under the
[GNU General Public License](LICENSE), version 3 or later. Make the source available under
the same license when distributing it. An [additional permission](LICENSE-EXCEPTION.md) under
section 7 allows the main edition to include Google's closed-source ML Kit and Play services
libraries. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for component licenses.

## Acknowledgements

- [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) by Tom Roush and contributors, a port of [Apache PDFBox](https://pdfbox.apache.org/).
- [Google ML Kit](https://developers.google.com/ml-kit) for [text recognition](https://developers.google.com/ml-kit/vision/text-recognition/v2) and [translation](https://developers.google.com/ml-kit/language/translation).
- [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) by PaddlePaddle for PP-OCRv5 and [ncnn](https://github.com/Tencent/ncnn) by Tencent for running it.
- [Noto Sans and Noto Sans Devanagari](https://fonts.google.com/noto) for the invisible OCR font.
- [Reorderable](https://github.com/Calvin-LL/Reorderable) by Calvin Liang, [Jetpack Compose](https://developer.android.com/compose) and AndroidX.
- Badge artwork: "Get it on GitHub" from [Kunzisoft/Github-badge](https://github.com/Kunzisoft/Github-badge)
  (CC BY-SA 3.0, based on the F-Droid badge by flocke), the Obtainium badge from
  [Obtainium](https://github.com/ImranR98/Obtainium) (GPL-3.0), and Google's "Get it on Google Play"
  badge, used under Google's badge guidelines. See [docs/badges](docs/badges/README.md).

Usugami is not affiliated with or endorsed by Google, Microsoft, GitHub or Obtainium. Android,
Google Play and the Google Play logo are trademarks of Google LLC.
