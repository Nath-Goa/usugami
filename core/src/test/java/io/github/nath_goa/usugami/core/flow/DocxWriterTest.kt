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
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.imageio.ImageIO
import javax.xml.parsers.DocumentBuilderFactory

class DocxWriterTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun theDocumentHoldsEveryKindOfBlockInWellFormedPartsWithTheirContentTypes() {
        val media = folder.newFolder("media")
        File(media, "p0001-1.jpg").writeBytes(TestImages.jpeg(TestImages.pattern(40, 30)))
        File(media, "p0002-1.png").outputStream().use { ImageIO.write(TestImages.pattern(20, 20), "png", it) }
        val hostile = "A & B < C > D \"E\" 'F' ]]> G\u0000\u0007\u001B\u0085 H \uD800 I \uDC00 J ￾ K 😀"
        val doc = FlowDocument(
            title = null, author = "Ann Author", language = "he", name = "Report",
            pageWidth = 842f, pageHeight = 595f, bodySize = 11f, bodyFamily = FlowFamily.SANS,
            blocks = listOf(
                FlowParagraph(listOf(FlowRun("Chapter one")), size = 20f, page = 0, heading = 1),
                FlowParagraph(
                    listOf(FlowRun("plain "), FlowRun("bold", bold = true), FlowRun(" italic", italic = true), FlowRun("2", raised = true), FlowRun(" line\nnext\tcolumn")),
                    size = 11f, page = 0, family = FlowFamily.MONO,
                ),
                FlowParagraph(listOf(FlowRun(hostile)), size = 11f, page = 0),
                FlowParagraph(listOf(FlowRun("an item")), size = 11f, page = 0, marker = "•"),
                FlowTable(listOf(listOf(listOf(FlowParagraph(listOf(FlowRun("cell a")), 11f, 0)), emptyList()), listOf(emptyList())), page = 0, rtl = true),
                FlowPicture("p0001-1.jpg", 2000f, 1000f, page = 0),
                FlowPicture("missing.jpg", 200f, 150f, page = 0),
                FlowParagraph(listOf(FlowRun("שלום עולם")), size = 11f, page = 1, rtl = true, align = BlockAlign.END),
                FlowPicture("p0002-1.png", 595f, 842f, page = 1, wholePage = true),
                FlowPicture("p0001-1.jpg", 100f, 75f, page = 1),
            ),
            outline = emptyList(),
        )
        var closed = false
        val out = object : ByteArrayOutputStream() {
            override fun close() {
                closed = true
            }
        }
        DocxWriter.write(doc, media, out, {}, modified = 1_764_800_000_000L)
        val bytes = out.toByteArray()
        assertFalse("The caller's stream is left open", closed)

        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
            }
        }
        assertEquals(
            setOf(
                "[Content_Types].xml", "_rels/.rels", "docProps/core.xml", "docProps/app.xml", "word/settings.xml", "word/styles.xml",
                "word/document.xml", "word/media/image1.jpg", "word/media/image2.png", "word/_rels/document.xml.rels",
            ),
            entries.keys,
        )
        val xml = entries.filterKeys { !it.startsWith("word/media/") }.mapValues { parse(it.value) }

        // Every part has its content type, and every relationship's target is there.
        val types = xml.getValue("[Content_Types].xml")
        val overrides = elements(types, "Override").map { it.getAttribute("PartName") }.toSet()
        val defaults = elements(types, "Default").associate { it.getAttribute("Extension") to it.getAttribute("ContentType") }
        for (name in entries.keys) {
            if (name == "[Content_Types].xml") continue
            assertTrue(name, "/$name" in overrides || name.substringAfterLast('.') in defaults)
        }
        assertEquals("image/jpeg", defaults["jpg"])
        assertEquals("image/png", defaults["png"])
        val relationships = elements(xml.getValue("word/_rels/document.xml.rels"), "Relationship").associate { it.getAttribute("Id") to it.getAttribute("Target") }
        for (target in relationships.values) assertTrue(target, "word/$target" in entries)
        for (target in elements(xml.getValue("_rels/.rels"), "Relationship").map { it.getAttribute("Target") }) assertTrue(target, target in entries)

        val document = xml.getValue("word/document.xml")
        val text = elements(document, "t").joinToString("") { it.textContent }
        assertTrue(text, text.contains("A & B < C > D \"E\" 'F' ]]> G H  I  J  K 😀"))
        assertTrue(text, text.contains("•an item"))
        assertEquals("Heading1", elements(document, "pStyle").single().getAttribute("w:val"))
        for (property in listOf("b", "bCs", "i", "iCs", "br", "bidi", "rtl", "bidiVisual", "tbl")) {
            assertTrue(property, elements(document, property).isNotEmpty())
        }
        assertEquals("superscript", elements(document, "vertAlign").single().getAttribute("w:val"))
        assertEquals(3, elements(document, "tab").size)
        assertTrue(elements(document, "rFonts").any { it.getAttribute("w:ascii") == "Courier New" })
        assertEquals("Before the page drawn as a picture and after it", 2, elements(document, "pageBreakBefore").size)

        // Each picture leads to its image; the large one is shrunk to the text area of a landscape A4 page, keeping its shape.
        val pictures = elements(document, "blip").map { relationships.getValue(it.getAttribute("r:embed")) }
        assertEquals(listOf("media/image1.jpg", "media/image2.png", "media/image1.jpg"), pictures)
        val extents = elements(document, "extent").map { it.getAttribute("cx").toLong() to it.getAttribute("cy").toLong() }
        assertTrue("${extents[0]}", kotlin.math.abs(extents[0].first - (842 - 144) * 12_700L) < 100)
        assertTrue("${extents[0]}", kotlin.math.abs(extents[0].first - 2 * extents[0].second) < 100)
        assertEquals(listOf("1", "2", "3"), elements(document, "docPr").map { it.getAttribute("id") })
        val section = elements(document, "pgSz").single()
        assertEquals("16840", section.getAttribute("w:w"))
        assertEquals("landscape", section.getAttribute("w:orient"))

        val core = xml.getValue("docProps/core.xml")
        assertTrue("No title the PDF never had", elements(core, "title").isEmpty())
        assertEquals("Ann Author", elements(core, "creator").single().textContent)
        assertEquals("2025-12-03T22:13:20Z", elements(core, "modified").single().textContent)
        assertEquals("he", elements(xml.getValue("word/styles.xml"), "lang").single().getAttribute("w:bidi"))

        // The same input gives the same bytes.
        assertArrayEquals(bytes, ByteArrayOutputStream().also { DocxWriter.write(doc, media, it, {}, modified = 1_764_800_000_000L) }.toByteArray())
    }

    @Test
    fun webLinksAreHyperlinksInTheirStyleWithOneRelationshipForEachAddress() {
        val media = folder.newFolder("media")
        File(media, "p0001-1.jpg").writeBytes(TestImages.jpeg(TestImages.pattern(40, 30)))
        val tricky = "https://example.org/a?b=1&c=\"2\"<3>"
        val doc = FlowDocument(
            title = null, author = null, language = "en", name = "Links", pageWidth = 595f, pageHeight = 842f, bodySize = 11f,
            bodyFamily = FlowFamily.SERIF,
            blocks = listOf(
                FlowParagraph(listOf(FlowRun("Visit "), FlowRun("the valley", link = "https://valley.example")), size = 20f, page = 0, heading = 1),
                FlowPicture("p0001-1.jpg", 200f, 150f, page = 0),
                FlowParagraph(
                    listOf(
                        FlowRun("Read "), FlowRun("the", bold = true, link = tricky), FlowRun(" river", italic = true, link = tricky),
                        FlowRun("2", raised = true, link = tricky), FlowRun(" and "), FlowRun("write", link = "mailto:ann@example.org"),
                        FlowRun(" but "), FlowRun("this", link = "javascript:alert(1)"), FlowRun(" stays text, and "), FlowRun("again", link = tricky),
                    ),
                    size = 11f, page = 0,
                ),
                FlowTable(listOf(listOf(listOf(FlowParagraph(listOf(FlowRun("cell", link = "https://cell.example")), 11f, 0)))), page = 0),
                FlowParagraph(listOf(FlowRun("שלום "), FlowRun("עולם", link = "https://he.example")), size = 11f, page = 0, rtl = true),
            ),
            outline = emptyList(),
        )
        val bytes = ByteArrayOutputStream().also { DocxWriter.write(doc, media, it, {}, modified = 1_764_800_000_000L) }.toByteArray()
        val entries = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
            }
        }
        val relationships = elements(parse(entries.getValue("word/_rels/document.xml.rels")), "Relationship")
        assertEquals("Ids are each used once", relationships.size, relationships.map { it.getAttribute("Id") }.toSet().size)
        val hyperlinks = relationships.filter { it.getAttribute("Type").endsWith("/hyperlink") }
        assertTrue(hyperlinks.all { it.getAttribute("TargetMode") == "External" })
        val targets = hyperlinks.associate { it.getAttribute("Id") to it.getAttribute("Target") }
        assertEquals(listOf("https://valley.example", tricky, "mailto:ann@example.org", "https://cell.example", "https://he.example"), targets.values.toList())
        val image = relationships.single { it.getAttribute("Type").endsWith("/image") }
        assertEquals("media/image1.jpg", image.getAttribute("Target"))

        val document = parse(entries.getValue("word/document.xml"))
        val found = elements(document, "hyperlink").map { link ->
            targets.getValue(link.getAttribute("r:id")) to link.getElementsByTagNameNS("*", "t").let { t -> (0 until t.length).joinToString("") { t.item(it).textContent } }
        }
        assertEquals(
            listOf(
                "https://valley.example" to "the valley", tricky to "the river2", "mailto:ann@example.org" to "write", tricky to "again",
                "https://cell.example" to "cell", "https://he.example" to "עולם",
            ),
            found,
        )
        // Every run of a link is in the Hyperlink style, and keeps its own; no other run is.
        val styled = elements(document, "rStyle")
        assertTrue(styled.all { it.getAttribute("w:val") == "Hyperlink" && (it.parentNode.parentNode.parentNode as Element).localName == "hyperlink" })
        assertEquals(elements(document, "hyperlink").sumOf { it.getElementsByTagNameNS("*", "r").length }, styled.size)
        val inLinks = { local: String -> elements(document, local).count { it.parentNode.parentNode.parentNode.localName == "hyperlink" } }
        assertEquals(listOf(1, 1, 1, 1), listOf(inLinks("b"), inLinks("i"), inLinks("vertAlign"), inLinks("rtl")))
        val style = elements(parse(entries.getValue("word/styles.xml")), "style").single { it.getAttribute("w:styleId") == "Hyperlink" }
        assertEquals("character", style.getAttribute("w:type"))
        assertEquals("single", style.getElementsByTagNameNS("*", "u").item(0).attributes.getNamedItem("w:val").nodeValue)
        assertTrue(style.getElementsByTagNameNS("*", "color").length == 1)
    }

    private fun parse(bytes: ByteArray): Document =
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    private fun elements(doc: Document, local: String): List<Element> =
        doc.getElementsByTagNameNS("*", local).let { list -> (0 until list.length).map { list.item(it) as Element } }
}
