# How Usugami is tested

Usugami has three layers of automated checks, plus a manual pass on a phone or emulator before each
release. CI runs the JVM tests, lint and release builds of all three editions on pushes to
`main`, on pull requests and when [run by hand](../.github/workflows/ci.yml).

## 1. Unit tests for the PDF engine (JVM)

`core/` is plain Kotlin with no Android code, so its tests run on any computer:

```sh
./gradlew :core:test
```

The tests live in `core/src/test`. To rebuild the PaddleOCR reference data in
`core/src/test/resources/ocr`, use `tools/make_ocr_test_fixtures.py` with OpenCV and pyclipper.

- `AppearancePlacementTest` fits an annotation’s appearance to its rectangle after scaling and rotation.
- `AreasTest` maps rectangles between coordinate systems and checks overlap and containment.
- `BatchChoicesTest` keeps names and individual choices with files when the batch changes.
- `ButtonGroupTest` works out which radio button or check box is on and what each one is set to.
- `CcittG4Test` decodes black and white runs and patterns after Group 4 compression.
- `CffForgettingTest` removes unused CFF glyph programs and names.
- `CffReorderingTest` rebuilds CFF fonts independently of the old glyph order and padding.
- `ChoiceListTest` pairs list values with their names and keeps several answers in order.
- `CompressionTest` sizes pictures for the page, margins and level without enlarging them.
- `ContentGrayTest` converts PDF colour operators and restores nested graphics states.
- `ContentTokensTest` locates operators, strings and names in PDF content streams.
- `CropBoxTest` maps a crop to the rotated page and rejects unusably small boxes.
- `DocumentInfoTest` reads PDF and XMP dates and cleans text for document properties.
- `DocumentLooksTest` checks the seven filters against uneven light, faint lines and heavy print.
- `DocumentPicksTest` identifies supported documents and picks the most common type in a mixed selection.
- `DocxWriterTest` writes well-formed Word parts, content types and hyperlink relationships.
- `EpubFormatsTest` resolves book paths, links and HTML character references.
- `EpubWriterTest` writes valid XHTML, links and a stored mimetype first in the EPUB archive.
- `FieldRulesTest` decides which form fields can be filled in and counts the rest.
- `FileNamesTest` cleans and shortens names without splitting characters or losing suffixes.
- `FixturePdfTest` builds the PDFs for the independent checks in section 3.
- `FlowBuilderTest` turns page content into headings, paragraphs, lists and tables for Word and EPUB.
- `FoldersTest` makes missing folders, keeps existing ones and reports only a full storage when a folder cannot be made.
- `FontForgettingTest` removes unused font data and character mappings without guessing at unknown maps.
- `FontReorderingTest` renumbers TrueType glyphs and recomputes tables from the letters kept.
- `FormAnswerTest` restores form answers and rejects those a field can't hold.
- `GrayJpegTest` encodes decodable grayscale JPEGs at the chosen quality.
- `GrayMathTest` converts RGB, CMYK and Lab colours to gray.
- `GrayPixelsTest` unpacks image samples and applies decode arrays before grayscale conversion.
- `IdCardLayoutTest` centres one or both sides of a card at their physical size.
- `IdNumbersTest` finds made-up Aadhaar, PAN, GSTIN and mobile numbers, also beside other figures,
  in columns too narrow for them and over line breaks, says which are sure, finds them again in
  links, measures how many random numbers pass and reads pages of many short lines quickly.
- `ImageFileTypeTest` recognises image types by their first bytes.
- `ImagePdfBuilderTest` checks PDF object offsets, stream lengths, page count and picture placement.
- `ImagePlacementTest` places pictures within margins for every orientation.
- `ImageTransformTest` combines EXIF orientation and rotation without losing or mirroring pixels.
- `JpegTest` reads JPEG frames and removes metadata while keeping the data needed to draw them.
- `ListBoxLayoutTest` scrolls a list box to the first answer.
- `MarkLayoutTest` keeps the optional Usugami mark in the bottom right at every size.
- `MeshGrayTest` converts mesh colours while preserving coordinates and patch flags.
- `OfficeFormatsTest` reads Office units, colours, styles and tab stops.
- `OpenedFilesTest` identifies PDFs and archives when the declared type is missing or wrong.
- `OutOfSpaceTest` recognises Android's reasons for a full storage and PDFBox's scratch limit, even several causes down, and tells them apart from words in a file or its name.
- `OutputTypeTest` matches filename extensions to the right result type.
- `PageChoiceTest` keeps typed ranges, selections and saved positions in step as pages move.
- `PageColorsTest` samples ink and background and checks translated text contrast.
- `PageCropTest` orders corners and sizes a straightened page after rotation.
- `PageEditsTest` places, selects and resizes strokes, text, pictures and shapes on rotated pages.
- `PageExportTest` caps image sizes, names exported pages and cleans extracted text.
- `PageGroupsTest` pairs adjacent sides of an ID card without joining unrelated pages.
- `PageLayoutTest` calculates page dimensions, margins and orientation for Images to PDF.
- `PageOutlineTest` finds page edges in shadows, on pale desks and off frame without following printed tables.
- `PageStampsTest` positions numbers and watermarks on rotated pages and checks pages to skip.
- `PdfPasswordTest` accepts only passwords that password preparation leaves unchanged and that fit in
  127 bytes.
- `PdfPageSelectionTest` parses page lists and ranges, preserving order and separate split groups.
- `PdfSyntaxTest` writes PDF numbers and strings independently of the phone’s locale.
- `PictureTilesTest` covers every pixel once and converts YUV and Display P3 tiles to RGB.
- `RasterEncoderTest` keeps lossless pixels and composites transparency on white.
- `RateRulesTest` chooses when to ask for a rating and where to send it.
- `ReaderGeometryTest` finds visible pages and limits rendered sizes without changing proportions.
- `RecentFileListTest` orders and trims saved files and releases access only when no entry needs it.
- `RedactionTest` maps, clips and restores boxes and expands them along the writing. It also checks the pixel cap and rejects empty dimensions for translated pages.
- `SharedFilesTest` recognises shared files by type and name and sorts mixed shares.
- `SheetLayoutTest` fits several pages on one sheet and chooses its orientation.
- `ShortcutRulesTest` routes known shortcuts according to the current screen.
- `SignatureFileTest` reads back saved signatures and refuses damaged or oversized ones.
- `SignatureLayoutTest` fits the smoothed strokes and pen width inside the signature bounds.
- `SimpleMarkdownTest` reads headings, paragraphs, lists and hard line breaks in bundled documents.
- `SizeTargetTest` applies a strict decimal MB limit and keeps each target through reordering and restore.
- `SpreadsheetNumbersTest` formats Excel numbers for the locale, column width and rounding.
- `SpreadsheetsTest` reads cell references, named ranges and column widths.
- `TextBlocksTest` groups lines into paragraphs without joining separate columns.
- `TextBlocksDocumentsTest` keeps addresses, footnotes, contents entries and table rows separate.
- `TextDetectionTest` compares line boxes and scores with PaddleOCR and rectangles with OpenCV.
- `TextFitTest` fits translations into the available space without unnecessary resizing.
- `TextRecognitionTest` checks PaddleOCR decoding, repeated characters and accented letters.
- `TextSelectionTest` finds words and extends a selection across lines and pages.
- `ToolSearchTest` matches translated words, punctuation and spelling variants, including Arabic and Hindi.
- `TranslatableTextTest` checks how to mask and restore addresses and codes, held back only
  on a retry after the translator sees the whole sentence.
- `TranslationsTest` checks string keys, placeholders, plurals and store text limits in every locale.
- `TrueTypeSubsetTest` keeps composite glyphs and valid checksums when embedding a smaller font.
- `Type1ForgettingTest` removes unused Type 1 glyphs, names and codes.
- `Type1ReorderingTest` renumbers Type 1 subsets independently of first use.
- `Type1ToCffTest` writes Type 1 fonts as CFF ones with the same outlines, names and codes.
- `WebLinksTest` keeps web, email and phone links separate from surrounding punctuation.
- `WebpTest` distinguishes lossy photos from lossless, transparent, animated or truncated files.
- `WidgetLookTest` turns, frames and colours the appearance of a filled field.
- `XmlTokenGuardTest` limits oversized XML tokens and deeply nested attributes across encodings.
- `ZipArchiveTest` keeps file order, contents and Unicode names and resolves case-insensitive clashes.

For page detection, also try real photos of wood grain beside a page or a line crossing
a receipt at a corner. Those photos are kept outside the repository.

## 2. Device tests (Android)

`app/src/androidTest` runs on a connected phone or emulator, once per edition, together with the
edition's own tests (`app/src/androidTestStandard` for Usugami, `app/src/androidTestOcr` for
Usugami OCR):

```sh
./gradlew :app:connectedStandardDebugAndroidTest
./gradlew :app:connectedLiteDebugAndroidTest
./gradlew :app:connectedOcrDebugAndroidTest
```

Run them on a phone or an emulator that has finished starting and is doing nothing else. A few
tests wait a fixed time for the screen: `ScreensDeviceTest` scrolls down Home half a second at a
step, so on a machine under load a test such as `severalPdfsAreSharedOrSavedAsOneZip` can time out
looking for a tool on Home. Run it again once the machine is quiet.

The lite edition's tests also run on an Android 8.0 (API 26) emulator, where a few are skipped for
want of what came later (Downloads, text recognition). If a run there says 0 tests, run it again:
it is not a pass. Below Android 10 the share and open-with tests take their files from
`OtherAppFiles`, the test app's own file provider.

The tests run with Usugami's request to be rated turned off: their runner, `UsugamiTestRunner`,
does that before the first test. An edition's tests share one process, and Usugami asks once each
time it runs, so the question would otherwise cover the result screen of whichever test first saved
or shared a result. `RatePromptDeviceTest` turns it on for itself.

A full run of Usugami's tests (over 500 of them, about 25 minutes on an emulator) needs:

- **An Android 15 (API 35) image.** On an Android 17 image,
  `ImageTypesDeviceTest#tilesGiveTheColoursAndroidGives` fails on `tiles.heic`, a Display P3
  picture: asked for sRGB, Android 17's own decoders hand back its P3 numbers unconverted, so the
  test's reference is wrong there, while Usugami converts them right.
- **The Play Store kept from updating apps.** On an emulator with Google Play, the Play Store
  updates apps during the run: that slows the screens enough for tests waiting a fixed time (such
  as `EditionDeviceTest` and `MarkSwitchDeviceTest`) to time out, and it can fill the storage so
  that the next install fails. Block only the Play Store's network, leaving Google Play services
  theirs: `adb shell cmd connectivity set-chain3-enabled true`, then
  `adb shell cmd connectivity set-package-networking-enabled false com.android.vending`. The Play
  Store also delivers the text-recognition model, so on a new or reset emulator run `OcrDeviceTest`
  once before blocking it.
- **A network.** Some tests need the internet (see the end of this section); an emulator's saved
  state can start it in airplane mode, which must be turned off.
- **Nothing that stops Gradle's daemon** while the tests run (`gradlew --stop` anywhere on the
  computer ends the run part way).

### All three editions

The files in `app/src/androidTest/assets` include the LibreOffice emoji PDFs, cairo fonts
and `split-subsets-*.pdf` cases used by `FontCleanupDeviceTest`. Rebuild `report.docx` and
`deck.pptx` with `tools/make_office_fixtures.py` (python-docx and python-pptx), and the
grayscale fixtures with `tools/make_gray_fixtures.py` (Pillow 12.3.0, without `-I`).

- `AppShortcutsDeviceTest` publishes four localised shortcuts and queues launches until the screen is ready.
- `BatchCompressDeviceTest` restores each PDF’s name and level and reports files that could not open.
- `BatchToolsDeviceTest` applies numbering, watermark, flattening and conversion choices across files and groups failures.
- `CjkTextDeviceTest` finds Chinese, Japanese and Korean text even in fonts without a Unicode map.
- `CropDeviceTest` finds a page in a photo and straightens it.
- `DocumentInfoDeviceTest` saves only edited properties and removes hidden copies when clearing information.
- `DocumentLinksDeviceTest` puts web, email and phone links on the right words in EPUB and Word.
- `DocumentPickDeviceTest` routes mixed and unnamed files by type and content and names skipped files.
- `DocumentReadingDeviceTest` checks reading order, columns, scans and pictures through EPUB and Word export.
- `DrawnPdfDeviceTest` checks that PDFs with Type 1 fonts are drawn and printed in their own letters, by a copy only where Android's renderer can't read them and written in large pieces, that the reader gets the page sizes and the copy from one reading and uses the same copy on opening the PDF again, that the reader closes the descriptor even when it runs out of memory opening the PDF, that a print, also the reader's, tries again where a copy for drawing failed, that each print reads the copy from the start without losing its place when a page is drawn, that its stream gives the first byte on its own and refuses a read outside the array or after closing, that even a PDF just opened prints from the reader's copy and still prints after the reader closes it, that the rewritten fonts are put after the PDF as it is, above the numbers it names and those within its /Size, that only an object missing from the tables calls for a search of the file, which finds it even just after the header or where a piece of the file ends, that a page keeps even the letters PDFBox finds that way or where a stream lists its contents at byte zero, that the copy is written whole where PDFBox has to mend the PDF, a number has two generations, a table has short entries or frees an object the page still uses, a cross-reference stream falls short, lists numbers out of order, gives an entry a kind the renderer can't read or names a missing object stream, two sections list the same object stream, a section has both a table and a stream or the numbers run too high, that a locked PDF gets a whole copy that needs no password, that a PDF written anew is drawn anew, that one there is no room to copy prints as it is without a reading to mend it, and that a PDF is opened though it holds the word a full storage is known by, even as the name of a font file's filter.
- `EditionDeviceTest` checks the built edition and finds tools by task.
- `EditorsMultiClickDeviceTest` checks overlapping edits, saves, Undo and page selections.
- `EmbeddedFontsDeviceTest` checks that subset fonts still render and extract the same text.
- `EpubConverterDeviceTest` lays out chapters, pictures and links in book order and handles protected books.
- `ExcelConverterDeviceTest` prints formatted values, pictures, merged cells and visible sheets with the right pagination.
- `ExportResultDeviceTest` makes images and text through the view model and checks the example filename.
- `FontCleanupDeviceTest` checks for traces of removed pages in LibreOffice and cairo fonts, emoji and split subsets.
- `FormFillingDeviceTest` saves text, buttons and lists, restores drafts, counts fields it can't fill and respects locked fields and XFA.
- `FullStorageDeviceTest` checks that `ENOSPC` counts as full storage and `EIO` doesn't. A proxy file
  refuses writes through a stream, its channel and `Os.write`, and writes of a cropped page as JPEG
  and PNG. It also accepts a write and refuses the sync that follows.
- `GrayDeviceTest` converts PDF colours and pictures while preserving text and reporting pages left partly in colour. A filter named `ENOSPC` leaves its picture or page as it is while the rest turns gray.
- `IdCardDeviceTest` places both sides at actual size and moves or removes them together.
- `IdNumbersDeviceTest` boxes and looks for only the numbers ticked in Find ID numbers, adds no box
  for a closed list or too many boxes, and starts each list with its own ticks.
- `ImageExportDeviceTest` removes EXIF and checks wide-gamut colour, HDR and PDF properties after OCR.
- `ImageTypesDeviceTest` checks orientation, tiled decoding and colours of large photos including HEIC and AVIF, and that a missing picture named `No space left on device.jpg` counts as a failed import.
- `LegalDocumentDeviceTest` bundles all legal texts and shows Usugami’s notice before the GPL.
- `LooksDeviceTest` checks filter previews, stored pictures and applying a look to one page or all.
- `MarkSwitchDeviceTest` adds and removes the Usugami mark from a result.
- `MultiClickDeviceTest` checks picker cancellation, late results and saves that continue after leaving a tool.
- `NonPdfResultsDeviceTest` saves, shares and lists other file types and handles empty results.
- `OfficeConverterDeviceTest` checks Word and PowerPoint layout, text, tables and pictures against real file formats.
- `OpenWithDeviceTest` offers Usugami once for each supported file type.
- `OriginalPicturesDeviceTest` keeps full resolution across crops, filters, ID cards and restarts without photo metadata.
- `PageEditsDeviceTest` matches annotations to the preview, keeps undo history and leaves no output on cancellation.
- `PageExportDeviceTest` renders selected pages as seen in a viewer, including forms and protected files, and checks that text export skips a page with a filter named `ENOSPC` and reads the pages on either side.
- `PageLayoutDeviceTest` crops rotated pages and lays out several pages per sheet.
- `PageMarkDeviceTest` replaces or removes old marks and checks placement on each page.
- `PageToolsDeviceTest` keeps split and merged pages, links and labels without content from discarded pages, and flattens radio buttons whose choices are numbers.
- `PdfEditingDeviceTest` checks rotation, numbering, watermark text and signature placement in the saved PDF.
- `PdfPasswordDeviceTest` prompts for one password at a time and renders protected pages from a copy.
- `PdfToolsDeviceTest` checks split, merge and compression, including unreachable targets and intact originals.
- `PrintDeviceTest` copies a PDF for printing and stops on cancellation.
  Run `printingStartsFromTheActivity` at least once below Android 13, where choosing an app
  language changes the activity's context.
  Devices without printing skip this check.
- `ProtectDeviceTest` encrypts copies with AES-256 and removes passwords, keeps what is typed out of
  the saved state, lists saved protected copies as needing a password and leaves protected results
  unmarked. It previews one only with its password: a wrong one leaves the result and the question
  as they were, what is typed there is never in the saved state or called wrong before it is tried,
  the copy without the password goes with the view model, and a copy that can't be read closes its
  preview.
- `RatePromptDeviceTest` asks once per run after saving or opening the share screen and remembers a refusal.
- `ReaderDeviceTest` opens a private copy, detects its type and waits for the reader, and saves an
  opened PDF to Downloads once, under its own name and with its password.
- `ReaderTextDeviceTest` selects and copies text at its displayed position, including on rotated pages.
- `RecentFilesDeviceTest` opens and shares saved files, offers no Print for a copy that needs a
  password and clears the list without deleting files.
- `RedactQuickTapsDeviceTest` deletes only the chosen box when taps arrive together, and keeps
  the font warning on the result until it is redone as pictures.
- `RedactionDeviceTest` finds text and ID numbers, also boxes an ID number where its digits were
  read as another's, removes covered content and checks the whole file for hidden copies.
- `ResultZipDeviceTest` saves or shares several results in one archive.
- `SavedSignatureDeviceTest` keeps a signature only when asked and deletes it everywhere. A failed
  replacement leaves no signature saved. A folder blocking the write isn't taken for full storage.
- `SavingDeviceTest` copies results and protects existing documents when a save fails.
- `ScanDeviceTest` keeps photos in order through Done, crop, discard and Back.
- `ScanFlowDeviceTest` exercises the camera, crops, filters, saving and cancellation on screen.
- `ScanPhotosAndFiltersDeviceTest` checks when Done is available, discard confirmation and when slider changes take effect.
- `ScreensDeviceTest` exercises Home, tools, settings, results and restored screens through Compose,
  including radio buttons, drop-down lists and list boxes in Fill PDF form, and Protect PDF's two
  password fields with the block on screenshots while the password shows. It also keeps a signature
  from Sign PDF, finds it after a fresh start and deletes it in Settings, saves an opened PDF to
  Downloads from the reader's bar, and takes a protected copy's preview from the question and a
  wrong password to Back on the unsaved result, with nothing typed in what Android saves when the
  phone is turned.
- `ShareDeviceTest` routes incoming files to tools and keeps abandoned work out of the new job.
- `ThumbnailsDeviceTest` keeps white page edges free of gray borders.
- `TranslateAbsentDeviceTest` keeps Translate PDF out of Home and search in Lite and OCR.
- `WorkingFilesDeviceTest` restores cached files and results after process death and reports interrupted work.

### Usugami.apk (standard)

- `MlKitTranslationDeviceTest` downloads, uses and deletes a real pack and detects the source language.
- `NoConnectionsDeviceTest` blocks URL and Firebase connections even with a proxy set.
- `OcrDeviceTest` checks Play services recognition on original and cropped photos, cards, failures and cancellation.
- `PdfTranslationDeviceTest` checks translated paragraphs, page choices, bookmarks, scans and real translations.
- `TranslateToolDeviceTest` lists downloaded languages, removes a chosen pack, reports unreadable pages and allows manual language selection when detection fails.

Usugami gets its text-recognition model from Google Play services, so its OCR tests need a device
or emulator with Google Play services and, the first time each model is tested (one for the
Latin-script languages, one for Hindi), an internet connection. The tests that use ML Kit's real
translator (`MlKitTranslationDeviceTest`,
`PdfTranslationDeviceTest#frenchToEnglishWithTheRealTranslator` and
`PdfTranslationDeviceTest#codesAndAddressesComeBackFromTheRealTranslatorAsTheyWere`) download
Spanish's, French's, Hindi's and Arabic's packs, about 40 MB each, the first time; without internet
those are skipped.
`PdfTranslationDeviceTest#aScanReadByTheRealTextRecognition` needs text recognition's model, as
the OCR tests do. The other Translate PDF tests use a made-up translator or engine and no network.

### Usugami OCR

- `BuiltInOcrDeviceTest` checks bundled models, rotated scans, supported letters and native input validation.

## 3. End-to-end check with independent PDF tools

`tools/validate_pdfs.py` checks the engine's output with tools that share no code with Usugami:
qpdf (through pikepdf), pypdf and MuPDF rendering.

```sh
python -m venv .venv
.venv/bin/pip install -r tools/requirements.txt    # Windows: .venv\Scripts\pip
.venv/bin/python tools/validate_pdfs.py gen  out    # test images + manifest.tsv
./gradlew :core:test -PusugamiFixtures=/absolute/path/to/out   # build the PDFs with Usugami's engine
.venv/bin/python tools/validate_pdfs.py check out   # validate them
```

It checks that qpdf finds no syntax problems and pypdf parses each file in strict mode, that
JPEGs keep exactly the same pixels and lose their EXIF data, that PNGs stay lossless, that page
sizes are right, and that MuPDF renders every page like the expected layout.

### Protect PDF proofs outside the device tests

Run these again when pdfbox-android, the password rule or the R8 set-up changes. Their scripts are
not in the repository.

- Other readers: on a computer, use desktop PDFBox 2.0.27 (what pdfbox-android 2.0.27.0 is ported
  from) to protect a sample PDF with a title, XMP metadata, a bookmark and an attachment, making
  the same calls as `data/tools/Protecting.kt`, with passwords in several scripts and one of 127
  bytes. qpdf (through pikepdf) and pdf.js must open each with its password and refuse a wrong one
  and none. The file must be V 5, R 6, AESV3, and hold none of those four in clear.
- Password rule: check every code point, and many random strings, against PDFBox's own SASLprep:
  whatever `PdfPassword` accepts must come out of preparation unchanged.
- Release build: run `./gradlew :app:assembleLiteRelease`, find the obfuscated name of
  `StandardSecurityHandler` in `mapping.txt`, and check with `apkanalyzer dex code --class` that
  the APK's class still has its constructor taking the protection policy.

## 4. Manual checks before a release

On a phone or emulator, with the release APKs:

- First launch: the language screen with its nine languages, then Home; Settings → Language
  switches every screen (also on Android 12 or older, where Usugami applies the language itself).
  On Android 13 and newer, the phone's own language settings for Usugami list the nine too; a
  phone set to Portuguese (Portugal) gets the Portuguese texts. German, Portuguese, Indonesian and
  Italian at the default and the largest font: Home, a tool, a result, the Convert sheet and the
  editor have nothing cut off.
- Arabic, the one right-to-left language: the first-launch language screen, Home, one tool from its
  first screen to its result, and Settings → Language, each reading from the right, with nothing
  cut off or overlapping at the default and the largest font. Back arrows and other arrows that
  point somewhere turn round; a PDF's pages, the order of the pages in a strip, crop handles and
  pictures are not mirrored. A file name in Latin letters inside an Arabic sentence, and the
  numbers (shown as the phone's language shows them), stay in a sensible order. Sliders, swiping
  and dragging a page to a new place still work. Text recognition starts on English, and the text
  language menu has no Arabic. Translate PDF in Arabic (Usugami only): the language list names
  Arabic, and a translation into Arabic reads right to left in the new PDF.
- Home's search in each language with TalkBack on: type a few words, hear how many tools were
  found, clear it with the button and with Back.
- Images to PDF from Photos, Files and a share from the gallery, with OCR on in each language.
- A HEIC, an AVIF, a WebP, a BMP and an animated GIF, each from Photos, from Files and shared from
  the gallery, in Images to PDF and in Scan document's Upload images: each comes in the way the
  gallery shows it (the GIF as its first frame), also a HEIC taken in portrait, and the PDF looks
  the same in another viewer. On Android 8 a HEIC, and on Android 9 to 11 an AVIF, is skipped with
  a message naming the types that Android version reads. A photo added from Photos is named Photo_
  and the date and time it was taken, and so is the PDF made of it alone. Annotate: a HEIC photo
  taken in portrait goes on the page upright.
- Very large photos, on a phone with 4 GB of memory or less, and on Android 9 to 11, 12, and 13
  or newer: a 200-megapixel HEIC, a 48-megapixel iPhone photo in Display P3 and, from Android 12, a
  large AVIF are added to Images to PDF, Upload images and Annotate without running out of memory
  and no slower than in 1.6.1. Compare the colours in the PDF with the same photo saved smaller.
- From Files, share one PDF, two PDFs, a Word document and a PDF with images to Usugami: Choose a
  tool, the converter, and the message naming what was left out; then share a PDF while a tool has
  an unsaved result. Share ten PDFs and seven images together: the message names three of the
  images and says "and 4 more".
- With the screen timeout at 15 seconds: OCR on twenty photos, a long Word document, Compress PDF
  on a large PDF and a ZIP of many PDFs keep the screen on to the end, and it goes off 15 seconds
  after each one ends, fails or is cancelled.
- Scan document's Take photo on a real phone: the camera app opens at once, and closing it without
  a photo goes back to Home. Photograph a few school pages one after another: after each, the
  Photos screen shows them numbered in the order taken; remove one with its button, take another
  with Take another, and try Back (it asks first; Keep stays). Done: each photo comes in turn on
  the crop screen ("Page 2 of 4"): drag a corner and a side (the magnifier follows), rotate left
  and right, and Next; Back goes to the page before with the corners it was given, and from the
  first to the photos; Discard photo takes one out. On Filters, tap each page in the row and try
  each look with the sliders on a page in a shadow and under a warm lamp; turn on Same filter for
  all pages (every page takes the look, brightness and contrast of the page shown) and off again
  (nothing changes); Back goes to the last page's crop screen. Save: the pages are in Images to PDF,
  after those already there. Try a white page on a white desk and a page held in your hand: Usugami
  should find them by their edges.
- Scan document's Upload images with five images: "Page 1 of 5" to "Page 5 of 5" with Next on each,
  then Filters, then Save. Again, with Stop cropping on page 3: pages 3 to 5 go on to Filters whole.
  Again, with Back on page 1: Filters with every image whole, as Stop cropping does, and Back there
  returns to the last image. Picking nothing leaves Home as it was.
- A second scan after Start over: scan with Upload images, make the PDF, tap Start over, then pick
  images with Photos on the empty Images to PDF screen: they go through the crop screen and
  Filters like the first ones, and so do images picked with Files. The same after a scan started
  with Take photo. Then add one more with Add images → Photos while pages are there: it joins them
  as it is. Go back to Home, open Images to PDF from its row, add images, make the PDF and Start
  over: the images picked are added as they are, before and after.
- Android closing Usugami during a scan: put Usugami in the background on the Photos screen, also
  with the camera open for the next photo, on the crop screen with a corner moved, on page 3 of an
  upload, and on Filters with a page chosen, a look, the sliders moved and Same filter for all pages
  on; stop it as Android does (`adb shell am kill io.github.nath_goa.usugami`), and open it again
  from the recent apps: the step, the photos, the corners, turn, page chosen, looks, sliders,
  switch and page count are as they were, and a photo taken while Usugami was stopped joins the
  photos.
- While a scan goes on, at each step: the pages screen (with Convert to PDF) and Home (with the ID
  card button) can't be reached. Open Merge PDF over the scan with its shortcut, then use the
  Images to PDF shortcut: the scan shows again at the same step, as it does with the Scan document
  shortcut. A file shared to Usugami opens its tool over the scan, and Back returns to the same
  step.
- Filters with TalkBack: each page in the row is read as "Page 2" with Selected or Not selected,
  the looks, the sliders and the switch say their state, and a page still being cropped is read
  once, as "Cropping page 2…". At the largest font, in landscape and on a 360 dp phone, the Photos
  and Filters screens have nothing cut off, and Save stays in sight.
- Apply to all pages, on a page cropped again from its crop button, with a look, brightness and
  contrast: every page gets all three, and each page keeps its own turn. Make the PDF and check in
  another PDF viewer that each page looks as Filters showed it; compare the sizes of a page in
  Black & white, Ink saver and Enhanced.
- In the editor: Take photo starts a scan whose pages Save adds after the others; a page's crop
  button, on a gallery photo and on a page turned in the editor, goes through both steps (Crop page,
  then Filters, with Done); crop a page again and use Whole image; with TalkBack, move a corner and
  a side with their actions, and the sliders.
- Protect PDF, with the release APK of each edition: protect a PDF, then open the copy in two or
  three other PDF apps with the right password, a wrong one and none, and in Usugami. Remove the
  password again. Also use a password in Arabic or Hebrew, one in Devanagari, one with an emoji and
  one of 127 bytes. On the result, Open asks for the password: a wrong one says so and can be tried
  again, the right one shows the pages, More has Open with another app (the other app asks for the
  password), and Back returns to the result, not saved. Turn the phone at the question (what was
  typed is still there, hidden) and in the preview (it stays open). No autofill and no "save
  password?" prompt appears at the question. On Android 8, protect one PDF, type a wrong password at
  its preview's question, cancel, and then compress another: its preview still shows.
- Protect PDF's fields: with the password shown, a screenshot, a screen recording and the
  recent-apps picture show nothing of it; with it hidden they work as before. The keyboard offers
  no suggestions in either field, also while shown, and doesn't suggest what was typed elsewhere
  afterwards. No autofill and no "save password?" prompt appears, with Google's password manager
  and with another one; if one does, note which. TalkBack reads both fields, the show and hide
  buttons and the error lines. In Arabic the screen reads from the right. Turn the phone while
  typing: both fields keep what was typed and the password is hidden again. Stop Usugami with
  `adb shell am kill` in the background: both fields come back empty. With TalkBack, the preview's
  question reads its title, the file's name and the error.
- Split, merge in page mode, and compress, including a password-protected PDF. Compress a
  password-protected PDF that is already as small as it gets: Usugami says it couldn't be made any
  smaller, alone and with another PDF.
- Split PDF's names: split a 12-page Report.pdf as 1-2;3;4-6 with the name it starts with:
  Report_p1-2.pdf, Report_p3.pdf and Report_p4-6.pdf, in Report_split.zip. Typed as Chosen:
  Chosen_p1-2.pdf and so on, in Chosen.zip. Pages 10,1-3,5 put together: Report_p10,1-3,5.pdf, or
  just Chosen.pdf when typed as Chosen.
- Turn a few pages in Reorganize PDF, add page numbers with a skipped cover, add a watermark in
  Hindi, and sign a page turned sideways; check the results in another PDF viewer.
- Add page numbers, large, to an A4 PDF, a 2 by 1 inch label and an A0 poster, each also turned
  sideways and cropped. On A4 the size and position should match 1.6.1. On the label the numbers
  are small and leave most of it clear, and on the poster they can be seen with the whole page on screen.
- Reorganize a PDF: drag a page, add the pages of a password-protected PDF and a blank page after a
  page turned sideways, undo, and save. Remove a few pages of a PDF with bookmarks in Reorganize
  PDF. Flatten a
  filled-in form and a PDF with comments, and check in another viewer that nothing can be edited.
- Fill PDF form with a few real forms from different makers (Acrobat, LibreOffice, a government
  form): answer a Yes/No question on the page and in the list, choose from a drop-down list, type in
  one that allows it, pick several rows in a list box, and answer in Hindi. The number of fields
  that can't be filled in matches the form. Open the copy in two other viewers: every answer shows
  and can still be changed. Fill the copy again, then flatten it and compare. Try a form with a
  turned page and one with a list of countries.
- Fill PDF form in Arabic: the dialogs for text, one choice, several choices and a drop-down list
  you can type in read from the right, with nothing cut off or overlapping.
- Fill PDF form at the largest font: the list under the page and those dialogs have nothing cut
  off, long lists scroll and the dialogs' buttons can be reached.
- Fill PDF form with a keyboard alone: every field in the list under the page can be reached,
  answered and saved, and every dialog can be closed.
- Fill PDF form with TalkBack: each row in the list is read with its name, answer and kind, a list
  box that takes several says how many are selected, and every dialog option says whether it is
  picked.
- Fill PDF form with a required field left empty: the copy saves, and the field is still empty in
  another viewer.
- Turn the phone while a dialog for one choice is open in Fill PDF form, also with text typed in a
  drop-down list: the dialog stays, with the text, and the answer can still be picked.
- Word to PDF and PowerPoint to PDF with a few real documents and presentations from Files; compare
  the result with the original, and check that an old .doc file is refused. A document with
  different odd and even headers shows the even ones on even pages, and a contents page keeps its
  page numbers against the right margin; a Japanese vertical text box stands upright.
- Word footnotes and endnotes, next to Word's own PDF of the same documents: one with footnotes on
  several pages, a long one near the foot of a page (it goes on at the foot of the next page under
  a line as wide as the text, or its reference's line moves there with it) and endnotes at the
  end; one numbered with Word's * and † symbols, starting again on each page; one with endnotes at
  the end of each section. Every mark matches its note, in the text and at the note's start.
- Word, PowerPoint, EPUB and Excel files with a pasted 100,000-character base64 block, and one with
  hyphens in it, also on Android 8: each converts in seconds without running out of memory, its
  lines broken at the line's end (after a hyphen when there is one), not after its slashes.
- Excel to PDF with a few real workbooks from Files, and a sheet with dates, times, currency,
  percentages, accounting formats and [Red] negatives: each cell reads as Excel prints it (an
  accounting format's currency sign sits next to the number). Then a wide sheet with Fit columns to
  page width on and off, a long sheet, a sheet with a print area and title rows (repeated on every
  page), headers and footers with page numbers (counted through the whole workbook), pictures, and
  a hidden sheet (left out); Gridlines off and on. An old .xls file and a password-protected
  workbook are refused with a message saying what to do. Share an .xlsx to Usugami from Files: Excel
  to PDF opens with it. Convert three workbooks at once.
- EPUB to PDF with a few real DRM-free books, one with a cover and one fixed-layout; check the
  bookmarks in another PDF viewer, and that a book with DRM is refused. A Japanese book written in
  columns down the page fills the page's width, and Chinese or Japanese sentences have no stray
  spaces. A Hebrew or Arabic paragraph with a line break before a Latin word or a link, and an
  Excel cell like it, read right to left on every line.
- Excel to PDF with the phone's region set to India and then to the United States: 1234567.89 in a
  cell with thousands separators reads 12,34,567.89 and then 1,234,567.89. A cell holding -0.001
  shown to two decimals reads 0.00. A cell of Hebrew or Arabic text with no alignment of its own
  starts at the right of its cell, and a cell of Latin text at the left.
- Images to PDF with forty photos, one PDF per image: tap the Usugami watermark switch and save a
  ZIP file of the PDFs straight away: every PDF in it has the watermark.
- Scan document with a tall photo of a page turned about 30 degrees to the right: after the crop
  step the page stands upright, not on its side.
- Scan document with a photo of a textbook's page taken close, a ruled table printed on it: the
  crop step never outlines the table. With three of the page's edges in the photo and the desk
  beyond them, it says the page was found and outlines the paper as far as it shows; with the
  page filling the photo, or running off it on two sides, it says to drag the corners and the
  outline starts a little in from every side.
- Settings → Donate opens the page with the four steps to donate through Buy Me a Coffee; its
  Open Buy Me a Coffee opens buymeacoffee.com/usugami in the browser once, however fast it is
  tapped twice; with no browser installed, a message says no app can open web links. Under the
  steps, "Donate with GitHub Sponsors instead" opens the four steps for GitHub Sponsors, whose
  Open GitHub opens github.com/Nath-Goa/usugami in the same way. Back returns from there to
  Donate, and from Donate to Settings.
- The request to rate Usugami: after a fresh install, make a PDF with any tool. Nothing asks while
  the result screen shows. Save it (or tap Share and come back, an app picked or not): about a
  second later a dialog asks, with three buttons one under the other. Installed from an APK, it asks
  for a star and Star on GitHub opens github.com/Nath-Goa/usugami in the browser; Usugami installed
  from Google Play asks for a rating and Rate on Google Play opens Usugami's page in the Play Store
  app. Not now (also Back, or a tap outside) closes it, and it doesn't come back for more PDFs saved
  until Usugami has been closed from the recent apps and opened again. After Don't ask again, or
  once Star on GitHub or Rate on Google Play has opened its page (a star or a rating given there or
  not), it never comes back. It waits for the result screen's own question and menus, which takes a
  quick hand, each in a run of its own where it hasn't asked yet and before any answer for good:
  share a PDF, come back and tap Start over within a second: "Start over?" shows alone, and the
  dialog comes about a second after Cancel. With several PDFs (Split PDF, on Android 10 or later),
  share one, come back and at once open another's Save menu, or Share or save as ZIP: the dialog
  comes about a second after the menu is closed. With no browser installed Star on GitHub says no
  app can open web links and asks again the next time. With the largest text and display size, in
  landscape, its words and its three buttons can all be scrolled to.
- Recent files: save a PDF with Save as, delete it in the Files app and come back to Usugami: it
  has left the list.
- A digitally signed PDF that Compress PDF kept as it was and Usugami watermarked, then signed
  again or given a note in another app: Compress PDF, and changing the watermark or turning it
  off, keep the second signature or the note.
- Redact PDF with a few real documents, a scanned one among them: find a name, draw a box on the
  scan, and check in another PDF viewer that nothing under the boxes can be selected, searched or
  copied, and that the pages without boxes still have their text. Find text also finds a name in a
  heading set in spaced capitals, a name or email address broken onto the next line after a
  hyphen (all of it boxed, also Bob after a line ending in Bo-), and a word hyphenated at the end of
  a line.
- Redact PDF's Find ID numbers, with made-up numbers only: the list in the light and dark themes, in
  Hindi and Arabic (a number's groups keep their order), with the largest font size and with 50
  numbers. Turn the phone with some rows changed: the ticks stay. Cancel adds no box. A scan says
  that its pages have no text to search; where more than eight pages scattered through a PDF have
  none, the list names every one. With TalkBack, a row is one check box. In each edition.
- Redact PDF's fonts on real documents written by LibreOffice: one with an emoji from a bitmap
  emoji font, and one with Hebrew or Greek set in a font with PostScript outlines (David, Inter).
  Make each into three versions that differ only on the page to redact, redact that page of each,
  and check that the fonts of the pages that stay come out the same in the three results and that
  those pages look and copy out in another PDF viewer as in the original. Include MuPDF among the
  viewers (for example `mutool draw` at 100 and 300 dpi), for each page you redact in turn: the
  pixels of every page that stays must equal the original's exactly, as MuPDF draws a TrueType
  font whose name tag begins DF or DLC through the font's own hinting. The emoji documents of the
  device test are LibreOffice's own (LibreOffice for Windows 26.8.3 with Noto Color Emoji). Also
  take a LibreOffice document in which one face has more than 255 different letters (a long text
  in a large script, or many emoji): redact its first page, and the warning about fonts must
  come (where pages that stay show at least two of the face's subsets); redact its last page, and
  it must not. A pixel difference of the edge pixels of a few letters in Poppler at 250 or 300
  dpi, where nearly all of a font's letters were taken out, is known and not a failure.
- Redact PDF's font warning (a LibreOffice document as above): it is on the result above Share and
  Save, not in a message, also after rotating; Redo with "Save every page as a picture" shows
  progress and replaces the result without it, and Cancel during the redo leaves both as they were.
  With a screen reader it is read out, and with large text on a small phone it scrolls into reach.
- Sign PDF in landscape and in the dark theme: the pad fills the screen, drawing feels smooth, and
  dragging the signature doesn't scroll the screen (a swipe off it does).
- Keep my signature: draw in blue with the switch on, close Usugami from the recent apps and sign
  another PDF: the signature is there, in blue. Turn the switch off, close and reopen: it is gone.
  Keep one again and use Delete saved signature in Settings: the row goes and Sign PDF asks for a
  drawing. With TalkBack, the switch says its state and reads the line under it, and in Arabic it
  sits on the left. On a second phone set up by device-to-device transfer, Usugami has no signature.
- Annotate, from the reader, on a page turned sideways: add text in Hindi, a photo and a PNG with
  transparency, draw and highlight, drag and resize with the handles, undo and redo, then check the
  result in another PDF viewer (the highlight see-through, the text selectable). Close Usugami from
  the recent apps while editing and reopen it: the items are still there.
- Open, Share, Save to Downloads (Android 10 and newer) and Save as….
- Usugami watermark: after a fresh install the switch at the top of the result screen is off and
  the PDF has no mark. Turning it on puts a small, grey, half see-through "Usugami" upright in the
  bottom-right corner of every page, also on a page turned sideways and on a page whose crop box is
  smaller than its media box; check it in another PDF viewer. The arrow on the switch's row opens
  Size and Opacity sliders with a live preview, at 20% size and 30% opacity at first. At the
  largest size the word's left edge reaches the page's vertical centre line; at the smallest it can
  only just be made out with a whole A4 page on the phone's screen; opacity goes from faint to
  solid. Letting go of a slider redraws the mark in the PDFs, and Open, Share and Save wait for it.
  With TalkBack, the row is one switch and the arrow says what it opens; with the largest text in
  landscape, the row and the sliders can be scrolled to.
- Usugami watermark on and off: save a PDF with the mark, turn the switch off, and the mark is gone
  from the PDF just made, without making it again; Save then writes the clean version. Close
  Usugami and open it again: the switch and the sliders are as they were left. With it on, make one
  PDF per image, Split a PDF into parts, compress a batch (one PDF in it already as small as it
  gets, so its original is kept) and convert a batch of Word documents, then share each result as a
  ZIP: every page of every PDF has the mark.
- Usugami watermark as shapes: in another PDF viewer, searching a watermarked PDF for Usugami finds
  nothing, its copied text has no "Usugami", and TalkBack doesn't read it. The page under the
  sliders shows the same letters as the PDF, sharp at every size, also on Android 8. A PDF saved
  with the mark by 1.6.1, put through Compress PDF (its original kept) with the mark on, comes out
  with the new mark only, and with no mark once the switch is off.
- Usugami watermark on signed PDFs: compress a digitally signed PDF that is already as small as it
  gets, with the mark on. Acrobat Reader shows its signatures valid, the mark as a change after
  signing; turn the mark off and the file is the original byte for byte (same SHA-256). Again with
  bytes added after the signed PDF's end, and again by compressing the marked PDF a second time. A
  PDF certified to allow no changes gets no mark, and the message says so once.
- Android closing Usugami while it makes a PDF: tap Convert on a long document, put Usugami in the
  background, stop it (`adb shell am kill io.github.nath_goa.usugami`) and open it again from the
  recent apps: it says it was closed before the PDF was finished. Save a PDF to Downloads, stop
  Usugami the same way, open it and save again: Downloads has one copy.
- Largest text and display size, in landscape: the password box of a PDF with a long name, and
  Settings → Language and Appearance, can all be scrolled to. In the light theme, the clock and
  battery above the signature pad can be seen.
- Recent files: save from Images to PDF, a scan, Word or Excel to PDF and a PDF tool, with Save
  to Downloads, Save as… and Save to folder…, and save a ZIP: each appears at the top of Recent
  files on Home (three there, all of them under See all). Open, Share and Remove from list from a
  file's menu; Clear list asks first, and the files stay where they were saved. Delete a listed
  file in the Files app and go back to Usugami: it leaves the list. Rename one in Downloads: it
  shows its new name. Share a result without saving it: nothing is added. With TalkBack, each file
  is one item, with Share and Remove from list as its actions.
- Split a PDF into single pages, then Share or save as ZIP: share it to Files or a mail app and save
  it with Save as, then open the ZIP file in Files and check the PDFs in it.
- Settings → Appearance: Light and Dark on Android 12 or newer and on an older version, with the
  phone itself set to the other one: every screen, dialogs, the status and navigation bars, and the
  first-launch language screen follow; System default follows the phone again.
- Usugami: the first OCR downloads the model through Google Play services (one for English, French,
  Spanish, German, Portuguese, Indonesian and Italian, and one for Hindi). With Italian chosen as
  the app's language, the text language starts on Italian and reads a printed page of Italian with
  its accents.
- Translate PDF's note about the system log is on the screen before translating, on a small phone
  too, and a screen reader reads it.
- Translate PDF in Usugami, freshly installed, on a phone with Google Play:
  - First use, a French PDF of a few pages: From says French with "Detected from the PDF's text",
    To the app's language, and the packs line names the French pack and about 40 MB. Translate PDF
    asks "Download a language pack?"; Download and translate shows Android's download
    notification and, in the working dialog, "Downloading the French pack…" with its percent, then
    "Translating page 1 of 3", and ends at the result with Report_translated.pdf. In another
    viewer, the translation can be selected and searched, and the title and bookmarks are
    translated. Settings → Apps → Usugami shows the pack's download in its data usage.
  - Again: no question and no download, also in flight mode.
  - Cancel while a pack downloads: the download notification goes, Language packs doesn't list the
    pack, and the next try asks again and starts from 0%.
  - Offline with a pack missing: Translate PDF still asks "Download a language pack?"; after
    Download and translate, "Can't translate right now" and the no-internet text come at once.
    Flight mode turned on while a pack downloads: the same after about a minute, and once back
    online, nothing goes on downloading.
  - With the phone's storage nearly full: "There isn't enough free storage for the language packs",
    within seconds.
  - French to German: both packs are asked for. Language packs lists the packs on the phone, never
    English; deleting one asks first, and the packs line then says it is needed again.
  - A scanned PDF on a phone whose Play services hasn't got text recognition yet: online, it is
    downloaded and the pages read; offline, the "Text recognition isn't available" dialog. A PDF
    of scans and pages of text, offline: the pages of text are translated and the scans noted as
    unread. A PDF in Chinese or Arabic with a page of text and a scanned page (choose From if it
    isn't detected): the page of text is translated, and the result's note says text recognition
    can't read this language. A PDF that is only such a scan ends with "These pages look scanned,
    and their text couldn't be read, so there is nothing to translate."
  - What the translator may still change: a French letter with a person's name, a reference, a
    postcode, a phone number and an e-mail address in its sentences, into English: the reference,
    postcode, phone number and address come back exactly as printed, and the name may change (a
    known limit). Into Arabic: each paragraph reads right to left, the page isn't mirrored, and the
    kept codes read left to right. A contents page: its leader dots stay in the translated lines.
    Italic text comes out upright, in the phone's sans-serif.
  - The other answers: the same language twice (the line under the chips, the button off), a PDF
    with no text ("These pages have no text to translate."), a PDF needing a password (asked for
    once), a PDF of one page (no Pages field).
  - German at the largest font, Hindi at 200 % and the dark theme: the screen, the packs list, the
    dialogs and the result's notes have nothing cut off.
  - Usugami Lite and Usugami OCR: Home has no Translate PDF, and searching "translate" finds
    nothing.
- Usugami OCR: OCR works with the internet turned off, on a real ARM phone, with a few photographed
  pages in each language (one upside down); note the time per page. A poster or a sign photographed
  close up, and a postcard, have their very large words read whole.
- Usugami Lite: no OCR switch when creating a PDF, PDF to images or text says it can't read scanned
  pages, PDF to EPUB and PDF to Word say scanned pages go in as pictures, About shows "Usugami Lite", and searching Home for HEIC finds Images to PDF. Installed next to Usugami OCR, it is a separate app named "Usugami
  Lite" in the launcher; a PDF shared from one opens in the other.
- The About screen shows the license, privacy policy and notices.
- Open with: a PDF, a .docx, an .xlsx, a .pptx and an .epub each from the Files app, a browser's
  downloads and a chat or mail app: Usugami is listed once, by name, and with Usugami Lite installed
  too, each once under its own name; a .doc, a photo and a .txt don't list it. A page over 200 times
  as tall as wide opens, narrower than the others, in its shape and centred. A password PDF opened
  from Home or from another app asks once; Cancel in the password dialog and during "Opening…"
  goes back where the file was opened from. A large file from a cloud provider: "Opening…" shows at
  once and Cancel stops the copy.
- Usugami as the phone's PDF app: choose "Always" for PDFs. A result's Open shows the preview,
  Recent files open the reader, and Open with another app lists the other apps and not Usugami.
  Settings → Apps → Usugami → Open by default → Clear defaults undoes it.
- The reader's zoom: pinch in and out stays under the fingers; double-tap in and back; a sideways
  pan while zoomed in stops at the page's edges, and quick sideways swipes don't zoom; zoomed out to
  half, the pages are centred, the count gives every page at least half showing ("1-3 of 12"), and a
  finger beside them scrolls and flings them; zoomed in, the count gives the page filling the
  screen; at five times, small print at a page's right edge, on a turned and on a cropped page, is
  sharp and doesn't jump against the blurry part, and found matches sit on their words; a page far
  taller than wide is sharp all the way to its end, also the 1:20 strip zoomed; the zoom and page
  come back after turning the phone, also while zoomed, and after Android closes Usugami; TalkBack's
  Zoom in and Zoom out.
- The reader's memory: a 2,000-page PDF, a 150 MB scan and a poster page several metres long:
  scroll fast, zoom to five times and search; `adb shell dumpsys meminfo` stays flat.
- The reader's Back: opened from the Files app, Back returns to Files, and so do Cancel during
  "Opening…" and Cancel in the password dialog; Usugami opened later shows Home. Images waiting in
  Images to PDF are still there; with additions, the question comes first; in split screen and with
  predictive back (Android 14 and newer), no glitch.
- Restarts ("Don't keep activities", and `adb shell am kill` with Usugami in the background):
  while reading (page, zoom and search come back), while a .docx is converted (it starts again), in
  Annotate with items (they are there), in a preview (it reopens; a protected copy's asks for its
  password again, with an empty field, and Cancel returns to the result), and while a large file is
  copied in ("Usugami was closed before it had opened your file").
- A file opened with Usugami over an unsaved Compress result (the question; Keep, then leaving the
  tool opens it), over the reader with additions, over a running Images to PDF job (it waits), over
  each step of a scan (Back returns to it) and over the language screen of a fresh install.
- Documents in the reader: one of each kind, a 300-page book and a wide workbook; Cancel during the
  conversion; a .doc (its message); Save as PDF and its result (Share, Save, Print and the watermark
  switch); Annotate on a .docx, with Save as PDF hidden while Save PDF shows.
- Find text in the reader: Hindi, Arabic, a phrase across a line break, a turned page, "e" in a
  long book (the first 2,000 matches), closing during the search, and a scan (its message).
- Selecting text: the handles at half size, at 1 and at five times; across two pages; a handle
  dragged to the bottom edge scrolls the pages, and text selected there moves up above the Copy
  bar; Arabic or Hebrew, and vertical Japanese (the handles' ends, the text copied in reading
  order); a turned page; a form's filled-in text; a scan (Usugami Lite's own words in Usugami Lite);
  TalkBack's "Copy the text of this page" in the actions menu; "Text copied" below Android 13.
- Share and Open with another app from the reader: the receiving app sees the file's own name, a
  password PDF asks for its password there, Share then Open with another app copy it once, and only
  the last PDF's copy is kept. A 150 MB PDF: the share sheet comes after the copy, once for two taps.
- Save to Downloads from the reader's top bar (Android 10 and newer): the message names the file,
  which is in Downloads and first in Recent files; a second tap adds no copy; a PDF opened from
  Downloads is saved as "Name (1).pdf"; a password PDF asks for its password in another viewer and
  has no Print in Recent files; a 150 MB PDF shows the moving bar and is saved after Back. No
  button on a Word file, in a result's preview, with additions not saved, or on Android 9.
- Annotate, from the reader: on a password PDF and on a Word file (Save PDF; Save as PDF hidden
  meanwhile); a picture from the photo picker lands mid-page, on a PDF opened from Home and on one
  opened with "Open with", and again after Android closed Usugami while the picker was open; Keep over
  a file opened meanwhile, then Save PDF. With additions not saved, More has no Share, Print or Open
  with another app.
- Update over 1.6.5: with Edit PDF open (a shape added) or Rotate PDF open in 1.6.5, install the
  current release candidate with `adb install -r`. Usugami starts on Home without a crash.
- Documents to PDF: the picker on Android 8 or 9 and on Android 14 or newer shows .docx, .pptx, .xlsx
  and .epub files and ticks several; files from Google Drive work; one file of each kind picked
  together opens Word to PDF and names the other three; a large cloud file keeps Home responsive
  while it is sorted (a second pick meanwhile is ignored); "Don't keep activities" with the picker
  open still opens the converter.
- Back on Android 8.0 and 8.1, with Usugami just opened: the first Back on Home leaves the app. With
  a keyboard, the first arrow key moves the focus to Settings and Tab moves through Home. A tap on
  Home's search field brings the keyboard; Back closes it and the next Back leaves.
- Print: the preview on Android 8, 10, 13 and 16; paper size and orientation; a turned, a cropped,
  a filled and a signed PDF; the Usugami watermark on, then off; a PDF over 100 MB; turning the phone
  and changing the language with the print screen open; a Recent file deleted in the Files app
  (Usugami says so, and a Recent file's Print does nothing once Usugami has left the screen while the
  file was checked); the print spooler turned off; the four buttons on a 360 dp phone in English;
  a password PDF from the reader (no password asked in the print screen).
- Launcher shortcuts: a long-press on Usugami's icon shows Scan document, Images to PDF, Merge PDF and
  Compress PDF, in that order, with round lilac icons. Each with Usugami closed (also a cold start
  behind the language screen), on Home, in a tool with changes ("Discard your changes?"), on a saved
  result (it opens, no question), on an unsaved image or text result ("Discard what you made?"),
  during a long Compress (the message, and the job goes on), in Images to PDF (Scan document starts
  a scan whose pages join the images; Merge PDF opens over the images and Back returns to them),
  with Usugami in the background on the editor (Scan document opens the camera), on Choose a tool,
  and during a scan, on the Photos, crop and Filters screens (it brings the scan back). Not looked
  at yet: Samsung's launcher, a pinned shortcut after reinstalling, the reader with additions not
  saved (asks) or a file only read (opens), a shortcut while a picker or the print screen is open,
  and Android 16 and 8.
- Results that aren't PDFs, on Android 10, 13 and 16: a JPG saved to Downloads keeps its name and
  shows in a gallery, a .txt opens in a text viewer or says there is no app; on Android 8 and 9,
  Save as… offers the file with its type and name; Save to folder with images on another documents
  provider (an SD card, a cloud) doesn't double the ending; with the watermark on, a result of
  images shows no "Adding the Usugami watermark…" step, and later changes of the setting don't touch
  it.
- PDF to images or text: a text longer than 12 lines shows Show more and Show less, and after Show
  more, a few screens of scrolling and turning the phone, the card stays expanded near the place; a
  text over 20,000 characters ends with the "beginning" line; Hebrew or Arabic paragraphs are set
  from the right; copying 150,000 characters pastes whole, over 200,000 gives the too-long message,
  and Android 13 and newer show only the system's own confirmation; the notes on scans read with
  text recognition, failed pages, pages without text (Usugami Lite, the switch off, nothing found),
  forms and reduced images; the standard edition in flight mode with the switch on gives the "Text
  recognition isn't available" dialog ending "To get only the text that can be copied, turn off
  "Read pages without text" and try again."; Android closing Usugami during a run says "Usugami was
  closed before it had finished."; a real landscape PDF with /Rotate 90 and one with sideways labels
  on an upright page are read in lines; with TalkBack, choosing Text makes the button say "Convert
  to text", and a page tapped changes the count line.
- PDF to EPUB and PDF to Word with a few real PDFs (a long book with bookmarks, a paper in two
  columns, a scanned book with a text layer, one in Arabic): open each e-book in an e-book app on the
  phone and each .docx in Word, and compare with the PDF: the text in order, the headings in the
  table of contents (in Word, in its Heading styles), lists, tables and pictures in their places,
  web links on the same words, no running header left between paragraphs, and the notes under the
  result true to what is missing. Then a second PDF after the first: Start over, put in another
  PDF, convert it with other pages chosen: it is named after itself, has only its own pages, and
  shows only its own notes. Cancel while a long PDF is read, and convert again: the result is
  whole. Put Usugami in the background during a run and stop it
  (`adb shell am kill io.github.nath_goa.usugami`): it says it was closed before it had finished.
  One conversion of each kind on Android 8.
- Scanned pages in PDF to EPUB and PDF to Word: a PDF of a few scans and pages of text. In
  Usugami, with Read pages without text on, the scans' text is in the result and a note names the
  pages read; offline before text recognition was ever downloaded, the dialog ends "To convert now,
  turn off "Read pages without text" and try again."; with the switch off, the scans are pictures
  and the note says so. In Usugami Lite, the options say scanned pages go in as pictures, and they
  do. With no e-book app on the phone, Open says "No app on this phone can open e-books."
- Page layout with a finger on a real phone: the handles drag without scrolling or going back, and
  Back to editing keeps the box. Turned and cropped real PDFs, checked in two viewers; sheets of real
  PDFs (gradients, patterns, transparency, a scan, a filled form with comments, layers, shared
  resources); size and memory on a 300-page PDF and a long scan; huge PDFs, and Cancel leaving
  `cache/output/tools` and `cache/pdfbox` empty; 9 per sheet on a slow phone; a password PDF on
  Android 8; the Usugami watermark on the result; one sheets job in a release build of each edition;
  the sheets made on the paper the Paper size row shows; TalkBack on the crop preview, the step
  buttons and the count.
- Document info on a dozen real PDFs from different makers (Word, LibreOffice, Acrobat, a scanner
  app, a PDF/A file): their XMP is read, and a title changed in them reads back in Acrobat or with
  `exiftool -xmp:all`, the PDF/A identification still there. Remove all info on a PDF of several
  hundred MB and on one with thousands of pages finishes or cancels (out of memory says "Couldn't
  process this PDF"). Signed and password PDFs on a phone. Typing: fast, in Hindi, Japanese, emoji
  and right-to-left text, a long paste cut at 2,000 characters, the keyboard not covering the field,
  turning the phone with the keyboard open, the largest font, and TalkBack reading each row as
  "label, value" and the card after Remove all info. Android closing Usugami with the form changed
  and during a save; the cache cleared with Document info open or about to open (Settings → Apps →
  Usugami → Clear cache): "1 file was removed…" said once and the PDF put away; Back and removing
  the PDF ask only with changes; Back to editing keeps what was typed.
- Black and white: a real scanned PDF with JPEG 2000 pages and a real print PDF with CMYK JPEGs come
  out gray, the right way up, not blank and not negative (an Adobe-inverted CMYK JPEG looks as in
  the phone's viewers). TalkBack reads Compress PDF's Black and white row as one item with its
  title, detail and state.
- ID card: the camera's photo comes back as the card's side after Android closed Usugami behind the
  camera app, on Android 8 and on Android 16, also from the front's prompt on Home. A real card
  printed at 100% on A4 and on Letter measures 85.6 mm, and the PDF looks right in two viewers. A
  real card at Recommended and Extreme, zoomed to its small print, with the file size (under about
  400 KB for two sides at Recommended). With text recognition on, a word from each side is found in
  a viewer on its own side. The page finder on real card photos, also a light card with a dark band
  near its foot (a bank card's stripe), once outlined without its last 6% and still said found. Not
  tried yet: two 50-megapixel photos as a card's sides, and TalkBack through the flow. Home's search
  for "passport", "ID card" and "licence" finds Scan document alone; aapt shows no camera permission.
- Reorganize PDF with TalkBack: a page is read as a check box with its turn, the count and the
  field's messages are read as they change, each page has its actions, and the bar's buttons are
  named. `5,1` typed, then a tap on page 3, gives `1,3,5`; then Move earlier, then a blank page. The
  saved files in another viewer (bookmarks, links, form values, a password PDF), and Merge PDF's page
  mode. At 360 dp with the largest font, the header row and the bar (also in German) fit.
- Redact PDF's notice under Find text: in the light and dark themes and in landscape, a long list
  ending in "…", read once by TalkBack when it appears, no gap under the field while it is hidden,
  and gone once the PDF is removed and another added.

[CI](../.github/workflows/ci.yml) and the [release workflow](../.github/workflows/release.yml)
check APK permissions, Google code by edition, ML Kit registrars and 16 KB alignment.

Usugami's own process contacts no server: Android's download manager fetches the language packs,
`NoConnections.kt` refuses every http, https and ftp URL in the app, and a stand-in for OkHttp
(`app/src/standard/java/okhttp3/OkHttp.kt`) refuses ML Kit's request to Firebase. After updating
Google ML Kit, check by hand that this still holds:

- `./gradlew -q :app:dependencies --configuration standardReleaseRuntimeClasspath` lists no
  `com.squareup.okhttp3`, `com.squareup.okio`, Cronet or Firebase installations library.
- `NoConnectionsDeviceTest` passes. It fails if ML Kit calls anything of OkHttp the stand-in lacks,
  or if ML Kit registered with Firebase.
- In the release APK (`dexdump -d` of its dex files), nothing refers to `java.net.Socket`,
  `javax.net.SocketFactory`, `javax.net.ssl.SSLSocketFactory`, `java.net.DatagramSocket`,
  `java.nio.channels.SocketChannel`, `InetAddress.getByName` or `getAllByName`, the
  `InetSocketAddress(String, int)` constructor, `android.net.Network`'s `openConnection`,
  `bindSocket` or `getSocketFactory`, `android.system.Os.socket` or `connect`, `android.webkit.WebView`
  or `org.chromium`: in 4.0.0 the only network code left is `HttpURLConnection`, which
  `NoConnections.kt` refuses. `llvm-readelf --dyn-syms` on each `lib/*/*.so` shows no `socket`,
  `connect`, `getaddrinfo` or `sendto`.
- The release APK on an emulator started with `-tcpdump`, with its Wi-Fi off
  (`adb shell svc wifi disable`; the capture doesn't see the emulator's Wi-Fi): translate a PDF for
  the first time, again, and after moving the phone's clock 13 hours ahead. Usugami's uid
  (`adb shell dumpsys netstats --uid`) has traffic only while a pack downloads, and the capture
  shows only Google's download servers then (such as `redirector.gvt1.com`, a server on
  `gvt1.com` or `dl.google.com`; their names change), and never
  `firebaseinstallations.googleapis.com` or `firebaseremoteconfig.googleapis.com`.
- `adb logcat --pid` of the release app while it translates has no debug or info lines from ML
  Kit's Java code (R8 removes them, `app/proguard-standard.pro`). ML Kit's native code still logs
  the text it translates and the translation under the tag `native`.
- On an emulator without a working radio (Pixel_8_3 has none), Wi-Fi off leaves no network at all
  and the capture stays empty. Leave Wi-Fi on and read Usugami's uid in the `mAppUidStatsMap`
  list of `adb shell dumpsys netstats --uid` before and after each run instead: it grows only while
  the pack downloads (37 MB for Spanish), and the app's log shows ML Kit's request to
  `firebaseinstallations.googleapis.com` refused with `Usugami's process makes no connections`.
  The release APKs of Usugami and Usugami OCR carry only ARM libraries, so an x86_64 emulator runs
  them translated as arm64. There Play services can't load its text recognition for Usugami (PDF
  to images or text says "Text recognition failed" on a page that needs it, which a debug build
  reads): try that on an ARM phone. Usugami OCR's own engine reads there, slowly.

For the F-Droid scanner and the byte-for-byte comparison with release APKs, see
[Reproducible builds and F-Droid](../CONTRIBUTING.md#reproducible-builds-and-f-droid).
