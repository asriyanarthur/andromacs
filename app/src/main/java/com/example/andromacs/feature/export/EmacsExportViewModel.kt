package com.example.andromacs.feature.export

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EmacsExportPath
import com.example.andromacs.core.emacs.NoopEmacsEngine
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** User-facing failure categories of the Emacs export flow (T-096, FR-9). */
enum class EmacsExportError {
    /** Engine disabled/unavailable (FR-7). */
    UNAVAILABLE,

    /** Engine did not answer in time (FR-9). */
    TIMEOUT,

    /** Engine/protocol error (FR-9); `error.emacs.*` is journalled. */
    ENGINE,

    /** No folder/root configured — nothing to export from. */
    NO_FOLDER,

    /** The SAF document could not be written (copy failed). */
    COPY_FAILED,
}

/** Phases of the export flow (T-096, S-016 US-23). */
enum class EmacsExportPhase {
    /** No export dialog is open. */
    Idle,

    /** Engine is off: explanation instead of the format choice (FR-7). */
    EngineRequired,

    /** The html/txt format choice is open. */
    ChoosingFormat,

    /** `export/run` is in flight («Emacs отвечает…»). */
    Running,

    /** txt result: the text is shown with «Сохранить через SAF». */
    TextReady,

    /** The SAF `ACTION_CREATE_DOCUMENT` dialog is open (html, or txt save). */
    AwaitingSaf,

    /** Copying the temp file into the created SAF document. */
    Saving,

    /** The document was saved; the temp file is deleted. */
    Done,

    /** Failure dialog; the app stays fully usable (FR-9, NFR-14). */
    Error,
}

/** UI state of the Emacs export flow (T-096). */
data class EmacsExportUiState(
    val phase: EmacsExportPhase = EmacsExportPhase.Idle,
    val format: String? = null,
    /** Mirror temp path of the current export (inside `.exports/`). */
    val outputPath: String? = null,
    /** Suggested SAF document name (`<file>.html|txt`). */
    val displayName: String? = null,
    /** Exported text of a txt result (shown before the SAF handoff). */
    val text: String? = null,
    val error: EmacsExportError? = null,
    /**
     * Monotonic SAF launch request: incremented on every transition INTO
     * [EmacsExportPhase.AwaitingSaf]. The screen launches the system dialog
     * once per request (a rotation must not launch it a second time).
     */
    val safRequest: Int = 0,
)

/**
 * Orchestrates one Emacs export (T-096, S-016 US-23, ADR-0023 §3).
 *
 * M-x `org-export` → [start] (engine off → [EmacsExportPhase.EngineRequired]
 * with the FR-7 explanation) → format choice → [choose] runs `export/run`
 * through [EmacsExportRepository] (the engine writes ONLY a new temp file in
 * `.exports/`; the source is never modified) → html goes straight to the SAF
 * `ACTION_CREATE_DOCUMENT` dialog, txt shows the text first. [onSafResult]
 * copies the temp file into the created document and deletes the temp; a
 * cancelled SAF dialog deletes the temp as well. [cancel] aborts any phase
 * and cleans the temp file; a late engine answer after a cancel is discarded
 * (session guard). Engine failures/timeout are journalled by the engine
 * decorator (`error.emacs.export/run`); the UI shows a message and stays
 * alive (FR-9, NFR-14).
 */
class EmacsExportViewModel(
    private val repository: EmacsExportRepository,
    private val engine: (() -> EmacsEngine)?,
    val sourcePath: String,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(EmacsExportUiState())

    val state: StateFlow<EmacsExportUiState> = _state.asStateFlow()

    /** Bumped on start/cancel so a late export answer cannot revive a flow. */
    private var session: Int = 0

    /** Opens the flow: format choice, or the engine-off explanation (FR-7). */
    fun start() {
        session++
        val current = engine?.invoke()
        val available = current != null && current !is NoopEmacsEngine
        AppLog.event(
            "ui.export.start",
            attributes = mapOf("engine" to if (available) "on" else "off"),
        )
        _state.value = EmacsExportUiState(
            phase = if (available) {
                EmacsExportPhase.ChoosingFormat
            } else {
                EmacsExportPhase.EngineRequired
            },
            safRequest = _state.value.safRequest,
        )
    }

    /** Runs the export as [format] (`html`/`txt`) after the format choice. */
    fun choose(format: String) {
        if (_state.value.phase != EmacsExportPhase.ChoosingFormat) return
        if (!EmacsExportPath.isSupportedFormat(format)) return
        val mySession = session
        AppLog.event("ui.export.format", attributes = mapOf("format" to format))
        _state.update {
            it.copy(phase = EmacsExportPhase.Running, format = format, error = null)
        }
        viewModelScope.launch {
            val outcome = try {
                repository.export(sourcePath, format)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                EmacsExportOutcome.Failed(error.message ?: error.javaClass.simpleName)
            }
            // A cancel during the request invalidates this answer; the temp
            // file (if the engine wrote one) is removed, nothing is shown.
            if (mySession != session) {
                if (outcome is EmacsExportOutcome.Exported) {
                    repository.deleteExport(outcome.outputPath)
                }
                return@launch
            }
            when (outcome) {
                is EmacsExportOutcome.Exported -> {
                    val displayName = EmacsExportPath.displayName(sourcePath, format)
                    if (format == EmacsExportPath.FORMAT_TXT) {
                        val bytes = repository.readExport(outcome.outputPath)
                        if (bytes == null) {
                            repository.deleteExport(outcome.outputPath)
                            fail(EmacsExportError.ENGINE)
                            return@launch
                        }
                        _state.update {
                            it.copy(
                                phase = EmacsExportPhase.TextReady,
                                outputPath = outcome.outputPath,
                                displayName = displayName,
                                text = bytes.toString(Charsets.UTF_8),
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                phase = EmacsExportPhase.AwaitingSaf,
                                outputPath = outcome.outputPath,
                                displayName = displayName,
                                safRequest = it.safRequest + 1,
                            )
                        }
                    }
                }

                EmacsExportOutcome.NoFolder -> fail(EmacsExportError.NO_FOLDER)
                EmacsExportOutcome.Unavailable -> fail(EmacsExportError.UNAVAILABLE)
                EmacsExportOutcome.Timeout -> fail(EmacsExportError.TIMEOUT)
                is EmacsExportOutcome.Failed -> fail(EmacsExportError.ENGINE)
            }
        }
    }

    /** txt preview → «Сохранить через SAF»: opens the SAF dialog. */
    fun saveText() {
        val current = _state.value
        if (current.phase != EmacsExportPhase.TextReady) return
        _state.update {
            it.copy(
                phase = EmacsExportPhase.AwaitingSaf,
                text = null,
                safRequest = it.safRequest + 1,
            )
        }
    }

    /**
     * Result of the SAF `ACTION_CREATE_DOCUMENT` dialog: [uri] is the created
     * document, `null` a cancel. The temp file is copied into the document
     * and deleted afterwards (AC-3); a cancel deletes it without a copy.
     */
    fun onSafResult(uri: Uri?) {
        val current = _state.value
        if (current.phase != EmacsExportPhase.AwaitingSaf) return
        val outputPath = current.outputPath ?: return
        if (uri == null) {
            AppLog.event("ui.export.cancel", attributes = mapOf("stage" to "saf"))
            cleanup(outputPath)
            _state.value = EmacsExportUiState(safRequest = current.safRequest)
            return
        }
        _state.update { it.copy(phase = EmacsExportPhase.Saving) }
        viewModelScope.launch {
            val copied = try {
                withContext(ioDispatcher) { repository.copyToDocument(outputPath, uri) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                false
            }
            repository.deleteExport(outputPath)
            if (copied) {
                AppLog.event("ui.export.saved")
                _state.value = EmacsExportUiState(
                    phase = EmacsExportPhase.Done,
                    safRequest = current.safRequest,
                )
            } else {
                AppLog.event(
                    "error.export.saf",
                    EventKind.ERROR,
                    mapOf("code" to "copy"),
                )
                fail(EmacsExportError.COPY_FAILED)
            }
        }
    }

    /** Cancels the flow from any dialog; the temp file is deleted (AC-3). */
    fun cancel() {
        val current = _state.value
        if (current.phase == EmacsExportPhase.Idle ||
            current.phase == EmacsExportPhase.Saving
        ) {
            return
        }
        session++
        AppLog.event("ui.export.cancel", attributes = mapOf("stage" to current.phase.name))
        current.outputPath?.let(::cleanup)
        _state.value = EmacsExportUiState(safRequest = current.safRequest)
    }

    /** Closes a terminal dialog (engine-off explanation / error / done). */
    fun dismiss() {
        val phase = _state.value.phase
        if (phase == EmacsExportPhase.EngineRequired ||
            phase == EmacsExportPhase.Error ||
            phase == EmacsExportPhase.Done
        ) {
            _state.value = EmacsExportUiState(safRequest = _state.value.safRequest)
        }
    }

    private fun fail(error: EmacsExportError) {
        _state.value = EmacsExportUiState(
            phase = EmacsExportPhase.Error,
            error = error,
            safRequest = _state.value.safRequest,
        )
    }

    private fun cleanup(outputPath: String) {
        viewModelScope.launch { repository.deleteExport(outputPath) }
    }

    companion object {
        fun factory(
            repository: EmacsExportRepository,
            engine: (() -> EmacsEngine)?,
            sourcePath: String,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(EmacsExportViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return EmacsExportViewModel(
                    repository = repository,
                    engine = engine,
                    sourcePath = sourcePath,
                ) as T
            }
        }
    }
}
