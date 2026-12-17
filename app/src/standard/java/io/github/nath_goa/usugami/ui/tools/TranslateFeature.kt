package io.github.nath_goa.usugami.ui.tools

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.ui.TranslateFeature

internal val translateFeature: TranslateFeature? = TranslateFeature(
    title = R.string.translate_title,
    detail = R.string.translate_detail,
    keywords = R.string.translate_keywords,
    action = R.string.translate_action,
    options = { input, shown, vm, action -> TranslateOptions(input, shown, vm, action) },
    notes = { translateNotesText(it) },
)

/**
 * The notes on a result of Translate PDF, each a paragraph of its own: the pages with no text to
 * translate, those that look scanned but couldn't be read and why, and those where some text was
 * left as it was. Null when there is nothing to say.
 */
@Composable
internal fun translateNotesText(notes: TranslateNotes?): String? {
    if (notes == null) return null
    val paragraphs = ArrayList<String>()
    notes.noText?.let { paragraphs += pluralStringResource(R.plurals.translate_note_no_text, it.count, it.count, it.listed) }
    notes.unread?.let {
        val said = if (notes.unreadWhy == TranslateNotes.UNREAD_LANGUAGE) R.plurals.translate_note_unread_language else R.plurals.translate_note_unread_failed
        paragraphs += pluralStringResource(said, it.count, it.count, it.listed)
    }
    notes.partly?.let { paragraphs += pluralStringResource(R.plurals.translate_note_partly, it.count, it.count, it.listed) }
    return paragraphs.joinToString("\n\n").ifEmpty { null }
}
