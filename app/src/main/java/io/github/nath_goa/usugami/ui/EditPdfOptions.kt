package io.github.nath_goa.usugami.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowRightAlt
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.East
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.North
import androidx.compose.material.icons.rounded.PanoramaFishEye
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.Square
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.West
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.EditLayout
import io.github.nath_goa.usugami.core.EditStyle
import io.github.nath_goa.usugami.core.InkItem
import io.github.nath_goa.usugami.core.PageItem
import io.github.nath_goa.usugami.core.PictureItem
import io.github.nath_goa.usugami.core.ShapeItem
import io.github.nath_goa.usugami.core.ShapeKind
import io.github.nath_goa.usugami.core.TextItem
import io.github.nath_goa.usugami.data.PageText
import io.github.nath_goa.usugami.data.PdfInput
import io.github.nath_goa.usugami.ui.kit.GlyphButton
import io.github.nath_goa.usugami.ui.kit.MenuItem
import io.github.nath_goa.usugami.ui.kit.PressIndication
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.Sheet
import io.github.nath_goa.usugami.ui.kit.SheetDivider
import io.github.nath_goa.usugami.ui.kit.Space
import io.github.nath_goa.usugami.ui.kit.TileShape
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog
import io.github.nath_goa.usugami.ui.kit.UsugamiSlider
import io.github.nath_goa.usugami.ui.kit.WellField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

// The reader's Annotate (ReaderAnnotate hosts it; Edit PDF was this screen's tool until 2.0.0): one
// page at a time, large, with what was added drawn on it. A row of tools adds text, shapes and
// pictures (each put in the middle of the page and chosen, ready to move) or turns on drawing with a
// pen or highlighter. The chosen item's controls sit under the page. Everything but drawing itself
// also works with buttons, for those who can't drag.

/** What a touch on the page does: choose and move what was added, or draw. */
internal enum class EditMode { SELECT, PEN, HIGHLIGHTER }

/** Annotate's colours, as ARGB. */
internal enum class EditColor(val argb: Int) {
    BLACK(0xFF000000.toInt()),
    BLUE(0xFF1565C0.toInt()),
    RED(0xFFD32F2F.toInt()),
    GREEN(0xFF2E7D32.toInt()),
    YELLOW(0xFFFFE600.toInt()),
    WHITE(0xFFFFFFFF.toInt()),
}

@StringRes
private fun editColorLabel(color: EditColor): Int = when (color) {
    EditColor.BLACK -> R.string.color_black
    EditColor.BLUE -> R.string.color_blue
    EditColor.RED -> R.string.color_red
    EditColor.GREEN -> R.string.color_green
    EditColor.YELLOW -> R.string.color_yellow
    EditColor.WHITE -> R.string.color_white
}

/** The text dialog adds new text when it is open with this, instead of an item's id. */
private const val NEW_TEXT = -1L

/** Each move button moves the chosen item by this share of the page's shorter side. */
private const val NUDGE = 0.02f

/**
 * Annotate's tools and page for [input], the PDF as it is drawn (its view). The page showing
 * ([pageShown], zero-based; [onPage] asks for another) and the style the next item gets ([style],
 * [onStyle]) are kept by the caller, so Annotate comes back to them. [onPickPicture] opens the photo
 * picker for a picture on the page given; [importing]: a picture is being copied in.
 */
@Composable
internal fun EditPdfOptions(
    input: PdfInput,
    vm: PdfToolsViewModel,
    importing: Boolean,
    pageShown: Int,
    onPage: (Int) -> Unit,
    style: EditStyle,
    onStyle: (EditStyle) -> Unit,
    onPickPicture: (Int) -> Unit,
) {
    val items by vm.editItems.collectAsStateWithLifecycle()
    val selectedId by vm.editSelected.collectAsStateWithLifecycle()
    val canUndo by vm.canUndoEdit.collectAsStateWithLifecycle()
    val canRedo by vm.canRedoEdit.collectAsStateWithLifecycle()
    val page = pageShown.coerceIn(0, input.pageCount - 1)
    var mode by rememberSaveable { mutableStateOf(EditMode.SELECT) }
    // Open with NEW_TEXT or the id of the text being changed.
    var textDialog by rememberSaveable { mutableStateOf<Long?>(null) }
    // Once Save is tapped, nothing more goes on the pages: the PDF is made from them as they were.
    // The screen is covered, but a dialog or menu isn't, so one opened by a tap in the same moment
    // as Save closes.
    val saving by vm.processing.collectAsStateWithLifecycle()
    LaunchedEffect(saving) { if (saving) textDialog = null }

    // Every page's size as shown, exactly, from the PDF itself: items are placed in points on it.
    val sizes by produceState<List<Pair<Float, Float>>?>(null, input.path) { value = vm.shownPageSizes(input) }
    // The page last drawn stays while the next one is drawn, instead of flashing blank.
    var rendered by remember(input.path) { mutableStateOf<RenderedPage?>(null) }
    // Drawn again, exactly that big, once the page's size is known: items go where they show on it.
    LaunchedEffect(input.path, page, sizes) {
        rendered = withContext(Dispatchers.IO) { renderShownPage(input, page, 1400, sizes?.getOrNull(page)) }
    }
    val size = sizes?.getOrNull(page) ?: rendered?.takeIf { it.index == page }?.let { it.width to it.height }
    // Until the page's size is known, an A4 page stands in, and nothing can be added.
    val (pageWidth, pageHeight) = size ?: (595f to 842f)
    val known = size != null

    val onPage = items.filter { it.page == page }
    val selected = onPage.firstOrNull { it.id == selectedId }
    fun showPage(index: Int) {
        onPage(index)
        if (items.firstOrNull { it.id == selectedId }?.page != index) vm.selectEditItem(null)
    }

    if (input.pageCount > 1) {
        PageStrip(input, page, onSelect = ::showPage, marked = items.mapTo(HashSet()) { it.page }, markedLabel = stringResource(R.string.edit_page_edited))
    }
    EditToolbar(
        mode = mode,
        enabled = known,
        importing = importing,
        saving = saving,
        onText = {
            mode = EditMode.SELECT
            textDialog = NEW_TEXT
        },
        onMode = { wanted ->
            mode = if (mode == wanted) EditMode.SELECT else wanted
            vm.selectEditItem(null)
        },
        onShape = { kind, filled ->
            mode = EditMode.SELECT
            val shape = EditLayout.newShape(vm.newEditItemId(), page, kind, filled, style.shapeWidth, style.shapeColor, pageWidth, pageHeight)
            vm.addEditItem(EditLayout.clearOf(shape, onPage, pageWidth, pageHeight))
        },
        onPicture = {
            // Tapped just after Save, before the screen is covered, the picker doesn't open.
            if (!vm.processing.value) {
                mode = EditMode.SELECT
                onPickPicture(page)
            }
        },
    )
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val hint = when {
                mode != EditMode.SELECT -> R.string.edit_hint_draw
                selected != null -> R.string.edit_hint_selected
                onPage.isNotEmpty() -> R.string.edit_hint_select
                else -> R.string.edit_hint_start
            }
            Text(
                stringResource(hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = Space.ground),
            )
            GlyphButton(onClick = { vm.undoEdit()?.let(::showPage) }, enabled = canUndo) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.undo))
            }
            GlyphButton(onClick = { vm.redoEdit()?.let(::showPage) }, enabled = canRedo) {
                Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = stringResource(R.string.redo))
            }
        }
        EditPreview(
            page = rendered,
            pageWidth = pageWidth,
            pageHeight = pageHeight,
            items = onPage,
            selected = selected,
            mode = if (known) mode else EditMode.SELECT,
            style = style,
            description = stringResource(R.string.edit_preview_description, page + 1),
            onSelect = vm::selectEditItem,
            onBegin = vm::beginEditChange,
            onDrag = vm::dragEditItem,
            onEnd = vm::endEditChange,
            onStroke = { points ->
                val highlighter = mode == EditMode.HIGHLIGHTER
                vm.addEditItem(
                    InkItem(
                        vm.newEditItemId(), page, points,
                        if (highlighter) style.highlighterWidth else style.penWidth,
                        if (highlighter) style.highlighterColor else style.penColor,
                        highlighter,
                    ),
                )
            },
            inkRoom = vm::inkRoom,
            onFull = vm::editFull,
        )
    }
    // Covering text with a filled box hides it only on the page as drawn: say so, and what really removes it.
    val covering = onPage.any { it is ShapeItem && it.isBox && it.filled }
    AnimatedVisibility(visible = covering, enter = Motion.sectionEnter(), exit = Motion.sectionExit(), label = "cover hint") {
        Row(Modifier.padding(horizontal = Space.ground), verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.edit_cover_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    EditProperties(
        selected = selected,
        mode = mode,
        style = style,
        pageWidth = pageWidth,
        pageHeight = pageHeight,
        onChange = vm::changeEditItem,
        onMove = { dx, dy -> selected?.let { vm.moveEditItem(it.id, dx, dy, pageWidth, pageHeight) } },
        onBegin = vm::beginEditChange,
        onStep = vm::stepEditItem,
        onEnd = vm::endEditChange,
        onDelete = { selected?.let { vm.removeEditItem(it.id) } },
        onEditText = { selected?.let { textDialog = it.id } },
        onStyle = onStyle,
    )

    val editing = textDialog
    val existing = items.firstOrNull { it.id == editing } as? TextItem
    if (editing != null && editing != NEW_TEXT && existing == null) {
        // The text went (undone, say) while the dialog was open.
        LaunchedEffect(Unit) { textDialog = null }
    } else if (editing != null && !saving) {
        EditTextDialog(
            initial = existing?.text.orEmpty(),
            title = if (existing == null) R.string.edit_text_add else R.string.edit_text_change,
            onDone = { text ->
                // Done tapped again before the dialog has gone adds or changes nothing more.
                if (textDialog == null) return@EditTextDialog
                textDialog = null
                val (unitWidth, unitHeight) = PageText.unitSize(text)
                if (existing == null) {
                    val added = EditLayout.newText(vm.newEditItemId(), page, text, style.textSize, style.textColor, unitWidth, unitHeight, pageWidth, pageHeight)
                    vm.addEditItem(EditLayout.clearOf(added, onPage, pageWidth, pageHeight))
                } else {
                    val (width, height) = sizes?.getOrNull(existing.page) ?: (pageWidth to pageHeight)
                    vm.changeEditItem(EditLayout.onPage(existing.copy(text = text, unitWidth = unitWidth, unitHeight = unitHeight), width, height))
                }
            },
            onDismiss = { textDialog = null },
        )
    }
}

/** Text, Draw, Highlight, Shape and Picture, each an icon over its name. */
@Composable
private fun EditToolbar(
    mode: EditMode,
    enabled: Boolean,
    importing: Boolean,
    saving: Boolean,
    onText: () -> Unit,
    onMode: (EditMode) -> Unit,
    onShape: (ShapeKind, Boolean) -> Unit,
    onPicture: () -> Unit,
) {
    // One sheet, drawn only (2.0.1 had no card here). The tools stand 4 in from its edge, so their
    // rounded press shape follows its corners: 16 − 4 = 12, the tile's radius.
    Sheet(Modifier.fillMaxWidth(), group = false) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(4.dp),
        ) {
            val tool = Modifier.weight(1f)
            EditToolButton(Icons.Rounded.TextFields, stringResource(R.string.export_kind_text), active = null, enabled = enabled, onClick = onText, modifier = tool)
            EditToolButton(Icons.Rounded.Gesture, stringResource(R.string.edit_draw), active = mode == EditMode.PEN, enabled = enabled, onClick = { onMode(EditMode.PEN) }, modifier = tool)
            EditToolButton(Icons.Rounded.BorderColor, stringResource(R.string.edit_highlight), active = mode == EditMode.HIGHLIGHTER, enabled = enabled, onClick = { onMode(EditMode.HIGHLIGHTER) }, modifier = tool)
            Box(tool) {
                var open by remember { mutableStateOf(false) }
                LaunchedEffect(saving) { if (saving) open = false }
                EditToolButton(Icons.Rounded.Category, stringResource(R.string.edit_shape), active = null, enabled = enabled, onClick = { open = true }, modifier = Modifier.fillMaxWidth())
                DropdownMenu(expanded = open && !saving, onDismissRequest = { open = false }) {
                    for ((kind, filled, label, icon) in listOf(
                        ShapeChoice(ShapeKind.RECTANGLE, false, R.string.edit_item_rectangle, Icons.Rounded.CropSquare),
                        ShapeChoice(ShapeKind.RECTANGLE, true, R.string.edit_item_filled_rectangle, Icons.Rounded.Square),
                        ShapeChoice(ShapeKind.ELLIPSE, false, R.string.edit_item_ellipse, Icons.Rounded.PanoramaFishEye),
                        ShapeChoice(ShapeKind.LINE, false, R.string.edit_item_line, Icons.Rounded.HorizontalRule),
                        ShapeChoice(ShapeKind.ARROW, false, R.string.edit_item_arrow, Icons.AutoMirrored.Rounded.ArrowRightAlt),
                    )) {
                        MenuItem(
                            text = { Text(stringResource(label)) },
                            leadingIcon = { Icon(icon, contentDescription = null) },
                            onClick = {
                                // An entry tapped again, or another one, while the menu fades away adds nothing more.
                                if (open) {
                                    open = false
                                    onShape(kind, filled)
                                }
                            },
                        )
                    }
                }
            }
            EditToolButton(Icons.Rounded.AddPhotoAlternate, stringResource(R.string.edit_picture), active = null, enabled = enabled && !importing, onClick = onPicture, modifier = tool)
        }
    }
}

private data class ShapeChoice(val kind: ShapeKind, val filled: Boolean, @param:StringRes val label: Int, val icon: ImageVector)

/**
 * A tool: its icon in a pill that fills while it is on, over its name. [active] is null for a tool
 * that acts at once, and says whether a tool that stays on (drawing) is on.
 */
@Composable
internal fun EditToolButton(icon: ImageVector, label: String, active: Boolean?, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val on = active == true
    val colors = Usugami.colors
    val pill = animateColorAsState(if (on) colors.lilac else Color.Transparent, Motion.appear(), label = "tool pill")
    val content = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        on -> colors.onLilac
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    // The press tint and the focus outline follow the tool's rounded corners.
    val press = PressIndication.shaped(TileShape)
    val action = if (active != null) {
        Modifier.toggleable(value = on, interactionSource = null, indication = press, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
    } else {
        Modifier.clickable(interactionSource = null, indication = press, enabled = enabled, role = Role.Button, onClick = onClick)
    }
    Column(
        modifier
            .clip(TileShape)
            .then(action)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The fading colour is read while drawing, so the fade redraws the pill and recomposes nothing.
        Box(
            Modifier.size(width = 52.dp, height = 32.dp).drawBehind { drawRoundRect(pill.value, cornerRadius = CornerRadius(size.height / 2)) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = content)
        }
        Spacer(Modifier.height(4.dp))
        // One word in a fifth of the screen: with a large font size it shrinks, rather than breaking mid-word.
        val size = MaterialTheme.typography.labelMedium.fontSize
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = size, stepSize = 0.5.sp),
        )
    }
}

/** What a screen reader calls [item]. */
@Composable
internal fun describe(item: PageItem): String = when (item) {
    is TextItem -> stringResource(R.string.edit_item_text, item.text)
    is InkItem -> stringResource(if (item.highlighter) R.string.edit_item_highlight else R.string.edit_item_drawing)
    is PictureItem -> stringResource(R.string.edit_picture)
    is ShapeItem -> stringResource(
        when (item.kind) {
            ShapeKind.RECTANGLE -> if (item.filled) R.string.edit_item_filled_rectangle else R.string.edit_item_rectangle
            ShapeKind.ELLIPSE -> if (item.filled) R.string.edit_item_filled_ellipse else R.string.edit_item_ellipse
            ShapeKind.LINE -> R.string.edit_item_line
            ShapeKind.ARROW -> R.string.edit_item_arrow
        },
    )
}

/**
 * The chosen item's controls: what it is (said by a screen reader as it is chosen), delete, change
 * the text, move it a step at a time, its size, line width, fill and colour. While drawing, the
 * pen's or highlighter's line width and colour.
 */
@Composable
private fun EditProperties(
    selected: PageItem?,
    mode: EditMode,
    style: EditStyle,
    pageWidth: Float,
    pageHeight: Float,
    onChange: (PageItem) -> Unit,
    onMove: (Float, Float) -> Unit,
    onBegin: () -> Unit,
    onStep: (PageItem) -> Unit,
    onEnd: () -> Unit,
    onDelete: () -> Unit,
    onEditText: () -> Unit,
    onStyle: (EditStyle) -> Unit,
) {
    // The controls fade and fold away with the item, instead of vanishing and leaving a gap that closes.
    val item = freezeWhen(selected == null, selected)
    // Meanwhile they change nothing, as Delete, Move and Change text don't: the item is no longer
    // chosen, and may be on a page no longer shown.
    fun ifChosen(change: () -> Unit) {
        if (selected != null) change()
    }
    val drawing = selected == null && mode != EditMode.SELECT
    val penMode = freezeWhen(!drawing, mode)
    // One sheet, drawn only (2.0.1 had no card here), round whichever of the two shows, so going from
    // a chosen item to drawing swaps what it holds under one frame. With neither it has no height and
    // draws nothing. It is no AnimatedVisibility of its own: that would be a node 2.0.1 did not have.
    Sheet(Modifier.fillMaxWidth(), group = false) {
        AnimatedVisibility(visible = selected != null, enter = Motion.sectionEnter(), exit = Motion.sectionExit(), label = "item controls") {
            // The item's name over a hairline, then its controls.
            if (item != null) Column(Modifier.fillMaxWidth().animateContentSize(Motion.ui(IntSize.VisibilityThreshold))) {
                Row(Modifier.padding(start = Space.sheet, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    // A screen reader says it is chosen as soon as it is.
                    val said = stringResource(R.string.edit_selected, describe(item))
                    Text(
                        describe(item),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics {
                            contentDescription = said
                            liveRegion = LiveRegionMode.Polite
                        },
                    )
                    // Icons only, so the item's name keeps its room in any language.
                    if (item is TextItem) {
                        GlyphButton(onClick = onEditText) { Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.edit_text_change)) }
                    }
                    GlyphButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.edit_delete), tint = MaterialTheme.colorScheme.error)
                    }
                }
                SheetDivider()
                // 4 below the hairline, so the move buttons' arrows stand 16 below it.
                Column(Modifier.padding(top = 4.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val step = NUDGE * min(pageWidth, pageHeight)
                    Unmirrored {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            for ((icon, label, dx, dy) in listOf(
                                Nudge(Icons.Rounded.West, R.string.edit_move_left, -step, 0f),
                                Nudge(Icons.Rounded.North, R.string.edit_move_up, 0f, -step),
                                Nudge(Icons.Rounded.South, R.string.edit_move_down, 0f, step),
                                Nudge(Icons.Rounded.East, R.string.edit_move_right, step, 0f),
                            )) {
                                val target = EditLayout.moved(item, dx, dy, pageWidth, pageHeight)
                                // Off once the item is against that edge of the page.
                                GlyphButton(onClick = { onMove(dx, dy) }, enabled = target != item) {
                                    Icon(icon, contentDescription = stringResource(label))
                                }
                            }
                        }
                    }
                    val range = EditLayout.sizeRange(item, pageWidth, pageHeight)
                    LabeledSlider(
                        label = stringResource(R.string.page_numbers_size),
                        value = EditLayout.size(item),
                        range = range,
                        onValue = { ifChosen { onStep(EditLayout.resized(item, it, pageWidth, pageHeight)) } },
                        onBegin = onBegin,
                        onEnd = { size ->
                            onEnd()
                            if (item is TextItem) ifChosen { onStyle(style.copy(textSize = size ?: item.size)) }
                        },
                    )
                    val lineWidth = when (item) {
                        is InkItem -> item.width
                        is ShapeItem -> if (item.isBox && item.filled) null else item.width
                        else -> null
                    }
                    if (lineWidth != null) {
                        val highlighter = (item as? InkItem)?.highlighter == true
                        LabeledSlider(
                            label = stringResource(R.string.edit_thickness),
                            value = lineWidth,
                            range = if (highlighter) EditLayout.HIGHLIGHTER_WIDTHS else EditLayout.PEN_WIDTHS,
                            onValue = { width ->
                                val changed = when (item) {
                                    is InkItem -> item.copy(width = width)
                                    is ShapeItem -> item.copy(width = width)
                                    else -> item
                                }
                                ifChosen { onStep(EditLayout.onPage(changed, pageWidth, pageHeight)) }
                            },
                            onBegin = onBegin,
                            onEnd = { width ->
                                onEnd()
                                ifChosen {
                                    val chosen = width ?: lineWidth
                                    onStyle(
                                        when {
                                            item is ShapeItem -> style.copy(shapeWidth = chosen)
                                            highlighter -> style.copy(highlighterWidth = chosen)
                                            else -> style.copy(penWidth = chosen)
                                        },
                                    )
                                }
                            },
                        )
                    }
                    if (item is ShapeItem && item.isBox) {
                        // Laid out as a switch row, across the sheet, with its own name for a screen reader.
                        val fill = stringResource(R.string.edit_fill)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .toggleable(value = item.filled, role = Role.Switch, onValueChange = { ifChosen { onChange(item.copy(filled = it)) } })
                                .semantics { contentDescription = fill }
                                .heightIn(min = 56.dp)
                                .padding(horizontal = Space.sheet, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(fill, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).clearAndSetSemantics {})
                            Spacer(Modifier.width(16.dp))
                            Switch(checked = item.filled, onCheckedChange = null)
                        }
                    }
                    val color = when (item) {
                        is TextItem -> item.color
                        is InkItem -> item.color
                        is ShapeItem -> item.color
                        is PictureItem -> null
                    }
                    if (color != null) {
                        EditColors(color) { argb ->
                            ifChosen {
                                when (item) {
                                    is TextItem -> {
                                        onChange(item.copy(color = argb))
                                        onStyle(style.copy(textColor = argb))
                                    }
                                    is InkItem -> {
                                        onChange(item.copy(color = argb))
                                        onStyle(if (item.highlighter) style.copy(highlighterColor = argb) else style.copy(penColor = argb))
                                    }
                                    is ShapeItem -> {
                                        onChange(item.copy(color = argb))
                                        onStyle(style.copy(shapeColor = argb))
                                    }
                                    is PictureItem -> Unit
                                }
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(visible = drawing, enter = Motion.sectionEnter(), exit = Motion.sectionExit(), label = "pen controls") {
            // The next stroke's line width and colour.
            Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val highlighter = penMode == EditMode.HIGHLIGHTER
                LabeledSlider(
                    label = stringResource(R.string.edit_thickness),
                    value = if (highlighter) style.highlighterWidth else style.penWidth,
                    range = if (highlighter) EditLayout.HIGHLIGHTER_WIDTHS else EditLayout.PEN_WIDTHS,
                    onValue = { width -> onStyle(if (highlighter) style.copy(highlighterWidth = width) else style.copy(penWidth = width)) },
                    onBegin = {},
                    onEnd = {},
                )
                EditColors(if (highlighter) style.highlighterColor else style.penColor) { argb ->
                    onStyle(if (highlighter) style.copy(highlighterColor = argb) else style.copy(penColor = argb))
                }
            }
        }
    }
}

private data class Nudge(val icon: ImageVector, @param:StringRes val label: Int, val dx: Float, val dy: Float)

/**
 * A slider with its name before it; a screen reader hears the name on the slider itself. [onEnd]
 * gets the value the move last gave [onValue] (null if none): a screen reader's step ends in the
 * same moment, before [value] and what it was read from are new.
 */
@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Float) -> Unit,
    onBegin: () -> Unit,
    onEnd: (last: Float?) -> Unit,
) {
    var moving by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf<Float?>(null) }
    // Put away while a finger still holds it (another finger chose nothing, so the item's controls
    // went), it never hears the finger lift: its change ends with it, and the next one, such as a
    // drag, is a change of its own for Undo.
    val end by rememberUpdatedState(onEnd)
    DisposableEffect(Unit) {
        onDispose { if (moving) end(last) }
    }
    // In its sheet, 16 in from either side.
    Row(Modifier.padding(horizontal = Space.sheet), verticalAlignment = Alignment.CenterVertically) {
        // A fixed width keeps the sliders lined up; a long name (a large font size) shrinks to fit it
        // rather than breaking mid-word.
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = MaterialTheme.typography.bodyLarge.fontSize, stepSize = 0.5.sp),
            modifier = Modifier.width(96.dp).clearAndSetSemantics {},
        )
        UsugamiSlider(
            value = value.coerceIn(range),
            onValueChange = {
                // A drag along the slider, or a screen reader's step, is one change for Undo.
                if (!moving) {
                    moving = true
                    onBegin()
                }
                last = it
                onValue(it)
            },
            onValueChangeFinished = {
                moving = false
                onEnd(last)
                last = null
            },
            // A range of one value has nothing to choose.
            valueRange = if (range.endInclusive > range.start) range else range.start..range.start + 1f,
            enabled = range.endInclusive > range.start,
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
        )
    }
}

/** The colours, each a radio button named after its colour. Six fit across a phone. */
@Composable
private fun EditColors(argb: Int, onSelect: (Int) -> Unit) {
    val current = EditColor.entries.firstOrNull { it.argb == argb } ?: EditColor.BLACK
    // Each disc stands 6 inside its swatch, so 8 in from the sheet's side the discs stand 14 in,
    // and six fit on one row from a 356 dp wide screen up.
    Box(Modifier.padding(horizontal = 8.dp)) {
        ColorSwatches(EditColor.entries, current, onSelect = { onSelect(it.argb) }, argb = { it.argb }, label = ::editColorLabel, swatchSize = 48.dp)
    }
}

/** Asks for the text to add, or the new text of a text already on the page. */
@Composable
private fun EditTextDialog(initial: String, @StringRes title: Int, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val drawable = remember(text) { PageText.canDraw(text) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    UsugamiDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            WellField(
                value = text,
                onValueChange = { text = it.take(PageText.MAX_LENGTH) },
                label = { Text(stringResource(R.string.export_kind_text)) },
                isError = !drawable,
                errorMessage = stringResource(R.string.watermark_no_font),
                // Shown here: a message under the dialog would be hidden by it and by the keyboard.
                supportingText = if (!drawable) {
                    { Text(stringResource(R.string.watermark_no_font), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                } else null,
                minLines = 2,
                maxLines = 6,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = {
            QuietButton(onClick = { onDone(text.trim()) }, enabled = text.isNotBlank() && drawable) { Text(stringResource(R.string.crop_done)) }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
