package io.github.nath_goa.usugami.core.page

import java.nio.ByteBuffer

/**
 * A signature as it is kept in a file: the ink's number and the strokes, each its points'
 * coordinates in turn (x0, y0, x1, y1, …) in pad units (see [SignatureLayout]).
 */
class SignatureStrokes(val ink: Int, val strokes: List<FloatArray>)

/**
 * The bytes of a saved signature, big-endian: the magic number, the version, the ink (a byte
 * each), the number of strokes (two bytes, unsigned) and for each stroke its number of points
 * (two bytes, unsigned) and that many x, y pairs of floats.
 */
object SignatureFile {
    private const val MAGIC = 0x55534947 // "USIG"
    private const val VERSION = 1
    private const val HEADER_BYTES = 8
    private const val COUNT_BYTES = 2
    private const val POINT_BYTES = 8

    /** The bytes of [signature], whose ink and counts must fit their fields. */
    fun encode(signature: SignatureStrokes): ByteArray {
        val size = HEADER_BYTES + signature.strokes.sumOf { COUNT_BYTES + it.size / 2 * POINT_BYTES }
        val buffer = ByteBuffer.allocate(size)
        buffer.putInt(MAGIC).put(VERSION.toByte()).put(signature.ink.toByte())
        buffer.putShort(signature.strokes.size.toShort())
        for (stroke in signature.strokes) {
            val points = stroke.size / 2
            buffer.putShort(points.toShort())
            for (i in 0 until points * 2) buffer.putFloat(stroke[i])
        }
        return buffer.array()
    }

    /**
     * The signature in [bytes], or null unless all of it is sound: this format and version, an ink
     * below [inks], at least one stroke, at least one point in each and at most [maxPoints] in all,
     * every point on the pad, and no byte missing or left over. Never throws.
     */
    fun decode(bytes: ByteArray, inks: Int, maxPoints: Int): SignatureStrokes? {
        if (bytes.size < HEADER_BYTES) return null
        val buffer = ByteBuffer.wrap(bytes)
        if (buffer.getInt() != MAGIC || buffer.get().toInt() != VERSION) return null
        val ink = buffer.get().toInt() and 0xFF
        if (ink >= inks) return null
        val count = buffer.getShort().toInt() and 0xFFFF
        // Every stroke takes its count and at least a point: no list is made for more than are there.
        if (count == 0 || count > buffer.remaining() / (COUNT_BYTES + POINT_BYTES)) return null
        val strokes = ArrayList<FloatArray>(count)
        var total = 0
        repeat(count) {
            if (buffer.remaining() < COUNT_BYTES) return null
            val points = buffer.getShort().toInt() and 0xFFFF
            if (points == 0 || points > maxPoints - total || points > buffer.remaining() / POINT_BYTES) return null
            total += points
            val stroke = FloatArray(points * 2)
            for (i in stroke.indices) {
                val value = buffer.getFloat()
                val limit = if (i % 2 == 0) SignatureLayout.PAD_WIDTH else SignatureLayout.PAD_HEIGHT
                // Written so that NaN fails too.
                if (!(value >= 0f && value <= limit)) return null
                stroke[i] = value
            }
            strokes.add(stroke)
        }
        if (buffer.hasRemaining()) return null
        return SignatureStrokes(ink, strokes)
    }

    /** The size of the largest file [decode] accepts with [maxPoints]: every point a stroke of its own. */
    fun maxBytes(maxPoints: Int): Int = HEADER_BYTES + (COUNT_BYTES + POINT_BYTES) * maxPoints
}
