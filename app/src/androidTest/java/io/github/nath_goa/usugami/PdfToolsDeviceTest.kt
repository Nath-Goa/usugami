package io.github.nath_goa.usugami

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nath_goa.usugami.core.SizeTarget
import io.github.nath_goa.usugami.data.CompressJob
import io.github.nath_goa.usugami.data.PdfCertificateEncrypted
import io.github.nath_goa.usugami.data.PdfCompression
import io.github.nath_goa.usugami.data.PdfFile
import io.github.nath_goa.usugami.data.PdfInput
import io.github.nath_goa.usugami.data.PdfOcr
import io.github.nath_goa.usugami.data.PdfPageRef
import io.github.nath_goa.usugami.data.PdfPasswordRequired
import io.github.nath_goa.usugami.data.PdfToolsEngine
import io.github.nath_goa.usugami.data.PdfWrongPassword
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

class PdfToolsDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val engine = PdfToolsEngine(context)
    private val results = File(context.getExternalFilesDir(null), "test-results").apply { mkdirs() }

    private fun fixture(name: String): File = File(context.cacheDir, name).also { target ->
        javaClass.classLoader!!.getResourceAsStream("assets/$name")?.use { input ->
            target.outputStream().use(input::copyTo)
        } ?: InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { input ->
            target.outputStream().use(input::copyTo)
        }
    }

    private fun save(file: File, name: String): File = file.copyTo(File(results, name), overwrite = true)

    private fun text(file: File): String = PDDocument.load(file).use { PDFTextStripper().getText(it) }

    private fun blankA4(name: String): File = File(context.filesDir, name).also { file ->
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            doc.save(file)
        }
    }

    /**
     * A one-page "scan" whose image is random noise, the hardest case for compression. The noise
     * is seeded, so every run gets the same file. Made here rather than stored, since such PDFs
     * are megabytes each.
     * - JPEG: a 1600x2000 photo on an A4 page, with a text caption that must stay selectable.
     * - Lossless: a 1280x1600 image stored with Flate (like a PNG), filling a 600x800 page.
     */
    private fun noiseScan(name: String, lossless: Boolean): File = File(context.cacheDir, name).also { file ->
        val (width, height) = if (lossless) 1280 to 1600 else 1600 to 2000
        val random = java.util.Random(if (lossless) 2L else 1L)
        val pixels = IntArray(width * height) { Color.BLACK or random.nextInt(0x1000000) }
        // Opaque, as a scan is; otherwise PDFBox adds a soft mask for the alpha channel.
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) }
        PDDocument().use { doc ->
            val page = PDPage(if (lossless) PDRectangle(600f, 800f) else PDRectangle.A4)
            doc.addPage(page)
            val image = if (lossless) LosslessFactory.createFromImage(doc, bitmap) else JPEGFactory.createFromImage(doc, bitmap, 0.95f)
            PDPageContentStream(doc, page).use { content ->
                if (lossless) {
                    content.drawImage(image, 0f, 0f, 600f, 800f)
                } else {
                    content.drawImage(image, 50f, 70f, 495f, 650f)
                    content.beginText()
                    content.setFont(PDType1Font.HELVETICA, 12f)
                    content.newLineAtOffset(60f, 40f)
                    content.showText("Keep this selectable caption")
                    content.endText()
                }
            }
            doc.save(file)
        }
        bitmap.recycle()
    }

    /** Every character of the text layer, with where and how it is drawn. */
    private fun glyphs(file: File): List<TextPosition> = ArrayList<TextPosition>().also { glyphs ->
        PDDocument.load(file).use { doc ->
            object : PDFTextStripper() {
                override fun processTextPosition(text: TextPosition) {
                    glyphs += text
                }
            }.getText(doc)
        }
    }

    /** The angle of a character's baseline, in degrees anticlockwise. */
    private fun TextPosition.angle(): Double = Math.toDegrees(atan2(textMatrix.shearY, textMatrix.scaleX).toDouble())

    @Test fun splitMergeCompressAndPasswords() {
        val alpha = engine.import(Uri.fromFile(fixture("alpha.pdf")), 1001)
        val beta = engine.import(Uri.fromFile(fixture("beta.pdf")), 1002)
        assertEquals(3, alpha.pageCount)
        assertEquals(2, beta.pageCount)

        val selected = save(engine.split(alpha, listOf(listOf(0, 2)), "selected").single().file, "split_selected.pdf")
        assertEquals(2, PDDocument.load(selected).use { it.numberOfPages })
        assertTrue(text(selected).contains("ALPHA ONE"))
        assertTrue(text(selected).contains("ALPHA THREE"))
        assertFalse(text(selected).contains("ALPHA TWO"))

        val separate = engine.split(alpha, listOf(listOf(0, 1), listOf(2)), "chunks")
        assertEquals(listOf(2, 1), separate.map { it.pageCount })
        separate.forEachIndexed { index, file -> save(file.file, "split_chunk_${index + 1}.pdf") }

        val merged = save(engine.merge(listOf(beta, alpha), null, "merged").file, "merged.pdf")
        assertEquals(5, PDDocument.load(merged).use { it.numberOfPages })
        assertTrue(text(merged).indexOf("BETA ONE") < text(merged).indexOf("ALPHA ONE"))

        val pages = listOf(PdfPageRef(alpha.id, 2, 90), PdfPageRef(beta.id, 0), PdfPageRef(alpha.id, 0))
        val edited = save(engine.merge(listOf(alpha, beta), pages, "edited").file, "merge_pages.pdf")
        assertEquals(3, PDDocument.load(edited).use { it.numberOfPages })
        assertEquals(90, PDDocument.load(edited).use { it.getPage(0).rotation })
        val order = text(edited)
        assertTrue(order.indexOf("ALPHA THREE") < order.indexOf("BETA ONE"))
        assertTrue(order.indexOf("BETA ONE") < order.indexOf("ALPHA ONE"))

        val textCompressed = save(engine.compress(alpha, PdfCompression.EXTREME, "text").file, "compress_text.pdf")
        assertTrue(textCompressed.length() <= alpha.file.length())
        assertTrue(text(textCompressed).contains("ALPHA THREE"))

        val scanned = engine.import(Uri.fromFile(noiseScan("scanned.pdf", lossless = false)), 1003)
        for (level in PdfCompression.entries) {
            val compressed = save(engine.compress(scanned, level, "scan").file, "compress_${level.name.lowercase()}.pdf")
            assertEquals(1, PDDocument.load(compressed).use { it.numberOfPages })
            assertTrue(text(compressed).contains("Keep this selectable caption"))
            assertTrue(compressed.length() <= scanned.file.length())
        }
        val pngScan = engine.import(Uri.fromFile(noiseScan("png_scanned.pdf", lossless = true)), 1005)
        val pngCompressed = save(engine.compress(pngScan, PdfCompression.RECOMMENDED, "png").file, "compress_png.pdf")
        assertTrue(pngCompressed.length() < pngScan.file.length())
        assertEquals(1, PDDocument.load(pngCompressed).use { it.numberOfPages })

        val encrypted = fixture("protected.pdf")
        try {
            engine.import(Uri.fromFile(encrypted), 1004)
            fail("Password request expected")
        } catch (e: PdfPasswordRequired) {
            assertTrue("The copy is kept for the password dialog", e.input.file.isFile)
            try {
                engine.unlock(e.input, "wrong")
                fail("A wrong password should be refused")
            } catch (_: PdfWrongPassword) {
            }
            val unlocked = engine.unlock(e.input, "test123")
            assertEquals(3, unlocked.pageCount)
            val split = save(engine.split(unlocked, listOf(listOf(1)), "protected_split").single().file, "protected_split.pdf")
            assertTrue(text(split).contains("ALPHA TWO"))
            val unlockedCompressed = save(engine.compress(unlocked, PdfCompression.LESS, "protected_compressed").file, "protected_compressed.pdf")
            assertTrue(text(unlockedCompressed).contains("ALPHA ONE"))
        }
    }

    @Test fun aTargetKeepsAnAlreadySmallScanByteForByte() {
        val input = engine.import(Uri.fromFile(noiseScan("plenty.pdf", lossless = false)), 1170)
        val goal = SizeTarget(5000)
        val kept = engine.compress(input, PdfCompression.EXTREME, "kept", sizeTarget = goal)
        assertTrue(kept.keptOriginal)
        assertArrayEquals(input.file.readBytes(), kept.file.readBytes())
        assertEquals(goal, kept.sizeTarget)
        engine.delete(input)
    }

    @Test fun aSizeLimitCannotKeepThePassword() {
        val input = PdfInput(1176, fixture("protected.pdf").path, "protected.pdf", 3, password = "test123")
        for (limit in listOf(SizeTarget(5000), SizeTarget(1))) {
            val copy = engine.compress(input, PdfCompression.LESS, "open", sizeTarget = limit)
            assertFalse(copy.keptOriginal)
            PDDocument.load(copy.file).use { assertFalse(it.isEncrypted) }
            assertTrue(text(copy.file).contains("ALPHA THREE"))
            assertEquals(limit, copy.sizeTarget)
            assertEquals(limit.kilobytes > 1, limit.fits(copy.sizeBytes))
        }
        engine.clearOutput()
    }

    @Test fun anAlreadySmallScanStillTurnsGrayWhenAsked() {
        val input = engine.import(Uri.fromFile(noiseScan("colour.pdf", lossless = false)), 1177)
        val goal = SizeTarget(5000)
        assertTrue(goal.fits(input.file.length()))
        val copy = engine.compress(input, PdfCompression.LESS, "gray", gray = true, sizeTarget = goal)
        assertFalse(copy.keptOriginal)
        assertTrue(copy.gray?.changed == true)
        assertEquals(goal, copy.sizeTarget)
        assertTrue(text(copy.file).contains("Keep this selectable caption"))
        engine.delete(input)
    }

    @Test fun eachScanGetsItsOwnLimitAndAnImpossibleOneKeepsTheSmallestCopy() {
        val source = noiseScan("limits.pdf", lossless = false)
        val inputs = (0..2).map { engine.import(Uri.fromFile(source), 1171L + it) }
        val limits = listOf(900, 120, 1).map(::SizeTarget)
        val jobs = inputs.mapIndexed { index, input ->
            CompressJob(input, PdfCompression.LESS, "Scan", sizeTarget = limits[index])
        }
        val files = engine.compressEach(jobs).map { it.getOrThrow() }
        assertTrue("Larger limit, better quality", files[0].sizeBytes > files[1].sizeBytes)
        assertTrue("Smaller limit", files[1].sizeBytes < 120_000)
        assertTrue(files[0].sizeBytes < 900_000)
        assertTrue("Still too big", files[2].sizeBytes >= 1000)
        assertTrue("Smallest attempt", files[2].sizeBytes < files[1].sizeBytes)
        for ((i, file) in files.withIndex()) {
            assertEquals(limits[i], file.sizeTarget)
            assertTrue(text(file.file).contains("Keep this selectable caption"))
            assertTrue(file.sizeBytes < source.length())
            PDDocument.load(file.file).use { assertEquals(1, imagesOn(it.getPage(0)).size) }
        }
        assertEquals(files.map { it.name }.toSet(), files[0].file.parentFile!!.list()!!.toSet())
        inputs.forEach(engine::delete)
    }

    @Test fun aTargetCanTryAgainInGrayAndCancelWithoutLeavingATrial() {
        val input = engine.import(Uri.fromFile(noiseScan("try.pdf", lossless = false)), 1175)
        val result = engine.compress(input, PdfCompression.LESS, "gray", gray = true, sizeTarget = SizeTarget(90))
        assertTrue("Recompressed for the limit", result.sizeBytes < 90_000)
        assertTrue(result.gray?.changed == true)
        assertTrue(text(result.file).contains("Keep this selectable caption"))
        val folder = result.file.parentFile!!
        try {
            engine.compress(input, PdfCompression.LESS, "trial", check = {
                if (File(folder, "trial.pdf").isFile) throw kotlinx.coroutines.CancellationException()
            }, sizeTarget = SizeTarget(1))
            fail("Must check for cancellation between attempts")
        } catch (_: kotlinx.coroutines.CancellationException) {
            assertTrue(folder.list().isNullOrEmpty())
        }
        engine.delete(input)
    }

    /**
     * Several PDFs at once: each into a PDF of its own, at its own level and under its own name (names
     * cleaned and told apart), in turn. A PDF that can't get smaller is kept byte for byte and says so,
     * one that fails doesn't stop the others, and cancelling leaves nothing behind.
     */
    @Test fun compressEachMakesAPdfOfEachKeepsWhatCantShrinkAndGoesOnPastFailures() {
        val scanned = engine.import(Uri.fromFile(noiseScan("each_scan.pdf", lossless = false)), 1101)
        val compact = engine.import(Uri.fromFile(compactPdf(File(context.cacheDir, "each_compact.pdf"), "ALREADY COMPACT")), 1102)
        val damaged = engine.import(Uri.fromFile(fixture("beta.pdf")), 1103)
        // Damaged after it was picked: it can't be read any more.
        damaged.file.writeText("%PDF-1.4 nothing else")
        val protected = try {
            engine.import(Uri.fromFile(fixture("protected.pdf")), 1104)
            error("Password request expected")
        } catch (e: PdfPasswordRequired) {
            engine.unlock(e.input, "test123")
        }
        val jobs = listOf(
            CompressJob(scanned, PdfCompression.EXTREME, "Report"),
            CompressJob(compact, PdfCompression.LESS, "report.pdf"),
            CompressJob(damaged, PdfCompression.RECOMMENDED, "Broken"),
            CompressJob(protected, PdfCompression.RECOMMENDED, " a/b "),
        )
        val started = ArrayList<Int>()
        val outcomes = engine.compressEach(jobs, onNext = { started += it })
        assertEquals("Each PDF in turn", listOf(0, 1, 2, 3), started)
        assertEquals(4, outcomes.size)
        assertTrue("The damaged PDF failed", outcomes[2].isFailure)

        val (scan, text, unlocked) = listOf(0, 1, 3).map { outcomes[it].getOrThrow() }
        assertEquals(listOf("Report.pdf", "report (2).pdf", "a_b.pdf"), listOf(scan, text, unlocked).map { it.name })
        assertTrue("The scan shrank", scan.sizeBytes < scanned.file.length() / 2)
        assertEquals(scanned.file.length(), scan.originalBytes)
        assertFalse(scan.keptOriginal)
        assertTrue(text(scan.file).contains("Keep this selectable caption"))
        // At its own level, Extreme: at most A4's long side at 100 dpi, where Less would keep 200.
        PDDocument.load(scan.file).use { doc -> assertTrue(imagesOn(doc.getPage(0)).single().image.height <= 1169) }

        assertTrue("An already compact PDF can't get smaller", text.keptOriginal)
        assertArrayEquals("The original, as it was", compact.file.readBytes(), text.file.readBytes())
        assertEquals(compact.file.length(), text.originalBytes)
        assertTrue(text(text.file).contains("ALREADY COMPACT"))

        // A PDF with a password is always saved again, without it.
        assertFalse(unlocked.keptOriginal)
        PDDocument.load(unlocked.file).use { assertFalse(it.isEncrypted) }
        assertTrue(text(unlocked.file).contains("ALPHA ONE"))
        assertEquals("Nothing else in the output folder", setOf("Report.pdf", "report (2).pdf", "a_b.pdf"), scan.file.parentFile!!.list()!!.toSet())

        // Cancelled during the second PDF, none is left, the first's neither.
        try {
            engine.compressEach(jobs.take(2), check = { if (started.size > 5) throw kotlinx.coroutines.CancellationException() }, onNext = { started += it })
            fail("Cancelling should stop it")
        } catch (_: kotlinx.coroutines.CancellationException) {
        }
        assertEquals(listOf(0, 1, 2, 3, 0, 1), started)
        assertTrue("Nothing left behind", scan.file.parentFile?.list().isNullOrEmpty())
        listOf(scanned, compact, damaged, protected).forEach(engine::delete)
    }

    /**
     * Big JPEGs, a 600-dpi scan or a phone's 50-megapixel photo, are shrunk too, and a smaller one is
     * decoded no bigger than needed. Each fills an A4 page, so at the recommended level it must come
     * out at most 1754 pixels long (A4's long side at 150 dpi).
     */
    @Test fun compressShrinksBigJpegs() {
        for ((width, height) in listOf(5200 to 4000, 3000 to 2000)) {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
            Canvas(bitmap).apply {
                drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), Color.BLUE, Color.YELLOW, Shader.TileMode.CLAMP) })
                val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED; strokeWidth = 12f }
                for (i in 0 until 40) drawCircle(width * (i % 8 + 0.5f) / 8, height * (i / 8 + 0.5f) / 5, height / 14f, ink.apply { style = if (i % 2 == 0) Paint.Style.STROKE else Paint.Style.FILL })
            }
            val jpeg = java.io.ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
            bitmap.recycle()
            val file = File(context.cacheDir, "photo_${width}x$height.pdf")
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { it.drawImage(JPEGFactory.createFromByteArray(doc, jpeg), 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height) }
                doc.save(file)
            }
            val input = engine.import(Uri.fromFile(file), 1008L + width)
            val compressed = save(engine.compress(input, PdfCompression.RECOMMENDED, "photo").file, "compress_photo_${width}x$height.pdf")
            assertTrue("${width}x$height: ${compressed.length()} bytes from ${file.length()}", compressed.length() < file.length() / 2)
            PDDocument.load(compressed).use { doc ->
                val image = imagesOn(doc.getPage(0)).single().image
                assertTrue("${width}x$height became ${image.width}x${image.height}", maxOf(image.width, image.height) <= 1754)
                assertEquals(width.toFloat() / height, image.width.toFloat() / image.height, 0.01f)
            }
        }
    }

    /**
     * A JPEG in a spot color (a Separation: the tint of one ink, from none to full) is left as it
     * is, even at the strongest level: read as gray, each tint would come out as its negative.
     */
    @Test fun compressLeavesSpotColorJpegsAlone() {
        val bitmap = Bitmap.createBitmap(1600, 1200, Bitmap.Config.RGB_565)
        Canvas(bitmap).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 1600f, 1200f, Color.BLACK, Color.WHITE, Shader.TileMode.CLAMP) })
        val jpeg = java.io.ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
        bitmap.recycle()
        val file = File(context.cacheDir, "spot.pdf")
        fun numbers(vararg values: Int) = COSArray().apply { values.forEach { add(COSInteger.get(it.toLong())) } }
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            val image = JPEGFactory.createFromByteArray(doc, jpeg)
            image.cosObject.setItem(COSName.COLORSPACE, COSArray().apply {
                add(COSName.SEPARATION)
                add(COSName.getPDFName("Spot"))
                add(COSName.DEVICEGRAY)
                add(COSDictionary().apply {
                    setInt(COSName.FUNCTION_TYPE, 2)
                    setItem(COSName.DOMAIN, numbers(0, 1))
                    setItem(COSName.C0, numbers(1))
                    setItem(COSName.C1, numbers(0))
                    setInt(COSName.N, 1)
                })
            })
            PDPageContentStream(doc, page).use { it.drawImage(image, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height) }
            doc.save(file)
        }
        val compressed = engine.compress(engine.import(Uri.fromFile(file), 1014), PdfCompression.EXTREME, "spot").file
        PDDocument.load(compressed).use { doc ->
            val resources = doc.getPage(0).resources
            val stream = resources.cosObject.getCOSDictionary(COSName.XOBJECT).getDictionaryObject(resources.xObjectNames.single()) as COSStream
            assertEquals(COSName.SEPARATION, (stream.getDictionaryObject(COSName.COLORSPACE) as COSArray).getObject(0))
            assertArrayEquals("The JPEG as it was", jpeg, stream.createRawInputStream().use { it.readBytes() })
        }
    }

    /**
     * A picture in a layer that starts off (its own /OC) stays off once Compress replaces it with a
     * smaller one: the new picture had none of the old one's dictionary, and showed.
     */
    @Test fun aPictureSwitchedOffByItsLayerStaysOff() {
        val random = java.util.Random(4)
        val bitmap = Bitmap.createBitmap(IntArray(1200 * 1600) { Color.BLACK or random.nextInt(0x1000000) }, 1200, 1600, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) }
        val file = File(context.cacheDir, "layer.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            val layer = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.OCG)
                setString(COSName.NAME, "Hidden")
            }
            val image = JPEGFactory.createFromImage(doc, bitmap, 0.95f)
            image.cosObject.setItem(COSName.OC, layer)
            PDPageContentStream(doc, page).use { it.drawImage(image, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height) }
            doc.documentCatalog.cosObject.setItem(COSName.OCPROPERTIES, COSDictionary().apply {
                setItem(COSName.OCGS, COSArray().apply { add(layer) })
                setItem(COSName.D, COSDictionary().apply { setItem(COSName.OFF, COSArray().apply { add(layer) }) })
            })
            doc.save(file)
        }
        bitmap.recycle()
        val compressed = engine.compress(engine.import(Uri.fromFile(file), 1015), PdfCompression.EXTREME, "layer").file
        PDDocument.load(compressed).use { doc ->
            val image = imagesOn(doc.getPage(0)).single().image
            assertTrue("The picture was replaced: ${image.height} pixels high", image.height <= 1169)
            val layer = image.cosObject.getDictionaryObject(COSName.OC) as? COSDictionary
            assertEquals("It is still in its layer", "Hidden", layer?.getString(COSName.NAME))
            val off = doc.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES).getCOSDictionary(COSName.D).getCOSArray(COSName.OFF)
            assertSame("which starts off", layer, off.getObject(0))
        }
    }

    /**
     * A PDF with a few bytes before "%PDF-", as some web servers send them (a byte order mark, a
     * line break), opens, as it does in viewers. A file that starts otherwise isn't a PDF.
     */
    @Test fun bytesBeforeThePdfHeaderAreAllowed() {
        val alpha = fixture("alpha.pdf").readBytes()
        val prefixed = File(context.cacheDir, "bom.pdf").apply { writeBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 0x0D, 0x0A) + alpha) }
        val input = engine.import(Uri.fromFile(prefixed), 1011)
        assertEquals(3, input.pageCount)
        val split = engine.split(input, listOf(listOf(1)), "bom_split").single()
        assertTrue(text(split.file).contains("ALPHA TWO"))

        val late = File(context.cacheDir, "late.pdf").apply { writeBytes(ByteArray(1100) { ' '.code.toByte() } + alpha) }
        try {
            engine.import(Uri.fromFile(late), 1012)
            fail("\"%PDF-\" so far into the file doesn't make it a PDF")
        } catch (e: java.io.IOException) {
            assertEquals("This file is not a PDF", e.message)
        }
        assertFalse("The copy should be removed", File(context.cacheDir, "pdf-inputs/1012.pdf").exists())
    }

    /**
     * A damaged PDF whose page tree says it has five pages when it has three, miscounts them inside
     * too, leaves out a page's type and leads back into itself: it has the three pages viewers show,
     * in order, for Android's renderer, which draws the previews, as for a tool that finds its pages
     * by number. With no /ID, the mended copy gets a random one, not the one PDFBox would make from
     * the time it was saved (an MD5 of it), which Document info would then keep.
     */
    @Test fun aDamagedPageTreeIsMended() {
        val damaged = File(context.cacheDir, "damaged_tree.pdf")
        PDDocument().use { doc ->
            val pages = PAGE_WORDS.take(3).map { word -> PDPage(PDRectangle.A4).also { doc.addPage(it); writeText(doc, it, "PAGE $word") } }
            val root = doc.pages.cosObject
            fun node(count: Int, vararg held: PDPage) = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.PAGES)
                setItem(COSName.PARENT, root)
                setItem(COSName.KIDS, COSArray().apply { held.forEach { add(it.cosObject) } })
                setInt(COSName.COUNT, count)
                held.forEach { it.cosObject.setItem(COSName.PARENT, this) }
            }
            // Pages 1 and 2 under a node that says it holds one, page 3 under one that says two.
            root.setItem(COSName.KIDS, COSArray().apply { add(node(1, pages[0], pages[1])); add(node(2, pages[2])); add(root) })
            root.setInt(COSName.COUNT, 5)
            pages[1].cosObject.removeItem(COSName.TYPE)
            // PDFBox always writes an /ID: this one, cut out below.
            val zeros = COSString(ByteArray(16)).apply { setForceHexForm(true) }
            doc.document.trailer.setItem(COSName.ID, COSArray().apply { add(zeros); add(zeros) })
            doc.save(damaged)
        }
        // The trailer comes after the xref table: nothing it points to moves.
        val written = String(damaged.readBytes(), Charsets.ISO_8859_1)
        val cut = Regex("""/ID\s*\[\s*<0{32}>\s*<0{32}>\s*]""").find(written, written.lastIndexOf("trailer")) ?: throw AssertionError("No /ID in the trailer")
        damaged.writeBytes(written.removeRange(cut.range).toByteArray(Charsets.ISO_8859_1))
        assertNull(PDDocument.load(damaged).use { it.document.trailer.getDictionaryObject(COSName.ID) })
        val before = System.currentTimeMillis()
        val input = engine.import(Uri.fromFile(damaged), 1015)
        val after = System.currentTimeMillis()
        val id = PDDocument.load(input.file).use { doc ->
            val array = doc.document.trailer.getDictionaryObject(COSName.ID) as COSArray
            (0 until array.size()).map { (array.getObject(it) as COSString).bytes }
        }
        assertEquals(listOf(16, 16), id.map { it.size })
        val md5 = MessageDigest.getInstance("MD5")
        val time = (before..after).firstOrNull { ms -> md5.digest(ms.toString().toByteArray(Charsets.ISO_8859_1)).contentEquals(id[0]) }
        assertNull("The /ID is an MD5 of the time, $time", time)
        assertEquals(3, input.pageCount)
        ParcelFileDescriptor.open(input.file, ParcelFileDescriptor.MODE_READ_ONLY).use { assertEquals(3, PdfRenderer(it).use { renderer -> renderer.pageCount }) }
        val left = engine.reorganize(input, emptyList(), pagesOf(input, 0, 2), "damaged_tree").file
        val texts = PDDocument.load(left).use { doc -> (1..doc.numberOfPages).map { n -> PDFTextStripper().apply { startPage = n; endPage = n }.getText(doc).trim() } }
        assertEquals(listOf("PAGE ONE", "PAGE THREE"), texts)
    }

    /**
     * certificate.pdf is alpha.pdf encrypted for a certificate (Adobe.PubSec) instead of a password,
     * made by app/src/androidTest/fixtures/make_certificate_pdf.py. PDFBox needs BouncyCastle for
     * those, which isn't bundled, so the PDF must be refused with a clear error, not a crash.
     */
    @Test fun certificateEncryptedPdfIsRefused() {
        try {
            engine.import(Uri.fromFile(fixture("certificate.pdf")), 1006)
            fail("Certificate-encrypted PDFs should be refused")
        } catch (_: PdfCertificateEncrypted) {
        }
        assertFalse("The copy should be removed", File(context.cacheDir, "pdf-inputs/1006.pdf").exists())
    }

    /**
     * A PDF whose catalog holds arrays nested 300,000 deep, deeper than PDFBox can read (it calls
     * itself for each): refused as a damaged PDF, not a crash.
     */
    @Test fun aPdfNestedTooDeeplyIsRefused() {
        val depth = 300_000
        val pdf = StringBuilder("%PDF-1.4\n")
        val offsets = ArrayList<Int>()
        for (body in listOf(
            "<< /Type /Catalog /Pages 2 0 R /Deep ${"[".repeat(depth)}${"]".repeat(depth)} >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >>",
        )) {
            offsets += pdf.length
            pdf.append("${offsets.size} 0 obj\n$body\nendobj\n")
        }
        val xref = pdf.length
        pdf.append("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        for (offset in offsets) pdf.append("%010d 00000 n \n".format(offset))
        pdf.append("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        val file = File(context.cacheDir, "nested.pdf").apply { writeText(pdf.toString(), Charsets.ISO_8859_1) }
        try {
            engine.import(Uri.fromFile(file), 1013)
            fail("A PDF nested this deep can't be read")
        } catch (e: java.io.IOException) {
            assertTrue("Refused for its nesting: $e", e.cause is StackOverflowError)
        }
        assertFalse("The copy should be removed", File(context.cacheDir, "pdf-inputs/1013.pdf").exists())
    }

    /** Leaving a tool stops a slow import part way, and its partial copy goes. */
    @Test fun importCanBeStoppedPartWay() {
        class Stop : RuntimeException()
        val source = noiseScan("scanned.pdf", lossless = false) // several 64 KB chunks
        var chunks = 0
        try {
            engine.import(Uri.fromFile(source), 1007) { if (++chunks == 3) throw Stop() }
            fail("The import should have been stopped")
        } catch (_: Stop) {
        }
        assertEquals(3, chunks)
        assertFalse("The partial copy should be removed", File(context.cacheDir, "pdf-inputs/1007.pdf").exists())
    }

    /** Hindi mode recognizes Latin text too; the text layer must keep both scripts. */
    @Test fun textLayerKeepsDevanagariAndLatin() = runBlocking {
        assumeTrue("Usugami Lite has no text recognition", BuildConfig.HAS_OCR)
        val blank = blankA4("blank.pdf")
        // A4 page rendered at 2.0 scale: 1190 × 1684 pixels.
        val lines = listOf(
            "भारत India 2024 test@example.com",
            "क्षत्रिय श्री ₹500 Hello, World!",
        ).mapIndexed { index, line -> PdfOcr.Line(0, line, Rect(100, 100 + index * 80, 1000, 150 + index * 80), 1190, 1684) }
        val output = PdfOcr(context).embed(PdfFile(blank, 1, blank.length()), lines)
        assertTrue("The source should be left alone", blank.exists())
        val extracted = text(save(output.file, "ocr_mixed_scripts.pdf"))
        for (expected in listOf("भारत India 2024 test@example.com", "क्षत्रिय श्री ₹500 Hello, World!")) {
            assertTrue("Missing \"$expected\" in \"$extracted\"", extracted.contains(expected))
        }
    }

    /** A line on a tilted photo: the text follows the line's angle and height, not its upright bounds. */
    @Test fun textLayerFollowsTiltedLines() = runBlocking {
        assumeTrue("Usugami Lite has no text recognition", BuildConfig.HAS_OCR)
        val blank = blankA4("tilted.pdf")
        // A 600 × 40 pixel line rising at 30° on the A4 page rendered at 1190 × 1684 pixels. Image y
        // points down, so "along" and "up" have negative y.
        val angle = Math.toRadians(30.0)
        fun at(along: Double, up: Double) = Point(
            (200 + along * cos(angle) - up * sin(angle)).roundToInt(),
            (900 - along * sin(angle) - up * cos(angle)).roundToInt(),
        )
        val corners = listOf(at(0.0, 40.0), at(600.0, 40.0), at(600.0, 0.0), at(0.0, 0.0))
        val bounds = Rect(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y })
        val words = "This line was photographed at an angle"
        val line = PdfOcr.Line(0, words, bounds, 1190, 1684, corners)
        val output = PdfOcr(context).embed(PdfFile(blank, 1, blank.length()), listOf(line))

        val glyphs = glyphs(save(output.file, "ocr_tilted_line.pdf"))
        assertEquals(words, glyphs.joinToString("") { it.unicode })
        val scale = PDRectangle.A4.height / 1684 // points per pixel
        val first = glyphs.first().textMatrix
        val last = glyphs.last().textMatrix
        // Starts at the bottom-left corner...
        assertEquals(200 * scale, first.translateX, 1f)
        assertEquals(PDRectangle.A4.height - 900 * scale, first.translateY, 1f)
        // ...runs at the line's angle, along most of its 600 pixels...
        val dx = last.translateX - first.translateX
        val dy = last.translateY - first.translateY
        assertEquals(30.0, Math.toDegrees(atan2(dy, dx).toDouble()), 1.0)
        assertEquals(30.0, glyphs.first().angle(), 1.0)
        assertTrue("Text should span the line", hypot(dx, dy) in 500 * scale..600 * scale)
        // ...and is as tall as the line (upright bounds would make it about 8 times taller).
        assertEquals(40 * scale * 0.9f, glyphs.first().fontSize, 0.5f)
    }
}
