package io.github.nath_goa.usugami.data.tools

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.util.Matrix
import io.github.nath_goa.usugami.core.form.ChoiceList
import io.github.nath_goa.usugami.core.page.AppearancePlacement
import java.io.IOException
import java.util.IdentityHashMap

/**
 * The PDF has nothing flattening would change: no form fields and no annotations but links.
 * [dynamicXfa] is true when its only form is a dynamic XFA form, which has no fields to flatten.
 */
class NothingToFlatten(val dynamicXfa: Boolean) : IOException("Nothing to flatten")

/**
 * Bakes form fields and annotations into the pages they are on, as they look, so nothing can be
 * changed or filled in any more. Links stay: they aren't something anyone edits, and they keep
 * working.
 */
internal object Flattening {
    private val NEEDS_RENDERING: COSName = COSName.getPDFName("NeedsRendering")

    /**
     * Flattens [doc] in place. [Flattened.dynamicXfa] is true when it had a dynamic XFA form, which
     * was dropped: only its ordinary (AcroForm) fields, if any, could be flattened. Throws
     * [NothingToFlatten].
     */
    fun flatten(doc: PDDocument, check: () -> Unit): Flattened {
        val catalog = doc.documentCatalog
        // Without PDFBox's fix-ups, which would redraw every field at once and give up on the
        // first it can't draw; the fields are redrawn one at a time below instead.
        val form: PDAcroForm? = catalog.getAcroForm(null)
        // A field PDFBox can't read (its /Kids is not a list, say) fails each of its readers of the
        // form, flattening it too: it is taken out of the form, and its widget, which stays on its
        // page, is baked there with the other annotations no field owns.
        if (form != null) PageAnnotations.dropUnreadableFields(form)
        val fields: List<PDField> = form?.let(PageAnnotations::fieldsOf).orEmpty()
        val hasXfa = form?.hasXFA() == true
        // A dynamic XFA form draws the pages itself; its AcroForm part, if it has one, is a stand-in.
        val dynamicXfa = hasXfa && (catalog.cosObject.getBoolean(NEEDS_RENDERING, false) || fields.isEmpty())
        val annotated = doc.pages.any { page -> PageAnnotations.of(page).any { it !is PDAnnotationLink } }
        if (fields.isEmpty() && !annotated) throw NothingToFlatten(dynamicXfa)

        // The widgets of the fields left as they are, which stay on their pages.
        val keptWidgets = identitySet<COSDictionary>()
        var kept = 0
        if (form != null) {
            if (hasXfa) {
                form.xfa = null
                catalog.cosObject.removeItem(NEEDS_RENDERING)
            }
            if (fields.isNotEmpty()) {
                // A field whose text can't be drawn and that has no look of its own, or only one the
                // form says is out of date, would come out blank or wrong: it stays a field, value
                // and all, for viewers to draw, rather than be lost.
                val undrawn = redrawFields(doc, form, fields, check)
                val keep = identitySet<COSDictionary>()
                for (field in undrawn) {
                    keep += field.cosObject
                    // Its parents too: taking a parent off the form would take the field with it.
                    generateSequence(field.parent) { it.parent }.forEach { keep += it.cosObject }
                    field.widgets.forEach { keptWidgets += it.cosObject }
                }
                check()
                // PDFBox goes over the annotations of every page to flatten, and fails for the whole PDF
                // on a list that holds an entry that isn't one (a number, say), which viewers pass over:
                // such an entry, which has nothing to draw, is taken out.
                for (page in doc.pages) PageAnnotations.dropUnreadable(page)
                // A widget with a look that can't be placed on its page (its rectangle, or the look's box
                // or matrix, is damaged) fails PDFBox's flatten as well, where nothing of it can be
                // drawn: it is taken off its page, as every widget of the fields flattened is.
                val unplaceable = identitySet<COSDictionary>()
                for (field in fields) {
                    if (field !is PDTerminalField || field.cosObject in keep) continue
                    for (widget in field.widgets) if (unplaced(widget)) unplaceable += widget.cosObject
                }
                takeOff(doc, unplaceable)
                // When a widget of the fields it flattens doesn't say which page it is on (its /P,
                // which is optional), PDFBox flattens every widget on every page, the kept fields'
                // too: they are off their pages meanwhile.
                val away = takeOff(doc, keptWidgets)
                try {
                    form.flatten(fields.filter { it.cosObject !in keep }, false)
                } finally {
                    putBack(away, keptWidgets)
                }
                if (undrawn.isNotEmpty()) form.needAppearances = true
                kept = undrawn.size
            }
        }
        // What is left: comments, highlights, drawings, stamps, and widgets no field owns.
        for (page in doc.pages) {
            check()
            flattenAnnotations(doc, page, keptWidgets)
        }
        return Flattened(dynamicXfa, kept)
    }

    /**
     * What [flatten] did besides flattening: [dynamicXfa] says a dynamic XFA form was dropped, and
     * [keptFields] is how many form fields were left fillable because their text couldn't be drawn.
     */
    class Flattened(val dynamicXfa: Boolean, val keptFields: Int)

    /**
     * Draws again the fields that need it: all of them when the form asks viewers to (NeedAppearances),
     * otherwise only those with a widget that has no appearance. Fields that already look right
     * keep the appearance their app gave them. A field PDFBox can't draw (say, text in a script its
     * font doesn't have), or a field set in a CJK font it can't write in (see [CjkFormFonts]), keeps
     * what it has instead of stopping the rest. Returns those of them that
     * have a value but nothing that shows it: a widget with no appearance, or, when the form asks
     * viewers to draw its fields, any appearance at all, which the form itself says is out of date
     * (apps that fill forms that way set the value and leave the look as it was, often blank).
     * Drawn into the page, they would come out blank, or show an older value.
     */
    internal fun redrawFields(doc: PDDocument, form: PDAcroForm, fields: List<PDField>, check: () -> Unit): List<PDTerminalField> {
        val all = form.needAppearances
        val undrawn = ArrayList<PDTerminalField>()
        for (field in fields) {
            if (field !is PDTerminalField) continue
            // A button is never handed to PDFBox: with export texts that are numbers its redrawing
            // picks another button. When the form asks viewers to draw it, its widgets are set to
            // the look its value names (see FormButtons.settle).
            if (field is PDButton) {
                if (all) {
                    check()
                    try { FormButtons.settle(doc, field) } catch (_: RuntimeException) {}
                }
                continue
            }
            if (!all && field.widgets.all { PageAnnotations.lookOf(it) != null }) continue
            check()
            // PDFBox redraws a widget's appearance in place, its background and border first, and
            // leaves it like that when it then can't draw the value: what it had is put back.
            val saved = try { field.widgets.map { SavedAppearance(it.cosObject) } } catch (_: IOException) { null }
            // PDFBox would write the value in codes its font doesn't read as these letters (see CjkFormFonts).
            val unwritable = CjkFormFonts.sets(form, field)
            val putBack = if (unwritable) null else (field as? PDComboBox)?.let(::showChoiceText)
            val failed = unwritable || try {
                form.refreshAppearances(listOf(field))
                false
            } catch (_: IOException) {
                true
            } catch (_: RuntimeException) {
                true
            } finally {
                putBack?.invoke()
            }
            if (!failed) continue
            saved?.forEach { it.restore() }
            if (hasValue(field) && field.widgets.any { shown(it) && (all || !drawable(it)) }) undrawn += field
        }
        return undrawn
    }

    /**
     * Puts the text a drop-down list shows for its value in place of the value while PDFBox draws
     * it. Its choices may each be a value and a text to show (/Opt pairs), such as a country's
     * code and its name, and PDFBox would draw the code where viewers show the name. Returns what
     * puts the value back; null when the value is the text shown.
     */
    private fun showChoiceText(field: PDComboBox): (() -> Unit)? {
        val value = valuesOf(field).firstOrNull() ?: return null
        val shown = shownChoice(field, value)
        if (shown == value) return null
        val cos = field.cosObject
        val before = cos.getItem(COSName.V)
        cos.setString(COSName.V, shown)
        return { if (before == null) cos.removeItem(COSName.V) else cos.setItem(COSName.V, before) }
    }

    /**
     * The text [field]'s list shows for its value [value]: the text its choices pair with it (/Opt),
     * or itself. Of choices that share the value, the one /I names. Each choice is read as a whole:
     * PDFBox's lists of values and of texts leave out different choices (a text kept elsewhere in the
     * file, a pair with no text), so they don't line up, and the same place in them can be another
     * choice's text.
     */
    internal fun shownChoice(field: PDChoice, value: String): String =
        ChoiceList.labelFor(FormLists.optionsOf(field), value, FormLists.indexesOf(field))

    /** [shownChoice] of each of [values], reading the choices once; each pick takes its own of those /I names. */
    fun shownChoices(field: PDChoice, values: List<String>): List<String> =
        ChoiceList.labels(FormLists.optionsOf(field), values, FormLists.indexesOf(field))

    private fun hasValue(field: PDTerminalField) = when (field) {
        is PDTextField -> field.value.isNotEmpty()
        is PDChoice -> valuesOf(field).isNotEmpty()
        else -> false
    }

    /** What [field] holds as its value, none where PDFBox can't read it (a /V that is a list holding anything but text makes its reader fail for the whole PDF). */
    private fun valuesOf(field: PDChoice): List<String> = try { field.value } catch (_: RuntimeException) { emptyList() }

    private fun shown(annotation: PDAnnotation) = !annotation.isHidden && !annotation.isNoView

    private fun drawable(widget: PDAnnotationWidget) =
        PageAnnotations.lookOf(widget)?.let(PageAnnotations::boxOf)?.let { it.width > 0f && it.height > 0f } == true

    /** Takes [widgets] off the pages they are on: returns those pages, each with its annotations as they were. */
    private fun takeOff(doc: PDDocument, widgets: Set<COSDictionary>): List<Pair<COSDictionary, List<COSBase>>> {
        if (widgets.isEmpty()) return emptyList()
        val away = ArrayList<Pair<COSDictionary, List<COSBase>>>()
        for (page in doc.pages) {
            val annotations = page.cosObject.getCOSArray(COSName.ANNOTS) ?: continue
            val items = annotations.toList()
            if (items.none { it.dictionary() in widgets }) continue
            away += page.cosObject to items
            page.cosObject.setItem(COSName.ANNOTS, COSArray().apply { items.filter { it.dictionary() !in widgets }.forEach(::add) })
        }
        return away
    }

    /** Puts the widgets [takeOff] took off back on their pages, where they were among the annotations still there. */
    private fun putBack(away: List<Pair<COSDictionary, List<COSBase>>>, widgets: Set<COSDictionary>) {
        for ((page, items) in away) {
            val left = identitySet<COSDictionary>().apply { page.getCOSArray(COSName.ANNOTS)?.forEach { item -> item.dictionary()?.let(::add) } }
            page.setItem(COSName.ANNOTS, COSArray().apply { items.filter { it.dictionary().let { d -> d in widgets || d in left } }.forEach(::add) })
        }
    }

    private fun COSBase.dictionary(): COSDictionary? = (if (this is COSObject) `object` else this) as? COSDictionary

    /**
     * A widget's appearance as it was, to [restore]: the widget's /AP entry, the appearance
     * dictionary's entries, and its normal appearance's stream, entries and data.
     */
    private class SavedAppearance(private val widget: COSDictionary) {
        private val item: COSBase? = widget.getItem(COSName.AP)
        private val appearances = widget.getDictionaryObject(COSName.AP) as? COSDictionary
        private val appearanceEntries = appearances?.let(::entries)
        private val normal = appearances?.getDictionaryObject(COSName.N) as? COSStream
        private val normalEntries = normal?.let(::entries)
        private val data = normal?.createRawInputStream()?.use { it.readBytes() }

        fun restore() {
            if (item == null) widget.removeItem(COSName.AP) else widget.setItem(COSName.AP, item)
            if (appearances != null && appearanceEntries != null) put(appearances, appearanceEntries)
            if (normal != null && normalEntries != null && data != null) {
                put(normal, normalEntries)
                // As stored, filters and all; this sets its /Length again too.
                normal.createRawOutputStream().use { it.write(data) }
            }
        }

        private fun entries(dictionary: COSDictionary) = dictionary.entrySet().map { it.key to it.value }

        private fun put(dictionary: COSDictionary, entries: List<Pair<COSName, COSBase>>) {
            dictionary.clear()
            for ((key, value) in entries) dictionary.setItem(key, value)
        }
    }

    /** Draws [page]'s annotations, except links and the widgets in [keep], into its content, then takes them off the page. */
    private fun flattenAnnotations(doc: PDDocument, page: PDPage, keep: Set<COSDictionary>) {
        val annotations = PageAnnotations.of(page)
        if (annotations.all { it is PDAnnotationLink || it.cosObject in keep }) return
        val kept = ArrayList<PDAnnotation>()
        var content: PDPageContentStream? = null
        try {
            for (annotation in annotations) {
                if (annotation is PDAnnotationLink || annotation.cosObject in keep) {
                    kept += annotation
                    continue
                }
                // Hidden ones aren't seen, so they aren't drawn. A popup is only the window of a
                // comment, which goes with the comment.
                if (annotation.isHidden || annotation.isNoView || annotation.isInvisible || annotation is PDAnnotationPopup) continue
                val appearance = appearanceOf(doc, annotation) ?: continue
                val stream = content ?: PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).also { content = it }
                draw(stream, annotation, appearance)
            }
        } finally {
            content?.close()
        }
        page.annotations = kept
    }

    /**
     * Draws into [page]'s content the annotations seen on it (form fields, comments, stamps; not
     * links) that overlap any of [areas], each a rectangle in the page's own coordinates (left,
     * bottom, right, top), and takes them off the page. What Annotate and Sign PDF then add there
     * goes on top of them, as their previews show it: viewers draw annotations over the page, but
     * the previews have every annotation drawn into its page, since Android's renderer leaves them
     * out. A form field drawn in this way can't be filled in there any more. Its widgets on other
     * pages are left as they are, and so are fields whose text can't be drawn.
     */
    fun bakeUnder(doc: PDDocument, page: PDPage, areas: List<FloatArray>, check: () -> Unit) {
        val annotations = PageAnnotations.of(page)
        val under = annotations.filter { annotation ->
            annotation !is PDAnnotationLink && annotation !is PDAnnotationPopup && shown(annotation) &&
                PageAnnotations.rectangleOf(annotation)?.let { rect -> areas.any { overlaps(rect, it) } } == true
        }
        if (under.isEmpty()) return
        check()
        // The field each widget belongs to: it is drawn as the preview draws it, then taken off it.
        val form = doc.documentCatalog.getAcroForm(null)
        val owners = IdentityHashMap<COSDictionary, PDTerminalField>()
        if (form != null) for (field in PageAnnotations.fieldsOf(form)) if (field is PDTerminalField) field.widgets.forEach { owners[it.cosObject] = field }
        val seen = identitySet<COSDictionary>()
        val fields = under.mapNotNull { owners[it.cosObject] }.filter { seen.add(it.cosObject) }
        val undrawn = identitySet<COSDictionary>()
        if (form != null && fields.isNotEmpty()) redrawFields(doc, form, fields, check).mapTo(undrawn) { it.cosObject }
        val baked = identitySet<COSDictionary>()
        under.filter { annotation -> owners[annotation.cosObject]?.let { it.cosObject in undrawn } != true }.mapTo(baked) { it.cosObject }
        if (baked.isEmpty()) return

        val kept = ArrayList<PDAnnotation>()
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { content ->
            for (annotation in annotations) {
                when {
                    annotation.cosObject in baked -> appearanceOf(doc, annotation)?.let { draw(content, annotation, it) }
                    // A comment's popup window goes with it.
                    annotation is PDAnnotationPopup && (annotation.cosObject.getDictionaryObject(COSName.PARENT) as? COSDictionary)?.let { it in baked } == true -> Unit
                    else -> kept += annotation
                }
            }
        }
        page.annotations = kept
        if (form != null) {
            for (widget in baked) owners[widget]?.let { field -> detach(form, field, widget) }
        }
    }

    /** Takes [widget] off [field], and the field off the form once it has no widget left, as PDFBox's flatten does. */
    private fun detach(form: PDAcroForm, field: PDTerminalField, widget: COSDictionary) {
        if (widget !== field.cosObject) {
            val kids = field.cosObject.getDictionaryObject(COSName.KIDS) as? COSArray
            kids?.removeObject(widget)
            if (kids != null && kids.size() > 0) return
        }
        val siblings = field.parent?.cosObject?.getDictionaryObject(COSName.KIDS) ?: form.cosObject.getDictionaryObject(COSName.FIELDS)
        (siblings as? COSArray)?.removeObject(field.cosObject)
    }

    private fun overlaps(rect: PDRectangle, area: FloatArray) =
        rect.lowerLeftX < area[2] && area[0] < rect.upperRightX && rect.lowerLeftY < area[3] && area[1] < rect.upperRightY

    /**
     * The page's own coordinates (left, bottom, right, top) of what the rectangle at ([x], [y]),
     * [width] by [height], covers once [m] (a, b, c, d, e, f, as for a PDF `cm` operator) takes it there.
     */
    fun pageArea(m: FloatArray, x: Float, y: Float, width: Float, height: Float): FloatArray {
        val corners = listOf(x to y, x + width to y, x to y + height, x + width to y + height)
        val xs = corners.map { (cx, cy) -> m[0] * cx + m[2] * cy + m[4] }
        val ys = corners.map { (cx, cy) -> m[1] * cx + m[3] * cy + m[5] }
        return floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
    }

    /**
     * What [annotation] looks like; made by PDFBox for the kinds it can draw when the PDF has none.
     * Null when it has none to draw: no look, one without room, or one that can't be placed on the
     * page because the annotation's rectangle or the look's box or matrix can't be read (see
     * [placement]): such an annotation alone is passed over, and costs the page no other.
     */
    internal fun appearanceOf(doc: PDDocument, annotation: PDAnnotation): PDAppearanceStream? {
        var appearance = PageAnnotations.lookOf(annotation)
        if (appearance == null) {
            val form = doc.documentCatalog.getAcroForm(null)
            val note = annotation.subtype == PDAnnotationMarkup.SUB_TYPE_FREETEXT
            // A text note set in a font PDFBox can't write in (its own /DA, or the form's when it
            // has none) is drawn without what it says: its box and border, as it came out while
            // PDFBox couldn't open such a font (see CjkFormFonts).
            val says = annotation.cosObject.getItem(COSName.CONTENTS)
            val unwritable = form != null && says != null && note &&
                CjkFormFonts.names(form, annotation.cosObject.getDictionaryObject(COSName.DA) ?: form.cosObject.getDictionaryObject(COSName.DA))
            if (unwritable) annotation.cosObject.removeItem(COSName.CONTENTS)
            // PDFBox redraws the whole form when it draws a text note, if the form asks for it. No
            // other look it makes reads the form, so the fields aren't gone through again for each
            // widget or comment without a look.
            val asked = note && CjkFormFonts.silence(doc)
            try {
                annotation.constructAppearances(doc)
            } catch (_: IOException) {
            } catch (_: RuntimeException) {
            } finally {
                if (asked) form?.needAppearances = true
                if (unwritable) annotation.cosObject.setItem(COSName.CONTENTS, says)
            }
            appearance = PageAnnotations.lookOf(annotation)
        }
        return appearance?.takeIf { placement(annotation, it) != null }
    }

    /**
     * The a, b, c, d, e, f to concatenate before drawing [look], [annotation]'s appearance, so that
     * it fills the annotation's rectangle (see [AppearancePlacement]); null when it can't be drawn
     * there: the annotation has no rectangle PDFBox can read, the look's box can't be read or has no
     * width or height, or its matrix or the numbers of any of them make the placement no number.
     */
    private fun placement(annotation: PDAnnotation, look: PDAppearanceStream): FloatArray? {
        val rect = PageAnnotations.rectangleOf(annotation) ?: return null
        val box = PageAnnotations.boxOf(look) ?: return null
        if (box.width <= 0f || box.height <= 0f) return null
        val form = try { look.matrix } catch (_: RuntimeException) { return null }
        val m = AppearancePlacement.matrix(
            floatArrayOf(rect.lowerLeftX, rect.lowerLeftY, rect.upperRightX, rect.upperRightY),
            floatArrayOf(box.lowerLeftX, box.lowerLeftY, box.upperRightX, box.upperRightY),
            floatArrayOf(form.scaleX, form.shearY, form.shearX, form.scaleY, form.translateX, form.translateY),
        )
        return m.takeIf { numbers -> numbers.all { it.isFinite() } }
    }

    /**
     * Whether [widget] has a look PDFBox can't fit to its rectangle when it flattens the widget's
     * field, and fails for the whole PDF: a look [placement] can't place, or one whose box has no
     * width or height once the look's matrix has turned it (PDFBox divides by them). Such a look
     * shows nothing in a viewer either.
     */
    private fun unplaced(widget: PDAnnotationWidget): Boolean {
        val look = PageAnnotations.lookOf(widget) ?: return false
        if (placement(widget, look) == null) return true
        val box = PageAnnotations.boxOf(look) ?: return true
        val form = try { look.matrix } catch (_: RuntimeException) { return true }
        val corners = listOf(box.lowerLeftX to box.lowerLeftY, box.upperRightX to box.lowerLeftY, box.lowerLeftX to box.upperRightY, box.upperRightX to box.upperRightY)
        val xs = corners.map { (x, y) -> form.scaleX * x + form.shearX * y + form.translateX }
        val ys = corners.map { (x, y) -> form.shearY * x + form.scaleY * y + form.translateY }
        val width = xs.max() - xs.min()
        val height = ys.max() - ys.min()
        return !(width.isFinite() && width > 0f && height.isFinite() && height > 0f)
    }

    /** Draws [appearance], what [appearanceOf] gave for [annotation], into [content] where the annotation is. */
    internal fun draw(content: PDPageContentStream, annotation: PDAnnotation, appearance: PDAppearanceStream) {
        // Before anything is written: what can't be placed is left out, not half drawn.
        val m = placement(annotation, appearance) ?: return
        content.saveGraphicsState()
        // A comment's own opacity (/CA) applies to its whole appearance.
        val opacity = annotation.cosObject.getFloat(COSName.CA, 1f)
        if (opacity in 0f..0.999f) {
            content.setGraphicsStateParameters(PDExtendedGraphicsState().apply {
                strokingAlphaConstant = opacity
                nonStrokingAlphaConstant = opacity
            })
        }
        content.transform(Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
        content.drawForm(appearance)
        content.restoreGraphicsState()
    }
}
