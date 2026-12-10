package io.github.nath_goa.usugami.core

import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/**
 * Writing a CFF font program again with its glyphs in an order that depends only on the glyphs left,
 * for the app's FontRenumbering: what [FontReordering] does for TrueType programs, for the programs
 * cairo keeps under /FontFile3 (the PDF subtypes Type1C and CIDFontType0C). cairo gives a subset's
 * glyphs, and the codes of its letters, their places in the order the document first used them, and
 * fills the subroutines the glyphs it ever had call: a page that stays keeps its codes when a
 * redacted one goes, so what is left would spell, in that order, what the redacted page showed first.
 *
 * Two shapes are written, each only where it is understood beyond doubt, else [read], [planNamed]
 * or [planCid] give null and the font stays as it is:
 * - a font keyed by name (/Type1 with a Latin /Encoding): the codes stay, and the program's glyphs
 *   come in the order of their codes. Its own encoding gives each of them its code again, its
 *   charset their names, and its strings the names it has of its own, sorted.
 * - a font keyed by CID, the CID of each glyph its own number (Identity-H): the codes change, as
 *   [FontReordering] changes a TrueType font's. Glyph k is CID k.
 *
 * Nothing is copied by its place: the program is made anew, part after part in a layout of its own
 * (header, name, first dictionary, strings, global subroutines, encoding, charset, the list that
 * sends glyphs to the font dictionary, outlines, font dictionary, private dictionary, local subroutines), so no gap or
 * padding of the old program is left, and no number in it that tells where a glyph stood. The first
 * dictionary's entries are copied in their order but for the places, which are written in five
 * bytes each. Every glyph that stays has its outline, its name or CID, its private dictionary and
 * the subroutines it calls byte for byte; a subroutine no such glyph calls is one byte, `return`
 * (the count of subroutines stays, as the numbers that call them depend on it).
 */
object CffReordering {
    /** The bytes of outlines and subroutines all the glyphs that stay may run through, the subroutines they call counted each time. */
    private const val BUDGET = 1L shl 22

    private const val RETURN = 11

    /** The operators of a first dictionary that are copied as they are; any other gives null. */
    private val TOP_OPERATORS: Set<Int> = setOf(0, 1, 2, 3, 4, 5, 13, 14, 15, 16, 17, 18) +
        (0..8).map { CffForgetting.ESCAPE + it } + setOf(21, 22, 23, 30, 31, 32, 33, 34, 35, 36, 37, 38).map { CffForgetting.ESCAPE + it }

    /** The operators a font dictionary of a font keyed by CID may have: its name, matrix and private dictionary. */
    private val FONT_OPERATORS = setOf(CffForgetting.ESCAPE + 38, CffForgetting.ESCAPE + 7, CffForgetting.PRIVATE)

    /**
     * A CFF program read: [count] glyphs, keyed by CID ([cidKeyed]) or by name, with what is needed to
     * write it again. Made by [read].
     */
    class Source internal constructor(
        internal val bytes: ByteArray,
        internal val font: CffForgetting.Font,
        /** The strings the dictionaries name: they are the first ones of the string list, and stay as they are. */
        internal val prefix: Int,
        internal val privateAt: Int,
        internal val privateSize: Int,
        /** The entries of the one font dictionary of a font keyed by CID. */
        internal val fontDictionary: List<CffForgetting.Entry>?,
    ) {
        private val digests = arrayOfNulls<ByteArray>(font.glyphs.count)

        val count: Int get() = font.glyphs.count
        val cidKeyed: Boolean get() = font.cid

        /** The name of glyph [glyph] in a font keyed by name; null otherwise. */
        fun nameOf(glyph: Int): String? = if (font.cid) null else font.string(font.ids[glyph])

        /** Every glyph other than glyph 0 named [name]. */
        fun glyphsNamed(name: String): List<Int> = if (font.cid) emptyList() else (1 until count).filter { font.string(font.ids[it]) == name }

        /** The glyph the program's own encoding gives [code], 0 for none; in a font keyed by name. */
        fun ownGlyph(code: Int): Int = font.encoding?.codes?.getOrNull(code) ?: 0

        /** What glyph [glyph]'s outline is, wherever it stands: a SHA-256 of its bytes (the subroutines it calls are the font's, the same for all). */
        fun digest(glyph: Int): ByteArray = digests[glyph] ?: MessageDigest.getInstance("SHA-256").digest(outline(glyph)).also { digests[glyph] = it }

        internal fun outline(glyph: Int): ByteArray = bytes.copyOfRange(font.glyphs.starts[glyph], font.glyphs.starts[glyph + 1])
    }

    /**
     * Where a font's glyphs go. [order]: the old glyph each new glyph is, glyph 0 first. [codes]: in a
     * font keyed by CID, each old code's new one (-1 for one that goes; null for a font keyed by name,
     * whose codes stay). [ownCodes]: in a font keyed by name, the code the program's own encoding gives
     * each new glyph (glyph 0: none).
     */
    class Plan internal constructor(
        val order: IntArray,
        val codes: IntArray?,
        internal val ownCodes: IntArray?,
        internal val usedGlobal: BooleanArray,
        internal val usedLocal: BooleanArray?,
    )

    /**
     * The CFF [program] (bare, not in an OpenType file) read for writing again; null where it isn't
     * fully understood: version 1, one font, the header its four bytes, a first dictionary of known
     * operators only, a charset and (by name) an encoding of the font's own, one private dictionary
     * that holds its subroutines right after it, no glyph put together from others, strings the
     * dictionaries name that come first. A font keyed by CID has one font dictionary, one run of
     * glyphs for it, and each glyph's CID its number. With the six-letter [tag] of the font's
     * subset, a program that holds it in its name or its strings gives null too: the tag says which
     * glyphs the subset had.
     */
    fun read(program: ByteArray, tag: String? = null): Source? = try {
        reading(program, tag)
    } catch (e: RuntimeException) {
        null
    }

    private fun reading(b: ByteArray, tag: String?): Source? {
        val font = CffForgetting.parse(b) ?: return null
        if ((b[2].toInt() and 0xFF) != 4) return null
        val names = CffForgetting.index(b, 4) ?: return null
        if (names.count != 1 || font.top.at != names.end) return null
        if (tag != null) {
            val text = tag.toByteArray(Charsets.ISO_8859_1)
            if (contains(b, names.at, names.end, text) || contains(b, font.strings.at, font.strings.end, text)) return null
        }
        if (font.entries.any { it.op !in TOP_OPERATORS }) return null
        if (font.entries.any { it.op == CffForgetting.PRIVATE } == font.cid) return null
        // The strings the dictionaries name are the first ones, all of them.
        val named = font.named.filter { it >= CffForgetting.STANDARD }
        val prefix = (named.maxOrNull() ?: (CffForgetting.STANDARD - 1)) - (CffForgetting.STANDARD - 1)
        if (named.size != prefix || prefix > font.strings.count) return null
        // The place of the private dictionary and its subroutines: in the first dictionary, or in the one font dictionary.
        var dictionary: List<CffForgetting.Entry>? = null
        val place: CffForgetting.Entry
        if (font.cid) {
            if (font.locals.size != 1 || (1 until font.glyphs.count).any { font.ids[it] != it } || font.ids[0] != 0) return null
            val array = CffForgetting.index(b, font.entries.first { it.op == CffForgetting.FD_ARRAY }.whole() ?: return null) ?: return null
            if (array.count != 1) return null
            dictionary = CffForgetting.dict(b, array.starts[0], array.starts[1]) ?: return null
            if (dictionary.any { it.op !in FONT_OPERATORS }) return null
            place = dictionary.firstOrNull { it.op == CffForgetting.PRIVATE } ?: return null
            // A count of the CIDs is the count of the glyphs, or the font's own and none of the subset's.
            font.entries.firstOrNull { it.op == CffForgetting.CID_COUNT }?.let { if (it.numbers.size != 1 || it.whole() != font.glyphs.count) return null }
        } else {
            val encoding = font.encoding ?: return null
            // The font's own encoding, one code for each glyph in turn and nothing added.
            if (encoding.format != 0 || encoding.more >= 0 || font.charsetAt in 0..2 || encoding.count != font.glyphs.count - 1) return null
            place = font.entries.first { it.op == CffForgetting.PRIVATE }
        }
        if (place.numbers.size != 2) return null
        val size = place.whole(0) ?: return null
        val at = place.whole(1) ?: return null
        if (size <= 0 || at < 0 || at.toLong() + size > b.size) return null
        val own = CffForgetting.dict(b, at, at + size) ?: return null
        val subrs = own.firstOrNull { it.op == CffForgetting.SUBRS }
        // The subroutines follow it directly, so that its number for them stays right.
        if (subrs != null && (subrs.numbers.size != 1 || subrs.whole() != size)) return null
        if ((subrs == null) != (font.locals[0] == null)) return null
        return Source(b, font, prefix, at, size, dictionary)
    }

    private fun contains(b: ByteArray, from: Int, to: Int, part: ByteArray): Boolean {
        if (part.isEmpty()) return false
        outer@ for (i in from..to - part.size) {
            for (k in part.indices) if (b[i + k] != part[k]) continue@outer
            return true
        }
        return false
    }

    // ---- Planning ----

    private class Interrupted(override val cause: Throwable) : RuntimeException(cause)

    /**
     * What [body] gives, called with [check] wrapped so that whatever it throws (a cancel) passes
     * through the catching of damaged data, which gives null.
     */
    private fun <T> guarding(check: () -> Unit, body: (() -> Unit) -> T?): T? = try {
        body {
            try {
                check()
            } catch (e: Throwable) {
                throw Interrupted(e)
            }
        }
    } catch (e: Interrupted) {
        throw e.cause
    } catch (_: RuntimeException) {
        null
    }

    /**
     * The order of a font keyed by name whose codes stay, [live] code → the glyph it leads to: the
     * glyphs in the order of their codes. Null where a code doesn't lead to a glyph of the font, two
     * codes lead to one glyph, the font's own encoding doesn't give a code the glyph it leads to (the
     * order is that of the codes only where the encoding says so too), a glyph's name is empty,
     * .notdef or another glyph's, a name of the font's own is a standard name or a string the
     * dictionaries name, the names of the glyphs are only the old order (one prefix and digits that rise
     * with it), or a glyph is not understood (see [CffForgetting.Reader]), is put together
     * from others, or all of them take more than the budget to read. [check] is called between glyphs.
     */
    fun planNamed(source: Source, live: Map<Int, Int>, check: () -> Unit = {}): Plan? = guarding(check) { planningNamed(source, live, it) }

    private fun planningNamed(source: Source, live: Map<Int, Int>, check: () -> Unit): Plan? {
        val font = source.font
        if (font.cid || live.size > 255) return null
        val codes = live.keys.sorted()
        val seen = HashSet<Int>()
        val order = IntArray(codes.size + 1)
        val own = IntArray(codes.size + 1)
        for ((i, code) in codes.withIndex()) {
            val glyph = live.getValue(code)
            if (code !in 0..255 || glyph <= 0 || glyph >= source.count || !seen.add(glyph)) return null
            if (source.ownGlyph(code) != glyph) return null
            val name = source.nameOf(glyph) ?: return null
            if (name.isEmpty() || name == ".notdef" || source.glyphsNamed(name).size != 1) return null
            val id = font.ids[glyph]
            if (id >= CffForgetting.STANDARD + source.prefix) {
                // A name of the font's own that a standard string or one of the dictionaries' also is: viewers find them by number or by text.
                if (PostScriptNames.standardId(name) >= 0) return null
                if ((0 until source.prefix).any { font.string(CffForgetting.STANDARD + it) == name }) return null
            }
            order[i + 1] = glyph
            own[i + 1] = code
        }
        // Names that are one prefix and digits that rise with the old order are that order.
        if (ordinalNames(source, order)) return null
        val used = marked(source, order, check) ?: return null
        return Plan(order, null, own, used.first, used.second)
    }

    private val ORDINAL = Regex("(\\D*)(\\d{1,9})")

    /** Whether the names of the glyphs [order] holds (but glyph 0) are one prefix and decimal digits that rise as the glyphs' old numbers do, and lie within the font's count: names that are the old order. */
    private fun ordinalNames(source: Source, order: IntArray): Boolean {
        val glyphs = (1 until order.size).map { order[it] }.sorted()
        var prefix: String? = null
        val numbers = ArrayList<Long>()
        for (glyph in glyphs) {
            val match = ORDINAL.matchEntire(source.nameOf(glyph) ?: return false) ?: return false
            if (prefix != null && prefix != match.groupValues[1]) return false
            prefix = match.groupValues[1]
            numbers += match.groupValues[2].toLong()
        }
        return FontReordering.ordinal(numbers, source.count.toLong())
    }

    /**
     * The order of a font keyed by CID whose codes are its CIDs, each glyph its CID's number: [live]
     * the codes that stay (0 among them or not: it stays code 0), [records] each one's record but
     * for its glyph (what it copies out as, its width), to which its outline's digest is added. The
     * codes other than 0 are numbered 1 and up in the order of their records, equal ones as one
     * ([FontReordering.newNumbers], with a [pinned] code, one that keeps its number). Null where a
     * code other than 0 is no glyph of the font, no record is given, numbers can't be given as asked
     * or a glyph isn't understood, is put together from others or all of them take more than the
     * budget to read. [check] is called between glyphs.
     */
    fun planCid(source: Source, live: Collection<Int>, pinned: Int = -1, check: () -> Unit = {}, records: (Int) -> Array<ByteArray>?): Plan? =
        guarding(check) { planningCid(source, live, pinned, it, records) }

    private fun planningCid(source: Source, live: Collection<Int>, pinned: Int, check: () -> Unit, records: (Int) -> Array<ByteArray>?): Plan? {
        if (!source.font.cid) return null
        val coded = live.filter { it != 0 }.distinct().sorted()
        if (coded.any { it <= 0 || it >= source.count }) return null
        val withDigest = coded.map { code -> (records(code) ?: return null) + source.digest(code) }
        val newOf = FontReordering.newNumbers(withDigest, coded, pinned) ?: return null
        val codes = IntArray(0x10000) { -1 }
        if (0 in live) codes[0] = 0
        coded.forEachIndexed { i, code -> codes[code] = newOf[i] }
        val count = (newOf.maxOrNull() ?: 0) + 1
        if (count > 0x10000) return null
        // The old glyph of each new code, the last of the codes that came out as one standing for them.
        val order = IntArray(count) { -1 }
        order[0] = 0
        coded.forEachIndexed { i, code -> order[newOf[i]] = code }
        if (order.any { it < 0 }) return null
        val used = marked(source, order, check) ?: return null
        return Plan(order, codes, null, used.first, used.second)
    }

    /** The subroutines the glyphs [order] call, global and local, found by running them as a viewer does; null where one isn't understood, is put together from others, or the run is too long. */
    private fun marked(source: Source, order: IntArray, check: () -> Unit): Pair<BooleanArray, BooleanArray?>? {
        // A font of its own, so that the marks of one plan are not another's.
        val fresh = CffForgetting.parse(source.bytes) ?: return null
        val reader = CffForgetting.Reader(fresh, BUDGET)
        for (glyph in order) {
            check()
            if (!reader.read(glyph) || reader.letter >= 0) return null
        }
        return fresh.global.used.copyOf() to fresh.locals[0]?.used?.copyOf()
    }

    // ---- Writing ----

    /**
     * The program of [source] with its glyphs in the order [plan] gives, made anew (see the object's
     * description); null where that can't be written. Read back by [holds].
     */
    fun write(source: Source, plan: Plan): ByteArray? = try {
        writing(source, plan)
    } catch (_: RuntimeException) {
        null
    }

    /** An INDEX of [items], its places in as few bytes as they take. */
    private fun index(items: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(items.size shr 8)
        out.write(items.size)
        if (items.isEmpty()) return out.toByteArray()
        val total = items.sumOf { it.size.toLong() } + 1
        val width = if (total < 0x100) 1 else if (total < 0x10000) 2 else if (total < 0x1000000) 3 else 4
        out.write(width)
        var at = 1L
        for (i in 0..items.size) {
            for (shift in (width - 1) downTo 0) out.write((at shr (8 * shift)).toInt())
            if (i < items.size) at += items[i].size
        }
        items.forEach(out::write)
        return out.toByteArray()
    }

    private fun operator(op: Int): ByteArray = if (op >= CffForgetting.ESCAPE) byteArrayOf(12, (op - CffForgetting.ESCAPE).toByte()) else byteArrayOf(op.toByte())

    /** The first dictionary's entries as they are, but for the places of the parts, which [places] gives in five bytes each (as the size of the private dictionary), and the count of the CIDs. */
    private fun topDictionary(source: Source, places: Map<Int, Int>, count: Int): ByteArray {
        val out = ByteArrayOutputStream()
        for (entry in source.font.entries) {
            when (entry.op) {
                CffForgetting.CHARSET, CffForgetting.ENCODING, CffForgetting.CHARSTRINGS, CffForgetting.FD_ARRAY, CffForgetting.FD_SELECT -> {
                    out.write(CffForgetting.wide(places.getValue(entry.op), 5))
                    out.write(operator(entry.op))
                }
                CffForgetting.PRIVATE -> {
                    out.write(CffForgetting.wide(source.privateSize, 5))
                    out.write(CffForgetting.wide(places.getValue(entry.op), 5))
                    out.write(operator(entry.op))
                }
                CffForgetting.CID_COUNT -> {
                    out.write(CffForgetting.wide(count, 5))
                    out.write(operator(entry.op))
                }
                else -> out.write(source.bytes, entry.at, entry.end - entry.at)
            }
        }
        return out.toByteArray()
    }

    /** The one font dictionary of a font keyed by CID as it is, but for the place of its private dictionary. */
    private fun fontDictionary(source: Source, privateAt: Int): ByteArray {
        val out = ByteArrayOutputStream()
        for (entry in source.fontDictionary!!) {
            if (entry.op == CffForgetting.PRIVATE) {
                out.write(CffForgetting.wide(source.privateSize, 5))
                out.write(CffForgetting.wide(privateAt, 5))
                out.write(operator(entry.op))
            } else {
                out.write(source.bytes, entry.at, entry.end - entry.at)
            }
        }
        return out.toByteArray()
    }

    /** A list of subroutines with those [used] as they are and every other one a single `return`; the count stays. */
    private fun subroutines(source: Source, routines: CffForgetting.Routines, used: BooleanArray): ByteArray = index(
        (0 until routines.index.count).map { i ->
            if (used[i]) source.bytes.copyOfRange(routines.index.starts[i], routines.index.starts[i + 1]) else byteArrayOf(RETURN.toByte())
        },
    )

    private fun writing(source: Source, plan: Plan): ByteArray? {
        val b = source.bytes
        val font = source.font
        val count = plan.order.size
        if (count < 1 || count > 0xFFFF || plan.order[0] != 0 || plan.order.any { it !in 0 until source.count }) return null
        val cid = font.cid
        if (cid != (plan.codes != null) || cid == (plan.ownCodes != null)) return null
        if (plan.usedGlobal.size != font.global.index.count || (plan.usedLocal?.size ?: -1) != (font.locals[0]?.index?.count ?: -1)) return null

        // The strings: those the dictionaries name, then the names of the glyphs' own, sorted.
        val strings = ArrayList<ByteArray>()
        for (i in 0 until source.prefix) strings += b.copyOfRange(font.strings.starts[i], font.strings.starts[i + 1])
        val ids = IntArray(count)
        if (cid) {
            for (k in 1 until count) ids[k] = k
        } else {
            val first = CffForgetting.STANDARD + source.prefix
            val names = java.util.TreeSet<String>()
            for (k in 1 until count) {
                val old = font.ids[plan.order[k]]
                if (old >= first) names += font.string(old) ?: return null
            }
            val sids = HashMap<String, Int>()
            for (name in names) {
                sids[name] = first + sids.size
                strings += name.toByteArray(Charsets.ISO_8859_1)
            }
            for (k in 1 until count) {
                val old = font.ids[plan.order[k]]
                ids[k] = if (old >= first) sids.getValue(font.string(old)!!) else old
            }
        }
        val header = b.copyOfRange(0, 4)
        val nameIndex = b.copyOfRange(4, font.top.at)
        val stringIndex = index(strings)
        val globalIndex = subroutines(source, font.global, plan.usedGlobal)
        val encoding = if (cid) null else byteArrayOf(0, (count - 1).toByte()) + ByteArray(count - 1) { plan.ownCodes!![it + 1].toByte() }
        val charset = CffForgetting.charset(if (cid) 2 else 0, ids)
        val select = if (cid) byteArrayOf(3, 0, 1, 0, 0, 0, (count shr 8).toByte(), count.toByte()) else null
        val outlines = index(plan.order.map { source.outline(it) })
        val private = b.copyOfRange(source.privateAt, source.privateAt + source.privateSize)
        val local = font.locals[0]?.let { subroutines(source, it, plan.usedLocal!!) }

        // The two dictionaries' sizes don't depend on the places they hold, so the places can be found first.
        val noPlaces = HashMap<Int, Int>().apply { for (e in font.entries) put(e.op, 0) }
        val topIndexSize = index(listOf(topDictionary(source, noPlaces, count))).size
        val fontIndexSize = if (cid) index(listOf(fontDictionary(source, 0))).size else 0
        var at = header.size + nameIndex.size
        val topAt = at
        at += topIndexSize
        val stringsAt = at
        at += stringIndex.size
        at += globalIndex.size
        val encodingAt = at
        at += encoding?.size ?: 0
        val charsetAt = at
        at += charset.size
        val selectAt = at
        at += select?.size ?: 0
        val outlinesAt = at
        at += outlines.size
        val fontAt = at
        at += fontIndexSize
        val privateAt = at
        at += private.size
        at += local?.size ?: 0
        val places = hashMapOf(
            CffForgetting.CHARSET to charsetAt, CffForgetting.ENCODING to encodingAt, CffForgetting.CHARSTRINGS to outlinesAt,
            CffForgetting.PRIVATE to privateAt, CffForgetting.FD_ARRAY to fontAt, CffForgetting.FD_SELECT to selectAt,
        )
        val out = ByteArrayOutputStream(at)
        out.write(header)
        out.write(nameIndex)
        out.write(index(listOf(topDictionary(source, places, count))))
        if (out.size() != stringsAt || topAt != header.size + nameIndex.size) return null
        out.write(stringIndex)
        out.write(globalIndex)
        encoding?.let(out::write)
        out.write(charset)
        select?.let(out::write)
        out.write(outlines)
        if (cid) out.write(index(listOf(fontDictionary(source, privateAt))))
        out.write(private)
        local?.let(out::write)
        return out.toByteArray().takeIf { it.size == at }
    }

    // ---- Reading back ----

    /**
     * Whether [written] holds the program of [source] as [plan] places it, read back: as many glyphs as
     * planned, each with the outline it had; by name, each with the name it had and the program's own
     * encoding giving each its code and no other; by CID, each glyph its number for CID; the strings
     * the dictionaries name as they were, and no other but the glyphs' own names; the first
     * dictionary's entries as they were but for the places and the count of the CIDs; the private
     * dictionary as it was, and the subroutines: those a glyph calls as they were, the others one
     * `return` each, as many as before; and no byte but those of these parts.
     */
    fun holds(source: Source, plan: Plan, written: ByteArray): Boolean = try {
        holding(source, plan, written)
    } catch (_: RuntimeException) {
        false
    }

    private fun holding(source: Source, plan: Plan, w: ByteArray): Boolean {
        val made = read(w) ?: return false
        val old = source.font
        val new = made.font
        val count = plan.order.size
        if (made.count != count || made.cidKeyed != old.cid || made.prefix != source.prefix) return false
        for (k in 0 until count) {
            if (!source.outline(plan.order[k]).contentEquals(made.outline(k))) return false
        }
        if (old.cid) {
            if (plan.codes == null || (0 until count).any { new.ids[it] != it } || new.locals.size != 1) return false
            // One run of glyphs for the one font dictionary.
            val select = new.dictOf ?: return false
            if (select.any { it != 0 }) return false
        } else {
            val own = plan.ownCodes ?: return false
            if (new.ids[0] != 0) return false
            for (k in 1 until count) {
                val name = old.string(old.ids[plan.order[k]])
                if (name == null || new.string(new.ids[k]) != name || (old.ids[plan.order[k]] < CffForgetting.STANDARD) != (new.ids[k] < CffForgetting.STANDARD)) return false
                if (new.ids[k] < CffForgetting.STANDARD && new.ids[k] != old.ids[plan.order[k]]) return false
            }
            val codes = new.encoding?.codes ?: return false
            for (code in 0 until 256) {
                val glyph = (1 until count).firstOrNull { own[it] == code } ?: 0
                if (codes[code] != glyph) return false
            }
        }
        // The strings the dictionaries name stay; the glyphs' own names follow them and are all there is.
        for (i in 0 until source.prefix) {
            if (!source.bytes.copyOfRange(old.strings.starts[i], old.strings.starts[i + 1]).contentEquals(w.copyOfRange(new.strings.starts[i], new.strings.starts[i + 1]))) return false
        }
        val glyphNames = if (old.cid) 0 else (1 until count).map { new.ids[it] }.filter { it >= CffForgetting.STANDARD + source.prefix }.distinct().size
        if (new.strings.count != source.prefix + glyphNames) return false
        // The first dictionary: the same entries but for the places.
        if (old.entries.map { it.op } != new.entries.map { it.op }) return false
        for ((before, after) in old.entries.zip(new.entries)) {
            if (before.op in PLACED) continue
            if (!source.bytes.copyOfRange(before.at, before.end).contentEquals(w.copyOfRange(after.at, after.end))) return false
        }
        if (made.privateSize != source.privateSize || !source.bytes.copyOfRange(source.privateAt, source.privateAt + source.privateSize).contentEquals(w.copyOfRange(made.privateAt, made.privateAt + made.privateSize))) return false
        if (old.cid) {
            val before = source.fontDictionary ?: return false
            val after = made.fontDictionary ?: return false
            if (before.map { it.op } != after.map { it.op }) return false
            for ((x, y) in before.zip(after)) {
                if (x.op != CffForgetting.PRIVATE && !source.bytes.copyOfRange(x.at, x.end).contentEquals(w.copyOfRange(y.at, y.end))) return false
            }
        }
        if (!sameRoutines(source.bytes, old.global, plan.usedGlobal, w, new.global)) return false
        val local = old.locals[0]
        val newLocal = new.locals[0]
        if ((local == null) != (newLocal == null)) return false
        if (local != null && !sameRoutines(source.bytes, local, plan.usedLocal ?: return false, w, newLocal!!)) return false
        // No byte beyond the parts: their sizes add up to the whole.
        var total = new.top.end + (new.strings.end - new.strings.at) + (new.global.index.end - new.global.index.at) + (new.charsetEnd - new.charsetAt) +
            (new.glyphs.end - new.glyphs.at) + made.privateSize + (newLocal?.let { it.index.end - it.index.at } ?: 0)
        new.encoding?.let { total += it.end - it.at }
        if (new.cid) {
            val array = CffForgetting.index(w, new.entries.first { it.op == CffForgetting.FD_ARRAY }.whole() ?: return false) ?: return false
            total += 8 + (array.end - array.at)
        }
        return total == w.size
    }

    private val PLACED = setOf(CffForgetting.CHARSET, CffForgetting.ENCODING, CffForgetting.CHARSTRINGS, CffForgetting.PRIVATE, CffForgetting.FD_ARRAY, CffForgetting.FD_SELECT, CffForgetting.CID_COUNT)

    private fun sameRoutines(before: ByteArray, old: CffForgetting.Routines, used: BooleanArray, after: ByteArray, new: CffForgetting.Routines): Boolean {
        if (old.index.count != new.index.count || used.size != old.index.count) return false
        for (i in 0 until old.index.count) {
            val a = new.index.starts[i]
            val z = new.index.starts[i + 1]
            val expected = if (used[i]) before.copyOfRange(old.index.starts[i], old.index.starts[i + 1]) else byteArrayOf(RETURN.toByte())
            if (!after.copyOfRange(a, z).contentEquals(expected)) return false
        }
        return true
    }
}
