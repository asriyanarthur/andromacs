package com.example.andromacs.feature.refile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument

/** Refile route (S-009 FR-1, T-050). */
@Composable
fun RefileRoute(
    repository: RefileRepository,
    sourcePath: String,
    sourceStartLine: Int,
    viewModelKey: String,
    onCancel: () -> Unit,
    onMoved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: RefileViewModel = viewModel(
        key = viewModelKey,
        factory = RefileViewModel.factory(repository, sourcePath, sourceStartLine),
    )
    val state by viewModel.state.collectAsState()

    LaunchedEffect(state.moved) {
        if (state.moved) onMoved()
    }

    BackHandler(onBack = {
        AppLog.event("ui.refile.back")
        onCancel()
    })

    RefileScreen(
        state = state,
        sourcePath = sourcePath,
        onCancel = {
            // The top-bar action is the explicit "cancel" button.
            AppLog.event("ui.refile.cancel")
            onCancel()
        },
        onFileSelected = viewModel::selectFile,
        onHeadlineSelected = viewModel::selectHeadline,
        onRootSelected = viewModel::selectRoot,
        onBackToFiles = viewModel::backToFiles,
        onConfirm = viewModel::confirm,
        modifier = modifier,
    )
}

/** Two-step target picker: file, then headline (or file root). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefileScreen(
    state: RefileUiState,
    sourcePath: String,
    onCancel: () -> Unit = {},
    onFileSelected: (String) -> Unit = {},
    onHeadlineSelected: (Headline) -> Unit = {},
    onRootSelected: () -> Unit = {},
    onBackToFiles: () -> Unit = {},
    onConfirm: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.refile_title)) },
                navigationIcon = {
                    TextButton(onClick = onCancel) {
                        Text(text = stringResource(R.string.refile_cancel))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Text(
                text = stringResource(R.string.refile_source, sourcePath),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            when {
                state.loadingFiles -> CenteredProgress()
                state.selectedFile == null -> FilePicker(
                    state = state,
                    onFileSelected = onFileSelected,
                    modifier = Modifier.weight(1f),
                )

                else -> TargetPicker(
                    state = state,
                    onHeadlineSelected = onHeadlineSelected,
                    onRootSelected = onRootSelected,
                    onBackToFiles = onBackToFiles,
                    modifier = Modifier.weight(1f),
                )
            }

            state.failure?.let { failure ->
                Text(
                    text = failureMessage(failure),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("refile-error"),
                )
                state.partialRolledBack?.let { rolledBack ->
                    Text(
                        text = stringResource(
                            if (rolledBack) {
                                R.string.refile_partial_rolled_back
                            } else {
                                R.string.refile_partial_danger
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

            if (state.selectedFile != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onConfirm,
                        enabled = state.canConfirm,
                        modifier = Modifier.testTag("refile-confirm"),
                    ) {
                        Text(text = stringResource(R.string.refile_confirm))
                    }
                    if (state.busy) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CenteredProgress() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun FilePicker(
    state: RefileUiState,
    onFileSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.refile_choose_file),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(items = state.files, key = { it }) { file ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("refile-file-$file")
                        .clickable { onFileSelected(file) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(text = file, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun TargetPicker(
    state: RefileUiState,
    onHeadlineSelected: (Headline) -> Unit,
    onRootSelected: () -> Unit,
    onBackToFiles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.selectedFile.orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onBackToFiles,
                modifier = Modifier.testTag("refile-back-to-files"),
            ) {
                Text(text = stringResource(R.string.refile_back))
            }
        }

        TextButton(
            onClick = onRootSelected,
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .testTag("refile-root"),
        ) {
            Text(
                text = if (state.targetIsRoot) {
                    stringResource(R.string.refile_root_selected)
                } else {
                    stringResource(R.string.refile_root)
                },
            )
        }

        val document = state.document
        if (state.loadingDocument || document == null) {
            CenteredProgress()
            return@Column
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(items = flatten(document), key = { pair -> pair.first.startLine }) { (headline, depth) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp + (depth * 16).dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = headline.title.ifEmpty { "—" },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { onHeadlineSelected(headline) },
                        modifier = Modifier.testTag("refile-target-${headline.startLine}"),
                    ) {
                        Text(
                            text = if (state.selectedTargetStartLine == headline.startLine) {
                                stringResource(R.string.refile_selected)
                            } else {
                                stringResource(R.string.refile_select)
                            },
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun failureMessage(failure: RefileFailure): String = stringResource(
    when (failure) {
        RefileFailure.SOURCE_NOT_FOUND -> R.string.refile_error_source
        RefileFailure.TARGET_NOT_FOUND -> R.string.refile_error_target
        RefileFailure.NOT_A_HEADLINE -> R.string.refile_error_not_headline
        RefileFailure.TARGET_IS_SOURCE -> R.string.refile_error_self
        RefileFailure.TARGET_INSIDE_SOURCE -> R.string.refile_error_descendant
        RefileFailure.INVALID_TARGET -> R.string.refile_error_invalid_target
        RefileFailure.MIRROR_STALE -> R.string.refile_error_stale
        RefileFailure.CONFLICT -> R.string.refile_error_conflict
        RefileFailure.FILE_MISSING -> R.string.refile_error_missing
        RefileFailure.SAVE_ERROR -> R.string.refile_error_save
        RefileFailure.LOAD_FAILED -> R.string.refile_error_load
    },
)

private fun flatten(document: OrgDocument): List<Pair<Headline, Int>> {
    val result = mutableListOf<Pair<Headline, Int>>()
    fun walk(headlines: List<Headline>, depth: Int) {
        for (headline in headlines) {
            result += headline to depth
            walk(headline.children, depth + 1)
        }
    }
    walk(document.roots, 0)
    return result
}
