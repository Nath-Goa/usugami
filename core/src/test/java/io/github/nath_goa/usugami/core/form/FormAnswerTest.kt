package io.github.nath_goa.usugami.core.form

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FormAnswerTest {
    private fun picked(vararg options: Int) = FormAnswer.Picked(options.toList())
    private fun words(text: String) = FormAnswer.Words(text)

    private fun options(vararg labels: String) = labels.map { FormOption(it, it) }

    private fun choice(
        vararg labels: String,
        kind: ChoiceKind = ChoiceKind.DROP_DOWN,
        many: Boolean = false,
        words: Boolean = false,
        optional: Boolean = true,
    ) = FormEntry.Choice(kind, options(*labels), many, words, optional)

    @Test
    fun answersSurviveSaving() {
        for (answer in listOf(words("Asha"), words(""), words("2"), words("=x"), words("0,3"), words("a\nb"), picked(2), picked(0, 3, 17), FormAnswer.NONE)) {
            assertEquals(answer.saved(), answer, FormAnswer.restore(answer.saved()))
        }
        assertEquals("=2", words("2").saved())
        assertEquals("==x", words("=x").saved())
        assertEquals("0,3", picked(0, 3).saved())
        assertEquals("", FormAnswer.NONE.saved())
    }

    @Test
    fun aDamagedDraftIsNoAnswer() {
        for (saved in listOf("x", "1,,2", "2,1", "1,1", "-1", "+1", "1,", ",1", " 1", "99999999999", "\u0661")) {
            assertNull(saved, FormAnswer.restore(saved))
        }
    }

    @Test
    fun typedTextKeepsItsLimitWithoutSplittingCharacters() {
        val short = FormEntry.Words(multiline = false, limit = 3)
        assertEquals("A\uD83D\uDE00B", short.typed("A\uD83D\uDE00BC"))
        assertEquals("A B", short.typed("A\r\nBC"))
        assertEquals("A\nB", FormEntry.Words(true, 3).typed("A\r\nBC"))
        val long = FormEntry.Words(false, Int.MAX_VALUE)
        assertEquals("a b c d", long.typed("a\rb\nc\u0000 d"))
        assertEquals("a\nb\nc", FormEntry.Words(true, Int.MAX_VALUE).typed("a\rb\r\nc"))
    }

    @Test
    fun tappingPicksOneAndTurnsOffOnlyWhereAllowed() {
        val optional = choice("A", "B")
        assertEquals(picked(1), optional.tapped(FormAnswer.NONE, 1))
        assertEquals(picked(0), optional.tapped(picked(1), 0))
        assertEquals(FormAnswer.NONE, optional.tapped(picked(1), 1))
        assertEquals(picked(0), optional.tapped(words("other"), 0))
        val stays = choice("A", "B", optional = false)
        assertEquals(picked(1), stays.tapped(picked(1), 1))
        assertEquals(picked(0), stays.tapped(picked(1), 0))
        assertThrows(IllegalArgumentException::class.java) { stays.tapped(FormAnswer.NONE, 2) }
    }

    @Test
    fun tappingAListOfManyAddsAndRemoves() {
        val list = choice("A", "B", "C", kind = ChoiceKind.LIST, many = true)
        val two = list.tapped(list.tapped(FormAnswer.NONE, 2), 0)
        assertEquals(picked(0, 2), two)
        assertEquals(picked(0, 1, 2), list.tapped(two, 1))
        assertEquals(picked(2), list.tapped(two, 0))
        assertEquals(FormAnswer.NONE, list.tapped(picked(2), 2))
    }

    @Test
    fun typedWordsThatNameAnOptionPickIt() {
        val city = choice("Pune", "New Delhi", "Pune", words = true)
        assertEquals(picked(0), city.typed("Pune"))
        assertEquals(picked(1), city.typed("New\r\nDelhi"))
        assertEquals(words("pune"), city.typed("pune"))
        assertEquals(words("Navi Mumbai East"), city.typed("Navi\nMumbai\u0000\rEast"))
        assertEquals(FormAnswer.NONE, city.typed(""))
        assertEquals(FormAnswer.NONE, city.typed("  \r\n\u0000 "))
    }

    @Test
    fun acceptsOnlyWhatTheFieldCanHold() {
        val single = choice("A", "B")
        assertTrue(single.accepts(picked(1)))
        assertTrue(single.accepts(FormAnswer.NONE))
        assertFalse(single.accepts(picked(2)))
        assertFalse(single.accepts(picked(-1)))
        assertFalse(single.accepts(picked(0, 1)))
        assertFalse(single.accepts(words("C")))
        assertFalse(choice("A", optional = false).accepts(FormAnswer.NONE))

        val many = choice("A", "B", "C", kind = ChoiceKind.LIST, many = true)
        assertTrue(many.accepts(picked(0, 2)))
        assertFalse(many.accepts(picked(2, 0)))
        assertFalse(many.accepts(picked(1, 1)))
        assertFalse(many.accepts(picked(1, 3)))

        val editable = choice("A", words = true)
        assertTrue(editable.accepts(words("C")))
        assertFalse("The name of an option is a pick", editable.accepts(words("A")))
        assertFalse(editable.accepts(words(" ")))
        assertFalse(editable.accepts(words("a\nb")))

        val text = FormEntry.Words(multiline = false, limit = 2)
        assertTrue(text.accepts(words("ab")))
        assertTrue(text.accepts(words("")))
        assertFalse(text.accepts(words("abc")))
        assertFalse(text.accepts(words("\n")))
        assertFalse(text.accepts(FormAnswer.NONE))
    }

    @Test
    fun answersAreShownByName() {
        val unnamed = { n: Int -> "Option $n" }
        val radio = choice("Yes", "", kind = ChoiceKind.RADIO)
        assertEquals("Yes", radio.shown(picked(0), unnamed))
        assertEquals("Option 2", radio.shown(picked(1), unnamed))
        assertEquals("", radio.shown(FormAnswer.NONE, unnamed))
        val list = choice("", "Mon", "Tue", kind = ChoiceKind.LIST, many = true)
        assertEquals("Mon\nTue", list.shown(picked(1, 2), unnamed))
        assertEquals("A blank option is no answer", "", list.shown(picked(0), unnamed))
        assertEquals("typed", list.shown(words("typed"), unnamed))
    }
}
