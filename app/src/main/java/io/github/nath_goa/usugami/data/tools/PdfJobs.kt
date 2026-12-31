package io.github.nath_goa.usugami.data.tools

import android.os.Parcelable
import io.github.nath_goa.usugami.core.SizeTarget
import io.github.nath_goa.usugami.core.page.IdKind
import io.github.nath_goa.usugami.core.page.RedactBox
import io.github.nath_goa.usugami.data.files.PdfFile
import java.io.File
import java.io.IOException
import kotlinx.parcelize.Parcelize

@Parcelize
data class PdfInput(val id: Long, val path: String, val name: String, val pageCount: Int, val password: String = "") : Parcelable {
    val file: File get() = File(path)
}

/**
 * A page in a list of pages to save: page [page] (zero-based) of the PDF [inputId], turned [rotation]
 * degrees more than it is. Reorganize PDF also has blank pages: [inputId] is then [BLANK], [page] a
 * number that tells them apart, and [width] and [height] their size in points.
 */
@Parcelize
data class PdfPageRef(
    val inputId: Long,
    val page: Int,
    val rotation: Int = 0,
    val width: Float = 0f,
    val height: Float = 0f,
) : Parcelable {
    val isBlank: Boolean get() = inputId == BLANK

    /** Tells pages apart in lists, whatever their rotation. */
    val key: String get() = "$inputId:$page"

    companion object {
        const val BLANK = -1L

        fun blank(number: Int, width: Float, height: Float) = PdfPageRef(BLANK, number, 0, width, height)
    }
}

enum class PdfCompression(val dpi: Int, val quality: Float) {
    LESS(200, 0.85f), RECOMMENDED(150, 0.68f), EXTREME(100, 0.48f);

    internal val profile get() = CompressionProfile(dpi, quality)
}

internal class CompressionProfile(val dpi: Int, val quality: Float)

/** One of several PDFs to compress at once: [input] at [level], into a PDF named [fileName], turned gray when [gray] (Black and white). */
data class CompressJob(
    val input: PdfInput,
    val level: PdfCompression,
    val fileName: String,
    val gray: Boolean = false,
    val sizeTarget: SizeTarget? = null,
)

/** One of several PDFs a tool makes at once with the same choices: of [input], named [fileName]. */
data class ToolJob(val input: PdfInput, val fileName: String)

/** One of several PDFs to number at once: [pages] (zero-based) of [input] get theirs, into [fileName]. */
data class NumberingJob(val input: PdfInput, val pages: List<Int>, val fileName: String)

/** Every page of a PDF was to be left without a number, so there is nothing to number. */
class NothingToNumber : IllegalArgumentException("Every page is skipped")

class PdfPasswordRequired(val input: PdfInput) : IOException("Password required")

/** The password given to [PdfToolsEngine.unlock] didn't open the PDF. */
class PdfWrongPassword : IOException("Wrong password")

/** The PDF is encrypted for a certificate (digital ID) rather than with a password; Usugami can't open those. */
class PdfCertificateEncrypted(cause: Throwable) : IOException("Certificate-encrypted PDFs aren't supported", cause)

/**
 * Flatten PDF's result: [droppedDynamicXfa] says a dynamic XFA form was removed, and [keptFields] is
 * how many form fields were left fillable because their text couldn't be drawn (see [PdfToolsEngine.flatten]).
 */
class FlattenResult(val file: PdfFile, val droppedDynamicXfa: Boolean, val keptFields: Int)

/** What Find text found: [matches], each the boxes of one match, and [unread], the pages (zero-based, in order) with text it couldn't read. */
class TextSearch(val matches: List<List<RedactBox>>, val unread: List<Int>)

/**
 * An ID or phone number Find ID numbers found (see [io.github.nath_goa.usugami.core.page.IdNumbers]):
 * its digits and capitals ([value]), how it is [written] in the PDF, each way once, whether it is
 * [sure] in one of its [places], and the boxes of each of those.
 */
class IdFind(val kind: IdKind, val value: String, val written: List<String>, val sure: Boolean, val places: List<List<RedactBox>>) {
    /** The pages (zero-based, in order) it is on. */
    val pages: List<Int> = places.flatten().map { it.page }.distinct().sorted()
}

/**
 * What Find ID numbers found: [finds], a number each, the sure ones first; [unread], the pages
 * (zero-based, in order) with text it couldn't read; and [textless], those with content that shows
 * no text at all, such as a scan, or a blank page whose content draws nothing.
 */
class IdSearch(val finds: List<IdFind>, val unread: List<Int>, val textless: List<Int>)
