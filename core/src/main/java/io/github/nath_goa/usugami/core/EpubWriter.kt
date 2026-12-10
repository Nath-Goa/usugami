package io.github.nath_goa.usugami.core

import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Writes a [FlowDocument] as an EPUB 3.3 e-book, which EPUB 2 readers can also read: its text flows
 * to fit any screen, with its headings, lists, tables, pictures and web links, its table of
 * contents, and its title, author and language.
 */
object EpubWriter {
    /**
     * Writes [doc] into [out] as an EPUB, the pictures it shows read from the folder [media] (where
     * each [FlowPicture.file] is). [check] is called often and throws to stop. [modified] is when the
     * book is made, in milliseconds since 1970 (UTC): its dcterms:modified, to the second. Nothing
     * else in it changes from one run to the next: the same [doc], pictures and [modified] give the
     * same bytes.
     *
     * The book is split into a file for each chapter (at each top heading or top entry of the table
     * of contents, and before a file grows past about 200 KB, so readers stay quick), and a page drawn
     * as a picture has a file, and so a page, of its own. A picture whose file isn't in [media], or is
     * neither a JPEG nor a PNG, is left out; each picture is stored once however often it is shown.
     *
     * The EPUB is finished in [out], which is left open for the caller to close. Throws an
     * IOException when [out] can't be written or a picture's file can't be read.
     */
    fun write(doc: FlowDocument, media: File, out: OutputStream, check: () -> Unit, modified: Long = System.currentTimeMillis()) {
        val zip = FlowZip(out, modified, check)
        try {
            EpubBuilder(doc, FlowPictures(media), zip, check, modified).write()
            zip.finish()
        } catch (e: Throwable) {
            zip.abandon()
            throw e
        }
    }
}

/** One run of [EpubWriter.write]. */
private class EpubBuilder(
    private val doc: FlowDocument,
    private val pictures: FlowPictures,
    private val zip: FlowZip,
    private val check: () -> Unit,
    private val modified: Long,
) {
    /** An entry of the table of contents: its [title], its [level] (1 at the top, each at most one deeper than the one before) and the block it leads to. */
    private class Entry(val title: String, val level: Int, val block: Int)

    private val page = FlowPage(doc.pageWidth, doc.pageHeight)
    private val sizes = FlowSizes(doc)
    private val language = FlowXml.languageTag(doc.language)
    private val title = FlowXml.oneLine(doc.title) ?: FlowXml.oneLine(doc.name) ?: UNTITLED
    private val author = FlowXml.oneLine(doc.author)

    /** Whether most of the text is written right to left: the book's direction, which the others state. */
    private val rtl = mostlyRightToLeft()

    /** The table of contents: the outline's entries, else the headings; empty when there are neither. */
    private val entries = entries()

    /** The blocks a link leads to, which get an id. */
    private val anchored = entries.mapTo(HashSet()) { it.block }

    /** The blocks a chapter starts at: the top headings and the top entries of the table of contents. */
    private val starts = HashSet<Int>().apply {
        doc.blocks.forEachIndexed { index, block -> if (block is FlowParagraph && block.heading == 1) add(index) }
        entries.forEach { if (it.level == 1) add(it.block) }
    }

    /** The chapter each block went into (1 for the first file), 0 for one that wrote nothing. */
    private val chapterOf = IntArray(doc.blocks.size)
    private var chapters = 0
    private var chapterBytes = 0L
    private var chapterBlocks = 0
    private var chapterIsPage = false

    /** What the identifier is made from: the text's files, the pictures' checksums, the title, author and language. */
    private val digest = MessageDigest.getInstance("SHA-256")

    fun write() {
        zip.stored("mimetype", "application/epub+zip".toByteArray(Charsets.US_ASCII))
        zip.part("META-INF/container.xml", CONTAINER)
        zip.part("OEBPS/style.css", css())
        writeChapters()
        val crcs = StringBuilder()
        for (picture in pictures.all) {
            val crc = zip.copy("OEBPS/images/${picture.name}", picture.file)
            crcs.append(picture.name).append(' ').append(crc).append('\n')
        }
        digest.update(crcs.toString().toByteArray(Charsets.UTF_8))
        digest.update("$title\n${author.orEmpty()}\n${language.orEmpty()}".toByteArray(Charsets.UTF_8))
        val identifier = "urn:uuid:" + uuidOf(digest.digest())
        check()
        zip.part("OEBPS/nav.xhtml", nav())
        zip.part("OEBPS/toc.ncx", ncx(identifier))
        zip.part("OEBPS/content.opf", opf(identifier))
    }

    private fun mostlyRightToLeft(): Boolean {
        var right = 0L
        var left = 0L
        for (block in doc.blocks) {
            if (block !is FlowParagraph) continue
            val length = block.runs.sumOf { it.text.length.toLong() }
            if (block.rtl) right += length else left += length
        }
        return right > left
    }

    /**
     * The outline's entries (those leading to a block), else the headings, in reading order: a
     * table of contents an EPUB reader follows from start to end (a PDF's bookmarks may lead back).
     * Each gets a title (its block's text, or its page's number, when its own is empty) and a level
     * at most one deeper than the one before.
     */
    private fun entries(): List<Entry> {
        val count = doc.blocks.size
        val raw: List<Triple<String?, Int, Int>> = doc.outline.filter { it.block in 0 until count }.map { Triple(it.title, it.level, it.block) }
            .ifEmpty {
                doc.blocks.withIndex().mapNotNull { (index, block) ->
                    if (block is FlowParagraph && block.heading > 0) Triple(block.text, block.heading, index) else null
                }
            }
            .sortedBy { it.third }
        var previous = 0
        return raw.map { (title, level, block) ->
            val target = doc.blocks[block]
            val shown = FlowXml.oneLine(title) ?: (target as? FlowParagraph)?.let { FlowXml.oneLine(it.text) } ?: "${target.page + 1}"
            Entry(shown, level.coerceIn(1, previous + 1), block).also { previous = it.level }
        }
    }

    // The chapters.

    private fun writeChapters() {
        val html = StringBuilder()
        doc.blocks.forEachIndexed { index, block ->
            check()
            html.setLength(0)
            val id = if (index in anchored) "b$index" else null
            val wholePage = block is FlowPicture && block.wholePage
            when (block) {
                is FlowParagraph -> paragraph(html, block, id, inCell = false, outer = rtl)
                is FlowPicture -> picture(html, block, id)
                is FlowTable -> table(html, block, id)
            }
            // A link's target is there even when its block shows nothing.
            if (html.isEmpty() && id != null) html.append("<div id=\"").append(id).append("\"></div>\n")
            if (html.isEmpty()) return@forEachIndexed
            val bytes = html.toString().toByteArray(Charsets.UTF_8)
            val newChapter = chapters == 0 || chapterBlocks > 0 && (
                index in starts || wholePage || chapterIsPage || chapterBytes + bytes.size > CHAPTER_BYTES
                )
            if (newChapter) startChapter()
            chapterOf[index] = chapters
            chapterBlocks++
            chapterIsPage = wholePage
            chapterBytes += bytes.size
            zip.write(bytes)
            digest.update(bytes)
        }
        if (chapters == 0) startChapter()
        endChapter()
    }

    private fun chapterName(number: Int) = "ch" + number.toString().padStart(4, '0')

    private fun startChapter() {
        if (chapters > 0) endChapter()
        chapters++
        chapterBytes = 0
        chapterBlocks = 0
        chapterIsPage = false
        zip.begin("OEBPS/text/${chapterName(chapters)}.xhtml")
        val head = StringBuilder()
        head.append(XML_DECLARATION)
        htmlStart(head)
        head.append("<head>\n<title>")
        FlowXml.appendText(head, title)
        head.append("</title>\n<link rel=\"stylesheet\" type=\"text/css\" href=\"../style.css\"/>\n</head>\n<body>\n")
        zip.write(head.toString().toByteArray(Charsets.UTF_8))
    }

    private fun endChapter() {
        zip.write("</body>\n</html>\n".toByteArray(Charsets.UTF_8))
        zip.end()
    }

    /** `<html ...>` with the book's language and direction. */
    private fun htmlStart(out: StringBuilder, epub: Boolean = false) {
        out.append("<html xmlns=\"http://www.w3.org/1999/xhtml\"")
        if (epub) out.append(" xmlns:epub=\"http://www.idpf.org/2007/ops\"")
        if (language != null) out.append(" xml:lang=\"").append(language).append("\" lang=\"").append(language).append('"')
        if (rtl) out.append(" dir=\"rtl\"")
        out.append(">\n")
    }

    /**
     * [p] as a `p` (or `h1`-`h3`; in a table's cell always a `p`): its [id] if it has one, its
     * direction where it isn't the [outer] one's, its alignment, a list item's hanging indent, its
     * kind of typeface where it isn't the body's, and its size where it is clearly not the body's.
     * Its words with a link (see [FlowRun.link]) are in an `a` leading there. Nothing for a
     * paragraph with no text and no marker.
     */
    private fun paragraph(out: StringBuilder, p: FlowParagraph, id: String?, inCell: Boolean, outer: Boolean) {
        val marker = p.marker?.let(FlowXml::oneLine)
        if (marker == null && p.runs.none { FlowXml.clean(it.text).isNotEmpty() }) return
        val level = if (inCell) 0 else p.heading.coerceIn(0, 3)
        val tag = if (level > 0) "h$level" else "p"
        out.append('<').append(tag)
        if (id != null) out.append(" id=\"").append(id).append('"')
        if (p.rtl != outer) out.append(if (p.rtl) " dir=\"rtl\"" else " dir=\"ltr\"")
        val classes = ArrayList<String>(3)
        when (p.align) {
            BlockAlign.START -> Unit
            BlockAlign.CENTER -> classes += "center"
            BlockAlign.END -> classes += if (p.rtl) "left" else "right"
        }
        if (marker != null) classes += "hang" + hangWidth(marker) + if (p.rtl) "r" else ""
        if (p.family != doc.bodyFamily) classes += familyClass(p.family)
        if (classes.isNotEmpty()) out.append(" class=\"").append(classes.joinToString(" ")).append('"')
        if (level == 0) {
            sizes.own(p.size, sizes.body)?.let { size ->
                val percent = (size / sizes.body * 100f).coerceIn(50f, 250f)
                out.append(" style=\"font-size: ").append(FlowXml.decimal(Math.round(percent / 5f) * 5f, 0)).append("%\"")
            }
        }
        out.append('>')
        if (marker != null) {
            FlowXml.appendText(out, marker)
            out.append(' ')
        }
        // The link open: runs one after another with the same link are in one `a`, around their own styles.
        var open: String? = null
        for (run in p.runs) {
            val text = FlowXml.clean(run.text)
            if (text.isEmpty()) continue
            val link = run.link?.let(WebLinks::address)
            if (link != open) {
                if (open != null) out.append("</a>")
                if (link != null) {
                    out.append("<a href=\"")
                    FlowXml.appendAttribute(out, link)
                    out.append("\">")
                }
                open = link
            }
            // A heading is bold by itself.
            val bold = run.bold && level == 0
            if (bold) out.append("<strong>")
            if (run.italic) out.append("<em>")
            if (run.raised) out.append("<sup>")
            lines(out, text)
            if (run.raised) out.append("</sup>")
            if (run.italic) out.append("</em>")
            if (bold) out.append("</strong>")
        }
        if (open != null) out.append("</a>")
        out.append("</").append(tag).append(">\n")
    }

    /** [text] with its line breaks as `br` and its tabs as tabs that keep their width. */
    private fun lines(out: StringBuilder, text: String) {
        var i = 0
        val plain = StringBuilder()
        fun flush() {
            FlowXml.appendText(out, plain.toString())
            plain.setLength(0)
        }
        while (i < text.length) {
            when (val c = text[i]) {
                '\r', '\n' -> {
                    flush()
                    out.append("<br/>")
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                }
                '\t' -> {
                    flush()
                    out.append("<span class=\"tab\">&#x9;</span>")
                }
                else -> plain.append(c)
            }
            i++
        }
        flush()
    }

    /** The hanging indent's class for [marker]: 1 for a bullet or "3.", 2 for "12.3" or "(iv)", 3 for longer. */
    private fun hangWidth(marker: String): Int {
        val length = marker.codePointCount(0, marker.length)
        return when {
            length <= 2 -> 1
            length <= 4 -> 2
            else -> 3
        }
    }

    private fun familyClass(family: FlowFamily) = when (family) {
        FlowFamily.SERIF -> "serif"
        FlowFamily.SANS -> "sans"
        FlowFamily.MONO -> "mono"
    }

    /** [p] as an `img` in a block of its own, as wide against the screen as it was against the PDF's text; a page drawn as a picture fills the screen. */
    private fun picture(out: StringBuilder, p: FlowPicture, id: String?) {
        val found = pictures.find(p.file) ?: return
        out.append("<div class=\"").append(if (p.wholePage) "page" else "picture").append('"')
        if (id != null) out.append(" id=\"").append(id).append('"')
        out.append("><img src=\"../images/").append(found.name).append("\" alt=\"\"")
        if (!p.wholePage) {
            val (width, _) = page.pictureSize(p, { found.pixels })
            val percent = (width / page.textWidth * 100f).coerceIn(1f, 100f)
            out.append(" style=\"width: ").append(FlowXml.decimal(percent, 1)).append("%\"")
        }
        out.append("/></div>\n")
    }

    /** [t] as a `table` of equal columns, a row with fewer cells than the others filled with empty ones. */
    private fun table(out: StringBuilder, t: FlowTable, id: String?) {
        val columns = t.rows.maxOfOrNull { it.size } ?: 0
        if (columns == 0) return
        out.append("<table")
        if (id != null) out.append(" id=\"").append(id).append('"')
        if (t.rtl != rtl) out.append(if (t.rtl) " dir=\"rtl\"" else " dir=\"ltr\"")
        out.append(">\n<tbody>\n")
        for (row in t.rows) {
            check()
            out.append("<tr>")
            for (column in 0 until columns) {
                out.append("<td>")
                for (p in row.getOrNull(column).orEmpty()) paragraph(out, p, null, inCell = true, outer = t.rtl)
                out.append("</td>")
            }
            out.append("</tr>\n")
        }
        out.append("</tbody>\n</table>\n")
    }

    // The book's other files.

    private fun css(): String {
        val body = when (doc.bodyFamily) {
            FlowFamily.SERIF -> "serif"
            FlowFamily.SANS -> "sans-serif"
            FlowFamily.MONO -> "monospace"
        }
        fun em(level: Int) = FlowXml.decimal((sizes.heading(level) / sizes.body).coerceIn(1f, 3f), 2)
        return """
            |body { font-family: $body; overflow-wrap: break-word; word-wrap: break-word; }
            |p { margin: 0 0 0.6em 0; text-indent: 0; }
            |h1, h2, h3 { font-weight: bold; margin: 1em 0 0.5em 0; text-indent: 0; page-break-after: avoid; break-after: avoid; }
            |h1 { font-size: ${em(1)}em; }
            |h2 { font-size: ${em(2)}em; }
            |h3 { font-size: ${em(3)}em; }
            |.center { text-align: center; }
            |.left { text-align: left; }
            |.right { text-align: right; }
            |.serif { font-family: serif; }
            |.sans { font-family: sans-serif; }
            |.mono { font-family: monospace; }
            |.hang1 { margin-left: 1.5em; text-indent: -1.5em; }
            |.hang2 { margin-left: 2.5em; text-indent: -2.5em; }
            |.hang3 { margin-left: 3.5em; text-indent: -3.5em; }
            |.hang1r { margin-right: 1.5em; text-indent: -1.5em; }
            |.hang2r { margin-right: 2.5em; text-indent: -2.5em; }
            |.hang3r { margin-right: 3.5em; text-indent: -3.5em; }
            |.tab { white-space: pre; }
            |sup { font-size: 0.7em; vertical-align: super; line-height: 0; }
            |div.picture { margin: 0.6em 0; text-align: center; text-indent: 0; }
            |div.picture img { max-width: 100%; height: auto; }
            |div.page { margin: 0; padding: 0; text-align: center; text-indent: 0; }
            |div.page img { max-width: 100%; max-height: 100vh; height: auto; }
            |table { border-collapse: collapse; width: 100%; table-layout: fixed; margin: 0.6em 0; }
            |td { border: 1px solid #808080; padding: 0.2em 0.4em; vertical-align: top; }
            |td p { margin: 0; }
            |
        """.trimMargin()
    }

    /** Where [entry] leads, from the book's folder: its chapter's file, at its block. */
    private fun href(entry: Entry?): String {
        val chapter = entry?.let { chapterOf[it.block] }?.takeIf { it > 0 } ?: 1
        val file = "text/${chapterName(chapter)}.xhtml"
        return if (entry == null || entry.block !in anchored) file else "$file#b${entry.block}"
    }

    /** The table of contents, or one entry (the book's title, at its start) when there is none. */
    private fun shownEntries(): List<Entry?> = entries.ifEmpty { listOf(null) }

    private fun nav(): String {
        val out = StringBuilder()
        out.append(XML_DECLARATION)
        htmlStart(out, epub = true)
        out.append("<head>\n<title>")
        FlowXml.appendText(out, title)
        out.append("</title>\n</head>\n<body>\n<nav epub:type=\"toc\" id=\"toc\">\n")
        var depth = 0
        for (entry in shownEntries()) {
            val level = entry?.level ?: 1
            if (level > depth) {
                out.append("<ol>\n")
                depth = level
            } else {
                out.append("</li>\n")
                while (depth > level) {
                    out.append("</ol>\n</li>\n")
                    depth--
                }
            }
            out.append("<li><a href=\"").append(href(entry)).append("\">")
            FlowXml.appendText(out, entry?.title ?: title)
            out.append("</a>")
        }
        out.append("</li>\n")
        while (depth > 1) {
            out.append("</ol>\n</li>\n")
            depth--
        }
        out.append("</ol>\n</nav>\n</body>\n</html>\n")
        return out.toString()
    }

    private fun ncx(identifier: String): String {
        val shown = shownEntries()
        val out = StringBuilder()
        out.append(XML_DECLARATION)
        out.append("<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\" version=\"2005-1\"")
        if (language != null) out.append(" xml:lang=\"").append(language).append('"')
        out.append(">\n<head>\n<meta name=\"dtb:uid\" content=\"").append(identifier).append("\"/>\n")
        out.append("<meta name=\"dtb:depth\" content=\"").append(shown.maxOf { it?.level ?: 1 }).append("\"/>\n")
        out.append("<meta name=\"dtb:totalPageCount\" content=\"0\"/>\n<meta name=\"dtb:maxPageNumber\" content=\"0\"/>\n</head>\n")
        out.append("<docTitle><text>")
        FlowXml.appendText(out, title)
        out.append("</text></docTitle>\n")
        if (author != null) {
            out.append("<docAuthor><text>")
            FlowXml.appendText(out, author)
            out.append("</text></docAuthor>\n")
        }
        out.append("<navMap>\n")
        // Entries leading to the same place share their place in the reading order, as NCX wants.
        val order = HashMap<String, Int>()
        var depth = 0
        shown.forEachIndexed { index, entry ->
            val level = entry?.level ?: 1
            if (level <= depth) {
                out.append("</navPoint>\n")
                while (depth > level) {
                    out.append("</navPoint>\n")
                    depth--
                }
            }
            depth = level
            val target = href(entry)
            val playOrder = order.getOrPut(target) { order.size + 1 }
            out.append("<navPoint id=\"n").append(index + 1).append("\" playOrder=\"").append(playOrder).append("\"><navLabel><text>")
            FlowXml.appendText(out, entry?.title ?: title)
            out.append("</text></navLabel><content src=\"").append(target).append("\"/>\n")
        }
        while (depth > 0) {
            out.append("</navPoint>\n")
            depth--
        }
        out.append("</navMap>\n</ncx>\n")
        return out.toString()
    }

    private fun opf(identifier: String): String {
        val out = StringBuilder()
        out.append(XML_DECLARATION)
        out.append("<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"book-id\"")
        if (language != null) out.append(" xml:lang=\"").append(language).append('"')
        out.append(">\n<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">\n")
        out.append("<dc:identifier id=\"book-id\">").append(identifier).append("</dc:identifier>\n")
        out.append("<dc:title>")
        FlowXml.appendText(out, title)
        out.append("</dc:title>\n<dc:language>").append(language ?: "und").append("</dc:language>\n")
        if (author != null) {
            out.append("<dc:creator>")
            FlowXml.appendText(out, author)
            out.append("</dc:creator>\n")
        }
        out.append("<meta property=\"dcterms:modified\">").append(FlowXml.date(modified)).append("</meta>\n</metadata>\n<manifest>\n")
        out.append("<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>\n")
        out.append("<item id=\"ncx\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/>\n")
        out.append("<item id=\"style\" href=\"style.css\" media-type=\"text/css\"/>\n")
        for (number in 1..chapters) {
            val name = chapterName(number)
            out.append("<item id=\"").append(name).append("\" href=\"text/").append(name).append(".xhtml\" media-type=\"application/xhtml+xml\"/>\n")
        }
        for (picture in pictures.all) {
            out.append("<item id=\"").append(picture.name.substringBefore('.')).append("\" href=\"images/").append(picture.name)
                .append("\" media-type=\"").append(picture.mediaType).append("\"/>\n")
        }
        out.append("</manifest>\n<spine toc=\"ncx\"")
        if (rtl) out.append(" page-progression-direction=\"rtl\"")
        out.append(">\n")
        for (number in 1..chapters) out.append("<itemref idref=\"").append(chapterName(number)).append("\"/>\n")
        out.append("</spine>\n</package>\n")
        return out.toString()
    }

    private companion object {
        /** A chapter's file grows to about this many bytes before the next block goes into a new one. */
        const val CHAPTER_BYTES = 200_000L

        /** The title of a book whose PDF has none and whose file's name is empty. */
        const val UNTITLED = "Untitled"

        const val XML_DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"

        val CONTAINER = """
            |<?xml version="1.0" encoding="UTF-8"?>
            |<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
            |<rootfiles>
            |<rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
            |</rootfiles>
            |</container>
            |
        """.trimMargin()

        /** A name-based UUID (version 5's layout) from [hash]'s first 16 bytes. */
        fun uuidOf(hash: ByteArray): UUID {
            val bytes = hash.copyOf(16)
            bytes[6] = (bytes[6].toInt() and 0x0F or 0x50).toByte()
            bytes[8] = (bytes[8].toInt() and 0x3F or 0x80).toByte()
            var most = 0L
            var least = 0L
            for (i in 0 until 8) most = most shl 8 or (bytes[i].toLong() and 0xFF)
            for (i in 8 until 16) least = least shl 8 or (bytes[i].toLong() and 0xFF)
            return UUID(most, least)
        }
    }
}
