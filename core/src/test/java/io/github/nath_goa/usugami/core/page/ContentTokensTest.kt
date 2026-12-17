package io.github.nath_goa.usugami.core.page

import org.junit.Assert.assertEquals
import org.junit.Test

class ContentTokensTest {
    /** Each operator with its operands written out: names with /, strings as their bytes in hex. */
    private fun read(content: String): List<String> = ContentTokens.read(content.toByteArray(Charsets.ISO_8859_1)).map { operation ->
        fun show(value: Any?): String = when (value) {
            is ContentTokens.Name -> "/" + String(value.bytes, Charsets.ISO_8859_1)
            is ContentTokens.Str -> "<" + value.bytes.joinToString("") { "%02X".format(it) } + ">"
            is List<*> -> value.joinToString(" ", "[", "]", transform = ::show)
            is Map<*, *> -> value.entries.joinToString(" ", "<<", ">>") { "/${it.key} ${show(it.value)}" }
            is Double -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
            else -> value.toString()
        }
        (operation.args.map(::show) + operation.op).joinToString(" ")
    }

    @Test fun readsOperatorsAsTheWebAppDoes() {
        assertEquals(
            listOf("/F#1 12 Tf", "[<41> -250 <28290A> <0102>] TJ", "/Span <</MCID 0>> BDC", "-5 0 Td", "<4142> Tj"),
            read("/F#231 12 Tf [(A) -250 (\\(\\)\\n) <0102>] TJ % a comment (no string)\n/Span<</MCID 0>>BDC --5 .0 Td <41 42> Tj"),
        )
        // Signs run together, the longest number from the start, nothing of one 0; a last hex digit alone as if a 0 followed.
        assertEquals(listOf("-3 5 0 1.2 0 <4140> X"), read("+-3 5. -. 1.2.3 + <4 1x4> X"))
        // An inline image's data is skipped; one that doesn't end has no dictionary, so that it isn't taken for one.
        assertEquals(listOf("q", "<<>> BI", "Q"), read("q BI /W 1 /H 1 ID \u0000ÿ( EI Q"))
        assertEquals(listOf("q", "BI"), read("q BI /W 1 ID \u0000(Tj"))
        // An operator inside an array is damage: it ends the array.
        assertEquals(listOf("Tj", "TJ"), read("[(A) Tj] TJ"))
        // A byte that is no part of any token makes an operator of its own, which the caller rejects.
        assertEquals(listOf("<41> ÿ", "Tj"), read("(A) ÿ Tj"))
        // Stray ) { } are skipped.
        assertEquals(listOf("<41> Tj"), read(") { (A) } Tj"))
    }

    /** Each string of [content]: where it is written, and whether every viewer reads it alike. */
    private fun strings(content: String): List<String> = ContentTokens.read(content.toByteArray(Charsets.ISO_8859_1)).flatMap { operation ->
        operation.args.flatMap { if (it is List<*>) it else listOf(it) }.filterIsInstance<ContentTokens.Str>()
    }.map { "${content.substring(it.from, it.to)} ${it.sure}" }

    @Test fun stringsSayWhereTheyAreWritten() {
        assertEquals(
            listOf("(A\\(b\\)) true", "<00 4\n1> true", "() true", "<> true", "(\\101) true"),
            strings("BT [(A\\(b\\)) -250 <00 4\n1>] TJ () Tj <> Tj (\\101) Tj ET"),
        )
        // What viewers read each their own way: an odd digit, a byte that isn't one, a carriage return
        // of its own (the format reads a line feed), an octal escape past one byte.
        assertEquals(listOf("<414> false", "<41x> false", "<41\u0000> false", "(a\rb) false", "(\\777) false"), strings("<414> Tj <41x> Tj <41\u0000> Tj (a\rb) Tj (\\777) Tj"))
        // A string that doesn't end takes the rest of the stream, the operator with it: it is shown by none.
        assertEquals(emptyList<String>(), strings("(open) Tj (open Tj").drop(1))
        // A backslash at a line's end skips that line's end; PDFBox skips the next ones too, the others don't.
        assertEquals(listOf("(a\\\nb) true", "(a\\\r\nb) true", "(a\\\n\nb) false", "(a\\\r\n\nb) false"), strings("(a\\\nb) Tj (a\\\r\nb) Tj (a\\\n\nb) Tj (a\\\r\n\nb) Tj"))
        // PDFBox ends a string at a ) inside it followed by a line's end and / or >; a ) elsewhere is read alike.
        assertEquals(listOf("(a(b)\n/c) false", "(a\\)\n>c) false", "(a(b)\nc) true", "(a\\) /c) true"), strings("(a(b)\n/c) Tj (a\\)\n>c) Tj (a(b)\nc) Tj (a\\) /c) Tj"))
    }

    @Test fun namesSayWhereTheyAreWritten() {
        val content = "q 1 0 0 1 0 0 cm /Im28 Do Q /F#31 12 Tf/A<</K /v>>BDC [/x /y] TJ"
        val names = ContentTokens.read(content.toByteArray(Charsets.ISO_8859_1)).flatMap { operation ->
            fun names(value: Any?): List<ContentTokens.Name> = when (value) {
                is ContentTokens.Name -> listOf(value)
                is List<*> -> value.flatMap(::names)
                is Map<*, *> -> value.values.flatMap(::names)
                else -> emptyList()
            }
            operation.args.flatMap(::names)
        }
        // Each from its slash to just after its last byte, as it is written (#31 undone in the bytes).
        assertEquals(listOf("/Im28", "/F#31", "/A", "/v", "/x", "/y"), names.map { content.substring(it.from, it.to) })
        assertEquals(listOf("Im28", "F1", "A", "v", "x", "y"), names.map { String(it.bytes, Charsets.ISO_8859_1) })
    }
}
