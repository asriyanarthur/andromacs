package com.example.andromacs.feature.outline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.io.link.LinkResolver
import com.example.andromacs.core.io.link.ResolvedLink
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgLink
import com.example.andromacs.feature.clock.ClockFailure
import com.example.andromacs.feature.clock.ClockOutcome
import com.example.andromacs.feature.clock.ClockRepository
import java.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockRepository: ClockRepository? = null,
) : ViewModel() {

    private val _state = MutableStateFlow<OutlineState>(OutlineState.Loading)

    val state: StateFlow<OutlineState> = _state.asStateFlow()

    private val _folding = MutableStateFlow(FoldingState())

    /**
     * In-memory folding state (OQ-006 default: not persisted; persistence is
     * M4+). It is reset whenever the document is (re)loaded.
     */
    val folding: StateFlow<FoldingState> = _folding.asStateFlow()

    private val _clockTotals = MutableStateFlow<Map<Int, Duration>>(emptyMap())

    /** Closed clock time per headline (`startLine` → duration), T-052. */
    val clockTotals: StateFlow<Map<Int, Duration>> = _clockTotals.asStateFlow()

    private val _clockFailure = MutableStateFlow<ClockFailure?>(null)

    /** Last clock action failure for the UI (cleared on the next action). */
    val clockFailure: StateFlow<ClockFailure?> = _clockFailure.asStateFlow()

    private var loadJob: Job? = null

    /** Starts (or restarts) loading; a previous load is cancelled. */
    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = OutlineState.Loading
            _folding.value = FoldingState()
            val result = try {
                withContext(ioDispatcher) { repository.load(relativePath) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                OutlineLoadResult.Failure(
                    reason = OutlineErrorReason.READ_ERROR,
                    message = error.message,
                )
            }

            _state.value = when (result) {
                is OutlineLoadResult.Loaded -> OutlineState.Loaded(result.document)
                is OutlineLoadResult.Failure -> OutlineState.Error(result.reason, result.message)
            }
            if (result is OutlineLoadResult.Loaded) refreshClockTotals()
        }
    }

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

    fun retry() {
        load()
    }

    /** Collapses/expands one headline; descendants follow the folding model. */
    fun toggleFolding(headline: Headline) {
        _folding.value = _folding.value.toggle(headline)
    }

    /** Collapses every parent of the currently loaded document. */
    fun collapseAll() {
        val document = (state.value as? OutlineState.Loaded)?.document ?: return
        _folding.value = _folding.value.collapseAll(document)
    }

    /** Expands every headline of the currently loaded document. */
    fun expandAll() {
        _folding.value = _folding.value.expandAll()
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
        /** Manual DI (OQ-009): the route supplies the path and repository. */
        fun factory(
            relativePath: String,
            repository: OutlineDocumentRepository,
            clockRepository: ClockRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(OutlineViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return OutlineViewModel(
                    relativePath = relativePath,
                    repository = repository,
                    clockRepository = clockRepository,
                ) as T
            }
        }
    }
}
