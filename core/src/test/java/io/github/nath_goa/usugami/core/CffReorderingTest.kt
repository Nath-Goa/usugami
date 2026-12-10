package io.github.nath_goa.usugami.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class CffReorderingTest {
    // ---- Writing a font in cairo's layout: every byte of it is made here, so each test knows where everything stands ----

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun number(value: Int, wide: Boolean = false): ByteArray = when {
        wide -> bytes(29, value shr 24, value shr 16, value shr 8, value)
        value in -107..107 -> bytes(value + 139)
        value in 108..1131 -> bytes(((value - 108) shr 8) + 247, value - 108)
        value in -1131..-108 -> bytes(((-value - 108) shr 8) + 251, -value - 108)
        else -> bytes(28, value shr 8, value)
    }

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

    private val lineTo = bytes(5)
    private val moveTo = bytes(21)
    private val end = bytes(14)
    private val giveBack = bytes(11)

    /** An outline of its own: one line, which only the glyph [n] draws. */
    private fun outline(n: Int) = number(n) + number(0) + moveTo + number(50) + number(n) + lineTo + end

    /** A piece of outline for a subroutine: one line, which only the subroutine [n] draws. */
    private fun piece(n: Int) = number(n) + number(n) + lineTo + giveBack

    /** The call of the subroutine [n] of a list with fewer than 1240 of them. */
    private fun call(n: Int, global: Boolean = false) = number(n - 107) + bytes(if (global) 29 else 10)

    /**
     * A font as cairo writes one: header, name, first dictionary, strings, global subroutines, [names]
     * keyed (its own encoding with [codes], format 0) or ([cid]) keyed by CID (charset in one run, one
     * font dictionary, one run of glyphs), outlines, private dictionary and its local subroutines
     * right after it. [gap] bytes of 0xAA lie between the parts, the places are written in the
     * fewest bytes ([wide]: five), [extra] is an entry added to the first dictionary.
     */
    private fun font(
        glyphs: List<ByteArray>, names: List<String>? = null, codes: List<Int>? = null, cid: Boolean = false,
        globals: List<ByteArray> = emptyList(), locals: List<ByteArray> = emptyList(), gap: Int = 0, wide: Boolean = false,
        extra: ByteArray = ByteArray(0), header: Int = 4, cidCount: Int? = glyphs.size, glyphCids: List<Int>? = null, fontCount: Int = 1,
        named: List<String> = listOf("1.0", "Notice"), tag: String? = null, forceOwn: Boolean = false, namesFirst: Boolean = false,
    ): ByteArray {
        val dictionary = (if (cid) listOf("Adobe", "Identity") else emptyList()) + named
        val glyphNames = (names ?: emptyList()).filter { forceOwn || PostScriptNames.standardId(it) < 0 }.distinct()
        val own = if (namesFirst) glyphNames + dictionary else dictionary + glyphNames
        val sidOf = { text: String -> (if (forceOwn) -1 else PostScriptNames.standardId(text)).takeIf { it >= 0 } ?: (391 + own.indexOf(text)) }
        val ids = if (cid) glyphCids ?: (1 until glyphs.size).toList() else names!!.map(sidOf)
        val pad = ByteArray(gap) { 0xAA.toByte() }
        val head = bytes(1, 0, header, 3) + ByteArray(header - 4) { 0xBB.toByte() }
        val name = index(listOf((tag?.let { "$it+" } ?: "").plus("Test-Font").toByteArray()))
        val strings = index(own.map { it.toByteArray(Charsets.ISO_8859_1) })
        val shared = index(globals)
        val list = ByteArrayOutputStream().apply {
            write(if (cid && glyphCids == null) 2 else 0)
            if (cid && glyphCids == null) {
                // One run.
                write(bytes(ids.first() shr 8, ids.first(), (ids.size - 1) shr 8, ids.size - 1))
            } else {
                for (id in ids) write(bytes(id shr 8, id))
            }
        }.toByteArray()
        val encoding = if (cid) ByteArray(0) else bytes(0, codes!!.size) + ByteArray(codes.size) { codes[it].toByte() }
        val pick = if (cid) bytes(3, 0, 1, 0, 0, 0, glyphs.size shr 8, glyphs.size) else ByteArray(0)
        val outlines = index(glyphs)
        // The private dictionary: a default width of 500 and, right after it, its subroutines.
        val first = number(500) + bytes(20)
        val private = if (locals.isEmpty()) first else first + bytes(28, 0, first.size + 4, 19)
        val routines = if (locals.isEmpty()) ByteArray(0) else index(locals)
        var top = ByteArray(0)
        repeat(8) {
            var at = head.size + name.size + index(listOf(top)).size
            fun place(part: ByteArray, padded: Boolean = true): Int {
                if (padded) at += gap
                return at.also { at += part.size }
            }
            // The first four lists follow one another; the padding comes after them.
            place(strings, padded = false)
            place(shared, padded = false)
            val listAt = place(list)
            val codesAt = place(encoding)
            val pickAt = place(pick)
            val outlinesAt = place(outlines)
            val dictionariesAt = at + gap
            val fontDictionary = { privateAt: Int -> number(private.size, wide) + number(privateAt, true) + bytes(18) }
            val sizeOfFonts = if (cid) index(List(fontCount) { fontDictionary(0) }).size else 0
            val privateAt = dictionariesAt + (if (cid) sizeOfFonts + gap else 0)
            val dictionaries = if (cid) index(List(fontCount) { fontDictionary(privateAt) }) else ByteArray(0)
            val t = ByteArrayOutputStream()
            if (cid) t.write(number(391 + own.indexOf("Adobe")) + number(391 + own.indexOf("Identity")) + number(0) + bytes(12, 30))
            t.write(number(391 + own.indexOf(named[0])) + bytes(0))
            t.write(number(391 + own.indexOf(named[1])) + bytes(1))
            t.write(number(-100) + number(-200) + number(1000) + number(900) + bytes(5))
            t.write(bytes(30, 0x0a, 0x00, 0x1f) + number(0) + number(0) + bytes(30, 0x0a, 0x00, 0x1f) + number(0) + number(0) + bytes(12, 7))
            t.write(extra)
            if (cid && cidCount != null) t.write(number(cidCount, true) + bytes(12, 34))
            t.write(number(listAt, wide) + bytes(15))
            if (!cid) t.write(number(codesAt, wide) + bytes(16))
            if (cid) t.write(number(pickAt, wide) + bytes(12, 37) + number(dictionariesAt, wide) + bytes(12, 36))
            t.write(number(outlinesAt, wide) + bytes(17))
            if (!cid) t.write(number(private.size) + number(privateAt, wide) + bytes(18))
            if (t.toByteArray().contentEquals(top)) {
                val all = ByteArrayOutputStream()
                for (part in listOf(head, name, index(listOf(top)), strings, shared, pad, list, pad, encoding, pad, pick, pad, outlines, pad)) all.write(part)
                if (cid) {
                    all.write(dictionaries)
                    all.write(pad)
                }
                all.write(private)
                all.write(routines)
                return all.toByteArray()
            }
            top = t.toByteArray()
        }
        throw IllegalStateException("The first dictionary's size doesn't settle")
    }

    private fun readFont(program: ByteArray, tag: String? = null) = CffReordering.read(program, tag)

    // ---- A font keyed by name: the codes stay, the glyphs come in the order of their codes ----

    private val seven = listOf(end) + (1..6).map(::outline)

    /** The same glyphs [live] (code → glyph's name), as written by a font that first used its glyphs in [order] with other glyphs that went. */
    private fun named(order: List<Pair<String, Int>>, dead: Int = 0, globals: List<ByteArray> = emptyList(), locals: List<ByteArray> = emptyList(), gap: Int = 0, wide: Boolean = false): ByteArray {
        val all = order + (1..dead).map { "gone$it" to 150 + it }
        val glyphs = listOf(end) + all.map { (name, _) -> outline(name.hashCode() and 0xFF) }
        return font(glyphs, names = all.map { it.first }, codes = all.map { it.second }, globals = globals, locals = locals, gap = gap, wide = wide)
    }

    private fun planOf(program: ByteArray, live: Map<Int, Int>): Pair<CffReordering.Source, CffReordering.Plan>? {
        val source = readFont(program) ?: return null
        return source to (CffReordering.planNamed(source, live) ?: return null)
    }

    /** Where the glyph named [name] stands in [program]. */
    private fun glyphOf(program: ByteArray, name: String) = readFont(program)!!.glyphsNamed(name).single()

    @Test fun aFontNamedByItsGlyphsComesOutTheSameWhateverOrderAndGlyphsTheDocumentHadBefore() {
        val letters = listOf("B" to 66, "A" to 65, "alpha.alt" to 200, "D" to 68, "C" to 67, "beta.alt" to 201)
        val one = named(letters)
        // The first use came in another order, with glyphs that only a page that went showed, the program's places other bytes.
        val other = named(listOf("D" to 68, "gone-first" to 99, "beta.alt" to 201, "C" to 67, "B" to 66, "alpha.alt" to 200, "A" to 65), dead = 3, gap = 5, wide = true)
        val liveOne = mapOf(65 to glyphOf(one, "A"), 67 to glyphOf(one, "C"), 200 to glyphOf(one, "alpha.alt"), 201 to glyphOf(one, "beta.alt"))
        val liveOther = mapOf(65 to glyphOf(other, "A"), 67 to glyphOf(other, "C"), 200 to glyphOf(other, "alpha.alt"), 201 to glyphOf(other, "beta.alt"))
        val (sourceOne, planOne) = planOf(one, liveOne)!!
        val (sourceOther, planOther) = planOf(other, liveOther)!!
        val writtenOne = CffReordering.write(sourceOne, planOne)!!
        val writtenOther = CffReordering.write(sourceOther, planOther)!!
        assertArrayEquals(writtenOne, writtenOther)
        assertTrue(CffReordering.holds(sourceOne, planOne, writtenOne))
        assertTrue(CffReordering.holds(sourceOther, planOther, writtenOther))
        // Glyph 0, then the glyphs in the order of their codes, with the codes they had.
        val info = CffForgetting.read(writtenOne)!!
        assertEquals(listOf(".notdef", "A", "C", "alpha.alt", "beta.alt"), info.names)
        assertEquals(1, info.codes!![65])
        assertEquals(2, info.codes!![67])
        assertEquals(3, info.codes!![200])
        assertEquals(4, info.codes!![201])
        // No other code, and none of the glyphs that went.
        assertEquals(4, info.codes!!.count { it != 0 })
        assertEquals(writtenOne.size, writtenOther.size)
    }

    @Test fun nothingOfTheOldProgramsPlacesOrPaddingIsLeft() {
        val one = named(listOf("B" to 66, "A" to 65), dead = 2, gap = 16)
        val (source, plan) = planOf(one, mapOf(65 to glyphOf(one, "A")))!!
        val out = CffReordering.write(source, plan)!!
        assertEquals(-1, String(out, Charsets.ISO_8859_1).indexOf("ªªª"))
        assertEquals(-1, String(out, Charsets.ISO_8859_1).indexOf("gone"))
        // The places of the parts are five bytes each in the first dictionary, whatever size they were.
        val tight = named(listOf("B" to 66, "A" to 65), dead = 2)
        val (s2, p2) = planOf(tight, mapOf(65 to glyphOf(tight, "A")))!!
        assertArrayEquals(out, CffReordering.write(s2, p2)!!)
        // A second time over the result changes nothing.
        val again = readFont(out)!!
        val live = mapOf(65 to again.glyphsNamed("A").single())
        val second = CffReordering.planNamed(again, live)!!
        assertArrayEquals(out, CffReordering.write(again, second)!!)
    }

    @Test fun aSubroutineOnlyAGlyphThatWentCalledIsOneByteInTheNewProgramAndOneAGlyphThatStaysCallsIsKept() {
        val globals = (0 until 4).map { piece(10 + it) }
        val locals = (0 until 6).map { piece(20 + it) }
        // Glyph A calls local 3 and global 2 (which calls local 1); glyph B, which goes, calls local 4 and global 0.
        val inA = number(1) + number(2) + moveTo + call(3) + call(2, global = true) + end
        val globalCallingLocal = number(1) + number(1) + lineTo + call(1) + giveBack
        val globalsWith = globals.toMutableList().also { it[2] = globalCallingLocal }
        val inB = number(1) + number(2) + moveTo + call(4) + call(0, global = true) + end
        val font = font(listOf(end, inA, inB), names = listOf("A", "B"), codes = listOf(65, 66), globals = globalsWith, locals = locals)
        val source = readFont(font)!!
        val plan = CffReordering.planNamed(source, mapOf(65 to 1))!!
        val out = CffReordering.write(source, plan)!!
        assertTrue(CffReordering.holds(source, plan, out))
        val made = CffForgetting.parse(out)!!
        for ((i, used) in listOf(false, false, true, false).withIndex()) {
            val routine = made.global.index
            val bytesOf = out.copyOfRange(routine.starts[i], routine.starts[i + 1])
            assertArrayEquals("global $i", if (used) globalCallingLocal else bytes(11), bytesOf)
        }
        for ((i, used) in listOf(false, true, false, true, false, false).withIndex()) {
            val routine = made.locals[0]!!.index
            assertArrayEquals("local $i", if (used) locals[i] else bytes(11), out.copyOfRange(routine.starts[i], routine.starts[i + 1]))
        }
        // The counts stay: numbers that call a routine depend on them.
        assertEquals(4, made.global.index.count)
        assertEquals(6, made.locals[0]!!.index.count)
        // The private dictionary is as it was, with the subroutines right after it.
        val before = CffReordering.read(font)!!
        assertEquals(before.privateSize, readFont(out)!!.privateSize)
    }

    @Test fun anyByteOfTheResultThatDoesntSayWhatWasPlannedIsFoundOnReadingBack() {
        val one = named(listOf("B" to 66, "A" to 65, "alpha.alt" to 200), locals = listOf(piece(1), piece(2)))
        val (source, plan) = planOf(one, mapOf(65 to glyphOf(one, "A"), 200 to glyphOf(one, "alpha.alt")))!!
        val out = CffReordering.write(source, plan)!!
        assertTrue(CffReordering.holds(source, plan, out))
        // A change of any byte that is part of an outline, a name, a code or the private dictionary doesn't hold.
        val made = readFont(out)!!
        val touched = listOf(
            made.font.glyphs.starts[1] + 2, made.font.glyphs.starts[2], made.font.encoding!!.at + 2, made.font.charsetAt + 2,
            made.privateAt, made.font.strings.starts[made.prefix] + 1,
        )
        for (at in touched) {
            val bad = out.copyOf().also { it[at] = (it[at] + 1).toByte() }
            assertFalse("byte $at", CffReordering.holds(source, plan, bad))
        }
        // Bytes after the end are no part.
        assertFalse(CffReordering.holds(source, plan, out + bytes(0)))
        // Other glyphs in another order are not the plan.
        val other = CffReordering.Plan(intArrayOf(0, plan.order[2], plan.order[1]), null, intArrayOf(0, 200, 65), plan.usedGlobal, plan.usedLocal)
        assertFalse(CffReordering.holds(source, other, out))
    }

    // ---- What is left as it is ----

    private fun refuses(program: ByteArray, live: Map<Int, Int>, tag: String? = null): Boolean {
        val source = readFont(program, tag) ?: return true
        return CffReordering.planNamed(source, live) == null
    }

    private val basic = named(listOf("B" to 66, "A" to 65, "alpha.alt" to 200))

    @Test fun aFontIsOnlyReadWhereItIsUnderstoodBeyondDoubt() {
        assertNotNull(readFont(basic))
        // A header longer than its four bytes has room for anything.
        assertNull(readFont(font(seven, names = listOf("A", "B", "C", "D", "E", "F"), codes = listOf(65, 66, 67, 68, 69, 70), header = 6)))
        // An entry in the first dictionary this doesn't know (OtherBlues, which belongs to the private dictionary).
        assertNull(readFont(font(seven, names = listOf("A", "B", "C", "D", "E", "F"), codes = listOf(65, 66, 67, 68, 69, 70), extra = number(1) + bytes(7))))
        // A font that is a made-up bold of another has the box of its glyphs in the first dictionary only if written so; here a synthetic base.
        assertNull(readFont(font(seven, names = listOf("A", "B", "C", "D", "E", "F"), codes = listOf(65, 66, 67, 68, 69, 70), extra = number(0) + bytes(12, 20))))
        // The tag of the subset in the program's name.
        assertNull(readFont(font(seven, names = listOf("A", "B", "C", "D", "E", "F"), codes = listOf(65, 66, 67, 68, 69, 70), tag = "ABCDEF"), "ABCDEF"))
        assertNotNull(readFont(font(seven, names = listOf("A", "B", "C", "D", "E", "F"), codes = listOf(65, 66, 67, 68, 69, 70), tag = "ABCDEF"), "GHIJKL"))
        // An OpenType file is not read.
        assertNull(readFont("OTTO".toByteArray() + basic))
        assertNull(readFont(bytes(1, 0, 4)))
    }

    @Test fun aFontNamedByItsGlyphsIsLeftWhereTheCodesDontLeadToTheGlyphsTheWayTheEncodingDoes() {
        val program = named(listOf("B" to 66, "A" to 65, "alpha.alt" to 200))
        val a = glyphOf(program, "A")
        val b = glyphOf(program, "B")
        val alpha = glyphOf(program, "alpha.alt")
        assertFalse(refuses(program, mapOf(65 to a, 66 to b, 200 to alpha)))
        // A code the encoding gives another glyph, or none.
        assertTrue(refuses(program, mapOf(65 to b)))
        assertTrue(refuses(program, mapOf(67 to a)))
        // Two codes for one glyph; a glyph that isn't there, glyph 0.
        assertTrue(refuses(program, mapOf(65 to a, 66 to a)))
        assertTrue(refuses(program, mapOf(65 to 9)))
        assertTrue(refuses(program, mapOf(65 to 0)))
        // A code past a byte.
        assertTrue(refuses(program, mapOf(300 to a)))
    }

    @Test fun aGlyphsNameDecidesWhetherItsOrderIsOnlyThatOfItsCode() {
        // Two glyphs by one name: viewers differ in which they take.
        val twice = font(seven.take(3), names = listOf("A", "A"), codes = listOf(65, 66))
        assertTrue(refuses(twice, mapOf(65 to 1)))
        // A name of the font's own that is a standard string (FreeType finds a glyph by its number, PDFBox by its text).
        assertFalse(refuses(font(seven.take(2), names = listOf("A"), codes = listOf(65)), mapOf(65 to 1)))
        val ownA = font(seven.take(2), names = listOf("A"), codes = listOf(65), forceOwn = true)
        assertEquals("A", readFont(ownA)!!.nameOf(1))
        assertTrue(refuses(ownA, mapOf(65 to 1)))
        // A glyph that takes the name a dictionary has, as its own string, is the dictionary's string: it stays.
        assertFalse(refuses(font(seven.take(2), names = listOf("1.0"), codes = listOf(65)), mapOf(65 to 1)))
        // .notdef.
        assertTrue(refuses(font(seven.take(2), names = listOf(".notdef"), codes = listOf(65)), mapOf(65 to 1)))
    }

    @Test fun namesThatAreOnlyTheOldOrderLeaveTheFontAsItIs() {
        val program = { names: List<String> -> font(seven.take(names.size + 1), names = names, codes = names.indices.map { 65 + it }) }
        val live = { count: Int -> (0 until count).associate { 65 + it to it + 1 } }
        // g1, g3, g4 in the order the glyphs are: the numbers say how the glyphs stood.
        assertTrue(refuses(program(listOf("g1", "g3", "g4")), live(3)))
        // The numbers don't rise, or the prefix differs, or one lies past the glyphs there are, or one has no digits.
        assertFalse(refuses(program(listOf("g4", "g3", "g1")), live(3)))
        assertFalse(refuses(program(listOf("g1", "h3", "g4")), live(3)))
        assertFalse(refuses(program(listOf("g1", "g3", "g400")), live(3)))
        assertFalse(refuses(program(listOf("g1", "g3", "gx")), live(3)))
    }

    @Test fun aGlyphThatIsNotUnderstoodPutTogetherFromOthersOrTooLongToRunLeavesTheFontAsItIs() {
        val program = { glyph: ByteArray -> font(listOf(end, glyph), names = listOf("A"), codes = listOf(65)) }
        assertFalse(refuses(program(outline(1)), mapOf(65 to 1)))
        // An operator nobody knows.
        assertTrue(refuses(program(number(1) + bytes(2) + end), mapOf(65 to 1)))
        // endchar with the four numbers of an accented letter: put together from two others.
        assertTrue(refuses(program(number(10) + number(20) + number(65) + number(194) + end), mapOf(65 to 1)))
        // A call of a subroutine there is none of.
        assertTrue(refuses(program(number(1) + number(2) + moveTo + call(3) + end), mapOf(65 to 1)))
        // A glyph 0 that isn't understood.
        assertTrue(refuses(font(listOf(bytes(2), outline(1)), names = listOf("A"), codes = listOf(65)), mapOf(65 to 1)))
        // Subroutines that call the next four times, twelve deep: more steps than any real glyph takes.
        val deep = (0 until 12).map { i -> if (i == 11) piece(1) else (1..4).map { number(i + 1 - 107) + bytes(10) }.reduce { a, b -> a + b } + giveBack }
        val glyph = number(1) + number(2) + moveTo + call(0) + end
        val explosion = font(listOf(end, glyph), names = listOf("A"), codes = listOf(65), locals = deep)
        assertTrue(refuses(explosion, mapOf(65 to 1)))
    }

    @Test fun theStringsTheDictionariesNameMustComeFirst() {
        val program = font(seven.take(3), names = listOf("alpha.alt", "beta.alt"), codes = listOf(65, 66))
        assertEquals(2, readFont(program)!!.prefix)
        // The names of two glyphs before the strings a dictionary names: dropping them would move those.
        assertNull(readFont(font(seven.take(3), names = listOf("alpha.alt", "beta.alt"), codes = listOf(65, 66), namesFirst = true)))
    }

    @Test fun checksBetweenGlyphsAreCalledAndStopTheRun() {
        val source = readFont(basic)!!
        val live = mapOf(65 to glyphOf(basic, "A"), 66 to glyphOf(basic, "B"))
        var calls = 0
        assertNotNull(CffReordering.planNamed(source, live) { calls++ })
        assertEquals(3, calls)
        var stopped = false
        try {
            CffReordering.planNamed(source, live) { throw IllegalStateException("stop") }
        } catch (_: IllegalStateException) {
            stopped = true
        }
        // A cancel is not swallowed: it passes through as it is thrown.
        assertTrue(stopped)
    }

    // ---- A font keyed by CID: the codes change ----

    private fun cidFont(order: List<Int>, dead: Int = 0, gap: Int = 0, locals: List<ByteArray> = emptyList(), wide: Boolean = false): ByteArray {
        // Glyph k is CID k; its outline is the one of [order]'s k-th letter.
        val glyphs = listOf(end) + order.map { outline(it) } + (1..dead).map { outline(200 + it) }
        return font(glyphs, cid = true, gap = gap, locals = locals, wide = wide)
    }

    private fun cidPlan(program: ByteArray, live: List<Int>, pinned: Int = -1, record: (Int) -> String): CffReordering.Plan? =
        readFont(program)?.let { source -> CffReordering.planCid(source, live, pinned) { code -> arrayOf(record(code).toByteArray(), bytes(5, 0, 0)) } }

    @Test fun aFontKeyedByCidComesOutTheSameWhateverOrderTheDocumentFirstShowedItsLettersIn() {
        // Letters 10, 20, 30 stay; the first font used them in the order 20, 10, 30 after glyphs that went, the second in another order.
        val one = cidFont(listOf(99, 20, 10, 98, 30), dead = 1)
        val other = cidFont(listOf(30, 10, 97, 20, 96), dead = 2, gap = 7, wide = true)
        val letterOf = { glyphs: List<Int> -> { code: Int -> "u${glyphs[code - 1]}" } }
        val planOne = cidPlan(one, listOf(2, 3, 5), record = letterOf(listOf(99, 20, 10, 98, 30)))!!
        val planOther = cidPlan(other, listOf(1, 2, 4), record = letterOf(listOf(30, 10, 97, 20, 96)))!!
        val writtenOne = CffReordering.write(readFont(one)!!, planOne)!!
        val writtenOther = CffReordering.write(readFont(other)!!, planOther)!!
        assertArrayEquals(writtenOne, writtenOther)
        assertTrue(CffReordering.holds(readFont(one)!!, planOne, writtenOne))
        assertTrue(CffReordering.holds(readFont(other)!!, planOther, writtenOther))
        // The codes are the letters' order: u10 is 1, u20 is 2, u30 is 3, whatever they were.
        assertEquals(listOf(-1, -1, 2, 1, -1, 3), planOne.codes!!.take(6))
        assertEquals(listOf(-1, 3, 1, -1, 2), planOther.codes!!.take(5))
        val made = CffForgetting.parse(writtenOne)!!
        assertEquals(listOf(0, 1, 2, 3), made.ids.toList())
        assertEquals(listOf(0, 0, 0, 0), made.dictOf!!.toList())
        assertEquals(3, made.entries.first { it.op == CffForgetting.CID_COUNT + 0 }.whole()!! - 1)
        assertArrayEquals(outline(10), writtenOne.copyOfRange(made.glyphs.starts[1], made.glyphs.starts[2]))
    }

    @Test fun twoCodesThatLookTheSameAreOneAndTheOneThatKeepsItsNumberKeepsIt() {
        val program = cidFont(listOf(10, 10, 20, 30))
        val plan = cidPlan(program, listOf(1, 2, 3, 4), record = { code -> if (code <= 2) "same" else "u$code" })!!
        // The first two are one code: three glyphs.
        assertEquals(1, plan.codes!![1])
        assertEquals(1, plan.codes!![2])
        assertEquals(4, plan.order.size)
        // A pinned code keeps its number, the others go around it.
        val big = cidFont((1..40).toList())
        val pinned = cidPlan(big, (1..40).toList(), pinned = 32) { "u$it" }!!
        assertEquals(32, pinned.codes!![32])
        assertEquals(40 + 1, pinned.order.size)
        assertNull(cidPlan(big, (1..30).toList(), pinned = 32) { "u$it" })
    }

    @Test fun aFontKeyedByCidIsLeftWhereItsCidsAreNotItsGlyphNumbersOrItHasMoreThanOneFontDictionary() {
        val glyphs = listOf(end) + (1..3).map(::outline)
        assertNotNull(readFont(font(glyphs, cid = true)))
        assertNull(readFont(font(glyphs, cid = true, glyphCids = listOf(1, 3, 2))))
        assertNull(readFont(font(glyphs, cid = true, glyphCids = listOf(5, 6, 7))))
        assertNull(readFont(font(glyphs, cid = true, fontCount = 2)))
        // The count of the CIDs is the glyphs' or the font's own, which is no business of the subset.
        assertNull(readFont(font(glyphs, cid = true, cidCount = 8720)))
        assertNotNull(readFont(font(glyphs, cid = true, cidCount = null)))
        // A code that is no glyph; a record missing.
        val program = font(glyphs, cid = true)
        val source = readFont(program)!!
        assertNull(CffReordering.planCid(source, listOf(9)) { arrayOf(bytes(1)) })
        assertNull(CffReordering.planCid(source, listOf(1)) { null })
        // A font keyed by CID is no font keyed by name, and the other way round.
        assertNull(CffReordering.planCid(readFont(basic)!!, listOf(1)) { arrayOf(bytes(1)) })
        assertNull(CffReordering.planNamed(source, mapOf(65 to 1)))
    }

    @Test fun aRealFontsSubroutinesFollowTheGlyphsThatStay() {
        val locals = (0 until 5).map { piece(30 + it) }
        val glyphs = listOf(end, number(1) + number(2) + moveTo + call(2) + end, number(1) + number(2) + moveTo + call(4) + end)
        val program = font(glyphs, cid = true, locals = locals)
        val source = readFont(program)!!
        val plan = CffReordering.planCid(source, listOf(2)) { arrayOf(bytes(1)) }!!
        val out = CffReordering.write(source, plan)!!
        assertTrue(CffReordering.holds(source, plan, out))
        val made = CffForgetting.parse(out)!!
        val subroutines = made.locals[0]!!.index
        for (i in 0 until 5) assertArrayEquals(if (i == 4) locals[4] else bytes(11), out.copyOfRange(subroutines.starts[i], subroutines.starts[i + 1]))
    }
}
