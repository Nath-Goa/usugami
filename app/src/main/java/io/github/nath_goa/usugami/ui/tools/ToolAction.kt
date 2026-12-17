package io.github.nath_goa.usugami.ui.tools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The screen sets the file name [suffix], or null for a tool that names its own files.
 * The options tell the screen whether its button is on and what it says and does with [Bind].
 */
@Stable
internal class ToolAction(val suffix: String?) {
    /** Whether the button is on, once a PDF is in. */
    var ready by mutableStateOf(false)
    /** The button's words, or null for the tool's own (PdfToolScreen's `action`). */
    var label by mutableStateOf<String?>(null)
    /** What the button does, given the file name typed. */
    var run: (fileName: String) -> Unit = {}

    /** The options left the screen (their PDF removed or put away): the button is off again, with the tool's own words. */
    fun forget() {
        ready = false
        label = null
        run = {}
    }
}

/**
 * Tells the screen, after each drawing of the options, what its button is to be.
 * Called once by the options, not from a part of them that comes and goes: once it leaves the
 * screen, the screen's button is off, with the tool's own words, until the next options say
 * otherwise (a PDF picked after another was removed doesn't find the button on from the one before).
 */
@Composable
internal fun ToolAction.Bind(ready: Boolean, label: String? = null, run: (fileName: String) -> Unit) {
    SideEffect {
        this.ready = ready
        this.label = label
        this.run = run
    }
    DisposableEffect(this) { onDispose { forget() } }
}

/**
 * What a tool kept in a file of its own keeps in the view model, beside the PDFs (PdfToolsViewModel
 * holds one of each): state that must outlive the screen, such as what a job found. Choices that
 * only the options need stay in the options, with rememberSaveable.
 */
internal interface ToolState {
    /** Whether leaving the tool would throw away work done on its PDF (see PdfToolsViewModel.hasUnsavedWork). */
    val hasUnsavedWork: Boolean get() = false
    /** The tool's PDF was put away, or the tool opened afresh: what was done with it is forgotten. */
    fun clear() {}
}

/** How far a tool's job on one PDF has got: [done] of [total] steps, and [text] saying so ("Page 3 of 40"). */
class ToolProgress(val done: Int, val total: Int, val text: String)

/** A tool's job can't do what was asked, for a reason the user is told: [text], in the user's language. */
internal class ToolMessage(val text: String) : Exception(text)
