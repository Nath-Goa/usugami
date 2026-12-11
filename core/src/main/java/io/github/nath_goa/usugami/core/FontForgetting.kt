package io.github.nath_goa.usugami.core

import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * The parts of making a PDF's fonts forget letters that need no PDF library, ported from the web
 * app's redact/fonts.js: a /ToUnicode map without some codes ([withoutCodes]), and a TrueType
 * program with some glyphs blanked ([blankGlyphs]). The app's FontCleanup finds which codes the
 * pages that stay show and calls these.
 *
 * A page that stays must look, and copy out, exactly as before. So whatever isn't fully understood
 * here gives null, and the map or program is then left as it was.
 */
object FontForgetting {
    // ---- /ToUnicode ----

    /** A /ToUnicode map's [text] once cut; [changed] is false when it held none of the codes dropped. */
    class Cut(val text: String, val changed: Boolean)

    private const val HEX = "<([0-9A-Fa-f\\s]*)>"
    private val CHAR_ENTRY: Pattern = Pattern.compile("$HEX\\s*$HEX")

    // A range's list of letters is taken as a whole and read below: a repeated group would make the
    // regular expression recurse once for each of its entries.
    private val RANGE_ENTRY: Pattern = Pattern.compile("$HEX\\s*$HEX\\s*(?:$HEX|\\[([0-9A-Fa-f\\s<>]*)\\])")
    private val SECTION: Pattern = Pattern.compile("(\\d+)(\\s+)begin(bfchar|bfrange)([\\s\\S]*?)end\\3")
    private val BEGIN = Regex("begin(?:bfchar|bfrange)")
    private val USECMAP = Regex("\\busecmap\\b")
    private val STRING = Regex("<[^>]*>")
    private val SPACES: Pattern = Pattern.compile("\\s*")

    /**
     * A /ToUnicode map's [text] without the codes [dropped] says to drop, or null when the map isn't
     * fully understood. A map that loses nothing stays as it was written. Otherwise its bfchar and
     * bfrange sections are written again as one block, the entries that stay as they were written and
     * in their order; a range that loses a code in its middle becomes two. The block depends only
     * on the entries that stay (sections of one kind that follow each other become one run, at most
     * a hundred entries to a section, no emptied section leaves white space behind), so two maps
     * that differ only in the codes that went give the same bytes. Where something other than white
     * space stands between two sections, each section is written by itself instead. A range that
     * counts its letters up from one (rather than listing them) is only cut where that count stays
     * within the last byte, where every viewer agrees what it gives. A string of an odd number of
     * digits, which viewers read each their own way, leaves the map whole.
     */
    fun withoutCodes(text: String, dropped: (Int) -> Boolean): Cut? {
        if (USECMAP.containsMatchIn(text)) return null
        val sections = SECTION.matcher(text)
        // Nothing but the sections found may hold a mapping.
        var count = 0
        while (sections.find()) count++
        if (BEGIN.findAll(text).count() != count) return null
        sections.reset()
        val drop = { code: Long -> code <= Int.MAX_VALUE && dropped(code.toInt()) }
        val parts = ArrayList<Part>()
        while (sections.find()) parts += cutSection(sections, drop) ?: return null
        // A map that loses nothing stays as it was written.
        if (parts.none { it.cut }) return Cut(text, false)
        val plain = (1 until parts.size).all { i -> (parts[i - 1].end until parts[i].start).all { isSpace(text[it]) } }
        val out = StringBuilder(text.length)
        if (plain) {
            // Where an entry goes, the sections are written again as one block, from where the first began to where the
            // last ended: the entries that stay, in their order, a hundred to a section, as if the map had been written
            // so. No section left empty leaves a line of white space, and how the entries fall into sections no longer
            // says in which of them the entries that went stood.
            out.append(text, 0, parts.first().start)
            val live = parts.filter { it.entries.isNotEmpty() }
            var from = 0
            var first = true
            while (from < live.size) {
                var to = from
                val entries = ArrayList<String>()
                while (to < live.size && live[to].kind == live[from].kind) entries += live[to++].entries
                for (i in entries.indices step 100) {
                    if (!first) out.append('\n')
                    first = false
                    section(out, live[from].gap, live[from].kind, entries.subList(i, minOf(i + 100, entries.size)))
                }
                from = to
            }
            // With no entry left, the white space that followed the last section is not kept either: one run of it stands where there were two.
            var tail = parts.last().end
            if (first && out.isNotEmpty() && isSpace(out[out.length - 1])) while (tail < text.length && isSpace(text[tail])) tail++
            out.append(text, tail, text.length)
        } else {
            // Something other than white space stands between two sections: each is written by itself.
            var copied = 0
            for (part in parts) {
                out.append(text, copied, part.start)
                copied = part.end
                out.append(part.alone(text))
            }
            out.append(text, copied, text.length)
        }
        return Cut(out.toString(), true)
    }

    /** A section of [kind] (bfchar or bfrange) with [entries] and [gap] after its count, written at the end of [out]. */
    private fun section(out: StringBuilder, gap: String, kind: String, entries: List<String>) {
        out.append(entries.size).append(gap).append("begin").append(kind).append('\n')
        entries.joinTo(out, "\n")
        out.append("\nend").append(kind)
    }

    /**
     * A section of a map as it was found: where it stood in the text, its [kind] (bfchar or bfrange), its [gap]
     * after the count, the [entries] that stay, and whether it [cut] any.
     */
    private class Part(val start: Int, val end: Int, val kind: String, val gap: String, val entries: List<String>, val cut: Boolean) {
        /** The section written by itself: as it was where it lost nothing, else the entries that stay, at most a hundred to a section. */
        fun alone(text: String): String {
            if (!cut) return text.substring(start, end)
            val sections = StringBuilder()
            for (i in entries.indices step 100) {
                if (i > 0) sections.append('\n')
                section(sections, gap, kind, entries.subList(i, minOf(i + 100, entries.size)))
            }
            return sections.toString()
        }
    }

    /** The section [found] holds, without the codes [dropped]; null when it isn't understood. */
    private fun cutSection(found: Matcher, dropped: (Long) -> Boolean): Part? {
        val gap = found.group(2)
        val kind = found.group(3)
        val body = found.group(4)
        val ranges = kind == "bfrange"
        val entry = (if (ranges) RANGE_ENTRY else CHAR_ENTRY).matcher(body)
        val spaces = SPACES.matcher(body)
        fun skip(from: Int): Int {
            spaces.region(from, body.length)
            spaces.lookingAt()
            return spaces.end()
        }
        val entries = ArrayList<String>()
        var cutHere = false
        var at = skip(0)
        while (at < body.length) {
            entry.region(at, body.length)
            if (!entry.lookingAt()) return null
            at = skip(entry.end())
            // A string of an odd number of digits: pdf.js drops the last one, the format says to add
            // a 0, so viewers read the entry, and any range cut from it, each their own way.
            if (STRING.findAll(entry.group()).any { it.value.count(::isHexDigit) % 2 != 0 }) return null
            if (!ranges) {
                val code = hexValue(entry.group(1)) ?: return null
                if (dropped(code)) cutHere = true else entries += entry.group()
                continue
            }
            val low = hexValue(entry.group(1)) ?: return null
            val high = hexValue(entry.group(2)) ?: return null
            if (high < low || high - low > 0xFFFF) return null
            val digits = entry.group(1).count(::isHexDigit)
            val listed = entry.group(4)?.let { listedLetters(it) ?: return null }
            if (listed != null && listed.size < high - low + 1) return null
            if ((low..high).none(dropped)) {
                entries += entry.group()
                continue
            }
            cutHere = true
            val first = if (listed == null) entry.group(3).filter(::isHexDigit) else ""
            // The runs of codes that stay.
            var from = low
            while (from <= high) {
                if (dropped(from)) {
                    from++
                    continue
                }
                var to = from
                while (to < high && !dropped(to + 1)) to++
                if (listed != null) {
                    entries += "${hexOf(from, digits)} ${hexOf(to, digits)} [${listed.subList((from - low).toInt(), (to - low + 1).toInt()).joinToString(" ")}]"
                } else {
                    // Counted up in its last byte: no further than that byte goes.
                    if (first.length < 2) return null
                    val last = first.takeLast(2).toInt(16)
                    if (last + (high - low) > 0xFF) return null
                    val start = first.dropLast(2) + (last + from - low).toString(16).uppercase().padStart(2, '0')
                    entries += "${hexOf(from, digits)} ${hexOf(to, digits)} <$start>"
                }
                from = to + 1
            }
        }
        return Part(found.start(), found.end(), kind, gap, entries, cutHere)
    }

    /** Every word of a map that starts or ends a part of it: only those [letters] knows may be there. */
    private val SECTION_WORD = Regex("\\b(?:begin|end)[A-Za-z]+\\b")
    private val KNOWN_WORDS = setOf("begincmap", "endcmap", "begincodespacerange", "endcodespacerange", "beginbfchar", "endbfchar", "beginbfrange", "endbfrange")
    private val CODE_SPACE: Pattern = Pattern.compile("(\\d+)\\s+begincodespacerange([\\s\\S]*?)endcodespacerange")

    /**
     * What a /ToUnicode map's [text] gives each code of [digits] hex digits (2 for a font of one
     * byte a code, 4 for two): code → the letters, as hex digits in upper case, in the order the map
     * writes them. Null when the map isn't fully understood: anything but one range of codes that is
     * every code of that size, and sections of bfchar and bfrange entries (a range that counts its
     * letters up only within the last byte, as [withoutCodes] reads it, or lists one for each code);
     * another map built on (usecmap), sections of CIDs or of codes with no glyph, a string of an odd
     * number of digits, a code of another size, or a code given twice.
     */
    fun letters(text: String, digits: Int): Map<Int, String>? = try {
        lettersOf(text, digits)
    } catch (_: RuntimeException) {
        null
    }

    private fun lettersOf(text: String, digits: Int): Map<Int, String>? {
        if (digits != 2 && digits != 4) return null
        if (USECMAP.containsMatchIn(text)) return null
        if (SECTION_WORD.findAll(text).any { it.value !in KNOWN_WORDS }) return null
        // One range of codes, every code of the size.
        val spaces = CODE_SPACE.matcher(text)
        if (!spaces.find() || spaces.group(1) != "1") return null
        val bounds = STRING.findAll(spaces.group(2)).map { it.value.filter(::isHexDigit) }.toList()
        if (bounds.size != 2 || bounds[0] != "0".repeat(digits) || !bounds[1].equals("F".repeat(digits), ignoreCase = true)) return null
        if (spaces.group(2).replace(STRING, "").any { !isSpace(it) }) return null
        if (spaces.find() || Regex("begincodespacerange").findAll(text).count() != 1) return null
        val sections = SECTION.matcher(text)
        var count = 0
        val out = LinkedHashMap<Int, String>()
        fun put(code: Long, letters: String): Boolean {
            if (letters.isEmpty() || letters.length % 2 != 0 || code > Int.MAX_VALUE) return false
            return out.put(code.toInt(), letters.uppercase()) == null
        }
        while (sections.find()) {
            count++
            val ranges = sections.group(3) == "bfrange"
            val body = sections.group(4)
            val entry = (if (ranges) RANGE_ENTRY else CHAR_ENTRY).matcher(body)
            var at = 0
            while (true) {
                while (at < body.length && isSpace(body[at])) at++
                if (at == body.length) break
                entry.region(at, body.length)
                if (!entry.lookingAt()) return null
                at = entry.end()
                if (STRING.findAll(entry.group()).any { it.value.count(::isHexDigit) % 2 != 0 }) return null
                val low = entry.group(1).filter(::isHexDigit)
                if (low.length != digits) return null
                if (!ranges) {
                    if (!put(low.toLong(16), entry.group(2).filter(::isHexDigit))) return null
                    continue
                }
                val high = entry.group(2).filter(::isHexDigit)
                if (high.length != digits) return null
                val first = low.toLong(16)
                val last = high.toLong(16)
                if (last < first) return null
                val listed = entry.group(4)?.let { listedLetters(it) ?: return null }
                if (listed != null) {
                    if (listed.size.toLong() != last - first + 1) return null
                    for (k in listed.indices) if (!put(first + k, listed[k].filter(::isHexDigit))) return null
                } else {
                    // Counted up in its last byte, as withoutCodes reads it: no further than that byte goes.
                    val start = entry.group(3).filter(::isHexDigit)
                    if (start.length < 2) return null
                    val byte = start.takeLast(2).toInt(16)
                    if (byte + (last - first) > 0xFF) return null
                    for (k in 0..(last - first)) {
                        if (!put(first + k, start.dropLast(2) + (byte + k).toString(16).padStart(2, '0'))) return null
                    }
                }
            }
        }
        if (BEGIN.findAll(text).count() != count) return null
        return out
    }

    /**
     * A /ToUnicode map's [text] with [letters] (code → hex digits) in place of all its entries:
     * bfchar sections of at most a hundred, the codes rising, each written with [digits] digits,
     * standing where the first section of the map began, the rest of the map as it was. Null when
     * the map has no section, or something other than white space stands between two of its sections.
     */
    fun withLetters(text: String, digits: Int, letters: java.util.SortedMap<Int, String>): String? {
        if (letters.isEmpty()) return null
        val sections = SECTION.matcher(text)
        var first = -1
        var last = -1
        while (sections.find()) {
            if (first < 0) first = sections.start() else if (text.substring(last, sections.start()).any { !isSpace(it) }) return null
            last = sections.end()
        }
        if (first < 0) return null
        val out = StringBuilder(text.length)
        out.append(text, 0, first)
        val entries = letters.entries.toList()
        for (i in entries.indices step 100) {
            val part = entries.subList(i, minOf(i + 100, entries.size))
            if (i > 0) out.append('\n')
            out.append(part.size).append(" beginbfchar\n")
            for ((code, hex) in part) {
                val written = code.toString(16).uppercase().padStart(digits, '0')
                if (written.length != digits || hex.isEmpty() || hex.length % 2 != 0 || hex.any { !isHexDigit(it) }) return null
                out.append('<').append(written).append("> <").append(hex.uppercase()).append(">\n")
            }
            out.append("endbfchar")
        }
        out.append(text, last, text.length)
        return out.toString()
    }

    /** A range's list of letters, `<...>` each as written; null when it is anything else. */
    private fun listedLetters(list: String): List<String>? {
        val out = ArrayList<String>()
        var i = 0
        while (true) {
            while (i < list.length && isSpace(list[i])) i++
            if (i == list.length) return out
            if (list[i] != '<') return null
            val start = i++
            while (i < list.length && list[i] != '>') if (!isHexDigit(list[i++]) && !isSpace(list[i - 1])) return null
            if (i == list.length) return null
            out += list.substring(start, ++i)
        }
    }

    /** A code written in hex, spaces left out: null without digits or with more than eight. */
    private fun hexValue(hex: String): Long? {
        val digits = hex.filter(::isHexDigit)
        return if (digits.isNotEmpty() && digits.length <= 8) digits.toLong(16) else null
    }

    private fun hexOf(value: Long, digits: Int) = "<${value.toString(16).uppercase().padStart(digits, '0')}>"

    private fun isHexDigit(c: Char) = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'

    /** The spaces of the regular expressions' \s. */
    private fun isSpace(c: Char) = c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\u000C' || c == '\r'

    // ---- Glyphs ----

    /**
     * A TrueType [font] program with the glyphs [blank] says to blank made empty (no outline), or
     * null when the program isn't fully understood. [needed] are the glyphs that must stay as they
     * are: with them stay the glyphs they are put together from, and glyph 0. Glyph numbers stay.
     * The glyph data and where each glyph starts (glyf, loca) are written again, and the tables'
     * places and checksums with them. A blanked glyph's numbers in the tables that list some for
     * each glyph go too, set to 0 where they stand: its width and side bearing (hmtx, vmtx), its
     * widths at set sizes (hdmx) and the size it scales evenly from (LTSH). Glyphs past the last
     * full entry of hmtx or vmtx share that entry's width: it stays while a glyph that isn't
     * blanked takes it. Such a table that is missing, or whose size isn't what its header says, is
     * left as it is. A post table that names the glyphs is cut to the form that names none
     * (version 3) as soon as a glyph is blanked: a name says which letter the blanked glyph was.
     * With [names] (a composite font, whose codes don't go through it), the blanked glyphs'
     * characters go too: the cmap table is written without them. A glyph [hollow] says to is
     * emptied the same way (a glyph that isn't one of the glyphs that stay, or a part of one, and
     * has an outline) but keeps its width and side bearing: for a glyph a viewer sizes a space by,
     * which must not be wider or narrower for it. Everything else in the program is
     * as it was. [font] itself when nothing is blanked.
     */
    fun blankGlyphs(font: ByteArray, needed: Collection<Int>, blank: (Int) -> Boolean, names: Boolean = false, hollow: (Int) -> Boolean = { false }): ByteArray? = try {
        blanked(font, needed, blank, names, hollow)
    } catch (_: RuntimeException) {
        // Damaged beyond what the checks catch.
        null
    }

    /** A table of a font file: its four-letter [tag], and where its [length] bytes start. */
    internal class Table(val tag: String, val offset: Int, val length: Int)

    /** The tables the font file [bytes] lists, in the order it lists them; null when the list isn't sound (a table past the end, a tag twice). */
    internal fun tablesOf(bytes: ByteArray): List<Table>? {
        if (bytes.size < 12) return null
        val count = u16(bytes, 4)
        if (12 + 16 * count > bytes.size) return null
        val tables = ArrayList<Table>()
        for (i in 0 until count) {
            val at = 12 + 16 * i
            val tag = String(bytes, at, 4, Charsets.ISO_8859_1)
            val offset = u32(bytes, at + 8)
            val length = u32(bytes, at + 12)
            if (offset + length > bytes.size || tables.any { it.tag == tag }) return null
            tables += Table(tag, offset.toInt(), length.toInt())
        }
        return tables
    }

    private fun blanked(bytes: ByteArray, needed: Collection<Int>, blank: (Int) -> Boolean, names: Boolean, hollow: (Int) -> Boolean): ByteArray? {
        if (bytes.size < 12) return null
        val version = u32(bytes, 0)
        // TrueType outlines only: not a collection, not an OpenType font with CFF outlines.
        if (version != 0x00010000L && version != 0x74727565L) return null
        val tables = tablesOf(bytes) ?: return null
        fun table(tag: String) = tables.firstOrNull { it.tag == tag }
        val head = table("head")
        val maxp = table("maxp")
        val loca = table("loca")
        val glyf = table("glyf")
        if (head == null || maxp == null || loca == null || glyf == null || head.length < 54 || maxp.length < 6) return null
        val glyphs = u16(bytes, maxp.offset + 4)
        val long = s16(bytes, head.offset + 50)
        if (long != 0 && long != 1) return null
        if (loca.length < (glyphs + 1) * (if (long == 1) 4 else 2)) return null
        val starts = LongArray(glyphs + 1) { i -> if (long == 1) u32(bytes, loca.offset + 4 * i) else 2L * u16(bytes, loca.offset + 2 * i) }
        for (i in 0 until glyphs) if (starts[i + 1] < starts[i] || starts[i + 1] > glyf.length) return null

        // The glyphs a kept glyph is put together from are kept too; so is glyph 0, shown for a code without one.
        val kept = BooleanArray(glyphs)
        val pending = ArrayDeque<Int>()
        pending += 0
        pending += needed
        while (pending.isNotEmpty()) {
            val gid = pending.removeLast()
            if (gid < 0 || gid >= glyphs) return null
            if (kept[gid]) continue
            kept[gid] = true
            val from = glyf.offset + starts[gid].toInt()
            val end = glyf.offset + starts[gid + 1].toInt()
            if (end - from < 10 || s16(bytes, from) >= 0) continue
            var at = from + 10
            do {
                if (at + 4 > end) return null
                val flags = u16(bytes, at)
                pending += u16(bytes, at + 2)
                at += 4 + (if (flags and ARGS_ARE_WORDS != 0) 4 else 2) + when {
                    flags and HAS_SCALE != 0 -> 2
                    flags and HAS_XY_SCALE != 0 -> 4
                    flags and HAS_2X2 != 0 -> 8
                    else -> 0
                }
            } while (flags and MORE_COMPONENTS != 0)
            if (at > end) return null
        }

        val lengths = IntArray(glyphs)
        // The glyphs emptied that keep their metrics.
        val hollowed = BooleanArray(glyphs)
        var any = false
        var size = 0L
        for (gid in 0 until glyphs) {
            val length = (starts[gid + 1] - starts[gid]).toInt()
            val gone = length > 0 && !kept[gid] && blank(gid)
            hollowed[gid] = !gone && length > 0 && !kept[gid] && hollow(gid)
            any = any || gone || hollowed[gid]
            lengths[gid] = if (gone || hollowed[gid]) 0 else length
            // Each glyph starts at a multiple of four (the short form of loca counts in twos).
            if (!gone && !hollowed[gid]) size += (length + 3) and 3.inv()
        }
        if (!any) return bytes
        if (long == 0 && size > 2 * 0xFFFF) return null
        val newGlyf = ByteArray(size.toInt())
        val newLoca = ByteArray((glyphs + 1) * (if (long == 1) 4 else 2))
        var at = 0
        for (gid in 0..glyphs) {
            if (long == 1) put32(newLoca, 4 * gid, at.toLong()) else put16(newLoca, 2 * gid, at / 2)
            if (gid == glyphs) break
            val from = glyf.offset + starts[gid].toInt()
            bytes.copyInto(newGlyf, at, from, from + lengths[gid])
            at += (lengths[gid] + 3) and 3.inv()
        }

        val fresh = HashMap<Table, ByteArray>()
        fresh[glyf] = newGlyf
        fresh[loca] = newLoca
        val emptied = { gid: Int -> gid in 0 until glyphs && lengths[gid] == 0 && starts[gid + 1] > starts[gid] }
        // A glyph emptied but hollow keeps the width it had.
        val gone = { gid: Int -> emptied(gid) && !hollowed[gid] }
        fresh += metricsWithout(bytes, tables, glyphs, gone)
        postWithoutNames(bytes, tables)?.let { fresh[table("post")!!] = it }
        if (names) {
            table("cmap")?.let { cmap ->
                // A table in a form this doesn't read stays as it is: the glyphs are blanked all the same.
                cmapWithout(bytes.copyOfRange(cmap.offset, cmap.offset + cmap.length), emptied)?.let { fresh[cmap] = it }
            }
        }
        return withTables(bytes, tables, fresh)
    }

    /** The post table of the font file [bytes] cut to the form that names no glyph (version 3), or null when it has none or names none already. */
    internal fun postWithoutNames(bytes: ByteArray, tables: List<Table>): ByteArray? {
        val post = tables.firstOrNull { it.tag == "post" }
        if (post == null || post.length < 32 || u32(bytes, post.offset) == 0x00030000L) return null
        return bytes.copyOfRange(post.offset, post.offset + 32).also { put32(it, 0, 0x00030000L) }
    }

    /**
     * The tables of the font file [bytes] that list numbers for each of its [glyphs] glyphs (hmtx,
     * vmtx, hdmx, LTSH), each with the numbers of the glyphs [gone] set to 0 and as long as it was:
     * only the tables that change by it. A table whose size isn't what its header says isn't among them.
     */
    internal fun metricsWithout(bytes: ByteArray, tables: List<Table>, glyphs: Int, gone: (Int) -> Boolean): Map<Table, ByteArray> {
        fun table(tag: String) = tables.firstOrNull { it.tag == tag }
        fun data(t: Table) = bytes.copyOfRange(t.offset, t.offset + t.length)
        val fresh = HashMap<Table, ByteArray>()
        // hmtx and vmtx: a width and a side bearing for each of the first glyphs (as many as hhea and vhea say), a bearing alone for the rest.
        for ((headerTag, tag) in listOf("hhea" to "hmtx", "vhea" to "vmtx")) {
            val header = table(headerTag)
            val metrics = table(tag)
            if (header == null || metrics == null || header.length < 36) continue
            val full = u16(bytes, header.offset + 34)
            if (full < 1 || full > glyphs || metrics.length < 4 * full + 2 * (glyphs - full)) continue
            val out = data(metrics)
            // The glyphs past the full entries take the last one's width.
            val shared = (full until glyphs).any { !gone(it) }
            for (gid in 0 until glyphs) {
                if (!gone(gid)) continue
                if (gid >= full) {
                    put16(out, 4 * full + 2 * (gid - full), 0)
                } else {
                    if (gid < full - 1 || !shared) put16(out, 4 * gid, 0)
                    put16(out, 4 * gid + 2, 0)
                }
            }
            fresh[metrics] = out
        }
        // hdmx: records of one size each, a width for each glyph after two bytes of the record's own.
        table("hdmx")?.let { hdmx ->
            if (hdmx.length < 8 || u16(bytes, hdmx.offset) != 0) return@let
            val records = s16(bytes, hdmx.offset + 2)
            val size = u32(bytes, hdmx.offset + 4)
            if (records < 0 || size < glyphs + 2 || 8 + records * size > hdmx.length) return@let
            val out = data(hdmx)
            for (record in 0 until records) for (gid in 0 until glyphs) if (gone(gid)) out[8 + record * size.toInt() + 2 + gid] = 0
            fresh[hdmx] = out
        }
        // LTSH: one byte for each glyph.
        table("LTSH")?.let { ltsh ->
            if (ltsh.length < 4 + glyphs || u16(bytes, ltsh.offset) != 0 || u16(bytes, ltsh.offset + 2) != glyphs) return@let
            val out = data(ltsh)
            for (gid in 0 until glyphs) if (gone(gid)) out[4 + gid] = 0
            fresh[ltsh] = out
        }
        return fresh.filter { (t, out) -> !out.contentEquals(data(t)) }
    }

    /**
     * The font file [bytes] with the data [fresh] has for some of its [tables] in place of theirs.
     * When each is as long as it was, it is written where it was and the rest of the file is as it
     * was, but for the checksums. Otherwise the file is written again: its tables in the order
     * they were in, each at a multiple of four, then the checksums. [byTag]: always written again,
     * the tables listed and placed in the order of their tags, so that nothing of where the old file
     * had them is left (a writer may place them in an order that says something of their contents).
     */
    internal fun withTables(bytes: ByteArray, tables: List<Table>, fresh: Map<Table, ByteArray>, byTag: Boolean = false): ByteArray {
        val count = tables.size
        // The head table holds the whole file's checksum, written in it as it is or as given anew.
        val head = tables.firstOrNull { it.tag == "head" }?.takeIf { (fresh[it]?.size ?: it.length) >= 12 }
        fun data(t: Table) = fresh[t] ?: bytes.copyOfRange(t.offset, t.offset + t.length)
        val contents = tables.associateWith(::data)
        val placed = HashMap<Table, Int>()
        val out: ByteArray
        val inPlace = !byTag && fresh.all { (t, data) -> data.size == t.length }
        if (inPlace) {
            for (t in tables) placed[t] = t.offset
            out = bytes.copyOf()
        } else {
            var total = 12 + 16 * count
            for (t in if (byTag) tables.sortedBy { it.tag } else tables.sortedBy { it.offset }) {
                placed[t] = total
                total += (contents.getValue(t).size + 3) and 3.inv()
            }
            out = ByteArray(total)
            bytes.copyInto(out, 0, 0, 12 + 16 * count)
        }
        for (t in tables) contents.getValue(t).copyInto(out, placed.getValue(t))
        head?.let { put32(out, placed.getValue(it) + 8, 0) }
        (if (byTag) tables.sortedBy { it.tag } else tables).forEachIndexed { i, t ->
            val entry = 12 + 16 * i
            if (byTag) for (k in 0 until 4) out[entry + k] = t.tag[k].code.toByte()
            // Written where it was, a table that didn't change keeps the checksum the file gave it.
            if (inPlace && t !in fresh) return@forEachIndexed
            put32(out, entry + 4, TrueTypeSubset.checksum(out, placed.getValue(t), contents.getValue(t).size))
            put32(out, entry + 8, placed.getValue(t).toLong())
            put32(out, entry + 12, contents.getValue(t).size.toLong())
        }
        head?.let { put32(out, placed.getValue(it) + 8, (0xB1B0AFBAL - TrueTypeSubset.checksum(out, 0, out.size)) and 0xFFFFFFFFL) }
        return out
    }

    /** The characters a cmap subtable (format 0, 4, 6 or 12) at [at] leads to glyphs, without glyph 0, in its order; or null. */
    internal fun cmapPairs(table: ByteArray, at: Int, end: Int): List<IntArray>? {
        if (at < 0 || at + 4 > end) return null
        val pairs = ArrayList<IntArray>()
        when (u16(table, at)) {
            0 -> {
                if (at + 262 > end) return null
                for (code in 0 until 256) pairs += intArrayOf(code, table[at + 6 + code].toInt() and 0xFF)
            }
            6 -> {
                if (at + 10 > end) return null
                val first = u16(table, at + 6)
                val entries = u16(table, at + 8)
                if (at + 10 + 2 * entries > end) return null
                for (i in 0 until entries) pairs += intArrayOf(first + i, u16(table, at + 10 + 2 * i))
            }
            4 -> {
                if (at + 14 > end) return null
                val length = u16(table, at + 2)
                val doubled = u16(table, at + 6)
                val segments = doubled / 2
                val ends = at + 14
                val starts = ends + 2 * segments + 2
                val deltas = starts + 2 * segments
                val offsets = deltas + 2 * segments
                if (doubled % 2 != 0 || offsets + 2 * segments > at + length || at + length > end) return null
                for (i in 0 until segments) {
                    val last = u16(table, ends + 2 * i)
                    val first = u16(table, starts + 2 * i)
                    val delta = u16(table, deltas + 2 * i)
                    val offset = u16(table, offsets + 2 * i)
                    if (last < first) return null
                    var code = first
                    while (code <= last && code < 0xFFFF) {
                        val glyph = if (offset == 0) {
                            (code + delta) and 0xFFFF
                        } else {
                            val where = offsets + 2 * i + offset + 2 * (code - first)
                            if (where + 2 > at + length) return null
                            u16(table, where).let { if (it == 0) 0 else (it + delta) and 0xFFFF }
                        }
                        pairs += intArrayOf(code, glyph)
                        code++
                    }
                }
            }
            12 -> {
                if (at + 16 > end) return null
                val groups = u32(table, at + 12)
                if (at + 16 + 12 * groups > end) return null
                for (i in 0 until groups.toInt()) {
                    val first = u32(table, at + 16 + 12 * i)
                    val last = u32(table, at + 20 + 12 * i)
                    val glyph = u32(table, at + 24 + 12 * i)
                    if (last < first || pairs.size + (last - first) > 200_000) return null
                    // Neither a character nor a glyph number past what 32 bits hold.
                    if (last > Int.MAX_VALUE || glyph + (last - first) > Int.MAX_VALUE) return null
                    for (code in first..last) pairs += intArrayOf(code.toInt(), (glyph + (code - first)).toInt())
                }
            }
            else -> return null
        }
        return pairs.filter { it[1] != 0 }
    }

    /** A cmap subtable of [format] for [pairs] (sorted by code, no glyph 0), with the [language] it had; or null. */
    internal fun cmapSubtable(format: Int, language: Long, pairs: List<IntArray>): ByteArray? {
        // Runs of codes whose glyphs count up with them: first code, last code, first glyph.
        val runs = ArrayList<IntArray>()
        for ((code, glyph) in pairs) {
            val run = runs.lastOrNull()
            if (run != null && code == run[1] + 1 && glyph - code == run[2] - run[0]) run[1] = code else runs += intArrayOf(code, code, glyph)
        }
        when (format) {
            0, 6 -> {
                val first = if (format == 0) 0 else pairs.firstOrNull()?.get(0) ?: 0
                val entries = if (format == 0) 256 else pairs.lastOrNull()?.let { it[0] - first + 1 } ?: 0
                val size = if (format == 0) 262 else 10 + 2 * entries
                if (size > 0xFFFF || language > 0xFFFF) return null
                val out = ByteArray(size)
                put16(out, 0, format)
                put16(out, 2, size)
                put16(out, 4, language.toInt())
                if (format == 6) {
                    put16(out, 6, first)
                    put16(out, 8, entries)
                }
                for ((code, glyph) in pairs) {
                    if (code - first >= entries || (format == 0 && glyph > 255) || glyph > 0xFFFF) return null
                    if (format == 0) out[6 + code] = glyph.toByte() else put16(out, 10 + 2 * (code - first), glyph)
                }
                return out
            }
            4 -> {
                if (language > 0xFFFF || pairs.any { (code, glyph) -> code >= 0xFFFF || glyph > 0xFFFF }) return null
                val segments = runs + listOf(intArrayOf(0xFFFF, 0xFFFF, 0))
                val count = segments.size
                val length = 16 + 8 * count
                if (length > 0xFFFF) return null
                val out = ByteArray(length)
                var power = 1
                var log = 0
                while (power * 2 <= count) {
                    power *= 2
                    log++
                }
                put16(out, 0, 4)
                put16(out, 2, length)
                put16(out, 4, language.toInt())
                put16(out, 6, 2 * count)
                put16(out, 8, 2 * power)
                put16(out, 10, log)
                put16(out, 12, 2 * count - 2 * power)
                segments.forEachIndexed { i, (first, last, glyph) ->
                    put16(out, 14 + 2 * i, last)
                    put16(out, 16 + 2 * count + 2 * i, first)
                    // The last segment maps its one code to glyph 0, as the format asks.
                    put16(out, 16 + 4 * count + 2 * i, (glyph - first) and 0xFFFF)
                }
                return out
            }
            else -> {
                val out = ByteArray(16 + 12 * runs.size)
                put16(out, 0, 12)
                put32(out, 4, out.size.toLong())
                put32(out, 8, language)
                put32(out, 12, runs.size.toLong())
                runs.forEachIndexed { i, (first, last, glyph) ->
                    put32(out, 16 + 12 * i, first.toLong())
                    put32(out, 20 + 12 * i, last.toLong())
                    put32(out, 24 + 12 * i, glyph.toLong())
                }
                return out
            }
        }
    }

    /**
     * A TrueType program's cmap [table] without the characters that lead to the glyphs [blank] says
     * are blanked, or null when the table isn't fully understood. That table lists the characters
     * of the font's glyphs, the blanked ones too; a composite font's codes don't go through it, so
     * nothing a page shows depends on it. Each subtable is written again in its own format, and read
     * back to see that the characters left lead where they did.
     */
    internal fun cmapWithout(table: ByteArray, blank: (Int) -> Boolean): ByteArray? {
        if (table.size < 4 || u16(table, 0) != 0) return null
        val count = u16(table, 2)
        if (4 + 8 * count > table.size) return null
        val written = LinkedHashMap<Long, ByteArray>()
        val records = ArrayList<LongArray>()
        var any = false
        for (i in 0 until count) {
            val offset = u32(table, 8 + 8 * i)
            if (offset !in written) {
                if (offset > table.size) return null
                val at = offset.toInt()
                val pairs = cmapPairs(table, at, table.size) ?: return null
                val format = u16(table, at)
                val language = if (format == 12) u32(table, at + 8) else u16(table, at + 4).toLong()
                val left = pairs.filter { !blank(it[1]) }.sortedBy { it[0] }
                any = any || left.size != pairs.size
                val bytes = cmapSubtable(format, language, left) ?: return null
                // Read back: the characters left, each to the glyph it led to.
                val again = cmapPairs(bytes, 0, bytes.size) ?: return null
                if (again.size != left.size || again.indices.any { again[it][0] != left[it][0] || again[it][1] != left[it][1] }) return null
                written[offset] = bytes
            }
            records += longArrayOf(u16(table, 4 + 8 * i).toLong(), u16(table, 6 + 8 * i).toLong(), offset)
        }
        if (!any) return table
        val places = HashMap<Long, Int>()
        var size = 4 + 8 * count
        for ((offset, bytes) in written) {
            places[offset] = size
            size += (bytes.size + 1) and 1.inv()
        }
        val out = ByteArray(size)
        put16(out, 2, count)
        records.forEachIndexed { i, (platform, encoding, offset) ->
            put16(out, 4 + 8 * i, platform.toInt())
            put16(out, 6 + 8 * i, encoding.toInt())
            put32(out, 8 + 8 * i, places.getValue(offset).toLong())
        }
        for ((offset, bytes) in written) bytes.copyInto(out, places.getValue(offset))
        return out
    }

    /**
     * The glyph each code 0 to 255 leads to in a TrueType [program] whose only cmap subtable is the
     * (1, 0) one, in format 0 or 6; null for any other program. A one-byte TrueType font that says
     * it has its own, symbolic encoding and names none has its codes looked up in that table, and
     * with no other table there is no other way (LibreOffice and ReportLab make them so).
     */
    fun symbolicGlyphs(program: ByteArray): IntArray? = try {
        symbolic(program)
    } catch (_: RuntimeException) {
        null
    }

    private fun symbolic(program: ByteArray): IntArray? {
        if (program.size < 12) return null
        val count = u16(program, 4)
        var offset = -1L
        var length = 0L
        var i = 0
        while (i < count && 12 + 16 * i + 16 <= program.size) {
            val at = 12 + 16 * i
            if (String(program, at, 4, Charsets.ISO_8859_1) == "cmap") {
                offset = u32(program, at + 8)
                length = u32(program, at + 12)
            }
            i++
        }
        if (offset < 0 || length < 12 || offset + length > program.size) return null
        val cmap = offset.toInt()
        val end = cmap + length.toInt()
        if (u16(program, cmap + 2) != 1) return null
        if (u16(program, cmap + 4) != 1 || u16(program, cmap + 6) != 0) return null
        val sub = u32(program, cmap + 8)
        if (cmap + sub + 6 > end) return null
        val at = cmap + sub.toInt()
        val gids = IntArray(256)
        when (u16(program, at)) {
            0 -> {
                if (at + 6 + 256 > end) return null
                for (code in 0 until 256) gids[code] = program[at + 6 + code].toInt() and 0xFF
            }
            6 -> {
                if (at + 10 > end) return null
                val first = u16(program, at + 6)
                val entries = u16(program, at + 8)
                if (at + 10 + 2 * entries > end) return null
                for (k in 0 until entries) if (first + k < 256) gids[first + k] = u16(program, at + 10 + 2 * k)
            }
            else -> return null
        }
        return gids
    }

    private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
    private fun s16(b: ByteArray, at: Int) = u16(b, at).toShort().toInt()
    private fun u32(b: ByteArray, at: Int): Long = (u16(b, at).toLong() shl 16) or u16(b, at + 2).toLong()

    private fun put16(b: ByteArray, at: Int, value: Int) {
        b[at] = (value shr 8).toByte()
        b[at + 1] = value.toByte()
    }

    private fun put32(b: ByteArray, at: Int, value: Long) {
        put16(b, at, (value shr 16).toInt() and 0xFFFF)
        put16(b, at + 2, value.toInt() and 0xFFFF)
    }

    private const val ARGS_ARE_WORDS = 0x0001
    private const val HAS_SCALE = 0x0008
    private const val MORE_COMPONENTS = 0x0020
    private const val HAS_XY_SCALE = 0x0040
    private const val HAS_2X2 = 0x0080
}
