package io.github.nath_goa.usugami.ui.tools

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.form.FormAnswer
import io.github.nath_goa.usugami.core.isOutOfSpace
import io.github.nath_goa.usugami.data.tools.FormDetails
import io.github.nath_goa.usugami.data.tools.FormField
import io.github.nath_goa.usugami.data.tools.PageMark
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.fillForm
import io.github.nath_goa.usugami.data.tools.formDetails
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import io.github.nath_goa.usugami.ui.reader.guarded
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Only the edits belong in screen state. The PDF and its values are read afresh after process death. */
internal class FormState(private val handle: SavedStateHandle) : ToolState {
    private val _details = MutableStateFlow<FormDetails?>(null)
    val details = _details.asStateFlow()
    private val _changes = MutableStateFlow(handle.get<Bundle>(ANSWERS)?.let { saved ->
        saved.keySet().mapNotNull { key ->
            saved.getString(key)?.let(FormAnswer::restore)?.let { key.toInt() to it }
        }.toMap()
    }.orEmpty())
    val changes = _changes.asStateFlow()
    private val _generation = MutableStateFlow(0)
    val generation = _generation.asStateFlow()
    var reading: Job? = null

    override val hasUnsavedWork: Boolean get() = _changes.value.isNotEmpty()

    fun begin(id: Long): Boolean {
        if (handle.get<Long>(INPUT) != id) {
            clear()
            handle[INPUT] = id
        }
        return _details.value == null && reading?.isActive != true
    }

    fun loaded(form: FormDetails) {
        if (handle.get<Long>(INPUT) != form.inputId) return
        _details.value = form
        val fields = form.fields.associateBy { it.id }
        keep(_changes.value.filter { (id, answer) -> fields[id]?.let { it.entry.accepts(answer) && it.original != answer } == true })
    }

    fun edit(field: FormField, answer: FormAnswer) {
        if (_details.value?.fields?.contains(field) != true) return
        keep(if (answer == field.original) _changes.value - field.id else _changes.value + (field.id to answer))
    }

    private fun keep(values: Map<Int, FormAnswer>) {
        _changes.value = values
        // An unusually long answer must not overflow Android's activity state. Keep such a draft
        // in the view model alone (still across rotation), never restore a partial or older one.
        val saved = values.mapValues { it.value.saved() }
        if (saved.isEmpty() || saved.values.sumOf { 32L + it.length } > 32768L) {
            handle.remove<Bundle>(ANSWERS)
        } else {
            handle[ANSWERS] = Bundle().apply { saved.forEach { (id, answer) -> putString(id.toString(), answer) } }
        }
    }

    override fun clear() {
        reading?.cancel()
        reading = null
        _details.value = null
        handle.remove<Long>(INPUT)
        keep(emptyMap())
        _generation.value++
    }

    private companion object {
        const val INPUT = "formInput"
        const val ANSWERS = "formAnswers"
    }
}

internal fun PdfToolsViewModel.loadForm(input: PdfInput) {
    if (inputs.value.singleOrNull()?.id != input.id || !form.begin(input.id)) return
    form.reading = viewModelScope.launch {
        var noSpace = false
        val details = guarded(onFail = { e ->
            noSpace = e is Exception && e.isOutOfSpace()
            null
        }) {
            withContext(fileOps) {
                val job = coroutineContext[Job]!!
                if (input.file.isFile) engine.formDetails(input, PageMark(getApplication())) { job.ensureActive() } else null
            }
        }
        if (inputs.value.singleOrNull()?.id != input.id) return@launch
        if (details != null) {
            form.loaded(details)
        } else {
            if (!input.file.isFile) pluralMessage(R.plurals.msg_files_cleared, 1)
            else message(strings.getString(if (noSpace) R.string.open_no_space else R.string.pdf_import_failed))
            removeInput(input.id)
        }
    }
}

internal fun PdfToolsViewModel.runFillForm(input: PdfInput, fileName: String) {
    if (inputs.value.singleOrNull()?.id != input.id || form.details.value?.inputId != input.id) return
    val changes = form.changes.value
    if (changes.isEmpty()) return
    process(fileName, listOf(input)) { check -> listOf(engine.fillForm(input, changes, fileName, check)) }
}
