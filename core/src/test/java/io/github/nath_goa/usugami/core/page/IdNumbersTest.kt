package io.github.nath_goa.usugami.core.page

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The numbers Redact PDF's Find ID numbers looks for. Every number here is made up: the Aadhaar
 * numbers count up (2345 6789 012 and its check digit), the PANs and GSTINs start with ZZZ.
 */
class IdNumbersTest {
    private fun found(text: String) = IdNumbers.find(PageText.fold(text)).map { Triple(it.kind, it.value, it.sure) }

    private fun assertFinds(text: String, vararg expected: Triple<IdKind, String, Boolean>) = assertEquals(text, expected.toList(), found(text))

    private fun assertFindsNothing(vararg texts: String) = texts.forEach { assertEquals(it, emptyList<Any>(), found(it)) }

    private val aadhaar = Triple(IdKind.AADHAAR, "234567890124", true)
    private val pan = Triple(IdKind.PAN, "ZZZPZ1234Z", true)
    private val gstin = Triple(IdKind.GSTIN, "27ZZZCZ4321Z1ZL", true)
    private val mobile = Triple(IdKind.MOBILE, "9876543210", true)
    private fun unsure(match: Triple<IdKind, String, Boolean>) = match.copy(third = false)

    // ---- Check digits ----

    @Test fun verhoeffCatchesEveryWrongDigitAndEverySwap() {
        val good = "234567890124"
        assertTrue(IdNumbers.verhoeff(good))
        assertTrue(IdNumbers.verhoeff("2345678901234565"))
        for (i in good.indices) for (c in '0'..'9') {
            if (c != good[i]) assertFalse("$c at $i", IdNumbers.verhoeff(good.replaceRange(i, i + 1, c.toString())))
        }
        for (i in 0 until good.length - 1) {
            assertFalse("Swapped at $i", IdNumbers.verhoeff(good.replaceRange(i, i + 2, "${good[i + 1]}${good[i]}")))
        }
        for (bad in listOf("", "2345 6789 0124", "23456789012x", "२३४५")) assertFalse(bad, IdNumbers.verhoeff(bad))
    }

    @Test fun luhnInBase36CatchesEveryWrongCharacter() {
        val good = "27ZZZCZ4321Z1ZL"
        for (valid in listOf(good, "07ZZZPZ1234Z2ZX", "38ZZYFY9876YAZD")) assertTrue(valid, IdNumbers.luhn36(valid))
        for (i in good.indices) for (c in ('0'..'9') + ('A'..'Z')) {
            if (c != good[i]) assertFalse("$c at $i", IdNumbers.luhn36(good.replaceRange(i, i + 1, c.toString())))
        }
        for (bad in listOf("", "A", good.lowercase(), "$good ")) assertFalse(bad, IdNumbers.luhn36(bad))
    }

    // ---- Aadhaar ----

    @Test fun anAadhaarNumberIsFoundHoweverItIsWritten() {
        for (text in listOf(
            "Aadhaar: 2345 6789 0124", "Aadhaar No. 234567890124", "AADHAR NUMBER 2345-6789-0124", "आधार संख्या: 2345 6789 0124",
            "2345 6789 0124", "2345\u00A06789\u00A00124", "2345 – 6789 – 0124", "234567890124 (Aadhaar)", "UID 234567890124",
            "आधार २३४५ ६७८९ ०१२४",
        )) assertFinds(text, aadhaar)
    }

    @Test fun anAadhaarNumberWithNothingButItsCheckDigitIsUnsure() = assertFinds("Ref 234567890124 dated", unsure(aadhaar))

    @Test fun aWrongCheckDigitIsGivenOnlyRightAfterItsWord() {
        assertFinds("Aadhaar 2345 6789 0125", Triple(IdKind.AADHAAR, "234567890125", false))
        assertFindsNothing("2345 6789 0125", "Order 234567890125", "Aadhaar copy enclosed. Account no: 001234567890")
    }

    @Test fun noAadhaarNumberStartsWithZeroOrOne() = assertFindsNothing("0345 6789 0124", "1345 6789 0124", "Aadhaar 1345 6789 0124")

    @Test fun aCardNumberOrVirtualIdIsNoAadhaarNumber() {
        // The first twelve digits pass Verhoeff's check by themselves in each.
        assertFindsNothing("Card 2345 6789 0124 0004", "2345 6789 0124 0001", "0001 2345 6789 0124")
        // Beside its word, digits that belong to another column don't hide it.
        assertFinds("Aadhaar 2345 6789 0124 2026", aadhaar)
    }

    // ---- PAN and GSTIN ----

    @Test fun aPanIsFound() {
        for (text in listOf("PAN: ZZZPZ1234Z", "ZZZPZ1234Z", "(ZZZPZ1234Z)", "pan zzzpz1234z", "पैन ZZZPZ1234Z")) assertFinds(text, pan)
        assertFinds("code zzzpz1234z", unsure(pan))
        // No holder has the letter D, and no PAN the number 0000; part of a longer word is none.
        assertFindsNothing("ZZZDZ1234Z", "ZZZPZ0000Z", "XZZZPZ1234Z", "ZZZPZ1234Z9")
    }

    @Test fun aGstinIsFoundAndNotThePanInIt() {
        for (text in listOf("GSTIN: 27ZZZCZ4321Z1ZL", "27ZZZCZ4321Z1ZL", "gstin 27zzzcz4321z1zl")) assertFinds(text, gstin)
        assertFinds("GSTIN 27ZZZCZ4321Z1ZM", Triple(IdKind.GSTIN, "27ZZZCZ4321Z1ZM", false))
        assertFindsNothing("27ZZZCZ4321Z1ZM", "00ZZZCZ4321Z1ZL", "GSTIN 27ZZZCZ0000Z1ZL")
    }

    // ---- Mobile numbers ----

    @Test fun aMobileNumberIsFoundHoweverItIsWritten() {
        for (text in listOf(
            "Mobile: 9876543210", "Mob. 98765 43210", "Ph: 98765-43210", "+91 98765 43210", "+91-9876543210", "+919876543210", "0091 9876543210",
            "(+91) 98765 43210", "Phone 09876543210", "Contact 987 654 3210", "Call 9876 543 210", "मोबाइल 98765 43210", "फ़ोन: 9876543210", "WhatsApp 91 98765 43210",
        )) assertFinds(text, mobile)
        assertFinds("Order 9876543210", unsure(mobile))
        assertFindsNothing("5876543210", "Invoice 98765432101234", "+44 9876543210", "+1 987 654 3210", "Mobile 98765")
    }

    @Test fun theWholeOfAMobileNumberIsCovered() {
        for (written in listOf("+91 98765 43210", "+919876543210", "0091-98765-43210", "(+91) 98765 43210", "09876543210")) {
            assertEquals(written, IdNumbers.find("Call $written now").single().shown)
        }
    }

    @Test fun oneWordIsEnoughForAList() =
        assertFinds("Mobile: 98765 43210 / 91234 56780", mobile, Triple(IdKind.MOBILE, "9123456780", true))

    @Test fun figuresInTheMiddleOfARowAreNoMobileNumber() {
        assertFindsNothing("12345 98765 43210 11111")
        // At the end of a row it may be one, and beside its word or with +91 it is.
        assertFinds("Asha 98765 43210 500", unsure(mobile))
        assertFinds("1 +91 98765 43210 500", mobile)
    }

    // ---- Which number a word is for ----

    @Test fun aWordIsForTheNumberBesideIt() {
        assertFinds("Aadhaar: 2345 6789 0124 PAN: ZZZPZ1234Z Mobile: 9876543210", aadhaar, pan, mobile)
        assertFinds("Invoice 9876543210 Mobile: 9123456780", unsure(mobile), Triple(IdKind.MOBILE, "9123456780", true))
        assertFinds("Aadhaar: 2345 6789 0124 Txn 9876543210", aadhaar, unsure(mobile))
        // "pan" is a word of its own, not the end of one the search was cut in.
        for (length in 40..70) assertFinds("Japan ${"x ".repeat(length / 2)}zzzpz1234z", unsure(pan))
        assertFinds("company zzzpz1234z", unsure(pan))
    }

    // ---- How much chance finds ----

    /** The plan's figures, which the help repeats: a change to the rules that lets more through fails here. */
    @Test fun chanceFindsFewOfThemAndNoneIsSure() {
        val random = Random(20261231)
        fun digits(count: Int) = String(CharArray(count) { '0' + random.nextInt(10) })
        val rounds = 100_000
        val twelve = (1..rounds).map { found(digits(12)) }
        assertTrue(twelve.flatten().none { it.third })
        assertEquals(0.08, twelve.count { all -> all.any { it.first == IdKind.AADHAAR } } / rounds.toDouble(), 0.005)
        val ten = (1..rounds).map { found(digits(10)) }
        assertTrue(ten.flatten().none { it.third })
        assertEquals(0.4, ten.count { it.isNotEmpty() } / rounds.toDouble(), 0.01)
    }

    // ---- On a page ----

    private fun page(vararg parts: String) = PageText.Builder().apply {
        var index = 0
        for (part in parts) when (part) {
            "\n" -> lineBreak()
            "_" -> gap()
            else -> for (c in part) glyph(index++, c.toString())
        }
    }.build()

    private fun covered(parts: Array<out String>): List<Triple<IdKind, String, Boolean>> {
        val glyphs = parts.filter { it != "\n" && it != "_" }.joinToString("")
        return page(*parts).idNumbers().map { (match, at) -> Triple(match.kind, at.joinToString("") { glyphs[it].toString() }, match.sure) }
    }

    private fun assertCovers(vararg parts: String, expected: List<Triple<IdKind, String, Boolean>>) = assertEquals(parts.joinToString(""), expected, covered(parts))

    @Test fun aNumberOnAPageCoversItsGlyphs() {
        assertCovers("Aadhaar: 2345 6789 0124.", expected = listOf(Triple(IdKind.AADHAAR, "234567890124", true)))
        assertCovers("Aadhaar", "\n", "2345 6789", "\n", "0124", expected = listOf(aadhaar))
        // A box for each digit, with gaps and no spaces between them.
        assertCovers("PAN ", *"ZZZPZ1234Z".flatMap { listOf("_", it.toString()) }.drop(1).toTypedArray(), expected = listOf(pan))
    }

    @Test fun aNumberCutByALineBreakIsFoundLessSurely() {
        assertCovers("GSTIN ", "27ZZZCZ43", "\n", "21Z1ZL", expected = listOf(gstin))
        assertCovers("500", "\n", "27ZZZCZ43", "\n", "21Z1ZL", "\n", "900", expected = listOf(gstin))
        assertCovers("PAN ZZZPZ12", "\n", "34Z", expected = listOf(unsure(pan)))
        assertCovers("9876543210", "\n", "9123456780", expected = listOf(unsure(mobile), Triple(IdKind.MOBILE, "9123456780", false)))
        assertCovers("Total 12", "\n", "34 items", expected = emptyList())
    }

    @Test fun aLongPageIsReadQuickly() {
        val row = "Asha Rao 2345 6789 0124 ZZZPZ1234Z +91 98765 43210 27ZZZCZ4321Z1ZL 1,234.00"
        val parts = (1..500).flatMap { listOf(row, "\n") }.toTypedArray()
        val began = System.nanoTime()
        assertEquals(2000, page(*parts).idNumbers().size)
        assertTrue("Read in ${(System.nanoTime() - began) / 1_000_000} ms", System.nanoTime() - began < 5_000_000_000)
    }
}
