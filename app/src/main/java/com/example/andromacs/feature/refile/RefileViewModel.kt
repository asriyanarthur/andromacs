package com.example.andromacs.feature.refile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.emacs.EmacsRefilePlan
import com.example.andromacs.core.emacs.EmacsRefileSource
import com.example.andromacs.core.emacs.RefilePlanParams
import com.example.andromacs.core.io.save.RefileCommitOutcome
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SavePreflight
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** User-facing failure categories of the Emacs refile mode (T-095). */
enum class EmacsRefileError {
    /** A file is not tracked in the mirror yet (needs a sync). */
    NOT_SYNCED,

    /** CAS mismatch on either file: the preview is stale, re-plan (S-016 §8). */
    STALE,

    /** Engine disabled/unavailable (FR-7). */
    UNAVAILABLE,

    /** Engine did not answer in time (FR-9). */
    TIMEOUT,

    /** Engine/protocol error (FR-9). */
    ENGINE,

    /** Invalid source/target line or plan. */
    INVALID,

    /** source == target is not supported in v1 (AC-7); use the native refile. */
    SAME_FILE,

    /** Subtree exceeds the 16 KiB plan budget (OQ-046); use the native refile. */
    TOO_LARGE,
}

/** A refile plan awaiting the user's «Записать»/«Отмена» (FR-4, two files). */
data class EmacsRefilePreview(
    val sourcePath: String,
    val targetPath: String,
    val rangeStart: Int,
    val rangeEnd: Int,
    val targetLine: Int,
    val text: String,
    /** The subtree lines leaving the source (for the preview). */
    val removedText: String,
    val sourceRevision: Long,
    val sourceHash: String,
    val targetRevision: Long,
    val targetHash: String,
)

/** UI state of the refile flow (T-050; Emacs mode T-095). */
data class RefileUiState(
    val loadingFiles: Boolean = true,
    val files: List<String> = emptyList(),
    val selectedFile: String? = null,
    val document: OrgDocument? = null,
    val loadingDocument: Boolean = false,
    val selectedTargetStartLine: Int = -1,
    val selectedTargetLevel: Int = 0,
    val targetIsRoot: Boolean = false,
    val busy: Boolean = false,
    val failure: RefileFailure? = null,
    val partialRolledBack: Boolean? = null,
    val moved: Boolean = false,
    // Emacs mode (T-095).
    val planning: Boolean = false,
    val writing: Boolean = false,
    val preview: EmacsRefilePreview? = null,
    val stale: Boolean = false,
    val emacsError: EmacsRefileError? = null,
    val emacsErrorDetail: String? = null,
) {
    val canConfirm: Boolean
        get() = !busy && !loadingDocument && (targetIsRoot || selectedTargetStartLine >= 0)

    val canPlan: Boolean
        get() = !busy && !planning && !writing && preview == null && !loadingDocument &&
            selectedFile != null && (targetIsRoot || selectedTargetStartLine >= 0)

    val canWrite: Boolean
        get() = !writing && !planning && preview != null && !stale && !moved
}

/**
 * Selects a target file/headline and commits a refile (T-050; T-095).
 *
 * The source file/headline are fixed when the screen opens. Two modes share the
 * same target picker: the native [RefileRepository] commit (default), and — when
 * an engine and writer are wired — the Emacs mode (S-016 US-22): [planEmacs]
 * asks the engine for a move plan (with both files' manifest revision/hash as
 * the CAS baseline) → two-file preview → [writeEmacs] applies it through
 * [EmacsRefileWriter] (save pipeline, rollback), or [cancelPreview] returns to
 * the picker without writing anything. A CAS conflict at plan or write time
 * marks the preview stale and offers [rePlan]. The native path is untouched and
 * remains the default when the engine is unavailable (ADR-0024).
 */
class RefileViewModel(
    private val repository: RefileRepository,
    val sourcePath: String,
    val sourceStartLine: Int,
    private val emacsSource: EmacsRefileSource? = null,
    private val emacsWriter: EmacsRefileWriter? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(RefileUiState())

    val state: StateFlow<RefileUiState> = _state.asStateFlow()

    init {
        loadFiles()
    }

    fun loadFiles() {
        viewModelScope.launch {
            _state.update { it.copy(loadingFiles = true, failure = null) }
            val files = try {
                repository.listFiles()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.update { it.copy(loadingFiles = false, failure = RefileFailure.LOAD_FAILED) }
                return@launch
            }
            _state.update {
                it.copy(
                    loadingFiles = false,
                    files = files,
                    failure = if (files.isEmpty()) RefileFailure.LOAD_FAILED else null,
                )
            }
        }
    }

    fun selectFile(relativePath: String) {
        _state.update {
            it.copy(
                selectedFile = relativePath,
                document = null,
                loadingDocument = true,
                selectedTargetStartLine = -1,
                selectedTargetLevel = 0,
                targetIsRoot = false,
                failure = null,
            ).resetEmacs()
        }
        viewModelScope.launch {
            val document = try {
                repository.loadOutline(relativePath)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.update {
                    it.copy(loadingDocument = false, failure = RefileFailure.LOAD_FAILED)
                }
                return@launch
            }
            _state.update { it.copy(loadingDocument = false, document = document) }
        }
    }

    fun selectHeadline(headline: Headline) {
        _state.update {
            it.copy(
                selectedTargetStartLine = headline.startLine,
                selectedTargetLevel = headline.level,
                targetIsRoot = false,
            ).resetEmacs()
        }
    }

    fun selectRoot() {
        _state.update {
            it.copy(selectedTargetStartLine = -1, selectedTargetLevel = 0, targetIsRoot = true)
                .resetEmacs()
        }
    }

    fun backToFiles() {
        _state.update {
            it.copy(
                selectedFile = null,
                document = null,
                selectedTargetStartLine = -1,
                selectedTargetLevel = 0,
                targetIsRoot = false,
                failure = null,
            ).resetEmacs()
        }
    }

    fun confirm() {
        AppLog.event("ui.refile.confirm")
        val current = _state.value
        val file = current.selectedFile ?: return
        if (!current.canConfirm) return

        _state.update { it.copy(busy = true, failure = null, partialRolledBack = null) }
        viewModelScope.launch {
            val outcome = try {
                AppLog.measureSuspend(PERF_REFILE_MOVE) {
                    repository.refile(
                        source = RefileSource(sourcePath, sourceStartLine),
                        target = RefileTarget(
                            relativePath = file,
                            startLine = if (current.targetIsRoot) {
                                -1
                            } else {
                                current.selectedTargetStartLine
                            },
                            level = if (current.targetIsRoot) 0 else current.selectedTargetLevel,
                        ),
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                RefileOutcome.Rejected(RefileFailure.SAVE_ERROR, file)
            }
            _state.update {
                when (outcome) {
                    RefileOutcome.Moved -> it.copy(busy = false, moved = true)
                    is RefileOutcome.Rejected -> it.copy(busy = false, failure = outcome.failure)
                    is RefileOutcome.PartiallyWritten -> it.copy(
                        busy = false,
                        failure = RefileFailure.SAVE_ERROR,
                        partialRolledBack = outcome.rolledBack,
                    )
                }
            }
        }
    }

    /** Emacs mode: request a move plan and show the two-file preview (T-095). */
    fun planEmacs() {
        val current = _state.value
        val source = emacsSource
        val writer = emacsWriter
        if (source == null || writer == null || !current.canPlan) return
        val file = current.selectedFile ?: return
        val targetLine = if (current.targetIsRoot) -1 else current.selectedTargetStartLine
        AppLog.event("ui.refile.emacs.plan")
        _state.update { it.copy(planning = true, emacsError = null, emacsErrorDetail = null, stale = false) }

        viewModelScope.launch {
            if (file == sourcePath) {
                _state.update { it.copy(planning = false, emacsError = EmacsRefileError.SAME_FILE) }
                return@launch
            }
            val sourceState = try {
                withContext(ioDispatcher) { writer.fileState(sourcePath) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            val targetState = try {
                withContext(ioDispatcher) { writer.fileState(file) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            if (sourceState == null || targetState == null) {
                _state.update { it.copy(planning = false, emacsError = EmacsRefileError.NOT_SYNCED) }
                return@launch
            }
            val params = try {
                RefilePlanParams(
                    sourcePath = sourcePath,
                    sourceLine = sourceStartLine,
                    targetPath = file,
                    targetLine = targetLine,
                    sourceRevision = sourceState.revision,
                    sourceHash = sourceState.hash,
                    targetRevision = targetState.revision,
                    targetHash = targetState.hash,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.update { it.copy(planning = false, emacsError = EmacsRefileError.INVALID) }
                return@launch
            }

            val result = withContext(ioDispatcher) { source.plan(params) }
            if (result is EmacsRefilePlan.Proposed) {
                val removed = withContext(ioDispatcher) {
                    removedText(writer, sourcePath, result.rangeStart, result.rangeEnd)
                }
                _state.update { state ->
                    if (removed == null) {
                        state.copy(planning = false, emacsError = EmacsRefileError.ENGINE)
                    } else {
                        state.copy(
                            planning = false,
                            preview = EmacsRefilePreview(
                                sourcePath = sourcePath,
                                targetPath = file,
                                rangeStart = result.rangeStart,
                                rangeEnd = result.rangeEnd,
                                targetLine = result.line,
                                text = result.text,
                                removedText = removed,
                                sourceRevision = sourceState.revision,
                                sourceHash = sourceState.hash,
                                targetRevision = targetState.revision,
                                targetHash = targetState.hash,
                            ),
                        )
                    }
                }
                return@launch
            }
            _state.update { state ->
                when (result) {
                    EmacsRefilePlan.Conflict -> state.copy(
                        planning = false, stale = true, emacsError = EmacsRefileError.STALE,
                    )

                    EmacsRefilePlan.SameFile -> state.copy(
                        planning = false, emacsError = EmacsRefileError.SAME_FILE,
                    )

                    EmacsRefilePlan.TooLarge -> state.copy(
                        planning = false, emacsError = EmacsRefileError.TOO_LARGE,
                    )

                    EmacsRefilePlan.Unavailable -> state.copy(
                        planning = false, emacsError = EmacsRefileError.UNAVAILABLE,
                    )

                    EmacsRefilePlan.Timeout -> state.copy(
                        planning = false, emacsError = EmacsRefileError.TIMEOUT,
                    )

                    is EmacsRefilePlan.Failed -> state.copy(
                        planning = false,
                        emacsError = EmacsRefileError.ENGINE,
                        emacsErrorDetail = result.reason,
                    )

                    is EmacsRefilePlan.Proposed -> state
                }
            }
        }
    }

    /** Emacs mode: apply the previewed plan through the two-file commit (T-095). */
    fun writeEmacs() {
        val current = _state.value
        val preview = current.preview
        val writer = emacsWriter
        if (writer == null || preview == null || !current.canWrite) return
        AppLog.event("ui.refile.emacs.write")
        _state.update { it.copy(writing = true, emacsError = null, emacsErrorDetail = null) }

        viewModelScope.launch {
            val outcome = try {
                withContext(ioDispatcher) {
                    writer.refileEmacs(
                        EmacsRefileWriteRequest(
                            sourcePath = preview.sourcePath,
                            targetPath = preview.targetPath,
                            rangeStart = preview.rangeStart,
                            rangeEnd = preview.rangeEnd,
                            targetLine = preview.targetLine,
                            text = preview.text,
                            sourceRevision = preview.sourceRevision,
                            sourceHash = preview.sourceHash,
                            targetRevision = preview.targetRevision,
                            targetHash = preview.targetHash,
                        ),
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                RefileCommitOutcome.Rejected(
                    relativePath = preview.sourcePath,
                    reason = SavePreflight.Error(SaveErrorCode.PROVIDER_ERROR, error.message),
                )
            }
            _state.update { state ->
                when (outcome) {
                    is RefileCommitOutcome.Committed -> state.copy(writing = false, moved = true)

                    is RefileCommitOutcome.Rejected -> when (val reason = outcome.reason) {
                        is SavePreflight.Conflict -> state.copy(
                            writing = false, stale = true, emacsError = EmacsRefileError.STALE,
                        ).also { AppLog.event("error.refile.emacs.stale", EventKind.ERROR) }

                        is SavePreflight.Error -> state.copy(
                            writing = false,
                            failure = if (reason.code == SaveErrorCode.FILE_MISSING) {
                                RefileFailure.FILE_MISSING
                            } else {
                                RefileFailure.SAVE_ERROR
                            },
                        ).also { AppLog.event("error.refile.emacs.write", EventKind.ERROR) }

                        SavePreflight.Ready -> state.copy(
                            writing = false, failure = RefileFailure.SAVE_ERROR,
                        )
                    }

                    is RefileCommitOutcome.Partial -> state.copy(
                        writing = false,
                        failure = RefileFailure.SAVE_ERROR,
                        partialRolledBack = outcome.rolledBack,
                    )
                }
            }
        }
    }

    /** «Отмена»: discard the preview; nothing is written (T-095). */
    fun cancelPreview() {
        AppLog.event("ui.refile.emacs.cancel")
        _state.update { it.resetEmacs() }
    }

    /** Re-request a plan after a stale preview (S-016 §8). */
    fun rePlan() {
        _state.update { it.resetEmacs() }
        planEmacs()
    }

    private suspend fun removedText(
        writer: EmacsRefileWriter,
        path: String,
        rangeStart: Int,
        rangeEnd: Int,
    ): String? {
        val bytes = try {
            writer.readMirrorFile(path)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            val buffer = EditorBuffer.fromBytes(bytes)
            if (rangeStart < 0 || rangeEnd > buffer.lineCount || rangeEnd <= rangeStart) {
                null
            } else {
                buffer.range(rangeStart, rangeEnd).joinToString("\n")
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun RefileUiState.resetEmacs(): RefileUiState = copy(
        planning = false,
        writing = false,
        preview = null,
        stale = false,
        emacsError = null,
        emacsErrorDetail = null,
    )

    companion object {
        private const val PERF_REFILE_MOVE = "perf.refile.move"

        fun factory(
            repository: RefileRepository,
            sourcePath: String,
            sourceStartLine: Int,
            emacsSource: EmacsRefileSource? = null,
            emacsWriter: EmacsRefileWriter? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(RefileViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return RefileViewModel(
                    repository = repository,
                    sourcePath = sourcePath,
                    sourceStartLine = sourceStartLine,
                    emacsSource = emacsSource,
                    emacsWriter = emacsWriter,
                ) as T
            }
        }
    }
}