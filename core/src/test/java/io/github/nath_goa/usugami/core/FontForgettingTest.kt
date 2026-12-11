package io.github.nath_goa.usugami.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.random.Random

class FontForgettingTest {
    // ---- /ToUnicode: the web app's vectors ----

    private val head = "/CIDInit /ProcSet findresource begin\n1 begincodespacerange <00> <FF> endcodespacerange\n"
    private val map = "${head}3 beginbfchar\n<01> <0041>\n<02> <0042>\n<03> <D83DDE00>\nendbfchar\n" +
        "2 beginbfrange\n<10> <14> <0061>\n<20> <22> [<0031> <0032> <0033>]\nendbfrange\nendcmap"

    private fun cut(text: String, vararg gone: Int) = FontForgetting.withoutCodes(text) { it in gone }

    @Test fun aMapIsCutEntryByEntryAndLeftAloneWhenItIsNotUnderstood() {
        cut(map, 0x50)!!.let {
            assertEquals("Nothing to drop: as it was", map, it.text)
            assertFalse(it.changed)
        }
        assertEquals(
            "Entries dropped, ranges cut in two",
            "${head}2 beginbfchar\n<01> <0041>\n<03> <D83DDE00>\nendbfchar\n4 beginbfrange\n<10> <11> <0061>\n<13> <14> <0064>\n" +
                "<20> <20> [<0031>]\n<22> <22> [<0033>]\nendbfrange\nendcmap",
            cut(map, 0x02, 0x12, 0x21)!!.text,
        )
        assertEquals(
            "A section left empty goes",
            "${head}2 beginbfrange\n<10> <14> <0061>\n<20> <22> [<0031> <0032> <0033>]\nendbfrange\nendcmap",
            cut(map, 0x01, 0x02, 0x03)!!.text,
        )
        // Counting up past the last byte, another map to build on, something that is no entry: not understood.
        assertNull("A range that counts past its last byte", cut("${head}1 beginbfrange\n<10> <14> <00FE>\nendbfrange", 0x11))
        assertNull("usecmap", cut("/Other usecmap\n$map", 0x01))
        assertNull("A name where a letter belongs", cut("${head}1 beginbfchar\n<01> /A\nendbfchar", 0x01))
        assertNull("A section without its count", cut("${head}beginbfchar\n<01> <0041>\nendbfchar", 0x01))
        assertNull("A range listing fewer letters than codes", cut("${head}1 beginbfrange\n<10> <12> [<0031> <0032>]\nendbfrange", 0x11))
        // pdf.js drops a lone last digit where the format adds a 0: each reads such an entry its own way.
        assertNull("A range counted up from an odd number of digits", cut("${head}1 beginbfrange\n<41> <45> <00410>\nendbfrange", 0x42))
        assertNull("A code of an odd number of digits", cut("${head}2 beginbfchar\n<41> <0041>\n<042> <0042>\nendbfchar", 0x41))
        assertNull("A letter listed with an odd number of digits", cut("${head}1 beginbfrange\n<41> <42> [<0041> <042>]\nendbfrange", 0x41))
    }

    @Test fun aMapThatLosesAnEntryIsWrittenAgainInOneFormWhateverItsSectionsWere() {
        // LibreOffice puts a hundred entries in a section, in the order of first use: which section an entry that went stood in says
        // where a page that went first showed letters. Two maps that keep the same entries give the same bytes.
        val chars = { codes: IntRange -> codes.joinToString("\n") { "<%02X> <%04X>".format(it, 0x40 + it) } }
        val threeAndThree = "${head}3 beginbfchar\n${chars(1..3)}\nendbfchar\n3 beginbfchar\n${chars(4..6)}\nendbfchar\nendcmap"
        val fourAndFour = "${head}4 beginbfchar\n${chars(1..4)}\nendbfchar\n4 beginbfchar\n${chars(5..8)}\nendbfchar\nendcmap"
        val left = "${head}4 beginbfchar\n<01> <0041>\n<03> <0043>\n<04> <0044>\n<06> <0046>\nendbfchar\nendcmap"
        assertEquals(left, cut(threeAndThree, 0x02, 0x05)!!.text)
        assertEquals(left, cut(fourAndFour, 0x02, 0x05, 0x07, 0x08)!!.text)

        // The last section emptied leaves no blank line, nor does the first or one in the middle.
        assertEquals(
            "${head}3 beginbfchar\n<01> <0041>\n<02> <0042>\n<03> <D83DDE00>\nendbfchar\nendcmap",
            cut(map, 0x10, 0x11, 0x12, 0x13, 0x14, 0x20, 0x21, 0x22)!!.text,
        )
        val three = "${head}2 beginbfchar\n<01> <0041>\n<02> <0042>\nendbfchar\n1 beginbfrange\n<10> <12> <0061>\nendbfrange\n2 beginbfchar\n<03> <0043>\n<04> <0044>\nendbfchar\nendcmap"
        assertEquals("Sections of one kind that follow each other become one", "${head}4 beginbfchar\n<01> <0041>\n<02> <0042>\n<03> <0043>\n<04> <0044>\nendbfchar\nendcmap", cut(three, 0x10, 0x11, 0x12)!!.text)
        assertEquals(
            "${head}1 beginbfrange\n<10> <12> <0061>\nendbfrange\n2 beginbfchar\n<03> <0043>\n<04> <0044>\nendbfchar\nendcmap",
            cut(three, 0x01, 0x02)!!.text,
        )

        // A hundred entries to a section, whatever the sections were; a map that loses nothing is left as it was.
        val hundredAndTwenty = "${head}100 beginbfchar\n${(1..100).joinToString("\n") { "<%02X> <%04X>".format(it, 0x4E00 + it) }}\nendbfchar\n" +
            "20 beginbfchar\n${(101..120).joinToString("\n") { "<%02X> <%04X>".format(it, 0x4E00 + it) }}\nendbfchar\nendcmap"
        val cutTen = cut(hundredAndTwenty, *(1..10).toList().toIntArray())!!
        assertEquals(listOf("100 beginbfchar", "10 beginbfchar"), Regex("\\d+ beginbfchar").findAll(cutTen.text).map { it.value }.toList())
        assertFalse(cutTen.text.contains("\n\n"))
        cut(hundredAndTwenty, 0xC9)!!.let {
            assertFalse(it.changed)
            assertEquals(hundredAndTwenty, it.text)
        }

        // Nothing left: no section, one run of white space.
        assertEquals("${head}endcmap", cut(map, 0x01, 0x02, 0x03, 0x10, 0x11, 0x12, 0x13, 0x14, 0x20, 0x21, 0x22)!!.text)

        // Something that is no white space between two sections: each is written by itself, what stands between them stays.
        val between = "${head}1 beginbfchar\n<41> <0041>\nendbfchar\n/X 1 def\n1 beginbfchar\n<42> <0042>\nendbfchar"
        assertEquals("${head}1 beginbfchar\n<41> <0041>\nendbfchar\n/X 1 def\n", cut(between, 0x42)!!.text)
        assertEquals("${head}\n/X 1 def\n1 beginbfchar\n<42> <0042>\nendbfchar", cut(between, 0x41)!!.text)

        // cairo's blank line between two sections and its single-range sections.
        val cairo = "${head}2 beginbfchar\n<44> <0044>\n<65> <0065>\nendbfchar\n\n1 beginbfrange\n<20> <21> <0020>\nendbfrange\n" +
            "1 beginbfrange\n<30> <31> [<0030> <d83dde00>]\nendbfrange\nendcmap"
        val cairoCut = cut(cairo, 0x65)!!
        assertFalse(cairoCut.text.contains("\n\n"))
        assertEquals(1, Regex("2 beginbfrange").findAll(cairoCut.text).count())
        // Cut a second time (nothing left to drop): the same text.
        cut(cairoCut.text, 0x7F)!!.let {
            assertFalse(it.changed)
            assertEquals(cairoCut.text, it.text)
        }
    }

    @Test fun aMapsLettersAreReadInTheOrderWrittenAndWrittenAgainInTheOrderOfTheirCodes() {
        // cairo writes its entries in the order of first use, in lower case.
        val cairo = "${head}2 beginbfchar\n<44> <0044>\n<65> <0065>\nendbfchar\n\n1 beginbfrange\n<20> <21> <0020>\nendbfrange\n" +
            "1 beginbfrange\n<30> <31> [<0030> <d83dde00>]\nendbfrange\nendcmap"
        val letters = FontForgetting.letters(cairo, 2)!!
        assertEquals(listOf(0x44, 0x65, 0x20, 0x21, 0x30, 0x31), letters.keys.toList())
        assertEquals(listOf("0044", "0065", "0020", "0021", "0030", "D83DDE00"), letters.values.toList())
        assertEquals(
            "One bfchar section in the place of all of them, codes rising",
            "${head}3 beginbfchar\n<20> <0020>\n<31> <D83DDE00>\n<44> <0044>\nendbfchar\nendcmap",
            FontForgetting.withLetters(cairo, 2, sortedMapOf(0x44 to "0044", 0x20 to "0020", 0x31 to "D83DDE00")),
        )
        // A hundred to a section.
        val many = FontForgetting.withLetters(cairo, 4, (1..150).associateWith { "0041" }.toSortedMap())!!
        assertEquals(listOf("100 beginbfchar", "50 beginbfchar"), Regex("\\d+ beginbfchar").findAll(many).map { it.value }.toList())
        assertTrue(many.contains("<0096> <0041>"))
        assertEquals(mapOf(0x0102 to "0041"), FontForgetting.letters("1 begincodespacerange <0000> <FFFF> endcodespacerange\n1 beginbfchar <0102> <0041> endbfchar", 4))

        // Not understood: nothing.
        assertNull("A code space narrower than every code", FontForgetting.letters(cairo.replace("<00> <FF>", "<20> <7E>"), 2))
        assertNull("A code space of the other size", FontForgetting.letters(cairo, 4))
        assertNull("CIDs", FontForgetting.letters("${head}1 begincidrange\n<20> <7E> 1\nendcidrange\n$map", 2))
        assertNull("Codes with no glyph", FontForgetting.letters("${head}1 beginnotdefchar\n<20> 1\nendnotdefchar\n$map", 2))
        assertNull("usecmap", FontForgetting.letters("/Other usecmap\n$map", 2))
        assertNull("A code given twice", FontForgetting.letters("${head}2 beginbfchar\n<41> <0041>\n<41> <0042>\nendbfchar", 2))
        assertNull("A code of another size", FontForgetting.letters("${head}1 beginbfchar\n<0041> <0041>\nendbfchar", 2))
        assertNull("An odd number of digits", FontForgetting.letters("${head}1 beginbfchar\n<41> <041>\nendbfchar", 2))
        assertNull("A range counted past its last byte", FontForgetting.letters("${head}1 beginbfrange\n<10> <14> <00FE>\nendbfrange", 2))
        assertNull("A range listing fewer letters than codes", FontForgetting.letters("${head}1 beginbfrange\n<10> <12> [<0031> <0032>]\nendbfrange", 2))
        assertNull("Something between two sections", FontForgetting.withLetters("${head}1 beginbfchar\n<41> <0041>\nendbfchar\n/X 1 def\n1 beginbfchar\n<42> <0042>\nendbfchar", 2, sortedMapOf(0x41 to "0041")))
        assertNull("A code that needs more digits", FontForgetting.withLetters(map, 2, sortedMapOf(0x141 to "0041")))
    }

    // ---- Glyphs ----

    private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
    private fun u32(b: ByteArray, at: Int) = (u16(b, at).toLong() shl 16) or u16(b, at + 2).toLong()

    private class Writer {
        val out = ByteArrayOutputStream()
        fun w16(vararg values: Int) = values.forEach { out.write(it shr 8); out.write(it) }
        fun w32(vararg values: Long) = values.forEach { w16((it shr 16).toInt() and 0xFFFF, it.toInt() and 0xFFFF) }
        fun bytes(): ByteArray = out.toByteArray()
    }

    /** A simple glyph: one contour, then [size] - 10 bytes of made-up outline marked with [mark]. */
    private fun simple(size: Int, mark: Int) = ByteArray(size).also {
        it[1] = 1
        for (i in 10 until size) it[i] = mark.toByte()
    }

    /** A composite glyph made of [parts]. */
    private fun composite(vararg parts: Int) = Writer().apply {
        w16(0xFFFF, 0, 0, 0, 0)
        parts.forEachIndexed { i, part -> w16(0x0001 or (if (i < parts.lastIndex) 0x0020 else 0), part, 5, 7) }
    }.bytes()

    // Character map subtables, each mapping [chars] (character to glyph) one by one.
    private fun format0(chars: Map<Int, Int>) = Writer().apply {
        w16(0, 262, 0)
        for (c in 0 until 256) out.write(chars[c] ?: 0)
    }.bytes()

    private fun format6(first: Int, chars: Map<Int, Int>) = Writer().apply {
        val last = chars.keys.max()
        w16(6, 10 + 2 * (last - first + 1), 0, first, last - first + 1)
        for (c in first..last) w16(chars[c] ?: 0)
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

    private fun format12(chars: Map<Int, Int>) = Writer().apply {
        w16(12, 0)
        w32(16L + 12 * chars.size, 0, chars.size.toLong())
        chars.toSortedMap().forEach { (c, g) -> w32(c.toLong(), c.toLong(), g.toLong()) }
    }.bytes()

    /** A cmap table of [subtables] (platform, encoding, subtable), a subtable met twice written once. */
    private fun cmap(vararg subtables: Triple<Int, Int, ByteArray>) = Writer().apply {
        val distinct = subtables.map { it.third }.distinct()
        w16(0, subtables.size)
        var offset = 4 + 8 * subtables.size
        val places = distinct.associateWith { bytes -> offset.also { offset += bytes.size } }
        subtables.forEach { (platform, encoding, bytes) ->
            w16(platform, encoding)
            w32(places.getValue(bytes).toLong())
        }
        distinct.forEach { out.write(it) }
    }.bytes()

    /** A font file with [tables], with their checksums. */
    private fun sfnt(tables: Map<String, ByteArray>, version: Long = 0x00010000L): ByteArray {
        val tags = tables.keys.sorted()
        val out = ByteArray(12 + 16 * tags.size + tags.sumOf { (tables.getValue(it).size + 3) / 4 * 4 })
        fun put32(at: Int, v: Long) {
            for (k in 0 until 4) out[at + k] = (v shr (24 - 8 * k)).toByte()
        }
        put32(0, version)
        out[5] = tags.size.toByte()
        var offset = 12 + 16 * tags.size
        var headAt = -1
        tags.forEachIndexed { i, tag ->
            val data = tables.getValue(tag)
            for (k in 0 until 4) out[12 + i * 16 + k] = tag[k].code.toByte()
            put32(12 + i * 16 + 4, TrueTypeSubset.checksum(data, 0, data.size))
            put32(12 + i * 16 + 8, offset.toLong())
            put32(12 + i * 16 + 12, data.size.toLong())
            data.copyInto(out, offset)
            if (tag == "head") headAt = offset
            offset += (data.size + 3) / 4 * 4
        }
        if (headAt >= 0) put32(headAt + 8, (0xB1B0AFBAL - TrueTypeSubset.checksum(out, 0, out.size)) and 0xFFFFFFFFL)
        return out
    }

    /** A font of [glyphs] and the tables a font has besides, [cmap] among them; [more] tables are added, or take the place of those. */
    private fun font(glyphs: List<ByteArray>, cmap: ByteArray, longLoca: Boolean = false, more: Map<String, ByteArray> = emptyMap()): ByteArray {
        val glyf = ByteArrayOutputStream()
        val offsets = ArrayList<Int>()
        for (g in glyphs) {
            offsets += glyf.size()
            glyf.write(g)
            if (g.size % 2 == 1) glyf.write(0)
        }
        offsets += glyf.size()
        val loca = Writer().apply { offsets.forEach { if (longLoca) w32(it.toLong()) else w16(it / 2) } }.bytes()
        val head = ByteArray(54).also { it[51] = if (longLoca) 1 else 0 }
        val maxp = ByteArray(6).also { it[1] = 0x50; it[4] = (glyphs.size shr 8).toByte(); it[5] = glyphs.size.toByte() }
        val post = ByteArray(60).also { it[1] = 2; for (i in 32 until 60) it[i] = 'n'.code.toByte() }
        val tables = mapOf("head" to head, "maxp" to maxp, "loca" to loca, "glyf" to glyf.toByteArray(), "post" to post, "cmap" to cmap, "hmtx" to ByteArray(24) { 3 })
        return sfnt(tables + more)
    }

    /** The font's tables by tag, checking each one's checksum and the whole file's on the way unless [made] elsewhere. */
    private fun tables(font: ByteArray, made: Boolean = false): Map<String, ByteArray> {
        if (!made) assertEquals("The whole file's checksum", 0xB1B0AFBAL, TrueTypeSubset.checksum(font, 0, font.size))
        return (0 until u16(font, 4)).associate { i ->
            val record = 12 + i * 16
            val tag = String(font, record, 4, Charsets.ISO_8859_1)
            val offset = u32(font, record + 8).toInt()
            val data = font.copyOfRange(offset, offset + u32(font, record + 12).toInt())
            if (!made) {
                val sum = TrueTypeSubset.checksum(if (tag == "head") data.copyOf().also { for (k in 8 until 12) it[k] = 0 } else data, 0, data.size)
                assertEquals("$tag checksum", u32(font, record + 4), sum)
                assertEquals("$tag is four-byte aligned", 0, offset % 4)
            }
            tag to data
        }
    }

    /** Each glyph's outline in [font], by its loca table. */
    private fun outlines(font: ByteArray, made: Boolean = false): List<ByteArray> {
        val t = tables(font, made)
        val long = u16(t.getValue("head"), 50) == 1
        val loca = t.getValue("loca")
        val glyf = t.getValue("glyf")
        val count = u16(t.getValue("maxp"), 4)
        val offsets = (0..count).map { if (long) u32(loca, it * 4).toInt() else u16(loca, it * 2) * 2 }
        return (0 until count).map { glyf.copyOfRange(offsets[it], offsets[it + 1]) }
    }

    /** Each subtable of a cmap table: its characters and their glyphs. */
    private fun pairs(cmap: ByteArray): List<Map<Int, Int>> = (0 until u16(cmap, 2)).map { i ->
        FontForgetting.cmapPairs(cmap, u32(cmap, 8 + 8 * i).toInt(), cmap.size)!!.associate { it[0] to it[1] }
    }

    // Glyph 3 (C) is made of glyph 2 (B).
    private val parts = listOf(simple(16, 0x00), simple(24, 0x11), simple(20, 0x22), composite(2), simple(28, 0x44), simple(12, 0x55))
    private val chars = mapOf('A'.code to 1, 'B'.code to 2, 'C'.code to 3, 'D'.code to 4, 'E'.code to 5)
    private val unicode = format4(chars)
    private val fourTables = cmap(
        Triple(0, 3, unicode), Triple(1, 0, format0(chars)), Triple(3, 1, unicode), Triple(3, 10, format12(chars + (0x1F600 to 4))),
    )

    @Test fun blankedGlyphsLoseTheirOutlinesAndKeepTheirNumbers() {
        for (longLoca in listOf(false, true)) {
            val original = font(parts, fourTables, longLoca)
            val blanked = FontForgetting.blankGlyphs(original, setOf(3), { true })!!
            val kept = outlines(blanked)
            assertEquals("Still six glyphs", parts.size, kept.size)
            for (gid in listOf(0, 2, 3)) assertArrayEquals("Glyph $gid stays", parts[gid], kept[gid].copyOf(parts[gid].size))
            for (gid in listOf(1, 4, 5)) assertEquals("Glyph $gid is blank", 0, kept[gid].size)
            // Without characters to drop, the other tables are as they were, but for the glyph names.
            val before = tables(original)
            val after = tables(blanked)
            assertEquals(before.keys, after.keys)
            for (tag in before.keys - setOf("glyf", "loca", "head", "post")) assertArrayEquals(tag, before.getValue(tag), after.getValue(tag))
            assertArrayEquals("head, but for its checksum", before.getValue("head").copyOf(8), after.getValue("head").copyOf(8))
            assertEquals("The glyph names go, whatever kind of font it is", 32, after.getValue("post").size)
            assertEquals(0x00030000L, u32(after.getValue("post"), 0))
            assertArrayEquals("The rest of the post table stays", before.getValue("post").copyOfRange(4, 32), after.getValue("post").copyOfRange(4, 32))
        }
        val original = font(parts, fourTables)
        assertSame("Nothing to blank: the program itself", original, FontForgetting.blankGlyphs(original, setOf(1, 2, 3, 4, 5), { true }))
        assertSame(original, FontForgetting.blankGlyphs(original, emptySet(), { false }))
        // A post table that names no glyph already stays as it is.
        val nameless = font(parts, fourTables, more = mapOf("post" to ByteArray(32).also { it[1] = 3; it[9] = 7 }))
        assertArrayEquals(tables(nameless).getValue("post"), tables(FontForgetting.blankGlyphs(nameless, setOf(3), { true })!!).getValue("post"))
    }

    /** A hhea or vhea table saying the first [full] glyphs have a width of their own. */
    private fun metricsHeader(full: Int) = ByteArray(36).also { it[1] = 1; it[34] = (full shr 8).toByte(); it[35] = full.toByte() }

    /** A hmtx or vmtx table for six glyphs, the first [full] with a width (100 + glyph) and a bearing (10 + glyph), the rest with a bearing. */
    private fun metrics(full: Int) = Writer().apply { for (gid in 0 until 6) if (gid < full) w16(100 + gid, 10 + gid) else w16(10 + gid) }.bytes()

    /** What a table made by [metrics] says of each of the six glyphs: its own width (null past the full entries) and its bearing. */
    private fun metricsOf(table: ByteArray, full: Int) = (0 until 6).map { gid ->
        if (gid < full) u16(table, 4 * gid) to u16(table, 4 * gid + 2) else null to u16(table, 4 * full + 2 * (gid - full))
    }

    @Test fun blankedGlyphsLoseTheirWidthsToo() {
        // Glyph 3 is needed and made of glyph 2: glyphs 1, 4 and 5 are blanked.
        fun cut(more: Map<String, ByteArray>) = tables(FontForgetting.blankGlyphs(font(parts, fourTables, more = more), setOf(3), { true })!!)
        fun kept(gid: Int) = 100 + gid to 10 + gid
        // Every glyph with a width of its own.
        assertEquals(
            listOf(kept(0), 0 to 0, kept(2), kept(3), 0 to 0, 0 to 0),
            metricsOf(cut(mapOf("hhea" to metricsHeader(6), "hmtx" to metrics(6))).getValue("hmtx"), 6),
        )
        // Glyphs 4 and 5 take glyph 3's width, which stays with it: they lose their bearings.
        assertEquals(
            listOf(kept(0), 0 to 0, kept(2), kept(3), null to 0, null to 0),
            metricsOf(cut(mapOf("hhea" to metricsHeader(4), "hmtx" to metrics(4))).getValue("hmtx"), 4),
        )
        // Glyph 1's width is also that of glyphs 2 and 3, which stay: only its bearing goes.
        assertEquals(
            listOf(kept(0), 101 to 0, null to 12, null to 13, null to 0, null to 0),
            metricsOf(cut(mapOf("hhea" to metricsHeader(2), "hmtx" to metrics(2))).getValue("hmtx"), 2),
        )
        // Glyph 4's width is also glyph 5's, and both are blanked: it goes.
        assertEquals(
            listOf(kept(0), 0 to 0, kept(2), kept(3), 0 to 0, null to 0),
            metricsOf(cut(mapOf("hhea" to metricsHeader(5), "hmtx" to metrics(5))).getValue("hmtx"), 5),
        )
        // The same for the heights of a font set top to bottom, counted by its own header.
        val both = cut(mapOf("hhea" to metricsHeader(6), "hmtx" to metrics(6), "vhea" to metricsHeader(2), "vmtx" to metrics(2)))
        assertEquals(listOf(kept(0), 0 to 0, kept(2), kept(3), 0 to 0, 0 to 0), metricsOf(both.getValue("hmtx"), 6))
        assertEquals(listOf(kept(0), 101 to 0, null to 12, null to 13, null to 0, null to 0), metricsOf(both.getValue("vmtx"), 2))

        // The widths at set sizes: two records of eight bytes, a size and the widest width, then a width for each glyph.
        val hdmx = Writer().apply {
            w16(0, 2)
            w32(8)
            for (size in listOf(9, 12)) for (b in listOf(size, 77, 20, 21, 22, 23, 24, 25)) out.write(b)
        }.bytes()
        val ltsh = Writer().apply { w16(0, 6); for (gid in 0 until 6) out.write(50 + gid) }.bytes()
        val sizes = cut(mapOf("hdmx" to hdmx, "LTSH" to ltsh))
        assertEquals(listOf(0, 0, 0, 2, 0, 0, 0, 8, 9, 77, 20, 0, 22, 23, 0, 0, 12, 77, 20, 0, 22, 23, 0, 0), sizes.getValue("hdmx").map { it.toInt() })
        assertEquals(listOf(0, 0, 0, 6, 50, 0, 52, 53, 0, 0), sizes.getValue("LTSH").map { it.toInt() })

        // A table that isn't as long as its header says, or that counts other glyphs, stays: the glyphs are blanked all the same.
        val odd = mapOf(
            "hhea" to metricsHeader(6), "hmtx" to metrics(5), "vhea" to metricsHeader(7), "vmtx" to metrics(6),
            "hdmx" to hdmx.copyOf().also { it[7] = 7 }, "LTSH" to ltsh.copyOf().also { it[3] = 5 },
        )
        val left = FontForgetting.blankGlyphs(font(parts, fourTables, more = odd), setOf(3), { true })!!
        for ((tag, table) in odd) assertArrayEquals(tag, table, tables(left).getValue(tag))
        assertEquals(listOf(false, true, false, false, true, true), outlines(left).map { it.isEmpty() })
        // Without the table that counts the widths, they stay.
        assertArrayEquals(metrics(6), cut(mapOf("hmtx" to metrics(6))).getValue("hmtx"))
    }

    @Test fun aHollowGlyphLosesItsOutlineAndCharactersButKeepsItsWidth() {
        val more = mapOf("hhea" to metricsHeader(6), "hmtx" to metrics(6))
        // Glyph 1 (A) is hollow, glyph 3 (C, made of glyph 2) is needed, glyphs 4 and 5 are blanked.
        val cut = FontForgetting.blankGlyphs(font(parts, fourTables, more = more), setOf(3), { it >= 4 }, names = true, hollow = { it == 1 })!!
        val outline = outlines(cut)
        assertEquals("Glyph 1 has no outline", 0, outline[1].size)
        assertArrayEquals(parts[2], outline[2].copyOf(parts[2].size))
        assertArrayEquals(parts[3], outline[3].copyOf(parts[3].size))
        assertEquals(0, outline[4].size)
        assertEquals(0, outline[5].size)
        // Its width and bearing stay, the blanked glyphs' go.
        fun kept(gid: Int) = 100 + gid to 10 + gid
        assertEquals(listOf(kept(0), kept(1), kept(2), kept(3), 0 to 0, 0 to 0), metricsOf(tables(cut).getValue("hmtx"), 6))
        // Its character goes with the others'.
        val left = mapOf('B'.code to 2, 'C'.code to 3)
        assertEquals(listOf(left, left, left, left), pairs(tables(cut).getValue("cmap")))
        assertEquals("The glyph names go", 32, tables(cut).getValue("post").size)
        // A hollow glyph that stays for another reason is left whole: needed, or a part of one that is.
        val needed = FontForgetting.blankGlyphs(font(parts, fourTables, more = more), setOf(3, 1), { it >= 4 }, names = true, hollow = { it == 1 })!!
        assertArrayEquals(parts[1], outlines(needed)[1].copyOf(parts[1].size))
        val part = FontForgetting.blankGlyphs(font(parts, fourTables, more = more), setOf(3), { it >= 4 }, names = true, hollow = { it == 2 })!!
        assertArrayEquals("Glyph 2 is a part of glyph 3", parts[2], outlines(part)[2].copyOf(parts[2].size))
        // A one-byte font's table of characters, which its codes go through, is left as it is.
        val simple = FontForgetting.blankGlyphs(font(parts, fourTables, more = more), setOf(3), { it >= 4 }, hollow = { it == 1 })!!
        assertEquals(pairs(fourTables), pairs(tables(simple).getValue("cmap")))
        assertEquals(0, outlines(simple)[1].size)
        // A glyph without an outline is nothing to hollow: the program is as it was.
        val empty = listOf(simple(16, 0x00), ByteArray(0), simple(20, 0x22))
        val same = font(empty, cmap(Triple(1, 0, format0(mapOf(65 to 1, 66 to 2)))))
        assertSame(same, FontForgetting.blankGlyphs(same, setOf(2), { false }, hollow = { it == 1 }))
    }

    @Test fun aCompositeFontsProgramLosesTheBlankedGlyphsCharactersAndNames() {
        val blanked = FontForgetting.blankGlyphs(font(parts, fourTables), setOf(3), { it != 5 }, names = true)!!
        assertEquals("E's glyph wasn't to be blanked", parts[5].size, outlines(blanked)[5].size)
        val t = tables(blanked)
        val left = mapOf('B'.code to 2, 'C'.code to 3, 'E'.code to 5)
        assertEquals("Each subtable keeps the characters of the glyphs left", listOf(left, left, left, left), pairs(t.getValue("cmap")))
        // The two records that shared a subtable still do.
        val cmap = t.getValue("cmap")
        assertEquals(u32(cmap, 8), u32(cmap, 8 + 16))
        assertEquals("The glyph names go", 32, t.getValue("post").size)
        assertEquals(0x00030000L, u32(t.getValue("post"), 0))
        // A format 6 subtable starting further on.
        val mac = cmap(Triple(1, 0, format6('A'.code, chars)))
        val cut = tables(FontForgetting.blankGlyphs(font(parts, mac), setOf(3), { true }, names = true)!!).getValue("cmap")
        assertEquals(listOf(mapOf('B'.code to 2, 'C'.code to 3)), pairs(cut))
        // A subtable in a form this doesn't read: the table stays, the glyphs are blanked all the same.
        val odd = cmap(Triple(3, 1, unicode), Triple(0, 5, Writer().apply { w16(14); w32(10, 0) }.bytes()))
        val withOdd = FontForgetting.blankGlyphs(font(parts, odd), setOf(3), { true }, names = true)!!
        assertArrayEquals(odd, tables(withOdd).getValue("cmap"))
        assertEquals(0, outlines(withOdd)[1].size)
    }

    @Test fun programsThatArentFullyUnderstoodAreLeftAlone() {
        val font = font(parts, fourTables)
        val cff = sfnt(mapOf("CFF " to ByteArray(100) { 1 }, "head" to ByteArray(54)), version = 0x4F54544FL)
        assertNull("PostScript outlines", FontForgetting.blankGlyphs(cff, emptySet(), { true }))
        assertNull("A collection", FontForgetting.blankGlyphs("ttcf".toByteArray() + ByteArray(40), emptySet(), { true }))
        assertNull("Cut short", FontForgetting.blankGlyphs(font.copyOf(font.size / 3), emptySet(), { true }))
        assertNull("A glyph to keep the font hasn't", FontForgetting.blankGlyphs(font, setOf(6), { true }))
        assertNull("A composite glyph made of one it hasn't", FontForgetting.blankGlyphs(font(parts + listOf(composite(40)), fourTables), setOf(6), { true }))
        val random = Random(7)
        repeat(300) {
            val noise = font.copyOf().also { b -> repeat(20) { b[random.nextInt(b.size)] = random.nextInt(256).toByte() } }
            FontForgetting.blankGlyphs(noise, setOf(3), { true }, names = true)
        }
    }

    @Test fun aOneByteFontsCodesAreItsLoneMacTables() {
        val mac = FontForgetting.symbolicGlyphs(font(parts, cmap(Triple(1, 0, format0(chars)))))!!
        assertEquals(3, mac['C'.code])
        assertEquals(0, mac['Z'.code])
        assertEquals(5, FontForgetting.symbolicGlyphs(font(parts, cmap(Triple(1, 0, format6('A'.code, chars)))))!!['E'.code])
        // Another table beside it, or another table alone: viewers may look codes up there.
        assertNull(FontForgetting.symbolicGlyphs(font(parts, cmap(Triple(1, 0, format0(chars)), Triple(3, 0, unicode)))))
        assertNull(FontForgetting.symbolicGlyphs(font(parts, cmap(Triple(3, 1, unicode)))))
    }

    /** A TrueType font of the computer's, where there is one: Arial on Windows and macOS, DejaVu Sans on Linux. */
    private fun systemFont(): ByteArray? = listOf(
        "C:/Windows/Fonts/arial.ttf", "/System/Library/Fonts/Supplemental/Arial.ttf", "/Library/Fonts/Arial.ttf",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", "/usr/share/fonts/TTF/DejaVuSans.ttf",
    ).map(::File).firstOrNull { it.isFile }?.readBytes()

    /** The glyphs [outline] (a composite glyph's) is made of. */
    private fun components(outline: ByteArray): List<Int> {
        if (outline.size < 10 || outline[0] >= 0) return emptyList()
        val out = ArrayList<Int>()
        var at = 10
        do {
            val flags = u16(outline, at)
            out += u16(outline, at + 2)
            at += 4 + (if (flags and 1 != 0) 4 else 2) + (if (flags and 8 != 0) 2 else if (flags and 0x40 != 0) 4 else if (flags and 0x80 != 0) 8 else 0)
        } while (flags and 0x20 != 0)
        return out
    }

    @Test fun aRealFontKeepsAllButTheGlyphsBlanked() {
        val original = systemFont()
        assumeTrue("No TrueType font at hand", original != null)
        original!!
        val before = tables(original, made = true)
        val cmap = before.getValue("cmap")
        val subtables = (0 until u16(cmap, 2)).map { FontForgetting.cmapPairs(cmap, u32(cmap, 8 + 8 * it).toInt(), cmap.size) }
        val unicode = subtables.filterNotNull().maxBy { it.size }.associate { it[0] to it[1] }
        val needed = "gnome".map { unicode.getValue(it.code) }.toSet()
        val dropped = "Wolfgang Tifflinger".map { unicode.getValue(it.code) }.toSet() - needed
        val blanked = FontForgetting.blankGlyphs(original, needed, { it in dropped }, names = true)
        assertNotNull(blanked)
        val after = tables(blanked!!)
        assertEquals(before.keys, after.keys)
        val perGlyph = setOf("hmtx", "vmtx", "hdmx", "LTSH")
        for (tag in before.keys - setOf("glyf", "loca", "head", "cmap", "post") - perGlyph) assertArrayEquals(tag, before.getValue(tag), after.getValue(tag))
        val was = outlines(original, made = true)
        val now = outlines(blanked)
        assertEquals(was.size, now.size)
        // What the glyphs kept are made of stays too.
        val kept = HashSet<Int>()
        val pending = ArrayDeque(needed + 0)
        while (pending.isNotEmpty()) pending.removeLast().let { if (kept.add(it)) pending += components(was[it]) }
        val gone = dropped.filter { was[it].isNotEmpty() && it !in kept }.toSet()
        assertTrue("Something to blank", gone.isNotEmpty())
        for (gid in was.indices) {
            if (gid in gone) assertEquals("Glyph $gid is blank", 0, now[gid].size)
            else assertArrayEquals("Glyph $gid stays", was[gid], now[gid].copyOf(was[gid].size))
        }
        // The characters of the glyphs blanked go, every other stays where it led; a table in a form
        // this doesn't read stays whole.
        if (subtables.any { it == null }) {
            assertArrayEquals(cmap, after.getValue("cmap"))
        } else {
            assertEquals(subtables.map { sub -> sub!!.associate { it[0] to it[1] }.filterValues { it !in gone } }, pairs(after.getValue("cmap")))
        }
        assertEquals(0x00030000L, u32(after.getValue("post"), 0))
        // The widths: those of the glyphs blanked are 0, every other is as it was.
        val full = u16(before.getValue("hhea"), 34)
        val widths = before.getValue("hmtx").copyOf()
        val shared = (full until was.size).any { it !in gone }
        for (gid in gone) {
            if (gid >= full) {
                widths[4 * full + 2 * (gid - full)] = 0
                widths[4 * full + 2 * (gid - full) + 1] = 0
            } else {
                for (k in (if (gid == full - 1 && shared) 2 else 0) until 4) widths[4 * gid + k] = 0
            }
        }
        assertFalse("Some width goes", widths.contentEquals(before.getValue("hmtx")))
        assertArrayEquals(widths, after.getValue("hmtx"))
        for (tag in perGlyph - "hmtx") assertEquals(tag, before[tag]?.size, after[tag]?.size)
    }
}
