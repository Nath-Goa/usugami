package io.github.nath_goa.usugami.core.form

import io.github.nath_goa.usugami.core.form.FieldRules.Type
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldRulesTest {
    @Test
    fun flagsAreTheOnesOfThePdfStandard() {
        // ISO 32000 numbers the bits from 1.
        val bits = mapOf(
            FieldRules.READ_ONLY to 1, FieldRules.MULTILINE to 13, FieldRules.PASSWORD to 14, FieldRules.FILE_SELECT to 21,
            FieldRules.NO_TOGGLE_TO_OFF to 15, FieldRules.RADIO to 16, FieldRules.PUSH_BUTTON to 17, FieldRules.RADIOS_IN_UNISON to 26,
            FieldRules.COMBO to 18, FieldRules.EDIT to 19, FieldRules.MULTI_SELECT to 22,
        )
        for ((flag, bit) in bits) assertEquals(1 shl (bit - 1), flag)
    }

    @Test
    fun readOnlyPasswordSignatureAndPushButtonsAreLeftOut() {
        for (type in listOf(Type.TEXT, Type.BUTTON, Type.CHOICE)) {
            assertTrue(type.name, FieldRules.canFill(type, 0))
            assertFalse(type.name, FieldRules.canFill(type, FieldRules.READ_ONLY))
        }
        assertTrue(FieldRules.canFill(Type.TEXT, FieldRules.MULTILINE))
        assertFalse(FieldRules.canFill(Type.TEXT, FieldRules.PASSWORD))
        assertFalse(FieldRules.canFill(Type.TEXT, FieldRules.FILE_SELECT))
        assertTrue(FieldRules.canFill(Type.BUTTON, FieldRules.RADIO or FieldRules.NO_TOGGLE_TO_OFF or FieldRules.RADIOS_IN_UNISON))
        assertFalse(FieldRules.canFill(Type.BUTTON, FieldRules.PUSH_BUTTON))
        assertTrue(FieldRules.canFill(Type.CHOICE, FieldRules.COMBO or FieldRules.EDIT or FieldRules.MULTI_SELECT))
        assertFalse(FieldRules.canFill(Type.SIGNATURE, 0))
        assertFalse(FieldRules.canFill(Type.OTHER, 0))
    }

    @Test
    fun onlyVisibleFieldsAreCountedOnce() {
        // Field 3 has no widget to see, so it is neither offered nor counted.
        assertEquals(2, FieldRules.leftOut(visible = setOf(0, 1, 2), offered = setOf(1), ownerless = 0))
        assertEquals(3, FieldRules.leftOut(visible = setOf(0, 1, 2), offered = setOf(1), ownerless = 1))
        assertEquals(0, FieldRules.leftOut(visible = setOf(0, 1), offered = setOf(0, 1), ownerless = 0))
        assertEquals(2, FieldRules.leftOut(visible = emptySet(), offered = emptySet(), ownerless = 2))
    }
}
