package io.github.nath_goa.usugami.data.redact

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.icu.lang.UCharacter
import android.os.ParcelFileDescriptor
import android.text.Html
import androidx.core.graphics.createBitmap
import com.tom_roush.pdfbox.contentstream.operator.MissingOperandException
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.OperatorName
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDSimpleFont
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.util.Vector
import io.github.nath_goa.usugami.core.image.RasterEncoder
import io.github.nath_goa.usugami.core.page.Areas
import io.github.nath_goa.usugami.core.page.ContentTokens
import io.github.nath_goa.usugami.core.page.GlyphBox
import io.github.nath_goa.usugami.core.page.IdKind
import io.github.nath_goa.usugami.core.page.IdNumbers
import io.github.nath_goa.usugami.core.page.PageFrame
import io.github.nath_goa.usugami.core.page.PageLines
import io.github.nath_goa.usugami.core.page.PageText
import io.github.nath_goa.usugami.core.page.RedactBox
import io.github.nath_goa.usugami.core.page.Redaction
import io.github.nath_goa.usugami.data.files.readAtMost
import io.github.nath_goa.usugami.data.image.PageLooks
import io.github.nath_goa.usugami.data.read.Carry
import io.github.nath_goa.usugami.data.read.DiscardWriter
import io.github.nath_goa.usugami.data.read.carriesOn
import io.github.nath_goa.usugami.data.tools.DocumentInfo
import io.github.nath_goa.usugami.data.tools.FieldValues
import io.github.nath_goa.usugami.data.tools.Flattening
import io.github.nath_goa.usugami.data.tools.IdFind
import io.github.nath_goa.usugami.data.tools.IdSearch
import io.github.nath_goa.usugami.data.tools.PageAnnotations
import io.github.nath_goa.usugami.data.tools.PageRendering
import io.github.nath_goa.usugami.data.tools.TextSearch
import io.github.nath_goa.usugami.data.tools.identitySet
import io.github.nath_goa.usugami.data.tools.resolve
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.text.Bidi
import java.util.BitSet
import java.util.IdentityHashMap
import java.util.TreeSet
import kotlin.math.IEEErem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Redact PDF: true removal, not a black box on top.
 *
 * Each page with a box is drawn as a picture, the boxes are painted solid black into the picture,
 * and the page's content is replaced by that picture at the same size: the text, images and
 * drawings under the boxes are no longer in the file at all. Pages without boxes stay as they are,
 * but for the fonts they share with those pages, which forget the letters only those pages showed
 * (see FontCleanup). Then whatever else could still hold the hidden content goes (see [removeLeaks]).
 *
 * Android's renderer leaves annotations out, so Usugami draws and searches a copy of the PDF in
 * which each visible annotation (comments, stamps, filled-in form fields) is part of its page
 * ([drawAnnotationsIntoPages]). The preview and the saved pictures both come from that copy, so
 * what the boxes cover on the screen is exactly what is blacked out.
 */
internal object Redactor {
    /** JPEG quality for pages that are mostly photographs. */
    private const val JPEG_QUALITY = 90

    /**
     * Pages are kept lossless (PNG-style) unless that takes more than this many times the space of
     * a JPEG: text and line art then stay perfectly crisp, while scans and photos use JPEG.
     */
    private const val LOSSLESS_ALLOWANCE = 1.5

    /** How far, in points, something may reach past the edge of a page and still count as shown on it. */
    private const val SLACK = 1f

    /** A glyph whose line rises or falls more than this for each point it runs (about 10 degrees) isn't level (see [GlyphBox.level]). */
    private const val LEVEL_SLOPE = 0.18f

    /** A line within this of level, or of a quarter turn from it, is read as text extraction reads it (see Finder.levelled): a quarter of a degree, in radians. */
    private const val LEVEL_TOLERANCE = PI / 720

    /** A glyph turned up to this from the one before it on its line (20 degrees, in radians) carries on that line, as round a seal (see Finder.levelled). */
    private const val CURVE_STEP = PI / 9

    /** Annotation flags (/F): hidden, and not shown on the screen (though perhaps printed). */
    private const val HIDDEN = 1 shl 1
    private const val NO_VIEW = 1 shl 5

    /** How much of a value or a script kept as a stream Find text reads. */
    private const val MAX_TEXT_STREAM = 256 * 1024

    /** How much of a pattern's cell or a soft mask's group is looked through for text, and how deep the forms in it are followed. */
    private const val MAX_TEXT_SCAN = 4 * 1024 * 1024
    private const val MAX_NESTED_TEXT = 16
    private val TEXT_SHOWING = setOf("Tj", "TJ", "'", "\"")

    /** A Launch action's parameters for Windows, and the keys of a file specification that name its file. */
    private val WIN = COSName.getPDFName("Win")
    private val GO_TO = COSName.getPDFName("GoTo")
    private val FILE_NAMES = listOf(COSName.F, COSName.UF, COSName.DOS, COSName.MAC, COSName.UNIX)

    /** The kinds of comment that mark what the page itself shows: text, or a place drawn around. */
    private val MARKUP = listOf("Highlight", "Underline", "StrikeOut", "Squiggly", "Ink", "Square", "Circle", "Polygon", "PolyLine", "Line", "Caret")
        .map(COSName::getPDFName).toSet()

    /**
     * Draws each visible annotation's appearance into its page, then removes the annotations, as a
     * PDF viewer shows them. Returns whether any was drawn.
     */
    fun drawAnnotationsIntoPages(doc: PDDocument, check: () -> Unit): Boolean {
        // As Flatten does: fields whose values viewers draw themselves (NeedAppearances) are drawn
        // first. Those PDFBox can't draw are drawn by Android instead, so they don't look empty.
        val undrawn = doc.documentCatalog.getAcroForm(null)?.let { form -> Flattening.redrawFields(doc, form, PageAnnotations.fieldsOf(form), check) }.orEmpty()
        val values = FieldValues.drawn(doc, undrawn, check)
        var any = false
        for (page in doc.pages) {
            check()
            // Entry by entry: an entry of the page's list that isn't an annotation costs the page none of its comments and fields.
            val annotations = PageAnnotations.of(page)
            if (annotations.isEmpty()) continue
            // Links show nothing of their own: a PDF with only links needs no view drawn.
            val shown = annotations.filter { !it.isHidden && !it.isNoView && it !is PDAnnotationPopup && it !is PDAnnotationLink }
            if (shown.isNotEmpty()) {
                any = true
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { content ->
                    for (annotation in shown) {
                        // A field's value Android draws, as viewers would: the field has no look of
                        // its own, or only one its form says is out of date.
                        val value = values[annotation.cosObject]
                        if (value != null) {
                            FieldValues.draw(content, annotation, value)
                            continue
                        }
                        // Placed and made see-through (its /CA) as Flatten draws it.
                        val appearance = try { Flattening.appearanceOf(doc, annotation) } catch (_: IOException) { null } catch (_: RuntimeException) { null }
                        if (appearance != null) Flattening.draw(content, annotation, appearance)
                    }
                }
            }
            page.cosObject.removeItem(COSName.ANNOTS)
        }
        return any
    }

    // ---- Find text ----

    /**
     * Every place [query] is found in [doc]'s text, on every page, as a box over each line it is on,
     * and the pages with text it couldn't read. Letters match ignoring case and accents, and
     * Chinese, Japanese and Korean as they are written (see [PageText]). Text that is a picture (a
     * scan) has nothing to find.
     *
     * The text is read twice: in the order the PDF draws it, which keeps a column's lines together
     * so a phrase is found across a line break, and sorted by position along each direction, which
     * reads text that runs up or down the page as shown. Matches found both ways count once. Text
     * set with wide spacing between its letters, and words broken after a hyphen at the end of a
     * line, are found too (see [PageText]). So is writing down the page, as Chinese and Japanese are
     * set in a vertical font: a word is found down its column and on into the next, with a box down
     * each column it is in.
     *
     * A page is listed in [TextSearch.unread] when a glyph on it reads as no letters (see
     * [readable]; a simple font's glyph PDFBox has no name for at a control code is one, also at a
     * code that reads as a space), when a form placed on it can't be read, when it shows text where
     * text extraction doesn't read (outside a text object, in the cell of a tiling pattern or the
     * group of a soft mask), or when the page itself can't be read: then none of its matches is
     * given, and the other pages are searched all the same.
     */
    fun find(doc: PDDocument, query: String, check: () -> Unit): TextSearch = findOnPages(doc, query, 0 until doc.numberOfPages, check)

    /**
     * As [find], on [pages] only (zero-based): the reader searches a long PDF a few pages at a time.
     * The matches and the pages it couldn't read are on those pages, numbered in the whole PDF.
     */
    fun findOnPages(doc: PDDocument, query: String, pages: IntRange, check: () -> Unit): TextSearch {
        if (PageText.normalize(query).isEmpty() || pages.isEmpty()) return TextSearch(emptyList(), emptyList())
        val found = LinkedHashMap<List<Int>, List<RedactBox>>()
        val unread = TreeSet<Int>()
        for (sorted in listOf(false, true)) {
            val finder = Finder(query, check).apply {
                sortByPosition = sorted
                // Text extraction counts pages from 1.
                startPage = pages.first + 1
                endPage = pages.last + 1
            }
            finder.writeText(doc, DiscardWriter)
            for (match in finder.matches) {
                // Rounded to a thousandth of a point or so: the same glyphs give the same boxes.
                val key = match.flatMap { box ->
                    listOf(box.page) + listOf(box.left, box.top, box.right, box.bottom).map { (it * 1e5f).toInt() }
                }
                found.getOrPut(key) { match }
            }
            unread += finder.unread
        }
        // In page order, as they are on each page.
        return TextSearch(found.values.sortedBy { it.first().page }, unread.toList())
    }

    /**
     * The lines of text on [pages] of [doc] (zero-based), as they are shown, for "Black out the whole
     * line" (see [PageLines]): read as Find text reads them, in one pass, and only those pages; the
     * others are passed over unread. A page some of whose text had no place (see [find]: a glyph that
     * reads as nothing, a form that can't be read, text shown where text extraction doesn't read) says
     * so. A page that can't be read, isn't in [doc] or shows no text has [PageLines.PLAIN]: a box there
     * is stretched across the page, as it always was.
     */
    fun lines(doc: PDDocument, pages: Set<Int>, check: () -> Unit): Map<Int, PageLines> {
        val count = doc.numberOfPages
        val wanted = pages.filterTo(HashSet()) { it in 0 until count }
        val read = if (wanted.isEmpty()) emptyMap() else Finder(null, check, wanted).apply {
            sortByPosition = false
            // Text extraction counts pages from 1.
            startPage = wanted.min() + 1
            endPage = wanted.max() + 1
            writeText(doc, DiscardWriter)
        }.lines
        return pages.associateWith { read[it] ?: PageLines.PLAIN }
    }

    /**
     * A box over each comment on [doc]'s pages whose text has [query]: what it says, its author or
     * its subject, which viewers list though the page doesn't show them. The box covers the comment
     * as the page shows it (its icon, a stamp, a text box), so that page becomes a picture and the
     * comment goes. A comment that marks the page's own content (a highlight, a drawing) gets the
     * smallest box, at its corner: the page becomes a picture all the same, and what it marks,
     * which needn't hold the text, isn't blacked out.
     *
     * So do links and buttons whose web or email address, the file they open, their script or the
     * name of the place in another PDF they jump to has [query] (also where an address has it only
     * as %-escapes, as a name with a space does), and form fields that hold it where no page shows it (see
     * [fieldsHolding]): its name, tooltip, default value or one of its choices, or the value of a
     * field hidden on its page. They too get the smallest box, so their pages become pictures and
     * they go; a field's widgets all do, on every page, so that the field goes with its value (see
     * [removeLeaks]). The value of a field the page shows is on the page, where it is found as its
     * text ([inText], what Find text found there). Where it isn't (a barcode made of the values of
     * other fields, a password shown as dots, a look that was never drawn again after the value
     * changed), the field is boxed whole: its look may say the same in another way.
     *
     * A page with the text on it ([inText]) gets one smallest box for all of these it has, however
     * many: its boxes over the text may be ones the user takes off again (a name found inside
     * another word), and the comment by that name would then stay, with nothing to show for it.
     * A field none of whose widgets is on a page gets no box: [redact] takes it out, told what Find
     * text looked for. Only when nothing else has [query] is a page boxed for it, the one its
     * widget names or the first, so that there is something to redact.
     */
    fun findInComments(doc: PDDocument, query: String, inText: List<List<RedactBox>>, check: () -> Unit): List<List<RedactBox>> {
        val wanted = PageText.normalize(query)
        if (wanted.isEmpty()) return emptyList()
        val here = setOf(wanted)
        val held = { text: String -> if (PageText.normalize(text).contains(wanted, ignoreCase = true)) here else emptySet() }
        return findInComments(doc, mapOf(wanted to inText), held, check).getValue(wanted)
    }

    /**
     * As [findInComments] for a query, for many things looked for in one walk of the document, each
     * with its own boxes: [inText] has each of them with its places in the pages' text, and [held]
     * says which of them a text holds.
     */
    private fun <T> findInComments(doc: PDDocument, inText: Map<T, List<List<RedactBox>>>, held: (String) -> Set<T>, check: () -> Unit): Map<T, List<List<RedactBox>>> {
        val holding = fieldsHolding(doc, held, check)
        val textBoxes = inText.mapValues { (_, places) -> places.flatten().groupBy { it.page } }
        val found = inText.mapValues { ArrayList<List<RedactBox>>() }
        doc.pages.forEachIndexed { index, page ->
            check()
            val annotations = page.cosObject.getCOSArray(COSName.ANNOTS) ?: return@forEachIndexed
            val frame = page.shownFrame()
            val marked = HashSet<T>()
            for (item in annotations) {
                val annotation = item.resolve() as? COSDictionary ?: continue
                val subtype = annotation.getCOSName(COSName.SUBTYPE)
                val widget = subtype == COSName.WIDGET
                val says = if (widget) emptySet() else heldBy(listOf(COSName.CONTENTS, COSName.T, COSName.SUBJ).mapNotNull { annotation.getString(it) } + listOfNotNull(richText(annotation)), held)
                val leads = heldBy(addresses(annotation) + if (widget) captions(annotation) else emptyList(), held)
                val holds = if (widget) fieldOf(annotation).flatMapTo(LinkedHashSet()) { holding.fields[it].orEmpty() } else emptySet()
                val shows = if (widget) fieldOf(annotation).flatMapTo(LinkedHashSet()) { holding.valued[it].orEmpty() } - holds else emptySet()
                val all = says + leads + holds + shows
                if (all.isEmpty()) continue
                // A pop-up's window may be anywhere: it is boxed where its comment is.
                val placed = (annotation.getDictionaryObject(COSName.PARENT) as? COSDictionary)?.takeIf { subtype == COSName.getPDFName("Popup") } ?: annotation
                val rect = placed.getCOSArray(COSName.RECT)?.toFloatArray()?.takeIf { it.size == 4 } ?: FloatArray(4)
                val (x0, y0) = frame.toShown(rect[0], rect[1])
                val (x1, y1) = frame.toShown(rect[2], rect[3])
                val box = Redaction.between(index, x0 / frame.shownWidth, 1 - y0 / frame.shownHeight, x1 / frame.shownWidth, 1 - y1 / frame.shownHeight)
                for (one in all) {
                    val onText = textBoxes.getValue(one)[index]
                    // The value a field shows is boxed whole, but where it was found as the page's text, and is boxed there.
                    val valued = one in shows && onText.orEmpty().none { it.left < box.right && box.left < it.right && it.top < box.bottom && box.top < it.bottom }
                    if (one !in says && one !in leads && one !in holds && !valued) continue
                    // What the page shows there needn't hold the text: it isn't blacked out.
                    val small = !valued && (one !in says || placed.getCOSName(COSName.SUBTYPE) in MARKUP)
                    if (onText != null && !valued) {
                        // One for the page, which has its boxes over the text.
                        if (marked.add(one)) found.getValue(one) += listOf(Redaction.clamp(box.copy(right = box.left, bottom = box.top)))
                        continue
                    }
                    // Off the page, it is boxed at the nearest edge, so the page is still redacted.
                    found.getValue(one) += listOf(Redaction.clamp(if (small) box.copy(right = box.left, bottom = box.top) else box))
                }
            }
        }
        for ((one, places) in found) {
            if (places.isEmpty() && inText.getValue(one).isEmpty()) holding.elsewhere[one]?.let { page -> places += listOf(Redaction.clamp(RedactBox(page, 0f, 0f, 0f, 0f))) }
        }
        return found
    }

    /** What [held] says any of [texts] holds. */
    private fun <T> heldBy(texts: List<String>, held: (String) -> Set<T>): Set<T> = texts.flatMapTo(LinkedHashSet(), held)

    // ---- Find ID numbers ----

    /**
     * Looks for the ID and phone numbers (see [IdNumbers]) in a PDF, in three steps that each need
     * one document open: [readComments], given the PDF itself, [readText], given the PDF with its
     * comments drawn into the pages, and, if any comment holds a number ([inComments]), [boxComments],
     * given the PDF itself again. A number found anywhere is looked for everywhere, also where letters
     * touch it, as in a link (see [IdNumbers.holds]). [result] has each number once, with every place
     * it is in.
     */
    class IdNumberSearch(private val check: () -> Unit) {
        private class Number(val kind: IdKind, val value: String) {
            val written = LinkedHashSet<String>()
            var sure = false
            val places = ArrayList<List<RedactBox>>()

            /** The texts of comments, links and form fields that hold it, as the PDF has them. */
            val texts = HashSet<String>()

            /** Adds a place, but for one read twice: all its boxes lie inside known ones. One that merely overlaps a known one, as on the next line, is another place. */
            fun add(boxes: List<RedactBox>) {
                if (!boxes.all { box -> places.any { known -> known.any { covers(it, box) } } }) places += boxes
            }
        }

        /** By their value, which no two kinds can share: they differ in length or in having letters. */
        private val numbers = LinkedHashMap<String, Number>()

        /** The texts of comments, links and form fields that may hold a number, each with its lines folded (see [PageText.normalize]). */
        private val commentTexts = LinkedHashMap<String, String>()
        private val unread = TreeSet<Int>()
        private val textless = TreeSet<Int>()

        private fun note(kind: IdKind, value: String, written: String, sure: Boolean): Number {
            val number = numbers.getOrPut(value) { Number(kind, value) }
            number.written += written
            number.sure = number.sure || sure
            return number
        }

        /** The numbers in the texts of comments, links and form fields. Where those are is for [boxComments]. */
        fun readComments(doc: PDDocument) {
            val texts = LinkedHashSet<String>()
            // Nothing is said to hold what is looked for, so every text is asked about.
            findInComments(doc, emptyMap<Number, List<List<RedactBox>>>(), { text ->
                texts += text
                emptySet()
            }, check)
            for (text in texts) {
                check()
                // Line by line: a row of figures says nothing about the row below it.
                val lines = text.split(LINE_END).joinToString("\n", transform = PageText::normalize)
                if (!mayHold(lines)) continue
                commentTexts[text] = lines
                for (match in IdNumbers.find(lines)) note(match.kind, match.value, match.shown, match.sure).texts += text
            }
        }

        /**
         * The numbers in the pages' text, read twice as Find text reads it (see [find]). One in the
         * text layer of a scan is boxed with its whole line: such text lies over the picture's only
         * roughly, and a box a little off would leave a digit showing. The pages that hold one of
         * the numbers where it wasn't read as that number are then read once more, for its boxes:
         * where letters touch it, or where its digits were read as another number's.
         */
        fun readText(view: PDDocument) {
            val texts = listOf(false, true).associateWith { sorted ->
                val finder = Finder(null, check, ids = true).apply { sortByPosition = sorted }
                finder.writeText(view, DiscardWriter)
                take(finder)
                textless += finder.textless
                finder.texts
            }
            for ((sorted, onPages) in texts) {
                val held = onPages.mapValues { (_, text) -> check(); missedIn(text).map { it.kind to it.value } }.filterValues { it.isNotEmpty() }
                if (held.isEmpty()) continue
                take(Finder(null, check, held.keys, ids = true, known = held).apply {
                    sortByPosition = sorted
                    // Text extraction counts pages from 1.
                    startPage = held.keys.min() + 1
                    endPage = held.keys.max() + 1
                    writeText(view, DiscardWriter)
                })
            }
            // A PAN is also inside the GSTIN made from it.
            for (gstin in numbers.values.filter { it.kind == IdKind.GSTIN }) {
                val pan = numbers[gstin.value.substring(2, 12)] ?: continue
                pan.written += gstin.written
                gstin.places.forEach(pan::add)
            }
            for ((text, lines) in commentTexts) {
                check()
                for (number in heldIn(lines)) {
                    number.texts += text
                    writtenIn(lines, number.kind, number.value).mapTo(number.written) { lines.substring(it).replace('\n', ' ') }
                }
            }
        }

        private fun take(finder: Finder) {
            for (place in finder.places) note(place.kind, place.value, place.shown, place.sure).add(place.boxes)
            unread += finder.unread
        }

        /** The numbers found so far that [text] holds. */
        private fun heldIn(text: String): List<Number> = maybeIn(text) { _, _ -> true }.filter { IdNumbers.holds(text, it.kind, it.value) }

        /** The numbers found so far that a page holds somewhere it has no place for that same number. */
        private fun missedIn(page: Finder.IdText): List<Number> {
            fun missed(number: Number, at: IntRange) = at.any { page.text[it].isLetterOrDigit() && page.placed[number.value]?.get(it) != true }
            return maybeIn(page.text, ::missed).filter { number -> writtenIn(page.text, number.kind, number.value).any { missed(number, it) } }
        }

        /** The numbers found so far whose letters and digits [text] has in a row, whatever stands between them, where [counts] says that place counts. */
        private fun maybeIn(text: String, counts: (Number, IntRange) -> Boolean): Set<Number> {
            // Each piece of the text as long as a number is looked up: a long list has thousands of both.
            val at = text.indices.filter { text[it].isLetterOrDigit() }
            val bare = bare(text)
            val held = LinkedHashSet<Number>()
            for (length in numbers.keys.mapTo(HashSet()) { it.length }) {
                for (from in 0..bare.length - length) {
                    val number = numbers[bare.substring(from, from + length)] ?: continue
                    if (number !in held && counts(number, at[from]..at[from + length - 1])) held += number
                }
            }
            return held
        }

        /** Whether a comment, a link or a form field holds one of the numbers. */
        val inComments: Boolean get() = numbers.values.any { it.texts.isNotEmpty() }

        /** Where the numbers are in comments, links and form fields, boxed as Find text's words there are (see [findInComments]). */
        fun boxComments(doc: PDDocument) {
            // One walk for them all: a directory has hundreds of numbers in links, over thousands of pages.
            val holders = HashMap<String, MutableSet<Number>>()
            for (number in numbers.values) for (text in number.texts) holders.getOrPut(text) { LinkedHashSet() } += number
            val inText = numbers.values.filter { it.texts.isNotEmpty() }.associateWith { it.places.toList() }
            for ((number, places) in findInComments(doc, inText, { holders[it].orEmpty() }, check)) number.places += places
        }

        fun result(): IdSearch = IdSearch(
            // Each has a place, but for one whose glyphs have none: its page is among the unread.
            numbers.values.filter { it.places.isNotEmpty() }
                .map { IdFind(it.kind, it.value, it.written.toList(), it.sure, it.places) }
                .sortedWith(compareBy({ !it.sure }, { it.kind }, { it.pages.first() })),
            unread.toList(), (textless - unread).toList(),
        )
    }

    /** How far, as a part of the page, a box may reach out of another and still count as inside it: far less than the margin round the letters. */
    private const val SAME_PLACE = 1e-4f

    /** The end of a line in a comment's or a field's text. */
    private val LINE_END = Regex("\r\n|[\n\r\u000B\u000C\u0085\u2028\u2029]")

    /** What a text without its spaces and separators must have to hold a number: ten digits in a row, or a PAN. */
    private val MAY_HOLD = Regex("[0-9]{10}|[A-Z]{5}[0-9]{4}[A-Z]")

    /** The most there is between two characters of a number (see [IdNumbers.holds]). */
    private const val BETWEEN = "[^\\p{L}0-9]{0,3}"

    /** How much of the text before a number says whether it is one (see [IdNumbers.holds]): a country's code. */
    private const val CODE_ROOM = 16

    private fun covers(known: RedactBox, box: RedactBox): Boolean = known.page == box.page &&
        box.left >= known.left - SAME_PLACE && box.right <= known.right + SAME_PLACE && box.top >= known.top - SAME_PLACE && box.bottom <= known.bottom + SAME_PLACE

    /** [text]'s letters and digits alone, each in capitals and every script's digits as 0 to 9, one character for each. */
    private fun bare(text: String): String = buildString {
        for (c in IdNumbers.asciiDigits(text)) if (c.isLetterOrDigit()) append(c.uppercaseChar())
    }

    private fun mayHold(text: String): Boolean = MAY_HOLD.containsMatchIn(bare(text))

    /** Each place in [text] where it holds the number [value] of [kind] (see [IdNumbers.holds]). */
    private fun writtenIn(text: String, kind: IdKind, value: String): List<IntRange> {
        val plain = IdNumbers.asciiDigits(text)
        val shape = Regex(value.toList().joinToString(BETWEEN), RegexOption.IGNORE_CASE)
        val places = ArrayList<IntRange>()
        var match = shape.find(plain)
        while (match != null) {
            val range = match.range
            val held = IdNumbers.holds(plain.substring(max(0, range.first - CODE_ROOM), minOf(plain.length, range.last + 2)), kind, value)
            if (held) places += range
            match = shape.find(plain, if (held) range.last + 1 else range.first + 1)
        }
        return places
    }

    /**
     * The form fields whose own text holds something looked for, as [held] says, where no page shows it, for their widgets on pages to
     * be boxed ([Holding.fields]), and the pages to box for those none of whose widgets is on a page
     * ([Holding.elsewhere]: the one a widget names, or the first). A field's names (/T, /TM),
     * tooltip (/TU), default value (/DV) and choices (/Opt) never show; its value (/V, also of the
     * fields above it, from which it may inherit) doesn't where its widget is hidden, nor at all
     * when none of its widgets is on a page.
     *
     * [Holding.valued] are the fields whose value has it as text and whose widget isn't hidden: the
     * page shows the value, as a rule, but not always as text that can be found there (see
     * [findInComments]). A value that is a name (a ticked box, a chosen button) isn't looked at
     * there: it is no text anyone typed.
     */
    private fun <T> fieldsHolding(doc: PDDocument, held: (String) -> Set<T>, check: () -> Unit): Holding<T> {
        val holders = IdentityHashMap<COSDictionary, MutableSet<T>>()
        val valued = IdentityHashMap<COSDictionary, MutableSet<T>>()
        fun note(field: COSDictionary, texts: List<String>, into: MutableMap<COSDictionary, MutableSet<T>>) {
            val here = heldBy(texts, held)
            if (here.isNotEmpty()) into.getOrPut(field) { LinkedHashSet() } += here
        }
        val onPages = identitySet<COSDictionary>()
        val pageOf = IdentityHashMap<COSDictionary, Int>()
        doc.pages.forEachIndexed { index, page ->
            check()
            pageOf[page.cosObject] = index
            val annotations = page.cosObject.getCOSArray(COSName.ANNOTS) ?: return@forEachIndexed
            for (item in annotations) {
                val widget = item.resolve() as? COSDictionary ?: continue
                if (widget.getCOSName(COSName.SUBTYPE) != COSName.WIDGET) continue
                onPages += widget
                val hidden = widget.getInt(COSName.F, 0) and (HIDDEN or NO_VIEW) != 0
                for (field in fieldOf(widget)) {
                    note(field, if (hidden) fieldTexts(field) else labels(field), holders)
                    if (!hidden) note(field, typed(field), valued)
                }
            }
        }
        val elsewhere = HashMap<T, Int>()
        val fields = doc.documentCatalog.cosObject.getCOSDictionary(COSName.ACRO_FORM)?.getCOSArray(COSName.FIELDS)
        val walked = identitySet<COSDictionary>()
        for (roots in listOfNotNull(fields, fieldRoots(doc, onPages))) {
            walkFields(roots, onPages, walked) { field, page ->
                for (one in heldBy(fieldTexts(field), held)) if (one !in elsewhere) elsewhere[one] = page?.let(pageOf::get) ?: 0
            }
        }
        return Holding(holders, valued, elsewhere)
    }

    /** What [fieldsHolding] found: for each field what it holds, and for each thing held the page to box for it. */
    private class Holding<T>(val fields: Map<COSDictionary, Set<T>>, val valued: Map<COSDictionary, Set<T>>, val elsewhere: Map<T, Int>)

    /**
     * The top field above each of [widgets] that the form's own list (/AcroForm /Fields) doesn't
     * lead to: the fields are walked from these as well as from the list. A PDF whose pages were
     * copied from another often has no list at all, and a field with no place on any page is then
     * reached only from a widget of a page, up (/Parent) and down again (/Kids).
     */
    private fun fieldRoots(doc: PDDocument, widgets: Collection<COSBase>): COSArray {
        val catalog = doc.documentCatalog.cosObject
        val roots = COSArray()
        val reached = identitySet<COSBase>()
        catalog.getCOSDictionary(COSName.ACRO_FORM)?.getCOSArray(COSName.FIELDS)?.let { collectFields(it, reached, identitySet()) }
        // The page tree, which a broken widget may name as its field: none of it is one.
        val tree = Leftovers.pageTree(catalog.getDictionaryObject(COSName.PAGES))
        for (widget in widgets) {
            if (widget !is COSDictionary || widget.getCOSName(COSName.SUBTYPE) != COSName.WIDGET) continue
            val above = fieldOf(widget).drop(1).takeWhile { it !in tree && it !is COSStream }.toList()
            val top = above.lastOrNull() ?: continue
            if (above.any { it in reached }) continue
            roots.add(top)
            reached += top
            top.getCOSArray(COSName.KIDS)?.let { collectFields(it, reached, identitySet<COSBase>().apply { add(top) }) }
        }
        return roots
    }

    /**
     * Walks the form's fields under [kids] (and their widgets), calling [offPage] for each that has
     * no widget among [onPages], with the page one of its widgets names (/P), if any. Returns
     * whether any of them has a widget on a page, and otherwise the page one names.
     */
    private fun walkFields(
        kids: COSArray?,
        onPages: Set<COSDictionary>,
        seen: MutableSet<COSDictionary> = identitySet(),
        depth: Int = 0,
        offPage: (COSDictionary, COSDictionary?) -> Unit,
    ): Pair<Boolean, COSDictionary?> {
        var shown = false
        var named: COSDictionary? = null
        if (kids == null || depth > 32) return shown to named
        for (i in 0 until kids.size()) {
            val field = kids.getObject(i) as? COSDictionary ?: continue
            if (!seen.add(field)) continue
            val (below, namedBelow) = walkFields(field.getCOSArray(COSName.KIDS), onPages, seen, depth + 1, offPage)
            val onPage = below || field in onPages
            val page = namedBelow ?: field.getDictionaryObject(COSName.P) as? COSDictionary
            if (!onPage) offPage(field, page)
            shown = shown || onPage
            named = named ?: page
        }
        return shown to named
    }

    /** What a form field says of itself that no page shows: its names, tooltip, default value and choices. */
    private fun labels(field: COSDictionary): List<String> =
        listOf(COSName.T, COSName.TM, COSName.TU).mapNotNull { field.getString(it) } +
            texts(field.getDictionaryObject(COSName.DV)) + options(field.getDictionaryObject(COSName.OPT))

    /** All a form field holds as text: its [labels] and its value. */
    private fun fieldTexts(field: COSDictionary): List<String> = labels(field) + values(field)

    /** A field's value (/V) as text, and its value with its formatting (/RV), as plain text. */
    private fun values(field: COSDictionary): List<String> =
        texts(field.getDictionaryObject(COSName.V)) + listOfNotNull(richText(field, COSName.getPDFName("RV")))

    /** The text typed into a field as its value: [values] but a name, which says only which box is ticked or which button chosen. */
    private fun typed(field: COSDictionary): List<String> =
        texts(field.getDictionaryObject(COSName.V).takeIf { it !is COSName }) + listOfNotNull(richText(field, COSName.getPDFName("RV")))

    /** The words a button shows as it is, when the pointer is over it and when it is pressed (/MK /CA, /RC, /AC): only the first is on the page. */
    private fun captions(widget: COSDictionary): List<String> {
        val look = widget.getDictionaryObject(COSName.MK) as? COSDictionary ?: return emptyList()
        return listOf(COSName.CA, COSName.RC, COSName.AC).mapNotNull { look.getString(it) }
    }

    /** A choice field's choices (/Opt): each a text, or the value it gives and the text it shows. */
    private fun options(choices: COSBase?): List<String> {
        val array = choices as? COSArray ?: return emptyList()
        return (0 until array.size()).flatMap { i ->
            when (val choice = array.getObject(i)) {
                is COSString -> listOf(choice.string)
                is COSArray -> (0 until choice.size()).mapNotNull { (choice.getObject(it) as? COSString)?.string }
                else -> emptyList()
            }
        }
    }

    /** [widget] and the form fields it belongs to, up to the top. */
    private fun fieldOf(widget: COSDictionary): Sequence<COSDictionary> =
        generateSequence(widget) { it.getDictionaryObject(COSName.PARENT) as? COSDictionary }.take(32)

    /** A field's value as text: a text (a long one may be kept as a stream), a choice (a name) or the choices of a list. */
    private fun texts(value: COSBase?): List<String> = when (value) {
        is COSString -> listOf(value.string)
        is COSName -> listOf(value.name)
        is COSStream -> listOfNotNull(streamText(value))
        is COSArray -> (0 until value.size()).flatMap { texts(value.getObject(it).takeIf { item -> item !is COSArray }) }
        else -> emptyList()
    }

    /** The text [stream] holds, as a text string of a PDF is read; of a very long one, its start. */
    private fun streamText(stream: COSStream): String? = try {
        stream.createInputStream().use { input ->
            COSString(readAtMost(input, MAX_TEXT_STREAM)).string
        }
    } catch (_: IOException) {
        null
    }

    /**
     * The web and email addresses (URI actions) and files [annotation] leads to, each also as a
     * person reads it (see [Redaction.addressForms]): a link's, a button's, also when it is clicked,
     * pressed or left (/AA, and a widget's field's own, when it is typed in or changes), those that
     * follow (/Next), and a link's former one (/PA). The files are those that actions open, send a
     * form to or launch (another PDF, a web address, an app with its parameters).
     */
    private fun addresses(annotation: COSDictionary): List<String> {
        val scripts = ArrayList<String>()
        val pending = ArrayDeque<COSBase?>()
        pending += annotation.getDictionaryObject(COSName.A)
        pending += annotation.getDictionaryObject(COSName.getPDFName("PA"))
        val triggered = if (annotation.getCOSName(COSName.SUBTYPE) == COSName.WIDGET) fieldOf(annotation) else sequenceOf(annotation)
        for (holder in triggered) {
            (holder.getDictionaryObject(COSName.AA) as? COSDictionary)?.let { triggers -> triggers.keySet().forEach { pending += triggers.getDictionaryObject(it) } }
        }
        val seen = identitySet<COSBase>()
        val found = ArrayList<String>()
        while (pending.isNotEmpty() && seen.size < 64) {
            when (val action = pending.removeLast()) {
                is COSArray -> if (seen.add(action)) (0 until action.size()).forEach { pending += action.getObject(it) }
                is COSDictionary -> if (seen.add(action)) {
                    action.getString(COSName.URI)?.let(found::add)
                    // GoToR's other PDF, Launch's file, SubmitForm's address, and so on.
                    fileNames(action.getDictionaryObject(COSName.F), found)
                    // An app launched on Windows: its file, its folder and its parameters.
                    (action.getDictionaryObject(WIN) as? COSDictionary)?.let { win -> listOf(COSName.F, COSName.D, COSName.P).mapNotNullTo(found) { win.getString(it) } }
                    // A script, which may send the form to an address or hold a list of names.
                    texts(action.getDictionaryObject(COSName.JS).takeIf { it is COSString || it is COSStream }).let(scripts::addAll)
                    // The name of a place in another PDF, or the title of an article; an attached file's name.
                    // (The names of this PDF's own places all go when it is redacted, see NameCleanup.)
                    if (action.getCOSName(COSName.S) != GO_TO) texts(action.getDictionaryObject(COSName.D).takeIf { it is COSString || it is COSName }).let(found::addAll)
                    (action.getDictionaryObject(COSName.T) as? COSDictionary)?.let { target -> listOf(COSName.N, COSName.P, COSName.A).mapNotNullTo(found) { target.getString(it) } }
                    pending += action.getDictionaryObject(COSName.NEXT)
                }
                else -> Unit
            }
        }
        return found.flatMap(Redaction::addressForms) + scripts
    }

    /** Adds to [into] the names a file specification gives: a string, or a dictionary's /F, /UF and older names for each system. */
    private fun fileNames(spec: COSBase?, into: MutableList<String>) {
        when (spec) {
            is COSString -> into += spec.string
            is COSDictionary -> FILE_NAMES.mapNotNullTo(into) { spec.getString(it) }
            else -> Unit
        }
    }

    /** A comment's rich text (/RC, XHTML; a field's value is under /RV), as plain text. */
    private fun richText(annotation: COSDictionary, key: COSName = COSName.RC): String? {
        val xhtml = when (val rich = annotation.getDictionaryObject(key)) {
            is COSString -> rich.string
            is COSStream -> try { rich.createInputStream().use { String(it.readBytes(), Charsets.UTF_8) } } catch (_: IOException) { null }
            else -> null
        } ?: return null
        return Html.fromHtml(xhtml, Html.FROM_HTML_MODE_LEGACY).toString()
    }

    /**
     * Collects each page's glyphs as text extraction reads them, and boxes the matches when the page
     * ends. Text extraction gives a line's glyphs from left to right, as they are drawn; Hebrew and
     * Arabic read the other way, so their glyphs are put in the order they are read (see [readingOrder]).
     * It notes the pages ([unread]) with a glyph that reads as no letters, a form it couldn't read,
     * text shown where it doesn't read (see [processOperator]), or nothing it could read at all.
     *
     * Text extraction takes each letter of a line of vertical writing (a font written down the page)
     * for a line of its own: a letter that carries on such a line follows the one before it with no
     * break between them (see [carriesOn]), so a word down a column is one word, and each glyph of
     * it has its own cell (see [glyphBox]). A line that is neither level nor a quarter turn from it,
     * as a watermark written across the page, is read turned level (see [levelled]).
     *
     * With no [query] it keeps each page's [lines] instead (see [Redactor.lines]), or, with [ids],
     * the ID numbers on it (see [IdNumberSearch]), or, given the numbers [known] to be on each page,
     * where those are, whatever touches them; given [pages] (zero-based), it reads only those.
     */
    private class Finder(
        private val query: String?,
        private val check: () -> Unit,
        private val pages: Set<Int>? = null,
        private val ids: Boolean = false,
        private val known: Map<Int, List<Pair<IdKind, String>>>? = null,
    ) : PDFTextStripper() {
        val matches = ArrayList<List<RedactBox>>()

        /** With no query, the lines of each page read, by page (zero-based). */
        val lines = HashMap<Int, PageLines>()

        /** A place an ID number is in: what [IdNumbers] says of it, and its boxes. */
        class Place(val kind: IdKind, val value: String, val shown: String, val sure: Boolean, val boxes: List<RedactBox>)

        /** With [ids], the places ID numbers are in. */
        val places = ArrayList<Place>()

        /** A page's [text], folded, and for each number read there, by its value, which characters of the text its places cover. */
        class IdText(val text: String, val placed: Map<String, BitSet>)

        /** With [ids], the text of each page (zero-based) that may hold a number. */
        val texts = HashMap<Int, IdText>()

        /** With [ids], the page's text, folded, its lines parted by '\n', and for each character its place in [glyphs], or -1. */
        private val said = StringBuilder()
        private val saidBy = ArrayList<Int>()

        /**
         * With [ids], the pages (zero-based) with a content stream that shows no letter at all: a
         * picture alone, or a stream that draws nothing. Text extraction passes over a page with no
         * content stream, so an empty one of that kind isn't among them.
         */
        val textless = TreeSet<Int>()

        /** With [ids], the glyphs a page has but doesn't show: the text layer of a scan. */
        private val unseen = identitySet<TextPosition>()

        /** For each of [glyphs], which line it was read on, counted from the top of the text. */
        private val lineOf = ArrayList<Int>()
        private var lineCount = 0

        /** The pages (zero-based) with text that couldn't be read. */
        val unread = TreeSet<Int>()
        private var text = PageText.Builder()
        private val glyphs = ArrayList<TextPosition>()

        /** The line being read, its glyphs left to right; null between two words. */
        private val line = ArrayList<TextPosition?>()

        /** Whether text extraction read the glyph being shown as something (see [showGlyph]). */
        private var read = false

        /** The page being read, as shown. */
        private var frame: PageFrame? = null

        /** Whether a break between lines comes before the next glyph (see [space]). */
        private var pendingBreak = false

        /** The glyph each levelled copy text extraction was given stands for (see [levelled]). */
        private val drawn = IdentityHashMap<TextPosition, TextPosition>()

        /** The glyph [levelled] turned last, while the next may carry on its line. */
        private var turned: Turn? = null

        /** How far below the page the lowest copy [levelled] made lies, as the copies read (see [Turn.line]). */
        private var floor = 0f

        /**
         * A glyph [levelled] turned: where it ends on the page and its baseline's direction there,
         * its size, the turn and move that made its copy, and how far below the page's middle the
         * copy's line lies.
         */
        private class Turn(
            val endX: Float, val endY: Float, val angle: Double, val size: Float,
            val cosine: Float, val sine: Float, val moveX: Float, val moveY: Float, val line: Float,
        )

        /** A page PDFBox can't read (a font on it naming an encoding it doesn't have, damaged content) is counted as not read, and the next is read. */
        override fun processPage(page: PDPage) {
            // Outside the try: what it throws to stop the search is no unreadable page.
            check()
            // A page not asked for is passed over, its content not even parsed.
            if (pages != null && currentPageNo - 1 !in pages) return
            try {
                super.processPage(page)
            } catch (e: java.util.concurrent.CancellationException) {
                throw e
            } catch (_: IOException) {
                unread += currentPageNo - 1
            } catch (_: RuntimeException) {
                unread += currentPageNo - 1
            }
        }

        override fun startPage(page: PDPage) {
            text = PageText.Builder()
            glyphs.clear()
            lineOf.clear()
            unseen.clear()
            said.clear()
            saidBy.clear()
            line.clear()
            drawn.clear()
            turned = null
            floor = 0f
            pendingBreak = false
            frame = page.shownFrame()
        }

        /**
         * Every glyph shown. Text extraction hands on those it reads as something (see
         * [processTextPosition]) and leaves out, without a word, a composite font's glyph that
         * reads as nothing.
         */
        override fun showGlyph(textRenderingMatrix: Matrix, font: PDFont, code: Int, displacement: Vector) {
            read = false
            super.showGlyph(textRenderingMatrix, font, code, displacement)
            if (!read) unread += currentPageNo - 1
        }

        /**
         * A glyph as text extraction read it, with its own list of glyph names besides Adobe's. A
         * simple font's glyph with no ToUnicode entry and no name it knows is read as the character
         * with its code, and a control code is no letter: also one [readable] lets pass as a tab
         * or a line break a PDF maps, such as an old TeX font's "fi" at 12, which would be searched
         * as a space. PDFBox's own extra names stand for no such code, so asking the font with
         * Adobe's names alone tells.
         */
        override fun processTextPosition(text: TextPosition) {
            val unicode = text.unicode ?: ""
            read = readable(unicode) && !(unicode.length == 1 && Character.isISOControl(unicode[0]) && unnamed(text))
            if (ids && graphicsState.textState.renderingMode.let { it == RenderingMode.NEITHER || it == RenderingMode.NEITHER_CLIP }) unseen += text
            super.processTextPosition(levelled(text))
        }

        /**
         * [glyph], or, on a line that is neither level nor a quarter turn from level as the page is
         * shown (to a quarter of a degree; a watermark written across the page, the text layer of a
         * scan lying askew), a copy of it, turned to run level and moved well off the page, which
         * text extraction is given in its place. Text extraction takes a line to run level or a
         * quarter turn round: along a line written at 45 degrees each glyph is a little higher than
         * the one before, and was taken for a line of its own, as on a long line a few degrees off,
         * after a few words, in the middle of a word. [drawn] leads back to the glyph, for where it
         * is drawn. Vertical writing stays as it is.
         *
         * A glyph that starts on the line of the glyph turned before it (within half its size of that
         * one's baseline) and is turned no more than [CURVE_STEP] from it carries on that line: its
         * copy goes where the turn of the glyph before puts its start, turned by its own angle, so
         * that the words of a seal, each letter turned its own way, or of a text layer whose words lie
         * at angles a little apart, stay one line, with the room between them as it is; also a glyph
         * near level there. Any other line starts below those turned before it on the page, so that
         * the copies of two lines never fall on one another, where text extraction would take one
         * for a copy of the other and leave it out.
         */
        private fun levelled(glyph: TextPosition): TextPosition {
            val last = turned
            turned = null
            if (glyph.font?.isVertical == true) return glyph
            val m = glyph.textMatrix
            // The baseline's direction on the page, and as the page is shown, turned by /Rotate.
            val angle = atan2(m.shearY.toDouble(), m.scaleX.toDouble())
            val rotation = Math.toRadians(glyph.rotation.toDouble())
            val off = angle - rotation
            // The text's size: its "up", one unit of text space.
            val size = hypot(m.shearX, m.scaleY)
            if (!off.isFinite() || !size.isFinite() || size <= 0f) return glyph
            val x = m.translateX
            val y = m.translateY
            val cosine = cos(-off).toFloat()
            val sine = sin(-off).toFloat()
            // Up for the copies, which all run level as the page is shown, and how far below the
            // page's middle a point lies along it.
            val upX = -sin(rotation).toFloat()
            val upY = cos(rotation).toFloat()
            fun below(px: Float, py: Float) = -((px - glyph.pageWidth / 2) * upX + (py - glyph.pageHeight / 2) * upY)
            var to: Pair<Float, Float>? = null
            if (last != null) {
                val across = (y - last.endY) * cos(last.angle).toFloat() - (x - last.endX) * sin(last.angle).toFloat()
                if (abs(across) <= 0.5f * max(size, last.size) && abs((angle - last.angle).IEEErem(2 * PI)) <= CURVE_STEP) {
                    val toX = x * last.cosine - y * last.sine + last.moveX
                    val toY = x * last.sine + y * last.cosine + last.moveY
                    // Unless it would stray from that line's place below the page.
                    if (abs(below(toX, toY) - last.line) <= max(size, last.size)) to = toX to toY
                }
            }
            val line: Float
            if (to == null) {
                val quarter = PI / 2
                if (abs(off - (off / quarter).roundToLong() * quarter) <= LEVEL_TOLERANCE) return glyph
                val height = glyph.height.takeIf { it.isFinite() } ?: 0f
                line = max(3f * (glyph.pageWidth + glyph.pageHeight), floor + 4f * max(size, abs(height)))
                to = glyph.pageWidth / 2 - upX * line to glyph.pageHeight / 2 - upY * line
            } else {
                line = last!!.line
            }
            val moveX = to.first - (x * cosine - y * sine)
            val moveY = to.second - (x * sine + y * cosine)
            val matrix = m.multiply(Matrix(cosine, sine, -sine, cosine, moveX, moveY))
            val endX = glyph.endX * cosine - glyph.endY * sine + moveX
            val endY = glyph.endX * sine + glyph.endY * cosine + moveY
            val copy = TextPosition(
                glyph.rotation, glyph.pageWidth, glyph.pageHeight, matrix, endX, endY, glyph.height, endX - matrix.translateX,
                glyph.widthOfSpace, glyph.unicode, glyph.characterCodes, glyph.font, glyph.fontSize, glyph.fontSizeInPt.toInt(),
            )
            drawn[copy] = glyph
            floor = max(floor, max(below(to.first, to.second), below(endX, endY)))
            turned = Turn(glyph.endX, glyph.endY, angle, size, cosine, sine, moveX, moveY, line)
            return copy
        }

        /** Whether [glyph] is a simple font's glyph with no ToUnicode entry and no Adobe glyph name. */
        private fun unnamed(glyph: TextPosition): Boolean {
            val font = glyph.font as? PDSimpleFont ?: return false
            val code = glyph.characterCodes?.singleOrNull() ?: return false
            return font.toUnicode(code) == null
        }

        /**
         * PDFBox gives up on a form placed on the page (a logo, the look of a comment or of a
         * filled field) that it can't read, such as one with a font naming an encoding it doesn't
         * have, and goes on with the page: what the form says was not read.
         */
        override fun operatorException(operator: Operator, operands: List<COSBase>, e: IOException) {
            if (operator.name == OperatorName.DRAW_OBJECT && e !is MissingOperandException) unread += currentPageNo - 1
            super.operatorException(operator, operands, e)
        }

        /** The cells of tiling patterns and the groups of soft masks looked at so far: whether they show text. */
        private val showsText = IdentityHashMap<COSStream, Boolean>()

        /**
         * Text a viewer draws and text extraction doesn't read: no match can box it, so its page
         * is listed with those that couldn't be read. That is text shown outside a text object
         * (PDFBox passes over a Tj that no BT came before; Chrome's viewer draws it where the last
         * text ended), and text in the cell of a tiling pattern the page paints with or in the
         * group of a soft mask it sets, neither of which text extraction opens. (' and " come
         * through here again as Tj.)
         */
        override fun processOperator(operator: Operator, operands: List<COSBase>) {
            fun named(kind: COSName, name: COSBase?): COSBase? =
                (name as? COSName)?.let { (resources?.cosObject?.getDictionaryObject(kind) as? COSDictionary)?.getDictionaryObject(it) }
            val hidden = when (operator.name) {
                "Tj", "TJ" -> textMatrix == null && operands.firstOrNull().let { shown ->
                    shown is COSString && shown.bytes.isNotEmpty() || shown is COSArray && shown.any { it is COSString && it.bytes.isNotEmpty() }
                }
                "scn", "SCN" -> (named(COSName.PATTERN, operands.lastOrNull()) as? COSStream)?.let { drawsText(it, 0) } == true
                "gs" -> (((named(COSName.EXT_G_STATE, operands.firstOrNull()) as? COSDictionary)?.getDictionaryObject(COSName.SMASK) as? COSDictionary)
                    ?.getDictionaryObject(COSName.G) as? COSStream)?.let { drawsText(it, 0) } == true
                else -> false
            }
            if (hidden) unread += currentPageNo - 1
            super.processOperator(operator, operands)
        }

        /**
         * Whether [content] (a pattern's cell, a soft mask's group, a form one of them lists) shows
         * text, or anything its own resources list does: what is listed counts as drawn, and what
         * can't be read as showing text. All it costs is a notice.
         */
        private fun drawsText(content: COSStream, depth: Int): Boolean {
            showsText[content]?.let { return it }
            if (depth > MAX_NESTED_TEXT) return true
            // Noted before it is read: a stream that leads back to itself ends there.
            showsText[content] = false
            val answer = try {
                val bytes = content.createInputStream().use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (out.size() <= MAX_TEXT_SCAN) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                }
                var shows = bytes.size > MAX_TEXT_SCAN
                if (!shows) ContentTokens.each(bytes) { if (it.op in TEXT_SHOWING) shows = true }
                if (!shows) {
                    val own = content.getDictionaryObject(COSName.RESOURCES) as? COSDictionary
                    fun listed(kind: COSName) = (own?.getDictionaryObject(kind) as? COSDictionary)?.let { list -> list.keySet().mapNotNull(list::getDictionaryObject) }.orEmpty()
                    shows = listed(COSName.XOBJECT).any { it is COSStream && it.getCOSName(COSName.SUBTYPE) == COSName.FORM && drawsText(it, depth + 1) } ||
                        listed(COSName.PATTERN).any { it is COSStream && drawsText(it, depth + 1) } ||
                        listed(COSName.EXT_G_STATE).any { state ->
                            (((state as? COSDictionary)?.getDictionaryObject(COSName.SMASK) as? COSDictionary)?.getDictionaryObject(COSName.G) as? COSStream)?.let { drawsText(it, depth + 1) } == true
                        }
                }
                shows
            } catch (_: Exception) {
                true
            } catch (_: OutOfMemoryError) {
                true
            }
            showsText[content] = answer
            return answer
        }

        override fun writeString(text: String, textPositions: List<TextPosition>) {
            line += textPositions
        }

        override fun writeWordSeparator() {
            line += null
        }

        override fun writeLineSeparator() = space()
        override fun writeParagraphStart() = space()
        override fun writeParagraphEnd() = space()
        override fun startArticle(isLTR: Boolean) = space()
        override fun endArticle() = space()

        /**
         * A break between lines: the line read so far goes into the page's text first. The break
         * goes in before the next glyph, unless that carries on a line of vertical writing.
         */
        private fun space() {
            endLine()
            pendingBreak = true
        }

        private fun endLine() {
            for ((glyph, mirrored) in readingOrder(withoutUnseenSpaces(line))) {
                // Text extraction found a gap there, with no space in the text: between two words,
                // or between two letters of letter-spaced text. Right after a break it is that break.
                if (glyph == null) {
                    if (!pendingBreak) {
                        text.gap()
                        say(" ", -1)
                    }
                    continue
                }
                // Where it is drawn: a levelled copy's glyph.
                val shape = drawn[glyph] ?: glyph
                if (pendingBreak) {
                    pendingBreak = false
                    // Keep word gaps as breaks. A match can cross one beside Chinese or Japanese
                    // or between two Korean letters, and a space typed in the query matches it.
                    if (carriesOn(glyphs.lastOrNull(), shape, frame) != Carry.LETTER) {
                        text.lineBreak()
                        say("\n", -1)
                    }
                }
                val unicode = glyph.unicode ?: ""
                if (ids) say(PageText.fold(unicode), glyphs.size)
                text.glyph(glyphs.size, if (mirrored) mirror(unicode) else unicode)
                glyphs += shape
                lineOf += lineCount
            }
            lineCount++
            line.clear()
        }

        private fun say(text: String, glyph: Int) {
            if (!ids) return
            said.append(text)
            repeat(text.length) { saidBy += glyph }
        }

        override fun endPage(page: PDPage) {
            endLine()
            if (ids) return endIdPage(page)
            if (query == null) {
                val frame = frame ?: page.shownFrame()
                val index = currentPageNo - 1
                // A glyph with no place to box leaves the way its line runs unknown, as text that isn't read does.
                var placed = true
                val shapes = glyphs.mapNotNull { glyph -> glyphBox(glyph, frame).also { if (it == null) placed = false } }
                lines[index] = PageLines.of(shapes, frame.shownWidth, frame.shownHeight, allRead = placed && index !in unread)
                return
            }
            val matches = text.build().find(query)
            if (matches.isEmpty()) return
            val frame = frame ?: page.shownFrame()
            val index = currentPageNo - 1
            for (match in matches) {
                val shapes = match.mapNotNull { glyphBox(glyphs[it], frame) }
                if (shapes.isNotEmpty()) this.matches += Redaction.boxesFor(index, shapes, frame.shownWidth, frame.shownHeight)
            }
        }

        private fun endIdPage(page: PDPage) {
            val frame = frame ?: page.shownFrame()
            val index = currentPageNo - 1
            if (glyphs.none { !it.unicode.isNullOrBlank() }) textless += index
            fun add(kind: IdKind, value: String, shown: String, sure: Boolean, at: Collection<Int>) {
                val covered = if (at.none { glyphs[it] in unseen }) at else {
                    val on = at.mapTo(HashSet()) { lineOf[it] }
                    glyphs.indices.filter { lineOf[it] in on }
                }
                val shapes = covered.mapNotNull { glyphBox(glyphs[it], frame) }
                // A glyph with no place can't be boxed: the page has text that couldn't be read.
                if (shapes.size < covered.size) unread += index
                if (shapes.isNotEmpty()) places += Place(kind, value, shown, sure, Redaction.boxesFor(index, shapes, frame.shownWidth, frame.shownHeight))
            }
            if (known != null) {
                val text = said.toString()
                for ((kind, value) in known[index].orEmpty()) {
                    for (range in writtenIn(text, kind, value)) {
                        add(kind, value, text.substring(range).replace('\n', ' '), false, range.mapNotNullTo(LinkedHashSet()) { k -> saidBy[k].takeIf { it >= 0 } })
                    }
                }
                return
            }
            // The places by number: where another number was read from its digits, a number known from elsewhere is still to be found.
            val placed = HashMap<String, BitSet>()
            for ((match, at) in text.build().idNumbers()) {
                add(match.kind, match.value, match.shown, match.sure, at)
                at.forEach(placed.getOrPut(match.value) { BitSet() }::set)
                // The PAN inside a GSTIN is given the GSTIN's places.
                if (match.kind == IdKind.GSTIN) at.forEach(placed.getOrPut(match.value.substring(2, 12)) { BitSet() }::set)
            }
            val whole = said.toString()
            if (!mayHold(whole)) return
            texts[index] = IdText(whole, placed.mapValues { (_, own) ->
                BitSet().apply { for (k in whole.indices) if (saidBy[k] >= 0 && own[saidBy[k]]) set(k) }
            })
        }
    }

    /**
     * [line] (null between two words) without the spaces that take no room: a space whose place the
     * next glyph starts at. Chromium writes a character that shows nothing (a soft hyphen inside a
     * word, a zero-width space or joiner) as its font's space, with the character in an /ActualText
     * span text extraction doesn't read, and moves back over it: read as a space, it split the word,
     * which was then not found. A space the next glyph merely comes before or after, as where a line
     * is drawn from right to left, stays.
     */
    internal fun withoutUnseenSpaces(line: List<TextPosition?>): List<TextPosition?> = line.filterIndexed { i, glyph ->
        val next = line.getOrNull(i + 1)
        val unicode = glyph?.unicode
        if (glyph == null || next == null || unicode.isNullOrEmpty() || !unicode.all(Char::isWhitespace) || glyph.widthDirAdj <= 0f || next.dir != glyph.dir) {
            return@filterIndexed true
        }
        abs(next.xDirAdj - glyph.xDirAdj) > 0.1f * glyph.widthDirAdj || abs(next.yDirAdj - glyph.yDirAdj) > 0.1f * glyph.widthDirAdj
    }

    /**
     * [line]'s glyphs, given left to right as drawn (null between two words), in the order they are
     * read, each with whether it is in right-to-left text and so drawn as the mirror image of what
     * it says, as a bracket is. A line with no right-to-left letters stays as it is. Otherwise, as
     * PDFBox reads a word, the text as drawn is put through the Unicode bidirectional algorithm,
     * which, applied to text in the order it is drawn, turns it back into the order it is read; for
     * the whole line, so that the words of a phrase are in order too. A glyph moves as a whole, so
     * one that reads as several letters (a ligature) keeps them in order.
     */
    internal fun readingOrder(line: List<TextPosition?>): List<Pair<TextPosition?, Boolean>> {
        val drawn = StringBuilder()
        val starts = IntArray(line.size)
        for ((i, glyph) in line.withIndex()) {
            starts[i] = drawn.length
            // A word break is a space, and a glyph that reads as nothing an object (a neutral).
            drawn.append(if (glyph == null) " " else glyph.unicode?.takeIf { it.isNotEmpty() } ?: OBJECT_CHARACTER)
        }
        // All one paragraph.
        for (i in drawn.indices) if (Character.getDirectionality(drawn[i]) == Character.DIRECTIONALITY_PARAGRAPH_SEPARATOR) drawn[i] = ' '
        val chars = drawn.toString().toCharArray()
        if (!Bidi.requiresBidi(chars, 0, chars.size)) return line.map { it to false }
        val bidi = Bidi(drawn.toString(), Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
        val levels = ByteArray(line.size) { bidi.getLevelAt(starts[it]).toByte() }
        val order = Array<Any>(line.size) { it }
        Bidi.reorderVisually(levels, 0, order, 0, order.size)
        return order.map { (it as Int).let { i -> line[i] to (levels[i].toInt() and 1 == 1) } }
    }

    /**
     * Whether [unicode], what text extraction read a glyph as, is letters. Text extraction leaves
     * out a composite font's glyph that reads as nothing (no ToUnicode map, no CJK encoding or
     * character collection PDFBox has a table for): that one never gets here. It reads a simple
     * font's glyph it has no name for as the character with its code, as viewers do, which often
     * is right: only a control code, no character at all, counts as unread. One that reads as a
     * space (a tab, a line break) counts as read here, as a PDF may map a glyph to it; Find text
     * also lists a glyph text extraction read so only for its code (see Finder.processTextPosition).
     * Neither is a glyph read that the PDF maps to U+FFFD, "no character": a rare Chinese
     * character the CJK tables can't name, for one.
     */
    internal fun readable(unicode: String): Boolean =
        unicode.none { it == '\uFFFD' || Character.isISOControl(it) && !it.isWhitespace() }

    /** U+FFFC, which stands for an object in text. */
    internal val OBJECT_CHARACTER = Char(0xFFFC).toString()

    /** [text] with each character that has a mirror image (a bracket, say) turned into it. */
    internal fun mirror(text: String): String = buildString {
        var i = 0
        while (i < text.length) {
            val c = text.codePointAt(i)
            appendCodePoint(UCharacter.getMirror(c))
            i += Character.charCount(c)
        }
    }

    /**
     * Where [glyph] is drawn on the page as shown: from its font's descent to its ascent, along its
     * advance, turned with the text and with the page. A glyph of vertical writing (a font written
     * down the page) gets its own cell: its width across, and its step down the line.
     */
    internal fun glyphBox(glyph: TextPosition, frame: PageFrame): GlyphBox? {
        // Text extraction measures from the crop box's corner, in the page's own directions.
        val trm = glyph.textMatrix
        val startX = trm.translateX
        val startY = trm.translateY
        val font = glyph.font
        val code = glyph.characterCodes?.firstOrNull()
        val vertical = font != null && code != null && font.isVertical
        // One unit up in text space: the text's own "up", its size included.
        val upX = trm.shearX
        val upY = trm.scaleY
        val endX: Float
        val endY: Float
        val ascent: Float
        val descent: Float
        if (vertical) {
            // Written down the page: text extraction's end is not the glyph's (it lies to the right
            // and a line down). The glyph's cell is its width across, from the top of its line step
            // (the text position is its width's left end, down from there by the position vector)
            // to the bottom of it (the displacement, which points down). A width or a step of
            // nothing would leave the letter uncovered: one em stands in.
            val width = (try { font.getWidth(code) / 1000f } catch (_: IOException) { 1f }).takeIf { it > 0f } ?: 1f
            val top = -font.getPositionVector(code).y
            val step = (try { font.getDisplacement(code).y } catch (_: IOException) { -1f }).takeIf { it != 0f } ?: -1f
            endX = startX + trm.scaleX * width
            endY = startY + trm.shearY * width
            ascent = top
            descent = top + step
        } else {
            endX = glyph.endX
            endY = glyph.endY
            val extent = fontExtent(glyph)
            ascent = extent.first
            descent = extent.second
        }
        fun shown(x: Float, y: Float): Pair<Float, Float> {
            val (shownX, shownY) = frame.toShown(x + frame.left, y + frame.bottom)
            return shownX to frame.shownHeight - shownY
        }
        val points = listOf(
            startX + upX * descent to startY + upY * descent, endX + upX * descent to endY + upY * descent,
            startX + upX * ascent to startY + upY * ascent, endX + upX * ascent to endY + upY * ascent,
        ).map { (x, y) -> shown(x, y) }
        if (points.any { !it.first.isFinite() || !it.second.isFinite() }) return null
        // Whether the line runs across the page as shown, from the direction of the advance (or of "up").
        val (startShownX, startShownY) = points[0]
        val (endShownX, endShownY) = points[1]
        val (topShownX, topShownY) = points[2]
        val dx = endShownX - startShownX
        val dy = endShownY - startShownY
        val across = when {
            // A line of vertical writing runs along "up".
            vertical -> abs(topShownX - startShownX) >= abs(topShownY - startShownY)
            dx != 0f || dy != 0f -> abs(dx) >= abs(dy)
            else -> abs(topShownY - startShownY) >= abs(topShownX - startShownX)
        }
        // Whether it also runs left to right and level, from its text's own baseline (a slanted "up", as
        // synthetic italics have, doesn't count), or without one from its advance: not tilted, not upside
        // down. Not from the advance first: text extraction's start is raised by a text rise (a
        // superscript set with Ts) and its end isn't, so a narrow raised digit's advance looks steep.
        val (baseX, baseY) = shown(startX + trm.scaleX, startY + trm.shearY)
        val (originX, originY) = shown(startX, startY)
        val bx = baseX - originX
        val by = baseY - originY
        val level = when {
            vertical -> across
            bx.isFinite() && by.isFinite() && (bx != 0f || by != 0f) -> isLevel(bx, by)
            dx != 0f || dy != 0f -> across && isLevel(dx, dy)
            else -> across
        }
        return GlyphBox(points.minOf { it.first }, points.minOf { it.second }, points.maxOf { it.first }, points.maxOf { it.second }, across, level)
    }

    /** Whether a line running [dx], [dy] on the page as shown (y down) runs left to right within [LEVEL_SLOPE] of level. */
    private fun isLevel(dx: Float, dy: Float): Boolean = dx > 0f && abs(dy) <= LEVEL_SLOPE * dx

    /**
     * How far the glyph's font reaches above and below the baseline, in text space (ems): the higher
     * of its ascent and its bounding box's top, so accents on capitals are covered, and the lower of
     * its descent and its bounding box's bottom. Values out of reason give way to typical ones.
     *
     * The font descriptor's measures and box are in thousandths of an em whatever the font
     * program's own matrix says: LibreOffice embeds an OpenType font as Type 1 with a matrix of
     * 1/2048, and scaled by that, the box of a match ended below the tops of its capitals. A box
     * PDFBox takes from the program itself is in the program's units, and a Type 3 font's are all in
     * its own glyph space: those go by the font's matrix.
     */
    private fun fontExtent(glyph: TextPosition): Pair<Float, Float> {
        val font = glyph.font ?: return 1f to -0.3f
        val own = try { font.fontMatrix.scaleY } catch (_: Exception) { 0.001f }
        val described = if (font is PDType3Font) own else 0.001f
        val descriptor = font.fontDescriptor
        // As PDFBox takes it: the descriptor's box, unless it is all zeros.
        val box = descriptor?.fontBoundingBox?.takeIf { it.lowerLeftX != 0f || it.lowerLeftY != 0f || it.upperRightX != 0f || it.upperRightY != 0f }
            ?.let { it.lowerLeftY * described to it.upperRightY * described }
            ?: try { font.boundingBox?.let { it.lowerLeftY * own to it.upperRightY * own } } catch (_: Exception) { null }
        val ascent = listOfNotNull(descriptor?.ascent?.times(described), box?.second).filter { it in 0.5f..1.3f }.maxOrNull() ?: 1f
        val descent = listOfNotNull(descriptor?.descent?.times(described), box?.first).filter { it in -0.5f..-0.05f }.minOrNull() ?: -0.3f
        return ascent to descent
    }

    // ---- Redacting ----

    /**
     * Replaces each page with [boxes] by a picture of it, drawn from [view] (the copy the preview
     * showed), with the boxes black, then removes what could leak the hidden content, the letters
     * only those pages showed in the fonts they share with pages that stay too (see FontCleanup).
     * Pages that would keep some of it out of sight become pictures too (see [keepingHidden]), and
     * with [everyPage] every page does: nothing of what the PDF was made of then stays in the file,
     * whatever a page without boxes could still have told of the others.
     * [searched] is what Find text looked for: the form fields that hold it go too, once no page
     * that stays shows them (see [dropFieldsHolding]).
     *
     * A page tree may list one page object twice: two pages on the screen, one in the file, which
     * becomes one picture. Its boxes are those drawn on it wherever it is listed; otherwise the
     * picture made last would replace the other, and with it the other's boxes.
     *
     * Returns how many fonts the pages that stay share with those now pictures still number their
     * letters, or order their glyphs, as the document first showed them, an order that tells
     * something of the pictures' text: those that couldn't be numbered again beyond doubt (see
     * FontCleanup.tells and FontRenumbering). 0 for most PDFs.
     */
    fun redact(doc: PDDocument, view: File, boxes: List<RedactBox>, searched: List<String>, everyPage: Boolean = false, check: () -> Unit): Int {
        val byPage = HashMap(boxes.groupBy { it.page })
        require(byPage.isNotEmpty() && byPage.keys.all { it in 0 until doc.numberOfPages })
        val listed = IdentityHashMap<COSDictionary, MutableList<Int>>()
        doc.pages.forEachIndexed { index, page -> listed.getOrPut(page.cosObject) { ArrayList() } += index }
        for (indices in listed.values) {
            val all = indices.flatMap { byPage[it].orEmpty() }
            if (indices.size < 2 || all.isEmpty()) continue
            for (index in indices) byPage[index] = all.map { it.copy(page = index) }
        }
        // Pages that would keep out of sight what the boxes hide become pictures too, without boxes.
        val pictured = (if (everyPage) (0 until doc.numberOfPages).toSet() else byPage.keys + keepingHidden(doc, byPage, check)).toSortedSet()
        val redactedPages = identitySet<COSBase>()
        val removedAnnotations = identitySet<COSBase>()
        val drawnThere = identitySet<COSBase>()
        for (index in pictured) {
            check()
            val page = doc.getPage(index)
            if (index in byPage) redactedPages += page.cosObject
            page.cosObject.getCOSArray(COSName.ANNOTS)?.forEach { (it.resolve() as? COSDictionary)?.let(removedAnnotations::add) }
            XObjectCleanup.drawnBy(page, drawnThere)
            XObjectCleanup.listedBy(page, drawnThere)
        }

        // Fonts the pages that become pictures share with pages that stay forget the letters only
        // they showed, while those pages still have their text (the pictures come from [view]). A
        // page listed twice becomes a picture wherever it is listed.
        val going = identitySet<COSBase>().apply { pictured.forEach { add(doc.getPage(it).cosObject) } }
        val pages = doc.pages.toList()
        // Also when every page becomes a picture: a font the pages showed text with can stay in the
        // file through the form's default resources (/AcroForm /DR, kept for a field no page shows),
        // and is emptied then.
        val fontsTelling = FontCleanup.forget(doc, pages.filter { it.cosObject !in going }, pages.filter { it.cosObject in going }, renumber = true, check = check)

        ParcelFileDescriptor.open(view, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount != doc.numberOfPages) throw IOException("The copy has ${renderer.pageCount} pages, not ${doc.numberOfPages}")
                val replaced = identitySet<COSBase>()
                for (index in pictured) {
                    check()
                    val page = doc.getPage(index)
                    // Listed twice, and a picture already.
                    if (!replaced.add(page.cosObject)) continue
                    replaceWithPicture(doc, page, renderer, index, byPage[index].orEmpty(), check)
                }
            }
        }

        // Images and forms that only the pages now pictures drew must not stay behind, as they
        // would where pages share one list of resources: they are emptied in place. So are the
        // shadings and the named lists of marked content those pages had and no page that stays names.
        XObjectCleanup.emptyUnused(doc, drawnThere, (0 until doc.numberOfPages).filter { it !in pictured }.map(doc::getPage), check)

        check()
        removeLeaks(doc, redactedPages, removedAnnotations, searched)
        return fontsTelling
    }

    /**
     * The pages without boxes that would keep, out of sight, something the boxes hide: they draw a
     * content stream of a page with boxes, or an image or form a box covers part of, but don't
     * show the part under the box, which would then stay in the file. A scanned spread split into
     * two pages is like that when each page draws the whole scan and its crop box shows one half.
     * Those pages become pictures too, of what they show. When a page without boxes shows that
     * part, as with a logo or a header every page draws, it is there for all to see: it stays in
     * the file through that page anyway, so no page becomes a picture because of it.
     *
     * So it is with a form field a box covers where a page shows it: the field keeps its value for
     * its other boxes too (a name filled in once and repeated on each page). A page without boxes
     * that has one of those and doesn't show it (a hidden one, or one outside what the page shows)
     * would keep the value in the file with nothing to draw a box on, and becomes a picture too;
     * unless some page without boxes shows the field, where it is the user's to box.
     *
     * And so it is with scans that share a table of shapes (JBIG2 keeps each letter's shape once, and
     * a table of them can serve many pages: /JBIG2Globals). The table holds the shapes of a page
     * with boxes among those of the others, under the boxes too, and stays as long as one scan
     * uses it. Which shapes are whose can't be told without reading the scans, so every page
     * without boxes that can draw a scan with such a table becomes a picture too, also where its
     * scan has a copy of the table of its own (the same bytes in another object: the parts of a
     * split PDF merged again each bring theirs).
     */
    private fun keepingHidden(doc: PDDocument, byPage: Map<Int, List<RedactBox>>, check: () -> Unit): Set<Int> {
        // What the boxes hide: in the page's own coordinates, for each content stream that drew it…
        val inStreams = IdentityHashMap<COSBase, MutableList<Hidden>>()
        // …and in their own space, for the images and forms under them.
        val inXObjects = IdentityHashMap<COSBase, MutableList<Hidden>>()
        // …and the form fields with a value that a box covers where a page shows them.
        val boxedFields = identitySet<COSDictionary>()
        val fieldKeptBy = IdentityHashMap<COSDictionary, MutableSet<Int>>()
        val fieldShown = identitySet<COSDictionary>()
        // …and the tables of shapes their scans share with other pages' scans.
        val tables = identitySet<COSBase>()
        // A damaged PDF may list a widget among a field's /Kids without the widget naming the field (/Parent).
        val listedUnder = IdentityHashMap<COSDictionary, COSDictionary>()
        fun list(kids: COSArray?, field: COSDictionary?, depth: Int) {
            if (kids == null || depth > 32) return
            for (i in 0 until kids.size()) {
                val kid = kids.getObject(i) as? COSDictionary ?: continue
                if (field != null) { if (listedUnder.containsKey(kid)) continue; listedUnder[kid] = field }
                list(kid.getCOSArray(COSName.KIDS), kid, depth + 1)
            }
        }
        list(doc.documentCatalog.cosObject.getCOSDictionary(COSName.ACRO_FORM)?.getCOSArray(COSName.FIELDS), null, 0)
        fun fieldsOf(widget: COSDictionary): Sequence<COSDictionary> =
            generateSequence(widget) { it.getDictionaryObject(COSName.PARENT) as? COSDictionary ?: listedUnder[it] }.take(32)
        // An empty text, or a list of none, is no value: nothing of it would stay out of sight.
        fun valued(field: COSDictionary) = field !is COSStream && listOf(COSName.V, COSName.getPDFName("RV")).any { key ->
            field.getDictionaryObject(key).let { it != null && (it as? COSString)?.string != "" && (it as? COSArray)?.size() != 0 }
        }
        for ((index, boxes) in byPage) {
            check()
            val page = doc.getPage(index)
            val frame = page.shownFrame()
            val areas = boxes.map { box ->
                Flattening.pageArea(frame.matrix, box.left * frame.shownWidth, (1 - box.bottom) * frame.shownHeight, box.width * frame.shownWidth, box.height * frame.shownHeight)
            }
            for (stream in FontCleanup.contentsOf(page.cosObject)) inStreams.getOrPut(stream) { ArrayList() } += areas.map(::Hidden)
            shapeTables(page, tables)
            for (widget in widgetsOf(page)) {
                if (widget.getInt(COSName.F, 0) and (HIDDEN or NO_VIEW) != 0) continue
                val rect = rectOf(widget) ?: continue
                if (areas.none { Areas.intersection(it, rect) != null }) continue
                fieldsOf(widget).filterTo(boxedFields, ::valued)
            }
            for (placement in XObjectCleanup.placements(page).orEmpty()) {
                val inverse = Areas.inverted(placement.matrix) ?: continue
                val drawn = shownPart(Areas.mapped(placement.matrix, placement.extent), placement.clip) ?: continue
                for (area in areas) {
                    val covered = Areas.intersection(area, drawn) ?: continue
                    val own = Areas.intersection(Areas.mapped(inverse, covered), placement.extent) ?: continue
                    inXObjects.getOrPut(placement.xobject) { ArrayList() } += Hidden(own)
                }
            }
        }
        // For each page without boxes, what it keeps out of sight; and what some page shows.
        val keptBy = HashMap<Int, List<Hidden>>()
        val shown = identitySet<Hidden>()
        val reaches = IdentityHashMap<COSBase, Boolean>()
        val sharing = HashSet<Int>()
        val tableKeys = IdentityHashMap<COSBase, String?>()
        val boxedTables = tables.mapNotNullTo(HashSet()) { tableKey(it, tableKeys) }
        fun boxedTable(table: COSBase) = table in tables || tableKey(table, tableKeys)?.let(boxedTables::contains) == true
        for (index in 0 until doc.numberOfPages) {
            if (index in byPage) continue
            check()
            val page = doc.getPage(index)
            if (tables.isNotEmpty() && identitySet<COSBase>().also { shapeTables(page, it) }.any(::boxedTable)) sharing += index
            val crop = page.cropBox.let { floatArrayOf(it.lowerLeftX, it.lowerLeftY, it.upperRightX, it.upperRightY) }
            fun shows(area: FloatArray, clip: FloatArray?) = shownPart(crop, clip)?.let { Areas.inside(area, it, SLACK) } == true
            val kept = ArrayList<Hidden>()
            for (stream in FontCleanup.contentsOf(page.cosObject)) {
                for (part in inStreams[stream].orEmpty()) if (shows(part.area, null)) shown += part else kept += part
            }
            // A page whose content can't be read is left as it is.
            val drawnHere = ArrayList<XObjectCleanup.Placement>()
            if (inXObjects.isNotEmpty() && XObjectCleanup.mayDraw(page, inXObjects.keys, reaches)) {
                XObjectCleanup.placements(page)?.filterTo(drawnHere) { it.xobject in inXObjects }
            }
            // Its annotations' appearances draw them too, where they show; and a hidden annotation, or
            // a look not shown, keeps them out of sight as well, since they'd stay in the file for it.
            val unseen = identitySet<COSBase>()
            if (inXObjects.isNotEmpty()) drawnHere += XObjectCleanup.annotationPlacements(page, inXObjects.keys, unseen)
            for (xobject in drawnHere.mapTo(identitySet()) { it.xobject }.also { it += unseen }) {
                for (part in inXObjects.getValue(xobject)) {
                    val showing = drawnHere.any { it.xobject === xobject && shows(Areas.mapped(it.matrix, part.area), it.clip) }
                    if (showing) shown += part else kept += part
                }
            }
            if (kept.isNotEmpty()) keptBy[index] = kept
            if (boxedFields.isEmpty()) continue
            for (widget in widgetsOf(page)) {
                val held = fieldsOf(widget).filter { it in boxedFields }.toList()
                if (held.isEmpty()) continue
                val rect = rectOf(widget)
                val showsIt = widget.getInt(COSName.F, 0) and (HIDDEN or NO_VIEW) == 0 && rect != null && Areas.inside(rect, crop, SLACK)
                if (showsIt) fieldShown += held else for (field in held) fieldKeptBy.getOrPut(field) { TreeSet() } += index
            }
        }
        return keptBy.filterValues { parts -> parts.any { it !in shown } }.keys + fieldKeptBy.filterKeys { it !in fieldShown }.values.flatten() + sharing
    }

    /**
     * Adds to [into] the tables of shapes (/JBIG2Globals) of the scans [page] can draw: those in
     * its list of resources and in all that list leads to (forms, patterns, fonts, soft masks),
     * and in the looks of its comments. A scan a page lists and doesn't draw counts too: it stays
     * in the file for that page, and its table with it.
     */
    private fun shapeTables(page: PDPage, into: MutableSet<COSBase>) {
        val seen = identitySet<COSBase>()
        val pending = ArrayDeque<COSBase>()
        page.resources?.cosObject?.let(pending::add)
        page.cosObject.getCOSArray(COSName.ANNOTS)?.forEach { item ->
            (item.resolve() as? COSDictionary)?.getDictionaryObject(COSName.AP)?.let(pending::add)
        }
        while (pending.isNotEmpty()) {
            val item = pending.removeLast().resolve() ?: continue
            when (item) {
                is COSArray -> if (seen.add(item)) for (i in 0 until item.size()) item.get(i)?.let(pending::add)
                is COSDictionary -> {
                    // A page or the tree above it is another page's business (a comment's look can name its page).
                    if (!seen.add(item) || item.getCOSName(COSName.TYPE).let { it == COSName.PAGE || it == COSName.PAGES || it == COSName.CATALOG }) continue
                    if (item is COSStream) {
                        val parms = item.getDictionaryObject(COSName.DECODE_PARMS, COSName.DP)
                        for (one in if (parms is COSArray) (0 until parms.size()).map(parms::getObject) else listOf(parms)) {
                            ((one as? COSDictionary)?.getDictionaryObject(COSName.JBIG2_GLOBALS) as? COSStream)?.let(into::add)
                        }
                    }
                    for (value in item.values) pending += value
                }
                else -> Unit
            }
        }
    }

    /**
     * What a table of shapes holds, to know a copy of it under another object: its filter and a
     * hash of its bytes as stored; null where they can't be read. [keys] keeps each answer.
     */
    private fun tableKey(table: COSBase, keys: MutableMap<COSBase, String?>): String? {
        if (keys.containsKey(table)) return keys[table]
        val key = try {
            (table as? COSStream)?.let { stream ->
                val digest = MessageDigest.getInstance("SHA-256")
                stream.createRawInputStream().use { input ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                "${stream.getDictionaryObject(COSName.FILTER)} ${digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }}"
            }
        } catch (_: Exception) {
            null
        }
        keys[table] = key
        return key
    }

    /** The form fields' boxes among [page]'s annotations. */
    private fun widgetsOf(page: PDPage): List<COSDictionary> =
        page.cosObject.getCOSArray(COSName.ANNOTS)?.mapNotNull { item -> (item.resolve() as? COSDictionary)?.takeIf { it.getCOSName(COSName.SUBTYPE) == COSName.WIDGET } }.orEmpty()

    /** Where [widget] is on its page (left, bottom, right, top); null when it says nowhere, or takes no room. */
    private fun rectOf(widget: COSDictionary): FloatArray? {
        val r = widget.getCOSArray(COSName.RECT)?.takeIf { it.size() == 4 && (0 until 4).all { i -> it.getObject(i) is COSNumber } }?.toFloatArray() ?: return null
        val rect = floatArrayOf(minOf(r[0], r[2]), minOf(r[1], r[3]), maxOf(r[0], r[2]), maxOf(r[1], r[3]))
        return rect.takeIf { it[2] > it[0] && it[3] > it[1] }
    }

    /** Part of a content stream, image or form a box hides, as [area]; each is one object, told apart by identity. */
    private class Hidden(val area: FloatArray)

    /** What of [area] the forms it is drawn in let show, if they cut it to [clip]; null for nothing. */
    private fun shownPart(area: FloatArray, clip: FloatArray?): FloatArray? = if (clip == null) area else Areas.intersection(area, clip)

    /** Draws page [index] from [renderer] with [boxes] in black, and makes that picture the page's only content. */
    private fun replaceWithPicture(doc: PDDocument, page: PDPage, renderer: PdfRenderer, index: Int, boxes: List<RedactBox>, check: () -> Unit) {
        val frame = page.shownFrame()
        val (width, height) = Redaction.pixelSize(frame.shownWidth, frame.shownHeight)
        val bitmap = createBitmap(width, height)
        val image = try {
            bitmap.eraseColor(Color.WHITE)
            // Exactly as big as the page is, so the boxes, placed on the page itself, are over what they hide.
            renderer.openPage(index).use { PageRendering.render(it, bitmap, frame.shownWidth, frame.shownHeight) }
            check()
            // Without smoothing, every pixel a box touches is fully black.
            val black = Paint().apply {
                color = Color.BLACK
                style = Paint.Style.FILL
            }
            val canvas = Canvas(bitmap)
            for (box in boxes) {
                val (left, top, right, bottom) = Redaction.pixelBounds(box, width, height).toList()
                canvas.drawRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), black)
            }
            encode(doc, bitmap, check)
        } finally {
            bitmap.recycle()
        }
        check()

        // Only the page's size and turn stay; everything else it had goes with its content.
        val cos = page.cosObject
        val media = page.mediaBox
        val crop = page.cropBox
        val rotation = page.rotation
        val kept = KEPT_PAGE_KEYS.mapNotNull { key -> cos.getItem(key)?.let { key to it } }
        cos.clear()
        for ((key, value) in kept) cos.setItem(key, value)
        page.mediaBox = media
        page.cropBox = crop
        page.rotation = rotation
        page.resources = PDResources()
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.OVERWRITE, true).use { content ->
            val m = frame.matrix
            content.transform(Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
            content.drawImage(image, 0f, 0f, frame.shownWidth, frame.shownHeight)
        }
    }

    /**
     * The picture as a PDF image: lossless, in grey when it has no colour, unless a JPEG is much
     * smaller (a photo or a scan), which then stands in at high quality.
     */
    internal fun encode(doc: PDDocument, bitmap: Bitmap, check: () -> Unit): PDImageXObject {
        val width = bitmap.width
        val height = bitmap.height
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }.toByteArray()
        check()
        val pixels = PageLooks.pixels(bitmap)
        val gray = RasterEncoder.isGray(pixels, check)
        val lossless = CappedBuffer((jpeg.size * LOSSLESS_ALLOWANCE).toInt())
        val fits = try {
            RasterEncoder.writeFlate(pixels, gray, lossless, check)
            true
        } catch (_: CappedBuffer.Full) {
            false
        }
        if (!fits) return PDImageXObject(doc, ByteArrayInputStream(jpeg), COSName.DCT_DECODE, width, height, 8, PDDeviceRGB.INSTANCE)
        return PDImageXObject(doc, lossless.reader(), COSName.FLATE_DECODE, width, height, 8, if (gray) PDDeviceGray.INSTANCE else PDDeviceRGB.INSTANCE).apply {
            cosObject.setItem(
                COSName.DECODE_PARMS,
                COSDictionary().apply {
                    setInt(COSName.PREDICTOR, 15)
                    setInt(COSName.COLORS, if (gray) 1 else 3)
                    setInt(COSName.BITS_PER_COMPONENT, 8)
                    setInt(COSName.COLUMNS, width)
                },
            )
        }
    }

    /** A byte buffer that gives up once it would hold more than [capacity] bytes. */
    private class CappedBuffer(private val capacity: Int) : ByteArrayOutputStream() {
        class Full : IOException("Bigger than allowed")

        override fun write(b: Int) {
            if (count + 1 > capacity) throw Full()
            super.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (count + len > capacity) throw Full()
            super.write(b, off, len)
        }

        fun reader() = ByteArrayInputStream(buf, 0, count)
    }

    // ---- What else could leak ----

    /**
     * Removes what could still hold the hidden content once the redacted pages are pictures:
     * - the document's information (title, author, …) and XMP metadata, which often repeat its text;
     * - bookmarks, whose titles can name what was hidden, and the tags (structure tree) for screen
     *   readers, which keep copies of the text, alternate text and ActualText;
     * - form fields whose only places were on redacted pages, with their values, also where the
     *   form's own list doesn't lead to them (see [withBareFields]), and XFA form data; and those
     *   that hold what was [searched] for and that no page that stays shows;
     * - what digital signatures, which no longer match, say of their signers;
     * - named destinations that lead to redacted pages, whose names can repeat their headings,
     *   also where a link on a page that stays jumps to one by its name;
     * - attached files, JavaScript, applications' private data (PieceInfo, where some apps keep a
     *   whole editable copy), article threads, XMP metadata of pages, and page actions;
     * - the pop-ups of annotations that were removed, and what else on other pages points at them;
     * - everything else the catalog and the trailer hold that isn't needed to show the pages (see
     *   [KEPT_CATALOG_KEYS]), the PDF's own number (/ID) among it, which gets a new, random one;
     * - the names of layers, of the places links jump to, and the words before page numbers (see NameCleanup);
     * - what form fields with no place on any page hold: nobody sees them, so no box could cover them;
     * - pages another app cut out that something still led to, and lists of resources on the page
     *   tree that no page that stays takes anything from (see [Leftovers]).
     * The annotations and fields that go are emptied where they are, so that nothing that still
     * refers to one keeps what it held; so are the tags and the articles, which a link on a page
     * that stays may lead to. The pages without boxes otherwise stay as they were, links and form
     * fields included.
     */
    private fun removeLeaks(doc: PDDocument, redactedPages: Set<COSBase>, removedAnnotations: Set<COSBase>, searched: List<String>) {
        // Of the trailer only what leads to the PDF itself stays (and how it is locked, which saving
        // takes off): the document information goes, and so does the PDF's own number (/ID), by
        // which the redacted PDF could be told to come from the original. It gets a random one.
        val trailer = doc.document.trailer
        for (key in trailer.keySet().toList()) if (key != COSName.ROOT && key != COSName.ENCRYPT) trailer.removeItem(key)
        trailer.setItem(COSName.ID, DocumentInfo.randomId())
        val catalog = doc.documentCatalog.cosObject
        // The tags and the articles are emptied where they are: a link on a page that stays can lead to them still.
        Leftovers.emptyTags(catalog.getDictionaryObject(COSName.STRUCT_TREE_ROOT))
        Leftovers.emptyThreads(catalog.getDictionaryObject(COSName.THREADS))
        for (key in catalog.keySet().toList()) if (key !in KEPT_CATALOG_KEYS) catalog.removeItem(key)
        when (catalog.getCOSName(COSName.PAGE_MODE)) {
            COSName.getPDFName("UseOutlines"), COSName.getPDFName("UseAttachments") -> catalog.removeItem(COSName.PAGE_MODE)
            else -> Unit
        }
        // A destination stays; an action (perhaps JavaScript) goes, and so does a destination by its name.
        if (catalog.getDictionaryObject(COSName.OPEN_ACTION) !is COSArray) catalog.removeItem(COSName.OPEN_ACTION)
        // The pages may hang under a node that isn't the catalog's (another app cut pages out by
        // pointing the catalog further down): what they take from above (size, turn, resources) is
        // set on the catalog's node, which then has nothing above it. The rest of the old tree goes.
        (catalog.getDictionaryObject(COSName.PAGES) as? COSDictionary)?.let { root ->
            var above = root.getDictionaryObject(COSName.PARENT) as? COSDictionary
            var depth = 0
            while (above != null && depth++ < 64) {
                for (key in INHERITED_PAGE_KEYS) if (!root.containsKey(key)) above.getItem(key)?.let { root.setItem(key, it) }
                above = above.getDictionaryObject(COSName.PARENT) as? COSDictionary
            }
            root.removeItem(COSName.PARENT)
        }
        NameCleanup.forget(doc)

        // The pages, and the tree that lists them: a destination that names a page as its target
        // and leads to none of these leads to a page another app cut out, which goes (see [Leftovers.sweep]).
        val listed = Leftovers.pageTree(catalog.getDictionaryObject(COSName.PAGES))
        for (page in doc.pages) listed += page.cosObject
        val inOrder = doc.pages.map { it.cosObject }
        // The page a destination leads to, where that is one that went: a page now a picture, or one
        // another app cut out (then null is its page here). A few apps give the page as its number.
        fun targetOf(destination: COSBase?): COSBase? = when (val d = destination?.resolve()) {
            is COSArray -> d
            is COSDictionary -> d.getDictionaryObject(COSName.D) as? COSArray
            else -> null
        }?.takeIf { it.size() > 0 }?.getObject(0)?.let { if (it is COSNumber) inOrder.getOrNull(it.intValue()) else it }
        fun leadsToRedactedPage(destination: COSBase?): Boolean {
            val page = targetOf(destination) ?: return false
            return page in redactedPages || page is COSDictionary && page !in listed
        }
        // The names of the destinations that go, each with the page it led to, if that is still one:
        // a link on a page that stays may jump to one by its name, which can repeat a heading of the
        // redacted page. It then jumps to the page itself (see [Leftovers.sweep]).
        val renamed = Leftovers.Renamed(redactedPages)
        // Only named destinations stay of the name trees: attached files and scripts go.
        val names = catalog.getCOSDictionary(COSName.NAMES)
        val dests = names?.getDictionaryObject(COSName.DESTS) as? COSDictionary
        if (dests != null) {
            pruneNameTree(dests, identitySet()) { name, destination ->
                leadsToRedactedPage(destination).also { goes -> if (goes && name is COSString) renamed.strings[name.string] = targetOf(destination).takeIf { it in redactedPages } }
            }
            catalog.setItem(COSName.NAMES, COSDictionary().apply { setItem(COSName.DESTS, dests) })
        } else {
            catalog.removeItem(COSName.NAMES)
        }
        (catalog.getDictionaryObject(COSName.DESTS) as? COSDictionary)?.let { old ->
            for (key in old.keySet().toList()) {
                val destination = old.getItem(key)
                if (!leadsToRedactedPage(destination)) continue
                renamed.names[key.name] = targetOf(destination).takeIf { it in redactedPages }
                old.removeItem(key)
            }
        }
        // Those that stay are named after nothing any more: a name is often the heading's own words.
        NameCleanup.renameDestinations(catalog, renamed)

        // What goes: the annotations of the pages now pictures (but one a page that stays lists too),
        // and the fields left with no place on a page. A field that a widget of a page that stays
        // belongs to (/Parent) has one, also where the field doesn't list that widget among its kids.
        val placed = identitySet<COSBase>()
        for (page in doc.pages) page.cosObject.getCOSArray(COSName.ANNOTS)?.forEach { (it.resolve() as? COSDictionary)?.let(placed::add) }
        val owners = identitySet<COSBase>()
        for (annotation in placed) {
            if (annotation is COSDictionary && annotation.getCOSName(COSName.SUBTYPE) == COSName.WIDGET) fieldOf(annotation).drop(1).forEach(owners::add)
        }
        // The page tree, which a broken widget may name as its field (/Parent): none of it is one.
        val tree = identitySet<COSBase>()
        catalog.getDictionaryObject(COSName.PAGES)?.let(tree::add)
        for (page in doc.pages) generateSequence(page.cosObject) { it.getDictionaryObject(COSName.PARENT) as? COSDictionary }.take(64).forEach(tree::add)
        val gone = withBareFields(removedAnnotations.filterIsInstance<COSDictionary>().filter { it !in placed && it !in owners }, placed, owners, tree)

        // The fields are walked from the form's own list and from the top field above each widget
        // the list doesn't lead to (see [fieldRoots]): a field with no place on any page may be
        // reached only through a widget of a page that stays.
        val unlisted = fieldRoots(doc, placed.toList() + removedAnnotations)
        val form = catalog.getCOSDictionary(COSName.ACRO_FORM)
        val fields = form?.getCOSArray(COSName.FIELDS)
        form?.removeItem(COSName.XFA)
        if (fields != null) pruneFields(fields, gone, identitySet())
        val widgets = identitySet<COSDictionary>().apply { placed.filterIsInstanceTo(this) }
        val walked = identitySet<COSDictionary>()
        for (roots in listOfNotNull(fields, unlisted)) {
            dropFieldsHolding(doc, roots, searched).filterTo(gone) { it !in placed && it !in owners }
            // A field with no place on any page is shown by none, and no box could be drawn over
            // it: it may hold what a redacted page showed (a value worked out from other fields,
            // a copy for a barcode). It keeps its name and its kind, and loses what it holds.
            // What only a widget's /Parent led to must be a field or a widget to be one (see [annotationOrField]).
            // A damaged list may name what is no field (a font, a stream): that stays as it is.
            walkFields(roots, widgets, walked) { field, _ ->
                val fieldLike = field !is COSStream && field.getCOSName(COSName.TYPE).let { it == null || it == COSName.ANNOT }
                // A field above others may have nothing but them (/Kids): in the form's own list it counts as one.
                val bareParent = roots === fields && !field.containsKey(COSName.SUBTYPE) && !field.containsKey(COSName.S) && field.getDictionaryObject(COSName.KIDS) is COSArray
                if (field !in owners && field !in tree && fieldLike && (annotationOrField(field) || bareParent)) {
                    for (key in field.keySet().toList()) if (key !in BARE_FIELD_KEYS) field.removeItem(key)
                }
            }
        }
        if (form != null) {
            if (fields == null || fields.size() == 0) {
                catalog.removeItem(COSName.ACRO_FORM)
            } else {
                // The calculation order mustn't keep removed fields alive.
                val remaining = identitySet<COSBase>()
                collectFields(fields, remaining, identitySet())
                form.getCOSArray(COSName.getPDFName("CO"))?.let { order ->
                    for (i in order.size() - 1 downTo 0) if (order.getObject(i) !in remaining) order.remove(i)
                }
                // A digital signature no longer matches anyway: what it says of the signer (name,
                // reason, place, certificate) goes, wherever its field is. The field stays, unsigned.
                for (field in remaining) {
                    if (field is COSDictionary && fieldType(field) == COSName.SIG) for (key in SIGNATURE_KEYS) field.removeItem(key)
                }
                form.removeItem(COSName.SIG_FLAGS)
            }
        }

        // A signature field the form doesn't list (a PDF may have no form at all, and the field only
        // as a widget on a page) no longer matches either: what it says of its signer goes as well.
        for (annotation in placed) {
            if (annotation !is COSDictionary || annotation.getCOSName(COSName.SUBTYPE) != COSName.WIDGET) continue
            for (field in fieldOf(annotation)) if (field !in tree && fieldType(field) == COSName.SIG) for (key in SIGNATURE_KEYS) field.removeItem(key)
        }

        // Attached files go from the pages that stay too; then nothing there may still lead to an
        // annotation that went: a pop-up, the window of one, goes with it, and a reply or a field
        // forgets it. Otherwise the annotation, and an attached file with it, would stay in the file.
        val kept = doc.pages.filter { it.cosObject !in redactedPages }
        for (page in kept) {
            val cos = page.cosObject
            for (key in REMOVED_PAGE_KEYS) cos.removeItem(key)
            val annotations = cos.getCOSArray(COSName.ANNOTS) ?: continue
            for (i in annotations.size() - 1 downTo 0) {
                val annotation = annotations.getObject(i) as? COSDictionary ?: continue
                if (annotation.getCOSName(COSName.SUBTYPE) == COSName.getPDFName("FileAttachment")) {
                    annotations.remove(i)
                    gone += annotation
                }
            }
        }
        val popups = ArrayList<COSDictionary>()
        for (page in kept) {
            val annotations = page.cosObject.getCOSArray(COSName.ANNOTS) ?: continue
            for (i in annotations.size() - 1 downTo 0) {
                val annotation = annotations.getObject(i) as? COSDictionary ?: continue
                if (annotation.getCOSName(COSName.SUBTYPE) == COSName.getPDFName("Popup") && annotation.getDictionaryObject(COSName.PARENT) in gone) {
                    annotations.remove(i)
                    popups += annotation
                    continue
                }
                annotation.removeItem(COSName.getPDFName("AF"))
                for (key in listOf(COSName.getPDFName("IRT"), COSName.PARENT, COSName.getPDFName("Popup"))) {
                    if (annotation.getDictionaryObject(key) in gone) annotation.removeItem(key)
                }
            }
        }

        // What went is emptied where it is, so that it holds nothing whatever else still leads to it:
        // a button on a page that stays that resets, sends or hides the fields it lists (/Fields, /T)
        // kept a field with its value and its look in the file, as did anything else that names one.
        // Such a list keeps its entry, now an empty dictionary: taken out, "reset these" could become
        // "reset all". What a page that stays still shows or has as a field, the page tree, and what
        // is no annotation or field however it is listed (see [annotationOrField]) are left as they are.
        val shown = identitySet<COSBase>().apply {
            addAll(owners)
            addAll(tree)
        }
        for (page in doc.pages) page.cosObject.getCOSArray(COSName.ANNOTS)?.forEach { it.resolve()?.let(shown::add) }
        for (item in gone.toList() + popups) {
            if (item is COSDictionary && item !in shown && annotationOrField(item)) item.clear()
        }

        // A list of resources on the page tree is for the pages below that have none of their own.
        // LibreOffice puts the one list of everything there too: with every page a picture, or each
        // with a list of its own, it would keep in the file what nothing draws any more.
        Leftovers.dropUnusedTreeResources(listed, kept.map { it.cosObject })
        // Last, through all that is left: what still leads to something that went (see [Leftovers.sweep]).
        // The base of the PDF's web links stays only while a link that stays needs it.
        if (!Leftovers.sweep(catalog, listed, renamed)) catalog.removeItem(COSName.URI)
    }

    /**
     * Whether [item], which a redacted page lists among its annotations or a field above one of them
     * leads to, is an annotation (a /Subtype the PDF standard names) or a form field (no /Subtype,
     * one of [FIELD_KEYS], and no /S, which an action or a tag has). A broken PDF may list
     * there what is none, such as a font, a layer or the form itself, which pages that stay use.
     */
    private fun annotationOrField(item: COSDictionary): Boolean {
        if (item is COSStream) return false
        val type = item.getCOSName(COSName.TYPE)
        if (type != null && type != COSName.ANNOT) return false
        val subtype = item.getCOSName(COSName.SUBTYPE)
        if (subtype != null) return subtype.name in ANNOTATION_SUBTYPES
        return item.getItem(COSName.SUBTYPE) == null && !item.containsKey(COSName.S) && FIELD_KEYS.any(item::containsKey)
    }

    /**
     * The annotations in [removed] (those of the pages now pictures) and the form fields that go
     * with them: each field above a removed widget that is left with no place on a page. The form's
     * own list (/AcroForm /Fields) needn't lead to such a field: a PDF whose pages were copied from
     * another often has no list at all, and the field is then reached through a widget of a page
     * that stays (/Parent, then /Kids). So the fields are walked up from the widgets, and each loses
     * the kids that went and those that lead nowhere. A field left with nothing, or with only
     * widgets that are on no page (their page was deleted before, and they show nothing), goes too,
     * with those widgets: its value was shown on the redacted pages only. [placed] are the
     * annotations of the pages that stay, and [owners] the fields their widgets belong to. The walk
     * stops at the page [tree], which a broken widget may name as its parent.
     */
    private fun withBareFields(removed: List<COSDictionary>, placed: Set<COSBase>, owners: Set<COSBase>, tree: Set<COSBase>): MutableSet<COSBase> {
        val gone = identitySet<COSBase>().apply { addAll(removed) }
        for (widget in removed) {
            if (widget.getCOSName(COSName.SUBTYPE) != COSName.WIDGET) continue
            var field = widget.getDictionaryObject(COSName.PARENT) as? COSDictionary
            var depth = 0
            while (field != null && field !in gone && field !in placed && field !in tree && depth++ < 32) {
                val kids = field.getCOSArray(COSName.KIDS) ?: break
                for (i in kids.size() - 1 downTo 0) {
                    val kid = kids.getObject(i) as? COSDictionary
                    if (kid == null || kid in gone) kids.remove(i)
                }
                val left = (0 until kids.size()).mapNotNull { kids.getObject(it) as? COSDictionary }
                // A kid with a name or kids of its own is a field, which may have a place elsewhere.
                if (field in owners || left.any { it in placed || it.containsKey(COSName.T) || it.containsKey(COSName.KIDS) }) break
                gone += field
                gone += left
                field = field.getDictionaryObject(COSName.PARENT) as? COSDictionary
            }
        }
        return gone
    }

    /** A form field's type (/FT), which it may inherit from the fields above it. */
    private fun fieldType(field: COSDictionary): COSName? =
        generateSequence(field) { it.getDictionaryObject(COSName.PARENT) as? COSDictionary }.take(32).firstNotNullOfOrNull { it.getCOSName(COSName.FT) }

    /**
     * Removes from a name tree the entries [drop] says to (given each name and what it names), in every node, and the nodes left
     * empty; the first and last names each node keeps in its /Limits are set again, so those of
     * removed entries don't stay there. Returns whether [node] is left empty.
     */
    private fun pruneNameTree(node: COSDictionary, seen: MutableSet<COSBase>, root: Boolean = true, drop: (COSBase?, COSBase?) -> Boolean): Boolean {
        if (!seen.add(node)) return false
        var first: COSBase? = null
        var last: COSBase? = null
        val pairs = node.getCOSArray(COSName.NAMES)
        if (pairs != null) {
            // A name left without what it names, at the end of a damaged list, goes: the pairs are
            // read from the front, as a viewer reads them.
            if (pairs.size() % 2 == 1) pairs.remove(pairs.size() - 1)
            var i = pairs.size() - 2
            while (i >= 0) {
                if (drop(pairs.getObject(i), pairs.get(i + 1))) {
                    pairs.remove(i + 1)
                    pairs.remove(i)
                }
                i -= 2
            }
            if (pairs.size() >= 2) {
                first = pairs.get(0)
                last = pairs.get(pairs.size() - 2)
            }
        }
        val kids = node.getCOSArray(COSName.KIDS)
        if (kids != null) {
            for (i in kids.size() - 1 downTo 0) {
                val kid = kids.getObject(i) as? COSDictionary ?: continue
                if (pruneNameTree(kid, seen, root = false, drop = drop)) kids.remove(i)
            }
            val limits = (0 until kids.size()).mapNotNull { (kids.getObject(it) as? COSDictionary)?.getCOSArray(COSName.LIMITS)?.takeIf { l -> l.size() == 2 } }
            if (first == null && limits.isNotEmpty()) {
                first = limits.first().get(0)
                last = limits.last().get(1)
            }
        }
        // The root has no /Limits.
        if (root || first == null || last == null) {
            node.removeItem(COSName.LIMITS)
        } else {
            node.setItem(COSName.LIMITS, COSArray().apply {
                add(first)
                add(last)
            })
        }
        return (pairs == null || pairs.size() == 0) && (kids == null || kids.size() == 0)
    }

    /**
     * Takes out of the form the fields under [kids] whose own text (see [fieldTexts]) has any of
     * [searched], and that no page that stays has a widget of: those whose widgets were all on pages
     * now pictures, and those with widgets on no page at all, which [pruneFields] leaves, as nothing
     * removed them. Their values go with them. Fields left with none under them go too. Those a
     * page that stays shows, the user left there. Returns the fields taken out, and all under them.
     */
    private fun dropFieldsHolding(doc: PDDocument, kids: COSArray, searched: List<String>): Set<COSBase> {
        val dropped = identitySet<COSBase>()
        val wanted = searched.map(PageText::normalize).filter { it.isNotEmpty() }
        if (wanted.isEmpty()) return dropped
        fun has(text: String) = PageText.normalize(text).let { t -> wanted.any { t.contains(it, ignoreCase = true) } }
        val onPages = identitySet<COSDictionary>()
        for (page in doc.pages) page.cosObject.getCOSArray(COSName.ANNOTS)?.forEach { (it.resolve() as? COSDictionary)?.let(onPages::add) }
        val doomed = identitySet<COSBase>()
        walkFields(kids, onPages) { field, _ -> if (fieldTexts(field).any(::has)) doomed += field }
        if (doomed.isNotEmpty()) pruneFields(kids, doomed, identitySet())
        for (field in doomed) {
            dropped += field
            (field as? COSDictionary)?.getCOSArray(COSName.KIDS)?.let { collectFields(it, dropped, identitySet<COSBase>().apply { add(field) }) }
        }
        return dropped
    }

    /** Removes widgets in [removed] from the form's field tree, and fields left with none. */
    private fun pruneFields(kids: COSArray, removed: Set<COSBase>, seen: MutableSet<COSBase>) {
        for (i in kids.size() - 1 downTo 0) {
            val kid = kids.getObject(i) as? COSDictionary ?: continue
            if (!seen.add(kid)) {
                kids.remove(i)
                continue
            }
            val gone = kid in removed || kid.getCOSArray(COSName.KIDS)?.let { children ->
                pruneFields(children, removed, seen)
                children.size() == 0
            } ?: false
            if (gone) kids.remove(i)
        }
    }

    private fun collectFields(kids: COSArray, into: MutableSet<COSBase>, seen: MutableSet<COSBase>) {
        for (kid in kids) {
            val field = kid.resolve() as? COSDictionary ?: continue
            if (!seen.add(field)) continue
            into += field
            field.getCOSArray(COSName.KIDS)?.let { collectFields(it, into, seen) }
        }
    }

    /** What a redacted page keeps besides its size, turn, picture and parent: the other page boxes and its unit. */
    private val KEPT_PAGE_KEYS = listOf(
        COSName.TYPE, COSName.PARENT, COSName.BLEED_BOX, COSName.TRIM_BOX, COSName.ART_BOX, COSName.getPDFName("UserUnit"),
    )

    /**
     * All the catalog keeps: the pages and how a viewer opens and shows them, the named
     * destinations, the form, the layers and the page labels (both without their words, see
     * NameCleanup), the language, the colours the PDF is meant for, and the base of its web links
     * while a link that stays needs it (see [Leftovers.sweep]). Everything else goes, an entry an
     * app added for itself too: the XMP metadata, the bookmarks, the tags, the articles, attached
     * files and scripts, applications' private data, what signatures need, and the parts a PDF
     * for printing is made of, one for each person it is sent to, with what is known of each.
     */
    private val KEPT_CATALOG_KEYS = setOf(
        COSName.TYPE, COSName.VERSION, COSName.getPDFName("Extensions"), COSName.PAGES, COSName.PAGE_LABELS, COSName.NAMES, COSName.DESTS,
        COSName.VIEWER_PREFERENCES, COSName.PAGE_LAYOUT, COSName.PAGE_MODE, COSName.OPEN_ACTION, COSName.ACRO_FORM, COSName.LANG,
        COSName.OUTPUT_INTENTS, COSName.OCPROPERTIES, COSName.URI,
    )

    /** What a page takes from the nodes of the page tree above it when it has none of its own. */
    private val INHERITED_PAGE_KEYS = listOf(COSName.RESOURCES, COSName.MEDIA_BOX, COSName.CROP_BOX, COSName.ROTATE)

    /** A signature field's signature and what it locks. */
    private val SIGNATURE_KEYS = listOf(COSName.V, COSName.getPDFName("Lock"), COSName.SV)

    /** The kinds of annotation (/Subtype) the PDF standard names. */
    private val ANNOTATION_SUBTYPES = setOf(
        "Text", "Link", "FreeText", "Line", "Square", "Circle", "Polygon", "PolyLine", "Highlight", "Underline", "Squiggly",
        "StrikeOut", "Caret", "Stamp", "Ink", "Popup", "FileAttachment", "Sound", "Movie", "Screen", "Widget", "PrinterMark",
        "TrapNet", "Watermark", "3D", "Redact", "Projection", "RichMedia",
    )

    /**
     * A form field has at least one of these: its names (one a viewer shows, one for export), type,
     * value, default value, rich text value or choices, or the field it belongs to. A field above
     * others may have no name of its own, and only its tooltip, default value or choices; no other
     * object of a PDF has any of these.
     */
    private val FIELD_KEYS = listOf(
        COSName.T, COSName.TU, COSName.getPDFName("TM"), COSName.FT, COSName.V, COSName.DV, COSName.getPDFName("RV"), COSName.OPT, COSName.PARENT,
    )

    /** What a form field with no place on any page keeps: its name, its kind and how it is set, and where it is in the form. */
    private val BARE_FIELD_KEYS = setOf(
        COSName.TYPE, COSName.SUBTYPE, COSName.T, COSName.FT, COSName.FF, COSName.PARENT, COSName.KIDS, COSName.DA, COSName.Q, COSName.MAX_LEN, COSName.RECT, COSName.F,
    )

    private val REMOVED_PAGE_KEYS = listOf(
        COSName.METADATA, COSName.PIECE_INFO, COSName.AA, COSName.STRUCT_PARENTS, COSName.getPDFName("B"),
        COSName.getPDFName("AF"), COSName.getPDFName("DPart"),
    )
}

/** The page as a viewer shows it: its crop box, turned by its rotation. */
internal fun PDPage.shownFrame(): PageFrame = cropBox.let { box -> PageFrame(box.lowerLeftX, box.lowerLeftY, box.width, box.height, rotation) }
