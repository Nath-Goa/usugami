package io.github.nath_goa.usugami.data.tools

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.util.Matrix
import io.github.nath_goa.usugami.core.InfoText
import io.github.nath_goa.usugami.core.form.ChoiceKind
import io.github.nath_goa.usugami.core.form.ChoiceList
import io.github.nath_goa.usugami.core.form.FieldRules
import io.github.nath_goa.usugami.core.form.FormAnswer
import io.github.nath_goa.usugami.core.form.ListBoxLayout
import io.github.nath_goa.usugami.core.form.ListOption
import io.github.nath_goa.usugami.core.form.WidgetLook

/**
 * Drop-downs and list boxes, read and written as the PDF's own dictionaries. PDFBox's lists of
 * options leave out different entries for values and for names, so they don't stay paired, and its
 * list boxes come out with rows as tall as the box when the font size is 0. [ChoiceList] decides what
 * is picked and written, [ListBoxLayout] which rows show.
 */
internal object FormLists {
    /** The colour behind a picked row of a list. */
    private val HIGHLIGHT = floatArrayOf(153 / 255f, 193 / 255f, 215 / 255f)

    /** Entries in [field]'s own /Opt, readable or not: what reading it costs. */
    fun entries(field: PDChoice): Int = optionArray(field)?.size() ?: 0

    /**
     * [field] as a list to pick from, reading its options only when there are no more than [room];
     * null when there are more, or there is nothing to choose.
     */
    fun listOf(field: PDChoice, room: Int): ChoiceList? {
        if (entries(field) > room) return null
        val flags = field.flags()
        val values = when (val value = field.attribute(COSName.V)) {
            is COSString -> kotlin.collections.listOf(value.string)
            is COSArray -> (0 until value.size()).mapNotNull { (value.getObject(it) as? COSString)?.string }
            else -> emptyList()
        }
        return ChoiceList.read(
            if (flags and FieldRules.COMBO != 0) ChoiceKind.DROP_DOWN else ChoiceKind.LIST,
            optionsOf(field), values, indexesOf(field),
            many = flags and FieldRules.MULTI_SELECT != 0,
            words = flags and FieldRules.EDIT != 0,
        )
    }

    private fun optionArray(field: PDChoice) = field.cosObject.getDictionaryObject(COSName.OPT) as? COSArray

    /** [field]'s options that can be read, each with its place in /Opt. */
    fun optionsOf(field: PDChoice): List<ListOption> {
        val array = optionArray(field) ?: return emptyList()
        val options = ArrayList<ListOption>(array.size())
        for (at in 0 until array.size()) {
            when (val entry = array.getObject(at)) {
                is COSString -> options += ListOption(entry.string, entry.string, at)
                is COSArray -> {
                    val export = if (entry.size() > 0) (entry.getObject(0) as? COSString)?.string else null
                    if (export == null) continue
                    val name = if (entry.size() > 1) (entry.getObject(1) as? COSString)?.string else null
                    options += ListOption(export, name ?: export, at)
                }
            }
        }
        return options
    }

    /** /I; none when it is no list of places, as /V then decides alone. */
    fun indexesOf(field: PDChoice): List<Int> {
        val array = field.cosObject.getDictionaryObject(COSName.I) as? COSArray ?: return emptyList()
        return (0 until array.size()).map { i ->
            val place = (array.getObject(i) as? COSNumber)?.longValue()
            if (place == null || place < 0 || place > Int.MAX_VALUE) return emptyList()
            place.toInt()
        }
    }

    /** /TI, 0 when there is none; -1 for one that is no place in a list. */
    private fun topIndex(field: PDChoice): Int {
        val top = (field.cosObject.getDictionaryObject(COSName.TI) as? COSNumber)?.longValue() ?: return 0
        return if (top < 0 || top > Int.MAX_VALUE) -1 else top.toInt()
    }

    /** Sets [field], read as [list], to [answer]: /V, /I and, for a list box, /TI. Its looks are not touched. */
    fun write(field: PDChoice, list: ChoiceList, answer: FormAnswer) {
        val value = list.write(answer)
        val cos = field.cosObject
        when (value.values.size) {
            0 -> {
                cos.removeItem(COSName.V)
                // Without its own, the field would show a value its parent holds.
                if (field.attribute(COSName.V) != null) cos.setItem(COSName.V, COSArray())
            }
            1 -> cos.setString(COSName.V, value.values[0])
            else -> cos.setItem(COSName.V, COSArray().apply { value.values.forEach { add(COSString(it)) } })
        }
        if (value.indexes.isEmpty()) cos.removeItem(COSName.I)
        else cos.setItem(COSName.I, COSArray().apply { value.indexes.forEach { add(COSInteger.get(it.toLong())) } })
        if (field.flags() and FieldRules.COMBO == 0 && list.options.isNotEmpty()) {
            scroll(field, list, (answer as? FormAnswer.Picked)?.options.orEmpty())
        }
    }

    /** Moves /TI so that the first pick shows, going by the first widget there is room in. */
    private fun scroll(field: PDChoice, list: ChoiceList, picked: List<Int>) {
        val box = field.widgets.firstNotNullOfOrNull(FieldValues::box) ?: return
        val rowHeight = rowHeight(list, ListBoxLayout.fontSize(FieldValues.fontSize(field)))
        val visible = ListBoxLayout.visibleRows(box.second, rowHeight)
        ListBoxLayout.newTop(positions(list), topIndex(field), visible, picked)?.let { field.cosObject.setInt(COSName.TI, it) }
    }

    private fun positions(list: ChoiceList) = IntArray(list.options.size) { list.options[it].at }

    /** What a row shows: one line, however the PDF wrote the name. */
    private fun label(option: ListOption) = InfoText.cut(InfoText.clean(option.label), PageText.MAX_LENGTH)

    /** A row's height at [size], from the tallest letters of any of the list's names. */
    private fun rowHeight(list: ChoiceList, size: Float): Float {
        val (_, height) = PageText.unitSize(list.options.joinToString("\n", transform = ::label))
        return ListBoxLayout.rowHeight(height, list.options.size, size)
    }

    /** One widget's look to make: its box, and the rows from the top one, as one block of text. */
    private class Rows(val look: PDAppearanceStream, val box: PDRectangle, val first: Int, val count: Int, val text: String)

    /**
     * Gives each widget of the list box [field] a look with the rows that fit, those [picked]
     * highlighted. Nothing is changed if it throws: [WatermarkFontMissing] when the phone has no font
     * for a picked row in sight, or can't draw the rows at all.
     */
    fun draw(doc: PDDocument, field: PDChoice, list: ChoiceList, picked: List<Int>, check: () -> Unit) {
        val count = list.options.size
        if (count == 0) return
        val size = ListBoxLayout.fontSize(FieldValues.fontSize(field))
        val rowHeight = rowHeight(list, size)
        val selected = picked.toHashSet()
        // /TI is the field's, so every widget starts at the row that suits the first.
        var top = -1
        val widgets = field.widgets.mapNotNull { widget ->
            check()
            val look = FieldValues.look(doc, widget) ?: return@mapNotNull null
            val box = look.bBox
            val visible = ListBoxLayout.visibleRows(box.height, rowHeight)
            if (top < 0) top = ListBoxLayout.top(count, visible, ListBoxLayout.rowAt(positions(list), topIndex(field)), picked)
            val rows = ListBoxLayout.drawnRows(count, top, visible)
            val text = (top until top + rows).joinToString("\n") { row ->
                val label = label(list.options[row])
                if (PageText.canDraw(label)) {
                    label
                } else {
                    if (row in selected && row - top < visible) throw WatermarkFontMissing()
                    ""
                }
            }
            widget to Rows(look, box, top, rows, text)
        }
        val texts = widgets.map { it.second.text }.filter { it.isNotBlank() }.distinct()
        val forms = if (texts.isEmpty()) emptyList() else FieldValues.forms(doc, texts, check) ?: throw WatermarkFontMissing()
        val drawn = texts.zip(forms).toMap()
        for ((widget, rows) in widgets) {
            val (width, height) = rows.box.width to rows.box.height
            val inset = WidgetLook.contentInset(width, height, FieldValues.borderWidth(widget))
            val form = drawn[rows.text]
            // The text block's own lines can be lower than the estimate: the highlights follow the block.
            val step = if (form == null) rowHeight else ListBoxLayout.rowHeight(PageText.unitSize(rows.text).second, rows.count, size)
            PDPageContentStream(doc, rows.look).use { content ->
                FieldValues.frame(content, widget, rows.box)
                content.saveGraphicsState()
                content.addRect(inset, inset, width - 2 * inset, height - 2 * inset)
                content.clip()
                content.setNonStrokingColor(HIGHLIGHT[0], HIGHLIGHT[1], HIGHLIGHT[2])
                for (i in 0 until rows.count) {
                    if (rows.first + i !in selected) continue
                    content.addRect(inset, ListBoxLayout.rowBottom(height, step, i), width - 2 * inset, step)
                    content.fill()
                }
                if (form != null) {
                    // Android's PDF may leave black, the colour a page starts with, unsaid.
                    content.setNonStrokingColor(0f)
                    val scale = size / PageText.REFERENCE
                    val left = maxOf(FieldValues.ROOM, inset)
                    // The block's top-left corner is PAD in from that of the page it was drawn on.
                    content.transform(
                        Matrix(
                            scale, 0f, 0f, scale,
                            left - scale * PageText.PAD,
                            ListBoxLayout.textTop(height) - scale * (form.bBox.upperRightY - PageText.PAD),
                        )
                    )
                    content.drawForm(form)
                }
                content.restoreGraphicsState()
            }
        }
        for ((widget, rows) in widgets) widget.appearance = PDAppearanceDictionary().apply { setNormalAppearance(rows.look) }
    }
}
