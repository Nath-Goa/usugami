package io.github.nath_goa.usugami.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class CffForgettingTest {
    // ---- Writing a font: every byte of it is made here, so each test knows where everything stands ----

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    /** A whole number as dictionaries and outlines write it: in the fewest bytes, or ([wide], dictionaries only) in five. */
    private fun number(value: Int, wide: Boolean = false): ByteArray = when {
        wide -> bytes(29, value shr 24, value shr 16, value shr 8, value)
        value in -107..107 -> bytes(value + 139)
        value in 108..1131 -> bytes(((value - 108) shr 8) + 247, value - 108)
        value in -1131..-108 -> bytes(((-value - 108) shr 8) + 251, -value - 108)
        else -> bytes(28, value shr 8, value)
    }

    /** An INDEX of [items], its places written in two bytes each. */
    private fun index(items: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(bytes(items.size shr 8, items.size))
        if (items.isEmpty()) return out.toByteArray()
        out.write(2)
        var at = 1
        for (i in 0..items.size) {
            out.write(bytes(at shr 8, at))
            if (i < items.size) at += items[i].size
        }
        items.forEach(out::write)
        return out.toByteArray()
    }

    /** Where each of the [items] of an INDEX at [at] stands. */
    private fun places(at: Int, items: List<ByteArray>): List<IntRange> {
        var p = at + (if (items.isEmpty()) 2 else 3 + 2 * (items.size + 1))
        return items.map { item -> (p until p + item.size).also { p += item.size } }
    }

    /** A charset in the form [form] for the names or CIDs [ids] of the glyphs from 1 on. */
    private fun charset(form: Int, ids: List<Int>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(form)
        var i = 0
        while (i < ids.size) {
            var more = 0
            if (form != 0) while (i + more + 1 < ids.size && ids[i + more + 1] == ids[i + more] + 1 && more < (if (form == 1) 255 else 65535)) more++
            out.write(bytes(ids[i] shr 8, ids[i]))
            if (form == 1) out.write(more) else if (form == 2) out.write(bytes(more shr 8, more))
            i += more + 1
        }
        return out.toByteArray()
    }

    /** The number of the string [name]: a standard one's, or its place among the font's [own] from 391 on. */
    private fun sid(name: String, own: List<String>) = PostScriptNames.standardId(name).takeIf { it >= 0 } ?: (391 + own.indexOf(name))

    /** A font made here: its [bytes], and where its parts stand in them. */
    private class Made(
        val bytes: ByteArray, val top: IntRange, val strings: List<IntRange>, val globals: List<IntRange>, val charset: IntRange, val encoding: Int,
        val glyphs: List<IntRange>, val locals: List<IntRange>,
    )

    private fun ByteArray.part(range: IntRange) = copyOfRange(range.first, range.last + 1)

    /**
     * A font with the outlines [glyphs] (glyph 0 first), keyed by name ([names] of the glyphs from
     * 1 on) or by CID ([cids] of them). Its charset is in the form [form] (-1: none written, which
     * means the predefined ISOAdobe list), its [encoding] as given (none: StandardEncoding), with
     * the subroutines [globals] and [locals]. The first dictionary writes where things are in the
     * fewest bytes or ([wide]) in five, and starts with the entries [first]. A font keyed by CID
     * has one dictionary for all its glyphs, picked by a list in the form [select].
     */
    private fun font(
        glyphs: List<ByteArray>, names: List<String>? = null, cids: List<Int>? = null, form: Int = 0, encoding: ByteArray? = null,
        globals: List<ByteArray> = emptyList(), locals: List<ByteArray> = emptyList(), wide: Boolean = false, first: ByteArray = ByteArray(0), select: Int = 0,
        called: List<String> = listOf("Made"),
    ): Made {
        val own = if (cids != null) listOf("Adobe", "Identity") else names!!.filter { PostScriptNames.standardId(it) < 0 }.distinct()
        val ids = cids ?: names!!.map { sid(it, own) }
        val head = bytes(1, 0, 4, 2) + index(called.map { it.toByteArray() })
        val strings = index(own.map { it.toByteArray(Charsets.ISO_8859_1) })
        val shared = index(globals)
        val list = if (form < 0) ByteArray(0) else charset(form, ids)
        val codes = encoding ?: ByteArray(0)
        val pick = when {
            cids == null -> ByteArray(0)
            select == 0 -> ByteArray(1 + glyphs.size)
            else -> bytes(3, 0, 1, 0, 0, 0, glyphs.size shr 8, glyphs.size)
        }
        val outlines = index(glyphs)
        // The private dictionary: a default width of 500, and its subroutines right after it.
        val private = if (locals.isEmpty()) bytes(28, 1, 0xF4, 20) else bytes(28, 1, 0xF4, 20, 28, 0, 8, 19)
        val routines = if (locals.isEmpty()) ByteArray(0) else index(locals)
        // The first dictionary says where the parts are, and they are where its size puts them: tried until both agree.
        var top = ByteArray(0)
        repeat(8) {
            var at = head.size + index(listOf(top)).size
            val starts = listOf(strings, shared, list, codes, pick, outlines).map { part -> at.also { at += part.size } }
            val dictionariesAt = at
            val privateAt = at + (if (cids == null) 0 else 14)
            val dictionaries = if (cids == null) ByteArray(0) else index(listOf(number(private.size) + number(privateAt, true) + bytes(18)))
            val t = ByteArrayOutputStream()
            if (cids != null) t.write(number(391) + number(392) + number(0) + bytes(12, 30))
            t.write(first)
            if (form >= 0) t.write(number(starts[2], wide) + bytes(15))
            if (encoding != null) t.write(number(starts[3], wide) + bytes(16))
            if (cids != null) t.write(number(starts[4], wide) + bytes(12, 37) + number(dictionariesAt, wide) + bytes(12, 36))
            t.write(number(starts[5], wide) + bytes(17))
            if (cids == null) t.write(number(private.size) + number(privateAt, wide) + bytes(18))
            if (t.toByteArray().contentEquals(top)) {
                val all = head + index(listOf(top)) + strings + shared + list + codes + pick + outlines + dictionaries + private + routines
                return Made(
                    all, places(head.size, listOf(top))[0], places(starts[0], own.map { it.toByteArray(Charsets.ISO_8859_1) }), places(starts[1], globals),
                    starts[2] until starts[2] + list.size, starts[3], places(starts[5], glyphs), places(privateAt + private.size, locals),
                )
            }
            top = t.toByteArray()
        }
        throw IllegalStateException("The first dictionary's size doesn't settle")
    }

    // Operators of outlines.
    private val lineTo = bytes(5)
    private val moveTo = bytes(21)
    private val callLocal = bytes(10)
    private val callGlobal = bytes(29)
    private val giveBack = bytes(11)
    private val end = bytes(14)

    /** An outline of its own: one line, which only the glyph [n] draws. */
    private fun outline(n: Int) = number(n) + number(0) + moveTo + number(50) + number(n) + lineTo + end

    /** A piece of outline for a subroutine: one line, which only the subroutine [n] draws. */
    private fun piece(n: Int) = number(n) + number(n) + lineTo + giveBack

    /** The call of the subroutine [n] of a font with fewer than 1240 of them. */
    private fun call(n: Int, global: Boolean = false) = number(n - 107) + (if (global) callGlobal else callLocal)

    private fun emptied(program: ByteArray, range: IntRange, with: Int = 14) = range.all { program[it].toInt() == with }

    private fun cut(font: Made, needed: Set<Int>, blank: (Int) -> Boolean = { true }) = CffForgetting.blankGlyphs(font.bytes, needed, blank)

    /** The places where [after] isn't what [before] is. */
    private fun changed(before: ByteArray, after: ByteArray) = before.indices.filter { before[it] != after[it] }

    private fun has(program: ByteArray, text: String) = String(program, Charsets.ISO_8859_1).contains(text)

    // ---- Fonts keyed by name ----

    private val five = listOf("A", "B", "alpha.alt", "beta.alt", "C")
    private val six = listOf(end) + (1..5).map(::outline)

    @Test fun whatAFontSaysOfItsGlyphsIsRead() {
        val info = CffForgetting.read(font(six, names = five).bytes)!!
        assertFalse(info.cidKeyed)
        assertFalse(info.openType)
        assertEquals(listOf(".notdef") + five, info.names)
        assertEquals(listOf(0, 34, 35, 391, 392, 36), info.ids.toList())
        // No encoding of its own: StandardEncoding, by the glyphs' names.
        assertEquals(1, info.codes!!['A'.code])
        assertEquals(5, info.codes!!['C'.code])
        assertEquals(0, info.codes!!['D'.code])
        assertEquals(listOf(3), info.glyphsNamed("alpha.alt"))
        assertEquals(emptyList<Int>(), info.glyphsNamed("D"))
        // Without CIDs, the glyph numbers stand for them.
        assertEquals(listOf(4), info.glyphsWithCid(4))
        assertEquals(emptyList<Int>(), info.glyphsWithCid(6))
    }

    @Test fun blankedGlyphsBecomeEmptyWhereTheyStandAndLoseTheirNames() {
        val font = font(six, names = five)
        val result = cut(font, setOf(1, 4))!!
        val out = result.program
        assertEquals(font.bytes.size, out.size)
        assertTrue(result.idsHidden && result.codesHidden && result.subrsHidden)
        for (gid in listOf(0, 1, 4)) assertArrayEquals("glyph $gid stays", font.bytes.part(font.glyphs[gid]), out.part(font.glyphs[gid]))
        for (gid in listOf(2, 3, 5)) assertTrue("glyph $gid is empty", emptied(out, font.glyphs[gid]))
        // A standard name becomes the string that says nothing; a name of the font's own is written over.
        val info = CffForgetting.read(out)!!
        assertEquals(listOf(".notdef", "A", "001.000", "---------", "beta.alt", "001.000"), info.names)
        assertEquals(listOf(0, 34, 379, 391, 392, 379), info.ids.toList())
        assertFalse(has(out, "alpha.alt"))
        assertTrue(has(out, "beta.alt"))
        assertEquals(1, info.codes!!['A'.code])
        assertEquals(0, info.codes!!['B'.code])
        assertEquals(0, info.codes!!['C'.code])
        // Nothing else changed: the outlines, the charset and the one name.
        val allowed = listOf(font.glyphs[2], font.glyphs[3], font.glyphs[5], font.charset, font.strings[0])
        assertTrue(changed(font.bytes, out).all { at -> allowed.any { at in it } })
    }

    @Test fun aCharsetOfRunsIsWrittenAgainWhereItWasWhenItFits() {
        for (form in 1..2) {
            // Three runs before (A and B, the two names of its own, C) and three after.
            val font = font(six, names = five, form = form)
            val result = cut(font, setOf(1, 2, 3, 4))!!
            assertTrue(result.idsHidden)
            assertEquals("form $form", font.bytes.size, result.program.size)
            assertEquals(listOf(".notdef", "A", "B", "alpha.alt", "beta.alt", "001.000"), CffForgetting.read(result.program)!!.names)
            assertTrue(changed(font.bytes, result.program).all { it in font.glyphs[5] || it in font.charset })
        }
    }

    @Test fun aNameAGlyphThatStaysHasIsNotWrittenOver() {
        val font = font(listOf(end, outline(1), outline(2)), names = listOf("x.alt", "x.alt"))
        assertEquals(listOf(1, 2), CffForgetting.read(font.bytes)!!.glyphsNamed("x.alt"))
        val result = cut(font, setOf(1))!!
        assertEquals(listOf(".notdef", "x.alt", "001.000"), CffForgetting.read(result.program)!!.names)
        assertTrue(result.idsHidden)
    }

    @Test fun nothingToBlankGivesTheProgramItself() {
        val font = font(six, names = five)
        assertSame(font.bytes, cut(font, setOf(1, 2, 3, 4, 5))!!.program)
        assertSame(font.bytes, cut(font, emptySet()) { false }!!.program)
        // Glyph 0 stays whatever is asked.
        val result = cut(font, emptySet())!!
        assertArrayEquals(font.bytes.part(font.glyphs[0]), result.program.part(font.glyphs[0]))
        assertTrue((1..5).all { emptied(result.program, font.glyphs[it]) })
    }

    // ---- A charset that no longer fits where it was ----

    private val letters = listOf("A", "B", "C", "D", "E", "F")
    private val seven = listOf(end) + (1..6).map(::outline)
    private val withoutC = listOf(".notdef", "A", "B", "001.000", "D", "E", "F")

    @Test fun aCharsetOfRunsThatBlankedGlyphsBreakUpIsAddedAtTheEnd() {
        // One run of six names: four bytes. Without the third it is three runs.
        val font = font(seven, names = letters, form = 1, wide = true)
        assertEquals(4, font.charset.count())
        val result = cut(font, setOf(1, 2, 4, 5, 6))!!
        val out = result.program
        assertTrue(result.idsHidden)
        assertEquals(withoutC, CffForgetting.read(out)!!.names)
        val added = charset(1, listOf(34, 35, 379, 37, 38, 39))
        assertEquals(font.bytes.size + added.size, out.size)
        assertArrayEquals(added, out.copyOfRange(font.bytes.size, out.size))
        // The list where it was says nothing any more, and only the dictionary's number for it changed.
        assertTrue(emptied(out, font.charset, with = 0))
        val allowed = listOf(font.glyphs[3], font.charset, font.top)
        assertTrue(changed(font.bytes, out).all { at -> allowed.any { at in it } })
        assertTrue(changed(font.bytes, out).filter { it in font.top }.all { it in font.top.first + 1..font.top.first + 4 })
    }

    /** An outline long enough to put the end of the font past what a number of two bytes says in a dictionary. */
    private val long = number(1) + number(1) + moveTo + (1..400).fold(ByteArray(0)) { all, _ -> all + number(1) + number(1) + lineTo } + end

    @Test fun roomForTheCharsetsNewPlaceIsMadeInTheFirstDictionary() {
        // Its place is written in one byte and the end of the font needs three: the font's UniqueID makes room.
        val unique = number(70000, wide = true) + bytes(13)
        val font = font(seven.dropLast(1) + listOf(long), names = letters, form = 1, first = unique)
        assertTrue(font.charset.first < 108 && font.bytes.size > 1131)
        val result = cut(font, setOf(1, 2, 4, 5, 6))!!
        assertTrue(result.idsHidden)
        assertEquals(withoutC, CffForgetting.read(result.program)!!.names)
        assertEquals(font.bytes.size + 10, result.program.size)
        assertTrue(emptied(result.program, font.charset, with = 0))
        assertArrayEquals(long, result.program.part(font.glyphs[6]))
        // The dictionary is as long as it was, and everything after it where it was.
        assertTrue(changed(font.bytes, result.program).all { it in font.top || it in font.charset || it in font.glyphs[3] })
    }

    @Test fun withNoRoomTheNamesStayAndTheResultSaysSo() {
        val font = font(seven.dropLast(1) + listOf(long), names = letters, form = 1)
        val result = cut(font, setOf(1, 2, 4, 5, 6))!!
        assertFalse(result.idsHidden)
        assertEquals(font.bytes.size, result.program.size)
        assertEquals(listOf(".notdef") + letters, CffForgetting.read(result.program)!!.names)
        // The outline is gone all the same.
        assertTrue(emptied(result.program, font.glyphs[3]))
        assertTrue(changed(font.bytes, result.program).all { it in font.glyphs[3] })
    }

    @Test fun aPredefinedCharsetStays() {
        // No charset written: glyph 1 is space, 2 exclam, 3 quotedbl, for every such font.
        val font = font(listOf(end, outline(1), outline(2), outline(3)), names = listOf("space", "exclam", "quotedbl"), form = -1)
        assertEquals(listOf(".notdef", "space", "exclam", "quotedbl"), CffForgetting.read(font.bytes)!!.names)
        val result = cut(font, setOf(1, 3))!!
        assertTrue(emptied(result.program, font.glyphs[2]))
        assertTrue(changed(font.bytes, result.program).all { it in font.glyphs[2] })
        assertEquals("exclam", CffForgetting.read(result.program)!!.names[2])
    }

    // ---- Fonts keyed by CID ----

    @Test fun cidsThatCountUpAreClosedUpBehindTheGlyphsBefore() {
        for (form in 0..2) for (select in listOf(0, 3)) {
            val font = font(six, cids = listOf(10, 20, 21, 22, 40), form = form, select = select)
            val info = CffForgetting.read(font.bytes)!!
            assertTrue(info.cidKeyed)
            assertNull(info.codes)
            assertEquals(listOf(0, 10, 20, 21, 22, 40), info.ids.toList())
            assertEquals(List<String?>(6) { null }, info.names)
            assertEquals(listOf(2), info.glyphsWithCid(20))
            // Bare CFF data: a CID is never taken for a glyph number.
            assertEquals(emptyList<Int>(), info.glyphsWithCid(3))

            val result = cut(font, setOf(1, 3, 4))!!
            assertTrue(result.idsHidden)
            assertEquals("form $form", font.bytes.size, result.program.size)
            assertEquals(listOf(0, 10, 11, 21, 22, 23), CffForgetting.read(result.program)!!.ids.toList())
            assertTrue(emptied(result.program, font.glyphs[2]) && emptied(result.program, font.glyphs[5]))
            assertTrue(changed(font.bytes, result.program).all { it in font.glyphs[2] || it in font.glyphs[5] || it in font.charset })
        }
    }

    @Test fun cidsInNoOrderBecomeTheLowestOnesFree() {
        val font = font(listOf(end) + (1..4).map(::outline), cids = listOf(5, 3, 9, 7))
        val result = cut(font, setOf(1, 3))!!
        assertTrue(result.idsHidden)
        assertEquals(listOf(0, 5, 1, 9, 2), CffForgetting.read(result.program)!!.ids.toList())
        assertEquals(font.bytes.size, result.program.size)
    }

    // ---- The font's own encoding ----

    private val abc = listOf("A", "B", "C")
    private val four = listOf(end, outline(1), outline(2), outline(3))

    @Test fun aBlankedGlyphsCodeGoes() {
        val font = font(four, names = abc, encoding = bytes(0, 3, 65, 66, 67))
        assertEquals(2, CffForgetting.read(font.bytes)!!.codes!![66])
        val result = cut(font, setOf(1, 3))!!
        assertTrue(result.codesHidden)
        // The highest code no glyph that stays has.
        assertArrayEquals(bytes(0, 3, 65, 255, 67), result.program.copyOfRange(font.encoding, font.encoding + 5))
        val codes = CffForgetting.read(result.program)!!.codes!!
        assertEquals(listOf(1, 0, 3), listOf(codes[65], codes[66], codes[67]))
    }

    @Test fun aRunOfCodesMovesOnlyWhenAllItsGlyphsAreBlanked() {
        // Codes 65 and 66 for glyphs 1 and 2, code 80 for glyph 3.
        val font = font(four, names = abc, encoding = bytes(1, 2, 65, 1, 80, 0))
        assertEquals(3, CffForgetting.read(font.bytes)!!.codes!![80])
        val whole = cut(font, setOf(1, 2))!!
        assertTrue(whole.codesHidden)
        assertArrayEquals(bytes(1, 2, 65, 1, 255, 0), whole.program.copyOfRange(font.encoding, font.encoding + 6))
        assertEquals(0, CffForgetting.read(whole.program)!!.codes!![80])
        // Glyph 2 shares its run with glyph 1, which stays: the run can't be written in place.
        val mixed = cut(font, setOf(1, 3))!!
        assertFalse(mixed.codesHidden)
        assertArrayEquals(bytes(1, 2, 65, 1, 80, 0), mixed.program.copyOfRange(font.encoding, font.encoding + 6))
        assertTrue(emptied(mixed.program, font.glyphs[2]))
        assertTrue(mixed.idsHidden)
    }

    @Test fun anAddedCodeForABlankedGlyphsNameGoes() {
        // Codes for glyphs 1 and 2, then one more: code 99 for the glyph named C.
        val font = font(four, names = abc, encoding = bytes(0x80, 2, 65, 66, 1, 99, 0, 36))
        assertEquals(3, CffForgetting.read(font.bytes)!!.codes!![99])
        val result = cut(font, setOf(1, 2))!!
        assertTrue(result.codesHidden)
        assertArrayEquals(bytes(0x80, 2, 65, 66, 1, 255, 0, 0), result.program.copyOfRange(font.encoding, font.encoding + 8))
        assertEquals(0, CffForgetting.read(result.program)!!.codes!![99])
    }

    // ---- Subroutines ----

    // Glyph 1 sets hints, then a hint mask whose one byte is the number of the operator that ends a glyph, then calls the local subroutine 0.
    private val hinted = number(10) + number(20) + bytes(18) + number(30) + number(40) + bytes(19, 14) + number(1) + number(1) + moveTo + call(0) + end
    private val routines = listOf(
        end,
        hinted,
        // Glyph 2 calls the local subroutine 1 and the global one 0.
        number(1) + number(1) + moveTo + call(1) + call(0, global = true) + end,
        // Glyph 3 calls the local subroutine 2, which calls the global one 1.
        number(2) + number(2) + moveTo + call(2) + end,
    )
    private val locals = listOf(piece(5), piece(7), call(1, global = true) + giveBack)
    private val globals = listOf(piece(9), piece(3))

    @Test fun subroutinesOnlyBlankedGlyphsCallAreEmptied() {
        val font = font(routines, names = abc, locals = locals, globals = globals)
        val result = cut(font, setOf(1, 3))!!
        val out = result.program
        assertTrue(result.subrsHidden)
        assertEquals(font.bytes.size, out.size)
        assertTrue(emptied(out, font.glyphs[2]))
        assertTrue(emptied(out, font.locals[1], with = 11))
        assertTrue(emptied(out, font.globals[0], with = 11))
        for (range in listOf(font.locals[0], font.locals[2], font.globals[1], font.glyphs[1], font.glyphs[3])) assertArrayEquals(font.bytes.part(range), out.part(range))
    }

    @Test fun aGlyphThatCantBeReadKeepsEverySubroutine() {
        // Glyph 4 has an operator the format doesn't know.
        val font = font(routines + listOf(number(1) + bytes(9) + end), names = abc + "D", locals = locals, globals = globals)
        // Left in the font unasked: no telling what it calls.
        val result = cut(font, setOf(1, 3)) { it == 2 }!!
        assertFalse(result.subrsHidden)
        assertTrue(emptied(result.program, font.glyphs[2]))
        assertTrue(changed(font.bytes, result.program).all { it in font.glyphs[2] || it in font.charset })
        // Blanked with the rest, it is in nobody's way.
        assertTrue(cut(font, setOf(1, 3))!!.subrsHidden)
        // Needed: the font isn't understood.
        assertNull(cut(font, setOf(4)))
    }

    // ---- Glyphs put together from others ----

    @Test fun thePartsOfAnAccentedLetterStayWithIt() {
        // Glyph 3 is glyph A (code 65 of StandardEncoding) with glyph acute (194).
        val joined = number(0) + number(0) + number(65) + number(194) + end
        val font = font(listOf(end, outline(1), outline(2), joined, outline(4)), names = listOf("A", "acute", "Aacute", "B"))
        val kept = cut(font, setOf(3))!!.program
        for (gid in 0..3) assertArrayEquals(font.bytes.part(font.glyphs[gid]), kept.part(font.glyphs[gid]))
        assertTrue(emptied(kept, font.glyphs[4]))
        assertEquals(listOf(".notdef", "A", "acute", "Aacute", "001.000"), CffForgetting.read(kept)!!.names)
        // Not needed, the letter goes, and its parts with it.
        val gone = cut(font, setOf(4))!!.program
        assertTrue((1..3).all { emptied(gone, font.glyphs[it]) })
        // A font keyed by CID has no names to find the parts by.
        assertNull(cut(font(listOf(end, outline(1), joined), cids = listOf(1, 2)), setOf(2)))
    }

    // ---- In an OpenType font file ----

    private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
    private fun u32(b: ByteArray, at: Int) = (u16(b, at).toLong() shl 16) or u16(b, at + 2).toLong()

    private fun put32(b: ByteArray, at: Int, value: Long) {
        for (i in 0 until 4) b[at + i] = (value shr (24 - 8 * i)).toByte()
    }

    private fun sum(b: ByteArray, from: Int, length: Int): Long {
        var sum = 0L
        for (i in 0 until length) sum += (b[from + i].toLong() and 0xFF) shl (24 - 8 * (i % 4))
        return sum and 0xFFFFFFFFL
    }

    /** An OpenType font file of the [tables], one after the other in the order of their tags, with [gap] bytes of nothing after the first. */
    private fun file(tables: Map<String, ByteArray>, gap: Int = 0): ByteArray {
        val tags = tables.keys.sorted()
        var at = 12 + 16 * tags.size
        val starts = tags.map { tag -> at.also { at += ((tables.getValue(tag).size + 3) and 3.inv()) + (if (tag == tags[0]) gap else 0) } }
        val out = ByteArray(at)
        "OTTO".toByteArray().copyInto(out)
        out[5] = tags.size.toByte()
        tags.forEachIndexed { i, tag ->
            val data = tables.getValue(tag)
            data.copyInto(out, starts[i])
            tag.toByteArray().copyInto(out, 12 + 16 * i)
            put32(out, 12 + 16 * i + 4, sum(out, starts[i], data.size))
            put32(out, 12 + 16 * i + 8, starts[i].toLong())
            put32(out, 12 + 16 * i + 12, data.size.toLong())
        }
        put32(out, starts[tags.indexOf("head")] + 8, (0xB1B0AFBAL - sum(out, 0, out.size)) and 0xFFFFFFFFL)
        return out
    }

    /** The tables of the font file [b], after seeing that each has the checksum the file gives it and the whole file the one it should have. */
    private fun tables(b: ByteArray): Map<String, ByteArray> {
        assertEquals("the file's checksum", 0xB1B0AFBAL, sum(b, 0, b.size))
        return (0 until u16(b, 4)).associate { i ->
            val at = 12 + 16 * i
            val tag = String(b, at, 4, Charsets.ISO_8859_1)
            val start = u32(b, at + 8).toInt()
            val data = b.copyOfRange(start, start + u32(b, at + 12).toInt())
            // The head table is summed with its adjustment as zero.
            val summed = if (tag == "head") data.copyOf().also { put32(it, 8, 0) } else data
            assertEquals("the checksum of $tag", u32(b, at + 4), sum(summed, 0, summed.size))
            tag to data
        }
    }

    /** A cmap table with one subtable, of a byte for each code: A, B and C to the glyphs 1, 2 and 3. */
    private val characters = bytes(0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 0, 12, 0, 0, 1, 6, 0, 0) + ByteArray(256).also { it[65] = 1; it[66] = 2; it[67] = 3 }

    /** A width (500 and its number) and a side bearing (10 and its number) for each of four glyphs. */
    private val widths = (0 until 4).fold(ByteArray(0)) { all, gid -> all + bytes(1, 0xF4 + gid, 0, 10 + gid) }

    private fun wrapped(cff: ByteArray, post: ByteArray, glyphs: Int = 4, gap: Int = 0) = file(
        mapOf(
            "CFF " to cff, "cmap" to characters, "head" to ByteArray(54).also { it[1] = 1 }, "hhea" to ByteArray(36).also { it[35] = 4 },
            "hmtx" to widths, "maxp" to bytes(0, 0, 0x50, 0, 0, glyphs), "post" to post,
        ),
        gap,
    )

    private val noNames = ByteArray(32).also { it[1] = 3; it[9] = 7 }
    private val someNames = ByteArray(40).also { it[1] = 2; it[9] = 7; it[35] = 9 }

    @Test fun inAFontFileTheOtherTablesForgetTheGlyphToo() {
        val font = font(four, names = abc)
        val bare = cut(font, setOf(1))!!.program
        val file = wrapped(font.bytes, noNames)
        val before = tables(file)
        assertTrue(CffForgetting.read(file)!!.openType)
        assertEquals(listOf(".notdef") + abc, CffForgetting.read(file)!!.names)

        // No table changes its size: the file is as long as it was, with everything where it was.
        val same = CffForgetting.blankGlyphs(file, setOf(1)) { true }!!.program
        assertEquals(file.size, same.size)
        // A table of another size (post, cut to the form without names): the file is written again.
        val moved = CffForgetting.blankGlyphs(wrapped(font.bytes, someNames), setOf(1)) { true }!!.program
        for (out in listOf(same, moved)) {
            val after = tables(out)
            assertEquals(before.keys, after.keys)
            assertArrayEquals(bare, after.getValue("CFF "))
            // A's code stays, B's and C's go.
            val cmap = after.getValue("cmap")
            assertEquals(listOf(1, 0, 0), listOf(cmap[18 + 65].toInt(), cmap[18 + 66].toInt(), cmap[18 + 67].toInt()))
            assertArrayEquals(bytes(1, 0xF4, 0, 10, 1, 0xF5, 0, 11, 0, 0, 0, 0, 0, 0, 0, 0), after.getValue("hmtx"))
            assertArrayEquals(noNames, after.getValue("post"))
            for (tag in listOf("hhea", "maxp")) assertArrayEquals(before.getValue(tag), after.getValue(tag))
        }
    }

    @Test fun aFontFileThatIsntLaidOutPlainlyIsLeftAloneWhenATableWouldMove() {
        val font = font(four, names = abc)
        // Eight bytes of nothing between two tables: whatever reads past a table's end must find what it found.
        assertNull(CffForgetting.blankGlyphs(wrapped(font.bytes, someNames, gap = 8), setOf(1)) { true })
        assertNotNull(CffForgetting.blankGlyphs(wrapped(font.bytes, noNames, gap = 8), setOf(1)) { true })
        // The file counts another number of glyphs than its outlines.
        assertNull(CffForgetting.blankGlyphs(wrapped(font.bytes, noNames, glyphs = 5), setOf(1)) { true })
        // No outlines in it at all.
        assertNull(CffForgetting.blankGlyphs(file(mapOf("head" to ByteArray(54), "maxp" to bytes(0, 0, 0x50, 0, 0, 4))), setOf(1)) { true })
    }

    @Test fun inAFontFileACidMayBeTakenForAGlyphNumber() {
        val font = font(listOf(end, outline(1), outline(2)), cids = listOf(10, 2))
        assertEquals(listOf(2), CffForgetting.read(font.bytes)!!.glyphsWithCid(2))
        assertEquals(emptyList<Int>(), CffForgetting.read(font.bytes)!!.glyphsWithCid(1))
        val info = CffForgetting.read(wrapped(font.bytes, noNames, glyphs = 3))!!
        assertTrue(info.cidKeyed && info.openType)
        assertEquals(listOf(1), info.glyphsWithCid(10))
        assertEquals(listOf(2), info.glyphsWithCid(2))
        assertEquals(listOf(1), info.glyphsWithCid(1))
        assertEquals(emptyList<Int>(), info.glyphsWithCid(3))
    }

    // ---- What isn't understood ----

    @Test fun programsThatArentFullyUnderstoodAreLeftAlone() {
        val font = font(six, names = five)
        fun gives(program: ByteArray, needed: Set<Int> = setOf(1)) = CffForgetting.blankGlyphs(program, needed) { true }
        assertNotNull(gives(font.bytes))
        assertNull("The format of variable fonts", gives(font.bytes.copyOf().also { it[0] = 2 }))
        assertNull("The format of variable fonts", CffForgetting.read(font.bytes.copyOf().also { it[0] = 2 }))
        assertNull("Two fonts in one", gives(font(six, names = five, called = listOf("One", "Two")).bytes))
        assertNull("Outlines in the older form", gives(font(six, names = five, first = number(1) + bytes(12, 6)).bytes))
        assertNull("A glyph to keep the font hasn't", gives(font.bytes, setOf(6)))
        assertNull("A glyph to keep that calls a subroutine the font hasn't", gives(font(listOf(end, call(3) + end), names = listOf("A"), locals = listOf(piece(1))).bytes))
        assertNull("A glyph to keep that ends within a number", gives(font(listOf(end, number(1) + number(1) + moveTo + bytes(28, 0)), names = listOf("A")).bytes))
        assertNull("A name the font hasn't", gives(font.bytes.copyOf().also { it[font.charset.first + 1] = 0xFF.toByte() }))
        assertNull("Nothing", gives(ByteArray(0)))
        assertNull("Nothing", CffForgetting.read(ByteArray(3)))
    }

    @Test fun damagedProgramsGiveNullOrAProgramThatReads() {
        val fonts = listOf(
            font(six, names = five, form = 1).bytes,
            font(routines, names = abc, locals = locals, globals = globals, encoding = bytes(0x80, 2, 65, 66, 1, 99, 0, 36)).bytes,
            font(six, cids = listOf(10, 20, 21, 22, 40), form = 2, select = 3).bytes,
            wrapped(font(four, names = abc).bytes, someNames),
        )
        val random = Random(11)
        for (font in fonts) {
            fun tried(program: ByteArray) {
                CffForgetting.read(program)
                val needed = (0 until 6).filter { random.nextInt(3) == 0 }
                val result = CffForgetting.blankGlyphs(program, needed) { random.nextBoolean() } ?: return
                assertNotNull(CffForgetting.read(result.program))
            }
            // Cut short at every byte.
            for (size in 0 until font.size) tried(font.copyOf(size))
            // A few bytes of noise.
            repeat(1500) { tried(font.copyOf().also { b -> repeat(1 + random.nextInt(4)) { b[random.nextInt(b.size)] = random.nextInt(256).toByte() } }) }
        }
    }
}
