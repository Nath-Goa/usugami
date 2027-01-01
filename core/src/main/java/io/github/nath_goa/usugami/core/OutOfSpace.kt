package io.github.nath_goa.usugami.core

/**
 * Whether this failure or one of its causes says the storage ran full. The words can be a
 * file's own text or name, so Android's reason counts only on its own or at the end, after
 * a colon or in parentheses, where SQLite puts its error number before it. Only PDFBox's
 * whole sentence counts when its scratch files reach the limit that leaves the phone some room.
 */
fun Throwable.isOutOfSpace(): Boolean = generateSequence(this) { it.cause }.any {
    val message = it.message ?: return@any false
    message == FULL || message.endsWith(": $FULL") || message.endsWith("($FULL)") ||
        message.endsWith("(OS error - 28:$FULL)") ||
        message == "Maximum allowed scratch file memory exceeded."
}

private const val FULL = "No space left on device"
