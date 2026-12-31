package io.github.nath_goa.usugami.data.read

import android.graphics.Point
import io.github.nath_goa.usugami.core.flow.SourceLine
import io.github.nath_goa.usugami.core.flow.TextBlocks
import io.github.nath_goa.usugami.core.page.ExportText
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * What text recognition read on a scanned page, as the lines of the page, each with its font size
 * and a box as a font's would be (from its ascent to its descent), in points; a line tilted a little
 * (a page scanned askew) has its translation drawn level, over the bounds of its corners. A line
 * tilted more than about 10 degrees (a watermark, a stamp) or upside down is left out: it stays as it
 * is on the picture, as such text of a PDF does (see [PageLineReader]).
 *
 * Text recognition's boxes reach from a line's tallest letters to its lowest, so how much of the
 * font size they take depends on the letters: about 0.7 of it for capitals, digits and letters
 * with an ascender or an accent ("Service des achats"), 0.88 with a descender as well ("Paris,
 * gâteaux"), 0.48 for small letters alone ("une rue"). A line's size is its height over that share,
 * then the median of the sizes of the page's lines within [SIMILAR] of it, so the lines of a
 * paragraph get one size and stay together (see [TextBlocks]). Its baseline is its box's bottom, or
 * a descender's depth above it; its box is then [ASCENT] of the size above that, [DESCENT] below.
 */
internal object ScannedLines {
    /** Sizes within this share of each other are one size. */
    private const val SIMILAR = 0.15f

    /** A line rising or falling more than this for each point it runs (about 10 degrees, as a PDF's text) isn't level. */
    private const val LEVEL_SLOPE = 0.18f

    /** How high capitals, digits, ascenders and accents reach, and small letters alone, as shares of the size… */
    private const val CAPITALS = 0.7f
    private const val SMALL_LETTERS = 0.48f

    /** …and how deep a descender reaches. */
    private const val DESCENDER = 0.18f

    /** Writing other than the Latin alphabet's: its box's height as a share of the size. */
    private const val OTHER_SCRIPT = 0.9f

    /** A font's box, as shares of its size: up from the baseline and down from it. */
    private const val ASCENT = 0.9f
    private const val DESCENT = 0.22f

    private const val TALL = "bdfhklt"
    private const val DEEP = "gjpqyçQ,;()[]{}|/"

    /** [lines] read on a picture [toPointsX] and [toPointsY] points to the pixel, as lines of the page. */
    fun of(lines: List<OcrLine>, toPointsX: Float, toPointsY: Float): List<SourceLine> {
        class Read(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float, val size: Float, val deep: Boolean)
        fun distance(a: Point, b: Point) = hypot((a.x - b.x) * toPointsX, (a.y - b.y) * toPointsY)
        val read = lines.mapNotNull { line ->
            val text = ExportText.clean(line.text).trim()
            if (text.isEmpty()) return@mapNotNull null
            val xs = line.corners.map { it.x * toPointsX }
            val ys = line.corners.map { it.y * toPointsY }
            val (topLeft, topRight, bottomRight, bottomLeft) = line.corners
            // Along the line, from its start to its end: it must run left to right, nearly level. Else
            // its box, the bounds of its corners, would be painted over or kept as a whole.
            val runX = (topRight.x - topLeft.x + bottomRight.x - bottomLeft.x) * toPointsX / 2
            val runY = (topRight.y - topLeft.y + bottomRight.y - bottomLeft.y) * toPointsY / 2
            if (!(runX > 0f && abs(runY) <= LEVEL_SLOPE * runX)) return@mapNotNull null
            // Across the line, from its top edge to its bottom edge, however it is tilted.
            val height = (distance(topLeft, bottomLeft) + distance(topRight, bottomRight)) / 2
            if (!(height > 0f)) return@mapNotNull null
            val deep = text.any { it in DEEP }
            Read(text, xs.min(), ys.min(), xs.max(), ys.max(), height / share(text, deep), deep)
        }
        return read.map { line ->
            val size = TextBlocks.median(read.filter { abs(it.size - line.size) <= SIMILAR * line.size }.map { it.size })
            val baseline = line.bottom - if (line.deep) DESCENDER * size else 0f
            SourceLine(
                line.text, line.left, min(line.top, baseline - ASCENT * size), line.right, max(line.bottom, baseline + DESCENT * size), size,
                bold = false, rtl = PageLineReader.rightToLeft(line.text),
            )
        }
    }

    /** How much of its font size a line of [text] takes from its tallest letters to its lowest, [deep] when it has a descender. */
    private fun share(text: String, deep: Boolean): Float {
        if (text.any { it.isLetter() && it.code > 0x24F }) return OTHER_SCRIPT
        val tall = text.any { it.isUpperCase() || it.isDigit() || it in TALL || it in "ij" || it.isLetter() && it.code in 0xC0..0x24F }
        return (if (tall) CAPITALS else SMALL_LETTERS) + if (deep) DESCENDER else 0f
    }
}
