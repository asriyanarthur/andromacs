package com.example.andromacs.feature.agenda

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.emacs.AgendaLoader
import com.example.andromacs.core.emacs.AgendaSource
import com.example.andromacs.core.emacs.EmacsAgendaSource
import com.example.andromacs.core.emacs.EmacsAgendaLoad
import com.example.andromacs.core.emacs.AgendaLoadResult
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.AgendaFilter
import com.example.andromacs.core.parser.AgendaFilters
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaMode
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.core.parser.AgendaSectionData
import com.example.andromacs.core.parser.AgendaView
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
     */
    val collapsedSections: Set<AgendaSection> = emptySet(),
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
 */
class AgendaViewModel(
    private val repository: AgendaRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val emacsAgendaSource: EmacsAgendaSource? = null,
) : ViewModel() {

    private val loader: AgendaLoader = AgendaLoader(
        native = { today -> repository.load(today) },
        engine = emacsAgendaSource,
    )

    private val _state = MutableStateFlow(AgendaUiState())

    val state: StateFlow<AgendaUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var refreshDebounceJob: Job? = null

    private fun Set<String>.toggle(value: String): Set<String> =
        if (contains(value)) this - value else this + value

    /** Last unfiltered groups; filters are applied to this snapshot (T-055). */
    private var baseGroups: AgendaGroups = AgendaGroups()

    /**
     * Reloads the agenda. Tag filters need tags, which the engine does not
     * return, so they force the native path; a refresh also leaves query mode.
     */
    fun refresh() {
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
            val filter = _state.value.filter
            val result = try {
                AppLog.measureSuspend(PERF_AGENDA_QUERY) {
                    withContext(ioDispatcher) {
                        if (emacsAgendaSource == null || filter.tags.isNotEmpty()) {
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
            _state.value = _state.value.copy(
                loading = false,
                groups = AgendaFilters.apply(result.groups, filter),
                errorMessage = null,
                source = result.source,
                engineError = result.engineError != null,
                engineStale = result.engineStale,
                truncated = result.truncated,
                availableTodoKeywords = AgendaFilters.availableTodoKeywords(result.groups),
                availableTags = AgendaFilters.availableTags(result.groups),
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

    /** Debounces index/sync invalidation events into one reload (T-040). */
    fun scheduleRefresh() {
        refreshDebounceJob?.cancel()
        refreshDebounceJob = viewModelScope.launch {
            delay(REFRESH_DEBOUNCE_MS)
            refresh()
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

        fun factory(
            repository: AgendaRepository,
            emacsAgendaSource: EmacsAgendaSource? = null,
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
                    ) as T
                }
            }
    }
}
