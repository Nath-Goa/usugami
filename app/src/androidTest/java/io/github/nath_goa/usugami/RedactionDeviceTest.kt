package io.github.nath_goa.usugami

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNull
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentNameDictionary
import com.tom_roush.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode
import com.tom_roush.pdfbox.pdmodel.PDJavascriptNameTreeNode
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification
import com.tom_roush.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile
import com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDMarkInfo
import com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureElement
import com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureTreeRoot
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentGroup
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionJavaScript
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationFileAttachment
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationRubberStamp
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquareCircle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.pdmodel.PDDestinationNameTreeNode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import io.github.nath_goa.usugami.core.page.IdKind
import io.github.nath_goa.usugami.core.page.IdNumbers
import io.github.nath_goa.usugami.core.page.PageLines
import io.github.nath_goa.usugami.core.page.RedactBox
import io.github.nath_goa.usugami.core.page.Redaction
import io.github.nath_goa.usugami.data.files.RecentFiles
import io.github.nath_goa.usugami.data.redact.Redactor
import io.github.nath_goa.usugami.data.tools.IdFind
import io.github.nath_goa.usugami.data.tools.PageRendering
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfPasswordRequired
import io.github.nath_goa.usugami.data.tools.PdfToolsEngine
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import java.util.zip.Inflater

/**
 * Redact PDF: what the boxes cover is gone from the whole file, not just hidden; the pages without
 * boxes stay as they were; sizes and turns are kept; metadata, bookmarks, tags, attachments,
 * scripts and form fields that could repeat the hidden text are removed; Find text boxes the right
 * words on upright, turned and cropped pages; and cancelling leaves nothing behind. The PDFs are
 * made up here.
 */
class RedactionDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val engine = PdfToolsEngine(context)
    private val results = File(context.getExternalFilesDir(null), "test-results").apply { mkdirs() }
    private var nextId = 3001L

    private fun import(file: File): PdfInput = engine.import(Uri.fromFile(file), nextId++)

    private fun save(file: File, name: String): File = file.copyTo(File(results, name), overwrite = true)

    private fun write(content: PDPageContentStream, text: String, x: Float, y: Float, size: Float = 14f) {
        content.beginText()
        content.setFont(PDType1Font.HELVETICA, size)
        content.newLineAtOffset(x, y)
        // The word SECRET is red and the rest black, so a picture of the page shows whether every
        // bit of it is covered.
        for (part in text.split(Regex("(?=SECRET)|(?<=SECRET)"))) {
            if (part.isEmpty()) continue
            if (part == "SECRET") content.setNonStrokingColor(1f, 0f, 0f) else content.setNonStrokingColor(0f, 0f, 0f)
            content.showText(part)
        }
        content.endText()
    }

    /** Whether [pixel] is the red of the word SECRET, smoothed edges included. */
    private fun red(pixel: Int) = Color.red(pixel) > 150 && Color.green(pixel) < 110 && Color.blue(pixel) < 110

    /** A plain image [width] × [height] pixels big, in [color]. */
    private fun image(doc: PDDocument, width: Int, height: Int, color: Int) =
        LosslessFactory.createFromImage(doc, createBitmap(width, height).apply { eraseColor(color) })

    /**
     * Four pages, the word SECRET (in red) on all but page 3, and the same word hidden in every
     * place a PDF can keep text besides its pages:
     * 1. A4, upright: text, a form drawing FORMSECRET and an image, both listed in resources it
     *    shares with page 3; a sticky note, a green square comment, a filled-in form field, private
     *    application data and a thumbnail
     * 2. A4, turned clockwise (/Rotate 90), so its text runs down the page as shown
     * 3. A4, upright, without the word: shares page 1's resources and draws its own image, and has a
     *    form field of its own; it is never redacted. The word is only in what Usugami removes from
     *    every page: an attached file (with its pop-up and a reply to it) and the details of a
     *    digital signature
     * 4. A4 with a crop box that leaves a 100-point border off on every side
     * Also: the document information, XMP metadata, a bookmark, named destinations (in a tree whose
     * leaves list their first and last names), an attached file, JavaScript (also run on opening),
     * tags with alternate text and ActualText, and the certificates of signatures (/DSS).
     */
    private fun secrets(name: String): File = File(context.cacheDir, name).also { file ->
        PDDocument().use { doc ->
            val shared = PDResources()
            val pages = (0 until 4).map { index ->
                PDPage(PDRectangle.A4).also { page ->
                    when (index) {
                        0, 2 -> page.resources = shared
                        1 -> page.rotation = 90
                        3 -> page.cropBox = PDRectangle(100f, 100f, PDRectangle.A4.width - 200f, PDRectangle.A4.height - 200f)
                    }
                    doc.addPage(page)
                }
            }
            val (first, turned, plain, cropped) = pages
            val form = PDFormXObject(doc).apply {
                bBox = PDRectangle(0f, 0f, 300f, 40f)
                resources = PDResources().apply { put(COSName.getPDFName("F1"), PDType1Font.HELVETICA) }
                stream.createOutputStream().use { it.write("BT /F1 12 Tf 5 15 Td (FORM) Tj 1 0 0 rg (SECRET) Tj 0 g ( drawn in a form) Tj ET".toByteArray()) }
            }
            PDPageContentStream(doc, first).use { content ->
                write(content, "Public heading", 72f, 760f)
                write(content, "The agent SECRET met them.", 72f, 700f)
                write(content, "Lunch at Café José with Jane", 72f, 660f)
                write(content, "Doe and nobody else.", 72f, 640f)
                content.saveGraphicsState()
                content.transform(com.tom_roush.pdfbox.util.Matrix.getTranslateInstance(72f, 560f))
                content.drawForm(form)
                content.restoreGraphicsState()
                content.drawImage(image(doc, 37, 23, Color.rgb(200, 120, 40)), 72f, 450f, 74f, 46f)
            }
            PDPageContentStream(doc, turned).use { content -> write(content, "TOP SECRET on a turned page", 150f, 420f) }
            PDPageContentStream(doc, plain).use { content ->
                write(content, "Unredacted page text stays.", 72f, 700f)
                content.drawImage(image(doc, 41, 29, Color.rgb(40, 120, 200)), 72f, 500f, 82f, 58f)
            }
            PDPageContentStream(doc, cropped).use { content -> write(content, "A SECRET inside the crop box", 150f, 420f) }

            // Comments: a sticky note and a green square, on page 1.
            first.annotations.add(PDAnnotationText().apply {
                rectangle = PDRectangle(500f, 700f, 20f, 20f)
                contents = "SECRET note"
            })
            first.annotations.add(PDAnnotationSquareCircle(PDAnnotationSquareCircle.SUB_TYPE_SQUARE).apply {
                rectangle = PDRectangle(400f, 100f, 80f, 60f)
                color = PDColor(floatArrayOf(0f, 0.6f, 0f), PDDeviceRGB.INSTANCE)
                interiorColor = PDColor(floatArrayOf(0f, 0.6f, 0f), PDDeviceRGB.INSTANCE)
                constructAppearances()
            })
            // Form fields: one on page 1, one on page 3.
            val acroForm = PDAcroForm(doc)
            doc.documentCatalog.acroForm = acroForm
            acroForm.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            acroForm.defaultAppearance = "/Helv 12 Tf 0 0 1 rg"
            for ((page, fieldName, value) in listOf(Triple(first, "name", "SECRET field value"), Triple(plain, "keepme", "public value"))) {
                val field = PDTextField(acroForm)
                field.partialName = fieldName
                val widget = field.widgets[0]
                widget.rectangle = PDRectangle(72f, 300f, 250f, 24f)
                widget.page = page
                page.annotations.add(widget)
                acroForm.fields.add(field)
                field.value = value
            }
            // On page 3: a file attached as a comment, with its pop-up and a reply…
            val attachment = PDAnnotationFileAttachment().apply {
                rectangle = PDRectangle(500f, 600f, 20f, 20f)
                contents = "payroll.txt"
                this.file = PDComplexFileSpecification().apply {
                    setFile("payroll.txt")
                    embeddedFile = PDEmbeddedFile(doc, "SECRET payroll".byteInputStream())
                }
            }
            val popup = PDAnnotationPopup().apply {
                rectangle = PDRectangle(400f, 500f, 150f, 80f)
                cosObject.setItem(COSName.PARENT, attachment)
            }
            attachment.popup = popup
            val reply = PDAnnotationText().apply {
                rectangle = PDRectangle(530f, 600f, 20f, 20f)
                contents = "Is this the latest?"
                inReplyTo = attachment
            }
            plain.annotations.addAll(listOf(attachment, popup, reply))
            // …and an invisible digital signature, with its signer's certificates kept for the catalog.
            val signature = PDSignatureField(acroForm)
            signature.widgets[0].apply {
                rectangle = PDRectangle(0f, 0f, 0f, 0f)
                page = plain
                plain.annotations.add(this)
            }
            signature.value = PDSignature().apply {
                this.name = "SECRET signer"
                reason = "SECRET reason"
                location = "SECRET place"
                contents = "SECRET cert".toByteArray()
            }
            acroForm.fields.add(signature)
            acroForm.setSignaturesExist(true)
            doc.documentCatalog.cosObject.setItem(COSName.getPDFName("DSS"), COSDictionary().apply {
                setItem(COSName.getPDFName("Certs"), COSArray().apply { add(PDStream(doc, "SECRET cert".byteInputStream()).cosObject) })
            })
            // Private application data and a thumbnail.
            val private = COSDictionary().apply { setItem(COSName.getPDFName("Usugami"), COSDictionary().apply { setString(COSName.getPDFName("Private"), "SECRET private") }) }
            first.cosObject.setItem(COSName.PIECE_INFO, private)
            doc.documentCatalog.cosObject.setItem(COSName.PIECE_INFO, private)
            first.cosObject.setItem(COSName.getPDFName("Thumb"), image(doc, 30, 42, Color.GRAY).cosObject)

            doc.documentInformation.apply {
                title = "SECRET title"
                author = "SECRET author"
                keywords = "SECRET"
            }
            doc.documentCatalog.metadata = PDMetadata(doc, "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><dc>SECRET xmp</dc></x:xmpmeta>".byteInputStream())
            val outline = PDDocumentOutline()
            outline.addLast(PDOutlineItem().apply {
                title = "SECRET chapter"
                destination = PDPageFitDestination().apply { page = first }
            })
            doc.documentCatalog.documentOutline = outline

            val names = PDDocumentNameDictionary(doc.documentCatalog)
            names.dests = PDDestinationNameTreeNode().apply {
                setKids(listOf(
                    PDDestinationNameTreeNode().apply {
                        setNames(mapOf<String, PDPageDestination>(
                            "SECRETDEST" to PDPageFitDestination().apply { page = first },
                            "keep" to PDPageFitDestination().apply { page = plain },
                        ))
                    },
                    PDDestinationNameTreeNode().apply { setNames(mapOf<String, PDPageDestination>("zz" to PDPageFitDestination().apply { page = plain })) },
                ))
            }
            names.embeddedFiles = PDEmbeddedFilesNameTreeNode().apply {
                val attached = PDEmbeddedFile(doc, "SECRET attachment".byteInputStream())
                setNames(mapOf("notes.txt" to PDComplexFileSpecification().apply {
                    setFile("notes.txt")
                    embeddedFile = attached
                }))
            }
            names.setJavascript(PDJavascriptNameTreeNode().apply { setNames(mapOf("hello" to PDActionJavaScript("app.alert('SECRET script');"))) })
            doc.documentCatalog.names = names
            doc.documentCatalog.openAction = PDActionJavaScript("app.alert('SECRET on opening');")

            val tags = PDStructureTreeRoot()
            tags.appendKid(PDStructureElement("P", tags).apply {
                page = first
                actualText = "SECRET actual text"
                alternateDescription = "SECRET alternate text"
            })
            doc.documentCatalog.structureTreeRoot = tags
            doc.documentCatalog.markInfo = PDMarkInfo().apply { isMarked = true }
            doc.save(file)
        }
    }

    /** The glyphs of each place [word] is written on [page], found by PDFBox's own text extraction. */
    private fun occurrences(page: List<TextPosition>, word: String): List<List<TextPosition>> {
        val text = page.joinToString("") { it.unicode }
        val found = ArrayList<List<TextPosition>>()
        var at = text.indexOf(word)
        while (at >= 0) {
            found += page.subList(at, at + word.length)
            at = text.indexOf(word, at + word.length)
        }
        return found
    }

    /**
     * Whether [glyph]'s origin, where its baseline starts, is inside [box] on a page [width] ×
     * [height] points as shown: PDFBox's own reading of where the glyph is, whichever way it runs.
     */
    private fun inside(glyph: TextPosition, box: RedactBox, width: Float, height: Float): Boolean {
        val x = glyph.x / width
        val y = glyph.y / height
        return x in box.left..box.right && y in box.top..box.bottom
    }

    /** Page [index] of [file] as shown, [scale] pixels per point, on white. */
    private fun render(file: File, index: Int, scale: Float = 1f) = renderPage(file, index, scale)

    /**
     * Page [index] of [file] as shown, [shown] points big (from the PDF itself), on white, drawn
     * exactly that big into [pixels] (see [PageRendering]): Android's own sizing, in whole points,
     * stretches it from Android 17 by up to a point.
     */
    private fun renderExactly(file: File, index: Int, shown: Pair<Float, Float>, pixels: Pair<Int, Int>): Bitmap =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                renderer.openPage(index).use { page ->
                    createBitmap(pixels.first, pixels.second).also {
                        it.eraseColor(Color.WHITE)
                        PageRendering.render(page, it, shown.first, shown.second)
                    }
                }
            }
        }

    /** Every pixel of [box] in [bitmap] is black (but for its rounded edges). */
    private fun allBlack(bitmap: Bitmap, box: RedactBox): Boolean {
        val left = (box.left * bitmap.width).toInt() + 1
        val right = (box.right * bitmap.width).toInt() - 1
        val top = (box.top * bitmap.height).toInt() + 1
        val bottom = (box.bottom * bitmap.height).toInt() - 1
        for (y in top until bottom) for (x in left until right) {
            val pixel = bitmap.getPixel(x, y)
            if (Color.red(pixel) > 40 || Color.green(pixel) > 40 || Color.blue(pixel) > 40) return false
        }
        return true
    }

    // ---- Find text ----

    @Test fun findTextBoxesEveryMatchAndNothingElse() {
        val file = secrets("find.pdf")
        val source = import(file)
        val matches = engine.findText(source, "secret")
        val boxes = matches.flatten()
        val glyphs = glyphsByPage(file)
        PDDocument.load(file).use { doc ->
            for (pageIndex in 0 until 4) {
                val page = doc.getPage(pageIndex)
                val turned = page.rotation % 180 != 0
                val width = if (turned) page.cropBox.height else page.cropBox.width
                val height = if (turned) page.cropBox.width else page.cropBox.height
                val onPage = boxes.filter { it.page == pageIndex }
                val secrets = occurrences(glyphs[pageIndex], "SECRET")
                if (pageIndex == 2) {
                    assertTrue("Page 3 has nothing to find", onPage.isEmpty())
                    continue
                }
                assertTrue("Page ${pageIndex + 1} has the word", secrets.isNotEmpty())
                // Every letter of every match is boxed…
                for (glyph in secrets.flatten()) {
                    assertTrue(
                        "'${glyph.unicode}' at ${glyph.x}, ${glyph.y} on page ${pageIndex + 1} ($width × $height) is boxed: $onPage",
                        onPage.any { inside(glyph, it, width, height) },
                    )
                }
                // …and the words around them aren't.
                val neighbours = glyphs[pageIndex].filter { glyph -> secrets.none { glyph in it } && glyph.unicode.isNotBlank() }
                val nearby = neighbours.filter { glyph -> onPage.any { inside(glyph, it, width, height) } }
                assertTrue("Only the matches on page ${pageIndex + 1} are boxed, not ${nearby.joinToString("") { it.unicode }}", nearby.isEmpty())
            }
        }
        // Page 1: SECRET, FORMSECRET (drawn inside a form) and the filled-in form field, which the
        // preview shows too, one line each, then the smallest box at the corner of the sticky note
        // that says it (one for all of a page's comments, as the page has boxes over its text);
        // page 2 and page 4 once each.
        assertEquals(listOf(0, 0, 0, 0, 1, 3), matches.map { it.single().page })
        val note = matches[3].single()
        assertEquals(Redaction.MIN_SIZE, note.width, 1e-6f)
        assertEquals("At the sticky note", 500f / PDRectangle.A4.width, note.left, 0.01f)

        // Redacted with those boxes, not a speck of the red word is left on any page.
        val redacted = save(engine.redact(source, boxes, "find_redacted").file, "find_redacted.pdf")
        for (index in listOf(0, 1, 3)) {
            assertTrue("Page ${index + 1} shows the word to begin with", pixels(render(file, index, 2f)).any(::red))
            val left = pixels(render(redacted, index, 2f)).count(::red)
            assertEquals("Red pixels left on page ${index + 1}", 0, left)
        }
    }

    @Test fun findTextMatchesAcrossLinesIgnoringCaseAndAccents() {
        val source = import(secrets("phrases.pdf"))
        // "Jane" ends a line and "Doe" starts the next: one box for each line.
        val jane = engine.findText(source, "jane   DOE").single()
        assertEquals(2, jane.size)
        assertTrue(jane.all { it.page == 0 })
        assertTrue("The second box is lower", jane[1].top > jane[0].bottom - 0.005f)
        assertEquals(1, engine.findText(source, "cafe jose").size)
        assertTrue(engine.findText(source, "nowhere to be found").isEmpty())
        assertTrue(engine.findText(source, "   ").isEmpty())
    }

    /**
     * As Chromium prints a soft hyphen inside a word (also a zero-width space or joiner): its
     * font's space, with the character in an /ActualText span, and the next letters start where
     * that space did. Such a space splits no word; a space the next letter is drawn well away from,
     * as on a line drawn from right to left, stays one.
     */
    @Test fun aSpaceThatTakesNoRoomSplitsNoWord() {
        val file = File(context.cacheDir, "unseen-spaces.pdf")
        val font = PDType1Font.HELVETICA
        fun width(text: String) = font.getStringWidth(text) / 1000f * 14f
        unseenSpacesPdf(
            file,
            // A line drawn from right to left, letter by letter: its space is a space.
            "BT /F1 14 Tf 1 0 0 1 300 600 Tm (X) Tj 1 0 0 1 286 600 Tm ( ) Tj 1 0 0 1 272 600 Tm (Y) Tj ET",
        )
        val source = import(file)
        val box = engine.findText(source, "Wolfgang Tifflinger").single().single()
        val start = 72f + width("Hello ")
        assertTrue("Over the whole name: $box", box.left * 595f in start - 6f..start && box.right * 595f > start + width("Wolfgang Tifflinger"))
        assertEquals(1, engine.findText(source, "X Y").size)
    }

    /**
     * Page 1: the text layer of a scan lying 3 degrees askew, as text recognition writes it, each
     * word from its own point of its line's tilted baseline, invisible; the name is further along on
     * each of its eight lines. Page 2: level text, and a watermark written across the page in red.
     * The name is found on every line of both, and the watermark's box covers all of it.
     */
    @Test fun textOnALineThatIsNotLevelIsFound() {
        val file = File(context.cacheDir, "askew.pdf")
        val font = PDType1Font.HELVETICA
        val lines = 8
        PDDocument().use { doc ->
            val askew = PDPage(PDRectangle.A4).also(doc::addPage)
            askew.resources = PDResources().apply { put(COSName.getPDFName("F1"), font) }
            val filler = listOf("lorem", "ipsum", "dolor", "sit", "amet", "elit", "sed", "do", "magna", "aliqua", "ut", "enim", "minim")
            val angle = Math.toRadians(3.0)
            val cos = kotlin.math.cos(angle).toFloat()
            val sin = kotlin.math.sin(angle).toFloat()
            val layer = StringBuilder("BT 3 Tr /F1 11 Tf\n")
            for (k in 0 until lines) {
                val words = ArrayList<String>()
                for (i in 0 until k) words += filler[(i + k) % filler.size]
                words += listOf("Wolfgang", "Tifflinger")
                while (font.getStringWidth(words.joinToString(" ")) / 1000f * 11f < 440f) words += filler[(words.size + k) % filler.size]
                var along = 0f
                for (word in words) {
                    layer.append("%.5f %.5f %.5f %.5f %.2f %.2f Tm (%s) Tj\n".format(java.util.Locale.ROOT, cos, sin, -sin, cos, 60f + along * cos, 760f - k * 40f + along * sin, word))
                    along += font.getStringWidth("$word ") / 1000f * 11f
                }
            }
            askew.setContents(PDStream(doc, layer.append("ET").toString().byteInputStream()))
            val marked = PDPage(PDRectangle.A4).also(doc::addPage)
            PDPageContentStream(doc, marked).use { content ->
                write(content, "Agreement with Wolfgang Tifflinger of Vienna.", 72f, 780f, 12f)
                content.beginText()
                content.setFont(font, 28f)
                content.setNonStrokingColor(1f, 0f, 0f)
                content.setTextMatrix(com.tom_roush.pdfbox.util.Matrix.getRotateInstance(Math.PI / 4, 120f, 250f))
                content.showText("Licensed to Wolfgang Tifflinger")
                content.endText()
            }
            doc.save(file)
        }
        val source = import(file)
        val found = engine.findText(source, "wolfgang tifflinger")
        assertEquals("The name on every line of the scan askew", lines, found.count { it.first().page == 0 })
        assertEquals("The name in the level text and in the watermark", 2, found.count { it.first().page == 1 })
        val watermark = engine.findText(source, "Licensed to Wolfgang Tifflinger")
        assertEquals("The watermark, as one match", 1, watermark.size)
        assertTrue("The watermark is red to begin with", pixels(render(file, 1, 2f)).count(::red) > 1000)
        val redacted = save(engine.redact(source, watermark.flatten(), "askew_redacted").file, "askew_redacted.pdf")
        assertEquals("Red pixels left of the watermark", 0, pixels(render(redacted, 1, 2f)).count(::red))
    }

    /**
     * Page 1: a seal, its words round a circle in red, each letter turned its own way. Page 2: three
     * lines of a text layer whose words lie at two angles by turns, as text recognition may give
     * them (half a degree and one, 2.8 and 3.2 degrees, either side of level). Page 3: two lines 30
     * degrees either side of level. Every phrase is found where it is, and the seal blacked out whole.
     */
    @Test fun textOnACurveOrAtAnglesThatChangeAlongItsLineIsFound() {
        val file = File(context.cacheDir, "curved.pdf")
        val font = PDType1Font.HELVETICA
        fun width(text: String, size: Float) = font.getStringWidth(text) / 1000f * size
        fun show(content: PDPageContentStream, text: String, x: Float, y: Float, size: Float, degrees: Double) {
            content.beginText()
            content.setFont(font, size)
            content.setTextMatrix(com.tom_roush.pdfbox.util.Matrix.getRotateInstance(Math.toRadians(degrees), x, y))
            content.showText(text)
            content.endText()
        }
        PDDocument().use { doc ->
            PDPageContentStream(doc, PDPage(PDRectangle.A4).also(doc::addPage)).use { content ->
                content.setNonStrokingColor(1f, 0f, 0f)
                val seal = "SEAL OF WOLFGANG TIFFLINGER"
                val radius = 150f
                var angle = Math.PI / 2 + width(seal, 14f) / radius / 2
                for (letter in seal.map(Char::toString)) {
                    show(content, letter, 297f + radius * kotlin.math.cos(angle).toFloat(), 450f + radius * kotlin.math.sin(angle).toFloat(), 14f, Math.toDegrees(angle - Math.PI / 2))
                    angle -= width(letter, 14f) / radius
                }
            }
            PDPageContentStream(doc, PDPage(PDRectangle.A4).also(doc::addPage)).use { content ->
                for ((k, angles) in listOf(0.5 to 1.0, 2.8 to 3.2, -0.3 to 0.3).withIndex()) {
                    val middle = Math.toRadians((angles.first + angles.second) / 2)
                    var along = 0f
                    for ((i, word) in listOf("lorem", "ipsum", "Wolfgang", "Tifflinger", "dolor", "sit", "amet").withIndex()) {
                        val x = 60f + along * kotlin.math.cos(middle).toFloat()
                        val y = 700f - 100f * k + along * kotlin.math.sin(middle).toFloat()
                        show(content, word, x, y, 11f, if (i % 2 == 0) angles.first else angles.second)
                        along += width("$word ", 11f)
                    }
                }
            }
            PDPageContentStream(doc, PDPage(PDRectangle.A4).also(doc::addPage)).use { content ->
                show(content, "PRIVATE WOLFGANG TIFFLINGER", 100f, 300f, 14f, 30.0)
                show(content, "PRIVATE WOLFGANG TIFFLINGER", 300f, 69.05f, 14f, -30.0)
            }
            doc.save(file)
        }
        val source = import(file)
        val seal = engine.findText(source, "seal of wolfgang tifflinger")
        assertEquals("The seal", 1, seal.size)
        for (phrase in listOf("lorem ipsum", "ipsum wolfgang", "wolfgang tifflinger", "tifflinger dolor", "sit amet")) {
            assertEquals("$phrase on each line", 3, engine.findText(source, phrase).count { it.first().page == 1 })
        }
        assertEquals("Both lines at 30 degrees", 2, engine.findText(source, "private wolfgang tifflinger").count { it.first().page == 2 })
        assertTrue("The seal is red to begin with", pixels(render(file, 0, 2f)).count(::red) > 1000)
        val redacted = save(engine.redact(source, seal.flatten(), "curved_redacted").file, "curved_redacted.pdf")
        assertEquals("Red pixels left of the seal", 0, pixels(render(redacted, 0, 2f)).count(::red))
    }

    // ---- Find ID numbers ----

    /**
     * Every number here is made up. Page 1 has one of each kind and a number that only looks like a
     * mobile number; page 2 has an Aadhaar number in a hidden form field; page 3 is a picture. A GSTIN
     * is in a form field on no page.
     */
    private fun idNumbers(name: String): File = File(context.cacheDir, name).also { file ->
        PDDocument().use { doc ->
            val (typed, hidden, picture) = (0 until 3).map { PDPage(PDRectangle.A4).also(doc::addPage) }
            PDPageContentStream(doc, typed).use { content ->
                write(content, "Aadhaar: 2345 6789 0124", 72f, 700f)
                write(content, "PAN: ZZZPZ1234Z", 72f, 660f)
                write(content, "GSTIN: 27ZZZCZ4321Z1ZL", 72f, 620f)
                write(content, "Mobile: +91 98765 43210", 72f, 580f)
                write(content, "Order 9123456780", 72f, 540f)
            }
            PDPageContentStream(doc, picture).use { content -> content.drawImage(image(doc, 40, 30, Color.rgb(40, 120, 200)), 72f, 500f, 80f, 60f) }
            val form = PDAcroForm(doc)
            doc.documentCatalog.acroForm = form
            form.fields.add(PDTextField(form).apply {
                partialName = "uid"
                cosObject.setString(COSName.V, "2345-6789-0124")
                widgets[0].apply {
                    rectangle = PDRectangle(72f, 600f, 200f, 20f)
                    isHidden = true
                    page = hidden
                    hidden.annotations.add(this)
                }
            })
            form.fields.add(PDTextField(form).apply {
                partialName = "former"
                cosObject.setString(COSName.V, "27ZZZCZ4321Z1ZL")
            })
            doc.save(file)
        }
    }

    @Test fun findIdNumbersListsEachOnceAndTheSureOnesFirst() {
        val search = engine.findIdNumbers(import(idNumbers("ids.pdf")))
        assertEquals(
            listOf("AADHAAR 234567890124 true [0, 1]", "PAN ZZZPZ1234Z true [0]", "GSTIN 27ZZZCZ4321Z1ZL true [0]", "MOBILE 9876543210 true [0]", "MOBILE 9123456780 false [0]"),
            search.finds.map { "${it.kind} ${it.value} ${it.sure} ${it.pages}" },
        )
        assertEquals("The page with a picture alone", listOf(2), search.textless)
        assertTrue(search.unread.isEmpty())
    }

    /** Those of [values] that any text of [file] holds, however it is written, in any script's digits. */
    private fun idNumbersIn(file: File, values: List<String>): List<String> = PDDocument.load(file).use { doc ->
        val texts = everything(doc).map { text -> IdNumbers.asciiDigits(text).filter { it.isLetterOrDigit() } }
        values.filter { value -> texts.any { value in it } }
    }

    /** Redacts [finds] in [source], as the view model hands them on: every way each is written. */
    private fun redactIdNumbers(source: PdfInput, finds: List<IdFind>, name: String): File =
        save(engine.redact(source, finds.flatMap { it.places.flatten() }, name, searched = finds.flatMap { it.written + it.value }.distinct()).file, "$name.pdf")

    @Test fun redactingIdNumbersLeavesNoneInTheFile() {
        val file = idNumbers("ids-redact.pdf")
        val source = import(file)
        val finds = engine.findIdNumbers(source).finds
        val values = listOf("234567890124", "ZZZPZ1234Z", "27ZZZCZ4321Z1ZL", "9876543210", "9123456780")
        // What is looked for is there to begin with.
        assertEquals(values, idNumbersIn(file, values))
        val redacted = redactIdNumbers(source, finds, "ids_redacted")
        assertEquals("Still in the file", emptyList<String>(), idNumbersIn(redacted, values))
        val page = render(redacted, 0, 2f)
        for (box in finds.flatMap { it.places.flatten() }.filter { it.page == 0 && it.width > Redaction.MIN_SIZE * 1.01f }) assertTrue("$box is black", allBlack(page, box))
    }

    /** One Aadhaar number on three lines in a row and one mobile number twice on a line, their boxes overlapping: every copy is boxed. */
    @Test fun aNumberRightBelowOrBesideItselfIsBlackedOutEachTime() {
        val file = File(context.cacheDir, "ids-close.pdf")
        val size = 12f
        val number = "2345 6789 0124"
        val lines = listOf(700f, 685.6f, 671.2f)
        PDDocument().use { doc ->
            PDPageContentStream(doc, PDPage(PDRectangle.A4).also(doc::addPage)).use { content ->
                for (y in lines) write(content, "Aadhaar: $number", 72f, y, size)
                write(content, "Mobile: 9876543210/9876543210", 72f, 600f, size)
            }
            doc.save(file)
        }
        val source = import(file)
        val finds = engine.findIdNumbers(source).finds
        assertEquals(listOf("234567890124 3", "9876543210 2"), finds.map { "${it.value} ${it.places.size}" })
        val redacted = redactIdNumbers(source, finds, "ids_close_redacted")
        val page = render(redacted, 0, 3f)
        fun assertBlack(before: String, digits: String, y: Float) {
            val left = 72f + PDType1Font.HELVETICA.getStringWidth(before) / 1000 * size
            val right = left + PDType1Font.HELVETICA.getStringWidth(digits) / 1000 * size
            val drawn = Redaction.between(0, left / 595.28f, 1 - (y + 0.72f * size) / 841.89f, right / 595.28f, 1 - y / 841.89f)
            assertTrue("$digits after \"$before\" at $y", allBlack(page, drawn))
        }
        for (y in lines) assertBlack("Aadhaar: ", number, y)
        assertBlack("Mobile: ", "9876543210", 600f)
        assertBlack("Mobile: 9876543210/", "9876543210", 600f)
        assertEquals("Still in the file", emptyList<String>(), idNumbersIn(redacted, finds.map { it.value }))
    }

    /**
     * Page 1 has a mobile number; pages 2 and 3 have it in a link, page 3 with letters touching it,
     * and page 6 as text that way. An Aadhaar number is in Devanagari digits alone: in a hidden field
     * (page 4), in a comment (page 5) and in the name of a field on no page. The comment's other lines
     * are a numbered list, which read as one row would be a row of figures. A PAN is in that comment
     * alone, and on page 6 with letters touching it; another field on no page is named after the
     * mobile number, written as only a number already known is recognised.
     */
    @Test fun aNumberIsFoundWhereverThePdfHasItAndHoweverItIsWritten() {
        val file = File(context.cacheDir, "ids-everywhere.pdf")
        val aadhaar = "\u0968\u0969\u096A\u096B \u096C\u096D\u096E\u096F \u0966\u0967\u0968\u096A"
        PDDocument().use { doc ->
            val pages = (0 until 6).map { PDPage(PDRectangle.A4).also(doc::addPage) }
            for ((page, text) in listOf(0 to "Mobile: 98765 43210", 1 to "Chat", 2 to "Email", 5 to "Write to asha9876543210@example.com today, see refZZZPZ1234Zcopy")) {
                PDPageContentStream(doc, pages[page]).use { content -> write(content, text, 72f, 700f) }
            }
            for ((page, address) in listOf(1 to "https://wa.me/919876543210", 2 to "mailto:asha9876543210@example.com")) {
                pages[page].annotations.add(PDAnnotationLink().apply {
                    rectangle = PDRectangle(72f, 695f, 80f, 20f)
                    action = PDActionURI().apply { uri = address }
                })
            }
            val form = PDAcroForm(doc)
            doc.documentCatalog.acroForm = form
            form.fields.add(PDTextField(form).apply {
                partialName = "id"
                cosObject.setString(COSName.V, aadhaar)
                widgets[0].apply {
                    rectangle = PDRectangle(72f, 600f, 200f, 20f)
                    isHidden = true
                    page = pages[3]
                    pages[3].annotations.add(this)
                }
            })
            form.fields.add(PDTextField(form).apply { partialName = "id $aadhaar" })
            // A dot is for the full name, so PDFBox takes none in a part of it, but PDFs have them.
            form.fields.add(PDTextField(form).apply { cosObject.setString(COSName.T, "asha987.654.3210") })
            pages[4].annotations.add(PDAnnotationText().apply {
                rectangle = PDRectangle(72f, 600f, 20f, 20f)
                contents = "$aadhaar\n1 91234 56780\n2 98765 43210\nPAN ZZZPZ1234Z"
            })
            doc.save(file)
        }
        for (touched in listOf("asha987.654.3210", "refZZZPZ1234Zcopy")) assertEquals("$touched alone", 0, IdNumbers.find(touched).size)
        val source = import(file)
        val finds = engine.findIdNumbers(source).finds
        assertEquals(
            setOf("234567890124 [3, 4]", "9876543210 [0, 1, 2, 4, 5]", "9123456780 [4]", "ZZZPZ1234Z [4, 5]"),
            finds.mapTo(HashSet()) { "${it.value} ${it.pages}" },
        )
        val values = finds.map { it.value }
        assertEquals(values, idNumbersIn(file, values))
        val redacted = redactIdNumbers(source, finds, "ids_everywhere_redacted")
        assertEquals("Still in the file", emptyList<String>(), idNumbersIn(redacted, values))
    }

    /**
     * Page 1 has two mobile numbers. Page 2 has them where their digits read as other numbers too: one
     * with 91 before it is an Aadhaar number by its check digit and the word beside it, the other
     * stands between a serial number and a PIN code. Each is still boxed there, picked without the others.
     */
    @Test fun aNumberIsAlsoBoxedWhereItsDigitsWereReadAsAnother() {
        val linked = "Mobile linked to Aadhaar: 91" to "9876543200"
        val row = "1 " to "964 274 6840"
        fun pdf(name: String, vararg pages: List<String>) = File(context.cacheDir, name).also { file ->
            PDDocument().use { doc ->
                for (lines in pages) PDPageContentStream(doc, PDPage(PDRectangle.A4).also(doc::addPage)).use { content ->
                    lines.forEachIndexed { i, line -> write(content, line, 72f, 700f - 100f * i, 12f) }
                }
                doc.save(file)
            }
        }
        val second = listOf(linked.first + linked.second, "${row.first}${row.second} 638300")
        // What page 2 gives by itself: the first mobile number isn't among it, only the Aadhaar number over its digits.
        val alone = engine.findIdNumbers(import(pdf("ids-other-alone.pdf", second))).finds.map { it.value }
        assertTrue("$alone", "919876543200" in alone && "9876543200" !in alone)

        val source = import(pdf("ids-other.pdf", listOf("Mobile: 98765 43200", "Mobile: 964 274 6840"), second))
        val mobiles = engine.findIdNumbers(source).finds.filter { it.value in listOf("9876543200", "9642746840") }
        assertEquals(setOf("9876543200 [0, 1]", "9642746840 [0, 1]"), mobiles.mapTo(HashSet()) { "${it.value} ${it.pages}" })
        val redacted = redactIdNumbers(source, mobiles, "ids_other_redacted")
        val page = render(redacted, 1, 3f)
        for ((i, line) in listOf(linked, row).withIndex()) {
            val left = 72f + PDType1Font.HELVETICA.getStringWidth(line.first) / 1000 * 12f
            val right = left + PDType1Font.HELVETICA.getStringWidth(line.second) / 1000 * 12f
            val y = 700f - 100f * i
            assertTrue("$line on page 2", allBlack(page, Redaction.between(1, left / 595.28f, 1 - (y + 8.6f) / 841.89f, right / 595.28f, 1 - y / 841.89f)))
        }
        assertEquals("Still in the file", emptyList<String>(), idNumbersIn(redacted, mobiles.map { it.value }))
    }

    /** A PAN on page 1, and inside the GSTIN made from it on page 2 and in a link on page 3: picked alone, it is nowhere any more. */
    @Test fun aPanIsAlsoBlackedOutInsideAGstin() {
        val file = File(context.cacheDir, "ids-pan.pdf")
        PDDocument().use { doc ->
            val pages = (0 until 3).map { PDPage(PDRectangle.A4).also(doc::addPage) }
            for ((page, text) in listOf("PAN: ZZZCZ4321Z", "GSTIN: 27ZZZCZ4321Z1ZL", "Invoice").withIndex()) {
                PDPageContentStream(doc, pages[page]).use { content -> write(content, text, 72f, 700f) }
            }
            pages[2].annotations.add(PDAnnotationLink().apply {
                rectangle = PDRectangle(72f, 695f, 80f, 20f)
                action = PDActionURI().apply { uri = "https://example.org/bill/27ZZZCZ4321Z1ZL" }
            })
            doc.save(file)
        }
        val source = import(file)
        val finds = engine.findIdNumbers(source).finds
        assertEquals(listOf("PAN [0, 1, 2]", "GSTIN [1, 2]"), finds.map { "${it.kind} ${it.pages}" })
        val redacted = redactIdNumbers(source, finds.take(1), "ids_pan_redacted")
        assertEquals("Still in the file", emptyList<String>(), idNumbersIn(redacted, listOf("ZZZCZ4321Z")))
        assertTrue("The GSTIN's box is black", allBlack(render(redacted, 1, 2f), finds[1].places.first().single()))
    }

    /** A scan with a text layer that isn't drawn, or only cut to: a number there is boxed with its whole line, one in text that shows alone. */
    @Test fun aNumberInAScansTextLayerIsBoxedWithItsWholeLine() {
        val file = File(context.cacheDir, "ids-scan.pdf")
        val lines = listOf(
            Triple(RenderingMode.NEITHER, "Name Asha Aadhaar: 2345 6789 0124 issued in Goa", 700f),
            Triple(RenderingMode.NEITHER_CLIP, "Call the office Mobile: 98765 43210 before noon", 600f),
            Triple(RenderingMode.FILL, "Income tax PAN: ZZZPZ1234Z of the holder", 500f),
        )
        PDDocument().use { doc ->
            PDPageContentStream(doc, PDPage(PDRectangle.A4).also(doc::addPage)).use { content ->
                content.drawImage(image(doc, 40, 30, Color.rgb(220, 220, 210)), 36f, 36f, 523f, 770f)
                for ((mode, text, y) in lines) {
                    content.saveGraphicsState()
                    content.setRenderingMode(mode)
                    write(content, text, 72f, y)
                    content.restoreGraphicsState()
                }
            }
            doc.save(file)
        }
        val finds = engine.findIdNumbers(import(file)).finds
        for ((kind, line) in listOf(IdKind.AADHAAR, IdKind.MOBILE, IdKind.PAN).zip(lines)) {
            val box = finds.single { it.kind == kind }.places.flatten().single()
            val end = 72f + PDType1Font.HELVETICA.getStringWidth(line.second) / 1000 * 14f
            val whole = box.left <= 72f / 595.28f && box.right >= end / 595.28f
            assertEquals("$kind: the box from ${box.left * 595.28f} to ${box.right * 595.28f} covers the line from 72 to $end", kind != IdKind.PAN, whole)
        }
    }

    // ---- Redacting ----

    /** Every string and every decoded stream reachable in [doc], as text, for searching. */
    private fun everything(doc: PDDocument): List<String> {
        val texts = ArrayList<String>()
        val seen = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        val pending = ArrayDeque<COSBase>()
        pending += doc.document.trailer
        while (pending.isNotEmpty()) {
            val next = pending.removeLast()
            val item = (if (next is COSObject) next.`object` else next) ?: continue
            if (!seen.add(item)) continue
            when (item) {
                is COSString -> texts += item.string
                is COSName -> texts += item.name
                is COSArray -> item.forEach { pending += it }
                is COSDictionary -> {
                    for ((key, value) in item.entrySet()) {
                        texts += key.name
                        pending += value
                    }
                    if (item is COSStream) {
                        val bytes = try {
                            item.createInputStream().use { it.readBytes() }
                        } catch (_: Exception) {
                            item.createRawInputStream().use { it.readBytes() }
                        }
                        texts += String(bytes, Charsets.ISO_8859_1)
                        texts += String(bytes, Charsets.UTF_16BE)
                    }
                }
                else -> Unit
            }
        }
        return texts
    }

    /** The file's own bytes, and every stream in it inflated, as text: a check that doesn't go through PDFBox. */
    private fun rawTexts(file: File): List<String> {
        val bytes = file.readBytes()
        val raw = String(bytes, Charsets.ISO_8859_1)
        val texts = arrayListOf(raw)
        var at = raw.indexOf("stream")
        while (at >= 0) {
            var start = at + "stream".length
            if (raw.startsWith("\r\n", start)) start += 2 else if (raw.startsWith("\n", start)) start += 1
            val end = raw.indexOf("endstream", start)
            if (end < 0) break
            val inflater = Inflater()
            try {
                inflater.setInput(bytes, start, end - start)
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buffer)
                    if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                    out.write(buffer, 0, count)
                }
                texts += String(out.toByteArray(), Charsets.ISO_8859_1)
            } catch (_: Exception) {
                // Not deflated: its raw bytes are already searched.
            } finally {
                inflater.end()
            }
            at = raw.indexOf("stream", end + "endstream".length)
        }
        // Hex strings, as PDF writers use for text that isn't plain ASCII.
        Regex("<([0-9A-Fa-f\\s]{8,})>").findAll(raw).forEach { match ->
            val hex = match.groupValues[1].filterNot(Char::isWhitespace)
            val decoded = ByteArray(hex.length / 2) { i -> hex.substring(2 * i, 2 * i + 2).toInt(16).toByte() }
            texts += String(decoded, Charsets.ISO_8859_1)
            texts += String(decoded, Charsets.UTF_16BE)
        }
        return texts
    }

    /** A redaction of page 1 by Find text and a box over its image, of page 2 and page 4 by Find text; page 3 untouched. */
    private fun redactSecrets(name: String): Triple<File, File, List<RedactBox>> {
        val file = secrets("$name-source.pdf")
        val source = import(file)
        // Find text, then a box drawn over the image on page 1 (72, 450 to 146, 496 in points, y up).
        val found = engine.findText(source, "SECRET").flatten()
        val overImage = Redaction.between(0, 60f / 595f, 1 - 506f / 842f, 160f / 595f, 1 - 440f / 842f)
        val boxes = found + overImage
        val result = engine.redact(source, boxes, name)
        assertEquals("$name.pdf", result.file.name)
        return Triple(file, save(result.file, "$name.pdf"), boxes)
    }

    @Test fun redactedTextIsGoneFromTheWholeFile() {
        val (source, redacted, _) = redactSecrets("secrets_redacted")
        // The source has the word everywhere: the checks below would find it.
        PDDocument.load(source).use { doc -> assertTrue(everything(doc).any { it.contains("SECRET", ignoreCase = true) }) }
        assertTrue(rawTexts(source).any { it.contains("SECRET", ignoreCase = true) })

        PDDocument.load(redacted).use { doc ->
            assertEquals(4, doc.numberOfPages)
            for (number in 1..4) {
                val text = PDFTextStripper().apply {
                    startPage = number
                    endPage = number
                }.getText(doc)
                assertFalse("Page $number reads \"$text\"", text.contains("secret", ignoreCase = true))
                // Redacted pages are pictures: they have no text at all.
                if (number != 3) assertTrue("Page $number has text: $text", text.isBlank())
            }
            val leaks = everything(doc).filter { it.contains("SECRET", ignoreCase = true) }
            assertTrue("Still in the file: $leaks", leaks.isEmpty())
        }
        val rawLeaks = rawTexts(redacted).filter { it.contains("SECRET", ignoreCase = true) }
        assertTrue("Still in the file's bytes: ${rawLeaks.map { it.take(200) }}", rawLeaks.isEmpty())
    }

    @Test fun pagesKeepTheirSizeAndTurnAndTheBoxesAreBlackWherePlaced() {
        val (source, redacted, boxes) = redactSecrets("secrets_layout")
        // Each redacted page's size as shown, in points, by page.
        val shownSizes = HashMap<Int, Pair<Float, Float>>()
        PDDocument.load(source).use { before ->
            PDDocument.load(redacted).use { after ->
                for (index in 0 until 4) {
                    val a = before.getPage(index)
                    val b = after.getPage(index)
                    assertEquals("Turn of page ${index + 1}", a.rotation, b.rotation)
                    assertArrayEquals("Media box of page ${index + 1}", a.mediaBox.cosArray.toFloatArray(), b.mediaBox.cosArray.toFloatArray(), 0.01f)
                    assertArrayEquals("Crop box of page ${index + 1}", a.cropBox.cosArray.toFloatArray(), b.cropBox.cosArray.toFloatArray(), 0.01f)
                }
                // A redacted page is one picture, as big as the page shown, at 200 dpi, and nothing else.
                for (index in listOf(0, 1, 3)) {
                    val page = after.getPage(index)
                    val images = imagesOn(page)
                    assertEquals(1, images.size)
                    val shown = page.cropBox.let { if (page.rotation % 180 != 0) it.height to it.width else it.width to it.height }
                    shownSizes[index] = shown
                    assertEquals(Redaction.pixelSize(shown.first, shown.second).first, images[0].image.width)
                    assertNull("No annotations are left on page ${index + 1}", page.cosObject.getDictionaryObject(COSName.ANNOTS))
                    assertNull(page.cosObject.getDictionaryObject(COSName.getPDFName("Thumb")))
                    assertNull(page.cosObject.getDictionaryObject(COSName.PIECE_INFO))
                }
            }
        }
        // Each box is solid black where the preview showed it, on upright, turned and cropped pages:
        // each page drawn exactly, as big as its picture, a pixel of it to a pixel.
        for (index in listOf(0, 1, 3)) {
            val shown = shownSizes.getValue(index)
            val bitmap = renderExactly(redacted, index, shown, Redaction.pixelSize(shown.first, shown.second))
            for (box in boxes.filter { it.page == index }) assertTrue("Box $box on page ${index + 1} is black", allBlack(bitmap, box))
        }
        // What isn't boxed still shows, comments included: the green square on page 1 became part
        // of the picture, and the heading is still there.
        val page1 = render(redacted, 0, 1f)
        val green = page1.getPixel(440, 842 - 130)
        assertTrue("The green square is drawn: ${Integer.toHexString(green)}", Color.green(green) > 120 && Color.red(green) < 60)
        val heading = (72 until 180).flatMap { x -> (842 - 775 until 842 - 755).map { y -> page1.getPixel(x, y) } }
        assertTrue("The heading still shows", heading.any { Color.red(it) < 100 })
    }

    @Test fun pagesWithoutBoxesStayAsTheyWere() {
        val (source, redacted, _) = redactSecrets("secrets_untouched")
        PDDocument.load(source).use { before ->
            PDDocument.load(redacted).use { after ->
                val a = before.getPage(2)
                val b = after.getPage(2)
                assertArrayEquals(a.contents.use { it.readBytes() }, b.contents.use { it.readBytes() })
                assertEquals(
                    PDFTextStripper().apply { startPage = 3; endPage = 3 }.getText(before),
                    PDFTextStripper().apply { startPage = 3; endPage = 3 }.getText(after),
                )
                // Its own image is untouched; the image and form only page 1 drew are emptied, though
                // page 3 still lists them in the resources it shares with page 1.
                val drawn = imagesOn(b).single().image
                assertEquals(41, drawn.width)
                val resources = b.resources
                val sizes = resources.xObjectNames.mapNotNull { (resources.getXObject(it) as? PDImageXObject)?.width }
                assertFalse("Page 1's image is gone", 37 in sizes)
                // Its form field is still there, with its value.
                assertEquals("public value", after.documentCatalog.acroForm.getField("keepme").valueAsString)
                assertNull("Page 1's field is gone", after.documentCatalog.acroForm.getField("name"))
            }
        }
        // And it looks the same.
        val a = pixels(render(source, 2))
        val b = pixels(render(redacted, 2))
        assertArrayEquals(a, b)
    }

    @Test fun metadataBookmarksTagsAttachmentsAndScriptsAreRemoved() {
        val (_, redacted, _) = redactSecrets("secrets_metadata")
        PDDocument.load(redacted).use { doc ->
            val trailer = doc.document.trailer
            assertNull("Document information", trailer.getDictionaryObject(COSName.INFO))
            val catalog = doc.documentCatalog.cosObject
            for (key in listOf(COSName.METADATA, COSName.OUTLINES, COSName.STRUCT_TREE_ROOT, COSName.MARK_INFO, COSName.OPEN_ACTION, COSName.PIECE_INFO)) {
                assertNull("$key", catalog.getDictionaryObject(key))
            }
            val names = catalog.getDictionaryObject(COSName.NAMES) as COSDictionary
            assertEquals(setOf(COSName.DESTS), names.keySet())
            // The named destination to the redacted page goes; those to page 3 stay, under names that say nothing.
            val dests = doc.documentCatalog.names.dests
            assertNull(dests.getValue("SECRETDEST"))
            assertNull(dests.getValue("keep"))
            for (fresh in listOf("d0000001", "d0000002")) {
                assertSame("$fresh leads to page 3", doc.getPage(2).cosObject, (dests.getValue(fresh) as PDPageDestination).page.cosObject)
            }
        }
    }

    /**
     * What a PDF says in words of its layers and page numbers, which no page shows and Find text
     * doesn't read: a layer's name, who made it and whom it is for, the name of each way of showing
     * the layers and the headings in its list, and a page label's prefix. Page 1 is redacted; page
     * 2 stays, drawn on a layer the PDF lists, which starts hidden, and on one it doesn't list. The
     * PDF also has the parts a print job is made of, with the name of whom each is for, an /ID,
     * and a trailer entry of its own.
     */
    @Test fun layerNamesPageLabelPrefixesAndPrintPartsSayNothing() {
        fun name(text: String) = COSName.getPDFName(text)
        fun array(vararg items: COSBase) = COSArray().apply { items.forEach(::add) }
        fun layer(text: String) = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.OCG)
            setString(COSName.NAME, text)
        }
        val file = File(context.cacheDir, "secrets_names-source.pdf")
        val id = COSString("0123456789abcdef")
        PDDocument().use { doc ->
            val first = PDPage(PDRectangle.A4).also(doc::addPage)
            val second = PDPage(PDRectangle.A4).also(doc::addPage)
            val shown = layer("SECRET shown layer")
            val hidden = layer("SECRET hidden layer").apply {
                setItem(name("Intent"), name("Design"))
                setString(name("Vendor"), "SECRET vendor note")
                setItem(name("Usage"), COSDictionary().apply {
                    setItem(name("CreatorInfo"), COSDictionary().apply { setString(name("Creator"), "SECRET maker") })
                    setItem(name("User"), COSDictionary().apply { setString(COSName.NAME, "SECRET reader") })
                    setItem(name("Print"), COSDictionary().apply { setItem(name("PrintState"), COSName.OFF) })
                })
            }
            val unlisted = layer("SECRET unlisted layer")
            doc.documentCatalog.cosObject.setItem(COSName.OCPROPERTIES, COSDictionary().apply {
                setItem(COSName.OCGS, array(shown, hidden))
                setString(name("Note"), "SECRET note on the layers")
                setItem(COSName.D, COSDictionary().apply {
                    setString(COSName.NAME, "SECRET view")
                    setString(name("Creator"), "SECRET app")
                    setItem(name("Order"), array(shown, array(COSString("SECRET heading"), hidden)))
                    setItem(COSName.OFF, array(hidden))
                })
                setItem(name("Configs"), array(COSDictionary().apply {
                    setString(COSName.NAME, "SECRET other view")
                    setItem(COSName.ON, array(hidden))
                }))
            })
            PDPageContentStream(doc, first).use { content ->
                content.beginMarkedContent(COSName.OC, PDOptionalContentGroup(shown))
                write(content, "The agent SECRET met them.", 72f, 700f)
                content.endMarkedContent()
            }
            PDPageContentStream(doc, second).use { content ->
                write(content, "Public page text stays.", 72f, 700f)
                content.beginMarkedContent(COSName.OC, PDOptionalContentGroup(hidden))
                write(content, "A draft on a hidden layer", 72f, 660f)
                content.endMarkedContent()
                content.beginMarkedContent(COSName.OC, PDOptionalContentGroup(unlisted))
                write(content, "On a layer the PDF does not list", 72f, 620f)
                content.endMarkedContent()
            }
            // Page 1 is "SECRET-1"; page 2 is "SECRET app. iv".
            doc.documentCatalog.cosObject.setItem(COSName.PAGE_LABELS, COSDictionary().apply {
                setItem(COSName.KIDS, array(COSDictionary().apply {
                    setItem(COSName.NUMS, array(
                        COSInteger.ZERO,
                        COSDictionary().apply {
                            setItem(COSName.S, COSName.D)
                            setString(COSName.P, "SECRET-")
                        },
                        COSInteger.ONE,
                        COSDictionary().apply {
                            setItem(COSName.S, name("r"))
                            setString(COSName.P, "SECRET app. ")
                            setInt(COSName.ST, 4)
                        },
                    ))
                }))
            })
            val part = COSDictionary().apply {
                setItem(name("DPM"), COSDictionary().apply { setString(name("Recipient"), "SECRET recipient") })
            }
            doc.documentCatalog.cosObject.setItem(name("DPartRoot"), COSDictionary().apply { setItem(name("DParts"), array(array(part))) })
            second.cosObject.setItem(name("DPart"), part)
            doc.document.trailer.setItem(COSName.ID, array(id, id))
            doc.document.trailer.setString(name("Maker"), "SECRET trailer note")
            doc.save(file)
        }
        // The source has them all: the checks below would find them.
        PDDocument.load(file).use { doc ->
            val texts = everything(doc)
            for (kept in listOf("SECRET hidden layer", "SECRET unlisted layer", "SECRET heading", "SECRET other view", "SECRET app. ", "SECRET recipient", "SECRET trailer note")) {
                assertTrue("The source has \"$kept\"", kept in texts)
            }
        }

        val source = import(file)
        val boxes = engine.findText(source, "SECRET").flatten()
        assertEquals("Only the page's own text is found", setOf(0), boxes.map { it.page }.toSet())
        val redacted = save(engine.redact(source, boxes, "secrets_names").file, "secrets_names.pdf")

        PDDocument.load(redacted).use { doc ->
            val leaks = everything(doc).filter { it.contains("SECRET", ignoreCase = true) }
            assertTrue("Still in the file: $leaks", leaks.isEmpty())
            val catalog = doc.documentCatalog.cosObject
            assertNull(catalog.getDictionaryObject(name("DPartRoot")))
            assertNull(doc.getPage(1).cosObject.getDictionaryObject(name("DPart")))

            // The layers still work: the two the PDF lists, the second hidden at first and not printed.
            val layers = catalog.getDictionaryObject(COSName.OCPROPERTIES) as COSDictionary
            assertEquals(setOf(COSName.OCGS, COSName.D, name("Configs")), layers.keySet())
            val listed = layers.getDictionaryObject(COSName.OCGS) as COSArray
            assertEquals(listOf("Layer 1", "Layer 2"), (0 until listed.size()).map { (listed.getObject(it) as COSDictionary).getString(COSName.NAME) })
            val hidden = listed.getObject(1) as COSDictionary
            assertEquals(setOf(COSName.TYPE, COSName.NAME, name("Intent"), name("Usage")), hidden.keySet())
            assertEquals(name("Design"), hidden.getDictionaryObject(name("Intent")))
            val usage = hidden.getDictionaryObject(name("Usage")) as COSDictionary
            assertEquals(setOf(name("Print")), usage.keySet())
            assertEquals(COSName.OFF, (usage.getDictionaryObject(name("Print")) as COSDictionary).getDictionaryObject(name("PrintState")))
            val view = layers.getDictionaryObject(COSName.D) as COSDictionary
            assertEquals(setOf(name("Order"), COSName.OFF), view.keySet())
            assertSame(hidden, (view.getDictionaryObject(COSName.OFF) as COSArray).getObject(0))
            val order = view.getDictionaryObject(name("Order")) as COSArray
            assertSame(listed.getObject(0), order.getObject(0))
            val group = order.getObject(1) as COSArray
            assertEquals("Group 1", (group.getObject(0) as COSString).string)
            assertSame(hidden, group.getObject(1))
            val other = (layers.getDictionaryObject(name("Configs")) as COSArray).getObject(0) as COSDictionary
            assertEquals(setOf(COSName.ON), other.keySet())
            assertSame(hidden, (other.getDictionaryObject(COSName.ON) as COSArray).getObject(0))
            // Page 2 still draws on its layers, the one the PDF doesn't list too, under a new name.
            val properties = doc.getPage(1).resources.cosObject.getDictionaryObject(COSName.PROPERTIES) as COSDictionary
            val drawnOn = properties.keySet().map { properties.getDictionaryObject(it) as COSDictionary }
            assertEquals(2, drawnOn.size)
            assertTrue(drawnOn.any { it === hidden })
            assertEquals(setOf("Layer 2", "Layer 3"), drawnOn.map { it.getString(COSName.NAME) }.toSet())

            // The pages are numbered as they were, without the words before the numbers: 1, then iv.
            val labels = doc.documentCatalog.pageLabels.labelsByPageIndices
            assertArrayEquals(arrayOf("1", "iv"), labels)

            // Only what leads to the PDF is left of the trailer, with a number of its own.
            val trailer = doc.document.trailer
            assertNull(trailer.getDictionaryObject(name("Maker")))
            val newId = trailer.getDictionaryObject(COSName.ID) as COSArray
            assertEquals(2, newId.size())
            for (i in 0 until 2) assertFalse(id.bytes.contentEquals((newId.getObject(i) as COSString).bytes))

            val text = PDFTextStripper().apply {
                startPage = 2
                endPage = 2
            }.getText(doc)
            for (line in listOf("Public page text stays.", "A draft on a hidden layer", "On a layer the PDF does not list")) assertTrue("Page 2 reads \"$text\"", line in text)
        }
        val rawLeaks = rawTexts(redacted).filter { it.contains("SECRET", ignoreCase = true) }
        assertTrue("Still in the file's bytes: ${rawLeaks.map { it.take(200) }}", rawLeaks.isEmpty())
    }

    @Test fun whatStillLedToWhatARedactedPageHeldIsEmptied() {
        fun name(text: String) = COSName.getPDFName(text)
        fun array(vararg items: COSBase) = COSArray().apply { items.forEach(::add) }
        fun dict(vararg entries: Pair<String, COSBase>) = COSDictionary().apply { for ((key, value) in entries) setItem(name(key), value) }
        fun number(value: Int) = COSInteger.get(value.toLong())
        val fit = name("Fit")
        val file = File(context.cacheDir, "secrets_leftovers-source.pdf")
        PDDocument().use { doc ->
            fun stream(bytes: ByteArray, vararg entries: Pair<String, COSBase>) = doc.document.createCOSStream().apply {
                createOutputStream().use { it.write(bytes) }
                for ((key, value) in entries) setItem(name(key), value)
            }
            // One list for every page, the form and the page tree, as LibreOffice writes a PDF with a form control.
            val shared = dict(
                "XObject" to dict("ImS" to image(doc, 40, 40, Color.RED).cosObject, "ImP" to image(doc, 40, 40, Color.BLUE).cosObject),
                "Shading" to dict(
                    "ShS" to stream("SECRET mesh of a drawing".toByteArray(), "ShadingType" to number(4), "ColorSpace" to COSName.DEVICERGB, "BitsPerCoordinate" to number(8), "BitsPerComponent" to number(8), "BitsPerFlag" to number(8), "Decode" to array(number(0), number(1), number(0), number(1), number(0), number(1), number(0), number(1), number(0), number(1))),
                    "ShP" to dict("ShadingType" to number(2), "ColorSpace" to COSName.DEVICERGB, "Coords" to array(number(300), number(0), number(400), number(0)), "Function" to dict("FunctionType" to number(2), "Domain" to array(number(0), number(1)), "C0" to array(number(1), number(1), number(1)), "C1" to array(number(0), number(0), number(1)), "N" to number(1))),
                ),
                "Properties" to dict("MCs" to dict("ActualText" to COSString("SECRET said by marked content")), "MCp" to dict("ActualText" to COSString("public marked content"))),
            )
            val pages = (0 until 3).map { PDPage(PDRectangle.A4).also(doc::addPage).also { page -> page.cosObject.setItem(COSName.RESOURCES, shared) } }
            val catalog = doc.documentCatalog.cosObject
            (catalog.getDictionaryObject(COSName.PAGES) as COSDictionary).setItem(COSName.RESOURCES, shared)
            PDPageContentStream(doc, pages[0]).use { content ->
                write(content, "The agent SECRET met them.", 72f, 700f)
                content.appendRawCommands("q 100 0 0 100 72 500 cm /ImS Do Q\nq 300 300 100 100 re W n /ShS sh Q\n/Span /MCs BDC EMC\n")
            }
            PDPageContentStream(doc, pages[1]).use { content ->
                write(content, "Public page text stays.", 72f, 700f)
                content.appendRawCommands("q 100 0 0 100 72 500 cm /ImP Do Q\nq 300 300 100 100 re W n /ShP sh Q\n/Span /MCp BDC EMC\n")
            }
            PDPageContentStream(doc, pages[2]).use { content -> write(content, "A third page.", 72f, 700f) }

            // Tags, and a link on page 2 that leads to one of them (a structure destination).
            val tags = dict("Type" to name("StructTreeRoot"))
            val tag = dict("Type" to name("StructElem"), "S" to name("P"), "P" to tags, "Pg" to pages[0].cosObject, "ActualText" to COSString("SECRET in a tag"))
            tags.setItem(COSName.K, array(tag))
            catalog.setItem(COSName.STRUCT_TREE_ROOT, tags)
            // Articles: one the catalog lists, one only an action on page 2 opens.
            fun article(title: String): COSDictionary {
                val thread = dict("Type" to name("Thread"), "I" to dict("Title" to COSString(title)))
                val bead = dict("Type" to name("Bead"), "T" to thread, "P" to pages[0].cosObject, "R" to array(number(0), number(0), number(100), number(100)))
                bead.setItem(COSName.N, bead)
                bead.setItem(COSName.V, bead)
                thread.setItem(COSName.F, bead)
                return thread
            }
            catalog.setItem(COSName.THREADS, array(article("SECRET article")))
            val opened = article("SECRET article an action opens")
            // A page another app cut out of the PDF, which a link and a named destination still lead to.
            val cut = dict("Type" to COSName.PAGE, "MediaBox" to array(number(0), number(0), number(595), number(842)), "Contents" to stream("BT /F1 12 Tf 72 700 Td (SECRET on a page cut out) Tj ET".toByteArray()))
            catalog.setItem(COSName.NAMES, dict("Dests" to dict("Names" to array(COSString("Cut SECRET heading"), array(cut, fit), COSString("Third"), array(pages[2].cosObject, fit)))))
            fun link(y: Int, vararg entries: Pair<String, COSBase>) = dict("Type" to COSName.ANNOT, "Subtype" to name("Link"), "Rect" to array(number(72), number(y), number(300), number(y + 20)), *entries)
            val toTag = link(600, "A" to dict("S" to name("GoTo"), "D" to array(pages[2].cosObject, fit), "SD" to array(tag, fit)))
            val toArticle = link(570, "A" to dict("S" to name("Thread"), "D" to opened, "B" to opened.getDictionaryObject(COSName.F)))
            val toCut = link(540, "Dest" to array(cut, fit))
            val toWeb = link(510, "A" to dict("S" to COSName.URI, "URI" to COSString("https://example.org/terms")))
            catalog.setItem(COSName.URI, dict("Base" to COSString("https://intranet.example/SECRET/")))
            catalog.setString(name("SecretNote"), "SECRET entry an app added")
            catalog.setString(COSName.LANG, "en-GB")
            // A field with a place on page 2; one with none on any page; and a signature the form doesn't list.
            val placed = dict("Type" to COSName.ANNOT, "Subtype" to COSName.WIDGET, "FT" to name("Tx"), "T" to COSString("city"), "V" to COSString("Public value"), "DA" to COSString("/Helv 12 Tf 0 g"), "Rect" to array(number(72), number(460), number(300), number(480)))
            val unplaced = dict("FT" to name("Tx"), "T" to COSString("barcode"), "V" to COSString("SECRET worked out from other fields"), "DV" to COSString("SECRET default"), "TU" to COSString("SECRET tooltip"), "DA" to COSString("/Helv 12 Tf 0 g"))
            val signed = dict("Type" to COSName.ANNOT, "Subtype" to COSName.WIDGET, "FT" to COSName.SIG, "T" to COSString("signature"), "V" to dict("Type" to COSName.SIG, "Name" to COSString("SECRET signer")), "Rect" to array(number(72), number(420), number(300), number(440)))
            catalog.setItem(COSName.ACRO_FORM, dict("Fields" to array(placed, unplaced), "DR" to shared, "DA" to COSString("/Helv 12 Tf 0 g")))
            pages[1].cosObject.setItem(COSName.ANNOTS, array(toTag, toArticle, toCut, toWeb, placed, signed))
            doc.save(file)
        }
        // The source has them all: the checks below would find them.
        PDDocument.load(file).use { doc ->
            val texts = everything(doc)
            for (kept in listOf(
                "SECRET mesh of a drawing", "SECRET said by marked content", "SECRET in a tag", "SECRET article", "SECRET article an action opens", "Cut SECRET heading",
                "https://intranet.example/SECRET/", "SECRET entry an app added", "SECRET worked out from other fields", "SECRET tooltip", "SECRET signer",
            )) assertTrue("The source has \"$kept\"", texts.any { kept in it })
            assertTrue("And the page cut out", texts.any { "SECRET on a page cut out" in it })
        }

        val source = import(file)
        val boxes = engine.findText(source, "SECRET").flatten()
        assertEquals("Only the page's own text is found", setOf(0), boxes.map { it.page }.toSet())
        val redacted = save(engine.redact(source, boxes, "secrets_leftovers").file, "secrets_leftovers.pdf")

        PDDocument.load(redacted).use { doc ->
            val leaks = everything(doc).filter { it.contains("SECRET", ignoreCase = true) }
            assertTrue("Still in the file: ${leaks.map { it.take(120) }}", leaks.isEmpty())
            val catalog = doc.documentCatalog.cosObject
            assertNull("The base of web links, which no link needs", catalog.getDictionaryObject(COSName.URI))
            assertEquals("en-GB", catalog.getString(COSName.LANG))
            assertNull("The page tree's own list, which no page takes anything from", (catalog.getDictionaryObject(COSName.PAGES) as COSDictionary).getDictionaryObject(COSName.RESOURCES))

            // Page 2 is as it was: its picture, its shading and its marked content are whole, those of page 1 empty.
            val second = doc.getPage(1)
            val list = second.cosObject.getDictionaryObject(COSName.RESOURCES) as COSDictionary
            fun of(kind: String, key: String) = (list.getDictionaryObject(name(kind)) as COSDictionary).getDictionaryObject(name(key))
            assertEquals("The picture only the redacted page drew is a single pixel", 1, (of("XObject", "ImS") as COSStream).getInt(COSName.WIDTH))
            assertEquals("The picture of the page that stays is whole", 40, (of("XObject", "ImP") as COSStream).getInt(COSName.WIDTH))
            assertEquals("The shading only the redacted page painted with is empty", 0, (of("Shading", "ShS") as COSDictionary).keySet().count { it != COSName.LENGTH && it != COSName.FILTER })
            assertNotNull("The shading of the page that stays is whole", (of("Shading", "ShP") as COSDictionary).getDictionaryObject(name("Function")))
            assertEquals("What marked content of the redacted page said is gone", 0, (of("Properties", "MCs") as COSDictionary).size())
            assertEquals("public marked content", (of("Properties", "MCp") as COSDictionary).getString(name("ActualText")))

            val annotations = second.cosObject.getDictionaryObject(COSName.ANNOTS) as COSArray
            val (toTag, toArticle, toCut, toWeb) = (0 until 4).map { annotations.getObject(it) as COSDictionary }
            val jump = toTag.getDictionaryObject(COSName.A) as COSDictionary
            assertNull("The way to the tag", jump.getDictionaryObject(name("SD")))
            assertSame("The link still jumps to page 3", doc.getPage(2).cosObject, (jump.getDictionaryObject(COSName.D) as COSArray).getObject(0))
            val article = (toArticle.getDictionaryObject(COSName.A) as COSDictionary).getDictionaryObject(COSName.D) as COSDictionary
            assertEquals("The article the action opens is empty", 0, article.size())
            assertEquals("The page cut out is empty", 0, ((toCut.getDictionaryObject(name("Dest")) as COSArray).getObject(0) as COSDictionary).size())
            assertEquals("https://example.org/terms", (toWeb.getDictionaryObject(COSName.A) as COSDictionary).getString(COSName.URI))
            // Of the named destinations, the one to a page of the PDF stays.
            val names = ((catalog.getDictionaryObject(COSName.NAMES) as COSDictionary).getDictionaryObject(COSName.DESTS) as COSDictionary).getDictionaryObject(COSName.NAMES) as COSArray
            assertEquals(listOf("d0000001"), (0 until names.size() step 2).map { (names.getObject(it) as COSString).string })

            // The field on page 2 keeps its value; the one with no place keeps its name and kind only; the signature is unsigned.
            val fields = (catalog.getDictionaryObject(COSName.ACRO_FORM) as COSDictionary).getDictionaryObject(COSName.FIELDS) as COSArray
            assertEquals(2, fields.size())
            assertEquals("Public value", (fields.getObject(0) as COSDictionary).getString(COSName.V))
            assertEquals(setOf(COSName.FT, COSName.T, COSName.DA), (fields.getObject(1) as COSDictionary).keySet())
            assertNull((annotations.getObject(5) as COSDictionary).getDictionaryObject(COSName.V))

            val text = PDFTextStripper().apply {
                startPage = 2
                endPage = 3
            }.getText(doc)
            for (line in listOf("Public page text stays.", "A third page.")) assertTrue("Pages 2 and 3 read \"$text\"", line in text)
        }
        val rawLeaks = rawTexts(redacted).filter { it.contains("SECRET", ignoreCase = true) }
        assertTrue("Still in the file's bytes: ${rawLeaks.map { it.take(200) }}", rawLeaks.isEmpty())
        // Page 2 looks as it did: its picture is still blue, its shading still painted.
        val before = pixels(render(file, 1))
        val after = pixels(render(redacted, 1))
        assertEquals("Page 2 is drawn as before", before.size, after.size)
        assertTrue("Page 2 is drawn as before", before.indices.count { before[it] != after[it] } == 0)
    }

    /**
     * What a page that stays still says of a redacted one, or keeps of it: a link that jumps there
     * by the name of a place (the name can be the heading under the box), in the name tree, in the
     * older list, or with the page given as its number; where on that page a link leads; a field
     * with no place on any page that only a widget of the page that stays leads to (the PDF has no
     * list of its fields); the film a button plays in a comment of the redacted page; and a file
     * kept inside an action. The places that stay get names that say nothing, and the links to
     * them jump by the new names. The page that stays is otherwise as it was.
     */
    @Test fun whatAPageThatStaysSaidOrKeptOfARedactedOneGoes() {
        fun name(text: String) = COSName.getPDFName(text)
        fun array(vararg items: COSBase) = COSArray().apply { items.forEach(::add) }
        fun dict(vararg entries: Pair<String, COSBase>) = COSDictionary().apply { for ((key, value) in entries) setItem(name(key), value) }
        fun number(value: Int) = COSInteger.get(value.toLong())
        val fit = name("Fit")
        val file = File(context.cacheDir, "secrets_named-source.pdf")
        PDDocument().use { doc ->
            fun stream(text: String) = doc.document.createCOSStream().apply { createOutputStream().use { it.write(text.toByteArray()) } }
            val pages = (0 until 3).map { PDPage(PDRectangle.A4).also(doc::addPage) }
            PDPageContentStream(doc, pages[0]).use { content -> write(content, "The agent SECRET met them.", 72f, 700f) }
            PDPageContentStream(doc, pages[1]).use { content -> write(content, "Public page text stays.", 72f, 700f) }
            PDPageContentStream(doc, pages[2]).use { content -> write(content, "A third page.", 72f, 700f) }
            val first = pages[0].cosObject
            val catalog = doc.documentCatalog.cosObject
            // The names, in order; the last has lost what it named, as in a damaged list.
            catalog.setItem(COSName.NAMES, dict("Dests" to dict("Names" to array(
                COSString("Heading SECRET"), array(first, name("XYZ"), number(72), number(700), number(0)),
                COSString("Numbered SECRET"), array(number(0), fit),
                COSString("Third"), array(pages[2].cosObject, fit),
                COSString("Zz SECRET stray"),
            ))))
            catalog.setItem(COSName.DESTS, dict("OldSECRET" to array(first, fit), "OldThird" to dict("D" to array(pages[2].cosObject, fit))))
            fun link(y: Int, vararg entries: Pair<String, COSBase>) = dict("Type" to COSName.ANNOT, "Subtype" to name("Link"), "Rect" to array(number(72), number(y), number(300), number(y + 20)), *entries)
            val byName = link(600, "Dest" to COSString("Heading SECRET"))
            val byOldName = link(570, "A" to dict("S" to name("GoTo"), "D" to name("OldSECRET")))
            val byNumber = link(540, "Dest" to COSString("Numbered SECRET"))
            val toPlace = link(510, "Dest" to array(first, name("XYZ"), number(72), number(650), COSNull.NULL))
            val toThird = link(480, "Dest" to COSString("Third"), "A" to dict("S" to name("GoTo"), "D" to name("OldThird")))
            val elsewhere = link(450, "A" to dict("S" to name("GoToR"), "F" to COSString("other.pdf"), "D" to COSString("Heading SECRET")))
            // A film in a comment of page 1, which a button on page 2 plays; and a file kept inside a jump into it.
            val screen = dict("Type" to COSName.ANNOT, "Subtype" to name("Screen"), "Rect" to array(number(72), number(300), number(300), number(500)), "P" to first)
            first.setItem(COSName.ANNOTS, array(screen))
            val film = dict("Type" to name("Rendition"), "S" to name("MR"), "N" to COSString("clip"), "C" to dict(
                "Type" to name("MediaClip"), "S" to name("MCD"), "CT" to COSString("video/mp4"),
                "D" to dict("Type" to name("Filespec"), "F" to COSString("clip.mp4"), "EF" to dict("F" to stream("SECRET film"))),
            ))
            val plays = link(420, "A" to dict("S" to name("Rendition"), "AN" to screen, "R" to film, "OP" to number(0)))
            val opens = link(390, "A" to dict("S" to name("GoToE"), "D" to array(number(0), fit), "F" to dict("Type" to name("Filespec"), "F" to COSString("inside.pdf"), "EF" to dict("F" to stream("SECRET file kept inside")))))
            // A form with no list of its fields: one shown on page 2, and one beside it with no place on any page.
            val form = dict("T" to COSString("form1"))
            val shown = dict("Type" to COSName.ANNOT, "Subtype" to COSName.WIDGET, "FT" to name("Tx"), "T" to COSString("city"), "V" to COSString("Public value"), "Parent" to form, "Rect" to array(number(72), number(350), number(300), number(370)))
            val unseen = dict("FT" to name("Tx"), "T" to COSString("number"), "V" to COSString("SECRET number"), "TU" to COSString("SECRET tooltip"), "Parent" to form)
            form.setItem(COSName.KIDS, array(shown, unseen))
            pages[1].cosObject.setItem(COSName.ANNOTS, array(byName, byOldName, byNumber, toPlace, toThird, elsewhere, plays, opens, shown))
            doc.save(file)
        }
        PDDocument.load(file).use { doc ->
            val texts = everything(doc)
            for (kept in listOf("Heading SECRET", "Numbered SECRET", "Zz SECRET stray", "OldSECRET", "SECRET film", "SECRET file kept inside", "SECRET number", "SECRET tooltip")) {
                assertTrue("The source has \"$kept\"", texts.any { kept in it })
            }
        }

        val source = import(file)
        // Find text finds the names the links of page 2 jump by, and boxes that page for them.
        assertEquals(setOf(0, 1), engine.findText(source, "SECRET").map { it.first().page }.toSet())
        // A box drawn by hand on page 1 only: page 2 stays.
        val redacted = save(engine.redact(source, listOf(RedactBox(0, 0.05f, 0.1f, 0.95f, 0.3f)), "secrets_named").file, "secrets_named.pdf")

        PDDocument.load(redacted).use { doc ->
            val first = doc.getPage(0).cosObject
            val catalog = doc.documentCatalog.cosObject
            val annotations = doc.getPage(1).cosObject.getDictionaryObject(COSName.ANNOTS) as COSArray
            assertEquals(9, annotations.size())
            val links = (0 until 9).map { annotations.getObject(it) as COSDictionary }
            fun whole(destination: COSBase?, what: String) {
                val parts = destination as COSArray
                assertSame("$what still jumps to page 1", first, parts.getObject(0))
                assertEquals("$what leads to the page, not to a place on it", name("XYZ"), parts.getObject(1))
                assertTrue("$what leads to the page, not to a place on it", (2 until parts.size()).all { parts.getObject(it) == null })
            }
            whole(links[0].getDictionaryObject(COSName.DEST), "The link by a name")
            whole((links[1].getDictionaryObject(COSName.A) as COSDictionary).getDictionaryObject(COSName.D), "The jump by an older name")
            whole(links[2].getDictionaryObject(COSName.DEST), "The link by a name whose page is a number")
            whole(links[3].getDictionaryObject(COSName.DEST), "The link to a place")
            // What stays is named after nothing: one name in the tree, one in the older list, and the link jumps by both.
            val names = ((catalog.getDictionaryObject(COSName.NAMES) as COSDictionary).getDictionaryObject(COSName.DESTS) as COSDictionary).getDictionaryObject(COSName.NAMES) as COSArray
            assertEquals(2, names.size())
            assertEquals("d0000001", (names.getObject(0) as COSString).string)
            assertSame(doc.getPage(2).cosObject, (names.getObject(1) as COSArray).getObject(0))
            assertEquals("d0000001", links[4].getString(COSName.DEST))
            assertEquals(setOf(name("d0000002")), (catalog.getDictionaryObject(COSName.DESTS) as COSDictionary).keySet())
            assertEquals(name("d0000002"), (links[4].getDictionaryObject(COSName.A) as COSDictionary).getDictionaryObject(COSName.D))
            assertEquals("A jump into another PDF names a place there", "Heading SECRET", (links[5].getDictionaryObject(COSName.A) as COSDictionary).getString(COSName.D))
            val plays = links[6].getDictionaryObject(COSName.A) as COSDictionary
            assertNull("The film of a comment that went", plays.getDictionaryObject(COSName.R))
            val inside = (links[7].getDictionaryObject(COSName.A) as COSDictionary).getDictionaryObject(COSName.F) as COSDictionary
            assertNull("The file kept inside the action", inside.getDictionaryObject(COSName.EF))
            assertEquals("inside.pdf", inside.getString(COSName.F))


            // The field page 2 shows is whole; the one beside it keeps its name and its kind.
            val shown = links[8]
            assertEquals("Public value", shown.getString(COSName.V))
            val kids = (shown.getDictionaryObject(COSName.PARENT) as COSDictionary).getDictionaryObject(COSName.KIDS) as COSArray
            assertEquals(2, kids.size())
            assertEquals(setOf(COSName.FT, COSName.T, COSName.PARENT), (kids.getObject(1) as COSDictionary).keySet())

            // Only the name of the place in the other PDF is left, which this one says nothing of.
            val leaks = everything(doc).filter { it.contains("SECRET", ignoreCase = true) && it != "Heading SECRET" }
            assertTrue("Still in the file: ${leaks.map { it.take(120) }}", leaks.isEmpty())
            assertTrue("The old names of the places that stay", everything(doc).none { "Third" in it })
            val text = PDFTextStripper().apply {
                startPage = 2
                endPage = 3
            }.getText(doc)
            for (line in listOf("Public page text stays.", "A third page.")) assertTrue("Pages 2 and 3 read \"$text\"", line in text)
        }
        val before = pixels(render(file, 1))
        val after = pixels(render(redacted, 1))
        assertEquals("Page 2 is drawn as before", before.size, after.size)
        assertTrue("Page 2 is drawn as before", before.indices.count { before[it] != after[it] } == 0)
    }

    /**
     * Find text looks beyond the text of a page that has the word: such a page gets one more box,
     * the smallest, when a comment's author, a link's script or a field there holds it too, so
     * that taking the boxes off its text (the word inside another, "Lee" in "sleeve") doesn't leave
     * the page as it was with nothing to show for it. A field whose value has the word and whose
     * look doesn't spell it (a barcode, a look that was never drawn again) is boxed whole; one
     * whose look does spell it gets the box of its text only.
     */
    @Test fun findTextBoxesWhatAPageHoldsBesidesItsText() {
        fun name(text: String) = COSName.getPDFName(text)
        fun array(vararg items: COSBase) = COSArray().apply { items.forEach(::add) }
        fun dict(vararg entries: Pair<String, COSBase>) = COSDictionary().apply { for ((key, value) in entries) setItem(name(key), value) }
        fun number(value: Int) = COSInteger.get(value.toLong())
        val file = File(context.cacheDir, "besides.pdf")
        PDDocument().use { doc ->
            val pages = (0 until 3).map { PDPage(PDRectangle.A4).also(doc::addPage) }
            PDPageContentStream(doc, pages[0]).use { content -> write(content, "A mark on the sleeve.", 72f, 700f) }
            pages[0].annotations.add(PDAnnotationText().apply {
                rectangle = PDRectangle(500f, 700f, 20f, 20f)
                contents = "Check this"
                titlePopup = "Lee Wong"
            })
            val script = dict("Type" to COSName.ANNOT, "Subtype" to name("Link"), "Rect" to array(number(72), number(600), number(300), number(620)),
                "A" to dict("S" to name("JavaScript"), "JS" to COSString("this.mailDoc({cTo: \"lee.wong@example.org\"});")))
            (pages[0].cosObject.getDictionaryObject(COSName.ANNOTS) as COSArray).add(script)

            val helvetica = PDType1Font.HELVETICA.cosObject
            val resources = dict("Font" to dict("Helv" to helvetica))
            fun look(content: String) = doc.document.createCOSStream().apply {
                createOutputStream().use { it.write(content.toByteArray()) }
                setItem(COSName.TYPE, COSName.XOBJECT)
                setItem(COSName.SUBTYPE, COSName.FORM)
                setItem(COSName.BBOX, array(number(0), number(0), number(228), number(20)))
                setItem(COSName.RESOURCES, resources)
            }
            fun field(title: String, value: String, content: String) = dict(
                "Type" to COSName.ANNOT, "Subtype" to COSName.WIDGET, "FT" to name("Tx"), "T" to COSString(title), "V" to COSString(value), "DA" to COSString("/Helv 12 Tf 0 g"),
                "F" to number(4), "Rect" to array(number(72), number(460), number(300), number(480)), "AP" to dict("N" to look(content)),
            )
            // Its look is bars, as a barcode's is: the value isn't on the page as text.
            val bars = field("code", "Lee Wong 1975", "0 g 2 2 6 16 re 12 2 3 16 re 20 2 8 16 re f")
            val spelt = field("name", "Lee Chang", "BT /Helv 12 Tf 2 5 Td (Lee Chang) Tj ET")
            pages[1].cosObject.setItem(COSName.ANNOTS, array(bars))
            pages[2].cosObject.setItem(COSName.ANNOTS, array(spelt))
            doc.documentCatalog.cosObject.setItem(COSName.ACRO_FORM, dict("Fields" to array(bars, spelt), "DA" to COSString("/Helv 12 Tf 0 g"), "DR" to resources))
            doc.save(file)
        }
        val source = import(file)
        val found = engine.findText(source, "Lee")
        assertEquals("The word in the text, one box more for page 1, the barcode, and the name as text: $found", listOf(0, 0, 1, 2), found.map { it.first().page })
        val more = found[1].single()
        assertEquals(Redaction.MIN_SIZE, more.width, 1e-6f)
        assertEquals(Redaction.MIN_SIZE, more.height, 1e-6f)
        val whole = found[2].single()
        assertEquals("The field is boxed whole", 228f / 595f, whole.width, 0.01f)
        assertEquals("The field is boxed whole", 20f / 842f, whole.height, 0.005f)
        assertTrue("The name is boxed as text, inside its field: ${found[3]}", found[3].single().width < 100f / 595f)

        // The box over "sleeve" is taken off: page 1 is redacted all the same.
        val redacted = save(engine.redact(source, found.drop(1).flatten(), "besides_redacted").file, "besides_redacted.pdf")
        PDDocument.load(redacted).use { doc ->
            val leaks = everything(doc).filter { "Lee Wong" in it || "lee.wong" in it || "Lee Chang" in it }
            assertTrue("Still in the file: ${leaks.map { it.take(120) }}", leaks.isEmpty())
        }
    }

    /**
     * Pages cut from one scanned spread, as some tools split them: each draws the whole scan (red
     * on the left, blue on the right) and its crop shows one half. Pages 1 and 2 share one content
     * stream, which also writes SECRET on the left; pages 3 and 4 each have their own. Boxing all
     * of pages 1 and 3 makes 2 and 4 pictures too, so neither the red half nor the word stays in
     * the file. Page 5 draws a logo page 1 also drew, where it shows: it stays as it was.
     */
    @Test fun pagesKeepingWhatABoxHidesOutOfSightBecomePicturesToo() {
        val file = File(context.cacheDir, "spread.pdf")
        PDDocument().use { doc ->
            val scan = LosslessFactory.createFromImage(doc, createBitmap(2, 1).apply {
                setPixel(0, 0, Color.RED)
                setPixel(1, 0, Color.BLUE)
            })
            val resources = PDResources().apply {
                put(COSName.getPDFName("F1"), PDType1Font.HELVETICA)
                put(COSName.getPDFName("Scan"), scan)
                put(COSName.getPDFName("Logo"), image(doc, 4, 4, Color.GREEN))
            }
            fun page(left: Float, content: PDStream) = PDPage(PDRectangle(left, 0f, 200f, 200f)).also {
                it.resources = resources
                it.setContents(content)
                doc.addPage(it)
            }
            fun stream(text: String) = PDStream(doc, text.byteInputStream())
            val scanned = "q 400 0 0 200 0 0 cm /Scan Do Q"
            val logo = "q 20 0 0 20 150 150 cm /Logo Do Q"
            val shared = stream("$scanned $logo BT /F1 14 Tf 20 100 Td (SECRET) Tj ET")
            page(0f, shared)
            page(200f, shared)
            page(0f, stream(scanned))
            page(200f, stream(scanned))
            page(0f, stream(logo))
            doc.save(file)
        }
        val source = import(file)
        val boxes = listOf(RedactBox(0, 0f, 0f, 1f, 1f), RedactBox(2, 0f, 0f, 1f, 1f))
        val redacted = save(engine.redact(source, boxes, "spread_redacted").file, "spread_redacted.pdf")
        PDDocument.load(redacted).use { doc ->
            assertTrue("The word is gone", everything(doc).none { it.contains("SECRET") })
            // No image left in the file, the pages' pictures included, has any of the red half.
            assertFalse("An image keeps the red half", anImageIsRed(doc))
            // Pages 2 and 4 are pictures of their blue half; page 5 keeps its own content.
            for (index in listOf(1, 3)) assertEquals(1, imagesOn(doc.getPage(index)).size)
            assertEquals("q 20 0 0 20 150 150 cm /Logo Do Q", doc.getPage(4).contents.use { String(it.readBytes()) })
        }
        for (index in listOf(1, 3)) {
            val center = render(redacted, index).getPixel(100, 100)
            assertTrue("Page ${index + 1} still shows blue: ${Integer.toHexString(center)}", Color.blue(center) > 200 && Color.red(center) < 60)
        }
    }

    /** Whether any image in [doc], wherever it is kept, has a pixel of red. */
    private fun anImageIsRed(doc: PDDocument): Boolean {
        val seen = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        val pending = ArrayDeque<COSBase>().apply { add(doc.document.trailer) }
        while (pending.isNotEmpty()) {
            val item = pending.removeLast().let { if (it is COSObject) it.`object` else it } ?: continue
            if (!seen.add(item)) continue
            if (item is COSStream && item.getCOSName(COSName.SUBTYPE) == COSName.IMAGE) {
                if (pixels(PDImageXObject(PDStream(item), null).image).any(::red)) return true
            }
            if (item is COSDictionary) item.entrySet().forEach { pending += it.value } else if (item is COSArray) item.forEach { pending += it }
        }
        return false
    }

    /**
     * A photo all under a box on page 1 that a hidden stamp on page 2 also draws, in its appearance:
     * it would stay in the file for the stamp, out of sight, so page 2 becomes a picture too and
     * the photo goes.
     */
    @Test fun anImageUnderABoxDoesNotStayForAHiddenStamp() {
        val file = File(context.cacheDir, "stamped.pdf")
        PDDocument().use { doc ->
            val photo = image(doc, 4, 4, Color.RED)
            fun withPhoto() = PDResources().apply { put(COSName.getPDFName("Photo"), photo) }
            doc.addPage(PDPage(PDRectangle(200f, 200f)).apply {
                resources = withPhoto()
                setContents(PDStream(doc, "q 200 0 0 200 0 0 cm /Photo Do Q".byteInputStream()))
            })
            val look = PDAppearanceStream(doc).apply {
                bBox = PDRectangle(50f, 50f)
                resources = withPhoto()
                cosObject.createOutputStream().use { it.write("q 50 0 0 50 0 0 cm /Photo Do Q".toByteArray()) }
            }
            doc.addPage(PDPage(PDRectangle(200f, 200f)).apply {
                resources = PDResources()
                annotations = listOf(PDAnnotationRubberStamp().apply {
                    rectangle = PDRectangle(20f, 20f, 50f, 50f)
                    isHidden = true
                    appearance = PDAppearanceDictionary().apply { setNormalAppearance(look) }
                })
            })
            doc.save(file)
        }
        val redacted = save(engine.redact(import(file), listOf(RedactBox(0, 0f, 0f, 1f, 1f)), "stamped_redacted").file, "stamped_redacted.pdf")
        PDDocument.load(redacted).use { doc -> assertFalse("The photo stays in the file", anImageIsRed(doc)) }
    }

    /**
     * Two pages share the resources of their page tree. Only the redacted page paints with a pattern
     * and sets a soft mask, both of which write the word SECRET: they go, though the page that stays
     * lists them too.
     */
    @Test fun sharedPatternsAndSoftMasksOfARedactedPageGo() {
        val file = File(context.cacheDir, "shared_patterns.pdf")
        PDDocument().use { doc ->
            val fonts = COSDictionary().apply { setItem(COSName.getPDFName("F1"), PDType1Font.HELVETICA) }
            fun stream(content: String, vararg entries: Pair<COSName, COSBase>) = doc.document.createCOSStream().apply {
                for ((key, value) in entries) setItem(key, value)
                setItem(COSName.RESOURCES, COSDictionary().apply { setItem(COSName.FONT, fonts) })
                createOutputStream().use { it.write(content.toByteArray()) }
            }
            val pattern = stream(
                "BT /F1 12 Tf 2 10 Td (SECRET) Tj ET",
                COSName.TYPE to COSName.PATTERN, COSName.PATTERN_TYPE to COSInteger.ONE, COSName.PAINT_TYPE to COSInteger.ONE,
                COSName.TILING_TYPE to COSInteger.ONE, COSName.BBOX to PDRectangle(120f, 30f).cosArray,
                COSName.X_STEP to COSInteger.get(120), COSName.Y_STEP to COSInteger.get(30),
            )
            val mask = stream(
                "BT /F1 30 Tf 60 300 Td (SECRET) Tj ET",
                COSName.TYPE to COSName.XOBJECT, COSName.SUBTYPE to COSName.FORM, COSName.BBOX to PDRectangle.A4.cosArray,
                COSName.GROUP to COSDictionary().apply { setItem(COSName.S, COSName.TRANSPARENCY) },
            )
            val state = COSDictionary().apply {
                setItem(COSName.SMASK, COSDictionary().apply {
                    setItem(COSName.S, COSName.LUMINOSITY)
                    setItem(COSName.G, mask)
                })
            }
            doc.pages.cosObject.setItem(COSName.RESOURCES, COSDictionary().apply {
                setItem(COSName.FONT, fonts)
                setItem(COSName.PATTERN, COSDictionary().apply { setItem(COSName.getPDFName("P1"), pattern) })
                setItem(COSName.EXT_G_STATE, COSDictionary().apply { setItem(COSName.getPDFName("G1"), state) })
            })
            for (content in listOf("q /Pattern cs /P1 scn 50 600 360 120 re f Q q /G1 gs 0 g 50 200 400 200 re f Q", "BT /F1 14 Tf 50 700 Td (Public) Tj ET")) {
                doc.addPage(PDPage(PDRectangle.A4).apply { setContents(PDStream(doc, content.byteInputStream())) })
            }
            doc.save(file)
        }
        PDDocument.load(file).use { doc -> assertEquals(2, everything(doc).count { it.contains("SECRET") }) }
        val redacted = save(engine.redact(import(file), listOf(RedactBox(0, 0.05f, 0.05f, 0.95f, 0.95f)), "shared_patterns_redacted").file, "shared_patterns_redacted.pdf")
        PDDocument.load(redacted).use { doc ->
            assertTrue("Still in the file", everything(doc).none { it.contains("SECRET") })
            assertTrue(PDFTextStripper().getText(doc).contains("Public"))
        }
    }

    /**
     * A page tree that lists one page object twice (/Kids [P P]): two pages on the screen, one in
     * the file. One word is boxed on the first, the other on the second: neither is left on either.
     * A box on one of the two alone hides its word on both, the other word on neither.
     */
    @Test fun aPageListedTwiceGetsTheBoxesDrawnOnEither() {
        val file = File(context.cacheDir, "twice.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            PDPageContentStream(doc, page).use { content ->
                write(content, "SECRET", 72f, 700f, 24f)
                write(content, "SECRET", 72f, 300f, 24f)
            }
            doc.pages.cosObject.getCOSArray(COSName.KIDS).add(page.cosObject)
            doc.pages.cosObject.setInt(COSName.COUNT, 2)
            doc.save(file)
        }
        val source = import(file)
        assertEquals(2, source.pageCount)
        // Over each word, 24 points tall from its baseline (y up in the PDF, y down here).
        fun over(page: Int, baseline: Float) = Redaction.between(page, 60f / 595f, 1 - (baseline + 30f) / 842f, 210f / 595f, 1 - (baseline - 10f) / 842f)
        val redacted = save(engine.redact(source, listOf(over(0, 700f), over(1, 300f)), "twice_redacted").file, "twice_redacted.pdf")
        PDDocument.load(redacted).use { doc -> assertEquals(2, doc.numberOfPages) }
        for (index in 0 until 2) {
            assertTrue("Page ${index + 1} shows the words to begin with", pixels(render(file, index, 2f)).any(::red))
            assertEquals("Red pixels left on page ${index + 1}", 0, pixels(render(redacted, index, 2f)).count(::red))
        }
        val one = save(engine.redact(source, listOf(over(1, 300f)), "twice_one_redacted").file, "twice_one_redacted.pdf")
        for (index in 0 until 2) {
            val picture = render(one, index)
            fun redNear(baseline: Int) = (72 until 200).any { x -> (842 - baseline - 20 until 842 - baseline).any { y -> red(picture.getPixel(x, y)) } }
            assertTrue("Page ${index + 1}: the upper word shows", redNear(700))
            assertFalse("Page ${index + 1}: the lower word is hidden", redNear(300))
        }
    }

    /** With every page saved as a picture, a page without boxes keeps its look and none of its text. */
    @Test fun everyPageBecomesAPictureWhenAsked() {
        val file = File(context.cacheDir, "every.pdf")
        PDDocument().use { doc ->
            for (text in listOf("Top SECRET", "Open SECRET")) {
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                PDPageContentStream(doc, page).use { content -> write(content, text, 72f, 700f, 24f) }
            }
            doc.save(file)
        }
        val source = import(file)
        val box = Redaction.between(0, 60f / 595f, 1 - 730f / 842f, 400f / 595f, 1 - 690f / 842f)
        val redacted = save(engine.redact(source, listOf(box), "every_redacted", everyPage = true).file, "every_redacted.pdf")
        assertEquals("No page has text left", listOf(0, 0), glyphsByPage(redacted).map { it.size })
        PDDocument.load(redacted).use { doc ->
            for (page in doc.pages) assertFalse("A picture has no font", page.resources.fontNames.iterator().hasNext())
        }
        assertEquals("Red pixels left on the page with the box", 0, pixels(render(redacted, 0, 2f)).count(::red))
        assertTrue("The page without boxes still shows its word", pixels(render(redacted, 1, 2f)).any(::red))
        // Without it, that page keeps its text.
        val usual = save(engine.redact(source, listOf(box), "every_usual").file, "every_usual.pdf")
        assertTrue(glyphsByPage(usual)[1].isNotEmpty())
    }

    /**
     * With every page a picture, no font keeps the letters of the pages where the form still lists
     * it: a field no page shows keeps the form, and with it the form's default resources (/DR),
     * which LibreOffice fills with every font of the PDF. LibreOffice's letter: 山田太郎 様, then 太郎.
     */
    @Test fun everyPageAsAPictureLeavesNoLettersInTheFormsFonts() {
        val file = File(context.cacheDir, "letter-form.pdf")
        InstrumentationRegistry.getInstrumentation().context.assets.open("libreoffice-letter.pdf").use { input ->
            PDDocument.load(input).use { doc ->
                val fonts = doc.getPage(0).resources.cosObject.getDictionaryObject(COSName.FONT)
                val field = COSDictionary().apply {
                    setItem(COSName.FT, COSName.getPDFName("Tx"))
                    setString(COSName.T, "Total")
                }
                doc.documentCatalog.cosObject.setItem(
                    COSName.ACRO_FORM,
                    COSDictionary().apply {
                        setItem(COSName.FIELDS, COSArray().apply { add(field) })
                        setItem(COSName.DR, COSDictionary().apply { setItem(COSName.FONT, fonts) })
                    },
                )
                doc.save(file)
            }
        }
        // 山, 田, 様 and 太 in the font's map, as UTF-16 in hex.
        val letters = listOf("<5C71>", "<7530>", "<69D8>", "<592A>")
        assertTrue("The map spells the letters to begin with", letters.all { letter -> rawTexts(file).any { it.contains(letter, ignoreCase = true) } })
        val box = Redaction.between(0, 0.1f, 0.1f, 0.2f, 0.15f)
        val redacted = save(engine.redact(import(file), listOf(box), "letter_form_redacted", everyPage = true).file, "letter_form_redacted.pdf")
        PDDocument.load(redacted).use { doc -> assertNotNull("The form stays for its field", doc.documentCatalog.cosObject.getDictionaryObject(COSName.ACRO_FORM)) }
        val left = letters.filter { letter -> rawTexts(redacted).any { it.contains(letter, ignoreCase = true) } }
        assertTrue("Still in a font's map: $left", left.isEmpty())
    }

    /**
     * Scans can share a table of letter shapes (/JBIG2Globals), which holds those of every page that
     * uses it. A page without boxes whose scan uses the table of a page with boxes becomes a
     * picture too, so the table goes, also where its scan has a copy of the table of its own (as
     * parts of a split PDF merged again have); a page with no such scan stays as it is.
     */
    @Test fun pagesWhoseScansShareATableOfShapesBecomePicturesToo() {
        val file = File(context.cacheDir, "shapes.pdf")
        PDDocument().use { doc ->
            fun tableOf(shapes: String) = doc.document.createCOSStream().apply { createOutputStream().use { it.write(shapes.toByteArray()) } }
            val shared = tableOf("SHAPES OF EVERY PAGE")
            // The scans are listed and not drawn: nothing has to read them, and they stay in the file all the same.
            fun scan(table: COSStream) = doc.document.createCOSStream().apply {
                createRawOutputStream().use { it.write(ByteArray(8)) }
                setItem(COSName.TYPE, COSName.XOBJECT)
                setItem(COSName.SUBTYPE, COSName.IMAGE)
                setInt(COSName.WIDTH, 8)
                setInt(COSName.HEIGHT, 8)
                setInt(COSName.BITS_PER_COMPONENT, 1)
                setItem(COSName.COLORSPACE, COSName.DEVICEGRAY)
                setItem(COSName.FILTER, COSName.JBIG2_DECODE)
                setItem(COSName.DECODE_PARMS, COSDictionary().apply { setItem(COSName.JBIG2_GLOBALS, table) })
            }
            // The page with the box, one sharing its table, one without a scan, one with a copy of the
            // table, and one with a table of another scan.
            val tables = listOf(shared, shared, null, tableOf("SHAPES OF EVERY PAGE"), tableOf("SHAPES OF ANOTHER SCAN"))
            for ((index, text) in listOf("Top SECRET", "Second page", "Third page", "Fourth page", "Fifth page").withIndex()) {
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                PDPageContentStream(doc, page).use { content -> write(content, text, 72f, 700f, 24f) }
                val table = tables[index] ?: continue
                val list = COSDictionary().also { page.resources.cosObject.setItem(COSName.XOBJECT, it) }
                list.setItem(COSName.getPDFName("Scan"), scan(table))
            }
            doc.save(file)
        }
        val source = import(file)
        val box = Redaction.between(0, 60f / 595f, 1 - 730f / 842f, 400f / 595f, 1 - 690f / 842f)
        val redacted = save(engine.redact(source, listOf(box), "shapes_redacted").file, "shapes_redacted.pdf")
        val glyphs = glyphsByPage(redacted).map { it.size }
        assertEquals("The page sharing the table is a picture", 0, glyphs[1])
        assertTrue("The page without a scan keeps its text", glyphs[2] > 0)
        assertEquals("The page with a copy of the table is a picture", 0, glyphs[3])
        assertTrue("The page with a table of its own keeps its text", glyphs[4] > 0)
        PDDocument.load(redacted).use { doc ->
            val tables = doc.document.objects.mapNotNull { it.`object` as? COSStream }.mapNotNull { stream ->
                val table = (stream.getDictionaryObject(COSName.DECODE_PARMS) as? COSDictionary)?.getDictionaryObject(COSName.JBIG2_GLOBALS) as? COSStream
                table?.createInputStream()?.use { String(it.readBytes()) }
            }
            assertEquals("Only the scan with a table of its own is left", listOf("SHAPES OF ANOTHER SCAN"), tables)
        }
    }

    /** A name found only in a comment's text gets a box on that comment's page, so the comment goes. */
    @Test fun findTextFindsWhatCommentsSay() {
        val file = File(context.cacheDir, "commented.pdf")
        PDDocument().use { doc ->
            val first = PDPage(PDRectangle.A4).also(doc::addPage)
            PDPageContentStream(doc, first).use { content -> write(content, "Meeting with John Smith", 72f, 700f) }
            val second = PDPage(PDRectangle.A4).also(doc::addPage)
            second.annotations.add(PDAnnotationText().apply {
                rectangle = PDRectangle(500f, 700f, 20f, 20f)
                contents = "Call John\nSmith about it"
            })
            // A highlight by John Smith: its page goes too, but what it marks isn't blacked out.
            val third = PDPage(PDRectangle.A4).also(doc::addPage)
            third.annotations.add(PDAnnotationTextMarkup(PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT).apply {
                rectangle = PDRectangle(72f, 400f, 400f, 200f)
                titlePopup = "John Smith"
            })
            doc.save(file)
        }
        val source = import(file)
        val found = engine.findText(source, "john smith")
        assertEquals(listOf(0, 1, 2), found.map { it.single().page })
        val mark = found.last().single()
        assertEquals(Redaction.MIN_SIZE, mark.width, 1e-6f)
        assertEquals(Redaction.MIN_SIZE, mark.height, 1e-6f)
        val redacted = save(engine.redact(source, found.flatten(), "commented_redacted").file, "commented_redacted.pdf")
        PDDocument.load(redacted).use { doc -> assertTrue(everything(doc).none { it.contains("Smith") }) }
    }

    /**
     * Hebrew, drawn from left to right as PDF makers draw it (a word's last letter first, and the
     * second word left of the first), is found as it is typed, a phrase of two words too, with
     * one box over both words.
     */
    @Test fun findTextFindsRightToLeftText() {
        val font = File("/system/fonts").listFiles().orEmpty().filter { "Hebrew" in it.name && it.name.endsWith(".ttf") }.minByOrNull { it.name }
        assumeTrue("A Hebrew font on the phone", font != null)
        val file = File(context.cacheDir, "hebrew.pdf")
        var end = 0f
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            val hebrew = PDType0Font.load(doc, font!!)
            PDPageContentStream(doc, page).use { content ->
                var x = 72f
                for (word in listOf("עולם", "שלום")) {
                    content.beginText()
                    content.setFont(hebrew, 20f)
                    content.newLineAtOffset(x, 700f)
                    content.showText(word.reversed())
                    content.endText()
                    end = x + hebrew.getStringWidth(word.reversed()) / 1000f * 20f
                    x = end + 12f
                }
            }
            doc.save(file)
        }
        val box = engine.findText(import(file), "שלום עולם").single().single()
        assertEquals(0, box.page)
        assertTrue("From the left word: $box", box.left * 595f < 73f)
        assertTrue("To the right one: $box", box.right * 595f > end - 1f)
    }

    /**
     * LibreOffice embeds an OpenType font as Type 1 with the font's own matrix (Inter has 2048
     * units to the em), while its descriptor's /FontBBox, /Ascent and /Descent are in thousandths of
     * an em as ever. The asset is LibreOffice Writer's PDF of one line in Inter, 18 pt, the name in
     * red: "Signed by Élodie Kjeldgaard today." The box Find text gives covers the name, accent,
     * capitals and descenders included, and is still a line's box.
     */
    @Test fun theBoxOfAMatchCoversTheLettersOfAFontWithAMatrixOfItsOwn() {
        val file = File(context.cacheDir, "inter-type1.pdf").also { target ->
            InstrumentationRegistry.getInstrumentation().context.assets.open("inter-type1.pdf").use { input -> target.outputStream().use(input::copyTo) }
        }
        val source = import(file)
        val found = engine.findText(source, "Élodie Kjeldgaard")
        val box = found.single().single()
        val height = box.height * 841.89f
        assertTrue("The name is red to begin with", pixels(render(file, 0, 3f)).count(::red) > 1000)
        val redacted = save(engine.redact(source, found.flatten(), "inter_redacted").file, "inter_redacted.pdf")
        assertEquals("Red pixels of the name still show", 0, pixels(render(redacted, 0, 3f)).count(::red))
        assertTrue("The box is a line tall: $height", height > 18f && height < 36f)
    }

    /**
     * LibreOffice's letter: page 1 says 山田太郎 様, page 2 太郎, in one font whose /ToUnicode map
     * lists each letter once. Page 1 redacted, the font no longer spells 山, 田 or 様 anywhere in the
     * file, and page 2 looks and copies out as before.
     */
    @Test fun aFontNoLongerSpellsWhatOnlyARedactedPageShowed() {
        val file = File(context.cacheDir, "libreoffice-letter.pdf").also { target ->
            InstrumentationRegistry.getInstrumentation().context.assets.open("libreoffice-letter.pdf").use { input -> target.outputStream().use(input::copyTo) }
        }
        // 山, 田 and 様 in the map, as UTF-16 in hex.
        val gone = listOf("<5C71>", "<7530>", "<69D8>")
        assertTrue("The map spells the name to begin with", gone.all { letter -> rawTexts(file).any { it.contains(letter, ignoreCase = true) } })
        val box = Redaction.between(0, 0.1f, 0.1f, 0.2f, 0.15f)
        val redacted = save(engine.redact(import(file), listOf(box), "letter_redacted").file, "letter_redacted.pdf")
        val left = gone.filter { letter -> rawTexts(redacted).any { it.contains(letter, ignoreCase = true) } }
        assertTrue("Still in the font's map: $left", left.isEmpty())
        assertTrue("太 is still in it", rawTexts(redacted).any { it.contains("<592A>", ignoreCase = true) })
        assertArrayEquals("Page 2 looks as before", pixels(render(file, 1, 2f)), pixels(render(redacted, 1, 2f)))
        val text = { pdf: File -> PDDocument.load(pdf).use { doc -> PDFTextStripper().apply { startPage = 2; endPage = 2 }.getText(doc) } }
        assertEquals("Page 2 copies out as before", text(file), text(redacted))
    }

    /**
     * What the file holds but no page shows: where a link leads (a name in it too, though only as
     * escapes), the value of a hidden form field, the choices of a hidden list, and a field on no
     * page at all. Find text finds them, without blacking out what is under them, and they are gone
     * from the redacted file.
     */
    @Test fun findTextFindsLinkAddressesAndHiddenFieldValues() {
        val file = File(context.cacheDir, "addresses.pdf")
        PDDocument().use { doc ->
            val first = PDPage(PDRectangle.A4).also(doc::addPage)
            PDPageContentStream(doc, first).use { content -> write(content, "Email me", 72f, 700f) }
            first.annotations.add(PDAnnotationLink().apply {
                rectangle = PDRectangle(72f, 695f, 80f, 20f)
                action = PDActionURI().apply { uri = "mailto:john.smith@example.org" }
            })
            // A name with a space is in a web address only as an escape.
            first.annotations.add(PDAnnotationLink().apply {
                rectangle = PDRectangle(72f, 650f, 80f, 20f)
                action = PDActionURI().apply { uri = "https://example.org/team/Ana%20Silva" }
            })
            val second = PDPage(PDRectangle.A4).also(doc::addPage)
            val form = PDAcroForm(doc)
            doc.documentCatalog.acroForm = form
            val field = PDTextField(form)
            field.partialName = "contact"
            field.cosObject.setString(COSName.V, "John Smith")
            field.widgets[0].apply {
                rectangle = PDRectangle(72f, 600f, 200f, 20f)
                isHidden = true
                page = second
                second.annotations.add(this)
            }
            form.fields.add(field)
            val office = PDComboBox(form).apply {
                partialName = "office"
                setOptions(listOf("a1", "b2"), listOf("Ana Silva", "Bo Chen"))
                cosObject.setString(COSName.V, "b2")
            }
            office.widgets[0].apply {
                rectangle = PDRectangle(72f, 500f, 200f, 20f)
                isHidden = true
                page = second
                second.annotations.add(this)
            }
            form.fields.add(office)
            form.fields.add(PDTextField(form).apply {
                partialName = "former"
                cosObject.setString(COSName.V, "Ana Silva")
            })
            doc.save(file)
        }
        val source = import(file)
        val found = engine.findText(source, "smith")
        assertEquals(listOf(0, 1), found.map { it.single().page })
        for (box in found.flatten()) assertEquals(Redaction.MIN_SIZE, box.width, 1e-6f)
        val escaped = engine.findText(source, "ana silva")
        // The field on no page gets no box: Redact takes it out, told what was looked for.
        assertEquals(listOf(0, 1), escaped.map { it.single().page })
        val boxes = (found + escaped).flatten()
        val redacted = save(engine.redact(source, boxes, "addresses_redacted", searched = listOf("smith", "ana silva")).file, "addresses_redacted.pdf")
        PDDocument.load(redacted).use { doc ->
            assertTrue(everything(doc).none { it.contains("smith", ignoreCase = true) || it.contains("silva", ignoreCase = true) })
        }
    }

    /**
     * Page 1 is redacted; page 2 stays, and still leads to what was on page 1 in every way a PDF
     * can: a button that resets a field it lists, a link that hides a comment, a field whose parent
     * the form's own list doesn't have, and a field with a second widget on no page. None of them
     * keeps any of it in the file, and page 2 is as it was, with a comment both pages list.
     */
    @Test fun aFieldOrCommentOfARedactedPageStaysForNothingThatStillNamesIt() {
        val file = File(context.cacheDir, "kept-alive.pdf")
        PDDocument().use { doc ->
            val first = PDPage(PDRectangle.A4).also(doc::addPage)
            val second = PDPage(PDRectangle.A4).also(doc::addPage)
            PDPageContentStream(doc, second).use { content -> write(content, "A page that stays", 72f, 760f) }
            val fonts = COSDictionary().apply { setItem(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            val text = COSName.getPDFName("Tx")
            fun widget(page: PDPage?, y: Float, shows: String, vararg more: Pair<String, COSBase>) = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.ANNOT)
                setItem(COSName.SUBTYPE, COSName.WIDGET)
                setItem(COSName.RECT, PDRectangle(72f, y, 300f, 24f).cosArray)
                if (page != null) setItem(COSName.P, page.cosObject)
                setInt(COSName.F, 4)
                val look = PDAppearanceStream(doc).apply {
                    bBox = PDRectangle(300f, 24f)
                    resources = PDResources(COSDictionary().apply { setItem(COSName.FONT, fonts) })
                    cosObject.createOutputStream().use { it.write("BT /Helv 12 Tf 2 6 Td ($shows) Tj ET".toByteArray()) }
                }
                setItem(COSName.AP, COSDictionary().apply { setItem(COSName.N, look) })
                for ((key, value) in more) setItem(COSName.getPDFName(key), value)
            }
            fun array(vararg items: COSBase) = COSArray().apply { items.forEach(::add) }
            // A field apart from its widget, which a Reset button on page 2 lists.
            val nameWidget = widget(first, 700f, "SECRET one")
            val name = COSDictionary().apply {
                setItem(COSName.FT, text)
                setString(COSName.T, "name")
                setString(COSName.V, "SECRET one")
                setItem(COSName.KIDS, array(nameWidget))
            }
            nameWidget.setItem(COSName.PARENT, name)
            val resetAction = COSDictionary().apply {
                setItem(COSName.S, COSName.getPDFName("ResetForm"))
                setItem(COSName.FIELDS, array(name))
            }
            val reset = widget(second, 700f, "Reset", "FT" to COSName.getPDFName("Btn"), "Ff" to COSInteger.get(65536), "T" to COSString("reset"), "A" to resetAction)
            // A comment a link on page 2 hides.
            val note = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.ANNOT)
                setItem(COSName.SUBTYPE, COSName.getPDFName("FreeText"))
                setItem(COSName.RECT, PDRectangle(72f, 600f, 300f, 40f).cosArray)
                setString(COSName.CONTENTS, "SECRET two")
                setString(COSName.DA, "/Helv 12 Tf 0 g")
            }
            val hide = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.ANNOT)
                setItem(COSName.SUBTYPE, COSName.getPDFName("Link"))
                setItem(COSName.RECT, PDRectangle(72f, 600f, 80f, 20f).cosArray)
                setItem(COSName.A, COSDictionary().apply {
                    setItem(COSName.S, COSName.getPDFName("Hide"))
                    setItem(COSName.T, note)
                    setBoolean(COSName.getPDFName("H"), true)
                })
            }
            // Two fields under one parent that the form's list doesn't have (it lists the two themselves).
            val street = widget(first, 500f, "SECRET three", "FT" to text, "T" to COSString("street"), "V" to COSString("SECRET three"))
            val city = widget(second, 500f, "public city", "FT" to text, "T" to COSString("city"), "V" to COSString("public city"))
            val address = COSDictionary().apply {
                setString(COSName.T, "address")
                setItem(COSName.KIDS, array(street, city))
            }
            for (kid in listOf(street, city)) kid.setItem(COSName.PARENT, address)
            // A field with a widget on page 1 and one on no page (its page was deleted).
            val shown = widget(first, 400f, "SECRET four")
            val orphan = widget(null, 400f, "SECRET four")
            val twice = COSDictionary().apply {
                setItem(COSName.FT, text)
                setString(COSName.T, "twice")
                setString(COSName.V, "SECRET four")
                setItem(COSName.KIDS, array(shown, orphan))
            }
            for (kid in listOf(shown, orphan)) kid.setItem(COSName.PARENT, twice)
            // A comment both pages list: it stays, whole, on page 2.
            val both = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.ANNOT)
                setItem(COSName.SUBTYPE, COSName.getPDFName("Text"))
                setItem(COSName.RECT, PDRectangle(500f, 700f, 20f, 20f).cosArray)
                setString(COSName.CONTENTS, "public note")
            }
            first.cosObject.setItem(COSName.ANNOTS, array(nameWidget, note, street, shown, both))
            second.cosObject.setItem(COSName.ANNOTS, array(reset, hide, city, both))
            doc.documentCatalog.cosObject.setItem(COSName.ACRO_FORM, COSDictionary().apply {
                setItem(COSName.FIELDS, array(name, reset, street, city, twice))
                setItem(COSName.DR, COSDictionary().apply { setItem(COSName.FONT, fonts) })
            })
            doc.save(file)
        }
        PDDocument.load(file).use { doc -> assertTrue(everything(doc).count { it.contains("SECRET") } >= 8) }
        val redacted = save(engine.redact(import(file), listOf(RedactBox(0, 0f, 0f, 1f, 1f)), "kept_alive_redacted").file, "kept_alive_redacted.pdf")
        PDDocument.load(redacted).use { doc ->
            val leaks = everything(doc).filter { it.contains("secret", ignoreCase = true) }
            assertTrue("Still in the file: $leaks", leaks.isEmpty())
            // Page 2 is as it was: its button still resets, its link still hides, its field has its value.
            val list = doc.getPage(1).cosObject.getCOSArray(COSName.ANNOTS)
            val annotations = (0 until list.size()).map { list.getObject(it) as COSDictionary }
            assertEquals(listOf("Widget", "Link", "Widget", "Text"), annotations.map { it.getCOSName(COSName.SUBTYPE)?.name })
            assertEquals("public note", annotations[3].getString(COSName.CONTENTS))
            val resets = annotations[0].getDictionaryObject(COSName.A) as COSDictionary
            assertEquals("ResetForm", resets.getCOSName(COSName.S)?.name)
            // It lists one field still, now empty: without it, "reset these" would become "reset all".
            assertEquals(0, (resets.getCOSArray(COSName.FIELDS).getObject(0) as COSDictionary).size())
            assertEquals("Hide", (annotations[1].getDictionaryObject(COSName.A) as COSDictionary).getCOSName(COSName.S)?.name)
            assertEquals("public city", annotations[2].getString(COSName.V))
            assertEquals("Its parent has it alone", 1, (annotations[2].getDictionaryObject(COSName.PARENT) as COSDictionary).getCOSArray(COSName.KIDS).size())
            val fields = doc.documentCatalog.cosObject.getCOSDictionary(COSName.ACRO_FORM).getCOSArray(COSName.FIELDS)
            assertEquals(listOf("reset", "city"), (0 until fields.size()).map { (fields.getObject(it) as COSDictionary).getString(COSName.T) })
        }
        val rawLeaks = rawTexts(redacted).filter { it.contains("SECRET", ignoreCase = true) }
        assertTrue("Still in the file's bytes: ${rawLeaks.map { it.take(200) }}", rawLeaks.isEmpty())
        assertArrayEquals("Page 2 looks the same", pixels(render(file, 1)), pixels(render(redacted, 1)))
    }

    /**
     * A broken PDF whose redacted page lists among its annotations what is none: the font of the
     * page that stays, the form itself, and a widget whose parent is the page tree (as when a
     * program copies the page's /Parent into it). The PDF keeps both its pages, the form its field,
     * and page 2 looks as it did.
     */
    @Test fun whatARedactedPageListsAsAnAnnotationButIsNoneStaysWhole() {
        val file = File(context.cacheDir, "not-annotations.pdf")
        PDDocument().use { doc ->
            val first = PDPage(PDRectangle.A4).also(doc::addPage)
            val second = PDPage(PDRectangle.A4).also(doc::addPage)
            val bold = PDType1Font.HELVETICA_BOLD
            PDPageContentStream(doc, first).use { content -> write(content, "SECRET", 72f, 700f) }
            PDPageContentStream(doc, second).use { content ->
                content.beginText()
                content.setFont(bold, 18f)
                content.newLineAtOffset(72f, 600f)
                content.showText("Bold text that stays")
                content.endText()
            }
            val field = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.ANNOT)
                setItem(COSName.SUBTYPE, COSName.WIDGET)
                setItem(COSName.RECT, PDRectangle(72f, 700f, 200f, 24f).cosArray)
                setItem(COSName.P, second.cosObject)
                setItem(COSName.FT, COSName.getPDFName("Tx"))
                setString(COSName.T, "kept")
                setString(COSName.V, "kept value")
            }
            second.cosObject.setItem(COSName.ANNOTS, COSArray().apply { add(field) })
            val form = COSDictionary().apply { setItem(COSName.FIELDS, COSArray().apply { add(field) }) }
            doc.documentCatalog.cosObject.setItem(COSName.ACRO_FORM, form)
            val stray = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.ANNOT)
                setItem(COSName.SUBTYPE, COSName.WIDGET)
                setItem(COSName.RECT, PDRectangle(72f, 500f, 200f, 24f).cosArray)
                setItem(COSName.PARENT, doc.pages.cosObject)
            }
            first.cosObject.setItem(COSName.ANNOTS, COSArray().apply {
                add(bold.cosObject)
                add(form)
                add(stray)
            })
            doc.save(file)
        }
        val redacted = save(engine.redact(import(file), listOf(RedactBox(0, 0f, 0f, 1f, 1f)), "not_annotations_redacted").file, "not_annotations_redacted.pdf")
        PDDocument.load(redacted).use { doc ->
            assertEquals(2, doc.numberOfPages)
            val fields = doc.documentCatalog.cosObject.getCOSDictionary(COSName.ACRO_FORM)?.getCOSArray(COSName.FIELDS)
            assertEquals("kept value", (fields?.getObject(0) as? COSDictionary)?.getString(COSName.V))
        }
        assertArrayEquals("Page 2 looks the same", pixels(render(file, 1)), pixels(render(redacted, 1)))
    }

    /**
     * A page whose list of annotations holds a number and a name (which aren't annotations; viewers
     * pass over them, PDFBox's own list of the page's annotations fails on them) is redacted like
     * any other: the preview draws its filled-in field and its comments, Find text boxes the field's
     * value and the note's words, and nothing of the field or the note stays in the saved file,
     * whether the page is boxed or every page is saved as a picture. The red square comment, which
     * no box covers, is in the picture.
     */
    @Test fun aPageWhoseListOfAnnotationsHoldsWhatIsNoAnnotationIsRedactedLikeAnyOther() {
        val file = withEntriesThatAreNoAnnotations(formPdf(File(context.cacheDir, "damaged-annotations.pdf"), name = "FIELDSECRET"))
        val source = import(file)

        // The preview: the field's value and the field with no look of its own are text on the page, the comment square is drawn, and no annotation is left.
        val view = engine.previewView(source)
        assertTrue("The preview is a copy of its own", view.path != source.path)
        val viewText = PDDocument.load(view.file).use { doc -> PDFTextStripper().getText(doc) }
        assertTrue("The preview's page reads \"$viewText\"", viewText.contains("FIELDSECRET") && viewText.contains("Lisbon"))
        assertTrue("The comment square is in the preview", pixels(render(view.file, 0)).count(::red) > 5000)
        PDDocument.load(view.file).use { doc -> assertNull(doc.getPage(0).cosObject.getDictionaryObject(COSName.ANNOTS)) }

        // Find text: the field's value over the words themselves, and the note by what it says.
        val value = engine.findText(source, "FIELDSECRET")
        assertTrue(value.isNotEmpty() && value.flatten().all { it.page == 0 })
        val note = engine.findText(source, "Check the date")
        assertTrue(note.isNotEmpty() && note.flatten().all { it.page == 0 })
        val boxes = (value + note).flatten()

        for (every in listOf(false, true)) {
            val name = if (every) "damaged_annotations_every" else "damaged_annotations"
            val redacted = save(engine.redact(source, boxes, name, view = view, searched = listOf("FIELDSECRET", "Check the date"), everyPage = every).file, "$name.pdf")
            PDDocument.load(redacted).use { doc ->
                val leaks = everything(doc).filter { it.contains("FIELDSECRET") || it.contains("Check the date") }
                assertTrue("Still in the file: $leaks", leaks.isEmpty())
                assertTrue("The page is a picture", PDFTextStripper().getText(doc).isBlank())
                assertNull(doc.getPage(0).cosObject.getDictionaryObject(COSName.ANNOTS))
            }
            val rawLeaks = rawTexts(redacted).filter { it.contains("FIELDSECRET") || it.contains("Check the date") }
            assertTrue("Still in the file's bytes: ${rawLeaks.map { it.take(200) }}", rawLeaks.isEmpty())
            val picture = render(redacted, 0)
            assertTrue("The comment square no box covers is in the picture", pixels(picture).count(::red) > 5000)
            for (box in value.flatten()) assertTrue("The field's value is covered", allBlack(picture, box))
        }
    }

    /**
     * A page whose annotations are damaged each in its own way (see [withDamagedAnnotations]: a field
     * whose rectangle is no array, a check box whose look has no box, a comment with a look whose
     * rectangle is a name, a field whose list of kids is a number) is redacted like any other. The
     * damaged ones alone are passed over: not drawn in the preview, which PDFBox's readers of them
     * made fail for the whole PDF, while the field with no look of its own and the field drawn from its
     * look are on the page as ever. Find text boxes what it finds, and nothing of the damaged ones or
     * of what the boxes cover stays in the saved file, whether the page is boxed or every page is
     * saved as a picture.
     */
    @Test fun aDamagedAnnotationCostsRedactPdfNothingOfThePagesOthers() {
        val file = withDamagedAnnotations(formPdf(File(context.cacheDir, "damaged-parts.pdf"), name = "FIELDSECRET"))
        val source = import(file)

        val view = engine.previewView(source)
        assertTrue("The preview is a copy of its own", view.path != source.path)
        val viewText = PDDocument.load(view.file).use { doc -> PDFTextStripper().getText(doc) }
        assertTrue("The field with no look and the field whose kids are no list are text on the page: \"$viewText\"", viewText.contains("Lisbon") && viewText.contains("KIDSSECRET"))
        assertFalse("The field whose rectangle is no array is passed over", viewText.contains("FIELDSECRET"))
        assertTrue("So is the comment whose rectangle is a name", pixels(render(view.file, 0)).count(::red) < 50)

        val searched = listOf("KIDSSECRET", "Check the date", "FIELDSECRET", "STAMPSECRET")
        val boxes = searched.flatMap { engine.findText(source, it).flatten() }
        assertTrue("What the preview shows is found", engine.findText(source, "KIDSSECRET").isNotEmpty() && engine.findText(source, "Check the date").isNotEmpty())

        for (every in listOf(false, true)) {
            val name = if (every) "damaged_parts_every" else "damaged_parts"
            val redacted = save(engine.redact(source, boxes, name, view = view, searched = searched, everyPage = every).file, "$name.pdf")
            PDDocument.load(redacted).use { doc ->
                val leaks = everything(doc).filter { text -> searched.any { text.contains(it) } }
                assertTrue("Still in the file: $leaks", leaks.isEmpty())
                assertTrue("The page is a picture", PDFTextStripper().getText(doc).isBlank())
                assertNull(doc.getPage(0).cosObject.getDictionaryObject(COSName.ANNOTS))
            }
            val rawLeaks = rawTexts(redacted).filter { text -> searched.any { text.contains(it) } }
            assertTrue("Still in the file's bytes: ${rawLeaks.map { it.take(200) }}", rawLeaks.isEmpty())
        }
    }

    /**
     * The field above a widget of the redacted page has no name, type or value of its own: only a
     * tooltip, a name for export, a default value, a rich text value and choices. A Reset button on
     * page 2 lists it. It wasn't taken for a field, and kept all of those in the file.
     */
    @Test fun aRedactedPagesFieldWithoutANameKeepsNothing() {
        val file = File(context.cacheDir, "nameless-field.pdf")
        fun array(vararg items: COSBase) = COSArray().apply { items.forEach(::add) }
        PDDocument().use { doc ->
            val first = PDPage(PDRectangle.A4).also(doc::addPage)
            val second = PDPage(PDRectangle.A4).also(doc::addPage)
            PDPageContentStream(doc, second).use { content -> write(content, "A page that stays", 72f, 760f) }
            fun widget(page: PDPage, vararg entries: Pair<String, COSBase>) = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.ANNOT)
                setItem(COSName.SUBTYPE, COSName.WIDGET)
                setItem(COSName.RECT, PDRectangle(72f, 700f, 300f, 24f).cosArray)
                setItem(COSName.P, page.cosObject)
                for ((key, value) in entries) setItem(COSName.getPDFName(key), value)
            }
            val gone = widget(first, "FT" to COSName.getPDFName("Ch"), "T" to COSString("choice"))
            val field = COSDictionary().apply {
                for ((key, text) in listOf("TU" to "tooltip", "TM" to "export name", "DV" to "default", "RV" to "rich value")) setString(COSName.getPDFName(key), "SECRET $text")
                setItem(COSName.OPT, array(COSString("SECRET option")))
                setItem(COSName.KIDS, array(gone))
            }
            gone.setItem(COSName.PARENT, field)
            val resets = COSDictionary().apply {
                setItem(COSName.S, COSName.getPDFName("ResetForm"))
                setItem(COSName.FIELDS, array(field))
            }
            val reset = widget(second, "FT" to COSName.getPDFName("Btn"), "Ff" to COSInteger.get(65536), "T" to COSString("reset"), "A" to resets)
            first.cosObject.setItem(COSName.ANNOTS, array(gone))
            second.cosObject.setItem(COSName.ANNOTS, array(reset))
            doc.documentCatalog.cosObject.setItem(COSName.ACRO_FORM, COSDictionary().apply { setItem(COSName.FIELDS, array(field, reset)) })
            doc.save(file)
        }
        PDDocument.load(file).use { doc -> assertEquals("The source has the words", 5, everything(doc).count { it.startsWith("SECRET") }) }
        val redacted = save(engine.redact(import(file), listOf(RedactBox(0, 0f, 0f, 1f, 1f)), "nameless_field_redacted").file, "nameless_field_redacted.pdf")
        PDDocument.load(redacted).use { doc ->
            val leaks = everything(doc).filter { it.contains("secret", ignoreCase = true) }
            assertTrue("Still in the file: $leaks", leaks.isEmpty())
            val button = doc.getPage(1).cosObject.getCOSArray(COSName.ANNOTS).getObject(0) as COSDictionary
            assertEquals("The button still resets", "ResetForm", (button.getDictionaryObject(COSName.A) as COSDictionary).getCOSName(COSName.S)?.name)
        }
        val rawLeaks = rawTexts(redacted).filter { it.contains("SECRET", ignoreCase = true) }
        assertTrue("Still in the file's bytes: ${rawLeaks.map { it.take(200) }}", rawLeaks.isEmpty())
    }

    /**
     * Form fields filled without a look of their own, whose values PDFBox can't draw (a letter its
     * font lacks, a font the form doesn't have): Find text finds them, and a redacted page keeps
     * them in its picture, as the preview shows them.
     */
    @Test fun fieldValuesPdfboxCannotDrawAreFoundAndKept() {
        val file = File(context.cacheDir, "undrawn-fields.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            val form = PDAcroForm(doc)
            doc.documentCatalog.acroForm = form
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            form.defaultAppearance = "/Helv 12 Tf 0 g"
            form.needAppearances = true
            for ((name, y, look) in listOf(Triple("polish", 700f, null), Triple("broken", 600f, "/Nope 12 Tf 0 g"))) {
                val field = PDTextField(form)
                field.partialName = name
                if (look != null) field.defaultAppearance = look
                field.widgets[0].apply {
                    rectangle = PDRectangle(72f, y, 300f, 24f)
                    this.page = page
                    page.annotations.add(this)
                }
                form.fields.add(field)
            }
            // As some apps fill forms: values set, no look made for them.
            form.getField("polish").cosObject.setString(COSName.V, "Łukasz Żółć")
            form.getField("broken").cosObject.setString(COSName.V, "Visible value")
            doc.save(file)
        }
        val source = import(file)
        assertEquals(listOf(0), engine.findText(source, "łukasz").map { it.single().page })
        assertEquals(listOf(0), engine.findText(source, "visible value").map { it.single().page })
        val redacted = save(engine.redact(source, listOf(RedactBox(0, 0.1f, 0.9f, 0.2f, 0.95f)), "undrawn_redacted").file, "undrawn_redacted.pdf")
        val picture = render(redacted, 0)
        for (y in listOf(700, 600)) {
            // Dark letters inside the field, which is 24 points tall from y up.
            val dark = (75 until 370).count { x -> (842 - y - 22 until 842 - y - 2).any { row -> Color.red(picture.getPixel(x, row)) < 100 } }
            assertTrue("The value at $y is in the picture ($dark columns)", dark > 20)
        }
    }

    /**
     * A box placed exactly over a drawing hides all of it, also on a page whose size isn't whole
     * points: Android gives a page's size in whole points, and from Android 17 a page drawn by that
     * size is stretched, here by most of a point at its foot, out from under the box.
     */
    @Test fun aBoxHidesAllOfWhatItIsPlacedOver() {
        val width = 300f
        val height = 400.9f
        val file = File(context.cacheDir, "fractional.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(width, height)).also(doc::addPage)
            PDPageContentStream(doc, page).use { content ->
                content.setNonStrokingColor(1f, 0f, 0f)
                content.addRect(100f, 10f, 100f, 20f)
                content.fill()
            }
            doc.save(file)
        }
        val box = Redaction.between(0, 100f / width, 1 - 30f / height, 200f / width, 1 - 10f / height)
        val redacted = save(engine.redact(import(file), listOf(box), "fractional_redacted").file, "fractional_redacted.pdf")
        val picture = PDDocument.load(redacted).use { doc -> imagesOn(doc.getPage(0)).single().image.image }
        assertEquals("Red pixels left", 0, pixels(picture).count(::red))
    }

    @Test fun protectedPdfsAreRedactedWithoutTheirPassword() {
        val asset = File(context.cacheDir, "protected-redact.pdf").also { target ->
            InstrumentationRegistry.getInstrumentation().context.assets.open("protected.pdf").use { input -> target.outputStream().use(input::copyTo) }
        }
        val pending = try {
            import(asset)
            fail("Password request expected")
            return
        } catch (e: PdfPasswordRequired) {
            e.input
        }
        val unlocked = engine.unlock(pending, "test123")
        // The preview can draw it: the view has no password.
        val view = engine.previewView(unlocked)
        assertEquals("", view.password)
        assertEquals(unlocked.pageCount, ParcelFileDescriptor.open(view.file, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { renderer -> renderer.pageCount } })
        val box = RedactBox(0, 0f, 0f, 1f, 0.5f)
        val redacted = save(engine.redact(unlocked, listOf(box), "protected_redacted").file, "protected_redacted.pdf")
        PDDocument.load(redacted).use { doc -> assertFalse(doc.isEncrypted) }
        assertTrue(allBlack(render(redacted, 0), box))
    }

    @Test fun textPagesStayLosslessAndPhotosBecomeJpeg() {
        val file = File(context.cacheDir, "photo.pdf")
        PDDocument().use { doc ->
            val text = PDPage(PDRectangle.A4).also(doc::addPage)
            PDPageContentStream(doc, text).use { content -> for (line in 0 until 40) write(content, "Line $line of plain text, the kind most pages have.", 72f, 780f - 18f * line, 11f) }
            val photo = PDPage(PDRectangle.A4).also(doc::addPage)
            // Like a photo: smooth colours with fine grain.
            val noise = createBitmap(600, 850).apply {
                val random = java.util.Random(7)
                val values = IntArray(width * height) { i ->
                    val x = i % width
                    val y = i / width
                    fun grain(base: Int) = (base + random.nextInt(21) - 10).coerceIn(0, 255)
                    Color.rgb(grain(x * 255 / width), grain(y * 255 / height), grain(128))
                }
                setPixels(values, 0, width, 0, 0, width, height)
            }
            PDPageContentStream(doc, photo).use { content -> content.drawImage(LosslessFactory.createFromImage(doc, noise), 0f, 0f, 595f, 842f) }
            doc.save(file)
        }
        val source = import(file)
        val redacted = save(engine.redact(source, listOf(RedactBox(0, 0.1f, 0.1f, 0.3f, 0.12f), RedactBox(1, 0.1f, 0.1f, 0.3f, 0.2f)), "photo_redacted").file, "photo_redacted.pdf")
        PDDocument.load(redacted).use { doc ->
            val text = imagesOn(doc.getPage(0)).single().image
            assertEquals(COSName.FLATE_DECODE, text.cosObject.getDictionaryObject(COSName.FILTER))
            assertEquals("A black-and-white page is stored in grey", 1, text.colorSpace.numberOfComponents)
            val photo = imagesOn(doc.getPage(1)).single().image
            assertEquals(COSName.DCT_DECODE, photo.cosObject.getDictionaryObject(COSName.FILTER))
            // A page of text stays small.
            assertTrue("The text page takes ${text.cosObject.length} bytes", text.cosObject.length < 400_000)
        }
    }

    @Test fun cancellingLeavesNoOutput() {
        class Stop : RuntimeException()
        val source = import(secrets("cancel-redact.pdf"))
        // The preview's copy is made first, as on the screen; cancelling stops the redaction itself:
        // while it looks at the pages, while it draws one, and while it stores the picture.
        engine.previewView(source)
        val boxes = listOf(RedactBox(0, 0.1f, 0.1f, 0.5f, 0.2f), RedactBox(1, 0.1f, 0.1f, 0.5f, 0.2f))
        for (stopAt in listOf(2, 5, 60)) {
            var calls = 0
            try {
                engine.redact(source, boxes, "cancelled") { if (++calls == stopAt) throw Stop() }
                fail("The redaction should have been stopped")
            } catch (_: Stop) {
            }
            assertTrue(File(context.cacheDir, "output/tools").listFiles().isNullOrEmpty())
        }
        // It still works afterwards.
        assertEquals(4, engine.redact(source, boxes, "after-cancel").pageCount)
    }

    /** A box drawn by hand over the first SECRET on page [index] of [source]: where Find text boxes it, but with no line of its own. */
    private fun drawnOver(source: PdfInput, index: Int): RedactBox = engine.findText(source, "SECRET").flatten().first { it.page == index }.copy(down = false)

    /** Page [index] of [file] as shown, drawn a pixel to a pixel of its picture. */
    private fun shownPage(file: File, index: Int): Bitmap {
        val shown = PDDocument.load(file).use { doc ->
            doc.getPage(index).let { if (it.rotation % 180 != 0) it.cropBox.height to it.cropBox.width else it.cropBox.width to it.cropBox.height }
        }
        return renderExactly(file, index, shown, Redaction.pixelSize(shown.first, shown.second))
    }

    /**
     * "Black out the whole line" for a box nobody gave a direction: on a page whose text runs down
     * (page 2 is turned), the box is black along the whole line down the page, not across it, and
     * on an upright page across, as it always was.
     */
    @Test fun aHandDrawnBoxOnATurnedPageIsBlackedOutDownItsLine() {
        val source = import(secrets("hand.pdf"))
        val onUpright = drawnOver(source, 0)
        val onTurned = drawnOver(source, 1)
        val lines = engine.load(source.file, source.password).use { Redactor.lines(it, setOf(0, 1)) {} }
        assertEquals(setOf(0, 1), lines.keys)
        val down = onTurned.copy(top = 0f, bottom = 1f)
        val across = onUpright.copy(left = 0f, right = 1f)
        // What the box becomes comes from the lines of its page, the same wherever the box came from.
        assertEquals(listOf(down), Redaction.wholeLines(onTurned, lines[1]))
        assertEquals(listOf(across), Redaction.wholeLines(onUpright, lines[0]))
        assertEquals("Nothing runs down page 1", 0, lines.getValue(0).under(onUpright) and PageLines.DOWN)
        // Before, such a box was only stretched across the turned page's columns.
        assertEquals(listOf(onTurned.copy(left = 0f, right = 1f)), Redaction.wholeLines(onTurned, null))

        val result = engine.redact(source, Redaction.saved(listOf(onUpright, onTurned), wholeLines = true, lines = lines), "hand_lines")
        val file = save(result.file, "hand_lines.pdf")
        val turned = shownPage(file, 1)
        assertTrue("The turned page is black along the whole line down it", allBlack(turned, down))
        assertFalse("and not across it", allBlack(turned, onTurned.copy(left = 0f, right = 1f)))
        val beside = turned.getPixel((0.1f * turned.width).toInt(), ((onTurned.top + onTurned.bottom) / 2 * turned.height).toInt())
        assertTrue("A column beside it shows the page: ${Integer.toHexString(beside)}", Color.red(beside) > 200 && Color.green(beside) > 200)
        val upright = shownPage(file, 0)
        assertTrue(allBlack(upright, across))
        assertFalse("not down the upright page", allBlack(upright, onUpright.copy(top = 0f, bottom = 1f)))
        // The turned page has the word once, so nothing red is left there (page 1 has it in other places too).
        assertEquals("Red pixels left on page 2", 0, pixels(render(file, 1, 2f)).count(::red))
    }

    /**
     * A PDF restored with the switch on and a box on a page not read yet: Redact waits for that page's
     * lines (nothing is saved on a guess), saves the line down the page once they are read, and the lines
     * go with the PDF: another PDF has the lines of its own pages, only those with a box.
     */
    @Test fun wholeLinesWaitForThePagesLinesAndGoWithThePdf() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = context.applicationContext as Application
        fun <T> onMain(block: () -> T): T {
            var out: Any? = null
            instrumentation.runOnMainSync { out = block() }
            @Suppress("UNCHECKED_CAST")
            return out as T
        }
        fun waitUntil(what: String, condition: () -> Boolean) {
            val deadline = System.currentTimeMillis() + 60_000
            while (!condition()) {
                assertTrue("Timed out waiting for $what", System.currentTimeMillis() < deadline)
                Thread.sleep(50)
            }
        }
        val input = import(secrets("waiting.pdf"))
        val hand = drawnOver(input, 1)
        val handle = SavedStateHandle(mapOf("pdf_inputs" to arrayListOf(input), "redact_boxes" to Redaction.pack(listOf(hand)), "redact_whole_lines" to true))
        // Made and asked to Redact in one turn of the main thread: no time for the lines to be read in between.
        var early: Triple<Boolean, Boolean, Boolean>? = null
        val vm = onMain {
            PdfToolsViewModel(app, handle).also {
                it.runRedact("too_early")
                early = Triple(it.finding.value, it.processing.value, it.result.value == null)
            }
        }
        try {
            assertEquals("Lines wanted, Redact doing nothing yet", Triple(true, false, true), early)
            waitUntil("the lines to be read") { !vm.finding.value }
            assertEquals(setOf(1), vm.redactLines.value.keys)
            assertEquals(PageLines.DOWN, vm.redactLines.value.getValue(1).under(hand) and PageLines.DOWN)
            onMain { vm.runRedact("hand_waited") }
            waitUntil("the PDF to be redacted") { vm.result.value != null }
            val saved = vm.result.value!!.single().file
            assertTrue("Black down the whole line", allBlack(shownPage(saved, 1), hand.copy(top = 0f, bottom = 1f)))

            // Another PDF: nothing of the first one's lines, and only its own page with a box is read.
            onMain { vm.reset() }
            // Its cleanup empties the folder the next PDF is made in.
            runBlocking { vm.awaitFileWork() }
            assertTrue("The lines went with the PDF", vm.redactLines.value.isEmpty() && !vm.finding.value)
            val picked = File(context.cacheDir, "output/test-picked").apply { mkdirs() }
            val second = secrets("second.pdf").copyTo(File(picked, "second.pdf"), overwrite = true)
            onMain { vm.addPdfs(listOf(FileProvider.getUriForFile(context, "${context.packageName}.files", second)), replace = false) }
            waitUntil("the second PDF to be added") { !vm.importing.value && vm.inputs.value.isNotEmpty() }
            val other = drawnOver(vm.inputs.value.single(), 0)
            onMain {
                vm.setRedactWholeLines(true)
                vm.addRedactBox(other)
            }
            waitUntil("the second PDF's lines") { !vm.finding.value }
            assertEquals(setOf(0), vm.redactLines.value.keys)
        } finally {
            instrumentation.runOnMainSync { vm.reset() }
            runBlocking { vm.awaitFileWork() }
        }
    }

    /**
     * A font that still tells of a redacted page is kept as a warning with the result, not said in a
     * message. Redone, every page is a picture, the warning goes and so does the first PDF, with the
     * copy saved of it off Recent files; the copy itself stays. A redo cancelled changes nothing.
     */
    @Test fun aRedoAsPicturesReplacesAResultWhoseFontsStillTell() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = context.applicationContext as Application
        val source = File(context.cacheDir, "cairo-box-leak.pdf").also { file -> instrumentation.context.assets.open("cairo-box-leak.pdf").use { input -> file.outputStream().use(input::copyTo) } }
        val handle = SavedStateHandle(mapOf("pdf_inputs" to arrayListOf(import(source)), "redact_boxes" to Redaction.pack(listOf(RedactBox(1, 0f, 0f, 1f, 1f)))))
        var made: PdfToolsViewModel? = null
        instrumentation.runOnMainSync { made = PdfToolsViewModel(app, handle) }
        val vm = made!!
        val recent = RecentFiles.of(app)
        var saved: String? = null
        fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)
        fun waitUntil(what: String, condition: () -> Boolean) = pollUntil(what, 60_000, 50, false, condition = condition)
        try {
            runBlocking { vm.awaitFileWork() }
            main { vm.runRedact("leak") }
            waitUntil("the PDF to be redacted") { vm.result.value != null && !vm.processing.value }
            assertTrue("Warned of on the result", vm.redactFontsTell.value)
            assertNull("Not in a message", runBlocking { withTimeoutOrNull(1_000) { vm.messages.first() } })
            val first = vm.result.value!!.single().file

            main {
                vm.redoRedactAsPictures()
                vm.cancel()
            }
            waitUntil("the cancel") { !vm.processing.value }
            runBlocking { vm.awaitFileWork() }
            assertTrue("The first PDF stays", first.isFile && vm.redactFontsTell.value)
            assertEquals(first, vm.result.value!!.single().file)

            if (vm.canSaveToDownloads) {
                val before = recent.files.value.map { it.uri }.toSet()
                main { vm.saveToDownloads() }
                waitUntil("the copy") { vm.saved.value && !vm.saving.value }
                saved = recent.files.value.map { it.uri }.single { it !in before }
            }
            main { vm.redoRedactAsPictures() }
            waitUntil("the redo") { !vm.processing.value && vm.result.value!!.single().file != first }
            runBlocking { vm.awaitFileWork() }
            val again = vm.result.value!!.single().file
            assertEquals("Under the same name", first.name, again.name)
            assertFalse("The first PDF is deleted", first.exists())
            assertTrue(again.isFile)
            assertFalse(vm.redactFontsTell.value)
            assertTrue(vm.redactEveryPage.value)
            PDDocument.load(again).use { doc ->
                for (page in doc.pages) assertFalse("A picture has no font", page.resources.fontNames.iterator().hasNext())
            }
            saved?.let { uri ->
                assertTrue("Off Recent files", recent.files.value.none { it.uri == uri })
                context.contentResolver.openInputStream(Uri.parse(uri))!!.close()
            }
        } finally {
            saved?.let { context.contentResolver.delete(Uri.parse(it), null, null) }
            main { vm.reset() }
            runBlocking { vm.awaitFileWork() }
        }
    }

    /**
     * The boxes, the page showing, the chosen box and the two switches come back after Android has
     * stopped Usugami; the switches are off again once Redact PDF starts again for another PDF.
     */
    @Test fun boxesSurviveProcessDeath() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = context.applicationContext as Application
        val input = import(secrets("restored.pdf"))
        val boxes = listOf(RedactBox(0, 0.1f, 0.2f, 0.3f, 0.25f), RedactBox(3, 0.5f, 0.5f, 0.9f, 0.6f))
        // PdfToolsViewModel's saved-state keys, as Android hands them back.
        val handle = SavedStateHandle(
            mapOf(
                "pdf_inputs" to arrayListOf(input), "redact_boxes" to Redaction.pack(boxes), "redact_page" to 3, "redact_selected" to 1,
                "redact_unread" to intArrayOf(1, 3), "redact_every_page" to true, "redact_whole_lines" to true,
            ),
        )
        var vm: PdfToolsViewModel? = null
        instrumentation.runOnMainSync { vm = PdfToolsViewModel(app, handle) }
        val restored = vm!!
        try {
            assertEquals(boxes, restored.redactBoxes.value)
            assertEquals(3, restored.redactPage.value)
            assertEquals(1, restored.redactSelected.value)
            assertEquals("The pages Find text couldn't read", listOf(1, 3), restored.redactUnread.value.toList())
            assertTrue("Save every page as a picture", restored.redactEveryPage.value)
            assertTrue("Black out the whole line", restored.redactWholeLines.value)
            // The preview's copy is made again, and redacting works from what came back.
            instrumentation.runOnMainSync { restored.preparePreview(input) }
            val deadline = System.currentTimeMillis() + 10_000
            while (restored.previewView.value == null) {
                assertTrue("The preview's copy is ready in time", System.currentTimeMillis() < deadline)
                Thread.sleep(50)
            }
            assertEquals(input.pageCount, restored.previewView.value!!.pageCount)
            // Put away for the next PDF, as going back to Home does: neither switch stays on unnoticed.
            instrumentation.runOnMainSync { restored.reset() }
            assertFalse("Save every page as a picture", restored.redactEveryPage.value)
            assertFalse("Black out the whole line", restored.redactWholeLines.value)
        } finally {
            instrumentation.runOnMainSync { restored.reset() }
            // Its cleanup would delete the copies the next test makes.
            runBlocking { restored.awaitFileWork() }
        }
    }

    @Test fun viewCopiesGoWithTheirPdf() {
        val source = import(secrets("view.pdf"))
        val view = engine.previewView(source)
        // The comments make a copy with them drawn in; deleting the PDF deletes it too.
        assertTrue(view.path != source.path && view.file.isFile)
        assertEquals(source.pageCount, view.pageCount)
        PDDocument.load(view.file).use { doc -> assertTrue(doc.pages.none { it.cosObject.containsKey(COSName.ANNOTS) }) }
        engine.delete(source)
        assertFalse(view.file.exists())
        // A PDF without comments or a password is shown as it is.
        val plain = File(context.cacheDir, "plain-view.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            PDPageContentStream(doc, page).use { content -> write(content, "Nothing to hide", 72f, 700f) }
            doc.save(plain)
        }
        val input = import(plain)
        assertEquals(input.path, engine.previewView(input).path)
    }
}
