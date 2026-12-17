package io.github.nath_goa.usugami

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.util.Matrix
import io.github.nath_goa.usugami.core.flow.FlowParagraph
import io.github.nath_goa.usugami.core.page.PageFrame
import io.github.nath_goa.usugami.data.read.DocumentKind
import io.github.nath_goa.usugami.data.read.OcrLanguage
import io.github.nath_goa.usugami.data.read.pagesToDocument
import io.github.nath_goa.usugami.data.read.readFlowDocument
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfToolsEngine
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * PDF to EPUB and PDF to Word keep a PDF's web links as links on the words they cover: made-up PDFs
 * converted by the engine, and the e-book's and the Word document's XML read back. Links that lead
 * elsewhere, are damaged, or lie on pages not chosen give no link, and a page of thousands of links
 * is read as quickly as any.
 */
class DocumentLinksDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val engine = PdfToolsEngine(context)
    private val dir = File(context.cacheDir, "document-links-test").apply { mkdirs() }
    private val media = File(dir, "media").apply { mkdirs() }
    private val imported = ArrayList<PdfInput>()
    private var nextId = 6301L

    private fun import(file: File): PdfInput = engine.import(Uri.fromFile(file), nextId++, "").also { imported += it }

    @After fun tearDown() {
        engine.clearOutput()
        imported.forEach(engine::delete)
        dir.deleteRecursively()
    }

    private fun letters(text: String): String = text.filter { it.isLetterOrDigit() }

    // ---- The PDFs ----

    private val heading = "Visit the valley"
    private val read = "Read more at example.org or write to us today."
    private val story = listOf("The story of the mill is kept in the valley", "archive of the town, open every day.")
    private val records = listOf("Records of the old mill and its stones are", "in the town hall for all to see.")
    private val elsewhere = "Do not click this, but see the second page."
    private val item = "Apples from orchard.example"
    private val margin = "See turned.example for the side notes"
    private val turned = "Turned page with a link to example.net here."

    /** Each link of [linksPdf], where it leads and its words, in reading order. */
    private val expected = listOf(
        "https://valley.example/" to "valley",
        "https://example.org/more" to "example.org",
        "mailto:hello@example.org" to "write to us",
        "https://archive.example/town" to "valley archive",
        "https://records.example/mill" to "its stones are in the town hall",
        "https://orchard.example/" to "orchard.example",
        "https://turned.example/" to "turned.example",
        "https://example.net/" to "example.net",
    )

    /** Every word of [linksPdf], in reading order. */
    private val reading = listOf(heading, read, story.joinToString(" "), records.joinToString(" "), elsewhere, item, margin, turned, read)

    /** Writes [text] in [font] at [size] points, its baseline starting at ([x], [y]). */
    private fun PDPageContentStream.line(text: String, x: Float, y: Float, font: PDType1Font = PDType1Font.HELVETICA, size: Float = 12f) {
        beginText()
        setFont(font, size)
        newLineAtOffset(x, y)
        showText(text)
        endText()
    }

    /**
     * The box over [word] of [text] written as [line] writes it, from a quarter of the size below its
     * baseline to 0.9 of it above, in the page's own coordinates: on the page [frame] shows, when given.
     */
    private fun over(text: String, word: String, x: Float, y: Float, font: PDType1Font = PDType1Font.HELVETICA, size: Float = 12f, frame: PageFrame? = null): PDRectangle {
        val start = text.indexOf(word)
        assertTrue(word, start >= 0)
        val left = x + font.getStringWidth(text.substring(0, start)) / 1000f * size
        val right = left + font.getStringWidth(word) / 1000f * size
        val bottom = y - 0.25f * size
        val top = y + 0.9f * size
        if (frame == null) return PDRectangle(left, bottom, right - left, top - bottom)
        val (x0, y0) = frame.toPage(left, bottom)
        val (x1, y1) = frame.toPage(right, top)
        return PDRectangle(minOf(x0, x1), minOf(y0, y1), kotlin.math.abs(x1 - x0), kotlin.math.abs(y1 - y0))
    }

    private fun PDPage.link(rect: PDRectangle?, address: String?, setUp: PDAnnotationLink.() -> Unit = {}) {
        val link = PDAnnotationLink()
        if (rect != null) link.rectangle = rect
        if (address != null) link.action = PDActionURI().apply { uri = address }
        link.setUp()
        annotations = annotations + link
    }

    /**
     * Three pages. The first: a heading with a link on a word; a line with a web link and an e-mail
     * link; a link wrapped over two lines as two links, and one as one link with /QuadPoints (its
     * /Rect over both lines whole); a javascript: link and a link to the second page; a list item
     * with a link; a line running up its left edge with a link; first in its list of annotations, a
     * number and a name, which aren't annotations. The second, turned a quarter
     * (/Rotate 90) with its crop box away from the page's corner: a line with a link. The third: the
     * first page's second line where it was, under links that are damaged or hidden.
     */
    private fun linksPdf(file: File): File = file.also {
        PDDocument().use { doc ->
            val first = PDPage(PDRectangle.A4).also(doc::addPage)
            val second = PDPage(PDRectangle(600f, 800f)).also(doc::addPage)
            val third = PDPage(PDRectangle.A4).also(doc::addPage)
            val bold = PDType1Font.HELVETICA_BOLD
            PDPageContentStream(doc, first).use { content ->
                content.line(heading, 56f, 780f, bold, 20f)
                content.line(read, 56f, 740f)
                content.line(story[0], 56f, 700f)
                content.line(story[1], 56f, 686f)
                content.line(records[0], 56f, 656f)
                content.line(records[1], 56f, 642f)
                content.line(elsewhere, 56f, 612f)
                content.line("•", 60f, 580f)
                content.line(item, 72f, 580f)
                // Running up the page by its left edge, its baseline at x = 40 from y = 300.
                content.saveGraphicsState()
                content.transform(Matrix(0f, 1f, -1f, 0f, 40f, 300f))
                content.line(margin, 0f, 0f)
                content.restoreGraphicsState()
            }
            // Turned as the text is: along it is up the page, and its "up" is to the left.
            val up = over(margin, "turned.example", 0f, 0f)
            first.link(PDRectangle(40f - up.upperRightY, 300f + up.lowerLeftX, up.height, up.width), "https://turned.example/")
            first.link(over(heading, "valley", 56f, 780f, bold, 20f), "https://valley.example/")
            first.link(over(read, "example.org", 56f, 740f), "https://example.org/more")
            first.link(over(read, "write to us", 56f, 740f), "mailto:hello@example.org")
            first.link(over(story[0], "valley", 56f, 700f), "https://archive.example/town")
            first.link(over(story[1], "archive", 56f, 686f), "https://archive.example/town")
            val upper = over(records[0], "its stones are", 56f, 656f)
            val lower = over(records[1], "in the town hall", 56f, 642f)
            val whole = PDRectangle(56f, lower.lowerLeftY, upper.upperRightX - 56f, upper.upperRightY - lower.lowerLeftY)
            first.link(whole, "https://records.example/mill") {
                quadPoints = listOf(upper, lower).flatMap { r ->
                    listOf(r.lowerLeftX, r.upperRightY, r.upperRightX, r.upperRightY, r.lowerLeftX, r.lowerLeftY, r.upperRightX, r.lowerLeftY)
                }.toFloatArray()
            }
            first.link(over(elsewhere, "click this", 56f, 612f), "javascript:alert(1)")
            first.link(over(elsewhere, "the second page", 56f, 612f), null) { destination = PDPageFitDestination().apply { setPage(second) } }
            first.link(over(item, "orchard.example", 72f, 580f), "https://orchard.example/")
            // First in the page's list of annotations, two entries that aren't any: they cost the page none of its links.
            first.cosObject.getCOSArray(COSName.ANNOTS).apply {
                add(0, COSInteger.get(5))
                add(1, COSName.getPDFName("Nothing"))
            }

            second.cropBox = PDRectangle(50f, 100f, 500f, 600f)
            second.rotation = 90
            val frame = PageFrame(50f, 100f, 500f, 600f, 90)
            PDPageContentStream(doc, second).use { content ->
                val m = frame.matrix
                content.transform(Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
                content.line(turned, 40f, 400f)
            }
            second.link(over(turned, "example.net", 40f, 400f, frame = frame), "https://example.net/")

            PDPageContentStream(doc, third).use { it.line(read, 56f, 740f) }
            val word = over(read, "example.org", 56f, 740f)
            third.link(PDRectangle(word.lowerLeftX, word.lowerLeftY, 0f, word.height), "https://flat.example/")
            third.link(PDRectangle(5000f, 5000f, 100f, 100f), "https://off.example/")
            third.link(null, "https://string.example/") { cosObject.setItem(COSName.RECT, COSString("everywhere")) }
            third.link(null, "https://short.example/") { cosObject.setItem(COSName.RECT, COSArray().apply { add(COSInteger.get(56)); add(COSInteger.get(740)) }) }
            third.link(word, null) { cosObject.setItem(COSName.A, COSName.getPDFName("Nothing")) }
            third.link(over(read, "write to us", 56f, 740f), "mailto:hidden@example.org") { isHidden = true }
            third.link(over(read, "today", 56f, 740f), null) { action = PDActionURI().apply { cosObject.setItem(COSName.URI, COSInteger.get(7)) } }
            doc.save(file)
        }
    }

    /** A PDF of one page: the second line of [linksPdf]'s first page, where it is there, without links. */
    private fun plainPdf(file: File): File = file.also {
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            PDPageContentStream(doc, page).use { it.line(read, 56f, 740f) }
            doc.save(file)
        }
    }

    // ---- Reading the files made ----

    private fun entries(file: File): Map<String, ByteArray> = ZipFile(file).use { zip ->
        zip.entries().toList().associate { it.name to zip.getInputStream(it).use { input -> input.readBytes() } }
    }

    private fun parse(bytes: ByteArray): Document =
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    private fun elements(node: Document, local: String): List<Element> =
        node.getElementsByTagNameNS("*", local).let { list -> (0 until list.length).map { list.item(it) as Element } }

    private fun convert(input: PdfInput, pages: List<Int>, kind: DocumentKind): Map<String, ByteArray> {
        val outcome = runBlocking { engine.pagesToDocument(input, pages, kind, null, OcrLanguage.ENGLISH, "Links", {}) {} }
        assertTrue(outcome.report.asPictures.isEmpty() && outcome.report.pagesLeftOut.isEmpty() && outcome.report.formsOrComments.isEmpty())
        return entries(outcome.file.file)
    }

    /** The e-book's chapters, in order: each link's address and words, and all their text. */
    private fun epubLinks(entries: Map<String, ByteArray>): Pair<List<Pair<String, String>>, String> {
        val chapters = entries.keys.filter { it.startsWith("OEBPS/text/") }.sorted().map { parse(entries.getValue(it)) }
        val links = chapters.flatMap { chapter -> elements(chapter, "a").map { it.getAttribute("href") to it.textContent } }
        return links to chapters.joinToString("") { elements(it, "body").single().textContent }
    }

    /** The Word document's hyperlinks, each its address and words, all its text, and how many hyperlink relationships it has. */
    private fun wordLinks(entries: Map<String, ByteArray>): Triple<List<Pair<String, String>>, String, Int> {
        val relationships = elements(parse(entries.getValue("word/_rels/document.xml.rels")), "Relationship").filter { it.getAttribute("Type").endsWith("/hyperlink") }
        val targets = relationships.associate { it.getAttribute("Id") to it.getAttribute("Target") }
        val document = parse(entries.getValue("word/document.xml"))
        val links = elements(document, "hyperlink").map { link ->
            val texts = link.getElementsByTagNameNS("*", "t")
            targets.getValue(link.getAttribute("r:id")) to (0 until texts.length).joinToString("") { texts.item(it).textContent }
        }
        return Triple(links, elements(document, "t").joinToString("") { it.textContent }, relationships.size)
    }

    // ---- The tests ----

    @Test fun webLinksAreLinksOnTheirWordsInTheEbookAndTheWordDocumentAndNoOthers() {
        val input = import(linksPdf(File(dir, "links.pdf")))

        val (epub, epubText) = epubLinks(convert(input, listOf(0, 1, 2), DocumentKind.EPUB))
        assertEquals(expected, epub)
        assertEquals(letters(reading.joinToString("")), letters(epubText))

        val (word, wordText, relationships) = wordLinks(convert(input, listOf(0, 1, 2), DocumentKind.WORD))
        assertEquals(expected, word)
        assertEquals(letters(reading.joinToString("")), letters(wordText))
        assertEquals("One relationship for each address", expected.map { it.first }.distinct().size, relationships)

        // The third page alone, its words where the first page's links are, under damaged and hidden links: plain text.
        val third = runBlocking { engine.readFlowDocument(input, listOf(2), null, OcrLanguage.ENGLISH, "Links", media, {}) {} }
        val paragraphs = third.document!!.blocks.map { it as FlowParagraph }
        assertEquals(listOf(read), paragraphs.map { it.text })
        assertTrue(paragraphs.flatMap { it.runs }.all { it.link == null })
        assertTrue(third.report.asPictures.isEmpty())

        // Another PDF after it, with the same words at the same place and no link: none of the first's links.
        val (again, againText) = epubLinks(convert(import(plainPdf(File(dir, "plain.pdf"))), listOf(0), DocumentKind.EPUB))
        assertEquals(emptyList<Pair<String, String>>(), again)
        assertEquals(letters(read), letters(againText))
    }

    /** 2,000 links, each over a word of a page set small: each arrives on its word, and the page takes no longer than a page's reading takes. */
    @Test fun aPageOfThousandsOfLinksArrivesWithEachOnItsWordQuickly() {
        val file = File(dir, "many.pdf")
        val font = PDType1Font.HELVETICA
        val size = 6f
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            val links = ArrayList<PDAnnotation>()
            PDPageContentStream(doc, page).use { content ->
                for (row in 0 until 100) {
                    val words = (0 until 20).map { "w" + "${row * 20 + it}".padStart(4, '0') }
                    val text = words.joinToString(" ")
                    val y = 800f - 7.5f * row
                    content.line(text, 30f, y, font, size)
                    for (word in words) {
                        links += PDAnnotationLink().apply {
                            rectangle = over(text, word, 30f, y, font, size)
                            action = PDActionURI().apply { uri = "https://example.org/$word" }
                        }
                    }
                }
            }
            page.annotations = links
            doc.save(file)
        }
        val input = import(file)
        val started = System.nanoTime()
        val made = convert(input, listOf(0), DocumentKind.WORD)
        val millis = (System.nanoTime() - started) / 1_000_000
        val (found, _, relationships) = wordLinks(made)
        assertEquals((0 until 2000).map { "w" + "$it".padStart(4, '0') }.map { "https://example.org/$it" to it }, found)
        assertEquals(2000, relationships)
        assertTrue("$millis ms", millis < 10_000)
    }
}
