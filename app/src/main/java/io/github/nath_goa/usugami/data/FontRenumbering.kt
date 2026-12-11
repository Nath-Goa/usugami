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
import com.tom_roush.pdfbox.pdmodel.font.PDCIDFontType0
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1CFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.pdmodel.font.encoding.Encoding
import io.github.nath_goa.usugami.core.CffReordering
import io.github.nath_goa.usugami.core.ContentTokens
import io.github.nath_goa.usugami.core.FontForgetting
import io.github.nath_goa.usugami.core.FontReordering
import io.github.nath_goa.usugami.core.Type1Reordering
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
 * Eight kinds of font are known, by their shape, and each only where it is understood beyond doubt:
 * - [Kind.SIMPLE], LibreOffice's TrueType fonts: one byte a code, no /Encoding, a program that
 *   finds each code's glyph in its one (1, 0) table. Codes, widths, /ToUnicode, glyphs and strings
 *   are written again.
 * - [Kind.COMPOSITE], cairo's Type0 fonts: two bytes a code, each code its glyph's number
 *   (Identity-H, no /CIDToGIDMap). Codes, /W, /ToUnicode, glyphs and strings.
 * - [Kind.NAMED], cairo's fonts that name their letters (WinAnsi): the codes are the letters' own
 *   and stay, as do the pages; the glyphs, the program's tables and /ToUnicode are written again.
 * - [Kind.TYPE3], LibreOffice's Type 3 font of pictures (colour emoji from a bitmap font): one byte a
 *   code, glyphs that are a picture each. Codes, /Differences, /CharProcs, the resources the
 *   procedures name their pictures by, /Widths, /ToUnicode and strings are written again, the
 *   procedures as new streams whose pictures have names of their own (see [prepareType3]).
 * - [Kind.CFF_CID], cairo's Type0 fonts of a CFF program keyed by CID (/CIDFontType0C): two bytes a
 *   code, each code its glyph's CID and its glyph's number. Like [Kind.COMPOSITE]: codes, /W,
 *   /ToUnicode, the program and the strings are written again.
 * - [Kind.CFF_NAMED], cairo's Type 1 fonts of a CFF program keyed by name (/Type1C, WinAnsi or
 *   MacRoman): like [Kind.NAMED] the codes are the letters' own and stay, as do the pages; the
 *   program is made anew with its glyphs in the order of their codes (see CffReordering), and
 *   /ToUnicode, /FirstChar, /LastChar and /Widths are written again.
 * - [Kind.TYPE1_CODED], LibreOffice's Type 1 fonts (OpenType fonts with PostScript outlines, and
 *   cairo's copies of those): one byte a code, no /Encoding, a program whose own encoding gives each
 *   glyph its code in the order of the glyphs. Like [Kind.SIMPLE]: codes, /Widths, /ToUnicode, the
 *   program (see Type1Reordering) and strings are written again.
 * - [Kind.TYPE1_NAMED], cairo's Type 1 fonts of a Type 1 program: a Latin /Encoding, the program's own encoding
 *   giving the same names. Like [Kind.CFF_NAMED]: the codes stay, the glyphs come in the order of their names (see
 *   Type1Reordering), and /FirstChar, /LastChar, /Widths and /ToUnicode are written again.
 * Other Type 1, other CFF and any other Type 3 font, and any other shape, stay as they are, and are counted as telling.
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
    private enum class Kind { SIMPLE, COMPOSITE, NAMED, TYPE3, CFF_NAMED, CFF_CID, TYPE1_CODED, TYPE1_NAMED }

    /** Whether a font of [kind] keeps its codes, and so the pages that show it stay as they are. */
    private fun Kind.keepsCodes() = this == Kind.NAMED || this == Kind.CFF_NAMED || this == Kind.TYPE1_NAMED

    /** Whether a font of [kind] is planned where a page that goes was the first to show a code (LibreOffice's), not only where it is found to tell the order. */
    private fun Kind.numberedByFirstUse() = this == Kind.SIMPLE || this == Kind.TYPE3 || this == Kind.TYPE1_CODED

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

    /** The dictionary that holds [font]'s descriptor: its descendant for a composite font; null for a font of no known kind, or with no TrueType program. */
    private fun holderOf(font: COSDictionary): COSDictionary? = when (kindOf(font)) {
        null, Kind.TYPE3, Kind.CFF_NAMED, Kind.CFF_CID, Kind.TYPE1_CODED, Kind.TYPE1_NAMED -> null
        Kind.COMPOSITE -> descendantOf(font)
        else -> font
    }

    /** Whether the strings shown with [font] are to be noted while the pages that stay are read: a font whose codes may be written again. */
    fun watched(font: COSDictionary): Boolean = kindOf(font).let { it == Kind.SIMPLE || it == Kind.COMPOSITE || it == Kind.TYPE3 || it == Kind.CFF_CID || it == Kind.TYPE1_CODED }

    /** Whether [font] is a TrueType font that names its letters by a Latin encoding, as cairo writes one (see the object's description). */
    fun named(font: COSDictionary): Boolean = kindOf(font) == Kind.NAMED

    /**
     * Whether [font] is found to number its letters by first use: a LibreOffice font, one with no
     * encoding of its own (TrueType or Type 1) or a Type 3 font of the shape it writes, where a page
     * that goes was the first to show a code ([first]); any other where it was found to tell the
     * order ([tells], see FontCleanup.tells).
     */
    fun byFirstUse(font: COSDictionary, first: Boolean, tells: Boolean): Boolean = if (kindOf(font)?.numberedByFirstUse() == true) first else tells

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
                val subtype = descendant.getCOSName(COSName.SUBTYPE)
                if (subtype != COSName.CID_FONT_TYPE2 && subtype != COSName.CID_FONT_TYPE0) return null
                val ordering = (descendant.getDictionaryObject(COSName.CIDSYSTEMINFO) as? COSDictionary)?.getDictionaryObject(COSName.ORDERING) as? COSString
                if (ordering?.string != "Identity") return null
                val map = descendant.getDictionaryObject(COSName.CID_TO_GID_MAP)
                if (descendant.containsKey(COSName.W2) || descendant.containsKey(DW2)) return null
                if (subtype == COSName.CID_FONT_TYPE0) {
                    // cairo's CID-keyed CFF program, no table from CIDs to glyphs (it has none to give).
                    if (map != null) return null
                    val descriptor = descriptorOf(descendant, COSName.FONT_FILE3) ?: return null
                    if ((descriptor.getDictionaryObject(COSName.FONT_FILE3) as COSStream).getCOSName(COSName.SUBTYPE) != CID_TYPE1C) return null
                    if (madeUp(font, descriptor) || madeUp(descendant, descriptor)) return null
                    return Kind.CFF_CID
                }
                if (map != null && map != COSName.IDENTITY) return null
                descriptorOf(descendant) ?: return null
                return Kind.COMPOSITE
            }
            COSName.TYPE1 -> {
                // cairo's Type 1 font of a CFF program: a Latin encoding by name, the program keyed by name.
                descriptorOf(font, COSName.FONT_FILE3)?.let { descriptor ->
                    if ((descriptor.getDictionaryObject(COSName.FONT_FILE3) as COSStream).getCOSName(COSName.SUBTYPE) != TYPE1C) return null
                    val encoding = font.getDictionaryObject(COSName.ENCODING)
                    if (encoding != COSName.WIN_ANSI_ENCODING && encoding != COSName.MAC_ROMAN_ENCODING) return null
                    if (madeUp(font, descriptor)) return null
                    return Kind.CFF_NAMED
                }
                // A Type 1 program: cairo's, a Latin encoding by name, or LibreOffice's (and cairo's of letters outside it), with no /Encoding, symbolic, its codes from 0.
                val descriptor = descriptorOf(font, COSName.FONT_FILE) ?: return null
                if (madeUpName(font, descriptor)) return null
                val encoding = font.getDictionaryObject(COSName.ENCODING)
                if (encoding == COSName.WIN_ANSI_ENCODING || encoding == COSName.MAC_ROMAN_ENCODING) return Kind.TYPE1_NAMED
                val flags = integer(descriptor.getDictionaryObject(COSName.FLAGS)) ?: return null
                if (font.containsKey(COSName.ENCODING) || flags and 4 == 0 || flags and 32 != 0) return null
                return if (integer(font.getDictionaryObject(COSName.FIRST_CHAR)) == 0) Kind.TYPE1_CODED else null
            }
            COSName.TYPE3 -> {
                // The shape [prepareType3] reads, as far as the dictionaries go: the rest is looked at there.
                val encoding = (font.getDictionaryObject(COSName.ENCODING) as? COSDictionary)?.takeIf { it !is COSStream } ?: return null
                if (encoding.containsKey(COSName.BASE_ENCODING) || encoding.getDictionaryObject(COSName.DIFFERENCES) !is COSArray) return null
                if (integer(font.getDictionaryObject(COSName.FIRST_CHAR)) != 0) return null
                if ((font.getDictionaryObject(COSName.CHAR_PROCS) as? COSDictionary)?.takeIf { it !is COSStream } == null) return null
                if ((font.getDictionaryObject(COSName.RESOURCES) as? COSDictionary)?.takeIf { it !is COSStream } == null) return null
                if ((font.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary)?.takeIf { it !is COSStream } == null) return null
                return Kind.TYPE3
            }
            else -> return null
        }
    }

    private fun descendantOf(font: COSDictionary): COSDictionary? =
        ((font.getDictionaryObject(COSName.DESCENDANT_FONTS) as? COSArray)?.takeIf { it.size() == 1 }?.getObject(0) as? COSDictionary)?.takeIf { it !is COSStream }

    /** [holder]'s descriptor, when it has one with a program under [key] (TrueType's /FontFile2 unless said) and no other. */
    private fun descriptorOf(holder: COSDictionary, key: COSName = COSName.FONT_FILE2): COSDictionary? {
        val descriptor = (holder.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary)?.takeIf { it !is COSStream } ?: return null
        if (PROGRAM_KEYS.count { descriptor.containsKey(it) } != 1 || descriptor.getDictionaryObject(key) !is COSStream) return null
        return descriptor
    }

    /**
     * Whether [font] is one of cairo's made-up fonts (a font it has no program name for): its box, its
     * ascent and its descent are those of the subset it wrote, and can't be written again without
     * moving what Poppler draws. Told by the name after the tag, or by an ascent that is the box's top
     * and a descent that is its bottom.
     */
    private fun madeUp(font: COSDictionary, descriptor: COSDictionary): Boolean {
        if (madeUpName(font, descriptor)) return true
        val box = numbers(descriptor.getDictionaryObject(COSName.FONT_BBOX))?.takeIf { it.size == 4 }?.map { it.floatValue() } ?: return true
        val ascent = (descriptor.getDictionaryObject(COSName.ASCENT) as? COSNumber)?.floatValue()
        val descent = (descriptor.getDictionaryObject(COSName.DESCENT) as? COSNumber)?.floatValue()
        return ascent != null && descent != null && Math.abs(ascent - box[3]) <= 1f && Math.abs(descent - box[1]) <= 1f
    }

    /** Whether [font]'s name (and its descriptor's), after the tag, is one cairo gives a font it made up: CairoFont- and numbers. */
    private fun madeUpName(font: COSDictionary, descriptor: COSDictionary): Boolean {
        for (name in listOf(font.getDictionaryObject(COSName.BASE_FONT), descriptor.getDictionaryObject(COSName.FONT_NAME))) {
            val text = (name as? COSName)?.name ?: continue
            if (text.removePrefix(if (TAG.matches(text.take(7))) text.take(7) else "").startsWith("CairoFont-")) return true
        }
        return false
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
            if (!(if (kind.numberedByFirstUse()) item.first else item.tells) || item.font in whole) continue
            if (!kind.keepsCodes() && (checking.stopped || item.font in checking.failed)) continue
            // A font whose box says what only a page that goes showed (see [Boxes]).
            if (item.leaks && holderOf(item.font) != null) continue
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
                // A Type 1 font's space is sized by code 32 where the map gives none, and pdf.js sizes it by
                // the width of that code too. Whether another letter at code 32 has the width the old one had depends on
                // the old numbering, which a page that goes decided: so where the font has a code 32 only a letter kept at it is tried.
                (if (kind == Kind.TYPE1_CODED && item.spaces.unmapped && (integer(item.font.getDictionaryObject(COSName.LAST_CHAR)) ?: Int.MAX_VALUE) >= PINNED) null else prepare(doc, item, kind, survey.users, check = check)?.takeIf { verified(it, item, check) })
                    // Where the map gives no space, code 32 is the one whose width PDFBox sizes it by: a font
                    // whose first 32 letters the pages that stay explain keeps the letter at code 32.
                    ?: if ((kind == Kind.SIMPLE || kind == Kind.COMPOSITE || kind == Kind.CFF_CID || kind == Kind.TYPE1_CODED) && item.spaces.unmapped && item.settled >= PINNED) prepare(doc, item, kind, survey.users, pinned = PINNED, check = check)?.takeIf { verified(it, item, check) } else null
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
        val coded = plans.filter { !it.kind.keepsCodes() }
        var streams = emptyMap<COSStream, COSStream>()
        if (coded.isNotEmpty()) {
            fun attempt(list: List<Plan>): Map<COSStream, COSStream>? = try {
                rewritten(doc, list, checking, survey, again, check)
            } catch (e: FontCleanup.Stopped) {
                throw e
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            } catch (_: StackOverflowError) {
                null
            }
            var made = attempt(coded)
            // The strings of a Type 3 font can't be written again: those of the other fonts still can, as they could before it was done.
            if (made == null && coded.any { it.kind == Kind.TYPE3 } && coded.any { it.kind != Kind.TYPE3 }) {
                plans.removeAll(coded.filter { it.kind == Kind.TYPE3 }.toSet())
                made = attempt(coded.filter { it.kind != Kind.TYPE3 })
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
    private fun prepare(doc: PDDocument, item: Wanted, kind: Kind, users: Map<COSBase, Int>, pinned: Int = -1, check: () -> Unit = {}): Plan? {
        if (kind == Kind.TYPE3) return if (pinned >= 0) null else prepareType3(doc, item, users, check)
        if (kind == Kind.CFF_NAMED) return if (pinned >= 0) null else prepareCffNamed(doc, item, users, check)
        if (kind == Kind.CFF_CID) return prepareCffCid(doc, item, users, pinned, check)
        if (kind == Kind.TYPE1_CODED) return prepareType1Coded(doc, item, users, pinned, check)
        if (kind == Kind.TYPE1_NAMED) return if (pinned >= 0) null else prepareType1Named(doc, item, users, check)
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
            Kind.TYPE3, Kind.CFF_NAMED, Kind.CFF_CID, Kind.TYPE1_CODED, Kind.TYPE1_NAMED -> return null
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
     * The entries of a font that names its letters by a Latin encoding and keeps its codes, for the
     * codes [live] (those that stay): /FirstChar, /LastChar and /Widths for them alone (the others
     * 0), and its /ToUnicode map with their letters alone. Null where that isn't understood beyond
     * doubt: the widths don't reach the codes, the map can't be read or would be left without an
     * entry, or what pdf.js sizes a space by would be another width ([pdfjsSpace]).
     */
    private fun keptEntries(doc: PDDocument, font: COSDictionary, live: BitSet): ArrayList<Triple<COSDictionary, COSName, COSBase?>>? {
        val entries = ArrayList<Triple<COSDictionary, COSName, COSBase?>>()
        // The codes stay; the widths of those that stay only.
        val first = integer(font.getDictionaryObject(COSName.FIRST_CHAR)) ?: return null
        val widths = numbers(font.getDictionaryObject(COSName.WIDTHS)) ?: return null
        if (live.isEmpty || live.nextSetBit(0) < first || live.length() - 1 >= first + widths.size) return null
        val low = live.nextSetBit(0)
        val high = live.length() - 1
        entries += Triple(font, COSName.FIRST_CHAR, COSInteger.get(low.toLong()))
        entries += Triple(font, COSName.LAST_CHAR, COSInteger.get(high.toLong()))
        entries += Triple(font, COSName.WIDTHS, COSArray().apply { for (code in low..high) add(if (live[code]) widths[code - first] else COSInteger.ZERO) })
        val map = font.getDictionaryObject(COSName.TO_UNICODE)
        if (map != null && (map !is COSStream || map.containsKey(USE_CMAP))) return null
        val text = (map as? COSStream)?.let { String(FontCleanup.bytesOf(it), Charsets.ISO_8859_1) }
        val letters = text?.let { FontForgetting.letters(it, 2) ?: return null }
        val newLetters = TreeMap<Int, String>()
        if (letters != null) {
            for (code in live.codes()) letters[code]?.let { newLetters[code] = it }
            // A map left without any entry is taken for none by pdf.js.
            if (newLetters.isEmpty()) return null
        }
        // What pdf.js sizes a space by, from the widths and the map as they are and as they will be.
        val newWidths = COSArray().apply { for (code in low..high) add(if (live[code]) widths[code - first] else COSInteger.ZERO) }
        if (pdfjsSpace(first, widths, letters) != pdfjsSpace(low, newWidths.let { list -> (0 until list.size()).map { list.getObject(it) as COSNumber } }, if (letters == null) null else newLetters)) return null
        if (map is COSStream && text != null) {
            val newText = FontForgetting.withLetters(text, 2, newLetters) ?: return null
            entries += Triple(font, COSName.TO_UNICODE, streamLike(doc, map, newText.toByteArray(Charsets.ISO_8859_1)))
        }
        return entries
    }

    /**
     * [item]'s font, a Type 1 font of a CFF program keyed by name as cairo writes it, written again in
     * memory: its codes stay; its program is made anew with the glyphs the codes that stay lead to in
     * the order of those codes ([CffReordering]), its /ToUnicode map, /FirstChar, /LastChar and
     * /Widths are written for those codes alone, the tag from the new program. Null where it isn't
     * understood beyond doubt: each code that stays must lead, by the name its /Encoding gives it, to
     * a glyph the program's own encoding gives that code too, and to no glyph another does; the
     * program must be read and its glyphs understood ([CffReordering.read], [CffReordering.planNamed]);
     * and what pdf.js sizes a space by must be the same width afterwards ([pdfjsSpace]).
     */
    private fun prepareCffNamed(doc: PDDocument, item: Wanted, users: Map<COSBase, Int>, check: () -> Unit): Plan? {
        val font = item.font
        val descriptor = descriptorOf(font, COSName.FONT_FILE3) ?: return null
        val file = descriptor.getDictionaryObject(COSName.FONT_FILE3) as COSStream
        if (users[descriptor] != 1 || users[file] != 1) return null
        if (file.containsKey(COSName.F) || descriptor.getDictionaryObject(COSName.FONT_BBOX) !is COSArray) return null
        // The tag before the name, if any: the program may not hold it.
        val named = listOf(Pair(font, COSName.BASE_FONT), Pair(descriptor, COSName.FONT_NAME))
        val tags = named.mapNotNull { (dictionary, key) -> (dictionary.getDictionaryObject(key) as? COSName)?.name?.takeIf { TAG.matches(it.take(7)) }?.take(6) }.toSet()
        if (tags.size > 1) return null
        val oldTag = tags.singleOrNull()
        val program = FontCleanup.bytesOf(file)
        val source = CffReordering.read(program, oldTag) ?: return null
        val encoding = Encoding.getInstance(font.getCOSName(COSName.ENCODING)) ?: return null
        val live = liveCodes(item, map = false)
        val glyphOf = TreeMap<Int, Int>()
        for (code in live.codes()) {
            if (code !in 1..255) return null
            val name = encoding.getName(code)
            if (name == null || name == ".notdef") return null
            glyphOf[code] = source.glyphsNamed(name).singleOrNull() ?: return null
        }
        check()
        val reordering = CffReordering.planNamed(source, glyphOf, check) ?: return null
        val newProgram = CffReordering.write(source, reordering) ?: return null
        if (!CffReordering.holds(source, reordering, newProgram)) return null
        val entries = keptEntries(doc, font, live) ?: return null
        oldTag?.let { old ->
            val fresh = FontReordering.tag(newProgram)
            for ((dictionary, key) in named) {
                val name = (dictionary.getDictionaryObject(key) as? COSName)?.name ?: continue
                if (name.startsWith("$old+")) entries += Triple(dictionary, key, COSName.getPDFName(fresh + name.substring(6)))
            }
        }
        // The program stays what it was (/Subtype /Type1C); no /Length1 for it.
        entries += Triple(descriptor, COSName.FONT_FILE3, streamLike(doc, file, newProgram))
        // The lists of every glyph the program has, by name: no viewer needs one.
        entries += Triple(descriptor, COSName.CHAR_SET, null)
        entries += Triple(descriptor, COSName.CID_SET, null)
        return Plan(font, Kind.CFF_NAMED, null, descriptor, null, 1, entries)
    }

    /**
     * [item]'s font, a Type0 font of a CFF program keyed by CID as cairo writes it, written again in
     * memory as [Kind.COMPOSITE] is: each code that stays gets a new code by what it stands for (its
     * letters, its width, its glyph's outline), the glyphs come in that order each as its CID, /W and
     * /ToUnicode are written for them, the program is made anew ([CffReordering]) and the tag comes
     * from it. Null where it isn't understood beyond doubt: the program is read and its glyphs
     * understood ([CffReordering.read], [CffReordering.planCid]), each code that stays has a letter in
     * the map and is a glyph of the program, and (with [pinned], see [renumber]) the numbers can be
     * given as asked.
     */
    private fun prepareCffCid(doc: PDDocument, item: Wanted, users: Map<COSBase, Int>, pinned: Int, check: () -> Unit): Plan? {
        val font = item.font
        // A pinned code must be one the pages that stay show.
        if (pinned >= 0 && !item.kept[pinned]) return null
        val descendant = descendantOf(font) ?: return null
        val descriptor = descriptorOf(descendant, COSName.FONT_FILE3) ?: return null
        val file = descriptor.getDictionaryObject(COSName.FONT_FILE3) as COSStream
        if (users[descriptor] != 1 || users[file] != 1 || users[descendant] != 1) return null
        if (file.containsKey(COSName.F) || descriptor.getDictionaryObject(COSName.FONT_BBOX) !is COSArray) return null
        val named = listOf(Pair(font, COSName.BASE_FONT), Pair(descendant, COSName.BASE_FONT), Pair(descriptor, COSName.FONT_NAME))
        val tags = named.mapNotNull { (dictionary, key) -> (dictionary.getDictionaryObject(key) as? COSName)?.name?.takeIf { TAG.matches(it.take(7)) }?.take(6) }.toSet()
        if (tags.size > 1) return null
        val oldTag = tags.singleOrNull()
        val source = CffReordering.read(FontCleanup.bytesOf(file), oldTag)?.takeIf { it.cidKeyed } ?: return null
        val map = font.getDictionaryObject(COSName.TO_UNICODE)
        if (map == null || map !is COSStream || map.containsKey(USE_CMAP)) return null
        val text = String(FontCleanup.bytesOf(map), Charsets.ISO_8859_1)
        val letters = FontForgetting.letters(text, 4) ?: return null
        val listed = cidWidths(descendant.getDictionaryObject(COSName.W)) ?: return null
        val missing = descendant.getDictionaryObject(COSName.DW)
        if (missing != null && missing !is COSNumber) return null
        val widthOf = { cid: Int -> listed[cid] ?: missing as? COSNumber ?: COSInteger.get(1000) }
        val live = liveCodes(item, map = true)
        if (live.length() > source.count) return null
        for (code in live.codes()) if (code != 0 && letters[code] == null) return null
        val reordering = CffReordering.planCid(source, live.codes().toList(), pinned, check) { code ->
            arrayOf(letters.getValue(code).toByteArray(Charsets.ISO_8859_1), written(widthOf(code)))
        } ?: return null
        val newProgram = CffReordering.write(source, reordering) ?: return null
        if (!CffReordering.holds(source, reordering, newProgram)) return null
        val newCodes = reordering.codes ?: return null
        val count = 1 + (newCodes.maxOrNull() ?: 0).coerceAtLeast(0)
        val newWidths = arrayOfNulls<COSBase>(count)
        newWidths[0] = widthOf(0)
        val newLetters = TreeMap<Int, String>()
        for (code in live.codes()) {
            val to = newCodes[code]
            if (to > 0) newWidths[to] = widthOf(code)
            letters[code]?.let { newLetters[to] = it }
        }
        val entries = ArrayList<Triple<COSDictionary, COSName, COSBase?>>()
        val list = COSArray().apply { newWidths.forEach { add(it ?: return null) } }
        entries += Triple(descendant, COSName.W, COSArray().apply {
            add(COSInteger.ZERO)
            add(list)
        })
        val newText = FontForgetting.withLetters(text, 4, newLetters) ?: return null
        entries += Triple(font, COSName.TO_UNICODE, streamLike(doc, map, newText.toByteArray(Charsets.ISO_8859_1)))
        oldTag?.let { old ->
            val fresh = FontReordering.tag(newProgram)
            for ((dictionary, key) in named) {
                val name = (dictionary.getDictionaryObject(key) as? COSName)?.name ?: continue
                if (name.startsWith("$old+")) entries += Triple(dictionary, key, COSName.getPDFName(fresh + name.substring(6)))
            }
        }
        entries += Triple(descriptor, COSName.FONT_FILE3, streamLike(doc, file, newProgram))
        // The lists of every glyph the program has, by CID: no viewer needs one.
        entries += Triple(descriptor, COSName.CHAR_SET, null)
        entries += Triple(descriptor, COSName.CID_SET, null)
        return Plan(font, Kind.CFF_CID, descendant, descriptor, newCodes, 2, entries)
    }

    /**
     * Whether PDFBox reads the CFF font keyed by CID that [plan] makes as it reads the font as it is:
     * neither damaged, the same space and average width ([FontCleanup.seen]), the same box, fixed
     * pitch or not alike; and each code the pages that stay show, at its new code, as wide (listed,
     * and in the program), copying out as the same letters, drawn with a glyph of the same outline
     * (PDFBox's own reading of both programs, as Type 2 charstrings with their subroutines in). Where
     * the map gives no space, what viewers size the space by is the same too ([spaceWidths]).
     */
    private fun verifiedCffCid(plan: Plan, item: Wanted, check: () -> Unit): Boolean {
        val font = plan.font
        val descendant = plan.descendant ?: return false
        val copies = IdentityHashMap<COSDictionary, COSDictionary>()
        for (part in listOf(font, descendant, plan.descriptor)) copies[part] = COSDictionary(part)
        for ((dictionary, key, value) in plan.entries) copies.getValue(dictionary).let { if (value == null) it.removeItem(key) else it.setItem(key, value) }
        val after = copies.getValue(font)
        val newDescendant = copies.getValue(descendant)
        newDescendant.setItem(COSName.FONT_DESC, copies.getValue(plan.descriptor))
        after.setItem(COSName.DESCENDANT_FONTS, COSArray().apply { add(newDescendant) })
        val before = PDFontFactory.createFont(font) as? PDType0Font ?: return false
        val now = PDFontFactory.createFont(after) as? PDType0Font ?: return false
        if (before.isDamaged || now.isDamaged) return false
        val seen = FontCleanup.seen(font) ?: return false
        if (seen != FontCleanup.seen(after)) return false
        val box = before.boundingBox
        val newBox = now.boundingBox
        if (box.lowerLeftX != newBox.lowerLeftX || box.lowerLeftY != newBox.lowerLeftY || box.upperRightX != newBox.upperRightX || box.upperRightY != newBox.upperRightY) return false
        if (fixedPitch(font, descendant) != fixedPitch(after, newDescendant)) return false
        val oldProgram = before.descendantFont as? PDCIDFontType0 ?: return false
        val newProgram = now.descendantFont as? PDCIDFontType0 ?: return false
        for (code in item.kept.codes()) {
            check()
            val to = plan.codes?.getOrNull(code) ?: return false
            if (to < 0) return false
            if (before.getWidth(code) != now.getWidth(to)) return false
            val letter = before.toUnicode(code)
            if (letter == null || letter != now.toUnicode(to)) return false
            if (oldProgram.codeToCID(code) != code || newProgram.codeToCID(to) != to) return false
            if (!oldProgram.hasGlyph(code) || !newProgram.hasGlyph(to)) return false
            if (oldProgram.getWidthFromFont(code) != newProgram.getWidthFromFont(to)) return false
            if (oldProgram.getType2CharString(code).type2Sequence != newProgram.getType2CharString(to).type2Sequence) return false
        }
        if (item.spaces.unmapped && spaceWidths(font, descendant) != spaceWidths(after, newDescendant)) return false
        return true
    }

    /**
     * What pdf.js sizes a Type 1 font's space by (its Font spaceWidth, with [widths] listed from
     * [first]): the first width that isn't 0 among those of the codes for U+0020, U+2212, 1, i and I.
     * A code is the lowest the map [letters] (code → hex digits) gives that letter, else the number
     * of the letter itself; 0 where none has a width.
     */
    private fun pdfjsSpace(first: Int, widths: List<COSNumber>, letters: Map<Int, String>?): Float {
        for (char in FontCleanup.PDFJS_SPACE_CODES) {
            val hex = "%04X".format(char)
            val code = letters?.entries?.firstOrNull { it.value == hex }?.key ?: char
            val width = widths.getOrNull(code - first)?.floatValue() ?: continue
            if (width != 0f) return width
        }
        return 0f
    }

    /**
     * Whether PDFBox reads the CFF font [plan] makes as it reads the font as it is: neither damaged,
     * the same space and average width ([FontCleanup.seen]), the same box, fixed pitch or not alike;
     * and each code the pages that stay show as wide (listed, and in the program), copying out as the
     * same letters, named alike, drawn with a glyph of the same outline and width: PDFBox's own
     * reading of both programs, its charstrings turned to Type 1's as it draws them.
     */
    private fun verifiedCffNamed(plan: Plan, item: Wanted, check: () -> Unit): Boolean {
        val font = plan.font
        val copies = IdentityHashMap<COSDictionary, COSDictionary>()
        for (part in listOf(font, plan.descriptor)) copies[part] = COSDictionary(part)
        for ((dictionary, key, value) in plan.entries) copies.getValue(dictionary).let { if (value == null) it.removeItem(key) else it.setItem(key, value) }
        val after = copies.getValue(font)
        after.setItem(COSName.FONT_DESC, copies.getValue(plan.descriptor))
        val before = PDFontFactory.createFont(font) as? PDType1CFont ?: return false
        val now = PDFontFactory.createFont(after) as? PDType1CFont ?: return false
        if (before.isDamaged || now.isDamaged) return false
        val seen = FontCleanup.seen(font) ?: return false
        if (seen != FontCleanup.seen(after)) return false
        val box = before.boundingBox
        val newBox = now.boundingBox
        if (box.lowerLeftX != newBox.lowerLeftX || box.lowerLeftY != newBox.lowerLeftY || box.upperRightX != newBox.upperRightX || box.upperRightY != newBox.upperRightY) return false
        if (fixedPitch(font, null) != fixedPitch(after, null)) return false
        val oldProgram = before.cffType1Font ?: return false
        val newProgram = now.cffType1Font ?: return false
        for (code in item.kept.codes()) {
            check()
            val name = before.codeToName(code)
            if (name == null || name == ".notdef" || name != now.codeToName(code)) return false
            if (before.getWidth(code) != now.getWidth(code) || before.getWidthFromFont(code) != now.getWidthFromFont(code)) return false
            if (before.toUnicode(code) != now.toUnicode(code)) return false
            if (!oldProgram.hasGlyph(name) || !newProgram.hasGlyph(name)) return false
            if (oldProgram.getType1CharString(name).type1Sequence != newProgram.getType1CharString(name).type1Sequence) return false
        }
        return true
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
        if (plan.kind == Kind.TYPE3) return verifiedType3(plan, item, check)
        if (plan.kind == Kind.CFF_NAMED) return verifiedCffNamed(plan, item, check)
        if (plan.kind == Kind.CFF_CID) return verifiedCffCid(plan, item, check)
        if (plan.kind == Kind.TYPE1_CODED || plan.kind == Kind.TYPE1_NAMED) return verifiedType1(plan, item, check)
        if (!namesAlike(plan)) return false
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

    /**
     * Whether every /BaseFont and /FontName [plan] writes is taken for a DynaLab font by MuPDF exactly when the name it
     * replaces was ([FontReordering.dynaLab]): MuPDF draws a TrueType font it takes for one through the font's own hinting
     * instructions, so a name that changes that changes how the same letters are drawn. The new tags never begin DF or DLC
     * ([FontReordering.tag]), so this refuses the font whose old tag does; it is then left as it is.
     */
    private fun namesAlike(plan: Plan): Boolean {
        for ((dictionary, key, value) in plan.entries) {
            if (key != COSName.BASE_FONT && key != COSName.FONT_NAME) continue
            val before = (dictionary.getDictionaryObject(key) as? COSName)?.name ?: continue
            val after = (value as? COSName)?.name ?: return false
            if (!FontReordering.namesAlike(before, after)) return false
        }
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

    // ---- Type 1 ----

    private val LENGTH3 = COSName.getPDFName("Length3")

    /**
     * [item]'s font, a Type 1 font as LibreOffice writes one (and cairo's copies of those), written
     * again in memory as [Kind.SIMPLE] is: each code that stays gets a new code by what it stands for
     * (its letters, its width, its glyph's name), the glyphs come in the order of those codes, the
     * program is made anew ([Type1Reordering]) and the tag comes from it; /Widths, /LastChar and
     * /ToUnicode are written for the new codes. Null where it isn't understood beyond doubt: the
     * program is read and numbered by first use ([Type1Reordering.read], [Type1Reordering.planCoded]),
     * each code that stays has a letter in the map and a glyph by the program's own encoding, the
     * numbers can be given as asked (with [pinned], see [renumber]), and what pdf.js sizes a space
     * by is the same width afterwards ([pdfjsSpace]).
     */
    private fun prepareType1Coded(doc: PDDocument, item: Wanted, users: Map<COSBase, Int>, pinned: Int, check: () -> Unit): Plan? {
        val font = item.font
        // A pinned code must be one the pages that stay show.
        if (pinned >= 0 && !item.kept[pinned]) return null
        val descriptor = descriptorOf(font, COSName.FONT_FILE) ?: return null
        val file = descriptor.getDictionaryObject(COSName.FONT_FILE) as COSStream
        if (users[descriptor] != 1 || users[file] != 1) return null
        if (file.containsKey(COSName.F) || descriptor.getDictionaryObject(COSName.FONT_BBOX) !is COSArray) return null
        val length1 = integer(file.getDictionaryObject(COSName.LENGTH1)) ?: return null
        val length2 = integer(file.getDictionaryObject(COSName.LENGTH2)) ?: return null
        // The tag before the name, if any: the program may not hold it.
        val named = listOf(Pair(font, COSName.BASE_FONT), Pair(descriptor, COSName.FONT_NAME))
        val tags = named.mapNotNull { (dictionary, key) -> (dictionary.getDictionaryObject(key) as? COSName)?.name?.takeIf { TAG.matches(it.take(7)) }?.take(6) }.toSet()
        if (tags.size > 1) return null
        val oldTag = tags.singleOrNull()
        val source = Type1Reordering.read(FontCleanup.bytesOf(file), length1, length2, oldTag) ?: return null
        val map = font.getDictionaryObject(COSName.TO_UNICODE)
        if (map !is COSStream || map.containsKey(USE_CMAP)) return null
        val text = String(FontCleanup.bytesOf(map), Charsets.ISO_8859_1)
        val letters = FontForgetting.letters(text, 2) ?: return null
        val last = integer(font.getDictionaryObject(COSName.LAST_CHAR)) ?: return null
        val widths = numbers(font.getDictionaryObject(COSName.WIDTHS)) ?: return null
        val live = liveCodes(item, map = true)
        if (widths.size != last + 1 || live.length() > last + 1) return null
        // A code the map gives no letter would copy out by its own number, which changes.
        for (code in live.codes()) if (letters[code] == null) return null
        check()
        val reordering = Type1Reordering.planCoded(source, live.codes().toList(), pinned, check) { code ->
            arrayOf(letters.getValue(code).toByteArray(Charsets.ISO_8859_1), written(widths[code]))
        } ?: return null
        val newProgram = Type1Reordering.write(source, reordering) ?: return null
        if (!Type1Reordering.holds(source, reordering, newProgram)) return null
        val newCodes = reordering.codes ?: return null
        val count = 1 + (newCodes.maxOrNull() ?: 0).coerceAtLeast(0)
        val newWidths = arrayOfNulls<COSBase>(count)
        newWidths[0] = widths[0]
        val newLetters = TreeMap<Int, String>()
        for (code in live.codes()) {
            val to = newCodes[code]
            newWidths[to] = widths[code]
            newLetters[to] = letters.getValue(code)
        }
        val list = COSArray().apply { newWidths.forEach { add(it ?: return null) } }
        // What pdf.js sizes a space by, from the widths and the map as they are and as they will be.
        if (pdfjsSpace(0, widths, letters) != pdfjsSpace(0, (0 until count).map { newWidths[it] as? COSNumber ?: return null }, newLetters)) return null
        val entries = ArrayList<Triple<COSDictionary, COSName, COSBase?>>()
        entries += Triple(font, COSName.LAST_CHAR, COSInteger.get((count - 1).toLong()))
        entries += Triple(font, COSName.WIDTHS, list)
        val newText = FontForgetting.withLetters(text, 2, newLetters) ?: return null
        entries += Triple(font, COSName.TO_UNICODE, streamLike(doc, map, newText.toByteArray(Charsets.ISO_8859_1)))
        oldTag?.let { old ->
            val fresh = FontReordering.tag(newProgram.program)
            for ((dictionary, key) in named) {
                val name = (dictionary.getDictionaryObject(key) as? COSName)?.name ?: continue
                if (name.startsWith("$old+")) entries += Triple(dictionary, key, COSName.getPDFName(fresh + name.substring(6)))
            }
        }
        val stream = streamLike(doc, file, newProgram.program)
        stream.setItem(COSName.LENGTH1, COSInteger.get(newProgram.length1.toLong()))
        stream.setItem(COSName.LENGTH2, COSInteger.get(newProgram.length2.toLong()))
        stream.setItem(LENGTH3, COSInteger.get(newProgram.length3.toLong()))
        entries += Triple(descriptor, COSName.FONT_FILE, stream)
        // The lists of every glyph the program has, by name: no viewer needs one.
        entries += Triple(descriptor, COSName.CHAR_SET, null)
        entries += Triple(descriptor, COSName.CID_SET, null)
        return Plan(font, Kind.TYPE1_CODED, null, descriptor, newCodes, 1, entries)
    }

    /**
     * [item]'s font, a Type 1 font of a Type 1 program as cairo writes it (a Latin /Encoding, the program's own encoding
     * listing the codes it uses), written again in memory: its codes stay; its program is made anew with the glyphs the
     * codes that stay lead to in the order of their names ([Type1Reordering]), its /ToUnicode map, /FirstChar,
     * /LastChar and /Widths are written for those codes alone, the tag from the new program. Null where it isn't
     * understood beyond doubt: each code that stays must lead, by the name its /Encoding gives it, to the glyph of
     * that name that the program's own encoding gives that code too, and to no glyph another does; the program must
     * be read and its glyphs understood ([Type1Reordering.read], [Type1Reordering.planNamed]); and what pdf.js sizes
     * a space by must be the same width afterwards ([keptEntries]).
     */
    private fun prepareType1Named(doc: PDDocument, item: Wanted, users: Map<COSBase, Int>, check: () -> Unit): Plan? {
        val font = item.font
        val descriptor = descriptorOf(font, COSName.FONT_FILE) ?: return null
        val file = descriptor.getDictionaryObject(COSName.FONT_FILE) as COSStream
        if (users[descriptor] != 1 || users[file] != 1) return null
        if (file.containsKey(COSName.F) || descriptor.getDictionaryObject(COSName.FONT_BBOX) !is COSArray) return null
        val length1 = integer(file.getDictionaryObject(COSName.LENGTH1)) ?: return null
        val length2 = integer(file.getDictionaryObject(COSName.LENGTH2)) ?: return null
        // The tag before the name, if any: the program may not hold it.
        val named = listOf(Pair(font, COSName.BASE_FONT), Pair(descriptor, COSName.FONT_NAME))
        val tags = named.mapNotNull { (dictionary, key) -> (dictionary.getDictionaryObject(key) as? COSName)?.name?.takeIf { TAG.matches(it.take(7)) }?.take(6) }.toSet()
        if (tags.size > 1) return null
        val oldTag = tags.singleOrNull()
        val source = Type1Reordering.read(FontCleanup.bytesOf(file), length1, length2, oldTag) ?: return null
        val encoding = Encoding.getInstance(font.getCOSName(COSName.ENCODING)) ?: return null
        val live = liveCodes(item, map = false)
        val names = TreeMap<Int, String>()
        for (code in live.codes()) {
            if (code !in 1..255) return null
            val name = encoding.getName(code)
            if (name == null || name == ".notdef") return null
            names[code] = name
        }
        check()
        val reordering = Type1Reordering.planNamed(source, names, check) ?: return null
        val newProgram = Type1Reordering.write(source, reordering) ?: return null
        if (!Type1Reordering.holds(source, reordering, newProgram)) return null
        val entries = keptEntries(doc, font, live) ?: return null
        oldTag?.let { old ->
            val fresh = FontReordering.tag(newProgram.program)
            for ((dictionary, key) in named) {
                val name = (dictionary.getDictionaryObject(key) as? COSName)?.name ?: continue
                if (name.startsWith("$old+")) entries += Triple(dictionary, key, COSName.getPDFName(fresh + name.substring(6)))
            }
        }
        val stream = streamLike(doc, file, newProgram.program)
        stream.setItem(COSName.LENGTH1, COSInteger.get(newProgram.length1.toLong()))
        stream.setItem(COSName.LENGTH2, COSInteger.get(newProgram.length2.toLong()))
        stream.setItem(LENGTH3, COSInteger.get(newProgram.length3.toLong()))
        entries += Triple(descriptor, COSName.FONT_FILE, stream)
        // The lists of every glyph the program has, by name: no viewer needs one.
        entries += Triple(descriptor, COSName.CHAR_SET, null)
        entries += Triple(descriptor, COSName.CID_SET, null)
        return Plan(font, Kind.TYPE1_NAMED, null, descriptor, null, 1, entries)
    }

    /**
     * Whether PDFBox reads the Type 1 font [plan] makes as it reads the font as it is: neither
     * damaged, the same space and average width ([FontCleanup.seen]), the same box, fixed pitch or
     * not alike, the same subroutines; and each code the pages that stay show, at its new code, named
     * alike by the font's dictionary and by the program's own encoding, as wide (listed, and in the
     * program), copying out as the same letters, drawn with a glyph of the same outline (the bytes
     * of the outline, and PDFBox's reading of it with the subroutines put in). Where the map gives no
     * space, what viewers size the space by is the same too ([spaceWidths]).
     */
    private fun verifiedType1(plan: Plan, item: Wanted, check: () -> Unit): Boolean {
        val font = plan.font
        val copies = IdentityHashMap<COSDictionary, COSDictionary>()
        for (part in listOf(font, plan.descriptor)) copies[part] = COSDictionary(part)
        for ((dictionary, key, value) in plan.entries) copies.getValue(dictionary).let { if (value == null) it.removeItem(key) else it.setItem(key, value) }
        val after = copies.getValue(font)
        after.setItem(COSName.FONT_DESC, copies.getValue(plan.descriptor))
        val before = PDFontFactory.createFont(font) as? PDType1Font ?: return false
        val now = PDFontFactory.createFont(after) as? PDType1Font ?: return false
        if (before.isDamaged || now.isDamaged) return false
        val seen = FontCleanup.seen(font) ?: return false
        if (seen != FontCleanup.seen(after)) return false
        val box = before.boundingBox
        val newBox = now.boundingBox
        if (box.lowerLeftX != newBox.lowerLeftX || box.lowerLeftY != newBox.lowerLeftY || box.upperRightX != newBox.upperRightX || box.upperRightY != newBox.upperRightY) return false
        if (fixedPitch(font, null) != fixedPitch(after, null)) return false
        val oldProgram = before.type1Font ?: return false
        val newProgram = now.type1Font ?: return false
        val oldSubroutines = oldProgram.subrsArray
        val newSubroutines = newProgram.subrsArray
        if (oldSubroutines.size != newSubroutines.size || oldSubroutines.indices.any { !oldSubroutines[it].contentEquals(newSubroutines[it]) }) return false
        for (code in item.kept.codes()) {
            check()
            val to = plan.codes?.getOrNull(code) ?: code
            if (to < 0) return false
            val name = before.codeToName(code)
            if (name == null || name == ".notdef" || name != now.codeToName(to)) return false
            if (oldProgram.encoding?.getName(code) != name || newProgram.encoding?.getName(to) != name) return false
            if (before.getWidth(code) != now.getWidth(to) || before.getWidthFromFont(code) != now.getWidthFromFont(to)) return false
            val letter = before.toUnicode(code)
            if (letter != now.toUnicode(to) || (letter == null && plan.kind == Kind.TYPE1_CODED)) return false
            val outline = oldProgram.charStringsDict[name]
            val newOutline = newProgram.charStringsDict[name]
            if (outline == null || newOutline == null || !outline.contentEquals(newOutline)) return false
            if (oldProgram.getType1CharString(name).type1Sequence != newProgram.getType1CharString(name).type1Sequence) return false
        }
        if (item.spaces.unmapped && spaceWidths(font, null) != spaceWidths(after, null)) return false
        return true
    }

    // ---- Type 3 ----

    /** The entries of a picture a Type 3 glyph draws, and of its mask, that LibreOffice writes: another may differ between two pictures without being part of them. */
    private val PICTURE_ENTRIES = setOf(
        COSName.TYPE, COSName.SUBTYPE, COSName.WIDTH, COSName.HEIGHT, COSName.BITS_PER_COMPONENT, COSName.FILTER, COSName.COLORSPACE,
        COSName.SMASK, COSName.LENGTH, COSName.DECODE,
    )

    /** LibreOffice names a glyph of a Type 3 font after its number in the font it came from. */
    private val GLYPH_NAME = Regex("gid[0-9]{1,9}")

    /**
     * The key of each picture: a SHA-256 of its entries (sorted by name, but for /Length) and its
     * bytes as written, with its mask's key; null where it has an entry that isn't one of
     * [PICTURE_ENTRIES], that isn't a name, a number or a list of them (but a mask), or a mask of
     * its own on a mask. The same pictures have the same key whatever object they are.
     */
    private class Pictures(private val check: () -> Unit) {
        private val keys = IdentityHashMap<COSStream, String?>()

        fun key(image: COSStream): String? {
            if (keys.containsKey(image)) return keys[image]
            check()
            return compute(image, mask = false).also { keys[image] = it }
        }

        private fun compute(image: COSStream, mask: Boolean): String? {
            if (image.getCOSName(COSName.SUBTYPE) != COSName.IMAGE || image.keySet().any { it !in PICTURE_ENTRIES }) return null
            val digest = MessageDigest.getInstance("SHA-256")
            for (name in image.keySet().sortedBy { it.name }) {
                if (name == COSName.LENGTH) continue
                digest.update("/${name.name} ".toByteArray(Charsets.ISO_8859_1))
                val value = image.getDictionaryObject(name)
                val text = if (value is COSStream) {
                    if (name != COSName.SMASK || mask) return null
                    "S" + (compute(value, mask = true) ?: return null)
                } else if (value is COSArray) {
                    val parts = ArrayList<String>()
                    for (i in 0 until value.size()) parts += scalar(value.getObject(i)) ?: return null
                    parts.joinToString(" ", "[", "]")
                } else {
                    scalar(value) ?: return null
                }
                digest.update(text.toByteArray(Charsets.ISO_8859_1))
                digest.update(' '.code.toByte())
            }
            image.createRawInputStream().use { input ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }

    /** A name or a number as text that says which; null for anything else. */
    private fun scalar(value: COSBase?): String? = when (value) {
        is COSName -> "/${value.name}"
        is COSInteger -> "i${value.longValue()}"
        is COSFloat -> "f${value.floatValue()}"
        else -> null
    }

    /**
     * A Type 3 glyph's procedure read: its [bytes], its tokens' digest with each picture's name
     * replaced by the picture's key, and each [pictures] name met with that key.
     */
    private class Procedure(val bytes: ByteArray, val digest: ByteArray, val pictures: List<Pair<ContentTokens.Name, String>>)

    /** The key of the picture [name] names among [images]; null where it names none, or not plainly (a name written with an escape is left alone). */
    private fun pictureNamed(name: ContentTokens.Name, images: COSDictionary, pictures: Pictures): String? {
        if (name.bytes.isEmpty() || name.bytes.any { it < 0x21 || it > 0x7E || it == '#'.code.toByte() } || name.to - name.from != name.bytes.size + 1) return null
        val image = images.getDictionaryObject(COSName.getPDFName(String(name.bytes, Charsets.ISO_8859_1))) as? COSStream ?: return null
        return pictures.key(image)
    }

    /**
     * [bytes] as LibreOffice writes the procedure of a glyph of pictures: d0 or d1, then q, Q, cm and
     * Do, each Do naming a picture of [images]; null where it is anything else.
     */
    private fun readProcedure(bytes: ByteArray, images: COSDictionary, pictures: Pictures): Procedure? {
        val ops = ContentTokens.read(bytes)
        if (ops.isEmpty() || (ops[0].op != "d0" && ops[0].op != "d1")) return null
        val digest = MessageDigest.getInstance("SHA-256")
        val named = ArrayList<Pair<ContentTokens.Name, String>>()
        for ((i, operation) in ops.withIndex()) {
            val sound = when (operation.op) {
                "d0" -> i == 0 && operation.args.size == 2 && operation.args.all { it is Double }
                "d1" -> i == 0 && operation.args.size == 6 && operation.args.all { it is Double }
                "q", "Q" -> operation.args.isEmpty()
                "cm" -> operation.args.size == 6 && operation.args.all { it is Double }
                "Do" -> operation.args.size == 1 && operation.args[0] is ContentTokens.Name
                else -> false
            }
            if (!sound) return null
            digest.update(operation.op.toByteArray(Charsets.ISO_8859_1))
            digest.update(0)
            for (arg in operation.args) {
                if (arg is Double) {
                    val bits = arg.toRawBits()
                    for (shift in 56 downTo 0 step 8) digest.update((bits shr shift).toByte())
                } else if (arg is ContentTokens.Name) {
                    val key = pictureNamed(arg, images, pictures) ?: return null
                    named += arg to key
                    digest.update(key.toByteArray(Charsets.ISO_8859_1))
                }
            }
        }
        return Procedure(bytes, digest.digest(), named)
    }

    /**
     * [item]'s font, a Type 3 font of pictures as LibreOffice writes it, written again in memory with
     * its codes in the order of what each stands for: its letters, its width, its glyph (the
     * procedure read with each picture by its key) and the glyph's name, all of which are the same
     * whatever order the document first showed them in. Null where it isn't of the shape beyond
     * doubt: a descriptor of its own; /Encoding with /Differences and nothing else, each live code
     * naming a glyph "gid" and digits that /CharProcs has; resources of its own with only pictures
     * and /ProcSet; each live procedure d0 or d1, then q, Q, cm and Do of such pictures (each with
     * its mask, and entries from [PICTURE_ENTRIES] alone); a map entry for each live code; none of
     * the pages that stay showing code 0.
     *
     * New objects only: the procedures are new streams in which each picture has a name of its own,
     * "I" and sixteen digits of its key (the names it had were numbered by first use), in new
     * dictionaries for /CharProcs, /Resources and /Encoding; the pictures stay as they are.
     */
    private fun prepareType3(doc: PDDocument, item: Wanted, users: Map<COSBase, Int>, check: () -> Unit): Plan? {
        val font = item.font
        val descriptor = (font.getDictionaryObject(COSName.FONT_DESC) as? COSDictionary)?.takeIf { it !is COSStream } ?: return null
        if (users[descriptor] != 1) return null
        val last = integer(font.getDictionaryObject(COSName.LAST_CHAR)) ?: return null
        val widths = numbers(font.getDictionaryObject(COSName.WIDTHS)) ?: return null
        val live = liveCodes(item, map = true)
        if (live.isEmpty || live[0] || widths.size != last + 1 || live.length() > last + 1) return null
        val map = font.getDictionaryObject(COSName.TO_UNICODE) as? COSStream ?: return null
        if (map.containsKey(USE_CMAP)) return null
        val text = String(FontCleanup.bytesOf(map), Charsets.ISO_8859_1)
        val letters = FontForgetting.letters(text, 2) ?: return null
        val encoding = (font.getDictionaryObject(COSName.ENCODING) as? COSDictionary)?.takeIf { it !is COSStream } ?: return null
        if (encoding.keySet().any { it != COSName.TYPE && it != COSName.DIFFERENCES }) return null
        val names = FontCleanup.differencesOf(encoding) ?: return null
        val procs = (font.getDictionaryObject(COSName.CHAR_PROCS) as? COSDictionary)?.takeIf { it !is COSStream } ?: return null
        val resources = (font.getDictionaryObject(COSName.RESOURCES) as? COSDictionary)?.takeIf { it !is COSStream } ?: return null
        if (resources.keySet().any { it != COSName.XOBJECT && it != COSName.PROC_SET }) return null
        val images = (resources.getDictionaryObject(COSName.XOBJECT) as? COSDictionary)?.takeIf { it !is COSStream } ?: return null
        val pictures = Pictures(check)

        class Glyph(val name: COSName, val proc: COSStream, val read: Procedure)
        val glyphs = HashMap<COSName, Glyph>()
        val order = live.codes().toList()
        val records = ArrayList<Array<ByteArray>>()
        val glyphOf = ArrayList<Glyph>()
        val numbered = ArrayList<Long>()
        for (code in order) {
            val name = names[code] ?: return null
            if (!GLYPH_NAME.matches(name.name)) return null
            numbered += name.name.substring(3).toLong()
            val glyph = glyphs.getOrPut(name) {
                val proc = procs.getDictionaryObject(name) as? COSStream ?: return null
                if (!plain(proc)) return null
                Glyph(name, proc, readProcedure(FontCleanup.bytesOf(proc), images, pictures) ?: return null)
            }
            val letter = letters[code] ?: return null
            records += arrayOf(letter.toByteArray(Charsets.ISO_8859_1), written(widths[code]), glyph.read.digest, name.name.toByteArray(Charsets.ISO_8859_1))
            glyphOf += glyph
        }
        // Names that only count up are the order itself.
        if (FontReordering.ordinal(numbered, last + 1L)) return null
        val places = FontReordering.places(records)
        val count = (places.maxOrNull() ?: return null) + 2
        if (count > 256) return null
        val newCodes = IntArray(256) { -1 }
        val byNew = arrayOfNulls<Glyph>(count)
        val newWidths = arrayOfNulls<COSBase>(count)
        newWidths[0] = widths[0]
        val newLetters = TreeMap<Int, String>()
        for ((i, code) in order.withIndex()) {
            val to = places[i] + 1
            newCodes[code] = to
            if (byNew[to] == null) {
                byNew[to] = glyphOf[i]
                newWidths[to] = widths[code]
            }
            newLetters[to] = letters.getValue(code)
        }
        // Each picture a name of its own, from its key; two keys alike in those digits are too few for a name.
        val short = HashMap<String, String>()
        val shown = TreeMap<String, COSBase?>()
        for (glyph in byNew.filterNotNull().distinct()) {
            for ((token, key) in glyph.read.pictures) {
                val name = "I" + key.take(16)
                if (short.getOrPut(name) { key } != key) return null
                shown[name] = images.getItem(COSName.getPDFName(String(token.bytes, Charsets.ISO_8859_1)))
            }
        }
        val newImages = COSDictionary()
        for ((name, image) in shown) newImages.setItem(COSName.getPDFName(name), image ?: return null)
        val newResources = COSDictionary().apply {
            setItem(COSName.XOBJECT, newImages)
            resources.getItem(COSName.PROC_SET)?.let { setItem(COSName.PROC_SET, it) }
        }
        val newProcs = COSDictionary()
        val written = ByteArrayOutputStream()
        for (to in 1 until count) {
            val glyph = byNew[to] ?: return null
            if (newProcs.containsKey(glyph.name)) continue
            val renamed = glyph.read.pictures.associate { (token, key) -> String(token.bytes, Charsets.ISO_8859_1) to "I" + key.take(16) }
            val edits = glyph.read.pictures.map { (token, key) -> Edit(token.from, token.to, "/I${key.take(16)}".toByteArray(Charsets.ISO_8859_1), raw = true) }
            val bytes = spliced(glyph.read.bytes, edits) ?: return null
            if (!readsTheSame(glyph.read.bytes, bytes, emptyMap(), renamed)) return null
            newProcs.setItem(glyph.name, streamLike(doc, glyph.proc, bytes))
            written.write(glyph.name.name.toByteArray(Charsets.ISO_8859_1))
            written.write(bytes)
        }
        for (name in shown.keys) written.write(name.toByteArray(Charsets.ISO_8859_1))
        val differences = COSArray().apply {
            add(COSInteger.get(1))
            for (to in 1 until count) add((byNew[to] ?: return null).name)
        }
        val newEncoding = COSDictionary().apply {
            encoding.getItem(COSName.TYPE)?.let { setItem(COSName.TYPE, it) }
            setItem(COSName.DIFFERENCES, differences)
        }
        val entries = ArrayList<Triple<COSDictionary, COSName, COSBase?>>()
        entries += Triple(font, COSName.ENCODING, newEncoding)
        entries += Triple(font, COSName.CHAR_PROCS, newProcs)
        entries += Triple(font, COSName.RESOURCES, newResources)
        entries += Triple(font, COSName.LAST_CHAR, COSInteger.get((count - 1).toLong()))
        entries += Triple(font, COSName.WIDTHS, COSArray().apply { newWidths.forEach { add(it ?: return null) } })
        val newText = FontForgetting.withLetters(text, 2, newLetters) ?: return null
        entries += Triple(font, COSName.TO_UNICODE, streamLike(doc, map, newText.toByteArray(Charsets.ISO_8859_1)))
        // The tag before the name: from the new procedures, as it may tell the order.
        val named = listOfNotNull(font.takeIf { it.getDictionaryObject(COSName.BASE_FONT) is COSName }?.let { Pair(it, COSName.BASE_FONT) }, Pair(descriptor, COSName.FONT_NAME))
        val tags = named.mapNotNull { (dictionary, key) -> (dictionary.getDictionaryObject(key) as? COSName)?.name?.takeIf { TAG.matches(it.take(7)) }?.take(6) }.toSet()
        if (tags.size > 1) return null
        tags.singleOrNull()?.let { old ->
            val fresh = FontReordering.tag(written.toByteArray())
            for ((dictionary, key) in named) {
                val name = (dictionary.getDictionaryObject(key) as? COSName)?.name ?: continue
                if (name.startsWith("$old+")) entries += Triple(dictionary, key, COSName.getPDFName(fresh + name.substring(6)))
            }
        }
        // The lists of every glyph by name: no viewer needs one.
        entries += Triple(descriptor, COSName.CHAR_SET, null)
        entries += Triple(descriptor, COSName.CID_SET, null)
        return Plan(font, Kind.TYPE3, null, descriptor, newCodes, 1, entries)
    }

    /**
     * Whether PDFBox reads the Type 3 font [plan] makes as it reads the font as it is: neither
     * damaged, the same space and average width ([FontCleanup.seen]), the same box and matrix; and
     * each code the pages that stay show, at its new code, as wide, copying out as the same
     * letters, with a procedure of the same width and box that reads token for token as the old
     * one, each picture by a name that leads to a picture of the old one's key.
     */
    private fun verifiedType3(plan: Plan, item: Wanted, check: () -> Unit): Boolean {
        val font = plan.font
        val copies = IdentityHashMap<COSDictionary, COSDictionary>()
        for (part in listOf(font, plan.descriptor)) copies[part] = COSDictionary(part)
        for ((dictionary, key, value) in plan.entries) copies.getValue(dictionary).let { if (value == null) it.removeItem(key) else it.setItem(key, value) }
        val after = copies.getValue(font)
        after.setItem(COSName.FONT_DESC, copies.getValue(plan.descriptor))
        val before = PDFontFactory.createFont(font) as? PDType3Font ?: return false
        val now = PDFontFactory.createFont(after) as? PDType3Font ?: return false
        if (before.isDamaged || now.isDamaged) return false
        val seen = FontCleanup.seen(font) ?: return false
        if (seen != FontCleanup.seen(after)) return false
        val box = before.boundingBox
        val newBox = now.boundingBox
        if (box.lowerLeftX != newBox.lowerLeftX || box.lowerLeftY != newBox.lowerLeftY || box.upperRightX != newBox.upperRightX || box.upperRightY != newBox.upperRightY) return false
        if (!before.fontMatrix.values.contentDeepEquals(now.fontMatrix.values)) return false
        val oldImages = ((font.getDictionaryObject(COSName.RESOURCES) as? COSDictionary)?.getDictionaryObject(COSName.XOBJECT) as? COSDictionary) ?: return false
        val newImages = ((after.getDictionaryObject(COSName.RESOURCES) as? COSDictionary)?.getDictionaryObject(COSName.XOBJECT) as? COSDictionary) ?: return false
        val pictures = Pictures(check)
        for (code in item.kept.codes()) {
            check()
            val to = plan.codes?.getOrNull(code) ?: return false
            if (to < 0) return false
            if (before.getWidth(code) != now.getWidth(to)) return false
            val letter = before.toUnicode(code) ?: return false
            if (letter != now.toUnicode(to)) return false
            val oldProc = before.getCharProc(code) ?: return false
            val newProc = now.getCharProc(to) ?: return false
            try {
                if (oldProc.width != newProc.width || oldProc.glyphBBox?.toString() != newProc.glyphBBox?.toString()) return false
            } catch (_: java.io.IOException) {
                return false
            }
            if (!sameProcedure(FontCleanup.bytesOf(oldProc.cosObject), FontCleanup.bytesOf(newProc.cosObject), oldImages, newImages, pictures)) return false
        }
        return true
    }

    /** Whether [fresh] reads as [old] token for token, each picture of [old] named by one of [fresh] that leads to a picture of its key. */
    private fun sameProcedure(old: ByteArray, fresh: ByteArray, oldImages: COSDictionary, newImages: COSDictionary, pictures: Pictures): Boolean {
        val before = ContentTokens.read(old)
        val after = ContentTokens.read(fresh)
        if (before.size != after.size) return false
        for (i in before.indices) {
            if (before[i].op != after[i].op || before[i].args.size != after[i].args.size) return false
            for (k in before[i].args.indices) {
                val x = before[i].args[k]
                val y = after[i].args[k]
                if (x is ContentTokens.Name) {
                    if (before[i].op != "Do" || y !is ContentTokens.Name) return false
                    val key = pictureNamed(x, oldImages, pictures) ?: return false
                    if (key != pictureNamed(y, newImages, pictures) || String(y.bytes, Charsets.ISO_8859_1) != "I" + key.take(16)) return false
                } else if (x !is Double || x != y) {
                    return false
                }
            }
        }
        return true
    }

    // ---- The strings of the pages that stay ----

    /** A string to write again: where it is in its part, and the bytes it then gives (as hex digits of a string, or as they are where [raw]: a name). */
    private class Edit(val from: Int, val to: Int, val bytes: ByteArray, val raw: Boolean = false)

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
            if (edit.raw) {
                out.write(edit.bytes)
            } else {
                out.write('<'.code)
                for (b in edit.bytes) {
                    out.write(HEX[(b.toInt() shr 4) and 0xF].code)
                    out.write(HEX[b.toInt() and 0xF].code)
                }
                out.write('>'.code)
            }
            copied = edit.to
        }
        out.write(old, copied, old.size - copied)
        return out.toByteArray()
    }

    /**
     * Whether [fresh] reads as [old] does: the same operators with the same operands, but each string
     * [replaced] names (by where it starts in [old]) with the bytes given, and every one of those met;
     * and each name [renamed] gives another (as Latin-1 text) is that other.
     */
    private fun readsTheSame(old: ByteArray, fresh: ByteArray, replaced: Map<Int, ByteArray>, renamed: Map<String, String> = emptyMap()): Boolean {
        val before = ContentTokens.read(old)
        val after = ContentTokens.read(fresh)
        if (before.size != after.size) return false
        var met = 0
        fun same(a: Any?, b: Any?): Boolean = when (a) {
            is ContentTokens.Str -> b is ContentTokens.Str && b.bytes.contentEquals(replaced[a.from]?.also { met++ } ?: a.bytes)
            is ContentTokens.Name -> b is ContentTokens.Name && renamed[String(a.bytes, Charsets.ISO_8859_1)].let { to -> if (to == null) a.bytes.contentEquals(b.bytes) else to == String(b.bytes, Charsets.ISO_8859_1) }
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
    private val TYPE1C = COSName.getPDFName("Type1C")
    private val CID_TYPE1C = COSName.getPDFName("CIDFontType0C")

    /** What lets a field's font be another than its /DA's: rich text's own styles and values, a form made of XFA, a script. */
    private val RICH_KEYS = listOf("DS", "RV", "RC", "XFA", "JS").map { COSName.getPDFName(it) }

    /** The bit of a field's flags (/Ff) that says its text is rich text (bit 26). */
    private const val RICH_TEXT = 1L shl 25
    private val BYTE_ORDER_MARKS = listOf(listOf(0xFE.toByte(), 0xFF.toByte()), listOf(0xFF.toByte(), 0xFE.toByte()))
    private val UTF_8_MARK = listOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val TAG = Regex("[A-Z]{6}\\+")
    private const val HEX = "0123456789ABCDEF"
}
