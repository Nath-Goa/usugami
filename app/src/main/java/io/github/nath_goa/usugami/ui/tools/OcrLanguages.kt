package io.github.nath_goa.usugami.ui.tools

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.nath_goa.usugami.BuildConfig
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.data.read.OcrLanguage
import io.github.nath_goa.usugami.ui.Motion
import io.github.nath_goa.usugami.ui.kit.Note
import io.github.nath_goa.usugami.ui.kit.Sheet
import io.github.nath_goa.usugami.ui.kit.SwitchRow
import io.github.nath_goa.usugami.ui.scan.label

@Composable
internal fun ReadScansSection(
    readScans: Boolean,
    onReadScans: (Boolean) -> Unit,
    language: OcrLanguage,
    onLanguage: (OcrLanguage) -> Unit,
    @StringRes detail: Int,
    @StringRes liteNote: Int,
    label: String,
) {
    if (BuildConfig.HAS_OCR) {
        Sheet(Modifier.padding(top = 16.dp).fillMaxWidth(), group = false) {
            SwitchRow(stringResource(R.string.export_text_read_scans), readScans, onCheckedChange = onReadScans, detail = stringResource(detail))
            AnimatedVisibility(visible = readScans, enter = Motion.sectionEnter(), exit = Motion.sectionExit(), label = label) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                    OcrLanguageChip(selected = language, onSelect = onLanguage)
                }
            }
        }
    } else {
        Note(liteNote, Modifier.padding(top = 6.dp))
    }
}

/**
 * The text language as a chip ("Text language: German") that opens a menu of every language, the
 * chosen one checked. Wherever text recognition asks for a language, so that each place looks the same.
 */
@Composable
internal fun OcrLanguageChip(selected: OcrLanguage, onSelect: (OcrLanguage) -> Unit) {
    OptionChip(
        label = stringResource(R.string.ocr_language),
        value = stringResource(selected.label),
        options = OcrLanguage.entries,
        selected = selected,
        optionLabel = { stringResource(it.label) },
        onSelect = onSelect,
    )
}
