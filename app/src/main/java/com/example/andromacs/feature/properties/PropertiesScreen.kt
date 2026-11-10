package com.example.andromacs.feature.properties

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.logging.AppLog

/** Properties route (S-009 FR-2, T-051). */
@Composable
fun PropertiesRoute(
    repository: PropertiesRepository,
    relativePath: String,
    startLine: Int,
    viewModelKey: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: PropertiesViewModel = viewModel(
        key = viewModelKey,
        factory = PropertiesViewModel.factory(repository, relativePath, startLine),
    )
    val state by viewModel.state.collectAsState()

    LaunchedEffect(state.saved) {
        if (state.saved) onSaved()
    }

    BackHandler(onBack = {
        AppLog.event("ui.properties.back")
        onBack()
    })

    PropertiesScreen(
        state = state,
        onBack = {
            AppLog.event("ui.properties.back")
            onBack()
        },
        onKeyChanged = viewModel::onKeyChanged,
        onValueChanged = viewModel::onValueChanged,
        onAdd = viewModel::addRow,
        onRemove = viewModel::removeRow,
        onSave = viewModel::save,
        modifier = modifier,
    )
}

/** Key/value editor for one headline's `:PROPERTIES:` drawer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PropertiesScreen(
    state: PropertiesUiState,
    onBack: () -> Unit = {},
    onKeyChanged: (Int, String) -> Unit = { _, _ -> },
    onValueChanged: (Int, String) -> Unit = { _, _ -> },
    onAdd: () -> Unit = {},
    onRemove: (Int) -> Unit = {},
    onSave: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.properties_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.properties_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (state.loading) {
                CircularProgressIndicator()
                return@Column
            }

            Text(
                text = state.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.properties_explanation),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            if (state.rows.isEmpty()) {
                Text(
                    text = stringResource(R.string.properties_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("properties-empty"),
                )
                Spacer(Modifier.height(8.dp))
            }

            state.rows.forEachIndexed { index, row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = row.key,
                        onValueChange = { onKeyChanged(index, it) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("properties-key-$index"),
                        label = { Text(text = stringResource(R.string.properties_key)) },
                        singleLine = true,
                        isError = index in state.invalidRows,
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = row.value,
                        onValueChange = { onValueChanged(index, it) },
                        modifier = Modifier
                            .weight(1.4f)
                            .testTag("properties-value-$index"),
                        label = { Text(text = stringResource(R.string.properties_value)) },
                        singleLine = true,
                        isError = index in state.invalidRows,
                    )
                    TextButton(
                        onClick = { onRemove(index) },
                        modifier = Modifier.testTag("properties-remove-$index"),
                    ) {
                        Text(text = "×")
                    }
                }
            }

            TextButton(
                onClick = onAdd,
                modifier = Modifier.testTag("properties-add"),
            ) {
                Text(text = stringResource(R.string.properties_add))
            }

            state.failure?.let { failure ->
                Text(
                    text = failureMessage(failure),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("properties-error"),
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onSave,
                    enabled = state.canSave,
                    modifier = Modifier.testTag("properties-save"),
                ) {
                    Text(
                        text = if (state.busy) {
                            stringResource(R.string.properties_saving)
                        } else {
                            stringResource(R.string.properties_save)
                        },
                    )
                }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onBack) {
                    Text(text = stringResource(R.string.properties_cancel))
                }
            }
        }
    }
}

@Composable
private fun failureMessage(failure: PropertiesFailure): String = stringResource(
    when (failure) {
        PropertiesFailure.LOAD_FAILED -> R.string.properties_error_load
        PropertiesFailure.NOT_FOUND -> R.string.properties_error_not_found
        PropertiesFailure.INVALID_KEY -> R.string.properties_error_invalid_key
        PropertiesFailure.DUPLICATE_KEY -> R.string.properties_error_duplicate
        PropertiesFailure.MALFORMED_BLOCK -> R.string.properties_error_malformed
        PropertiesFailure.MIRROR_STALE -> R.string.properties_error_stale
        PropertiesFailure.CONFLICT -> R.string.properties_error_conflict
        PropertiesFailure.FILE_MISSING -> R.string.properties_error_missing
        PropertiesFailure.SAVE_ERROR -> R.string.properties_error_save
    },
)
