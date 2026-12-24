package io.github.nath_goa.usugami.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PdfPasswordTest {

    private fun passes(vararg passwords: String) {
        for (password in passwords) assertNull(shown(password), PdfPassword.problem(password))
    }

    private fun gives(problem: PdfPasswordProblem, vararg passwords: String) {
        for (password in passwords) assertEquals(shown(password), problem, PdfPassword.problem(password))
    }

    /** [password] by its code points, so a failure says which even when it can't be seen. */
    private fun shown(password: String) = password.codePoints().toArray().joinToString(" ") { "U+%04X".format(it) }

    @Test
    fun ordinaryPasswordsPass() {
        passes(
            "", "secret", "Tr0ub4dor&3", "two words", " before", "after ", "   ",
            "\u00E9", "पासवर्ड", "كلمةالسر", "\uD83D\uDE00",
        )
    }

    @Test
    fun lengthIsCountedInUtf8Bytes() {
        passes("a".repeat(127), "क".repeat(42))
        gives(PdfPasswordProblem.TOO_LONG, "a".repeat(128), "क".repeat(43))
    }

    @Test
    fun charactersPreparationChangesAreRefused() {
        gives(
            PdfPasswordProblem.CHARACTER,
            "a\tb", "a\nb", "a\u00A0b", "a\u00ADb", "a\u200Bb", "a\u200Cb", "a\u200Db", "a\uFE0F",
            "\uFB01", "\uFF21", "e\u0301", "\u0958", "\uE000", "a\uD800", "\uDC00a", "\uFFFF",
            "\uD840\uDC00", // U+20000, whose low 16 bits are a control's
        )
    }

    @Test
    fun rightToLeftLettersStandAlone() {
        passes("سلام", "שלום", "سلام 123 سلام")
        gives(PdfPasswordProblem.DIRECTION, "سلام123", "123سلام", "سلامabc", "سلام ", "سلامaسلام")
    }

    @Test
    fun theFirstProblemIsTheOneReported() {
        gives(PdfPasswordProblem.TOO_LONG, "\t".repeat(200))
        gives(PdfPasswordProblem.CHARACTER, "سلام\tabc")
    }
}
