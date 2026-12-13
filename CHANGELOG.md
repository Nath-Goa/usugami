# Changelog

All notable changes to Usugami are listed here. The format is based on
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html) from 1.2.0 on.

## [Unreleased]

## [4.4.0] - 2026-12-13

### Added

- **Tell us what's missing** in Settings and About, and **Ask for this tool** when a search finds
  nothing. Open a draft in your email app or a public discussion on GitHub. Usugami sends nothing
  itself and includes no files, search words or device details.
- **Fill PDF form** lets you tap text fields and check boxes or choose them from a list.
  Save a copy you can fill in again, or use Flatten PDF to make the answers part of the page.
  Standard PDF forms are supported, including answers in a script the form's font lacks.
- **Compress PDF** can aim for a file under a size you choose. Set a different limit for each
  PDF if needed. Text stays selectable. If the limit is out of reach, the result says so and
  you get the smallest copy Usugami found.
- **Compress pictures** in Images to PDF and scans can keep the original resolution,
  including both sides of ID cards and pages with crops or filters. The switch and the last
  compression level are remembered. Location data and motion-photo videos stay out of the PDF.
- **Documents to PDF** can keep full-resolution pictures in Word, PowerPoint, Excel and
  EPUB files. Choose a compression level or turn it off for the whole batch. Documents
  remember their own settings, including when saved from the reader.

### Changed

- Home finds tools by jobs such as “sign a form” and “make a PDF smaller to email” in all nine
  languages. The store descriptions lead with those jobs, and the download guide explains which
  edition to choose.

## [4.3.0] - 2026-12-13

### Added

- **Italian and Arabic**: pick one on the first-launch screen, in Settings → Language, or on
  Android 13 and newer in the phone's own language settings for Usugami. Every screen and message
  is translated, Home's search knows the words Italian and Arabic speakers use for each tool, and
  the store texts come in both. Usugami now has nine languages. **Arabic screens read right to
  left**: the screens turn round, and a PDF's pages, crop handles and pictures stay as they are.
  Numbers are written 0-9 in Arabic too, so a file size or page count matches the page numbers
  drawn next to it.
  - Home's search finds an Arabic tool typed without vowel marks, with another form of the hamza,
    with ه for ة, or as a noun without its article.
  - A page list typed with the digits an Arabic or Hindi keyboard writes, or with an Arabic comma
    or semicolon, is read as the pages it names.
- **Text recognition in Italian**, accents included (à, è, é, ì, ò, ù): in Usugami with the same
  download as English, French or German, in Usugami OCR built in, and it starts on the app's
  language. The download sizes stay as they were.
  - **Limit:** there is no text recognition in Arabic, because neither Google's ML Kit nor the
    models inside Usugami OCR have an Arabic reader. A scanned page or a photo of Arabic writing is
    not read, and Arabic is not in the text language menu: with the app in Arabic, text
    recognition starts on English. Text that a PDF already holds as real text is not affected.
- **Translate PDF** needed no change: it already offered Arabic and Italian, to translate from and
  to, and its To menu starts on the app's language as it did.

## [4.2.0] - 2026-12-11

### Added

- **PDF to EPUB and PDF to Word keep web links.** A PDF's link to a web page, an e-mail address or
  a phone number (an http, https, mailto or tel address) becomes a real link on the words it
  covers, in the text, headings, list items and tables: a link in the e-book, and in the Word
  document a hyperlink, blue and underlined in Word's Hyperlink style, with each address listed
  once however often it is used. A letter is in a link when its middle is inside the link's box on
  the page, or just above or below it, on turned and cropped pages too. Spaces at a link's ends, a
  full stop, comma or other sentence mark right after it, and a bracket or quote around it stay
  out of it, and a web address shown in full that a line's end breaks in two comes out whole, with
  no space in it. Where a PDF draws a link's box off its words, the link covers the letters under
  the box, so it can start or end inside a word, and a box that reaches into the next line can
  take a letter from it.
  - **These stay plain text:** links to another place in the PDF, such as a contents page's (the
    bookmarks still make the table of contents); links to anything else, such as a script, a file,
    an FTP address, an address with no scheme or one over 2,000 characters; hidden links; links
    over pictures or empty space (a picture never becomes a link); links on pages read with text
    recognition; a link whose box covers more than half the page; and a link with no letter or
    digit under it.
  - Usugami never opens a link: the app you read the e-book or the document in does, when you tap
    it. Nothing new is asked of the phone: no permission and no library.

### Changed

- **Redact PDF: Black out the whole line** now follows the writing under a box you drew yourself,
  as it did before only for a box from Find text. Usugami reads the lines of each page that has a
  box and works out from them what each box becomes. A box on writing that runs down the page (Chinese,
  Japanese or Korean in columns, or a page turned on its side) is saved from the top edge of its
  page to the bottom edge, as thick as it was drawn. Before, a box you drew over such a column was
  stretched from left to right: it blacked out a strip across many columns and left the rest of
  its own column readable, so the length of the hidden words still showed. A box on writing that
  runs across the page goes from the left edge to the right one, as before. A box on both, partly
  on a heading across the page and partly on a column, is saved as both, a band across and a band
  down, and the preview shows exactly what will be saved, dark once where the two cross. Where
  Usugami can't tell which way the writing runs (no writing under the box, as in a scan with no
  text, a picture or a margin; or a page it can't read), the box goes from left to right as it did.
  While the pages with boxes are read, **Redact** and **Find** wait, so that what is saved is what
  the preview shows.
  - **Limits:** a scan of Japanese in columns with no text layer still gets bands across, as the
    app can't know which way pictured writing runs. On a page with writing Usugami couldn't place,
    every box keeps its band from left to right, and also gets one down the page where it lies on
    a line that runs down. Slanted writing, such as a watermark across the page, counts as running
    down when it is steeper than 45 degrees and as running across when it is flatter, and its band
    is upright either way, so a box that lies on a steep watermark, even only on a corner of the
    box round its letters, is saved from the top edge to the bottom one. A box that only just
    touches a line running the other way gets both bands: Usugami hides more rather than less, and
    the preview shows it.
    A page with more than 2,048 pieces of lines, some of them running down, gives every box on it
    both bands. A band is as thick as its box, so a box narrower than its column or lower than its
    line leaves the rest of it readable, as before. The small box Find text puts at the corner of
    a comment, a link or a field is still left as it is, and the lines a box doesn't lie on are not
    hidden.
- **Redact PDF numbers more kinds of font again.** In a PDF from LibreOffice or from an app that
  draws with cairo a font numbers its letters in the order the document first used them. Redact PDF
  numbers the letters of such a font again, in an order that depends only on the letters left, so
  the pages you didn't box no longer tell by that order which letters a redacted page used first.
  In 4.1.0 it left some of these fonts as they were and said so. It now numbers again a font that a
  PDF's form only lists (LibreOffice lists every font of the PDF there), where no field may be
  written in it; a font with no space in its list for copying text (cairo writes such fonts for
  letters outside Latin-1, such as Greek, Cyrillic and Chinese), where all its letters are as wide
  or the pages that stay show its first 32 letters one after the other before a redacted page shows
  any of them; LibreOffice's emoji that are pictures (from a bitmap emoji font such as Noto Color
  Emoji), by what each emoji is; the fonts cairo writes from OpenType files with PostScript
  outlines (the Hebrew David, Inter); and the fonts LibreOffice writes as Type 1 fonts, with
  cairo's copies of them. The glyphs, names and numbers of these fonts are made again too, so two
  versions of a PDF that differ only on the redacted page give the same font, and the font number
  LibreOffice gives each Type 1 font, which its document decides, is left out. The pages that stay
  look and copy out exactly as before; only the bytes of their text change.
  - **What Redact PDF says now.** A font whose box still says how big a letter only a redacted
    page showed was (seen in PDFs that pdftocairo made from LibreOffice 24.2 documents) is left as
    it is and counted, also where 4.1.0 numbered it again. Redact PDF also says so for a font,
    numbered again or not, where a page that stays shows a letter only inside text that stands for
    other text or only in a form or the look of a comment or field, or bare where the font's list
    gives it the text of a group of letters that a redacted page typed first (a letter and its
    accent typed apart, the letters of a script that joins them), as what that page copies out may
    be what only a redacted page said. The message now names the three things a font can still
    tell: the order in which the document first used its letters, the text a letter copies out as,
    and the size of its largest letter. Its remedy is the same: redact the PDF again with **Save
    every page as a picture** turned on.
  - **A font LibreOffice wrote as several subsets.** LibreOffice writes a font with more than 255
    letters as several subsets, each of 255 letters but the last, and numbers the letters by when
    the whole PDF first used them, so which letters share a subset depends on every page. Redact
    PDF can't move a letter from one subset to another, so it now tells you, with the message
    above and the same remedy, where a redacted page was the first to show one of the font's
    letters, on or before the page where the second to last subset got its last letter, and pages
    that stay show at least two of its subsets. It says nothing where that page comes later (a
    redacted last page, say), where Usugami can't read the text of a subset, for a font whose
    letters take two bytes each (a Type 0 font), or for a font that another app splits some other
    way: it counts a font only where every subset but the last holds exactly 255 letters, one after
    the other in the order they were first shown. For the same reason it says nothing again for a
    PDF that Redact PDF saved and you redact once more, where the first run took letters out of
    a subset before the last: it told you the first time. Two LibreOffice PDFs joined by Merge PDF
    can set it off though no page shaped the split, if both hold a face of one name, the first holds
    exactly 255 letters of it, and a redacted page of the first PDF was the first to show one of
    them.
  - **A font's list for copying text is written in one form.** Where letters went from a font's
    list for copying text, and nothing but blank space stands between its parts, Redact PDF now
    writes the list again in one form that depends only on the letters left: parts of one kind
    that follow each other are joined, a hundred entries to a part at most, and no blank line is
    left where a whole part went. Before, the parts kept the sizes they had, so two versions of a
    PDF that differ only on the redacted page could give different lists. What copies out is
    unchanged, and a list that lost no letter stays as it was. Where something else stands between
    two parts, each part that lost letters is written by itself and one that lost none stays as it
    was.
  - **Left as it is, and said:** a font a form field may be written in; a font with no space in
    its list whose letters differ in width, where the pages that stay show fewer than its first 32
    letters one after the other before a redacted page shows any; a real Type 1 font (older
    PostScript fonts such as Charter); a font with PostScript outlines (CFF) that isn't of the
    shape cairo writes; Type 3 fonts other than those emoji pictures, such as cairo's and
    LibreOffice's emoji from a colour-layer font (Segoe UI Emoji); and some fonts for Indian
    scripts.
  - **Left as it is, and not said:** how an app other than LibreOffice splits a font into subsets,
    cairo included; the name of a font Redact PDF cuts but doesn't number again, with the six
    capital letters before it, which cairo makes from the letters the font held, so that name can
    still depend on the letters of a redacted page; a font only redacted pages used, which is
    emptied but stays, as a plain Helvetica, in the lists of fonts of the pages that stay, where
    they list it; and, in one PDF reader (Poppler), a few letters of a page that stays drawn with
    different anti-aliasing on their edges at some zoom levels (seen in a PDF from LibreOffice 24,
    at 250 and 300 dpi and not at 100), where nearly all of a font's letters were taken out and
    the font was numbered again. The letters are the same.
- **Build tools updated; nothing changes in the apps.** Usugami is now built with Kotlin 2.4 (it was
  2.2), the Android Gradle plugin 9.5 (9.2) and Gradle 9.9 (9.4), and uses kotlinx.coroutines 1.11
  (1.10). Usugami, the edition with Google's text recognition, also uses version 19.0.2 of that
  library (it was 19.0.1), version 16.0.2 of its Devanagari model (it was 16.0.1) and two small
  libraries of Google's that come with them: the common part of text recognition, 19.1.1 (it was
  19.1.0), and Play services' basement library, 18.9.0 (it was 18.4.0). The screens, the tools, the
  permissions and the components the three apps declare are the same as before, and so are the
  libraries inside them apart from these versions. About → Open-source licenses names the new
  versions, and in Usugami it also lists five more components that Google's notices now name.
  - **Sizes of the release builds, before and after** (unsigned, so a signed APK is a little
    bigger): Usugami 19.49 and 19.49 MB, Usugami Lite 5.06 and 5.05 MB, Usugami OCR 16.38 and
    16.36 MB. Usugami OCR's app bundle for Google Play went from 20.42 to 20.60 MB: the extra
    0.18 MB is a longer map of the program's renamed parts that Google Play keeps to read crash
    reports, and it isn't sent to phones.
  - **Still the same file wherever it is built:** Usugami Lite and Usugami OCR, built in two
    different folders and with two versions of Java (17 and 25), came out the same byte for byte,
    as F-Droid needs. F-Droid's own check against the released file runs on GitHub after the tag.

### Fixed

- **Find text in Redact PDF** no longer boxes a raised note number, such as the 1 after "Smith" in
  a footnote mark, as a line down the page. With **Black out the whole line** on, that blacked out
  a strip from the top of the page to the bottom and left the number's own line readable. A
  narrow letter raised off its line now counts as writing across the page, for a box you draw
  and for one Find text makes: its band goes from left to right along its line.
- **A PDF whose page lists something other than a comment or a form field among its comments and
  form fields** (a number or a name, which some PDF makers leave there and PDF viewers pass over)
  no longer upsets the tools that read that list. PDFBox, which Usugami reads PDFs with, gives up
  on a page's whole list for one such entry, and several tools went with it:
  - **Flatten PDF** failed for the whole PDF, with the message for any failure ("Couldn't process
    this PDF. Check the file and free storage."), whatever else was in it.
  - **Reorganize PDF** failed in one case: the PDF you reorganize had such an entry on a page and
    no tags for screen readers (most PDFs have none), and you used pages of a PDF you added to it
    that has them (PDFs saved from Word usually do). Turning, deleting or moving pages of the first
    PDF alone, using pages of an added PDF without tags, and a first PDF that has tags were not
    affected. In that one case the stray entry is left out of the first PDF's pages, as it is
    from a PDF you add.
  - **Redact PDF** showed none of the page's comments, stamps or filled-in form fields in its
    preview, boxed a whole form field where Find text found its value, and saved the page's
    picture without them, as if they had never been there. They are now drawn, found and put in
    the picture as on any other page. Nothing of them stayed in the saved PDF before either: what
    was missing was the preview and the picture of what the page showed.
  - **Pages per sheet, PDF to images or text (its pictures), the reader, Annotate PDF and Sign
    PDF** left the page's comments and filled-in form fields out of the sheet, the pictures, the
    page shown and the preview, and Annotate PDF and Sign PDF did not bake them into the page under
    what you placed, so the saved PDF kept them as comments over your text or signature. They are
    shown and baked as on any other page; Flatten PDF, Annotate PDF and Sign PDF leave the stray
    entry out of the lists they write again.
  - **PDF to images or text (its text), PDF to EPUB, PDF to Word and Translate PDF** did not count
    such a page as one with comments or form fields, so the note under the result about the
    comments and form fields left out missed that page, and a page with nothing on it but comments
    or form fields was taken for an empty page. They count it now.
  - A PDF whose list is in order is read and written exactly as before.
- **Redact PDF no longer changes how MuPDF draws the pages that stay.** When Redact PDF numbers a
  TrueType font again it gives the font a new name tag, six capital letters before its name, and
  about one tag in 650 began with DF or DLC. MuPDF, a PDF reader other apps are built on, takes a
  font with such a tag for a DynaLab font and draws it with the font's own hinting, so in many
  fonts the letters on the pages that stay came out with edges a few thousandths of a letter's
  height different, in MuPDF only (Poppler, PDFium, PDFBox and pdf.js drew them as before). A new
  tag never begins with DF or DLC now. And a TrueType font whose old tag begins so is left as it
  is, since MuPDF drew it with the hinting and would draw it without under another tag; it is
  counted for the message where it told something before. A font whose real name MuPDF takes for
  a DynaLab font (DFKai-SB, say) is renumbered as any other: with a new tag it still is one. This
  was so in 4.1.0 too.
- **One damaged comment, stamp or form field** no longer costs a tool the whole PDF. In some PDFs
  one of them holds a value that is not what the PDF rules ask for: its place on the page, the box
  of its look or a form field's list of parts is no list (a number or a name, say), a text field's
  alignment is a name where a number belongs, or a drop-down's or list's value is a list of names
  instead of text. PDFBox, which Usugami reads PDFs with, gave up on the whole PDF at such a
  value. Now only that comment or field is passed over (not drawn, not baked), and everything
  else is treated as before:
  - **Redact PDF** put such a PDF away as soon as it was opened (unless the damaged one was a
    comment with no look of its own), with "Couldn't open that PDF. It may be damaged or
    unsupported.", because its preview could not be made, so nothing could be boxed. Its preview
    and saved pictures now draw every comment, stamp and field but the damaged
    one, and Find text works. It was a failure, not a leak: Redact PDF removes the comments and
    fields of a redacted page itself, entry by entry, so nothing of a redacted page stays in the
    saved PDF because of such an annotation (checked on a PDF whose damaged comments and fields
    held words, for a boxed page and for every page as a picture).
  - **Pages per sheet** failed for the whole PDF. **The reader, PDF to images or text (its
    pictures) and the previews of the other tools** showed such a PDF with none of its comments
    and form fields. They draw all but the damaged one now.
  - **Flatten PDF** failed for the whole PDF, with the message for any failure ("Couldn't process
    this PDF. Check the file and free storage."), also where a widget's place had fewer than four
    numbers or its look's matrix was all zeros. A damaged comment or widget is now left out (nothing
    of it is baked), a form field whose list of parts is damaged leaves the form and its widget is
    baked like a comment, and everything else is baked as before.
  - **Annotate PDF and Sign PDF** failed for the whole PDF as they saved, on a page you had placed
    something on, when a comment or field on it had a place that is a number or a name (even with
    no look); and, where something lay under what you placed, when one under it had a look whose
    box is no list, or the form had a field whose list of parts is a number. One with no readable
    place is never under what you place, so it stays on the page as it was; one under it whose
    look can't be used goes without being baked; the others under it are baked as before. They
    were the only tools that failed for a comment with no look of its own and a damaged place.
  - **Merge PDF and Reorganize PDF** failed for the whole PDF when two PDFs with a form were joined
    and either held a form field PDFBox can't read (its list of parts is a number) or, in a PDF
    already in the joined file (the first of a merge, say, or the PDF you reorganize), a form
    field with no name. They also failed, for a form that asks viewers to draw its fields, when
    one of its fields could not be drawn (a place or a look box that is no list, an alignment that
    is a name, a value that is a list of names, a check box whose look is empty). A field PDFBox
    can't read is now left out of the joined PDF's form, and its widget stays on its page as a
    comment no field owns; the PDF you reorganize keeps its own, and only the PDFs added to it
    lose theirs. A field with no name stays where it was, with no name. A form that asks viewers to
    draw its fields is joined without asking where PDFBox can't draw one of its fields, and the
    joined PDF's form asks again; a form that lists no fields of its own isn't tried this way.

## [4.1.0] - 2026-12-09

### Added

- **PDF to EPUB** and **PDF to Word**, two new tools in all three editions, under Convert from PDF
  on Home after PDF to images or text, in Home's search, and in Choose a tool (for a PDF shared to
  Usugami and from the reader's Tools). PDF to EPUB makes an e-book whose text fits any screen
  (Report.epub), PDF to Word a document you can edit (Report.docx). The text flows: the result is
  not a picture of each page.
  - **What comes over:** the text in reading order, with a page's columns one after another and
    right-to-left text in its order; headings, found by their size, at most three levels (Word's
    Heading 1 to 3 styles, the e-book's h1 to h3); bold, italic and raised text such as note
    numbers; list items with their bullet or number as written, under a hanging indent; tables
    where the rows line up (rows less certain become paragraphs, a row's cells one after another);
    and the pictures the pages show, in their place. The table of contents comes from the PDF's
    bookmarks, or else from the headings. The PDF's title and author go in, and its language only
    when its text is written in that language's script; an e-book from a PDF without a title takes
    the file's name. A paragraph cut by a page's end is joined again where that is certain, a drop
    cap goes back into its paragraph, a list numbered I., II. or lettered A., B. stays a list, a
    word's own hyphen at a line's end stays where the document writes the word with it elsewhere,
    a Hebrew or Arabic table is read from the right, and Japanese or Chinese written down the page
    is read a column at a time (it comes out horizontal).
  - **The e-book** is EPUB 3.3, with an EPUB 2 table of contents as well. Each top heading or top
    bookmark starts a new chapter file, and so does a chapter about to pass 200 KB; each picture is
    stored once.
  - **The Word document** has pages the size of the PDF's first page (a page wider than Word's 22
    inches is narrowed, one too long for Word is cut shorter), margins of 2.54 cm (less on a small
    page), Times New Roman, Arial or Courier New by the kind of typeface the PDF used (serif, sans
    or mono), tables with equal columns and thin borders (a table of more than 63 columns becomes
    paragraphs), and pictures inline, no wider than the text. The text runs on from page to page;
    only a page put in as a picture stands on a page of its own.
  - **Pages without text**, such as scans: in Usugami and Usugami OCR, **Read pages without text**
    (on at first) reads them with text recognition in the language chosen, as PDF to images or
    text does. Pages it finds no text on, or fails on, go in as pictures of themselves, and so do
    all of them with the switch off. Usugami Lite has no text recognition: there scanned pages go
    in as pictures, and its options say so. A photo that fills its page with nothing else on it
    but the running header or page number goes in as a picture of the page too. Pages are drawn at
    about 150 dpi, and pictures taken from the pages are at most 2000 pixels a side.
  - The pages are chosen as in PDF to images or text, all of them when none are chosen, and the
    file is named after the PDF, with .epub or .docx, unless you type a name. The working dialog
    says which page is being read, then how many pages are being added as pictures, then that the
    file is being written. The result ("Your e-book is ready", "Your document is ready") opens in
    another app (Usugami's own EPUB to PDF and Word to PDF aren't offered for it), and once saved
    it shows in Recent files with an e-book or a Word icon. Saving or sharing it counts toward the
    request to rate Usugami, as any tool's result does.
  - **Notes under the result** say which pages went in as pictures and why, which were read with
    text recognition (it can make mistakes), which couldn't be read or drawn and were left out,
    that text in form fields and comments isn't included (Flatten PDF first to include what the
    pages show of it), that headers, footers and page numbers repeated on the pages were left out,
    and how many pictures couldn't be read. The last note always says that colours, exact fonts and
    drawings made of lines and shapes, such as charts, aren't carried over, and that a table may
    come out as lines of text.
  - **Left out:** drawings made of lines and shapes, such as charts and diagrams (their labels may
    come in as text); colours, the exact fonts and the page's layout; text in form fields and
    comments; running headers, footers and page numbers, in a document of 4 pages or more (a
    heading such as "Question 1", "Question 2" at the same place at the top of each page is taken
    for one and left out too). With no note: text tilted on the page, such as a watermark or a
    stamp (text running up or down the page is kept); blank pages; pictures smaller than 8 points a
    side, a picture covering nearly the whole of a page that has text (the scan under a text layer,
    a background), the same picture at the same place on half the pages or more (a logo in a
    header) and stencil masks. Links aren't kept as links; their text is. Text recognition's
    paragraphs and tables are rougher than a PDF's own text.
    A very large scan needs free storage of about its own size plus 256 MB beyond Usugami's copy of
    it, or the tool stops with the storage message. The limits are in the
    [README](https://github.com/Nath-Goa/usugami#questions-and-troubleshooting) (*What can't PDF to
    EPUB and PDF to Word do?*).
  - Nothing new is asked of the phone: no permission and no library. Text recognition is the one
    PDF to images or text uses, and the privacy policy names the two tools where it says what
    Usugami makes and when text recognition runs. A 585-page book converts in one to two minutes on
    an emulator, and a 1170-page book and a 207 MB scan converted within a 192 MB memory limit.
- **Redact PDF: Save every page as a picture.** A switch under the boxes, off to begin with. With
  it the pages without boxes are saved as pictures too, at 200 dpi like the redacted ones, so
  nothing the PDF was made of stays in the file: no font, no text, no shared picture that could
  still tell something of a redacted page. No text can be selected or searched in such a PDF, its
  links and form fields are gone, and it is bigger (a few hundred KB a page). The fonts the pages
  showed text with are emptied too, also a font the PDF's form still lists for a form field that
  no page shows (a LibreOffice form lists every font of the PDF there).
- **Redact PDF: Black out the whole line.** A second switch, off to begin with. A box from Find
  text is as wide as the words it hides, and with the widths of the font's letters that can be
  enough to tell a short name from a long one, or one name from another (Bland, Iyer and
  Levchenko, "Story Beyond the Eye: Glyph Positions Break PDF Text Redaction", 2022). With the
  switch on, every box is saved along its whole line, as thick as it was drawn: from the left
  edge of its page to the right edge, or, for a box Find text put on writing that runs down the
  page (Chinese, Japanese or Korean in columns, or a page turned on its side), from the top edge
  to the bottom edge. So the other words on its line are hidden too; the switch says so. A box you
  draw yourself is always stretched from left to right, and the small box Find text puts at the
  corner of a comment, a link or a field stays as it is, as it hides no words. The preview shows
  the box that way, and the box itself stays as it was for moving and sizing. Both switches are
  off again whenever Redact PDF starts for another PDF; for the same PDF they stay as you set
  them, also after you turn the phone or Android closes Usugami in the background.
- **A request to rate Usugami**, at most once each time Usugami is started: a moment after you save
  the first file a tool made, or open the share screen for it, and never before, a small dialog
  asks. Usugami installed from Google Play asks for a rating there and opens its page in the Play
  Store app; every other copy (from GitHub, F-Droid or Obtainium, and Usugami Lite) asks for a star
  on GitHub and opens the repository in your browser. **Not now** leaves it for the next time
  Usugami is started; **Don't ask again** ends it, and so does opening the page with **Rate on
  Google Play** or **Star on GitHub**, until Usugami is reinstalled or its storage cleared. To know
  which page to offer, Usugami asks Android which app installed it, and the answer stays on the
  phone. It is Usugami's own dialog and a link handed to another app: Google's in-app review isn't
  used, so Usugami Lite and Usugami OCR still contain no Google code and have no internet
  permission, and Usugami itself still opens no connection.
- The privacy policy (Settings → About) says what the request to rate Usugami asks Android, where
  **Rate on Google Play** and **Star on GitHub** lead, and the one thing it keeps on your phone:
  whether you answered it for good.

### Changed

- **Translate PDF** (Usugami) groups a page's lines into paragraphs with the same code as PDF to
  EPUB and PDF to Word, and gains their fixes: text set in narrow columns, as in a newsletter's
  three, is read in whole paragraphs, where a short line cut a paragraph every few lines; a
  capital letter with a full stop alone on its line, such as A. or I., is a list item's marker, so
  the line beside it starts a block of its own; a number alone under another in a narrow column,
  as the amounts of a bank statement, stays a block of its own; and a table's row takes its
  reading direction from its lines with letters, and a row of numbers alone that of the page, as
  in a Hebrew or Arabic table of amounts.

### Fixed

- **Redact PDF, Reorganize PDF, Merge PDF (pages) and Split PDF:** the fonts left in the file no
  longer spell out what was removed. A page made a picture, or left out, shared its fonts with the
  pages that stay, and those fonts stayed whole: their list of letters for copying text
  (/ToUnicode), their widths and their glyphs, also for the letters only the removed page showed.
  Many PDF makers number a font's letters in the order the text first uses them (LibreOffice,
  ReportLab), so that list read like the removed text with its repeats left out, for anyone who
  opened the file as text. Now each font forgets the letters only the removed pages showed (each
  part of a split: every letter its own pages don't show): they leave its list and its widths (but
  for a font without a space of its own, such as TeX's bitmap fonts, whose widths set how wide a
  copied-out space is), and, in the fonts where a letter leads to its glyph beyond doubt, their glyphs
  are emptied: TrueType fonts (as LibreOffice, ReportLab, Word and most PDF libraries embed them),
  CFF fonts (as Adobe's apps, Chrome and LaTeX with OpenType fonts embed them, with the glyph's
  name or number and the shared pieces of outlines only those glyphs used), Type 1 fonts (as
  LaTeX and older apps embed them; there the glyph is taken out, name and outline) and Type 3
  fonts; the space stays (in a font whose list gives no space, code 32 keeps the width and
  glyph PDFBox sizes the space by, but its letter leaves the list where only the removed pages
  showed it). A font only the removed pages showed text with is emptied. Every
  page that stays looks and copies out exactly as before; a font that isn't fully understood is left
  as it was, and so are the fonts a page that stays can reach when that page can't be read with
  certainty. The font a form field or a free-text comment is written in (the one its /DA names, in
  the form's list, a field's or its look's) is kept whole (a viewer draws the field again with it
  as a value is typed in); so are a font's
  widths where those left would all be one (a viewer would then draw a font that isn't embedded with
  all letters as wide), the width Firefox's viewer (pdf.js) takes for a Type 1 font's space (it draws
  a letter the font has no name for as wide, so the words of a page that stays would move), and the
  names of a font's letters where without them PDFBox would take it for another kind of font. A
  list of letters none of which would be left keeps one code of the removed letters, giving no
  letter (a viewer takes an empty list for none, and finds the letters another way). What a font
  that numbers its letters in the order of first use still tells is under Redact PDF below. Split PDF
  takes longer for it: about a third longer for 300 pages split into single
  pages, and up to ten times as long where a PDF embeds a large font whole (such as a Chinese font
  of 20 MB), whose parts then keep only their own letters of it (156 KB a part instead of 11.7 MB).
- **Redact PDF:**
  - **Form fields and comments of a redacted page** leave nothing of themselves in the file. A
    button on a page that stays that resets, sends or hides fields it lists, or a link that hides a
    comment, kept the field or comment it named in the PDF, value and all, where anyone who opens
    the file as text could read it. Now what goes is emptied where it is, also a field with no
    name of its own, only a tooltip, an export name, a default or rich value, or choices. Such a
    list keeps its entry, now empty, so a button that resets some fields doesn't come to reset all
    of them. A field of a redacted page that the form's own list doesn't lead to (as in a PDF whose
    pages were copied from another) goes too, and a comment that a page that stays lists as well
    stays as it was.
  - **A page the PDF lists twice** (two pages on the screen, one page in the file) is blacked out
    wherever boxes were drawn on either of the two. Only the boxes of the last one were painted, so
    what was boxed on the other showed again, on both.
  - **A PDF from LibreOffice with a form control or a signature** no longer keeps the pictures of
    its redacted pages. LibreOffice gives such a PDF one list of everything its pages draw, and
    names the same list as the form's. Counted as the form's, every picture in it stayed whole in
    the file, a photo or a scanned ID on a redacted page too, and every font kept all its letters.
    Of a form's list only the fonts its fields are written in count now.
  - **Layer names, the names of places links jump to, and the words in front of page numbers** no
    longer stay in the file. Layers are renamed Layer 1, Layer 2 and so on and switch on and off
    as before; a page numbered "Smith-3" is numbered 3; a place a link jumps to by name is renamed
    d0000001, d0000002 and so on, and the links on pages that stay follow. Each could repeat a
    name or a heading of a redacted page, and pandoc, Chrome and InDesign name such places
    after the heading itself (LaTeX names a citation's after its key). A link from another document that jumped to a place by its old name
    opens the PDF at its first page instead, and a script on a page that stays that jumps to a
    place by its old name does nothing.
  - **The file's ID** is a new, random one, so the redacted PDF can't be matched to the original
    by it. Of the PDF's trailer and catalog only what is needed to show the pages is kept: an
    entry another app added for itself goes, and so do the parts a PDF for printing is made of,
    one for each person it is sent to, with what is known of each.
  - **A font that numbers its letters in the order the document first used them** (LibreOffice,
    and apps that draw with cairo): a letter a page without boxes shows too kept its number
    there, and from those numbers the order in which a redacted page first used those letters
    could be worked out (the start of a name, with its repeated letters left out). Redact PDF
    now numbers such a font's letters again and puts its glyphs in a new order, both depending
    only on the letters left, and writes the text of the pages without boxes again to match: they
    look and copy out exactly as before, only their bytes change. Where that can't be done beyond
    doubt (fonts in the Type 1, CFF or Type 3 format, such as OpenType fonts with PostScript
    outlines and colour emoji, a font a form field is written in, and some fonts for Indian
    scripts or, from cairo, for letters outside the Western European ones), the font stays as it
    is and Redact PDF says so once the PDF is made; the message says how to rule it out: redact
    the PDF again with **Save every page as a picture** turned on.
  - **An emoji or a bitmap letter only redacted pages showed** goes from a PDF made by Chrome or
    printed from an Android app. Those write such a glyph as a small picture the font keeps in a
    list of its own, under the glyph's number in the font it came from. The picture and both of
    its names stayed in the file whenever a page that stays used another glyph of that font; now
    they go, and the glyph's code is named like the codes no page uses. What the glyphs of a
    redacted page's fonts and the looks of its comments draw counts as drawn by that page, and a
    redacted page whose content can't be read with certainty counts as drawing all it lists. The
    same holds for pages removed in **Reorganize PDF** and **Merge PDF**.
  - **Tags, article threads and pages another app cut out of the PDF or hid as a template** are emptied where they are.
    A link on a page that stays could still lead to one of them (LaTeX writes such links to tags),
    and then all of it was saved again: the tags with their copy of the text, or a whole page
    nobody could draw a box on.
  - **A form field you drew a box over, with a second box of its own that no page shows**: a form
    can repeat one field on several pages (a name typed once), and one of those copies can be
    hidden or lie outside what its page shows. The field then kept its value in the file for that
    copy, with nothing to draw a box on. The page with the copy nobody sees is now saved as a
    picture too, and the value goes with it. When a page without boxes shows the field, the value
    stays as before: it is there to see, and to box.
  - **Files attached to a marked part of a page** (PDF 2.0 lets a page tie files to a part of its
    content) go like every other attached file, also from the pages without boxes.
  - **Scans that share a table of letter shapes** (JBIG2 compression, as some scanner and archive
    software writes it, keeps each letter's shape once in a table many pages use): the table
    holds the shapes of a redacted page among the others, and it stayed in the file as long as
    one scan used it. A page without boxes whose scan uses the table of a page with boxes is now
    saved as a picture too, so the table goes. So is one whose scan has its own copy of that
    table, as the parts of a split PDF merged again each have. Such a PDF gets bigger: those pages
    were stored very small.
  - **A form field with no place on any page** (a value worked out from other fields, a copy for
    a barcode) keeps its name and kind and loses what it holds. Nobody sees such a field, so no
    box could cover it.
  - **Gradients and notes on marked content** that only redacted pages used are emptied in a list
    shared with pages that stay: a gradient mesh can be a drawing by itself, and such a note can
    hold replacement text or the metadata of a placed graphic. A list of resources on the page
    tree that no page takes anything from goes too.
  - **A page that stays and can't be read** keeps whole only the fonts it can reach, not every
    font of the PDF. Content marked as "may hold operators a viewer doesn't know" (BX and EX,
    which Acrobat 4 and 5 wrote around gradients) counts as read.
  - **A font from Word and most office apps** (a TrueType font that names its letters) loses the
    shapes of the letters only redacted pages used, and its own list of characters forgets them.
    Such a font forgot those letters' widths and what they copy out as, but kept every shape and
    the list, from which the letters could be told. It is cut only where every viewer finds each
    letter that stays the same way; otherwise it stays whole, as before.
  - **A font that forgets letters** also loses the lists of every glyph it has (/CharSet and
    /CIDSet), and in a TrueType program the widths and names of the glyphs blanked, by which they
    could be told apart.
  - **A signature field the form doesn't list** (a PDF may hold one only as a box on a page) loses
    what it says of its signer too.
  - **A link that jumps to a redacted page by the name of a place there** jumps to the page
    instead. The name went from the PDF's list of places, but the link on a page that stays still
    spelt it. A link to a spot on a redacted page leads to the page as well, and a list of places
    with a stray entry at its end, or one that gives the page as a number, is cleaned like any
    other.
  - **A form with no list of its fields** (as in a PDF whose pages were copied from another) has
    its fields with no place on any page cleaned too: they were reached only through a field a
    page that stays shows.
  - **A film or sound in a comment of a redacted page** no longer stays in the file through a
    Play button on another page, nor does a file kept inside a link that opens it.
  - **Saving over a longer file** with a file app that doesn't cut the old file short first: Usugami
    cuts it short itself where the file app lets it, so the end of the old file no longer stays
    after the new PDF.
  - **On the screen a box's outline is drawn inside the box.** The line was half outside, where it
    covered a thin strip that the saved PDF showed.
  - **The words typed into Find text** aren't offered to the keyboard for learning: a keyboard
    that honours the request (Gboard and most others) won't suggest them later or sync them.
  - **A file name that holds what Find text looked for** (Smith_Jane_report.pdf, searched for
    "Smith") isn't passed on to the redacted PDF: it is named Redacted_PDF, and a message says
    so. A name you type yourself is used as it is.
  - **One font that can't be cleaned** (too big for the phone's memory, or damaged) no longer
    stops the fonts after it from being cleaned.
  - **A picture or gradient a page that stays paints after content only some viewers read on
    from** (a stray inline-image keyword, an operator no viewer knows between a name and its
    operator) is kept: such a page counts as drawing all it lists. The same holds in
    **Reorganize PDF**.
- **Find text in Redact PDF and in the reader:**
  - **A page that has the word in its text** is also boxed for what else on it holds the word: a
    comment's author, a link's address or a hidden field. It gets one more box, the smallest, at
    that comment, link or field. Before, such a page got only the boxes over its text, and taking
    those off (the name was found inside another word) left the comment by that name in the PDF
    with nothing to show for it.
  - **A form field whose value has the word but doesn't show it as text** (a barcode made from
    other fields, a password shown as dots, a look never drawn again after the value changed) is
    found and boxed whole, also where the value is kept as rich text or as a stream. The script
    of a link or a button, the words a button shows only when pressed, and the name of the place
    in another PDF a link jumps to are found too, and get the smallest box.
  - **An e-mail address, a web address or a number that runs on over the end of a line** without
    a hyphen is found, as a narrow table cell breaks one at any character. A word made of letters
    only still ends at the end of its line.
  - **Arabic and Hebrew** are found with or without their vowel marks and points, and Arabic
    without the stroke that stretches a word to fill its line; alef finds alef with a hamza.
  - **The box of a match** covers the whole height of the letters in a font with a matrix of its
    own, as LibreOffice embeds OpenType fonts such as Inter. The box was about half as tall as the
    letters, so the tops of capitals and accents showed above the black. Text selected in the
    reader is highlighted to the tops of its letters too.
  - **A word with a soft hyphen or a zero-width space inside it** is found in a PDF printed from
    Chrome, which writes such a character as a space that takes no room, with the next letter
    starting where the space does. That space split the word, which was then not found. Text
    selected in the reader no longer breaks such a word in two either.
  - **Words on a line that is neither level nor upright**, such as a watermark written across the
    page, are found, and Redact PDF blacks out all of such a match. Text extraction read such a
    line a few letters at a time, each as a line of its own.
  - **A match on a slanted line** is boxed a few letters at a time. One upright box over the whole
    slant blacked out the page's other text all round it.
  - **Text a viewer draws where Find text doesn't read** (shown outside a text object, as only a
    damaged or hand-made PDF does, or painted as a tiling pattern or through a soft mask) puts
    its page among those the notice under Find text names, so you look through it yourself.
- **Reorganize PDF and Merge PDF** (pages you remove are really gone):
  - **A static XFA form** goes with the pages left out. It holds every field's value a second
    time, and it stayed in the file, also (and above all) when every form field went with its
    pages: a cover sheet kept, the filled-in pages removed, and their values were still there.
  - **A form field that went with its pages** is no longer kept, value and all, by a button on a
    page that stays (one that clears, sends or hides the fields it lists).
  - **An article** (a thread of text boxes running over several pages) whose every part was on the
    pages left out goes, with its title and author, and a link that opened it leads nowhere.
  - **A heading among the bookmarks** that leads nowhere itself goes once every bookmark under it
    went with the pages left out, so its title (which named what those pages were about) no
    longer stays in the file. A heading that opens something itself stays.
  - **A picture only the pages left out drew** goes from the file also when a page that stays
    paints with a pattern, sets a soft mask (transparency), has a Type 3 font or shows a comment
    whose resources are the list every page shares, as LibreOffice writes them. Such a page
    counted every picture of that list as its own. It goes too when the page left out draws it
    after a small picture written into its content (an inline image) whose end PDFBox read past,
    on the page or in a form. The same holds in **Redact PDF**. What such patterns, soft masks and
    fonts draw is read once for all the pages that stay, not again for each: a PDF of 2000 such
    pages took two to three times as long to reorganize or redact.
  - **A picture a page that stays still shows is kept** where it was emptied, when a removed page
    drew it too: one the page draws under the name `/P` or `/Parent`, or that a check box's state
    of that name shows; one shown through the glyph of a Type 3 font, the look of a comment, or a
    form that takes it from the page's resources; one the glyph of a Type 3 font draws that a
    field's look writes with (a viewer writes a button's caption or a value typed with it again);
    and one the page draws after an inline image
    whose end PDFBox read past (it ends one only where Q, EMC or S follows, and took what came
    between for the image). The same holds in **Redact PDF**, for a picture a redacted page drew.
- **Merge PDF:**
  - **Page mode** no longer joins a PDF none of whose pages is in the list (removing its pages
    one by one leaves it among the PDFs to merge): its title, author, attached files, scripts and
    bookmarks that open a web page came along though nothing of it was asked for. Nor is the new
    PDF said to have no password when only that PDF had one.
  - **The merged PDF opens as its first PDF says.** A PDF that opens at its own first page
    (LibreOffice writes that into every PDF), merged after one that says nothing, made the whole
    open there, in the middle; so did a PDF whose pages were added in **Reorganize PDF**.
  - **Layers show as they did.** A PDF can say which layers show by listing those that start
    off, or by listing those that start on (all others off); merged with a PDF of the other kind,
    one PDF's layers were hidden or shown wrongly. The same holds when **Reorganize PDF** adds
    pages of another PDF.
  - **A PDF whose page lists something other than a comment among its comments** (a number, as
    a damaged PDF can) is joined, where the merge failed; also when **Reorganize PDF** adds its pages.
- **Split PDF:**
  - **Each part keeps only the pictures, patterns and soft masks its own pages draw.** Pages
    often share one list of resources (LibreOffice writes every PDF so): a part took every page's
    patterns and soft masks with it, with the text and pictures in them, and the whole list again
    through a form that names it as its own; where each page has a list of its own that shares
    one list of pictures with the others, a form that names that list of pictures brought every
    page's pictures, and so did a list of pictures that the forms, patterns or soft masks of
    several pages share in their own resources. Such a list stays whole where only the part's own
    pages use it, where only forms, patterns or fonts they draw hold it, and where they don't draw
    with it at all (such as the pictures of a Type 3 font that a field keeps but doesn't write in).
    A page whose content can't be read to its end keeps the whole list, so nothing it draws can go
    missing. A list of pictures that is also a page's list of fonts or of colour spaces (one list
    can be both) is cut only as the pictures: the fonts and colour spaces stay whole, with all
    else the list holds, so the page keeps its text and its colours.
  - **A picture a page draws after an inline image** whose end PDFBox read past is no longer left
    out of the page's part.
  - **What a hidden layer holds stays hidden.** A part had none of the PDF's layers, so what a
    layer that is off when the PDF opens holds (drafts, notes, a second language) was drawn on the
    part's pages. Each part now has the PDF's layers as they are, as Merge PDF keeps them.
  - **A part no longer takes along the tags of the whole PDF**, with every page's alternate text,
    through a link that leads to a tag, nor another page's form field, value and all, through a
    button that lists it.
- **Compress PDF:** a picture made smaller keeps its layer, so one hidden when the PDF opens stays
  hidden (it showed), and keeps its smoothing, rendering intent, place among the tags and
  metadata, as **Black and white** already kept them.
- **Document info:** a title, author, subject or keywords changed or emptied no longer stays in
  the PDF under another name. PDFs made with Acrobat 5 and its Distiller keep each of these texts
  three times in their XMP metadata (the author as `dc:creator`, `pdf:Author` and `xap:Author`),
  and image tools add names of their own (`photoshop:Caption`, `tiff:Artist`). Usugami changed
  the first and left the others, where Adobe's readers show the old text once the first has gone,
  and where anyone who opens the file as text can read it. Now every name a field goes by is
  removed, and the new text is written once. A field the metadata gives only under one of those
  other names is also shown on the screen now, so it can be seen and removed. **Remove all info**
  was not affected: it takes the whole metadata out.
- **Excel to PDF:**
  - **Formulas in workbooks made with Python** (openpyxl, and pandas through it) show as
    themselves, such as `=A1*A2`, as a formula does when the file keeps no value for it. These
    workbooks write every formula with an empty value, which Usugami took for a formula's empty
    text, so every total in them printed as a blank cell.
  - **Dates in workbooks from Chinese, Japanese, Korean and Thai Excel** show as dates. Those
    versions of Excel have built-in formats of their own (58 is Chinese Excel's everyday month and
    day), which a workbook names by number alone; Usugami knew the first 50 and showed the rest
    as General, so a date printed as its serial number, such as 45000.
  - **Text such as `pos_x-100_y`** keeps all its characters. Excel writes a character XML can't
    hold as `_x000D_`, with four hexadecimal digits; Usugami also took a sign for a digit there,
    and such text lost characters or gained a stray one.
- **Word to PDF:** a picture cropped in a document kept in an older format (where Word writes
  pictures as VML) shows cropped. The whole picture was squeezed into the cropped frame, so what
  the author had cut off showed in the PDF.
- **EPUB to PDF:** a chapter or picture whose file name has a character beyond the common ones (an
  emoji, a rare Chinese character such as 𠮷) beside an escaped one (a space written `%20`) is
  found in the book. Its name was read with "??" in that character's place, so the chapter was
  left out of the PDF without a word, or the picture was missing.
- **PDF to images or text and Page layout, after Start over:** a PDF put in the place of the one
  before starts with its own pages, name and layout, not those chosen for the PDF before it.
- **Translate PDF** (Usugami): one very long run of characters that looks nearly like an e-mail
  address (tens of thousands of characters with an @ and dots, as only a PDF made to do so has) no
  longer holds the translation up for minutes while Usugami works out that it isn't one.

## [4.0.3] - 2026-12-01

### Changed

- **Usugami is on Google Play:**
  [Usugami on Google Play](https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami)
  is Usugami OCR, under the name Usugami. The README has a Get it on Google Play badge and says how
  that copy and the APKs go together: Google Play signs the app it delivers with its own key, so
  Usugami from Google Play and an APK of Usugami or Usugami OCR from GitHub, F-Droid or Obtainium
  can't be installed over each other, and neither updates the other. To move between them, save
  any PDFs you need to Downloads, uninstall the one you have, then install the other. Usugami Lite
  installs next to either.
- **Settings:** **Donate** no longer has "Buy Me a Coffee" written under it. The page it opens
  still shows the steps for Buy Me a Coffee first and leads on to those for GitHub Sponsors, which
  the line under Donate didn't tell.
- **Privacy policy** (Settings → About): a new part says which figures and reports Google Play
  shows the developer when you install Usugami there: totals of installs and uninstalls, and, from
  phones set to share usage and diagnostics with Google, reports of crashes and freezes and figures
  on how the app runs. Google collects them itself, not through any code in Usugami, and the
  contents of your files are not part of them. Where the policy said "the edition made for Google
  Play", it now says "the app called Usugami on Google Play".
- Nothing else changes in the app: every tool works as in 4.0.2.

## [4.0.2] - 2026-11-29

### Fixed

- **Scan document, after Start over:** the next scan no longer skips the crop screen and Filters.
  Once a scan from Home had been made into a PDF and **Start over** had emptied Images to PDF, the
  images picked there with **Photos** or **Files** were added as they were, straight onto the pages
  screen; they were only scanned again after going back to Home and tapping Upload images. Now
  they are a scan like the first: cropped one after another, then given their looks on Filters,
  and **Save** puts them on the pages screen. The same goes once every page of a scan has been
  removed there, and it lasts until Images to PDF is left for Home. Take photo there started a scan
  before too. Images picked while the screen has pages still join them as they are, and so do all
  images picked in Images to PDF when it was opened from its own row on Home, with its shortcut or
  by images shared to Usugami.

## [4.0.1] - 2026-11-28

### Changed

- **Usugami watermark:** the word "Usugami" is written as the app's banners write it, in Segoe UI
  Semibold and the logo's deep purple (#4A3F6B), with the app's logo (its lilac circle, the disc
  and the sheet of paper) to its right. The opacity slider fades the word and the logo together.
  The sizes are as before: the word is about as big at each, and the whole mark starts on the
  page's middle at the largest. PDFs that already have the old grey mark get the new one when the
  watermark is next changed or turned on for them.

## [4.0.0] - 2026-11-28

### Added

- **Translate PDF**, in Usugami (Usugami.apk) only, under Convert from PDF on Home and in Choose a
  tool: a copy of a PDF in another language, made on the phone with Google ML Kit's translation.
  **From** is the PDF's language, worked out on the phone from its text ("Detected from the PDF's
  text"), or chosen when Usugami can't tell; **To** starts on the app's language (on English when
  the PDF is already in that, on Spanish when both are English). Both list the 59 languages ML Kit
  translates. The pages are chosen as in PDF to images or text.
  - **Language packs:** each language but English, which is built in, needs a pack of about 40 MB,
    downloaded once. Before a run that needs one, Usugami asks; Android's download manager then
    fetches it from Google, with Android's own notification, while the working dialog says how
    much has come. Cancel stops the download and removes a pack that hadn't finished. Usugami says
    at once when the phone isn't connected, after about a minute when the connection goes during a
    download, after two minutes when a download gets nowhere, and within seconds when the storage
    can't hold the pack. After that, translating needs no internet. **Language packs**, on the
    tool's screen, lists the packs on the phone, and each can be deleted.
  - **Scanned pages** are read with text recognition first (languages written in the Latin
    alphabet, Hindi and Marathi), which Google Play services downloads the first time. When text
    recognition can't be had, the pages with text are still translated, and its dialog shows only
    when nothing else could be.
  - **The new PDF** (such as Report_translated.pdf) shows each page as a 150-dpi picture of itself,
    with the original text painted out and the translation written in its place as real text you
    can search and copy: in the original's colour, at about its size, bold where it was bold, right
    to left in Arabic, Hebrew, Persian and Urdu, and with Japanese or simplified Chinese letter
    shapes. Each entry of a contents page, a price list or a form is translated on its own. What
    is only a number, a date, an amount, a code, a file's name or an e-mail or web address stays on
    the picture, and so does text the translator gives back unchanged, such as a name on its own
    or text already in the language chosen. Codes, references, postcodes, IBANs, BICs, phone
    numbers and e-mail and web addresses inside a translated sentence come back as written; names
    of people, companies and places can still be changed by the translator. The title and bookmarks
    are translated; form fields, comments, links, metadata and scripts aren't kept (what the page
    shows of a field or a comment is in the picture). Notes under the result name the pages left
    as they were and those where some text was left untranslated.
  - Its limits are in the
    [README](https://github.com/Nath-Goa/usugami#questions-and-troubleshooting) (*What can't
    Translate PDF do?*): the translator can change names of people, companies and places, and a
    lone number or year, so check them; translations are drawn in the phone's sans-serif, bold
    where the original was bold but never italic, set ragged, and can differ in size from paragraph
    to paragraph; right-to-left pages aren't mirrored; a contents page's numbers no longer stand in
    a column; text turned more than about 10 degrees, upside down or running down the page is left
    as it is; over a photo or a gradient the patch under a translation can show streaks; scanned
    pages get no bold.

### Changed

- **Scan document takes all the photos first**, in all three editions. After each photo the new
  **Photos** screen shows the photos taken so far, numbered in the order taken, each with a button
  that removes it, with **Take another** and **Done**; leaving it with photos taken asks first.
  **Done** crops each photo in turn on the crop screen's corners step, "Page 2 of 5" under the
  title, with **Next** on every one. Back goes to the image before, with the corners it was given
  (from the first photo, back to the photos), and **Discard photo** takes a photo out of the scan.
  After the last, one **Filters** screen shows the page chosen large in its look, the scan's pages
  in a row under it, the looks, Brightness and Contrast, and **Same filter for all pages**, which
  gives every page of the scan the chosen page's look, brightness and contrast. Every page starts
  on Enhanced. **Save** puts the pages in Images to PDF, after those already there. Images picked
  with Upload images are cropped one after another the same way, with **Stop cropping** to leave
  the rest whole (Back on the first image does the same), and go on to Filters. The pages screen's
  Take photo and the Scan document shortcut start the same kind of scan. Android stopping Usugami
  at any step keeps the scan where it was; uploaded images still being added at that moment have
  to be added again, as Usugami then says. Before, each photo was cropped and given its look before
  the next was taken, and a new photo started on the look chosen last. Cropping a page again with
  its crop button, and the ID card scan, work as before.
- Settings → **Donate** opens a page with the four steps to donate through
  [Buy Me a Coffee](https://buymeacoffee.com/usugami): open Usugami's page there (its button opens
  it in your browser), choose how many coffees to buy, add your name and a message if you like,
  and tap Support to pay. Under the steps, **Donate with GitHub Sponsors instead** opens the four
  steps for [GitHub Sponsors](https://github.com/sponsors/Nath-Goa), which were on this page
  before. The Sponsor button on Usugami's GitHub page lists Buy Me a Coffee too, and the F-Droid
  listings' Donate link goes there.
- **Usugami.apk** is about 19 MB (it was 5.1 MB), because ML Kit's translation is inside; its
  native code is kept compressed in the APK and unpacked once when the app is installed. It is for
  ARM phones now (virtually all phones), like Usugami OCR: it no longer installs on x86 Android
  without ARM translation, such as Waydroid or plain x86 emulators. Usugami Lite still does.
- **Usugami.apk has the internet permission** (`INTERNET` and `ACCESS_NETWORK_STATE`, which ML
  Kit's translation asks for), only so that Android's download manager can fetch language packs;
  About and the privacy policy say so. Usugami's own process opens no connection: from its start
  it refuses every http, https and ftp address, which stops ML Kit fetching its settings from
  Google's Firebase, and OkHttp, which ML Kit brought only to register with Firebase, is left out,
  with a stand-in that opens no connection. Usugami.apk's Java code, Google's libraries' included,
  no longer writes debug and info messages to the phone's system log; ML Kit's native code still
  writes the text it translates, and the translation, there. Like text recognition, ML Kit's
  translation hands records of its use to Google Play services, which may send them to Google, and
  a pack's download counts as Usugami's in Android's data usage. Usugami Lite and Usugami OCR still
  have no internet permission, and none of Translate PDF's engine, Google code or texts (only a
  little neutral shared code).
- The open-source notices in About list ML Kit's translation and language identification, and say
  that OkHttp and Okio, which ML Kit's translation depends on, are left out of Usugami, with a
  stand-in of Usugami's own that makes no connections.

## [3.0.1] - 2026-11-20

### Changed

- **About:** the name at the top of the screen carries its trademark sign: Usugami™, Usugami™ Lite
  or Usugami™ OCR.

## [3.0.0] - 2026-11-19

### Changed

- **A new look.** Usugami now looks like the thin paper it is named after: a pale lilac ground with
  lighter sheets lying on it and ink purple in place of red, in a light and a dark theme (in dark,
  a sheet is a step lighter than the near-black ground it lies on). Every tool, button and feature
  is still there and does what it did; where it sits and how it looks is what changed:
  - What belongs together lies on one sheet with thin lines between its rows: Home's tools under
    each heading, the recent files, what a search finds, Settings, About, the steps of Donate, the
    languages at first launch, and a tool's choices.
  - Text fields are filled, with their label inside; a choice between two to four things is a
    track with a sliding thumb; switches, sliders, dialogs, menus and the bars at the top follow
    the same look.
  - A page is shown as real paper wherever one appears, white with a thin edge in both themes: in
    the reader, the editors, the previews and the rows of pages. A chosen page turns lilac with a
    purple edge.
  - Buttons that discard, clear or remove something are written in red.
- **Home:** Scan document is a lilac sheet with two more lying under it, and the tools are rows on
  one sheet under each plain heading. A search that finds Scan document lists it first.
- **PDF tools:** each keeps its main button on a bar at the foot of the screen, shows a dashed
  empty sheet where files are chosen, and lists a chosen file on a sheet lying on its fanned pages,
  with Add PDFs as a row at its foot.
- **The result screen** says what was made in a large headline and shows the file as a sheet lying
  on its pages, with a round seal and tick where the check mark was. As a result arrives, the
  headline rises into place, the file settles onto its pages and the seal lands on it, with a small
  buzz on phones that have one: once per result, and at once with Android's "Remove animations"
  on. Save to Downloads, Save as and Print, or the ZIP choices, are rows of one sheet.
- **Reader and Annotate:** each page has a thin edge on the desk, the page count is an ink purple
  pill, and Copy and Save PDF share one bar at the foot of the screen, which is there only while
  one of them is. In Annotate the five tools sit together on one sheet, and the chosen item's name,
  Edit text, a red Delete, its move buttons, sliders and colours share another.
- **Images to PDF and scans:** each page is white paper on a plain tile, a tile held to be moved
  grows a little and lifts, an empty editor shows a dashed outline where a page goes, and the crop
  outline is lilac over ink purple, so it shows on light and dark photos alike.
- **Touch and motion:** every button, row and menu item shows one quiet press in place of
  Material's ripple, a screen that opens slides in over the whole width, sections open and close on
  the same quick spring, rows that scroll sideways fade out at a side where there is more to see,
  and a keyboard's focus outline follows the rounded shape of what it surrounds.
- **The reader's page count** gives every page showing: zoomed out with three whole pages on the
  screen, it says "1-3 of 3" rather than "1 of 3" (and a screen reader, "Pages 1 to 3 of 3"). A
  page counts once at least half of it is on the screen, or, zoomed in, once it fills at least half
  of the screen; with one page showing it still says "2 of 3". After Go to page, it says the page
  you went to unless that page is among those showing. Find text still searches from the page
  that fills most of the screen, and Annotate opens on it. The preview a result's Open shows counts
  the same way.
- **A new app icon:** a solid deep-purple disc, like a moon, partly covered by a tilted sheet of
  thin white paper that it shows through in a paler tone, on the same lilac. The themed icon on
  Android 13 and newer follows it, as do the icon on About and on the language screen, the store
  listings' icon and feature graphics, and the repository's social preview.

### Fixed

- A PDF opened in the very moment a tool's screen started could, rarely, fail to open with an
  error, because the folder for its working files had just been cleared. The folder is now kept.

## [2.0.1] - 2026-11-15

### Changed

- Settings → **Donate** opens a page with the four steps to donate through
  [GitHub Sponsors](https://github.com/sponsors/Nath-Goa): open Usugami's page on GitHub (its
  button opens it in your browser), tap Sponsor, choose monthly or one-time and your amount, and
  pay. It used to open buymeacoffee.com/nath_goa. The Sponsor button on Usugami's GitHub page and
  the F-Droid listings' Donate link go to GitHub Sponsors too. Usugami itself still has no
  internet permission.

## [2.0.0] - 2026-11-14

### Added

- **Usugami opens files.** It is in Android's "Open with" list, once and under its own name, for
  PDFs and for Word (.docx), Excel (.xlsx), PowerPoint (.pptx) and EPUB files, also when the app
  that has them gives them no telling type but their name ends that way (in small letters or in
  capitals). What a file is is decided by its content, so a PDF called scan.bin still opens. Inside
  Usugami, Home has a new first section, **View**, with **Read and annotate**, which picks a PDF or
  document to open; Choose a tool, for one PDF shared to Usugami, starts with it too, and PDFs on
  Recent files open in the reader. To stop Usugami being the phone's PDF app after choosing
  "Always": Settings, Apps, Usugami, Open by default, Clear defaults.
- **The reader** shows the pages one under another at the screen's width, in their own colours
  (white in the dark theme too), turned and cropped as viewers show them, with comments and form
  fields drawn, and the page you are on at the bottom ("3 of 12"; tap it to go to a page). Pinch to
  zoom from half size to five times, or double-tap to zoom in on a spot and back; zoomed in, one
  finger moves the page any way, and the part on the screen is then drawn again sharp, so small
  print can be read at any zoom. A password-protected PDF asks for its password once, and "Opening…"
  with Cancel shows while a large file is copied in. With a screen reader, each page has the
  actions Zoom in, Zoom out and Copy the text of this page, and the page number is a button. Back
  returns to the app that opened the file, or to Home; a file opened while something unsaved is
  open asks first, and one opened while a PDF is being made waits for it. Files opened are copied
  into Usugami first, are never changed and don't go on Recent files.
- **Find text in the reader:** the magnifier turns the bar into a search field. The keyboard's
  search key searches from the page showing; every match is marked in yellow and the current one in
  orange, scrolled into view, with "3 of 17" (heard as "Match 3 of 17") and arrows that go round
  the matches. A long PDF is searched a few pages at a time, with matches showing as they are found
  and a thin bar for how far it has got. The search ignores case and accents, finds phrases across
  line breaks, reads Hebrew and Arabic the right way, and finds Chinese, Japanese and Korean as
  written, also down the page. It says when nothing was found, when it kept only the first 2,000
  matches, and how many pages had text it couldn't read. A search comes back after the phone is
  turned or Android closes Usugami.
- **Select and copy text** in the reader and in a result's preview: a long-press on a word selects
  it (the phone ticks), and round handles at each end drag it over lines and on to other pages,
  scrolling the pages when held near the top or bottom of the screen. Copy, on a bar that shows
  while text is selected, puts the text on the clipboard with spaces between words but none
  between Chinese or Japanese characters, each line on its own line, right-to-left text in reading
  order and ligatures as plain letters; below Android 13 it says "Text copied". More than 200,000
  characters is too much for one copy. A page with no text says so when long-pressed and suggests
  PDF to images or text (Usugami Lite says it can't read it). Text selected near the bottom of the
  screen moves up above the Copy bar, and when the text of a page in the selection can't be read,
  Copy copies nothing and names that page.
- **Word, Excel, PowerPoint and EPUB files in the reader:** they show as Usugami lays them out as a
  PDF, under their own name, with a note that they may look different in the app that made them,
  and **Save as PDF** leads to the usual result screen.
- **The reader's More menu:** Share, Print, Tools (Choose a tool, with this PDF), Go to page and
  Open with another app. Share and Open with another app hand over the file as it was opened, under
  its own name and with its password if it has one; such a file is copied once more first, which
  takes a moment, and the storage, for a very large one.
- **PDF to images or text**, a new tool in a new last section of Home, **Convert from PDF** (also
  offered when one PDF is shared to Usugami). **Images** saves the pages as JPG or PNG pictures,
  Small, Medium or Large (100, 200 or 300 dpi; a very large page gets fewer pixels, and a note says
  so), drawn as PDF viewers show them, comments, stamps and filled-in forms included, named after
  the PDF with the page number (Report_p3.jpg), each to open, share or save, or all together as
  Report_images.zip. **Text** makes one .txt file of the pages' text in reading order: Hebrew and
  Arabic lines in reading order, Chinese and Japanese without stray spaces, writing down the page a
  column to a line, and only what a cropped page shows. The result screen shows the text in a card
  with Show more and Show less (up to 20,000 characters) and a **Copy** button (up to 200,000). In
  Usugami and Usugami OCR, **Read pages without text** (on at first) reads scanned pages with text
  recognition in the text language chosen, and notes say which pages it read or failed on; Usugami
  Lite takes the text the PDF holds and says which pages had none. Pages are chosen by typing them
  (1,3,5-8) or tapping their previews, all of them when none are chosen. Password-protected PDFs
  work, and Cancel leaves nothing behind.
- **Page layout**, a new tool under Organize (also offered when one PDF is shared to Usugami), with
  two modes. **Crop**: drag the sides or corners of a box on a page, or crop each side 1% more or
  less with buttons, and Whole page to start again; the box takes the same share of every page
  cropped, all pages or the ones typed like 2,5-7, also of pages turned sideways. Crop PDF saves a
  copy in which what is outside the box is hidden, not removed (Redact PDF removes it), and links,
  form fields and bookmarks stay as they were. **Pages per sheet**: 2, 4, 6 or 9 pages on each A4 or
  US Letter sheet (US Letter first when the PDF's first page is), across then down, with an
  optional thin border round each page, on sheets turned whichever way the pages come out bigger,
  with a preview of the first sheet and how many sheets there will be. Text stays sharp and
  selectable, comments and filled-in fields are drawn as they look, and links, bookmarks and form
  fields don't carry over. The new PDF is named like Report_layout.pdf.
- **Document info**, a new tool last under Optimize and protect (also offered when one PDF is shared
  to Usugami): a PDF's title, author, subject and keywords, when it was created and last changed (in
  the phone's time zone), the apps that made it, its pages, PDF version and file size. The title,
  author, subject and keywords can be changed or emptied, in any language; Save PDF makes a new PDF
  (Report_info.pdf) in which only what was changed is written, in both the PDF's info and its XMP
  metadata, and everything else stays as it was. **Remove all info** clears them, with the dates and
  app names, and the hidden details other apps keep in a PDF (extra metadata on the document, its
  pages and pictures, editing apps' private data, the app that made each layer, the file's ID, which
  gets a new random one), so the PDF's own info no longer says who made it or with what; Undo takes
  it back, and a new title or the like can still be typed. Pages, comments, form fields, attachments
  and signatures aren't touched. A digitally signed PDF says before saving that its signature won't
  be valid in the new PDF, a password-protected PDF is saved without its password, and extra info
  that can't be read is said to be left out. What was typed survives turning the phone, the result
  screen and Android closing Usugami, and leaving with changes asks first.
- **Black and white** in Compress PDF: a switch under the levels (one switch for all PDFs when there
  are several), off each time the tool opens, turns every colour into a shade of gray at any level.
  Text stays real, selectable text and drawings stay drawings: pages are never turned into
  pictures. Pictures (JPEG, JPEG 2000 and CMYK pictures among them), gradients, patterns, form
  fields and comments turn gray too, and a photo Compress PDF shrinks comes out as a smaller gray
  JPEG. With the switch on, a PDF with colour always comes out gray, also when it is no smaller, and
  the message says so; a PDF with no colour is treated as before. What can't be turned gray (a rare
  kind of gradient, a picture Android's renderer can't draw, or a JPEG 2000 that carries its own
  transparency) is left as it was, a message says so, and the PDF's card on the result screen names
  the pages still partly in colour. Home's search finds Compress PDF for "black and white",
  "grayscale", "gray", "grey" and "monochrome".
- **ID card scan:** Scan document has a third, quieter button, "ID card: both sides on one page".
  It asks for the card's front, a photo taken with the phone's camera app or one image chosen, then
  its back; each side has its own crop screen, the front starting on Original and the back with the
  front's look. Both sides go on one page of the PDF, the front above the back, at the card's real
  size (85.6 mm wide, a passport page 125 mm), centred, and kept sharp enough for small print. **No
  back side** keeps a card with one side, whose page has **Add back side** to add it later. In
  Images to PDF a card is one tile showing the sheet as it will print: it moves as one page, its
  crop button crops either side again, and its remove button removes the whole card. With text
  recognition on, the text of both sides can be searched and copied. Made one PDF per image, a card
  is one PDF, named after its front. Home's search finds Scan document for "ID card", "identity
  card", "passport", "driving licence" and "driver's license". Still no camera permission.
- **Print:** a Print button for every PDF on the result screen (each PDF's own when there are
  several), in Recent files and in the reader, opening Android's own print screen with its preview,
  printer, copies, paper size, pages and "Save as PDF". The PDF is sent as it is, so text stays
  text, and forms and signatures print as they look. No permission, and nothing leaves the phone
  except to the printer chosen. A phone that can't print shows no Print.
- **App shortcuts:** long-press Usugami's icon for Scan document, Images to PDF, Merge PDF and
  Compress PDF, in the language chosen in Usugami, each with its tile's icon (Usugami Lite has its
  own). They act wherever Usugami is: over changes not saved, or a PDF, images or a text file made
  and not saved yet, Usugami asks first ("Discard your changes?", "Discard this PDF?" or "Discard
  what you made?"); in Images to PDF, Scan document adds a photo, and Merge PDF and Compress PDF open
  over the images, Back returning to them; while Usugami is making something, the shortcut says it
  is still working. Scan document's shortcut used while a scan is going on brings that scan back.
- **German, Brazilian Portuguese and Indonesian**: pick one on the first-launch screen, in Settings
  → Language, or on Android 13 and newer in the phone's own language settings for Usugami. A phone
  set to any Portuguese gets the Portuguese texts. Home's search knows the words German, Portuguese
  and Indonesian speakers use for each tool.
- **Text recognition in German, Portuguese and Indonesian**, umlauts and accents included (ä, ö,
  ü, ß, ã, õ, ç): in Usugami with the same download as English, in Usugami OCR built in. It starts
  on the app's language.
- Settings has a **Donate** link that opens
  [buymeacoffee.com/nath_goa](https://buymeacoffee.com/nath_goa) in your browser. Usugami itself
  still has no internet permission.

### Changed

- **Annotate replaces Edit PDF.** The Annotate button at the top of the reader opens Edit PDF's
  tools (text, drawings, highlights, shapes, pictures, six colours, Undo and Redo) on the page
  showing, and Back to reading returns to that page with what was added drawn. Once something is
  added, Save PDF makes a new PDF (Report_annotated.pdf) and shows the result screen; the file
  opened stays as it is. Until then, the reader's More menu has no Share, Print or Open with another
  app, which would hand over the file without the additions, and a document's Save as PDF is
  hidden. Every word that found Edit PDF, in every language, finds Read and annotate.
- **Reorganize PDF** does what Rotate PDF and Delete pages did: pages are selected by tapping them
  (each a check box), by typing them like 2,5-7 in Selected pages, or with Select all, and the bar
  above the pages turns all the selected pages left or right or removes them, saying how many are
  selected ("Selected: 3 of 12"); with one page selected it still moves it earlier or later. A PDF
  keeps at least one page ("Keep at least one page."), and pages typed that can't be used are
  explained once typing is done. Pages added go after the last selected page. Pages only turned or
  removed are saved exactly as the two old tools saved them. PDFs made by turning or removing pages
  are named like Report_reorganized.pdf. Searching Home for "rotate", "turn", "delete" or "remove"
  finds Reorganize PDF.
- **Documents to PDF**: Home's Create PDF section has one tile in place of Word to PDF, PowerPoint
  to PDF, Excel to PDF and EPUB to PDF. It opens the file picker with all four kinds together
  (several can be picked) and Usugami opens the right converter by itself, which works as before.
  Picked files of several kinds: the kind most of them are is converted and the others are named as
  left out, as are files Usugami can't convert. A document whose type the phone doesn't know is
  recognised by its content. The search finds the tile by every word that found the four converters.
- **Open** on a result screen shows the new PDF inside Usugami, in a preview with Find text, Go to
  page and Open with another app; Back returns to the result as it was.
- **Redact PDF**: Find text finds Chinese, Japanese and Korean as they are written: a word wrapped
  onto the next line at any character, with a box on each line; writing that runs down the page,
  with a box down each column; a name with or without its space; full-width letters and digits by
  plain ones, and half-width katakana and ordinary katakana by each other. A notice under Find text
  names the pages with text it couldn't read, so they can be checked by hand.
- The result screen, Save to Downloads, Save as…, Save to folder, Share, Open and Recent files
  handle images and text files as well as PDFs, each as what it is, with its own heading, icon and
  type; the Usugami watermark is offered only when there is a PDF.
- The text language for text recognition is chosen from a menu, now that there are seven.
- Long jobs on one PDF show how far they have got ("Page 3 of 40").
- Usugami carries PDFBox's tables for Chinese, Japanese and Korean fonts again (all 90 CMaps, about
  1.2 MB in each app), with which it reads the text of such PDFs.

### Removed

- **Rotate PDF**, **Delete pages** and **Edit PDF** are no longer tools on Home and in Choose a
  tool: what they did is in Reorganize PDF and in Annotate. After the update, a tool screen of
  theirs that Android kept opens Home.

### Fixed

- **Redact PDF**'s Find text reads PDFs whose Chinese, Japanese or Korean fonts carry no list of
  their letters (no ToUnicode map), as invoices and reports from TCPDF, FPDF and iText and older
  Acrobat files often have them, where it said "Couldn't search this PDF." or found nothing. A page
  it can't read no longer stops the search of the others.
- **Usugami OCR** reads the whole of a word whose letters are nearly too large for it, such as a
  name across an ID card, where it used to misread the word's last letter.

## [1.6.5] - 2026-11-11

### Changed

- **Scan document** and the crop step find a page that runs off the photo on one side, or ends at
  the photo's border there, such as a book's page photographed close: the outline is the paper as
  far as it shows, with the photo's border for that side and the page's own edges for the other
  three. Such a page was never found before, and the outline started 8% in from every side. It is
  found when the paper ends at those three edges with the desk beyond them, and the page shows its
  print. With fewer than three of the page's edges in the photo, the outline still starts 8% in,
  to be dragged: on real photos two edges proved too little to tell a page by.

### Fixed

- **Scan document** and the crop step: a table printed on a page is no longer taken for the page.
  On a photo of a textbook's page taken close, the page as wide as the photo, the outline went
  round a ruled table on the page and the screen said the page was found. Now an outline whose
  sides are rules drawn on the paper, or beyond which the printed paper goes on, is not the page:
  a table, a box round an example, a tinted panel or a printed photograph. Thin rules and print
  are looked at on a finer copy of the photo, where they show. Where the page itself can't be
  told, the screen says to drag the corners instead of offering the table.
- The crop step no longer draws a side of the outline on past the page's corner to a line that
  only passes by, such as a streak in the wood of the desk above the page or a rule printed across
  a receipt. A page lying square on a wooden desk is found more often: the grain alongside it no
  longer counts as the page's edge going on past its corners. In return, a page whose edge is
  covered or fades out right beside a corner, on a desk as white as the paper, is sometimes not
  found for sure, and its corners are then dragged.

## [1.6.4] - 2026-11-10

### Fixed

- **Excel to PDF** starts Arabic and Hebrew text at the right of its cell and lets it run on into
  the empty cells to its left, as Excel does for a cell with no alignment of its own, where it sat
  at the left and ran on to the right. In a cell that wraps its text, such text set to the left or
  to the right now goes to that side instead of the other.
- **Images to PDF**, one PDF per image: a ZIP file of the PDFs saved or shared just as the
  **Usugami watermark** is switched on or off, or changed, waits for the watermark and then holds
  every PDF with it. It could hold some PDFs with the watermark and some without while the screen
  said it was saved, or fail.
- **Usugami watermark**: the message that a PDF certified against any change gets no watermark is
  said once, not again each time Android closes Usugami in the background and the result shows
  again.
- **Usugami watermark**: a crafted PDF whose signature claims an impossibly long signed part gets
  the watermark like any unsigned PDF, where adding it failed with a message.

## [1.6.3] - 2026-11-10

### Fixed

- **Scan document** and the crop step: a page lying tilted on a tall or wide photo, such as one
  turned 30 degrees to the right on a phone's tall photo, comes out of the crop step upright
  instead of on its side. Its top-left corner is now the one nearest the photo's top-left in
  pixels, not in fractions of the photo's sides.
- **Excel to PDF** groups digits the way the phone's region does, as Excel does on a computer set
  to that region: with the phone set to India a number reads 12,34,567.89 instead of 1,234,567.89.
- **Excel to PDF** shows a negative number that rounds to nothing as Excel does, 0.00 instead of
  -0.00, such as the tiny amount left over when a sum should come to zero. A format with a section
  of its own for negative numbers still uses it.
- **Recent files**: a PDF saved with Save as, or into a folder picked to save into, leaves the list
  once it, or that folder, is deleted or renamed in the phone's Files app, instead of staying
  listed as a file that can't be opened.
- **Compress PDF** and the **Usugami watermark** keep what another app added to a digitally signed
  PDF after Usugami's watermark, such as a second signature, a note or a page. Compress PDF cut
  such a PDF back to how it was first signed and said it was kept as it was, and changing the
  watermark or turning it off cut it back too.

## [1.6.2] - 2026-11-09

### Added

- **Word to PDF** prints footnotes and endnotes, which it used to leave out. Each note's mark
  appears in the text in the document's style, usually raised, and again at the start of the note.
  Footnotes go at the foot of the page where their reference falls, above the bottom margin and
  under Word's short line, or just below the text when the document puts them there. A footnote
  that doesn't fit goes on at the foot of the next page, under a line as wide as the text; a long
  one keeps at least two lines on its reference's page, as Word's widow and orphan control does,
  and when even that doesn't fit, the line with the reference moves to the next page with it.
  Endnotes go at the end of the document, or at the end of each section when the document says so.
  Notes are numbered as the document says: footnotes 1, 2, 3 and endnotes i, ii, iii unless it says
  otherwise, or letters, roman numerals or Word's * and † symbols, starting again in each section
  or on each page when it asks, also when a reference moves to the next page. A note with a mark of
  its own, such as *, keeps it.
- While a job shows its progress (making a PDF from images, reading its text, converting a Word,
  PowerPoint, Excel or EPUB file, any PDF tool, the Usugami watermark or a ZIP file), the screen
  stays on instead of going off after the phone's timeout. It goes off as usual once the job ends,
  fails or is cancelled.

### Changed

- **Split PDF** names each PDF by the pages it holds, in every way of splitting: Report_p3.pdf for
  page 3, Report_p3-5.pdf for pages 3 to 5, and Report_p10,1-3,5.pdf for pages 10, 1 to 3 and 5
  put together in that order, where it was Report_split_1_3-3.pdf. A long list of pages keeps its
  first pages and its last, as in Report_p1,3,5,…,99. The file name starts as the PDF's own name,
  Report, where it was Report_split. A name typed instead takes its place, as in Chosen_p1.pdf, and
  names their ZIP file as it is, Chosen.zip, as before; with the PDF's own name, the ZIP file is
  still Report_split.zip. A single PDF given a name of your own keeps exactly that name.
- **Add page numbers**: the numbers, and their distance from the page's edges, grow and shrink with
  the page as it is shown, turned and cropped. They look as before on A4 and Letter paper, but are
  small on a small label instead of covering it, and large on a poster instead of being too small
  to see.
- A message about files left out or that couldn't be used (shared files, picked PDFs or documents,
  and PDFs worked on several at once) names the first three and says how many more there are, such
  as "a.pdf, b.pdf, c.pdf and 247 more", where it named every one, and still counts them all.

### Fixed

- **Word, PowerPoint, EPUB and Excel to PDF**: text that runs on without a space for more than a
  line, such as a pasted hash, key, base64 block or list of codes, no longer takes huge amounts of
  memory: 100,000 such characters, with or without hyphens, took hundreds of megabytes, about 2 GB
  on some phones, and now take under 10 MB. Such text breaks where Word breaks it, after a hyphen
  when there is one and otherwise at the end of each line, character by character, and no longer
  after its slashes. A word wider than the line goes on lines of its own, and in a justified
  paragraph the line before it, or the one holding its start, stays justified.
- **Images to PDF**, the scanner's **Upload images** and **Edit PDF** read a very large HEIC or
  AVIF photo, such as one of 200 megapixels, a tile at a time, in about a quarter of the memory it
  took, so it is no longer at risk of being too big to add. It is kept at the same size and in the
  same colours as before.
- **Usugami watermark**: it is drawn as the outlines of its letters instead of written as text, so
  searching, selecting or copying a watermarked PDF's text no longer finds "Usugami", and screen
  readers no longer read it out. It looks as before: a bold "Usugami" in the same grey, size, place
  and opacity. The page under its sliders shows exactly the letters the PDF gets, where it
  stretched the phone's own bold font to fit. A PDF watermarked by 1.6.1 still has its watermark
  taken off exactly, and gets the new one when it changes.
- **Usugami watermark** on a digitally signed PDF, such as one Compress PDF keeps as it was: the
  watermark is added after the signed part, so the signatures stay valid, instead of the whole PDF
  being saved again, which broke them. Changing the watermark or turning it off gives back the
  signed PDF byte for byte, also when it has extra bytes after its end, as some downloads add.
  Compress PDF run again on such a PDF keeps it as it was signed when it can't make it smaller. A
  PDF whose certification allows no changes at all gets no watermark, and a short message says so
  once.
- **EPUB to PDF** and **Excel to PDF**: a paragraph, or a cell's text, reads in one direction on all
  its lines, the one its first letter gives. A line after a line break no longer takes its own
  direction, so a Hebrew or Arabic paragraph's line starting with a Latin word or a link no longer
  reads left to right.

## [1.6.1] - 2026-11-09

### Added

- **Images to PDF** and the scanner's **Upload images** take HEIC, AVIF, WebP, BMP and GIF images
  as well as JPG and PNG, from Photos, Files or a share, and put them on the page the right way up,
  as the gallery shows them. HEIC needs Android 9 or newer, and AVIF Android 12 or newer. An
  animated GIF gives its first frame.
- A photo added from **Photos**, Android's photo picker, which hides the photo's file name, is named
  Photo_ and the date and time it was taken, instead of a number such as 1000000163, and so is the
  PDF made of it alone.
- An optional **Usugami watermark**, to support the app: the word "Usugami" in the bottom-right
  corner of each page, small and light grey unless you change it, and upright on turned pages too.
  A switch at the top of the result screen, above Open, Share and Save, turns it on or off for the
  PDFs just made, in every tool, without making them again. The arrow on that switch opens **Size**
  and **Opacity** sliders with a live preview: the size goes from barely visible up to half the
  page's width, and the opacity from faint to solid. It is off until you turn it on, and Usugami
  remembers the choice and the sliders. A copy saved before a change stays as it was; save again
  for the new version.

### Changed

- The message for skipped files names the image types Usugami takes, and on Android 8 to 11 only
  those that Android version can read.
- Images to PDF's card on Home and its empty screen say "images" instead of JPG and PNG, and Home's
  search finds it by JPG, PNG, HEIC or WebP.

### Fixed

- **Word to PDF**: documents with different headers and footers on odd and even pages show the even
  ones on even pages, instead of the odd ones on every page. Headers, footers and contents lines
  with centre and right tab stops keep their middle and right-hand text on the line where Word puts
  it, and their page numbers against the right margin when their style indents the first line.
  Lists in legal style number their sections 1.1 under Article I, not I.1. Cancel stops at once on
  a table thousands of rows long or a table cell holding a long text.
- **PowerPoint to PDF**: text boxes that shrink or grow with their text keep their own alignment,
  direction and line wrapping, so text set not to wrap no longer runs onto extra lines over other
  text. Chinese, Japanese and Korean text in vertical text boxes stands upright, one character under
  another, while Latin letters still turn as in PowerPoint.
- **EPUB to PDF**: Chinese and Japanese books whose files break a paragraph's lines no longer get
  stray spaces in the middle of sentences, also next to italics, links or other marked words.
  Japanese and Chinese books written in columns down the page fill the page's width instead of a
  narrow strip.
- A damaged PDF whose list of pages is wrong (miscounted, a page without its type, or a list that
  leads back into itself) opens with the pages other viewers show, so the PDF tools no longer fail
  on it, Merge PDF no longer puts another PDF's page in its place, and its previews and Redact PDF
  see those same pages.
- **Split PDF**: links between pages that go into the same part keep working, also links to a named
  place, and a damaged named place no longer makes Split fail. The parts split from a PDF with a
  very long name all begin with the same name and keep their page numbers and the _split ending.
- A PDF with a very long name keeps the ending each tool adds to it, such as _redacted, as the name
  is shortened instead.
- **Compress PDF** says when a PDF that had a password couldn't be made any smaller, instead of
  handing back a bigger file without a word.
- **Flatten PDF**, **Sign PDF**, **Edit PDF** and **Redact PDF** show, in some forms, the name
  chosen in a drop-down list, such as a country's, instead of the code the form keeps for it or
  another choice's name.
- **Edit PDF**: a HEIC or AVIF photo stored turned goes on the page the way the gallery shows it,
  not a quarter turn off.
- A page's small picture in the editor, the crop screen's picture and a picture put on a page in
  Edit PDF no longer have a thin grey line along one edge, which showed on white paper and in the
  PDF.
- **Redact PDF**: Find text finds letter-spaced text, such as a name in a heading set in spaced
  capitals; a name, email address or number that breaks onto the next line after a hyphen, boxing
  all of it even when the line before ends the same way (Bob after Bo-); and a word hyphenated at
  the end of a line. Patterns and transparency masks that only a redacted page used are removed too
  where pages share them, so their text no longer stays in the file.
- **Scan document** and **Images to PDF**: a file shared to Usugami while a page is on the crop
  screen no longer loses the corners moved, the Filters step or the look chosen there: Back from the
  tool it opened returns to the page as it was left. Create PDF tapped just after a photo is taken,
  while its crop screen is still opening, no longer opens the PDF choices over that screen, so the
  photo can no longer go into the PDF uncropped.
- A tool's PDF given up for images shared while it was being made no longer shows as being made in
  the next tool opened.
- When Android closes Usugami in the background while it is making a PDF, Usugami says so when you
  come back, instead of showing the screen as if Convert was never tapped. Saving to Downloads or a
  folder again after Android closed Usugami no longer adds a second copy of each PDF there.
- With large text in landscape, the PDF password box can be scrolled to (a long file name used to
  push it out of sight), and the Language and Appearance choices in Settings and the text
  recognition problem message scroll instead of being cut off.
- The clock and battery above the signature pad show in dark icons on the light theme, as on every
  other screen, instead of white ones that couldn't be seen.
- **Usugami OCR** reads very large words, such as a poster's, a sign's or a slide title photographed
  close up, also on small pages such as a postcard, which it used to leave out or read only in
  pieces. A stamp, logo or picture beside the text no longer moves lines out of order.
- Crafted Word, PowerPoint and Excel files built to keep Usugami busy, in more of the ways such
  files are made (written in UTF-16, for one, or with tags and text hidden behind comments), are
  refused as damaged in moments, instead of keeping Usugami busy for minutes where Cancel couldn't
  stop it. Leaving Word, PowerPoint, Excel or EPUB to PDF while such a file is being checked stops
  the check at once, so the next file opened no longer waits behind it, and Cancel also stops a
  conversion stuck reading the links between such a file's parts.
- A crafted PDF whose small parts unpack to gigabytes can no longer fill the phone's storage while a
  PDF tool reads it: Usugami leaves a quarter of a gigabyte free for the phone and its other apps,
  and says storage ran out if it needs more.
- **Android 8**: opening a PDF with a password no longer stops Android's renderer from drawing any
  PDF until Usugami is closed, which left page previews, Redact PDF, Edit PDF and Sign PDF blank and
  made redacting fail. Excel to PDF makes PDFs whose text looks, searches and copies right, where
  viewers drew each letter about nine times as wide, over the letters after it. With Dark or Light
  chosen in Settings, the status bar's icons follow it, where they could be hard to see.

## [1.6.0] - 2026-11-09

### Added

- **Scan document**, a large card at the top of Home: **Take photo** opens your phone's camera app,
  and **Upload images** picks one or more images from your gallery. Each page then goes through two
  steps: **Crop page**, then **Filters**. After a photo, **Take another** or **Done**; uploaded
  images come one after another ("Page 2 of 5"), with **Next**, and **Done** on the last. Closing
  part way keeps the images not cropped yet in the page list as they are. After Done, the pages wait
  in Images to PDF, to reorder and make into a PDF as before; a scan from Home that ends with no
  page, such as the camera closed without a photo, goes back to Home. Usugami still asks for no
  permissions: your camera app takes the photos.
- **Filters**, the second step: the page large, as it will be in the PDF, each look shown on the
  page itself, and **Brightness** and **Contrast** sliders that change every look, black and white
  included. **Apply to all pages** gives every page the look, brightness and contrast, also the
  images of a scan still being added.
- Three new looks, for seven in all (Original, Lighten, Enhanced, Super enhanced, Grayscale,
  Black & white and Ink saver): **Lighten** brightens the page and softens its shadows, keeping it
  close to the photo; **Super enhanced** makes the paper whiter, the print darker and sharper and
  colours richer; **Ink saver** is black and white that leaves large dark areas hollow, to save ink
  or toner, and is stored one bit a pixel too.
- **Crop page**: a handle in the middle of each side moves that whole side, and **Rotate left** and
  **Rotate right** turn the image a quarter at a time, on both steps.
- A screen reader hears which page of a scan each step is on ("Crop page, Page 2 of 5") and finds
  Scan document as a heading; with large text, the buttons under each step stack instead of
  breaking words.
- **Excel to PDF**, under Create PDF on Home, after PowerPoint to PDF. Usugami reads .xlsx workbooks
  (.xlsm and templates too, leaving their macros alone) on your phone, with no upload, and puts each
  visible sheet on pages as Excel prints it: its print area, or everything from A1, with its title
  rows and columns on every page, its page breaks, and its paper size, orientation, margins, scale
  and Fit to. Cells show their numbers, currencies, percentages, fractions, dates and times as
  Excel shows them, red negatives and other format colors included. Fonts, colors, fills, borders,
  alignment, wrapped and merged cells, column widths and row heights, pictures, and headers and
  footers carry over, with pages numbered through the whole workbook. Hidden sheets, rows and
  columns are left out, and so are pages with nothing on them. The text stays searchable, and
  Home's search finds the tool by words such as "spreadsheet" or "xlsx".
- Excel to PDF's choices, the same for every workbook: **Page size** and **Orientation** ("As in
  the file" at first, or one for every sheet); **Fit columns to page width**, on at first, which
  shrinks a wide sheet so its columns fit across the page, but never below half size (a sheet set
  to fit its own way keeps that, and with it off, columns that don't fit go on more pages, as Excel
  prints them); and **Gridlines**, off at first, as in Excel: a sheet set to print its gridlines
  always gets them, and with the switch on, light gray lines also go on every sheet that shows them
  on screen. Pick several workbooks to convert them at once, one PDF each.
- What Excel to PDF leaves out: charts, shapes, comments, conditional formatting (the values a data
  bar hides stay hidden), table styles and sparklines. Formulas aren't recalculated: each cell
  shows the value the file saved, and a formula the file kept no value for shows itself. Your
  phone's fonts stand in for the workbook's, at the same widths, so text wraps about where it does
  in Excel. Old .xls files and password-protected workbooks are refused with a message saying what
  to do, and so is a workbook too big for a phone (over 5,000 pages): set a print area for the part
  you need.
- **Recent files**, on Home under Scan document (the last three) and on a screen of their own
  (**See all**): the files you save, from any tool, newest first, with when you saved each and its
  size. Tap a file to open it in another app, or use its menu to **Share** it or **Remove from
  list**; **Clear list** on the Recent files screen empties the list after asking. Neither deletes
  a file. Files saved to Downloads, with **Save as…** or into a folder are listed, ZIP files of
  several PDFs and each PDF saved on its own too; a file saved again moves to the top instead of
  showing twice, and the list keeps the last 50. Files only shared or opened aren't listed.
- A file deleted in another app leaves Recent files by itself, and one renamed in Downloads shows
  its new name (one renamed or moved anywhere else leaves the list). If Usugami can no longer open
  a listed file, tapping it says so and offers to remove it. A screen reader hears each file as one
  item, with Share and Remove from list as its actions, and finds Recent files as a heading.
- Recent files needs no permission and stays on your phone. Usugami can always read what it saved
  to Downloads; for the other files on the list, it keeps read access only to them (at most 50)
  and to a folder saved into while one of its files is listed, and gives that access back once
  they leave the list.

### Changed

- Images to PDF's **Take photo** and a page's crop button go through the same two steps: the look
  is chosen on Filters instead of beside the corners.
- Every new scan starts on **Enhanced**; after that, each photo taken or image uploaded starts on
  the look chosen last.
- Usugami also looks for a page by its edges and colours, as document scanners do, so it can now
  find a white page on a white or light desk, a page on a brighter table or a pale coloured desk,
  and one held in a hand, with its corners placed more exactly. When it can't, drag the corners
  onto the page as before.
- **Share to Usugami** also takes Excel files (.xlsx), which open in Excel to PDF. Home's search
  finds Excel to PDF among the tools for several files too, with "batch", "many" or "several".
- The privacy policy (Settings → About) says what Recent files keeps on your phone and which read
  access Usugami keeps for it.

### Fixed

- **Word, PowerPoint and EPUB to PDF**, **Compress PDF**, **Add page numbers**, **Add watermark**
  and **Flatten PDF**: after Start over, the next file's PDF gets that file's name, not the name the
  file before had.
- **Word and PowerPoint to PDF**: a damaged or crafted file with a tag or text over 8 MB long, a tag
  with thousands of attributes, or parts nested tens of thousands of levels deep is refused as
  damaged within seconds, instead of running out of memory or taking minutes.

## [1.5.3] - 2026-11-06

### Fixed

- **Merge PDF**: merging whole PDFs keeps each one's page numbers; one without labels before one
  with them is numbered 1, 2, 3, in labels viewers can read.
- **Redact PDF** also takes an image under a box out of the file when an annotation on another page
  draws it out of sight.
- **Sign PDF**: a signature much taller than it is wide, such as one stroke down, can be made
  smaller than the page instead of filling its height; on Android 17 it lands exactly where the
  preview shows it.
- **Edit PDF**: a slider or drag brought back where it started no longer takes Redo away; a slider
  whose item is let go while a finger still holds it no longer joins the next change into one Undo;
  a size or thickness changed with a screen reader is also what the next text, stroke or shape gets.
- **Split PDF**: the chosen pages belong to their PDF, so the next PDF picked starts with none chosen.
- **Delete pages** and **Split PDF**: tapping a page while the typed pages can't be read keeps what
  was typed.
- **Add watermark** previews the new first PDF when the PDFs are reordered while a preview is being
  made.
- A long name is shortened between whole letters, so an accent, a vowel sign or part of an emoji
  isn't cut off; a name Windows keeps for a device (CON, NUL, COM1…) gets an underscore, so the file
  can be copied to a PC or unzipped there.
- A JPEG with a JFIF header keeps the colours the gallery shows, even when it labels its colours R,
  G and B; a picture more than 4800 times longer than wide gets a page viewers accept.
- A photo just taken is no longer lost when the storage is almost full.
- Saving to a folder again after a failed save copies only the missing PDFs, instead of adding
  "Name (1).pdf" for the others.
- Cancelling Create PDF while text is being read no longer leaves the PDFs in the cache.
- An app a PDF was shared with can no longer read a later, different PDF with the same name.
- "Discard images?" no longer stays over the screen that shared files open, where Discard threw them
  away.
- A language picked before the phone was updated to Android 13, or Light or Dark picked before it
  was updated to Android 12, is kept.
- Text recognition that Google Play services stops by itself is reported, instead of the PDF being
  dropped without a word.
- **Usugami OCR**: words on a very long line keep the space between them where the line is cut.
- **Word to PDF**: a paragraph with more space before it than the page has stays on the page, and a
  short one stays whole; tab stops on a paragraph add to its style's, and a stop it clears is left
  out; a paragraph hundreds of pages long converts in seconds instead of minutes; a page number in
  the body text shows its own page, not 0 or the previous section's; tables whose cells claim
  millions of columns, or a negative number, convert instead of failing.
- **PowerPoint to PDF**: a damaged chart, SmartArt, picture or table style leaves out just that
  shape, not the whole presentation; a table saved without column widths fills its frame instead of
  running four slides wide; numbered lists go on counting after an empty paragraph; colours set to
  their inverse, grey or complementary colour are drawn that way, and shapes set to take their
  group's fill are filled as the group is.
- **Word and PowerPoint**: Strict Open XML files keep their line spacing, colour shades, gradients,
  shrunk text, superscripts and picture crops.
- **EPUB to PDF**: an `<object>` shows the picture or words it holds in its place; bookmarks to a
  heading that follows text open on the heading's page; lists get space above and below (only nested
  lists go without); text sized in rems of a smaller root font shows at its size, not 1.6 times too
  big; a crafted style sheet no longer hangs the conversion; a picture written into the page itself
  (a `data:` address) leaves its description in its place.
- Usugami's own F-Droid repository shows each version's What's new and dates each version by its
  release, and isn't published when a release APK is left out, such as one signed by another key.

## [1.5.2] - 2026-11-05

### Added

- **Usugami's own F-Droid repository**: add [nathank.me/usugami](https://nathank.me/usugami/) to
  F-Droid, Droid-ify or Neo Store to get Usugami (with the open-source text recognition of Usugami
  OCR) and Usugami Lite with automatic updates. It serves exactly the APKs published here, signed
  with the same key.

### Fixed

- **Redact PDF**: Find text now also finds text in link and email addresses (also when written with
  escapes, like `Jos%C3%A9`), in the files links and buttons open, and in form fields' hidden values,
  names, tooltips, choices and default values, even in fields no page shows, and takes it out of the
  file.
- **Redact PDF**: Find text now finds Hebrew and Arabic text typed as you would write it.
- **Split PDF** no longer leaves blank pages where a page's picture is a JPEG 2000 image, and
  Redact PDF and Delete pages see that such pages draw those images.
- A PDF nested too deeply, in its contents or its pages (a damaged or crafted file), is refused as
  unreadable when it is added instead of closing Usugami.
- **Flatten PDF**: fields it can't draw stay fillable even when another field's widget doesn't say
  which page it is on.
- **Compress PDF** leaves spot-color, CMYK and Lab JPEG images as they are instead of changing their
  colors.
- **Delete pages**, **Reorganize PDF** and **Merge PDF** no longer hang on a PDF whose bookmarks
  loop, and can be cancelled there.
- Photos taken while other images are still being added are no longer lost when Android closes
  Usugami in the background.
- Images still being added when Android closes Usugami are no longer lost without a word: Usugami
  says to share or add them again.
- **Edit PDF**: resizing text or a drawing by its handle no longer makes it jump bigger as the drag
  starts, or refuse to shrink.
- **EPUB to PDF**: books whose first page is a picture other than the cover open on their cover, and
  the cover is no longer added again at the end.
- **EPUB to PDF**: in right-to-left books, text set to align right or left stays on that side, and
  list bullets and indents are on the right.
- **Word to PDF**: Arabic, Hebrew, Hindi and other complex-script text gets the size, bold and
  italic Word gives it.
- Cancelling a ZIP file saved over an existing file, or running out of space while saving it,
  leaves that file as it was.
- A name ending in ".pdf." no longer saves as "Name.pdf.pdf".
- Usugami's F-Droid repository shows Usugami's icon instead of a QR code, and Usugami Lite is no
  longer listed under OCR.

## [1.5.1] - 2026-11-04

### Changed

- **Usugami Lite is an app of its own** (package `io.github.nath_goa.usugami.lite`), so it can be
  listed on F-Droid and installs next to Usugami. Had Lite 1.5.0? The new Lite installs as a separate
  app: save anything you need from the old one (listed as "Usugami"), then uninstall it.
- **Getting ready for F-Droid**: Usugami (with the open-source text recognition of Usugami OCR) and
  Usugami Lite build reproducibly, so F-Droid can offer exactly the APKs published here, signed with
  the same key, and you can switch between F-Droid, GitHub and Obtainium without reinstalling.
- Usugami OCR's text-recognition library comes out byte for byte the same wherever it is built, and
  is 17 KB smaller.

## [1.5.0] - 2026-11-04

### Added

- **Three editions.** Usugami now comes as **Usugami** (Usugami.apk, recommended), **Usugami Lite**
  (Usugami-lite.apk) and **Usugami OCR** (Usugami-ocr.apk). They share a package name and signing
  key, so you can install any one over another and keep your files and settings. Settings → About
  shows which one you have.
  - **Usugami** works as before, with text recognition through Google Play services.
  - **Usugami Lite** has every tool except text recognition, and no Google code at all.
  - **Usugami OCR** has open-source text recognition built in: PaddleOCR's PP-OCRv5 models, run on
    your phone by Tencent's ncnn. It reads English, French, Spanish and Hindi (Hindi mode also
    reads English words), fully offline and with no Google code. It is about 14 MB.
- **Scan with the camera.** **Take photo** in Images to PDF opens your phone's own camera app, page
  after page (Take another, then Done); Usugami still asks for no permissions. Drag the four corners
  onto the page's corners and it comes out straight, as if scanned; Usugami finds the page by itself
  when it stands out from the table, a magnifier shows what is under your finger, and arrow buttons
  and screen-reader actions move a corner a step at a time. Every page has a **Crop** button, for
  gallery photos, files and shared images too, and can be cropped again from scratch.
- **Looks for scanned pages**: **Original**, **Enhanced** (white paper, no lamp color or shadows,
  darker print), **Grayscale** or **Black & white**, previewed as they will be in the PDF, for one
  page or all. Black-and-white pages are stored one bit a pixel (CCITT Group 4, as scanners do),
  so a page of print takes about 10 KB instead of 50 to 350 KB as a photo. Text recognition reads
  cropped pages as cropped.
- **Batch mode.** Compress PDF, Add page numbers, Add watermark and Flatten PDF work on many PDFs at
  once, and Word, PowerPoint and EPUB to PDF convert many files at once, one PDF each. Pick several,
  add or remove files as you go, and name each new PDF. **Compress PDF** sets the level for all PDFs
  in one go or gives a PDF a level of its own. Files are made one after another with "PDF 2 of 5"
  progress, Cancel stops them all, and a file that can't be made is named while the others are
  still made. Home's search finds these tools with "batch", "many" or "several".
- When a tool makes several PDFs (batch mode, or Split PDF in parts), each PDF on the result screen
  has its own **Open**, **Share** and **Save** buttons and a "Saved" mark; **Save to Downloads** and
  **Save to folder…** still save them all, each as its own file, never twice.
- **Share PDFs, Word, PowerPoint and EPUB files to Usugami** from another app, as well as images.
  PDFs open the new **Choose a tool** screen (every PDF tool for one PDF; Merge PDF and the batch
  tools for several), and documents open their converter with the files added. Shared files are
  copied in at once; files shared while a tool has unsaved work ask first, and ones shared while a
  PDF is being made wait for it.

### Changed

- **Usugami OCR replaces Usugami Offline**, which used Google's closed-source ML Kit.
  Usugami-offline.apk is no longer published: install Usugami-ocr.apk (or Usugami-lite.apk) over
  it, and your files and settings stay. If Obtainium follows Usugami-offline.apk for you, add
  Usugami OCR or Usugami Lite instead.
- **Text recognition reads your original photos**, not the compressed copies inside the PDF, so
  small print is found even at Extreme compression. In tests at Extreme, Usugami OCR's errors fell
  from about 29% to under 4%, and Usugami's own recognition got better too. Long scrolling
  screenshots are read at a readable size instead of being shrunk to a sliver first.
- Usugami OCR reads pages photographed upside down or sideways the right way up, and keeps lines
  in order on slanted photos and in columns.
- At large font sizes and in long translations, titles, buttons, choices and labels shrink, wrap or
  move to the next line instead of being cut off.
- The open-source notices no longer say they apply to Usugami 1.2.0.

### Fixed

- **Split PDF**: each part now holds only its own pages. A part cut from pages with links,
  comments or form fields could carry the rest of the PDF hidden inside it (other pages' text,
  pictures and form values) and be as big as the original. Splitting into many parts also no
  longer gets slower with every part.
- **Delete pages, Reorganize PDF and Merge PDF**: pictures and tags (alternate text) of the pages
  you remove no longer stay hidden in the file when pages share them, and every page keeps its page
  label (such as "iv" or "245") instead of the labels shifting.
- **Split PDF** messages say what to type for comma-separated custom ranges and backwards ranges
  (8-3); tapping a preview no longer re-sorts the pages typed; Fixed chunks shows an example and
  opens the number keyboard.
- **Merge PDF** says a second PDF is needed when only one is added, follows the file order in page
  mode, and no longer asks to discard changes when nothing changed.
- **Compress PDF** now shrinks very large JPEG images (600-dpi scans, 50-megapixel photos) instead
  of saying the PDF is already compact, uses less memory for the others, and keeps the original
  when it would save less than 1% (no more "0% smaller").
- **Password-protected PDFs** show their pages in Split's picker, Merge's page mode, Reorganize and
  the PDF's card, instead of a placeholder icon.
- PDFs with a few bytes before their start (a byte order mark or a blank line, as some websites
  send) now open.
- **Redact PDF** is more thorough: a page without boxes that still holds, out of sight, part of what
  a box hides now becomes a picture too; a picture another page shows cropped no longer keeps what a
  box hides; attached files, a digital signature's signer details and the names of links to
  redacted pages are removed. Find text also searches comments, and finds D’Souza for D'Souza,
  Straße for Strasse, Wałęsa for Walesa and numbers written with special hyphens or minus signs.
  Form values Usugami couldn't draw are shown and found instead of looking empty.
- **Flatten PDF** no longer blanks a filled-in field it can't draw (such as ₹ or Hindi in a form
  made for English): the field keeps its look or stays fillable, and Usugami tells you. The tools'
  previews show such fields as they really look.
- **Edit PDF and Sign PDF**: what you add over a form field, comment or stamp now covers it, as the
  preview shows. WebP photos are compressed like other photos (often several times smaller), Ultra
  HDR photos no longer carry their hidden HDR data into the PDF, tapping an addition no longer
  clears Redo, a pen stroke drawn as the page loads is no longer lost, and quick presses of an arrow
  button each move one step.
- **Word to PDF**: letterheads, logos and watermarks in headers and footers no longer push the text
  off the page; rotated, flipped, grouped and hidden pictures and text boxes come out as in Word;
  page numbers follow their format (i, ii, A, B) and odd/even-page sections; Greek letters, maths
  symbols and check boxes from the Symbol and Wingdings fonts show as themselves; lists linked to a
  list style keep their numbers; automatic text color turns white on dark shading; right-to-left
  paragraphs, lists and tables are mirrored; phonetic guides keep their base text; and a document
  whose whole body is kept in another format now says so instead of giving a blank PDF.
- **PowerPoint to PDF**: elbow and curved connectors are drawn as lines with arrowheads; ink,
  equations, 3-D models, Slide Zooms and embedded objects show as PowerPoint's own pictures of them;
  slide numbers count hidden slides; dark backgrounds and layouts keep their colors; flipped groups
  are mirrored; empty placeholders are left out; table borders follow the table style; right-to-left
  paragraphs are aligned from the right; Symbol and Wingdings characters, link colors and text
  anchored at the bottom or middle of a box come out as in PowerPoint.
- **EPUB to PDF**: a picture, line break or rule hidden by a book's style sheet no longer cuts the
  rest of its section out of the PDF; tables keep the space above them; inline pictures fit the
  line; very long paragraphs convert much faster; formulas no longer print their TeX source;
  bookmarks into tables and old-style anchors lead to the right page; fixed-layout pages stay on one
  page; and running out of storage gives an error instead of a PDF with missing pages.
- E-books, Word documents and presentations whose internal file names start with "/" now open on
  Android 14 and newer, and very deeply nested Word and PowerPoint files convert instead of
  crashing.
  Pictures fitted with Crop > Fit keep their shape, and fonts like Century Gothic and Monotype
  Corsiva get a similar font.
- **Images to PDF**: with Fit page size, long scrolling screenshots keep their width instead of
  becoming unreadable slivers, and images added while others are still being added go after them
  instead of in between.
- An unsaved result, even one with hundreds of PDFs, comes back after Android stops Usugami in the
  background, and going to the background with thousands of images or pages no longer crashes.
- Back, Start over and Create wait while PDFs are being saved, sharing images during a save no
  longer deletes the PDFs being saved, and images shared while you kept a tool's PDF show once you
  leave the tool.
- When the phone's storage is full, adding images, PDFs, documents or pictures says so instead of
  calling the file damaged, and phones without a file picker get a message instead of a crash.
- Screen readers hear when a page has been turned in Images to PDF and Merge PDF.
- **Fast and double taps** do each thing once. A double tap on Save as, Share, Open or a Pick or
  Add button opens one screen instead of two (whose second pick was lost); Save to Downloads tapped
  twice no longer saves a second copy; Reverse order, Edit PDF's text Done and Shape menu, and
  Reorganize's Reset act once; and a quick second tap on a turn button turns the page again
  instead of being lost.
- **Redact PDF**: tapping Delete box twice quickly no longer also deletes another box, which could
  be on another page and leave its area unredacted.
- Two pages tapped together in Delete pages and Split PDF are both marked; a page turned and then
  quickly moved or removed is moved or removed; and Add pages > Blank page asked twice no longer
  adds extra pages later.
- **Edit PDF and Sign PDF**: tapping an item only chooses it (a slightly moving finger no longer
  nudges it or clears Redo), Save shows it is working right away so edits made meanwhile can't be
  left out, and Clear on the signature pad also clears a stroke still being drawn.
- A ZIP file being saved is no longer cancelled (and deleted) by Back, Start over or images shared
  meanwhile, its progress shows over any screen, and a file chosen in Save as while another save
  runs gets its PDF instead of staying empty.
- Opening a tool again right after leaving it starts it fresh, a PDF picked after leaving its tool
  no longer lands in another tool, the same message no longer repeats for seconds, and choosing
  languages quickly applies your last choice.
- Text recognition: a very small or very thin image no longer leaves every PDF made with it
  without searchable text.
- **Redact PDF on Android 17**: redacted pages, and the Redact and Edit PDF previews, are drawn
  exactly as big as the page, so a box placed near the foot of a page no longer leaves a sliver of
  what it hides showing.

## [1.4.1] - 2026-11-02

### Changed

- **Dark theme** now uses neutral dark grays instead of reddish-brown ones, so it looks black
  rather than brown. The red accent is unchanged.

## [1.4.0] - 2026-11-01

### Added

- **Word to PDF** and **PowerPoint to PDF**, under Create PDF on Home. Usugami reads .docx documents
  and .pptx presentations itself, on your phone, with no upload and no extra library. Text stays
  searchable; styles and headings, lists, tables (split across pages, header rows repeated),
  pictures, headers and footers, page sizes and landscape pages, slide backgrounds, shapes, and
  the slide master's text styles carry over. Hidden slides are left out, and pictures are
  compressed. Fonts become the phone's own, and charts show as gray boxes with their title. Old
  .doc and .ppt files and password-protected ones are refused with a message saying what to do.
- **EPUB to PDF**, under Create PDF on Home. Usugami reads EPUB 2 and EPUB 3 e-books on your phone
  and lays them out on A5 pages (or A4), the cover first and each chapter on a new page. Headings,
  text styles, lists, quotes, simple tables and pictures carry over, with the basics of the book's
  style sheet (alignment, indents, spacing, font sizes, page breaks). The table of contents becomes
  the PDF's bookmarks, and the book's title, author and language go into the PDF. Fixed-layout
  books get one page per page of the book. Books with DRM, and files that aren't e-books, are
  refused with a message.
- PDFs made from Word, PowerPoint and EPUB files keep only the letters they use of the phone's
  fonts, so they are much smaller (a short sample book went from 490 KB to 121 KB) and look exactly
  the same. Fonts for scripts other than Latin, Greek and Cyrillic still go in whole.

- **Rotate PDF**: turn single pages, or all of them, left or right. Only the way each page is shown
  changes; nothing is re-encoded.
- **Add page numbers**: at the top or bottom, left, center or right, in three sizes, skipping the
  pages you choose (like a cover). Each page keeps its own number. Numbers sit at the bottom or top
  of the page as it is shown, also on pages turned sideways or cropped.
- **Add watermark**: text drawn large and diagonally across every page, in five colors and three
  opacities, with a preview of the first page. It is real text, drawn with the phone's own fonts,
  so accents and Hindi work too.
- **Sign PDF**: draw your signature with a finger, in black or blue ink, choose the page, then drag
  it into place on a preview and set its size (arrow buttons move it a step at a time). It goes on
  the page as a sharp picture with a transparent background, exactly where the preview showed it,
  also on turned or cropped pages. Usugami keeps the signature only while it is open, so you can
  sign another PDF without drawing it again. It is a picture of a handwritten signature, not a
  certified digital signature.

- **Reorganize PDF**: a PDF's pages in a grid, to move (with buttons or by dragging), turn and
  remove, and to add pages after the chosen one, from another PDF (password-protected ones too) or
  blank, the size of the page before. Undo takes back one change at a time. Bookmarks, links and
  form fields of the pages kept stay as they were.
- **Delete pages**: tap the pages to delete or type them like 2,5-7, and see how many will go. A PDF
  keeps at least one page.
- **Flatten PDF**: filled-in form fields, comments, highlights, drawings and stamps become part of
  the page, so nothing can be changed or filled in any more; links keep working. Fields that a form
  app left without an appearance are drawn first. A dynamic XFA form is removed, with a note, and
  its ordinary fields are flattened. A PDF with nothing to flatten is reported instead of saved again.

- **Edit PDF**, first under Edit and sign: add text, drawings, highlights, shapes (rectangles,
  filled or not, ellipses, lines and arrows) and pictures on top of any page. Each can be dragged,
  resized with its handles or a slider, moved with arrow buttons, recolored and deleted, and Undo
  and Redo go back and forth one change at a time. They land exactly where the preview shows them,
  also on pages turned sideways or cropped: text stays real, searchable text (Hindi included),
  drawings and shapes stay sharp vector lines, and photos are compressed; pages you don't change
  stay exactly as they were. A filled box only covers what's under it, and Usugami says so.

- **Search** at the top of Home: type to find a tool by its name, what it does or a word you might
  use for it, such as "combine", "shrink" or "scan" (in each of the app's languages; Hindi also
  takes common English words). Case and accents don't matter, and every word typed must match. The
  tools found show in one list, Back clears the search, and a screen reader says how many were
  found.
- **Redact PDF**, under **Optimize and protect** on Home. Draw boxes
  over what to hide, or let **Find text** box a word or phrase on every page (ignoring capitals and
  accents), then move, resize or delete boxes by dragging or with buttons. It is true removal: each
  page with a box is saved as a picture of itself at 200 dpi with the boxes painted black, so the
  hidden text and images are gone from the file, while pages without boxes stay as they were. The
  document's details and XMP metadata, bookmarks, accessibility tags, attachments, scripts, and the
  comments and form fields of redacted pages are removed too. Password-protected PDFs work, and the
  preview shows comments and filled-in form fields as other PDF viewers do.
- **Share or save as ZIP** on the result screen, when a tool makes several PDFs (Split PDF in parts,
  or one PDF per image): one ZIP file with exactly those PDFs, put in as they are, named after them
  (such as Report_split.zip). Share it, or save it anywhere with the system's Save screen. A big set
  shows its progress and can be cancelled.
- **Appearance** in Settings: **System default** (as before), **Light** or **Dark**, for every
  screen, the first-launch language screen included. On Android 12 and newer, Android keeps the
  choice for Usugami and applies it from the first frame.

### Changed

- A new app icon: three thin sheets of paper fanned out, deep purple on lavender, with a matching
  themed icon on Android 13 and newer.
- Home groups the tools in four sections, **Create PDF**, **Organize**, **Edit and sign** and
  **Optimize and protect**, with smaller cards and shorter descriptions, so more of them fit on the
  screen.
- Pages deleted or left out (in Delete pages, Reorganize PDF and Merge PDF's page mode) are really
  gone from the new PDF: their bookmarks and form fields are removed, and links to them lead
  nowhere, so none of their text, pictures or form values stays in the file.
- **Back to editing** from a PDF tool's result now returns to your choices as you left them (such as
  the pages typed, the watermark text or where a signature goes) instead of starting them afresh.
- Leaving a PDF tool, or removing its PDF, now asks first when that would throw away your changes
  (Edit PDF's additions, Redact PDF's boxes, or pages turned or moved). The "Choose another PDF"
  button is gone: the X on the PDF does the same.
- A tool's progress dialog only shows when it takes a while, instead of flashing by.

## [1.3.0] - 2026-10-31

### Added

- Usugami now comes in **French**, **Spanish** and **Hindi** as well as English. The first time you
  open it, you pick a language; you can change it any time in Settings (on Android 13 and newer,
  also in the phone's settings for Usugami). The license and privacy policy stay in English.
- Text recognition reads **French** and **Spanish** too, accents included. It starts on the app's
  language. In the standard edition, French and Spanish use the same download as English.
- A Settings page (the gear on Home) with the language, a link to the source code on GitHub, and
  About.

### Changed

- About is now in Settings.

## [1.2.0] - 2026-10-31

First public release, under a new name: PDFer is now **Usugami** (薄紙, Japanese for "thin paper").
It is open source (GPL-3.0-or-later) and comes in two editions.

**Had PDFer 1.0 or 1.1?** Those were private test builds with a different package name
(`com.nathan.pdfer`) and signing key, so Android treats 1.2.0 as a different app and can't update
them. Install 1.2.0, then uninstall the old "PDFer".

### Added

- Two editions with the same package name and signing key. Install one over the other to switch;
  your files and settings are kept.
  - **Usugami** (`Usugami.apk`, about 2.4 MB): text recognition (OCR) runs through Google Play
    services. The first time you use each language (English or Hindi), Play services downloads
    its text-recognition model, which needs an internet connection then.
  - **Usugami Offline** (`Usugami-offline.apk`, about 22 MB, ARM phones): the text-recognition models are
    built in. Works with no internet at all and without Google Play services.
- Text recognition shows its progress: the model download in the standard edition (with a
  percentage when known), creating the PDF, then reading the text page by page.
- If text recognition isn't available, for example without Google Play services or without
  internet for the model download, Usugami explains why and mentions Usugami Offline. If recognition
  fails after the PDF is made, you keep the PDF without searchable text.
- About screen with the license, the privacy policy and the open-source licenses, readable
  without internet.
- A notice when the result of splitting, merging or compressing a password-protected PDF is saved
  without a password.
- Short animations between screens and for cards, lists and collapsing sections.
- Compress tells you when a PDF was already compact and the original size was kept.
- Add several password-protected PDFs at once: Usugami asks for each password in turn and names
  the file it is asking about.
- Screen readers can move pages earlier or later in the editor and in Merge, without dragging.

### Changed

- New name, Usugami, because "PDFer" was already used by several other PDF apps.
- New package name `io.github.nath_goa.usugami` and a new release signing key. The certificate
  fingerprint is in the README and in every release.
- The standard APK went from about 52 MB to about 2.4 MB: text recognition moved to Google Play
  services, and unused PDFBox data files, BouncyCastle and library translations were removed.
- The invisible text layer of searchable PDFs uses one 18 KB font instead of two Noto fonts
  (0.8 MB).
- Temporary working files are kept in the app's cache and cleaned up automatically.
- Photo metadata is removed with an allow-list: only what is needed to display the image is kept,
  so every other kind of embedded metadata is removed too, not only EXIF/GPS, XMP, IPTC and
  comments.
- Google ML Kit's built-in usage-metrics uploader is disabled. (Usugami has no internet
  permission, so it could never upload them itself; now ML Kit doesn't store those metrics either.)
- Usugami no longer starts EmojiCompat, which asked Google Play services for an emoji font every
  time the app opened. Emoji are shown with the phone's own font.

### Fixed

- Hindi text recognition keeps English words, numbers and email addresses. In 1.1 the searchable
  text lost every Latin letter in Hindi mode.
- "Save as…" fully replaces an existing file. Before, overwriting a larger file could leave old
  bytes at the end and damage the PDF.
- Opening a PDF in Split, Merge or Compress crashed on Android 8 to 12.
- Compress handles more unusual images safely: images it can't decode, or that are too large for
  memory, are left unchanged instead of failing.
- Text recognition no longer fails the whole conversion when a recognized character has no glyph
  in the font.
- Split shows a clear message for an invalid chunk size, and page counts use "1 page" / "2 pages".
- Accessibility and layout fixes, including screen-reader labels and controls that were hidden
  behind the navigation bar or the keyboard. Buttons like "Recommended" are no longer cut off on
  small screens or with large text.
- The searchable text follows tilted lines, so selecting and searching text works on photos taken
  at an angle.
- A text-recognition download that makes no progress (for example without internet) stops after a
  minute with a clear message instead of waiting forever.
- A failed save no longer leaves a half-written file behind, and a PDF that can't be read no longer
  empties the file you chose to overwrite.
- Your images are kept when Android closes Usugami in the background, for example while you pick
  more photos.
- Wide-colour photos (Display P3, common on newer phones) keep their colours in the PDF.
- The password field uses a password keyboard, so the keyboard doesn't learn PDF passwords.

### Security

- Images shared to Usugami from other apps are checked, so a share can't make Usugami read its own
  private files.

## [1.1] - 2026-10-16

Private test build, named PDFer (package `com.nathan.pdfer`), not published.

### Added

- Home screen with four tools: Images to PDF, Split PDF, Merge PDF and Compress PDF.
- Split PDF: pick pages by tapping previews or typing numbers and ranges, enter separate ranges
  (`1-3;5;7-9`), split into fixed-size chunks or one file per page, and combine the selection
  into one PDF or save separate files.
- Merge PDF: add PDFs, move or sort them, or switch to page mode to reorder, rotate and remove
  individual pages.
- Compress PDF with Less, Recommended and Extreme levels. Selectable text, vector drawings and
  transparency are kept, unsupported images are left unchanged, and an unprotected PDF never gets
  bigger than the original.
- Password-protected PDFs can be opened with their password for split, merge and compress.
- Optional searchable PDF (OCR) when converting images, in English or Hindi, with the recognition
  models built into the app.

## [1.0] - 2026-10-14

Private test build, named PDFer (package `com.nathan.pdfer`), not published.

### Added

- JPG and PNG to PDF. Add images from Photos (the system photo picker), Files, or by sharing them
  to Usugami from another app.
- Live page previews. Long-press and drag to reorder; rotate, remove, sort by name or reverse.
- Page size Fit (same as image), A4, US Letter, US Legal, A3 or A5; orientation Auto, Portrait or
  Landscape; no margin, small or big margin.
- One PDF with every image, or one PDF per image.
- Always compressed: each image is reduced to the chosen resolution for the space it fills on the
  page (Less 200 dpi, Recommended 150 dpi, Extreme 100 dpi). If the original is smaller, it is
  kept.
- Phone photos come out the right way up (EXIF orientation), and EXIF/GPS metadata and "motion
  photo" video data are removed.
- Open, Share, Save to Downloads, or Save as… to any folder.
- No internet permission: nothing is uploaded.

[Unreleased]: https://github.com/Nath-Goa/usugami/compare/v4.4.0...HEAD
[4.4.0]: https://github.com/Nath-Goa/usugami/compare/v4.3.0...v4.4.0
[4.3.0]: https://github.com/Nath-Goa/usugami/compare/v4.2.0...v4.3.0
[4.2.0]: https://github.com/Nath-Goa/usugami/compare/v4.1.0...v4.2.0
[4.1.0]: https://github.com/Nath-Goa/usugami/compare/v4.0.3...v4.1.0
[4.0.3]: https://github.com/Nath-Goa/usugami/compare/v4.0.2...v4.0.3
[4.0.2]: https://github.com/Nath-Goa/usugami/compare/v4.0.1...v4.0.2
[4.0.1]: https://github.com/Nath-Goa/usugami/compare/v4.0.0...v4.0.1
[4.0.0]: https://github.com/Nath-Goa/usugami/compare/v3.0.1...v4.0.0
[3.0.1]: https://github.com/Nath-Goa/usugami/compare/v3.0.0...v3.0.1
[3.0.0]: https://github.com/Nath-Goa/usugami/compare/v2.0.1...v3.0.0
[2.0.1]: https://github.com/Nath-Goa/usugami/compare/v2.0.0...v2.0.1
[2.0.0]: https://github.com/Nath-Goa/usugami/compare/v1.6.5...v2.0.0
[1.6.5]: https://github.com/Nath-Goa/usugami/compare/v1.6.4...v1.6.5
[1.6.4]: https://github.com/Nath-Goa/usugami/compare/v1.6.3...v1.6.4
[1.6.3]: https://github.com/Nath-Goa/usugami/compare/v1.6.2...v1.6.3
[1.6.2]: https://github.com/Nath-Goa/usugami/compare/v1.6.1...v1.6.2
[1.6.1]: https://github.com/Nath-Goa/usugami/compare/v1.6.0...v1.6.1
[1.6.0]: https://github.com/Nath-Goa/usugami/compare/v1.5.3...v1.6.0
[1.5.3]: https://github.com/Nath-Goa/usugami/compare/v1.5.2...v1.5.3
[1.5.2]: https://github.com/Nath-Goa/usugami/compare/v1.5.1...v1.5.2
[1.5.1]: https://github.com/Nath-Goa/usugami/compare/v1.5.0...v1.5.1
[1.5.0]: https://github.com/Nath-Goa/usugami/compare/v1.4.1...v1.5.0
[1.4.1]: https://github.com/Nath-Goa/usugami/compare/v1.4.0...v1.4.1
[1.4.0]: https://github.com/Nath-Goa/usugami/compare/v1.3.0...v1.4.0
[1.3.0]: https://github.com/Nath-Goa/usugami/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/Nath-Goa/usugami/releases/tag/v1.2.0
