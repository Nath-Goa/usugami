package io.github.nath_goa.usugami.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import io.github.nath_goa.usugami.core.InvalidJpegException
import io.github.nath_goa.usugami.core.Jpeg
import io.github.nath_goa.usugami.core.PageFrame
import io.github.nath_goa.usugami.core.PagePicture
import io.github.nath_goa.usugami.core.isOutOfSpace
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.IdentityHashMap
import java.util.Locale
import java.util.zip.CRC32
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException

// The pictures of PDF to EPUB and PDF to Word: the images a PDF's pages show, taken out as JPEG or PNG files.

/**
 * A PDF's pages drawn by Android's renderer, from its view (see viewOf: with what its comments and
 * filled-in fields show, without a password), open until closed. It refuses a PDF it can't open.
 */
internal class PageDrawer(view: PdfInput) : Closeable {
    private val descriptor = ParcelFileDescriptor.open(view.file, ParcelFileDescriptor.MODE_READ_ONLY)
    val renderer: PdfRenderer = try {
        PdfRenderer(descriptor)
    } catch (e: SecurityException) {
        descriptor.close()
        throw IOException("The PDF renderer refused the PDF", e)
    } catch (t: Throwable) {
        descriptor.close()
        throw t
    }

    override fun close() {
        try {
            renderer.close()
        } finally {
            descriptor.close()
        }
    }
}

/**
 * Takes the pictures a PDF's pages show out of it, into the folder [media], for PDF to EPUB and PDF
 * to Word: each image a page's content draws (see [XObjectCleanup.placementsAndInline]), as much of it as the
 * page shows (cut to what clips it and to the page), turned and mirrored as it is shown when it is
 * drawn turned by quarters, with no side over [MAX_SIDE] pixels and no more than [MAX_PIXELS].
 *
 * An image PDFBox decodes as it is stored (a JPEG in gray or RGB, or 8 bits a sample of gray or RGB,
 * without a mask or a decode array) is read from the PDF, a large JPEG sampled down as it is read,
 * and one that needs no change is copied as it is (without its metadata); an image of any other kind
 * (a palette, CMYK, a mask, JPEG 2000, a fax), and one drawn inline in the content, is drawn by
 * [drawer]'s renderer, the part of the page it covers, as it shows there. Each is written as a JPEG at quality [JPEG_QUALITY], or a PNG when it
 * has few colours (a drawing, a chart). The same image shown again, the same way, is written once;
 * one drawn, once for each page it is drawn on, unless it looks the same there (see [drawn]).
 * Stencil masks (a shape filled with a colour) aren't pictures. An image that can't be decoded nor
 * drawn, or runs out of memory, is left out and counted (see [leftOutOn]); the storage running full fails
 * as it is.
 */
internal class DocumentPictures(private val media: File, private val drawer: () -> PageDrawer?) {
    /** The images that couldn't be decoded nor drawn, by their numbers (see [ids]), on each zero-based page they were to be taken from. */
    private val failedOn = HashMap<Int, MutableSet<Int>>()

    /**
     * How many images were left out of [pages] (zero-based) because they couldn't be decoded nor
     * drawn: each once, however many of them show it. Not those of a page that then went in as a
     * picture of itself, which shows them.
     */
    fun leftOutOn(pages: Collection<Int>): Int = pages.flatMapTo(HashSet()) { failedOn[it].orEmpty() }.size

    /** A number for each image met, the same for each showing of it; one drawn inline by its size and checksum (see [XObjectCleanup.InlinePlacement]). */
    private val ids = IdentityHashMap<COSBase, Int>()
    private val inlineIds = HashMap<String, Int>()
    private var nextId = 0

    /** The file each image was written to, the way it was shown; null when it couldn't be. */
    private val written = HashMap<String, String?>()

    /** The file of each image drawn, by its place and its pixels (see [drawn]). */
    private val drawnAlike = HashMap<String, String>()
    private var made = 0

    /**
     * An image a page shows: [image], as stored, or null for one drawn inline, [inline]; [pixelsWide]
     * × [pixelsHigh], its size; [origin], [across] and [up], where its bottom-left corner is on the
     * page as shown (points, y down) and where its rows and columns run: its unit square's bottom-left
     * corner, and its x and y sides; [box], the part of it the page shows.
     */
    class Shown(
        val image: COSStream?,
        val inline: String?,
        val pixelsWide: Int,
        val pixelsHigh: Int,
        val originX: Float,
        val originY: Float,
        val across: FloatArray,
        val up: FloatArray,
        val box: RectF,
    )

    /** The images [page] (as shown, [frame]) draws, and where; stencil masks and images the page doesn't show left out. Empty if its content can't be read. */
    fun shownOn(page: PDPage, frame: PageFrame): List<Shown> {
        val (placements, inline) = XObjectCleanup.placementsAndInline(page) ?: return emptyList()
        val width = frame.shownWidth
        val height = frame.shownHeight
        fun shown(x: Float, y: Float): Pair<Float, Float> {
            val (shownX, shownY) = frame.toShown(x, y)
            return shownX to height - shownY
        }
        val found = ArrayList<Shown>()
        fun place(image: COSStream?, key: String?, pixelsWide: Int, pixelsHigh: Int, m: FloatArray, clip: FloatArray?) {
            val (originX, originY) = shown(m[4], m[5])
            val (acrossX, acrossY) = shown(m[0] + m[4], m[1] + m[5])
            val (upX, upY) = shown(m[2] + m[4], m[3] + m[5])
            val across = floatArrayOf(acrossX - originX, acrossY - originY)
            val up = floatArrayOf(upX - originX, upY - originY)
            val xs = floatArrayOf(originX, originX + across[0], originX + up[0], originX + across[0] + up[0])
            val ys = floatArrayOf(originY, originY + across[1], originY + up[1], originY + across[1] + up[1])
            if (xs.any { !it.isFinite() } || ys.any { !it.isFinite() }) return
            val box = RectF(xs.min(), ys.min(), xs.max(), ys.max())
            if (clip != null) {
                val (l, t) = shown(clip[0], clip[3])
                val (r, b) = shown(clip[2], clip[1])
                if (!box.intersect(min(l, r), min(t, b), max(l, r), max(t, b))) return
            }
            if (!box.intersect(0f, 0f, width, height)) return
            found += Shown(image, key, pixelsWide, pixelsHigh, originX, originY, across, up, box)
        }
        for (placement in placements) {
            val image = placement.xobject as? COSStream ?: continue
            if (image.getCOSName(COSName.SUBTYPE) != COSName.IMAGE) continue
            if (image.getBoolean(COSName.IMAGE_MASK, false)) continue
            place(image, null, image.getInt(COSName.WIDTH, 0), image.getInt(COSName.HEIGHT, 0), placement.matrix, placement.clip)
        }
        for (image in inline) place(null, "${image.width}x${image.height} ${image.sum}", image.width, image.height, image.matrix, image.clip)
        return found
    }

    /**
     * [shown], on page [index] (zero-based, as shown [frame]), as a picture in [media]; null when it
     * couldn't be decoded nor drawn (counted, see [leftOutOn]). [check] is called before the work.
     */
    fun take(shown: Shown, index: Int, frame: PageFrame, check: () -> Unit): PagePicture? {
        check()
        val image = shown.image
        val id = if (image != null) ids.getOrPut(image) { nextId++ } else inlineIds.getOrPut(shown.inline.orEmpty()) { nextId++ }
        val way = Way.of(shown.across, shown.up)
        val crop = way?.let { crop(shown) }
        val box = shown.box
        // The way it is turned when it is decoded, not drawn.
        val decodedWay = way?.takeIf { image != null && decodable(image) }
        // Decoded, it is the same picture wherever it is shown the same way. Drawn, it shows what its page shows
        // there, the page's own text under a stamp too: only on its page, and in the file once wherever it looks the same.
        val key = if (decodedWay != null) {
            "$id ${decodedWay.ordinal} ${crop?.joinToString(",")}"
        } else {
            "$id p$index at ${box.left.toInt()},${box.top.toInt()},${box.right.toInt()},${box.bottom.toInt()}"
        }
        val file = if (written.containsKey(key)) {
            written[key]
        } else {
            val name = "p%04d-%d".format(Locale.ROOT, index + 1, ++made)
            val taken = try {
                (if (decodedWay != null && image != null) decoded(image, shown, decodedWay, crop, name) else null) ?: drawn(shown, id, index, frame, name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e.isOutOfSpace()) throw e
                null
            } catch (_: OutOfMemoryError) {
                null
            }
            written[key] = taken
            taken
        } ?: run {
            failedOn.getOrPut(index) { HashSet() } += id
            return null
        }
        return PagePicture(file, "i$id", box.left, box.top, box.right, box.bottom)
    }

    /** How a picture is turned and mirrored as shown, from how its columns ([across]) and rows run up ([up]) on the page as shown, y down; null when not by quarters. */
    enum class Way(val acrossX: Int, val acrossY: Int, val upX: Int, val upY: Int) {
        UPRIGHT(1, 0, 0, -1), MIRRORED(-1, 0, 0, -1), UPSIDE_DOWN(-1, 0, 0, 1), FLIPPED(1, 0, 0, 1),
        RIGHT(0, 1, 1, 0), LEFT(0, -1, -1, 0), RIGHT_MIRRORED(0, -1, 1, 0), LEFT_MIRRORED(0, 1, -1, 0);

        companion object {
            fun of(across: FloatArray, up: FloatArray): Way? {
                val a = hypot(across[0], across[1])
                val u = hypot(up[0], up[1])
                if (!(a > 0f && u > 0f)) return null
                fun sign(v: Float, length: Float): Int? = when {
                    abs(v) <= STRAIGHT * length -> 0
                    abs(v) >= (1 - STRAIGHT) * length -> if (v > 0) 1 else -1
                    else -> null
                }
                val ax = sign(across[0], a) ?: return null
                val ay = sign(across[1], a) ?: return null
                val ux = sign(up[0], u) ?: return null
                val uy = sign(up[1], u) ?: return null
                return entries.firstOrNull { it.acrossX == ax && it.acrossY == ay && it.upX == ux && it.upY == uy }
            }
        }
    }

    /**
     * The part of [shown]'s image the page shows, as (left, top, right, bottom) shares of its width
     * and height (top 0 being its first row); null when that is all of it, or near enough.
     */
    private fun crop(shown: Shown): FloatArray? {
        val box = shown.box
        // The image's unit square at a point of the page as shown: solve origin + across·u + up·v = point.
        val det = shown.across[0] * shown.up[1] - shown.across[1] * shown.up[0]
        if (det == 0f) return null
        var u0 = 1f
        var u1 = 0f
        var v0 = 1f
        var v1 = 0f
        for ((x, y) in listOf(box.left to box.top, box.right to box.top, box.left to box.bottom, box.right to box.bottom)) {
            val dx = x - shown.originX
            val dy = y - shown.originY
            val u = ((dx * shown.up[1] - dy * shown.up[0]) / det).coerceIn(0f, 1f)
            val v = ((shown.across[0] * dy - shown.across[1] * dx) / det).coerceIn(0f, 1f)
            u0 = min(u0, u)
            u1 = max(u1, u)
            v0 = min(v0, v)
            v1 = max(v1, v)
        }
        if (u0 <= WHOLE && u1 >= 1 - WHOLE && v0 <= WHOLE && v1 >= 1 - WHOLE) return null
        if (!(u1 > u0 && v1 > v0)) return null
        // Rows run down from the top of the image, where v is 1.
        return floatArrayOf(u0, 1 - v1, u1, 1 - v0)
    }

    /** Whether PDFBox decodes [image] as it is stored (see [DocumentPictures]). */
    private fun decodable(image: COSStream): Boolean {
        if (image.getDictionaryObject(COSName.SMASK) != null || image.getDictionaryObject(COSName.MASK) != null) return false
        if (image.getDictionaryObject(COSName.DECODE) != null) return false
        if (componentsOf(image) == null) return false
        return when (lastFilter(image)) {
            COSName.DCT_DECODE -> true
            null, COSName.FLATE_DECODE, COSName.LZW_DECODE, COSName.RUN_LENGTH_DECODE, COSName.ASCII85_DECODE, COSName.ASCII_HEX_DECODE ->
                image.getInt(COSName.BITS_PER_COMPONENT, -1) == 8
            else -> false
        }
    }

    /** 1 or 3: the colour components of [image] in gray or RGB (also by an ICC profile); null for any other colour space. */
    private fun componentsOf(image: COSStream): Int? = when (val space = image.getDictionaryObject(COSName.COLORSPACE)) {
        COSName.DEVICEGRAY -> 1
        COSName.DEVICERGB -> 3
        is COSArray -> if (space.size() == 2 && space.getObject(0) == COSName.ICCBASED) {
            (space.getObject(1) as? COSStream)?.getInt(COSName.N)?.takeIf { it == 1 || it == 3 }
        } else {
            null
        }
        else -> null
    }

    private fun lastFilter(image: COSStream): COSName? = when (val filters = image.filters) {
        is COSName -> filters
        is COSArray -> filters.getObject(filters.size() - 1) as? COSName
        else -> null
    }

    /** [shown], [image], read from the PDF and written as [name] (see [DocumentPictures]); null when PDFBox couldn't, or it is a JPEG BitmapFactory mightn't read right. */
    private fun decoded(image: COSStream, shown: Shown, way: Way, crop: FloatArray?, name: String): String? {
        val width = image.getInt(COSName.WIDTH, -1)
        val height = image.getInt(COSName.HEIGHT, -1)
        if (width <= 0 || height <= 0) return null
        // The part shown, in the image's own pixels.
        val part = crop?.let { floatArrayOf(it[0] * width, it[1] * height, it[2] * width, it[3] * height) }
        val partWidth = part?.let { it[2] - it[0] } ?: width.toFloat()
        val partHeight = part?.let { it[3] - it[1] } ?: height.toFloat()
        val sample = max(1, ceil(max(max(partWidth / MAX_SIDE, partHeight / MAX_SIDE), sqrt(partWidth * partHeight / MAX_PIXELS))).toInt())
        var bitmap = if (lastFilter(image) == COSName.DCT_DECODE) {
            val bytes = jpegOf(image) ?: return null
            if (crop == null && way == Way.UPRIGHT && sample == 1) copied(bytes, name)?.let { return it }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit(sample) })
        } else {
            val pdImage = PDImageXObject(PDStream(image), null)
            try {
                pdImage.getImage(null, sample)
            } catch (_: IllegalArgumentException) {
                // Some of PDFBox-Android's decoders fail to sample a size the sample doesn't divide: whole, when that fits.
                if (width.toLong() * height > FULL_DECODE_PIXELS) null else pdImage.image
            }
        } ?: return null
        try {
            bitmap = opaque(bitmap)
            if (part != null) {
                val scaleX = bitmap.width / width.toFloat()
                val scaleY = bitmap.height / height.toFloat()
                val left = (part[0] * scaleX).toInt().coerceIn(0, bitmap.width - 1)
                val top = (part[1] * scaleY).toInt().coerceIn(0, bitmap.height - 1)
                val right = ceil(part[2] * scaleX).toInt().coerceIn(left + 1, bitmap.width)
                val bottom = ceil(part[3] * scaleY).toInt().coerceIn(top + 1, bitmap.height)
                bitmap = replaced(bitmap, Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top))
            }
            if (way != Way.UPRIGHT) {
                // Columns run [across] and rows down the picture, against [up], on the page as shown.
                val turn = Matrix().apply { setValues(floatArrayOf(way.acrossX.toFloat(), -way.upX.toFloat(), 0f, way.acrossY.toFloat(), -way.upY.toFloat(), 0f, 0f, 0f, 1f)) }
                bitmap = replaced(bitmap, Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, turn, true))
            }
            bitmap = replaced(bitmap, fitted(bitmap))
            return write(bitmap, name)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * The bytes of [image], a JPEG, when BitmapFactory reads it as the PDF shows it: 8 bits a sample,
     * in gray or YCbCr/RGB as its colour space says, with no colour transform the PDF sets apart from
     * it, and no more than [MAX_COPIED_BYTES]; else null, and it is drawn instead.
     */
    private fun jpegOf(image: COSStream): ByteArray? {
        if (image.length > MAX_COPIED_BYTES) return null
        val parameters = image.getDictionaryObject(COSName.DECODE_PARMS)
        if (parameters is COSArray) return null
        if (parameters is COSDictionary && parameters.containsKey(COSName.getPDFName("ColorTransform"))) return null
        val bytes = PDStream(image).createInputStream(listOf(COSName.DCT_DECODE.name)).use { it.readBytes() }
        val info = try { Jpeg.parse(bytes) } catch (_: InvalidJpegException) { return null }
        // RGB stored without a JFIF or Adobe marker would be taken for YCbCr.
        if (info.precision != 8 || info.isPlainRgb || info.components != componentsOf(image)) return null
        return bytes
    }

    /** [bytes], a JPEG that needs no change, written as it is, without its metadata (an EXIF turn would turn it again); null when it can't be. */
    private fun copied(bytes: ByteArray, name: String): String? {
        val info = try { Jpeg.parse(bytes) } catch (_: InvalidJpegException) { return null }
        if (!info.canEmbedDirectly) return null
        val stripped = try { Jpeg.stripForEmbedding(bytes) } catch (_: InvalidJpegException) { return null }
        val file = "$name.jpg"
        FileOutputStream(File(media, file)).use { it.write(stripped) }
        return file
    }

    /**
     * [shown], the image numbered [id], drawn by the renderer from page [index] (as shown, [frame]):
     * the part of the page it covers, at its own resolution within [MIN_SCALE] and [MAX_SCALE] pixels
     * to the point and the picture's limits, on white; null without a renderer. Drawn the same, pixel
     * for pixel, at the same place on another page (a stamp over the same blank margin), it is the
     * file written for that page.
     */
    private fun drawn(shown: Shown, id: Int, index: Int, frame: PageFrame, name: String): String? {
        val drawer = drawer() ?: return null
        val box = shown.box
        val boxWidth = box.width()
        val boxHeight = box.height()
        if (!(boxWidth > 0f && boxHeight > 0f)) return null
        val own = max(
            shown.pixelsWide / max(hypot(shown.across[0], shown.across[1]), 1e-3f),
            shown.pixelsHigh / max(hypot(shown.up[0], shown.up[1]), 1e-3f),
        )
        val scale = minOf(own.coerceIn(MIN_SCALE, MAX_SCALE), MAX_SIDE / boxWidth, MAX_SIDE / boxHeight, sqrt(MAX_PIXELS / (boxWidth * boxHeight)))
        val bitmap = createBitmap(max(1, ceil(boxWidth * scale).toInt()), max(1, ceil(boxHeight * scale).toInt()))
        try {
            bitmap.eraseColor(Color.WHITE)
            drawer.renderer.openPage(index).use { page ->
                PageRendering.renderPart(page, bitmap, frame.shownWidth, frame.shownHeight, scale, box.left * scale, box.top * scale)
            }
            bitmap.setHasAlpha(false)
            val same = "$id at ${box.left.toInt()},${box.top.toInt()},${box.right.toInt()},${box.bottom.toInt()} ${bitmap.width}x${bitmap.height} ${pixelSum(bitmap)}"
            drawnAlike[same]?.let { return it }
            return write(bitmap, name).also { drawnAlike[same] = it }
        } finally {
            bitmap.recycle()
        }
    }

    /** A checksum of [bitmap]'s pixels, row by row. */
    private fun pixelSum(bitmap: Bitmap): Long {
        val sum = CRC32()
        val row = IntArray(bitmap.width)
        val bytes = ByteBuffer.allocate(row.size * 4)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            bytes.clear()
            bytes.asIntBuffer().put(row)
            sum.update(bytes.array(), 0, row.size * 4)
        }
        return sum.value
    }

    /** [bitmap] without alpha: PDFBox-Android decodes gray as alpha alone, the gray value as its alpha; such a bitmap is drawn as the gray it stands for. */
    private fun opaque(bitmap: Bitmap): Bitmap {
        if (bitmap.config != Bitmap.Config.ALPHA_8) {
            bitmap.setHasAlpha(false)
            return bitmap
        }
        val gray = createBitmap(bitmap.width, bitmap.height)
        Canvas(gray).apply {
            drawColor(Color.BLACK)
            drawBitmap(bitmap, 0f, 0f, Paint().apply { color = Color.WHITE })
        }
        bitmap.recycle()
        gray.setHasAlpha(false)
        return gray
    }

    /** [bitmap] scaled down to the picture's limits, or itself when within them. */
    private fun fitted(bitmap: Bitmap): Bitmap {
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val scale = minOf(1f, MAX_SIDE / w, MAX_SIDE / h, sqrt(MAX_PIXELS / (w * h)))
        if (scale >= 1f) return bitmap
        return Bitmap.createScaledBitmap(bitmap, max(1, (w * scale).toInt()), max(1, (h * scale).toInt()), true)
    }

    /** [made], recycling [old] when it is another bitmap. */
    private fun replaced(old: Bitmap, made: Bitmap): Bitmap {
        if (made !== old) old.recycle()
        return made
    }

    /** Writes [bitmap] into [media] as [name] with its ending: a PNG when it has few colours, else a JPEG. */
    private fun write(bitmap: Bitmap, name: String): String {
        val png = fewColours(bitmap)
        val file = name + if (png) ".png" else ".jpg"
        writePicture(bitmap, File(media, file), png)
        return file
    }

    /** Whether [bitmap] has [FEW_COLOURS] colours or fewer, among pixels on a grid over it: a drawing, a chart, a diagram. */
    private fun fewColours(bitmap: Bitmap): Boolean {
        val stepX = max(1, bitmap.width / GRID)
        val stepY = max(1, bitmap.height / GRID)
        val seen = HashSet<Int>()
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                seen += bitmap.getPixel(x, y)
                if (seen.size > FEW_COLOURS) return false
                x += stepX
            }
            y += stepY
        }
        return true
    }

    companion object {
        /** No side of a picture is more pixels than this… */
        const val MAX_SIDE = 2000f

        /** …and no picture more pixels than this. */
        const val MAX_PIXELS = 4_000_000f

        const val JPEG_QUALITY = 85

        /** A JPEG of more bytes than this is decoded, not copied (it would be read whole into memory). */
        const val MAX_COPIED_BYTES = 16L * 1024 * 1024

        /** An image bigger than this isn't decoded whole when sampling it fails. */
        const val FULL_DECODE_PIXELS = 20_000_000L

        /** A picture drawn by the renderer gets its own resolution, but at least this many pixels to the point and at most this many. */
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 4f

        /** A side within this share of straight (or of none) is straight: about 2 degrees. */
        const val STRAIGHT = 0.035f

        /** A picture shown all but this share of each side is shown whole. */
        const val WHOLE = 0.01f

        /** How many colours make a picture of few colours, and the grid they are counted on (this many pixels a side). */
        const val FEW_COLOURS = 48
        const val GRID = 64
    }
}

/** Writes [bitmap] into [target]: a PNG when [png], else a JPEG at [DocumentPictures.JPEG_QUALITY]. A failure to write the file goes up as it is. */
internal fun writePicture(bitmap: Bitmap, target: File, png: Boolean) {
    PictureOut(FileOutputStream(target)).use { out ->
        val written = bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, if (png) 100 else DocumentPictures.JPEG_QUALITY, out)
        // Android's encoder swallows the file's failure (the storage full, say) and only says false.
        if (!written) throw out.failure ?: IOException("Couldn't encode a picture")
    }
}

/** A stream that keeps the [failure] of a write, which Bitmap.compress swallows. */
private class PictureOut(out: OutputStream) : FilterOutputStream(out) {
    var failure: IOException? = null
        private set

    override fun write(b: Int) = kept { out.write(b) }

    override fun write(b: ByteArray, off: Int, len: Int) = kept { out.write(b, off, len) }

    private inline fun kept(write: () -> Unit) {
        try {
            write()
        } catch (e: IOException) {
            failure = e
            throw e
        }
    }
}
