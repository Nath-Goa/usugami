package io.github.nath_goa.usugami.data

import com.tom_roush.fontbox.cmap.CMapParser
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSBoolean
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNull
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDFontFactory
import com.tom_roush.pdfbox.pdmodel.font.PDSimpleFont
import io.github.nath_goa.usugami.core.ContentTokens
import io.github.nath_goa.usugami.core.FontForgetting
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.BitSet
import java.util.Collections
import java.util.IdentityHashMap
import java.util.TreeMap
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Fonts must not go on spelling what was removed. A page Redact turns into a picture, or that Split
 * or Reorganize leaves out, shared its fonts with pages that stay, and those fonts are still in the
 * file, whole: their /ToUnicode map, their widths and their glyphs, also for the letters only the
 * page that went used. Many PDF makers number a font's glyphs as the text first uses them
 * (LibreOffice, ReportLab), so that map reads like the removed text with its repeats left out.
 *
 * So, while those pages still have their content: the fonts they show text with are found, and what
 * the pages that stay show with them. A font only the pages that go show text with is emptied where
 * it is. One the pages that stay use too loses the codes only the pages that go show (with
 * [forget]'s everyFont, or where a page that goes can't be read, every code those that stay don't
 * show): their entries in /ToUnicode and in /Widths (a composite font's /W and /CIDToGIDMap), their
 * glyph names in /Encoding /Differences become /.notdef, and their glyphs go where a code leads to
 * its glyph beyond doubt (see [pruneProgram]); but a code that gives a space stays ([spaceCodes]):
 * code 32, where the map gives no space, keeps its width and glyph but not its letter in the map.
 * Ported from the web app's redact/fonts.js.
 *
 * A page that stays must look, and copy out, exactly as before. Whatever isn't fully understood here
 * is therefore left whole: an operator or an operand that isn't as the PDF format has it, a resource
 * a name doesn't lead to, text shown where it isn't clear with which font, a font kind, an encoding
 * or a map this doesn't know. If a page that stays can't be read at all, no font is touched: it
 * might show any letter of any of them. So is what a viewer would read otherwise once cut: widths
 * that would all be one where they weren't ([fixedPitch]), the width pdf.js takes for a Type 1
 * font's space ([PDFJS_SPACE_CODES]), and glyph names whose cut would make
 * PDFBox take a font for another kind ([Seen]); and the fonts a viewer draws a field's text with
 * again (the form's, and those of the looks of a field or of a comment with /DA). A map the cut
 * would leave without any entry keeps one, a code that goes giving no letter ([pruneToUnicode]).
 */
internal object FontCleanup {
    /**
     * Makes the document's fonts forget what only the pages in [going] show. Called while those pages
     * still have their content and resources. [staying] are the pages that stay; a page in both
     * counts as one that stays. With [everyFont], every font the pages in [staying] can reach loses
     * what none of them shows (a part of a split: its pages are all that is left, and the fonts came
     * whole with their lists).
     *
     * Fonts are changed where they are, as XObjectCleanup empties pictures, and the streams put in
     * them belong to [doc]. Nothing here checks whether another open document holds them too: call
     * it only on a document whose fonts no other one holds. A part of a split made with importPage
     * holds the very fonts of the PDF it comes from, which would lose letters there and in the parts
     * made after it, and can't be read at all once the part is closed: save the part and load it
     * again first. Afterwards save [doc] whole (nothing is marked for an incremental save), and not
     * while a font of it still waits for PDFBox to cut it down on saving (PDType0Font.load in the
     * same session): that would write over what was done here.
     *
     * [cache]: one [Cache] for all the parts of a split, which hold the same fonts.
     */
    fun forget(doc: PDDocument, staying: Collection<PDPage>, going: Collection<PDPage>, everyFont: Boolean = false, cache: Cache = Cache.NONE, check: () -> Unit = {}) {
        try {
            forgetIn(doc, staying, going, everyFont, cache) {
                try {
                    check()
                } catch (e: Exception) {
                    throw Stopped(e)
                }
            }
        } catch (e: Stopped) {
            throw e.cause
        } catch (_: Exception) {
            // Something of the document that can't be read: the fonts not yet done stay as they are.
        } catch (_: OutOfMemoryError) {
            // A font program or a list too big to hold twice: the same.
        } catch (_: StackOverflowError) {
            // A map nested deeper than PDFBox reads (it calls itself for an array in an array): the same.
        } finally {
            cache.done()
        }
    }

    /**
     * What the parts of one split share while their fonts forget. Each part is read again from its
     * own file, so its fonts are objects of its own, but they hold the bytes of the source's. What is
     * read from them is kept by those bytes (a SHA-256 of a stream's bytes as written, with its
     * dictionary), never by the objects: a font program or map decoded once, what PDFBox makes of a
     * font (its space and its kind) and which of its codes give a space found once, and a cut that
     * gives the bytes another part's gave compressed once. At most 64 of each kind, and 32 MB: a PDF
     * with more fonts, or larger ones, only does some of the work again.
     */
    class Cache private constructor(private val keeps: Boolean) {
        constructor() : this(true)

        /** A stream's key → its bytes decoded; not to be written into. */
        private val decoded = Kept<ByteArray>()

        /** The SHA-256 of bytes to compress → them compressed, as [flateStream] writes them. */
        private val packed = Kept<ByteArray>()

        /** A font's key → what is found of it. */
        private val facts = Kept<Facts>()

        /** The keys of the streams of the document at hand, which isn't kept beyond one [forget]. */
        private val keys = IdentityHashMap<COSStream, String>()

        /** The decoded bytes of [stream]; not to be written into. */
        internal fun bytes(stream: COSStream): ByteArray {
            if (!keeps) return bytesOf(stream)
            val key = keyOf(stream)
            decoded[key]?.let { return it }
            return bytesOf(stream).also { decoded.put(key, it, it.size.toLong()) }
        }

        /** A new stream of [doc] holding [bytes] compressed. */
        internal fun stream(doc: PDDocument, bytes: ByteArray): COSStream {
            if (!keeps) return flateStream(doc, bytes)
            val key = hex(MessageDigest.getInstance("SHA-256").digest(bytes))
            packed[key]?.let { known ->
                return doc.document.createCOSStream().apply {
                    setItem(COSName.FILTER, COSName.FLATE_DECODE)
                    createRawOutputStream().use { it.write(known) }
                }
            }
            return flateStream(doc, bytes).also { fresh ->
                val raw = fresh.createRawInputStream().use { it.readBytes() }
                packed.put(key, raw, raw.size.toLong())
            }
        }

        /** What is found of [font], kept for a font of the same bytes (not where they lead too far to say). */
        internal fun facts(font: COSDictionary): Facts {
            if (!keeps) return Facts()
            val key = fontKey(font) ?: return Facts()
            facts[key]?.let { return it }
            return Facts().also { facts.put(key, it, 1024) }
        }

        internal fun done() = keys.clear()

        /** Keys no other stream has: for one whose dictionary leads too far. */
        private var unique = 0

        /** [stream]'s bytes as written, and its dictionary: how they decode (its filters) and what they are (Length1). */
        private fun keyOf(stream: COSStream): String {
            keys[stream]?.let { return it }
            // Till it is known: a dictionary that leads back to its own stream gives a key of its own.
            keys[stream] = "#${unique++}"
            val digest = MessageDigest.getInstance("SHA-256")
            stream.createRawInputStream().use { input ->
                val buffer = ByteArray(1 shl 16)
                while (true) digest.update(buffer, 0, input.read(buffer).takeIf { it >= 0 } ?: break)
            }
            val out = StringBuilder(hex(digest.digest()))
            val dictionary = COSDictionary().apply { for ((key, value) in stream.entrySet()) if (key != COSName.LENGTH) setItem(key, value) }
            val key = if (describe(dictionary, out, IdentityHashMap()) == null) "#${unique++}" else out.toString()
            keys[stream] = key
            return key
        }

        /**
         * A key for everything [font] holds, its streams by [keyOf]; null when it leads to more than a
         * font holds (a Type 3 font's resources may lead to the whole document).
         */
        private fun fontKey(font: COSDictionary): String? {
            val out = StringBuilder()
            return if (describe(font, out, IdentityHashMap()) == null) null else out.toString()
        }

        /** Writes [item], and what it holds, into [out]; null when that is more than [MAX_KEYED] objects. */
        private fun describe(item: COSBase?, out: StringBuilder, seen: IdentityHashMap<COSBase, Int>): Unit? {
            when (val value = item?.resolve()) {
                null, is COSNull -> out.append('n')
                is COSBoolean -> out.append(if (value.value) 't' else 'f')
                is COSInteger -> out.append('i').append(value.longValue()).append(';')
                is COSNumber -> out.append('r').append(value.floatValue().toRawBits()).append(';')
                is COSName -> out.append('/').append(value.name.length).append(':').append(value.name)
                is COSString -> out.append('(').append(value.bytes.size).append(':').append(hex(value.bytes))
                is COSArray, is COSDictionary -> {
                    seen[value]?.let {
                        out.append('@').append(it).append(';')
                        return Unit
                    }
                    if (seen.size >= MAX_KEYED) return null
                    seen[value] = seen.size
                    when (value) {
                        is COSArray -> {
                            out.append('[').append(value.size()).append(';')
                            for (i in 0 until value.size()) describe(value.get(i), out, seen) ?: return null
                        }
                        is COSStream -> out.append('<').append(keyOf(value)).append('>')
                        is COSDictionary -> {
                            out.append('{').append(value.size()).append(';')
                            for (key in value.keySet().sortedBy { it.name }) {
                                out.append(key.name.length).append(':').append(key.name)
                                describe(value.getItem(key), out, seen) ?: return null
                            }
                        }
                    }
                }
                else -> return null
            }
            return Unit
        }

        companion object {
            /** For a document cut once (Redact, Reorganize, Merge): nothing kept. */
            val NONE = Cache(false)

            /** At most this many objects make one font's key. */
            private const val MAX_KEYED = 4096
        }
    }

    /** What is found of a font: which codes give a space, and what PDFBox makes of it as it is. */
    internal class Facts {
        var spaces: Spaces? = null
        var seen: Seen? = null
        var seenKnown = false
    }

    /**
     * What PDFBox makes of a font that cutting it must not change: how wide it takes its space to be
     * as it copies text out, and the average of its widths when that is 0 (it then goes by that);
     * and, for a one-byte font, whether it takes it for one of the standard 14 and for a symbolic one,
     * which the names in its /Differences decide where nothing else does.
     */
    internal data class Seen(val space: Float, val average: Float, val standard: Boolean, val symbolic: Boolean)

    /**
     * The codes of a font that give a space ([codes], see [spaceCodes]). [unmapped]: code 32 is
     * among them only for its width and its glyph, which PDFBox sizes the space by where the font's
     * map gives none; the map gives code 32 another letter or none, and that entry may go like any.
     */
    internal class Spaces(val codes: BitSet, val unmapped: Boolean)

    /** Up to [most] values and [budget] bytes of them, the oldest going first to make room. */
    private class Kept<T>(private val most: Int = 64, private val budget: Long = 32L shl 20) {
        private val entries = LinkedHashMap<String, Pair<T, Long>>()
        private var held = 0L

        operator fun get(key: String): T? = entries[key]?.first

        /** Keeps [value], of [size] bytes, under [key]; one larger than the whole budget isn't kept. */
        fun put(key: String, value: T, size: Long) {
            if (size > budget) return
            entries.remove(key)?.let { held -= it.second }
            while (entries.isNotEmpty() && (entries.size >= most || held + size > budget)) {
                val oldest = entries.keys.first()
                held -= entries.remove(oldest)!!.second
            }
            entries[key] = value to size
            held += size
        }
    }

    /** What [forget]'s check threw, to be thrown again as it was. */
    private class Stopped(override val cause: Exception) : RuntimeException(cause)

    /**
     * The codes a font forgets: those in [set] up to its last code, [last]; past it (codes no page
     * shows with it), all of them when what the pages that go show with it isn't known ([beyond]).
     */
    private class Dropped(val set: BitSet, val last: Int, private val beyond: Boolean) : (Int) -> Boolean {
        override fun invoke(code: Int): Boolean = if (code <= last) code >= 0 && set[code] else beyond
    }

    private fun forgetIn(doc: PDDocument, staying: Collection<PDPage>, going: Collection<PDPage>, everyFont: Boolean, cache: Cache, check: () -> Unit) {
        val stays = identitySet<COSDictionary>().apply { staying.mapTo(this) { it.cosObject } }
        val goes = identitySet<COSDictionary>().apply { going.forEach { if (it.cosObject !in stays) add(it.cosObject) } }

        // What the pages that go show, and with which fonts.
        val hidden = Reading()
        val unread = ArrayList<COSDictionary>()
        for (page in goes) {
            check()
            try {
                hidden.page(page)
            } catch (_: NotUnderstood) {
                // Not understood: any font it can reach, any letter of it.
                unread += page
            }
        }
        if (everyFont) unread += stays
        everyFontOf(unread, hidden)
        if (hidden.shown.isEmpty()) return

        // What the pages that stay show with those fonts. A page that can't reach any of them isn't read.
        val reach = Reach(identitySet<COSBase>().apply { addAll(hidden.shown.keys) })
        val shownThere = Reading()
        for (page in stays) {
            check()
            val resources = resourcesOf(page)
            if (!(resources != null && reach.from(resources)) && !reach.from(page.getDictionaryObject(COSName.ANNOTS))) continue
            try {
                shownThere.page(page)
            } catch (_: NotUnderstood) {
                // A page that stays can't be read: it might show any letter of any font.
                return
            }
        }
        // A form field's text is drawn by the viewer, with a font of the form's own list: those stay
        // whole. All that list holds counts, a font without /Type too (PDFBox and pdf.js need none).
        // So do the fonts of the looks of a field, or of a comment that says how its text is set
        // (/DA, a free text comment's): a viewer draws such a look again when a value is typed in,
        // or when the form asks it to (/NeedAppearances), and takes the font /DA names from the
        // look's own list too (pdf.js does, and pdf-lib puts a field's font only there).
        val whole = identitySet<COSBase>()
        val listedSeen = identitySet<COSBase>()
        val listed = { list: COSBase? -> walk(list, seen = listedSeen) { whole += it; false } }
        listed((doc.documentCatalog.cosObject.getDictionaryObject(COSName.ACRO_FORM) as? COSDictionary)?.getDictionaryObject(COSName.DR))
        for (page in stays) {
            for (annotation in items(page.getDictionaryObject(COSName.ANNOTS))) {
                if (annotation is COSDictionary && (annotation.getCOSName(COSName.SUBTYPE) == COSName.WIDGET || annotation.containsKey(COSName.DA))) {
                    for (look in looksOf(annotation)) listed(look.getDictionaryObject(COSName.RESOURCES))
                }
                var field = annotation
                var depth = 0
                while (field is COSDictionary && depth++ < MAX_DEPTH) {
                    listed(field.getDictionaryObject(COSName.DR))
                    field = field.getDictionaryObject(COSName.PARENT)
                }
            }
        }

        var users: Map<COSBase, Int>? = null
        val usersOnce = { users ?: usersOf(doc).also { users = it } }
        for ((font, codes) in hidden.shown) {
            check()
            if (font in whole) continue
            val kept = shownThere.shown[font]
            if (kept != null && kept.all) continue
            if (kept == null) {
                emptyFont(font)
                continue
            }
            val size = codeBytes(font)
            if (size == 0) continue
            // The codes to forget: those the pages that go show and none that stays does, or, when
            // what the pages that go show isn't known, every code no page that stays shows. Never
            // those that give a space: a page that stays copies out with spaces as wide as they say.
            val facts = cache.facts(font)
            val spaces = facts.spaces ?: spaceCodes(font, size, cache).also { facts.spaces = it }
            val last = if (size == 1) 0xFF else 0xFFFF
            val gone = if (codes.all) BitSet().apply { set(0, last + 1) } else codes.set.clone() as BitSet
            gone.andNot(kept.set)
            // The map forgets code 32's letter where 32 stays only for PDFBox's width of the space.
            val unmapsSpace = spaces.unmapped && gone[32]
            gone.andNot(spaces.codes)
            val dropped = Dropped(gone, last, codes.all)
            val unmapping = if (unmapsSpace) Dropped((gone.clone() as BitSet).apply { set(32) }, last, codes.all) else dropped
            if (gone.isEmpty && !unmapsSpace) continue
            if (!facts.seenKnown) {
                facts.seen = seen(font)
                facts.seenKnown = true
            }
            // A font PDFBox can't read stays whole: whether its space would stay as wide isn't known.
            val before = facts.seen ?: continue
            forgetCodes(doc, font, before, kept.set, spaces.codes, dropped, unmapping, usersOnce, cache)
        }
    }

    /**
     * Makes [font] forget the codes [dropped] says to, and checks that PDFBox makes of it what it
     * made [before] (see [Seen]). PDFBox copies text out with a space where a gap is wider than a
     * part of the font's space, and a font without a space of its own has the average of its widths
     * taken for one. PDFBox takes a font that isn't embedded for one of the standard 14 only while
     * each name /Differences gives is the one of the encoding beneath, and otherwise draws each glyph
     * as wide as /Widths says; and a name of no Latin letter makes a font without flags symbolic to
     * it. So where that changes, the names are put back, and where the space isn't as wide as before,
     * the widths; if it still isn't the same, the whole font is. The map forgets the codes [unmapping]
     * says to: those [dropped] says to, and code 32 where it stays only for its width ([Spaces.unmapped]).
     */
    private fun forgetCodes(doc: PDDocument, font: COSDictionary, before: Seen, kept: BitSet, spaces: BitSet, dropped: Dropped, unmapping: Dropped, users: () -> Map<COSBase, Int>, cache: Cache) {
        val descendant = items(font.getDictionaryObject(COSName.DESCENDANT_FONTS)).singleOrNull() as? COSDictionary
        val descriptor = (descendant ?: font).getDictionaryObject(COSName.FONT_DESC) as? COSDictionary
        val asItWas = listOfNotNull(font, descendant, descriptor).filter { it !is COSStream }.map { it to COSDictionary(it) }
        val putBack = {
            for ((part, was) in asItWas) {
                part.clear()
                part.addAll(was)
            }
        }
        try {
            if (font.getCOSName(COSName.SUBTYPE) == COSName.TYPE3) pruneCharProcs(doc, font, kept, spaces, dropped) else pruneProgram(doc, font, kept, spaces, dropped, users, cache)
            pruneToUnicode(doc, font, unmapping, cache)
            val names = font.getItem(COSName.ENCODING)
            // The lists of widths as they were: the font's own, or its descendant's.
            val widths = ArrayList<Triple<COSDictionary, COSName, COSBase?>>()
            if (font.getCOSName(COSName.SUBTYPE) != COSName.TYPE0) {
                pruneDifferences(font, dropped)
                widths += Triple(font, COSName.WIDTHS, font.getItem(COSName.WIDTHS))
                pruneWidths(font, dropped)
            } else if (descendant != null && descendant !is COSStream && users()[descendant] == 1) {
                // The descendant font lists its glyphs by CID too, which many PDF makers number as
                // the whole font numbers its glyphs: its glyph map and its widths lose the CIDs dropped.
                pruneGlyphMap(doc, descendant, dropped, cache)
                for (key in listOf(COSName.W, COSName.W2)) widths += Triple(descendant, key, descendant.getItem(key))
                if (!turnsFixedPitch(descendant, dropped)) {
                    cidMetrics(descendant.getDictionaryObject(COSName.W), 1, dropped)?.let { descendant.setItem(COSName.W, it) }
                }
                cidMetrics(descendant.getDictionaryObject(COSName.W2), 3, dropped)?.let { descendant.setItem(COSName.W2, it) }
            }
            var now = seen(font)
            if (font.getItem(COSName.ENCODING) !== names && (now == null || now.standard != before.standard || now.symbolic != before.symbolic)) {
                font.setItem(COSName.ENCODING, names)
                now = seen(font)
            }
            val cut = widths.filter { (holder, key, was) -> holder.getItem(key) !== was }
            if (cut.isNotEmpty() && (now == null || now.space != before.space || now.average != before.average)) {
                for ((holder, key, was) in cut) if (was == null) holder.removeItem(key) else holder.setItem(key, was)
                now = seen(font)
            }
            if (now != before) putBack()
        } catch (e: Throwable) {
            // Cut off halfway (out of memory, a stream that can't be read): the font as it was.
            putBack()
            throw e
        }
    }

    /** What PDFBox makes of [font] (see [Seen]); null when it can't read it. */
    private fun seen(font: COSDictionary): Seen? = try {
        val read = PDFontFactory.createFont(font)
        val space = read.spaceWidth
        val simple = read as? PDSimpleFont
        Seen(space, if (space == 0f) read.averageFontWidth else 0f, simple?.isStandard14 == true, simple?.isSymbolic == true)
    } catch (_: Exception) {
        null
    }

    /**
     * Marks every font [pages] can reach as showing every code. What one page's walk came to isn't
     * walked again for the next: the widgets of a field tree all lead to the whole tree.
     */
    private fun everyFontOf(pages: Collection<COSDictionary>, reading: Reading) {
        val reached = identitySet<COSDictionary>()
        val seen = identitySet<COSBase>()
        for (page in pages) {
            fontsUnder(resourcesOf(page), reached, seen)
            fontsUnder(page.getDictionaryObject(COSName.ANNOTS), reached, seen)
        }
        for (font in reached) reading.shown.getOrPut(font) { Codes() }.all = true
    }

    /**
     * Whether what a page's resources or annotations lead to reaches one of the fonts [wanted], as
     * [walk] goes. What one walk finds out is kept for the next: the widgets of a field tree all lead
     * to the whole tree, which was walked whole again for each page that stays (a form with every
     * field under one, as LiveCycle makes them, took seconds).
     */
    private class Reach(private val wanted: Set<COSBase>) {
        /** Whether a wanted font can be reached from an object, for those a walk came to. */
        private val known = IdentityHashMap<COSBase, Boolean>()

        fun from(start: COSBase?): Boolean {
            val first = start?.resolve() ?: return false
            known[first]?.let { return it }
            val seen = identitySet<COSBase>()
            // What each object was come to from: the way back from a font found.
            val cameFrom = IdentityHashMap<COSBase, COSBase>()
            val pending = ArrayDeque<COSBase>()
            pending += first
            while (pending.isNotEmpty()) {
                val item = pending.removeLast()
                if (!seen.add(item)) continue
                if (item !== first && isPageNode(item)) continue
                val already = known[item]
                if (already == false) continue
                if (already == true || item in wanted) {
                    var on: COSBase? = item
                    while (on != null) {
                        known[on] = true
                        on = cameFrom[on]
                    }
                    return true
                }
                for (value in valuesOf(item)) {
                    val v = value?.resolve()
                    if ((v is COSDictionary || v is COSArray) && v !in seen) {
                        cameFrom[v] = item
                        pending += v
                    }
                }
            }
            // Walked to the end: nothing it came to leads to a wanted font.
            for (item in seen) if (item === first || !isPageNode(item)) known[item] = false
            return false
        }
    }

    // ---- Reading what pages show ----

    private const val MAX_DEPTH = 32

    /** At most this many operators are read for one page, forms drawn again and again included. */
    private const val MAX_OPERATIONS = 3_000_000

    /** A content stream that isn't as the PDF format has it, or more than this reads. */
    private class NotUnderstood : RuntimeException(null, null, false, false)

    /** The codes shown with a font, or [all] of them: how its text is written isn't understood. */
    private class Codes {
        var all = false
        val set = BitSet()
    }

    /** The font set while text is shown inside a soft mask's or a pattern's own drawing: not known. */
    private val UNKNOWN = Any()

    /**
     * What each operator takes: n a number, N a name, s a string, a an array. Anything else in a
     * content stream means it wasn't read as a viewer reads it (damage, or bytes of an inline image
     * taken for operators), and then nothing can be said of the text it shows.
     */
    private val OPERANDS = mapOf(
        "b" to "", "B" to "", "b*" to "", "B*" to "", "BMC" to "N", "BT" to "", "c" to "nnnnnn", "cm" to "nnnnnn", "CS" to "N", "cs" to "N",
        "d" to "an", "d0" to "nn", "d1" to "nnnnnn", "Do" to "N", "EMC" to "", "ET" to "", "f" to "", "F" to "", "f*" to "", "G" to "n",
        "g" to "n", "gs" to "N", "h" to "", "i" to "n", "j" to "n", "J" to "n", "K" to "nnnn", "k" to "nnnn", "l" to "nn", "m" to "nn",
        "M" to "n", "MP" to "N", "n" to "", "q" to "", "Q" to "", "re" to "nnnn", "RG" to "nnn", "rg" to "nnn", "ri" to "N", "s" to "",
        "S" to "", "sh" to "N", "T*" to "", "Tc" to "n", "Td" to "nn", "TD" to "nn", "Tf" to "Nn", "Tj" to "s", "TJ" to "a", "TL" to "n",
        "Tm" to "nnnnnn", "Tr" to "n", "Ts" to "n", "Tw" to "n", "Tz" to "n", "v" to "nnnn", "w" to "n", "W" to "", "W*" to "", "y" to "nnnn",
        "'" to "s", "\"" to "nns",
    )

    private fun isKind(value: Any?, kind: Char) = when (kind) {
        'n' -> value is Double
        'N' -> value is ContentTokens.Name
        's' -> value is ContentTokens.Str
        else -> value is List<*>
    }

    /** Whether an operator has the operands the PDF format gives it. */
    private fun wellFormed(op: String, args: List<Any?>): Boolean {
        OPERANDS[op]?.let { kinds -> return args.size == kinds.length && args.indices.all { isKind(args[it], kinds[it]) } }
        return when (op) {
            "BI" -> args.size == 1 && args[0] is Map<*, *>
            "BDC", "DP" -> args.size == 2 && args[0] is ContentTokens.Name && (args[1] is ContentTokens.Name || args[1] is Map<*, *>)
            "SC", "sc" -> args.size in 1..32 && args.all { it is Double }
            "SCN", "scn" -> {
                // Colour values, and a pattern's name last.
                val values = if (args.lastOrNull() is ContentTokens.Name) args.dropLast(1) else args
                args.isNotEmpty() && values.size <= 32 && values.all { it is Double }
            }
            else -> false
        }
    }

    /** How many bytes of a string make one code of [font]: 1, 2, or 0 when that isn't understood. */
    private fun codeBytes(font: COSDictionary): Int = when (font.getCOSName(COSName.SUBTYPE)) {
        COSName.TYPE1, COSName.MM_TYPE1, COSName.TRUE_TYPE, COSName.TYPE3 -> 1
        // Two bytes a code, each code its CID. Another CMap may take one to four bytes for a code.
        COSName.TYPE0 -> font.getDictionaryObject(COSName.ENCODING).let { if (it == COSName.IDENTITY_H || it == COSName.IDENTITY_V) 2 else 0 }
        else -> 0
    }

    /** What the font and resources a form or glyph was read under were: it is read once for each. */
    private class Under(val font: Any?, val resources: COSDictionary) {
        override fun equals(other: Any?) = other is Under && other.font === font && other.resources === resources
        override fun hashCode() = System.identityHashCode(font) * 31 + System.identityHashCode(resources)
    }

    /** Reads content streams as a viewer runs them, and keeps which codes are shown with which font. */
    private class Reading {
        /** Font → the codes shown with it. A font set but never shown has none. */
        val shown = IdentityHashMap<COSDictionary, Codes>()
        private var budget = MAX_OPERATIONS

        /** Forms, patterns, soft masks and Type 3 fonts' glyphs already read, with what they were read under. */
        private val read = IdentityHashMap<COSDictionary, MutableSet<Under>>()
        private val sizes = IdentityHashMap<COSDictionary, Int>()

        /** The resources of a look without its own, which then names nothing. */
        private val none = COSDictionary()

        /** Whether [item] is yet to be read under [under], noting that it now is. */
        private fun firstTime(item: COSDictionary, under: Under) = read.getOrPut(item) { HashSet() }.add(under)

        /** Notes that [font] is set: with a Type 3 font come its glyphs' own drawings, which may show text too. */
        private fun select(font: COSDictionary, resources: COSDictionary, depth: Int) {
            shown.getOrPut(font) { Codes() }
            if (font.getCOSName(COSName.SUBTYPE) != COSName.TYPE3) return
            val own = font.getDictionaryObject(COSName.RESOURCES) as? COSDictionary ?: resources
            if (!firstTime(font, Under(font, own))) return
            if (depth >= MAX_DEPTH) throw NotUnderstood()
            val procs = font.getDictionaryObject(COSName.CHAR_PROCS) as? COSDictionary ?: return
            for (key in procs.keySet()) {
                val proc = procs.getDictionaryObject(key) as? COSStream ?: throw NotUnderstood()
                // A glyph is drawn with the graphics state of the text it is part of: its font is this one.
                run(operations(proc), own, font, depth + 1)
            }
        }

        private fun show(font: Any?, bytes: ByteArray) {
            // No font set: nothing is drawn with one of the document's.
            if (font == null) return
            if (font !is COSDictionary) throw NotUnderstood()
            val codes = shown.getOrPut(font) { Codes() }
            if (codes.all) return
            val size = sizes.getOrPut(font) { codeBytes(font) }
            if (size == 0 || bytes.size % size != 0) {
                codes.all = true
                return
            }
            var i = 0
            while (i < bytes.size) {
                codes.set.set(if (size == 1) bytes[i].toInt() and 0xFF else ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF))
                i += size
            }
        }

        /** Reads [stream] (a form, a pattern's cell, a soft mask's group) once for each font and resources it is read under. */
        private fun inner(stream: COSStream, resources: COSDictionary, font: Any?, depth: Int) {
            if (depth >= MAX_DEPTH) throw NotUnderstood()
            val own = stream.getDictionaryObject(COSName.RESOURCES) as? COSDictionary ?: resources
            // Read already, or being read (a form that draws itself).
            if (!firstTime(stream, Under(font, own))) return
            run(operations(stream), own, font, depth + 1)
        }

        /** Runs [ops], drawn with [resources], with [start] the font set at their start. */
        private fun run(ops: List<ContentTokens.Operation>, resources: COSDictionary, start: Any?, depth: Int) {
            budget -= ops.size
            if (budget < 0) throw NotUnderstood()
            var font = start
            val saved = ArrayList<Any?>()
            for (operation in ops) {
                val args = operation.args
                if (!wellFormed(operation.op, args)) throw NotUnderstood()
                when (operation.op) {
                    "q" -> saved += font
                    "Q" -> if (saved.isNotEmpty()) font = saved.removeAt(saved.lastIndex)
                    "Tf" -> {
                        val set = named(resources, COSName.FONT, args[0])
                        if (set !is COSDictionary || set is COSStream) throw NotUnderstood()
                        font = set
                        select(set, resources, depth)
                    }
                    "gs" -> {
                        val state = named(resources, COSName.EXT_G_STATE, args[0])
                        if (state !is COSDictionary || state is COSStream) throw NotUnderstood()
                        val pair = state.getDictionaryObject(COSName.FONT)
                        if (pair != null) {
                            val set = (pair as? COSArray)?.takeIf { it.size() > 0 }?.getObject(0)
                            if (set !is COSDictionary || set is COSStream) throw NotUnderstood()
                            font = set
                            select(set, resources, depth)
                        }
                        // A soft mask given as a stream is read too: some viewers take its dictionary.
                        val mask = state.getDictionaryObject(COSName.SMASK)
                        if (mask is COSDictionary) {
                            val group = mask.getDictionaryObject(COSName.G) as? COSStream ?: throw NotUnderstood()
                            inner(group, resources, UNKNOWN, depth)
                        }
                    }
                    "Tj", "'" -> show(font, (args[0] as ContentTokens.Str).bytes)
                    "\"" -> show(font, (args[2] as ContentTokens.Str).bytes)
                    "TJ" -> for (item in args[0] as List<*>) {
                        if (item is ContentTokens.Str) show(font, item.bytes) else if (item !is Double) throw NotUnderstood()
                    }
                    "Do" -> {
                        val xobject = named(resources, COSName.XOBJECT, args[0]) as? COSStream ?: throw NotUnderstood()
                        // A form is drawn with the graphics state as it is, the font too. A kind
                        // other than a form or an image isn't known to show no text.
                        when (xobject.getCOSName(COSName.SUBTYPE)) {
                            COSName.IMAGE -> {}
                            COSName.FORM -> inner(xobject, resources, font, depth)
                            else -> throw NotUnderstood()
                        }
                    }
                    "scn", "SCN" -> {
                        val last = args.last()
                        if (last is ContentTokens.Name) {
                            when (val pattern = named(resources, COSName.PATTERN, last)) {
                                is COSStream -> inner(pattern, resources, UNKNOWN, depth)
                                is COSDictionary -> {
                                    // A shading pattern may set a graphics state, and its soft mask is content that may show text too.
                                    val state = pattern.getDictionaryObject(COSName.EXT_G_STATE)
                                    if (state != null && (state !is COSDictionary || state is COSStream)) throw NotUnderstood()
                                    val mask = (state as? COSDictionary)?.getDictionaryObject(COSName.SMASK)
                                    if (mask is COSDictionary) {
                                        val group = mask.getDictionaryObject(COSName.G) as? COSStream ?: throw NotUnderstood()
                                        inner(group, resources, UNKNOWN, depth)
                                    }
                                }
                                else -> throw NotUnderstood()
                            }
                        }
                    }
                }
            }
        }

        /** Reads [page]: its content, and every look of each of its annotations. Throws NotUnderstood. */
        fun page(page: COSDictionary) {
            budget = MAX_OPERATIONS
            try {
                run(pageOperations(page), resourcesOf(page) ?: none, null, 0)
                for (annotation in items(page.getDictionaryObject(COSName.ANNOTS))) {
                    if (annotation !is COSDictionary) continue
                    for (look in looksOf(annotation)) inner(look, none, null, 0)
                }
            } catch (e: NotUnderstood) {
                throw e
            } catch (_: Exception) {
                // A stream that can't be decoded, an object that can't be read.
                throw NotUnderstood()
            } catch (_: StackOverflowError) {
                throw NotUnderstood()
            } catch (_: OutOfMemoryError) {
                // A page too big to read whole here (a map, a drawing): not understood either.
                throw NotUnderstood()
            }
        }
    }

    /** The resource of the kind [kind] that the name [operand] names among [resources]; throws when there is none. */
    private fun named(resources: COSDictionary, kind: COSName, operand: Any?): COSBase {
        val name = operand as? ContentTokens.Name ?: throw NotUnderstood()
        // A name that leads nowhere: a viewer may look further than this does.
        return (resources.getDictionaryObject(kind) as? COSDictionary)?.getDictionaryObject(COSName.getPDFName(nameText(name.bytes))) ?: throw NotUnderstood()
    }

    /** A name's bytes as PDFBox reads them into the names of a dictionary: UTF-8 where they are that, else Windows-1252. */
    private fun nameText(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        String(bytes, charset("windows-1252"))
    }

    private fun operations(stream: COSStream): List<ContentTokens.Operation> = ContentTokens.read(bytesOf(stream))

    /** A page's operators: those of all its content streams in a row. */
    private fun pageOperations(page: COSDictionary): List<ContentTokens.Operation> {
        val all = ByteArrayOutputStream()
        val streams = when (val contents = page.getDictionaryObject(COSName.CONTENTS)) {
            is COSStream -> listOf(contents)
            is COSArray -> items(contents).filterIsInstance<COSStream>()
            else -> emptyList()
        }
        for (stream in streams) {
            all.write(bytesOf(stream))
            all.write('\n'.code)
        }
        return ContentTokens.read(all.toByteArray())
    }

    /**
     * Every stream an annotation may be drawn with: those of its /AP (its normal, rollover and down
     * looks, in each state), and a button's icons (/MK /I, /RI, /IX), which a viewer draws the button
     * with when it makes its look again. An icon is only read when it is a form.
     */
    private fun looksOf(annotation: COSDictionary): List<COSStream> {
        val out = ArrayList<COSStream>()
        (annotation.getDictionaryObject(COSName.AP) as? COSDictionary)?.let { ap ->
            for (key in ap.keySet()) {
                when (val look = ap.getDictionaryObject(key)) {
                    is COSStream -> out += look
                    is COSDictionary -> for (state in look.keySet()) (look.getDictionaryObject(state) as? COSStream)?.let(out::add)
                }
            }
        }
        (annotation.getDictionaryObject(COSName.MK) as? COSDictionary)?.let { more ->
            for (key in listOf(COSName.I, COSName.RI, COSName.IX)) {
                val icon = more.getDictionaryObject(key) as? COSStream ?: continue
                if (icon.getCOSName(COSName.SUBTYPE) == COSName.FORM) out += icon
            }
        }
        return out
    }

    /** A page's resources, also when inherited from the page tree. */
    private fun resourcesOf(page: COSDictionary): COSDictionary? {
        var node: COSBase? = page
        var depth = 0
        while (node is COSDictionary && depth++ < 64) {
            val resources = node.getDictionaryObject(COSName.RESOURCES)
            if (resources != null) return (resources as? COSDictionary)?.takeIf { it !is COSStream }
            node = node.getDictionaryObject(COSName.PARENT)
        }
        return null
    }

    // ---- Following objects ----

    /** Whether [item] is a font a page sets (not the font inside a composite font). */
    private fun isFont(item: COSBase) = item is COSDictionary && item !is COSStream && item.getCOSName(COSName.TYPE) == COSName.FONT &&
        item.getCOSName(COSName.SUBTYPE).let { it != COSName.CID_FONT_TYPE0 && it != COSName.CID_FONT_TYPE2 }

    /**
     * Walks everything reachable from [start], calling [visit] for each dictionary, array and stream
     * once; stops as soon as [visit] says so, and says so. A page or a node of the page tree isn't
     * walked into (a link leads to one, an annotation's /P, a page's /Parent), unless [pages].
     *
     * Every key is followed, /P and /Parent too. They lead up to a page or a field in an annotation,
     * but in a list of resources they are names like any other: a page whose font is named /P shows
     * its text with it, and to pass that name over was to take the font for one no page that stays
     * can reach, and empty it under the page. Following them reaches more at most (a field's other
     * widgets), which only means a page more is read, or a font more left whole.
     *
     * What is in [seen] isn't walked again: walks that share it go on where the others stopped.
     */
    private fun walk(start: COSBase?, pages: Boolean = false, seen: MutableSet<COSBase> = identitySet(), visit: (COSBase) -> Boolean): Boolean {
        val first = start?.resolve() ?: return false
        val pending = ArrayDeque<COSBase>()
        pending += first
        while (pending.isNotEmpty()) {
            val item = pending.removeLast()
            if (!seen.add(item)) continue
            if (!pages && item !== first && isPageNode(item)) continue
            if (visit(item)) return true
            for (value in valuesOf(item)) {
                val v = value?.resolve()
                if (v is COSDictionary || v is COSArray) pending += v
            }
        }
        return false
    }

    /** Whether [item] is a page or a node of the page tree. */
    private fun isPageNode(item: COSBase) = item is COSDictionary && item.getCOSName(COSName.TYPE).let { it == COSName.PAGE || it == COSName.PAGES }

    /** What a dictionary (a stream's too) or an array holds. */
    private fun valuesOf(item: COSBase): Iterable<COSBase?> = when (item) {
        is COSDictionary -> item.values
        is COSArray -> item
        else -> emptyList()
    }

    /** Adds to [into] the fonts reachable from [start]. */
    private fun fontsUnder(start: COSBase?, into: MutableSet<in COSDictionary>, seen: MutableSet<COSBase> = identitySet()) {
        walk(start, seen = seen) { item ->
            if (isFont(item)) into += item as COSDictionary
            false
        }
    }

    /**
     * How many fonts use each font descriptor, descendant font and font program of the document: one
     * that two fonts share can't be changed for what one of them shows.
     */
    private fun usersOf(doc: PDDocument): Map<COSBase, Int> {
        val users = IdentityHashMap<COSBase, Int>()
        fun use(item: COSBase?) {
            if (item != null) users[item] = (users[item] ?: 0) + 1
        }
        walk(doc.documentCatalog.cosObject, pages = true) { item ->
            if (item is COSDictionary && item !is COSStream) {
                items(item.getDictionaryObject(COSName.DESCENDANT_FONTS)).forEach(::use)
                (item.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary)?.let(::use)
                for (key in listOf(COSName.FONT_FILE, COSName.FONT_FILE2, COSName.FONT_FILE3)) use(item.getDictionaryObject(key))
            }
            false
        }
        return users
    }

    // ---- /ToUnicode, widths and encodings ----

    /**
     * The codes of [font] that give a space. PDFBox copies out a space where a gap between letters is
     * wider than a part of the font's space, whose width it takes from the code the /ToUnicode map
     * gives a space, and without one from code 32 (where it reads a map, from code 32's glyph in the
     * font: [Spaces.unmapped]); another viewer may go by the /Differences.
     */
    private fun spaceCodes(font: COSDictionary, size: Int, cache: Cache): Spaces {
        val out = BitSet()
        val last = if (size == 1) 0xFF else 0xFFFF
        var mapRead = false
        (font.getDictionaryObject(COSName.TO_UNICODE) as? COSStream)?.let { map ->
            try {
                // Read as PDFBox reads it.
                val bytes = cache.bytes(map)
                val cmap = CMapParser(true).parse(ByteArrayInputStream(bytes))
                if (cmap.spaceMapping in 0..last) out.set(cmap.spaceMapping)
                // The codes the map lists (FontForgetting reads the map as it would cut it): no
                // other gives anything. Every code where it doesn't understand the map, and where a
                // range lists its letters: PDFBox reads such a list to its end, also past the range.
                val text = String(bytes, Charsets.ISO_8859_1)
                val listed = BitSet()
                if ('[' in text || FontForgetting.withoutCodes(text) { code -> if (code in 0..last) listed.set(code); false } == null) listed.set(0, last + 1)
                var code = listed.nextSetBit(0)
                while (code >= 0) {
                    if (cmap.toUnicode(code) == " ") out.set(code)
                    code = listed.nextSetBit(code + 1)
                }
                mapRead = true
            } catch (_: Exception) {
                // A map PDFBox can't read: it goes by code 32.
            }
        }
        if (size == 1) {
            differencesOf((font.getDictionaryObject(COSName.ENCODING) as? COSDictionary)?.takeIf { it !is COSStream })
                ?.forEach { (code, name) -> if (name.name == "space") out.set(code) }
        }
        // Code 32 alone where nothing gives a space; with a map read, only for its width and glyph.
        val unmapped = out.isEmpty && mapRead
        if (out.isEmpty) out.set(32)
        return Spaces(out, unmapped)
    }

    /**
     * Gives [font] a /ToUnicode map without the codes [dropped] says to drop (a new stream: the old
     * one may be another font's too). Where the cut would leave it without any entry, one stays: a
     * code that goes gives U+FFFD (no letter). pdf.js takes an empty map for none, and makes one of
     * its own from the font's encoding instead, also for the codes the pages that stay show; a map
     * with an entry it reads as every viewer does, code by code, and the pages that stay show none
     * of its codes, there as in the map whole. Not a space: PDFBox takes a map's space for the
     * font's. Where that entry can't be written beyond doubt ([withNoLetter]), the map stays whole.
     */
    private fun pruneToUnicode(doc: PDDocument, font: COSDictionary, dropped: Dropped, cache: Cache) {
        val map = font.getDictionaryObject(COSName.TO_UNICODE) as? COSStream ?: return
        val text = try {
            String(cache.bytes(map), Charsets.ISO_8859_1)
        } catch (_: Exception) {
            return
        }
        // The first code the map lists that goes.
        var gone = -1
        val cut = try {
            FontForgetting.withoutCodes(text) { code -> dropped(code).also { if (it && gone < 0 && code <= dropped.last) gone = code } }
        } catch (_: Exception) {
            null
        } ?: return
        if (!cut.changed) return
        val written = if (AN_ENTRY.containsMatchIn(cut.text)) cut.text else withNoLetter(text, cut.text, gone) ?: return
        font.setItem(COSName.TO_UNICODE, cache.stream(doc, written.toByteArray(Charsets.ISO_8859_1)))
    }

    /**
     * [cut], a map left without any entry, with one: [code] gives U+FFFD, written with as many
     * digits as the first code of the map as it was ([text]), before its end (`endcmap`). Null
     * without a code, or where the map ends more than once or the code needs more digits.
     */
    private fun withNoLetter(text: String, cut: String, code: Int): String? {
        if (code < 0) return null
        val end = END_CMAP.findAll(cut).singleOrNull() ?: return null
        val digits = FIRST_CODE.find(text)?.groupValues?.get(1)?.count { !it.isWhitespace() } ?: return null
        val hex = code.toString(16).uppercase().padStart(digits, '0')
        if (hex.length != digits) return null
        return cut.substring(0, end.range.first) + "1 beginbfchar\n<$hex> <FFFD>\nendbfchar\n" + cut.substring(end.range.first)
    }

    private val END_CMAP = Regex("\\bendcmap\\b")

    /** The first code of a map's first bfchar or bfrange section (its digits). */
    private val FIRST_CODE = Regex("begin(?:bfchar|bfrange)\\s*<([0-9A-Fa-f\\s]*)>")

    /**
     * A bfchar or bfrange section with an entry, in a map FontForgetting.withoutCodes understood: it
     * only takes sections that hold nothing but entries, each starting with a code (`<...>`).
     */
    private val AN_ENTRY = Regex("begin(?:bfchar|bfrange)\\s*<")

    /**
     * Whether pdf.js takes [widths] for those of a fixed-pitch font: every one that isn't 0 the same,
     * and the same as [missing] (the width of a code without one) when that isn't 0. It then draws a
     * font that isn't embedded with a fixed-pitch one (and says so of every font).
     */
    private fun fixedPitch(widths: Iterable<Float>, missing: Float): Boolean {
        var first = missing
        for (width in widths) {
            if (width == 0f || width.isNaN()) continue
            if (first == 0f) first = width else if (first != width) return false
        }
        return true
    }

    /**
     * Whether taking the CIDs [dropped] says to drop out of [descendant]'s /W would make pdf.js take
     * the font for a fixed-pitch one, as it wasn't (see [fixedPitch]; /DW counts as the width of a
     * code without one, 1000 without it). A CID listed again takes the width given last, as viewers
     * read it. False where /W isn't as the format has it ([cidMetrics] leaves that whole anyway).
     */
    private fun turnsFixedPitch(descendant: COSDictionary, dropped: Dropped): Boolean {
        val list = descendant.getDictionaryObject(COSName.W) as? COSArray ?: return false
        // Each CID's width; NaN where none is given, which counts as none.
        val widths = FloatArray(0x10000) { Float.NaN }
        var i = 0
        while (i < list.size()) {
            val first = integer(list.getObject(i)) ?: return false
            if (first < 0 || i + 1 >= list.size()) return false
            val next = list.getObject(i + 1)
            if (next is COSArray) {
                if (first.toLong() + next.size() > 0x10000) return false
                for (k in 0 until next.size()) widths[first + k] = (next.getObject(k) as? COSNumber ?: return false).floatValue()
                i += 2
            } else {
                val last = integer(next) ?: return false
                if (last < first || last > 0xFFFF || i + 2 >= list.size()) return false
                val width = list.getObject(i + 2) as? COSNumber ?: return false
                widths.fill(width.floatValue(), first, last + 1)
                i += 3
            }
        }
        val missing = (descendant.getDictionaryObject(COSName.DW) as? COSNumber)?.let { ceil(it.floatValue()) } ?: 1000f
        // As fixedPitch, of the CIDs that stay (or of all).
        fun fixed(staying: Boolean): Boolean {
            var one = missing
            for (cid in widths.indices) {
                val width = widths[cid]
                if (width == 0f || width.isNaN() || staying && dropped(cid)) continue
                if (one == 0f) one = width else if (one != width) return false
            }
            return true
        }
        return fixed(staying = true) && !fixed(staying = false)
    }

    /**
     * The codes whose widths pdf.js (its Font._spaceWidth) goes through, in order, for the width of a
     * Type 1 font's space: the first that isn't 0 gives it. It draws a code at that width where the
     * font's program is missing or can't be read, the code's glyph has no name in the encoding (as
     * code 128 in the standard encoding) and its own width is 0. PDFBox and Android don't use it.
     */
    private val PDFJS_SPACE_CODES = intArrayOf(0x20, 0x2212, 0x31, 0x69, 0x49)

    /**
     * Sets the widths of the dropped codes to 0 (a new array: the old one may be another font's too).
     * Not where the widths left would make a font that wasn't one look fixed-pitch (see [fixedPitch]):
     * a page that stays showing only digits, which have one width, in a font that isn't embedded. In a
     * Type 1 font, the width pdf.js takes for the space stays ([PDFJS_SPACE_CODES]), whichever pages
     * showed its code: an embedded one too, as pdf.js takes a program it can't read for none.
     */
    private fun pruneWidths(font: COSDictionary, dropped: (Int) -> Boolean) {
        val first = integer(font.getDictionaryObject(COSName.FIRST_CHAR)) ?: return
        val widths = font.getDictionaryObject(COSName.WIDTHS) as? COSArray ?: return
        val values = (0 until widths.size()).map { widths.getObject(it) as? COSNumber ?: return }
        val type1 = font.getCOSName(COSName.SUBTYPE).let { it == COSName.TYPE1 || it == COSName.MM_TYPE1 }
        val space = if (type1) PDFJS_SPACE_CODES.map { it - first }.firstOrNull { it in values.indices && values[it].floatValue() != 0f } ?: -1 else -1
        val cut = { i: Int -> dropped(first + i) && i != space }
        if (values.indices.none { cut(it) && values[it].floatValue() != 0f }) return
        val before = values.map { it.floatValue() }
        val missing = ((font.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary)?.getDictionaryObject(COSName.MISSING_WIDTH) as? COSNumber)?.floatValue() ?: 0f
        if (fixedPitch(before.filterIndexed { i, _ -> !cut(i) }, missing) && !fixedPitch(before, missing)) return
        font.setItem(COSName.WIDTHS, COSArray().apply { values.forEachIndexed { i, width -> add(if (cut(i)) COSInteger.ZERO else width) } })
    }

    /**
     * A composite font's /W ([per] 1) or /W2 ([per] 3) without the CIDs [dropped] says to drop (a
     * new array), or null when it has none of them or isn't as the format has it. The entries keep
     * their order, which says which counts where two give one CID; one that loses a CID in its
     * middle becomes two. No page that stays shows a CID dropped, so the width it then has is none's.
     */
    private fun cidMetrics(value: COSBase?, per: Int, dropped: Dropped): COSArray? {
        val list = value as? COSArray ?: return null
        val out = COSArray()
        var changed = false
        var i = 0
        while (i < list.size()) {
            val first = integer(list.getObject(i)) ?: return null
            if (first < 0 || i + 1 >= list.size()) return null
            val next = list.getObject(i + 1)
            if (next is COSArray) {
                // c [w1 w2 ...]: a width (or three numbers) for each CID from c on.
                if (next.size() % per != 0) return null
                val values = (0 until next.size()).map { next.getObject(it) as? COSNumber ?: return null }
                val count = values.size / per
                if (first.toLong() + count > 0x10000) return null
                var k = 0
                while (k < count) {
                    if (dropped(first + k)) {
                        changed = true
                        k++
                        continue
                    }
                    var end = k
                    while (end + 1 < count && !dropped(first + end + 1)) end++
                    out.add(COSInteger.get((first + k).toLong()))
                    out.add(COSArray().apply { values.subList(k * per, (end + 1) * per).forEach(::add) })
                    k = end + 1
                }
                i += 2
            } else {
                // c1 c2 w: one width (or three numbers) for each CID from c1 to c2.
                val last = integer(next) ?: return null
                if (last < first || last > 0xFFFF || i + 2 + per > list.size()) return null
                val values = (0 until per).map { list.getObject(i + 2 + it) as? COSNumber ?: return null }
                var from = first
                while (from <= last) {
                    if (dropped(from)) {
                        changed = true
                        from++
                        continue
                    }
                    var to = from
                    while (to < last && !dropped(to + 1)) to++
                    out.add(COSInteger.get(from.toLong()))
                    out.add(COSInteger.get(to.toLong()))
                    values.forEach(out::add)
                    from = to + 1
                }
                i += 2 + per
            }
        }
        return out.takeIf { changed }
    }

    /** An /Encoding's /Differences as code → glyph name, or null when it isn't as the format has it. */
    private fun differencesOf(encoding: COSDictionary?): TreeMap<Int, COSName>? {
        val out = TreeMap<Int, COSName>()
        val list = encoding?.getDictionaryObject(COSName.DIFFERENCES) as? COSArray ?: return out
        var code: Double? = null
        for (item in items(list)) {
            when (item) {
                is COSNumber -> code = if (item is COSInteger) item.longValue().toDouble() else item.floatValue().toDouble()
                is COSName -> {
                    val at = code
                    if (at == null || at != floor(at) || at < 0 || at > 255) return null
                    out[at.toInt()] = item
                    code = at + 1
                }
                else -> return null
            }
        }
        return out
    }

    /**
     * Names the dropped codes' glyphs /.notdef in /Encoding /Differences, which lists them code by
     * code (in a new dictionary: the old one may be another font's too). Each code stays listed:
     * viewers read a font whose /Differences list is empty, or shorter, otherwise (pdf.js takes one
     * without /BaseEncoding and with an empty list for a font with no encoding, and looks its codes
     * up another way).
     */
    private fun pruneDifferences(font: COSDictionary, dropped: (Int) -> Boolean) {
        val encoding = (font.getDictionaryObject(COSName.ENCODING) as? COSDictionary)?.takeIf { it !is COSStream } ?: return
        val names = differencesOf(encoding) ?: return
        val notdef = COSName.getPDFName(".notdef")
        if (names.none { (code, name) -> dropped(code) && name != notdef }) return
        val list = COSArray()
        var next: Int? = null
        for ((code, name) in names) {
            if (code != next) list.add(COSInteger.get(code.toLong()))
            list.add(if (dropped(code)) notdef else name)
            next = code + 1
        }
        font.setItem(COSName.ENCODING, COSDictionary(encoding).apply { setItem(COSName.DIFFERENCES, list) })
    }

    // ---- Glyphs ----

    /** Which glyph each code leads to: itself ([byCode] null), or its entry in [byCode], and 0 past its end. */
    private class Glyphs(private val byCode: IntArray?) {
        /** The glyphs the codes in [codes] lead to. */
        fun of(codes: BitSet): BitSet {
            if (byCode == null) return codes.clone() as BitSet
            val out = BitSet()
            var code = codes.nextSetBit(0)
            while (code in byCode.indices) {
                out.set(byCode[code])
                code = codes.nextSetBit(code + 1)
            }
            if (code >= 0) out.set(0)
            return out
        }
    }

    /** The glyph each code of a one-byte TrueType font leads to, where that is beyond doubt; else null. */
    private fun simpleGlyphs(font: COSDictionary, descriptor: COSDictionary, program: ByteArray): Glyphs? {
        // Only a font that says it has its own, symbolic encoding, and names none: its codes are then
        // looked up in the program's own (1, 0) table, and with no other table there is no other way.
        if (font.containsKey(COSName.ENCODING)) return null
        val flags = integer(descriptor.getDictionaryObject(COSName.FLAGS)) ?: return null
        if (flags and 4 == 0 || flags and 32 != 0) return null
        return Glyphs(FontForgetting.symbolicGlyphs(program) ?: return null)
    }

    /** The glyph each code of a composite TrueType font leads to, where that is beyond doubt; else null. */
    private fun compositeGlyphs(descendant: COSDictionary, cache: Cache): Glyphs? {
        // Each code its CID (see codeBytes), and each CID its glyph: by itself, or by the font's own table.
        if (descendant.getCOSName(COSName.SUBTYPE) != COSName.CID_FONT_TYPE2) return null
        val map = descendant.getDictionaryObject(COSName.CID_TO_GID_MAP)
        if (map == null || map == COSName.IDENTITY) return Glyphs(null)
        if (map !is COSStream) return null
        val table = try {
            cache.bytes(map)
        } catch (_: Exception) {
            return null
        }
        return Glyphs(IntArray(table.size / 2) { ((table[2 * it].toInt() and 0xFF) shl 8) or (table[2 * it + 1].toInt() and 0xFF) })
    }

    /**
     * Blanks, in [font]'s TrueType program, the glyphs of the codes that are dropped and that no code
     * that stays needs (in a new stream). Only where each code leads to its glyph beyond doubt: a
     * composite font whose codes are its CIDs (Identity-H or -V) with TrueType outlines, or a one-byte
     * TrueType font with its own encoding and a single (1, 0) table, as LibreOffice and ReportLab make
     * them. Every other kind of font program is left as it is, as is one two fonts share.
     */
    private fun pruneProgram(doc: PDDocument, font: COSDictionary, kept: BitSet, spaces: BitSet, dropped: Dropped, users: () -> Map<COSBase, Int>, cache: Cache) {
        val composite = font.getCOSName(COSName.SUBTYPE) == COSName.TYPE0
        var holder = font
        if (composite) {
            val descendants = items(font.getDictionaryObject(COSName.DESCENDANT_FONTS))
            val descendant = descendants.singleOrNull() as? COSDictionary ?: return
            if (descendant is COSStream || users()[descendant] != 1) return
            holder = descendant
        } else if (font.getCOSName(COSName.SUBTYPE) != COSName.TRUE_TYPE) {
            return
        }
        val descriptor = holder.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary ?: return
        val file = descriptor.getDictionaryObject(COSName.FONT_FILE2) as? COSStream ?: return
        if (users()[descriptor] != 1 || users()[file] != 1) return
        val program = try {
            cache.bytes(file)
        } catch (_: Exception) {
            return
        }
        val glyphs = (if (composite) compositeGlyphs(holder, cache) else simpleGlyphs(font, descriptor, program)) ?: return
        val needed = glyphs.of(kept).apply { or(glyphs.of(spaces)) }
        // The codes dropped are those up to the font's last code (see Dropped).
        val blanked = glyphs.of(dropped.set)
        val result = FontForgetting.blankGlyphs(program, needed.codes().toList(), { blanked[it] }, names = composite) ?: return
        if (result === program) return
        descriptor.setItem(COSName.FONT_FILE2, cache.stream(doc, result).apply { setInt(COSName.LENGTH1, result.size) })
    }

    /**
     * Leads the CIDs [dropped] says to drop to no glyph in a composite font's /CIDToGIDMap (in a new
     * stream: the old one may be another font's too). No page that stays shows them.
     */
    private fun pruneGlyphMap(doc: PDDocument, descendant: COSDictionary, dropped: Dropped, cache: Cache) {
        val map = descendant.getDictionaryObject(COSName.CID_TO_GID_MAP) as? COSStream ?: return
        val table = try {
            cache.bytes(map).copyOf()
        } catch (_: Exception) {
            return
        }
        val cids = table.size / 2
        var changed = false
        fun clear(cid: Int) {
            if ((table[2 * cid].toInt() or table[2 * cid + 1].toInt()) != 0) {
                table[2 * cid] = 0
                table[2 * cid + 1] = 0
                changed = true
            }
        }
        var cid = dropped.set.nextSetBit(0)
        while (cid in 0 until cids) {
            clear(cid)
            cid = dropped.set.nextSetBit(cid + 1)
        }
        // A table longer than two bytes for each code: the CIDs past the last code.
        for (past in 0x10000 until cids) if (dropped(past)) clear(past)
        if (changed) descendant.setItem(COSName.CID_TO_GID_MAP, cache.stream(doc, table))
    }

    /** Empties the drawings of a Type 3 font's glyphs that only dropped codes lead to (in a new /CharProcs). */
    private fun pruneCharProcs(doc: PDDocument, font: COSDictionary, kept: BitSet, spaces: BitSet, dropped: (Int) -> Boolean) {
        val procs = (font.getDictionaryObject(COSName.CHAR_PROCS) as? COSDictionary)?.takeIf { it !is COSStream } ?: return
        val names = differencesOf((font.getDictionaryObject(COSName.ENCODING) as? COSDictionary)?.takeIf { it !is COSStream }) ?: return
        // A code that stays must name its glyph here: else a viewer finds it another way.
        val needed = kept.codes().mapTo(HashSet()) { names[it] ?: return }
        // A space without a glyph has none to keep.
        spaces.codes().forEach { code -> names[code]?.let(needed::add) }
        val gone = names.filter { (code, name) -> dropped(code) && name !in needed && procs.containsKey(name) }.values.toSet()
        if (gone.isEmpty()) return
        val empty = doc.document.createCOSStream().apply { createOutputStream().use { it.write("0 0 d0".toByteArray(Charsets.ISO_8859_1)) } }
        val fresh = COSDictionary()
        for ((key, value) in procs.entrySet()) fresh.setItem(key, if (key in gone) empty else value)
        font.setItem(COSName.CHAR_PROCS, fresh)
    }

    /** A font no page that stays shows text with, made a plain one that holds nothing. */
    private fun emptyFont(font: COSDictionary) {
        font.clear()
        font.setItem(COSName.TYPE, COSName.FONT)
        font.setItem(COSName.SUBTYPE, COSName.TYPE1)
        font.setItem(COSName.BASE_FONT, COSName.getPDFName("Helvetica"))
    }

    // ---- Helpers ----

    /** The codes in this set, in order. */
    private fun BitSet.codes(): Sequence<Int> = generateSequence(nextSetBit(0).takeIf { it >= 0 }) { nextSetBit(it + 1).takeIf { next -> next >= 0 } }

    /**
     * A stream's bytes decoded. A font program says how long it is (/Length1), which the bytes are
     * read into at once rather than into one buffer after another twice as long (a program of 20 MB
     * took 80 MB to read).
     */
    private fun bytesOf(stream: COSStream): ByteArray = stream.createInputStream().use { input ->
        // Not believed where it is far more than the bytes as written could hold.
        val said = integer(stream.getDictionaryObject(COSName.LENGTH1))?.takeIf { it in 1..(64 shl 20) && it <= 16L * stream.length } ?: return@use input.readBytes()
        var bytes = ByteArray(said)
        var size = 0
        while (true) {
            if (size == bytes.size) {
                val more = input.read()
                if (more < 0) break
                bytes = bytes.copyOf(2 * bytes.size)
                bytes[size++] = more.toByte()
            }
            val read = input.read(bytes, size, bytes.size - size)
            if (read < 0) break
            size += read
        }
        if (size == bytes.size) bytes else bytes.copyOf(size)
    }

    private fun hex(bytes: ByteArray): String {
        val out = CharArray(2 * bytes.size)
        for (i in bytes.indices) {
            out[2 * i] = HEX_DIGITS[(bytes[i].toInt() shr 4) and 0xF]
            out[2 * i + 1] = HEX_DIGITS[bytes[i].toInt() and 0xF]
        }
        return String(out)
    }

    private const val HEX_DIGITS = "0123456789abcdef"

    private fun flateStream(doc: PDDocument, bytes: ByteArray): COSStream =
        doc.document.createCOSStream().apply { createOutputStream(COSName.FLATE_DECODE).use { it.write(bytes) } }

    /** A whole number, as PDF writes one (also as 32.0); null otherwise. */
    private fun integer(value: COSBase?): Int? {
        if (value is COSInteger) return value.longValue().takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
        val number = (value as? COSNumber)?.floatValue() ?: return null
        return if (number == floor(number) && number in -1e9f..1e9f) number.toInt() else null
    }

    /** The items of [array], resolved; none when it is no array. */
    private fun items(array: COSBase?): List<COSBase?> {
        val list = array?.resolve() as? COSArray ?: return emptyList()
        return (0 until list.size()).map { list.getObject(it) }
    }

    private fun COSBase.resolve(): COSBase? = if (this is COSObject) `object` else this

    private fun <T> identitySet(): MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())
}
