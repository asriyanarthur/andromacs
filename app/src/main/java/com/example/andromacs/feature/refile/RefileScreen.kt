package com.example.andromacs.feature.refile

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EmacsRefileSource
import com.example.andromacs.core.emacs.NoopEmacsEngine
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument

/** Refile route (S-009 FR-1, T-050; Emacs mode T-095, S-016 US-22). */
@Composable
fun RefileRoute(
    repository: RefileRepository,
    sourcePath: String,
    sourceStartLine: Int,
    viewModelKey: String,
    onCancel: () -> Unit,
    onMoved: () -> Unit,
    emacsEngine: EmacsEngine? = null,
    emacsWriter: EmacsRefileWriter? = null,
    modifier: Modifier = Modifier,
) {
    val engineEnabled = emacsEngine != null && emacsEngine !is NoopEmacsEngine && emacsWriter != null
    var emacsMode by rememberSaveable { mutableStateOf(false) }
    val useEmacs = emacsMode && engineEnabled
    val emacsSource = remember(emacsEngine) {
        emacsEngine?.let { engine -> EmacsRefileSource(engine = { engine }) }
    }
    val viewModel: RefileViewModel = viewModel(
        key = viewModelKey,
        factory = RefileViewModel.factory(
            repository, sourcePath, sourceStartLine, emacsSource, emacsWriter,
        ),
    )
    val state by viewModel.state.collectAsState()

    LaunchedEffect(state.moved) {
        if (state.moved) onMoved()
    }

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
        emacsModeAvailable = if (emacsEngine != null) engineEnabled else null,
        emacsMode = useEmacs,
        onEmacsMode = { emacsMode = true },
        onNativeMode = {
            emacsMode = false
            viewModel.cancelPreview()
        },
        onPlan = viewModel::planEmacs,
        onWriteEmacs = viewModel::writeEmacs,
        onCancelPreview = viewModel::cancelPreview,
        onRePlan = viewModel::rePlan,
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
    emacsModeAvailable: Boolean? = null,
    emacsMode: Boolean = false,
    onEmacsMode: () -> Unit = {},
    onNativeMode: () -> Unit = {},
    onPlan: () -> Unit = {},
    onWriteEmacs: () -> Unit = {},
    onCancelPreview: () -> Unit = {},
    onRePlan: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (emacsMode) R.string.refile_emacs_title else R.string.refile_title,
                        ),
                    )
                },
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

            // Mode selector (T-095): native refile (default) or Emacs rules.
            // Offered only when the route wires an engine; disabled with an
            // explanation when the engine is off (FR-7).
            if (emacsModeAvailable != null) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = !emacsMode,
                        onClick = onNativeMode,
                        label = { Text(stringResource(R.string.refile_mode_native)) },
                        modifier = Modifier.testTag("refile-mode-native"),
                    )
                    FilterChip(
                        selected = emacsMode,
                        onClick = onEmacsMode,
                        enabled = emacsModeAvailable,
                        label = { Text(stringResource(R.string.refile_mode_emacs)) },
                        modifier = Modifier.testTag("refile-mode-emacs"),
                    )
                }
                if (!emacsModeAvailable) {
                    Text(
                        text = stringResource(R.string.agenda_query_engine_required),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .testTag("refile-emacs-required"),
                    )
                }
            }

            val preview = state.preview
            if (emacsMode && preview != null) {
                EmacsRefilePreviewPane(
                    state = state,
                    preview = preview,
                    onWrite = onWriteEmacs,
                    onCancelPreview = onCancelPreview,
                    modifier = Modifier.weight(1f),
                )
            } else {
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

            // Emacs stale preview (S-016 §8): offer a re-plan instead of writing
            // at a possibly wrong line.
            if (emacsMode && state.stale) {
                Text(
                    text = stringResource(R.string.refile_emacs_stale),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("refile-emacs-stale"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Button(
                        onClick = onRePlan,
                        modifier = Modifier.testTag("refile-emacs-replan"),
                    ) {
                        Text(stringResource(R.string.refile_emacs_replan))
                    }
                }
            }

            if (emacsMode && state.emacsError != null && !state.stale) {
                Text(
                    text = emacsRefileErrorText(state.emacsError, state.emacsErrorDetail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("refile-emacs-error"),
                )
            }

            if (state.selectedFile != null && !(emacsMode && preview != null)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = if (emacsMode) onPlan else onConfirm,
                        enabled = if (emacsMode) state.canPlan else state.canConfirm,
                        modifier = Modifier.testTag(if (emacsMode) "refile-plan" else "refile-confirm"),
                    ) {
                        if (emacsMode && state.planning) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                text = stringResource(
                                    if (emacsMode) R.string.refile_emacs_plan else R.string.refile_confirm,
                                ),
                            )
                        }
                    }
                    if (state.busy) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

/** Two-file preview of an Emacs refile plan (T-095, FR-4). */
@Composable
private fun EmacsRefilePreviewPane(
    state: RefileUiState,
    preview: EmacsRefilePreview,
    onWrite: () -> Unit,
    onCancelPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.refile_emacs_preview_label),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(
                R.string.refile_emacs_leaving,
                preview.sourcePath,
                preview.rangeStart,
                preview.rangeEnd,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = preview.removedText,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp).testTag("refile-emacs-preview-source"),
            )
        }
        Text(
            text = stringResource(
                R.string.refile_emacs_arriving,
                preview.targetPath,
                preview.targetLine,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = preview.text,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp).testTag("refile-emacs-preview-target"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            OutlinedButton(
                onClick = onCancelPreview,
                modifier = Modifier.testTag("refile-emacs-cancel"),
            ) {
                Text(stringResource(R.string.refile_emacs_cancel))
            }
            Button(
                onClick = onWrite,
                enabled = state.canWrite,
                modifier = Modifier.padding(start = 8.dp).testTag("refile-emacs-write"),
            ) {
                if (state.writing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.refile_emacs_write))
                }
            }
        }
    }
}

@Composable
private fun emacsRefileErrorText(error: EmacsRefileError, detail: String?): String {
    val base = stringResource(
        when (error) {
            EmacsRefileError.NOT_SYNCED -> R.string.refile_emacs_not_synced
            EmacsRefileError.STALE -> R.string.refile_emacs_stale
            EmacsRefileError.UNAVAILABLE -> R.string.refile_emacs_unavailable
            EmacsRefileError.TIMEOUT -> R.string.refile_emacs_timeout
            EmacsRefileError.ENGINE -> R.string.refile_emacs_engine_error
            EmacsRefileError.INVALID -> R.string.refile_emacs_invalid
            EmacsRefileError.SAME_FILE -> R.string.refile_emacs_same_file
            EmacsRefileError.TOO_LARGE -> R.string.refile_emacs_too_large
        },
    )
    return if (error == EmacsRefileError.ENGINE && !detail.isNullOrBlank()) {
        "$base $detail"
    } else {
        base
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
