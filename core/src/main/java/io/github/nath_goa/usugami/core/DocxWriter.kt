package io.github.nath_goa.usugami.core

import java.io.File
import java.io.OutputStream

/**
 * Writes a [FlowDocument] as a Word document (.docx, Office Open XML) to edit: its text flows from
 * page to page, with its headings, lists, tables and pictures, on pages the size of the PDF's
 * first, and its title, author and language in its properties.
 */
object DocxWriter {
    /**
     * Writes [doc] into [out] as a Word document, the pictures it shows read from the folder [media]
     * (where each [FlowPicture.file] is). [check] is called often and throws to stop. [modified] is
     * when the document is made, in milliseconds since 1970 (UTC): the time its properties give, to
     * the second. Nothing else in it changes from one run to the next: the same [doc], pictures and
     * [modified] give the same bytes.
     *
     * The document is finished in [out], which is left open for the caller to close. Throws an
     * IOException when [out] can't be written or a picture's file can't be read.
     */
    fun write(doc: FlowDocument, media: File, out: OutputStream, check: () -> Unit, modified: Long = System.currentTimeMillis()): Unit =
        TODO("Writing a Word document isn't there yet")
}
