package com.example.andromacs.feature.projectreplace

import com.example.andromacs.core.editor.ReplaceEngine
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.feature.editor.EditorSaveState
import com.example.andromacs.feature.editor.EditorState
import com.example.andromacs.feature.editor.EditorViewModel
import com.example.andromacs.feature.editor.ReplaceStartResult
import com.example.andromacs.feature.search.ContentSearchOutcome
import com.example.andromacs.feature.search.ContentSearchRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Phase of one project-replace session (S-044 FR-R2, T-257). */
enum class ProjectReplacePhase { IDLE, INPUT, SCANNING, PREVIEW, TRAVERSING, DONE }

/**
 * One skipped file of the traversal (FR-R2.3): [reason] is a code
 * (`conflict`/`error`/`load-failed`) or a technical message; the UI localizes
 * the codes. The CAS conflict of an external edit skips the match WITH this
 * note and the traversal continues.
 */
data class ProjectReplaceSkip(val path: String, val reason: String)

/**
 * Published state of the project-replace session (T-257). The input dialog
 * reads [inputError]/[noMatches]/[scanError]; the preview reads [plan]; the
 * editor confirmation panel reads the traversal progress ([fileIndex]/
 * [currentPath]/[currentLine]/[replacedInFile]/[replacedTotal]/[busy]); the
 * done dialog reads the summary ([replacedTotal]/[skippedFiles]).
 *
 * [skippedFiles] carries the honest per-file notes: a CAS conflict of an
 * external edit skips the file WITH a note and the traversal continues
 * (FR-R2.3); a write error does the same.
 */
data class ProjectReplaceState(
    val phase: ProjectReplacePhase = ProjectReplacePhase.IDLE,
    val regexMode: Boolean = false,
    val pattern: String = "",
    val replacement: String = "",
    val plan: ProjectReplacePlan? = null,
    val fileIndex: Int = 0,
    val currentPath: String? = null,
    /** 0-based source line of the current match (panel info). */
    val currentLine: Int = 0,
    val replacedInFile: Int = 0,
    val replacedTotal: Int = 0,
    val skippedFiles: List<ProjectReplaceSkip> = emptyList(),
    /** A save/scan is in flight — the panel buttons are disabled. */
    val busy: Boolean = false,
    val inputError: ReplaceStartResult.Invalid? = null,
    val noMatches: Boolean = false,
    val scanError: String? = null,
) {
    val fileCount: Int get() = plan?.files?.size ?: 0
}

/**
 * Activity-scoped project-replace session (S-044 FR-R2/FR-R3, T-257) — the
 * [BufferRegistry]/`NarrowingSession` precedent: one instance in
 * `AppContainer`, plain class, JVM-tested with fakes.
 *
 * Flow: M-x `project-replace`/`project-query-replace-regexp` → [openInput] →
 * [run] (validation + dry-run scan through the EXISTING
 * [ContentSearchRepository]/`MirrorContentSearch`, limits 500/200, honest
 * truncated) → PREVIEW → [startTraversal] walks the plan file-by-file. Each
 * file opens in the editor on its first hit ([navigate], the switch-to-buffer
 * replace-top rule of S-041 FR-B3); the editor route reports the live VM via
 * [onEditorReady] and the session drives the T-256 BUFFER replace session
 * (`startQueryReplace`/`confirmReplace`/…) over the whole (dirty) buffer text.
 *
 * Every confirmed replacement is written through the EXISTING save pipeline
 * (`EditorViewModel.save`, CAS revision/hash — untouched): a conflict skips
 * the match with a note (the single undo step is reverted), the rest of the
 * file is skipped and the traversal continues (FR-R2.3, decision: the external
 * edit invalidated the whole file scan). «Стоп» saves the applied (FR-R2.4).
 * «Все в файле» auto-confirms the remaining matches of the CURRENT file with
 * the same per-match save, then advances.
 *
 * All public calls happen on the main thread (UI dispatch); the orchestration
 * coroutines run on [scope] (Main.immediate in production) so the VM calls
 * stay on the main thread like every other editor action.
 */
class ProjectReplaceSession(
    private val scope: CoroutineScope,
    private val search: ContentSearchRepository,
) {

    private val _state = MutableStateFlow(ProjectReplaceState())
    val state: StateFlow<ProjectReplaceState> = _state.asStateFlow()

    /**
     * Typed navigation wired by AppRoot: open [path] in the EDITOR centered on
     * [line] (replace the top buffer screen / push from any other — the
     * BufferNavigation.switchTo rule). `null` (tests) records nothing.
     */
    var navigate: ((path: String, line: Int) -> Unit)? = null

    private var fileJob: Job? = null
    private var currentVm: EditorViewModel? = null
    private var fileStarted: Boolean = false

    /**
     * A file coroutine (begin/confirm/all/stop) is in flight. The readiness
     * re-entry ([onEditorReady]) must NOT restart the file while a confirm is
     * suspended on its save: the buffer session is already exhausted at that
     * point (replaceState == null) and a restart would cancel the save wait
     * and lose the count (T-257 round 1, flow 104).
     */
    private var working: Boolean = false

    /** M-x entry: opens the input dialog (only from IDLE/DONE). */
    fun openInput(regexMode: Boolean) {
        val phase = _state.value.phase
        if (phase != ProjectReplacePhase.IDLE && phase != ProjectReplacePhase.DONE) return
        fileJob?.cancel()
        currentVm = null
        _state.value = ProjectReplaceState(
            phase = ProjectReplacePhase.INPUT,
            regexMode = regexMode,
        )
        AppLog.event(
            "ui.project_replace.open",
            attributes = mapOf("regex" to regexMode.toString()),
        )
    }

    /** «Отмена» of the input dialog (also clears a pending scan result). */
    fun dismissInput() {
        val phase = _state.value.phase
        if (phase != ProjectReplacePhase.INPUT && phase != ProjectReplacePhase.SCANNING) return
        fileJob?.cancel()
        _state.value = ProjectReplaceState()
    }

    /**
     * «Начать» of the input dialog: validates the pattern/replacement BEFORE
     * any scan/text change (empty pattern / bad regex — the pure
     * [ReplaceEngine] probe), runs the dry-run scan and publishes the PREVIEW
     * plan. Errors are values shown in the dialog (edge cases S-044 §7); no
     * hits keeps the dialog open with the «не найдено» message.
     */
    fun run(pattern: String, replacement: String) {
        val current = _state.value
        if (current.phase != ProjectReplacePhase.INPUT) return
        if (pattern.isEmpty()) {
            _state.value = current.copy(
                inputError = ReplaceStartResult.Invalid(
                    ReplaceEngine.InvalidReason.EMPTY_PATTERN,
                    "empty pattern",
                ),
                noMatches = false,
                scanError = null,
            )
            return
        }
        // Compile probe over the empty text: BAD_REGEX surfaces here; the
        // replacement expansion is probed on the first hit line below (a
        // replacement error only matters when matches exist — the T-256 rule).
        val probe = ReplaceEngine.scan("", pattern, replacement, current.regexMode)
        if (probe is ReplaceEngine.Scan.Invalid) {
            _state.value = current.copy(
                inputError = ReplaceStartResult.Invalid(probe.reason, probe.message),
                noMatches = false,
                scanError = null,
            )
            return
        }
        _state.value = current.copy(
            phase = ProjectReplacePhase.SCANNING,
            pattern = pattern,
            replacement = replacement,
            inputError = null,
            noMatches = false,
            scanError = null,
        )
        fileJob?.cancel()
        fileJob = scope.launch {
            val outcome = search.scan(ProjectReplaceScan.query(pattern, current.regexMode))
            when (outcome) {
                ContentSearchOutcome.NoFolder ->
                    _state.update {
                        it.copy(
                            phase = ProjectReplacePhase.INPUT,
                            scanError = NO_FOLDER,
                        )
                    }
                ContentSearchOutcome.NoCurrentFile,
                is ContentSearchOutcome.Failure,
                ->
                    _state.update {
                        it.copy(
                            phase = ProjectReplacePhase.INPUT,
                            scanError = (outcome as? ContentSearchOutcome.Failure)?.message
                                ?: SCAN_FAILED,
                        )
                    }
                is ContentSearchOutcome.Success -> {
                    val result = outcome.result
                    val regexError = result.invalidRegexMessage
                    if (regexError != null) {
                        _state.update {
                            it.copy(
                                phase = ProjectReplacePhase.INPUT,
                                inputError = ReplaceStartResult.Invalid(
                                    ReplaceEngine.InvalidReason.BAD_REGEX,
                                    regexError,
                                ),
                            )
                        }
                        return@launch
                    }
                    val plan = ProjectReplaceScan.buildPlan(result)
                    if (plan.hits.isEmpty()) {
                        _state.update {
                            it.copy(phase = ProjectReplacePhase.INPUT, noMatches = true)
                        }
                        return@launch
                    }
                    // Replacement expansion pre-check on the first hit line:
                    // a bad replacement ($1 without a group, dangling \) is
                    // reported BEFORE the traversal (S-044 §7 pattern).
                    val check = ReplaceEngine.scan(
                        plan.hits.first().text,
                        pattern,
                        replacement,
                        current.regexMode,
                    )
                    if (check is ReplaceEngine.Scan.Invalid) {
                        _state.update {
                            it.copy(
                                phase = ProjectReplacePhase.INPUT,
                                inputError = ReplaceStartResult.Invalid(check.reason, check.message),
                            )
                        }
                        return@launch
                    }
                    _state.update {
                        it.copy(phase = ProjectReplacePhase.PREVIEW, plan = plan)
                    }
                    AppLog.event(
                        "ui.project_replace.preview",
                        attributes = mapOf(
                            "files" to plan.files.size.toString(),
                            "matches" to plan.totalHits.toString(),
                            "truncated" to plan.truncated.toString(),
                        ),
                    )
                }
            }
        }
    }

    /** «Отмена» of the dry-run preview. */
    fun cancelPreview() {
        if (_state.value.phase != ProjectReplacePhase.PREVIEW) return
        _state.value = ProjectReplaceState()
    }

    /** «Начать обход» of the preview: walk the plan file-by-file (FR-R2.2). */
    fun startTraversal() {
        val current = _state.value
        val plan = current.plan ?: return
        if (current.phase != ProjectReplacePhase.PREVIEW || plan.files.isEmpty()) return
        fileJob?.cancel()
        fileStarted = false
        currentVm = null
        _state.value = current.copy(
            phase = ProjectReplacePhase.TRAVERSING,
            fileIndex = 0,
            currentPath = plan.files.first().path,
            currentLine = plan.files.first().firstLine,
            replacedInFile = 0,
            replacedTotal = 0,
            skippedFiles = emptyList(),
            busy = true,
        )
        AppLog.event(
            "ui.project_replace.start",
            attributes = mapOf("files" to plan.files.size.toString()),
        )
        navigate?.invoke(plan.files.first().path, plan.files.first().firstLine)
    }

    /**
     * The editor route reports the live VM of [path] (composition entry and
     * every buffer-state change while the traversal targets the file).
     * Starts the buffer replace session when the traversal waits for this
     * file; a re-entry with the session already running is a no-op. A reload
     * that wiped the buffer session (clean buffer, mirror revision moved —
     * S-041 FR-B5) re-starts the file while this VM is still the active one.
     */
    fun onEditorReady(path: String, viewModel: EditorViewModel) {
        val current = _state.value
        if (current.phase != ProjectReplacePhase.TRAVERSING) return
        if (path != current.currentPath) return
        if (viewModel.state.value !is EditorState.Loaded) return
        if (fileStarted) {
            if (currentVm !== viewModel || viewModel.replaceState.value != null || working) return
        }
        fileStarted = true
        currentVm = viewModel
        fileJob?.cancel()
        working = true
        fileJob = scope.launch { beginFile(viewModel) }
    }

    /** «Заменить» (y): replace the current match, save (CAS), advance. */
    fun confirm() {
        val vm = currentVm ?: return
        if (_state.value.phase != ProjectReplacePhase.TRAVERSING || _state.value.busy) return
        _state.update { it.copy(busy = true) }
        working = true
        fileJob = scope.launch {
            val continueFile = confirmOne(vm)
            if (continueFile && _state.value.phase == ProjectReplacePhase.TRAVERSING) {
                if (vm.replaceState.value == null) advanceFile() else publishMatch(vm)
            }
            working = false
        }
    }

    /** «Пропустить» (n): advance past the match without an edit/write. */
    fun skip() {
        val vm = currentVm ?: return
        if (_state.value.phase != ProjectReplacePhase.TRAVERSING || _state.value.busy) return
        vm.skipReplace()
        AppLog.event("ui.project_replace.skip")
        if (vm.replaceState.value == null) advanceFile() else publishMatch(vm)
    }

    /**
     * «Все в файле» (!): auto-confirm every remaining match of the CURRENT
     * file (per-match save, the same conflict rule), then advance to the next
     * planned file — NOT the end of the whole traversal (FR-R2.2).
     */
    fun allInFile() {
        val vm = currentVm ?: return
        if (_state.value.phase != ProjectReplacePhase.TRAVERSING || _state.value.busy) return
        _state.update { it.copy(busy = true) }
        working = true
        fileJob = scope.launch {
            AppLog.event("ui.project_replace.all_file")
            while (_state.value.phase == ProjectReplacePhase.TRAVERSING &&
                vm.replaceState.value != null
            ) {
                if (!confirmOne(vm)) break
            }
            // confirmOne advances the plan itself when the file is exhausted;
            // only a session that ended OUTSIDE confirmOne still needs it.
            if (_state.value.phase == ProjectReplacePhase.TRAVERSING && currentVm === vm) {
                advanceFile()
            }
            working = false
        }
    }

    /**
     * «Стоп» (q): end the traversal; the applied replacements stay and are
     * saved (FR-R2.4) — the per-match saves already wrote them, this final
     * save covers a residual dirty buffer (user edits / no-op edge).
     */
    fun stop() {
        if (_state.value.phase != ProjectReplacePhase.TRAVERSING) return
        _state.update { it.copy(busy = true) }
        working = true
        // Do NOT cancel an in-flight confirm: let its save/count land first
        // («стоп» сохраняет применённое, FR-R2.4), then end the traversal.
        val pending = fileJob
        fileJob = scope.launch {
            pending?.join()
            val vm = currentVm
            vm?.stopReplace()
            if (vm != null && vm.isDirty) {
                val outcome = saveAndAwait(vm)
                if (outcome is EditorSaveState.Conflict || outcome is EditorSaveState.Error) {
                    noteSkipped(_state.value.currentPath ?: "", stopNote(outcome))
                }
            }
            AppLog.event(
                "ui.project_replace.stop",
                attributes = mapOf("replaced" to _state.value.replacedTotal.toString()),
            )
            finish()
            working = false
        }
    }

    /** «ОК» of the done dialog. */
    fun dismissDone() {
        if (_state.value.phase != ProjectReplacePhase.DONE) return
        _state.value = ProjectReplaceState()
    }

    // --- internals ---------------------------------------------------------

    /**
     * Opens the buffer replace session of one planned file: waits for the
     * load, widens the buffer (decision: the project traversal covers the
     * WHOLE file, not a residual narrowing — FR-R2 visits every match) and
     * starts the T-256 traversal from offset 0. No matches (the file changed
     * since the dry-run) → the file is skipped silently, the walk continues.
     */
    private suspend fun beginFile(vm: EditorViewModel) {
        val path = _state.value.currentPath ?: ""
        val loaded = withTimeoutOrNull(LOAD_TIMEOUT_MS) {
            vm.state.first { it is EditorState.Loaded || it is EditorState.Error }
        }
        if (loaded !is EditorState.Loaded) {
            noteSkipped(path, LOAD_NOTE)
            advanceFile()
            return
        }
        vm.showWholeFile()
        val current = _state.value
        when (
            val start = vm.startQueryReplace(
                current.pattern,
                current.replacement,
                current.regexMode,
                absoluteCursorOffset = 0,
            )
        ) {
            ReplaceStartResult.Started -> {
                publishMatch(vm)
                _state.update { it.copy(busy = false) }
                working = false
            }
            ReplaceStartResult.NoMatches -> advanceFile()
            is ReplaceStartResult.Invalid -> {
                noteSkipped(path, start.message)
                advanceFile()
            }
        }
    }

    /**
     * One confirmed match: buffer edit (T-256, one undo step) → save through
     * the EXISTING pipeline when the buffer changed → outcome handling.
     * Returns `true` when the traversal of this file may continue; `false`
     * when the file was skipped/finished (conflict/error/exhaustion handled).
     */
    private suspend fun confirmOne(vm: EditorViewModel): Boolean {
        val before = (vm.state.value as? EditorState.Loaded)?.buffer
        vm.confirmReplace()
        val after = (vm.state.value as? EditorState.Loaded)?.buffer
        val changed = before !== after
        if (changed) {
            when (val outcome = saveAndAwait(vm)) {
                is EditorSaveState.Saved, EditorSaveState.Idle -> {
                    _state.update {
                        it.copy(
                            replacedInFile = it.replacedInFile + 1,
                            replacedTotal = it.replacedTotal + 1,
                        )
                    }
                    AppLog.event(
                        "ui.project_replace.confirm",
                        attributes = mapOf(
                            "path" to (_state.value.currentPath ?: ""),
                            "replaced" to _state.value.replacedTotal.toString(),
                        ),
                    )
                }
                is EditorSaveState.Conflict -> {
                    // CAS conflict of an external edit: revert the ONE undo
                    // step (the match is skipped with a note, FR-R2.3), the
                    // rest of the file is skipped — the external edit
                    // invalidated its scan — and the walk continues.
                    vm.undo()
                    vm.stopReplace()
                    noteSkipped(_state.value.currentPath ?: "", CONFLICT_NOTE)
                    advanceFile()
                    return false
                }
                is EditorSaveState.Error -> {
                    vm.stopReplace()
                    noteSkipped(_state.value.currentPath ?: "", ERROR_NOTE)
                    advanceFile()
                    return false
                }
                else -> {
                    // TheirsLoaded/CopySaved/Saving/null (timeout): the write
                    // did not land as a plain save — skip the file honestly.
                    vm.stopReplace()
                    noteSkipped(_state.value.currentPath ?: "", ERROR_NOTE)
                    advanceFile()
                    return false
                }
            }
        }
        if (vm.replaceState.value == null) {
            advanceFile()
            return false
        }
        publishMatch(vm)
        _state.update { it.copy(busy = false) }
        return true
    }

    /**
     * Saves the dirty buffer through the VM's EXISTING save pipeline and
     * waits for the outcome (the AppRoot kill-save pattern). A clean buffer
     * is not written (nothing to save). `null` — the write timed out.
     */
    private suspend fun saveAndAwait(vm: EditorViewModel): EditorSaveState? {
        if (!vm.isDirty) return EditorSaveState.Idle
        vm.save()
        if (vm.saveState.value !is EditorSaveState.Saving) return vm.saveState.value
        return withTimeoutOrNull(SAVE_TIMEOUT_MS) {
            vm.saveState.first { it !is EditorSaveState.Saving }
        }
    }

    /** Next planned file, or the DONE summary when the plan is exhausted. */
    private fun advanceFile() {
        val current = _state.value
        val plan = current.plan ?: run { finish(); return }
        val next = current.fileIndex + 1
        currentVm = null
        fileStarted = false
        working = false
        if (next >= plan.files.size) {
            finish()
            return
        }
        val file = plan.files[next]
        _state.value = current.copy(
            fileIndex = next,
            currentPath = file.path,
            currentLine = file.firstLine,
            replacedInFile = 0,
            busy = true,
        )
        navigate?.invoke(file.path, file.firstLine)
    }

    private fun finish() {
        currentVm = null
        fileStarted = false
        working = false
        _state.update {
            it.copy(phase = ProjectReplacePhase.DONE, currentPath = null, busy = false)
        }
        AppLog.event(
            "ui.project_replace.done",
            attributes = mapOf(
                "replaced" to _state.value.replacedTotal.toString(),
                "skipped" to _state.value.skippedFiles.size.toString(),
            ),
        )
    }

    private fun publishMatch(vm: EditorViewModel) {
        val match = vm.replaceState.value ?: return
        _state.update {
            it.copy(currentLine = match.match.line, replacedInFile = match.replacedCount)
        }
    }

    private fun noteSkipped(path: String, note: String) {
        _state.update { it.copy(skippedFiles = it.skippedFiles + ProjectReplaceSkip(path, note)) }
    }

    private fun stopNote(outcome: EditorSaveState): String =
        if (outcome is EditorSaveState.Conflict) CONFLICT_NOTE else ERROR_NOTE

    private companion object {
        const val LOAD_TIMEOUT_MS = 30_000L
        const val SAVE_TIMEOUT_MS = 30_000L
        const val NO_FOLDER = "no-folder"
        const val SCAN_FAILED = "scan-failed"
        const val CONFLICT_NOTE = "conflict"
        const val ERROR_NOTE = "error"
        const val LOAD_NOTE = "load-failed"
    }
}
