package io.github.nath_goa.usugami.data.office

import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.filter.FilterFactory
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.InflaterInputStream

/**
 * Android's bitmap decoder doesn't read TIFF. Read the first picture of a strip-based document
 * image. Only the pixel rows reach the PDF. Unsupported layouts follow the usual missing-picture
 * path. A one-strip fax can go straight to PDFBox's CCITT reader.
 */
internal class OfficeTiff private constructor(private val file: File, tags: Map<Int, IntArray>) {
    val width = tags[256]?.singleOrNull() ?: 0
    val height = tags[257]?.singleOrNull() ?: 0
    val orientation = tags[274]?.singleOrNull()?.takeIf { it in 1..8 } ?: 1
    private val compression = tags[259]?.singleOrNull() ?: 1
    private val photo = tags[262]?.singleOrNull() ?: -1
    private val samples = tags[277]?.singleOrNull() ?: 1
    private val rows = tags[278]?.singleOrNull()?.takeIf { it > 0 } ?: height
    private val offsets = tags[273] ?: IntArray(0)
    private val lengths = tags[279] ?: IntArray(0)
    private val predictor = tags[317]?.singleOrNull() ?: 1
    private val alpha = tags[338]?.singleOrNull()
    val fax = compression == 3 || compression == 4

    init {
        require(width in 1..1_000_000 && height > 0 && width.toLong() * height <= Int.MAX_VALUE)
        require(offsets.size == (height - 1) / rows + 1 && lengths.size == offsets.size)
        require(tags[284]?.singleOrNull() in listOf(null, 1))
        val size = file.length()
        for (i in offsets.indices) {
            require(offsets[i] >= 0 && lengths[i] > 0 && offsets[i].toLong() + lengths[i] <= size)
        }
        if (fax) {
            require(offsets.size == 1 && photo in 0..1 && samples == 1)
        } else {
            require(compression in listOf(1, 5, 8, 32946, 32773) && predictor in 1..2)
            require((photo == 2 && samples in 3..4) || (photo in 0..1 && samples in 1..2))
            require(tags[258]?.let { it.isNotEmpty() && it.all { b -> b == 8 } } == true)
        }
    }

    /** Send complete rows to [accept]. Each strip has its own compressor and predictor state. */
    fun read(accept: (IntArray) -> Unit) {
        val row = ByteArray(width * samples)
        val pixels = IntArray(width)
        var at = 0
        var y = 0
        var end = 0
        val sink = object : OutputStream() {
            override fun write(value: Int) {
                if (y >= end) throw IOException("Too many TIFF rows")
                row[at++] = value.toByte()
                if (at == row.size) {
                    unpack(row, pixels)
                    accept(pixels)
                    at = 0
                    y++
                }
            }
        }
        file.inputStream().use { input ->
            for (i in offsets.indices) {
                end = minOf(height - y, rows) + y
                input.channel.position(offsets[i].toLong())
                var remaining = lengths[i]
                val strip = object : java.io.InputStream() {
                    override fun read(): Int = if (remaining-- > 0) input.read() else -1
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (remaining <= 0) return -1
                        val n = input.read(b, off, minOf(remaining, len))
                        if (n > 0) remaining -= n
                        return n
                    }
                }.buffered()
                when (compression) {
                    1 -> strip.copyTo(sink)
                    5 -> FilterFactory.INSTANCE.getFilter(COSName.LZW_DECODE).decode(strip, sink, COSDictionary(), 0)
                    8, 32946 -> InflaterInputStream(strip).use { it.copyTo(sink) }
                    32773 -> {
                        // PackBits. Unlike PDF run lengths, 128 is a no-op.
                        fun byte() = strip.read().also { if (it < 0) throw IOException("Short TIFF run") }
                        while (y < end) {
                            val n = byte()
                            if (n < 128) repeat(n + 1) { sink.write(byte()) }
                            if (n > 128) {
                                val v = byte()
                                repeat(257 - n) { sink.write(v) }
                            }
                        }
                    }
                }
                if (y != end || at != 0) throw IOException("Incomplete TIFF strip")
            }
        }
    }

    private fun unpack(row: ByteArray, pixels: IntArray) {
        if (predictor == 2) for (i in samples until row.size) row[i] = (row[i] + row[i - samples]).toByte()
        fun value(i: Int) = row[i].toInt() and 255
        val hasAlpha = samples == 2 || samples == 4
        for (x in pixels.indices) {
            val i = x * samples
            val a = if (hasAlpha) value(i + samples - 1) else 255
            fun channel(v: Int) = if (alpha == 1 && a in 1..254) minOf(255, (255 * v + a / 2) / a) else v
            val r = channel(if (photo == 0) 255 - value(i) else value(i))
            val g = if (photo == 2) channel(value(i + 1)) else r
            val b = if (photo == 2) channel(value(i + 2)) else r
            pixels[x] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    companion object {
        private val NEEDED = setOf(256, 257, 258, 259, 262, 273, 274, 277, 278, 279, 284, 317, 338)

        /** Fetch just the needed tags from the first classic TIFF directory, in either byte order. */
        fun open(file: File): OfficeTiff? {
            try {
                RandomAccessFile(file, "r").use { input ->
                    val order = when (input.readUnsignedShort()) {
                        0x4949 -> ByteOrder.LITTLE_ENDIAN
                        0x4D4D -> ByteOrder.BIG_ENDIAN
                        else -> return null
                    }
                    fun bytes(n: Int) = ByteBuffer.wrap(ByteArray(n).also { input.readFully(it) }).order(order)
                    if (bytes(2).short.toInt() != 42) return null
                    val directory = bytes(4).int.toLong()
                    if (directory !in 8 until input.length()) return null
                    input.seek(directory)
                    val count = bytes(2).short.toInt() and 65535
                    val entries = bytes(count * 12)
                    val tags = HashMap<Int, IntArray>()
                    repeat(count) {
                        val tag = entries.short.toInt() and 65535
                        val type = entries.short.toInt()
                        val n = entries.int
                        val field = entries.int
                        if (tag !in NEEDED) return@repeat
                        if (tag in tags || type !in 3..4 || n !in 1..65536 || (tag != 273 && tag != 279 && n > 4)) return null
                        val length = n * (if (type == 3) 2 else 4)
                        val data = if (length > 4) {
                            if (field < 8 || field.toLong() + length > input.length()) return null
                            input.seek(field.toLong())
                            bytes(length)
                        } else ByteBuffer.wrap(entries.array(), entries.position() - 4, 4).order(order)
                        tags[tag] = IntArray(n) { if (type == 3) data.short.toInt() and 65535 else data.int }
                    }
                    return OfficeTiff(file, tags)
                }
            } catch (_: IOException) {
                return null
            } catch (_: IllegalArgumentException) {
                return null
            }
        }
    }
}
