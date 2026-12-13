package io.github.nath_goa.usugami.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import androidx.core.graphics.createBitmap
import io.github.nath_goa.usugami.core.ImageTransform
import io.github.nath_goa.usugami.core.PageCrop
import io.github.nath_goa.usugami.core.PixelSource
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The picked file's sRGB pixels without a reduction. A crop is made again from its corners on
 * that file: the editor may be showing a smaller JPEG. Read large pictures in strips, including
 * when a look needs two passes. The PDF applies EXIF for whole pictures, as it does for JPEGs.
 */
internal class OriginalPixels(
    private val file: File,
    crop: OriginalImage? = null,
    private val checkCancelled: () -> Unit = {},
    straightAlpha: Boolean = false,
) : PixelSource, Closeable {
    private val sourceWidth: Int
    private val sourceHeight: Int
    override val width: Int
    override val height: Int
    private val straighten = Matrix()
    private val inverse = Matrix()
    private val cropped = crop != null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val options = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.ARGB_8888
        inPremultiplied = !straightAlpha || cropped
        inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
    }
    private var decoder: BitmapRegionDecoder? = null
    private var tiles: HeifRegions? = null
    private var whole: Bitmap? = null
    private var strip: Bitmap? = null
    private var top = 0

    init {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        sourceWidth = bounds.outWidth
        sourceHeight = bounds.outHeight
        if (sourceWidth <= 0 || sourceHeight <= 0) throw IOException("Unreadable image")
        if (crop == null) {
            width = sourceWidth
            height = sourceHeight
        } else {
            val image = crop.copy(width = sourceWidth, height = sourceHeight)
            val quad = image.corners
            val (w, h) = PageCrop.outputSize(quad, image.uprightWidth, image.uprightHeight, Int.MAX_VALUE)
            width = w
            height = h
            val corners = PageCrop.storedCorners(quad, ImageTransform.fromExif(image.exifOrientation), sourceWidth, sourceHeight)
            val destination = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
            if (!straighten.setPolyToPoly(corners, 0, destination, 0, 4) || !straighten.invert(inverse)) {
                throw IOException("Corners can't be straightened")
            }
        }
        val count = sourceWidth.toLong() * sourceHeight
        if (count > 25_000_000L && bounds.outMimeType in setOf("image/heif", "image/heic", "image/avif")) {
            tiles = HeifRegions.open(file, checkCancelled)
        }
        if (tiles == null && count > WHOLE_PIXELS) {
            decoder = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BitmapRegionDecoder.newInstance(file.path)
                else @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(file.path, false)
            } catch (_: IOException) {
                null // Some formats can only be read whole.
            }
        }
    }

    override fun readRow(y: Int, out: IntArray) {
        val current = strip
        val pixels = if (current == null || y !in top until top + current.height) {
            if (current !== whole) current?.recycle()
            top = y
            val limit = if (tiles == null) STRIP_PIXELS else 4 * STRIP_PIXELS
            val end = minOf(height, top + maxOf(1, limit / width))
            if (cropped) cropStrip(end)
            else {
                val source = region(Rect(0, top, sourceWidth, end))
                if (source === whole) top = 0
                source
            }
        } else current
        strip = pixels
        pixels.getPixels(out, 0, width, 0, y - top, width, 1)
    }

    /** Use one transform for the whole page and allow for both neighbours of each filtered pixel. */
    private fun cropStrip(end: Int): Bitmap {
        val area = RectF(0f, top.toFloat(), width.toFloat(), end.toFloat())
        inverse.mapRect(area)
        val bounds = Rect(
            (floor(area.left).toInt() - 2).coerceIn(0, sourceWidth - 1),
            (floor(area.top).toInt() - 2).coerceIn(0, sourceHeight - 1),
            (ceil(area.right).toInt() + 2).coerceIn(1, sourceWidth),
            (ceil(area.bottom).toInt() + 2).coerceIn(1, sourceHeight),
        )
        val source = region(bounds)
        try {
            val matrix = Matrix(straighten)
            if (source !== whole) matrix.preTranslate(bounds.left.toFloat(), bounds.top.toFloat())
            matrix.postTranslate(0f, -top.toFloat())
            val target = createBitmap(width, end - top)
            Canvas(target).drawBitmap(source, matrix, paint)
            return target
        } finally {
            if (source !== whole) source.recycle()
        }
    }

    /** The exact [area] if possible, otherwise the full bitmap. Never substitute a smaller decode. */
    private fun region(area: Rect): Bitmap {
        whole?.let { return it }
        tiles?.let { return it.region(area, checkCancelled) }
        decoder?.decodeRegion(area, options)?.let { return it }
        decoder?.recycle()
        decoder = null
        val bitmap = BitmapFactory.decodeFile(file.path, options) ?: throw IOException("Unreadable image")
        whole = bitmap
        if (bitmap.width != sourceWidth || bitmap.height != sourceHeight) throw IOException("Image size changed")
        return bitmap
    }

    override fun close() {
        if (strip !== whole) strip?.recycle()
        whole?.recycle()
        tiles?.close()
        decoder?.recycle()
    }

    private companion object {
        const val WHOLE_PIXELS = 4_000_000L
        const val STRIP_PIXELS = 1_048_576
    }
}
