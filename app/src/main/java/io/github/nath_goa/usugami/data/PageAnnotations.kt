package io.github.nath_goa.usugami.data

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation

/**
 * A page's annotations read entry by entry. PDFBox's own list ([PDPage.getAnnotations], the Kotlin
 * `page.annotations`) fails for the whole page when one entry of its /Annots is not a dictionary (a
 * number, a name, a string, an array), which viewers pass over; so does what PDFBox does itself with
 * the annotations of every page, such as flattening a form (see [dropUnreadable]).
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
     * Takes out of [page]'s /Annots what PDFBox's own readers (flattening a form goes over the
     * annotations of every page, joining PDFs over those of the one joined on) fail on: an entry that
     * is not a dictionary, and a /Annots that is not a list at all. Nothing else changes: a list
     * without such an entry stays as it is, the same entries in the same order. Returns whether
     * anything went.
     */
    fun dropUnreadable(page: PDPage): Boolean {
        val cos = page.cosObject
        val list = cos.getDictionaryObject(COSName.ANNOTS) ?: return false
        if (list !is COSArray) {
            cos.removeItem(COSName.ANNOTS)
            return true
        }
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
