package io.github.nath_goa.usugami.ui.tools

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.PdfPassword
import io.github.nath_goa.usugami.core.PdfPasswordProblem
import io.github.nath_goa.usugami.data.tools.NoPasswordToRemove
import io.github.nath_goa.usugami.data.tools.PageMark
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.ToolJob
import io.github.nath_goa.usugami.data.tools.isSigned
import io.github.nath_goa.usugami.data.tools.protect
import io.github.nath_goa.usugami.data.tools.protectEach
import io.github.nath_goa.usugami.data.tools.removePassword
import io.github.nath_goa.usugami.data.tools.removePasswordEach
import io.github.nath_goa.usugami.ui.PdfTool
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import io.github.nath_goa.usugami.ui.kit.GlyphButton
import io.github.nath_goa.usugami.ui.kit.Segments
import io.github.nath_goa.usugami.ui.kit.WellField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Protect PDF's own state in the view model (see [ToolState]): the password as it is typed, which of
 * the two modes is chosen, and which PDFs are signed. Of these only the mode is in the saved state.
 * On the main thread only. It has no toString, and nothing here logs.
 */
internal class ProtectState(private val handle: SavedStateHandle) : ToolState {
    // What is typed is held here, in memory, and nowhere else. It is never put in [handle], a Bundle
    // or rememberSaveable: Android writes the saved state out of the app's memory, and may keep it.
    // After Android closed Usugami both fields come back empty.
    var password by mutableStateOf("")
    var again by mutableStateOf("")

    /** The ids of the PDFs found to have a digital signature (see [findSigned]). */
    var signed by mutableStateOf(emptySet<Long>())

    /** The search for signatures under way; [clear] and a run cancel it. */
    var checking: Job? = null

    private var mode by mutableStateOf(handle.get<Boolean>(KEY_REMOVING) == true)

    /** Remove password is chosen, rather than Add password. */
    var removing: Boolean
        get() = mode
        set(value) {
            mode = value
            handle[KEY_REMOVING] = value
        }

    /** What is wrong with the password typed, if anything. */
    val problem: PdfPasswordProblem? get() = PdfPassword.problem(password)

    /** The second field has something that differs from the first. */
    val mismatch: Boolean get() = again.isNotEmpty() && again != password

    /** A password can be put on the PDFs: one that can be used, typed the same twice. */
    val ready: Boolean get() = password.isNotEmpty() && problem == null && again == password

    /** The password typed, for a run that is starting: both fields are emptied. */
    fun take(): String {
        val taken = password
        password = ""
        again = ""
        return taken
    }

    override fun clear() {
        checking?.cancel()
        checking = null
        password = ""
        again = ""
        signed = emptySet()
        mode = false
        handle.remove<Boolean>(KEY_REMOVING)
    }

    private companion object {
        const val KEY_REMOVING = "protect_removing"
    }
}

/** Looks, one PDF after another, for those of [inputs] that have a digital signature. */
internal fun PdfToolsViewModel.findSigned(inputs: List<PdfInput>) {
    protect.checking?.cancel()
    protect.checking = viewModelScope.launch {
        val marks = PageMark(getApplication())
        for (input in inputs) {
            if (input.id in protect.signed) continue
            val signed = try {
                // With the other file work, one job at a time.
                withContext(fileOps) { input.file.isFile && engine.isSigned(input, marks) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false // A PDF that can't be checked has no note; the run says what is wrong with it.
            } catch (_: OutOfMemoryError) {
                false
            } catch (_: StackOverflowError) {
                false
            }
            ensureActive()
            if (signed) protect.signed += input.id
        }
    }
}

/**
 * Gives every PDF a password, or a copy without one, each under its own name. The fields are emptied
 * as it starts, so they are empty however it ends.
 */
internal fun PdfToolsViewModel.runProtectAll() {
    val list = inputs.value
    // While busy the run would not start: what is typed stays.
    if (processing.value || importing.value || list.isEmpty()) return
    val removing = protect.removing
    if (!removing && !protect.ready) return
    protect.checking?.cancel()
    val jobs = list.map { ToolJob(it, outputName(PdfTool.PROTECT, it)) }
    // Taken for Remove password too: nothing typed in the other mode stays behind.
    val password = protect.take()
    val one = jobs.singleOrNull()
    if (one != null) {
        process(one.fileName, list) { check ->
            listOf(
                if (!removing) {
                    engine.protect(one.input, password, one.fileName, check)
                } else {
                    try {
                        engine.removePassword(one.input, one.fileName, check)
                    } catch (_: NoPasswordToRemove) {
                        throw ToolMessage(strings.getString(R.string.protect_none))
                    }
                },
            )
        }
    } else {
        processEach(if (removing) "Unlocked_PDFs" else "Protected_PDFs", list.map { it.name }, list) { check, onNext ->
            if (removing) engine.removePasswordEach(jobs, check, onNext) else engine.protectEach(jobs, password, check, onNext)
        }
    }
}

/**
 * Protect PDF's choices: the mode, the password typed twice (Add password) or a line saying what
 * removing does, and which of the PDFs are signed.
 */
@Composable
internal fun ProtectOptions(inputs: List<PdfInput>, vm: PdfToolsViewModel) {
    val state = vm.protect
    val ids = inputs.map { it.id }
    LaunchedEffect(ids) { vm.findSigned(inputs) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Segments(listOf(false, true), state.removing, onSelect = { state.removing = it }) {
            stringResource(if (it) R.string.protect_remove else R.string.protect_add)
        }
        if (state.removing) {
            ProtectNote(R.string.protect_remove_note)
        } else {
            PasswordFields(state)
            ProtectNote(R.string.protect_advice)
            ProtectNote(R.string.protect_note)
        }
        val signed = inputs.filter { it.id in state.signed }
        if (signed.isNotEmpty()) {
            val note = stringResource(R.string.docinfo_signed_note)
            if (inputs.size == 1) {
                ProtectNote(R.string.docinfo_signed_note)
            } else {
                for (input in signed) ProtectText(stringResource(R.string.file_problem, input.name, note))
            }
        }
    }
}

/**
 * The password and the password again, masked until shown. While they show, the window is marked
 * secure, so the password can't be caught by a screenshot, a recording or the picture of Usugami
 * among the recent apps.
 */
@Composable
private fun PasswordFields(state: ProtectState) {
    // Not saved: turning the phone masks the fields again.
    var shown by remember { mutableStateOf(false) }
    val window = LocalActivity.current?.window
    DisposableEffect(shown, window) {
        // Read now: when this is disposed, `shown` already has its next value.
        val secure = shown
        if (secure) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (secure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    val second = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val onShown = { shown = !shown }

    val problem = state.problem?.let {
        stringResource(
            when (it) {
                PdfPasswordProblem.TOO_LONG -> R.string.protect_too_long
                PdfPasswordProblem.CHARACTER -> R.string.protect_character
                PdfPasswordProblem.DIRECTION -> R.string.protect_direction
            },
        )
    }
    PasswordField(
        value = state.password,
        onValueChange = { state.password = it },
        label = R.string.pdf_password_hint,
        error = problem,
        shown = shown,
        onShown = onShown,
        imeAction = ImeAction.Next,
        // To the second field, not to the button that shows the password, which lies between them.
        keyboardActions = KeyboardActions(onNext = { second.requestFocus() }),
    )
    PasswordField(
        value = state.again,
        onValueChange = { state.again = it },
        label = R.string.protect_again,
        error = if (state.mismatch) stringResource(R.string.protect_mismatch) else null,
        shown = shown,
        onShown = onShown,
        imeAction = ImeAction.Done,
        // Only closes the keyboard: Add password is tapped.
        keyboardActions = KeyboardActions(onDone = {
            keyboard?.hide()
            focus.clearFocus()
        }),
        modifier = Modifier.focusRequester(second),
    )
}

/**
 * One password field, with the button that shows or hides both. The keyboard is a password keyboard
 * also while the password shows: no suggestions, and nothing typed here is learnt.
 */
@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes label: Int,
    error: String?,
    shown: Boolean,
    onShown: () -> Unit,
    imeAction: ImeAction,
    keyboardActions: KeyboardActions,
    modifier: Modifier = Modifier,
) {
    WellField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(label)) },
        isError = error != null,
        errorMessage = error,
        supportingText = error?.let {
            { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        },
        trailingIcon = {
            GlyphButton(onClick = onShown) {
                Icon(
                    if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = stringResource(if (shown) R.string.protect_hide else R.string.protect_show),
                )
            }
        },
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = imeAction),
        keyboardActions = keyboardActions,
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun ProtectNote(@StringRes text: Int) = ProtectText(stringResource(text))

@Composable
private fun ProtectText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp),
    )
}
