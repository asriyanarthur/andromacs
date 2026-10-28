package com.example.andromacs.feature.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.io.save.CaptureOutcome
import com.example.andromacs.core.io.save.SaveErrorCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Result passed back to the file list after a successful capture. */
data class CaptureCompletion(val created: Boolean)

/** UI state of capture-lite (T-032). */
data class CaptureUiState(
    val text: String = "",
    val saving: Boolean = false,
    val errorCode: SaveErrorCode? = null,
    val errorMessage: String? = null,
    val completed: CaptureCompletion? = null,
) {
    val canSave: Boolean get() = text.isNotBlank() && !saving && completed == null
}

/**
 * Capture-lite ViewModel (S-005 US-10, T-032).
 *
 * Appends the note to `inbox.org` through [CaptureRepository]; the repository
 * owns the SavePipeline/conflict handling. Empty input is rejected by
 * [canSave]/[save] so no blank entry is created.
 */
class CaptureViewModel(
    private val repository: CaptureRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val _state = MutableStateFlow(CaptureUiState())

    val state: StateFlow<CaptureUiState> = _state.asStateFlow()

    fun onTextChanged(text: String) {
        _state.value = _state.value.copy(
            text = text,
            errorCode = null,
            errorMessage = null,
        )
    }

    fun save() {
        val current = _state.value
        if (!current.canSave) return
        val note = current.text
        _state.value = current.copy(saving = true, errorCode = null, errorMessage = null)

        viewModelScope.launch {
            val outcome = try {
                withContext(ioDispatcher) { repository.capture(note, now()) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                CaptureOutcome.Error(
                    code = SaveErrorCode.PROVIDER_ERROR,
                    message = error.message,
                )
            }

            _state.value = when (outcome) {
                is CaptureOutcome.Created -> _state.value.copy(
                    saving = false,
                    completed = CaptureCompletion(created = true),
                )

                is CaptureOutcome.Appended -> _state.value.copy(
                    saving = false,
                    completed = CaptureCompletion(created = false),
                )

                is CaptureOutcome.Error -> _state.value.copy(
                    saving = false,
                    errorCode = outcome.code,
                    errorMessage = outcome.message,
                )
            }
        }
    }

    companion object {
        fun factory(
            repository: CaptureRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(CaptureViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return CaptureViewModel(repository) as T
            }
        }
    }
}
