package io.github.nath_goa.usugami

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import android.system.OsConstants
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import io.github.nath_goa.usugami.data.files.readAtMost
import io.github.nath_goa.usugami.data.read.ReaderDocument
import io.github.nath_goa.usugami.data.tools.DrawnPdf
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfToolsEngine
import io.github.nath_goa.usugami.ui.tools.renderPdfPage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.abs

/** PDFs with Type 1 fonts, which Android 8's renderer can't read, are drawn whole and in their own letters. */
class DrawnPdfDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dir = File(instrumentation.targetContext.cacheDir, "test-drawn").apply { mkdirs() }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    private fun asset(name: String) = File(dir, name).also { it.writeBytes(bytesOf(name)) }

    private fun bytesOf(asset: String) = instrumentation.context.assets.open(asset).use { it.readBytes() }

    /** An object put after a PDF: [body] under [number], [listed] in the table that comes with it or not. */
    private class Added(val number: Int, val body: String, val listed: Boolean = true)

    /**
     * [pdf] with an update after it, written by hand: the objects [added], a cross-reference table that lists
     * them, and a trailer that holds [trailer] too.
     */
    private fun updated(pdf: ByteArray, vararg added: Added, trailer: String = ""): ByteArray {
        val before = String(pdf, Charsets.ISO_8859_1)
        fun last(pattern: String) = Regex(pattern).findAll(before).last().groupValues[1]
        val out = StringBuilder(before).append('\n')
        val table = StringBuilder("xref\n0 1\n0000000000 65535 f \n")
        for (item in added) {
            if (item.listed) table.append("${item.number} 1\n${String.format(Locale.ROOT, "%010d", out.length)} 00000 n \n")
            out.append("${item.number} 0 obj\n${item.body}\nendobj\n")
        }
        val size = maxOf(last("/Size (\\d+)").toInt(), added.maxOf { it.number } + 1)
        val start = out.length
        out.append(table).append("trailer\n<</Size $size/Root ${last("/Root (\\d+ \\d+ R)")}/Prev ${last("startxref\\s+(\\d+)")}$trailer>>\n")
        return out.append("startxref\n$start\n%%EOF\n").toString().toByteArray(Charsets.ISO_8859_1)
    }

    /** [pdf] with a catalog that names object 9999, which isn't there, and with the objects [added]. */
    private fun dangling(pdf: ByteArray, vararg added: Added): ByteArray {
        val (number, entries) = checkNotNull(Regex("(\\d+) 0 obj\\s*<<([^<>]*/Type ?/Catalog.*?)>>\\s*endobj", RegexOption.DOT_MATCHES_ALL).find(String(pdf, Charsets.ISO_8859_1))).destructured
        return updated(pdf, Added(number.toInt(), "<<$entries/Usugami 9999 0 R>>"), *added).also { bytes ->
            PDDocument.load(bytes).use { assertTrue(it.documentCatalog.cosObject.getItem(COSName.getPDFName("Usugami")) is COSObject) }
        }
    }

    /** Whether Android's renderer draws Type 1 fonts itself, so no copy is made. */
    private fun rendererReadsType1() = ink(drawn(ParcelFileDescriptor.open(asset("inter-type1.pdf"), ParcelFileDescriptor.MODE_READ_ONLY))) > 0

    /**
     * [pdf] under [name] is drawn as [asset] is, with as many pages as PDFBox finds in it, and from a copy where
     * the renderer can't read its fonts: the fonts put after the PDF as it is ([added]), or all written anew.
     */
    private fun assertDrawnAs(asset: String, name: String, pdf: ByteArray, added: Boolean) {
        val file = File(dir, name).apply { writeBytes(pdf) }
        val copied = !rendererReadsType1()
        assertEquals("$name: a copy is made", copied, DrawnPdf.open(file).use { it.statSize } != file.length())
        if (copied) assertEquals("$name: the fonts are put after it", added, startsWith(DrawnPdf.open(file).use(::bytes), pdf))
        val pages = PDDocument.load(file).use { it.numberOfPages }
        assertEquals("$name: pages", pages, DrawnPdf.open(file).use { PdfRenderer(it).use { renderer -> renderer.pageCount } })
        val own = drawn(DrawnPdf.open(asset(asset)))
        assertTrue("$asset shows its letters", ink(own) > 500)
        assertArrayEquals("$name is drawn as $asset", pixels(own), pixels(drawn(DrawnPdf.open(file))))
    }

    /** All of [descriptor], read by position: one of the same file reads on from where the others are. */
    private fun bytes(descriptor: ParcelFileDescriptor): ByteArray {
        val all = ByteBuffer.allocate(descriptor.statSize.toInt())
        val channel = FileInputStream(descriptor.fileDescriptor).channel
        while (all.hasRemaining() && channel.read(all, all.position().toLong()) > 0) Unit
        assertEquals("All is read", 0, all.remaining())
        return all.array()
    }

    private fun startsWith(copy: ByteArray, pdf: ByteArray) = copy.size > pdf.size && copy.copyOf(pdf.size).contentEquals(pdf)

    /** What Linux counts as [name] for this thread alone. */
    private fun counted(name: String) = File("/proc/self/task/${Process.myTid()}/io").readLines().first { it.startsWith("$name:") }.substringAfter(':').trim().toLong()

    /** Page [index] as Android's renderer itself draws it from [descriptor], on white. */
    private fun drawn(descriptor: ParcelFileDescriptor, index: Int = 0): Bitmap = descriptor.use {
        PdfRenderer(it).use { renderer ->
            renderer.openPage(index).use { page ->
                Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888).also { bitmap ->
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

    private fun ink(bitmap: Bitmap) = count(bitmap) { it != Color.WHITE }

    @Test fun aPageInType1FontsShowsItsLettersInAPreview() {
        // One with a matrix and an encoding of its own, and one as LibreOffice writes it.
        for (name in listOf("inter-type1.pdf", "libreoffice-type1-v1.pdf")) {
            val file = asset(name)
            val image = checkNotNull(renderPdfPage(PdfInput(1, file.path, name, 1), 0, 1200)) { "$name can't be drawn" }
            val pixels = IntArray(image.width * image.height).also(image::readPixels)
            assertTrue("$name shows its letters", pixels.count { it != Color.WHITE } > 500)
        }
    }

    /**
     * The copy made for Android 8, on any phone: its letters are where the PDF's own are, and as black.
     * Where the renderer draws Type 1 fonts, the PDF itself is what it is held against.
     */
    @Test fun theCopyForAndroid8LooksAsThePdfDoes() {
        for (name in listOf("inter-type1.pdf", "libreoffice-type1-v1.pdf")) {
            val file = asset(name)
            val copy = drawn(checkNotNull(DrawnPdf.converted { PDDocument.load(file, it) }) { "$name has a Type 1 font" })
            val own = drawn(DrawnPdf.open(file))
            assertEquals(own.width to own.height, copy.width to copy.height)
            assertTrue("$name shows its letters", ink(copy) > 500)
            val before = pixels(own)
            val after = pixels(copy)
            // An edge may fall a shade lighter or darker; nothing is there in one and not in the other.
            val off = before.indices.count { abs(Color.green(before[it]) - Color.green(after[it])) > 96 }
            assertTrue("$name: $off pixels differ, of ${ink(own)}", off * 100 <= ink(own))
        }
    }

    @Test fun onlyARendererThatCantReadTheFontGetsACopy() {
        val file = asset("inter-type1.pdf")
        assertEquals(rendererReadsType1(), DrawnPdf.open(file).use { it.statSize } == file.length())
    }

    /** The reading for the copy serves for the page sizes too. With the copy kept, only the sizes are read. */
    @Test fun theReaderGetsThePageSizesAndTheCopyFromOneReading() {
        val pdf = bytesOf("inter-type1.pdf")
        val file = File(dir, "read-once.pdf").apply { writeBytes(pdf) }
        assertTrue(file.setLastModified(System.currentTimeMillis() - 10_000))
        val copied = !rendererReadsType1()
        var loads = 0
        var reads = 0
        fun open() = DrawnPdf.open(
            file, "",
            load = { loads++; PDDocument.load(file) },
            read = { reads++; it.numberOfPages },
        )

        val (pages, first) = open()
        val shown = first.use {
            assertEquals(1, pages)
            assertEquals(if (copied) 0 else 1, loads)
            assertEquals(1, reads)
            assertTrue("The page shows its letters", ink(drawn(it.dup())) > 500)
            bytes(it)
        }
        if (copied) assertTrue("A copy is made", startsWith(shown, pdf)) else assertArrayEquals(pdf, shown)

        val (again, second) = open()
        assertArrayEquals("The same PDF is drawn again", shown, second.use(::bytes))
        assertEquals(pages, again)
        assertEquals(if (copied) 1 else 2, loads)
        assertEquals(2, reads)

        // Under another name, so the reader has no copy kept for it.
        val other = File(dir, "shown-pages.pdf").apply { writeBytes(pdf) }
        val input = PdfInput(1, other.path, other.name, pages)
        val engine = PdfToolsEngine(instrumentation.targetContext)
        val (sizes, descriptor) = engine.shownPages(input)
        assertTrue("The reader shows the letters", ink(drawn(descriptor)) > 500)
        assertEquals(engine.shownPageSizes(input), sizes)
    }

    /** Not from the copy of what was there before, though the length is the same and so is the second. */
    @Test fun aPdfWrittenAnewInItsPlaceIsDrawnAnew() {
        fun wide(width: Float) = PDDocument.load(asset("inter-type1.pdf")).use { doc ->
            doc.getPage(0).run {
                mediaBox = PDRectangle(width, 300f)
                cropBox = mediaBox
            }
            ByteArrayOutputStream().also(doc::save).toByteArray()
        }
        fun width(file: File) = DrawnPdf.open(file).use { PdfRenderer(it).use { renderer -> renderer.openPage(0).use { page -> page.width } } }
        val first = wide(300f)
        val second = wide(400f)
        assertEquals(first.size, second.size)
        val file = File(dir, "again.pdf")
        // What is done once a run is done here, not between the two.
        width(asset("inter-type1.pdf"))
        // Both are written within one second, all that some of Android 8's calls tell of a file's time.
        Thread.sleep(1_050 - System.currentTimeMillis() % 1_000)
        file.writeBytes(first)
        assertEquals(300, width(file))
        file.writeBytes(second)
        assertEquals(400, width(file))
    }

    /** Each time it is asked for: Android reads it again for the paper after the preview, and for another paper size. */
    @Test fun aPrintedPageInType1FontsShowsItsLettersToo() {
        val file = asset("inter-type1.pdf")
        val shown = ink(drawn(DrawnPdf.open(file)))
        assertTrue("The page shows its letters", shown > 500)
        repeat(2) {
            for (printed in listOf(DrawnPdf.stream(file), DrawnPdf.stream { file.inputStream() })) {
                val given = File(dir, "printed.pdf").apply { outputStream().use { out -> printed.use { it.copyTo(out) } } }
                assertEquals(shown, ink(drawn(ParcelFileDescriptor.open(given, ParcelFileDescriptor.MODE_READ_ONLY))))
            }
        }
    }

    /** [print] makes no copy of a PDF of [size] bytes: what it writes tells, where two copies can be the same byte for byte. */
    private fun assertNoCopyWritten(size: Int, print: () -> Unit) {
        val before = counted("wchar")
        print()
        val written = counted("wchar") - before
        assertTrue("$written bytes written to print a PDF of $size bytes", written < size / 2)
    }

    /** Without another copy; each print from the start, and on from its place when a page is drawn meanwhile. */
    @Test fun aPdfIsPrintedFromTheCopyKeptForDrawing() {
        val pdf = bytesOf("libreoffice-type1-v1.pdf")
        val file = File(dir, "print-kept.pdf").apply { writeBytes(pdf) }
        assertTrue(file.setLastModified(System.currentTimeMillis() - 10_000))
        val copied = !rendererReadsType1()
        DrawnPdf.open(file).use { kept ->
            val shown = bytes(kept)
            if (copied) assertFalse("A copy is made", shown.contentEquals(pdf)) else assertArrayEquals(pdf, shown)

            assertNoCopyWritten(pdf.size) {
                repeat(2) { assertArrayEquals(shown, DrawnPdf.stream(file).use { it.readBytes() }) }
                val third = DrawnPdf.stream(file)
                third.use { input ->
                    val first = readAtMost(input, shown.size / 2)
                    assertEquals(shown.size / 2, first.size)
                    assertTrue("The page shows its letters", ink(drawn(kept.dup())) > 500)
                    // Put the shared position away from the middle, wherever the renderer left it.
                    Os.lseek(kept.fileDescriptor, 0L, OsConstants.SEEK_SET)
                    assertArrayEquals(shown, first + input.readBytes())
                    assertEquals(0, input.read(first, 0, 0))
                    assertEquals(-1, input.read())
                }
                third.close()
            }
        }
    }

    /** Also one just written, whose copy isn't kept by its path; and once the reader has closed it. */
    @Test fun theReaderPrintsFromTheCopyItDrawsFrom() {
        val pdf = bytesOf("inter-type1.pdf")
        val file = File(dir, "print-reader.pdf").apply { writeBytes(pdf) }
        val sizes = PdfToolsEngine(instrumentation.targetContext).shownPageSizes(PdfInput(1, file.path, file.name, 1))
        val copied = !rendererReadsType1()
        // Written later than any print reads it: no copy kept by its path is relied on.
        assertTrue(file.setLastModified(System.currentTimeMillis() + 60_000))
        val descriptor = DrawnPdf.open(file)
        val fd = descriptor.fileDescriptor
        descriptor.dup().use { kept ->
            val document = ReaderDocument.open(file, sizes, descriptor) { PDDocument.load(file) }
            try {
                val shown = bytes(kept)
                val expected = if (copied) {
                    assertTrue("A copy is made", startsWith(shown, pdf))
                    shown
                } else {
                    assertArrayEquals(pdf, shown)
                    // Another PDF in its place tells whether print opens it by its path.
                    assertTrue(file.delete())
                    val other = bytesOf("libreoffice-type1-v1.pdf")
                    file.writeBytes(other)
                    other
                }
                assertNoCopyWritten(file.length().toInt()) {
                    repeat(2) { assertArrayEquals(expected, document.stream().use { it.readBytes() }) }
                }
            } finally {
                document.close()
            }

            // A page asked for after close waits its turn on the same drawing thread.
            assertNull(runBlocking { document.page(0, 1, 1) })
            assertFalse("The renderer's descriptor is closed", fd.valid())
            val printed = File(dir, "print-closed.pdf").apply { writeBytes(document.stream().use { it.readBytes() }) }
            assertTrue("The printed page shows its letters", ink(drawn(ParcelFileDescriptor.open(printed, ParcelFileDescriptor.MODE_READ_ONLY))) > 500)
        }
    }

    /** Not number by number, as PDFBox gives it: a book of a few hundred pages is over a million of them, and seconds. */
    @Test fun theCopyIsWrittenInLargePieces() {
        val file = asset("inter-type1.pdf")
        val before = counted("syscw")
        val size = checkNotNull(DrawnPdf.converted { PDDocument.load(file, it) }).use { it.statSize }
        val made = counted("syscw") - before
        assertTrue("$made writes for $size bytes", made in 1..size / 512)
    }

    /** As it is, and as before there were copies, rather than not at all. */
    @Test fun aPdfThereIsNoRoomToCopyIsPrintedAsItIs() {
        val file = asset("inter-type1.pdf")
        val full = object : InputStream() {
            override fun read(): Int = throw IOException("write failed: ENOSPC (No space left on device)")
        }
        var asked = 0
        val printed = DrawnPdf.stream {
            // From Android 9 on no copy is made, so what is asked for first is what is printed.
            if (asked++ == 0 && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) SequenceInputStream(file.inputStream(), full) else file.inputStream()
        }
        assertArrayEquals(file.readBytes(), printed.use { it.readBytes() })
    }

    /** With a cross-reference table, and with a stream in its place and objects in others. Held against the copy written whole. */
    @Test fun theFontsArePutAfterThePdfAsItIs() {
        assumeFalse("No copy is made", rendererReadsType1())
        for (name in listOf("inter-type1.pdf", "cairo-type1-v1.pdf")) {
            val file = File(dir, "after-$name").apply { writeBytes(bytesOf(name)) }
            assertTrue("$name is in the copy as it is", startsWith(DrawnPdf.open(file).use(::bytes), file.readBytes()))
            val pages = PDDocument.load(file).use { it.numberOfPages }
            assertEquals("$name: pages", pages, DrawnPdf.open(file).use { PdfRenderer(it).use { renderer -> renderer.pageCount } })
            for (page in 0 until pages) {
                val whole = drawn(checkNotNull(DrawnPdf.converted { PDDocument.load(file, it) }), page)
                assertTrue("$name shows its letters on page $page", ink(whole) > 500)
                assertArrayEquals("$name, page $page", pixels(whole), pixels(drawn(DrawnPdf.open(file), page)))
            }
        }
    }

    /** The font is then the object that changed, as what is written inside it has no number of its own. */
    @Test fun aFontWithItsDescriptionInsideShowsItsLetters() {
        val pdf = bytesOf("inter-type1.pdf")
        val before = String(pdf, Charsets.ISO_8859_1)
        fun body(number: Int) = before.substringAfter("\n$number 0 obj\n").substringBefore("\nendobj")
        val font = body(11).replace("9 0 R", body(9))
        assertTrue("The description is inside the font", "/FontFile 7 0 R" in font)
        assertDrawnAs("inter-type1.pdf", "inside.pdf", updated(pdf, Added(11, font)), added = true)
    }

    /** As papers made with LaTeX often do: it is allowed, and means that nothing is there. */
    @Test fun aPdfThatNamesAnObjectItLacksShowsItsLetters() {
        val once = dangling(bytesOf("inter-type1.pdf"))
        assertDrawnAs("inter-type1.pdf", "dangling.pdf", once, added = true)
        assertDrawnAs("inter-type1.pdf", "dangling-again.pdf", dangling(once), added = true)
    }

    /** The object would otherwise come to mean a font, or a part of one. */
    @Test fun whatIsPutAfterAPdfHasNoNumberThePdfNames() {
        assumeFalse("No copy is made", rendererReadsType1())
        val pdf = dangling(bytesOf("inter-type1.pdf"))
        val file = File(dir, "numbers.pdf").apply { writeBytes(pdf) }
        val copy = DrawnPdf.open(file).use(::bytes)
        assertTrue("The PDF is in the copy as it is", startsWith(copy, pdf))
        val put = Regex("(\\d+) 0 obj").findAll(String(copy, pdf.size, copy.size - pdf.size, Charsets.ISO_8859_1)).map { it.groupValues[1].toInt() }.toList()
        // The font's description keeps its number, 9; the PDF's own numbers go up to 17.
        assertEquals("Put after it: $put", setOf(9, 10_000), put.toSet())
    }

    /** A search for it goes through the whole file, also through what nothing in the PDF names. */
    @Test fun anObjectAPdfLacksIsNotSearchedFor() {
        val unnamed = Added(12, "<</Length $UNNAMED>>\nstream\n${"0".repeat(UNNAMED)}\nendstream")
        val file = File(dir, "unnamed.pdf").apply { writeBytes(dangling(bytesOf("alpha.pdf"), unnamed)) }
        // What is done once a run is done here.
        val copied = !rendererReadsType1()
        DrawnPdf.open(asset("alpha.pdf")).close()
        val before = counted("rchar")
        DrawnPdf.open(file).close()
        val read = counted("rchar") - before
        assertTrue("$read bytes read of ${file.length()}", read < UNNAMED / 2)
        if (copied) assertTrue("The PDF is read for its fonts: $read bytes", read > bytesOf("alpha.pdf").size)
    }

    /** They are read with PDFBox's mending, or can't be added to. */
    @Test fun aPdfThatIsNotAsItShouldBeShowsItsLettersToo() {
        val inter = bytesOf("inter-type1.pdf")
        val cairo = bytesOf("cairo-type1-v1.pdf")
        assertDrawnAs("inter-type1.pdf", "junk-before.pdf", "junk\n".toByteArray() + inter, added = false)
        assertDrawnAs("cairo-type1-v1.pdf", "line-before.pdf", "\n".toByteArray() + cairo, added = false)
        // A table after a cross-reference stream.
        assertDrawnAs("cairo-type1-v1.pdf", "two-kinds.pdf", updated(cairo, Added(40, "(Usugami)")), added = false)
        val id = updated(inter, Added(18, "<1C42645217C949C6F38A17AFB426FEE1>"), Added(19, "<1C42645217C949C6F38A17AFB426FEE1>"), trailer = "/ID [18 0 R 19 0 R]")
        assertDrawnAs("inter-type1.pdf", "id-elsewhere.pdf", id, added = false)
    }

    /** The font's description, which the renderer finds by its number alone. */
    @Test fun aFontListedUnderAnotherGenerationShowsItsLetters() {
        val pdf = String(bytesOf("inter-type1.pdf"), Charsets.ISO_8859_1)
        // Where the table says object 9 is.
        val entry = String.format(Locale.ROOT, "%010d ", pdf.indexOf("\n9 0 obj") + 1)
        assertTrue("The table lists the font's description", "${entry}00000 n" in pdf)
        assertDrawnAs("inter-type1.pdf", "generation.pdf", pdf.replace("${entry}00000 n", "${entry}00001 n").toByteArray(Charsets.ISO_8859_1), added = false)
    }

    /** PDFBox finds it, and the copy has it. */
    @Test fun aPageTheTableDoesNotListIsInTheCopy() {
        assumeFalse("No copy is made", rendererReadsType1())
        val pages = Added(6, "<</Type/Pages/Resources 13 0 R/Kids[1 0 R 18 0 R]/Count 2>>")
        val page = Added(18, "<</Type/Page/Parent 6 0 R/Resources 13 0 R/MediaBox[0 0 595.303937007874 841.889763779528]/Contents 2 0 R>>", listed = false)
        val name = "unlisted-page.pdf"
        assertDrawnAs("inter-type1.pdf", name, updated(bytesOf("inter-type1.pdf"), pages, page), added = false)
        assertTrue("The second page shows its letters", ink(drawn(DrawnPdf.open(File(dir, name)), 1)) > 500)
    }

    @Test fun aPdfWithoutType1FontsIsDrawnAsItIs() {
        val file = asset("alpha.pdf")
        assertNull(DrawnPdf.converted { PDDocument.load(file, it) })
        assertArrayEquals(file.readBytes(), DrawnPdf.stream(file).use { it.readBytes() })
        assertArrayEquals(file.readBytes(), DrawnPdf.stream { file.inputStream() }.use { it.readBytes() })
        assertTrue("No copy is left behind", instrumentation.targetContext.cacheDir.listFiles().orEmpty().none { it.name.startsWith("drawn") })
    }

    private companion object {
        /** How long the stream is that nothing in its PDF names. */
        const val UNNAMED = 1_000_000
    }
}
