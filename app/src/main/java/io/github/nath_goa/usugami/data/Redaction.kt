package io.github.nath_goa.usugami.data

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
import com.tom_roush.pdfbox.cos.COSObject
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
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.util.Vector
import io.github.nath_goa.usugami.core.Areas
import io.github.nath_goa.usugami.core.GlyphBox
import io.github.nath_goa.usugami.core.PageFrame
import io.github.nath_goa.usugami.core.PageText
import io.github.nath_goa.usugami.core.PixelSource
import io.github.nath_goa.usugami.core.RasterEncoder
import io.github.nath_goa.usugami.core.RedactBox
import io.github.nath_goa.usugami.core.Redaction
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.Writer
import java.text.Bidi
import java.util.Collections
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

    /** A Launch action's parameters for Windows, and the keys of a file specification that name its file. */
    private val WIN = COSName.getPDFName("Win")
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
        val undrawn = doc.documentCatalog.getAcroForm(null)?.let { form -> Flattening.redrawFields(form, form.fieldTree.toList(), check) }.orEmpty()
        val values = FieldValues.drawn(doc, undrawn, check)
        var any = false
        for (page in doc.pages) {
            check()
            val annotations = try { page.annotations } catch (_: IOException) { continue }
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
                        val appearance = try { Flattening.appearanceOf(doc, annotation) } catch (_: IOException) { null }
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
     * code that reads as a space), when a form placed on it can't be read, or when the page itself
     * can't be: then none of its matches is given, and the other pages are searched all the same.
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
            finder.writeText(doc, NoWriter)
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
     * A box over each comment on [doc]'s pages, but those in [skip], whose text has [query]: what
     * it says, its author or its subject, which viewers list though the page doesn't show them.
     * The box covers the comment as the page shows it (its icon, a stamp, a text box), so that page
     * becomes a picture and the comment goes. A comment that marks the page's own content (a
     * highlight, a drawing) gets the smallest box, at its corner: the page becomes a picture all
     * the same, and what it marks, which needn't hold the text, isn't blacked out. The pages in
     * [skip] have the text on them, so they lose their comments anyway.
     *
     * So do links and buttons whose web or email address, or the file they open, has [query] (also
     * where the address has it only as %-escapes, as a name with a space does), and form fields
     * that hold it where no page shows it (see [fieldsHolding]): its name, tooltip, default value or
     * one of its choices, or the value of a field hidden on its page. They too get the smallest
     * box, so their pages become pictures and they go; a field's widgets all do, on every page, so
     * that the field goes with its value (see [removeLeaks]). The value of a field the page shows
     * is on the page, where it is found as its text. A field none of whose widgets is on a page
     * gets no box: [redact] takes it out, told what Find text looked for. Only when nothing else
     * has [query] is a page boxed for it, the one its widget names or the first, so that there is
     * something to redact.
     */
    fun findInComments(doc: PDDocument, query: String, skip: Set<Int>, check: () -> Unit): List<List<RedactBox>> {
        val wanted = PageText.normalize(query)
        if (wanted.isEmpty()) return emptyList()
        fun has(text: String) = PageText.normalize(text).contains(wanted, ignoreCase = true)
        val holding = fieldsHolding(doc, ::has, check)
        val found = ArrayList<List<RedactBox>>()
        doc.pages.forEachIndexed { index, page ->
            if (index in skip) return@forEachIndexed
            check()
            val annotations = page.cosObject.getCOSArray(COSName.ANNOTS) ?: return@forEachIndexed
            val frame = page.shownFrame()
            for (item in annotations) {
                val annotation = item.resolve() as? COSDictionary ?: continue
                val subtype = annotation.getCOSName(COSName.SUBTYPE)
                val widget = subtype == COSName.WIDGET
                val says = !widget && (listOf(COSName.CONTENTS, COSName.T, COSName.SUBJ).mapNotNull { annotation.getString(it) } + listOfNotNull(richText(annotation))).any(::has)
                val leads = addresses(annotation).any(::has)
                val holds = widget && fieldOf(annotation).any { it in holding.fields }
                if (!says && !leads && !holds) continue
                // A pop-up's window may be anywhere: it is boxed where its comment is.
                val placed = (annotation.getDictionaryObject(COSName.PARENT) as? COSDictionary)?.takeIf { subtype == COSName.getPDFName("Popup") } ?: annotation
                val rect = placed.getCOSArray(COSName.RECT)?.toFloatArray()?.takeIf { it.size == 4 } ?: FloatArray(4)
                val (x0, y0) = frame.toShown(rect[0], rect[1])
                val (x1, y1) = frame.toShown(rect[2], rect[3])
                val box = Redaction.between(index, x0 / frame.shownWidth, 1 - y0 / frame.shownHeight, x1 / frame.shownWidth, 1 - y1 / frame.shownHeight)
                // What the page shows there needn't hold the text: it isn't blacked out.
                val small = !says || placed.getCOSName(COSName.SUBTYPE) in MARKUP
                // Off the page, it is boxed at the nearest edge, so the page is still redacted.
                found += listOf(Redaction.clamp(if (small) box.copy(right = box.left, bottom = box.top) else box))
            }
        }
        if (found.isEmpty() && skip.isEmpty()) holding.elsewhere.firstOrNull()?.let { page -> found += listOf(Redaction.clamp(RedactBox(page, 0f, 0f, 0f, 0f))) }
        return found
    }

    /**
     * The form fields whose own text has [has] where no page shows it, for their widgets on pages to
     * be boxed ([Holding.fields]), and the pages to box for those none of whose widgets is on a page
     * ([Holding.elsewhere]: the one a widget names, or the first). A field's names (/T, /TM),
     * tooltip (/TU), default value (/DV) and choices (/Opt) never show; its value (/V, also of the
     * fields above it, from which it may inherit) doesn't where its widget is hidden, nor at all
     * when none of its widgets is on a page.
     */
    private fun fieldsHolding(doc: PDDocument, has: (String) -> Boolean, check: () -> Unit): Holding {
        val holders = identitySet<COSDictionary>()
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
                    if (labels(field).any(has) || hidden && texts(field.getDictionaryObject(COSName.V)).any(has)) holders += field
                }
            }
        }
        val elsewhere = ArrayList<Int>()
        val fields = doc.documentCatalog.cosObject.getCOSDictionary(COSName.ACRO_FORM)?.getCOSArray(COSName.FIELDS)
        walkFields(fields, onPages) { field, page ->
            if (fieldTexts(field).any(has)) elsewhere += page?.let(pageOf::get) ?: 0
        }
        return Holding(holders, elsewhere)
    }

    /** What [fieldsHolding] found. */
    private class Holding(val fields: Set<COSDictionary>, val elsewhere: List<Int>)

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
    private fun fieldTexts(field: COSDictionary): List<String> = labels(field) + texts(field.getDictionaryObject(COSName.V))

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

    /** A field's value as text: a text, a choice (a name) or the choices of a list. */
    private fun texts(value: COSBase?): List<String> = when (value) {
        is COSString -> listOf(value.string)
        is COSName -> listOf(value.name)
        is COSArray -> (0 until value.size()).flatMap { texts(value.getObject(it).takeIf { item -> item !is COSArray }) }
        else -> emptyList()
    }

    /**
     * The web and email addresses (URI actions) and files [annotation] leads to, each also as a
     * person reads it (see [Redaction.addressForms]): a link's, a button's, also when it is clicked,
     * pressed or left (/AA, and a widget's field's own, when it is typed in or changes), those that
     * follow (/Next), and a link's former one (/PA). The files are those that actions open, send a
     * form to or launch (another PDF, a web address, an app with its parameters).
     */
    private fun addresses(annotation: COSDictionary): List<String> {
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
                    pending += action.getDictionaryObject(COSName.NEXT)
                }
                else -> Unit
            }
        }
        return found.flatMap(Redaction::addressForms)
    }

    /** Adds to [into] the names a file specification gives: a string, or a dictionary's /F, /UF and older names for each system. */
    private fun fileNames(spec: COSBase?, into: MutableList<String>) {
        when (spec) {
            is COSString -> into += spec.string
            is COSDictionary -> FILE_NAMES.mapNotNullTo(into) { spec.getString(it) }
            else -> Unit
        }
    }

    /** A comment's rich text (/RC, XHTML), as plain text. */
    private fun richText(annotation: COSDictionary): String? {
        val xhtml = when (val rich = annotation.getDictionaryObject(COSName.RC)) {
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
     * or nothing it could read at all.
     *
     * Text extraction takes each letter of a line of vertical writing (a font written down the page)
     * for a line of its own: a letter that carries on such a line follows the one before it with no
     * break between them (see [carriesOn]), so a word down a column is one word, and each glyph of
     * it has its own cell (see [glyphBox]). A line that is neither level nor a quarter turn from it,
     * as a watermark written across the page, is read turned level (see [levelled]).
     */
    private class Finder(private val query: String, private val check: () -> Unit) : PDFTextStripper() {
        val matches = ArrayList<List<RedactBox>>()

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
                    if (!pendingBreak) text.gap()
                    continue
                }
                // Where it is drawn: a levelled copy's glyph.
                val shape = drawn[glyph] ?: glyph
                if (pendingBreak) {
                    pendingBreak = false
                    if (!carriesOn(glyphs.lastOrNull(), shape)) text.lineBreak()
                }
                val unicode = glyph.unicode ?: ""
                text.glyph(glyphs.size, if (mirrored) mirror(unicode) else unicode)
                glyphs += shape
            }
            line.clear()
        }

        /**
         * Whether [next] is the letter after [last] down a line of vertical writing, with no more
         * than a quarter of a letter between their cells. Text extraction takes each letter of such
         * a line for a line of its own. Further apart (a space between words the PDF makes by moving
         * the text, with no space glyph), the line break stays: a match may cross it beside Chinese
         * or Japanese and between two Korean letters, and a space typed in the query matches it.
         */
        private fun carriesOn(last: TextPosition?, next: TextPosition): Boolean {
            if (last?.font?.isVertical != true || next.font?.isVertical != true) return false
            val frame = frame ?: return false
            val a = glyphBox(last, frame) ?: return false
            val b = glyphBox(next, frame) ?: return false
            if (!Redaction.follows(a, b)) return false
            // Along the line, as Redaction.follows measures it.
            val gap = if (a.across) max(b.left - a.right, a.left - b.right) else max(b.top - a.bottom, a.top - b.bottom)
            val length = if (a.across) max(a.right - a.left, b.right - b.left) else max(a.bottom - a.top, b.bottom - b.top)
            return gap <= 0.25f * length
        }

        override fun endPage(page: PDPage) {
            endLine()
            val matches = text.build().find(query)
            if (matches.isEmpty()) return
            val frame = frame ?: page.shownFrame()
            val index = currentPageNo - 1
            for (match in matches) {
                val shapes = match.mapNotNull { glyphBox(glyphs[it], frame) }
                if (shapes.isNotEmpty()) this.matches += Redaction.boxesFor(index, shapes, frame.shownWidth, frame.shownHeight)
            }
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
            val width = (try { font!!.getWidth(code!!) / 1000f } catch (_: IOException) { 1f }).takeIf { it > 0f } ?: 1f
            val top = -font!!.getPositionVector(code!!).y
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

    private object NoWriter : Writer() {
        override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
        override fun flush() = Unit
        override fun close() = Unit
    }

    // ---- Redacting ----

    /**
     * Replaces each page with [boxes] by a picture of it, drawn from [view] (the copy the preview
     * showed), with the boxes black, then removes what could leak the hidden content, the letters
     * only those pages showed in the fonts they share with pages that stay too (see FontCleanup).
     * Pages that would keep some of it out of sight become pictures too (see [keepingHidden]).
     * [searched] is what Find text looked for: the form fields that hold it go too, once no page
     * that stays shows them (see [dropFieldsHolding]).
     *
     * A page tree may list one page object twice: two pages on the screen, one in the file, which
     * becomes one picture. Its boxes are those drawn on it wherever it is listed; otherwise the
     * picture made last would replace the other, and with it the other's boxes.
     */
    fun redact(doc: PDDocument, view: File, boxes: List<RedactBox>, searched: List<String>, check: () -> Unit) {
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
        val pictured = (byPage.keys + keepingHidden(doc, byPage, check)).toSortedSet()
        val redactedPages = identitySet<COSBase>()
        val removedAnnotations = identitySet<COSBase>()
        val drawnThere = identitySet<COSBase>()
        for (index in pictured) {
            check()
            val page = doc.getPage(index)
            if (index in byPage) redactedPages += page.cosObject
            page.cosObject.getCOSArray(COSName.ANNOTS)?.forEach { (it.resolve() as? COSDictionary)?.let(removedAnnotations::add) }
            XObjectCleanup.drawnBy(page, drawnThere)
        }

        // Fonts the pages that become pictures share with pages that stay forget the letters only
        // they showed, while those pages still have their text (the pictures come from [view]). A
        // page listed twice becomes a picture wherever it is listed.
        val going = identitySet<COSBase>().apply { pictured.forEach { add(doc.getPage(it).cosObject) } }
        val pages = doc.pages.toList()
        FontCleanup.forget(doc, pages.filter { it.cosObject !in going }, pages.filter { it.cosObject in going }, check = check)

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
        // would where pages share one list of resources: they are emptied in place.
        XObjectCleanup.emptyUnused(doc, drawnThere, (0 until doc.numberOfPages).filter { it !in pictured }.map(doc::getPage), check)

        check()
        removeLeaks(doc, redactedPages, removedAnnotations, searched)
    }

    /**
     * The pages without boxes that would keep, out of sight, something the boxes hide: they draw a
     * content stream of a page with boxes, or an image or form a box covers part of, but don't
     * show the part under the box, which would then stay in the file. A scanned spread split into
     * two pages is like that when each page draws the whole scan and its crop box shows one half.
     * Those pages become pictures too, of what they show. When a page without boxes shows that
     * part, as with a logo or a header every page draws, it is there for all to see: it stays in
     * the file through that page anyway, so no page becomes a picture because of it.
     */
    private fun keepingHidden(doc: PDDocument, byPage: Map<Int, List<RedactBox>>, check: () -> Unit): Set<Int> {
        // What the boxes hide: in the page's own coordinates, for each content stream that drew it…
        val inStreams = IdentityHashMap<COSBase, MutableList<Hidden>>()
        // …and in their own space, for the images and forms under them.
        val inXObjects = IdentityHashMap<COSBase, MutableList<Hidden>>()
        for ((index, boxes) in byPage) {
            check()
            val page = doc.getPage(index)
            val frame = page.shownFrame()
            val areas = boxes.map { box ->
                Flattening.pageArea(frame.matrix, box.left * frame.shownWidth, (1 - box.bottom) * frame.shownHeight, box.width * frame.shownWidth, box.height * frame.shownHeight)
            }
            for (stream in contentStreams(page)) inStreams.getOrPut(stream) { ArrayList() } += areas.map(::Hidden)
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
        for (index in 0 until doc.numberOfPages) {
            if (index in byPage) continue
            check()
            val page = doc.getPage(index)
            val crop = page.cropBox.let { floatArrayOf(it.lowerLeftX, it.lowerLeftY, it.upperRightX, it.upperRightY) }
            fun shows(area: FloatArray, clip: FloatArray?) = shownPart(crop, clip)?.let { Areas.inside(area, it, SLACK) } == true
            val kept = ArrayList<Hidden>()
            for (stream in contentStreams(page)) {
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
        }
        return keptBy.filterValues { parts -> parts.any { it !in shown } }.keys
    }

    /** Part of a content stream, image or form a box hides, as [area]; each is one object, told apart by identity. */
    private class Hidden(val area: FloatArray)

    /** What of [area] the forms it is drawn in let show, if they cut it to [clip]; null for nothing. */
    private fun shownPart(area: FloatArray, clip: FloatArray?): FloatArray? = if (clip == null) area else Areas.intersection(area, clip)

    /** The content streams [page] is drawn from. */
    private fun contentStreams(page: PDPage): List<COSBase> = when (val contents = page.cosObject.getDictionaryObject(COSName.CONTENTS)) {
        is COSStream -> listOf(contents)
        is COSArray -> (0 until contents.size()).mapNotNull { contents.getObject(it) as? COSStream }
        else -> emptyList()
    }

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
        val pixels = object : PixelSource {
            override val width get() = width
            override val height get() = height
            override fun readRow(y: Int, out: IntArray) = bitmap.getPixels(out, 0, width, 0, y, width, 1)
        }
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
     * - named destinations that lead to redacted pages, whose names can repeat their headings;
     * - attached files, JavaScript, applications' private data (PieceInfo, where some apps keep a
     *   whole editable copy), article threads, XMP metadata of pages, and page actions;
     * - the pop-ups of annotations that were removed, and what else on other pages points at them.
     * The annotations and fields that go are emptied where they are, so that nothing that still
     * refers to one keeps what it held. The pages without boxes otherwise stay as they were, links
     * and form fields included.
     */
    private fun removeLeaks(doc: PDDocument, redactedPages: Set<COSBase>, removedAnnotations: Set<COSBase>, searched: List<String>) {
        doc.document.trailer.removeItem(COSName.INFO)
        val catalog = doc.documentCatalog.cosObject
        for (key in REMOVED_CATALOG_KEYS) catalog.removeItem(key)
        when (catalog.getCOSName(COSName.PAGE_MODE)) {
            COSName.getPDFName("UseOutlines"), COSName.getPDFName("UseAttachments") -> catalog.removeItem(COSName.PAGE_MODE)
            else -> Unit
        }
        // A destination stays; an action (perhaps JavaScript) goes.
        if (catalog.getDictionaryObject(COSName.OPEN_ACTION) is COSDictionary) catalog.removeItem(COSName.OPEN_ACTION)

        fun leadsToRedactedPage(destination: COSBase?): Boolean {
            val target = when (val d = destination?.resolve()) {
                is COSArray -> d
                is COSDictionary -> d.getDictionaryObject(COSName.D) as? COSArray
                else -> null
            }
            return target != null && target.size() > 0 && target.getObject(0) in redactedPages
        }
        // Only named destinations stay of the name trees: attached files and scripts go.
        val names = catalog.getCOSDictionary(COSName.NAMES)
        val dests = names?.getDictionaryObject(COSName.DESTS) as? COSDictionary
        if (dests != null) {
            pruneNameTree(dests, identitySet(), ::leadsToRedactedPage)
            catalog.setItem(COSName.NAMES, COSDictionary().apply { setItem(COSName.DESTS, dests) })
        } else {
            catalog.removeItem(COSName.NAMES)
        }
        (catalog.getDictionaryObject(COSName.DESTS) as? COSDictionary)?.let { old ->
            for (key in old.keySet().toList()) if (leadsToRedactedPage(old.getItem(key))) old.removeItem(key)
        }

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

        catalog.getCOSDictionary(COSName.ACRO_FORM)?.let { form ->
            form.removeItem(COSName.XFA)
            val fields = form.getCOSArray(COSName.FIELDS)
            if (fields != null) {
                pruneFields(fields, gone, identitySet())
                dropFieldsHolding(doc, fields, searched).filterTo(gone) { it !in placed && it !in owners }
            }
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
     * Removes from a name tree the entries [drop] says to, in every node, and the nodes left
     * empty; the first and last names each node keeps in its /Limits are set again, so those of
     * removed entries don't stay there. Returns whether [node] is left empty.
     */
    private fun pruneNameTree(node: COSDictionary, seen: MutableSet<COSBase>, drop: (COSBase?) -> Boolean, root: Boolean = true): Boolean {
        if (!seen.add(node)) return false
        var first: COSBase? = null
        var last: COSBase? = null
        val pairs = node.getCOSArray(COSName.NAMES)
        if (pairs != null) {
            var i = pairs.size() - 2
            while (i >= 0) {
                if (drop(pairs.get(i + 1))) {
                    pairs.remove(i + 1)
                    pairs.remove(i)
                }
                i -= 2
            }
            if (pairs.size() >= 2) {
                first = pairs.get(0)
                last = pairs.get(pairs.size() - 2 - pairs.size() % 2)
            }
        }
        val kids = node.getCOSArray(COSName.KIDS)
        if (kids != null) {
            for (i in kids.size() - 1 downTo 0) {
                val kid = kids.getObject(i) as? COSDictionary ?: continue
                if (pruneNameTree(kid, seen, drop, root = false)) kids.remove(i)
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

    private fun COSBase.resolve(): COSBase? = if (this is COSObject) `object` else this

    private fun <T> identitySet(): MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())

    /** What a redacted page keeps besides its size, turn, picture and parent: the other page boxes and its unit. */
    private val KEPT_PAGE_KEYS = listOf(
        COSName.TYPE, COSName.PARENT, COSName.BLEED_BOX, COSName.TRIM_BOX, COSName.ART_BOX, COSName.getPDFName("UserUnit"),
    )

    private val REMOVED_CATALOG_KEYS = listOf(
        COSName.METADATA, COSName.OUTLINES, COSName.STRUCT_TREE_ROOT, COSName.MARK_INFO, COSName.AA,
        COSName.PIECE_INFO, COSName.THREADS, COSName.getPDFName("SpiderInfo"), COSName.getPDFName("AF"),
        COSName.getPDFName("Collection"), COSName.getPDFName("Perms"), COSName.getPDFName("Legal"),
        // The signers' certificates and what vouches for them.
        COSName.getPDFName("DSS"),
    )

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

    private val REMOVED_PAGE_KEYS = listOf(
        COSName.METADATA, COSName.PIECE_INFO, COSName.AA, COSName.STRUCT_PARENTS, COSName.getPDFName("B"),
        COSName.getPDFName("AF"),
    )
}

/** The page as a viewer shows it: its crop box, turned by its rotation. */
internal fun PDPage.shownFrame(): PageFrame = cropBox.let { box -> PageFrame(box.lowerLeftX, box.lowerLeftY, box.width, box.height, rotation) }
