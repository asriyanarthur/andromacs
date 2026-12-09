package com.example.andromacs.feature.outline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EmacsErrorCode
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.emacs.EngineResult
import com.example.andromacs.core.emacs.OutlineItem
import com.example.andromacs.core.emacs.OutlineQueryParams
import com.example.andromacs.core.emacs.OutlineQueryResult
import com.example.andromacs.core.io.link.LinkResolver
import com.example.andromacs.core.io.link.ResolvedLink
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.FoldingKey
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgLink
import com.example.andromacs.core.parser.OrgStartup
import com.example.andromacs.core.parser.OrgTodoKeywords
import com.example.andromacs.core.parser.OutlineEntry
import com.example.andromacs.core.parser.OutlineFilter
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.OutlineNarrowing
import com.example.andromacs.core.parser.OutlineTree
import com.example.andromacs.core.parser.ParserUnavailableException
import com.example.andromacs.core.parser.StartupFolding
import com.example.andromacs.core.parser.StartupVisibility
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.core.parser.resolveFocus
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.clock.ClockFailure
import com.example.andromacs.feature.clock.ClockOutcome
import com.example.andromacs.feature.clock.ClockRepository
import com.example.andromacs.feature.links.IdLinkRepository
import com.example.andromacs.feature.links.IdResolution
import com.example.andromacs.feature.planning.PlanningFailure
import com.example.andromacs.feature.planning.PlanningOutcome
import com.example.andromacs.feature.planning.PlanningRepository
import com.example.andromacs.feature.properties.PropertiesFailure
import com.example.andromacs.feature.properties.PropertiesLoad
import com.example.andromacs.feature.properties.PropertiesRepository
import com.example.andromacs.feature.properties.PropertiesSave
import com.example.andromacs.feature.properties.PropertyRow
import com.example.andromacs.feature.todo.TodoCycleOutcome
import com.example.andromacs.feature.todo.TodoCycleRepository
import com.example.andromacs.feature.todo.TodoFailure
import java.time.Duration
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/** State of the engine-backed outline query (S-011 FR-7, T-065/T-066). */
sealed interface OutlineQueryState {

    data object Idle : OutlineQueryState

    data class Loading(val query: String) : OutlineQueryState

    data class Results(
        val query: String,
        val items: List<OutlineItem>,
        val truncated: Boolean = false,
    ) : OutlineQueryState

    /** No engine is configured/enabled — the native outline stays as is. */
    data object Unavailable : OutlineQueryState

    data class Failed(val message: String?) : OutlineQueryState
}

/**
 * Outcome of the last `org-id-get-create` for the outline banner (S-009 §18
 * FR-ID7, T-236). A successful creation shows no notice — the outline reloads
 * and the row draws the new `:ID:` line; `null` means «nothing to report».
 */
sealed interface IdCreateNotice {

    /** The headline already has an `ID` property (key ignoreCase) — file untouched. */
    data object Exists : IdCreateNotice

    /** The load/save failed; [failure] names the error for the banner. */
    data class Failed(val failure: PropertiesFailure) : IdCreateNotice
}

/**
 * Loads one outline file from the mirror (S-004 FR-7, T-025).
 *
 * The screen calls [load] when it enters composition, so reopening the same
 * file with a retained ViewModel refreshes it. [retry] is the same operation.
 *
 * All mirror/parse work runs on [ioDispatcher]; the UI only observes [state].
 */
class OutlineViewModel(
    private val relativePath: String,
    private val repository: OutlineDocumentRepository,
    private val narrowingSession: NarrowingSession,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockRepository: ClockRepository? = null,
    private val todoCycleRepository: TodoCycleRepository? = null,
    private val planningRepository: PlanningRepository? = null,
    /**
     * `[[id:…]]` link resolution through the Room index (S-009 §18 FR-ID3/ID5,
     * T-234). `null` (direct calls/tests without the index) resolves every id
     * to [IdResolution.NotFound] — the «не найден» dialog, never a crash.
     */
    private val idLinkRepository: IdLinkRepository? = null,
    /**
     * `org-id-get-create` over the mirror + save pipeline (S-009 §18 FR-ID7,
     * T-236; wiring pattern of [idLinkRepository], T-234). `null` (direct
     * calls/tests without the repository) — [createId] is a no-op and the
     * route hides the command from the palette.
     */
    private val propertiesRepository: PropertiesRepository? = null,
    private val engine: (() -> EmacsEngine)? = null,
    private val engineTimeoutMillis: Long = 3_000,
    private val initialStartLine: Int? = null,
    /**
     * `true` — [initialStartLine] narrows the tree on open; `false` — only the
     * UI scrolls to the line, the file opens whole (S-032 FR-B1/FR-B2).
     */
    private val initialFocus: Boolean = true,
    /**
     * The app-wide TODO keyword FALLBACK (S-021 FR-7/FR-9 ред. M50, T-232):
     * it applies while the file is loading/failed and to files without their
     * own `#+TODO:` directive; a loaded file's directive wins ([todoKeywords]).
     */
    private val fallbackTodoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    /**
     * Session buffer registry (S-041 FR-B5, T-238): when present, [load]
     * SKIPS the reload while the mirror revision is unchanged (returning to
     * a live buffer) and restores folding from the per-buffer cache instead
     * of replaying `#+STARTUP:`. `null` (direct calls/tests) keeps the
     * pre-M54 always-reload behaviour.
     */
    private val bufferRegistry: BufferRegistry? = null,
    /**
     * Cross-session folding persistence (S-046, T-264): the app-private `.el`
     * store (`filesDir/andromacs-folding.el`). `null` (direct calls/tests, the
     * M54 no-store path) keeps the pre-S-046 behaviour — in-session folding
     * only, reset on reload (FR-1 fallback = STARTUP). When non-null, [load]
     * restores the persisted per-file folding AFTER the narrowing replay and
     * AFTER STARTUP-initial folding, and every folding mutation schedules a
     * debounced full-snapshot write (FR-2) plus the ON_STOP flush (FR-3).
     */
    private val foldingStore: FoldingStateStore? = null,
) : ViewModel() {

    private val _state = MutableStateFlow<OutlineState>(OutlineState.Loading)

    val state: StateFlow<OutlineState> = _state.asStateFlow()

    /**
     * The effective TODO keyword set of the open file (T-232, S-021 FR-7):
     * its `#+TODO:` directive resolved against [fallbackTodoKeywords] once per
     * load — the faces of the outline rows are painted with it, not with a
     * global set. Loading/Error keep the fallback.
     */
    val todoKeywords: StateFlow<TodoKeywordSet> =
        _state.map { state ->
            when (state) {
                is OutlineState.Loaded ->
                    OrgTodoKeywords.effectiveSet(state.rawText, fallbackTodoKeywords)
                else -> fallbackTodoKeywords
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, fallbackTodoKeywords)

    private val _folding = MutableStateFlow(FoldingState())

    /**
     * In-session folding state (S-004 FR-8, T-026): restored per (re)load from
     * the base (registry snapshot of the same mirror revision, the persisted
     * `.el` store, or STARTUP replay — S-040 FR-5 / S-046 FR-1, T-264) and
     * mutated by the user. Mutations schedule a debounced write to
     * [foldingStore]; ON_STOP flushes best-effort. Between-sessions persistence
     * lives in [foldingStore]; narrowing and scroll are NOT persisted
     * (OQ-017 closed).
     */
    val folding: StateFlow<FoldingState> = _folding.asStateFlow()

    private val _narrowing = MutableStateFlow(
        narrowingSession.current(relativePath).asOutlineNarrowing(),
    )

    /**
     * Narrowing/focus state of this file (S-012 FR-6, amend S-017 FR-10).
     *
     * It is a projection of the process-wide [NarrowingSession], so it survives
     * screen changes, ViewModel recreation and document reloads; only "show the
     * whole file" clears it. [load] re-resolves the focus anchor (S-017 FR-2)
     * instead of resetting it. It never changes the document.
     */
    val narrowing: StateFlow<OutlineNarrowing> = _narrowing.asStateFlow()

    private val _focusLost = MutableStateFlow(false)

    /** `true` when the last [load] could not re-resolve the focus anchor (S-017 FR-9). */
    val focusLost: StateFlow<Boolean> = _focusLost.asStateFlow()

    /**
     * Visible rows of the loaded outline: narrowing first, folding second
     * (S-012 FR-5). Recomputed only when the state, narrowing or folding
     * change (NFR-2); the measures stay as they were in the UI
     * (NFR-1/T-198 AC-1). Empty outside `Loaded`.
     *
     * T-244 (M54 dogfood-3): `WhileSubscribed` — the narrow/flatten pipeline
     * runs only while a screen actually observes the rows. Outline ViewModels
     * are activity-scoped and retained after the screen leaves composition
     * (the key includes refreshKey/startLine); with `Eagerly` every retained
     * ViewModel of the file recomputed the whole tree on each session change
     * (the 9–10 `perf.outline.narrow`/`flatten` pairs per open in the owner's
     * journal). Idle buffers keep their `_narrowing` projection in sync (the
     * collector below) but do not flatten until observed again.
     */
    val rows: StateFlow<List<OutlineEntry>> =
        combine(_state, _narrowing, _folding) { state, narrowing, folding ->
            visibleRows(state, narrowing, folding)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptyList())

    /**
     * Flattened rows of a state.
     */
    private fun visibleRows(
        state: OutlineState,
        narrowing: OutlineNarrowing,
        folding: FoldingState,
    ): List<OutlineEntry> {
        val document = (state as? OutlineState.Loaded)?.document ?: return emptyList()
        val narrowedRoots = AppLog.measure(PERF_OUTLINE_NARROW) {
            narrowing.narrow(document.roots)
        }
        return AppLog.measure(PERF_OUTLINE_FLATTEN) {
            OutlineTree.flatten(narrowedRoots, folding.collapsed)
        }
    }

    init {
        // Keep the projection in sync when another screen (e.g. the narrowed
        // editor of T-103) changes the session state of this file.
        viewModelScope.launch {
            narrowingSession.states.collect { states ->
                val projected =
                    (states[relativePath] ?: FileNarrowing()).asOutlineNarrowing()
                // T-244: ONE narrowing emission per logical change. load() and
                // the user actions write `_narrowing` synchronously (the atomic
                // publication needs the value before `Loaded`); this collector
                // is the cross-screen path and skips the equal projection the
                // direct write already set (OutlineNarrowing/OutlineFilter/
                // OutlineFocus are data classes — structural equality).
                if (_narrowing.value != projected) {
                    _narrowing.value = projected
                }
            }
        }
    }

    private val _clockTotals = MutableStateFlow<Map<Int, Duration>>(emptyMap())

    /** Closed clock time per headline (`startLine` → duration), T-052. */
    val clockTotals: StateFlow<Map<Int, Duration>> = _clockTotals.asStateFlow()

    private val _clockFailure = MutableStateFlow<ClockFailure?>(null)

    /** Last clock action failure for the UI (cleared on the next action). */
    val clockFailure: StateFlow<ClockFailure?> = _clockFailure.asStateFlow()

    private val _todoFailure = MutableStateFlow<TodoFailure?>(null)

    /**
     * Last TODO/DONE cycle failure for the banner (S-037 FR-T5, T-204);
     * cleared on the next cycle.
     */
    val todoFailure: StateFlow<TodoFailure?> = _todoFailure.asStateFlow()

    private val _planningFailure = MutableStateFlow<PlanningFailure?>(null)

    /**
     * Last `org-schedule`/`org-deadline` failure for the banner (S-038 FR-P3,
     * T-210); cleared on the next planning edit.
     */
    val planningFailure: StateFlow<PlanningFailure?> = _planningFailure.asStateFlow()

    private val _idCreateNotice = MutableStateFlow<IdCreateNotice?>(null)

    /**
     * Last `org-id-get-create` outcome for the banner (S-009 §18 FR-ID7,
     * T-236): «already has an ID» or a load/save failure; cleared on the next
     * [createId]. A successful creation keeps it `null` (the reload shows the
     * new `:ID:` line in the row).
     */
    val idCreateNotice: StateFlow<IdCreateNotice?> = _idCreateNotice.asStateFlow()

    private val _pendingCommandId = MutableStateFlow<String?>(null)

    /**
     * The M-x command waiting for a target row (S-038 FR-T2, T-209): while it
     * is not `null` the outline is in the «tap a row» mode and a short tap on a
     * row runs the command instead of opening the row menu. A heading command
     * with an active narrowing focus never enters the mode (FR-T1).
     */
    val pendingCommandId: StateFlow<String?> = _pendingCommandId.asStateFlow()

    private val _queryState = MutableStateFlow<OutlineQueryState>(OutlineQueryState.Idle)

    /**
     * Result of the last `outline/query` call (S-011). The outline itself is
     * never replaced: the engine answer is an additional way to jump to a
     * headline, so a failing engine cannot hide the document (ADR-0005).
     */
    val queryState: StateFlow<OutlineQueryState> = _queryState.asStateFlow()

    private val _scrollAnchor = MutableStateFlow<Int?>(null)

    /**
     * One-shot scroll anchor of the last widen (S-043 FR-8, T-253): the 0-based
     * line of the focused headline (or of the first visible row of a
     * filter-only narrowing) taken BEFORE the narrowing was dropped.
     *
     * The outline screen pipes it into the existing one-shot scroll effect
     * (`OutlineScreen`, T-244 guards untouched) and calls [consumeScrollAnchor]
     * right after, so re-entering the screen never replays an old anchor.
     * `null` — nothing to scroll to (a widen without an active narrowing).
     */
    val scrollAnchor: StateFlow<Int?> = _scrollAnchor.asStateFlow()

    /** Consumes [scrollAnchor] once the screen has applied it (T-253). */
    fun consumeScrollAnchor() {
        _scrollAnchor.value = null
    }

    private var queryJob: Job? = null

    private var loadJob: Job? = null

    /** Starts (or restarts) loading; a previous load is cancelled. */
    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            // S-041 FR-B5 (T-238): returning to a LIVE buffer skips the reload
            // while the mirror revision is unchanged — folding comes back from
            // the registry cache, scroll is restored by the route's list state.
            val registry = bufferRegistry
            if (registry != null && _state.value is OutlineState.Loaded) {
                val cached = registry.outlineState(relativePath)
                val revision = withContext(ioDispatcher) { repository.revision(relativePath) }
                if (revision != null && cached?.mirrorRevision == revision) {
                    cached.folding?.let { _folding.value = it }
                    return@launch
                }
            }
            _state.value = OutlineState.Loading
            _folding.value = FoldingState()
            val result = try {
                AppLog.measureSuspend(PERF_OUTLINE_LOAD) {
                    withContext(ioDispatcher) { repository.load(relativePath) }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: ParserUnavailableException) {
                // Ядро разбора недоступно (ADR-0017): показываем сообщение,
                // документ и `.org`-файлы не затронуты.
                OutlineLoadResult.Failure(
                    reason = OutlineErrorReason.PARSER_UNAVAILABLE,
                    message = error.message,
                )
            } catch (error: Exception) {
                OutlineLoadResult.Failure(
                    reason = OutlineErrorReason.READ_ERROR,
                    message = error.message,
                )
            }

            when (result) {
                is OutlineLoadResult.Loaded -> {
                    // T-244 (M54 dogfood-3): ATOMIC publication. Everything the
                    // first tree frame needs — narrowing/focus and the initial
                    // folding — is computed BEFORE `Loaded` is published, so the
                    // first non-empty `rows` is already final (narrowed + STARTUP).
                    // While state is Loading, `rows` stays empty (the screen shows
                    // Loading), so no intermediate «whole tree expanded» frame.
                    refreshClockTotals()
                    reapplyNarrowing(result.document)
                    // S-040 FR-3/FR-5 (T-231): STARTUP is replayed on every load,
                    // after the narrowing/focus of this load is known.
                    // S-041 FR-B5 (T-238): a cached folding of the SAME mirror
                    // revision wins over STARTUP — the ViewModel key includes
                    // refreshKey/startLine, so returning to a buffer may create a
                    // NEW VM; the registry cache is the source of restoration.
                    val revision = withContext(ioDispatcher) { repository.revision(relativePath) }
                    val cached = registry?.outlineState(relativePath)
                    // S-041 FR-B5 first: the LIVE-buffer registry cache of the SAME
                    // mirror revision wins over the persisted store — a retained VM /
                    // returning to a live buffer must not read the `.el` file back:
                    // the in-memory snapshot is fresher than the last debounced write.
                    val registryBase = cached?.folding?.takeIf {
                        revision != null && cached.mirrorRevision == revision
                    }
                    val persistedBase: FoldingState? =
                        if (registryBase != null) null else foldingStore?.loadOnce()?.get(relativePath)
                    val base = registryBase ?: persistedBase
                    _folding.value = initialFolding(result.document, result.rawText, base)
                    registry?.saveOutlineRevision(relativePath, revision)
                    AppLog.event(
                        "ui.outline.folding.restore",
                        attributes = mapOf(
                            "path" to relativePath,
                            "restored" to _folding.value.collapsed.size.toString(),
                            "source" to when {
                                registryBase != null -> "registry"
                                persistedBase != null -> "persisted"
                                else -> "startup"
                            },
                        ),
                    )
                    // Published LAST — the first tree frame is the final one.
                    _state.value = OutlineState.Loaded(
                        document = result.document,
                        rawText = result.rawText,
                    )
                }
                is OutlineLoadResult.Failure -> {
                    AppLog.event("error.outline.load", EventKind.ERROR)
                    _state.value = OutlineState.Error(result.reason, result.message)
                }
            }
        }
    }

    /**
     * Initial folding of a freshly loaded document (S-040 FR-3, T-231).
     *
     * An active sparse filter wins over the directive: its matches must stay
     * visible, so the tree opens expanded. Otherwise the file's `#+STARTUP:`
     * visibility maps to a [FoldingState] and the **strict ancestors** of the
     * reveal target are expanded (pattern `org-reveal`): the target is the
     * resolved narrowing focus, or the [initialStartLine] headline when the
     * file was opened without focusing (scroll-only, S-032 FR-B2). The target
     * itself keeps the state the directive gives it.
     *
     * [base] (S-041 FR-B5, T-238, S-046 FR-1, T-264): a cached folding of the
     * same mirror revision wins first; otherwise the persisted `.el` store
     * entry for the path (S-046: the persisted snapshot beats STARTUP, an
     * empty entry means "touched, everything expanded"); last comes STARTUP.
     * In-session the manual folding still lives until a reload (OQ-006); the
     * cross-session layer is the store, narrowing/scroll are never persisted
     * (OQ-017).
     */
    private fun initialFolding(
        document: OrgDocument,
        rawText: String,
        base: FoldingState? = null,
    ): FoldingState {
        val visibility = OrgStartup.fromText(rawText)
        val folding = if (_narrowing.value.filter.isActive) {
            FoldingState()
        } else {
            val starting = base ?: StartupFolding.initial(document, visibility)
            val target = _narrowing.value.focus?.let { anchor -> resolveFocus(document.roots, anchor) }
                ?: initialStartLine?.let { line -> findHeadline(document.roots, line) }
            if (target == null) {
                starting
            } else {
                val ancestors = findPath(document.roots, target.startLine)?.dropLast(1).orEmpty()
                if (ancestors.isEmpty()) {
                    starting
                } else {
                    starting.copy(collapsed = starting.collapsed - ancestors.map(FoldingKey::of).toSet())
                }
            }
        }
        AppLog.event(
            "ui.outline.startup",
            attributes = mapOf(
                "visibility" to startupVisibilityName(visibility),
                "collapsed" to folding.collapsed.size.toString(),
            ),
        )
        return folding
    }

    /** Journal name of a STARTUP visibility (S-040 FR-3: no file content). */
    private fun startupVisibilityName(visibility: StartupVisibility?): String = when (visibility) {
        null -> "none"
        StartupVisibility.Overview -> "overview"
        StartupVisibility.Content -> "content"
        StartupVisibility.ShowAll -> "showall"
        is StartupVisibility.ShowLevels -> "showlevels-${visibility.levels}"
    }

    /** Root-to-headline path of [startLine], or `null` when no headline matches. */
    private fun findPath(headlines: List<Headline>, startLine: Int): List<Headline>? {
        for (headline in headlines) {
            if (headline.startLine == startLine) return listOf(headline)
            findPath(headline.children, startLine)?.let { subPath ->
                return listOf(headline) + subPath
            }
        }
        return null
    }

    /**
     * Re-resolves the stored focus anchor against the freshly loaded document
     * (S-017 FR-2). The opening anchor ([initialStartLine] + [initialFocus])
     * takes priority over the stored one (S-032 FR-B3) and is applied once per
     * screen. A resolved stored anchor updates the line/range in the session;
     * an unresolvable one drops only the focus (the filter is kept) and
     * surfaces the "focus not found" explanation. When the file has no focus
     * yet and focusing on open is enabled, the `initialStartLine` auto-focus
     * (S-012 FR-9) still applies.
     */
    private fun reapplyNarrowing(document: OrgDocument) {
        // FR-B3: opening from agenda by task A must always narrow on A, even
        // if the file was narrowed on task B earlier in this session.
        if (initialFocus && !initialFocusApplied) {
            val headline = initialStartLine?.let { findHeadline(document.roots, it) }
            if (headline != null) {
                initialFocusApplied = true
                narrowingSession.setFocus(relativePath, headline.asFocus(), headline.focusRange())
                _narrowing.value = narrowingSession.current(relativePath).asOutlineNarrowing()
                _focusLost.value = false
                return
            }
        }
        val anchor = narrowingSession.current(relativePath).focus
        if (anchor == null) {
            _focusLost.value = false
            applyInitialFocus(document)
            return
        }
        val resolved = resolveFocus(document.roots, anchor)
        if (resolved == null) {
            narrowingSession.clearFocus(relativePath)
            _narrowing.value = narrowingSession.current(relativePath).asOutlineNarrowing()
            _focusLost.value = true
            return
        }
        narrowingSession.setFocus(relativePath, resolved.asFocus(), resolved.focusRange())
        _narrowing.value = narrowingSession.current(relativePath).asOutlineNarrowing()
        _focusLost.value = false
    }

    /**
     * The auto-focus of `initialStartLine` is applied **once** per screen
     * (S-012 FR-9): it describes how the file was opened, not a permanent
     * narrowing. After the user cancelled the narrowing («Показать весь файл»,
     * system Back — T-111), a reload must not silently narrow the file again.
     * With `initialFocus == false` ("Открыть" from the agenda) the start line
     * is a scroll target only and never narrows (S-032 FR-B2/FR-B4).
     */
    private var initialFocusApplied = false

    private fun applyInitialFocus(document: OrgDocument) {
        if (!initialFocus) return
        if (initialFocusApplied) return
        val startLine = initialStartLine ?: return
        // Only an exact headline line narrows; anything else keeps the full file
        // (S-012 edge cases / FR-9). The anchor is built from the headline so it
        // can be re-resolved after a reload (S-017 FR-2).
        val headline = findHeadline(document.roots, startLine) ?: return
        initialFocusApplied = true
        narrowingSession.setFocus(relativePath, headline.asFocus(), headline.focusRange())
        _narrowing.value = narrowingSession.current(relativePath).asOutlineNarrowing()
    }

    private fun findHeadline(headlines: List<Headline>, startLine: Int): Headline? {
        for (headline in headlines) {
            if (headline.startLine == startLine) return headline
            findHeadline(headline.children, startLine)?.let { found -> return found }
        }
        return null
    }

    private fun Headline.asFocus(): OutlineFocus =
        OutlineFocus(title = title, level = level, startLine = startLine)

    /**
     * Inclusive line range of the subtree: `endLine` is exclusive in the model,
     * so the last line is `endLine - 1` (S-017 FR-3).
     */
    private fun Headline.focusRange(): IntRange = startLine until endLine

    /** Starts a clock for [headline]; only one clock per file (T-052). */
    fun clockIn(headline: Headline) {
        val repository = clockRepository ?: return
        runClock { repository.clockIn(relativePath, headline.startLine) }
    }

    /** Closes the active clock in this file (T-052). */
    fun clockOut() {
        val repository = clockRepository ?: return
        runClock { repository.clockOut(relativePath) }
    }

    private fun runClock(action: suspend () -> ClockOutcome) {
        _clockFailure.value = null
        viewModelScope.launch {
            val outcome = try {
                withContext(ioDispatcher) { action() }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                ClockOutcome.Failed(ClockFailure.SAVE_ERROR)
            }
            when (outcome) {
                ClockOutcome.Saved -> load()
                ClockOutcome.Unchanged -> Unit
                is ClockOutcome.Failed -> _clockFailure.value = outcome.failure
            }
        }
    }

    /**
     * Cycles the TODO keyword of [headline] like `org-todo` (S-037 FR-T1/T2,
     * T-204). The repository writes the file through the save pipeline; after
     * a success the outline is reloaded so the row shows the new keyword and
     * its face (FR-T6).
     */
    fun cycleTodoKeyword(headline: Headline) {
        val repository = todoCycleRepository ?: return
        _todoFailure.value = null
        viewModelScope.launch {
            val outcome = try {
                withContext(ioDispatcher) {
                    repository.cycle(relativePath, headline.startLine)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                TodoCycleOutcome.Failed(TodoFailure.SAVE_ERROR)
            }
            when (outcome) {
                is TodoCycleOutcome.Saved -> {
                    AppLog.event(
                        "ui.outline.todo_cycle",
                        attributes = mapOf(
                            "line" to headline.startLine.toString(),
                            "from" to (outcome.from ?: NONE),
                            "to" to (outcome.to ?: NONE),
                        ),
                    )
                    load()
                }
                is TodoCycleOutcome.Failed -> _todoFailure.value = outcome.failure
            }
        }
    }

    private suspend fun refreshClockTotals() {
        val repository = clockRepository ?: return
        _clockTotals.value = try {
            withContext(ioDispatcher) { repository.totals(relativePath) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Sets (`date != null`) or removes (`date == null`) the planning date of
     * [headline] like `org-schedule`/`org-deadline` (S-038 FR-P3, T-210). The
     * repository writes the file through the save pipeline; after a success the
     * outline is reloaded so the row shows the new planning line.
     */
    fun setPlanning(
        headline: Headline,
        type: PlanningDate.Type,
        date: LocalDate?,
    ) {
        val repository = planningRepository ?: return
        _planningFailure.value = null
        viewModelScope.launch {
            val outcome = try {
                withContext(ioDispatcher) {
                    repository.setPlanning(relativePath, headline.startLine, type, date)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                PlanningOutcome.Failed(PlanningFailure.SAVE_ERROR)
            }
            when (outcome) {
                is PlanningOutcome.Saved -> {
                    AppLog.event(
                        "ui.outline.planning",
                        attributes = buildMap {
                            put("type", type.keyword)
                            put("line", headline.startLine.toString())
                            if (date == null) {
                                put("removed", "true")
                            } else {
                                put("date", date.toString())
                            }
                        },
                    )
                    load()
                }
                is PlanningOutcome.Failed -> _planningFailure.value = outcome.failure
            }
        }
    }

    /**
     * Creates the `:ID:` property of [headline] like `org-id-get-create`
     * (S-009 §18 FR-ID7, T-236): a fresh [UUID] is written through the
     * existing [PropertiesRepository] save pipeline **only when the headline
     * has no `ID` key yet** — the key is matched case-insensitively, as Emacs
     * org-entry-get (`:id:`/`:Id:` count as an existing ID; уточнение владельца
     * 2026-11-23, the FR-ID1 index rule). An existing ID is never overwritten
     * — the file stays untouched and [idCreateNotice] reports
     * [IdCreateNotice.Exists]. After a successful save the outline reloads
     * (the planning/clock pattern); a failure surfaces the banner. The journal
     * records `ui.id.create` (`outcome=created|exists`) — the UUID itself is
     * NEVER logged (privacy, the S-038 §9 pattern).
     */
    fun createId(headline: Headline) {
        val repository = propertiesRepository ?: return
        _idCreateNotice.value = null
        viewModelScope.launch {
            var created = false
            val notice: IdCreateNotice? = try {
                withContext(ioDispatcher) {
                    when (val loaded = repository.load(relativePath, headline.startLine)) {
                        is PropertiesLoad.Failed -> IdCreateNotice.Failed(loaded.failure)
                        is PropertiesLoad.Loaded -> {
                            if (loaded.properties.any { row ->
                                    row.key.equals(ID_PROPERTY_KEY, ignoreCase = true)
                                }
                            ) {
                                IdCreateNotice.Exists
                            } else {
                                val properties = loaded.properties +
                                    PropertyRow(ID_PROPERTY_KEY, UUID.randomUUID().toString())
                                when (
                                    val saved = repository.save(
                                        relativePath,
                                        headline.startLine,
                                        loaded.raw,
                                        properties,
                                    )
                                ) {
                                    PropertiesSave.Saved -> {
                                        created = true
                                        null
                                    }
                                    is PropertiesSave.Failed -> IdCreateNotice.Failed(saved.failure)
                                }
                            }
                        }
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                IdCreateNotice.Failed(PropertiesFailure.SAVE_ERROR)
            }
            when {
                created -> {
                    AppLog.event("ui.id.create", attributes = mapOf("outcome" to "created"))
                    load()
                }
                notice is IdCreateNotice.Exists ->
                    AppLog.event("ui.id.create", attributes = mapOf("outcome" to "exists"))
            }
            _idCreateNotice.value = notice
        }
    }

    /**
     * Runs an org MATCH query through the engine for this file (S-011 FR-7).
     * The query string is passed verbatim; the engine interprets it.
     */
    fun runEngineQuery(text: String) {
        val query = text.trim()
        if (query.isEmpty()) {
            clearEngineQuery()
            return
        }
        val current = engine?.invoke()
        if (current == null) {
            _queryState.value = OutlineQueryState.Unavailable
            return
        }
        queryJob?.cancel()
        _queryState.value = OutlineQueryState.Loading(query)
        queryJob = viewModelScope.launch {
            // Readiness (and a restore, if needed) shares the caller's budget
            // with the query itself (S-063 FR-3.4).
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
                _queryState.value = OutlineQueryState.Failed(error.message)
                return@launch
            }
            _queryState.value = when {
                unavailable -> OutlineQueryState.Unavailable
                result == null -> OutlineQueryState.Failed("Engine timeout")
                result is EngineResult.Success -> OutlineQueryState.Results(
                    query = query,
                    items = result.value.items,
                    truncated = result.value.truncated,
                )

                else -> when ((result as EngineResult.Failure).error.code) {
                    EmacsErrorCode.METHOD_NOT_FOUND.code -> OutlineQueryState.Unavailable
                    else -> OutlineQueryState.Failed(result.error.message)
                }
            }
        }
    }

    /** Drops the engine query result; the native outline is unaffected. */
    fun clearEngineQuery() {
        queryJob?.cancel()
        _queryState.value = OutlineQueryState.Idle
    }

    /**
     * Enters (`id != null`) or leaves (`null`) the «tap a row» target mode of
     * the M-x palette (S-038 FR-T2/FR-T3, T-209).
     *
     * Leaving the mode — «Отмена», system Back, a row tap that ran the command
     * or another command — is journalled as `ui.mx.cancel` with the command id
     * that was waiting (the query of the palette is never logged, FR-M4).
     */
    fun setPendingCommand(id: String?) {
        val previous = _pendingCommandId.value
        if (previous != null && previous != id) {
            AppLog.event("ui.mx.cancel", attributes = mapOf("id" to previous))
        }
        _pendingCommandId.value = id
    }

    fun retry() {
        load()
    }

    /** S-046 FR-3: best-effort flush of the current folding snapshot to the
     * `.el` store on screen ON_STOP (leaving the file / background / kill).
     * Delegates to the store's own scope ([FoldingStateStore.flushAsync]) so the
     * write survives this ViewModel being cleared immediately after ON_STOP. */
    fun flushFoldingStore() {
        foldingStore?.flushAsync()
    }

    /** Collapses/expands one headline; descendants follow the folding model. */
    fun toggleFolding(headline: Headline) {
        AppLog.event(
            "ui.outline.fold",
            attributes = mapOf("line" to headline.startLine.toString()),
        )
        _folding.value = _folding.value.toggle(headline)
        foldingStore?.scheduleWrite(relativePath, _folding.value) // S-046 FR-2
    }

    /** Collapses every parent of the currently loaded document. */
    fun collapseAll() {
        val document = (state.value as? OutlineState.Loaded)?.document ?: return
        AppLog.measure(PERF_OUTLINE_COLLAPSE_ALL) {
            _folding.value = _folding.value.collapseAll(document)
        }
        foldingStore?.scheduleWrite(relativePath, _folding.value) // S-046 FR-2
    }

    /** Expands every headline of the currently loaded document. */
    fun expandAll() {
        AppLog.measure(PERF_OUTLINE_EXPAND_ALL) {
            _folding.value = _folding.value.expandAll()
        }
        foldingStore?.scheduleWrite(relativePath, _folding.value) // S-046 FR-2
    }

    /** Replaces the sparse-tree filter; the focus (if any) is preserved. */
    fun setFilter(filter: OutlineFilter) {
        narrowingSession.setFilter(relativePath, filter)
        // S-040 FR-4 (T-231): an active sparse filter shows its matches —
        // expand the tree (pattern org-sparse-tree/org-show-branches).
        // Clearing the filter does not replay STARTUP (folding stays as is).
        if (filter.isActive) {
            _folding.value = FoldingState()
            foldingStore?.scheduleWrite(relativePath, _folding.value) // S-046 FR-2
        }
        _focusLost.value = false
        syncNarrowing()
    }

    /** Focuses the subtree of [headline] (S-012 FR-3, S-017 FR-2). */
    fun focusTo(headline: Headline) {
        narrowingSession.setFocus(relativePath, headline.asFocus(), headline.focusRange())
        _focusLost.value = false
        syncNarrowing()
    }

    /** Focuses [headline], or clears the focus when it is already focused. */
    fun toggleFocus(headline: Headline) {
        val anchor = headline.asFocus()
        AppLog.event(
            "ui.outline.focus",
            attributes = mapOf("line" to headline.startLine.toString()),
        )
        if (narrowingSession.current(relativePath).focus == anchor) {
            // Widen: the filter stays active (S-017 FR-7, OQ-031 default).
            // S-043 FR-8 (T-253): the line is remembered BEFORE the reset —
            // the full list then scrolls to this task instead of the file start.
            narrowingSession.clearFocus(relativePath)
            _scrollAnchor.value = anchor.startLine
        } else {
            narrowingSession.setFocus(relativePath, anchor, headline.focusRange())
        }
        _focusLost.value = false
        syncNarrowing()
    }

    /**
     * Focuses the headline at the 0-based [startLine] of the loaded document
     * (S-012 FR-9). A `null` or non-headline line leaves the state unchanged.
     */
    fun focusToStartLine(startLine: Int?) {
        val line = startLine ?: return
        val document = (state.value as? OutlineState.Loaded)?.document ?: return
        val headline = findHeadline(document.roots, line) ?: return
        focusTo(headline)
    }

    /** Drops both the filter and the focus — "show the whole file". */
    fun clearNarrowing() {
        val current = narrowingSession.current(relativePath)
        if (current.isActive) {
            // S-043 FR-8 (T-253): the anchor is taken BEFORE the reset. With a
            // focus it is the focused headline (the narrowed root); with a
            // filter only it is the first visible row (S-043 §7) — the full
            // list then scrolls to that line instead of the file start.
            _scrollAnchor.value = current.focus?.startLine ?: firstVisibleStartLine()
        }
        narrowingSession.clear(relativePath)
        _focusLost.value = false
        syncNarrowing()
    }

    /**
     * 0-based line of the first row the outline currently shows, or `null`.
     * Used only as the widen anchor of a filter-only narrowing (T-253).
     */
    private fun firstVisibleStartLine(): Int? =
        visibleRows(_state.value, _narrowing.value, _folding.value)
            .firstOrNull()?.headline?.startLine

    /**
     * Cancels the narrowing of this file (focus **and** filter) — the system
     * Back button does it instead of leaving the file (S-019 FR-7).
     *
     * @return `true` when a narrowing was active and got cancelled, `false`
     *   when there was nothing to cancel (the caller leaves the file).
     */
    fun cancelNarrowing(): Boolean {
        if (!narrowingSession.current(relativePath).isActive) return false
        clearNarrowing()
        return true
    }

    private fun syncNarrowing() {
        _narrowing.value = narrowingSession.current(relativePath).asOutlineNarrowing()
    }

    /** Resolves an Org link in the context of this file (T-053). */
    fun resolveLink(link: OrgLink): ResolvedLink =
        LinkResolver.resolve(link, relativePath)

    /**
     * Resolves an `id:` link through the Room index (S-009 §18 FR-ID5/ID6,
     * T-234). The repository runs the query on the IO dispatcher; the outcome
     * is journalled as `ui.link.id` — the UUID and the target path are NEVER
     * part of the journal (privacy, the S-038 §9 pattern).
     */
    suspend fun resolveIdLink(id: String): IdResolution {
        val resolution = idLinkRepository?.resolve(id) ?: IdResolution.NotFound
        AppLog.event(
            "ui.link.id",
            attributes = mapOf(
                "outcome" to if (resolution is IdResolution.Found) "found" else "not_found",
            ),
        )
        return resolution
    }

    /** 0-based line of a headline title in the loaded document, or `null`. */
    fun headlineLine(title: String): Int? {
        val document = (state.value as? OutlineState.Loaded)?.document ?: return null
        val normalized = title.trim()
        if (normalized.isEmpty()) return null
        fun walk(headlines: List<Headline>): Int? {
            for (headline in headlines) {
                if (headline.title == normalized) return headline.startLine
                walk(headline.children)?.let { return it }
            }
            return null
        }
        walk(document.roots)?.let { return it }

        fun walkIgnoreCase(headlines: List<Headline>): Int? {
            for (headline in headlines) {
                if (headline.title.equals(normalized, ignoreCase = true)) {
                    return headline.startLine
                }
                walkIgnoreCase(headline.children)?.let { return it }
            }
            return null
        }
        return walkIgnoreCase(document.roots)
    }

    companion object {
        private const val PERF_OUTLINE_LOAD = "perf.outline.load"
        private const val PERF_OUTLINE_QUERY = "perf.outline.query"
        private const val PERF_OUTLINE_COLLAPSE_ALL = "perf.outline.collapse_all"
        private const val PERF_OUTLINE_EXPAND_ALL = "perf.outline.expand_all"

        /** Metrics moved from the UI (S-036 NFR-1, T-198). */
        private const val PERF_OUTLINE_NARROW = "perf.outline.narrow"
        private const val PERF_OUTLINE_FLATTEN = "perf.outline.flatten"

        /** Journal value for an absent TODO keyword (FR-T1: `from`/`to`). */
        private const val NONE = "none"

        /** Property key of `org-id-get-create`, matched ignoreCase (FR-ID7). */
        private const val ID_PROPERTY_KEY = "ID"

        /** Manual DI (OQ-009): the route supplies the path and repository. */
        fun factory(
            relativePath: String,
            repository: OutlineDocumentRepository,
            narrowingSession: NarrowingSession,
            clockRepository: ClockRepository? = null,
            todoCycleRepository: TodoCycleRepository? = null,
            planningRepository: PlanningRepository? = null,
            idLinkRepository: IdLinkRepository? = null,
            propertiesRepository: PropertiesRepository? = null,
            engine: (() -> EmacsEngine)? = null,
            initialStartLine: Int? = null,
            initialFocus: Boolean = true,
            fallbackTodoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
            bufferRegistry: BufferRegistry? = null,
            foldingStore: FoldingStateStore? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(OutlineViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return OutlineViewModel(
                    relativePath = relativePath,
                    repository = repository,
                    narrowingSession = narrowingSession,
                    clockRepository = clockRepository,
                    todoCycleRepository = todoCycleRepository,
                    planningRepository = planningRepository,
                    idLinkRepository = idLinkRepository,
                    propertiesRepository = propertiesRepository,
                    engine = engine,
                    initialStartLine = initialStartLine,
                    initialFocus = initialFocus,
                    fallbackTodoKeywords = fallbackTodoKeywords,
                    bufferRegistry = bufferRegistry,
                    foldingStore = foldingStore,
                ) as T
            }
        }
    }
}
