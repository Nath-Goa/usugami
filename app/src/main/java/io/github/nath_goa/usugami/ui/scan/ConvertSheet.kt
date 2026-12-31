package io.github.nath_goa.usugami.ui.scan

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.github.nath_goa.usugami.BuildConfig
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.image.Compression
import io.github.nath_goa.usugami.core.page.LayoutSettings
import io.github.nath_goa.usugami.core.page.Margin
import io.github.nath_goa.usugami.core.page.PageSize
import io.github.nath_goa.usugami.data.AppLanguage
import io.github.nath_goa.usugami.data.Edition
import io.github.nath_goa.usugami.data.PictureCompression
import io.github.nath_goa.usugami.data.read.OcrLanguage
import io.github.nath_goa.usugami.data.read.OcrProblem
import io.github.nath_goa.usugami.ui.ConvertChoices
import io.github.nath_goa.usugami.ui.Motion
import io.github.nath_goa.usugami.ui.Progress
import io.github.nath_goa.usugami.ui.kit.LinearProgress
import io.github.nath_goa.usugami.ui.kit.PrimaryButton
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.Segments
import io.github.nath_goa.usugami.ui.kit.SheetDivider
import io.github.nath_goa.usugami.ui.kit.SwitchRow
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.UsugamiBottomSheet
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog
import io.github.nath_goa.usugami.ui.kit.WellField
import io.github.nath_goa.usugami.ui.tools.OcrLanguageChip
import io.github.nath_goa.usugami.ui.tools.label

/**
 * The last step before converting: one PDF or one per page, the file name, compression and OCR.
 * [imageCount] images make [pageCount] pages: an ID card's two sides share one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConvertSheet(
    imageCount: Int,
    pageCount: Int,
    layout: LayoutSettings,
    initialMerge: Boolean,
    pictures: PictureCompression,
    onPictures: ((PictureCompression) -> PictureCompression) -> Unit,
    initialChoices: ConvertChoices,
    /**
     * Images are still being added (shared while the sheet was open), or the last PDFs are still
     * being saved: Create waits for them, rather than closing the sheet and doing nothing.
     */
    importing: Boolean,
    saving: Boolean,
    onDismiss: () -> Unit,
    onCreate: (merge: Boolean, fileName: String, ocr: OcrLanguage?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var merge by rememberSaveable { mutableStateOf(initialMerge) }
    var name by rememberSaveable { mutableStateOf(initialChoices.fileName) }
    var ocrEnabled by rememberSaveable { mutableStateOf(initialChoices.ocrLanguage != null) }
    // Text recognition reads the app's language unless the user picked another one for these images.
    val appOcrLanguage = AppLanguage.shownIn(LocalContext.current).ocr
    var ocrLanguage by rememberSaveable { mutableStateOf(initialChoices.ocrLanguage ?: appOcrLanguage) }
    val oneFile = merge || pageCount == 1
    val create = { onCreate(merge, name, if (BuildConfig.HAS_OCR && ocrEnabled) ocrLanguage else null) }

    UsugamiBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        // Scrolls when the sheet doesn't fit (landscape, small screens, keyboard open), so the
        // Create button can always be reached.
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Text(stringResource(R.string.convert_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(summary(imageCount, layout), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            SheetDivider()

            if (pageCount > 1) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = merge, role = Role.Switch, onValueChange = { merge = it })
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.merge_title), style = MaterialTheme.typography.bodyLarge)
                        AnimatedContent(targetState = merge, transitionSpec = { textSwap() }, label = "mergeSummary") { on ->
                            Text(
                                stringResource(if (on) R.string.merge_on_summary else R.string.merge_off_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Switch(checked = merge, onCheckedChange = null)
                }
            }

            // The name field only applies to a single PDF, so it folds away when merging is turned off.
            AnimatedVisibility(
                visible = oneFile,
                enter = fadeIn(Motion.medium()) + expandVertically(Motion.medium()),
                exit = fadeOut(Motion.medium()) + shrinkVertically(Motion.medium()),
                label = "fileName",
            ) {
                Column {
                    Spacer(Modifier.height(16.dp))
                    WellField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.file_name)) },
                        suffix = { Text(".pdf") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (!importing && !saving) create() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            PictureCompressionOptions(pictures, onPictures)

            // Usugami Lite has no text recognition.
            if (BuildConfig.HAS_OCR) {
                Spacer(Modifier.height(16.dp))
                SheetDivider()
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().toggleable(value = ocrEnabled, role = Role.Switch, onValueChange = { ocrEnabled = it })
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ocr_title), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.ocr_detail), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(16.dp))
                    Switch(checked = ocrEnabled, onCheckedChange = null)
                }
                AnimatedVisibility(
                    visible = ocrEnabled,
                    enter = fadeIn(Motion.medium()) + expandVertically(Motion.medium()),
                    exit = fadeOut(Motion.medium()) + shrinkVertically(Motion.medium()),
                    label = "ocrLanguage",
                ) {
                    // Eight languages don't fit a row of buttons: a chip that opens a menu of them.
                    OcrLanguageChip(selected = ocrLanguage, onSelect = { ocrLanguage = it })
                }
            }

            Spacer(Modifier.height(24.dp))
            AnimatedVisibility(
                visible = importing,
                enter = fadeIn(Motion.medium()) + expandVertically(Motion.medium()),
                exit = fadeOut(Motion.medium()) + shrinkVertically(Motion.medium()),
                label = "adding images",
            ) {
                Text(
                    stringResource(R.string.adding_images),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            PrimaryButton(onClick = create, enabled = !importing && !saving, modifier = Modifier.fillMaxWidth()) {
                AnimatedContent(
                    targetState = oneFile,
                    transitionSpec = { textSwap() },
                    contentAlignment = Alignment.Center,
                    label = "createLabel",
                ) { single ->
                    Text(
                        if (single) stringResource(R.string.create_pdf)
                        else pluralStringResource(R.plurals.create_pdfs, pageCount, pageCount),
                    )
                }
            }
        }
    }
}

/** A quick cross-fade for text that changes in place; if its size changes, that glides too. */
private fun textSwap(): ContentTransform = ContentTransform(
    targetContentEnter = fadeIn(Motion.short()),
    initialContentExit = fadeOut(Motion.short()),
    sizeTransform = SizeTransform { _, _ -> Motion.medium() },
)

/**
 * The same picture controls for images, scans and documents. Each tool keeps its own choices.
 * [onChange] gets what to change, not [value] changed: a level and the switch tapped before the
 * screen is drawn again would else both start from the [value] last shown, and the second undo the first.
 */
@Composable
internal fun PictureCompressionOptions(
    value: PictureCompression,
    onChange: ((PictureCompression) -> PictureCompression) -> Unit,
    @StringRes note: Int = R.string.original_resolution_note,
) {
    SwitchRow(
        title = stringResource(R.string.compress_pictures),
        checked = value.enabled,
        onCheckedChange = { on -> onChange { it.copy(enabled = on) } },
        detail = if (value.enabled) null else stringResource(note),
        padding = PaddingValues(vertical = 8.dp),
    )
    if (!value.enabled) return
    val compression = value.level
    Segments(Compression.entries, compression, onSelect = { level -> onChange { it.copy(level = level) } }) { compressionLabel(it) }
    Spacer(Modifier.height(6.dp))
    AnimatedContent(targetState = compression, transitionSpec = { textSwap() }, label = "compressionSummary") { level ->
        Text(
            stringResource(
                when (level) {
                    Compression.LESS -> R.string.compression_less_summary
                    Compression.RECOMMENDED -> R.string.compression_recommended_summary
                    Compression.EXTREME -> R.string.compression_extreme_summary
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun compressionLabel(level: Compression): String = stringResource(
    when (level) {
        Compression.LESS -> R.string.compression_less
        Compression.RECOMMENDED -> R.string.compression_recommended
        Compression.EXTREME -> R.string.compression_extreme
    },
)

@Composable
private fun summary(imageCount: Int, layout: LayoutSettings): String {
    val parts = mutableListOf(pluralStringResource(R.plurals.image_count, imageCount, imageCount), label(layout.pageSize))
    if (layout.pageSize != PageSize.FIT) parts += label(layout.orientation)
    parts += stringResource(
        when (layout.margin) {
            Margin.NONE -> R.string.margin_none
            Margin.SMALL -> R.string.margin_small_long
            Margin.BIG -> R.string.margin_big_long
        },
    )
    return parts.joinToString(" · ")
}

/** [cancelling]: Cancel was pressed and the current step is finishing (saving a PDF can't be interrupted). */
@Composable
fun ProgressDialog(progress: Progress, cancelling: Boolean, onCancel: () -> Unit) {
    // The bar glides to each new step instead of jumping as every image finishes. Each stage gets
    // a fresh bar, so it never slides backwards when the next stage starts from zero.
    val fraction by key(progress.stage) {
        animateFloatAsState(
            targetValue = if (progress.total == 0) 0f else progress.done.toFloat() / progress.total,
            animationSpec = Motion.medium(),
            label = "progress",
        )
    }
    UsugamiDialog(
        onDismissRequest = {},
        // The screen stays on while a job shows its progress, which can take minutes, and goes off
        // as it would once the dialog has gone, the job done, failed or cancelled.
        modifier = Modifier.keepScreenOn(),
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = {
            Text(
                stringResource(
                    when (progress.stage) {
                        Progress.Stage.DOWNLOAD_OCR -> R.string.ocr_downloading
                        Progress.Stage.CREATE -> R.string.creating_pdf
                        Progress.Stage.READ_TEXT -> R.string.ocr_reading
                        Progress.Stage.ADD_TEXT -> R.string.ocr_adding_text
                        Progress.Stage.ADD_MARK -> R.string.mark_adding
                    },
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (progress.total == 0) {
                    LinearProgress(Modifier.fillMaxWidth())
                } else {
                    LinearProgress(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                }
                when (progress.stage) {
                    Progress.Stage.DOWNLOAD_OCR -> {
                        if (progress.total > 0) Text(stringResource(R.string.ocr_download_percent, progress.done), style = Usugami.type.tabular(LocalTextStyle.current))
                        Text(
                            stringResource(R.string.ocr_download_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Progress.Stage.CREATE ->
                        Text(pluralStringResource(R.plurals.progress_images, progress.total, progress.done, progress.total), style = Usugami.type.tabular(LocalTextStyle.current))
                    Progress.Stage.READ_TEXT ->
                        Text(pluralStringResource(R.plurals.progress_pages, progress.total, progress.done, progress.total), style = Usugami.type.tabular(LocalTextStyle.current))
                    Progress.Stage.ADD_TEXT -> Unit
                    Progress.Stage.ADD_MARK ->
                        if (progress.total > 0) Text(stringResource(R.string.batch_progress, progress.done + 1, progress.total), style = Usugami.type.tabular(LocalTextStyle.current))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            QuietButton(onClick = onCancel, enabled = !cancelling) {
                Text(stringResource(if (cancelling) R.string.cancelling else R.string.cancel))
            }
        },
    )
}

/**
 * Shown instead of converting when text recognition can't run; the user can turn OCR off and retry,
 * as its last line, [retry], says (PDF to images or text names its own switch). [help] says how
 * the standard edition gets text recognition. Either is null where it would point to nothing the
 * user can use.
 */
@Composable
fun OcrProblemDialog(
    problem: OcrProblem,
    @StringRes retry: Int? = R.string.ocr_problem_retry,
    @StringRes help: Int? = R.string.ocr_problem_help,
    onDismiss: () -> Unit,
) {
    UsugamiDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ocr_problem_title)) },
        text = {
            // Scrolls when large text in landscape leaves too little room for all it says.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(
                        when (problem) {
                            OcrProblem.NO_PLAY_SERVICES -> R.string.ocr_problem_no_play_services
                            OcrProblem.PLAY_SERVICES_OUTDATED -> R.string.ocr_problem_outdated
                            OcrProblem.DOWNLOAD_FAILED -> R.string.ocr_problem_download
                            OcrProblem.NO_STORAGE -> R.string.ocr_problem_storage
                            OcrProblem.FAILED_TO_START -> R.string.ocr_problem_failed
                        },
                    ),
                )
                // How the standard edition gets text recognition (from Google Play services, where the
                // other problems come from): no help with an unexpected error.
                if (help != null && problem != OcrProblem.FAILED_TO_START && Edition.current == Edition.STANDARD) Text(stringResource(help))
                retry?.let { Text(stringResource(it)) }
            }
        },
        confirmButton = { QuietButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

/** The name of a text-recognition language, in the app's language. */
internal val OcrLanguage.label: Int
    get() = when (this) {
        OcrLanguage.ENGLISH -> R.string.ocr_english
        OcrLanguage.FRENCH -> R.string.ocr_french
        OcrLanguage.SPANISH -> R.string.ocr_spanish
        OcrLanguage.HINDI -> R.string.ocr_hindi
        OcrLanguage.GERMAN -> R.string.ocr_german
        OcrLanguage.PORTUGUESE -> R.string.ocr_portuguese
        OcrLanguage.INDONESIAN -> R.string.ocr_indonesian
        OcrLanguage.ITALIAN -> R.string.ocr_italian
    }
