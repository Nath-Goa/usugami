package io.github.nath_goa.usugami.core

import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// What EpubWriter and DocxWriter share: text made safe for XML, the folder of pictures, the page they
// lay the text out on, the sizes they set it in, and the ZIP file both formats are.

/** Text for XML: escaped, and without the characters XML 1.0 can't hold. */
internal object FlowXml {
    /**
     * Whether a writer keeps [codePoint]: XML 1.0 holds it and it is text. Left out are the control
     * characters but tab, line feed and carriage return; the C1 controls, which XML only discourages
     * and no text means; surrogates, which come alone (a pair is one code point); and non-characters
     * such as U+FFFE.
     */
    fun isKept(codePoint: Int): Boolean = when {
        codePoint == 0x9 || codePoint == 0xA || codePoint == 0xD -> true
        codePoint < 0x20 -> false
        codePoint in 0x7F..0x9F -> false
        codePoint in 0xD800..0xDFFF -> false
        codePoint in 0xFDD0..0xFDEF -> false
        codePoint and 0xFFFE == 0xFFFE -> false
        else -> codePoint <= 0x10FFFF
    }

    /** Calls [use] with each code point of [text] that [isKept], in order; a lone surrogate is left out. */
    inline fun forEachKept(text: String, use: (Int) -> Unit) {
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val code = if (Character.isHighSurrogate(c) && i + 1 < text.length && Character.isLowSurrogate(text[i + 1])) {
                Character.toCodePoint(c, text[i + 1])
            } else {
                c.code
            }
            i += Character.charCount(code)
            if (isKept(code)) use(code)
        }
    }

    /** [text] without what [isKept] leaves out. */
    fun clean(text: String): String {
        val out = StringBuilder(text.length)
        forEachKept(text) { out.appendCodePoint(it) }
        return out.toString()
    }

    /**
     * [text] for a title or a name, on one line: [clean], each run of white space (line breaks and
     * tabs too) one space, without spaces at either end; null when nothing is left.
     */
    fun oneLine(text: String?): String? {
        if (text == null) return null
        val out = StringBuilder(text.length)
        var space = false
        forEachKept(text) { code ->
            if (Character.isWhitespace(code)) {
                space = out.isNotEmpty()
            } else {
                if (space) out.append(' ')
                space = false
                out.appendCodePoint(code)
            }
        }
        return out.toString().ifEmpty { null }
    }

    /**
     * Appends [text] as XML character data: what [isKept] leaves out left out, & < > escaped (so
     * nothing in it can end a section or start a tag), a carriage return as a reference (written as
     * itself, it would be read back as a line feed).
     */
    fun appendText(out: StringBuilder, text: String) {
        forEachKept(text) { code ->
            when (code) {
                '&'.code -> out.append("&amp;")
                '<'.code -> out.append("&lt;")
                '>'.code -> out.append("&gt;")
                '\r'.code -> out.append("&#xD;")
                else -> out.appendCodePoint(code)
            }
        }
    }

    /**
     * Appends [text] as an attribute's value between double quotes: as [appendText], and " escaped,
     * and tab and line feed as references (written as themselves, they would be read back as spaces).
     */
    fun appendAttribute(out: StringBuilder, text: String) {
        forEachKept(text) { code ->
            when (code) {
                '&'.code -> out.append("&amp;")
                '<'.code -> out.append("&lt;")
                '>'.code -> out.append("&gt;")
                '"'.code -> out.append("&quot;")
                '\t'.code -> out.append("&#x9;")
                '\n'.code -> out.append("&#xA;")
                '\r'.code -> out.append("&#xD;")
                else -> out.appendCodePoint(code)
            }
        }
    }

    private val LANGUAGE = Regex("[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8})*")

    /** [language] when it looks like a BCP 47 tag ("en", "pt-BR", "zh-Hant-TW"), else null. */
    fun languageTag(language: String?): String? = language?.trim()?.takeIf { it.length <= 64 && LANGUAGE.matches(it) }

    /** Whether text in [tag]'s language is written right to left (Arabic, Hebrew, Persian, Urdu...). */
    fun isRightToLeft(tag: String): Boolean = tag.substringBefore('-').lowercase(Locale.ROOT) in RIGHT_TO_LEFT

    /** Whether [tag]'s language is Chinese, Japanese or Korean. */
    fun isEastAsian(tag: String): Boolean = tag.substringBefore('-').lowercase(Locale.ROOT) in EAST_ASIAN

    private val RIGHT_TO_LEFT = setOf("ar", "arc", "ckb", "dv", "fa", "he", "iw", "ji", "ps", "sd", "syr", "ug", "ur", "yi")
    private val EAST_ASIAN = setOf("ja", "ko", "zh")

    /** Whether [codePoint] is a letter written right to left (Hebrew, Arabic, Syriac, Thaana, N'Ko...). */
    fun isRightToLeftLetter(codePoint: Int): Boolean = when (Character.getDirectionality(codePoint)) {
        Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> true
        else -> false
    }

    /** [value] with at most [places] decimals and none it doesn't need, in any language's settings: "45.5", "100". */
    fun decimal(value: Float, places: Int): String =
        BigDecimal(value.toDouble()).setScale(places, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    /** [millis] (since 1970, UTC) to the second, as W3C dates are written: "2026-12-04T09:30:00Z"; kept within years 1970 to 9999. */
    fun date(millis: Long): String {
        val time = LocalDateTime.ofEpochSecond(Math.floorDiv(millis, 1000L).coerceIn(0L, LAST_SECOND), 0, ZoneOffset.UTC)
        return String.format(
            Locale.ROOT, "%04d-%02d-%02dT%02d:%02d:%02dZ",
            time.year, time.monthValue, time.dayOfMonth, time.hour, time.minute, time.second,
        )
    }

    /** 9999-12-31T23:59:59Z. */
    private const val LAST_SECOND = 253_402_300_799L
}

/**
 * The pictures a document shows, from its folder of pictures. Each file is looked at once, when it
 * is first shown, and gets the name it has in the file written ("image1.jpg", "image2.png", in the
 * order they are first shown), so a name from the folder never reaches a ZIP entry or a link.
 */
internal class FlowPictures(private val folder: File) {
    /** A picture to put in the file: [file] on disk, [name] in the file written; a PNG when [png], else a JPEG. */
    class Picture(val name: String, val file: File, val png: Boolean) {
        val mediaType: String get() = if (png) "image/png" else "image/jpeg"

        /** Its width and height in pixels, from its header; null when the header doesn't say. */
        val pixels: Pair<Int, Int>? by lazy { pixelSize(file, png) }
    }

    private val looked = HashMap<String, Picture?>()
    private val found = ArrayList<Picture>()

    /** The pictures [find] found, in the order they were first shown. */
    val all: List<Picture> get() = found

    /**
     * The picture that [file] names, or null when there is none to show: a name with a folder in it,
     * no such file, or a file that is neither a JPEG nor a PNG. Such a picture is left out rather
     * than the whole document failing over it. Throws an IOException when the file is there but
     * can't be read.
     */
    fun find(file: String): Picture? {
        if (looked.containsKey(file)) return looked[file]
        val picture = look(file)?.let { png ->
            Picture("image${found.size + 1}.${if (png) "png" else "jpg"}", File(folder, file), png).also { found += it }
        }
        looked[file] = picture
        return picture
    }

    /** Whether [name] in the folder is a PNG (true) or a JPEG (false); null when it is neither, or not a file of the folder. */
    private fun look(name: String): Boolean? {
        if (name.isEmpty() || name == "." || name == ".." || name.any { it == '/' || it == '\\' || it == ':' || it.code < 0x20 }) return null
        val file = File(folder, name)
        if (!file.isFile) return null
        val head = ByteArray(8)
        val read = file.inputStream().use { input ->
            var total = 0
            while (total < head.size) {
                val n = input.read(head, total, head.size - total)
                if (n < 0) break
                total += n
            }
            total
        }
        return when {
            read == 8 && head.contentEquals(PNG_SIGNATURE) -> true
            read >= 3 && Jpeg.isJpeg(head) -> false
            else -> null
        }
    }

    private companion object {
        val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)

        /** How much of a JPEG is read for its size: its frame header comes after the metadata, which can be long. */
        const val HEADER_BYTES = 256 * 1024

        fun pixelSize(file: File, png: Boolean): Pair<Int, Int>? = try {
            val head = file.inputStream().use { input ->
                val bytes = ByteArray(if (png) 24 else HEADER_BYTES)
                var total = 0
                while (total < bytes.size) {
                    val n = input.read(bytes, total, bytes.size - total)
                    if (n < 0) break
                    total += n
                }
                bytes.copyOf(total)
            }
            val size = if (png) {
                if (head.size < 24) null else int32(head, 16) to int32(head, 20)
            } else {
                Jpeg.parse(head).let { it.width to it.height }
            }
            size?.takeIf { it.first > 0 && it.second > 0 }
        } catch (_: Exception) {
            null
        }

        fun int32(bytes: ByteArray, at: Int): Int =
            (bytes[at].toInt() and 0xFF shl 24) or (bytes[at + 1].toInt() and 0xFF shl 16) or
                (bytes[at + 2].toInt() and 0xFF shl 8) or (bytes[at + 3].toInt() and 0xFF)
    }
}

/**
 * The page a document is laid out on: the PDF's first page, [width] × [height] points, each side
 * between [shortest] and [longest]; an A4 page when the PDF's size makes no sense. A page wider than
 * [longest] is made narrower by [scale], and so are its text's and pictures' sizes, which were set
 * for its width; a page only too long is cut shorter, as the text flows on to the next page anyway
 * (a receipt's roll keeps its text's size). [margin] on each side is 2.54 cm, less on a small page;
 * the text area is what lies between the margins.
 */
internal class FlowPage(pageWidth: Float, pageHeight: Float, longest: Float = Float.MAX_VALUE, shortest: Float = 0f) {
    val scale: Float
    val width: Float
    val height: Float

    init {
        val sane = pageWidth.isFinite() && pageHeight.isFinite() && pageWidth >= 1f && pageHeight >= 1f
        val w = if (sane) pageWidth else A4_WIDTH
        val h = if (sane) pageHeight else A4_HEIGHT
        scale = min(1f, longest / w)
        width = (w * scale).coerceIn(shortest, longest)
        height = (h * scale).coerceIn(shortest, longest)
    }

    val margin: Float = min(INCH, min(width, height) / 8f)
    val textWidth: Float get() = width - 2 * margin
    val textHeight: Float get() = height - 2 * margin

    /**
     * The size [picture] is shown at, in points: its size on the PDF's page (made smaller by [scale]),
     * else its pixels' as a screen shows them (96 a inch), else half the text area's width in 4:3;
     * then made smaller to fit [roomWidth] × [roomHeight], keeping its shape. A [FlowPicture.wholePage]
     * picture is made as big as fits instead.
     */
    fun pictureSize(picture: FlowPicture, pixels: () -> Pair<Int, Int>?, roomWidth: Float = textWidth, roomHeight: Float = textHeight): Pair<Float, Float> {
        var w: Float
        var h: Float
        if (picture.width.isFinite() && picture.height.isFinite() && picture.width > 0f && picture.height > 0f) {
            w = picture.width * scale
            h = picture.height * scale
        } else {
            val size = pixels()
            if (size != null) {
                w = size.first * POINTS_PER_PIXEL * scale
                h = size.second * POINTS_PER_PIXEL * scale
            } else {
                w = textWidth / 2
                h = w * 3 / 4
            }
        }
        val fit = min(roomWidth / w, roomHeight / h)
        if (picture.wholePage || fit < 1f) {
            w *= fit
            h *= fit
        }
        return max(w, 1f) to max(h, 1f)
    }

    private companion object {
        const val A4_WIDTH = 595.28f
        const val A4_HEIGHT = 841.89f
        const val INCH = 72f
        const val POINTS_PER_PIXEL = 0.75f
    }
}

/**
 * Font sizes as the writers set them, in points: [body], the running text's (11 when the document's
 * makes no sense), and each heading level's (1 to 3): the size most of that level's headings have,
 * else 1.6, 1.35 and 1.15 times the body's; never smaller than the body's, nor a level smaller than
 * the one below it.
 */
internal class FlowSizes(doc: FlowDocument) {
    val body: Float = doc.bodySize.takeIf { it.isFinite() && it > 0f }?.coerceIn(1f, 400f) ?: 11f
    private val headings = FloatArray(3)

    init {
        val sizes = List(3) { ArrayList<Float>() }
        for (block in doc.blocks) {
            if (block !is FlowParagraph) continue
            val level = block.heading
            if (level in 1..3 && block.size.isFinite() && block.size > 0f) sizes[level - 1] += block.size
        }
        for (level in 3 downTo 1) {
            val found = sizes[level - 1].sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
            val below = if (level == 3) body else headings[level]
            headings[level - 1] = max(found?.coerceAtMost(body * 4) ?: (body * DEFAULT_HEADINGS[level - 1]), below)
        }
    }

    /** The size of headings of [level] (1 to 3; anything else counts as the nearest). */
    fun heading(level: Int): Float = headings[level.coerceIn(1, 3) - 1]

    /** [size] when it is a tenth or more away from [base] (the size its style sets), else null: the style's will do. */
    fun own(size: Float, base: Float): Float? {
        if (!size.isFinite() || size <= 0f) return null
        val ratio = size / base
        return if (ratio < 0.9f || ratio > 1.1f) size else null
    }

    private companion object {
        val DEFAULT_HEADINGS = floatArrayOf(1.6f, 1.35f, 1.15f)
    }
}

/**
 * The ZIP file a writer makes, written into [out], which is left open: its entries dated [modified]
 * (to two seconds, as ZIP keeps time), so the same input gives the same bytes. [check] is called as
 * pictures are copied, and throws to stop.
 */
internal class FlowZip(out: OutputStream, modified: Long, private val check: () -> Unit) {
    /** Hands the bytes on to the caller's stream and never closes it; after [abandon], drops them. */
    private class KeptOpen(private val out: OutputStream) : OutputStream() {
        var dropping = false

        override fun write(b: Int) {
            if (!dropping) out.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (!dropping) out.write(b, off, len)
        }

        override fun flush() {
            if (!dropping) out.flush()
        }

        override fun close() = flush()
    }

    private val target = KeptOpen(out)
    private val zip = ZipOutputStream(BufferedOutputStream(target, BUFFER))

    /**
     * When each entry was made, as the ZIP's local time: [modified] in UTC, within the years a ZIP
     * header holds and Java writes there alone. Outside them, Java would add an extra field with the
     * time, which an EPUB's mimetype mustn't have (and the time zone would change the bytes): before
     * 1980, at 1980's very first second (Java's sign for "before 1980"), and in Android's Java from
     * about 2098 on.
     */
    private val entryTime: LocalDateTime = LocalDateTime.ofEpochSecond(Math.floorDiv(modified, 1000L), 0, ZoneOffset.UTC)
        .coerceIn(FIRST_TIME, LAST_TIME)

    /**
     * [entryTime] as ZipEntry.setTime takes it: the moment the phone's time zone shows it at, which
     * it writes back as that local time. Not ZipEntry.setTimeLocal, which Android has only from 15
     * on. A time the clocks skip when they go forward would come out an hour later.
     */
    private val entryMillis: Long = entryTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val buffer = ByteArray(BUFFER)

    /** Adds [bytes] as the entry [name], not compressed (an EPUB's mimetype). */
    fun stored(name: String, bytes: ByteArray) {
        val crc = CRC32().apply { update(bytes) }
        zip.putNextEntry(
            ZipEntry(name).apply {
                method = ZipEntry.STORED
                size = bytes.size.toLong()
                compressedSize = bytes.size.toLong()
                this.crc = crc.value
                time = entryMillis
            },
        )
        zip.write(bytes)
        zip.closeEntry()
    }

    /** Starts the compressed entry [name]: [write] its bytes, then [end] it. */
    fun begin(name: String) {
        zip.setLevel(Deflater.DEFAULT_COMPRESSION)
        zip.putNextEntry(ZipEntry(name).apply { time = entryMillis })
    }

    fun write(bytes: ByteArray) = zip.write(bytes)

    fun end() = zip.closeEntry()

    /** Adds [text] as the compressed entry [name], in UTF-8. */
    fun part(name: String, text: CharSequence) {
        begin(name)
        write(text.toString().toByteArray(Charsets.UTF_8))
        end()
    }

    /**
     * Copies [file] in as the entry [name], compressed only as fast as can be (a JPEG or PNG is
     * compressed already); returns its checksum. Throws an IOException when it can't be read.
     */
    fun copy(name: String, file: File): Long {
        zip.setLevel(Deflater.BEST_SPEED)
        zip.putNextEntry(ZipEntry(name).apply { time = entryMillis })
        val crc = CRC32()
        file.inputStream().use { input ->
            while (true) {
                check()
                val n = input.read(buffer)
                if (n < 0) break
                crc.update(buffer, 0, n)
                zip.write(buffer, 0, n)
            }
        }
        zip.closeEntry()
        return crc.value
    }

    /** Writes the ZIP's table of contents and hands everything on; the caller's stream stays open. */
    fun finish() = zip.close()

    /** After a failure: what would still be written is dropped, and the compressor is let go. */
    fun abandon() {
        target.dropping = true
        try {
            zip.close()
        } catch (_: IOException) {
            // Half an entry can't be finished; nothing more is wanted from it.
        }
    }

    private companion object {
        const val BUFFER = 64 * 1024
        val FIRST_TIME: LocalDateTime = LocalDateTime.of(1980, 1, 1, 0, 0, 2)
        val LAST_TIME: LocalDateTime = LocalDateTime.of(2097, 1, 1, 0, 0, 0)
    }
}

/** [points] in twentieths of a point (Word's twips), at least [least]. */
internal fun twips(points: Float, least: Int = 0): Int = max((points * 20f).roundToInt(), least)
