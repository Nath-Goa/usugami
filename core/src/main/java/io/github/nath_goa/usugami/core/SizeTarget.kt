package io.github.nath_goa.usugami.core

/**
 * An upload limit in decimal MB, down to one kB. A file exactly at the limit isn't under it.
 * [BatchChoices] stores levels by their (nonnegative) ordinal and targets as negative kB, so the
 * existing per-file names, common setting, reordering and restoration work for both.
 */
data class SizeTarget(val kilobytes: Int) {
    init { require(kilobytes > 0) }

    val choice: Int get() = -kilobytes
    val bytes: Long get() = kilobytes * 1000L
    val mb: String get() = java.math.BigDecimal.valueOf(kilobytes.toLong(), 3).stripTrailingZeros().toPlainString()

    fun fits(size: Long): Boolean = size < bytes

    companion object {
        fun fromChoice(choice: Int): SizeTarget? = if (choice < 0 && choice != Int.MIN_VALUE) SizeTarget(-choice) else null

        /** Accept local digits and decimal separators. Never round a typed limit up. */
        fun parse(text: String): SizeTarget? {
            val raw = text.trim()
            if (raw.length !in 1..32) return null
            val amount = StringBuilder()
            var decimal = false
            for (c in raw) {
                if (c == '.' || c == ',' || c == '٫') {
                    if (decimal) return null
                    decimal = true
                    amount.append('.')
                } else amount.append(c.digitToIntOrNull() ?: return null)
            }
            val value = amount.toString().toBigDecimalOrNull() ?: return null
            val kb = try { value.movePointRight(3).intValueExact() } catch (_: ArithmeticException) { return null }
            return kb.takeIf { it > 0 }?.let(::SizeTarget)
        }
    }
}
