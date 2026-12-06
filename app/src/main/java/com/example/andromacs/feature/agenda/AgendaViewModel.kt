package com.example.andromacs.feature.agenda

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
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
import com.example.andromacs.ui.list.ListCursor
import com.example.andromacs.ui.theme.OrgFaces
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

/** Why a custom org-query could not be shown (T-055). */
enum class AgendaQueryProblem {
    /** No engine configured in settings. */
    ENGINE_REQUIRED,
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
     * Row cursor of the agenda (S-053 FR-2/FR-8, T-288): the `LazyColumn` key
     * of the row (`<view/section>-<filePath>:<startLine>`), `null` — no cursor
     * yet. Lives in the state so it survives reloads, view-mode switches and
     * filters; the screen paints the row and the keyboard layer moves it.
     */
    val cursorKey: String? = null,
    /**
     * Mark-строка региона повестки (S-059 FR-3, T-315): layout-ключ строки,
     * `null` — региона нет. Регион = `[cursorKey, markKey]` по строкам.
     */
    val markKey: String? = null,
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
 * (ADR-0005).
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
     * Row index of the cursor at the last known layout (S-053 FR-8): the
     * fallback anchor when the cursor's row disappears on a reload.
     */
    private var lastCursorIndex: Int? = null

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
    fun refresh() {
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
            _state.value = withReanchoredCursor(
                previous = _state.value,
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
        val previousIndex = lastCursorIndex
            ?: AgendaCursor.indexOf(AgendaLayout.items(previous), previous.cursorKey)
        _state.value = previous.copy(
            filter = filter,
            groups = AgendaFilters.apply(baseGroups, filter),
        )
        _state.value = reanchorTo(_state.value, previous, previousIndex)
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
                queryProblem = AgendaQueryProblem.ENGINE_REQUIRED,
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
                    // re-anchor the cursor like refresh() does (FR-8/US-6),
                    // otherwise it dangles on a key that no longer exists.
                    withReanchoredCursor(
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
        val previousIndex = AgendaCursor.indexOf(
            AgendaLayout.items(previous),
            previous.cursorKey,
        )
        val next = previous.copy(viewMode = viewMode)
        val nextItems = AgendaLayout.items(next)
        val previousEntry = cursorEntryOf(previous)
        // S-053 FR-8: the cursor follows its entry into the new mode.
        val reanchored = AgendaCursor.reanchor(
            items = nextItems,
            currentKey = previous.cursorKey,
            previousIndex = previousIndex,
            currentDate = previousEntry?.dueDate,
        )
        // D-3 (S-053 review): the fallback ordinal must belong to the NEW
        // layout, otherwise the next reload clamps to a position from the mode
        // the cursor no longer lives in.
        lastCursorIndex = AgendaCursor.indexOf(nextItems, reanchored).takeIf { it >= 0 }
        _state.value = next.copy(cursorKey = reanchored)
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
        val offset = _state.value.weekOffset + delta
        _state.value = _state.value.copy(weekOffset = offset)
        AppLog.event(
            "ui.agenda.week_shift",
            attributes = mapOf("offset" to offset.toString()),
        )
        if (!_state.value.queryActive && maxOf(1, offset + 1) != loadedWeekSpan) refresh()
        else _state.value = withReanchoredCursor(_state.value, _state.value)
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
        val previousIndex = AgendaCursor.indexOf(AgendaLayout.items(previous), previous.cursorKey)
        val next = previous.copy(
            collapsedSections = if (section in collapsed) {
                collapsed - section
            } else {
                collapsed + section
            },
        )
        // S-053 FR-8: collapsing hides the section's rows — the cursor must not
        // stay on an invisible row.
        _state.value = reanchorTo(next, previous, previousIndex)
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
     * Moves the row cursor by [delta] rows (S-053 FR-2): `+1` — next row,
     * `-1` — previous row, no wrap-around. Without a cursor the first press
     * lands on the first (forward) or last (backward) row. Rows only — day and
     * section headers are skipped by construction of [AgendaLayout].
     *
     * Journal: `ui.agenda.key` with `command=next-row|previous-row`,
     * `source` (keyboard path) and `boundary=true` when the cursor sits on an
     * edge. No paths or titles — privacy (S-053 §9).
     */
    fun moveCursor(
        delta: Int,
        source: String = "hardware",
        command: String? = null,
    ): String? {
        val current = _state.value
        val items = AgendaLayout.items(current)
        // D-6 (S-053 review): an empty agenda has no cursor — keys are inert
        // and nothing is journalled (§7).
        if (AgendaCursor.rowKeys(items).isEmpty()) {
            if (current.cursorKey != null) {
                _state.value = current.copy(cursorKey = null)
            }
            return null
        }
        // Index of the row the cursor is on, before the move — the fallback
        // anchor if the row disappears on the next reload.
        val previousIndex = AgendaCursor.indexOf(items, current.cursorKey)
        val result = AgendaCursor.move(items, current.cursorKey, delta)
        _state.value = current.copy(cursorKey = result.key)
        lastCursorIndex = AgendaCursor.indexOf(items, result.key).takeIf { it >= 0 }
            ?: previousIndex
        AppLog.event(
            "ui.agenda.key",
            attributes = buildMap {
                put("command", command ?: if (delta < 0) "previous-row" else "next-row")
                put("source", source)
                if (result.boundary) put("boundary", "true")
            },
        )
        return result.key
    }

    /** Entry under the cursor of [state] (S-053 FR-3), or `null`. */
    fun cursorEntryOf(state: AgendaUiState): com.example.andromacs.core.parser.AgendaEntry? {
        val key = state.cursorKey ?: return null
        return AgendaLayout.items(state)
            .filterIsInstance<AgendaLayoutItem.Row>()
            .firstOrNull { it.key == key }
            ?.entry
    }

    /** Places the cursor on [key] (a layout row key) when such a row exists. */
    fun setCursor(key: String?) {
        val items = AgendaLayout.items(_state.value)
        val valid = key != null && AgendaCursor.rowKeys(items).contains(key)
        lastCursorIndex = if (valid) AgendaCursor.indexOf(items, key) else lastCursorIndex
        _state.value = _state.value.copy(cursorKey = if (valid) key else null)
    }

    fun clearCursor() {
        lastCursorIndex = null
        _state.value = _state.value.copy(cursorKey = null)
    }

    // --- mark/region повестки (S-059 FR-3/FR-4, T-315) ---------------------

    /** Строки списка в порядке отображения (ключи настоящих строк, без заголовков). */
    private fun rowKeys(state: AgendaUiState): List<String> =
        AgendaCursor.rowKeys(AgendaLayout.items(state))

    /**
     * `C-SPC` повестки (S-059 FR-2/FR-3): mark = строка под курсором; без
     * курсора — первая строка (Emacs: mark в point). `false` — списка нет.
     */
    fun setMark(): Boolean {
        val current = _state.value
        val rows = rowKeys(current)
        if (rows.isEmpty()) return false
        if (current.markKey != null) {
            // Emacs `deactivate-mark`: повторный C-SPC снимает регион
            // (dogfood-вопрос 2026-12-06: активный регион «залипал»).
            _state.value = current.copy(markKey = null)
            return true
        }
        val anchor = current.cursorKey?.takeIf { it in rows } ?: rows.first()
        _state.value = current.copy(cursorKey = anchor, markKey = anchor)
        lastCursorIndex = AgendaCursor.indexOf(AgendaLayout.items(current), anchor)
            .takeIf { it >= 0 }
        return true
    }

    /** Снимает регион повестки (S-059 FR-2: `C-g`, тап, смена экрана). */
    fun clearMark() {
        if (_state.value.markKey == null) return
        _state.value = _state.value.copy(markKey = null)
    }

    /** Whether a region is active in the agenda (S-059 FR-3). */
    val markActive: Boolean get() = _state.value.markKey != null

    /**
     * Строки региона повестки `[markKey, cursorKey]` INCLUSIVE, либо `null` —
     * региона нет. Порядок нормализован; устаревшие ключи прижимаются.
     */
    fun regionRowsOf(state: AgendaUiState): IntRange? {
        val mark = state.markKey ?: return null
        return ListCursor.regionRows(rowKeys(state), mark, state.cursorKey)
    }

    /**
     * Текст региона (S-059 FR-4): для каждой строки диапазона — её
     * **отображаемый** текст Emacs-формата строки повестки (`AgendaWeekText`
     * / `AgendaRowText` без faces), строка на запись. Копия берётся из модели,
     * а не из Compose (S-059 NFR-1). `null` — региона нет / списка нет.
     */
    fun regionText(faces: OrgFaces): String? {
        val state = _state.value
        val rows = regionRowsOf(state) ?: return null
        val items = AgendaLayout.items(state).filterIsInstance<AgendaLayoutItem.Row>()
        if (items.isEmpty()) return null
        val byRow = items
        // reindex: region rows are row ordinals; map them to the row objects.
        val ordered = AgendaCursor.rowKeys(AgendaLayout.items(state))
        val text = rows.mapNotNull { index ->
            val key = ordered.getOrNull(index) ?: return@mapNotNull null
            byRow.firstOrNull { it.key == key }?.let { row ->
                rowTextOf(row, state, faces)
            }
        }
        if (text.isEmpty()) return null
        return text.joinToString("\n")
    }

    /**
     * Отображаемый текст каждой строки списка (S-058 FR-5, T-312) — для
     * литерального isearch повестки: тот же Emacs-формат строки, что копирует
     * [regionText] (заголовок, категория, лидер), в порядке отображения.
     * Текст берётся из модели, не из Compose (S-059 NFR-1).
     */
    fun rowTexts(faces: OrgFaces): List<String> {
        val state = _state.value
        return AgendaLayout.items(state).filterIsInstance<AgendaLayoutItem.Row>().map { row ->
            rowTextOf(row, state, faces)
        }
    }

    private fun rowTextOf(
        row: AgendaLayoutItem.Row,
        state: AgendaUiState,
        faces: OrgFaces,
    ): String = if (state.viewMode == AgendaViewMode.DATES) {
        AgendaWeekText.row(
            entry = row.entry,
            categoryWidth = row.categoryWidth,
            timeCell = row.timeCell,
            leader = row.leader,
            leaderFace = row.leaderFace,
            faces = faces,
        ).text
    } else {
        AgendaRowText.row(row.entry, state.today, faces).text
    }

    /** Entry under the cursor, or `null`. */
    fun cursorEntry(): com.example.andromacs.core.parser.AgendaEntry? =
        cursorEntryOf(_state.value)

    /**
     * Places the cursor on the first row when it has none (S-053 FR-9): the
     * agenda opens in the editable mode, so `f`/`b`/`t` work right away.
     */
    private fun cursorFirstRow(state: AgendaUiState): AgendaUiState {
        if (state.cursorKey != null) return state
        val items = AgendaLayout.items(state)
        val first = items.firstOrNull { it is AgendaLayoutItem.Row } ?: return state
        lastCursorIndex = AgendaCursor.indexOf(items, first.key).takeIf { it >= 0 }
        return state.copy(cursorKey = first.key)
    }

    /**
     * Re-anchors the cursor after the list was rebuilt (S-053 FR-8): same row
     * key → same place; the entry moved to another section/view → follow the
     * entry; the entry is gone (became DONE, filtered out, its day left the
     * window) → clamp by the last known row index.
     */
    private fun withReanchoredCursor(
        previous: AgendaUiState,
        next: AgendaUiState,
    ): AgendaUiState {
        // S-053 FR-9 (ред. 2026-12-03): the agenda opens in the editable mode —
        // the first row is cursored as soon as the list has rows.
        if (previous.cursorKey == null) return cursorFirstRow(next)
        val previousIndex = lastCursorIndex
            ?: AgendaCursor.indexOf(AgendaLayout.items(previous), previous.cursorKey)
        return reanchorTo(next, previous, previousIndex)
    }

    /** Applies [AgendaCursor.reanchor] to [next] using [previousIndex] as fallback. */
    private fun reanchorTo(
        next: AgendaUiState,
        previous: AgendaUiState,
        previousIndex: Int,
    ): AgendaUiState {
        if (previous.cursorKey == null) return cursorFirstRow(next)
        val items = AgendaLayout.items(next)
        val key = AgendaCursor.reanchor(
            items = items,
            currentKey = previous.cursorKey,
            previousIndex = previousIndex,
            currentDate = cursorEntryOf(previous)?.dueDate,
        )
        lastCursorIndex = AgendaCursor.indexOf(items, key).takeIf { it >= 0 }
        return next.copy(cursorKey = key)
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
                    ) as T
                }
            }
    }
}
