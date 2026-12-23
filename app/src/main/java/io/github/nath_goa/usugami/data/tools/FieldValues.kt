package io.github.nath_goa.usugami.data.tools

import android.graphics.Color
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDVariableText
import com.tom_roush.pdfbox.util.Matrix
import io.github.nath_goa.usugami.core.form.WidgetLook
import io.github.nath_goa.usugami.core.page.TextItem
import java.io.IOException
import java.util.IdentityHashMap
import kotlin.math.min

/**
 * Form field values PDFBox can't draw in the field's own font (Hindi or Polish in a Latin-only
 * font, say), and that have no look of their own or only one their form says is out of date (see
 * [Flattening.redrawFields]), drawn by Android instead, as Annotate draws text ([PageText]), for
 * the copy the previews draw and Redact PDF searches and draws its pictures from: otherwise the
 * field would look empty there (or show an older value), Find text couldn't find its value, and a
 * redacted page would lose it. It is real text, so it can be found.
 */
internal object FieldValues {
    /** Room between a field's edge and its text, in points, as viewers leave. */
    const val ROOM = 2f

    /** The size viewers draw a field's text at when it asks for "as big as fits" and wraps. */
    private const val WRAPPED_SIZE = 12f

    private val FONT_SIZE = Regex("""(\d+(?:\.\d+)?)\s+Tf""")

    /**
     * A field's value drawn at [PageText.REFERENCE]: [form] has it in a box [width] × [height] big.
     * [size] is the font size the field asks for (0: as big as fits), [align] its /Q (0 left, 1
     * centred, 2 right), and [multiline] says whether it is drawn from the top down.
     */
    class Value(val form: PDFormXObject, val width: Float, val height: Float, val size: Float, val align: Int, val multiline: Boolean)

    /** A [field] whose value, [text], is to be drawn, with the font size it asks for and how it lines up (see [Value]). */
    private class Wanted(val field: PDTerminalField, val text: String, val size: Float, val align: Int)

    /**
     * The values of [fields] drawn for each of their widgets, by the widget's dictionary. Values no
     * font on the phone has, and passwords, are left out, as are all of them if they can't be drawn.
     * A field whose entries can't be read (an alignment that is no number, say) is left out alone.
     * With [turned], text is wrapped for a look of its own made with [look], whose sides change places
     * on a widget turned a quarter, and not for drawing straight into the widget's rectangle.
     */
    fun drawn(doc: PDDocument, fields: List<PDTerminalField>, check: () -> Unit, turned: Boolean = false): Map<COSDictionary, Value> {
        val texts = fields.mapNotNull { field -> try { wanted(field, turned) } catch (_: RuntimeException) { null } }
        if (texts.isEmpty()) return emptyMap()
        check()
        // Without them the fields would only look empty, as before: that is no reason to fail.
        val forms = forms(doc, texts.map { it.text }, check) ?: return emptyMap()
        val values = IdentityHashMap<COSDictionary, Value>()
        texts.forEachIndexed { i, wanted ->
            val (width, height) = PageText.unitSize(wanted.text)
            val value = Value(
                forms[i], width * PageText.REFERENCE, height * PageText.REFERENCE,
                wanted.size, wanted.align, wanted.field is PDTextField && wanted.field.isMultiline,
            )
            for (widget in wanted.field.widgets) values[widget.cosObject] = value
        }
        return values
    }

    /**
     * Each of [texts], none blank, drawn by Android in black at [PageText.REFERENCE] and copied into
     * [doc] as a form; null when a font is missing or the drawing fails.
     */
    fun forms(doc: PDDocument, texts: List<String>, check: () -> Unit): List<PDFormXObject>? {
        val items = texts.mapIndexed { i, text ->
            val (width, height) = PageText.unitSize(text)
            TextItem(i.toLong(), 0, 0f, 0f, text, 1f, Color.BLACK, width, height)
        }
        val rendered = try {
            PageText.render(items, check)
        } catch (_: WatermarkFontMissing) {
            return null
        }
        return try {
            // The text is copied out as it is imported, so the PDF it is drawn in can be closed then.
            PDDocument.load(rendered).use { drawn ->
                val layer = LayerUtility(doc)
                items.indices.map { layer.importPageAsForm(drawn, it) }
            }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    /** The text [field] shows as its value, the names of what a list has picked; null when it shows none. */
    fun shownText(field: PDTerminalField): String? = try {
        when (field) {
            is PDTextField -> field.value.takeUnless { field.isPassword }
            is PDChoice -> Flattening.shownChoices(field, field.value).joinToString("\n")
            else -> null
        }
    } catch (_: RuntimeException) {
        null
    }

    /** What [field] shows, as text to draw; null when it shows nothing Android can draw. */
    private fun wanted(field: PDTerminalField, turned: Boolean): Wanted? {
        val raw = shownText(field) ?: return null
        val multiline = field is PDTextField && field.isMultiline
        var text = raw.replace("\r\n", "\n").replace('\r', '\n')
        val size = fontSize(field)
        if (multiline) {
            // Wrapped to the field's width at the size it is drawn at, as viewers do.
            val width = field.widgets.firstNotNullOfOrNull { if (turned) box(it)?.first else PageAnnotations.rectangleOf(it)?.width }
                ?.takeIf { it > 2 * ROOM }
            if (width != null) text = wrapped(text, (width - 2 * ROOM) * PageText.REFERENCE / (size.takeIf { it > 0f } ?: WRAPPED_SIZE))
        } else if (field !is PDChoice) {
            text = text.replace('\n', ' ')
        }
        if (text.isBlank() || !PageText.canDraw(text)) return null
        return Wanted(field, text, size, (field as? PDVariableText)?.q ?: 0)
    }

    /** Draws [value] in [widget]'s rectangle, cut to it, as a viewer draws the field's text. */
    fun draw(content: PDPageContentStream, widget: PDAnnotation, value: Value) {
        draw(content, PageAnnotations.rectangleOf(widget) ?: return, value)
    }

    /** Draws [value] in [rect], cut to it. */
    fun draw(content: PDPageContentStream, rect: PDRectangle, value: Value) {
        if (rect.width <= 2 * ROOM || rect.height <= 2 * ROOM) return
        val fits = min((rect.width - 2 * ROOM) / value.width, (rect.height - 2 * ROOM) / value.height) * PageText.REFERENCE
        val size = when {
            value.size > 0f -> value.size
            value.multiline -> WRAPPED_SIZE
            else -> fits
        }
        val scale = size / PageText.REFERENCE
        val width = value.width * scale
        val height = value.height * scale
        val left = when (value.align) {
            1 -> rect.lowerLeftX + (rect.width - width) / 2
            2 -> rect.upperRightX - ROOM - width
            else -> rect.lowerLeftX + ROOM
        }
        val top = if (value.multiline) rect.upperRightY - ROOM else rect.upperRightY - (rect.height - height) / 2
        content.saveGraphicsState()
        content.addRect(rect.lowerLeftX, rect.lowerLeftY, rect.width, rect.height)
        content.clip()
        // The form's y points up; the text's box starts PAD in from its top-left corner.
        content.transform(Matrix(scale, 0f, 0f, scale, left - scale * PageText.PAD, top - scale * (value.form.bBox.upperRightY - PageText.PAD)))
        content.drawForm(value.form)
        content.restoreGraphicsState()
    }

    /** /MK /R, as 0, 90, 180 or 270. */
    private fun rotation(widget: PDAnnotation): Int {
        val characteristics = widget.cosObject.getDictionaryObject(COSName.MK) as? COSDictionary
        return WidgetLook.rotation((characteristics?.getDictionaryObject(COSName.R) as? COSNumber)?.intValue() ?: 0)
    }

    /** The width and height of a look for [widget] (see [look]); null when it has no rectangle with an area. */
    fun box(widget: PDAnnotation): Pair<Float, Float>? {
        val rect = PageAnnotations.rectangleOf(widget) ?: return null
        return WidgetLook.box(rect.width, rect.height, rotation(widget))
    }

    /**
     * An empty look for [widget], to draw in upright: its box starts at 0, 0, and its matrix turns it
     * as the widget's /MK /R says, so viewers and Flatten fit it to the rectangle turned. Null when
     * the widget has no rectangle with an area.
     */
    fun look(doc: PDDocument, widget: PDAnnotation): PDAppearanceStream? {
        val (width, height) = box(widget) ?: return null
        val turn = rotation(widget)
        return PDAppearanceStream(doc).apply {
            bBox = PDRectangle(width, height)
            resources = PDResources()
            if (turn != 0) setMatrix(Matrix.getRotateInstance(Math.toRadians(turn.toDouble()), 0f, 0f).createAffineTransform())
        }
    }

    /** The width of the border [widget] asks for in /MK /BC and /BS /W; 0 when it asks for none. */
    fun borderWidth(widget: PDAnnotation): Float {
        if (colour(widget, COSName.BC) == null) return 0f
        val style = widget.cosObject.getDictionaryObject(COSName.BS) as? COSDictionary ?: return 1f
        return PDBorderStyleDictionary(style).width.takeIf { it > 0f && it.isFinite() } ?: 0f
    }

    private fun colour(widget: PDAnnotation, key: COSName): FloatArray? {
        val characteristics = widget.cosObject.getDictionaryObject(COSName.MK) as? COSDictionary ?: return null
        val parts = characteristics.getDictionaryObject(key) as? COSArray ?: return null
        if (parts.size() > 4) return null
        return WidgetLook.colour((0 until parts.size()).map { (parts.getObject(it) as? COSNumber)?.floatValue() })
    }

    /** Draws what every look made for a widget starts with: its background (/MK /BG) and border (/MK /BC) in [rect]. */
    fun frame(content: PDPageContentStream, widget: PDAnnotation, rect: PDRectangle) {
        content.saveGraphicsState()
        colour(widget, COSName.BG)?.let { fill ->
            when (fill.size) {
                1 -> content.setNonStrokingColor(fill[0])
                3 -> content.setNonStrokingColor(fill[0], fill[1], fill[2])
                else -> content.setNonStrokingColor(fill[0], fill[1], fill[2], fill[3])
            }
            content.addRect(rect.lowerLeftX, rect.lowerLeftY, rect.width, rect.height)
            content.fill()
        }
        val line = borderWidth(widget)
        val inset = WidgetLook.borderInset(rect.width, rect.height, line)
        val stroke = colour(widget, COSName.BC)
        if (inset != null && stroke != null) {
            when (stroke.size) {
                1 -> content.setStrokingColor(stroke[0])
                3 -> content.setStrokingColor(stroke[0], stroke[1], stroke[2])
                else -> content.setStrokingColor(stroke[0], stroke[1], stroke[2], stroke[3])
            }
            content.setLineWidth(line)
            content.addRect(rect.lowerLeftX + inset, rect.lowerLeftY + inset, rect.width - 2 * inset, rect.height - 2 * inset)
            content.stroke()
        }
        content.restoreGraphicsState()
    }

    /** The font size [field]'s default appearance asks for; 0 for as big as fits. */
    fun fontSize(field: PDTerminalField): Float =
        (field as? PDVariableText)?.defaultAppearance?.let { FONT_SIZE.find(it)?.groupValues?.get(1)?.toFloatOrNull() } ?: 0f

    /** [text] with its lines broken between words so that each is at most [width] wide at [PageText.REFERENCE]. */
    private fun wrapped(text: String, width: Float): String {
        val paint = PageText.paint(Color.BLACK)
        return text.split('\n').joinToString("\n") { paragraph ->
            val lines = ArrayList<String>()
            var line = ""
            for (word in paragraph.split(' ')) {
                val longer = if (line.isEmpty()) word else "$line $word"
                if (line.isNotEmpty() && paint.measureText(longer) > width) {
                    lines += line
                    line = word
                } else {
                    line = longer
                }
            }
            lines += line
            lines.joinToString("\n")
        }
    }
}
