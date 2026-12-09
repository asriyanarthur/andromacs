package com.example.andromacs.feature.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.CaptureFormat
import com.example.andromacs.core.emacs.CaptureRenderParams
import com.example.andromacs.core.emacs.EmacsCaptureRender
import com.example.andromacs.core.emacs.EmacsCaptureSource
import com.example.andromacs.core.io.save.CaptureOutcome
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** User-facing failure categories of the Emacs capture mode (T-094). */
enum class EmacsCaptureError {
    /** Target is not tracked in the mirror yet (needs a sync). */
    NOT_SYNCED,

    /** CAS mismatch: the preview is stale, re-render (S-016 §8). */
    STALE,

    /** Engine disabled/unavailable (FR-7). */
    UNAVAILABLE,

    /** Engine did not answer in time (FR-9). */
    TIMEOUT,

    /** Engine/protocol error (FR-9). */
    ENGINE,

    /** Invalid target path or template. */
    INVALID,
}

/** A rendered proposal awaiting the user's «Записать»/«Отмена» (FR-4). */
data class EmacsCapturePreview(
    val insert: String,
    val line: Int,
    val targetPath: String,
    val revision: Long,
    val hash: String,
)

/** UI state of the Emacs capture mode (T-094, S-016 US-21). */
data class EmacsCaptureUiState(
    val template: String = "%t",
    val title: String = "",
    val targetPath: String = CaptureFormat.INBOX_RELATIVE_PATH,
    val olp: String = "",
    val rendering: Boolean = false,
    val writing: Boolean = false,
    val preview: EmacsCapturePreview? = null,
    val stale: Boolean = false,
    val error: EmacsCaptureError? = null,
    val errorDetail: String? = null,
    val completed: CaptureCompletion? = null,
) {
    val canRender: Boolean
        get() = !rendering && !writing && preview == null &&
            template.isNotBlank() && targetPath.isNotBlank()

    val canWrite: Boolean
        get() = !writing && !rendering && preview != null && !stale && completed == null
}

/**
 * Emacs capture mode ViewModel (T-094, S-016 US-21, ADR-0023).
 *
 * Flow: edit template/title/target/OLP → [render] asks the engine for a
 * proposal (with the target's manifest revision/hash as the CAS baseline) →
 * preview → [write] applies it through [EmacsCaptureWriter] (save pipeline),
 * or [cancelPreview] returns to editing without writing anything (TC-6). A CAS
 * conflict at render or write marks the preview stale and offers [reRender].
 *
 * Engine calls run off the main thread (NFR-08); the native capture path is
 * untouched and remains the default when the engine is unavailable (ADR-0024).
 */
class EmacsCaptureViewModel(
    private val source: EmacsCaptureSource,
    private val writer: EmacsCaptureWriter,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(EmacsCaptureUiState())

    val state: StateFlow<EmacsCaptureUiState> = _state.asStateFlow()

    fun onTemplateChanged(value: String) = editField { copy(template = value) }

    fun onTitleChanged(value: String) = editField { copy(title = value) }

    fun onTargetChanged(value: String) = editField { copy(targetPath = value) }

    fun onOlpChanged(value: String) = editField { copy(olp = value) }

    private fun editField(transform: EmacsCaptureUiState.() -> EmacsCaptureUiState) {
        val current = _state.value
        if (current.preview != null || current.rendering || current.writing) return
        _state.value = current.transform().copy(error = null, errorDetail = null, stale = false)
    }

    fun render() {
        val current = _state.value
        if (!current.canRender) return
        AppLog.event("ui.capture.emacs.render")
        _state.value = current.copy(rendering = true, error = null, errorDetail = null, stale = false)

        viewModelScope.launch {
            val target = try {
                withContext(ioDispatcher) { writer.targetState(current.targetPath) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            if (target == null) {
                _state.value = _state.value.copy(rendering = false, error = EmacsCaptureError.NOT_SYNCED)
                return@launch
            }

            val olp = current.olp.split('/')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .takeIf { it.isNotEmpty() }
            val params = try {
                CaptureRenderParams(
                    path = current.targetPath,
                    template = current.template,
                    revision = target.revision,
                    hash = target.hash,
                    title = current.title.takeIf { it.isNotBlank() },
                    olp = olp,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.value = _state.value.copy(rendering = false, error = EmacsCaptureError.INVALID)
                return@launch
            }

            val result = withContext(ioDispatcher) { source.render(params) }
            _state.value = when (result) {
                is EmacsCaptureRender.Proposed -> _state.value.copy(
                    rendering = false,
                    preview = EmacsCapturePreview(
                        insert = result.insert,
                        line = result.line,
                        targetPath = current.targetPath,
                        revision = target.revision,
                        hash = target.hash,
                    ),
                )

                EmacsCaptureRender.Conflict -> _state.value.copy(
                    rendering = false,
                    stale = true,
                    error = EmacsCaptureError.STALE,
                )

                EmacsCaptureRender.Unavailable -> _state.value.copy(
                    rendering = false,
                    error = EmacsCaptureError.UNAVAILABLE,
                )

                EmacsCaptureRender.Timeout -> _state.value.copy(
                    rendering = false,
                    error = EmacsCaptureError.TIMEOUT,
                )

                is EmacsCaptureRender.Failed -> _state.value.copy(
                    rendering = false,
                    error = EmacsCaptureError.ENGINE,
                    errorDetail = result.reason,
                )
            }
        }
    }

    fun write() {
        val current = _state.value
        val preview = current.preview ?: return
        if (!current.canWrite) return
        AppLog.event("ui.capture.emacs.write")
        _state.value = current.copy(writing = true, error = null, errorDetail = null)

        viewModelScope.launch {
            val outcome = try {
                withContext(ioDispatcher) {
                    writer.captureEmacs(
                        targetPath = preview.targetPath,
                        insert = preview.insert,
                        line = preview.line,
                        expectedRevision = preview.revision,
                        expectedHash = preview.hash,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                CaptureOutcome.Error(SaveErrorCode.PROVIDER_ERROR, error.message)
            }

            _state.value = when (outcome) {
                is CaptureOutcome.Created -> _state.value.copy(
                    writing = false,
                    completed = CaptureCompletion(created = true),
                )

                is CaptureOutcome.Appended -> _state.value.copy(
                    writing = false,
                    completed = CaptureCompletion(created = false),
                )

                is CaptureOutcome.Error ->
                    if (outcome.code == SaveErrorCode.CONFLICT) {
                        _state.value.copy(
                            writing = false,
                            stale = true,
                            error = EmacsCaptureError.STALE,
                        ).also { AppLog.event("error.capture.emacs.stale", EventKind.ERROR) }
                    } else {
                        _state.value.copy(
                            writing = false,
                            error = EmacsCaptureError.ENGINE,
                            errorDetail = outcome.message,
                        ).also { AppLog.event("error.capture.emacs.write", EventKind.ERROR) }
                    }
            }
        }
    }

    /** «Отмена»: discard the preview; nothing is written (TC-6). */
    fun cancelPreview() {
        AppLog.event("ui.capture.emacs.cancel")
        _state.value = _state.value.copy(preview = null, stale = false, error = null, errorDetail = null)
    }

    /** Re-request a proposal after a stale preview (S-016 §8). */
    fun reRender() {
        _state.value = _state.value.copy(preview = null, stale = false, error = null, errorDetail = null)
        render()
    }

    companion object {
        fun factory(
            source: EmacsCaptureSource,
            writer: EmacsCaptureWriter,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(EmacsCaptureViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return EmacsCaptureViewModel(source = source, writer = writer) as T
            }
        }
    }
}
