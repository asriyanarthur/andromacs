package com.example.andromacs.feature.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.feature.outline.NarrowingSession
import com.example.andromacs.ui.theme.AndromacsTheme

/**
 * Editor screen route (S-005 FR-1, T-028).
 *
 * The ViewModel is keyed by path and reloads when entering, so returning from
 * a later refresh shows current mirror content. Back with dirty content is
 * guarded by a confirmation dialog. Save and undo/redo are T-029/T-031.
 */
@Composable
fun EditorRoute(
    relativePath: String,
    repository: EditorDocumentRepository,
    saveRepository: EditorSaveRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    narrowingSession: NarrowingSession = NarrowingSession(),
) {
    val viewModel: EditorViewModel = viewModel(
        key = "editor:$relativePath",
        factory = EditorViewModel.factory(
            relativePath = relativePath,
            repository = repository,
            saveRepository = saveRepository,
            narrowingSession = narrowingSession,
        ),
    )
    LaunchedEffect(relativePath) { viewModel.load() }
    val state by viewModel.state.collectAsState()
    val confirmDiscard by viewModel.confirmDiscard.collectAsState()
    val saveState by viewModel.saveState.collectAsState()
    val historyState by viewModel.historyState.collectAsState()
    val narrowing by viewModel.narrowingState.collectAsState()

    // A conflict dialog must be resolved explicitly; Back must not open the
    // discard dialog on top of it.
    val requestBack = {
        AppLog.event("ui.editor.back")
        if (!viewModel.requestExit()) onBack()
    }
    BackHandler(enabled = saveState !is EditorSaveState.Conflict) {
        requestBack()
    }

    EditorScreen(
        relativePath = relativePath,
        state = state,
        confirmDiscard = confirmDiscard,
        saveState = saveState,
        canUndo = historyState.canUndo,
        canRedo = historyState.canRedo,
        onUndo = { viewModel.undo() },
        onRedo = { viewModel.redo() },
        onBackRequested = requestBack,
        onStay = viewModel::cancelExit,
        onDiscard = {
            viewModel.cancelExit()
            onBack()
        },
        onTextChanged = viewModel::onTextChanged,
        onSave = viewModel::save,
        onResolveConflict = viewModel::resolveConflict,
        onSaveCopy = viewModel::saveCopy,
        onRetry = viewModel::retry,
        narrowing = narrowing,
        onShowWholeFile = viewModel::showWholeFile,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    relativePath: String,
    state: EditorState,
    onBackRequested: () -> Unit,
    confirmDiscard: Boolean = false,
    saveState: EditorSaveState = EditorSaveState.Idle,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onStay: () -> Unit = {},
    onDiscard: () -> Unit = {},
    onTextChanged: (String) -> Unit = {},
    onSave: () -> Unit = {},
    onResolveConflict: (ConflictResolution) -> Unit = {},
    onSaveCopy: () -> Unit = {},
    onRetry: () -> Unit = {},
    narrowing: EditorNarrowingState = EditorNarrowingState(),
    onShowWholeFile: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val fileName = relativePath.substringAfterLast('/')
    val dirty = (state as? EditorState.Loaded)?.buffer?.isDirty == true
    val saving = saveState is EditorSaveState.Saving
    val undoLabel = stringResource(R.string.editor_undo)
    val redoLabel = stringResource(R.string.editor_redo)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = fileName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBackRequested) {
                        Text(stringResource(R.string.editor_back))
                    }
                },
                actions = {
                    IconButton(
                        onClick = onUndo,
                        enabled = canUndo && !saving,
                        modifier = Modifier
                            .testTag("editor-undo")
                            .semantics { contentDescription = undoLabel },
                    ) {
                        Text(text = "↶", style = MaterialTheme.typography.titleLarge)
                    }
                    IconButton(
                        onClick = onRedo,
                        enabled = canRedo && !saving,
                        modifier = Modifier
                            .testTag("editor-redo")
                            .semantics { contentDescription = redoLabel },
                    ) {
                        Text(text = "↷", style = MaterialTheme.typography.titleLarge)
                    }
                    if (dirty) {
                        Text(
                            text = stringResource(R.string.editor_unsaved_marker),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                    }
                    // T-029/T-030: save pipeline; disabled while clean/saving.
                    TextButton(
                        onClick = onSave,
                        enabled = dirty && !saving,
                    ) {
                        Text(stringResource(R.string.editor_save))
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (state) {
                EditorState.Loading -> EditorLoading()
                is EditorState.Loaded -> EditorContent(
                    buffer = state.buffer,
                    saveState = saveState,
                    narrowing = narrowing,
                    onTextChanged = onTextChanged,
                    onSaveCopy = onSaveCopy,
                    onShowWholeFile = onShowWholeFile,
                )
                is EditorState.Error -> EditorErrorContent(state = state, onRetry = onRetry)
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = onStay,
            title = { Text(stringResource(R.string.editor_discard_title)) },
            text = { Text(stringResource(R.string.editor_discard_text)) },
            confirmButton = {
                TextButton(onClick = onDiscard) {
                    Text(stringResource(R.string.editor_discard_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onStay) {
                    Text(stringResource(R.string.editor_stay))
                }
            },
        )
    }

    val conflictState = saveState as? EditorSaveState.Conflict
    if (conflictState != null) {
        AlertDialog(
            // Three explicit choices; dismissing without a decision keeps the
            // dialog (the original external file is never touched implicitly).
            onDismissRequest = {},
            title = { Text(stringResource(R.string.editor_conflict_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.editor_conflict_text,
                        conflictState.conflict.externalFingerprint.sha256Hex.take(8),
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    AppLog.event("ui.editor.conflict_mine")
                    onResolveConflict(ConflictResolution.USE_MINE)
                }) {
                    Text(stringResource(R.string.editor_conflict_use_mine))
                }
            },
            dismissButton = {
                Column {
                    TextButton(onClick = {
                        AppLog.event("ui.editor.conflict_theirs")
                        onResolveConflict(ConflictResolution.KEEP_THEIRS)
                    }) {
                        Text(stringResource(R.string.editor_conflict_keep_theirs))
                    }
                    TextButton(onClick = {
                        AppLog.event("ui.editor.conflict_copy")
                        onResolveConflict(ConflictResolution.SAVE_COPY)
                    }) {
                        Text(stringResource(R.string.editor_conflict_save_copy))
                    }
                }
            },
        )
    }
}

@Composable
private fun EditorContent(
    buffer: EditorBuffer,
    saveState: EditorSaveState,
    narrowing: EditorNarrowingState,
    onTextChanged: (String) -> Unit,
    onSaveCopy: () -> Unit,
    onShowWholeFile: () -> Unit,
) {
    // Fall back to the whole document if the window does not fit the buffer
    // (the VM re-validates, but the screen must never crash on a stale range).
    val window = narrowing.window?.takeIf { it.endExclusive <= buffer.lineCount }
    val text = if (window != null) buffer.windowText(window) else buffer.editableText()
    Column(modifier = Modifier.fillMaxSize()) {
        NarrowBanner(narrowing = narrowing, onShowWholeFile = onShowWholeFile)
        SaveBanner(saveState, onSaveCopy)
        BasicTextField(
            value = text,
            onValueChange = onTextChanged,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(16.dp)
                .testTag("editor-text"),
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        )
    }
}

/**
 * Narrowing banner above the text field (S-017 FR-7, T-103).
 *
 * Shown only while the editor is narrowed: the focused headline title plus the
 * "show whole file" action. [EditorNarrowingState.focusLost] explains a stale
 * session range (the whole file is shown, nothing is lost).
 */
@Composable
private fun NarrowBanner(
    narrowing: EditorNarrowingState,
    onShowWholeFile: () -> Unit,
) {
    if (!narrowing.isNarrowed && !narrowing.focusLost) return
    Column(modifier = Modifier.fillMaxWidth()) {
        if (narrowing.window != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor-narrow-banner"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.editor_narrow_banner,
                        narrowing.title.orEmpty(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp),
                )
                TextButton(
                    onClick = onShowWholeFile,
                    modifier = Modifier.testTag("editor-narrow-show-all"),
                ) {
                    Text(stringResource(R.string.outline_narrow_show_all))
                }
            }
        }
        if (narrowing.focusLost) {
            Text(
                text = stringResource(R.string.outline_narrow_focus_lost),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("editor-narrow-focus-lost"),
            )
        }
    }
}

@Composable
private fun SaveBanner(state: EditorSaveState, onSaveCopy: () -> Unit) {
    val text = when (state) {
        EditorSaveState.Idle -> return
        EditorSaveState.Saving -> stringResource(R.string.editor_saving)
        is EditorSaveState.Saved -> if (state.usedFallback) {
            stringResource(R.string.editor_saved_fallback)
        } else {
            stringResource(R.string.editor_saved)
        }

        EditorSaveState.TheirsLoaded -> stringResource(R.string.editor_theirs_loaded)
        is EditorSaveState.CopySaved -> stringResource(R.string.editor_copy_saved, state.fileName)
        is EditorSaveState.Conflict -> stringResource(R.string.editor_save_conflict)
        is EditorSaveState.Error -> {
            val base = stringResource(
                when (state.code) {
                    SaveErrorCode.PERMISSION_DENIED -> R.string.editor_save_permission_denied
                    SaveErrorCode.PROVIDER_ERROR -> R.string.editor_save_provider_error
                    SaveErrorCode.FILE_MISSING -> R.string.editor_save_file_missing
                    SaveErrorCode.CONFLICT -> R.string.editor_save_conflict
                },
            )
            if (state.mirrorWritten) {
                base + " " + stringResource(R.string.editor_save_mirror_copy)
            } else {
                base
            }
        }
    }

    val isProblem = state is EditorSaveState.Conflict || state is EditorSaveState.Error
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (isProblem) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (state is EditorSaveState.Error && state.code == SaveErrorCode.FILE_MISSING) {
            TextButton(
                onClick = onSaveCopy,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            ) {
                Text(stringResource(R.string.editor_save_copy_action))
            }
        }
    }
}

@Composable
private fun EditorLoading() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(text = stringResource(R.string.editor_loading))
        }
    }
}

@Composable
private fun EditorErrorContent(state: EditorState.Error, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
        ) {
            Text(
                text = stringResource(R.string.editor_error_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    when (state.reason) {
                        EditorErrorReason.ROOT_ID_MISSING -> R.string.editor_error_root_id
                        EditorErrorReason.NOT_IN_MIRROR -> R.string.editor_error_not_in_mirror
                        EditorErrorReason.READ_ERROR -> R.string.editor_error_read
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            state.message?.let { detail ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) {
                Text(stringResource(R.string.editor_retry))
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun EditorScreenPreview() {
    AndromacsTheme {
        EditorScreen(
            relativePath = "todo.org",
            state = EditorState.Loaded(
                EditorBuffer.fromText(
                    "* TODO Fix the door handle [#A] :home:\n" +
                        "Body text.\n" +
                        "** DONE Child\n",
                ),
            ),
            onBackRequested = {},
        )
    }
}
