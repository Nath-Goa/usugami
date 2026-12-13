package io.github.nath_goa.usugami.ui

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.isOutOfSpace
import io.github.nath_goa.usugami.data.FormDetails
import io.github.nath_goa.usugami.data.FormField
import io.github.nath_goa.usugami.data.PageMark
import io.github.nath_goa.usugami.data.PdfInput
import io.github.nath_goa.usugami.data.fillForm
import io.github.nath_goa.usugami.data.formDetails
import kotlinx.coroutines.CancellationException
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
    private val _changes = MutableStateFlow(handle.get<Bundle>(EDITS)?.let { saved ->
        saved.keySet().associate { it.toInt() to saved.getString(it).orEmpty() }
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
        keep(_changes.value.filter { (id, value) -> fields[id]?.let { it.original != value } == true })
    }

    fun edit(field: FormField, value: String) {
        if (_details.value?.fields?.contains(field) != true) return
        keep(if (value == field.original) _changes.value - field.id else _changes.value + (field.id to value))
    }

    private fun keep(values: Map<Int, String>) {
        _changes.value = values
        // An unusually long answer must not overflow Android's activity state. Keep such a draft
        // in the view model alone (still across rotation), never restore a partial or older one.
        if (values.isEmpty() || values.entries.sumOf { 32L + it.value.length } > 32768L) {
            handle.remove<Bundle>(EDITS)
        } else {
            handle[EDITS] = Bundle().apply { values.forEach { (id, value) -> putString(id.toString(), value) } }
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
        const val EDITS = "formEdits"
    }
}

internal fun PdfToolsViewModel.loadForm(input: PdfInput) {
    if (inputs.value.singleOrNull()?.id != input.id || !form.begin(input.id)) return
    form.reading = viewModelScope.launch {
        var noSpace = false
        val details = try {
            withContext(fileOps) {
                val job = coroutineContext[Job]!!
                if (input.file.isFile) engine.formDetails(input, PageMark(getApplication())) { job.ensureActive() } else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            noSpace = e.isOutOfSpace()
            null
        } catch (_: LinkageError) {
            null
        } catch (_: StackOverflowError) {
            null
        } catch (_: OutOfMemoryError) {
            null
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
