package io.github.nath_goa.usugami.core

/**
 * A content stream read as its operators with their operands, as the web app's redact/content.js
 * reads them, for finding which codes pages show with which font (the app's FontCleanup). It never
 * stops early: anything it can't read is skipped a byte at a time, and what it then gives is
 * checked operator by operator by its caller. PDFBox's own parser is not used for this because
 * it stops quietly at a byte 0xFF and drops what it can't read inside an array, so a page might
 * seem to show less text than a viewer draws.
 */
object ContentTokens {
    /** A name operand, such as /F1: its bytes, #xx escapes undone. */
    class Name(val bytes: ByteArray)

    /** A string operand's bytes. */
    class Str(val bytes: ByteArray)

    /**
     * An operator and its operands: numbers (Double), [Name]s, [Str]ings, booleans, null, arrays
     * (List) and dictionaries (Map, by the key's bytes as Latin-1 text). An inline image is one
     * operator "BI" whose operand is its dictionary, or that has none when the image doesn't end.
     */
    class Operation(val op: String, val args: List<Any?>)

    private val WHITE = BooleanArray(256).also { for (c in intArrayOf(0, 9, 10, 12, 13, 32)) it[c] = true }
    private val DELIM = BooleanArray(256).also { for (c in "()<>[]{}/%") it[c.code] = true }
    private val NUMERIC = BooleanArray(256).also { for (c in "+-.0123456789") it[c.code] = true }
    private val NUMBER = Regex("^-?(\\d+(\\.\\d*)?|\\.\\d+)")

    /** The most operands kept for one operator; more are damage, which the operator's check then finds. */
    private const val MAX_OPERANDS = 10_000
    private const val MAX_NESTING = 64

    private class Open(val dict: Boolean) {
        val items = ArrayList<Any?>()
    }

    /** The operators of [bytes], in order. */
    fun read(bytes: ByteArray): List<Operation> = read(bytes, 0, bytes.size)

    private fun read(bytes: ByteArray, from: Int, n: Int): List<Operation> {
        val ops = ArrayList<Operation>()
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
                    push(Name(unescape(bytes, i + 1, j)))
                    i = j
                }
                c == '('.code -> i = literalString(bytes, i, n, ::push)
                c == '<'.code && i + 1 < n && at(i + 1) == '<'.code -> {
                    stack += Open(dict = true)
                    i += 2
                }
                c == '<'.code -> {
                    var j = i + 1
                    val hex = StringBuilder()
                    while (j < n && at(j) != '>'.code) {
                        val d = at(j).toChar()
                        if (d in '0'..'9' || d in 'a'..'f' || d in 'A'..'F') hex.append(d)
                        j++
                    }
                    if (hex.length % 2 == 1) hex.append('0')
                    push(Str(ByteArray(hex.length / 2) { k -> hex.substring(2 * k, 2 * k + 2).toInt(16).toByte() }))
                    i = j + 1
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
                    push(number(String(bytes, i, j - i, Charsets.ISO_8859_1)))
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
                                ops += Operation("BI", listOfNotNull(dict))
                                i = next
                            } else {
                                ops += Operation(word, args)
                            }
                            args = ArrayList()
                        }
                    }
                }
            }
        }
        return ops
    }

    /** A number as the web app reads it: signs in front run together, the longest number from the start, else 0. */
    private fun number(text: String): Double {
        val signs = text.takeWhile { it == '+' || it == '-' }
        val rest = (if ('-' in signs) "-" else "") + text.substring(signs.length)
        return NUMBER.find(rest)?.value?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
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
                        0x28, 0x29, 0x5C -> out.write(e)
                        in 0x30..0x37 -> {
                            var v = e - 0x30
                            var k = 0
                            while (k < 2 && i < n && (bytes[i].toInt() and 0xFF) in 0x30..0x37) {
                                v = v * 8 + ((bytes[i++].toInt() and 0xFF) - 0x30)
                                k++
                            }
                            out.write(v and 0xFF)
                        }
                        13 -> if (i < n && bytes[i].toInt() == 10) i++
                        10 -> {}
                        else -> out.write(e)
                    }
                }
                0x28 -> {
                    depth++
                    out.write(b)
                }
                0x29 -> {
                    depth--
                    if (depth > 0) out.write(b)
                }
                else -> out.write(b)
            }
        }
        push(Str(out.toByteArray()))
        return i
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
