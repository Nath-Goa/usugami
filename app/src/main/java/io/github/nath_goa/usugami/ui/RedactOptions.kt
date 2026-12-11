package io.github.nath_goa.usugami.ui

import android.view.inputmethod.EditorInfo
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.East
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.North
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.West
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.PageLines
import io.github.nath_goa.usugami.core.RedactBox
import io.github.nath_goa.usugami.core.Redaction
import io.github.nath_goa.usugami.data.PdfInput
import io.github.nath_goa.usugami.ui.kit.ButtonGlyph
import io.github.nath_goa.usugami.ui.kit.ButtonWithGlyphPadding
import io.github.nath_goa.usugami.ui.kit.GlyphButton
import io.github.nath_goa.usugami.ui.kit.LinearProgress
import io.github.nath_goa.usugami.ui.kit.PaperButton
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.SectionHeading
import io.github.nath_goa.usugami.ui.kit.Sheet
import io.github.nath_goa.usugami.ui.kit.SheetDivider
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog
import io.github.nath_goa.usugami.ui.kit.WellField
import io.github.nath_goa.usugami.ui.kit.paperEdge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

// Redact PDF's options: Find text, the page, and the boxes on it. They sit in PdfToolScreen's
// column, between the PDF and the file name. The boxes, the page and the chosen box live in the
// view model's saved state, so they survive rotation, process death and the result screen.

/** A box drawn smaller than this on the screen, either way, is taken for a slip and dropped. */
private val MIN_DRAWN = 6.dp

@Composable
internal fun RedactOptions(input: PdfInput, vm: PdfToolsViewModel) {
    val view by vm.previewView.collectAsStateWithLifecycle()
    val boxes by vm.redactBoxes.collectAsStateWithLifecycle()
    val page by vm.redactPage.collectAsStateWithLifecycle()
    val selected by vm.redactSelected.collectAsStateWithLifecycle()
    val finding by vm.finding.collectAsStateWithLifecycle()
    val everyPage by vm.redactEveryPage.collectAsStateWithLifecycle()
    val wholeLines by vm.redactWholeLines.collectAsStateWithLifecycle()
    val lines by vm.redactLines.collectAsStateWithLifecycle()
    LaunchedEffect(input.id) { vm.preparePreview(input) }
    val pageIndex = page.coerceIn(0, input.pageCount - 1)
    var query by rememberSaveable(input.id) { mutableStateOf("") }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    // The page last drawn stays while the next one is drawn; the boxes show only on their own page.
    var rendered by remember(view?.path) { mutableStateOf<RenderedPage?>(null) }
    // A page Android can't draw: it can't be redacted either, so the preview says so.
    var failedPage by remember(view?.path) { mutableIntStateOf(-1) }
    // Every page's size as shown, exactly, from the PDF itself: the page is drawn again exactly that
    // big once it is known, as the redacted pages are, so a box covers on the screen what it hides.
    val sizes by produceState<List<Pair<Float, Float>>?>(null, view?.path) { value = view?.let { vm.shownPageSizes(it) } }
    LaunchedEffect(view?.path, pageIndex, sizes) {
        val source = view ?: return@LaunchedEffect
        val drawn = withContext(Dispatchers.IO) { renderShownPage(source, pageIndex, 1400, sizes?.getOrNull(pageIndex)) }
        if (drawn != null) rendered = drawn else failedPage = pageIndex
    }
    val current = rendered?.takeIf { it.index == pageIndex }

    Text(
        stringResource(R.string.redact_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp),
    )
    FindText(query, onQuery = { query = it }, finding, enabled = view != null, onFind = { vm.findText(query) })
    // The pages Find text couldn't read all of, kept for the PDF: the user must look at them.
    val unread by vm.redactUnread.collectAsStateWithLifecycle()
    val unreadPages = unread.filter { it in 0 until input.pageCount }
    // While the notice slides away it keeps saying what it said.
    val listed = freezeWhen(unreadPages.isEmpty(), unreadPages)
    AnimatedVisibility(visible = unreadPages.isNotEmpty(), enter = pdfSectionEnter(), exit = pdfSectionExit(), label = "unread pages") {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.padding(horizontal = 8.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (listed.size >= input.pageCount) stringResource(R.string.redact_find_unread_all)
                else pluralStringResource(R.plurals.redact_find_unread, listed.size, Redaction.pageList(listed)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (input.pageCount > 1) {
        SectionHeading(stringResource(R.string.redact_page), top = 8.dp, bottom = 0.dp)
        PageStrip(
            view ?: input, pageIndex, onSelect = vm::showRedactPage,
            marked = boxes.mapTo(HashSet()) { it.page }, markedLabel = stringResource(R.string.redact_page_marked),
        )
    }
    SectionHeading(stringResource(R.string.redact_mark), top = 8.dp, bottom = 0.dp)
    val chosen = boxes.getOrNull(selected)?.takeIf { it.page == pageIndex }
    // While the controls animate away they keep showing the box they were for.
    val shown = freezeWhen(chosen == null, chosen)
    // The controls for the chosen box come right under the page, and carry the gap above them, so
    // the gap opens and closes with them.
    Column {
        BoxEditor(
            rendered, ready = current != null, failed = current == null && failedPage == pageIndex, pageIndex, boxes, selected, wholeLines, lines[pageIndex],
            onSelect = vm::selectRedactBox, onAdd = vm::addRedactBox, onChange = vm::changeRedactBox,
        )
        Text(
            stringResource(R.string.redact_mark_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp).fillMaxWidth(),
        )
        AnimatedVisibility(visible = chosen != null, enter = pdfSectionEnter(), exit = pdfSectionExit(), label = "box controls") {
            if (shown != null) {
                BoxControls(
                    shown,
                    onStep = { step -> if (chosen != null) vm.stepChosenRedactBox(step) },
                    onDelete = { if (chosen != null) vm.deleteChosenRedactBox() },
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
    // Remove all goes under Add box when the two don't fit side by side (German with a large font
    // size), each with its words whole and at the font size chosen.
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        // Boxes can be added and then moved and sized with buttons, without drawing.
        PaperButton(
            onClick = {
                val width = current?.width ?: 595f
                val height = current?.height ?: 842f
                vm.addRedactBox(Redaction.default(pageIndex, width, height, boxes.count { it.page == pageIndex }))
            },
            enabled = current != null,
            contentPadding = ButtonWithGlyphPadding,
        ) {
            ButtonGlyph(Icons.Rounded.Add)
            Text(stringResource(R.string.redact_add_box))
        }
        // On a line of its own, it opens and closes its line as it comes and goes.
        AnimatedVisibility(
            visible = boxes.isNotEmpty(),
            enter = fadeIn(Motion.short()) + expandVertically(Motion.short()),
            exit = fadeOut(Motion.short()) + shrinkVertically(Motion.short()),
            label = "remove all",
        ) {
            QuietButton(onClick = { confirmClear = true }, danger = true) { Text(stringResource(R.string.redact_remove_all)) }
        }
    }

    // Two ways to hide more than the boxes do. Each says what it costs, so neither is on unasked.
    SectionHeading(stringResource(R.string.redact_more), top = 8.dp, bottom = 0.dp)
    Sheet(Modifier.fillMaxWidth()) {
        RedactSwitch(R.string.redact_whole_lines, R.string.redact_whole_lines_hint, wholeLines, vm::setRedactWholeLines)
        SheetDivider()
        RedactSwitch(R.string.redact_every_page, R.string.redact_every_page_hint, everyPage, vm::setRedactEveryPage)
    }

    if (confirmClear) {
        UsugamiDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.redact_remove_all_title)) },
            text = { Text(pluralStringResource(R.plurals.redact_remove_all_body, boxes.size, boxes.size)) },
            confirmButton = {
                QuietButton(danger = true, onClick = {
                    vm.clearRedactBoxes()
                    confirmClear = false
                }) { Text(stringResource(R.string.redact_remove_all)) }
            },
            dismissButton = { QuietButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** A switch with its name and, under it, what turning it on does and costs: one thing to press, read as one. */
@Composable
private fun RedactSwitch(@StringRes title: Int, @StringRes hint: Int, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = on, onCheckedChange = null)
    }
}

/** A word or phrase to box on every page, with a button and the keyboard's search key to find it. */
@Composable
private fun FindText(query: String, onQuery: (String) -> Unit, finding: Boolean, enabled: Boolean, onFind: () -> Unit) {
    val focus = LocalFocusManager.current
    val canFind = enabled && !finding && query.isNotBlank()
    val find = {
        if (canFind) {
            focus.clearFocus()
            onFind()
        }
    }
    WithoutKeyboardLearning {
    WellField(
        value = query,
        onValueChange = onQuery,
        label = { Text(stringResource(R.string.redact_find)) },
        supportingText = {
            // While searching, a bar takes the place of the hint, so the field doesn't jump.
            if (finding) LinearProgress(Modifier.fillMaxWidth().padding(vertical = 6.dp))
            else Text(stringResource(R.string.redact_find_hint))
        },
        trailingIcon = {
            GlyphButton(onClick = find, enabled = canFind) {
                Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.redact_find_action))
            }
        },
        singleLine = true,
        // What is typed here is what is to be hidden: no corrections, which would send it to the keyboard's dictionary.
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onSearch = { find() }),
        modifier = Modifier.fillMaxWidth(),
    )
    }
}

/**
 * Text fields in [content] ask the keyboard not to learn from what is typed into them (its
 * "incognito" mode): the words typed into Find text are the ones to be hidden, and a keyboard
 * would otherwise add a name or a number to its suggestions, and some sync those between devices.
 * A keyboard is free to ignore the request; Gboard and the other common ones honour it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun WithoutKeyboardLearning(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, next ->
            next.startInputMethod(
                PlatformTextInputMethodRequest { attributes ->
                    request.createInputConnection(attributes).also { attributes.imeOptions = attributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
                },
            )
        },
        content = content,
    )
}

/**
 * A box being drawn ([index] -1), or box [was] (at [index] when touched) being moved or resized,
 * shown as it goes and saved when the finger lifts.
 */
private class Draft(val index: Int, val was: RedactBox?, val box: RedactBox)

/**
 * [rendered] (once [ready]; [failed] when it can't be drawn) with the boxes on page [pageIndex].
 * Dragging on the page draws a box; dragging a box moves it, and dragging the chosen box's corner
 * handle resizes it; tapping a box chooses it, and tapping elsewhere lets it go. The boxes are
 * see-through here, so what they cover can be checked; they are solid black in the PDF.
 */
@Composable
private fun BoxEditor(
    rendered: RenderedPage?,
    ready: Boolean,
    failed: Boolean,
    pageIndex: Int,
    boxes: List<RedactBox>,
    selected: Int,
    wholeLines: Boolean,
    lines: PageLines?,
    onSelect: (Int) -> Unit,
    onAdd: (RedactBox) -> Unit,
    onChange: (index: Int, was: RedactBox, box: RedactBox) -> Unit,
) {
    val latestBoxes by rememberUpdatedState(boxes)
    val latestSelected by rememberUpdatedState(selected)
    var draft by remember { mutableStateOf<Draft?>(null) }
    val onPage = boxes.indices.filter { boxes[it].page == pageIndex }
    val chosen = selected.takeIf { it in onPage }
    val frame = Usugami.colors.paperInk
    val description = pluralStringResource(R.plurals.redact_preview_description, onPage.size, pageIndex + 1, onPage.size)
    val chosenLabel = chosen?.let { stringResource(R.string.redact_box_chosen, onPage.indexOf(it) + 1, onPage.size) }
    val nextLabel = stringResource(R.string.redact_next_box)
    // Until the page has been drawn, an A4 page stands in for it.
    val aspect = rendered?.let { it.width / it.height } ?: (595f / 842f)
    // A tall page is at most 440 dp high, and less in landscape, so the whole page fits on the screen.
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val tallest = min(440.dp, max(240.dp, windowHeight - 180.dp))
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = min(maxWidth, tallest * aspect)
        // Real paper: its edge outside, and what is drawn kept to the page.
        Box(Modifier.size(width, width / aspect).paperEdge().clipToBounds().background(Color.White)) {
            Canvas(
                Modifier
                    .matchParentSize()
                    // A box drawn from the page's edge draws, instead of going back.
                    .systemGestureExclusion()
                    .semantics {
                        contentDescription = description
                        if (chosenLabel != null) stateDescription = chosenLabel
                        // Choosing a box without seeing it: a screen reader steps through them.
                        if (onPage.isNotEmpty()) {
                            customActions = listOf(
                                CustomAccessibilityAction(nextLabel) {
                                    val at = onPage.indexOf(latestSelected)
                                    onSelect(onPage[(at + 1) % onPage.size])
                                    true
                                },
                            )
                        }
                    }
                    .pointerInput(pageIndex, ready) {
                        if (!ready) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val start = Offset(down.position.x / w, down.position.y / h)
                            val all = latestBoxes
                            val current = all.getOrNull(latestSelected)?.takeIf { it.page == pageIndex }
                            val handle = current != null &&
                                hypot(down.position.x - current.right * w, down.position.y - current.bottom * h) <= 24.dp.toPx()
                            val reach = 12.dp.toPx()
                            val hit = if (handle) latestSelected else Redaction.hit(all, pageIndex, start.x, start.y, reach / w, reach / h)
                            // The page doesn't scroll the screen: drags on it draw.
                            down.consume()
                            // Where the box touched is now: another finger may have deleted it
                            // meanwhile, and another box taken its place, which isn't chosen or
                            // changed; or deleted a box before it, which moved it up the list.
                            fun touched() = if (hit < 0) -1 else Redaction.find(latestBoxes, hit, all[hit])
                            val moved = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                            if (moved == null) {
                                val now = touched()
                                if (hit < 0 || now >= 0) onSelect(now)
                                return@awaitEachGesture
                            }
                            fun at(position: Offset) = Offset(position.x / w, position.y / h)
                            fun shaped(position: Offset): Draft {
                                val p = at(position)
                                return when {
                                    handle -> Draft(hit, all[hit], Redaction.withCorner(all[hit], p.x, p.y))
                                    hit >= 0 -> Draft(hit, all[hit], Redaction.moved(all[hit], p.x - start.x, p.y - start.y))
                                    else -> Draft(-1, null, Redaction.between(pageIndex, start.x, start.y, p.x, p.y))
                                }
                            }
                            if (hit >= 0) touched().takeIf { it >= 0 }?.let(onSelect)
                            draft = shaped(moved.position)
                            try {
                                val finished = drag(moved.id) { change ->
                                    draft = shaped(change.position)
                                    change.consume()
                                }
                                val result = draft
                                if (finished && result != null) {
                                    if (result.was != null) {
                                        onChange(result.index, result.was, result.box)
                                    } else if (result.box.width * w >= MIN_DRAWN.toPx() && result.box.height * h >= MIN_DRAWN.toPx()) {
                                        onAdd(result.box)
                                    }
                                }
                            } finally {
                                draft = null
                            }
                        }
                    },
            ) {
                if (ready && rendered != null) drawImage(rendered.image, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
                if (!ready) return@Canvas
                val editing = draft
                // The box being moved or resized shows where the finger has it, until another finger
                // changes or deletes it: then the drag is over, and the box shows as it is now.
                val dragged = editing?.was?.let { Redaction.find(boxes, editing.index, it) } ?: -1
                for (index in onPage) {
                    val box = if (editing != null && index == dragged) editing.box else boxes[index]
                    drawBox(box, chosen = index == chosen, frame, wholeLines, lines)
                }
                if (editing != null && editing.was == null) drawBox(editing.box, chosen = true, frame, wholeLines, lines)
            }
            if (failed) {
                Text(
                    stringResource(R.string.redact_page_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Black,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            } else if (!ready) {
                LinearProgress(Modifier.align(Alignment.Center).width(120.dp))
            }
        }
    }
}

/**
 * A box as the preview shows it: dark but see-through, outlined, and framed with a handle when
 * chosen. With [wholeLines] the dark goes along the whole lines the box lies on, from edge to edge
 * of the page, as the saved box will (see [Redaction.wholeLines], which says it from the box and the
 * [lines] of its page, whoever drew it); on lines running both ways it is both bands, dark once where
 * they cross. The outline, the frame and the handle stay where the box was drawn, which is what a
 * finger moves and sizes.
 */
private fun DrawScope.drawBox(box: RedactBox, chosen: Boolean, frame: Color, wholeLines: Boolean, lines: PageLines?) {
    val topLeft = Offset(box.left * size.width, box.top * size.height)
    val boxSize = Size(box.width * size.width, box.height * size.height)
    val dark = if (wholeLines) Redaction.wholeLines(box, lines) else listOf(box)
    val shade = Color.Black.copy(alpha = 0.55f)
    if (dark.size == 1) {
        drawRect(shade, Offset(dark[0].left * size.width, dark[0].top * size.height), Size(dark[0].width * size.width, dark[0].height * size.height))
    } else {
        // Two bands made one shape: where they cross they must not be dark twice.
        val bands = dark.map { band ->
            Path().apply { addRect(Rect(band.left * size.width, band.top * size.height, band.right * size.width, band.bottom * size.height)) }
        }
        drawPath(bands.reduce { all, band -> Path.combine(PathOperation.Union, all, band) }, shade)
    }
    // The outline is drawn inside the box: a line on its edge would cover, on the screen only, a
    // strip beside the box that the saved PDF shows.
    val line = 1.dp.toPx()
    if (boxSize.width > line && boxSize.height > line) {
        drawRect(Color.Black, Offset(topLeft.x + line / 2, topLeft.y + line / 2), Size(boxSize.width - line, boxSize.height - line), style = Stroke(line))
    }
    if (!chosen) return
    val gap = 3.dp.toPx()
    drawRect(
        frame,
        topLeft = Offset(topLeft.x - gap, topLeft.y - gap),
        size = Size(boxSize.width + 2 * gap, boxSize.height + 2 * gap),
        style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
    )
    // The corner to drag to resize it.
    val corner = Offset(topLeft.x + boxSize.width, topLeft.y + boxSize.height)
    drawCircle(Color.White, radius = 7.dp.toPx(), center = corner)
    drawCircle(frame, radius = 5.dp.toPx(), center = corner)
}

/**
 * Buttons that move, size and delete the chosen box, a step at a time: for those who can't drag.
 * [onStep] applies a step to the box as it is at that moment, which may be further on than [box],
 * the one last shown: quick presses each take a step.
 */
@Composable
private fun BoxControls(box: RedactBox, onStep: ((RedactBox) -> RedactBox) -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val step = Redaction.STEP
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // The steps and the sizes, on one sheet. Before, these lay bare on the ground: the sheet is only drawn.
        Sheet(Modifier.fillMaxWidth(), group = false) {
            Unmirrored {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center) {
                    StepButton(Icons.Rounded.West, R.string.redact_move_left, { Redaction.moved(it, -step, 0f) }, box, onStep)
                    StepButton(Icons.Rounded.North, R.string.redact_move_up, { Redaction.moved(it, 0f, -step) }, box, onStep)
                    StepButton(Icons.Rounded.South, R.string.redact_move_down, { Redaction.moved(it, 0f, step) }, box, onStep)
                    StepButton(Icons.Rounded.East, R.string.redact_move_right, { Redaction.moved(it, step, 0f) }, box, onStep)
                }
            }
            SheetDivider()
            // Width and height each stay together, one under the other on a narrow screen.
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.redact_width), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.clearAndSetSemantics {})
                    StepButton(Icons.Rounded.Remove, R.string.redact_narrower, { Redaction.resized(it, -step, 0f) }, box, onStep)
                    StepButton(Icons.Rounded.Add, R.string.redact_wider, { Redaction.resized(it, step, 0f) }, box, onStep)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.redact_height), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.clearAndSetSemantics {})
                    StepButton(Icons.Rounded.Remove, R.string.redact_shorter, { Redaction.resized(it, 0f, -step) }, box, onStep)
                    StepButton(Icons.Rounded.Add, R.string.redact_taller, { Redaction.resized(it, 0f, step) }, box, onStep)
                }
            }
        }
        QuietButton(onClick = onDelete, danger = true, contentPadding = ButtonWithGlyphPadding, modifier = Modifier.padding(top = 8.dp)) {
            ButtonGlyph(Icons.Rounded.Delete)
            Text(stringResource(R.string.redact_delete_box))
        }
    }
}

/** Changes the box by [step]; off once the box can't go further that way. */
@Composable
private fun StepButton(
    icon: ImageVector,
    @StringRes label: Int,
    step: (RedactBox) -> RedactBox,
    current: RedactBox,
    onStep: ((RedactBox) -> RedactBox) -> Unit,
) {
    GlyphButton(onClick = { onStep(step) }, enabled = !Redaction.same(step(current), current)) {
        Icon(icon, contentDescription = stringResource(label))
    }
}
