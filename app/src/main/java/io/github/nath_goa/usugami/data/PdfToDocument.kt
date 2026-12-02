package io.github.nath_goa.usugami.data

import io.github.nath_goa.usugami.core.FlowDocument
import io.github.nath_goa.usugami.core.OutputType

// PDF to EPUB and PDF to Word, in the engine: a PDF's pages as a file whose text flows, an e-book or a document to edit.

/** What PDF to EPUB or PDF to Word makes: an EPUB e-book, or a Word document; [type] is its file's. */
enum class DocumentKind(val type: OutputType) {
    EPUB(OutputType.EPUB),
    WORD(OutputType.DOCX),
}

/**
 * The file made, and what the notes say of the pages chosen (zero-based, in order). Each page is in
 * at most one of the four lists of pages below; one in none had its text read from the PDF (or had
 * nothing on it at all).
 * - [asPictures]: the pages that had no text to read, nor text recognition to read them (none in
 *   this edition, or left off), or on which it found none: each is in the file as a picture of itself.
 * - [read]: the pages text recognition read, their text in the file as text.
 * - [failed]: the pages text recognition failed on or never got to: each is in the file as a picture of itself.
 * - [pagesLeftOut]: the pages with no text to read that couldn't be drawn either: nothing of them is in the file.
 * - [formsOrComments]: the pages with form fields or comments (see [withFormsOrComments]), whose
 *   text and looks are not in the file.
 * - [withoutRunning]: running headers, footers and page numbers were left out.
 * - [picturesLeftOut]: how many pictures were left out because they couldn't be decoded, or memory ran out.
 */
class DocumentOutcome(
    val file: PdfFile,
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
): DocumentOutcome = TODO("Reading a PDF into a document isn't there yet")
