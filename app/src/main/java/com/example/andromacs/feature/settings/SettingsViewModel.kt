package com.example.andromacs.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.emacs.EmacsCommandValidation
import com.example.andromacs.core.emacs.EmacsCommandValidator
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.emacs.EngineResult
import com.example.andromacs.core.emacs.NoopEmacsEngine
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Transient confirmation shown after an action (localized by the screen). */
enum class SettingsNotice {
    SAVED,
    RESTARTED,
    STOPPED,
}

/** UI state of the Emacs engine settings screen (T-047). */
data class SettingsUiState(
    val loading: Boolean = true,
    val enabled: Boolean = false,
    val commandDraft: String = "",
    val savedCommand: String? = null,
    val validation: EmacsCommandValidation? = null,
    val availability: EngineAvailability = EngineAvailability.UNAVAILABLE,
    val engineVersion: String? = null,
    val protocolVersion: String? = null,
    val errorMessage: String? = null,
    val notice: SettingsNotice? = null,
    val saving: Boolean = false,
) {
    /** Enabling needs a locally valid absolute executable path (T-047). */
    val canSave: Boolean
        get() = !saving && !loading &&
            (!enabled || validation is EmacsCommandValidation.Valid)
}

/**
 * Emacs engine settings (S-008, T-047).
 *
 * Owns only configuration/status: it never starts an engine call that touches
 * org files. Saving persists `emacs_engine_enabled`/`emacs_engine_command` and
 * then asks the container to swap the engine, so the change applies without a
 * restart (AC-2). `retry` recreates the engine; `shutdown` stops the sidecar.
 */
class SettingsViewModel(
    private val settingsRepository: FolderSettingsRepository,
    private val engines: StateFlow<EmacsEngine>,
    private val refreshEngine: suspend () -> Boolean,
    private val restartEngine: suspend () -> Boolean,
    private val helloTimeout: Duration = 2.seconds,
    private val shutdownTimeout: Duration = 2.seconds,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())

    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        observeEngines()
        load()
    }

    fun onEnabledChange(enabled: Boolean) {
        _state.update { current ->
            current.copy(
                enabled = enabled,
                validation = EmacsCommandValidator.validate(current.commandDraft)
                    .takeIf { enabled },
                errorMessage = null,
                notice = null,
            )
        }
    }

    fun onCommandChanged(text: String) {
        _state.update { current ->
            current.copy(
                commandDraft = text,
                validation = EmacsCommandValidator.validate(text),
                errorMessage = null,
                notice = null,
            )
        }
    }

    /** Persists the switch + command and applies them immediately. */
    fun save() {
        val current = _state.value
        if (current.saving || current.loading) return
        if (current.enabled) {
            val validation = EmacsCommandValidator.validate(current.commandDraft)
            if (validation is EmacsCommandValidation.Invalid) {
                _state.update { it.copy(validation = validation, errorMessage = null) }
                return
            }
        }

        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null, notice = null) }
            val command = current.commandDraft.trim().ifEmpty { null }
            try {
                settingsRepository.writeEmacsEngineEnabled(current.enabled)
                settingsRepository.writeEmacsEngineCommand(command)
                refreshEngine()
                _state.update {
                    it.copy(
                        saving = false,
                        savedCommand = command,
                        notice = SettingsNotice.SAVED,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        saving = false,
                        errorMessage = error.message ?: "Cannot save settings",
                    )
                }
            }
        }
    }

    /** Recreates the engine from the saved configuration after a crash. */
    fun retry() {
        if (_state.value.loading) return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    engineVersion = null,
                    protocolVersion = null,
                    errorMessage = null,
                    notice = null,
                )
            }
            try {
                restartEngine()
                _state.update { it.copy(notice = SettingsNotice.RESTARTED) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update { it.copy(errorMessage = error.message ?: "Cannot restart engine") }
            }
        }
    }

    /** Stops the sidecar; base screens keep working with the engine offline. */
    fun shutdown() {
        if (_state.value.loading) return
        viewModelScope.launch {
            val engine = engines.value
            if (engine is NoopEmacsEngine) {
                _state.update { it.copy(notice = SettingsNotice.STOPPED) }
                return@launch
            }
            val result = try {
                engine.shutdown(shutdownTimeout)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                null
            }
            val failure = result as? EngineResult.Failure
            _state.update {
                it.copy(
                    availability = EngineAvailability.UNAVAILABLE,
                    engineVersion = null,
                    protocolVersion = null,
                    errorMessage = failure?.error?.message,
                    notice = if (failure == null) SettingsNotice.STOPPED else null,
                )
            }
        }
    }

    private fun load() {
        viewModelScope.launch {
            val settings = try {
                settingsRepository.readFolderSettings()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        errorMessage = error.message ?: "Cannot read settings",
                    )
                }
                return@launch
            }

            _state.update {
                it.copy(
                    loading = false,
                    enabled = settings.emacsEngineEnabled,
                    commandDraft = settings.emacsEngineCommand.orEmpty(),
                    savedCommand = settings.emacsEngineCommand,
                    validation = EmacsCommandValidator.validate(settings.emacsEngineCommand),
                )
            }

            try {
                refreshEngine()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update { it.copy(errorMessage = error.message ?: "Cannot start engine") }
            }
            // The refresh may have swapped the engine while `enabled` was still
            // false, so probe explicitly; the observer also probes new engines.
            probeHello(engines.value)
        }
    }

    private fun observeEngines() {
        viewModelScope.launch {
            engines.collectLatest { engine ->
                _state.update {
                    it.copy(
                        availability = EngineAvailability.STARTING,
                        engineVersion = null,
                        protocolVersion = null,
                    )
                }
                launch {
                    engine.availability.collect { availability ->
                        _state.update { it.copy(availability = availability) }
                    }
                }
                probeHello(engine)
            }
        }
    }

    private suspend fun probeHello(engine: EmacsEngine) {
        if (!_state.value.enabled) return
        if (engine is NoopEmacsEngine) return
        try {
            when (val result = engine.hello(helloTimeout)) {
                is EngineResult.Success -> _state.update {
                    it.copy(
                        engineVersion = result.value.engineVersion,
                        protocolVersion = result.value.protocolVersion,
                        errorMessage = null,
                    )
                }

                is EngineResult.Failure -> _state.update {
                    it.copy(errorMessage = result.error.message)
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            _state.update { it.copy(errorMessage = error.message ?: "Engine did not answer") }
        }
    }

    companion object {
        fun factory(
            settingsRepository: FolderSettingsRepository,
            engines: StateFlow<EmacsEngine>,
            refreshEngine: suspend () -> Boolean,
            restartEngine: suspend () -> Boolean,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return SettingsViewModel(
                    settingsRepository = settingsRepository,
                    engines = engines,
                    refreshEngine = refreshEngine,
                    restartEngine = restartEngine,
                ) as T
            }
        }
    }
}
