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

class Type1ForgettingTest {
    // ---- Writing a font: every byte of it is made here ----

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    private fun text(b: ByteArray) = String(b, Charsets.ISO_8859_1)
    private fun latin(s: String) = s.toByteArray(Charsets.ISO_8859_1)

    /** The format's way of hiding bytes, here written out on its own: each byte mixed with a key that the bytes before it turn. */
    private fun encrypt(plain: ByteArray, key: Int): ByteArray {
        var r = key
        return ByteArray(plain.size) { i ->
            val c = (plain[i].toInt() and 0xFF) xor (r shr 8)
            r = ((c + r) * 52845 + 22719) and 0xFFFF
            c.toByte()
        }
    }

    private fun decrypt(cipher: ByteArray, key: Int): ByteArray {
        var r = key
        return ByteArray(cipher.size) { i ->
            val c = cipher[i].toInt() and 0xFF
            val plain = c xor (r shr 8)
            r = ((c + r) * 52845 + 22719) and 0xFFFF
            plain.toByte()
        }
    }

    /** A number of an outline: one byte for a small one. */
    private fun number(value: Int) = bytes(value + 139)

    // Operators of outlines: the width first (hsbw), then lines.
    private val start = number(0) + number(100) + bytes(13)
    private val end = bytes(14)

    /** An outline of its own: one line, which only the glyph [n] draws. */
    private fun outline(n: Int) = start + number(n) + number(0) + bytes(21) + number(50) + number(n) + bytes(5, 9) + end

    /** The outline of a letter put together from the glyphs with the codes [letter] and [accent] of StandardEncoding. */
    private fun joined(letter: Int, accent: Int) = start + number(0) + number(0) + number(0) + bytes(255, 0, 0, 0, letter) + bytes(255, 0, 0, 0, accent) + bytes(12, 6)

    private val loop = "0 1 255 {1 index exch /.notdef put} for\n"

    /** An encoding of the font's own: a list of 256 names, filled with .notdef first ([filled]), then a name for each of the [codes]. */
    private fun list(codes: Map<Int, String>, filled: Boolean = true) =
        "/Encoding 256 array\n" + (if (filled) loop else "") + codes.entries.joinToString("") { (code, name) -> "dup $code /$name put\n" } + "readonly def\n"

    private val trailer = latin("\n" + ("0".repeat(64) + "\n").repeat(8) + "cleartomark\n")

    /** A font made here: its [bytes], the lengths of its first two parts, and each glyph's outline as the encrypted part holds it. */
    private class Made(val bytes: ByteArray, val length1: Int, val length2: Int, val outlines: Map<String, ByteArray>)

    /**
     * A font with the outlines [glyphs] by their names. Its clear text gives the [encoding]. In
     * the encrypted part, outlines are read by the word [reads] and stored by [stores]; [lead]
     * bytes that mean nothing lead each (-1: outlines aren't encrypted, null: four, unsaid), the
     * subroutines are [subrs], and the dictionary of glyphs says it has [size] entries. With [hex]
     * the encrypted part is written as hex digits.
     */
    private fun font(
        glyphs: Map<String, ByteArray>, encoding: String = "/Encoding StandardEncoding def\n", reads: String = "RD", stores: String = "ND", lead: Int? = null,
        subrs: List<ByteArray> = emptyList(), size: Int = glyphs.size, hex: Boolean = false, more: String = "",
    ): Made {
        val clear = "%!PS-AdobeFont-1.0: Made 001.000\n11 dict begin\n/FontName /Made def\n/PaintType 0 def\n$encoding" + "currentdict end\ncurrentfile eexec\n"
        fun hidden(outline: ByteArray) = if (lead == -1) outline else encrypt(ByteArray(lead ?: 4) { 7 } + outline, 4330)
        val outlines = glyphs.mapValues { hidden(it.value) }
        val plain = ByteArrayOutputStream()
        fun write(s: String) = plain.write(latin(s))
        // Four bytes that mean nothing lead the encrypted part.
        plain.write(bytes(1, 2, 3, 4))
        write("dup /Private 8 dict dup begin\n/$reads {string currentfile exch readstring pop} executeonly def\n/$stores {noaccess def} executeonly def\n/NP {noaccess put} executeonly def\n")
        if (lead != null) write("/lenIV $lead def\n")
        write("/Subrs ${subrs.size} array\n")
        subrs.forEachIndexed { i, subr ->
            val data = hidden(subr)
            write("dup $i ${data.size} $reads ")
            plain.write(data)
            write(" NP\n")
        }
        write("$stores\n2 index /CharStrings $size dict dup begin\n")
        for ((name, data) in outlines) {
            write("/$name ${data.size} $reads ")
            plain.write(data)
            write(" $stores\n")
        }
        write("end\nend\nreadonly put\n${more}noaccess put\ndup /FontName get exch definefont pop\nmark currentfile closefile\n")
        var cipher = encrypt(plain.toByteArray(), 55665)
        if (hex) cipher = latin(cipher.joinToString("") { "%02x".format(it.toInt() and 0xFF) }.chunked(64).joinToString("\n") + "\n")
        return Made(latin(clear) + cipher + trailer, clear.length, cipher.size, outlines)
    }

    private val four = linkedMapOf(".notdef" to start + end, "A" to outline(1), "B" to outline(2), "C" to outline(3))
    private val abc = mapOf(65 to "A", 66 to "B", 67 to "C")

    private fun cut(font: Made, needed: Set<String>, drop: (String) -> Boolean = { true }) = Type1Forgetting.dropGlyphs(font.bytes, font.length1, font.length2, needed, drop)

    private fun clear(cut: Type1Forgetting.Cut) = text(cut.program.copyOf(cut.length1))

    /** The encrypted part of [cut], decrypted, after its four leading bytes. */
    private fun plain(cut: Type1Forgetting.Cut) = decrypt(cut.program.copyOfRange(cut.length1, cut.length1 + cut.length2), 55665).let { it.copyOfRange(4, it.size) }

    private fun names(cut: Type1Forgetting.Cut) = Type1Forgetting.read(cut.program, cut.length1, cut.length2)!!.names

    /** Whether [data] has the glyph [name] with the outline [outline], byte for byte. */
    private fun holds(data: ByteArray, name: String, outline: ByteArray, reads: String = "RD") = text(data).contains("/$name ${outline.size} $reads " + text(outline))

    // ---- Reading ----

    @Test fun whatAFontSaysOfItsGlyphsIsRead() {
        val own = font(four, list(abc))
        val info = Type1Forgetting.read(own.bytes, own.length1, own.length2)!!
        assertEquals(listOf(".notdef", "A", "B", "C"), info.names)
        assertEquals(listOf("A", "B", "C", null), (65..68).map { info.codes!![it] })
        assertNull(info.codes!![0])
        // StandardEncoding, named, is spelled out.
        val standard = font(four)
        val codes = Type1Forgetting.read(standard.bytes, standard.length1, standard.length2)!!.codes!!
        assertEquals("A", codes[65])
        assertEquals("space", codes[32])
        assertEquals("germandbls", codes[251])
        assertNull(codes[0])
        // An encoding written any other way isn't read: the glyphs still are.
        val other = font(four, "/Encoding [ /A /B /C ] def\n")
        val unread = Type1Forgetting.read(other.bytes, other.length1, other.length2)!!
        assertNull(unread.codes)
        assertEquals(4, unread.names.size)
    }

    // ---- Dropping ----

    @Test fun droppedGlyphsLeaveWithTheirNamesAndTheirCodes() {
        val font = font(four, list(abc))
        val cut = cut(font, setOf("A"))!!
        assertTrue(cut.namesHidden)
        assertEquals(listOf(".notdef", "A"), names(cut))
        // The three parts: the clear text without two lines, the encrypted part without two glyphs, the trailer as it was.
        assertEquals(cut.program.size, cut.length1 + cut.length2 + cut.length3)
        assertEquals(text(font.bytes.copyOf(font.length1)).replace("dup 66 /B put\n", "").replace("dup 67 /C put\n", ""), clear(cut))
        assertEquals(trailer.size, cut.length3)
        assertArrayEquals(trailer, cut.program.copyOfRange(cut.length1 + cut.length2, cut.program.size))
        val plain = plain(cut)
        assertTrue(text(plain).contains("/CharStrings 2 dict dup begin\n/.notdef "))
        assertTrue(holds(plain, ".notdef", font.outlines.getValue(".notdef")))
        assertTrue(holds(plain, "A", font.outlines.getValue("A")))
        assertFalse(text(plain).contains("/B "))
        assertFalse(text(plain).contains("/C "))
        // The rest of the encrypted part is what it was.
        val before = text(decrypt(font.bytes.copyOfRange(font.length1, font.length1 + font.length2), 55665).let { it.copyOfRange(4, it.size) })
        val b = "/B ${font.outlines.getValue("B").size} RD " + text(font.outlines.getValue("B")) + " ND\n"
        val c = "/C ${font.outlines.getValue("C").size} RD " + text(font.outlines.getValue("C")) + " ND\n"
        assertEquals(before.replace(b, "").replace(c, "").replace("/CharStrings 4 dict", "/CharStrings 2 dict"), text(plain))
        val info = Type1Forgetting.read(cut.program, cut.length1, cut.length2)!!
        assertEquals(listOf("A", null, null), (65..67).map { info.codes!![it] })
    }

    @Test fun aGlyphInTheMiddleCanGoAndOneNotAskedForCanStay() {
        val font = font(four, list(abc))
        val cut = cut(font, setOf("C")) { it == "A" }!!
        assertEquals(listOf(".notdef", "B", "C"), names(cut))
        assertTrue(holds(plain(cut), "B", font.outlines.getValue("B")) && holds(plain(cut), "C", font.outlines.getValue("C")))
        assertTrue(clear(cut).contains("dup 66 /B put\ndup 67 /C put\n"))
        assertFalse(clear(cut).contains("/A"))
        // .notdef stays whatever is asked.
        assertEquals(listOf(".notdef"), names(cut(font, emptySet())!!))
    }

    @Test fun nothingToDropGivesTheProgramItself() {
        val font = font(four, list(abc))
        val all = cut(font, setOf("A", "B", "C"))!!
        assertSame(font.bytes, all.program)
        assertEquals(listOf(font.length1, font.length2, trailer.size), listOf(all.length1, all.length2, all.length3))
        assertTrue(all.namesHidden)
        assertSame(font.bytes, cut(font, emptySet()) { false }!!.program)
        // A name the font hasn't is nothing to keep, and nothing to stumble on.
        assertEquals(listOf(".notdef", "A"), names(cut(font, setOf("A", "Z"))!!))
    }

    @Test fun anEncodingThatIsntFilledFirstKeepsAnEntryForTheCode() {
        val font = font(four, list(abc, filled = false))
        val cut = cut(font, setOf("A"))!!
        assertTrue(cut.namesHidden)
        assertTrue(clear(cut).contains("/Encoding 256 array\ndup 65 /A put\ndup 66 /.notdef put\ndup 67 /.notdef put\nreadonly def\n"))
        assertEquals(listOf(".notdef", "A"), names(cut))
        val info = Type1Forgetting.read(cut.program, cut.length1, cut.length2)!!
        assertEquals(listOf("A", null, null), (65..67).map { info.codes!![it] })
    }

    @Test fun aNamedEncodingStaysAsItIs() {
        val font = font(four)
        val cut = cut(font, setOf("B"))!!
        assertTrue(cut.namesHidden)
        assertEquals(font.length1, cut.length1)
        assertArrayEquals(font.bytes.copyOf(font.length1), cut.program.copyOf(cut.length1))
        assertEquals(listOf(".notdef", "B"), names(cut))
    }

    @Test fun anEncodingThatIsntReadIsLeftAndTheResultSaysSo() {
        val font = font(four, "/Encoding [ /A /B /C ] def\n")
        val cut = cut(font, setOf("A"))!!
        assertEquals(listOf(".notdef", "A"), names(cut))
        assertFalse(cut.namesHidden)
        assertArrayEquals(font.bytes.copyOf(font.length1), cut.program.copyOf(cut.length1))
        // With no dropped glyph named in it, nothing is left to hide.
        assertTrue(cut(font, setOf("A", "B", "C", "D"))!!.namesHidden)
        assertTrue(cut(font(four + ("D" to outline(4)), "/Encoding [ /A /B /C ] def\n"), setOf("A", "B", "C"))!!.namesHidden)
    }

    @Test fun thePartsOfAnAccentedLetterStayWithIt() {
        val glyphs = linkedMapOf(".notdef" to start + end, "A" to outline(1), "acute" to outline(2), "Aacute" to joined(65, 194), "B" to outline(4))
        val font = font(glyphs)
        assertEquals(listOf(".notdef", "A", "acute", "Aacute"), names(cut(font, setOf("Aacute"))!!))
        // Not needed, the letter goes, and its parts with it.
        assertEquals(listOf(".notdef", "B"), names(cut(font, setOf("B"))!!))
        // Left in the font unasked, it doesn't hold its parts.
        assertEquals(listOf(".notdef", "Aacute", "B"), names(cut(font, setOf("B")) { it != "Aacute" }!!))
        // A part named by a code StandardEncoding has no glyph for: the letter isn't understood.
        assertNull(cut(font(glyphs + ("Aacute" to joined(65, 0))), setOf("Aacute")))
        assertNotNull(cut(font(glyphs + ("Aacute" to joined(65, 0))), setOf("B")))
        // A subroutine that puts glyphs together: no telling who calls it.
        assertNull(cut(font(glyphs, subrs = listOf(joined(65, 194))), setOf("B")))
    }

    @Test fun theSizeOfTheDictionaryIsCountedAgain() {
        // A dictionary with room for ten keeps room for the eight it could still hold.
        assertTrue(text(plain(cut(font(four, size = 10), setOf("A"))!!)).contains("/CharStrings 8 dict dup begin\n"))
        // One that says fewer than it has says how many it has now.
        assertTrue(text(plain(cut(font(four, size = 1), setOf("A"))!!)).contains("/CharStrings 2 dict dup begin\n"))
    }

    @Test fun everyWayOfWritingTheEncryptedPartIsRead() {
        val subrs = listOf(bytes(11), number(3) + number(4) + bytes(5, 11))
        for (lead in listOf(null, 4, 0, 1, -1)) for ((reads, stores) in listOf("RD" to "ND", "-|" to "|-", "R" to "E")) {
            val font = font(four, list(abc), reads, stores, lead, subrs)
            val cut = cut(font, setOf("B"))!!
            val plain = plain(cut)
            assertEquals("lead $lead, $reads", listOf(".notdef", "B"), names(cut))
            assertTrue(holds(plain, "B", font.outlines.getValue("B"), reads))
            assertFalse(text(plain).contains("/A "))
            // The subroutines stay, byte for byte.
            val before = text(decrypt(font.bytes.copyOfRange(font.length1, font.length1 + font.length2), 55665))
            assertEquals(before.substringBefore("/CharStrings").drop(4), text(plain).substringBefore("/CharStrings"))
        }
    }

    @Test fun hexDigitsAreReadAndBytesWritten() {
        val binary = font(four, list(abc))
        val hex = font(four, list(abc), hex = true)
        assertTrue(hex.length2 > 2 * binary.length2)
        assertEquals(listOf(".notdef", "A", "B", "C"), Type1Forgetting.read(hex.bytes, hex.length1, hex.length2)!!.names)
        val cut = cut(hex, setOf("A"))!!
        val same = cut(binary, setOf("A"))!!
        assertArrayEquals(same.program, cut.program)
        assertEquals(listOf(same.length1, same.length2, same.length3), listOf(cut.length1, cut.length2, cut.length3))
    }

    // ---- What isn't understood ----

    @Test fun programsThatArentFullyUnderstoodAreLeftAlone() {
        val font = font(four, list(abc))
        fun gives(program: ByteArray, length1: Int = font.length1, length2: Int = font.length2, needed: Set<String> = setOf("A")) =
            Type1Forgetting.dropGlyphs(program, length1, length2, needed) { true }
        assertNotNull(gives(font.bytes))
        assertNull("The parts of a .pfb file", gives(bytes(0x80, 1, 0, 0, 0, 0) + font.bytes))
        assertNull("The parts of a .pfb file", Type1Forgetting.read(bytes(0x80, 1, 0, 0, 0, 0) + font.bytes, font.length1, font.length2))
        assertNull("A first part that doesn't end where the font hands over", gives(font.bytes, font.length1 - 3, font.length2 + 3))
        assertNull("A first part that ends within the second", gives(font.bytes, font.length1 + 3, font.length2 - 3))
        assertNull("Parts longer than the program", gives(font.bytes, font.length1, font.bytes.size))
        assertNull("No lengths", gives(font.bytes, 0, 0))
        assertNull("A second part cut short", gives(font.bytes, font.length1, font.length2 / 2))
        assertNull("Nothing", gives(ByteArray(0)))
        // Two dictionaries of glyphs.
        val twice = font(four, more = "2 index /CharStrings 1 dict dup begin\n/.notdef 1 RD x ND\nend\n")
        assertNull("Two dictionaries of glyphs", gives(twice.bytes, twice.length1, twice.length2))
        // A needed glyph whose outline ends within a number.
        val torn = font(four + ("A" to start + bytes(255, 0)))
        assertNull("A needed outline cut short", gives(torn.bytes, torn.length1, torn.length2))
        assertNotNull(gives(torn.bytes, torn.length1, torn.length2, setOf("B")))
        // An encoding given twice: there is no telling which holds, so neither is touched.
        val two = font(four, list(abc) + list(abc))
        assertNull(Type1Forgetting.read(two.bytes, two.length1, two.length2)!!.codes)
        assertFalse(gives(two.bytes, two.length1, two.length2)!!.namesHidden)
    }

    @Test fun damagedProgramsGiveNullOrAProgramThatReads() {
        val subrs = listOf(bytes(11))
        val fonts = listOf(font(four, list(abc), subrs = subrs), font(four, hex = true), font(four, list(abc, filled = false), "-|", "|-", 0, subrs))
        val random = Random(5)
        for (font in fonts) {
            fun tried(program: ByteArray, length1: Int, length2: Int) {
                Type1Forgetting.read(program, length1, length2)
                val needed = listOf("A", "B", "C").filter { random.nextBoolean() }
                val cut = Type1Forgetting.dropGlyphs(program, length1, length2, needed) { random.nextBoolean() } ?: return
                assertEquals(cut.program.size, cut.length1 + cut.length2 + cut.length3)
                assertNotNull(Type1Forgetting.read(cut.program, cut.length1, cut.length2))
            }
            // Cut short at every byte, with the lengths it had and with what is left of them.
            for (size in 0 until font.bytes.size) {
                tried(font.bytes.copyOf(size), font.length1, font.length2)
                tried(font.bytes.copyOf(size), minOf(size, font.length1), minOf(size - minOf(size, font.length1), font.length2))
            }
            // A few bytes of noise, in the file and in its decrypted text; lengths that are off.
            repeat(1500) {
                tried(font.bytes.copyOf().also { b -> repeat(1 + random.nextInt(4)) { b[random.nextInt(b.size)] = random.nextInt(256).toByte() } }, font.length1, font.length2)
                tried(font.bytes, font.length1 + random.nextInt(-8, 8), font.length2 + random.nextInt(-40, 40))
            }
        }
    }
}
