package io.github.nath_goa.usugami.core

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

// PDF to EPUB and PDF to Word: a PDF's web links, kept as links on the words they cover.

/**
 * The links PDF to EPUB and PDF to Word keep: a PDF's link that leads to a web page, an e-mail
 * address or a phone number becomes a link on the words it covers (see [FlowRun.link]). A link that
 * leads anywhere else (a place in the PDF, a file, a script) leaves its words as plain text.
 */
object WebLinks {
    /** The longest address kept, in characters: a longer one leaves its words as plain text. */
    const val MAX_LENGTH = 2000

    /** The schemes a link may have: web pages, e-mail, phone numbers. Any other leads nowhere a reader should go. */
    private val SCHEMES = setOf("http", "https", "mailto", "tel")

    /** A scheme as RFC 3986 writes it, at the start, then its colon. */
    private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.\\-]*):")

    /**
     * [raw], the address of a PDF's link (its /URI), as a document's link leads to it; null when it
     * doesn't become a link: its scheme isn't http, https, mailto or tel, in any case (javascript:,
     * file:, data:, content:, intent:, ftp:, or none, as a relative address has), nothing follows the
     * scheme (a web address needs "//" and a host), or it is longer than [MAX_LENGTH] characters.
     *
     * Cleaned first: control characters and what XML can't hold left out, white space at both ends
     * taken off, the scheme in small letters (Android matches schemes only so), and a space inside
     * written "%20", as browsers send it. The same address cleaned again stays as it is.
     */
    fun address(raw: String?): String? {
        if (raw == null) return null
        val kept = StringBuilder(raw.length)
        FlowXml.forEachKept(raw) { code -> if (!Character.isISOControl(code)) kept.appendCodePoint(code) }
        val trimmed = kept.trim().toString()
        val scheme = SCHEME.find(trimmed)?.groupValues?.get(1)?.lowercase(Locale.ROOT) ?: return null
        if (scheme !in SCHEMES) return null
        val rest = trimmed.substring(scheme.length + 1)
        val leads = if (scheme == "http" || scheme == "https") {
            rest.startsWith("//") && rest.length > 2 && rest[2] != '/' && rest[2] != '?' && rest[2] != '#'
        } else {
            rest.isNotEmpty()
        }
        if (!leads) return null
        val address = "$scheme:" + rest.replace(" ", "%20")
        return address.takeIf { it.length <= MAX_LENGTH }
    }

    /**
     * [runs] with what lies at either end of each link but isn't its own taken out of it, as mail
     * apps leave it out of an address they find in a sentence: white space; after it, a sentence's
     * mark (. , ; : ! ? and the Arabic and Chinese ones), which Word's boxes take in as they reach
     * into the next letter; a bracket or quote whose other half isn't in the link; a pair of them
     * around all of it. A link is its runs one after another with the same [FlowRun.link], and what
     * is between its first and last letter stays in it (the space between two of its words, two of
     * its lines). A link left with no letter or digit is no link: a bracket or a dash alone, as
     * right-to-left text set apart from its link's words leaves one. An empty run of a link is left out.
     */
    fun trimmed(runs: List<FlowRun>): List<FlowRun> {
        if (runs.none { it.link != null }) return runs
        val out = ArrayList<FlowRun>(runs.size + 4)
        var i = 0
        while (i < runs.size) {
            val link = runs[i].link
            if (link == null) {
                out += runs[i]
                i++
                continue
            }
            var end = i + 1
            while (end < runs.size && runs[end].link == link) end++
            val stretch = runs.subList(i, end).filter { it.text.isNotEmpty() }
            val (from, to) = ownPart(stretch.joinToString("") { it.text })
            // Each run cut where the link's own part starts and ends: before and after it, no link.
            var at = 0
            for (run in stretch) {
                val next = at + run.text.length
                val start = from.coerceIn(at, next)
                val stop = to.coerceIn(start, next)
                if (start > at) out += run.copy(text = run.text.substring(0, start - at), link = null)
                if (stop > start) out += run.copy(text = run.text.substring(start - at, stop - at))
                if (next > stop) out += run.copy(text = run.text.substring(stop - at), link = null)
                at = next
            }
            i = end
        }
        return out
    }

    /**
     * Whether a line starting with [after] goes on with a web address that the text [before] ends
     * with, broken in two at the line's end ("https://" "example.org/a"): the words on both sides of
     * the break are in one link, and together, with no space, are part of that link's own address,
     * with a "/", ".", ":" or "@" in them, as an address shown in full is. Such a break wants no space.
     */
    fun breaksAddress(before: List<FlowRun>, after: List<FlowRun>): Boolean {
        val link = before.lastOrNull { it.text.isNotEmpty() }?.link ?: return false
        if (after.firstOrNull { it.text.isNotEmpty() }?.link != link) return false
        val end = StringBuilder()
        for (run in before.asReversed()) {
            if (run.text.isEmpty()) continue
            if (run.link != link) break
            end.insert(0, run.text)
        }
        val start = StringBuilder()
        for (run in after) {
            if (run.text.isEmpty()) continue
            if (run.link != link) break
            start.append(run.text)
        }
        // The link's last word before the break and its first after it, without the sentence's brackets and marks.
        val tail = end.substring(end.indexOfLast { it.isWhitespace() } + 1).trimStart { it in CLOSER }
        val space = start.indexOfFirst { it.isWhitespace() }
        val head = start.substring(0, if (space < 0) start.length else space).trimEnd { it in MARKS || it in OPENER }
        if (tail.isEmpty() || head.isEmpty()) return false
        val joined = tail + head
        return joined.any { it in "/.:@" } && joined in link
    }

    /** Where a link's [text] starts and ends, as [trimmed] takes it: what is before or after stays out of the link. */
    private fun ownPart(text: String): Pair<Int, Int> {
        var from = 0
        var to = text.length
        while (from < to) {
            val first = text[from]
            val last = text[to - 1]
            if (first.isWhitespace()) {
                from++
                continue
            }
            if (last.isWhitespace() || last in MARKS) {
                to--
                continue
            }
            val closer = CLOSER[first]
            if (closer != null) {
                val match = closing(text, from, to, first, closer)
                // Its other half outside the link, or ending all of it: both are the sentence's.
                if (match < 0 || match == to - 1) {
                    from++
                    if (match == to - 1) to--
                    continue
                }
            }
            val opener = OPENER[last]
            if (opener != null && opening(text, from, to - 1, opener, last) < 0) {
                to--
                continue
            }
            break
        }
        if (text.substring(from, to).codePoints().noneMatch(Character::isLetterOrDigit)) return text.length to text.length
        return from to to
    }

    /** Where in [text], up to [to], the [opener] at [from] is closed by its [closer]; -1 when it isn't. */
    private fun closing(text: String, from: Int, to: Int, opener: Char, closer: Char): Int {
        var depth = 0
        for (k in from until to) {
            val c = text[k]
            if (opener == closer) {
                if (c == closer && k > from) return k
            } else if (c == opener) {
                depth++
            } else if (c == closer && --depth == 0) {
                return k
            }
        }
        return -1
    }

    /** Where in [text], from [from] on, the [closer] at [last] is opened by its [opener]; -1 when it isn't. */
    private fun opening(text: String, from: Int, last: Int, opener: Char, closer: Char): Int {
        var depth = 0
        for (k in last downTo from) {
            val c = text[k]
            if (opener == closer) {
                if (c == opener && k < last) return k
            } else if (c == closer) {
                depth++
            } else if (c == opener && --depth == 0) {
                return k
            }
        }
        return -1
    }

    /** The marks a sentence puts after a word, never a link's own last letter. */
    private const val MARKS = ".,;:!?。、，．！？；：،؛؟۔"

    /** Each bracket's or quote's closing half, by its opening half. */
    private val CLOSER = mapOf(
        '(' to ')', '[' to ']', '{' to '}', '"' to '"', '“' to '”', '‘' to '’', '„' to '“', '«' to '»', '‹' to '›',
        '（' to '）', '［' to '］', '｛' to '｝', '「' to '」', '『' to '』', '【' to '】', '〈' to '〉', '《' to '》',
    )

    /** Each bracket's or quote's opening half, by its closing half. */
    private val OPENER = CLOSER.entries.associate { (opener, closer) -> closer to opener }
}

/**
 * Where a page's link leads and what of the page it covers: its [address] (see [WebLinks.address])
 * and its box [left], [top], [right], [bottom] in points from the page's top-left corner as shown,
 * y down, as a [SourceLine]'s box is.
 */
class LinkArea(val address: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * The links of a page [width] by [height] points, to tell which one each letter is in. A letter is in
 * a link when its centre is inside the link's box; else, when its centre is within [UP_EM] of its font
 * size above or below it (a box drawn a little low). Never beside it: a box drawn a little long, as
 * LaTeX draws them a point past their words, would take in the full stop or bracket next to a link.
 * Where two links hold a letter, the smaller box wins, and of two as big, the one listed later (drawn
 * over the other, so it is the one a tap reaches). A box with a side that isn't a number, or with no
 * width or height, is no link; nor is one over more than [MOST_OF_PAGE] of the page (a flyer's or a
 * watermark's link over all of it), which would make every word under it one link to tap by mistake.
 *
 * The boxes are sorted into bands across the page, so a page with many links finds each letter's
 * among the few in its band, not among all of them.
 */
class LinkAreas(areas: List<LinkArea>, width: Float, height: Float) {
    private val areas: List<LinkArea> = areas.filter { area ->
        area.left.isFinite() && area.top.isFinite() && area.right.isFinite() && area.bottom.isFinite() &&
            area.right > area.left && area.bottom > area.top && !coversMost(area, width, height)
    }
    private val bandCount = if (height.isFinite() && height > 0f) ceil(height / BAND).toInt().coerceIn(1, MAX_BANDS) else 1
    private val bandHeight = if (bandCount > 1) height / bandCount else Float.MAX_VALUE

    /** Each band's links, as indexes into [areas], in their order. */
    private val bands: Array<IntArray>

    init {
        val lists = Array(bandCount) { ArrayList<Int>() }
        for ((index, area) in this.areas.withIndex()) for (band in band(area.top)..band(area.bottom)) lists[band] += index
        bands = Array(bandCount) { lists[it].toIntArray() }
    }

    /** Whether the page has no link at all. */
    val isEmpty: Boolean get() = areas.isEmpty()

    private fun band(y: Float): Int = if (bandCount == 1) 0 else (y / bandHeight).toInt().coerceIn(0, bandCount - 1)

    /** The address of the link a letter whose centre is at ([x], [y]), set [size] points big, is in; null for none (see [LinkAreas]). */
    fun addressAt(x: Float, y: Float, size: Float): String? {
        if (areas.isEmpty() || !x.isFinite() || !y.isFinite()) return null
        val up = if (size.isFinite() && size > 0f) UP_EM * size else 0f
        var inside = -1
        var near = -1
        // A box in two bands is met twice: it is the same box, and wins or loses the same way.
        for (band in band(y - up)..band(y + up)) {
            for (index in bands[band]) {
                val area = areas[index]
                if (x >= area.left && x <= area.right && y >= area.top && y <= area.bottom) {
                    if (inside < 0 || wins(index, inside)) inside = index
                } else if (inside < 0 && x >= area.left && x <= area.right && y >= area.top - up && y <= area.bottom + up) {
                    if (near < 0 || wins(index, near)) near = index
                }
            }
        }
        val found = if (inside >= 0) inside else near
        return if (found >= 0) areas[found].address else null
    }

    /** Whether the link at [index] of [areas] wins over the one at [other]: smaller, or as big and listed later. */
    private fun wins(index: Int, other: Int): Boolean {
        val size = sizeOf(areas[index])
        val otherSize = sizeOf(areas[other])
        return size < otherSize || size == otherSize && index > other
    }

    private fun sizeOf(area: LinkArea): Float = (area.right - area.left) * (area.bottom - area.top)

    companion object {
        /** A letter's centre this share of its font size above or below a link's box is still in it. */
        const val UP_EM = 0.25f

        /** A link's box over more of the page than this share, of the page's area, is no link. */
        const val MOST_OF_PAGE = 0.5f

        /** Whether [area], the part of it on the page, covers more than [MOST_OF_PAGE] of a page [width] by [height] points. */
        private fun coversMost(area: LinkArea, width: Float, height: Float): Boolean {
            if (!(width.isFinite() && height.isFinite() && width > 0f && height > 0f)) return false
            val across = min(area.right, width) - max(area.left, 0f)
            val down = min(area.bottom, height) - max(area.top, 0f)
            return across > 0f && down > 0f && across * down > MOST_OF_PAGE * width * height
        }

        /** A band's height, in points, and the most bands a page has. */
        private const val BAND = 16f
        private const val MAX_BANDS = 1024
    }
}
