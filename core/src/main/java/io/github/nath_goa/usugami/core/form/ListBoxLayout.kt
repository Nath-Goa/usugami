package io.github.nath_goa.usugami.core.form

/**
 * Which rows of a list box show. Rows are the options read, numbered from 0; /TI in the PDF counts
 * /Opt positions ([ListOption.at]), which the caller turns into rows and back.
 */
object ListBoxLayout {
    /** Room a list box keeps above and below its rows together, in points. */
    private const val PADDING = 4f

    /** The font size of a list box that asks for "as big as fits", or for none that can be read. */
    private const val DEFAULT_SIZE = 12f

    /** No list is set bigger than this: a damaged /DA can ask for any number. */
    private const val MAX_SIZE = 1000f

    /** No look has more rows than this, however small a damaged PDF's font or big its box. */
    private const val MAX_DRAWN = 500

    /** Rows of [rowHeight] that fit whole in a box [height] high: at least one. */
    fun visibleRows(height: Float, rowHeight: Float): Int =
        if (rowHeight > 0f) ((height - PADDING) / rowHeight).toInt().coerceAtLeast(1) else 1

    /**
     * The top row of [count], [visible] of which show: [current] if it leaves no room empty at the end
     * and shows the first of the [picked] rows, else that row, as far down as the list scrolls. With
     * nothing picked, [current] if it is in range, else the start.
     */
    fun top(count: Int, visible: Int, current: Int, picked: List<Int>): Int {
        val last = (count - visible.coerceAtLeast(1)).coerceAtLeast(0)
        val first = picked.minOrNull() ?: return if (current in 0..last) current else 0
        if (current in 0..last && first >= current && first - current < visible.coerceAtLeast(1)) return current
        return first.coerceIn(0, last)
    }

    /** The size to draw at when the list's /DA asks for [asked] (0: none). */
    fun fontSize(asked: Float): Float = if (asked > 0f && asked <= MAX_SIZE) asked else DEFAULT_SIZE

    /** The height of one of [rows] lines of a block [blockHeight] high at a font size of one, drawn at [size]. */
    fun rowHeight(blockHeight: Float, rows: Int, size: Float): Float = blockHeight / rows.coerceAtLeast(1) * size

    /** The rows to draw from [top]: those that fit whole and one more, cut off, as far as there are any. */
    fun drawnRows(count: Int, top: Int, visible: Int): Int =
        (minOf(visible.coerceIn(1, MAX_DRAWN - 1), count - top - 1) + 1).coerceAtLeast(0)

    /** Where the first row's top is in a box [height] high whose y points up. */
    fun textTop(height: Float): Float = height - PADDING / 2

    /** The bottom edge of the [row]th row drawn (from 0, downwards), each [rowHeight] high. */
    fun rowBottom(height: Float, rowHeight: Float, row: Int): Float = textTop(height) - (row + 1) * rowHeight

    /**
     * The row /TI names. [positions] are the rows' places in /Opt, ascending, and [position] is /TI:
     * the first row at or after it, the row count when there is none, -1 for a negative number.
     */
    fun rowAt(positions: IntArray, position: Int): Int {
        if (position < 0) return -1
        val found = positions.binarySearch(position)
        return if (found >= 0) found else -found - 1
    }

    /**
     * The /TI to write for a list [visible] rows high with the [picked] rows, whose /TI is [present]
     * (0 when it has none); null when the present one shows the right rows already.
     */
    fun newTop(positions: IntArray, present: Int, visible: Int, picked: List<Int>): Int? {
        val row = rowAt(positions, present)
        val top = top(positions.size, visible, row, picked)
        return when (top) {
            row -> null
            0 -> 0
            else -> positions[top]
        }
    }
}
