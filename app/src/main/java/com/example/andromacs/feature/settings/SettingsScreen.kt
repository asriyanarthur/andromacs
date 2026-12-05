package com.example.andromacs.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.app.AppVersion
import com.example.andromacs.core.emacs.EmacsCommandValidation
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OrgTagsExclusion
import com.example.andromacs.core.parser.TagsExclusionError
import com.example.andromacs.core.parser.TodoKeywordError
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.flow.StateFlow

/**
 * Settings route (T-047): wires the ViewModel to the engine holder from
 * `AppContainer`. The engine is optional; this screen only configures it.
 */
@Composable
fun SettingsRoute(
    settingsRepository: FolderSettingsRepository,
    engines: StateFlow<EmacsEngine>,
    refreshEngine: suspend () -> Boolean,
    restartEngine: suspend () -> Boolean,
    applyTodoKeywords: suspend (String?) -> Unit = {},
    applyTagsExcludeFromInheritance: suspend (String?) -> Unit = {},
    bundledStatus: () -> com.example.andromacs.core.emacs.BundledEmacsStatus = {
        com.example.andromacs.core.emacs.BundledEmacsStatus()
    },
    onBack: () -> Unit,
    onOpenCaptureTemplates: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val viewModel: SettingsViewModel = viewModel(
        key = "settings",
        factory = SettingsViewModel.factory(
            settingsRepository = settingsRepository,
            engines = engines,
            refreshEngine = refreshEngine,
            restartEngine = restartEngine,
            applyTodoKeywords = applyTodoKeywords,
            applyTagsExcludeFromInheritance = applyTagsExcludeFromInheritance,
            bundledStatus = bundledStatus,
        ),
    )
    val state by viewModel.state.collectAsState()

    SettingsScreen(
        state = state,
        onBack = {
            AppLog.event("ui.settings.back")
            onBack()
        },
        onEnabledChange = viewModel::onEnabledChange,
        onCommandChange = viewModel::onCommandChanged,
        onSave = viewModel::save,
        onRetry = viewModel::retry,
        onShutdown = viewModel::shutdown,
        onTodoKeywordsChange = viewModel::onTodoKeywordsChanged,
        onSaveTodoKeywords = viewModel::saveTodoKeywords,
        onResetTodoKeywords = viewModel::resetTodoKeywords,
        onTagsExcludeChange = viewModel::onTagsExcludeChanged,
        onSaveTagsExclude = viewModel::saveTagsExclude,
        onResetTagsExclude = viewModel::resetTagsExclude,
        onGitHistoryEnabledChange = viewModel::onGitHistoryEnabledChange,
        onFontSizeChange = viewModel::onFontSizeChange,
        onBlockCursorChange = viewModel::onBlockCursorChange,
        onOpenCaptureTemplates = {
            AppLog.event("ui.settings.open_capture_templates")
            onOpenCaptureTemplates()
        },
        onOpenDiagnostics = {
            AppLog.event("ui.settings.open_diagnostics")
            onOpenDiagnostics()
        },
        modifier = modifier,
    )
}

/**
 * testTags of the non-inherited tag list (S-054 FR-3); Maestro flow 109 and
 * `SettingsScreenTest` use the same strings.
 */
const val TAGS_EXCLUDE_INPUT_TAG: String = "tags-exclude-input"
const val TAGS_EXCLUDE_SAVE_TAG: String = "tags-exclude-save"
const val TAGS_EXCLUDE_RESET_TAG: String = "tags-exclude-reset"

/** Settings/status screen for the optional Emacs engine (S-008, T-047). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onBack: () -> Unit = {},
    onEnabledChange: (Boolean) -> Unit = {},
    onCommandChange: (String) -> Unit = {},
    onSave: () -> Unit = {},
    onRetry: () -> Unit = {},
    onShutdown: () -> Unit = {},
    onTodoKeywordsChange: (String) -> Unit = {},
    onSaveTodoKeywords: () -> Unit = {},
    onResetTodoKeywords: () -> Unit = {},
    onTagsExcludeChange: (String) -> Unit = {},
    onSaveTagsExclude: () -> Unit = {},
    onResetTagsExclude: () -> Unit = {},
    onGitHistoryEnabledChange: (Boolean) -> Unit = {},
    onFontSizeChange: (FontSize) -> Unit = {},
    onBlockCursorChange: (Boolean) -> Unit = {},
    onOpenCaptureTemplates: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    version: AppVersion = AppVersion.current,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.settings_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.settings_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // Appearance (S-043 FR-1, T-251): the font size applies to every
            // screen immediately (the theme observes the DataStore).
            Text(
                text = stringResource(R.string.settings_appearance_section),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.settings_font_size_label),
                style = MaterialTheme.typography.bodyLarge,
            )
            FontSize.entries.forEach { size ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = state.fontSize == size,
                            onClick = { onFontSizeChange(size) },
                            enabled = !state.loading,
                            role = Role.RadioButton,
                        )
                        .testTag("settings-font-size-${size.storageName}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = state.fontSize == size,
                        onClick = null,
                        enabled = !state.loading,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(fontSizeLabel(size)),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            Text(
                text = stringResource(R.string.settings_font_size_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            // S-047 FR-5 (T-269): курсор-блок редактора, как в Emacs.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_block_cursor_label),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.weight(1f))
                Switch(
                    checked = state.emacsBlockCursor,
                    onCheckedChange = onBlockCursorChange,
                    enabled = !state.loading,
                    modifier = Modifier.testTag("settings-block-cursor"),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.settings_block_cursor_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.settings_capture_section),
                style = MaterialTheme.typography.titleMedium,
            )
            TextButton(
                onClick = onOpenCaptureTemplates,
                modifier = Modifier.testTag("settings-capture-templates"),
            ) {
                Text(text = stringResource(R.string.settings_capture_templates))
            }
            TextButton(
                onClick = onOpenDiagnostics,
                modifier = Modifier.testTag("settings-diagnostics"),
            ) {
                Text(text = stringResource(R.string.settings_diagnostics))
            }
            Spacer(Modifier.height(12.dp))

            // Local git history (S-035 FR-D, T-193).
            Text(
                text = stringResource(R.string.settings_git_history_section),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_git_history_label),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.weight(1f))
                Switch(
                    checked = state.gitHistoryEnabled,
                    onCheckedChange = onGitHistoryEnabledChange,
                    enabled = !state.loading,
                    modifier = Modifier.testTag("git-history-enabled"),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.settings_git_history_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.settings_todo_keywords_section),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.settings_todo_keywords_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            // T-232 (S-021 FR-12): настройка — fallback для файлов без своей
            // директивы; лейбл поля не меняется (Maestro 65).
            Text(
                text = stringResource(R.string.settings_todo_keywords_fallback_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("settings-todo-keywords-fallback-hint"),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.todoKeywordsDraft,
                onValueChange = onTodoKeywordsChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings-todo-keywords"),
                label = { Text(text = stringResource(R.string.settings_todo_keywords_label)) },
                singleLine = true,
                isError = state.todoKeywordsError != null,
                supportingText = {
                    val error = state.todoKeywordsError
                    if (error != null) {
                        Text(text = stringResource(todoKeywordsErrorMessage(error)))
                    } else if (state.todoKeywordsDraft.isBlank()) {
                        // Пустое поле = встроенный набор: показываем, что
                        // сейчас действует (S-021 FR-8).
                        Text(
                            text = stringResource(
                                R.string.settings_todo_keywords_current,
                                state.currentTodoKeywords,
                            ),
                        )
                    }
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onSaveTodoKeywords,
                    enabled = state.canSaveTodoKeywords,
                    modifier = Modifier.testTag("settings-todo-keywords-save"),
                ) {
                    Text(text = stringResource(R.string.settings_todo_keywords_save))
                }
                TextButton(
                    onClick = onResetTodoKeywords,
                    modifier = Modifier.testTag("settings-todo-keywords-reset"),
                ) {
                    Text(text = stringResource(R.string.settings_todo_keywords_reset))
                }
            }
            if (state.todoKeywordsSaved) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_todo_keywords_saved),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("settings-todo-keywords-notice"),
                )
            }
            Spacer(Modifier.height(12.dp))

            // S-054 FR-3 (T-300): теги, не наследуемые детьми в org-запросах
            // (org-tags-exclude-from-inheritance). Пустая строка — валидное
            // значение: «наследуется всё»; «Сбросить» — умолчание ARCHIVE.
            Text(
                text = stringResource(R.string.settings_tags_exclude_section),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.settings_tags_exclude_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.tagsExcludeDraft,
                onValueChange = onTagsExcludeChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TAGS_EXCLUDE_INPUT_TAG),
                label = { Text(text = stringResource(R.string.settings_tags_exclude_label)) },
                singleLine = true,
                isError = state.tagsExcludeError != null,
                supportingText = {
                    val error = state.tagsExcludeError
                    if (error != null) {
                        Text(text = stringResource(tagsExcludeErrorMessage(error)))
                    } else {
                        Text(
                            text = stringResource(
                                R.string.settings_tags_exclude_current,
                                currentTagsExcludeText(state.currentTagsExclude),
                            ),
                        )
                    }
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onSaveTagsExclude,
                    enabled = state.canSaveTagsExclude,
                    modifier = Modifier.testTag(TAGS_EXCLUDE_SAVE_TAG),
                ) {
                    Text(text = stringResource(R.string.settings_tags_exclude_save))
                }
                TextButton(
                    onClick = onResetTagsExclude,
                    modifier = Modifier.testTag(TAGS_EXCLUDE_RESET_TAG),
                ) {
                    Text(text = stringResource(R.string.settings_tags_exclude_reset))
                }
            }
            if (state.tagsExcludeSaved) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_tags_exclude_saved),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("tags-exclude-saved"),
                )
            }
            Spacer(Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.emacs_settings_section),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.emacs_settings_experimental),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.emacs_enabled_label),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.weight(1f))
                Switch(
                    checked = state.enabled,
                    onCheckedChange = onEnabledChange,
                    enabled = !state.loading,
                    modifier = Modifier.testTag("emacs-enabled"),
                )
            }

            if (state.enabled) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when {
                        !state.usingBundled -> stringResource(R.string.emacs_mode_external)
                        state.bundled.available -> stringResource(
                            R.string.emacs_mode_bundled,
                            state.bundled.version,
                        )
                        state.bundled.bundledInBuild -> stringResource(
                            R.string.emacs_mode_bundled_installing,
                            state.bundled.version,
                        )
                        else -> stringResource(R.string.emacs_mode_bundled_missing)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.usingBundled && !state.bundled.bundledInBuild) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.testTag("emacs-mode"),
                )
                Spacer(Modifier.height(8.dp))
                val invalid = (state.validation as? EmacsCommandValidation.Invalid)
                    ?.takeIf { !state.usingBundled }
                OutlinedTextField(
                    value = state.commandDraft,
                    onValueChange = onCommandChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("emacs-command"),
                    label = { Text(text = stringResource(R.string.emacs_command_label)) },
                    singleLine = true,
                    isError = invalid != null,
                    supportingText = {
                        Text(
                            text = if (invalid == null) {
                                stringResource(R.string.emacs_command_hint)
                            } else {
                                stringResource(validationMessage(invalid.reason))
                            },
                        )
                    },
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onSave,
                    enabled = state.canSave,
                    modifier = Modifier.testTag("emacs-save"),
                ) {
                    Text(
                        text = if (state.saving) {
                            stringResource(R.string.emacs_saving)
                        } else {
                            stringResource(R.string.emacs_save)
                        },
                    )
                }
                TextButton(
                    onClick = onRetry,
                    enabled = state.enabled && !state.loading,
                    modifier = Modifier.testTag("emacs-retry"),
                ) {
                    Text(text = stringResource(R.string.emacs_retry))
                }
                TextButton(
                    onClick = onShutdown,
                    enabled = state.enabled && !state.loading,
                    modifier = Modifier.testTag("emacs-shutdown"),
                ) {
                    Text(text = stringResource(R.string.emacs_shutdown))
                }
            }

            Spacer(Modifier.height(16.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.emacs_status_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = statusText(state),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.enabled &&
                            state.availability == EngineAvailability.UNAVAILABLE
                        ) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.testTag("emacs-status-detail"),
                    )
                    state.engineVersion?.let { version ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.emacs_engine_version, version),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    state.protocolVersion?.let { version ->
                        Text(
                            text = stringResource(R.string.emacs_protocol_version, version),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    state.errorMessage?.let { message ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("emacs-error"),
                        )
                    }
                }
            }

            state.notice?.let { notice ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        when (notice) {
                            SettingsNotice.SAVED -> R.string.emacs_saved
                            SettingsNotice.RESTARTED -> R.string.emacs_restarted
                            SettingsNotice.STOPPED -> R.string.emacs_stopped
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("emacs-notice"),
                )
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.emacs_local_only),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )

            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.settings_about_section),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.settings_about_version, version.release),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("app-version"),
            )
            Text(
                text = stringResource(R.string.settings_about_build, version.buildLabel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("app-build"),
            )
        }
    }
}

/** The label of one font size option (S-043 FR-1, T-251). */
private fun fontSizeLabel(size: FontSize): Int = when (size) {
    FontSize.XS -> R.string.settings_font_size_xs
    FontSize.S -> R.string.settings_font_size_s
    FontSize.M -> R.string.settings_font_size_m
    FontSize.L -> R.string.settings_font_size_l
}

@Composable
private fun statusText(state: SettingsUiState): String = when {
    state.loading -> stringResource(R.string.emacs_status_loading)
    !state.enabled -> stringResource(R.string.emacs_disabled_explanation)
    !state.usingBundled && state.validation is EmacsCommandValidation.Invalid ->
        stringResource(R.string.emacs_command_needed)
    state.usingBundled && !state.bundled.bundledInBuild ->
        stringResource(R.string.emacs_status_bundled_missing)
    state.availability == EngineAvailability.AVAILABLE -> stringResource(R.string.emacs_status_available)
    state.availability == EngineAvailability.STARTING -> stringResource(R.string.emacs_status_starting)
    else -> stringResource(R.string.emacs_status_unavailable_explained)
}

private fun validationMessage(reason: EmacsCommandValidation.Reason): Int = when (reason) {
    EmacsCommandValidation.Reason.EMPTY -> R.string.emacs_validation_empty
    EmacsCommandValidation.Reason.NOT_ABSOLUTE -> R.string.emacs_validation_not_absolute
    EmacsCommandValidation.Reason.HOME_RELATIVE -> R.string.emacs_validation_home_relative
    EmacsCommandValidation.Reason.SHELL_METACHARACTER -> R.string.emacs_validation_shell
    EmacsCommandValidation.Reason.WHITESPACE -> R.string.emacs_validation_whitespace
    EmacsCommandValidation.Reason.NUL -> R.string.emacs_validation_nul
    EmacsCommandValidation.Reason.INVALID_PATH -> R.string.emacs_validation_invalid_path
}

/**
 * The "Сейчас: …" value of the non-inherited tag list (S-054 FR-3): an empty
 * effective list says so explicitly, the Org default is marked AS the default.
 */
@Composable
private fun currentTagsExcludeText(current: String): String = when {
    current.isEmpty() -> stringResource(R.string.settings_tags_exclude_current_empty)
    current == OrgTagsExclusion.format(OrgTagsExclusion.DEFAULT) ->
        stringResource(R.string.settings_tags_exclude_current_default, current)

    else -> current
}

private fun tagsExcludeErrorMessage(reason: TagsExclusionError): Int = when (reason) {
    TagsExclusionError.INVALID_CHAR -> R.string.settings_tags_exclude_error_invalid
    TagsExclusionError.TOO_LONG -> R.string.settings_tags_exclude_error_too_long
}

/** The message of an invalid TODO keyword set (S-021 FR-3). */
private fun todoKeywordsErrorMessage(reason: TodoKeywordError): Int = when (reason) {
    TodoKeywordError.EMPTY -> R.string.settings_todo_keywords_error_empty
    TodoKeywordError.NO_ACTIVE_KEYWORDS -> R.string.settings_todo_keywords_error_no_active
    TodoKeywordError.DUPLICATE -> R.string.settings_todo_keywords_error_duplicate
    TodoKeywordError.TOO_LONG -> R.string.settings_todo_keywords_error_too_long
}
