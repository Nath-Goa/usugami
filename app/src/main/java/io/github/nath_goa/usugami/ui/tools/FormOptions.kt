package io.github.nath_goa.usugami.ui.tools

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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.data.tools.FormBox
import io.github.nath_goa.usugami.data.tools.FormField
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import io.github.nath_goa.usugami.ui.kit.DividedColumn
import io.github.nath_goa.usugami.ui.kit.LinearProgress
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.Sheet
import io.github.nath_goa.usugami.ui.kit.SheetRow
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog
import io.github.nath_goa.usugami.ui.kit.WellField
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
        form.fields.isEmpty() -> FormNote(stringResource(R.string.form_none))
        else -> key(input.id) {
            if (form.signed) FormNote(stringResource(R.string.docinfo_signed_note))
            FormNote(stringResource(R.string.form_hint))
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
            fun choose(field: FormField) {
                if (field.on == null) editing = field.id else {
                    val value = state.changes.value[field.id] ?: field.original
                    state.edit(field, if (value.isEmpty()) field.on else "")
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
                        val value = changes[field.id] ?: field.original
                        val label = field.label.ifBlank { stringResource(R.string.form_field, field.id + 1) }
                        if (field.on != null) {
                            SheetRow(
                                modifier = Modifier.toggleable(value.isNotEmpty(), role = Role.Checkbox) { choose(field) },
                                trailing = { Checkbox(checked = value.isNotEmpty(), onCheckedChange = null) },
                            ) { Text(label) }
                        } else {
                            SheetRow(
                                onClick = { choose(field) }, role = Role.Button,
                                trailing = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            ) {
                                Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (value.isNotEmpty()) Text(value, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                            if (editing == field.id) EditField(field, label, value, onDismiss = { editing = null }) {
                                state.edit(field, it)
                                editing = null
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormNote(note: String) {
    Text(
        note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp),
    )
}

@Composable
private fun EditField(field: FormField, label: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    // A long value from the PDF must not overflow Android's screen state while the dialog is open.
    val draft = remember { Saver<String, String>(save = { it.takeIf { text -> text.length <= 32768 } }, restore = { it }) }
    var value by rememberSaveable(field.id, stateSaver = draft) { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    UsugamiDialog(
        onDismissRequest = onDismiss,
        text = {
            WellField(
                value, onValueChange = { value = field.typed(it) },
                label = { Text(label) },
                singleLine = !field.multiline,
                maxLines = if (field.multiline) 6 else 1,
                keyboardOptions = KeyboardOptions(imeAction = if (field.multiline) ImeAction.Default else ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave(value) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            LaunchedEffect(focus) { focus.requestFocus() }
        },
        confirmButton = { QuietButton(onClick = { onSave(value) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Page coordinates always start on the left, including when the app's language is Arabic. */
@Composable
private fun FormPreview(
    page: RenderedPage,
    widgets: List<Pair<FormField, FormBox>>,
    changes: Map<Int, String>,
    onChoose: (FormField) -> Unit,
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
                    if (hit != null && distance(hit.second) <= reach * reach) choose(hit.first)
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
                    contentAlignment = if (field.on != null) Alignment.Center else Alignment.CenterStart,
                ) {
                    if (!changed.isNullOrEmpty()) {
                        if (field.on != null) Icon(Icons.Rounded.Check, null, tint = edge)
                        else Text(
                            changed, color = Color.Black, modifier = Modifier.padding(horizontal = 1.dp),
                            autoSize = TextAutoSize.StepBased(3.sp, 14.sp), maxLines = if (field.multiline) 6 else 1,
                        )
                    }
                }
            }
        }
    }
}
