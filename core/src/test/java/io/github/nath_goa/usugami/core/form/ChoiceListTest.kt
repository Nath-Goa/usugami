package io.github.nath_goa.usugami.core.form

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChoiceListTest {
    private fun picked(vararg options: Int) = FormAnswer.Picked(options.toList())

    /** Options whose export value and label are the same text, at their own places. */
    private fun plain(vararg texts: String) = texts.mapIndexed { i, text -> ListOption(text, text, i) }

    private fun pairs(vararg pairs: Pair<String, String>) = pairs.mapIndexed { i, (export, label) -> ListOption(export, label, i) }

    private val countries = pairs("IN" to "India", "XX" to "Elsewhere", "XX" to "Unknown", "FR" to "France")

    private fun list(
        options: List<ListOption>,
        vararg values: String,
        indexes: List<Int> = emptyList(),
        many: Boolean = false,
        words: Boolean = false,
        kind: ChoiceKind = if (words) ChoiceKind.DROP_DOWN else ChoiceKind.LIST,
    ) = ChoiceList.read(kind, options, values.toList(), indexes, many, words)!!

    private fun assertWritten(values: List<String>, indexes: List<Int>, written: ChoiceValue) {
        assertEquals(values, written.values)
        assertEquals(indexes, written.indexes)
    }

    @Test
    fun exportValuesAndLabelsStayPaired() {
        val list = list(countries, "FR", kind = ChoiceKind.DROP_DOWN)
        assertEquals(listOf("India", "Elsewhere", "Unknown", "France"), list.entry.options.map { it.label })
        assertEquals(picked(3), list.original)
        assertWritten(listOf("IN"), listOf(0), list.write(picked(0)))
        assertEquals("France", ChoiceList.labelFor(countries, "FR", emptyList()))
        assertEquals("ZZ", ChoiceList.labelFor(countries, "ZZ", emptyList()))
    }

    @Test
    fun positionsCountTheEntriesThatCantBeRead() {
        val options = listOf(ListOption("a", "A", 1), ListOption("b", "B", 4))
        assertWritten(listOf("b"), listOf(4), list(options).write(picked(1)))
        assertEquals(picked(1), list(options, "b", indexes = listOf(4)).original)
        assertEquals("An /I no option is at is set aside", picked(1), list(options, "b", indexes = listOf(2)).original)
    }

    @Test
    fun twoLabelsWithOneExportValueAreToldApartByIndex() {
        assertEquals(picked(2), list(countries, "XX", indexes = listOf(2)).original)
        assertEquals(picked(1), list(countries, "XX").original)
        assertEquals("Unknown", ChoiceList.labelFor(countries, "XX", listOf(2)))
        assertEquals("Elsewhere", ChoiceList.labelFor(countries, "XX", emptyList()))
        assertEquals("Elsewhere", ChoiceList.labelFor(countries, "XX", listOf(3)))
        assertWritten(listOf("XX"), listOf(2), list(countries).write(picked(2)))
        assertEquals(picked(1, 2), list(countries, "XX", "XX", many = true).original)
        assertEquals(picked(1, 2), list(countries, "XX", "XX", indexes = listOf(1, 2), many = true).original)
    }

    @Test
    fun theValueWinsOverADifferentIndex() {
        assertEquals(picked(3), list(countries, "FR", indexes = listOf(0)).original)
        assertEquals(picked(0, 3), list(countries, "IN", "FR", indexes = listOf(0, 1), many = true).original)
        // Each value as often as /V has it.
        assertEquals(picked(0, 1), list(countries, "IN", "XX", indexes = listOf(1, 2), many = true).original)
        assertEquals(picked(1), list(countries, "XX", indexes = listOf(1, 2)).original)
    }

    @Test
    fun anIndexAloneIsNoAnswer() {
        assertEquals(FormAnswer.NONE, list(countries, indexes = listOf(0)).original)
    }

    @Test
    fun aValueIsFoundByItsLabelWhenNoExportValueMatches() {
        assertEquals(picked(3), list(countries, "France").original)
        val crossed = pairs("a" to "b", "b" to "c")
        assertEquals("Export values come first", picked(1), list(crossed, "b").original)
        assertEquals(picked(0, 1), list(crossed, "b", "b", many = true).original)
    }

    @Test
    fun aValueNotInTheListIsShownButNotOffered() {
        val single = list(countries, "Atlantis", kind = ChoiceKind.DROP_DOWN)
        assertEquals(FormAnswer.Words("Atlantis"), single.original)
        assertEquals("Atlantis", single.entry.shown(single.original) { "" })
        assertFalse(single.entry.accepts(single.original))
        assertTrue(single.entry.accepts(picked(0)))
        val editable = list(countries, "Atlantis", words = true)
        assertTrue(editable.entry.accepts(editable.original))

        assertEquals(picked(0), list(countries, "Atlantis", "IN", many = true).original)
        assertEquals(FormAnswer.NONE, list(countries, "Atlantis", many = true).original)
        assertEquals("An empty /V is no answer", FormAnswer.NONE, list(countries, "").original)
        assertEquals("Only the first value of a single choice", picked(3), list(countries, "FR", "IN").original)
    }

    @Test
    fun typedWordsHaveNoIndex() {
        val editable = list(countries, words = true)
        assertTrue(editable.entry.words)
        assertEquals(FormAnswer.Words("Narnia"), editable.entry.typed("Narnia"))
        assertEquals(picked(3), editable.entry.typed("France"))
        assertWritten(listOf("Narnia"), emptyList(), editable.write(FormAnswer.Words("Narnia")))
    }

    @Test
    fun severalPicksAreSortedAndWrittenAsAList() {
        val days = list(plain("Mon", "Tue", "Wed"), "Wed", "Mon", many = true)
        assertTrue(days.entry.many)
        assertEquals(picked(0, 2), days.original)
        assertWritten(listOf("Mon", "Wed"), listOf(0, 2), days.write(days.original))
        assertWritten(listOf("Tue"), listOf(1), days.write(picked(1)))
    }

    @Test
    fun multiSelectIsForListBoxesAndTypingForDropDowns() {
        assertFalse(list(countries, many = true, kind = ChoiceKind.DROP_DOWN).entry.many)
        assertFalse(list(countries, words = true, kind = ChoiceKind.LIST).entry.words)
        assertFalse(list(countries).entry.many)
    }

    @Test
    fun noAnswerWritesNothing() {
        val list = list(countries, "IN")
        assertTrue(list.entry.optional)
        assertWritten(emptyList(), emptyList(), list.write(FormAnswer.NONE))
    }

    @Test
    fun aBlankOptionIsTheNoAnswer() {
        val options = pairs("" to " ", "a" to "A")
        val single = list(options, "a")
        assertFalse(single.entry.optional)
        assertEquals("Nothing is added", 2, single.entry.options.size)
        assertFalse(single.entry.accepts(FormAnswer.NONE))
        assertTrue(single.entry.accepts(picked(0)))
        assertWritten(listOf(""), listOf(0), single.write(picked(0)))
        assertEquals(picked(0), list(options, "").original)
        // Several picks and typed text can always be cleared.
        assertTrue(list(options, many = true).entry.optional)
        assertTrue(list(options, words = true).entry.optional)
        // A blank export value with a name is an option like the others.
        assertTrue(list(pairs("" to "None of these")).entry.optional)
    }

    @Test
    fun anEmptyListCantBeFilledUnlessTyped() {
        assertNull(ChoiceList.read(ChoiceKind.LIST, emptyList(), emptyList(), emptyList(), false, false))
        assertNull(ChoiceList.read(ChoiceKind.LIST, emptyList(), emptyList(), emptyList(), false, true))
        assertNull(ChoiceList.read(ChoiceKind.DROP_DOWN, emptyList(), emptyList(), emptyList(), false, false))
        val typed = list(emptyList(), "Pune", words = true)
        assertEquals(FormAnswer.Words("Pune"), typed.original)
        assertEquals(FormAnswer.Words("Goa"), typed.entry.typed("Goa"))
    }

    @Test
    fun labelsAreCleanedForTheScreenAndKeptForDrawing() {
        val long = "x".repeat(300)
        val options = list(pairs("1" to " Two\r\nlines ", "2" to long)).entry.options
        assertEquals("Two lines", options[0].label)
        assertEquals(" Two\r\nlines ", options[0].text)
        assertEquals(200, options[1].label.length)
        assertEquals(long, options[1].text)
    }

    @Test
    fun tenThousandOptionsReadInOrder() {
        val options = List(10_000) { ListOption("v$it", "Option $it", it) }
        val values = Array(10_000) { "v${9_999 - it}" }
        val list = list(options, *values, many = true)
        assertEquals(List(10_000) { it }, (list.original as FormAnswer.Picked).options)
        assertEquals("Option 9999", list.entry.options.last().label)
        assertEquals("v9999", list.write(list.original).values.last())
        assertTrue(list.entry.accepts(list.original))
    }

    @Test
    fun aListOverTheLimitIsNotOffered() {
        val full = List(ChoiceList.MAX_OPTIONS) { ListOption("v", "v", it) }
        assertNotNull(ChoiceList.read(ChoiceKind.LIST, full, emptyList(), emptyList(), false, false))
        val over = full + ListOption("v", "v", full.size)
        assertNull(ChoiceList.read(ChoiceKind.LIST, over, emptyList(), emptyList(), false, false))
        assertNull(ChoiceList.read(ChoiceKind.DROP_DOWN, over, emptyList(), emptyList(), false, true))
    }

    @Test
    fun eachPickIsShownWithItsOwnName() {
        val options = listOf(ListOption("1", "Canada", 0), ListOption("1", "United States", 1), ListOption("2", "Peru", 3))
        assertEquals(listOf("United States"), ChoiceList.labels(options, listOf("1"), listOf(1)))
        assertEquals(listOf("Canada", "United States"), ChoiceList.labels(options, listOf("1", "1"), listOf(0, 1)))
        assertEquals(listOf("Canada", "Peru"), ChoiceList.labels(options, listOf("1", "2"), emptyList()))
        assertEquals(listOf("United States", "typed"), ChoiceList.labels(options, listOf("1", "typed"), listOf(1, 99, -1)))
    }
}
