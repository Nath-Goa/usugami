package io.github.nath_goa.usugami.data

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDFieldFactory
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDNonTerminalField
import java.util.Collections
import java.util.IdentityHashMap

/**
 * A page's annotations read entry by entry, and the parts of one annotation read one at a time.
 * PDFBox's own list ([PDPage.getAnnotations], the Kotlin `page.annotations`) fails for the whole
 * page when one entry of its /Annots is not a dictionary (a number, a name, a string, an array),
 * which viewers pass over; so does what PDFBox does itself with the annotations of every page, such
 * as flattening a form (see [dropUnreadable]). And its readers of one annotation's parts fail with
 * a ClassCastException for the whole PDF when a part has the wrong kind of value (a /Rect or a
 * /BBox that is not an array, say): [rectangleOf], [lookOf] and [boxOf] give nothing for such a
 * part instead, so that the damaged annotation alone is passed over. The same goes for a form's
 * fields: PDFBox's own tree of them fails for the whole form on one field whose /Kids is not a
 * list, and [fieldsOf] and [dropUnreadableFields] leave that field alone out; [readable] tells
 * whether PDFBox can read what it draws a widget's look from.
 */
internal object PageAnnotations {
    /**
     * The annotations [page] lists, in the order it lists them: the entries that are dictionaries.
     * An entry that is none (a number, a name, a string, an array, nothing at all, a reference to
     * an object the PDF doesn't have) and one PDFBox can't make an annotation of are left out, and
     * a page whose /Annots isn't a list has none. Never an exception for the page. For a list of
     * annotations only, the same as PDFBox's list, but a list of its own: changing it changes
     * nothing on the page (a tool that changes a page sets `page.annotations` to what it keeps).
     */
    fun of(page: PDPage): List<PDAnnotation> {
        val entries = page.cosObject.getDictionaryObject(COSName.ANNOTS) as? COSArray ?: return emptyList()
        val annotations = ArrayList<PDAnnotation>(entries.size())
        for (index in 0 until entries.size()) {
            val entry = entries.getObject(index) as? COSDictionary ?: continue
            annotations += try {
                PDAnnotation.createAnnotation(entry)
            } catch (_: Exception) {
                continue
            }
        }
        return annotations
    }

    /**
     * Where [annotation] is on its page: its rectangle, or null when it has none PDFBox can read. A
     * /Rect that is missing, has fewer than four numbers or holds something else reads as none; one
     * that is not an array at all (a number, a name) makes PDFBox's own reader fail with an exception.
     */
    fun rectangleOf(annotation: PDAnnotation): PDRectangle? = try {
        annotation.rectangle
    } catch (_: RuntimeException) {
        null
    }

    /** What [annotation] looks like in its current state (its normal appearance), or null when it has none PDFBox can read. */
    fun lookOf(annotation: PDAnnotation): PDAppearanceStream? = try {
        annotation.normalAppearanceStream
    } catch (_: RuntimeException) {
        null
    }

    /** The bounding box of [look], or null when it has none PDFBox can read (a /BBox that is not an array makes its own reader fail). */
    fun boxOf(look: PDAppearanceStream): PDRectangle? = try {
        look.bBox
    } catch (_: RuntimeException) {
        null
    }

    /**
     * Whether PDFBox can read what it draws [annotation] from, its rectangle and its look's box: when
     * it can't (a /Rect or a /BBox that is not an array), its own drawing of the annotation, such as
     * its redrawing of a form's fields, fails with an exception.
     */
    fun readable(annotation: PDAnnotation): Boolean = try {
        listOf(annotation.rectangle, annotation.normalAppearanceStream?.bBox)
        true
    } catch (_: RuntimeException) {
        false
    }

    /**
     * The fields of [form], each before the fields below it, as PDFBox's own tree of them
     * ([PDAcroForm.getFieldTree]) lists them, but entry by entry: PDFBox fails for the whole form
     * on a field whose /Kids is not a list, and this leaves that field out, with whatever is below
     * it. The widgets of a field left out are still on their pages, as annotations no field owns.
     */
    fun fieldsOf(form: PDAcroForm): List<PDField> {
        val fields = ArrayList<PDField>()
        val seen: MutableSet<COSDictionary> = Collections.newSetFromMap(IdentityHashMap())
        fun walk(entries: COSArray?, parent: PDNonTerminalField?) {
            if (entries == null) return
            for (index in 0 until entries.size()) {
                val entry = entries.getObject(index) as? COSDictionary ?: continue
                // Each field once: a list that leads back to a field it is part of would never end.
                if (!seen.add(entry)) continue
                val field = try {
                    PDFieldFactory.createField(form, entry, parent)
                } catch (_: RuntimeException) {
                    null
                } ?: continue
                fields += field
                if (field is PDNonTerminalField) walk(entry.getDictionaryObject(COSName.KIDS) as? COSArray, field)
            }
        }
        walk(form.cosObject.getDictionaryObject(COSName.FIELDS) as? COSArray, null)
        return fields
    }

    /**
     * Takes out of [form]'s list of fields, and out of the lists of kids of the fields in it, each
     * field PDFBox can't make a field of (see [fieldsOf]): PDFBox's own readers of the form (its tree
     * of fields, flattening it, joining it to another) fail for the whole PDF on one. The widget of a
     * field taken out stays on its page, as an annotation no field owns. Returns what puts each
     * field back where it was, for a tool that saves the form as it was (call it once, when PDFBox's
     * reader is done); one that flattens the form has no use for it. A field with no name (no /T,
     * or one that is no text) is taken out too where [nameless]: PDFBox, joining a PDF to this
     * form, asks every field of it for its name and fails for the whole PDF on one with none.
     */
    fun dropUnreadableFields(form: PDAcroForm, nameless: Boolean = false): () -> Unit {
        val dropped = ArrayList<Triple<COSArray, Int, COSBase>>()
        val seen: MutableSet<COSDictionary> = Collections.newSetFromMap(IdentityHashMap())
        fun walk(entries: COSArray?, parent: PDNonTerminalField?) {
            if (entries == null) return
            for (index in entries.size() - 1 downTo 0) {
                val entry = entries.getObject(index) as? COSDictionary ?: continue
                if (!seen.add(entry)) continue
                var drop = false
                val field = try {
                    PDFieldFactory.createField(form, entry, parent)
                } catch (_: RuntimeException) {
                    drop = true
                    null
                }
                if (nameless && field != null && field.partialName == null) drop = true
                if (drop) {
                    dropped += Triple(entries, index, entries.get(index))
                    entries.remove(index)
                    continue
                }
                if (field is PDNonTerminalField) walk(entry.getDictionaryObject(COSName.KIDS) as? COSArray, field)
            }
        }
        walk(form.cosObject.getDictionaryObject(COSName.FIELDS) as? COSArray, null)
        return { for ((entries, index, entry) in dropped.asReversed()) entries.add(minOf(index, entries.size()), entry) }
    }

    /**
     * Takes out of [page]'s /Annots the entries PDFBox's own readers (flattening a form goes over
     * the annotations of every page, joining PDFs over those of the one joined on, and over those of
     * the one joined to when only the one joined on is tagged) fail on: those that are not dictionaries. Nothing else changes: a list without such an entry stays as it is,
     * the same entries in the same order. Returns whether anything went.
     */
    fun dropUnreadable(page: PDPage): Boolean {
        val list = page.cosObject.getDictionaryObject(COSName.ANNOTS) as? COSArray ?: return false
        var dropped = false
        for (index in list.size() - 1 downTo 0) {
            // A reference to an object the PDF doesn't have reads as nothing, which PDFBox skips.
            val entry = list.getObject(index) ?: continue
            if (entry !is COSDictionary) {
                list.remove(index)
                dropped = true
            }
        }
        return dropped
    }
}
