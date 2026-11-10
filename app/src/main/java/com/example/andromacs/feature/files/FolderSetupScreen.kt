package com.example.andromacs.feature.files

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.core.io.FolderAccessProblem
import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.ScanProgress
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.mirror.MirrorStatus
import com.example.andromacs.feature.capture.CaptureCompletion
import com.example.andromacs.ui.theme.AndromacsTheme

/**
 * Entry point of the M1 file flow (docs/10-ui-flows.md, flow 1):
 * folder picker → scan → file list. Tapping a file delegates to [onFileClick];
 * T-025 opens the outline screen, so this composable stays navigation-agnostic.
 *
 * The screen and state are still named "FolderSetup*" because one state
 * machine owns folder selection and the list until navigation arrives (M3);
 * see docs/tasks/T-014-file-list-screen.md.
 */
@Composable
fun FolderSetupRoute(
    viewModel: FolderSetupViewModel,
    onFileClick: (OrgFileSummary) -> Unit,
    emacsEngine: EmacsEngine,
    onSearch: () -> Unit = {},
    onAgenda: () -> Unit = {},
    onCapture: () -> Unit = {},
    onSettings: () -> Unit = {},
    captureCompletion: CaptureCompletion? = null,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsState()
    val mirrorStatus by viewModel.mirrorStatus.collectAsState()
    val mirrorEnabled by viewModel.mirrorEnabled.collectAsState()
    val emacsAvailability by emacsEngine.availability.collectAsState(
        initial = EngineAvailability.STARTING,
    )

    // OpenDocumentTree returns `null` when the user cancels: the ViewModel
    // deliberately keeps the current state in that case (S-002 edge case).
    val pickFolder = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        viewModel.onFolderPicked(uri?.toString())
    }

    FolderSetupScreen(
        state = state,
        onChooseFolder = { pickFolder.launch(null) },
        onRefresh = viewModel::refresh,
        onFileClick = onFileClick,
        mirrorStatus = mirrorStatus,
        mirrorEnabled = mirrorEnabled,
        onMirrorEnabledChange = viewModel::setMirrorEnabled,
        emacsAvailability = emacsAvailability,
        onSearch = onSearch,
        onAgenda = onAgenda,
        onCapture = onCapture,
        onSettings = onSettings,
        captureCompletion = captureCompletion,
        modifier = modifier,
    )
}

@Composable
fun FolderSetupScreen(
    state: FolderSetupState,
    onChooseFolder: () -> Unit,
    onRefresh: () -> Unit = {},
    onFileClick: (OrgFileSummary) -> Unit = {},
    mirrorStatus: MirrorStatus? = null,
    mirrorEnabled: Boolean = true,
    onMirrorEnabledChange: (Boolean) -> Unit = {},
    emacsAvailability: EngineAvailability? = null,
    onSearch: () -> Unit = {},
    onAgenda: () -> Unit = {},
    onCapture: () -> Unit = {},
    onSettings: () -> Unit = {},
    captureCompletion: CaptureCompletion? = null,
    modifier: Modifier = Modifier,
) {
    val captureLabel = stringResource(R.string.capture_open)
    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            if (state is FolderSetupState.Loaded) {
                FloatingActionButton(
                    onClick = {
                        AppLog.event("ui.files.capture")
                        onCapture()
                    },
                    modifier = Modifier
                        .testTag("capture-open")
                        .semantics { contentDescription = captureLabel },
                ) {
                    Text(text = "+", style = MaterialTheme.typography.headlineSmall)
                }
            }
        },
    ) { innerPadding ->
        val contentModifier = Modifier.padding(innerPadding)

        when (state) {
            is FolderSetupState.Loading -> LoadingContent(
                progress = state.progress,
                modifier = contentModifier,
            )

            is FolderSetupState.NoFolder -> PickerContent(
                accessFailed = state.accessFailed,
                onChooseFolder = {
                    AppLog.event("ui.files.pick_folder")
                    onChooseFolder()
                },
                modifier = contentModifier,
            )

            is FolderSetupState.Loaded -> FilesContent(
                folderUri = state.folderUri,
                files = state.files,
                warningsCount = state.warnings.size,
                lastScanAtEpochMillis = state.lastScanAtEpochMillis,
                mirrorStatus = mirrorStatus,
                mirrorEnabled = mirrorEnabled,
                onMirrorEnabledChange = { enabled ->
                    AppLog.event("ui.files.toggle_sync")
                    onMirrorEnabledChange(enabled)
                },
                emacsAvailability = emacsAvailability,
                onChooseFolder = {
                    AppLog.event("ui.files.choose_another")
                    onChooseFolder()
                },
                onRefresh = {
                    AppLog.event("ui.files.refresh")
                    onRefresh()
                },
                onFileClick = { file ->
                    AppLog.event(
                        "ui.files.open",
                        attributes = mapOf("file" to file.relativePath),
                    )
                    onFileClick(file)
                },
                onSearch = {
                    AppLog.event("ui.files.search")
                    onSearch()
                },
                onAgenda = {
                    AppLog.event("ui.files.agenda")
                    onAgenda()
                },
                onSettings = {
                    AppLog.event("ui.files.settings")
                    onSettings()
                },
                captureCompletion = captureCompletion,
                modifier = contentModifier,
            )

            is FolderSetupState.Error -> ErrorContent(
                message = state.message,
                onChooseFolder = {
                    AppLog.event("ui.files.choose_another")
                    onChooseFolder()
                },
                onRefresh = {
                    AppLog.event("ui.files.refresh")
                    onRefresh()
                },
                modifier = contentModifier,
            )

            is FolderSetupState.FolderUnavailable -> UnavailableContent(
                folderUri = state.folderUri,
                problem = state.problem,
                onChooseFolder = {
                    AppLog.event("ui.files.choose_another")
                    onChooseFolder()
                },
                onRefresh = {
                    AppLog.event("ui.files.refresh")
                    onRefresh()
                },
                modifier = contentModifier,
            )
        }
    }
}

@Composable
private fun LoadingContent(
    progress: ScanProgress?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(
                text = if (progress == null) {
                    stringResource(R.string.folder_loading)
                } else {
                    stringResource(
                        R.string.folder_scanning_progress,
                        progress.directoriesVisited,
                        progress.filesFound,
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PickerContent(
    accessFailed: Boolean,
    onChooseFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.folder_picker_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.folder_picker_explanation),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        if (accessFailed) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.folder_access_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onChooseFolder,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.folder_picker_choose))
        }
    }
}

@Composable
private fun FilesContent(
    folderUri: String,
    files: List<OrgFileSummary>,
    warningsCount: Int,
    lastScanAtEpochMillis: Long?,
    mirrorStatus: MirrorStatus?,
    mirrorEnabled: Boolean,
    onMirrorEnabledChange: (Boolean) -> Unit,
    emacsAvailability: EngineAvailability?,
    onChooseFolder: () -> Unit,
    onRefresh: () -> Unit,
    onFileClick: (OrgFileSummary) -> Unit,
    onSearch: () -> Unit,
    onAgenda: () -> Unit,
    onSettings: () -> Unit,
    captureCompletion: CaptureCompletion?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.files_title),
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onSettings,
                    modifier = Modifier.testTag("files-settings"),
                ) {
                    Text(text = stringResource(R.string.files_settings))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = folderUri,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onSearch,
                    modifier = Modifier.testTag("files-search"),
                ) {
                    Text(text = stringResource(R.string.files_search))
                }
                TextButton(
                    onClick = onAgenda,
                    modifier = Modifier.testTag("files-agenda"),
                ) {
                    Text(text = stringResource(R.string.files_agenda))
                }
                TextButton(onClick = onRefresh) {
                    Text(text = stringResource(R.string.files_refresh))
                }
                TextButton(onClick = onChooseFolder) {
                    Text(text = stringResource(R.string.files_choose_another))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                emacsAvailability?.let { availability ->
                    Text(
                        text = stringResource(
                            when (availability) {
                                EngineAvailability.AVAILABLE -> R.string.emacs_status_available
                                EngineAvailability.STARTING -> R.string.emacs_status_starting
                                EngineAvailability.UNAVAILABLE -> R.string.emacs_status_unavailable
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (availability == EngineAvailability.UNAVAILABLE) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.testTag("emacs-status"),
                    )
                }
                Text(
                    text = stringResource(R.string.files_count, files.size),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            lastScanAtEpochMillis?.let { scannedAt ->
                Text(
                    text = stringResource(R.string.files_last_scan, relativeTime(scannedAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (warningsCount > 0) {
                Text(
                    text = stringResource(R.string.files_warnings, warningsCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            captureCompletion?.let { completion ->
                Text(
                    text = stringResource(
                        if (completion.created) {
                            R.string.capture_created
                        } else {
                            R.string.capture_appended
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("capture-result"),
                )
            }
            mirrorStatus?.let { status ->
                MirrorStatusSection(status = status)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.mirror_enabled_label),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.weight(1f))
                Switch(
                    checked = mirrorEnabled,
                    onCheckedChange = onMirrorEnabledChange,
                )
            }
        }

        if (files.isEmpty()) {
            EmptyFilesContent(modifier = Modifier.weight(1f))
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(items = files, key = { file -> file.relativePath }) { file ->
                    FileListItem(
                        file = file,
                        onClick = { onFileClick(file) },
                    )
                }
            }
        }
    }
}

/**
 * One row of the file list: name/path on the left, size and mtime on the
 * right. Public so T-014 instrumented tests and future screens can reuse it.
 */
@Composable
fun FileListItem(
    file: OrgFileSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("file:${file.relativePath}")
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (file.relativePath != file.displayName) {
                Text(
                    text = file.relativePath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formattedFileSize(file.sizeBytes),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = file.lastModifiedEpochMillis?.let { relativeTime(it) }
                    ?: stringResource(R.string.file_value_unknown),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyFilesContent(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.files_empty_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.files_empty_explanation),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ErrorContent(
    message: String?,
    onChooseFolder: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.folder_scan_error_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.folder_scan_error_explanation),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onRefresh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.folder_scan_retry))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onChooseFolder,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.files_choose_another))
        }
    }
}

@Composable
private fun UnavailableContent(
    folderUri: String,
    problem: FolderAccessProblem,
    onChooseFolder: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.folder_unavailable_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(
                when (problem) {
                    FolderAccessProblem.PERMISSION_DENIED ->
                        R.string.folder_unavailable_permission_denied

                    FolderAccessProblem.FOLDER_MISSING -> R.string.folder_unavailable_missing
                    FolderAccessProblem.PROVIDER_ERROR ->
                        R.string.folder_unavailable_provider_error
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = folderUri,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onRefresh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.folder_unavailable_retry))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onChooseFolder,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.files_choose_another))
        }
    }
}

@Composable
private fun formattedFileSize(sizeBytes: Long?): String {
    if (sizeBytes == null) return stringResource(R.string.file_value_unknown)
    val context = LocalContext.current
    return Formatter.formatShortFileSize(context, sizeBytes)
}

/**
 * Relative time for recent files, absolute date for old ones — the system
 * formatter decides and localizes (S-002 T-014 risk note).
 */
private fun relativeTime(epochMillis: Long): String =
    DateUtils.getRelativeTimeSpanString(
        epochMillis,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()

@Preview(showBackground = true)
@Composable
private fun FolderPickerPreview() {
    AndromacsTheme {
        FolderSetupScreen(
            state = FolderSetupState.NoFolder(),
            onChooseFolder = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FilesPreview() {
    AndromacsTheme {
        FolderSetupScreen(
            state = FolderSetupState.Loaded(
                folderUri = "content://com.android.externalstorage.documents/tree/primary%3AOrg",
                files = listOf(
                    OrgFileSummary("inbox.org", "inbox.org", 2_048L, 1_700_000_000_000L),
                    OrgFileSummary("projects/todo.org", "todo.org", 42_000L, 1_699_000_000_000L),
                    OrgFileSummary("archive/old.org", "old.org", null, null),
                ),
                lastScanAtEpochMillis = 1_700_000_100_000L,
            ),
            onChooseFolder = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun EmptyFilesPreview() {
    AndromacsTheme {
        FolderSetupScreen(
            state = FolderSetupState.Loaded(
                folderUri = "content://tree/primary%3AEmpty",
                files = emptyList(),
                lastScanAtEpochMillis = 1_700_000_100_000L,
            ),
            onChooseFolder = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ScanningPreview() {
    AndromacsTheme {
        FolderSetupScreen(
            state = FolderSetupState.Loading(ScanProgress(directoriesVisited = 12, filesFound = 34)),
            onChooseFolder = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FolderScanErrorPreview() {
    AndromacsTheme {
        FolderSetupScreen(
            state = FolderSetupState.Error(
                folderUri = "content://tree/primary%3AOrg",
                message = "Permission denied",
            ),
            onChooseFolder = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FolderUnavailablePreview() {
    AndromacsTheme {
        FolderSetupScreen(
            state = FolderSetupState.FolderUnavailable(
                folderUri = "content://tree/primary%3AOrg",
                problem = FolderAccessProblem.PERMISSION_DENIED,
            ),
            onChooseFolder = {},
        )
    }
}
