package io.github.nath_goa.usugami.core.flow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebLinksTest {
    @Test
    fun onlyWebEmailAndPhoneAddressesBecomeLinksCleaned() {
        val kept = mapOf(
            "https://example.org/a?b=c#d" to "https://example.org/a?b=c#d",
            "HTTP://Example.org/Path" to "http://Example.org/Path",
            "MailTo:ann@example.org" to "mailto:ann@example.org",
            "TEL:+44 20 7946 0000" to "tel:+44%2020%207946%200000",
            "  https://example.org/my file.pdf\n" to "https://example.org/my%20file.pdf",
            "\u0000https://exa\u0007mple.org/\u0085\uD800" to "https://example.org/",
            "https://例え.jp/パス" to "https://例え.jp/パス",
        )
        for ((raw, address) in kept) {
            assertEquals(raw, address, WebLinks.address(raw))
            // Cleaned again, it stays as it is.
            assertEquals(raw, address, WebLinks.address(address))
        }
        val refused = listOf(
            null, "", "   ", "javascript:alert(1)", " JavaScript:alert(1)", "java\tscript:alert(1)", "file:///sdcard/notes.txt",
            "data:text/html,<b>hi</b>", "content://media/external/1", "intent://scan#Intent;scheme=zxing;end", "ftp://example.org/file",
            "/relative/path.html", "example.org", "www.example.org", "localhost:8080/admin", "http://", "https:", "http:example.org",
            "https:///path", "http://?q=1", "mailto:", "tel:  ",
        )
        for (raw in refused) assertNull(raw, WebLinks.address(raw))
        val longest = "https://example.org/" + "a".repeat(WebLinks.MAX_LENGTH - 20)
        assertEquals(longest, WebLinks.address(longest))
        assertNull(WebLinks.address(longest + "a"))
    }

    @Test
    fun whiteSpaceAtALinksEndsIsOutsideItAndBetweenItsWordsInsideIt() {
        val runs = listOf(
            FlowRun("Read "), FlowRun(" the ", link = "https://a.example"), FlowRun("river", bold = true, link = "https://a.example"),
            FlowRun(" report ", link = "https://a.example"), FlowRun("\n", link = "https://b.example"), FlowRun(" now", link = "https://c.example"),
        )
        assertEquals(
            listOf(
                FlowRun("Read "), FlowRun(" ", link = null), FlowRun("the ", link = "https://a.example"), FlowRun("river", bold = true, link = "https://a.example"),
                FlowRun(" report", link = "https://a.example"), FlowRun(" ", link = null), FlowRun("\n"), FlowRun(" "), FlowRun("now", link = "https://c.example"),
            ),
            WebLinks.trimmed(runs),
        )
        val plain = listOf(FlowRun(" plain "))
        assertTrue(WebLinks.trimmed(plain) === plain)
    }

    /** [runs] trimmed (see [WebLinks.trimmed]), each linked run in brackets [ ]. */
    private fun shown(vararg runs: FlowRun): String = WebLinks.trimmed(runs.toList()).joinToString("") { if (it.link != null) "[${it.text}]" else it.text }

    @Test
    fun aSentencesMarksAndABracketOrQuoteWithoutItsOtherHalfAreOutsideALink() {
        val a = "https://a.example"
        // Word's boxes reach into the next letter.
        assertEquals("call [+1 555 0100].", shown(FlowRun("call "), FlowRun("+1 555 0100.", link = a)))
        assertEquals("see [Beta]?! now", shown(FlowRun("see "), FlowRun("Beta?! ", link = a), FlowRun("now")))
        assertEquals("([in brackets]), [before a comma],", shown(FlowRun("(in brackets)", link = a), FlowRun(", "), FlowRun("before a comma,", link = "https://b.example")))
        assertEquals("“[quoted]” and «[quoted]»", shown(FlowRun("“quoted”", link = a), FlowRun(" and "), FlowRun("«quoted»", link = a)))
        assertEquals("[A/70/L.1]) and ([A/57]", shown(FlowRun("A/70/L.1)", link = a), FlowRun(" and "), FlowRun("(A/57", link = a)))
        // Its own halves stay: a bracket opened and closed in it, or a pair not around all of it.
        assertEquals("[f(x)] [(a) and (b)]", shown(FlowRun("f(x)", link = a), FlowRun(" "), FlowRun("(a) and (b)", link = a)))
        assertEquals("[https://example.org/a?b=c]", shown(FlowRun("https://example.org/a?b=c", link = a)))
        // Across runs: the mark keeps its style, out of the link.
        assertEquals(
            listOf(FlowRun("see "), FlowRun("the ", link = a), FlowRun("guide", bold = true, link = a), FlowRun(".", bold = true)),
            WebLinks.trimmed(listOf(FlowRun("see "), FlowRun("the ", link = a), FlowRun("guide.", bold = true, link = a))),
        )
        // In Arabic and Chinese text.
        assertEquals("[رابط]، و[链接]。", shown(FlowRun("رابط،", link = a), FlowRun(" و"), FlowRun("链接。", link = a)))
    }

    @Test
    fun aLinkWithNoLetterOrDigitIsNoLink() {
        val a = "https://a.example"
        assertEquals(
            "- / … ← [A/57/304] [١٢] [𠀀]",
            shown(
                FlowRun("-", link = a), FlowRun(" "), FlowRun("/", link = a), FlowRun(" "), FlowRun("… ", link = a), FlowRun("←", bold = true, link = a),
                FlowRun(" "), FlowRun("A/57/304", link = a), FlowRun(" "), FlowRun("١٢", link = a), FlowRun(" "), FlowRun("𠀀", link = a),
            ),
        )
    }

    @Test
    fun aLetterIsInTheSmallestLinkAroundItsCentre() {
        val areas = LinkAreas(
            listOf(
                LinkArea("https://line.example", 50f, 100f, 300f, 112f),
                LinkArea("https://word.example", 120f, 100f, 160f, 112f),
                LinkArea("https://below.example", 100f, 113f, 110f, 125f),
                // Malformed: no width, no height, a side that isn't a number, off the page.
                LinkArea("https://flat.example", 200f, 100f, 200f, 112f),
                LinkArea("https://thin.example", 200f, 106f, 260f, 106f),
                LinkArea("https://nan.example", Float.NaN, 100f, 260f, 112f),
                LinkArea("https://infinite.example", 0f, Float.NEGATIVE_INFINITY, 600f, Float.POSITIVE_INFINITY),
                LinkArea("https://off.example", 5000f, 5000f, 5100f, 5100f),
                // Two as big at one place: the later, drawn over the other, wins.
                LinkArea("https://under.example", 400f, 300f, 440f, 312f),
                LinkArea("https://over.example", 400f, 300f, 440f, 312f),
            ),
            width = 600f,
            height = 800f,
        )
        assertEquals("https://line.example", areas.addressAt(60f, 106f, 10f))
        assertEquals("https://word.example", areas.addressAt(140f, 106f, 10f))
        assertEquals("https://line.example", areas.addressAt(230f, 106f, 10f))
        // A quarter of the size above or below the box, nothing beside it: at 10 points, a full stop
        // after a word whose box reaches a point past it, as LaTeX's do, has its centre 0.39 points
        // outside, and stays out.
        assertEquals("https://line.example", areas.addressAt(60f, 114f, 10f))
        assertNull(areas.addressAt(60f, 115f, 10f))
        assertEquals("https://line.example", areas.addressAt(300f, 106f, 10f))
        assertNull(areas.addressAt(300.39f, 106f, 10f))
        assertNull(areas.addressAt(49.9f, 106f, 10f))
        assertEquals("https://line.example", areas.addressAt(160.5f, 106f, 10f))
        // A letter inside a box wins over a smaller one it is only near.
        assertEquals("https://line.example", areas.addressAt(105f, 111f, 10f))
        assertEquals("https://below.example", areas.addressAt(105f, 126f, 10f))
        assertEquals("https://word.example", areas.addressAt(140f, 98f, 10f))
        assertEquals("https://over.example", areas.addressAt(420f, 306f, 10f))
        // The box off the page, in the last band, takes no letter of it.
        assertNull(areas.addressAt(590f, 790f, 10f))
        assertNull(areas.addressAt(Float.NaN, 106f, 10f))
        assertNull(LinkAreas(emptyList(), 600f, 800f).addressAt(300f, 400f, 10f))
        val unsized = LinkAreas(listOf(LinkArea("https://a.example", 0f, 0f, 10f, 10f)), Float.NaN, Float.NaN)
        assertEquals("https://a.example", unsized.addressAt(5f, 5f, Float.NaN))
        assertNull(unsized.addressAt(10.5f, 5f, Float.NaN))
    }

    @Test
    fun aLinkOverMostOfThePageIsNoLinkAndOneOverLessStillIs() {
        val page = LinkAreas(
            listOf(
                // Over all the page and past it, as a flyer's link is: of what is on the page, all of it.
                LinkArea("https://page.example", -10f, -10f, 610f, 810f),
                LinkArea("https://word.example", 120f, 100f, 160f, 112f),
                LinkArea("https://half.example", 0f, 400f, 600f, 790f),
            ),
            width = 600f,
            height = 800f,
        )
        assertNull(page.addressAt(300f, 200f, 10f))
        assertEquals("https://word.example", page.addressAt(140f, 106f, 10f))
        assertEquals("https://half.example", page.addressAt(300f, 600f, 10f))
        // Turned a quarter, the same box over a page as tall as this one was wide.
        assertNull(LinkAreas(listOf(LinkArea("https://page.example", 0f, 0f, 800f, 600f)), 800f, 600f).addressAt(400f, 300f, 10f))
    }

    /** A long page with 40,000 links, each letter of each found among the few in its band: well under the time all of them would take. */
    @Test
    fun aPageWithManyLinksFindsEachLettersQuickly() {
        val rows = 2000
        val columns = 20
        val areas = ArrayList<LinkArea>(rows * columns)
        for (row in 0 until rows) for (column in 0 until columns) {
            areas += LinkArea("https://example.org/$row/$column", 10f + 30f * column, 8f * row, 34f + 30f * column, 8f * row + 7f)
        }
        val started = System.nanoTime()
        val links = LinkAreas(areas, width = 620f, height = 8f * rows)
        var found = 0
        for (row in 0 until rows) for (column in 0 until columns) for (letter in 0 until 5) {
            if (links.addressAt(12f + 30f * column + 5f * letter, 8f * row + 3.5f, 6f) == "https://example.org/$row/$column") found++
        }
        val millis = (System.nanoTime() - started) / 1_000_000
        assertEquals(rows * columns * 5, found)
        assertTrue("$millis ms", millis < 2000)
    }
}
