package io.github.nath_goa.usugami.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * [content] laid out left to right whichever way the text runs: for a row of arrows that point left,
 * up, down and right, which keeps the one that points left on the left (as [TurnIcon] keeps a turn to
 * the left a turn to the left).
 */
@Composable
fun Unmirrored(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}
