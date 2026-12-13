package io.github.nath_goa.usugami.data.office

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.core.graphics.withSave
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.CCITTFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import io.github.nath_goa.usugami.core.ImageFileType
import io.github.nath_goa.usugami.core.ImageTransform
import io.github.nath_goa.usugami.data.ImageOrientation
import io.github.nath_goa.usugami.data.OriginalPixels
import io.github.nath_goa.usugami.data.originalJpeg
import io.github.nath_goa.usugami.data.toMatrix
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Android's PDF canvas draws text, shapes, clips and turns as usual. In place of each picture
 * it draws a small bitmap identifying the source. [restore] replaces that image resource in the
 * joined PDF. Different placements, even across parts, share one copy of the original pixels.
 */
internal class OfficeOriginals(private val dir: File, private val check: () -> Unit) : Closeable {
    private class Source(
        val file: File,
        val type: ImageFileType?,
        val transform: ImageTransform,
        val reference: Bitmap,
        val tiff: OfficeTiff?,
    )

    private val paths = HashMap<String, Source?>()
    private val sources = ArrayList<Source>()

    /** Keep one private copy while the archive is open. Part names never become file names. */
    private fun source(path: String, open: (String) -> InputStream?): Source? {
        if (paths.containsKey(path)) return paths[path]
        val id = sources.size
        val file = File(dir, "picture-$id")
        (open(path) ?: return null).use { input ->
            file.outputStream().use { out ->
                val chunk = ByteArray(64 * 1024)
                while (true) {
                    check()
                    val n = input.read(chunk)
                    if (n < 0) break
                    out.write(chunk, 0, n)
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val native = bounds.outWidth > 0 && bounds.outHeight > 0
        val tiff = if (native) null else OfficeTiff.open(file)
        if (!native && tiff == null) {
            file.delete()
            paths[path] = null
            return null
        }
        val header = ByteArray(ImageFileType.HEADER_BYTES)
        val count = file.inputStream().use { it.read(header) }
        val type = ImageFileType.of(header.copyOf(maxOf(count, 0)))
        val orientation = ImageTransform.fromExif(tiff?.orientation ?: ImageOrientation.of(file, type))
        val reference = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).apply {
            setHasAlpha(false)
            eraseColor(MARK)
            setPixel(1, 1, Color.BLACK or id)
            setPixel(WIDTH - 2, HEIGHT - 2, Color.BLACK or id.inv())
        }
        return Source(file, type, orientation, reference, tiff).also {
            paths[path] = it
            sources += it
        }
    }

    /** EPUB needs a size before drawing, including formats the phone could not identify. */
    fun tiffSize(path: String, open: (String) -> InputStream?): IntArray? {
        val picture = source(path, open) ?: return null
        val tiff = picture.tiff ?: return null
        return if (picture.transform.swapsAxes) intArrayOf(tiff.height, tiff.width) else intArrayOf(tiff.width, tiff.height)
    }

    /**
     * Clip the full image to the frame instead of rounding a source rectangle to the reference
     * bitmap's pixels. A negative crop leaves room inside the frame. The surrounding canvas already
     * carries the document's own rotation, flips and shape clip.
     */
    fun draw(path: String, open: (String) -> InputStream?, canvas: Canvas, frame: RectF, crop: FloatArray?): Boolean {
        val source = source(path, open) ?: return false
        canvas.withSave {
            clipRect(frame)
            val left = crop?.get(0) ?: 0f
            val top = crop?.get(1) ?: 0f
            val fractionX = 1f - left - (crop?.get(2) ?: 0f)
            val fractionY = 1f - top - (crop?.get(3) ?: 0f)
            val w = frame.width() / (fractionX.takeIf { it > 0f } ?: 1f)
            val h = frame.height() / (fractionY.takeIf { it > 0f } ?: 1f)
            translate(frame.left - (if (fractionX > 0f) w * left else 0f), frame.top - (if (fractionY > 0f) h * top else 0f))
            scale(w, h)
            concat(source.transform.toMatrix(1, 1))
            drawBitmap(source.reference, null, RectF(0f, 0f, 1f, 1f), null)
        }
        return true
    }

    /** A reference survives resource renaming and reuse when Android or PDFBox joins pages. */
    private fun reference(image: PDImageXObject): Int? {
        if (image.width != WIDTH || image.height != HEIGHT) return null
        val pixels = image.image ?: return null
        if (pixels.getPixel(0, 0) != MARK) return null
        val id = pixels.getPixel(1, 1) and 0xFFFFFF
        if (id !in sources.indices || pixels.getPixel(WIDTH - 2, HEIGHT - 2) != (Color.BLACK or id.inv())) {
            throw IOException("Unreadable picture reference")
        }
        return id
    }

    fun restore(doc: PDDocument) {
        if (sources.isEmpty()) return
        val written = HashMap<Int, PDImageXObject>()
        val visited = HashSet<COSDictionary>()
        fun replace(resources: PDResources?) {
            if (resources == null || !visited.add(resources.cosObject)) return
            for (name in resources.xObjectNames.toList()) {
                check()
                when (val obj = resources.getXObject(name)) {
                    is PDFormXObject -> replace(obj.resources)
                    is PDImageXObject -> {
                        val id = reference(obj) ?: continue
                        val image = written.getOrPut(id) { embed(doc, sources[id]) }
                        resources.put(name, image)
                    }
                }
            }
        }
        for (page in doc.pages) replace(page.resources)
    }

    private fun embed(doc: PDDocument, source: Source): PDImageXObject {
        if (source.type == ImageFileType.JPEG) {
            val jpeg = originalJpeg(source.file, Int.MAX_VALUE)
            if (jpeg != null) {
                val space = if (jpeg.info.components == 1) PDDeviceGray.INSTANCE else PDDeviceRGB.INSTANCE
                return PDImageXObject(doc, jpeg.data.inputStream(), COSName.DCT_DECODE, jpeg.width, jpeg.height, 8, space).apply {
                    if (jpeg.info.isPlainRgb) {
                        val parameters = COSDictionary().apply { setInt(COSName.getPDFName("ColorTransform"), 0) }
                        cosObject.setItem(COSName.DECODE_PARMS, parameters)
                    }
                }
            }
        }
        val tiff = source.tiff
        if (tiff != null) {
            if (tiff.fax) return CCITTFactory.createFromFile(doc, source.file)
            return lossless(doc, tiff.width, tiff.height, tiff::read)
        }
        return OriginalPixels(source.file, checkCancelled = check, straightAlpha = true).use { pixels ->
            lossless(doc, pixels.width, pixels.height) { accept ->
                val row = IntArray(pixels.width)
                for (y in 0 until pixels.height) {
                    pixels.readRow(y, row)
                    accept(row)
                }
            }
        }
    }

    /** Keep colour and opacity separate so translucent stamps work on coloured backgrounds. */
    private fun lossless(doc: PDDocument, w: Int, h: Int, rows: ((IntArray) -> Unit) -> Unit): PDImageXObject {
        fun picture(gray: Boolean) = PDImageXObject(doc).apply {
            width = w
            height = h
            bitsPerComponent = 8
            colorSpace = if (gray) PDDeviceGray.INSTANCE else PDDeviceRGB.INSTANCE
        }
        val colour = picture(false)
        val mask = picture(true)
        val rgb = ByteArray(3 * w)
        val alpha = ByteArray(w)
        var opaque = true
        var y = 0
        colour.cosObject.createOutputStream(COSName.FLATE_DECODE).use { out ->
            mask.cosObject.createOutputStream(COSName.FLATE_DECODE).use { opacity ->
                rows { row ->
                    if (y++ and 63 == 0) check()
                    var at = 0
                    for (x in row.indices) {
                        val argb = row[x]
                        rgb[at++] = (argb ushr 16).toByte()
                        rgb[at++] = (argb ushr 8).toByte()
                        rgb[at++] = argb.toByte()
                        alpha[x] = (argb ushr 24).toByte()
                        if (argb ushr 24 != 255) opaque = false
                    }
                    out.write(rgb)
                    opacity.write(alpha)
                }
            }
        }
        if (!opaque) colour.cosObject.setItem(COSName.SMASK, mask)
        return colour
    }

    override fun close() {
        sources.forEach { it.reference.recycle() }
    }

    private companion object {
        const val WIDTH = 7
        const val HEIGHT = 5
        val MARK = Color.rgb(42, 87, 139)
    }
}
