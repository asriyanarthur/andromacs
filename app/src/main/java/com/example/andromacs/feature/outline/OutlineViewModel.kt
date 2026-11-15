package com.example.andromacs.feature.outline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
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
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgLink
import com.example.andromacs.core.parser.OutlineEntry
import com.example.andromacs.core.parser.OutlineFilter
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.OutlineNarrowing
import com.example.andromacs.core.parser.OutlineSelection
import com.example.andromacs.core.parser.OutlineTree
import com.example.andromacs.core.parser.ParserUnavailableException
import com.example.andromacs.core.parser.resolveFocus
import com.example.andromacs.feature.clock.ClockFailure
import com.example.andromacs.feature.clock.ClockOutcome
import com.example.andromacs.feature.clock.ClockRepository
import java.time.Duration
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
    private val engine: (() -> EmacsEngine)? = null,
    private val engineTimeoutMillis: Long = 3_000,
    private val initialStartLine: Int? = null,
    /**
     * `true` — [initialStartLine] narrows the tree on open; `false` — only the
     * UI scrolls to the line, the file opens whole (S-032 FR-B1/FR-B2).
     */
    private val initialFocus: Boolean = true,
) : ViewModel() {

    private val _state = MutableStateFlow<OutlineState>(OutlineState.Loading)

    val state: StateFlow<OutlineState> = _state.asStateFlow()

    private val _folding = MutableStateFlow(FoldingState())

    /**
     * In-memory folding state (OQ-006 default: not persisted; persistence is
     * M4+). It is reset whenever the document is (re)loaded.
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

    private val _selection = MutableStateFlow<Int?>(null)

    /**
     * 0-based `startLine` of the selected outline row — the Emacs `point`
     * analogue (S-036 FR-B1/FR-B7). Not persisted (OQ-006).
     */
    val selection: StateFlow<Int?> = _selection.asStateFlow()

    /**
     * Visible rows of the loaded outline: narrowing first, folding second
     * (S-012 FR-5, S-036 FR-B1). Recomputed only when the state, narrowing or
     * folding change (NFR-2); the measures stay as they were in the UI
     * (NFR-1/T-198 AC-1). Empty outside `Loaded` (FR-B7).
     */
    val rows: StateFlow<List<OutlineEntry>> =
        combine(_state, _narrowing, _folding) { state, narrowing, folding ->
            visibleRows(state, narrowing, folding)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Flattened rows of a state (measure-only duplicates are avoided: [load]
     * reuses this for the initial selection).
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
                _narrowing.value =
                    (states[relativePath] ?: FileNarrowing()).asOutlineNarrowing()
            }
        }
        // All selection mutations go through this one collector, so a fast
        // toggle/move cannot race (T-198 risks). `rows` conflates equal
        // recomputations, so [load] re-initializes the selection explicitly.
        viewModelScope.launch {
            rows.collect { entries ->
                val document = (state.value as? OutlineState.Loaded)?.document
                _selection.value = when {
                    entries.isEmpty() || document == null -> null
                    _selection.value == null -> OutlineSelection.initial(entries, initialStartLine)
                    else -> OutlineSelection.resolveVisible(
                        document.roots,
                        entries,
                        _selection.value,
                    )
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

    private val _queryState = MutableStateFlow<OutlineQueryState>(OutlineQueryState.Idle)

    /**
     * Result of the last `outline/query` call (S-011). The outline itself is
     * never replaced: the engine answer is an additional way to jump to a
     * headline, so a failing engine cannot hide the document (ADR-0005).
     */
    val queryState: StateFlow<OutlineQueryState> = _queryState.asStateFlow()

    private var queryJob: Job? = null

    private var loadJob: Job? = null

    /** Starts (or restarts) loading; a previous load is cancelled. */
    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = OutlineState.Loading
            _folding.value = FoldingState()
            // A reload re-initializes the selection (S-036 FR-B2/TC-6).
            _selection.value = null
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

            _state.value = when (result) {
                is OutlineLoadResult.Loaded -> OutlineState.Loaded(
                    document = result.document,
                    rawText = result.rawText,
                )
                is OutlineLoadResult.Failure -> {
                    AppLog.event("error.outline.load", EventKind.ERROR)
                    OutlineState.Error(result.reason, result.message)
                }
            }
            if (result is OutlineLoadResult.Loaded) {
                refreshClockTotals()
                reapplyNarrowing(result.document)
                // S-036 FR-B2/TC-6: the initial selection is re-applied on
                // every load. It cannot rely on the `rows` collector alone —
                // a reload often recomputes an equal list, which the flow
                // conflates, so the collector would never re-run.
                _selection.value = OutlineSelection.initial(
                    visibleRows(_state.value, _narrowing.value, _folding.value),
                    initialStartLine,
                )
            }
        }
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
            val result: EngineResult<OutlineQueryResult>? = try {
                if (current.availability.first() != EngineAvailability.AVAILABLE) {
                    _queryState.value = OutlineQueryState.Unavailable
                    return@launch
                }
                withContext(ioDispatcher) {
                    AppLog.measureSuspend(PERF_OUTLINE_QUERY) {
                        withTimeoutOrNull(engineTimeoutMillis) {
                            current.outlineQuery(
                                OutlineQueryParams(path = relativePath, query = query),
                                engineTimeoutMillis.milliseconds,
                            )
                        }
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _queryState.value = OutlineQueryState.Failed(error.message)
                return@launch
            }
            _queryState.value = when (result) {
                null -> OutlineQueryState.Failed("Engine timeout")
                is EngineResult.Success -> OutlineQueryState.Results(
                    query = query,
                    items = result.value.items,
                    truncated = result.value.truncated,
                )

                is EngineResult.Failure -> when (result.error.code) {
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

    fun retry() {
        load()
    }

    /** Collapses/expands one headline; descendants follow the folding model. */
    fun toggleFolding(headline: Headline) {
        AppLog.event(
            "ui.outline.fold",
            attributes = mapOf("line" to headline.startLine.toString()),
        )
        _folding.value = _folding.value.toggle(headline)
    }

    /** Collapses every parent of the currently loaded document. */
    fun collapseAll() {
        val document = (state.value as? OutlineState.Loaded)?.document ?: return
        AppLog.measure(PERF_OUTLINE_COLLAPSE_ALL) {
            _folding.value = _folding.value.collapseAll(document)
        }
    }

    /** Expands every headline of the currently loaded document. */
    fun expandAll() {
        AppLog.measure(PERF_OUTLINE_EXPAND_ALL) {
            _folding.value = _folding.value.expandAll()
        }
    }

    /**
     * Moves the selection by [delta] visible rows (S-036 FR-B3): it never wraps
     * around and stays put on the first/last row. [source] is the input origin
     * (`hardware`/`keybar`, FR-F1).
     */
    fun moveSelection(delta: Int, source: String) {
        if (delta == 0) return
        val next = OutlineSelection.move(rows.value, _selection.value, delta)
        _selection.value = next
        AppLog.event(
            "ui.outline.key",
            attributes = mapOf(
                "key" to if (delta < 0) "up" else "down",
                "source" to source,
            ),
        )
    }

    /**
     * `Tab` on the selected row (S-036 FR-C1/FR-C2): toggles the selected
     * subtree when the headline has children; otherwise it is a no-op logged
     * with `outcome=no_children`.
     */
    fun cycleFoldingSelected(source: String) {
        val selectedLine = _selection.value ?: return
        val entry = rows.value.firstOrNull { row ->
            row.headline.startLine == selectedLine
        } ?: return
        if (!entry.hasChildren) {
            AppLog.event(
                "ui.outline.key",
                attributes = mapOf(
                    "key" to "tab",
                    "source" to source,
                    "outcome" to "no_children",
                ),
            )
            return
        }
        toggleFolding(entry.headline)
        AppLog.event(
            "ui.outline.key",
            attributes = mapOf(
                "key" to "tab",
                "source" to source,
                "line" to selectedLine.toString(),
            ),
        )
    }

    /**
     * `Shift+Tab` — the global two-stage cycle (S-036 FR-C3): collapse all
     * when at least one parent is expanded, otherwise expand all. The menu
     * events (`ui.outline.collapse_all`/`expand_all`) stay where they are
     * (FR-F2), so only the key press is logged here.
     */
    fun cycleGlobalFolding(source: String) {
        val document = (state.value as? OutlineState.Loaded)?.document ?: return
        AppLog.event(
            "ui.outline.key",
            attributes = mapOf(
                "key" to "shift_tab",
                "source" to source,
            ),
        )
        if (folding.value.allParentsCollapsed(document)) {
            expandAll()
        } else {
            collapseAll()
        }
    }

    /** Replaces the sparse-tree filter; the focus (if any) is preserved. */
    fun setFilter(filter: OutlineFilter) {
        narrowingSession.setFilter(relativePath, filter)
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
            narrowingSession.clearFocus(relativePath)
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
        narrowingSession.clear(relativePath)
        _focusLost.value = false
        syncNarrowing()
    }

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

        /** Manual DI (OQ-009): the route supplies the path and repository. */
        fun factory(
            relativePath: String,
            repository: OutlineDocumentRepository,
            narrowingSession: NarrowingSession,
            clockRepository: ClockRepository? = null,
            engine: (() -> EmacsEngine)? = null,
            initialStartLine: Int? = null,
            initialFocus: Boolean = true,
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
                    engine = engine,
                    initialStartLine = initialStartLine,
                    initialFocus = initialFocus,
                ) as T
            }
        }
    }
}
