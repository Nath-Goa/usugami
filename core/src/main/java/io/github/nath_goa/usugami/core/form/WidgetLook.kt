package io.github.nath_goa.usugami.core.form

/**
 * The geometry and colours of a look made for a form widget. A look is drawn upright in a box of
 * its own, x to the right and y up from its bottom left corner; the widget's rotation (/MK /R) is
 * only the look's matrix, so what is drawn inside is the same for all four.
 */
object WidgetLook {
    /** /MK /R as 0, 90, 180 or 270 degrees anticlockwise; anything that is no quarter turn is 0. */
    fun rotation(degrees: Int): Int = ((degrees % 360) + 360).rem(360).takeIf { it % 90 == 0 } ?: 0

    /**
     * The look's width and height for a widget [width] by [height] on its page and turned by
     * [rotation]: the sides change places for a quarter turn. Null for a widget with no area.
     */
    fun box(width: Float, height: Float, rotation: Int): Pair<Float, Float>? {
        if (!(width > 0f && height > 0f && width.isFinite() && height.isFinite())) return null
        return if (rotation == 90 || rotation == 270) height to width else width to height
    }

    /**
     * How far inside a box [width] by [height] the middle of a border line [line] wide runs; null
     * when there is no line to draw or no room for one.
     */
    fun borderInset(width: Float, height: Float, line: Float): Float? {
        if (!(line > 0f && line.isFinite())) return null
        val inset = maxOf(0.5f, line / 2)
        return inset.takeIf { 2 * it < width && 2 * it < height }
    }

    /**
     * How far inside the box what a list shows is cut off, so it stays off a border line [line] wide
     * (0: none): at least a point, and nothing where the box has no room for that.
     */
    fun contentInset(width: Float, height: Float, line: Float): Float {
        val inset = if (line > 1f && line.isFinite()) line else 1f
        return if (2 * inset < width && 2 * inset < height) inset else 0f
    }

    /** A /MK colour: grey, RGB or CMYK, each part from 0 to 1. Null (not drawn) for anything else. */
    fun colour(parts: List<Float?>): FloatArray? {
        if (parts.size != 1 && parts.size != 3 && parts.size != 4) return null
        return FloatArray(parts.size) { i -> parts[i]?.takeIf { it in 0f..1f } ?: return null }
    }
}
