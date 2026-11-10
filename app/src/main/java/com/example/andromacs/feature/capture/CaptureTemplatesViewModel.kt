package com.example.andromacs.feature.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.CaptureTemplate
import com.example.andromacs.core.editor.CaptureTemplateValidation
import com.example.andromacs.core.editor.CaptureTemplates
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** UI state of the capture template manager (T-054). */
data class CaptureTemplatesUiState(
    val loading: Boolean = true,
    val templates: List<CaptureTemplate> = emptyList(),
    val editing: CaptureTemplate? = null,
    val isNew: Boolean = false,
    val validation: CaptureTemplateValidation? = null,
    val saving: Boolean = false,
    val error: Boolean = false,
)

/**
 * CRUD over [CaptureTemplateRepository] (T-054).
 *
 * The built-in inbox template is shown read-only. Validation runs before save;
 * invalid templates never reach DataStore.
 */
class CaptureTemplatesViewModel(
    private val repository: CaptureTemplateRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(CaptureTemplatesUiState())

    val state: StateFlow<CaptureTemplatesUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = false)
            val templates = try {
                repository.templates()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.value = _state.value.copy(loading = false, error = true)
                return@launch
            }
            _state.value = _state.value.copy(loading = false, templates = templates)
        }
    }

    fun startCreate() {
        AppLog.event("ui.capture_templates.create")
        _state.value = _state.value.copy(
            editing = CaptureTemplate(
                id = UUID.randomUUID().toString(),
                name = "",
                targetFile = "inbox.org",
                headline = "%t",
            ),
            isNew = true,
            validation = null,
        )
    }

    fun startEdit(template: CaptureTemplate) {
        if (template.id == CaptureTemplates.DEFAULT_ID) return
        AppLog.event("ui.capture_templates.edit")
        _state.value = _state.value.copy(
            editing = template,
            isNew = false,
            validation = null,
        )
    }

    fun update(transform: (CaptureTemplate) -> CaptureTemplate) {
        val editing = _state.value.editing ?: return
        _state.value = _state.value.copy(editing = transform(editing), validation = null)
    }

    fun cancelEdit() {
        _state.value = _state.value.copy(editing = null, validation = null)
    }

    fun save() {
        AppLog.event("ui.capture_templates.save")
        val editing = _state.value.editing ?: return
        val validation = CaptureTemplates.validate(editing)
        if (validation is CaptureTemplateValidation.Invalid) {
            _state.value = _state.value.copy(validation = validation)
            return
        }
        _state.value = _state.value.copy(saving = true, validation = null)
        viewModelScope.launch {
            val failure = try {
                AppLog.measureSuspend(PERF_CAPTURE_TEMPLATE_SAVE) {
                    repository.save(editing)
                }
                false
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                true
            }
            if (failure) {
                AppLog.event("error.capture.template.save", EventKind.ERROR)
            }
            _state.value = if (failure) {
                _state.value.copy(saving = false, error = true)
            } else {
                _state.value.copy(saving = false, editing = null)
            }
            if (!failure) load()
        }
    }

    fun delete(template: CaptureTemplate) {
        if (template.id == CaptureTemplates.DEFAULT_ID) return
        AppLog.event("ui.capture_templates.delete")
        viewModelScope.launch {
            try {
                repository.delete(template.id)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.value = _state.value.copy(error = true)
                return@launch
            }
            load()
        }
    }

    companion object {
        private const val PERF_CAPTURE_TEMPLATE_SAVE = "perf.capture.template.save"

        fun factory(repository: CaptureTemplateRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(CaptureTemplatesViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return CaptureTemplatesViewModel(repository) as T
                }
            }
    }
}
