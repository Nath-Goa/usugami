package io.github.nath_goa.usugami.core.font

import java.io.ByteArrayOutputStream

/**
 * Making a Type 1 font program forget glyphs: what [FontForgetting] does for TrueType programs,
 * for the programs a PDF keeps under /FontFile. Such a program is three parts one after the
 * other, whose lengths the PDF gives: clear text (/Length1), which names the font and gives its
 * encoding; the encrypted part (/Length2), which holds the glyphs; and a trailer of zeros
 * (/Length3). The app's FontCleanup finds which glyphs the pages that stay show and calls
 * [dropGlyphs].
 *
 * Nothing in a Type 1 program is found by its place, so a glyph is taken out whole, with its
 * name, and the program gets shorter. A page that stays must look exactly as before, so whatever
 * isn't fully understood here gives null, and the program is then left as it was.
 */
object Type1Forgetting {
    /**
     * What a Type 1 program says of its glyphs: the [names] of all it has, in its order, and its
     * own encoding in [codes], for each of the 256 codes the name of its glyph, null for a code
     * without one (StandardEncoding, when the program names that, is spelled out). [codes] is null
     * when the encoding is written in a way that isn't read here.
     */
    class Info(val names: List<String>, val codes: Array<String?>?)

    /**
     * A [program] with glyphs taken out, and the lengths of its three parts to write beside it
     * (/Length1, /Length2, /Length3). [namesHidden] says the clear text no longer names a glyph
     * taken out: false when the encoding there is written in a way that isn't read here and still
     * names one.
     */
    class Cut(val program: ByteArray, val length1: Int, val length2: Int, val length3: Int, val namesHidden: Boolean)

    /** What the Type 1 [program], with [length1] bytes of clear text and [length2] encrypted ones, says of its glyphs; null when it isn't fully understood. */
    fun read(program: ByteArray, length1: Int, length2: Int): Info? = try {
        parse(program, length1, length2)?.let { font -> Info(font.glyphs.map { it.name }, encoding(program, length1)?.codes) }
    } catch (_: RuntimeException) {
        // Damaged beyond what the checks catch.
        null
    }

    /**
     * The Type 1 [program] (with [length1] bytes of clear text and [length2] encrypted ones)
     * without the glyphs [drop] says to drop, or null when the program isn't fully understood.
     * [needed] are the names of the glyphs that must stay: with them stay .notdef and the glyphs
     * they are put together from (an accented letter may be drawn as two other glyphs, named by
     * their codes in StandardEncoding). A needed glyph whose outline can't be read gives null.
     *
     * A dropped glyph's entry leaves the font's dictionary of glyphs, name and outline, and the
     * dictionary's size is counted again. In the clear text, the entries of the font's own
     * encoding that name a dropped glyph go too (or name .notdef instead, where the encoding isn't
     * first filled with that name by a loop). Everything else is as it was, byte for byte:
     * the glyphs that stay, the subroutines (which may still hold pieces only dropped glyphs
     * used), the rest of the clear text and the trailer. The encrypted part is encrypted again,
     * and written as bytes even where it was written as hex digits.
     *
     * A program in the wrapping of a .pfb file (parts with headers of their own) isn't read. The
     * [Cut]'s program is [program] itself when nothing is dropped.
     */
    fun dropGlyphs(program: ByteArray, length1: Int, length2: Int, needed: Collection<String>, drop: (String) -> Boolean): Cut? = try {
        dropped(program, length1, length2, needed, drop)
    } catch (_: RuntimeException) {
        // Damaged beyond what the checks catch.
        null
    }

    /**
     * The encrypted part for the decrypted [plain] (its four leading bytes included), written as bytes:
     * they mustn't look like hex digits, nor start with a space. Four zeros lead the text then (they
     * mean nothing).
     */
    internal fun sealed(plain: ByteArray): ByteArray {
        val cipher = encrypt(plain, 55665)
        if ((0 until 4).all { isHex(cipher[it].toInt() and 0xFF) } || isSpace(cipher[0].toInt().toChar())) return encrypt(plain.copyOf().also { it.fill(0, 0, 4) }, 55665)
        return cipher
    }

    // ---- Reading ----

    /** A glyph's entry in the dictionary of glyphs: from [at] (its name) to [end] (the next entry), with [length] bytes of outline at [data]. */
    internal class Glyph(val name: String, val at: Int, val end: Int, val data: Int, val length: Int)

    /**
     * The encrypted part, read: its bytes decrypted ([plain], the four leading bytes that mean
     * nothing included), the glyphs, where the dictionary's size is written ([sizeAt] to
     * [sizeEnd]), how many bytes that mean nothing lead each outline ([lead], -1 when outlines
     * aren't encrypted), and the subroutines' outlines ([subrs]: where and how long, and the number each is given in the program, [subrNumbers]).
     */
    internal class Font(val plain: ByteArray, val glyphs: List<Glyph>, val size: Int, val sizeAt: Int, val sizeEnd: Int, val lead: Int, val subrs: List<IntArray>, val subrNumbers: List<Int>)

    /** The PostScript tokens of [b] from [at] to [end], one at a time: [kind], and where it is ([from] to [to]). */
    internal class Tokens(val b: ByteArray, var at: Int, val end: Int) {
        var kind = 0
        var from = 0
        var to = 0

        fun text(): String = String(b, from, to - from, Charsets.ISO_8859_1)

        /** The token as a whole number, or null when it is none. */
        fun number(): Int? = if (kind == WORD && to - from <= 9) text().toIntOrNull() else null

        /** Reads the next token; false at the end, or at something that is no token. */
        fun next(): Boolean {
            while (at < end) {
                val c = b[at].toInt().toChar()
                if (isSpace(c)) {
                    at++
                } else if (c == '%') {
                    while (at < end && b[at].toInt() != '\n'.code && b[at].toInt() != '\r'.code) at++
                } else {
                    break
                }
            }
            if (at >= end) return false
            from = at
            val c = b[at].toInt().toChar()
            when (c) {
                '{', '}', '[', ']' -> {
                    kind = if (c == '{') OPEN else if (c == '}') CLOSE else OTHER
                    at++
                }
                '(' -> {
                    // A string: brackets within it pair up, a backslash takes the next byte with it.
                    var depth = 0
                    do {
                        if (at >= end) return false
                        when (b[at++].toInt().toChar()) {
                            '\\' -> at++
                            '(' -> depth++
                            ')' -> depth--
                        }
                    } while (depth > 0)
                    if (at > end) return false
                    kind = OTHER
                }
                '<', '>' -> {
                    if (at + 1 < end && b[at + 1] == b[at]) {
                        at += 2
                    } else if (c == '<') {
                        while (at < end && b[at].toInt() != '>'.code) at++
                        if (at >= end) return false
                        at++
                    } else {
                        return false
                    }
                    kind = OTHER
                }
                ')' -> return false
                else -> {
                    // A name (with its slash) or a word: up to the next space or delimiter.
                    kind = if (c == '/') NAME else WORD
                    at++
                    if (c == '/' && at < end && b[at].toInt() == '/'.code) at++
                    while (at < end && !isSpace(b[at].toInt().toChar()) && b[at].toInt().toChar() !in "()<>[]{}/%") at++
                }
            }
            to = at
            return true
        }
    }

    internal fun isSpace(c: Char) = c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000C' || c == '\u0000'

    internal fun isHex(c: Int) = c in '0'.code..'9'.code || c in 'a'.code..'f'.code || c in 'A'.code..'F'.code

    /** What eexec and the outlines are encrypted with: each byte mixed with a key that the bytes before it turn. */
    internal fun decrypt(b: ByteArray, from: Int, to: Int, key: Int): ByteArray {
        var r = key
        return ByteArray(to - from) { i ->
            val c = b[from + i].toInt() and 0xFF
            val plain = c xor (r shr 8)
            r = ((c + r) * 52845 + 22719) and 0xFFFF
            plain.toByte()
        }
    }

    internal fun encrypt(b: ByteArray, key: Int): ByteArray {
        var r = key
        return ByteArray(b.size) { i ->
            val c = (b[i].toInt() and 0xFF) xor (r shr 8)
            r = ((c + r) * 52845 + 22719) and 0xFFFF
            c.toByte()
        }
    }

    internal fun parse(program: ByteArray, length1: Int, length2: Int): Font? {
        if (length1 < 6 || length2 < 4 || length1.toLong() + length2 > program.size) return null
        // The parts of a .pfb file each start with a header (128, then the part's kind): not read.
        if (program[0].toInt() and 0xFF == 0x80) return null
        // The clear text ends by handing over to the encrypted part: eexec, then one line break or space.
        var at = length1
        while (at > 0 && isSpace(program[at - 1].toInt().toChar())) at--
        if (at == length1 || at < 5 || String(program, at - 5, 5, Charsets.ISO_8859_1) != "eexec") return null

        // The encrypted part: bytes, or (when its first four are hex digits) hex digits and spaces.
        val end = length1 + length2
        val cipher: ByteArray
        if ((0 until 4).all { isHex(program[length1 + it].toInt() and 0xFF) }) {
            val bytes = ByteArrayOutputStream()
            var high = -1
            for (i in length1 until end) {
                val c = program[i].toInt() and 0xFF
                if (isSpace(c.toChar())) continue
                if (!isHex(c)) return null
                val digit = Character.digit(c, 16)
                if (high < 0) {
                    high = digit
                } else {
                    bytes.write(high * 16 + digit)
                    high = -1
                }
            }
            if (high >= 0) return null
            cipher = bytes.toByteArray()
        } else {
            // Bytes never start with a space: a reader would skip it, another wouldn't.
            if (isSpace(program[length1].toInt().toChar())) return null
            cipher = program.copyOfRange(length1, end)
        }
        if (cipher.size < 4) return null
        val plain = decrypt(cipher, 0, cipher.size, 55665)

        // Through the decrypted text, token by token, over the outlines: each is so many bytes after the word that reads them.
        val tokens = Tokens(plain, 4, plain.size)
        val readers = hashSetOf("RD", "-|")
        val subrs = ArrayList<IntArray>()
        val subrNumbers = ArrayList<Int>()
        var glyphs: ArrayList<Glyph>? = null
        var size = 0
        var sizeAt = 0
        var sizeEnd = 0
        var lead = 4
        var before: Int? = null
        var earlier: Int? = null
        while (tokens.next()) {
            val number = before
            val index = earlier
            earlier = before
            before = tokens.number()
            if (tokens.kind == WORD) {
                val word = tokens.text()
                if (word == "closefile") break
                if (word in readers) {
                    // A subroutine's outline.
                    if (number == null || number < 0 || tokens.to + 1L + number > plain.size) return null
                    subrs += intArrayOf(tokens.to + 1, number)
                    subrNumbers += index ?: -1
                    tokens.at = tokens.to + 1 + number
                }
                continue
            }
            if (tokens.kind != NAME) continue
            val name = tokens.text()
            val mark = tokens.at
            if (!tokens.next()) break
            if (tokens.kind == OPEN) {
                // A procedure given a name: one that reads a string off the file is the font's word for reading an outline.
                var depth = 1
                var reads = false
                while (depth > 0) {
                    if (!tokens.next()) return null
                    if (tokens.kind == OPEN) depth++ else if (tokens.kind == CLOSE) depth-- else if (tokens.kind == WORD && tokens.text() == "readstring") reads = true
                }
                if (reads) readers += name.substring(1)
                before = null
                earlier = null
            } else if (name == "/lenIV") {
                lead = tokens.number() ?: return null
                if (lead < -1 || lead > 64) return null
                before = null
                earlier = null
            } else if (name == "/CharStrings") {
                // One dictionary of glyphs: a font with two (one for printers of low resolution) isn't read.
                if (glyphs != null) return null
                size = tokens.number() ?: return null
                sizeAt = tokens.from
                sizeEnd = tokens.to
                // "dict dup begin", then an entry for each glyph: its name, how many bytes, the word that reads them, the bytes, a word or two that store them.
                var words = 0
                while (true) {
                    if (!tokens.next()) return null
                    if (tokens.kind == NAME) break
                    if (tokens.kind != WORD || ++words > 4 || tokens.text() in readers) return null
                }
                val found = ArrayList<Glyph>()
                while (tokens.kind == NAME) {
                    val start = tokens.from
                    val glyph = tokens.text().substring(1)
                    if (!tokens.next()) return null
                    val length = tokens.number() ?: return null
                    if (!tokens.next() || tokens.kind != WORD || tokens.text() !in readers) return null
                    val data = tokens.to + 1
                    if (length < 0 || data.toLong() + length > plain.size) return null
                    tokens.at = data + length
                    words = 0
                    while (true) {
                        if (!tokens.next()) return null
                        if (tokens.kind == NAME || (tokens.kind == WORD && tokens.text() == "end")) break
                        if (tokens.kind != WORD || ++words > 4 || tokens.text() in readers) return null
                    }
                    found += Glyph(glyph, start, tokens.from, data, length)
                }
                glyphs = found
                before = null
                earlier = null
            } else {
                // Some other entry: its value is looked at as a token of its own.
                tokens.at = mark
            }
        }
        if (glyphs == null || glyphs.isEmpty()) return null
        return Font(plain, glyphs, size, sizeAt, sizeEnd, lead, subrs, subrNumbers)
    }

    /**
     * The font's own encoding as the clear text gives it: its [codes], and where each entry of a
     * list of the font's own stands (code, name, from, to). [filled] says the list is first filled
     * with .notdef by a loop, so that a code without an entry still has a name.
     */
    internal class Encoding(val codes: Array<String?>, val entries: List<Entry>, val filled: Boolean)

    internal class Entry(val code: Int, val name: String, val from: Int, val to: Int)

    /** The encoding the clear text of [program] gives, or null when it is written in a way that isn't read here. */
    internal fun encoding(program: ByteArray, length1: Int): Encoding? {
        val tokens = Tokens(program, 0, length1)
        var found: Encoding? = null
        while (tokens.next()) {
            if (tokens.kind != NAME || tokens.text() != "/Encoding") continue
            // Given twice: no telling which holds.
            if (found != null) return null
            if (!tokens.next()) return null
            if (tokens.kind == WORD && tokens.text() == "StandardEncoding") {
                if (!tokens.next() || tokens.text() != "def") return null
                found = Encoding(Array(256) { PostScriptNames.standardName(it) }, emptyList(), true)
                continue
            }
            // "256 array", perhaps a loop that fills it with .notdef, then "dup code /name put" for each code, up to "def".
            if (tokens.number() != 256 || !tokens.next() || tokens.text() != "array") return null
            val codes = arrayOfNulls<String>(256)
            val entries = ArrayList<Entry>()
            var filled = false
            while (true) {
                if (!tokens.next()) return null
                if (tokens.kind == OPEN) {
                    if (entries.isEmpty()) filled = true
                    var depth = 1
                    while (depth > 0) {
                        if (!tokens.next()) return null
                        if (tokens.kind == OPEN) depth++ else if (tokens.kind == CLOSE) depth--
                    }
                    continue
                }
                if (tokens.kind == NAME) return null
                if (tokens.kind != WORD) continue
                val word = tokens.text()
                if (word == "def") break
                if (word != "dup") continue
                val from = tokens.from
                if (!tokens.next()) return null
                val code = tokens.number() ?: return null
                if (code !in 0..255 || !tokens.next() || tokens.kind != NAME) return null
                val name = tokens.text().substring(1)
                if (!tokens.next() || tokens.kind != WORD || tokens.text() != "put") return null
                entries += Entry(code, name, from, tokens.to)
                codes[code] = name.takeIf { it != ".notdef" }
            }
            found = Encoding(codes, entries, filled)
        }
        return found
    }

    /**
     * The StandardEncoding codes of the two glyphs the [outline] is put together from (the numbers
     * right before its seac operator): none for a glyph of its own, null when the outline can't be
     * read or the numbers aren't written out.
     */
    internal fun parts(outline: ByteArray): IntArray? {
        var found = IntArray(0)
        // The last two numbers, and how many came since the last operator.
        var first = 0
        var second = 0
        var numbers = 0
        var at = 0
        while (at < outline.size) {
            val b0 = outline[at].toInt() and 0xFF
            if (b0 >= 32) {
                val length = if (b0 <= 246) 1 else if (b0 <= 254) 2 else 5
                if (at + length > outline.size) return null
                first = second
                second = when {
                    b0 <= 246 -> b0 - 139
                    b0 <= 250 -> (b0 - 247) * 256 + (outline[at + 1].toInt() and 0xFF) + 108
                    b0 <= 254 -> -(b0 - 251) * 256 - (outline[at + 1].toInt() and 0xFF) - 108
                    else -> (1..4).fold(0) { value, i -> (value shl 8) or (outline[at + i].toInt() and 0xFF) }
                }
                numbers++
                at += length
                continue
            }
            if (b0 == 12) {
                if (at + 2 > outline.size) return null
                if (outline[at + 1].toInt() == SEAC) {
                    if (numbers < 2 || first !in 0..255 || second !in 0..255) return null
                    found += intArrayOf(first, second)
                }
                at++
            }
            at++
            numbers = 0
        }
        return found
    }

    /** The outline of [length] bytes at [at], decrypted and without its leading bytes; null when it is shorter than those. */
    internal fun outline(font: Font, at: Int, length: Int): ByteArray? {
        if (font.lead < 0) return font.plain.copyOfRange(at, at + length)
        if (length < font.lead) return null
        return decrypt(font.plain, at, at + length, 4330).let { it.copyOfRange(font.lead, it.size) }
    }

    // ---- Dropping ----

    private fun dropped(program: ByteArray, length1: Int, length2: Int, needed: Collection<String>, drop: (String) -> Boolean): Cut? {
        val font = parse(program, length1, length2) ?: return null
        val length3 = program.size - length1 - length2
        // A subroutine that puts a glyph together from two others: no telling which glyphs use it.
        for ((at, length) in font.subrs) if ((parts(outline(font, at, length) ?: return null) ?: return null).isNotEmpty()) return null

        // The glyphs a kept glyph is put together from are kept too; so is .notdef, shown for a code without a glyph.
        val named = font.glyphs.groupBy { it.name }
        val kept = HashSet<String>()
        val pending = ArrayDeque<String>()
        pending += ".notdef"
        pending += needed
        while (pending.isNotEmpty()) {
            val name = pending.removeLast()
            if (!kept.add(name)) continue
            for (glyph in named[name].orEmpty()) {
                val codes = parts(outline(font, glyph.data, glyph.length) ?: return null) ?: return null
                for (code in codes) pending += PostScriptNames.standardName(code) ?: return null
            }
        }
        val gone = font.glyphs.filter { it.name !in kept && drop(it.name) }
        if (gone.isEmpty()) return Cut(program, length1, length2, length3, namesHidden = true)
        val names = gone.mapTo(HashSet()) { it.name }

        // The encrypted part without their entries, and with the dictionary's size counted again.
        val plain = ByteArrayOutputStream(font.plain.size)
        plain.write(font.plain, 0, font.sizeAt)
        plain.write(maxOf(font.size - gone.size, font.glyphs.size - gone.size).toString().toByteArray(Charsets.ISO_8859_1))
        var at = font.sizeEnd
        for (glyph in gone) {
            plain.write(font.plain, at, glyph.at - at)
            at = glyph.end
        }
        plain.write(font.plain, at, font.plain.size - at)
        val cipher = sealed(plain.toByteArray())

        // The clear text without the encoding's entries for them.
        val clear = ByteArrayOutputStream(length1)
        at = 0
        val encoding = encoding(program, length1)
        for (entry in encoding?.entries.orEmpty()) {
            if (entry.name !in names) continue
            clear.write(program, at, entry.from - at)
            at = entry.to
            if (!encoding!!.filled) {
                // Nothing filled the list first: the code keeps an entry, for the glyph shown where one is missing.
                clear.write("dup ${entry.code} /.notdef put".toByteArray(Charsets.ISO_8859_1))
                continue
            }
            // With the entry goes the space after it, up to the end of its line.
            while (at < length1 && (program[at].toInt() == ' '.code || program[at].toInt() == '\t'.code)) at++
            if (at < length1 && program[at].toInt() == '\r'.code) at++
            if (at < length1 && program[at].toInt() == '\n'.code) at++
        }
        clear.write(program, at, length1 - at)
        val text = clear.toByteArray()
        // Whether the clear text still names one of them.
        var hidden = true
        val tokens = Tokens(text, 0, text.size)
        while (tokens.next()) if (tokens.kind == NAME && tokens.text().substring(1) in names) hidden = false

        val out = ByteArray(text.size + cipher.size + length3)
        text.copyInto(out, 0)
        cipher.copyInto(out, text.size)
        program.copyInto(out, text.size + cipher.size, length1 + length2, program.size)
        // Read back: the glyphs left, each with the outline it had, in the order they were in.
        val again = parse(out, text.size, cipher.size) ?: return null
        val left = font.glyphs.filter { it.name !in names }
        if (again.glyphs.size != left.size || again.lead != font.lead || again.subrs.size != font.subrs.size) return null
        for (i in left.indices) {
            val before = left[i]
            val after = again.glyphs[i]
            if (before.name != after.name || before.length != after.length) return null
            for (k in 0 until before.length) if (font.plain[before.data + k] != again.plain[after.data + k]) return null
        }
        return Cut(out, text.size, cipher.size, length3, hidden)
    }

    // Kinds of tokens.
    internal const val WORD = 1
    internal const val NAME = 2
    internal const val OPEN = 3
    internal const val CLOSE = 4
    internal const val OTHER = 5

    /** The second byte of the operator that puts a glyph together from two others. */
    private const val SEAC = 6
}
