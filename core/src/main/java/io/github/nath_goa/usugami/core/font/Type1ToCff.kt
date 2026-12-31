package io.github.nath_goa.usugami.core.font

import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Writing a Type 1 font program again as a CFF one ("Type 1C"), with the same glyphs under the same
 * names, the same outlines and widths, and the same encoding of its own. It is for drawing only:
 * Android 8's PDF renderer has no reader for Type 1 programs, and draws another font or nothing in
 * their place, while it reads CFF programs as every renderer does. The app's DrawnPdf calls it.
 *
 * The outlines are drawn out: subroutines are followed, letters put together from two others are
 * written whole, and the font's own matrix is worked in, so that the program is of 1000 units to
 * the em. Hints, which only help at small sizes on coarse screens, are left out.
 */
object Type1ToCff {
    /**
     * The Type 1 [program], with [length1] bytes of clear text and [length2] encrypted ones as its PDF
     * says, as a CFF program; null when it can't be read. Some PDFs give those lengths wrong, which no
     * renderer minds: the parts are then looked for in the program itself.
     */
    fun convert(program: ByteArray, length1: Int, length2: Int): ByteArray? = try {
        converted(program, length1, length2) ?: eexecEnd(program)?.let { converted(program, it, program.size - it) }
    } catch (_: RuntimeException) {
        // Damaged beyond what the checks catch.
        null
    }

    /** A Type 1 [program] and the lengths of its first two parts, as a PDF gives them. */
    class Sample(val program: ByteArray, val length1: Int, val length2: Int)

    /** The smallest Type 1 program, to try a renderer with: its one letter, A, is a box as big as the em. */
    fun sample(): Sample {
        val clear = "%!PS-AdobeFont-1.0: Sample 001.000\n9 dict begin\n/FontType 1 def\n/PaintType 0 def\n/FontName /Sample def\n" +
            "/FontMatrix [0.001 0 0 0.001 0 0] readonly def\n/FontBBox {0 0 1000 1000} readonly def\n/Encoding StandardEncoding def\n" +
            "currentdict end\ncurrentfile eexec\n"
        val plain = Writer()
        fun text(text: String) = text.toByteArray(Charsets.ISO_8859_1).let { plain.write(it, 0, it.size) }
        fun glyph(name: String, outline: ByteArray) {
            text("/$name ${outline.size + 4} RD ")
            Type1Forgetting.encrypt(ByteArray(4) + outline, 4330).let { plain.write(it, 0, it.size) }
            text(" ND\n")
        }
        // Four bytes that mean nothing, then the dictionaries.
        text("AAAAdup /Private 6 dict dup begin\n/RD {string currentfile exch readstring pop} executeonly def\n/ND {noaccess def} executeonly def\n" +
            "/BlueValues [] def\n/password 5839 def\n2 index /CharStrings 2 dict dup begin\n")
        glyph(NOTDEF, bytes { fixed(0); fixed(1000 * ONE); byte(13); byte(14) })
        // hsbw, hlineto, vlineto, hlineto, closepath, endchar.
        glyph("A", bytes {
            fixed(0); fixed(1000 * ONE); byte(13)
            fixed(1000 * ONE); byte(6)
            fixed(1000 * ONE); byte(7)
            fixed(-1000 * ONE); byte(6)
            byte(9); byte(14)
        })
        text("end end\nreadonly put\nnoaccess put\ndup /FontName get exch definefont pop\nmark currentfile closefile\n")
        val cipher = Type1Forgetting.sealed(plain.toByteArray())
        return Sample(clear.toByteArray(Charsets.ISO_8859_1) + cipher + ("0".repeat(64) + "\n").repeat(8).toByteArray() + "cleartomark\n".toByteArray(), clear.length, cipher.size)
    }

    /** Where the clear text ends: after the first "eexec" and the spaces that follow it. */
    private fun eexecEnd(program: ByteArray): Int? {
        val word = "eexec".toByteArray(Charsets.ISO_8859_1)
        val at = (0..program.size - word.size).firstOrNull { i -> word.indices.all { program[i + it] == word[it] } } ?: return null
        var end = at + word.size
        while (end < program.size && Type1Forgetting.isSpace(program[end].toInt().toChar())) end++
        return end
    }

    private fun converted(program: ByteArray, length1: Int, length2: Int): ByteArray? {
        val font = Type1Forgetting.parse(program, length1, length2) ?: return null
        val outlines = Outlines(font, matrix(String(program, 0, length1, Charsets.ISO_8859_1)) ?: return null)
        // .notdef comes first in a CFF program, whether the Type 1 one has it or not.
        val names = listOf(NOTDEF) + font.glyphs.map { it.name }.distinct().filter { it != NOTDEF }
        if (names.size > MAX_GLYPHS) return null
        val glyphs = names.map { outlines.draw(it) ?: if (it == NOTDEF) Drawn() else return null }
        return write(names, glyphs, Type1Forgetting.encoding(program, length1)?.codes)
    }

    /** The font's matrix as its [clear] text gives it, times 1000: what takes its units to thousandths of the em. */
    private fun matrix(clear: String): DoubleArray? {
        val found = Regex("/FontMatrix\\s*[\\[{]([^\\]}]*)[\\]}]").find(clear) ?: return doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        val numbers = found.groupValues[1].trim().split(Regex("\\s+")).map { it.toDoubleOrNull() ?: return null }
        if (numbers.size != 6 || numbers[0] == 0.0 || numbers[3] == 0.0) return null
        return DoubleArray(6) { numbers[it] * 1000 }
    }

    // ---- Reading the outlines ----

    /** A move, a line or a curve ([operator], as Type 2 outlines write it) to or through [points], x then y. */
    private class Step(val operator: Int, vararg val points: Double) {
        /** The step with each point where [to] puts its x and y. */
        inline fun moved(to: (Double, Double) -> Pair<Double, Double>) =
            Step(operator, *(points.indices step 2).flatMap { to(points[it], points[it + 1]).toList() }.toDoubleArray())
    }

    /** A glyph drawn out: its [width], and its [steps]. */
    private class Drawn(var width: Double = 0.0) {
        val steps = ArrayList<Step>()

        /** Where the outline starts from the left, which an accent put on this glyph is placed by. */
        var bearing = 0.0
    }

    private class Outlines(private val font: Type1Forgetting.Font, private val matrix: DoubleArray) {
        // The first, where a name or a subroutine's number is given twice, as renderers take it.
        private val byName = font.glyphs.asReversed().associateBy { it.name }
        private val subrs = font.subrNumbers.indices.reversed().associate { font.subrNumbers[it] to font.subrs[it] }

        /** The glyph [name] in thousandths of the em, or null when it can't be read. */
        fun draw(name: String): Drawn? {
            val raw = raw(name, false) ?: return null
            val out = Drawn(raw.width * matrix[0])
            raw.steps.mapTo(out.steps) { step ->
                step.moved { x, y -> matrix[0] * x + matrix[2] * y + matrix[4] to matrix[1] * x + matrix[3] * y + matrix[5] }
            }
            return out
        }

        /** The glyph [name] in the font's own units; [part] of another one, it can't be put together from two itself. */
        private fun raw(name: String, part: Boolean): Drawn? {
            val glyph = byName[name] ?: return null
            val run = Run(part)
            return if (run.follow(Type1Forgetting.outline(font, glyph.data, glyph.length) ?: return null, 0)) run.out else null
        }

        /** One glyph's outline being followed: where its pen is, and the numbers waiting for an operator. */
        private inner class Run(private val part: Boolean) {
            val out = Drawn()
            private var x = 0.0
            private var y = 0.0
            private var open = false
            private var ended = false
            private var operators = 0
            private val stack = ArrayList<Double>()

            /** What a call to a PostScript procedure left to be taken back with pop. */
            private val left = ArrayList<Double>()

            /** The points of a flex (two shallow curves given as seven moves) while it is being given. */
            private var flex: ArrayList<Double>? = null

            private fun move(dx: Double, dy: Double) {
                x += dx
                y += dy
                val points = flex
                if (points != null) {
                    points += x
                    points += y
                } else {
                    open = false
                }
            }

            private fun begin() {
                if (!open) out.steps += Step(MOVE, x, y)
                open = true
            }

            private fun line(dx: Double, dy: Double) {
                begin()
                x += dx
                y += dy
                out.steps += Step(LINE, x, y)
            }

            private fun curve(a: Double, b: Double, c: Double, d: Double, e: Double, f: Double) {
                begin()
                val x1 = x + a
                val y1 = y + b
                val x2 = x1 + c
                val y2 = y1 + d
                x = x2 + e
                y = y2 + f
                out.steps += Step(CURVE, x1, y1, x2, y2, x, y)
            }

            /** Follows [code], a glyph's outline or a subroutine's; false when it can't be read. */
            fun follow(code: ByteArray, depth: Int): Boolean {
                if (depth > MAX_DEPTH) return false
                var at = 0
                while (at < code.size && !ended) {
                    val b0 = code[at++].toInt() and 0xFF
                    if (b0 >= 32) {
                        val more = if (b0 <= 246) 0 else if (b0 <= 254) 1 else 4
                        if (at + more > code.size) return false
                        stack += when {
                            b0 <= 246 -> b0 - 139
                            b0 <= 250 -> (b0 - 247) * 256 + (code[at].toInt() and 0xFF) + 108
                            b0 <= 254 -> -(b0 - 251) * 256 - (code[at].toInt() and 0xFF) - 108
                            else -> (0 until 4).fold(0) { value, i -> (value shl 8) or (code[at + i].toInt() and 0xFF) }
                        }.toDouble()
                        at += more
                        continue
                    }
                    if (++operators > MAX_OPERATORS) return false
                    val operator = if (b0 == ESCAPE) ESCAPE shl 8 or (code.getOrNull(at++) ?: return false).toInt() else b0
                    if (operator == 11) return true
                    if (!run(operator, depth)) return false
                }
                return true
            }

            /** Does what [operator] says with the numbers before it. */
            private fun run(operator: Int, depth: Int): Boolean {
                val s = stack
                fun has(count: Int) = s.size >= count
                when (operator) {
                    // hsbw and sbw: where the outline starts, and the width.
                    13, ESCAPE shl 8 or 7 -> {
                        val both = operator != 13
                        if (!has(if (both) 4 else 2)) return false
                        x = s[0]
                        y = if (both) s[1] else 0.0
                        out.bearing = x
                        out.width = if (both) s[2] else s[1]
                    }
                    9 -> open = false
                    21 -> if (has(2)) move(s[0], s[1]) else return false
                    22 -> if (has(1)) move(s[0], 0.0) else return false
                    4 -> if (has(1)) move(0.0, s[0]) else return false
                    5 -> if (has(2)) line(s[0], s[1]) else return false
                    6 -> if (has(1)) line(s[0], 0.0) else return false
                    7 -> if (has(1)) line(0.0, s[0]) else return false
                    8 -> if (has(6)) curve(s[0], s[1], s[2], s[3], s[4], s[5]) else return false
                    30 -> if (has(4)) curve(0.0, s[0], s[1], s[2], s[3], 0.0) else return false
                    31 -> if (has(4)) curve(s[0], 0.0, s[1], s[2], 0.0, s[3]) else return false
                    14 -> ended = true
                    // Hints: hstem, vstem, dotsection, vstem3, hstem3. The pen is there already at setcurrentpoint.
                    1, 3, ESCAPE shl 8, ESCAPE shl 8 or 1, ESCAPE shl 8 or 2, ESCAPE shl 8 or 33 -> Unit
                    // These work on the numbers and leave the others waiting.
                    10 -> {
                        val subr = subrs[(s.removeLastOrNull() ?: return false).toInt()] ?: return false
                        return follow(Type1Forgetting.outline(font, subr[0], subr[1]) ?: return false, depth + 1)
                    }
                    ESCAPE shl 8 or 12 -> {
                        if (!has(2)) return false
                        val by = s.removeAt(s.lastIndex)
                        if (by == 0.0) return false
                        s += s.removeAt(s.lastIndex) / by
                        return true
                    }
                    ESCAPE shl 8 or 16 -> return procedure()
                    ESCAPE shl 8 or 17 -> {
                        s += left.removeLastOrNull() ?: return false
                        return true
                    }
                    ESCAPE shl 8 or 6 -> {
                        if (!has(5) || !together(s[0], s[1], s[2], s[3].toInt(), s[4].toInt())) return false
                        ended = true
                    }
                    else -> return false
                }
                s.clear()
                return true
            }

            /** callothersubr: a flex starts (1), has a point given (2) or ends (0); others hand their numbers back. */
            private fun procedure(): Boolean {
                val which = (stack.removeLastOrNull() ?: return false).toInt()
                val count = (stack.removeLastOrNull() ?: return false).toInt()
                // From 14 on they mix the several designs of a multiple master font.
                if (count < 0 || count > stack.size || which in 14..18) return false
                left.clear()
                repeat(count) { left += stack.removeAt(stack.lastIndex) }
                when (which) {
                    1 -> {
                        begin()
                        flex = ArrayList()
                    }
                    0 -> {
                        // The first point is only what the second is given from.
                        val points = flex
                        if (points == null || points.size != 14 || count != 3) return false
                        flex = null
                        out.steps += Step(CURVE, *points.subList(2, 8).toDoubleArray())
                        out.steps += Step(CURVE, *points.subList(8, 14).toDoubleArray())
                        // How flat it must be to be drawn as a line; the two left are where the pen is.
                        left.removeAt(left.lastIndex)
                    }
                }
                return true
            }

            /** seac: the glyphs with the codes [base] and [accent] of StandardEncoding, the accent moved into its place. */
            private fun together(bearing: Double, dx: Double, dy: Double, base: Int, accent: Int): Boolean {
                if (part) return false
                val letter = raw(PostScriptNames.standardName(base) ?: return false, true) ?: return false
                val mark = raw(PostScriptNames.standardName(accent) ?: return false, true) ?: return false
                val right = out.bearing + dx - bearing
                out.steps += letter.steps
                mark.steps.mapTo(out.steps) { step -> step.moved { x, y -> x + right to y + dy } }
                return true
            }
        }
    }

    // ---- Writing ----

    /** The CFF program of [glyphs] under [names] (.notdef first), where [codes] names each code's glyph (null: StandardEncoding). */
    private fun write(names: List<String>, glyphs: List<Drawn>, codes: Array<String?>?): ByteArray? {
        val own = ArrayList<String>()
        val ids = names.map { name -> PostScriptNames.standardId(name).takeIf { it >= 0 } ?: (STANDARD_STRINGS + own.size).also { own += name } }
        val box = Box()
        val outlines = index(glyphs.map { outline(it, box) ?: return null })
        val strings = index(own.map { it.toByteArray(Charsets.ISO_8859_1) })
        val charset = bytes { byte(0); ids.drop(1).forEach { short(it) } }
        // Every code as a supplement (code, name), which may name glyphs in any order and more than once.
        val coded = codes?.let { list -> (0..255).filter { list[it] in names }.take(255).map { it to ids[names.indexOf(list[it])] } }
        val encoding = coded?.let { list -> bytes { byte(0x80); byte(0); byte(list.size); for ((code, id) in list) { byte(code); short(id) } } } ?: ByteArray(0)
        // The widths are written whole: the default and the one they are counted from are 0.
        val private = bytes { number(0); byte(20); number(0); byte(21) }

        val name = index(listOf("Drawn".toByteArray(Charsets.ISO_8859_1)))
        val none = index(emptyList())
        // The places are written with as many bytes whatever they are, so the length is known before they are.
        fun top(at: Int) = index(
            listOf(
                bytes {
                    box.edges().forEach { offset(it) }
                    byte(5)
                    offset(at)
                    byte(15)
                    offset(if (coded == null) 0 else at + charset.size)
                    byte(16)
                    offset(at + charset.size + encoding.size)
                    byte(17)
                    offset(private.size)
                    offset(at + charset.size + encoding.size + outlines.size)
                    byte(18)
                },
            ),
        )
        val header = byteArrayOf(1, 0, 4, 4)
        val at = header.size + name.size + top(0).size + strings.size + none.size
        return header + name + top(at) + strings + none + charset + encoding + outlines + private
    }

    /** What the outlines reach, for the font's box. */
    private class Box {
        private var left = Double.MAX_VALUE
        private var bottom = Double.MAX_VALUE
        private var right = -Double.MAX_VALUE
        private var top = -Double.MAX_VALUE

        fun add(x: Double, y: Double) {
            left = minOf(left, x)
            bottom = minOf(bottom, y)
            right = maxOf(right, x)
            top = maxOf(top, y)
        }

        fun edges(): List<Int> = if (left > right) listOf(0, 0, 0, 0) else listOf(floor(left), floor(bottom), ceil(right), ceil(top)).map { it.toInt() }
    }

    /** [glyph] as a Type 2 outline: its width, then its moves, lines and curves. Null when a number is too big for one. */
    private fun outline(glyph: Drawn, box: Box): ByteArray? {
        val out = Writer()
        var x = 0L
        var y = 0L
        if (!out.fixed((glyph.width * ONE).roundToLong())) return null
        for (step in glyph.steps) {
            // Each point from the one before, both as they are written, so that nothing adds up along the way.
            for (i in step.points.indices step 2) {
                val toX = (step.points[i] * ONE).roundToLong()
                val toY = (step.points[i + 1] * ONE).roundToLong()
                if (!out.fixed(toX - x) || !out.fixed(toY - y)) return null
                x = toX
                y = toY
                box.add(step.points[i], step.points[i + 1])
            }
            out.byte(step.operator)
        }
        out.byte(14)
        return out.toByteArray()
    }

    private fun bytes(write: Writer.() -> Unit) = Writer().apply(write).toByteArray()

    private class Writer : ByteArrayOutputStream() {
        fun byte(value: Int) = write(value)

        fun short(value: Int) {
            write(value shr 8)
            write(value)
        }

        /** A whole number from -107 to 107, in one byte. */
        fun number(value: Int) = write(value + 139)

        /** A whole number of a dictionary, always in five bytes. */
        fun offset(value: Int) {
            write(29)
            short(value shr 16)
            short(value)
        }

        /** A number of an outline, given in 65536ths; false when it is too big. */
        fun fixed(value: Long): Boolean {
            if (value < -32768 * ONE || value >= 32768 * ONE) return false
            if (value % ONE != 0L) {
                write(255)
                short((value shr 16).toInt())
                short(value.toInt())
                return true
            }
            val whole = (value / ONE).toInt()
            when (whole) {
                in -107..107 -> number(whole)
                in 108..1131 -> short((247 shl 8) + whole - 108)
                in -1131..-108 -> short((251 shl 8) - whole - 108)
                else -> {
                    write(28)
                    short(whole)
                }
            }
            return true
        }
    }

    /** An INDEX, as CFF calls a list of [items] of any length. */
    private fun index(items: List<ByteArray>): ByteArray = bytes {
        short(items.size)
        if (items.isEmpty()) return@bytes
        byte(4)
        var at = 1
        for (end in 0..items.size) {
            short(at shr 16)
            short(at)
            if (end < items.size) at += items[end].size
        }
        items.forEach { write(it, 0, it.size) }
    }

    private const val NOTDEF = ".notdef"
    private const val ESCAPE = 12
    private const val STANDARD_STRINGS = 391
    private const val ONE = 65536L

    // A step's operators: rmoveto, rlineto and rrcurveto.
    private const val MOVE = 21
    private const val LINE = 5
    private const val CURVE = 8

    private const val MAX_GLYPHS = 60_000
    private const val MAX_DEPTH = 10

    /** More than any glyph has: a damaged one may call the same subroutines over and over. */
    private const val MAX_OPERATORS = 200_000
}
