package io.github.nath_goa.usugami.core.flow

/**
 * What a PDF's pages say, in reading order, for a file whose text flows (PDF to EPUB, PDF to Word)
 * rather than a picture of each page: paragraphs and headings with their bold and italic words,
 * lists as written, tables, and the pictures the pages show, each in its place.
 *
 * [title], [author] and [language] are the PDF's own, null when it says nothing (or only spaces):
 * its title and author as its document information gives them, and its language as a well-formed
 * BCP 47 tag ("en", "pt-BR"). [name] is what the file is called, without its ending ("Report"):
 * the title a reader shows when [title] is null. [pageWidth] × [pageHeight] is the size of the first
 * page chosen as it is shown (its crop box, turned by its /Rotate), in points: a document's page.
 * [bodySize] is the font size most of the document's letters have, in points, and [bodyFamily] their
 * kind of typeface: the running text's, which the other sizes are set against.
 *
 * [blocks] are in reading order, the pages one after another and a page's columns one after the
 * other; there is at least one (with nothing to write, no document is made). [outline] is the table
 * of contents, in its own order: the PDF's bookmarks of the pages chosen, or else the headings;
 * empty when there are neither.
 */
class FlowDocument(
    val title: String?,
    val author: String?,
    val language: String?,
    val name: String,
    val pageWidth: Float,
    val pageHeight: Float,
    val bodySize: Float,
    val bodyFamily: FlowFamily,
    val blocks: List<FlowBlock>,
    val outline: List<FlowOutlineEntry>,
)

/** A part of a [FlowDocument]: a paragraph, a picture or a table, from the zero-based [page] of the PDF it came from. */
sealed interface FlowBlock {
    val page: Int
}

/**
 * A piece of a paragraph's text in one style: whether it is [bold], [italic], and [raised] (set
 * above the line and smaller: a footnote's number, the "2" of "x²"). Its [text] may hold any
 * character: "\n" is a line break the paragraph keeps (an address's lines, a poem's), "\t" a tab,
 * and a writer leaves out what its format can't hold (control characters, a lone surrogate).
 *
 * [link] is the address its words lead to, as the PDF's link over them gave it (see
 * [WebLinks.address]: a web page, an e-mail address or a phone number), null for none. A writer
 * makes a link only of what [WebLinks.address] keeps.
 */
data class FlowRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val raised: Boolean = false,
    val link: String? = null,
)

/** The kind of typeface text was set in, which a reader shows with one of its own: in Word, Times New Roman, Arial or Courier New. */
enum class FlowFamily { SERIF, SANS, MONO }

/**
 * A paragraph, a heading or a list item. Its text is its [runs] one after another, in the order it
 * is read (right-to-left text too), its lines joined as one paragraph's: a space where a line ended,
 * nothing between Chinese or Japanese characters, a hyphen that only broke a word taken away.
 *
 * [size] is its font size in points (its lines' median). [heading] is 0 for body text, or a
 * heading's level: 1 the biggest, 3 the smallest. [family] is its letters' kind of typeface,
 * [align] how its lines line up in the direction it is written, and [rtl] whether it is written
 * right to left. [marker] is a list item's bullet or number exactly as written ("•", "3.", "(iv)"),
 * kept apart from its text, which then holds the item's words alone; null for anything else.
 */
data class FlowParagraph(
    val runs: List<FlowRun>,
    val size: Float,
    override val page: Int,
    val heading: Int = 0,
    val family: FlowFamily = FlowFamily.SERIF,
    val align: BlockAlign = BlockAlign.START,
    val rtl: Boolean = false,
    val marker: String? = null,
) : FlowBlock {
    /** Its text: its runs' one after another, without its [marker]. */
    val text: String get() = runs.joinToString("") { it.text }
}

/**
 * A picture: [file], the name of a file in the folder of pictures given with the document (no
 * folder in it: ASCII letters, digits, "-" and "_", then ".jpg" for a JPEG or ".png" for a PNG,
 * such as "p0012-1.jpg"), shown [width] × [height] points as it was on the page. Both dimensions
 * are finite and positive. Several pictures may show the same file (an image the PDF shows again).
 * [wholePage] marks a picture of a page with no readable text. It goes on a page of its own.
 */
data class FlowPicture(
    val file: String,
    val width: Float,
    val height: Float,
    override val page: Int,
    val wholePage: Boolean = false,
) : FlowBlock

/**
 * A table: its [rows] from top to bottom, each its cells in the order they are read, each cell its
 * paragraphs (none for an empty cell). Every row has the same number of cells. [rtl]: its cells are
 * read right to left, so a row's first cell is its rightmost (a Hebrew or Arabic table).
 */
data class FlowTable(
    val rows: List<List<List<FlowParagraph>>>,
    override val page: Int,
    val rtl: Boolean = false,
) : FlowBlock

/**
 * An entry of a [FlowDocument]'s table of contents: its [title] as shown; its [level], 1 for the
 * top entries (the first entry's is 1, and each next entry is at most one level deeper than the one
 * before it); and the [block] it leads to, an index into [FlowDocument.blocks].
 */
data class FlowOutlineEntry(val title: String, val level: Int, val block: Int)
