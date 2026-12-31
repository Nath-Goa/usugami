package io.github.nath_goa.usugami.ui.tools

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.page.IdKind
import io.github.nath_goa.usugami.core.page.Redaction
import io.github.nath_goa.usugami.data.tools.IdFind
import io.github.nath_goa.usugami.data.tools.IdSearch
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog

/**
 * What Find ID numbers found, to pick from: the sure ones are ticked, those that only might be one
 * aren't. [onBox] gets the ticked ones, by their index in [IdSearch.finds]. The list always says what
 * the search can miss and names the pages it had no text to read on, also when it found nothing: an
 * empty list is no proof that a PDF is safe to share.
 */
@Composable
internal fun IdNumbersDialog(search: IdSearch, onDismiss: () -> Unit, onBox: (Set<Int>) -> Unit) {
    val finds = search.finds
    // As an array, which the screen's saved state keeps when the phone turns.
    var ticked by rememberSaveable { mutableStateOf(finds.indices.filter { finds[it].sure }.toIntArray()) }
    val unsure = finds.indexOfFirst { !it.sure }.let { if (it < 0) finds.size else it }
    UsugamiDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (finds.isEmpty()) R.string.id_none else R.string.id_title)) },
        text = {
            LazyColumn {
                item {
                    Text(stringResource(R.string.id_misses), style = MaterialTheme.typography.bodyMedium)
                    if (search.textless.isNotEmpty()) {
                        Text(
                            pluralStringResource(R.plurals.id_textless, search.textless.size, Redaction.pageList(search.textless)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                items(finds.size) { i ->
                    if (i == 0 && unsure > 0) ListHeading(R.string.id_sure)
                    if (i == unsure) ListHeading(R.string.id_unsure)
                    FindRow(finds[i], checked = i in ticked) { ticked = if (i in ticked) ticked.filter { it != i }.toIntArray() else ticked + i }
                }
            }
        },
        confirmButton = {
            if (finds.isEmpty()) {
                QuietButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) }
            } else {
                QuietButton(onClick = { onBox(ticked.toSet()) }, enabled = ticked.isNotEmpty()) { Text(stringResource(R.string.id_add)) }
            }
        },
        dismissButton = if (finds.isEmpty()) null else {
            { QuietButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
        },
    )
}

@Composable
private fun ListHeading(@StringRes text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** A number, with what it is and the pages it is on: the whole row is one check box for a screen reader. */
@Composable
private fun FindRow(find: IdFind, checked: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onClick() }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(16.dp))
        Column {
            // Its groups stay in order also in a line read from right to left.
            Text("\u2066${find.written.first()}\u2069", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                pluralStringResource(R.plurals.id_on_pages, find.pages.size, stringResource(find.kind.title), Redaction.pageList(find.pages)),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private val IdKind.title: Int
    @StringRes get() = when (this) {
        IdKind.AADHAAR -> R.string.id_aadhaar
        IdKind.PAN -> R.string.id_pan
        IdKind.GSTIN -> R.string.id_gstin
        IdKind.MOBILE -> R.string.id_mobile
    }
