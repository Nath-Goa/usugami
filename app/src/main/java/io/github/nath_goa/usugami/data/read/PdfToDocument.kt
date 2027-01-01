package io.github.nath_goa.usugami.data.read

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import io.github.nath_goa.usugami.core.OutputType
import io.github.nath_goa.usugami.core.flow.DocxWriter
import io.github.nath_goa.usugami.core.flow.EpubWriter
import io.github.nath_goa.usugami.core.flow.FlowBookmark
import io.github.nath_goa.usugami.core.flow.FlowBuilder
import io.github.nath_goa.usugami.core.flow.FlowDocument
import io.github.nath_goa.usugami.core.flow.FlowPageInput
import io.github.nath_goa.usugami.core.flow.PagePicture
import io.github.nath_goa.usugami.core.isOutOfSpace
import io.github.nath_goa.usugami.core.made
import io.github.nath_goa.usugami.core.page.ExportText
import io.github.nath_goa.usugami.data.files.PdfFile
import io.github.nath_goa.usugami.data.redact.shownFrame
import io.github.nath_goa.usugami.data.tools.PageRendering
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfToolsEngine
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.IdentityHashMap
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// PDF to EPUB and PDF to Word, in the engine: a PDF's pages as a file whose text flows, an e-book or a document to edit.

/** What PDF to EPUB or PDF to Word makes: an EPUB e-book, or a Word document; [type] is its file's. */
enum class DocumentKind(val type: OutputType) {
    EPUB(OutputType.EPUB),
    WORD(OutputType.DOCX),
}

class DocumentOutcome(val file: PdfFile, val report: DocumentReport)

/**
 * What the notes say of the pages chosen (zero-based, in order). Each page is in at most one of
 * the first four lists. A page in none had its text read from the PDF or had nothing on it at all.
 * - [asPictures]: the pages that had no text to read, nor text recognition to read them (none in
 *   this edition, or left off), or on which it found none: each is in the file as a picture of itself.
 * - [read]: the pages text recognition read, their text in the file as text.
 * - [failed]: the pages text recognition failed on or never got to: each is in the file as a picture of itself.
 * - [pagesLeftOut]: the pages with no text to read that couldn't be drawn either: nothing of them is in the file.
 * - [formsOrComments]: the pages with form fields or comments (see [withFormsOrComments]), whose
 *   text and looks are not in the file.
 * - [withoutRunning]: running headers, footers and page numbers were left out.
 * - [picturesLeftOut]: how many pictures were left out because they couldn't be decoded, or memory ran out
 *   (not those of a page put in as a picture of itself, which shows them).
 */
class DocumentReport(
    val asPictures: List<Int>,
    val read: List<Int>,
    val failed: List<Int>,
    val pagesLeftOut: List<Int>,
    val formsOrComments: List<Int>,
    val withoutRunning: Boolean,
    val picturesLeftOut: Int,
)

/**
 * The zero-based [pages] of [input] (sorted, each once, at least one) as one file of [kind] whose
 * text flows (see [FlowDocument]), in place of the files made before, named after [typedName]
 * ("Report.epub", "Report.docx"): their text in reading order as paragraphs, headings, lists and
 * tables, with the pictures they show, read from the PDF with its password. A page without text to
 * read is read with text recognition when [ocr] is given, in [language], as [pagesToText] does (the
 * engine readied, and its model downloaded, only once a page needs it); otherwise, and when
 * recognition fails on it, the page goes in as a picture of itself. A page, a picture or a font that
 * can't be read never fails the whole run: what was left out is said in the [DocumentOutcome].
 *
 * [check] is called often and throws to stop; [onProgress] is told before each page, while text
 * recognition downloads and while the file is written. Throws [NoTextFound] when there is nothing
 * at all to write (no text, no picture, no page drawn), the [OcrUnavailableException] of an engine
 * that can't get ready, and an IOException when the file can't be written, or the storage runs full.
 *
 * If it fails or is stopped, nothing it made is left behind; the pictures it takes out wait in a
 * folder of their own beside the file and go when it ends, however it ends. As for [pagesToText],
 * once its output has started it never empties the output folder (text recognition suspends, and
 * the next run may own the folder by then): on a throw, a cancel too, it deletes its own files and
 * folder only; and nothing suspends between its last check for a cancel and its return.
 */
internal suspend fun PdfToolsEngine.pagesToDocument(
    input: PdfInput,
    pages: List<Int>,
    kind: DocumentKind,
    ocr: OcrEngine?,
    language: OcrLanguage,
    typedName: String,
    check: () -> Unit,
    onProgress: (ExportProgress) -> Unit,
): DocumentOutcome {
    require(pages.isNotEmpty() && pages.first() >= 0 && pages.last() < input.pageCount && pages.zipWithNext().all { (a, b) -> a < b }) {
        "Pages $pages aren't sorted, each once, within the PDF's ${input.pageCount}"
    }
    val name = documentName(typedName, kind)
    val target = newOutput { outputFile(name, kind.type) }
    // A folder of this run's own: the next run, which may own the output folder while recognition suspends, makes its own.
    val media = File(target.parentFile, "pictures-${UUID.randomUUID()}.tmp")
    var writing = false
    try {
        if (media.exists() || !media.made().isDirectory) throw IOException("Couldn't make the folder of pictures")
        val reading = readFlowDocument(input, pages, ocr, language, name, media, check, onProgress)
        val document = reading.document ?: throw NoTextFound(recognitionFailed = reading.report.failed.isNotEmpty())
        check()
        onProgress(ExportProgress(ExportProgress.Stage.WRITE_FILE, 0, 0))
        // The last check for a cancel: nothing suspends from here on.
        currentCoroutineContext().ensureActive()
        writing = true
        FileOutputStream(target).buffered().use { out -> writeDocument(kind, document, media, out, check) }
        val pageCount = document.blocks.mapTo(HashSet()) { it.page }.size
        return DocumentOutcome(PdfFile(target, pageCount = pageCount, originalBytes = 0), reading.report)
    } catch (t: Throwable) {
        if (writing) target.delete()
        throw t
    } finally {
        media.deleteRecursively()
    }
}

/** Writes [document], its pictures in [media], into [out] as [kind]. */
internal fun writeDocument(kind: DocumentKind, document: FlowDocument, media: File, out: OutputStream, check: () -> Unit) {
    when (kind) {
        DocumentKind.EPUB -> EpubWriter.write(document, media, out, check)
        DocumentKind.WORD -> DocxWriter.write(document, media, out, check)
    }
}

/** The file's name without its ending, as typed: "Report", "Report.epub" and "Report.pdf" are "Report"; a blank one is "Usugami". */
private fun documentName(typed: String, kind: DocumentKind): String {
    val trimmed = typed.trim().trimEnd { it.isWhitespace() || it == '.' }
    val ending = ".${kind.type.extension}"
    return ExportText.baseName(if (trimmed.endsWith(ending, ignoreCase = true)) trimmed.dropLast(ending.length) else trimmed)
}

/** What [readFlowDocument] read, with a null [document] when there was nothing to put in one. */
internal class FlowReading(val document: FlowDocument?, val report: DocumentReport)

/** A page drawn as a picture of itself is drawn this many pixels to the inch… */
private const val PAGE_DPI = 150f

/** …with no more pixels than this, nor more on a side. */
private const val PAGE_PIXELS = 4_000_000f
private const val PAGE_SIDE = 4000f

/** A page renderer draws this many pages or pictures at most before it is made again (see LazyDrawer). */
private const val RENDERER_PAGES = 16

/** The deepest bookmark read, and how many are read at most. */
private const val BOOKMARK_DEPTH = 32
private const val MAX_BOOKMARKS = 10_000

/** A BCP 47 tag, as a PDF's /Lang should be. */
private val LANGUAGE_TAG = Regex("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*")

/**
 * Reads the zero-based [pages] of [input] into a [FlowDocument] named [name], its pictures written
 * into [media] (a folder that is there), as [pagesToDocument] says, without writing the file: what
 * PDF to EPUB and PDF to Word make their files of.
 *
 * In two passes. First the PDF, read with its password: its title, author, language and bookmarks;
 * each page's lines (see [PageLineReader], with [PageLineReader.flow]) and the pictures it shows
 * (see [DocumentPictures]), the pages told to [onProgress] as [ExportProgress.Stage.READ_PAGES].
 * A page has text to read when it has letters (see [PageLines.hasText]), or any letter or digit and
 * no picture covering it. Then the pages with none, that were drawn on (contents, or a form field or
 * comment shown): read by text recognition when [ocr] is given, as [pagesToText] reads them, with
 * the pictures they show; and those it didn't read, or all of them without it, drawn as pictures of
 * themselves (see [PAGE_DPI]), except a page that comes out all white, which is blank. A page that
 * can't be read is one with no text to read. So is, without a note, a page a picture covers whose
 * text is all running headers and footers (see [FlowBuilder.runningOnly]): a photo in a book.
 */
internal suspend fun PdfToolsEngine.readFlowDocument(
    input: PdfInput,
    pages: List<Int>,
    ocr: OcrEngine?,
    language: OcrLanguage,
    name: String,
    media: File,
    check: () -> Unit,
    onProgress: (ExportProgress) -> Unit,
): FlowReading {
    val drawing = LazyDrawer(input) { viewOf(input, check) }
    try {
        val pictures = DocumentPictures(media) { drawing.drawer() }
        val inputs = HashMap<Int, FlowPageInput>()
        val sizes = HashMap<Int, Pair<Float, Float>>()
        // The pages with no text to read that were drawn on, and the pictures each shows (with text recognition only).
        val noText = ArrayList<Int>()
        // The pages with text that a picture covers (see FlowBuilder.runningOnly).
        val covered = HashSet<Int>()
        val noTextPictures = HashMap<Int, List<PagePicture>>()
        var annotated: Set<Int> = emptySet()
        val started = HashSet<Int>()
        var title: String? = null
        var author: String? = null
        var documentLanguage: String? = null
        var bookmarks: List<FlowBookmark> = emptyList()
        load(input.file, input.password).use { doc ->
            annotated = withFormsOrComments(doc, pages)
            title = metadata { doc.documentInformation?.title }
            author = metadata { doc.documentInformation?.author }
            documentLanguage = metadata { doc.documentCatalog.language }?.let(::languageTag)
            bookmarks = bookmarksOf(doc, pages, check)
            for (index in pages) {
                val frame = doc.getPage(index).shownFrame()
                sizes[index] = frame.shownWidth to frame.shownHeight
            }
            val unread = HashSet<Int>()
            PageLineReader(
                pages.toSet(),
                onStart = { index ->
                    started += index
                    check()
                    onProgress(ExportProgress(ExportProgress.Stage.READ_PAGES, pages.binarySearch(index), pages.size))
                },
                flow = true,
            ) { index, lines ->
                if (lines == null) {
                    unread += index
                    return@PageLineReader
                }
                val page = doc.getPage(index)
                val frame = page.shownFrame()
                val shown = try {
                    pictures.shownOn(page, frame)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (e.isOutOfSpace()) throw e
                    emptyList()
                }
                val coveredPage = shown.any { it.box.width() >= FlowBuilder.COVERING * frame.shownWidth && it.box.height() >= FlowBuilder.COVERING * frame.shownHeight }
                val hasText = lines.hasText || !coveredPage && (lines.lines.any { ExportText.hasText(it.text) } || lines.turned.any { t -> t.lines.any { ExportText.hasText(it.text) } })
                if (!hasText && ocr == null) {
                    noText += index
                    return@PageLineReader
                }
                // A picture that covers the page (a scan under its text layer, or one text recognition is to read) is left out before
                // it is decoded: on a page with text FlowBuilder leaves it out, and a page without is put in as a picture of itself.
                val kept = shown.filter { picture ->
                    val box = picture.box
                    val covering = box.width() >= FlowBuilder.COVERING * frame.shownWidth && box.height() >= FlowBuilder.COVERING * frame.shownHeight
                    box.width() >= FlowBuilder.MIN_PICTURE && box.height() >= FlowBuilder.MIN_PICTURE && !covering
                }
                val taken = kept.mapNotNull { pictures.take(it, index, frame, check) }
                if (hasText) {
                    inputs[index] = FlowPageInput(index, frame.shownWidth, frame.shownHeight, lines.lines, lines.turned, taken)
                    if (coveredPage) covered += index
                } else {
                    noText += index
                    noTextPictures[index] = taken
                }
            }.read(doc)
            // A page that couldn't be read, or wasn't started but shows a form field or a comment, is drawn.
            for (index in pages) if (index in unread || index !in started && index in annotated) noText += index
            noText.sort()
        }

        val asPictures = ArrayList<Int>()
        val read = ArrayList<Int>()
        val failed = ArrayList<Int>()
        val pagesLeftOut = ArrayList<Int>()
        val drawnWhole = HashSet<Int>()
        // A picture covering a page whose text is all running lines, as a photo with the book's title and its number under it
        // is, was left out above as the scan under a text layer: the page goes in as a picture of itself, with no note.
        val plates = if (covered.isEmpty()) emptyList() else FlowBuilder.runningOnly(pages.mapNotNull { inputs[it] }).filter { it in covered }
        if (noText.isNotEmpty() || plates.isNotEmpty()) {
            if (ocr != null && noText.isNotEmpty()) {
                ocr.ensureReady(language) { fraction ->
                    check()
                    onProgress(ExportProgress(ExportProgress.Stage.DOWNLOAD_OCR, if (fraction == null) 0 else (fraction * 100).toInt(), if (fraction == null) 0 else 100))
                }
                check()
                val drawer = drawing.drawer()
                if (drawer == null) {
                    failed += noText
                } else {
                    ocr.open(language).use { recognizer ->
                        for ((done, index) in noText.withIndex()) {
                            currentCoroutineContext().ensureActive()
                            check()
                            onProgress(ExportProgress(ExportProgress.Stage.READ_SCANS, done, noText.size))
                            val (width, height) = sizes.getValue(index)
                            val lines = try {
                                // Null only when it couldn't be made again: the page fails as one that couldn't be drawn.
                                val current = drawing.drawer() ?: throw IOException("The PDF renderer couldn't be made again")
                                val picture = drawForReading(current.renderer, index)
                                val toPointsX = width / picture.width
                                val toPointsY = height / picture.height
                                // The recognizer recycles the picture once it is done with it.
                                ScannedLines.of(recognizer.recognize(picture), toPointsX, toPointsY)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: OcrUnavailableException) {
                                // The model went since it was ready: no page after this one can be read either.
                                failed += noText.subList(done, noText.size)
                                break
                            } catch (_: Exception) {
                                failed += index
                                continue
                            } catch (_: OutOfMemoryError) {
                                failed += index
                                continue
                            }
                            if (lines.any { ExportText.hasText(it.text) }) {
                                inputs[index] = FlowPageInput(index, width, height, lines, pictures = noTextPictures[index].orEmpty())
                                read += index
                            } else {
                                asPictures += index
                            }
                        }
                    }
                }
            } else {
                asPictures += noText
            }
            // The pages to put in as pictures of themselves. The pictures taken from them for text recognition
            // stay in the folder: a page with text may show the same image, from the same file (see DocumentPictures).
            val toDraw = (asPictures + failed + plates).sorted()
            val drawer = if (toDraw.isEmpty()) null else drawing.drawer()
            for ((done, index) in toDraw.withIndex()) {
                check()
                onProgress(ExportProgress(ExportProgress.Stage.IMAGES, done, toDraw.size))
                val (width, height) = sizes.getValue(index)
                val current = if (drawer == null) null else drawing.drawer()
                val drawn = if (current == null) null else drawWholePage(current, index, width, height, media)
                when {
                    // A photo page that can't be drawn keeps its running lines, which go: nothing of it is in the file.
                    drawn == null -> {
                        asPictures.remove(index)
                        failed.remove(index)
                        pagesLeftOut += index
                    }
                    drawn.isEmpty() -> {
                        // All white: a blank page, in none of the lists.
                        asPictures.remove(index)
                        failed.remove(index)
                    }
                    else -> {
                        // A photo page keeps its lines, to tell the other pages' running lines as before.
                        inputs[index] = FlowPageInput(index, width, height, lines = inputs[index]?.lines.orEmpty(), wholePage = drawn)
                        drawnWhole += index
                    }
                }
            }
        }

        check()
        val built = FlowBuilder.build(pages.mapNotNull { inputs[it] }, title, author, documentLanguage, name, bookmarks, check)
        // Drawn from a view, a page shows its form fields and comments: on its picture, or to text recognition.
        val annotationsDrawn = drawing.annotationsDrawn
        val formsOrComments = annotated.filter { !(annotationsDrawn && (it in drawnWhole || it in read)) }.sorted()
        val report = DocumentReport(
            asPictures.sorted(), read, failed.sorted(), pagesLeftOut.sorted(), formsOrComments, built.withoutRunning,
            pictures.leftOutOn(inputs.filterValues { it.wholePage == null }.keys),
        )
        return FlowReading(built.document, report)
    } finally {
        drawing.close()
    }
}

/**
 * The renderer of a PDF's view (see viewOf), made the first time it is asked for: null when it
 * couldn't be made (it is asked for no more then), or reads another number of pages than the PDF.
 * The storage running full while the view is made fails as it is. Asked for once for each page or
 * picture it draws, it is made again after [RENDERER_PAGES] of them: Android's renderer keeps what it
 * read of each page it drew, a scan's whole picture too, until it is closed, so a long scan's memory
 * outside the Java heap grew by its file's size (163 MB for a 103 MB scan of 112 pages).
 */
private class LazyDrawer(private val original: PdfInput, private val view: () -> PdfInput) {
    private var made: PageDrawer? = null
    private var tried = false

    /** The view [made] draws, once it is made, and how many times [made] has been asked for. */
    private var viewed: PdfInput? = null
    private var asked = 0

    /** Whether the view draws the PDF's form fields and comments: it isn't the PDF itself. */
    var annotationsDrawn = false
        private set

    fun drawer(): PageDrawer? {
        val current = made
        val input = viewed
        if (current != null && input != null && ++asked > RENDERER_PAGES) {
            asked = 1
            made = null
            current.close()
            made = open(input)
            return made
        }
        if (tried) return made
        tried = true
        made = try {
            val input = view()
            viewed = input
            val drawer = open(input) ?: return null
            if (drawer.renderer.pageCount != original.pageCount) {
                drawer.close()
                null
            } else {
                annotationsDrawn = input.path != original.path
                drawer
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.isOutOfSpace()) throw e
            null
        }
        return made
    }

    private fun open(input: PdfInput): PageDrawer? = try {
        PageDrawer(input)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.isOutOfSpace()) throw e
        null
    }

    fun close() {
        made?.close()
        made = null
    }
}

/**
 * Page [index] of [drawer], [width] × [height] points as shown, drawn on white at [PAGE_DPI] (fewer
 * pixels for a big page, and half as many each time memory runs out) into [media] as a JPEG: its
 * file's name, "" when the page came out all white, null when it couldn't be drawn. A failure to
 * write the file goes up as it is.
 */
private fun drawWholePage(drawer: PageDrawer, index: Int, width: Float, height: Float, media: File): String? {
    if (!(width > 0f && height > 0f)) return null
    var scale = minOf(PAGE_DPI / 72f, PAGE_SIDE / width, PAGE_SIDE / height, sqrt(PAGE_PIXELS / (width * height)))
    repeat(3) {
        var bitmap: Bitmap? = null
        try {
            bitmap = createBitmap(max(1, (width * scale).roundToInt()), max(1, (height * scale).roundToInt()))
            bitmap.eraseColor(Color.WHITE)
            drawer.renderer.openPage(index).use { page -> PageRendering.render(page, bitmap, width, height) }
            bitmap.setHasAlpha(false)
            if (allWhite(bitmap)) return ""
            val file = "page%04d.jpg".format(Locale.ROOT, index + 1)
            writePicture(bitmap, File(media, file), png = false)
            return file
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            // The file, not the page.
            throw e
        } catch (_: OutOfMemoryError) {
            scale /= sqrt(2f) * 1.0001f
        } catch (_: Exception) {
            return null
        } finally {
            bitmap?.recycle()
        }
    }
    return null
}

/** Whether every pixel of [bitmap] is white. */
private fun allWhite(bitmap: Bitmap): Boolean {
    val row = IntArray(bitmap.width)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        for (pixel in row) if (pixel != Color.WHITE) return false
    }
    return true
}

/** What [read] gives of a document's metadata; null when it can't be read, or says nothing. */
private inline fun metadata(read: () -> String?): String? = try {
    read()?.trim()?.takeIf { it.isNotEmpty() }
} catch (_: RuntimeException) {
    null
}

/** [lang], a PDF's /Lang, as a BCP 47 tag ("en_GB" as "en-GB"); null when it isn't one. */
private fun languageTag(lang: String): String? {
    val tag = lang.trim().replace('_', '-')
    if (!LANGUAGE_TAG.matches(tag)) return null
    val known = Locale.forLanguageTag(tag).toLanguageTag()
    return if (known == "und") null else known
}

/**
 * The bookmarks of [doc] that lead to one of [pages], in their order, each at its depth (1 for the
 * top ones): at most [MAX_BOOKMARKS], none deeper than [BOOKMARK_DEPTH], each once (a damaged
 * outline may loop). Bookmarks that can't be read, or lead nowhere, are left out.
 */
private fun bookmarksOf(doc: PDDocument, pages: List<Int>, check: () -> Unit): List<FlowBookmark> {
    val outline = try { doc.documentCatalog.documentOutline } catch (_: Exception) { null } ?: return emptyList()
    val indexOf = IdentityHashMap<COSBase, Int>()
    try {
        doc.pages.forEachIndexed { i, page -> indexOf[page.cosObject] = i }
    } catch (_: RuntimeException) {
        return emptyList()
    }
    val wanted = pages.toHashSet()
    val found = ArrayList<FlowBookmark>()
    val seen = IdentityHashMap<COSBase, Boolean>()
    var visited = 0
    fun visit(node: PDOutlineNode, level: Int) {
        if (level > BOOKMARK_DEPTH) return
        var child = try { node.firstChild } catch (_: RuntimeException) { null }
        while (child != null && found.size < MAX_BOOKMARKS && visited < 4 * MAX_BOOKMARKS) {
            if (seen.put(child.cosObject, true) != null) break
            if (++visited % 200 == 0) check()
            val page = try { child.findDestinationPage(doc) } catch (_: Exception) { null }
            val index = page?.let { indexOf[it.cosObject] }
            val title = try { child.title } catch (_: RuntimeException) { null }
            if (index != null && index in wanted && title != null) found += FlowBookmark(title, level, index)
            visit(child, level + 1)
            child = try { child.nextSibling } catch (_: RuntimeException) { null }
        }
    }
    visit(outline, 1)
    return found
}
