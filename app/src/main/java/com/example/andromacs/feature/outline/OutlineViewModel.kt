package com.example.andromacs.feature.outline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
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
) : ViewModel() {

    private val _state = MutableStateFlow<OutlineState>(OutlineState.Loading)

    val state: StateFlow<OutlineState> = _state.asStateFlow()

    private var loadJob: Job? = null

    /** Starts (or restarts) loading; a previous load is cancelled. */
    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = OutlineState.Loading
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
        }
    }

    fun retry() {
        load()
    }

    companion object {
        /** Manual DI (OQ-009): the route supplies the path and repository. */
        fun factory(
            relativePath: String,
            repository: OutlineDocumentRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(OutlineViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return OutlineViewModel(
                    relativePath = relativePath,
                    repository = repository,
                ) as T
            }
        }
    }
}
