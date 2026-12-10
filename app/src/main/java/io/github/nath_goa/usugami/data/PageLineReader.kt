package io.github.nath_goa.usugami.data

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import io.github.nath_goa.usugami.core.ExportText
import io.github.nath_goa.usugami.core.FlowFamily
import io.github.nath_goa.usugami.core.FlowRun
import io.github.nath_goa.usugami.core.GlyphBox
import io.github.nath_goa.usugami.core.LinkArea
import io.github.nath_goa.usugami.core.LinkAreas
import io.github.nath_goa.usugami.core.PageFrame
import io.github.nath_goa.usugami.core.SourceLine
import io.github.nath_goa.usugami.core.TurnedLines
import io.github.nath_goa.usugami.core.WebLinks
import io.github.nath_goa.usugami.core.isOutOfSpace
import java.io.Writer
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException

/**
 * What [PageLineReader] read on a page: its [lines] to translate, and whether it shows letters
 * ([hasText]): any in its lines, or many ([PageLineReader.TURNED_LETTERS] or more) in text it
 * doesn't translate (tilted, upside down, running down the page). A page that does is not a scan
 * to read with text recognition; a scan with a few such letters on it (a watermark, a stamp) still is.
 * Read for a document whose text flows, [turned] holds its lines that run up or down the page, or
 * upside down (see [PageLineReader]); else it is empty.
 */
internal class PageLines(val lines: List<SourceLine>, val hasText: Boolean, val turned: List<TurnedLines> = emptyList())

/**
 * Reads the lines of the [wanted] pages (zero-based) of a PDF for Translate PDF, each as a
 * [SourceLine] on the page as shown (its crop box, turned by its /Rotate; points from its top-left
 * corner, y down): the line's text, the box around its glyphs (see [Redactor.glyphBox]), its font
 * size (the median of its glyphs'), whether it is bold (most of its glyphs are) and whether it is
 * written right to left (most of its letters are Hebrew, Arabic, Syriac or Thaana). [onStart] is told
 * of each page before it is read, and may throw to stop; [onPage] is given what was read, or null
 * when the page couldn't be read (a font on it naming an encoding PDFBox doesn't have, damaged
 * content). A page without contents is neither started nor given.
 *
 * Each line's text is made as [PageTextReader] makes it (words in reading order, gaps as
 * [ExportText.gap] writes them, cleaned by [ExportText.clean]). Only lines running left to right
 * across the page as shown, level within about 10 degrees (see [GlyphBox.level]), are given, those
 * of numbers alone too (an amount, a superscript), which stay as they are on the page's picture and
 * mustn't be painted over: text tilted (a stamp, a watermark), upside down or running up or down the
 * page, and text drawn invisibly (as the text layer of a scan is), stay as they are on the picture
 * too. A line is cut where two glyphs next to each other are more than [GAP_EM] font sizes apart,
 * so the cells of a table's row, or items set apart with tabs, are lines of their own; and after a
 * bullet, an item's or a clause's number or a note's number that goes apart from its text (see
 * [markEnd]). A note's number raised after a word ("terme¹") is a line of its own, out of its line's
 * text (see [raisedNotes]). A glyph that starts more
 * than a point outside the crop box is left out, as the page shows only what is inside it. The
 * storage running full while a page is read is no unreadable page: it goes up as it is.
 *
 * With [flow] (PDF to EPUB and PDF to Word, which make a document of the text rather than paint over
 * the page), the lines are read the same way, with these differences:
 * - text drawn invisibly is read too: a scan's text layer is the text to put in the document;
 * - each line also has its [SourceLine.runs], its text in pieces of one style: bold (as above, or
 *   by a name such as TeX's CMBX10, or drawn filled and outlined in one colour, as Word makes bold
 *   of a font without a bold face), italic (a font named Italic, Oblique or "-It", one whose
 *   descriptor says italic or slants it, or text slanted more than about 8 degrees, as made-up
 *   italics are), and raised (a note's number raised after a word, which stays in its line instead);
 *   and the [SourceLine.family] most of its letters' typefaces are of (see [familyOf]);
 * - a run's [FlowRun.link] is the address of the page's web link its letters are in (see
 *   [readLinks] and [LinkAreas]), so runs end where a link does;
 * - text running up or down the page, or upside down (within about 10 degrees), is read into
 *   [PageLines.turned], each way as lines on the page turned so that they run left to right; text
 *   tilted otherwise (a watermark, a stamp) is still left out.
 */
internal class PageLineReader(
    private val wanted: Set<Int>,
    private val onStart: (index: Int) -> Unit,
    private val flow: Boolean = false,
    private val onPage: (index: Int, lines: PageLines?) -> Unit,
) : PDFTextStripper() {
    /** The line being read, its glyphs as text extraction gives them; null between two words. */
    private val line = ArrayList<TextPosition?>()

    /** The page's lines so far. */
    private val lines = ArrayList<SourceLine>()

    /** The letters of the page so far in the lines given, and in text that isn't (see [PageLines.hasText]). */
    private var lineLetters = 0
    private var turnedLetters = 0

    /** What was read of the page, once it is read to its end. */
    private var read: PageLines? = null

    /** The page being read, as shown, and its crop box's size in the page's own directions. */
    private var frame: PageFrame? = null
    private var cropWidth = 0f
    private var cropHeight = 0f

    /** Whether each font met is bold, by the font: asked once each. */
    private val boldFonts = IdentityHashMap<PDFont, Boolean>()

    /** With [flow]: whether each font met is bold or italic by its name and descriptor, and its family: asked once each. */
    private val flowBoldFonts = IdentityHashMap<PDFont, Boolean>()
    private val italicFonts = IdentityHashMap<PDFont, Boolean>()
    private val families = IdentityHashMap<PDFont, FlowFamily>()

    /** With [flow]: the glyphs of the page drawn filled and outlined in one colour, as bold is made of a font without a bold face. */
    private val outlinedBold: MutableSet<TextPosition> = Collections.newSetFromMap(IdentityHashMap())

    /** With [flow]: the page's glyphs that run up or down it or upside down, in the order read. */
    private val turned = ArrayList<Turned>()

    /** With [flow]: the page's lines that are a bullet or a number set apart from its text (see [markEnd]). */
    private val markerLines: MutableSet<SourceLine> = Collections.newSetFromMap(IdentityHashMap())

    /** With [flow]: the page's lines of one glyph, with it (see [withoutStacked]). */
    private val singles = IdentityHashMap<SourceLine, Placed>()

    /** With [flow]: the page's web links on the page as shown (see [readLinks]), and to find them; null when it has none. */
    private var linkAreas: List<LinkArea> = emptyList()
    private var links: LinkAreas? = null

    /** How many glyphs of the page have been read: each glyph's place in the order they are drawn. */
    private var drawn = 0

    /** Reads the wanted pages, in one pass over the page tree. */
    fun read(doc: PDDocument) {
        require(wanted.isNotEmpty())
        startPage = wanted.min() + 1
        endPage = wanted.max() + 1
        writeText(doc, NoWriter)
    }

    override fun processPage(page: PDPage) {
        val index = currentPageNo - 1
        if (index !in wanted) return
        // Both outside the try: what they throw (to stop, or a file that can't be written) is no unreadable page.
        onStart(index)
        val result = try {
            super.processPage(page)
            read
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The pages after it would fail the same way: the storage full is said as such.
            if (e.isOutOfSpace()) throw e
            null
        }
        onPage(index, result)
    }

    override fun startPage(page: PDPage) {
        line.clear()
        lines.clear()
        outlinedBold.clear()
        markerLines.clear()
        singles.clear()
        drawn = 0
        turned.clear()
        lineLetters = 0
        turnedLetters = 0
        read = null
        val shown = page.shownFrame()
        frame = shown
        val box = page.cropBox
        cropWidth = box.width
        cropHeight = box.height
        linkAreas = if (flow) readLinks(page, shown) else emptyList()
        links = if (linkAreas.isEmpty()) null else LinkAreas(linkAreas, shown.shownWidth, shown.shownHeight)
    }

    /**
     * With [flow]: where [page]'s web links lead and what of the page they cover, as shown ([frame]):
     * each link annotation, neither hidden nor left out of view, whose action is an address that
     * [WebLinks.address] keeps (a link to a place in the PDF, a script, a file is none), over each
     * of its /QuadPoints' boxes (a link wrapped over two lines) when they are all within its /Rect, as
     * PDF viewers take them, else over its /Rect; at most [MAX_LINKS]. An annotation that can't be
     * read, or an entry of the page's list of them that is none, is no link, and costs the page
     * neither its other links nor its text.
     */
    private fun readLinks(page: PDPage, frame: PageFrame): List<LinkArea> {
        // Entry by entry: PDFBox's list of a page's annotations fails whole for one entry that isn't one.
        val annotations = page.cosObject.getDictionaryObject(COSName.ANNOTS) as? COSArray ?: return emptyList()
        val areas = ArrayList<LinkArea>()
        for (index in 0 until annotations.size()) {
            if (areas.size >= MAX_LINKS) break
            areas += try {
                (annotations.getObject(index) as? COSDictionary)?.let { linkAreasOf(it, frame) }.orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
        }
        return areas
    }

    /** The boxes on the page as shown ([frame]) of the annotation [dictionary] holds, with the address it leads to, when it is a web link (see [readLinks]). */
    private fun linkAreasOf(dictionary: COSDictionary, frame: PageFrame): List<LinkArea> {
        if (dictionary.getNameAsString(COSName.SUBTYPE) != PDAnnotationLink.SUB_TYPE) return emptyList()
        val annotation = PDAnnotationLink(dictionary)
        if (annotation.isHidden || annotation.isNoView) return emptyList()
        val address = WebLinks.address((annotation.action as? PDActionURI)?.uri) ?: return emptyList()
        val rect = annotation.rectangle ?: return emptyList()
        val left = rect.lowerLeftX
        val bottom = rect.lowerLeftY
        val right = rect.upperRightX
        val top = rect.upperRightY
        if (!(left.isFinite() && bottom.isFinite() && right.isFinite() && top.isFinite() && right > left && top > bottom)) return emptyList()
        val quads = annotation.quadPoints
        val boxes = ArrayList<FloatArray>()
        if (quads != null && quads.size >= 8) {
            for (q in 0 until quads.size / 8) {
                val xs = floatArrayOf(quads[8 * q], quads[8 * q + 2], quads[8 * q + 4], quads[8 * q + 6])
                val ys = floatArrayOf(quads[8 * q + 1], quads[8 * q + 3], quads[8 * q + 5], quads[8 * q + 7])
                val box = floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
                // A point outside the rectangle (a point to spare) makes viewers take the rectangle alone.
                if (!box.all { it.isFinite() } || box[0] < left - SPARE || box[1] < bottom - SPARE || box[2] > right + SPARE || box[3] > top + SPARE) {
                    boxes.clear()
                    break
                }
                if (box[2] > box[0] && box[3] > box[1]) boxes += box
            }
        }
        if (boxes.isEmpty()) boxes += floatArrayOf(left, bottom, right, top)
        return boxes.map { box ->
            // The page's own coordinates, turned to the page as shown, y down.
            val (x0, y0) = frame.toShown(box[0], box[1])
            val (x1, y1) = frame.toShown(box[2], box[3])
            LinkArea(address, min(x0, x1), frame.shownHeight - max(y0, y1), max(x0, x1), frame.shownHeight - min(y0, y1))
        }
    }

    /**
     * A glyph is read only when it is drawn (filled or stroked, not as the invisible text a scan's
     * text layer is; with [flow], that too) and starts within the crop box, with a point to spare for
     * text set on its edge. Text extraction measures from the crop box's corner, in the page's own
     * directions.
     */
    override fun processTextPosition(text: TextPosition) {
        val mode = graphicsState.textState.renderingMode
        if (!flow && !mode.isFill && !mode.isStroke) return
        val x = text.textMatrix.translateX
        val y = text.textMatrix.translateY
        if (x < -SPARE || x > cropWidth + SPARE || y < -SPARE || y > cropHeight + SPARE) return
        val placed = alongItsLine(text)
        if (flow && mode.isFill && mode.isStroke && outlinedInItsColour()) outlinedBold += placed
        super.processTextPosition(placed)
    }

    /** Whether text is outlined in the colour it is filled with, as bold is made of a font without a bold face. */
    private fun outlinedInItsColour(): Boolean = try {
        val state = graphicsState
        state.strokingColor.colorSpace == state.nonStrokingColor.colorSpace &&
            state.strokingColor.components.contentEquals(state.nonStrokingColor.components)
    } catch (_: RuntimeException) {
        false
    }

    /** As [PageTextReader] places a glyph: in its own direction, so that text extraction finds lines along it. */
    private fun alongItsLine(glyph: TextPosition): TextPosition {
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

    override fun writeLineSeparator() = endLine()
    override fun writeParagraphStart() = endLine()
    override fun writeParagraphEnd() = endLine()
    override fun startArticle(isLTR: Boolean) = endLine()
    override fun endArticle() = endLine()

    /**
     * The line read so far, cut into pieces where it doesn't run level across the page or where two
     * glyphs next to each other are far apart (see [GAP_EM]), each piece a line of the page.
     */
    private fun endLine() {
        val frame = frame
        if (line.isEmpty() || frame == null) {
            line.clear()
            return
        }
        var piece = ArrayList<Placed?>()
        var last: Placed? = null
        // With [flow], how far across the page the piece reaches so far.
        var pieceLeft = Float.MAX_VALUE
        var pieceRight = -Float.MAX_VALUE
        // With [flow], what comes before each turned glyph in this line: a gap, or no turned glyph yet.
        var gapBefore = false
        var lineStart = true
        for (glyph in line) {
            if (glyph == null) {
                piece += null
                gapBefore = true
                continue
            }
            val box = Redactor.glyphBox(glyph, frame)
            if (box == null || !box.level) {
                // Text that runs up or down the page as shown, is tilted or upside down isn't translated.
                turnedLetters += lettersOf(glyph)
                if (flow && box != null) {
                    val way = wayOf(glyph, frame)
                    if (way != TILTED) turned += Turned(glyph, way, turnedBox(box, way, frame), sizeOf(glyph), gapBefore, lineStart, drawn++)
                    lineStart = false
                }
                gapBefore = false
                addLine(piece)
                piece = ArrayList()
                last = null
                pieceLeft = Float.MAX_VALUE
                pieceRight = -Float.MAX_VALUE
                continue
            }
            gapBefore = false
            lineLetters += lettersOf(glyph)
            val placed = Placed(glyph, box, sizeOf(glyph), baselineOf(glyph, frame), drawn++)
            if (last != null) {
                val apart = GAP_EM * max(placed.size, last.size)
                // With [flow], a glyph far from the one before it but beside what the piece reaches still
                // goes on it: text read in its logical order (numbers in a right-to-left line) jumps across it.
                val gap = if (flow) max(box.left - pieceRight, pieceLeft - box.right) else max(box.left - last.box.right, last.box.left - box.right)
                if (gap > apart) {
                    addLine(piece)
                    piece = ArrayList()
                    pieceLeft = Float.MAX_VALUE
                    pieceRight = -Float.MAX_VALUE
                }
            }
            piece += placed
            last = placed
            pieceLeft = min(pieceLeft, box.left)
            pieceRight = max(pieceRight, box.right)
        }
        addLine(piece)
        line.clear()
    }

    /** How many letters [glyph] shows: none when it stands for something unreadable. */
    private fun lettersOf(glyph: TextPosition): Int {
        val unicode = glyph.unicode.orEmpty()
        return if (Redactor.readable(unicode)) unicode.count(Char::isLetter) else 0
    }

    /**
     * A glyph with its box on the page as shown, its font size, how far down the page as shown its
     * baseline is, and its place in the order the page's glyphs are drawn.
     */
    private class Placed(val glyph: TextPosition, val box: GlyphBox, val size: Float, val baseline: Float, val order: Int = -1)

    /** How far down the page as shown [glyph]'s baseline is, a text rise included: its text rendering matrix's origin. */
    private fun baselineOf(glyph: TextPosition, frame: PageFrame): Float {
        val trm = glyph.textMatrix
        val (_, shownY) = frame.toShown(trm.translateX + frame.left, trm.translateY + frame.bottom)
        return frame.shownHeight - shownY
    }

    /**
     * Where the rest of [piece] starts after its first word, when that word is a mark that goes
     * apart from the line's text: a bullet, an item's number or a clause's ("3.1", "4.2.1") set
     * apart from it by more than [MARKER_GAP_EM] font sizes (the text's second line starts under the
     * text, not the mark), or a note's number (or *, †) smaller than the text after it, as footnotes
     * start. The first word ends at a gap or at a space drawn as a glyph, as word processors draw
     * their spaces. -1 for none, and always in right-to-left text, whose first word drawn is its last read.
     */
    private fun markEnd(piece: List<Placed?>): Int {
        val end = piece.indexOfFirst { it == null || it.glyph.unicode.isNullOrBlank() }
        if (end <= 0) return -1
        val word = piece.subList(0, end).filterNotNull()
        val rest = piece.subList(end, piece.size).filterNotNull().filter { !it.glyph.unicode.isNullOrBlank() }
        if (word.isEmpty() || rest.isEmpty()) return -1
        val mark = word.joinToString("") { it.glyph.unicode.orEmpty() }.trim()
        if (rightToLeft(rest.joinToString("") { it.glyph.unicode.orEmpty() })) return -1
        val size = median(rest.map { it.size })
        val gap = rest.first().box.left - word.last().box.right
        val listed = (LIST_MARK.matches(mark) || CLAUSE_MARK.matches(mark)) && gap > MARKER_GAP_EM * size
        val noted = NOTE_MARK.matches(mark) && median(word.map { it.size }) < SMALL_MARK * size
        return if (listed || noted) end else -1
    }

    /**
     * The runs of [piece] that are a note's number raised after a word ("terme¹", "Code²,"): digits
     * smaller than [SMALL_MARK] of the line's size, their baseline at least [RAISED_EM] of it above
     * the line's, right after a word of three letters or more, a number of four digits or more (a
     * year) or closing punctuation. A unit's power ("m²", "km²", "10⁶") isn't one. None in
     * right-to-left text.
     */
    private fun raisedNotes(piece: List<Placed?>): List<IntRange> {
        val placed = piece.filterNotNull()
        if (placed.size < 2 || rightToLeft(placed.joinToString("") { it.glyph.unicode.orEmpty() })) return emptyList()
        val size = median(placed.map { it.size })
        val body = placed.filter { it.size >= SMALL_MARK * size }
        if (body.isEmpty()) return emptyList()
        val baseline = median(body.map { it.baseline })
        fun raised(p: Placed?) = p != null && p.size < SMALL_MARK * size && baseline - p.baseline >= RAISED_EM * size &&
            p.glyph.unicode.orEmpty().let { it.isNotEmpty() && it.all(Char::isDigit) }
        val runs = ArrayList<IntRange>()
        var i = 1
        while (i < piece.size) {
            if (!raised(piece[i]) || raised(piece[i - 1]) || !afterAWord(piece, i)) {
                i++
                continue
            }
            var end = i
            while (end + 1 < piece.size && raised(piece[end + 1])) end++
            runs += i..end
            i = end + 1
        }
        return runs
    }

    /** Whether what [piece] has right before [at] is a word of three letters or more, a number of four digits or more, or closing punctuation. */
    private fun afterAWord(piece: List<Placed?>, at: Int): Boolean {
        val before = piece[at - 1]?.glyph?.unicode.orEmpty()
        val last = before.lastOrNull() ?: return false
        if (last in AFTER_WORD) return true
        val letters = last.isLetter()
        if (!letters && !last.isDigit()) return false
        var count = 0
        var j = at - 1
        while (j >= 0) {
            val unicode = piece[j]?.glyph?.unicode.orEmpty()
            if (unicode.isEmpty() || !unicode.all { if (letters) it.isLetter() else it.isDigit() }) break
            count += unicode.length
            j--
        }
        return count >= if (letters) 3 else 4
    }

    /** Adds [piece] as a line of the page, unless it is blank: a line of numbers too, which stays as it is on the page. */
    private fun addLine(piece: List<Placed?>) {
        val placed = piece.filterNotNull()
        if (placed.isEmpty()) return
        val mark = markEnd(piece)
        if (mark > 0) {
            val before = lines.size
            addLine(piece.subList(0, mark))
            if (flow && lines.size > before) markerLines += lines.last()
            // The text starts at its first letter, not at the space before it.
            var from = mark
            while (from < piece.size && piece[from].let { it == null || it.glyph.unicode.isNullOrBlank() }) from++
            addLine(piece.subList(from, piece.size))
            return
        }
        val notes = raisedNotes(piece)
        if (notes.isNotEmpty() && !flow) {
            // The line's text without them, so "terme¹" isn't read as "terme1", and each a line of its
            // own, which stays as it is on the page, where the translation runs past it.
            val inNote = BooleanArray(piece.size)
            for (run in notes) for (i in run) inNote[i] = true
            addLine(piece.filterIndexed { i, _ -> !inNote[i] })
            for (run in notes) addLine(piece.subList(run.first, run.last + 1))
            return
        }
        // With [flow], they stay in the line's text, raised.
        val raised: MutableSet<TextPosition> = Collections.newSetFromMap(IdentityHashMap())
        for (run in notes) for (i in run) piece[i]?.let { raised += it.glyph }
        val line = made(piece, raised, links) ?: return
        lines += line
        if (flow) placed.filter { !it.glyph.unicode.isNullOrBlank() }.singleOrNull()?.let { singles[line] = it }
    }

    /**
     * [piece] as a line of the page, or null when no text is left of it. Its text is made as
     * PageTextReader makes a line's: in the order it is read, with gaps between its words. With
     * [flow], also its runs, the glyphs [raised] in raised runs, each glyph in the link of [links]
     * (on the page as [piece]'s boxes are) it is in, and its family.
     */
    private fun made(piece: List<Placed?>, raised: Set<TextPosition>, links: LinkAreas?): SourceLine? {
        val placed = piece.filterNotNull()
        if (placed.isEmpty()) return null
        if (flow) return madeWithRuns(piece, placed, raised, links)
        val made = StringBuilder()
        var gap = false
        for ((glyph, mirrored) in Redactor.readingOrder(piece.map { it?.glyph })) {
            if (glyph == null) {
                gap = true
                continue
            }
            val unicode = glyph.unicode.orEmpty().let { if (mirrored) Redactor.mirror(it) else it }
            if (unicode.isEmpty()) continue
            if (gap && made.isNotEmpty()) made.append(ExportText.gap(made.codePointBefore(made.length), unicode.codePointAt(0)))
            gap = false
            made.append(unicode)
        }
        val text = ExportText.clean(made.toString()).trim()
        if (text.isEmpty()) return null
        val bold = placed.count { isBold(it.glyph.font) } * 2 > placed.size
        return SourceLine(
            text,
            placed.minOf { it.box.left }, placed.minOf { it.box.top }, placed.maxOf { it.box.right }, placed.maxOf { it.box.bottom },
            median(placed.map { it.size }), bold, rightToLeft(text),
        )
    }

    /**
     * [made] with [flow]: the line's text as runs, each glyph cleaned as [ExportText.clean] cleans a
     * line (with the character before it, which an Arabic ligature needs), a gap between words in the
     * run before it (in the next one after a raised number), the line trimmed at both ends. A glyph
     * is in the link of [links] its box's centre is in; a gap at a link's end goes out of it later
     * (see [WebLinks.trimmed]).
     */
    private fun madeWithRuns(piece: List<Placed?>, placed: List<Placed>, raised: Set<TextPosition>, links: LinkAreas?): SourceLine? {
        val linkOf = IdentityHashMap<TextPosition, String>()
        if (links != null) {
            for (p in placed) {
                links.addressAt((p.box.left + p.box.right) / 2, (p.box.top + p.box.bottom) / 2, p.size)?.let { linkOf[p.glyph] = it }
            }
        }
        val runs = ArrayList<FlowRun>()
        val current = StringBuilder()
        var style: FlowRun? = null
        fun close() {
            val open = style ?: return
            if (current.isNotEmpty()) runs += open.copy(text = current.toString())
            current.setLength(0)
        }
        var gap = false
        var before = -1
        for ((glyph, mirrored) in Redactor.readingOrder(shownOrder(piece))) {
            if (glyph == null) {
                gap = true
                continue
            }
            val raw = glyph.unicode.orEmpty().let { if (mirrored) Redactor.mirror(it) else it }
            val unicode = when {
                raw.isEmpty() -> raw
                raw.isBlank() -> raw.filter { !Character.isISOControl(it) || it == '\t' }
                before >= 0 && !Character.isWhitespace(before) -> String(Character.toChars(before)).let { ExportText.clean(it + raw).removePrefix(it) }
                else -> ExportText.clean(raw)
            }
            if (unicode.isEmpty()) continue
            val glyphStyle = FlowRun(
                "", bold = isBold(glyph.font) || isFlowBold(glyph.font) || glyph in outlinedBold, italic = isItalic(glyph), raised = glyph in raised,
                link = linkOf[glyph],
            )
            if (gap && before >= 0) {
                val space = ExportText.gap(before, unicode.codePointAt(0))
                if (style?.raised == true && !glyphStyle.raised) {
                    close()
                    style = glyphStyle
                }
                current.append(space)
            }
            gap = false
            if (style != glyphStyle) {
                close()
                style = glyphStyle
            }
            current.append(unicode)
            before = unicode.codePointBefore(unicode.length)
        }
        close()
        // Trimmed as a line's text is.
        while (runs.isNotEmpty() && runs.first().text.isBlank()) runs.removeAt(0)
        while (runs.isNotEmpty() && runs.last().text.isBlank()) runs.removeAt(runs.size - 1)
        if (runs.isEmpty()) return null
        runs[0] = runs[0].let { it.copy(text = it.text.trimStart()) }
        runs[runs.size - 1] = runs.last().let { it.copy(text = it.text.trimEnd()) }
        val text = runs.joinToString("") { it.text }
        if (text.isEmpty()) return null
        val bold = placed.count { isBold(it.glyph.font) } * 2 > placed.size
        val byFamily = IntArray(FlowFamily.entries.size)
        for (p in placed) byFamily[familyOf(p.glyph.font).ordinal] += max(1, lettersOf(p.glyph))
        val family = FlowFamily.entries.maxWith(compareBy<FlowFamily> { byFamily[it.ordinal] }.thenByDescending { it.ordinal })
        // Its box is that of its glyphs that show something, without the spaces at its ends, so the
        // space between two pieces of a line says whether a word ends between them (see [joinedPieces]),
        // nor a raised number, which would make it taller than its neighbours.
        val shown = placed.filter { !it.glyph.unicode.isNullOrBlank() && it.glyph !in raised }.ifEmpty { placed }
        return SourceLine(
            text,
            shown.minOf { it.box.left }, shown.minOf { it.box.top }, shown.maxOf { it.box.right }, shown.maxOf { it.box.bottom },
            median(placed.map { it.size }), bold, rightToLeft(text), runs, family,
        )
    }

    /**
     * With [flow]: [piece]'s glyphs left to right as they are shown, as [Redactor.readingOrder] takes
     * a line. A line with right-to-left letters may be drawn otherwise: Word draws it a word at a
     * time from the right, each word's glyphs from the left, and some PDFs a glyph at a time from the
     * right. Each run of glyphs drawn left to right (cut where a glyph starts more than [BACK_EM] of
     * its size before the one drawn before it) then goes where it stands across the page; read in
     * the order drawn, the words came out last first. A line without right-to-left letters, or drawn
     * left to right throughout, stays as it is drawn.
     */
    private fun shownOrder(piece: List<Placed?>): List<TextPosition?> {
        val glyphs = piece.map { it?.glyph }
        val rtl = piece.any { placed ->
            placed != null && placed.glyph.unicode.orEmpty().any { c ->
                Character.getDirectionality(c).let { it == Character.DIRECTIONALITY_RIGHT_TO_LEFT || it == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC }
            }
        }
        if (!rtl) return glyphs
        val runs = ArrayList<MutableList<Placed?>>()
        var last: Placed? = null
        for (placed in piece) {
            if (runs.isEmpty() || placed != null && last != null && placed.box.left < last.box.left - BACK_EM * placed.size) runs += ArrayList<Placed?>()
            runs.last() += placed
            if (placed != null) last = placed
        }
        if (runs.size == 1) return glyphs
        // Stable: runs that start at one place keep the order they are drawn in.
        return runs.sortedBy { run -> run.minOfOrNull { it?.box?.left ?: Float.MAX_VALUE } ?: Float.MAX_VALUE }.flatten().map { it?.glyph }
    }

    /**
     * The glyph's font size in points of the page: how long one unit up in its text space is on
     * the page (its text rendering matrix's "up"), which, unlike the size text extraction gives in
     * whole points, takes in a page drawn scaled down.
     */
    private fun sizeOf(glyph: TextPosition): Float {
        val trm = glyph.textMatrix
        return hypot(trm.shearX, trm.scaleY).takeIf { it.isFinite() && it > 0f } ?: glyph.fontSizeInPt.takeIf { it > 0f } ?: 1f
    }

    /** Whether [font] is bold: by its name (Bold, Black, Heavy, Semibold…), its weight (700 and more) or its flag. */
    private fun isBold(font: PDFont?): Boolean {
        if (font == null) return false
        return boldFonts.getOrPut(font) {
            val name = try { font.name } catch (_: RuntimeException) { null }.orEmpty()
            val descriptor = font.fontDescriptor
            BOLD_NAME.containsMatchIn(name) || descriptor != null && (descriptor.fontWeight >= 700f || descriptor.isForceBold)
        }
    }

    /**
     * With [flow], whether [font] is bold by more than [isBold] knows: a name TeX gives its bold fonts
     * (CMBX10), or Demi, or "-Medi" as URW names its Times in bold.
     */
    private fun isFlowBold(font: PDFont?): Boolean {
        if (font == null) return false
        return flowBoldFonts.getOrPut(font) { FLOW_BOLD_NAME.containsMatchIn(nameOf(font)) }
    }

    /** Whether [glyph] is italic: its font is (see [PageLineReader]), or its text is slanted more than [SLANT]. */
    private fun isItalic(glyph: TextPosition): Boolean {
        val font = glyph.font ?: return false
        val byFont = italicFonts.getOrPut(font) {
            val name = nameOf(font)
            val descriptor = font.fontDescriptor
            ITALIC_NAME.containsMatchIn(name) || ITALIC_SUFFIX.containsMatchIn(name) ||
                descriptor != null && (descriptor.isItalic || abs(descriptor.italicAngle) >= ITALIC_ANGLE)
        }
        if (byFont) return true
        if (font.isVertical) return false
        // Slanted: the text's "up" leans forward, along its baseline.
        val trm = glyph.textMatrix
        val baseX = trm.scaleX
        val baseY = trm.shearY
        val upX = trm.shearX
        val upY = trm.scaleY
        val lengths = hypot(baseX, baseY) * hypot(upX, upY)
        return lengths > 0f && (baseX * upX + baseY * upY) / lengths > SLANT
    }

    /**
     * The family of typeface [font] is: monospaced by its name (Courier, Consolas, "Mono"...) or its
     * descriptor's fixed pitch; without serifs by its name (Arial, Helvetica, Calibri, "Sans"...);
     * else with serifs, as most running text is.
     */
    private fun familyOf(font: PDFont?): FlowFamily {
        if (font == null) return FlowFamily.SERIF
        return families.getOrPut(font) {
            val name = nameOf(font)
            when {
                MONO_NAME.containsMatchIn(name) || font.fontDescriptor?.isFixedPitch == true -> FlowFamily.MONO
                SANS_NAME.containsMatchIn(name) -> FlowFamily.SANS
                else -> FlowFamily.SERIF
            }
        }
    }

    private fun nameOf(font: PDFont): String = try { font.name } catch (_: RuntimeException) { null }.orEmpty()

    /**
     * A glyph that runs up or down the page as shown, or upside down, [way] it runs ([DOWN], [UP] or
     * [UPSIDE_DOWN]), with its [box] on the page turned so that it runs left to right, and its place
     * in the order the page's glyphs are drawn.
     */
    private class Turned(val glyph: TextPosition, val way: Int, val box: GlyphBox, val size: Float, val gapBefore: Boolean, val lineStart: Boolean, val order: Int)

    /** Which way [glyph]'s line runs on the page as shown: [DOWN], [UP] or [UPSIDE_DOWN] within [TURN_SLOPE], else [TILTED]. Writing down the page runs down its "up". */
    private fun wayOf(glyph: TextPosition, frame: PageFrame): Int {
        val trm = glyph.textMatrix
        val font = glyph.font
        val vertical = font != null && glyph.characterCodes?.firstOrNull() != null && font.isVertical
        val vx = if (vertical) -trm.shearX else trm.scaleX
        val vy = if (vertical) -trm.scaleY else trm.shearY
        val (x0, y0) = frame.toShown(frame.left, frame.bottom)
        val (x1, y1) = frame.toShown(frame.left + vx, frame.bottom + vy)
        val dx = x1 - x0
        // Down the page as shown.
        val dy = y0 - y1
        if (!dx.isFinite() || !dy.isFinite() || dx == 0f && dy == 0f) return TILTED
        val along = abs(dx)
        val across = abs(dy)
        return when {
            dy > 0f && along <= TURN_SLOPE * across -> DOWN
            dy < 0f && along <= TURN_SLOPE * across -> UP
            dx < 0f && across <= TURN_SLOPE * along -> UPSIDE_DOWN
            else -> TILTED
        }
    }

    /** [box], on the page as shown, on the page turned so that text running [way] runs left to right. */
    private fun turnedBox(box: GlyphBox, way: Int, frame: PageFrame): GlyphBox {
        val width = frame.shownWidth
        val height = frame.shownHeight
        return when (way) {
            // Turned a quarter anticlockwise: the page's top is its left, its right its top.
            DOWN -> GlyphBox(box.top, width - box.right, box.bottom, width - box.left, across = true, level = true)
            // Turned a quarter clockwise: the page's bottom is its left, its left its top.
            UP -> GlyphBox(height - box.bottom, box.left, height - box.top, box.right, across = true, level = true)
            else -> GlyphBox(width - box.right, height - box.bottom, width - box.left, height - box.top, across = true, level = true)
        }
    }

    /** The page's [linkAreas] on the page turned so that text running [way] runs left to right (see [turnedBox]); null when it has none. */
    private fun turnedLinks(way: Int, frame: PageFrame): LinkAreas? {
        if (linkAreas.isEmpty()) return null
        val turnedAreas = linkAreas.map { area ->
            val box = turnedBox(GlyphBox(area.left, area.top, area.right, area.bottom, across = true), way, frame)
            LinkArea(area.address, box.left, box.top, box.right, box.bottom)
        }
        // Turned a quarter, the page is as wide as it was tall.
        return if (way == UPSIDE_DOWN) {
            LinkAreas(turnedAreas, frame.shownWidth, frame.shownHeight)
        } else {
            LinkAreas(turnedAreas, frame.shownHeight, frame.shownWidth)
        }
    }

    /**
     * The page's [turned] glyphs as lines, a group for each way they run, on the page turned so that
     * they run left to right: a glyph goes on the line before it when it is in its row and after it,
     * at most [GAP_EM] font sizes on; a gap text extraction found, or (where text extraction gave a
     * glyph a line of its own, as it does writing down the page) one of more than a quarter of a font
     * size, is a gap between words.
     */
    private fun turnedLines(frame: PageFrame): List<TurnedLines> {
        val groups = ArrayList<TurnedLines>()
        for (way in listOf(DOWN, UP, UPSIDE_DOWN)) {
            val glyphs = turned.filter { it.way == way }
            if (glyphs.isEmpty()) continue
            val links = turnedLinks(way, frame)
            val found = ArrayList<SourceLine>()
            var piece = ArrayList<Placed?>()
            var last: Turned? = null
            for (glyph in glyphs) {
                if (last != null) {
                    val size = max(glyph.size, last.size)
                    val overlap = min(glyph.box.bottom, last.box.bottom) - max(glyph.box.top, last.box.top)
                    val height = min(glyph.box.bottom - glyph.box.top, last.box.bottom - last.box.top)
                    val gap = glyph.box.left - last.box.right
                    if (overlap >= 0.3f * height && gap >= -0.5f * size && gap <= GAP_EM * size) {
                        if (glyph.gapBefore || glyph.lineStart && gap > 0.25f * size) piece += null
                    } else {
                        made(piece, emptySet(), links)?.let { found += it }
                        piece = ArrayList()
                    }
                }
                piece += Placed(glyph.glyph, glyph.box, glyph.size, glyph.box.bottom)
                last = glyph
            }
            made(piece, emptySet(), links)?.let { found += it }
            if (found.isEmpty()) continue
            val sideways = way != UPSIDE_DOWN
            groups += TurnedLines(found, if (sideways) frame.shownHeight else frame.shownWidth, if (sideways) frame.shownWidth else frame.shownHeight)
        }
        return groups
    }

    /**
     * With [flow]: [lines] with each piece of a line that text extraction gave as a line of its own
     * (right-to-left text drawn word by word, or a number in it) joined on to the piece before it:
     * one in its row, of about its size, just after it in its direction (at most [GAP_EM] font sizes
     * on), unless the piece before is a bullet or a number set apart from its text. A space goes
     * between them when they are apart by more than [WORD_SPACE] of their size.
     */
    private fun joinedPieces(lines: List<SourceLine>): List<SourceLine> {
        val joined = ArrayList<SourceLine>(lines.size)
        for (line in lines) {
            val before = joined.lastOrNull()
            val gap = before?.let { gapAfter(it, line) }
            if (before == null || gap == null || before in markerLines) {
                joined += line
                continue
            }
            val size = max(before.size, line.size)
            val space = if (gap > WORD_SPACE * size) " " else ""
            val runs = ArrayList(before.runs.ifEmpty { listOf(FlowRun(before.text, bold = before.bold)) })
            if (space.isNotEmpty()) {
                val last = runs.last()
                // In the link before it, which keeps it only when the next piece goes on with it (see WebLinks.trimmed).
                if (last.raised) runs += FlowRun(space, last.bold, last.italic, link = last.link) else runs[runs.size - 1] = last.copy(text = last.text + space)
            }
            runs += line.runs.ifEmpty { listOf(FlowRun(line.text, bold = line.bold)) }
            val text = before.text + space + line.text
            // Size, boldness and family as the longer piece has them.
            val main = if (before.text.length >= line.text.length) before else line
            joined[joined.size - 1] = SourceLine(
                text, min(before.left, line.left), min(before.top, line.top), max(before.right, line.right), max(before.bottom, line.bottom),
                main.size, main.bold, rightToLeft(text), runs, main.family,
            )
        }
        return joined
    }

    /** How far [next] starts after [line], in the direction they are written, when it goes on [line] (see [joinedPieces]); else null. */
    private fun gapAfter(line: SourceLine, next: SourceLine): Float? {
        val size = max(line.size, next.size)
        if (!(size > 0f) || max(line.size, next.size) > SAME_LINE_SIZE * min(line.size, next.size)) return null
        if (abs(line.top - next.top) > ROW_SHARE * size || abs(line.bottom - next.bottom) > ROW_SHARE * size) return null
        val rtl = if (line.text.any(Char::isLetter)) line.rtl else next.rtl
        val gap = if (rtl) line.left - next.right else next.left - line.right
        return gap.takeIf { it >= -ROW_SHARE * size && it <= GAP_EM * size }
    }

    override fun endPage(page: PDPage) {
        endLine()
        val frame = frame
        // Before the turned lines are made: vertical writing drawn upright goes among them.
        val level = if (flow && frame != null) withoutStacked(lines, frame) else lines
        val turnedText = if (flow && frame != null) turnedLines(frame) else emptyList()
        read = PageLines(if (flow) joinedPieces(level) else ArrayList(lines), hasText = lineLetters > 0 || turnedLetters >= TURNED_LETTERS, turnedText)
    }

    /**
     * With [flow]: [lines] without the glyphs of vertical writing drawn upright, each under the one
     * before, as a word processor draws Chinese or Japanese written down the page (in a font that
     * isn't vertical, which [turnedLines] reads as it reads text running down the page). Text
     * extraction gives each such glyph a line of its own, and grouping would read the glyphs side by
     * side across the columns. A page is written so when at least half of its letters are in runs of
     * [STACKED_GLYPHS] or more lines of one glyph, each just under the one before in the order they
     * are drawn (see [stacksOn]); then every line of one glyph of the page (its punctuation too) goes
     * into [turned] as text running down it, in the order drawn, where the columns become lines.
     */
    private fun withoutStacked(lines: List<SourceLine>, frame: PageFrame): List<SourceLine> {
        if (singles.size < STACKED_GLYPHS) return lines
        // The letters in runs long enough: a column of figures (a table's) has none.
        var stacked = 0
        var run = 0
        var runLetters = 0
        var previous: Placed? = null
        for (line in lines) {
            val glyph = singles[line]
            if (glyph == null || previous == null || !stacksOn(previous, glyph)) {
                if (run >= STACKED_GLYPHS) stacked += runLetters
                run = 0
                runLetters = 0
            }
            if (glyph != null) {
                run++
                runLetters += line.text.count(Char::isLetter)
            }
            previous = glyph
        }
        if (run >= STACKED_GLYPHS) stacked += runLetters
        val letters = lines.sumOf { line -> line.text.count(Char::isLetter) }
        if (stacked == 0 || stacked * 2 < letters) return lines
        for (line in lines) {
            val glyph = singles[line] ?: continue
            turned += Turned(glyph.glyph, DOWN, turnedBox(glyph.box, DOWN, frame), glyph.size, gapBefore = false, lineStart = true, order = glyph.order)
        }
        turned.sortBy { it.order }
        return lines.filter { it !in singles }
    }

    /** Whether [below] is the next glyph down a column after [above]: under it, of about its size, at most [STACKED_GAP_EM] of it apart. */
    private fun stacksOn(above: Placed, below: Placed): Boolean {
        val size = max(above.size, below.size)
        if (!(size > 0f) || size > SAME_LINE_SIZE * min(above.size, below.size)) return false
        val overlap = min(above.box.right, below.box.right) - max(above.box.left, below.box.left)
        val gap = below.box.top - above.box.bottom
        return overlap >= 0.5f * min(above.box.right - above.box.left, below.box.right - below.box.left) &&
            gap >= -ROW_SHARE * size && gap <= STACKED_GAP_EM * size
    }

    private object NoWriter : Writer() {
        override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
        override fun flush() = Unit
        override fun close() = Unit
    }

    companion object {
        /** How far outside the crop box, in points, a glyph may start and still be read; and a link's /QuadPoints outside its /Rect. */
        private const val SPARE = 1f

        /** The most web links a page's text is put in: more are plain text (a page drawn to slow the reading down). */
        private const val MAX_LINKS = 20_000

        /** Glyphs further apart than this many font sizes are in lines of their own. */
        const val GAP_EM = 1.5f

        /**
         * A page with this many letters or more in text it doesn't translate (a turned table, a page of
         * text running up it) has text; fewer (a watermark, a stamp, a code) don't make a scan text.
         */
        const val TURNED_LETTERS = 40

        private val BOLD_NAME = Regex("bold|black|heavy", RegexOption.IGNORE_CASE)

        /** Bold by a name [BOLD_NAME] misses: TeX's bold fonts, Demi, URW's "-Medi". */
        private val FLOW_BOLD_NAME = Regex("(?:^|\\+)(?:CMBX|CMB\\d|CMSSBX|SFBX|SFSX)|demi|-medi\$", RegexOption.IGNORE_CASE)

        /** Italic by its name, in any case… */
        private val ITALIC_NAME = Regex("italic|oblique|slanted|kursiv|cursiva|corsivo", RegexOption.IGNORE_CASE)

        /** …or ending "It" after a word, as Adobe names them ("MinionPro-It", "MyriadPro-BoldIt"). */
        private val ITALIC_SUFFIX = Regex("(?<=[a-z\\-,])It$")

        /** A font slanted this many degrees or more is italic. */
        private const val ITALIC_ANGLE = 4f

        /** Text whose "up" leans forward more than this (the sine of about 8 degrees) is italic. */
        private const val SLANT = 0.14f

        private val MONO_NAME = Regex(
            "mono|courier|consol|menlo|monaco|typewriter|inconsolata|fixedsys|letter ?gothic|andale|lucida ?console|" +
                "(?:^|\\+)(?:CMTT|CMITT|CMSLTT|SFTT|LMMono|txtt|pcrr)",
            RegexOption.IGNORE_CASE,
        )
        private val SANS_NAME = Regex(
            "sans|arial|helvet|verdana|tahoma|calibri|carlito|aptos|segoe|roboto|futura|frutiger|univers|myriad|gill|" +
                "trebuchet|franklin|avenir|lato|montserrat|raleway|ubuntu|candara|corbel|geneva|optima|eurostile|nunito|" +
                "poppins|bahnschrift|grotesk|grotesque|akzidenz|klavika|proxima|gotham|whitney|gothic|heiti|yahei|meiryo|" +
                "malgun|dotum|gulim|arimo|(?:^|\\+|-)DIN|(?:^|\\+)(?:Inter|CMSS|SFSS|LMSans|phvr|uhvr)",
            RegexOption.IGNORE_CASE,
        )

        /** Ways a line runs on the page as shown, besides left to right (see [wayOf]). */
        private const val DOWN = 0
        private const val UP = 1
        private const val UPSIDE_DOWN = 2
        private const val TILTED = -1

        /** Vertical writing drawn upright has runs of at least this many glyphs, one under the other (see [withoutStacked])… */
        private const val STACKED_GLYPHS = 4

        /** …each at most this share of their size under the one before. */
        private const val STACKED_GAP_EM = 0.5f

        /** A glyph drawn starting this share of its size or more before the one drawn before it starts a run of its own (see [shownOrder]). */
        private const val BACK_EM = 0.1f

        /** Two pieces of one line further apart than this share of their size have a word's end between them. */
        private const val WORD_SPACE = 0.12f

        /** Pieces of one line are within this ratio of each other's size… */
        private const val SAME_LINE_SIZE = 1.3f

        /** …and their tops and bottoms within this share of it. */
        private const val ROW_SHARE = 0.3f

        /** A line running this far off straight for each point it runs (about 10 degrees) runs straight still. */
        private const val TURN_SLOPE = 0.18f

        /** A bullet, a dash, a symbol font's bullet, or an item's number or letter: "1.", "(2)", "a)", "iv.". */
        private val LIST_MARK = Regex("[•◦▪▫‣⁃∙●○■□►▸▹➢➤✓✔✗✘·*\\-–—\\uE000-\\uF8FF]|\\(?\\d{1,3}[.)]|\\(?[a-zA-Z][.)]|\\(?[ivxIVX]{1,5}[.)]")

        /** A clause's number: "3.1", "4.2.1", "2.3.". */
        private val CLAUSE_MARK = Regex("\\d{1,3}(?:\\.\\d{1,3})+\\.?")

        /** A note's number or sign, as footnotes start with. */
        private val NOTE_MARK = Regex("\\d{1,3}|[*†‡§]{1,3}")

        /** A mark this many font sizes or more before its text goes apart from it… */
        private const val MARKER_GAP_EM = 0.5f

        /** …as does a note's number smaller than this share of the text's size… */
        private const val SMALL_MARK = 0.8f

        /** …and, after a word, its baseline raised this share of the text's size or more above the text's. */
        private const val RAISED_EM = 0.15f

        /** Closing punctuation a note's number may follow. */
        private const val AFTER_WORD = ".,;:!?)]»”’\"'"

        /** Whether most of [text]'s letters are written right to left: Hebrew, Arabic, Syriac, Thaana. */
        fun rightToLeft(text: String): Boolean {
            var rtl = 0
            var letters = 0
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                i += Character.charCount(cp)
                if (!Character.isLetter(cp)) continue
                letters++
                val direction = Character.getDirectionality(cp)
                if (direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT || direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) rtl++
            }
            return rtl * 2 > letters
        }

        fun median(values: List<Float>): Float {
            val sorted = values.sorted()
            val middle = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
        }
    }
}
