package io.github.nath_goa.usugami.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.random.Random

class FontReorderingTest {
    private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
    private fun s16(b: ByteArray, at: Int) = u16(b, at).toShort().toInt()
    private fun u32(b: ByteArray, at: Int) = (u16(b, at).toLong() shl 16) or u16(b, at + 2).toLong()

    private class Writer {
        val out = ByteArrayOutputStream()
        fun w16(vararg values: Int) = values.forEach { out.write(it shr 8); out.write(it) }
        fun w32(vararg values: Long) = values.forEach { w16((it shr 16).toInt() and 0xFFFF, it.toInt() and 0xFFFF) }
        fun bytes(): ByteArray = out.toByteArray()
    }

    /** A glyph, its width and side bearing: what a letter is in a program, whatever its number. */
    private class Letter(val outline: ByteArray, val width: Int, val bearing: Int)

    /** A simple glyph of one contour of [points] points in the box [box], its outline bytes marked with [mark]. */
    private fun simple(mark: Int, box: IntArray = intArrayOf(10, 0, 400, 700), points: Int = 4) = Writer().apply {
        w16(1, box[0], box[1], box[2], box[3], points - 1, 0)
        repeat(3 * points) { out.write(mark) }
    }.bytes()

    /** A composite glyph made of [parts] (their numbers in the font it is written for). */
    private fun composite(vararg parts: Int, box: IntArray = intArrayOf(10, 0, 400, 900)) = Writer().apply {
        w16(0xFFFF, box[0], box[1], box[2], box[3])
        parts.forEachIndexed { i, part -> w16(0x0001 or (if (i < parts.lastIndex) 0x0020 else 0), part, 5, 7) }
    }.bytes()

    private fun format0(chars: Map<Int, Int>) = Writer().apply {
        w16(0, 262, 0)
        for (c in 0 until 256) out.write(chars[c] ?: 0)
    }.bytes()

    private fun format6(chars: Map<Int, Int>) = Writer().apply {
        val first = chars.keys.minOrNull() ?: 0
        val count = (chars.keys.maxOrNull() ?: -1) - first + 1
        w16(6, 10 + 2 * count, 0, first, count)
        for (c in first until first + count) w16(chars[c] ?: 0)
    }.bytes()

    private fun format4(chars: Map<Int, Int>) = Writer().apply {
        val segments = chars.entries.map { it.key to it.value }.sortedBy { it.first } + (0xFFFF to 0)
        w16(4, 16 + segments.size * 8, 0, segments.size * 2, 0, 0, 0)
        segments.forEach { w16(it.first) }
        w16(0)
        segments.forEach { w16(it.first) }
        segments.forEach { (c, g) -> w16(if (c == 0xFFFF) 1 else (g - c) and 0xFFFF) }
        segments.forEach { _ -> w16(0) }
    }.bytes()

    private fun cmap(platform: Int, encoding: Int, subtable: ByteArray) = Writer().apply {
        w16(0, 1, platform, encoding)
        w32(12)
        out.write(subtable)
    }.bytes()

    /** A font file with [tables], with their checksums. */
    private fun sfnt(tables: Map<String, ByteArray>, placed: List<String>? = null): ByteArray {
        val tags = tables.keys.sorted()
        val out = ByteArray(12 + 16 * tags.size + tags.sumOf { (tables.getValue(it).size + 3) / 4 * 4 })
        fun put32(at: Int, v: Long) {
            for (k in 0 until 4) out[at + k] = (v shr (24 - 8 * k)).toByte()
        }
        put32(0, 0x00010000L)
        out[5] = tags.size.toByte()
        // Listed by tag, placed in the order [placed] gives, or by tag too.
        val offsets = HashMap<String, Int>()
        var offset = 12 + 16 * tags.size
        for (tag in placed ?: tags) {
            offsets[tag] = offset
            offset += (tables.getValue(tag).size + 3) / 4 * 4
        }
        var headAt = -1
        tags.forEachIndexed { i, tag ->
            val data = tables.getValue(tag)
            val at = offsets.getValue(tag)
            for (k in 0 until 4) out[12 + i * 16 + k] = tag[k].code.toByte()
            put32(12 + i * 16 + 4, TrueTypeSubset.checksum(data, 0, data.size))
            put32(12 + i * 16 + 8, at.toLong())
            put32(12 + i * 16 + 12, data.size.toLong())
            data.copyInto(out, at)
            if (tag == "head") headAt = at
        }
        if (headAt >= 0) put32(headAt + 8, (0xB1B0AFBAL - TrueTypeSubset.checksum(out, 0, out.size)) and 0xFFFFFFFFL)
        return out
    }

    /**
     * A program of [letters] in that order (glyph 0 first), [cmap] beside them. The first [full]
     * glyphs have a width of their own in hmtx, the rest take the last of those. [more] tables are
     * added, or take the place of those.
     */
    private fun program(letters: List<Letter>, cmap: ByteArray, full: Int = letters.size, longLoca: Boolean = false, more: Map<String, ByteArray> = emptyMap(), placed: List<String>? = null): ByteArray {
        val glyf = ByteArrayOutputStream()
        val offsets = ArrayList<Int>()
        for (letter in letters) {
            offsets += glyf.size()
            glyf.write(letter.outline)
            if (letter.outline.size % 2 == 1) glyf.write(0)
        }
        offsets += glyf.size()
        val loca = Writer().apply { offsets.forEach { if (longLoca) w32(it.toLong()) else w16(it / 2) } }.bytes()
        val head = ByteArray(54).also { it[1] = 1; it[19] = 99; it[51] = if (longLoca) 1 else 0 }
        val hhea = ByteArray(36).also { it[1] = 1; it[34] = (full shr 8).toByte(); it[35] = full.toByte() }
        val maxp = ByteArray(32).also { it[1] = 1; it[4] = (letters.size shr 8).toByte(); it[5] = letters.size.toByte(); it[15] = 2 }
        val hmtx = Writer().apply { letters.forEachIndexed { i, l -> if (i < full) w16(l.width, l.bearing) else w16(l.bearing) } }.bytes()
        val post = ByteArray(32).also { it[1] = 3 }
        val os2 = ByteArray(96) { 0x11 }
        return sfnt(mapOf("head" to head, "hhea" to hhea, "maxp" to maxp, "loca" to loca, "glyf" to glyf.toByteArray(), "hmtx" to hmtx, "post" to post, "cmap" to cmap, "OS/2" to os2) + more, placed)
    }

    /** The tables of [font] by tag, checking each one's checksum and the whole file's on the way. */
    private fun tables(font: ByteArray): Map<String, ByteArray> {
        assertEquals("The whole file's checksum", 0xB1B0AFBAL, TrueTypeSubset.checksum(font, 0, font.size))
        return (0 until u16(font, 4)).associate { i ->
            val record = 12 + i * 16
            val tag = String(font, record, 4, Charsets.ISO_8859_1)
            val offset = u32(font, record + 8).toInt()
            val data = font.copyOfRange(offset, offset + u32(font, record + 12).toInt())
            val sum = TrueTypeSubset.checksum(if (tag == "head") data.copyOf().also { for (k in 8 until 12) it[k] = 0 } else data, 0, data.size)
            assertEquals("$tag checksum", u32(font, record + 4), sum)
            tag to data
        }
    }

    private fun outlines(font: ByteArray): List<ByteArray> {
        val t = tables(font)
        val long = u16(t.getValue("head"), 50) == 1
        val loca = t.getValue("loca")
        val glyf = t.getValue("glyf")
        val count = u16(t.getValue("maxp"), 4)
        val offsets = (0..count).map { if (long) u32(loca, it * 4).toInt() else u16(loca, it * 2) * 2 }
        return (0 until count).map { glyf.copyOfRange(offsets[it], offsets[it + 1]) }
    }

    private fun utf16(c: Char) = "%04X".format(c.code).toByteArray()

    private fun width(w: Int) = w.toString().toByteArray()

    // The letters of a word, glyph 0 aside: the parts of Ä (A and the dots) and of Ö (O and the dots).
    private val notdef = Letter(simple(0), 500, 10)
    private val a = Letter(simple(0x41), 600, 11)
    private val o = Letter(simple(0x4F, intArrayOf(20, -10, 580, 710), points = 9), 640, 20)
    private val dots = Letter(simple(0xDD, intArrayOf(100, 800, 300, 900)), 0, 100)
    private val x = Letter(simple(0x58), 600, 11)
    private val secret = Letter(simple(0x55, intArrayOf(-900, -900, 2000, 2000), points = 99), 1999, -900)
    private val secretPart = Letter(simple(0x56, intArrayOf(-800, -800, 1800, 1800), points = 77), 0, -800)

    /** Ä made of [aAt] and [dotsAt]. */
    private fun aUmlaut(aAt: Int, dotsAt: Int) = Letter(composite(aAt, dotsAt), 600, 11)

    /** Ö made of [oAt] and [dotsAt]. */
    private fun oUmlaut(oAt: Int, dotsAt: Int) = Letter(composite(oAt, dotsAt, box = intArrayOf(20, -10, 580, 900)), 640, 20)

    /** A one-byte font's record for each code: its letter and width (as the PDF writes them). */
    private val records = mapOf('A' to 600, 'Ä' to 600, 'Ö' to 640, 'x' to 600, 'Q' to 1999)

    /** S: reordered by its codes in its one (1, 0) table, as LibreOffice writes them. */
    private fun bySimpleCodes(font: ByteArray, letterOf: Map<Int, Char>, live: Set<Int>): Pair<FontReordering.Plan, ByteArray> {
        val glyphs = FontReordering.read(font)!!
        val cmap = FontForgetting.symbolicGlyphs(font)!!
        val plan = FontReordering.plan(glyphs, live, 256, identity = false, glyphOf = { cmap[it] }) { code ->
            val letter = letterOf.getValue(code)
            arrayOf(utf16(letter), width(records.getValue(letter)))
        }!!
        return plan to FontReordering.write(glyphs, plan)!!
    }

    @Test fun twoProgramsThatDifferOnlyInTheOrderOfUseComeOutTheSame() {
        // "QxÄ" then "Ö": Q, x, A, the dots, Ä, then O and Ö, as LibreOffice numbers them (parts after the first glyph that needs them).
        val first = program(
            listOf(notdef, secret, x, a, dots, aUmlaut(3, 4), o, oUmlaut(6, 4), secretPart),
            cmap(1, 0, format0(mapOf(1 to 1, 2 to 2, 3 to 5, 4 to 7))),
        )
        val firstLetters = mapOf(1 to 'Q', 2 to 'x', 3 to 'Ä', 4 to 'Ö')
        // "ÖxÄ": another order, other numbers, no Q; some hmtx entries share a width; the tables
        // placed in another order in the file (LibreOffice places them otherwise from one document to
        // the next); and its codes in form 6, as LibreOffice 24.2 writes them where the whole subset,
        // the redacted pages' letters too, had a glyph past 255.
        val second = program(
            listOf(notdef, o, dots, oUmlaut(1, 2), x, a, aUmlaut(5, 2)),
            cmap(1, 0, format6(mapOf(1 to 3, 2 to 4, 3 to 6))),
            full = 6,
            placed = listOf("cmap", "OS/2", "loca", "head", "hhea", "glyf", "hmtx", "maxp", "post"),
        )
        val secondLetters = mapOf(1 to 'Ö', 2 to 'x', 3 to 'Ä')
        // What stays is x, Ä and Ö in both.
        val (firstPlan, firstWritten) = bySimpleCodes(first, firstLetters, setOf(2, 3, 4))
        val (secondPlan, secondWritten) = bySimpleCodes(second, secondLetters, setOf(1, 2, 3))
        assertArrayEquals("The same bytes, whatever the order was", firstWritten, secondWritten)
        // Each letter has the same new code in both, by its record: x (0078), Ä (00C4), Ö (00D6).
        assertEquals(listOf(1, 2, 3), listOf(firstPlan.codes[2], firstPlan.codes[3], firstPlan.codes[4]))
        assertEquals(listOf(1, 2, 3), listOf(secondPlan.codes[2], secondPlan.codes[3], secondPlan.codes[1]))
        assertEquals("Q goes", -1, firstPlan.codes[1])

        val glyphs = outlines(firstWritten)
        assertEquals("glyph 0, x, Ä, Ö, then the parts", 7, glyphs.size)
        val t = tables(firstWritten)
        val pairs = FontForgetting.cmapPairs(t.getValue("cmap"), 12, t.getValue("cmap").size)!!.associate { it[0] to it[1] }
        assertEquals("Each new code leads to its glyph, in the order of the codes", mapOf(1 to 1, 2 to 2, 3 to 3), pairs)
        assertArrayEquals(x.outline, glyphs[1].copyOf(x.outline.size))
        // The parts come after, by their digests; each composite leads to them.
        val parts = listOf(4, 5, 6).associateBy { glyphs[it].copyOf(dots.outline.size).contentEquals(dots.outline) }
        val dotsAt = parts.getValue(true)
        for (composite in listOf(2, 3)) assertEquals("Each accented letter is made of its letter and the dots", dotsAt, u16(glyphs[composite], 10 + 8 + 2))
        // hmtx has a full entry for each glyph, its width and side bearing as they were.
        val hmtx = t.getValue("hmtx")
        assertEquals(4 * 7, hmtx.size)
        assertEquals(listOf(500, 600, 600, 640), (0 until 4).map { u16(hmtx, 4 * it) })
        assertEquals(7, u16(t.getValue("hhea"), 34))
        assertEquals(7, u16(t.getValue("maxp"), 4))
    }

    @Test fun whatTheTablesSayOfAllTheGlyphsIsOfThoseLeft() {
        val font = program(listOf(notdef, secret, a, secretPart, x), cmap(1, 0, format0(mapOf(1 to 1, 2 to 2, 3 to 4))))
        val (_, written) = bySimpleCodes(font, mapOf(1 to 'Q', 2 to 'A', 3 to 'x'), setOf(2, 3))
        val t = tables(written)
        val head = t.getValue("head")
        assertEquals("The box of the glyphs left", listOf(10, 0, 400, 700), (0 until 4).map { s16(head, 36 + 2 * it) })
        assertEquals("The rest of head as it was", 99, head[19].toInt())
        val hhea = t.getValue("hhea")
        assertEquals("Widest", 600, u16(hhea, 10))
        assertEquals("Least left side bearing", 10, s16(hhea, 12))
        assertEquals("Least right side bearing", 500 - (10 + 390), s16(hhea, 14))
        assertEquals("Furthest extent", 11 + 390, s16(hhea, 16))
        val maxp = t.getValue("maxp")
        assertEquals("Most points", 4, u16(maxp, 6))
        assertEquals("Most contours", 1, u16(maxp, 8))
        assertEquals("What maxp says besides stays", 2, u16(maxp, 14))
        val os2 = t.getValue("OS/2")
        assertTrue("OS/2 no longer says which characters were in the font", (42 until 58).all { os2[it].toInt() == 0 })
        assertEquals(listOf(0, 0xFFFF), listOf(u16(os2, 64), u16(os2, 66)))
        assertEquals("The rest of OS/2 as it was", 0x11, os2[2].toInt())
        assertEquals("The short form of loca, as it fits", 0, u16(head, 50))
        assertNotNull(FontReordering.read(written))
        // A box that is the one the PDF gives the font (LibreOffice 26 and cairo give the whole
        // font's) says nothing more, and stays as it was: here 0 0 0 0, the em being 99 units.
        val glyphs0 = FontReordering.read(font)!!
        val cmap0 = FontForgetting.symbolicGlyphs(font)!!
        val plan0 = FontReordering.plan(glyphs0, setOf(2, 3), 256, identity = false, glyphOf = { cmap0[it] }) { arrayOf(byteArrayOf(it.toByte()), width(600)) }!!
        val kept = tables(FontReordering.write(glyphs0, plan0, doubleArrayOf(5.0, 9.0, -5.0, -9.0))!!).getValue("head")
        assertEquals(listOf(0, 0, 0, 0), (0 until 4).map { s16(kept, 36 + 2 * it) })
        val other = tables(FontReordering.write(glyphs0, plan0, doubleArrayOf(-900.0, -900.0, 2000.0, 2000.0))!!).getValue("head")
        assertEquals("Another box is the subset's, the secret too: the box of those left", listOf(10, 0, 400, 700), (0 until 4).map { s16(other, 36 + 2 * it) })

        // A program too long for the short form gets the long one.
        val big = Letter(Writer().apply { w16(1, 0, 0, 10, 10, 0, 0); out.write(ByteArray(70_000)) }.bytes(), 600, 0)
        val long = program(listOf(notdef, big, Letter(big.outline.copyOf().also { it[30] = 1 }, 600, 0)), cmap(1, 0, format0(mapOf(1 to 1, 2 to 2))), longLoca = true)
        val glyphs = FontReordering.read(long)!!
        val cmap = FontForgetting.symbolicGlyphs(long)!!
        val plan = FontReordering.plan(glyphs, setOf(1, 2), 256, identity = false, glyphOf = { cmap[it] }) { arrayOf(byteArrayOf(it.toByte()), width(600)) }!!
        val longWritten = FontReordering.write(glyphs, plan)!!
        assertEquals(1, u16(tables(longWritten).getValue("head"), 50))
        assertEquals(3, outlines(longWritten).size)
    }

    @Test fun glyphsThatLookTheSameBecomeOne() {
        // Two codes that copy out as different letters but have the same glyph (a no-break space and a space).
        val blank = Letter(ByteArray(0), 250, 0)
        val font = program(listOf(notdef, blank, a, Letter(ByteArray(0), 250, 0)), cmap(1, 0, format0(mapOf(1 to 1, 2 to 2, 3 to 3))))
        val glyphs = FontReordering.read(font)!!
        val cmap = FontForgetting.symbolicGlyphs(font)!!
        val letter = mapOf(1 to ' ', 2 to 'A', 3 to ' ')
        val plan = FontReordering.plan(glyphs, setOf(1, 2, 3), 256, identity = false, glyphOf = { cmap[it] }) { arrayOf(utf16(letter.getValue(it)), width(600)) }!!
        assertEquals("Three codes", listOf(1, 2, 3), listOf(plan.codes[1], plan.codes[2], plan.codes[3]))
        assertEquals("Two glyphs besides glyph 0", 3, plan.order.size)
        assertEquals(plan.byCode!![plan.codes[1]], plan.byCode!![plan.codes[3]])
        // A composite font keeps a glyph for each code, as each code is its glyph's number.
        val identity = FontReordering.plan(glyphs, setOf(1, 2, 3), 65536, identity = true, glyphOf = { it }) { arrayOf(utf16(letter.getValue(it)), width(600)) }!!
        assertEquals(4, identity.order.size)
        assertEquals("Each new code is its new glyph", listOf(1, 2, 3), listOf(1, 2, 3).map { identity.glyphOf[identity.order[it]] })
        // Codes whose records are equal become one.
        val same = FontReordering.plan(glyphs, setOf(1, 3), 256, identity = false, glyphOf = { cmap[it] }) { arrayOf(utf16(' '), width(250)) }!!
        assertEquals(same.codes[1], same.codes[3])
    }

    @Test fun aFontThatFindsItsGlyphsByItsOwnTablesKeepsItsCodesAndTheirCharacters() {
        // cairo's: codes are the letters' own, the program's (3, 1) table leads each character to its glyph, in the order of first use.
        val first = program(listOf(notdef, secret, x, a, dots, aUmlaut(3, 4)), cmap(3, 1, format4(mapOf('Q'.code to 1, 'x'.code to 2, 'A'.code to 3, 0xC4 to 5))))
        val second = program(listOf(notdef, a, x, dots, aUmlaut(1, 3), o), cmap(3, 1, format4(mapOf('A'.code to 1, 'x'.code to 2, 0xC4 to 4, 'O'.code to 5))))
        // What stays: A, x and Ä, and the glyphs they lead to.
        val firstPlan = FontReordering.plan(FontReordering.read(first)!!, listOf(2, 3, 5))!!
        val secondPlan = FontReordering.plan(FontReordering.read(second)!!, listOf(1, 2, 4))!!
        val firstWritten = FontReordering.write(FontReordering.read(first)!!, firstPlan)!!
        assertArrayEquals(firstWritten, FontReordering.write(FontReordering.read(second)!!, secondPlan)!!)
        val t = tables(firstWritten)
        val pairs = FontForgetting.cmapPairs(t.getValue("cmap"), 12, t.getValue("cmap").size)!!.associate { it[0] to it[1] }
        assertEquals("Q and O go with their glyphs", setOf('A'.code, 'x'.code, 0xC4), pairs.keys)
        val glyphs = outlines(firstWritten)
        assertArrayEquals(a.outline, glyphs[pairs.getValue('A'.code)].copyOf(a.outline.size))
        assertArrayEquals(x.outline, glyphs[pairs.getValue('x'.code)].copyOf(x.outline.size))
        assertEquals("glyph 0, A, x, the dots, Ä", 5, glyphs.size)
    }

    @Test fun programsThatArentFullyUnderstoodGiveNothing() {
        val letters = listOf(notdef, a, x)
        val mac = cmap(1, 0, format0(mapOf(1 to 1, 2 to 2)))
        assertNotNull(FontReordering.read(program(letters, mac)))
        assertNull("A table that lists something glyph by glyph", FontReordering.read(program(letters, mac, more = mapOf("kern" to ByteArray(8)))))
        assertNull("A glyph made of itself", FontReordering.read(program(listOf(notdef, Letter(composite(1), 600, 0)), mac)))
        assertNull("A glyph made of one the font hasn't", FontReordering.read(program(listOf(notdef, Letter(composite(5), 600, 0)), mac)))
        assertNull("A composite glyph cut short", FontReordering.read(program(listOf(notdef, a, Letter(composite(1).copyOf(14), 600, 0)), mac)))
        assertNull("OS/2 too short to say its range of characters", FontReordering.read(program(letters, mac, more = mapOf("OS/2" to ByteArray(60)))))
        assertNull("maxp of a font with PostScript outlines", FontReordering.read(program(letters, mac, more = mapOf("maxp" to ByteArray(6).also { it[2] = 0x50; it[5] = 3 }))))
        val font = program(letters, mac)
        assertNull("Cut short", FontReordering.read(font.copyOf(font.size / 2)))
        // Parts nested deeper than eight.
        val deep = ArrayList(listOf(notdef, a))
        for (k in 0 until 9) deep += Letter(composite(deep.size - 1), 600, 0)
        assertNull(FontReordering.read(program(deep, mac)))
        // A code leading to glyph 0 can't be given a code of its own.
        val glyphs = FontReordering.read(font)!!
        assertNull(FontReordering.plan(glyphs, setOf(1, 9), 256, identity = false, glyphOf = { FontForgetting.symbolicGlyphs(font)!![it] }) { arrayOf(byteArrayOf(1)) })
        val random = Random(11)
        repeat(300) {
            val noise = font.copyOf().also { b -> repeat(20) { b[random.nextInt(b.size)] = random.nextInt(256).toByte() } }
            FontReordering.read(noise)?.let { read -> FontReordering.plan(read, listOf(1, 2))?.let { FontReordering.write(read, it) } }
        }
    }

    @Test(timeout = 5_000) fun partsMadeOfPartsAreCountedOnceEach() {
        // Glyph 2 is fourteen copies of a, glyph 3 fourteen of glyph 2, and so on eight deep: counted
        // part by part, that is 14^8 parts, half a minute's work; the points then pass what maxp can say.
        fun nested(copies: Int): ByteArray {
            val letters = ArrayList(listOf(notdef, a))
            for (k in 0 until 8) letters += Letter(composite(*IntArray(copies) { letters.size - 1 }), 600, 0)
            return program(letters, cmap(1, 0, format0(mapOf(1 to 9))))
        }
        val many = FontReordering.read(nested(14))!!
        assertNull("More points than maxp can say", FontReordering.write(many, FontReordering.plan(many, listOf(9))!!))
        // Two copies at each level: 2^8 copies of a's 4 points, written.
        val few = FontReordering.read(nested(2))!!
        val written = FontReordering.write(few, FontReordering.plan(few, listOf(9))!!)!!
        val maxp = tables(written).getValue("maxp")
        assertEquals("Most points of a glyph made of parts", 4 * 256, u16(maxp, 10))
        assertEquals("Most contours of a glyph made of parts", 256, u16(maxp, 12))
    }

    @Test fun aPinnedCodeKeepsItsNumberAndTheOthersAreNumberedAroundIt() {
        // Four letters, the one at code 3 pinned (code 32 in a real font). Whatever order the others
        // were first used in, A stays 3 and the others take 1, 2 and 4 by their records.
        val plain = mapOf('Ö' to o, 'x' to x, 'A' to a, 'Ä' to Letter(simple(0x44, intArrayOf(10, 0, 400, 800)), 600, 11))
        fun planned(codes: List<Char>, pinned: Int, live: Set<Int> = codes.indices.map { it + 1 }.toSet()): Pair<FontReordering.Plan, ByteArray>? {
            val font = program(listOf(notdef) + codes.map { plain.getValue(it) }, cmap(1, 0, format0(codes.indices.associate { it + 1 to it + 1 })))
            val glyphs = FontReordering.read(font)!!
            val plan = FontReordering.plan(glyphs, live, 256, identity = false, glyphOf = { it }, pinned = pinned) { code -> arrayOf(utf16(codes[code - 1]), width(600)) } ?: return null
            return plan to FontReordering.write(glyphs, plan)!!
        }
        val (one, oneWritten) = planned(listOf('Ö', 'x', 'A', 'Ä'), pinned = 3)!!
        val (two, twoWritten) = planned(listOf('x', 'Ä', 'A', 'Ö'), pinned = 3)!!
        assertArrayEquals("The same bytes, whatever the order of the others", oneWritten, twoWritten)
        assertEquals("A keeps its number", 3, one.codes[3])
        assertEquals("The others by their records: x (0078), Ä (00C4), Ö (00D6)", listOf(1, 2, 4), listOf(one.codes[2], one.codes[4], one.codes[1]))
        assertEquals(listOf(1, 2, 4), listOf(two.codes[1], two.codes[2], two.codes[4]))
        assertEquals("Glyph 0 and a glyph for each code: nothing is left empty", 5, one.order.size)
        // Without a pinned code the same fonts are numbered by their records alone.
        val plan = FontReordering.plan(FontReordering.read(program(listOf(notdef, o, x, a, plain.getValue('Ä')), cmap(1, 0, format0(mapOf(1 to 1, 2 to 2, 3 to 3, 4 to 4)))))!!, setOf(1, 2, 3, 4), 256, identity = false, glyphOf = { it }) { code -> arrayOf(utf16("ÖxAÄ"[code - 1]), width(600)) }!!
        assertEquals("A, x, Ä, Ö by their records", listOf(4, 2, 1, 3), (1..4).map { plan.codes[it] })
        // Too few others to fill the numbers below the pinned code: none.
        assertNull(planned(listOf('Ö', 'x', 'A', 'Ä'), pinned = 4, live = setOf(3, 4)))
        // A pinned letter that is not live, or code 0: none.
        assertNull(planned(listOf('Ö', 'x', 'A', 'Ä'), pinned = 3, live = setOf(1, 2, 4)))
        assertNull(planned(listOf('Ö', 'x', 'A', 'Ä'), pinned = 0))
        // A pinned letter whose record another code has too: none (the two would be one code).
        val twin = program(listOf(notdef, a, a, x), cmap(1, 0, format0(mapOf(1 to 1, 2 to 2, 3 to 3))))
        assertNull(FontReordering.plan(FontReordering.read(twin)!!, setOf(1, 2, 3), 256, identity = false, glyphOf = { it }, pinned = 2) { code -> arrayOf(utf16(if (code == 3) 'x' else 'A'), width(600)) })
    }

    @Test fun theBoxOfAProgramsGlyphsAndTheEdgesOfAFontBoxItReaches() {
        // 1000 units to the em: the glyphs' box is the extremes of their headers, the empty glyph none.
        val head = ByteArray(54).also { it[1] = 1; it[18] = 0x03; it[19] = 0xE8.toByte() }
        val mac = cmap(1, 0, format0(mapOf(1 to 1, 2 to 2)))
        val both = FontReordering.read(program(listOf(notdef, secret, x), mac, more = mapOf("head" to head)))!!
        assertEquals(1000, both.unitsPerEm)
        assertArrayEquals(intArrayOf(-900, -900, 2000, 2000), both.box())
        val without = FontReordering.read(program(listOf(notdef, x), mac, more = mapOf("head" to head)))!!
        assertArrayEquals(intArrayOf(10, 0, 400, 700), without.box())
        assertNull("No glyph has an outline", FontReordering.read(program(listOf(Letter(ByteArray(0), 500, 0)), mac, more = mapOf("head" to head)))!!.box())

        val fontBox = doubleArrayOf(-900.0, -900.0, 2000.0, 2000.0)
        assertTrue("Every edge is reached by the glyph the writer took the box from", FontReordering.touched(both.box(), 1000, fontBox).all { it })
        assertEquals("Once that glyph is gone, only the edges of x are not", listOf(false, false, false, false), FontReordering.touched(without.box(), 1000, fontBox).toList())
        // Writers round the box: a unit of the font's own and a thousandth of the em still count; corners in any order.
        assertTrue(FontReordering.touched(intArrayOf(-901, -900, 2001, 2000), 1000, doubleArrayOf(2000.0, 2000.0, -900.0, -900.0)).all { it })
        assertEquals(listOf(true, false, false, false), FontReordering.touched(intArrayOf(10, 5, 5, 5), 1000, doubleArrayOf(10.0, 50.0, 400.0, 700.0)).toList())
        // In a font of 2048 units to the em, the box is in thousandths of that.
        assertTrue(FontReordering.touched(intArrayOf(-2048, 0, 4096, 4096), 2048, doubleArrayOf(-1000.0, 0.0, 2000.0, 2000.0)).all { it })
        assertEquals("Nothing without a box or a size", listOf(false, false, false, false), FontReordering.touched(null, 1000, fontBox).toList())
        assertEquals(listOf(false, false, false, false), FontReordering.touched(intArrayOf(0, 0, 1, 1), 0, fontBox).toList())
    }

    @Test fun recordsArePlacedByTheirBytesAndCodesWrittenAgain() {
        fun record(vararg fields: String) = fields.map { it.toByteArray() }.toTypedArray()
        assertArrayEquals(
            intArrayOf(2, 0, 1, 0, 3),
            FontReordering.places(listOf(record("0061", "500"), record("0041", "600"), record("0041", "700"), record("0041", "600"), record("00E9", "1"))),
        )
        // Bytes count as unsigned numbers: 0xE9 after 0x41.
        assertArrayEquals(intArrayOf(1, 0), FontReordering.places(listOf(arrayOf(byteArrayOf(0xE9.toByte())), arrayOf(byteArrayOf(0x41)))))

        val codes = IntArray(256) { -1 }.also { it[0x41] = 1; it[0x42] = 7 }
        assertArrayEquals(byteArrayOf(1, 7, 1), FontReordering.recoded("ABA".toByteArray(), 1, codes))
        assertNull("A code with no new one", FontReordering.recoded("AC".toByteArray(), 1, codes))
        val wide = IntArray(65536) { -1 }.also { it[0x0102] = 0x0003 }
        assertArrayEquals(byteArrayOf(0, 3, 0, 3), FontReordering.recoded(byteArrayOf(1, 2, 1, 2), 2, wide))
        assertNull("Not a whole number of codes", FontReordering.recoded(byteArrayOf(1, 2, 1), 2, wide))
        assertArrayEquals("Nothing to show stays nothing", ByteArray(0), FontReordering.recoded(ByteArray(0), 2, wide))

        val tag = FontReordering.tag(byteArrayOf(1, 2, 3))
        assertTrue(tag.length == 6 && tag.all { it in 'A'..'Z' })
        assertEquals(tag, FontReordering.tag(byteArrayOf(1, 2, 3)))
        assertFalse(tag == FontReordering.tag(byteArrayOf(1, 2, 4)))
    }

    @Test fun aTagNeverBeginsWithTheLettersMuPdfTakesForADynaLabFont() {
        fun program(number: Int) = byteArrayOf((number shr 24).toByte(), (number shr 16).toByte(), (number shr 8).toByte(), number.toByte())
        fun plain(program: ByteArray) = MessageDigest.getInstance("SHA-256").digest(program).let { digest -> String(CharArray(6) { 'A' + ((digest[it].toInt() and 0xFF) % 26) }) }
        for (number in 0 until 100_000) {
            val tag = FontReordering.tag(program(number))
            assertTrue("Six capitals: $tag", tag.length == 6 && tag.all { it in 'A'..'Z' })
            assertFalse("Not DynaLab: $tag", tag.startsWith("DF") || tag.startsWith("DLC"))
        }
        // A program whose plain hash would begin DF gets another tag, the same one every time; any other keeps its plain tag.
        val unlucky = (0 until 1_000_000).first { plain(program(it)).startsWith("DF") }
        assertFalse(plain(program(unlucky)) == FontReordering.tag(program(unlucky)))
        assertEquals(FontReordering.tag(program(unlucky)), FontReordering.tag(program(unlucky)))
        val lucky = (0 until 1_000_000).first { plain(program(it)).let { letters -> !letters.startsWith("DF") && !letters.startsWith("DLC") } }
        assertEquals(plain(program(lucky)), FontReordering.tag(program(lucky)))
    }

    @Test fun aNameIsDynaLabToMuPdfWhereItsRealPartOrItsTagSaysSoAndOnlyThenNamesAreNotAlike() {
        // Word for word MuPDF's is_dynalab: case counts, DF and DLC at the start or after the plus, HuaTian and MingLi anywhere.
        for (name in listOf("DFAAAA+DejaVuSans", "DLCAAA+DejaVuSans", "BAAAAA+DFDejaVuSans", "BAAAAA+DLCDejaVuSans", "BAAAAA+DejaVuSansHuaTian", "BAAAAA+MingLiU", "DF", "DFDejaVuSans")) {
            assertTrue(name, FontReordering.dynaLab(name))
        }
        for (name in listOf("DLAAAA+DejaVuSans", "ADFAAA+DejaVuSans", "DEAAAA+DejaVuSans", "FDAAAA+DejaVuSans", "dfDejaVuSans", "HUATIA+DejaVuSans", "MINGLI+DejaVuSans", "XYZABC+DejaVuSans", "DejaVuSans")) {
            assertFalse(name, FontReordering.dynaLab(name))
        }
        assertFalse(FontReordering.namesAlike("DFAAAA+DejaVuSans", "XYZABC+DejaVuSans"))
        assertFalse(FontReordering.namesAlike("XYZABC+DejaVuSans", "DFAAAA+DejaVuSans"))
        assertTrue(FontReordering.namesAlike("ABCDEF+DFKaiShu", "GHIJKL+DFKaiShu"))
        assertTrue(FontReordering.namesAlike("ABCDEF+DejaVuSans", "GHIJKL+DejaVuSans"))
    }

    @Test fun namesThatRiseAndStayUnderTheCountAreTheOrder() {
        // gid1 gid2 gid3 gid4 for four codes: the names are the first use itself.
        assertTrue(FontReordering.ordinal(listOf(1, 2, 3, 4), most = 5))
        // Gaps are still the order (a number is used once, in rising order), as long as all stay under the count.
        assertTrue(FontReordering.ordinal(listOf(1, 3, 5), most = 5))
        // One emoji whose glyph number lies far above the count is not.
        assertFalse(FontReordering.ordinal(listOf(381), most = 2))
        assertFalse(FontReordering.ordinal(listOf(381, 883, 168, 182), most = 5))
        // Not rising: the names don't say the order.
        assertFalse(FontReordering.ordinal(listOf(2, 1, 3), most = 5))
        assertFalse(FontReordering.ordinal(listOf(1, 1), most = 5))
        assertFalse(FontReordering.ordinal(emptyList(), most = 5))
    }
}
