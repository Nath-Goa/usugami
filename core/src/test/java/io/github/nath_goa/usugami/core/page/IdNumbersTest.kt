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

    @Test fun partOfACardNumberOrVirtualIdIsNeverSure() {
        // Twelve of the digits pass Verhoeff's check by themselves in each, and all sixteen Luhn's or Verhoeff's.
        val sixteens = (0..9999).map { "%04d".format(it) }.filter { luhn("234567890124$it") || IdNumbers.verhoeff("234567890124$it") }
        assertTrue("${sixteens.size}", sixteens.size > 1500)
        for (last in sixteens) {
            val all = found("Card 2345 6789 0124 $last")
            assertTrue(last, unsure(aadhaar) in all)
            assertTrue(last, all.all { !it.third && IdNumbers.verhoeff(it.second) })
        }
        val first = (3000..3999).filter { luhn("${it}234567890124") }
        assertEquals(100, first.size)
        for (four in first) assertTrue("$four", found("$four 2345 6789 0124").run { unsure(aadhaar) in this && none { it.third } })
        // Where no twelve of the sixteen pass there is nothing to list.
        assertFindsNothing("Card 2345 6789 0125 0000")
        assertFinds("Card 234567890124 ${sixteens.first()}", unsure(aadhaar))
    }

    @Test fun anAadhaarNumberBesideAnyAmountIsListed() {
        for (amount in 100..9900 step 100) for (written in listOf("$amount", "%04d".format(amount), "$amount.00")) {
            val values = numbers("Name Aadhaar Amount\nRavi 3456 7890 1238 1000\nAsha 2345 6789 0124 $written")
            assertTrue("$written: $values", values.containsAll(listOf("345678901238", "234567890124")))
        }
        for (roll in 1000..9999) assertTrue("$roll", "234567890124" in found("$roll 2345 6789 0124 Asha").map { it.second })
    }

    @Test fun aSecondReadingOfTheSameDigitsIsNeverSure() {
        assertFinds("Aadhaar: 6889 2156 8157 8062", Triple(IdKind.AADHAAR, "688921568157", true), Triple(IdKind.AADHAAR, "215681578062", false))
        assertFinds("Mobile: 75000 98765 43210", Triple(IdKind.MOBILE, "7500098765", true), unsure(mobile))
    }

    /** Only digits that go on without a break make a number part of a longer one. */
    @Test fun whatStandsBesideANumberOnlyMakesItUnsure() {
        for (text in listOf("INV2345 6789 0124", "2345 6789 0124th", "+234567890124", "Aadhaar: +2345 6789 0124")) assertFinds(text, unsure(aadhaar))
        for (text in listOf("Mob9876543210", "9876543210Email", "TXN98765 43210", "+44 98765 43210", "Fax: +1-9876543210")) assertFinds(text, unsure(mobile))
        // A date gives its year to no number.
        assertFinds("Aadhaar No. issued 15.03.2004 2345 6789 0124", aadhaar)
        assertFindsNothing("INV12345678901249", "98765432101", "2345678901245")
        // A number listed though something speaks against it takes no word from the next one.
        assertFinds("Mobile +44 98765 43210 912 3456780", unsure(mobile), Triple(IdKind.MOBILE, "9123456780", true))
    }

    private fun luhn(digits: String) = digits.reversed().mapIndexed { i, c -> (c - '0').let { if (i % 2 == 1) it * 2 else it }.let { it / 10 + it % 10 } }.sum() % 10 == 0

    @Test fun aGroupOfFourBesideAnAadhaarNumberDoesNotHideIt() {
        assertFinds("Aadhaar 2345 6789 0124 2026", aadhaar)
        // Sixteen digits that pass a check by chance.
        assertTrue(luhn("2345678901241995") || IdNumbers.verhoeff("2345678901241995"))
        assertFinds("Aadhaar: 2345 6789 0124 1995", unsure(aadhaar))
        for (text in listOf("DOB: 01/01/1990 2345 6789 0124", "DOB: 01-01-1990 2345 6789 0124", "2345 6789 0124 1500", "Asha 234567890124 1500")) assertFinds(text, unsure(aadhaar))
        for (year in 1940..2030) {
            for (text in listOf("DOB 01/01/$year 2345 6789 0124", "DOB 01-01-$year 2345 6789 0124", "Born $year 2345 6789 0124", "2345 6789 0124 $year-01-02", "Aadhaar 2345 6789 0124 $year")) {
                assertTrue(text, found(text).any { it.second == "234567890124" })
            }
        }
        // Two in a row are no card's number either.
        assertEquals(listOf("234567890124", "345678901238"), found("Members 2345 6789 0124 3456 7890 1238").map { it.second })
    }

    @Test fun aRowOfYearsIsNotSurelyAnAadhaarNumber() {
        assertTrue(IdNumbers.verhoeff("202320242025"))
        assertFinds("2023 2024 2025", Triple(IdKind.AADHAAR, "202320242025", false))
        assertFinds("Aadhaar 2023 2024 2025", Triple(IdKind.AADHAAR, "202320242025", true))
    }

    @Test fun aWrongCandidateDoesNotUseUpTheDigitsOfTheNumber() {
        assertTrue(IdNumbers.verhoeff("200423456789"))
        assertFinds("Aadhaar No. issued 15/03/2004 2345 6789 0124", aadhaar)
        assertFinds("Aadhaar No. issued 15-03-2004 2345 6789 0124", aadhaar)
        assertFinds("Aadhaar issued 2004 2345 6789 0124", Triple(IdKind.AADHAAR, "200423456789", false), aadhaar)
        // Which five digits belong together isn't known: every one of them is in a number listed.
        assertFinds("Rent 75000 98765 43210", Triple(IdKind.MOBILE, "7500098765", false), unsure(mobile))
        assertFinds("Aadhaar 2 2345 6789 0124", aadhaar)
    }

    @Test fun ninetyOneAndTenDigitsAreAMobileNumberUnlessTheWordSaysAadhaar() {
        assertTrue(IdNumbers.verhoeff("919876543216"))
        val number = Triple(IdKind.MOBILE, "9876543216", true)
        assertFinds("Mobile: 919876543216", number)
        for (text in listOf("919876543216", "https://wa.me/919876543216", "Aadhaar: NA Account No: 919876543216")) assertFinds(text, unsure(number))
        assertFinds("Aadhaar: 919876543216", Triple(IdKind.AADHAAR, "919876543216", true))
        assertFinds("Aadhaar: NA Mobile: 919876543216", number)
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
        // Without the word too: the PAN in it would otherwise not be listed either.
        for (wrong in listOf("27ZZZCZ4321Z1ZM", "00ZZZCZ4321Z1ZL")) assertFinds(wrong, Triple(IdKind.GSTIN, wrong, false))
        // Those who collect or deduct tax for others have C or D for the Z.
        for (kind in "CD") {
            val number = ("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ").map { "27ZZZCZ4321Z1$kind$it" }.single(IdNumbers::luhn36)
            assertFinds(number, Triple(IdKind.GSTIN, number, true))
        }
        assertFindsNothing("GSTIN 27ZZZCZ0000Z1ZL", "27ZZZCZ4321Z1AL")
    }

    // ---- Mobile numbers ----

    @Test fun aMobileNumberIsFoundHoweverItIsWritten() {
        for (text in listOf(
            "Mobile: 9876543210", "Mob. 98765 43210", "Ph: 98765-43210", "+91 98765 43210", "+91-9876543210", "+919876543210", "0091 9876543210",
            "(+91) 98765 43210", "Phone 09876543210", "Contact 987 654 3210", "Call 9876 543 210", "मोबाइल 98765 43210", "फ़ोन: 9876543210", "WhatsApp 91 98765 43210",
            "+91-09876543210", "+91 (0) 98765 43210", "+91 (0)9876543210", "+(91) 98765 43210", "+(91)-9876543210", "(0)98765 43210 mobile",
            "Mobile No 9876543210", "MobileNo: 9876543210", "Phone No. 9876543210", "PhoneNo.9876543210", "मोबाईल नंबर: 9876543210", "सम्पर्क: 9876543210", "मो. 9876543210", "मो. नं. 9876543210",
        )) assertFinds(text, mobile)
        assertFinds("Order 9876543210", unsure(mobile))
        for (text in listOf("Mobile: +9876543210", "Mobile + 9876543210", "Mobile 0919876543210", "Mobile 091 98765 43210", "Mobile 091-9876543210")) assertFinds(text, mobile)
        for (text in listOf("0919876543210", "+9876543210", "009876543210", "Mobile 009876543210")) assertFinds(text, unsure(mobile))
        // With another country's code it isn't an Indian number, though it may be one all the same.
        for (text in listOf("+44 9876543210", "+1 987 654 3210", "+44 (0) 9876543210", "+44 (0)98765 43210", "Mobile: +44 9876543210")) assertFinds(text, unsure(mobile))
        assertFinds("Mobile: +98 76543210", unsure(mobile))
        assertFindsNothing("5876543210", "Invoice 98765432101234", "Mobile 98765", "+98 76543210")
        // मो. before a name is Mohammad.
        assertFinds("मो. रफीक 9876543210", unsure(mobile))
    }

    @Test fun unusualGroupsAreAMobileNumberOnlyWhenItIsSure() {
        for (written in listOf("987 6543210", "98 76543210", "98 7654 3210")) {
            for (text in listOf("Mobile: $written", "+91 $written", "+91-$written")) assertFinds(text, mobile)
            assertFindsNothing(written, "Order $written")
        }
    }

    @Test fun theWholeOfAMobileNumberIsCovered() {
        for (written in listOf("+91 98765 43210", "+919876543210", "0091-98765-43210", "(+91) 98765 43210", "09876543210", "+91-09876543210", "+91 (0) 98765 43210", "+(91) 98765 43210")) {
            assertEquals(written, IdNumbers.find("Call $written now").single().shown)
        }
    }

    @Test fun oneWordIsEnoughForAList() =
        assertFinds("Mobile: 98765 43210 / 91234 56780", mobile, Triple(IdKind.MOBILE, "9123456780", true))

    @Test fun aMobileNumberBetweenOtherFiguresIsListed() {
        assertFinds("12345 98765 43210 11111", unsure(mobile))
        assertFinds("Asha 98765 43210 500", unsure(mobile))
        assertFinds("1 +91 98765 43210 500", mobile)
        val second = Triple(IdKind.MOBILE, "9123456780", false)
        assertEquals(listOf(mobile, second), coversIn("S.No Mobile Age\n1 98765 43210 45\n2 91234 56780 30"))
        for (written in listOf("98765 43210", "987 654 3210", "9876 543 210", "9876 543210")) {
            assertEquals(List(10) { "9876543210" }, numbers("S.No Mobile Age\n" + (1..10).joinToString("\n") { "$it $written ${20 + it}" }))
        }
        assertFinds("1 98765 43210 2345 6789 0124", unsure(mobile), aadhaar)
        assertFinds("560001 98765 43210 2345 6789 0124", unsure(mobile), aadhaar)
    }

    @Test fun numbersInARowAreEachFound() =
        assertEquals(listOf("9876543210", "9123456780", "9876543210"), found("Numbers 98765 43210 91234 56780 98765 43210").map { it.second })

    @Test fun whatIsShownIsAsTheTextWritesIt() {
        assertEquals("२३४५ ६७८९ ०१२४", IdNumbers.find("आधार २३४५ ६७८९ ०१२४").single().shown)
        assertEquals("०९८७६५४३२१०", IdNumbers.find("मोबाइल ०९८७६५४३२१०").single().shown)
        assertEquals("a 12 3 b", IdNumbers.asciiDigits("a १२ ٣ b"))
    }

    // ---- A number found again in a comment, a link or a field ----

    @Test fun aTextHoldsANumberHoweverItIsWritten() {
        for (text in listOf(
            "mailto:asha9876543210@example.com", "https://wa.me/919876543210", "tel:+91-98765-43210", "Flat 12 98765 43210", "00919876543210", "+91 (0) 98765 43210",
            "09876543210", "98765 - 43210", "९८७६५४३२१०", "MOB9876543210", "009876543210", "00 98765 43210", "+9876543210", "+ 98765 43210", "0919876543210", "091 98765 43210",
            "919876543210", "91-9876543210", "0091 9876543210", "+91 9876543210",
        )) assertTrue(text, IdNumbers.holds(PageText.fold(text), IdKind.MOBILE, "9876543210"))
        for (text in listOf("1239876543210", "98765432101", "98765 or 43210", "98765      43210", "9876543211", "5919876543210", "50919876543210", "")) {
            assertFalse(text, IdNumbers.holds(text, IdKind.MOBILE, "9876543210"))
        }
        for (text in listOf("aadhaar234567890124.pdf", "२३४५ ६७८९ ०१२४", "2345-6789-0124")) assertTrue(text, IdNumbers.holds(text, IdKind.AADHAAR, "234567890124"))
        for (text in listOf("91234567890124", "2345678901245", "0 234567890125")) assertFalse(text, IdNumbers.holds(text, IdKind.AADHAAR, "234567890124"))
        for (text in listOf("pan_zzzcz4321z.pdf", "GSTIN 27ZZZCZ4321Z1ZL")) assertTrue(text, IdNumbers.holds(text, IdKind.PAN, "ZZZCZ4321Z"))
        assertFalse(IdNumbers.holds("ZZZCZ4321Y", IdKind.PAN, "ZZZCZ4321Z"))
        assertTrue(IdNumbers.holds("x27zzzcz4321z1zl", IdKind.GSTIN, "27ZZZCZ4321Z1ZL"))
    }

    @Test fun aTextHoldsEveryNumberFoundInIt() {
        val random = Random(7)
        val parts = listOf("98765", "43210", "2345", "6789", "0124", "9876543210", "+91", "(0)", "+(91)", "91", "0", " - ", "-", " ", " ", " ", "ZZZPZ1234Z", "Aadhaar", "Mobile:", "987", "654", "3210", "98", "7654")
        var count = 0
        repeat(50_000) {
            val text = (1..12).joinToString("") { parts.random(random) }
            for (match in IdNumbers.find(text)) {
                count++
                assertTrue("$match in $text", IdNumbers.holds(text, match.kind, match.value))
            }
        }
        assertTrue("$count found", count > 5_000)
    }

    // ---- Which number a word is for ----

    @Test fun aWordIsForTheNumberBesideIt() {
        assertFinds("Aadhaar: 2345 6789 0124 PAN: ZZZPZ1234Z Mobile: 9876543210", aadhaar, pan, mobile)
        assertFinds("Invoice 9876543210 Mobile: 9123456780", unsure(mobile), Triple(IdKind.MOBILE, "9123456780", true))
        assertFinds("Aadhaar: 2345 6789 0124 Txn 9876543210", aadhaar, unsure(mobile))
        // The word is for the next number, or for one that isn't there.
        for (label in listOf("Mobile Number : ", "Mobile Number ", "Mobile No. : ", "Mobile: ")) {
            assertFinds("Account No 9876543210 ${label}9123456780", unsure(mobile), Triple(IdKind.MOBILE, "9123456780", true))
        }
        assertFinds("Mobile: NA Account No: 9876543210", unsure(mobile))
        assertFinds("Phone bill, consumer no. 9876543210", unsure(mobile))
        for (text in listOf("9876543210 (Mobile)", "Customer Mobile No: 9876543210", "Mobile No. of Asha Rao: 9876543210")) assertFinds(text, mobile)
        assertFinds("Aadhaar Card No: 234567890124", aadhaar)
        assertFinds("AadhaarNo: 234567890124", aadhaar)
        assertFinds("Aadhaar No 234567890124", aadhaar)
        // "pan" is a word of its own, not the end of one the search was cut in.
        for (length in 40..70) assertFinds("Japan ${"x ".repeat(length / 2)}zzzpz1234z", unsure(pan))
        assertFinds("company zzzpz1234z", unsure(pan))
    }

    // ---- How much chance finds ----

    /** The help repeats these figures: a change to the rules that lets more through fails here. */
    @Test fun chanceFindsFewOfThem() {
        val random = Random(20261231)
        fun digits(count: Int) = String(CharArray(count) { '0' + random.nextInt(10) })
        val rounds = 100_000
        val twelve = (1..rounds).map { found(digits(12)) }
        assertTrue(twelve.flatten().none { it.third })
        assertEquals(0.08, twelve.count { all -> all.any { it.first == IdKind.AADHAAR } } / rounds.toDouble(), 0.005)
        // Any ten digits that start with 6 to 9 are listed, unsure.
        repeat(rounds) { digits(9).let { nine -> for (first in 6..9) assertFinds("$first$nine", Triple(IdKind.MOBILE, "$first$nine", false)) } }
        val ten = (1..rounds).map { found(digits(10)) }
        assertTrue(ten.flatten().none { it.third })
        assertEquals(0.4, ten.count { it.isNotEmpty() } / rounds.toDouble(), 0.01)
        // In groups of four the check digit is all there is to go by: 7.97 in 100 of a million were sure.
        val groups = (1..rounds).map { found("${digits(4)} ${digits(4)} ${digits(4)}") }
        assertEquals(0.08, groups.count { all -> all.any { it.third } } / rounds.toDouble(), 0.003)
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

    /** [text] as [page] takes it, with each line break a part of its own. */
    private fun parts(text: String) = text.split(Regex("(?<=\n)|(?=\n)")).filter { it.isNotEmpty() }.toTypedArray()

    private fun coversIn(text: String) = covered(parts(text))

    /** What a comment gives: its line ends are kept, which [found] makes into spaces. */
    private fun inComment(text: String) = IdNumbers.find(text).map { Triple(it.kind, it.value, it.sure) }

    private fun numbers(text: String) = coversIn(text).map { it.second }

    private fun aadhaarNumbers(count: Int) = (0 until count).map { i ->
        val start = (23456789012L + i * 1111111111L).toString()
        start + ('0'..'9').single { IdNumbers.verhoeff(start + it) }
    }

    @Test fun everyNumberOfAColumnIsFound() {
        val twenty = aadhaarNumbers(20)
        val grouped = twenty.map { it.chunked(4).joinToString(" ") }
        for (heading in listOf("", "Aadhaar No.\n", "Names\n")) {
            assertEquals(twenty.map { Triple(IdKind.AADHAAR, it, true) }, coversIn(heading + grouped.joinToString("\n")))
            assertEquals(twenty, numbers(heading + twenty.joinToString("\n")))
        }
        assertEquals(twenty, numbers(grouped.withIndex().joinToString("\n") { (i, number) -> "${i + 1} $number" }))
        for (heading in listOf("", "Mobile\n", "Aadhaar\n")) for (serial in listOf(false, true)) for (written in listOf("98765 43210", "9876543210")) {
            val column = (1..20).joinToString("\n") { if (serial) "$it $written" else written }
            assertEquals("$heading$serial$written", List(20) { "9876543210" }, numbers(heading + column))
        }
        // One word is enough for a whole column, also with numbers that start or end like a year.
        for (start in listOf("20123456789", "23456782001")) {
            val number = start + ('0'..'9').single { IdNumbers.verhoeff(start + it) }
            assertTrue(coversIn("Aadhaar\n" + (twenty.take(3) + number + twenty.drop(3)).joinToString("\n")).run { size == 21 && all { it.third } })
        }
        assertTrue(coversIn("Mobile\n" + List(20) { "98765 43210" }.joinToString("\n")).all { it.third })
    }

    @Test fun noNumberIsMadeOfTwoLinesWithOneEach() {
        // The end of one and the start of the next would do, and neither is one of ours itself.
        assertEquals(emptyList<Any>(), coversIn("12345 67890\n12345 67890"))
        assertEquals(emptyList<Any>(), coversIn("Mobile\n12345 67890\n12345 67890"))
        val wrong = aadhaarNumbers(20).map { (it.dropLast(1) + ('0' + (it.last() - '0' + 1) % 10)).chunked(4).joinToString(" ") }
        assertEquals(emptyList<Any>(), coversIn(wrong.joinToString("\n")))
    }

    @Test fun figuresOnAnotherLineSayNothing() {
        for (text in listOf("2345 6789 0124\n2026", "Issued in 2024\n2345 6789 0124", "Issued in 2004\n2345 6789 0124", "Aadhaar card issued 2004\n2345 6789 0124", "DOB: 01/01/1990\n2345 6789 0124", "2024-\n2345 6789 0124", "Page 12-\n2345 6789 0124")) {
            assertEquals(text, listOf(aadhaar), coversIn(text))
        }
    }

    // Rows of a table that wrap: the figures beside both halves are a date's, an amount's or another number's.

    @Test fun aNumberCutInTwoBetweenADateAndAMobileNumberIsListed() =
        assertEquals(listOf(unsure(aadhaar), Triple(IdKind.MOBILE, "9812345670", false)), coversIn("Ravi 16/04/1977 2345 6789\n0124 9812345670"))

    @Test fun aNumberCutInTwoBetweenTwoMobileNumbersIsListed() =
        assertEquals(listOf(unsure(mobile), unsure(aadhaar), Triple(IdKind.MOBILE, "9123456780", false)), coversIn("Asha 98765 43210 2345\n6789 0124 91234 56780"))

    @Test fun aNumberCutInTwoBetweenAMobileNumberAndAmountsIsListed() =
        assertEquals(listOf(unsure(mobile), unsure(aadhaar)), coversIn("Asha 9876543210 2345 6789\n0124 1500 2000 30"))

    @Test fun aNumberCutInTwoBetweenOtherFiguresIsListedHoweverItIsCut() {
        val cut = unsure(aadhaar)
        // With a serial number before the mobile number, cut inside a group, and beside an amount.
        for (text in listOf("12 98765 43210 2345 6789\n0124 1500 2000 30", "Asha 98765 43210 23456\n7890124 91234 56780", "1,23,456.50 2345 6789\n0124 1500 2000 30")) {
            assertTrue(text, cut in coversIn(text))
        }
        // The same in a comment, whose lines are read as one text.
        assertTrue(cut in inComment("Ravi 16/04/1977 2345 6789\n0124 9812345670"))
        // A mobile number too.
        assertTrue(unsure(mobile) in coversIn("2345 6789 0124 98765\n43210 14340"))
    }

    @Test fun aNumberCutInTwoBesideADateWithHyphensIsListed() {
        for (date in listOf("16-04-1977", "16-04-77", "1977-04-16")) {
            for (text in listOf("411001 2345 6789\n0124 $date Ravi", "$date 98765\n43210 411001")) {
                val cut = unsure(if ("2345" in text) aadhaar else mobile)
                assertTrue(text, cut in coversIn(text))
                assertTrue(text, cut in inComment(text))
            }
        }
    }

    @Test fun aLongLineOfJoinedFiguresIsRead() {
        val line = List(100_000) { "12" }.joinToString(",")
        assertEquals(emptyList<Any>(), coversIn(line))
        assertTrue(unsure(aadhaar) in inComment("Ravi 16/04/1977 2345 6789\n0124 9812345670\n$line"))
    }

    @Test fun theYearOfADateHidesNoNumberCutInTwo() {
        // With some of these years the date's end and the first half pass for an Aadhaar number.
        val years = 1950..2020
        assertTrue(years.any { IdNumbers.verhoeff("${it}23456789") })
        for (year in years) for (date in listOf("15/03/$year", "15-03-$year", "15.03.$year")) {
            val text = "Asha $date 2345 6789\n0124 91234 56780"
            assertTrue(text, unsure(aadhaar) in coversIn(text))
        }
    }

    @Test fun aHyphenAtALinesEndIsTakenOutOnlyInsideANumber() {
        fun values(text: String) = page(*parts(text)).idNumbers().map { it.first.value }
        for (text in listOf("Mobile: 9876543210-\nAsha", "Mobile-\n9876543210", "Mobile: 987-\n654-3210", "Mobile 98765-\n43210", "Mobile: 98765432-\n10", "Mobile: 98765-\n432-\n10", "+91-\n98765-\n43210", "+91-\n9876543210", "+91\n98765 43210")) {
            assertEquals(text, listOf("9876543210"), values(text))
            assertTrue(text, coversIn(text).single().third)
        }
        for (text in listOf("PAN-\nZZZPZ1234Z", "PAN ZZZPZ1234Z-\nAsha Rao", "PAN ZZZPZ12-\n34Z")) assertEquals(text, listOf("ZZZPZ1234Z"), values(text))
        for (text in listOf("Aadhaar-\n2345 6789 0124", "Aadhaar 2345-\n6789-0124", "Aadhaar 234567-\n890124", "Aad-\nhaar 234567890124")) {
            assertEquals(text, listOf("234567890124"), values(text))
            assertTrue(text, coversIn(text).single().third)
        }
        assertEquals(listOf("9876543210", "9123456780"), values("9876543210-\n9123456780"))
        assertEquals(listOf("27ZZZCZ4321Z1ZL"), values("GSTIN 27ZZZCZ43-\n21Z1ZL"))
    }

    @Test fun aNumberCutInTwoIsNotHiddenByAShorterOne() {
        val whole = Triple(IdKind.AADHAAR, "987654321012", false)
        assertTrue(IdNumbers.verhoeff("987654321012"))
        assertEquals(listOf(unsure(mobile), whole), coversIn("Aadhaar 9876543210\n12").sortedBy { it.second.length })
        assertEquals(listOf(Triple(IdKind.MOBILE, "7654321012", false), whole), coversIn("98\n7654321012").sortedBy { it.second.length })
        // There 12 is the next row's.
        assertEquals(listOf("9876543210", "9123456780"), numbers("9876543210\n12 9123456780"))
        assertEquals(listOf("234567890124"), numbers("Aadhaar 234567 \n890124"))
    }

    @Test fun aNumberOverThreeLinesIsFound() {
        assertEquals(listOf("ZZZPZ1234Z"), numbers("PAN ZZZP\nZ123\n4Z"))
        assertEquals(listOf(gstin), coversIn("GSTIN 27ZZZC\nZ4321Z\n1ZL"))
        assertEquals(listOf(unsure(aadhaar)), coversIn("Aadhaar 23456\n78901\n24"))
    }

    @Test fun aColumnTooNarrowForItsNumbersGivesEveryPairOfPieces() {
        val right = listOf("9812345670", "8765432109")
        val all = coversIn("Mobile\n98123456\n70\n87654321\n09")
        assertEquals((right + "7087654321").map { Triple(IdKind.MOBILE, it, false) }.toSet(), all.toSet())
        val random = Random(300)
        for (cut in 1..9) for (heading in listOf("Mobile\n", "Names\n")) repeat(50) {
            val mobiles = List(10) { "${random.nextInt(6, 10)}" + String(CharArray(9) { '0' + random.nextInt(10) }) }
            val text = heading + mobiles.joinToString("\n") { it.take(cut) + "\n" + it.drop(cut) }
            val found = coversIn(text)
            assertTrue(text, found.map { it.second }.containsAll(mobiles))
            assertTrue(text, found.none { it.third && it.second !in mobiles })
        }
        // One way to pair them is as sure as its word makes it.
        assertEquals(listOf(mobile, Triple(IdKind.MOBILE, "9123456780", true)), coversIn("Mobile\n98765\n43210\n91234\n56780"))
        for (text in listOf("Mobile 098765\n43210", "Mobile 9198765\n43210")) assertEquals(text, listOf(mobile), coversIn(text).map { it.copy(second = it.second.takeLast(10)) })
        // In a comment the lines are read as one text.
        assertEquals(right.toSet(), IdNumbers.find("Mobile\n98123456\n70\n87654321\n09").map { it.value }.toSet() - "7087654321")
        assertTrue(IdNumbers.find("Mobile\n98123456\n70\n87654321\n09").none { it.sure })
    }

    @Test fun aPairingWhoseCheckDigitFailsTakesNoTickOffANumber() {
        fun check(text: String, ticked: List<String>, listed: List<String>) {
            val all = coversIn(text)
            assertEquals(text, ticked, all.filter { it.third }.map { it.second })
            assertEquals(text, listed.toSet(), all.filterNot { it.third }.map { it.second }.toSet())
        }
        // The end of one number and the start of the next, or a year below it: listed, as a digit may be mistyped.
        check("Aadhaar No. 2345 6789\n0124\n2024", listOf("234567890124"), listOf("678901242024"))
        // The third of this column has a mistyped digit itself: listed, and never ticked.
        check(
            "Aadhaar\n2345 6789\n0124\n3456 7890\n1238\n4567 8901\n2349",
            listOf("234567890124", "345678901238"),
            listOf("456789012349", "678901243456", "789012384567"),
        )
        // In a comment the lines are read as one text.
        assertEquals(listOf("234567890124"), IdNumbers.find("Aadhaar No. 2345 6789\n0124\n2024").filter { it.sure }.map { it.value })
    }

    /**
     * Short lines of figures are read without trying every line's end as a place where a number goes
     * on: that took nearly a hundred times as long as the same figures with a full stop ending each
     * line, which no number goes on over, and now takes under twenty times. Both are timed here, the
     * best of three each, so that a slow or busy machine doesn't fail what a fast one passes.
     */
    @Test fun shortLinesOfFiguresAreReadQuickly() {
        val random = Random(4)
        val figures = List(10_000) { random.nextInt(1000, 10_000).toString() }
        val open = page(*figures.flatMap { listOf(it, "\n") }.toTypedArray())
        val ended = page(*figures.flatMap { listOf("$it.", "\n") }.toTypedArray())
        fun best(page: PageText) = (1..3).minOf {
            val began = System.nanoTime()
            page.idNumbers()
            System.nanoTime() - began
        }
        // Once each before the timing, for the code to be compiled.
        open.idNumbers()
        ended.idNumbers()
        val (plain, stopped) = best(open) to best(ended)
        assertTrue("Read in ${plain / 1_000_000} ms, in ${stopped / 1_000_000} ms with each line ended", plain < 45 * stopped)
    }

    @Test fun aLongPageIsReadQuickly() {
        val row = "Asha Rao 2345 6789 0124 ZZZPZ1234Z +91 98765 43210 27ZZZCZ4321Z1ZL 1,234.00"
        val parts = (1..4000).flatMap { listOf(row, "\n") }.toTypedArray()
        val began = System.nanoTime()
        assertEquals(16_000, page(*parts).idNumbers().size)
        assertTrue("Read in ${(System.nanoTime() - began) / 1_000_000} ms", System.nanoTime() - began < 5_000_000_000)
    }
}
