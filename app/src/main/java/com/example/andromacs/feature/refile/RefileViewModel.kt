package com.example.andromacs.feature.refile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** UI state of the refile flow (T-050). */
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
) {
    val canConfirm: Boolean
        get() = !busy && !loadingDocument && (targetIsRoot || selectedTargetStartLine >= 0)
}

/**
 * Selects a target file/headline and commits a native refile (T-050).
 *
 * The source file/headline are fixed when the screen opens (long-press in the
 * outline). All repository work is suspend; the UI only observes state.
 */
class RefileViewModel(
    private val repository: RefileRepository,
    val sourcePath: String,
    val sourceStartLine: Int,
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
            )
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
            )
        }
    }

    fun selectRoot() {
        _state.update {
            it.copy(selectedTargetStartLine = -1, selectedTargetLevel = 0, targetIsRoot = true)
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
            )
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

    companion object {
        private const val PERF_REFILE_MOVE = "perf.refile.move"

        fun factory(
            repository: RefileRepository,
            sourcePath: String,
            sourceStartLine: Int,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(RefileViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return RefileViewModel(repository, sourcePath, sourceStartLine) as T
            }
        }
    }
}
