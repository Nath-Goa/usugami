package io.github.nath_goa.usugami.core

import java.io.ByteArrayOutputStream

/**
 * Writing a Type 1 font program again with its glyphs in an order that depends only on the glyphs
 * left, for the app's FontRenumbering: what [FontReordering] does for TrueType programs and
 * [CffReordering] for CFF ones, for the programs a PDF keeps under /FontFile. LibreOffice writes
 * OpenType fonts with PostScript outlines so, and cairo writes copies of them (and of Type 1
 * fonts): both give a subset's glyphs, and the codes of its letters, their places in the order the
 * document first used them. A page that stays keeps its codes when a redacted one goes, so what is
 * left would spell, in that order, what the redacted page showed first.
 *
 * Two shapes are written, each only where it is understood beyond doubt, else [read], [planCoded]
 * or [planNamed] give null and the font stays as it is:
 * - a font whose codes are numbered by first use (the program's own encoding gives each glyph but
 *   .notdef one code, and the codes rise in the order the glyphs are in): the codes change, as
 *   [FontReordering] changes a TrueType font's, and each glyph's place is its new code's.
 * - a font whose codes are named by a Latin /Encoding (cairo's): the codes stay, and the glyphs come
 *   in the order of their names.
 *
 * Only a program with exactly the five subroutines every Type 1 font starts with (0 to 4: flex and
 * hint replacement, which LibreOffice writes and cairo keeps) is read: a program with more (cairo's
 * copies of a Type 1 font keep those the glyphs it ever had call) holds the old glyphs in them, and
 * dropping the unused ones safely needs a Type 1 interpreter.
 *
 * Each glyph's entry in the dictionary of glyphs is written whole, as it was, in the new order, with
 * its outline as encrypted (each outline is encrypted by itself). The font's encoding in the clear
 * text gets one line for each code that stays; the encrypted part is encrypted again, with the same
 * four bytes that mean nothing at its start, and the dictionary's size is counted again. Everything
 * else (the rest of the clear text, the subroutines, the rest of the private dictionary, what
 * follows the glyphs and the trailer of zeros) is copied as it was: it can't hold an order, for it
 * is the same wherever a glyph stood. But for the font's /UniqueID, which is left out (both of its
 * places): LibreOffice numbers the subsets it writes, in an order its document decides, so that
 * the numbers of two fonts say which of them the pages that went showed first. A viewer needs
 * none; an /XUID, or an /UniqueID written any other way, leaves the font as it is.
 */
object Type1Reordering {
    /** How many elements PDFBox's reading of all the outlines that stay, subroutines put in, may come to. */
    private const val BUDGET = 1L shl 22

    /** How deep subroutines may call each other (a program holds five). */
    private const val MAX_DEPTH = 10

    /** A Type 1 program read, with what is needed to write it again. Made by [read]. */
    class Source internal constructor(
        internal val program: ByteArray,
        internal val length1: Int,
        internal val length2: Int,
        internal val font: Type1Forgetting.Font,
        internal val encoding: Type1Forgetting.Encoding,
        /** The word that reads an outline in the encrypted part (RD, or -|). */
        internal val reader: String,
        /** What follows each outline, up to the next entry: the same everywhere. */
        internal val tail: ByteArray,
        /** What stands between two entries of the encoding in the clear text: the same everywhere. */
        internal val separator: ByteArray,
        /** Each glyph by name: its place among the glyphs. */
        private val places: Map<String, Int>,
        /** The place of the glyph each code leads to by the program's own encoding, and what [numbered] says. */
        private val glyphOf: Map<Int, Int>,
        val numbered: Boolean,
        /** The clear text up to the encoding's first line, and after its last, and the private dictionary's text up to its first subroutine's outline: each without the font's /UniqueID. */
        internal val before: ByteArray,
        internal val after: ByteArray,
        internal val head: ByteArray,
    ) {
        /** The glyphs' names, in the order the program has them. */
        val names: List<String> get() = font.glyphs.map { it.name }

        val count: Int get() = font.glyphs.size

        /** The place of the glyph named [name], -1 for none. */
        fun placeOf(name: String): Int = places[name] ?: -1

        /** The name the program's own encoding gives [code], null for none. */
        fun ownName(code: Int): String? = encoding.codes.getOrNull(code)

        /** The place of the glyph the program's own encoding gives [code], -1 for none. */
        fun ownGlyph(code: Int): Int = glyphOf[code] ?: -1

        /** The bytes of glyph [place]'s outline as the program holds them (encrypted by themselves). */
        internal fun outline(place: Int): ByteArray = font.glyphs[place].let { font.plain.copyOfRange(it.data, it.data + it.length) }
    }

    /**
     * Where a font's glyphs and codes go. [order]: the place in the old program of each new glyph,
     * .notdef first. [codes]: where the codes change, each old code's new one (-1 for one that goes),
     * else null. [ownCodes]: the code the program's own encoding gives each new glyph (.notdef none).
     */
    class Plan internal constructor(internal val order: IntArray, val codes: IntArray?, internal val ownCodes: IntArray)

    /** A program written again, and the lengths of its three parts to write beside it (/Length1, /Length2, /Length3). */
    class Written(val program: ByteArray, val length1: Int, val length2: Int, val length3: Int)

    /**
     * The Type 1 [program] (with [length1] bytes of clear text and [length2] encrypted ones) read for
     * writing again; null where it isn't fully understood: not in the wrapping of a .pfb file, one
     * dictionary of glyphs of entries written alike, no glyph named twice, .notdef among them, no
     * subroutine put together from others, the five subroutines 0 to 4 and no other, and in the
     * clear text an encoding of the font's own that is filled with .notdef first and then gives
     * each code a glyph the program has, one to a line. With the six-letter [tag] of the font's
     * subset, a program that holds it (outside its outlines) gives null too: the tag says which
     * glyphs the subset had.
     */
    fun read(program: ByteArray, length1: Int, length2: Int, tag: String? = null): Source? = try {
        reading(program, length1, length2, tag)
    } catch (_: RuntimeException) {
        null
    }

    private fun reading(program: ByteArray, length1: Int, length2: Int, tag: String?): Source? {
        val font = Type1Forgetting.parse(program, length1, length2) ?: return null
        if (font.subrs.size != 5 || font.subrNumbers != listOf(0, 1, 2, 3, 4)) return null
        // A subroutine that puts a glyph together from two others: no telling which glyphs use it.
        for ((at, length) in font.subrs) if ((Type1Forgetting.parts(Type1Forgetting.outline(font, at, length) ?: return null) ?: return null).isNotEmpty()) return null
        val plain = font.plain
        val glyphs = font.glyphs
        val places = HashMap<String, Int>()
        for ((i, glyph) in glyphs.withIndex()) if (places.put(glyph.name, i) != null) return null
        if (NOTDEF !in places) return null
        // Each entry is written here as it is read: its name, its length, the word that reads it, a space, its outline, and what stores it.
        val header = String(plain, glyphs[0].at, glyphs[0].data - glyphs[0].at, Charsets.ISO_8859_1)
        val reader = if (header.endsWith(" RD ")) "RD" else if (header.endsWith(" -| ")) "-|" else return null
        val tail = plain.copyOfRange(glyphs[0].data + glyphs[0].length, glyphs[0].end)
        for (glyph in glyphs) {
            if (String(plain, glyph.at, glyph.data - glyph.at, Charsets.ISO_8859_1) != "/${glyph.name} ${glyph.length} $reader ") return null
            if (!plain.copyOfRange(glyph.data + glyph.length, glyph.end).contentEquals(tail)) return null
        }
        // The encoding: each entry its own glyph, one to a line, the same between all of them.
        val encoding = Type1Forgetting.encoding(program, length1) ?: return null
        if (!encoding.filled || encoding.entries.isEmpty()) return null
        val coded = HashSet<Int>()
        val glyphOf = HashMap<Int, Int>()
        for (entry in encoding.entries) {
            if (entry.name == NOTDEF || !coded.add(entry.code)) return null
            glyphOf[entry.code] = places[entry.name] ?: return null
        }
        var separator = ByteArray(0)
        for (i in 1 until encoding.entries.size) {
            val between = program.copyOfRange(encoding.entries[i - 1].to, encoding.entries[i].from)
            if (between.isEmpty() || between.any { !Type1Forgetting.isSpace(it.toInt().toChar()) } || between.none { it.toInt() == '\n'.code || it.toInt() == '\r'.code }) return null
            if (i > 1 && !between.contentEquals(separator)) return null
            separator = between
        }
        if (tag != null) {
            val text = tag.toByteArray(Charsets.ISO_8859_1)
            // Outside the outlines, which are the same wherever a glyph stands.
            if (contains(program, 0, length1, text) || contains(plain, 0, glyphs[0].at, text) || contains(plain, glyphs.last().end, plain.size, text)) return null
            if (glyphs.any { tag in it.name }) return null
        }
        // Numbered by first use: every glyph but .notdef has one code, and the codes rise as the glyphs follow each other.
        val byName = encoding.entries.associate { it.name to it.code }
        val rising = glyphs.filter { it.name != NOTDEF }.map { byName[it.name] ?: -1 }
        val numbered = encoding.entries.size == glyphs.size - 1 && byName.size == encoding.entries.size && rising.first() >= 1 && rising.zipWithNext().all { (a, b) -> a < b }
        // LibreOffice numbers the subsets it writes in /UniqueID, in an order that comes from the document: it is left out (with every other font number, which none of them writes).
        val head = dropId(plain, 0, font.subrs[0][0]) ?: return null
        val before = dropId(program, 0, encoding.entries.first().from) ?: return null
        val after = dropId(program, encoding.entries.last().to, length1) ?: return null
        if (!plainOutside(font)) return null
        return Source(program, length1, length2, font, encoding, reader, tail, separator, places, glyphOf, numbered, before, after, head)
    }

    /** A font's /UniqueID entry: its number, as one a viewer needs no more than the glyphs' own names. */
    private val UNIQUE_ID = Regex("/UniqueID\\s+\\d{1,9}\\s+def\\s+")

    /** The text of [bytes] from [from] to [to] without its /UniqueID entry; null where it holds an /XUID or an /UniqueID that isn't written as an entry is. */
    private fun dropId(bytes: ByteArray, from: Int, to: Int): ByteArray? {
        val text = String(bytes, from, to - from, Charsets.ISO_8859_1)
        if ("XUID" in text) return null
        val left = text.replace(UNIQUE_ID, "")
        if ("UniqueID" in left) return null
        return left.toByteArray(Charsets.ISO_8859_1)
    }

    /** Whether the text of the encrypted part that isn't the beginning, the outlines of subroutines and glyphs or the glyphs' entries holds no number a font gets from its document. */
    private fun plainOutside(font: Type1Forgetting.Font): Boolean {
        val plain = font.plain
        val glyphs = font.glyphs
        val ranges = ArrayList<IntRange>()
        for (i in font.subrs.indices) {
            val end = font.subrs[i][0] + font.subrs[i][1]
            ranges += end until (font.subrs.getOrNull(i + 1)?.get(0) ?: font.sizeAt)
        }
        ranges += font.sizeEnd until glyphs[0].at
        ranges += glyphs.last().end until plain.size
        for (range in ranges) {
            if (range.isEmpty()) continue
            val text = String(plain, range.first, range.last - range.first + 1, Charsets.ISO_8859_1)
            if ("UniqueID" in text || "XUID" in text) return false
        }
        return true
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

    /**
     * The order of a font whose codes are numbered by first use ([Source.numbered]): [live] the codes
     * that stay (code 0 not among them), [records] each one's record but for its glyph (what it
     * copies out as, its width), to which the glyph's name is added. The codes are numbered 1 and up in
     * the order of their records ([FontReordering.newNumbers], with a [pinned] code, one that keeps its
     * number), and each glyph comes in the place of its code. Null where a code leads to no glyph by
     * the program's own encoding, no record is given, numbers can't be given as asked, the glyphs'
     * names are only the old order (one prefix and digits that rise with it), or a glyph that stays is
     * put together from others, isn't understood or, with the rest, takes more than the budget to
     * read. [check] is called between glyphs.
     */
    fun planCoded(source: Source, live: Collection<Int>, pinned: Int = -1, check: () -> Unit = {}, records: (Int) -> Array<ByteArray>?): Plan? =
        CffReordering.guarding(check) { planningCoded(source, live, pinned, it, records) }

    private fun planningCoded(source: Source, live: Collection<Int>, pinned: Int, check: () -> Unit, records: (Int) -> Array<ByteArray>?): Plan? {
        if (!source.numbered) return null
        val coded = live.distinct().sorted()
        if (coded.isEmpty() || coded.any { it !in 1..255 }) return null
        val glyphs = coded.map { source.ownGlyph(it).takeIf { place -> place >= 0 } ?: return null }
        val withName = coded.indices.map { i -> (records(coded[i]) ?: return null) + source.font.glyphs[glyphs[i]].name.toByteArray(Charsets.ISO_8859_1) }
        val newOf = FontReordering.newNumbers(withName, coded, pinned) ?: return null
        // Each new code stands for one glyph: the numbers are 1 and up with none left out.
        if (newOf.toSet().size != coded.size || newOf.any { it !in 1..coded.size }) return null
        val order = IntArray(coded.size + 1)
        order[0] = source.placeOf(NOTDEF)
        coded.indices.forEach { order[newOf[it]] = glyphs[it] }
        val codes = IntArray(256) { -1 }
        coded.indices.forEach { codes[coded[it]] = newOf[it] }
        if (!suited(source, order, check)) return null
        return Plan(order, codes, IntArray(order.size) { it })
    }

    /**
     * The order of a font whose codes stay and are named by a Latin /Encoding: [live] each code that
     * stays, the name /Encoding gives it. The glyphs come in the order of their names, .notdef first.
     * Null where a code's name isn't the one the program's own encoding gives it, is .notdef, or
     * leads to no glyph; two codes lead to one glyph; the glyphs' names are only the old order; or a
     * glyph that stays is put together from others, isn't understood or, with the rest, takes more
     * than the budget to read. [check] is called between glyphs.
     */
    fun planNamed(source: Source, live: Map<Int, String>, check: () -> Unit = {}): Plan? = CffReordering.guarding(check) { planningNamed(source, live, it) }

    private fun planningNamed(source: Source, live: Map<Int, String>, check: () -> Unit): Plan? {
        if (live.isEmpty() || live.keys.any { it !in 1..255 }) return null
        val byName = java.util.TreeMap<String, Int>()
        for ((code, name) in live) {
            if (name == NOTDEF || source.ownName(code) != name || source.placeOf(name) < 0) return null
            if (byName.put(name, code) != null) return null
        }
        val order = IntArray(byName.size + 1)
        val own = IntArray(order.size)
        order[0] = source.placeOf(NOTDEF)
        for ((i, entry) in byName.entries.withIndex()) {
            order[i + 1] = source.placeOf(entry.key)
            own[i + 1] = entry.value
        }
        if (!suited(source, order, check)) return null
        return Plan(order, null, own)
    }

    /** Whether the glyphs [order] holds may be written again: their names aren't the old order, none is put together from others, and PDFBox's reading of them stays within the budget. */
    private fun suited(source: Source, order: IntArray, check: () -> Unit): Boolean {
        if (FontReordering.ordinalNames((1 until order.size).map { order[it] }.sorted().map { source.font.glyphs[it].name }, source.count.toLong())) return false
        val font = source.font
        val subrs = font.subrs.map { (at, length) -> Type1Forgetting.outline(font, at, length) ?: return false }
        val budget = longArrayOf(BUDGET)
        for (place in order) {
            check()
            val glyph = font.glyphs[place]
            val outline = Type1Forgetting.outline(font, glyph.data, glyph.length) ?: return false
            if ((Type1Forgetting.parts(outline) ?: return false).isNotEmpty()) return false
            if (!fits(outline, subrs, budget)) return false
        }
        return true
    }

    private class Over : RuntimeException(null, null, false, false)

    /**
     * Whether PDFBox's reading of [outline] stays within [budget] elements: it makes a list of the
     * numbers and operators, and where the number right before a callsubr names one of [subrs] puts
     * that subroutine's own list in, without a limit of its own.
     */
    private fun fits(outline: ByteArray, subrs: List<ByteArray>, budget: LongArray): Boolean {
        var list = IntArray(64)
        var size = 0
        fun add(value: Int) {
            if (--budget[0] < 0) throw Over()
            if (size == list.size) list = list.copyOf(2 * size)
            list[size++] = value
        }

        fun run(bytes: ByteArray, depth: Int) {
            if (depth > MAX_DEPTH) throw Over()
            var at = 0
            while (at < bytes.size) {
                val b0 = bytes[at++].toInt() and 0xFF
                when {
                    b0 == CALLSUBR -> {
                        if (size == 0) throw Over()
                        val operand = list[--size]
                        if (operand in subrs.indices) {
                            run(subrs[operand], depth + 1)
                            if (size > 0 && list[size - 1] == OPERATOR + RETURN) size--
                        }
                    }
                    b0 == ESCAPE -> {
                        if (at >= bytes.size) throw Over()
                        add(OPERATOR + 32 + (bytes[at++].toInt() and 0xFF))
                    }
                    b0 < 32 -> add(OPERATOR + b0)
                    b0 <= 246 -> add(b0 - 139)
                    b0 <= 250 -> {
                        if (at >= bytes.size) throw Over()
                        add((b0 - 247) * 256 + (bytes[at++].toInt() and 0xFF) + 108)
                    }
                    b0 <= 254 -> {
                        if (at >= bytes.size) throw Over()
                        add(-(b0 - 251) * 256 - (bytes[at++].toInt() and 0xFF) - 108)
                    }
                    else -> {
                        if (at + 4 > bytes.size) throw Over()
                        var value = 0
                        repeat(4) { value = (value shl 8) or (bytes[at++].toInt() and 0xFF) }
                        // A number that would look like an operator in the list is none that names a subroutine either.
                        add(if (value < OPERATOR + 1000) OPERATOR + 1000 else value)
                    }
                }
            }
        }
        return try {
            run(outline, 0)
            true
        } catch (_: Over) {
            false
        }
    }

    // ---- Writing ----

    /**
     * The program of [source] with its glyphs in the order [plan] gives and its encoding listing
     * the codes that stay, made as the object's description says; null where that can't be written.
     * Read back by [holds].
     */
    fun write(source: Source, plan: Plan): Written? = try {
        writing(source, plan)
    } catch (_: RuntimeException) {
        null
    }

    private fun writing(source: Source, plan: Plan): Written? {
        val font = source.font
        val plain = font.plain
        val glyphs = font.glyphs
        if (plan.order.isEmpty() || plan.order[0] != source.placeOf(NOTDEF) || plan.order.toSet().size != plan.order.size || plan.order.any { it !in glyphs.indices }) return null
        val text = ByteArrayOutputStream(plain.size)
        // Up to the dictionary's size, which counts the glyphs again; then each entry as it was, in the new order.
        text.write(source.head)
        val headEnd = font.subrs[0][0]
        text.write(plain, headEnd, font.sizeAt - headEnd)
        text.write(plan.order.size.toString().toByteArray(Charsets.ISO_8859_1))
        text.write(plain, font.sizeEnd, glyphs[0].at - font.sizeEnd)
        for (place in plan.order) {
            val glyph = glyphs[place]
            text.write("/${glyph.name} ${glyph.length} ${source.reader} ".toByteArray(Charsets.ISO_8859_1))
            text.write(plain, glyph.data, glyph.length)
            text.write(source.tail)
        }
        val after = glyphs.last().end
        text.write(plain, after, plain.size - after)
        val cipher = Type1Forgetting.sealed(text.toByteArray())

        // The clear text with one line to each code that stays, in the order of the codes.
        val lines = (1 until plan.order.size).map { plan.ownCodes[it] to glyphs[plan.order[it]].name }.sortedBy { it.first }
        if (lines.map { it.first }.toSet().size != lines.size || lines.any { it.first !in 1..255 }) return null
        val entries = source.encoding.entries
        val clear = ByteArrayOutputStream(source.length1)
        clear.write(source.before)
        for ((i, line) in lines.withIndex()) {
            if (i > 0) clear.write(source.separator)
            clear.write("dup ${line.first} /${line.second} put".toByteArray(Charsets.ISO_8859_1))
        }
        clear.write(source.after)
        val head = clear.toByteArray()
        val length3 = source.program.size - source.length1 - source.length2
        val out = ByteArray(head.size + cipher.size + length3)
        head.copyInto(out, 0)
        cipher.copyInto(out, head.size)
        source.program.copyInto(out, head.size + cipher.size, source.length1 + source.length2, source.program.size)
        return Written(out, head.size, cipher.size, length3)
    }

    /**
     * Whether [written] holds the glyphs of [source] as [plan] places them, read back: the names in
     * the order planned, each outline as it was, byte for byte, the five subroutines, the dictionary's
     * size and everything of the encrypted part that isn't a glyph's entry as they were, the clear
     * text but for the lines of the encoding as it was, the encoding giving exactly the codes and
     * glyphs planned, and the trailer as it was.
     */
    fun holds(source: Source, plan: Plan, written: Written): Boolean = try {
        holding(source, plan, written)
    } catch (_: RuntimeException) {
        false
    }

    private fun holding(source: Source, plan: Plan, written: Written): Boolean {
        val again = read(written.program, written.length1, written.length2) ?: return false
        val font = source.font
        val glyphs = font.glyphs
        val now = again.font
        if (now.glyphs.size != plan.order.size || now.lead != font.lead || now.size != plan.order.size) return false
        for ((i, place) in plan.order.withIndex()) {
            val before = glyphs[place]
            val after = now.glyphs[i]
            if (before.name != after.name || !source.outline(place).contentEquals(again.outline(i))) return false
        }
        if (now.subrs.size != font.subrs.size) return false
        for (i in font.subrs.indices) {
            val (at, length) = font.subrs[i]
            val (nowAt, nowLength) = now.subrs[i]
            if (length != nowLength || !font.plain.copyOfRange(at, at + length).contentEquals(now.plain.copyOfRange(nowAt, nowAt + nowLength))) return false
        }
        // The encrypted part around the glyphs: before the dictionary's size, up to the first entry, and after the last.
        val headEnd = font.subrs[0][0]
        if (!(source.head + font.plain.copyOfRange(headEnd, font.sizeAt)).contentEquals(now.plain.copyOfRange(0, now.sizeAt))) return false
        if (!font.plain.copyOfRange(font.sizeEnd, glyphs[0].at).contentEquals(now.plain.copyOfRange(now.sizeEnd, now.glyphs[0].at))) return false
        if (!font.plain.copyOfRange(glyphs.last().end, font.plain.size).contentEquals(now.plain.copyOfRange(now.glyphs.last().end, now.plain.size))) return false
        // The clear text but for the encoding's lines, and the trailer.
        val entries = again.encoding.entries
        if (!source.before.contentEquals(written.program.copyOfRange(0, entries.first().from))) return false
        if (!source.after.contentEquals(written.program.copyOfRange(entries.last().to, written.length1))) return false
        if (!source.program.copyOfRange(source.length1 + source.length2, source.program.size).contentEquals(written.program.copyOfRange(written.length1 + written.length2, written.program.size))) return false
        // The encoding gives exactly the codes and glyphs planned.
        val planned = (1 until plan.order.size).associate { plan.ownCodes[it] to glyphs[plan.order[it]].name }
        return entries.associate { it.code to it.name } == planned && entries.size == planned.size && entries.map { it.code } == entries.map { it.code }.sorted()
    }

    private const val NOTDEF = ".notdef"

    // The operators of outlines that PDFBox's reading tells apart here, and how it keeps them in a list of numbers.
    private const val CALLSUBR = 10
    private const val RETURN = 11
    private const val ESCAPE = 12
    private const val OPERATOR = Int.MIN_VALUE
}
