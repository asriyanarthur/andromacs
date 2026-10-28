package com.example.andromacs.feature.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.editor.CaptureFormat

/** Capture-lite route (T-032); calls [onSaved] once the note reached inbox.org. */
@Composable
fun CaptureRoute(
    repository: CaptureRepository,
    onBack: () -> Unit,
    onSaved: (CaptureCompletion) -> Unit,
    viewModelKey: String = "capture",
    modifier: Modifier = Modifier,
) {
    val viewModel: CaptureViewModel = viewModel(
        key = viewModelKey,
        factory = CaptureViewModel.factory(repository),
    )
    val state by viewModel.state.collectAsState()

    LaunchedEffect(state.completed) {
        state.completed?.let(onSaved)
    }

    CaptureScreen(
        state = state,
        onTextChanged = viewModel::onTextChanged,
        onSave = viewModel::save,
        onBack = onBack,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureScreen(
    state: CaptureUiState,
    onTextChanged: (String) -> Unit = {},
    onSave: () -> Unit = {},
    onBack: () -> Unit = {},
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
            Text(
                text = stringResource(
                    R.string.capture_target,
                    CaptureFormat.INBOX_RELATIVE_PATH,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
