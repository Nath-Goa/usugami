package io.github.nath_goa.usugami.data.tools

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDButton
import io.github.nath_goa.usugami.core.form.ButtonGroup
import io.github.nath_goa.usugami.core.form.ButtonWidget
import io.github.nath_goa.usugami.core.form.ChoiceKind
import io.github.nath_goa.usugami.core.form.FieldRules
import io.github.nath_goa.usugami.core.form.FormAnswer

/**
 * Check boxes and radio buttons, read and written as the PDF's own dictionaries. PDFBox's setters
 * are not used: with export texts (/Opt) that are numbers its redrawing picks another button, it
 * turns on every widget that shares a state name, and it can't take a look that is a single stream.
 * [ButtonGroup] decides what goes on.
 */
internal object FormButtons {
    private const val OFF = "Off"

    /** [field]'s buttons; null for a push button or a field without widgets. */
    fun groupOf(field: PDButton): ButtonGroup? {
        val flags = field.flags()
        if (flags and FieldRules.PUSH_BUTTON != 0) return null
        val widgets = field.widgets.map { widget ->
            val cos = widget.cosObject
            ButtonWidget(
                states = statesOf(cos),
                shown = cos.getCOSName(COSName.AS)?.name,
                // A widget that is the field itself has the field's /TU, which names the field.
                tip = if (cos === field.cosObject) null else cos.getString(COSName.TU),
            )
        }
        val options = field.attribute(COSName.OPT) as? COSArray
        val exports = options?.takeIf { it.size() == widgets.size }
            ?.let { array -> widgets.indices.map { (array.getObject(it) as? COSString)?.string } }
        val value = when (val v = field.attribute(COSName.V)) {
            is COSName -> v.name
            is COSString -> v.string
            else -> null
        }
        return ButtonGroup.read(
            if (flags and FieldRules.RADIO != 0) ChoiceKind.RADIO else ChoiceKind.CHECK,
            widgets, exports, value,
            unison = flags and FieldRules.RADIOS_IN_UNISON != 0,
            mustStay = flags and FieldRules.NO_TOGGLE_TO_OFF != 0,
        )
    }

    /** Sets [field], read as [group], to [answer]: its /V and every widget's /AS. */
    fun write(doc: PDDocument, field: PDButton, group: ButtonGroup, answer: FormAnswer.Picked) {
        val radio = field.flags() and FieldRules.RADIO != 0
        val shown = group.shown(answer)
        field.cosObject.setName(COSName.V, group.value(answer))
        field.widgets.forEachIndexed { i, widget ->
            addMissingLooks(doc, widget.cosObject, group.onName(i), radio)
            widget.cosObject.setName(COSName.AS, shown[i])
        }
    }

    /**
     * Makes each widget of [field] show what the field's value says, for a form that asks viewers to
     * draw its fields. Only a state the widget has a look for goes on; /V and the looks stay as they
     * are, but for a ticked widget with no normal look at all, which gets one: viewers drew it because
     * the form asked them to, and the form no longer does.
     */
    fun settle(doc: PDDocument, field: PDButton) {
        val group = groupOf(field) ?: return
        val shown = group.shown(group.original)
        val radio = field.flags() and FieldRules.RADIO != 0
        field.widgets.forEachIndexed { i, widget ->
            val appearance = widget.cosObject.getDictionaryObject(COSName.AP) as? COSDictionary
            if (shown[i] != OFF && appearance?.getDictionaryObject(COSName.N) == null) {
                addMissingLooks(doc, widget.cosObject, shown[i], radio)
            }
            val state = shown[i].takeIf { it in statesOf(widget.cosObject) } ?: OFF
            widget.cosObject.setName(COSName.AS, state)
        }
    }

    /** The normal looks by state name. A single stream (a dictionary too, to PDFBox) has no states. */
    private fun normalLooks(widget: COSDictionary): COSDictionary? {
        val appearance = widget.getDictionaryObject(COSName.AP) as? COSDictionary ?: return null
        return (appearance.getDictionaryObject(COSName.N) as? COSDictionary)?.takeUnless { it is COSStream }
    }

    private fun statesOf(widget: COSDictionary): List<String> =
        normalLooks(widget)?.keySet().orEmpty().map { it.name }.filter { it.isNotEmpty() && it != OFF }

    /**
     * Keeps the PDF's own marks: only a widget with no look for [on] gets one, and then one for Off if
     * it lacks that too. No Off look is added otherwise, as a PDF may leave a button that is off empty.
     */
    private fun addMissingLooks(doc: PDDocument, widget: COSDictionary, on: String, radio: Boolean) {
        val normal = normalLooks(widget)
        if (normal?.getDictionaryObject(COSName.getPDFName(on)) is COSStream) return
        // Copies: the dictionaries may be shared with other widgets.
        val states = normal?.let { COSDictionary(it) } ?: COSDictionary()
        for (name in listOf(OFF, on)) {
            val key = COSName.getPDFName(name)
            if (states.getDictionaryObject(key) is COSStream) continue
            states.setItem(key, look(doc, radio, name == on))
        }
        val appearance = (widget.getDictionaryObject(COSName.AP) as? COSDictionary)?.let { COSDictionary(it) } ?: COSDictionary()
        appearance.setItem(COSName.N, states)
        widget.setItem(COSName.AP, appearance)
    }

    /** A check box: a square, ticked when [on]. A radio button: a ring, with a dot when [on]. */
    private fun look(doc: PDDocument, radio: Boolean, on: Boolean): PDAppearanceStream {
        val look = PDAppearanceStream(doc).apply { bBox = PDRectangle(16f, 16f); resources = PDResources() }
        PDPageContentStream(doc, look).use { out ->
            if (radio) {
                out.circle(8f, 8f, 7.5f)
                out.stroke()
                if (on) {
                    out.circle(8f, 8f, 4f)
                    out.fill()
                }
            } else {
                out.addRect(0.5f, 0.5f, 15f, 15f)
                out.stroke()
                if (on) {
                    out.setLineWidth(2f)
                    out.moveTo(3f, 8f)
                    out.lineTo(7f, 4f)
                    out.lineTo(13f, 12f)
                    out.stroke()
                }
            }
        }
        return look
    }

    /** A circle as four Bezier curves; PDF has no operator for one. */
    private fun PDPageContentStream.circle(x: Float, y: Float, radius: Float) {
        val arm = 0.5523f * radius
        moveTo(x + radius, y)
        curveTo(x + radius, y + arm, x + arm, y + radius, x, y + radius)
        curveTo(x - arm, y + radius, x - radius, y + arm, x - radius, y)
        curveTo(x - radius, y - arm, x - arm, y - radius, x, y - radius)
        curveTo(x + arm, y - radius, x + radius, y - arm, x + radius, y)
        closePath()
    }
}
