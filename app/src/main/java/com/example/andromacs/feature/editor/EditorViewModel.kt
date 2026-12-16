package com.example.andromacs.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.ClockEngine
import com.example.andromacs.core.editor.ClockResult
import com.example.andromacs.core.editor.ClockTarget
import com.example.andromacs.core.editor.EditHistory
import com.example.andromacs.core.editor.EditWindowController
import com.example.andromacs.core.editor.EditWindowPolicy
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.FakeCursor
import com.example.andromacs.core.editor.HeadingAtCursor
import com.example.andromacs.core.editor.LargeFileEditPolicy
import com.example.andromacs.core.editor.MasterCursor
import com.example.andromacs.core.editor.MotionDocument
import com.example.andromacs.core.editor.MultiCursorState
import com.example.andromacs.core.editor.OccurApplyPlan
import com.example.andromacs.core.editor.OccurApplyTargetKind
import com.example.andromacs.core.editor.OccurEditApply
import com.example.andromacs.core.editor.MarkOutcome
import com.example.andromacs.core.editor.FanOutResult
import com.example.andromacs.core.editor.OrgTable
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.editor.PlanningEdit
import com.example.andromacs.core.editor.PlanningEditResult
import com.example.andromacs.core.editor.PropertiesEditResult
import com.example.andromacs.core.editor.PropertiesEditor
import com.example.andromacs.core.editor.PropertiesTarget
import com.example.andromacs.core.editor.ProjectionAffinity
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.editor.VisibleProjection
import com.example.andromacs.core.editor.ReplaceEngine
import com.example.andromacs.core.editor.TodoEditResult
import com.example.andromacs.core.editor.TodoKeywordEdit
import com.example.andromacs.core.editor.TodoTarget
import com.example.andromacs.core.editor.WindowEdit
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EmacsErrorCode
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.emacs.EngineResult
import com.example.andromacs.core.emacs.OutlineItem
import com.example.andromacs.core.emacs.OutlineQueryParams
import com.example.andromacs.core.emacs.OutlineQueryResult
import com.example.andromacs.core.io.link.LinkResolver
import com.example.andromacs.core.io.link.ResolvedLink
import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.parser.OrgStartup
import com.example.andromacs.core.parser.OrgTodoKeywords
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.StartupFolding
import com.example.andromacs.core.parser.StartupVisibility
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.editor.NarrowingSession
import com.example.andromacs.feature.links.IdLinkRepository
import com.example.andromacs.feature.links.IdResolution
import com.example.andromacs.ui.edit.KillRing
import java.io.ByteArrayInputStream
import com.example.andromacs.ui.edit.Region
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/**
 * Availability of undo/redo (T-031). Kept separate from [EditorState] so the
 * top bar can update without rebuilding the text field state.
 */
data class EditorHistoryState(
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
)

/**
 * Outcome of `org-id-get-create` in the editor (S-009 §18 FR-ID7, T-236):
 * [CREATED] — a fresh UUID was written as ONE buffer change; [EXISTS] — the
 * headline already has an `ID` key (matched ignoreCase), the buffer stays
 * untouched; [NO_HEADLINE] — no headline under the cursor (the screen shows
 * `editor_mx_no_headline`).
 */
enum class MxCreateIdResult { CREATED, EXISTS, NO_HEADLINE }

/**
 * Outcome of the editor clock commands (S-050 FR-2): [OK] — one buffer change;
 * [NO_HEADLINE] — no headline under the cursor; [ALREADY] — another open
 * `CLOCK:` exists; [NO_ACTIVE] — `clock-out` found nothing to close;
 * [MALFORMED] — broken `:LOGBOOK:` drawer. The screen shows the matching
 * banner; the buffer stays untouched on every non-OK result.
 */
enum class MxClockResult { OK, NO_HEADLINE, ALREADY, NO_ACTIVE, MALFORMED }

/**
 * Outcome of `org-set-property` in the editor (T-388, S-066 FR-5): [OK] —
 * the property is set with ONE buffer change (or already had that value);
 * every other value leaves the buffer untouched and is explained in the
 * dialog — the property key/value itself is never journalled.
 */
enum class MxSetPropertyResult { OK, NO_HEADLINE, INVALID_KEY, INVALID_VALUE, MALFORMED_BLOCK }

/**
 * Current match of the editor query-replace session (S-044 FR-R1, T-256):
 * absolute LF offsets in the WHOLE (dirty) buffer text — the
 * [EditorBuffer.editableText] coordinate space, like [EditorFindMatch].
 * [line] is the S-029 window-shift key (the jumpToLine pattern of T-254).
 */
data class ReplaceCurrentMatch(
    val absoluteStart: Int,
    val absoluteEnd: Int,
    val line: Int,
)

/**
 * Published state of the interactive query-replace traversal (S-044 FR-R1,
 * T-256). [match] is the current occurrence awaiting y/n/!/q; [wrapped] marks
 * the wrap-around phase (FR-R1.1, «с начала буфера»); [replacedCount] counts
 * real buffer changes (a no-op replacement — text identical — creates no
 * undo step and is not counted).
 */
data class ReplaceSessionState(
    val regexMode: Boolean,
    val pattern: String,
    val replacement: String,
    val match: ReplaceCurrentMatch,
    val wrapped: Boolean,
    val replacedCount: Int,
)

/**
 * Outcome of starting a query-replace session (T-256): errors are values
 * shown in the input dialog BEFORE any text changes (FR-R1.4, edge cases
 * S-044 §7); [NoMatches] closes the dialog with a message.
 */
sealed interface ReplaceStartResult {
    object Started : ReplaceStartResult
    object NoMatches : ReplaceStartResult
    data class Invalid(
        val reason: ReplaceEngine.InvalidReason,
        val message: String,
    ) : ReplaceStartResult
}

/**
 * One-shot «Заменено: N» report when a replace session ends (exhaustion,
 * «все» or «стоп»). [token] distinguishes repeated sessions with an equal
 * count so the UI banner re-shows (the EditorSelectionRequest pattern).
 */
data class ReplaceDoneEvent(val count: Int, val token: Int)

/**
 * Which lines the text field holds when the windowed editor is active
 * (S-029 FR-2, ADR-0020 §1, T-159).
 *
 * [window] is `null` for the whole-file path (documents at or below the
 * 150 KiB threshold, S-029 FR-6): the field then shows the whole (or narrowed)
 * document exactly as before. [startOffset] is the absolute LF offset of the
 * window's first character, so the UI can translate window-local offsets that
 * Compose gives it (tap/selection/date picker) into document offsets
 * without rescanning the document.
 */
data class EditorWindowState(
    val window: EditorWindow? = null,
    val startOffset: Int = 0,
) {
    val isWindowed: Boolean get() = window != null
}

/**
 * Absolute selection the text field must adopt after a state change that the
 * user did not cause directly (load with `initialStartLine`, undo/redo).
 *
 * [token] makes repeated restores of the same offsets distinct values, so the
 * UI's `LaunchedEffect` re-applies the selection even when start/end repeat.
 */
data class EditorSelectionRequest(
    val start: Int,
    val end: Int,
    val token: Int,
)

/**
 * Публичное состояние mark/региона редактора (S-059 FR-2/§7, T-314).
 *
 * [mark] — абсолютный LF-offset mark-а (`null` — региона нет); [start] и
 * [endExclusive] — нормализованный регион в координатах LF-текста;
 * [yankPopAvailable] — цикл `M-y` открыт (был `C-y`/`M-y` без других команд).
 * [token] монотонно растёт на реальных изменениях региона.
 */
data class MarkState(
    val mark: Int? = null,
    val start: Int = 0,
    val endExclusive: Int = 0,
    val yankPopAvailable: Boolean = false,
    val token: Int = 0,
) {
    val active: Boolean get() = mark != null

    /** Длина региона в символах (для modeline «Регион: N»). */
    val length: Int get() = (endExclusive - start).coerceAtLeast(0)
}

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
    private val initialStartLine: Int? = null,
    private val initialFocus: Boolean = false,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /**
     * Session buffer registry (S-041 FR-B6, T-238): when present, every buffer
     * transition publishes the dirty flag to it — including a save completing
     * after the screen left composition. `null` (direct calls/tests) keeps the
     * pre-M54 behaviour.
     */
    private val bufferRegistry: BufferRegistry? = null,
    /**
     * Session kill-ring (S-059 FR-5/FR-6, NFR-2, T-322): the shared
     * app-level instance from AppContainer — one ring per session, like
     * Emacs; agenda/version `M-w` push into the same ring, `C-y`/`M-y` read
     * it here. The default (direct calls/tests) keeps the pre-T-322
     * behaviour — a fresh ring per VM.
     */
    private val killRing: KillRing = KillRing(),
    /**
     * Cross-session folding store (T-388, S-066 FR-8): `null` (direct
     * calls/tests) — folding stays in memory, nothing is persisted.
     */
    private val foldingStore: EditorFoldingStore? = null,
    /**
     * `[[id:UUID]]` resolution through the Room index (S-009 §18 FR-ID3,
     * T-234; editor-only T-388): `null` (direct calls/tests) — an `id:` link
     * answers [OrgOpenTarget.IdNotFound], nothing is looked up.
     */
    private val idLinkRepository: IdLinkRepository? = null,
    /**
     * Current Emacs engine for `org-query` (T-388, S-016). Resolved per call so
     * an engine restart is observed by an already open editor; `null` in direct
     * tests leaves the native projection untouched and reports Unavailable.
     */
    private val engine: (() -> EmacsEngine)? = null,
    private val engineTimeoutMillis: Long = 3_000,
) : ViewModel() {

    private val _state = MutableStateFlow<EditorState>(EditorState.Loading)

    val state: StateFlow<EditorState> = _state.asStateFlow()

    init {
        // S-041 FR-B6 (T-238): publish dirty on every buffer transition —
        // including a save completing after the screen left composition.
        // AFTER the _state declaration: on Main.immediate the collector would
        // otherwise start synchronously and see a null field (T-238 round 1).
        val registry = bufferRegistry
        if (registry != null) {
            viewModelScope.launch {
                _state.collect { state ->
                    registry.setDirty(
                        relativePath,
                        (state as? EditorState.Loaded)?.buffer?.isDirty == true,
                    )
                }
            }
        }
    }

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
     * Window/cursor state shown for each undo/redo snapshot (T-103 fix, FR-8
     * undo/redo; extended with the edit window and selection for the windowed
     * editor, S-029 FR-3, T-159). Kept in lockstep with [EditHistory] stacks by
     * [trimWindowHistory]; the history limits (100/16 MiB) are untouched — the
     * extra fields are a few ints per snapshot.
     */
    private val undoWindows = ArrayDeque<WindowSnapshot?>()
    private val redoWindows = ArrayDeque<WindowSnapshot?>()

    private val _windowState = MutableStateFlow(EditorWindowState())

    /**
     * Lines currently held by the text field; `window == null` below the
     * windowed-editor threshold (S-029 FR-6, ADR-0020 §2).
     */
    val windowState: StateFlow<EditorWindowState> = _windowState.asStateFlow()

    private val _selectionRequest = MutableStateFlow<EditorSelectionRequest?>(null)

    /** Selection to adopt after load/undo/redo (windowed mode only). */
    val selectionRequest: StateFlow<EditorSelectionRequest?> = _selectionRequest.asStateFlow()

    private val _replaceState = MutableStateFlow<ReplaceSessionState?>(null)

    /**
     * Interactive query-replace session (S-044 FR-R1, T-256); `null` — no
     * traversal. The dirty buffer text is the source (FR-R1.5); narrowing
     * bounds the traversal (FR-R1.6, semantics: the corpus is the narrowed
     * slice, wrap stays inside it, edits write absolute ranges of the whole
     * buffer — the find-corpus pattern of T-254).
     */
    val replaceState: StateFlow<ReplaceSessionState?> = _replaceState.asStateFlow()

    private val _replaceDone = MutableStateFlow<ReplaceDoneEvent?>(null)

    /** One-shot «Заменено: N» report of the last finished session (T-256). */
    val replaceDone: StateFlow<ReplaceDoneEvent?> = _replaceDone.asStateFlow()

    private var replaceSession: ReplaceSession? = null
    private var replaceDoneToken: Int = 0

    private var windowDocument: BufferWindowDocument? = null
    private var windowController: EditWindowController? = null
    private var currentEditWindow: EditorWindow? = null

    /** Window range of the last `perf.editor.window` record (T-160). */
    private var loggedWindow: EditorWindow? = null

    /** Window changes since the file was loaded, reported as `shifts` (T-160). */
    private var windowShiftCount: Int = 0

    /**
     * Number of real window shifts since the file was loaded (T-162 test seam).
     * A typing session must produce only a few (chunked) shifts, not one per
     * keystroke — the gate T-161 round 1 regression measured 2196 events.
     */
    internal val windowShifts: Int get() = windowShiftCount

    private var selectionStart: Int = 0
    private var selectionEnd: Int = 0
    private var selectionToken: Int = 0

    /**
     * Temporary goal column of consecutive Emacs vertical moves (S-047 FR-1a,
     * T-267): kept between C-n/C-p/C-v/M-v, reset by any edit or user selection
     * report (typing, taps).
     */
    private var goalColumn: Int? = null

    /**
     * Motion document of the last [movePoint] call, cached by buffer identity
     * (S-047 FR-4a): the buffer is immutable, so every edit invalidates the
     * cache naturally and motion lookups stay O(log lines) per keystroke.
     */
    private var motionDocumentCache: Pair<EditorBuffer, MotionDocument>? = null

    /**
     * Mark активного региона в абсолютных LF-offset-ах (S-059 FR-2, T-314);
     * `null` — региона нет. Регион = `[mark, point]`, point — курсор поля.
     */
    private var mark: Int? = null

    /**
     * Начало последней вставки `C-y` для yank-pop (S-059 FR-6): после вставки
     * `older` заменяет ровно этот диапазон. Любая другая команда/правка/тап
     * сбрасывает цикл.
     */
    private var lastYank: Region? = null

    /**
     * Монотонный токен изменения региона (S-059 FR-2): экран перерисовывает
     * подсветку региона только на реальных изменениях, не на каждой уступке.
     */
    private val _markState = MutableStateFlow(MarkState())

    /** Текущий mark/регион и доступность yank-pop для панели/подсветки. */
    val markState: StateFlow<MarkState> = _markState.asStateFlow()

    private var markToken: Int = 0

    // --- multiple-cursors (S-064, T-364) ------------------------------------

    /** Fake-курсоры mc-режима; `null` — режим выключен (master — point/mark). */
    private var mc: MultiCursorState? = null

    /**
     * Авторитетный point master в mc-режиме (находка 3 спайка T-361):
     * fan-out исполняется от него, а не от selection.start поля (при активном
     * mark поле держит регион, selection.start — mark-сторона).
     */
    private var mcMasterPoint: Int = 0

    /** Общая длина последнего yank — якорь `M-y` на каждом курсоре (FR-7). */
    private var mcLastYankLength: Int? = null

    private val _mcState = MutableStateFlow(McUiState())

    /** Состояние mc для экрана: fake-курсоры, point master, подсказки. */
    val mcState: StateFlow<McUiState> = _mcState.asStateFlow()

    private var mcHintToken: Int = 0

    private var loadJob: Job? = null
    private var saveJob: Job? = null

    /**
     * Mirror revision the current buffer content corresponds to (S-041 FR-B5,
     * T-238): [loadOnEnter] reloads a clean buffer only when this revision
     * moved. Set by [load]; a successful save moves it to the saved revision
     * (the buffer content IS the mirror content now — ревью M86, находка 1:
     * a stale value made a just-saved clean buffer look «behind the file»).
     */
    private var loadedRevision: Long? = null

    /**
     * S-065 FR-5 (T-368): read-only view of [loadedRevision] for the occur-edit
     * target resolution — a CLEAN buffer loaded at another mirror revision than
     * the current one is behind the file and must not receive the package.
     * Follows the buffer's own successful save (the content was not changed
     * in flight): saved buffer == mirror at the saved revision.
     */
    val loadedMirrorRevision: Long? get() = loadedRevision

    /**
     * S-065 FR-5 (T-368): монотонный счётчик правок содержимого буфера —
     * stale-токен occur-edit для buffer-path. Снапшот occur запоминает значение
     * на скане ([com.example.andromacs.feature.buffer.OccurSnapshot.sourceEditCount]);
     * apply отказывает всему пакету, если счётчик ушёл. Растёт на ЛЮБУЮ смену
     * содержимого (набор, M-x, таблицы, mc, undo/redo, загрузка/внешняя
     * перезагрузка); сохранение (markSaved) содержимого не меняет — не считается.
     */
    val editCount: Long get() = editCountValue

    private var editCountValue: Long = 0L

    /**
     * Occur jump line waiting for the load to finish (S-041 FR-O4, T-239):
     * a jump requested while the buffer is (re)loading is applied right
     * after [initWindow] — the released-buffer reopen of FR-O6.
     */
    private var pendingJumpLine: Int? = null

    /** True only for jumpToLine while Loading; route navigation owns/clears its own pending jump. */
    private var pendingJumpFromExplicitRequest = false

    /** Opening intent is consumed per target; widen/reload never silently re-narrows. */
    private var initialFocusApplied = false
    private var initialFocusLine: Int? = null
    private var pendingInitialFocusLine: Int? = null

    /** Per-path value survives route disposal; ordinary remember would not. */
    private var lastRefreshKey = 0

    val isDirty: Boolean
        get() = (_state.value as? EditorState.Loaded)?.buffer?.isDirty == true

    /** Публикация буфера ПОСЛЕ правки содержимого (T-368): двигает [editCount]. */
    private fun publishEdited(buffer: EditorBuffer) {
        editCountValue++
        _state.value = EditorState.Loaded(buffer)
    }

    // --- org folding (T-388, S-066 FR-3/FR-8/FR-15) -------------------------

    /** Folding state of the open buffer; the parse below feeds it. */
    private val folding = EditorFoldingController()

    /** Sparse-tree state of the same projection (T-388, S-066 FR-4). */
    private val sparse = EditorSparseController()

    /**
     * Bumped whenever the folding state changed the visible projection: the
     * screen re-syncs the field from it (a visibility change, never a rebase).
     */
    private val _foldingVersion = MutableStateFlow(0L)

    /** See [_foldingVersion]. */
    val foldingVersion: StateFlow<Long> = _foldingVersion.asStateFlow()

    /** One-shot sparse-tree notice (AC-2): every application gets a new token. */
    private val _sparseNotice = MutableStateFlow<EditorSparseNotice?>(null)

    /** See [_sparseNotice]. */
    val sparseNotice: StateFlow<EditorSparseNotice?> = _sparseNotice.asStateFlow()

    /** Engine-backed `org-query`; its success drives the same [sparse] controller. */
    private val _orgQueryState = MutableStateFlow<EditorOrgQueryState>(EditorOrgQueryState.Idle)
    val orgQueryState: StateFlow<EditorOrgQueryState> = _orgQueryState.asStateFlow()

    private var orgQueryJob: Job? = null

    /** Parse of the buffer the anchors/folding describe; identity-cached. */
    private var orgParse: Pair<EditorBuffer, OrgDocument>? = null

    /** Debounced anchor refresh of the latest buffer (AC-4). */
    private var orgParseRefresh: Job? = null

    /** Pending debounced/background-flush folding write for this buffer. */
    private var foldingPersistJob: Job? = null
    private var pendingFoldingSnapshot: FoldingState? = null

    /** Monotonic token of the last sparse notice. */
    private var sparseNoticeToken = 0L

    private fun publishFolding() {
        _foldingVersion.value++
    }

    /**
     * After a visibility change the canonical point must sit where the next
     * live key is admitted (ADR-0027 §4/§5; T-388 AC-1/AC-2). An edit on a
     * caret inside hidden bytes, or on the joint a gap starts with, is
     * refused and reveals instead — right for an accidental caret, wrong
     * for the one a fold or the sparse tree left behind. Such a point moves
     * to the end of the visible line before its gap (the `org-cycle` rule);
     * a region keeps its shape, each endpoint on its own side. A point
     * outside a narrowed projection goes to its nearest edge.
     */
    private fun keepPointVisible() {
        val loaded = _state.value as? EditorState.Loaded ?: return
        val text = loaded.buffer.editableTextView()
        val ranges = projectionVisibleRanges()
        if (ranges.isEmpty()) return
        val first = ranges.first().start

        fun safe(point: Int): Int {
            val candidate = point.coerceIn(0, text.length)
            if (candidate < first) return first
            // candidate >= last is handled below too: if the final visible run
            // ends in LF, `last` is already the first byte of the HIDDEN next
            // line. Back off to before that LF exactly as for an interior gap.
            if (ranges.any { candidate >= it.start && candidate < it.endExclusive }) return candidate
            // On the start joint of a gap, or strictly inside one.
            val before = ranges.indexOfLast { it.endExclusive <= candidate }
            val gapStart = ranges[before].endExclusive
            val lineEnd = gapStart - 1
            return if (lineEnd >= ranges[before].start && text[lineEnd] == '\n') {
                lineEnd
            } else {
                minOf(candidate, gapStart)
            }
        }

        val start = safe(selectionStart)
        val end = safe(selectionEnd)
        if (start != selectionStart || end != selectionEnd) publishSelection(start, end)
    }

    /**
     * Parses [buffer] off the main thread (FR-11) or returns the cached
     * parse of the very same immutable buffer. Folding needs only the
     * headline tree, so the default TODO keywords are enough. A parser
     * failure is `null`: the Org command refuses, the editor stays usable
     * (FR-15: a parser error rejects only the Org operation). The parse runs
     * on the injected [ioDispatcher] — the same background pool the editor
     * load already uses (`PERF_OUTLINE_PARSE`) — so tests stay deterministic.
     * A late result is not cached as current; every caller checks [isCurrent]
     * after this suspend before changing projection or navigation state.
     */
    private suspend fun parsedOrgDocument(buffer: EditorBuffer): OrgDocument? {
        orgParse?.let { (cached, document) -> if (cached === buffer) return document }
        val document = withContext(ioDispatcher) {
            runCatching {
                AppLog.measureSuspend(PERF_EDITOR_ORG_PARSE) {
                    OrgDocumentReader.read(
                        ByteArrayInputStream(
                            buffer.editableTextView().toString().toByteArray(Charsets.UTF_8),
                        ),
                        relativePath,
                    )
                }
            }.getOrNull()
        } ?: return null
        if (isCurrent(buffer)) orgParse = buffer to document
        return document
    }

    /**
     * Debounced anchor refresh (AC-4): ordinary typing never waits for the
     * parser, and with no active folds the refresh is not even scheduled —
     * the first fold command parses on demand instead.
     */
    private fun scheduleOrgAnchorRefresh(buffer: EditorBuffer) {
        if (folding.collapsed.isEmpty() && !sparse.isActive) return
        orgParseRefresh?.cancel()
        orgParseRefresh = viewModelScope.launch {
            delay(ORG_ANCHOR_REFRESH_MS)
            val document = parsedOrgDocument(buffer) ?: return@launch
            if (!isCurrent(buffer)) return@launch
            folding.onParsed(document)
            sparse.onParsed(document)
            publishFolding()
        }
    }

    /**
     * Initial folding of a clean load: `#+STARTUP`, then the persisted state.
     * A default/expanded answer needs no OrgDocument at all — avoiding that
     * parse is what keeps opening a large file inside the retained-memory
     * budget. A non-empty fold still parses on demand and is version-guarded.
     */
    private fun applyInitialFolding(buffer: EditorBuffer) {
        viewModelScope.launch {
            // No whole-document copy and no Sequence-per-line allocation: the
            // packed lines are scanned directly and only directives are parsed.
            var startupVisibility: StartupVisibility? = null
            for (line in buffer.lines) {
                if (line.trimStart().startsWith("#")) {
                    OrgStartup.fromLine(line)?.let { startupVisibility = it }
                }
            }
            val persisted = foldingStore
                ?.let { store -> runCatching { store.load(relativePath) }.getOrNull() }
            if (!isCurrent(buffer)) return@launch
            val needsParse = if (persisted != null) {
                persisted.collapsed.isNotEmpty()
            } else {
                startupVisibility is StartupVisibility.Overview ||
                    startupVisibility is StartupVisibility.ShowLevels
            }
            if (!needsParse) return@launch

            val document = parsedOrgDocument(buffer) ?: return@launch
            if (!isCurrent(buffer)) return@launch
            val startup = StartupFolding.initial(document, startupVisibility)
            folding.applyLoaded(document, startup, persisted)
            publishFolding()
        }
    }

    /** Coalesces a burst of visibility changes; the latest snapshot wins. */
    private fun persistFolding() {
        if (foldingStore == null) return
        pendingFoldingSnapshot = folding.state.copy(titles = folding.titles)
        foldingPersistJob?.cancel()
        foldingPersistJob = viewModelScope.launch {
            delay(FOLDING_PERSIST_DEBOUNCE_MS)
            writePendingFolding()
        }
    }

    /** S-046 FR-3: leaving for the background does not wait for the debounce. */
    fun flushFolding() {
        if (pendingFoldingSnapshot == null) return
        foldingPersistJob?.cancel()
        foldingPersistJob = viewModelScope.launch { writePendingFolding() }
    }

    private suspend fun writePendingFolding() {
        val store = foldingStore ?: return
        val snapshot = pendingFoldingSnapshot ?: return
        try {
            store.save(relativePath, snapshot)
        } catch (cancellation: CancellationException) {
            // A replacement/flush owns the same pending slot now; the cancelled
            // writer must not clear it before that replacement gets to save.
            throw cancellation
        } catch (_: Exception) {
            // View-state persistence is best effort (S-046), never an editor error.
        }
        if (pendingFoldingSnapshot == snapshot) pendingFoldingSnapshot = null
    }

    /**
     * `true` when the point sits on a headline line (Tab routing, AC-1).
     * Answered from the text of the line itself, never from the parse: the
     * first parse of a file lands asynchronously (FR-11), and a Tab pressed
     * before it must not turn into ordinary input on a headline.
     */
    fun isHeadlineLine(point: Int): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val line = lineOfAbsoluteOffset(loaded.buffer, point)
        return loaded.buffer.lines.getOrNull(line)?.let { MX_HEADLINE.containsMatchIn(it) } == true
    }

    /**
     * Caret offsets (absolute, LF) of the END of every collapsed headline
     * line — where the screen draws the fold decoration (T-388, S-066 FR-3:
     * «…» outside the field, never a field character). The newline of a
     * collapsed headline is always visible: the hidden range starts on the
     * NEXT line.
     */
    fun foldedHeadlineLineEnds(): List<Int> {
        val loaded = _state.value as? EditorState.Loaded ?: return emptyList()
        val buffer = loaded.buffer
        if (folding.collapsed.isEmpty()) return emptyList()
        val motion = motionDocument(buffer)
        return folding.anchors
            .asSequence()
            .filter { it.key in folding.collapsed }
            .map { anchor ->
                val nextLine = (anchor.key.startLine + 1).coerceAtMost(buffer.lineCount)
                motion.lineStartOffset(nextLine) - 1
            }
            .filter { it >= 0 }
            .toList()
    }

    /**
     * `org-cycle` at [point] (S-066 FR-3): one visibility change, no buffer
     * edit. The command waits for the parse of the current version (FR-15),
     * toggles the subtree and moves the point onto the visible headline when
     * the fold hid it.
     */
    fun orgCycle(point: Int) {
        val loaded = _state.value as? EditorState.Loaded ?: return
        viewModelScope.launch {
            val buffer = loaded.buffer
            val document = parsedOrgDocument(buffer) ?: return@launch
            if (!isCurrent(buffer)) return@launch
            folding.onParsed(document)
            sparse.onParsed(document)
            val motion = motionDocument(buffer)
            val safePoint = point.coerceIn(0, motion.documentLength())
            val line = motion.lineOfOffset(safePoint)
            val lineStartOffset: (Int) -> Int = { l -> motion.lineStartOffset(l) }
            val anchor = folding.anchors.firstOrNull { it.key.startLine == line }
            val collapsedBefore = folding.collapsed
            val outcome = if (anchor != null && sparse.hasHiddenSubtreeLines(line, anchor.subtreeEndLine)) {
                // Emacs sparse parity: a body hidden by sparse EXPANDS on the
                // first Tab even when the ordinary folding state is expanded.
                // Reveal this subtree only; the query and other branches stay.
                sparse.revealLines(line, anchor.subtreeEndLine - 1)
                if (anchor.key in folding.collapsed) {
                    folding.cycle(line, safePoint, lineStartOffset)
                } else {
                    OrgCycleOutcome.Toggled(anchor.key, collapsed = false, point = safePoint)
                }
            } else {
                val cycled = folding.cycle(line, safePoint, lineStartOffset)
                if (cycled is OrgCycleOutcome.Toggled && cycled.collapsed && anchor != null) {
                    // Repeat fold removes only this subtree's local sparse
                    // reveals; its headline and unrelated reveals stay visible.
                    sparse.hideSubtreeLines(line, anchor.subtreeEndLine)
                }
                cycled
            }
            when (outcome) {
                is OrgCycleOutcome.Toggled -> {
                    if (outcome.point != safePoint) {
                        publishSelection(outcome.point, outcome.point)
                    }
                    keepPointVisible()
                    publishFolding()
                    if (folding.collapsed != collapsedBefore) persistFolding()
                    AppLog.event(
                        name = ORG_CYCLE_EVENT,
                        attributes = mapOf("collapsed" to outcome.collapsed.toString()),
                    )
                }

                OrgCycleOutcome.NoHeadline,
                OrgCycleOutcome.LeafHeadline,
                -> Unit
            }
        }
    }

    /** `Shift+Tab` / global cycle: hide everything, unless something is hidden. */
    fun orgGlobalCycle() {
        viewModelScope.launch {
            val loaded = _state.value as? EditorState.Loaded ?: return@launch
            val document = parsedOrgDocument(loaded.buffer) ?: return@launch
            if (!isCurrent(loaded.buffer)) return@launch
            folding.onParsed(document)
            sparse.onParsed(document)
            val changed = if (folding.collapsed.isEmpty()) folding.hideAll() else folding.showAll()
            if (changed) {
                keepPointVisible()
                publishFolding()
                persistFolding()
            }
        }
    }

    /** M-x `org-show-suball`: clears every fold; no parse is needed. */
    fun orgShowSubAll() {
        if (folding.showAll()) {
            publishFolding()
            persistFolding()
        }
    }

    /** M-x `outline-hide-suball`: collapses every foldable headline of the current parse. */
    fun orgHideSubAll() {
        viewModelScope.launch {
            val loaded = _state.value as? EditorState.Loaded ?: return@launch
            val document = parsedOrgDocument(loaded.buffer) ?: return@launch
            if (!isCurrent(loaded.buffer)) return@launch
            folding.onParsed(document)
            sparse.onParsed(document)
            if (folding.hideAll()) {
                keepPointVisible()
                publishFolding()
                persistFolding()
            }
        }
    }

    /**
     * `org-match-sparse-tree` with [rawQuery] (S-066 FR-4): one visibility
     * change of the same projection. The query is the former Outline filter
     * semantics (case-insensitive substring of a headline title); matches and
     * their ancestors stay visible, everything else is hidden by `SourceRange`.
     * No byte, dirty state or undo record changes.
     */
    fun orgMatchSparseTree(rawQuery: String) {
        clearOrgQuery()
        viewModelScope.launch {
            val loaded = _state.value as? EditorState.Loaded ?: return@launch
            val document = parsedOrgDocument(loaded.buffer) ?: return@launch
            if (!isCurrent(loaded.buffer)) return@launch
            folding.onParsed(document)
            val outcome = sparse.apply(document, rawQuery)
            if (outcome.changed) {
                keepPointVisible()
                publishFolding()
            }
            sparseNoticeToken++
            _sparseNotice.value = EditorSparseNotice(
                noMatches = outcome.query != null && outcome.matchCount == 0,
                token = sparseNoticeToken,
            )
            AppLog.event(
                name = ORG_SPARSE_EVENT,
                attributes = mapOf(
                    "active" to (outcome.query != null).toString(),
                    "matches" to outcome.matchCount.toString(),
                ),
            )
        }
    }

    /**
     * Runs an Org MATCH query through `outline/query` (T-388, S-016 FR-8/FR-9)
     * and applies the returned headlines to the SAME sparse projection. Emacs
     * reads the mirror, so a dirty buffer is refused instead of mixing two
     * revisions; a response is applied only to the exact buffer that started
     * the request. Neither path edits text, dirty state or undo history.
     */
    fun orgQuery(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            orgMatchSparseTree("")
            return
        }
        orgQueryJob?.cancel()
        val loaded = _state.value as? EditorState.Loaded ?: return
        if (loaded.buffer.isDirty) {
            _orgQueryState.value = EditorOrgQueryState.Dirty
            return
        }
        val current = engine?.invoke()
        if (current == null) {
            _orgQueryState.value = EditorOrgQueryState.Unavailable
            return
        }

        val requestedBuffer = loaded.buffer
        _orgQueryState.value = EditorOrgQueryState.Loading(query)
        orgQueryJob = viewModelScope.launch {
            var unavailable = false
            val result: EngineResult<OutlineQueryResult>? = try {
                withContext(ioDispatcher) {
                    AppLog.measureSuspend(PERF_OUTLINE_QUERY) {
                        withTimeoutOrNull(engineTimeoutMillis) {
                            if (current.awaitAvailability() != EngineAvailability.AVAILABLE) {
                                unavailable = true
                                null
                            } else {
                                current.outlineQuery(
                                    OutlineQueryParams(path = relativePath, query = query),
                                    engineTimeoutMillis.milliseconds,
                                )
                            }
                        }
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                AppLog.event(
                    name = ERROR_ORG_QUERY_EVENT,
                    kind = EventKind.ERROR,
                    attributes = mapOf("cause" to "exception"),
                )
                _orgQueryState.value = EditorOrgQueryState.Failed(error.message)
                return@launch
            }

            when {
                unavailable -> {
                    AppLog.event(ERROR_ORG_QUERY_EVENT, EventKind.ERROR)
                    _orgQueryState.value = EditorOrgQueryState.Unavailable
                }

                result == null -> {
                    AppLog.event(
                        name = ERROR_ORG_QUERY_EVENT,
                        kind = EventKind.ERROR,
                        attributes = mapOf("code" to EmacsErrorCode.TIMEOUT.code.toString()),
                    )
                    _orgQueryState.value = EditorOrgQueryState.Failed("Engine timeout")
                }

                result is EngineResult.Failure -> {
                    AppLog.event(
                        name = ERROR_ORG_QUERY_EVENT,
                        kind = EventKind.ERROR,
                        attributes = mapOf("code" to result.error.code.toString()),
                    )
                    _orgQueryState.value = if (result.error.code == EmacsErrorCode.METHOD_NOT_FOUND.code) {
                        EditorOrgQueryState.Unavailable
                    } else {
                        EditorOrgQueryState.Failed(result.error.message)
                    }
                }

                result is EngineResult.Success -> applyOrgQueryResult(
                    requestedBuffer = requestedBuffer,
                    query = query,
                    result = result.value,
                )
            }
        }
    }

    /** Applies a successful engine answer on the main thread after a version check. */
    private suspend fun applyOrgQueryResult(
        requestedBuffer: EditorBuffer,
        query: String,
        result: OutlineQueryResult,
    ) {
        val loaded = _state.value as? EditorState.Loaded
        if (loaded == null || loaded.buffer !== requestedBuffer || loaded.buffer.isDirty) {
            _orgQueryState.value = EditorOrgQueryState.Stale
            return
        }
        val document = parsedOrgDocument(requestedBuffer)
        if (document == null) {
            _orgQueryState.value = EditorOrgQueryState.Failed(null)
            return
        }
        // Parsing suspends too: an edit may have landed while it ran off-main.
        val currentAfterParse = _state.value as? EditorState.Loaded
        if (currentAfterParse == null || currentAfterParse.buffer !== requestedBuffer || currentAfterParse.buffer.isDirty) {
            _orgQueryState.value = EditorOrgQueryState.Stale
            return
        }
        val matchedLines = matchedHeadlineLines(document, result.items)
        if (matchedLines == null) {
            // A moved mirror or an incompatible answer must not hide unrelated
            // lines of the live buffer. The previous projection stays intact.
            _orgQueryState.value = EditorOrgQueryState.Stale
            return
        }

        folding.onParsed(document)
        val outcome = sparse.applyEngineMatches(document, query, matchedLines)
        if (outcome.changed) {
            keepPointVisible()
            publishFolding()
        }
        _orgQueryState.value = EditorOrgQueryState.Results(
            query = query,
            matchCount = outcome.matchCount,
            truncated = result.truncated,
        )
        AppLog.event(
            name = ORG_QUERY_EVENT,
            attributes = mapOf(
                "source" to "emacs",
                "matches" to outcome.matchCount.toString(),
                "truncated" to result.truncated.toString(),
            ),
        )
    }

    /** Resolves engine items against the exact live parse; one mismatch rejects the whole answer. */
    private fun matchedHeadlineLines(document: OrgDocument, items: List<OutlineItem>): Set<Int>? {
        val byLine = mutableMapOf<Int, Headline>()
        fun visit(headline: Headline) {
            byLine[headline.startLine] = headline
            headline.children.forEach(::visit)
        }
        document.roots.forEach(::visit)
        val out = mutableSetOf<Int>()
        for (item in items) {
            val headline = byLine[item.startLine]
            if (headline == null || headline.level != item.level || headline.title != item.title) return null
            out += item.startLine
        }
        return out
    }

    /** Cancels the dialog request; an already applied sparse projection is left alone. */
    fun clearOrgQuery() {
        orgQueryJob?.cancel()
        orgQueryJob = null
        _orgQueryState.value = EditorOrgQueryState.Idle
    }

    /**
     * `org-open-at-point` at [point] (S-066 FR-6): the link under the caret
     * of the LIVE buffer — unsaved edits included — resolved against it.
     * The headline tree comes from the identity-cached parse and the `id:`
     * index is queried off the main thread; nothing here edits the buffer,
     * so the command is never dirty or an undo step.
     */
    suspend fun resolveOpenAtPoint(point: Int): OrgOpenTarget {
        val loaded = _state.value as? EditorState.Loaded ?: return OrgOpenTarget.Invalid
        val buffer = loaded.buffer
        val motion = motionDocument(buffer)
        val safePoint = point.coerceIn(0, motion.documentLength())
        val line = motion.lineOfOffset(safePoint)
        val lineText = buffer.lines.getOrNull(line) ?: return OrgOpenTarget.NoLink
        val link = EditorOrgLink.at(lineText, safePoint - motion.lineStartOffset(line))
            ?: return OrgOpenTarget.NoLink
        // The id and the target path never reach the journal (S-009 §9).
        AppLog.event(
            name = ORG_OPEN_AT_POINT_EVENT,
            attributes = mapOf("scheme" to (link.scheme ?: "internal")),
        )
        return when (val resolved = LinkResolver.resolve(link, relativePath)) {
            is ResolvedLink.Internal -> localTarget(buffer, resolved.heading)

            is ResolvedLink.File -> {
                // Local copies: public properties of another module do not smart-cast.
                val line = resolved.line
                val heading = resolved.heading
                if (resolved.path != relativePath) {
                    if (heading != null) {
                        otherFileHeadingTarget(resolved.path, heading, buffer)
                    } else {
                        OrgOpenTarget.File(resolved.path, line)
                    }
                } else {
                    when {
                        line != null -> OrgOpenTarget.Local(line)
                        heading != null -> localTarget(buffer, heading)
                        else -> OrgOpenTarget.Local(0)
                    }
                }
            }

            is ResolvedLink.Id -> {
                val found = idLinkRepository?.resolve(resolved.id) ?: IdResolution.NotFound
                if (!isCurrent(buffer)) {
                    OrgOpenTarget.IdNotFound
                } else {
                    when (found) {
                        is IdResolution.Found -> if (found.filePath == relativePath) {
                            OrgOpenTarget.Local(found.startLine)
                        } else {
                            OrgOpenTarget.File(found.filePath, found.startLine)
                        }

                        IdResolution.NotFound -> OrgOpenTarget.IdNotFound
                    }
                }
            }

            is ResolvedLink.External -> OrgOpenTarget.External(resolved.url)
            is ResolvedLink.Invalid -> OrgOpenTarget.Invalid
        }
    }

    /**
     * Resolves `file:other.org::*Heading` through a read-only mirror load and
     * the same parser/title rules as a local link. No target EditorBuffer is
     * registered or made writable: AppRoot receives only path + resolved line.
     */
    private suspend fun otherFileHeadingTarget(
        path: String,
        heading: String,
        sourceBuffer: EditorBuffer,
    ): OrgOpenTarget {
        val loaded = withContext(ioDispatcher) { repository.load(path) } as? EditorLoadResult.Loaded
            ?: return OrgOpenTarget.HeadingNotFound
        if (!isCurrent(sourceBuffer)) return OrgOpenTarget.HeadingNotFound
        val document = withContext(ioDispatcher) {
            runCatching {
                OrgDocumentReader.read(
                    ByteArrayInputStream(
                        loaded.buffer.editableTextView().toString().toByteArray(Charsets.UTF_8),
                    ),
                    path,
                )
            }.getOrNull()
        } ?: return OrgOpenTarget.HeadingNotFound
        if (!isCurrent(sourceBuffer)) return OrgOpenTarget.HeadingNotFound
        val line = EditorOrgLink.headlineLine(document, heading)
            ?: return OrgOpenTarget.HeadingNotFound
        if (!isCurrent(sourceBuffer)) return OrgOpenTarget.HeadingNotFound
        return OrgOpenTarget.File(path, line)
    }

    /** The first headline named [heading] of the live buffer, or why it is not one. */
    private suspend fun localTarget(buffer: EditorBuffer, heading: String): OrgOpenTarget {
        val document = parsedOrgDocument(buffer) ?: return OrgOpenTarget.HeadingNotFound
        if (!isCurrent(buffer)) return OrgOpenTarget.HeadingNotFound
        return EditorOrgLink.headlineLine(document, heading)?.let(OrgOpenTarget::Local)
            ?: OrgOpenTarget.HeadingNotFound
    }

    // --- explicit subtree commands (T-388, S-066 FR-13, ADR-0027 §5) --------

    /** The headline the point is in, with the parse of the very buffer it was read from. */
    private class SubtreeTarget(val buffer: EditorBuffer, val document: OrgDocument, val headline: Headline)

    /**
     * The subtree under [point] on the parse of the CURRENT buffer version
     * (the identity cache answers the same instance for an unchanged buffer,
     * a changed one is parsed again — FR-15). `null`: no headline under the
     * point, or the parser refused (only this Org operation is rejected).
     */
    private suspend fun subtreeTarget(point: Int): SubtreeTarget? {
        val loaded = _state.value as? EditorState.Loaded ?: return null
        val buffer = loaded.buffer
        val motion = motionDocument(buffer)
        val line = motion.lineOfOffset(point.coerceIn(0, motion.documentLength()))
        val headlineLine = HeadingAtCursor.find(buffer, line) ?: return null
        val document = parsedOrgDocument(buffer) ?: return null
        val headline = EditorOrgSubtree.headlineAt(document, headlineLine) ?: return null
        return SubtreeTarget(buffer, document, headline)
    }

    /** ADR-0027 §5: a parse of a version the buffer has left is stale — the operation is refused. */
    private fun isCurrent(buffer: EditorBuffer): Boolean =
        (_state.value as? EditorState.Loaded)?.buffer === buffer

    /**
     * After cut/move the target's ancestor chain belongs to the NEW parse, not
     * to the parse that located the old subtree. Without this refresh a moved
     * headline would reveal whatever survivor now occupies its old parent line.
     * `false` means parser failure or a later user edit: do not publish a jump
     * in stale coordinates; the already applied text edit remains intact.
     */
    private suspend fun refreshStructuralProjection(buffer: EditorBuffer): Boolean {
        val document = parsedOrgDocument(buffer) ?: return false
        if (!isCurrent(buffer)) return false
        folding.onParsed(document)
        sparse.onParsed(document)
        publishFolding()
        return true
    }

    private fun subtreeRange(target: SubtreeTarget): IntRange =
        EditorOrgSubtree.range(target.headline, target.buffer.lineCount, motionDocument(target.buffer))

    /**
     * `org-cut-subtree` under [point]: removes the whole subtree — folded or
     * not — by its canonical source range through the ordinary buffer path:
     * ONE change, one undo step, dirty; the disk changes only on an explicit
     * save. The text goes to the kill ring. Afterwards the point is on the
     * next surviving headline at that place, else on the nearest headline
     * above it (the parent), and that line is revealed.
     */
    suspend fun orgCutSubtree(point: Int): OrgSubtreeResult {
        val target = subtreeTarget(point) ?: return OrgSubtreeResult.NO_HEADLINE
        val buffer = target.buffer
        val range = subtreeRange(target)
        if (range.isEmpty()) return OrgSubtreeResult.NO_HEADLINE
        val removed = EditorOrgSubtree.text(buffer, range)
        if (!isCurrent(buffer)) return OrgSubtreeResult.STALE_PARSE
        val next = buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(range.first, range.last + 1, "")))
        if (next === buffer) return OrgSubtreeResult.NO_HEADLINE
        killRing.push(removed)
        lastYank = null
        val headlineLine = target.headline.startLine
        applyMxEdit(
            next,
            editedLine = headlineLine,
            editedEndLineExclusive = target.headline.endLine,
            updateSparseLineEdit = false,
        )
        sparse.onSubtreeCut(headlineLine, target.headline.endLine)
        val anchor = minOf(headlineLine, maxOf(0, next.lineCount - 1))
        if (refreshStructuralProjection(next)) {
            applyJump(next, HeadingAtCursor.find(next, anchor) ?: anchor)
        }
        AppLog.event(ORG_SUBTREE_EVENT, attributes = mapOf("op" to "cut"))
        return OrgSubtreeResult.OK
    }

    /**
     * `org-copy-subtree` under [point]: the canonical source range of the
     * subtree, hidden bytes included and the «…» decoration never, goes to
     * the kill ring. Nothing else moves — not the source, the point, the
     * selection or any fold.
     */
    suspend fun orgCopySubtree(point: Int): OrgSubtreeResult {
        val target = subtreeTarget(point) ?: return OrgSubtreeResult.NO_HEADLINE
        val buffer = target.buffer
        val range = subtreeRange(target)
        if (range.isEmpty()) return OrgSubtreeResult.NO_HEADLINE
        // Copy is just as version-sensitive as cut/move: never publish text
        // whose parse belongs to a buffer the user has already left behind.
        if (!isCurrent(buffer)) return OrgSubtreeResult.STALE_PARSE
        killRing.push(EditorOrgSubtree.text(buffer, range))
        lastYank = null
        AppLog.event(ORG_SUBTREE_EVENT, attributes = mapOf("op" to "copy"))
        return OrgSubtreeResult.OK
    }

    /**
     * `org-move-subtree-up` / `-down` under [point]: the subtree swaps places
     * with its previous/next sibling — adjacent siblings are contiguous, so
     * the move is ONE range edit, one undo step. Afterwards the moved
     * headline is revealed and the point follows it.
     */
    suspend fun orgMoveSubtree(point: Int, up: Boolean): OrgSubtreeResult {
        val target = subtreeTarget(point) ?: return OrgSubtreeResult.NO_HEADLINE
        val buffer = target.buffer
        val headline = target.headline
        val siblings = EditorOrgSubtree.siblings(target.document, headline)
        val index = siblings.indexOfFirst { it.startLine == headline.startLine && it.level == headline.level }
        val sibling = siblings.getOrNull(index + if (up) -1 else 1)
            ?: return OrgSubtreeResult.NO_SIBLING
        val edit = EditorOrgSubtree.swapEdit(buffer, headline, sibling, motionDocument(buffer))
        if (!isCurrent(buffer)) return OrgSubtreeResult.STALE_PARSE
        val next = buffer.replaceRanges(listOf(edit))
        if (next === buffer) return OrgSubtreeResult.NO_SIBLING
        applyMxEdit(
            next,
            editedLine = minOf(headline.startLine, sibling.startLine),
            editedEndLineExclusive = maxOf(headline.endLine, sibling.endLine),
            updateSparseLineEdit = false,
        )
        sparse.onSubtreeMove(headline, sibling)
        if (refreshStructuralProjection(next)) {
            applyJump(next, EditorOrgSubtree.movedLine(headline, sibling))
        }
        AppLog.event(ORG_SUBTREE_EVENT, attributes = mapOf("op" to if (up) "up" else "down"))
        return OrgSubtreeResult.OK
    }

    /**
     * `org-set-property` of the editor palette (S-066 FR-5): sets [key] to
     * [value] in the drawer of the headline under the cursor through the pure
     * [PropertiesEditor] — on the LIVE buffer, unsaved edits included: ONE
     * buffer change ([applyMxEdit]), dirty, one undo step, no save. The
     * key and the value never reach the journal.
     */
    fun mxSetProperty(absoluteCursorOffset: Int, key: String, value: String): MxSetPropertyResult {
        val loaded = _state.value as? EditorState.Loaded ?: return MxSetPropertyResult.NO_HEADLINE
        val buffer = loaded.buffer
        val line = mxHeadingLine(absoluteCursorOffset) ?: return MxSetPropertyResult.NO_HEADLINE
        return when (val result = PropertiesEditor.setProperty(buffer, mxPropertiesTarget(buffer, line), key, value)) {
            is PropertiesEditResult.Success -> {
                if (result.buffer !== buffer) {
                    applyMxEdit(result.buffer, editedLine = line, revealSparseTouched = false)
                }
                AppLog.event("ui.editor.mx_set_property")
                MxSetPropertyResult.OK
            }

            is PropertiesEditResult.InvalidKey -> MxSetPropertyResult.INVALID_KEY
            is PropertiesEditResult.InvalidValue -> MxSetPropertyResult.INVALID_VALUE
            PropertiesEditResult.MalformedBlock -> MxSetPropertyResult.MALFORMED_BLOCK
            PropertiesEditResult.HeadlineMissing -> MxSetPropertyResult.NO_HEADLINE
        }
    }

    /** Loads (or reloads) the file from the mirror; resets unsaved state. */
    fun load() {
        loadJob?.cancel()
        saveJob?.cancel()
        clearOrgQuery()
        loadJob = viewModelScope.launch {
            _state.value = EditorState.Loading
            _confirmDiscard.value = false
            _saveState.value = EditorSaveState.Idle
            history = null
            folding.reset()
            sparse.reset()
            _sparseNotice.value = null
            undoWindows.clear()
            redoWindows.clear()
            windowDocument = null
            windowController = null
            currentEditWindow = null
            _windowState.value = EditorWindowState()
            // Per-file session: the window metric starts counting shifts from 0.
            loggedWindow = null
            windowShiftCount = 0
            loadedRevision = null
            _selectionRequest.value = null
            replaceSession = null
            _replaceState.value = null
            _replaceDone.value = null
            resetMark()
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

            when (result) {
                is EditorLoadResult.Loaded -> {
                    history = EditHistory(result.buffer)
                    publishHistory()
                    // A fresh load re-applies the session focus (US-28); an
                    // invalid range falls back to the whole file with an
                    // explanation instead of failing (FR-8 edge cases).
                    _narrowing.value = resolveNarrowing(result.buffer)
                    initWindow(result.buffer, initialStartLine)
                    // S-041 FR-O4 (T-239): an occur jump requested during the
                    // load wins over the constructor start line.
                    pendingJumpLine?.let { jump ->
                        pendingJumpLine = null
                        pendingJumpFromExplicitRequest = false
                        applyJump(result.buffer, jump)
                    }
                    // S-041 FR-B5 (T-238): remember the revision for the
                    // re-entry freshness probe ([loadOnEnter]).
                    loadedRevision = withContext(ioDispatcher) {
                        repository.revision(relativePath)
                    }
                    publishEdited(result.buffer)
                    applyInitialFolding(result.buffer)
                    val pendingFocus = pendingInitialFocusLine
                    if (pendingFocus != null) {
                        pendingInitialFocusLine = null
                        applyInitialFocus(pendingFocus, requestedFocus = true)
                    } else {
                        applyInitialFocus()
                    }
                }

                is EditorLoadResult.Failure ->
                    _state.value = EditorState.Error(result.reason, result.message)
            }
        }
    }

    fun retry() {
        load()
    }

    /**
     * Re-entry of the editor screen (S-041 FR-B5, T-238): a LIVE buffer keeps
     * its content, undo history and dirty flag — switching buffers must not
     * discard edits (Emacs bury-buffer). Only a CLEAN buffer whose mirror
     * revision moved since the load is reloaded; a dirty buffer is never
     * reloaded (the save pipeline detects external conflicts instead).
     * Nothing loaded yet (first entry / released buffer) → normal [load].
     *
     * [startLine] (S-041 FR-O4, T-239): the occur jump target — the cursor
     * lands at the start of that line and the window centers on it (S-029
     * FR-4) in EVERY branch: live buffer (immediately), reload (after the
     * load), released buffer (the pending jump of [load]). `null` keeps the
     * pre-T-239 re-entry behaviour.
     *
     * S-017 FR-3 (T-278): a live buffer also re-applies the current focus of
     * [NarrowingSession] on every entry (see [applySessionNarrowing]); the
     * focus is not a first-load-only property.
     */
    fun loadOnEnter(
        startLine: Int? = null,
        refreshKey: Int = 0,
        initialFocus: Boolean = false,
    ) {
        val forceCleanReload = refreshKey != lastRefreshKey
        lastRefreshKey = refreshKey
        val loaded = _state.value as? EditorState.Loaded
        if (loaded == null) {
            if (startLine != null) {
                pendingJumpLine = startLine
                pendingJumpFromExplicitRequest = false
            } else if (!pendingJumpFromExplicitRequest) {
                pendingJumpLine = null
            }
            pendingInitialFocusLine = if (initialFocus) startLine else null
            if (!initialFocus && initialStartLine != null) {
                // A different ordinary-open navigation consumes the old one-shot
                // constructor intent instead of replaying it after a failed load.
                initialFocusApplied = true
                initialFocusLine = initialStartLine
            }
            load()
            return
        }
        if (initialFocus && startLine != null) applyInitialFocus(startLine, requestedFocus = true)
        // S-017 FR-3 (T-278): the outline focus may have changed while this VM
        // stayed alive (T-238 re-entry). Every entry re-applies the session
        // narrowing, not only the first buffer load; the buffer itself stays
        // untouched (a clean reload is still decided below).
        applySessionNarrowing(loaded.buffer)
        if (loaded.buffer.isDirty) {
            if (startLine != null) applyJump(loaded.buffer, startLine)
            return
        }
        viewModelScope.launch {
            val revision = if (forceCleanReload) {
                null
            } else {
                withContext(ioDispatcher) { repository.revision(relativePath) }
            }
            // Known writes from Refile/Properties/version restore force a CLEAN
            // reload; dirty content always wins and is never discarded.
            if (forceCleanReload || (revision != null && revision != loadedRevision)) {
                if (startLine != null) pendingJumpLine = startLine
                if (initialFocus && startLine != null) pendingInitialFocusLine = startLine
                load()
            } else if (startLine != null) {
                applyJump(loaded.buffer, startLine)
            }
        }
    }

    /**
     * Occur jump to [line] (S-041 FR-O4, T-239): cursor at the line start,
     * window centered on it. A buffer that is not loaded yet remembers the
     * line — [load] applies it when the content arrives (the killed-buffer
     * reopen of FR-O6). Best-effort for a stale snapshot: the line is
     * clamped to the current buffer.
     */
    fun jumpToLine(line: Int) {
        val loaded = _state.value as? EditorState.Loaded
        if (loaded == null) {
            pendingJumpLine = line
            pendingJumpFromExplicitRequest = true
            return
        }
        if (sparse.isActive) {
            // The sparse lines describe the last parse: refresh them against
            // the buffer first, so that the jump reveals the current line
            // ([revealNavigationTarget] inside [applyJump]).
            viewModelScope.launch {
                val document = parsedOrgDocument(loaded.buffer) ?: return@launch
                if (!isCurrent(loaded.buffer)) return@launch
                sparse.onParsed(document)
                applyJump(loaded.buffer, line)
            }
            return
        }
        applyJump(loaded.buffer, line)
    }

    /**
     * Centers the edit window on [line] and puts the cursor at its start.
     * Windowed mode reuses the initial-window mechanism ([initWindow],
     * S-029 FR-4); the whole-file path publishes an absolute selection
     * request — the field honours it below the threshold too (T-183).
     */
    private fun applyJump(buffer: EditorBuffer, line: Int) {
        val target = accessibleJumpLine(buffer, line)
        revealNavigationTarget(buffer, target)
        if (isWindowed(buffer)) {
            initWindow(buffer, target)
            return
        }
        // Absolute LF offset of the line start. lineStartOffset(lineCount) is
        // the sole accessible boundary of an empty narrowing at EOF (T-376).
        val offset = motionDocument(buffer).lineStartOffset(target)
        selectionStart = offset
        selectionEnd = offset
        selectionToken++
        _selectionRequest.value = EditorSelectionRequest(offset, offset, selectionToken)
    }

    /**
     * Navigation to [line] — occur, find, agenda, a link, the initial target
     * — reveals the line when a fold or the sparse tree hides it (T-388,
     * S-066 FR-4): this line and its ancestors only. A visibility change, not
     * an edit; it never widens the narrowing ([accessibleJumpLine] already
     * kept the target inside it). Runs for the windowed path too, where no
     * selection request follows that the field's reveal policy could answer.
     */
    private fun revealNavigationTarget(buffer: EditorBuffer, line: Int) {
        if (line !in 0 until buffer.lineCount) return
        val document = motionDocument(buffer)
        val from = document.lineStartOffset(line)
        val to = document.lineStartOffset(line + 1)
        val unfolded = folding.reveal(from, to, buffer.lineCount) { l -> document.lineStartOffset(l) }
        val sparseRevealed = sparse.revealLines(line, line)
        if (unfolded || sparseRevealed) {
            publishFolding()
            // Only the folding state is persisted; a sparse reveal changes no fold.
            if (unfolded) persistFolding()
        }
    }

    /** Applies the one-shot opening focus only to an exact headline line. */
    private fun applyInitialFocus(
        requestedLine: Int? = initialStartLine,
        requestedFocus: Boolean = initialFocus,
    ) {
        if (!requestedFocus) return
        val line = requestedLine ?: return
        if (initialFocusApplied && initialFocusLine == line) return
        val buffer = (_state.value as? EditorState.Loaded)?.buffer ?: return
        if (line !in 0 until buffer.lineCount) return
        if (HeadingAtCursor.find(buffer, line) != line) return
        if (mxNarrowToSubtree(motionDocument(buffer).lineStartOffset(line))) {
            initialFocusApplied = true
            initialFocusLine = line
        }
    }

    /**
     * T-376 (AC-3, owner amendment 2026-12-11): every jump stays inside the
     * accessible portion of the buffer, as in Emacs. Occur/find/isearch already
     * produce only accessible matches; a stale snapshot or an external line
     * target is clamped to the nearest narrowing edge. Narrowing, its session
     * focus, multiple-cursors and the buffer itself are deliberately untouched.
     *
     * The line range is half-open; an empty/degenerate defensive range still
     * resolves to a valid document line instead of an inverted coerceIn range.
     */
    private fun accessibleJumpLine(buffer: EditorBuffer, line: Int): Int {
        val narrowing = _narrowing.value.window
        if (narrowing != null && narrowing.startLine == narrowing.endExclusive) {
            // Empty narrowing has exactly one accessible position: its boundary.
            // At EOF that is lineCount/document.length, NOT the hidden previous
            // line (review T-376 round 2, minor 2).
            return narrowing.startLine.coerceIn(0, buffer.lineCount)
        }
        val documentLast = maxOf(0, buffer.lineCount - 1)
        val target = line.coerceIn(0, documentLast)
        if (narrowing == null) return target
        val first = narrowing.startLine.coerceIn(0, documentLast)
        val last = (narrowing.endExclusive - 1).coerceIn(first, documentLast)
        return target.coerceIn(first, last)
    }

    /**
     * Kill/eviction release of the buffer (S-041 FR-B1/B4, NFR-4, T-238):
     * drops the content, undo/redo history, window state and dirty flag
     * WITHOUT touching the file on disk (docs/15 rule 8). The VM instance
     * stays in the activity store (individual key clear is not available);
     * a later open reloads from the mirror via [loadOnEnter]. The registry
     * collector publishes `dirty = false` from the Loading transition.
     */
    fun releaseBuffer() {
        flushFolding()
        loadJob?.cancel()
        saveJob?.cancel()
        history = null
        undoWindows.clear()
        redoWindows.clear()
        windowDocument = null
        windowController = null
        currentEditWindow = null
        loggedWindow = null
        windowShiftCount = 0
        loadedRevision = null
        pendingJumpLine = null
        pendingJumpFromExplicitRequest = false
        pendingInitialFocusLine = null
        initialFocusApplied = false
        initialFocusLine = null
        selectionStart = 0
        selectionEnd = 0
        _windowState.value = EditorWindowState()
        _selectionRequest.value = null
        replaceSession = null
        _replaceState.value = null
        _replaceDone.value = null
        _confirmDiscard.value = false
        _saveState.value = EditorSaveState.Idle
        _narrowing.value = EditorNarrowingState()
        resetMark()
        _state.value = EditorState.Loading
        publishHistory()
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
        // Captured before the narrowing window follows the typed text below.
        val previousSnapshot = currentSnapshot()
        val narrowing = _narrowing.value
        val window = narrowing.window
        val next: EditorBuffer
        if (window != null && narrowing.endOffset != null &&
            window.endExclusive <= loaded.buffer.lineCount
        ) {
            // T-373 partial-режим: поле показало клип [B, E); пишем байтовый
            // диапазон через replaceRanges — невидимый хвост слитой строки
            // НЕ входит в диапазон и сохраняется движком дословно (S-017
            // FR-5). EGV = конец набранного текста; канонизация решает,
            // остался ли конец частичным (набор без `\n`) или строка
            // завершилась (набор с `\n` → построчный конец).
            val document = motionDocument(loaded.buffer)
            val b = document.lineStartOffset(window.startLine)
            next = loaded.buffer.replaceRanges(
                listOf(EditorBuffer.RangeEdit(b, narrowing.endOffset, text)),
            )
            if (next === loaded.buffer) return
            canonicalizeNarrowingEnd(next, window.startLine, b + lfText(text).length)
        } else if (window != null && window.endExclusive <= loaded.buffer.lineCount) {
            // The typed text may span more/fewer lines than the old window; the
            // window must follow it, otherwise the field would show only a
            // prefix of the input and the next edit would drop the rest.
            val edit = loaded.buffer.replaceWindowEdit(window, text)
            if (edit.buffer === loaded.buffer) return
            next = edit.buffer
            _narrowing.value = narrowing.copy(window = edit.window)
            // T-373 N1 (ревью круг 2): пустое окно (E′==B после delete-all) —
            // набор есть вставка НА границе E: канонизация маркера (без `\n`
            // создаёт partial, скрытый хвост не раскрывается на следующем
            // keystroke; с `\n` — построчный конец).
            if (window.startLine == window.endExclusive) {
                val b = motionDocument(loaded.buffer).lineStartOffset(window.startLine)
                canonicalizeNarrowingEnd(next, window.startLine, b + lfText(text).length)
            }
        } else {
            next = loaded.buffer.withEditableText(text)
            if (next === loaded.buffer) return
        }
        val currentHistory = history ?: EditHistory(loaded.buffer).also { history = it }
        // The snapshot being replaced was shown with the old window.
        undoWindows.addLast(previousSnapshot)
        redoWindows.clear()
        goalColumn = null
        val updated = currentHistory.record(next)
        trimWindowHistory()
        publishEdited(updated)
        revalidateWindow(updated)
        // S-059 FR-2/FR-6: набор завершает регион и цикл yank-pop.
        clearMarkCycle()
        publishHistory()
        if (_saveState.value !is EditorSaveState.Saving) {
            _saveState.value = EditorSaveState.Idle
        }
    }

    /**
     * Applies the whole text of [window] from the text field (S-029 FR-2,
     * ADR-0020 §3, T-159).
     *
     * The edit goes through [EditorBuffer.replaceWindowEditPreservingEndings],
     * so every byte outside [window] and the original separators of unchanged
     * lines inside it stay identical (T-156). The window then reflects exactly
     * the range the user typed ([WindowEdit.window]) — [EditWindowController]
     * adopts it so a line added/removed at the edge is never dropped from the
     * field. Only the windowed editor calls this; below the threshold the
     * whole-file [onTextChanged] path is used unchanged.
     *
     * Coordinates (T-162): [window] and [text] must be a consistent pair — the
     * text the field showed for that exact range. The UI guarantees this by
     * submitting against `fieldValueWindow` (the window its `TextFieldValue`
     * belongs to), never against a newer VM prop. A call arriving after the VM
     * published a shift (the field has not re-synced yet) is still applied to
     * the passed range and the controller is re-anchored to it via
     * `setWindow`; the content is therefore never written into a different
     * range. Rejecting such a call instead would drop a keystroke. Calls outside
     * the narrowing bounds are rejected.
     */
    fun onWindowTextChanged(window: EditorWindow, text: String) {
        val loaded = _state.value as? EditorState.Loaded ?: return
        val controller = windowController
        if (controller == null || currentEditWindow == null) {
            // Not in windowed mode (or a stale call after load): the local text
            // is the whole field text, so fall back to the normal path.
            onTextChanged(text)
            return
        }
        if (window.endExclusive > loaded.buffer.lineCount) return
        // The edit window must stay inside the narrowing bounds (S-017).
        val outer = _narrowing.value.window
        if (outer != null &&
            (window.startLine < outer.startLine || window.endExclusive > outer.endExclusive)
        ) {
            return
        }
        val oldLineCount = loaded.buffer.lineCount
        // T-373: partial-режим сужения в оконном редакторе. E >= конца
        // editWindow — окно целиком ДО доступного конца: прежний
        // preserving-endings write, маркер сдвигается байтовой дельтой окна.
        // E внутри editWindow — поле показало клип [Ws, E): пишем байтовый
        // диапазон (хвост слитой строки сохраняется), EGV = конец набранного.
        val narrowingBefore = _narrowing.value
        val partialEnd = narrowingBefore.endOffset
        val edit: WindowEdit
        val markerTarget: Int?
        val markerUncapped: Boolean
        if (narrowingBefore.window != null && partialEnd != null) {
            val document = motionDocument(loaded.buffer)
            val ws = document.lineStartOffset(window.startLine)
            val we = document.lineStartOffset(window.endExclusive)
            if (partialEnd >= we) {
                edit = loaded.buffer.replaceWindowEditPreservingEndings(window, text)
                markerTarget = partialEnd + lfText(text).length - (we - ws)
                markerUncapped = false
            } else {
                val next = loaded.buffer.replaceRanges(
                    listOf(EditorBuffer.RangeEdit(ws, partialEnd, text)),
                )
                edit = WindowEdit(next, window)
                markerTarget = ws + lfText(text).length
                markerUncapped = true
            }
        } else {
            edit = loaded.buffer.replaceWindowEditPreservingEndings(window, text)
            markerTarget = null
            markerUncapped = false
        }
        if (edit.buffer === loaded.buffer) return

        val currentHistory = history ?: EditHistory(loaded.buffer).also { history = it }
        // The snapshot is the state the user actually saw: the window passed
        // with the text, not the (possibly newer) VM window (T-162 invariant).
        undoWindows.addLast(currentSnapshot().copy(editWindow = window))
        redoWindows.clear()
        goalColumn = null
        val updated = currentHistory.record(edit.buffer)
        trimWindowHistory()
        publishEdited(updated)

        // Narrowing is the outer bound (ADR-0020 §6): the focus range grows or
        // shrinks with the lines edited inside it, but is never replaced by the
        // (smaller) visible window.
        // T-373 K1 (ревью круг 3): пустота outer фиксируется ДО
        // keepNarrowingCoveringWindow — рост маскирует пустоту при
        // многострочном batch (паритет whole-file N1: проверка СТАРОГО окна).
        val outerWasEmpty =
            narrowingBefore.window?.let { it.startLine == it.endExclusive } == true
        keepNarrowingCoveringWindow(edit.buffer, oldLineCount)
        // T-373: маркер EGV обновляется ОТДЕЛЬНО от построчного сдвига —
        // early-return keepNarrowingCoveringWindow по line-delta == 0 не
        // пропускает байтовую дельту merge (мутация m6, R-ARCH §4.2).
        if (markerTarget != null) {
            val outerNow = _narrowing.value.window
            if (outerNow != null) {
                val target = if (markerUncapped) {
                    markerTarget
                } else {
                    val cap = motionDocument(updated).lineStartOffset(outerNow.endExclusive)
                    minOf(markerTarget, cap)
                }
                canonicalizeNarrowingEnd(updated, outerNow.startLine, target)
            }
        }
        // T-373 N1 (ревью круг 2) / K1 (круг 3): пустое сужение — набор есть
        // вставка на границе E: канонизация маркера (без `\n` — partial, хвост
        // скрыт); пустота проверяется по СТАРОМУ outer (outerWasEmpty).
        val outerAfter = _narrowing.value.window
        if (markerTarget == null && outerWasEmpty && outerAfter != null) {
            val ws = motionDocument(loaded.buffer).lineStartOffset(window.startLine)
            canonicalizeNarrowingEnd(updated, outerAfter.startLine, ws + lfText(text).length)
        }
        revalidateWindow(updated)
        clearMarkCycle()

        windowDocument?.update(updated)
        controller.onDocumentChanged(oldLineCount, updated.lineCount)
        controller.setOuterBounds(_narrowing.value.window)
        // T-373: при E внутри editWindow набранный текст кончается на EGV —
        // editWindow следует за канонизированной внешней границей.
        val effectiveEditWindow = if (markerUncapped) {
            EditorWindow(
                window.startLine,
                _narrowing.value.window?.endExclusive ?: edit.window.endExclusive,
            )
        } else {
            edit.window
        }
        controller.setWindow(effectiveEditWindow)
        currentEditWindow = controller.window
        publishWindow()

        publishHistory()
        if (_saveState.value !is EditorSaveState.Saving) {
            _saveState.value = EditorSaveState.Idle
        }
    }

    /**
     * ADR-0027 §5: an ordinary replace belongs to ONE visible run. A collapsed
     * point must be inside a run or on one of its boundary joints; strictly
     * hidden points are revealed and rejected too. The runs are fold/sparse
     * visibility of the whole narrowed document — the edit window is not a
     * barrier (mcOrgVisibility parity): a canonical region or a replace match
     * crossing the window edge is an ordinary write, not a hidden one.
     * Structural Org commands deliberately do not use this ordinary guard.
     */
    /** The SAME [B,E] clamp for early guards and the eventual ordinary write. */
    private fun clampOrdinaryRange(buffer: EditorBuffer, start: Int, endExclusive: Int): Pair<Int, Int> {
        val total = buffer.editableLength
        var from = start.coerceIn(0, total)
        var to = endExclusive.coerceIn(from, total)
        val narrowing = _narrowing.value
        val partialEnd = narrowing.endOffset
        if (narrowing.window != null && partialEnd != null) {
            val begin = motionDocument(buffer).lineStartOffset(narrowing.window.startLine)
            from = from.coerceIn(begin, partialEnd)
            to = to.coerceIn(from, partialEnd)
        }
        return from to to
    }

    private fun rejectHiddenReplace(start: Int, endExclusive: Int): Boolean {
        // T-398 round 3 (M-1): only fold/sparse runs are hidden; bytes outside
        // the current edit window are ordinary visible content. Guard inputs
        // (canonical regions, replace traversal matches) live in source
        // coordinates and may legitimately cross the window edge, so the
        // check runs against the UNCLIPPED runs of the whole narrowed
        // document (mcOrgVisibility parity: the window is not a barrier).
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val visible = projectionVisibleRanges(loaded.buffer, editWindow = null)
        if (visible.any { start >= it.start && endExclusive <= it.endExclusive }) return false
        projectionReveal(visible, ProjectionSelection(start, endExclusive))
        return true
    }

    /**
     * Applies one edit the text field projection compiled (T-387, ADR-0027 §5):
     * [edit] replaces `[start, end)` of the LF text inside the visible range.
     * Outside MC this is the only write path of a typed edit — `replaceRanges`
     * once, hence one undo step — instead of diffing the whole window text in
     * [onWindowTextChanged].
     *
     * The narrowing, its EGV marker and the window follow the edit exactly as
     * after an M-x edit ([applyMxEdit]): a line inserted inside the narrowed
     * range grows it, an insertion at its end boundary belongs to it (T-335).
     * An edit inside the window leaves the window where it is, so the field is
     * not rewritten after an ordinary keystroke. Typing ends the region and
     * the yank-pop cycle (S-059 FR-2). The caret is not published here: the
     * field already shows it and reports it through [onSelectionChanged].
     *
     * @return `true` when the buffer changed; `false` when no buffer is
     *   loaded or the edit does not fit it (nothing is applied)
     */
    fun onProjectionEdit(edit: EditorBuffer.RangeEdit): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val buffer = loaded.buffer
        val length = buffer.editableTextView().length
        if (edit.start !in 0..length || edit.end !in edit.start..length) return false
        if (rejectHiddenReplace(edit.start, edit.end)) return false
        val next = buffer.replaceRanges(listOf(edit))
        if (next === buffer) return false
        val from = edit.start
        // T-373: lengths in the coordinates of `editableText` (LF).
        val after = from + lfText(edit.replacement).length
        applyMxEdit(
            next,
            editedLine = lineOfAbsoluteOffset(buffer, from),
            // T-335 (D-2): the exact end of the edit — the exclusive end of the
            // last line it TOUCHED, not the start of the next untouched line.
            editedEndLineExclusive = if (after > from) {
                lineOfAbsoluteOffset(next, after - 1) + 1
            } else {
                0
            },
            editSpans = listOf(MxEditSpan(from, edit.end, after - from)),
            // T-388: the folding bookkeeping knows the span of every keystroke,
            // a deletion included (it collapses into the line of its start).
            foldingTouch = lineOfAbsoluteOffset(next, from) to (lineOfAbsoluteOffset(next, maxOf(from, after - 1)) + 1),
            insertedAtLineStart = insertsLinesAtLineStart(buffer, edit),
        )
        clearMarkCycle()
        return true
    }

    /**
     * Repeats an edit of the text field at every cursor as one batch (S-064
     * FR-4, T-387). [selectionBefore] is the canonical selection the command
     * was based on; it classifies the edit exactly as the diff classifier of
     * the legacy field did ([classifyMcImeDiff]): an insertion, a region
     * replaced, a deletion before or after the caret; anything else is the
     * fallback of the master cursor alone (M-4).
     *
     * @return `true` when the buffer changed
     */
    internal fun projectionFanOut(edit: EditorBuffer.RangeEdit, selectionBefore: ProjectionSelection): Boolean {
        val classified = when {
            edit.start == edit.end -> McImeEdit.Insert(edit.start, edit.replacement)
            !selectionBefore.collapsed && selectionBefore.min == edit.start &&
                selectionBefore.max == edit.end -> McImeEdit.Replace(edit.start, edit.end, edit.replacement)

            edit.replacement.isEmpty() && selectionBefore.collapsed &&
                selectionBefore.start == edit.start -> McImeEdit.DeleteForward(edit.start, edit.end - edit.start)

            edit.replacement.isEmpty() && selectionBefore.collapsed &&
                selectionBefore.start == edit.end -> McImeEdit.DeleteBackward(edit.end, edit.end - edit.start)

            else -> McImeEdit.Fallback(edit.start, edit.end, edit.replacement)
        }
        if (mcImeEdit(classified)) return true
        // No cursors to repeat at: the edit is an ordinary one.
        return onProjectionEdit(edit)
    }

    /** Canonical selection the view model holds: `start` is the anchor, `end` the point. */
    internal fun projectionSelection(): ProjectionSelection = ProjectionSelection(selectionStart, selectionEnd)

    /**
     * Ranges of the LF text the text field is to show (T-387): the edit window,
     * else the narrowed lines, else the whole document — the slice the
     * legacy field was given; a partial narrowing end (EGV) clips it.
     */
    internal fun projectionVisibleRanges(): List<SourceRange> {
        val loaded = _state.value as? EditorState.Loaded ?: return listOf(SourceRange(0, 0))
        return projectionVisibleRanges(loaded.buffer, currentEditWindow)
    }

    /** Visible runs of one source window; `null` means the whole narrowed document. */
    private fun projectionVisibleRanges(buffer: EditorBuffer, editWindow: EditorWindow?): List<SourceRange> {
        val narrowing = _narrowing.value
        val narrowWindow = narrowing.window?.takeIf { it.endExclusive <= buffer.lineCount }
        val validEditWindow = editWindow?.takeIf { window ->
            narrowWindow == null || window.startLine >= narrowWindow.startLine &&
                window.endExclusive <= narrowWindow.endExclusive
        }
        val document = motionDocument(buffer)
        val start = document.lineStartOffset(validEditWindow?.startLine ?: narrowWindow?.startLine ?: 0)
        val end = document.lineStartOffset(validEditWindow?.endExclusive ?: narrowWindow?.endExclusive ?: buffer.lineCount)
        val clip = if (narrowWindow != null) narrowing.endOffset else null
        val base = SourceRange(start, (clip ?: end).coerceIn(start, end))
        // T-388 (S-066 FR-10): folding subtracts hidden subtrees from the
        // base range; the adapter maps the resulting runs both ways.
        val hidden = EditorFolding.hiddenRanges(
            anchors = folding.anchors,
            collapsed = folding.collapsed,
            lineCount = buffer.lineCount,
        ) { line -> document.lineStartOffset(line) }
        val sparseHidden = sparse.hiddenRanges(buffer.lineCount) { line ->
            document.lineStartOffset(line)
        }
        val combinedHidden = hidden + sparseHidden
        if (combinedHidden.isEmpty()) return listOf(base)
        return EditorFolding.visibleRuns(
            base = base,
            hidden = combinedHidden,
            emptyProjection = SourceRange(base.start, base.start),
        )
    }

    /**
     * Window for the reveal of an ambiguous edit (T-387, ADR-0027 §6): the
     * window policy around the line of the point — the view model's own point
     * while that one is hidden by [visible] (the caret was clamped to a window
     * edge), else the last endpoint of [selection]. The policy keeps the byte
     * cap of ADR-0020; the view model adopts the window, so the field is not
     * asked for the old one afterwards. Without a window (a whole document)
     * everything is visible already and nothing changes.
     */
    internal fun projectionReveal(
        visible: List<SourceRange>,
        selection: ProjectionSelection,
    ): List<SourceRange> {
        val loaded = _state.value as? EditorState.Loaded ?: return projectionVisibleRanges()
        val buffer = loaded.buffer
        val document = motionDocument(buffer)
        val length = document.documentLength()
        val current = VisibleProjection.of("reveal", 0L, 0L, buffer.editableTextView().length, visible)
        val viewPoint = selectionEnd.coerceIn(0, length)
        val point = if (current.touchesHidden(viewPoint, viewPoint)) viewPoint else selection.end.coerceIn(0, length)
        // T-388 (S-066 FR-12/FR-4): the targeted reveal comes first — the
        // collapsed subtrees and sparse lines the canonical selection meets,
        // and nothing else. The window below only opens the lines around the
        // point; narrowing is never widened by a reveal.
        val from = minOf(selection.start, selection.end).coerceIn(0, length)
        val to = maxOf(selection.start, selection.end).coerceIn(0, length)
        val unfolded = folding.reveal(from, to, buffer.lineCount) { line -> document.lineStartOffset(line) }
        // The selection is [from,to): at an exclusive line start its last
        // actual character is on the PREVIOUS line, not on the line at `to`.
        val lastIncluded = if (to > from) to - 1 else to
        val sparseRevealed = sparse.revealLines(
            document.lineOfOffset(from),
            document.lineOfOffset(lastIncluded),
        )
        if (unfolded || sparseRevealed) publishFolding()
        // Only the folding state is persisted; a sparse reveal changes no fold.
        if (unfolded) persistFolding()
        val controller = windowController ?: return projectionVisibleRanges()
        val line = document.lineOfOffset(point)
        controller.ensureVisible(EditorWindow(line, line))
        currentEditWindow = controller.window
        publishWindow()
        return projectionVisibleRanges()
    }

    // --- org tables (S-033 FR-B, T-183) ------------------------------------

    /**
     * `Tab`-операция на строке org-таблицы (S-033 FR-B1, T-183): выравнивает
     * таблицу вокруг [absoluteOffset] во **всём** буфере и переводит курсор в
     * следующую ячейку.
     *
     * С T-274 (2026-12-02) UI-триггера нет: панель KeyBar удалена по запросу
     * владельца. Метод и его unit-тесты сохранены как табличный движок VM.
     *
     * @return `true` when the cursor sits in a table — the key is consumed and
     *   the screen must not insert a tab (an already aligned table consumes the
     *   key too: only the cursor moves); `false` outside tables.
     */
    fun onTableTab(absoluteOffset: Int): Boolean = applyTableAction(absoluteOffset, delta = null)

    /**
     * `Alt`+`←`/`→`-операция на строке org-таблицы (S-033 FR-B2, T-183):
     * меняет столбец курсора с соседним ([delta] `-1`/`+1`) во всех строках
     * таблицы и перевыравнивает её.
     *
     * С T-274 (2026-12-02) UI-триггера нет (KeyBar удалена); метод сохранён
     * как табличный движок VM.
     *
     * @return `true` when the cursor sits in a table — the key is consumed and
     *   the screen must not move the cursor. An edge column (first + `-1`, last
     *   + `+1`) consumes the key as well: the operation applies, it is just a
     *   no-op (`result=noop` in the journal, buffer untouched).
     */
    fun onTableMoveColumn(absoluteOffset: Int, delta: Int): Boolean =
        applyTableAction(absoluteOffset, delta = delta)

    /**
     * Shared body of the table actions (S-033 FR-B3/FR-B4).
     *
     * The operation always runs over the whole buffer, never over the visible
     * window: `OrgTable` works on `List<String>` lines, so a table crossing the
     * window edge is aligned in full while the number of lines — and therefore
     * the window and the narrowing bounds — stays the same.
     *
     * The two engine flags are deliberately kept apart:
     * - `TableResult.columns > 0` — "the cursor was in a table, the operation
     *   applies": the key is consumed and the cursor is published, even when
     *   nothing was rewritten (a `Tab` in an already aligned table must still
     *   jump to the next cell, otherwise the screen inserts a literal tab into
     *   the table);
     * - `TableResult.changed` — "the lines differ": only then are the buffer,
     *   the history and `saveState` touched (one history entry per real edit).
     */
    private fun applyTableAction(absoluteOffset: Int, delta: Int?): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val buffer = loaded.buffer
        val lines = List(buffer.lineCount) { buffer[it] }
        val result = if (delta == null) {
            OrgTable.alignAt(lines, absoluteOffset)
        } else {
            OrgTable.moveColumnAt(lines, absoluteOffset, delta)
        }
        if (result.columns <= 0) return false

        if (!result.changed) {
            journalTableAction(result, delta, changed = false)
            publishTableCursor(result.cursor)
            return true
        }

        // T-373 D3 (ревью): partial-режим — слитая строка НЕ выравнивается
        // (padding перезаписал бы скрытый хвост, FR-5); выравнивание таблиц
        // строго до слитой строки разрешено, маркер сдвигается байтовой дельтой.
        val prevNarrowing = _narrowing.value
        val mergedLine = prevNarrowing.window?.let { it.endExclusive - 1 }
        if (prevNarrowing.endOffset != null && mergedLine != null &&
            mergedLine < result.lines.size && result.lines[mergedLine] != buffer[mergedLine]
        ) {
            journalTableAction(result, delta, changed = false)
            return false
        }

        val next = applyTableLines(buffer, result)
        if (next == null) {
            // Defensive: the engine keeps the line count and `changed = true`
            // guarantees a diff. Anything else is an engine bug — report it
            // instead of writing an inconsistent buffer.
            AppLog.event(
                "ui.editor.table.align",
                attributes = mapOf(
                    "result" to "error",
                    "columns" to result.columns.toString(),
                    "lines" to result.tableLines.toString(),
                ),
                kind = EventKind.ERROR,
            )
            return false
        }

        // Same history pattern as `onTextChanged` (T-031): the snapshot the user
        // saw, a new history entry, redo dropped, window stacks trimmed.
        val previousSnapshot = currentSnapshot()
        undoWindows.addLast(previousSnapshot)
        redoWindows.clear()
        val currentHistory = history ?: EditHistory(buffer).also { history = it }
        val updated = currentHistory.record(next)
        trimWindowHistory()
        publishEdited(updated)
        // T-373 D3: табличные правки строго до слитой строки — сдвиг E
        // байтовой дельтой (число строк не меняется, окно прежнее).
        if (prevNarrowing.endOffset != null && prevNarrowing.window != null) {
            val oldE = narrowingEnd(buffer, prevNarrowing)
            val deltaBytes =
                MultiCursorState.editableLength(updated) - MultiCursorState.editableLength(buffer)
            val cap = motionDocument(updated).lineStartOffset(prevNarrowing.window.endExclusive)
            canonicalizeNarrowingEnd(updated, prevNarrowing.window.startLine, minOf(oldE + deltaBytes, cap))
        }
        revalidateWindow(updated)
        // Line count never changes, so the window itself stays; only the cached
        // line lengths of the offset helper have to follow the new content.
        windowDocument?.update(updated)
        publishHistory()
        if (_saveState.value !is EditorSaveState.Saving) {
            _saveState.value = EditorSaveState.Idle
        }
        journalTableAction(result, delta, changed = true)
        publishTableCursor(result.cursor)
        return true
    }

    /**
     * Writes the engine result back into [buffer] through
     * [EditorBuffer.replaceRange] over the single run of lines that actually
     * changed, so every untouched line keeps its original separator (CRLF mix,
     * final newline, BOM). `null` when the result does not fit the buffer.
     */
    private fun applyTableLines(
        buffer: EditorBuffer,
        result: OrgTable.TableResult,
    ): EditorBuffer? {
        if (result.lines.size != buffer.lineCount) return null
        var first = 0
        while (first < buffer.lineCount && buffer[first] == result.lines[first]) first++
        if (first == buffer.lineCount) return null
        var oldEnd = buffer.lineCount - 1
        var newEnd = result.lines.lastIndex
        while (oldEnd > first && newEnd > first && buffer[oldEnd] == result.lines[newEnd]) {
            oldEnd--
            newEnd--
        }
        return buffer.replaceRange(first, oldEnd + 1, result.lines.subList(first, newEnd + 1))
    }

    /**
     * Publishes the cursor computed by the table engine (S-033 FR-B3).
     *
     * Unlike [publishSelection] this is not limited to the windowed editor: a
     * whole-file `Tab` has to move the cursor too. The token is bumped the same
     * way, so the screen's `LaunchedEffect` re-applies repeated requests with
     * identical offsets.
     */
    private fun publishTableCursor(cursor: Int) {
        val offset = cursor.coerceAtLeast(0)
        selectionStart = offset
        selectionEnd = offset
        selectionToken++
        _selectionRequest.value = EditorSelectionRequest(offset, offset, selectionToken)
    }

    /** Journal record of a table operation (S-033 FR-B4): numbers only. */
    private fun journalTableAction(
        result: OrgTable.TableResult,
        delta: Int?,
        changed: Boolean,
    ) {
        val attributes = mutableMapOf(
            "result" to if (changed) "ok" else "noop",
            "columns" to result.columns.toString(),
            "lines" to result.tableLines.toString(),
        )
        if (delta != null) attributes["delta"] = if (delta < 0) "left" else "right"
        AppLog.event(
            if (delta == null) TABLE_ALIGN_EVENT else TABLE_MOVE_COLUMN_EVENT,
            attributes = attributes,
        )
    }

    // --- M-x editor commands (S-038 §5.6, ред. M53, T-235) ------------------

    /**
     * The headline under the cursor for the M-x heading commands (FR-E3):
     * [absoluteCursorOffset] is a document LF offset (the coordinate space of
     * [onSelectionChanged] / the windowed editor), mapped to a line over the
     * **whole** buffer — never over the visible window (S-029). `null` when
     * the cursor sits before the first headline (or nothing is loaded).
     */
    fun mxHeadingLine(absoluteCursorOffset: Int): Int? {
        val loaded = _state.value as? EditorState.Loaded ?: return null
        val line = lineOfAbsoluteOffset(loaded.buffer, absoluteCursorOffset)
        return HeadingAtCursor.find(loaded.buffer, line)
    }

    /**
     * `org-todo` of the editor palette (FR-E3): cycles the TODO keyword of
     * the headline under the cursor through the **effective set of the
     * buffer** (its `#+TODO:` directive wins over [fallbackKeywords], S-021
     * FR-7 ред. M50) using the pure [TodoKeywordEdit] engine.
     *
     * The edit is ONE buffer change (dirty, one undo step, no forced save —
     * [applyMxEdit]). Returns `false` when there is no headline under the
     * cursor: the buffer stays untouched and the screen shows
     * `editor_mx_no_headline`.
     */
    fun mxCycleTodo(absoluteCursorOffset: Int, fallbackKeywords: TodoKeywordSet): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val buffer = loaded.buffer
        val line = mxHeadingLine(absoluteCursorOffset) ?: return false
        val keywords = effectiveMxKeywords(buffer, fallbackKeywords)
        val current = headlineKeyword(buffer[line], keywords)
        val result = TodoKeywordEdit.apply(
            buffer = buffer,
            target = TodoTarget(startLine = line, currentKeyword = current),
            nextKeyword = keywords.nextOf(current),
        )
        val next = (result as? TodoEditResult.Success)?.buffer ?: return false
        applyMxEdit(next, editedLine = line)
        return true
    }

    /**
     * The existing planning date of [type] on the headline at [headlineLine]
     * (FR-E3/FR-P4): initial selection of the command DatePicker and the
     * «Убрать дату» availability. Only the first line directly after the
     * headline counts when it is a planning line — the same rule as
     * [PlanningEdit]; `null` when there is no such entry.
     */
    fun mxPlanningDateAt(headlineLine: Int, type: PlanningDate.Type): LocalDate? {
        val loaded = _state.value as? EditorState.Loaded ?: return null
        val line = loaded.buffer.lines.getOrNull(headlineLine + 1) ?: return null
        if (!MX_PLANNING_LINE.containsMatchIn(line)) return null
        return PlanningDate.find(line).firstOrNull { it.type == type }?.date
    }

    /**
     * `org-schedule`/`org-deadline` of the editor palette (FR-E3): sets
     * ([date] non-null) or removes ([date] null) the planning entry of the
     * headline at [headlineLine] through the pure [PlanningEdit] engine
     * (T-208). ONE buffer change ([applyMxEdit]); `false` when the line is
     * not a headline — the buffer stays untouched.
     */
    fun mxSetPlanningAt(headlineLine: Int, type: PlanningDate.Type, date: LocalDate?): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val result = if (date != null) {
            PlanningEdit.set(loaded.buffer, headlineLine, type, date)
        } else {
            PlanningEdit.remove(loaded.buffer, headlineLine, type)
        }
        val next = (result as? PlanningEditResult.Success)?.buffer ?: return false
        applyMxEdit(next, editedLine = headlineLine, revealSparseTouched = false)
        return true
    }

    /**
     * `org-id-get-create` of the editor palette (S-009 §18 FR-ID7, T-236):
     * writes a fresh [UUID] as the `:ID:` property of the headline under the
     * cursor through the pure [PropertiesEditor] — **only when the headline
     * has no `ID` key yet**; the key is matched case-insensitively, as Emacs
     * org-entry-get (`:id:`/`:Id:` count as an existing ID; уточнение владельца
     * 2026-11-23, the FR-ID1 index rule). An existing ID is never overwritten:
     * [MxCreateIdResult.EXISTS] leaves the buffer untouched. The write is ONE
     * buffer change (dirty, one undo step, no forced save — [applyMxEdit], the
     * T-235 pattern); the narrowing range and the edit window follow the
     * inserted drawer lines. The journal records `ui.id.create`
     * (`outcome=created|exists`) — the UUID itself is NEVER logged (privacy,
     * the S-038 §9 pattern).
     */
    fun mxCreateId(absoluteCursorOffset: Int): MxCreateIdResult {
        val loaded = _state.value as? EditorState.Loaded ?: return MxCreateIdResult.NO_HEADLINE
        val buffer = loaded.buffer
        val line = mxHeadingLine(absoluteCursorOffset) ?: return MxCreateIdResult.NO_HEADLINE
        val target = mxPropertiesTarget(buffer, line)
        if (PropertiesEditor.read(buffer, target).keys.any { key ->
                key.equals(ID_PROPERTY_KEY, ignoreCase = true)
            }
        ) {
            AppLog.event("ui.id.create", attributes = mapOf("outcome" to "exists"))
            return MxCreateIdResult.EXISTS
        }
        val result = PropertiesEditor.setProperty(
            buffer,
            target,
            ID_PROPERTY_KEY,
            UUID.randomUUID().toString(),
        )
        // A failed engine result (e.g. a malformed drawer) touches nothing —
        // the same defensive fallback as mxCycleTodo (T-235).
        val next = (result as? PropertiesEditResult.Success)?.buffer
            ?: return MxCreateIdResult.NO_HEADLINE
        applyMxEdit(next, editedLine = line, revealSparseTouched = false)
        AppLog.event("ui.id.create", attributes = mapOf("outcome" to "created"))
        return MxCreateIdResult.CREATED
    }

    /**
     * Drawer range of the headline at [headlineLine] for [mxCreateId]: the
     * parser's `endLine` rule (S-004 FR-5) — up to the next headline with the
     * same or smaller level, or the buffer end. Computed over the raw buffer
     * (the M-x path does not parse the document, the T-235 pattern).
     */
    private fun mxPropertiesTarget(buffer: EditorBuffer, headlineLine: Int): PropertiesTarget {
        val level = MX_HEADLINE.find(buffer[headlineLine])?.groupValues?.get(1)?.length ?: 1
        var end = buffer.lineCount
        for (index in headlineLine + 1 until buffer.lineCount) {
            val nextLevel = MX_HEADLINE.find(buffer[index])?.groupValues?.get(1)?.length
            if (nextLevel != null && nextLevel <= level) {
                end = index
                break
            }
        }
        return PropertiesTarget(startLine = headlineLine, endLineExclusive = end)
    }

    /**
     * Generic text insertion of the editor palette (S-043 FR-12, T-255):
     * `org-time-stamp` inserts an active timestamp through this API. [text] is
     * placed at the absolute LF cursor offset [absoluteCursorOffset] (the
     * [editableText] coordinate space, the same one [mxCycleTodo] uses) as ONE
     * buffer change — dirty, one undo step, no forced save ([applyMxEdit], the
     * T-235 pattern). Works in whole-file, narrowed and windowed modes alike:
     * the edit is one range edit of the buffer ([replaceTextRange]), so bytes
     * outside the cursor are preserved — BOM and line-ending style, and the
     * separators of every other line as well.
     *
     * After the edit the cursor moves PAST the inserted text (Emacs point
     * behaviour): a [EditorSelectionRequest] is published with the new absolute
     * offset, which the field adopts in both the whole-file and windowed paths.
     * Returns `false` when there is no loaded buffer, [text] is empty, or
     * the target offset lies strictly inside hidden (fold/sparse) bytes —
     * then the hidden range is revealed first and the buffer stays
     * untouched; the retry on the revealed region applies. The undo snapshot
     * records the pre-insertion cursor (the selection is published only
     * after [applyMxEdit]).
     */
    fun mxInsertText(absoluteCursorOffset: Int, text: String): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        if (text.isEmpty()) return false
        val buffer = loaded.buffer
        var offset = absoluteCursorOffset.coerceIn(0, buffer.editableLength)
        // T-373: partial-режим — вставка за EGV невозможна (кламп к [B, E]).
        val narrowing = _narrowing.value
        val partialEnd = narrowing.endOffset
        if (narrowing.window != null && partialEnd != null) {
            val b = motionDocument(buffer).lineStartOffset(narrowing.window.startLine)
            offset = offset.coerceIn(b, partialEnd)
        }
        // T-398 round 3 (M-2): the palette write is an ordinary one — through
        // strictly hidden bytes it is revealed+rejected BEFORE any
        // source/history/dirty mutation; the retry on the revealed region
        // is an ordinary write (ADR-0027 §5, C-1).
        if (rejectHiddenReplace(offset, offset)) return false
        val next = replaceTextRange(buffer, offset, offset, text)
        if (next === buffer) return false
        val line = lineOfAbsoluteOffset(buffer, offset)
        val replLen = lfText(text).length
        val cursor = (offset + replLen).coerceAtMost(next.editableLength)
        // T-373 (паритет T-335 D-1/D-2): точный конец правки растит сужение/
        // окно на граничной вставке (delta==0 merge без `\n` — слитая строка).
        applyMxEdit(
            next,
            editedLine = line,
            editedEndLineExclusive = if (cursor > offset) {
                lineOfAbsoluteOffset(next, cursor - 1) + 1
            } else {
                0
            },
            editSpans = listOf(MxEditSpan(offset, offset, replLen)),
            insertedAtLineStart = insertsLinesAtLineStart(buffer, EditorBuffer.RangeEdit(offset, offset, text)),
        )
        selectionStart = cursor
        selectionEnd = cursor
        selectionToken++
        _selectionRequest.value = EditorSelectionRequest(cursor, cursor, selectionToken)
        return true
    }

    /**
     * Cross-buffer entry point of occur-edit (S-065 FR-5, ADR-0026 п.2/п.8,
     * T-368): applies the edited lines of `*Occur*` to THIS buffer as ONE
     * buffer change — dirty, no forced save, ONE undo record (a single editor
     * undo — the status-line ↶ / M-x `undo` — returns every line of the
     * package in one step). The caller (the occur apply) resolved the target
     * and checked the stale token; the content guard itself is the pure
     * [OccurEditApply.planApply] — a refusal is a value and leaves the buffer
     * untouched.
     *
     * The package never changes the line count (a line is replaced by a
     * single-line text), so the narrowing window and the edit window keep
     * their lines. The byte marker of the narrowing end (T-373) follows the
     * MINIMAL change of every edited line: a change before EGV shifts it, a
     * change in the hidden tail of the merged line does not.
     *
     * @return the plan ([OccurApplyPlan.Applied] once it is published), `null`
     *   — no loaded buffer (the caller resolves the target before)
     */
    fun applyOccurEdits(
        snapshotMatches: List<OccurMatch>,
        edits: Map<Int, String>,
    ): OccurApplyPlan? {
        val buffer = (_state.value as? EditorState.Loaded)?.buffer ?: return null
        val plan = OccurEditApply.planApply(
            snapshotMatches,
            edits,
            OccurApplyTargetKind.BUFFER,
            buffer,
        )
        if (plan !is OccurApplyPlan.Applied || plan.appliedLines.isEmpty()) return plan
        val document = motionDocument(buffer)
        val spans = plan.appliedLines.map { line ->
            // T-376 partial narrowing: the edit value is only the visible
            // prefix. Compare the COMPLETE old/new source lines so the hidden
            // suffix is preserved and the EGV marker shifts by the real delta.
            minimalChangeSpan(buffer.lines[line], plan.buffer.lines[line], document.lineStartOffset(line))
        }
        applyMxEdit(plan.buffer, editedLine = plan.appliedLines.first(), editSpans = spans)
        shiftPointForPackage(spans)
        // S-064: fake-курсоры клампятся к границам новой длины (паритет undo).
        clampMcToBuffer(plan.buffer)
        return plan
    }

    /**
     * Курсор, mark и mc-курсоры — абсолютные offset'ы, а пакет меняет длину
     * строк (ревью M86, находка 13): позиции ЗА правкой уезжают на её дельту,
     * позиции внутри заменённого куска — в его конец (как маркеры Emacs).
     * Смещённая выборка публикуется запросом — экран ставит курсор по
     * возвращении из `*Occur*` ([EditorSelectionRequest], путь undo/redo и M-x).
     * Span'ы — координаты СТАРОГО буфера, по строкам пакета по возрастанию.
     */
    private fun shiftPointForPackage(spans: List<MxEditSpan>) {
        fun shift(offset: Int): Int {
            var result = offset
            for (span in spans) {
                if (span.from == span.to) {
                    // Pure insertion: a position strictly AFTER the insertion
                    // point moves; AT the point it stays before the inserted
                    // text (an Emacs marker of the default insertion type).
                    if (offset > span.from) result += span.replacementLength
                    continue
                }
                when {
                    offset >= span.to -> result += span.replacementLength - (span.to - span.from)
                    // Inside the replaced piece: the END of the replacement in
                    // the NEW buffer — plus the deltas of the spans already
                    // passed (ревью M86, круг 2, N1).
                    offset > span.from ->
                        return (result - offset + span.from + span.replacementLength).coerceAtLeast(0)
                }
            }
            return result.coerceAtLeast(0)
        }

        val previousStart = selectionStart
        val previousEnd = selectionEnd
        val nextStart = shift(selectionStart)
        val nextEnd = shift(selectionEnd)
        mark = mark?.let(::shift)
        mcMasterPoint = shift(mcMasterPoint)
        mc?.let { state ->
            mc = MultiCursorState(
                state.cursors.map { FakeCursor(shift(it.point), it.mark?.let(::shift)) },
            )
        }
        lastYank = null
        selectionStart = nextStart
        selectionEnd = nextEnd
        if (nextStart != previousStart || nextEnd != previousEnd) {
            selectionToken++
            _selectionRequest.value = EditorSelectionRequest(nextStart, nextEnd, selectionToken)
        }
        if (mark != null) publishMarkState(mark, nextEnd)
    }

    /**
     * Минимальная область изменения строки (T-368): общий префикс/суффикс
     * старого и нового текста. `[from, to)` — координаты СТАРОГО буфера,
     * `replacementLength` — длина заменённого куска в НОВОЙ строке.
     */
    private fun minimalChangeSpan(old: String, new: String, lineStart: Int): MxEditSpan {
        val maxPrefix = minOf(old.length, new.length)
        var prefix = 0
        while (prefix < maxPrefix && old[prefix] == new[prefix]) prefix++
        val maxSuffix = maxPrefix - prefix
        var suffix = 0
        while (suffix < maxSuffix && old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) {
            suffix++
        }
        return MxEditSpan(
            from = lineStart + prefix,
            to = lineStart + old.length - suffix,
            replacementLength = new.length - suffix - prefix,
        )
    }

    /**
     * `org-narrow-to-subtree` of the editor palette (S-050 FR-2): narrows the
     * editor to the subtree of the headline under the cursor. The buffer is
     * NOT modified (Emacs narrowing is a view operation); [widen]/[showWholeFile]
     * returns to the whole file. `false` when there is no headline.
     *
     * Editor-only (S-066): the native target also updates [NarrowingSession], so
     * the same per-path focus survives re-entry; any sparse filter is preserved.
     */
    fun mxNarrowToSubtree(absoluteCursorOffset: Int): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val buffer = loaded.buffer
        val line = mxHeadingLine(absoluteCursorOffset) ?: return false
        val target = mxPropertiesTarget(buffer, line)
        if (target.endLineExclusive <= target.startLine) return false
        val level = MX_HEADLINE.find(buffer[line])?.groupValues?.get(1)?.length ?: return false
        val title = mxHeadlineTitle(buffer[line])
        val window = EditorWindow(target.startLine, target.endLineExclusive)
        // S-064 FR-6: изменение narrowing — выход из mc-режима.
        mcExit()
        narrowingSession.setFocus(
            relativePath,
            OutlineFocus(title = title, level = level, startLine = line),
            target.startLine until target.endLineExclusive,
        )
        _narrowing.value = EditorNarrowingState(window = window, title = title)
        applyNarrowingBounds(window)
        AppLog.event(
            "ui.editor.narrow_subtree",
            attributes = mapOf("line" to line.toString()),
        )
        return true
    }

    /**
     * `org-clock-in` of the editor palette (S-050 FR-2): starts a clock on the
     * headline under the cursor through the pure [ClockEngine] over the live
     * buffer. ONE buffer change (dirty, one undo step, no forced save).
     */
    fun mxClockIn(absoluteCursorOffset: Int): MxClockResult {
        val loaded = _state.value as? EditorState.Loaded ?: return MxClockResult.NO_HEADLINE
        val buffer = loaded.buffer
        val line = mxHeadingLine(absoluteCursorOffset) ?: return MxClockResult.NO_HEADLINE
        val target = mxPropertiesTarget(buffer, line)
        return when (
            val result = ClockEngine.clockIn(
                buffer,
                ClockTarget(target.startLine, target.endLineExclusive),
                LocalDateTime.now(),
            )
        ) {
            is ClockResult.Success -> {
                applyMxEdit(result.buffer, editedLine = line, revealSparseTouched = false)
                MxClockResult.OK
            }

            ClockResult.AlreadyClocked -> MxClockResult.ALREADY
            ClockResult.MalformedLogbook -> MxClockResult.MALFORMED
            ClockResult.HeadlineMissing -> MxClockResult.NO_HEADLINE
            ClockResult.NoActiveClock -> MxClockResult.NO_ACTIVE
        }
    }

    /**
     * `org-clock-out` of the editor palette (S-050 FR-2): closes the open clock
     * anywhere in the live buffer. ONE buffer change; no active clock leaves
     * the buffer untouched ([MxClockResult.NO_ACTIVE]).
     */
    fun mxClockOut(): MxClockResult {
        val loaded = _state.value as? EditorState.Loaded ?: return MxClockResult.NO_ACTIVE
        return when (val result = ClockEngine.clockOut(loaded.buffer, LocalDateTime.now())) {
            is ClockResult.Success -> {
                applyMxEdit(result.buffer, editedLine = 0, revealSparseTouched = false)
                MxClockResult.OK
            }

            ClockResult.NoActiveClock -> MxClockResult.NO_ACTIVE
            ClockResult.AlreadyClocked,
            ClockResult.MalformedLogbook,
            ClockResult.HeadlineMissing,
            -> MxClockResult.MALFORMED
        }
    }

    /** Headline text without leading stars, for the narrowing banner. */
    private fun mxHeadlineTitle(line: String): String =
        line.dropWhile { char -> char == '*' }.trim()

    // --- query-replace буфера (S-044 FR-R1, T-256) --------------------------

    /**
     * Starts the interactive query-replace traversal (M-x `query-replace` /
     * `query-replace-regexp`, S-044 FR-R1/FR-R3). The pattern/replacement are
     * validated by the pure [ReplaceEngine] BEFORE any text changes: an empty
     * pattern, a regex that does not compile or a replacement that does not
     * expand is [ReplaceStartResult.Invalid] (FR-R1.4, edge cases §7); no
     * matches is [ReplaceStartResult.NoMatches]. On success the first match
     * from [absoluteCursorOffset] (the dirty buffer text, FR-R1.5) is
     * published and the window/cursor jump to its line (the T-254 pattern);
     * when nothing matches at/after the cursor the traversal wraps to the
     * region start with the «wrapped» mark (FR-R1.1).
     *
     * Narrowing (FR-R1.6, semantics fixed by T-256): the corpus is the
     * narrowed slice (like the T-254 find corpus), the cursor is clamped to
     * it and the wrap stays inside it; replacements write absolute ranges of
     * the WHOLE buffer, bytes outside the match stay untouched.
     */
    fun startQueryReplace(
        pattern: String,
        replacement: String,
        regexMode: Boolean,
        absoluteCursorOffset: Int,
    ): ReplaceStartResult {
        val loaded = _state.value as? EditorState.Loaded ?: return ReplaceStartResult.NoMatches
        val (corpus, origin) = replaceCorpus(loaded.buffer)
        when (val scan = ReplaceEngine.scan(corpus, pattern, replacement, regexMode)) {
            is ReplaceEngine.Scan.Invalid ->
                return ReplaceStartResult.Invalid(scan.reason, scan.message)
            is ReplaceEngine.Scan.Found ->
                if (scan.matches.isEmpty()) return ReplaceStartResult.NoMatches
        }
        val cursor = absoluteCursorOffset.coerceIn(origin, origin + corpus.length)
        val session = ReplaceSession(
            pattern = pattern,
            replacement = replacement,
            regexMode = regexMode,
            searchFrom = cursor,
            wrapped = false,
            wrapLimit = cursor,
            replacedCount = 0,
        )
        replaceSession = session
        val first = locateReplaceMatch(session, loaded.buffer)
        if (first == null) {
            finishReplaceSession()
            return ReplaceStartResult.NoMatches
        }
        publishReplaceSession(session, first)
        applyJump(loaded.buffer, first.line)
        AppLog.event(
            "ui.editor.replace_start",
            attributes = mapOf("regex" to regexMode.toString()),
        )
        return ReplaceStartResult.Started
    }

    /**
     * «Заменить» (y): replaces the current match as ONE buffer change — one
     * undo step, no forced save ([applyMxEdit], the T-235 pattern) — and
     * advances to the next match (wrap included). A replacement identical to
     * the matched text is a no-op: no undo step, no count, but the traversal
     * still advances past it. The traversal ends when no match remains.
     */
    fun confirmReplace() {
        val session = replaceSession ?: return
        val loaded = _state.value as? EditorState.Loaded ?: return
        val current = locateReplaceMatch(session, loaded.buffer)
        if (current == null) {
            finishReplaceSession()
            return
        }
        if (!applyReplacement(session, loaded.buffer, current)) return
        AppLog.event(
            "ui.editor.replace_confirm",
            attributes = mapOf("replaced" to session.replacedCount.toString()),
        )
        advanceReplaceSession(session)
    }

    /** «Пропустить» (n): advances past the current match without an edit. */
    fun skipReplace() {
        val session = replaceSession ?: return
        val loaded = _state.value as? EditorState.Loaded ?: return
        val current = locateReplaceMatch(session, loaded.buffer)
        if (current == null) {
            finishReplaceSession()
            return
        }
        session.searchFrom = current.absoluteEnd
        AppLog.event("ui.editor.replace_skip")
        advanceReplaceSession(session)
    }

    /**
     * «Все» (!): replaces the current and every remaining match (wrap
     * included) without further confirmations — a SERIES of one-edit undo
     * steps (FR-R1.3), then ends the session. Each step re-scans the current
     * text, so a replacement that contains the pattern never loops (the
     * search resumes PAST the inserted text).
     */
    fun replaceAll() {
        val session = replaceSession ?: return
        var rejected = false
        while (true) {
            val loaded = _state.value as? EditorState.Loaded ?: break
            val current = locateReplaceMatch(session, loaded.buffer) ?: break
            if (!applyReplacement(session, loaded.buffer, current)) {
                rejected = true
                break
            }
        }
        AppLog.event(
            "ui.editor.replace_all",
            attributes = mapOf("replaced" to session.replacedCount.toString()),
        )
        // A hidden match is revealed, not skipped in an infinite scan loop.
        if (!rejected) finishReplaceSession()
    }

    /** «Стоп» (q): ends the session; applied replacements stay (FR-R2.4 pattern). */
    fun stopReplace() {
        val session = replaceSession ?: return
        AppLog.event(
            "ui.editor.replace_stop",
            attributes = mapOf("replaced" to session.replacedCount.toString()),
        )
        finishReplaceSession()
    }

    /**
     * Re-derives the current match after an external buffer change (typing /
     * undo while the panel is open — the dirty text is the source, FR-R1.5).
     * Never edits and never moves the window; the screen calls it keyed by
     * the buffer instance. An exhausted traversal ends the session.
     */
    fun refreshReplace() {
        val session = replaceSession ?: return
        val loaded = _state.value as? EditorState.Loaded ?: return
        val current = locateReplaceMatch(session, loaded.buffer)
        if (current == null) {
            finishReplaceSession()
            return
        }
        publishReplaceSession(session, current)
    }

    /** Hides the one-shot «Заменено: N» banner. */
    fun dismissReplaceDone() {
        _replaceDone.value = null
    }

    /**
     * Corpus of the traversal: the narrowed slice when narrowed (FR-R1.6),
     * else the whole dirty text — with the absolute LF offset of its start
     * (the find-corpus pattern of T-254). An invalid narrowing range falls
     * back to the whole file (the screen/VM re-validation rule).
     */
    private fun replaceCorpus(buffer: EditorBuffer): Pair<String, Int> {
        val narrowing = _narrowing.value
        val window = narrowing.window?.takeIf { it.endExclusive <= buffer.lineCount }
        if (window != null) {
            var origin = 0
            for (index in 0 until window.startLine) origin += buffer[index].length + 1
            val raw = buffer.windowText(window)
            // T-373 D2 (ревью): корпус клипается до EGV — скрытый хвост слитой
            // строки не ищется и не правится (паритет view-корпуса поиска).
            val end = narrowing.endOffset
            val corpus = if (end == null) raw else raw.substring(0, (end - origin).coerceIn(0, raw.length))
            return corpus to origin
        }
        return buffer.editableText() to 0
    }

    /**
     * Locates the current match of [session] over the CURRENT buffer text:
     * the first match at/after `searchFrom`, bounded by `wrapLimit` once
     * wrapped; when the forward phase finds nothing the traversal wraps ONCE
     * to the region start (FR-R1.1) and only matches BEFORE the original
     * cursor position remain eligible. The limit follows post-wrap edits by
     * their length delta ([applyReplacement]). `null` — traversal exhausted
     * (or a defensive mid-session scan error: the text stays untouched).
     */
    private fun locateReplaceMatch(
        session: ReplaceSession,
        buffer: EditorBuffer,
    ): LocatedReplaceMatch? {
        val (corpus, origin) = replaceCorpus(buffer)
        val scan = ReplaceEngine.scan(corpus, session.pattern, session.replacement, session.regexMode)
        val matches = (scan as? ReplaceEngine.Scan.Found)?.matches ?: return null
        val fromLocal = (session.searchFrom - origin).coerceAtLeast(0)
        val limitLocal =
            if (session.wrapped) (session.wrapLimit - origin).coerceAtLeast(0) else Int.MAX_VALUE
        var pick = ReplaceEngine.firstFrom(matches, fromLocal, limitLocal)
        if (pick == null && !session.wrapped) {
            session.wrapped = true
            session.searchFrom = origin
            pick = ReplaceEngine.firstFrom(matches, 0, (session.wrapLimit - origin).coerceAtLeast(0))
        }
        val match = pick ?: return null
        val start = origin + match.start
        return LocatedReplaceMatch(
            absoluteStart = start,
            absoluteEnd = origin + match.end,
            line = lineOfAbsoluteOffset(buffer, start),
            replacement = match.replacement,
        )
    }

    /**
     * Writes ONE replacement as an absolute range edit of the whole LF text
     * ([applyMxEdit] — one undo step, dirty, no forced save; the mxInsertText
     * pattern of T-255), then moves the traversal past the inserted text.
     * The undo snapshot records the pre-edit cursor (the selection/window
     * jump is published only afterwards, by [advanceReplaceSession]).
     */
    private fun applyReplacement(
        session: ReplaceSession,
        buffer: EditorBuffer,
        match: LocatedReplaceMatch,
    ): Boolean {
        val total = buffer.editableLength
        var start = match.absoluteStart.coerceIn(0, total)
        var end = match.absoluteEnd.coerceIn(start, total)
        // T-373 D2 (ревью): кламп входов к [B,E] в partial-режиме (defense in
        // depth поверх клипнутого корпуса; контракт п.1).
        val narrowing = _narrowing.value
        val partialEnd = narrowing.endOffset
        if (narrowing.window != null && partialEnd != null) {
            val b = motionDocument(buffer).lineStartOffset(narrowing.window.startLine)
            start = start.coerceIn(b, partialEnd)
            end = end.coerceIn(start, partialEnd)
        }
        if (rejectHiddenReplace(start, end)) return false
        val next = replaceTextRange(buffer, start, end, match.replacement)
        val replLen = lfText(match.replacement).length
        val delta = replLen - (end - start)
        if (next !== buffer) {
            applyMxEdit(
                next,
                editedLine = match.line,
                editSpans = listOf(MxEditSpan(start, end, replLen)),
            )
            session.replacedCount++
        }
        session.searchFrom = start + replLen
        if (session.wrapped) session.wrapLimit += delta
        return true
    }

    /** Publishes the next match and jumps the window/cursor to its line. */
    private fun advanceReplaceSession(session: ReplaceSession) {
        val loaded = _state.value as? EditorState.Loaded
        if (loaded == null) {
            finishReplaceSession()
            return
        }
        val next = locateReplaceMatch(session, loaded.buffer)
        if (next == null) {
            finishReplaceSession()
            return
        }
        publishReplaceSession(session, next)
        applyJump(loaded.buffer, next.line)
    }

    private fun publishReplaceSession(session: ReplaceSession, match: LocatedReplaceMatch) {
        _replaceState.value = ReplaceSessionState(
            regexMode = session.regexMode,
            pattern = session.pattern,
            replacement = session.replacement,
            match = ReplaceCurrentMatch(match.absoluteStart, match.absoluteEnd, match.line),
            wrapped = session.wrapped,
            replacedCount = session.replacedCount,
        )
    }

    /** Ends the session and reports the count (the one-shot done banner). */
    private fun finishReplaceSession() {
        val session = replaceSession ?: return
        replaceSession = null
        _replaceState.value = null
        replaceDoneToken++
        _replaceDone.value = ReplaceDoneEvent(session.replacedCount, replaceDoneToken)
    }

    /**
     * `true` when [edit] of [buffer] inserts whole lines before the first
     * byte of its line (T-388): the content of that line moves down intact,
     * a fold on it moves along instead of being revealed. The motion
     * document of the current buffer is cached, so this is O(1).
     */
    private fun insertsLinesAtLineStart(buffer: EditorBuffer, edit: EditorBuffer.RangeEdit): Boolean {
        if (edit.start != edit.end || !edit.replacement.endsWith("\n")) return false
        return motionDocument(buffer).lineStartOffset(lineOfAbsoluteOffset(buffer, edit.start)) == edit.start
    }

    /**
     * Applies an M-x command edit as ONE buffer change (FR-E3): the same
     * history pattern as [onTextChanged]/[applyTableAction] — the snapshot
     * the user saw, one new history entry, redo dropped, window stacks
     * trimmed. Dirty follows the content; saving is NOT forced (the user
     * saves via the top bar or `save-buffer`). A no-op result (the engine
     * returned the same instance) touches nothing.
     *
     * [editedLine] is the headline the command targeted: the narrowing range
     * and the edit window follow inserted/deleted lines around it, so a
     * planning line added inside the focused subtree stays visible.
     *
     * [editedEndLineExclusive] (T-335) — exclusive NEW-buffer line past the
     * last line the edit touched (`0` — unknown, callers without the exact
     * span): an insertion at the narrowing/window END boundary grows the
     * range at least to it, so the tail of a multi-line insert (its last row
     * merging with the next file line) is never left invisible.
     *
     * [editSpans] (T-373) — точные span'ы правки в координатах СТАРОГО буфера
     * (передают replaceRange/mxInsertText/applyReplacement — один span;
     * occur-edit T-368 — по одному минимальному span на строку пакета): после
     * построчного сдвига двигают байтовый маркер конца сужения (EGV); вставка
     * без `\n` на point-max создаёт partial-режим — следующая задача за EGV
     * не видна.
     */
    private fun applyMxEdit(
        next: EditorBuffer,
        editedLine: Int,
        editedEndLineExclusive: Int = 0,
        editSpans: List<MxEditSpan> = emptyList(),
        /**
         * T-388: the NEW-buffer lines the edit touched, for the folding
         * bookkeeping only — from a caller that knows them better than the
         * narrowing needs ([onProjectionEdit] passes `0` above for a
         * deletion); `null` — derive them from the arguments above.
         */
        foldingTouch: Pair<Int, Int>? = null,
        /** T-388: the edit inserts whole lines before the first byte of its line. */
        insertedAtLineStart: Boolean = false,
        /** Whether NEW lines inserted by the command become visible in sparse. */
        revealSparseTouched: Boolean = true,
        /** Cut/move replace this generic edit by exact content-aware subtree remapping. */
        updateSparseLineEdit: Boolean = true,
    ) {
        val loaded = _state.value as? EditorState.Loaded ?: return
        if (next === loaded.buffer) return
        val oldBuffer = loaded.buffer
        val prevNarrowing = _narrowing.value
        val oldLineCount = loaded.buffer.lineCount
        val previousSnapshot = currentSnapshot()
        undoWindows.addLast(previousSnapshot)
        redoWindows.clear()
        val currentHistory = history ?: EditHistory(loaded.buffer).also { history = it }
        val updated = currentHistory.record(next)
        trimWindowHistory()
        publishEdited(updated)
        // T-388 (S-066 FR-15): anchors follow the edit immediately (typing
        // never waits for the parser), the debounced parse then validates.
        val touched: MxLineTouch? = when {
            // A package of edits (occur-edit): only the parse can place the lines.
            editSpans.size > 1 -> null
            // A single exact span needs no document scan, including keystrokes.
            editSpans.size == 1 -> lineTouchForSpan(oldBuffer, updated, editSpans.single())
            // Projection typing publishes its own span; do not add a document
            // scan to the keystroke path. Its existing legacy span is retained.
            foldingTouch != null -> MxLineTouch(foldingTouch, foldingTouch)
            editedEndLineExclusive > 0 -> MxLineTouch(
                editedLine to editedEndLineExclusive,
                lineTouchFromTextDiff(oldBuffer, updated).previous,
            )
            // The line count stayed: an in-line edit of the target line.
            updated.lineCount == oldLineCount -> {
                val span = editedLine to (editedLine + 1)
                MxLineTouch(span, span)
            }
            // Property/planning/ID/clock edits know the target, but not the
            // exact inserted span. Recover OLD and NEW instead of comparing
            // old anchors with a widened NEW range.
            else -> lineTouchFromTextDiff(oldBuffer, updated)
        }
        if (touched != null) {
            folding.onLineEdit(
                oldLineCount,
                updated.lineCount,
                touched.current.first,
                touched.current.second,
                insertedAtLineStart,
                oldEditedEndLineExclusive = touched.previous.second,
            )
            if (updateSparseLineEdit) {
                sparse.onLineEdit(
                    oldLineCount,
                    updated.lineCount,
                    touched.current.first,
                    touched.current.second,
                    insertedAtLineStart,
                    oldEditedEndLineExclusive = touched.previous.second,
                    revealTouched = revealSparseTouched,
                )
            }
        }
        scheduleOrgAnchorRefresh(updated)

        val delta = updated.lineCount - oldLineCount
        shiftNarrowingForMxEdit(editedLine, delta, editedEndLineExclusive, updated.lineCount)
        // T-373: байтовый маркер конца сужения (EGV) — после построчного сдвига.
        shiftNarrowingEndForMxEdit(prevNarrowing, oldBuffer, updated, editSpans, editedLine)
        revalidateWindow(updated)
        windowDocument?.update(updated)
        windowController?.let { controller ->
            controller.onDocumentChanged(oldLineCount, updated.lineCount)
            controller.setOuterBounds(_narrowing.value.window)
            // Keep the visible window covering the edit: a line inserted
            // inside it must not push the window's tail out of view, and an
            // insertion at the window END boundary (T-335, `M->` + `C-y`)
            // belongs to the window like Emacs point-max in a narrowed
            // buffer — the window grows to show the inserted lines,
            // including a `delta == 0` single-line merge (D-1).
            val window = currentEditWindow
            if (window != null &&
                (delta != 0 || editedEndLineExclusive > window.endExclusive) &&
                editedLine >= window.startLine && editedLine <= window.endExclusive
            ) {
                val end = maxOf(window.endExclusive + delta, editedEndLineExclusive)
                    .coerceIn(window.startLine + 1, updated.lineCount)
                controller.setWindow(EditorWindow(window.startLine, end))
            }
            currentEditWindow = controller.window
            publishWindow()
        }
        publishHistory()
        if (_saveState.value !is EditorSaveState.Saving) {
            _saveState.value = EditorSaveState.Idle
        }
    }

    /** NEW-buffer line span of a half-open text edit; a trailing LF does not touch the next line. */
    private fun lineTouchForOffsets(buffer: EditorBuffer, start: Int, end: Int): Pair<Int, Int> {
        val text = buffer.editableTextView()
        val safeStart = start.coerceIn(0, text.length)
        val safeEnd = end.coerceIn(safeStart, text.length)
        val first = buffer.lineOfOffset(safeStart)
        val after = if (safeEnd > safeStart && safeEnd > 0 && text[safeEnd - 1] == '\n') {
            buffer.lineOfOffset(safeEnd)
        } else {
            buffer.lineOfOffset(safeEnd) + 1
        }
        return first to maxOf(first + 1, after)
    }

    /** The same edit in OLD anchors/lines and in the NEW buffer coordinates. */
    private data class MxLineTouch(val current: Pair<Int, Int>, val previous: Pair<Int, Int>)

    /**
     * Recovers the exact contiguous edit of property/planning/ID/clock commands
     * when they do not publish an MxEditSpan. The target headline is NOT the
     * first touched line: a drawer inserted after it must leave its fold intact.
     * An insertion has an EMPTY old span; using the widened NEW span against old
     * anchors would incorrectly reveal a child that only shifted downwards.
     */
    private fun lineTouchFromTextDiff(old: EditorBuffer, new: EditorBuffer): MxLineTouch {
        val oldText = old.editableTextView()
        val newText = new.editableTextView()
        var prefix = 0
        val commonLimit = minOf(oldText.length, newText.length)
        while (prefix < commonLimit && oldText[prefix] == newText[prefix]) prefix++
        var suffix = 0
        val suffixLimit = commonLimit - prefix
        while (
            suffix < suffixLimit &&
            oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]
        ) {
            suffix++
        }
        val oldEnd = oldText.length - suffix
        val previous = if (oldEnd == prefix) {
            val line = old.lineOfOffset(prefix)
            line to line
        } else {
            lineTouchForOffsets(old, prefix, oldEnd)
        }
        return MxLineTouch(lineTouchForOffsets(new, prefix, newText.length - suffix), previous)
    }

    private fun lineTouchForSpan(old: EditorBuffer, new: EditorBuffer, span: MxEditSpan): MxLineTouch {
        val previous = if (span.from == span.to) {
            val line = old.lineOfOffset(span.from)
            line to line
        } else {
            lineTouchForOffsets(old, span.from, span.to)
        }
        return MxLineTouch(
            lineTouchForOffsets(new, span.from, span.from + span.replacementLength),
            previous,
        )
    }

    /**
     * Moves the narrowing bounds with an M-x edit (FR-E3): a line inserted
     * or deleted inside the focused subtree grows/shrinks its end; an edit
     * above the range shifts both bounds. The headline under the cursor is
     * always inside the range when narrowed (the range starts at a
     * headline), the first branch is defensive.
     *
     * T-335: an insertion exactly at the END boundary (cursor after the last
     * line, Emacs `M->` + `C-y`) belongs to the narrowing — markers BEGV/EGV
     * of a narrowed buffer keep the accessible region covering text inserted
     * at point-max. The end grows by [delta] and at least to
     * [editedEndLineExclusive] (the exclusive end of the last line the edit
     * TOUCHED — a single-line insert merging with the next file line is
     * visible at `delta == 0` too, D-1). Deletions at the boundary touch
     * content outside the range and do not move it.
     */
    private fun shiftNarrowingForMxEdit(
        editedLine: Int,
        delta: Int,
        editedEndLineExclusive: Int,
        lineCount: Int,
    ) {
        // D-1: `delta == 0` alone must not return — a single-line insert at
        // the boundary (text merging into the next file line) still has to
        // grow the range when the caller passed the exact end.
        if (delta == 0 && editedEndLineExclusive <= 0) return
        val current = _narrowing.value.window ?: return
        val moved = when {
            editedLine < current.startLine ->
                EditorWindow(current.startLine + delta, current.endExclusive + delta)
            editedLine < current.endExclusive ->
                EditorWindow(
                    current.startLine,
                    // N-1 (ревью круга 2): замена, заканчивающаяся на границе
                    // конца (M-y после вставки с `\n`, C-y с регионом до
                    // point-max), оставляла слипшийся хвост за end + delta —
                    // диапазон следует правке до последней тронутой строки
                    // (симметрично граничной ветке и окну); для чистых
                    // вставок/удалений editedEnd ≤ end + delta (no-op).
                    maxOf(current.endExclusive + delta, editedEndLineExclusive)
                        .coerceAtLeast(current.startLine + 1),
                )
            editedLine == current.endExclusive &&
                (delta > 0 || editedEndLineExclusive > current.endExclusive) ->
                EditorWindow(
                    current.startLine,
                    maxOf(current.endExclusive + delta, editedEndLineExclusive)
                        .coerceIn(current.startLine + 1, lineCount),
                )
            else -> return
        }
        _narrowing.value = _narrowing.value.copy(window = moved)
    }

    // --- T-373: байтовый конец сужения (Emacs EGV, S-017 FR-4 amend) --------
    //
    // Два режима: endOffset == null — канонический построчный конец, ВСЕ
    // прежние пути байт-в-байт прежние; endOffset != null — partial-режим
    // (вставка без `\n` на point-max слилась со следующей строкой файла):
    // доступная область кончается ВНУТРИ последней строки окна, невидимый
    // хвост живёт в буфере и виден после widen. Координаты — абсолютные
    // LF-offset'ы editableText() (паритет point/RangeEdit, ADR-0025).

    /** Точный span правки в координатах СТАРОГО буфера (T-373): [from,to) → repl LF-длины. */
    private data class MxEditSpan(val from: Int, val to: Int, val replacementLength: Int)

    /** LF-нормализованный текст (`\r\n`/`\r` → `\n`, семантика EditorBuffer). */
    private fun lfText(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n')

    /** Эффективный доступный конец E сужения в координатах [buffer]. */
    private fun narrowingEnd(buffer: EditorBuffer, narrowing: EditorNarrowingState): Int {
        val document = motionDocument(buffer)
        val window = narrowing.window ?: return document.documentLength()
        return narrowing.endOffset ?: document.lineStartOffset(window.endExclusive)
    }

    /**
     * Канонизация доступного конца [end] (координаты НОВОГО буфера) при
     * старте сужения [startLine]: E на начале строки k → построчный конец
     * (window = (start, k), endOffset = null); E внутри строки k → partial
     * (window = (start, k+1), endOffset = E); E == длина документа →
     * построчный конец до EOF. Инвариант partial соблюдается конструктивно.
     */
    private fun canonicalizeNarrowingEnd(buffer: EditorBuffer, startLine: Int, end: Int) {
        val current = _narrowing.value
        val document = motionDocument(buffer)
        val docLen = document.documentLength()
        val e = end.coerceIn(document.lineStartOffset(startLine), docLen)
        if (e == docLen) {
            _narrowing.value = current.copy(
                window = EditorWindow(startLine, buffer.lineCount),
                endOffset = null,
            )
            return
        }
        val line = document.lineOfOffset(e)
        _narrowing.value = if (e == document.lineStartOffset(line)) {
            // T-373 D1 (ревью): E′ == B в partial-режиме — доступная область
            // ПУСТА (Emacs BEGV==EGV): окно (start, start), хвост не раскрывается.
            // Null-режим сохраняет прежнюю конвенцию ≥1 строки.
            val endExclusive = if (line == startLine && current.endOffset != null) {
                startLine
            } else {
                maxOf(line, startLine + 1)
            }
            current.copy(
                window = EditorWindow(startLine, endExclusive),
                endOffset = null,
            )
        } else {
            current.copy(
                window = EditorWindow(startLine, line + 1),
                endOffset = e,
            )
        }
    }

    /**
     * Сдвиг маркера EGV одной правкой (Emacs insertion-type t): правка целиком
     * до E (включая замену, кончающуюся в E, и чистую вставку в E) двигает E
     * на байтовую дельту; правка после E не трогает; пересечение E —
     * defensive конец вставки (входы partial-режима клампятся, не пересекают).
     */
    private fun shiftMarkerForEdit(e: Int, from: Int, to: Int, replLen: Int): Int = when {
        to <= e -> e + replLen - (to - from)
        from >= e -> e
        else -> from + replLen
    }

    /**
     * Сдвиг маркера EGV несколькими непересекающимися правками пакета
     * occur-edit (T-368; паритет fold [shiftNarrowingEndForMc]): правки до E
     * складывают свои дельты, правки после E маркер не трогают, пересечение E —
     * defensive конец заменённой области.
     */
    private fun shiftMarkerForSpans(oldEnd: Int, spans: List<MxEditSpan>): Int {
        var acc = 0
        for (span in spans.sortedBy { it.from }) {
            when {
                span.to <= oldEnd -> acc += span.replacementLength - (span.to - span.from)
                span.from >= oldEnd -> Unit
                else -> return span.from + span.replacementLength + acc
            }
        }
        return oldEnd + acc
    }

    /**
     * Поддержание endOffset после M-x/yank-правки (T-373). Вызывается ПОСЛЕ
     * построчного [shiftNarrowingForMxEdit]. Null-режим без точного span не
     * трогаем (нулевое изменение поведения); partial создаётся ТОЛЬКО точным
     * span граничной вставки (канонизация даёт non-null лишь когда E внутри
     * строки). Без span (headline-команды) маркер сдвигается байтовой дельтой
     * для правок до слитой строки и внутристрочных правок самой слитой строки
     * (D5 амандмент: слитая строка может начинаться с `*` — yank заголовка
     * без `\n`; keyword/planning правят видимый префикс ДО E); вставка/удаление
     * строк вокруг слитой строки и правки после неё E не двигают.
     *
     * Несколько span (пакет occur-edit, T-368) — непересекающиеся правки в
     * координатах СТАРОГО буфера: маркер складывает дельты правок до E и не
     * замечает правки после E ([shiftMarkerForSpans]).
     */
    private fun shiftNarrowingEndForMxEdit(
        prev: EditorNarrowingState,
        old: EditorBuffer,
        new: EditorBuffer,
        spans: List<MxEditSpan>,
        editedLine: Int,
    ) {
        val prevWindow = prev.window ?: return
        if (spans.isEmpty() && prev.endOffset == null) return
        val oldEnd = narrowingEnd(old, prev)
        val newEnd = if (spans.isNotEmpty()) {
            if (spans.size == 1) {
                val span = spans[0]
                shiftMarkerForEdit(oldEnd, span.from, span.to, span.replacementLength)
            } else {
                shiftMarkerForSpans(oldEnd, spans)
            }
        } else {
            val deltaBytes =
                MultiCursorState.editableLength(new) - MultiCursorState.editableLength(old)
            // T-373 D5 (ревью, амандмент контракта): слитая строка МОЖЕТ
            // начинаться с `*` (yank заголовка без `\n`) — headline-команды
            // таргетируют её. Внутристрочная правка (delta строк == 0) меняет
            // видимый префикс ДО E — сдвигаем E; вставка/удаление строк вокруг
            // слитой строки — контент после E, не сдвигаем.
            val deltaLines = new.lineCount - old.lineCount
            when {
                editedLine < prevWindow.endExclusive - 1 -> oldEnd + deltaBytes
                editedLine == prevWindow.endExclusive - 1 && deltaLines == 0 -> oldEnd + deltaBytes
                else -> oldEnd
            }
        }
        val shifted = _narrowing.value.window ?: return
        val cap = motionDocument(new).lineStartOffset(shifted.endExclusive)
        canonicalizeNarrowingEnd(new, shifted.startLine, minOf(newEnd, cap))
    }

    /**
     * T-373: маркер EGV сквозь mc fan-out (S-064). Fold по сортированным
     * правкам в координатах СТАРОГО буфера против oldE: правки до/на E
     * накапливают байтовую дельту, правки после E не трогают, пересечение —
     * defensive конец вставки. Partial-режим канонизируется всегда; null-
     * режим создаёт partial ТОЛЬКО граничной вставкой в oldE без
     * завершающего `\n` (паритет T-335 D-1 / yank).
     */
    private fun shiftNarrowingEndForMc(
        prev: EditorNarrowingState,
        old: EditorBuffer,
        new: EditorBuffer,
        edits: List<EditorBuffer.RangeEdit>,
    ) {
        prev.window ?: return
        val oldE = narrowingEnd(old, prev)
        // T-373 D6 (ревью): partial создаётся не только чистой вставкой в E,
        // но и заменой региона, кончающейся на E, без завершающего `\n`
        // (FR-4 amend T-335 N-1: C-y с регионом до point-max, M-y).
        val boundaryEdit = edits.any { edit ->
            edit.end == oldE && edit.replacement.isNotEmpty() &&
                !lfText(edit.replacement).endsWith("\n")
        }
        if (prev.endOffset == null && !boundaryEdit) return
        var acc = 0
        var crossed: Int? = null
        for (edit in edits.sortedBy { it.start }) {
            val replLen = lfText(edit.replacement).length
            when {
                edit.end <= oldE -> acc += replLen - (edit.end - edit.start)
                edit.start >= oldE -> Unit
                else -> {
                    crossed = edit.start + replLen + acc
                    break
                }
            }
        }
        val newE = crossed ?: (oldE + acc)
        val shifted = _narrowing.value.window ?: return
        val cap = motionDocument(new).lineStartOffset(shifted.endExclusive)
        canonicalizeNarrowingEnd(new, shifted.startLine, minOf(newE, cap))
    }

    /**
     * Document line of an absolute LF [offset]. The editor's offset space is
     * LF-normalized ([EditorBuffer.editableText], [BufferWindowDocument]):
     * every line occupies `length + 1` characters regardless of the original
     * CRLF/LF separators. A binary search of the buffer (T-393): it runs twice
     * per keystroke ([onProjectionEdit]) and must not walk the document.
     */
    private fun lineOfAbsoluteOffset(buffer: EditorBuffer, offset: Int): Int = buffer.lineOfOffset(offset)

    /** Effective TODO set of the buffer: its first `#+TODO:` wins (T-232). */
    private fun effectiveMxKeywords(buffer: EditorBuffer, fallback: TodoKeywordSet): TodoKeywordSet {
        for (index in 0 until buffer.lineCount) {
            val set = OrgTodoKeywords.keywordSetFromLine(buffer[index])
            if (set != null) return set
        }
        return fallback
    }

    /**
     * The keyword token of a headline line when the effective set knows it
     * (case-insensitive), else `null` — the `currentKeyword` of [TodoTarget].
     * A title word is never mistaken for a keyword (`TODOLIST` ≠ `TODO`).
     */
    private fun headlineKeyword(line: String, keywords: TodoKeywordSet): String? {
        val starsEnd = line.indexOfFirst { char -> char != '*' }
        if (starsEnd <= 0) return null
        val rest = line.substring(starsEnd).trimStart()
        val token = rest.takeWhile { char -> !char.isWhitespace() }
        return if (keywords.contains(token)) token else null
    }

    /** Maps a window-local LF offset to a document offset (windowed mode). */
    fun toAbsoluteOffset(localOffset: Int): Int? =
        windowController?.takeIf { currentEditWindow != null }?.toAbsoluteOffset(localOffset)

    /** Maps a document LF offset to a window-local offset (windowed mode). */
    fun toLocalOffset(absoluteOffset: Int): Int? =
        windowController?.takeIf { currentEditWindow != null }?.toLocalOffset(absoluteOffset)

    /**
     * The text field reports its selection (absolute LF offsets) after every
     * change; it is stored in the undo snapshot and used to bring the cursor
     * into view, shifting the window when it reaches the edge (ADR-0020 §4).
     */
    fun onSelectionChanged(start: Int, end: Int) {
        // User-driven selection (typing/taps/arrows) resets the Emacs goal
        // column (S-047 FR-1a); movePoint publishes without this path.
        goalColumn = null
        // S-059 FR-2: тап/набор/стрелки снимают mark (Emacs deactivate-mark).
        // Собственные публикации VM сюда не заходят — они идут мимо экрана.
        val hadRegion = mark != null || lastYank != null
        if (hadRegion) {
            mark = null
            lastYank = null
        }
        selectionStart = start.coerceAtLeast(0)
        selectionEnd = end.coerceAtLeast(0)
        // S-064 FR-6: тап двигает master-point (fake-курсоры живут, mark снят
        // выше); цикл M-y обрывается любой пользовательской выборкой.
        if (mc != null) {
            // m-7 (ревью M85): cursor-сторона выборки — selection.start поля
            // (паритет mcPoint()/absoluteCursorOffset экрана); selectionEnd —
            // anchor, для backward-выделения это мин-сторона, не point.
            mcMasterPoint = selectionStart
            mcLastYankLength = null
            mcPublish(mc!!.cursors)
        }
        // S-059: состояние региона следует за выделением пользователя (тач-
        // выделение — законный источник `M-w`), регион из mark снят.
        if (hadRegion || _markState.value.start != selectionStart ||
            _markState.value.endExclusive != selectionEnd
        ) {
            publishMarkState(null, maxOf(selectionStart, selectionEnd))
        }
        val controller = windowController ?: return
        if (currentEditWindow == null) return
        val line = windowDocument?.lineOfOffset(maxOf(selectionStart, selectionEnd)) ?: return
        controller.ensureVisible(EditorWindow(line, line))
        currentEditWindow = controller.window
        publishWindow()
    }

    /**
     * Executes an Emacs point-motion command in **document coordinates**
     * (S-047 FR-4, T-267). [absoluteOffset] is the screen's current point
     * (`absoluteCursorOffset()`); [viewportLines] is the real viewport height
     * in lines (page commands move by `viewportLines - 2`, Emacs
     * `next-screen-context-lines` = 2); [source] is the journal attribute
     * (`hardware`).
     *
     * The buffer is never touched: no history, no dirty change, no save-state
     * transition (FR-4b). The window follows the point through the existing
     * [EditWindowController.ensureVisible] path; the cursor is published via
     * the existing selection-request mechanism in BOTH modes (the whole-file
     * path follows [applyJump]). Narrowing bounds clamp every command (FR-4c).
     *
     * @return целевой абсолютный LF-offset (`null` — буфер не Loaded); экран
     *   применяет selection СИНХРОННО (T-272: гонка IME-эха после commit).
     */
    fun movePoint(
        command: EmacsMotion.Command,
        absoluteOffset: Int,
        viewportLines: Int,
        source: String,
    ): Int? {
        val loaded = _state.value as? EditorState.Loaded ?: return null
        val buffer = loaded.buffer
        val document = motionDocument(buffer)
        val narrowingState = _narrowing.value
        val narrowing = narrowingState.window
        val pointMin = if (narrowing == null) 0 else document.lineStartOffset(narrowing.startLine)
        // T-373: pointMax = EGV — в partial-режиме внутри последней строки
        // (EmacsMotion клампится им конструктивно, C-e/C-n → EGV).
        val pointMax = narrowingEnd(buffer, narrowingState)
        val motion = EmacsMotion.move(
            document = document,
            offset = absoluteOffset,
            command = command,
            pointMin = pointMin,
            pointMax = pointMax,
            goalColumn = goalColumn,
            pageLines = maxOf(1, viewportLines - 2),
        )
        goalColumn = motion.goalColumn
        val target = motion.offset
        publishPoint(target, source, command.logName)
        return target
    }

    /**
     * Publishes an externally computed point (S-047 T-273: visual-line C-n/C-p
     * computed by the screen from its [TextLayoutResult]): window follow,
     * selection request and journal — same tail as [movePoint]. The logical
     * goal column resets (the screen keeps its own visual goal).
     *
     * @return the clamped target, or `null` when no buffer is loaded.
     */
    fun movePointTo(currentAbsolute: Int, target: Int, source: String, logName: String): Int? {
        val loaded = _state.value as? EditorState.Loaded ?: return null
        val document = motionDocument(loaded.buffer)
        val narrowingState = _narrowing.value
        val narrowing = narrowingState.window
        val pointMin = if (narrowing == null) 0 else document.lineStartOffset(narrowing.startLine)
        // T-373: pointMax = EGV (partial-режим — внутри последней строки).
        val pointMax = narrowingEnd(loaded.buffer, narrowingState)
        val clamped = target.coerceIn(pointMin, pointMax)
        goalColumn = null
        publishPoint(clamped, source, logName)
        return clamped
    }

    /** Window follow + selection publish + journal of a point motion (T-273). */
    private fun publishPoint(target: Int, source: String, logName: String) {
        // S-064 (находка 3): point master в mc-режиме следует за движениями VM.
        if (mc != null) mcMasterPoint = target
        val controller = windowController
        val activeMark = mark
        if (controller != null && currentEditWindow != null) {
            val document = motionDocument((_state.value as EditorState.Loaded).buffer)
            val line = document.lineOfOffset(target)
            controller.ensureVisible(EditorWindow(line, line))
            currentEditWindow = controller.window
            publishWindow()
            if (activeMark != null) {
                // S-059 FR-3: с mark движение расширяет регион — поле получает
                // диапазон [mark, point], а не схлопнутый курсор.
                // T-371: НЕ публиковать следом collapsed-запрос — StateFlow
                // сливает значения, и регион терялся (оконный режим, dogfood
                // M85: «выделение не работает»).
                publishRegion(activeMark, target)
            } else {
                // Схлопнутый курсор публикует selectionRequest и в оконном
                // режиме (T-272: экран применяет его СИНХРОННО по возвращённому
                // offset, а оконный сдвиг окна делает ensureVisible выше).
                publishSelection(target, target)
            }
        } else {
            // Whole-file path: the applyJump convention (T-183) — the field
            // honours the request below the windowed threshold too.
            selectionStart = if (activeMark != null) minOf(activeMark, target) else target
            selectionEnd = if (activeMark != null) maxOf(activeMark, target) else target
            selectionToken++
            _selectionRequest.value = EditorSelectionRequest(
                start = selectionStart,
                end = selectionEnd,
                token = selectionToken,
            )
        }
        // Состояние региона публикуется всегда: без mark start == end == point,
        // чтобы экран не читал устаревший диапазон в `M-w`.
        publishMarkState(activeMark, target)
        AppLog.event(
            "ui.editor.emacs_key",
            attributes = mapOf("command" to logName, "source" to source),
        )
    }

    // --- mark / region / kill-ring (S-059, T-314) ---------------------------

    /**
     * `C-SPC` — `set-mark-command` (S-059 FR-2): mark = [point], регион пуст;
     * повторный `C-SPC` переносит mark в текущий point (Emacs). `false` —
     * буфер не загружен. Журнал — вызывающая сторона (экран/диспетчер).
     */
    fun setMark(point: Int): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val limit = loaded.buffer.editableText().length
        val target = point.coerceIn(0, limit)
        if (mark != null) {
            // Emacs `deactivate-mark`: повторный C-SPC снимает регион. Иначе
            // активный регион после M-w «залипал» и следующий C-y заменял бы
            // выделение вместо вставки в точку (dogfood-вопрос 2026-12-06).
            mark = null
            lastYank = null
            publishMarkState(null, target)
            return true
        }
        mark = target
        lastYank = null
        publishMarkState(target, target)
        return true
    }

    /**
     * `M-w` без явного диапазона (S-059 FR-4): копирует активный регион
     * `[mark, point]` и, как Emacs `kill-ring-save`, **снимает** mark, оставляя
     * point на конце региона. `null` — региона нет или он пуст.
     */
    fun killRingSaveAtPoint(point: Int): String? = killRingSave(mark ?: point, point)

    /**
     * `M-w` — `kill-ring-save` (S-059 FR-4): копирует диапазон
     * `[start, endExclusive]` в kill-ring и возвращает текст для системного
     * буфера обмена. `null` — регион пуст (Emacs: пустой регион — no-op,
     * S-059 §8), ring не меняется, экран показывает «Mark is not set».
     */
    fun killRingSave(start: Int, endExclusive: Int): String? {
        val loaded = _state.value as? EditorState.Loaded ?: return null
        val full = loaded.buffer.editableText()
        val region = Region(start, endExclusive).clampTo(full.length)
        if (region.isEmpty) return null
        val text = region.text(full)
        if (text.isEmpty()) return null
        killRing.push(text)
        lastYank = null
        // Emacs `kill-ring-save` деактивирует mark; point встаёт на конец
        // скопированного региона, чтобы следующий C-y/RET/движение шли оттуда
        // (а не от начала, как было до 2026-12-06).
        mark = null
        selectionStart = region.endExclusive
        selectionEnd = region.endExclusive
        selectionToken++
        _selectionRequest.value = EditorSelectionRequest(
            start = region.endExclusive,
            end = region.endExclusive,
            token = selectionToken,
        )
        publishMarkState(null, region.endExclusive)
        return text
    }

    /** Голова ring — текст `C-y`; `null` — ring пуст. */
    fun killRingHead(): String? = killRing.head()

    /**
     * `C-y` — `yank` (S-059 FR-5, ред. T-324): вставляет голову ring в
     * [point] как ОДНУ правку (undo, dirty, окно — путь [mxInsertText]);
     * активный регион заменяется вставкой (S-059 §8). Возвращает регион
     * вставки для `M-y` и сдвига курсора; `null` — ring пуст / буфер не
     * загружен.
     *
     * [interprogramPaste] — текущий текст системного буфера (Emacs
     * `interprogram-paste`, T-324): непустое значение, не равное голове
     * ring, входит в голову ПЕРЕД вставкой. Так `C-y` вставляет последнюю
     * копию и после перезапуска приложения (ring в памяти, системный
     * буфер — переживает), и внешние копии из других приложений. Дублей
     * не возникает: совпадение с головой — no-op; `M-y` буфер не читает.
     */
    fun yank(point: Int, interprogramPaste: String? = null): Region? {
        val loaded = _state.value as? EditorState.Loaded ?: return null
        val (start, end) = clampOrdinaryRange(
            loaded.buffer,
            minOf(mark ?: point, point),
            maxOf(mark ?: point, point),
        )
        // Reject before importing/pushing: a visibility-only command must not
        // mutate even the ring. replaceRange repeats the guard after EGV clamp.
        if (rejectHiddenReplace(start, end)) return null
        if (!interprogramPaste.isNullOrEmpty() && interprogramPaste != killRing.head()) {
            killRing.push(interprogramPaste)
        }
        val text = killRing.head() ?: return null
        val inserted = replaceRange(start, end, text) ?: return null
        lastYank = inserted
        // Вставка — «новая» точка: mark снимается, как в Emacs (yank
        // деактивирует регион).
        mark = null
        publishMarkState(null, inserted.endExclusive)
        return inserted
    }

    /**
     * `M-y` — `yank-pop` (S-059 FR-6): заменяет предыдущую вставку `C-y`/`M-y`
     * следующим более старым элементом ring. Вне цикла (`lastYank == null`,
     * после любой другой команды/правки/тапа) — инертен, `null`.
     */
    fun yankPop(): Region? {
        val previous = lastYank ?: return null
        // Do not consume ring history for a rejected hidden replacement.
        if (rejectHiddenReplace(previous.start, previous.endExclusive)) return null
        val text = killRing.older() ?: return null
        val inserted = replaceRange(previous.start, previous.endExclusive, text) ?: return null
        lastYank = inserted
        publishMarkState(null, inserted.endExclusive)
        return inserted
    }

    /** Цикл `M-y` открыт (после `C-y`/`M-y`, без других команд). */
    val yankPopAvailable: Boolean get() = lastYank != null

    /**
     * `C-g`/тап/набор/смена буфера — снять регион (S-059 FR-2). Идемпотентно.
     */
    fun clearMark() {
        clearMarkCycle()
    }

    /**
     * Общая замена диапазона [start, endExclusive) на [text] одним изменением
     * буфера (S-059 FR-5: «вставка — через существующий путь правки»).
     * `null` — буфер не загружен или правка невозможна.
     */
    private fun replaceRange(start: Int, endExclusive: Int, text: String): Region? {
        val loaded = _state.value as? EditorState.Loaded ?: return null
        val buffer = loaded.buffer
        // T-373: early guard and write share the exact same [B,E] clamp.
        val (from, to) = clampOrdinaryRange(buffer, start, endExclusive)
        if (rejectHiddenReplace(from, to)) return null
        val next = replaceTextRange(buffer, from, to, text)
        if (next === buffer) return null
        // T-373: LF-длина вставки (координатная консистентность editableText;
        // латентный CRLF-баг text.length отмечен R-ARCH §4.6).
        val replLen = lfText(text).length
        val after = (from + replLen).coerceAtMost(next.editableLength)
        // T-335 (D-2): точный конец правки — exclusive-конец последней
        // ТРОНУТОЙ строки: смещение последнего вставленного символа, а НЕ
        // `after` — вставка с завершающим `\n` оставляет `after` ровно на
        // начале НЕТРОНУТОЙ следующей строки, и `lineOf(after) + 1` включало
        // бы её целиком в сужение/окно (соседний заголовок становился
        // редактируемым, S-017 FR-3/FR-4).
        applyMxEdit(
            next,
            editedLine = lineOfAbsoluteOffset(buffer, from),
            editedEndLineExclusive = if (after > from) {
                lineOfAbsoluteOffset(next, after - 1) + 1
            } else {
                0
            },
            editSpans = listOf(MxEditSpan(from, to, replLen)),
            insertedAtLineStart = insertsLinesAtLineStart(buffer, EditorBuffer.RangeEdit(from, to, text)),
        )
        selectionStart = after
        selectionEnd = after
        selectionToken++
        _selectionRequest.value = EditorSelectionRequest(after, after, selectionToken)
        if (currentEditWindow != null) {
            // Окно S-029 следует за курсором — существующий путь.
            val document = motionDocument(next)
            val line = document.lineOfOffset(after)
            windowController?.ensureVisible(EditorWindow(line, line))
            currentEditWindow = windowController?.window
            publishWindow()
        }
        return Region(from, after)
    }

    /**
     * Replaces `[from, to)` of the whole LF text with [text] as ONE range
     * edit of [buffer] — the write of yank, yank-pop, query-replace and the
     * palette insertion of M-x `org-time-stamp` (T-393, review M-1). Each of
     * them rebuilt the document from its whole text before
     * (`withEditableText`): on a packed document that split the text into a
     * line per line of the file and compared them with the buffer one by one
     * — the walk over every line that the typed edit had just lost (5 000
     * lines for one `C-y` in the middle of a file).
     *
     * What the whole-text write did to the bytes is kept, with one exception:
     * the lines outside `[from, to)` are no longer rewritten — not their
     * separators, not a lone CR inside them (ADR-0025 §3, like a typed edit).
     * The whole-text write turned a document with mixed line endings into one
     * style; a command no longer does.
     *
     * The final newline follows the whole-text rule that the yank tests of
     * S-059 pin: an edit that reaches point-max decides it, and an insertion
     * exactly AT point-max of a text without a final newline drops it — the
     * inserted text is the unterminated last line, as in Emacs, where nothing
     * can follow point-max. [EditorBuffer.replaceRanges] keeps the final
     * newline of an edit that does not cover it, so that one insertion is
     * written as the final newline replaced by itself followed by [text]:
     * one edit all the same. The document is asked what it SHOWS (T-386): a
     * trailing empty line without an ending renders as a final newline too,
     * and answers like the terminated form.
     *
     * An edit that writes what the range holds already changes nothing and
     * answers the same instance, as the whole-text write did: a replacement
     * of query-replace equal to its match is no undo step and no count.
     *
     * @return the new buffer; the same instance when nothing changes
     */
    private fun replaceTextRange(buffer: EditorBuffer, from: Int, to: Int, text: String): EditorBuffer {
        val replacement = lfText(text)
        if (replacement.contentEquals(buffer.editableTextView().subSequence(from, to))) return buffer
        val showsFinalNewline = buffer.endsWithNewline ||
            (buffer.lineCount > 1 && buffer.lineLength(buffer.lineCount - 1) == 0)
        val edit = if (from == to && to == buffer.editableLength && showsFinalNewline &&
            !replacement.endsWith('\n')
        ) {
            EditorBuffer.RangeEdit(to - 1, to, "\n$text")
        } else {
            EditorBuffer.RangeEdit(from, to, text)
        }
        return buffer.replaceRanges(listOf(edit))
    }

    /** Публикует регион [mark, point] полю (оба режима, S-059 FR-3). */
    private fun publishRegion(markOffset: Int, point: Int) {
        val start = minOf(markOffset, point)
        val end = maxOf(markOffset, point)
        selectionStart = start
        selectionEnd = end
        selectionToken++
        _selectionRequest.value = EditorSelectionRequest(start, end, selectionToken)
    }

    /**
     * Снимает регион и цикл yank-pop без публикации (S-059 FR-2/FR-6): набор,
     * загрузка/выгрузка буфера, undo. Отдельный от [clearMark] вход, чтобы
     * правки не платили лишней публикацией состояния.
     */
    private fun clearMarkCycle() {
        if (mark == null && lastYank == null) return
        mark = null
        lastYank = null
        publishMarkState(null, selectionEnd)
    }

    /** Сбрасывает регион/цикл и публикует состояние снятия (загрузка буфера). */
    private fun resetMark() {
        mark = null
        lastYank = null
        // S-064 FR-6: загрузка/перезагрузка/выгрузка буфера — выход из mc.
        mcExit()
        publishMarkState(null, 0)
    }

    private fun publishMarkState(markOffset: Int?, point: Int) {
        val start = if (markOffset == null) selectionStart else minOf(markOffset, point)
        val end = if (markOffset == null) selectionEnd else maxOf(markOffset, point)
        markToken++
        _markState.value = MarkState(
            mark = markOffset,
            start = start,
            endExclusive = end,
            yankPopAvailable = lastYank != null,
            token = markToken,
        )
    }

    /**
     * [MotionDocument] of [buffer] for motion lookups: reuses the live window
     * document's cached line index when it already holds this buffer (windowed
     * mode), otherwise builds one; cached by buffer identity (S-047 FR-4a).
     * The adapter keeps [BufferWindowDocument] untouched (T-267 contract).
     */
    private fun motionDocument(buffer: EditorBuffer): MotionDocument {
        motionDocumentCache?.let { (cached, document) ->
            if (cached === buffer) return document
        }
        val live = windowDocument
        val index = if (live != null && live.buffer === buffer) {
            live
        } else {
            BufferWindowDocument(buffer)
        }
        val document = MotionDocumentAdapter(buffer, index)
        motionDocumentCache = buffer to document
        return document
    }

    /** [MotionDocument] view over the cached [BufferWindowDocument] index. */
    private class MotionDocumentAdapter(
        private val buffer: EditorBuffer,
        private val windowIndex: BufferWindowDocument,
    ) : MotionDocument {
        override val lineCount: Int get() = windowIndex.lineCount
        override val endsWithNewline: Boolean get() = windowIndex.endsWithNewline
        override fun line(index: Int): String = buffer[index]
        override fun lineStartOffset(index: Int): Int = windowIndex.lineStartOffset(index)
        override fun lineOfOffset(offset: Int): Int = windowIndex.lineOfOffset(offset)
        override fun documentLength(): Int = windowIndex.documentLength()
    }

    // --- multiple-cursors (S-064 FR-1…FR-7, T-364) ---------------------------
    //
    // Master — point/mark VM (mcMasterPoint — авторитетный point, находка 3
    // спайка T-361); fake-курсоры — MultiCursorState ядра (T-362). Одна
    // fan-out-команда = один снапшот undo; правки вне окна сдвигают границы
    // edit-window/narrowing (M-5 ревью). Ошибки пакета — подсказки, не краши.

    /** Границы доступной части буфера (narrowing, S-064 FR-9; T-373: EGV). */
    private fun mcBounds(buffer: EditorBuffer): Pair<Int, Int> {
        val document = motionDocument(buffer)
        val narrowingState = _narrowing.value
        val narrowing = narrowingState.window
        val min = if (narrowing == null) 0 else document.lineStartOffset(narrowing.startLine)
        val max = narrowingEnd(buffer, narrowingState)
        return min to max
    }

    private data class McVisibility(val ranges: List<SourceRange>, val length: Int)

    private fun hasOrgVisibilityFilter(): Boolean = folding.collapsed.isNotEmpty() || sparse.isActive

    /**
     * Folding/sparse visibility of the WHOLE buffer. The edit window is not an
     * MC barrier: mark-all deliberately reaches matches outside that window.
     * Narrowing keeps its own bounds in [mcBounds] and the core operations.
     */
    private fun mcOrgVisibility(): McVisibility? {
        val buffer = (_state.value as? EditorState.Loaded)?.buffer ?: return null
        val document = motionDocument(buffer)
        val length = document.documentLength()
        val hidden = EditorFolding.hiddenRanges(
            anchors = folding.anchors,
            collapsed = folding.collapsed,
            lineCount = buffer.lineCount,
        ) { line -> document.lineStartOffset(line) } + sparse.hiddenRanges(buffer.lineCount) { line ->
            document.lineStartOffset(line)
        }
        val base = SourceRange(0, length)
        val ranges = if (hidden.isEmpty()) {
            listOf(base)
        } else {
            EditorFolding.visibleRuns(base, hidden, SourceRange(0, 0))
        }
        return McVisibility(ranges, length)
    }

    /**
     * Accepted MC edits never touch a hidden range. Remap the OLD visible runs
     * in descending edit order: earlier OLD offsets stay valid, and the answer
     * describes the NEW buffer without waiting for the debounced Org parse.
     */
    private fun remappedMcVisibility(
        old: McVisibility,
        edits: List<EditorBuffer.RangeEdit>,
        newBuffer: EditorBuffer,
    ): McVisibility {
        var ranges = old.ranges
        for (edit in edits.sortedWith(compareByDescending<EditorBuffer.RangeEdit> { it.start }.thenByDescending { it.end })) {
            val delta = lfText(edit.replacement).length - (edit.end - edit.start)
            ranges = VisibleProjection.remapRanges(ranges, edit.start, edit.end, delta)
        }
        return McVisibility(ranges, motionDocument(newBuffer).documentLength())
    }

    private fun isVisibleMcPoint(point: Int, visibility: McVisibility): Boolean =
        visibility.ranges.any { range ->
            (point >= range.start && point < range.endExclusive) ||
                (point == range.endExclusive && point == visibility.length)
        }

    private fun isVisibleMcEdit(edit: EditorBuffer.RangeEdit, visibility: McVisibility): Boolean {
        if (edit.start == edit.end) return isVisibleMcPoint(edit.start, visibility)
        return visibility.ranges.any { range ->
            edit.start >= range.start && edit.end <= range.endExclusive
        }
    }

    /** Every published result coordinate belongs to the SAME (NEW) visibility. */
    private fun isVisibleMcResult(result: FanOutResult, visibility: McVisibility): Boolean =
        isVisibleMcPoint(result.masterPoint, visibility) &&
            (result.masterMark?.let { isVisibleMcPoint(it, visibility) } != false) &&
            result.cursors.all { cursor ->
                isVisibleMcPoint(cursor.point, visibility) &&
                    (cursor.mark?.let { isVisibleMcPoint(it, visibility) } != false)
            }

    /** Do not activate/extend MC from a hidden master or master mark. */
    private fun mcMarkingTargetIsVisible(point: Int, masterMark: Int?): Boolean {
        if (!hasOrgVisibilityFilter()) return true
        val visibility = mcOrgVisibility() ?: return false
        if (isVisibleMcPoint(point, visibility) &&
            (masterMark?.let { isVisibleMcPoint(it, visibility) } != false)
        ) {
            return true
        }
        projectionReveal(
            visibility.ranges,
            ProjectionSelection(point, masterMark ?: point),
        )
        if (mc != null) {
            mcExit()
            keepPointVisible()
        } else {
            clearMarkCycle()
        }
        return false
    }

    /** Hidden fake targets are dropped BEFORE they can activate/extend MC. */
    private fun mcVisibleOutcome(outcome: MarkOutcome): MarkOutcome = when (outcome) {
        is MarkOutcome.Ok -> {
            if (!hasOrgVisibilityFilter()) return outcome
            val visibility = mcOrgVisibility()
                ?: return outcome.copy(cursors = emptyList())
            outcome.copy(
                cursors = outcome.cursors.filter { cursor ->
                    isVisibleMcPoint(cursor.point, visibility) &&
                        (cursor.mark?.let { isVisibleMcPoint(it, visibility) } != false)
                },
            )
        }
        is MarkOutcome.Err -> outcome
    }

    /**
     * Master-курсор для fan-out: point — [mcMasterPoint]; mark — активный mark
     * VM либо тач-выделение поля (законный источник региона, паритет S-059).
     */
    private fun mcMaster(): MasterCursor = MasterCursor(mcMasterPoint, mark ?: mcTouchMark())

    /**
     * Anchor тач-выделения (M-2/m-7 ревью M85): регион — [cursor, anchor],
     * cursor-сторона — selection.start (паритет mcPoint() экрана), anchor —
     * selection.end. min-сторона теряла ориентацию backward-выделения и
     * обнуляла регион forward.
     */
    private fun mcTouchMark(): Int? =
        if (mark == null && selectionStart != selectionEnd) selectionEnd else null

    private fun mcPublish(cursors: List<FakeCursor>, hint: String? = null) {
        if (hint != null) mcHintToken++
        val previous = _mcState.value
        _mcState.value = McUiState(
            modeActive = mc != null,
            cursors = cursors,
            masterPoint = mcMasterPoint,
            hint = if (hint != null) hint else previous.hint,
            hintToken = if (hint != null) mcHintToken else previous.hintToken,
        )
    }

    /** Подсказка пакета/фолбэка (баннер экрана, стиль S-059). */
    private fun mcHint(message: String) {
        mcPublish(mc?.cursors ?: emptyList(), message)
    }

    /**
     * Выход из mc-режима (S-064 FR-6): `RET`, второй `C-g`, M-x toggle, смена
     * буфера/экрана, перезагрузка файла, изменение narrowing. Mark master
     * снимается, fake-курсоры удаляются; буфер не меняется.
     */
    fun mcExit() {
        if (mc == null) return
        mc = null
        mcLastYankLength = null
        clearMarkCycle()
        publishMarkState(null, mcMasterPoint)
        // Выборку не публикуем: RET/C-g/M-x экран схлопывает СИНХРОННО
        // (находка 4), lifecycle-выходы управляют курсором сами (load/release).
        _mcState.value = McUiState(masterPoint = mcMasterPoint)
    }

    /** Вход/расширение: >1 курсора включает режим (FR-6), иначе подсказка. */
    private fun mcEnterOrExtend(
        cursors: List<FakeCursor>,
        point: Int,
        emptyHint: String = "no more matches found.",
    ) {
        if (cursors.isEmpty()) {
            // m-6 (ревью M85): пустой результат edit-lines — не сообщение
            // поиска вхождений.
            mcHint(emptyHint)
            return
        }
        mc = MultiCursorState(cursors)
        mcMasterPoint = point
        mcLastYankLength = null
        val masterMark = mark
        if (masterMark != null) publishRegion(masterMark, point) else publishSelection(point, point)
        publishMarkState(masterMark, point)
        mcPublish(cursors)
    }

    /** Итог маркирующей команды ядра: Ok — вход/расширение, Err — подсказка. */
    private fun mcApplyMarkOutcome(
        outcome: MarkOutcome,
        point: Int,
        emptyHint: String = "no more matches found.",
    ): Boolean {
        if (!mcMarkingTargetIsVisible(point, mark ?: mcTouchMark())) return true
        when (val visible = mcVisibleOutcome(outcome)) {
            is MarkOutcome.Ok -> mcEnterOrExtend(visible.cursors, point, emptyHint)
            is MarkOutcome.Err -> mcHint(visible.message)
        }
        return true
    }

    /**
     * `mc/edit-lines` (FR-1): курсор на каждой строке региона в колонке point;
     * активный mark обязателен, после успеха mark снимается.
     */
    fun mcEditLines(point: Int): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val buffer = loaded.buffer
        val (min, max) = mcBounds(buffer)
        // Регион — mark VM либо тач-выделение (паритет S-059, M-2 ревью M85).
        val p = point.coerceIn(min, max)
        if (!mcMarkingTargetIsVisible(p, mark ?: mcTouchMark())) return true
        val outcome = mcVisibleOutcome(
            MultiCursorState.editLines(buffer, mark ?: mcTouchMark(), p, min, max),
        )
        if (outcome is MarkOutcome.Ok && outcome.cursors.isNotEmpty()) {
            // FR-1: mark снимается; master остаётся в point.
            mark = null
            lastYank = null
            mc = MultiCursorState(outcome.cursors)
            mcMasterPoint = p
            mcLastYankLength = null
            publishSelection(p, p)
            publishMarkState(null, p)
            mcPublish(outcome.cursors)
            return true
        }
        return mcApplyMarkOutcome(outcome, p, emptyHint = "Mark a set of lines first")
    }

    /** Регион master для поиска: mark-регион VM либо тач-выделение поля. */
    private fun mcRegionText(buffer: EditorBuffer, point: Int, touchRegion: String?): String? {
        val m = mark ?: return touchRegion
        val full = buffer.editableText()
        val start = minOf(m, point).coerceIn(0, full.length)
        val end = maxOf(m, point).coerceIn(start, full.length)
        return if (end > start) full.substring(start, end) else touchRegion
    }

    /** `mc/mark-next-like-this` (FR-1): вперёд от самого дальнего курсора. */
    fun mcMarkNext(point: Int, touchRegion: String? = null): Boolean =
        mcMarkLikeThis(point, touchRegion, forward = true)

    /** `mc/mark-previous-like-this` (FR-1): назад от самого раннего курсора. */
    fun mcMarkPrevious(point: Int, touchRegion: String? = null): Boolean =
        mcMarkLikeThis(point, touchRegion, forward = false)

    private fun mcMarkLikeThis(point: Int, touchRegion: String?, forward: Boolean): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val buffer = loaded.buffer
        val (min, max) = mcBounds(buffer)
        // M-2 (ревью M85): тач-регион участвует как mark master; point —
        // экранный (cursor-сторона), до входа mcMasterPoint не авторитетен.
        val p = point.coerceIn(min, max)
        val master = MasterCursor(p, mark ?: mcTouchMark())
        val region = mcRegionText(buffer, p, touchRegion)
        val cursors = mc?.cursors ?: emptyList()
        val outcome = if (forward) {
            MultiCursorState.markNextLikeThis(buffer, master, cursors, region, min, max)
        } else {
            MultiCursorState.markPreviousLikeThis(buffer, master, cursors, region, min, max)
        }
        return mcApplyMarkOutcome(outcome, p)
    }

    /** `mc/mark-all-like-this` (FR-1): все вхождения доступной части буфера. */
    fun mcMarkAll(point: Int, touchRegion: String? = null): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val buffer = loaded.buffer
        val (min, max) = mcBounds(buffer)
        val p = point.coerceIn(min, max)
        val master = MasterCursor(p, mark ?: mcTouchMark())
        val region = mcRegionText(buffer, p, touchRegion) ?: ""
        val outcome = MultiCursorState.markAllLikeThis(buffer, master, region, min, max)
        return mcApplyMarkOutcome(outcome, p)
    }

    /** `mc/mark-next-lines` (только M-x, FR-8): следующая строка БЕЗ региона
     *  (канон: регион игнорируется, в отличие от mark-next-like-this). */
    fun mcMarkNextLines(point: Int): Boolean = mcMarkLines(point, forward = true)

    /** `mc/mark-previous-lines` (только M-x, FR-8): предыдущая строка. */
    fun mcMarkPreviousLines(point: Int): Boolean = mcMarkLines(point, forward = false)

    private fun mcMarkLines(point: Int, forward: Boolean): Boolean {
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val buffer = loaded.buffer
        val (min, max) = mcBounds(buffer)
        val p = point.coerceIn(min, max)
        val master = MasterCursor(p, mark ?: mcTouchMark())
        val cursors = mc?.cursors ?: emptyList()
        val outcome = if (forward) {
            MultiCursorState.markNextLikeThis(buffer, master, cursors, null, min, max)
        } else {
            MultiCursorState.markPreviousLikeThis(buffer, master, cursors, null, min, max)
        }
        return mcApplyMarkOutcome(outcome, p)
    }

    /**
     * `mc/keyboard-quit` (FR-3, m-2 ревью): ступень 1 — снять mark'и всех
     * курсоров; ступень 2 — выход. Нет mark'ов ни у одного — выход сразу.
     */
    fun mcKeyboardQuit(): Boolean {
        val state = mc ?: return false
        val anyMark = mark != null || state.cursors.any { it.mark != null }
        if (anyMark) {
            mark = null
            lastYank = null
            mcLastYankLength = null
            mc = MultiCursorState(state.cursors.map { it.copy(mark = null) })
            publishSelection(mcMasterPoint, mcMasterPoint)
            publishMarkState(null, mcMasterPoint)
            mcPublish(mc!!.cursors)
        } else {
            mcExit()
        }
        return true
    }

    /**
     * `multiple-cursors-mode` (FR-6, m-7 ревью): в mc — выход (`RET` без
     * вставки); вне mc — no-op + подсказка (вход только маркирующей командой).
     */
    fun mcToggleMode(): Boolean {
        if (mc != null) {
            mcExit()
        } else {
            mcHint("mc: вход маркирующей командой (C-> / C-S-c C-S-c)")
        }
        return true
    }

    /**
     * Fan-out движение (FR-7 whitelist `C-f/b/n/p`, `M-f/b`, `C-a/e`;
     * `M-<`/`M->` — run-once и сюда не доходят, M-2 ревью). Буфер не меняется;
     * mark'и живут (регионы расширяются), коллизии сливаются. Возвращает новый
     * point master для синхронной выборки экрана (T-272).
     */
    fun mcMove(command: EmacsMotion.Command, viewportLines: Int, source: String): Int? {
        val state = mc ?: return null
        val loaded = _state.value as? EditorState.Loaded ?: return null
        if (command !in MultiCursorState.FANOUT_MOTIONS) return null
        val buffer = loaded.buffer
        val (min, max) = mcBounds(buffer)
        val result = state.move(buffer, mcMaster(), command, min, max)
        if (hasOrgVisibilityFilter()) {
            val visibility = mcOrgVisibility()
            val visible = visibility != null && isVisibleMcResult(result, visibility)
            if (!visible) {
                // Motion has no source edit to reject: leave MC instead of
                // publishing even one frame with active hidden destinations.
                mcExit()
                keepPointVisible()
                return selectionEnd
            }
        }
        mark = result.masterMark
        mcMasterPoint = result.masterPoint
        mcLastYankLength = null
        goalColumn = null
        mc = MultiCursorState(result.cursors)
        publishPoint(result.masterPoint, source, command.logName)
        mcPublish(result.cursors)
        return result.masterPoint
    }

    /** `C-SPC` fan-out (FR-7, m-4 ревью): set-mark независимо на каждом курсоре. */
    fun mcSetMark(): Boolean {
        val state = mc ?: return false
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val result = state.setMark(loaded.buffer, mcMaster())
        mark = result.masterMark
        mcMasterPoint = result.masterPoint
        mcLastYankLength = null
        mc = MultiCursorState(result.cursors)
        publishSelection(result.masterPoint, result.masterPoint)
        publishMarkState(mark, result.masterPoint)
        mcPublish(result.cursors)
        return true
    }

    /**
     * `M-w` в mc (FR-7, m-4 ревью): регионы всех курсоров с активным mark в
     * порядке буфера через `\n` ОДНОЙ записью в общий kill-ring; курсоры без
     * mark пропускаются; после копии mark'и снимаются, point каждого курсора —
     * на конце его копии. `null` — нет ни одного mark (экран: «Mark is not set»).
     */
    fun mcKillRingSave(): String? {
        val state = mc ?: return null
        val loaded = _state.value as? EditorState.Loaded ?: return null
        val full = loaded.buffer.editableText()
        val master = mcMaster()
        val marked = ArrayList<FakeCursor>()
        state.cursors.filterTo(marked) { it.mark != null && it.regionEnd > it.regionStart }
        if (master.mark != null && master.regionEnd > master.regionStart) {
            marked += FakeCursor(master.point, master.mark)
        }
        if (marked.isEmpty()) return null
        marked.sortBy { it.regionStart }
        val joined = marked.joinToString("\n") { full.substring(it.regionStart, it.regionEnd) }
        killRing.push(joined)
        lastYank = null
        mcLastYankLength = null
        // Point каждого курсора — конец его копии; mark'и сняты.
        val newMasterPoint = if (master.mark != null) master.regionEnd else master.point
        val movedFakes = state.cursors.map { cursor ->
            if (cursor.mark != null) FakeCursor(cursor.regionEnd, null) else cursor
        }
        mark = null
        mcMasterPoint = newMasterPoint
        val merged = MultiCursorState.mergeCollisions(newMasterPoint, null, movedFakes)
        mc = MultiCursorState(merged)
        publishSelection(newMasterPoint, newMasterPoint)
        publishMarkState(null, newMasterPoint)
        mcPublish(merged)
        return joined
    }

    /**
     * `C-y` fan-out (FR-7, дефолт §10 P-009): вставка головы ring на всех
     * курсорах (регион с mark заменяется). Возвращает регион вставки master.
     */
    fun mcYank(interprogramPaste: String? = null): Region? {
        val state = mc ?: return null
        val loaded = _state.value as? EditorState.Loaded ?: return null
        if (!interprogramPaste.isNullOrEmpty() && interprogramPaste != killRing.head()) {
            killRing.push(interprogramPaste)
        }
        val text = killRing.head() ?: return null
        val master = mcMaster()
        val rangeFor = { point: Int, m: Int? ->
            if (m != null) minOf(point, m) to maxOf(point, m) else point to point
        }
        if (mcFanOutOverlaps(state, master, rangeFor)) {
            return mcFallbackEdit(master.regionStart, master.regionEnd, text)
        }
        val result = state.insert(loaded.buffer, master, text)
        val edits = mcPreparedEdits(state, master, rangeFor) { s, e -> EditorBuffer.RangeEdit(s, e, text) }
        val inserted = Region(result.masterPoint - text.length, result.masterPoint)
        lastYank = inserted
        mcLastYankLength = text.length
        applyMcEdit(result, edits)
        return inserted
    }

    /**
     * `M-y` fan-out (FR-7, ред. m-4): замена последней вставки на каждом
     * курсоре; якорь = point − общая длина последнего yank, clamp к границам
     * буфера. Вне цикла — подсказка, `null`.
     */
    fun mcYankPop(): Region? {
        val state = mc ?: return null
        val loaded = _state.value as? EditorState.Loaded ?: return null
        val length = mcLastYankLength
        if (length == null) {
            mcHint("mc: нет вставки для M-y")
            return null
        }
        val text = killRing.older() ?: return null
        val master = mcMaster()
        val rangeFor = { point: Int, _: Int? -> maxOf(0, point - length) to point }
        if (mcFanOutOverlaps(state, master, rangeFor)) {
            return mcFallbackEdit(maxOf(0, master.point - length), master.point, text)
        }
        val result = state.replaceLastYank(loaded.buffer, master, length, text)
        val edits = mcPreparedEdits(state, master, rangeFor) { s, e -> EditorBuffer.RangeEdit(s, e, text) }
        val inserted = Region(result.masterPoint - text.length, result.masterPoint)
        lastYank = inserted
        mcLastYankLength = text.length
        applyMcEdit(result, edits)
        return inserted
    }

    /** Fan-out вставки строки (self-insert IME / `C-j` через [mcNewline]). */
    fun mcInsert(text: String): Boolean {
        val state = mc ?: return false
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val master = mcMaster()
        val rangeFor = { point: Int, m: Int? ->
            if (m != null) minOf(point, m) to maxOf(point, m) else point to point
        }
        if (mcFanOutOverlaps(state, master, rangeFor)) {
            mcFallbackEdit(master.regionStart, master.regionEnd, text)
            return true
        }
        val result = state.insert(loaded.buffer, master, text)
        val edits = mcPreparedEdits(state, master, rangeFor) { s, e -> EditorBuffer.RangeEdit(s, e, text) }
        lastYank = null
        mcLastYankLength = null
        applyMcEdit(result, edits)
        return true
    }

    /** `C-j` (FR-3, m-3 ревью): newline на всех курсорах, без автоотступа. */
    fun mcNewline(): Boolean = mcInsert("\n")

    /** `DEL` fan-out (FR-3): удаление назад на всех курсорах (регион с mark). */
    fun mcDeleteBackward(): Boolean {
        val state = mc ?: return false
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val master = mcMaster()
        // T-373 D4 (ревью): partial-режим — диапазоны клампятся к B: DEL на B
        // инертен (Emacs beginning-of-buffer), текст до сужения не правится.
        val narrowing = _narrowing.value
        val min = if (narrowing.endOffset != null && narrowing.window != null) {
            motionDocument(loaded.buffer).lineStartOffset(narrowing.window.startLine)
        } else {
            0
        }
        val rangeFor = { point: Int, m: Int? ->
            if (m != null) minOf(point, m) to maxOf(point, m) else maxOf(min, point - 1) to point
        }
        if (mcFanOutOverlaps(state, master, rangeFor)) {
            val (s, e) = rangeFor(master.point, master.mark)
            mcFallbackEdit(s, e, "")
            return true
        }
        val result = state.deleteBackward(loaded.buffer, master, pointMin = min)
        val edits = mcPreparedEdits(state, master, rangeFor) { s, e -> EditorBuffer.RangeEdit(s, e, "") }
        lastYank = null
        mcLastYankLength = null
        applyMcEdit(result, edits)
        return true
    }

    /** `C-d` fan-out (FR-3): удаление вперёд на всех курсорах (регион с mark). */
    fun mcDeleteForward(): Boolean {
        val state = mc ?: return false
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val master = mcMaster()
        val length = MultiCursorState.editableLength(loaded.buffer)
        // T-373 D4 (ревью): partial-режим — диапазоны клампятся к EGV: C-d на E
        // инертен (Emacs end-of-buffer), скрытый хвост не удаляется.
        val max = _narrowing.value.endOffset ?: length
        val rangeFor = { point: Int, m: Int? ->
            if (m != null) minOf(point, m) to maxOf(point, m) else point to minOf(max, point + 1)
        }
        if (mcFanOutOverlaps(state, master, rangeFor)) {
            val (s, e) = rangeFor(master.point, master.mark)
            mcFallbackEdit(s, e, "")
            return true
        }
        val result = state.deleteForward(loaded.buffer, master, pointMax = max)
        val edits = mcPreparedEdits(state, master, rangeFor) { s, e -> EditorBuffer.RangeEdit(s, e, "") }
        lastYank = null
        mcLastYankLength = null
        applyMcEdit(result, edits)
        return true
    }

    /**
     * IME-адаптер (FR-4): классифицированный diff в абсолютных offset'ах.
     * Операция в master → fan-out; diff вне master/региона (автокоррекция,
     * selectAll, регион с fake-курсорами) → фолбэк только master + подсказка
     * (M-4 ревью); fake-курсоры переживают со сдвигом/clamp.
     */
    fun mcImeEdit(edit: McImeEdit): Boolean {
        val state = mc ?: return false
        val loaded = _state.value as? EditorState.Loaded ?: return false
        val master = mcMaster()
        val length = MultiCursorState.editableLength(loaded.buffer)
        // T-373 N4 (ревью круг 2): partial-режим — диапазоны IME-удалений
        // клампятся к [B,E] (defense in depth публичного API VM).
        val narrowingBounds = _narrowing.value
        val partialMin = if (narrowingBounds.endOffset != null && narrowingBounds.window != null) {
            motionDocument(loaded.buffer).lineStartOffset(narrowingBounds.window.startLine)
        } else {
            0
        }
        val partialMax = narrowingBounds.endOffset ?: length
        when (edit) {
            is McImeEdit.Insert -> {
                if (edit.at == master.point) return mcInsert(edit.text)
                return mcFallbackEdit(edit.at, edit.at, edit.text) != null
            }
            is McImeEdit.DeleteBackward -> {
                if (edit.at == master.point) {
                    // T-373 D4: partial-режим — кламп к B (DEL на B инертен).
                    val narrowing = _narrowing.value
                    val min = if (narrowing.endOffset != null && narrowing.window != null) {
                        motionDocument(loaded.buffer).lineStartOffset(narrowing.window.startLine)
                    } else {
                        0
                    }
                    val rangeFor = { point: Int, m: Int? ->
                        if (m != null) minOf(point, m) to maxOf(point, m)
                        else maxOf(min, point - edit.count) to point
                    }
                    if (mcFanOutOverlaps(state, master, rangeFor)) {
                        val (s, e) = rangeFor(master.point, master.mark)
                        mcFallbackEdit(s, e, "")
                        return true
                    }
                    val result = state.deleteBackward(loaded.buffer, master, edit.count, pointMin = min)
                    val edits = mcPreparedEdits(state, master, rangeFor) { s, e ->
                        EditorBuffer.RangeEdit(s, e, "")
                    }
                    lastYank = null
                    mcLastYankLength = null
                    applyMcEdit(result, edits)
                    return true
                }
                mcFallbackEdit(maxOf(partialMin, edit.at - edit.count), edit.at, "")
                return true
            }
            is McImeEdit.DeleteForward -> {
                if (edit.at == master.point) {
                    val rangeFor = { point: Int, m: Int? ->
                        if (m != null) minOf(point, m) to maxOf(point, m)
                        else point to minOf(partialMax, point + edit.count)
                    }
                    if (mcFanOutOverlaps(state, master, rangeFor)) {
                        val (s, e) = rangeFor(master.point, master.mark)
                        mcFallbackEdit(s, e, "")
                        return true
                    }
                    val result = state.deleteForward(loaded.buffer, master, edit.count, pointMax = partialMax)
                    val edits = mcPreparedEdits(state, master, rangeFor) { s, e ->
                        EditorBuffer.RangeEdit(s, e, "")
                    }
                    lastYank = null
                    mcLastYankLength = null
                    applyMcEdit(result, edits)
                    return true
                }
                mcFallbackEdit(edit.at, minOf(partialMax, edit.at + edit.count), "")
                return true
            }
            is McImeEdit.Replace -> {
                if (master.mark != null &&
                    edit.start == master.regionStart && edit.end == master.regionEnd
                ) {
                    return mcInsert(edit.text)
                }
                mcFallbackEdit(edit.start, edit.end, edit.text)
                return true
            }
            is McImeEdit.Fallback -> {
                mcFallbackEdit(edit.start, edit.end, edit.text)
                return true
            }
        }
    }

    /**
     * Фолбэк M-4 (FR-4): ОДНА операция модели в месте diff без fan-out +
     * подсказка; fake-курсоры переживают со сдвигом offset'ов (внутри
     * изменённого диапазона — clamp к его концу), коллизии сливаются (FR-2).
     */
    private fun mcFallbackEdit(start: Int, endExclusive: Int, text: String): Region? {
        val loaded = _state.value as? EditorState.Loaded ?: return null
        val buffer = loaded.buffer
        val full = MultiCursorState.editableLength(buffer)
        var from = start.coerceIn(0, full)
        var to = endExclusive.coerceIn(from, full)
        // T-373 K2 (ревью круг 3): partial-режим — fallback-диапазоны клампятся
        // к [B,E] (defense in depth ВСЕХ fallback-путей, паритет replaceRange).
        val narrowing = _narrowing.value
        val partialEnd = narrowing.endOffset
        if (narrowing.window != null && partialEnd != null) {
            val b = motionDocument(buffer).lineStartOffset(narrowing.window.startLine)
            from = from.coerceIn(b, partialEnd)
            to = to.coerceIn(from, partialEnd)
        }
        val edit = EditorBuffer.RangeEdit(from, to, text)
        val next = buffer.replaceRanges(listOf(edit))
        val newMasterPoint = MultiCursorState.remapOffset(mcMasterPoint, edit)
        val newMark = mark?.let { MultiCursorState.remapOffset(it, edit) }
        val state = mc
        val remapped = state?.cursors?.map { cursor ->
            FakeCursor(
                MultiCursorState.remapOffset(cursor.point, edit),
                cursor.mark?.let { MultiCursorState.remapOffset(it, edit) },
            )
        } ?: emptyList()
        val merged = MultiCursorState.mergeCollisions(newMasterPoint, newMark, remapped)
        mark = newMark
        mcMasterPoint = newMasterPoint
        lastYank = null
        mcLastYankLength = null
        mc = MultiCursorState(merged)
        applyMcEdit(
            FanOutResult(next, newMasterPoint, newMark, merged),
            listOf(edit),
            hint = "mc: правка только в master-курсоре",
        )
        return Region(from, (from + text.length).coerceAtMost(MultiCursorState.editableLength(next)))
    }

    /**
     * Предусловие `replaceRanges` (FR-2): диапазоны операций master + fake не
     * пересекаются (смежные допустимы, идентичные дедуплицируются). Пересечение
     * (регион master с fake-курсорами, регионы после C-SPC+движения) — фолбэк
     * только master (M-4), не исключение.
     */
    private fun mcFanOutOverlaps(
        state: MultiCursorState,
        master: MasterCursor,
        rangeFor: (Int, Int?) -> Pair<Int, Int>,
    ): Boolean {
        val ranges = ArrayList<Pair<Int, Int>>(state.cursors.size + 1)
        ranges += rangeFor(master.point, master.mark)
        state.cursors.forEach { ranges += rangeFor(it.point, it.mark) }
        val sorted = ranges.distinct().sortedBy { it.first }
        for (index in 0 until sorted.size - 1) {
            if (sorted[index].second > sorted[index + 1].first) return true
            // M-3 (ревью M85): zero-width вставка на НАЧАЛЕ нетривиального
            // региона — пересечение (replaceRanges слил бы их в композит).
            if (sorted[index].first == sorted[index].second &&
                sorted[index].first == sorted[index + 1].first &&
                sorted[index + 1].second > sorted[index + 1].first
            ) {
                return true
            }
        }
        return false
    }

    /** Подготовленные правки fan-out (дедуп + сортировка) — для границ окна. */
    private fun mcPreparedEdits(
        state: MultiCursorState,
        master: MasterCursor,
        rangeFor: (Int, Int?) -> Pair<Int, Int>,
        editFor: (Int, Int) -> EditorBuffer.RangeEdit,
    ): List<EditorBuffer.RangeEdit> {
        val edits = ArrayList<EditorBuffer.RangeEdit>(state.cursors.size + 1)
        val (ms, me) = rangeFor(master.point, master.mark)
        edits += editFor(ms, me)
        state.cursors.forEach { cursor ->
            val (s, e) = rangeFor(cursor.point, cursor.mark)
            edits += editFor(s, e)
        }
        return edits.distinct().sortedBy { it.start }
    }

    /**
     * Общий хвост fan-out-правки (FR-6/FR-2, M-5 ревью): ОДИН снапшот undo на
     * команду, границы narrowing/edit-window пересчитываются по всем правкам
     * (правки вне окна сдвигают границы), окно следует за master, выборка и
     * mark публикуются, поле переиздаётся из модели (ADR-0025 п.3).
     */
    private fun applyMcEdit(result: FanOutResult, edits: List<EditorBuffer.RangeEdit>, hint: String? = null) {
        val loaded = _state.value as? EditorState.Loaded ?: return
        val old = loaded.buffer
        // Fail closed BEFORE history/source mutation. Marking filters targets at
        // creation; this is the second guard for motion/insert/yank/delete/IME.
        if (hasOrgVisibilityFilter()) {
            val oldVisibility = mcOrgVisibility()
            val editsVisible = oldVisibility != null && edits.all { isVisibleMcEdit(it, oldVisibility) }
            val newVisibility = if (oldVisibility != null && editsVisible) {
                remappedMcVisibility(oldVisibility, edits, result.buffer)
            } else {
                null
            }
            val motionVisible = newVisibility != null && isVisibleMcResult(result, newVisibility)
            if (!editsVisible || !motionVisible) {
                mcExit()
                keepPointVisible()
                return
            }
        }
        // m-1 (ревью M85): no-op fan-out (содержимое не изменилось) не пишет
        // undo-снапшот и не трогает save-state; сравнение по содержанию, не
        // по ссылке (replaceRanges может вернуть новый instance-тождество).
        if (result.buffer !== old && result.buffer.editableText() != old.editableText()) {
            val oldLineCount = old.lineCount
            undoWindows.addLast(currentSnapshot())
            redoWindows.clear()
            val currentHistory = history ?: EditHistory(old).also { history = it }
            val updated = currentHistory.record(result.buffer)
            trimWindowHistory()
            publishEdited(updated)
            // T-388: a fan-out is a package of edits — the anchors are placed
            // by the debounced parse, never guessed per cursor.
            scheduleOrgAnchorRefresh(updated)
            // M-5: границы сдвигаются правками вне окна/сужения.
            val prevNarrowing = _narrowing.value
            val (newNarrowing, newWindow) = shiftMcBoundaries(old, updated, edits)
            if (newNarrowing != null && newNarrowing != _narrowing.value.window) {
                _narrowing.value = _narrowing.value.copy(window = newNarrowing)
            }
            // T-373: байтовый маркер EGV сквозь fan-out (после построчного).
            shiftNarrowingEndForMc(prevNarrowing, old, updated, edits)
            revalidateWindow(updated)
            windowDocument?.update(updated)
            windowController?.let { controller ->
                controller.onDocumentChanged(oldLineCount, updated.lineCount)
                controller.setOuterBounds(_narrowing.value.window)
                if (newWindow != null) controller.setWindow(newWindow)
                val document = motionDocument(updated)
                val line = document.lineOfOffset(result.masterPoint)
                controller.ensureVisible(EditorWindow(line, line))
                currentEditWindow = controller.window
                publishWindow()
            }
            publishHistory()
            if (_saveState.value !is EditorSaveState.Saving) {
                _saveState.value = EditorSaveState.Idle
            }
        }
        goalColumn = null
        mcMasterPoint = result.masterPoint
        mark = result.masterMark
        mc = MultiCursorState(result.cursors)
        val masterMark = result.masterMark
        if (masterMark != null) {
            publishRegion(masterMark, result.masterPoint)
        } else {
            publishSelection(result.masterPoint, result.masterPoint)
        }
        publishMarkState(masterMark, result.masterPoint)
        mcPublish(result.cursors, hint)
    }

    /**
     * Пересчёт границ narrowing/edit-window после fan-out (M-5 ревью): правки
     * целиком ДО диапазона сдвигают обе границы; правки внутри (или на END
     * границе с вставкой — паритет T-335 D-1) меняют его конец; правки после —
     * не трогают. Диапазон пересекающий START conservatively расширяет конец.
     */
    private fun shiftMcBoundaries(
        old: EditorBuffer,
        new: EditorBuffer,
        edits: List<EditorBuffer.RangeEdit>,
    ): Pair<EditorWindow?, EditorWindow?> {
        val narrowing = _narrowing.value.window
        val window = currentEditWindow
        if (edits.isEmpty() || (narrowing == null && window == null)) {
            return narrowing to window
        }
        val document = motionDocument(old)
        val total = MultiCursorState.editableLength(old)
        fun lineOf(offset: Int): Int =
            if (offset == total && old.endsWithNewline) old.lineCount else document.lineOfOffset(offset)
        data class EditLines(
            val startLine: Int,
            val endLine: Int,
            val delta: Int,
            /** T-373: чистая вставка с непустым текстом (delta==0 merge на END). */
            val boundaryInsert: Boolean,
            /** T-373 D6: замена текстом без завершающего `\n` (merge на END). */
            val mergeText: Boolean,
            val endOffset: Int,
        )
        val lines = edits.map { edit ->
            val sl = lineOf(edit.start)
            val added = edit.replacement.count { it == '\n' }
            // M-6 (ревью M85): правки на виртуальной EOF-позиции (end == total
            // при финальном newline): zero-width вставка материализует
            // фантомную строку (+1 к added); правка, ПОКРЫВАЮЩАЯ финальный
            // newline, потребляет фантомную строку (el — последняя реальная
            // строка, если replacement не заканчивается \n).
            val atEof = edit.end == total && old.endsWithNewline
            val el = when {
                !atEof -> lineOf(edit.end)
                edit.start == total -> old.lineCount
                edit.replacement.endsWith("\n") -> old.lineCount
                else -> old.lineCount - 1
            }
            val delta = added - (el - sl) + if (atEof && edit.start == total) 1 else 0
            EditLines(
                sl, el, delta,
                boundaryInsert = edit.start == edit.end && edit.replacement.isNotEmpty(),
                mergeText = edit.start < edit.end && edit.replacement.isNotEmpty() &&
                    !lfText(edit.replacement).endsWith("\n"),
                endOffset = edit.end,
            )
        }
        fun shift(range: EditorWindow?): EditorWindow? {
            range ?: return null
            var before = 0
            var inside = 0
            for (edit in lines) {
                when {
                    edit.endLine < range.startLine -> before += edit.delta
                    edit.startLine >= range.endExclusive -> {
                        // Вставка ровно на END границе принадлежит диапазону
                        // (T-335 D-1: point-max сужения/окна). T-373: delta==0
                        // merge (вставка без `\n` сливается со следующей
                        // строкой) тоже растит конец на слитую строку —
                        // паритет D-1, иначе вставка на EGV невидима.
                        if (edit.startLine == range.endExclusive) {
                            if (edit.delta > 0) {
                                inside += edit.delta
                            } else if (edit.boundaryInsert) {
                                inside += 1
                            }
                        }
                    }
                    else -> {
                        inside += edit.delta
                        // T-373 D6 (ревью): замена, кончающаяся ТОЧНО на END
                        // границе, без `\n` сливается со следующей строкой —
                        // окно растёт до слитой строки (паритет N-1, иначе
                        // своя правка невидима до widen).
                        if (edit.mergeText &&
                            range.endExclusive < old.lineCount &&
                            edit.endOffset == document.lineStartOffset(range.endExclusive)
                        ) {
                            inside += 1
                        }
                    }
                }
            }
            if (before == 0 && inside == 0) return range
            val start = (range.startLine + before).coerceIn(0, maxOf(0, new.lineCount - 1))
            val end = (range.endExclusive + before + inside).coerceIn(start + 1, new.lineCount)
            return EditorWindow(start, end)
        }
        return shift(narrowing) to shift(window)
    }

    /**
     * Clamp fake-курсоров после undo/redo (FR-7, m-6 ревью): курсоры НЕ
     * восстанавливают до-правочные offset'ы — дрейф ожидаем; коллизии сливаются.
     */
    private fun clampMcToBuffer(buffer: EditorBuffer) {
        val state = mc ?: return
        val length = MultiCursorState.editableLength(buffer)
        // Point master следует за восстановленной выборкой (оконный режим
        // публикует её из снапшота); вне окна selectionEnd — текущий point.
        mcMasterPoint = selectionEnd.coerceIn(0, length)
        mark = mark?.coerceIn(0, length)
        mcLastYankLength = null
        val clamped = state.cursors.map { cursor ->
            FakeCursor(cursor.point.coerceIn(0, length), cursor.mark?.coerceIn(0, length))
        }
        val merged = MultiCursorState.mergeCollisions(mcMasterPoint, mark, clamped)
        mc = MultiCursorState(merged)
        mcPublish(merged)
    }

    /**
     * The viewport was scrolled to document line [absoluteLine]; the window
     * follows in chunks when the viewport (plus margin) leaves it (ADR-0020 §4).
     */
    fun onWindowScrolledToLine(absoluteLine: Int) {
        val controller = windowController ?: return
        if (currentEditWindow == null) return
        val lineCount = _state.value.let { (it as? EditorState.Loaded)?.buffer?.lineCount } ?: return
        val top = absoluteLine.coerceIn(0, maxOf(0, lineCount - 1))
        controller.ensureVisible(EditorWindow(top, top + controller.policy.visibleLines))
        currentEditWindow = controller.window
        publishWindow()
    }

    /**
     * A scroll gesture arrived although the visible field has no pixels left
     * in that direction (T-398 C-3, giant fold). Move to the next genuinely
     * visible source line, skipping fold/sparse gaps; EOF/narrowing is a no-op.
     */
    fun onWindowScrollExhausted(direction: Int): Boolean {
        if (direction == 0) return false
        val controller = windowController ?: return false
        val current = currentEditWindow ?: return false
        val document = windowDocument ?: return false
        val buffer = document.buffer
        val ranges = projectionVisibleRanges(buffer, editWindow = null)
        val motion = motionDocument(buffer)
        val candidate = if (direction > 0) {
            val line = current.endExclusive
            ranges.firstNotNullOfOrNull { range ->
                if (range.isEmpty) return@firstNotNullOfOrNull null
                val first = motion.lineOfOffset(range.start)
                val last = motion.lineOfOffset(range.endExclusive - 1)
                if (last >= line) maxOf(line, first) else null
            }
        } else {
            val line = current.startLine - 1
            ranges.asReversed().firstNotNullOfOrNull { range ->
                if (range.isEmpty) return@firstNotNullOfOrNull null
                val first = motion.lineOfOffset(range.start)
                val last = motion.lineOfOffset(range.endExclusive - 1)
                if (first <= line) minOf(line, last) else null
            }
        } ?: return false

        controller.ensureVisible(EditorWindow(candidate, candidate + 1))
        if (controller.window == current) return false
        currentEditWindow = controller.window
        publishWindow()
        return true
    }

    /**
     * "Показать весь файл" (S-017 FR-7): drops the local window and clears the
     * focus in the session, but leaves the outline filter untouched (OQ-031).
     * The buffer is not modified, so unsaved edits are kept.
     */
    fun showWholeFile() {
        // T-317 круг 2 (D-2 ревью): «фокус потерян» — тоже состояние, которое
        // надо снять. Раньше выходили по `window == null`, а экран в этом
        // состоянии предлагал тап (строка кликабельна), журнал писал
        // `ui.editor.narrow_widen`, но состояние оставалось — журнал лгал.
        // Порядок: сначала решение «есть что снимать», потом событие.
        val current = _narrowing.value
        if (current.window == null && !current.focusLost) return
        AppLog.event("ui.editor.narrow_widen")
        // S-064 FR-6: изменение narrowing — выход из mc-режима.
        mcExit()
        narrowingSession.clearFocus(relativePath)
        _narrowing.value = EditorNarrowingState()
        windowController?.setOuterBounds(null)
        windowController?.let { controller ->
            // T-376 (AC-2): widen re-centers the window on the CURSOR, not on
            // the old viewport. setOuterBounds rebuilds around visibleStartLine;
            // a defensive/stale point outside the narrowed window would stay
            // outside the field after widening. ensureVisible brings it back
            // (jumpToLine pattern); the selection request remaps the cursor.
            // AC-3 (owner amendment): jumps themselves never widen the view.
            val document = windowDocument
            if (document != null) {
                val line = document.lineOfOffset(maxOf(selectionStart, selectionEnd))
                controller.ensureVisible(EditorWindow(line, line))
            }
            currentEditWindow = controller.window
            publishWindow()
            publishSelection(selectionStart, selectionEnd)
        }
    }

    /** Restores the previous buffer (T-031); returns `false` when unavailable. */
    fun undo(): Boolean {
        AppLog.event("ui.editor.undo")
        return restoreHistory(
            step = { it.undo() },
            takeSnapshot = { undoWindows.removeLastOrNull() },
            pushSnapshot = { redoWindows.addLast(it) },
        )
    }

    /** Re-applies the undone buffer (T-031); returns `false` when unavailable. */
    fun redo(): Boolean {
        AppLog.event("ui.editor.redo")
        return restoreHistory(
            step = { it.redo() },
            takeSnapshot = { redoWindows.removeLastOrNull() },
            pushSnapshot = { undoWindows.addLast(it) },
        )
    }

    private fun restoreHistory(
        step: (EditHistory) -> EditorBuffer?,
        takeSnapshot: () -> WindowSnapshot?,
        pushSnapshot: (WindowSnapshot?) -> Unit,
    ): Boolean {
        if (_saveState.value is EditorSaveState.Saving) return false
        val history = history ?: return false
        val previousLineCount = (_state.value as? EditorState.Loaded)?.buffer?.lineCount ?: 0
        val restored = step(history) ?: return false
        // The window/cursor are part of the snapshot: undoing an edit that added
        // lines must restore the narrower window of that snapshot, not the
        // current (grown) one (S-029 FR-3).
        val restoredSnapshot = takeSnapshot()
        pushSnapshot(currentSnapshot())
        publishEdited(restored)
        // T-388: undo/redo has no line-delta of its own — the debounced parse
        // reconciles; a fold whose anchor moved/changed is revealed (FR-15).
        scheduleOrgAnchorRefresh(restored)
        applyRestoredWindow(restored, restoredSnapshot?.narrowing, restoredSnapshot?.narrowingEndOffset)
        applyRestoredEditWindow(restored, previousLineCount, restoredSnapshot)
        // S-064 FR-7 (m-6 ревью): undo/redo run-once — fake-курсоры clamp'ятся
        // к границам восстановленного буфера и НЕ восстанавливают до-правочные
        // offset'ы (дрейф курсоров после undo — ожидаемое поведение).
        clampMcToBuffer(restored)
        trimWindowHistory()
        _saveState.value = EditorSaveState.Idle
        publishHistory()
        return true
    }

    /**
     * Rebuilds the window/cursor of the restored buffer (T-159).
     *
     * The edit window is restored from the snapshot (clamped to the restored
     * document and the current narrowing bounds) and the cursor is brought into
     * view. Below the threshold the controller is dropped and the whole-file
     * path takes over.
     */
    private fun applyRestoredEditWindow(
        buffer: EditorBuffer,
        previousLineCount: Int,
        snapshot: WindowSnapshot?,
    ) {
        if (!isWindowed(buffer)) {
            windowDocument = null
            windowController = null
            currentEditWindow = null
            publishWindow()
            return
        }
        val existingDocument = windowDocument
        val existingController = windowController
        val document: BufferWindowDocument
        val controller: EditWindowController
        if (existingDocument == null || existingController == null) {
            document = BufferWindowDocument(buffer)
            controller = EditWindowController(
                document = document,
                policy = EditWindowPolicy(),
                initialStartLine = snapshot?.editWindow?.startLine,
                outerBounds = _narrowing.value.window,
            )
            windowDocument = document
            windowController = controller
        } else {
            document = existingDocument
            controller = existingController
            document.update(buffer)
            controller.onDocumentChanged(previousLineCount, buffer.lineCount)
            controller.setOuterBounds(_narrowing.value.window)
        }
        val target = snapshot?.editWindow
        if (target != null) controller.setWindow(target)
        currentEditWindow = controller.window

        val start = snapshot?.selectionStart ?: 0
        val end = snapshot?.selectionEnd ?: start
        selectionStart = start
        selectionEnd = end
        val line = document.lineOfOffset(maxOf(start, end))
        controller.ensureVisible(EditorWindow(line, line))
        currentEditWindow = controller.window
        publishWindow()
        publishSelection(start, end)
    }

    /**
     * Re-applies the window recorded with the restored snapshot.
     *
     * Whole-file mode stays whole-file (undo never re-narrows after an explicit
     * "show whole file"); a range that no longer matches the buffer falls back
     * to the whole file with the "focus not found" explanation (FR-8).
     */
    private fun applyRestoredWindow(
        buffer: EditorBuffer,
        window: EditorWindow?,
        endOffset: Int? = null,
    ) {
        val current = _narrowing.value
        if (current.window == null) return
        if (window == null || window.endExclusive > buffer.lineCount ||
            !looksLikeFocusHeadline(buffer, window)
        ) {
            _narrowing.value = current.copy(window = null, focusLost = true, endOffset = null)
        } else {
            // T-373: маркер EGV восстанавливается из снапшота и валидируется
            // к восстановленному буферу (инвариант partial); невалиден —
            // сброс к построчному концу (defensive, окно прежним путём).
            val valid = endOffset != null && run {
                val document = motionDocument(buffer)
                endOffset > document.lineStartOffset(window.endExclusive - 1) &&
                    endOffset < document.lineStartOffset(window.endExclusive) &&
                    endOffset < document.documentLength()
            }
            _narrowing.value = current.copy(
                window = window,
                endOffset = if (valid) endOffset else null,
            )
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
                    val savedRevision = outcome.result.revision
                    val current = _state.value as? EditorState.Loaded
                    if (current != null && current.buffer.toBytes().contentEquals(bytes)) {
                        val savedBuffer = history?.markSaved() ?: current.buffer.markSaved()
                        _state.value = EditorState.Loaded(savedBuffer)
                        // The buffer now equals the mirror at the saved revision.
                        loadedRevision = savedRevision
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
                val savedRevision = outcome.result.revision
                val current = _state.value as? EditorState.Loaded
                if (current != null && current.buffer.toBytes().contentEquals(savedBytes)) {
                    val savedBuffer = history?.markSaved() ?: current.buffer.markSaved()
                    _state.value = EditorState.Loaded(savedBuffer)
                    // The buffer now equals the mirror at the saved revision.
                    loadedRevision = savedRevision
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
                replaceSession = null
                _replaceState.value = null
                _replaceDone.value = null
                // KEEP_THEIRS is a clean external reload, not an edit that may
                // inherit the old document's line-indexed visibility masks.
                orgParseRefresh?.cancel()
                orgParse = null
                folding.reset()
                sparse.reset()
                _sparseNotice.value = null
                publishEdited(externalBuffer)
                // The clean buffer now equals the mirror at the external
                // revision (ревью M86, круг 2, N2).
                loadedRevision = outcome.revision
                _narrowing.value = EditorNarrowingState()
                windowDocument = null
                windowController = null
                currentEditWindow = null
                initWindow(externalBuffer, startLine = null)
                _selectionRequest.value = null
                _saveState.value = EditorSaveState.TheirsLoaded
                applyInitialFolding(externalBuffer)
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

    // --- windowed editor (S-029, ADR-0020, T-159) --------------------------

    /**
     * Windowed mode starts strictly above the size threshold (ADR-0020 §2).
     *
     * The same 150 KiB constant used to be the editor guard's rule; since
     * T-164 the guard dialogs on the longest line instead (ADR-0020 §9), while
     * this constant still only selects the windowed path — unchanged (S-029
     * FR-6: smaller files keep the whole-file path byte-for-byte).
     */
    private fun isWindowed(buffer: EditorBuffer): Boolean =
        buffer.serializedSize > LargeFileEditPolicy.EDITOR_SIZE_WARNING_BYTES

    /**
     * Creates the window controller for a freshly loaded document.
     *
     * Below the threshold no controller exists and [EditorWindowState.window]
     * stays `null`, so the UI keeps the byte-for-byte previous whole-file path
     * (S-029 FR-6). [startLine] (from `Screen.Editor`) centers the initial
     * window on that line (S-012 FR-9).
     */
    private fun initWindow(buffer: EditorBuffer, startLine: Int?) {
        // T-376 (AC-3, ред. владельца): load-path прыжка (например, reopen из
        // устаревшего *Occur*) тоже остаётся внутри активного сужения.
        val targetLine = startLine?.let { accessibleJumpLine(buffer, it) }
        currentEditWindow = null
        if (!isWindowed(buffer)) {
            windowDocument = null
            windowController = null
            publishWindow()
            return
        }
        val document = BufferWindowDocument(buffer)
        val controller = EditWindowController(
            document = document,
            policy = EditWindowPolicy(),
            initialStartLine = targetLine,
            outerBounds = _narrowing.value.window,
        )
        windowDocument = document
        windowController = controller
        currentEditWindow = controller.window
        publishWindow()
        if (targetLine != null) {
            val offset = document.lineStartOffset(targetLine)
            publishSelection(offset, offset)
        }
    }

    private fun publishWindow() {
        val controller = windowController
        val window = currentEditWindow
        if (controller == null || window == null) {
            _windowState.value = EditorWindowState()
            // Whole-file mode (or no document): a later windowed session starts
            // its metric from a fresh baseline instead of comparing to the old
            // range.
            loggedWindow = null
            return
        }
        _windowState.value = EditorWindowState(
            window = window,
            startOffset = controller.toAbsoluteOffset(0) ?: 0,
        )
        logWindowMetric(controller, window)
    }

    /**
     * Journal record of the edit window (S-029 FR-5, T-160).
     *
     * Written whenever the range the text field actually holds changes: the
     * initial window is reported with `shifts=0`, every later change (a
     * chunked scroll/selection shift, the window adopted after an edit at the
     * edge, an undo restoring another window) increments the per-file shift
     * counter. Re-publishing the same range (selection updates inside the
     * window, a save, a recomposition) writes nothing, so the journal shows
     * real window movement only. Attributes are technical numbers by design —
     * line counts and byte sizes, never note content (docs/11 §Правила).
     */
    private fun logWindowMetric(controller: EditWindowController, window: EditorWindow) {
        if (window == loggedWindow) return
        if (loggedWindow != null) windowShiftCount++
        loggedWindow = window
        AppLog.event(
            PERF_EDITOR_WINDOW,
            attributes = mapOf(
                "lines" to (window.endExclusive - window.startLine).toString(),
                "bytes" to controller.windowBytes.toString(),
                "shifts" to windowShiftCount.toString(),
                "start" to window.startLine.toString(),
            ),
        )
    }

    private fun publishSelection(start: Int, end: Int) {
        selectionStart = start
        selectionEnd = end
        // S-059 FR-3 (T-314): в оконном режиме публикуем тоже — экран держит
        // selectionRequest как источник истины и для синхронной правки.
        selectionToken++
        _selectionRequest.value = EditorSelectionRequest(start, end, selectionToken)
    }

    private fun currentSnapshot(): WindowSnapshot = WindowSnapshot(
        narrowing = _narrowing.value.window,
        narrowingEndOffset = _narrowing.value.endOffset,
        editWindow = currentEditWindow,
        selectionStart = selectionStart,
        selectionEnd = selectionEnd,
    )

    /**
     * Keeps the narrowed focus range covering the window after an edit inside
     * it: the range grows/shrinks by the line delta (clamped to the document)
     * instead of being replaced by the smaller visible window (ADR-0020 §6).
     */
    private fun keepNarrowingCoveringWindow(buffer: EditorBuffer, oldLineCount: Int) {
        val current = _narrowing.value.window ?: return
        val edited = currentEditWindow ?: return
        if (edited.startLine < current.startLine || edited.endExclusive > current.endExclusive) {
            return
        }
        val delta = buffer.lineCount - oldLineCount
        if (delta == 0) return
        val end = (current.endExclusive + delta)
            .coerceIn(current.startLine, maxOf(current.startLine, buffer.lineCount))
        if (end == current.endExclusive) return
        _narrowing.value = _narrowing.value.copy(
            window = EditorWindow(current.startLine, end),
        )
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
     * [com.example.andromacs.feature.editor.FileNarrowing.focusRange] is an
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
        // T-373 N5 (ревью круг 2): пустое окно (delete-all сужения) — проверять
        // нечего; строка ЗА окном — скрытый хвост, не фокус (иначе undo/redo
        // снапшота пустого окна давал бы ложный «фокус потерян» → widen).
        if (window.startLine == window.endExclusive) return true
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

    /**
     * Re-applies the session focus to an already loaded buffer (S-017 FR-3,
     * T-278). [load] resolves the focus on the first load; a live buffer kept
     * by the T-238 re-entry path must follow the outline afterwards too,
     * otherwise a focus picked after the first editor visit is ignored.
     *
     * The local window wins when it already shows the same subtree: it follows
     * typed lines (dirty buffer) and is newer than the outline's snapshot. A
     * different focus (or a widened editor) is resolved from the session with
     * the usual [resolveNarrowing] validation; the buffer is never edited.
     */
    private fun applySessionNarrowing(buffer: EditorBuffer) {
        val current = _narrowing.value
        val focus = narrowingSession.current(relativePath).focus
        if (focus == null) {
            if (current.window == null && current.title == null && !current.focusLost) return
            mcExit() // S-064 FR-6: изменение narrowing — выход из mc.
            _narrowing.value = EditorNarrowingState()
            applyNarrowingBounds(null)
            return
        }
        val window = current.window
        if (window != null && window.startLine == focus.startLine) return
        val next = resolveNarrowing(buffer)
        if (next == current) return
        mcExit() // S-064 FR-6: изменение narrowing — выход из mc.
        _narrowing.value = next
        applyNarrowingBounds(next.window)
    }

    /** Keeps the windowed editor's outer bounds in sync with a new narrowing. */
    private fun applyNarrowingBounds(window: EditorWindow?) {
        val controller = windowController ?: return
        controller.setOuterBounds(window)
        currentEditWindow = controller.window
        publishWindow()
    }

    /** Drops the window when a buffer change made the range invalid (FR-8). */
    private fun revalidateWindow(buffer: EditorBuffer) {
        val current = _narrowing.value
        val window = current.window ?: return
        if (window.endExclusive > buffer.lineCount) {
            _narrowing.value = current.copy(window = null, focusLost = true, endOffset = null)
            return
        }
        // T-373: инвариант partial-маркера к текущему буферу; нарушен — сброс
        // к построчному концу (окно остаётся, defensive).
        val endOffset = current.endOffset ?: return
        val document = motionDocument(buffer)
        val valid = endOffset > document.lineStartOffset(window.endExclusive - 1) &&
            endOffset < document.lineStartOffset(window.endExclusive) &&
            endOffset < document.documentLength()
        if (!valid) _narrowing.value = current.copy(endOffset = null)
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

    /**
     * Window/cursor state recorded with an undo snapshot (T-159): the narrowing
     * range, the edit window, and the absolute selection. Only a few ints per
     * snapshot, so the `EditHistory` limits stay untouched.
     */
    private data class WindowSnapshot(
        val narrowing: EditorWindow?,
        /** T-373: маркер EGV сужения на момент снапшота (null — построчный). */
        val narrowingEndOffset: Int? = null,
        val editWindow: EditorWindow?,
        val selectionStart: Int,
        val selectionEnd: Int,
    )

    /**
     * Mutable traversal state of one query-replace session (T-256). All
     * offsets are absolute LF offsets of the whole buffer: [searchFrom] is
     * where the next match is looked for, [wrapLimit] is the original cursor
     * position bounding the wrap phase (adjusted by post-wrap edit deltas).
     */
    private class ReplaceSession(
        val pattern: String,
        val replacement: String,
        val regexMode: Boolean,
        var searchFrom: Int,
        var wrapped: Boolean,
        var wrapLimit: Int,
        var replacedCount: Int,
    )

    /** A located match with its expanded replacement (internal, T-256). */
    private data class LocatedReplaceMatch(
        val absoluteStart: Int,
        val absoluteEnd: Int,
        val line: Int,
        val replacement: String,
    )

    companion object {
        private const val PERF_EDITOR_LOAD = "perf.editor.load"

        /** Off-main parse for the Org anchors of the editor (T-388). */
        private const val PERF_EDITOR_ORG_PARSE = "perf.editor.org_parse"

        /** Engine MATCH query of the current mirror file (S-016 NFR-10/11). */
        private const val PERF_OUTLINE_QUERY = "perf.outline.query"

        /** Debounce of the anchor refresh after an edit (AC-4). */
        private const val ORG_ANCHOR_REFRESH_MS = 300L

        /** Coalescing of folding snapshots (S-046 FR-2/NFR-2). */
        private const val FOLDING_PERSIST_DEBOUNCE_MS = 1_000L

        /** Journal record of one org-cycle (T-388 AC-1). */
        internal const val ORG_CYCLE_EVENT = "ui.editor.org_cycle"

        /** Journal record of one sparse-tree change (T-388 AC-2). */
        internal const val ORG_SPARSE_EVENT = "ui.editor.org_sparse_tree"

        /** Engine-backed MATCH applied to the sparse projection; no query text is journalled. */
        internal const val ORG_QUERY_EVENT = "ui.editor.org_query"
        internal const val ERROR_ORG_QUERY_EVENT = "error.emacs.outline_query"

        /** Journal record of one `org-open-at-point` (T-388; no id/path payload, S-009 §9). */
        internal const val ORG_OPEN_AT_POINT_EVENT = "ui.editor.org_open_at_point"

        /** Journal record of one explicit subtree command (T-388 AC-5): op=cut|copy|up|down. */
        internal const val ORG_SUBTREE_EVENT = "ui.editor.org_subtree"

        private const val PERF_EDITOR_SAVE = "perf.editor.save"

        /**
         * Window size/shift metric of the windowed editor (S-029 FR-5, T-160):
         * `lines`, `bytes`, `shifts`, `start`. Shown on the diagnostics screen.
         */
        private const val PERF_EDITOR_WINDOW = "perf.editor.window"

        /** Org-table operations (S-033 FR-B4, T-183). */
        internal const val TABLE_ALIGN_EVENT = "ui.editor.table.align"
        internal const val TABLE_MOVE_COLUMN_EVENT = "ui.editor.table.move_column"

        /**
         * Planning-line shape of [mxPlanningDateAt] — the same rule as
         * `PlanningEdit` (first line after the headline, planning keyword).
         */
        private val MX_PLANNING_LINE =
            Regex("""^\s*(SCHEDULED|DEADLINE|CLOSED)\s*:""", RegexOption.IGNORE_CASE)

        /** Org headline shape of [mxPropertiesTarget] (`^\*+ `, FR-E3). */
        private val MX_HEADLINE = Regex("""^(\*+) """)

        /** Property key of `org-id-get-create`, matched ignoreCase (FR-ID7). */
        private const val ID_PROPERTY_KEY = "ID"

        fun factory(
            relativePath: String,
            repository: EditorDocumentRepository,
            saveRepository: EditorSaveRepository,
            narrowingSession: NarrowingSession = NarrowingSession(),
            initialStartLine: Int? = null,
            initialFocus: Boolean = false,
            bufferRegistry: BufferRegistry? = null,
            killRing: KillRing = KillRing(),
            foldingStore: EditorFoldingStore? = null,
            idLinkRepository: IdLinkRepository? = null,
            engine: (() -> EmacsEngine)? = null,
            engineTimeoutMillis: Long = 3_000,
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
                    initialStartLine = initialStartLine,
                    initialFocus = initialFocus,
                    bufferRegistry = bufferRegistry,
                    killRing = killRing,
                    foldingStore = foldingStore,
                    idLinkRepository = idLinkRepository,
                    engine = engine,
                    engineTimeoutMillis = engineTimeoutMillis,
                ) as T
            }
        }
    }
}
