package io.github.nath_goa.usugami

import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.fontbox.ttf.TTFParser
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDFontFactory
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.github.nath_goa.usugami.core.Type1Forgetting
import io.github.nath_goa.usugami.data.FontCleanup
import io.github.nath_goa.usugami.data.XObjectCleanup
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap

/**
 * FontCleanup: fonts forget the letters only the pages that go showed (their /ToUnicode map, their
 * widths and names, their glyphs where a code leads to its glyph beyond doubt), while every page
 * that stays looks and copies out as before; fonts not fully understood, and the fonts a page that
 * stays and can't be read can reach, are left whole. The PDFs are made here with PDFBox, but for the
 * assets: libreoffice-letter.pdf (LibreOffice Writer's own: page 1 says 山田太郎 様, page 2 太郎), the two
 * libreoffice-emoji PDFs (LibreOffice for Windows 26.8.3's own, with Noto Color Emoji), and the five
 * split-subsets PDFs (written by a script: two or three subsets of one face, no font program).
 */
class FontCleanupDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dir = File(context.cacheDir, "font-cleanup").apply { mkdirs() }

    init {
        PDFBoxResourceLoader.init(context)
    }

    /** A plain TrueType font of the phone's own (static: no variations), whole. */
    private fun ttf(): File {
        val file = listOf("NotoSerif-Regular.ttf", "CutiveMono.ttf", "ComingSoon.ttf").map { File("/system/fonts", it) }.firstOrNull { it.isFile }
        assumeTrue("No plain TrueType font on this phone", file != null)
        return file!!
    }

    // ---- Making PDFs ----

    private fun name(name: String): COSName = COSName.getPDFName(name)

    private fun dict(vararg entries: Pair<String, COSBase>) = COSDictionary().apply { for ((key, value) in entries) setItem(name(key), value) }

    private fun array(vararg items: Any) = COSArray().apply {
        for (item in items) {
            add(
                when (item) {
                    is Int -> COSInteger.get(item.toLong())
                    is Float -> COSFloat(item)
                    is String -> name(item)
                    else -> item as COSBase
                },
            )
        }
    }

    private fun stream(doc: PDDocument, content: ByteArray, vararg entries: Pair<String, COSBase>): COSStream = doc.document.createCOSStream().apply {
        for ((key, value) in entries) setItem(name(key), value)
        createOutputStream(COSName.FLATE_DECODE).use { it.write(content) }
    }

    private fun stream(doc: PDDocument, content: String, vararg entries: Pair<String, COSBase>) = stream(doc, content.toByteArray(Charsets.ISO_8859_1), *entries)

    /** Adds an A4 page drawn by [content] with [resources]. */
    private fun page(doc: PDDocument, resources: COSDictionary, content: String) {
        doc.addPage(
            PDPage(PDRectangle.A4).apply {
                cosObject.setItem(COSName.RESOURCES, resources)
                cosObject.setItem(COSName.CONTENTS, stream(doc, content))
            },
        )
    }

    /**
     * The phone's TrueType font as a composite font of [doc], cut down to the letters used when [doc]
     * is saved: PDFBox does that for a font a content stream of its own sets (here one of no page).
     */
    private fun subsetFont(doc: PDDocument): PDType0Font = PDType0Font.load(doc, ttf()).also { font ->
        PDPageContentStream(doc, PDPage()).use { it.setFont(font, 10f) }
    }

    /** [text] as [font] has it in a content stream, its letters kept when the font is cut down to those used. */
    private fun shown(font: PDType0Font, text: String): String {
        text.codePoints().forEach(font::addToSubset)
        return font.encode(text).joinToString("", "<", ">") { "%02X".format(it) }
    }

    /** Helvetica, as a dictionary of this document's own. */
    private fun helvetica() = dict("Type" to COSName.FONT, "Subtype" to COSName.TYPE1, "BaseFont" to name("Helvetica"), "Encoding" to COSName.WIN_ANSI_ENCODING)

    /** Two pages sharing a font cut down to the letters used (a composite font, each code a glyph): "Wolfgang Tifflinger", then "gnome". */
    private fun sharedFont(name: String): File = File(dir, name).also { file ->
        PDDocument().use { doc ->
            val font = subsetFont(doc)
            val resources = dict("Font" to dict("F1" to font.cosObject))
            page(doc, resources, "BT /F1 20 Tf 72 700 Td ${shown(font, "Wolfgang Tifflinger")} Tj ET")
            page(doc, resources, "BT /F1 20 Tf 72 700 Td ${shown(font, "gnome")} Tj ET")
            doc.save(file)
        }
    }

    /** [source] after FontCleanup.forget with the pages [going] going and the others staying, saved as [name]. */
    private fun forget(source: File, name: String, going: Set<Int>): File = File(dir, name).also { out ->
        PDDocument.load(source).use { doc ->
            val pages = doc.pages.toList()
            FontCleanup.forget(doc, pages.filterIndexed { i, _ -> i !in going }, pages.filterIndexed { i, _ -> i in going })
            doc.save(out)
        }
    }

    // ---- Looking at PDFs ----

    private fun COSBase?.resolved(): COSBase? = if (this is COSObject) `object` else this

    /** Every font a page can set in [doc] (not the fonts inside composite fonts). */
    private fun fontsOf(doc: PDDocument): List<COSDictionary> {
        val fonts = ArrayList<COSDictionary>()
        val seen = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        val pending = ArrayDeque<COSBase>()
        pending += doc.document.trailer
        while (pending.isNotEmpty()) {
            val item = pending.removeLast().resolved() ?: continue
            if (!seen.add(item)) continue
            when (item) {
                is COSArray -> item.forEach { pending += it }
                is COSDictionary -> {
                    if (item !is COSStream && item.getCOSName(COSName.TYPE) == COSName.FONT &&
                        item.getCOSName(COSName.SUBTYPE) != COSName.CID_FONT_TYPE2 && item.getCOSName(COSName.SUBTYPE) != COSName.CID_FONT_TYPE0
                    ) {
                        fonts += item
                    }
                    item.values.forEach { pending += it }
                }
                else -> Unit
            }
        }
        return fonts
    }

    private fun bytes(stream: COSStream): ByteArray = stream.createInputStream().use { it.readBytes() }

    private fun descendantOf(font: COSDictionary) = (font.getDictionaryObject(COSName.DESCENDANT_FONTS) as COSArray).getObject(0) as COSDictionary

    /** The font program of [font] (its FontFile2), or null. */
    private fun program(font: COSDictionary): ByteArray? {
        val holder = if (font.getCOSName(COSName.SUBTYPE) == COSName.TYPE0) descendantOf(font) else font
        val descriptor = holder.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary ?: return null
        return (descriptor.getDictionaryObject(COSName.FONT_FILE2) as? COSStream)?.let(::bytes)
    }

    /** The CIDs a composite font's descendant gives widths to in /W. */
    private fun widthCids(descendant: COSDictionary): Set<Int> {
        val cids = HashSet<Int>()
        val w = descendant.getDictionaryObject(COSName.W) as COSArray
        var i = 0
        while (i < w.size()) {
            val first = (w.getObject(i) as COSNumber).intValue()
            val next = w.getObject(i + 1)
            if (next is COSArray) {
                for (k in 0 until next.size()) cids += first + k
                i += 2
            } else {
                for (cid in first..(next as COSNumber).intValue()) cids += cid
                i += 3
            }
        }
        return cids
    }

    /** The CIDs a composite font's descendant leads to a glyph in its /CIDToGIDMap. */
    private fun mappedCids(descendant: COSDictionary): Set<Int> {
        val table = bytes(descendant.getDictionaryObject(COSName.CID_TO_GID_MAP) as COSStream)
        return (0 until table.size / 2).filter { (table[2 * it].toInt() or table[2 * it + 1].toInt()) != 0 }.toSet()
    }

    /**
     * The letters the phone's font has as the glyphs [gids], each once, in order, spaces left out. A
     * composite font PDFBox cuts down keeps the whole font's glyph numbers as its CIDs.
     */
    private fun lettersOfGlyphs(gids: Collection<Int>): String {
        val letterOf = HashMap<Int, Char>()
        TTFParser().parse(ttf()).use { font ->
            val lookup = font.getUnicodeCmapLookup()
            for (c in 0x20..0x7E) lookup.getGlyphId(c).takeIf { it != 0 }?.let { letterOf.putIfAbsent(it, c.toChar()) }
        }
        return sorted(gids.mapNotNull { letterOf[it] }.joinToString(""))
    }

    private fun map(font: COSDictionary): ByteArray? = (font.getDictionaryObject(COSName.TO_UNICODE) as? COSStream)?.let(::bytes)

    /** The letters [font]'s /ToUnicode map gives, each once, in order, spaces left out; null without a map. */
    private fun letters(font: COSDictionary): String? {
        val text = String(map(font) ?: return null, Charsets.ISO_8859_1)
        fun utf16(hex: String) = String(ByteArray(hex.length / 2) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() }, Charsets.UTF_16BE)
        val out = StringBuilder()
        for (section in Regex("beginbfchar([\\s\\S]*?)endbfchar").findAll(text)) {
            for (entry in Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>").findAll(section.groupValues[1])) out.append(utf16(entry.groupValues[2]))
        }
        for (section in Regex("beginbfrange([\\s\\S]*?)endbfrange").findAll(text)) {
            for (entry in Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*(?:<([0-9A-Fa-f]+)>|\\[([^\\]]*)\\])").findAll(section.groupValues[1])) {
                val (low, high, first, listed) = entry.destructured
                if (first.isEmpty()) {
                    Regex("<([0-9A-Fa-f]+)>").findAll(listed).forEach { out.append(utf16(it.groupValues[1])) }
                } else {
                    for (k in 0..(high.toInt(16) - low.toInt(16))) out.append(utf16(first.dropLast(2) + "%02X".format(first.takeLast(2).toInt(16) + k)))
                }
            }
        }
        return out.filterNot(Char::isWhitespace).toSortedSet().joinToString("")
    }

    /** The letters of [text], each once, in order, spaces left out. */
    private fun sorted(text: String) = text.filterNot(Char::isWhitespace).toSortedSet().joinToString("")

    /** A TrueType program's glyphs and those with an outline; and whether its checksum is right. */
    private class Glyphs(private val program: ByteArray) {
        private fun u16(at: Int) = ((program[at].toInt() and 0xFF) shl 8) or (program[at + 1].toInt() and 0xFF)
        private fun u32(at: Int) = (u16(at).toLong() shl 16) or u16(at + 2).toLong()
        private fun table(tag: String): Int = (0 until u16(4)).map { 12 + 16 * it }
            .first { String(program, it, 4, Charsets.ISO_8859_1) == tag }.let { u32(it + 8).toInt() }

        val count = u16(table("maxp") + 4)
        private val long = u16(table("head") + 50) == 1
        private fun start(gid: Int) = if (long) u32(table("loca") + 4 * gid) else 2L * u16(table("loca") + 2 * gid)
        val outlined = (0 until count).count { start(it + 1) > start(it) }
        val sound = (0 until program.size / 4).fold(0L) { sum, i -> (sum + u32(4 * i)) and 0xFFFFFFFFL } == 0xB1B0AFBAL
    }

    /** Page [index] of [file] as Android draws it, 2 pixels a point, on white. */
    private fun render(file: File, index: Int): IntArray = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            renderer.openPage(index).use { page ->
                val bitmap = createBitmap(page.width * 2, page.height * 2).apply { eraseColor(Color.WHITE) }
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
            }
        }
    }

    private fun text(file: File, index: Int): String = PDDocument.load(file).use { doc ->
        PDFTextStripper().apply {
            startPage = index + 1
            endPage = index + 1
        }.getText(doc)
    }

    /** Page [index] of [after] (of [before], at [was]) looks pixel for pixel and copies out as before. */
    private fun assertSamePage(before: File, after: File, index: Int, was: Int = index) {
        val drawn = render(before, was)
        assertTrue("Page ${was + 1} shows something to begin with", drawn.any { it != Color.WHITE })
        assertTrue("Page ${index + 1} of ${after.name} looks as before", drawn.contentEquals(render(after, index)))
        assertEquals("Page ${index + 1} of ${after.name} copies out as before", text(before, was), text(after, index))
    }

    // ---- The tests ----

    @Test fun aCompositeFontForgetsTheLettersOnlyThePageThatGoesShowed() {
        val source = sharedFont("shared-font.pdf")
        val (whole, wholeLetters) = PDDocument.load(source).use { doc -> fontsOf(doc).single().let { Glyphs(program(it)!!) to letters(it)!! } }
        assertEquals("The map has every letter to begin with", sorted("Wolfgang Tifflinger gnome"), wholeLetters)
        PDDocument.load(source).use { doc ->
            assertEquals("So do the widths, by the glyphs' numbers", wholeLetters, lettersOfGlyphs(widthCids(descendantOf(fontsOf(doc).single()))))
        }

        val result = forget(source, "shared-font-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc ->
            val font = fontsOf(doc).single()
            assertEquals("The map has the letters of the page that stays, and no other", "egmno", letters(font))
            val glyphs = Glyphs(program(font)!!)
            assertTrue("Only the glyphs of g, n, o, m, e and the one for no letter keep an outline: ${glyphs.outlined} of ${whole.outlined}", glyphs.outlined <= 6 && glyphs.outlined < whole.outlined)
            assertTrue("The program keeps its glyph numbers and its checksum is right", glyphs.count == whole.count && glyphs.sound)
            assertEquals("The widths are of those letters only", "egmno", lettersOfGlyphs(widthCids(descendantOf(font))))
            assertEquals("And so is the glyph map", "egmno", lettersOfGlyphs(mappedCids(descendantOf(font))))
        }
        assertSamePage(source, result, 1)
        assertTrue(text(result, 1).contains("gnome"))
    }

    @Test fun libreOfficesOwnOneByteFontForgetsTheLettersOnlyThePageThatGoesShowed() {
        val source = File(dir, "libreoffice-letter.pdf")
        instrumentation.context.assets.open("libreoffice-letter.pdf").use { input -> source.outputStream().use(input::copyTo) }
        PDDocument.load(source).use { doc -> assertEquals("The map spells the name to begin with", sorted("山田太郎様"), letters(fontsOf(doc).single())) }

        val result = forget(source, "libreoffice-letter-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc ->
            val font = fontsOf(doc).single()
            assertEquals("The map has the two letters page 2 shows", sorted("太郎"), letters(font))
            val glyphs = Glyphs(program(font)!!)
            assertTrue("The other glyphs are blank: ${glyphs.outlined} of ${glyphs.count} left", glyphs.outlined <= 3 && glyphs.sound)
            val widths = (font.getDictionaryObject(COSName.WIDTHS) as COSArray).map { (it.resolved() as COSNumber).floatValue() }
            assertTrue("The widths of the letters gone are gone: $widths", widths.count { it == 0f } >= 3)
        }
        assertSamePage(source, result, 1)
        assertEquals("太郎", text(result, 1).filterNot(Char::isWhitespace))
    }

    /** [source] after FontCleanup.forget as Redact calls it, numbering fonts again ([renumber]), saved as [name]; and how many fonts it says still tell. */
    private fun forgetCounting(source: File, name: String, going: Set<Int>, renumber: Boolean, change: (PDDocument) -> Unit = {}): Pair<File, Int> {
        val out = File(dir, name)
        PDDocument.load(source).use { doc ->
            change(doc)
            val pages = doc.pages.toList()
            val telling = FontCleanup.forget(doc, pages.filterIndexed { i, _ -> i !in going }, pages.filterIndexed { i, _ -> i in going }, renumber = renumber)
            doc.save(out)
            return out to telling
        }
    }

    private fun libreOfficeLetter(): File = File(dir, "libreoffice-letter.pdf").also { source ->
        instrumentation.context.assets.open("libreoffice-letter.pdf").use { input -> source.outputStream().use(input::copyTo) }
    }

    @Test fun libreOfficesFontIsNumberedAgainSoThePageThatStaysTellsNothingOfTheOrder() {
        // LibreOffice numbers 山田太郎 様 1, 2, 3, 4...: page 2's 太郎 keeps 3 and 4, which say that
        // page 1 showed two letters first. Numbered again, page 2's codes and glyphs follow its own
        // letters' order, and nothing else is left.
        val source = libreOfficeLetter()
        val (_, told) = forgetCounting(source, "libreoffice-letter-told.pdf", going = setOf(0), renumber = false)
        assertEquals("Without numbering again, the font tells", 1, told)
        val (result, telling) = forgetCounting(source, "libreoffice-letter-renumbered.pdf", going = setOf(0), renumber = true)
        assertEquals("Numbered again, it no longer does", 0, telling)
        PDDocument.load(result).use { doc ->
            val font = fontsOf(doc).single()
            assertEquals("The map has the two letters page 2 shows", sorted("太郎"), letters(font))
            val glyphs = Glyphs(program(font)!!)
            assertTrue("Only those glyphs are left, and glyph 0 (and one for a space): ${glyphs.count}", glyphs.count <= 4 && glyphs.sound)
            val last = (font.getDictionaryObject(COSName.LAST_CHAR) as COSNumber).intValue()
            assertEquals("The codes are 1 to the number of letters left: no slot is empty", glyphs.count - 1, last)
            assertTrue("The tag before the name is a new one", (font.getDictionaryObject(COSName.BASE_FONT) as COSName).name.let { !it.startsWith("BAAAAA+") && it[6] == '+' })
        }
        assertSamePage(source, result, 1)
        assertEquals("太郎", text(result, 1).filterNot(Char::isWhitespace))
    }

    @Test fun aFormDrawnUnderTwoFontsByNameLeavesTheFontAsItWas() {
        // A form without resources of its own shows its text with whatever font its page names FX:
        // LibreOffice's on page 2, Helvetica on page 3. Its bytes can't be written for one of them.
        val source = libreOfficeLetter()
        val change = { doc: PDDocument ->
            val form = stream(doc, "BT /FX 20 Tf 72 500 Td <0304> Tj ET", "Type" to COSName.XOBJECT, "Subtype" to COSName.FORM, "BBox" to array(0, 0, 595, 842))
            val page2 = doc.getPage(1)
            val font = ((page2.cosObject.getDictionaryObject(COSName.RESOURCES) as COSDictionary).getDictionaryObject(COSName.FONT) as COSDictionary).let { fonts -> fonts.getItem(fonts.keySet().first()) }
            page2.cosObject.setItem(COSName.RESOURCES, COSDictionary(page2.resources.cosObject).apply {
                setItem(COSName.FONT, COSDictionary(getDictionaryObject(COSName.FONT) as COSDictionary).apply { setItem(name("FX"), font) })
                setItem(COSName.XOBJECT, dict("Fm" to form))
            })
            val contents = page2.cosObject.getDictionaryObject(COSName.CONTENTS) as? COSArray ?: array(page2.cosObject.getItem(COSName.CONTENTS))
            contents.add(stream(doc, "q /Fm Do Q"))
            page2.cosObject.setItem(COSName.CONTENTS, contents)
            page(doc, dict("Font" to dict("FX" to helvetica()), "XObject" to dict("Fm" to form)), "BT /FX 20 Tf 72 700 Td (Page three) Tj ET q /Fm Do Q")
        }
        val (alone, _) = forgetCounting(source, "two-fonts-forgotten.pdf", going = setOf(0), renumber = false, change = change)
        val (result, telling) = forgetCounting(source, "two-fonts-renumbered.pdf", going = setOf(0), renumber = true, change = change)
        assertEquals("The font is still counted", 1, telling)
        PDDocument.load(alone).use { a ->
            PDDocument.load(result).use { b ->
                val before = fontsOf(a).first { it.getCOSName(COSName.SUBTYPE) == COSName.TRUE_TYPE }
                val after = fontsOf(b).first { it.getCOSName(COSName.SUBTYPE) == COSName.TRUE_TYPE }
                assertArrayEquals("Its map is as forgetting alone leaves it", map(before), map(after))
                assertArrayEquals("And so is its program", program(before), program(after))
            }
        }
        val drawn = File(dir, "two-fonts.pdf")
        PDDocument.load(source).use { doc ->
            change(doc)
            doc.save(drawn)
        }
        assertSamePage(drawn, result, 1)
        assertSamePage(drawn, result, 2)
    }

    @Test fun aFormThatOnlyListsAFontIsNotWrittenInItSoTheFontIsNumberedAgain() {
        // LibreOffice lists every font of the PDF in the form's /DR. The text field of page 2 is set in
        // Helvetica (its /DA), so the page's LibreOffice font is no field's: it is numbered again. Where
        // the field's /DA names that font instead, a viewer may write in it, and it stays as it was.
        val source = libreOfficeLetter()
        fun withForm(field: String) = { doc: PDDocument ->
            val page2 = doc.getPage(1)
            val fonts = (page2.cosObject.getDictionaryObject(COSName.RESOURCES) as COSDictionary).getDictionaryObject(COSName.FONT) as COSDictionary
            val own = fonts.getItem(fonts.keySet().first())
            val list = dict("Fb" to own, "He" to helvetica())
            val widget = dict(
                "Type" to COSName.ANNOT, "Subtype" to name("Widget"), "FT" to name("Tx"), "F" to COSInteger.get(4L),
                "Rect" to array(72, 600, 200, 620), "T" to COSString("who"), "DA" to COSString("0 g /$field 10 Tf"),
            )
            page2.cosObject.setItem(COSName.ANNOTS, array(widget))
            doc.documentCatalog.cosObject.setItem(COSName.ACRO_FORM, dict("Fields" to array(widget), "DR" to dict("Font" to list)))
        }
        val (alone, _) = forgetCounting(source, "form-forgotten.pdf", going = setOf(0), renumber = false, change = withForm("He"))
        val (written, telling) = forgetCounting(source, "form-helvetica-renumbered.pdf", going = setOf(0), renumber = true, change = withForm("He"))
        assertEquals("The font no field is written in is numbered again", 0, telling)
        PDDocument.load(alone).use { a ->
            PDDocument.load(written).use { b ->
                assertFalse("Its program is another", program(fontsOf(a).first { it.getCOSName(COSName.SUBTYPE) == COSName.TRUE_TYPE })!!.contentEquals(program(fontsOf(b).first { it.getCOSName(COSName.SUBTYPE) == COSName.TRUE_TYPE })))
            }
        }
        val (named, namedTelling) = forgetCounting(source, "form-font-renumbered.pdf", going = setOf(0), renumber = true, change = withForm("Fb"))
        assertEquals("The font a field is written in is counted", 1, namedTelling)
        PDDocument.load(source).use { a ->
            PDDocument.load(named).use { b ->
                assertTrue("And it is left whole, as it was", program(fontsOf(a).first { it.getCOSName(COSName.SUBTYPE) == COSName.TRUE_TYPE })!!.contentEquals(program(fontsOf(b).first { it.getCOSName(COSName.SUBTYPE) == COSName.TRUE_TYPE })))
            }
        }
    }

    @Test fun aCairoFontWithNoSpaceInItsMapKeepsItsThirtySecondLetterSoItIsNumberedAgain() {
        // cairo's font for the letters beyond Latin-1 has no space in its map, so viewers size a space
        // by the width of code 32. The pages that stay show 84 of its letters before page 2 (that goes)
        // shows the rest, so code 32 is the same letter in every version of the document: the font is
        // numbered again around it, and two versions differing only on page 2 come out the same.
        fun asset(name: String) = File(dir, name).also { file -> instrumentation.context.assets.open(name).use { input -> file.outputStream().use(input::copyTo) } }
        val one = asset("cairo-many-v1.pdf")
        val two = asset("cairo-many-v2.pdf")
        assertEquals("Without numbering again, the font tells", 1, forgetCounting(one, "cairo-many-told.pdf", going = setOf(1), renumber = false).second)
        val (first, telling) = forgetCounting(one, "cairo-many-v1-renumbered.pdf", going = setOf(1), renumber = true)
        val (second, secondTelling) = forgetCounting(two, "cairo-many-v2-renumbered.pdf", going = setOf(1), renumber = true)
        assertEquals("Numbered again around code 32, it no longer does", 0, telling)
        assertEquals(0, secondTelling)
        fun programs(file: File) = PDDocument.load(file).use { doc -> fontsOf(doc).map { font -> program(font)?.toList() } }
        assertEquals("Two versions that differ on page 2 only have the same fonts", programs(first), programs(second))
        assertTrue("The programs are there", programs(first).all { it != null })
        assertSamePage(one, first, 0)
        assertSamePage(one, first, 2)
        assertEquals(text(first, 2), text(second, 2))
        // A second run finds no space it can pin (the codes no longer count up from the first use): the font is counted, and nothing moves.
        val (again, againTelling) = forgetCounting(first, "cairo-many-v1-again.pdf", going = setOf(1), renumber = true)
        assertEquals(1, againTelling)
        assertEquals(programs(first), programs(again))
    }

    /** The CFF program of [font] (its FontFile3), or null. */
    private fun cffProgram(font: COSDictionary): ByteArray? {
        val holder = if (font.getCOSName(COSName.SUBTYPE) == COSName.TYPE0) descendantOf(font) else font
        val descriptor = holder.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary ?: return null
        return (descriptor.getDictionaryObject(COSName.FONT_FILE3) as? COSStream)?.let(::bytes)
    }

    /** What a cairo font of a CFF program holds that could tell of the order: its program, name, widths and map, whole. */
    private fun cffFonts(file: File): List<String> = PDDocument.load(file).use { doc ->
        fontsOf(doc).filter { cffProgram(it) != null }.map { font ->
            listOf(
                cffProgram(font)!!.joinToString(","),
                (font.getDictionaryObject(COSName.BASE_FONT) as COSName).name,
                font.getDictionaryObject(COSName.FIRST_CHAR).toString(),
                font.getDictionaryObject(COSName.WIDTHS).toString(),
                String(bytes(font.getDictionaryObject(COSName.TO_UNICODE) as COSStream), Charsets.ISO_8859_1),
            ).joinToString("\n")
        }
    }

    @Test fun aCairoFontOfACffProgramIsNumberedAgainSoTwoVersionsOfThePageThatGoesComeOutTheSame() {
        // cairo writes a Type 1 font of a CFF program (Latin letters by name) with its glyphs, its charset, its
        // names and its map in the order the document first used its letters. Page 2 (that goes) shows other
        // letters in the two versions, so the glyphs the pages that stay need come in other orders and the
        // font's tag differs. Numbered again, the glyphs come in the order of their codes, the map lists the
        // codes in order and the program holds no gap: the two versions come out the same, down to the tag.
        fun asset(name: String) = File(dir, name).also { file -> instrumentation.context.assets.open(name).use { input -> file.outputStream().use(input::copyTo) } }
        val one = asset("cairo-cff-v1.pdf")
        val two = asset("cairo-cff-v2.pdf")
        val (aloneOne, _) = forgetCounting(one, "cff-v1-forgotten.pdf", going = setOf(1), renumber = false)
        val (aloneTwo, _) = forgetCounting(two, "cff-v2-forgotten.pdf", going = setOf(1), renumber = false)
        assertTrue("Forgetting alone leaves the two versions different", cffFonts(aloneOne) != cffFonts(aloneTwo))
        val (first, telling) = forgetCounting(one, "cff-v1-renumbered.pdf", going = setOf(1), renumber = true)
        val (second, secondTelling) = forgetCounting(two, "cff-v2-renumbered.pdf", going = setOf(1), renumber = true)
        assertEquals("Numbered again, it doesn't tell", 0, telling)
        assertEquals(0, secondTelling)
        val fonts = cffFonts(first)
        assertEquals("The font is there, whole", 1, fonts.size)
        assertEquals("Two versions that differ on page 2 only have the same font", fonts, cffFonts(second))
        assertSamePage(one, first, 0)
        assertSamePage(one, first, 2)
        assertSamePage(two, second, 2)
        assertEquals(text(first, 2), text(second, 2))
        // A second run changes nothing.
        val (again, againTelling) = forgetCounting(first, "cff-v1-again.pdf", going = setOf(1), renumber = true)
        assertEquals(0, againTelling)
        assertEquals(fonts, cffFonts(again))
    }

    /** What a cairo Type0 font of a CFF program keyed by CID holds that could tell of the order: its program, name, widths and map, whole. */
    private fun cidFonts(file: File): List<String> = PDDocument.load(file).use { doc ->
        fontsOf(doc).filter { it.getCOSName(COSName.SUBTYPE) == COSName.TYPE0 && cffProgram(it) != null }.map { font ->
            val descendant = descendantOf(font)
            listOf(
                cffProgram(font)!!.joinToString(","),
                (font.getDictionaryObject(COSName.BASE_FONT) as COSName).name,
                descendant.getDictionaryObject(COSName.W).toString(),
                String(bytes(font.getDictionaryObject(COSName.TO_UNICODE) as COSStream), Charsets.ISO_8859_1),
            ).joinToString("\n")
        }
    }

    @Test fun aCairoTypeZeroFontOfACffProgramIsNumberedAgainSoTwoVersionsOfThePageThatGoesComeOutTheSame() {
        // cairo writes Hebrew in DavidCLM as a Type0 font of a CFF program keyed by CID: the CID is the
        // glyph's number, both in the order the document first used the letters. The pages that stay show 40
        // letters before page 2 (that goes) shows others, different in each version, so code 32 is the
        // same letter in every version: the font is numbered again around it (its codes, its widths, its
        // map and its glyphs in the order of the letters, no gap), and the two versions come out the same,
        // down to the tag.
        fun asset(name: String) = File(dir, name).also { file -> instrumentation.context.assets.open(name).use { input -> file.outputStream().use(input::copyTo) } }
        val one = asset("cairo-cid-v1.pdf")
        val two = asset("cairo-cid-v2.pdf")
        val (aloneOne, aloneTelling) = forgetCounting(one, "cid-v1-forgotten.pdf", going = setOf(1), renumber = false)
        val (aloneTwo, _) = forgetCounting(two, "cid-v2-forgotten.pdf", going = setOf(1), renumber = false)
        assertEquals("Forgetting alone leaves the font telling", 1, aloneTelling)
        assertTrue("Forgetting alone leaves the two versions different", cidFonts(aloneOne) != cidFonts(aloneTwo))
        val (first, telling) = forgetCounting(one, "cid-v1-renumbered.pdf", going = setOf(1), renumber = true)
        val (second, secondTelling) = forgetCounting(two, "cid-v2-renumbered.pdf", going = setOf(1), renumber = true)
        assertEquals("Numbered again, it doesn't tell", 0, telling)
        assertEquals(0, secondTelling)
        val fonts = cidFonts(first)
        assertEquals("The font is there, whole", 1, fonts.size)
        assertEquals("Two versions that differ on page 2 only have the same font", fonts, cidFonts(second))
        assertSamePage(one, first, 0)
        assertSamePage(one, first, 2)
        assertSamePage(two, second, 2)
        assertEquals(text(first, 2), text(second, 2))
        // A second run changes nothing (the font is counted again as it is for any font that leaves its first code to the pages' first use, as the other kinds are).
        val (again, _) = forgetCounting(first, "cid-v1-again.pdf", going = setOf(1), renumber = true)
        assertEquals(fonts, cidFonts(again))
    }

    private fun type1Program(font: COSDictionary): ByteArray? {
        val descriptor = font.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary ?: return null
        return (descriptor.getDictionaryObject(COSName.FONT_FILE) as? COSStream)?.let(::bytes)
    }

    /** What a Type 1 font holds that could tell of the order: its program, name, widths and map, whole. */
    private fun type1Fonts(file: File): List<String> = PDDocument.load(file).use { doc ->
        fontsOf(doc).filter { type1Program(it) != null }.map { font ->
            listOf(
                type1Program(font)!!.joinToString(","),
                (font.getDictionaryObject(COSName.BASE_FONT) as COSName).name,
                font.getDictionaryObject(COSName.FIRST_CHAR).toString(),
                font.getDictionaryObject(COSName.WIDTHS).toString(),
                String(bytes(font.getDictionaryObject(COSName.TO_UNICODE) as COSStream), Charsets.ISO_8859_1),
            ).joinToString("\n")
        }
    }

    /** What page [index] of [file] draws, as its content streams hold it. */
    private fun content(file: File, index: Int): ByteArray = PDDocument.load(file).use { doc -> doc.getPage(index).contents.use { it.readBytes() } }

    @Test fun aLibreOfficeType1FontIsNumberedAgainSoTwoVersionsOfThePageThatGoesComeOutTheSame() {
        // LibreOffice writes an OpenType font of PostScript outlines (DavidCLM) as a Type 1 font with no
        // encoding of its own: its codes, its glyphs and its map are in the order the document first used
        // the letters, and its /UniqueID is a number the document gives it. Page 2 (that goes) shows other
        // letters in the two versions, so the codes the pages that stay show differ too. Numbered again, the
        // letters take the codes of their order and the program is written without a gap (and without the
        // number): the two versions come out the same, in the font and in what the pages that stay draw.
        fun asset(name: String) = File(dir, name).also { file -> instrumentation.context.assets.open(name).use { input -> file.outputStream().use(input::copyTo) } }
        val one = asset("libreoffice-type1-v1.pdf")
        val two = asset("libreoffice-type1-v2.pdf")
        val (aloneOne, aloneTelling) = forgetCounting(one, "type1-v1-forgotten.pdf", going = setOf(1), renumber = false)
        val (aloneTwo, _) = forgetCounting(two, "type1-v2-forgotten.pdf", going = setOf(1), renumber = false)
        assertEquals("Forgetting alone leaves the font telling", 1, aloneTelling)
        assertTrue("Forgetting alone leaves the two versions different", type1Fonts(aloneOne) != type1Fonts(aloneTwo))
        val (first, telling) = forgetCounting(one, "type1-v1-renumbered.pdf", going = setOf(1), renumber = true)
        val (second, secondTelling) = forgetCounting(two, "type1-v2-renumbered.pdf", going = setOf(1), renumber = true)
        assertEquals("Numbered again, it doesn't tell", 0, telling)
        assertEquals(0, secondTelling)
        val fonts = type1Fonts(first)
        assertEquals("The font is there, whole", 1, fonts.size)
        assertEquals("Two versions that differ on page 2 only have the same font", fonts, type1Fonts(second))
        val program = PDDocument.load(first).use { doc -> type1Program(fontsOf(doc).first { type1Program(it) != null })!! }
        assertTrue("The font's number is left out of the program's clear text", !String(program, Charsets.ISO_8859_1).contains("UniqueID"))
        assertTrue("What page 3 draws is the same in the two", content(first, 2).contentEquals(content(second, 2)))
        assertSamePage(one, first, 0)
        assertSamePage(one, first, 2)
        assertSamePage(two, second, 2)
        assertEquals(text(first, 2), text(second, 2))
        // A second run changes nothing.
        val (again, againTelling) = forgetCounting(first, "type1-v1-again.pdf", going = setOf(1), renumber = true)
        assertEquals(0, againTelling)
        assertEquals(fonts, type1Fonts(again))
    }

    @Test fun aCairoTypeOneFontOfALatinEncodingIsNumberedAgainWithItsCodesKeptSoTwoVersionsOfThePageThatGoesComeOutTheSame() {
        // cairo writes Latin letters in DavidCLM as a Type 1 font with /WinAnsiEncoding (the letters keep their
        // codes) and its Hebrew letters as one with no encoding (numbered by first use), both in the order the
        // document first used the letters. Page 2 (that goes) shows other letters in the two versions, so the
        // order of the glyphs in both programs, the maps and the widths differ. Numbered again, the Latin
        // font's glyphs come in the order of their names (its codes stay), the other's in the order of its
        // letters, and the two versions come out the same, down to the tag.
        fun asset(name: String) = File(dir, name).also { file -> instrumentation.context.assets.open(name).use { input -> file.outputStream().use(input::copyTo) } }
        val one = asset("cairo-type1-v1.pdf")
        val two = asset("cairo-type1-v2.pdf")
        val (aloneOne, aloneTelling) = forgetCounting(one, "cairo-type1-v1-forgotten.pdf", going = setOf(1), renumber = false)
        val (aloneTwo, _) = forgetCounting(two, "cairo-type1-v2-forgotten.pdf", going = setOf(1), renumber = false)
        assertEquals("Forgetting alone leaves the fonts telling", 1, aloneTelling)
        assertTrue("Forgetting alone leaves the two versions different", type1Fonts(aloneOne) != type1Fonts(aloneTwo))
        val (first, telling) = forgetCounting(one, "cairo-type1-v1-renumbered.pdf", going = setOf(1), renumber = true)
        val (second, secondTelling) = forgetCounting(two, "cairo-type1-v2-renumbered.pdf", going = setOf(1), renumber = true)
        assertEquals("Numbered again, they don't tell", 0, telling)
        assertEquals(0, secondTelling)
        val fonts = type1Fonts(first)
        assertEquals("Both fonts are there, whole", 2, fonts.size)
        assertEquals("Two versions that differ on page 2 only have the same fonts", fonts, type1Fonts(second))
        PDDocument.load(first).use { doc ->
            val latin = fontsOf(doc).filter { it.getDictionaryObject(COSName.ENCODING) == COSName.WIN_ANSI_ENCODING && type1Program(it) != null }
            assertEquals("The Latin font keeps its encoding", 1, latin.size)
            assertTrue("Neither program holds a font number", fontsOf(doc).mapNotNull(::type1Program).none { String(it, Charsets.ISO_8859_1).contains("UniqueID") })
        }
        assertTrue("What page 3 draws is the same in the two", content(first, 2).contentEquals(content(second, 2)))
        assertSamePage(one, first, 0)
        assertSamePage(one, first, 2)
        assertSamePage(two, second, 2)
        assertEquals(text(first, 2), text(second, 2))
        // A second run changes nothing.
        val (again, againTelling) = forgetCounting(first, "cairo-type1-v1-again.pdf", going = setOf(1), renumber = true)
        assertEquals(0, againTelling)
        assertEquals(fonts, type1Fonts(again))
    }

    /** What numbers a Type 3 font's codes: its names, widths and map, each procedure's bytes in the order of its codes, the pictures' names and the font's name. */
    private fun typeThree(file: File): List<String> = PDDocument.load(file).use { doc ->
        fontsOf(doc).filter { it.getCOSName(COSName.SUBTYPE) == COSName.TYPE3 }.map { font ->
            val encoding = font.getDictionaryObject(COSName.ENCODING) as COSDictionary
            val differences = encoding.getDictionaryObject(COSName.DIFFERENCES) as COSArray
            val procs = font.getDictionaryObject(COSName.CHAR_PROCS) as COSDictionary
            val images = (font.getDictionaryObject(COSName.RESOURCES) as COSDictionary).getDictionaryObject(COSName.XOBJECT) as COSDictionary
            listOf(
                differences.toString(),
                font.getDictionaryObject(COSName.WIDTHS).toString(),
                (1 until differences.size()).joinToString("|") { String(bytes(procs.getDictionaryObject(differences.getObject(it) as COSName) as COSStream), Charsets.ISO_8859_1) },
                String(bytes(font.getDictionaryObject(COSName.TO_UNICODE) as COSStream), Charsets.ISO_8859_1),
                images.keySet().joinToString { it.name },
                ((font.getDictionaryObject(COSName.FONT_DESC) as COSDictionary).getCOSName(COSName.FONT_NAME)).name,
            ).joinToString("\n")
        }
    }

    @Test fun aFontWhoseBoxIsTheBoxOfALetterOnlyThePageThatWentShowedIsCountedNotNumberedAgain() {
        // pdftocairo copies of LibreOffice's PDFs give every subset of a font the box of every letter the
        // document set in it. Page 2 (that goes) set the widest letter of the font, so the box still says
        // that letter was there when the font is numbered again: a font that says that is left as it is, and
        // counted, as it is by the desktop harness (told 1).
        val source = File(dir, "cairo-box-leak.pdf").also { file -> instrumentation.context.assets.open("cairo-box-leak.pdf").use { input -> file.outputStream().use(input::copyTo) } }
        val (_, alone) = forgetCounting(source, "cairo-box-leak-told.pdf", going = setOf(1), renumber = false)
        val (renumbered, telling) = forgetCounting(source, "cairo-box-leak-renumbered.pdf", going = setOf(1), renumber = true)
        assertEquals("Forgetting alone finds nothing that tells", 0, alone)
        assertEquals("The font whose box says too much is counted, not numbered again", 1, telling)
        assertSamePage(source, renumbered, 0)
    }

    @Test fun aLibreOfficeFontOfEmojiPicturesIsNumberedAgainSoTwoVersionsOfThePageThatGoesComeOutTheSame() {
        // LibreOffice writes colour emoji as a Type 3 font whose glyphs are pictures, and numbers its codes
        // by first use. Page 1 (that goes) shows other emoji in the two versions, so the codes of the
        // pages that stay differ too; numbered again by what each code stands for, and the procedures
        // naming their pictures by what the pictures are, the two come out the same, down to the font's
        // name tag. The two documents are LibreOffice's own (LibreOffice for Windows 26.8.3, with the Noto
        // Color Emoji font), not made here.
        fun asset(name: String) = File(dir, name).also { file -> instrumentation.context.assets.open(name).use { input -> file.outputStream().use(input::copyTo) } }
        val one = asset("libreoffice-emoji-v1.pdf")
        val two = asset("libreoffice-emoji-v2.pdf")
        assertEquals("Without numbering again, both fonts tell", 2, forgetCounting(one, "emoji-v1-told.pdf", going = setOf(0), renumber = false).second)
        val (first, telling) = forgetCounting(one, "emoji-v1-renumbered.pdf", going = setOf(0), renumber = true)
        val (second, secondTelling) = forgetCounting(two, "emoji-v2-renumbered.pdf", going = setOf(0), renumber = true)
        assertEquals("Numbered again, neither does", 0, telling)
        assertEquals(0, secondTelling)
        val fonts = typeThree(first)
        assertEquals("The font is there, whole", 1, fonts.size)
        assertEquals("Two versions that differ on page 1 only have the same Type 3 font", fonts, typeThree(second))
        assertTrue("Its pictures are named by what they are", Regex("I[0-9a-f]{16}").containsMatchIn(fonts.single()))
        assertSamePage(one, first, 1)
        assertSamePage(one, first, 2)
        assertSamePage(two, second, 1)
        // A second run changes nothing.
        val (again, againTelling) = forgetCounting(first, "emoji-v1-again.pdf", going = setOf(0), renumber = true)
        assertEquals(0, againTelling)
        assertEquals(fonts, typeThree(again))
    }

    @Test fun aFaceLibreOfficeSplitAt255LettersIsCountedWhereAPageThatGoesMayHaveShapedTheSplit() {
        // LibreOffice numbers the letters of a face 1 to 255 by first use over the whole PDF, then begins another subset
        // (another font, the same name after its tag). Where a page that goes showed letters of the first subset, the letters
        // of the pages that stay are split between the two as that page decided, and nothing here can move a letter from one
        // to the other: the fonts of such a face are counted. The four PDFs are made by a script (two subsets, AAAAAA+Test and
        // BBBBBB+Test, three pages, no font program), not by LibreOffice. A font with no program can't be numbered again, so
        // where the first subset's codes start above 1 it is counted for that alone (the 1 that is there without the split).
        fun told(name: String, going: Int) = forgetCounting(File(dir, name).also { file -> instrumentation.context.assets.open(name).use { input -> file.outputStream().use(input::copyTo) } }, "$going-$name", going = setOf(going), renumber = true).second
        assertEquals("Page 1 alone showed letters of the first subset the pages that stay don't: both subsets are counted", 2, told("split-subsets-lost.pdf", 0))
        assertEquals("The last page goes: it cannot have shaped a subset that was full before it", 0, told("split-subsets-lost.pdf", 2))
        assertEquals("Page 1 showed letters the pages that stay show later, in the other order: counted", 2, told("split-subsets-order.pdf", 0))
        assertEquals(0, told("split-subsets-order.pdf", 2))
        assertEquals("The page that goes shows letters of the last subset only: the first one was full without it", 1, told("split-subsets-last.pdf", 1))
        assertEquals("Two subsets that are not full are another maker's split: nothing added", 1, told("split-subsets-ordinary.pdf", 0))
    }

    @Test fun twoFullSubsetsThatBeginOnTheSamePageAreJudgedInTheOrderTheyWereBegunInEveryTime() {
        // Page 2 goes and shows more than 255 different letters, so the first two subsets are both full and both begin on
        // it; the second one ends on page 3, and every subset is shown by a page that stays. The three are counted. The
        // subsets of a face come out of a set in no order to rely on, so the same PDF is read again and again: where the
        // order of the two that begin on one page decided the answer, it gave 2 on some runs and 3 on the others.
        val source = File(dir, "split-subsets-tied.pdf").also { file -> instrumentation.context.assets.open("split-subsets-tied.pdf").use { input -> file.outputStream().use(input::copyTo) } }
        val told = (1..15).map { forgetCounting(source, "tied-$it.pdf", going = setOf(1), renumber = true).second }
        assertEquals("Counted the same on every run, all three subsets", List(15) { 3 }, told)
    }

    @Test fun aCodeAPageThatStaysShowsOnlyInATextReplacementIsCountedThoughTheFontIsNumberedAgain() {
        // 太郎 on page 2 keeps codes page 1 showed first. A font's map gives a glyph the text of the
        // group of letters that first used it, so where page 2 shows them under /ActualText, which
        // a viewer copies out instead, what it copies out may be page 2's own and not that: the font
        // is still numbered again, but counted. Shown bare, they are page 2's own letters: not counted.
        val source = libreOfficeLetter()
        fun wrapped(span: Boolean) = { doc: PDDocument ->
            val page2 = doc.getPage(1).cosObject
            val contents = page2.getDictionaryObject(COSName.CONTENTS)
            val old = if (contents is COSArray) contents.toList() else listOf(page2.getItem(COSName.CONTENTS))
            val open = if (span) "/Span <</ActualText (x)>> BDC\n" else "/Span <</MCID 0>> BDC\n"
            page2.setItem(COSName.CONTENTS, array(stream(doc, open), *old.toTypedArray(), stream(doc, "\nEMC\n")))
        }
        val (spanned, spannedTelling) = forgetCounting(source, "actual-text-renumbered.pdf", going = setOf(0), renumber = true, change = wrapped(span = true))
        assertEquals("Shown only under /ActualText: counted", 1, spannedTelling)
        val (bare, bareTelling) = forgetCounting(source, "marked-renumbered.pdf", going = setOf(0), renumber = true, change = wrapped(span = false))
        assertEquals("Under marked content without it: not counted", 0, bareTelling)
        PDDocument.load(spanned).use { a ->
            PDDocument.load(bare).use { b ->
                assertTrue("The font is numbered again either way, the same", program(fontsOf(a).single())!!.contentEquals(program(fontsOf(b).single())))
            }
        }
    }

    @Test fun aCodeAPageThatStaysShowsBareIsCountedWhereItsMapEntryIsAGroupOfLettersThePageThatWentTyped() {
        // cairo gives a glyph the text of the group of letters that first used it, also when a page
        // that stays shows the glyph bare: 太 of page 2 then copies out as what page 1 typed. An entry
        // of ASCII letters (a ligature's) or of one character (with or without a variation selector) says the same whoever typed it.
        val source = libreOfficeLetter()
        fun entry(hex: String) = { doc: PDDocument ->
            val font = fontsOf(doc).single()
            font.setItem(COSName.TO_UNICODE, stream(doc, String(map(font)!!, Charsets.ISO_8859_1).replace("<03> <592A>", "<03> <$hex>")))
        }
        val (_, group) = forgetCounting(source, "map-group.pdf", going = setOf(0), renumber = true, change = entry("00650301"))
        assertEquals("A letter and an accent typed apart: counted", 1, group)
        val (_, ligature) = forgetCounting(source, "map-ligature.pdf", going = setOf(0), renumber = true, change = entry("00660069"))
        assertEquals("The letters of a ligature: not counted", 0, ligature)
        val (_, single) = forgetCounting(source, "map-single.pdf", going = setOf(0), renumber = true, change = entry("00E9"))
        assertEquals("One accented letter: not counted", 0, single)
        val (_, selected) = forgetCounting(source, "map-selector.pdf", going = setOf(0), renumber = true, change = entry("2764FE0F"))
        assertEquals("A letter and a variation selector: not counted", 0, selected)
    }

    @Test fun aPageALinkLeadsToIsLookedAtThoughItIsntRead() {
        // Pages 3 and 4 reach no font of page 1's, so neither is read. Page 4 draws page 2's very
        // content with Helvetica under the names page 2 gives LibreOffice's font, and page 3 links
        // to it: page 4 must still be looked at, or page 2's strings, written for new codes, would
        // change what page 4 shows.
        val source = libreOfficeLetter()
        val change = { doc: PDDocument ->
            val page2 = doc.getPage(1).cosObject
            val fonts = (page2.getDictionaryObject(COSName.RESOURCES) as COSDictionary).getDictionaryObject(COSName.FONT) as COSDictionary
            page(doc, dict("Font" to dict("FH" to helvetica())), "BT /FH 20 Tf 72 700 Td (Contents) Tj ET")
            val twin = PDPage(PDRectangle.A4).apply {
                cosObject.setItem(COSName.RESOURCES, dict("Font" to COSDictionary().apply { for (key in fonts.keySet()) setItem(key, helvetica()) }))
                cosObject.setItem(COSName.CONTENTS, page2.getItem(COSName.CONTENTS))
            }
            doc.getPage(2).cosObject.setItem(COSName.ANNOTS, array(dict("Type" to COSName.ANNOT, "Subtype" to name("Link"), "Rect" to array(72, 690, 300, 720), "Dest" to array(twin.cosObject, "Fit"))))
            doc.addPage(twin)
        }
        val (result, telling) = forgetCounting(source, "linked-twin-renumbered.pdf", going = setOf(0), renumber = true, change = change)
        assertEquals("The font is still counted", 1, telling)
        val drawn = File(dir, "linked-twin.pdf")
        PDDocument.load(source).use { doc ->
            change(doc)
            doc.save(drawn)
        }
        PDDocument.load(drawn).use { before ->
            PDDocument.load(result).use { after ->
                assertArrayEquals("Page 4 draws what it drew", before.getPage(3).contents.use { it.readBytes() }, after.getPage(3).contents.use { it.readBytes() })
            }
        }
    }

    @Test fun aType1FontWhoseMapListsAGroupsLettersAfterThePagesIsCounted() {
        // cairo lists a font's letters in the order it first used them, a group's after the page's:
        // page 1 shows "ba", a group with "yx", then "dc", so the map lists b a d c y x. The reading
        // meets the group where it is drawn, so nothing rises, yet the map's order tells. A Type 1
        // font isn't numbered again, so it is counted. With the map in the codes' order it isn't.
        fun made(name: String, order: String): File = File(dir, name).also { file ->
            PDDocument().use { doc ->
                val entries = order.map { "<%02X> <%04X>".format(it.code, it.code) }
                val map = "/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n" +
                    "1 begincodespacerange\n<00> <FF>\nendcodespacerange\n${entries.size} beginbfchar\n${entries.joinToString("\n")}\nendbfchar\n" +
                    "endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n"
                val fonts = dict("F1" to helvetica().apply { setItem(COSName.TO_UNICODE, stream(doc, map)) })
                val group = stream(
                    doc, "BT /F1 12 Tf 72 650 Td (yx) Tj ET", "Type" to COSName.XOBJECT, "Subtype" to COSName.FORM, "BBox" to array(0, 0, 595, 842),
                    "Group" to dict("S" to name("Transparency")), "Resources" to dict("Font" to fonts),
                )
                page(doc, dict("Font" to fonts, "XObject" to dict("G" to group)), "BT /F1 12 Tf 72 700 Td (ba) Tj ET /G Do BT /F1 12 Tf 72 600 Td (dc) Tj ET")
                page(doc, dict("Font" to fonts), "BT /F1 12 Tf 72 700 Td (yb) Tj ET")
                doc.save(file)
            }
        }
        assertEquals("The map in the order of first use: counted", 1, forgetCounting(made("first-use-map.pdf", "badcyx"), "first-use-map-forgotten.pdf", going = setOf(0), renumber = true).second)
        assertEquals("The map in the codes' order: not counted", 0, forgetCounting(made("code-order-map.pdf", "abcdxy"), "code-order-map-forgotten.pdf", going = setOf(0), renumber = true).second)
    }

    @Test fun aFontNoPageThatStaysShowsTextWithIsEmptied() {
        // As ReportLab lists fonts: every page has the same list, also of fonts only one page uses.
        val source = File(dir, "listed-font.pdf")
        PDDocument().use { doc ->
            val own = subsetFont(doc)
            val shared = dict("Font" to dict("F1" to helvetica(), "F2" to own.cosObject))
            page(doc, shared, "BT /F1 12 Tf 72 760 Td (Account holder:) Tj ET BT /F2 16 Tf 72 720 Td ${shown(own, "Wolfgang Tifflinger")} Tj ET")
            page(doc, shared, "BT /F1 12 Tf 72 760 Td (General terms that everybody may read.) Tj ET")
            doc.save(source)
        }
        PDDocument.load(source).use { doc -> assertEquals("A font program to begin with", 1, fontsOf(doc).count { program(it) != null }) }

        val result = forget(source, "listed-font-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc ->
            val fonts = fontsOf(doc)
            assertEquals(2, fonts.size)
            assertTrue("No font program and no map left: plain fonts only", fonts.all { program(it) == null && map(it) == null && it.getCOSName(COSName.BASE_FONT)?.name == "Helvetica" })
        }
        assertSamePage(source, result, 1)

        // The same font in the form's own list, there without /Type (PDFBox and pdf.js don't need it),
        // and named by a field of a page that stays as the font it is written in (/DA): a viewer
        // may draw that field with it, so it stays whole.
        val inForm = File(dir, "form-font.pdf")
        val ownOf = { doc: PDDocument -> ((doc.getPage(0).cosObject.getDictionaryObject(COSName.RESOURCES) as COSDictionary).getDictionaryObject(COSName.FONT) as COSDictionary).getDictionaryObject(name("F2")) as COSDictionary }
        PDDocument.load(source).use { doc ->
            val own = ownOf(doc)
            own.removeItem(COSName.TYPE)
            val field = dict("Type" to name("Annot"), "Subtype" to name("Widget"), "FT" to name("Tx"), "T" to COSString("name"), "DA" to COSString("/F2 12 Tf 0 g"), "Rect" to array(120, 695, 320, 715))
            doc.getPage(1).cosObject.setItem(COSName.ANNOTS, array(field))
            doc.documentCatalog.cosObject.setItem(COSName.ACRO_FORM, dict("Fields" to array(field), "DR" to dict("Font" to dict("F2" to own, "Helv" to helvetica()))))
            doc.save(inForm)
        }
        val (map, program) = PDDocument.load(inForm).use { doc -> ownOf(doc).let { map(it)!! to program(it)!! } }
        PDDocument.load(forget(inForm, "form-font-forgotten.pdf", going = setOf(0))).use { doc ->
            assertArrayEquals("The form's font keeps its map", map, map(ownOf(doc)))
            assertArrayEquals("And its program", program, program(ownOf(doc)))
        }

        // In the form's list, and the font of no field: LibreOffice lists every font of the PDF
        // there, and each kept whole for it let no font forget anything. It is emptied like any other.
        val listedOnly = File(dir, "form-listed-font.pdf")
        PDDocument.load(inForm).use { doc ->
            ((doc.getPage(1).cosObject.getDictionaryObject(COSName.ANNOTS) as COSArray).getObject(0) as COSDictionary).setString(COSName.DA, "/Helv 12 Tf 0 g")
            doc.save(listedOnly)
        }
        PDDocument.load(forget(listedOnly, "form-listed-font-forgotten.pdf", going = setOf(0))).use { doc ->
            val own = ownOf(doc)
            assertTrue("A font the form lists and no field is written in keeps no program and no map", program(own) == null && map(own) == null)
        }
        assertSamePage(listedOnly, File(dir, "form-listed-font-forgotten.pdf"), 1)
    }

    @Test fun aPageThatCannotBeReadKeepsOnlyTheFontsItCanReachWhole() {
        // Page 1 goes, and shows text with two fonts. Page 2 shares the first and can be read; page 3
        // has only the second and an operator the PDF format hasn't. Page 3 might show any letter
        // of that font, which stays whole; it can't reach the font pages 1 and 2 share, which
        // forgets what only page 1 showed (and stayed whole when one unread page kept every font).
        val source = File(dir, "unread-elsewhere.pdf")
        PDDocument().use { doc ->
            val font = subsetFont(doc)
            val other = subsetFont(doc)
            val resources = dict("Font" to dict("F1" to font.cosObject))
            page(doc, dict("Font" to dict("F1" to font.cosObject, "F7" to other.cosObject)), "BT /F1 20 Tf 72 700 Td ${shown(font, "Wolfgang Tifflinger")} Tj /F7 20 Tf 0 -40 Td ${shown(other, "jazz")} Tj ET")
            // Between BX and EX a viewer passes over what it doesn't know: the two themselves are read.
            page(doc, resources, "BX EX BT /F1 20 Tf 72 700 Td ${shown(font, "gnome")} Tj ET")
            page(doc, dict("Font" to dict("F7" to other.cosObject)), "BT /F7 20 Tf 72 700 Td ${shown(other, "quiz")} Tj ET 1 2 3 unknownop")
            doc.save(source)
        }
        val fontOf = { doc: PDDocument, index: Int, key: String -> ((doc.getPage(index).cosObject.getDictionaryObject(COSName.RESOURCES) as COSDictionary).getDictionaryObject(COSName.FONT) as COSDictionary).getDictionaryObject(name(key)) as COSDictionary }
        val (map, program) = PDDocument.load(source).use { doc -> fontOf(doc, 2, "F7").let { map(it)!! to program(it)!! } }
        val result = forget(source, "unread-elsewhere-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc ->
            assertEquals("The font the pages share spells what page 2 shows, no more", "egmno", letters(fontOf(doc, 1, "F1")))
            assertArrayEquals("The font of the page that can't be read keeps its map", map, map(fontOf(doc, 2, "F7")))
            assertArrayEquals("And its program", program, program(fontOf(doc, 2, "F7")))
        }
        assertSamePage(source, result, 1)
        assertSamePage(source, result, 2)
    }

    @Test fun aType1FontLosesTheGlyphsOnlyThePageThatGoesShowed() {
        // LibreOffice's PDF of one line in Inter, embedded as a Type 1 font with an encoding of its
        // own: "Signed by Élodie Kjeldgaard today." A second page shows "Signed" with the same font.
        val source = File(dir, "type1.pdf")
        instrumentation.context.assets.open("inter-type1.pdf").use { input ->
            PDDocument.load(input).use { doc ->
                page(doc, doc.getPage(0).cosObject.getDictionaryObject(COSName.RESOURCES) as COSDictionary, "BT /F1 18 Tf 56.8 700 Td <010203040506> Tj ET")
                doc.save(source)
            }
        }
        val glyphs = { pdf: File ->
            PDDocument.load(pdf).use { doc ->
                val file = (fontsOf(doc).single().getDictionaryObject(COSName.FONT_DESC) as COSDictionary).getDictionaryObject(COSName.FONT_FILE) as COSStream
                Type1Forgetting.read(bytes(file), file.getInt(COSName.LENGTH1), file.getInt(COSName.LENGTH2))!!.names.toSet()
            }
        }
        assertTrue("The font has the name's letters to begin with", glyphs(source).containsAll(listOf("Eacute", "l", "o", "K", "j", "a", "r")))
        val result = forget(source, "type1-forgotten.pdf", going = setOf(0))
        assertEquals("The glyphs page 2 shows, the space and the one for a missing glyph", setOf(".notdef", "S", "i", "g", "n", "e", "d", "space"), glyphs(result))
        assertSamePage(source, result, 1)
    }

    @Test fun aFontAPageThatStaysNamesPOrParentIsStillThatPagesFont() {
        // Names a PDF's maker chose for a font. Elsewhere /P and /Parent lead up to a page or a
        // field: here they are the way to the font the page's text is in.
        val source = File(dir, "named-p.pdf")
        val texts = listOf("Wolfgang Tifflinger", "Terms for all", "Read them well")
        PDDocument().use { doc ->
            val own = subsetFont(doc)
            for ((i, key) in listOf("F2", "P", "Parent").withIndex()) {
                page(doc, dict("Font" to dict(key to own.cosObject)), "BT /$key 16 Tf 72 720 Td ${shown(own, texts[i])} Tj ET")
            }
            doc.save(source)
        }

        val result = forget(source, "named-p-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc ->
            val font = fontsOf(doc).single()
            assertNotNull("The font program is still there", program(font))
            assertEquals("The map has the letters pages 2 and 3 show, and no other", sorted(texts[1] + texts[2]), letters(font))
        }
        assertSamePage(source, result, 1)
        assertSamePage(source, result, 2)
    }

    @Test fun aType3FontKeepsTheDrawingsOfTheGlyphsAPageThatStaysShows() {
        val source = File(dir, "type3.pdf")
        PDDocument().use { doc ->
            fun proc(letter: Char) = stream(doc, "500 0 0 0 500 700 d1 0 0 500 700 re f % SECRET$letter")
            val type3 = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE3, "FontBBox" to array(0, 0, 500, 700), "FontMatrix" to array(0.001f, 0, 0, 0.001f, 0, 0),
                "CharProcs" to dict("a" to proc('a'), "b" to proc('b'), "c" to proc('c')),
                "Encoding" to dict("Type" to COSName.ENCODING, "Differences" to array(97, "a", "b", "c")),
                "FirstChar" to COSInteger.get(97), "LastChar" to COSInteger.get(99), "Widths" to array(500, 500, 500), "Resources" to COSDictionary(),
            )
            val shared = dict("Font" to dict("T3" to type3))
            for (text in listOf("abcab", "aa")) page(doc, shared, "BT /T3 20 Tf 72 700 Td ($text) Tj ET")
            doc.save(source)
        }

        val result = forget(source, "type3-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc ->
            val font = fontsOf(doc).single()
            val procs = font.getDictionaryObject(COSName.CHAR_PROCS) as COSDictionary
            val drawings = procs.keySet().associate { it.name to String(bytes(procs.getDictionaryObject(it) as COSStream), Charsets.ISO_8859_1) }
            assertTrue("a's drawing stays, b's and c's are gone: $drawings", "SECRETa" in drawings.getValue("a") && drawings.values.none { "SECRETb" in it || "SECRETc" in it })
            assertEquals("With their names, which no code has any more", setOf("a"), drawings.keys)
            assertEquals("Their widths too", listOf(500f, 0f, 0f), (font.getDictionaryObject(COSName.WIDTHS) as COSArray).map { (it.resolved() as COSNumber).floatValue() })
            val differences = ((font.getDictionaryObject(COSName.ENCODING) as COSDictionary).getDictionaryObject(COSName.DIFFERENCES) as COSArray)
                .map { item -> item.resolved().let { if (it is COSName) "/${it.name}" else (it as COSNumber).intValue().toString() } }
            assertEquals("And their names, each code still listed", listOf("97", "/a", "/.notdef", "/.notdef"), differences)
        }
        assertSamePage(source, result, 1)
    }

    /**
     * Chrome and Android write an emoji as a glyph of a Type 3 font that draws a picture, kept in
     * the font's own list, and name each glyph after its number in the font it came from; the codes
     * no page shows all name the empty glyph g0. The picture of a glyph only page 1 showed goes,
     * with its names, and its code is named as those no page shows.
     */
    @Test fun aGlyphThatDrawsAPictureLosesItWithItsNames() {
        val source = File(dir, "type3-pictures.pdf")
        PDDocument().use { doc ->
            fun picture(shade: Int) = doc.document.createCOSStream().apply {
                setItem(COSName.TYPE, COSName.XOBJECT)
                setItem(COSName.SUBTYPE, COSName.IMAGE)
                setInt(COSName.WIDTH, 4)
                setInt(COSName.HEIGHT, 4)
                setInt(COSName.BITS_PER_COMPONENT, 8)
                setItem(COSName.COLORSPACE, COSName.DEVICEGRAY)
                createOutputStream().use { out -> out.write(ByteArray(16) { shade.toByte() }) }
            }
            fun proc(name: String) = stream(doc, "1000 0 d0 q 1000 0 0 1000 0 0 cm /X$name Do Q")
            val type3 = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE3, "FontBBox" to array(0, 0, 1000, 1000), "FontMatrix" to array(0.001f, 0, 0, 0.001f, 0, 0),
                "CharProcs" to dict("g0" to stream(doc, "0 0 d0"), "g1A" to proc("g1A"), "g2B" to proc("g2B"), "g3C" to proc("g3C")),
                "Encoding" to dict("Type" to COSName.ENCODING, "Differences" to array(0, "g0", "g1A", "g2B", "g3C", "g0", "g0")),
                "FirstChar" to COSInteger.ZERO, "LastChar" to COSInteger.get(5), "Widths" to array(0, 1000, 1000, 1000, 0, 0),
                "Resources" to dict("XObject" to dict("Xg1A" to picture(40), "Xg2B" to picture(90), "Xg3C" to picture(140))),
            )
            val shared = dict("Font" to dict("T3" to type3))
            for (codes in listOf("<0102>", "<0103>")) page(doc, shared, "BT /T3 40 Tf 72 700 Td $codes Tj ET")
            doc.save(source)
        }

        val result = File(dir, "type3-pictures-redacted.pdf")
        PDDocument.load(source).use { doc ->
            val pages = doc.pages.toList()
            // As Redact PDF does it: what the page drew is noted first, then the fonts forget, then what no page draws any more is emptied.
            val drawn: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
            XObjectCleanup.drawnBy(pages[0], drawn)
            FontCleanup.forget(doc, listOf(pages[1]), listOf(pages[0]))
            pages[0].cosObject.removeItem(COSName.CONTENTS)
            pages[0].cosObject.removeItem(COSName.RESOURCES)
            XObjectCleanup.emptyUnused(doc, drawn, listOf(pages[1])) {}
            doc.save(result)
        }
        PDDocument.load(result).use { doc ->
            val font = fontsOf(doc).single()
            val procs = font.getDictionaryObject(COSName.CHAR_PROCS) as COSDictionary
            assertEquals("The glyph only page 1 showed is gone with its name", setOf("g0", "g1A", "g3C"), procs.keySet().map { it.name }.toSet())
            val pictures = (font.getDictionaryObject(COSName.RESOURCES) as COSDictionary).getDictionaryObject(COSName.XOBJECT) as COSDictionary
            assertEquals("And so is its picture, with the name it had in the font's list", setOf("Xg1A", "Xg3C"), pictures.keySet().map { it.name }.toSet())
            val differences = ((font.getDictionaryObject(COSName.ENCODING) as COSDictionary).getDictionaryObject(COSName.DIFFERENCES) as COSArray)
                .map { item -> item.resolved().let { if (it is COSName) "/${it.name}" else (it as COSNumber).intValue().toString() } }
            assertEquals("Its code is named as the codes no page shows", listOf("0", "/g0", "/g1A", "/g0", "/g3C", "/g0", "/g0"), differences)
        }
        assertFalse("Nothing of the picture is left in the file", String(result.readBytes(), Charsets.ISO_8859_1).contains("Xg2B"))
        assertSamePage(source, result, 1)
    }

    /**
     * A font is not left for a viewer to read another way. pdf.js takes a font without /BaseEncoding
     * whose /Differences list is empty for one with no encoding, and an empty /ToUnicode map for
     * none: the code only page 1 shows (Ø) stays listed, as /.notdef, and the map that lists only it
     * keeps it, giving no letter (U+FFFD). It takes widths that are all one for a fixed-pitch font's, and draws one that isn't
     * embedded so: page 2 shows only digits (the font has no other letters but Ø), and the widths
     * stay. So does the /W of a composite font whose CIDs left would all take its /DW.
     */
    @Test fun aFontIsNotLeftForAViewerToReadAnotherWay() {
        val source = File(dir, "custom-sans.pdf")
        PDDocument().use { doc ->
            val descriptor = dict(
                "Type" to COSName.FONT_DESC, "FontName" to name("MyCustomSans"), "Flags" to COSInteger.get(32), "FontBBox" to array(-166, -225, 1000, 931),
                "ItalicAngle" to COSInteger.ZERO, "Ascent" to COSInteger.get(718), "Descent" to COSInteger.get(-207), "CapHeight" to COSInteger.get(718), "StemV" to COSInteger.get(88),
            )
            val font = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TRUE_TYPE, "BaseFont" to name("MyCustomSans"), "FontDescriptor" to descriptor,
                "Encoding" to dict("Type" to COSName.ENCODING, "Differences" to array(128, "Oslash")),
                "FirstChar" to COSInteger.get(48), "LastChar" to COSInteger.get(128), "Widths" to array(*Array(81) { if (it < 10) 556 else if (it == 80) 778 else 0 }),
                "ToUnicode" to stream(doc, "/CIDInit /ProcSet findresource begin 12 dict begin begincmap /CMapName /Custom def 1 begincodespacerange <00> <FF> endcodespacerange 1 beginbfchar <80> <00D8> endbfchar endcmap CMapName currentdict /CMap defineresource pop end end"),
            )
            val resources = dict("Font" to dict("F1" to font))
            page(doc, resources, "BT /F1 20 Tf 72 700 Td <80> Tj ET")
            page(doc, resources, "BT /F1 20 Tf 72 700 Td (123) Tj ET")
            doc.save(source)
        }
        val widths = PDDocument.load(source).use { doc -> (fontsOf(doc).single().getDictionaryObject(COSName.WIDTHS) as COSArray).map { w -> (w.resolved() as COSNumber).intValue() } }

        val result = forget(source, "custom-sans-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc ->
            val font = fontsOf(doc).single()
            val differences = ((font.getDictionaryObject(COSName.ENCODING) as COSDictionary).getDictionaryObject(COSName.DIFFERENCES) as COSArray)
                .map { item -> item.resolved().let { if (it is COSName) "/${it.name}" else (it as COSNumber).intValue().toString() } }
            assertEquals("The code stays listed, without its name", listOf("128", "/.notdef"), differences)
            assertEquals("The map gives its code no letter", "\uFFFD", PDFontFactory.createFont(font).toUnicode(0x80))
            assertEquals("And no other", "\uFFFD", letters(font))
            assertEquals("The widths stay", widths, (font.getDictionaryObject(COSName.WIDTHS) as COSArray).map { (it.resolved() as COSNumber).intValue() })
        }
        assertSamePage(source, result, 1)

        // A composite font: page 1 shows "Wolfgang", page 2 "ooo", and /DW is o's width.
        val composite = File(dir, "dw.pdf")
        PDDocument().use { doc ->
            val font = subsetFont(doc)
            val resources = dict("Font" to dict("F1" to font.cosObject))
            page(doc, resources, "BT /F1 20 Tf 72 700 Td ${shown(font, "Wolfgang")} Tj ET")
            page(doc, resources, "BT /F1 20 Tf 72 700 Td ${shown(font, "ooo")} Tj ET")
            doc.save(composite)
        }
        val dw = File(dir, "dw-o.pdf")
        val w = PDDocument.load(composite).use { doc ->
            val (o, big) = TTFParser().parse(ttf()).use { font -> font.getUnicodeCmapLookup().let { it.getGlyphId('o'.code) to it.getGlyphId('W'.code) } }
            descendantOf(fontsOf(doc).single()).apply {
                setItem(COSName.DW, COSInteger.get(500))
                setItem(COSName.W, array(o, array(500), big, array(900)))
            }
            doc.save(dw)
            listOf(o, 500, big, 900)
        }
        PDDocument.load(forget(dw, "dw-forgotten.pdf", going = setOf(0))).use { doc ->
            val list = descendantOf(fontsOf(doc).single()).getDictionaryObject(COSName.W) as COSArray
            assertEquals("The composite font's /W stays whole", w, (0 until list.size()).map { (list.getObject(it) as? COSArray)?.let { one -> (one.getObject(0) as COSNumber).intValue() } ?: (list.getObject(it) as COSNumber).intValue() })
        }
    }

    /**
     * Helvetica, not embedded, its /Differences giving each letter the name WinAnsi gives it, with
     * widths of its own: PDFBox takes it for the standard Helvetica only while each name is the
     * encoding's, and otherwise draws each glyph as wide as /Widths says. Its names stay.
     */
    @Test fun aStandardFontThatIsNotEmbeddedKeepsItsGlyphNames() {
        val source = File(dir, "standard-names.pdf")
        PDDocument().use { doc ->
            val font = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE1, "BaseFont" to name("Helvetica"),
                "Encoding" to dict("Type" to COSName.ENCODING, "BaseEncoding" to COSName.WIN_ANSI_ENCODING, "Differences" to array(65, *('A'..'Z').map(Char::toString).toTypedArray())),
                "FirstChar" to COSInteger.get(65), "LastChar" to COSInteger.get(90), "Widths" to array(*Array(26) { 600 + 10 * it }),
            )
            val resources = dict("Font" to dict("F1" to font))
            page(doc, resources, "BT /F1 40 Tf 72 700 Td (XYZ) Tj ET")
            page(doc, resources, "BT /F1 40 Tf 72 700 Td (KEEP) Tj ET")
            doc.save(source)
        }
        fun names(font: COSDictionary) = ((font.getDictionaryObject(COSName.ENCODING) as COSDictionary).getDictionaryObject(COSName.DIFFERENCES) as COSArray).map { it.resolved().toString() }
        fun drawn(file: File) = PDDocument.load(file).use { doc ->
            PDFRenderer(doc).renderImage(1, 2f).let { IntArray(it.width * it.height).also { pixels -> it.getPixels(pixels, 0, it.width, 0, 0, it.width, it.height) } }
        }
        val before = PDDocument.load(source).use { doc -> names(fontsOf(doc).single()) }

        val result = forget(source, "standard-names-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc ->
            val font = fontsOf(doc).single()
            assertEquals("The names stay as they were", before, names(font))
            assertTrue("PDFBox still takes the font for Helvetica", PDType1Font(font).isStandard14)
            val widths = (font.getDictionaryObject(COSName.WIDTHS) as COSArray).map { (it.resolved() as COSNumber).intValue() }
            assertEquals("The widths of X, Y and Z go all the same", listOf(0, 0, 0), widths.takeLast(3))
        }
        assertTrue("PDFBox draws page 2 as before", drawn(source).contentEquals(drawn(result)))
        assertSamePage(source, result, 1)
    }

    /**
     * A map nested deeper than PDFBox reads (it reads an array in an array by calling itself), in a
     * font both pages show: the font stays whole, and nothing fails.
     */
    @Test fun aMapNestedTooDeepLeavesTheFontWhole() {
        val source = File(dir, "deep-map.pdf")
        PDDocument().use { doc ->
            val font = helvetica().apply { setItem(COSName.TO_UNICODE, stream(doc, "/CIDInit /ProcSet findresource begin\n" + "[".repeat(300_000))) }
            val resources = dict("Font" to dict("F1" to font))
            page(doc, resources, "BT /F1 12 Tf 72 700 Td (Secret) Tj ET")
            page(doc, resources, "BT /F1 12 Tf 72 700 Td (Kept) Tj ET")
            doc.save(source)
        }
        val map = PDDocument.load(source).use { doc -> map(fontsOf(doc).single())!! }
        val result = forget(source, "deep-map-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc -> assertArrayEquals("The map stays whole", map, map(fontsOf(doc).single())) }
    }

    /**
     * A text field on the page that stays, its look drawn with a font named in the look's own
     * resources (as pdf-lib makes one), not in the form's: a viewer draws the field again with it,
     * once a value is typed, and pdf.js looks for it there. That font stays whole, though only page
     * 1 shows the other letters with it.
     */
    @Test fun theFontAFieldIsDrawnWithStaysWhole() {
        val source = File(dir, "field-font.pdf")
        PDDocument().use { doc ->
            val font = subsetFont(doc)
            page(doc, dict("Font" to dict("F1" to font.cosObject)), "BT /F1 20 Tf 72 700 Td ${shown(font, "Wolfgang Tifflinger")} Tj ET")
            page(doc, dict("Font" to dict("F2" to helvetica())), "BT /F2 12 Tf 72 700 Td (Name:) Tj ET")
            val look = stream(
                doc, "/Tx BMC BT /F1 12 Tf 2 4 Td ${shown(font, "gnome")} Tj ET EMC",
                "Type" to COSName.XOBJECT, "Subtype" to COSName.FORM, "BBox" to array(0, 0, 200, 20), "Resources" to dict("Font" to dict("F1" to font.cosObject)),
            )
            val field = dict(
                "Type" to name("Annot"), "Subtype" to name("Widget"), "FT" to name("Tx"), "T" to COSString("name"), "V" to COSString("gnome"),
                "DA" to COSString("/F1 12 Tf 0 g"), "Rect" to array(120, 695, 320, 715), "AP" to dict("N" to look),
            )
            doc.getPage(1).cosObject.setItem(COSName.ANNOTS, array(field))
            doc.documentCatalog.cosObject.setItem(COSName.ACRO_FORM, dict("Fields" to array(field)))
            doc.save(source)
        }
        val (map, program) = PDDocument.load(source).use { doc -> fontsOf(doc).first { program(it) != null }.let { map(it)!! to program(it)!! } }

        val result = forget(source, "field-font-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc ->
            val font = fontsOf(doc).first { program(it) != null }
            assertArrayEquals("The field's font keeps its map", map, map(font))
            assertArrayEquals("And its program", program, program(font))
        }
        assertSamePage(source, result, 1)
    }

    /**
     * A PDF whose page 1 shows [going] and page 2 "WW" twice on each of 40 lines, the gap between
     * them growing a quarter point a line, in the font [make] gives: its dictionary, how it writes
     * text, and how wide "WW" is at 20 points.
     */
    private fun gaps(name: String, going: String, make: (PDDocument) -> Triple<COSDictionary, (String) -> String, Float>): File = File(dir, name).also { file ->
        PDDocument().use { doc ->
            val (font, write, wide) = make(doc)
            val resources = dict("Font" to dict("F1" to font))
            page(doc, resources, "BT /F1 20 Tf 72 700 Td ${write(going)} Tj ET")
            page(doc, resources, (0 until 40).joinToString("\n") { "BT /F1 20 Tf 50 ${800 - 19 * it} Td ${write("WW")} Tj ${wide + 0.25f * (it + 1)} 0 Td ${write("WW")} Tj ET" })
            doc.save(file)
        }
    }

    @Test fun aPageThatStaysCopiesOutWithItsSpacesWhereTheyWere() {
        // PDFBox copies out a space where a gap is wider than a part of the font's space. That width
        // comes from the code that gives a space, else from code 32, else from the average of the
        // widths. Only the page that goes shows a space: the space and the widths must stay all the same.
        val composite = gaps("space-composite.pdf", "A B C") { doc ->
            val font = subsetFont(doc)
            Triple(font.cosObject, { text: String -> shown(font, text) }, font.getStringWidth("WW") / 1000 * 20)
        }
        val plain = gaps("space-plain.pdf", "A B C") { _ ->
            // A TrueType font that isn't embedded, without a map: its space is as wide as /Widths says.
            val descriptor = dict(
                "Type" to COSName.FONT_DESC, "FontName" to name("Verdana"), "Flags" to COSInteger.get(32), "FontBBox" to array(-166, -225, 1000, 931),
                "ItalicAngle" to COSInteger.ZERO, "Ascent" to COSInteger.get(718), "Descent" to COSInteger.get(-207), "CapHeight" to COSInteger.get(718), "StemV" to COSInteger.get(88),
            )
            val font = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TRUE_TYPE, "BaseFont" to name("Verdana"), "Encoding" to COSName.WIN_ANSI_ENCODING,
                "FirstChar" to COSInteger.get(32), "LastChar" to COSInteger.get(126), "Widths" to array(352, *Array(94) { 556 }), "FontDescriptor" to descriptor,
            )
            Triple(font, { text: String -> "($text)" }, 2 * 556 * 20 / 1000f)
        }
        val type3 = gaps("space-type3.pdf", "ijkl") { doc ->
            // A Type 3 font without a space, as TeX's bitmap fonts: the average of its widths is taken for one.
            fun proc(width: Int) = stream(doc, "$width 0 0 0 $width 700 d1 0 0 ${width / 2} 700 re f")
            val font = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE3, "FontBBox" to array(0, 0, 1000, 700), "FontMatrix" to array(0.001f, 0, 0, 0.001f, 0, 0),
                "CharProcs" to dict("W" to proc(1000), "i" to proc(100), "j" to proc(100), "k" to proc(100), "l" to proc(100)),
                "Encoding" to dict("Type" to COSName.ENCODING, "Differences" to array(87, "W", 105, "i", "j", "k", "l")),
                "FirstChar" to COSInteger.get(87), "LastChar" to COSInteger.get(108),
                "Widths" to array(*Array(22) { if (it == 0) 1000 else if (it >= 18) 100 else 0 }), "Resources" to COSDictionary(),
            )
            Triple(font, { text: String -> "($text)" }, 40f)
        }
        for (source in listOf(composite, plain, type3)) {
            val lines = text(source, 1).lines()
            assertTrue("${source.name}: some gaps copy out as a space, some not", "WW WW" in lines && "WWWW" in lines)
            val result = forget(source, source.name.replace(".pdf", "-forgotten.pdf"), going = setOf(0))
            assertSamePage(source, result, 1)
            // And the letters only page 1 showed are gone all the same.
            PDDocument.load(result).use { doc ->
                val font = fontsOf(doc).single()
                when (source) {
                    composite -> assertEquals("W", letters(font))
                    plain -> assertEquals(listOf(352, 0, 0, 0), " ABC".map { ((font.getDictionaryObject(COSName.WIDTHS) as COSArray).getObject(it.code - 32) as COSNumber).intValue() })
                    else -> {
                        val procs = font.getDictionaryObject(COSName.CHAR_PROCS) as COSDictionary
                        assertEquals("The glyphs only page 1 showed are gone", setOf("W"), procs.keySet().map { it.name }.toSet())
                    }
                }
            }
        }
    }

    /**
     * pdf.js draws a code of a Type 1 font it has no program for, whose glyph has no name (code 128
     * in the standard encoding) and no width, as wide as code 32 (else 1, i or I). Here code 32 is a
     * letter (/Differences gives it A) only page 1 shows, and the map gives code 129 the space: code
     * 32 keeps its width all the same, Z forgets its own, and PDFBox and Android draw page 2 as before.
     */
    @Test fun aType1FontKeepsTheWidthPdfjsTakesForItsSpace() {
        val source = File(dir, "pdfjs-space.pdf")
        PDDocument().use { doc ->
            val descriptor = dict(
                "Type" to COSName.FONT_DESC, "FontName" to name("Usugami-Sans"), "Flags" to COSInteger.get(32), "FontBBox" to array(-166, -225, 1000, 931),
                "ItalicAngle" to COSInteger.ZERO, "Ascent" to COSInteger.get(718), "Descent" to COSInteger.get(-207), "CapHeight" to COSInteger.get(718), "StemV" to COSInteger.get(88),
            )
            val font = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE1, "BaseFont" to name("Usugami-Sans"), "FontDescriptor" to descriptor,
                "Encoding" to dict("Type" to COSName.ENCODING, "Differences" to array(32, "A")),
                "FirstChar" to COSInteger.get(32), "LastChar" to COSInteger.get(129), "Widths" to array(*Array(98) { if (it == 0) 667 else if (it == 96) 0 else if (it == 97) 278 else 500 }),
                "ToUnicode" to stream(doc, "/CIDInit /ProcSet findresource begin 12 dict begin begincmap /CMapName /U def 1 begincodespacerange <00> <FF> endcodespacerange 1 beginbfchar <81> <0020> endbfchar endcmap CMapName currentdict /CMap defineresource pop end end"),
            )
            val resources = dict("Font" to dict("F1" to helvetica(), "FT" to font))
            page(doc, resources, "BT /F1 12 Tf 72 760 Td (PAGE 1) Tj ET BT /FT 30 Tf 72 600 Td ( Z) Tj ET")
            page(doc, resources, "BT /F1 12 Tf 72 760 Td (PAGE 2) Tj ET BT /FT 30 Tf 72 600 Td (Hello\\200World) Tj ET")
            doc.save(source)
        }
        fun drawn(file: File, index: Int) = PDDocument.load(file).use { doc ->
            PDFRenderer(doc).renderImage(index, 2f).let { IntArray(it.width * it.height).also { pixels -> it.getPixels(pixels, 0, it.width, 0, 0, it.width, it.height) } }
        }

        val result = forget(source, "pdfjs-space-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc ->
            val widths = (fontsOf(doc).first { it.getCOSName(COSName.BASE_FONT)?.name == "Usugami-Sans" }.getDictionaryObject(COSName.WIDTHS) as COSArray)
            assertEquals("Code 32 keeps its width, Z forgets its own", listOf(667, 0, 0, 278), listOf(32, 90, 128, 129).map { (widths.getObject(it - 32) as COSNumber).intValue() })
        }
        assertTrue("PDFBox draws page 2 as before", drawn(source, 1).contentEquals(drawn(result, 1)))
        assertSamePage(source, result, 1)
    }

    /**
     * A font whose map gives no space: PDFBox takes the width of the space from code 32 in the font,
     * so that code keeps its width and glyph. Its letter in the map (f, as a font that numbers its
     * letters as the text first uses them has it) goes all the same where only the page that goes
     * showed it.
     */
    @Test fun aMapForgetsCode32sLetterWhereItGivesNoSpace() {
        val source = File(dir, "map-code32.pdf")
        PDDocument().use { doc ->
            val descriptor = dict(
                "Type" to COSName.FONT_DESC, "FontName" to name("Usugami-Serif"), "Flags" to COSInteger.get(32), "FontBBox" to array(-166, -225, 1000, 931),
                "ItalicAngle" to COSInteger.ZERO, "Ascent" to COSInteger.get(718), "Descent" to COSInteger.get(-207), "CapHeight" to COSInteger.get(718), "StemV" to COSInteger.get(88),
            )
            val font = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TRUE_TYPE, "BaseFont" to name("Usugami-Serif"), "Encoding" to COSName.WIN_ANSI_ENCODING,
                "FirstChar" to COSInteger.get(32), "LastChar" to COSInteger.get(66), "Widths" to array(*Array(35) { if (it == 0) 278 else 556 }), "FontDescriptor" to descriptor,
                "ToUnicode" to stream(doc, "/CIDInit /ProcSet findresource begin 12 dict begin begincmap /CMapName /U def 1 begincodespacerange <00> <FF> endcodespacerange 1 beginbfchar <20> <0066> endbfchar 2 beginbfrange <30> <39> <0030> <41> <42> <0041> endbfrange endcmap CMapName currentdict /CMap defineresource pop end end"),
            )
            val resources = dict("Font" to dict("F1" to font))
            page(doc, resources, "BT /F1 20 Tf 72 700 Td ( AB) Tj ET")
            page(doc, resources, "BT /F1 20 Tf 72 700 Td (01234) Tj 100 0 Td (56789) Tj ET")
            doc.save(source)
        }
        val space = PDDocument.load(source).use { doc ->
            val font = fontsOf(doc).single()
            assertEquals("The map has f to begin with", "0123456789ABf", letters(font))
            PDFontFactory.createFont(font).spaceWidth
        }

        val result = forget(source, "map-code32-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc ->
            val font = fontsOf(doc).single()
            assertEquals("The map has the digits page 2 shows, and no f", "0123456789", letters(font))
            assertEquals("Code 32 keeps its width", 278, ((font.getDictionaryObject(COSName.WIDTHS) as COSArray).getObject(0) as COSNumber).intValue())
            assertEquals("PDFBox takes the space as wide as before", space, PDFontFactory.createFont(font).spaceWidth)
        }
        assertSamePage(source, result, 1)
    }

    /** Two pages, "Wolfgang Tifflinger" then "gnome", in the phone's TrueType font as a one-byte font with /WinAnsiEncoding and the descriptor [flags]. */
    private fun winAnsi(name: String, flags: Int): Pair<File, ByteArray> {
        val ttf = ttf().readBytes()
        val file = File(dir, name)
        PDDocument().use { doc ->
            val descriptor = dict(
                "Type" to COSName.FONT_DESC, "FontName" to name("Serif"), "Flags" to COSInteger.get(flags.toLong()), "FontBBox" to array(-500, -300, 1300, 1000),
                "ItalicAngle" to COSInteger.ZERO, "Ascent" to COSInteger.get(900), "Descent" to COSInteger.get(-250), "CapHeight" to COSInteger.get(700),
                "StemV" to COSInteger.get(80), "FontFile2" to stream(doc, ttf, "Length1" to COSInteger.get(ttf.size.toLong())),
            )
            val font = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TRUE_TYPE, "BaseFont" to name("Serif"), "Encoding" to COSName.WIN_ANSI_ENCODING,
                "FirstChar" to COSInteger.get(32), "LastChar" to COSInteger.get(126), "Widths" to array(*Array(95) { 556 }), "FontDescriptor" to descriptor,
            )
            for (text in listOf("Wolfgang Tifflinger", "gnome")) page(doc, dict("Font" to dict("F1" to font)), "BT /F1 20 Tf 72 700 Td ($text) Tj ET")
            doc.save(file)
        }
        return file to ttf
    }

    /**
     * A one-byte TrueType font that names its letters (/WinAnsiEncoding, not symbolic), as Word
     * embeds its fonts: a code leads to its glyph by the letter's name and the program's Unicode
     * table. The glyphs of the letters only the page that goes showed are blanked, and the
     * program's table of characters no longer lists them; the page that stays looks as before.
     */
    @Test fun aOneByteFontThatNamesItsLettersForgetsTheLettersOnlyThePageThatGoesShowed() {
        val (winAnsi, ttf) = winAnsi("winansi-named.pdf", flags = 32)
        val whole = Glyphs(ttf)
        val cut = forget(winAnsi, "winansi-named-forgotten.pdf", going = setOf(0))
        PDDocument.load(cut).use { doc ->
            val font = fontsOf(doc).single()
            val program = program(font)!!
            val glyphs = Glyphs(program)
            assertTrue("The program keeps its glyph numbers and its checksum is right", glyphs.count == whole.count && glyphs.sound)
            assertTrue("The glyphs of W, l, f, a, T, i and r are blank: ${glyphs.outlined} of ${whole.outlined}", glyphs.outlined < whole.outlined && glyphs.outlined >= whole.outlined - 7)
            val (before, after) = listOf(ttf, program).map { bytes -> TTFParser(true).parse(ByteArrayInputStream(bytes)) }
            try {
                val was = before.cmap.getSubtable(3, 1)
                val now = after.cmap.getSubtable(3, 1)
                for (c in "WlfaTir") {
                    assertTrue("The font had a glyph for $c", was.getGlyphId(c.code) != 0)
                    assertEquals("The program's own table no longer lists $c", 0, now.getGlyphId(c.code))
                    assertEquals("The glyph of $c has no outline left", 0, after.glyph.getGlyph(was.getGlyphId(c.code))?.numberOfContours?.toInt() ?: 0)
                }
                for (c in "gnome Z") assertEquals("$c leads to the glyph it led to", was.getGlyphId(c.code), now.getGlyphId(c.code))
                for (c in "gnomeZ") assertTrue("The glyph of $c keeps its outline", after.glyph.getGlyph(now.getGlyphId(c.code)).numberOfContours.toInt() != 0)
            } finally {
                before.close()
                after.close()
            }
            val widths = (font.getDictionaryObject(COSName.WIDTHS) as COSArray).map { (it.resolved() as COSNumber).intValue() }
            fun widthOf(c: Char) = widths[c.code - 32]
            assertEquals("The widths of W, l, f... are gone, those of g, n, o, e and the space stay", "Wolfgang Tifflinger".map { if (it in "gnome ") 556 else 0 }, "Wolfgang Tifflinger".map(::widthOf))
        }
        assertSamePage(winAnsi, cut, 1)
        assertTrue(text(cut, 1).contains("gnome"))
    }

    @Test fun fontsThatAreNotFullyUnderstoodAreLeftWhole() {
        // A one-byte TrueType font with a named encoding (WinAnsi) that says it is symbolic: viewers
        // then differ in where they look a code's glyph up first. Its program stays byte for byte;
        // the widths of the letters gone are gone.
        val (winAnsi, ttf) = winAnsi("winansi.pdf", flags = 4)
        val cut = forget(winAnsi, "winansi-forgotten.pdf", going = setOf(0))
        PDDocument.load(cut).use { doc ->
            val font = fontsOf(doc).single()
            assertArrayEquals("A TrueType program with a named encoding that says it is symbolic is the same, byte for byte", ttf, program(font))
            val widths = (font.getDictionaryObject(COSName.WIDTHS) as COSArray).map { (it.resolved() as COSNumber).intValue() }
            fun widthOf(c: Char) = widths[c.code - 32]
            assertEquals("The widths of W, l, f... are gone, those of g, n, o, e and the space stay", "Wolfgang Tifflinger".map { if (it in "gnome ") 556 else 0 }, "Wolfgang Tifflinger".map(::widthOf))
            assertEquals("So does m's, and those of letters no page shows", listOf(556, 556), listOf(widthOf('m'), widthOf('Z')))
        }
        assertSamePage(winAnsi, cut, 1)

        // A composite font whose codes aren't its glyphs' numbers (another CMap): map and program as they were.
        val source = sharedFont("another-cmap-source.pdf")
        val otherCmap = File(dir, "another-cmap.pdf")
        PDDocument.load(source).use { doc ->
            fontsOf(doc).single().setItem(COSName.ENCODING, name("UniGB-UCS2-H"))
            doc.save(otherCmap)
        }
        val (map, program) = PDDocument.load(otherCmap).use { doc -> fontsOf(doc).single().let { map(it)!! to program(it)!! } }
        PDDocument.load(forget(otherCmap, "another-cmap-forgotten.pdf", going = setOf(0))).use { doc ->
            val font = fontsOf(doc).single()
            assertArrayEquals("Another CMap: the map is the same", map, map(font))
            assertArrayEquals("Another CMap: the program is the same", program, program(font))
        }
    }

    @Test fun aPageThatStaysAndCannotBeReadLeavesTheFontsItReachesWhole() {
        // A page that stays with an operator the PDF format hasn't, too many numbers for one, or a
        // name that leads nowhere: it might show any letter, so every font is as it was. Text a form
        // shows with the font its page set is read, as is text a shading pattern's soft mask shows:
        // the map keeps its letters, and loses the rest.
        fun make(name: String, staying: String): File = File(dir, name).also { file ->
            PDDocument().use { doc ->
                val font = subsetFont(doc)
                val form = stream(doc, "BT 72 600 Td ${shown(font, "gnome")} Tj ET", "Type" to COSName.XOBJECT, "Subtype" to COSName.FORM, "BBox" to array(0, 0, 595, 842))
                // A shading pattern whose graphics state has a soft mask that shows text.
                val mask = stream(
                    doc, "BT /F1 20 Tf 72 600 Td ${shown(font, "gnome")} Tj ET", "Type" to COSName.XOBJECT, "Subtype" to COSName.FORM, "BBox" to array(0, 0, 595, 842),
                    "Group" to dict("S" to name("Transparency"), "CS" to COSName.DEVICEGRAY),
                )
                val shading = dict(
                    "ShadingType" to COSInteger.get(2), "ColorSpace" to COSName.DEVICEGRAY, "Coords" to array(0, 0, 595, 0),
                    "Function" to dict("FunctionType" to COSInteger.get(2), "Domain" to array(0, 1), "C0" to array(0), "C1" to array(1), "N" to COSInteger.ONE),
                )
                val pattern = dict(
                    "Type" to name("Pattern"), "PatternType" to COSInteger.get(2), "Shading" to shading,
                    "ExtGState" to dict("SMask" to dict("Type" to name("Mask"), "S" to name("Luminosity"), "G" to mask)),
                )
                val shared = dict("Font" to dict("F1" to font.cosObject), "XObject" to dict("Fm" to form), "Pattern" to dict("Sh" to pattern))
                page(doc, shared, "BT /F1 20 Tf 72 700 Td ${shown(font, "Wolfgang Tifflinger")} Tj ET")
                page(doc, shared, staying.replace("GNOME", shown(font, "gnome")))
                doc.save(file)
            }
        }
        val plain = "BT /F1 20 Tf 72 700 Td GNOME Tj ET"
        for ((name, staying) in listOf("unknown-operator" to "$plain 1 2 3 unknownop", "too-many-operands" to "$plain 0 0 0 0 rg", "nowhere" to "$plain /F9 Do")) {
            val source = make("$name.pdf", staying)
            val (map, program) = PDDocument.load(source).use { doc -> fontsOf(doc).single().let { map(it)!! to program(it)!! } }
            PDDocument.load(forget(source, "$name-forgotten.pdf", going = setOf(0))).use { doc ->
                val font = fontsOf(doc).single()
                assertArrayEquals("$name: the map is the same", map, map(font))
                assertArrayEquals("$name: the program is the same", program, program(font))
            }
        }
        val form = make("form.pdf", "q BT /F1 20 Tf ET /Fm Do Q")
        val result = forget(form, "form-forgotten.pdf", going = setOf(0))
        PDDocument.load(result).use { doc -> assertEquals("A form drawn with the font its page set", "egmno", letters(fontsOf(doc).single())) }
        assertSamePage(form, result, 1)
        val shaded = make("shaded.pdf", "q /Pattern cs /Sh scn 0 0 595 842 re f Q")
        PDDocument.load(forget(shaded, "shaded-forgotten.pdf", going = setOf(0))).use { doc ->
            assertEquals("Text a shading pattern's soft mask shows", "egmno", letters(fontsOf(doc).single()))
        }

        // Stopping: what the check throws comes through as it is.
        val stop = IllegalStateException("stopped")
        PDDocument.load(form).use { doc ->
            try {
                FontCleanup.forget(doc, listOf(doc.getPage(1)), listOf(doc.getPage(0))) { throw stop }
                fail("Not stopped")
            } catch (e: IllegalStateException) {
                assertSame(stop, e)
            }
        }
    }

    @Test fun numberingAgainStoppedAtAnyPointLeavesNothingHalfDone() {
        // Stopped at each of its checks in turn, Redact's call leaves every font either numbered
        // again with the page's strings, or neither: the page that stays still looks as it did.
        val source = libreOfficeLetter()
        var checks = 0
        PDDocument.load(source).use { doc -> FontCleanup.forget(doc, listOf(doc.getPage(1)), listOf(doc.getPage(0)), renumber = true) { checks++ } }
        assertTrue("It checks more than once: $checks", checks > 1)
        val stop = IllegalStateException("stopped")
        for (at in 1..checks) {
            val out = File(dir, "stopped-$at.pdf")
            PDDocument.load(source).use { doc ->
                var count = 0
                try {
                    FontCleanup.forget(doc, listOf(doc.getPage(1)), listOf(doc.getPage(0)), renumber = true) { if (++count == at) throw stop }
                    fail("Not stopped at check $at")
                } catch (e: IllegalStateException) {
                    assertSame(stop, e)
                }
                doc.save(out)
            }
            assertSamePage(source, out, 1)
        }
    }

    @Test fun aPartOfASplitForgetsWhatTheOtherPartsShowOnceItIsAFileOfItsOwn() {
        val source = sharedFont("split-source.pdf")
        val parts = PDDocument.load(source).use { whole ->
            val font = fontsOf(whole).single()
            val (map, program) = map(font)!! to program(font)!!
            val parts = whole.pages.mapIndexed { index, page ->
                File(dir, "split-part${index + 1}.pdf").also { file ->
                    PDDocument().use { part ->
                        val imported = part.importPage(page)
                        // As Split makes a part, it holds the very fonts of the PDF it comes from:
                        // changed in place, they would change for the other parts too.
                        val fontOf = { p: PDPage -> ((p.cosObject.getDictionaryObject(COSName.RESOURCES) as COSDictionary).getDictionaryObject(COSName.FONT) as COSDictionary).getDictionaryObject(name("F1")) }
                        assertSame(fontOf(page), fontOf(imported))
                        // So the part is saved and read again first: then its fonts are its own.
                        val saved = ByteArrayOutputStream().also { part.save(it) }.toByteArray()
                        PDDocument.load(saved).use { own ->
                            FontCleanup.forget(own, own.pages.toList(), emptyList(), everyFont = true)
                            own.save(file)
                        }
                    }
                }
            }
            assertArrayEquals("The PDF split keeps its map", map, map(font))
            assertArrayEquals("And its program", program, program(font))
            parts
        }
        for ((index, part) in parts.withIndex()) {
            PDDocument.load(part).use { doc ->
                assertEquals("Part ${index + 1}'s map has its own page's letters, and no other", sorted(listOf("Wolfgang Tifflinger", "gnome")[index]), letters(fontsOf(doc).single()))
            }
            assertSamePage(source, part, 0, was = index)
        }
    }
}
