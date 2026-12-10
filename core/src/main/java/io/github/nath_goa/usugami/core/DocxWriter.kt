package io.github.nath_goa.usugami.core

import java.io.File
import java.io.OutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Writes a [FlowDocument] as a Word document (.docx, Office Open XML) to edit: its text flows from
 * page to page, with its headings, lists, tables, pictures and web links, on pages the size of the
 * PDF's first, and its title, author and language in its properties.
 */
object DocxWriter {
    /**
     * Writes [doc] into [out] as a Word document, the pictures it shows read from the folder [media]
     * (where each [FlowPicture.file] is). [check] is called often and throws to stop. [modified] is
     * when the document is made, in milliseconds since 1970 (UTC): the time its properties give, to
     * the second. Nothing else in it changes from one run to the next: the same [doc], pictures and
     * [modified] give the same bytes.
     *
     * Its pages are the PDF's first page's size (made narrower, text and all, when wider than the 22
     * inches Word allows; cut shorter when longer), with margins of 2.54 cm (less on a small page). Headings use
     * Word's Heading 1-3 styles, a list item is its marker as written, a tab and its text under a
     * hanging indent, a table has equal columns and thin borders (one of more than the 63 columns
     * Word allows is written as its cells' paragraphs), and a picture is as large as it was on the
     * page but never larger than the text area. A page drawn as a picture fills a page of its own. A
     * picture whose file isn't in [media], or is neither a JPEG nor a PNG, is left out. Words with a
     * link (see [FlowRun.link]) are a hyperlink there, in Word's Hyperlink style, blue and underlined.
     *
     * The document is finished in [out], which is left open for the caller to close. Throws an
     * IOException when [out] can't be written or a picture's file can't be read.
     */
    fun write(doc: FlowDocument, media: File, out: OutputStream, check: () -> Unit, modified: Long = System.currentTimeMillis()) {
        val zip = FlowZip(out, modified, check)
        try {
            DocxBuilder(doc, FlowPictures(media), zip, check, modified).write()
            zip.finish()
        } catch (e: Throwable) {
            zip.abandon()
            throw e
        }
    }
}

/** One run of [DocxWriter.write]. */
private class DocxBuilder(
    private val doc: FlowDocument,
    private val pictures: FlowPictures,
    private val zip: FlowZip,
    private val check: () -> Unit,
    private val modified: Long,
) {
    private val page = FlowPage(doc.pageWidth, doc.pageHeight, longest = LONGEST_SIDE, shortest = SHORTEST_SIDE)
    private val sizes = FlowSizes(doc)
    private val language = FlowXml.languageTag(doc.language)

    /** Pictures' relationship ids by their name in the document, in the order they were first shown. */
    private val relationships = LinkedHashMap<String, String>()

    /** Web links' relationship ids by their address, in the order they were first used: one for each address however often it is used. */
    private val hyperlinks = LinkedHashMap<String, String>()

    /** The next relationship's number: rId1 and rId2 are the styles' and the settings'. */
    private var nextRelationship = 3
    private var drawings = 0

    /** Whether anything is in the document yet: a page break before the first thing would leave a page empty. */
    private var wroteAnything = false

    /** The next thing goes on a new page: the last was a page drawn as a picture. */
    private var breakBefore = false

    /** The last thing written was a table: Word would join a table right after it into one. */
    private var afterTable = false

    fun write() {
        zip.part("[Content_Types].xml", CONTENT_TYPES)
        zip.part("_rels/.rels", PACKAGE_RELATIONSHIPS)
        zip.part("docProps/core.xml", coreProperties())
        zip.part("docProps/app.xml", APP_PROPERTIES)
        zip.part("word/settings.xml", SETTINGS)
        zip.part("word/styles.xml", styles())
        zip.begin("word/document.xml")
        zip.write((XML_DECLARATION + DOCUMENT_START).toByteArray(Charsets.UTF_8))
        val xml = StringBuilder()
        for (block in doc.blocks) {
            check()
            xml.setLength(0)
            when (block) {
                is FlowParagraph -> paragraph(xml, block, inCell = false)
                is FlowPicture -> picture(xml, block)
                is FlowTable -> table(xml, block)
            }
            if (xml.isNotEmpty()) zip.write(xml.toString().toByteArray(Charsets.UTF_8))
        }
        xml.setLength(0)
        // Word's body ends with a paragraph.
        if (!wroteAnything || afterTable) xml.append("<w:p/>")
        section(xml)
        xml.append("</w:body>\n</w:document>\n")
        zip.write(xml.toString().toByteArray(Charsets.UTF_8))
        zip.end()
        for (picture in pictures.all) zip.copy("word/media/${picture.name}", picture.file)
        zip.part("word/_rels/document.xml.rels", documentRelationships())
    }

    // The document's parts besides its text.

    private fun coreProperties(): String {
        val out = StringBuilder(XML_DECLARATION)
        out.append(
            "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" " +
                "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:dcterms=\"http://purl.org/dc/terms/\" " +
                "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">",
        )
        // Only what the PDF says: no title it never had.
        property(out, "dc:title", doc.title)
        property(out, "dc:creator", doc.author)
        if (language != null) out.append("<dc:language>").append(language).append("</dc:language>")
        val date = FlowXml.date(modified)
        out.append("<dcterms:created xsi:type=\"dcterms:W3CDTF\">").append(date).append("</dcterms:created>")
        out.append("<dcterms:modified xsi:type=\"dcterms:W3CDTF\">").append(date).append("</dcterms:modified>")
        out.append("</cp:coreProperties>\n")
        return out.toString()
    }

    /** [value] on one line as [element], cut to the 255 characters Word's properties hold; nothing when there is none. */
    private fun property(out: StringBuilder, element: String, value: String?) {
        val line = FlowXml.oneLine(value) ?: return
        val cut = if (line.codePointCount(0, line.length) <= MAX_PROPERTY) line else line.substring(0, line.offsetByCodePoints(0, MAX_PROPERTY))
        out.append('<').append(element).append('>')
        FlowXml.appendText(out, cut)
        out.append("</").append(element).append('>')
    }

    private fun styles(): String {
        val out = StringBuilder(XML_DECLARATION)
        out.append("<w:styles xmlns:w=\"").append(W).append("\">")
        out.append("<w:docDefaults><w:rPrDefault><w:rPr>")
        out.append("<w:rFonts w:ascii=\"").append(font(doc.bodyFamily)).append("\" w:hAnsi=\"").append(font(doc.bodyFamily)).append("\"/>")
        val body = halfPoints(sizes.body)
        out.append("<w:sz w:val=\"").append(body).append("\"/><w:szCs w:val=\"").append(body).append("\"/>")
        if (language != null) {
            out.append("<w:lang w:val=\"").append(language).append('"')
            if (FlowXml.isEastAsian(language)) out.append(" w:eastAsia=\"").append(language).append('"')
            if (FlowXml.isRightToLeft(language)) out.append(" w:bidi=\"").append(language).append('"')
            out.append("/>")
        }
        out.append("</w:rPr></w:rPrDefault>")
        out.append("<w:pPrDefault><w:pPr><w:spacing w:after=\"").append(twips(sizes.body * page.scale * 0.6f))
            .append("\" w:line=\"264\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>")
        out.append("<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>")
        for (level in 1..3) {
            val size = halfPoints(sizes.heading(level))
            out.append("<w:style w:type=\"paragraph\" w:styleId=\"Heading").append(level).append("\"><w:name w:val=\"heading ").append(level)
                .append("\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:uiPriority w:val=\"9\"/><w:qFormat/>")
                .append("<w:pPr><w:keepNext/><w:keepLines/><w:spacing w:before=\"").append(twips(sizes.heading(level) * page.scale * 0.8f))
                .append("\" w:after=\"").append(twips(sizes.heading(level) * page.scale * 0.4f)).append("\"/><w:outlineLvl w:val=\"")
                .append(level - 1).append("\"/></w:pPr><w:rPr><w:b/><w:bCs/><w:sz w:val=\"").append(size).append("\"/><w:szCs w:val=\"")
                .append(size).append("\"/></w:rPr></w:style>")
        }
        out.append(
            "<w:style w:type=\"character\" w:default=\"1\" w:styleId=\"DefaultParagraphFont\"><w:name w:val=\"Default Paragraph Font\"/>" +
                "<w:uiPriority w:val=\"1\"/><w:semiHidden/><w:unhideWhenUsed/></w:style>" +
                "<w:style w:type=\"table\" w:default=\"1\" w:styleId=\"TableNormal\"><w:name w:val=\"Normal Table\"/><w:uiPriority w:val=\"99\"/>" +
                "<w:semiHidden/><w:unhideWhenUsed/><w:tblPr><w:tblInd w:w=\"0\" w:type=\"dxa\"/><w:tblCellMar><w:top w:w=\"0\" w:type=\"dxa\"/>" +
                "<w:left w:w=\"108\" w:type=\"dxa\"/><w:bottom w:w=\"0\" w:type=\"dxa\"/><w:right w:w=\"108\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr></w:style>" +
                // Word's own style for a link's words: blue and underlined.
                "<w:style w:type=\"character\" w:styleId=\"$HYPERLINK\"><w:name w:val=\"$HYPERLINK\"/><w:basedOn w:val=\"DefaultParagraphFont\"/>" +
                "<w:uiPriority w:val=\"99\"/><w:unhideWhenUsed/><w:rPr><w:color w:val=\"0563C1\"/><w:u w:val=\"single\"/></w:rPr></w:style>",
        )
        out.append("</w:styles>\n")
        return out.toString()
    }

    private fun documentRelationships(): String {
        val out = StringBuilder(XML_DECLARATION)
        out.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        out.append("<Relationship Id=\"rId1\" Type=\"").append(RELATIONSHIP).append("styles\" Target=\"styles.xml\"/>")
        out.append("<Relationship Id=\"rId2\" Type=\"").append(RELATIONSHIP).append("settings\" Target=\"settings.xml\"/>")
        for ((name, id) in relationships) {
            out.append("<Relationship Id=\"").append(id).append("\" Type=\"").append(RELATIONSHIP).append("image\" Target=\"media/")
                .append(name).append("\"/>")
        }
        for ((address, id) in hyperlinks) {
            out.append("<Relationship Id=\"").append(id).append("\" Type=\"").append(RELATIONSHIP).append("hyperlink\" Target=\"")
            FlowXml.appendAttribute(out, address)
            out.append("\" TargetMode=\"External\"/>")
        }
        out.append("</Relationships>\n")
        return out.toString()
    }

    /** The section's page: its size and turn, its margins. */
    private fun section(out: StringBuilder) {
        val width = twips(page.width)
        val height = twips(page.height)
        val margin = twips(page.margin)
        out.append("<w:sectPr><w:pgSz w:w=\"").append(width).append("\" w:h=\"").append(height).append('"')
        if (width > height) out.append(" w:orient=\"landscape\"")
        out.append("/><w:pgMar w:top=\"").append(margin).append("\" w:right=\"").append(margin).append("\" w:bottom=\"").append(margin)
            .append("\" w:left=\"").append(margin).append("\" w:header=\"").append(margin / 2).append("\" w:footer=\"").append(margin / 2)
            .append("\" w:gutter=\"0\"/></w:sectPr>")
    }

    // The text.

    /**
     * [p] as a w:p: Heading 1-3 for a heading (outside a table's cell), its direction, alignment, a
     * list item's marker and tab under a hanging indent, and its runs with the kind of typeface and
     * size where they aren't its style's, those with a link in a w:hyperlink leading there. Nothing
     * for a paragraph with no text and no marker, outside a cell (a cell has a paragraph however empty).
     */
    private fun paragraph(out: StringBuilder, p: FlowParagraph, inCell: Boolean) {
        val marker = p.marker?.let(FlowXml::oneLine)
        if (!inCell && marker == null && p.runs.none { FlowXml.clean(it.text).isNotEmpty() }) return
        val level = if (inCell) 0 else p.heading.coerceIn(0, 3)
        val size = sizes.own(p.size, if (level > 0) sizes.heading(level) else sizes.body)?.let(::halfPoints)
        val font = if (p.family != doc.bodyFamily) font(p.family) else null
        val indent = marker?.let { hangingIndent(it, p.size.takeIf { s -> s.isFinite() && s > 0f } ?: sizes.body) }
        if (!inCell) beforeBlock(out)
        out.append("<w:p><w:pPr>")
        if (level > 0) out.append("<w:pStyle w:val=\"Heading").append(level).append("\"/>")
        if (!inCell) pageBreak(out)
        // The marker's tab goes to the hanging indent. In a right-to-left paragraph Word's "left" (of a
        // tab, an indent or w:jc) is its start, the right.
        if (indent != null) out.append("<w:tabs><w:tab w:val=\"left\" w:pos=\"").append(indent).append("\"/></w:tabs>")
        if (p.rtl) out.append("<w:bidi/>")
        if (inCell) out.append("<w:spacing w:after=\"0\"/>")
        if (indent != null) out.append("<w:ind w:left=\"").append(indent).append("\" w:hanging=\"").append(indent).append("\"/>")
        when (p.align) {
            BlockAlign.START -> Unit
            BlockAlign.CENTER -> out.append("<w:jc w:val=\"center\"/>")
            // In a right-to-left paragraph, Word's "right" is its end, the left.
            BlockAlign.END -> out.append("<w:jc w:val=\"right\"/>")
        }
        if (font != null || size != null || p.rtl) {
            out.append("<w:rPr>")
            runProperties(out, font, bold = false, italic = false, size = size, raised = false, rtl = p.rtl)
            out.append("</w:rPr>")
        }
        out.append("</w:pPr>")
        if (marker != null) {
            run(out, marker, font, bold = false, italic = false, size = size, raised = false, rtl = p.rtl && marker.hasRightToLeftLetter())
            out.append("<w:r>")
            if (font != null || size != null) {
                out.append("<w:rPr>")
                runProperties(out, font, bold = false, italic = false, size = size, raised = false, rtl = false)
                out.append("</w:rPr>")
            }
            out.append("<w:tab/></w:r>")
        }
        // The link open: runs one after another with the same link are in one w:hyperlink.
        var open: String? = null
        for (r in p.runs) {
            val text = FlowXml.clean(r.text)
            if (text.isEmpty()) continue
            val link = r.link?.let(WebLinks::address)
            if (link != open) {
                if (open != null) out.append("</w:hyperlink>")
                if (link != null) {
                    val id = hyperlinks.getOrPut(link) { "rId${nextRelationship++}" }
                    out.append("<w:hyperlink r:id=\"").append(id).append("\" w:history=\"1\">")
                }
                open = link
            }
            // A heading is bold by its style.
            run(
                out, text, font, bold = r.bold && level == 0, italic = r.italic, size = size, raised = r.raised,
                rtl = p.rtl && text.hasRightToLeftLetter(), link = link != null,
            )
        }
        if (open != null) out.append("</w:hyperlink>")
        out.append("</w:p>")
        if (!inCell) wroteAnything = true
    }

    private fun String.hasRightToLeftLetter(): Boolean {
        var found = false
        FlowXml.forEachKept(this) { if (!found && FlowXml.isRightToLeftLetter(it)) found = true }
        return found
    }

    /**
     * A w:r of [text] (cleaned already): its line breaks as w:br, its tabs as w:tab, the rest in w:t
     * pieces of at most [PIECE] characters; in the Hyperlink style when it is a [link]'s.
     */
    private fun run(out: StringBuilder, text: String, font: String?, bold: Boolean, italic: Boolean, size: Int?, raised: Boolean, rtl: Boolean, link: Boolean = false) {
        out.append("<w:r>")
        if (font != null || bold || italic || size != null || raised || rtl || link) {
            out.append("<w:rPr>")
            runProperties(out, font, bold, italic, size, raised, rtl, link)
            out.append("</w:rPr>")
        }
        val piece = StringBuilder()
        fun flush() {
            if (piece.isEmpty()) return
            out.append("<w:t xml:space=\"preserve\">")
            FlowXml.appendText(out, piece.toString())
            out.append("</w:t>")
            piece.setLength(0)
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when (c) {
                '\r', '\n' -> {
                    flush()
                    out.append("<w:br/>")
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                }
                '\t' -> {
                    flush()
                    out.append("<w:tab/>")
                }
                else -> {
                    // Never between the two halves of a pair.
                    if (piece.length >= PIECE && !Character.isLowSurrogate(c)) flush()
                    piece.append(c)
                }
            }
            i++
        }
        flush()
        out.append("</w:r>")
    }

    /** A w:rPr's content, in the order Word's schema has it: the Hyperlink style first when it is a [link]'s. */
    private fun runProperties(out: StringBuilder, font: String?, bold: Boolean, italic: Boolean, size: Int?, raised: Boolean, rtl: Boolean, link: Boolean = false) {
        if (link) out.append("<w:rStyle w:val=\"").append(HYPERLINK).append("\"/>")
        if (font != null) out.append("<w:rFonts w:ascii=\"").append(font).append("\" w:hAnsi=\"").append(font).append("\"/>")
        if (bold) out.append("<w:b/><w:bCs/>")
        if (italic) out.append("<w:i/><w:iCs/>")
        if (size != null) out.append("<w:sz w:val=\"").append(size).append("\"/><w:szCs w:val=\"").append(size).append("\"/>")
        if (raised) out.append("<w:vertAlign w:val=\"superscript\"/>")
        if (rtl) out.append("<w:rtl/>")
    }

    /** The hanging indent under a list item's [marker] at [size] points, in twips: room for the marker and a space, at least a quarter inch. */
    private fun hangingIndent(marker: String, size: Float): Int {
        val characters = marker.codePointCount(0, marker.length)
        val points = (characters * 0.6f + 0.5f) * size * page.scale
        return max(QUARTER_INCH, (ceil(points / 9f) * 9f * 20f).roundToInt())
    }

    /** Before a block of the body: an empty paragraph between two tables, which Word would otherwise join. */
    private fun beforeBlock(out: StringBuilder, table: Boolean = false) {
        if (afterTable && table) out.append("<w:p><w:pPr><w:spacing w:after=\"0\"/></w:pPr></w:p>")
        afterTable = false
    }

    /** A page break before this paragraph, when the last thing was a page drawn as a picture. */
    private fun pageBreak(out: StringBuilder) {
        if (breakBefore && wroteAnything) out.append("<w:pageBreakBefore/>")
        breakBefore = false
    }

    // Pictures and tables.

    /**
     * [p] inline in a centred paragraph of its own, as large as on the PDF's page but no larger than
     * the text area; a page drawn as a picture as large as fits, on a page of its own.
     */
    private fun picture(out: StringBuilder, p: FlowPicture) {
        val found = pictures.find(p.file) ?: return
        val (width, height) = page.pictureSize(
            p, { found.pixels },
            // Room for the paragraph's line under a page drawn as a picture.
            roomHeight = if (p.wholePage) page.textHeight * 0.96f else page.textHeight,
        )
        val id = relationships.getOrPut(found.name) { "rId${nextRelationship++}" }
        drawings++
        beforeBlock(out)
        if (p.wholePage) breakBefore = true
        out.append("<w:p><w:pPr>")
        pageBreak(out)
        val gap = if (p.wholePage) 0 else twips(sizes.body * page.scale * 0.6f)
        out.append("<w:spacing w:before=\"").append(gap).append("\" w:after=\"").append(gap).append("\" w:line=\"240\" w:lineRule=\"auto\"/>")
        out.append("<w:jc w:val=\"center\"/></w:pPr><w:r><w:drawing>")
        val cx = emu(width)
        val cy = emu(height)
        out.append("<wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\"><wp:extent cx=\"").append(cx).append("\" cy=\"").append(cy)
            .append("\"/><wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/><wp:docPr id=\"").append(drawings).append("\" name=\"Picture ")
            .append(drawings).append("\" descr=\"\"/><wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
            .append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic><pic:nvPicPr>")
            .append("<pic:cNvPr id=\"0\" name=\"").append(found.name).append("\"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed=\"")
            .append(id).append("\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"")
            .append(cx).append("\" cy=\"").append(cy).append("\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>")
            .append("</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>")
        if (p.wholePage) breakBefore = true
        wroteAnything = true
    }

    /**
     * [t] as a w:tbl across the text area, of equal columns with thin borders, a row with fewer cells
     * than the others filled with empty ones; right to left with w:bidiVisual. One of more columns
     * than Word allows is its cells' paragraphs one after another.
     */
    private fun table(out: StringBuilder, t: FlowTable) {
        val columns = t.rows.maxOfOrNull { it.size } ?: 0
        if (columns == 0) return
        if (columns > MAX_COLUMNS) {
            for (row in t.rows) for (cell in row) for (p in cell) paragraph(out, p, inCell = false)
            return
        }
        beforeBlock(out, table = true)
        if (breakBefore && wroteAnything) out.append("<w:p><w:pPr><w:pageBreakBefore/><w:spacing w:after=\"0\"/></w:pPr></w:p>")
        breakBefore = false
        val width = twips(page.textWidth)
        val column = width / columns
        val widths = List(columns) { if (it == columns - 1) width - column * (columns - 1) else column }
        out.append("<w:tbl><w:tblPr>")
        if (t.rtl) out.append("<w:bidiVisual/>")
        out.append("<w:tblW w:w=\"").append(width).append("\" w:type=\"dxa\"/><w:tblBorders>")
        for (side in listOf("top", "left", "bottom", "right", "insideH", "insideV")) {
            out.append("<w:").append(side).append(" w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"808080\"/>")
        }
        out.append("</w:tblBorders><w:tblLayout w:type=\"fixed\"/></w:tblPr><w:tblGrid>")
        for (w in widths) out.append("<w:gridCol w:w=\"").append(w).append("\"/>")
        out.append("</w:tblGrid>")
        for (row in t.rows) {
            check()
            out.append("<w:tr>")
            for (index in 0 until columns) {
                out.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(widths[index]).append("\" w:type=\"dxa\"/></w:tcPr>")
                val cell = row.getOrNull(index).orEmpty()
                if (cell.isEmpty()) out.append("<w:p><w:pPr><w:spacing w:after=\"0\"/></w:pPr></w:p>")
                for (p in cell) paragraph(out, p, inCell = true)
                out.append("</w:tc>")
            }
            out.append("</w:tr>")
        }
        out.append("</w:tbl>")
        afterTable = true
        wroteAnything = true
    }

    private fun font(family: FlowFamily) = when (family) {
        FlowFamily.SERIF -> "Times New Roman"
        FlowFamily.SANS -> "Arial"
        FlowFamily.MONO -> "Courier New"
    }

    /** [points] (of the PDF, made smaller with its page) in Word's half points, within the sizes Word has. */
    private fun halfPoints(points: Float): Int = (points * page.scale * 2f).roundToInt().coerceIn(2, 3276)

    /** [points] in DrawingML's English Metric Units, at least one. */
    private fun emu(points: Float): Long = max((points * 12_700.0).roundToLong(), 1L)

    private companion object {
        /** The longest side of a page Word has: 22 inches. */
        const val LONGEST_SIDE = 1584f

        /** The shortest side a page gets: an inch. */
        const val SHORTEST_SIDE = 72f

        /** The most columns a Word table has. */
        const val MAX_COLUMNS = 63

        /** The most characters a property (title, author) holds in Word. */
        const val MAX_PROPERTY = 255

        /** The longest w:t written: a word of any length goes in pieces, which Word joins again. */
        const val PIECE = 8192

        const val QUARTER_INCH = 360

        /** The id and name of the character style of a link's words, as Word names its own. */
        const val HYPERLINK = "Hyperlink"

        const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        const val RELATIONSHIP = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/"
        const val XML_DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"

        const val DOCUMENT_START = "<w:document xmlns:w=\"$W\" " +
            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
            "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" " +
            "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
            "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><w:body>"

        const val CONTENT_TYPES = XML_DECLARATION +
            "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>" +
            "<Default Extension=\"png\" ContentType=\"image/png\"/>" +
            "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
            "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
            "<Override PartName=\"/word/settings.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml\"/>" +
            "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>" +
            "<Override PartName=\"/docProps/app.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.extended-properties+xml\"/>" +
            "</Types>\n"

        const val PACKAGE_RELATIONSHIPS = XML_DECLARATION +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"${RELATIONSHIP}officeDocument\" Target=\"word/document.xml\"/>" +
            "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>" +
            "<Relationship Id=\"rId3\" Type=\"${RELATIONSHIP}extended-properties\" Target=\"docProps/app.xml\"/>" +
            "</Relationships>\n"

        const val APP_PROPERTIES = XML_DECLARATION +
            "<Properties xmlns=\"http://schemas.openxmlformats.org/officeDocument/2006/extended-properties\">" +
            "<Application>Usugami</Application></Properties>\n"

        // Without Word's compatibility mode 15, Word opens the document in an older version's mode.
        const val SETTINGS = XML_DECLARATION +
            "<w:settings xmlns:w=\"$W\"><w:defaultTabStop w:val=\"720\"/>" +
            "<w:compat><w:compatSetting w:name=\"compatibilityMode\" w:uri=\"http://schemas.microsoft.com/office/word\" w:val=\"15\"/></w:compat>" +
            "</w:settings>\n"
    }
}
