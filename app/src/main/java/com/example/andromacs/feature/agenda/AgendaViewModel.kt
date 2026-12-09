package com.example.andromacs.feature.agenda

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.ListBuffer
import com.example.andromacs.core.emacs.AgendaSource
import com.example.andromacs.core.emacs.EmacsAgendaSource
import com.example.andromacs.core.emacs.EmacsAgendaLoad
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.parser.AgendaFilter
import com.example.andromacs.core.parser.AgendaFilters
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaDayGroup
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.core.parser.AgendaSectionData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** Why a custom org-query could not be shown (T-055). */
enum class AgendaQueryProblem {
    ENGINE_UNAVAILABLE,
    MIRROR_STALE,
    QUERY_FAILED,
}

/** UI state of the agenda screen (S-007, T-039; S-043 FR-13, T-249/T-275). */
data class AgendaUiState(
    /**
     * View mode (S-043 FR-13, ред. T-275): «Даты» (default) / «Неделя» /
     * «Список». «Даты» — как org-agenda: только датированные записи
     * (просроченные под своими датами) в окне недели + просрочка.
     */
    val viewMode: AgendaViewMode = AgendaViewMode.DATES,
    /**
     * Week navigation offset (S-043 FR-13, T-249): the WEEK window is built
     * from `today + 7*offset`; OVERDUE/TODAY always count from the real
     * [today]. «Список» ignores the offset; «Даты» follows the loaded window.
     */
    val weekOffset: Int = 0,
    val groups: AgendaGroups = AgendaGroups(),
    val loading: Boolean = true,
    val errorMessage: String? = null,
    /** Which path produced [groups] (T-048); the UI labels it. */
    val source: AgendaSource = AgendaSource.NATIVE,
    /** Engine was tried but failed/timed out; native results are shown. */
    val engineError: Boolean = false,
    /** Engine skipped because the mirror is not synchronized with it (T-049). */
    val engineStale: Boolean = false,
    /** Engine answered with a prefix only (S-011/OQ-016): the list is incomplete. */
    val truncated: Boolean = false,
    /** Client-side filters (T-055); empty = M6 behaviour. */
    val filter: AgendaFilter = AgendaFilter(),
    val availableTodoKeywords: List<String> = emptyList(),
    val availableTags: List<String> = emptyList(),
    /** Last submitted custom query and whether it produced [groups]. */
    val query: String = "",
    val queryActive: Boolean = false,
    val queryProblem: AgendaQueryProblem? = null,
    /**
     * Sections collapsed by the user (S-023): the rows are hidden, the header
     * with the count stays. Remembered within the session (like the filters),
     * so a collapsed "Просрочено" stays collapsed while the user works.
     *
     * At the start of the session "Просрочено" is collapsed (T-130): the
     * overdue list is long and it pushes "Сегодня" off the screen — the task
     * the user has just moved to today is then not visible at all. The user
     * expands the section with one tap.
     */
    val collapsedSections: Set<AgendaSection> = emptySet(),
    /**
     * Reference date of the last load (S-031 FR-D1): the overdue tag is
     * counted from it, so the rows never depend on the wall clock.
     */
    val today: LocalDate = LocalDate.now(),
    /**
     * Wall-clock time of the `now` line of the week view (S-055 FR-G2): set
     * by the last load next to [today], `null` — no `now` line (tests,
     * engine-query refreshes that keep the previous layout).
     */
    val now: LocalTime? = null,
    /**
     * Character point of the agenda buffer (S-061 FR-3, T-352): an offset into
     * the canonical line text ([AgendaBufferText]), `0` on an empty buffer.
     * Lives in the state so it survives reloads, view-mode switches and filters
     * (re-anchored by entry identity, S-053 FR-8); the screen projects it to a
     * row/column for the caret span and the keyboard layer moves it.
     */
    val point: Int = 0,
    /**
     * Mark offset of the agenda region (S-059 FR-3, S-061 FR-3): `null` — no
     * region. The region is `[min(mark, point), max(mark, point))` in buffer
     * characters; `M-w` copies that text. Cleared on a data/layout rebuild.
     */
    val mark: Int? = null,
) {
    /**
     * Sections visible in the selected view mode (T-249); empty sections are
     * omitted. [AgendaViewMode.DATES] has no sections (T-275): that view is
     * rendered entirely by [AgendaLayout.items] (S-055), undated entries stay
     * in WEEK/LIST.
     */
    val sections: List<AgendaSectionData>
        get() = AgendaPresentation.sections(groups, viewMode, weekOffset, today)

    /**
     * Dated groups of the «Даты» view (T-249/T-275) — a compatibility view for
     * the empty-state helpers; the screen renders [AgendaLayout.items] only
     * (S-055), so a change here does not affect the rendered order.
     */
    val dateGroups: List<AgendaDayGroup>
        get() = AgendaPresentation.dateGroups(groups, viewMode, weekOffset, today)

    /** No row to render — derived from the single layout of the screen (D-4). */
    val isEmpty: Boolean
        get() = !loading && errorMessage == null && AgendaLayout.isEmpty(this)
}

/**
 * The default agenda view is always native (S-042 FR-2, T-246): [refresh]
 * loads [AgendaRepository] directly, whatever the engine availability — the
 * semantics live in the native model (ADR-0017 §4). Emacs serves only custom
 * org-queries ([runQuery], T-055), so the agenda is never blocked by it
 * (ADR-0024).
 *
 * `today` is injected for deterministic tests; the app uses the device-local
 * date. Switching mode is local and does not reload; [refresh] reloads on IO.
 *
 * **The refresh trigger lives here, not in the screen** (T-129): the ViewModel
 * is activity-scoped, so it survives the screen switch. The index pass that
 * follows a save finishes *while the agenda is off-screen* — the event must
 * not be lost, otherwise the agenda keeps the old date until the next reload.
 * The screen still asks for the first load ([refresh] on entry).
 */
class AgendaViewModel(
    private val repository: AgendaRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    /** Clock of the week-view `now` line (S-055 FR-G2); tests inject it. */
    private val nowProvider: () -> LocalTime = { LocalTime.now() },
    private val emacsAgendaSource: EmacsAgendaSource? = null,
    /** Completed index passes (T-129); `null` → no subscription (tests). */
    private val indexStatusStore: IndexStatusStore? = null,
    /** Mirror syncs (T-040/T-129); `null` → no subscription (tests). */
    private val mirrorStatusStore: MirrorStatusStore? = null,
    /** Locale of the day headers in the buffer text (S-061 FR-2, T-352). */
    private var locale: Locale = Locale.getDefault(),
    /**
     * Section titles of the buffer's section-header lines (S-061 FR-2). The
     * route injects the resolved resources; the default keeps tests pure.
     * Updated by [updateLocale] on configuration change (review T-352 D-6).
     */
    private var sectionTitleOf: (AgendaSection) -> String = AgendaBufferText::defaultSectionTitle,
) : ViewModel() {

    private val _state = MutableStateFlow(
        // T-130: «Просрочено» свёрнуто по умолчанию — иначе длинный список
        // просроченных выталкивает «Сегодня» за экран.
        AgendaUiState(collapsedSections = DEFAULT_COLLAPSED_SECTIONS),
    )

    val state: StateFlow<AgendaUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var refreshDebounceJob: Job? = null

    /**
     * Memoized layout + buffer of the last seen state (S-061 FR-2/NFR-2,
     * T-352): rebuilt only when a layout-affecting field changes (data, view,
     * week, day, `now`, folding) — never on a keystroke. The screen builds the
     * same buffer from the same pure builder, so render and navigation agree.
     */
    private data class LayoutKey(
        val groups: AgendaGroups,
        val viewMode: AgendaViewMode,
        val weekOffset: Int,
        val today: LocalDate,
        val now: LocalTime?,
        val collapsed: Set<AgendaSection>,
    )

    private var cachedKey: LayoutKey? = null
    private var cachedItems: List<AgendaLayoutItem> = emptyList()
    private var cachedBuffer: ListBuffer = ListBuffer(emptyList())
    private var cachedRowLines: List<Int> = emptyList()

    private fun ensureCache(state: AgendaUiState) {
        val key = LayoutKey(
            state.groups, state.viewMode, state.weekOffset,
            state.today, state.now, state.collapsedSections,
        )
        if (cachedKey != key) {
            cachedItems = AgendaLayout.items(state)
            cachedBuffer = ListBuffer(
                AgendaBufferText.lines(cachedItems, state, locale, sectionTitleOf),
            )
            cachedRowLines = AgendaBufferText.rowLineIndices(cachedItems)
            cachedKey = key
        }
    }

    /** Layout items of [state] (memoized). */
    fun layoutOf(state: AgendaUiState): List<AgendaLayoutItem> {
        ensureCache(state); return cachedItems
    }

    /** Character buffer of [state] (memoized). */
    fun bufferOf(state: AgendaUiState): ListBuffer {
        ensureCache(state); return cachedBuffer
    }

    /** Buffer-line indices of the task rows of [state] (memoized). */
    fun rowLineIndicesOf(state: AgendaUiState): List<Int> {
        ensureCache(state); return cachedRowLines
    }

    /** Goal column of consecutive vertical moves (Emacs semantics, S-047). */
    private var goalColumn: Int? = null

    /**
     * Configuration change (review T-352 D-6): the VM outlives the composition
     * (ViewModelStore), but the buffer's locale/section titles must follow the
     * screen — otherwise after a language switch the VM offsets and the screen
     * buffer diverge (S-061 FR-2: render and navigation agree). The layout is
     * unchanged, only header strings differ: point reanchors at the same buffer
     * line with the column clamped, mark drops (S-061 §8).
     */
    fun updateLocale(locale: Locale, sectionTitleOf: (AgendaSection) -> String) {
        if (locale == this.locale && sectionTitleOf === this.sectionTitleOf) return
        val previous = _state.value
        val prevPos = bufferOf(previous).positionOf(previous.point)
        this.locale = locale
        this.sectionTitleOf = sectionTitleOf
        cachedKey = null
        val nextBuffer = bufferOf(previous)
        val point = if (prevPos.row >= nextBuffer.lineCount) {
            nextBuffer.clamp(previous.point)
        } else {
            nextBuffer.offsetOf(prevPos.row, minOf(prevPos.col, nextBuffer.lineLength(prevPos.row)))
        }
        goalColumn = null
        _state.value = previous.copy(point = point, mark = null)
    }

    /**
     * Monotonic count of subscription invalidations (index pass / mirror sync)
     * raised by [scheduleRefresh] (S-042 FR-3, T-247 round 2). A successful
     * [refresh] records the count it observed *before reading data*
     * ([loadedSeq]); the trailing reload fires only while
     * `invalidationSeq != loadedSeq` — i.e. an invalidation arrived **after**
     * the last load started reading. This closes the freshness race: an index
     * pass finishing *during* a load is not absorbed by that (stale) load, so
     * the last event is never lost (FR-3.3, T-129), while invalidations raised
     * *before* the read coalesce into the leading load (FR-3.1).
     */
    private var invalidationSeq = 0

    /** [invalidationSeq] snapshot of the last successful load (before its read). */
    private var loadedSeq = 0

    /**
     * Number of weeks covered by the last successful load (T-249): forward
     * week navigation beyond this span needs a wider native reload; backward
     * navigation is served from OVERDUE (the past is always loaded).
     */
    private var loadedWeekSpan = 1

    init {
        val indexStatus = indexStatusStore?.status
        val mirrorStatus = mirrorStatusStore?.status
        if (indexStatus != null || mirrorStatus != null) {
            viewModelScope.launch {
                merge(
                    indexStatus
                        ?.drop(1)
                        ?.filter { status -> !status.running }
                        ?.map { Unit }
                        ?: emptyFlow(),
                    mirrorStatus
                        ?.drop(1)
                        ?.filterNotNull()
                        ?.map { Unit }
                        ?: emptyFlow(),
                ).collect { scheduleRefresh() }
            }
        }
    }

    private fun Set<String>.toggle(value: String): Set<String> =
        if (contains(value)) this - value else this + value

    /** Last unfiltered groups; filters are applied to this snapshot (T-055). */
    private var baseGroups: AgendaGroups = AgendaGroups()

    /**
     * Reloads the default agenda view — always through the native repository
     * (S-042 FR-2.1, T-246): the engine is never called here, whatever its
     * availability. A refresh also leaves query mode; filters are applied to
     * the loaded groups client-side (T-055).
     *
     * This is the **leading edge** of the refresh coalescing (S-042 FR-3,
     * T-247): it loads immediately (first frame ≤100 ms, FR-3.4) and supersedes
     * any pending subscription debounce. The load snapshots [invalidationSeq]
     * *before reading data* ([loadedSeq]): invalidations raised before the read
     * are absorbed (a tight start-up burst coalesces into one query, FR-3.1),
     * but an index pass finishing *during* the read leaves
     * `invalidationSeq != loadedSeq`, so [scheduleRefresh] fires a trailing
     * reload and the last event is never lost (FR-3.3, T-129).
     */
    fun refresh(previousForReanchor: AgendaUiState? = null) {
        // D-1 (ревью M83): reanchor читает previous-раскладку КАК ОНА БЫЛА на
        // экране — снимок на входе, ДО мутаций loading/today/now. shiftWeek
        // передаёт снимок до смены weekOffset (иначе гибрид: новый offset +
        // старые groups — проекция offset плывёт на чужие строки).
        val reanchorBase = previousForReanchor ?: _state.value
        refreshDebounceJob?.cancel()
        refreshDebounceJob = null
        loadJob?.cancel()
        _state.value = _state.value.copy(
            loading = true,
            errorMessage = null,
            truncated = false,
            query = "",
            queryActive = false,
            queryProblem = null,
        )
        loadJob = viewModelScope.launch {
            // T-247 round 2 (FR-3.3): snapshot BEFORE the read — data reflects
            // invalidations up to this point only; later ones need a trailing reload.
            val seqAtStart = invalidationSeq
            val today = todayProvider()
            // S-031 FR-D1: the overdue tags count from this very date.
            // S-055 FR-G2: the week view's `now` line is the load's clock.
            _state.value = _state.value.copy(today = today, now = nowProvider())
            val filter = _state.value.filter
            // T-249 (S-043 FR-13): forward week navigation widens the loaded
            // window (today + 7*max(1, offset+1)); overdue/today stay anchored
            // to the real today. The presentation shifts only THIS_WEEK.
            val weekSpan = maxOf(1, _state.value.weekOffset + 1)
            val weekEnd = today.plusDays(7L * weekSpan)
            val groups = try {
                AppLog.measureSuspend(PERF_AGENDA_QUERY) {
                    // S-042 FR-2.1 (T-246): the default view is always native —
                    // AgendaLoader/EmacsAgendaSource.load are never called here;
                    // Emacs serves only custom org-queries (runQuery, T-055).
                    withContext(ioDispatcher) { repository.load(today, weekEnd) }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            if (groups == null) {
                AppLog.event("error.agenda.query", EventKind.ERROR)
                _state.value = _state.value.copy(
                    loading = false,
                    errorMessage = "Agenda failed",
                )
                return@launch
            }
            // T-247 (FR-3.1/FR-3.3): this load reflects invalidations raised up to
            // seqAtStart (before its read). Events raised during/after the read
            // keep invalidationSeq ahead → scheduleRefresh fires the trailing reload.
            loadedSeq = seqAtStart
            loadedWeekSpan = weekSpan
            baseGroups = groups
            val filtered = AgendaFilters.apply(groups, filter)
            _state.value = reanchored(
                previous = reanchorBase,
                next = _state.value.copy(
                    loading = false,
                    groups = filtered,
                    errorMessage = null,
                    source = AgendaSource.NATIVE,
                    engineError = false,
                    engineStale = false,
                    truncated = false,
                    availableTodoKeywords = AgendaFilters.availableTodoKeywords(groups),
                    availableTags = AgendaFilters.availableTags(groups),
                ),
            )
            // T-131: log what the user actually sees (post-filter section counts).
            AppLog.event(
                "perf.agenda.sections",
                attributes = mapOf(
                    "mode" to _state.value.viewMode.name.lowercase(),
                    "week_offset" to _state.value.weekOffset.toString(),
                    "overdue" to filtered.overdueCount.toString(),
                    "today" to filtered.todayCount.toString(),
                    "this_week" to filtered.thisWeekCount.toString(),
                    "no_date" to filtered.noDateCount.toString(),
                    "past_body" to filtered.pastBodyCount.toString(),
                    "total" to filtered.totalCount.toString(),
                    "filtered" to filter.isActive.toString(),
                ),
            )
        }
    }

    fun toggleTodoKeyword(keyword: String) {
        val filter = _state.value.filter
        applyFilter(filter.copy(todoKeywords = filter.todoKeywords.toggle(keyword)))
    }

    fun toggleTag(tag: String) {
        val filter = _state.value.filter
        applyFilter(filter.copy(tags = filter.tags.toggle(tag)))
    }

    fun clearFilters() {
        if (!_state.value.filter.isActive) return
        applyFilter(AgendaFilter())
    }

    private fun applyFilter(filter: AgendaFilter) {
        val previous = _state.value
        _state.value = reanchored(
            previous = previous,
            next = previous.copy(
                filter = filter,
                groups = AgendaFilters.apply(baseGroups, filter),
            ),
        )
        // A tag change reloads the groups; the default view is native (S-042).
        if (previous.filter.tags != filter.tags) refresh()
    }

    /**
     * Runs a custom org-query through the engine (T-055). Only the query string
     * is sent; failures keep the native filtered list and explain why.
     */
    fun runQuery(text: String) {
        val query = text.trim()
        if (query.isEmpty()) {
            clearQuery()
            return
        }
        val source = emacsAgendaSource
        if (source == null) {
            _state.value = _state.value.copy(
                query = query,
                queryActive = false,
                queryProblem = AgendaQueryProblem.ENGINE_UNAVAILABLE,
            )
            return
        }

        // T-247: a pending coalesced trailing reload must not interrupt query
        // mode — supersede it just like the running load (single-flight).
        refreshDebounceJob?.cancel()
        refreshDebounceJob = null
        loadedSeq = invalidationSeq
        loadJob?.cancel()
        _state.value = _state.value.copy(
            loading = true,
            errorMessage = null,
            truncated = false,
            query = query,
            queryProblem = null,
        )
        loadJob = viewModelScope.launch {
            val today = todayProvider()
            val result = try {
                AppLog.measureSuspend(PERF_AGENDA_QUERY) {
                    withContext(ioDispatcher) { source.loadQuery(query, today) }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                EmacsAgendaLoad.Failed("Query failed")
            }
            if (result is EmacsAgendaLoad.Failed) {
                AppLog.event("error.agenda.query", EventKind.ERROR)
            }

            _state.value = when (result) {
                is EmacsAgendaLoad.Loaded -> {
                    baseGroups = result.groups
                    // D-2 (S-053 review): the engine answer REPLACES the list —
                    // re-anchor point like refresh() does (FR-8/US-6),
                    // otherwise it dangles on a row that no longer exists.
                    reanchored(
                        previous = _state.value,
                        next = _state.value.copy(
                            loading = false,
                            groups = result.groups,
                            source = AgendaSource.EMACS,
                            engineError = false,
                            engineStale = false,
                            truncated = result.truncated,
                            queryActive = true,
                            queryProblem = null,
                            availableTodoKeywords =
                                AgendaFilters.availableTodoKeywords(result.groups),
                            availableTags = AgendaFilters.availableTags(result.groups),
                        ),
                    )
                }

                EmacsAgendaLoad.Unavailable -> _state.value.copy(
                    loading = false,
                    queryActive = false,
                    queryProblem = AgendaQueryProblem.ENGINE_UNAVAILABLE,
                )

                EmacsAgendaLoad.Stale -> _state.value.copy(
                    loading = false,
                    queryActive = false,
                    queryProblem = AgendaQueryProblem.MIRROR_STALE,
                )

                is EmacsAgendaLoad.Failed -> _state.value.copy(
                    loading = false,
                    queryActive = false,
                    queryProblem = AgendaQueryProblem.QUERY_FAILED,
                )
            }
        }
    }

    fun clearQuery() {
        _state.value = _state.value.copy(query = "", queryActive = false, queryProblem = null)
        refresh()
    }

    /**
     * Coalesces index/sync invalidation events into one reload (T-040, S-042
     * FR-3, T-247) — debounce window [REFRESH_DEBOUNCE_MS] + single-flight.
     *
     * Called by the ViewModel's own subscription to the index/mirror status
     * (T-129): the event may arrive while the agenda is off-screen, and the
     * reload must happen anyway — the state is ready when the screen opens.
     *
     * A running load is never cancelled (single-flight): the debounce waits for
     * it ([Job.join]) and then reloads only if `invalidationSeq != loadedSeq` —
     * i.e. an invalidation arrived after that load started reading. Invalidations
     * raised before the read coalesce into the leading [refresh] (one query,
     * FR-3.1); an index pass finishing during/after a load always triggers a
     * trailing reload (FR-3.3): no completed index pass / mirror sync is swallowed.
     */
    fun scheduleRefresh() {
        invalidationSeq++
        refreshDebounceJob?.cancel()
        refreshDebounceJob = viewModelScope.launch {
            delay(REFRESH_DEBOUNCE_MS)
            AppLog.event("perf.agenda.refresh_trigger", attributes = mapOf("source" to "subscription"))
            // T-131/T-246: the subscription fires after an index pass (e.g. an
            // in-app save). The default view is native always (S-042 FR-2.1),
            // so the freshly rebuilt index is what the user sees immediately —
            // the old forceNative flag is subsumed by that rule.
            loadJob?.join()
            if (invalidationSeq != loadedSeq) refresh()
        }
    }

    /** Selects the view mode (S-043 FR-13, T-249); local, no reload. */
    fun setViewMode(viewMode: AgendaViewMode) {
        if (_state.value.viewMode == viewMode) return
        AppLog.event(
            "ui.agenda.mode",
            attributes = mapOf("mode" to viewMode.name.lowercase()),
        )
        val previous = _state.value
        // S-053 FR-8 / S-061 FR-3: point follows its entry into the new mode.
        _state.value = reanchored(previous, previous.copy(viewMode = viewMode))
    }

    /** Week navigation (S-043 FR-13, T-249): one week back / forward. */
    fun prevWeek() = shiftWeek(-1)

    fun nextWeek() = shiftWeek(+1)

    /**
     * Shifts the week window. OVERDUE/TODAY never move (real today). The
     * native load window always matches `max(1, offset + 1)` weeks: a step
     * beyond the loaded span widens it, a step back shrinks it (otherwise the
     * widened THIS_WEEK would leak into the current week at offset 0). Both
     * are a cheap native reload (~30 ms, M55); in query mode the engine answer
     * is the view — the offset only shifts the presentation, no reload (it
     * would drop out of query mode).
     */
    private fun shiftWeek(delta: Int) {
        val previous = _state.value
        val offset = previous.weekOffset + delta
        val next = previous.copy(weekOffset = offset)
        _state.value = next
        AppLog.event(
            "ui.agenda.week_shift",
            attributes = mapOf("offset" to offset.toString()),
        )
        if (!next.queryActive && maxOf(1, offset + 1) != loadedWeekSpan) {
            refresh(previousForReanchor = previous)
        } else {
            _state.value = reanchored(previous, next)
        }
    }

    /**
     * Collapses/expands a section (S-023). The state lives in the ViewModel,
     * so it survives navigation (the agenda is the home screen now, S-022) and
     * refreshes of the data.
     *
     * The user's choice wins over the start-up default (T-130): "Просрочено"
     * starts collapsed, and the tap that expands it stays expanded until the
     * app is restarted.
     */
    fun toggleSection(section: AgendaSection) {
        AppLog.event(
            "ui.agenda.toggle_section",
            attributes = mapOf("section" to section.name.lowercase()),
        )
        val collapsed = _state.value.collapsedSections
        val previous = _state.value
        val next = previous.copy(
            collapsedSections = if (section in collapsed) {
                collapsed - section
            } else {
                collapsed + section
            },
        )
        // S-053 FR-8: collapsing hides the section's rows — point must not
        // stay on an invisible row.
        _state.value = reanchored(previous, next)
    }

    fun retry() {
        val current = _state.value
        if (current.query.isNotBlank() && (current.queryActive || current.queryProblem != null)) {
            runQuery(current.query)
        } else {
            refresh()
        }
    }

    // ---- Row cursor (S-053, T-288) --------------------------------------

    /**
     * Moves point by an Emacs motion (S-061 FR-3, T-352) over the buffer
     * offsets — `forward-char`/`backward-char`, `next-line`/`previous-line`
     * (goal column kept), `beginning/end-of-line`, `forward/backward-word`,
     * `beginning/end-of-buffer`. Pages (`C-v`/`M-v`) scroll the WINDOW and clamp
     * point separately (T-311, the screen's `pageCursor`).
     *
     * Journal: `ui.agenda.key command=<logName> source=…`, `boundary=true` when
     * point sat on an edge and did not move. An empty buffer is inert — nothing
     * moves and nothing is journalled (S-053 §7, D-6). No paths/titles (§9).
     * Returns the new point, or `null` when the buffer is empty.
     */
    fun move(
        command: EmacsMotion.Command,
        source: String = "hardware",
        pageLines: Int = 1,
    ): Int? {
        val current = _state.value
        val buffer = bufferOf(current)
        if (buffer.lineCount == 0) return null
        val before = current.point
        val result = EmacsMotion.move(
            document = buffer,
            offset = before,
            command = command,
            goalColumn = goalColumn,
            pageLines = pageLines,
        )
        goalColumn = result.goalColumn
        _state.value = current.copy(point = result.offset)
        AppLog.event(
            "ui.agenda.key",
            attributes = buildMap {
                put("command", command.logName)
                put("source", source)
                if (result.offset == before) put("boundary", "true")
            },
        )
        return result.offset
    }

    /**
     * Places point at a buffer [offset] (tap, search jump, page clamp — S-061
     * FR-4). Clamped to the buffer; does not touch mark (the caller clears it
     * for a tap/search jump, S-059 FR-2). Resets the vertical goal column.
     */
    fun setPoint(offset: Int) {
        val buffer = bufferOf(_state.value)
        goalColumn = null
        _state.value = _state.value.copy(point = buffer.clamp(offset))
    }

    /** Entry of the task row under point of [state] (S-053 FR-3), or `null`. */
    fun cursorEntryOf(state: AgendaUiState): com.example.andromacs.core.parser.AgendaEntry? {
        val line = bufferOf(state).rowOf(state.point)
        return (layoutOf(state).getOrNull(line) as? AgendaLayoutItem.Row)?.entry
    }

    // --- mark/region повестки (S-059 FR-3/FR-4, S-061 FR-3, T-352) -----------

    /**
     * `C-SPC` повестки (S-059 FR-2): mark = point (Emacs). Повторный снимает
     * регион (`deactivate-mark`). `false` — буфер пуст.
     */
    fun setMark(): Boolean {
        val current = _state.value
        if (bufferOf(current).lineCount == 0) return false
        if (current.mark != null) {
            _state.value = current.copy(mark = null)
            return true
        }
        _state.value = current.copy(mark = current.point)
        return true
    }

    /** Снимает регион повестки (S-059 FR-2: `C-g`, тап, смена экрана). */
    fun clearMark() {
        if (_state.value.mark == null) return
        _state.value = _state.value.copy(mark = null)
    }

    /** Whether a region is active in the agenda (S-059 FR-3). */
    val markActive: Boolean get() = _state.value.mark != null

    /**
     * Ordered `[from, to)` buffer offsets of the region, or `null` — no mark.
     * The character count of the region is `to - from` (S-061 §7 banner).
     */
    fun regionBounds(): Pair<Int, Int>? {
        val mark = _state.value.mark ?: return null
        val point = _state.value.point
        return minOf(mark, point) to maxOf(mark, point)
    }

    /**
     * Текст региона (S-059 FR-4, S-061 FR-3): `buffer.text(from, to)` — символы
     * с `\n` между строками, как Emacs. Копия из модели, не из Compose
     * (S-059 NFR-1). `null` — региона нет.
     */
    fun regionText(): String? {
        val (from, to) = regionBounds() ?: return null
        // S-059 §8 (F-1 ревью M83): пустой регион (mark == point) — null,
        // копия no-op (канон версии T-316 / T-353 ×3); иначе текст буфера.
        if (from == to) return null
        return bufferOf(_state.value).text(from, to)
    }

    /**
     * Отображаемый текст каждой строки задачи (S-058 FR-5, T-312) — корпус
     * литерального isearch повестки, в порядке отображения (без заголовков).
     */
    fun rowTexts(): List<String> {
        val state = _state.value
        val buffer = bufferOf(state)
        return rowLineIndicesOf(state).map { buffer.lines[it] }
    }

    /** Entry under point, or `null`. */
    fun cursorEntry(): com.example.andromacs.core.parser.AgendaEntry? =
        cursorEntryOf(_state.value)

    /**
     * `t` fallback (S-053 FR-3): point sits on a header / there is no entry —
     * place it on the first task row and journal `org-todo` (the pre-T-352
     * `moveCursor(+1, command="org-todo")`). Empty buffer → inert.
     */
    fun placePointForTodo(source: String) {
        val state = _state.value
        val lines = rowLineIndicesOf(state)
        if (lines.isEmpty()) return
        setPoint(bufferOf(state).offsetOf(lines.first(), 0))
        AppLog.event(
            "ui.agenda.key",
            attributes = mapOf("command" to "org-todo", "source" to source),
        )
    }

    /**
     * Re-anchors point after the list was rebuilt (S-053 FR-8 / S-061 FR-3,
     * T-352) and clears mark (S-061 §8 edge «смена данных»). Same row key →
     * same place (column kept, clamped); the entry moved to another section/day
     * → follow it; the entry is gone → clamp by the previous task-row ordinal;
     * point was on a header → clamp the offset. First load / empty→nonempty →
     * the first task row (S-053 FR-9).
     */
    private fun reanchored(previous: AgendaUiState, next: AgendaUiState): AgendaUiState =
        next.copy(point = reanchorPoint(previous, next), mark = null)

    private fun reanchorPoint(previous: AgendaUiState, next: AgendaUiState): Int {
        val prevItems = layoutOf(previous)
        val prevBuffer = bufferOf(previous)
        val nextItems = layoutOf(next)
        val nextBuffer = bufferOf(next)
        val nextRowLines = rowLineIndicesOf(next)
        if (nextRowLines.isEmpty()) return 0
        val prevRowLines = rowLineIndicesOf(previous)
        // First load / empty→nonempty: the agenda opens on its first task row.
        if (prevRowLines.isEmpty()) return nextBuffer.offsetOf(nextRowLines.first(), 0)

        val prevPos = prevBuffer.positionOf(previous.point)
        val prevRow = prevItems.getOrNull(prevPos.row) as? AgendaLayoutItem.Row
            // Point sat on a header/grid line: no identity — clamp the offset.
            ?: return nextBuffer.clamp(previous.point)
        val prevCol = prevPos.col

        fun offsetAt(index: Int): Int =
            nextBuffer.offsetOf(index, minOf(prevCol, nextBuffer.lineLength(index)))

        // 1) The same row key survives the rebuild.
        val sameKey = nextItems.indexOfFirst { it.key == prevRow.key }
        if (sameKey >= 0) return offsetAt(sameKey)
        // 2) The entry moved to another section/day — follow its identity,
        //    preferring the row of the same due date (engine rows repeat).
        val identity = AgendaLayout.rowKeyOf(prevRow.entry)
        val prevDate = prevRow.entry.dueDate
        val candidates = nextItems.withIndex().filter { (_, item) ->
            item is AgendaLayoutItem.Row && AgendaLayout.rowKeyOf(item.entry) == identity
        }
        (candidates.firstOrNull { (_, item) ->
            (item as AgendaLayoutItem.Row).entry.dueDate == prevDate
        } ?: candidates.firstOrNull())?.let { (index, _) -> return offsetAt(index) }
        // 3) The entry is gone: clamp by the previous task-row ordinal.
        val prevOrdinal = prevRowLines.indexOf(prevPos.row).coerceAtLeast(0)
        val line = nextRowLines[prevOrdinal.coerceIn(0, nextRowLines.lastIndex)]
        return nextBuffer.offsetOf(line, 0)
    }

    companion object {
        /**
         * Coalescing window for subscription refresh triggers (S-042 FR-3.1,
         * OQ-S042-3, T-247): 350→200 ms. The leading [refresh] is immediate
         * (first frame ≤100 ms); this window only batches the trailing reload.
         */
        const val REFRESH_DEBOUNCE_MS: Long = 200L
        private const val PERF_AGENDA_QUERY = "perf.agenda.query"

        /**
         * Sections collapsed when the session starts (T-130).
         *
         * "Просрочено" is collapsed: with a long overdue list it pushes
         * "Сегодня" below the fold, and a task the user has just moved to
         * today is then not visible at all (T-129). One tap expands it.
         */
        private val DEFAULT_COLLAPSED_SECTIONS = setOf(AgendaSection.OVERDUE)

        fun factory(
            repository: AgendaRepository,
            emacsAgendaSource: EmacsAgendaSource? = null,
            indexStatusStore: IndexStatusStore? = null,
            mirrorStatusStore: MirrorStatusStore? = null,
            locale: Locale = Locale.getDefault(),
            sectionTitleOf: (AgendaSection) -> String = AgendaBufferText::defaultSectionTitle,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(AgendaViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return AgendaViewModel(
                        repository = repository,
                        emacsAgendaSource = emacsAgendaSource,
                        indexStatusStore = indexStatusStore,
                        mirrorStatusStore = mirrorStatusStore,
                        locale = locale,
                        sectionTitleOf = sectionTitleOf,
                    ) as T
                }
            }
    }
}
