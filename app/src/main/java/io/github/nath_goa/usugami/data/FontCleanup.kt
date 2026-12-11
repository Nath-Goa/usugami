package io.github.nath_goa.usugami.data

import com.tom_roush.fontbox.cmap.CMapParser
import com.tom_roush.fontbox.ttf.TTFParser
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.OperatorName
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
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDFontFactory
import com.tom_roush.pdfbox.pdmodel.font.PDSimpleFont
import com.tom_roush.pdfbox.pdmodel.font.PDTrueTypeFont
import com.tom_roush.pdfbox.pdmodel.font.encoding.Encoding
import com.tom_roush.pdfbox.pdmodel.font.encoding.GlyphList
import com.tom_roush.pdfbox.pdmodel.font.encoding.MacRomanEncoding
import com.tom_roush.pdfbox.pdmodel.font.encoding.StandardEncoding
import com.tom_roush.pdfbox.pdmodel.font.encoding.WinAnsiEncoding
import io.github.nath_goa.usugami.core.CffForgetting
import io.github.nath_goa.usugami.core.ContentTokens
import io.github.nath_goa.usugami.core.FontForgetting
import io.github.nath_goa.usugami.core.Type1Forgetting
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
     *
     * With [renumber] (and neither [everyFont] nor a [cache] that keeps, with every page given in
     * the page tree), a font that numbers its letters as the document first showed them is written
     * again where that is understood beyond doubt, with the codes the pages that stay show, its
     * glyphs and what is ordered by them in an order that depends only on what is left (see
     * FontRenumbering). The pages that stay then hold other bytes, but look and copy out as before.
     * Two rules for the caller then: no PDFBox font or form made of [doc] before may be used on it
     * afterwards (the fonts and content streams it read are no longer those of the pages), and a
     * form only the pages that go drew keeps the old codes, so it must be emptied (as Redactor
     * empties whatever only those pages drew, for its text anyway).
     *
     * Returns how many fonts still tell something of the pages that go by the order of their codes
     * or glyphs. Without [renumber], those [tellsOrder] finds: nothing here changes that. With it,
     * those [tells] or [mayTellUnseen] finds that were not written again, and the fonts of a face
     * LibreOffice wrote as several subsets, split by first use, where a page that goes may have
     * shaped the split ([splitFonts]). The user is told.
     */
    fun forget(doc: PDDocument, staying: Collection<PDPage>, going: Collection<PDPage>, everyFont: Boolean = false, cache: Cache = Cache.NONE, renumber: Boolean = false, check: () -> Unit = {}): Int {
        var telling = 0
        try {
            forgetIn(doc, staying, going, everyFont, cache, renumber, { telling = it }) {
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
        return telling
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
    internal class Stopped(override val cause: Exception) : RuntimeException(cause)

    /**
     * The codes a font forgets: those in [set] up to its last code, [last]; past it (codes no page
     * shows with it), all of them when what the pages that go show with it isn't known ([beyond]).
     */
    private class Dropped(val set: BitSet, val last: Int, private val beyond: Boolean) : (Int) -> Boolean {
        override fun invoke(code: Int): Boolean = if (code <= last) code >= 0 && set[code] else beyond
    }

    private fun forgetIn(doc: PDDocument, staying: Collection<PDPage>, going: Collection<PDPage>, everyFont: Boolean, cache: Cache, renumber: Boolean, telling: (Int) -> Unit, check: () -> Unit) {
        val stays = identitySet<COSDictionary>().apply { staying.mapTo(this) { it.cosObject } }
        val goes = identitySet<COSDictionary>().apply { going.forEach { if (it.cosObject !in stays) add(it.cosObject) } }
        // The pages are read in the document's order, and each code is noted with the page that
        // showed it first: a font may number its codes in that order (see [tellsOrder]).
        val places = IdentityHashMap<COSDictionary, Int>()
        try {
            for (page in doc.pages) if (!places.containsKey(page.cosObject)) places[page.cosObject] = places.size
        } catch (_: Exception) {
            // A page tree that can't be walked: the pages given are read in any order, and nothing is said of the order.
            places.clear()
        }
        val inOrder = { pages: Collection<COSDictionary> -> pages.sortedBy { places[it] ?: Int.MAX_VALUE } }
        val placed = !everyFont && places.isNotEmpty() && goes.all { it in places } && stays.all { it in places }
        // Fonts are numbered again only where each page's place is known, and for one document alone.
        val renumbering = renumber && placed && cache === Cache.NONE

        // What the pages that go show, and with which fonts.
        val hidden = Reading(noting = renumbering)
        val unread = ArrayList<COSDictionary>()
        for (page in inOrder(goes)) {
            check()
            hidden.place = places[page] ?: Int.MAX_VALUE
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
        // Renumbering, the strings shown with a font whose codes may be written again are noted, and where.
        val checking = if (renumbering) FontRenumbering.Checking(hidden.shown.keys.filterTo(identitySet<COSDictionary>()) { FontRenumbering.watched(it) }) else null
        val reach = Reach(identitySet<COSBase>().apply { addAll(hidden.shown.keys) })
        val shownThere = Reading(checking, noting = renumbering)
        val unreadThere = ArrayList<COSDictionary>()
        val notRead = ArrayList<COSDictionary>()
        for (page in inOrder(stays)) {
            check()
            val resources = resourcesOf(page)
            if (!(resources != null && reach.from(resources)) && !reach.from(page.getDictionaryObject(COSName.ANNOTS))) {
                notRead += page
                continue
            }
            shownThere.place = places[page] ?: Int.MAX_VALUE
            try {
                shownThere.page(page)
            } catch (_: NotUnderstood) {
                // A page that stays can't be read: it might show any letter of any font it can
                // reach, and those stay whole. The fonts it can't reach are cut all the same: one
                // such page no longer keeps every font of the PDF as it was.
                unreadThere += page
                notRead += page
            }
        }
        // All of them in one walk (the widgets of a form all lead to the whole tree of its fields),
        // and whatever a page that goes set as a font counts as one, a font that doesn't say it is
        // one too (a viewer needs no /Type to draw with it).
        everyFontOf(unreadThere, shownThere, hidden.shown.keys)
        // A page that stays and wasn't read whole may draw a form whose strings were noted under
        // another page's fonts: with fonts of its own named the same, or none.
        checking?.unread(notRead + places.keys.filter { it !in stays && it !in goes })
        // Whether each font the pages share tells the order, found while the fonts are as they were.
        val tellers = identitySet<COSDictionary>()
        val firsts = identitySet<COSDictionary>()
        // Fonts that number their letters by first use whose staying pages show a code a page that went showed first
        // in no way a viewer copies out as typed (see [unspoken]).
        val unspokenFor = identitySet<COSDictionary>()
        val spacesOf = IdentityHashMap<COSDictionary, Spaces>()
        val settled = IdentityHashMap<COSDictionary, Int>()
        // The first place a page that stays may show any font without being read to its end, or a page that is neither.
        val unreadFrom = (unreadThere.map { places[it] ?: 0 } + places.filter { (page, _) -> page !in stays && page !in goes }.values).minOrNull() ?: Int.MAX_VALUE
        if (renumbering) {
            for ((font, codes) in hidden.shown) {
                val kept = shownThere.shown[font] ?: continue
                // Font by font: one whose map PDFBox can't read (nested too deep, too big) isn't
                // numbered again, and counts where it was found to tell before that or would count
                // without numbering; the others go on.
                val understood = try {
                    if (shownFirstThere(codes, kept)) firsts += font
                    if (tells(font, codes, kept) || font in firsts && mayTellUnseen(font, codes, kept)) tellers += font
                    if (FontRenumbering.byFirstUse(font, font in firsts, font in tellers) && unspoken(font, codes, kept)) unspokenFor += font
                    val size = codeBytes(font)
                    if (size != 0) spacesOf[font] = spaceCodes(font, size, cache)
                    settled[font] = settledCodes(codes, kept, unreadFrom)
                    true
                } catch (_: Exception) {
                    false
                } catch (_: OutOfMemoryError) {
                    false
                } catch (_: StackOverflowError) {
                    false
                }
                if (!understood) {
                    spacesOf.remove(font)
                    if (tellsOrder(codes, kept)) tellers += font
                }
            }
            telling(tellers.size)
        } else if (placed) {
            telling(hidden.shown.count { (font, codes) -> shownThere.shown[font]?.let { tellsOrder(codes, it) } == true })
        }
        // A form field's text is drawn by the viewer, with the font its /DA names (its own, or the
        // one it takes from the fields above it or from the form): that font stays whole wherever a
        // viewer looks it up, a font without /Type too (PDFBox and pdf.js need none). That is the
        // form's own list, those of the fields above, and the list of each look of the field (a
        // viewer draws such a look again when a value is typed in, or when the form asks it to,
        // /NeedAppearances; pdf.js takes the font from the look's list, and pdf-lib puts a field's
        // font only there). So it is for a comment that says how its text is set (/DA, a free text
        // comment's). Only for what is on a page that stays, and only the fonts named: LibreOffice
        // gives the form, each field and each look the list of every font of the PDF, and to keep
        // all a list holds whole was to let no font forget anything. Where a /DA can't be read,
        // all the lists hold stays whole.
        val whole = identitySet<COSBase>()
        val listedSeen = identitySet<COSBase>()
        val listed = { list: COSBase? -> walk(list, seen = listedSeen) { whole += it; false } }
        val form = doc.documentCatalog.cosObject.getDictionaryObject(COSName.ACRO_FORM) as? COSDictionary
        var fields = false
        for (page in stays) {
            for (annotation in items(page.getDictionaryObject(COSName.ANNOTS))) {
                if (annotation !is COSDictionary) continue
                if (annotation.getCOSName(COSName.SUBTYPE) != COSName.WIDGET && !annotation.containsKey(COSName.DA)) continue
                if (annotation.getCOSName(COSName.SUBTYPE) == COSName.WIDGET) fields = true
                val lists = ArrayList<COSBase?>()
                val styles = ArrayList<COSBase?>()
                for (look in looksOf(annotation)) lists += look.getDictionaryObject(COSName.RESOURCES)
                var field: COSBase? = annotation
                var depth = 0
                while (field is COSDictionary && depth++ < MAX_DEPTH) {
                    lists += field.getDictionaryObject(COSName.DR)
                    styles += field.getDictionaryObject(COSName.DA)
                    field = field.getDictionaryObject(COSName.PARENT)
                }
                lists += form?.getDictionaryObject(COSName.DR)
                styles += form?.getDictionaryObject(COSName.DA)
                val names = fontsNamed(styles)
                for (list in lists) {
                    if (names == null) {
                        listed(list)
                        continue
                    }
                    val fonts = (list as? COSDictionary)?.getDictionaryObject(COSName.FONT) as? COSDictionary ?: continue
                    for (name in names) listed(fonts.getDictionaryObject(name))
                }
            }
        }

        // Chrome's viewer (PDFium) writes a letter the field's own font hasn't with any font of the
        // form's list that isn't embedded and has the letter, whatever its name: those stay whole
        // too while a page that stays has a field. The embedded ones it doesn't take that way.
        if (fields) {
            val fonts = (form?.getDictionaryObject(COSName.DR) as? COSDictionary)?.getDictionaryObject(COSName.FONT) as? COSDictionary
            for (key in fonts?.keySet().orEmpty()) {
                val font = fonts?.getDictionaryObject(key) as? COSDictionary ?: continue
                if (!embedded(font)) whole += font
            }
        }

        // The boxes of the fonts that may be numbered again, before they forget and after: see FontRenumbering.Boxes.
        val boxes = if (renumbering) {
            try {
                FontRenumbering.Boxes(hidden.shown.keys.filter { font -> font !in whole && shownThere.shown[font]?.all == false })
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
        } else {
            null
        }
        var users: Map<COSBase, Int>? = null
        val usersOnce = { users ?: usersOf(doc).also { users = it } }
        // First what can't fail: a font no page that stays shows text with is emptied. Then each of
        // the others by itself, so that one that can't be done (too big to hold twice, a stream
        // that can't be read) stays whole alone, and not every font after it too.
        for (font in hidden.shown.keys) if (font !in whole && shownThere.shown[font] == null) emptyFont(font)
        for ((font, codes) in hidden.shown) {
            check()
            if (font in whole) continue
            val kept = shownThere.shown[font] ?: continue
            if (kept.all) continue
            try {
                forgetSome(doc, font, codes, kept, usersOnce, cache, renumber)
            } catch (e: Stopped) {
                throw e
            } catch (_: Exception) {
                // forgetCodes has put the font back as it was.
            } catch (_: OutOfMemoryError) {
            } catch (_: StackOverflowError) {
            }
        }

        // Then the fonts that number their letters by first use are numbered again, where that is
        // understood beyond doubt; the others still tell, and the user is told of those.
        if (!renumbering) return
        // Where the boxes can't be known, every font counts as one whose box says too much.
        val leaking = try {
            boxes?.leaking()
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
        val wanted = hidden.shown.mapNotNull { (font, _) ->
            val kept = shownThere.shown[font] ?: return@mapNotNull null
            val spaces = spacesOf[font] ?: return@mapNotNull null
            if (kept.all) return@mapNotNull null
            FontRenumbering.Wanted(font, kept.set, spaces, first = font in firsts, tells = font in tellers, leaks = leaking == null || font in leaking, settled = settled[font] ?: 0)
        }
        val done = try {
            FontRenumbering.renumber(
                doc, wanted, checking!!, whole, identitySet<COSDictionary>().apply { addAll(hidden.starts); addAll(shownThere.starts) },
                identitySet<COSDictionary>().apply { addAll(hidden.came); addAll(shownThere.came) },
                { origin, watch -> Reading(watch, shallow = true).again(origin) }, check,
            )
        } catch (e: Stopped) {
            throw e
        } catch (_: Exception) {
            // Nothing is changed before everything is known to hold (see FontRenumbering): the fonts stay as they are.
            emptySet()
        } catch (_: OutOfMemoryError) {
            emptySet()
        } catch (_: StackOverflowError) {
            emptySet()
        }
        val told = identitySet<COSDictionary>()
        for (font in tellers) if (font !in done || font in unspokenFor) told += font
        for (font in unspokenFor) if (font !in tellers) told += font
        told += splitFonts(hidden, shownThere, whole)
        telling(told.size)
    }

    /** The tag that stands before the name of a font subset ("ABCDEF+DejaVuSans"). */
    private val SUBSET_TAG = Regex("[A-Z]{6}\\+.+")

    /** How many different codes (code 0 not counted) LibreOffice puts in a subset before it begins the next one. */
    private const val SUBSET_CODES = 255

    /** A font's name: /BaseFont, else its descriptor's /FontName, else its /Name. */
    private fun nameOf(font: COSDictionary): String? =
        (font.getDictionaryObject(COSName.BASE_FONT) as? COSName)?.name
            ?: ((font.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary)?.getDictionaryObject(COSName.FONT_NAME) as? COSName)?.name
            ?: (font.getDictionaryObject(COSName.NAME) as? COSName)?.name

    /**
     * One font of a family of subsets: the places (of the page in the document) its codes were first shown at by pages that go
     * ([gone]) and by pages that stay ([kept]), whether a font of the family was [unread], and whether a page that stays shows it
     * and it is kept ([staying]).
     */
    private class Subset(val font: COSDictionary, val gone: Map<Int, Int>, val kept: Map<Int, Int>, val unread: Boolean, stays: Boolean) {
        val codes = (gone.keys + kept.keys).filter { it != 0 }
        private fun first(code: Int) = minOf(gone[code] ?: Int.MAX_VALUE, kept[code] ?: Int.MAX_VALUE)
        val low = codes.minOfOrNull { first(it) } ?: Int.MAX_VALUE
        val high = codes.maxOfOrNull { first(it) } ?: -1
        val full = codes.size == SUBSET_CODES
        val staying = kept.isNotEmpty() && stays
    }

    /**
     * The fonts of a face that LibreOffice wrote as several subsets, numbering the letters of the whole PDF by first use and
     * beginning a new subset at every 255 of them, where a page that goes may have shaped the split: the fonts of the subsets a
     * page that stays shows are then counted, as nothing here can move a letter from one subset to another. A face is counted
     * only where every subset before the last holds exactly 255 codes, one after the other in the order they were first shown,
     * so PDFs from other makers, which split a face in other ways, are not.
     */
    private fun splitFonts(hidden: Reading, shownThere: Reading, whole: Set<COSBase>): Set<COSDictionary> {
        val families = LinkedHashMap<String, MutableList<COSDictionary>>()
        val fonts = identitySet<COSDictionary>().apply { addAll(hidden.shown.keys); addAll(shownThere.shown.keys) }
        for (font in fonts) {
            if (codeBytes(font) != 1) continue
            val name = nameOf(font)?.takeIf { SUBSET_TAG.matches(it) } ?: continue
            families.getOrPut(font.getCOSName(COSName.SUBTYPE)?.name + " " + name.substring(7)) { ArrayList() } += font
        }
        fun places(codes: Codes?) = codes?.firsts?.associate { (it and 0xFFFFFFFFL).toInt() to (it ushr 32).toInt() } ?: emptyMap()
        val told = identitySet<COSDictionary>()
        for (family in families.values) {
            if (family.size < 2) continue
            val subsets = family.map { font ->
                val gone = hidden.shown[font]
                val kept = shownThere.shown[font]
                Subset(font, places(gone), places(kept), gone?.all == true || kept?.all == true, font !in whole)
            }
            // A font whose text isn't read is not judged here.
            if (subsets.any { it.unread }) continue
            // The order the subsets were begun in: by the first page they show a code on, a full one before one that isn't,
            // and one that ended earlier before one that ended later (two full subsets can begin on a page that shows more
            // than 255 different letters; their order in the family, which comes from a set, is not an order to rely on).
            val ordered = subsets.sortedWith(compareBy({ it.low }, { if (it.full) 0 else 1 }, { it.high }))
            // Every subset but the last full, and each begun no earlier than the one before ended.
            if (ordered.none { it.full } || (0 until ordered.size - 1).any { !ordered[it].full || ordered[it].high > ordered[it + 1].low }) continue
            // A page that goes first showed a code of the face (before any page that stays did) at or before the page where
            // a subset before the last had its last code shown first: which of the codes of a page came first isn't known, so
            // a split that page may have shaped is counted wherever that can't be ruled out.
            val earliest = subsets.flatMap { s -> s.gone.filter { (code, place) -> code != 0 && place < (s.kept[code] ?: Int.MAX_VALUE) }.values }.minOrNull()
            if (earliest == null || earliest > ordered[ordered.size - 2].high) continue
            val staying = ordered.filter { it.staying }
            if (staying.size >= 2) staying.forEach { told += it.font }
        }
        return told
    }

    /**
     * Whether a page that goes was the first to show a code that a page that stays shows, and what a
     * page that stays copies out for it may be what only that page typed: a font may give such a code
     * an entry in its map with the text of the group of letters that first used its glyph (and a code
     * without an entry copies out as the character with its own number), and numbering the codes
     * again changes neither. That is so where no page that stays shows the code bare ([Codes.bare]),
     * and where one does but the entry is a group, more than one character of which is not plain
     * ASCII (a letter and its accent typed apart, the letters of a script that joins them): the
     * glyph is then the same whichever way the group was typed, and the staying page copies out the
     * going page's typing. An entry of ASCII letters alone (ffi, fi) is what any page would have
     * typed for that glyph. Nothing is said where what the pages that go show isn't known, or where
     * the map can't be read.
     */
    private fun unspoken(font: COSDictionary, gone: Codes, kept: Codes): Boolean {
        if (gone.all || kept.all) return false
        val seen = BitSet()
        var entries: Map<Int, String>? = null
        var read = false
        for ((first, going) in firstsOf(gone, kept)) {
            val code = first.toInt()
            if (seen[code]) continue
            seen.set(code)
            if (!going || !kept.set[code]) continue
            if (!kept.bare[code]) return true
            if (!read) {
                entries = entriesOf(font)
                read = true
            }
            if (entries?.get(code)?.let { isGroup(it) } == true) return true
        }
        return false
    }

    /** What [font]'s /ToUnicode says of each code (UTF-16BE in hexadecimal digits, see [FontForgetting.letters]), or null where there is none or it isn't understood. */
    private fun entriesOf(font: COSDictionary): Map<Int, String>? {
        val size = codeBytes(font)
        val map = font.getDictionaryObject(COSName.TO_UNICODE) as? COSStream ?: return null
        if (size == 0) return null
        return try {
            FontForgetting.letters(String(bytesOf(map), Charsets.ISO_8859_1), 2 * size)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Whether the map entry [hex] (UTF-16BE, in hexadecimal digits) is more than one character of which one
     * is not ASCII. A variation selector or a joiner doesn't count as one: a heart emoji with its selector
     * is the one letter, typed with or without it.
     */
    private fun isGroup(hex: String): Boolean {
        if (hex.length % 4 != 0) return false
        val text = StringBuilder()
        for (at in hex.indices step 4) text.append(hex.substring(at, at + 4).toInt(16).toChar())
        var characters = 0
        var plain = true
        var at = 0
        while (at < text.length) {
            val character = text.codePointAt(at)
            at += Character.charCount(character)
            if (character in 0xFE00..0xFE0F || character in 0xE0100..0xE01EF || character == 0x200C || character == 0x200D) continue
            characters++
            if (character > 0x7F) plain = false
        }
        return characters > 1 && !plain
    }

    /**
     * Whether a page that goes was the first to show one of a font's codes ([gone] on the pages
     * that go, [kept] on those that stay): then its codes may say something of those pages by
     * their order, kept or not (an empty slot still has its place among the others). So it is
     * where what the pages that go show isn't known.
     */
    private fun shownFirstThere(gone: Codes, kept: Codes): Boolean {
        if (gone.all) return true
        val seen = BitSet()
        for ((first, going) in firstsOf(gone, kept)) {
            val code = first.toInt()
            if (seen[code]) continue
            seen.set(code)
            if (going) return true
        }
        return false
    }

    /**
     * How many codes, from 1 on, the pages that stay show first one after the other in that order
     * before any page that goes (or one read only in part, from [unreadFrom] on) may show the font:
     * the pages in their order, up to the first page that goes and shows it. Where a font numbers its
     * letters by first use, those letters are a fact of those pages alone: the same whatever the
     * pages that go show, and so is the letter at any of those codes.
     */
    private fun settledCodes(gone: Codes, kept: Codes, unreadFrom: Int): Int {
        if (gone.all || kept.all) return 0
        val limit = minOf(unreadFrom.toLong(), gone.firsts.firstOrNull()?.let { it ushr 32 } ?: Long.MAX_VALUE)
        var settled = 0
        for (first in kept.firsts) {
            if ((first ushr 32) >= limit || first.toInt() != settled + 1) break
            settled++
        }
        return settled
    }

    /** Each code as the pages show it, in their order: the place of the page and the code; and whether it is a page that goes. */
    private fun firstsOf(gone: Codes, kept: Codes): List<Pair<Long, Boolean>> =
        ((if (gone.all) emptyList() else gone.firsts.map { it to true }) + kept.firsts.map { it to false }).sortedBy { it.first ushr 32 }

    /**
     * Whether [font] still tells something of the pages that go by the order of its codes or
     * glyphs, found as [tellsOrder] finds it but wider. A page that goes was the first to show
     * one of its codes ([shownFirstThere]), and the codes the pages show count up from 0 or 1 with
     * none left out, [MIN_COUNTED] or more of them (in whatever order the pages show them: cairo
     * writes a form's text after the page's); or they rise in the order first shown by one of
     * three numberings: the code itself; the place of its entry in the /ToUnicode map as written
     * (cairo writes a font that names its letters, whose codes are the letters' own, in the order
     * of first use there); or, in such a font (FontRenumbering.named), the glyph it leads to
     * (cairo's glyphs come in that order too). A font a page that stays couldn't be read for
     * counts by what was read before: it is left whole, the letters only the pages that go showed
     * in it too.
     */
    private fun tells(font: COSDictionary, gone: Codes, kept: Codes): Boolean {
        if (!shownFirstThere(gone, kept)) return false
        if (!gone.all) {
            val all = (gone.set.clone() as BitSet).apply { or(kept.set) }
            val first = all.nextSetBit(0)
            if (first in 0..1 && all.nextClearBit(first) == all.length() && all.cardinality() >= MIN_COUNTED) return true
        }
        val firsts = firstsOf(gone, kept)
        if (rises(firsts) { it }) return true
        val size = codeBytes(font)
        val entries = if (size == 0) null else (font.getDictionaryObject(COSName.TO_UNICODE) as? COSStream)?.let { map ->
            try {
                FontForgetting.letters(String(bytesOf(map), Charsets.ISO_8859_1), 2 * size)
            } catch (_: Exception) {
                null
            }
        }
        if (entries != null) {
            val placeOf = HashMap<Int, Int>()
            for ((i, code) in entries.keys.withIndex()) placeOf[code] = i
            if (rises(firsts) { placeOf[it] }) return true
        }
        if (FontRenumbering.named(font)) {
            val read = try {
                PDFontFactory.createFont(font) as? PDTrueTypeFont
            } catch (_: Exception) {
                null
            }
            if (read != null && rises(firsts) { code -> try { read.codeToGID(code).takeIf { it > 0 } } catch (_: Exception) { null } }) return true
        }
        return false
    }

    /**
     * Whether a font that names its letters by a Latin encoding, a code of which a page that goes
     * showed first, may tell the order where [tells] doesn't see it: cairo writes such a font's
     * glyphs and /ToUnicode map in the order it first used each letter, but a group's letters after
     * the page's, where the reading meets them at the group, so they don't rise. A TrueType one
     * (FontRenumbering.named) is taken so where its map lists no code the pages don't show (cairo's
     * lists those used and no other; a font that keeps a whole font's map, as Word's, is in an
     * order of its own), or what they show isn't known: numbering it again changes the font alone.
     * A Type 1 one is taken so only where its map is also out of the order of its codes, as cairo's
     * is (other writers list the codes in their order); numbered again where it is of a shape
     * FontRenumbering knows, it is no longer counted.
     */
    private fun mayTellUnseen(font: COSDictionary, gone: Codes, kept: Codes): Boolean {
        val named = FontRenumbering.named(font)
        if (!named && !typeOneByName(font)) return false
        if (named && (gone.all || kept.all)) return true
        val map = font.getDictionaryObject(COSName.TO_UNICODE) as? COSStream ?: return false
        val entries = FontForgetting.letters(String(bytesOf(map), Charsets.ISO_8859_1), 2) ?: return named
        if (!gone.all && !kept.all && !entries.keys.all { gone.set[it] || kept.set[it] }) return false
        return named || entries.keys.zipWithNext().any { (a, b) -> b < a }
    }

    /** Whether [font] is a Type 1 font (a Type 1 or CFF program) whose codes are those of a Latin encoding it names, as cairo writes one. */
    private fun typeOneByName(font: COSDictionary): Boolean =
        font !is COSStream && font.getCOSName(COSName.SUBTYPE).let { it == COSName.TYPE1 || it == COSName.MM_TYPE1 } &&
            font.getDictionaryObject(COSName.ENCODING) is COSName

    /**
     * Whether the codes of [firsts], each the first time shown, rise when numbered by [number] (a
     * code it gives no number is passed over): [MIN_ORDERED] or more, or [MIN_COUNTED] or more
     * that count up one by one from 0 or 1.
     */
    private fun rises(firsts: List<Pair<Long, Boolean>>, number: (Int) -> Int?): Boolean {
        val seen = BitSet()
        var last = -1
        var count = 0
        var counted = true
        for ((first, _) in firsts) {
            val code = first.toInt()
            if (seen[code]) continue
            seen.set(code)
            val n = number(code) ?: continue
            if (n <= last) return false
            if (if (count == 0) n > 1 else n != last + 1) counted = false
            last = n
            count++
        }
        return count >= MIN_ORDERED || counted && count >= MIN_COUNTED
    }

    /**
     * Whether a font's codes tell something of the pages that go though it forgets what only they
     * showed. LibreOffice, cairo and others give a font's letters their codes in the order the
     * document first shows them: 1 for the first letter of page 1, 2 for the next new one, and so
     * on. A code a page that stays shows too keeps its number (the page isn't written again), and a
     * low number on a later page then says that an earlier page showed that letter first, and
     * before or after which others. Read in the order of its codes, such a font gives the first
     * pages' text with every letter's repeats left out.
     *
     * So it is when the codes shown with the font ([gone] on the pages that go, [kept] on those
     * that stay) rise in the very order the pages first show them, and a page that goes was the
     * first to show a code that stays: over at least [MIN_ORDERED] of them (text set with codes
     * that stand for the letters themselves, as most is, doesn't rise so long: "the" alone has
     * them fall), or over [MIN_COUNTED] when they count up one by one from 0 or 1, as no such
     * text does (a name of five letters is enough to tell). Nothing here changes it: the codes
     * would have to be numbered again on the pages that stay, which are kept as they are. The
     * user is told.
     */
    private fun tellsOrder(gone: Codes, kept: Codes): Boolean {
        if (gone.all || kept.all) return false
        // Each a page's place and a code; those of one page are all in one of the two lists, in the
        // order shown, and the sort keeps that order.
        val firsts = (gone.firsts.map { it to true } + kept.firsts.map { it to false }).sortedBy { it.first ushr 32 }
        val seen = BitSet()
        var last = -1
        var count = 0
        var counted = true
        var told = false
        for ((first, going) in firsts) {
            val code = first.toInt()
            if (seen[code]) continue
            seen.set(code)
            if (code <= last) return false
            if (if (count == 0) code > 1 else code != last + 1) counted = false
            last = code
            count++
            if (going && kept.set[code]) told = true
        }
        return told && (count >= MIN_ORDERED || counted && count >= MIN_COUNTED)
    }

    /** Makes [font] forget the codes the pages that go show ([codes]) and none that stays does ([kept]). */
    private fun forgetSome(doc: PDDocument, font: COSDictionary, codes: Codes, kept: Codes, usersOnce: () -> Map<COSBase, Int>, cache: Cache, renumber: Boolean) {
        val size = codeBytes(font)
        if (size == 0) return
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
        if (gone.isEmpty && !unmapsSpace) return
        if (!facts.seenKnown) {
            facts.seen = seen(font)
            facts.seenKnown = true
        }
        // A font PDFBox can't read stays whole: whether its space would stay as wide isn't known.
        val before = facts.seen ?: return
        // For a redaction, code 32's glyph, which stays for its width alone, has no outline: it is the letter that is
        // the 32nd by first use (see [pruneTrueType]).
        forgetCodes(doc, font, before, kept.set, spaces.codes, dropped, unmapping, usersOnce, cache, hollowSpace = renumber && unmapsSpace)
    }

    /** Whether [font], or the font a composite one is made of, comes with its program. */
    private fun embedded(font: COSDictionary): Boolean =
        (listOf(font) + items(font.getDictionaryObject(COSName.DESCENDANT_FONTS)).filterIsInstance<COSDictionary>()).any { part ->
            (part.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary)?.let { descriptor -> PROGRAM_KEYS.any(descriptor::containsKey) } == true
        }

    /**
     * The names of the fonts that [styles] set (each a /DA: a few operators that end with the
     * font's name and size before Tf); null if one of them can't be read, or is no text.
     */
    internal fun fontsNamed(styles: List<COSBase?>): Set<COSName>? {
        val names = HashSet<COSName>()
        for (style in styles) {
            if (style == null) continue
            val text = style as? COSString ?: return null
            try {
                val parser = PDFStreamParser(text.bytes)
                val operands = ArrayList<COSBase>()
                while (true) {
                    val token = parser.parseNextToken() ?: break
                    if (token is COSBase) {
                        operands += token
                        continue
                    }
                    if (token is Operator && token.name == OperatorName.SET_FONT_AND_SIZE) for (operand in operands) if (operand is COSName) names += operand
                    operands.clear()
                }
            } catch (_: Exception) {
                return null
            } catch (_: StackOverflowError) {
                // Lists nested deeper than the parser can follow.
                return null
            } catch (_: OutOfMemoryError) {
                return null
            }
        }
        return names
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
     * says to: those [dropped] says to, and code 32 where it stays only for its width ([Spaces.unmapped]);
     * with [hollowSpace], a TrueType program also empties the glyph of that code (see [pruneTrueType]).
     */
    private fun forgetCodes(doc: PDDocument, font: COSDictionary, before: Seen, kept: BitSet, spaces: BitSet, dropped: Dropped, unmapping: Dropped, users: () -> Map<COSBase, Int>, cache: Cache, hollowSpace: Boolean = false) {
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
            if (font.getCOSName(COSName.SUBTYPE) == COSName.TYPE3) pruneCharProcs(doc, font, kept, spaces, dropped) else pruneProgram(doc, font, kept, spaces, dropped, users, cache, hollowSpace)
            pruneToUnicode(doc, font, unmapping, cache)
            // The lists of every glyph the font program has, by name (/CharSet) or by CID (/CIDSet),
            // would still name those now dropped. No viewer needs either.
            if (descriptor != null && descriptor !is COSStream) {
                descriptor.removeItem(COSName.CHAR_SET)
                descriptor.removeItem(COSName.CID_SET)
            }
            val names = font.getItem(COSName.ENCODING)
            // The lists of widths as they were: the font's own, or its descendant's.
            val widths = ArrayList<Triple<COSDictionary, COSName, COSBase?>>()
            if (font.getCOSName(COSName.SUBTYPE) != COSName.TYPE0) {
                pruneDifferences(font, kept, dropped)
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
    internal fun seen(font: COSDictionary): Seen? = try {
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
    private fun everyFontOf(pages: Collection<COSDictionary>, reading: Reading, known: Set<COSDictionary> = emptySet()) {
        val reached = identitySet<COSDictionary>()
        val seen = identitySet<COSBase>()
        for (page in pages) {
            fontsUnder(resourcesOf(page), reached, seen, known)
            fontsUnder(page.getDictionaryObject(COSName.ANNOTS), reached, seen, known)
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

    /** How many codes must rise in the order first shown before a font is said to number them so. */
    private const val MIN_ORDERED = 8

    /** How many are enough when they count up one by one from 0 or 1. */
    private const val MIN_COUNTED = 3

    /** A content stream that isn't as the PDF format has it, or more than this reads. */
    private class NotUnderstood : RuntimeException(null, null, false, false)

    /** The codes shown with a font, or [all] of them: how its text is written isn't understood. */
    private class Codes {
        var all = false
        val set = BitSet()

        /**
         * The codes shown bare: in a page's own content (not a form's or a look's), outside every
         * marked-content sequence with /ActualText. Text in such a sequence is copied out as that
         * says, whatever the font's map gives its codes.
         */
        val bare = BitSet()

        /** Each code once, in the order first shown: the place of the page that showed it, then the code, 32 bits each. */
        val firsts = ArrayList<Long>()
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
        // A stretch a viewer may not know every operator of: the two that mark it draw nothing. Acrobat 4 and 5 put shadings in one.
        "BX" to "", "EX" to "",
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
    internal fun codeBytes(font: COSDictionary): Int = when (font.getCOSName(COSName.SUBTYPE)) {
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

    /**
     * Reads content streams as a viewer runs them, and keeps which codes are shown with which font.
     * [watch] is told of each string shown and of what may make a font's codes unsafe to write
     * again (see FontRenumbering). [shallow]: only the page's or form's own content is read, again,
     * not the forms, patterns, soft masks or glyphs it draws. [noting]: what each run started with
     * and what was come to is kept ([starts], [came]).
     */
    private class Reading(private val watch: FontRenumbering.Watch? = null, private val shallow: Boolean = false, private val noting: Boolean = false) {
        /** Font → the codes shown with it. A font set but never shown has none. */
        val shown = IdentityHashMap<COSDictionary, Codes>()

        /** Where the page being read is in the document. */
        var place = 0
        private var budget = MAX_OPERATIONS

        /** Forms, patterns, soft masks and Type 3 fonts' glyphs already read, with what they were read under. */
        private val read = IdentityHashMap<COSDictionary, MutableSet<Under>>()
        private val sizes = IdentityHashMap<COSDictionary, Int>()

        /** With [noting]: the resources each run started with, and the forms, patterns, soft masks and Type 3 fonts come to; never cleared. */
        val starts = identitySet<COSDictionary>()
        val came = identitySet<COSDictionary>()

        /** The resources of the page being read. */
        private var pageResources: COSDictionary? = null

        /** The resources of a look without its own, which then names nothing. */
        private val none = COSDictionary()

        /** Whether [item] is yet to be read under [under], noting that it now is. */
        private fun firstTime(item: COSDictionary, under: Under) = read.getOrPut(item) { HashSet() }.add(under)

        /** Notes that [font] is set: with a Type 3 font come its glyphs' own drawings, which may show text too. */
        private fun select(font: COSDictionary, resources: COSDictionary, depth: Int) {
            shown.getOrPut(font) { Codes() }
            if (font.getCOSName(COSName.SUBTYPE) != COSName.TYPE3) return
            if (noting) came += font
            if (shallow) return
            val own = font.getDictionaryObject(COSName.RESOURCES) as? COSDictionary ?: resources
            if (!firstTime(font, Under(font, own))) return
            if (depth >= MAX_DEPTH) throw NotUnderstood()
            val procs = font.getDictionaryObject(COSName.CHAR_PROCS) as? COSDictionary ?: return
            for (key in procs.keySet()) {
                val proc = procs.getDictionaryObject(key) as? COSStream ?: throw NotUnderstood()
                // A glyph is drawn with the graphics state of the text it is part of: its font is this one.
                run(sourceOf(FontRenumbering.Origin(proc, listOf(proc), FontRenumbering.OTHER, own, font, inherits = false)), depth + 1)
            }
        }

        private fun show(font: Any?, bytes: ByteArray, bare: Boolean) {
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
                val code = if (size == 1) bytes[i].toInt() and 0xFF else ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
                if (!codes.set[code]) {
                    codes.set.set(code)
                    codes.firsts += (place.toLong() shl 32) or code.toLong()
                }
                if (bare) codes.bare.set(code)
                i += size
            }
        }

        /** Reads [stream] (a form or a look, [kind] FORM; a pattern's cell, a soft mask's group, OTHER) once for each font and resources it is read under. */
        private fun inner(stream: COSStream, resources: COSDictionary, font: Any?, depth: Int, kind: Int) {
            if (depth >= MAX_DEPTH) throw NotUnderstood()
            val ownResources = stream.getDictionaryObject(COSName.RESOURCES) as? COSDictionary
            val own = ownResources ?: resources
            if (noting) came += stream
            // Read already, or being read (a form that draws itself).
            if (!firstTime(stream, Under(font, own))) return
            run(sourceOf(FontRenumbering.Origin(stream, listOf(stream), kind, own, font, inherits = ownResources == null && own !== pageResources)), depth + 1)
        }

        /** Runs [source] as a viewer does, with its resources and the font set at its start. */
        private fun run(source: FontRenumbering.Source, depth: Int) {
            val ops = ContentTokens.read(source.bytes)
            val resources = source.origin.resources
            if (!shallow) {
                budget -= ops.size
                if (budget < 0) throw NotUnderstood()
            }
            if (noting) starts += resources
            watch?.began(source)
            var font = source.origin.font
            val saved = ArrayList<Any?>()
            // The marked-content sequences open, each whether it has an /ActualText; and how many have.
            val marks = ArrayList<Boolean>()
            var spans = 0
            val own = source.origin.kind == FontRenumbering.PAGE
            for (operation in ops) {
                val args = operation.args
                if (!wellFormed(operation.op, args)) throw NotUnderstood()
                when (operation.op) {
                    "q" -> saved += font
                    "Q" -> if (saved.isNotEmpty()) font = saved.removeAt(saved.lastIndex) else watch?.met(FontRenumbering.Met.UNMATCHED_Q)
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
                            if (!shallow) inner(group, resources, UNKNOWN, depth, FontRenumbering.OTHER)
                        }
                    }
                    // Word spacing widens what code 32 shows, whichever letter it is.
                    "Tw" -> if ((args[0] as Double) != 0.0) watch?.met(FontRenumbering.Met.SPACING)
                    "BMC" -> marks += false
                    "BDC" -> {
                        val span = hasActualText(args[1], resources)
                        marks += span
                        if (span) spans++
                    }
                    "EMC" -> if (marks.isNotEmpty() && marks.removeAt(marks.lastIndex)) spans--
                    "Tj", "'" -> (args[0] as ContentTokens.Str).let {
                        watch?.shown(font, it)
                        show(font, it.bytes, own && spans == 0)
                    }
                    "\"" -> (args[2] as ContentTokens.Str).let {
                        if ((args[0] as Double) != 0.0) watch?.met(FontRenumbering.Met.SPACING)
                        watch?.shown(font, it)
                        show(font, it.bytes, own && spans == 0)
                    }
                    "TJ" -> for (item in args[0] as List<*>) {
                        if (item is ContentTokens.Str) {
                            watch?.shown(font, item)
                            show(font, item.bytes, own && spans == 0)
                        } else if (item !is Double) {
                            throw NotUnderstood()
                        }
                    }
                    // An inline image's bytes may have been taken for anything: where a string is isn't sure.
                    "BI" -> watch?.met(FontRenumbering.Met.IMAGE)
                    "Do" -> {
                        val xobject = named(resources, COSName.XOBJECT, args[0]) as? COSStream ?: throw NotUnderstood()
                        // A form is drawn with the graphics state as it is, the font too. A kind
                        // other than a form or an image isn't known to show no text.
                        when (xobject.getCOSName(COSName.SUBTYPE)) {
                            COSName.IMAGE -> {}
                            COSName.FORM -> if (!shallow) inner(xobject, resources, font, depth, FontRenumbering.FORM)
                            else -> throw NotUnderstood()
                        }
                    }
                    "scn", "SCN" -> {
                        val last = args.last()
                        if (last is ContentTokens.Name) {
                            when (val pattern = named(resources, COSName.PATTERN, last)) {
                                is COSStream -> if (!shallow) inner(pattern, resources, UNKNOWN, depth, FontRenumbering.OTHER)
                                is COSDictionary -> {
                                    // A shading pattern may set a graphics state, and its soft mask is content that may show text too.
                                    val state = pattern.getDictionaryObject(COSName.EXT_G_STATE)
                                    if (state != null && (state !is COSDictionary || state is COSStream)) throw NotUnderstood()
                                    val mask = (state as? COSDictionary)?.getDictionaryObject(COSName.SMASK)
                                    if (mask is COSDictionary) {
                                        val group = mask.getDictionaryObject(COSName.G) as? COSStream ?: throw NotUnderstood()
                                        if (!shallow) inner(group, resources, UNKNOWN, depth, FontRenumbering.OTHER)
                                    }
                                }
                                else -> throw NotUnderstood()
                            }
                        }
                    }
                }
            }
            watch?.ran(source)
        }

        /**
         * Reads what [origin] says again, alone (see [shallow]), telling [watch] of it; false where it
         * can't be read to its end.
         */
        fun again(origin: FontRenumbering.Origin): Boolean = try {
            run(sourceOf(origin), 0)
            true
        } catch (_: Exception) {
            false
        } catch (_: OutOfMemoryError) {
            false
        } catch (_: StackOverflowError) {
            false
        }

        /** Reads [page]: its content, and every look of each of its annotations. Throws NotUnderstood. */
        fun page(page: COSDictionary) {
            budget = MAX_OPERATIONS
            try {
                val resources = resourcesOf(page) ?: none
                pageResources = resources
                run(sourceOf(FontRenumbering.Origin(page, contentsOf(page), FontRenumbering.PAGE, resources, null, inherits = false)), 0)
                for (annotation in items(page.getDictionaryObject(COSName.ANNOTS))) {
                    if (annotation !is COSDictionary) continue
                    for (look in looksOf(annotation)) inner(look, none, null, 0, FontRenumbering.FORM)
                }
            } catch (e: Throwable) {
                // What was being read when it failed was noted as read, and isn't: the next page
                // that draws it must fail on it too, not pass it over. What the watch was told of
                // it is half a reading, which it forgets.
                read.clear()
                watch?.abandoned()
                when (e) {
                    is NotUnderstood -> throw e
                    // A stream that can't be decoded, an object that can't be read; a page too big
                    // to read whole here (a map, a drawing): not understood either.
                    is Exception, is StackOverflowError, is OutOfMemoryError -> throw NotUnderstood()
                    else -> throw e
                }
            }
        }
    }

    /**
     * Whether the properties of a marked-content sequence ([properties]: an inline dictionary, or the
     * name of one among the /Properties of [resources]) give it an /ActualText. A name that leads
     * nowhere is taken to: what it names is not known.
     */
    private fun hasActualText(properties: Any?, resources: COSDictionary): Boolean = when (properties) {
        is Map<*, *> -> properties.containsKey("ActualText")
        is ContentTokens.Name -> {
            val named = (resources.getDictionaryObject(COSName.PROPERTIES) as? COSDictionary)?.getDictionaryObject(COSName.getPDFName(nameText(properties.bytes)))
            named !is COSDictionary || named.containsKey(COSName.ACTUAL_TEXT)
        }
        else -> true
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

    /** A page's content streams, in order. */
    internal fun contentsOf(page: COSDictionary): List<COSStream> = when (val contents = page.getDictionaryObject(COSName.CONTENTS)) {
        is COSStream -> listOf(contents)
        is COSArray -> items(contents).filterIsInstance<COSStream>()
        else -> emptyList()
    }

    /** What [origin] says to read: its streams decoded, in a row, a line feed after each, and where each starts. */
    internal fun sourceOf(origin: FontRenumbering.Origin): FontRenumbering.Source {
        val all = ByteArrayOutputStream()
        val starts = IntArray(origin.parts.size)
        val ends = IntArray(origin.parts.size)
        for ((i, stream) in origin.parts.withIndex()) {
            starts[i] = all.size()
            all.write(bytesOf(stream))
            ends[i] = all.size()
            all.write('\n'.code)
        }
        return FontRenumbering.Source(origin, all.toByteArray(), starts, ends)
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
    internal fun resourcesOf(page: COSDictionary): COSDictionary? {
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
    internal fun walk(start: COSBase?, pages: Boolean = false, seen: MutableSet<COSBase> = identitySet(), visit: (COSBase) -> Boolean): Boolean {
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
    private fun fontsUnder(start: COSBase?, into: MutableSet<in COSDictionary>, seen: MutableSet<COSBase> = identitySet(), known: Set<COSDictionary> = emptySet()) {
        walk(start, seen = seen) { item ->
            if (isFont(item) || item is COSDictionary && item in known) into += item as COSDictionary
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
    internal fun fixedPitch(widths: Iterable<Float>, missing: Float): Boolean {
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
    internal val PDFJS_SPACE_CODES = intArrayOf(0x20, 0x2212, 0x31, 0x69, 0x49)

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
    internal fun differencesOf(encoding: COSDictionary?): TreeMap<Int, COSName>? {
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
     *
     * In a Type 3 font the codes no page shows ([kept] are those the pages that stay do) may all
     * have one name, as Chrome's have (g0, its empty glyph; a code is the number of the glyph in
     * the font it came from): a dropped code gets that name then, and can't be told from them.
     * A Type 3 font's names are its own, so any will do; another font's glyphs are looked up by
     * name in its program, where only /.notdef is sure to draw nothing.
     */
    private fun pruneDifferences(font: COSDictionary, kept: BitSet, dropped: (Int) -> Boolean) {
        val encoding = (font.getDictionaryObject(COSName.ENCODING) as? COSDictionary)?.takeIf { it !is COSStream } ?: return
        val names = differencesOf(encoding) ?: return
        var notdef = COSName.getPDFName(".notdef")
        if (font.getCOSName(COSName.SUBTYPE) == COSName.TYPE3) {
            names.filter { (code, _) -> !dropped(code) && !kept[code] }.values.groupingBy { it }.eachCount().maxByOrNull { it.value }
                ?.let { (name, count) -> if (count > 1) notdef = name }
        }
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

    /**
     * For a one-byte TrueType font that names its letters (/WinAnsiEncoding or /MacRomanEncoding,
     * and not symbolic: what Word and many others write), the glyphs that must stay for the codes
     * [kept] and [spaces], and the glyphs to blank for the codes [dropped]; null where that isn't
     * beyond doubt.
     *
     * A viewer finds such a font's glyph by the letter's name: the name's character in the
     * program's Unicode table (3, 1), or, in a program without one, the name's code in its Mac
     * table (1, 0). Every viewer starts there (the PDF standard says so, and PDFium, pdf.js,
     * PDFBox and MuPDF do), and they differ only in what they try when that finds nothing. So a
     * code that stays must be found there, by a name every viewer reads alike (one of the Latin
     * sets): otherwise the font is left whole. What must stay is still taken widely: every glyph
     * any table or the glyph names give for the code that stays, by its name or by the code itself.
     * What is blanked is taken narrowly: the glyphs the dropped codes' names lead to, and none
     * that must stay.
     */
    internal fun namedGlyphs(font: COSDictionary, descriptor: COSDictionary, program: ByteArray, kept: BitSet, spaces: BitSet, dropped: BitSet): Pair<BitSet, BitSet>? {
        val flags = integer(descriptor.getDictionaryObject(COSName.FLAGS)) ?: return null
        // Said to be symbolic, or to be neither: viewers then differ in where they look first.
        if (flags and 4 != 0 || flags and 32 == 0) return null
        val base: Encoding
        val differences: Map<Int, COSName>
        when (val encoding = font.getDictionaryObject(COSName.ENCODING)) {
            is COSName -> {
                base = latinEncoding(encoding) ?: return null
                differences = emptyMap()
            }
            is COSStream -> return null
            is COSDictionary -> {
                // Without a base, viewers take different ones.
                base = latinEncoding(encoding.getDictionaryObject(COSName.BASE_ENCODING) as? COSName) ?: return null
                differences = differencesOf(encoding) ?: return null
            }
            else -> return null
        }
        val read = try {
            TTFParser(true).parse(ByteArrayInputStream(program))
        } catch (_: Exception) {
            return null
        }
        try {
            val tables = read.cmap?.cmaps?.filterNotNull() ?: return null
            val unicode = tables.firstOrNull { it.platformId == 3 && it.platformEncodingId == 1 }
            val roman = tables.firstOrNull { it.platformId == 1 && it.platformEncodingId == 0 }
            if (unicode == null && roman == null) return null
            val count = read.numberOfGlyphs
            val list = GlyphList.getAdobeGlyphList()
            val romanCodes = MacRomanEncoding.INSTANCE.nameToCodeMap

            /** Adds the glyphs code [code] may lead to; returns whether it is found where every viewer looks first. */
            fun reach(code: Int, into: BitSet, wide: Boolean): Boolean {
                fun add(glyph: Int): Boolean = (glyph in 1 until count).also { if (it) into.set(glyph) }
                if (wide) {
                    // By the code itself, as a viewer reads a font it takes for a symbolic one.
                    for (table in tables) for (high in SYMBOL_ROWS) add(table.getGlyphId(high + code))
                }
                val name = differences[code]?.name ?: base.getName(code)
                if (name == ".notdef") return false
                add(read.nameToGID(name))
                val character = list.toUnicode(name)?.takeIf { it.codePointCount(0, it.length) == 1 }?.codePointAt(0)
                var first = false
                if (character != null) {
                    for (table in tables) {
                        if (table.platformId != 0 && !(table.platformId == 3 && (table.platformEncodingId == 1 || table.platformEncodingId == 10))) continue
                        val found = add(table.getGlyphId(character))
                        if (table === unicode) first = found
                    }
                }
                val byRoman = romanCodes[name]?.let { roman != null && add(roman.getGlyphId(it)) } == true
                return (if (unicode != null) first else byRoman) && name in LATIN_NAMES
            }
            val needed = BitSet()
            for (code in kept.codes()) if (code > 0xFF || !reach(code, needed, wide = true)) return null
            for (code in spaces.codes()) if (code <= 0xFF) reach(code, needed, wide = true)
            val blanked = BitSet()
            for (code in dropped.codes()) if (code <= 0xFF) reach(code, blanked, wide = false)
            blanked.andNot(needed)
            return needed to blanked
        } catch (_: Exception) {
            return null
        } finally {
            try {
                read.close()
            } catch (_: Exception) {
                // Nothing was open but the bytes.
            }
        }
    }

    /** The encoding [name] names, if it is one of the two a TrueType font may name; else null. */
    private fun latinEncoding(name: COSName?): Encoding? = when (name) {
        COSName.WIN_ANSI_ENCODING -> WinAnsiEncoding.INSTANCE
        COSName.MAC_ROMAN_ENCODING -> MacRomanEncoding.INSTANCE
        else -> null
    }

    /** Where a viewer looks a code up in a table of a symbolic font: as it is, and in the rows fonts for Windows keep symbols in. */
    private val SYMBOL_ROWS = intArrayOf(0, 0xF000, 0xF100, 0xF200)

    /** The letters' names every viewer reads alike: those of the Latin sets of the PDF standard. */
    private val LATIN_NAMES: Set<String> by lazy {
        HashSet<String>().apply {
            for (encoding in listOf(WinAnsiEncoding.INSTANCE, MacRomanEncoding.INSTANCE, StandardEncoding.INSTANCE)) addAll(encoding.nameToCodeMap.keys)
            remove(".notdef")
        }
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
     * Makes [font]'s embedded program forget the glyphs of the codes that are dropped and that no
     * code that stays needs (in a new stream). Only where each code leads to its glyph beyond
     * doubt, by the kind of program: TrueType ([pruneTrueType]), CFF ([pruneCompact]) or Type 1
     * ([pruneType1]). Every other font program is left as it is, as is one two fonts share, and
     * one of a descriptor that holds more than one program (viewers differ in which they draw with).
     */
    private fun pruneProgram(doc: PDDocument, font: COSDictionary, kept: BitSet, spaces: BitSet, dropped: Dropped, users: () -> Map<COSBase, Int>, cache: Cache, hollowSpace: Boolean = false) {
        val composite = font.getCOSName(COSName.SUBTYPE) == COSName.TYPE0
        var holder = font
        if (composite) {
            val descendants = items(font.getDictionaryObject(COSName.DESCENDANT_FONTS))
            val descendant = descendants.singleOrNull() as? COSDictionary ?: return
            if (descendant is COSStream || users()[descendant] != 1) return
            holder = descendant
        }
        val descriptor = holder.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary ?: return
        val key = PROGRAM_KEYS.singleOrNull { descriptor.containsKey(it) } ?: return
        val file = descriptor.getDictionaryObject(key) as? COSStream ?: return
        if (users()[descriptor] != 1 || users()[file] != 1) return
        val program = try {
            cache.bytes(file)
        } catch (_: Exception) {
            return
        }
        val kind = holder.getCOSName(COSName.SUBTYPE)
        val changed = when (key) {
            COSName.FONT_FILE2 -> if (composite || kind == COSName.TRUE_TYPE) pruneTrueType(font, holder, descriptor, program, composite, kept, spaces, dropped, cache, hollowSpace) else null
            COSName.FONT_FILE3 -> if (kind == (if (composite) COSName.CID_FONT_TYPE0 else COSName.TYPE1)) pruneCompact(font, file, program, composite, kept, spaces, dropped) else null
            else -> if (kind == COSName.TYPE1) pruneType1(font, file, program, kept, spaces, dropped) else null
        } ?: return
        val stream = cache.stream(doc, changed.program)
        for ((name, value) in changed.entries) stream.setItem(name, value)
        descriptor.setItem(key, stream)
    }

    /** A font program written again, and the entries its stream needs beside it. */
    private class Program(val program: ByteArray, val entries: Map<COSName, COSBase>)

    /**
     * Blanks glyphs in a TrueType program. Only where each code leads to its glyph beyond doubt: a
     * composite font whose codes are its CIDs (Identity-H or -V) with TrueType outlines, a one-byte
     * TrueType font with its own encoding and a single (1, 0) table, as LibreOffice and ReportLab make
     * them, or one that names its letters, as Word makes them (see [namedGlyphs]).
     *
     * With [hollowSpace], where each code leads to its glyph by its number, the glyph of code 32,
     * which no page that stays shows and which stays only for its width (the map gives no
     * space), loses its outline and its characters but keeps its width, unless a code that
     * stays, or a glyph that does, uses it too: the 32nd letter by first use is not left to be drawn.
     */
    private fun pruneTrueType(font: COSDictionary, holder: COSDictionary, descriptor: COSDictionary, program: ByteArray, composite: Boolean, kept: BitSet, spaces: BitSet, dropped: Dropped, cache: Cache, hollowSpace: Boolean = false): Program? {
        val glyphs = if (composite) compositeGlyphs(holder, cache) else simpleGlyphs(font, descriptor, program)
        val needed: BitSet
        val blanked: BitSet
        var hollow = BitSet()
        if (glyphs != null) {
            needed = glyphs.of(kept)
            if (hollowSpace && spaces[32] && !kept[32]) {
                hollow = glyphs.of(BitSet().apply { set(32) }).apply { andNot(needed) }
                needed.or(glyphs.of((spaces.clone() as BitSet).apply { clear(32) }))
            } else {
                needed.or(glyphs.of(spaces))
            }
            // The codes dropped are those up to the font's last code (see Dropped).
            blanked = glyphs.of(dropped.set)
        } else {
            val (stay, go) = (if (composite) null else namedGlyphs(font, descriptor, program, kept, spaces, dropped.set)) ?: return null
            needed = stay
            blanked = go
        }
        // The program's own table of characters says which letter a glyph is where the codes don't
        // go through it (a composite font), or go through it by the letters' names: it forgets them too.
        val result = FontForgetting.blankGlyphs(program, needed.codes().toList(), { blanked[it] }, names = composite || glyphs == null, hollow = { hollow[it] }) ?: return null
        if (result === program) return null
        return Program(result, mapOf<COSName, COSBase>(COSName.LENGTH1 to COSInteger.get(result.size.toLong())))
    }

    /**
     * How the dictionary of a one-byte font that isn't TrueType names its codes' glyphs: by
     * /Differences, then by the encoding /Encoding names ([base]), if it names one. A code neither
     * names is left to the font program's own encoding.
     */
    private class CodeNames(val base: Encoding?, val differences: Map<Int, COSName>) {
        fun of(code: Int): String? = differences[code]?.name ?: base?.getName(code)
    }

    /** [font]'s [CodeNames], or null when its /Encoding isn't as the format has it. */
    private fun codeNames(font: COSDictionary): CodeNames? = when (val encoding = font.getDictionaryObject(COSName.ENCODING)) {
        null -> CodeNames(null, emptyMap())
        is COSName -> Encoding.getInstance(encoding)?.let { CodeNames(it, emptyMap()) }
        is COSStream -> null
        is COSDictionary -> {
            val named = encoding.getDictionaryObject(COSName.BASE_ENCODING)
            val base = if (named == null) null else (named as? COSName)?.let { Encoding.getInstance(it) }
            if (named != null && base == null) null else differencesOf(encoding)?.let { CodeNames(base, it) }
        }
        else -> null
    }

    /**
     * For a one-byte font whose program finds its glyphs by name (Type 1, or CFF keyed by name),
     * what must stay for the codes [kept] and [spaces] and what may go for the codes [dropped],
     * each as [glyphsNamed] and [ownGlyphs] give it; null where that isn't beyond doubt.
     *
     * A viewer finds such a font's glyph by the name the font's dictionary gives the code, and
     * for a code it gives no name by the program's own encoding ([ownGlyphs]). Every viewer starts
     * there and they differ in what they try when that finds nothing, so each code that stays must
     * be found there: otherwise the font is left whole. What must stay is still taken widely: also
     * what the program's own encoding gives a code the dictionary names (some viewers go by it in
     * a font said to be symbolic), and what StandardEncoding names a code the dictionary doesn't
     * (pdf.js goes by it in a font not said to be symbolic). What goes is taken narrowly: what the
     * dropped codes lead to by the first way, and nothing that must stay.
     */
    private fun <T> namedParts(font: COSDictionary, kept: BitSet, spaces: BitSet, dropped: BitSet, glyphsNamed: (String) -> Collection<T>, ownGlyphs: ((Int) -> Collection<T>)?): Pair<Set<T>, Set<T>>? {
        val names = codeNames(font) ?: return null
        fun reach(code: Int, into: MutableSet<T>, wide: Boolean): Boolean {
            val name = names.of(code)
            if (name == null) {
                // Left to the program's own encoding, which must then have been read.
                val own = (ownGlyphs ?: return false)(code)
                into += own
                if (wide) into += glyphsNamed(StandardEncoding.INSTANCE.getName(code))
                return own.isNotEmpty()
            }
            if (name == ".notdef") return false
            val found = glyphsNamed(name)
            into += found
            if (wide && ownGlyphs != null) into += ownGlyphs(code)
            return found.isNotEmpty()
        }
        val needed = HashSet<T>()
        for (code in kept.codes()) if (code > 0xFF || !reach(code, needed, wide = true)) return null
        for (code in spaces.codes()) if (code <= 0xFF) reach(code, needed, wide = true)
        val gone = HashSet<T>()
        for (code in dropped.codes()) if (code <= 0xFF) reach(code, gone, wide = false)
        gone -= needed
        return needed to gone
    }

    /**
     * Blanks glyphs in a CFF program (/FontFile3: bare, or in an OpenType font file), as Adobe's
     * apps, LaTeX and most apps that embed OpenType fonts write them. In a composite font whose
     * codes are its CIDs, a glyph is found by its CID, or by the CID as its number where the
     * program isn't keyed by CID or a viewer may read it so ([CffForgetting.Info.glyphsWithCid]):
     * what any of those ways gives a code that stays is kept, and a code that stays must be found.
     * In a one-byte font a glyph is found by its name (see [namedParts]).
     */
    private fun pruneCompact(font: COSDictionary, file: COSStream, program: ByteArray, composite: Boolean, kept: BitSet, spaces: BitSet, dropped: Dropped): Program? {
        val form = file.getCOSName(COSName.SUBTYPE)
        if (form != OPEN_TYPE && form != (if (composite) CID_COMPACT else COMPACT)) return null
        val info = CffForgetting.read(program) ?: return null
        // A program that isn't what the PDF says it is: viewers differ in which they believe.
        if (info.openType != (form == OPEN_TYPE)) return null
        val needed = BitSet()
        val blanked = BitSet()
        if (composite) {
            for (cid in kept.codes()) info.glyphsWithCid(cid).ifEmpty { return null }.forEach(needed::set)
            for (cid in spaces.codes()) info.glyphsWithCid(cid).forEach(needed::set)
            for (cid in dropped.set.codes()) info.glyphsWithCid(cid).forEach(blanked::set)
            blanked.andNot(needed)
        } else {
            if (info.cidKeyed) return null
            val own = info.codes?.let { codes -> { code: Int -> listOfNotNull(codes.getOrNull(code)?.takeIf { it > 0 }) } }
            val (stay, go) = namedParts(font, kept, spaces, dropped.set, info::glyphsNamed, own) ?: return null
            stay.forEach(needed::set)
            go.forEach(blanked::set)
        }
        // Glyph 0 is what a viewer draws for a code without a glyph.
        blanked.clear(0)
        if (blanked.isEmpty) return null
        val result = CffForgetting.blankGlyphs(program, needed.codes().toList()) { blanked[it] } ?: return null
        if (result.program === program) return null
        return Program(result.program, mapOf<COSName, COSBase>(COSName.SUBTYPE to form!!))
    }

    /**
     * Takes glyphs out of a Type 1 program (/FontFile), as LaTeX and older apps write them: a
     * glyph is found by its name (see [namedParts]), and one taken out leaves the program whole,
     * name and outline.
     */
    private fun pruneType1(font: COSDictionary, file: COSStream, program: ByteArray, kept: BitSet, spaces: BitSet, dropped: Dropped): Program? {
        val clear = integer(file.getDictionaryObject(COSName.LENGTH1)) ?: return null
        val encrypted = integer(file.getDictionaryObject(COSName.LENGTH2)) ?: return null
        val info = Type1Forgetting.read(program, clear, encrypted) ?: return null
        val has = info.names.toHashSet()
        val own = info.codes?.let { codes -> { code: Int -> listOfNotNull(codes.getOrNull(code)?.takeIf { it in has && it != ".notdef" }) } }
        val (needed, gone) = namedParts(font, kept, spaces, dropped.set, { name -> if (name in has) listOf(name) else emptyList() }, own) ?: return null
        if (gone.isEmpty()) return null
        val cut = Type1Forgetting.dropGlyphs(program, clear, encrypted, needed) { it in gone && it != ".notdef" } ?: return null
        if (cut.program === program) return null
        return Program(
            cut.program,
            mapOf<COSName, COSBase>(COSName.LENGTH1 to COSInteger.get(cut.length1.toLong()), COSName.LENGTH2 to COSInteger.get(cut.length2.toLong()), LENGTH3 to COSInteger.get(cut.length3.toLong())),
        )
    }

    private val PROGRAM_KEYS = listOf(COSName.FONT_FILE, COSName.FONT_FILE2, COSName.FONT_FILE3)
    private val LENGTH3 = COSName.getPDFName("Length3")
    private val OPEN_TYPE = COSName.getPDFName("OpenType")
    private val COMPACT = COSName.getPDFName("Type1C")
    private val CID_COMPACT = COSName.getPDFName("CIDFontType0C")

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
        // A glyph no code names any more goes with its name, which says which glyph it was (Chrome
        // names each after its number in the font it came from: g3A). One a code that isn't
        // dropped still names, or might through the encoding the list of names starts from, keeps
        // its name and draws nothing.
        val based = (font.getDictionaryObject(COSName.ENCODING) as? COSDictionary)?.containsKey(COSName.BASE_ENCODING) == true
        val named = names.filter { (code, _) -> !dropped(code) }.values.toSet()
        val fresh = COSDictionary()
        for ((key, value) in procs.entrySet()) {
            if (key !in gone) fresh.setItem(key, value) else if (based || key in named) fresh.setItem(key, empty)
        }
        font.setItem(COSName.CHAR_PROCS, fresh)
        // And the pictures only those glyphs drew go from the font's own list, with their names.
        XObjectCleanup.glyphResources(font)?.let { font.setItem(COSName.RESOURCES, it) }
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
    internal fun bytesOf(stream: COSStream): ByteArray = stream.createInputStream().use { input ->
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
