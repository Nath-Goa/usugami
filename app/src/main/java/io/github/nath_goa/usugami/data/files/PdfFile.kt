package io.github.nath_goa.usugami.data.files

import io.github.nath_goa.usugami.core.OutputType
import io.github.nath_goa.usugami.core.SizeTarget
import io.github.nath_goa.usugami.core.page.MarkStyle
import io.github.nath_goa.usugami.data.gray.GrayOutcome
import io.github.nath_goa.usugami.data.image.PlacedImage
import io.github.nath_goa.usugami.data.tools.PageMark
import java.io.File

/**
 * A finished file in the app's cache, ready to save or share: a PDF, unless [type] says otherwise.
 * [pageCount] is 1 for an image, and the pages read for a text file. [originalBytes] is the size of its source images.
 * [images] are, for a PDF just made from images, the images on its pages and where each is drawn
 * (an ID card's page has two): text recognition reads those rather than the compressed copies in the
 * PDF. Empty for other PDFs.
 * [keptOriginal]: Compress PDF couldn't make it smaller, so it is the PDF picked, as it was.
 * [mark]: the Usugami mark [PageMark] put on its pages, which tells the file apart from itself before.
 * [gray]: what Compress PDF's Black and white did to it (whether colour was turned gray, and the
 * pages still partly in colour); null when it wasn't asked for.
 * [hasPassword]: Protect PDF made it, and it needs a password to open, which Usugami doesn't keep.
 */
data class PdfFile(
    val file: File,
    val pageCount: Int,
    val originalBytes: Long,
    val images: List<PlacedImage> = emptyList(),
    val keptOriginal: Boolean = false,
    val mark: MarkStyle? = null,
    val gray: GrayOutcome? = null,
    val sizeTarget: SizeTarget? = null,
    val hasPassword: Boolean = false,
) {
    val name: String get() = file.name
    val sizeBytes: Long get() = file.length()

    /** What the file is, by its name's ending: a PDF, or an image or text file made from one (PDF to images or text). */
    val type: OutputType get() = OutputType.ofName(file.name)
    val isPdf: Boolean get() = type == OutputType.PDF

    /**
     * A PDF without a password, whose pages Usugami can read as it is: only these are marked or printed,
     * and drawn without asking (a preview asks for the password of one that has it, and draws a copy made
     * without it). On Android 8, once Android's renderer refuses a PDF, it draws none until Usugami is closed.
     */
    val isPlainPdf: Boolean get() = isPdf && !hasPassword
}
