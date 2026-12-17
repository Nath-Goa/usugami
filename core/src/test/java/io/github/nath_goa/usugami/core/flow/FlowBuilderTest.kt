package io.github.nath_goa.usugami.core.flow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Making a document of pages' lines, on pages drawn here 600 × 800 points big: every glyph is half
 * the type's size wide, a line's box 1.2 sizes tall, a paragraph's lines 1.3 sizes apart.
 */
class FlowBuilderTest {
    private val width = 600f
    private val height = 800f

    private fun line(text: String, left: Float, top: Float, size: Float = 10f, width: Float = text.length * size / 2, bold: Boolean = false) =
        SourceLine(text, left, top, left + width, top + 1.2f * size, size, bold)

    /** [texts] as the lines of one paragraph from ([left], [top]): all but its last [width] points wide, as running text is. */
    private fun paragraph(texts: List<String>, left: Float, top: Float, width: Float = 400f, size: Float = 10f): List<SourceLine> =
        texts.mapIndexed { i, text -> line(text, left, top + i * 1.3f * size, size, if (i < texts.size - 1) width else text.length * size / 2) }

    private fun page(index: Int, lines: List<SourceLine>, pictures: List<PagePicture> = emptyList()) =
        FlowPageInput(index, width, height, lines, pictures = pictures)

    private fun build(vararg pages: FlowPageInput): FlowBuilt = FlowBuilder.build(pages.toList(), null, null, null, "Test", emptyList())

    private fun texts(document: FlowDocument): List<String> = document.blocks.map { block ->
        when (block) {
            is FlowParagraph -> block.text
            is FlowPicture -> "[${block.file}]"
            is FlowTable -> "[table]"
        }
    }

    private val river = listOf(
        "The river runs past the old mill and under the stone bridge where the",
        "children used to fish in the long summer evenings after their school",
        "was over for the day.",
    )

    @Test
    fun headingsByTheirSizeAndABoldLineAtTheBodySizeIsNone() {
        val lines = listOf(line("Introduction", 50f, 50f, size = 20f)) +
            paragraph(river, 50f, 90f) +
            line("Background", 50f, 160f, size = 14f) +
            paragraph(river, 50f, 185f) +
            line("Note on sources", 50f, 250f, bold = true) +
            paragraph(river, 50f, 270f)
        val document = build(page(0, lines)).document!!
        val paragraphs = document.blocks.map { it as FlowParagraph }
        assertEquals(listOf(1, 0, 2, 0, 0, 0), paragraphs.map { it.heading })
        assertEquals("Introduction", paragraphs[0].text)
        assertEquals("Background", paragraphs[2].text)
        assertEquals("Note on sources", paragraphs[4].text)
        assertTrue(paragraphs[4].runs.all { it.bold })
        assertEquals(10f, document.bodySize)
        assertEquals(listOf("Introduction" to 1, "Background" to 2), document.outline.map { it.title to it.level })
        assertEquals(listOf(0, 2), document.outline.map { it.block })
    }

    @Test
    fun shortParagraphsOfAPageWhoseFootnotesHaveMoreLettersAreNoHeadings() {
        // The text at 12 points in paragraphs of two and three lines; its footnotes at 10 have more letters, so the body size is 10.
        val note = listOf(
            "See the decision of the court of appeal, which discussed the question at length and",
            "with care, and the cases it collected, of which the first is the most often cited one",
            "by the courts that came after it.",
        )
        val lines = listOf(line("The Presumption", 50f, 40f, size = 16f)) +
            paragraph(listOf("The court held that the statute did not reach conduct abroad, and the", "dissent disagreed with that reading."), 50f, 80f, size = 12f) +
            paragraph(river, 50f, 130f, size = 12f) +
            (0 until 6).flatMap { paragraph(note, 50f, 300f + 45f * it, width = 430f) }
        val document = build(page(0, lines)).document!!
        assertEquals(10f, document.bodySize)
        assertEquals(listOf(1) + List(8) { 0 }, document.blocks.map { (it as FlowParagraph).heading })
        assertEquals(listOf("The Presumption"), document.outline.map { it.title })
    }

    @Test
    fun aTitleInCapitalsOverTwoLinesIsOneHeading() {
        val lines = listOf(line("WE HAVE", 255f, 50f, size = 20f), line("SOME PLANES", 245f, 74f, size = 20f)) + paragraph(river, 50f, 120f)
        val document = build(page(0, lines)).document!!
        assertEquals(listOf("WE HAVE SOME PLANES", river.joinToString(" ")), texts(document))
        assertEquals(listOf("WE HAVE SOME PLANES" to 1), document.outline.map { it.title to it.level })
    }

    @Test
    fun runningHeadersFootersAndPageNumbersAreLeftOut() {
        val pages = (0 until 4).map { i ->
            page(i, listOf(line("Annual report 2025", 50f, 20f), line("${i + 1}", 295f, 770f)) + paragraph(listOf("Part ${i + 1} of the story is told on this page, and how the") + river.drop(1), 50f, 100f))
        }
        val built = build(*pages.toTypedArray())
        val texts = texts(built.document!!)
        assertTrue(built.withoutRunning)
        assertEquals(4, texts.size)
        assertTrue(texts.none { "Annual report" in it })
        assertTrue(texts.all { it.startsWith("Part ") })
    }

    @Test
    fun aBooksChapterHeadsAndItsRomanPageNumbersAreLeftOutAndTheParagraphTheyCutIsJoined() {
        // The book's title over its left pages, each chapter's over three of its right ones (too few for half of them);
        // its first ten pages numbered in Roman numerals. A word on page 5 is broken over to page 6.
        val chapters = listOf("The Early Years", "The Middle Years", "The Late Years")
        val roman = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x")
        val pages = (0 until 18).map { i ->
            val head = if (i % 2 == 0) line("A Life in Three Parts", 50f, 20f) else line(chapters[i / 6], 400f, 20f)
            val text = when (i) {
                4 -> listOf("Page 5 of the story tells how she grew up by the river and how she bene-")
                5 -> listOf("fited from the long summers there.")
                else -> listOf("Page ${i + 1} of the story is told on this page, and how the") + river.drop(1)
            }
            page(i, listOf(head, line(roman.getOrElse(i) { "${i + 1}" }, 295f, 770f)) + paragraph(text, 50f, 100f))
        }
        val built = build(*pages.toTypedArray())
        val texts = texts(built.document!!)
        assertTrue(built.withoutRunning)
        assertEquals(17, texts.size)
        assertTrue(texts.all { it.startsWith("Page ") })
        assertTrue(texts[4].endsWith("how she benefited from the long summers there."))
    }

    @Test
    fun aTablesRowsAtTheTopAndBottomOfEachPageAndItsRepeatedHeaderStayWhileItsPageNumbersGo() {
        // A ledger from margin to margin, its header row repeated on each page, numbered at the foot.
        val pages = (0 until 4).map { p ->
            val lines = arrayListOf(line("Date", 50f, 40f), line("Description", 150f, 40f), line("Amount", 400f, 40f))
            var y = 57f
            var r = 0
            while (y < 740f) {
                val n = p * 41 + r
                lines += line("%02d/03".format(1 + n % 28), 50f, y)
                lines += line(listOf("Card payment", "Direct debit", "Transfer from savings", "Standing order")[n % 4], 150f, y)
                lines += line("%,d.%02d".format(100 + n * 37, n % 100), 400f, y)
                y += 17f
                r++
            }
            page(p, lines + line("Page ${p + 1} of 4", 280f, 770f))
        }
        val built = build(*pages.toTypedArray())
        val cells = built.document!!.blocks.flatMap { block ->
            when (block) {
                is FlowTable -> block.rows.flatMap { row -> row.flatMap { cell -> cell.map { it.text } } }
                is FlowParagraph -> listOf(block.text)
                is FlowPicture -> emptyList()
            }
        }
        assertTrue(built.withoutRunning)
        assertEquals(pages.flatMap { it.lines }.map { it.text }.filter { !it.startsWith("Page ") }, cells)
    }

    @Test
    fun aChaptersHeadOverEachOfItsPagesIsLeftOutAndTheParagraphItCutIsJoined() {
        // The head nearest the page's top changes with the chapter, every two pages, too few for half of them.
        val pages = (0 until 6).map { i ->
            val text = if (i == 2) listOf("When the spring came the fields by the river turned green and the") else listOf("children played on the banks after school.")
            page(i, listOf(line(listOf("Spring in the valley", "Summer in the valley", "Autumn in the valley")[i / 2], 50f, 20f)) + paragraph(text, 50f, 100f))
        }
        val texts = texts(build(*pages.toTypedArray()).document!!)
        assertTrue(texts.none { "valley" in it })
        assertEquals("When the spring came the fields by the river turned green and the children played on the banks after school.", texts[2])
        assertEquals(5, texts.size)
    }

    @Test
    fun photosWithOnlyARunningFooterUnderThemKeepTheirPicturesAndAreTold() {
        val pages = (0 until 4).map { p ->
            page(p, listOf(line("The Garden Journal", 40f, 770f), line("${p + 1}", 560f, 770f)), listOf(PagePicture("p$p.jpg", "i$p", 0f, 0f, width, height)))
        }
        assertEquals(listOf(0, 1, 2, 3), FlowBuilder.runningOnly(pages))
        assertEquals(listOf("[p0.jpg]", "[p1.jpg]", "[p2.jpg]", "[p3.jpg]"), texts(build(*pages.toTypedArray()).document!!))
    }

    @Test
    fun aDropCapGoesBackAtTheStartOfItsParagraphWhichStaysWhole() {
        // "T" three lines tall, the paragraph's first three lines beside it, the rest under it.
        val cap = line("T", 50f, 96f, size = 40f, width = 24f)
        val beside = listOf("he river runs past the old mill and under the stone bridge where", "the children used to fish in the long summer evenings after their", "school was over for the day, and the bells rang out across the")
            .mapIndexed { i, text -> line(text, 76f, 100f + i * 13f, width = 374f) }
        val under = paragraph(listOf("valley when the mill stopped for the night and the men went", "home."), 50f, 139f)
        val document = build(page(0, listOf(line("Chapter One", 50f, 50f, size = 20f), cap) + beside + under)).document!!
        assertEquals(listOf("Chapter One", "The river runs past the old mill and under the stone bridge where ${beside.drop(1).joinToString(" ") { it.text }} ${under.joinToString(" ") { it.text }}"), texts(document))
        assertEquals(listOf("Chapter One"), document.outline.map { it.title })
    }

    @Test
    fun capitalLettersAndRomanNumbersStandingBeforeTheirItemsAreTheirMarkers() {
        val items = listOf("I.", "II.", "III.", "A.", "B.").mapIndexed { i, marker ->
            listOf(line(marker, 60f, 50f + i * 40f), line("Item ${i + 1} of the list tells of the river and the mill by the old bridge,", 90f, 50f + i * 40f, width = 400f), line("and of the children.", 90f, 63f + i * 40f))
        }
        val paragraphs = build(page(0, items.flatten())).document!!.blocks.map { it as FlowParagraph }
        assertEquals(listOf("I.", "II.", "III.", "A.", "B."), paragraphs.map { it.marker })
        assertTrue(paragraphs.withIndex().all { (i, p) -> p.text == "Item ${i + 1} of the list tells of the river and the mill by the old bridge, and of the children." })
    }

    @Test
    fun aLanguageTheTextIsNotWrittenInIsLeftOut() {
        val arabic = listOf(line("يغطي هذا التقرير موسم الربيع في الحقول الشمالية", 50f, 50f, width = 400f))
        fun language(lines: List<SourceLine>, declared: String) = FlowBuilder.build(listOf(page(0, lines)), null, null, declared, "Test", emptyList()).document!!.language
        assertEquals(null, language(arabic, "en-US"))
        assertEquals("ar", language(arabic, "ar"))
        assertEquals("en-US", language(paragraph(river, 50f, 50f), "en-US"))
        assertEquals(null, language(paragraph(river, 50f, 50f), "ja"))
    }

    @Test
    fun aParagraphCutByThePageEndIsJoinedWithItsRestAndAFootnoteFollowsIt() {
        // Its last line full, as a line the page's end cuts is.
        val first = page(0, listOf(line(river[0], 50f, 650f, width = 400f), line(river[1], 50f, 663f, width = 400f), line("A note at the foot of the page.", 50f, 760f, size = 8f)))
        val second = page(1, paragraph(listOf("was over for the day. They went home when the bells rang out across", "the valley."), 50f, 50f))
        val third = page(2, paragraph(listOf("The next morning the mill was quiet."), 50f, 50f))
        val texts = texts(build(first, second, third).document!!)
        assertEquals(
            listOf(
                "${river[0]} ${river[1]} was over for the day. They went home when the bells rang out across the valley.",
                "A note at the foot of the page.",
                "The next morning the mill was quiet.",
            ),
            texts,
        )
    }

    @Test
    fun aHyphenEndingALineStaysWhereTheDocumentWritesTheWordWithIt() {
        val lines = paragraph(
            listOf(
                "It is self-evident that the river runs past the old mill, as every map of the",
                "valley shows and as the children who fished there knew well: it was self-",
                "evident to them, and the miller's exam-",
                "ple was followed by all.",
            ),
            50f, 50f,
        )
        assertEquals(
            listOf(
                "It is self-evident that the river runs past the old mill, as every map of the valley shows and as the children " +
                    "who fished there knew well: it was self-evident to them, and the miller's example was followed by all.",
            ),
            texts(build(page(0, lines)).document!!),
        )
    }

    @Test
    fun rowsOfCellsThatFollowEachOtherAreATable() {
        val cells = listOf(listOf("Name", "Age", "City"), listOf("Ann", "31", "Oslo"), listOf("Bob", "45", "Rome"))
        val table = cells.flatMapIndexed { row, texts -> texts.mapIndexed { column, text -> line(text, 50f + 150f * column, 300f + 15f * row) } }
        val lines = paragraph(river, 50f, 200f) + table + paragraph(river, 50f, 400f)
        val document = build(page(0, lines)).document!!
        assertEquals(listOf(river.joinToString(" "), "[table]", river.joinToString(" ")), texts(document))
        val found = document.blocks[1] as FlowTable
        assertEquals(cells, found.rows.map { row -> row.map { cell -> cell.joinToString(" ") { it.text } } })
    }

    @Test
    fun aTableWithCellsMissingIsReadARowAfterTheOtherNotAColumnAtATime() {
        // A head over two columns and empty cells: no row has as many cells as the next.
        val rows = listOf(
            listOf("Region" to 60f, "Spring" to 170f, "Notes" to 390f),
            listOf("Count" to 170f, "Change" to 280f),
            listOf("North" to 60f, "1,240" to 170f, "+8 %" to 280f, "Counted twice" to 390f),
            listOf("East" to 60f, "-" to 280f),
            listOf("South" to 60f, "860" to 170f, "-3 %" to 280f, "A short note." to 390f),
        )
        val cells = rows.flatMapIndexed { r, row -> row.map { (text, left) -> line(text, left, 100f + 25f * r) } }
        val document = build(page(0, paragraph(river, 50f, 40f) + cells + paragraph(river, 50f, 230f))).document!!
        assertEquals(listOf(river.joinToString(" ")) + rows.flatten().map { it.first } + river.joinToString(" "), texts(document))
    }

    @Test
    fun anArabicTableWithAmountsKeepsItsHeaderRowAndItsColumns() {
        // From the right: a name, then two amounts; the header row all words.
        val cells = listOf(listOf("الحقل", "الأنواع", "النباتات"), listOf("الشمالي", "12", "1240"), listOf("الشرقي", "17", "2015"))
        val table = cells.flatMapIndexed { row, texts ->
            texts.mapIndexed { column, text ->
                val right = 520f - 150f * column
                SourceLine(text, right - text.length * 5f, 300f + 15f * row, right, 312f + 15f * row, 10f, rtl = text.any(Char::isLetter))
            }
        }
        val found = build(page(0, table)).document!!.blocks.single() as FlowTable
        assertEquals(cells, found.rows.map { row -> row.map { cell -> cell.joinToString(" ") { it.text } } })
        assertTrue(found.rtl)
    }

    @Test
    fun aTableBesideTheNextColumnKeepsThatColumnsLinesOutOfItsCells() {
        // Two columns, 50-280 and 320-550: figures under the left one's words, the right one's words beside them.
        val left = paragraph(List(4) { "the left column has lines of its own that fill it" } + "and ends.", 50f, 100f, width = 230f)
        val cells = listOf(listOf("plain", "28.54", "10.02"), listOf("deep", "25.03", "7.76"), listOf("deeper", "24.52", "7.46"))
        val table = cells.flatMapIndexed { row, texts -> texts.mapIndexed { column, text -> line(text, 60f + 80f * column, 165f + 13f * row) } }
        val right = paragraph(List(8) { "the right column runs on beside the figures and" } + "ends here.", 320f, 100f, width = 230f)
        val document = build(page(0, left + table + right)).document!!
        assertEquals(listOf(left.joinToString(" ") { it.text }, "[table]", right.joinToString(" ") { it.text }), texts(document))
        assertEquals(cells, (document.blocks[1] as FlowTable).rows.map { row -> row.map { cell -> cell.joinToString(" ") { it.text } } })
    }

    /** [line] with its text in [parts], each a piece of text and the link it is in (null for none). */
    private fun linked(line: SourceLine, vararg parts: Pair<String, String?>): SourceLine {
        assertEquals(line.text, parts.joinToString("") { it.first })
        return line.copy(runs = parts.map { (text, link) -> FlowRun(text, link = link) })
    }

    /** [paragraph]'s links, each its words and where it leads: its runs with one link one after another, as one. */
    private fun links(paragraph: FlowParagraph): List<Pair<String, String>> {
        val found = ArrayList<Pair<String, String>>()
        var last: String? = null
        for (run in paragraph.runs) {
            val link = run.link
            if (link != null && link == last) found[found.size - 1] = found.last().first + run.text to link else if (link != null) found += run.text to link
            last = link
        }
        return found
    }

    @Test
    fun linksStayOnTheirWordsInAHeadingAListItemATableAndLinesJoinedAcrossAHyphen() {
        val heading = linked(line("Visit Usugami", 50f, 40f, size = 20f), "Visit " to null, "Usugami" to "https://usugami.example")
        val texts = listOf(
            "The river report is on the exam-",
            "ple site, two links side by side: onetwo, and a link",
            "ending a line, then the old mill records in the river",
            "archive of the town.",
        )
        val lines = paragraph(texts, 50f, 90f)
        val body = listOf(
            linked(lines[0], "The river report is on the " to null, "exam-" to "https://example.org"),
            linked(lines[1], "ple" to "https://example.org", " site, two links side by side: " to null, "one" to "https://one.example", "two" to "https://two.example", ", and a " to null, "link" to "https://link.example"),
            linked(lines[2], "ending a line, then the old mill records in the " to null, "river" to "https://archive.example"),
            linked(lines[3], "archive" to "https://archive.example", " of the town." to null),
        )
        val item = listOf(line("•", 60f, 200f), linked(line("Apples from the north orchard", 72f, 200f), "Apples from the " to null, "north orchard" to "https://orchard.example"))
        val cells = listOf(listOf("Name" to null, "Site" to null), listOf("Ann" to null, "ann.example" to "https://ann.example"), listOf("Bob" to null, "bob.example" to "mailto:bob@example.org"))
        val table = cells.flatMapIndexed { row, parts -> parts.mapIndexed { column, (text, link) -> linked(line(text, 50f + 150f * column, 260f + 15f * row), text to link) } }
        val document = build(page(0, listOf(heading) + body + item + table + paragraph(river, 50f, 340f))).document!!
        val blocks = document.blocks

        val title = blocks[0] as FlowParagraph
        assertEquals(1, title.heading)
        assertEquals(listOf("Usugami" to "https://usugami.example"), links(title))
        val joined = blocks[1] as FlowParagraph
        assertEquals("The river report is on the example site, two links side by side: onetwo, and a link ending a line, then the old mill records in the river archive of the town.", joined.text)
        assertEquals(
            listOf(
                "example" to "https://example.org", "one" to "https://one.example", "two" to "https://two.example",
                "link" to "https://link.example", "river archive" to "https://archive.example",
            ),
            links(joined),
        )
        // No link starts or ends with a space: the one joining "link" to the next line is in none.
        assertTrue(joined.runs.filter { it.link != null }.none { it.text.first().isWhitespace() || it.text.last().isWhitespace() })
        val listItem = blocks[2] as FlowParagraph
        assertEquals("•", listItem.marker)
        assertEquals(listOf("north orchard" to "https://orchard.example"), links(listItem))
        val rows = (blocks[3] as FlowTable).rows
        assertEquals(listOf("ann.example" to "https://ann.example"), links(rows[1][1].single()))
        assertEquals(listOf("bob.example" to "mailto:bob@example.org"), links(rows[2][1].single()))
        assertTrue(rows[0].all { cell -> cell.single().runs.all { it.link == null } })
        assertTrue((blocks[4] as FlowParagraph).runs.all { it.link == null })
    }

    @Test
    fun aWebAddressItsLinkShowsBrokenAtALinesEndIsJoinedWithoutASpace() {
        val mill = "https://mill.example/guide/start.html"
        val office = "https://openoffice.example/OpenOffice/"
        val lines = paragraph(
            listOf(
                "The guide to the mill is kept at https://mill.example/",
                "guide/start.html and the notes on it are in the Open",
                "Office file that the town keeps for all who ask.",
            ),
            50f, 90f,
        )
        val body = listOf(
            linked(lines[0], "The guide to the mill is kept at " to null, "https://mill.example/" to mill),
            linked(lines[1], "guide/start.html" to mill, " and the notes on it are in the " to null, "Open" to office),
            linked(lines[2], "Office" to office, " file that the town keeps for all who ask." to null),
        )
        val joined = build(page(0, body)).document!!.blocks.single() as FlowParagraph
        // Two words of a link that are in its address, but are no address themselves, keep their space.
        assertEquals("The guide to the mill is kept at $mill and the notes on it are in the Open Office file that the town keeps for all who ask.", joined.text)
        assertEquals(listOf(mill to mill, "Open Office" to office), links(joined))
    }

    @Test
    fun aPictureGoesWhereItStandsInItsColumn() {
        val left = listOf("The left column starts here and its words run", "on down the page in lines that fill it.")
        val below = listOf("Below the picture the left column goes on with", "more of its own words until it ends.")
        val right = (0 until 28).map { if (it % 2 == 0) "the right column has lines of its own that" else "fill it from its top to the bottom of it" }
        val lines = paragraph(left, 50f, 100f, width = 230f) + paragraph(below, 50f, 420f, width = 230f) +
            right.mapIndexed { i, text -> line(text, 320f, 100f + 13f * i, width = 230f) }
        val picture = PagePicture("p0001-1.jpg", "i0", 50f, 300f, 280f, 400f)
        val document = build(page(0, lines, listOf(picture))).document!!
        val texts = texts(document)
        assertEquals(4, texts.size)
        assertEquals(left.joinToString(" "), texts[0])
        assertEquals("[p0001-1.jpg]", texts[1])
        assertEquals(below.joinToString(" "), texts[2])
        assertTrue(texts[3].startsWith("the right column"))
        val shown = document.blocks[1] as FlowPicture
        assertEquals(230f, shown.width)
        assertEquals(100f, shown.height)
        assertFalse(shown.wholePage)
    }
}
