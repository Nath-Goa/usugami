package io.github.nath_goa.usugami

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nath_goa.usugami.data.tools.DrawnPdf
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.ui.tools.renderPdfPage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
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
            val copy = drawn(checkNotNull(DrawnPdf.converted(file)) { "$name has a Type 1 font" })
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

    @Test fun aPdfWithoutType1FontsIsDrawnAsItIs() {
        assertNull(DrawnPdf.converted(asset("alpha.pdf")))
        assertTrue("No copy is left behind", instrumentation.targetContext.cacheDir.listFiles().orEmpty().none { it.name.startsWith("drawn") })
    }
}
