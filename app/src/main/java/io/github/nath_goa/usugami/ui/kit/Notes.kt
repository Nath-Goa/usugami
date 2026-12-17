package io.github.nath_goa.usugami.ui.kit

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.nath_goa.usugami.core.page.ExportText
import io.github.nath_goa.usugami.ui.tools.NotedPages

/** A small grey line saying more about the choices around it, set in from the screen margin. */
@Composable
internal fun Note(@StringRes text: Int, modifier: Modifier = Modifier, vararg args: Any) {
    Text(
        if (args.isEmpty()) stringResource(text) else stringResource(text, *args),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 8.dp),
    )
}

/** [pages] (zero-based) as a note names them, or null for none. */
internal fun noted(pages: List<Int>): NotedPages? = if (pages.isEmpty()) null else NotedPages(pages.size, ExportText.pagesListed(pages))
