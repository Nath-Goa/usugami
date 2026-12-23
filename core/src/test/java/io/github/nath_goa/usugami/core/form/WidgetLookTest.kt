package io.github.nath_goa.usugami.core.form

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetLookTest {
    @Test
    fun onlyQuarterTurnsCount() {
        for ((given, turn) in listOf(0 to 0, 90 to 90, 180 to 180, 270 to 270, 360 to 0, -90 to 270, 450 to 90, 45 to 0, -1 to 0)) {
            assertEquals("$given", turn, WidgetLook.rotation(given))
        }
        assertEquals(0, WidgetLook.rotation(Int.MIN_VALUE))
    }

    @Test
    fun aQuarterTurnSwapsTheSides() {
        assertEquals(100f to 20f, WidgetLook.box(100f, 20f, 0))
        assertEquals(20f to 100f, WidgetLook.box(100f, 20f, 90))
        assertEquals(100f to 20f, WidgetLook.box(100f, 20f, 180))
        assertEquals(20f to 100f, WidgetLook.box(100f, 20f, 270))
        assertNull(WidgetLook.box(0f, 20f, 0))
        assertNull(WidgetLook.box(Float.POSITIVE_INFINITY, 20f, 0))
        assertNull(WidgetLook.box(100f, Float.NaN, 0))
    }

    @Test
    fun theBorderStaysInsideTheBox() {
        assertEquals(0.5f, WidgetLook.borderInset(100f, 20f, 0.2f))
        assertEquals(0.5f, WidgetLook.borderInset(100f, 20f, 1f))
        assertEquals(3f, WidgetLook.borderInset(100f, 20f, 6f))
        assertNull(WidgetLook.borderInset(100f, 20f, 0f))
        assertNull(WidgetLook.borderInset(100f, 20f, -2f))
        assertNull(WidgetLook.borderInset(100f, 20f, Float.NaN))
        assertNull(WidgetLook.borderInset(100f, 20f, 40f))
        assertEquals(1f, WidgetLook.contentInset(100f, 20f, 0f))
        assertEquals(3f, WidgetLook.contentInset(100f, 20f, 3f))
        assertEquals(0f, WidgetLook.contentInset(100f, 20f, 30f))
        assertEquals(0f, WidgetLook.contentInset(1f, 20f, 0f))
    }

    @Test
    fun coloursThatCantBeReadAreIgnored() {
        assertArrayEquals(floatArrayOf(0.5f), WidgetLook.colour(listOf(0.5f)), 0f)
        assertArrayEquals(floatArrayOf(0f, 1f, 0f), WidgetLook.colour(listOf(0f, 1f, 0f)), 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f), WidgetLook.colour(listOf(0f, 0f, 0f, 1f)), 0f)
        assertNull(WidgetLook.colour(emptyList()))
        assertNull(WidgetLook.colour(listOf(0f, 0f)))
        assertNull(WidgetLook.colour(listOf(0f, null, 0f)))
        assertNull(WidgetLook.colour(listOf(2f)))
        assertNull(WidgetLook.colour(listOf(Float.NaN)))
    }
}
