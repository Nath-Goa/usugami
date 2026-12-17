package io.github.nath_goa.usugami.ui

import android.content.res.Resources
import android.os.Parcelable
import androidx.compose.foundation.layout.Column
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
import io.github.nath_goa.usugami.BuildConfig
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.FileNames
import io.github.nath_goa.usugami.data.AppLanguage
import io.github.nath_goa.usugami.data.DocumentKind
import io.github.nath_goa.usugami.data.DocumentOutcome
import io.github.nath_goa.usugami.data.DocumentReport
import io.github.nath_goa.usugami.data.ExportProgress
import io.github.nath_goa.usugami.data.OcrLanguage
import io.github.nath_goa.usugami.data.PdfInput
import io.github.nath_goa.usugami.data.pagesToDocument
import io.github.nath_goa.usugami.ui.kit.noted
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
        if (input.pageCount > 1) {
            PagesChoice(input, shown, pages, onText = { pages = it }, onTap = { change -> pages = change(pages) })
        }
        ReadScansSection(
            readScans, { readScans = it }, language, { language = it },
            R.string.pdf_to_document_read_scans_detail, R.string.pdf_to_document_lite_note, "scan language",
        )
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
 * kept with it. When text recognition can't start, nothing is made and [ExportState.ocrProblem]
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
    // The ending typed with the name, as the field shows it after the name, isn't doubled.
    val ending = ".${kind.type.extension}"
    val typed = fileName.trim().let { if (it.endsWith(ending, ignoreCase = true)) it.dropLast(ending.length) else it }
    runOneFile(
        input, pagesText, readScans, document, name = { FileNames.sanitize(typed, "Usugami") },
        fileOf = DocumentOutcome::file,
        notes = { made, recognition -> notesOf(made.report, recognition) },
        noText = { _, _ -> R.string.pdf_to_document_none },
    ) { pages, ocr, check, res ->
        engine.pagesToDocument(input, pages, kind, ocr, language, typed, check) { tell(res, kind, it) }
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
        ExportProgress.Stage.TEXT -> Unit
        ExportProgress.Stage.READ_PAGES ->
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

/** What the notes say of a run's [report]. [recognition]: text recognition was there to read pages. */
private fun notesOf(report: DocumentReport, recognition: Boolean): DocumentNotes = DocumentNotes(
    asPictures = noted(report.asPictures),
    asPicturesWhy = when {
        recognition -> ExportNotes.NO_TEXT_FOUND
        BuildConfig.HAS_OCR -> ExportNotes.NO_TEXT_OFF
        else -> ExportNotes.NO_TEXT_LITE
    },
    read = noted(report.read),
    failed = noted(report.failed),
    leftOut = noted(report.pagesLeftOut),
    forms = report.formsOrComments.isNotEmpty(),
    withoutRunning = report.withoutRunning,
    picturesLeftOut = report.picturesLeftOut,
)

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
