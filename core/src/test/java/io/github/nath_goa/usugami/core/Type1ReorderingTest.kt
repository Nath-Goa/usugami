package io.github.nath_goa.usugami.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class Type1ReorderingTest {
    // ---- Writing a font in LibreOffice's layout: every byte of it is made here ----

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    private fun latin(s: String) = s.toByteArray(Charsets.ISO_8859_1)
    private fun text(b: ByteArray) = String(b, Charsets.ISO_8859_1)

    private fun number(value: Int) = bytes(value + 139)

    /** An outline: the width first (hsbw), then one line that only the glyph [n] draws. */
    private fun outline(n: Int, width: Int = 100 + n) = number(0) + number(width) + bytes(13) + number(n) + number(0) + bytes(21) + number(50) + number(n) + bytes(5, 9, 14)

    private val notdef = number(0) + number(250) + bytes(13, 14)

    /** The outline of a glyph put together from the glyphs with the codes [letter] and [accent] of StandardEncoding. */
    private fun joined(letter: Int, accent: Int) = number(0) + number(0) + bytes(13) + number(0) + number(0) + number(0) + bytes(255, 0, 0, 0, letter) + bytes(255, 0, 0, 0, accent) + bytes(12, 6)

    /** The five subroutines every Type 1 font starts with; the fifth calls what its callothersubr hands back, as LibreOffice's does. */
    private val subrs = listOf(
        number(3) + number(0) + bytes(12, 16, 12, 17, 12, 17, 12, 33, 11),
        number(0) + number(1) + bytes(12, 16, 11),
        number(0) + number(2) + bytes(12, 16, 11),
        bytes(11),
        number(1) + number(3) + bytes(12, 16, 12, 17, 10, 11),
    )

    private fun encrypt(plain: ByteArray, key: Int): ByteArray {
        var r = key
        return ByteArray(plain.size) { i ->
            val c = (plain[i].toInt() and 0xFF) xor (r shr 8)
            r = ((c + r) * 52845 + 22719) and 0xFFFF
            c.toByte()
        }
    }

    private fun hidden(outline: ByteArray) = encrypt(bytes(7, 7, 7, 7) + outline, 4330)

    private class Made(val bytes: ByteArray, val length1: Int, val length2: Int)

    /**
     * A font as LibreOffice writes one: [glyphs] in the order written (the first .notdef), each entry
     * `/name length RD bytes ND`, five subroutines (or [subrs]), an encoding of the font's own filled
     * with .notdef and then a line for each of [codes]. [tag] is a string the clear text holds,
     * [between] what stands between two lines of the encoding, [hex] writes the encrypted part as
     * hex digits.
     */
    private fun font(
        glyphs: List<Pair<String, ByteArray>>, codes: List<Pair<Int, String>>, subrs: List<ByteArray> = this.subrs, tails: List<String>? = null,
        tag: String = "", between: String = "\n", hex: Boolean = false, lead: ByteArray = bytes(72, 68, 85, 32), filled: Boolean = true, reader: String = "RD",
        id: String? = null, clearId: String? = id, other: String = "",
    ): Made {
        val encoding = "/Encoding 256 array\n" + (if (filled) "0 1 255 {1 index exch /.notdef put} for\n" else "") + codes.joinToString(between, postfix = "\n") { (code, name) -> "dup $code /$name put" } + "readonly def\n"
        val clear = "%!FontType1-1.0: Made 001.000\n11 dict begin\n/FontType 1 def\n/FontName /Made$tag def\n${clearId?.let { "/UniqueID $it def\n" } ?: ""}/FontBBox {-100 -200 900 800}readonly def\n$encoding" + "currentdict end\ncurrentfile eexec\n"
        val plain = ByteArrayOutputStream()
        fun write(s: String) = plain.write(latin(s))
        plain.write(lead)
        write("dup\n/Private 14 dict dup begin\n/$reader{string currentfile exch readstring pop}executeonly def\n/ND{noaccess def}executeonly def\n/NP{noaccess put}executeonly def\n/BlueValues [-11 0 1062 1082]ND\n${id?.let { "/UniqueID $it def\n" } ?: ""}$other/Subrs ${subrs.size} array\n")
        subrs.forEachIndexed { i, subr ->
            val data = hidden(subr)
            write("dup $i ${data.size} $reader ")
            plain.write(data)
            write(" NP\n")
        }
        write("ND\n2 index /CharStrings ${glyphs.size} dict dup begin\n")
        glyphs.forEachIndexed { i, (name, outline) ->
            val data = hidden(outline)
            write("/$name ${data.size} $reader ")
            plain.write(data)
            write(tails?.get(i) ?: " ND\n")
        }
        write("end end\nreadonly put\nput\ndup/FontName get exch definefont pop\nmark currentfile closefile\n")
        var cipher = encrypt(plain.toByteArray(), 55665)
        if (hex) cipher = latin(cipher.joinToString("") { "%02x".format(it.toInt() and 0xFF) }.chunked(64).joinToString("\n") + "\n")
        val trailer = latin("\n" + ("0".repeat(64) + "\n").repeat(8) + "cleartomark\n")
        return Made(latin(clear) + cipher + trailer, clear.length, cipher.size)
    }

    /** The letters of the font [glyphs] as one-letter names (each its own outline), the first the one that was used first. */
    private fun lo(order: List<Char>, extra: List<Char> = emptyList(), withNotdef: Boolean = true, between: String = "\n", subrs: List<ByteArray> = this.subrs): Made {
        val all = order + extra
        val glyphs = (if (withNotdef) listOf(".notdef" to notdef) else emptyList()) + all.map { it.toString() to outline(it.code) }
        return font(glyphs, all.mapIndexed { i, c -> i + 1 to c.toString() }, subrs = subrs, between = between)
    }

    private fun read(made: Made, tag: String? = null) = Type1Reordering.read(made.bytes, made.length1, made.length2, tag)

    /** The plan for the letters [live] of a font in [made]: each code's record is its letter and a width. */
    private fun planCoded(made: Made, live: List<Char>, pinned: Int = -1): Pair<Type1Reordering.Source, Type1Reordering.Plan>? {
        val source = read(made) ?: return null
        val codes = (1..255).filter { source.ownName(it)?.let { name -> name.single() in live } == true }
        val plan = Type1Reordering.planCoded(source, codes, pinned) { code -> arrayOf(latin(source.ownName(code)!!), bytes(5, 0, 0)) } ?: return null
        return source to plan
    }

    private fun written(made: Made, live: List<Char>, pinned: Int = -1): Type1Reordering.Written {
        val (source, plan) = planCoded(made, live, pinned)!!
        val out = Type1Reordering.write(source, plan)!!
        assertTrue(Type1Reordering.holds(source, plan, out))
        return out
    }

    /** The encrypted part of [out], decrypted, after its four leading bytes. */
    private fun plainOf(out: Type1Reordering.Written) = Type1Forgetting.decrypt(out.program, out.length1, out.length1 + out.length2, 55665).let { it.copyOfRange(4, it.size) }

    private fun clearOf(out: Type1Reordering.Written) = text(out.program.copyOf(out.length1))

    private fun namesOf(out: Type1Reordering.Written) = Type1Reordering.read(out.program, out.length1, out.length2)!!.names

    // ---- Codes that change ----

    @Test fun aFontNumberedByFirstUseComesOutTheSameWhateverOrderAndGlyphsTheDocumentHadBefore() {
        // The letters left are the same; the pages that went used other letters, in another order.
        val one = written(lo("xQRAPbyaz".toList(), extra = "kD".toList()), "ARab".toList())
        val two = written(lo("jbRaApQwxyz".toList()), "ARab".toList())
        val three = written(lo("aARb".toList()), "ARab".toList())
        assertArrayEquals(one.program, two.program)
        assertArrayEquals(one.program, three.program)
        assertEquals(listOf(one.length1, one.length2, one.length3), listOf(two.length1, two.length2, two.length3))
        // Each letter is the code its record gives it: the codes 1 and up with none left out, and the glyphs in the order of the codes.
        assertEquals(listOf(".notdef", "A", "R", "a", "b"), namesOf(one))
        val clear = clearOf(one)
        assertTrue(clear.contains("for\ndup 1 /A put\ndup 2 /R put\ndup 3 /a put\ndup 4 /b put\nreadonly def\n"))
        assertTrue(text(plainOf(one)).contains("/CharStrings 5 dict dup begin\n/.notdef "))
    }

    @Test fun aSubsetOfEveryCodeThereIsComesOutWholeWithNoGapAndTheSameWhateverTheOldOrderWas() {
        // Two subsets of 255 glyphs (codes 1 to 255), the second written in the first's reverse order: numbered again, they are one program.
        val names = (0 until 255).map { "" + ('a' + it / 26) + ('a' + it % 26) }
        fun full(order: List<String>): Made = font(listOf(".notdef" to notdef) + order.map { it to outline(names.indexOf(it) % 90 + 1) }, order.mapIndexed { i, name -> i + 1 to name })
        fun out(made: Made): Type1Reordering.Written {
            val source = read(made)!!
            val plan = Type1Reordering.planCoded(source, (1..255).toList()) { code -> arrayOf(latin(source.ownName(code)!!), bytes(5, 0, 0)) }!!
            return Type1Reordering.write(source, plan)!!.also { assertTrue(Type1Reordering.holds(source, plan, it)) }
        }
        val one = out(full(names))
        val two = out(full(names.reversed()))
        assertArrayEquals(one.program, two.program)
        assertEquals(256, namesOf(one).size)
        assertEquals(names.sorted(), namesOf(one).drop(1))
        // A code past 255 has no glyph to number: the font is left as it is.
        val source = read(full(names))!!
        assertNull(Type1Reordering.planCoded(source, (1..256).toList()) { arrayOf(bytes(1)) })
    }

    @Test fun theNewProgramHoldsEachGlyphAndSubroutineAsItWasAndNothingOfTheOldOrder() {
        val made = lo("xQRAPbyaz".toList())
        val (source, plan) = planCoded(made, "ARab".toList())!!
        val out = Type1Reordering.write(source, plan)!!
        val old = Type1Forgetting.read(made.bytes, made.length1, made.length2)!!
        assertEquals(10, old.names.size)
        val now = Type1Reordering.read(out.program, out.length1, out.length2)!!
        for (letter in "ARab") {
            assertArrayEquals(source.outline(source.placeOf(letter.toString())), now.outline(now.placeOf(letter.toString())))
        }
        // Five subroutines, as they were; the old bytes of the other letters are in no place of the program.
        val plain = text(plainOf(out))
        assertEquals(5, Regex("dup \\d \\d+ RD ").findAll(plain).count())
        assertFalse(plain.contains("/Q "))
        // The clear text and the trailer as they were; the new program is not longer than the old.
        assertTrue(clearOf(out).startsWith(text(made.bytes.copyOf(made.length1 - 0)).substringBefore("dup 1 /")))
        assertTrue(out.program.size < made.bytes.size)
        assertArrayEquals(made.bytes.copyOfRange(made.length1 + made.length2, made.bytes.size), out.program.copyOfRange(out.length1 + out.length2, out.program.size))
        assertEquals(made.bytes.size - made.length1 - made.length2, out.length3)
        // The same four bytes that mean nothing lead the encrypted part.
        assertArrayEquals(bytes(72, 68, 85, 32), Type1Forgetting.decrypt(out.program, out.length1, out.length1 + 4, 55665))
    }

    @Test fun theCodesAreTheRankOfTheirRecordsNotOfTheirOldNumbers() {
        val (_, plan) = planCoded(lo("xQRAPbyaz".toList()), "ARab".toList())!!
        // A is code 1 and 'r' (an old code of 3) is not there.
        val old = read(lo("xQRAPbyaz".toList()))!!
        val codeOf = { letter: Char -> (1..255).first { old.ownName(it) == letter.toString() } }
        assertEquals(listOf(1, 2, 3, 4), "ARab".map { plan.codes!![codeOf(it)] })
        assertEquals(-1, plan.codes!![codeOf('Q')])
    }

    @Test fun aPinnedLetterKeepsItsCodeAndTheOthersAreNumberedAroundIt() {
        val made = lo("abcdefg".toList())
        // The letter 'd' keeps code 4, which it has: the others are numbered around it.
        val (_, plan) = planCoded(made, "abcdefg".toList(), pinned = 4)!!
        val old = read(made)!!
        val codeOf = { letter: Char -> (1..255).first { old.ownName(it) == letter.toString() } }
        assertEquals(4, plan.codes!![codeOf('d')])
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), "abcdefg".map { plan.codes!![codeOf(it)] })
        // Where the letters left can't fill the numbers below the pinned one, there is no plan.
        assertNull(planCoded(lo("abcde".toList()), "ae".toList(), pinned = 5))
    }

    // ---- Codes that stay ----

    private fun named(order: List<Char>, extra: List<Char> = emptyList(), between: String = "\n"): Made {
        // cairo: the codes are the letters' own, the entries in the order of the codes.
        val all = order + extra
        val glyphs = listOf(".notdef" to notdef) + all.map { it.toString() to outline(it.code) }
        return font(glyphs, all.map { it.code to it.toString() }.sortedBy { it.first }, between = between)
    }

    private fun plannedNamed(made: Made, live: List<Char>): Pair<Type1Reordering.Source, Type1Reordering.Plan>? {
        val source = read(made) ?: return null
        val plan = Type1Reordering.planNamed(source, live.associate { it.code to it.toString() }) ?: return null
        return source to plan
    }

    @Test fun aFontNamedByItsGlyphsComesOutTheSameWhateverOrderAndGlyphsTheDocumentHadBefore() {
        fun out(made: Made): Type1Reordering.Written {
            val (source, plan) = plannedNamed(made, "ARab".toList())!!
            return Type1Reordering.write(source, plan)!!.also { assertTrue(Type1Reordering.holds(source, plan, it)) }
        }
        val one = out(named("xQRAPbyaz".toList()))
        val two = out(named("zybaRPAQxk".toList(), extra = "D".toList()))
        assertArrayEquals(one.program, two.program)
        // The glyphs in the order of their names, the codes as they were.
        assertEquals(listOf(".notdef", "A", "R", "a", "b"), namesOf(one))
        assertTrue(clearOf(one).contains("for\ndup 65 /A put\ndup 82 /R put\ndup 97 /a put\ndup 98 /b put\nreadonly def\n"))
    }

    // ---- Where the font is left as it is ----

    @Test fun aFontIsOnlyReadWhereItIsUnderstoodBeyondDoubt() {
        assertNotNull(read(lo("ab".toList())))
        // A sixth subroutine (cairo's copies of a Type 1 font keep those their glyphs called).
        assertNull(read(lo("ab".toList(), subrs = subrs + bytes(11))))
        assertNull(read(lo("ab".toList(), subrs = subrs.take(4))))
        // No .notdef; two entries to a line; a name twice; two entries that store differently.
        assertNull(read(lo("ab".toList(), withNotdef = false)))
        assertNull(read(lo("ab".toList(), between = " ")))
        val twice = font(listOf(".notdef" to notdef, "a" to outline(97), "a" to outline(98)), listOf(1 to "a"))
        assertNull(read(twice))
        val uneven = font(listOf(".notdef" to notdef, "a" to outline(97), "b" to outline(98)), listOf(1 to "a", 2 to "b"), tails = listOf(" ND\n", " ND\n", "ND\n"))
        assertNull(read(uneven))
        // An encoding that isn't filled first, or gives a glyph the program hasn't, or a code twice.
        assertNull(read(font(listOf(".notdef" to notdef, "a" to outline(97)), listOf(1 to "a"), filled = false)))
        assertNull(read(font(listOf(".notdef" to notdef, "a" to outline(97)), listOf(1 to "a", 2 to "b"))))
        assertNull(read(font(listOf(".notdef" to notdef, "a" to outline(97), "b" to outline(98)), listOf(1 to "a", 1 to "b"))))
        assertNull(read(font(listOf(".notdef" to notdef, "a" to outline(97)), emptyList())))
        // A program in the wrapping of a .pfb file.
        val made = lo("ab".toList())
        assertNull(Type1Reordering.read(bytes(0x80, 1) + made.bytes, made.length1 + 2, made.length2))
        // Written as hex digits it is read, and written again as bytes.
        val hex = font(listOf(".notdef" to notdef, "a" to outline(97), "b" to outline(98)), listOf(1 to "a", 2 to "b"), hex = true)
        assertNotNull(read(hex))
    }

    @Test fun aFontsUniqueIdIsLeftOutSoTheNumbersOfSeveralFontsSayNothingOfTheirOrder() {
        fun out(id: String): Type1Reordering.Written {
            val made = font(listOf(".notdef" to notdef, "a" to outline(97), "b" to outline(98)), listOf(1 to "a", 2 to "b"), id = id)
            return written(made, "ab".toList())
        }
        val one = out("4100001")
        val two = out("4100002")
        assertArrayEquals(one.program, two.program)
        assertFalse(clearOf(one).contains("UniqueID"))
        assertFalse(text(plainOf(one)).contains("UniqueID"))
        // The clear text only, or the private dictionary only (cairo's copies have it in the second).
        val clearOnly = font(listOf(".notdef" to notdef, "a" to outline(97), "b" to outline(98)), listOf(1 to "a", 2 to "b"))
        assertArrayEquals(written(clearOnly, "ab".toList()).program, one.program)
        // A font with an /XUID, an /UniqueID that isn't a number or one written after the outlines is left as it is.
        val xuid = font(listOf(".notdef" to notdef, "a" to outline(97)), listOf(1 to "a"), other = "/XUID [1 11 4100001]def\n")
        assertNull(read(xuid))
        assertNull(read(font(listOf(".notdef" to notdef, "a" to outline(97)), listOf(1 to "a"), id = "{4100001} readonly")))
    }

    @Test fun aSubsetsTagInTheProgramLeavesTheFontAsItIs() {
        val made = font(listOf(".notdef" to notdef, "a" to outline(97), "b" to outline(98)), listOf(1 to "a", 2 to "b"), tag = "BAAAAA")
        assertNotNull(read(made))
        assertNull(read(made, "BAAAAA"))
        assertNotNull(read(made, "CAAAAA"))
    }

    @Test fun codesNotNumberedByFirstUseAreLeftToTheFontsThatNameTheirLetters() {
        // The codes don't rise along the glyphs: not a font numbered by first use.
        val made = font(listOf(".notdef" to notdef, "a" to outline(97), "b" to outline(98), "c" to outline(99)), listOf(3 to "a", 2 to "b", 1 to "c").sortedBy { it.first })
        assertFalse(read(made)!!.numbered)
        assertNull(planCoded(made, "abc".toList()))
        // A glyph with no code of its own in the encoding.
        val missing = font(listOf(".notdef" to notdef, "a" to outline(97), "b" to outline(98)), listOf(1 to "a"))
        assertFalse(read(missing)!!.numbered)
        // Code 0 isn't one a font numbers by first use.
        assertTrue(read(lo("abc".toList()))!!.numbered)
    }

    @Test fun aFontNamedByItsGlyphsIsLeftWhereTheCodesDontLeadToTheGlyphsTheWayTheEncodingDoes() {
        val made = named("abc".toList())
        val source = read(made)!!
        assertNotNull(Type1Reordering.planNamed(source, mapOf(97 to "a", 98 to "b")))
        // The encoding the PDF names gives the code another glyph than the program's own.
        assertNull(Type1Reordering.planNamed(source, mapOf(97 to "b")))
        // A code the program's encoding doesn't give; .notdef; two codes for one glyph; nothing.
        assertNull(Type1Reordering.planNamed(source, mapOf(100 to "d")))
        assertNull(Type1Reordering.planNamed(source, mapOf(97 to ".notdef")))
        assertNull(Type1Reordering.planNamed(source, emptyMap()))
        val twice = font(listOf(".notdef" to notdef, "a" to outline(97)), listOf(65 to "a", 97 to "a"))
        assertNull(Type1Reordering.planNamed(read(twice)!!, mapOf(65 to "a", 97 to "a")))
    }

    @Test fun namesThatAreOnlyTheOldOrderLeaveTheFontAsItIs() {
        // Glyphs named g1, g2, g3 are numbered in the order they came, as the codes are.
        val names = listOf("g1", "g2", "g3", "g4")
        val ordinal = font(listOf(".notdef" to notdef) + names.mapIndexed { i, n -> n to outline(i) }, names.mapIndexed { i, n -> i + 1 to n })
        assertNull(Type1Reordering.planCoded(read(ordinal)!!, listOf(1, 2, 3)) { arrayOf(bytes(it)) })
        // A real font's glyph numbers are larger than its count, and rise or not as they will.
        val real = font(listOf(".notdef" to notdef) + listOf("glyph517", "glyph9000", "glyph12").map { it to outline(it.length) }, listOf(1 to "glyph517", 2 to "glyph9000", 3 to "glyph12"))
        assertNotNull(Type1Reordering.planCoded(read(real)!!, listOf(1, 2, 3)) { arrayOf(bytes(it)) })
    }

    @Test fun aGlyphPutTogetherFromOthersOrTooLongToRunLeavesTheFontAsItIs() {
        val together = font(listOf(".notdef" to notdef, "a" to outline(97), "eacute" to joined(101, 194)), listOf(1 to "a", 2 to "eacute"))
        assertNull(Type1Reordering.planCoded(read(together)!!, listOf(1, 2)) { arrayOf(bytes(it)) })
        assertNotNull(Type1Reordering.planCoded(read(together)!!, listOf(1)) { arrayOf(bytes(it)) })
        // In a subroutine, no telling which glyphs use it.
        val inSubroutine = subrs.take(4) + (number(0) + number(0) + bytes(255, 0, 0, 0, 101, 255, 0, 0, 0, 194, 12, 6, 11))
        assertNull(read(lo("ab".toList(), subrs = inSubroutine)))
        // A subroutine that calls itself: PDFBox puts it in without a limit.
        val loop = subrs.take(3) + (number(3) + bytes(10, 11)) + subrs[4]
        val looping = font(listOf(".notdef" to notdef, "a" to number(0) + number(100) + bytes(13) + number(3) + bytes(10, 14), "b" to outline(98)), listOf(1 to "a", 2 to "b"), subrs = loop)
        val source = read(looping)!!
        assertNull(Type1Reordering.planCoded(source, listOf(1, 2)) { arrayOf(bytes(it)) })
        // A glyph that calls a subroutine that stays within the budget is fine.
        val calls = font(listOf(".notdef" to notdef, "a" to number(0) + number(100) + bytes(13) + number(1) + bytes(10, 14), "b" to outline(98)), listOf(1 to "a", 2 to "b"))
        assertNotNull(Type1Reordering.planCoded(read(calls)!!, listOf(1, 2)) { arrayOf(bytes(it)) })
    }

    @Test fun subroutinesThatCallEachOtherTooOftenAreOverTheBudget() {
        // Subroutine 0 holds two hundred calls of 1, which holds two hundred of 2 and so on: PDFBox would make 200^4 elements.
        val calls = { to: Int -> (1..200).fold(ByteArray(0)) { acc, _ -> acc + number(to) + bytes(10) } + bytes(11) }
        val deep = listOf(calls(1), calls(2), calls(3), calls(4), bytes(11))
        val glyph = number(0) + number(100) + bytes(13) + number(0) + bytes(10, 14)
        val made = font(listOf(".notdef" to notdef, "a" to glyph, "b" to outline(98)), listOf(1 to "a", 2 to "b"), subrs = deep)
        assertNotNull(read(made))
        assertNull(Type1Reordering.planCoded(read(made)!!, listOf(1, 2)) { arrayOf(bytes(it)) })
    }

    @Test fun anyByteOfTheResultThatDoesntSayWhatWasPlannedIsFoundOnReadingBack() {
        val made = lo("xQRAPbyaz".toList())
        val (source, plan) = planCoded(made, "ARab".toList())!!
        val out = Type1Reordering.write(source, plan)!!
        assertTrue(Type1Reordering.holds(source, plan, out))
        // A glyph in the wrong place.
        val swapped = Type1Reordering.Plan(plan.order.let { o -> o.copyOf().also { it[1] = o[2]; it[2] = o[1] } }, plan.codes, IntArray(plan.order.size) { it })
        assertFalse(Type1Reordering.holds(source, swapped, out))
        // A byte of the clear text (the trailer is the same bytes), of the encrypted part (any), changed.
        val clear = out.program.copyOf().also { it[5] = (it[5] + 1).toByte() }
        assertFalse(Type1Reordering.holds(source, plan, Type1Reordering.Written(clear, out.length1, out.length2, out.length3)))
        val trailer = out.program.copyOf().also { it[it.size - 3] = 'x'.code.toByte() }
        assertFalse(Type1Reordering.holds(source, plan, Type1Reordering.Written(trailer, out.length1, out.length2, out.length3)))
        // The glyph lines of the encoding not as planned.
        val wrong = Type1Reordering.Plan(plan.order, plan.codes, IntArray(plan.order.size) { if (it == 0) 0 else it + 1 })
        assertFalse(Type1Reordering.holds(source, wrong, out))
    }

    @Test fun checksBetweenGlyphsAreCalledAndStopTheRun() {
        val made = lo("abcd".toList())
        val source = read(made)!!
        var calls = 0
        assertNotNull(Type1Reordering.planCoded(source, listOf(1, 2, 3), check = { calls++ }) { arrayOf(bytes(it)) })
        // Each glyph that stays and .notdef.
        assertEquals(4, calls)
        var stopped = false
        try {
            Type1Reordering.planCoded(source, listOf(1, 2, 3), check = { throw IllegalStateException("stop") }) { arrayOf(bytes(it)) }
        } catch (_: IllegalStateException) {
            stopped = true
        }
        // A cancel is not swallowed: it passes through as it is thrown.
        assertTrue(stopped)
    }

    @Test fun theLeadBytesAndTheFormOfTheEncryptedPartDoNotChangeWhatIsWritten() {
        val plain = font(listOf(".notdef" to notdef, "a" to outline(97), "b" to outline(98)), listOf(1 to "a", 2 to "b"))
        val hex = font(listOf(".notdef" to notdef, "a" to outline(97), "b" to outline(98)), listOf(1 to "a", 2 to "b"), hex = true)
        val one = Type1Reordering.write(read(plain)!!, planCoded(plain, "ab".toList())!!.second)!!
        val two = Type1Reordering.write(read(hex)!!, planCoded(hex, "ab".toList())!!.second)!!
        assertArrayEquals(one.program, two.program)
    }
}
