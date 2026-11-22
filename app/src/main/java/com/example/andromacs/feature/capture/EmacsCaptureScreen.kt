package com.example.andromacs.feature.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.emacs.EmacsCaptureSource
import com.example.andromacs.core.logging.AppLog

/** Emacs capture route (T-094, S-016 US-21); calls [onSaved] once written. */
@Composable
fun EmacsCaptureRoute(
    source: EmacsCaptureSource,
    writer: EmacsCaptureWriter,
    onBack: () -> Unit,
    onSaved: (CaptureCompletion) -> Unit,
    onNativeMode: () -> Unit,
    viewModelKey: String,
    modifier: Modifier = Modifier,
) {
    val viewModel: EmacsCaptureViewModel = viewModel(
        key = viewModelKey,
        factory = EmacsCaptureViewModel.factory(source, writer),
    )
    val state by viewModel.state.collectAsState()

    LaunchedEffect(state.completed) {
        state.completed?.let(onSaved)
    }

    EmacsCaptureScreen(
        state = state,
        onTemplateChanged = viewModel::onTemplateChanged,
        onTitleChanged = viewModel::onTitleChanged,
        onTargetChanged = viewModel::onTargetChanged,
        onOlpChanged = viewModel::onOlpChanged,
        onRender = viewModel::render,
        onWrite = viewModel::write,
        onCancelPreview = viewModel::cancelPreview,
        onReRender = viewModel::reRender,
        onNativeMode = onNativeMode,
        onBack = {
            AppLog.event("ui.capture.back")
            onBack()
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmacsCaptureScreen(
    state: EmacsCaptureUiState,
    onTemplateChanged: (String) -> Unit = {},
    onTitleChanged: (String) -> Unit = {},
    onTargetChanged: (String) -> Unit = {},
    onOlpChanged: (String) -> Unit = {},
    onRender: () -> Unit = {},
    onWrite: () -> Unit = {},
    onCancelPreview: () -> Unit = {},
    onReRender: () -> Unit = {},
    onNativeMode: () -> Unit = {},
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.capture_emacs_title)) },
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
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Mode selector: back to the native quick note, Emacs mode active.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = false,
                    onClick = onNativeMode,
                    label = { Text(stringResource(R.string.capture_mode_native)) },
                    modifier = Modifier.testTag("capture-mode-native"),
                )
                FilterChip(
                    selected = true,
                    onClick = {},
                    label = { Text(stringResource(R.string.capture_mode_emacs)) },
                    modifier = Modifier.testTag("capture-mode-emacs"),
                )
            }

            val preview = state.preview
            if (preview == null) {
                EmacsCaptureForm(
                    state = state,
                    onTemplateChanged = onTemplateChanged,
                    onTitleChanged = onTitleChanged,
                    onTargetChanged = onTargetChanged,
                    onOlpChanged = onOlpChanged,
                    onRender = onRender,
                )
            } else {
                EmacsCapturePreviewPane(
                    state = state,
                    preview = preview,
                    onWrite = onWrite,
                    onCancelPreview = onCancelPreview,
                )
            }

            // Stale preview (S-016 §8): whether the CAS conflict hit at render
            // time (no preview yet) or at write time (preview shown), offer a
            // re-render instead of writing at a possibly wrong line.
            if (state.stale) {
                Text(
                    text = stringResource(R.string.capture_emacs_stale),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("emacs-capture-stale"),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(
                        onClick = onReRender,
                        modifier = Modifier.testTag("emacs-capture-rerender"),
                    ) {
                        Text(stringResource(R.string.capture_emacs_rerender))
                    }
                }
            }

            if (state.error != null && !state.stale) {
                Text(
                    text = emacsCaptureErrorText(state.error, state.errorDetail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("emacs-capture-error"),
                )
            }
        }
    }
}

@Composable
private fun EmacsCaptureForm(
    state: EmacsCaptureUiState,
    onTemplateChanged: (String) -> Unit,
    onTitleChanged: (String) -> Unit,
    onTargetChanged: (String) -> Unit,
    onOlpChanged: (String) -> Unit,
    onRender: () -> Unit,
) {
    OutlinedTextField(
        value = state.title,
        onValueChange = onTitleChanged,
        modifier = Modifier.fillMaxWidth().testTag("emacs-capture-title"),
        label = { Text(stringResource(R.string.capture_emacs_headline_label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
    )
    OutlinedTextField(
        value = state.template,
        onValueChange = onTemplateChanged,
        modifier = Modifier.fillMaxWidth().testTag("emacs-capture-template"),
        label = { Text(stringResource(R.string.capture_emacs_template_label)) },
        minLines = 3,
    )
    OutlinedTextField(
        value = state.targetPath,
        onValueChange = onTargetChanged,
        modifier = Modifier.fillMaxWidth().testTag("emacs-capture-target"),
        label = { Text(stringResource(R.string.capture_emacs_target_label)) },
        singleLine = true,
    )
    OutlinedTextField(
        value = state.olp,
        onValueChange = onOlpChanged,
        modifier = Modifier.fillMaxWidth().testTag("emacs-capture-olp"),
        label = { Text(stringResource(R.string.capture_emacs_olp_label)) },
        singleLine = true,
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Button(
            onClick = onRender,
            enabled = state.canRender,
            modifier = Modifier.testTag("emacs-capture-render"),
        ) {
            if (state.rendering) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text(stringResource(R.string.capture_emacs_render))
            }
        }
    }
    if (state.rendering) {
        Text(
            text = stringResource(R.string.capture_emacs_rendering),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmacsCapturePreviewPane(
    state: EmacsCaptureUiState,
    preview: EmacsCapturePreview,
    onWrite: () -> Unit,
    onCancelPreview: () -> Unit,
) {
    Text(
        text = stringResource(R.string.capture_emacs_preview_label),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        text = stringResource(R.string.capture_emacs_position, preview.targetPath, preview.line),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("emacs-capture-position"),
    )
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = preview.insert,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(12.dp).testTag("emacs-capture-preview"),
        )
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        OutlinedButton(
            onClick = onCancelPreview,
            modifier = Modifier.testTag("emacs-capture-cancel"),
        ) {
            Text(stringResource(R.string.capture_emacs_cancel))
        }
        Button(
            onClick = onWrite,
            enabled = state.canWrite,
            modifier = Modifier.padding(start = 8.dp).testTag("emacs-capture-write"),
        ) {
            if (state.writing) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text(stringResource(R.string.capture_emacs_write))
            }
        }
    }
}

@Composable
private fun emacsCaptureErrorText(error: EmacsCaptureError, detail: String?): String {
    val base = stringResource(
        when (error) {
            EmacsCaptureError.NOT_SYNCED -> R.string.capture_emacs_not_synced
            EmacsCaptureError.STALE -> R.string.capture_emacs_stale
            EmacsCaptureError.UNAVAILABLE -> R.string.capture_emacs_unavailable
            EmacsCaptureError.TIMEOUT -> R.string.capture_emacs_timeout
            EmacsCaptureError.ENGINE -> R.string.capture_emacs_engine_error
            EmacsCaptureError.INVALID -> R.string.capture_emacs_invalid
        },
    )
    return if (error == EmacsCaptureError.ENGINE && !detail.isNullOrBlank()) {
        "$base $detail"
    } else {
        base
    }
}
