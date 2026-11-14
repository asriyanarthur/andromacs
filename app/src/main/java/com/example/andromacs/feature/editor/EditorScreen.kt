package com.example.andromacs.feature.editor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.feature.outline.NarrowingSession
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.theme.AndromacsTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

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
    /**
     * Контекстное действие системной «Назад» для диспетчера навигации
     * (S-026 FR-3): dirty-буфер показывает диалог «Отменить изменения».
     */
    backGuard: ScreenBackGuard? = null,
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
    // T-152/S-028 FR-1: dirty is computed once per buffer change (the buffer
    // caches it) and handed to the screen instead of being read a second time
    // in composition.
    val dirty = (state as? EditorState.Loaded)?.buffer?.isDirty == true

    // T-154: guard against losing unsaved input on large files (the autofill
    // binder crash, T-150/T-151; the real fix is the windowed editor, S-029).
    // The size comes from the already loaded buffer — `serializedSize` is
    // cached per buffer — so no extra file read is added. The confirmation is
    // saved so it survives a rotation, and the dialog does not compose the
    // real `BasicTextField` underneath it (composing the field is exactly the
    // step that crashes, so it waits until the user says yes).
    var largeFileConfirmed by rememberSaveable(relativePath) { mutableStateOf(false) }
    val loadedSize = (state as? EditorState.Loaded)?.buffer?.serializedSize
    val showLargeFileWarning = LargeFileGuard.shouldShow(loadedSize, largeFileConfirmed)
    LaunchedEffect(showLargeFileWarning) {
        if (showLargeFileWarning && loadedSize != null) {
            AppLog.event(
                "ui.editor.large_file_warning",
                attributes = mapOf("size" to loadedSize.toString()),
            )
        }
    }

    // A conflict dialog must be resolved explicitly; Back must not open the
    // discard dialog on top of it.
    val requestBack = {
        AppLog.event("ui.editor.back")
        if (!viewModel.requestExit()) onBack()
    }
    // Системная «Назад» — единственный диспетчер в корне (S-026 FR-3): экран
    // сообщает, что уйдёт только через dirty-диалог (или что выход заблокирован
    // конфликтом сохранения), и показывает диалог сам.
    SideEffect {
        backGuard?.active = dirty || saveState is EditorSaveState.Conflict
        backGuard?.requestBack = {
            if (saveState !is EditorSaveState.Conflict) requestBack()
        }
    }

    if (showLargeFileWarning && loadedSize != null) {
        LargeFileWarningDialog(
            sizeKilobytes = LargeFileGuard.sizeKilobytes(loadedSize),
            onConfirm = {
                largeFileConfirmed = true
                AppLog.event(
                    "ui.editor.large_file_confirmed",
                    attributes = mapOf("size" to loadedSize.toString()),
                )
            },
            onCancel = {
                AppLog.event(
                    "ui.editor.large_file_cancelled",
                    attributes = mapOf("size" to loadedSize.toString()),
                )
                onBack()
            },
        )
    } else {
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
            knownDirty = dirty,
            modifier = modifier,
        )
    }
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
    /**
     * Dirty flag already computed by the route (T-152, S-028 FR-1): the screen
     * must not serialise the buffer a second time. `null` means standalone use
     * (preview/tests) and is resolved from [state] — still cached per buffer.
     */
    knownDirty: Boolean? = null,
    modifier: Modifier = Modifier,
) {
    val fileName = relativePath.substringAfterLast('/')
    val dirty = knownDirty ?: ((state as? EditorState.Loaded)?.buffer?.isDirty == true)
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
    //
    // T-152/S-028 FR-2: the string shown by the field is built once per buffer
    // instance (and window). Keybar modifier state (S-024) lives in this
    // composable but is not a key here, so Esc/Ctrl/Alt/Shift taps recompose the
    // screen without reallocating the document text.
    val window = narrowing.window?.takeIf { it.endExclusive <= buffer.lineCount }
    val text = remember(buffer, window) {
        if (window != null) buffer.windowText(window) else buffer.editableText()
    }

    // TextFieldValue keeps the cursor/selection, which the tap handler needs to
    // map a touch position to a character offset (T-136). External text changes
    // (load, undo/redo, conflict reload) replace the content and clamp the old
    // selection instead of crashing.
    var fieldValue by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var pendingDatePick by remember { mutableStateOf<PendingDatePick?>(null) }
    var activeModifiers by remember { mutableStateOf(emptySet<ModKey>()) }
    val scrollState = rememberScrollState()

    // The bar only exists while the software keyboard is open (FR-E6).
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val shiftActive = ModKey.SHIFT in activeModifiers

    LaunchedEffect(text) {
        if (fieldValue.text != text) {
            val selection = fieldValue.selection.start.coerceIn(0, text.length)
            fieldValue = TextFieldValue(text, TextRange(selection))
        }
    }

    fun logKey(key: ModKey, on: Boolean) {
        AppLog.event(
            "ui.editor.keybar.modifier",
            attributes = mapOf(
                "key" to key.logValue,
                "state" to if (on) "on" else "off",
            ),
        )
    }

    fun insertTab() {
        val start = fieldValue.selection.min
        val end = fieldValue.selection.max
        val newText = fieldValue.text.replaceRange(start, end, "\t")
        fieldValue = TextFieldValue(newText, TextRange(start + 1))
        onTextChanged(newText)
    }

    /** Shift+swipe (FR-E3): move the timestamp component under the cursor. */
    fun shiftTimestamp(delta: Int) {
        val textLayout = layout ?: return
        val current = fieldValue.text
        val offset = fieldValue.selection.start.coerceIn(0, current.length)
        val lineIndex = textLayout.getLineForOffset(offset)
        val lineStart = textLayout.getLineStart(lineIndex)
        val lineEnd = textLayout.getLineEnd(lineIndex, visibleEnd = false)
        val lineText = current.substring(lineStart, lineEnd)
        val newLine = PlanningDate.adjustTimestampAt(lineText, offset - lineStart, delta)
            ?: return
        if (newLine == lineText) return
        val newText = current.replaceRange(lineStart, lineEnd, newLine)
        fieldValue = TextFieldValue(newText, TextRange(offset.coerceIn(0, newText.length)))
        onTextChanged(newText)
    }

    /** ←/→ (FR-E10): collapse the selection, else move the cursor by one char. */
    fun moveCursorHorizontal(delta: Int) {
        val selection = fieldValue.selection
        val newOffset = if (!selection.collapsed) {
            if (delta < 0) selection.min else selection.max
        } else {
            (selection.start + delta).coerceIn(0, fieldValue.text.length)
        }
        fieldValue = fieldValue.copy(selection = TextRange(newOffset))
    }

    /** ↑/↓ (FR-E10): one visual line, keeping the horizontal position. */
    fun moveCursorVertical(delta: Int) {
        val textLayout = layout ?: return
        val offset = fieldValue.selection.start.coerceIn(0, fieldValue.text.length)
        val line = textLayout.getLineForOffset(offset)
        val target = line + delta
        if (target < 0 || target >= textLayout.lineCount) return
        val box = textLayout.getBoundingBox(offset)
        val x = box.center.x
        val y = (textLayout.getLineTop(target) + textLayout.getLineBottom(target)) / 2f
        val newOffset = textLayout.getOffsetForPosition(Offset(x, y))
            .coerceIn(0, fieldValue.text.length)
        fieldValue = fieldValue.copy(selection = TextRange(newOffset))
    }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        NarrowBanner(narrowing = narrowing, onShowWholeFile = onShowWholeFile)
        SaveBanner(saveState, onSaveCopy)
        BasicTextField(
            value = fieldValue,
            onValueChange = { value ->
                fieldValue = value
                if (value.text != text) onTextChanged(value.text)
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                // FR-E11 (T-139): the document scrolls; weight caps the height
                // and padding stays inside the scrollable content.
                .verticalScroll(scrollState)
                .padding(16.dp)
                // Observe gestures in the Initial pass without consuming them:
                // the text field still moves the cursor. A tap on a planning
                // line opens the date picker (S-024 FR-D1); with Shift active a
                // vertical swipe changes the timestamp under the cursor (FR-E3).
                .pointerInput(shiftActive) {
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                            ?: return@awaitEachGesture
                        val drag = up.position - down.position
                        if (shiftActive &&
                            abs(drag.y) > viewConfiguration.touchSlop &&
                            abs(drag.y) > abs(drag.x)
                        ) {
                            shiftTimestamp(if (drag.y < 0) 1 else -1)
                            return@awaitEachGesture
                        }
                        if (drag.getDistance() > viewConfiguration.touchSlop) {
                            return@awaitEachGesture
                        }
                        val textLayout = layout ?: return@awaitEachGesture
                        val current = fieldValue.text
                        val offset = textLayout.getOffsetForPosition(up.position)
                            .coerceIn(0, current.length)
                        val lineIndex = textLayout.getLineForOffset(offset)
                        val lineStart = textLayout.getLineStart(lineIndex)
                        val lineEnd = textLayout.getLineEnd(lineIndex, visibleEnd = false)
                        val lineText = current.substring(lineStart, lineEnd)
                        val target = PlanningDate.nearest(
                            PlanningDate.find(lineText),
                            offset - lineStart,
                        ) ?: return@awaitEachGesture
                        // Only trigger DatePicker when the tap is on the
                        // timestamp itself, not on the keyword (SCHEDULED: /
                        // DEADLINE:). A tap on the keyword area places the
                        // cursor for text editing, while a tap on the
                        // timestamp opens the date picker (S-024 FR-D1).
                        val tsStart = target.timestampStart
                        if (tsStart != null && offset - lineStart < tsStart) {
                            return@awaitEachGesture
                        }
                        pendingDatePick = PendingDatePick(
                            lineStart = lineStart,
                            lineEndExclusive = lineEnd,
                            lineText = lineText,
                            target = target,
                        )
                    }
                }
                .testTag("editor-text"),
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            onTextLayout = { layout = it },
        )
        if (imeVisible) {
            KeyBar(
                active = activeModifiers,
                onArrow = { arrow ->
                    when (arrow) {
                        ArrowKey.LEFT -> moveCursorHorizontal(-1)
                        ArrowKey.RIGHT -> moveCursorHorizontal(1)
                        ArrowKey.UP -> moveCursorVertical(-1)
                        ArrowKey.DOWN -> moveCursorVertical(1)
                    }
                    AppLog.event(
                        "ui.editor.keybar.arrow",
                        attributes = mapOf("key" to arrow.logValue),
                    )
                },
                onKey = { key ->
                    when (key) {
                        ModKey.ESC -> {
                            activeModifiers = emptySet()
                            pendingDatePick = null
                            logKey(ModKey.ESC, false)
                        }

                        ModKey.TAB -> insertTab()

                        else -> {
                            val on = key !in activeModifiers
                            activeModifiers =
                                if (on) activeModifiers + key else activeModifiers - key
                            logKey(key, on)
                        }
                    }
                },
            )
        }
    }

    val pending = pendingDatePick
    if (pending != null) {
        PlanningDateDialog(
            pending = pending,
            onDismiss = { pendingDatePick = null },
            onDateSelected = { newDate ->
                val current = fieldValue.text
                // The buffer may have changed while the dialog was open; only
                // rewrite the line when it is still exactly what was tapped.
                if (pending.lineEndExclusive <= current.length &&
                    current.substring(pending.lineStart, pending.lineEndExclusive) ==
                    pending.lineText
                ) {
                    val newLine = PlanningDate.replaceDate(
                        pending.lineText,
                        pending.target,
                        newDate,
                    )
                    val newText = current.replaceRange(
                        pending.lineStart,
                        pending.lineEndExclusive,
                        newLine,
                    )
                    fieldValue = TextFieldValue(
                        newText,
                        TextRange(pending.lineStart + newLine.length),
                    )
                    onTextChanged(newText)
                }
                AppLog.event(
                    "ui.editor.date_picker",
                    attributes = mapOf(
                        "planning_type" to pending.target.type.logValue,
                        "old_date" to (pending.target.date?.toString() ?: "none"),
                        "new_date" to newDate.toString(),
                    ),
                )
                pendingDatePick = null
            },
        )
    }
}

/**
 * Confirmation before opening a large file in the editor (T-154).
 *
 * The current whole-file editor can crash in the autofill binder on ~400 KiB
 * files, losing unsaved input (T-150/T-151). This is a warning, not a block:
 * "Всё равно редактировать" proceeds, "Отмена" returns to the previous screen
 * (the outline already shows the note body, S-018). The fix is the windowed
 * editor (S-029).
 */
@Composable
private fun LargeFileWarningDialog(
    sizeKilobytes: Long,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.editor_large_file_title)) },
        text = { Text(stringResource(R.string.editor_large_file_text, sizeKilobytes)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.editor_large_file_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.editor_large_file_cancel))
            }
        },
        modifier = Modifier.testTag("editor-large-file-warning"),
    )
}

/**
 * A planning line tapped by the user, captured as absolute offsets into the
 * text currently shown by the editor (T-136).
 */
private data class PendingDatePick(
    val lineStart: Int,
    val lineEndExclusive: Int,
    val lineText: String,
    val target: PlanningDate.Target,
)

/**
 * Material 3 date picker for a `SCHEDULED:`/`DEADLINE:` line (S-024 FR-D).
 *
 * The initial selection is the parsed timestamp date, or today when the
 * timestamp is missing/unparseable (FR-D2/FR-D4). Confirm only reports the
 * date; the caller rewrites the text so the change lands in the undo stack as a
 * normal edit (FR-D5).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanningDateDialog(
    pending: PendingDatePick,
    onDismiss: () -> Unit,
    onDateSelected: (LocalDate) -> Unit,
) {
    val initialDate = pending.target.date ?: LocalDate.now()
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = initialDate
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val millis = dateState.selectedDateMillis
                if (millis != null) {
                    onDateSelected(
                        Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate(),
                    )
                } else {
                    onDismiss()
                }
            }) {
                Text(stringResource(R.string.editor_date_picker_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.editor_date_picker_cancel))
            }
        },
    ) {
        DatePicker(
            state = dateState,
            modifier = Modifier.testTag("editor-date-picker"),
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
