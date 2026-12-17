package io.github.nath_goa.usugami.data.read

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import io.github.nath_goa.usugami.core.isOutOfSpace
import io.github.nath_goa.usugami.core.page.ExportText
import io.github.nath_goa.usugami.core.page.PageFrame
import io.github.nath_goa.usugami.core.page.Redaction
import io.github.nath_goa.usugami.data.redact.Redactor
import io.github.nath_goa.usugami.data.redact.shownFrame
import java.io.Writer
import kotlin.math.max
import kotlinx.coroutines.CancellationException

internal abstract class GlyphLineReader : PDFTextStripper() {
    /** The line being read, its glyphs left to right as drawn; null between two words. */
    protected val line = ArrayList<TextPosition?>()

    /**
     * [glyph], placed in its own direction. Read in the order drawn, text extraction finds a line's
     * end where the next glyph is no longer beside the last on the page as shown, so text that runs
     * up or down the page as shown (written across a page turned a quarter, or turned on an upright
     * page) would break into a new line at nearly every letter wider than its font is tall ("T" /
     * "urned page"). Placed in its own direction, as text extraction places glyphs when it sorts them
     * by position, its lines are found along it. A glyph already so placed is left as it is.
     * Its box depends only on the matrix and font, so it stays the same.
     */
    protected fun alongItsLine(glyph: TextPosition): TextPosition {
        val direction = glyph.dir.toInt()
        if (direction == glyph.rotation) return glyph
        return TextPosition(
            direction, glyph.pageWidth, glyph.pageHeight, glyph.textMatrix, glyph.endX, glyph.endY, glyph.height,
            glyph.individualWidths.firstOrNull() ?: 0f, glyph.widthOfSpace, glyph.unicode, glyph.characterCodes, glyph.font,
            glyph.fontSize, glyph.fontSizeInPt.toInt(),
        )
    }

    override fun writeString(text: String, textPositions: List<TextPosition>) {
        line += textPositions
    }

    override fun writeWordSeparator() {
        line += null
    }

    override fun writeLineSeparator() = breakLine()
    override fun writeParagraphStart() = breakLine()
    override fun writeParagraphEnd() = breakLine()
    override fun startArticle(isLTR: Boolean) = breakLine()
    override fun endArticle() = breakLine()

    protected open fun breakLine() = endLine()
    protected abstract fun endLine()
}

internal abstract class SelectedPagesReader<R>(
    private val wanted: Set<Int>,
    private val onStart: (index: Int) -> Unit,
    private val onPage: (index: Int, result: R?) -> Unit,
) : GlyphLineReader() {
    protected abstract val result: R?

    /** Reads the wanted pages, in one pass over the page tree. */
    fun read(doc: PDDocument) {
        require(wanted.isNotEmpty())
        startPage = wanted.min() + 1
        endPage = wanted.max() + 1
        writeText(doc, DiscardWriter)
    }

    override fun processPage(page: PDPage) {
        val index = currentPageNo - 1
        if (index !in wanted) return
        // Both outside the try: what they throw (to stop, or a file that can't be written) is no unreadable page.
        onStart(index)
        val read = try {
            super.processPage(page)
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The pages after it would fail the same way: the storage full is said as such.
            if (e.isOutOfSpace()) throw e
            null
        }
        onPage(index, read)
    }
}

internal object DiscardWriter : Writer() {
    override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
    override fun flush() = Unit
    override fun close() = Unit
}

internal enum class Carry { LETTER, WORD }

/**
 * PDFBox gives each vertical glyph its own line. Within a quarter cell the next glyph
 * continues the word. A larger gap in the same column separates words, as in 서울 특별시.
 * Returns null when [next] starts another line.
 */
internal fun carriesOn(last: TextPosition?, next: TextPosition, frame: PageFrame?): Carry? {
    if (last?.font?.isVertical != true || next.font?.isVertical != true) return null
    if (frame == null) return null
    val a = Redactor.glyphBox(last, frame) ?: return null
    val b = Redactor.glyphBox(next, frame) ?: return null
    if (!Redaction.follows(a, b)) return null
    // Along the line, as Redaction.follows measures it.
    val gap = if (a.across) max(b.left - a.right, a.left - b.right) else max(b.top - a.bottom, a.top - b.bottom)
    val length = if (a.across) max(a.right - a.left, b.right - b.left) else max(a.bottom - a.top, b.bottom - b.top)
    return if (gap <= 0.25f * length) Carry.LETTER else Carry.WORD
}

/**
 * Reads the text of the [wanted] pages (zero-based) of a PDF for PDF to images or text, a line of
 * the page to a line of the text, in the order the PDF draws them (so a column's lines stay
 * together). [onStart] is told of each page before it is read, and may throw to stop; [onPage] is
 * given its text, each line ending with "\n", or null when the page couldn't be read (a font on it
 * naming an encoding PDFBox doesn't have, damaged content). A page without contents, a blank one,
 * is neither started nor given.
 *
 * Each line is read as Redact's Find text reads it: the words of a line of Hebrew or Arabic in the
 * order they are read (see [Redactor.readingOrder]), a gap PDFBox finds between two words written
 * as a space, but not between two Chinese or Japanese characters (see [ExportText.gap]), and the
 * line cleaned (see [ExportText.clean]). Lines are found along the text's own direction, also on
 * a turned page (see [alongItsLine]). A glyph that starts more than a point outside the page's crop
 * box is left out, as the page shows only what is inside it. Writing down the page (a vertical
 * font), which PDFBox hands over a letter to a line, comes out a column to a line, a gap between
 * two words down it written as a gap between words of any line (see [carriesOn]). The storage
 * running full while a page is read is no unreadable page: it goes up as it is.
 */
internal class PageTextReader(
    wanted: Set<Int>,
    onStart: (index: Int) -> Unit,
    onPage: (index: Int, text: String?) -> Unit,
) : SelectedPagesReader<String>(wanted, onStart, onPage) {
    /** The page's text so far. */
    private val text = StringBuilder()

    /** The text of the page read last, once it is read to its end. */
    override var result: String? = null
        private set

    /** The line read last, not yet written: the next may carry it on (see [carriesOn]). Null when there is none. */
    private var open: StringBuilder? = null

    /** The last glyph of [open], in the order it is read. */
    private var openLast: TextPosition? = null

    /** The page being read, as shown, and its crop box's size in the page's own directions. */
    private var frame: PageFrame? = null
    private var cropWidth = 0f
    private var cropHeight = 0f

    override fun startPage(page: PDPage) {
        text.setLength(0)
        result = null
        line.clear()
        open = null
        openLast = null
        frame = page.shownFrame()
        val box = page.cropBox
        cropWidth = box.width
        cropHeight = box.height
    }

    /**
     * A glyph is read only when it starts within the crop box, with a point to spare for text set on
     * its edge. Text extraction measures from the crop box's corner, in the page's own directions.
     */
    override fun processTextPosition(text: TextPosition) {
        val x = text.textMatrix.translateX
        val y = text.textMatrix.translateY
        if (x >= -SPARE && x <= cropWidth + SPARE && y >= -SPARE && y <= cropHeight + SPARE) super.processTextPosition(alongItsLine(text))
    }

    /**
     * The line read so far, in the order it is read: held as the [open] line, or added to it when its
     * first glyph carries on the open line's last down a column, after a gap when it is the next word
     * (see [carriesOn]). A line without glyphs changes nothing.
     */
    override fun endLine() {
        val made = StringBuilder()
        var first: TextPosition? = null
        var last: TextPosition? = null
        var gap = false
        for ((glyph, mirrored) in Redactor.readingOrder(line)) {
            if (glyph == null) {
                // Written only between two glyphs, once, as the characters on its two sides ask.
                gap = true
                continue
            }
            val unicode = glyph.unicode.orEmpty().let { if (mirrored) Redactor.mirror(it) else it }
            if (first == null) first = glyph
            last = glyph
            if (unicode.isEmpty()) continue
            if (gap && made.isNotEmpty()) made.append(ExportText.gap(made.codePointBefore(made.length), unicode.codePointAt(0)))
            gap = false
            made.append(unicode)
        }
        line.clear()
        if (first == null) return
        val held = open
        val carry = if (held != null) carriesOn(openLast, first, frame) else null
        if (held == null || carry == null) {
            writeOpen()
            open = made
        } else {
            // A space, or nothing between two Chinese or Japanese characters, as between words of a line.
            if (carry == Carry.WORD && held.isNotEmpty() && made.isNotEmpty()) {
                held.append(ExportText.gap(held.codePointBefore(held.length), made.codePointAt(0)))
            }
            held.append(made)
        }
        openLast = last
    }

    /** Writes the [open] line into the page's text, cleaned, unless nothing is left of it. */
    private fun writeOpen() {
        val held = open ?: return
        val cleaned = ExportText.clean(held.toString())
        if (cleaned.isNotEmpty()) text.append(cleaned).append('\n')
        open = null
        openLast = null
    }

    override fun endPage(page: PDPage) {
        endLine()
        writeOpen()
        result = text.toString()
    }

    private companion object {
        /** How far outside the crop box, in points, a glyph may start and still be read. */
        const val SPARE = 1f
    }
}
