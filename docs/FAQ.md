# Usugami FAQ

For installation, changing editions, stuck downloads, default apps and where to save a file,
start with [Questions and troubleshooting](../README.md#questions-and-troubleshooting).

- [Installation](#installation)
- [Scans](#scans)
- [Documents to PDF](#documents-to-pdf)
- [Forms and signatures](#forms-and-signatures)
- [Passwords](#passwords)
- [Redact PDF](#redact-pdf)
- [PDF to EPUB and Word](#pdf-to-epub-and-word)
- [Translate PDF](#translate-pdf)
- [Storage and Recent files](#storage-and-recent-files)

## Installation

### Will Android's new developer verification stop me installing Usugami?

Not as of December 2026. On certified phones running Android 8 or newer,
[Android checks](https://developer.android.com/developer-verification) that a verified developer
registered the app's package name and signing key. This applies only to installs from some stores
in Brazil, Indonesia, Singapore and Thailand. GitHub APKs, F-Droid and Obtainium are outside
those checks. You can still install Usugami from Google Play.

[Google plans to extend the checks](https://developer.android.com/blog/posts/android-developer-verification-2027)
to all countries and installation methods over several months starting in January 2027.
If the check ever blocks a Usugami APK, you can allow apps from unverified developers in
**Developer options** (a one-time setup with a 24-hour wait) or install it from a computer with adb.

## Scans

### How do I get clearer text?

Take a sharp, evenly lit photo straight on. Keep the whole page in the frame. Check the four
corners before going to Filters. You can crop a page again from the original. **Same filter for
all pages** gives the whole scan the selected page's look. Turning it off doesn't bring back
the old looks. When you reopen a page, **Apply to all pages** changes the other pages in
Images to PDF as well. Each keeps its own turn.

For a searchable copy, choose the [language of the print](../README.md#how-usugami-ocr-reads-text).
Hindi also handles mixed Hindi and English. A darker filter can make paper easier to read on
screen, but recognition uses the colour image. Check the words it found, especially small type,
handwriting, blurred print, tables and maths.

### How does the built-in reader handle a sideways page?

In Usugami OCR, one PP-OCRv5 model finds lines. A Latin or Devanagari model reads them.
It can read columns one after another and turn sideways or upside-down writing upright.
A page can take a few seconds, longer on older phones. You can cancel. Results can differ
from those of Google Play services in the main edition.

### Can I go back in the middle of a scan?

During a crop, Back returns to the previous page with its corners. From the first camera
photo it returns to Photos. **Discard photo** skips one shot. For uploaded images, Back from
the first crop or **Stop cropping** leaves the remaining images whole and goes to Filters.
Back from Filters returns to the last crop.

**Start over** after a scan keeps you in scanning mode until you leave Images to PDF for Home.

If Android stops Usugami during a scan, you pick up where you left off with your photos,
crop corners, selected page and filters. If images were still being added, add any missing ones again.
If Android cleared the original, add it again for full resolution or turn compression back on.

## Documents to PDF

### Why do line breaks and pictures look different?

Usugami lays out the document using the phone's fonts. It embeds the letters it uses.
Lines can wrap differently. In scripts with joined letters, including Hindi, text can look
right on the page but come out jumbled when copied.

With compression off, pictures can take much more space. A strip-based TIFF can supply
its first picture if it's 8-bit gray or RGB with raw, LZW, Deflate or PackBits data, or a
single-strip fax image. Other TIFF layouts can be missing. HEIC and AVIF depend on the phone.

### What changes in Word and PowerPoint?

Word tables can continue across pages with the heading row repeated. Footnotes can carry
over to the next page. Endnotes follow the document or its sections. Several text columns
become one and text doesn't wrap around floating pictures.

PowerPoint skips hidden slides and can shrink text to fit its box. Charts and Word SmartArt
can appear as gray boxes with the title. Shadows, 3-D effects, videos, comments and speaker
notes are left out. Check the result before sending it.

### Why are numbers, charts or sheets missing in Excel?

- Check the print area and hidden sheets, rows and columns. Empty pages are skipped.
  Each visible sheet with printable content starts a new page. Numbering continues across sheets.
- Recalculate formulas in your spreadsheet app and save before converting. If there's no
  saved value, the formula itself can appear, for example `=A2*2`. Widen a narrow column if
  a number shows as `####`.
- **Fit columns to page width** starts on and can shrink a sheet to half size. A sheet's own
  fit settings take precedence. Check title rows and columns, page breaks, margins and scale.
  The default paper for a sheet without one is US Letter. **Gridlines** starts off, but a
  sheet set to print gridlines still gets them.
- Patterned and gradient fills become solid. Accounting symbols sit beside the number.
  Right-to-left sheets keep their positions. Charts, shapes, text boxes, comments, table
  styles, sparklines, header pictures and conditional formatting are left out. Values hidden
  by data bars stay hidden.
- If the workbook would need more than 5,000 pages, set a smaller print area.

### What happens to an illustrated EPUB?

Chapters start on fresh pages. Usugami keeps headings, lists, quotes, simple tables, pictures,
basic text styles, indentation, alignment, spacing and page breaks. The title and author go into
the PDF. Footnotes stay where the book puts them.

Fixed-layout books get one PDF page per book page where possible. A single picture fills the
page. Other content is laid out in order and shrunk to fit, so a caption placed over a picture
can end up below it. The phone supplies the fonts. Colours, backgrounds, borders, floating layouts
and columns are lost. Links become plain text. An SVG may leave only its description.

Usugami can't remove DRM. Kindle .mobi and .azw files aren't EPUB books.

## Forms and signatures

### Why can't I type in a form?

Look for a dot on a page in **Fill PDF form**. If there are none, the PDF may be a scan or a
flat page. Use **Read and annotate** to put text on top. If the field accepts a letter its own
font lacks, Usugami draws the answer with a font from your phone and keeps the value in the
field.

Usugami fills in text fields, check boxes, radio buttons, drop-down lists and list boxes. In a
drop-down list that lets you type, you can give an answer that isn't in the list. It can't fill
in read-only fields, password fields, digital signatures or buttons that do something, such as
adding a photo. The tool tells you how many fields it can't fill in.

Usugami doesn't check whether a form marks a field as required. You can leave it empty and save
the copy.

Usugami doesn't run a form's scripts. What you type isn't checked or formatted by the form, and
totals the form works out by itself don't change, so check them before you send the form.

A list box shows only the rows that fit. If you pick several, some may be out of sight on the
page, though the saved copy keeps them all until you flatten it.

### What does Flatten PDF do with XFA?

Some forms carry both ordinary fields and a dynamic Adobe XFA form. Usugami can't read the
XFA part. Flatten PDF removes it, flattens the ordinary fields and comments and tells you.
For an XFA-only form it makes no file. Check the visible answers against the original.

### What happens to a digital signature?

Keep the signed original. If you edit fields, flatten the PDF, change document info, add or
remove a password or redact it, the certificate signature won't be valid in the copy. Redaction
also removes signer details.
A signature drawn with Sign PDF doesn't provide certificate verification.

### Can Usugami remember my signature?

Yes, if you turn on **Keep my signature on this phone** in Sign PDF. It stays in Usugami's private
storage and isn't backed up, so it won't move to a new phone. Anyone who can open Usugami on your
phone can use it. Turn the switch off to delete it, or use **Delete saved signature** in Settings.

The optional **Usugami watermark** on a signed PDF goes after the signed part. A verifier
can show the mark as a later change. Certification that allows only comments or form filling
may show as broken. If the certificate allows no changes at all, Usugami skips the mark and
tells you. Turning the switch off restores the signed bytes of that result. Save again if
you want a copy without the mark.

The logo and name are drawn as shapes. They don't appear in searches, copied text or screen
reader output. **Add watermark** is separate and writes the words you choose as text.

## Passwords

### What kind of protection does Protect PDF add?

The copy is encrypted with AES-256, the kind defined by PDF 2.0, and a PDF reader asks for the
password before it shows the pages. In tests, files made on a computer with the desktop version of
Usugami's PDF library opened with their password in qpdf and pdf.js, and not with a wrong one or
none.
Very old readers may not be able to open such a file at all. Try it in the app the other person
will use.

### What does the password do, and what doesn't it do?

It is needed to open the file. Anyone who has it can do everything with the PDF: read, copy, print
and change it, and save a copy without the password. Send the password separately from the file.

Usugami sets no separate “permissions” password and no limits on printing or copying. Readers
don't have to obey such limits, so Usugami doesn't offer them.

### I forgot the password of a PDF I protected

Usugami doesn't keep it. Neither Usugami nor anyone else can recover or reset it for you. Use the
original file, which Protect PDF left as it was.

### Is any password good enough?

No. The protection is only as strong as the password. A program can try very many passwords, so a
short or common one can be guessed. A long one that you don't use anywhere else is harder to guess.
Usugami sets no minimum length.

### Why was my password refused?

Protect PDF takes only passwords that PDF readers should all read the same way, so that you aren't
locked out of your own copy. It refuses:

- More than 127 bytes in UTF-8. That is 127 plain Latin letters or digits, 63 Arabic or Hebrew
  letters, 42 Hindi letters and signs, or 31 emoji.
- Characters that readers can treat differently. These include tabs, invisible characters such as
  the joiners used in some Hindi and Persian text, spaces other than the ordinary one, ligatures
  and full-width letters, an accent typed as a separate character where one accented letter exists,
  some emoji that carry an invisible style mark, and characters your Android version doesn't know.
- Mixed writing directions. A password with Arabic or Hebrew letters must begin and end with one,
  and can't have left-to-right letters such as Latin or Hindi ones.

Ordinary letters and accented letters, Hindi, Arabic, Hebrew, emoji and ordinary spaces can
otherwise be used.

### How do I remove a password?

Open **Protect PDF**, choose **Remove password** and add the PDF. Usugami first asks for its
current password, then saves a copy that opens without one. The protected original stays as it was.

### What can someone see without the password?

The file's name and size, and that it is a PDF that needs a password. Someone with PDF tools may
also see the number of pages, how the file is put together and names such as those of fonts. The
text, pictures, document details such as the title and author, metadata and attachments are
encrypted.

### What happens to the original file?

Protect PDF never changes it. It stays without the new password wherever you kept it, and so does
any other copy. Delete or move those yourself if they shouldn't be read.

### Can I preview or print the protected copy?

You can preview it. Tap **Open** on the result screen and enter the password you just set. Usugami
then shows the pages in its own preview. A wrong password says so, and you can try again. **Back**
returns to the result, which is still there to save or share. In the preview, **More** has **Open
with another app**. It hands over the protected copy, so the other app asks for the password too.

Usugami asks each time, because it doesn't keep the password. What you type stays in memory until
the pages show or you cancel. It isn't saved or written to a log. The preview is drawn from a
working copy without the password in Usugami's private cache. Usugami deletes that copy when you
close the preview or, if Usugami was stopped first, the next time it starts.

The result screen can't print the copy, and the Usugami watermark switch isn't shown. Recent files
doesn't offer **Print** for it either. To print it from Usugami, save it, open the saved copy from
Home, enter the password and print from the reader.

## Redact PDF

### What should I check before sharing?

1. Look through the original for the same information elsewhere, including margins, comments,
   form values and pictures. A crop or a shape in Annotate leaves the content underneath.
2. Use **Find text** and check its boxes on every page. Add boxes by hand on scans, around
   missed words and wherever strokes stick out. In scripts such as Nastaliq, Khmer and Tibetan,
   letters can reach above or below the height the font reports.
3. Check the size of each box. A tight box can give away the length of a name. **Black out
   the whole line** covers other words on that line too. A box across both directions of
   writing can extend both ways. Where direction is unknown, the box extends left to right.
   Draw a taller box yourself for a column in a scan.
4. If the remaining pages or fonts could give something away, start from the original and
   turn on **Save every page as a picture**. Even then, anything visible outside the boxes
   can still be read.
5. Open the saved copy and inspect every page and the filename. Share only that copy.
   The original and any other copies are still wherever you kept them.

### Why didn't Find text box every word?

It searches the PDF's own text. It can follow a phrase over a line break, match Arabic and
Hebrew without vowel marks and find Chinese, Japanese and Korean down the page. It can miss
widely spaced letters, words crossing page boundaries or text that doesn't copy correctly,
including some joined scripts. A notice lists pages with text it couldn't read. A photo
with no text layer needs boxes drawn by hand.

Find text also checks comments and their authors, link addresses, button scripts and field
values, including hidden fields and barcodes. A small box at a corner of a highlight or on a
page with a hidden match can be enough to make that page a picture. Check the visible content
as well. A small box on a comment doesn't cover every word on the page.

### What does Find ID numbers look for?

| Number | Shape | Starts ticked when |
| --- | --- | --- |
| Aadhaar | 12 digits, the first 2 to 9 | Its check digit fits, and it is in groups of four or beside a word such as "Aadhaar" |
| PAN | 5 letters, 4 digits, 1 letter | It is in capitals or beside the word "PAN" |
| GSTIN | State code, PAN, 3 more characters | Its state code and check character fit |
| Indian mobile number | 10 digits, the first 6 to 9 | It has +91 or 0091, or is beside a word such as "mobile" |

Other numbers it lists are under **Might be**, unticked. Some that fit the table start there too,
such as an Aadhaar or mobile number with letters touching it or after another country's code, one
that shares digits with another likely reading, and some that run over the end of a line. So does an
Aadhaar number with four more digits beside it, unless a word such as "Aadhaar" names it and the
sixteen don't pass the check of a card number or Virtual ID: twelve digits of a card number can be
listed there. Labels are recognised in English and Hindi. Chance can pass for a number: about 8 in
100 random 12-digit numbers pass for an Aadhaar number, and are ticked if written in groups of four,
and 40 in 100 random 10-digit ones look like mobile numbers. Look before you tap **Add boxes**.

Not everything close to these shapes is listed. An Aadhaar number whose check digit fails is listed
only after a word such as "Aadhaar". A PAN is listed only with one of a few letters in fourth place
and digits other than 0000, and one found only inside a GSTIN isn't listed by itself. A PAN or GSTIN
with letters or digits touching it isn't listed, nor are digits that run on into a longer number.
Some unusual groupings of a mobile number need +91 or a word such as "mobile" unless a line ends
inside it, and a number written with dots between its groups, or in pairs, isn't listed. Where a
form has a box for each digit and two such fields, or a lone digit and a field, stand side by side
on a line, their digits can run together and the number is missed. An Aadhaar or mobile number that
the end of a line cuts in two can be missed where plain figures, such as other groups of four or
five digits, stand beside one or both halves. A number with a misprinted digit can be missed. A
number on the list is boxed on every page whose text has it, also where letters touch it or where
its digits are listed as part of another number. Ticking a PAN also boxes a GSTIN made from it, even
if that GSTIN is unticked.

It doesn't look for names, addresses, dates of birth, landlines, Aadhaar Virtual IDs, card numbers,
passports or bank accounts, but digits from one of these can look like a number it does look for. A
landline written like a mobile number is listed as one.

It can't read scans, pictures or QR codes, and the QR code on an Aadhaar card holds personal
details: draw a box over it. It names pages with no text to search and pages with text it couldn't
read, but not a picture on a page that has text. Where a scan carries invisible text to make it
searchable, the box covers the whole line, because that text lies only roughly over the picture. A
scan whose text is merely hidden under the picture gets a box over the number's own letters, so
check that it covers the number you see.

### What stays in the saved PDF?

On pages with boxes, the black areas are part of the picture. The page is normally rendered
at 200 dpi. Visible comments and fields become pixels. The rest of the page can still be read
by eye, but text selection, search, reading aloud and links on that page stop working.

A page without boxes usually keeps its text, links, fields and button scripts. Usugami can
turn it into a picture too when it shares hidden content with a boxed page. Examples include
two crops of the same scan, a hidden copy of a field and scans sharing a JBIG2 symbol table.
A link to a redacted page jumps to the page as a whole.

Usugami removes document details and XMP metadata, bookmarks, accessibility tags, article
threads, attachments, automatic scripts, private application data and resources used only on
redacted pages. It empties a form field that no page shows, but its name and type can stay.
It replaces layer and destination names, strips words from page labels and gives the file a
new ID. Check pages you keep for other copies of private details, including field values,
comments and links.

### Why is there a warning about fonts?

A PDF can share one font across many pages. Its list of glyphs (letter shapes), their numbers,
their sizes and the text copied for each one can reveal letters from a removed passage.
Some programs, including LibreOffice and cairo, number letters in order of first use.

Usugami removes unused letters and renumbers fonts it can safely rewrite. It leaves a font
alone when rewriting it might change the remaining pages. Older fonts, fonts used in forms,
joined scripts and some emoji can cause this. A letter can also copy out as several characters
that were first used together on a redacted page. Renumbering alone can't fix that.

LibreOffice can split a font into sets of 255 letters. Which letters went into each set can
depend on a page you've redacted. Usugami warns about cases it recognises. If you redact the
saved copy again, the warning may not reappear even if the split still gives clues.
Other programs' subset boundaries, a font's name or the presence of an empty font
can still give something away. Saving every page as a picture removes the text and font data
used to draw those pages at the cost of a larger, image-only PDF.

The warning stays on the result, above Share and Save. **Redo with "Save every page as a
picture"** redacts the original again with the same boxes, replaces the result and deletes the
first one from Usugami's storage. It can't change a copy you've already saved or shared, so
delete those yourself. Such a copy leaves Recent files, but the file stays where you put it.

## PDF to EPUB and Word

### Why does the document look different?

Usugami infers the reading order and structure from positions on the page. It reads columns
in turn and sets vertical Chinese or Japanese horizontally. It detects up to three heading
levels by size and joins a paragraph across a page break only when it's clear the lines belong
together. Lists keep their markers. Bold, italic and raised text can carry over.

[PDF to EPUB](../README.md#pdf-to-epub) starts chapters at top headings or bookmarks. It
includes an EPUB 2 contents list for older readers. [PDF to Word](../README.md#pdf-to-word)
uses Heading 1 to 3 and Times New Roman, Arial or Courier New. Margins start at 2.54 cm and
shrink for small pages. Word's page limit is 22 inches in either direction. Pictures fit the
text width. Only a whole page saved as a picture gets a page to itself.

### What should I compare with the PDF?

- Check tables, especially those with uneven rows. Where cells don't line up, each row can
  become a paragraph. Word also does this above 63 columns. Its tables have equal columns
  and thin borders.
- From four pages on, repeated headers, footers and page numbers can be dropped. Check that
  a sequence like “Question 1”, “Question 2” hasn't been mistaken for a running header.
- Flatten first if you need the visible contents of form fields and comments. They're
  otherwise omitted from extracted text. A page included as a picture shows what was visible.
- Check drawings and charts. Labels can remain after the drawing disappears. Tilted text,
  blank pages, stencil masks, tiny pictures under 8 points a side, near-full-page backgrounds
  behind text and a logo in the same spot on at least half the pages can disappear without a note.
- Web, email and phone links follow the words under the link box. A misplaced box can split a
  word. Internal jumps, scripts, files, hidden links, links on pictures or recognised scans
  and boxes covering more than half a page don't become working links.
- Check the notes for missing pictures and skipped pages. A scan can give rough paragraphs
  and tables. If recognition fails to start, turn off **Read pages without text** and try
  again to keep scan pages as pictures.

## Translate PDF

### What should I check in a translation?

[Translate PDF](../README.md#translate-pdf) uses machine translation. Compare important passages
with the original even if there are no warnings. A sentence can stay untranslated. In one test,
“six heures trente” (half past six) became “six minutes”.

Check names, dates, amounts, phone numbers, references, addresses and short labels. A lone year
can gain spaces. If the translator changes a code or address, Usugami can retry with it held
back and put it back afterwards. This can change nearby words or fail to preserve the item.
Check codes joined to words and web addresses in other scripts especially carefully.

### Why was some text left alone?

The result uses a picture of each page, normally at 150 dpi. The title and bookmarks are
translated too. Names, codes, dates and addresses on their own can stay in the picture.
Text that comes back unchanged can't be selected there. Links, fields and comments lose their
interactive behaviour. Visible answers can be translated with the rest of the page.

Text turned more than about ten degrees, vertical writing and upside-down text can stay as
they were. A stamp overlapping a translated line can be partly painted out. If the PDF has
text to translate alongside scans, Usugami leaves scans it can't read as they are and lists
them in the notes. Check the notes for missing fonts and untranslated passages too.

### Why are the spacing and colours different?

Usugami uses the phone's sans-serif font. It can keep bold text but loses italics, justification
and first-line indents. Longer passages may shrink to fit and shorter ones leave gaps.
Light gray text with too little contrast can turn black. A patch over a photo or gradient can
leave streaks. Check long labels in forms and short lines in narrow columns.

Arabic, Hebrew, Persian and Urdu paragraphs read right to left. The columns don't swap places.
A contents page can lose the alignment of its page numbers. Raised footnote numbers can land
over a word, and a clause number can stay where it was while the words beside it shrink.

Scans add a recognition step. Check for missed letters, misread numbers, uneven type sizes
and lost bold text. A tilted photo can leave smears or lose part of a line beside the writing.
Translate PDF's screen says that Google's library writes the text to the phone's system log.
See [Privacy](../README.md#privacy) before sharing a phone bug report after a translation.

## Storage and Recent files

### How much space should I leave free?

The [release page](https://github.com/Nath-Goa/usugami/releases/latest) gives the current APK
sizes. The installed app can take more space when Android unpacks it. The reader needs room
for a private copy of a file and another copy when you share it or open it elsewhere.
For a large scan going into EPUB or Word, allow about the scan's size plus 256 MB beyond
the working copy. If space runs short, try fewer pages or smaller exported images.

Android can clear temporary copies to free space. Save results you want before clearing
**Settings → Apps → Usugami → Storage → Clear cache**. Restart an interrupted conversion.
Remove translation packs from **Language packs** in the main edition. Google Play services
manages its own recognition models.

### Why is a file missing from Recent files?

Only saved results appear there, and PDFs you saved to Downloads from the reader. Deleting a
file elsewhere removes it from the list.
A file renamed in Downloads shows its new name. If Android stopped an import or share before
it finished, pick the missing files again or share them again.

The list stays on your phone. Usugami keeps read access to listed files and to a folder you
picked while one of its files is listed. Removing the last such entry releases that access.
Usugami can still read files it saved to Downloads.

<a id="why-did-usugami-ask-for-a-rating-after-i-saved-or-shared"></a>

### When does Usugami ask for a rating?

It can ask once per run after you save a result or open its share screen, even if you don't
choose an app. The Play copy opens Google Play. The others open the GitHub repository.
Usugami checks locally which app installed it.
**Not now** leaves the question for another run. **Don't ask again** or opening the page
ends the requests.
