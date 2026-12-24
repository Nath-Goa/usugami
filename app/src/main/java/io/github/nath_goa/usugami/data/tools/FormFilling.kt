package io.github.nath_goa.usugami.data.tools

import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import io.github.nath_goa.usugami.core.InfoText
import io.github.nath_goa.usugami.core.form.ChoiceList
import io.github.nath_goa.usugami.core.form.FieldRules
import io.github.nath_goa.usugami.core.form.FormAnswer
import io.github.nath_goa.usugami.core.form.FormEntry
import io.github.nath_goa.usugami.core.page.PageFrame
import io.github.nath_goa.usugami.data.files.PdfFile
import java.io.IOException
import java.util.IdentityHashMap
import java.util.concurrent.CancellationException

/**
 * One place a field is shown. Fractions of the cropped, turned page, from its top left. A check box
 * or radio button stands for one [option] of its field.
 */
internal class FormBox(val page: Int, val left: Float, val top: Float, val right: Float, val bottom: Float, val option: Int? = null)

/** One answer can be shown in several places. [entry] says what the field takes. */
internal class FormField(
    val id: Int,
    val label: String,
    val boxes: List<FormBox>,
    val entry: FormEntry,
    val original: FormAnswer,
)

/** [leftOut] counts the fields the pages show that can't be filled in. */
internal class FormDetails(
    val inputId: Long,
    val fields: List<FormField>,
    val leftOut: Int = 0,
    val signed: Boolean = false,
    val xfa: Boolean = false,
)

/** Use the original, never the preview copy in which fields may have been drawn into the page. */
internal fun PdfToolsEngine.formDetails(input: PdfInput, marks: PageMark, check: () -> Unit = {}): FormDetails =
    load(input.file, input.password).use { doc ->
        val form = doc.documentCatalog.getAcroForm(null)
        // With both kinds of form, a viewer might show the unchanged XFA values in place of our changes.
        if (form?.hasXFA() == true) return@use FormDetails(input.id, emptyList(), xfa = true)
        // A page can show widgets though there is no form; they are counted as left out.
        val walk = walkForm(doc, form?.let(PageAnnotations::fieldsOf).orEmpty(), check)
        FormDetails(input.id, walk.fields, walk.leftOut, signed = marks.isSigned(doc, input.file))
    }

/** The fields to fill in, and how many others there are. */
private class Walk(val fields: List<FormField>, val leftOut: Int)

/**
 * The same walk when reading and when saving. A field's number in the tree identifies it, even if
 * two have the same name. Use the pages' lists of annotations, since the widget's /P is optional.
 */
private fun walkForm(doc: PDDocument, fields: List<PDField>, check: () -> Unit): Walk {
    // The widgets there are to see, and those of them that can be tapped.
    val visible = IdentityHashMap<COSDictionary, FormBox>()
    val usable = IdentityHashMap<COSDictionary, FormBox>()
    for ((index, page) in doc.pages.withIndex()) {
        check()
        val frame = page.frame()
        for (widget in PageAnnotations.of(page)) {
            if (widget !is PDAnnotationWidget || widget.isHidden || widget.isInvisible || widget.isNoView) continue
            val rect = PageAnnotations.rectangleOf(widget) ?: continue
            val box = boxOn(frame, index, rect) ?: continue
            visible[widget.cosObject] = box
            if (!widget.isReadOnly) usable[widget.cosObject] = box
        }
    }
    val owned = identitySet<COSDictionary>()
    val seen = HashSet<Int>()
    val room = OptionRoom()
    val offered = fields.mapIndexedNotNull { id, field ->
        check()
        if (field !is PDTerminalField) return@mapIndexedNotNull null
        try {
            for (widget in field.widgets) {
                owned += widget.cosObject
                if (widget.cosObject in visible) seen += id
            }
            fieldToFill(id, field, usable, room)
        } catch (_: RuntimeException) {
            // A broken field need not keep the user from filling the others.
            null
        }
    }
    val ownerless = identitySet<COSDictionary>()
    for (widget in visible.keys) if (widget !in owned) ownerless += ownerOf(widget)
    return Walk(offered, FieldRules.leftOut(seen, offered.mapTo(HashSet()) { it.id }, ownerless.size))
}

/** How many more options of drop-downs and list boxes the walk reads: the limit is for a form in all, in field order. */
private class OptionRoom(var left: Int = ChoiceList.MAX_OPTIONS)

/** [field] as one to fill in, shown where its widgets are [usable]; null when it can't be. */
private fun fieldToFill(id: Int, field: PDTerminalField, usable: Map<COSDictionary, FormBox>, room: OptionRoom): FormField? {
    // PDFBox picks a field's class from its own flags only: what a field is goes by the inherited ones.
    val flags = field.flags()
    val type = when (field) {
        is PDTextField -> FieldRules.Type.TEXT
        is PDButton -> FieldRules.Type.BUTTON
        is PDChoice -> FieldRules.Type.CHOICE
        is PDSignatureField -> FieldRules.Type.SIGNATURE
        else -> FieldRules.Type.OTHER
    }
    if (!FieldRules.canFill(type, flags)) return null
    fun boxes(option: (Int) -> Int?) = field.widgets.mapIndexedNotNull { i, widget ->
        usable[widget.cosObject]?.let { FormBox(it.page, it.left, it.top, it.right, it.bottom, option(i)) }
    }
    fun named(boxes: List<FormBox>, entry: FormEntry, original: FormAnswer): FormField? {
        if (boxes.isEmpty()) return null
        val label = InfoText.cut(InfoText.clean(field.alternateFieldName?.takeIf { it.isNotBlank() } ?: field.partialName.orEmpty()), 200)
        return FormField(id, label, boxes, entry, original)
    }
    return when (field) {
        is PDTextField -> {
            val limit = field.inherited(COSName.MAX_LEN).takeIf { it > 0 } ?: Int.MAX_VALUE
            val entry = FormEntry.Words(multiline = flags and FieldRules.MULTILINE != 0, limit = limit)
            named(boxes { null }, entry, FormAnswer.Words(field.value))
        }
        is PDButton -> FormButtons.groupOf(field)?.let { group -> named(boxes(group::optionOf), group.entry, group.original) }
        is PDChoice -> {
            val boxes = boxes { null }
            val entries = if (boxes.isEmpty()) 0 else FormLists.entries(field)
            if (boxes.isEmpty() || entries > room.left) return null
            // Taken before reading, so a field that fails to read still counts.
            room.left -= entries
            FormLists.listOf(field, entries)?.let { list -> named(boxes, list.entry, list.original) }
        }
        else -> null
    }
}

/** What an ownerless [widget] is counted as part of: the nearest dictionary with a name, or itself. */
private fun ownerOf(widget: COSDictionary): COSDictionary =
    generateSequence(widget) { it.getDictionaryObject(COSName.PARENT) as? COSDictionary }
        // At most 32 steps up: a damaged PDF's parents can lead round in a circle.
        .take(33).firstOrNull { it.containsKey(COSName.T) } ?: widget

private fun boxOn(frame: PageFrame, page: Int, rect: PDRectangle): FormBox? {
    val (x1, y1) = frame.toShown(rect.lowerLeftX, rect.lowerLeftY)
    val (x2, y2) = frame.toShown(rect.upperRightX, rect.upperRightY)
    val left = (minOf(x1, x2) / frame.shownWidth).coerceAtLeast(0f)
    val right = (maxOf(x1, x2) / frame.shownWidth).coerceAtMost(1f)
    val top = (1 - maxOf(y1, y2) / frame.shownHeight).coerceAtLeast(0f)
    val bottom = (1 - minOf(y1, y2) / frame.shownHeight).coerceAtMost(1f)
    return if (left < right && top < bottom) FormBox(page, left, top, right, bottom) else null
}

internal fun PdfToolsEngine.fillForm(
    input: PdfInput,
    changes: Map<Int, FormAnswer>,
    fileName: String,
    check: () -> Unit = {},
): PdfFile =
    edit(input, fileName, "Filled", check) { doc ->
        val form = requireNotNull(doc.documentCatalog.getAcroForm(null))
        require(!form.hasXFA() && changes.isNotEmpty())
        val fields = PageAnnotations.fieldsOf(form)
        val editable = walkForm(doc, fields, check).fields.associateBy { it.id }
        // The text fields and drop-downs to draw again, and the list boxes, by their numbers.
        val changed = ArrayList<Int>()
        val lists = HashMap<Int, Picks>()
        for ((id, answer) in changes) {
            check()
            val item = requireNotNull(editable[id])
            if (answer == item.original) continue
            require(item.entry.accepts(answer))
            when (val field = fields[id]) {
                is PDButton ->
                    FormButtons.write(doc, field, requireNotNull(FormButtons.groupOf(field)), answer as FormAnswer.Picked)
                is PDTextField -> {
                    field.keepFlags()
                    field.cosObject.setString(COSName.V, (answer as FormAnswer.Words).text)
                    // A stale rich-text value takes precedence over /V in some viewers.
                    field.cosObject.removeItem(COSName.RV)
                    if (field.isRichText) field.isRichText = false
                    // PDFBox draws in place. An old appearance can be shared with a different field.
                    field.widgets.forEach { it.cosObject.removeItem(COSName.AP) }
                    changed += id
                }
                is PDChoice -> {
                    val list = requireNotNull(FormLists.listOf(field, ChoiceList.MAX_OPTIONS))
                    field.keepFlags()
                    FormLists.write(field, list, answer)
                    field.widgets.forEach { it.cosObject.removeItem(COSName.AP) }
                    if (field.isDropDown()) changed += id else lists[id] = Picks(list, (answer as FormAnswer.Picked).options)
                }
            }
        }
        // A viewer is about to be told the looks are up to date: the drop-downs drawn again then need
        // their inherited flags too, or PDFBox would take them for list boxes.
        if (form.needAppearances) fields.forEach { if (it is PDChoice && it.isDropDown()) it.keepFlags() }
        // Read again: PDFBox picks a field's class from the flags it holds itself. The numbers stay.
        drawValues(doc, form, PageAnnotations.fieldsOf(form), changed, lists, check)
    }

/** A changed list box, as it was read, and the rows now picked. */
private class Picks(val list: ChoiceList, val picked: List<Int>)

private fun PDField.keepFlags() {
    if (!cosObject.containsKey(COSName.FF)) cosObject.setInt(COSName.FF, flags())
}

private fun PDChoice.isDropDown(): Boolean = flags() and FieldRules.COMBO != 0

private fun PDTextField.privateText(): Boolean = flags() and (FieldRules.PASSWORD or FieldRules.FILE_SELECT) != 0

/**
 * A viewer asked to build appearances itself can discard the text we drew in a fallback font.
 * Honour an existing request here, including the other fields it covers, before clearing the flag.
 * Keep the value as Unicode in /V and put the drawing in the widget, never on the page itself.
 * [changed] are the numbers of the text fields and drop-downs given a new value, and [lists] the list
 * boxes given one, which PDFBox never draws.
 */
private fun drawValues(
    doc: PDDocument,
    form: PDAcroForm,
    fields: List<PDField>,
    changed: List<Int>,
    lists: Map<Int, Picks>,
    check: () -> Unit,
) {
    val all = form.needAppearances
    val edited = changed.map { fields[it] as PDTerminalField }
    val refresh = if (all) fields.filter {
        it is PDButton || it is PDTextField && !it.privateText() || it is PDChoice && it.isDropDown()
    } else edited
    val fallback = Flattening.redrawFields(doc, form, refresh, check).toMutableList()
    for (field in edited) {
        if (field !in fallback && field.widgets.any { PageAnnotations.rectangleOf(it) != null && PageAnnotations.lookOf(it) == null }) {
            fallback += field
        }
    }
    val drawn = FieldValues.drawn(doc, fallback, check, turned = true)
    for (field in fallback) {
        check()
        val new = field in edited
        // A field emptied has nothing to write, but keeps its background and border.
        val blank = new && FieldValues.shownText(field).isNullOrBlank()
        for (widget in field.widgets) {
            if (PageAnnotations.rectangleOf(widget) == null) continue
            val value = drawn[widget.cosObject]
            if (value == null && !blank) {
                if (new) throw WatermarkFontMissing()
                continue
            }
            val look = FieldValues.look(doc, widget) ?: continue
            PDPageContentStream(doc, look).use { content ->
                FieldValues.frame(content, widget, look.bBox)
                if (value != null) FieldValues.draw(content, look.bBox, value)
            }
            widget.appearance = PDAppearanceDictionary().apply { setNormalAppearance(look) }
        }
    }
    for ((id, picks) in lists) {
        check()
        FormLists.draw(doc, fields[id] as PDChoice, picks.list, picks.picked, check)
    }
    if (all) {
        redrawLists(doc, fields, lists.keys, check)
        form.needAppearances = false
    }
}

/** Draws the list boxes not filled in here, as their form asked. One that can't be drawn keeps its look. */
private fun redrawLists(doc: PDDocument, fields: List<PDField>, done: Set<Int>, check: () -> Unit) {
    var room = ChoiceList.MAX_OPTIONS
    fields.forEachIndexed { id, field ->
        check()
        if (field !is PDChoice || id in done) return@forEachIndexed
        try {
            if (field.isDropDown()) return@forEachIndexed
            val entries = FormLists.entries(field)
            if (entries > room) return@forEachIndexed
            room -= entries
            val list = FormLists.listOf(field, entries) ?: return@forEachIndexed
            FormLists.draw(doc, field, list, (list.original as? FormAnswer.Picked)?.options.orEmpty(), check)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            // It keeps what it has.
        } catch (_: RuntimeException) {
        }
    }
}
