package io.github.nath_goa.usugami

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.SavedStateHandle
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import io.github.nath_goa.usugami.core.image.Compression
import io.github.nath_goa.usugami.core.image.Jpeg
import io.github.nath_goa.usugami.core.image.LookAdjustments
import io.github.nath_goa.usugami.core.image.PageCrop
import io.github.nath_goa.usugami.core.image.PageLook
import io.github.nath_goa.usugami.core.page.LayoutSettings
import io.github.nath_goa.usugami.data.image.ImageFormat
import io.github.nath_goa.usugami.data.image.ImageItem
import io.github.nath_goa.usugami.data.image.ImageStore
import io.github.nath_goa.usugami.data.image.OriginalImage
import io.github.nath_goa.usugami.data.image.OriginalMissingException
import io.github.nath_goa.usugami.data.image.PageCropper
import io.github.nath_goa.usugami.data.image.PageLooks
import io.github.nath_goa.usugami.data.image.PdfExporter
import io.github.nath_goa.usugami.ui.MainViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Inspect the pictures the PDF actually draws when compression is off, even with Extreme remembered. */
class OriginalPicturesDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val dir = File(app.cacheDir, "originals").apply { mkdirs() }
    private val store = ImageStore(app)
    private val exporter = PdfExporter(app)

    init { PDFBoxResourceLoader.init(app) }

    @After fun cleanUp() {
        exporter.clearOutput()
        store.deleteAllExcept(emptyList())
        dir.deleteRecursively()
    }

    private fun export(vararg pages: ImageItem) = runBlocking {
        exporter.export(pages.toList(), LayoutSettings(), Compression.EXTREME, false, "Pictures", "Usugami", compressPictures = false) {}
    }

    /** Compare ARGB values, regardless of the bitmaps' storage and premultiplication flags. */
    private fun assertPixels(what: String, expected: Bitmap, actual: Bitmap) {
        assertEquals(what, expected.width to expected.height, actual.width to actual.height)
        val a = IntArray(expected.width)
        val b = IntArray(expected.width)
        for (row in 0 until expected.height) {
            expected.getPixels(a, 0, a.size, 0, row, a.size, 1)
            actual.getPixels(b, 0, b.size, 0, row, b.size, 1)
            if (!a.contentEquals(b)) assertArrayEquals("$what, row $row", a, b)
        }
    }

    @Test fun aTurnedPhotoKeepsItsJpegButNoLocationCameraOrMovie() {
        val file = PagePhotos.jpeg(PagePhotos.photo(), File(dir, "portrait.jpg"))
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_MAKE, "PrivateCamera")
            setAttribute(ExifInterface.TAG_ORIENTATION, "6")
            setLatLong(15.49, 73.82)
            saveAttributes()
        }
        file.appendText("PrivateMovie")
        val item = (store.import(Uri.fromFile(file), 1) as ImageStore.ImportResult.Added).item
        val made = export(item).single()
        PDDocument.load(made.file).use { doc ->
            val drawn = imagesOn(doc.getPage(0)).single()
            assertArrayEquals(Jpeg.stripForEmbedding(file.readBytes()), drawn.image.cosObject.createRawInputStream().use { it.readBytes() })
            assertTrue(drawn.corner(1f, 0f).y < drawn.corner(0f, 0f).y)
        }
        val pdf = made.file.readBytes().toString(Charsets.ISO_8859_1)
        for (privateText in listOf("Exif", "PrivateCamera", "PrivateMovie")) assertFalse(pdf.contains(privateText))
    }

    @Test fun aSecondPdfGetsItsOwnFullSizeCropTurnAndLook() {
        val first = PagePhotos.jpeg(PagePhotos.page(), File(dir, "first.jpg"))
        val page = ImageItem(1, first.path, first.name, ImageFormat.JPEG, PagePhotos.PAGE_WIDTH, PagePhotos.PAGE_HEIGHT, 1)
        // A photo stored sideways. The crop shown in the editor is capped at 3000 pixels.
        val marked = PagePhotos.page { it.drawCircle(150f, 190f, 12f, Paint().apply { color = Color.BLACK }) }
        val wide = PagePhotos.photo(page = marked, width = 3600, height = 4800, corners = FloatArray(8) { PagePhotos.CORNERS[it] * 3 })
        val turned = Bitmap.createBitmap(wide, 0, 0, wide.width, wide.height, Matrix().apply { postRotate(-90f) }, true)
        wide.recycle()
        val source = PagePhotos.jpeg(turned, File(dir, "second.jpg"))
        turned.recycle()
        val original = OriginalImage(source.path, ImageFormat.JPEG, 4800, 3600, 6, PagePhotos.QUAD)
        val crop = PageCropper.crop(original, original.corners, File(dir, "preview.jpg"))
        assertEquals(PageCrop.MAX_SIDE, crop.height)
        val scan = ImageItem(2, crop.file.path, source.name, ImageFormat.JPEG, crop.width, crop.height, 1, 90, original, PageLook.GRAYSCALE)
        val second = export(page, scan)[1]
        assertEquals(scan, second.images.single().item)
        PDDocument.load(second.file).use { doc ->
            val drawn = imagesOn(doc.getPage(0)).single()
            val image = drawn.image
            assertEquals(PageCrop.outputSize(PagePhotos.QUAD, 3600, 4800, Int.MAX_VALUE), image.width to image.height)
            assertTrue(drawn.corner(1f, 0f).y < drawn.corner(0f, 0f).y)
            assertEquals("DeviceGray", image.colorSpace.name)
            assertEquals(COSName.FLATE_DECODE, image.cosObject.getDictionaryObject(COSName.FILTER))
            val bitmap = image.image
            assertTrue("Black line across the straightened page", Color.red(bitmap.getPixel(image.width / 2, image.height / 2)) < 60)
            assertTrue("Paper", Color.red(bitmap.getPixel(image.width / 2, image.height / 4)) > 215)
            // Asymmetric mark distinguishes all turns and flips, even in shades of grey.
            val x = image.width * 150 / PagePhotos.PAGE_WIDTH
            val y = image.height * 190 / PagePhotos.PAGE_HEIGHT
            assertTrue("Dot at the top left", Color.red(bitmap.getPixel(x, y)) < 60)
            assertTrue("No dot at the bottom", Color.red(bitmap.getPixel(x, image.height - y)) > 215)
            bitmap.recycle()
        }
    }

    @Test fun inkSaverUsesAllThePixelsOfTheOriginal() {
        val file = PagePhotos.jpeg(PagePhotos.photo(), File(dir, "paper.jpg"))
        val item = (store.import(Uri.fromFile(file), 32) as ImageStore.ImportResult.Added).item.copy(look = PageLook.INK_SAVER)
        val expected = PageLooks.applied(BitmapFactory.decodeFile(file.path), item.look)
        PDDocument.load(export(item).single().file).use { doc ->
            val image = imagesOn(doc.getPage(0)).single().image
            assertEquals(1, image.bitsPerComponent)
            assertPixels("Ink saver", expected, image.image)
        }
    }

    @Test fun bothSidesKeepTheirDetailAndTheirOwnAdjustments() {
        val source = PagePhotos.photo()
        val file = File(dir, "card.png")
        file.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val front = ImageItem(1, file.path, file.name, ImageFormat.PNG, source.width, source.height, 1, card = 6)
        val back = front.copy(id = 2, look = PageLook.LIGHTEN, adjustments = LookAdjustments(-15, 23))
        val made = export(front, back).single()
        PDDocument.load(made.file).use { doc ->
            val sides = imagesOn(doc.getPage(0))
            assertEquals(2, sides.size)
            val expected = listOf(source, PageLooks.applied(source, back.look, back.adjustments))
            for ((index, side) in sides.withIndex()) {
                assertEquals(source.width to source.height, side.image.width to side.image.height)
                assertEquals(COSName.FLATE_DECODE, side.image.cosObject.getDictionaryObject(COSName.FILTER))
                assertPixels("Side $index", expected[index], side.image.image)
            }
        }
    }

    @Test fun aWebpKeepsItsPixelsThroughRestartAndLeavesNoExtraCopy() {
        val file = File(dir, "photo.webp")
        instrumentation.context.assets.open("images/photo.webp").use { input -> file.outputStream().use { input.copyTo(it) } }
        val expected = BitmapFactory.decodeFile(file.path)
        val item = (store.import(Uri.fromFile(file), 37) as ImageStore.ImportResult.Added).item
        file.delete()
        val handle = SavedStateHandle(mapOf("items" to MainViewModel.packItems(listOf(item))))
        lateinit var restored: MainViewModel
        instrumentation.runOnMainSync { restored = MainViewModel(app, handle) }
        runBlocking { restored.awaitFileWork() }
        val page = restored.items.value.single()
        PDDocument.load(export(page).single().file).use { doc ->
            val drawn = imagesOn(doc.getPage(0)).single().image
            assertEquals(COSName.FLATE_DECODE, drawn.cosObject.getDictionaryObject(COSName.FILTER))
            assertPixels("No JPEG in between", expected, drawn.image)
        }
        store.delete(page)
        assertTrue(File(app.cacheDir, "images").list().isNullOrEmpty())
    }

    @Test fun aLostOriginalCannotSilentlyTurnIntoACompressedOrUncroppedCopy() {
        val file = PagePhotos.jpeg(PagePhotos.photo(), File(dir, "scan.jpg"))
        val added = (store.import(Uri.fromFile(file), 40) as ImageStore.ImportResult.Added).item
        val original = added.source.copy(corners = PagePhotos.QUAD)
        val crop = PageCropper.crop(original, original.corners, store.fileFor(41, added.format))
        val scan = added.copy(path = crop.file.path, width = crop.width, height = crop.height, original = original)
        File(original.path).delete()
        val kept = checkNotNull(store.stillThere(scan))
        val first = (store.import(Uri.fromFile(file), 42) as ImageStore.ImportResult.Added).item
        val error = runCatching { export(first, kept) }.exceptionOrNull()
        assertTrue("The full size image has gone", error is OriginalMissingException)
        assertTrue(File(app.cacheDir, "output/images").list().isNullOrEmpty())
    }
}
