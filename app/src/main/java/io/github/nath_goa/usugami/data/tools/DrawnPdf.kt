package io.github.nath_goa.usugami.data.tools

import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNull
import com.tom_roush.pdfbox.cos.COSObjectKey
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.io.IOUtils
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.io.RandomAccessBufferedFileInputStream
import com.tom_roush.pdfbox.io.RandomAccessRead
import com.tom_roush.pdfbox.io.ScratchFile
import com.tom_roush.pdfbox.pdfparser.PDFParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import io.github.nath_goa.usugami.core.font.Type1ToCff
import io.github.nath_goa.usugami.core.isOutOfSpace
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

/**
 * A PDF as Android's renderer can draw all of it. Android 8's has no reader for Type 1 fonts, which
 * LaTeX and LibreOffice among others put into their PDFs. It draws their text in another typeface and
 * leaves out what that one lacks (joined letters such as fi, some accented letters, the signs of
 * formulas), or all of it when the font has codes of its own. So it is on the screen, on paper and in all
 * that is made of the page as drawn: a redacted page, an image, text read by OCR. There the renderer is
 * given a copy whose Type 1 fonts are written as CFF ones (see [Type1ToCff]), which look the same.
 * Whether that is needed is found once, by trying such a font, and only before Android 9: from then
 * on Android's font library is built with their reader. Elsewhere the PDF is drawn as it is.
 */
internal object DrawnPdf {
    /** Whether Android's renderer draws Type 1 fonts itself: from Android 9 on it does, before that one is tried. */
    private val drawsType1: Boolean by lazy { Build.VERSION.SDK_INT >= Build.VERSION_CODES.P || probe() }

    /**
     * What was made of a PDF [length] bytes long and last written at [written], read at [read]: a [copy]
     * to draw, or null for a PDF drawn as it is.
     */
    private class Opened(val length: Long, val written: Long, val read: Long, val copy: ParcelFileDescriptor?) {
        /**
         * Whether [file] is still what was read. Android 8 tells the time a file was written in whole
         * seconds, so one read within the same second may have been written again since: not relied on.
         */
        fun isOf(file: File) = file.length() == length && file.lastModified() == written && read / 1000 > written / 1000
    }

    /**
     * The PDFs opened lately by their paths, the one used last at the end. A copy's file is deleted as
     * soon as it is open, so it has no name to be found by, but it keeps its room on the phone until it
     * is closed: when [KEPT] others were opened after it, or Usugami is closed.
     */
    private val opened = LinkedHashMap<String, Opened>(KEPT, 0.75f, true)

    /**
     * Opens [file], which needs no password, for a [PdfRenderer]. It is read whole the first time where
     * the renderer lacks Type 1 fonts: call it off the main thread.
     */
    fun open(file: File): ParcelFileDescriptor {
        val asItIs = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val copy = try {
            if (drawsType1) null else copyOf(file)
        } catch (t: Throwable) {
            asItIs.close()
            throw t
        }
        return if (copy == null) asItIs else copy.also { asItIs.close() }
    }

    /**
     * What Android's print system is given of [file], which needs no password: its preview comes from
     * the same renderer. Call it off the main thread, as [open].
     */
    fun stream(file: File): InputStream {
        // A copy of its own: one that [open] keeps would be read on from where the last print of it stopped.
        val copy = printCopy { loaded(file, it) }
        return if (copy == null) FileInputStream(file) else ParcelFileDescriptor.AutoCloseInputStream(copy)
    }

    /** As the other [stream], for a PDF that isn't Usugami's own file: [open] gives it, as often as it is asked. */
    fun stream(open: () -> InputStream): InputStream {
        val copy = printCopy { memory ->
            // One that isn't as it should be is asked for once more: its app gives it from the start only.
            loaded(
                strict = { strictly(memory) { scratch -> open().use { scratch.createBuffer(it) } } },
                mended = { open().use { PDDocument.load(it, memory) } },
            )
        }
        return if (copy == null) open() else ParcelFileDescriptor.AutoCloseInputStream(copy)
    }

    /**
     * As [convertedOrNull], for paper. Null too when the storage is too full for a copy: most PDFs lack
     * nothing without one, and the print screen shows how the others come out before they are printed.
     */
    private fun printCopy(load: (MemoryUsageSetting) -> PDDocument): ParcelFileDescriptor? = try {
        if (drawsType1) null else convertedOrNull(load)
    } catch (e: Exception) {
        if (!e.isOutOfSpace()) throw e
        null
    }

    @Synchronized private fun copyOf(file: File): ParcelFileDescriptor? {
        val known = opened[file.path]
        if (known != null && known.isOf(file)) return known.copy?.dup()
        opened.remove(file.path)?.copy?.close()
        val length = file.length()
        val written = file.lastModified()
        val read = System.currentTimeMillis()
        val copy = convertedOrNull { loaded(file, it) }
        opened[file.path] = Opened(length, written, read, copy)
        while (opened.size > KEPT) {
            val oldest = opened.entries.iterator()
            oldest.next().value.copy?.close()
            oldest.remove()
        }
        return copy?.dup()
    }

    /** As [converted]; null too when it fails, for the PDF to be drawn as it is. */
    private fun convertedOrNull(load: (MemoryUsageSetting) -> PDDocument): ParcelFileDescriptor? = try {
        converted(load)
    } catch (e: Exception) {
        // But for the storage running full: letters would then be missing without a word.
        if (e.isOutOfSpace()) throw e
        null
    } catch (_: LinkageError) {
        null
    } catch (_: StackOverflowError) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    /**
     * A copy of the PDF [load] opens, given its room to work, with its Type 1 fonts as CFF ones, open and
     * without a name; null when it has none that can be read.
     */
    @VisibleForTesting
    internal fun converted(load: (MemoryUsageSetting) -> PDDocument): ParcelFileDescriptor? {
        // In the app's cache, where java.io.tmpdir is; what PDFBox leaves when Usugami is closed meanwhile is
        // deleted with the rest of this folder (see PdfToolsEngine.clearScratch).
        val scratch = File(System.getProperty("java.io.tmpdir")!!, "pdfbox").apply { mkdirs() }
        load(pdfScratch(scratch)).use { doc ->
            if (!convertFonts(doc)) return null
            doc.isAllSecurityToBeRemoved = true
            val file = File.createTempFile("drawn", ".pdf")
            var copy: ParcelFileDescriptor? = null
            try {
                copy = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                // Buffered: PDFBox writes every number and space by itself.
                file.outputStream().buffered().use { out ->
                    // Without its name before anything is in it, so nothing stays if Usugami is closed meanwhile.
                    file.delete()
                    doc.save(out)
                }
                return copy
            } catch (t: Throwable) {
                copy?.close()
                throw t
            } finally {
                file.delete()
            }
        }
    }

    /** [file], which needs no password, read for a copy with [memory] as its room to work. */
    private fun loaded(file: File, memory: MemoryUsageSetting): PDDocument = loaded(
        strict = { strictly(memory) { RandomAccessBufferedFileInputStream(file) } },
        mended = { PDDocument.load(file, memory) },
    )

    /**
     * What [strict] reads of a PDF as it is written, or what [mended] does where that isn't enough. PDFBox
     * mends a PDF unless told not to: it checks every place its tables list, and searches the whole file byte
     * by byte once it names an object it lacks. Papers made with LaTeX often name one, which is allowed and
     * means that nothing is there.
     */
    private fun loaded(strict: () -> PDDocument, mended: () -> PDDocument): PDDocument {
        val asWritten = try {
            val doc = strict()
            try {
                if (sameAsMended(doc)) doc else null.also { doc.close() }
            } catch (t: Throwable) {
                doc.close()
                throw t
            }
        } catch (e: Exception) {
            // The storage is as full for the other reading.
            if (e.isOutOfSpace()) throw e
            null
        } catch (_: LinkageError) {
            null
        } catch (_: StackOverflowError) {
            null
        }
        return asWritten ?: mended()
    }

    /** The PDF [source] opens, given PDFBox's room to work, as it is written; fails where PDFBox would have to mend it. */
    private fun strictly(memory: MemoryUsageSetting, source: (ScratchFile) -> RandomAccessRead): PDDocument {
        val scratch = ScratchFile(memory)
        var read: RandomAccessRead? = null
        try {
            read = source(scratch)
            // The renderer counts every place in the file from the header, PDFBox from the first byte: they
            // are the same only where the PDF starts with its header.
            if (HEADER.any { read.read() != it.code }) throw IOException("The PDF doesn't start with its header")
            read.seek(0)
            val parser = PDFParser(read, "", null, null, scratch)
            parser.isLenient = false
            parser.parse()
            return parser.pdDocument
        } catch (t: Throwable) {
            IOUtils.closeQuietly(read)
            IOUtils.closeQuietly(scratch)
            throw t
        }
    }

    /**
     * Whether [doc], read as it is written, lacks nothing that PDFBox's mending could find and that shows: a
     * page its tables don't list, or an object they list under another generation than the PDF names it by,
     * which the renderer finds, as it goes by the number alone.
     */
    private fun sameAsMended(doc: PDDocument): Boolean {
        if (doc.numberOfPages != doc.pages.count()) return false
        val listed = doc.document.xrefTable.keys
        val numbers = listed.mapTo(HashSet()) { it.number }
        return doc.document.objects.none { item ->
            (item.`object` == null || item.`object` is COSNull) && item.objectNumber in numbers && COSObjectKey(item) !in listed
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
    } catch (e: Exception) {
        // Full storage says nothing of the renderer: it is tried again for the next PDF.
        if (e.isOutOfSpace()) throw e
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

    /** What a PDF starts with. */
    private const val HEADER = "%PDF-"

    /** How many PDFs are remembered: the one shown and the one before it. Each copy takes about the PDF's own room. */
    private const val KEPT = 2
}
