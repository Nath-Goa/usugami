package io.github.nath_goa.usugami.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.SizeTarget
import io.github.nath_goa.usugami.ui.kit.ChoiceChip
import io.github.nath_goa.usugami.ui.kit.DropdownChip
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.SectionHeading
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog
import io.github.nath_goa.usugami.ui.kit.WellField

/** A limit instead of a level, for one PDF or for all of them. The level buttons remain available. */
@Composable
internal fun CompressionHeading(title: String, choice: Int?, onChoice: (Int) -> Unit, small: Boolean = false) {
    val target = choice?.let(SizeTarget::fromChoice)
    var open by rememberSaveable { mutableStateOf(false) }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        if (small) Text(title, style = MaterialTheme.typography.labelLarge)
        else SectionHeading(title, top = 0.dp, bottom = 0.dp)
        val label = if (target == null) stringResource(R.string.size_target)
        else stringResource(R.string.size_under, stringResource(R.string.size_mb, target.mb))
        DropdownChip(label, onClick = { open = true })
    }
    if (open) {
        SizeLimitDialog(target, onDismiss = { open = false }) {
            open = false
            onChoice(it.choice)
        }
    }
}

/** Cancel leaves the previous level or size alone, even after a preset was chosen. */
@Composable
private fun SizeLimitDialog(target: SizeTarget?, onDismiss: () -> Unit, onSet: (SizeTarget) -> Unit) {
    var typed by rememberSaveable { mutableStateOf(target?.mb.orEmpty()) }
    val limit = SizeTarget.parse(typed)
    val invalid = limit == null && typed.isNotEmpty()
    val problem = if (invalid) stringResource(R.string.size_invalid) else null
    UsugamiDialog(
        title = { Text(stringResource(R.string.size_limit)) },
        onDismissRequest = onDismiss,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = 2, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (mb in listOf(1, 2, 5, 10)) {
                        ChoiceChip(
                            selected = limit?.kilobytes == mb * 1000,
                            onClick = { typed = mb.toString() },
                            label = stringResource(R.string.size_mb, mb.toString()),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                WellField(
                    value = typed, onValueChange = { if (it.length <= 32) typed = it },
                    label = { Text(stringResource(R.string.size_limit_mb)) },
                    singleLine = true, isError = invalid, errorMessage = problem,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { limit?.let(onSet) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.size_limit_detail))
            }
        },
        confirmButton = { QuietButton(onClick = { limit?.let(onSet) }, enabled = limit != null) { Text(stringResource(R.string.ok)) } },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
