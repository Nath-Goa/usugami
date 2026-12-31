package io.github.nath_goa.usugami

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import io.github.nath_goa.usugami.data.tools.DrawnPdf
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.ui.tools.renderPdfPage
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import kotlin.math.abs

/** PDFs with Type 1 fonts, which Android 8's renderer can't read, are drawn whole and in their own letters. */
class DrawnPdfDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dir = File(instrumentation.targetContext.cacheDir, "test-drawn").apply { mkdirs() }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    private fun asset(name: String) = File(dir, name).also { file ->
        instrumentation.context.assets.open(name).use { input -> file.outputStream().use(input::copyTo) }
    }

    /** The first page as Android's renderer itself draws it from [descriptor], on white. */
    private fun drawn(descriptor: ParcelFileDescriptor): Bitmap = descriptor.use {
        PdfRenderer(it).use { renderer ->
            renderer.openPage(0).use { page ->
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
        val shown = ink(drawn(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))) > 0
        assertEquals(shown, DrawnPdf.open(file).use { it.statSize } == file.length())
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

    /** Not number by number, as PDFBox gives it: a book of a few hundred pages is over a million of them, and seconds. */
    @Test fun theCopyIsWrittenInLargePieces() {
        val file = asset("inter-type1.pdf")
        // What Linux counts for this thread alone.
        fun writes() = File("/proc/self/task/${Process.myTid()}/io").readLines().first { it.startsWith("syscw:") }.substringAfter(':').trim().toLong()
        val before = writes()
        val size = checkNotNull(DrawnPdf.converted { PDDocument.load(file, it) }).use { it.statSize }
        val made = writes() - before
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

    @Test fun aPdfWithoutType1FontsIsDrawnAsItIs() {
        val file = asset("alpha.pdf")
        assertNull(DrawnPdf.converted { PDDocument.load(file, it) })
        assertArrayEquals(file.readBytes(), DrawnPdf.stream(file).use { it.readBytes() })
        assertArrayEquals(file.readBytes(), DrawnPdf.stream { file.inputStream() }.use { it.readBytes() })
        assertTrue("No copy is left behind", instrumentation.targetContext.cacheDir.listFiles().orEmpty().none { it.name.startsWith("drawn") })
    }
}
