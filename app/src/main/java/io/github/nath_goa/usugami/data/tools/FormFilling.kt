package io.github.nath_goa.usugami.data.tools

import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import io.github.nath_goa.usugami.core.InfoText
import io.github.nath_goa.usugami.core.page.PageFrame
import io.github.nath_goa.usugami.data.files.PdfFile
import java.util.IdentityHashMap

/** One place a field is shown. Fractions of the cropped, turned page, from its top left. */
internal class FormBox(val page: Int, val left: Float, val top: Float, val right: Float, val bottom: Float)

/** One value can be shown in several places. Only a check box has an [on] state (empty means off). */
internal class FormField(
    val id: Int,
    val label: String,
    val original: String,
    val boxes: List<FormBox>,
    val on: String? = null,
    val multiline: Boolean = false,
    val limit: Int = Int.MAX_VALUE,
) {
    fun typed(text: String): String {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').replace("\u0000", "")
        val value = if (multiline) lines else lines.replace('\n', ' ')
        return if (value.codePointCount(0, value.length) <= limit) value else value.substring(0, value.offsetByCodePoints(0, limit))
    }
}

internal class FormDetails(
    val inputId: Long,
    val fields: List<FormField>,
    val signed: Boolean = false,
    val xfa: Boolean = false,
)

/** Use the original, never the preview copy in which fields may have been drawn into the page. */
internal fun PdfToolsEngine.formDetails(input: PdfInput, marks: PageMark, check: () -> Unit = {}): FormDetails =
    load(input.file, input.password).use { doc ->
        val form = doc.documentCatalog.getAcroForm(null) ?: return@use FormDetails(input.id, emptyList())
        // With both kinds of form, a viewer might show the unchanged XFA values in place of our changes.
        if (form.hasXFA()) return@use FormDetails(input.id, emptyList(), xfa = true)
        val fields = editableFields(doc, PageAnnotations.fieldsOf(form), check)
        FormDetails(input.id, fields, signed = marks.isSigned(doc, input.file))
    }

/**
 * The same walk when reading and when saving. A field's number in the tree identifies it, even if
 * two have the same name. Use the pages' lists of annotations, since the widget's /P is optional.
 */
private fun editableFields(doc: PDDocument, fields: List<PDField>, check: () -> Unit): List<FormField> {
    val places = IdentityHashMap<COSDictionary, FormBox>()
    for ((index, page) in doc.pages.withIndex()) {
        check()
        val frame = page.frame()
        for (widget in PageAnnotations.of(page)) {
            if (widget !is PDAnnotationWidget || widget.isHidden || widget.isInvisible || widget.isNoView || widget.isReadOnly) continue
            val rect = PageAnnotations.rectangleOf(widget) ?: continue
            places[widget.cosObject] = boxOn(frame, index, rect) ?: continue
        }
    }
    return fields.mapIndexedNotNull { id, field ->
        check()
        try {
            if (field !is PDTextField && field !is PDCheckBox) return@mapIndexedNotNull null
            if (field.flags() and READ_ONLY != 0) return@mapIndexedNotNull null
            val boxes = field.widgets.mapNotNull { places[it.cosObject] }
            if (boxes.isEmpty()) return@mapIndexedNotNull null
            val label = InfoText.cut(InfoText.clean(field.alternateFieldName?.takeIf { it.isNotBlank() } ?: field.partialName.orEmpty()), 200)
            when (field) {
                is PDTextField -> if (field.privateText()) null else {
                    val limit = field.inherited(COSName.MAX_LEN).takeIf { it > 0 } ?: Int.MAX_VALUE
                    FormField(id, label, field.value, boxes, multiline = field.flags() and MULTILINE != 0, limit = limit)
                }
                is PDCheckBox -> {
                    // /Opt can be export text. /V and /AS must name a state in /AP/N.
                    val states = field.widgets.flatMap { widget ->
                        widget.cosObject.getCOSDictionary(COSName.AP)?.getCOSDictionary(COSName.N)
                            ?.keySet().orEmpty().map { it.name }
                    }.filter { it.isNotEmpty() && it != OFF }.distinct()
                    if (states.size > 1) return@mapIndexedNotNull null
                    val current = field.cosObject.getNameAsString(COSName.V)
                        ?: field.widgets.firstNotNullOfOrNull { it.appearanceState?.name }
                    val on = states.firstOrNull() ?: current?.takeUnless { it == OFF } ?: "Yes"
                    FormField(id, label, if (current == on) on else "", boxes, on = on)
                }
                else -> null
            }
        } catch (_: RuntimeException) {
            // A broken field need not keep the user from filling the others.
            null
        }
    }
}

private fun boxOn(frame: PageFrame, page: Int, rect: PDRectangle): FormBox? {
    val (x1, y1) = frame.toShown(rect.lowerLeftX, rect.lowerLeftY)
    val (x2, y2) = frame.toShown(rect.upperRightX, rect.upperRightY)
    val left = (minOf(x1, x2) / frame.shownWidth).coerceAtLeast(0f)
    val right = (maxOf(x1, x2) / frame.shownWidth).coerceAtMost(1f)
    val top = (1 - maxOf(y1, y2) / frame.shownHeight).coerceAtLeast(0f)
    val bottom = (1 - minOf(y1, y2) / frame.shownHeight).coerceAtMost(1f)
    return if (left < right && top < bottom) FormBox(page, left, top, right, bottom) else null
}

internal fun PdfToolsEngine.fillForm(input: PdfInput, changes: Map<Int, String>, fileName: String, check: () -> Unit = {}): PdfFile =
    edit(input, fileName, "Filled", check) { doc ->
        val form = requireNotNull(doc.documentCatalog.getAcroForm(null))
        require(!form.hasXFA() && changes.isNotEmpty())
        val fields = PageAnnotations.fieldsOf(form)
        val editable = editableFields(doc, fields, check).associateBy { it.id }
        val changed = ArrayList<PDTextField>()
        for ((id, value) in changes) {
            check()
            val item = requireNotNull(editable[id])
            when (val field = fields[id]) {
                is PDCheckBox -> {
                    require(value.isEmpty() || value == item.on)
                    val state = value.ifEmpty { OFF }
                    field.cosObject.setName(COSName.V, state)
                    for (widget in field.widgets) setCheck(doc, widget, state, requireNotNull(item.on))
                }
                is PDTextField -> {
                    require(item.typed(value) == value)
                    if (!field.cosObject.containsKey(COSName.FF)) field.fieldFlags = field.flags()
                    field.cosObject.setString(COSName.V, value)
                    // A stale rich-text value takes precedence over /V in some viewers.
                    field.cosObject.removeItem(COSName.RV)
                    if (field.isRichText) field.isRichText = false
                    // PDFBox draws in place. An old appearance can be shared with a different field.
                    field.widgets.forEach { it.cosObject.removeItem(COSName.AP) }
                    changed += field
                }
            }
        }
        drawValues(doc, form, fields, changed, check)
    }

/** Preserve the PDF's own marks. For a box supplied with no appearances, give it both states. */
private fun setCheck(doc: PDDocument, widget: PDAnnotationWidget, state: String, on: String) {
    val old = widget.cosObject.getCOSDictionary(COSName.AP)
    val normal = old?.getCOSDictionary(COSName.N)
    if (normal?.getDictionaryObject(on) == null || normal.getDictionaryObject(OFF) == null) {
        val states = normal?.let { COSDictionary(it) } ?: COSDictionary()
        for (name in listOf(OFF, on)) {
            if (states.getDictionaryObject(name) != null) continue
            val look = PDAppearanceStream(doc).apply { bBox = PDRectangle(16f, 16f); resources = PDResources() }
            PDPageContentStream(doc, look).use { out ->
                out.addRect(0.5f, 0.5f, 15f, 15f)
                out.stroke()
                if (name == on) {
                    out.setLineWidth(2f)
                    out.moveTo(3f, 8f)
                    out.lineTo(7f, 4f)
                    out.lineTo(13f, 12f)
                    out.stroke()
                }
            }
            states.setItem(name, look)
        }
        val appearance = old?.let { COSDictionary(it) } ?: COSDictionary()
        appearance.setItem(COSName.N, states)
        widget.cosObject.setItem(COSName.AP, appearance)
    }
    widget.setAppearanceState(state)
}

private const val OFF = "Off"
private const val READ_ONLY = 1
private const val MULTILINE = 1 shl 12
private const val PASSWORD = 1 shl 13
private const val FILE_SELECT = 1 shl 20

/** PDFBox's individual flag getters only read the field itself. Both /Ff and /MaxLen can be inherited. */
private fun PDField.inherited(key: COSName): Int =
    generateSequence(this) { it.parent }.firstOrNull { it.cosObject.containsKey(key) }?.cosObject?.getInt(key, 0) ?: 0

private fun PDField.flags(): Int = inherited(COSName.FF)
private fun PDTextField.privateText(): Boolean = flags() and (PASSWORD or FILE_SELECT) != 0

/**
 * A viewer asked to build appearances itself can discard the text we drew in a fallback font.
 * Honour an existing request here, including the other fields it covers, before clearing the flag.
 * Keep the value as Unicode in /V and put the drawing in the widget, never on the page itself.
 */
private fun drawValues(doc: PDDocument, form: PDAcroForm, fields: List<PDField>, changed: List<PDTextField>, check: () -> Unit) {
    val refresh = if (form.needAppearances) fields.filter {
        it is PDChoice || it is PDTextField && !it.privateText()
    } else changed
    val fallback = Flattening.redrawFields(form, refresh, check).toMutableList()
    for (field in changed) {
        if (field.value.isNotBlank() && field !in fallback && field.widgets.any { PageAnnotations.lookOf(it) == null }) fallback += field
    }
    val drawn = FieldValues.drawn(doc, fallback, check)
    for (field in fallback) {
        check()
        for (widget in field.widgets) {
            val rect = PageAnnotations.rectangleOf(widget) ?: continue
            val value = drawn[widget.cosObject]
            if (value == null) {
                if (field in changed && field.valueAsString.isNotBlank()) throw WatermarkFontMissing()
                continue
            }
            val look = PDAppearanceStream(doc).apply { bBox = rect; resources = PDResources() }
            PDPageContentStream(doc, look).use { FieldValues.draw(it, widget, value) }
            widget.appearance = PDAppearanceDictionary().apply { setNormalAppearance(look) }
        }
    }
    if (form.needAppearances) form.needAppearances = false
}
