package io.github.nath_goa.usugami.core

import java.io.ByteArrayOutputStream

/**
 * Making a font program in the Compact Font Format (CFF) forget glyphs: what [FontForgetting] does
 * for TrueType programs, for the programs a PDF keeps under /FontFile3. Such a program is the bare
 * CFF data (the PDF subtypes Type1C and CIDFontType0C) or an OpenType font file whose 'CFF ' table
 * holds it (the subtype OpenType). The app's FontCleanup finds which glyphs the pages that stay
 * show and calls [blankGlyphs].
 *
 * CFF data is full of places counted from its start, so nothing in it moves: a blanked glyph's
 * outline is written over where it stands, and so is what says which glyph it was. A page that
 * stays must look exactly as before, so whatever isn't fully understood here gives null, and the
 * program is then left as it was. Only version 1 of the format, with one font in it, is read.
 */
object CffForgetting {
    /**
     * What a CFF program says of its glyphs, each by its glyph number (its place in the program).
     * A program is either keyed by CID ([cidKeyed]: a glyph is found by the CID in [ids], and has
     * no name and the program no encoding) or by name (a glyph is found by its name in [names],
     * [ids] is the number of that name's string, and [codes] is the program's own encoding: for
     * each of the 256 codes the glyph it leads to, 0 for none). [openType] says the program came
     * in an OpenType font file. Two glyphs may share a name or a CID, and viewers then differ in
     * which one they take: [glyphsNamed] and [glyphsWithCid] give every glyph a viewer may take,
     * and all of them are best kept.
     */
    class Info(val cidKeyed: Boolean, val ids: IntArray, val names: List<String?>, val codes: IntArray?, val openType: Boolean) {
        /** Every glyph named [name], in a program keyed by name. */
        fun glyphsNamed(name: String): List<Int> = names.indices.filter { names[it] == name }

        /**
         * Every glyph a viewer may draw for the CID [cid] of a composite font. In a program keyed
         * by CID those are the glyphs with that CID. In an OpenType font file there is also the
         * glyph numbered [cid]: Pdfium and Poppler take the CID for the glyph number there, whatever
         * the program says. A program keyed by name has no CIDs: its glyph numbers stand for them.
         */
        fun glyphsWithCid(cid: Int): List<Int> {
            val glyphs = if (cidKeyed) ids.indices.filterTo(ArrayList()) { ids[it] == cid } else ArrayList()
            if ((openType || !cidKeyed) && cid in ids.indices && cid !in glyphs) glyphs += cid
            return glyphs
        }
    }

    /**
     * A [program] with glyphs blanked. Besides the outlines, three things in it could still tell
     * of a blanked glyph, and each flag says whether that one is gone:
     *
     * [idsHidden]: no blanked glyph has the name or the CID it had any more. False when the list of
     * them (the charset) was in a form that could neither be written again where it stood nor be
     * added at the end. A predefined list isn't the font's own and stays as it is: that counts as
     * hidden, for such a list says of a font only how many glyphs it has.
     *
     * [codesHidden]: the codes of the program's own encoding that led to blanked glyphs don't any
     * more (the blanked glyphs share one code, picked without looking at theirs). False when the
     * encoding lists its codes as runs and a run holds glyphs that stay beside blanked ones.
     *
     * [subrsHidden]: the shared pieces of outlines (subroutines) that only blanked glyphs called
     * are emptied too. False when a glyph that stays, though not asked for, couldn't be read with
     * certainty: then all of them are left as they were.
     */
    class Result(val program: ByteArray, val idsHidden: Boolean, val codesHidden: Boolean, val subrsHidden: Boolean)

    /** What the CFF [program] (bare, or in an OpenType font file) says of its glyphs, or null when it isn't fully understood. */
    fun read(program: ByteArray): Info? = try {
        val cff = dataOf(program)
        parse(if (cff == null) program else program.copyOfRange(cff.offset, cff.offset + cff.length))?.let { font ->
            val names = if (font.cid) List<String?>(font.ids.size) { null } else font.ids.map { font.string(it) ?: return null }
            Info(font.cid, font.ids.copyOf(), names, font.encoding?.codes?.copyOf(), cff != null)
        }
    } catch (_: RuntimeException) {
        // Damaged beyond what the checks catch.
        null
    }

    /**
     * The CFF [program] (bare, or in an OpenType font file) with the glyphs [blank] says to blank
     * made empty, or null when the program isn't fully understood. [needed] are the glyph numbers
     * that must stay as they are: with them stay glyph 0 and the glyphs they are put together from
     * (an accented letter may be drawn as two other glyphs, named by their codes in
     * StandardEncoding). A needed glyph whose outline can't be read with certainty gives null.
     *
     * The program stays as long as it was, with everything where it was, wherever that can be:
     *
     * A blanked glyph's outline (its charstring) becomes `endchar` over its whole length: an empty
     * glyph of the font's default width. Glyph numbers stay.
     *
     * Its name or CID goes. In a program keyed by CID, where the CIDs count up with the glyph
     * numbers, each blanked glyph gets the CID after the glyph before it: no CID is there twice,
     * they still count up, and nothing but the glyph's place among those that stay tells of the
     * CID it had. In a program keyed by name, a name of the font's own that only blanked glyphs
     * had is written over with hyphens, and a blanked glyph with any other name is named by the
     * standard string "001.000" (a version number: no encoding asks for it, and unlike a second
     * .notdef it can't be taken for the glyph shown where one is missing). The list is written
     * again in the bytes it had; when it doesn't fit there (a list of runs that blanked glyphs
     * break up), it is added at the end of the data and the font's first dictionary is pointed at
     * it, if that dictionary can be written again in exactly the bytes it had. A predefined list
     * (ISOAdobe, Expert, ExpertSubset) is the same for every font and stays: there a glyph's number
     * alone says which it is.
     *
     * The codes of the font's own encoding that led to it go, where the encoding's form lets that
     * be written in place: every blanked glyph is given the same code, the highest one no glyph
     * that stays has.
     *
     * The subroutines no glyph that stays calls become `return` over their whole length.
     *
     * In an OpenType font file, the blanked glyphs' numbers in the other tables go as in
     * [FontForgetting.blankGlyphs]: widths (hmtx, vmtx, hdmx, LTSH), characters (cmap) and names
     * (post). A cmap that isn't read there, or that can't be written again in its form, stays as
     * it is. The file is as long as it was, with every table where it was, unless the charset is
     * added at the end or one of those last two tables changes its size: then the tables are
     * written again one after the other, and a file whose tables don't lie that way (a gap or
     * bytes after the last one, tables over each other) gives null.
     *
     * A glyph that stays keeps its outline, its subroutines, its name or CID, its codes and its
     * width, byte for byte. The [Result]'s program is [program] itself when nothing changes.
     */
    fun blankGlyphs(program: ByteArray, needed: Collection<Int>, blank: (Int) -> Boolean): Result? = try {
        blanked(program, needed, blank)
    } catch (_: RuntimeException) {
        // Damaged beyond what the checks catch.
        null
    }

    // ---- Reading ----

    /** An INDEX: a list of pieces of data. [starts] has where each begins, and after the last one where it ends. */
    internal class Index(val at: Int, val starts: IntArray) {
        val count get() = starts.size - 1
        val end get() = starts[count]
    }

    internal fun index(b: ByteArray, at: Int): Index? {
        if (at < 0 || at + 2 > b.size) return null
        val count = u16(b, at)
        if (count == 0) return Index(at, intArrayOf(at + 2))
        if (at + 3 > b.size) return null
        val width = b[at + 2].toInt() and 0xFF
        if (width !in 1..4) return null
        // The places are counted from the byte before the data, the first being 1.
        val base = at + 3L + (count + 1L) * width - 1
        if (base + 1 > b.size) return null
        val starts = IntArray(count + 1)
        var last = 1L
        for (i in 0..count) {
            var offset = 0L
            for (k in 0 until width) offset = (offset shl 8) or (b[at + 3 + i * width + k].toLong() and 0xFF)
            if ((i == 0 && offset != 1L) || offset < last || base + offset > b.size) return null
            last = offset
            starts[i] = (base + offset).toInt()
        }
        return Index(at, starts)
    }

    /** A number of a dictionary, in the bytes from [at] to [end]; [whole] when it is written as a whole number. */
    internal class Number(val at: Int, val end: Int, val value: Double, val whole: Boolean)

    /** An entry of a dictionary: its [numbers], then its operator [op] (a two-byte operator 12 x is [ESCAPE] + x). */
    internal class Entry(val op: Int, val at: Int, val end: Int, val numbers: List<Number>) {
        /** Its number [i] when that is a whole number, else null. */
        fun whole(i: Int = 0): Int? = numbers.getOrNull(i)?.takeIf { it.whole }?.value?.toInt()
    }

    /** The entries of the dictionary in the bytes [from] to [to], or null when it isn't sound or has an operator twice. */
    internal fun dict(b: ByteArray, from: Int, to: Int): List<Entry>? {
        if (from < 0 || to > b.size || from > to) return null
        val entries = ArrayList<Entry>()
        var numbers = ArrayList<Number>()
        var start = from
        var at = from
        while (at < to) {
            val b0 = b[at].toInt() and 0xFF
            when {
                b0 <= 21 -> {
                    val end = if (b0 == 12) at + 2 else at + 1
                    if (end > to) return null
                    val op = if (b0 == 12) ESCAPE + (b[at + 1].toInt() and 0xFF) else b0
                    if (entries.any { it.op == op }) return null
                    entries += Entry(op, start, end, numbers)
                    numbers = ArrayList()
                    start = end
                    at = end
                }
                b0 == 30 -> {
                    // A real number, a digit or a sign to each half byte, until the half byte 15.
                    val text = StringBuilder()
                    var p = at + 1
                    var done = false
                    while (!done) {
                        if (p >= to) return null
                        val both = b[p++].toInt() and 0xFF
                        for (half in intArrayOf(both shr 4, both and 15)) {
                            if (done) break
                            when (half) {
                                in 0..9 -> text.append('0' + half)
                                10 -> text.append('.')
                                11 -> text.append('E')
                                12 -> text.append("E-")
                                14 -> text.append('-')
                                15 -> done = true
                                else -> return null
                            }
                        }
                    }
                    numbers += Number(at, p, text.toString().toDoubleOrNull() ?: return null, false)
                    at = p
                }
                b0 == 28 || b0 == 29 || b0 in 32..254 -> {
                    val end = at + when {
                        b0 == 28 -> 3
                        b0 == 29 -> 5
                        b0 <= 246 -> 1
                        else -> 2
                    }
                    if (end > to) return null
                    val value = when {
                        b0 == 28 -> u16(b, at + 1).toShort().toInt()
                        b0 == 29 -> (u16(b, at + 1) shl 16) or u16(b, at + 3)
                        b0 <= 246 -> b0 - 139
                        b0 <= 250 -> (b0 - 247) * 256 + (b[at + 1].toInt() and 0xFF) + 108
                        else -> -(b0 - 251) * 256 - (b[at + 1].toInt() and 0xFF) - 108
                    }
                    numbers += Number(at, end, value.toDouble(), true)
                    at = end
                }
                else -> return null
            }
            if (numbers.size > 48) return null
        }
        return if (numbers.isEmpty()) entries else null
    }

    /** The subroutines of an INDEX: which of them a glyph read so far calls, and what is added to the number they are called by. */
    internal class Routines(val index: Index) {
        val used = BooleanArray(index.count)
        val bias = if (index.count < 1240) 107 else if (index.count < 33900) 1131 else 32768
    }

    /**
     * The font's own encoding, of a font keyed by name: the glyph each code leads to in [codes],
     * and for one of the font's own (not one of the two predefined) where it is written:
     * from [at] to [end], [count] codes ([format] 0) or runs of codes (1), and its added entries
     * from [more] on (their count first), -1 when it has none.
     */
    internal class Encoding(val at: Int, val end: Int, val format: Int, val count: Int, val more: Int, val codes: IntArray)

    /**
     * A CFF font, read: its data [b], the INDEX with its first dictionary ([top]) and that
     * dictionary's entries ([entries]), its strings, glyphs and subroutines, and for each glyph
     * its name's string or its CID ([ids], written from [charsetAt] to [charsetEnd] in
     * [charsetFormat] unless [charsetAt] is one of the predefined 0 to 2).
     */
    internal class Font(
        val b: ByteArray, val top: Index, val entries: List<Entry>, val strings: Index, val global: Routines, val glyphs: Index,
        val cid: Boolean, val charsetAt: Int, val charsetEnd: Int, val charsetFormat: Int, val ids: IntArray, val encoding: Encoding?,
        /** The subroutines of each font dictionary's own (one dictionary in a font keyed by name), and for each glyph its dictionary. */
        val locals: List<Routines?>, val dictOf: IntArray?,
        /** The strings the dictionaries name (a notice, the font's name and such): they stay. */
        val named: Set<Int>,
    ) {
        /** The string numbered [sid], or null when the font hasn't one. */
        fun string(sid: Int): String? = when {
            sid < 0 -> null
            sid < STANDARD -> PostScriptNames.strings[sid]
            sid - STANDARD < strings.count -> String(b, strings.starts[sid - STANDARD], strings.starts[sid - STANDARD + 1] - strings.starts[sid - STANDARD], Charsets.ISO_8859_1)
            else -> null
        }

        fun localOf(gid: Int): Routines? = locals[dictOf?.get(gid) ?: 0]
    }

    /** The entry of the OpenType font file [program] for its 'CFF ' table; null for anything else (then the bytes are taken as bare CFF data). */
    private fun dataOf(program: ByteArray): FontForgetting.Table? {
        if (program.size < 12 || String(program, 0, 4, Charsets.ISO_8859_1) != "OTTO") return null
        return FontForgetting.tablesOf(program)?.firstOrNull { it.tag == "CFF " }
    }

    internal fun parse(b: ByteArray): Font? {
        // The header: version 1 (CFF2, the version of variable fonts, is another format), then its own size.
        if (b.size < 4 || b[0].toInt() != 1) return null
        val header = b[2].toInt() and 0xFF
        if (header < 4) return null
        val names = index(b, header) ?: return null
        // One font, and not one marked as deleted.
        if (names.count != 1 || names.end == names.starts[0] || b[names.starts[0]].toInt() == 0) return null
        val top = index(b, names.end) ?: return null
        if (top.count != 1) return null
        val strings = index(b, top.end) ?: return null
        val global = index(b, strings.end) ?: return null
        val entries = dict(b, top.starts[0], top.starts[1]) ?: return null
        fun entry(op: Int) = entries.firstOrNull { it.op == op }
        // Type 2 charstrings only, and no font that is another one changed.
        entry(CHARSTRING_TYPE)?.let { if (it.numbers.size != 1 || it.whole() != 2) return null }
        if (entry(SYNTHETIC_BASE) != null) return null
        val glyphs = index(b, entry(CHARSTRINGS)?.takeIf { it.numbers.size == 1 }?.whole() ?: return null) ?: return null
        val count = glyphs.count
        if (count < 1) return null

        // Every part read is noted with where it starts and ends: none may lie over another.
        val parts = HashSet<Pair<Int, Int>>()
        parts += 0 to header
        for (index in listOf(names, top, strings, global, glyphs)) parts += index.at to index.end
        val named = HashSet<Int>()
        fun name(dictionary: List<Entry>) {
            for (e in dictionary) {
                val sids = if (e.op in NAMING) 1 else if (e.op == ROS) 2 else 0
                for (i in 0 until sids) e.whole(i)?.let { named += it }
            }
        }
        name(entries)

        /** The subroutines the private dictionary an entry of [dictionary] places has: null without any. False when something isn't sound. */
        val locals = ArrayList<Routines?>()
        val seen = HashMap<Int, Routines>()
        fun private(dictionary: List<Entry>): Boolean {
            val place = dictionary.firstOrNull { it.op == PRIVATE }
            if (place == null) {
                locals += null
                return true
            }
            val size = place.whole(0) ?: return false
            val at = place.whole(1) ?: return false
            if (place.numbers.size != 2 || size < 0 || at < 0 || at.toLong() + size > b.size) return false
            val own = dict(b, at, at + size) ?: return false
            if (size > 0) parts += at to at + size
            val subrs = own.firstOrNull { it.op == SUBRS }
            if (subrs == null) {
                locals += null
                return true
            }
            val start = at.toLong() + (subrs.takeIf { it.numbers.size == 1 }?.whole() ?: return false)
            if (start < 0 || start > b.size) return false
            // Dictionaries may share their subroutines.
            locals += seen.getOrPut(start.toInt()) { Routines(index(b, start.toInt())?.also { parts += it.at to it.end } ?: return false) }
            return true
        }

        val cid = entry(ROS) != null
        var dictOf: IntArray? = null
        if (cid) {
            val array = index(b, entry(FD_ARRAY)?.takeIf { it.numbers.size == 1 }?.whole() ?: return null) ?: return null
            if (array.count !in 1..256) return null
            parts += array.at to array.end
            for (i in 0 until array.count) {
                val own = dict(b, array.starts[i], array.starts[i + 1]) ?: return null
                name(own)
                if (!private(own)) return null
            }
            // Which dictionary each glyph goes by: one byte for each, or runs of glyphs.
            val at = entry(FD_SELECT)?.takeIf { it.numbers.size == 1 }?.whole() ?: return null
            if (at < 0 || at >= b.size) return null
            val select = IntArray(count)
            val end: Int
            when (b[at].toInt()) {
                0 -> {
                    end = at + 1 + count
                    if (end > b.size) return null
                    for (gid in 0 until count) select[gid] = b[at + 1 + gid].toInt() and 0xFF
                }
                3 -> {
                    if (at + 5 > b.size) return null
                    val runs = u16(b, at + 1)
                    end = at + 5 + 3 * runs
                    if (runs < 1 || end > b.size || u16(b, at + 3) != 0 || u16(b, end - 2) != count) return null
                    for (run in 0 until runs) {
                        val first = u16(b, at + 3 + 3 * run)
                        val next = u16(b, at + 6 + 3 * run)
                        if (next <= first || next > count) return null
                        for (gid in first until next) select[gid] = b[at + 5 + 3 * run].toInt() and 0xFF
                    }
                }
                else -> return null
            }
            if (select.any { it >= array.count }) return null
            parts += at to end
            dictOf = select
        } else {
            if (entry(FD_ARRAY) != null || entry(FD_SELECT) != null) return null
            if (!private(entries)) return null
        }

        // The charset: for each glyph but the first the string of its name, or its CID.
        val charsetAt = entry(CHARSET).let { if (it == null) 0 else it.takeIf { e -> e.numbers.size == 1 }?.whole() ?: return null }
        val ids = IntArray(count)
        var charsetEnd = charsetAt
        var charsetFormat = -1
        if (charsetAt in 0..2) {
            // A predefined list of names: no font keyed by CID has one.
            if (cid) return null
            val list = if (charsetAt == 0) PostScriptNames.isoAdobe else if (charsetAt == 1) PostScriptNames.expert else PostScriptNames.expertSubset
            if (count > list.size) return null
            list.copyInto(ids, 0, 0, count)
        } else {
            if (charsetAt < 0 || charsetAt >= b.size) return null
            charsetFormat = b[charsetAt].toInt() and 0xFF
            var at = charsetAt + 1
            when (charsetFormat) {
                0 -> {
                    if (at + 2 * (count - 1) > b.size) return null
                    for (gid in 1 until count) ids[gid] = u16(b, at + 2 * (gid - 1))
                    at += 2 * (count - 1)
                }
                1, 2 -> {
                    // Runs: a first number and how many more count up from it.
                    val width = if (charsetFormat == 1) 3 else 4
                    var gid = 1
                    while (gid < count) {
                        if (at + width > b.size) return null
                        val first = u16(b, at)
                        val more = if (charsetFormat == 1) b[at + 2].toInt() and 0xFF else u16(b, at + 2)
                        at += width
                        // A last run may say more glyphs than are left, but no run may count past what two bytes hold.
                        if (first + more > 0xFFFF && first + (count - 1 - gid) > 0xFFFF) return null
                        for (k in 0..more) {
                            if (gid == count) break
                            ids[gid++] = first + k
                        }
                    }
                }
                else -> return null
            }
            charsetEnd = at
            parts += charsetAt to charsetEnd
        }
        if (!cid && ids.any { it >= STANDARD + strings.count }) return null

        // The encoding of a font keyed by name: a code for each glyph in turn, or runs of codes, then perhaps more codes for glyphs by their names.
        var encoding: Encoding? = null
        if (!cid) {
            val at = entry(ENCODING).let { if (it == null) 0 else it.takeIf { e -> e.numbers.size == 1 }?.whole() ?: return null }
            val codes = IntArray(256)
            fun named(sid: Int): Int = (1 until count).firstOrNull { ids[it] == sid } ?: 0
            if (at in 0..1) {
                val table = if (at == 0) PostScriptNames.standardEncoding else PostScriptNames.expertEncoding
                for (code in 0 until 256) if (table[code] != 0) codes[code] = named(table[code])
                encoding = Encoding(at, at, -1, 0, -1, codes)
            } else {
                if (at < 0 || at + 2 > b.size) return null
                val format = b[at].toInt() and 0x7F
                val entriesHere = b[at + 1].toInt() and 0xFF
                var p = at + 2
                when (format) {
                    0 -> {
                        if (p + entriesHere > b.size) return null
                        for (i in 0 until entriesHere) if (i + 1 < count) codes[b[p + i].toInt() and 0xFF] = i + 1
                        p += entriesHere
                    }
                    1 -> {
                        if (p + 2 * entriesHere > b.size) return null
                        var gid = 1
                        for (run in 0 until entriesHere) {
                            val first = b[p + 2 * run].toInt() and 0xFF
                            val more = b[p + 2 * run + 1].toInt() and 0xFF
                            if (first + more > 255) return null
                            for (k in 0..more) {
                                if (gid < count) codes[first + k] = gid
                                gid++
                            }
                        }
                        p += 2 * entriesHere
                    }
                    else -> return null
                }
                var more = -1
                if (b[at].toInt() and 0x80 != 0) {
                    more = p
                    if (p + 1 > b.size) return null
                    val added = b[p].toInt() and 0xFF
                    if (p + 1 + 3 * added > b.size) return null
                    for (i in 0 until added) named(u16(b, p + 2 + 3 * i)).let { if (it != 0) codes[b[p + 1 + 3 * i].toInt() and 0xFF] = it }
                    p += 1 + 3 * added
                }
                parts += at to p
                encoding = Encoding(at, p, format, entriesHere, more, codes)
            }
        }

        // No part over another; two entries may point at the very same part.
        var end = 0
        for ((from, to) in parts.sortedWith(compareBy({ it.first }, { it.second }))) {
            if (from < end) return null
            end = to
        }
        return Font(b, top, entries, strings, Routines(global), glyphs, cid, charsetAt, charsetEnd, charsetFormat, ids, encoding, locals, dictOf, named)
    }

    /**
     * Reads a glyph's Type 2 charstring the way a viewer runs it, only to learn two things: which
     * subroutines it calls, and whether it ends as an accented letter put together from two other
     * glyphs (`endchar` with four numbers left: where the accent goes, then the codes of the letter
     * and of the accent in StandardEncoding). For that it has to keep the numbers pushed (a
     * subroutine is called by the number on top), and to count the hints declared (the bytes after
     * hintmask and cntrmask are one bit for each). Anything it doesn't know for sure (an operator
     * of no meaning, a number that isn't there, a call too deep) makes the glyph not understood.
     */
    internal class Reader(private val font: Font, private val limit: Long = STEPS) {
        private val b = font.b
        private val stack = DoubleArray(STACK)
        private val store = DoubleArray(32)
        private var size = 0
        private var hints = 0
        private var ended = false
        private var local: Routines? = null
        /** How many bytes of outlines and subroutines have been run, for a font's budget. */
        var steps = 0L
            private set

        /** The StandardEncoding codes of the two glyphs the glyph last read is put together from, -1 when it is a glyph of its own. */
        var letter = -1
        var accent = -1

        /** Reads glyph [gid], marking the subroutines it calls as used; false when it isn't understood for sure. */
        fun read(gid: Int): Boolean {
            size = 0
            hints = 0
            ended = false
            letter = -1
            accent = -1
            store.fill(Double.NaN)
            local = font.localOf(gid)
            return run(font.glyphs.starts[gid], font.glyphs.starts[gid + 1], 0)
        }

        private fun run(from: Int, to: Int, depth: Int): Boolean {
            var at = from
            while (at < to) {
                // A font made to take forever: given up on.
                if (++steps > limit) return false
                val b0 = b[at].toInt() and 0xFF
                if (b0 >= 32 || b0 == 28) {
                    val length = if (b0 == 28) 3 else if (b0 <= 246) 1 else if (b0 <= 254) 2 else 5
                    if (at + length > to || size == stack.size) return false
                    stack[size++] = when {
                        b0 == 28 -> u16(b, at + 1).toShort().toDouble()
                        b0 <= 246 -> (b0 - 139).toDouble()
                        b0 <= 250 -> ((b0 - 247) * 256 + (b[at + 1].toInt() and 0xFF) + 108).toDouble()
                        b0 <= 254 -> (-(b0 - 251) * 256 - (b[at + 1].toInt() and 0xFF) - 108).toDouble()
                        // Sixteen bits before the point, sixteen after.
                        else -> ((u16(b, at + 1) shl 16) or u16(b, at + 3)) / 65536.0
                    }
                    at += length
                    continue
                }
                at++
                when (b0) {
                    // Hints: two numbers each (a first odd one is the glyph's width).
                    HSTEM, VSTEM, HSTEMHM, VSTEMHM -> {
                        hints += size / 2
                        size = 0
                    }
                    // The numbers before a first mask are hints too; then a bit for each hint.
                    HINTMASK, CNTRMASK -> {
                        hints += size / 2
                        size = 0
                        at += (hints + 7) / 8
                        if (at > to) return false
                    }
                    // Moves, lines and curves take all the numbers there are.
                    VMOVETO, RLINETO, HLINETO, VLINETO, RRCURVETO, RMOVETO, HMOVETO, RCURVELINE, RLINECURVE, VVCURVETO, HHCURVETO, VHCURVETO, HVCURVETO -> size = 0
                    CALLSUBR, CALLGSUBR -> {
                        val routines = (if (b0 == CALLSUBR) local else font.global) ?: return false
                        if (size < 1) return false
                        val number = stack[--size]
                        // Not a whole number (or one not known): no telling which is called.
                        if (number != Math.rint(number) || Math.abs(number) > 0xFFFF) return false
                        val i = number.toInt() + routines.bias
                        if (i < 0 || i >= routines.index.count || depth >= DEPTH) return false
                        routines.used[i] = true
                        if (!run(routines.index.starts[i], routines.index.starts[i + 1], depth + 1)) return false
                        if (ended) return true
                    }
                    RETURN -> return depth > 0
                    ENDCHAR -> {
                        // Nothing left, or the width alone: a glyph of its own. Four numbers at the end: the two glyphs it is made of.
                        if (size >= 4) {
                            val first = stack[size - 2]
                            val second = stack[size - 1]
                            if (first != Math.rint(first) || second != Math.rint(second) || first < 0 || first > 255 || second < 0 || second > 255) return false
                            letter = first.toInt()
                            accent = second.toInt()
                        } else if (size >= 2) {
                            return false
                        }
                        ended = true
                        return true
                    }
                    12 -> {
                        if (at >= to) return false
                        if (!escaped(b[at++].toInt() and 0xFF)) return false
                    }
                    else -> return false
                }
            }
            // A charstring may stop without endchar, a subroutine without return.
            return true
        }

        /** The two-byte operators: curves that take all the numbers, and sums on the numbers; false for one not understood. */
        private fun escaped(op: Int): Boolean {
            fun needs(count: Int) = size >= count
            when (op) {
                HFLEX, FLEX, HFLEX1, FLEX1 -> size = 0
                // An old operator that takes nothing and does nothing; between two paths, where no number waits.
                DOTSECTION -> if (size != 0) return false
                AND, OR, ADD, SUB, DIV, MUL, EQ -> {
                    if (!needs(2)) return false
                    val y = stack[--size]
                    val x = stack[--size]
                    stack[size++] = when (op) {
                        ADD -> x + y
                        SUB -> x - y
                        MUL -> x * y
                        DIV -> if (y == 0.0) Double.NaN else x / y
                        else -> if (x.isNaN() || y.isNaN()) Double.NaN else when (op) {
                            AND -> if (x != 0.0 && y != 0.0) 1.0 else 0.0
                            OR -> if (x != 0.0 || y != 0.0) 1.0 else 0.0
                            else -> if (x == y) 1.0 else 0.0
                        }
                    }
                }
                NOT, ABS, NEG, SQRT -> {
                    if (!needs(1)) return false
                    val x = stack[size - 1]
                    stack[size - 1] = when (op) {
                        NOT -> if (x.isNaN()) x else if (x == 0.0) 1.0 else 0.0
                        ABS -> Math.abs(x)
                        NEG -> -x
                        else -> Math.sqrt(x)
                    }
                }
                DROP -> if (!needs(1)) return false else size--
                PUT, GET -> {
                    if (!needs(if (op == PUT) 2 else 1)) return false
                    val i = stack[--size]
                    if (i != Math.rint(i) || i < 0 || i >= store.size) return false
                    if (op == PUT) store[i.toInt()] = stack[--size] else stack[size++] = store[i.toInt()]
                }
                IFELSE -> {
                    if (!needs(4)) return false
                    size -= 3
                    val x = stack[size + 1]
                    val y = stack[size + 2]
                    stack[size - 1] = if (x.isNaN() || y.isNaN()) Double.NaN else if (x <= y) stack[size - 1] else stack[size]
                }
                // A number nobody knows before the glyph is drawn.
                RANDOM -> if (size == stack.size) return false else stack[size++] = Double.NaN
                DUP -> if (!needs(1) || size == stack.size) return false else stack[size] = stack[size++ - 1]
                EXCH -> {
                    if (!needs(2)) return false
                    val x = stack[size - 1]
                    stack[size - 1] = stack[size - 2]
                    stack[size - 2] = x
                }
                INDEX -> {
                    if (!needs(1)) return false
                    val i = stack[size - 1]
                    if (i != Math.rint(i)) return false
                    val back = if (i < 0) 0 else i.toInt()
                    if (back > size - 2) return false
                    stack[size - 1] = stack[size - 2 - back]
                }
                ROLL -> {
                    if (!needs(2)) return false
                    val by = stack[--size]
                    val count = stack[--size]
                    if (by != Math.rint(by) || count != Math.rint(count) || count < 0 || count > size || Math.abs(by) > 0xFFFF) return false
                    val n = count.toInt()
                    if (n > 0) {
                        val rolled = DoubleArray(n) { stack[size - n + Math.floorMod(it - by.toInt(), n)] }
                        rolled.copyInto(stack, size - n)
                    }
                }
                else -> return false
            }
            return true
        }
    }

    // ---- Blanking ----

    private fun blanked(program: ByteArray, needed: Collection<Int>, blank: (Int) -> Boolean): Result? {
        // An OpenType font file holds the data in its 'CFF ' table; anything else is taken as the data itself.
        val opentype = program.size >= 4 && String(program, 0, 4, Charsets.ISO_8859_1) == "OTTO"
        val tables = if (opentype) FontForgetting.tablesOf(program) ?: return null else null
        val table = tables?.let { all -> all.firstOrNull { it.tag == "CFF " } ?: return null }
        val b = if (table == null) program else program.copyOfRange(table.offset, table.offset + table.length)
        val font = parse(b) ?: return null
        val count = font.glyphs.count
        if (tables != null) {
            // The file counts its glyphs itself: as many as the CFF data has, or it isn't sound.
            val maxp = tables.firstOrNull { it.tag == "maxp" }
            if (maxp == null || maxp.length < 6 || u16(program, maxp.offset + 4) != count) return null
        }

        // The glyphs a kept glyph is put together from are kept too; so is glyph 0, shown for a code without one.
        val reader = Reader(font)
        val kept = BooleanArray(count)
        val pending = ArrayDeque<Int>()
        pending += 0
        pending += needed
        while (pending.isNotEmpty()) {
            val gid = pending.removeLast()
            if (gid < 0 || gid >= count) return null
            if (kept[gid]) continue
            kept[gid] = true
            if (!reader.read(gid)) return null
            if (reader.letter < 0) continue
            // Its two parts are named by their codes in StandardEncoding: glyphs have no names in a font keyed by CID.
            if (font.cid) return null
            for (code in intArrayOf(reader.letter, reader.accent)) {
                val sid = PostScriptNames.standardEncoding[code]
                if (sid == 0) return null
                // By name: a font may give a standard name as a string of its own.
                val name = PostScriptNames.strings[sid]
                for (part in 1 until count) if (font.ids[part] == sid || (font.ids[part] >= STANDARD && font.string(font.ids[part]) == name)) pending += part
            }
        }
        val gone = BooleanArray(count) { !kept[it] && blank(it) }
        if (gone.none { it }) return Result(program, idsHidden = true, codesHidden = true, subrsHidden = true)
        // The other glyphs that stay are read for the subroutines they call.
        var sure = true
        for (gid in 0 until count) if (!kept[gid] && !gone[gid] && !reader.read(gid)) sure = false

        var out = b.copyOf()
        // The outlines: endchar, over and over.
        for (gid in 0 until count) if (gone[gid]) out.fill(ENDCHAR.toByte(), font.glyphs.starts[gid], font.glyphs.starts[gid + 1])
        // The subroutines no glyph left calls: return, over and over.
        if (sure) {
            for (routines in (font.locals.filterNotNull() + font.global).distinct()) {
                for (i in 0 until routines.index.count) if (!routines.used[i]) out.fill(RETURN.toByte(), routines.index.starts[i], routines.index.starts[i + 1])
            }
        }

        // The names and CIDs.
        val ids = font.ids.copyOf()
        var idsHidden = true
        if (font.charsetAt !in 0..2) {
            if (font.cid) {
                var counting = true
                for (gid in 1 until count) if (ids[gid] <= ids[gid - 1]) counting = false
                if (counting) {
                    // Each blanked glyph takes the CID after the glyph before it: below the one it had, or the same.
                    for (gid in 1 until count) if (gone[gid]) ids[gid] = ids[gid - 1] + 1
                } else {
                    // In no order: the lowest CIDs no glyph that stays has.
                    val taken = BooleanArray(0x10000)
                    for (gid in 0 until count) if (!gone[gid]) taken[ids[gid]] = true
                    var free = 1
                    for (gid in 1 until count) {
                        if (!gone[gid]) continue
                        while (free < taken.size && taken[free]) free++
                        if (free == taken.size) return null
                        ids[gid] = free++
                    }
                }
            } else {
                val staying = HashSet<Int>()
                for (gid in 0 until count) if (!gone[gid]) staying += ids[gid]
                val stayingNames = staying.mapTo(HashSet()) { font.string(it) }
                // A name of the font's own that only blanked glyphs have is written over where it stands, with something no glyph is called.
                val over = HashMap<Int, ByteArray>()
                for (gid in 1 until count) {
                    val sid = ids[gid]
                    if (!gone[gid] || sid < STANDARD || sid in staying || sid in font.named || sid in over) continue
                    val length = font.strings.starts[sid - STANDARD + 1] - font.strings.starts[sid - STANDARD]
                    val filler = FILLERS.map { ByteArray(length) { _ -> it.code.toByte() } }.firstOrNull { bytes ->
                        val text = String(bytes, Charsets.ISO_8859_1)
                        text !in stayingNames && PostScriptNames.standardId(text) < 0
                    }
                    if (filler != null && length > 0) over[sid] = filler
                }
                for ((sid, filler) in over) filler.copyInto(out, font.strings.starts[sid - STANDARD])
                // Any other name a blanked glyph has (a standard one, one a glyph that stays has too) is changed for one that says nothing.
                val nothing = NOTHING.firstOrNull { it !in staying }
                for (gid in 1 until count) {
                    if (!gone[gid] || ids[gid] == 0 || ids[gid] in over || ids[gid] in NOTHING) continue
                    if (nothing == null) idsHidden = false else ids[gid] = nothing
                }
                if (!idsHidden) font.ids.copyInto(ids)
            }
        }
        var added: ByteArray? = null
        if (!ids.contentEquals(font.ids)) {
            // The list again: in the form it was in if that fits where it was, else in the shortest that does, else at the end.
            val forms = (0..2).map { charset(it, ids) }
            val room = font.charsetEnd - font.charsetAt
            val fits = forms[font.charsetFormat].takeIf { it.size <= room } ?: forms.filter { it.size <= room }.minByOrNull { it.size }
            if (fits != null) {
                out.fill(0, font.charsetAt, font.charsetEnd)
                fits.copyInto(out, font.charsetAt)
            } else {
                val top = topWith(font, CHARSET, out.size)
                if (top == null) {
                    idsHidden = false
                    font.ids.copyInto(ids)
                } else {
                    top.copyInto(out, font.top.starts[0])
                    // The list where it was is no part of the font any more: it mustn't go on saying what it said.
                    out.fill(0, font.charsetAt, font.charsetEnd)
                    added = forms.minByOrNull { it.size }
                }
            }
        }

        // The font's own encoding.
        var codesHidden = true
        val encoding = font.encoding
        if (encoding != null && encoding.format >= 0) {
            // The codes glyphs that stay have, as the encoding gives them.
            val taken = BooleanArray(256)
            /** Whether the glyphs named by the string [sid] are all blanked ones (and there is one). */
            fun blankedName(sid: Int): Boolean {
                val glyphs = (1 until count).filter { font.ids[it] == sid }
                return glyphs.isNotEmpty() && glyphs.all { gone[it] }
            }
            val at = encoding.at + 2
            if (encoding.format == 0) {
                for (i in 0 until encoding.count) if (i + 1 >= count || !gone[i + 1]) taken[b[at + i].toInt() and 0xFF] = true
            } else {
                var gid = 1
                for (run in 0 until encoding.count) for (k in 0..(b[at + 2 * run + 1].toInt() and 0xFF)) {
                    if (gid >= count || !gone[gid]) taken[(b[at + 2 * run].toInt() and 0xFF) + k] = true
                    gid++
                }
            }
            val extra = if (encoding.more < 0) 0 else b[encoding.more].toInt() and 0xFF
            for (i in 0 until extra) if (!blankedName(u16(b, encoding.more + 2 + 3 * i))) taken[b[encoding.more + 1 + 3 * i].toInt() and 0xFF] = true
            // A blanked glyph is given the highest code no glyph that stays has: the same one for all of them.
            val free = (255 downTo 0).firstOrNull { !taken[it] }
            if (encoding.format == 0) {
                for (i in 0 until encoding.count) {
                    if (i + 1 >= count || !gone[i + 1]) continue
                    if (free == null) codesHidden = false else out[at + i] = free.toByte()
                }
            } else {
                // A run of codes can only be moved whole, and only when each of its glyphs is blanked.
                var gid = 1
                for (run in 0 until encoding.count) {
                    val more = b[at + 2 * run + 1].toInt() and 0xFF
                    val glyphs = (gid..gid + more).filter { it < count }
                    gid += more + 1
                    if (glyphs.none { gone[it] }) continue
                    val start = (255 - more downTo 0).firstOrNull { first -> (first..first + more).none { taken[it] } }
                    if (glyphs.all { gone[it] } && glyphs.size == more + 1 && start != null) out[at + 2 * run] = start.toByte() else codesHidden = false
                }
            }
            // An added code for a blanked glyph's name: that code for .notdef.
            for (i in 0 until extra) {
                if (!blankedName(u16(b, encoding.more + 2 + 3 * i))) continue
                if (free == null) {
                    codesHidden = false
                } else {
                    out[encoding.more + 1 + 3 * i] = free.toByte()
                    put16(out, encoding.more + 2 + 3 * i, 0)
                }
            }
        }

        if (added != null) out += added
        // Read back: every glyph that stays is as it was, and calls no subroutine that was emptied.
        if (!sound(font, out, gone, ids, sure)) return null

        if (tables == null || table == null) {
            return Result(if (out.contentEquals(program)) program else out, idsHidden, codesHidden, sure)
        }
        val fresh = HashMap<FontForgetting.Table, ByteArray>()
        if (!out.contentEquals(b)) fresh[table] = out
        fresh += FontForgetting.metricsWithout(program, tables, count) { it in 0 until count && gone[it] }
        FontForgetting.postWithoutNames(program, tables)?.let { fresh[tables.first { t -> t.tag == "post" }] = it }
        tables.firstOrNull { it.tag == "cmap" }?.let { cmap ->
            // A table in a form this doesn't read stays as it is: the glyphs are blanked all the same.
            val cut = FontForgetting.cmapWithout(program.copyOfRange(cmap.offset, cmap.offset + cmap.length)) { it in 0 until count && gone[it] }
            if (cut != null && !cut.contentEquals(program.copyOfRange(cmap.offset, cmap.offset + cmap.length))) fresh[cmap] = cut
        }
        if (fresh.isEmpty()) return Result(program, idsHidden, codesHidden, sure)
        // A table of another size moves the tables after it: only in a file whose tables lie one after the other, so that nothing read past a table's end changes.
        if (fresh.any { (t, data) -> data.size != t.length } && !packed(program, tables)) return null
        return Result(FontForgetting.withTables(program, tables, fresh), idsHidden, codesHidden, sure)
    }

    /**
     * Whether the [tables] of the font file [program] lie one after the other from the table list
     * to the end: none over another, and no more between them than the filling up to a multiple of four.
     */
    private fun packed(program: ByteArray, tables: List<FontForgetting.Table>): Boolean {
        var end = 12 + 16 * tables.size
        for (t in tables.sortedWith(compareBy({ it.offset }, { it.length }))) {
            if (t.offset < end || t.offset - end > 3) return false
            end = t.offset + t.length
        }
        return program.size - end <= 3
    }

    /**
     * Whether the data [out] made from [font] reads as it should: the same glyphs, those that
     * stay with the bytes, the dictionary, the code and the name or CID they had, every glyph with
     * the id in [ids], and (with [cleared]) no glyph that stays calling a subroutine that was emptied.
     */
    private fun sound(font: Font, out: ByteArray, gone: BooleanArray, ids: IntArray, cleared: Boolean): Boolean {
        val made = parse(out) ?: return false
        val count = font.glyphs.count
        if (made.glyphs.count != count || made.cid != font.cid || !made.ids.contentEquals(ids)) return false
        if (!made.global.index.starts.contentEquals(font.global.index.starts) || made.locals.size != font.locals.size) return false
        val reader = Reader(made)
        for (gid in 0 until count) {
            if (gone[gid]) continue
            val from = font.glyphs.starts[gid]
            val to = font.glyphs.starts[gid + 1]
            if (made.glyphs.starts[gid] != from || made.glyphs.starts[gid + 1] != to) return false
            for (i in from until to) if (out[i] != font.b[i]) return false
            if (made.ids[gid] != font.ids[gid] || made.dictOf?.get(gid) != font.dictOf?.get(gid)) return false
            if (made.string(made.ids[gid]) != font.string(font.ids[gid]) && !font.cid) return false
            if (cleared && !reader.read(gid)) return false
        }
        // The subroutines: those called now are among those called before, and are as they were.
        fun same(before: Routines?, after: Routines?): Boolean {
            if (before == null || after == null) return before == null && after == null
            if (!before.index.starts.contentEquals(after.index.starts)) return false
            for (i in 0 until before.index.count) {
                if (after.used[i] && !before.used[i]) return false
                if (cleared && !before.used[i]) continue
                for (k in before.index.starts[i] until before.index.starts[i + 1]) if (out[k] != font.b[k]) return false
            }
            return true
        }
        if (!same(font.global, made.global)) return false
        for (i in font.locals.indices) if (!same(font.locals[i], made.locals[i])) return false
        // The codes of the glyphs that stay.
        val before = font.encoding?.codes
        val after = made.encoding?.codes
        if (before != null && after != null) {
            for (code in 0 until 256) {
                // A code may come to lead to a blanked glyph, or stop leading to one; any other leads where it did.
                if (before[code] != after[code] && !gone[before[code]] && (before[code] != 0 || !gone[after[code]])) return false
            }
        }
        return (before == null) == (after == null)
    }

    /** A charset for the glyphs' [ids], in the form [format]: each one (0), or runs that count up, of at most 256 (1) or of any length (2). */
    internal fun charset(format: Int, ids: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(format)
        fun w16(value: Int) {
            out.write(value shr 8)
            out.write(value)
        }
        var gid = 1
        while (gid < ids.size) {
            var more = 0
            if (format != 0) while (gid + more + 1 < ids.size && more < (if (format == 1) 255 else 0xFFFF) && ids[gid + more + 1] == ids[gid + more] + 1) more++
            w16(ids[gid])
            if (format == 1) out.write(more) else if (format == 2) w16(more)
            gid += more + 1
        }
        return out.toByteArray()
    }

    /** A whole number as a dictionary writes it, in the fewest bytes. */
    internal fun number(value: Int): ByteArray = when (value) {
        in -107..107 -> byteArrayOf((value + 139).toByte())
        in 108..1131 -> byteArrayOf((((value - 108) shr 8) + 247).toByte(), (value - 108).toByte())
        in -1131..-108 -> byteArrayOf((((-value - 108) shr 8) + 251).toByte(), (-value - 108).toByte())
        in -32768..32767 -> byteArrayOf(28, (value shr 8).toByte(), value.toByte())
        else -> byteArrayOf(29, (value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
    }

    /** A piece of a dictionary being written again: [bytes], which hold the whole number [whole] when they may be written in another width. */
    private class Piece(var bytes: ByteArray, val whole: Int?, val entry: Int)

    /**
     * The font's first dictionary with [value] as the number of its entry [op] (where the charset
     * is), in exactly as many bytes as it has now; null when that can't be done. A dictionary
     * can't grow: everything after it is found by its place. So when the number needs more bytes
     * than it had, room is made, first by writing other whole numbers in the fewest bytes they
     * need, then by leaving out entries a font does without: its UniqueID and XUID (numbers that
     * tell a font from every other, which a font cut here shouldn't keep anyway), entries that
     * say what holds without them, and last the version, weight, family name and full name, texts
     * that describe the font and that nothing is drawn by. Bytes left over are taken up by writing
     * whole numbers wider than they need, which the format allows.
     */
    private fun topWith(font: Font, op: Int, value: Int): ByteArray? {
        val b = font.b
        val target = font.top.starts[1] - font.top.starts[0]
        if (font.entries.firstOrNull { it.op == op }?.numbers?.singleOrNull()?.whole != true) return null
        val pieces = ArrayList<Piece>()
        font.entries.forEachIndexed { i, entry ->
            for (n in entry.numbers) {
                pieces += when {
                    entry.op == op -> Piece(number(value), value, i)
                    n.whole -> Piece(b.copyOfRange(n.at, n.end), n.value.toInt(), i)
                    else -> Piece(b.copyOfRange(n.at, n.end), null, i)
                }
            }
            pieces += Piece(b.copyOfRange(entry.numbers.lastOrNull()?.end ?: entry.at, entry.end), null, i)
        }
        var size = pieces.sumOf { it.bytes.size }
        // Too long: whole numbers in fewer bytes...
        for (piece in pieces) {
            if (size <= target) break
            val short = number(piece.whole ?: continue)
            size -= piece.bytes.size - short.size
            piece.bytes = short
        }
        // ...then without the entries a font does without.
        for ((spare, usual) in SPARE) {
            if (size <= target) break
            val i = font.entries.indexOfFirst { it.op == spare }
            if (i < 0 || (usual != null && (font.entries[i].numbers.size != 1 || font.entries[i].numbers[0].value != usual.toDouble()))) continue
            size -= pieces.filter { it.entry == i }.sumOf { it.bytes.size }
            pieces.removeAll { it.entry == i }
        }
        if (size > target) return null
        // Too short: whole numbers in three or five bytes, so that it comes out even. The fewest numbers that do it.
        val room = target - size
        if (room > 0) {
            if (room > 64) return null
            val numbers = pieces.filter { it.whole != null }
            // For each count of numbers gone through and each count of bytes taken up: how few numbers were widened, and by how much the last one.
            val least = Array(numbers.size + 1) { IntArray(room + 1) { Int.MAX_VALUE } }
            val grown = Array(numbers.size + 1) { IntArray(room + 1) }
            least[0][0] = 0
            for (i in numbers.indices) {
                val length = numbers[i].bytes.size
                val widths = listOf(length) + listOf(3, 5).filter { it > length && (it == 5 || numbers[i].whole!! in -32768..32767) }
                for (taken in 0..room) {
                    if (least[i][taken] == Int.MAX_VALUE) continue
                    for (width in widths) {
                        val next = taken + width - length
                        val cost = least[i][taken] + (if (width == length) 0 else 1)
                        if (next <= room && cost < least[i + 1][next]) {
                            least[i + 1][next] = cost
                            grown[i + 1][next] = width - length
                        }
                    }
                }
            }
            if (least[numbers.size][room] == Int.MAX_VALUE) return null
            var left = room
            for (i in numbers.size downTo 1) {
                val by = grown[i][left]
                if (by > 0) numbers[i - 1].bytes = wide(numbers[i - 1].whole!!, numbers[i - 1].bytes.size + by)
                left -= by
            }
        }
        val out = ByteArray(target)
        var at = 0
        for (piece in pieces) {
            piece.bytes.copyInto(out, at)
            at += piece.bytes.size
        }
        // Read back: the same entries but for those left out, each with the numbers it had, and the new one.
        val again = dict(out, 0, target) ?: return null
        val left = font.entries.filterIndexed { i, _ -> pieces.any { it.entry == i } }
        if (at != target || again.size != left.size) return null
        for (i in left.indices) {
            val before = left[i]
            val after = again[i]
            if (before.op != after.op || before.numbers.size != after.numbers.size) return null
            for (k in before.numbers.indices) {
                val expected = if (before.op == op) value.toDouble() else before.numbers[k].value
                if (after.numbers[k].value != expected || after.numbers[k].whole != before.numbers[k].whole) return null
            }
        }
        return out
    }

    /** The whole number [value] in [size] bytes: three (if it fits sixteen bits) or five. */
    internal fun wide(value: Int, size: Int): ByteArray =
        if (size == 3) byteArrayOf(28, (value shr 8).toByte(), value.toByte()) else byteArrayOf(29, (value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())

    private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)

    private fun put16(b: ByteArray, at: Int, value: Int) {
        b[at] = (value shr 8).toByte()
        b[at + 1] = value.toByte()
    }

    /** How many strings every font has without holding them: a font's own are numbered from here on. */
    internal const val STANDARD = 391

    /** What a name is written over with: the first that gives no name a glyph has. */
    private const val FILLERS = "-~^|"

    /** Standard strings that are no glyph's name (version numbers, then weights): what a blanked glyph is called. */
    private val NOTHING = 379..390

    // The limits of a charstring: numbers waiting, subroutines within subroutines (the format says 48 and 10; viewers allow more), and steps for the whole font.
    private const val STACK = 513
    private const val DEPTH = 16
    private const val STEPS = 200_000_000L

    // Dictionary operators.
    internal const val ESCAPE = 0x0C00
    internal const val CHARSET = 15
    internal const val ENCODING = 16
    internal const val CHARSTRINGS = 17
    internal const val PRIVATE = 18
    internal const val SUBRS = 19
    internal const val CHARSTRING_TYPE = ESCAPE + 6
    internal const val SYNTHETIC_BASE = ESCAPE + 20
    internal const val ROS = ESCAPE + 30
    internal const val CID_COUNT = ESCAPE + 34
    internal const val FD_ARRAY = ESCAPE + 36
    internal const val FD_SELECT = ESCAPE + 37

    /** The entries whose number is a string's: version, Notice, FullName, FamilyName, Weight, Copyright, PostScript, BaseFontName, FontName. */
    private val NAMING = setOf(0, 1, 2, 3, 4, ESCAPE, ESCAPE + 21, ESCAPE + 22, ESCAPE + 38)

    /**
     * The entries a first dictionary does without, in the order they are given up: UniqueID and
     * XUID whatever they say; then those that say what holds without them (isFixedPitch,
     * ItalicAngle, UnderlinePosition, UnderlineThickness, PaintType, CharstringType, StrokeWidth,
     * CIDFontVersion, CIDFontRevision, CIDFontType, CIDCount); last the texts no viewer draws by:
     * version, Weight, FamilyName, FullName (the font's name isn't among them, nor its notices).
     */
    private val SPARE: List<Pair<Int, Int?>> = listOf(
        13 to null, 14 to null, ESCAPE + 1 to 0, ESCAPE + 2 to 0, ESCAPE + 3 to -100, ESCAPE + 4 to 50, ESCAPE + 5 to 0, ESCAPE + 6 to 2, ESCAPE + 8 to 0,
        ESCAPE + 31 to 0, ESCAPE + 32 to 0, ESCAPE + 33 to 0, ESCAPE + 34 to 8720, 0 to null, 4 to null, 3 to null, 2 to null,
    )

    // Charstring operators.
    private const val HSTEM = 1
    private const val VSTEM = 3
    private const val VMOVETO = 4
    private const val RLINETO = 5
    private const val HLINETO = 6
    private const val VLINETO = 7
    private const val RRCURVETO = 8
    private const val CALLSUBR = 10
    private const val RETURN = 11
    private const val ENDCHAR = 14
    private const val HSTEMHM = 18
    private const val HINTMASK = 19
    private const val CNTRMASK = 20
    private const val RMOVETO = 21
    private const val HMOVETO = 22
    private const val VSTEMHM = 23
    private const val RCURVELINE = 24
    private const val RLINECURVE = 25
    private const val VVCURVETO = 26
    private const val HHCURVETO = 27
    private const val CALLGSUBR = 29
    private const val VHCURVETO = 30
    private const val HVCURVETO = 31

    // The two-byte ones, by their second byte.
    private const val DOTSECTION = 0
    private const val AND = 3
    private const val OR = 4
    private const val NOT = 5
    private const val ABS = 9
    private const val ADD = 10
    private const val SUB = 11
    private const val DIV = 12
    private const val NEG = 14
    private const val EQ = 15
    private const val DROP = 18
    private const val PUT = 20
    private const val GET = 21
    private const val IFELSE = 22
    private const val RANDOM = 23
    private const val MUL = 24
    private const val SQRT = 26
    private const val DUP = 27
    private const val EXCH = 28
    private const val INDEX = 29
    private const val ROLL = 30
    private const val HFLEX = 34
    private const val FLEX = 35
    private const val HFLEX1 = 36
    private const val FLEX1 = 37
}
