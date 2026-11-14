package com.example.andromacs.feature.agenda

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.emacs.AgendaLoader
import com.example.andromacs.core.emacs.AgendaSource
import com.example.andromacs.core.emacs.EmacsAgendaSource
import com.example.andromacs.core.emacs.EmacsAgendaLoad
import com.example.andromacs.core.emacs.AgendaLoadResult
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.parser.AgendaFilter
import com.example.andromacs.core.parser.AgendaFilters
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaMode
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.core.parser.AgendaSectionData
import com.example.andromacs.core.parser.AgendaView
import com.example.andromacs.core.parser.TodoKeywordSet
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

/** Why a custom org-query could not be shown (T-055). */
enum class AgendaQueryProblem {
    /** No engine configured in settings. */
    ENGINE_REQUIRED,
    ENGINE_UNAVAILABLE,
    MIRROR_STALE,
    QUERY_FAILED,
}

/** UI state of the agenda screen (S-007, T-039). */
data class AgendaUiState(
    val mode: AgendaMode = AgendaMode.TODAY,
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
    /** TODO keyword set used to paint `TODO`/`DONE` (S-021, S-031 FR-C2). */
    val todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
) {
    /** Sections visible in the selected mode; empty sections are omitted. */
    val sections: List<AgendaSectionData>
        get() = AgendaView.sections(groups, mode)

    val isEmpty: Boolean
        get() = !loading && errorMessage == null && sections.isEmpty()
}

/**
 * Loads agenda groups through [AgendaLoader] (T-039/T-048): the engine is used
 * only when it is AVAILABLE; any error/timeout falls back to the native path,
 * so the agenda is never blocked by Emacs (ADR-0005).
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
    private val emacsAgendaSource: EmacsAgendaSource? = null,
    /** Completed index passes (T-129); `null` → no subscription (tests). */
    private val indexStatusStore: IndexStatusStore? = null,
    /** Mirror syncs (T-040/T-129); `null` → no subscription (tests). */
    private val mirrorStatusStore: MirrorStatusStore? = null,
    /** TODO keyword set to paint `TODO`/`DONE` (S-021, S-031 FR-C2). */
    private val todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
) : ViewModel() {

    private val loader: AgendaLoader = AgendaLoader(
        native = { today -> repository.load(today) },
        engine = emacsAgendaSource,
    )

    private val _state = MutableStateFlow(
        // T-130: «Просрочено» свёрнуто по умолчанию — иначе длинный список
        // просроченных выталкивает «Сегодня» за экран.
        AgendaUiState(
            collapsedSections = DEFAULT_COLLAPSED_SECTIONS,
            todoKeywords = todoKeywords,
        ),
    )

    val state: StateFlow<AgendaUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var refreshDebounceJob: Job? = null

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
     * Reloads the agenda. Tag filters need tags, which the engine does not
     * return, so they force the native path; a refresh also leaves query mode.
     *
     * @param forceNative when `true` the engine is skipped even when available
     *   (T-131: after an in-app edit the native index is known to be fresh while
     *   the engine may still serve the old content).
     */
    fun refresh(forceNative: Boolean = false) {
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
            val today = todayProvider()
            // S-031 FR-D1: the overdue tags count from this very date.
            _state.value = _state.value.copy(today = today)
            val filter = _state.value.filter
            val result = try {
                AppLog.measureSuspend(PERF_AGENDA_QUERY) {
                    withContext(ioDispatcher) {
                        // T-131: after an in-app edit the native index was just
                        // rebuilt and is definitively fresh — the engine may
                        // still serve old content (its agenda view is rebuilt
                        // lazily after fileChanged).
                        if (forceNative || emacsAgendaSource == null || filter.tags.isNotEmpty()) {
                            AgendaLoadResult(
                                groups = repository.load(today),
                                source = AgendaSource.NATIVE,
                            )
                        } else {
                            loader.load(today)
                        }
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            if (result == null) {
                AppLog.event("error.agenda.query", EventKind.ERROR)
                _state.value = _state.value.copy(
                    loading = false,
                    errorMessage = "Agenda failed",
                )
                return@launch
            }
            baseGroups = result.groups
            val filtered = AgendaFilters.apply(result.groups, filter)
            _state.value = _state.value.copy(
                loading = false,
                groups = filtered,
                errorMessage = null,
                source = result.source,
                engineError = result.engineError != null,
                engineStale = result.engineStale,
                truncated = result.truncated,
                availableTodoKeywords = AgendaFilters.availableTodoKeywords(result.groups),
                availableTags = AgendaFilters.availableTags(result.groups),
            )
            // T-131: log what the user actually sees (post-filter section counts).
            AppLog.event(
                "perf.agenda.sections",
                attributes = mapOf(
                    "mode" to _state.value.mode.name.lowercase(),
                    "overdue" to filtered.overdueCount.toString(),
                    "today" to filtered.todayCount.toString(),
                    "this_week" to filtered.thisWeekCount.toString(),
                    "no_date" to filtered.noDateCount.toString(),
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
        val previous = _state.value.filter
        _state.value = _state.value.copy(
            filter = filter,
            groups = AgendaFilters.apply(baseGroups, filter),
        )
        // Tags may require switching between engine and native results.
        if (previous.tags != filter.tags) refresh()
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
                    _state.value.copy(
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
     * Debounces index/sync invalidation events into one reload (T-040).
     *
     * Called by the ViewModel's own subscription to the index/mirror status
     * (T-129): the event may arrive while the agenda is off-screen, and the
     * reload must happen anyway — the state is ready when the screen opens.
     */
    fun scheduleRefresh() {
        refreshDebounceJob?.cancel()
        refreshDebounceJob = viewModelScope.launch {
            delay(REFRESH_DEBOUNCE_MS)
            AppLog.event("perf.agenda.refresh_trigger", attributes = mapOf("source" to "subscription"))
            // T-131: the subscription fires after a direct index pass (triggered
            // by an in-app save). At this moment the native index is fresh, but
            // the Emacs engine may still return the old content because its
            // agenda view is rebuilt lazily. Force the native path so the user
            // sees the edit immediately.
            refresh(forceNative = true)
        }
    }

    fun setMode(mode: AgendaMode) {
        if (_state.value.mode == mode) return
        _state.value = _state.value.copy(mode = mode)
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
        _state.value = _state.value.copy(
            collapsedSections = if (section in collapsed) {
                collapsed - section
            } else {
                collapsed + section
            },
        )
    }

    fun retry() {
        val current = _state.value
        if (current.query.isNotBlank() && (current.queryActive || current.queryProblem != null)) {
            runQuery(current.query)
        } else {
            refresh()
        }
    }

    companion object {
        const val REFRESH_DEBOUNCE_MS: Long = 350L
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
            todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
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
                        todoKeywords = todoKeywords,
                    ) as T
                }
            }
    }
}
