package io.github.nath_goa.usugami

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.github.nath_goa.usugami.core.FlowFamily
import io.github.nath_goa.usugami.core.FlowOutlineEntry
import io.github.nath_goa.usugami.core.FlowParagraph
import io.github.nath_goa.usugami.core.FlowPicture
import io.github.nath_goa.usugami.core.FlowTable
import io.github.nath_goa.usugami.core.PageSize
import io.github.nath_goa.usugami.data.DocumentKind
import io.github.nath_goa.usugami.data.ExportProgress
import io.github.nath_goa.usugami.data.FlowReading
import io.github.nath_goa.usugami.data.OcrLanguage
import io.github.nath_goa.usugami.data.PdfInput
import io.github.nath_goa.usugami.data.PdfToolsEngine
import io.github.nath_goa.usugami.data.office.OfficeConverter
import io.github.nath_goa.usugami.data.office.OfficeKind
import io.github.nath_goa.usugami.data.pagesToDocument
import io.github.nath_goa.usugami.data.readFlowDocument
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test

/**
 * PDF to EPUB and PDF to Word in the engine: a PDF's pages read into the document whose text flows
 * (tests 1-2), and the files made of it read back by the app's own EPUB to PDF and Word to PDF and
 * as XML (tests 3-4, which need the writers).
 */
class DocumentReadingDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val engine = PdfToolsEngine(context)
    private val output = File(context.cacheDir, "output/tools")
    private val dir = File(context.cacheDir, "document-reading-test").apply { mkdirs() }
    private val media = File(dir, "media").apply { mkdirs() }
    private val imported = ArrayList<PdfInput>()
    private var nextId = 6101L

    private fun import(file: File): PdfInput = engine.import(Uri.fromFile(file), nextId++, "").also { imported += it }

    private fun read(input: PdfInput, pages: List<Int>, progress: MutableList<ExportProgress> = ArrayList()): FlowReading =
        runBlocking { engine.readFlowDocument(input, pages, null, OcrLanguage.ENGLISH, "Notes", media, {}) { progress += it } }

    @After fun tearDown() {
        engine.clearOutput()
        imported.forEach(engine::delete)
        dir.deleteRecursively()
    }

    private fun letters(text: String): String = text.filter { it.isLetterOrDigit() }

    private fun <T> inLocale(locale: Locale, block: () -> T): T {
        val before = Locale.getDefault()
        Locale.setDefault(locale)
        try {
            return block()
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun twoColumnsAHeadingBoldAndItalicAListAPictureAndASecondPage() {
        val input = import(flowPdf(File(dir, "notes.pdf")))
        val progress = ArrayList<ExportProgress>()
        val reading = read(input, listOf(0, 1), progress)
        val document = reading.document ?: throw AssertionError("No document")
        assertEquals((0 until 2).map { ExportProgress(ExportProgress.Stage.READ_PAGES, it, 2) }, progress)

        // Every word once, in reading order: the columns one after the other, the picture in its place,
        // the paragraph the page's end cut joined with its rest.
        val texts = document.blocks.map { block ->
            when (block) {
                is FlowParagraph -> block.text
                is FlowPicture -> "[picture]"
                is FlowTable -> "[table]"
            }
        }
        assertEquals(FLOW_READING, texts)
        val paragraphs = document.blocks.filterIsInstance<FlowParagraph>()
        val heading = paragraphs[0]
        assertEquals(1, heading.heading)
        assertEquals(FlowFamily.SANS, heading.family)
        assertTrue(paragraphs.drop(1).all { it.heading == 0 && it.family == FlowFamily.SERIF })
        assertEquals(listOf(FlowOutlineEntry(FLOW_READING[0], 1, 0)), document.outline)
        assertEquals(10f, document.bodySize)

        val styled = paragraphs[2].runs
        assertEquals("bold", styled.filter { it.bold }.joinToString("") { it.text }.trim())
        assertEquals("italic", styled.filter { it.italic }.joinToString("") { it.text }.trim())
        assertEquals(listOf(null, null, null, "•", "•", null, null, null), paragraphs.map { it.marker })

        val picture = document.blocks[6] as FlowPicture
        assertEquals(0, picture.page)
        assertFalse(picture.wholePage)
        assertEquals(150f, picture.width, 0.5f)
        assertEquals(100f, picture.height, 0.5f)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(File(media, picture.file).path, it) }
        assertEquals("image/jpeg", bounds.outMimeType)
        assertEquals(120 to 80, bounds.outWidth to bounds.outHeight)
        assertEquals(listOf(picture.file), media.list()?.toList())

        assertEquals("Field notes", document.title)
        assertEquals("A. Walker", document.author)
        assertEquals("en-GB", document.language)
        assertEquals("Notes", document.name)
        assertEquals(PDRectangle.A4.width to PDRectangle.A4.height, document.pageWidth to document.pageHeight)
        assertTrue(reading.asPictures.isEmpty() && reading.read.isEmpty() && reading.failed.isEmpty() && reading.pagesLeftOut.isEmpty())
        assertTrue(reading.formsOrComments.isEmpty())
        assertFalse(reading.withoutRunning)
        assertEquals(0, reading.picturesLeftOut)
    }

    @Test fun aPageWithoutTextArrivesAsAPictureOfItselfAndABlankPageNotAtAll() {
        val file = File(dir, "drawn.pdf")
        PDDocument().use { doc ->
            writeText(doc, PDPage(PDRectangle.A4).also(doc::addPage), "A page with words on it.")
            PDPage(PDRectangle.A4).also { page ->
                doc.addPage(page)
                PDPageContentStream(doc, page).use { content ->
                    content.addRect(100f, 100f, 200f, 200f)
                    content.fill()
                }
            }
            doc.addPage(PDPage(PDRectangle.A4))
            doc.save(file)
        }
        val progress = ArrayList<ExportProgress>()
        // In a language with digits of its own, the pictures' names keep plain ones.
        val reading = inLocale(Locale("ar", "EG")) { read(import(file), listOf(0, 1, 2), progress) }
        assertEquals(listOf(1), reading.asPictures)
        assertTrue(reading.read.isEmpty() && reading.failed.isEmpty() && reading.pagesLeftOut.isEmpty())
        assertEquals(ExportProgress(ExportProgress.Stage.IMAGES, 0, 1), progress.last())

        val blocks = reading.document!!.blocks
        assertEquals(2, blocks.size)
        assertEquals("A page with words on it.", (blocks[0] as FlowParagraph).text)
        val page = blocks[1] as FlowPicture
        assertEquals("page0002.jpg", page.file)
        assertTrue(page.wholePage)
        assertEquals(1, page.page)
        assertEquals(PDRectangle.A4.width, page.width, 0.5f)
        assertEquals(PDRectangle.A4.height, page.height, 0.5f)
        // At 150 dpi.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(File(media, page.file).path, it) }
        assertEquals("image/jpeg", bounds.outMimeType)
        assertEquals(1240 to 1754, bounds.outWidth to bounds.outHeight)
    }

    // ---- The files, read back ----

    /**
     * [flowPdf] made into a file of [kind] by pagesToDocument, which leaves it alone in the output
     * folder, parses as XML part by part, and reads back by the app's own converter to PDF with
     * every word once and in order.
     */
    private fun readsBack(kind: DocumentKind) {
        val input = import(flowPdf(File(dir, "notes.pdf")))
        val outcome = runBlocking { engine.pagesToDocument(input, listOf(0, 1), kind, null, OcrLanguage.ENGLISH, "Notes", {}) {} }
        assertEquals("Notes.${kind.type.extension}", outcome.file.name)
        assertEquals("Only the file is left", listOf(outcome.file.name), output.list()?.toList())
        assertTrue(outcome.asPictures.isEmpty() && outcome.read.isEmpty() && outcome.failed.isEmpty() && outcome.pagesLeftOut.isEmpty())

        val made = outcome.file.file.copyTo(File(dir, outcome.file.name))
        val parser = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
        var pictures = 0
        ZipFile(made).use { zip ->
            for (entry in zip.entries()) {
                val name = entry.name
                if (listOf(".xml", ".xhtml", ".opf", ".ncx", ".rels").any { name.endsWith(it) }) zip.getInputStream(entry).use { parser.parse(it) }
                if (name.endsWith(".jpg") || name.endsWith(".jpeg")) pictures++
            }
        }
        assertEquals("The picture is in the file once", 1, pictures)

        val converter = OfficeConverter(context, engine)
        val office = converter.import(Uri.fromFile(made), nextId++, if (kind == DocumentKind.EPUB) OfficeKind.EPUB else OfficeKind.WORD)
        val pdf = if (kind == DocumentKind.EPUB) converter.convert(office, "back", PageSize.A4, {}, {}) else converter.convert(office, "back", {}, {})
        val text = PDDocument.load(pdf.file).use { PDFTextStripper().getText(it) }
        converter.delete(office)
        val expected = letters(FLOW_READING.filter { it != "[picture]" }.joinToString(""))
        val got = letters(text)
        assertTrue("Every word in order in: $text", expected in got)
        assertEquals("Each paragraph once", 1, got.windowed(expected.length).count { it == expected })
    }

    @Ignore("Needs lane W's EpubWriter: the integration lets it run")
    @Test fun anEpubReadsBack() = readsBack(DocumentKind.EPUB)

    @Ignore("Needs lane W's DocxWriter: the integration lets it run")
    @Test fun aWordDocumentReadsBack() = readsBack(DocumentKind.WORD)
}
