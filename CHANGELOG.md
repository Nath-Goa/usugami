# Changelog

All notable changes to Usugami are listed here. The format is based on
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html) from 1.2.0 on.

For releases before 4.2.0, see the [full notes in the 4.4.0 changelog](https://github.com/Nath-Goa/usugami/blob/v4.4.0/CHANGELOG.md).

## [Unreleased]

## [4.6.4] - 2027-01-02

### Fixed

- When the storage is too full to crop a page or keep a signature on the phone, Usugami says so.
  Before, it said only that it couldn't crop the page or keep the signature.

## [4.6.3] - 2027-01-02

### Fixed

- Usugami no longer takes a few words in a damaged file or a file's name for a full storage. It goes
  by the reason Android gives. Before, such a file could bring up the message that there isn't
  enough free storage. **Black and white** in Compress PDF and saving a PDF's text stopped at it,
  where they now leave the part they can't read as it is, or out, and go on with the rest.
- When the storage is too full even to make a folder to work in, more tools say that there isn't
  enough free storage. Before, they could say that the file couldn't be read.

## [4.6.2] - 2027-01-01

### Changed

- On Android 8.0 and 8.1, a PDF with Type 1 fonts, such as a paper made with LaTeX, opens in a
  little over half the time it took in 4.6.1, and a print of it starts without a wait. Usugami
  reads such a PDF once where it read it twice, and puts the rewritten fonts after the PDF as it
  is where it wrote the whole PDF again. A print uses the copy the pages are drawn from. On an
  Android 8.0 emulator, a paper of 12 MB opened in 1.4 s where 4.6.1 took 2.9 s, and one of
  1.2 MB in 0.6 s where it took 1.1 s. The copy Usugami keeps of such a PDF while it runs takes
  a little more room than the PDF itself, where it took a little less.

## [4.6.1] - 2027-01-01

### Fixed

- **Find ID numbers in Redact PDF** now lists an Aadhaar or mobile number that the end of a line
  cuts in two when a date, an amount or another number stands beside both halves, as in a table
  whose rows wrap. Before, it left such a number out. It starts unticked, so look through the list.
- On Android 8.0 and 8.1, PDFs with Type 1 fonts, such as papers made with LaTeX, show and print in
  their own letters. Before, another typeface took their place, letters and signs were missing and
  some pages looked empty, also in images and redacted pages made from them. Such a PDF takes a
  few seconds longer to open and print there, a very long one more. When the storage is
  almost full, it prints as before.
- A compression level chosen right before **Compress pictures** is switched off or on is kept, and
  so are two of Excel to PDF's switches tapped one right after the other. Before, the second tap
  could undo the first. A level tapped right before **Create PDF**, or an Excel to PDF option
  right before **Convert**, now goes into the PDF too.

## [4.6.0] - 2026-12-31

### Added

- **Find ID numbers in Redact PDF** lists the Aadhaar, PAN, GSTIN and Indian mobile numbers in the
  PDF's text, comments, links and form fields. You pick which ones get a box; those it is less sure
  of start unticked. It names pages with no text to search and pages with text it can't read. It
  can miss numbers, can't read scans or pictures and doesn't look for names, and says so each time.
  It needs no AI model, no download and no permission, and is in all three editions.

### Changed

- **Open previews a protected copy.** On Protect PDF's result, **Open** now asks for the password
  and shows the copy in Usugami's own preview, where **More** has **Open with another app**. Until
  now it only offered other apps. A wrong password can be tried again, and Back returns to the
  result as it was, saved or not. Usugami doesn't keep the password: it asks each time.

### Removed

- The About screen's **Tell us what's missing** and **Source code** rows, which Settings has, and
  **Save as PDF** in the reader's More menu. The **Save as PDF** button above the pages stays.

### Fixed

- On Android 8.0 and 8.1, the first Back after opening Usugami now leaves the app. Before, it only
  took the focus from Home's search field and seemed to do nothing.
- In Fill PDF form, a list that takes several choices keeps both ticks when two are tapped in quick
  succession. Before, the second tap could undo the first.

## [4.5.1] - 2026-12-29

### Added

- **Save to Downloads in the reader.** A PDF you open has a small button in the top bar that saves
  it, as it was opened, to your phone's Downloads folder under its own name and lists it in Recent
  files. A PDF with a password keeps its password. Tapping the button again doesn't make a second
  copy. The button isn't shown while Annotate's additions are unsaved (**Save PDF** saves those),
  for a Word, PowerPoint, Excel or EPUB file (use **Save as PDF**), or before Android 10.

## [4.5.0] - 2026-12-28

### Added

- **Protect PDF** saves a copy of a PDF that needs a password to open (AES-256), or a copy without
  its password. One password covers several PDFs at once.
- **Fill PDF form** fills in radio buttons, drop-down lists, including those you can type in, list
  boxes and check boxes with several choices. It tells you how many fields it can't fill in.
- **Sign PDF** can keep your signature on the phone for next time. It is off until you turn it on,
  and you can delete it in Settings.
- **Translate PDF** says on its screen that Google's translation library writes the text and the
  translation to the phone's system log. Until now only the README and the privacy policy did.

### Changed

- When a font in a redacted PDF still holds traces of the redacted pages, the warning stays on the
  result, above Share and Save, instead of showing in a message. One button redoes the redaction
  with every page saved as a picture, replaces the result and deletes the first one. Copies already
  saved or shared stay as they are.
- **Build tools updated; nothing changes in the apps.** Usugami is now built with Kotlin 2.5 (it was
  2.4).

### Fixed

- **Flatten PDF**, **Redact PDF** and previews could show a different radio button from the one
  chosen when a form's choices are numbers.
- In **Fill PDF form**, an answer drawn with a font from your phone keeps the field's border and
  background, and turns with a turned field.
- **Fill PDF form** no longer adds a square to check boxes that the form leaves empty when they
  are off.
- A password with characters no PDF password can have is now said to be wrong when you open a
  protected PDF. Before, some PDFs were put away instead.
- **Flatten PDF** and **Redact PDF** now draw a ticked check box or a chosen radio button that
  has no drawing of its own, in a form that asks viewers to draw its fields. Before, it came
  out empty.

## [4.4.1] - 2026-12-17

### Changed

- A large clean-up of the code: repeated parts are shared, unused ones are gone, and the files are
  sorted into folders by topic. No tool or option was removed.
- The README is shorter. Longer answers moved to [docs/FAQ.md](docs/FAQ.md).

### Fixed

- When storage is full, **PDF to images or text** no longer suggests a smaller size while saving
  text. Only pictures have that option.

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

Added PDF to EPUB and PDF to Word. Redact PDF can black out whole lines or save every page as a picture.
Removing pages leaves fewer traces in fonts.

## [4.0.3] - 2026-12-01

Usugami OCR came to Google Play as Usugami. The privacy policy explains Play reports.

## [4.0.2] - 2026-11-29

After Start over, the next scan goes through cropping and Filters again.

## [4.0.1] - 2026-11-28

The optional Usugami watermark now shows the name in purple alongside the app icon.

## [4.0.0] - 2026-11-28

Added Translate PDF to Usugami.apk, with language packs downloaded on request. Scan document takes all
the photos before cropping them.

## [3.0.1] - 2026-11-20

Added the trademark sign to the app name in About.

## [3.0.0] - 2026-11-19

Gave Usugami a new icon, colours and layout. The reader shows the range of pages in view.

## [2.0.1] - 2026-11-15

Settings → Donate now explains how to use GitHub Sponsors.

## [2.0.0] - 2026-11-14

Added a reader with search, copying and annotation, image and text export, page layout, document info,
grayscale, ID cards, printing and shortcuts. Added German, Brazilian Portuguese and Indonesian.

## [1.6.5] - 2026-11-11

Improved page detection at the edge of a photo and on pages with tables.

## [1.6.4] - 2026-11-10

Fixed right-to-left text in Excel, ZIP saving and watermark handling on signed PDFs.

## [1.6.3] - 2026-11-10

Fixed tilted scans, Excel number formats, Recent files and changes to signed PDFs.

## [1.6.2] - 2026-11-09

Word to PDF now includes footnotes and endnotes. Split files are named by page range and page numbers
scale with the page.

## [1.6.1] - 2026-11-09

Added HEIC, AVIF, WebP, BMP and GIF images, photo names based on the time taken and an optional Usugami
watermark.

## [1.6.0] - 2026-11-09

Added Scan document, more filters, Excel to PDF and Recent files.

## [1.5.3] - 2026-11-06

Fixed merged page labels, redaction of shared images, retries after a failed save and access to shared
files. F-Droid now shows release dates and notes.

## [1.5.2] - 2026-11-05

Opened Usugami’s own F-Droid repository. Fixed searches for addresses and right-to-left text in Redact
PDF.

## [1.5.1] - 2026-11-04

Lite got its own package and can sit alongside Usugami. Lite and OCR builds are reproducible.

## [1.5.0] - 2026-11-04

Added three editions, with Usugami OCR replacing Offline. Added camera scans, filters, batch processing
and sharing PDFs and documents to Usugami.

## [1.4.1] - 2026-11-02

Changed the dark theme to neutral greys.

## [1.4.0] - 2026-11-01

Added Word, PowerPoint and EPUB conversion, page editing, numbering, watermarks, signing, flattening,
redaction, ZIP export, tool search and a choice of themes.

## [1.3.0] - 2026-10-31

Added French, Spanish and Hindi screens, French and Spanish text recognition and Settings.

## [1.2.0] - 2026-10-31

Renamed PDFer to Usugami, changed the package and signing key, and offered two editions. Added
recognition progress and offline access to the licence and privacy policy.

## [1.1] - 2026-10-16

Added Home, splitting, merging, compression, password support and searchable PDFs in English and Hindi.

## [1.0] - 2026-10-14

Made PDFs from JPG and PNG images with page previews, reordering, rotation, compression, metadata
removal, saving and sharing.

[Unreleased]: https://github.com/Nath-Goa/usugami/compare/v4.6.4...HEAD
[4.6.4]: https://github.com/Nath-Goa/usugami/compare/v4.6.3...v4.6.4
[4.6.3]: https://github.com/Nath-Goa/usugami/compare/v4.6.2...v4.6.3
[4.6.2]: https://github.com/Nath-Goa/usugami/compare/v4.6.1...v4.6.2
[4.6.1]: https://github.com/Nath-Goa/usugami/compare/v4.6.0...v4.6.1
[4.6.0]: https://github.com/Nath-Goa/usugami/compare/v4.5.1...v4.6.0
[4.5.1]: https://github.com/Nath-Goa/usugami/compare/v4.5.0...v4.5.1
[4.5.0]: https://github.com/Nath-Goa/usugami/compare/v4.4.1...v4.5.0
[4.4.1]: https://github.com/Nath-Goa/usugami/compare/v4.4.0...v4.4.1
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
