package com.example.andromacs.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.EditorBuffer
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
 * based. Save/SAF write-back is deliberately not implemented here — T-029.
 *
 * Unsaved changes are protected when leaving: [requestExit] returns `true` and
 * sets [confirmDiscard] when the buffer is dirty; the UI shows the discard
 * dialog and either stays or navigates away. The dialog state is in memory.
 */
class EditorViewModel(
    private val relativePath: String,
    private val repository: EditorDocumentRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow<EditorState>(EditorState.Loading)

    val state: StateFlow<EditorState> = _state.asStateFlow()

    private val _confirmDiscard = MutableStateFlow(false)

    /** `true` while the "unsaved changes" dialog should be shown. */
    val confirmDiscard: StateFlow<Boolean> = _confirmDiscard.asStateFlow()

    private var loadJob: Job? = null

    val isDirty: Boolean
        get() = (_state.value as? EditorState.Loaded)?.buffer?.isDirty == true

    /** Loads (or reloads) the file from the mirror; resets unsaved state. */
    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = EditorState.Loading
            _confirmDiscard.value = false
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
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(EditorViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return EditorViewModel(
                    relativePath = relativePath,
                    repository = repository,
                ) as T
            }
        }
    }
}
