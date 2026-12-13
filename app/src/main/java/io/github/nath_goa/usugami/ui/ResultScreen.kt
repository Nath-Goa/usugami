package io.github.nath_goa.usugami.ui

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.Compressor
import io.github.nath_goa.usugami.core.MarkStyle
import io.github.nath_goa.usugami.core.OutputType
import io.github.nath_goa.usugami.core.PdfPageSelection
import io.github.nath_goa.usugami.core.ZipProgress
import io.github.nath_goa.usugami.data.MarkSetting
import io.github.nath_goa.usugami.data.PdfFile
import io.github.nath_goa.usugami.ui.kit.ButtonGlyph
import io.github.nath_goa.usugami.ui.kit.ButtonWithGlyphPadding
import io.github.nath_goa.usugami.ui.kit.DividedColumn
import io.github.nath_goa.usugami.ui.kit.GlyphButton
import io.github.nath_goa.usugami.ui.kit.Haptics
import io.github.nath_goa.usugami.ui.kit.LinearProgress
import io.github.nath_goa.usugami.ui.kit.MenuItem
import io.github.nath_goa.usugami.ui.kit.PrimaryButton
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.Seal
import io.github.nath_goa.usugami.ui.kit.Sheet
import io.github.nath_goa.usugami.ui.kit.SheetRow
import io.github.nath_goa.usugami.ui.kit.TonalButton
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog
import io.github.nath_goa.usugami.ui.kit.UsugamiTopBar
import io.github.nath_goa.usugami.ui.kit.layered
import io.github.nath_goa.usugami.ui.kit.rememberHaptics
import io.github.nath_goa.usugami.ui.kit.sheetSlice
import io.github.nath_goa.usugami.ui.kit.stack
import io.github.nath_goa.usugami.ui.kit.stackCount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ResultActions(
    val back: () -> Unit,
    val open: (PdfFile) -> Unit,
    val share: () -> Unit,
    val saveToDownloads: (() -> Unit)?,
    val saveAs: () -> Unit,
    val startOver: () -> Unit,
    /** For several files: one ZIP file of them, shared, or saved with the "Save as" screen. */
    val shareZip: () -> Unit,
    val saveZip: () -> Unit,
    /**
     * For several files, each file's own Share and Save buttons, beside Open: saved into Downloads
     * ([saveOneToDownloads], null where Android has no Downloads to save to) or with the "Save as"
     * screen. Without [saveOneAs], each file has only Open.
     */
    val shareOne: ((PdfFile) -> Unit)? = null,
    val saveOneToDownloads: ((PdfFile) -> Unit)? = null,
    val saveOneAs: ((PdfFile) -> Unit)? = null,
    /** Puts the Usugami mark on the PDFs, or takes it off, and gives it a size and opacity (see [MarkCard]). */
    val setMark: (Boolean) -> Unit = {},
    val setMarkStyle: (MarkStyle) -> Unit = {},
    /** Prints a PDF with Android's print screen; null where the phone can't print. */
    val print: ((PdfFile) -> Unit)? = null,
    /** Puts the text of a text file made (PDF to images or text) on the clipboard: the text card's Copy. */
    val copyText: (() -> Unit)? = null,
)

/**
 * What a tool made: PDFs, images or text files (PDF to images or text), or an e-book or a Word
 * document (PDF to EPUB, PDF to Word), each with Open, and Share and the ways to save them. The
 * Usugami watermark and Print are only offered when there is a PDF to put it on or print.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultScreen(
    files: List<PdfFile>,
    saved: Boolean,
    busy: Boolean,
    snackbar: SnackbarHostState,
    actions: ResultActions,
    zipProgress: ZipProgress? = null,
    note: String? = null,
    /** The names of the files saved so far, each marked as saved (with [ResultActions.saveOneAs]). */
    savedFiles: Set<String> = emptySet(),
    /** Whether the PDFs carry the Usugami mark, and its size and opacity. */
    mark: MarkSetting = MarkSetting(),
    /** The PDFs are being changed to [mark]: until they are, they can't be opened, shared or saved. */
    marking: Boolean = false,
    /** The first page, to show the mark on while it is changed. */
    markPreview: MarkPreview? = null,
    /** The beginning of the text file made, shown under it with Copy (see [ResultTextCard]). */
    text: TextPreview? = null,
    /** Whether this result's arrival has played ([onGreeted] says it has): it plays once per result. */
    greeted: Boolean = true,
    onGreeted: () -> Unit = {},
    /**
     * Told whether one of the screen's own dialog or menus is open ("Start over?", a Save menu, the ZIP
     * menu), so that nothing else is laid over it: Usugami's request to be rated waits.
     */
    onOverlay: (Boolean) -> Unit = {},
) {
    var confirmStartOver by rememberSaveable { mutableStateOf(false) }
    // The name of the file whose Save menu is open: one for the whole screen, so the saved state
    // doesn't grow with the files.
    val saveMenu = rememberSaveable { mutableStateOf<String?>(null) }
    // Whether the "Share or save as ZIP" menu is open.
    val zipMenu = rememberSaveable { mutableStateOf(false) }
    val overlay = confirmStartOver || saveMenu.value != null || zipMenu.value
    val tellOverlay by rememberUpdatedState(onOverlay)
    LaunchedEffect(overlay) { tellOverlay(overlay) }
    // The screen goes, and what was open on it with it.
    DisposableEffect(Unit) { onDispose { tellOverlay(false) } }
    val single = files.size == 1
    // What the result is, as its first file is: a tool makes one kind of file.
    val kind = files.firstOrNull()?.type ?: OutputType.PDF
    // Nothing else starts while a save, a ZIP file or a change of the mark is under way.
    val idle = !busy && zipProgress == null && !marking
    // The result arrives once: the headline, the first file with its pages and its seal settle in.
    // Held here and not in the lazy items, which are dropped when they scroll away. [greeted] is read
    // only now: it turns true a moment later, once the arrival has begun.
    val play = remember { !greeted }
    val arrival = remember { Arrival(play) }
    val haptics = rememberHaptics()
    LaunchedEffect(Unit) {
        if (play) {
            onGreeted()
            arrival.play(haptics)
        }
    }
    // A hairline shows under the bar once the page scrolls under it.
    val barScroll = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(barScroll.nestedScrollConnection),
        topBar = {
            UsugamiTopBar(
                scrollBehavior = barScroll,
                title = { BarTitle(stringResource(R.string.result_title)) },
                navigationIcon = {
                    // Not while saving: leaving and converting again would replace the files being saved.
                    GlyphButton(onClick = actions.back, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back_to_editing))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        // The files (a result can have thousands, one per page of a long PDF split) are in a lazy list,
        // so only those on screen are laid out, and a save that turns their buttons off and on again
        // redraws only those.
        val bars = WindowInsets.navigationBars.asPaddingValues()
        val direction = LocalLayoutDirection.current
        val wide = Modifier.widthIn(max = 480.dp).fillMaxWidth()
        // It changes the PDFs, so it comes with them. Only with a PDF to put it on (an empty list is a
        // screen sliding away before it had files: it keeps the card).
        val withMark = files.isEmpty() || files.any { it.isPdf }
        val markCard: @Composable (Modifier) -> Unit = { modifier ->
            MarkCard(
                setting = mark,
                working = marking,
                // Not while the PDFs, or a ZIP file of them, are being saved.
                enabled = !busy && zipProgress == null,
                preview = markPreview,
                onOn = actions.setMark,
                onStyle = actions.setMarkStyle,
                modifier = modifier,
            )
        }
        LazyColumn(
            Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = bars.calculateStartPadding(direction) + 16.dp,
                top = bars.calculateTopPadding() + 8.dp,
                end = bars.calculateEndPadding(direction) + 16.dp,
                bottom = bars.calculateBottomPadding() + 16.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "heading") {
                Column(wide) {
                    Text(
                        stringResource(resultHeading(kind, single)),
                        style = MaterialTheme.typography.displaySmall,
                        // A text is a node of its own already, so its layer adds none.
                        modifier = Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp).graphicsLayer(arrival.headline),
                    )
                    // Room for the sheets under the first file and for its seal, which rise above it.
                    Spacer(Modifier.height(28.dp))
                }
            }
            // With several files, above them: there can be thousands, and it must stay in reach.
            if (withMark && !single) {
                item(key = "mark") { markCard(wide.padding(bottom = 28.dp)) }
            }
            itemsIndexed(files, key = { _, file -> file.file.path }) { index, file ->
                val saveAs = actions.saveOneAs
                val first = index == 0
                val onPrint = actions.print?.takeIf { file.isPdf }?.let { print -> { print(file) } }
                // The first file arrives with its pages and its seal. Its box is no node, and its layer
                // makes none.
                Box(if (first) wide.layered(arrival.sheet) else wide) {
                    if (single) {
                        // The file on top of its pages.
                        Sheet(
                            Modifier
                                .fillMaxWidth()
                                .stack(if (file.isPdf) stackCount(file.pageCount) else 0, fan = arrival.fan),
                            color = Usugami.colors.sheetTop,
                        ) {
                            FileRow(file, showOpen = false, canOpen = !marking, onOpen = { actions.open(file) }, onPrint = onPrint, sealed = true)
                        }
                    } else {
                        // Rows of one sheet, the first on top of the others' pages. Each keeps the node
                        // its card was.
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .stack(if (first) 2 else 0, fan = arrival.fan)
                                .sheetSlice(index, files.size, color = Usugami.colors.sheetTop)
                                .semantics { isTraversalGroup = true },
                        ) {
                            if (saveAs != null) {
                                OwnFileRow(
                                    file,
                                    saved = file.name in savedFiles,
                                    sealed = first,
                                    onOpen = { actions.open(file) },
                                    onShare = actions.shareOne?.let { share -> { share(file) } },
                                    onSaveToDownloads = actions.saveOneToDownloads?.let { save -> { save(file) } },
                                    onSaveAs = { saveAs(file) },
                                    onPrint = onPrint,
                                    saveMenu = saveMenu,
                                    canOpen = !marking,
                                    canShare = zipProgress == null && !marking,
                                    canSave = idle,
                                    // Reading the PDF doesn't disturb a save; it is never read while the mark rewrites it.
                                    canPrint = !marking,
                                )
                            } else {
                                FileRow(file, showOpen = true, canOpen = !marking, onOpen = { actions.open(file) }, onPrint = onPrint, sealed = first)
                            }
                        }
                    }
                    if (first) {
                        // Across the top edge at the end, outside the row's contents.
                        Seal(Modifier.align(Alignment.TopEnd).offset(x = (-16).dp, y = (-22).dp).layered(arrival.seal), check = arrival.check)
                    }
                }
            }
            if (withMark && single) {
                item(key = "mark") { markCard(wide.padding(top = 12.dp)) }
            }
            if (text != null) {
                item(key = "text") {
                    ResultTextCard(text, enabled = idle, onCopy = { actions.copyText?.invoke() }, modifier = wide.padding(top = 12.dp))
                }
            }
            item(key = "actions") {
                Column(wide) {
                    if (note != null) {
                        Text(
                            note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp, top = 12.dp, end = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    if (single) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrimaryButton(onClick = { actions.open(files[0]) }, modifier = Modifier.weight(1f), enabled = !marking, contentPadding = ButtonWithGlyphPadding) {
                                ButtonGlyph(Icons.AutoMirrored.Rounded.OpenInNew)
                                HalfWidthLabel(stringResource(R.string.open))
                            }
                            TonalButton(onClick = actions.share, modifier = Modifier.weight(1f), enabled = !marking, contentPadding = ButtonWithGlyphPadding) {
                                ButtonGlyph(Icons.Rounded.Share)
                                HalfWidthLabel(stringResource(R.string.share))
                            }
                        }
                    } else {
                        PrimaryButton(
                            onClick = actions.share,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = zipProgress == null && !marking,
                            contentPadding = ButtonWithGlyphPadding,
                        ) {
                            ButtonGlyph(Icons.Rounded.Share)
                            // Across the screen, a long label takes a second line.
                            Text(stringResource(R.string.share_all), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    // Where 2.0.1 had buttons on the ground: a sheet drawn round their rows, no node of its own.
                    Sheet(Modifier.fillMaxWidth(), group = false) {
                        DividedColumn {
                            actions.saveToDownloads?.let { save ->
                                ActionRow(Icons.Rounded.Download, stringResource(R.string.save_to_downloads), enabled = idle, onClick = save)
                            }
                            ActionRow(
                                Icons.Rounded.SaveAs,
                                stringResource(if (single) R.string.save_as else R.string.save_all_to_folder),
                                enabled = idle,
                                onClick = actions.saveAs,
                            )
                            // A row of its own: a third button beside Open and Share wouldn't fit longer languages.
                            if (single) {
                                actions.print?.takeIf { files[0].isPdf }?.let { print ->
                                    ActionRow(Icons.Rounded.Print, stringResource(R.string.print), enabled = !marking) { print(files[0]) }
                                }
                            }
                            if (!single) ZipRow(enabled = idle, open = zipMenu, onShare = actions.shareZip, onSave = actions.saveZip)
                        }
                    }
                    AnimatedVisibility(
                        visible = !saved,
                        enter = Motion.sectionEnter(),
                        exit = Motion.sectionExit(),
                        label = "notSavedNote",
                    ) {
                        Text(
                            stringResource(R.string.not_saved_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp, top = 12.dp, end = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    // Not while saving: starting over deletes the files being saved.
                    QuietButton(
                        onClick = { if (saved) actions.startOver() else confirmStartOver = true },
                        enabled = !busy,
                        contentPadding = ButtonWithGlyphPadding,
                    ) {
                        ButtonGlyph(Icons.Rounded.RestartAlt)
                        Text(stringResource(R.string.start_over))
                    }
                }
            }
        }
    }

    if (confirmStartOver) {
        UsugamiDialog(
            onDismissRequest = { confirmStartOver = false },
            title = { Text(stringResource(R.string.start_over_title)) },
            text = { Text(stringResource(R.string.not_saved_note)) },
            confirmButton = {
                QuietButton(danger = true, onClick = {
                    confirmStartOver = false
                    actions.startOver()
                }) { Text(stringResource(R.string.start_over)) }
            },
            dismissButton = { QuietButton(onClick = { confirmStartOver = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** "Share or save as ZIP": a menu with the two ways, under the row. [open] holds whether the menu is open. */
@Composable
private fun ZipRow(enabled: Boolean, open: MutableState<Boolean>, onShare: () -> Unit, onSave: () -> Unit) {
    var menu by open
    Box(Modifier.fillMaxWidth()) {
        ActionRow(Icons.Rounded.FolderZip, stringResource(R.string.zip_button), enabled = enabled) { menu = true }
        // The items can still be tapped while the menu fades out: only the first tap counts.
        DropdownMenu(expanded = menu && enabled, onDismissRequest = { menu = false }) {
            MenuItem(
                text = { Text(stringResource(R.string.zip_share)) },
                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                onClick = {
                    if (menu) {
                        menu = false
                        onShare()
                    }
                },
            )
            MenuItem(
                text = { Text(stringResource(R.string.zip_save)) },
                leadingIcon = { Icon(Icons.Rounded.SaveAs, contentDescription = null) },
                onClick = {
                    if (menu) {
                        menu = false
                        onSave()
                    }
                },
            )
        }
    }
}

/**
 * Making a ZIP file of a result's PDFs: how many of the PDFs are in, and Cancel, while [progress] is
 * set. It shows over whichever screen shows, as a ZIP file being saved goes on when images shared
 * meanwhile open the editor. A small ZIP file is made in a moment: the dialog only shows for one that
 * takes a while.
 */
@Composable
fun ZipProgressDialog(progress: ZipProgress?, onCancel: () -> Unit) {
    if (progress != null) {
        var show by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(ZIP_DIALOG_DELAY_MS)
            show = true
        }
        if (show) ZipDialog(progress, onCancel)
    }
}

/** Making the ZIP file: how many of the PDFs are in, and Cancel. */
@Composable
private fun ZipDialog(progress: ZipProgress, onCancel: () -> Unit) {
    val fraction by animateFloatAsState(targetValue = progress.fraction, animationSpec = Motion.medium(), label = "zip progress")
    UsugamiDialog(
        onDismissRequest = {},
        // The screen stays on while it shows, as for every job (see ProgressDialog).
        modifier = Modifier.keepScreenOn(),
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.zip_making)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LinearProgress(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                Text(pluralStringResource(R.plurals.progress_files, progress.totalFiles, progress.files, progress.totalFiles), style = Usugami.type.tabular(LocalTextStyle.current))
            }
        },
        confirmButton = {},
        dismissButton = { QuietButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val ZIP_DIALOG_DELAY_MS = 400L

/** The heading over a result of [kind]: one file ([single]) or several. */
@StringRes
private fun resultHeading(kind: OutputType, single: Boolean): Int = when (kind) {
    OutputType.PDF -> if (single) R.string.result_heading_one else R.string.result_heading_many
    OutputType.JPEG, OutputType.PNG -> if (single) R.string.result_heading_image_one else R.string.result_heading_image_many
    OutputType.TEXT -> if (single) R.string.result_heading_text_one else R.string.result_heading_text_many
    OutputType.EPUB -> if (single) R.string.result_heading_epub_one else R.string.result_heading_epub_many
    OutputType.DOCX -> if (single) R.string.result_heading_word_one else R.string.result_heading_word_many
}

/**
 * A result's arrival, in about 0.7 s: the headline rises into place, the first file comes down onto
 * its place, its pages fan out under it one after the other, and the seal lands on it and is felt,
 * its tick drawn last. Only these move, in layers and while drawing: every control is in its place
 * and live from the first frame, for a screen reader and the device tests too. Made at rest when it
 * has played already ([play] false). Each part runs from 0 (where it starts) to 1 (at rest).
 */
private class Arrival(play: Boolean) {
    private val start = if (play) 0f else 1f
    private val headlineIn = Animatable(start)
    private val headlineUp = Animatable(start)
    private val sheetIn = Animatable(start)
    private val sheetDown = Animatable(start)
    private val fans = List(2) { Animatable(start) }
    private val sealIn = Animatable(start)
    private val sealDown = Animatable(start)
    private val tick = Animatable(start)

    /** The headline's layer: it comes up 8 dp as it fades in. */
    val headline: GraphicsLayerScope.() -> Unit = {
        alpha = headlineIn.value
        translationY = (1f - headlineUp.value) * 8.dp.toPx()
    }

    /** The first file's layer: it comes down 20 dp from a little larger as it fades in. */
    val sheet: GraphicsLayerScope.() -> Unit = {
        val away = 1f - sheetDown.value
        alpha = sheetIn.value
        translationY = -away * 20.dp.toPx()
        scaleX = 1f + 0.03f * away
        scaleY = scaleX
    }

    /** The seal's layer: it lands from 1.6 times its size. */
    val seal: GraphicsLayerScope.() -> Unit = {
        alpha = sealIn.value
        scaleX = 1f + 0.6f * (1f - sealDown.value)
        scaleY = scaleX
    }

    /** How far each sheet under the first file has fanned out. */
    val fan: (Int) -> Float = { index -> fans[index].value }

    /** How much of the seal's tick is drawn. */
    val check: () -> Float = { tick.value }

    /** Plays it all, timed from now, and has the seal felt as it lands. */
    suspend fun play(haptics: Haptics) {
        // With Android's "Remove animations" it is all there at once, and the seal is still felt.
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) {
            for (part in listOf(headlineIn, headlineUp, sheetIn, sheetDown, sealIn, sealDown, tick) + fans) part.snapTo(1f)
            haptics.confirm()
            return
        }
        coroutineScope { playTimed(haptics) }
    }

    private fun CoroutineScope.playTimed(haptics: Haptics) {
        launch {
            delay(120)
            launch { headlineIn.animateTo(1f, Motion.appear()) }
            headlineUp.animateTo(1f, Motion.move(0.001f))
        }
        launch {
            delay(180)
            launch { sheetIn.animateTo(1f, tween(100)) }
            sheetDown.animateTo(1f, Motion.settle(0.001f))
        }
        launch {
            delay(260)
            fans[0].animateTo(1f, Motion.settle(0.001f))
        }
        launch {
            delay(320)
            fans[1].animateTo(1f, Motion.settle(0.001f))
        }
        launch {
            delay(520)
            sealIn.snapTo(1f)
            sealDown.animateTo(1f, Motion.press(0.001f))
            haptics.confirm()
        }
        launch {
            delay(560)
            tick.animateTo(1f, tween(160))
        }
    }
}

/** The icon a file of this type shows beside its name: a PDF, an image, a text file, an e-book or a Word document (as Home's EPUB to PDF and Word to PDF show). */
internal val OutputType.icon: ImageVector
    get() = when (this) {
        OutputType.PDF -> Icons.Rounded.PictureAsPdf
        OutputType.JPEG, OutputType.PNG -> Icons.Rounded.Image
        OutputType.TEXT -> Icons.AutoMirrored.Rounded.TextSnippet
        OutputType.EPUB -> Icons.Rounded.AutoStories
        OutputType.DOCX -> Icons.Rounded.Description
    }

/**
 * A file of the result, with its own Open (and Print, for a PDF on a phone that prints) when there are
 * several ([showOpen]); a single file has the wide buttons under it instead. [sealed] on the row the
 * seal lies over.
 */
@Composable
private fun FileRow(file: PdfFile, showOpen: Boolean, canOpen: Boolean, onOpen: () -> Unit, onPrint: (() -> Unit)?, sealed: Boolean) {
    Row(
        // The seal reaches 22 dp down into the sealed row, so its buttons start below it.
        if (showOpen) Modifier.padding(start = 16.dp, top = if (sealed) 22.dp else 12.dp, bottom = 12.dp, end = 4.dp) else Modifier.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileIcon(file)
        // With buttons at the end of the row, the seal lies above them rather than over the details.
        val after = if (showOpen) 4.dp + 48.dp * (if (onPrint != null) 2 else 1) else 16.dp
        FileDetails(file, Modifier.weight(1f).clearOfSeal(sealed, after))
        if (showOpen) {
            GlyphButton(onClick = onOpen, enabled = canOpen) {
                // One per file, so the label names the file.
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = stringResource(R.string.open_file, file.name))
            }
            if (onPrint != null) {
                GlyphButton(onClick = onPrint, enabled = canOpen) {
                    Icon(Icons.Rounded.Print, contentDescription = stringResource(R.string.print_file, file.name))
                }
            }
        }
    }
}

/** The type of [file] at the start of its row, then the gap before its name. */
@Composable
private fun FileIcon(file: PdfFile) {
    Icon(file.type.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
    Spacer(Modifier.width(16.dp))
}

/**
 * Keeps a row's details from under the seal, which lies across the sheet's top edge 16 dp from its end
 * ([SealRoom] in all): [after] is what lies between the details and that end, the row's padding and
 * any buttons.
 */
private fun Modifier.clearOfSeal(sealed: Boolean, after: Dp = 16.dp) =
    if (sealed) padding(end = (SealRoom - after).coerceAtLeast(0.dp)) else this

/** From the sheet's end edge to the far side of its seal: 16 + 44. */
private val SealRoom = 60.dp

/**
 * [file]'s name, its pages (for a PDF) and size, and how much smaller it was made, or that its
 * original was kept.
 */
@Composable
private fun FileDetails(file: PdfFile, modifier: Modifier = Modifier, saved: Boolean = false) {
    val context = LocalContext.current
    // Read the size once. Start over deletes the files while this screen is still animating away,
    // and reading the size again then would show "0 B".
    val sizeBytes = remember(file) { file.sizeBytes }
    val size = Formatter.formatShortFileSize(context, sizeBytes)
    // An image or a text file shows its size alone: it has no pages to count.
    val details = if (file.isPdf) {
        stringResource(R.string.result_details, pluralStringResource(R.plurals.page_count, file.pageCount, file.pageCount), size)
    } else {
        size
    }
    Column(modifier) {
        Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            details,
            style = Usugami.type.tabular(MaterialTheme.typography.bodySmall),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val percent = Compressor.savedPercent(file.originalBytes, sizeBytes)
        if (percent != null) {
            Text(
                stringResource(R.string.compressed_from, Formatter.formatShortFileSize(context, file.originalBytes), percent),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        } else if (file.keptOriginal && file.sizeTarget?.fits(sizeBytes) != true) {
            Text(stringResource(R.string.original_kept), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Use the current size, including the optional mark if it has since been added.
        file.sizeTarget?.let { target ->
            val fits = target.fits(sizeBytes)
            val label = when {
                !fits && file.mark != null -> R.string.size_marked_over
                !fits -> R.string.size_missed
                file.keptOriginal -> R.string.size_original
                else -> R.string.size_under
            }
            Text(
                stringResource(label, stringResource(R.string.size_mb, target.mb)),
                style = MaterialTheme.typography.bodySmall,
                color = if (fits) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }
        // Compress PDF's Black and white left these pages partly in colour: said for as long as the
        // result shows, the pages as "2,5-7", cut after eight of those with "…".
        val colorPages = file.gray?.colorPages.orEmpty()
        if (colorPages.isNotEmpty()) {
            val pages = remember(colorPages) {
                val parts = PdfPageSelection.format(colorPages).split(',')
                if (parts.size > 8) parts.take(8).joinToString(",") + "…" else parts.joinToString(",")
            }
            Text(
                pluralStringResource(R.plurals.gray_color_left, colorPages.size, colorPages.size, pages),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        AnimatedVisibility(visible = saved, enter = Motion.sectionEnter(), label = "saved mark") {
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.msg_saved), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/**
 * One of several files, with buttons of its own under it: Open, Share, Save, which offers Downloads
 * and "Save as" (or goes straight to "Save as" where Android has no Downloads to save to), and Print
 * for a PDF on a phone that prints ([onPrint]). [saved] marks it once it has been saved, on its own or
 * with the others. [saveMenu] holds the name of the file whose menu is open.
 */
@Composable
private fun OwnFileRow(
    file: PdfFile,
    saved: Boolean,
    sealed: Boolean,
    onOpen: () -> Unit,
    onShare: (() -> Unit)?,
    onSaveToDownloads: (() -> Unit)?,
    onSaveAs: () -> Unit,
    onPrint: (() -> Unit)?,
    saveMenu: MutableState<String?>,
    canOpen: Boolean,
    canShare: Boolean,
    canSave: Boolean,
    canPrint: Boolean,
) {
    Column {
        Row(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            FileIcon(file)
            FileDetails(file, Modifier.weight(1f).clearOfSeal(sealed), saved = saved)
        }
        // Under the details and across the sheet, so a long name, a long translation or a large font
        // size wraps the buttons onto another line instead of squeezing the name, and the four fit on
        // one line on most phones. Each names its file for a screen reader.
        val openLabel = stringResource(R.string.open_file, file.name)
        val shareLabel = stringResource(R.string.share_file, file.name)
        val saveLabel = stringResource(R.string.save_file, file.name)
        val printLabel = stringResource(R.string.print_file, file.name)
        FlowRow(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp)) {
            QuietButton(onClick = onOpen, enabled = canOpen, contentPadding = RowButtonPadding, modifier = Modifier.semantics { contentDescription = openLabel }) {
                RowButtonContent(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.open))
            }
            if (onShare != null) {
                QuietButton(onClick = onShare, enabled = canShare, contentPadding = RowButtonPadding, modifier = Modifier.semantics { contentDescription = shareLabel }) {
                    RowButtonContent(Icons.Rounded.Share, stringResource(R.string.share))
                }
            }
            // Read when tapped, not when drawn: a second tap before the screen is drawn again finds it closed.
            fun menuOpen() = saveMenu.value == file.name
            Box {
                QuietButton(
                    // With Downloads to save to, a menu offers it and "Save as"; otherwise "Save as" opens.
                    onClick = { if (onSaveToDownloads != null) saveMenu.value = file.name else onSaveAs() },
                    enabled = canSave,
                    contentPadding = RowButtonPadding,
                    modifier = Modifier.semantics { contentDescription = saveLabel },
                ) {
                    RowButtonContent(Icons.Rounded.Download, stringResource(R.string.save))
                }
                // The items can still be tapped while the menu fades out: only the first tap counts.
                DropdownMenu(expanded = menuOpen() && canSave, onDismissRequest = { if (menuOpen()) saveMenu.value = null }) {
                    MenuItem(
                        text = { Text(stringResource(R.string.save_to_downloads)) },
                        leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                        onClick = {
                            if (menuOpen()) {
                                saveMenu.value = null
                                onSaveToDownloads?.invoke()
                            }
                        },
                    )
                    MenuItem(
                        text = { Text(stringResource(R.string.save_as)) },
                        leadingIcon = { Icon(Icons.Rounded.SaveAs, contentDescription = null) },
                        onClick = {
                            if (menuOpen()) {
                                saveMenu.value = null
                                onSaveAs()
                            }
                        },
                    )
                }
            }
            if (onPrint != null) {
                QuietButton(onClick = onPrint, enabled = canPrint, contentPadding = RowButtonPadding, modifier = Modifier.semantics { contentDescription = printLabel }) {
                    RowButtonContent(Icons.Rounded.Print, stringResource(R.string.print))
                }
            }
        }
    }
}

/** Narrower than a text button's own, so the four fit on one line on most phones. */
private val RowButtonPadding = PaddingValues(horizontal = 6.dp)

@Composable
private fun RowButtonContent(icon: ImageVector, text: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(4.dp))
    Text(text)
}

/**
 * A one-word label beside another button: with a large font size or a long translation it shrinks
 * to fit, smaller than other labels if it must (Portuguese "Compartilhar" with font size 130% on a
 * narrow phone), and isn't cut off.
 */
@Composable
private fun HalfWidthLabel(text: String) {
    Text(
        text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = WholeWordsAutoSize(MaterialTheme.typography.labelLarge.fontSize),
    )
}

/** One of the ways to keep the result, a row of the sheet under Open and Share. */
@Composable
private fun ActionRow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    SheetRow(onClick = onClick, enabled = enabled, icon = icon, minHeight = 52.dp, role = Role.Button) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
