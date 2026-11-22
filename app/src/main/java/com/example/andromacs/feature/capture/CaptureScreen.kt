package com.example.andromacs.feature.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.emacs.EmacsCaptureSource
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.NoopEmacsEngine
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.editor.CaptureFormat

/**
 * Capture route (T-032); calls [onSaved] once the note reached its target.
 *
 * T-094 (S-016 US-21): hosts two modes — the native quick note (default) and
 * the Emacs template mode. The Emacs mode is offered only when an engine and
 * writer are wired, and enterable only while the engine is enabled (FR-7);
 * the native path is untouched and stays the default when Emacs is off.
 */
@Composable
fun CaptureRoute(
    repository: CaptureRepository,
    onBack: () -> Unit,
    onSaved: (CaptureCompletion) -> Unit,
    viewModelKey: String = "capture",
    templateRepository: CaptureTemplateRepository? = null,
    templateWriter: CaptureTemplateWriter? = null,
    emacsEngine: EmacsEngine? = null,
    emacsCaptureWriter: EmacsCaptureWriter? = null,
    modifier: Modifier = Modifier,
) {
    val engineEnabled = emacsEngine != null && emacsEngine !is NoopEmacsEngine &&
        emacsCaptureWriter != null
    var emacsMode by rememberSaveable { mutableStateOf(false) }
    val useEmacs = emacsMode && engineEnabled

    val viewModel: CaptureViewModel = viewModel(
        key = viewModelKey,
        factory = CaptureViewModel.factory(repository, templateRepository, templateWriter),
    )
    val state by viewModel.state.collectAsState()

    LaunchedEffect(state.completed) {
        state.completed?.let(onSaved)
    }

    if (useEmacs) {
        val source = remember(emacsEngine) { EmacsCaptureSource(engine = { emacsEngine }) }
        EmacsCaptureRoute(
            source = source,
            writer = emacsCaptureWriter,
            onBack = onBack,
            onSaved = onSaved,
            onNativeMode = { emacsMode = false },
            viewModelKey = "$viewModelKey:emacs",
            modifier = modifier,
        )
    } else {
        CaptureScreen(
            state = state,
            onTextChanged = viewModel::onTextChanged,
            onSave = viewModel::save,
            onTemplateSelected = viewModel::onTemplateSelected,
            onBack = {
                AppLog.event("ui.capture.back")
                onBack()
            },
            emacsModeAvailable = if (emacsEngine != null) engineEnabled else null,
            onEmacsMode = { emacsMode = true },
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CaptureScreen(
    state: CaptureUiState,
    onTextChanged: (String) -> Unit = {},
    onSave: () -> Unit = {},
    onTemplateSelected: (String) -> Unit = {},
    onBack: () -> Unit = {},
    emacsModeAvailable: Boolean? = null,
    onEmacsMode: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.capture_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.editor_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Emacs capture mode (T-094, S-016 US-21): offered only when the
            // route wires it; disabled with an explanation when the engine is
            // off (FR-7). `null` keeps the plain native screen unchanged.
            if (emacsModeAvailable != null) {
                FilterChip(
                    selected = false,
                    onClick = onEmacsMode,
                    enabled = emacsModeAvailable,
                    label = { Text(stringResource(R.string.capture_mode_emacs)) },
                    modifier = Modifier.testTag("capture-mode-emacs"),
                )
                if (!emacsModeAvailable) {
                    Text(
                        text = stringResource(R.string.agenda_query_engine_required),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("capture-emacs-required"),
                    )
                }
            }
            if (state.templates.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.capture_template_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.templates.forEach { template ->
                        FilterChip(
                            selected = template.id == state.selectedTemplateId,
                            onClick = {
                                AppLog.event("ui.capture.template_select")
                                onTemplateSelected(template.id)
                            },
                            label = { Text(template.name) },
                            modifier = Modifier.testTag("capture-template-${template.id}"),
                        )
                    }
                }
            }
            Text(
                text = stringResource(
                    R.string.capture_target,
                    state.selectedTemplate?.targetFile ?: CaptureFormat.INBOX_RELATIVE_PATH,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("capture-target"),
            )
            OutlinedTextField(
                value = state.text,
                onValueChange = onTextChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("capture-text"),
                label = { Text(stringResource(R.string.capture_label)) },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Default,
                ),
            )
            if (state.errorCode != null) {
                Text(
                    text = captureErrorText(state),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = onSave,
                    enabled = state.canSave,
                    modifier = Modifier.testTag("capture-save"),
                ) {
                    if (state.saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(R.string.capture_save))
                    }
                }
            }
        }
    }
}

@Composable
private fun captureErrorText(state: CaptureUiState): String {
    val base = stringResource(
        when (state.errorCode) {
            SaveErrorCode.PERMISSION_DENIED -> R.string.capture_error_permission
            SaveErrorCode.PROVIDER_ERROR -> R.string.capture_error_provider
            SaveErrorCode.FILE_MISSING -> R.string.capture_error_missing
            SaveErrorCode.CONFLICT -> R.string.capture_error_conflict
            null -> R.string.capture_error_provider
        },
    )
    val detail = state.errorMessage
    return if (detail.isNullOrBlank()) base else base + " " + detail
}
