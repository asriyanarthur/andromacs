package com.example.andromacs.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.EditHistory
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.feature.outline.NarrowingSession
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
 * Availability of undo/redo (T-031). Kept separate from [EditorState] so the
 * top bar can update without rebuilding the text field state.
 */
data class EditorHistoryState(
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
)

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
    private val narrowingSession: NarrowingSession = NarrowingSession(),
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

    private val _historyState = MutableStateFlow(EditorHistoryState())

    /** Availability of undo/redo for the top bar (T-031). */
    val historyState: StateFlow<EditorHistoryState> = _historyState.asStateFlow()

    private val _narrowing = MutableStateFlow(EditorNarrowingState())

    /**
     * Narrowed view of the loaded file (S-017 FR-3/FR-4, T-103).
     *
     * Resolved from the process-wide [NarrowingSession] (the same subtree the
     * outline focused) when the buffer loads. It is a pure representation: the
     * buffer stays the whole document, so undo/redo, dirty and save keep
     * operating on the full file (FR-8, FR-11). A `null` [window] means the
     * normal whole-file editor (FR-10).
     */
    val narrowingState: StateFlow<EditorNarrowingState> = _narrowing.asStateFlow()

    private var history: EditHistory? = null

    /**
     * Window shown for each undo/redo snapshot (T-103 fix, FR-8 undo/redo).
     * Kept in lockstep with [EditHistory] stacks by [trimWindowHistory].
     */
    private val undoWindows = ArrayDeque<EditorWindow?>()
    private val redoWindows = ArrayDeque<EditorWindow?>()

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
            history = null
            undoWindows.clear()
            redoWindows.clear()
            publishHistory()
            val result = try {
                AppLog.measureSuspend(PERF_EDITOR_LOAD) {
                    withContext(ioDispatcher) { repository.load(relativePath) }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                EditorLoadResult.Failure(EditorErrorReason.READ_ERROR, error.message)
            }

            _state.value = when (result) {
                is EditorLoadResult.Loaded -> {
                    history = EditHistory(result.buffer)
                    publishHistory()
                    // A fresh load re-applies the session focus (US-28); an
                    // invalid range falls back to the whole file with an
                    // explanation instead of failing (FR-8 edge cases).
                    _narrowing.value = resolveNarrowing(result.buffer)
                    EditorState.Loaded(result.buffer)
                }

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
     * In whole-file mode [EditorBuffer.withEditableText] replaces everything; in
     * narrowed mode only [EditorNarrowingState.window] lines are rewritten via
     * [EditorBuffer.replaceWindowEdit], so every byte outside the focused subtree
     * stays identical (S-017 FR-5) and the window follows the typed text when it
     * grows or shrinks. Neither path parses/indexes.
     */
    fun onTextChanged(text: String) {
        val loaded = _state.value as? EditorState.Loaded ?: return
        val window = _narrowing.value.window
        val next: EditorBuffer
        if (window != null && window.endExclusive <= loaded.buffer.lineCount) {
            // The typed text may span more/fewer lines than the old window; the
            // window must follow it, otherwise the field would show only a
            // prefix of the input and the next edit would drop the rest.
            val edit = loaded.buffer.replaceWindowEdit(window, text)
            if (edit.buffer === loaded.buffer) return
            next = edit.buffer
            _narrowing.value = _narrowing.value.copy(window = edit.window)
        } else {
            next = loaded.buffer.withEditableText(text)
            if (next === loaded.buffer) return
        }
        val currentHistory = history ?: EditHistory(loaded.buffer).also { history = it }
        // The snapshot being replaced was shown with the old window.
        undoWindows.addLast(window)
        redoWindows.clear()
        val updated = currentHistory.record(next)
        trimWindowHistory()
        _state.value = EditorState.Loaded(updated)
        revalidateWindow(updated)
        publishHistory()
        if (_saveState.value !is EditorSaveState.Saving) {
            _saveState.value = EditorSaveState.Idle
        }
    }

    /**
     * "Показать весь файл" (S-017 FR-7): drops the local window and clears the
     * focus in the session, but leaves the outline filter untouched (OQ-031).
     * The buffer is not modified, so unsaved edits are kept.
     */
    fun showWholeFile() {
        if (_narrowing.value.window == null) return
        AppLog.event("ui.editor.narrow_widen")
        narrowingSession.clearFocus(relativePath)
        _narrowing.value = EditorNarrowingState()
    }

    /** Restores the previous buffer (T-031); returns `false` when unavailable. */
    fun undo(): Boolean {
        AppLog.event("ui.editor.undo")
        return restoreHistory(
            step = { it.undo() },
            takeWindow = { undoWindows.removeLastOrNull() },
            pushWindow = { redoWindows.addLast(it) },
        )
    }

    /** Re-applies the undone buffer (T-031); returns `false` when unavailable. */
    fun redo(): Boolean {
        AppLog.event("ui.editor.redo")
        return restoreHistory(
            step = { it.redo() },
            takeWindow = { redoWindows.removeLastOrNull() },
            pushWindow = { undoWindows.addLast(it) },
        )
    }

    private fun restoreHistory(
        step: (EditHistory) -> EditorBuffer?,
        takeWindow: () -> EditorWindow?,
        pushWindow: (EditorWindow?) -> Unit,
    ): Boolean {
        if (_saveState.value is EditorSaveState.Saving) return false
        val history = history ?: return false
        val restored = step(history) ?: return false
        // The window is part of the snapshot: undoing an edit that added lines
        // must restore the narrower window of that snapshot, not the current
        // (grown) one.
        val restoredWindow = takeWindow()
        pushWindow(_narrowing.value.window)
        _state.value = EditorState.Loaded(restored)
        applyRestoredWindow(restored, restoredWindow)
        trimWindowHistory()
        _saveState.value = EditorSaveState.Idle
        publishHistory()
        return true
    }

    /**
     * Re-applies the window recorded with the restored snapshot.
     *
     * Whole-file mode stays whole-file (undo never re-narrows after an explicit
     * "show whole file"); a range that no longer matches the buffer falls back
     * to the whole file with the "focus not found" explanation (FR-8).
     */
    private fun applyRestoredWindow(buffer: EditorBuffer, window: EditorWindow?) {
        val current = _narrowing.value
        if (current.window == null) return
        if (window == null || window.endExclusive > buffer.lineCount ||
            !looksLikeFocusHeadline(buffer, window)
        ) {
            _narrowing.value = current.copy(window = null, focusLost = true)
        } else {
            _narrowing.value = current.copy(window = window)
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
        AppLog.event("ui.editor.save")

        val bytes = loaded.buffer.toBytes()
        _saveState.value = EditorSaveState.Saving
        saveJob = viewModelScope.launch {
            val outcome = try {
                AppLog.measureSuspend(PERF_EDITOR_SAVE) {
                    withContext(ioDispatcher) { saveRepository.save(relativePath, bytes) }
                }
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
                        val savedBuffer = history?.markSaved() ?: current.buffer.markSaved()
                        _state.value = EditorState.Loaded(savedBuffer)
                        _saveState.value = EditorSaveState.Saved(
                            revision = outcome.result.revision,
                            usedFallback = outcome.result.usedFallback,
                        )
                        publishHistory()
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
                    AppLog.event("error.editor.save", EventKind.ERROR)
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
                    val savedBuffer = history?.markSaved() ?: current.buffer.markSaved()
                    _state.value = EditorState.Loaded(savedBuffer)
                    _saveState.value = EditorSaveState.Saved(
                        revision = outcome.result.revision,
                        usedFallback = outcome.result.usedFallback,
                    )
                    publishHistory()
                } else {
                    _saveState.value = EditorSaveState.Idle
                }
            }

            is ConflictOutcome.TheirsLoaded -> {
                val externalBuffer = EditorBuffer.fromBytes(outcome.bytes)
                // External reload is a new session baseline: local snapshots
                // would restore content the user explicitly chose to replace.
                // The old range may not exist in the external version; show the
                // whole file (S-017 FR-8 edge case).
                history = EditHistory(externalBuffer)
                undoWindows.clear()
                redoWindows.clear()
                _state.value = EditorState.Loaded(externalBuffer)
                _narrowing.value = EditorNarrowingState()
                _saveState.value = EditorSaveState.TheirsLoaded
                publishHistory()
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

    private fun publishHistory() {
        _historyState.value = EditorHistoryState(
            canUndo = history?.canUndo == true,
            canRedo = history?.canRedo == true,
        )
    }

    /** Keeps the window stacks the same length as the history stacks. */
    private fun trimWindowHistory() {
        val history = history ?: return
        while (undoWindows.size > history.undoCount) undoWindows.removeFirst()
        while (redoWindows.size > history.redoCount) redoWindows.removeFirst()
    }

    /**
     * Resolves the session focus into a window for [buffer] (S-017 FR-3/FR-4).
     *
     * [com.example.andromacs.feature.outline.FileNarrowing.focusRange] is an
     * inclusive [IntRange] (`startLine until endLine` from the outline), while
     * [EditorWindow] is half-open, hence `last + 1`. An out-of-bounds range
     * yields the whole file plus the "focus not found" explanation; a range
     * covering the whole document is not a narrowing (edge case: level-1
     * headline), so no banner is shown.
     *
     * The range is also checked against the buffer content without parsing: the
     * first line must look like the focused headline (starts with `*` and
     * contains the title). A stale range (lines shifted after an edit/save) must
     * not show someone else's lines, so it falls back to the whole file.
     */
    private fun resolveNarrowing(buffer: EditorBuffer): EditorNarrowingState {
        val session = narrowingSession.current(relativePath)
        val focus = session.focus ?: return EditorNarrowingState()
        val title = focus.title
        val range = session.focusRange ?: return EditorNarrowingState()
        val window = windowFor(buffer, range)
            ?: return EditorNarrowingState(title = title, focusLost = true)
        if (!looksLikeFocusHeadline(buffer, window)) {
            return EditorNarrowingState(title = title, focusLost = true)
        }
        if (window.startLine == 0 && window.endExclusive == buffer.lineCount) {
            return EditorNarrowingState()
        }
        return EditorNarrowingState(window = window, title = title)
    }

    /**
     * Cheap sanity check of a window against the buffer (no parser):
     * the first line must start with `*` and contain the focused title.
     */
    private fun looksLikeFocusHeadline(buffer: EditorBuffer, window: EditorWindow): Boolean {
        val title = narrowingSession.current(relativePath).focus?.title ?: return false
        val line = buffer.lines.getOrNull(window.startLine) ?: return false
        return line.startsWith("*") && line.contains(title)
    }

    private fun windowFor(buffer: EditorBuffer, range: IntRange): EditorWindow? {
        if (range.isEmpty()) return null
        val start = range.first
        if (start < 0 || range.last == Int.MAX_VALUE) return null
        val endExclusive = range.last + 1
        if (endExclusive > buffer.lineCount) return null
        return EditorWindow(start, endExclusive)
    }

    /** Drops the window when a buffer change made the range invalid (FR-8). */
    private fun revalidateWindow(buffer: EditorBuffer) {
        val current = _narrowing.value
        val window = current.window ?: return
        if (window.endExclusive <= buffer.lineCount) return
        _narrowing.value = current.copy(window = null, focusLost = true)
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
        private const val PERF_EDITOR_LOAD = "perf.editor.load"
        private const val PERF_EDITOR_SAVE = "perf.editor.save"

        fun factory(
            relativePath: String,
            repository: EditorDocumentRepository,
            saveRepository: EditorSaveRepository,
            narrowingSession: NarrowingSession = NarrowingSession(),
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
                    narrowingSession = narrowingSession,
                ) as T
            }
        }
    }
}
