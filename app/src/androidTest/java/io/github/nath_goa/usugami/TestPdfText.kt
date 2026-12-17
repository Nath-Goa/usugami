package io.github.nath_goa.usugami

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import org.junit.Assert.assertTrue
import java.io.File
import kotlin.math.abs

/** Every character of the text layer, optionally limited to page [number] (1-based). */
internal fun glyphs(doc: PDDocument, number: Int? = null): List<TextPosition> = ArrayList<TextPosition>().also { found ->
    object : PDFTextStripper() {
        override fun processTextPosition(text: TextPosition) {
            found += text
        }
    }.apply {
        if (number != null) {
            startPage = number
            endPage = number
        }
    }.getText(doc)
}

internal fun glyphs(file: File, number: Int? = null) = PDDocument.load(file).use { glyphs(it, number) }

/** Every character on each page, with its place on the page as shown (y down). */
internal fun glyphsByPage(file: File): List<List<TextPosition>> = PDDocument.load(file).use { doc ->
    (1..doc.numberOfPages).map { glyphs(doc, it) }
}

/** The first letter of the first place [word] is written on page [number]. */
internal fun word(file: File, number: Int, word: String): TextPosition {
    val all = glyphs(file, number)
    // A glyph can stand for more than one letter, such as the "fi" ligature.
    val starts = IntArray(all.size)
    val text = StringBuilder()
    all.forEachIndexed { i, glyph ->
        starts[i] = text.length
        text.append(glyph.unicode)
    }
    val at = text.indexOf(word)
    assertTrue("\"$word\" is on page $number", at >= 0)
    return all[starts.indexOfFirst { it >= at }]
}

internal fun near(expected: Float, actual: Float, tolerance: Float = 1.5f) =
    assertTrue("expected $expected, got $actual", abs(expected - actual) <= tolerance)

/** Page [index] of [file], [scale] pixels per point, on white. */
internal fun renderPage(file: File, index: Int, scale: Float = 1f): Bitmap =
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            renderer.openPage(index).use { page ->
                Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(Color.WHITE)
                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

internal fun Bitmap.pixelArray(): IntArray = IntArray(width * height).also {
    getPixels(it, 0, width, 0, 0, width, height)
}

internal fun pixels(bitmap: Bitmap): IntArray = bitmap.pixelArray()

internal fun count(bitmap: Bitmap, match: (Int) -> Boolean): Int = bitmap.pixelArray().count(match)

/** Pixels of [bitmap] that [match], as (x, y) with y down. */
internal fun pixels(bitmap: Bitmap, match: (Int) -> Boolean): List<Pair<Int, Int>> {
    val all = bitmap.pixelArray()
    return all.indices.filter { match(all[it]) }.map { it % bitmap.width to it / bitmap.width }
}

/** The bounds of the dark pixels of [bitmap] within [area]; null when there are none. */
internal fun darkIn(bitmap: Bitmap, area: Rect): Rect? {
    val row = IntArray(area.width())
    var found: Rect? = null
    for (y in area.top until area.bottom) {
        bitmap.getPixels(row, 0, row.size, area.left, y, row.size, 1)
        for (i in row.indices) {
            if (Color.red(row[i]) >= 128) continue
            val x = area.left + i
            found = found?.apply { union(x, y, x + 1, y + 1) } ?: Rect(x, y, x + 1, y + 1)
        }
    }
    return found
}
