package io.github.nath_goa.usugami.core.flow

import io.github.nath_goa.usugami.core.text.OcrPoint
import io.github.nath_goa.usugami.core.text.OcrQuad
import io.github.nath_goa.usugami.core.text.ReadingOrder
import java.lang.Character.UnicodeScript
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// PDF to EPUB and PDF to Word: the pages read from a PDF, made into one document whose text flows.

/**
 * A picture a page shows, as PDF to EPUB and PDF to Word take it out of the PDF: [file], its name
 * in the folder of pictures (see [FlowPicture.file]); [key], the same for every showing of one image
 * of the PDF, so that one shown at the same place on many pages (a logo in the header) is known; and
 * its box on the page as shown ([left], [top], [right], [bottom]: points from its top-left corner, y
 * down).
 */
class PagePicture(val file: String, val key: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * Lines of a page that run up it, down it or upside down, each a [SourceLine] on the page turned so
 * that they run left to right across it, which is then [width] × [height] points big.
 */
class TurnedLines(val lines: List<SourceLine>, val width: Float, val height: Float)

/**
 * One page as [FlowBuilder] takes it: its zero-based [page] in the PDF; its size as shown ([width] ×
 * [height] points: its crop box, turned by its /Rotate); its [lines] running left to right across it
 * (see [SourceLine]), read from the PDF's text or by text recognition; its [turned] lines; the
 * [pictures] it shows; and [wholePage], the file of the page drawn as a picture of itself, when it
 * had no text that could be read, or only running headers and footers (see [FlowBuilder.runningOnly]):
 * it is then all there is of the page, its lines read only to tell the others' running lines.
 */
class FlowPageInput(
    val page: Int,
    val width: Float,
    val height: Float,
    val lines: List<SourceLine> = emptyList(),
    val turned: List<TurnedLines> = emptyList(),
    val pictures: List<PagePicture> = emptyList(),
    val wholePage: String? = null,
)

/** A bookmark of the PDF: its [title], its [level] (1 for the top ones, 2 under them...) and the zero-based [page] it leads to. */
class FlowBookmark(val title: String, val level: Int, val page: Int)

/**
 * What [FlowBuilder.build] made: the [document], null when the pages had nothing to put in one (no
 * text, no picture); and whether running headers, footers or page numbers were left out of it
 * ([withoutRunning]).
 */
class FlowBuilt(val document: FlowDocument?, val withoutRunning: Boolean)

/**
 * Makes the pages read from a PDF into one [FlowDocument]: their text as paragraphs, headings, list
 * items and tables, with their pictures, in reading order.
 *
 * - A page's lines are grouped into blocks by [TextBlocks.group], which says what a paragraph is
 *   and how its lines join; but a hyphen ending a line stays where the document writes that word
 *   with it elsewhere and never without it ("self-" "evident", see Compounds). A bullet or an item's number standing apart just before a block in its row ("•", "3.", a
 *   footnote's number set smaller) is that list item's [FlowParagraph.marker], as is one that starts
 *   a paragraph ("1. Apples"); in a heading it stays in its text ("2 Methods").
 * - Rows of blocks side by side that follow each other, with the same number of blocks at about the
 *   same places, each of a few lines, are a [FlowTable]; anything less certain stays paragraphs, a
 *   row's cells one after the other.
 * - A page is read in its reading order: its columns one after the other, each top to bottom (a
 *   recursive cut at the widest gap, see [ReadingOrder]; right to left on a page of mostly
 *   right-to-left text), its pictures where they stand among its lines; then its [TurnedLines], each
 *   group grouped and read the same way, turned.
 * - Running headers, footers and page numbers are left out: in a document of [RUNNING_MIN_PAGES]
 *   pages or more, a line in the top or bottom tenth of its page whose text, its numbers taken as one
 *   sign ("Page 3 of 12" is "Page # of #", and "xiv" is "#"), comes again at about the same place on
 *   half the pages or more, or on half the odd pages or half the even pages (books put other headers
 *   on each); a book's head that changes with the chapter, on [CHAPTER_HEAD_PAGES] pages of one
 *   parity or more one after another and on none of the other between them (see chapterHeads); and
 *   a head over every page of a chapter, the line nearest the page's edge, at the same place and of
 *   the same size on two pages or more one after another (one page between may lack it, as a
 *   chapter's first does). A line of numbers alone counts only where it is a page's number (nearest
 *   the page's edge and no more than about twice the pages, or growing with the page: "12" on page
 *   12, "xiv") or the same on each page (a year): an amount in a table isn't. Never left out: a cell
 *   of a table's row (two lines or more side by side, with a row of the table just above or below
 *   lined up with them).
 * - A drop cap, a paragraph's first letter set [DROP_CAP_SCALE] times as big as the lines beside it
 *   or more, two of them at least, goes back at the start of the paragraph's first line, the lines
 *   beside it moved out to where it starts: no heading of one letter, nor a paragraph cut in two.
 * - Pictures are left out that are smaller than [MIN_PICTURE] points on a side, that cover nearly
 *   the whole of a page with text other than running lines (the scan under its text layer, a
 *   background), and that are shown at the same place on half the pages or more (a logo in a
 *   header), in a document of [RUNNING_MIN_PAGES] pages or more.
 * - The body size is the size most of the document's letters have, its family theirs. A heading is a
 *   block of at most [HEADING_LINES] lines, with a letter, at least [HEADING_SCALE] times the body
 *   size, not ending with a word a hyphen broke, nor of two lines or more ending a sentence (a short
 *   paragraph of a page whose footnotes, set smaller, have more letters than its text); its level (1
 *   to 3) is its size's rank among the headings' sizes. Headings of one level just below each other
 *   on a page, lined up alike, are one (a title in capitals, whose lines grouping keeps apart). A
 *   short line in bold at the body size is a paragraph in bold, unless a bookmark names it.
 * - A paragraph cut by a page's end, or by its column's, is joined with its rest only when certain:
 *   the rest is the next paragraph after it (on the next page of the PDF, or starting higher in
 *   another column of its page), with only pictures, smaller text (footnotes) and turned text
 *   between; both are body text of one size, typeface and boldness; the first doesn't end a
 *   sentence (or ends with a hyphen that only broke a word), and the rest starts with a small letter.
 *   What stood between them then follows the paragraph.
 * - The outline is the PDF's bookmarks of the pages there are, each leading to the paragraph on its
 *   page that says its title (which becomes a heading if it wasn't), else to the page's first block;
 *   without such bookmarks, the headings. Levels are kept well nested (see [FlowOutlineEntry]).
 * - The PDF's language is the document's only when its text can be in it (see writtenIn): a PDF
 *   keeps the language of the template or settings it was made with, so Arabic or Chinese may say
 *   it is English.
 * - A run's [FlowRun.link] stays on its words through all of this: in a heading, a list item (its
 *   marker is in no link), a table's cell, a drop cap, a raised note's number, a paragraph joined
 *   with its rest. Runs with different links are never one, and the space joining two lines is in
 *   a link only when both lines' words beside it are; a full stop or a bracket at a link's end is
 *   the sentence's, not the link's (see [WebLinks.trimmed]).
 */
object FlowBuilder {
    /** A document with fewer pages than this has no running headers to leave out. */
    const val RUNNING_MIN_PAGES = 4

    /** Running headers and footers lie in this share of the page at its top or bottom. */
    const val RUNNING_SHARE = 0.1f

    /** Places this close, as shares of the page's height (up and down) and width (across), are one. */
    const val SAME_PLACE_Y = 0.02f
    const val SAME_PLACE_X = 0.05f

    /** A heading is at least this many times the body size… */
    const val HEADING_SCALE = 1.15f

    /** …and has at most this many lines. */
    const val HEADING_LINES = 3

    /** Headings' sizes within this ratio are one level. */
    const val SAME_LEVEL = 1.05f

    /** A picture smaller than this many points on a side is left out. */
    const val MIN_PICTURE = 8f

    /** A picture covering this share of a page's width and height covers nearly all of it. */
    const val COVERING = 0.85f

    /** A page with more lines than this has each as a paragraph, ungrouped: grouping compares each line with the others. */
    const val MAX_PAGE_LINES = 5_000

    /** A table's cell has at most this many lines. */
    const val MAX_CELL_LINES = 6

    /** A table's next row starts at most this many font sizes below the one before it ends. */
    const val ROW_GAP_EM = 2f

    /** A heading's next line, kept apart by grouping, is at most this many of its font sizes below it (see joinHeadings). */
    const val HEADING_GAP_EM = 1f

    /** A list's bullet or number stands at most this many font sizes before its item, and on its side of a gutter between columns. */
    const val MARKER_GAP_EM = 6f

    /** Text set smaller than this share of a paragraph's size, between it and its rest, is a footnote. */
    const val FOOTNOTE_SIZE = 0.9f

    /** Two blocks side by side, each at least this share of the page wide, are two columns of text, not a table's row. */
    const val COLUMN_SHARE = 0.3f

    /** A running head that changes with the chapter is on at least this many pages of one parity of the chapter… */
    const val CHAPTER_HEAD_PAGES = 3

    /** …or, nearest the page's edge, on this many pages one after another. */
    const val RUN_HEAD_PAGES = 2

    /** A drop cap is at least this many times as big as the lines beside it… */
    const val DROP_CAP_SCALE = 1.8f

    /** …which start at most this many of their font sizes after it. */
    const val DROP_CAP_GAP_EM = 3f

    private const val DEFAULT_SIZE = 11f
    private const val OPENING_QUOTES = "\"'“‘„«‹「『"
    private val DIGITS = Regex("\\d+")
    private val SPACES = Regex("\\s+")
    private val WORD = Regex("[a-z]+")
    private val COMPOUND = Regex("\\p{L}+(?:[-‐]\\p{L}+)*")
    private val ROMAN = Regex("m{0,4}(?:cm|cd|d?c{0,3})(?:xc|xl|l?x{0,3})(?:ix|iv|v?i{0,3})")

    /**
     * The [pages] chosen (in order, each once) as one document (see [FlowBuilder]), with the PDF's
     * [title], [author] and [language] (a BCP 47 tag, or null), [name] the file's name without its
     * ending, and the PDF's [bookmarks] in their order. [check] is called often and may throw to stop.
     */
    fun build(
        pages: List<FlowPageInput>,
        title: String?,
        author: String?,
        language: String?,
        name: String,
        bookmarks: List<FlowBookmark>,
        check: () -> Unit = {},
    ): FlowBuilt {
        val running = runningLines(pages)
        val body = body(pages, running)
        val repeated = repeatedPictures(pages)
        val compounds = compounds(pages)
        val items = ArrayList<Item>()
        for (page in pages) {
            check()
            items += pageItems(page, running, repeated, compounds)
        }
        check()
        headings(items, body.size)
        bookmarkHeadings(items, bookmarks)
        joinHeadings(items, compounds)
        markers(items)
        join(items, compounds)
        val blocks = items.mapNotNull { it.block() }
        if (blocks.isEmpty()) return FlowBuilt(null, running.isNotEmpty())
        val first = pages.first()
        val document = FlowDocument(
            title = title?.trim()?.takeIf { it.isNotEmpty() },
            author = author?.trim()?.takeIf { it.isNotEmpty() },
            language = language?.takeIf { writtenIn(it, blocks) },
            name = name,
            pageWidth = first.width,
            pageHeight = first.height,
            bodySize = body.size,
            bodyFamily = body.family,
            blocks = blocks,
            outline = outline(blocks, bookmarks),
        )
        return FlowBuilt(document, running.isNotEmpty())
    }

    /**
     * Languages and the scripts they are written in: a document's text in another script isn't in
     * them. Only languages whose script is certain; a Latin one written in another (Malay in Jawi) is
     * too rare to ask about.
     */
    private val SCRIPTS: Map<String, Set<UnicodeScript>> = buildMap {
        val latin = setOf(UnicodeScript.LATIN)
        for (code in "af ca cs cy da de en es et eu fi fil fr ga gl hr hu id is it lt lv ms mt nb nl nn no pl pt ro sk sl sq sv sw tl tr vi".split(' ')) put(code, latin)
        for (code in "ar ckb fa ps sd ug ur".split(' ')) put(code, setOf(UnicodeScript.ARABIC))
        for (code in "he iw yi".split(' ')) put(code, setOf(UnicodeScript.HEBREW))
        for (code in "be bg mk ru uk".split(' ')) put(code, setOf(UnicodeScript.CYRILLIC))
        put("sr", setOf(UnicodeScript.CYRILLIC, UnicodeScript.LATIN))
        put("el", setOf(UnicodeScript.GREEK))
        put("zh", setOf(UnicodeScript.HAN))
        put("ja", setOf(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA))
        put("ko", setOf(UnicodeScript.HANGUL, UnicodeScript.HAN))
        for (code in "hi mr ne sa".split(' ')) put(code, setOf(UnicodeScript.DEVANAGARI))
        put("bn", setOf(UnicodeScript.BENGALI))
        put("gu", setOf(UnicodeScript.GUJARATI))
        put("pa", setOf(UnicodeScript.GURMUKHI, UnicodeScript.ARABIC))
        put("ta", setOf(UnicodeScript.TAMIL))
        put("te", setOf(UnicodeScript.TELUGU))
        put("kn", setOf(UnicodeScript.KANNADA))
        put("ml", setOf(UnicodeScript.MALAYALAM))
        put("si", setOf(UnicodeScript.SINHALA))
        put("th", setOf(UnicodeScript.THAI))
        put("lo", setOf(UnicodeScript.LAO))
        put("km", setOf(UnicodeScript.KHMER))
        put("my", setOf(UnicodeScript.MYANMAR))
        put("ka", setOf(UnicodeScript.GEORGIAN))
        put("hy", setOf(UnicodeScript.ARMENIAN))
        put("am", setOf(UnicodeScript.ETHIOPIC))
    }

    /**
     * Whether [blocks]' text can be in [language] (a BCP 47 tag): it has at least as many letters in
     * the language's scripts (see [SCRIPTS]) as in any other one script. Else the document says no
     * language rather than a wrong one, which readers would read it aloud and break its lines in, and
     * Word check its spelling in. A language [SCRIPTS] doesn't know, a tag that names its script
     * ("sr-Latn"), and text without letters keep it.
     */
    private fun writtenIn(language: String, blocks: List<FlowBlock>): Boolean {
        val subtags = language.split('-')
        val scripts = SCRIPTS[subtags.first().lowercase(Locale.ROOT)] ?: return true
        if (subtags.drop(1).any { it.length == 4 && it.all(Char::isLetter) }) return true
        val counts = HashMap<UnicodeScript, Int>()
        fun count(text: String) {
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                i += Character.charCount(cp)
                if (Character.isLetter(cp)) counts.merge(UnicodeScript.of(cp), 1, Int::plus)
            }
        }
        for (block in blocks) {
            when (block) {
                is FlowParagraph -> count(block.text)
                is FlowTable -> for (row in block.rows) for (cell in row) for (paragraph in cell) count(paragraph.text)
                is FlowPicture -> Unit
            }
        }
        if (counts.isEmpty()) return true
        val inIt = scripts.sumOf { counts[it] ?: 0 }
        val other = counts.filterKeys { it !in scripts }.values.maxOrNull() ?: 0
        return inIt >= other
    }

    // The document's pieces while it is being made.

    private sealed class Item {
        abstract val page: Int

        /** What it is in the document; null for a paragraph left with no text. */
        abstract fun block(): FlowBlock?
    }

    /** A paragraph being made: its runs grow when its rest on the next page or column joins it. */
    private class Para(
        var runs: MutableList<FlowRun>,
        val size: Float,
        override val page: Int,
        val family: FlowFamily,
        val align: BlockAlign,
        val rtl: Boolean,
        var marker: String?,
        val lineCount: Int,
        val bold: Boolean,
        val turned: Boolean,
        /** The box of its last part, and the page it is on. */
        var lastPage: Int,
        var left: Float,
        var top: Float,
        var right: Float,
        var bottom: Float,
    ) : Item() {
        var heading = 0
        val text: String get() = runs.joinToString("") { it.text }

        override fun block(): FlowBlock? {
            val merged = merged(WebLinks.trimmed(runs))
            if (merged.isEmpty()) return null
            return FlowParagraph(merged, size, page, heading, family, align, rtl, marker)
        }
    }

    private class Table(val rows: List<List<Para>>, override val page: Int, val rtl: Boolean) : Item() {
        override fun block(): FlowBlock = FlowTable(rows.map { row -> row.map { cell -> listOfNotNull(cell.block() as FlowParagraph?) } }, page, rtl)
    }

    private class Picture(val picture: FlowPicture) : Item() {
        override val page: Int get() = picture.page
        override fun block(): FlowBlock = picture
    }

    /**
     * An item of a page with the lines it was made of, which place it in the page's reading order;
     * [table], when it is a cell of a table whose rows have cells missing (see raggedTables), that
     * table's number among the page's, else -1, and [tableRow] the row of the table it is in.
     */
    private class Piece(val item: Item, val lines: List<SourceLine>, var table: Int = -1, var tableRow: Int = 0)

    // Running headers and footers.

    /**
     * A line of a page in its top or bottom tenth that may run over the pages: its [page], its place
     * there as shares of the page ([y] its middle, [left], [right]), whether it is the [outermost]
     * line there (none lies between it and the page's edge), and its [number], when its text is
     * numbers alone (see pageNumber).
     */
    private class Seen(val page: Int, val line: SourceLine, val y: Float, val left: Float, val right: Float, val outermost: Boolean, val number: Int?)

    /**
     * The zero-based pages of [pages] (as [build] takes them) whose text is all running headers,
     * footers or page numbers (see [FlowBuilder]): a photo with the book's title and its number under
     * it, which then has nothing in the document but what is left of its pictures.
     */
    fun runningOnly(pages: List<FlowPageInput>): List<Int> {
        val running = runningLines(pages)
        if (running.isEmpty()) return emptyList()
        return pages.filter { page -> page.wholePage == null && page.lines.isNotEmpty() && page.lines.all { it in running } && page.turned.all { it.lines.isEmpty() } }.map { it.page }
    }

    /** The lines of [pages] that are running headers, footers or page numbers (see [FlowBuilder]); a page drawn whole may hold its lines for this. */
    private fun runningLines(pages: List<FlowPageInput>): Set<SourceLine> {
        if (pages.size < RUNNING_MIN_PAGES) return emptySet()
        val byText = HashMap<String, MutableList<Seen>>()
        for (page in pages) {
            if (!(page.width > 0f && page.height > 0f)) continue
            for (line in page.lines) {
                val middle = (line.top + line.bottom) / 2
                val top = middle <= RUNNING_SHARE * page.height
                if (!top && middle < (1 - RUNNING_SHARE) * page.height) continue
                if (inTableRow(line, page.lines, page.width)) continue
                val key = runningKey(line.text)
                if (key.isEmpty()) continue
                val outermost = page.lines.none { other -> if (top) other.bottom <= line.top else other.top >= line.bottom }
                val number = if (key.none(Char::isLetter)) pageNumber(line.text) else null
                byText.getOrPut(key) { ArrayList() } += Seen(page.page, line, middle / page.height, line.left / page.width, line.right / page.width, outermost, number)
            }
        }
        val samePlace = { a: Seen, b: Seen ->
            abs(a.y - b.y) <= SAME_PLACE_Y && (
                abs(a.left - b.left) <= SAME_PLACE_X || abs(a.right - b.right) <= SAME_PLACE_X ||
                    abs((a.left + a.right) - (b.left + b.right)) / 2 <= SAME_PLACE_X
                )
        }
        // Numbers alone: only those that are the pages' numbers, or the same on each page.
        val numbered = 2 * (pages.maxOf { it.page } + 1) + 10
        val groups = byText.map { (key, seen) ->
            if (key.any(Char::isLetter)) {
                seen
            } else {
                seen.filter { s ->
                    s.outermost && s.number != null && s.number in 1..numbered || seen.any { t ->
                        t !== s && t.page != s.page && samePlace(s, t) &&
                            (t.line.text.trim() == s.line.text.trim() || s.number != null && t.number != null && t.number - s.number == t.page - s.page)
                    }
                }
            }
        }
        val found = repeated(groups, pages, { it.page }, { it.line }, samePlace).toMutableSet()
        chapterHeads(groups, samePlace) { found += it.line }
        for ((key, seen) in byText) if (key.any(Char::isLetter)) runHeads(seen, samePlace) { found += it.line }
        return found
    }

    /**
     * Whether [line] is a cell of a table's row on its page of [lines], [width] points wide: another
     * line stands beside it in its row, and in the row just above or below (within [ROW_GAP_EM] + 2
     * of its font sizes) two lines narrower than a column of text ([COLUMN_SHARE] of the page) line
     * up with two of its row's, starting or ending where they do. A running head beside its page's
     * number has a paragraph's lines below it, which reach across.
     */
    private fun inTableRow(line: SourceLine, lines: List<SourceLine>, width: Float): Boolean {
        val size = line.size
        if (!(size.isFinite() && size > 0f)) return false
        val row = lines.filter { other -> other === line || abs(other.top - line.top) <= 0.5f * max(size, other.size) && (other.left >= line.right || other.right <= line.left) }
        if (row.size < 2) return false
        val rowTop = row.minOf { it.top }
        val rowBottom = row.maxOf { it.bottom }
        val reach = (ROW_GAP_EM + 2) * size
        for (below in booleanArrayOf(true, false)) {
            val near = lines.filter { other ->
                other !in row && if (below) other.top >= rowBottom - 0.5f * size && other.top <= rowBottom + reach else other.bottom <= rowTop + 0.5f * size && other.bottom >= rowTop - reach
            }
            val nearest = (if (below) near.minByOrNull { it.top } else near.maxByOrNull { it.bottom }) ?: continue
            val next = near.filter { abs(it.top - nearest.top) <= 0.5f * size && it.right - it.left < COLUMN_SHARE * width }
            val linedUp = row.count { cell -> next.any { abs(it.left - cell.left) <= 1.5f * size || abs(it.right - cell.right) <= 1.5f * size } }
            if (linedUp >= 2) return true
        }
        return false
    }

    /** The number [text], numbers alone, starts with: its first digits ("12", "- 12 -", "12 / 40") or Roman numeral ("xiv"); null for none. */
    private fun pageNumber(text: String): Int? {
        val digits = DIGITS.find(text)
        val word = WORD.find(text.lowercase())?.takeIf { ROMAN.matches(it.value) }
        return when {
            digits != null && (word == null || digits.range.first < word.range.first) -> digits.value.takeLast(9).toIntOrNull()
            word != null -> romanValue(word.value)
            else -> null
        }
    }

    /** The value of [roman], a Roman numeral in small letters. */
    private fun romanValue(roman: String): Int {
        val values = mapOf('i' to 1, 'v' to 5, 'x' to 10, 'l' to 50, 'c' to 100, 'd' to 500, 'm' to 1000)
        var total = 0
        for ((i, c) in roman.withIndex()) {
            val value = values.getValue(c)
            val next = roman.getOrNull(i + 1)?.let { values.getValue(it) } ?: 0
            total += if (value < next) -value else value
        }
        return total
    }

    /**
     * Tells [found] of a chapter's head over each of its pages: of [seen], the showings of one text,
     * those nearest the page's edge, at one place ([samePlace]) and of one size, on [RUN_HEAD_PAGES]
     * pages or more one after another, one page between at most.
     */
    private fun runHeads(seen: List<Seen>, samePlace: (Seen, Seen) -> Boolean, found: (Seen) -> Unit) {
        val outer = seen.filter { it.outermost }
        if (outer.size < RUN_HEAD_PAGES) return
        val taken = HashSet<Seen>()
        for (anchor in outer) {
            if (anchor in taken) continue
            // Of one size too: a chapter's title set big on its first page isn't the head over its next.
            val near = outer.filter { samePlace(anchor, it) && max(anchor.line.size, it.line.size) <= min(anchor.line.size, it.line.size) * (1 + TextBlocks.SIZE_TOLERANCE) }
                .sortedBy { it.page }
            var start = 0
            for (k in 1..near.size) {
                if (k == near.size || near[k].page - near[k - 1].page > 2) {
                    val run = near.subList(start, k)
                    if (run.mapTo(HashSet()) { it.page }.size >= RUN_HEAD_PAGES) for (s in run) if (taken.add(s)) found(s)
                    start = k
                }
            }
        }
    }

    /**
     * [text] as the key of a line that may run over the pages: in lower case, its spaces one, and its
     * numbers one sign, "#": digits, and a word that is a Roman numeral, as a book's first pages are numbered.
     */
    private fun runningKey(text: String): String =
        text.trim().lowercase().replace(DIGITS, "#").replace(WORD) { if (ROMAN.matches(it.value)) "#" else it.value }.replace(SPACES, " ")

    /**
     * Tells [found] of a book's running heads that change with its chapters (the chapter's title over
     * its right-hand pages, the book's over the left): of [groups], each the showings of one text, the
     * showings at one place ([samePlace]) on [CHAPTER_HEAD_PAGES] or more pages of one parity, one
     * after another (one page of the run may lack it, as a full-page figure does), and on no page of
     * the other parity between them.
     */
    private fun chapterHeads(groups: Collection<List<Seen>>, samePlace: (Seen, Seen) -> Boolean, found: (Seen) -> Unit) {
        for (seen in groups) {
            if (seen.size < CHAPTER_HEAD_PAGES) continue
            val taken = HashSet<Seen>()
            for (anchor in seen) {
                if (anchor in taken) continue
                val near = seen.filter { samePlace(anchor, it) }
                val parity = anchor.page % 2
                val own = near.mapTo(java.util.TreeSet()) { it.page }.filter { it % 2 == parity }
                // The run of pages around the anchor's, each at most two pages of its parity after the one before.
                var first = own.indexOf(anchor.page)
                var last = first
                while (first > 0 && own[first] - own[first - 1] <= 4) first--
                while (last < own.size - 1 && own[last + 1] - own[last] <= 4) last++
                if (last - first + 1 < CHAPTER_HEAD_PAGES) continue
                val from = own[first]
                val to = own[last]
                if (near.any { it.page % 2 != parity && it.page in from..to }) continue
                for (s in near) if (s.page % 2 == parity && s.page in from..to) {
                    taken += s
                    found(s)
                }
            }
        }
    }

    /** The pictures of [pages] shown at the same place on half the pages or more (see [FlowBuilder]). */
    private fun repeatedPictures(pages: List<FlowPageInput>): Set<PagePicture> {
        if (pages.size < RUNNING_MIN_PAGES) return emptySet()
        class Shown(val page: Int, val picture: PagePicture, val box: FloatArray)
        val byKey = HashMap<String, MutableList<Shown>>()
        for (page in pages) {
            if (!(page.width > 0f && page.height > 0f)) continue
            for (picture in page.pictures) {
                val box = floatArrayOf(picture.left / page.width, picture.top / page.height, picture.right / page.width, picture.bottom / page.height)
                byKey.getOrPut(picture.key) { ArrayList() } += Shown(page.page, picture, box)
            }
        }
        return repeated(byKey.values, pages, { it.page }, { it.picture }) { a, b ->
            abs(a.box[0] - b.box[0]) <= SAME_PLACE_Y && abs(a.box[1] - b.box[1]) <= SAME_PLACE_Y &&
                abs(a.box[2] - b.box[2]) <= SAME_PLACE_Y && abs(a.box[3] - b.box[3]) <= SAME_PLACE_Y
        }
    }

    /**
     * What of [groups] (each the showings of one text, or one picture) comes again at the same place
     * ([samePlace]) on half of [pages] or more, or on half the odd or half the even ones (two at least).
     */
    private fun <S, T> repeated(groups: Collection<List<S>>, pages: List<FlowPageInput>, pageOf: (S) -> Int, what: (S) -> T, samePlace: (S, S) -> Boolean): Set<T> {
        val ofParity = IntArray(2)
        for (page in pages) ofParity[page.page % 2]++
        val found = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<T, Boolean>())
        for (seen in groups) {
            if (seen.size < 2) continue
            for (anchor in seen) {
                if (what(anchor) in found) continue
                val near = seen.filter { samePlace(anchor, it) }
                val onPages = near.mapTo(HashSet(), pageOf)
                val parity = pageOf(anchor) % 2
                val onParity = onPages.count { it % 2 == parity }
                if (onPages.size >= 2 && onPages.size * 2 >= pages.size || onParity >= 2 && onParity * 2 >= ofParity[parity]) {
                    for (s in near) found += what(s)
                }
            }
        }
        return found
    }

    // Words a hyphen joins.

    /**
     * What a document's own words say of a hyphen ending a line: [pairs], each two parts a hyphen
     * joins inside a word of a line ("self-evident" is "self-evident", "state-of-the-art" is
     * "state-of", "of-the" and "the-art"), and [words], every word written whole, in lower case.
     */
    private class Compounds(val pairs: Set<String>, val words: Set<String>) {
        /**
         * Whether the hyphen ending [before] (a paragraph's text so far) is the word's own, kept before
         * [next], its next line: the document writes the word with it elsewhere and never without it
         * ("self-" "evident", where "self-evident" is written and "selfevident" isn't). A word a
         * hyphen only broke is joined as [TextBlocks.joint] says.
         */
        fun keepsHyphen(before: CharSequence, next: String): Boolean {
            if (pairs.isEmpty() || before.length < 2 || before.last() != '-' && before.last() != '‐') return false
            var start = before.length - 1
            while (start > 0 && before[start - 1].isLetter()) start--
            val first = before.substring(start, before.length - 1)
            val second = next.takeWhile { it.isLetter() }
            if (first.isEmpty() || second.isEmpty()) return false
            return "$first-$second".lowercase(Locale.ROOT) in pairs && (first + second).lowercase(Locale.ROOT) !in words
        }
    }

    /** The [Compounds] of [pages]' lines. */
    private fun compounds(pages: List<FlowPageInput>): Compounds {
        val pairs = HashSet<String>()
        val words = HashSet<String>()
        for (page in pages) {
            for (line in page.lines + page.turned.flatMap { it.lines }) {
                for (match in COMPOUND.findAll(line.text)) {
                    val parts = match.value.lowercase(Locale.ROOT).split('-', '‐')
                    words += parts
                    for (k in 1 until parts.size) pairs += parts[k - 1] + "-" + parts[k]
                }
            }
        }
        return Compounds(pairs, words)
    }

    // The body text.

    private class Body(val size: Float, val family: FlowFamily)

    /** The size and family most of the letters of [pages] have, leaving out [running] lines and turned text. */
    private fun body(pages: List<FlowPageInput>, running: Set<SourceLine>): Body {
        val bySize = HashMap<Int, Long>()
        val byFamily = HashMap<FlowFamily, Long>()
        for (page in pages) {
            for (line in page.lines) {
                if (line in running || !(line.size.isFinite() && line.size > 0f)) continue
                val letters = line.text.count { it.isLetterOrDigit() }.toLong()
                if (letters == 0L) continue
                bySize.merge(Math.round(line.size * 2), letters, Long::plus)
                byFamily.merge(line.family, letters, Long::plus)
            }
        }
        // The smaller of two sizes as common: headings are bigger.
        val size = bySize.entries.maxWithOrNull(compareBy<Map.Entry<Int, Long>> { it.value }.thenByDescending { it.key })?.key?.let { it / 2f } ?: DEFAULT_SIZE
        val family = byFamily.entries.maxWithOrNull(compareBy<Map.Entry<FlowFamily, Long>> { it.value }.thenBy { it.key.ordinal })?.key ?: FlowFamily.SERIF
        return Body(size, family)
    }

    // A page.

    private fun pageItems(page: FlowPageInput, running: Set<SourceLine>, repeated: Set<PagePicture>, compounds: Compounds): List<Item> {
        page.wholePage?.let { return listOf(Picture(FlowPicture(it, page.width, page.height, page.page, wholePage = true))) }
        val lines = page.lines.filter { it !in running }
        // Running lines alone leave a covering picture in: a photo under the book's title and the page's number.
        val hasText = lines.isNotEmpty() || page.turned.any { it.lines.isNotEmpty() }
        val pictures = page.pictures.filter { picture ->
            val width = picture.right - picture.left
            val height = picture.bottom - picture.top
            val covering = width >= COVERING * page.width && height >= COVERING * page.height
            width >= MIN_PICTURE && height >= MIN_PICTURE && !(hasText && covering) && picture !in repeated
        }
        val items = ArrayList<Item>()
        items += ordered(units(withDropCaps(lines), page.width, page.height, page.page, turned = false, compounds), pictures, page.page, page.width)
        for (turned in page.turned) {
            items += ordered(units(turned.lines, turned.width, turned.height, page.page, turned = true, compounds), emptyList(), page.page, turned.width)
        }
        return items
    }

    /**
     * [lines] with each drop cap put back at the start of its paragraph's first line, and the lines
     * beside it moved out to where it starts (see [FlowBuilder]). A drop cap is one letter, or two
     * with an opening quote, not written right to left.
     */
    private fun withDropCaps(lines: List<SourceLine>): List<SourceLine> {
        val gone = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<SourceLine, Boolean>())
        val moved = java.util.IdentityHashMap<SourceLine, SourceLine>()
        for (cap in lines) {
            val letters = cap.text.trim()
            if (cap.rtl || letters.isEmpty() || letters.length > 2 || !letters.last().isLetter() || letters.dropLast(1).any { it !in OPENING_QUOTES }) continue
            val beside = lines.filter { line ->
                line !== cap && line !in gone && !moved.containsKey(line) && !line.rtl && line.size * DROP_CAP_SCALE <= cap.size &&
                    (line.top + line.bottom) / 2 in cap.top..cap.bottom &&
                    line.left >= cap.right - 0.5f * line.size && line.left <= cap.right + DROP_CAP_GAP_EM * line.size
            }.sortedBy { it.top }
            if (beside.size < 2 || beside.first().top > cap.top + 0.5f * cap.size) continue
            gone += cap
            val first = beside.first()
            val rest = first.text.trimStart()
            val runs = if (first.runs.isEmpty()) {
                emptyList()
            } else {
                val style = cap.runs.firstOrNull { it.text.isNotBlank() }
                val capRun = FlowRun(letters, bold = style?.bold ?: cap.bold, italic = style?.italic ?: false, link = style?.link)
                val lead = first.runs.indexOfFirst { it.text.isNotBlank() }
                listOf(capRun) + first.runs.drop(max(lead, 0)).mapIndexed { i, run -> if (i == 0) run.copy(text = run.text.trimStart()) else run }
            }
            moved[first] = first.copy(text = letters + rest, left = cap.left, runs = runs)
            for (line in beside.drop(1)) moved[line] = line.copy(left = cap.left)
        }
        if (gone.isEmpty()) return lines
        return lines.mapNotNull { if (it in gone) null else moved[it] ?: it }
    }

    /** [lines] of a page [width] × [height] points big grouped into the paragraphs, list items and tables they are, in the order [TextBlocks.group] gives. */
    private fun units(lines: List<SourceLine>, width: Float, height: Float, page: Int, turned: Boolean, compounds: Compounds): List<Piece> {
        if (lines.isEmpty()) return emptyList()
        if (lines.size > MAX_PAGE_LINES) {
            return lines.sortedWith(compareBy({ it.top }, { it.left })).mapNotNull { line ->
                TextBlocks.group(listOf(line), width, height).firstOrNull()?.let { Piece(para(it, page, turned, compounds), it.lines) }
            }
        }
        val gutters = if (turned) emptyList() else TextBlocks.gutters(lines)
        val blocks = TextBlocks.group(lines, width, height, gutters)
        val units = ArrayList<Piece>()
        // The blocks gone into a unit; those of a row beyond a gutter from a table's come after it.
        val used = BooleanArray(blocks.size)
        // The unit each block went into, unless a table's.
        val unitOf = IntArray(blocks.size) { -1 }
        for (i in blocks.indices) {
            if (used[i]) continue
            val table = if (turned) null else tableAt(blocks, i, page, width, gutters, used, compounds)
            if (table != null) {
                units += table
                continue
            }
            used[i] = true
            val block = blocks[i]
            val after = (i + 1 until blocks.size).firstOrNull { !used[it] }
            val next = after?.let { blocks[it] }
            if (after != null && next != null && marks(block, next) && !TextBlocks.apart(gutters, block.lines, next.lines)) {
                units += Piece(para(next, page, turned, compounds, marker = block.text.trim()), block.lines + next.lines)
                used[after] = true
                unitOf[i] = units.size - 1
                unitOf[after] = units.size - 1
                continue
            }
            units += Piece(para(block, page, turned, compounds), block.lines)
            unitOf[i] = units.size - 1
        }
        if (!turned) raggedTables(blocks, unitOf, units, width, gutters)
        return units
    }

    /**
     * Gives the [units] that are the cells of a table no [FlowTable] was made of because its rows
     * don't all have as many cells (an empty cell, a head over two columns) its number (see
     * [Piece.table]), so that [ordered] reads it a row after the other, each row's cells one after the
     * other, where the gaps between its columns would have it read a column at a time. Such a table
     * is rows of [blocks] side by side (see isRow), on their side of the page's [gutters], each just
     * under the one before (no more than [ROW_GAP_EM] font sizes, and not into it), a row of one cell
     * between them too, every cell in a column with a cell of another of its rows; two rows of cells
     * side by side at least, three rows in all, and not all of them with as many cells. [unitOf] says
     * which unit each block went into (-1 for a table's).
     */
    private fun raggedTables(blocks: List<SourceBlock>, unitOf: IntArray, units: List<Piece>, width: Float, gutters: List<Gutter>) {
        val rows = ArrayList<MutableList<SourceBlock>>()
        val rowUnits = ArrayList<MutableList<Int>>()
        for (i in blocks.indices) {
            if (unitOf[i] < 0) continue
            if (rows.isNotEmpty() && rows.last().first().row == blocks[i].row) {
                rows.last() += blocks[i]
                rowUnits.last() += unitOf[i]
            } else {
                rows += arrayListOf(blocks[i])
                rowUnits += arrayListOf(unitOf[i])
            }
        }
        fun cells(row: List<SourceBlock>): Boolean =
            row.size >= 2 && isRow(row, width) && row.zipWithNext().none { (a, b) -> TextBlocks.apart(gutters, a.lines, b.lines) }
        fun under(above: SourceBlock, below: SourceBlock): Boolean {
            val size = max(above.size, below.size)
            return min(above.right, below.right) > max(above.left, below.left) || abs(above.left - below.left) <= 1.5f * size || abs(above.right - below.right) <= 1.5f * size
        }
        var number = 0
        var start = 0
        while (start < rows.size) {
            if (!cells(rows[start])) {
                start++
                continue
            }
            var end = start + 1
            var left = rows[start].minOf { it.left }
            var right = rows[start].maxOf { it.right }
            while (end < rows.size) {
                val row = rows[end]
                val above = rows[end - 1]
                val size = max(above.maxOf { it.size }, row.maxOf { it.size })
                val gap = row.minOf { it.top } - above.maxOf { it.bottom }
                if (gap < -0.5f * size || gap > ROW_GAP_EM * size) break
                val single = row.size == 1 && row[0].lines.size <= MAX_CELL_LINES && row[0].right - row[0].left < COLUMN_SHARE * width &&
                    row[0].left >= left - 0.5f * size && row[0].right <= right + 0.5f * size
                if (!cells(row) && !single) break
                if (row.size >= 2) {
                    left = min(left, row.minOf { it.left })
                    right = max(right, row.maxOf { it.right })
                }
                end++
            }
            // A row of one cell after the last of cells is the text after the table.
            while (end > start + 1 && rows[end - 1].size == 1) end--
            val table = start until end
            val withCells = table.filter { rows[it].size >= 2 }
            val mated = table.all { r -> rows[r].all { cell -> table.any { other -> other != r && rows[other].any { under(it, cell) } } } }
            if (table.count() >= 3 && withCells.size >= 2 && withCells.map { rows[it].size }.distinct().size >= 2 && mated) {
                for (r in table) for (unit in rowUnits[r]) {
                    units[unit].table = number
                    units[unit].tableRow = r
                }
                number++
            }
            start = end
        }
    }

    /**
     * Whether [block], one line, is the bullet or number of the list item [next] beside it in its
     * row, or a footnote's number set smaller; an item has words (a number beside a number is a table's).
     */
    private fun marks(block: SourceBlock, next: SourceBlock): Boolean {
        if (block.row != next.row || block.lines.size != 1 || next.text.none(Char::isLetter)) return false
        val text = block.text.trim()
        val marker = TextBlocks.isMarkerOnly(text) || TextBlocks.isNoteMark(text) && block.size < TextBlocks.NOTE_SIZE * next.size
        if (!marker) return false
        val gap = if (next.rtl) block.left - next.right else next.left - block.right
        return gap >= -0.5f * next.size && gap <= MARKER_GAP_EM * next.size
    }

    /**
     * The table starting at [blocks]' [start], its blocks then [used]; null when none starts there
     * (see [FlowBuilder]). Its rows are the blocks of a row on its side of the page's [gutters]: the
     * lines of the column beside it are no cells of it.
     */
    private fun tableAt(blocks: List<SourceBlock>, start: Int, page: Int, width: Float, gutters: List<Gutter>, used: BooleanArray, compounds: Compounds): Piece? {
        if (start > 0 && blocks[start - 1].row == blocks[start].row && !TextBlocks.apart(gutters, blocks[start - 1].lines, blocks[start].lines)) return null
        /** [from] until [to], blocks of one row, in the parts that gutters keep apart. */
        fun parts(from: Int, to: Int): List<IntRange> {
            val found = ArrayList<IntRange>()
            var first = from
            for (k in from + 1 until to) if (TextBlocks.apart(gutters, blocks[k - 1].lines, blocks[k].lines)) {
                found += first until k
                first = k
            }
            found += first until to
            return found
        }
        val rows = ArrayList<List<SourceBlock>>()
        val taken = ArrayList<Int>()
        var left = 0f
        var right = 0f
        var j = start
        while (j < blocks.size) {
            var end = j + 1
            while (end < blocks.size && blocks[end].row == blocks[j].row) end++
            val part = if (rows.isEmpty()) {
                parts(j, end).first()
            } else {
                parts(j, end).firstOrNull { range -> range.any { min(blocks[it].right, right) > max(blocks[it].left, left) } }
            } ?: break
            if (part.any { used[it] }) break
            val row = part.map { blocks[it] }
            if (!isRow(row, width)) break
            val previous = rows.lastOrNull()
            if (previous != null && !(previous.size == row.size && follows(previous, row))) break
            if (rows.isEmpty()) {
                left = row.minOf { it.left }
                right = row.maxOf { it.right }
            }
            rows += row
            taken += part
            j = end
        }
        if (rows.size < 2) return null
        for (k in taken) used[k] = true
        val cells = rows.map { row -> row.map { para(it, page, turned = false, compounds) } }
        // Read from the right as its rows are (see isRow), however many of its cells are numbers.
        val rtl = leftward(rows.first())
        return Piece(Table(cells, page, rtl), rows.flatMap { row -> row.flatMap { it.lines } })
    }

    /**
     * Whether [row], blocks starting side by side, can be a table's row: two or more, each of a few
     * lines, apart from each other in the order they are read (from the right in a Hebrew or Arabic
     * one, see [leftward]), not a list's item nor two columns of text.
     */
    private fun isRow(row: List<SourceBlock>, width: Float): Boolean {
        if (row.size < 2) return false
        if (row.size == 2 && (marks(row[0], row[1]) || row.all { it.right - it.left >= COLUMN_SHARE * width })) return false
        if (row.any { it.lines.size > MAX_CELL_LINES }) return false
        val leftward = leftward(row)
        return row.zipWithNext().all { (a, b) -> if (leftward) b.right <= a.left + 0.5f * a.size else b.left >= a.right - 0.5f * a.size }
    }

    /** Whether [row], blocks side by side in the order grouping reads them, is read from the right. */
    private fun leftward(row: List<SourceBlock>): Boolean = row.size >= 2 && row.first().left > row.last().left

    /** Whether [row] follows [previous] as a table's next row: just below it, each cell under the one before it. */
    private fun follows(previous: List<SourceBlock>, row: List<SourceBlock>): Boolean {
        val size = max(previous.maxOf { it.size }, row.maxOf { it.size })
        val gap = row.minOf { it.top } - previous.maxOf { it.bottom }
        if (gap < -0.5f * size || gap > ROW_GAP_EM * size) return false
        return previous.zip(row).all { (above, below) ->
            min(above.right, below.right) > max(above.left, below.left) || abs(above.left - below.left) <= 1.5f * size || abs(above.right - below.right) <= 1.5f * size
        }
    }

    /** [block] as a paragraph of [page] being made, with [marker]. */
    private fun para(block: SourceBlock, page: Int, turned: Boolean, compounds: Compounds, marker: String? = null): Para {
        var letters = 0
        var boldLetters = 0
        val families = IntArray(FlowFamily.entries.size)
        for (line in block.lines) {
            val count = line.text.count { it.isLetterOrDigit() }
            families[line.family.ordinal] += count
            if (line.runs.isEmpty()) {
                letters += count
                if (line.bold) boldLetters += count
            } else {
                for (run in line.runs) {
                    val inRun = run.text.count { it.isLetterOrDigit() }
                    letters += inRun
                    if (run.bold) boldLetters += inRun
                }
            }
        }
        val family = FlowFamily.entries.maxWith(compareBy<FlowFamily> { families[it.ordinal] }.thenByDescending { it.ordinal })
        return Para(
            runsOf(block, compounds), block.size, page, family, block.align, block.rtl, marker, block.lines.size, boldLetters * 2 > letters, turned,
            page, block.left, block.top, block.right, block.bottom,
        )
    }

    /** [block]'s text as runs: its lines' runs, each line joined on to the one before (see [joinOn]). */
    private fun runsOf(block: SourceBlock, compounds: Compounds): MutableList<FlowRun> {
        val runs = ArrayList<FlowRun>()
        val text = StringBuilder()
        for (line in block.lines) {
            val pieces = line.runs.ifEmpty { listOf(FlowRun(line.text.trim(), bold = line.bold)) }.filter { it.text.isNotEmpty() }
            if (pieces.isEmpty()) continue
            if (text.isNotEmpty()) joinOn(runs, text, pieces, compounds)
            for (piece in pieces) {
                add(runs, piece)
                text.append(piece.text)
            }
        }
        return runs
    }

    /**
     * Joins [nextRuns] on to [runs], whose text is [text], as a paragraph's next line: takes off what
     * [TextBlocks.joint] drops and adds what goes between; but a hyphen ending [text] stays where
     * [compounds] says it is a word's own ("self-" "evident"), and no space goes into a web address
     * its link shows broken at the line's end (see [WebLinks.breaksAddress]).
     */
    private fun joinOn(runs: MutableList<FlowRun>, text: StringBuilder, nextRuns: List<FlowRun>, compounds: Compounds) {
        val next = nextRuns.joinToString("") { it.text }
        val joint = TextBlocks.joint(text, next).let {
            when {
                it.drop == 1 && compounds.keepsHyphen(text, next) -> TextBlocks.Joint(0, "")
                it.drop == 0 && it.between == " " && WebLinks.breaksAddress(runs, nextRuns) -> TextBlocks.Joint(0, "")
                else -> it
            }
        }
        var drop = joint.drop
        text.setLength(text.length - drop)
        while (drop > 0 && runs.isNotEmpty()) {
            val last = runs.last()
            if (last.text.length <= drop) {
                drop -= last.text.length
                runs.removeAt(runs.size - 1)
            } else {
                runs[runs.size - 1] = last.copy(text = last.text.substring(0, last.text.length - drop))
                drop = 0
            }
        }
        if (joint.between.isNotEmpty() && runs.isNotEmpty()) {
            val last = runs.last()
            // A space between two lines is in no superscript. It is in the line's link, which keeps it
            // only when the next line goes on with the same link (see WebLinks.trimmed).
            if (last.raised) runs += FlowRun(joint.between, last.bold, last.italic, link = last.link) else runs[runs.size - 1] = last.copy(text = last.text + joint.between)
            text.append(joint.between)
        }
    }

    /** Adds [run] to [runs], into the last one when it has the same style and link. */
    private fun add(runs: MutableList<FlowRun>, run: FlowRun) {
        val last = runs.lastOrNull()
        if (last != null && last.bold == run.bold && last.italic == run.italic && last.raised == run.raised && last.link == run.link) {
            runs[runs.size - 1] = last.copy(text = last.text + run.text)
        } else {
            runs += run
        }
    }

    /** [runs] with no empty run, and runs of one style one run. */
    private fun merged(runs: List<FlowRun>): List<FlowRun> {
        val out = ArrayList<FlowRun>(runs.size)
        for (run in runs) if (run.text.isNotEmpty()) add(out, run)
        return out
    }

    /**
     * [units] and [pictures] of a page [width] points wide in reading order: columns one after the
     * other, by [ReadingOrder] over their lines and the pictures' boxes (mirrored on a page of mostly
     * right-to-left text); each unit where its first line comes.
     */
    private fun ordered(units: List<Piece>, pictures: List<PagePicture>, page: Int, width: Float): List<Item> {
        val items = units.map { it.item } + pictures.map { Picture(FlowPicture(it.file, it.right - it.left, it.bottom - it.top, page)) }
        if (items.size < 2) return items
        var rtlLetters = 0
        var letters = 0
        for (unit in units) for (line in unit.lines) {
            val count = line.text.count { it.isLetter() }
            letters += count
            if (line.rtl) rtlLetters += count
        }
        val mirrored = rtlLetters * 2 > letters
        val quads = ArrayList<OcrQuad>()
        val owners = ArrayList<Int>()
        fun place(left: Float, top: Float, right: Float, bottom: Float, owner: Int) {
            val l = if (mirrored) width - right else left
            val r = if (mirrored) width - left else right
            if (!(l.isFinite() && r.isFinite() && top.isFinite() && bottom.isFinite())) return
            quads += OcrQuad(listOf(OcrPoint(l, top), OcrPoint(r, top), OcrPoint(r, bottom), OcrPoint(l, bottom)))
            owners += owner
        }
        units.forEachIndexed { u, unit -> for (line in unit.lines) place(line.left, line.top, line.right, line.bottom, u) }
        pictures.forEachIndexed { p, picture -> place(picture.left, picture.top, picture.right, picture.bottom, units.size + p) }
        val first = IntArray(items.size) { Int.MAX_VALUE }
        for ((rank, quad) in ReadingOrder.of(quads).withIndex()) {
            val owner = owners[quad]
            if (rank < first[owner]) first[owner] = rank
        }
        // A table whose rows have cells missing is read a row after the other, each row's cells in the
        // page's direction, where its first cell comes; only where nothing else comes between its cells.
        val within = IntArray(items.size) { it }
        for (table in units.mapNotNull { unit -> unit.table.takeIf { it >= 0 } }.distinct()) {
            val cells = units.indices.filter { units[it].table == table }
            val from = cells.minOf { first[it] }
            val to = cells.maxOf { first[it] }
            if (to == Int.MAX_VALUE || items.indices.any { it !in cells && first[it] in from..to }) continue
            val read = cells.sortedWith(
                compareBy<Int>({ units[it].tableRow }, { cell -> units[cell].lines.minOf { if (mirrored) -it.right else it.left } }),
            )
            for ((k, cell) in read.withIndex()) {
                first[cell] = from
                within[cell] = k
            }
        }
        // Stable: what has no place keeps the order it came in, after the rest.
        return items.indices.sortedWith(compareBy({ first[it] }, { within[it] })).map { items[it] }
    }

    // Across the document.

    /** Makes headings of the short big paragraphs of [items] (see [FlowBuilder]). */
    private fun headings(items: List<Item>, bodySize: Float) {
        val candidates = items.filterIsInstance<Para>().filter {
            !it.turned && it.lineCount <= HEADING_LINES && it.size >= HEADING_SCALE * bodySize && it.text.any(Char::isLetter) &&
                !brokenWord(it.text.trimEnd()) && !(it.lineCount > 1 && TextBlocks.endsSentence(it.text.trimEnd()))
        }
        if (candidates.isEmpty()) return
        val levels = HashMap<Float, Int>()
        var level = 0
        var anchor = Float.MAX_VALUE
        for (size in candidates.map { it.size }.distinct().sortedDescending()) {
            if (size * SAME_LEVEL < anchor) {
                level = min(level + 1, 3)
                anchor = size
            }
            levels[size] = level
        }
        for (para in candidates) para.heading = levels.getValue(para.size)
    }

    /**
     * Joins the lines of a heading that grouping kept apart (a title in capitals, each line of which
     * starts like an address's next line) into one: headings of one level following each other on a
     * page, of one size, lined up alike, the next at most [HEADING_GAP_EM] of their size below the one before.
     */
    private fun joinHeadings(items: MutableList<Item>, compounds: Compounds) {
        var i = 0
        while (i < items.size - 1) {
            val first = items[i] as? Para
            val next = items[i + 1] as? Para
            if (first == null || next == null || !headingGoesOn(first, next)) {
                i++
                continue
            }
            val text = StringBuilder(first.text)
            joinOn(first.runs, text, next.runs, compounds)
            for (run in next.runs) add(first.runs, run)
            first.left = min(first.left, next.left)
            first.right = max(first.right, next.right)
            first.bottom = next.bottom
            items.removeAt(i + 1)
        }
    }

    /** Whether [next] is the next line of the heading [first] (see [joinHeadings]). */
    private fun headingGoesOn(first: Para, next: Para): Boolean {
        if (first.heading == 0 || next.heading != first.heading || first.turned || next.turned || next.marker != null) return false
        if (next.page != first.page || first.lastPage != first.page || next.size != first.size || next.align != first.align || next.rtl != first.rtl) return false
        val em = first.size
        val gap = next.top - first.bottom
        if (gap < -0.5f * em || gap > HEADING_GAP_EM * em) return false
        return when (next.align) {
            BlockAlign.CENTER -> abs((next.left + next.right) / 2 - (first.left + first.right) / 2) <= em
            BlockAlign.START -> if (first.rtl) abs(next.right - first.right) <= em else abs(next.left - first.left) <= em
            BlockAlign.END -> if (first.rtl) abs(next.left - first.left) <= em else abs(next.right - first.right) <= em
        }
    }

    /** Makes a heading of each short paragraph a bookmark names on its page, at the bookmark's level (3 at most). */
    private fun bookmarkHeadings(items: List<Item>, bookmarks: List<FlowBookmark>) {
        if (bookmarks.isEmpty()) return
        val byPage = items.filterIsInstance<Para>().filter { !it.turned }.groupBy { it.page }
        for (bookmark in bookmarks) {
            val title = comparable(bookmark.title)
            if (title.isEmpty()) continue
            val named = byPage[bookmark.page]?.firstOrNull { it.lineCount <= HEADING_LINES && comparable(it.text) == title } ?: continue
            if (named.heading == 0) named.heading = bookmark.level.coerceIn(1, 3)
        }
    }

    /** [text] lowercased with only its letters and digits, to compare a bookmark's title with a paragraph's. */
    private fun comparable(text: String): String = buildString { for (c in text) if (c.isLetterOrDigit()) append(c.lowercaseChar()) }

    /**
     * A body paragraph that starts with a list's bullet or number gets it as its marker; a heading
     * keeps the number it was given back in its text ("2" "Methods" is "2 Methods").
     */
    private fun markers(items: List<Item>) {
        for (para in items.filterIsInstance<Para>()) {
            val marker = para.marker
            if (para.heading > 0) {
                if (marker != null && para.runs.isNotEmpty()) {
                    val first = para.runs.first()
                    para.runs.add(0, FlowRun("$marker ", first.bold, first.italic))
                    para.marker = null
                }
                continue
            }
            if (marker != null || para.turned) continue
            val found = TextBlocks.markerOf(para.text) ?: continue
            // Taken off the runs, with the spaces after it.
            var drop = found.length
            while (drop < para.text.length && para.text[drop].isWhitespace()) drop++
            val runs = para.runs
            while (drop > 0 && runs.isNotEmpty()) {
                val run = runs.first()
                if (run.text.length <= drop) {
                    drop -= run.text.length
                    runs.removeAt(0)
                } else {
                    runs[0] = run.copy(text = run.text.substring(drop))
                    drop = 0
                }
            }
            para.marker = found
        }
    }

    /** Joins each paragraph cut by a page's or a column's end with its rest (see [FlowBuilder]). */
    private fun join(items: MutableList<Item>, compounds: Compounds) {
        var i = 0
        while (i < items.size) {
            val first = items[i] as? Para
            if (first == null || first.heading != 0 || first.turned) {
                i++
                continue
            }
            var j = i + 1
            while (j < items.size) {
                val between = items[j]
                val skipped = between is Picture && !between.picture.wholePage ||
                    between is Para && (between.turned || between.page == first.lastPage && between.size < FOOTNOTE_SIZE * first.size)
                if (!skipped) break
                j++
            }
            val rest = items.getOrNull(j) as? Para
            if (rest != null && joins(first, rest)) {
                val text = StringBuilder(first.text)
                joinOn(first.runs, text, rest.runs, compounds)
                for (run in rest.runs) add(first.runs, run)
                first.lastPage = rest.page
                first.left = rest.left
                first.top = rest.top
                first.right = rest.right
                first.bottom = rest.bottom
                items.removeAt(j)
                // It may go on further still.
                continue
            }
            i++
        }
    }

    /** Whether [text] ends with a word broken by a hyphen ("complex-"), as a line of running text does and a heading doesn't. */
    private fun brokenWord(text: String): Boolean = text.length >= 2 && (text.last() == '-' || text.last() == '‐') && text[text.length - 2].isLetter()

    /** Whether [rest] is the rest of [first], cut by a page's or a column's end (see [FlowBuilder]). */
    private fun joins(first: Para, rest: Para): Boolean {
        if (rest.heading != 0 || rest.marker != null || rest.turned) return false
        if (max(first.size, rest.size) > min(first.size, rest.size) * (1 + TextBlocks.SIZE_TOLERANCE)) return false
        if (first.family != rest.family || first.rtl != rest.rtl || first.bold != rest.bold) return false
        val elsewhere = rest.page == first.lastPage + 1 || rest.page == first.lastPage && rest.top < first.top &&
            min(first.right, rest.right) - max(first.left, rest.left) < 0.5f * min(first.right - first.left, rest.right - rest.left)
        if (!elsewhere) return false
        val text = first.text.trimEnd()
        val next = rest.text.trimStart()
        if (text.isEmpty() || next.isEmpty()) return false
        if (TextBlocks.endsSentence(text) && !brokenWord(text)) return false
        val start = next.codePointAt(0)
        return Character.isLetter(start) && Character.isLowerCase(start)
    }

    /**
     * The outline: [bookmarks] of the pages there are, each leading to the paragraph on its page that
     * says its title, else to the page's first block; without any, the headings. Levels well nested.
     */
    private fun outline(blocks: List<FlowBlock>, bookmarks: List<FlowBookmark>): List<FlowOutlineEntry> {
        val firstOfPage = HashMap<Int, Int>()
        blocks.forEachIndexed { i, block -> firstOfPage.putIfAbsent(block.page, i) }
        val entries = ArrayList<FlowOutlineEntry>()
        for (bookmark in bookmarks) {
            val title = bookmark.title.replace(SPACES, " ").trim()
            if (title.isEmpty()) continue
            val start = firstOfPage[bookmark.page] ?: continue
            val wanted = comparable(title)
            var target = start
            var i = start
            while (i < blocks.size && blocks[i].page == bookmark.page) {
                val block = blocks[i]
                if (block is FlowParagraph && wanted.isNotEmpty() && comparable(block.text) == wanted) {
                    target = i
                    break
                }
                i++
            }
            entries += FlowOutlineEntry(title, bookmark.level, target)
        }
        if (entries.isEmpty()) {
            blocks.forEachIndexed { i, block ->
                if (block is FlowParagraph && block.heading > 0) {
                    val title = block.text.replace(SPACES, " ").trim()
                    if (title.isNotEmpty()) entries += FlowOutlineEntry(title, block.heading, i)
                }
            }
        }
        var previous = 0
        return entries.map { entry ->
            val level = entry.level.coerceIn(1, previous + 1)
            previous = level
            if (level == entry.level) entry else entry.copy(level = level)
        }
    }
}
