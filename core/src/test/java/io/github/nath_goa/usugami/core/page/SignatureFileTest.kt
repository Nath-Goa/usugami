package io.github.nath_goa.usugami.core.page

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SignatureFileTest {
    private val inks = 2
    private val maxPoints = 5000

    private fun decode(bytes: ByteArray) = SignatureFile.decode(bytes, inks, maxPoints)

    private fun encode(vararg strokes: FloatArray, ink: Int = 0) =
        SignatureFile.encode(SignatureStrokes(ink, strokes.toList()))

    private fun sample(ink: Int = 1) = encode(
        floatArrayOf(0f, 0f, 123.456f, 78.9f, 1000f, 500f),
        floatArrayOf(500.5f, 250.25f),
        floatArrayOf(10f, 20f, 30f, 40f),
        ink = ink,
    )

    /** [sample] with [change] made to a copy of it. */
    private fun changed(change: (ByteArray) -> Unit) = sample().also(change)

    @Test
    fun whatIsWrittenIsReadBack() {
        val strokes = listOf(floatArrayOf(0f, 0f, 123.456f, 78.9f, 1000f, 500f), floatArrayOf(500.5f, 250.25f), floatArrayOf(1e-3f, 499.999f))
        for (ink in 0 until inks) {
            val read = decode(SignatureFile.encode(SignatureStrokes(ink, strokes)))!!
            assertEquals(ink, read.ink)
            assertEquals(strokes.size, read.strokes.size)
            for (i in strokes.indices) assertArrayEquals(strokes[i], read.strokes[i], 0f)
        }
        // The layout itself: the magic, the version, the ink and the counts.
        assertArrayEquals(
            byteArrayOf(0x55, 0x53, 0x49, 0x47, 1, 1, 0, 1, 0, 1, 0x3F, 0x80.toByte(), 0, 0, 0x40, 0, 0, 0),
            encode(floatArrayOf(1f, 2f), ink = 1),
        )
    }

    @Test
    fun theLargestSignatureIsReadBack() {
        val long = encode(FloatArray(2 * maxPoints) { (it % 500).toFloat() })
        assertEquals(2 * maxPoints, decode(long)!!.strokes.single().size)
        val dots = SignatureFile.encode(SignatureStrokes(0, List(maxPoints) { floatArrayOf(1f, 2f) }))
        assertEquals(SignatureFile.maxBytes(maxPoints), dots.size)
        assertEquals(maxPoints, decode(dots)!!.strokes.size)
    }

    @Test
    fun moreThanTheLimitIsRefused() {
        assertNull(decode(encode(FloatArray(2 * (maxPoints + 1)))))
        assertNull(decode(encode(FloatArray(2 * maxPoints), floatArrayOf(1f, 2f))))
        assertNull(decode(SignatureFile.encode(SignatureStrokes(0, List(maxPoints + 1) { floatArrayOf(1f, 2f) }))))
    }

    @Test
    fun anythingOutOfRangeIsRefused() {
        for (x in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -1f, 1000.5f)) {
            assertNull("x $x", decode(encode(floatArrayOf(x, 1f))))
        }
        for (y in listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f, 500.5f)) {
            assertNull("y $y", decode(encode(floatArrayOf(1f, y))))
        }
        for (ink in listOf(inks, 255)) assertNull("ink $ink", decode(sample(ink)))
    }

    @Test
    fun nothingDrawnIsRefused() {
        assertNull(decode(encode()))
        assertNull(decode(encode(FloatArray(0))))
        assertNull(decode(encode(floatArrayOf(1f, 2f), FloatArray(0))))
    }

    @Test
    fun everyShortenedFileIsRefused() {
        val whole = sample()
        assertNotNull(decode(whole))
        for (length in whole.indices) assertNull("the first $length bytes", decode(whole.copyOf(length)))
    }

    @Test
    fun extraBytesAnotherVersionAndOtherFilesAreRefused() {
        assertNull(decode(sample() + 0))
        assertNull(decode(sample() + sample()))
        assertNull(decode(changed { it[4] = 0 }))
        assertNull(decode(changed { it[4] = 2 }))
        assertNull(decode(changed { it[0] = 0 }))
        assertNull(decode("%PDF-1.7\n".toByteArray()))
        // Counts that claim more than the file holds.
        assertNull(decode(changed { it[6] = -1; it[7] = -1 }))
        assertNull(decode(changed { it[8] = -1; it[9] = -1 }))
    }

    @Test
    fun damagedFilesNeverThrow() {
        val random = Random(4500)
        val whole = sample()
        var refused = 0
        repeat(10_000) {
            var bytes = whole.copyOf()
            repeat(1 + random.nextInt(4)) { bytes[random.nextInt(bytes.size)] = random.nextInt(256).toByte() }
            when (random.nextInt(10)) {
                0 -> bytes = bytes.copyOf(random.nextInt(bytes.size + 1))
                1 -> bytes += random.nextBytes(1 + random.nextInt(16))
            }
            val read = decode(bytes)
            if (read == null) {
                refused++
            } else {
                assertTrue(read.ink in 0 until inks)
                assertTrue(read.strokes.isNotEmpty() && read.strokes.all { it.size >= 2 && it.size % 2 == 0 })
                assertTrue(read.strokes.sumOf { it.size / 2 } <= maxPoints)
                for (stroke in read.strokes) for (i in stroke.indices) {
                    assertTrue(stroke[i] in 0f..(if (i % 2 == 0) SignatureLayout.PAD_WIDTH else SignatureLayout.PAD_HEIGHT))
                }
            }
        }
        assertTrue(refused > 0 && refused < 10_000)
    }
}
