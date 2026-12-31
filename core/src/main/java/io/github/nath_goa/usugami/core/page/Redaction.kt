package io.github.nath_goa.usugami.core.page

import java.io.ByteArrayOutputStream
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A box Redact PDF blacks out, on page [page] (zero-based) as it is shown: its crop box, turned by
 * its /Rotate. Its sides are fractions of that page: [left] and [right] from its left edge, [top]
 * and [bottom] from its top edge, as on a screen. The preview and the saved page both work from
 * these, so they match whatever size each is drawn at. [down] marks a box Find text put over a
 * line that runs down the page as shown (writing in columns, or a page turned on its side): its
 * line goes from the top edge to the bottom one (see [Redaction.wholeLines]).
 */
data class RedactBox(val page: Int, val left: Float, val top: Float, val right: Float, val bottom: Float, val down: Boolean = false) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * A glyph's box on a page as shown, in points from the page's top-left corner (y down). [across]
 * says whether its line of text runs across the page, rather than up or down it; [level] whether
 * it runs left to right across it within about 10 degrees, not tilted (a stamp, a watermark) or
 * upside down.
 */
data class GlyphBox(val left: Float, val top: Float, val right: Float, val bottom: Float, val across: Boolean, val level: Boolean = across) {
    /**
     * Whether its line runs down the page, for "Black out the whole line": not across it, and not
     * level either. A narrow letter raised off its line (a note's number) has an advance that looks
     * steep, but its baseline is level: it is on a line across.
     */
    val runsDown: Boolean get() = !across && !level
}

/**
 * The lines of text on one page as shown, for "Black out the whole line": where each piece of a
 * line lies, in fractions of the page as a [RedactBox] has them, and whether it runs down the page.
 * A page is read once (see [of]); what a box on it becomes is worked out from the box and these
 * each time it is needed (see [Redaction.wholeLines]), so a box drawn, moved or sized needs nothing
 * new.
 */
class PageLines private constructor(
    /** Four numbers for each piece: left, top, right, bottom. */
    private val pieces: FloatArray,
    /** For each piece, whether its line runs down the page. */
    private val runsDown: BooleanArray,
    /** What every box on the page counts as lying on, whatever it covers: [ACROSS], [DOWN], both or neither. */
    val always: Int,
) {
    /**
     * Which way the lines [box] lies on run: [ACROSS], [DOWN], both, or 0 for none. A box lies on a
     * piece of a line it covers some of; one that only touches its edge doesn't.
     */
    fun under(box: RedactBox): Int {
        var found = always
        for (i in runsDown.indices) {
            if (found == ACROSS or DOWN) break
            val way = if (runsDown[i]) DOWN else ACROSS
            if (found and way != 0) continue
            if (box.left < pieces[4 * i + 2] && pieces[4 * i] < box.right && box.top < pieces[4 * i + 3] && pieces[4 * i + 1] < box.bottom) found = found or way
        }
        return found
    }

    companion object {
        /** A line that runs across the page, from left to right or the other way. */
        const val ACROSS = 1

        /** A line that runs down the page (or up it). */
        const val DOWN = 2

        /** A page with more pieces of lines than this, some running down it, keeps none: every box there counts as lying on both kinds. */
        const val MAX_PIECES = 2048

        /** A page where nothing runs down: a box there lies on no line that would make it more than it was. */
        val PLAIN = PageLines(FloatArray(0), BooleanArray(0), 0)

        /** A page whose text couldn't all be placed, and nothing on it runs down: every box counts as lying on a line across. */
        private val PLAIN_UNREAD = PageLines(FloatArray(0), BooleanArray(0), ACROSS)

        /**
         * The lines of a page [shownWidth] × [shownHeight] points big made of [glyphs], in the order
         * text extraction read them: glyphs that carry on one another's line are one piece (as Find
         * text's boxes go, see [Redaction.boxesFor]), with no margin round them. [allRead] says that
         * every glyph of the page had a place: where some text had none, what it is and which way it
         * runs isn't known, and every box on the page is stretched across the page, as it always was,
         * besides along a line it lies on that runs down.
         */
        fun of(glyphs: List<GlyphBox>, shownWidth: Float, shownHeight: Float, allRead: Boolean): PageLines {
            require(shownWidth > 0 && shownHeight > 0)
            // Most pages: a box there is stretched across, as it always was, and nothing need be kept.
            if (glyphs.none { it.runsDown }) return if (allRead) PLAIN else PLAIN_UNREAD
            val always = if (allRead) 0 else ACROSS
            val lines = Redaction.lines(glyphs)
            if (lines.size > MAX_PIECES) return PageLines(FloatArray(0), BooleanArray(0), ACROSS or DOWN)
            val pieces = FloatArray(4 * lines.size)
            val runsDown = BooleanArray(lines.size)
            lines.forEachIndexed { i, line ->
                pieces[4 * i] = line.left / shownWidth
                pieces[4 * i + 1] = line.top / shownHeight
                pieces[4 * i + 2] = line.right / shownWidth
                pieces[4 * i + 3] = line.bottom / shownHeight
                runsDown[i] = line.runsDown
            }
            return PageLines(pieces, runsDown, always)
        }
    }
}

object Redaction {
    /** Redacted pages are drawn at this resolution, where even small print stays easy to read… */
    const val DPI = 200

    /** …but with at most this many pixels, so that a poster-sized page still fits in memory. */
    const val MAX_PIXELS = 12_000_000

    /** The smallest a box gets, as a share of the page's width and of its height. */
    const val MIN_SIZE = 0.005f

    /** Each arrow or size button moves or changes a box by this share of the page. */
    const val STEP = 0.005f

    /** More boxes than this aren't kept: they live in the screen's saved state. */
    const val MAX_BOXES = 2000

    /** A box Find text puts around a line of a match reaches this share of the line's height beyond its letters. */
    const val TEXT_MARGIN = 0.15f

    /** The box with corners ([x0], [y0]) and ([x1], [y1]), in either order, cut to the page. */
    fun between(page: Int, x0: Float, y0: Float, x1: Float, y1: Float): RedactBox = RedactBox(
        page,
        min(x0, x1).coerceIn(0f, 1f),
        min(y0, y1).coerceIn(0f, 1f),
        max(x0, x1).coerceIn(0f, 1f),
        max(y0, y1).coerceIn(0f, 1f),
    )

    /** [box] at least [MIN_SIZE] wide and tall, moved as little as needed to be wholly on the page. */
    fun clamp(box: RedactBox): RedactBox {
        val width = box.width.coerceIn(MIN_SIZE, 1f)
        val height = box.height.coerceIn(MIN_SIZE, 1f)
        val left = box.left.coerceIn(0f, 1f - width)
        val top = box.top.coerceIn(0f, 1f - height)
        return RedactBox(box.page, left, top, left + width, top + height, box.down)
    }

    /**
     * [box] along every whole line it lies on, as thick as it was: what is saved, and what the
     * preview shows, when boxes cover whole lines. A box as long as the words it hides tells how
     * long they were, and with the font's widths that can be enough to tell a short name; one along
     * the whole line tells only which line they were on.
     *
     * [lines] are those of its page (see [PageLines]), whoever made the box. A box on a line that
     * runs down the page (writing in columns, or a page turned on its side) goes from the top edge
     * of the page to the bottom one, as does one Find text put on such a line ([RedactBox.down])
     * wherever it is now. A box on a line across the page goes from its left edge to the right one,
     * and so does a box on no line, or on a page whose lines aren't known (null): a scan, a page
     * that can't be read. A box on lines running both ways becomes both: two boxes.
     *
     * A box of the smallest size stays as it is: Find text puts one at the corner of a comment, a
     * link or a field that holds what it looked for, which hides no words, and along the line it
     * would only black out others.
     */
    fun wholeLines(box: RedactBox, lines: PageLines?): List<RedactBox> {
        if (isMark(box)) return listOf(box)
        val on = lines?.under(box) ?: 0
        val down = box.down || on and PageLines.DOWN != 0
        val across = on and PageLines.ACROSS != 0 || !down
        return listOfNotNull(
            if (across) box.copy(left = 0f, right = 1f) else null,
            if (down) box.copy(top = 0f, bottom = 1f) else null,
        )
    }

    /**
     * The boxes saved for [boxes]: themselves, or, with [wholeLines], each along the whole lines it
     * lies on (see [wholeLines]), with the [lines] of its page.
     */
    fun saved(boxes: List<RedactBox>, wholeLines: Boolean, lines: Map<Int, PageLines>): List<RedactBox> =
        if (wholeLines) boxes.flatMap { wholeLines(it, lines[it.page]) } else boxes

    /** The pages of [boxes] whose lines aren't in [lines], though a box there needs them (see [wholeLines]). */
    fun unreadPages(boxes: List<RedactBox>, lines: Map<Int, PageLines>): Set<Int> =
        boxes.filterNot { isMark(it) || it.page in lines }.mapTo(HashSet()) { it.page }

    /** Whether [box] is of the smallest size, as Find text's mark at the corner of a comment is (see [wholeLines]). */
    private fun isMark(box: RedactBox): Boolean = box.width <= MIN_SIZE * 1.01f && box.height <= MIN_SIZE * 1.01f

    /** [box] moved by [dx] and [dy], the same size, stopping at the edges of the page. */
    fun moved(box: RedactBox, dx: Float, dy: Float): RedactBox =
        clamp(RedactBox(box.page, box.left + dx, box.top + dy, box.right + dx, box.bottom + dy, box.down))

    /** [box] made [dw] wider and [dh] taller around its centre, at least [MIN_SIZE], on the page. */
    fun resized(box: RedactBox, dw: Float, dh: Float): RedactBox {
        val width = (box.width + dw).coerceIn(MIN_SIZE, 1f)
        val height = (box.height + dh).coerceIn(MIN_SIZE, 1f)
        val centerX = (box.left + box.right) / 2
        val centerY = (box.top + box.bottom) / 2
        return clamp(RedactBox(box.page, centerX - width / 2, centerY - height / 2, centerX + width / 2, centerY + height / 2, box.down))
    }

    /** [box] with its bottom-right corner dragged to ([right], [bottom]); its top-left corner stays. */
    fun withCorner(box: RedactBox, right: Float, bottom: Float): RedactBox = clamp(
        box.copy(right = right.coerceIn(box.left + MIN_SIZE, 1f), bottom = bottom.coerceIn(box.top + MIN_SIZE, 1f)),
    )

    /**
     * A new box for the "Add box" button on a page [shownWidth] × [shownHeight] points big: two
     * inches wide and a line of text tall, centred across the page. [offset], the number of boxes
     * already on the page, moves it down a little each time, so boxes don't land on each other.
     */
    fun default(page: Int, shownWidth: Float, shownHeight: Float, offset: Int): RedactBox {
        require(shownWidth > 0 && shownHeight > 0)
        val width = min(144f / shownWidth, 0.6f)
        val height = min(24f / shownHeight, 0.2f)
        val centerY = 0.2f + (Math.floorMod(offset, 1000) * 0.07f + 0.3f) % 0.6f
        return clamp(RedactBox(page, 0.5f - width / 2, centerY - height / 2, 0.5f + width / 2, centerY + height / 2))
    }

    /** How many pixels wide and tall a page [shownWidth] × [shownHeight] points big is drawn. */
    fun pixelSize(shownWidth: Float, shownHeight: Float, dpi: Int = DPI): Pair<Int, Int> {
        require(shownWidth > 0 && shownHeight > 0)
        val perPoint = min(dpi / 72f, sqrt(MAX_PIXELS / (shownWidth.toDouble() * shownHeight)).toFloat())
        return max(1, (shownWidth * perPoint).roundToInt()) to max(1, (shownHeight * perPoint).roundToInt())
    }

    /**
     * The pixels [box] covers in a picture of its page [width] × [height] pixels big, as left, top,
     * right and bottom (right and bottom exclusive). Rounded outwards: a pixel the box only partly
     * covers is blacked out too.
     */
    fun pixelBounds(box: RedactBox, width: Int, height: Int): IntArray = intArrayOf(
        floor(box.left * width).toInt().coerceIn(0, width),
        floor(box.top * height).toInt().coerceIn(0, height),
        ceil(box.right * width).toInt().coerceIn(0, width),
        ceil(box.bottom * height).toInt().coerceIn(0, height),
    )

    /**
     * The index in [boxes] of the box on [page] at ([x], [y]), counting a box as [reachX] and
     * [reachY] bigger on each side, so a thin box is easy to tap; -1 for none. Of boxes on top of
     * each other, the smallest wins, so a small box inside a big one can still be picked.
     */
    fun hit(boxes: List<RedactBox>, page: Int, x: Float, y: Float, reachX: Float, reachY: Float): Int {
        var best = -1
        var bestArea = Float.MAX_VALUE
        boxes.forEachIndexed { index, box ->
            if (box.page != page) return@forEachIndexed
            if (x < box.left - reachX || x > box.right + reachX || y < box.top - reachY || y > box.bottom + reachY) return@forEachIndexed
            val area = box.width * box.height
            if (area < bestArea) {
                best = index
                bestArea = area
            }
        }
        return best
    }

    /**
     * Where box [was], at [index] when it was touched, is in [boxes] now: still at [index], or moved
     * up the list because a box before it was deleted meanwhile; -1 once it has been changed or
     * deleted itself.
     */
    fun find(boxes: List<RedactBox>, index: Int, was: RedactBox): Int =
        if (boxes.getOrNull(index) == was) index else boxes.indexOf(was)

    /** Whether [a] and [b] are the same box, give or take a rounding error. */
    fun same(a: RedactBox, b: RedactBox): Boolean = a.page == b.page &&
        abs(a.left - b.left) < 1e-4f && abs(a.top - b.top) < 1e-4f && abs(a.right - b.right) < 1e-4f && abs(a.bottom - b.bottom) < 1e-4f

    /**
     * [boxes] as numbers, five for each, as the screen's saved state keeps them. The page of a box
     * [RedactBox.down] is kept as -1 - page: boxes saved before that mark existed read the same.
     */
    fun pack(boxes: List<RedactBox>): FloatArray = FloatArray(boxes.size * 5).also { values ->
        boxes.forEachIndexed { i, box ->
            values[5 * i] = if (box.down) -1f - box.page else box.page.toFloat()
            values[5 * i + 1] = box.left
            values[5 * i + 2] = box.top
            values[5 * i + 3] = box.right
            values[5 * i + 4] = box.bottom
        }
    }

    /** The boxes [pack] made [values] from. */
    fun unpack(values: FloatArray): List<RedactBox> = (0 until values.size / 5).map { i ->
        val page = values[5 * i].roundToInt()
        RedactBox(if (page < 0) -1 - page else page, values[5 * i + 1], values[5 * i + 2], values[5 * i + 3], values[5 * i + 4], down = page < 0)
    }

    /**
     * Whether the file name [name] holds [term], a text Find text looked for: all of it, however
     * its words are joined there (John_Smith, john-smith, JohnSmith), or one of its words of three
     * letters or more (Smith_J_report for "John Smith"). The redacted PDF is then not named after
     * the file it was made from. A short word may be found inside another: the worse that does is
     * a plainer name than needed.
     */
    fun nameHolds(name: String, term: String): Boolean {
        fun words(text: String) = PageText.normalize(text).lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { it.isNotEmpty() }
        val wanted = words(term)
        if (wanted.isEmpty()) return false
        val held = words(name).joinToString("")
        return wanted.joinToString("") in held || wanted.any { it.length >= 3 && it in held }
    }

    /**
     * [address] (where a link leads, or a file's name) as it is kept and as a person reads it: its
     * %-escapes turned into the letters they stand for, with "+" left as it is and read as a space.
     * A PDF keeps a web address in plain ASCII, so a name in it with a space or an accent is there
     * only as escapes (Jane%20Smith, Jos%C3%A9). A % that starts no escape stays as it is.
     */
    fun addressForms(address: String): List<String> {
        if ('%' !in address && '+' !in address) return listOf(address)
        return listOf(address, unescaped(address, plusIsSpace = false), unescaped(address, plusIsSpace = true)).distinct()
    }

    private fun unescaped(address: String, plusIsSpace: Boolean): String {
        val out = StringBuilder(address.length)
        // The bytes of a run of escapes, which together are the UTF-8 of their letters.
        val bytes = ByteArrayOutputStream()
        fun letters() {
            if (bytes.size() == 0) return
            out.append(String(bytes.toByteArray(), Charsets.UTF_8))
            bytes.reset()
        }
        var i = 0
        while (i < address.length) {
            val c = address[i]
            if (c == '%' && i + 2 < address.length) {
                val high = hexDigit(address[i + 1])
                val low = hexDigit(address[i + 2])
                if (high >= 0 && low >= 0) {
                    bytes.write(high * 16 + low)
                    i += 3
                    continue
                }
            }
            letters()
            out.append(if (plusIsSpace && c == '+') ' ' else c)
            i++
        }
        letters()
        return out.toString()
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    /**
     * Boxes over the glyphs of one match of Find text, given in reading order on a page [shownWidth]
     * × [shownHeight] points big: one box for each line the match is on, reaching [TEXT_MARGIN] of
     * the line's height beyond the letters. A line that runs at a slant, as a watermark across the
     * page, gets a box for each few of its glyphs, none much thicker than the line (see [lines]),
     * not one upright box over its whole slant and the page's other text there.
     */
    fun boxesFor(page: Int, glyphs: List<GlyphBox>, shownWidth: Float, shownHeight: Float): List<RedactBox> {
        require(shownWidth > 0 && shownHeight > 0)
        return lines(glyphs).map { line ->
            val thickness = if (line.across) line.bottom - line.top else line.right - line.left
            val pad = max(0.5f, TEXT_MARGIN * thickness)
            clamp(between(page, (line.left - pad) / shownWidth, (line.top - pad) / shownHeight, (line.right + pad) / shownWidth, (line.bottom + pad) / shownHeight).copy(down = line.runsDown))
        }
    }

    /**
     * [glyphs], in the order they are read, as pieces of lines: a glyph that carries on the line of
     * the one before it (see [sameLine]) joins its piece, unless that would make the piece thicker
     * than half as much again as its tallest glyph's box: along a line at a slant the box over its
     * glyphs grows thicker with each one.
     */
    internal fun lines(glyphs: List<GlyphBox>): List<LinePiece> {
        val lines = ArrayList<LinePiece>()
        for (glyph in glyphs) {
            val line = lines.lastOrNull()
            if (line != null && line.takes(glyph)) line.add(glyph) else lines += LinePiece(glyph)
        }
        return lines
    }

    /** A piece of a line of text (see [lines]): the box round its glyphs, and whether it runs across the page. */
    internal class LinePiece(first: GlyphBox) {
        var left = first.left
            private set
        var top = first.top
            private set
        var right = first.right
            private set
        var bottom = first.bottom
            private set
        val across = first.across

        /** Whether the line runs down the page: not across it, and not level either (see [GlyphBox.runsDown]). */
        val runsDown = first.runsDown
        private var last = first
        private var tallest = max(first.right - first.left, first.bottom - first.top)

        /** Whether [glyph] carries on this piece, which then stays thin. */
        fun takes(glyph: GlyphBox): Boolean {
            if (!sameLine(last, glyph)) return false
            val width = max(glyph.right, right) - min(glyph.left, left)
            val height = max(glyph.bottom, bottom) - min(glyph.top, top)
            return min(width, height) <= 1.5f * max(tallest, max(glyph.right - glyph.left, glyph.bottom - glyph.top))
        }

        fun add(glyph: GlyphBox) {
            left = min(left, glyph.left)
            top = min(top, glyph.top)
            right = max(right, glyph.right)
            bottom = max(bottom, glyph.bottom)
            tallest = max(tallest, max(glyph.right - glyph.left, glyph.bottom - glyph.top))
            last = glyph
        }
    }

    /** Whether [b] carries on the line [a] is on: the same direction, side by side, not far apart. */
    private fun sameLine(a: GlyphBox, b: GlyphBox): Boolean {
        if (a.across != b.across) return false
        // Along the line and across it, in the line's own direction.
        val (aStart, aEnd, aLow, aHigh) = if (a.across) listOf(a.left, a.right, a.top, a.bottom) else listOf(a.top, a.bottom, a.left, a.right)
        val (bStart, bEnd, bLow, bHigh) = if (a.across) listOf(b.left, b.right, b.top, b.bottom) else listOf(b.top, b.bottom, b.left, b.right)
        val thickness = max(aHigh - aLow, bHigh - bLow)
        val overlap = min(aHigh, bHigh) - max(aLow, bLow)
        if (overlap < 0.5f * min(aHigh - aLow, bHigh - bLow)) return false
        val gap = max(bStart - aEnd, aStart - bEnd)
        return gap <= 3 * thickness
    }

    /**
     * Whether [b] is the next letter after [a] in a line of vertical writing: in the same line
     * (side by side across it), and no further from it than half a letter.
     */
    fun follows(a: GlyphBox, b: GlyphBox): Boolean {
        if (!sameLine(a, b)) return false
        val gap = if (a.across) max(b.left - a.right, a.left - b.right) else max(b.top - a.bottom, a.top - b.bottom)
        val length = if (a.across) max(a.right - a.left, b.right - b.left) else max(a.bottom - a.top, b.bottom - b.top)
        return gap <= 0.5f * length
    }

    /**
     * [pages] (zero-based) as a notice lists them: "3", or "2, 5-7". With more than [most] numbers
     * and ranges, the first [most] and "…".
     */
    fun pageList(pages: Collection<Int>, most: Int = 8): String {
        val parts = PdfPageSelection.format(pages).split(',')
        return if (parts.size <= most) parts.joinToString(", ") else parts.take(most).joinToString(", ") + "…"
    }
}

/**
 * A page's text, for Find text: each character knows the glyph it came from. Letters are compared
 * ignoring case and accents (é finds e), and every gap between words or lines is a single space,
 * so a phrase is found across a line break. Letter-spaced text, such as a name in a heading set in
 * S P A C E D capitals, is read with a gap between each two letters, and a word that breaks after
 * a hyphen at the end of a line, such as a double-barrelled name or an email address, with a line
 * break after the hyphen: a match may cross those (see [Builder.gap] and [Builder.lineBreak]).
 *
 * Chinese and Japanese are written without spaces between words and break a line at any
 * character, so a match may cross any break beside one of their characters, a space too (山田　太郎
 * is found by 山田太郎); Korean separates words with spaces but breaks a line inside a word, so a
 * match may cross a line break between two of its letters, not a space. Full-width and half-width
 * forms are the ordinary letters (see [fold]).
 */
class PageText private constructor(val text: String, private val owners: IntArray, private val inWord: BooleanArray, private val lines: BooleanArray, private val breaks: ByteArray) {
    class Builder {
        private val text = StringBuilder()
        private var owners = IntArray(256)

        /** For each space, whether it is a [SPACE], a [GAP], a [HYPHEN_BREAK] or a [LINE] break. */
        private var kinds = ByteArray(256)

        /** For each space, whether a line ends there, also where the PDF has a space there as well, which [kinds] has instead. */
        private var ends = BooleanArray(256)

        /** Whether the last glyph read as nothing but a soft hyphen, the hyphen of a word broken at a line's end. */
        private var softHyphen = false

        private fun append(c: Char, owner: Int, kind: Byte = SPACE) {
            if (text.length == owners.size) {
                owners = owners.copyOf(owners.size * 2)
                kinds = kinds.copyOf(owners.size)
                ends = ends.copyOf(owners.size)
            }
            owners[text.length] = owner
            kinds[text.length] = kind
            text.append(c)
            softHyphen = false
        }

        /** Adds glyph [index], which reads as [unicode]. */
        fun glyph(index: Int, unicode: String) {
            val folded = fold(unicode)
            for (c in folded) if (c == ' ') space() else append(c, index)
            if (folded.isEmpty() && SOFT_HYPHEN in unicode) softHyphen = true
        }

        /** A break between words. */
        fun space() {
            if (text.isEmpty()) return
            if (text.last() == ' ') kinds[text.length - 1] = SPACE else append(' ', -1)
        }

        /**
         * A gap between two glyphs where the PDF has no space: a break between words, or the
         * spacing between the letters of letter-spaced text. Between two lone letters it may be
         * either, so a match may cross it, as it may beside a Chinese or Japanese character;
         * elsewhere it is a space.
         */
        fun gap() {
            if (text.isNotEmpty() && text.last() != ' ') append(' ', -1, GAP)
        }

        /**
         * A break between lines. After a hyphen it may break a word, so a match may cross it, and
         * the hyphen too; so may it beside a Chinese or Japanese character, and between two Korean
         * letters. Otherwise it is a space.
         */
        fun lineBreak() {
            if (text.isEmpty()) return
            val last = text.length - 1
            when {
                // Several breaks in a row (a line's and a paragraph's) are one.
                text[last] == ' ' -> if (kinds[last] == GAP) kinds[last] = LINE
                softHyphen || text[last] == '-' -> append(' ', -1, HYPHEN_BREAK)
                else -> append(' ', -1, LINE)
            }
            ends[text.length - 1] = true
        }

        /**
         * The text read so far, with what a match may cross where it has none of its letters: a
         * gap between two lone glyphs, a hyphen break with the hyphen before it, a break of any
         * kind beside a Chinese or Japanese character, and a line break between two Korean letters.
         */
        fun build(): PageText {
            val length = text.length
            val owners = owners.copyOf(length)
            // A word that is a single glyph (one that reads as several letters too) between two spaces.
            fun lone(from: Int, step: Int): Boolean {
                var k = from
                while (k in 0 until length && text[k] != ' ') {
                    if (owners[k] != owners[from]) return false
                    k += step
                }
                return k != from
            }
            fun before(k: Int) = if (k > 0) text.codePointBefore(k) else -1
            fun after(k: Int) = if (k + 1 < length) text.codePointAt(k + 1) else -1
            val inWord = BooleanArray(length) { k ->
                when {
                    text[k] != ' ' -> text[k] == '-' && k + 1 < length && kinds[k + 1] == HYPHEN_BREAK
                    kinds[k] == HYPHEN_BREAK -> true
                    // Chinese and Japanese are written without spaces between words, and a line
                    // breaks at any character: a break of any kind beside one may be inside a word.
                    unspaced(before(k)) || unspaced(after(k)) -> true
                    kinds[k] == GAP -> lone(k - 1, -1) && lone(k + 1, 1)
                    // Korean has spaces between words, but breaks a line inside a word too.
                    kinds[k] == LINE -> hangul(before(k)) && hangul(after(k))
                    else -> false
                }
            }
            // A line break with no space before it and no hyphen: a long address or number may run on past it (see [find]).
            val lines = BooleanArray(length) { k -> text[k] == ' ' && kinds[k] == LINE }
            val breaks = ByteArray(length) { k -> if (kinds[k] == HYPHEN_BREAK) HYPHEN_BREAK else if (ends[k]) LINE else SPACE }
            return PageText(text.toString(), owners, inWord, lines, breaks)
        }

        internal companion object {
            const val SPACE: Byte = 0
            const val GAP: Byte = 1
            const val HYPHEN_BREAK: Byte = 2
            /** A break between lines, not after a hyphen. */
            const val LINE: Byte = 3
            private const val SOFT_HYPHEN = '\u00AD'
        }
    }

    /**
     * For each place [query] is found, in order, the glyphs it covers, in reading order.
     *
     * A word of [query] that isn't made of letters alone (it has a digit, or one of @ . _ / : = &
     * ? # % + ~: an email address, a web address, an account number) may run on over a line break
     * without a hyphen: a table cell too narrow for one breaks it at any character. A plain word
     * doesn't: "dential end" is two words.
     */
    fun find(query: String): List<List<Int>> {
        val wanted = normalize(query)
        if (wanted.isEmpty()) return emptyList()
        // For each letter of the query, whether its word may run on over a line break.
        val runsOn = BooleanArray(wanted.length)
        var from = 0
        while (from < wanted.length) {
            val to = wanted.indexOf(' ', from).let { if (it < 0) wanted.length else it }
            if ((from until to).any { wanted[it].isDigit() || wanted[it] in RUNS_ON }) for (k in from until to) runsOn[k] = true
            from = to + 1
        }
        val found = ArrayList<List<Int>>()
        var i = 0
        while (i < text.length) {
            var end = matchAt(i, wanted, runsOn)
            if (end < 0) {
                i++
                continue
            }
            // A match that crosses a gap or a hyphen break can take the first letters of another
            // right after it, which then wouldn't be found ("Bo-" and "Bob"): one that starts
            // before it ends is part of it.
            var crossed = end - i > wanted.length
            var start = i + 1
            while (crossed && start < end) {
                val next = matchAt(start, wanted, runsOn)
                if (next > end) {
                    end = next
                    crossed = next - start > wanted.length
                }
                start++
            }
            val glyphs = LinkedHashSet<Int>()
            for (k in i until end) if (owners[k] >= 0) glyphs += owners[k]
            if (glyphs.isNotEmpty()) found += glyphs.toList()
            i = end
        }
        return found
    }

    /**
     * The ID and phone numbers on the page (see [IdNumbers]), each with the glyphs it covers, in
     * reading order. As in [find], a number may cross a gap between two lone glyphs (a form with a
     * box for each digit). A line break is kept, and a hyphen before it too; the two halves of a
     * number that one of them cuts are put together break by break (see [IdNumbers.across]). In a
     * narrow column such halves can pair in two ways: each is given, and neither is sure.
     */
    fun idNumbers(): List<Pair<IdMatch, List<Int>>> {
        // Without the breaks that are none: what is left, and where each character of it was.
        val kept = text.indices.filterNot { k -> inWord[k] && !(isHyphenBreak(k) && !insideWord(k)) }.toIntArray()
        val plain = String(CharArray(kept.size) { if (breaks[kept[it]] != Builder.SPACE) '\n' else text[kept[it]] })
        val (onPage, aside) = IdNumbers.findOnPage(plain)
        val found = ArrayList(onPage)
        val known = found.mapTo(HashSet()) { Triple(it.kind, it.start, it.end) }
        // The numbers that stand on one line, and for each character the one of them it is in, plus one.
        val whole = found.filter { match -> match !in aside && (match.start until match.end).none { plain[it] == '\n' } }
        val taken = IntArray(plain.length)
        for ((i, match) in whole.withIndex()) taken.fill(i + 1, match.start, match.end)
        val others = IdKind.entries.associateWith { IdNumbers.othersFor(it, plain, whole, onPage) }
        for (k in 1 until plain.length - 1) {
            if (plain[k] != '\n') continue
            for (match in runningOver(plain, k) { isHyphenBreak(kept[it]) }) {
                // Between a date, an amount or numbers of their own the halves are still a number's, less surely.
                val between = IdNumbers.ofTwoLines(plain, match.start, match.end)
                if (between && IdNumbers.ofTwoLines(plain, match.start, match.end, others[match.kind])) continue
                // Ten digits of a longer number can look like a mobile number: both are given then.
                val inside = (match.start until match.end).mapNotNullTo(LinkedHashSet()) { whole.getOrNull(taken[it] - 1) }
                val hidden = inside.all { !it.sure && it.kind != match.kind && it.start >= match.start && it.end <= match.end }
                if (inside.isEmpty() || hidden && !IdNumbers.digitsBeside(plain, match.start, match.end)) {
                    // Found in several ways, a number is as sure as the first of them says.
                    if (known.add(Triple(match.kind, match.start, match.end))) found += if (between) match.copy(sure = false) else match
                }
            }
        }
        return IdNumbers.settled(plain, found).map { match ->
            match to (kept[match.start]..kept[match.end - 1]).map { owners[it] }.filter { it >= 0 }.distinct()
        }
    }

    /** Whether [k] is a line break after a hyphen, or that hyphen. */
    private fun isHyphenBreak(k: Int): Boolean = breaks[k] == Builder.HYPHEN_BREAK || text[k] == '-' && k + 1 < text.length && breaks[k + 1] == Builder.HYPHEN_BREAK

    /** Whether the hyphen break at [k] is inside a word, one with no digit that goes on in small letters ("Aad-" and "haar"), which may be the word for a number. */
    private fun insideWord(k: Int): Boolean {
        val space = if (text[k] == ' ') k else k + 1
        val before = if (text[space - 1] == '-') space - 2 else space - 1
        if (before < 0 || !text[before].isLetter() || space + 1 == text.length || !text[space + 1].isLetter() || text[space + 1].isUpperCase()) return false
        return text.substring(space + 1, minOf(text.length, space + 1 + RUN_ON_AFTER)).takeWhile { it.isLetterOrDigit() }.none { it.isDigit() }
    }

    /**
     * The numbers in [plain] that go on over the line break at [k]: without that break and a hyphen
     * before it, without the other hyphen breaks near it too, and without the next break where the
     * line between them is one piece. [hyphen] says which of its characters are a hyphen break.
     */
    private fun runningOver(plain: String, k: Int, hyphen: (Int) -> Boolean): List<IdMatch> {
        val from = maxOf(0, k - RUN_ON_BEFORE)
        val to = minOf(plain.length, k + 1 + RUN_ON_AFTER)
        fun joined(isOut: (Int) -> Boolean): List<IdMatch> {
            val left = (from until to).filterNot { it == k || it == k - 1 && hyphen(k) && hyphen(it) || isOut(it) }
            val at = left.indexOfFirst { it > k }
            if (at <= 0) return emptyList()
            // The breaks are back in their place.
            return IdNumbers.across(String(CharArray(left.size) { plain[left[it]] }), at, hyphen(k)).map { it.copy(start = left[it.start], end = left[it.end - 1] + 1) }
        }
        val numbers = ArrayList(joined { false })
        if (hyphen(k) && (from until to).any { it != k && plain[it] == '\n' && hyphen(it) }) numbers += joined(hyphen)
        var next = k + 1
        while (next < to && plain[next].isLetterOrDigit()) next++
        if (next > k + 1 && next < to && plain[next] == '\n') joined { it == next }.filterTo(numbers) { it.kind != IdKind.MOBILE }
        return numbers
    }

    /**
     * Where a match of [wanted] that starts at [start] ends, exclusive, or -1 if there is none. A
     * gap between two lone letters, a line break after a hyphen and that hyphen, a break beside a
     * Chinese or Japanese character and a line break between two Korean letters (see
     * [Builder.gap], [Builder.lineBreak] and [Builder.build]) may come between two of its letters
     * where it has none of them; so may a line break inside a word of it that [runsOn] says may run on.
     */
    private fun matchAt(start: Int, wanted: String, runsOn: BooleanArray): Int {
        var k = start
        for ((j, c) in wanted.withIndex()) {
            if (j > 0) while (k < text.length && (inWord[k] || lines[k] && runsOn[j] && runsOn[j - 1]) && !text[k].equals(c, ignoreCase = true)) k++
            if (k == text.length || !text[k].equals(c, ignoreCase = true)) return -1
            k++
        }
        return k
    }

    companion object {
        /**
         * [text] as Find text compares it: compatibility forms split up (the ligature ﬁ becomes f
         * and i), Latin, Greek and Cyrillic accents dropped, invisible format characters dropped,
         * every kind of space a plain one, typographic apostrophes, quotes, hyphens and dashes the
         * plain ones a phone's keyboard types (Word turns D'Souza into D’Souza, and O´Neill is often
         * written with an acute accent), letters with a stroke the plain letter (Walesa finds
         * Wałęsa, Soren finds Søren), and ß, œ and æ the two letters they are often typed as
         * (Strasse finds Straße, soeur finds sœur). Arabic and Hebrew are compared without their
         * vowel marks and points, and Arabic without the stroke that lengthens a word to fill its
         * line (tatweel): a name is typed plainly, and alef finds alef with a hamza or a madda,
         * which are marks once the letter is split up.
         */
        fun fold(text: String): String {
            // An acute accent on its own would split into a space and the accent that goes on a letter.
            val split = Normalizer.normalize(text.replace('´', '\''), Normalizer.Form.NFKD)
            val out = StringBuilder(split.length)
            for (c in split) {
                val stroked = STROKED.indexOf(c)
                when {
                    c in '̀'..'ͯ' -> Unit
                    c == TATWEEL || semiticMark(c) -> Unit
                    c.isWhitespace() -> out.append(' ')
                    Character.getType(c) == Character.FORMAT.toInt() || Character.isISOControl(c) -> Unit
                    // One character for one, so each still knows its glyph.
                    c in APOSTROPHES -> out.append('\'')
                    stroked >= 0 -> out.append(UNSTROKED[stroked])
                    c in '“'..'‟' -> out.append('"')
                    c in '‐'..'―' || c == '−' -> out.append('-')
                    // Two letters for one, both of its glyph.
                    c == 'ß' || c == 'ẞ' -> out.append("ss")
                    c == 'œ' || c == 'Œ' -> out.append("oe")
                    c == 'æ' || c == 'Æ' -> out.append("ae")
                    else -> out.append(c)
                }
            }
            return out.toString()
        }

        private const val TATWEEL = '\u0640'

        /** How much of the text before a line break and after it a number that runs on over it, and the word for it, can take. */
        private const val RUN_ON_BEFORE = 90
        private const val RUN_ON_AFTER = 36

        /** What a word that isn't letters alone has besides digits (see [find]). */
        private const val RUNS_ON = "@._/:=&?#%+~"

        /** Whether [c] is a Hebrew point or accent, or an Arabic vowel mark, hamza or madda above or below, or Quranic mark. */
        private fun semiticMark(c: Char): Boolean =
            (c in '\u0591'..'\u05C7' || c in '\u0610'..'\u061A' || c in '\u064B'..'\u065F' || c == '\u0670' || c in '\u06D6'..'\u06ED') &&
                Character.getType(c) == Character.NON_SPACING_MARK.toInt()

        /** ‘ ’ ‚ ‛, the modifier letters apostrophe, prime and turned comma, the prime and the grave accent. */
        private const val APOSTROPHES = "‘’‚‛ʼʹʻ′`"

        /** Letters with a stroke, which don't split into a letter and an accent, and their plain letters. */
        private const val STROKED = "łŁøØđĐħĦŧŦ"
        private const val UNSTROKED = "lLoOdDhHtT"

        /** Whether [codePoint] belongs to writing that has no spaces between words: Chinese characters, kana, bopomofo, and their punctuation. */
        internal fun unspaced(codePoint: Int): Boolean {
            if (codePoint < 0x2E80) return false
            return when (Character.UnicodeScript.of(codePoint)) {
                Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.BOPOMOFO -> true
                // 、。「」 and the like; the kana voiced marks; ゠ ・ ー.
                else -> codePoint in 0x3001..0x303F || codePoint in 0x3099..0x309C || codePoint == 0x30A0 || codePoint == 0x30FB || codePoint == 0x30FC
            }
        }

        private fun hangul(codePoint: Int): Boolean = codePoint >= 0x1100 && Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HANGUL

        /**
         * [query] folded like page text, with its spaces trimmed and each run of them made one; a
         * space beside a Chinese or Japanese character is dropped, as a match may cross one there.
         */
        fun normalize(query: String): String {
            val plain = fold(query).trim().replace(Regex(" +"), " ")
            if (' ' !in plain) return plain
            val out = StringBuilder(plain.length)
            for ((i, c) in plain.withIndex()) {
                if (c == ' ' && (unspaced(plain.codePointBefore(i)) || unspaced(plain.codePointAt(i + 1)))) continue
                out.append(c)
            }
            return out.toString()
        }
    }
}
