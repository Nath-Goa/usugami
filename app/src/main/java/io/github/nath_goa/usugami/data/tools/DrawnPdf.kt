package io.github.nath_goa.usugami.data.tools

import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNull
import com.tom_roush.pdfbox.cos.COSObject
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
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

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

    /** A [copy] to draw, or null for a PDF drawn as it is. [failed] tells when that is because the copy couldn't be made. */
    private class Made(val copy: ParcelFileDescriptor?, val failed: Boolean = false) {
        companion object {
            val FAILED = Made(null, failed = true)
        }
    }

    /** What was [made] of a PDF [length] bytes long and last written at [written], read at [read]. */
    private class Opened(val length: Long, val written: Long, val read: Long, made: Made) {
        val copy = made.copy
        val failed = made.failed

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
     * A PDF as PDFBox read it. [after] is the object number that fonts put after the PDF count on from; null
     * when none can be put after it, so that its copy is written whole.
     */
    private class Loaded(val doc: PDDocument, val after: Long?) : Closeable {
        override fun close() = doc.close()
    }

    /**
     * PDFBox's reading of a PDF as it is written, which keeps what fonts put after it need to know of its
     * tables. PDFBox reads a cross-reference stream as far as it goes. Android 8's renderer leaves out a
     * whole subsection if even its last entry is missing, or if it runs past the last section's /Size.
     */
    private class AsWritten(source: RandomAccessRead, password: String, scratch: ScratchFile) : PDFParser(source, password, null, null, scratch) {
        /** Whether one of its cross-reference sections is a table, not a stream. */
        var hasTable = false
            private set

        /** Whether every cross-reference stream holds as many entries as it says. */
        var complete = true
            private set

        /** How large the last section's /Size has to be for the renderer to read all the others. */
        var reach = 0L
            private set

        init {
            isLenient = false
        }

        override fun parseXrefTable(startByteOffset: Long): Boolean {
            hasTable = true
            return super.parseXrefTable(startByteOffset)
        }

        override fun parseCOSStream(dic: COSDictionary): COSStream {
            val stream = super.parseCOSStream(dic)
            try {
                // PDFBox and the renderer take a stream for a cross-reference one by where it stands, with its
                // /Type or without: its /W tells it here.
                val listsObjects = dic.getCOSName(COSName.TYPE) == COSName.XREF || dic.containsKey(COSName.W)
                if (listsObjects && !holdsAllEntries(stream)) complete = false
                return stream
            } catch (t: Throwable) {
                IOUtils.closeQuietly(stream)
                throw t
            }
        }

        private fun holdsAllEntries(stream: COSStream): Boolean {
            val size = stream.getLong(COSName.SIZE, -1)
            if (size < 0) return false
            reach = maxOf(reach, size)
            // Without /Index there is one subsection, from 0 up to /Size.
            val index = stream.getItem(COSName.INDEX)
            var entries = 0L
            if (index != null) {
                if (index !is COSArray || index.size() % 2 != 0) return false
                for (i in 0 until index.size() step 2) {
                    val start = (index[i] as? COSInteger)?.longValue() ?: return false
                    val count = (index[i + 1] as? COSInteger)?.longValue() ?: return false
                    if (start < 0 || count <= 0 || count > Long.MAX_VALUE - maxOf(start, entries)) return false
                    reach = maxOf(reach, start + count)
                    entries += count
                }
            }
            if (entries == 0L) entries = size
            val widths = stream.getCOSArray(COSName.W) ?: return false
            if (widths.size() != 3) return false
            var width = 0L
            for (field in widths) {
                val bytes = (field as? COSInteger)?.longValue() ?: return false
                if (bytes < 0 || bytes > Int.MAX_VALUE) return false
                width += bytes
            }
            if (width == 0L) return false
            var length = 0L
            stream.createInputStream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    length += read
                }
            }
            return entries <= length / width
        }

        /** The larger /Size of its first and last sections. Only one is left in the trailer PDFBox gives. */
        fun size(): Long = listOfNotNull(xrefTrailerResolver.firstTrailer, xrefTrailerResolver.lastTrailer).maxOfOrNull { it.getLong(COSName.SIZE) } ?: -1
    }

    /** What [convertFonts] changed: the [objects] of the PDF that hold it, and how many [bytes] the CFF programs take. */
    private class Converted(val objects: Set<COSDictionary>, val bytes: Long)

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
     * As the other [open], with what [read] finds in [file], which [password] opens: where a copy has to be
     * made, one reading of the PDF serves both. [load] opens it where PDFBox has to mend it, or where only
     * [read] needs it. The caller closes the descriptor.
     */
    fun <T> open(file: File, password: String, load: () -> PDDocument, read: (PDDocument) -> T): Pair<T, ParcelFileDescriptor> {
        val found = ArrayList<T>(1)
        var descriptor = if (drawsType1) null else copyOf(file) {
            loaded(
                strict = { memory -> strictly(memory, password) { RandomAccessBufferedFileInputStream(file) } },
                mended = { load() },
            ).readAndCopy { pdf ->
                // The reader sees the PDF as it is. What it throws goes on to the caller.
                found.add(read(pdf.doc))
                attempt { copy(pdf) }
            }
        }
        try {
            // Its copy was kept, or the renderer reads Type 1 fonts itself: nothing was read for a copy.
            val value = if (found.isEmpty()) load().use(read) else found[0]
            // After PDFBox has read it: of a file that can't be read, the reader says what PDFBox finds.
            if (descriptor == null) descriptor = try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } catch (e: SecurityException) {
                throw IOException("Can't open the file", e)
            }
            return value to descriptor
        } catch (t: Throwable) {
            descriptor?.close()
            throw t
        }
    }

    /**
     * [copy] from its start, read at a position of its own: all the descriptors of a copy share one, which
     * the renderer moves as it draws.
     */
    private class Positioned(private val copy: ParcelFileDescriptor) : InputStream() {
        private var position = 0L
        private val one = ByteArray(1)

        override fun read(): Int = if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff

        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            if (offset < 0 || length < 0 || length > bytes.size - offset) throw IndexOutOfBoundsException()
            if (length == 0) return 0
            val count = try {
                Os.pread(copy.fileDescriptor, bytes, offset, length, position)
            } catch (e: ErrnoException) {
                throw IOException(e.message, e)
            }
            if (count <= 0) return -1
            position += count
            return count
        }

        override fun close() = copy.close()
    }

    /**
     * What Android's print system is given of [file], which needs no password: its preview comes from
     * the same renderer. Call it off the main thread, as [open].
     */
    fun stream(file: File): InputStream = printCopy { copyOf(file, again = true) }?.let(::Positioned) ?: FileInputStream(file)

    /**
     * As the other [stream], for a PDF that is open: [drawn] gives what it is drawn from, or null once it is
     * closed. The copy kept by its path isn't relied on for a PDF read in the second it was written, as one
     * just opened often is: another would be made for the print. A PDF that is drawn as it is goes by its
     * path all the same: where no copy could be made for drawing, the print tries once more, and each print
     * after it has that copy.
     */
    fun stream(file: File, drawn: () -> ParcelFileDescriptor?): InputStream {
        val own = (if (drawsType1) null else drawn()) ?: return stream(file)
        if (!isItself(own, file)) return Positioned(own)
        own.close()
        return stream(file)
    }

    /** Whether [descriptor] is of [file] itself, not of a copy of it. */
    private fun isItself(descriptor: ParcelFileDescriptor, file: File): Boolean = try {
        val open = Os.fstat(descriptor.fileDescriptor)
        val named = Os.stat(file.path)
        open.st_ino == named.st_ino && open.st_dev == named.st_dev
    } catch (_: ErrnoException) {
        // Gone or replaced: what is drawn is all there is to print.
        false
    }

    /**
     * As the first [stream], for a PDF that isn't Usugami's own file: [open] gives it, as often as it is asked.
     * It has no path to keep a copy by, so each print makes its own.
     */
    fun stream(open: () -> InputStream): InputStream {
        val copy = printCopy {
            madeFrom {
                // One that isn't as it should be is asked for once more: its app gives it from the start only.
                loaded(
                    strict = { memory -> strictly(memory) { scratch -> open().use { scratch.createBuffer(it) } } },
                    mended = { memory -> open().use { PDDocument.load(it, memory) } },
                )
            }.copy
        }
        return if (copy == null) open() else ParcelFileDescriptor.AutoCloseInputStream(copy)
    }

    /**
     * A copy for paper, or null when none is needed or the storage is too full for one. Most PDFs lack
     * nothing without one, and the print screen shows how the others come out before they are printed.
     */
    private fun printCopy(copy: () -> ParcelFileDescriptor?): ParcelFileDescriptor? = try {
        if (drawsType1) null else copy()
    } catch (e: Exception) {
        if (!e.isOutOfSpace()) throw e
        null
    }

    /**
     * The copy kept of [file], or the one [make] gives, which is then kept. Null for a PDF drawn as it is.
     * A failed attempt is kept too, or each thumbnail would read the PDF through. For paper it is tried [again].
     */
    @Synchronized
    private fun copyOf(file: File, again: Boolean = false, make: () -> Made = { madeFrom { loaded(file) } }): ParcelFileDescriptor? {
        val known = opened[file.path]
        if (known != null && known.isOf(file)) {
            if (!again || !known.failed) return known.copy?.dup()
        } else {
            opened.remove(file.path)?.copy?.close()
        }
        val length = file.length()
        val written = file.lastModified()
        val read = System.currentTimeMillis()
        val made = make()
        opened[file.path] = Opened(length, written, read, made)
        while (opened.size > KEPT) {
            val oldest = opened.entries.iterator()
            oldest.next().value.copy?.close()
            oldest.remove()
        }
        return made.copy?.dup()
    }

    /** What [make] gives once the PDF is closed. */
    private fun Loaded.readAndCopy(make: (Loaded) -> Made = ::copy): Made {
        var made: Made? = null
        try {
            return use { pdf -> make(pdf).also { made = it } }
        } catch (t: Throwable) {
            // PDFBox failed to close the PDF: its copy reaches nobody who would close it.
            made?.copy?.close()
            throw t
        }
    }

    /** A PDF that [load] can't read is drawn as it is too. */
    private fun madeFrom(load: () -> Loaded): Made = attempt { load().readAndCopy() }

    /** What [make] gives, or [Made.FAILED] for the PDF to be drawn as it is. */
    private fun attempt(make: () -> Made): Made = try {
        make()
    } catch (e: Exception) {
        // But for the storage running full: letters would then be missing without a word.
        if (e.isOutOfSpace()) throw e
        Made.FAILED
    } catch (_: LinkageError) {
        Made.FAILED
    } catch (_: StackOverflowError) {
        Made.FAILED
    } catch (_: OutOfMemoryError) {
        Made.FAILED
    }

    /** The [copy] of the PDF [load] opens, given its room to work, written whole. */
    @VisibleForTesting
    internal fun converted(load: (MemoryUsageSetting) -> PDDocument): ParcelFileDescriptor? = Loaded(load(memory()), null).readAndCopy().copy

    /**
     * A copy of [pdf] with its Type 1 fonts as CFF ones, open and without a name. No copy when it has none
     * that can be read. The fonts are put after the PDF as it is where they can be. It is then copied
     * in one go, where PDFBox would write it again object by object.
     */
    private fun copy(pdf: Loaded): Made {
        val doc = pdf.doc
        val fonts = convertFonts(doc)
        if (fonts.objects.isEmpty()) return Made(null)
        // PDFBox holds all it adds in memory, twice.
        if (pdf.after != null && fonts.bytes <= MOST_ADDED) try {
            doc.document.highestXRefObjectNumber = pdf.after
            return written { doc.saveIncremental(it, fonts.objects) }
        } catch (_: Exception) {
            // What PDFBox can't add to, such as a PDF whose /ID is made of references, is written whole.
            // Even where the storage ran full this may fit, as each font is in it only once.
        } catch (_: OutOfMemoryError) {
            // Written whole, it goes to the storage as it is made.
        }
        doc.isAllSecurityToBeRemoved = true
        return written(doc::save)
    }

    /** What [write] gives, in a file that is open and without a name. */
    private fun written(write: (OutputStream) -> Unit): Made {
        val file = File.createTempFile("drawn", ".pdf")
        var copy: ParcelFileDescriptor? = null
        try {
            copy = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            // Buffered: PDFBox writes every number and space by itself.
            file.outputStream().buffered().use { out ->
                // Without its name before anything is in it, so nothing stays if Usugami is closed meanwhile.
                file.delete()
                write(out)
            }
            return Made(copy)
        } catch (t: Throwable) {
            copy?.close()
            throw t
        } finally {
            file.delete()
        }
    }

    /** PDFBox's room to work. */
    private fun memory(): MemoryUsageSetting {
        // In the app's cache, where java.io.tmpdir is; what PDFBox leaves when Usugami is closed meanwhile is
        // deleted with the rest of this folder (see PdfToolsEngine.clearScratch).
        return pdfScratch(File(System.getProperty("java.io.tmpdir")!!, "pdfbox").apply { mkdirs() })
    }

    /** [file], which needs no password, read for a copy. */
    private fun loaded(file: File): Loaded = loaded(
        strict = { memory -> strictly(memory) { RandomAccessBufferedFileInputStream(file) } },
        mended = { memory -> PDDocument.load(file, memory) },
    )

    /**
     * What [strict] reads of a PDF as it is written, or what [mended] does where that isn't enough, each given
     * PDFBox's room to work. Nothing is put after one that was mended: the renderer would not mend it so. PDFBox
     * mends a PDF unless told not to: it checks every place its tables list, and searches the whole file byte
     * by byte once it names an object it lacks. Papers made with LaTeX often name one, which is allowed and
     * means that nothing is there.
     */
    private fun loaded(strict: (MemoryUsageSetting) -> Loaded, mended: (MemoryUsageSetting) -> PDDocument): Loaded {
        val memory = memory()
        val asWritten = try {
            val pdf = strict(memory)
            try {
                if (sameAsMended(pdf.doc)) pdf else null.also { pdf.close() }
            } catch (t: Throwable) {
                pdf.close()
                throw t
            }
        } catch (_: Exception) {
            // Also where it tells of a full storage: PDFBox puts what it finds in a PDF into what it says of a
            // failure, and the other reading comes upon a full storage itself.
            null
        } catch (_: LinkageError) {
            null
        } catch (_: StackOverflowError) {
            null
        }
        return asWritten ?: Loaded(mended(memory), null)
    }

    /**
     * The PDF [source] opens, given PDFBox's room to work, as it is written. Fails where PDFBox would
     * have to mend it. An object no table lists may still be in the file, where PDFBox's mending finds
     * it. Without it even a page's whole contents could be missing.
     */
    private fun strictly(memory: MemoryUsageSetting, password: String = "", source: (ScratchFile) -> RandomAccessRead): Loaded {
        val scratch = ScratchFile(memory)
        var read: RandomAccessRead? = null
        var doc: PDDocument? = null
        try {
            read = source(scratch)
            // The renderer counts every place in the file from the header, PDFBox from the first byte: they
            // are the same only where the PDF starts with its header.
            if (HEADER.any { read.read() != it.code }) throw IOException("The PDF doesn't start with its header")
            read.seek(0)
            val parser = AsWritten(read, password, scratch)
            parser.parse()
            doc = parser.pdDocument
            val missing = doc.document.objects.mapNotNullTo(HashSet()) { item ->
                if (item.`object` == null || item.`object` is COSNull) item.objectNumber else null
            }
            if (missing.isNotEmpty()) {
                for (key in doc.document.xrefTable.keys) missing.remove(key.number)
                if (hasObject(read, missing)) throw IOException("An object is missing from the tables")
            }
            return Loaded(doc, after(parser))
        } catch (t: Throwable) {
            if (doc != null) IOUtils.closeQuietly(doc) else {
                IOUtils.closeQuietly(read)
                IOUtils.closeQuietly(scratch)
            }
            throw t
        }
    }

    /**
     * Whether [source] has an object under one of [numbers], written as PDFBox's search knows one: its number,
     * a generation and `obj`, with white space between them. It is read once for all of them, in large pieces,
     * and only where `obj` stands is what comes before it looked at, in the piece and in the end of the one
     * before it.
     */
    private fun hasObject(source: RandomAccessRead, numbers: Set<Long>): Boolean {
        val largest = numbers.maxOrNull() ?: return false
        val window = ByteArray(SEEN_BEFORE + DEFAULT_BUFFER_SIZE)
        // Nothing comes before the file: no digit, and no white space.
        window.fill('%'.code.toByte(), 0, SEEN_BEFORE)
        source.seek(0)
        while (true) {
            val count = source.read(window, SEEN_BEFORE, window.size - SEEN_BEFORE)
            if (count <= 0) return false
            for (i in SEEN_BEFORE until SEEN_BEFORE + count) {
                if (window[i] == 'j'.code.toByte() && window[i - 1] == 'b'.code.toByte() && window[i - 2] == 'o'.code.toByte() &&
                    isNamed(window, i - 3, numbers, largest)
                ) return true
            }
            System.arraycopy(window, count, window, 0, SEEN_BEFORE)
        }
    }

    /**
     * Whether one of [numbers], none above [largest], then white space, a generation and white space end at
     * [end] in [window]. Any generation will do, and so does a start too far back to be in the window: all that
     * follows is that the mended reading is used.
     */
    private fun isNamed(window: ByteArray, end: Int, numbers: Set<Long>, largest: Long): Boolean {
        var at = end
        // From the end: white space, the generation, white space.
        for (digits in booleanArrayOf(false, true, false)) {
            val from = at
            while (at >= 0 && if (digits) isDigit(window[at]) else isWhite(window[at])) at--
            if (at < 0) return true
            if (at == from) return false
        }
        val last = at
        while (at >= 0 && isDigit(window[at])) at--
        if (at < 0) return true
        if (at == last) return false
        var number = 0L
        for (i in at + 1..last) {
            number = number * 10 + (window[i] - '0'.code)
            if (number > largest) return false
        }
        return number in numbers
    }

    private fun isDigit(byte: Byte) = byte >= '0'.code && byte <= '9'.code

    /** White space as PDFBox's search takes it. */
    private fun isWhite(byte: Byte) = when (byte.toInt()) {
        0, 9, 10, 12, 13, 32 -> true
        else -> false
    }

    /** See [Loaded.after]. A subsection the renderer would leave out may hold even the catalog. */
    private fun after(pdf: AsWritten): Long? {
        val cos = pdf.document
        val trailer = cos.trailer
        // What is added would have to be locked as the rest is.
        if (cos.isEncrypted) return null
        if (!pdf.complete) return null
        // PDFBox adds the kind of cross-reference section the last one is. Android 8's renderer can't go from one
        // kind on to the other, nor does PDFBox add one that is both (/XRefStm). /W is in the trailer only of a
        // PDF with a stream among its sections.
        val oneKind = if (cos.isXRefStream) !pdf.hasTable else !trailer.containsKey(COSName.W) && !trailer.containsKey(COSName.XREF_STM)
        if (!oneKind) return null
        // PDFBox counts on from the highest number the tables list. One the PDF only names, for an object it
        // lacks, or one within its /Size would then come to mean a font.
        val highest = maxOf(
            maxOf(cos.highestXRefObjectNumber, pdf.size() - 1, trailer.getLong(COSName.SIZE) - 1),
            pdf.reach - 1,
            cos.objects.maxOfOrNull { it.objectNumber } ?: 0,
            cos.xrefTable.keys.maxOfOrNull { it.number } ?: 0,
        )
        return highest.takeIf { it < MOST_NUMBERS }
    }

    /**
     * Whether [doc], read as it is written, lacks nothing that PDFBox's mending could find and that shows,
     * such as a page its tables don't list, or an object they list under another generation than the PDF
     * names it by. The renderer finds it by the number alone. Where the tables list two generations it
     * takes the last, which may be another object than the one PDFBox reads.
     */
    private fun sameAsMended(doc: PDDocument): Boolean {
        if (doc.numberOfPages != doc.pages.count()) return false
        val listed = doc.document.xrefTable.keys
        val numbers = listed.mapTo(HashSet()) { it.number }
        if (numbers.size < listed.size) return false
        return doc.document.objects.none { item ->
            (item.`object` == null || item.`object` is COSNull) && item.objectNumber in numbers && COSObjectKey(item) !in listed
        }
    }

    /** Writes the Type 1 programs of [doc]'s fonts as CFF, those that can be read. */
    private fun convertFonts(doc: PDDocument): Converted {
        val made = HashMap<COSStream, COSStream?>()
        val changed = LinkedHashSet<COSDictionary>()
        fun convert(descriptor: COSBase?, owner: COSDictionary) {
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
            changed += owner
        }
        for (item in doc.document.objects.toList()) {
            val dictionary = item.`object` as? COSDictionary ?: continue
            convert(dictionary, dictionary)
            // One written inside its font, which is then the object that changed. Any other has its own turn.
            val descriptor = dictionary.getItem(COSName.FONT_DESC)
            if (descriptor !is COSObject) convert(descriptor, dictionary)
        }
        return Converted(changed, made.values.sumOf { it?.length ?: 0 })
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

    /** How many bytes of fonts are put after a PDF at most. With more, its copy is written whole. */
    private const val MOST_ADDED = 8L * 1024 * 1024

    /** How much of a piece of a PDF is kept for the search of the next: more than an object's number and generation take. */
    private const val SEEN_BEFORE = 64

    /** The object number up to which fonts are put after a PDF: Android 8's renderer reads none from 1048576 on. */
    private const val MOST_NUMBERS = 1_000_000L

    /** How many PDFs are remembered: the one shown and the one before it. Each copy takes about the PDF's own room. */
    private const val KEPT = 2
}
