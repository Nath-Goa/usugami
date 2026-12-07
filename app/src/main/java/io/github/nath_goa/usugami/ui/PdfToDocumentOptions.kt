package io.github.nath_goa.usugami.ui

import android.app.Application
import android.content.res.Resources
import android.os.Parcelable
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import io.github.nath_goa.usugami.BuildConfig
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.ExportText
import io.github.nath_goa.usugami.core.FileNames
import io.github.nath_goa.usugami.core.isOutOfSpace
import io.github.nath_goa.usugami.data.AppLanguage
import io.github.nath_goa.usugami.data.DocumentKind
import io.github.nath_goa.usugami.data.DocumentOutcome
import io.github.nath_goa.usugami.data.ExportProgress
import io.github.nath_goa.usugami.data.NoTextFound
import io.github.nath_goa.usugami.data.OcrLanguage
import io.github.nath_goa.usugami.data.OcrProblem
import io.github.nath_goa.usugami.data.OcrUnavailableException
import io.github.nath_goa.usugami.data.PageNotDrawn
import io.github.nath_goa.usugami.data.PdfInput
import io.github.nath_goa.usugami.data.ocrEngine
import io.github.nath_goa.usugami.data.pagesToDocument
import io.github.nath_goa.usugami.ui.kit.Sheet
import io.github.nath_goa.usugami.ui.kit.SwitchRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.parcelize.Parcelize

// PDF to EPUB and PDF to Word on screen: one set of choices, one state and one run for both, the
// kind of file ([DocumentKind]) telling them apart. The engine's side is data/PdfToDocument.kt.

/** The kind of file [this] tool makes, for PDF to EPUB and PDF to Word; null for the other tools. */
internal val PdfTool.documentKind: DocumentKind?
    get() = when (this) {
        PdfTool.PDF_TO_EPUB -> DocumentKind.EPUB
        PdfTool.PDF_TO_WORD -> DocumentKind.WORD
        else -> null
    }

/**
 * What a run of PDF to EPUB or PDF to Word found that the result's notes say: the pages that went
 * in as pictures of themselves for having no text ([asPictures]), and why they had none
 * ([asPicturesWhy]: ExportNotes.NO_TEXT_LITE, NO_TEXT_OFF or NO_TEXT_FOUND); those text recognition
 * read ([read]) or failed on ([failed], in as pictures too); those left out for good ([leftOut]: no
 * text, and no picture of them could be made); whether form fields or comments were left out
 * ([forms]), and running headers, footers and page numbers ([withoutRunning]); and how many pictures
 * on the pages couldn't be taken in ([picturesLeftOut]). A few bytes, whatever the PDF's length.
 */
@Parcelize
data class DocumentNotes(
    val asPictures: NotedPages? = null,
    val asPicturesWhy: Int = ExportNotes.NO_TEXT_LITE,
    val read: NotedPages? = null,
    val failed: NotedPages? = null,
    val leftOut: NotedPages? = null,
    val forms: Boolean = false,
    val withoutRunning: Boolean = false,
    val picturesLeftOut: Int = 0,
) : Parcelable

/** PDF to EPUB and PDF to Word's own state in the view model (see [ToolState]): one for both, as one tool shows at a time. */
internal class DocumentState(private val handle: SavedStateHandle) : ToolState {
    /**
     * What the result's notes say, for the result showing; kept while Android stops Usugami in the
     * background. Every result of these tools has notes: what neither ever carries over is said too.
     */
    val notes: StateFlow<DocumentNotes?> = handle.getStateFlow<DocumentNotes?>(KEY_NOTES, null)

    /** Written on the main thread only, as the saved state must be. */
    fun setNotes(notes: DocumentNotes?) {
        handle[KEY_NOTES] = notes
    }

    /** Why text recognition couldn't start, while the dialog saying so shows. */
    val ocrProblem = MutableStateFlow<OcrProblem?>(null)

    /**
     * Whether the last run started in this tool was this tool's, as it was when the view model was
     * made: after Android closed Usugami mid-run, what is said then says nothing of a PDF.
     */
    val ranHere: Boolean = handle.get<Boolean>(KEY_RAN) == true

    /** A run of this tool starts. On the main thread, before it. */
    fun ran() {
        handle[KEY_RAN] = true
    }

    override fun clear() {
        setNotes(null)
        ocrProblem.value = null
        handle.remove<Boolean>(KEY_RAN)
    }

    private companion object {
        // The saved state's keys of tools in files of their own begin with the tool's name.
        const val KEY_NOTES = "pdf_to_document_notes"
        const val KEY_RAN = "pdf_to_document_ran"
    }
}

/**
 * PDF to EPUB's or PDF to Word's choices ([kind] says which), for [input]; its pages are drawn from
 * [shown] (see PdfToolsEngine.previewView). What the file has, the pages to convert (all of them
 * while none are typed or tapped) and, in the editions with text recognition, whether pages without
 * text are read with it and in which language; in Usugami Lite, that those pages go in as pictures.
 * They tell [action] what the button does; the file name is the screen's, ending as [kind]'s files do.
 *
 * The choices survive rotation, the result screen and Android stopping Usugami. The pages start
 * again with another PDF, also one put in the place of this one (after Start over), and everything
 * with the tool opened afresh.
 */
@Composable
internal fun PdfToDocumentOptions(input: PdfInput, shown: PdfInput, kind: DocumentKind, vm: PdfToolsViewModel, action: ToolAction) {
    var readScans by rememberSaveable { mutableStateOf(true) }
    // Text recognition reads the app's language unless another is picked, as in PDF to images or text.
    val appLanguage = AppLanguage.shownIn(LocalContext.current).ocr
    var language by rememberSaveable { mutableStateOf(appLanguage) }
    // Saved under the PDF, as Translate PDF's pages are: a PDF put in the place of another (after
    // Start over, its options gone meanwhile) never takes the pages typed for that one.
    var pages by key(input.id) { rememberSaveable { mutableStateOf("") } }

    // The sections that come and go carry the gap above them, as in PDF to images or text.
    Column {
        Text(
            stringResource(if (kind == DocumentKind.EPUB) R.string.pdf_to_epub_note else R.string.pdf_to_word_note),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp).padding(horizontal = 8.dp),
        )
        // A PDF of one page has no pages to choose from.
        if (input.pageCount > 1) {
            PagesChoice(input, shown, pages, onText = { pages = it }, onTap = { change -> pages = change(pages) })
        }
        // Usugami Lite has no text recognition.
        if (BuildConfig.HAS_OCR) {
            // The switch with the language it reads in, drawn round what lies bare: no node of its own.
            Sheet(Modifier.padding(top = 16.dp).fillMaxWidth(), group = false) {
                SwitchRow(
                    stringResource(R.string.export_text_read_scans),
                    readScans,
                    onCheckedChange = { readScans = it },
                    detail = stringResource(R.string.pdf_to_document_read_scans_detail),
                )
                AnimatedVisibility(visible = readScans, enter = pdfSectionEnter(), exit = pdfSectionExit(), label = "scan language") {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                        OcrLanguageChip(selected = language, onSelect = { language = it })
                    }
                }
            }
        } else {
            Summary(R.string.pdf_to_document_lite_note)
        }
    }
    // Once, here: the button stays on, with the tool's own words, for as long as these options show.
    action.Bind(ready = true, suffix = ".${kind.type.extension}") { fileName ->
        vm.runPdfToDocument(input, kind, pages, readScans, language, fileName)
    }
}

/**
 * Makes [input]'s pages typed in [pagesText] (all of them when it is blank) into one file of [kind]
 * whose text flows, an e-book or a Word document, named after [fileName] ("Report.epub"), in place
 * of the result before. With [readScans] (and text recognition in this edition) pages without text
 * are read with it, in [language]; otherwise they go in as pictures. What the result's notes say is
 * kept with it. When text recognition can't start, nothing is made and [DocumentState.ocrProblem]
 * says why.
 */
internal fun PdfToolsViewModel.runPdfToDocument(
    input: PdfInput,
    kind: DocumentKind,
    pagesText: String,
    readScans: Boolean,
    language: OcrLanguage,
    fileName: String,
) {
    // As the tools in the view model do (see runExportImages): not for a PDF put away between the
    // screen's last drawing and the tap.
    if (inputs.value.singleOrNull()?.id != input.id) return
    val pages = exportPages(pagesText, input) ?: return
    // Null in Usugami Lite. Cheap to make: its model is loaded only once a page needs reading.
    val ocr = if (readScans) ocrEngine(getApplication<Application>()) else null
    // The ending typed with the name, as the field shows it after the name, isn't doubled.
    val ending = ".${kind.type.extension}"
    val typed = fileName.trim().let { if (it.endsWith(ending, ignoreCase = true)) it.dropLast(ending.length) else it }
    val res = strings
    var outcome: DocumentOutcome? = null
    var problem: OcrProblem? = null
    document.ran()
    process(FileNames.sanitize(typed, "Usugami"), listOf(input), afterResult = { files ->
        // On the main thread, where the saved state is written. No file: text recognition couldn't
        // start. Each result says what it has to say, and nothing an earlier one said.
        val made = outcome
        if (files.isEmpty()) problem?.let { document.ocrProblem.value = it }
        else if (made != null) document.setNotes(notesOf(made, recognition = ocr != null))
    }) { check ->
        try {
            val made = said {
                engine.pagesToDocument(input, pages, kind, ocr, language, typed, check) { tell(res, kind, it) }
            }
            outcome = made
            listOf(made.file)
        } catch (e: OcrUnavailableException) {
            // No file, so no result shows; afterResult shows the dialog.
            if (e.problem == OcrProblem.FAILED_TO_START) Log.e("Usugami", "Text recognition couldn't start", e)
            problem = e.problem
            emptyList()
        }
    }
}

/**
 * What only these tools can go wrong with, as a message of their own (the view model says a
 * ToolMessage's text): the storage full, whatever ran into it, a page that can't be drawn, and
 * nothing at all on the pages to put in the file. A cancel, and text recognition that can't start
 * (its dialog says why, also when the storage is full), go up as they are.
 */
private inline fun <T> PdfToolsViewModel.said(block: () -> T): T =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: OcrUnavailableException) {
        throw e
    } catch (e: Exception) {
        throw when {
            e.isOutOfSpace() -> ToolMessage(strings.getString(R.string.pdf_to_document_no_space))
            e is PageNotDrawn -> ToolMessage(strings.getString(R.string.export_page_failed, e.page + 1))
            e is NoTextFound -> ToolMessage(strings.getString(R.string.pdf_to_document_none))
            else -> e
        }
    }

/**
 * Says how far a run is in the line under the working dialog's bar, in [res] (Usugami's language).
 * Its bar fills as the pages are read, then again, each time with words of its own, as the pages
 * without text are read by text recognition and as those it couldn't read (or all of them, without
 * it) go in as pictures; while text recognition downloads with its size not yet known, and while the
 * file of [kind] is written after the pages, it moves on its own.
 */
private fun PdfToolsViewModel.tell(res: Resources, kind: DocumentKind, progress: ExportProgress) {
    val (stage, done, total) = progress
    when (stage) {
        ExportProgress.Stage.READ_PAGES, ExportProgress.Stage.TEXT ->
            reportProgress(done, total, res.getString(R.string.pdf_to_document_progress_page, minOf(done + 1, total), total))
        ExportProgress.Stage.READ_SCANS -> reportProgress(done, total, res.getString(R.string.export_progress_scans, minOf(done + 1, total), total))
        // Counted apart from the pages read: "Reading page 10 of 24" after "Reading page 80 of 80" would look as if it started over.
        ExportProgress.Stage.IMAGES ->
            reportProgress(done, total, res.getString(R.string.pdf_to_document_progress_pictures, minOf(done + 1, total), total))
        ExportProgress.Stage.WRITE_FILE -> reportProgress(
            0,
            0,
            res.getString(if (kind == DocumentKind.EPUB) R.string.pdf_to_epub_progress_writing else R.string.pdf_to_word_progress_writing),
        )
        ExportProgress.Stage.DOWNLOAD_OCR -> reportProgress(
            if (total > 0) done else 0,
            if (total > 0) 100 else 0,
            listOfNotNull(
                res.getString(R.string.ocr_downloading),
                if (total > 0) res.getString(R.string.ocr_download_percent, done) else null,
                res.getString(R.string.ocr_download_note),
            ).joinToString("\n"),
        )
    }
}

/** What the notes say of a run's [outcome]. [recognition]: text recognition was there to read pages. */
private fun notesOf(outcome: DocumentOutcome, recognition: Boolean): DocumentNotes = DocumentNotes(
    asPictures = noted(outcome.asPictures),
    asPicturesWhy = when {
        recognition -> ExportNotes.NO_TEXT_FOUND
        BuildConfig.HAS_OCR -> ExportNotes.NO_TEXT_OFF
        else -> ExportNotes.NO_TEXT_LITE
    },
    read = noted(outcome.read),
    failed = noted(outcome.failed),
    leftOut = noted(outcome.pagesLeftOut),
    forms = outcome.formsOrComments.isNotEmpty(),
    withoutRunning = outcome.withoutRunning,
    picturesLeftOut = outcome.picturesLeftOut,
)

/** [pages] (zero-based) as a note names them, or null for none. */
private fun noted(pages: List<Int>): NotedPages? = if (pages.isEmpty()) null else NotedPages(pages.size, ExportText.pagesListed(pages))

/**
 * The notes on a result of PDF to EPUB or PDF to Word, each a paragraph of its own: the pages in as
 * pictures and why, those text recognition read or failed on, those left out, form fields and
 * comments, running headers and footers and pictures left out, and last what neither tool ever
 * carries over. Null for no notes (another tool's result).
 */
@Composable
internal fun documentNotesText(notes: DocumentNotes?): String? {
    if (notes == null) return null
    val paragraphs = ArrayList<String>()
    notes.asPictures?.let { pages ->
        val said = when (notes.asPicturesWhy) {
            ExportNotes.NO_TEXT_LITE -> R.plurals.pdf_to_document_pictures_lite
            ExportNotes.NO_TEXT_OFF -> R.plurals.pdf_to_document_pictures_off
            else -> R.plurals.pdf_to_document_pictures_found
        }
        paragraphs += pluralStringResource(said, pages.count, pages.count, pages.listed)
    }
    notes.failed?.let { paragraphs += pluralStringResource(R.plurals.pdf_to_document_ocr_failed, it.count, it.count, it.listed) }
    notes.read?.let { paragraphs += pluralStringResource(R.plurals.export_scans_read, it.count, it.count, it.listed) }
    notes.leftOut?.let { paragraphs += pluralStringResource(R.plurals.pdf_to_document_pages_left_out, it.count, it.count, it.listed) }
    if (notes.forms) paragraphs += stringResource(R.string.export_forms_left_out)
    if (notes.withoutRunning) paragraphs += stringResource(R.string.pdf_to_document_running_left_out)
    if (notes.picturesLeftOut > 0) paragraphs += pluralStringResource(R.plurals.pdf_to_document_pictures_left_out, notes.picturesLeftOut, notes.picturesLeftOut)
    paragraphs += stringResource(R.string.pdf_to_document_limits)
    return paragraphs.joinToString("\n\n")
}
