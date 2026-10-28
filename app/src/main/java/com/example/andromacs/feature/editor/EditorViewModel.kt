package com.example.andromacs.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the editable buffer of one file (S-005 FR-1, T-028).
 *
 * Editing only mutates [EditorBuffer] (no parser calls per keystroke); the
 * screen loads once and then edits the line buffer. Dirty state is content
 * based. Saving goes through [EditorSaveRepository] (T-029/T-030).
 *
 * Unsaved changes are protected when leaving: [requestExit] returns `true` and
 * sets [confirmDiscard] when the buffer is dirty; the UI shows the discard
 * dialog and either stays or navigates away. The dialog state is in memory.
 */
class EditorViewModel(
    private val relativePath: String,
    private val repository: EditorDocumentRepository,
    private val saveRepository: EditorSaveRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow<EditorState>(EditorState.Loading)

    val state: StateFlow<EditorState> = _state.asStateFlow()

    private val _confirmDiscard = MutableStateFlow(false)

    /** `true` while the "unsaved changes" dialog should be shown. */
    val confirmDiscard: StateFlow<Boolean> = _confirmDiscard.asStateFlow()

    private val _saveState = MutableStateFlow<EditorSaveState>(EditorSaveState.Idle)

    /** Progress/result of the save pipeline; `Conflict` opens the T-030 dialog. */
    val saveState: StateFlow<EditorSaveState> = _saveState.asStateFlow()

    private var loadJob: Job? = null
    private var saveJob: Job? = null

    val isDirty: Boolean
        get() = (_state.value as? EditorState.Loaded)?.buffer?.isDirty == true

    /** Loads (or reloads) the file from the mirror; resets unsaved state. */
    fun load() {
        loadJob?.cancel()
        saveJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = EditorState.Loading
            _confirmDiscard.value = false
            _saveState.value = EditorSaveState.Idle
            val result = try {
                withContext(ioDispatcher) { repository.load(relativePath) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                EditorLoadResult.Failure(EditorErrorReason.READ_ERROR, error.message)
            }

            _state.value = when (result) {
                is EditorLoadResult.Loaded -> EditorState.Loaded(result.buffer)
                is EditorLoadResult.Failure -> EditorState.Error(result.reason, result.message)
            }
        }
    }

    fun retry() {
        load()
    }

    /**
     * Applies the whole text from the editor widget.
     *
     * [EditorBuffer.withEditableText] preserves BOM/line-ending metadata and
     * final-newline state; no parsing/indexing happens here.
     */
    fun onTextChanged(text: String) {
        val loaded = _state.value as? EditorState.Loaded ?: return
        _state.value = EditorState.Loaded(loaded.buffer.withEditableText(text))
        if (_saveState.value !is EditorSaveState.Saving) {
            _saveState.value = EditorSaveState.Idle
        }
    }

    /**
     * Saves the current buffer through [EditorSaveRepository].
     *
     * On success the buffer is marked saved **only if** the content has not
     * changed while the write was in flight. Conflicts/errors keep the buffer
     * dirty and are exposed through [saveState]; conflicts open the T-030 dialog.
     */
    fun save() {
        val loaded = _state.value as? EditorState.Loaded ?: return
        if (_saveState.value is EditorSaveState.Saving) return

        val bytes = loaded.buffer.toBytes()
        _saveState.value = EditorSaveState.Saving
        saveJob = viewModelScope.launch {
            val outcome = try {
                withContext(ioDispatcher) { saveRepository.save(relativePath, bytes) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                SaveOutcome.Error(
                    code = SaveErrorCode.PROVIDER_ERROR,
                    message = error.message,
                )
            }

            when (outcome) {
                is SaveOutcome.Saved -> {
                    val current = _state.value as? EditorState.Loaded
                    if (current != null && current.buffer.toBytes().contentEquals(bytes)) {
                        _state.value = EditorState.Loaded(current.buffer.markSaved())
                        _saveState.value = EditorSaveState.Saved(
                            revision = outcome.result.revision,
                            usedFallback = outcome.result.usedFallback,
                        )
                    } else {
                        // Content changed during the write: do not mark the
                        // newer buffer clean; let the user save again.
                        _saveState.value = EditorSaveState.Idle
                    }
                }

                is SaveOutcome.Conflict -> {
                    _saveState.value = EditorSaveState.Conflict(outcome.conflict)
                }

                is SaveOutcome.Error -> {
                    _saveState.value = EditorSaveState.Error(
                        code = outcome.code,
                        message = outcome.message,
                        mirrorWritten = outcome.mirrorWritten,
                    )
                }
            }
        }
    }

    /**
     * Applies the user's choice from the T-030 conflict dialog.
     *
     * The buffer is marked clean only for USE_MINE/KEEP_THEIRS; SAVE_COPY
     * leaves the original unsaved (my version is in a sibling file).
     */
    fun resolveConflict(resolution: ConflictResolution) {
        if (_saveState.value is EditorSaveState.Saving) return
        val loaded = _state.value as? EditorState.Loaded ?: return
        val conflict = (_saveState.value as? EditorSaveState.Conflict)?.conflict ?: return
        val bytes = loaded.buffer.toBytes()

        _saveState.value = EditorSaveState.Saving
        saveJob = viewModelScope.launch {
            val outcome = try {
                withContext(ioDispatcher) {
                    saveRepository.resolve(conflict, resolution, bytes)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                ConflictOutcome.Error(
                    code = SaveErrorCode.PROVIDER_ERROR,
                    message = error.message,
                )
            }
            applyConflictOutcome(outcome, bytes)
        }
    }

    /**
     * FILE_MISSING recovery: saves the buffer as a sibling conflict copy.
     * (Creating a new document with the original name is not attempted here:
     * silently resurrecting a deleted file is surprising; T-030 exposes an
     * explicit copy action instead.)
     */
    fun saveCopy() {
        if (_saveState.value is EditorSaveState.Saving) return
        val loaded = _state.value as? EditorState.Loaded ?: return
        val error = _saveState.value as? EditorSaveState.Error ?: return
        if (error.code != SaveErrorCode.FILE_MISSING) return
        val bytes = loaded.buffer.toBytes()

        _saveState.value = EditorSaveState.Saving
        saveJob = viewModelScope.launch {
            val outcome = try {
                withContext(ioDispatcher) { saveRepository.saveCopy(relativePath, bytes) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                ConflictOutcome.Error(
                    code = SaveErrorCode.PROVIDER_ERROR,
                    message = error.message,
                )
            }
            applyConflictOutcome(outcome, bytes)
        }
    }

    private fun applyConflictOutcome(outcome: ConflictOutcome, savedBytes: ByteArray) {
        when (outcome) {
            is ConflictOutcome.MineSaved -> {
                val current = _state.value as? EditorState.Loaded
                if (current != null && current.buffer.toBytes().contentEquals(savedBytes)) {
                    _state.value = EditorState.Loaded(current.buffer.markSaved())
                    _saveState.value = EditorSaveState.Saved(
                        revision = outcome.result.revision,
                        usedFallback = outcome.result.usedFallback,
                    )
                } else {
                    _saveState.value = EditorSaveState.Idle
                }
            }

            is ConflictOutcome.TheirsLoaded -> {
                _state.value = EditorState.Loaded(EditorBuffer.fromBytes(outcome.bytes))
                _saveState.value = EditorSaveState.TheirsLoaded
            }

            is ConflictOutcome.CopySaved -> {
                _saveState.value = EditorSaveState.CopySaved(outcome.fileName)
            }

            is ConflictOutcome.ConflictAgain -> {
                _saveState.value = EditorSaveState.Conflict(outcome.conflict)
            }

            is ConflictOutcome.Error -> {
                _saveState.value = EditorSaveState.Error(
                    code = outcome.code,
                    message = outcome.message,
                    mirrorWritten = outcome.mirrorWritten,
                )
            }
        }
    }

    /**
     * Called on Back/top-bar navigation.
     *
     * @return `true` when the caller must show the discard dialog instead of
     *   navigating; `false` when it is safe to leave.
     */
    fun requestExit(): Boolean {
        val needsConfirmation = isDirty
        _confirmDiscard.value = needsConfirmation
        return needsConfirmation
    }

    /** "Остаться": keep editing and hide the dialog. */
    fun cancelExit() {
        _confirmDiscard.value = false
    }

    companion object {
        fun factory(
            relativePath: String,
            repository: EditorDocumentRepository,
            saveRepository: EditorSaveRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(EditorViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return EditorViewModel(
                    relativePath = relativePath,
                    repository = repository,
                    saveRepository = saveRepository,
                ) as T
            }
        }
    }
}
