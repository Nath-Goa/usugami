package io.github.nath_goa.usugami.core.form

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonGroupTest {
    private fun widget(vararg states: String, shown: String? = "Off", tip: String? = null) = ButtonWidget(states.toList(), shown, tip)

    private fun picked(vararg options: Int) = FormAnswer.Picked(options.toList())

    private fun radio(
        widgets: List<ButtonWidget>,
        exports: List<String?>? = null,
        value: String? = null,
        unison: Boolean = false,
        mustStay: Boolean = false,
    ) = ButtonGroup.read(ChoiceKind.RADIO, widgets, exports, value, unison, mustStay)!!

    private fun check(widgets: List<ButtonWidget>, exports: List<String?>? = null, value: String? = null) =
        ButtonGroup.read(ChoiceKind.CHECK, widgets, exports, value, unison = false, mustStay = false)!!

    private val ButtonGroup.labels get() = entry.options.map { it.label }

    @Test
    fun radioPicksOneAndTurnsTheOthersOff() {
        val group = radio(listOf(widget("a", "Off"), widget("b"), widget("c")), value = "a")
        assertEquals(listOf("a", "b", "c"), group.labels)
        assertEquals(picked(0), group.original)
        assertEquals(ChoiceKind.RADIO, group.entry.kind)
        assertFalse(group.entry.many)
        assertFalse(group.entry.words)
        assertEquals("b", group.value(picked(1)))
        assertEquals(listOf("Off", "b", "Off"), group.shown(picked(1)))
        assertEquals("Off", group.value(FormAnswer.NONE))
        assertEquals(listOf("Off", "Off", "Off"), group.shown(FormAnswer.NONE))
        assertEquals(1, group.optionOf(1))
        assertEquals("b", group.onName(1))
        assertNull(ButtonGroup.read(ChoiceKind.RADIO, emptyList(), null, null, false, false))
    }

    @Test
    fun noToggleToOffKeepsAChoiceButLetsAFirstOneBeUndone() {
        val widgets = listOf(widget("a"), widget("b"))
        val chosen = radio(widgets, value = "b", mustStay = true)
        assertFalse(chosen.entry.optional)
        assertEquals(picked(1), chosen.entry.tapped(chosen.original, 1))
        val empty = radio(widgets, mustStay = true)
        assertTrue(empty.entry.optional)
        assertEquals(FormAnswer.NONE, empty.entry.tapped(picked(1), 1))
        assertTrue(radio(widgets, value = "b").entry.optional)
        assertTrue(ButtonGroup.read(ChoiceKind.CHECK, widgets, null, "a", false, true)!!.entry.optional)
    }

    @Test
    fun radiosInUnisonGoOnTogether() {
        val group = radio(listOf(widget("x"), widget("y"), widget("x", tip = "Both ends")), unison = true)
        assertEquals("The first widget that gives a label: its state name", listOf("x", "y"), group.labels)
        assertEquals(0, group.optionOf(2))
        assertEquals(listOf("x", "Off", "x"), group.shown(picked(0)))
        assertEquals("y", group.value(picked(1)))
        assertEquals(listOf("Off", "y", "Off"), group.shown(picked(1)))
    }

    @Test
    fun radiosSharingANameWithoutUnisonAreSeparate() {
        val widgets = listOf(widget("yes"), widget("yes"))
        val group = radio(widgets)
        assertEquals(listOf("yes", "yes (2)"), group.labels)
        assertEquals("yes", group.value(picked(1)))
        assertEquals(listOf("Off", "yes"), group.shown(picked(1)))
        // Reading it back: /V names both, /AS says which.
        val again = radio(listOf(widget("yes"), widget("yes", shown = "yes")), value = "yes")
        assertEquals(picked(1), again.original)
        assertEquals("Without a lit one, the first", picked(0), radio(widgets, value = "yes").original)
    }

    @Test
    fun sharedExportTextsStaySeparateAndAreNumbered() {
        val group = radio(listOf(widget("0"), widget("1"), widget("2")), exports = listOf("Yes", "Yes", "No"), value = "1")
        assertEquals(listOf("Yes", "Yes (2)", "No"), group.labels)
        assertEquals(listOf("Yes", "Yes", "No"), group.entry.options.map { it.text })
        assertEquals(picked(1), group.original)
        assertEquals("2", group.value(picked(2)))
        assertEquals(listOf("Off", "1", "Off"), group.shown(picked(1)))
    }

    @Test
    fun numbersAsExportTextsNeverMoveTheChoice() {
        val widgets = listOf(widget("0", shown = "0"), widget("1"), widget("2"))
        val group = radio(widgets, exports = listOf("1", "2", "3"), value = "0")
        assertEquals(picked(0), group.original)
        assertEquals("0", group.value(group.original))
        assertEquals(listOf("0", "Off", "Off"), group.shown(group.original))
    }

    @Test
    fun aCheckBoxWithSeveralStatesIsAGroupThatClears() {
        val group = check(listOf(widget("S"), widget("L", shown = "L")), value = "L")
        assertEquals(ChoiceKind.CHECK, group.entry.kind)
        assertEquals(listOf("S", "L"), group.labels)
        assertEquals(picked(1), group.original)
        assertTrue(group.entry.optional)
        assertEquals(picked(0), group.entry.tapped(picked(1), 0))
        assertEquals(FormAnswer.NONE, group.entry.tapped(picked(0), 0))
        assertEquals(listOf("S", "Off"), group.shown(picked(0)))
        assertEquals("Off", group.value(FormAnswer.NONE))
    }

    @Test
    fun checkBoxesWithTheSameStateAreOne() {
        val group = check(listOf(widget("Yes"), widget("Yes")), value = "Yes")
        assertEquals(1, group.entry.options.size)
        assertEquals(picked(0), group.original)
        assertEquals(listOf("Yes", "Yes"), group.shown(picked(0)))
        assertEquals(listOf("Off", "Off"), group.shown(FormAnswer.NONE))
    }

    @Test
    fun offInVWinsOverALitWidget() {
        val group = radio(listOf(widget("a", shown = "a"), widget("b")), value = "Off")
        assertEquals(FormAnswer.NONE, group.original)
    }

    @Test
    fun aMissingOrUnknownValueFallsBackToTheLitWidget() {
        val widgets = listOf(widget("a"), widget("b", shown = "b"))
        assertEquals(picked(1), radio(widgets).original)
        assertEquals(picked(1), radio(widgets, value = "nothing").original)
        assertEquals(FormAnswer.NONE, radio(listOf(widget("a"), widget("b")), value = "nothing").original)
    }

    @Test
    fun aValueThatIsAnExportTextIsFound() {
        val widgets = listOf(widget("0"), widget("1"), widget("2"))
        assertEquals(picked(1), radio(widgets, exports = listOf("Red", "Green", "Blue"), value = "Green").original)
        val lit = listOf(widget("0"), widget("1"), widget("2", shown = "2"))
        assertEquals("The lit one of those with the text", picked(2), radio(lit, exports = listOf("Red", "Green", "Green"), value = "Green").original)
    }

    @Test
    fun aWidgetsOwnNameComesFromVThenAsThenTheFirstState() {
        val widgets = listOf(widget("a", "b"), widget("c", "d", shown = "d"), widget("e", "f"), widget("", "Off", "g"))
        val group = radio(widgets, value = "b")
        assertEquals(listOf("b", "d", "e", "g"), widgets.indices.map(group::onName))
        assertEquals(picked(0), group.original)
    }

    @Test
    fun buttonsWithNoLookGetFreeNames() {
        val group = radio(listOf(widget(), widget(), widget("1")))
        // Index 0 is free; index 1 is a sibling's name, so the next free number is 1 + 3.
        assertEquals(listOf("0", "4", "1"), (0..2).map(group::onName))
        assertEquals("Made-up names are no labels", listOf("", "", "1"), group.labels)
        assertEquals("4", group.value(picked(1)))
        assertEquals(listOf("Off", "4", "Off"), group.shown(picked(1)))
        // /AS is kept where it names something, and a made-up name keeps clear of it.
        val lit = radio(listOf(widget(), widget(shown = "0")))
        assertEquals(listOf("2", "0"), (0..1).map(lit::onName))
        assertEquals(listOf("", "0"), lit.labels)
        assertEquals(picked(1), lit.original)
        // A tip or an /Opt text still names a button with no look.
        val named = radio(listOf(widget(tip = "Left"), widget()), exports = listOf("l", "Right"))
        assertEquals(listOf("Left", "Right"), named.labels)
    }

    @Test
    fun labelsAreTheTipThenTheOptTextThenTheStateName() {
        val widgets = listOf(widget("a", tip = " First\r\nchoice "), widget("b", tip = "  "), widget("c"))
        val group = radio(widgets, exports = listOf("One", "Two", null))
        assertEquals(listOf("First choice", "Two", "c"), group.labels)
        assertEquals(" First\r\nchoice ", group.entry.options[0].text)
        assertEquals(200, radio(listOf(widget("a", tip = "x".repeat(500)))).labels.single().length)
        val repeated = radio(listOf(widget("a", tip = "T"), widget("b", tip = "T"), widget("c", tip = "T")))
        assertEquals(listOf("T", "T (2)", "T (3)"), repeated.labels)
        val unison = radio(listOf(widget(shown = "n"), widget("n", tip = "Named")), unison = true)
        assertEquals("The first widget that gives a label", listOf("n"), unison.labels)
    }

    @Test
    fun optListOfTheWrongLengthIsIgnored() {
        val widgets = listOf(widget("0"), widget("1"))
        val group = radio(widgets, exports = listOf("Red", "Green", "Blue"), value = "Green")
        assertEquals(listOf("0", "1"), group.labels)
        assertEquals(FormAnswer.NONE, group.original)
    }

    @Test
    fun aSingleBoxKeepsItsOwnState() {
        val accepted = check(listOf(widget("Accepted")))
        assertEquals("Accepted", accepted.value(picked(0)))
        assertEquals(FormAnswer.NONE, accepted.original)
        assertEquals("Yes", check(listOf(widget())).value(picked(0)))
        // With no look: the field's only known state, else /AS, else /V.
        val shared = check(listOf(widget(), widget("Only")))
        assertEquals(listOf("Only", "Only"), shared.shown(picked(0)))
        assertEquals("On", check(listOf(widget(shown = "On")), value = "Other").onName(0))
        val kept = check(listOf(widget()), value = "Agreed")
        assertEquals("Agreed", kept.onName(0))
        assertEquals(picked(0), kept.original)
        assertEquals("Yes", check(listOf(widget(shown = null)), value = "Off").onName(0))
    }

    @Test
    fun manyButtonsAreReadInOrder() {
        val group = radio(List(10_000) { widget() })
        assertEquals(10_000, group.entry.options.size)
        assertEquals("9999", group.value(picked(9999)))
    }
}
