package io.github.nath_goa.usugami.ui

import android.os.Bundle
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.SavedStateHandle
import io.github.nath_goa.usugami.core.SizeTarget
import io.github.nath_goa.usugami.core.page.MarkStyle
import io.github.nath_goa.usugami.core.page.PdfPageSelection
import io.github.nath_goa.usugami.data.files.PdfFile
import io.github.nath_goa.usugami.data.gray.GrayOutcome
import java.io.File

/**
 * Keeps a result's PDFs in the saved state, so that when Android stops Usugami in the background
 * the result screen shows again, rather than the PDFs being deleted without a word. The PDFs
 * themselves are in the cache: check they are still there before showing them again.
 */
internal class KeptResult(private val handle: SavedStateHandle) {

    /** The PDFs kept, or null when there was no result. */
    fun restore(): List<PdfFile>? {
        val kept = handle.get<Bundle>(KEY) ?: return null
        val folder = kept.getString("folder") ?: return null
        val files = kept.getByteArray("files")?.decodeToString()?.split(SEPARATOR) ?: return null
        val pages = kept.getIntArray("pages") ?: return null
        val originals = kept.getLongArray("originals") ?: return null
        if (pages.isEmpty() || files.size != pages.size || originals.size != pages.size) return null
        // Kept by Compress PDF; a result kept by an older version has none.
        val keptOriginals = kept.getBooleanArray("kept_originals")?.takeIf { it.size == pages.size }
        val targets = kept.getIntArray("size_targets")?.takeIf { it.size == pages.size }
        val marks = kept.getIntArray("marks")?.takeIf { it.size == pages.size }
        // Kept by Compress PDF with Black and white.
        val grays = kept.getByteArray("gray")?.decodeToString()?.split(SEPARATOR)?.takeIf { it.size == pages.size }
        // Kept by Protect PDF, only when one of the PDFs has a password.
        val passwords = kept.getBooleanArray("passwords")?.takeIf { it.size == pages.size }
        return files.indices.map { i ->
            val file = if ('/' in files[i]) File(files[i]) else File(folder, files[i])
            PdfFile(
                file, pages[i], originals[i], keptOriginal = keptOriginals?.get(i) == true, mark = marks?.get(i)?.let(::unpackMark),
                gray = grays?.get(i)?.let { unpackGray(it, pages[i]) },
                sizeTarget = targets?.get(i)?.let(SizeTarget::fromChoice),
                hasPassword = passwords?.get(i) == true,
            )
        }
    }

    /** Keeps [files], the result showing now (null for none). */
    fun keep(files: List<PdfFile>?) {
        if (files.isNullOrEmpty()) handle.remove<Bundle>(KEY) else handle[KEY] = pack(files)
    }

    companion object {
        /** The saved-state key the result is kept under. */
        @VisibleForTesting
        internal const val KEY = "result"

        /** Can't be in a path, so it separates them. */
        private const val SEPARATOR = '\u0000'

        /**
         * [files] for the saved state, in a few bytes per PDF: a result can have one PDF per image of a
         * long list. They are all in one folder, so only their names are kept, after it.
         */
        @VisibleForTesting
        internal fun pack(files: List<PdfFile>): Bundle {
            val folder = files.first().file.parent.orEmpty()
            return Bundle().apply {
                putString("folder", folder)
                putByteArray("files", files.joinToString(SEPARATOR.toString()) {
                    // Any PDF elsewhere keeps its whole path.
                    if (it.file.parent == folder) it.file.name else it.file.path
                }.encodeToByteArray())
                putIntArray("pages", IntArray(files.size) { files[it].pageCount })
                putLongArray("originals", LongArray(files.size) { files[it].originalBytes })
                putBooleanArray("kept_originals", BooleanArray(files.size) { files[it].keptOriginal })
                putIntArray("marks", IntArray(files.size) { i -> files[i].mark?.let { it.size shl 8 or it.opacity } ?: NO_MARK })
                putByteArray("gray", files.joinToString(SEPARATOR.toString()) { file -> file.gray?.let(::packGray).orEmpty() }.encodeToByteArray())
                if (files.any { it.sizeTarget != null }) putIntArray("size_targets", IntArray(files.size) { files[it].sizeTarget?.choice ?: 0 })
                // Whether each needs a password, never the password itself.
                if (files.any { it.hasPassword }) putBooleanArray("passwords", BooleanArray(files.size) { files[it].hasPassword })
            }
        }

        /**
         * What Black and white did to a PDF, in a few bytes: 1 when it turned something gray (0 when
         * not), then a colon, then the pages left in colour as they are typed ("1:2,5-7", "1:").
         */
        private fun packGray(outcome: GrayOutcome): String =
            (if (outcome.changed) "1:" else "0:") + PdfPageSelection.format(outcome.colorPages)

        /**
         * The outcome [packGray] kept as [packed], for a PDF of [pageCount] pages; none for an empty
         * text. Pages it can't read are left out: the PDF is still shown, without the line naming them.
         */
        private fun unpackGray(packed: String, pageCount: Int): GrayOutcome? {
            val colon = packed.indexOf(':')
            if (colon < 0) return null
            val pages = packed.substring(colon + 1)
            val colorPages = PdfPageSelection.read(pages, pageCount).orEmpty()
            return GrayOutcome(packed.substring(0, colon) == "1", colorPages)
        }

        /** No Usugami mark, in [pack]'s "marks". */
        private const val NO_MARK = -1

        /** The mark [pack] kept as [packed]: its size and opacity in one number, or null for none. */
        private fun unpackMark(packed: Int): MarkStyle? = if (packed < 0) null else MarkStyle.of(packed shr 8, packed and 0xFF)
    }
}
