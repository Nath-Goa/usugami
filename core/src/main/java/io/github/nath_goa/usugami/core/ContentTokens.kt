package io.github.nath_goa.usugami.core

/**
 * A content stream read as its operators with their operands, as the web app's redact/content.js
 * reads them, for finding which codes pages show with which font (the app's FontCleanup). It never
 * stops early: anything it can't read is skipped a byte at a time, and what it then gives is
 * checked operator by operator by its caller. PDFBox's own parser is not used for this because
 * it stops quietly at a stray control byte and drops what it can't read inside an array, so a page
 * might seem to show less text than a viewer draws.
 */
object ContentTokens {
    /**
     * A name operand, such as /F1: its bytes, #xx escapes undone, and where it is written in what was
     * read: from its slash up to [to], just after its last byte.
     */
    class Name(val bytes: ByteArray, val from: Int = -1, val to: Int = -1)

    /**
     * A string operand's bytes, and where it is written in what was read: from its first byte, the
     * ( or <, up to [to], just after its last. [sure]: every viewer reads it as these bytes, so it
     * may be written again in another form in its place. So is a string that ends, and that is, in
     * hex, only digits, an even number of them, with spaces between; or, as a literal string, has no
     * carriage return of its own (the format reads it as a line feed, this as it is), no octal
     * escape past \377 (viewers keep different bits of it), no backslash at a line's end followed by
     * another line's end (PDFBox skips them all, the others one), and no ) inside it followed by a
     * line's end and then / or > (PDFBox ends the string there, taking it for a string not closed).
     */
    class Str(val bytes: ByteArray, val from: Int = -1, val to: Int = -1, val sure: Boolean = false)

    /**
     * An operator and its operands: numbers (Double), [Name]s, [Str]ings, booleans, null, arrays
     * (List) and dictionaries (Map, by the key's bytes as Latin-1 text). An inline image is one
     * operator "BI" whose operand is its dictionary, or that has none when the image doesn't end.
     */
    class Operation(val op: String, val args: List<Any?>)

    private val WHITE = BooleanArray(256).also { for (c in intArrayOf(0, 9, 10, 12, 13, 32)) it[c] = true }

    /** What a hex string may hold between its digits for every viewer to skip it: white space but the null byte, which some don't. */
    private val HEX_SPACE = BooleanArray(256).also { for (c in intArrayOf(9, 10, 12, 13, 32)) it[c] = true }
    private val DELIM = BooleanArray(256).also { for (c in "()<>[]{}/%") it[c.code] = true }
    private val NUMERIC = BooleanArray(256).also { for (c in "+-.0123456789") it[c.code] = true }

    /** The most operands kept for one operator; more are damage, which the operator's check then finds. */
    private const val MAX_OPERANDS = 10_000
    private const val MAX_NESTING = 64

    private class Open(val dict: Boolean) {
        val items = ArrayList<Any?>()
    }

    /** The operators of [bytes], in order. */
    fun read(bytes: ByteArray): List<Operation> = read(bytes, 0, bytes.size)

    /**
     * Gives [visit] the operators of [bytes], in order, without keeping them: a large drawing's
     * operators together take many times the room of its content.
     */
    fun each(bytes: ByteArray, visit: (Operation) -> Unit) = each(bytes, 0, bytes.size, visit)

    private fun read(bytes: ByteArray, from: Int, n: Int): List<Operation> = ArrayList<Operation>().also { ops -> each(bytes, from, n) { ops += it } }

    private fun each(bytes: ByteArray, from: Int, n: Int, visit: (Operation) -> Unit) {
        var args = ArrayList<Any?>()
        val stack = ArrayList<Open>()
        fun push(value: Any?) {
            if (stack.isNotEmpty()) stack.last().items += value else if (args.size < MAX_OPERANDS) args += value
        }
        fun at(i: Int) = bytes[i].toInt() and 0xFF
        var i = from
        while (i < n) {
            val c = at(i)
            when {
                WHITE[c] -> i++
                c == '%'.code -> while (i < n && at(i) != 10 && at(i) != 13) i++
                c == '/'.code -> {
                    var j = i + 1
                    while (j < n && !WHITE[at(j)] && !DELIM[at(j)]) j++
                    push(Name(unescape(bytes, i + 1, j), i, j))
                    i = j
                }
                c == '('.code -> i = literalString(bytes, i, n, ::push)
                c == '<'.code && i + 1 < n && at(i + 1) == '<'.code -> {
                    if (stack.size < MAX_NESTING) stack += Open(dict = true)
                    i += 2
                }
                c == '<'.code -> {
                    // Its digits two by two, anything else between them left out; a last digit alone as if a 0 followed.
                    var end = i + 1
                    while (end < n && at(end) != '>'.code) end++
                    val out = ByteArray((end - i) / 2 + 1)
                    var size = 0
                    var high = -1
                    // Only digits and the spaces every viewer skips between them.
                    var plain = end < n
                    for (j in i + 1 until end) {
                        val digit = hexDigit(at(j))
                        if (digit < 0) {
                            if (!HEX_SPACE[at(j)]) plain = false
                            continue
                        }
                        if (high < 0) {
                            high = digit
                        } else {
                            out[size++] = ((high shl 4) or digit).toByte()
                            high = -1
                        }
                    }
                    if (high >= 0) {
                        out[size++] = (high shl 4).toByte()
                        plain = false
                    }
                    push(Str(out.copyOf(size), i, minOf(end + 1, n), plain))
                    i = end + 1
                }
                c == '>'.code -> {
                    if (i + 1 < n && at(i + 1) == '>'.code && stack.isNotEmpty() && stack.last().dict) {
                        val entries = stack.removeAt(stack.lastIndex).items
                        val dict = LinkedHashMap<String, Any?>()
                        var k = 0
                        while (k + 1 < entries.size) {
                            (entries[k] as? Name)?.let { dict[String(it.bytes, Charsets.ISO_8859_1)] = entries[k + 1] }
                            k += 2
                        }
                        push(dict)
                        i += 2
                    } else {
                        i++
                    }
                }
                c == '['.code -> {
                    if (stack.size < MAX_NESTING) stack += Open(dict = false)
                    i++
                }
                c == ']'.code -> {
                    if (stack.isNotEmpty() && !stack.last().dict) push(stack.removeAt(stack.lastIndex).items)
                    i++
                }
                NUMERIC[c] -> {
                    var j = i
                    while (j < n && NUMERIC[at(j)]) j++
                    push(number(bytes, i, j))
                    i = j
                }
                // A stray ), { or }.
                DELIM[c] -> i++
                else -> {
                    var j = i
                    while (j < n && !WHITE[at(j)] && !DELIM[at(j)]) j++
                    val word = String(bytes, i, j - i, Charsets.ISO_8859_1)
                    i = j
                    when (word) {
                        "true" -> push(true)
                        "false" -> push(false)
                        "null" -> push(null)
                        else -> {
                            // An operator inside an array or dictionary is damage: it ends them.
                            stack.clear()
                            if (word == "BI") {
                                val (dict, next) = inlineImage(bytes, i, n)
                                visit(Operation("BI", listOfNotNull(dict)))
                                i = next
                            } else {
                                visit(Operation(word, args))
                            }
                            args = ArrayList()
                        }
                    }
                }
            }
        }
    }

    /**
     * The number of [bytes] from [from] to [to] as the web app reads it: signs in front run together
     * (negative with any minus), then the longest number from there (digits, a point and digits),
     * else 0.
     */
    private fun number(bytes: ByteArray, from: Int, to: Int): Double {
        fun digit(i: Int) = i < to && bytes[i] in '0'.code.toByte()..'9'.code.toByte()
        var i = from
        var negative = false
        while (i < to && (bytes[i] == '+'.code.toByte() || bytes[i] == '-'.code.toByte())) {
            if (bytes[i] == '-'.code.toByte()) negative = true
            i++
        }
        val start = i
        while (digit(i)) i++
        var end = i
        if (i < to && bytes[i] == '.'.code.toByte()) {
            var k = i + 1
            while (digit(k)) k++
            // A point after digits takes the digits after it, if any; a point first needs one.
            if (end > start || k > i + 1) end = k
        }
        if (end == start) return 0.0
        val value = java.lang.Double.parseDouble(String(bytes, start, end - start, Charsets.ISO_8859_1))
        if (!value.isFinite()) return 0.0
        return if (negative) -value else value
    }

    private fun hexDigit(c: Int) = when (c) {
        in '0'.code..'9'.code -> c - '0'.code
        in 'a'.code..'f'.code -> c - 'a'.code + 10
        in 'A'.code..'F'.code -> c - 'A'.code + 10
        else -> -1
    }

    /** A name's bytes from [from] to [to], each #xx made the byte it stands for. */
    private fun unescape(bytes: ByteArray, from: Int, to: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(to - from)
        var i = from
        while (i < to) {
            val c = bytes[i].toInt() and 0xFF
            if (c == '#'.code && i + 2 < to && isHex(bytes, i + 1) && isHex(bytes, i + 2)) {
                out.write(String(bytes, i + 1, 2, Charsets.ISO_8859_1).toInt(16))
                i += 3
            } else {
                out.write(c)
                i++
            }
        }
        return out.toByteArray()
    }

    private fun isHex(bytes: ByteArray, at: Int): Boolean {
        val c = (bytes[at].toInt() and 0xFF).toChar()
        return c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
    }

    /** Reads the literal string starting at [start] (its "("), hands it to [push], and gives where it ends. */
    private fun literalString(bytes: ByteArray, start: Int, n: Int, push: (Any?) -> Unit): Int {
        val out = java.io.ByteArrayOutputStream()
        var depth = 1
        var i = start + 1
        // Read as every viewer reads it (see Str.sure).
        var plain = true
        while (i < n && depth > 0) {
            val b = bytes[i++].toInt() and 0xFF
            when (b) {
                0x5C -> {
                    if (i >= n) break
                    val e = bytes[i++].toInt() and 0xFF
                    when (e) {
                        0x6E -> out.write(10)
                        0x72 -> out.write(13)
                        0x74 -> out.write(9)
                        0x62 -> out.write(8)
                        0x66 -> out.write(12)
                        0x28, 0x5C -> out.write(e)
                        0x29 -> {
                            if (endsEarlyInPdfBox(bytes, i, n)) plain = false
                            out.write(e)
                        }
                        in 0x30..0x37 -> {
                            var v = e - 0x30
                            var k = 0
                            while (k < 2 && i < n && (bytes[i].toInt() and 0xFF) in 0x30..0x37) {
                                v = v * 8 + ((bytes[i++].toInt() and 0xFF) - 0x30)
                                k++
                            }
                            if (v > 0xFF) plain = false
                            out.write(v and 0xFF)
                        }
                        13, 10 -> {
                            if (e == 13 && i < n && bytes[i].toInt() == 10) i++
                            // The format skips one line's end after the backslash, PDFBox every one that follows.
                            if (i < n && (bytes[i].toInt() == 10 || bytes[i].toInt() == 13)) plain = false
                        }
                        else -> out.write(e)
                    }
                }
                0x28 -> {
                    depth++
                    out.write(b)
                }
                0x29 -> {
                    depth--
                    if (depth > 0) {
                        if (endsEarlyInPdfBox(bytes, i, n)) plain = false
                        out.write(b)
                    }
                }
                13 -> {
                    plain = false
                    out.write(b)
                }
                else -> out.write(b)
            }
        }
        push(Str(out.toByteArray(), start, i, plain && depth == 0))
        return i
    }

    /**
     * Whether PDFBox ends a literal string at a ) that doesn't end it by its count of brackets, the
     * byte after which is at [at]: it does where a line's end follows and then, within two bytes,
     * a / or a > (taking the string for one never closed, as a broken file may have it).
     */
    private fun endsEarlyInPdfBox(bytes: ByteArray, at: Int, n: Int): Boolean {
        if (at >= n || (bytes[at].toInt() != 10 && bytes[at].toInt() != 13)) return false
        for (k in at + 1..minOf(at + 2, n - 1)) if (bytes[k].toInt() == '/'.code || bytes[k].toInt() == '>'.code) return true
        return false
    }

    /**
     * An inline image starting at [start] (just after BI): its dictionary and where its data ends
     * (after EI). No dictionary when there is no ID or no EI: the rest of the stream would be taken
     * for its data, and with it any text a viewer might draw there.
     */
    private fun inlineImage(bytes: ByteArray, start: Int, n: Int): Pair<Map<String, Any?>?, Int> {
        fun at(i: Int) = bytes[i].toInt() and 0xFF
        fun apart(i: Int) = WHITE[at(i)] || DELIM[at(i)]
        // Its dictionary runs to the ID keyword.
        var id = -1
        var i = start
        while (i + 1 < n) {
            if (at(i) == 'I'.code && at(i + 1) == 'D'.code && (i == 0 || apart(i - 1)) && (i + 2 >= n || apart(i + 2))) {
                id = i
                break
            }
            i++
        }
        if (id < 0) return null to n
        val dict = LinkedHashMap<String, Any?>()
        val flat = read(bytes, start, id).flatMap { it.args }
        var k = 0
        while (k + 1 < flat.size) {
            (flat[k] as? Name)?.let { dict[String(it.bytes, Charsets.ISO_8859_1)] = flat[k + 1] }
            k += 2
        }
        var data = id + 2
        if (data < n && WHITE[at(data)]) data++
        i = data
        while (i + 1 < n) {
            if (at(i) == 'E'.code && at(i + 1) == 'I'.code && (i == data || WHITE[at(i - 1)]) && (i + 2 >= n || apart(i + 2))) {
                return dict to i + 2
            }
            i++
        }
        return null to n
    }
}
