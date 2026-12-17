package io.github.nath_goa.usugami.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.ui.Motion
import io.github.nath_goa.usugami.ui.PdfTool
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import io.github.nath_goa.usugami.ui.isBatch
import io.github.nath_goa.usugami.ui.kit.BackScaffold
import io.github.nath_goa.usugami.ui.kit.LinearProgress
import io.github.nath_goa.usugami.ui.kit.Space
import io.github.nath_goa.usugami.ui.officeKind
import io.github.nath_goa.usugami.ui.tools.FileSheet
import io.github.nath_goa.usugami.ui.tools.FileThumbnail
import io.github.nath_goa.usugami.ui.tools.PasswordDialog
import io.github.nath_goa.usugami.ui.tools.pdfBatchEntry

/**
 * Whether the tool takes [count] PDFs shared to Usugami: any PDF tool takes one, and Merge PDF and
 * the tools that work on several PDFs at once take several.
 */
internal fun PdfTool.takesShared(count: Int): Boolean = officeKind == null && (count == 1 || this == PdfTool.MERGE || isBatch)

/**
 * Choose a tool: the PDFs shared to Usugami ([PdfToolsViewModel.inputs]), and under Home's
 * headings the tools that take them (see [takesShared]). [onTool] opens one with the PDFs in it.
 * The tools show once every PDF is in ([receiving] says more are still being copied in), and
 * those with a password are asked for in turn, as in a tool.
 */
@Composable
fun ShareScreen(
    vm: PdfToolsViewModel,
    receiving: Boolean,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onTool: (PdfTool) -> Unit,
) {
    val inputs by vm.inputs.collectAsStateWithLifecycle()
    val locked by vm.locked.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsStateWithLifecycle()
    val views by vm.views.collectAsStateWithLifecycle()
    val busy = importing || receiving
    BackScaffold(stringResource(R.string.share_title), snackbar, onBack) { padding ->
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = Space.content).fillMaxWidth()) {
                // The bar carries its own gap, so the gap opens and closes with it.
                AnimatedVisibility(visible = busy, enter = Motion.sectionEnter(), exit = Motion.sectionExit(), label = "adding") {
                    LinearProgress(Modifier.padding(bottom = Space.gap).fillMaxWidth())
                }
                Column(verticalArrangement = Arrangement.spacedBy(Space.gap)) {
                    for (input in inputs) {
                        key(input.id) {
                            val thumbnail = views[input.id] ?: input
                            FileSheet(pdfBatchEntry(input), onRemove = { vm.removeInput(input.id) }, rowPadding = 12.dp) {
                                FileThumbnail(thumbnail)
                            }
                        }
                    }
                }
                // Which tools fit depends on how many PDFs there are, so they show once all are in.
                val count = inputs.size
                AnimatedVisibility(visible = !busy && locked.isEmpty() && count > 0, enter = Motion.sectionEnter(), exit = Motion.sectionExit(), label = "tools") {
                    Column {
                        if (count > 1) {
                            Text(
                                stringResource(R.string.share_several_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 8.dp, top = Space.gap, end = 8.dp),
                            )
                        }
                        for ((heading, tools) in PdfToolSections) {
                            val fitting = tools.filter { it.takesShared(count) }
                            if (fitting.isNotEmpty()) {
                                ToolSection(heading) {
                                    for (tool in fitting) ToolCard(tool.icon, tool.title, tool.detail) { onTool(tool) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // Several locked PDFs shared at once are asked for one at a time.
    locked.firstOrNull()?.let { PasswordDialog(vm, it) }
}
