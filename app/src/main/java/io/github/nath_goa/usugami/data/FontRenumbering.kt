package io.github.nath_goa.usugami.data

import com.tom_roush.fontbox.ttf.TrueTypeFont
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.font.PDCIDFontType2
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDFontFactory
import com.tom_roush.pdfbox.pdmodel.font.PDTrueTypeFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import io.github.nath_goa.usugami.core.ContentTokens
import io.github.nath_goa.usugami.core.FontForgetting
import io.github.nath_goa.usugami.core.FontReordering
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.BitSet
import java.util.Collections
import java.util.IdentityHashMap
import java.util.TreeMap
import java.util.zip.Inflater

/**
 * Fonts that number their letters by first use, numbered again. LibreOffice and cairo give a font's
 * letters their codes 1, 2, 3 in the order the document first shows them, and put the glyphs in the
 * program in that order too (cairo keeps a letter's own code, and orders its glyphs and the entries
 * of its /ToUnicode map so). A page that stays keeps its codes when a redacted page goes, and a page
 * that shows J as code 6, o as 7, h as 8 and n as 9 says that the redacted page began with five
 * letters and then "John". So the font such a page shares with a redacted one is written again
 * after FontCleanup has made it forget what only the redacted pages showed: its codes, its glyphs
 * and everything in the file ordered by them, in an order that depends only on what is left (see
 * FontReordering), and the strings the pages that stay show with it to match. They then look and
 * copy out as before, with other bytes.
 *
 * Three kinds of font are known, by their shape, and each only where it is understood beyond doubt:
 * - [Kind.SIMPLE], LibreOffice's TrueType fonts: one byte a code, no /Encoding, a program that
 *   finds each code's glyph in its one (1, 0) table. Codes, widths, /ToUnicode, glyphs and strings
 *   are written again.
 * - [Kind.COMPOSITE], cairo's Type0 fonts: two bytes a code, each code its glyph's number
 *   (Identity-H, no /CIDToGIDMap). Codes, /W, /ToUnicode, glyphs and strings.
 * - [Kind.NAMED], cairo's fonts that name their letters (WinAnsi): the codes are the letters' own
 *   and stay, as do the pages; the glyphs, the program's tables and /ToUnicode are written again.
 * Type 1, CFF and Type 3 fonts, and any other shape, stay as they are, and are counted as telling.
 *
 * All or nothing, font by font: everything is made in memory and checked (PDFBox reads each new
 * font as it read the old one, code by code; each new content stream reads as the old one but for
 * the strings written again) before one step puts it all in place. Whatever isn't understood
 * beyond doubt leaves the font as it is: a string that isn't sure to be read as these bytes by every
 * viewer, a form that may be drawn with another font of the same name, word spacing (it widens code
 * 32, whichever letter that becomes), something that could show the font's codes and wasn't read,
 * a font a form field may be drawn with.
 */
internal object FontRenumbering {
    /** What a run of content is: a page's, a form's or an annotation's look, or anything else (a pattern, a soft mask, a Type 3 glyph). */
    const val PAGE = 0
    const val FORM = 1
    const val OTHER = 2

    /**
     * What a run of content is read from: [key] (the page, or the stream), its [parts] (a page's
     * content streams), its [kind], the [resources] and [font] it is read with, and whether it is a
     * form without resources of its own that takes those of something other than its page
     * ([inherits]: the PDF standard says the page's, viewers differ).
     */
    class Origin(val key: COSBase, val parts: List<COSStream>, val kind: Int, val resources: COSDictionary, val font: Any?, val inherits: Boolean)

    /** [origin]'s parts decoded, in a row, a line feed after each: part i from [starts] to [ends]. */
    class Source(val origin: Origin, val bytes: ByteArray, val starts: IntArray, val ends: IntArray) {
        /** The part that holds all of [string], or -1. */
        fun partOf(string: ContentTokens.Str): Int {
            val at = partStarting(string.from)
            return if (at >= 0 && string.to <= ends[at]) at else -1
        }

        /** The part a string starting at [from] starts in, or -1. */
        fun partStarting(from: Int): Int {
            var low = 0
            var high = starts.size - 1
            while (low <= high) {
                val middle = (low + high) ushr 1
                when {
                    from < starts[middle] -> high = middle - 1
                    from >= ends[middle] -> low = middle + 1
                    else -> return middle
                }
            }
            return -1
        }
    }

    /** What may make a font's codes unsafe to write again in a run of content. */
    enum class Met { IMAGE, SPACING, UNMATCHED_Q }

    /** Told by FontCleanup's reading of each run of content and what is shown in it. */
    interface Watch {
        fun began(source: Source)

        /** [string] is shown with [font] (the one set: a font's dictionary, null for none) in the run begun last. */
        fun shown(font: Any?, string: ContentTokens.Str)

        /** [what] is met in the run begun last: an inline image, word spacing other than 0, or a Q with nothing saved. */
        fun met(what: Met)
        fun ran(source: Source)

        /** The page being read couldn't be read to its end: what was begun on it is forgotten. */
        fun abandoned()
    }

    /** The kinds of font that can be numbered again (see the object's description). */
    private enum class Kind { SIMPLE, COMPOSITE, NAMED }

    /**
     * A font the pages that go and those that stay share: the codes those that stay show ([kept]),
     * the codes that give a space, whether a page that goes showed one of its codes first and
     * whether it tells the order (FontCleanup.tells); whether its box says something of the pages
     * that go ([leaks], see [Boxes]); and how many of its codes, from 1 on, the pages that stay
     * showed first, one after the other, before any page that goes could show it ([settled]).
     */
    class Wanted(val font: COSDictionary, val kept: BitSet, val spaces: FontCleanup.Spaces, val first: Boolean, val tells: Boolean, val leaks: Boolean = false, val settled: Int = 0)

    /**
     * Whether the boxes of fonts say something of the letters only the pages that go showed. A
     * font's /FontBBox, which numbering again leaves as it is (and head's box where it is the same),
     * is, with some writers, the box of every letter the document set in the font, the redacted
     * pages' too; cairo splits one font into several subsets that share it, none of which has the
     * glyphs for all four of its edges. So the TrueType fonts of one /FontBBox value are taken
     * together: noted when made, for each of the [fonts], which edges of the box the glyphs of the
     * programs reach; [leaking] then says which of them reached an edge before they forgot what
     * only the pages that go showed and no longer do (only a letter that went explains that edge),
     * or can't be read, or share their box with one that can't.
     */
    class Boxes(fonts: Collection<COSDictionary>) {
        private class Noted(val key: String, val box: DoubleArray, val before: BooleanArray?)

        private val noted = IdentityHashMap<COSDictionary, Noted>()

        init {
            for (font in fonts) {
                val box = boxOf(font) ?: continue
                noted[font] = Noted(box.joinToString(" "), box, reach(font, box))
            }
        }

        /** The fonts that say too much, now that the fonts have forgotten. */
        fun leaking(): Set<COSDictionary> {
            val out = identitySet<COSDictionary>()
            for (group in noted.entries.groupBy { it.value.key }.values) {
                val after = group.map { reach(it.key, it.value.box) }
                val unread = group.any { it.value.before == null } || after.any { it == null }
                if (unread || (0 until 4).any { edge -> group.any { it.value.before!![edge] } && after.none { it!![edge] } }) group.forEach { out += it.key }
            }
            return out
        }

        /** Which edges of [box] the glyphs of [font]'s program reach; null where it can't be read. */
        private fun reach(font: COSDictionary, box: DoubleArray): BooleanArray? = try {
            val file = descriptorOf(holderOf(font) ?: return null)?.getDictionaryObject(COSName.FONT_FILE2) as? COSStream ?: return null
            FontReordering.read(FontCleanup.bytesOf(file))?.let { FontReordering.touched(it.box(), it.unitsPerEm, box) }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: StackOverflowError) {
            null
        }

        private fun boxOf(font: COSDictionary): DoubleArray? {
            val holder = holderOf(font) ?: return null
            val numbers = numbers(descriptorOf(holder)?.getDictionaryObject(COSName.FONT_BBOX)) ?: return null
            return numbers.takeIf { it.size == 4 }?.map { it.floatValue().toDouble() }?.toDoubleArray()
        }
    }

    /** The dictionary that holds [font]'s descriptor: its descendant for a composite font; null for a font not of a known kind. */
    private fun holderOf(font: COSDictionary): COSDictionary? = when (kindOf(font)) {
        null -> null
        Kind.COMPOSITE -> descendantOf(font)
        else -> font
    }

    /** Whether the strings shown with [font] are to be noted while the pages that stay are read: a font whose codes may be written again. */
    fun watched(font: COSDictionary): Boolean = kindOf(font).let { it == Kind.SIMPLE || it == Kind.COMPOSITE }

    /** Whether [font] is a TrueType font that names its letters by a Latin encoding, as cairo writes one (see the object's description). */
    fun named(font: COSDictionary): Boolean = kindOf(font) == Kind.NAMED

    /**
     * Whether [font] is found to number its letters by first use: a LibreOffice font, one with no
     * encoding of its own, where a page that goes was the first to show a code ([first]); any other
     * where it was found to tell the order ([tells], see FontCleanup.tells).
     */
    fun byFirstUse(font: COSDictionary, first: Boolean, tells: Boolean): Boolean = if (kindOf(font) == Kind.SIMPLE) first else tells

    /** [font]'s kind by the shape of its dictionaries, or null. */
    private fun kindOf(font: COSDictionary): Kind? {
        if (font is COSStream) return null
        when (font.getCOSName(COSName.SUBTYPE)) {
            COSName.TRUE_TYPE -> {
                val descriptor = descriptorOf(font) ?: return null
                val flags = integer(descriptor.getDictionaryObject(COSName.FLAGS)) ?: return null
                return if (!font.containsKey(COSName.ENCODING)) {
                    // Symbolic and not said to be anything else; the codes from 0.
                    if (flags and 4 == 0 || flags and 32 != 0 || integer(font.getDictionaryObject(COSName.FIRST_CHAR)) != 0) null else Kind.SIMPLE
                } else {
                    if (flags and 4 != 0 || flags and 32 == 0) null else Kind.NAMED
                }
            }
            COSName.TYPE0 -> {
                if (font.getDictionaryObject(COSName.ENCODING) != COSName.IDENTITY_H) return null
                val descendant = descendantOf(font) ?: return null
                if (descendant.getCOSName(COSName.SUBTYPE) != COSName.CID_FONT_TYPE2) return null
                val ordering = (descendant.getDictionaryObject(COSName.CIDSYSTEMINFO) as? COSDictionary)?.getDictionaryObject(COSName.ORDERING) as? COSString
                if (ordering?.string != "Identity") return null
                val map = descendant.getDictionaryObject(COSName.CID_TO_GID_MAP)
                if (map != null && map != COSName.IDENTITY) return null
                if (descendant.containsKey(COSName.W2) || descendant.containsKey(DW2)) return null
                descriptorOf(descendant) ?: return null
                return Kind.COMPOSITE
            }
            else -> return null
        }
    }

    private fun descendantOf(font: COSDictionary): COSDictionary? =
        ((font.getDictionaryObject(COSName.DESCENDANT_FONTS) as? COSArray)?.takeIf { it.size() == 1 }?.getObject(0) as? COSDictionary)?.takeIf { it !is COSStream }

    /** [holder]'s descriptor, when it has one with a TrueType program and no other. */
    private fun descriptorOf(holder: COSDictionary): COSDictionary? {
        val descriptor = (holder.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary)?.takeIf { it !is COSStream } ?: return null
        if (PROGRAM_KEYS.count { descriptor.containsKey(it) } != 1 || descriptor.getDictionaryObject(COSName.FONT_FILE2) !is COSStream) return null
        return descriptor
    }

    // ---- Noting the strings, while the pages that stay are read ----

    /** For each part of a run, a SHA-256 of where the strings shown with a watched font are written in it, and with which font. */
    private class PartDigests(parts: Int) {
        private val digests = arrayOfNulls<MessageDigest>(parts)
        private val results = arrayOfNulls<ByteArray>(parts)

        fun add(part: Int, from: Int, to: Int, font: Int) {
            val digest = digests[part] ?: MessageDigest.getInstance("SHA-256").also { digests[part] = it }
            for (value in intArrayOf(from, to, font)) digest.update(byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte()))
        }

        /** The digest of part [part], once all is added; the same each time asked. */
        fun result(part: Int): ByteArray = results[part] ?: (digests[part]?.digest() ?: EMPTY).also { results[part] = it }

        companion object {
            val EMPTY: ByteArray = MessageDigest.getInstance("SHA-256").digest()
        }
    }

    /**
     * Notes, while the pages that stay are read, where the strings shown with the [watched] fonts
     * are and whether each can be written again beyond doubt; a font it can't be for [failed].
     * A string must be one every viewer reads as these bytes (ContentTokens.Str.sure), whole in one
     * content stream that is plainly compressed or not at all, a whole number of codes, on a page or
     * in a form or look whose resources are clear, in a run without an inline image. Each content
     * stream, run once for each font and resources it is drawn with, must give the same digest of
     * where those strings are and with which font each time (an empty run too): otherwise a form is
     * drawn with fonts named the same, and can't be written for one. Word spacing other than 0, or a
     * Q with nothing saved, anywhere, stops it all ([stopped]).
     */
    class Checking(val watched: Set<COSDictionary>) : Watch {
        val failed: MutableSet<COSDictionary> = identitySet()
        var stopped = false

        /** Every content stream run: the digest of its first run, the watched fonts shown in it and in that whole run, and what it was read as. */
        class Note(val digest: ByteArray, val fonts: Set<COSDictionary>, val runFonts: Set<COSDictionary>, val origin: Origin)

        val notes = IdentityHashMap<COSStream, Note>()
        private val ids = IdentityHashMap<COSDictionary, Int>()

        private class Run(val source: Source) {
            val digests = PartDigests(source.origin.parts.size)
            val fonts: MutableSet<COSDictionary> = identitySet()
            val partFonts = Array(source.origin.parts.size) { identitySet<COSDictionary>() }
            var image = false
        }

        private val runs = ArrayList<Run>()

        /** A number for [font], the same for the whole reading. */
        fun idOf(font: COSDictionary): Int = ids.getOrPut(font) { ids.size }

        override fun began(source: Source) {
            runs += Run(source)
        }

        override fun shown(font: Any?, string: ContentTokens.Str) {
            if (font !is COSDictionary || font !in watched) return
            val run = runs.lastOrNull() ?: return
            val source = run.source
            run.fonts += font
            val part = source.partOf(string)
            val size = FontCleanup.codeBytes(font)
            if (part < 0 || !string.sure || size == 0 || string.bytes.size % size != 0 || source.origin.kind == OTHER || source.origin.inherits || !plain(source.origin.parts[part])) {
                failed += font
            }
            val at = if (part >= 0) part else source.partStarting(string.from)
            if (at < 0) return
            run.digests.add(at, string.from - source.starts[at], string.to - source.starts[at], idOf(font))
            run.partFonts[at] += font
        }

        override fun met(what: Met) {
            if (what == Met.IMAGE) runs.lastOrNull()?.image = true else stopped = true
        }

        override fun ran(source: Source) {
            val run = runs.removeAt(runs.lastIndex)
            if (run.image) failed += run.fonts
            for ((i, part) in source.origin.parts.withIndex()) {
                val digest = run.digests.result(i)
                val was = notes[part]
                if (was == null) {
                    notes[part] = Note(digest, run.partFonts[i], run.fonts, source.origin)
                } else if (!was.digest.contentEquals(digest)) {
                    failed += run.fonts
                    failed += was.runFonts
                }
            }
        }

        override fun abandoned() = runs.clear()

        /**
         * [pages] were not read, or not to their end: whatever they reach of the content streams
         * that hold a watched font's strings may draw those with other fonts named the same, or
         * where it is read differently. Those fonts fail.
         */
        fun unread(pages: Collection<COSDictionary>) {
            val held: MutableSet<COSBase> = identitySet()
            for ((stream, note) in notes) if (note.fonts.isNotEmpty()) held += stream
            if (held.isEmpty()) return
            val seen: MutableSet<COSBase> = identitySet()
            for (page in pages) {
                // A walk notes a page a link leads to as seen without going into it: this page's own
                // walk must still go into it, or what it shows is never looked at.
                seen.remove(page)
                for (start in listOf(page, FontCleanup.resourcesOf(page))) {
                    FontCleanup.walk(start, seen = seen) { item ->
                        if (item is COSStream && item in held) failed += notes.getValue(item).fonts
                        false
                    }
                }
            }
        }
    }

    /** Whether [stream] is decoded as every viewer decodes it: no filter, or one /FlateDecode without parameters, and in the file. */
    private fun plain(stream: COSStream): Boolean {
        if (stream.containsKey(COSName.F) || stream.containsKey(COSName.DECODE_PARMS) || stream.containsKey(COSName.DP)) return false
        return when (val filter = stream.getDictionaryObject(COSName.FILTER)) {
            null -> true
            COSName.FLATE_DECODE -> true
            is COSArray -> filter.size() == 1 && filter.getObject(0) == COSName.FLATE_DECODE
            else -> false
        }
    }

    // ---- Numbering again ----

    /**
     * Numbers again the fonts of [wanted] that tell the order (LibreOffice's: those a page that
     * goes showed a code of first), where that is understood beyond doubt, and gives those done.
     * [checking] is what was noted while the pages that stay were read; [whole], the fonts a form
     * field may be drawn with; [starts] and [came], what either reading started a run with and
     * came to (see FontCleanup's Reading); [again] reads a page or form again, alone. Nothing is
     * changed unless all of it holds; [check] is called between fonts and content streams, never
     * while anything is being put in place.
     */
    fun renumber(
        doc: PDDocument,
        wanted: List<Wanted>,
        checking: Checking,
        whole: Set<COSBase>,
        starts: Set<COSDictionary>,
        came: Set<COSDictionary>,
        again: (Origin, Watch) -> Boolean,
        check: () -> Unit,
    ): Set<COSDictionary> {
        val candidates = IdentityHashMap<COSDictionary, Pair<Wanted, Kind>>()
        for (item in wanted) {
            val kind = kindOf(item.font) ?: continue
            // LibreOffice's fonts whenever a page that goes showed a code first. The others where they
            // are found to tell (FontCleanup.tells, or for a named one FontCleanup.mayTellUnseen):
            // Chrome and Word write fonts of those shapes with the font's own order.
            if (!(if (kind == Kind.SIMPLE) item.first else item.tells) || item.font in whole) continue
            if (kind != Kind.NAMED && (checking.stopped || item.font in checking.failed)) continue
            // A font whose box says what only a page that goes showed: only for fonts first reached (no space in the map).
            if (item.leaks && kind == Kind.COMPOSITE && item.spaces.unmapped) continue
            candidates[item.font] = item to kind
        }
        if (candidates.isEmpty()) return emptySet()
        check()
        val survey = survey(doc, candidates.keys, checking, starts, came) ?: return emptySet()
        val plans = ArrayList<Plan>()
        for ((font, value) in candidates) {
            if (font in survey.failed) continue
            check()
            val (item, kind) = value
            val plan = try {
                prepare(doc, item, kind, survey.users)?.takeIf { verified(it, item, check) }
                    // Where the map gives no space, code 32 is the one whose width PDFBox sizes it by: a font
                    // whose first 32 letters the pages that stay explain keeps the letter at code 32.
                    ?: if (kind != Kind.NAMED && item.spaces.unmapped && item.settled >= PINNED) prepare(doc, item, kind, survey.users, pinned = PINNED)?.takeIf { verified(it, item, check) } else null
            } catch (e: FontCleanup.Stopped) {
                throw e
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            } catch (_: StackOverflowError) {
                null
            }
            plan?.let(plans::add)
        }
        val coded = plans.filter { it.kind != Kind.NAMED }
        var streams = emptyMap<COSStream, COSStream>()
        if (coded.isNotEmpty()) {
            val made = try {
                rewritten(doc, coded, checking, survey, again, check)
            } catch (e: FontCleanup.Stopped) {
                throw e
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            } catch (_: StackOverflowError) {
                null
            }
            // The pages' strings can't all be written again: no font of theirs is.
            if (made == null) plans.removeAll(coded.toSet()) else streams = made
        }
        if (plans.isEmpty()) return emptySet()
        return commit(plans, streams, survey.holders)
    }

    /** A place in the file that holds a content stream: an entry of a dictionary, or an item of an array. */
    private class Holder(val container: COSBase, val key: COSName?, val index: Int)

    /** What one walk over the document found: fonts that can't be done, how many fonts use each part of a font, and where each noted content stream is held. */
    private class Survey(val failed: Set<COSDictionary>, val users: Map<COSBase, Int>, val holders: IdentityHashMap<COSStream, MutableList<Holder>>)

    /**
     * One walk over everything the document's catalog leads to, the pages too. A font fails that a
     * form's list of fonts (/DR) holds and a field may be written in ([FieldFonts]: the viewer draws
     * a field's text with it), that a graphics state sets (/Font: PDFium reads it otherwise), or
     * that a list of resources names which no reading started a run with, or which lists a form, a
     * pattern, a soft mask or a Type 3 font no reading came to; so does one a stream's own
     * resources name, the stream not read. Each of those could show the font's codes, and wasn't
     * read. A list of resources that only a /DR leads to is no resources of any run of content, so
     * the last rule isn't asked of it. Null when pages may be drawn from outside the page tree
     * (/Names /Pages or /Templates): nothing is done then.
     */
    private fun survey(doc: PDDocument, fonts: Set<COSDictionary>, checking: Checking, starts: Set<COSDictionary>, came: Set<COSDictionary>): Survey? {
        val catalog = doc.documentCatalog.cosObject
        val names = catalog.getDictionaryObject(COSName.NAMES) as? COSDictionary
        if (names != null && (names.containsKey(COSName.PAGES) || names.containsKey(TEMPLATES))) return null
        val noted: MutableSet<COSBase> = identitySet()
        for ((stream, note) in checking.notes) if (note.fonts.any { it in fonts }) noted += stream
        val failed: MutableSet<COSDictionary> = identitySet()
        val users = IdentityHashMap<COSBase, Int>()
        val holders = IdentityHashMap<COSStream, MutableList<Holder>>()
        fun use(item: COSBase?) {
            if (item != null) users[item] = (users[item] ?: 0) + 1
        }
        fun planned(list: COSDictionary): List<COSDictionary> = list.values.mapNotNull { (it.resolved() as? COSDictionary)?.takeIf { font -> font in fonts } }
        val fields = FieldFonts()
        // The dictionaries an edge other than a /DR entry led to (an item of an array counts as one).
        val reached: MutableSet<COSBase> = identitySet()
        // Each dictionary with a list of fonts that holds planned fonts, and those; the planned fonts a /DR lists.
        val resourceLists = ArrayList<Pair<COSDictionary, List<COSDictionary>>>()
        val formFonts: MutableSet<COSDictionary> = identitySet()
        // Each planned font and the names any list of fonts holds it under.
        val namesOf = IdentityHashMap<COSDictionary, MutableSet<COSName>>()
        val seen: MutableSet<COSBase> = identitySet()
        val pending = ArrayDeque<COSBase>()
        pending += catalog
        while (pending.isNotEmpty()) {
            val item = pending.removeLast()
            if (!seen.add(item)) continue
            when (item) {
                is COSDictionary -> {
                    for ((key, value) in item.entrySet()) {
                        val v = value.resolved()
                        if (v is COSStream && v in noted) holders.getOrPut(v) { ArrayList() } += Holder(item, key, -1)
                        if (v is COSDictionary || v is COSArray) {
                            if (key != COSName.DR) reached += v
                            pending += v
                        }
                    }
                    if (item !is COSStream) {
                        items(item.getDictionaryObject(COSName.DESCENDANT_FONTS)).forEach(::use)
                        (item.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary)?.let(::use)
                        for (key in PROGRAM_KEYS) use(item.getDictionaryObject(key))
                    }
                    fields.note(item)
                    ((item.getDictionaryObject(COSName.DR) as? COSDictionary)?.getDictionaryObject(COSName.FONT) as? COSDictionary)?.let { formFonts += planned(it) }
                    when (val list = item.getDictionaryObject(COSName.FONT)) {
                        is COSArray -> (list.takeIf { it.size() > 0 }?.getObject(0) as? COSDictionary)?.let { if (it in fonts) failed += it }
                        is COSDictionary -> {
                            for ((name, value) in list.entrySet()) (value.resolved() as? COSDictionary)?.takeIf { it in fonts }?.let { namesOf.getOrPut(it) { HashSet() } += name }
                            val listed = planned(list)
                            if (listed.isNotEmpty()) resourceLists += item to listed
                        }
                    }
                    // A stream or a Type 3 font with resources of its own that name one: it must have been read.
                    if (item is COSStream || item.getCOSName(COSName.SUBTYPE) == COSName.TYPE3) {
                        val own = item.getDictionaryObject(COSName.RESOURCES) as? COSDictionary
                        val list = own?.getDictionaryObject(COSName.FONT) as? COSDictionary
                        if (list != null && item !in came) failed += planned(list)
                    }
                }
                is COSArray -> for (i in 0 until item.size()) {
                    val v = item.get(i).resolved()
                    if (v is COSStream && v in noted) holders.getOrPut(v) { ArrayList() } += Holder(item, null, i)
                    if (v is COSDictionary || v is COSArray) {
                        reached += v
                        pending += v
                    }
                }
            }
        }
        // Resources only a /DR leads to are no run's: a list of fonts there is judged by the fonts below.
        for ((holder, listed) in resourceLists) if (holder in reached && !(holder in starts && everyDrawingRead(holder, came))) failed += listed
        for (font in formFonts) if (fields.anyWay || namesOf[font].orEmpty().any { it in fields.names }) failed += font
        return Survey(failed, users, holders)
    }

    /**
     * What the document says of the fonts a field (or a comment that says how its text is set) may
     * be written in, noted dictionary by dictionary: the names its /DA strings set with Tf (and
     * Helv and ZaDb, which PDFBox and Acrobat take where a field has no /DA), and whether a font
     * may be chosen another way ([anyWay]): a /DA that is no plain text, can't be read or sets no
     * font, rich text (/DS, /RV, /RC, the flag in /Ff), XFA, or a script (/JS). A font a /DR lists
     * under one of the [names], under whatever list, may be written in; with [anyWay], every font
     * a /DR lists may.
     */
    private class FieldFonts {
        val names: MutableSet<COSName> = hashSetOf(COSName.getPDFName("Helv"), COSName.getPDFName("ZaDb"))
        var anyWay = false
        private val known = HashMap<String, Set<COSName>?>()

        fun note(item: COSDictionary) {
            if (anyWay) return
            if (RICH_KEYS.any { item.containsKey(it) } || (((item.getDictionaryObject(COSName.FF) as? COSInteger)?.longValue() ?: 0L) and RICH_TEXT) != 0L) {
                anyWay = true
                return
            }
            if (!item.containsKey(COSName.DA)) return
            val style = item.getDictionaryObject(COSName.DA) ?: return
            val bytes = (style as? COSString)?.bytes
            if (bytes == null || bytes.any { it <= 0 } || bytes.take(2) in BYTE_ORDER_MARKS || bytes.take(3) == UTF_8_MARK) {
                anyWay = true
                return
            }
            val named = known.getOrPut(String(bytes, Charsets.ISO_8859_1)) { FontCleanup.fontsNamed(listOf(style))?.takeIf { it.isNotEmpty() } }
            if (named == null) anyWay = true else names += named
        }
    }

    /** Whether every form, pattern, soft mask and Type 3 font [resources] lists was come to by a reading. */
    private fun everyDrawingRead(resources: COSDictionary, came: Set<COSDictionary>): Boolean {
        fun values(kind: COSName) = ((resources.getDictionaryObject(kind) as? COSDictionary)?.values ?: emptyList()).map { it.resolved() }
        for (xobject in values(COSName.XOBJECT)) if (xobject is COSStream && xobject.getCOSName(COSName.SUBTYPE) == COSName.FORM && xobject !in came) return false
        for (pattern in values(COSName.PATTERN)) if (pattern is COSStream && pattern !in came) return false
        for (font in values(COSName.FONT)) if (font is COSDictionary && font.getCOSName(COSName.SUBTYPE) == COSName.TYPE3 && font !in came) return false
        for (state in values(COSName.EXT_G_STATE)) {
            val group = ((state as? COSDictionary)?.getDictionaryObject(COSName.SMASK) as? COSDictionary)?.getDictionaryObject(COSName.G) as? COSStream
            if (group != null && group !in came) return false
        }
        return true
    }

    /**
     * What a font becomes: each old code's new one ([codes]: null where codes stay, -1 for a code
     * that goes), [size] bytes a code, and the [entries] to set in the font, its descendant and its
     * descriptor (a null value takes the entry out).
     */
    private class Plan(
        val font: COSDictionary,
        val kind: Kind,
        val descendant: COSDictionary?,
        val descriptor: COSDictionary,
        val codes: IntArray?,
        val size: Int,
        val entries: List<Triple<COSDictionary, COSName, COSBase?>>,
    )

    /** The codes that stay in [item]'s font: those the pages that stay show and those that give a space ([map]: but code 32 where it is one only for its width). */
    private fun liveCodes(item: Wanted, map: Boolean): BitSet = (item.kept.clone() as BitSet).apply {
        or(item.spaces.codes)
        if (map && item.spaces.unmapped && !item.kept[32]) clear(32)
    }

    /** [item]'s font written again in memory, as [kind] has it; null where it isn't understood beyond doubt. */
    private fun prepare(doc: PDDocument, item: Wanted, kind: Kind, users: Map<COSBase, Int>, pinned: Int = -1): Plan? {
        val font = item.font
        // A pinned code must be one the pages that stay show.
        if (pinned >= 0 && !item.kept[pinned]) return null
        val descendant = if (kind == Kind.COMPOSITE) descendantOf(font) ?: return null else null
        val holder = descendant ?: font
        val descriptor = descriptorOf(holder) ?: return null
        val file = descriptor.getDictionaryObject(COSName.FONT_FILE2) as COSStream
        if (users[descriptor] != 1 || users[file] != 1 || (descendant != null && users[descendant] != 1)) return null
        if (file.containsKey(COSName.F) || descriptor.getDictionaryObject(COSName.FONT_BBOX) !is COSArray) return null
        val program = FontCleanup.bytesOf(file)
        val glyphs = FontReordering.read(program) ?: return null
        val size = if (kind == Kind.COMPOSITE) 2 else 1
        val map = font.getDictionaryObject(COSName.TO_UNICODE)
        if (map != null && (map !is COSStream || map.containsKey(USE_CMAP))) return null
        val text = (map as? COSStream)?.let { String(FontCleanup.bytesOf(it), Charsets.ISO_8859_1) }
        val letters = text?.let { FontForgetting.letters(it, 2 * size) ?: return null }
        val live = liveCodes(item, map = kind != Kind.NAMED)
        val entries = ArrayList<Triple<COSDictionary, COSName, COSBase?>>()
        var codes: IntArray? = null
        val reordering: FontReordering.Plan
        // The letters of the new map: new code → its letters, as hex digits.
        val newLetters = TreeMap<Int, String>()
        when (kind) {
            Kind.SIMPLE -> {
                if (letters == null) return null
                val glyphOf = FontForgetting.symbolicGlyphs(program) ?: return null
                if (glyphOf[0] != 0) return null
                val last = integer(font.getDictionaryObject(COSName.LAST_CHAR)) ?: return null
                val widths = numbers(font.getDictionaryObject(COSName.WIDTHS)) ?: return null
                if (widths.size != last + 1 || live.length() > last + 1) return null
                // A code the map gives no letter would copy out by its own number (PDFBox and others), which changes.
                for (code in live.codes()) if (code != 0 && letters[code] == null) return null
                reordering = FontReordering.plan(glyphs, live.codes().toList(), 256, identity = false, glyphOf = { glyphOf[it] }, pinned = pinned) { code ->
                    arrayOf(letters.getValue(code).toByteArray(Charsets.ISO_8859_1), written(widths[code]))
                } ?: return null
                val newCodes = reordering.codes
                codes = newCodes
                val count = (reordering.byCode?.size ?: return null)
                val newWidths = arrayOfNulls<COSBase>(count)
                newWidths[0] = widths[0]
                for (code in live.codes()) {
                    val to = newCodes[code]
                    if (to > 0) newWidths[to] = widths[code]
                    letters[code]?.let { newLetters[to] = it }
                }
                entries += Triple(font, COSName.LAST_CHAR, COSInteger.get((count - 1).toLong()))
                entries += Triple(font, COSName.WIDTHS, COSArray().apply { newWidths.forEach { add(it ?: return null) } })
            }
            Kind.COMPOSITE -> {
                if (letters == null) return null
                val listed = cidWidths(descendant!!.getDictionaryObject(COSName.W)) ?: return null
                val missing = descendant.getDictionaryObject(COSName.DW)
                if (missing != null && missing !is COSNumber) return null
                val widthOf = { cid: Int -> listed[cid] ?: missing as? COSNumber ?: COSInteger.get(1000) }
                if (live.length() > glyphs.count) return null
                for (code in live.codes()) if (code != 0 && letters[code] == null) return null
                reordering = FontReordering.plan(glyphs, live.codes().toList(), 0x10000, identity = true, glyphOf = { it }, pinned = pinned) { code ->
                    arrayOf(letters.getValue(code).toByteArray(Charsets.ISO_8859_1), written(widthOf(code)))
                } ?: return null
                val newCodes = reordering.codes
                codes = newCodes
                val count = 1 + (newCodes.maxOrNull() ?: 0).coerceAtLeast(0)
                val newWidths = arrayOfNulls<COSBase>(count)
                newWidths[0] = widthOf(0)
                for (code in live.codes()) {
                    val to = newCodes[code]
                    if (to > 0) newWidths[to] = widthOf(code)
                    letters[code]?.let { newLetters[to] = it }
                }
                val list = COSArray().apply { newWidths.forEach { add(it ?: return null) } }
                entries += Triple(descendant, COSName.W, COSArray().apply {
                    add(COSInteger.ZERO)
                    add(list)
                })
            }
            Kind.NAMED -> {
                val (needed, _) = FontCleanup.namedGlyphs(font, descriptor, program, item.kept, item.spaces.codes, BitSet()) ?: return null
                reordering = FontReordering.plan(glyphs, needed.codes().toList() + 0) ?: return null
                // The codes stay; the widths of those that stay only.
                val first = integer(font.getDictionaryObject(COSName.FIRST_CHAR)) ?: return null
                val widths = numbers(font.getDictionaryObject(COSName.WIDTHS)) ?: return null
                val all = liveCodes(item, map = false)
                if (all.isEmpty || all.nextSetBit(0) < first || all.length() - 1 >= first + widths.size) return null
                val low = all.nextSetBit(0)
                val high = all.length() - 1
                entries += Triple(font, COSName.FIRST_CHAR, COSInteger.get(low.toLong()))
                entries += Triple(font, COSName.LAST_CHAR, COSInteger.get(high.toLong()))
                entries += Triple(font, COSName.WIDTHS, COSArray().apply { for (code in low..high) add(if (all[code]) widths[code - first] else COSInteger.ZERO) })
                if (letters != null) {
                    for (code in live.codes()) letters[code]?.let { newLetters[code] = it }
                    // A map left without any entry is taken for none by pdf.js.
                    if (newLetters.isEmpty()) return null
                }
            }
        }
        val box = numbers(descriptor.getDictionaryObject(COSName.FONT_BBOX))?.takeIf { it.size == 4 }?.map { it.floatValue().toDouble() }?.toDoubleArray()
        val newProgram = FontReordering.write(glyphs, reordering, box) ?: return null
        if (!FontReordering.holds(glyphs, reordering, newProgram)) return null
        if (map is COSStream && text != null) {
            val newText = FontForgetting.withLetters(text, 2 * size, newLetters) ?: return null
            entries += Triple(font, COSName.TO_UNICODE, streamLike(doc, map, newText.toByteArray(Charsets.ISO_8859_1)))
        }
        // The tag before the name: from the new program, as it may tell the order (cairo hashes the glyphs in the order of use).
        val named = listOfNotNull(Pair(font, COSName.BASE_FONT), descendant?.let { Pair(it, COSName.BASE_FONT) }, Pair(descriptor, COSName.FONT_NAME))
        val tags = named.mapNotNull { (dictionary, key) -> (dictionary.getDictionaryObject(key) as? COSName)?.name?.takeIf { TAG.matches(it.take(7)) }?.take(6) }.toSet()
        if (tags.size > 1) return null
        tags.singleOrNull()?.let { old ->
            if (glyphs.names(old)) return null
            val fresh = FontReordering.tag(newProgram)
            for ((dictionary, key) in named) {
                val name = (dictionary.getDictionaryObject(key) as? COSName)?.name ?: continue
                if (name.startsWith("$old+")) entries += Triple(dictionary, key, COSName.getPDFName(fresh + name.substring(6)))
            }
        }
        val stream = streamLike(doc, file, newProgram)
        stream.setItem(COSName.LENGTH1, COSInteger.get(newProgram.size.toLong()))
        entries += Triple(descriptor, COSName.FONT_FILE2, stream)
        // The lists of every glyph the program has, by name or by CID: no viewer needs either.
        entries += Triple(descriptor, COSName.CHAR_SET, null)
        entries += Triple(descriptor, COSName.CID_SET, null)
        return Plan(font, kind, descendant, descriptor, codes, size, entries)
    }

    /**
     * Whether PDFBox reads the font [plan] makes as it reads the font as it is: neither damaged,
     * the same space, average width and kind ([FontCleanup.seen]), the same box, fixed pitch or not
     * alike; and each code the pages that stay show, at its new code, as wide, copying out as the
     * same letters (some, for a font whose codes change), drawn with a glyph of the same outline
     * and metrics. Where the map gives no space, what viewers size the space by is the same too
     * ([spaceWidths]). A font whose glyphs have more points to compare than [POINTS] isn't: parts
     * put together from parts may make one glyph of millions, which PDFBox gives a point at a time.
     */
    private fun verified(plan: Plan, item: Wanted, check: () -> Unit): Boolean {
        val font = plan.font
        // The font as it would be: copies of its dictionaries with the new entries.
        val copies = IdentityHashMap<COSDictionary, COSDictionary>()
        for (part in listOfNotNull(font, plan.descendant, plan.descriptor)) copies[part] = COSDictionary(part)
        for ((dictionary, key, value) in plan.entries) copies.getValue(dictionary).let { if (value == null) it.removeItem(key) else it.setItem(key, value) }
        val after = copies.getValue(font)
        val descriptor = copies.getValue(plan.descriptor)
        if (plan.descendant != null) {
            val descendant = copies.getValue(plan.descendant)
            descendant.setItem(COSName.FONT_DESC, descriptor)
            after.setItem(COSName.DESCENDANT_FONTS, COSArray().apply { add(descendant) })
        } else {
            after.setItem(COSName.FONT_DESC, descriptor)
        }
        val before = PDFontFactory.createFont(font)
        val now = PDFontFactory.createFont(after)
        if (before.isDamaged || now.isDamaged) return false
        val seen = FontCleanup.seen(font) ?: return false
        if (seen != FontCleanup.seen(after)) return false
        val box = before.boundingBox
        val newBox = now.boundingBox
        if (box.lowerLeftX != newBox.lowerLeftX || box.lowerLeftY != newBox.lowerLeftY || box.upperRightX != newBox.upperRightX || box.upperRightY != newBox.upperRightY) return false
        if (fixedPitch(font, plan.descendant) != fixedPitch(after, plan.descendant?.let { copies.getValue(it) })) return false
        val oldProgram = trueTypeOf(before) ?: return false
        val newProgram = trueTypeOf(now) ?: return false
        val budget = longArrayOf(POINTS)
        for (code in item.kept.codes()) {
            check()
            val to = plan.codes?.getOrNull(code) ?: code
            if (to < 0) return false
            if (before.getWidth(code) != now.getWidth(to)) return false
            val letter = before.toUnicode(code)
            if (letter != now.toUnicode(to) || (letter == null && plan.kind != Kind.NAMED)) return false
            if (!sameGlyph(oldProgram, glyphOf(before, code), newProgram, glyphOf(now, to), budget)) return false
        }
        if (item.spaces.unmapped && spaceWidths(font, plan.descendant) != spaceWidths(after, plan.descendant?.let { copies.getValue(it) })) return false
        return true
    }

    private fun trueTypeOf(font: PDFont): TrueTypeFont? = when (font) {
        is PDTrueTypeFont -> font.trueTypeFont
        is PDType0Font -> (font.descendantFont as? PDCIDFontType2)?.trueTypeFont
        else -> null
    }

    private fun glyphOf(font: PDFont, code: Int): Int = when (font) {
        is PDTrueTypeFont -> font.codeToGID(code)
        is PDType0Font -> font.codeToGID(code)
        else -> -1
    }

    /**
     * Whether glyph [first] of [a] and glyph [second] of [b] have the same outline (their parts' put
     * together), width and side bearing; false once [budget], the points left to compare, runs out
     * (a point of a glyph made of parts counts as many: PDFBox looks for its part one by one).
     */
    private fun sameGlyph(a: TrueTypeFont, first: Int, b: TrueTypeFont, second: Int, budget: LongArray): Boolean {
        if (first < 0 || second < 0) return false
        if (a.horizontalMetrics.getAdvanceWidth(first) != b.horizontalMetrics.getAdvanceWidth(second)) return false
        if (a.horizontalMetrics.getLeftSideBearing(first) != b.horizontalMetrics.getLeftSideBearing(second)) return false
        val one = a.glyph.getGlyph(first)?.description
        val other = b.glyph.getGlyph(second)?.description
        if (one == null || other == null) return one == null && other == null
        if (one.pointCount != other.pointCount || one.contourCount != other.contourCount) return false
        if (one.pointCount > 0xFFFF) return false
        budget[0] -= one.pointCount.toLong() * (if (one.isComposite) 16 else 1)
        if (budget[0] < 0) return false
        for (i in 0 until one.contourCount) if (one.getEndPtOfContours(i) != other.getEndPtOfContours(i)) return false
        for (i in 0 until one.pointCount) {
            if (one.getFlags(i) != other.getFlags(i) || one.getXCoordinate(i) != other.getXCoordinate(i) || one.getYCoordinate(i) != other.getYCoordinate(i)) return false
        }
        return true
    }

    /** Whether pdf.js would take [font]'s widths for those of a fixed-pitch font (see FontCleanup.fixedPitch). */
    private fun fixedPitch(font: COSDictionary, descendant: COSDictionary?): Boolean? {
        if (descendant != null) {
            val widths = cidWidths(descendant.getDictionaryObject(COSName.W)) ?: return null
            val missing = (descendant.getDictionaryObject(COSName.DW) as? COSNumber)?.floatValue() ?: 1000f
            return FontCleanup.fixedPitch(widths.values.map { it.floatValue() }, missing)
        }
        val widths = numbers(font.getDictionaryObject(COSName.WIDTHS)) ?: return null
        val missing = ((font.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary)?.getDictionaryObject(COSName.MISSING_WIDTH) as? COSNumber)?.floatValue() ?: 0f
        return FontCleanup.fixedPitch(widths.map { it.floatValue() }, missing)
    }

    /**
     * What viewers size a space by where the map gives none. A one-byte font: the width it lists for
     * code 32 (null where it lists none). A composite font: the width of code 32 as PDFBox and others
     * find it (its /W entry, else /DW, else 1000), and the width pdf.js takes (the first /W entry
     * that isn't 0 among CIDs 32, 0x2212, 49, 105 and 73, else the same). A width listed or left to
     * /DW is one: a font whose codes are all as wide, and so is its space, may be listed in another
     * form afterwards.
     */
    private fun spaceWidths(font: COSDictionary, descendant: COSDictionary?): List<Float?>? {
        if (descendant == null) {
            val first = integer(font.getDictionaryObject(COSName.FIRST_CHAR)) ?: return null
            return listOf(numbers(font.getDictionaryObject(COSName.WIDTHS))?.getOrNull(32 - first)?.floatValue())
        }
        val listed = cidWidths(descendant.getDictionaryObject(COSName.W)) ?: return null
        val missing = (descendant.getDictionaryObject(COSName.DW) as? COSNumber)?.floatValue() ?: 1000f
        val pdfjs = intArrayOf(32, 0x2212, 49, 105, 73).asSequence().mapNotNull { listed[it]?.floatValue()?.takeIf { width -> width != 0f } }.firstOrNull() ?: missing
        return listOf(listed[32]?.floatValue() ?: missing, pdfjs)
    }

    // ---- The strings of the pages that stay ----

    /** A string to write again: where it is in its part, and the bytes it then gives. */
    private class Edit(val from: Int, val to: Int, val bytes: ByteArray)

    /**
     * Reads one page or form again (see FontCleanup's Reading.again), noting where the strings of
     * the [checking]'s watched fonts are as it did, and the new bytes of those of a font [plans]
     * numbers again.
     */
    private class Splice(private val checking: Checking, private val plans: Map<COSDictionary, Plan>) : Watch {
        var source: Source? = null
        var failed = false
        var ended = false
        private lateinit var digests: PartDigests
        lateinit var edits: Array<MutableList<Edit>>

        override fun began(source: Source) {
            if (this.source != null) failed = true
            this.source = source
            digests = PartDigests(source.origin.parts.size)
            edits = Array<MutableList<Edit>>(source.origin.parts.size) { ArrayList() }
        }

        override fun shown(font: Any?, string: ContentTokens.Str) {
            if (font !is COSDictionary || font !in checking.watched) return
            val source = source ?: return
            val part = source.partOf(string)
            val at = if (part >= 0) part else source.partStarting(string.from)
            if (at >= 0) digests.add(at, string.from - source.starts[at], string.to - source.starts[at], checking.idOf(font))
            val plan = plans[font] ?: return
            val codes = plan.codes
            if (part < 0 || !string.sure || codes == null) {
                failed = true
                return
            }
            val bytes = FontReordering.recoded(string.bytes, plan.size, codes)
            if (bytes == null) {
                failed = true
                return
            }
            edits[part] += Edit(string.from - source.starts[part], string.to - source.starts[part], bytes)
        }

        override fun met(what: Met) {
            // Checking found none where a font is numbered again.
            failed = true
        }

        override fun ran(source: Source) {
            ended = true
        }

        override fun abandoned() {
            failed = true
        }

        fun digest(part: Int) = digests.result(part)
    }

    /**
     * The content streams that hold strings of the fonts [plans] numbers again, each written again
     * with those strings in hex of their new codes and everything else as it was (old stream → new);
     * null where any of it isn't as it was found while the pages that stay were read, or doesn't
     * read back as the old one but for those strings.
     */
    private fun rewritten(doc: PDDocument, plans: List<Plan>, checking: Checking, survey: Survey, again: (Origin, Watch) -> Boolean, check: () -> Unit): Map<COSStream, COSStream>? {
        val byFont = IdentityHashMap<COSDictionary, Plan>().apply { plans.forEach { put(it.font, it) } }
        val origins = IdentityHashMap<COSBase, Origin>()
        for (note in checking.notes.values) if (note.fonts.any { it in byFont }) origins.putIfAbsent(note.origin.key, note.origin)
        val made = IdentityHashMap<COSStream, ByteArray>()
        for (origin in origins.values) {
            check()
            val splice = Splice(checking, byFont)
            if (!again(origin, splice) || splice.failed || !splice.ended) return null
            val source = splice.source ?: return null
            val newParts = ArrayList<ByteArray>()
            val replaced = HashMap<Int, ByteArray>()
            for ((i, part) in origin.parts.withIndex()) {
                val old = source.bytes.copyOfRange(source.starts[i], source.ends[i])
                if (!splice.digest(i).contentEquals(checking.notes[part]?.digest ?: return null)) return null
                val edits = splice.edits[i]
                if (edits.isEmpty()) {
                    newParts += old
                    continue
                }
                val fresh = spliced(old, edits) ?: return null
                // Met in another page or form already: it must come out the same.
                val before = made[part]
                if (before == null) made[part] = fresh else if (!before.contentEquals(fresh)) return null
                newParts += fresh
                for (edit in edits) replaced[source.starts[i] + edit.from] = edit.bytes
            }
            val all = ByteArrayOutputStream()
            for (part in newParts) {
                all.write(part)
                all.write('\n'.code)
            }
            if (!readsTheSame(source.bytes, all.toByteArray(), replaced)) return null
        }
        val streams = IdentityHashMap<COSStream, COSStream>()
        for ((part, bytes) in made) {
            check()
            // Somewhere to put it, and read from the file as every viewer reads it.
            if (survey.holders[part].isNullOrEmpty() || !plain(part) || !decodesCleanly(part)) return null
            streams[part] = streamLike(doc, part, bytes)
        }
        return streams
    }

    /** [old] with each of [edits] (in the order written) in place of the string it is, as hex in capitals; null where they overlap. */
    private fun spliced(old: ByteArray, edits: List<Edit>): ByteArray? {
        val out = ByteArrayOutputStream(old.size + 16)
        var copied = 0
        for (edit in edits.sortedBy { it.from }) {
            if (edit.from < copied || edit.to > old.size) return null
            out.write(old, copied, edit.from - copied)
            out.write('<'.code)
            for (b in edit.bytes) {
                out.write(HEX[(b.toInt() shr 4) and 0xF].code)
                out.write(HEX[b.toInt() and 0xF].code)
            }
            out.write('>'.code)
            copied = edit.to
        }
        out.write(old, copied, old.size - copied)
        return out.toByteArray()
    }

    /**
     * Whether [fresh] reads as [old] does: the same operators with the same operands, but each string
     * [replaced] names (by where it starts in [old]) with the bytes given, and every one of those met.
     */
    private fun readsTheSame(old: ByteArray, fresh: ByteArray, replaced: Map<Int, ByteArray>): Boolean {
        val before = ContentTokens.read(old)
        val after = ContentTokens.read(fresh)
        if (before.size != after.size) return false
        var met = 0
        fun same(a: Any?, b: Any?): Boolean = when (a) {
            is ContentTokens.Str -> b is ContentTokens.Str && b.bytes.contentEquals(replaced[a.from]?.also { met++ } ?: a.bytes)
            is ContentTokens.Name -> b is ContentTokens.Name && a.bytes.contentEquals(b.bytes)
            is List<*> -> b is List<*> && a.size == b.size && a.indices.all { same(a[it], b[it]) }
            is Map<*, *> -> b is Map<*, *> && a.keys == b.keys && a.keys.all { same(a[it], b[it]) }
            else -> a == b
        }
        for (i in before.indices) {
            if (before[i].op != after[i].op || before[i].args.size != after[i].args.size) return false
            if (!before[i].args.indices.all { same(before[i].args[it], after[i].args[it]) }) return false
        }
        return met == replaced.size
    }

    /** Whether [stream]'s bytes as written decode, by java.util.zip alone and to their end, to what PDFBox read of them. */
    private fun decodesCleanly(stream: COSStream): Boolean {
        val decoded = FontCleanup.bytesOf(stream)
        val raw = stream.createRawInputStream().use { it.readBytes() }
        if (stream.getDictionaryObject(COSName.FILTER) == null) return raw.contentEquals(decoded)
        val inflater = Inflater()
        try {
            inflater.setInput(raw)
            val out = ByteArrayOutputStream(decoded.size)
            val buffer = ByteArray(1 shl 16)
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) return false
                out.write(buffer, 0, n)
                if (out.size() > decoded.size) return false
            }
            return out.toByteArray().contentEquals(decoded)
        } catch (_: Exception) {
            return false
        } finally {
            inflater.end()
        }
    }

    // ---- Putting it in place ----

    /**
     * Puts every new content stream where the old one was held and every font's new entries in its
     * dictionaries, in one step that throws nothing: each change is noted, and should anything go
     * wrong on the way (it is only setting entries in memory), they are undone in reverse and no
     * font is done. Gives the fonts done. The old streams stay where nothing holds them.
     */
    private fun commit(plans: List<Plan>, streams: Map<COSStream, COSStream>, holders: Map<COSStream, List<Holder>>): Set<COSDictionary> {
        val undo = ArrayList<() -> Unit>()
        try {
            for ((old, new) in streams) {
                for (holder in holders.getValue(old)) {
                    val container = holder.container
                    if (container is COSArray) {
                        val was = container.get(holder.index)
                        undo += { container.set(holder.index, was) }
                        container.set(holder.index, new)
                    } else {
                        val dictionary = container as COSDictionary
                        val key = holder.key!!
                        val was = dictionary.getItem(key)
                        undo += { dictionary.setItem(key, was) }
                        dictionary.setItem(key, new)
                    }
                }
            }
            for (plan in plans) {
                for ((dictionary, key, value) in plan.entries) {
                    val was = dictionary.getItem(key)
                    undo += { if (was == null) dictionary.removeItem(key) else dictionary.setItem(key, was) }
                    if (value == null) dictionary.removeItem(key) else dictionary.setItem(key, value)
                }
            }
        } catch (_: Throwable) {
            for (step in undo.asReversed()) {
                try {
                    step()
                } catch (_: Throwable) {
                    // Setting an entry back can't fail but for want of memory, which is gone with the new objects.
                }
            }
            return emptySet()
        }
        return identitySet<COSDictionary>().apply { plans.forEach { add(it.font) } }
    }

    // ---- Helpers ----

    /** A new stream of [doc] holding [bytes] compressed, with [like]'s entries but those of how its bytes were written. */
    private fun streamLike(doc: PDDocument, like: COSStream, bytes: ByteArray): COSStream = doc.document.createCOSStream().apply {
        for ((key, value) in like.entrySet()) if (key !in WRITTEN) setItem(key, value)
        createOutputStream(COSName.FLATE_DECODE).use { it.write(bytes) }
    }

    /** A number as PDF writes it in the file: what a width's record is by. */
    private fun written(number: COSBase): ByteArray = ByteArrayOutputStream().also { out ->
        when (number) {
            is COSInteger -> number.writePDF(out)
            is COSFloat -> number.writePDF(out)
            else -> out.write(number.toString().toByteArray())
        }
    }.toByteArray()

    /** A list of numbers, each as it is; null when it is anything else. */
    private fun numbers(value: COSBase?): List<COSNumber>? {
        val list = value as? COSArray ?: return null
        return (0 until list.size()).map { list.getObject(it) as? COSNumber ?: return null }
    }

    /** A composite font's /W as CID → width, the entry given last counting; null when it isn't as the format has it. */
    private fun cidWidths(value: COSBase?): Map<Int, COSNumber>? {
        val out = HashMap<Int, COSNumber>()
        val list = value as? COSArray ?: return if (value == null) out else null
        var i = 0
        while (i < list.size()) {
            val first = integer(list.getObject(i)) ?: return null
            if (first < 0 || i + 1 >= list.size()) return null
            val next = list.getObject(i + 1)
            if (next is COSArray) {
                if (first.toLong() + next.size() > 0x10000) return null
                for (k in 0 until next.size()) out[first + k] = next.getObject(k) as? COSNumber ?: return null
                i += 2
            } else {
                val last = integer(next) ?: return null
                if (last < first || last > 0xFFFF || i + 2 >= list.size()) return null
                val width = list.getObject(i + 2) as? COSNumber ?: return null
                for (cid in first..last) out[cid] = width
                i += 3
            }
        }
        return out
    }

    private fun integer(value: COSBase?): Int? = (value as? COSInteger)?.longValue()?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()

    private fun items(array: COSBase?): List<COSBase?> {
        val list = array?.resolved() as? COSArray ?: return emptyList()
        return (0 until list.size()).map { list.getObject(it) }
    }

    private fun COSBase?.resolved(): COSBase? = if (this is COSObject) `object` else this

    private fun BitSet.codes(): Sequence<Int> = generateSequence(nextSetBit(0).takeIf { it >= 0 }) { nextSetBit(it + 1).takeIf { next -> next >= 0 } }

    private fun <T> identitySet(): MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())

    /** The code that keeps its number where the map gives no space: PDFBox and the other viewers size a space by it. */
    private const val PINNED = 32

    /** How many points of a font's glyphs [verified] compares at most: a font of 3000 letters of 300 points each is 900,000. */
    private const val POINTS = 1L shl 21

    private val PROGRAM_KEYS = listOf(COSName.FONT_FILE, COSName.FONT_FILE2, COSName.FONT_FILE3)
    private val DW2 = COSName.getPDFName("DW2")
    private val DL = COSName.getPDFName("DL")

    /** The entries that say how a stream's bytes are written. */
    private val WRITTEN = setOf(COSName.LENGTH, COSName.FILTER, COSName.DECODE_PARMS, COSName.F, COSName.F_FILTER, COSName.F_DECODE_PARMS, DL, COSName.LENGTH1)
    private val TEMPLATES = COSName.getPDFName("Templates")
    private val USE_CMAP = COSName.getPDFName("UseCMap")

    /** What lets a field's font be another than its /DA's: rich text's own styles and values, a form made of XFA, a script. */
    private val RICH_KEYS = listOf("DS", "RV", "RC", "XFA", "JS").map { COSName.getPDFName(it) }

    /** The bit of a field's flags (/Ff) that says its text is rich text (bit 26). */
    private const val RICH_TEXT = 1L shl 25
    private val BYTE_ORDER_MARKS = listOf(listOf(0xFE.toByte(), 0xFF.toByte()), listOf(0xFF.toByte(), 0xFE.toByte()))
    private val UTF_8_MARK = listOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val TAG = Regex("[A-Z]{6}\\+")
    private const val HEX = "0123456789ABCDEF"
}
