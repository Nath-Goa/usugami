package io.github.nath_goa.usugami.core.form

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListBoxLayoutTest {
    @Test
    fun theListScrollsToTheFirstPick() {
        // Rows 3..7 show: a pick among them leaves the list where it is, one outside them moves it.
        assertEquals(3, ListBoxLayout.top(20, 5, 3, listOf(3)))
        assertEquals(3, ListBoxLayout.top(20, 5, 3, listOf(7, 12)))
        assertEquals(8, ListBoxLayout.top(20, 5, 3, listOf(8)))
        assertEquals(2, ListBoxLayout.top(20, 5, 3, listOf(2)))
        assertEquals("No further than the end", 15, ListBoxLayout.top(20, 5, 0, listOf(19)))
        assertEquals(3, ListBoxLayout.top(20, 5, 3, emptyList()))
        // A bad /TI.
        assertEquals(1, ListBoxLayout.top(20, 5, -2, listOf(1)))
        assertEquals(0, ListBoxLayout.top(20, 5, 99, emptyList()))
        assertEquals(10, ListBoxLayout.top(20, 5, 19, listOf(10)))
        // Short lists never scroll.
        assertEquals(0, ListBoxLayout.top(3, 5, 2, listOf(2)))
        assertEquals(0, ListBoxLayout.top(3, 5, 2, emptyList()))
        assertEquals(0, ListBoxLayout.top(0, 5, 0, emptyList()))
    }

    @Test
    fun wholeRowsFitAndAtLeastOne() {
        assertEquals(3, ListBoxLayout.visibleRows(40f, 12f))
        assertEquals(2, ListBoxLayout.visibleRows(39f, 12f))
        assertEquals(1, ListBoxLayout.visibleRows(8f, 12f))
        assertEquals(1, ListBoxLayout.visibleRows(0f, 12f))
        assertEquals(1, ListBoxLayout.visibleRows(40f, 0f))
        assertEquals(1, ListBoxLayout.visibleRows(Float.NaN, 12f))
    }

    @Test
    fun aDamagedFontSizeIsTheUsualOne() {
        assertEquals(9f, ListBoxLayout.fontSize(9f))
        for (bad in listOf(0f, -1f, 5000f, Float.NaN, Float.POSITIVE_INFINITY)) assertEquals("$bad", 12f, ListBoxLayout.fontSize(bad))
    }

    @Test
    fun rowsRunDownFromTheTop() {
        assertEquals(12f, ListBoxLayout.rowHeight(5f, 5, 12f))
        assertEquals(6, ListBoxLayout.drawnRows(20, 0, 5))
        assertEquals(5, ListBoxLayout.drawnRows(20, 15, 5))
        assertEquals(3, ListBoxLayout.drawnRows(3, 0, 5))
        assertEquals(0, ListBoxLayout.drawnRows(0, 0, 5))
        assertEquals(1, ListBoxLayout.drawnRows(1, 0, Int.MAX_VALUE))
        assertEquals(500, ListBoxLayout.drawnRows(100_000, 0, Int.MAX_VALUE))
        assertEquals(48f, ListBoxLayout.textTop(50f))
        assertEquals(36f, ListBoxLayout.rowBottom(50f, 12f, 0))
        assertEquals(12f, ListBoxLayout.rowBottom(50f, 12f, 2))
    }

    @Test
    fun theTopIndexCountsEveryEntry() {
        // Entries 1 and 3 of /Opt can't be read, so rows 0..4 are at these places.
        val at = intArrayOf(0, 2, 4, 5, 6)
        assertEquals(1, ListBoxLayout.rowAt(at, 2))
        assertEquals("A skipped entry: the next row", 2, ListBoxLayout.rowAt(at, 3))
        assertEquals(5, ListBoxLayout.rowAt(at, 7))
        assertEquals(-1, ListBoxLayout.rowAt(at, -1))
        // Two rows show.
        assertNull(ListBoxLayout.newTop(at, 2, 2, listOf(2)))
        assertNull("A skipped entry already shows the pick", ListBoxLayout.newTop(at, 3, 2, listOf(2)))
        assertEquals(5, ListBoxLayout.newTop(at, 0, 2, listOf(4)))
        assertEquals(4, ListBoxLayout.newTop(at, 0, 2, listOf(2)))
        assertEquals(0, ListBoxLayout.newTop(at, 99, 2, emptyList()))
        assertEquals(0, ListBoxLayout.newTop(at, -4, 2, emptyList()))
        assertNull(ListBoxLayout.newTop(at, 0, 2, emptyList()))
    }
}
