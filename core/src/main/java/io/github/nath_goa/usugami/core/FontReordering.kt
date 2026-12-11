package io.github.nath_goa.usugami.core

import java.security.MessageDigest

/**
 * The parts of numbering a font's letters again that need no PDF library, for the app's
 * FontRenumbering. LibreOffice and cairo give a font's letters their codes, and its glyphs their
 * places in the program, in the order the document first shows them. A page that stays keeps its
 * codes when a redacted one goes, and the codes and glyphs it still has then spell, in that order,
 * the letters the redacted page showed first. So the font is written again in an order that
 * depends only on what is left: each letter's record (what it copies out as, its width, its glyph)
 * sorted ([places]), its glyphs in that order ([plan]), and the program written in it ([write]);
 * the codes pages show are written again to match ([recoded]).
 *
 * What is written depends on the set of what is left, never on an old number: two documents whose
 * pages that stay show the same text give the same bytes, whatever the pages that went showed. A
 * glyph is known by its digest ([Glyphs.digest]), which leaves its number out.
 *
 * Only TrueType programs are read, and only those with no table this doesn't know (a table that
 * lists something for each glyph, as kern or GSUB do, would keep the old order): anything not
 * fully understood gives null, and the font is then left as it is.
 */
object FontReordering {
    /** The tables a program may have: none of the others lists anything glyph by glyph. */
    private val KNOWN_TABLES = setOf("cmap", "cvt ", "fpgm", "gasp", "glyf", "head", "hhea", "hmtx", "loca", "maxp", "name", "OS/2", "post", "prep")

    /** How deep a glyph may be put together from others, as most programs allow. */
    private const val MAX_PARTS_DEPTH = 8

    /**
     * A TrueType program read: its glyphs ([count]), each one's bytes, width and left side
     * bearing, and the glyphs it is put together from ([parts]).
     */
    class Glyphs internal constructor(
        internal val program: ByteArray,
        internal val tables: List<FontForgetting.Table>,
        val count: Int,
        private val starts: IntArray,
        private val advances: IntArray,
        private val bearings: IntArray,
        private val partsOf: Array<IntArray>,
        /** Where in each glyph's bytes the number of each of its parts is written. */
        internal val partPlaces: Array<IntArray>,
    ) {
        private val digests = arrayOfNulls<ByteArray>(count)

        internal fun table(tag: String) = tables.firstOrNull { it.tag == tag }

        /** Glyph [glyph]'s bytes as the program has them. */
        internal fun bytes(glyph: Int): ByteArray {
            val glyf = table("glyf")!!
            return program.copyOfRange(glyf.offset + starts[glyph], glyf.offset + starts[glyph + 1])
        }

        internal fun advance(glyph: Int) = advances[glyph]
        internal fun bearing(glyph: Int) = bearings[glyph]

        /** The glyphs [glyph] is put together from, as it lists them (none for a glyph with an outline of its own). */
        fun parts(glyph: Int): IntArray = partsOf[glyph]

        /**
         * What glyph [glyph] is, without its number: a SHA-256 of its width, its left side bearing
         * and its bytes padded with zeros to a multiple of four, each part's number in them replaced
         * by that part's digest. Two glyphs with the same digest look the same wherever they are.
         */
        fun digest(glyph: Int): ByteArray {
            digests[glyph]?.let { return it }
            val sha = MessageDigest.getInstance("SHA-256")
            sha.update(byteArrayOf((advances[glyph] shr 8).toByte(), advances[glyph].toByte(), (bearings[glyph] shr 8).toByte(), bearings[glyph].toByte()))
            val bytes = bytes(glyph)
            var at = 0
            for ((k, place) in partPlaces[glyph].withIndex()) {
                sha.update(bytes, at, place - at)
                // read() made sure the parts nest no deeper than MAX_PARTS_DEPTH, and in no circle.
                sha.update(digest(partsOf[glyph][k]))
                at = place + 2
            }
            sha.update(bytes, at, bytes.size - at)
            sha.update(ByteArray(((bytes.size + 3) and 3.inv()) - bytes.size))
            return sha.digest().also { digests[glyph] = it }
        }

        /** The program's design units to the em (head), 0 where it says none. */
        val unitsPerEm: Int get() = table("head")?.let { u16(program, it.offset + 18) } ?: 0

        /**
         * The box of all the glyphs' outlines (xMin, yMin, xMax, yMax) as their headers give it, in
         * design units; null where no glyph has an outline.
         */
        fun box(): IntArray? {
            var out: IntArray? = null
            for (glyph in 0 until count) {
                if (starts[glyph + 1] - starts[glyph] < 10) continue
                val at = table("glyf")!!.offset + starts[glyph]
                if (s16(program, at) == 0) continue
                val next = intArrayOf(s16(program, at + 2), s16(program, at + 4), s16(program, at + 6), s16(program, at + 8))
                out = out?.let { intArrayOf(minOf(it[0], next[0]), minOf(it[1], next[1]), maxOf(it[2], next[2]), maxOf(it[3], next[3])) } ?: next
            }
            return out
        }

        /** Whether the program's name table holds [text], in the one-byte form of a Mac name or in UTF-16 as Windows has it. */
        fun names(text: String): Boolean {
            val name = table("name") ?: return false
            val data = program.copyOfRange(name.offset, name.offset + name.length)
            return contains(data, text.toByteArray(Charsets.ISO_8859_1)) || contains(data, text.toByteArray(Charsets.UTF_16BE))
        }

        private fun contains(data: ByteArray, part: ByteArray): Boolean {
            if (part.isEmpty()) return false
            outer@ for (i in 0..data.size - part.size) {
                for (k in part.indices) if (data[i + k] != part[k]) continue@outer
                return true
            }
            return false
        }
    }

    /** A TrueType [program] read; null when it isn't fully understood (see [Glyphs]). */
    fun read(program: ByteArray): Glyphs? = try {
        reading(program)
    } catch (_: RuntimeException) {
        null
    }

    private fun reading(bytes: ByteArray): Glyphs? {
        if (bytes.size < 12) return null
        val version = u32(bytes, 0)
        if (version != 0x00010000L && version != 0x74727565L) return null
        val tables = FontForgetting.tablesOf(bytes) ?: return null
        if (tables.any { it.tag !in KNOWN_TABLES }) return null
        // No table may share bytes with another: one written again would change the other.
        val sorted = tables.sortedBy { it.offset }
        for (i in 1 until sorted.size) if (sorted[i].offset < sorted[i - 1].offset + sorted[i - 1].length) return null
        fun table(tag: String) = tables.firstOrNull { it.tag == tag }
        val head = table("head") ?: return null
        val hhea = table("hhea") ?: return null
        val hmtx = table("hmtx") ?: return null
        val maxp = table("maxp") ?: return null
        val loca = table("loca") ?: return null
        val glyf = table("glyf") ?: return null
        if (head.length < 54 || hhea.length < 36 || maxp.length < 32 || u32(bytes, maxp.offset) != 0x00010000L) return null
        table("OS/2")?.let { if (it.length < 68) return null }
        val count = u16(bytes, maxp.offset + 4)
        if (count < 1) return null
        val long = s16(bytes, head.offset + 50)
        if (long != 0 && long != 1) return null
        if (loca.length < (count + 1) * (if (long == 1) 4 else 2)) return null
        val starts = IntArray(count + 1) { i -> if (long == 1) u32(bytes, loca.offset + 4 * i).let { if (it > Int.MAX_VALUE) -1 else it.toInt() } else 2 * u16(bytes, loca.offset + 2 * i) }
        for (i in 0 until count) if (starts[i] < 0 || starts[i + 1] < starts[i] || starts[i + 1] > glyf.length) return null
        val full = u16(bytes, hhea.offset + 34)
        if (full < 1 || full > count || hmtx.length < 4 * full + 2 * (count - full)) return null
        val advances = IntArray(count) { u16(bytes, hmtx.offset + 4 * minOf(it, full - 1)) }
        val bearings = IntArray(count) { if (it < full) s16(bytes, hmtx.offset + 4 * it + 2) else s16(bytes, hmtx.offset + 4 * full + 2 * (it - full)) }

        val parts = Array(count) { IntArray(0) }
        val places = Array(count) { IntArray(0) }
        for (glyph in 0 until count) {
            val from = glyf.offset + starts[glyph]
            val end = glyf.offset + starts[glyph + 1]
            if (end == from) continue
            if (end - from < 10) return null
            val contours = s16(bytes, from)
            if (contours >= 0) {
                // An outline of its own: where its contours end, and its instructions, must be there.
                if (end - from < 10 + 2 * contours + 2) return null
                continue
            }
            val found = ArrayList<Int>()
            val at = ArrayList<Int>()
            var p = from + 10
            var flags: Int
            do {
                if (p + 4 > end) return null
                flags = u16(bytes, p)
                val part = u16(bytes, p + 2)
                if (part >= count) return null
                found += part
                at += p + 2 - from
                p += 4 + (if (flags and ARGS_ARE_WORDS != 0) 4 else 2) + when {
                    flags and HAS_SCALE != 0 -> 2
                    flags and HAS_XY_SCALE != 0 -> 4
                    flags and HAS_2X2 != 0 -> 8
                    else -> 0
                }
            } while (flags and MORE_COMPONENTS != 0)
            if (flags and HAS_INSTRUCTIONS != 0) {
                if (p + 2 > end) return null
                p += 2 + u16(bytes, p)
            }
            if (p > end) return null
            parts[glyph] = found.toIntArray()
            places[glyph] = at.toIntArray()
        }
        // No glyph put together from itself, nor deeper than MAX_PARTS_DEPTH.
        val depth = IntArray(count) { -1 }
        fun depthOf(glyph: Int, path: Int): Int {
            if (path > MAX_PARTS_DEPTH) return Int.MAX_VALUE
            if (depth[glyph] >= 0) return depth[glyph]
            var most = 0
            for (part in parts[glyph]) {
                val below = depthOf(part, path + 1)
                if (below == Int.MAX_VALUE) return below
                most = maxOf(most, below + 1)
            }
            return most.also { depth[glyph] = it }
        }
        for (glyph in 0 until count) if (depthOf(glyph, 0) > MAX_PARTS_DEPTH) return null
        return Glyphs(bytes, tables, count, starts, advances, bearings, parts, places)
    }

    /**
     * Each record's place among [records] sorted, the same for records that are equal: 0 for the
     * first. Records are compared field by field, each by its bytes as unsigned numbers.
     */
    fun places(records: List<Array<ByteArray>>): IntArray {
        val order = records.indices.sortedWith { a, b -> compare(records[a], records[b]) }
        val out = IntArray(records.size)
        var place = -1
        for ((i, index) in order.withIndex()) {
            if (i == 0 || compare(records[order[i - 1]], records[index]) != 0) place++
            out[index] = place
        }
        return out
    }

    private fun compare(a: Array<ByteArray>, b: Array<ByteArray>): Int {
        for (k in 0 until minOf(a.size, b.size)) {
            val c = compare(a[k], b[k])
            if (c != 0) return c
        }
        return a.size.compareTo(b.size)
    }

    private fun compare(a: ByteArray, b: ByteArray): Int {
        for (k in 0 until minOf(a.size, b.size)) {
            val c = (a[k].toInt() and 0xFF).compareTo(b[k].toInt() and 0xFF)
            if (c != 0) return c
        }
        return a.size.compareTo(b.size)
    }

    /**
     * Where a font's codes and glyphs go. [codes]: each old code's new one (-1: it goes). [order]:
     * the old glyph each new glyph is, glyph 0 first. [glyphOf]: each old glyph's new number, -1
     * for one that goes. [byCode]: the new glyph of each new code, for a font that finds its glyphs
     * by its codes in its own table (null for the others).
     */
    class Plan(val codes: IntArray, val order: IntArray, val glyphOf: IntArray, val byCode: IntArray?)

    /**
     * The new order of a font whose codes lead to glyphs: [live] the codes that stay (0 among them or
     * not: it stays code 0, at glyph 0), [glyphOf] the glyph each code leads to, [records] each
     * live code's record but for its glyph (what it copies out as, its width), to which its glyph's
     * digest is added. The codes other than 0 are numbered 1 and up in the order of their records,
     * equal ones as one. With [identity] (a composite font whose codes are its glyphs' numbers) code
     * k is glyph k, and two codes keep a glyph each though they look the same; otherwise each code's
     * glyph comes in the order of the codes, once. Then the glyphs those are put together from, in the
     * order of their digests, each led to the first glyph that looks the same. [size] is how many
     * codes there may be (256 or 65536). Null where a code other than 0 leads to glyph 0 or past the
     * program's glyphs, or two live codes would need more than [size] codes.
     *
     * With a [pinned] code (live, other than 0), it keeps its number and the others are numbered 1
     * and up around it, skipping that number: for a font whose space is the letter at one code
     * (32), which is the same in every version of the document. Null where another code's record is
     * equal to its own, or there are too few others to fill the numbers below it.
     */
    fun plan(glyphs: Glyphs, live: Collection<Int>, size: Int, identity: Boolean, glyphOf: (Int) -> Int, pinned: Int = -1, records: (Int) -> Array<ByteArray>?): Plan? {
        val coded = live.filter { it != 0 }.distinct().sorted()
        if (coded.any { it !in 0 until size }) return null
        val glyphs0 = coded.map { glyphOf(it) }
        if (glyphs0.any { it <= 0 || it >= glyphs.count }) return null
        val withDigest = coded.mapIndexed { i, code -> (records(code) ?: return null) + glyphs.digest(glyphs0[i]) }
        // Each live code's new number.
        val newOf = newNumbers(withDigest, coded, pinned) ?: return null
        val codes = IntArray(size) { -1 }
        if (0 in live) codes[0] = 0
        coded.forEachIndexed { i, code -> codes[code] = newOf[i] }
        val newCodes = (newOf.maxOrNull() ?: 0) + 1
        if (newCodes > size) return null
        // The old glyph of each new code, the first code of the equal ones standing for them all.
        val glyphOfNew = IntArray(newCodes)
        coded.indices.forEach { glyphOfNew[newOf[it]] = glyphs0[it] }

        val order = ArrayList<Int>()
        order += 0
        val first = HashMap<String, Int>()
        val newGlyph = IntArray(glyphs.count) { -1 }
        newGlyph[0] = 0
        val byCode = IntArray(newCodes)
        for (code in 1 until newCodes) {
            val old = glyphOfNew[code]
            val key = hex(glyphs.digest(old))
            val at = if (identity) null else first[key]
            if (at != null) {
                byCode[code] = at
            } else {
                byCode[code] = order.size
                first.putIfAbsent(key, order.size)
                order += old
            }
            if (newGlyph[old] < 0) newGlyph[old] = byCode[code]
        }
        // Every old glyph of a live code leads where its code does.
        coded.forEachIndexed { i, _ -> if (newGlyph[glyphs0[i]] < 0) newGlyph[glyphs0[i]] = byCode[newOf[i]] }
        addParts(glyphs, order, first, newGlyph)
        return Plan(codes, order.toIntArray(), newGlyph, if (identity) null else byCode)
    }

    /**
     * The new number of each of the live codes [coded] (sorted, none of them 0) whose records are
     * [records]: 1 and up in the order of the records, equal ones as one. With a [pinned] code (one of
     * [coded], 1 or more) it keeps its number and the others are numbered around it, skipping that
     * number; null where another code's record is equal to its own, or there are too few others to
     * fill the numbers below it.
     */
    internal fun newNumbers(records: List<Array<ByteArray>>, coded: List<Int>, pinned: Int): IntArray? {
        val newOf = IntArray(coded.size)
        if (pinned < 0) {
            val places = places(records)
            coded.indices.forEach { newOf[it] = places[it] + 1 }
        } else {
            val at = coded.indexOf(pinned)
            if (at < 0 || pinned < 1) return null
            val others = coded.indices.filter { it != at }
            if (others.any { compare(records[it], records[at]) == 0 }) return null
            val places = places(others.map { records[it] })
            // The numbers below the pinned one must all be taken: none is left empty.
            if ((places.maxOrNull() ?: -1) + 1 < pinned - 1) return null
            newOf[at] = pinned
            others.forEachIndexed { k, i -> newOf[i] = if (places[k] + 1 < pinned) places[k] + 1 else places[k] + 2 }
        }
        return newOf
    }

    /**
     * The new order of a font whose codes don't change and find their glyphs by the program's own
     * tables ([live]: the glyphs those may lead to): glyph 0, then every live glyph and every glyph
     * they are put together from, in the order of their digests, those that look the same as one.
     */
    fun plan(glyphs: Glyphs, live: Collection<Int>): Plan? {
        if (live.any { it !in 0 until glyphs.count }) return null
        val order = ArrayList<Int>()
        order += 0
        val newGlyph = IntArray(glyphs.count) { -1 }
        newGlyph[0] = 0
        val first = HashMap<String, Int>()
        val all = withParts(glyphs, live.filter { it != 0 })
        val byDigest = java.util.TreeMap<String, Int>()
        for (glyph in all) byDigest.putIfAbsent(hex(glyphs.digest(glyph)), glyph)
        for ((key, glyph) in byDigest) {
            first[key] = order.size
            order += glyph
        }
        for (glyph in all) newGlyph[glyph] = first.getValue(hex(glyphs.digest(glyph)))
        return Plan(IntArray(0), order.toIntArray(), newGlyph, null)
    }

    /** [start] and every glyph they are put together from, glyph 0 left out. */
    private fun withParts(glyphs: Glyphs, start: Collection<Int>): Set<Int> {
        val all = LinkedHashSet<Int>()
        val pending = ArrayDeque(start)
        while (pending.isNotEmpty()) {
            val glyph = pending.removeLast()
            if (glyph == 0 || !all.add(glyph)) continue
            for (part in glyphs.parts(glyph)) pending += part
        }
        return all
    }

    /** Adds to [order] the parts of its glyphs not yet in it, by their digests, each led to the first glyph that looks the same. */
    private fun addParts(glyphs: Glyphs, order: MutableList<Int>, first: MutableMap<String, Int>, newGlyph: IntArray) {
        // The glyphs placed so far, by digest, the first of each counting.
        for ((at, glyph) in order.withIndex()) if (at > 0) first.putIfAbsent(hex(glyphs.digest(glyph)), at)
        val parts = withParts(glyphs, order.drop(1).flatMap { glyphs.parts(it).asIterable() })
        val fresh = java.util.TreeMap<String, Int>()
        for (part in parts) {
            val key = hex(glyphs.digest(part))
            if (key !in first) fresh.putIfAbsent(key, part)
        }
        for ((key, part) in fresh) {
            first[key] = order.size
            order += part
        }
        for (part in parts) if (newGlyph[part] < 0) newGlyph[part] = first.getValue(hex(glyphs.digest(part)))
    }

    /**
     * The program of [glyphs] with its glyphs in the order [plan] gives, each part led to the first
     * glyph that looks the same; null where that can't be written. Written again: glyf and loca
     * (each glyph's bytes whole, padded to four; loca's short form when it fits), hmtx with a full
     * entry for each glyph, what hhea, maxp and head say of all the glyphs (their count, widest
     * width, extremes and box, the form of loca), the cmap table (with [Plan.byCode], its one
     * subtable leading each new code to its glyph; otherwise each subtable keeping the characters
     * of the glyphs that stay, led to their new numbers), OS/2's range of characters (every one,
     * as the font's own no longer says which), post without glyph names, and the checksums. The
     * tables are listed and placed in the order of their tags (LibreOffice places them otherwise from
     * one document to the next). Everything else is as it was.
     *
     * head's box stays as it was where it is [fontBox] (the box the PDF gives the font, in its
     * thousandths of the em), to the PDF's rounding: it then says nothing the PDF doesn't, as with
     * LibreOffice 26 and cairo, which give the whole font's, and Poppler, which places glyphs by it,
     * draws them as before to the pixel. LibreOffice 24 gives the subset's, the letters only
     * redacted pages showed too: the box is then that of the glyphs written.
     */
    fun write(glyphs: Glyphs, plan: Plan, fontBox: DoubleArray? = null): ByteArray? = try {
        writing(glyphs, plan, fontBox)
    } catch (_: RuntimeException) {
        null
    }

    private fun writing(glyphs: Glyphs, plan: Plan, fontBox: DoubleArray?): ByteArray? {
        val order = plan.order
        if (order.isEmpty() || order[0] != 0 || order.any { it !in 0 until glyphs.count }) return null
        val bytes = glyphs.program
        val tables = glyphs.tables
        val count = order.size
        if (count > 0xFFFF) return null
        val firstOf = HashMap<String, Int>()
        for ((at, glyph) in order.withIndex()) if (at > 0) firstOf.putIfAbsent(hex(glyphs.digest(glyph)), at)

        // glyf and loca, and what is found of each glyph on the way.
        val written = java.io.ByteArrayOutputStream()
        val starts = IntArray(count + 1)
        var points = 0
        var contours = 0
        var compositePoints = 0
        var compositeContours = 0
        var box: IntArray? = null
        var widest = 0
        var leastLeft = Int.MAX_VALUE
        var leastRight = Int.MAX_VALUE
        var furthest = Int.MIN_VALUE
        val sizes = HashMap<Int, Pair<Int, Int>>()
        for ((at, old) in order.withIndex()) {
            starts[at] = written.size()
            val glyph = glyphs.bytes(old)
            for ((k, place) in glyphs.partPlaces[old].withIndex()) {
                val part = glyphs.parts(old)[k]
                val to = if (part == 0) 0 else firstOf[hex(glyphs.digest(part))] ?: return null
                glyph[place] = (to shr 8).toByte()
                glyph[place + 1] = to.toByte()
            }
            written.write(glyph)
            written.write(ByteArray(((glyph.size + 3) and 3.inv()) - glyph.size))
            val advance = glyphs.advance(old)
            widest = maxOf(widest, advance)
            if (glyph.isEmpty() || s16(glyph, 0) == 0) continue
            val xMin = s16(glyph, 2)
            val yMin = s16(glyph, 4)
            val xMax = s16(glyph, 6)
            val yMax = s16(glyph, 8)
            box = box?.let { intArrayOf(minOf(it[0], xMin), minOf(it[1], yMin), maxOf(it[2], xMax), maxOf(it[3], yMax)) } ?: intArrayOf(xMin, yMin, xMax, yMax)
            val bearing = glyphs.bearing(old)
            val extent = bearing + (xMax - xMin)
            leastLeft = minOf(leastLeft, bearing)
            leastRight = minOf(leastRight, advance - extent)
            furthest = maxOf(furthest, extent)
            val (p, c) = outlineSize(glyphs, old, 0, sizes) ?: return null
            if (s16(glyph, 0) > 0) {
                points = maxOf(points, p)
                contours = maxOf(contours, c)
            } else {
                compositePoints = maxOf(compositePoints, p)
                compositeContours = maxOf(compositeContours, c)
            }
        }
        starts[count] = written.size()
        val glyf = written.toByteArray()
        val short = glyf.size <= 2 * 0xFFFF
        val loca = ByteArray((count + 1) * (if (short) 2 else 4))
        for (i in 0..count) if (short) put16(loca, 2 * i, starts[i] / 2) else put32(loca, 4 * i, starts[i].toLong())

        fun table(tag: String) = glyphs.table(tag)
        fun data(t: FontForgetting.Table) = bytes.copyOfRange(t.offset, t.offset + t.length)
        val fresh = HashMap<FontForgetting.Table, ByteArray>()
        fresh[table("glyf")!!] = glyf
        fresh[table("loca")!!] = loca
        fresh[table("hmtx")!!] = ByteArray(4 * count).also { hmtx ->
            for ((at, old) in order.withIndex()) {
                put16(hmtx, 4 * at, glyphs.advance(old))
                put16(hmtx, 4 * at + 2, glyphs.bearing(old))
            }
        }
        fresh[table("hhea")!!] = data(table("hhea")!!).also { hhea ->
            put16(hhea, 10, widest)
            put16(hhea, 12, if (box == null) 0 else leastLeft)
            put16(hhea, 14, if (box == null) 0 else leastRight)
            put16(hhea, 16, if (box == null) 0 else furthest)
            put16(hhea, 34, count)
        }
        fresh[table("maxp")!!] = data(table("maxp")!!).also { maxp ->
            put16(maxp, 4, count)
            put16(maxp, 6, points)
            put16(maxp, 8, contours)
            put16(maxp, 10, compositePoints)
            put16(maxp, 12, compositeContours)
        }
        fresh[table("head")!!] = data(table("head")!!).also { head ->
            if (!isFontBox(head, fontBox)) {
                val edges = box ?: IntArray(4)
                for (k in 0 until 4) put16(head, 36 + 2 * k, edges[k])
            }
            put16(head, 50, if (short) 0 else 1)
        }
        table("OS/2")?.let { os2 ->
            fresh[os2] = data(os2).also { data ->
                for (k in 42 until 58) data[k] = 0
                put16(data, 64, 0)
                put16(data, 66, 0xFFFF)
            }
        }
        FontForgetting.postWithoutNames(bytes, tables)?.let { fresh[table("post")!!] = it }
        table("cmap")?.let { cmap ->
            val old = data(cmap)
            fresh[cmap] = (if (plan.byCode != null) codeTable(old, plan.byCode) else glyphTable(old, plan.glyphOf, count)) ?: return null
        }
        return FontForgetting.withTables(bytes, tables, fresh, byTag = true)
    }

    /**
     * Whether the box of a [head] table is [fontBox], given in thousandths of the em (corners in any
     * order), to within one of those and a unit of the font's own: writers round or cut it off.
     */
    private fun isFontBox(head: ByteArray, fontBox: DoubleArray?): Boolean {
        if (fontBox == null) return false
        val edges = IntArray(4) { s16(head, 36 + 2 * it) }
        return touched(edges, u16(head, 18), fontBox).all { it }
    }

    /**
     * Which edges (left, bottom, right, top) of [fontBox], the box a PDF gives a font in thousandths
     * of the em (corners in any order), the box [box] of glyphs, in [unitsPerEm] units to the em, reaches:
     * to within one of those thousandths and a unit of the font's own, as writers round or cut it off.
     * None where either is missing or isn't a number.
     */
    fun touched(box: IntArray?, unitsPerEm: Int, fontBox: DoubleArray?): BooleanArray {
        if (box == null || box.size != 4 || fontBox == null || fontBox.size != 4 || fontBox.any { it.isNaN() || it.isInfinite() } || unitsPerEm == 0) return BooleanArray(4)
        val scale = unitsPerEm / 1000.0
        val corners = doubleArrayOf(minOf(fontBox[0], fontBox[2]), minOf(fontBox[1], fontBox[3]), maxOf(fontBox[0], fontBox[2]), maxOf(fontBox[1], fontBox[3]))
        return BooleanArray(4) { k -> kotlin.math.abs(box[k] - corners[k] * scale) <= scale + 1 }
    }

    /**
     * Whether [written] holds the glyphs of [glyphs] as [plan] places them, read back: as many as
     * planned, each looking as the old one did (the same digest), and a cmap table whose characters
     * each lead to the glyph that looks as theirs did, those of the glyphs that went left out; with
     * [Plan.byCode], its one subtable leading each new code to the glyph planned.
     */
    fun holds(glyphs: Glyphs, plan: Plan, written: ByteArray): Boolean = try {
        holding(glyphs, plan, written)
    } catch (_: RuntimeException) {
        false
    }

    private fun holding(glyphs: Glyphs, plan: Plan, written: ByteArray): Boolean {
        val again = read(written) ?: return false
        if (again.count != plan.order.size) return false
        for ((at, old) in plan.order.withIndex()) if (!again.digest(at).contentEquals(glyphs.digest(old))) return false
        val before = glyphs.table("cmap")
        val after = again.table("cmap")
        if (before == null || after == null) return before == null && after == null
        val oldTable = glyphs.program.copyOfRange(before.offset, before.offset + before.length)
        val newTable = written.copyOfRange(after.offset, after.offset + after.length)
        val oldSubtables = subtables(oldTable) ?: return false
        val newSubtables = subtables(newTable) ?: return false
        if (plan.byCode != null) {
            val pairs = newSubtables.singleOrNull() ?: return false
            return pairs == plan.byCode.indices.filter { plan.byCode[it] > 0 }.associateWith { plan.byCode[it] }
        }
        if (oldSubtables.size != newSubtables.size) return false
        for ((old, new) in oldSubtables.zip(newSubtables)) {
            val kept = old.mapNotNull { (character, glyph) -> plan.glyphOf.getOrNull(glyph)?.takeIf { it > 0 }?.let { character to glyph } }.toMap()
            if (new.keys != kept.keys) return false
            for ((character, glyph) in kept) if (!again.digest(new.getValue(character)).contentEquals(glyphs.digest(glyph))) return false
        }
        return true
    }

    /** Each subtable of a cmap [table], in the order of its records: character → glyph; null where one isn't read. */
    private fun subtables(table: ByteArray): List<Map<Int, Int>>? {
        if (table.size < 4) return null
        val count = u16(table, 2)
        if (4 + 8 * count > table.size) return null
        return (0 until count).map { i ->
            val offset = u32(table, 8 + 8 * i)
            if (offset > table.size) return null
            (FontForgetting.cmapPairs(table, offset.toInt(), table.size) ?: return null).associate { it[0] to it[1] }
        }
    }

    /**
     * How many points and contours glyph [glyph] has, its parts' added up; null where they nest too
     * deep or come to more than maxp can say (16 bits). Each glyph's is found once ([sizes]): parts
     * put together from parts, a few at each level, would otherwise be counted again and again.
     */
    private fun outlineSize(glyphs: Glyphs, glyph: Int, depth: Int, sizes: MutableMap<Int, Pair<Int, Int>>): Pair<Int, Int>? {
        if (depth > MAX_PARTS_DEPTH) return null
        sizes[glyph]?.let { return it }
        val bytes = glyphs.bytes(glyph)
        if (bytes.isEmpty()) return 0 to 0
        val contours = s16(bytes, 0)
        if (contours >= 0) return ((if (contours == 0) 0 else u16(bytes, 10 + 2 * (contours - 1)) + 1) to contours).also { sizes[glyph] = it }
        var points = 0
        var all = 0
        for (part in glyphs.parts(glyph)) {
            val (p, c) = outlineSize(glyphs, part, depth + 1, sizes) ?: return null
            points += p
            all += c
            if (points > 0xFFFF || all > 0xFFFF) return null
        }
        return (points to all).also { sizes[glyph] = it }
    }

    /**
     * A cmap table of one (1, 0) subtable leading each code to the glyph [byCode] gives; null when
     * [old] isn't one such subtable in form 0 or 6, or the codes don't fit. The form is LibreOffice's
     * rule over the new codes: 0 where every glyph's number fits in a byte, else 6. The old one's
     * form would tell whether the whole old subset, redacted pages' letters too, had one that didn't.
     */
    private fun codeTable(old: ByteArray, byCode: IntArray): ByteArray? {
        if (old.size < 12 || u16(old, 0) != 0 || u16(old, 2) != 1 || u16(old, 4) != 1 || u16(old, 6) != 0) return null
        val at = u32(old, 8)
        if (at + 6 > old.size) return null
        val format = u16(old, at.toInt())
        if (format != 0 && format != 6) return null
        val language = u16(old, at.toInt() + 4).toLong()
        val pairs = byCode.indices.filter { byCode[it] > 0 }.map { intArrayOf(it, byCode[it]) }
        val subtable = FontForgetting.cmapSubtable(if (pairs.all { it[1] < 256 }) 0 else 6, language, pairs) ?: return null
        val again = FontForgetting.cmapPairs(subtable, 0, subtable.size) ?: return null
        if (again.size != pairs.size || again.indices.any { again[it][0] != pairs[it][0] || again[it][1] != pairs[it][1] }) return null
        val out = ByteArray(12 + subtable.size)
        put16(out, 2, 1)
        put16(out, 4, 1)
        put32(out, 8, 12)
        subtable.copyInto(out, 12)
        return out
    }

    /**
     * [old], a cmap table, each subtable keeping the characters of the glyphs [glyphOf] keeps, led
     * to their new numbers, in its own format and read back to check; null where it isn't fully
     * understood or can't be written so.
     */
    private fun glyphTable(old: ByteArray, glyphOf: IntArray, count: Int): ByteArray? {
        if (old.size < 4 || u16(old, 0) != 0) return null
        val tables = u16(old, 2)
        if (4 + 8 * tables > old.size) return null
        val written = LinkedHashMap<Long, ByteArray>()
        val records = ArrayList<LongArray>()
        for (i in 0 until tables) {
            val offset = u32(old, 8 + 8 * i)
            if (offset !in written) {
                if (offset > old.size) return null
                val at = offset.toInt()
                val pairs = FontForgetting.cmapPairs(old, at, old.size) ?: return null
                val format = u16(old, at)
                val language = if (format == 12) u32(old, at + 8) else u16(old, at + 4).toLong()
                val left = pairs.mapNotNull { (code, glyph) -> glyphOf.getOrNull(glyph)?.takeIf { it > 0 && it < count }?.let { intArrayOf(code, it) } }.sortedBy { it[0] }
                val subtable = FontForgetting.cmapSubtable(format, language, left) ?: return null
                val again = FontForgetting.cmapPairs(subtable, 0, subtable.size) ?: return null
                if (again.size != left.size || again.indices.any { again[it][0] != left[it][0] || again[it][1] != left[it][1] }) return null
                written[offset] = subtable
            }
            records += longArrayOf(u16(old, 4 + 8 * i).toLong(), u16(old, 6 + 8 * i).toLong(), offset)
        }
        val places = HashMap<Long, Int>()
        var size = 4 + 8 * tables
        for ((offset, bytes) in written) {
            places[offset] = size
            size += (bytes.size + 1) and 1.inv()
        }
        val out = ByteArray(size)
        put16(out, 2, tables)
        records.forEachIndexed { i, (platform, encoding, offset) ->
            put16(out, 4 + 8 * i, platform.toInt())
            put16(out, 6 + 8 * i, encoding.toInt())
            put32(out, 8 + 8 * i, places.getValue(offset).toLong())
        }
        for ((offset, bytes) in written) bytes.copyInto(out, places.getValue(offset))
        return out
    }

    /**
     * [string], the bytes a page shows with a font of [size] bytes a code, each code put where
     * [codes] says (code → new code, -1 for none); null when it isn't a whole number of codes or
     * a code has no new one.
     */
    fun recoded(string: ByteArray, size: Int, codes: IntArray): ByteArray? {
        if (size != 1 && size != 2 || string.size % size != 0) return null
        val out = ByteArray(string.size)
        var i = 0
        while (i < string.size) {
            val code = if (size == 1) string[i].toInt() and 0xFF else ((string[i].toInt() and 0xFF) shl 8) or (string[i + 1].toInt() and 0xFF)
            val to = codes.getOrNull(code) ?: return null
            if (to < 0 || to >= (1 shl (8 * size))) return null
            if (size == 1) {
                out[i] = to.toByte()
            } else {
                out[i] = (to shr 8).toByte()
                out[i + 1] = to.toByte()
            }
            i += size
        }
        return out
    }

    /**
     * Whether names that are one prefix and decimal digits are only the order of the codes they
     * name: [numbers], the digits' values for the codes in their order, rise, and none is over
     * [most] (real glyph numbers lie above the count of a subset's codes, so a few emoji do not
     * look ordinal by chance).
     */
    fun ordinal(numbers: List<Long>, most: Long): Boolean =
        numbers.isNotEmpty() && numbers.all { it in 0..most } && numbers.zipWithNext().all { (a, b) -> a < b }

    private val ORDINAL = Regex("(\\D*)(\\d{1,9})")

    /**
     * Whether [names], those of glyphs in the order the program holds them, are one prefix and
     * decimal digits that rise with that order and lie within [most] (see [ordinal]): names that
     * are only the old order.
     */
    fun ordinalNames(names: List<String>, most: Long): Boolean {
        var prefix: String? = null
        val numbers = ArrayList<Long>()
        for (name in names) {
            val match = ORDINAL.matchEntire(name) ?: return false
            if (prefix != null && prefix != match.groupValues[1]) return false
            prefix = match.groupValues[1]
            numbers += match.groupValues[2].toLong()
        }
        return ordinal(numbers, most)
    }

    /**
     * Six capital letters for a subset of [program], as the tag before a font's name (ABCDEF+Name):
     * from its SHA-256, so they say nothing but which program it is. cairo's are a hash of the
     * glyphs in the order it first used them, LibreOffice's count the fonts in that order.
     * Never one [dynaLab] would take for a DynaLab font by its tag (it begins DF or DLC): the hash
     * is taken again until it isn't, so the same program still always gives the same tag.
     */
    fun tag(program: ByteArray): String {
        var digest = MessageDigest.getInstance("SHA-256").digest(program)
        var letters = lettersOf(digest)
        while (letters.startsWith("DF") || letters.startsWith("DLC")) {
            digest = MessageDigest.getInstance("SHA-256").digest(digest)
            letters = lettersOf(digest)
        }
        return letters
    }

    private fun lettersOf(digest: ByteArray) = String(CharArray(6) { 'A' + ((digest[it].toInt() and 0xFF) % 26) })

    /**
     * Whether MuPDF (pdf-font.c, is_dynalab, version 1.28.2) takes a font named [name] for a DynaLab
     * font: one whose name holds HuaTian or MingLi, or begins with DF or DLC (a tag does, too: +DF, +DLC).
     * It then sets FreeType's "tricky" flag on a TrueType font, and FreeType draws its glyphs through the
     * font's own hinting instructions whatever the caller asks, so the same program under another name
     * is drawn a little differently (the edges of the letters, by up to a few thousandths of an em).
     */
    fun dynaLab(name: String): Boolean =
        "HuaTian" in name || "MingLi" in name || name.startsWith("DF") || "+DF" in name || name.startsWith("DLC") || "+DLC" in name

    /** Whether a viewer that goes by [dynaLab] draws a font named [after] as it drew one named [before]: both DynaLab or neither. */
    fun namesAlike(before: String, after: String): Boolean = dynaLab(before) == dynaLab(after)

    private fun hex(bytes: ByteArray): String {
        val out = CharArray(2 * bytes.size)
        for (i in bytes.indices) {
            out[2 * i] = HEX_DIGITS[(bytes[i].toInt() shr 4) and 0xF]
            out[2 * i + 1] = HEX_DIGITS[bytes[i].toInt() and 0xF]
        }
        return String(out)
    }

    private const val HEX_DIGITS = "0123456789abcdef"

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
    private const val HAS_INSTRUCTIONS = 0x0100
}
