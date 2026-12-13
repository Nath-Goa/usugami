package io.github.nath_goa.usugami.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SizeTargetTest {
    @Test fun decimalMegabytesAreAnExclusiveLimit() {
        val one = SizeTarget.parse("1")!!
        assertEquals(1_000_000L, one.bytes)
        assertTrue(one.fits(999_999))
        assertFalse(one.fits(1_000_000))
        assertFalse(one.fits(1_000_001))
        assertEquals(250_000L, SizeTarget.parse(" .25 ")!!.bytes)
        assertEquals("2.005", SizeTarget.parse("2,005")!!.mb)
        assertEquals("10", SizeTarget.parse("١٠٫٠٠")!!.mb)
        assertEquals(1_500_000L, SizeTarget.parse("१.५")!!.bytes)
        assertEquals(5_000_000_000L, SizeTarget.parse("5000")!!.bytes)
        for (bad in listOf("", "0", "-1", "+2", "1e2", ".", "0.0001", "NaN", "1.2.3", "1,2.3", "1 000", "1234567891234567")) {
            assertNull(bad, SizeTarget.parse(bad))
        }
    }

    @Test fun eachPdfKeepsItsSizeWhenReorderedOrRestored() {
        val two = SizeTarget(2000)
        val half = SizeTarget(500)
        val batch = BatchChoices(all = two.choice).following(listOf(8L, 9L)).withChoice(9L, half.choice)
            .withName(9L, "Small").following(listOf(9L, 8L, 10L))
        val packed = batch.pack()
        val again = BatchChoices.unpack(packed.ids, packed.names, packed.choices, packed.all)
        assertEquals(listOf(half, two, two), again.files.map { SizeTarget.fromChoice(it.choice) })
        assertEquals("Small", again.nameOf(9L))
        assertNull(again.common)
        for (level in 0..2) assertNull(SizeTarget.fromChoice(level))
        assertNull(SizeTarget.fromChoice(Int.MIN_VALUE))
        assertEquals(half, SizeTarget.fromChoice(again.following(listOf(9, 11)).choiceOf(11)))
    }
}
