package com.example.andromacs.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.core.parser.SearchMode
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

/** Corpus of the search screen (S-020 FR-B2). Default is [HEADLINES] (M5). */
enum class SearchScope {
    /** Room index headlines («Заголовки») — the M5 behaviour. */
    HEADLINES,

    /** Line scan over every mirrored `.org` file («Все файлы»). */
    ALL_FILES,

    /** Line scan over the open file («Текущий файл»). */
    CURRENT_FILE,
}

/** Explains why a «Текст файлов» pass produced nothing (S-020 §8). */
enum class ContentSearchMessage {
    NO_FOLDER,
    NO_CURRENT_FILE,
    FAILED,
}

/** A line hit rendered by the screen; [spans] index into [text]. */
data class ContentSearchHitUi(
    val filePath: String,
    val line: Int,
    val openAtLine: Int,
    val text: String,
    val spans: List<SearchHighlightSpan> = emptyList(),
)

/** UI state of the search screen (T-035/T-036, S-020 T-113). */
data class SearchUiState(
    val query: String = "",
    val mode: SearchMode = SearchMode.TEXT,
    val scope: SearchScope = SearchScope.HEADLINES,
    val results: List<SearchResult> = emptyList(),
    val contentResults: List<ContentSearchHitUi> = emptyList(),
    val loading: Boolean = false,
    val scanning: Boolean = false,
    val indexStale: Boolean = false,
    val errorMessage: String? = null,
    val regexError: String? = null,
    val contentMessage: ContentSearchMessage? = null,
    val truncated: Boolean = false,
    val matchCount: Int = 0,
    val skippedFiles: Int = 0,
    val currentFilePath: String? = null,
) {
    val isEmptyQuery: Boolean get() = query.isBlank()

    /** `true` when the results come from the mirror line scan, not the index. */
    val isContentScope: Boolean get() = scope != SearchScope.HEADLINES
}

/**
 * Debounced search over both corpora (S-006 FR-4, S-020 FR-B2…B8).
 *
 * «Заголовки» goes through [SearchRepository] unchanged (AC-11); «Все файлы»
 * and «Текущий файл» go through [ContentSearchRepository]. Mode/scope changes
 * restart the search; a new query cancels the running pass at a file boundary
 * (FR-B7). An invalid regex is surfaced as [SearchUiState.regexError] while the
 * previous results stay on screen (FR-B6).
 */
class SearchViewModel(
    private val repository: SearchRepository,
    private val contentRepository: ContentSearchRepository,
    currentFilePath: String? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val debounceMillis: Long = DEBOUNCE_MS,
) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState(currentFilePath = currentFilePath))

    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChanged(text: String) {
        // FR-B7/OQ-037: a bound on the query length keeps a catastrophic regex
        // from receiving unbounded input; the pass itself is cancellable.
        val limited = if (text.length > MAX_QUERY_LENGTH) text.take(MAX_QUERY_LENGTH) else text
        searchJob?.cancel()
        if (limited.isBlank()) {
            val current = _state.value
            _state.value = SearchUiState(
                query = limited,
                mode = current.mode,
                scope = current.scope,
                currentFilePath = current.currentFilePath,
            )
            return
        }

        _state.value = _state.value.copy(query = limited)
        restart()
    }

    fun onModeChanged(mode: SearchMode) {
        if (_state.value.mode == mode) return
        AppLog.event(
            name = "ui.search.mode_change",
            attributes = mapOf("mode" to mode.name.lowercase()),
        )
        _state.value = _state.value.copy(mode = mode, regexError = null)
        restart()
    }

    fun onScopeChanged(scope: SearchScope) {
        if (_state.value.scope == scope) return
        AppLog.event(
            name = "ui.search.mode_change",
            attributes = mapOf("scope" to scope.name.lowercase()),
        )
        _state.value = _state.value.copy(scope = scope, regexError = null, contentMessage = null)
        restart()
    }

    /**
     * The file currently open in the outline (used by «Текущий файл»). Called
     * from the route so a retained ViewModel follows the actual open file.
     */
    fun setCurrentFile(path: String?) {
        if (_state.value.currentFilePath == path) return
        _state.value = _state.value.copy(currentFilePath = path)
        if (_state.value.scope == SearchScope.CURRENT_FILE) restart()
    }

    fun retry() {
        restart()
    }

    private fun restart() {
        searchJob?.cancel()
        val current = _state.value
        if (current.query.isBlank()) return

        _state.value = current.copy(
            loading = current.scope == SearchScope.HEADLINES,
            scanning = current.scope != SearchScope.HEADLINES,
            errorMessage = null,
            regexError = null,
            contentMessage = null,
            indexStale = false,
        )
        val text = current.query
        val mode = current.mode
        val scope = current.scope
        searchJob = viewModelScope.launch {
            delay(debounceMillis)
            // Logged after the debounce so each executed query is one action,
            // not one record per keystroke.
            AppLog.event("ui.search.query")
            if (scope == SearchScope.HEADLINES) {
                queryHeadlines(text, mode, scope)
            } else {
                queryContent(text, mode, scope)
            }
        }
    }

    private suspend fun queryHeadlines(text: String, mode: SearchMode, scope: SearchScope) {
        val result = try {
            AppLog.measureSuspend("perf.search.query") {
                withContext(ioDispatcher) {
                    repository.search(SearchQuery(text, mode = mode))
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            null
        }
        // A newer query may have started while this one was in flight.
        if (!isCurrent(text, mode, scope)) return
        if (result == null) {
            AppLog.event("error.search.query", EventKind.ERROR)
            _state.value = _state.value.copy(
                loading = false,
                results = emptyList(),
                matchCount = 0,
                errorMessage = "Search failed",
            )
        } else {
            _state.value = _state.value.copy(
                loading = false,
                results = result.results,
                matchCount = result.results.size,
                indexStale = result.indexStale,
                errorMessage = null,
            )
        }
    }

    private suspend fun queryContent(text: String, mode: SearchMode, scope: SearchScope) {
        val currentFile = if (scope == SearchScope.CURRENT_FILE) {
            _state.value.currentFilePath
        } else {
            null
        }
        if (scope == SearchScope.CURRENT_FILE && currentFile == null) {
            if (isCurrent(text, mode, scope)) {
                _state.value = _state.value.copy(
                    scanning = false,
                    matchCount = 0,
                    contentMessage = ContentSearchMessage.NO_CURRENT_FILE,
                )
            }
            return
        }

        val outcome = try {
            AppLog.measureSuspend("perf.search.scan") {
                contentRepository.scan(SearchQuery(text, mode = mode), currentFile)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            null
        }
        if (!isCurrent(text, mode, scope)) return

        when (outcome) {
            null -> {
                AppLog.event("error.search.scan", EventKind.ERROR)
                _state.value = _state.value.copy(
                    scanning = false,
                    matchCount = 0,
                    contentMessage = ContentSearchMessage.FAILED,
                )
            }

            ContentSearchOutcome.NoFolder -> _state.value = _state.value.copy(
                scanning = false,
                matchCount = 0,
                contentMessage = ContentSearchMessage.NO_FOLDER,
            )

            ContentSearchOutcome.NoCurrentFile -> _state.value = _state.value.copy(
                scanning = false,
                matchCount = 0,
                contentMessage = ContentSearchMessage.NO_CURRENT_FILE,
            )

            is ContentSearchOutcome.Failure -> {
                AppLog.event("error.search.scan", EventKind.ERROR)
                _state.value = _state.value.copy(
                    scanning = false,
                    matchCount = 0,
                    contentMessage = ContentSearchMessage.FAILED,
                )
            }

            is ContentSearchOutcome.Success -> {
                val result = outcome.result
                val invalidRegex = result.invalidRegexMessage
                if (invalidRegex != null) {
                    // FR-B6: explain the error and keep the previous results.
                    AppLog.event("ui.search.regex_error", EventKind.ERROR)
                    _state.value = _state.value.copy(
                        scanning = false,
                        regexError = invalidRegex,
                    )
                } else {
                    _state.value = _state.value.copy(
                        scanning = false,
                        regexError = null,
                        contentMessage = null,
                        contentResults = result.hits.map { hit ->
                            ContentSearchHitUi(
                                filePath = hit.filePath,
                                line = hit.startLine,
                                openAtLine = hit.openAtLine,
                                text = hit.text,
                                spans = hit.spans,
                            )
                        },
                        matchCount = result.matchCount,
                        truncated = result.truncated,
                        skippedFiles = result.skippedFiles,
                    )
                }
            }
        }
    }

    private fun isCurrent(text: String, mode: SearchMode, scope: SearchScope): Boolean {
        val state = _state.value
        return state.query == text && state.mode == mode && state.scope == scope
    }

    companion object {
        const val DEBOUNCE_MS: Long = 250L

        /** Max query length (S-020 §8 edge cases, OQ-037). */
        const val MAX_QUERY_LENGTH: Int = 256

        fun factory(
            repository: SearchRepository,
            contentRepository: ContentSearchRepository,
            currentFilePath: String? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(SearchViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return SearchViewModel(
                    repository = repository,
                    contentRepository = contentRepository,
                    currentFilePath = currentFilePath,
                ) as T
            }
        }
    }
}
