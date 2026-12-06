package com.example.andromacs.feature.versions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.mx.MxPaletteSheet
import com.example.andromacs.ui.keys.EmacsScreenKey
import com.example.andromacs.ui.keys.ScreenSurface
import com.example.andromacs.ui.keys.rememberEmacsKeyboardHost
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.ui.theme.AppMono

/**
 * Versions list route (S-035 FR-E, T-194): reads the history of one file, opens
 * the read-only view of a version.
 */
@Composable
fun FileVersionsRoute(
    relativePath: String,
    history: VersionHistory,
    saveRepository: EditorSaveRepository,
    onBack: () -> Unit,
    onOpenVersion: (String) -> Unit,
    onOpenSettings: () -> Unit,
    /** S-058 FR-8 (T-310): buffer commands of the versions palette. */
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    onOpenBuffers: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val viewModel: FileVersionsViewModel = viewModel(
        key = FileVersionsViewModel.viewModelKey(relativePath),
        factory = FileVersionsViewModel.factory(relativePath, history, saveRepository),
    )
    val state by viewModel.state.collectAsState()
    val notice by viewModel.notice.collectAsState()
    LaunchedEffect(relativePath) { viewModel.load() }

    FileVersionsScreen(
        relativePath = relativePath,
        state = state,
        notice = notice,
        onBack = onBack,
        onOpenVersion = onOpenVersion,
        onOpenSettings = onOpenSettings,
        onResetHistory = viewModel::resetHistory,
        onSwitchToBuffer = onSwitchToBuffer,
        onKillBuffer = onKillBuffer,
        onOpenBuffers = onOpenBuffers,
        modifier = modifier,
    )
}

/** List of versions of one file, newest first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileVersionsScreen(
    relativePath: String,
    state: FileVersionsUiState,
    notice: VersionsNotice? = null,
    onBack: () -> Unit = {},
    onOpenVersion: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onResetHistory: () -> Unit = {},
    /** S-058 FR-8 (T-310): buffer commands; `null` (tests) hides them. */
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    onOpenBuffers: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var mxSheetOpen by rememberSaveable { mutableStateOf(false) }
    var emacsHostRef by remember {
        mutableStateOf<com.example.andromacs.ui.keys.EmacsKeyboardHost?>(null)
    }
    // S-058 FR-1/FR-4 (T-310): общий клавиатурный слой — Alt+x открывает
    // палитру версий (isearch + буферные команды, без org/occur).
    val emacsHost = rememberEmacsKeyboardHost(
        surface = ScreenSurface.VERSION,
        panelOpen = false,
        dialogOpen = mxSheetOpen,
    ) { key, source ->
        when (key) {
            EmacsScreenKey.MX -> {
                mxSheetOpen = true
                AppLog.event(
                    "ui.mx.open",
                    attributes = mapOf("screen" to "version", "source" to source),
                )
                true
            }
            EmacsScreenKey.KEYBOARD_QUIT -> {
                emacsHostRef?.hideKeyboard()
                true
            }
            EmacsScreenKey.ISEARCH_FORWARD,
            EmacsScreenKey.ISEARCH_BACKWARD,
            EmacsScreenKey.PAGE_DOWN,
            EmacsScreenKey.PAGE_UP,
            -> false
        }
    }
    LaunchedEffect(emacsHost) { emacsHostRef = emacsHost }
    val mxCommands = remember(onSwitchToBuffer, onKillBuffer, onOpenBuffers) {
        MxCommands.forVersion().filter { command ->
            when (command.id) {
                MxCommands.SWITCH_TO_BUFFER -> onSwitchToBuffer != null
                MxCommands.KILL_BUFFER -> onKillBuffer != null
                MxCommands.LIST_BUFFERS -> onOpenBuffers != null
                else -> true
            }
        }
    }
    if (mxSheetOpen) {
        MxPaletteSheet(
            commands = mxCommands,
            onDismiss = { mxSheetOpen = false },
            onCommand = { command ->
                mxSheetOpen = false
                AppLog.event(
                    "ui.mx.command",
                    attributes = mapOf("id" to command.id, "target" to "buffer"),
                )
                when (command.id) {
                    MxCommands.SWITCH_TO_BUFFER -> onSwitchToBuffer?.invoke()
                    MxCommands.KILL_BUFFER -> onKillBuffer?.invoke()
                    MxCommands.LIST_BUFFERS -> onOpenBuffers?.invoke()
                }
            },
        )
    }
    Scaffold(
        modifier = modifier.fillMaxSize().then(emacsHost.rootModifier),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.versions_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.versions_back))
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
            // S-058 FR-2 (T-310): скрытый держатель IME (1 dp).
            emacsHost.imeField()
            noticeMessage(notice)?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (notice == VersionsNotice.Restored) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("versions-notice"),
                )
            }
            when (state) {
                FileVersionsUiState.Loading -> LoadingBlock(stringResource(R.string.versions_loading))

                is FileVersionsUiState.Versions -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { emacsHost.showKeyboard() })
                            }
                            .testTag("versions-list"),
                    ) {
                        itemsIndexed(state.items) { index, item ->
                            VersionRow(
                                item = item,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("versions-item-$index")
                                    .clickable { onOpenVersion(item.hash) },
                            )
                            HorizontalDivider()
                        }
                        item {
                            Text(
                                text = stringResource(R.string.versions_uninstall_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }

                is FileVersionsUiState.Empty -> MessageBlock(
                    text = stringResource(R.string.versions_empty),
                    testTag = "versions-empty",
                )

                FileVersionsUiState.Disabled -> MessageBlock(
                    text = stringResource(R.string.versions_disabled),
                    testTag = "versions-disabled",
                    action = stringResource(R.string.versions_enable) to onOpenSettings,
                    actionTag = "versions-enable",
                )

                FileVersionsUiState.Unavailable -> MessageBlock(
                    text = stringResource(R.string.versions_unavailable),
                    testTag = "versions-unavailable",
                )

                is FileVersionsUiState.Error -> {
                    val message = state.message
                        ?.takeIf { it.isNotBlank() }
                        ?.let { stringResource(R.string.versions_error, it) }
                        ?: stringResource(R.string.versions_error_generic)
                    MessageBlock(
                        text = message,
                        testTag = "versions-error",
                        action = if (state.canReset) {
                            stringResource(R.string.versions_reset) to onResetHistory
                        } else {
                            null
                        },
                        actionTag = "versions-reset",
                    )
                }
            }
        }
    }
}

/** One version row: `date · #short` plus the commit message (S-035 §7). */
@Composable
private fun VersionRow(
    item: VersionItem,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            text = stringResource(R.string.versions_item_line, item.dateText, item.shortHash),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (item.message.isNotBlank()) {
            Text(
                text = item.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Version view route (S-035 FR-F, T-194): read-only text of one version and the
 * restore action. Shares the ViewModel with the list (same key per file).
 */
@Composable
fun VersionViewRoute(
    relativePath: String,
    hash: String,
    history: VersionHistory,
    saveRepository: EditorSaveRepository,
    onBack: () -> Unit,
    onRestored: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: FileVersionsViewModel = viewModel(
        key = FileVersionsViewModel.viewModelKey(relativePath),
        factory = FileVersionsViewModel.factory(relativePath, history, saveRepository),
    )
    val content by viewModel.content.collectAsState()
    val confirmRestore by viewModel.confirmRestore.collectAsState()
    val restoring by viewModel.restoring.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val restored by viewModel.restored.collectAsState()
    val listState by viewModel.state.collectAsState()

    val item = (listState as? FileVersionsUiState.Versions)
        ?.items
        ?.firstOrNull { it.hash == hash }
    // Re-opens once the list has resolved the tapped row (process-death restore
    // lands on the view before the list loaded), so the header has the date.
    LaunchedEffect(hash, item?.hash) {
        viewModel.openVersion(hash, item)
    }
    LaunchedEffect(restored) {
        if (restored) {
            viewModel.consumeRestored()
            onRestored()
        }
    }

    VersionViewScreen(
        relativePath = relativePath,
        content = content,
        confirmRestore = confirmRestore,
        restoring = restoring,
        notice = notice,
        onBack = {
            viewModel.clearNotice()
            onBack()
        },
        onRestore = viewModel::requestRestore,
        onDismissRestore = viewModel::dismissRestore,
        onConfirmRestore = viewModel::confirmRestore,
        modifier = modifier,
    )
}

/** Read-only text of one version with the restore button (FR-F). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VersionViewScreen(
    relativePath: String,
    content: VersionContentState,
    confirmRestore: VersionItem? = null,
    restoring: Boolean = false,
    notice: VersionsNotice? = null,
    onBack: () -> Unit = {},
    onRestore: (VersionItem) -> Unit = {},
    onDismissRestore: () -> Unit = {},
    onConfirmRestore: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = versionTitle(content),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.versions_back))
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
            noticeMessage(notice)?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("version-notice"),
                )
            }
            when (content) {
                VersionContentState.Idle,
                VersionContentState.Loading -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingBlock(stringResource(R.string.versions_loading_version))
                }

                VersionContentState.Missing -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.versions_restore_missing),
                        modifier = Modifier
                            .padding(16.dp)
                            .testTag("version-missing"),
                    )
                }

                is VersionContentState.Error -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = content.message
                            ?.takeIf { it.isNotBlank() }
                            ?.let { stringResource(R.string.versions_error, it) }
                            ?: stringResource(R.string.versions_error_generic),
                        modifier = Modifier
                            .padding(16.dp)
                            .testTag("version-view-error"),
                    )
                }

                is VersionContentState.Loaded -> {
                    Text(
                        text = content.text,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = AppMono,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("version-view"),
                    )
                    Button(
                        onClick = { onRestore(content.item) },
                        enabled = !restoring,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                            .testTag("version-restore"),
                    ) {
                        Text(text = stringResource(R.string.versions_restore_button))
                    }
                }
            }
        }
    }

    confirmRestore?.let { item ->
        AlertDialog(
            onDismissRequest = onDismissRestore,
            title = { Text(text = stringResource(R.string.versions_restore_button)) },
            text = {
                Text(
                    text = if (item.dateText.isNotBlank()) {
                        stringResource(
                            R.string.versions_restore_confirm_text,
                            relativePath.substringAfterLast('/'),
                            item.dateText,
                        )
                    } else {
                        stringResource(
                            R.string.versions_restore_confirm_text_hash,
                            relativePath.substringAfterLast('/'),
                        )
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmRestore,
                    modifier = Modifier.testTag("version-restore-confirm"),
                ) {
                    Text(text = stringResource(R.string.versions_restore_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRestore) {
                    Text(text = stringResource(R.string.versions_restore_cancel))
                }
            },
        )
    }
}

@Composable
private fun versionTitle(content: VersionContentState): String = when (content) {
    is VersionContentState.Loaded -> if (content.item.dateText.isNotBlank()) {
        stringResource(
            R.string.versions_version_title,
            content.item.dateText,
            content.item.shortHash,
        )
    } else {
        stringResource(R.string.versions_version_title_hash, content.item.shortHash)
    }

    else -> stringResource(R.string.versions_title)
}

@Composable
private fun noticeMessage(notice: VersionsNotice?): String? = when (notice) {
    null -> null
    VersionsNotice.Restored -> stringResource(R.string.versions_restored)
    VersionsNotice.RestoreConflict -> stringResource(R.string.versions_restore_conflict)
    VersionsNotice.VersionMissing -> stringResource(R.string.versions_restore_missing)
    is VersionsNotice.Failure -> notice.message
        ?.takeIf { it.isNotBlank() }
        ?.let { stringResource(R.string.versions_restore_error_detail, it) }
        ?: stringResource(R.string.versions_restore_failed)

    is VersionsNotice.ResetFailed -> notice.message
        ?.takeIf { it.isNotBlank() }
        ?.let { stringResource(R.string.versions_reset_error_detail, it) }
        ?: stringResource(R.string.versions_reset_failed)
}

@Composable
private fun LoadingBlock(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(text = text)
        }
    }
}

/** Empty/disabled/unavailable/error block with an optional action. */
@Composable
private fun MessageBlock(
    text: String,
    testTag: String,
    action: Pair<String, () -> Unit>? = null,
    actionTag: String? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = text)
            if (action != null) {
                Spacer(Modifier.height(12.dp))
                TextButton(
                    onClick = action.second,
                    modifier = if (actionTag != null) Modifier.testTag(actionTag) else Modifier,
                ) {
                    Text(text = action.first)
                }
            }
        }
    }
}
