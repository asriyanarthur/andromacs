package com.example.andromacs.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.emacs.BundledEmacsStatus
import com.example.andromacs.core.emacs.EmacsCommandValidation
import com.example.andromacs.core.emacs.EmacsCommandValidator
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.emacs.EngineResult
import com.example.andromacs.core.emacs.NoopEmacsEngine
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.TodoKeywordError
import com.example.andromacs.core.parser.TodoKeywordParseResult
import com.example.andromacs.core.parser.OrgTagsExclusion
import com.example.andromacs.core.parser.TagsExclusionError
import com.example.andromacs.core.parser.TagsExclusionParseResult
import com.example.andromacs.core.parser.TodoKeywordSpec
import com.example.andromacs.core.settings.FontSize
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
    val bundled: BundledEmacsStatus = BundledEmacsStatus(),
    /**
     * The TODO keyword set of the app in the Emacs format (S-021 FR-8):
     * `TODO NEXT WAITING | DONE CANCELLED CANCEL`. Empty means "the built-in
     * set" — the field shows the current set as a hint.
     */
    val todoKeywordsDraft: String = "",
    /** The effective set (what the app uses right now), for the hint. */
    val currentTodoKeywords: String = TodoKeywordSpec.defaultText(),
    /** Why the draft is invalid; `null` when it can be saved. */
    val todoKeywordsError: TodoKeywordError? = null,
    /** The saved keyword set (the stored value, `null` = the built-in one). */
    val savedTodoKeywords: String? = null,
    /** The keyword set was stored (the message shows under the field). */
    val todoKeywordsSaved: Boolean = false,
    /**
     * The non-inherited tag list of org queries (S-054 FR-2/FR-3, T-300) in
     * the Emacs format: `ARCHIVE project`. Empty means "the stored empty
     * value" (nothing is excluded, every tag is inherited) — the default
     * (`ARCHIVE`, no key) is shown as a hint, not as the draft.
     */
    val tagsExcludeDraft: String = "",
    /** The effective list, for the hint: `ARCHIVE`, `ARCHIVE project`, `""`. */
    val currentTagsExclude: String = OrgTagsExclusion.format(OrgTagsExclusion.DEFAULT),
    /** Why the draft is invalid; `null` when it can be saved. */
    val tagsExcludeError: TagsExclusionError? = null,
    /** The stored value: `null` = no key (the Org default), `""` = empty list. */
    val savedTagsExclude: String? = null,
    /** The tag list was stored (the message shows under the field). */
    val tagsExcludeSaved: Boolean = false,
    /** Local git history of org files (S-035 FR-D, T-193; default on). */
    val gitHistoryEnabled: Boolean = true,
    /** UI font size (S-043 FR-1, T-251); M = the current look 1:1. */
    val fontSize: FontSize = FontSize.M,
    /** Emacs-style block cursor of the editor (S-047 FR-5, T-269; default on). */
    val emacsBlockCursor: Boolean = true,
) {
    /** An empty command selects the bundled engine (ADR-0012). */
    val usingBundled: Boolean get() = commandDraft.isBlank()

    /**
     * Enabling needs either the bundled engine in this build or a locally valid
     * absolute executable path (T-047).
     */
    val canSave: Boolean
        get() = !saving && !loading &&
            (!enabled ||
                (usingBundled && bundled.bundledInBuild) ||
                validation is EmacsCommandValidation.Valid)

    /** The keyword set can be saved when it is valid (S-021 FR-3). */
    val canSaveTodoKeywords: Boolean
        get() = !loading && todoKeywordsError == null

    /** The tag list can be saved when it is valid (S-054 FR-3). */
    val canSaveTagsExclude: Boolean
        get() = !loading && tagsExcludeError == null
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
    /**
     * Called after the TODO keyword set was stored (S-021 FR-10): the app
     * resets the derived index and rebuilds it, because the stored keywords
     * depend on the set.
     */
    private val applyTodoKeywords: suspend (String?) -> Unit = {},
    /**
     * Called after the non-inherited tag list was stored (S-054 FR-5): the app
     * sends `config/set` to the engine (best-effort; a failure is only logged).
     */
    private val applyTagsExcludeFromInheritance: suspend (String?) -> Unit = {},
    private val bundledStatus: () -> BundledEmacsStatus = { BundledEmacsStatus() },
    private val helloTimeout: Duration = 2.seconds,
    private val shutdownTimeout: Duration = 2.seconds,
) : ViewModel() {

    /** Engine instance whose handshake was already attempted. */
    private var probedEngine: EmacsEngine? = null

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
                bundled = bundledStatus(),
            )
        }
    }

    /**
     * The TODO keyword set in the Emacs format (S-021 FR-8). An empty draft is
     * valid: it means "the built-in set".
     */
    fun onTodoKeywordsChanged(text: String) {
        _state.update { current ->
            current.copy(
                todoKeywordsDraft = text,
                todoKeywordsError = errorOf(text),
                todoKeywordsSaved = false,
                notice = null,
            )
        }
    }

    /**
     * Stores the keyword set (S-021 FR-8). An invalid draft is **not** stored:
     * the reason is shown under the field.
     */
    fun saveTodoKeywords() {
        val draft = _state.value.todoKeywordsDraft
        val error = errorOf(draft)
        if (error != null) {
            _state.update { it.copy(todoKeywordsError = error, notice = null) }
            return
        }
        viewModelScope.launch {
            val value = draft.trim().ifEmpty { null }
            try {
                settingsRepository.writeTodoKeywords(value)
                AppLog.event("ui.settings.todo_keywords_save")
                // The index depends on the effective set (S-021 FR-10): rebuild
                // it only when the set really changed.
                if (TodoKeywordSpec.fromTextOrDefault(value) !=
                    TodoKeywordSpec.fromTextOrDefault(_state.value.savedTodoKeywords)
                ) {
                    applyTodoKeywords(value)
                }
                _state.update {
                    it.copy(
                        savedTodoKeywords = value,
                        currentTodoKeywords = TodoKeywordSpec.format(
                            TodoKeywordSpec.fromTextOrDefault(value),
                        ),
                        todoKeywordsError = null,
                        todoKeywordsSaved = true,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update {
                    it.copy(errorMessage = error.message ?: "Cannot save settings")
                }
            }
        }
    }

    /** Restores the built-in keyword set (S-021 FR-8): an empty field. */
    fun resetTodoKeywords() {
        onTodoKeywordsChanged("")
        saveTodoKeywords()
    }

    /**
     * The non-inherited tag list (S-054 FR-3, T-300). An empty draft is valid:
     * it is stored as an empty string — "nothing is excluded" (Org `nil`),
     * unlike the TODO keywords where an empty string means "the default".
     */
    fun onTagsExcludeChanged(text: String) {
        _state.update { current ->
            current.copy(
                tagsExcludeDraft = text,
                tagsExcludeError = tagsErrorOf(text),
                tagsExcludeSaved = false,
                notice = null,
            )
        }
    }

    /**
     * Stores the non-inherited tag list (S-054 FR-2/FR-3). An invalid draft is
     * **not** stored: the reason is shown under the field. The engine is told
     * about the change only when the effective list really changed (FR-5).
     */
    fun saveTagsExclude() {
        val draft = _state.value.tagsExcludeDraft
        val error = tagsErrorOf(draft)
        if (error != null) {
            _state.update { it.copy(tagsExcludeError = error, notice = null) }
            return
        }
        viewModelScope.launch {
            // An empty draft is stored as "" (a meaningful value, S-054 FR-2).
            val value = draft.trim()
            try {
                settingsRepository.writeTagsExcludeFromInheritance(value)
                AppLog.event("ui.settings.tags_exclude_save")
                val previous = _state.value.savedTagsExclude
                if (OrgTagsExclusion.fromStorageOrDefault(value) !=
                    OrgTagsExclusion.fromStorageOrDefault(previous)
                ) {
                    applyTagsExcludeFromInheritance(value)
                }
                _state.update {
                    it.copy(
                        savedTagsExclude = value,
                        currentTagsExclude = OrgTagsExclusion.format(
                            OrgTagsExclusion.fromStorageOrDefault(value),
                        ),
                        tagsExcludeError = null,
                        tagsExcludeSaved = true,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update {
                    it.copy(errorMessage = error.message ?: "Cannot save settings")
                }
            }
        }
    }

    /** Restores the Org default (`ARCHIVE`): removes the key (S-054 FR-3). */
    fun resetTagsExclude() {
        viewModelScope.launch {
            try {
                settingsRepository.writeTagsExcludeFromInheritance(null)
                AppLog.event("ui.settings.tags_exclude_reset")
                if (OrgTagsExclusion.fromStorageOrDefault(null) !=
                    OrgTagsExclusion.fromStorageOrDefault(_state.value.savedTagsExclude)
                ) {
                    applyTagsExcludeFromInheritance(null)
                }
                _state.update {
                    it.copy(
                        tagsExcludeDraft = "",
                        savedTagsExclude = null,
                        currentTagsExclude = OrgTagsExclusion.format(OrgTagsExclusion.DEFAULT),
                        tagsExcludeError = null,
                        tagsExcludeSaved = true,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update {
                    it.copy(errorMessage = error.message ?: "Cannot save settings")
                }
            }
        }
    }

    /**
     * Local git history switch (S-035 FR-D, T-193). Applied immediately — the
     * service reads the setting before every commit, so no restart is needed.
     */
    fun onGitHistoryEnabledChange(enabled: Boolean) {
        if (_state.value.gitHistoryEnabled == enabled) return
        _state.update { it.copy(gitHistoryEnabled = enabled, errorMessage = null) }
        viewModelScope.launch {
            try {
                settingsRepository.writeGitHistoryEnabled(enabled)
                AppLog.event(
                    "ui.settings.git_history",
                    attributes = mapOf("enabled" to enabled.toString()),
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        gitHistoryEnabled = !enabled,
                        errorMessage = error.message ?: "Cannot save settings",
                    )
                }
            }
        }
    }

    /**
     * UI font size (S-043 FR-1, T-251). Applied immediately — the theme
     * observes the DataStore, so no restart is needed; the value survives
     * process death. A failed write rolls the selection back.
     */
    fun onFontSizeChange(size: FontSize) {
        val previous = _state.value.fontSize
        if (previous == size) return
        _state.update { it.copy(fontSize = size, errorMessage = null) }
        viewModelScope.launch {
            try {
                settingsRepository.writeFontSize(size)
                AppLog.event(
                    "ui.settings.font_size",
                    attributes = mapOf("size" to size.storageName),
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        fontSize = previous,
                        errorMessage = error.message ?: "Cannot save settings",
                    )
                }
            }
        }
    }

    /**
     * Editor block-cursor switch (S-047 FR-5, T-269). Applied immediately —
     * the editor observes the DataStore; a failed write rolls the switch back
     * (the [onFontSizeChange] pattern).
     */
    fun onBlockCursorChange(enabled: Boolean) {
        if (_state.value.emacsBlockCursor == enabled) return
        _state.update { it.copy(emacsBlockCursor = enabled, errorMessage = null) }
        viewModelScope.launch {
            try {
                settingsRepository.writeEmacsBlockCursor(enabled)
                AppLog.event(
                    "ui.settings.block_cursor",
                    attributes = mapOf("enabled" to enabled.toString()),
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        emacsBlockCursor = !enabled,
                        errorMessage = error.message ?: "Cannot save settings",
                    )
                }
            }
        }
    }

    /** The reason why [text] is not a valid keyword set; `null` when it is. */
    private fun errorOf(text: String): TodoKeywordError? {
        if (text.isBlank()) return null
        return when (val result = TodoKeywordSpec.parse(text)) {
            is TodoKeywordParseResult.Ok -> null
            is TodoKeywordParseResult.Error -> result.reason
        }
    }

    /** The reason why [text] is not a valid tag list; `null` when it is. */
    private fun tagsErrorOf(text: String): TagsExclusionError? =
        when (val result = OrgTagsExclusion.parse(text)) {
            is TagsExclusionParseResult.Ok -> null
            is TagsExclusionParseResult.Error -> result.reason
        }

    /** Persists the switch + command and applies them immediately. */
    fun save() {
        AppLog.event("ui.settings.save")
        val current = _state.value
        if (current.saving || current.loading) return
        if (current.enabled) {
            // Empty command = bundled engine (ADR-0012); anything else must be a
            // valid absolute path.
            if (current.usingBundled) {
                if (!current.bundled.bundledInBuild) {
                    _state.update { it.copy(errorMessage = null) }
                    return
                }
            } else {
                val validation = EmacsCommandValidator.validate(current.commandDraft)
                if (validation is EmacsCommandValidation.Invalid) {
                    _state.update { it.copy(validation = validation, errorMessage = null) }
                    return
                }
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
                        bundled = bundledStatus(),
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
        AppLog.event("ui.settings.retry")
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
        AppLog.event("ui.settings.shutdown")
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
                    // Only an enabled engine needs a usable command; the field is
                    // hidden otherwise, so do not flag empty/invalid input yet.
                    validation = EmacsCommandValidator
                        .validate(settings.emacsEngineCommand)
                        .takeIf { settings.emacsEngineEnabled },
                    bundled = bundledStatus(),
                    // The TODO keyword set (S-021 FR-8): the stored value, or an
                    // empty field (the built-in set is shown as a hint).
                    todoKeywordsDraft = settings.todoKeywords.orEmpty(),
                    currentTodoKeywords = TodoKeywordSpec.format(
                        TodoKeywordSpec.fromTextOrDefault(settings.todoKeywords),
                    ),
                    savedTodoKeywords = settings.todoKeywords,
                    todoKeywordsError = errorOf(settings.todoKeywords.orEmpty()),
                    tagsExcludeDraft = settings.tagsExcludeFromInheritance.orEmpty(),
                    savedTagsExclude = settings.tagsExcludeFromInheritance,
                    currentTagsExclude = OrgTagsExclusion.format(
                        OrgTagsExclusion.fromStorageOrDefault(
                            settings.tagsExcludeFromInheritance,
                        ),
                    ),
                    tagsExcludeError = tagsErrorOf(
                        settings.tagsExcludeFromInheritance.orEmpty(),
                    ),
                    gitHistoryEnabled = settings.gitHistoryEnabled,
                    fontSize = settings.fontSize,
                    emacsBlockCursor = settings.emacsBlockCursor,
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
                // A re-emission of the same instance (or a swap that `load`
                // already probed) must not wipe the versions we just fetched.
                val fresh = engine !== probedEngine
                if (fresh) {
                    _state.update {
                        it.copy(
                            availability = EngineAvailability.STARTING,
                            engineVersion = null,
                            protocolVersion = null,
                        )
                    }
                }
                launch {
                    engine.availability.collect { availability ->
                        // A replaced engine publishes UNAVAILABLE when it is shut
                        // down; ignore it once it is no longer the current one.
                        if (engines.value === engine) {
                            _state.update { it.copy(availability = availability) }
                        }
                    }
                }
                if (fresh) probeHello(engine)
            }
        }
    }

    private suspend fun probeHello(engine: EmacsEngine) {
        if (!_state.value.enabled) return
        if (engine is NoopEmacsEngine) return
        // The observer and `load` may both want to probe the same instance;
        // one handshake per engine instance is enough (a restart creates a new one).
        if (engine === probedEngine) return
        probedEngine = engine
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
            applyTodoKeywords: suspend (String?) -> Unit = {},
            applyTagsExcludeFromInheritance: suspend (String?) -> Unit = {},
            bundledStatus: () -> BundledEmacsStatus = { BundledEmacsStatus() },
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
                    applyTodoKeywords = applyTodoKeywords,
                    applyTagsExcludeFromInheritance = applyTagsExcludeFromInheritance,
                    bundledStatus = bundledStatus,
                ) as T
            }
        }
    }
}
