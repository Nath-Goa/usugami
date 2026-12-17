package io.github.nath_goa.usugami.core.flow

import io.github.nath_goa.usugami.core.image.TestImages
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Document
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import javax.imageio.ImageIO
import javax.xml.parsers.DocumentBuilderFactory

class EpubWriterTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun theBookHoldsEveryKindOfBlockAsWellFormedXhtmlAfterItsStoredMimetype() {
        val media = folder.newFolder("media")
        File(media, "p0001-1.jpg").writeBytes(TestImages.jpeg(TestImages.pattern(40, 30)))
        File(media, "p0002-1.png").outputStream().use { ImageIO.write(TestImages.pattern(20, 20), "png", it) }
        val hostile = "A & B < C > D \"E\" 'F' ]]> G\u0000\u0007\u001B\u0085 H \uD800 I \uDC00 J ￾ K 😀"
        val doc = FlowDocument(
            title = "Title & <more>", author = "Ann\u0001 Author", language = "en", name = "Report",
            pageWidth = 595f, pageHeight = 842f, bodySize = 11f, bodyFamily = FlowFamily.SERIF,
            blocks = listOf(
                FlowParagraph(listOf(FlowRun("Chapter one")), size = 20f, page = 0, heading = 1),
                FlowParagraph(
                    listOf(FlowRun("plain "), FlowRun("bold", bold = true), FlowRun(" italic", italic = true), FlowRun("2", raised = true), FlowRun(" line\nnext\tcolumn")),
                    size = 11f, page = 0,
                ),
                FlowParagraph(listOf(FlowRun(hostile)), size = 11f, page = 0),
                FlowParagraph(listOf(FlowRun("an item")), size = 11f, page = 0, marker = "(iv)"),
                FlowTable(listOf(listOf(listOf(FlowParagraph(listOf(FlowRun("cell a")), 11f, 0)), emptyList()), listOf(emptyList())), page = 0),
                FlowPicture("p0001-1.jpg", 200f, 150f, page = 0),
                FlowPicture("missing.jpg", 200f, 150f, page = 0),
                FlowParagraph(listOf(FlowRun("שלום עולם")), size = 11f, page = 1, rtl = true, heading = 2),
                FlowPicture("p0002-1.png", 595f, 842f, page = 1, wholePage = true),
                FlowPicture("p0001-1.jpg", 100f, 75f, page = 1),
            ),
            outline = listOf(FlowOutlineEntry("Chapter one", 1, 0), FlowOutlineEntry("", 3, 7)),
        )
        val bytes = ByteArrayOutputStream().also { EpubWriter.write(doc, media, it, {}, modified = 1_764_800_000_000L) }.toByteArray()

        // The mimetype comes first, stored, with no extra field, so readers find it at a fixed place.
        assertEquals("mimetype", String(bytes, 30, 8, Charsets.US_ASCII))
        assertEquals(0, (bytes[8].toInt() and 0xFF) or (bytes[9].toInt() and 0xFF shl 8))
        assertEquals(0, (bytes[28].toInt() and 0xFF) or (bytes[29].toInt() and 0xFF shl 8))
        assertEquals("application/epub+zip", String(bytes, 38, 20, Charsets.US_ASCII))

        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name != "mimetype") assertEquals(entry.name, ZipEntry.DEFLATED, entry.method)
                entries[entry.name] = zip.readBytes()
            }
        }
        // A page drawn as a picture has a chapter of its own, and so does what follows it.
        assertEquals(
            setOf(
                "mimetype", "META-INF/container.xml", "OEBPS/style.css", "OEBPS/text/ch0001.xhtml", "OEBPS/text/ch0002.xhtml",
                "OEBPS/text/ch0003.xhtml", "OEBPS/images/image1.jpg", "OEBPS/images/image2.png", "OEBPS/nav.xhtml", "OEBPS/toc.ncx", "OEBPS/content.opf",
            ),
            entries.keys,
        )
        assertArrayEquals(File(media, "p0001-1.jpg").readBytes(), entries["OEBPS/images/image1.jpg"])
        val xml = entries.filterKeys { !it.startsWith("OEBPS/images/") && it != "mimetype" && !it.endsWith(".css") }.mapValues { parse(it.value) }

        val opf = xml.getValue("OEBPS/content.opf")
        assertTrue(text(opf, "identifier").matches(Regex("urn:uuid:[0-9a-f]{8}-[0-9a-f]{4}-5[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")))
        assertEquals("Title & <more>", text(opf, "title"))
        assertEquals("Ann Author", text(opf, "creator"))
        assertEquals("en", text(opf, "language"))
        assertEquals("2025-12-03T22:13:20Z", text(opf, "meta"))
        val types = opf.getElementsByTagNameNS("*", "item").let { items -> (0 until items.length).associate { i -> items.item(i).attributes.let { it.getNamedItem("href").nodeValue to it.getNamedItem("media-type").nodeValue } } }
        assertEquals("image/jpeg", types["images/image1.jpg"])
        assertEquals("image/png", types["images/image2.png"])
        assertEquals(3, opf.getElementsByTagNameNS("*", "itemref").length)

        val first = xml.getValue("OEBPS/text/ch0001.xhtml")
        val body = text(first, "body")
        assertTrue(body, body.contains("A & B < C > D \"E\" 'F' ]]> G H  I  J  K 😀"))
        assertTrue(body, body.contains("(iv) an item"))
        assertEquals("bold", text(first, "strong"))
        assertEquals(" italic", text(first, "em"))
        assertEquals("2", text(first, "sup"))
        assertEquals(1, first.getElementsByTagNameNS("*", "br").length)
        assertEquals(1, first.getElementsByTagNameNS("*", "table").length)
        assertEquals("cell a", text(first, "td").trim())
        assertEquals(1, first.getElementsByTagNameNS("*", "img").length)
        val heading = xml.getValue("OEBPS/text/ch0001.xhtml").getElementsByTagNameNS("*", "h2").item(0)
        assertEquals("rtl", heading.attributes.getNamedItem("dir").nodeValue)
        val page = xml.getValue("OEBPS/text/ch0002.xhtml").getElementsByTagNameNS("*", "img").item(0)
        assertEquals("../images/image2.png", page.attributes.getNamedItem("src").nodeValue)
        assertFalse(String(entries.getValue("OEBPS/text/ch0001.xhtml")).contains("missing"))

        // The contents lead to the blocks; an entry without a title takes its heading's.
        val links = xml.getValue("OEBPS/nav.xhtml").getElementsByTagNameNS("*", "a")
        assertEquals("text/ch0001.xhtml#b0", links.item(0).attributes.getNamedItem("href").nodeValue)
        assertEquals("text/ch0001.xhtml#b7", links.item(1).attributes.getNamedItem("href").nodeValue)
        assertEquals("שלום עולם", links.item(1).textContent)
        assertEquals(text(opf, "identifier"), xml.getValue("OEBPS/toc.ncx").getElementsByTagNameNS("*", "meta").item(0).attributes.getNamedItem("content").nodeValue)

        // The same input gives the same bytes.
        assertArrayEquals(bytes, ByteArrayOutputStream().also { EpubWriter.write(doc, media, it, {}, modified = 1_764_800_000_000L) }.toByteArray())
    }

    @Test
    fun aBookMadeWhileThePhonesClockReadsBefore1980HasItsMimetypeWithoutAnExtraField() {
        val doc = FlowDocument(
            title = null, author = null, language = null, name = "Clock", pageWidth = 595f, pageHeight = 842f, bodySize = 11f,
            bodyFamily = FlowFamily.SERIF, blocks = listOf(FlowParagraph(listOf(FlowRun("Text")), size = 11f, page = 0)), outline = emptyList(),
        )
        for (modified in listOf(0L, 315_532_800_000L, 4_200_000_000_000L)) {
            val bytes = ByteArrayOutputStream().also { EpubWriter.write(doc, folder.newFolder(), it, {}, modified) }.toByteArray()
            assertEquals("mimetype", String(bytes, 30, 8, Charsets.US_ASCII))
            assertEquals("$modified", 0, (bytes[28].toInt() and 0xFF) or (bytes[29].toInt() and 0xFF shl 8))
        }
    }

    @Test
    fun webLinksAreLinksAroundTheirWordsAndTheirStylesWithTheirAddressesEscaped() {
        val tricky = "https://example.org/a?b=1&c=\"2\"<3>"
        val doc = FlowDocument(
            title = "Links", author = null, language = "en", name = "Links", pageWidth = 595f, pageHeight = 842f, bodySize = 11f,
            bodyFamily = FlowFamily.SERIF,
            blocks = listOf(
                FlowParagraph(listOf(FlowRun("Visit "), FlowRun("the valley", link = "https://valley.example")), size = 20f, page = 0, heading = 1),
                FlowParagraph(
                    listOf(
                        FlowRun("Read "), FlowRun("the", bold = true, link = tricky), FlowRun(" river", italic = true, link = tricky),
                        FlowRun("2", raised = true, link = tricky), FlowRun(" report", link = tricky), FlowRun(" and "),
                        FlowRun("write", link = "MAILTO:ann@example.org"), FlowRun(" but "), FlowRun("this", link = "javascript:alert(1)"),
                        FlowRun(" stays "), FlowRun("text", link = "/relative.html"), FlowRun(". "), FlowRun("one", link = "tel:+4420"),
                        FlowRun("two", link = "https://two.example"),
                    ),
                    size = 11f, page = 0,
                ),
                FlowTable(listOf(listOf(listOf(FlowParagraph(listOf(FlowRun("cell", link = "https://cell.example")), 11f, 0)))), page = 0),
                FlowParagraph(listOf(FlowRun("שלום "), FlowRun("עולם", link = "https://he.example")), size = 11f, page = 0, rtl = true),
            ),
            outline = emptyList(),
        )
        val entries = HashMap<String, ByteArray>()
        val bytes = ByteArrayOutputStream().also { EpubWriter.write(doc, folder.newFolder(), it, {}, modified = 1_764_800_000_000L) }.toByteArray()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
            }
        }
        val chapter = parse(entries.getValue("OEBPS/text/ch0001.xhtml"))
        val anchors = chapter.getElementsByTagNameNS("*", "a").let { list -> (0 until list.length).map { list.item(it) as org.w3c.dom.Element } }
        assertEquals(
            listOf(
                "https://valley.example" to "the valley", tricky to "the river2 report", "mailto:ann@example.org" to "write",
                "tel:+4420" to "one", "https://two.example" to "two", "https://cell.example" to "cell", "https://he.example" to "עולם",
            ),
            anchors.map { it.getAttribute("href") to it.textContent },
        )
        // The styles stay inside the link, each its own element there.
        val styled = anchors[1].childNodes.let { list -> (0 until list.length).map { list.item(it).nodeName } }
        assertEquals(listOf("strong", "em", "sup", "#text"), styled)
        val body = text(chapter, "body")
        assertTrue(body, body.contains("Read the river2 report and write but this stays text. onetwo"))
    }

    private fun parse(bytes: ByteArray): Document =
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    private fun text(doc: Document, local: String): String = doc.getElementsByTagNameNS("*", local).item(0).textContent
}
