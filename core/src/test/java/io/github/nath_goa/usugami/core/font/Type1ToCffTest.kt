package io.github.nath_goa.usugami.core.font

import io.github.nath_goa.usugami.core.font.type1Number as n
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class Type1ToCffTest {
    /** The four subroutines every Type 1 font starts with: the parts of a flex, and the one that takes new hints. */
    private val subrs = listOf(
        n(3) + n(0) + bytes(12, 16, 12, 17, 12, 17, 12, 33, 11),
        n(0) + n(1) + bytes(12, 16, 11),
        n(0) + n(2) + bytes(12, 16, 11),
        bytes(11),
    )

    private class Made(val bytes: ByteArray, val length1: Int, val length2: Int)

    /**
     * A Type 1 font with [glyphs] and more [subroutines], its [encoding] and [matrix] as the clear text gives
     * them. One with [others] has a second list of subroutines, numbered as the first is, as some old fonts do.
     */
    private fun font(
        glyphs: List<Pair<String, ByteArray>>, subroutines: List<ByteArray> = emptyList(),
        encoding: String = "StandardEncoding def", matrix: String = "/FontMatrix [0.001 0 0 0.001 0 0] readonly def",
        others: List<ByteArray> = emptyList(),
    ): Made {
        val clear = "%!PS-AdobeFont-1.0: Made 001.000\n/FontName /Made def\n$matrix\n/Encoding $encoding\ncurrentfile eexec\n"
        val plain = ByteArrayOutputStream()
        fun write(s: String) = plain.write(latin(s))
        fun hidden(outline: ByteArray) = encrypt(bytes(7, 7, 7, 7) + outline, 4330)
        write("HDU dup /Private 9 dict dup begin\n/RD {string currentfile exch readstring pop} executeonly def\n")
        for (list in listOf(subrs + subroutines, others)) {
            if (list.isEmpty()) continue
            write("/Subrs ${list.size} array\n")
            list.forEachIndexed { i, subr ->
                write("dup $i ${subr.size + 4} RD ")
                plain.write(hidden(subr))
                write(" NP\n")
            }
            write("ND\n")
        }
        write("2 index /CharStrings ${glyphs.size} dict dup begin\n")
        for ((name, outline) in glyphs) {
            write("/$name ${outline.size + 4} RD ")
            plain.write(hidden(outline))
            write(" ND\n")
        }
        write("end end\nreadonly put\nput\nmark currentfile closefile\n")
        val cipher = encrypt(plain.toByteArray(), 55665)
        return Made(latin(clear) + cipher + latin("0".repeat(64) + "\ncleartomark\n"), clear.length, cipher.size)
    }

    private fun converted(made: Made) = Type1ToCff.convert(made.bytes, made.length1, made.length2)!!

    /** Each glyph of the CFF [program] by its name, its outline written out in words. */
    private fun outlines(program: ByteArray): Map<String, String> {
        val font = CffForgetting.parse(program)!!
        return font.ids.indices.associate { gid ->
            font.string(font.ids[gid])!! to words(program.copyOfRange(font.glyphs.starts[gid], font.glyphs.starts[gid + 1]))
        }
    }

    private fun words(outline: ByteArray): String {
        val out = ArrayList<String>()
        var at = 0
        while (at < outline.size) {
            val b0 = outline[at++].toInt() and 0xFF
            out += when {
                b0 == 21 -> "move"
                b0 == 5 -> "line"
                b0 == 8 -> "curve"
                b0 == 14 -> "end"
                b0 == 28 -> readU16(outline, at).toShort().toString().also { at += 2 }
                b0 == 255 -> (readU32(outline, at).toInt() / 65536.0).toString().also { at += 4 }
                b0 in 32..246 -> (b0 - 139).toString()
                b0 in 247..250 -> ((b0 - 247) * 256 + (outline[at++].toInt() and 0xFF) + 108).toString()
                b0 in 251..254 -> (-(b0 - 251) * 256 - (outline[at++].toInt() and 0xFF) - 108).toString()
                else -> error("Operator $b0")
            }
        }
        return out.joinToString(" ")
    }

    private val notdef = ".notdef" to n(0) + n(100) + bytes(13, 14)

    /** A font of one glyph, A: 100 wide, from 10 to the right, with [outline] after that. */
    private fun outlineOf(outline: ByteArray, subroutines: List<ByteArray> = emptyList()) =
        outlines(converted(font(listOf(notdef, "A" to n(10) + n(100) + bytes(13) + outline), subroutines)))["A"]

    @Test fun linesAndCurvesAreDrawnAsTheyWere() {
        assertEquals(
            "100 15 6 move 7 0 line 0 8 line 1 2 line 1 2 3 4 5 6 curve 0 1 2 3 4 0 curve 1 0 2 3 0 4 curve end",
            outlineOf(
                n(5) + n(6) + bytes(21) + n(7) + bytes(6) + n(8) + bytes(7) + n(1) + n(2) + bytes(5) +
                    n(1) + n(2) + n(3) + n(4) + n(5) + n(6) + bytes(8) + n(1) + n(2) + n(3) + n(4) + bytes(30) + n(1) + n(2) + n(3) + n(4) + bytes(31, 9, 14),
            ),
        )
        // Moves one after the other are one; a line after a shape was closed starts a shape where the pen is.
        assertEquals("100 15 7 move 3 0 line 0 0 move 0 4 line end", outlineOf(n(5) + bytes(22) + n(7) + bytes(4) + n(3) + bytes(6, 9) + n(4) + bytes(7, 14)))
        // Hints go, and a fraction is written as one.
        assertEquals("100 10 0.5 move 1 0 line end", outlineOf(n(1) + n(2) + bytes(1) + n(1) + n(2) + bytes(12, 12, 4) + n(1) + bytes(6, 9, 14)))
    }

    @Test fun subroutinesAreFollowedAndAFlexIsItsTwoCurves() {
        assertEquals("100 10 0 move 5 0 line end", outlineOf(n(4) + bytes(10, 14), listOf(n(5) + bytes(6, 11))))
        // New hints: the number of the subroutine that gives them comes back from the call, and is called.
        assertEquals("100 10 0 move 5 0 line end", outlineOf(n(3) + n(1) + n(3) + bytes(12, 16, 12, 17, 10) + n(5) + bytes(6, 14)))
        val point = { x: Int, y: Int -> n(x) + n(y) + bytes(21) + n(2) + bytes(10) }
        val flex = n(1) + bytes(10) + point(30, 1) + point(-20, 0) + point(10, 0) + point(10, 1) + point(10, 0) + point(10, -1) + point(10, 0) + n(50) + n(70) + n(1) + n(0) + bytes(10)
        assertEquals("100 15 0 move 10 1 10 0 10 1 curve 10 0 10 -1 10 0 curve 0 9 line end", outlineOf(n(5) + bytes(22) + flex + n(9) + bytes(7, 9, 14)))
    }

    /** As renderers take it: the second list's fifth, which draws nothing, isn't the one called. */
    @Test fun ofTwoListsOfSubroutinesTheFirstCounts() {
        val font = font(
            listOf(notdef, "A" to n(10) + n(100) + bytes(13) + n(4) + bytes(10, 14)),
            subroutines = listOf(n(5) + bytes(6, 11)), others = List(5) { bytes(11) },
        )
        assertEquals("100 10 0 move 5 0 line end", outlines(converted(font))["A"])
    }

    @Test fun aLetterPutTogetherFromTwoOthersIsWrittenWhole() {
        // Aacute-like: A (code 65 of StandardEncoding) and acute (code 194), whose left edge, 7, goes to 20 + 3 - 7 across.
        val font = font(
            listOf(
                notdef, "A" to n(10) + n(100) + bytes(13) + n(5) + bytes(6, 9, 14), "acute" to n(7) + n(50) + bytes(13) + n(6) + bytes(7, 9, 14),
                "Aacute" to n(3) + n(90) + bytes(13) + n(7) + n(20) + n(40) + n(65) + bytes(247, 194 - 108, 12, 6),
            ),
        )
        assertEquals("90 10 0 move 5 0 line 8 40 move 0 6 line end", outlines(converted(font))["Aacute"])
    }

    @Test fun theFontsOwnMatrixIsWorkedIn() {
        val glyphs = listOf(notdef, "A" to n(10) + n(100) + bytes(13) + n(20) + bytes(7, 9, 14))
        assertEquals("50 5 0 move 0 10 line end", outlines(converted(font(glyphs, matrix = "/FontMatrix [ 0.0005 0 0 .0005 0 0 ] def")))["A"])
        // Slanted: what is higher is further to the right.
        assertEquals("100 10 0 move 5 20 line end", outlines(converted(font(glyphs, matrix = "/FontMatrix [0.001 0 0.00025 0.001 0 0] def")))["A"])
    }

    @Test fun glyphsKeepTheirNamesAndCodes() {
        val letter = { name: String -> name to n(0) + n(100) + bytes(13, 14) }
        // .notdef needn't come first in a Type 1 program, and one glyph may have two codes.
        val made = font(
            listOf(letter("g17"), letter("A"), notdef, letter("Eacute")),
            encoding = "256 array\n0 1 255 {1 index exch /.notdef put} for\ndup 1 /g17 put\ndup 2 /Eacute put\ndup 200 /g17 put\ndup 3 /gone put\nreadonly def",
        )
        val info = CffForgetting.read(converted(made))!!
        assertEquals(listOf(".notdef", "g17", "A", "Eacute"), info.names)
        assertEquals(mapOf(1 to "g17", 2 to "Eacute", 200 to "g17"), info.codes!!.withIndex().filter { it.value != 0 }.associate { it.index to info.names[it.value] })
        // StandardEncoding is named, not written out.
        val standard = CffForgetting.read(converted(font(listOf(notdef, letter("A")))))!!
        assertEquals("A", standard.codes?.get(65)?.let(standard.names::get))
    }

    @Test fun theSampleIsABoxAsBigAsTheEm() {
        val sample = Type1ToCff.sample()
        val program = Type1ToCff.convert(sample.program, sample.length1, sample.length2)!!
        assertEquals("1000 0 0 move 1000 0 line 0 1000 line -1000 0 line end", outlines(program)["A"])
    }

    @Test fun aProgramWithItsLengthsGivenWrongIsReadAndADamagedOneIsnt() {
        val made = font(listOf(notdef, "A" to n(10) + n(100) + bytes(13) + n(5) + bytes(6, 9, 14)))
        for ((length1, length2) in listOf(made.length1 - 3 to made.length2, 0 to 0, made.length1 to 40)) {
            assertEquals("100 10 0 move 5 0 line end", outlines(Type1ToCff.convert(made.bytes, length1, length2)!!)["A"])
        }
        assertNull(Type1ToCff.convert(ByteArray(0), 0, 0))
        assertNull(Type1ToCff.convert(made.bytes.copyOf(made.length1 + 60), made.length1, 60))
        // A subroutine that calls itself, and one that isn't there.
        assertNull(font(listOf(notdef, "A" to n(0) + n(9) + bytes(13) + n(4) + bytes(10, 14)), listOf(n(4) + bytes(10))).let { Type1ToCff.convert(it.bytes, it.length1, it.length2) })
        assertNull(font(listOf(notdef, "A" to n(0) + n(9) + bytes(13) + n(40) + bytes(10, 14))).let { Type1ToCff.convert(it.bytes, it.length1, it.length2) })
    }
}
