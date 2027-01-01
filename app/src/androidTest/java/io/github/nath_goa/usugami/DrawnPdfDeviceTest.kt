package io.github.nath_goa.usugami

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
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

    /** An object put after a PDF under [number] and [generation], [listed] in the table that comes with it or not. */
    private class Added(val number: Int, val body: String, val listed: Boolean = true, val generation: Int = 0)

    /**
     * [pdf] with an update after it, written by hand: the objects [added], a cross-reference table that lists
     * them with any [extra] subsections, and a trailer that holds [trailer] too.
     */
    private fun updated(pdf: ByteArray, vararg added: Added, trailer: String = "", extra: String = ""): ByteArray {
        val before = String(pdf, Charsets.ISO_8859_1)
        fun last(pattern: String) = Regex(pattern).findAll(before).last().groupValues[1]
        val out = StringBuilder(before).append('\n')
        val table = StringBuilder("xref\n0 1\n0000000000 65535 f \n")
        for (item in added) {
            if (item.listed) table.append("${item.number} 1\n${String.format(Locale.ROOT, "%010d %05d", out.length, item.generation)} n \n")
            out.append("${item.number} ${item.generation} obj\n${item.body}\nendobj\n")
        }
        table.append(extra)
        val size = if ("/Size " in trailer) "" else "/Size " + maxOf(last("/Size (\\d+)").toInt(), added.maxOfOrNull { it.number + 1 } ?: 0)
        val start = out.length
        out.append(table).append("trailer\n<<$size/Root ${last("/Root (\\d+ \\d+ R)")}/Prev ${last("startxref\\s+(\\d+)")}$trailer>>\n")
        return out.append("startxref\n$start\n%%EOF\n").toString().toByteArray(Charsets.ISO_8859_1)
    }

    /** [pdf] with a catalog that names object [missing], which isn't there, and with the objects [added]. */
    private fun dangling(pdf: ByteArray, vararg added: Added, missing: Int = 9999): ByteArray {
        val (number, entries) = checkNotNull(Regex("(\\d+) 0 obj\\s*<<([^<>]*/Type ?/Catalog.*?)>>\\s*endobj", RegexOption.DOT_MATCHES_ALL).find(String(pdf, Charsets.ISO_8859_1))).destructured
        return updated(pdf, Added(number.toInt(), "<<$entries/Usugami $missing 0 R>>"), *added).also { bytes ->
            PDDocument.load(bytes).use { assertTrue(it.documentCatalog.cosObject.getItem(COSName.getPDFName("Usugami")) is COSObject) }
        }
    }

    /** Whether Android's renderer draws Type 1 fonts itself, so no copy is made. */
    private fun rendererReadsType1() = ink(drawn(ParcelFileDescriptor.open(asset("inter-type1.pdf"), ParcelFileDescriptor.MODE_READ_ONLY))) > 0

    /**
     * [pdf] under [name] is drawn as [asset] is, with as many pages as PDFBox finds in it, and from a copy where
     * the renderer can't read its fonts: the fonts put after the PDF as it is ([added]), or all written anew.
     * Where only the copy can be relied on to open and draw as the asset does, [mended] says which reading
     * it is made from. There the renderer is given only the copy.
     */
    private fun assertDrawnAs(asset: String, name: String, pdf: ByteArray, added: Boolean, mended: Boolean? = null) {
        val file = File(dir, name).apply { writeBytes(pdf) }
        val copied = !rendererReadsType1()
        var loaded = false
        val descriptor = if (!copied || mended == null) DrawnPdf.open(file) else DrawnPdf.open(
            file, "",
            load = { loaded = true; PDDocument.load(file) },
            read = {},
        ).second
        descriptor.use {
            val shown = bytes(it)
            if (copied) {
                assertFalse("$name: a copy is made", shown.contentEquals(pdf))
                assertEquals("$name: the fonts are put after it", added, startsWith(shown, pdf))
                if (mended != null) assertEquals("$name: PDFBox mends it", mended, loaded)
            } else {
                assertArrayEquals(name, pdf, shown)
                if (mended != null) return
            }
            val pages = PDDocument.load(file).use { doc -> doc.numberOfPages }
            assertEquals("$name: pages", pages, it.dup().use { copy -> PdfRenderer(copy).use { renderer -> renderer.pageCount } })
            val original = File(dir, "own-$name").apply { writeBytes(bytesOf(asset)) }
            val own = drawn(DrawnPdf.open(original))
            assertTrue("$asset shows its letters", ink(own) > 500)
            assertArrayEquals("$name is drawn as $asset", pixels(own), pixels(drawn(it.dup())))
        }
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

    /** The renderer has taken the descriptor by the time the reader goes through the page sizes. */
    @Test fun theReaderClosesTheDescriptorWhenItRunsOutOfMemoryOpeningAPdf() {
        val file = File(dir, "reader-memory.pdf").apply { writeBytes(bytesOf("inter-type1.pdf")) }
        val failure = OutOfMemoryError()
        val sizes = object : AbstractList<Pair<Float, Float>>() {
            override val size = 1
            override fun get(index: Int): Pair<Float, Float> = throw failure
        }
        val descriptor = DrawnPdf.open(file)
        val fd = descriptor.fileDescriptor
        val thrown = assertThrows(OutOfMemoryError::class.java) {
            ReaderDocument.open(file, sizes, descriptor) { PDDocument.load(file) }
        }
        assertSame(failure, thrown)
        assertFalse("The renderer's descriptor is closed", fd.valid())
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

    /** Drawing keeps the failed attempt for the other thumbnails. For paper the copy may yet be made. */
    @Test fun aPdfThatCouldNotBeCopiedForDrawingIsTriedAgainForPrint() {
        val pdf = bytesOf("inter-type1.pdf")
        val copied = !rendererReadsType1()
        // PDFBox refuses a file in place of its scratch folder. Leave the app's own folder alone.
        File(dir, "pdfbox").writeText("")
        val temp = System.getProperty("java.io.tmpdir")!!
        val files = listOf("print-again.pdf", "reader-print-again.pdf").map { name ->
            File(dir, name).apply {
                writeBytes(pdf)
                assertTrue(setLastModified(System.currentTimeMillis() - 10_000))
            }
        }
        try {
            System.setProperty("java.io.tmpdir", dir.absolutePath)
            for (file in files) assertArrayEquals(pdf, DrawnPdf.open(file).use(::bytes))
        } finally {
            System.setProperty("java.io.tmpdir", temp)
        }
        for ((index, file) in files.withIndex()) {
            assertArrayEquals("Drawing keeps the PDF as it is", pdf, DrawnPdf.open(file).use(::bytes))
            // The reader draws such a PDF as it is, and goes on to after a print: it has nothing else to give.
            fun print() = if (index == 0) DrawnPdf.stream(file) else DrawnPdf.stream(file) { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }
            val printed = print().use { it.readBytes() }
            if (copied) assertTrue("${file.name}: a copy is made for paper", startsWith(printed, pdf)) else assertArrayEquals(pdf, printed)
            assertArrayEquals("${file.name}: the next print is the same", printed, print().use { it.readBytes() })
            assertArrayEquals("What was printed is kept for drawing", printed, DrawnPdf.open(file).use(::bytes))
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
                    assertThrows(IndexOutOfBoundsException::class.java) { input.read(first, first.size, 1) }
                    assertEquals(-1, input.read())
                }
                third.close()
                assertThrows(IOException::class.java) { third.read() }
                DrawnPdf.stream(file).use { assertEquals(shown[0].toInt() and 0xff, it.read()) }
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
        val file = File(dir, "print-full.pdf").apply { writeBytes(bytesOf("inter-type1.pdf")) }
        val full = object : InputStream() {
            override fun read(): Int = throw IOException("write failed: ENOSPC (No space left on device)", ErrnoException("write", OsConstants.ENOSPC))
        }
        val triesCopy = Build.VERSION.SDK_INT < Build.VERSION_CODES.P
        var asked = 0
        val printed = DrawnPdf.stream {
            // Only the first reading for a copy fails. A reading with PDFBox's mending would make one.
            asked++
            if (triesCopy && asked == 1) SequenceInputStream(file.inputStream(), full) else file.inputStream()
        }
        assertArrayEquals(file.readBytes(), printed.use { it.readBytes() })
        assertEquals(if (triesCopy) 2 else 1, asked)
    }

    /** PDFBox tells what it found in place of `endobj`, here the word a full storage is known by. */
    @Test fun aPdfWithTheWordForAFullStorageInItIsOpened() {
        val inter = String(bytesOf("inter-type1.pdf"), Charsets.ISO_8859_1)
        val end = inter.indexOf("endobj", inter.indexOf("\n9 0 obj"))
        val pdf = inter.replaceRange(end, end + "endobj".length, "ENOSPC")
        assertDrawnAs("inter-type1.pdf", "word.pdf", pdf.toByteArray(Charsets.ISO_8859_1), added = false, mended = true)
    }

    /** Where PDFBox can't read the font, it gives the name of the filter in what it says of the failure. */
    @Test fun aFontFilterNamedEnospcLeavesThePdfAsItIs() {
        val inter = String(bytesOf("inter-type1.pdf"), Charsets.ISO_8859_1)
        val filter = "/Filter/FlateDecode"
        val at = inter.indexOf("$filter/Length1")
        assertTrue("The font file has a filter", at >= 0)
        val pdf = inter.replaceRange(at, at + filter.length, "/Filter /ENOSPC".padEnd(filter.length)).toByteArray(Charsets.ISO_8859_1)
        val file = File(dir, "font-filter.pdf").apply { writeBytes(pdf) }
        assertArrayEquals(pdf, DrawnPdf.open(file).use(::bytes))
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

    /** The numbers written after [pdf], including that of the font's description, which keeps its own. */
    private fun putAfter(pdf: ByteArray, copy: ByteArray): Set<Int> {
        assertTrue("The PDF is in the copy as it is", startsWith(copy, pdf))
        val after = String(copy, pdf.size, copy.size - pdf.size, Charsets.ISO_8859_1)
        return Regex("(\\d+) 0 obj").findAll(after).map { it.groupValues[1].toInt() }.toSet()
    }

    /** The object would otherwise come to mean a font, or a part of one. */
    @Test fun whatIsPutAfterAPdfHasNoNumberThePdfNames() {
        assumeFalse("No copy is made", rendererReadsType1())
        val pdf = dangling(bytesOf("inter-type1.pdf"))
        val file = File(dir, "numbers.pdf").apply { writeBytes(pdf) }
        val put = putAfter(pdf, DrawnPdf.open(file).use(::bytes))
        // The font's description keeps its number, 9; the PDF's own numbers go up to 17.
        assertEquals("Put after it: $put", setOf(9, 10_000), put)
    }

    /** The last trailer gives /Size as 5000 though the table lists nothing above 18. */
    @Test fun whatIsPutAfterAPdfCountsFromItsLastSize() {
        val pdf = updated(bytesOf("inter-type1.pdf"), Added(18, "(Usugami)"), trailer = "/Size 5000")
        val file = File(dir, "last-size.pdf").apply { writeBytes(pdf) }
        val copy = DrawnPdf.open(file).use(::bytes)
        if (rendererReadsType1()) {
            assertArrayEquals(pdf, copy)
        } else {
            val put = putAfter(pdf, copy)
            val programs = put - 9
            assertTrue("Put after it: $put", 9 in put && programs.isNotEmpty() && programs.all { it >= 5000 })
        }
    }

    /** Even a number the PDF only names can leave too few of the numbers Android 8 reads. */
    @Test fun aPdfThatNamesObjectOneMillionIsWrittenWhole() {
        val pdf = dangling(bytesOf("inter-type1.pdf"), missing = 1_000_000)
        assertDrawnAs("inter-type1.pdf", "million.pdf", pdf, added = false, mended = false)
    }

    /** A search reads even a stream the PDF never names. Where every object is listed there is no search. */
    @Test fun onlyAPdfThatNamesAnUnlistedObjectIsSearched() {
        val alpha = bytesOf("alpha.pdf")
        val unnamed = Added(12, "<</Length $UNNAMED>>\nstream\n${"0".repeat(UNNAMED)}\nendstream")
        fun read(name: String, pdf: ByteArray): Long {
            val file = File(dir, name).apply { writeBytes(pdf) }
            val before = counted("rchar")
            DrawnPdf.open(file).close()
            return counted("rchar") - before
        }
        // What is done once a run is done here.
        val copied = !rendererReadsType1()
        DrawnPdf.open(asset("alpha.pdf")).close()
        val listed = read("unnamed.pdf", updated(alpha, unnamed))
        assertTrue("$listed bytes read with every object listed", listed < UNNAMED / 2)
        if (copied) assertTrue("The PDF is read for its fonts: $listed bytes", listed > alpha.size)
        val missing = read("search.pdf", dangling(alpha, unnamed))
        assertTrue("$missing bytes read with a number missing", missing < UNNAMED + UNNAMED / 2)
        assertEquals("The whole file is read only for the copy", copied, missing >= UNNAMED)
    }

    /** The renderer is given a copy that needs no password, even where the PDF itself does. */
    @Test fun theCopyOfALockedPdfShowsItsLettersWithoutAPassword() {
        val inter = bytesOf("inter-type1.pdf")
        val copied = !rendererReadsType1()
        for ((name, password) in listOf("owner-only.pdf" to "", "user-password.pdf" to "user")) {
            val file = File(dir, name)
            PDDocument.load(inter).use { doc ->
                doc.protect(StandardProtectionPolicy("owner", password, AccessPermission()).apply { encryptionKeyLength = 128 })
                doc.save(file)
            }
            val locked = file.readBytes()
            val descriptor = if (password.isEmpty()) DrawnPdf.open(file) else DrawnPdf.open(
                file, password,
                load = { PDDocument.load(file, password) },
                read = { assertTrue(it.isEncrypted) },
            ).second
            descriptor.use {
                val shown = bytes(it)
                if (copied) {
                    assertFalse("$name: a copy is made", shown.contentEquals(locked))
                    assertFalse("$name: written whole", startsWith(shown, locked))
                    PDDocument.load(shown).use { doc ->
                        assertFalse("$name: the copy isn't locked", doc.isEncrypted)
                        assertEquals(1, doc.numberOfPages)
                    }
                    assertTrue("$name shows its letters", ink(drawn(it.dup())) > 500)
                } else {
                    assertArrayEquals(name, locked, shown)
                }
            }
        }
    }

    /** The table points to a cross-reference stream that lists just itself. */
    @Test fun aPdfWithATableAndAStreamInOneSectionIsWrittenWhole() {
        val inter = bytesOf("inter-type1.pdf")
        val offset = inter.size + 1 // The line end that updated puts before the object.
        assertTrue(offset < 65536)
        val entry = String(byteArrayOf(1, (offset shr 8).toByte(), offset.toByte(), 0), Charsets.ISO_8859_1)
        val stream = Added(18, "<</Type /XRef /Size 19 /W [1 2 1] /Index [18 1] /Length 4>>\nstream\n$entry\nendstream", listed = false)
        val pdf = updated(inter, stream, trailer = "/XRefStm $offset")
        assertDrawnAs("inter-type1.pdf", "hybrid.pdf", pdf, added = false, mended = false)
    }

    /** At five bytes apiece the stream holds 40 entries. The renderer would leave out all 41, with the stream's /Type or without. */
    @Test fun aShortCrossReferenceStreamIsWrittenWhole() {
        val cairo = String(bytesOf("cairo-type1-v1.pdf"), Charsets.ISO_8859_1)
        assertTrue("/Size 40" in cairo && "/Type /XRef" in cairo)
        val short = cairo.replace("/Size 40", "/Size 41")
        assertDrawnAs("cairo-type1-v1.pdf", "short-stream.pdf", short.toByteArray(Charsets.ISO_8859_1), added = false, mended = false)
        val untyped = short.replace("/Type /XRef", "/Kind /XRef")
        assertDrawnAs("cairo-type1-v1.pdf", "short-stream-untyped.pdf", untyped.toByteArray(Charsets.ISO_8859_1), added = false, mended = false)
    }

    /** An update of cairo whose cross-reference stream lists itself and one other [number], in /Index order. */
    private fun cairoUpdate(cairo: String, number: Int, kind: Int, value: Int, added: String = "", ownFirst: Boolean = false): ByteArray {
        val prev = cairo.substringAfterLast("startxref\n").substringBefore('\n').toInt()
        val own = maxOf(40, number + 1)
        val start = cairo.length + added.length
        fun entry(type: Int, offset: Int): String {
            assertTrue(offset in 0..65535)
            return String(byteArrayOf(type.toByte(), (offset shr 8).toByte(), offset.toByte(), 0), Charsets.ISO_8859_1)
        }
        val index = if (ownFirst) "$own 1 $number 1" else "$number 1 $own 1"
        val entries = if (ownFirst) entry(1, start) + entry(kind, value) else entry(kind, value) + entry(1, start)
        val stream = "$own 0 obj\n<</Type /XRef /Size ${own + 1} /Root 37 0 R /Info 36 0 R /Prev $prev " +
            "/W [1 2 1] /Index [$index] /Length ${entries.length}>>\nstream\n$entries\nendstream\nendobj\n"
        return "$cairo$added${stream}startxref\n$start\n%%EOF\n".toByteArray(Charsets.ISO_8859_1)
    }

    /** PDFBox's mending finds object 4 at byte 15 and the catalog in object stream 25. */
    @Test fun aPageWhoseContentsAreListedAtByteZeroShowsItsLetters() {
        val cairo = String(bytesOf("cairo-type1-v1.pdf"), Charsets.ISO_8859_1)
        val pdf = cairoUpdate(cairo, number = 4, kind = 1, value = 0)
        assertDrawnAs("cairo-type1-v1.pdf", "zero-offset.pdf", pdf, added = false, mended = true)
    }

    /** The last subsection ends at 5. PDFBox stops before it reads either entry, so the letters stand. */
    @Test fun aPageWithItsContentsListedOutOfOrderShowsItsLetters() {
        val cairo = String(bytesOf("cairo-type1-v1.pdf"), Charsets.ISO_8859_1)
        val square = "100 100 200 200 re f"
        val contents = "4 0 obj\n<</Length ${square.length}>>\nstream\n$square\nendstream\nendobj\n"
        val pdf = cairoUpdate(cairo, number = 4, kind = 1, value = cairo.length, added = contents, ownFirst = true)
        assertDrawnAs("cairo-type1-v1.pdf", "out-of-order.pdf", pdf, added = false, mended = false)
    }

    /** Nothing names object 40. PDFBox takes its entry for one of kind 2. */
    @Test fun aPdfWithACrossReferenceEntryOfKindThreeIsWrittenWhole() {
        val cairo = String(bytesOf("cairo-type1-v1.pdf"), Charsets.ISO_8859_1)
        val pdf = cairoUpdate(cairo, number = 40, kind = 3, value = 25)
        assertDrawnAs("cairo-type1-v1.pdf", "kind-three.pdf", pdf, added = false, mended = false)
    }

    /** The renderer would give up the whole section, though nothing names object 40. */
    @Test fun aPdfThatNamesAMissingObjectStreamIsWrittenWhole() {
        val cairo = String(bytesOf("cairo-type1-v1.pdf"), Charsets.ISO_8859_1)
        val pdf = cairoUpdate(cairo, number = 40, kind = 2, value = 5000)
        assertDrawnAs("cairo-type1-v1.pdf", "missing-stream.pdf", pdf, added = false, mended = false)
    }

    /** Both sections list the stream that holds the catalog, here even at the same place. */
    @Test fun aPdfWithAnObjectStreamListedInTwoSectionsIsWrittenWhole() {
        val cairo = String(bytesOf("cairo-type1-v1.pdf"), Charsets.ISO_8859_1)
        val offset = cairo.indexOf("\n25 0 obj\n") + 1
        assertTrue("The catalog's object stream is there", offset > 0)
        val pdf = cairoUpdate(cairo, number = 25, kind = 1, value = offset)
        assertDrawnAs("cairo-type1-v1.pdf", "twice-listed.pdf", pdf, added = false, mended = false)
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

    /** The page names 2 0 R, its letters. The renderer would take 2 1 R, the square. */
    @Test fun aPageWithTwoGenerationsOfItsContentsShowsItsLetters() {
        val square = "100 100 200 200 re f"
        val contents = Added(2, "<</Length ${square.length}>>\nstream\n$square\nendstream", generation = 1)
        val pdf = updated(bytesOf("inter-type1.pdf"), contents)
        assertDrawnAs("inter-type1.pdf", "two-generations.pdf", pdf, added = false, mended = true)
    }

    /** PDFBox reads the contents from the first table. The renderer takes the last one's word for it. */
    @Test fun aPageWhoseContentsTheLastTableFreesShowsItsLetters() {
        val pdf = updated(bytesOf("inter-type1.pdf"), extra = "2 1\n0000000000 00001 f \n")
        assertDrawnAs("inter-type1.pdf", "freed-contents.pdf", pdf, added = false, mended = false)
    }

    /** A space left out before each line end puts the renderer a byte further out with each entry. */
    @Test fun aPdfWithNineteenByteTableEntriesIsWrittenWhole() {
        val inter = String(bytesOf("inter-type1.pdf"), Charsets.ISO_8859_1)
        val (before, rest) = inter.split("xref\n0 18\n")
        val entries = rest.take(18 * 20).replace(" \n", "\n")
        assertEquals(18 * 19, entries.length)
        val pdf = "${before}xref\n0 18\n$entries${rest.drop(18 * 20)}"
        assertDrawnAs("inter-type1.pdf", "short-lines.pdf", pdf.toByteArray(Charsets.ISO_8859_1), added = false, mended = false)
    }

    /** The table starts where it did, but leaves out object 2, the contents of the page. */
    private fun withoutContentsEntry(): String {
        val inter = String(bytesOf("inter-type1.pdf"), Charsets.ISO_8859_1)
        val (before, entries) = inter.split("xref\n0 18\n")
        assertEquals("0000000019 00000 n \n", entries.substring(2 * 20, 3 * 20))
        return "${before}xref\n0 2\n${entries.take(2 * 20)}3 15\n${entries.drop(3 * 20)}"
    }

    @Test fun aPageWhoseContentsTheTableDoesNotListShowsItsLetters() {
        val pdf = withoutContentsEntry()
        assertDrawnAs("inter-type1.pdf", "unlisted-contents.pdf", pdf.toByteArray(Charsets.ISO_8859_1), added = false, mended = true)
    }

    /** PDFBox's search stops at the 1 at byte 6 and reads what follows as object 2. */
    @Test fun aPageWhoseContentsAreFoundJustAfterTheHeaderShowsItsLetters() {
        val inter = withoutContentsEntry()
        assertEquals("2 0 obj", inter.substring(19, 26))
        val pdf = "%PDF-\n12 0 obj".padEnd(26) + inter.drop(26)
        assertDrawnAs("inter-type1.pdf", "by-header.pdf", pdf.toByteArray(Charsets.ISO_8859_1), added = false, mended = true)
    }

    /** The file is searched in the pieces PDFBox reads it in, and each of these ends somewhere else in `2 0 obj`. */
    @Test fun anObjectTheTableDoesNotListIsFoundWhereverAPieceEnds() {
        val inter = String(bytesOf("inter-type1.pdf"), Charsets.ISO_8859_1)
        val (before, rest) = inter.split("xref\n0 18\n")
        val first = before.indexOf("2 0 obj")
        assertEquals("The first object, at the start of a line", '\n', before[first - 1])
        assertFalse(Regex("\\d+ 0 obj").containsMatchIn(before.take(first)))
        val entries = rest.take(18 * 20).chunked(20)
        for (cut in 1 until "2 0 obj".length) {
            // A comment before the first object moves them all, so that the piece ends after [cut] bytes of it.
            val moved = PIECE - cut - first
            val comment = "%" + "x".repeat(moved - 2) + "\n"
            val listed = entries.mapIndexed { number, entry ->
                if (number == 0) entry else String.format(Locale.ROOT, "%010d", entry.take(10).toInt() + moved) + entry.drop(10)
            }
            val end = rest.drop(18 * 20).replace("startxref\n${before.length}\n", "startxref\n${before.length + moved}\n")
            val pdf = before.take(first) + comment + before.drop(first) +
                "xref\n0 2\n" + listed.take(2).joinToString("") + "3 15\n" + listed.drop(3).joinToString("") + end
            assertEquals(PIECE - cut, pdf.indexOf("2 0 obj"))
            assertTrue("startxref\n${pdf.indexOf("xref\n0 2\n")}\n" in pdf)
            assertDrawnAs("inter-type1.pdf", "piece-$cut.pdf", pdf.toByteArray(Charsets.ISO_8859_1), added = false, mended = true)
        }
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

        /** How much of a file PDFBox reads at a time. */
        const val PIECE = 4096
    }
}
