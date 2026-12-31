package io.github.nath_goa.usugami.ui.tools

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.form.ChoiceKind
import io.github.nath_goa.usugami.core.form.FormAnswer
import io.github.nath_goa.usugami.core.form.FormEntry
import io.github.nath_goa.usugami.data.tools.FormField
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.RadioRow
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog
import io.github.nath_goa.usugami.ui.kit.WellField

/** A long value from the PDF must not overflow Android's screen state while a dialog is open. */
private val DialogText = Saver<String, String>(save = { it.takeIf { text -> text.length <= 32768 } }, restore = { it })

/** Check boxes and radio buttons, as against drop-downs and list boxes. */
internal val FormEntry.Choice.buttons: Boolean get() = kind == ChoiceKind.CHECK || kind == ChoiceKind.RADIO

@Composable
internal fun EditField(
    id: Int,
    entry: FormEntry.Words,
    label: String,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var value by rememberSaveable(id, stateSaver = DialogText) { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    UsugamiDialog(
        onDismissRequest = onDismiss,
        text = {
            WellField(
                value, onValueChange = { value = entry.typed(it) },
                label = { Text(label) },
                singleLine = !entry.multiline,
                maxLines = if (entry.multiline) 6 else 1,
                keyboardOptions = KeyboardOptions(imeAction = if (entry.multiline) ImeAction.Default else ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave(value) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            LaunchedEffect(focus) { focus.requestFocus() }
        },
        confirmButton = { QuietButton(onClick = { onSave(value) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * The options of a drop-down, list box or group of buttons. Picking one of them is the answer at
 * once; several are kept until OK, and so is text typed into an editable drop-down. The list is lazy,
 * as a PDF can offer thousands, and opens at the first pick.
 */
@Composable
internal fun PickDialog(
    field: FormField,
    label: String,
    answer: FormAnswer,
    onDismiss: () -> Unit,
    onSave: (FormAnswer) -> Unit,
) {
    val entry = field.entry as FormEntry.Choice
    var ticks by rememberSaveable(field.id, stateSaver = DialogText) { mutableStateOf(answer.saved()) }
    val picked = remember(ticks, answer) {
        (if (entry.many) FormAnswer.restore(ticks) else answer) as? FormAnswer.Picked
    }
    val marked = remember(picked) { picked?.options.orEmpty().toHashSet() }
    // What an editable drop-down's text starts as.
    val initial = when (answer) {
        is FormAnswer.Words -> answer.text
        is FormAnswer.Picked -> answer.options.firstOrNull()?.let { entry.options[it].label }.orEmpty()
    }
    var typed by rememberSaveable(field.id, stateSaver = DialogText) { mutableStateOf(initial) }
    // The ticks are read as they are when called, not as the dialog last showed them, so that two
    // taps before it redraws go on one from the other, and OK right after a tap keeps that tick.
    fun ticked() = FormAnswer.restore(ticks) as? FormAnswer.Picked
    fun save() {
        when {
            entry.many -> onSave(ticked() ?: answer)
            // Unchanged text keeps the pick, which may not be the first option of that name.
            typed == initial -> onDismiss()
            else -> onSave(entry.typed(typed))
        }
    }

    // The first row is "No answer", unless a list has a blank option that already says it.
    val none = remember(entry) {
        !entry.many && entry.optional && entry.options.isNotEmpty() &&
            (entry.buttons || entry.options.none { it.label.isEmpty() })
    }
    val before = if (none) 1 else 0
    val list = rememberLazyListState(picked?.options?.firstOrNull()?.let { it + before } ?: 0)
    val noAnswer = stringResource(R.string.form_no_answer)
    val resources = LocalResources.current
    UsugamiDialog(
        onDismissRequest = onDismiss,
        title = { Text(label, maxLines = 4, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                if (entry.words) {
                    val focus = remember { FocusRequester() }
                    WellField(
                        typed, onValueChange = { typed = it },
                        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { save() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                    // With options to pick from, the keyboard would hide them.
                    if (entry.options.isEmpty()) LaunchedEffect(focus) { focus.requestFocus() }
                }
                LazyColumn(
                    Modifier.weight(1f, fill = false).then(if (entry.many) Modifier else Modifier.selectableGroup()),
                    state = list,
                ) {
                    if (none) item {
                        RadioRow(AnnotatedString(noAnswer), selected = answer == FormAnswer.NONE) { onSave(FormAnswer.NONE) }
                    }
                    items(entry.options.size) { i ->
                        val name = entry.options[i].label.ifEmpty {
                            if (entry.buttons) resources.getString(R.string.form_option, i + 1) else noAnswer
                        }
                        if (entry.many) {
                            CheckRow(name, checked = i in marked) {
                                ticks = entry.tapped(ticked() ?: FormAnswer.NONE, i).saved()
                            }
                        } else {
                            RadioRow(AnnotatedString(name), selected = i in marked) { onSave(FormAnswer.Picked(listOf(i))) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (entry.many || entry.words) {
                QuietButton(onClick = { save() }) { Text(stringResource(R.string.ok)) }
            } else {
                QuietButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
        dismissButton = if (entry.many || entry.words) {
            { QuietButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
        } else {
            null
        },
    )
}

/** One of several to pick in a dialog: the whole row is one check box for a screen reader. */
@Composable
private fun CheckRow(text: String, checked: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onClick() }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
