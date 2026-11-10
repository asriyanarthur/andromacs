package com.example.andromacs.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.SearchQuery
import com.example.andromacs.core.parser.SearchResult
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

/** UI state of the search screen (T-035/T-036). */
data class SearchUiState(
    val query: String = "",
    val results: List<SearchResult> = emptyList(),
    val loading: Boolean = false,
    val indexStale: Boolean = false,
    val errorMessage: String? = null,
) {
    val isEmptyQuery: Boolean get() = query.isBlank()
}

/**
 * Debounced search over [SearchRepository] (S-006 FR-4, T-035).
 *
 * Empty/whitespace input is answered locally (no DB call). A stale index flag
 * is surfaced to T-036's screen; search results are still shown.
 */
class SearchViewModel(
    private val repository: SearchRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val debounceMillis: Long = DEBOUNCE_MS,
) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())

    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChanged(text: String) {
        searchJob?.cancel()
        if (text.isBlank()) {
            _state.value = SearchUiState(query = text)
            return
        }

        _state.value = _state.value.copy(
            query = text,
            loading = true,
            errorMessage = null,
            indexStale = false,
        )
        searchJob = viewModelScope.launch {
            delay(debounceMillis)
            // Logged after the debounce so each executed query is one action,
            // not one record per keystroke.
            AppLog.event("ui.search.query")
            val result = try {
                AppLog.measureSuspend("perf.search.query") {
                    withContext(ioDispatcher) { repository.search(SearchQuery(text)) }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                null
            }
            // A newer query may have started while this one was in flight.
            if (_state.value.query != text) return@launch
            if (result == null) {
                AppLog.event("error.search.query", EventKind.ERROR)
            }
            _state.value = if (result == null) {
                _state.value.copy(
                    loading = false,
                    results = emptyList(),
                    errorMessage = "Search failed",
                )
            } else {
                _state.value.copy(
                    loading = false,
                    results = result.results,
                    indexStale = result.indexStale,
                    errorMessage = null,
                )
            }
        }
    }

    fun retry() {
        onQueryChanged(_state.value.query)
    }

    companion object {
        const val DEBOUNCE_MS: Long = 250L

        fun factory(repository: SearchRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(SearchViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return SearchViewModel(repository) as T
                }
            }
    }
}
