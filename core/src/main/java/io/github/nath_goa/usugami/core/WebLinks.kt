package io.github.nath_goa.usugami.core

import java.util.Locale
import kotlin.math.ceil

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
     * [runs] with the white space at either end of each link taken out of it: a link is its runs one
     * after another with the same [FlowRun.link], and what is between its first and last letter
     * stays in it (the space between two of its words, two of its lines). An empty run of a link is
     * left out.
     */
    fun spacesOutside(runs: List<FlowRun>): List<FlowRun> {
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
            val stretch = runs.subList(i, end).filter { it.text.isNotEmpty() }.toMutableList()
            val before = ArrayList<FlowRun>()
            while (stretch.isNotEmpty()) {
                val run = stretch.first()
                val spaces = run.text.length - run.text.trimStart().length
                if (spaces == 0) break
                before += run.copy(text = run.text.substring(0, spaces), link = null)
                if (spaces == run.text.length) {
                    stretch.removeAt(0)
                } else {
                    stretch[0] = run.copy(text = run.text.substring(spaces))
                    break
                }
            }
            val after = ArrayList<FlowRun>()
            while (stretch.isNotEmpty()) {
                val run = stretch.last()
                val spaces = run.text.length - run.text.trimEnd().length
                if (spaces == 0) break
                after.add(0, run.copy(text = run.text.substring(run.text.length - spaces), link = null))
                if (spaces == run.text.length) {
                    stretch.removeAt(stretch.size - 1)
                } else {
                    stretch[stretch.size - 1] = run.copy(text = run.text.substring(0, run.text.length - spaces))
                    break
                }
            }
            out += before
            out += stretch
            out += after
            i = end
        }
        return out
    }
}

/**
 * Where a page's link leads and what of the page it covers: its [address] (see [WebLinks.address])
 * and its box [left], [top], [right], [bottom] in points from the page's top-left corner as shown,
 * y down, as a [SourceLine]'s box is.
 */
class LinkArea(val address: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * The links of a page [height] points tall, to tell which one each letter is in. A letter is in a
 * link when its centre is inside the link's box; else, when its centre is within [ACROSS_EM] of its
 * font size beside the box or [UP_EM] above or below it (a box drawn a little short or low). Where
 * two links hold a letter, the smaller box wins, and of two as big, the one listed later (drawn over
 * the other, so it is the one a tap reaches). A box with a side that isn't a number, or with no width
 * or height, is no link.
 *
 * The boxes are sorted into bands across the page, so a page with many links finds each letter's
 * among the few in its band, not among all of them.
 */
class LinkAreas(areas: List<LinkArea>, height: Float) {
    private val areas: List<LinkArea> = areas.filter { area ->
        area.left.isFinite() && area.top.isFinite() && area.right.isFinite() && area.bottom.isFinite() &&
            area.right > area.left && area.bottom > area.top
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
        val em = if (size.isFinite() && size > 0f) size else 0f
        val across = ACROSS_EM * em
        val up = UP_EM * em
        var inside = -1
        var near = -1
        // A box in two bands is met twice: it is the same box, and wins or loses the same way.
        for (band in band(y - up)..band(y + up)) {
            for (index in bands[band]) {
                val area = areas[index]
                if (x >= area.left && x <= area.right && y >= area.top && y <= area.bottom) {
                    if (inside < 0 || wins(index, inside)) inside = index
                } else if (inside < 0 && x >= area.left - across && x <= area.right + across && y >= area.top - up && y <= area.bottom + up) {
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
        /** A letter's centre this share of its font size beside a link's box is still in it… */
        const val ACROSS_EM = 0.1f

        /** …and this share above or below it. */
        const val UP_EM = 0.25f

        /** A band's height, in points, and the most bands a page has. */
        private const val BAND = 16f
        private const val MAX_BANDS = 1024
    }
}
