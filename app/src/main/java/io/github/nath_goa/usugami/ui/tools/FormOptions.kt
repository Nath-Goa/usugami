package io.github.nath_goa.usugami.ui.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.form.ChoiceKind
import io.github.nath_goa.usugami.core.form.FormAnswer
import io.github.nath_goa.usugami.core.form.FormEntry
import io.github.nath_goa.usugami.data.tools.FormBox
import io.github.nath_goa.usugami.data.tools.FormField
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import io.github.nath_goa.usugami.ui.kit.DividedColumn
import io.github.nath_goa.usugami.ui.kit.LinearProgress
import io.github.nath_goa.usugami.ui.kit.Sheet
import io.github.nath_goa.usugami.ui.kit.SheetRow
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.paperEdge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Each field on the page also has a full-size control in reading order, including tiny check boxes. */
@Composable
internal fun FormOptions(input: PdfInput, shown: PdfInput, vm: PdfToolsViewModel, action: ToolAction) {
    val state = vm.form
    val details by state.details.collectAsStateWithLifecycle()
    val changes by state.changes.collectAsStateWithLifecycle()
    val generation by state.generation.collectAsStateWithLifecycle()
    LaunchedEffect(input.id, generation) { vm.loadForm(input) }
    val form = details?.takeIf { it.inputId == input.id }
    action.Bind(ready = form != null && changes.isNotEmpty()) { vm.runFillForm(input, it) }
    when {
        form == null -> LinearProgress(Modifier.fillMaxWidth())
        form.xfa -> FormNote(stringResource(R.string.form_xfa))
        form.fields.isEmpty() -> {
            FormNote(stringResource(R.string.form_none))
            LeftOutNote(form.leftOut)
        }
        else -> key(input.id) {
            if (form.signed) FormNote(stringResource(R.string.docinfo_signed_note))
            FormNote(stringResource(R.string.form_hint))
            LeftOutNote(form.leftOut)
            val marked = remember(form) { form.fields.flatMap { it.boxes }.map { it.page }.toSet() }
            var page by rememberSaveable { mutableIntStateOf(marked.min()) }
            if (input.pageCount > 1) {
                PageStrip(shown, page, { page = it }, marked, stringResource(R.string.form_marked))
            }
            val widgets = remember(form, page) {
                form.fields.flatMap { field -> field.boxes.filter { it.page == page }.map { field to it } }
                    .sortedWith(compareBy({ it.second.top }, { it.second.left }))
            }
            var editing by rememberSaveable { mutableStateOf<Int?>(null) }
            fun choose(field: FormField, option: Int?) {
                val entry = field.entry
                if (entry is FormEntry.Choice && option != null) {
                    state.edit(field, entry.tapped(state.changes.value[field.id] ?: field.original, option))
                } else {
                    editing = field.id
                }
            }
            val sizes by produceState<List<Pair<Float, Float>>?>(null, shown.path) { value = vm.shownPageSizes(shown) }
            key(shown.path, page) {
                val size = sizes?.getOrNull(page)
                val rendered by produceState<RenderedPage?>(null, size) {
                    value = withContext(Dispatchers.IO) { renderShownPage(shown, page, 1400, size) }
                }
                rendered?.let { FormPreview(it, widgets, changes, ::choose) }
            }
            if (widgets.isEmpty()) FormNote(stringResource(R.string.form_no_fields_here))
            else Sheet {
                DividedColumn {
                    for (field in widgets.map { it.first }.distinct()) {
                        FieldRow(field, changes[field.id] ?: field.original, onTick = { choose(field, 0) }) { editing = field.id }
                    }
                }
            }
            form.fields.firstOrNull { it.id == editing }?.let { field ->
                key(field.id) {
                    val label = fieldLabel(field)
                    val answer = changes[field.id] ?: field.original
                    val save = { new: FormAnswer ->
                        state.edit(field, new)
                        editing = null
                    }
                    when (val entry = field.entry) {
                        is FormEntry.Words -> EditField(
                            field.id, entry, label, (answer as? FormAnswer.Words)?.text.orEmpty(), onDismiss = { editing = null },
                        ) { save(FormAnswer.Words(it)) }
                        is FormEntry.Choice -> PickDialog(field, label, answer, onDismiss = { editing = null }, onSave = save)
                    }
                }
            }
        }
    }
}

@Composable
private fun fieldLabel(field: FormField): String = field.label.ifBlank { stringResource(R.string.form_field, field.id + 1) }

/**
 * A field in the list under the page. A lone button that can be turned off is ticked here
 * ([onTick]); every other field shows its answer and opens a dialog ([onOpen]).
 */
@Composable
private fun FieldRow(field: FormField, answer: FormAnswer, onTick: () -> Unit, onOpen: () -> Unit) {
    val label = fieldLabel(field)
    val entry = field.entry
    val picks = (answer as? FormAnswer.Picked)?.options.orEmpty()
    if (entry is FormEntry.Choice && entry.buttons && entry.options.size == 1 && entry.optional) {
        val on = picks.isNotEmpty()
        val radio = entry.kind == ChoiceKind.RADIO
        SheetRow(
            modifier = if (radio) Modifier.selectable(on, role = Role.RadioButton, onClick = onTick)
            else Modifier.toggleable(on, role = Role.Checkbox) { onTick() },
            trailing = {
                if (radio) RadioButton(selected = on, onClick = null) else Checkbox(checked = on, onCheckedChange = null)
            },
        ) { Text(label) }
        return
    }
    val resources = LocalResources.current
    val value = when (entry) {
        is FormEntry.Words -> (answer as? FormAnswer.Words)?.text.orEmpty()
        is FormEntry.Choice -> entry.shown(answer) { resources.getString(R.string.form_option, it) }
            .ifEmpty { stringResource(R.string.form_no_answer) }
    }
    val options = entry is FormEntry.Choice && entry.options.isNotEmpty()
    // How many are picked, for a screen reader: the row may not have room for all their names.
    val count = if (entry is FormEntry.Choice && entry.many) {
        stringResource(R.string.reorganize_selected_count, picks.size, entry.options.size)
    } else {
        null
    }
    SheetRow(
        modifier = if (count != null) Modifier.semantics { stateDescription = count } else Modifier,
        onClick = onOpen,
        role = if (options) Role.DropdownList else Role.Button,
        trailing = { Icon(if (options) Icons.Rounded.ArrowDropDown else Icons.Rounded.Edit, contentDescription = null) },
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value.isNotEmpty()) Text(value, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LeftOutNote(count: Int) {
    if (count > 0) FormNote(pluralStringResource(R.plurals.form_left_out, count, count))
}

@Composable
private fun FormNote(note: String) {
    Text(
        note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp),
    )
}

/** Page coordinates always start on the left, including when the app's language is Arabic. */
@Composable
private fun FormPreview(
    page: RenderedPage,
    widgets: List<Pair<FormField, FormBox>>,
    changes: Map<Int, FormAnswer>,
    onChoose: (FormField, Int?) -> Unit,
) {
    val choose by rememberUpdatedState(onChoose)
    val aspect = page.width / page.height
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = min(maxWidth, 420.dp * aspect)
        val height = width / aspect
        Box(
            Modifier.size(width, height).paperEdge().clipToBounds().pointerInput(widgets) {
                detectTapGestures { tap ->
                    // Prefer a direct hit. A tap just outside a tiny box goes to the nearest field.
                    fun distance(box: FormBox): Float {
                        val dx = maxOf(0f, box.left * size.width - tap.x, tap.x - box.right * size.width)
                        val dy = maxOf(0f, box.top * size.height - tap.y, tap.y - box.bottom * size.height)
                        return dx * dx + dy * dy
                    }
                    val hit = widgets.minByOrNull { distance(it.second) }
                    val reach = 12.dp.toPx()
                    if (hit != null && distance(hit.second) <= reach * reach) choose(hit.first, hit.second.option)
                }
            },
        ) {
            Image(
                page.image, stringResource(R.string.form_page, page.index + 1),
                modifier = Modifier.matchParentSize(), contentScale = ContentScale.FillBounds,
            )
            for ((field, box) in widgets) {
                val changed = changes[field.id]
                val edge = Usugami.colors.paperInk
                Box(
                    Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(width * box.left, height * box.top)
                        .size(width * (box.right - box.left), height * (box.bottom - box.top))
                        .clipToBounds().background(if (changed != null) Color.White else Color.Transparent)
                        .background(edge.copy(alpha = 0.13f))
                        .border(1.dp, edge).clearAndSetSemantics {},
                    contentAlignment = if ((field.entry as? FormEntry.Choice)?.buttons == true) Alignment.Center else Alignment.CenterStart,
                ) {
                    val entry = field.entry
                    if (changed != null) {
                        if (entry is FormEntry.Choice && entry.buttons) {
                            if (changed is FormAnswer.Picked && box.option in changed.options) {
                                if (entry.kind == ChoiceKind.RADIO) {
                                    Canvas(Modifier.matchParentSize()) { drawCircle(edge, size.minDimension / 4) }
                                } else {
                                    Icon(Icons.Rounded.Check, null, tint = edge)
                                }
                            }
                        } else {
                            // What the field will say: typed words, or the names of its picks.
                            val text = when (entry) {
                                is FormEntry.Choice -> entry.shown(changed) { "" }
                                is FormEntry.Words -> (changed as? FormAnswer.Words)?.text.orEmpty()
                            }
                            val lines = when (entry) {
                                is FormEntry.Choice -> if (entry.kind == ChoiceKind.LIST) 6 else 1
                                is FormEntry.Words -> if (entry.multiline) 6 else 1
                            }
                            if (text.isNotEmpty()) Text(
                                text, color = Color.Black, modifier = Modifier.padding(horizontal = 1.dp),
                                autoSize = TextAutoSize.StepBased(3.sp, 14.sp), maxLines = lines,
                            )
                        }
                    }
                }
            }
        }
    }
}
