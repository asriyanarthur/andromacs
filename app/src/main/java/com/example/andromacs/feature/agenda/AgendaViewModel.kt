package com.example.andromacs.feature.agenda

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaMode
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

/** UI state of the agenda screen (S-007, T-039). */
data class AgendaUiState(
    val mode: AgendaMode = AgendaMode.TODAY,
    val groups: AgendaGroups = AgendaGroups(),
    val loading: Boolean = true,
    val errorMessage: String? = null,
) {
    /** Sections visible in the selected mode; empty sections are omitted. */
    val sections: List<AgendaSectionData>
        get() = AgendaView.sections(groups, mode)

    val isEmpty: Boolean
        get() = !loading && errorMessage == null && sections.isEmpty()
}

/**
 * Loads agenda groups from [AgendaRepository] (T-039).
 *
 * `today` is injected for deterministic tests; the app uses the device-local
 * date. Switching mode is local and does not reload; [refresh] reloads on IO.
 */
class AgendaViewModel(
    private val repository: AgendaRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    private val _state = MutableStateFlow(AgendaUiState())

    val state: StateFlow<AgendaUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var refreshDebounceJob: Job? = null

    fun refresh() {
        loadJob?.cancel()
        _state.value = _state.value.copy(loading = true, errorMessage = null)
        loadJob = viewModelScope.launch {
            val result = try {
                withContext(ioDispatcher) { repository.load(todayProvider()) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                null
            }
            _state.value = if (result == null) {
                _state.value.copy(loading = false, errorMessage = "Agenda failed")
            } else {
                _state.value.copy(
                    loading = false,
                    groups = result,
                    errorMessage = null,
                )
            }
        }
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

    fun retry() {
        refresh()
    }

    companion object {
        const val REFRESH_DEBOUNCE_MS: Long = 350L

        fun factory(repository: AgendaRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(AgendaViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return AgendaViewModel(repository) as T
                }
            }
    }
}
