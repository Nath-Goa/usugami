package io.github.nath_goa.usugami

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.github.nath_goa.usugami.core.flow.FlowFamily
import io.github.nath_goa.usugami.core.flow.FlowOutlineEntry
import io.github.nath_goa.usugami.core.flow.FlowParagraph
import io.github.nath_goa.usugami.core.flow.FlowPicture
import io.github.nath_goa.usugami.core.flow.FlowTable
import io.github.nath_goa.usugami.core.page.PageSize
import io.github.nath_goa.usugami.data.office.OfficeConverter
import io.github.nath_goa.usugami.data.office.OfficeKind
import io.github.nath_goa.usugami.data.read.DocumentKind
import io.github.nath_goa.usugami.data.read.ExportProgress
import io.github.nath_goa.usugami.data.read.FlowReading
import io.github.nath_goa.usugami.data.read.OcrLanguage
import io.github.nath_goa.usugami.data.read.pagesToDocument
import io.github.nath_goa.usugami.data.read.readFlowDocument
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfToolsEngine
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * PDF to EPUB and PDF to Word in the engine: a PDF's pages read into the document whose text flows
 * (tests 1-5), and the files made of it read back by the app's own EPUB to PDF and Word to PDF and
 * as XML (tests 6-7).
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
        assertTrue(reading.report.asPictures.isEmpty() && reading.report.read.isEmpty() && reading.report.failed.isEmpty() && reading.report.pagesLeftOut.isEmpty())
        assertTrue(reading.report.formsOrComments.isEmpty())
        assertFalse(reading.report.withoutRunning)
        assertEquals(0, reading.report.picturesLeftOut)
    }

    /**
     * A page with a comment is counted among the pages whose comments the file leaves out, also
     * when its list of annotations holds a number and a name (which aren't annotations; viewers pass
     * over them): the notice that tells the reader of the e-book or the Word document is no less true
     * for it. A link and a hidden note count for nothing.
     */
    @Test fun aPageWithACommentIsCountedAlsoWhenItsListOfAnnotationsHoldsWhatIsNoAnnotation() {
        val file = File(dir, "commented.pdf")
        PDDocument().use { doc ->
            for (index in 0 until 4) {
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                writeText(doc, page, "A page with words on it, number ${index + 1}.")
                page.annotations = when (index) {
                    0, 1 -> listOf(PDAnnotationText().apply {
                        rectangle = PDRectangle(500f, 700f, 20f, 20f)
                        contents = "Check the date"
                    })
                    2 -> listOf(PDAnnotationLink().apply { rectangle = PDRectangle(72f, 600f, 100f, 20f) })
                    else -> listOf(PDAnnotationText().apply {
                        rectangle = PDRectangle(500f, 700f, 20f, 20f)
                        isHidden = true
                    })
                }
            }
            doc.save(file)
        }
        // The first, third and fourth pages get a number first and a name last; the second has its list as it was.
        PDDocument.load(file.readBytes()).use { doc ->
            for (index in listOf(0, 2, 3)) {
                val list = doc.getPage(index).cosObject.getCOSArray(COSName.ANNOTS)
                list.add(0, COSInteger.get(7))
                list.add(COSName.getPDFName("Nothing"))
            }
            doc.save(file)
        }
        assertEquals(listOf(0, 1), read(import(file), listOf(0, 1, 2, 3)).report.formsOrComments)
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
        assertEquals(listOf(1), reading.report.asPictures)
        assertTrue(reading.report.read.isEmpty() && reading.report.failed.isEmpty() && reading.report.pagesLeftOut.isEmpty())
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

    /** Forty pages without text, more than one page renderer draws before it is made again: every page arrives as its picture, in order. */
    @Test fun aLongScanArrivesWholeThoughThePageRendererIsMadeAgainOnTheWay() {
        val file = File(dir, "long-scan.pdf")
        PDDocument().use { doc ->
            repeat(40) { index ->
                val page = PDPage(PDRectangle(144f, 144f)).also(doc::addPage)
                PDPageContentStream(doc, page).use { content ->
                    content.addRect(index * 3f, 20f, 20f, 20f)
                    content.fill()
                }
            }
            doc.save(file)
        }
        val reading = read(import(file), (0 until 40).toList())
        assertEquals((0 until 40).toList(), reading.report.asPictures)
        assertTrue(reading.report.failed.isEmpty() && reading.report.pagesLeftOut.isEmpty())
        assertEquals((0 until 40).toList(), reading.document!!.blocks.map { (it as FlowPicture).page })
    }

    /** One stamp with a soft mask, drawn over each page's own words at the same place: each page has the picture of what it shows there. */
    @Test fun aStampDrawnOverEachPagesOwnWordsIsAPictureOfItsOwnOnEachPage() {
        val file = File(dir, "stamp.pdf")
        PDDocument().use { doc ->
            val stamp = Bitmap.createBitmap(IntArray(100 * 100) { 0x80FF0000.toInt() }, 100, 100, Bitmap.Config.ARGB_8888)
            val image = LosslessFactory.createFromImage(doc, stamp)
            stamp.recycle()
            for (word in listOf("Apples", "Oranges")) {
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                writeText(doc, page, "$word in the basket")
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true).use { it.drawImage(image, 60f, 650f, 200f, 100f) }
            }
            doc.save(file)
        }
        val pictures = read(import(file), listOf(0, 1)).document!!.blocks.filterIsInstance<FlowPicture>()
        assertEquals(listOf(0, 1), pictures.map { it.page })
        assertNotEquals(pictures[0].file, pictures[1].file)
    }

    /** A small picture written into the page's content itself (BI … ID … EI), as Ghostscript writes them, beside the page's words. */
    @Test fun aPictureDrawnInlineInThePagesContentIsTaken() {
        val file = File(dir, "inline.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            // 8 × 8 pixels of gray, even bytes from 0x30 up: none is white space, an E or an I.
            val pixels = ByteArray(64) { (0x30 + it * 2).toByte() }
            val content = "q 120 0 0 120 60 560 cm BI /W 8 /H 8 /CS /G /BPC 8 ID ".toByteArray() + pixels + " EI Q".toByteArray()
            page.setContents(PDStream(doc, content.inputStream()))
            writeText(doc, page, "A chart of the harvest is beside these words.", 200f, 600f)
            doc.save(file)
        }
        val reading = read(import(file), listOf(0))
        val pictures = reading.document!!.blocks.filterIsInstance<FlowPicture>()
        assertEquals(1, pictures.size)
        assertTrue(File(media, pictures[0].file).length() > 0)
        assertEquals(0, reading.report.picturesLeftOut)
    }

    /** Four photos, each over its whole page with only the book's title and the page's number on it: each page arrives as a picture of itself, with no note. */
    @Test fun photoPagesWithOnlyARunningFooterArriveAsPicturesOfThemselves() {
        val file = File(dir, "photos.pdf")
        PDDocument().use { doc ->
            val photo = Bitmap.createBitmap(IntArray(60 * 80) { i -> 0xFF000000.toInt() or ((i * 40503) and 0xFFFFFF) }, 60, 80, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) }
            val image = LosslessFactory.createFromImage(doc, photo)
            photo.recycle()
            repeat(4) { p ->
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                PDPageContentStream(doc, page).use { it.drawImage(image, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height) }
                writeText(doc, page, "The Garden Journal", 40f, 30f)
                writeText(doc, page, "${p + 1}", 540f, 30f)
            }
            doc.save(file)
        }
        val reading = read(import(file), (0 until 4).toList())
        val pictures = reading.document!!.blocks.map { it as FlowPicture }
        assertEquals((0 until 4).toList(), pictures.map { it.page })
        assertTrue(pictures.all { it.wholePage })
        assertTrue(reading.report.asPictures.isEmpty() && reading.report.pagesLeftOut.isEmpty())
    }

    /**
     * Japanese written down the page as Word draws it, each glyph upright in a font that isn't
     * vertical and under the one before, in two columns read from the right: the document reads
     * a column after the other, not across them.
     */
    @Test fun japaneseWrittenDownThePageInUprightGlyphsIsReadAColumnAtATime() {
        val columns = listOf("吾輩は猫である。名前はまだ無い。", "どこで生れたかとんと見当がつかぬ。")
        val file = File(dir, "vertical.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            page.cosObject.setItem(COSName.RESOURCES, COSDictionary().apply {
                setItem(COSName.FONT, COSDictionary().apply { setItem("F1", cjkFont("UniJIS-UCS2-H", "Japan1", 6)) })
            })
            val content = columns.mapIndexed { i, column ->
                "BT /F1 12 Tf 1 0 0 1 ${500 - 20 * i} 760 Tm " + column.map { "<%04X> Tj 0 -12 Td".format(it.code) }.joinToString(" ") + " ET"
            }
            page.setContents(PDStream(doc, content.joinToString("\n").byteInputStream(Charsets.ISO_8859_1)))
            doc.save(file)
        }
        val document = read(import(file), listOf(0)).document ?: throw AssertionError("No document")
        val text = document.blocks.joinToString("") { (it as? FlowParagraph)?.text ?: "[not text]" }
        assertEquals(letters(columns.joinToString("")), letters(text))
    }

    /** A line of Hebrew drawn as Word draws it, a word at a time from the right, each word's letters from the left: its words come out in the order they are read. */
    @Test fun aRightToLeftLineDrawnAWordAtATimeFromTheRightIsReadInOrder() {
        val font = File("/system/fonts").listFiles().orEmpty().filter { "Hebrew" in it.name && it.name.endsWith(".ttf") }.minByOrNull { it.name }
        assumeTrue("A Hebrew font on the phone", font != null)
        val file = File(dir, "hebrew.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            val hebrew = PDType0Font.load(doc, font!!)
            PDPageContentStream(doc, page).use { content ->
                fun draw(text: String, left: Float) {
                    content.beginText()
                    content.setFont(hebrew, 20f)
                    content.newLineAtOffset(left, 700f)
                    content.showText(text)
                    content.endText()
                }
                val space = hebrew.getStringWidth(" ") / 1000f * 20f
                var right = 520f
                for (word in listOf("את", "זה", "יפה")) {
                    // The word's letters from its left, then the space on its left.
                    val left = right - hebrew.getStringWidth(word) / 1000f * 20f
                    draw(word.reversed(), left)
                    draw(" ", left - space)
                    right = left - space
                }
            }
            doc.save(file)
        }
        val document = read(import(file), listOf(0)).document ?: throw AssertionError("No document")
        assertEquals(listOf("את זה יפה"), document.blocks.map { (it as FlowParagraph).text })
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
        assertTrue(outcome.report.asPictures.isEmpty() && outcome.report.read.isEmpty() && outcome.report.failed.isEmpty() && outcome.report.pagesLeftOut.isEmpty())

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
        val pdf = if (kind == DocumentKind.EPUB) converter.convert(office, "back", bookPage = PageSize.A4, check = {}, progress = {}) else converter.convert(office, "back", check = {}, progress = {})
        val text = PDDocument.load(pdf.file).use { PDFTextStripper().getText(it) }
        converter.delete(office)
        val expected = letters(FLOW_READING.filter { it != "[picture]" }.joinToString(""))
        val got = letters(text)
        assertTrue("Every word in order in: $text", expected in got)
        assertEquals("Each paragraph once", 1, got.windowed(expected.length).count { it == expected })
    }

    @Test fun anEpubReadsBack() = readsBack(DocumentKind.EPUB)

    @Test fun aWordDocumentReadsBack() = readsBack(DocumentKind.WORD)
}
