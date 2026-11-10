package com.example.andromacs.feature.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.CaptureTemplate
import com.example.andromacs.core.editor.CaptureTemplates
import com.example.andromacs.core.io.save.CaptureOutcome
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Result passed back to the file list after a successful capture. */
data class CaptureCompletion(val created: Boolean)

/** UI state of capture-lite (T-032). */
data class CaptureUiState(
    val text: String = "",
    val saving: Boolean = false,
    val errorCode: SaveErrorCode? = null,
    val errorMessage: String? = null,
    val completed: CaptureCompletion? = null,
    val templates: List<CaptureTemplate> = emptyList(),
    val selectedTemplateId: String? = null,
) {
    val selectedTemplate: CaptureTemplate?
        get() = templates.firstOrNull { template -> template.id == selectedTemplateId }

    val canSave: Boolean
        get() = !saving && completed == null &&
            (selectedTemplate != null || text.isNotBlank())
}

/**
 * Capture-lite ViewModel (S-005 US-10, T-032).
 *
 * Appends the note to `inbox.org` through [CaptureRepository]; the repository
 * owns the SavePipeline/conflict handling. Empty input is rejected by
 * [canSave]/[save] so no blank entry is created.
 */
class CaptureViewModel(
    private val repository: CaptureRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val templateRepository: CaptureTemplateRepository? = null,
    private val templateWriter: CaptureTemplateWriter? = null,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {

    private val _state = MutableStateFlow(CaptureUiState())

    val state: StateFlow<CaptureUiState> = _state.asStateFlow()

    init {
        loadTemplates()
    }

    private fun loadTemplates() {
        val repository = templateRepository ?: return
        viewModelScope.launch {
            val templates = try {
                withContext(ioDispatcher) { repository.templates() }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                emptyList()
            }
            if (templates.isEmpty()) return@launch
            _state.value = _state.value.copy(
                templates = templates,
                selectedTemplateId = templates
                    .firstOrNull { template -> template.id == CaptureTemplates.DEFAULT_ID }
                    ?.id
                    ?: templates.first().id,
            )
        }
    }

    fun onTemplateSelected(id: String) {
        if (_state.value.templates.none { template -> template.id == id }) return
        _state.value = _state.value.copy(selectedTemplateId = id)
    }

    fun onTextChanged(text: String) {
        _state.value = _state.value.copy(
            text = text,
            errorCode = null,
            errorMessage = null,
        )
    }

    fun save() {
        AppLog.event("ui.capture.save")
        val current = _state.value
        if (!current.canSave) return
        val note = current.text
        _state.value = current.copy(saving = true, errorCode = null, errorMessage = null)

        viewModelScope.launch {
            val timestamp = now()
            val template = current.selectedTemplate
            val writer = templateWriter
            val outcome = try {
                AppLog.measureSuspend(PERF_CAPTURE_SAVE) {
                    if (template != null && writer != null) {
                        val rendered = CaptureTemplates.render(
                            template = template,
                            timestamp = Instant.ofEpochMilli(timestamp)
                                .atZone(zoneId)
                                .toLocalDateTime(),
                            note = note,
                        )
                        withContext(ioDispatcher) {
                            writer.captureTemplate(template.targetFile, rendered, timestamp)
                        }
                    } else {
                        withContext(ioDispatcher) { repository.capture(note, timestamp) }
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                CaptureOutcome.Error(
                    code = SaveErrorCode.PROVIDER_ERROR,
                    message = error.message,
                )
            }

            _state.value = when (outcome) {
                is CaptureOutcome.Created -> _state.value.copy(
                    saving = false,
                    completed = CaptureCompletion(created = true),
                )

                is CaptureOutcome.Appended -> _state.value.copy(
                    saving = false,
                    completed = CaptureCompletion(created = false),
                )

                is CaptureOutcome.Error -> _state.value.copy(
                    saving = false,
                    errorCode = outcome.code,
                    errorMessage = outcome.message,
                ).also { AppLog.event("error.capture.save", EventKind.ERROR) }
            }
        }
    }

    companion object {
        private const val PERF_CAPTURE_SAVE = "perf.capture.save"

        fun factory(
            repository: CaptureRepository,
            templateRepository: CaptureTemplateRepository? = null,
            templateWriter: CaptureTemplateWriter? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(CaptureViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return CaptureViewModel(
                    repository = repository,
                    templateRepository = templateRepository,
                    templateWriter = templateWriter,
                ) as T
            }
        }
    }
}
