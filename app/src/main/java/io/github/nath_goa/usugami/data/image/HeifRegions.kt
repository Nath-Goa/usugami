package io.github.nath_goa.usugami.data.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * The HEIC decoder gives tiles in sequence, but crops (particularly sideways photos) and filters
 * need them in other orders. Keep the tiles losslessly in one private scratch file for this export.
 * Only one tile and the requested region have to fit in memory at once.
 */
internal class HeifRegions private constructor(private val storage: RandomAccessFile) : Closeable {
    private class Tile(val box: Rect, val offset: Long, val length: Int)
    private val tiles = ArrayList<Tile>()

    private fun add(pixels: IntArray, x: Int, y: Int, width: Int, height: Int) {
        val tile = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        try {
            val bytes = ByteArrayOutputStream()
            if (!tile.compress(Bitmap.CompressFormat.PNG, 100, bytes)) throw IOException("Couldn't store an image tile")
            tiles += Tile(Rect(x, y, x + width, y + height), storage.filePointer, bytes.size())
            storage.write(bytes.toByteArray())
        } finally {
            tile.recycle()
        }
    }

    fun region(area: Rect, checkCancelled: () -> Unit): Bitmap {
        val result = createBitmap(area.width(), area.height())
        try {
            val canvas = Canvas(result)
            for (tile in tiles) {
                if (!Rect.intersects(tile.box, area)) continue
                checkCancelled()
                val bytes = ByteArray(tile.length)
                storage.seek(tile.offset)
                storage.readFully(bytes)
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException("Unreadable image tile")
                try {
                    canvas.drawBitmap(bitmap, (tile.box.left - area.left).toFloat(), (tile.box.top - area.top).toFloat(), null)
                } finally {
                    bitmap.recycle()
                }
            }
            return result
        } catch (t: Throwable) {
            result.recycle()
            throw t
        }
    }

    override fun close() = storage.close()

    companion object {
        /** Unlink the open file immediately, so even process death removes it. */
        fun open(source: File, checkCancelled: () -> Unit): HeifRegions? {
            val file = File.createTempFile("tiles-", ".tmp", source.parentFile)
            val regions = HeifRegions(RandomAccessFile(file, "rw"))
            file.delete()
            try {
                val read = HeifTiles.readOriginal(source.path) { pixels, x, y, width, height ->
                    checkCancelled()
                    regions.add(pixels, x, y, width, height)
                }
                if (read) return regions
            } catch (t: Throwable) {
                regions.close()
                throw t
            }
            regions.close()
            return null
        }
    }
}
