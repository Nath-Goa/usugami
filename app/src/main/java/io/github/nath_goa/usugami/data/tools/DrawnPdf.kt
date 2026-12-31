package io.github.nath_goa.usugami.data.tools

import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import io.github.nath_goa.usugami.core.font.Type1ToCff
import io.github.nath_goa.usugami.core.isOutOfSpace
import java.io.File

/**
 * A PDF as Android's renderer can draw all of it. Android 8's has no reader for Type 1 fonts, which
 * LaTeX and LibreOffice among others put into their PDFs. It draws their text in another typeface and
 * leaves out what that one lacks (joined letters such as fi, some accented letters, the signs of
 * formulas), or all of it when the font has codes of its own. So it is on the screen and in all that is
 * made of the page as drawn: a redacted page, an image, text read by OCR. There the renderer is given a copy whose Type 1 fonts are written
 * as CFF ones (see [Type1ToCff]), which look the same. Whether that is needed is found once, by trying
 * such a font; elsewhere the PDF is drawn as it is.
 */
internal object DrawnPdf {
    /** Whether Android's renderer draws Type 1 fonts itself. */
    private val drawsType1: Boolean by lazy { probe() }

    /**
     * The PDFs opened lately, the one used last at the end: a copy to draw, or null for a PDF drawn as
     * it is. A copy's file is deleted as soon as it is open, so nothing of the user's is left behind,
     * and its room is given back when it is closed.
     */
    private val opened = LinkedHashMap<String, ParcelFileDescriptor?>(8, 0.75f, true)

    /**
     * Opens [file], which needs no password, for a [PdfRenderer]. It is read whole the first time where
     * the renderer lacks Type 1 fonts: call it off the main thread.
     */
    fun open(file: File): ParcelFileDescriptor {
        val asItIs = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        if (drawsType1) return asItIs
        val copy = try {
            copyOf(file)
        } catch (t: Throwable) {
            asItIs.close()
            throw t
        }
        return if (copy == null) asItIs else copy.also { asItIs.close() }
    }

    @Synchronized private fun copyOf(file: File): ParcelFileDescriptor? {
        val key = "${file.path}|${file.length()}|${file.lastModified()}"
        if (key !in opened) {
            opened[key] = try {
                converted(file)
            } catch (e: Exception) {
                // Drawn as it is, but for the storage running full: letters would then be missing without a word.
                if (e.isOutOfSpace()) throw e
                null
            } catch (_: LinkageError) {
                null
            } catch (_: StackOverflowError) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
            while (opened.size > KEPT) {
                val oldest = opened.entries.iterator()
                oldest.next().value?.close()
                oldest.remove()
            }
        }
        return opened[key]?.dup()
    }

    /** A copy of [file] with its Type 1 fonts as CFF ones, open and without a name; null when it has none that can be read. */
    @VisibleForTesting
    internal fun converted(file: File): ParcelFileDescriptor? {
        // In the app's cache: java.io.tmpdir is set to it.
        val copy = File.createTempFile("drawn", ".pdf")
        try {
            PDDocument.load(file, pdfScratch(copy.parentFile!!)).use { doc ->
                if (!convertFonts(doc)) return null
                doc.isAllSecurityToBeRemoved = true
                doc.save(copy)
            }
            return ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY)
        } finally {
            copy.delete()
        }
    }

    /** Writes the Type 1 programs of [doc]'s fonts as CFF; false when there was none that can be read. */
    private fun convertFonts(doc: PDDocument): Boolean {
        val made = HashMap<COSStream, COSStream?>()
        fun convert(descriptor: COSBase?) {
            if (descriptor !is COSDictionary) return
            val file = descriptor.getDictionaryObject(COSName.FONT_FILE) as? COSStream ?: return
            val cff = made.getOrPut(file) {
                val program = file.createInputStream().use { it.readBytes() }
                Type1ToCff.convert(program, file.getInt(COSName.LENGTH1), file.getInt(COSName.LENGTH2))?.let { bytes ->
                    doc.document.createCOSStream().apply {
                        setName(COSName.SUBTYPE, "Type1C")
                        createOutputStream(COSName.FLATE_DECODE).use { it.write(bytes) }
                    }
                }
            } ?: return
            descriptor.removeItem(COSName.FONT_FILE)
            descriptor.setItem(COSName.FONT_FILE3, cff)
        }
        for (item in doc.document.objects.toList()) {
            val dictionary = item.`object` as? COSDictionary ?: continue
            convert(dictionary)
            // One written inside its font.
            convert(dictionary.getDictionaryObject(COSName.FONT_DESC))
        }
        return made.values.any { it != null }
    }

    /** Draws a page black all over by one letter of a Type 1 font: white, the font wasn't read. */
    private fun probe(): Boolean = try {
        val file = File.createTempFile("font-probe", ".pdf")
        try {
            PDDocument().use { doc ->
                doc.addPage(probePage(doc))
                doc.save(file)
            }
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    renderer.openPage(0).use { page ->
                        val bitmap = createBitmap(PROBE_SIDE, PROBE_SIDE)
                        try {
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            // Near a corner, where the A of another font put in its place has nothing.
                            Color.red(bitmap[1, 1]) < 128
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }
        } finally {
            file.delete()
        }
    } catch (_: Exception) {
        // Not known: PDFs are drawn as they are.
        true
    }

    private fun probePage(doc: PDDocument): PDPage {
        val sample = Type1ToCff.sample()
        fun stream(bytes: ByteArray) = doc.document.createCOSStream().apply { createOutputStream().use { it.write(bytes) } }
        val descriptor = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.FONT_DESC)
            setName(COSName.FONT_NAME, "Sample")
            setInt(COSName.FLAGS, 32)
            setItem(COSName.FONT_BBOX, COSArray().apply { for (side in listOf(0L, 0L, 1000L, 1000L)) add(COSInteger.get(side)) })
            setInt(COSName.ITALIC_ANGLE, 0)
            setInt(COSName.ASCENT, 1000)
            setInt(COSName.DESCENT, 0)
            setInt(COSName.CAP_HEIGHT, 1000)
            setInt(COSName.STEM_V, 100)
            setItem(COSName.FONT_FILE, stream(sample.program).apply {
                setInt(COSName.LENGTH1, sample.length1)
                setInt(COSName.LENGTH2, sample.length2)
                setInt("Length3", sample.program.size - sample.length1 - sample.length2)
            })
        }
        val font = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.FONT)
            setItem(COSName.SUBTYPE, COSName.TYPE1)
            setName(COSName.BASE_FONT, "Sample")
            setInt(COSName.FIRST_CHAR, 'A'.code)
            setInt(COSName.LAST_CHAR, 'A'.code)
            setItem(COSName.WIDTHS, COSArray().apply { add(COSInteger.get(1000)) })
            setItem(COSName.FONT_DESC, descriptor)
        }
        val side = PROBE_SIDE.toFloat()
        return PDPage(PDRectangle(side, side)).apply {
            cosObject.setItem(COSName.RESOURCES, COSDictionary().apply { setItem(COSName.FONT, COSDictionary().apply { setItem(COSName.getPDFName("F"), font) }) })
            cosObject.setItem(COSName.CONTENTS, stream("BT /F $PROBE_SIDE Tf 0 0 Td (A) Tj ET".toByteArray()))
        }
    }

    private const val PROBE_SIDE = 10

    /** How many PDFs are remembered: a screen of several files goes from one to the next and back. */
    private const val KEPT = 8
}
