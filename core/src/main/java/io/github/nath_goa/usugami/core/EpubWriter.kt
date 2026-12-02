package io.github.nath_goa.usugami.core

import java.io.File
import java.io.OutputStream

/**
 * Writes a [FlowDocument] as an EPUB 3.3 e-book, which EPUB 2 readers can also read: its text flows
 * to fit any screen, with its headings, lists, tables and pictures, its table of contents, and its
 * title, author and language.
 */
object EpubWriter {
    /**
     * Writes [doc] into [out] as an EPUB, the pictures it shows read from the folder [media] (where
     * each [FlowPicture.file] is). [check] is called often and throws to stop. [modified] is when the
     * book is made, in milliseconds since 1970 (UTC): its dcterms:modified, to the second. Nothing
     * else in it changes from one run to the next: the same [doc], pictures and [modified] give the
     * same bytes.
     *
     * The EPUB is finished in [out], which is left open for the caller to close. Throws an
     * IOException when [out] can't be written or a picture's file can't be read.
     */
    fun write(doc: FlowDocument, media: File, out: OutputStream, check: () -> Unit, modified: Long = System.currentTimeMillis()): Unit =
        TODO("Writing an EPUB isn't there yet")
}
