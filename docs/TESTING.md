# How Usugami is tested

Usugami has three layers of automated checks, plus a manual pass on a phone or emulator before each
release. CI runs the first layer, lint and the release builds of all three editions on every push
and pull request (`.github/workflows/ci.yml`).

## 1. Unit tests for the PDF engine (JVM)

`core/` is plain Kotlin with no Android code, so its tests run on any computer:

```sh
./gradlew :core:test
```

They cover page layout and page sizes, EXIF orientation, JPEG parsing and metadata removal,
lossless PNG encoding, compression sizing, PDF syntax, the PDF writer, file names (also for
several PDFs made at once: cleaned, and told apart whatever their case), what Compress PDF keeps
for each of several PDFs (a level for all of them, one PDF's own level kept until the next level
for all, PDFs added and removed, and all of it packed for Android's saved state), page
selections such as `1-3;5;7-9`, pages to skip for several PDFs at once (read against the longest,
skipped in each PDF that has them, a PDF with every page skipped left with none to number), where
page numbers, watermarks and signatures go on pages that are turned (`/Rotate`) or cropped, where
a signature starts and how far it can grow, how big its image is, page lists written back as
ranges (`2,5-7`), the pages selected in Reorganize PDF (their places following them as pages are
moved and removed, the Selected pages field keeping what was typed while it names the selected
pages and otherwise showing them as ranges, and the selection packed into the saved state as
ranges, "1-5000" for every page of 5,000, and dropped when it doesn't fit), typed pages read or the
reason they can't be, and
where a form field's or comment's appearance goes when Flatten PDF draws it into the page. For
Annotate (Edit PDF's tools, in the reader) they cover how points on a page as shown map onto the
page's own coordinates for every
turn and crop, the pen's smooth curve and ellipses as cubic curves, arrow heads, moves that stop at
the page's edges, handles (a box's opposite corner stays put, a picture keeps its shape, text grows
within its font sizes), the size slider, which item a touch picks (outlines by their line, the
chosen one first), new items stepping aside from one already in the middle, and the items surviving
being saved and restored. For
Home's search they cover words being matched whatever their case and accents (and the Devanagari
nukta and candrabindu), split at punctuation, each word typed having to begin a word of the tool's
name, description or hidden words, in any order, tools named by the word coming first, and hidden
words in each of the app's nine languages (Hindi in Devanagari and Latin letters), the words for
working on several files at once ("batch", "plusieurs", "varios", "कई") finding only the tools that
do, and Reorganize PDF, and only it, found by the words of the two tools it replaced ("rotate",
"turn", "delete", "remove"). For files shared to Usugami they cover what kind each is, from its
type (any case, with
parameters), else its name, else the type the share was sent as, types that say nothing passed over,
and which kind a share of several kinds is taken as: the kind most files are, PDFs first in a tie.
For
Word and PowerPoint files they cover units and colors, telling .docx and .pptx files from old
binary and password-protected ones, list numbers and symbol-font bullets, table column widths,
where a paragraph breaks between pages, and how group shapes place their contents.
For Excel workbooks they cover number formats as Excel shows them: General in at most eleven
characters and narrower in a narrow column, Excel's built-in formats, digit placeholders, thousands
separators and scaling, percent and per mille, scientific notation, fractions, text around the
number, sections for negatives, zero and text, conditions, colors, broken codes falling back to
General, dates and times in the 1900 and 1904 calendars, another language's decimal sign and month
names, and any code with any value shown without an error. They also cover cell references from
A1 to XFD1048576, print areas and other defined names, column widths in points as Excel draws them,
rows and columns split into pages that fit, Fit to shrinking to the largest whole percent that
fits, the page order, paper sizes, palette colors with a tint, dates stored as text, escaped
characters, shared formulas moved to each cell, and headers and footers with their fields. For
Recent files they cover the last file saved coming first and one saved again moving up, the oldest
going past 50, an access given back only once no listed file needs it, and the list read back as
written, damaged text giving the files that can still be read.
For EPUB
books they cover HTML's named characters, links between the book's files, telling DRM from font
obfuscation, the character set and DOCTYPE of XHTML files, white space, CSS selectors, cascading,
lengths and font sizes, and table column widths. They also cover shrinking an embedded TrueType font
to the glyphs a PDF draws: glyph numbers kept, the parts of composite glyphs kept, the letters
FreeType's auto-hinter measures kept for each script drawn (Latin, also for digits alone, Greek,
Cyrillic, superscripts and subscripts, and all three for a glyph without a character of its own),
positioning tables left out while GSUB and GDEF stay, shorter offsets, checksums right, and fonts
left whole when they draw another script, have CJK ideographs, draw the rupee sign beside
Devanagari letters, have no readable Unicode character map, or are PostScript, variable, bitmap
or damaged (random damage never crashes it). For Redact PDF they cover where a box goes on a page
as shown (turned or cropped pages included), drawing, moving and resizing boxes and keeping them on
the page, where a new box goes, which box a tap picks, how big the picture of a page is (200 dpi,
smaller for huge pages), which pixels a box blacks out, what each box becomes with Black out the
whole line (along every line it lies on, across the page or down it, from the lines of its page),
and Find text: capitals, accents, ligatures, spaces and line breaks, and one box per line of a
match, also for text running down the page; Chinese, Japanese and Korean as written (a word
wrapped onto the next line at any character, a name with an ideographic space found with and
without it, Japanese and a Latin word with a sliver of room between them, the query's spaces
beside Chinese or Japanese dropped, Korean found across a line break but not across a space,
full-width letters and digits found by plain ones, half-width and ordinary katakana finding each
other); the next letter down a column (not the next column, not 15 points further down, also on a
turned page); and the list of pages Find text couldn't read ("3", "2, 5-7", eight entries and
"…"). For the ZIP file of several PDFs they cover the files going in as they are (stored, not
compressed again), in order and byte for byte, names made unique ignoring case and kept free of
folders, names in other scripts, progress, and stopping part way. For Usugami OCR's text
recognition they check the post-processing against PaddleOCR's own (fixtures in
`core/src/test/resources/ocr`, made with OpenCV and pyclipper by `tools/make_ocr_test_fixtures.py`):
the boxes found in a real probability map of the detection model, their scores, smallest
enclosing rectangles, decoding the recognition model's output for real lines (repeats, blanks and
the space), and also pieces of one line joined (also tilted, but not across columns, even close
ones, or with much smaller print, and not short words standing tall on lines one under the other,
also on a page turned a quarter round), which boxes are read as lines running down the page, the
reading order (columns, also with only a line height between them, pieces of a line, tilted and
upside-down pages, a line down the margin, lines fanned out by a photo taken at a slant), pages
with thousands of words read to the bottom, the size pictures are read and detected at (a long
screenshot isn't shrunk to its long side), the strips a large page is detected in, and where
over-long lines are cut. For text recognition in
both editions that have it, they check where a point of a picked image lands on its page (A4 with
a margin, Fit, landscape, turned a quarter, and every EXIF orientation and turn): exactly where the
page's own drawing matrix puts it. For cropping photos they find the page on synthetic photos (a
sheet with print on a darker wooden table, with noise): upright, tilted, photographed at a slant,
half in shadow or with the light falling off, with a folded corner, beside a pen and a cup, and on
a large photo, each corner within about 1% of the page's; they are unsure of a page with a corner
cut off by the photo or filling it, a small page, a round plate and a bare table. By its edges and colours,
they also find a page on a brighter table, a white page on an unevenly lit white desk (by the faint
shadow along its edges, also at a slant and under a hand's shadow), a page on a light grey desk only
a little darker than the paper, a page on a pale desk with a busy grain, and a white page on a pale
blue desk by its colour alone; they are unsure of tiles as large as a page and of a keyboard, and
find a page beside a keyboard on a 1200 by 1600 photo in under 400 ms.
On a textbook's page as wide as a tall photo (its left edge on the photo's border, desk above its
top edge, darkness below its bottom edge), they find the paper as far as it shows and not the
ruled table printed on it, and with the whole page on a dark table, the page and not its table or
the photograph printed on it; with the page running off the photo left and right they are unsure,
and on a page that fills the photo, of a table, an empty box with rules a pixel thin, a tinted
panel and a printed photograph, and of the lit part of a page under a hard-edged shadow. They find a page that runs off the photo at its
top, and in colour at its left with light wood as bright as the paper beyond its other edges,
that side the photo's border; they are unsure of a page across a corner of the photo, of a page
with only one edge in the photo, of a bare white wall, of a white table a page lies on (the page's
edges aren't joined to the table's) and of a book open across the photo up to its gutter. They
don't draw a page's sides on to a streak in the wood above it, and keep a dark band printed
across a page's top in its outline. They find a page all in the photo between dark bands along
the photo's borders, a page with a narrower printed sheet showing from under its top edge (the
page, without the strip of the sheet), a white page lifted off a white desk, by the shadow along
two of its sides, and a page on a white desk in a dim photo speckled with noise. On a photo of
sticks lying every way and on rectangles one inside the other, the search takes at most four
times as long as on a plain page. Some of what the search weighs has no photo of its own here and
rests on real photos kept outside the repository: a side ending at the page's corner where a
streak in the wood or a rule across a receipt passes by, the grain of a desk alongside a page, and
how many outlines are weighed.
They also check the largest four-cornered shape on a convex hull (against trying every four
corners), Otsu's threshold, and the corners: put in order round the page, turned with the page and
back, on the photo as stored for every EXIF orientation, which shapes make a page, and the
straightened page's size (shaped by its average edges, as large as its longest, at most 3000
pixels). For the page looks they use synthetic photos of a printed page (print in several sizes, a
bold heading, a black box, a faint pencil line, a red stamp) lit as a phone lights it: the light
falling off across the page, a hard shadow, a warm lamp, and noise. Black and white turns the
paper white (in the shadow too) and keeps the print black, fills bold print and the box, and keeps
the pencil line, where one global threshold can't; grayscale and enhanced make the paper white and
the ink dark, the lamp's tint goes everywhere, and the stamp stays red. They also check the paper
found under a box, transparency, a blank page, tiny pictures, enhanced written back into the photo
as it is made (the same as beside it), and the time a 12-megapixel photo takes. Lighten brightens
the photo but keeps its look, Super enhanced goes further than Enhanced but gives a faint stain no
more colour than Enhanced does, Ink saver leaves large dark areas hollow and keeps the outline of a
slanted marker stroke, the tone curves never turn back and keep white (the paper round a black bar
stays pure white in every colour look, Lighten too), brightness and contrast change every look, and
each colour look can be written back into the photo. A side of the crop dragged
moves across itself with its corners on the sides beside it (straight across when a side beside is
nearly parallel, and staying on the image), and a quarter turn names each corner for where it
lands. CCITT Group 4
compression is decoded by Java's own TIFF reader, for every run length of
either colour, print, noise, stripes and widths that aren't whole bytes, and is as small as Java's
own T.6 coder; the grey JPEG encoder's output is decoded by Java's JPEG reader at every size and
quality, its Huffman tables are made for each picture (no code over 16 bits, none all ones), and
the PDF writer stores black-and-white pages as CCITT G4 or Flate, whichever is smaller.

For the reader they cover how a file opened with Usugami is told apart: a PDF by "%PDF-" anywhere
in its first 1024 bytes (after a byte order mark or a blank line, not later), a ZIP file by its
first four bytes, and what the content says winning over the file's type and name, which stand
when the content says nothing. They cover the page in view (the one filling most of the screen,
the first on a tie), the pages the page count gives (from the first to the last at least half on
the screen, exactly half too, or filling at least half of it zoomed in: three whole pages, pages 2
and 3, a page with a third of the next alone, none when two pages zoomed in each fill a little under
half), which page lies under a point (gaps belong to none), a page's picture keeping
its shape within 1600 pixels across, 4 million pixels and 4096 pixels on its longer side (A4 at
1080 pixels, a 1:3 page, a 1:20 strip, a tablet's 2560 pixels, a page box of no size), zooming about
a point keeping what is under it there (in and out, at half size and five times), the sideways pan
staying on the pages and centring them when zoomed out, and the sharp part drawn when zoomed: what
it covers (what shows and a fifth of the screen each way, cut to the page), its cap of 6 million
pixels, none for a page off the screen, and when it serves again (after a small scroll, not after a
zoom of 10% or a scroll past its edge). For selecting text they cover a long-press taking the word
under it or within reach beside it (nothing far from text, a Chinese character or a kana alone), a
handle standing on the nearest glyph of the nearest line (also beside a line's end and in columns
down the page), a selection over pages (the first from its glyph, the pages between whole, the last
up to its glyph, from either end), one box a line, the text copied (a space between words, none
between Chinese characters, a line break between lines, "ﬁ" as "fi") and the handles swapping ends
in right-to-left text.

For PDF to images or text they cover the image size of a page at 100, 200 and 300 dpi, the caps of
12 million pixels and 8192 pixels a side (A0 at 300 dpi, a long strip, a page of a point), the
halving after running out of memory and where it stops, the names of the images, their ZIP file and
the text file ("Report_p3", "Report_images", a typed .pdf, .jpg or .png dropped, a blank or long
name), cleaning a line of text (ligatures, Arabic presentation forms with a vowel mark kept on its
letter, a byte order mark, control characters, trailing space), what counts as text, the gap rule
for Chinese and Japanese (full-width punctuation and half-width kana marks written without a
space), the list of pages a note shows, the preview's cut, and lines read by text recognition put
in reading order (columns one after the other). For the files a tool makes they cover a file's type
from its name's ending (PDF unless it ends in .jpg, .jpeg, .png, .txt, .epub or .docx, any case,
only the last ending) and from a MIME type (any image as an image, `text/*` as text, EPUB's and
Word's own types as an e-book and a Word document, everything else as a PDF).
For Documents to PDF they cover how a picked file is sorted: its kind by type, then name (an old .doc
counts as Word; PDFs, images and text are not taken), which files are worth looking into, the kind
most files are (Word before PowerPoint before EPUB before Excel on a tie), and what a ZIP file's
first entries say (EPUB by its mimetype or container, Word, PowerPoint and Excel by their folder,
nothing for a plain ZIP or an ODT file).

For Page layout they cover where a crop box drawn on a page as shown goes on the page itself for
every turn and earlier crop (worked by hand for pages turned 0, 90, 180 and 270 degrees whose crop
box doesn't start at 0,0), the whole page giving the page's own box, the box never leaving the
media box, a box under 3 points leaving the page as it is, sides and corners stopping at the page's
edges and at 5% of the page, which handle a touch takes (corners before sides, nothing in the
middle), the 1% step buttons stopping at their limits, and the box saved and restored; and for
pages per sheet the grid and the sheet's way round that draw the pages biggest (A4 pages at 2, 4, 6
and 9, 16:9 and 4:3 slides, a cover the other way round, ties), cells across then down within the
18-point margin and 9-point gap, pages of other shapes centred in their cells, the matrix that puts a
turned or cropped page upright in its place, US Letter or A4 paper from the first page, and the
number of sheets. For an ID card they cover where its sides go on their page: two sides at 85.6 mm
on A4, 10 mm apart and centred as a pair, one side centred, sides cropped at a slant still taken as a
card, passport-shaped sides at 125 mm, sides too big for A5 with a big margin shrunk together, Auto,
Portrait and Landscape, Fit pages, and zero or three sides refused; which images make one page (a
card's two sides next to each other) and where a card's back goes when it is added; a side keeping
twice the level's resolution (1011 by 638 pixels at Recommended); a PDF page drawing two images in
one content stream; and a card with rounded corners lying askew on a table found on a photo.

For Black and white they cover the gray of RGB (the luma the PDF standard gives), CMYK (dark inks
kept apart, black ink alone exactly black), Lab, CalGray and CalRGB, palettes and spot colours, each
colour space's initial colour, default decode and whether it is gray; the colour state of a page's
content (`rg`, `k`, `cs`, `sc` and `scn` written as gray, `q`/`Q` nesting, failures counted,
missing resources, default colour spaces); picture rows of 1 to 16 bits with /Decode, palettes,
tints and colour keys; and mesh gradients of types 4 to 7 kept byte for byte, records cut short
dropped and sizes refused. For Document info they cover cleaning a title or the like (control
characters, language escapes, cutting without splitting an emoji, PDF strings in ASCII or UTF-16
with their byte order marks, keywords split for XMP), PDF dates (with and without the offset's
apostrophes, Z, no offset taken in the phone's zone, partial dates, XMP's ISO 8601, impossible dates
refused) and Usugami's own strict XMP reader (an Acrobat packet, attribute forms, unusual prefixes,
UTF-16, entities and CDATA, and every refusal: DOCTYPE, an unknown entity, mismatched tags, 65
levels deep, over 2 MB, no rdf:RDF, UTF-32, Latin-1, cut off), and the XMP writer changing only the
fields asked for: the title replaced in both its forms, an emptied author removed, keywords as typed
with a dc:subject bag without repeats, `& < > "`, Chinese, Hindi and an emoji read back as typed,
other prefixes patched by namespace, and everything else in the packet (the author's list, rights,
dates, PDF/A identification, the wrapper) written as it was.

For launcher shortcuts they cover what a shortcut does wherever Usugami is: refused with a message
while a job runs, ignored while shared files wait or a question shows, asking over unsaved work in
a tool, opening over saved work, Home and Choose a tool, and in Images to PDF keeping the images
(Scan document starts a scan whose pages join them only on the plain image list; Merge and
Compress open over them); and a shortcut found by its id and nothing else.

For Translate PDF they cover how a page's lines are grouped into paragraphs to translate: a
paragraph of several lines one block and a short last line ending it, headings, running heads,
footers, table cells and list items apart, columns read side by side and never joined, lines given
in any order giving the same blocks, a centred title of two lines, a word broken at a line's end
joined again and a hyphen standing for a word's end ("Vor- und Nachname") kept with its space,
Chinese lines joined without a space, right-to-left paragraphs read from the right, indents and
hanging indents, a superscript, double spacing and each block's alignment; and, on pages laid out
as letters, invoices and articles are, short paragraphs kept apart, an address's lines and labels
one block each, an address on a line of its own a block, each row of a table a block, text that
only looks centred kept left-aligned, labels right-aligned together, each entry of a contents page,
a price list or a form a block of its own, each footnote starting at its number, a German
paragraph in a narrow column one block while the labels beside it stay apart, a ragged paragraph in
a narrow column one block while the short entries above it stay apart, and amounts set right under
each other each a block of their own (PDF to EPUB and PDF to Word group lines with the same code).
They cover what is
translated and what stays (web and e-mail addresses, file names, numbers, dates, amounts and codes;
Chinese, Japanese and Thai paragraphs with digits translated, and an address told from the words
around it); what is held back from the translator inside a sentence and put back (codes,
references, postcodes, IBANs, BICs, phone numbers and addresses, while amounts, dates, words in
capitals and names go to the translator), a translation whose placeholders are lost, doubled,
unknown or moved, other scripts' digits, right-to-left marks, and a long text held back piece by
piece as it is cut; a long block cut for the translator at
its sentences' ends, else between words, never inside a character (a long run of closing brackets
too), and joined again with spaces only between spaced writing; a translation fitted into its
place (left as it is when it fits, a paragraph growing down and a line towards its end, right to
left to the left and centred both ways, short of its neighbours and the margins, then made smaller
in steps of 7 % down to a smallest size, past which it runs on); the colour a block sits on and the
colour of its letters (a coloured band, white on dark, a rule through the ring left out, a contrast
of at least 3:1 measured as WCAG does); and a translated page's picture at 150 dpi, a huge page kept
in its shape within 12 million pixels. For Usugami OCR they also check that its Latin
dictionary has every German, Portuguese and Italian letter (ä, ö, ü, ß, ã, õ, ç, à, è, ì, ò, ù and
the other accented vowels, capitals too).

For PDF to EPUB and PDF to Word they cover the document made of a PDF's lines (`FlowBuilderTest`):
headings by their size, where a bold line at the body size is none, the short paragraphs of a page
whose smaller footnotes have more letters than its text staying paragraphs, and a title in capitals
over two lines one heading; running headers, footers and page numbers left out, a book's chapter
heads and Roman page numbers too, and a chapter's head over each of its pages, with the paragraph
they cut joined again, while a table's rows at the top and bottom of each page and its header row
repeated over the pages stay; photos that fill their pages with only a running footer under them
kept, and those pages found to go in as pictures of themselves; a drop cap going back to the start
of its paragraph; capital letters and Roman numbers before their items read as list markers; a
language the text isn't written in left out; a paragraph cut by a page's end joined with its rest,
with a footnote after it; a hyphen at a line's end kept where the document writes the word with
it; tables of rows of cells, one with cells missing read a row after the other, an Arabic table
with amounts keeping its header row and columns, and a table beside the next column keeping that
column's lines out of its cells; a picture going where it stands in its column; links staying on
their words in a heading, a list item, a table and lines joined across a hyphen; and a web address
its link shows broken at a line's end joined without a space. The writers are given every kind of
block: the e-book (`EpubWriterTest`) has its mimetype first and stored, every part parsing as XML
with characters XML can't hold left out, its mimetype without an extra field also when the
phone's clock reads before 1980, and its links around their words and their bold, italic and
raised parts, with their addresses escaped; the Word document (`DocxWriterTest`) has well-formed
parts with their content types, and hyperlinks in Word's Hyperlink style with one relationship for
each address. The links themselves (`WebLinksTest`): only http, https, mailto and tel addresses
kept, cleaned, and every other kind refused; spaces, a sentence's marks after it and a bracket or
quote without its other half left out of a link, and a link with no letter or digit no link; a
letter in the smallest link around its centre, or a quarter of its size above or below it, never
beside it (a full stop 0.39 points past LaTeX's box stays out); a link over most of the page no
link; and a page of 40,000 links finding each letter's quickly.

The request to rate Usugami is checked too (`RateRulesTest`): Google Play's page only
for the edition Google Play has, when Google Play installed it, and a star on GitHub for every other
copy; the question due once a result was saved or shared, not over a result left before it was
asked nor for a save that ended after its result was left, once while Usugami runs, and never after
an answer for good. The translations are checked as well (`TranslationsTest`): each language has
every English text and no other (the nine languages include Arabic, with its six plural forms),
with the same placeholders, plural forms and line breaks, apostrophes and quotes escaped, and the
store texts of both apps within F-Droid's limits.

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
looking for a tool on Home. That is the test's timing, not the app's (2.0.1 does the same): run it
again once the machine is quiet.

The tests run with Usugami's request to be rated turned off: their runner, `UsugamiTestRunner`,
does that before the first test. An edition's tests share one process, and Usugami asks once each
time it runs, so the question would otherwise cover the result screen of whichever test first saved
or shared a result. `RatePromptDeviceTest` turns it on for itself.

A full run of Usugami's tests (over 500 of them, about 25 minutes on an emulator) needs:

- **An Android 15 (API 35) image.** On an Android 17 image,
  `ImageTypesDeviceTest#tilesGiveTheColoursAndroidGives` fails on `tiles.heic`, a Display P3
  picture: asked for sRGB, Android 17's own decoders hand back its P3 numbers unconverted, so the
  test's reference is wrong there, while Usugami converts them right. It passed on Android 15 in
  3.0's full run.
- **The Play Store kept from updating apps.** On an emulator with Google Play, the Play Store
  updates apps during the run: that slows the screens enough for tests waiting a fixed time (such
  as `EditionDeviceTest` and `MarkSwitchDeviceTest`) to time out, and it can fill the storage so
  that the next install fails. Block only the Play Store's network, leaving Google Play services
  theirs: `adb shell cmd connectivity set-chain3-enabled true`, then
  `adb shell cmd connectivity set-package-networking-enabled false com.android.vending`.
- **A network.** Some tests need the internet (see the end of this section); an emulator's saved
  state can start it in airplane mode, which must be turned off.
- **Nothing that stops Gradle's daemon** while the tests run (`gradlew --stop` anywhere on the
  computer ends the run part way).

They use small synthetic PDFs, a made-up Word report and a made-up slide deck in
`app/src/androidTest/assets` (the two Office files are rebuilt with `tools/make_office_fixtures.py`,
which needs python-docx and python-pptx), and check, with PDFBox text extraction:

- Documents to PDF with compression off. Compare the cleaned JPEG bytes from the report and slide
  deck, render a cropped and mirrored photo twice, and check a rotated translucent picture, shape
  and slide background. Check original dimensions over spreadsheet cells and in an EPUB, with
  text and bookmarks intact. Compare Less and Extreme, then reopen a batch and check the
  remembered setting and the JPEG in each result.
  Check GIF, BMP, transparent WebP, HEIC and AVIF, and both strips of a TIFF in either byte
  order with raw, LZW, Deflate or PackBits data.
- split: selected pages, separate ranges and combined output
- merge: file order and page mode (reorder with buttons and by dragging, rotate, remove), with pages
  left out gone from the file, PDFs added still going at the end, and no copy, result or PDFBox
  scratch file left once the tool is left; and a PDF with a form field PDFBox can't read (its list
  of parts is a number), can't draw (a text alignment that is a name, a check box whose look is
  empty, in a form that asks viewers to draw its fields) or with no name, joined to another PDF
  with a form in both orders: both PDFs' pages and the other PDF's fields are in the file
  (`aDamagedFieldCostsMergeAndReorganizeNothingOfTheOtherPdfs`,
  `aFieldPdfBoxCannotDrawCostsMergeNothingOfTheOtherPdf` and
  `aFieldWithNoNameCostsMergeAndReorganizeNothingOfTheOtherPdf`)
- reorganize: the new order, pages turned on top of the turn they had (an inherited one too) and
  keeping an inherited page size, pages from another PDF (one with a password too) put in after the
  last selected page, blank pages the size of the page before them as it shows, Undo, a page left
  out gone from the file, and links between pages kept still working. Pages only turned or removed
  are saved in place: only a turned page's `/Rotate` changes (every other key, and the content of a
  page left alone, stay as they were), and nothing of a removed page is left anywhere in the file
  (its text, a form field's value, its bookmarks, tags and the pictures only it used); bookmarks to
  the pages kept still lead there, a link to a removed page leads nowhere, page labels are kept, a
  nested page tree stays nested with its inherited size and turn, an empty page list is refused with
  nothing left, a damaged page tree that lists one page twice keeps its pages in order when the
  second is removed, and a first PDF with no tags whose page lists a number among its annotations
  (and a link) saved with a page of a PDF with tags put before it, with the page order, the link
  and the tags of the added PDF all there
  (`aMainPdfWhosePageHoldsANumberAmongItsAnnotationsIsReorganizedWithATaggedPdf`), and a first PDF
  with a field PDFBox can't read, or one with no name, saved with a page of a PDF with a form put
  before it, keeping that field in its form (the first and the last of the three tests named under
  merge). The selected
  pages are turned and removed together, one Undo step each, the last page is never removed, and
  the selection follows a page moved and survives the process being recreated, also 5,000 pages of
  it
- flatten: field values and a ticked check box become part of the page (by text extraction and by
  rendering), a field left without an appearance drawn, a comment with no appearance of its own
  drawn, no fields or widgets left, links kept, a dynamic XFA form removed and the rest flattened,
  nothing to flatten reported (an XFA-only form too), a form and a PDF with only a comment, whose
  pages list a number and a name among their annotations, flattened all the same (fields, comment
  and ticked box baked in, only the link left:
  `flattenIsNotStoppedByEntriesOfTheListOfAnnotationsThatAreNoAnnotations`), a form with a field
  whose place is a number, a ticked box whose look's box is a number, a comment whose place is a
  name and a field whose list of parts is a number flattened all the same (the field with no look
  of its own and the one with the damaged list baked in, the other three not drawn, no field left,
  only the link left: `flattenPassesOverTheDamagedAnnotationsAndBakesTheOthers`), a drop-down and a
  list box whose value is a list of names costing only themselves
  (`aChoiceFieldWhoseValueIsAListOfNamesCostsFlattenOnlyItself`), and cancelling
  leaving nothing behind; several PDFs at once, each under its own name, with what flattening each
  says (what it says of several said once, naming them all), one with nothing to flatten left out
  and named (and no result when none has anything), and cancelling leaving nothing
- compress: all three levels, selectable text kept, never larger than the original; several PDFs
  at once, each at its own level and under its own name (two alike told apart), a PDF that can't
  get smaller kept byte for byte and said so, a damaged one named while the others are made (and
  no result when none is), PDFs with a password asked for in turn, the levels and names kept when
  the process is restarted, one PDF compressed as before, cancelling leaving nothing behind, and
  each PDF of the result saved on its own, into Downloads (without a second copy) or into the
  document "Save as" made, also after the process was restarted while that screen was open, which
  PDFs were saved kept as a flag for each; Save to Downloads failing partway keeping the PDFs it
  copied (marked saved, and not copied twice when saved again); and PDFs picked together that can't
  be opened named, in one message
- password-protected PDFs: opening with the password, then split, compress and a page turned
- files shared to Usugami: copied in at once and kept by name (the app's own copy gone), PDFs taken
  in by a tool without being copied again and still there when the process is restarted, the kind
  most of the files are taken and the others and those Usugami can't use named, a file without type
  or extension taken as the share says, PDFs with a password asked for, files that can't be opened
  named (together, worded for them all; one shared alone told about as one picked), files that
  couldn't be read told about as shared files (images as images), files waiting kept when the process
  is restarted (copies cleared from the cache dropped and said, leftovers deleted), files lost when
  the process is restarted while they were being copied in or taken in said once, files of another
  kind shared while others waited left out and named, dropped files and a tool put away while taking
  them in leaving nothing behind, a share still waiting its turn not dropped with the files before it,
  another tool taking the PDFs without what the last one did (a PDF Reorganize PDF added going with
  its pages), a PDF made not shared to Usugami itself, and which tools one PDF and several PDFs go to
- page numbers: each in the chosen corner of the page as shown (also on turned and cropped pages),
  none on skipped pages, checked both by text positions and by rendering the pages; several PDFs at
  once, each under its own name, pages to skip read against the longest and skipped in each PDF
  that has them, a PDF with every page skipped left out and named, one that can't be read named
  while the others are made, and cancelling leaving nothing
- watermark: centered along the shown diagonal of every page, translucent or opaque, real text with
  accents, Hindi shaped correctly, and text that no font on the phone can draw refused; several PDFs
  at once (one with a password among them), each under its own name, text no font can draw refused
  before any is made, one that can't be read named while the others are made, the first one's
  preview kept (also while it is made) when another is removed, and cancelling leaving nothing
- signature: the image lands exactly where the preview put it on upright, turned and cropped pages
  (checked by where the PDF draws it and by rendering the pages), starts in the lower right, has a
  transparent background, is trimmed to the ink at 300 dpi, adds little to the file, and leaves the
  other pages untouched
- annotate (Edit PDF's engine): on upright, turned and cropped pages, a filled box, a pen stroke, an
  arrow, text and a picture each land where the preview put them, checked by where the page's
  content draws them (paths, the image's corners, the text's position, baseline and size) and by
  rendering the pages (each item's color where the item is); the picture keeps its transparency; a
  highlighter is see-through and multiplies, so text under it stays dark; Hindi text matches
  Android's own shaping and placement when rendered; a sideways photo comes out upright as JPEG;
  pages without items keep their content stream byte for byte; a form field or a comment under an
  item or a signature becomes part of the page under it and the others stay, also on a PDF whose
  page lists a number and a name among its annotations, which come out the same and without those
  two (`PageEditsDeviceTest.itemsAndSignaturesCoverTheFieldsAndCommentsUnderThem`), and, on a PDF
  with a field whose place is a number and a comment whose place is a name, boxes over those two
  and over the field with no look of its own, and a signature over that field: the field becomes
  part of the page and the damaged ones stay as they were, in the same order
  (`PageEditsDeviceTest.damagedAnnotationsCostAnnotateAndSignNothingOfTheOthers`); Undo, Redo,
  drags as one change, and the items surviving a trip through a Parcel as Android saves them;
  cancelling leaves nothing behind
- Word and PowerPoint to PDF, with the made-up report and deck and with small files the tests
  write themselves: page sizes (A4, A5, landscape sections, 4:3 and 16:9 slides), the text, numbered
  and bulleted lists, tables split over pages with their header row repeated on each, page breaks,
  headers and footers with page numbers, headings bold and larger, pictures where the document puts
  them and decoded no bigger than needed, slides in the presentation's order (not the files'),
  hidden slides left out, progress by page and slide, old .doc and .ppt files, password-protected
  files, other files and XML with a DOCTYPE refused, and cancelling leaving nothing behind; several
  files at once, each into a PDF of its own name (two alike told apart), progress for each, an old
  .doc file among those picked named with why it was left out (two named together, worded for
  both), the files and their names kept when the process is restarted, one that can't be converted
  named while the others are made, books sharing the page size chosen, no copy left behind when the
  files are put away while another is added, and cancelling leaving nothing behind
- Excel to PDF, with small workbooks the tests write: values as their formats show them (shared
  text, a number with thousands, a date, a percentage, TRUE, an error, a formula's last value, and a
  formula with none showing itself), text running on into empty cells but not into a filled one, a
  number too wide for its column showing as ###, a merged title centered across its cells, wrapped
  text growing its row and breaking after a hyphen, hidden rows, columns and sheets and a value only
  a data bar shows left out, an empty sheet making no page, pages numbered through the whole
  workbook, only the pages with something on them printed however far the sheet reaches, the file's
  paper, orientation and title rows (and a paper chosen for all going over the file's), a wide sheet
  fitted to the page width but never below half size, or on pages across when asked not to, with
  every column once; old .xls, password-protected and other files, and a Word document picked as a
  workbook, refused with their own messages, a workbook with nothing to convert saying so, and
  cancelling leaving nothing behind
- Recent files: a PDF saved to Downloads twice listed once, with its name, type and size; Home's
  Recent files heading (a heading for a screen reader), a tap opening the file in another app with
  access to read it, Share handing it on (not to Usugami itself), and the file leaving the list once
  deleted in another app; Remove from list and Clear list (after its question) leaving the files in
  Downloads; a document made with the system's "Save as" screen still readable once the activity it
  was given to has gone, also through the list read back as after a restart, and once that access is
  taken back all the same, still listed, with a tap saying it can't be opened and offering Remove
  from list; and a file saved into a picked folder leaving the list when deleted in another app,
  with Usugami giving back its access to the folder
- EPUB to PDF, with small EPUB 2 and EPUB 3 books the tests write: A5 and A4 pages, chapters in the
  reading order (not the manifest's), each on a new page, page breaks from the style sheet, HTML's
  named characters, lists and tables, hidden parts and scripts left out, headings larger and bold,
  the cover first (also one the book only declares), pictures, an SVG drawing replaced by its
  description, bookmarks from an NCX file and from a navigation document (places further into a
  chapter too), the title, author and language, fixed-layout books at one page each, a damaged
  chapter, progress by chapter, a book of over 400 pages written in parts and joined with its
  bookmarks, a book without container.xml, books with DRM refused (scrambled fonts alone accepted),
  other files refused, and cancelling leaving nothing behind
- redact: with a made-up PDF that hides one word everywhere a PDF can keep text (upright, turned
  and cropped pages, a form drawing, a comment, a form field, the document details, XMP metadata, a
  bookmark, a named destination, an attached file, JavaScript, tags, private application data and
  a thumbnail), the word is gone from the redacted file: text extraction finds nothing on any page,
  and neither does a search of every string and decoded stream, through PDFBox and straight from
  the file's bytes. The word is drawn in red, and the redacted pages have no red pixels left. Find
  text boxes every letter of every match and no other word; the boxes are black where they were
  drawn, page sizes, crop boxes and turns are kept, redacted pages are one 200-dpi picture each
  (lossless in grey for text, JPEG for photos), comments on them become part of the picture, the
  page without boxes keeps its content, its form field and its look pixel for pixel, an image only
  a redacted page showed is emptied although every page lists it, password-protected PDFs work,
  the boxes come back after the process is stopped, and cancelling leaves nothing behind; and a PDF
  whose page lists a number and a name among its annotations, which viewers pass over (made by
  `withEntriesThatAreNoAnnotations` in `TestPdfs.kt`), is redacted like any other
  (`RedactionDeviceTest.aPageWhoseListOfAnnotationsHoldsWhatIsNoAnnotationIsRedactedLikeAnyOther`):
  the preview is a copy of its own with the field's value, the field that had no look and the
  comment square drawn and no list left, Find text boxes the field's value over its words and the
  note by what it says, and after Redact PDF, for a boxed page and for every page as a picture, no
  string of the field or the note stays anywhere in the file (through PDFBox and in the file's
  inflated bytes), the page is a picture with no list of annotations, the comment square no box
  covers is in the picture and the field's value is black; and a PDF with four damaged annotations
  (a field whose place is a number, a ticked box whose look's box is a number, a comment whose
  place is a name and a field whose list of parts is a number, made by `withDamagedAnnotations` in
  `TestPdfs.kt`) is redacted like any other
  (`RedactionDeviceTest.aDamagedAnnotationCostsRedactPdfNothingOfThePagesOthers`): the preview is a
  copy of its own with the field that has no look and the field whose list of parts is a number
  drawn and the field whose place is a number and the comment whose place is a name not, Find text
  finds what the preview shows, and after Redact PDF, for a boxed page and for every page as a
  picture, none of the four texts searched for (those of three damaged annotations and of the
  note) stays anywhere in the file (through PDFBox and in its inflated bytes) and the page is a
  picture with no list of annotations
- redact, fonts and the two switches (`FontCleanupDeviceTest`, `RedactionDeviceTest`): a font the
  redacted pages share with pages that stay forgets the letters only they used (TrueType, CFF,
  Type 1 and Type 3, checked in the file and with Android's own PDF reader); a font that numbers
  its letters by first use, as LibreOffice and cairo write it, is numbered again, and the page
  that stays looks and copies out as before; the same holds for a font a form only lists, cairo's
  fonts without a space in their list, LibreOffice's emoji pictures, cairo's CFF fonts and
  LibreOffice's and cairo's Type 1 fonts, with two versions of the page that went coming out with
  the same font; a font that can't be numbered again stays as it was and is counted for the
  message, and so are a font whose box still says what only a redacted page showed, one a page
  that stays shows only inside text that stands for other text or bare while its entry in the list
  for copying text is a group of letters, and the fonts of a face LibreOffice wrote as several
  subsets of 255 letters where a page that goes may have shaped the split (a split of another
  kind, such as cairo's or Chrome's, is not counted); with **Save every page as a picture** or
  with a box on every page the fonts are emptied, also one a form lists for a field no page shows;
  **Black out the whole line** stretches a box to both edges of the page, from top to bottom for
  writing that runs down the page, for a box drawn by hand too (the lines of the page are read for
  it, a box on writing running both ways becomes two bands, and Redact waits until the pages with
  boxes are read), and leaves the small box at the corner of a comment alone; both switches are
  off again for another PDF. The device tests of the fonts, in `FontCleanupDeviceTest`, are
  `aFormThatOnlyListsAFontIsNotWrittenInItSoTheFontIsNumberedAgain`,
  `aCairoFontWithNoSpaceInItsMapKeepsItsThirtySecondLetterSoItIsNumberedAgain`,
  `aFontWhoseBoxIsTheBoxOfALetterOnlyThePageThatWentShowedIsCountedNotNumberedAgain`,
  `aLibreOfficeFontOfEmojiPicturesIsNumberedAgainSoTwoVersionsOfThePageThatGoesComeOutTheSame` (on
  two documents LibreOffice for Windows 26.8.3 itself wrote with Noto Color Emoji),
  `aCodeAPageThatStaysShowsOnlyInATextReplacementIsCountedThoughTheFontIsNumberedAgain`,
  `aCodeAPageThatStaysShowsBareIsCountedWhereItsMapEntryIsAGroupOfLettersThePageThatWentTyped`,
  `aCairoFontOfACffProgramIsNumberedAgainSoTwoVersionsOfThePageThatGoesComeOutTheSame`,
  `aCairoTypeZeroFontOfACffProgramIsNumberedAgainSoTwoVersionsOfThePageThatGoesComeOutTheSame`,
  `aLibreOfficeType1FontIsNumberedAgainSoTwoVersionsOfThePageThatGoesComeOutTheSame`,
  `aCairoTypeOneFontOfALatinEncodingIsNumberedAgainWithItsCodesKeptSoTwoVersionsOfThePageThatGoesComeOutTheSame`,
  `aFaceLibreOfficeSplitAt255LettersIsCountedWhereAPageThatGoesMayHaveShapedTheSplit` (four small
  PDFs written by a script, not by LibreOffice, named `split-subsets-lost`, `-order`, `-last` and
  `-ordinary`: two subsets and three pages with no font program; both subsets are counted where
  the page that goes is the first and where letters were first shown in another order, and
  nothing is added where it is the last, where it shows letters of the last subset only, and for
  two subsets of fewer than 255 letters) and
  `twoFullSubsetsThatBeginOnTheSamePageAreJudgedInTheOrderTheyWereBegunInEveryTime`
  (`split-subsets-tied.pdf`, written by a script, with three subsets of which the first two begin
  on one page: read fifteen times, counted three every time), and those of the whole line are
  `aHandDrawnBoxOnATurnedPageIsBlackedOutDownItsLine` and
  `wholeLinesWaitForThePagesLinesAndGoWithThePdf` (in `RedactionDeviceTest`). In the engine's JVM
  tests (`CffReorderingTest` with 15 tests, `Type1ReorderingTest` with 17, `FontForgettingTest`
  with 10, `FontReorderingTest` with 12 and `ContentTokensTest`) the same rules run on made-up fonts
  and content, and a font put in a new order has to hold exactly the letters that are left. A new
  name tag never begins with DF or DLC, which MuPDF takes for a DynaLab font and draws through the
  font's own hinting (`FontReorderingTest.aTagNeverBeginsWithTheLettersMuPdfTakesForADynaLabFont`,
  over 100,000 programs, and
  `aNameIsDynaLabToMuPdfWhereItsRealPartOrItsTagSaysSoAndOnlyThenNamesAreNotAlike`), and a font's
  list for copying text that loses a letter is written in one form whatever its parts were
  (`FontForgettingTest.aMapThatLosesAnEntryIsWrittenAgainInOneFormWhateverItsSectionsWere`).
  `RedactionTest` checks the whole line without the page's lines, a box stretched as before
  (`withoutLinesABoxIsStretchedAsBefore`), along every line a box lies on
  (`aBoxIsBlackedOutAlongEveryLineItLiesOn`), the wait for the lines of the pages with boxes
  (`pagesWithBoxesWaitForTheirLines`), and a raised letter or a note's number on a level line
  counting as on a line across, not down (`aRaisedLetterOnALevelLineIsOnALineAcrossNotDown`,
  `aRaisedNoteNumberIsBoxedAsOnALineAcrossNotDown`).
- ZIP of several PDFs: a split into one PDF per page and one PDF per image (two pictures named
  alike) each go into one ZIP file holding exactly those PDFs, byte for byte; it is shared as
  application/zip through Usugami's file provider, named after the run, or written into the document
  picked (replacing a longer one), and saving it counts as saving the PDFs. Cancelling leaves no ZIP
  file and no message, PDFs cleared from the cache are reported, and so is a "Save as" answered
  after the PDFs have gone, and starting over clears the ZIP file
- fonts: those Android's PDF writer embeds whole are shrunk to the glyphs drawn (serif styles,
  monospace, a font with hinting instructions of its own, Greek, Cyrillic, superscripts, digits
  alone, accents on capitals), the Hebrew font is left whole, and the pages then render pixel for
  pixel the same at three sizes, read the same, and take a fraction of the space; the two parts of
  a long book share one copy of each font
- Compress PDF with limits. Three copies of the same scan get different limits, including one
  too low to reach. Read the saved sizes and the caption as text. Check cancellation between
  attempts, a grayscale retry, an already small scan kept byte for byte, an exact boundary,
  decimal commas and local digits, a mixed batch across process restart and the note on a
  result that did not fit. A large limit must still remove a password and a previous Usugami
  watermark, and still honour Black and white. Check an unlocked PDF against an unreachable
  limit too
- Fill PDF form on the emulator. Tap a field on the page, type, untick a box in the accessible
  list, recreate the activity and read the saved PDF's fields. Check cropped and rotated pages,
  a widget with no page pointer, nested fields and inherited protection, custom check marks and
  export text, clearing an answer and filling the same copy again. Flatten a Latin-font form
  filled in Hindi and check for ink where both the new and the old answers belong. A restored
  draft must belong to its own PDF, and XFA forms must be refused
- the screens, through the accessibility tree a screen reader uses: Home's six section headings
  (View, Create PDF, Organize, Edit and sign, Optimize and protect, Convert from PDF) with each tool
  under its own, in order (PDF to EPUB and PDF to Word after PDF to images or text); Home's search finding tools by name, description and hidden
  words (any case, accents or word order, tools named by the word first) in one list without the
  headings, saying when nothing matches, the line with the count read out as it changes, the clear
  button, the search surviving the activity being recreated and coming back after a tool opened from
  it, Back clearing it before leaving Usugami, French words finding French tools ("supprimer"
  finding only Reorganize PDF, "annoter" and "modifier" Read and annotate), "spreadsheet" finding
  only Documents to PDF and "docx", "slides" and "e-book" finding it, "rotate" and "delete" finding
  only Reorganize PDF, and "edit", "annotate", "draw", "highlight", "text", "open", "view" and "read"
  finding Read and annotate; Reorganize PDF's pages as named check boxes kept in step with the
  Selected pages field (a tap writes `2`, Select all writes `1-3` and turns into Select none, the
  bar says "Page 2" or "Selected: 3 of 3"), every selected page turned at once, Remove refusing to
  take every page ("Keep at least one page."), pages typed that don't exist selecting nothing and
  explained once a page is tapped, a page typed and removed with the bar, two pages tapped in one
  frame both selected, leaving with a page turned asking first, the saved `alpha_reorganized.pdf`,
  a blank page added and undone, a page removed with a screen reader's action, and the pages and
  the selection surviving the activity being recreated; Home and Choose a tool without Rotate PDF,
  Delete pages and Edit PDF; Flatten PDF's line saying what it does and its message when there is
  nothing to flatten; Annotate, opened from the reader: Save PDF not there before anything is
  added, text typed in a dialog and moved with a button, a filled rectangle from the Shape menu with
  the line saying it only covers, Undo and Redo, the text reachable and chosen by a screen reader
  even under the rectangle, an arrow and a pen stroke (with injected touches) on page 2, all of it
  surviving the activity being recreated, More without Share, Print or Open with another app once
  Save PDF shows, the saved `alpha_annotated.pdf` with the items where they were put and page 3
  untouched, Back to editing returning to Annotate on page 2 with the four items, and Back to
  reading showing "2 of 3" with the items and Save PDF still there;
  turning pages with buttons, the page-number positions and watermark colors as named radio
  buttons, a chosen position surviving the activity being recreated, the messages for pages to
  skip that can't be used, and a signature drawn on the pad (with injected touches), put on a chosen
  page with the arrow buttons, surviving the activity being recreated, saved where the buttons
  moved it, and still there after going back from the result, and Word and PowerPoint to PDF refusing
  an old .doc file and a document picked as a presentation with their messages, and a picked
  document surviving the activity being recreated and the result, and after Start over the next
  document's PDF named after that document; EPUB to PDF refusing a file that
  isn't a book and a book with DRM with their messages, and the book and A4 surviving the activity
  being recreated; Redact PDF's Find text boxing a phrase on every page, a box added, moved and
  widened with buttons, the preview naming the chosen box and stepping to the next, a box drawn
  with injected touches, all of it surviving the activity being recreated, deleting a box, "Remove
  all" asking first, the redacted result, and the boxes still there after going back from it; Take
  photo with the camera app caught and answered (it may write the file it is given): the scan's
  Photos screen, then the crop screen on the page found, a corner moved with a screen reader's
  actions and another chosen like a radio button and moved with the arrow buttons, both kept
  through the activity being recreated, a page's Crop button opening it again with Back, Next and
  Done, and the message on a phone without a camera app; a corner dragged with injected touches
  past the others and back, staying under the finger while the hint says the corners make no page,
  with the image not moving; a side dragged moving across itself, its corners going along the sides
  beside it; Rotate left and right on the crop screen turning the page, cropped as it was; the
  scan's Filters screen, its looks as radio buttons, every page starting on Enhanced, the look,
  brightness and contrast kept through the activity being recreated and reaching the page shown, or
  every page of the scan with Same filter for all pages, and a look given to every page with Apply
  to all pages on a page cropped again, which each page then says to a screen reader; Scan
  document's title read as one heading; Scan document's Take photo opening the camera over the
  editor, and a scan from Home that leaves no page going back to Home (the camera closed without a
  photo, or saying it took one it never saved, and an image that can't be read), also after a
  document shared to Usugami opened its tool over the scan and Back came back to it, while once a
  page was kept the editor stays, also when that page is removed; Scan document's Upload images
  cropping the images one after another, "Page 2 of 5" under the title and in the name a screen
  reader hears, with Next on each, and Stop cropping leaving the rest whole and going on to Filters;
  the
  result screen's "Share or save as ZIP" menu for a split and for one PDF per image, with the share
  screen and the "Save as" screen it starts caught and answered (the type, the name and the ZIP
  file written), and no such button for a single PDF; Compress PDF with two PDFs: the level for
  all and one PDF's own level and name, kept through the activity being recreated, how much
  smaller each got or that its original was kept, and each PDF's own Open, Share and Save (with
  "Save as" caught and answered, and Save to Downloads); Add watermark with one PDF as before, then
  with two (the watermark for both, previewed on the first, one PDF's own name, the result);
  Word to PDF with two files (each one's name, the button to add more, one button converting both);
files shared to Usugami from Downloads, as another app shares them: one PDF opening Choose a tool with
every PDF tool, kept through the activity being recreated, Split PDF chosen opening with it and going
back to Choose a tool, and Back from there going Home; two PDFs offering only Merge PDF and the tools
for several, Compress PDF chosen with both; a Word document opening Word to PDF and a text file shared
with it named; a PDF shared over a result not saved asking first, and kept, opening once the tool is
left; a PDF shared while a PDF is being made waiting for it, then asking, and discarded; a PDF
with a password asked for on Choose a tool; images shared over Choose a tool waiting in the
editor, Choose a tool keeping its PDF and the tool opened from it going back to it, then Back from
there showing the images; images shared over Word to PDF opened for a shared document waiting for it
too; and a Word document shared over a result kept, then a PDF shared once Word to PDF shows it,
opening Choose a tool;
  Home's search finding the five tools that take several files (Documents to PDF, Add page
  numbers, Add watermark, Compress PDF and Flatten PDF) by "several", "batch" and "many";
  Settings → Appearance starting on the phone's
  setting, then Dark and Light holding through the activity being recreated, Usugami being opened
  again and the first-launch language screen (each checked by the configuration, the colors the
  window draws and the status bar icons), both the way Android applies it from Android 12 and the
  way Usugami applies it itself on older versions
- crop, with synthetic photos of a test page (a coloured square in each corner, a line across its
  middle) lying at a slant on a table: the page is found within about 1% (also on a photo stored
  sideways with an EXIF orientation) and not on a bare table; the straightened page has the page's
  shape, each corner's colour in its corner and the line straight across the middle, from a JPEG,
  a PNG (which stays a PNG) and a 17-megapixel photo (made at most 3000 pixels long), with no EXIF
  data or location left. Through the view model, a photo the camera app saves into the file Usugami
  gives it joins a scan, and once the photos are done the crop screen opens on the page found; Next
  crops it and keeps the photo, cropping again starts from the photo with the corners as they were
  and turned with the page, Whole image puts the photo back, and the pages cropped before are
  deleted (a page cropped again only once a saved state no longer names it); corners that make no
  page are refused and crossed ones put in order; a photo cancelled or not saved, the photos
  discarded on the Photos screen (one still being added too), and Discard photo on a scan's only
  photo leave no file; no PDF and no ID card can be made while a scan goes on, with the camera open,
  on the photos, while the crop screen opens or shows, or on the Filters screen; cropped pages and
  an open crop screen survive the saved state; a crop not finished when Android stops Usugami is
  made again from the saved state, with the look given meanwhile (also a page cropped again, whose
  new crop was made before Android closed Usugami), a photo the camera app hands back as Usugami
  starts again joins the scan, a page removed while it is cropped goes without a message, and a page
  whose photo the system cleared from the cache stays, at start and when made into a PDF. The turn
  chosen on the crop screen and the look, brightness and contrast chosen on the Filters screen
  reach the page, which opens on them again when it is cropped again, while the next scan's pages
  start on Enhanced with the sliders at 0; Apply to all pages on a page cropped again gives every
  page the look, brightness and contrast and leaves each its turn, and reaches an image still being
  added; a scan's uploaded images go through the crop screen in order, one removed meanwhile left
  out (and out of the count at once), and Stop cropping, also while the next is being opened, leaves
  the rest as they were added and goes on to the Filters screen, every page on Enhanced; and a scan
  goes on when Usugami starts again from the saved state, without the images still being added, and
  on to the Filters screen after the last
- a scan through the view model (`ScanDeviceTest`): the photos waiting for Done in the order taken,
  with no crop screen; then each cropped in turn ("Page 1 of 2"), its page made in the background;
  Back going to the image before, once its page is made, with the corners it was given or as the
  whole image, and from the first image back to the photos with none lost; Next on the last going
  on to the Filters screen, every page on Enhanced; Discard photo going on to the next image, or to
  the Filters screen after the last, and ending a scan of one photo with the pages from before kept
  and no file left; an uploaded image still being added when cropping stops joining the Filters
  screen whole, with the look every page was given; each stage as it was when Android starts
  Usugami again (the photos, also with the camera open for the next; the crop screen; the Filters
  screen with the page shown and Same filter for all pages); and a page removed at each stage left
  out at once, the scan ending with its last page
- a scan's Photos and Filters screens on their own (`ScanPhotosAndFiltersDeviceTest`), over real
  photos, their state held by the test: a photo taken out with its button, Take another and Done
  handed on; Done off with no photo (the other button then says Take photo) and while a photo is
  still being added; Back with photos asking first (Keep stays, Discard discards) and without
  photos leaving at once; on the Filters screen, a page tapped chosen, a look, Same filter for all
  pages, Save and Back handed on; a slider handed on once let go, not at each step, and a screen
  reader's change at once; and a scan of one page with no row of pages and no switch
- a scan through the real screens (`ScanFlowDeviceTest`), with a made-up camera app: the whole flow
  from Take photo to Save; Back on the photos (asking first, Discard going Home), on the crop
  screen (the image before, and from the first to the photos) and on the Filters screen (the last
  image); a photo taken after going back from the Filters screen starting on Enhanced; Discard
  photo; the camera closed without a photo; Take another after coming back from cropping; a scan
  started from the pages screen adding its pages after the others and giving them alone its looks;
  the pages screen out of reach while a scan goes on, and the Scan document and Images to PDF
  shortcuts bringing the scan back at the same stage after Merge PDF opened over it; each stage
  kept when the phone is turned and when Android stops Usugami; a screen reader working the
  scan's screens; and Start over on the PDF of a scan from Home, after which the images picked
  with Photos on the empty pages screen go through the crop screen and Filters again (one picked
  with pages there joins them as it is), while Images to PDF opened with its shortcut, after that
  scan was left for Home, adds the images picked as they are, also after Start over
- with **Compress pictures** off, compare the embedded JPEG against the original with metadata and
  the motion-photo trailer removed, and compare the decoded pixels of an ID card, a WebP after
  restart and an Ink saver page. Check a second PDF's sideways scan, crop beyond the preview limit,
  turn and grayscale, and the cleanup of the first PDF if the second original is missing.
  Read the first and last rows of a full-size tiled HEIC, cancel partway through decoding and check
  the private cache. Check the default, hidden levels, larger-file note and remembered level across jobs
- page looks, with a photo of a page in shadow: each look in the PDF as it needs (black and white
  and Ink saver a 1-bit CCITT G4 image, grayscale a one-component JPEG) at the compression levels'
  sizes, drawn by Android's renderer and by PDFBox with the paper white and a black bar black (in
  Ink saver hollow, in Lighten the shadow softened, not taken out), brightness and contrast reaching
  the page; the size of an A4 page in each look at each level (logged; black and white a fraction of
  the photo's); and through the view model, a look for one page or for every page, a page opening on
  its look, a scan's pages starting on Enhanced (once, not on the look chosen last) and taking a
  look one by one, as the page shown, or all together with Same filter for all pages, never the
  other pages of Images to PDF nor an image shared meanwhile, the switch turned off changing
  nothing, the looks staying through going back to cropping, Save putting the scan's pages after
  the others in its order, and the looks kept through the saved state; and each colour look made in
  the picture itself, the same as beside it
- the OCR text layer, in the editions with text recognition: Devanagari and Latin text together,
  and text that follows tilted lines
- text recognition with Google ML Kit (Usugami only, `app/src/androidTestStandard`) in English,
  French, Spanish and Hindi (French and Spanish accents kept), German, Portuguese and Italian text
  with umlauts, ß, tildes, cedillas and grave accents, lines on a tilted page, an ID card's two
  sides (the page reported once, a word of each side found lying over its own side), that a failed
  or cancelled recognition leaves the PDFs untouched, and that an image under 32 pixels on a side
  is read rather than refused
- in both editions with text recognition, a photo of a printed page (stored sideways with an EXIF
  orientation, then turned in the editor) made into a PDF at Extreme: its small print, too small to
  read in the PDF's 100-dpi copy, is read from the photo as picked, and the text of a known word
  lies over that word on the page; and a photo of a page lying at a slant beside a sticky note,
  cropped to the page found on it: the page is read as cropped, so the note (read from the photo
  itself) is left out, and the title's text lies over the title on the straightened page; and a
  page in black and white still gets its text layer, and reads word for word as the PDF draws it
- Usugami OCR's built-in text recognition (`app/src/androidTestOcr`): its native library loads (the
  test emulator has 16 KB memory pages), the English and Hindi test pages are read word for word into
  the text layer (the time per page is logged), a page upside down is read the right way up with
  its text layer turned to match, the native bridge answers bad input (wrong sizes, a recycled
  bitmap, a closed network, a missing model) with exceptions instead of crashing, every
  character the models' dictionaries hold is written into the text layer (circled digits too),
  rather than as a space, German, Portuguese and Italian letters are read (umlauts, ß, tildes,
  cedillas and grave accents), an ID card's two sides are each read onto their own side, and PDF
  to images or text reads a page that is only a picture of printed words for its text
- Translate PDF's engine (Usugami only, `PdfTranslationDeviceTest`), with a made-up translator that
  writes a text's letters backwards, so a translation is easy to tell from its source: paragraphs
  replaced by their translation as real text, an amount left on the picture; only the pages chosen,
  with the title and bookmarks translated (a bookmark under one to a page left out moving up); no
  form fields, comments, metadata or scripts kept, a field's value translated as the page's text;
  cancelling at any point leaving no file; a paragraph the translator fails on, or whose translation
  no font draws, left as it was; packs gone midway ending the run; a turned page translated as it
  shows; a password-protected PDF; a poster-sized page, and many pages with memory staying flat;
  pictures and blank pages kept as they are; scans read with text recognition (made-up and real),
  their hidden text layer ignored, their lines given their paragraph's size, and a scan with a
  watermark still read; tilted and upside-down text left as it is, on scans and on pages of text;
  other scripts drawn as real text in their direction, and Japanese and Chinese with their own
  letter shapes; without text recognition, the pages with text still translated; the progress
  following pages drawn late and coming back after text recognition downloads; in a language text
  recognition can't read, only a page with a picture said to look scanned; a page of very many lines
  left as it is; a longer translation growing over no box or picture; the language detected from
  the first pages with text, and that of a PDF starting with a contents page told without its
  leader dots; a footnote whose number a space follows starting at its text; a clause's number
  kept apart from its text, and a note's raised number, also one raised with a text rise, not read
  into its word; a hint just under a box painted over in the paper's colour; codes and addresses
  the translator changes held back and put back, with a made-up translator, and coming back as
  written from ML Kit's real translator into English, Hindi and Arabic; and French to English with
  ML Kit's real translator
- ML Kit's translation itself (Usugami only, `MlKitTranslationDeviceTest`), with real language
  packs: Spanish's downloaded, used to translate and deleted, English built in; French and Tagalog
  detected; a full storage told apart from other download failures; cancelling stopping the download
  in Android's download manager, also a second time; and the download's progress counting only its
  own packs and never going back
- Translate PDF's screen (Usugami only, `TranslateToolDeviceTest`), with an engine of the test's own
  and no network: Home listing the tool and its search finding it in every language; the languages
  starting as detected and as the app's, and the same language twice turning the button off; packs
  missing from the phone asked about before a run, which ends at the result with its notes; From and
  the pages belonging to their PDF, through the activity being recreated, Back to editing and Start
  over; a PDF whose text can't be read as its language is detected leaving From to the user (no
  crash); a page that can't be drawn named; the text-recognition dialog offering only what this
  screen has; a run's result kept when the language is detected just before it; and a pack that
  can't download said in a dialog. Its list of packs (`TranslatePacksDeviceTest`) leaves English
  out and deletes a pack
- Usugami's own process contacting no server (Usugami only, `NoConnectionsDeviceTest`): URL
  connections failing at once, before a name is looked up, to any host (also a server of the test's
  own on the phone's loopback address, which a plain socket reaches), also with a proxy set for the
  phone, and ML Kit's own request to Firebase refused the same way
- the editions: text recognition (an engine, the text layer's font, the OCR switch in the
  Convert sheet with its text-language menu, and Home's words for Images to PDF in all nine
  languages) in Usugami and Usugami OCR and nowhere in Usugami Lite, the Google notices only in
  Usugami, Translate PDF only in Usugami (`TranslateAbsentDeviceTest`: in Usugami Lite and Usugami
  OCR no such tool and no text of it, and Home neither lists nor finds it), and each of the nine
  languages known from its phone's locale (Portuguese from Portugal, German from Austria and
  Indonesian written "in" too), a language Usugami lacks falling back to English
- signing a form and shrinking an attachment found in each language by the words of the job
- feedback from an empty search, Settings and About. The email and GitHub screens are caught
  before they open. Both get only the editable prompt, even with a private name and a second
  recipient in the search, and Cancel returns to About
- the request to rate Usugami (`RatePromptDeviceTest`), on the real screens with the share screen
  and the pages caught: not asked over a result before it is saved or its share screen opened; asked
  a moment after Share, and after a save, once while Usugami runs; Not now remembering nothing, so
  the next run asks again; Star on GitHub opening github.com/Nath-Goa/usugami and Don't ask again
  opening nothing, each remembered for good; and, with Google Play given as the installer, Usugami
  OCR asking for a rating and opening its own page in the Play Store app, the other two editions
  still asking for a star
- opening files: Usugami is in Android's "Open with" list once, under its own name, for the six PDF
  and document types, and for binary data, a ZIP file or no type when the address ends in .pdf,
  .PDF (after several dots too), .docx, .xlsx, .pptx or .epub, but not for binary data without such
  an ending, a text file, an old .doc or a file: address (on Android 15 and on Android 8); a file
  opened is copied in at once and waits for the reader, also through a process restart; a restart
  during the copy is told once and nothing waits; what a file is is told by its content (a Word file
  without an ending, a PDF called .txt), and a text file, an unreadable address and an address
  ending in .pdf that can't be read, whose app gives no name or type, are refused in words of their
  own; the file opened last wins, and a PDF shared afterwards takes its place
- the reader: a part of a page turned a quarter and cropped, drawn at 8 pixels a point, matches the
  whole page drawn (the dark pixels within a pixel), and the box Find text gives a word there covers
  that word's pixels and nothing near it; a 40-page PDF searched from page 31 marks page 31's match
  as soon as pages 31 to 40 are in, ends with all 40 matches in page order and the same match still
  marked, goes round with Next and Previous, isn't pulled back by earlier pages coming in, and
  leaves nothing found when stopped; a Word file opened is made into the PDF the reader shows (named
  after it, in its place), Save as PDF makes a result under the document's name, and an old .doc
  gets the converter's message and leaves nothing; the copy handed to another app (Share, Open with
  another app) is whole, named as a PDF, reused for the same PDF, left as nothing when cut short and
  one PDF's at a time; on a page turned a quarter and cropped, "Hello world" reads as written, as
  one line, a long-press on the second word's dark pixels takes "world" with its line box over those
  pixels, and a page that is only a picture has no text to select
- Documents to PDF's picks, through the view model: two presentations, a document and a text file
  give PowerPoint to PDF with the two decks in order and the left-out messages in order; a .docx and
  an EPUB without an extension are known by their content; a text file without one is named and
  nothing opens
- print: the PDF handed to Android's print system byte for byte, nothing written once printing is
  cancelled, and a file that has gone failing rather than printing nothing; a PDF saved to
  Downloads and listed in Recent files read back with the bytes saved, and not once deleted in
  another app (Android 10 and newer); Print opening Android's print screen from the activity, which
  covers Usugami and closes with it (it must run once below Android 13 to tell anything); skipped on
  a phone that can't print
- launcher shortcuts: Usugami started in French lists its four shortcuts in order (scan, images,
  merge, compress) with the French tile names, each opening this very app with its action and
  target; a shortcut used waits in the view model until taken, and the next one, the same again,
  still arrives; a shortcut that starts Usugami before a language is chosen is kept for after the
  language screen
- results that aren't PDFs: a JPEG and a .txt file left byte for byte as they were with the Usugami
  watermark on, each opened and shared with its own type (`*/*` for both together), and saved to
  Downloads under their names and listed in Recent files as `image/jpeg` and `text/plain` (Android 10
  and newer); a tool's job that makes no file shows no result and says its message word for word,
  and the progress a job reports shows while it works
- PDF to images or text: pages drawn as a viewer shows them (upright, turned a quarter, cropped to
  its top half, at the expected pixel sizes), a PNG without alpha of a password-protected PDF with a
  filled form field drawn in, a 5000-point page reported as reduced and within the caps, and a cancel
  after two pictures leaving none behind; the text of a page in its lines as the page breaks them,
  one empty line between pages, UTF-8 without a byte order mark, a turned page and a label turned a
  quarter on an upright page read in their lines, nothing of pages without text, of a form field's
  value or of text below a crop box, a Hebrew line in reading order, Japanese down the page (upright
  and turned) a column to a line, two Korean words down a column with room between them one line
  with a space; text recognition read only for pages without text (a page with only a filled field
  read with its field, an empty page never), its lines top first, a page it fails on named and the
  rest kept, nothing made when it can't get ready or when no page has text, and nothing left (the
  .txt or its spool) when a run is cancelled while a page is read; through the view model, a
  two-page PDF with a 5000-point poster page becoming `Poster_p1.jpg` and `Poster_p2.jpg` in
  `Poster_images.zip` with the poster noted, kept through the saved state, pages without text with
  "Read pages without text" off giving each edition's message, a page without text noted in
  `Mixed.txt`'s result, and the name example under the field cut exactly as the images are
- PDF to EPUB and PDF to Word's engine (`DocumentReadingDeviceTest`, on PDFs made in the test,
  `TestPdfs.flowPdf` among them): two columns, a heading, bold and italic, a list, a picture and a
  second page read in order; a page without text arriving as a picture of itself, and a blank page
  not at all; forty pages without text, more than one page renderer draws before it is made again,
  each arriving as its picture and in order; a stamp with see-through parts drawn over each page's
  own words a picture of its own on each page; a picture written into the page's content (an inline
  image) taken; photo pages with only a running footer arriving as pictures of themselves; Japanese
  written down the page in upright glyphs read a column at a time; a right-to-left line drawn a word
  at a time from the right read in order; and an e-book and a Word document made of the test PDF,
  alone in the output folder, every part parsing as XML, the picture in the file once, and read back
  by Usugami's own EPUB to PDF and Word to PDF with every word once and in order. These pass on
  Android 15 and on Android 8.0. A page with a comment is counted as one that has comments or form
  fields also when its list of annotations holds a number and a name, and a page with only a link
  or only a hidden note is not
  (`aPageWithACommentIsCountedAlsoWhenItsListOfAnnotationsHoldsWhatIsNoAnnotation`)
- PDF to EPUB and PDF to Word's web links (`DocumentLinksDeviceTest`, on PDFs made in the test): an
  e-book and a Word document made of a PDF with web and e-mail links each have their links on the
  right words, in a heading, a line, a list item, across two lines (as two links, and as one with
  /QuadPoints), on a line running up the page and on a page turned 90° with its crop box away from
  the corner, with one relationship for each address in Word, and every word once and in order; no
  link from a javascript: link, a link to another page, or damaged, hidden and zero-size links; a
  number and a name first in the page's list of annotations costing it none of its links; none of
  the first PDF's links in a second PDF with the same words at the same place; and a page of 2,000
  links, each on its word, made in under 10 seconds
- page layout, on PDFs made in the test: Crop giving the chosen pages a crop box that is the chosen
  share of the page as shown (to 0.1 point) and leaving the other pages, the text, five bookmarks,
  two form fields and the links as they were; a page turned 90° and already cropped cropped where it
  shows, also when a damaged page tree lists it twice; Pages per sheet making two A4 sheets from a
  password PDF without a password, pages across then down as text (a filled field's value drawn in),
  only forms on the sheets (nothing turned into a picture), a border round each page, and no links,
  comments, form or bookmarks; a turned page landing upright at the top left of its cell with what a
  crop box hides not showing; a cancel leaving nothing in `cache/output/tools`; and pages that share
  one list of every picture each getting a form listing only its own
- document info, on a fixture with info everywhere a PDF keeps it: `/Info`'s four fields (a
  PDFDocEncoding é read right), both dates as the moments they name, the apps, version and size,
  XMP's title and author filling what `/Info` lacks, a compressed packet in a password PDF read and
  one padded past 2 MB refused, and a signed PDF said to be signed; saving a title in Devanagari,
  Chinese and an emoji with the author emptied gives a PDF without a password whose `/Info` and XMP
  have just those changes, the same `/ID`, the PDF/A identification and rights still there, the page
  turn, crop box, link and bookmark as before, a packet with a DOCTYPE dropped and said, and an `/ID`
  of two numbers made random; Remove all info leaves no `/Info`, `/Metadata`, `/PieceInfo` or
  `/CreatorInfo` anywhere, no `/LastModified` on the page, a new random `/ID`, and none of the
  fixture's eleven secrets in the file's bytes, with only a title typed as well; through the view
  model, a PDF whose copy was cleared put away with its message, a text typed a change until it is
  the PDF's again, a line break typed or pasted one space, Undo after Remove all info, the form kept
  through the saved state (asking before leaving even before the info is read again), and the PDF
  saved as `report_info.pdf` with only the title typed
- black and white: a PDF made in the test with text in RGB red, a CMYK rectangle, a blue line, a spot
  colour at full and half tint, a tiling pattern, a form, an inline picture, a soft mask, a square
  comment, a link with a blue border, a shading, a pattern with hard colour stops, an RGB JPEG, a
  picture with see-through parts, a 2-bit palette, a CMYK picture, a picture with a colour key and an
  8-bit spot-colour picture with `/Decode [1 0]`, compressed with Black and white: no page left in
  colour, the text extracting the same, no content setting a colour but a gray, the soft mask's group
  byte for byte, the comments' colours gray, and Android's renderer drawing the pages with no colour
  and the original's lightness; a mesh gradient and a colour space that can't be read left with
  their pages named, a spot colour or palette that can't be read keeping its colours, colour nothing
  shows (a link with no border, an unused form or photo) not counted, and cancelling leaving no PDF;
  with the switch, a coloured PDF that can't get smaller coming out gray, a PDF with only gray kept
  byte for byte, a scan's colour photo one gray JPEG smaller than in colour, a password PDF gray
  without its password, and with several PDFs only those asked for gray; JPEGs in a spot colour or
  with an inverting `/Decode`, CMYK JPEGs (with and without an inverting `/Decode`, with a soft
  mask), JPEG 2000 pictures and a JPEG drawn in two bands each coming out a gray JPEG as light as the
  original drew, while a JPEG 2000 the renderer can't decode or with its transparency in its data
  leaves only its page in colour, bytes untouched, and PDF thumbnails still draw after it (on
  Android 8 too; the pictures come from `tools/make_gray_fixtures.py`, Pillow 12.3.0, run without
  `-I`); with the switch off, Compress is byte for byte what it was; and through the view model, the
  messages naming a PDF still partly in colour and one gray but no smaller, the outcome kept with the
  result after a restart, and a result kept by 1.6.5 coming back with none
- ID cards: an ordinary page and a two-sided card made into one PDF at Recommended, the card's sides
  sharing the second page, each 85.6 mm wide, centred across and as a pair down the page, front above
  back, each kept at twice the level's resolution (1011 pixels of 1712); made one PDF per image, the
  card one PDF named after its front; the card's sides sorted, moved (also by drag and drop) and
  removed together, by either side, through the saved state; the flow through the view model (the
  front a photo, the back an image chosen, each on its own crop screen with its look, a side
  discarded on its crop screen asked for again, the flow kept through the saved state, No back side
  and Add back side, Cancel while the front is still being added adding nothing, and a card whose
  front went while its back was cropped keeping its back alone)
- Chinese, Japanese and Korean, on PDFs made in the test with stand-in fonts that have no font file
  and no ToUnicode map: Find text reads Japanese, Simplified and Traditional Chinese and Korean in
  the encodings TCPDF, FPDF, iText and older Acrobat write, with one box per line and no page listed
  as unread; wrapped words, a spaced name, full-width and half-width letters; writing down the page
  in a vertical font, on an upright page and one turned a quarter, with one box over a word's cells,
  digits in a column part of the word, a word wrapped into the next column boxed in each, and Korean
  down a column found with and without the space; a page with a font naming a CMap PDFBox lacks,
  glyphs that read as nothing, a character outside the first plane or a form that can't be read
  listed as unread while the rest is searched, and those pages kept through the saved state; and a
  form whose fields are set in such fonts kept as it is by Merge PDF and Reorganize PDF (values kept,
  not redrawn, NeedAppearances still on, also for widgets only on the page and a CMap of the PDF's
  own), by Flatten PDF (both fields kept fillable) and for a text note in such a font
- the screens of 2.0.0's new parts: a PDF opened from another app showing in the reader with its
  name and "1 of 3", shown anew when opened again, Go to page to page 3 kept through the activity
  being recreated, Find text with the keyboard's search key ("Match 3 of 3", Next going round, Close
  search taking the matches away), More, Tools to Choose a tool, and Back leaving Usugami; Read and
  annotate on Home opening a file in the reader, a Compress result's Open showing a preview with its
  name, Go to page and Open with another app (no Tools) and Back returning to the result; a saved PDF
  tapped in Recent files opening in the reader; a word long-pressed and copied, the page's "Copy the
  text of this page", and its Zoom out showing the three pages counted "1-3 of 3"; Documents to PDF
  opening PowerPoint to PDF with the decks picked and naming the document left out; Print buttons on
  the result screen and a Print action on a Recent file; a
  launcher shortcut over an unsaved PDF asking "Discard this PDF?", Keep leaving it and Discard
  opening Merge PDF empty; PDF to images or text's button saying "Convert to images" or "Convert to
  text", the text result with its card and Copy putting the whole text on the clipboard; results of
  images saying "Your images are ready", with no watermark switch and no page count; Page layout
  cropping with its buttons, keeping its box, choice and pages through the activity being recreated
  and saving `alpha_layout.pdf`, and Pages per sheet naming its preview "The first sheet, with 3
  pages" and saving one sheet whose pages are still text; Document info showing the title with Save
  PDF off, then Remove all info emptying the fields, saying "Will be removed" and saving; Compress
  PDF's Black and white row off at first, kept through the activity being recreated, worded for all
  PDFs with two, still on after Back from the result, and "Page 1 is still partly in color" under a
  PDF it couldn't fully turn gray; an ID card scanned front and back from Home's button onto one
  tile, and Cancel from the front going Home, No back side and Add back side (in Usugami and Usugami
  Lite); Redact PDF's notice naming the page Find text couldn't read; the three new tools opening from
  Home and taking a PDF; and the first-launch screen and Settings scrolling to all nine languages,
  German picked from the Convert sheet's text-language menu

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
  and no slower than in 1.6.1, and their colours in the PDF match the same photo saved smaller.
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
  sideways and cropped: on A4 they look as in 1.6.1, on the label they are small and leave most of
  it clear, and on the poster they can be seen with the whole page on the screen.
- Reorganize a PDF: drag a page, add the pages of a password-protected PDF and a blank page after a
  page turned sideways, undo, and save. Remove a few pages of a PDF with bookmarks in Reorganize
  PDF. Flatten a
  filled-in form and a PDF with comments, and check in another viewer that nothing can be edited.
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
  in a large script, or many emoji): redact its first page, and the message about fonts must
  come (where pages that stay show at least two of the face's subsets); redact its last page, and
  it must not. A pixel difference of the edge pixels of a few letters in Poppler at 250 or 300
  dpi, where nearly all of a font's letters were taken out, is known and not a failure.
- Sign PDF in landscape and in the dark theme: the pad fills the screen, drawing feels smooth, and
  dragging the signature doesn't scroll the screen (a swipe off it does).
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
  Annotate with items (they are there), in a preview (it reopens), and while a large file is copied
  in ("Usugami was closed before it had opened your file").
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
- Annotate, from the reader: on a password PDF and on a Word file (Save PDF; Save as PDF hidden
  meanwhile); a picture from the photo picker lands mid-page, on a PDF opened from Home and on one
  opened with "Open with", and again after Android closed Usugami while the picker was open; Keep over
  a file opened meanwhile, then Save PDF. With additions not saved, More has no Share, Print or Open
  with another app.
- Update over 1.6.5: with Edit PDF open (a shape added) or Rotate PDF open in 1.6.5, install 2.0.0
  with `adb install -r`: Usugami starts on Home, without a crash.
- Documents to PDF: the picker on Android 8 or 9 and on Android 14 or newer shows .docx, .pptx, .xlsx
  and .epub files and ticks several; files from Google Drive work; one file of each kind picked
  together opens Word to PDF and names the other three; a large cloud file keeps Home responsive
  while it is sorted (a second pick meanwhile is ignored); "Don't keep activities" with the picker
  open still opens the converter.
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

CI and the release workflow also check the three APKs' manifests with
`.github/scripts/check-apk-permissions.sh`. It fails if an APK requests any permission besides
the app's own signature-level `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (and, only for Usugami.apk,
which the workflows mark with `--standard`, `INTERNET` and `ACCESS_NETWORK_STATE`, which Translate
PDF's language packs need), or if a library brings
back an upload backend for ML Kit's usage metrics or the EmojiCompat startup initializer. They
check with `.github/scripts/check-no-google-code.sh` that Usugami Lite and Usugami OCR contain no
Google ML Kit, Play services, Firebase or DataTransport classes (listed with apkanalyzer and R8's
mapping) or manifest entries, with `.github/scripts/check-mlkit-registrars.sh` that R8 kept
what ML Kit needs in Usugami, and with `.github/scripts/check-16kb-alignment.sh` that every native
library is stored 16 KB aligned in the APK (`zipalign -c -P 16`) and that the 64-bit ones have
16 KB-aligned segments (`llvm-readelf`), as phones with 16 KB memory pages need.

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

The F-Droid workflow (`.github/workflows/fdroid.yml`) builds Usugami (the OCR edition) and Usugami
Lite the way F-Droid does, with fdroidserver and the recipes in `.fdroid.yml` and
`fdroid/io.github.nath_goa.usugami.lite.yml`: it runs F-Droid's scanner on the source and on the
APKs, and for a release's commit checks with `apksigcopier compare` that the APKs it built are the
release's APKs byte for byte, apart from the signature (reproducible builds). It runs for every
release tag, and from the Actions tab for any branch, tag or commit. CONTRIBUTING.md explains how
the builds stay reproducible.
