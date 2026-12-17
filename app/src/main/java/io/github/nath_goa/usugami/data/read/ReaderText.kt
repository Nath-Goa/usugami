package io.github.nath_goa.usugami.data.read

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.TextPosition
import io.github.nath_goa.usugami.core.page.PageFrame
import io.github.nath_goa.usugami.core.text.PageGlyphs
import io.github.nath_goa.usugami.core.text.TextGlyph
import io.github.nath_goa.usugami.data.redact.Redactor
import io.github.nath_goa.usugami.data.redact.shownFrame

/**
 * Reads page [index] (zero-based) of a PDF for selecting its text in the reader (TextSelection): its
 * glyphs in reading order, each with what it reads as, where it shows on the page as shown, its line
 * and whether a word starts with it. It reads as Redact's Find text does (Redactor.Finder), in the
 * order the PDF draws the text, so a column's lines stay together: a line's words in the order they
 * are read, also in Hebrew and Arabic, whose brackets read as their mirror images
 * (Redactor.readingOrder), and each glyph boxed where it is drawn (Redactor.glyphBox), on a turned or
 * cropped page too. A glyph that reads as nothing or only white space is left out, and a word starts
 * after it, as after a gap PDFBox finds between two words; so is one boxed wholly outside the page.
 * But a space that takes no room, as Chromium writes a soft hyphen inside a word, is no gap: it is
 * left out without starting a word (Redactor.withoutUnseenSpaces). Where it reads otherwise than
 * Find text: a line that is neither level nor a quarter turn from it (the text layer of a skewed
 * scan, a watermark written across the page) is read in the lines PDFBox finds, where Find text
 * reads it turned level, as one line (Finder.levelled).
 *
 * As PDF to images or text reads a page (PageTextReader), each glyph is handed to PDFBox placed in
 * its own direction, so that text running up or down the page as shown (written across a page turned
 * a quarter) is found in lines along it rather than a line to each letter; and a letter of writing
 * down the page (a vertical font), which PDFBox hands over a letter to a line, carries on the column
 * as Find text and that tool decide it (see [carriesOn]).
 */
internal class PageGlyphReader(private val index: Int) : GlyphLineReader() {
    private val glyphs = ArrayList<TextGlyph>()

    /** The page as shown. */
    private var frame: PageFrame? = null

    /** The line the glyph read last is on; -1 before the first. */
    private var lineNumber = -1

    /** A break between lines comes before the next glyph, unless it carries on a column (see [carriesOn]). */
    private var pendingBreak = false

    /** The next glyph starts a word. */
    private var startsWord = true

    /** The glyph read last, as PDFBox gave it. */
    private var last: TextPosition? = null

    init {
        sortByPosition = false
        // Text extraction counts pages from 1.
        startPage = index + 1
        endPage = index + 1
    }

    /** The page's glyphs. Throws what PDFBox throws on a page it can't read. */
    fun read(doc: PDDocument): PageGlyphs {
        writeText(doc, DiscardWriter)
        return PageGlyphs(glyphs.toList())
    }

    override fun startPage(page: PDPage) {
        glyphs.clear()
        line.clear()
        frame = page.shownFrame()
        lineNumber = -1
        pendingBreak = false
        startsWord = true
        last = null
    }

    override fun processTextPosition(text: TextPosition) = super.processTextPosition(alongItsLine(text))

    /** A break between lines: the line read so far goes in first. */
    override fun breakLine() {
        endLine()
        pendingBreak = true
    }

    /** The line read so far, in the order it is read, into the page's glyphs. */
    override fun endLine() {
        val frame = frame
        if (frame == null) {
            line.clear()
            return
        }
        for ((glyph, mirrored) in Redactor.readingOrder(Redactor.withoutUnseenSpaces(line))) {
            if (glyph == null) {
                startsWord = true
                continue
            }
            val unicode = glyph.unicode.orEmpty()
            // Reads as nothing, or only white space: left out, and the next starts a word.
            if (unicode.isBlank()) {
                startsWord = true
                continue
            }
            val box = Redactor.glyphBox(glyph, frame) ?: continue
            if (box.right < 0f || box.bottom < 0f || box.left > frame.shownWidth || box.top > frame.shownHeight) continue
            if (lineNumber < 0) {
                lineNumber = 0
                startsWord = true
            } else if (pendingBreak) {
                when (carriesOn(last, glyph, frame)) {
                    Carry.LETTER -> Unit
                    Carry.WORD -> startsWord = true
                    null -> {
                        lineNumber++
                        startsWord = true
                    }
                }
            }
            pendingBreak = false
            glyphs += TextGlyph(if (mirrored) Redactor.mirror(unicode) else unicode, box, lineNumber, startsWord)
            startsWord = false
            last = glyph
        }
        line.clear()
    }

    override fun endPage(page: PDPage) {
        endLine()
    }
}
