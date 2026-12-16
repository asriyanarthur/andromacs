package com.example.andromacs.feature.editor

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.MultiCursorState
import com.example.andromacs.core.editor.ProjectionAffinity
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.editor.VisibleProjection
import com.example.andromacs.core.editor.ProjectedValue
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EmacsExportPath
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.keys.InputSource
import com.example.andromacs.core.keys.KeyAction
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Layouts
import com.example.andromacs.core.keys.ModifierMachine
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.keys.Resolution
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OrgTodoKeywords
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.core.parser.TextFind
import com.example.andromacs.core.parser.FindResult
import com.example.andromacs.core.parser.RegexFind
import com.example.andromacs.feature.agenda.Recenter
import com.example.andromacs.feature.agenda.RecenterPosition
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.export.EmacsExportDialogs
import com.example.andromacs.feature.export.EmacsExportPhase
import com.example.andromacs.feature.export.EmacsExportRepository
import com.example.andromacs.feature.export.EmacsExportViewModel
import com.example.andromacs.feature.mx.MxCommand
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.mx.MxFab
import com.example.andromacs.feature.mx.MxPaletteSheet
import com.example.andromacs.feature.links.IdLinkRepository
import com.example.andromacs.feature.occur.OccurController
import com.example.andromacs.feature.occur.OccurLauncher
import com.example.andromacs.feature.occur.OccurRegexDialog
import com.example.andromacs.feature.occur.OccurSource
import com.example.andromacs.feature.editor.NarrowingSession
import com.example.andromacs.feature.projectreplace.ProjectReplaceConfirmPanel
import com.example.andromacs.feature.projectreplace.ProjectReplacePhase
import com.example.andromacs.feature.projectreplace.ProjectReplaceSession
import com.example.andromacs.feature.projectreplace.ProjectReplaceState
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.edit.Region
import com.example.andromacs.ui.keys.AndroidKeys
import com.example.andromacs.ui.keys.KeyHostController
import com.example.andromacs.ui.keys.KeyHostRegistry
import com.example.andromacs.ui.keys.journalSource
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.theme.AppMono
import com.example.andromacs.ui.theme.AndromacsTheme
import com.example.andromacs.ui.theme.LocalOrgFaces
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt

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
    /** Line to center the initial edit window on (S-029 §4, S-012 FR-9). */
    initialStartLine: Int? = null,
    /** S-066: narrow once when the exact target line is an Org headline. */
    initialFocus: Boolean = false,
    /** Changes after a known cross-screen write; only a clean buffer reloads. */
    refreshKey: Int = 0,
    /**
     * One-shot replace entry (S-044 FR-R4, T-265): `null` — ordinary open,
     * `false`/`true` — immediately show the buffer replace input dialog in
     * literal/regexp mode. The flag is consumed once (cancel/recomposition
     * never reopens it); [Screen.Editor] carries it only for the live
     * navigation entry (not encoded, FR-R4.4).
     */
    initialReplaceRegex: Boolean? = null,
    /**
     * Контекстное действие системной «Назад» для диспетчера навигации
     * (S-026 FR-3): dirty-буфер показывает диалог «Отменить изменения».
     */
    backGuard: ScreenBackGuard? = null,
    /**
     * TODO keyword FALLBACK of the app (S-030 FR-C2, T-170; S-021 FR-7
     * ред. M50, T-232): the faces use the effective set of the buffer — its
     * own `#+TODO:` directive wins over this fallback.
     */
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    /**
     * Session buffer registry (S-041 FR-B5/B6, T-238): the VM publishes dirty
     * to it and is registered for the kill-save pipeline / release. `null`
     * (direct calls/tests) keeps the pre-M54 behaviour.
     */
    bufferRegistry: BufferRegistry? = null,
    /**
     * Session kill-ring (S-059 NFR-2, T-322): the shared app-level instance
     * (AppContainer) — one ring per session like Emacs; agenda/version `M-w`
     * push into it too. The default keeps direct calls/tests self-contained
     * (a fresh ring per route, pre-T-322 behaviour).
     */
    killRing: KillRing = KillRing(),
    /**
     * Opens the left drawer (S-041 FR-B7, T-238, amend S-020 FR-A1): the
     * drawer is available in the editor too — switching buffers keeps the
     * unsaved edits in the live buffer. `null` — no hamburger (tests/preview).
     */
    onOpenDrawer: (() -> Unit)? = null,
    /**
     * Inplace-панель «Найти» (S-043 FR-5, T-254): открытость hoisted в AppRoot
     * (паттерн quickPanelOpen); «Назад» закрывает её первой (CloseFindPanel).
     * Дефолты — прямые вызовы/тесты (панель не открывается без колбэка).
     */
    findPanelOpen: Boolean = false,
    onOpenFindPanel: () -> Unit = {},
    onCloseFindPanel: () -> Unit = {},
    /**
     * Public occur entry (S-041 FR-O1, T-239): while the controller is
     * present the route renders the regex dialog and can run the scan over
     * the VM buffer (unsaved edits included). The M-x command `occur`
     * (T-240) opens it through [onOccur]; instrumented/visual checks use the
     * controller as a test hook. `null` (direct calls/tests) — no occur.
     */
    occurController: OccurController? = null,
    /**
     * Push of `Screen.Occur` after a successful scan (FR-O2): AppRoot wires
     * the typed navigation; the default keeps direct calls/tests inert.
     */
    onOpenOccur: () -> Unit = {},
    /**
     * `switch-to-buffer` (S-041 FR-M2, T-240): opens the buffer-list sheet
     * (hoisted in AppRoot). `null` (direct calls/tests) — the command is a
     * no-op; it stays visible (FR-M3: buffer commands are always shown).
     */
    onSwitchToBuffer: (() -> Unit)? = null,
    /**
     * `kill-buffer` (S-041 FR-M2, T-240): kills the CURRENT buffer through
     * the AppRoot kill pipeline (the dirty dialog of T-238). `null` — no-op.
     */
    onKillBuffer: (() -> Unit)? = null,
    /** S-050 FR-3: agenda navigation from the editor (clean buffer only). */
    onOpenAgenda: (() -> Unit)? = null,
    /** S-050 FR-3: capture from the editor (clean buffer only). */
    onOpenCapture: (() -> Unit)? = null,
    /** S-050 FR-3: refile of the headline under the cursor. */
    onRefile: ((Int) -> Unit)? = null,
    /** S-050 FR-3: file version history; `null` hides the command. */
    onOpenVersions: (() -> Unit)? = null,
    /**
     * S-050 FR-5: the Emacs export flow (the outline pattern). `null` hides
     * `org-export`; [engine] resolves the current engine per call.
     */
    exportRepository: EmacsExportRepository? = null,
    engine: (() -> EmacsEngine)? = null,
    /**
     * Project-replace session (S-044 FR-R2/FR-R3, T-257): the shared
     * activity-scoped holder. The route reports the live VM to it
     * ([ProjectReplaceSession.onEditorReady]) and renders the traversal
     * confirmation panel while the session targets this file. `null` (direct
     * calls/tests) — the M-x project commands are hidden (FR-T5 pattern).
     */
    projectReplaceSession: ProjectReplaceSession? = null,
    /**
     * Clocktable entry (S-045 FR-C2.1, T-258): the shared dispatcher (AppRoot
     * opens the hoisted scope/block dialog). `null` (direct calls/tests) —
     * the command is hidden (FR-T5 pattern).
     */
    onClocktable: (() -> Unit)? = null,
    /**
     * Курсор-блок редактора (S-047 FR-5, T-269): настройка «как в Emacs»;
     * `false` — тонкая палочка Compose 1:1. Дефолт `true` (FR-5b).
     */
    blockCursorEnabled: Boolean = true,
    /**
     * Режим обрезки длинных строк (S-048 FR-3, T-279): `true` — без переноса
     * + горизонтальный скролл, `false` — перенос 1:1 (дефолт). Значение
     * приходит из настроек (DataStore, паттерн `blockCursorEnabled`).
     */
    truncateLinesEnabled: Boolean = false,
    /**
     * M-x `toggle-truncate-lines` (S-048 FR-1b, T-279): флип настройки и
     * запись в DataStore. Дефолт — no-op (прямые вызовы/тесты без AppRoot).
     */
    onToggleTruncateLines: () -> Unit = {},
    /**
     * Cross-session folding store (T-388, S-066 FR-8): the app-wide
     * `andromacs-folding.el` store, passed by AppRoot. `null` (direct
     * calls/tests) — folding stays in memory: a test never reads or writes
     * the device file through a fixture path another test shares.
     */
    foldingStore: EditorFoldingStore? = null,
    /**
     * `[[id:UUID]]` links of `org-open-at-point` resolve through the Room
     * index (S-009 §18 FR-ID3, T-234). `null` (direct calls/tests) — an `id:`
     * link answers «not found», nothing is looked up.
     */
    idLinkRepository: IdLinkRepository? = null,
    /**
     * `org-open-at-point` on a link to ANOTHER mirror file (S-066 FR-6,
     * T-388): typed navigation of AppRoot. `null` (direct calls/tests) —
     * in-place targets still work, another file reports «not found».
     */
    onOpenFileLink: ((path: String, startLine: Int?) -> Unit)? = null,
) {
    val viewModel: EditorViewModel = viewModel(
        key = "editor:$relativePath",
        factory = EditorViewModel.factory(
            relativePath = relativePath,
            repository = repository,
            saveRepository = saveRepository,
            narrowingSession = narrowingSession,
            initialStartLine = initialStartLine,
            initialFocus = initialFocus,
            bufferRegistry = bufferRegistry,
            killRing = killRing,
            foldingStore = foldingStore,
            idLinkRepository = idLinkRepository,
            engine = engine,
        ),
    )
    // T-388 (S-066 FR-6): the view model resolves from the live buffer; the
    // route owns the jump inside it and the navigation out of it.
    val orgLink = remember(viewModel) {
        OrgLinkBinding(
            resolve = viewModel::resolveOpenAtPoint,
            jumpToLine = viewModel::jumpToLine,
            openFile = onOpenFileLink,
        )
    }
    // T-388 (S-066 FR-5/FR-13): properties and the explicit subtree commands
    // edit the live buffer of this view model.
    val orgStructural = remember(viewModel) {
        OrgStructuralBinding(
            cut = viewModel::orgCutSubtree,
            copy = viewModel::orgCopySubtree,
            move = viewModel::orgMoveSubtree,
            setProperty = viewModel::mxSetProperty,
            killRingHead = viewModel::killRingHead,
        )
    }
    // S-050 FR-5: the Emacs export flow is the same ViewModel/dialogs as the
    // outline (S-016 US-23), keyed by path so reopening starts a fresh flow.
    val exportViewModel: EmacsExportViewModel? =
        if (exportRepository != null && engine != null) {
            viewModel(
                key = "editor-export:$relativePath",
                factory = EmacsExportViewModel.factory(exportRepository, engine, relativePath),
            )
        } else {
            null
        }
    // S-041 FR-B5 (T-238): re-entry keeps a live buffer (edits/undo/dirty);
    // only a clean buffer whose mirror revision moved is reloaded.
    // S-041 FR-O4 (T-239): an occur jump line re-centers the window/cursor
    // on every entry with a position (the screen describes opening at it).
    LaunchedEffect(relativePath, initialStartLine, refreshKey) {
        // The per-path VM, not a route-local remember, owns the previous key:
        // EditorRoute leaves composition while Properties/Refile/Versions are open.
        viewModel.loadOnEnter(initialStartLine, refreshKey, initialFocus)
    }
    // The registry keeps the VM reference until kill/eviction releases it.
    LaunchedEffect(viewModel) { bufferRegistry?.attachEditor(relativePath, viewModel) }
    // T-387: the text field's view of the buffer — the host its adapter edits
    // and reports through.
    val projectionHost = remember(viewModel) { EditorProjectionHost(viewModel) }
    val state by viewModel.state.collectAsState()
    val confirmDiscard by viewModel.confirmDiscard.collectAsState()
    val saveState by viewModel.saveState.collectAsState()
    val historyState by viewModel.historyState.collectAsState()
    val narrowing by viewModel.narrowingState.collectAsState()
    val windowState by viewModel.windowState.collectAsState()
    val selectionRequest by viewModel.selectionRequest.collectAsState()
    // T-388: folding changes only the visible projection (never the buffer) —
    // the sync effect below re-reads the ranges when this version moves.
    val foldingVersion by viewModel.foldingVersion.collectAsState()
    // T-388 (S-066 FR-3): line ends of collapsed headlines — where the field
    // draws the «…» decoration. Recomputed on every buffer/folding change:
    // edits shift the offsets, folds add/remove entries.
    val foldEllipsisOffsets = remember(foldingVersion, state) {
        viewModel.foldedHeadlineLineEnds()
    }
    // T-388 (S-066 FR-4): the one-shot result of the sparse query.
    val sparseNotice by viewModel.sparseNotice.collectAsState()
    // T-388 (S-016 FR-8/FR-9): Emacs MATCH drives the same sparse projection.
    val orgQueryState by viewModel.orgQueryState.collectAsState()
    // S-044 FR-R1 (T-256): сессия query-replace живёт в VM (переживает
    // поворот); экран рисует диалог ввода/панель подтверждения и подсветку.
    val replaceSession by viewModel.replaceState.collectAsState()
    val replaceDone by viewModel.replaceDone.collectAsState()
    // S-044 FR-R2 (T-257): the project-replace traversal waits for this VM.
    // Keyed by the traversal target AND the buffer state: navigating to a
    // file whose editor VM already exists (same route key) does not re-run
    // the attach effect, a replace-top with an EQUAL Screen.Editor value
    // recomposes nothing, and a clean-buffer reload (S-041 FR-B5) wipes the
    // buffer replace session — the session must re-learn readiness in all
    // three cases (T-257 round 1).
    val projectReplaceState = projectReplaceSession?.state?.collectAsState()?.value
    LaunchedEffect(
        viewModel,
        projectReplaceState?.currentPath,
        projectReplaceState?.fileIndex,
        state,
    ) {
        if (projectReplaceState?.phase == ProjectReplacePhase.TRAVERSING) {
            projectReplaceSession?.onEditorReady(relativePath, viewModel)
        }
    }
    // S-044 FR-R2 (T-257): the project traversal panel replaces the buffer
    // replace panel while the session targets THIS file; the buffer session
    // underneath still provides the match highlight/positioning.
    val projectReplaceHere = projectReplaceState?.takeIf {
        it.phase == ProjectReplacePhase.TRAVERSING && it.currentPath == relativePath
    }
    // T-152/S-028 FR-1: dirty is computed once per buffer change (the buffer
    // caches it) and handed to the screen instead of being read a second time
    // in composition.
    val dirty = (state as? EditorState.Loaded)?.buffer?.isDirty == true

    // S-064 (T-364): связка mc-команд VM с экраном одним параметром.
    val mcBinding = remember(viewModel) {
        McBinding(
            state = viewModel.mcState,
            editLines = viewModel::mcEditLines,
            markNext = viewModel::mcMarkNext,
            markPrevious = viewModel::mcMarkPrevious,
            markAll = viewModel::mcMarkAll,
            markNextLines = viewModel::mcMarkNextLines,
            markPreviousLines = viewModel::mcMarkPreviousLines,
            keyboardQuit = viewModel::mcKeyboardQuit,
            toggleMode = viewModel::mcToggleMode,
            move = viewModel::mcMove,
            setMark = viewModel::mcSetMark,
            killRingSave = viewModel::mcKillRingSave,
            yank = viewModel::mcYank,
            yankPop = viewModel::mcYankPop,
            insert = viewModel::mcInsert,
            newline = viewModel::mcNewline,
            deleteBackward = viewModel::mcDeleteBackward,
            deleteForward = viewModel::mcDeleteForward,
            imeEdit = viewModel::mcImeEdit,
            exit = viewModel::mcExit,
        )
    }

    // T-154/T-164: guard against losing unsaved input on a pathological line.
    // Since the windowed editor (S-029, ADR-0020 §9) the field holds only a
    // line window, so file size is no longer the hazard; a **single** line
    // > 96 KiB is handed to the field (and autofill/semantics) whole and can
    // still crash the binder. `maxLineBytes` is computed once per loaded buffer
    // (cached in `EditorBuffer`, like `serializedSize`), so no extra file read
    // or per-recomposition pass is added. The confirmation is saved so it
    // survives a rotation, and the dialog does not compose the real
    // `BasicTextField` underneath it.
    var largeFileConfirmed by rememberSaveable(relativePath) { mutableStateOf(false) }
    // T-160: one journal record per dialog showing. The load state passes
    // through `Loading` again on a reload/rotation, which restarted the old
    // `LaunchedEffect(showLargeFileWarning)` and logged the event twice ~1.3 s
    // apart. The flag is per file and saved with the screen, so a genuinely
    // new opening of the file logs again.
    var largeFileWarningLogged by rememberSaveable(relativePath) { mutableStateOf(false) }
    val loadedMaxLineBytes = (state as? EditorState.Loaded)?.buffer?.maxLineBytes
    val showLargeFileWarning = LargeFileGuard.shouldShow(loadedMaxLineBytes, largeFileConfirmed)
    LaunchedEffect(showLargeFileWarning, loadedMaxLineBytes) {
        if (loadedMaxLineBytes != null &&
            LargeFileGuard.shouldLogWarning(showLargeFileWarning, largeFileWarningLogged)
        ) {
            largeFileWarningLogged = true
            AppLog.event(
                "ui.editor.large_file_warning",
                attributes = mapOf("maxLineBytes" to loadedMaxLineBytes.toString()),
            )
        }
    }

    // S-041 FR-B7 (T-238, amend S-026 §8): leaving the editor NEVER discards —
    // the buffer stays alive (Emacs bury-buffer), the edits are reachable via
    // the drawer; the save/discard dialog only appears on an explicit kill.
    // T-317: кнопки «Назад» у экрана нет — выход только системной кнопкой
    // (диспетчер AppRoot), журнал `ui.editor.back` пишет AppRoot.
    // Системная «Назад» — единственный диспетчер в корне (S-026 FR-3): экран
    // удерживает «Назад» только при неразрешённом конфликте сохранения (T-030
    // требует явного выбора); dirty при живом буфере больше не перехватывает.
    SideEffect {
        backGuard?.active = saveState is EditorSaveState.Conflict
        backGuard?.requestBack = {
            // Конфликтный диалог остаётся: «Назад» не снимает экран под ним.
        }
    }

    if (showLargeFileWarning && loadedMaxLineBytes != null) {
        LargeFileWarningDialog(
            lineKilobytes = LargeFileGuard.sizeKilobytes(loadedMaxLineBytes),
            onConfirm = {
                largeFileConfirmed = true
                AppLog.event(
                    "ui.editor.large_file_confirmed",
                    attributes = mapOf("maxLineBytes" to loadedMaxLineBytes.toString()),
                )
            },
            onCancel = {
                AppLog.event(
                    "ui.editor.large_file_cancelled",
                    attributes = mapOf("maxLineBytes" to loadedMaxLineBytes.toString()),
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
            onStay = viewModel::cancelExit,
            onDiscard = {
                viewModel.cancelExit()
                onBack()
            },
            // T-387 (ADR-0027): the field edits the buffer through the
            // projection host — one compiled edit, one undo step — and
            // reports its selection to the same host.
            projection = projectionHost,
            initialReplaceRegex = initialReplaceRegex,
            windowState = windowState,
            selectionRequest = selectionRequest,
            onWindowScrolledToLine = viewModel::onWindowScrolledToLine,
            onWindowScrollExhausted = viewModel::onWindowScrollExhausted,
            // S-047 FR-4 (T-268): Emacs-перемещения point — в VM.
            onEmacsMotion = viewModel::movePoint,
            // S-047 T-273: visual-line C-n/C-p — публикация point из экрана.
            onEmacsPointTo = viewModel::movePointTo,
            // S-059 (T-314): mark/region + kill-ring.
            markState = viewModel.markState,
            onSetMark = viewModel::setMark,
            onKillRingSave = viewModel::killRingSave,
            onYank = viewModel::yank,
            onYankPop = viewModel::yankPop,
            onClearMark = viewModel::clearMark,
            onSave = viewModel::save,
            onResolveConflict = viewModel::resolveConflict,
            onSaveCopy = viewModel::saveCopy,
            onRetry = viewModel::retry,
            narrowing = narrowing,
            onShowWholeFile = viewModel::showWholeFile,
            // M-x редактора (S-038 §5.6, T-235): команды буфера — в VM,
            // UI (FAB/палитра/DatePicker) — в EditorScreen.
            onMxHeadingLine = viewModel::mxHeadingLine,
            onMxCycleTodo = { offset -> viewModel.mxCycleTodo(offset, todoKeywords) },
            onMxPlanningDate = viewModel::mxPlanningDateAt,
            onMxSetPlanning = viewModel::mxSetPlanningAt,
            // T-236 (S-009 §18 FR-ID7): org-id-get-create по заголовку под курсором.
            onMxCreateId = viewModel::mxCreateId,
            // S-043 FR-12 (T-255): org-time-stamp — вставка в курсор через VM.
            onMxInsertText = viewModel::mxInsertText,
            // S-050 FR-2: локальные команды редактора.
            onMxNarrowToSubtree = viewModel::mxNarrowToSubtree,
            onMxClockIn = viewModel::mxClockIn,
            onMxClockOut = viewModel::mxClockOut,
            // S-050 FR-3: cross-screen commands (clean-only в EditorContent).
            // T-388 (S-066 FR-5): properties are a buffer edit — the route
            // owns no properties screen any more.
            onOpenAgenda = onOpenAgenda,
            onOpenCapture = onOpenCapture,
            onRefile = onRefile,
            onOpenVersions = onOpenVersions,
            onExport = exportViewModel?.let { vm -> { vm.start() } },
            knownDirty = dirty,
            todoKeywords = todoKeywords,
            // T-388 (S-066 FR-3): folding commands and Tab routing.
            foldingVersion = foldingVersion,
            foldEllipsisOffsets = foldEllipsisOffsets,
            onOrgCycle = viewModel::orgCycle,
            onOrgGlobalCycle = viewModel::orgGlobalCycle,
            onOrgShowSubAll = viewModel::orgShowSubAll,
            onOrgHideSubAll = viewModel::orgHideSubAll,
            onOrgMatchSparseTree = viewModel::orgMatchSparseTree,
            sparseNotice = sparseNotice,
            orgQueryState = orgQueryState,
            onOrgQuery = viewModel::orgQuery,
            onClearOrgQuery = viewModel::clearOrgQuery,
            onIsHeadlineLine = viewModel::isHeadlineLine,
            // T-388 (S-066 FR-6): org-open-at-point.
            orgLink = orgLink,
            // T-388 (S-066 FR-5/FR-13): properties and subtree commands.
            orgStructural = orgStructural,
            onTableTab = viewModel::onTableTab,
            onOpenDrawer = onOpenDrawer,
            findPanelOpen = findPanelOpen,
            onOpenFindPanel = onOpenFindPanel,
            onCloseFindPanel = onCloseFindPanel,
            // S-043 FR-5 (T-254): матч вне окна S-029 — сдвинуть окно к строке
            // матча существующим API VM (jumpToLine центрирует окно/курсор).
            onFindJumpToLine = viewModel::jumpToLine,
            // S-044 FR-R1 (T-256): query-replace — сессия/подтверждение в VM.
            replaceSession = replaceSession,
            replaceDone = replaceDone,
            onReplaceStart = viewModel::startQueryReplace,
            onReplaceConfirm = viewModel::confirmReplace,
            onReplaceSkip = viewModel::skipReplace,
            onReplaceAll = viewModel::replaceAll,
            onReplaceStop = viewModel::stopReplace,
            onReplaceRefresh = viewModel::refreshReplace,
            onDismissReplaceDone = viewModel::dismissReplaceDone,
            // S-044 FR-R2/FR-R3 (T-257): проект-замена — общий диспетчер.
            projectReplace = projectReplaceHere,
            projectTraversalActive = projectReplaceState?.phase == ProjectReplacePhase.TRAVERSING,
            onProjectReplace = projectReplaceSession?.let { session ->
                { regex: Boolean -> session.openInput(regex) }
            },
            onProjectConfirm = { projectReplaceSession?.confirm() },
            onProjectSkip = { projectReplaceSession?.skip() },
            onProjectAllFile = { projectReplaceSession?.allInFile() },
            onProjectStop = { projectReplaceSession?.stop() },
            // S-041 FR-O1 (T-239): the M-x `occur` entry (wired by T-240).
            onOccur = occurController?.let { controller -> { controller.open() } },
            // S-041 FR-M2 (T-240): the buffer commands reach the AppRoot
            // sheet and the kill pipeline through the route callbacks.
            onSwitchToBuffer = onSwitchToBuffer,
            onKillBuffer = onKillBuffer,
            // S-045 FR-C2.1 (T-258): общий диспетчер org-clocktable.
            onClocktable = onClocktable,
            // S-064 (T-364): multiple-cursors — состояние и команды VM.
            mc = mcBinding,
            blockCursorEnabled = blockCursorEnabled,
            // S-048 FR-3a (T-279): режим обрезки строк из настроек.
            truncateLinesEnabled = truncateLinesEnabled,
            onToggleTruncateLines = onToggleTruncateLines,
            modifier = modifier,
        )
    }

    // S-050 FR-5: the same export flow as the outline (S-016 US-23).
    if (exportViewModel != null) {
        val exportState by exportViewModel.state.collectAsState()
        val htmlSafLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("text/html"),
        ) { uri -> exportViewModel.onSafResult(uri) }
        val txtSafLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("text/plain"),
        ) { uri -> exportViewModel.onSafResult(uri) }
        var handledSafRequest by rememberSaveable(relativePath) { mutableStateOf(0) }
        LaunchedEffect(exportState.safRequest, exportState.phase) {
            if (exportState.phase == EmacsExportPhase.AwaitingSaf &&
                exportState.safRequest > handledSafRequest
            ) {
                handledSafRequest = exportState.safRequest
                val name = exportState.displayName ?: "export"
                if (exportState.format == EmacsExportPath.FORMAT_TXT) {
                    txtSafLauncher.launch(name)
                } else {
                    htmlSafLauncher.launch(name)
                }
            }
        }
        EmacsExportDialogs(
            state = exportState,
            onChooseFormat = exportViewModel::choose,
            onSaveText = exportViewModel::saveText,
            onCancel = exportViewModel::cancel,
            onDismiss = exportViewModel::dismiss,
        )
    }

    // S-041 FR-O1/O2 (T-239): the regex dialog and the scan over the VM
    // buffer — unsaved edits are part of the corpus (Emacs occur searches
    // the buffer, not the file). The launcher cancels a previous run; the
    // screen scope cancels an unfinished scan when the editor is left.
    val occurLauncher = remember(bufferRegistry) {
        bufferRegistry?.let { registry -> OccurLauncher(registry) }
    }
    if (occurController != null && occurLauncher != null && occurController.dialogOpen) {
        var occurError by remember { mutableStateOf<String?>(null) }
        val occurScope = rememberCoroutineScope()
        OccurRegexDialog(
            initialQuery = bufferRegistry?.lastOccurQuery ?: "",
            error = occurError,
            canRun = state is EditorState.Loaded,
            onRun = { query ->
                val loaded = viewModel.state.value as? EditorState.Loaded
                if (loaded != null) {
                    // S-065 FR-5 (T-368): счётчик правок читается вместе с
                    // строками буфера — одна пара «тексты + токен» на скане.
                    val editCount = viewModel.editCount
                    // T-376 (AC-3, ред. владельца): occur уважает narrowing и
                    // в редакторе, как уже делал outline (S-041 FR-O2). Полный
                    // список строк сохраняет абсолютные номера OccurMatch.
                    val narrowingState = viewModel.narrowingState.value
                    val narrowing = narrowingState.window?.takeIf {
                        it.startLine >= 0 && it.endExclusive >= it.startLine &&
                            it.endExclusive <= loaded.buffer.lineCount
                    }
                    occurLauncher.run(
                        scope = occurScope,
                        source = OccurSource(
                            path = relativePath,
                            view = BufferView.EDITOR,
                            lines = loaded.buffer.lines,
                            startIndex = narrowing?.startLine ?: 0,
                            endIndex = narrowing?.endExclusive ?: loaded.buffer.lineCount,
                            dirty = loaded.buffer.isDirty,
                            editCount = editCount,
                            accessibleEndOffset = if (narrowing == null) {
                                null
                            } else {
                                narrowingState.endOffset
                            },
                        ),
                        query = query,
                        revisionOf = { path -> repository.revision(path) },
                        onInvalidRegex = { message -> occurError = message },
                        onSuccess = {
                            occurController.close()
                            onOpenOccur()
                        },
                    )
                }
            },
            onDismiss = { occurController.close() },
        )
    }
}

/**
 * T-387: the owner of the buffer as the field's adapter sees it. With a view
 * model the owner publishes the visible ranges itself; without one (direct
 * calls, previews) they are the slices the legacy field was given through
 * the props, read on every request. A selection the user chose is reported
 * through [onUserSelection] before it reaches the owner.
 */
private class FieldHost(
    private val owner: StateProjectionHost,
    private val owned: Boolean,
    private val onUserSelection: (Int, Int) -> Unit,
) : StateProjectionHost by owner {

    /** What the field is to show when no owner publishes it. */
    var standaloneRanges: () -> List<SourceRange> = { listOf(SourceRange(0, 0)) }

    override val visibleRanges: List<SourceRange>
        get() = if (owned) owner.visibleRanges else standaloneRanges()

    override fun onSelectionChanged(start: Int, end: Int) {
        onUserSelection(start, end)
        owner.onSelectionChanged(start, end)
    }
}

/** Commands deferred until observation, including candidates not classified yet. */
internal class DeferredCommand {
    sealed interface Entry {
        data class Action(val action: () -> Unit) : Entry
        data class Candidate(val base: ProjectedValue, val candidate: ProjectedValue) : Entry
    }

    private val queue = ArrayDeque<Entry>()
    var processing = false
        private set
    val pending: Boolean get() = queue.isNotEmpty()

    fun addAction(action: () -> Unit) {
        queue.addLast(Entry.Action(action))
    }

    fun addCandidate(base: ProjectedValue, candidate: ProjectedValue) {
        queue.addLast(Entry.Candidate(base, candidate))
    }

    fun take(): Entry? = if (queue.isEmpty()) null else queue.removeFirst()

    inline fun <T> process(block: () -> T): T {
        processing = true
        return try {
            block()
        } finally {
            processing = false
        }
    }
}

/**
 * T-387: the buffer as the text field's adapter sees it when no view model
 * owns it — direct calls of [EditorScreen] and previews. The field edits a
 * buffer of its own that nobody else sees: the `state` the caller passed is
 * not written back.
 */
private class StandaloneProjectionHost(initial: EditorBuffer) : StateProjectionHost {
    private var buffer = initial

    override val source: CharSequence get() = buffer.editableTextView()
    override var editCount: Long = 0
    override val visibleRanges: List<SourceRange> get() = listOf(SourceRange(0, source.length))
    override var selection: ProjectionSelection = ProjectionSelection.point(0)

    override fun applySourceEdit(edit: EditorBuffer.RangeEdit) {
        buffer = buffer.replaceRanges(listOf(edit))
        editCount++
    }

    override val fanOutActive: Boolean = false
    override fun applyFanOut(edit: EditorBuffer.RangeEdit, selectionBefore: ProjectionSelection) = Unit
    override fun rangesToReveal(visible: List<SourceRange>, selection: ProjectionSelection): List<SourceRange> =
        visibleRanges

    override fun onSelectionChanged(start: Int, end: Int) {
        selection = ProjectionSelection(start, end)
    }
}

@Composable
fun EditorScreen(
    relativePath: String,
    state: EditorState,
    /**
     * Оставлен для совместимости прямых вызовов (тесты/preview): у экрана
     * больше нет кнопки «Назад» (T-317) — выход только системной кнопкой/жестом
     * через диспетчер в AppRoot.
     */
    confirmDiscard: Boolean = false,
    saveState: EditorSaveState = EditorSaveState.Idle,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onStay: () -> Unit = {},
    onDiscard: () -> Unit = {},
    /**
     * T-387 (ADR-0027): the buffer as the text field's adapter sees it. The
     * field holds only what the host says is visible and edits the buffer
     * only through it — one compiled edit per keystroke, one undo step —, and
     * reports its selection to the same host. `null` (direct calls, previews):
     * the field edits a buffer of its own, which nobody else sees.
     */
    projection: StateProjectionHost? = null,
    /**
     * One-shot replace dialog entry (S-044 FR-R4, T-265): `null` — no
     * auto-dialog; `false`/`true` — open the buffer replace input dialog
     * once in literal/regexp mode (a cancel or recomposition does not
     * reopen it).
     */
    initialReplaceRegex: Boolean? = null,
    /** Windowed editor state (S-029, T-159); `window == null` = whole file. */
    windowState: EditorWindowState = EditorWindowState(),
    /** Selection to adopt after load/undo/redo (windowed mode only). */
    selectionRequest: EditorSelectionRequest? = null,
    onWindowScrolledToLine: (Int) -> Unit = {},
    onWindowScrollExhausted: (Int) -> Boolean = { false },
    /**
     * Emacs point motion (S-047 FR-4, T-268): `VM.movePoint` — команда,
     * абсолютный point, высота viewport в строках, источник
     * (`hardware`). Дефолт — no-op (прямые вызовы/тесты без VM).
     */
    onEmacsMotion: (EmacsMotion.Command, Int, Int, String) -> Int? =
        { _, _, _, _ -> null },
    /**
     * Публикация внешне вычисленного point (S-047 T-273): visual-line C-n/C-p
     * считает экран по своему layout; VM двигает окно/selection/журнал.
     */
    onEmacsPointTo: (Int, Int, String, String) -> Int? = { _, _, _, _ -> null },
    /**
     * Mark/region + kill-ring (S-059 FR-1…FR-6, T-314): состояние из VM и
     * пять команд. Дефолты — no-op (прямые вызовы/тесты без VM).
     */
    markState: StateFlow<MarkState>? = null,
    onSetMark: (Int) -> Boolean = { false },
    onKillRingSave: (Int, Int) -> String? = { _, _ -> null },
    /**
     * `C-y` (S-059 FR-5, ред. T-324): точка + ТЕКСТ системного буфера
     * (Emacs interprogram-paste — непустой текст, не равный голове ring,
     * VM кладёт в голову перед вставкой).
     */
    onYank: (Int, String?) -> Region? = { _, _ -> null },
    onYankPop: () -> Region? = { null },
    onClearMark: () -> Unit = {},
    /** Курсор-блок редактора (S-047 FR-5, T-269); `false` — палочка 1:1. */
    blockCursorEnabled: Boolean = true,
    /** Обрезка длинных строк (S-048 FR-3, T-279); `false` — перенос 1:1. */
    truncateLinesEnabled: Boolean = false,
    /** M-x `toggle-truncate-lines` (S-048 FR-1b, T-279). */
    onToggleTruncateLines: () -> Unit = {},
    /**
     * T-388 (S-066 FR-3): version of the folding projection — moves only
     * when the visible ranges changed; the sync effect re-reads them.
     */
    foldingVersion: Long = 0L,
    /** Line ends (absolute) of collapsed headlines — the «…» decoration. */
    foldEllipsisOffsets: List<Int> = emptyList(),
    /** Tab/M-x `org-cycle` at the absolute point. */
    onOrgCycle: (Int) -> Unit = {},
    /** Shift+Tab/M-x global cycle (hide everything ↔ show everything). */
    onOrgGlobalCycle: () -> Unit = {},
    /** M-x `org-show-suball`. */
    onOrgShowSubAll: () -> Unit = {},
    /** M-x `outline-hide-suball`. */
    onOrgHideSubAll: () -> Unit = {},
    /** T-388 (S-066 FR-4): M-x `org-match-sparse-tree` query. */
    onOrgMatchSparseTree: (String) -> Unit = {},
    /** One-shot result of the last sparse query (VM, token-observable). */
    sparseNotice: EditorSparseNotice? = null,
    /** Engine-backed MATCH state and callbacks (T-388). */
    orgQueryState: EditorOrgQueryState = EditorOrgQueryState.Idle,
    onOrgQuery: (String) -> Unit = {},
    onClearOrgQuery: () -> Unit = {},
    /** `true` when the point sits on an Org headline (Tab routing). */
    onIsHeadlineLine: (Int) -> Boolean = { false },
    /** Table Tab action (S-033 FR-B1); consumed before the Org routing. */
    onTableTab: (Int) -> Boolean = { false },
    /** T-388 (S-066 FR-6): `org-open-at-point`; `null` — the command explains it cannot open. */
    orgLink: OrgLinkBinding? = null,
    /** T-388 (S-066 FR-5/FR-13): properties and the subtree commands; `null` hides them. */
    orgStructural: OrgStructuralBinding? = null,
    onSave: () -> Unit = {},
    onResolveConflict: (ConflictResolution) -> Unit = {},
    onSaveCopy: () -> Unit = {},
    onRetry: () -> Unit = {},
    narrowing: EditorNarrowingState = EditorNarrowingState(),
    onShowWholeFile: () -> Unit = {},
    /**
     * M-x редактора (S-038 FR-E3, T-235): заголовок под курсором (абсолютное
     * LF-смещение → строка полного буфера), `null` — заголовка нет.
     */
    onMxHeadingLine: (Int) -> Int? = { null },
    /** M-x `org-todo`: цикл ключевика заголовка под курсором; `false` — нет заголовка. */
    onMxCycleTodo: (Int) -> Boolean = { false },
    /** M-x planning: существующая дата типа на заголовке (начальная дата диалога). */
    onMxPlanningDate: (Int, PlanningDate.Type) -> LocalDate? = { _, _ -> null },
    /** M-x planning: установить (`date != null`) или убрать дату заголовка. */
    onMxSetPlanning: (Int, PlanningDate.Type, LocalDate?) -> Boolean = { _, _, _ -> false },
    /**
     * M-x `org-id-get-create` (T-236, S-009 §18 FR-ID7): UUID-свойство `:ID:`
     * заголовка под курсором — только при отсутствии; результат различает
     * created/exists/no-headline для сообщений экрана.
     */
    onMxCreateId: (Int) -> MxCreateIdResult = { MxCreateIdResult.NO_HEADLINE },
    /**
     * M-x `org-time-stamp` (S-043 FR-12, T-255): вставить [text] в абсолютную
     * LF-позицию курсора одним изменением буфера (один шаг undo); `false` —
     * буфер не загружен/текст пуст. Дефолт — no-op (прямые вызовы/тесты без VM).
     */
    onMxInsertText: (Int, String) -> Boolean = { _, _ -> false },
    /** S-050 FR-2: narrow the editor to the headline under the cursor. */
    onMxNarrowToSubtree: (Int) -> Boolean = { false },
    /** S-050 FR-2: `org-clock-in` on the headline under the cursor. */
    onMxClockIn: (Int) -> MxClockResult = { MxClockResult.NO_HEADLINE },
    /** S-050 FR-2: `org-clock-out` anywhere in the live buffer. */
    onMxClockOut: () -> MxClockResult = { MxClockResult.NO_ACTIVE },
    /** S-050 FR-3: cross-screen commands (clean buffer only). */
    onOpenAgenda: (() -> Unit)? = null,
    onOpenCapture: (() -> Unit)? = null,
    onRefile: ((Int) -> Unit)? = null,
    onOpenVersions: (() -> Unit)? = null,
    /** S-050 FR-5: export flow; `null` hides `org-export`. */
    onExport: (() -> Unit)? = null,
    /**
     * Dirty flag already computed by the route (T-152, S-028 FR-1): the screen
     * must not serialise the buffer a second time. `null` means standalone use
     * (preview/tests) and is resolved from [state] — still cached per buffer.
     */
    knownDirty: Boolean? = null,
    /**
     * TODO keyword fallback for the `TODO_KEYWORD`/`DONE_KEYWORD` faces
     * (S-030 FR-C2; T-232): the buffer's own `#+TODO:` directive wins.
     */
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    /**
     * Левая панель файлов/буферов через M-x (S-041 FR-M2, T-240). Кнопки ☰ в
     * редакторе больше нет (T-317, решение владельца): панель открывается
     * только командой `list-buffers`.
     */
    onOpenDrawer: (() -> Unit)? = null,
    /**
     * Inplace-панель «Найти» (S-043 FR-5, T-254): открытость hoisted в AppRoot;
     * «Назад» закрывает её первой (CloseFindPanel). Дефолты — прямые вызовы/тесты.
     */
    findPanelOpen: Boolean = false,
    onOpenFindPanel: () -> Unit = {},
    onCloseFindPanel: () -> Unit = {},
    /**
     * S-043 FR-5 (T-254): сдвинуть окно S-029 к строке матча (VM.jumpToLine);
     * дефолт — no-op (прямые вызовы/тесты без VM).
     */
    onFindJumpToLine: (Int) -> Unit = {},
    /**
     * S-044 FR-R1 (T-256): сессия query-replace из VM (`null` — обхода нет);
     * [replaceDone] — одноразовый отчёт «Заменено: N». Дефолты — прямые
     * вызовы/тесты без VM.
     */
    replaceSession: ReplaceSessionState? = null,
    replaceDone: ReplaceDoneEvent? = null,
    onReplaceStart: (String, String, Boolean, Int) -> ReplaceStartResult =
        { _, _, _, _ -> ReplaceStartResult.NoMatches },
    onReplaceConfirm: () -> Unit = {},
    onReplaceSkip: () -> Unit = {},
    onReplaceAll: () -> Unit = {},
    onReplaceStop: () -> Unit = {},
    onReplaceRefresh: () -> Unit = {},
    onDismissReplaceDone: () -> Unit = {},
    /**
     * S-044 FR-R2/FR-R3 (T-257): проект-замена. [projectReplace] — состояние
     * обхода, КОГДА он на этом файле (панель подтверждения рисуется вместо
     * буферной); [projectTraversalActive] — обход идёт (буферный баннер
     * «Заменено: N» подавляется); [onProjectReplace] — вход M-x (null —
     * команды скрыты, FR-T5).
     */
    projectReplace: ProjectReplaceState? = null,
    projectTraversalActive: Boolean = false,
    onProjectReplace: ((Boolean) -> Unit)? = null,
    onProjectConfirm: () -> Unit = {},
    onProjectSkip: () -> Unit = {},
    onProjectAllFile: () -> Unit = {},
    onProjectStop: () -> Unit = {},
    /**
     * Clocktable entry (S-045 FR-C2.1, T-258): `null` — the command is hidden
     * (FR-T5); the callback opens the hoisted scope/block dialog.
     */
    onClocktable: (() -> Unit)? = null,
    /**
     * Public occur entry of the editor (S-041 FR-O1, T-239): the M-x `occur`
     * command (T-240) calls this to open the regex dialog; `null` — the
     * command is not shown (the route has no occur controller).
     */
    onOccur: (() -> Unit)? = null,
    /**
     * `switch-to-buffer` (S-041 FR-M2, T-240): opens the buffer-list sheet.
     * The command is always visible (FR-M3); `null` — a no-op (direct
     * calls/tests without the AppRoot sheet).
     */
    onSwitchToBuffer: (() -> Unit)? = null,
    /**
     * S-064 (T-364): multiple-cursors — состояние и диспетчеры VM одним
     * параметром. `null` (прямые вызовы/тесты без VM) — mc недоступен,
     * поведение редактора не меняется (AC-4).
     */
    mc: McBinding? = null,
    /**
     * `kill-buffer` (S-041 FR-M2, T-240): kills the current buffer (the
     * AppRoot dirty dialog of T-238). Always visible (FR-M3); `null` — no-op.
     */
    onKillBuffer: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val fileName = relativePath.substringAfterLast('/')
    val dirty = knownDirty ?: ((state as? EditorState.Loaded)?.buffer?.isDirty == true)
    val saving = saveState is EditorSaveState.Saving
    val mark = markState?.collectAsState()?.value ?: MarkState()
    // S-064 FR-5: modeline `mc:N` (N включает master, m-5 ревью).
    val mcUi = mc?.state?.collectAsState()?.value ?: McUiState()
    // Позиция курсора в строке статуса (Emacs `%p`): экран публикует строку
    // документа под курсором, статус считает процент от доступных строк
    // (суженный диапазон; в оконном режиме — весь документ, S-029).
    var cursorLine by remember(relativePath) { mutableIntStateOf(0) }
    val loadedBuffer = (state as? EditorState.Loaded)?.buffer
    // D-14 ревью: устаревший диапазон (правка/внешняя перезагрузка ещё не
    // пере-валидированы VM) не должен ни сужать процент, ни показывать
    // «Сужено» — поле в этом случае уже показывает весь файл.
    val narrowedWindow = narrowedWindowOf(narrowing, loadedBuffer?.lineCount)
    // D-8 ревью: позиция есть только у загруженного буфера (loading/error —
    // позицию не показываем: «(Org) Bot» для незагруженного файла — ложь).
    val statusPercent = loadedBuffer?.let { buffer ->
        val accessible = narrowedWindow?.let { it.endExclusive - it.startLine } ?: buffer.lineCount
        val line = if (narrowedWindow != null) {
            (cursorLine - narrowedWindow.startLine).coerceIn(0, maxOf(0, accessible - 1))
        } else {
            cursorLine
        }
        EditorStatus.percent(line, accessible)
    }
    // Для строки статуса: «Сужено» показываем только при валидном диапазоне.
    val statusNarrowing = if (narrowing.window != null && narrowedWindow == null) {
        narrowing.copy(window = null, title = null)
    } else {
        narrowing
    }

    // S-059 §7 / ред. T-317: верхней панели (TopAppBar) больше нет — экран
    // начинается с текста, а статус/буфер/действия собраны в ОДНУ строку
    // внизу, над клавиатурой (решение владельца 2026-12-06). «Назад» и ☰
    // убраны: назад — системная кнопка/жест, панель файлов и буферов —
    // M-x (`list-buffers`, `switch-to-buffer`).
    //
    // T-317 круг 2 (D-1/D-3 ревью): `Surface` вместо удалённого `Scaffold` —
    // он даёт и фон, и `LocalContentColor`. Без него корень прозрачен и
    // просвечивает окно (`Theme.Andromacs` — светлая база без `values-night`):
    // в тёмной теме светлый `onSurface` рисовался на светлом фоне (класс
    // дефекта M46/T-219 круг 3), а тексты loading/error без явного цвета
    // брали дефолтный чёрный (урок T-222). Паттерн — `AgendaScreen`.
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            when (state) {
                EditorState.Loading -> EditorLoading()
                is EditorState.Loaded -> EditorContent(
                    buffer = state.buffer,
                    // S-057 FR-1: recenter сбрасывается при смене файла, а не
                    // при каждой правке (EditorBuffer — новая копия на edit).
                    fileKey = relativePath,
                    saveState = saveState,
                    narrowing = narrowing,
                    windowState = windowState,
                    selectionRequest = selectionRequest,
                    projection = projection,
                    initialReplaceRegex = initialReplaceRegex,
                    onWindowScrolledToLine = onWindowScrolledToLine,
                    onWindowScrollExhausted = onWindowScrollExhausted,
                    onEmacsMotion = onEmacsMotion,
                    onEmacsPointTo = onEmacsPointTo,
                    markState = mark,
                    onCursorLineChanged = { cursorLine = it },
                    onSetMark = onSetMark,
                    onKillRingSave = onKillRingSave,
                    onYank = onYank,
                    onYankPop = onYankPop,
                    onClearMark = onClearMark,
                    blockCursorEnabled = blockCursorEnabled,
                    truncateLinesEnabled = truncateLinesEnabled,
                    onToggleTruncateLines = onToggleTruncateLines,
                    // T-388 (S-066 FR-3): folding commands and Tab routing.
                    foldingVersion = foldingVersion,
                    foldEllipsisOffsets = foldEllipsisOffsets,
                    onOrgCycle = onOrgCycle,
                    onOrgGlobalCycle = onOrgGlobalCycle,
                    onOrgShowSubAll = onOrgShowSubAll,
                    onOrgHideSubAll = onOrgHideSubAll,
                    onOrgMatchSparseTree = onOrgMatchSparseTree,
                    sparseNotice = sparseNotice,
                    orgQueryState = orgQueryState,
                    onOrgQuery = onOrgQuery,
                    onClearOrgQuery = onClearOrgQuery,
                    onIsHeadlineLine = onIsHeadlineLine,
                    onTableTab = onTableTab,
                    orgLink = orgLink,
                    orgStructural = orgStructural,
                    onSave = onSave,
                    onUndo = onUndo,
                    onRedo = onRedo,
                    onSaveCopy = onSaveCopy,
                    onShowWholeFile = onShowWholeFile,
                    onMxHeadingLine = onMxHeadingLine,
                    onMxCycleTodo = onMxCycleTodo,
                    onMxPlanningDate = onMxPlanningDate,
                    onMxSetPlanning = onMxSetPlanning,
                    onMxCreateId = onMxCreateId,
                    onMxInsertText = onMxInsertText,
                    onMxNarrowToSubtree = onMxNarrowToSubtree,
                    onMxClockIn = onMxClockIn,
                    onMxClockOut = onMxClockOut,
                    onOpenAgenda = onOpenAgenda,
                    onOpenCapture = onOpenCapture,
                    onRefile = onRefile,
                    onOpenVersions = onOpenVersions,
                    onExport = onExport,
                    todoKeywords = todoKeywords,
                    // S-041 FR-M2 (T-240): the M-x buffer commands dispatch
                    // through the route callbacks (occur — T-239 dialog).
                    onOpenDrawer = onOpenDrawer,
                    onOccur = onOccur,
                    onSwitchToBuffer = onSwitchToBuffer,
                    onKillBuffer = onKillBuffer,
                    // S-064 (T-364): mc-состояние/команды в контент редактора.
                    mc = mc,
                    findPanelOpen = findPanelOpen,
                    onOpenFindPanel = onOpenFindPanel,
                    onCloseFindPanel = onCloseFindPanel,
                    onFindJumpToLine = onFindJumpToLine,
                    replaceSession = replaceSession,
                    replaceDone = replaceDone,
                    onReplaceStart = onReplaceStart,
                    onReplaceConfirm = onReplaceConfirm,
                    onReplaceSkip = onReplaceSkip,
                    onReplaceAll = onReplaceAll,
                    onReplaceStop = onReplaceStop,
                    onReplaceRefresh = onReplaceRefresh,
                    onDismissReplaceDone = onDismissReplaceDone,
                    projectReplace = projectReplace,
                    projectTraversalActive = projectTraversalActive,
                    onProjectReplace = onProjectReplace,
                    onProjectConfirm = onProjectConfirm,
                    onProjectSkip = onProjectSkip,
                    onProjectAllFile = onProjectAllFile,
                    onProjectStop = onProjectStop,
                    onClocktable = onClocktable,
                )
                is EditorState.Error -> EditorErrorContent(state = state, onRetry = onRetry)
            }
        }
        // Единая строка статуса — последний элемент Column: видна всегда
        // (loading/loaded/error), встаёт прямо над клавиатурой (imePadding
        // выше) и над системной навигацией (systemBarsPadding).
        EditorStatusLine(
            fileName = fileName,
            dirty = dirty,
            saving = saving,
            loading = state is EditorState.Loading,
            narrowing = statusNarrowing,
            mark = mark,
            mcCount = if (mcUi.active) mcUi.count else 0,
            percent = statusPercent,
            canUndo = canUndo,
            canRedo = canRedo,
            onUndo = onUndo,
            onRedo = onRedo,
            onSave = onSave,
            onShowWholeFile = onShowWholeFile,
        )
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

/** The activity that hosts the editor, through the wrappers of its view (T-393). */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Внутренний отступ содержимого поля редактора (S-057/T-309): по нему же
 * recenter переводит координаты строки `TextLayout` в позиции видимой области.
 */
internal val EditorContentPadding = 16.dp

@Composable
private fun EditorContent(
    buffer: EditorBuffer,
    /** S-057 FR-1: идентичность открытого файла для сброса recenter. */
    fileKey: Any? = null,
    saveState: EditorSaveState,
    narrowing: EditorNarrowingState,
    windowState: EditorWindowState,
    selectionRequest: EditorSelectionRequest?,
    /** T-387 (ADR-0027): the buffer as the text field's adapter edits and reports through. */
    projection: StateProjectionHost?,
    /**
     * One-shot replace dialog entry (S-044 FR-R4, T-265); см. [EditorScreen]:
     * `null` — нет автодиалога, иначе режим первого открытия (literal/regexp).
     */
    initialReplaceRegex: Boolean? = null,
    onWindowScrolledToLine: (Int) -> Unit,
    onWindowScrollExhausted: (Int) -> Boolean,
    /** Emacs point motion (S-047 FR-4, T-268): VM.movePoint. */
    onEmacsMotion: (EmacsMotion.Command, Int, Int, String) -> Int? =
        { _, _, _, _ -> null },
    /** Visual-line point publish (S-047 T-273): VM.movePointTo. */
    onEmacsPointTo: (Int, Int, String, String) -> Int? = { _, _, _, _ -> null },
    /** Mark/region + kill-ring (S-059, T-314): состояние и команды из VM. */
    markState: MarkState = MarkState(),
    /**
     * Документная строка под курсором — для процента в строке статуса
     * (Emacs `%p`, T-317). Публикуется на каждом движении/правке/тапе.
     */
    onCursorLineChanged: (Int) -> Unit = {},
    onSetMark: (Int) -> Boolean = { false },
    onKillRingSave: (Int, Int) -> String? = { _, _ -> null },
    /**
     * `C-y` (S-059 FR-5, ред. T-324): точка + текст системного буфера
     * (Emacs interprogram-paste — импорт в голову ring перед вставкой).
     */
    onYank: (Int, String?) -> Region? = { _, _ -> null },
    onYankPop: () -> Region? = { null },
    onClearMark: () -> Unit = {},
    /** Курсор-блок редактора (S-047 FR-5, T-269); `false` — палочка 1:1. */
    blockCursorEnabled: Boolean = true,
    /** Обрезка длинных строк (S-048 FR-3, T-279); `false` — перенос 1:1. */
    truncateLinesEnabled: Boolean = false,
    /** M-x `toggle-truncate-lines` (S-048 FR-1b, T-279). */
    onToggleTruncateLines: () -> Unit = {},
    /** T-388 (S-066 FR-3): folding projection version — see [EditorScreen]. */
    foldingVersion: Long = 0L,
    /** Line ends (absolute) of collapsed headlines — the «…» decoration. */
    foldEllipsisOffsets: List<Int> = emptyList(),
    /** Tab/M-x `org-cycle` at the absolute point. */
    onOrgCycle: (Int) -> Unit = {},
    /** Shift+Tab/M-x global cycle. */
    onOrgGlobalCycle: () -> Unit = {},
    /** M-x `org-show-suball`. */
    onOrgShowSubAll: () -> Unit = {},
    /** M-x `outline-hide-suball`. */
    onOrgHideSubAll: () -> Unit = {},
    /** T-388 (S-066 FR-4): M-x `org-match-sparse-tree` query. */
    onOrgMatchSparseTree: (String) -> Unit = {},
    /** One-shot result of the last sparse query (VM, token-observable). */
    sparseNotice: EditorSparseNotice? = null,
    /** Engine-backed MATCH state and callbacks (T-388). */
    orgQueryState: EditorOrgQueryState = EditorOrgQueryState.Idle,
    onOrgQuery: (String) -> Unit = {},
    onClearOrgQuery: () -> Unit = {},
    /** `true` when the point sits on an Org headline (Tab routing). */
    onIsHeadlineLine: (Int) -> Boolean = { false },
    /** Table Tab action (S-033 FR-B1); consumed before the Org routing. */
    onTableTab: (Int) -> Boolean = { false },
    /** T-388 (S-066 FR-6): `org-open-at-point` — see [EditorScreen]. */
    orgLink: OrgLinkBinding? = null,
    /** T-388 (S-066 FR-5/FR-13): properties and the subtree commands — see [EditorScreen]. */
    orgStructural: OrgStructuralBinding? = null,
    onSave: () -> Unit = {},
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onSaveCopy: () -> Unit,
    onShowWholeFile: () -> Unit,
    onMxHeadingLine: (Int) -> Int? = { null },
    onMxCycleTodo: (Int) -> Boolean = { false },
    onMxPlanningDate: (Int, PlanningDate.Type) -> LocalDate? = { _, _ -> null },
    onMxSetPlanning: (Int, PlanningDate.Type, LocalDate?) -> Boolean = { _, _, _ -> false },
    onMxCreateId: (Int) -> MxCreateIdResult = { MxCreateIdResult.NO_HEADLINE },
    /** M-x `org-time-stamp` (S-043 FR-12, T-255): вставка текста в курсор (VM). */
    onMxInsertText: (Int, String) -> Boolean = { _, _ -> false },
    /** S-050 FR-2: local editor commands. */
    onMxNarrowToSubtree: (Int) -> Boolean = { false },
    onMxClockIn: (Int) -> MxClockResult = { MxClockResult.NO_HEADLINE },
    onMxClockOut: () -> MxClockResult = { MxClockResult.NO_ACTIVE },
    /** S-050 FR-3: cross-screen commands (clean buffer only). */
    onOpenAgenda: (() -> Unit)? = null,
    onOpenCapture: (() -> Unit)? = null,
    onRefile: ((Int) -> Unit)? = null,
    onOpenVersions: (() -> Unit)? = null,
    /** S-050 FR-5: export flow. */
    onExport: (() -> Unit)? = null,
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    /**
     * M-x buffer commands (S-041 FR-M2, T-240): `list-buffers` opens the left
     * panel (null on a wide screen — no-op), `occur` opens the regex dialog
     * of T-239 (null — the command is hidden, FR-T5), `switch-to-buffer`
     * opens the buffer sheet and `kill-buffer` kills the current buffer
     * (both always visible, FR-M3; null — no-op in direct calls/tests).
     */
    onOpenDrawer: (() -> Unit)? = null,
    onOccur: (() -> Unit)? = null,
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    /**
     * Inplace-панель «Найти» (S-043 FR-5, T-254): открытость hoisted в AppRoot;
     * запрос/режим — состояние экрана. [onFindJumpToLine] сдвигает окно S-029 к
     * строке матча (VM.jumpToLine).
     */
    findPanelOpen: Boolean = false,
    onOpenFindPanel: () -> Unit = {},
    onCloseFindPanel: () -> Unit = {},
    onFindJumpToLine: (Int) -> Unit = {},
    /**
     * S-044 FR-R1 (T-256): query-replace — сессия VM, диалог ввода и панель
     * подтверждения рисует экран; [onReplaceRefresh] переопределяет матч после
     * внешних правок буфера (dirty-текст — источник).
     */
    replaceSession: ReplaceSessionState? = null,
    replaceDone: ReplaceDoneEvent? = null,
    onReplaceStart: (String, String, Boolean, Int) -> ReplaceStartResult =
        { _, _, _, _ -> ReplaceStartResult.NoMatches },
    onReplaceConfirm: () -> Unit = {},
    onReplaceSkip: () -> Unit = {},
    onReplaceAll: () -> Unit = {},
    onReplaceStop: () -> Unit = {},
    onReplaceRefresh: () -> Unit = {},
    onDismissReplaceDone: () -> Unit = {},
    /**
     * S-044 FR-R2 (T-257): панель проект-обхода на этом файле (вместо
     * буферной панели подтверждения); клавиши y/n/!/q ведут в проект-сессию.
     */
    projectReplace: ProjectReplaceState? = null,
    projectTraversalActive: Boolean = false,
    onProjectReplace: ((Boolean) -> Unit)? = null,
    onProjectConfirm: () -> Unit = {},
    onProjectSkip: () -> Unit = {},
    onProjectAllFile: () -> Unit = {},
    onProjectStop: () -> Unit = {},
    /**
     * Clocktable entry (S-045 FR-C2.1, T-258): `null` — the command is hidden
     * (FR-T5); the callback opens the hoisted scope/block dialog.
     */
    onClocktable: (() -> Unit)? = null,
    /**
     * S-064 (T-364): multiple-cursors — состояние и диспетчеры VM. `null` —
     * mc недоступен (прямые вызовы/тесты), поток ввода байт-в-байт прежний.
     */
    mc: McBinding? = null,
) {
    // Fall back to the whole document if a range does not fit the buffer (the
    // VM re-validates, but the screen must never crash on a stale range).
    //
    // T-152/S-028 FR-2: the string the field holds is built once per buffer
    // instance (and window) by the adapter.
    //
    // S-029/T-158: above the 150 KiB threshold the VM publishes a window; the
    // field then holds only that range. Below it `windowState.window == null`
    // and the whole-file (or narrowed) text path is byte-for-byte unchanged.
    val narrowWindow = narrowing.window?.takeIf { it.endExclusive <= buffer.lineCount }
    val editWindow = windowState.window?.takeIf { it.endExclusive <= buffer.lineCount }
    val windowed = editWindow != null
    val windowStartOffset = if (windowed) windowState.startOffset else 0
    // T-373 (S-017 FR-4 amend): доступный конец сужения EGV — в partial-режиме
    // срез клипается до него (невидимый хвост слитой строки живёт в буфере,
    // виден после widen). Ключи remember ОБЯЗаны включать endOffset — иначе
    // stale-срез после сдвига маркера (мутация m4).
    val narrowEndOffset = narrowing.endOffset?.takeIf { narrowWindow != null }

    /**
     * T-387: what the field is to show without an owner of the buffer — the
     * slice the legacy field built from the props (T-158/S-029, S-017):
     * the edit window, else the narrowed lines, else the whole document; a
     * partial narrowing end (EGV, T-373) clips it.
     */
    fun shownRanges(): List<SourceRange> {
        val origin = when {
            editWindow != null -> windowStartOffset
            narrowWindow != null -> lineStartOffset(buffer, narrowWindow.startLine)
            else -> 0
        }
        val end = when {
            editWindow != null -> lineStartOffset(buffer, editWindow.endExclusive)
            narrowWindow != null -> lineStartOffset(buffer, narrowWindow.endExclusive)
            else -> buffer.editableTextView().length
        }
        return listOf(SourceRange(origin, (narrowEndOffset ?: end).coerceIn(origin, end)))
    }

    // Every edit of the field is submitted by its adapter: one compiled edit
    // through the host, in absolute LF offsets. The window the field holds is
    // tracked separately from the VM prop: while a sync is deferred for IME
    // composing the field still shows the *previous* window.
    // T-376 (S-029 chunked-scroll): scroll→window report state. The epoch is
    // bumped by the sync effect after every applied rewrite + counter-scroll;
    // collector samples that went stale while queued are discarded (the
    // T-162 desync frame). `scrollShiftPending` marks a report that asked the
    // VM to shift — the sync effect consumes it to tell scroll-driven shifts
    // (exact counter-scroll + anchor) from cursor-driven ones (bring-into-view
    // owns their final position).
    var scrollReportEpoch by remember { mutableIntStateOf(0) }
    var scrollShiftPending by remember { mutableStateOf(false) }
    var lastScrollReportLine by remember { mutableIntStateOf(Int.MIN_VALUE) }
    var lastScrollReportWindowStart by remember { mutableIntStateOf(Int.MIN_VALUE) }
    // T-376 single-flight: after a report the collector waits until the sync
    // applies the shift (or the prop proves the VM did not shift). Without
    // this a fast fling issues several reports BEFORE one recomposition —
    // the VM shifts several chunks ahead of the screen and the counter-scroll
    // delta spans chunks (viewport yank, reverse ratchet; fling test 2026-12-11).
    var scrollAwaitingAck by remember { mutableStateOf(false) }
    var lastReportedWindow by remember { mutableStateOf<EditorWindow?>(null) }
    var pendingScrollAnchor by remember { mutableStateOf<ScrollAnchor?>(null) }
    // T-376 (m-3 ревью): after an external selection / text change the caret
    // must be VISIBLE — Compose bring-into-view is unreliable across window
    // rewrites (typing at a clamped caret left the char off-screen). Pure
    // scroll-driven shifts never set this (the caret may legitimately stay
    // off-screen while the user scrolls).
    var pendingCaretVisible by remember { mutableStateOf(false) }
    // T-387: the field itself brings its caret into view whenever its text
    // layout or selection changes (Compose `TextFieldCoreModifier`). A
    // scroll-driven shift rewrites the text with the caret away from the
    // viewport — following it would yank the viewport back —, so the follow
    // is suspended for exactly that rewrite and restored by the next sync
    // that is not scroll-driven or by the next command of the user.
    var caretFollowSuspended by remember { mutableStateOf(false) }
    // Scroll offset of the settled (window, text) pair after the last sync /
    // anchor correction. A sample AT rest is not a scroll: reporting it would
    // shift the window away from a freshly opened/jumped position (the field
    // opens at scroll 0 = window top, inside the look-ahead margin).
    var scrollRestPx by remember { mutableIntStateOf(0) }
    val lineStartsCache = remember { LogicalLineStartsCache() }
    // T-376: ALL programmatic scrolls go through ONE consumer as relative
    // deltas. Keyed effects are cancelled+relaunched on every chunk shift;
    // suspend scrolls inside them either queue behind the fling mutex (stale
    // targets) or drop intermediate syncs (stale shift markers) — both yank
    // the viewport (live telemetry 2026-12-11). The sync bodies stay
    // synchronous (markers fresh), the executor serializes the scrolls.
    val scrollCommands = remember { Channel<ScrollCommand>(Channel.UNLIMITED) }

    // The field reports a selection the user chose — typed, tapped, moved by
    // the IME — through the host. T-376 (m-1 ревью): that is an intent, not a
    // scroll; a stale scroll-shift marker would misclassify the edit's window
    // adoption as scroll-driven. It is also the moment the caret matters
    // again: the field may bring it into view.
    //
    // Without an owner of the buffer (direct calls, previews) the field edits
    // a copy of its own, and what it shows is what the legacy field was
    // given through the props: the edit window, else the narrowed lines, else
    // the whole document.
    val fieldHost = remember(projection) {
        FieldHost(
            owner = projection ?: StandaloneProjectionHost(buffer),
            owned = projection != null,
        ) { _, _ ->
            // T-376: a user edit supersedes any pending scroll-anchor
            // correction (bring-into-view of the cursor owns the position
            // from now on).
            pendingScrollAnchor = null
            scrollShiftPending = false
            // T-376 (m-3): a user edit must leave the caret VISIBLE (the
            // window may have scrolled away from it).
            pendingCaretVisible = true
            caretFollowSuspended = false
        }
    }
    // Read live: the props the standalone ranges come from change without
    // the host being recreated.
    fieldHost.standaloneRanges = { shownRanges() }

    // T-387 (ADR-0027): the text field and its session with the buffer. The
    // adapter owns the public `TextFieldState` and the scroll state of the
    // field; the text stays in `EditorBuffer`, the adapter compiles nothing
    // itself. One adapter belongs to one opened file: its session follows the
    // edit counter of the buffer, so edits keep it, while a file change — or
    // a reload, which leaves and re-enters this composition — creates a new
    // one.
    val field = remember(fileKey) {
        val ranges = fieldHost.visibleRanges
        StateVisibleProjectionAdapter(
            host = fieldHost,
            bufferIdentity = fileKey?.toString() ?: "editor",
            initialRanges = ranges,
            // The caret where the legacy field opened: the top of the window
            // in windowed mode (ending on the last line would put the first
            // keystroke at the bottom of a 400-line window, gate T-161), the
            // end of the document below the threshold.
            initialSelection = ProjectionSelection.point(
                if (windowed) ranges.first().start else ranges.last().endExclusive,
            ),
        )
    }
    val scrollState = field.scrollState

    // T-393: what a typed character costs reaches the journal — one sync in
    // five that applied an edit, one composition observation in five — together
    // with the frames rendered in between (EditorKeystrokeDiagnostics).
    val keystrokeDiagnostics = remember { EditorKeystrokeDiagnostics(AppLog.log) }
    DisposableEffect(field, keystrokeDiagnostics) {
        field.syncSampler = keystrokeDiagnostics::onSync
        onDispose { field.syncSampler = null }
    }
    val editorActivity = LocalView.current.context.findActivity()
    DisposableEffect(editorActivity, keystrokeDiagnostics) {
        // The frames of the window the editor is composed in; none outside an
        // activity (a preview).
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            // The first frame of a window says nothing about typing.
            if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 0L) {
                keystrokeDiagnostics.onFrame(
                    metrics.getMetric(FrameMetrics.TOTAL_DURATION),
                    metrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION),
                    metrics.getMetric(FrameMetrics.ANIMATION_DURATION),
                    metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION),
                    metrics.getMetric(FrameMetrics.DRAW_DURATION),
                    metrics.getMetric(FrameMetrics.SYNC_DURATION),
                    metrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION),
                    metrics.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION),
                    metrics.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION),
                )
            }
        }
        val window = editorActivity?.window
        window?.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
        onDispose { window?.removeOnFrameMetricsAvailableListener(listener) }
    }

    // T-387: the selection the viewport settled with. A scroll that comes
    // together with a changed caret is the field following its caret, not
    // the user scrolling — the scroll→window collector does not report it.
    var scrollRestSelection by remember { mutableStateOf(TextRange.Zero) }

    /** The viewport is at rest where it is now: only a scroll away from here is reported. */
    fun settleScroll() {
        scrollRestPx = scrollState.value
        scrollRestSelection = field.selection
    }

    // T-136: the selection of the field is what the tap handler maps a touch
    // position to. The adapter (T-387) keeps the canonical selection in
    // **absolute** LF offsets, so a window shift never loses it (S-029 FR-4);
    // an external text change (load, undo/redo, conflict reload) shows the
    // selection the owner publishes.
    var appliedSelectionToken by remember { mutableIntStateOf(-1) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var lineHeightPx by remember { mutableFloatStateOf(0f) }
    var lastWindowStartLine by remember { mutableIntStateOf(Int.MIN_VALUE) }
    // IME composing guard (S-029, ADR-0020 §4, T-155 §8.1): while the platform
    // is composing (Gboard/predictive input, `field.composition != null`) a
    // window shift would rewrite the text under the composing text. Such work
    // is accumulated here and applied in one run when the composition commits
    // (`composition == null`).
    var pendingWindowSync by remember { mutableStateOf(false) }
    var pendingDatePick by remember { mutableStateOf<PendingDatePick?>(null) }
    // S-047 FR-3c (T-268): аппаратные Emacs-комбинации перехватываются только
    // при фокусе поля редактора (поле запроса панели поиска не трогаем).
    var editorFieldFocused by remember { mutableStateOf(false) }
    // T-272: IME (Gboard) после commitText шлёт selection-only обновления со
    // СТАРЫМ курсором (reconciliation-эхо). T-371 (dogfood M85: «C-SPC → C-f
    // застревает»): с mark поле чередует collapsed/region выборки, одного
    // stale-слота не хватает. С T-387 эхо распознаёт адаптер: он помнит
    // старую и новую выборку каждой программной записи и отбрасывает команду,
    // повторяющую одну из них.
    // T-273: goal column визуальных шагов C-n/C-p (Emacs visual-line-mode);
    // сбрасывается любой другой командой, правкой, тапом, стрелками.
    var visualGoalColumn by remember { mutableStateOf<Int?>(null) }

    /**
     * T-376 (m-3): the smallest scroll that brings the caret line into the
     * viewport, or the current offset when it is already visible. Computed
     * by the scroll executor when the command's turn comes, on the layout the
     * field holds then.
     */
    fun caretScrollTarget(offset: Int): Int {
        val textLayout = layout ?: return scrollState.value
        val length = textLayout.layoutInput.text.length
        val viewport = scrollState.viewportSize
        if (length == 0 || viewport <= 0) return scrollState.value
        val probe = offset.coerceIn(0, length - 1)
        val line = textLayout.getLineForOffset(probe)
        val top = textLayout.getLineTop(line).roundToInt()
        val bottom = textLayout.getLineBottom(line).roundToInt()
        val current = scrollState.value
        return when {
            top < current -> top
            bottom > current + viewport -> (bottom - viewport).coerceAtLeast(0)
            else -> current
        }
    }

    // T-376: single consumer of programmatic scrolls (see scrollCommands).
    // T-387: a scroll is settled — the collector may report again — only once
    // the queue is empty and no follow-up (the caret, an anchor) is pending;
    // the settled offset is the new rest. The field brings its caret into view
    // on its own in the same layout; a counter-scroll that runs after it
    // would leave the viewport away from the caret, so the caret is the LAST
    // word here too and is computed when its turn comes.
    LaunchedEffect(windowed) {
        for (cmd in scrollCommands) {
            withContext(NonCancellable) {
                scrollState.stopScroll()
                val target = when (cmd) {
                    is ScrollCommand.By -> (scrollState.value + cmd.deltaPx)
                        .coerceIn(0, maxOf(0, scrollState.maxValue))
                    is ScrollCommand.CaretIntoView -> caretScrollTarget(cmd.offset)
                }
                if (target != scrollState.value) scrollState.scrollTo(target)
            }
            if (scrollCommands.isEmpty && !pendingCaretVisible && pendingScrollAnchor == null) {
                settleScroll()
            }
        }
    }
    // S-057 (T-309): `C-l` — recenter-top-bottom. Позиция сбрасывается в центр
    // при смене файла/окна, как требуется контрактом.
    var recenterPosition by remember { mutableStateOf(RecenterPosition.CENTER) }
    val recenterScope = rememberCoroutineScope()
    // S-057 FR-1: новый файл — снова «центр», как в новом окне Emacs.
    LaunchedEffect(fileKey) { recenterPosition = RecenterPosition.CENTER }
    // S-057 (T-309): строки `TextLayout` считаются от 0. Отступы поля —
    // статичный `decorator` (T-387): внутренний скролл и координаты текста
    // их не включают.
    // S-048 FR-2 (T-280): горизонтальный скролл truncate-lines; при OFF модификатор
    // не подключён, состояние просто не используется (курсор доводится FR-4).
    val hScrollState = rememberScrollState()
    val horizontalCursorMargin = with(LocalDensity.current) { 24.dp.roundToPx() }

    // M-x редактора (S-038 §5.6, ред. M53, T-235): палитра (общий sheet,
    // теги mx-*), сообщение «нет заголовка» и командный DatePicker. Запросы
    // палитры не логируются (FR-E5); состав — чистая функция реестра.
    var mxSheetOpen by rememberSaveable { mutableStateOf(false) }
    var mxNoHeadline by remember { mutableStateOf(false) }
    // T-236 (FR-ID7): «у заголовка уже есть ID» — тот же авто-скрывающийся
    // баннер, что и «нет заголовка» (буфер не меняется).
    var mxIdExists by remember { mutableStateOf(false) }
    var mxPlanning by remember { mutableStateOf<MxPlanningTarget?>(null) }
    // S-059 FR-4/§7 (T-314): «Mark is not set» — авто-скрывающийся баннер
    // (паттерн editor-mx-no-headline), без модального диалога.
    var noMarkBanner by remember { mutableStateOf(false) }
    // S-060 (T-330): редактор — не KeyHostView-поверхность (FR-7):
    // `BasicTextField` остаётся владельцем фокуса/InputConnection
    // (IME-композиция, selection handles, a11y). KeyHostController — только
    // конвейер: Keymap EDITOR-режима, префикс `M-s` (T-313, замена
    // собственного MetaPrefix) и тест-хук KeyHostRegistry (FR-11).
    // Журнал команд — runEditorCommand (прежний `ui.editor.emacs_key`;
    // M-x — `ui.mx.open` в контроллере, S-058 FR-4).
    val editorKm = remember(onOccur != null) { editorKeymap(onOccur != null) }
    val hostController = remember { KeyHostController("editor", editorKm) }
    // S-064 (T-364): mc-состояние VM, карта режима MC и окно модификаторов
    // для ctrl-коммитов ЙЦУКЕН (вердикт спайка T-361 OQ-S064-1).
    val mcUi = mc?.state?.collectAsState()?.value ?: McUiState()
    val mcActive = mc != null && mcUi.active
    fun mcActiveNow(): Boolean = mc?.state?.value?.active == true
    val mcKm = remember(onOccur != null) { mcKeymap(onOccur != null) }
    val mcMachine = remember { ModifierMachine() }
    // S-064 FR-4: IME-композиция в mc — tentative в сессии адаптера (T-387):
    // модель на baseline, fake-курсоры статичны; fan-out по коммиту.
    // Локальная подсказка адаптера (isearch-absorb FR-3) — тот же баннер.
    var mcLocalHint by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        KeyHostRegistry.install(hostController)
        onDispose {
            KeyHostRegistry.uninstall(hostController)
            // S-064 FR-6: смена экрана — выход из mc-режима.
            mc?.exit?.invoke()
        }
    }
    // Открытие панели/диалога сбрасывает ожидающий префикс (S-058 FR-6,
    // T-313); смена экрана чистит состояние вместе с remember.
    LaunchedEffect(findPanelOpen, mxSheetOpen, mxPlanning, pendingDatePick, replaceSession != null) {
        hostController.pending = null
        // Окно модификаторов умирает при открытии панели (паттерн T-313).
        mcMachine.reset()
    }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(noMarkBanner) {
        if (noMarkBanner) {
            delay(MX_NO_HEADLINE_TIMEOUT_MS)
            noMarkBanner = false
        }
    }
    // S-064 FR-1/FR-4: подсказки mc (ошибки пакета/фолбэк) — авто-скрывающийся
    // баннер (паттерн noMarkBanner); токен VM отличает повтор той же строки.
    var mcHintVisible by remember { mutableStateOf(false) }
    // m-4 (ревью M85): потреблённая VM-подсказка не показывается повторно
    // после скрытия локальной (эффект перезапускается по mcLocalHint=null).
    var mcHintShownToken by remember { mutableStateOf(0) }
    LaunchedEffect(mcUi.hintToken, mcLocalHint) {
        val vmFresh = mcUi.hint != null && mcUi.hintToken != mcHintShownToken
        if (vmFresh || mcLocalHint != null) {
            if (vmFresh) mcHintShownToken = mcUi.hintToken
            mcHintVisible = true
            delay(MX_NO_HEADLINE_TIMEOUT_MS)
            mcHintVisible = false
            mcLocalHint = null
        }
    }
    // S-041 FR-M1/M3 (ред. M54, T-240; ред. M57, T-254/T-255; ред. M58,
    // T-256/T-257; ред. M59, T-258): 19 команд реестра (+query-replace/-regexp
    // S-044 FR-R1, +project-replace/-regexp S-044 FR-R2, +org-clocktable
    // S-045 FR-C2.1); `occur`, проект-пара и clocktable видны только при живом
    // колбэке (FR-T5), команды буферов видны всегда (FR-M3).
    val mxCommands = remember(
        onOccur,
        onProjectReplace,
        onClocktable,
        onOpenAgenda,
        onOpenCapture,
        onRefile,
        onOpenVersions,
        onExport,
        orgLink,
        orgStructural,
    ) {
        MxCommands.forEditor().filter { command ->
            when (command.id) {
                MxCommands.OCCUR -> onOccur != null
                // T-388 (S-066 FR-6): the route wires the resolver (FR-T5 pattern).
                MxCommands.ORG_OPEN_AT_POINT -> orgLink != null
                // T-388 (S-066 FR-5/FR-13): the buffer-editing commands of the route.
                MxCommands.ORG_SET_PROPERTY,
                MxCommands.ORG_CUT_SUBTREE,
                MxCommands.ORG_COPY_SUBTREE,
                MxCommands.ORG_MOVE_SUBTREE_UP,
                MxCommands.ORG_MOVE_SUBTREE_DOWN,
                -> orgStructural != null
                MxCommands.PROJECT_REPLACE,
                MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
                -> onProjectReplace != null
                // S-045 FR-C2.1 (T-258): org-clocktable — по живому диспетчеру.
                MxCommands.ORG_CLOCKTABLE -> onClocktable != null
                // S-050 FR-3/FR-5: cross-screen commands need a live route.
                MxCommands.ORG_AGENDA_LIST -> onOpenAgenda != null
                MxCommands.ORG_CAPTURE -> onOpenCapture != null
                MxCommands.ORG_REFILE -> onRefile != null
                MxCommands.ORG_VERSION_HISTORY -> onOpenVersions != null
                MxCommands.ORG_EXPORT -> onExport != null
                else -> true
            }
        }
    }
    // S-050: one auto-hiding banner for clock/dirty messages (the existing
    // no-headline/id-exists banners keep their own tags for tests).
    var mxMessageRes by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(mxNoHeadline) {
        if (mxNoHeadline) {
            delay(MX_NO_HEADLINE_TIMEOUT_MS)
            mxNoHeadline = false
        }
    }
    LaunchedEffect(mxIdExists) {
        if (mxIdExists) {
            delay(MX_NO_HEADLINE_TIMEOUT_MS)
            mxIdExists = false
        }
    }
    LaunchedEffect(mxMessageRes) {
        if (mxMessageRes != null) {
            delay(MX_NO_HEADLINE_TIMEOUT_MS)
            mxMessageRes = null
        }
    }

    // S-030 FR-C2 (revision 2026-12-14, T-395): the org faces are computed for
    // the text being laid out, on the UI thread, inside the output
    // transformation of the field ([EditorOutputTransformation]) — one layout
    // per change of the text, and never a frame that shows the faces of an
    // older text. What costs is not the scan but painting a styled line, on
    // every frame of the field: so only a band of lines is styled, the lines
    // of the viewport plus a margin ([EditorHighlightBand]).
    //
    // The band is a derived state, recalculated on every scroll frame from
    // the scroll and the layout; the text is read through the buffer, never
    // copied. The screen recomposes — and the field is laid out again — only
    // when the band moves, which the hysteresis of the band keeps rare
    // ([HighlightBandState]). The lambda of the derived state is created
    // once per window: everything it reads that may change is a state read
    // inside it (the layout, its origin, the switch) — a value captured from
    // the first composition would never be seen to change.
    //
    // Two guards survive from T-170: a window above `MAX_HIGHLIGHT_LINES` is
    // painted plain (FR-C4) and any scanner failure degrades to plain text and
    // is journalled (NFR-3: highlighting must never break editing).
    // `perf.editor.highlight` measures the band scan ([HighlightDiagnostics]).
    val highlightDiagnostics = remember { HighlightDiagnostics() }
    // T-395: the on-device A/B of the highlight (EditorHighlightSwitch).
    val highlightEnabled = EditorHighlightSwitch.enabled.value
    // The text the field shows, read once per composition: the key of every
    // effect that works on it.
    val fieldText = field.text
    // The layout describes the lines of one window: after a shift (S-029/T-162)
    // it speaks of other lines until the new layout arrives.
    var layoutOrigin by remember { mutableStateOf<Int?>(null) }
    val bandState = remember(field.origin) { HighlightBandState() }
    // T-395: the count is a derived state on the text of the field — read by
    // the lambda of the band, which is created once and must not walk the
    // whole window on every scroll frame to learn it.
    val fieldLineCount: Int by remember { derivedStateOf { EditorHighlightBand.lineCount(field.charSequence) } }
    // A state, like the layout it wraps: the lambda of the band is created
    // once and must see every layout that comes, not the first composition's.
    val fieldLayout: EditorHighlightBand.FieldLayout? by remember {
        derivedStateOf { layout?.asFieldLayout() }
    }
    val faceBand: IntRange by remember(field.origin) {
        derivedStateOf {
            EditorHighlightBand.bandFor(bandState, EditorHighlightSwitch.enabled) {
                EditorHighlightBand.shown(
                    text = field.charSequence,
                    scrollPx = scrollState.value,
                    viewportPx = scrollState.viewportSize,
                    lineHeightPx = lineHeightPx,
                    layout = fieldLayout,
                    layoutOrigin = layoutOrigin ?: -1,
                    windowOrigin = field.origin,
                    lineCount = fieldLineCount,
                )
            }
        }
    }
    // T-232 (S-021 FR-7): the faces use the effective set of the BUFFER — its
    // first `#+TODO:` directive, else the app fallback. An edit of the
    // directive outside the visible window changes the set too. The lookup
    // walks the text of the whole document (T-393: one pass, no materialized
    // lines), so it stays off the keystroke path, on `Dispatchers.Default`, as
    // it was in the highlight pass before T-395; the set is published only
    // when it changes, and a keystroke gets no frame from it. (In composition
    // it cost a pass over the document on every key: 17 ms/key for a 1.7 MB
    // file on the emulator — the A/B of the circle of fixes.)
    val effectiveKeywords by produceState(todoKeywords, buffer, todoKeywords) {
        val found = withContext(Dispatchers.Default) { effectiveTodoKeywords(buffer, todoKeywords) }
        if (value != found) value = found
    }
    val orgFaces = LocalOrgFaces.current
    // S-047 FR-5 (T-269): курсор-блок — полупрозрачный primary ПОД текстом
    // (символ читается; точная Emacs-инверсия глифа — осознанное упрощение).
    val blockCursorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    // S-064 FR-5 (T-364): регион fake-курсора — цвет выделения поля (паритет
    // с master-регионом BasicTextField, читаемость light/dark).
    val mcRegionColor = LocalTextSelectionColors.current.backgroundColor
    // T-388 (S-066 FR-3): decoration of a folded headline — quiet dots of
    // the theme, drawn outside the field buffer (see the decorator below).
    val foldDecorationColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    // S-030 FR-C1: faces only — the same characters, styled (T-387: the
    // State-based field has no `VisualTransformation`; the styles are added by
    // its output transformation, see [EditorOutputTransformation]).

    /**
     * Absolute document offset of the field's cursor — координатное
     * пространство M-x-команд редактора (заголовок/TODO/ID/timestamp).
     * T-371 (dogfood M85: «C-SPC → C-f застревает»): с активным mark поле
     * держит РЕГИОН, и selection.start — сторона mark, не курсор; движения
     * якорились от mark и не шли дальше первого шага. Сторона курсора
     * выводится из markState (mark + сортированный регион).
     */
    fun absoluteCursorOffset(): Int {
        val ms = markState
        val m = ms.mark
        if (m != null && ms.start != ms.endExclusive) {
            return if (m == ms.start) ms.endExclusive else ms.start
        }
        // T-387: the buffer and the canonical selection follow the field
        // synchronously — a command never reads a point the field has left.
        field.sync()
        return field.absoluteSelection.end
    }

    /**
     * Истинный point master в абсолютных offset'ах (S-064, находка 3 спайка
     * T-361): при активном mark поле держит РЕГИОН (selection.start —
     * mark-сторона), point — противоположный конец региона из markState VM.
     */
    fun mcPoint(): Int {
        val p = if (markState.active) {
            val m = markState.mark ?: markState.start
            if (m == markState.start) markState.endExclusive else markState.start
        } else {
            absoluteCursorOffset()
        }
        return p.coerceIn(0, projection?.source?.length ?: (field.origin + field.textLength))
    }

    /**
     * T-387: показывает выборку, выбранную редактором (движение, mark, yank),
     * СИНХРОННО — асинхронный selectionRequest проигрывает гонку эха IME
     * после commitText (T-272). Выборка каноническая, в абсолютных LF-offset'ах:
     * поле показывает её, когда она видима, и диапазоны владельца, если окно
     * сдвинулось. Каретка снова имеет значение: поле может довести её до
     * видимости.
     */
    fun showSelection(selection: ProjectionSelection) {
        caretFollowSuspended = false
        field.syncVm(selection)
    }

    /**
     * The region `M-w` copies (S-059 FR-4, T-388): the canonical source
     * range, hidden bytes between its ends included (ADR-0027 §5). With a
     * mark it is the region the view model holds — the motion that set the
     * point named one side of a fold joint, while the field's own mapping of
     * a joint may name the other. A touch selection (no mark) is the field's.
     * An empty range makes `kill-ring-save` the «Mark is not set» no-op.
     */
    fun canonicalRegion(): Pair<Int, Int> {
        field.sync()
        if (markState.active && markState.start != markState.endExclusive) {
            return markState.start to markState.endExclusive
        }
        val absolute = field.absoluteSelection
        return absolute.min to absolute.max
    }

    /**
     * Синхронная выборка после mc-команды (T-272, находка 4 спайка T-361):
     * поле схлопывается к point master СРАЗУ (иначе набор заменяет устаревший
     * регион); текст переиздаётся из модели синк-эффектом, тик форсирует
     * рекомпозицию value-based BasicTextField.
     */
    fun applyMcPoint(point: Int) {
        showSelection(ProjectionSelection.point(point))
    }

    /**
     * Применяет к полю результат `C-y`/`M-y` из VM (S-059 FR-5/FR-6): точка
     * сразу после вставки, синхронно — как Emacs-команды T-272. Окно S-029
     * VM уже сдвинул; selectionRequest приходит следом и подтверждает.
     */
    fun applyInsertedRegion(inserted: Region) {
        showSelection(ProjectionSelection.point(inserted.endExclusive))
    }


    /**
     * T-387: with the State-based field the layout is published while the
     * current text is laid out, so it always covers the text the field holds.
     * The check stays as the cheap invariant it was for T-335 (an offset of a
     * newer text on an older layout crashed `MultiParagraph`).
     */
    fun layoutCoversOffset(textLayout: TextLayoutResult, offset: Int): Boolean =
        offset <= textLayout.layoutInput.text.length

    // ------------------------------------------------------------------
    // Inplace-поиск буфера (S-043 FR-5, T-254; паттерн S-037 FR-S / S-041
    // FR-O10). Открытость hoisted в AppRoot ([findPanelOpen]); запрос и режим
    // подстрока/regex — состояние экрана. Корпус — текст буфера ЦЕЛИКОМ
    // (включая dirty-правки), при сужении — narrowed-срез (Emacs isearch
    // уважает narrowing). Матч вне окна S-029 сдвигает окно через VM
    // ([onFindJumpToLine] = jumpToLine); скролл ставит строку матча на ~10%
    // высоты viewport сверху. Подсветка рисуется ПОВЕРХ faces S-030
    // (`EditorOutputTransformation`, T-387 — только стили, курсор/окно не
    // ломаются).
    // ------------------------------------------------------------------
    val findOpen = findPanelOpen
    var findQuery by rememberSaveable { mutableStateOf("") }
    var findRegexMode by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(findOpen) {
        if (!findOpen) findQuery = ""
    }

    // T-388 (S-066 FR-4): sparse-tree input. The dialog owns nothing durable;
    // on run the VM applies the query as one visibility change of the field.
    var sparseDialogOpen by rememberSaveable { mutableStateOf(false) }
    var sparseQuery by rememberSaveable { mutableStateOf("") }
    var sparseNoMatches by remember { mutableStateOf(false) }
    LaunchedEffect(sparseNotice) {
        val notice = sparseNotice ?: return@LaunchedEffect
        sparseNoMatches = notice.noMatches
        if (notice.noMatches) {
            delay(MX_NO_HEADLINE_TIMEOUT_MS)
            sparseNoMatches = false
        }
    }
    // Only the query is reset here: the banner belongs to the notice effect.
    // A parse that answers within the frame the dialog closes would otherwise
    // have its banner wiped by this effect (both run in one recomposition).
    LaunchedEffect(sparseDialogOpen) {
        if (!sparseDialogOpen) {
            sparseQuery = ""
        }
    }
    // T-388 (S-016): engine MATCH dialog. Its result is applied by the VM to
    // the same projection; this flag only controls whether the dialog is shown.
    var orgQueryDialogOpen by rememberSaveable { mutableStateOf(false) }

    // T-388 (S-066 FR-6): org-open-at-point. The resolution runs in this
    // scope (the VM suspends on the parse and the id index); the dialog only
    // explains an outcome, it owns nothing durable. The texts are read in
    // composition — never from inside the callback (lint).
    val linkScope = rememberCoroutineScope()
    var linkMessage by remember { mutableStateOf<EditorLinkMessage?>(null) }
    val linkNone = stringResource(R.string.editor_link_none)
    val linkNotFound = stringResource(R.string.editor_link_not_found)
    val linkIdNotFound = stringResource(R.string.editor_link_id_not_found)
    val linkExternal = stringResource(R.string.editor_link_external)
    val linkInvalid = stringResource(R.string.editor_link_invalid)

    // T-388 (S-066 FR-5): org-set-property. The dialog owns nothing durable;
    // the target is the headline under the point when the command ran (the
    // dialog is modal, the buffer cannot move meanwhile).
    var propertyDialogOpen by rememberSaveable { mutableStateOf(false) }
    var propertyKey by rememberSaveable { mutableStateOf("") }
    var propertyValue by rememberSaveable { mutableStateOf("") }
    var propertyError by remember { mutableStateOf<Int?>(null) }
    var propertyPoint by remember { mutableStateOf<Int?>(null) }
    // T-393: the corpus is built when a query needs it. Readily, it cost a
    // whole-document string on every edit of the buffer.
    val findCorpus = remember(buffer, narrowWindow, narrowEndOffset) {
        lazy(LazyThreadSafetyMode.NONE) {
            val raw = if (narrowWindow != null) buffer.windowText(narrowWindow) else buffer.editableText()
            // T-373: корпус поиска клипается до EGV — матч не пересечёт доступный
            // конец сужения (невидимый хвост не ищется, R-ARCH §4.5).
            if (narrowEndOffset == null || narrowWindow == null) {
                raw
            } else {
                var base = 0
                for (index in 0 until narrowWindow.startLine) base += buffer[index].length + 1
                raw.substring(0, (narrowEndOffset - base).coerceIn(0, raw.length))
            }
        }
    }
    val findCorpusOrigin = remember(buffer, narrowWindow) {
        if (narrowWindow == null) {
            0
        } else {
            var base = 0
            for (index in 0 until narrowWindow.startLine) base += buffer[index].length + 1
            base
        }
    }
    // T-393: the line of a match is the buffer's own binary search; no prefix
    // array is rebuilt for every edit of a large document.
    val findComputation: Pair<List<EditorFindMatch>, String?> =
        remember(findCorpus, findQuery, findRegexMode, findCorpusOrigin, buffer) {
            if (findQuery.isBlank()) {
                emptyList<EditorFindMatch>() to null
            } else {
                val ranges: List<IntRange>
                var regexError: String? = null
                if (findRegexMode) {
                    when (val result = RegexFind.matches(findCorpus.value, findQuery)) {
                        is FindResult.Found -> ranges = result.ranges
                        is FindResult.InvalidRegex -> {
                            ranges = emptyList()
                            regexError = result.message
                        }
                    }
                } else {
                    ranges = TextFind.matches(findCorpus.value, findQuery)
                }
                ranges.map { range ->
                    val absStart = findCorpusOrigin + range.first
                    EditorFindMatch(
                        absoluteStart = absStart,
                        absoluteEnd = findCorpusOrigin + range.last + 1,
                        line = buffer.lineOfOffset(absStart),
                    )
                } to regexError
            }
        }
    val findMatches = findComputation.first
    val findRegexError = findComputation.second
    // Индекс сбрасывается на первый матч при новом запросе/режиме (S-037 §8);
    // правки буфера не сбрасывают индекс и не дёргают скролл (навигация — только
    // по ‹ › / запросу).
    var currentIndex by remember(findQuery, findRegexMode) { mutableStateOf(0) }
    val currentMatch = findMatches.getOrNull(currentIndex.coerceIn(0, maxOf(0, findMatches.size - 1)))
    // Строка матча ждёт синхронизации поля (окно S-029 могло сдвинуться).
    var pendingFindScroll by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(currentIndex, findQuery, findRegexMode, findOpen) {
        if (!findOpen) return@LaunchedEffect
        val match = findMatches.getOrNull(currentIndex) ?: return@LaunchedEffect
        // Сдвинуть окно/курсор к строке матча (whole-file: selectionRequest;
        // windowed: initWindow центрирует окно) — существующий API VM.
        onFindJumpToLine(match.line)
        pendingFindScroll = match.absoluteStart
    }
    // Доводка скролла: как только поле показывает строку матча (после синка
    // окна/текста), ставим её на ~10% высоты viewport сверху — одной попыткой.
    // С внутренним `ScrollState` поля после последней строки нет места (отступ
    // `decorator` статичен, T-387), поэтому матч у КОНЦА документа клампится
    // краем и не поднимается — дефолт B [OQ-S066-3]. Повторять нельзя: цель у
    // конца текста недостижима, и эффект возвращал бы вьюпорт к матчу при
    // каждой правке.
    LaunchedEffect(fieldText, layout, pendingFindScroll, scrollState.viewportSize) {
        val target = pendingFindScroll ?: return@LaunchedEffect
        val textLayout = layout ?: return@LaunchedEffect
        val length = textLayout.layoutInput.text.length
        // The layout of the text the field shows now, and a measured viewport:
        // either still missing — the key changes and the effect runs again.
        if (length != field.textLength || scrollState.viewportSize <= 0) return@LaunchedEffect
        // T-388: through the runs the field shows — a folded or sparse
        // projection is not one contiguous window. A hidden target waits for
        // the jump that reveals it (the text key changes and this runs again).
        val local = field.visibleOffset(target) ?: return@LaunchedEffect
        if (local > length) return@LaunchedEffect
        pendingFindScroll = null
        if (length == 0) return@LaunchedEffect
        val line = textLayout.getLineForOffset(local.coerceAtMost(length - 1))
        val viewport = scrollState.viewportSize
        val gap = (viewport * 0.1f).roundToInt()
        val targetPx = (textLayout.getLineTop(line) - gap).roundToInt().coerceAtLeast(0)
        // scrollTo itself clamps to the end of the text.
        scrollState.scrollTo(targetPx)
    }
    // Подсветка в координатах поля (absolute → visible), только видимые матчи.
    val findFieldRanges: List<IntRange> = remember(findMatches, findOpen, foldingVersion, fieldText) {
        if (!findOpen) {
            emptyList()
        } else {
            findMatches.mapNotNull { match -> field.visibleRange(match.absoluteStart, match.absoluteEnd) }
        }
    }
    val currentFieldRange: IntRange? = remember(currentMatch, findOpen, foldingVersion, fieldText) {
        if (!findOpen || currentMatch == null) {
            null
        } else {
            field.visibleRange(currentMatch.absoluteStart, currentMatch.absoluteEnd)
        }
    }
    val findStyle = SpanStyle(
        background = MaterialTheme.colorScheme.secondary,
        color = MaterialTheme.colorScheme.onSecondary,
    )
    val currentFindStyle = SpanStyle(
        background = MaterialTheme.colorScheme.tertiaryContainer,
        color = MaterialTheme.colorScheme.onTertiaryContainer,
    )
    // ------------------------------------------------------------------
    // Query-replace буфера (S-044 FR-R1, T-256; инфраструктура T-254).
    // Сессия (паттерн/замена/текущий матч/обход) живёт в VM; экран рисует
    // диалог ввода (M-x query-replace / query-replace-regexp), панель
    // подтверждения y/n/!/q и подсветку текущего матча ПОВЕРХ faces S-030
    // (EditorOutputTransformation поля, T-387 — курсор/окно не ломаются).
    // ~10% от верха viewport (паттерн find); окно S-029 сдвигает VM
    // (applyJump/jumpToLine). Панели взаимоисключающие: старт replace
    // закрывает find, isearch останавливает replace.
    // ------------------------------------------------------------------
    var replaceDialogOpen by rememberSaveable { mutableStateOf(false) }
    var replacePattern by rememberSaveable { mutableStateOf("") }
    var replaceWith by rememberSaveable { mutableStateOf("") }
    var replaceRegexMode by rememberSaveable { mutableStateOf(false) }
    var replaceError by remember { mutableStateOf<ReplaceStartResult.Invalid?>(null) }
    var replaceNoMatches by remember { mutableStateOf(false) }
    // Закрытие диалога очищает поля (паттерн find-панели T-254, FR-S5):
    // каждый вход в M-x query-replace начинает ввод с чистого листа.
    LaunchedEffect(replaceDialogOpen) {
        if (!replaceDialogOpen) {
            replacePattern = ""
            replaceWith = ""
            replaceError = null
        }
    }
    // S-044 FR-R4 (T-265): одноразовый автодиалог при входе из M-x outline.
    // `initialReplaceRegex` приходит только живой навигацией (Screen.Editor,
    // не saveable); applied-флаг не даёт открыть диалог повторно после
    // отмены/рекомпозиции. rememberSaveable — чтобы поворот не открыл диалог
    // заново после отмены. Новый вход из outline создаёт новую композицию
    // (AppRoot push), поэтому remember-состояние не переживает уход с экрана.
    var initialReplaceApplied by rememberSaveable(initialReplaceRegex) {
        mutableStateOf(false)
    }
    LaunchedEffect(initialReplaceRegex) {
        val regex = initialReplaceRegex ?: return@LaunchedEffect
        if (initialReplaceApplied) return@LaunchedEffect
        initialReplaceApplied = true
        replaceRegexMode = regex
        replaceError = null
        replaceDialogOpen = true
    }
    // Внешние правки буфера (ввод/undo при открытой панели) переопределяют
    // текущий матч от позиции обхода — dirty-текст источник (FR-R1.5).
    LaunchedEffect(buffer, replaceSession != null) {
        if (replaceSession != null) onReplaceRefresh()
    }
    // Строка текущего матча ждёт синхронизации поля (окно S-029 могло
    // сдвинуться) — затем скролл ставит её на ~10% высоты viewport сверху,
    // одной попыткой (дефолт B [OQ-S066-3], как в find).
    var pendingReplaceScroll by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(replaceSession?.match) {
        val match = replaceSession?.match ?: return@LaunchedEffect
        pendingReplaceScroll = match.absoluteStart
    }
    LaunchedEffect(fieldText, layout, pendingReplaceScroll, scrollState.viewportSize) {
        val target = pendingReplaceScroll ?: return@LaunchedEffect
        val textLayout = layout ?: return@LaunchedEffect
        val length = textLayout.layoutInput.text.length
        if (length != field.textLength || scrollState.viewportSize <= 0) return@LaunchedEffect
        // T-388: through the runs the field shows (see the find scroll above).
        val local = field.visibleOffset(target) ?: return@LaunchedEffect
        if (local > length) return@LaunchedEffect
        pendingReplaceScroll = null
        if (length == 0) return@LaunchedEffect
        val line = textLayout.getLineForOffset(local.coerceAtMost(length - 1))
        val viewport = scrollState.viewportSize
        val gap = (viewport * 0.1f).roundToInt()
        val targetPx = (textLayout.getLineTop(line) - gap).roundToInt().coerceAtLeast(0)
        scrollState.scrollTo(targetPx.coerceAtMost(maxOf(0, scrollState.maxValue)))
    }
    // Подсветка текущего матча в координатах поля (absolute → visible).
    val replaceFieldRange: IntRange? = remember(replaceSession?.match, foldingVersion, fieldText) {
        val match = replaceSession?.match ?: null
        match?.let { field.visibleRange(it.absoluteStart, it.absoluteEnd) }
    }
    // S-030 FR-C1: faces only — the same characters, styled. S-043 FR-5:
    // подсветка find ПОВЕРХ faces, S-044 FR-R1: текущий матч replace — тем же
    // слоем, последним (T-387: `OutputTransformation` поля).
    val editorOutputTransformation = remember(
        faceBand,
        orgFaces,
        effectiveKeywords,
        highlightEnabled,
        fieldLineCount,
        findFieldRanges,
        currentFieldRange,
        replaceFieldRange,
        findStyle,
        currentFindStyle,
    ) {
        // T-395: faces only for the band, for the text being laid out; without
        // anything to paint the field gets no transformation at all.
        val bandScanner: FieldFaceScanner? =
            if (highlightEnabled && EditorOutputTransformation.isHighlightable(fieldLineCount)) {
                val scanner = BandFaceScanner(faceBand, effectiveKeywords)
                // The band may run past the last line of the text; the journal counts the lines there are.
                val bandLines = (faceBand.last.coerceAtMost(fieldLineCount - 1) - faceBand.first + 1).coerceAtLeast(0)
                FieldFaceScanner { text -> highlightDiagnostics.scan(bandLines) { scanner.spans(text) } }
            } else {
                null
            }
        if (EditorOutputTransformation.paintsNothing(bandScanner, findFieldRanges, currentFieldRange, replaceFieldRange)) {
            null
        } else {
            EditorOutputTransformation(
                faces = orgFaces,
                faceScanner = bandScanner,
                findStyle = findStyle,
                currentStyle = currentFindStyle,
                findRanges = findFieldRanges,
                currentRange = currentFieldRange,
                replaceRange = replaceFieldRange,
            )
        }
    }

    // Одноразовые баннеры «Заменено: N» (из VM) и «Совпадений не найдено»
    // (результат старта) — авто-скрытие, паттерн editor-mx-no-headline.
    LaunchedEffect(replaceDone) {
        if (replaceDone != null) {
            delay(MX_NO_HEADLINE_TIMEOUT_MS)
            onDismissReplaceDone()
        }
    }
    LaunchedEffect(replaceNoMatches) {
        if (replaceNoMatches) {
            delay(MX_NO_HEADLINE_TIMEOUT_MS)
            replaceNoMatches = false
        }
    }

    /**
     * S-064 FR-1/FR-8 (T-364): маркирующие команды — общий путь клавиши и
     * M-x. Point из markState VM (находка 3 спайка T-361), тач-выделение
     * поля — законный регион поиска; ошибки пакета — подсказка VM.
     */
    fun runMcMarking(name: String): Boolean {
        if (mc == null) return false
        val point = mcPoint()
        field.sync()
        val sel = field.selection
        val touchRegion = if (!sel.collapsed) {
            val text = field.text
            text.substring(
                sel.min.coerceIn(0, text.length),
                sel.max.coerceIn(0, text.length),
            )
        } else {
            null
        }
        val ok = when (name) {
            MxCommands.MC_EDIT_LINES -> mc.editLines(point)
            MxCommands.MC_MARK_NEXT -> mc.markNext(point, touchRegion)
            MxCommands.MC_MARK_PREVIOUS -> mc.markPrevious(point, touchRegion)
            MxCommands.MC_MARK_ALL -> mc.markAll(point, touchRegion)
            MxCommands.MC_MARK_NEXT_LINES -> mc.markNextLines(point)
            MxCommands.MC_MARK_PREVIOUS_LINES -> mc.markPreviousLines(point)
            else -> return false
        }
        if (!ok) return false
        // edit-lines снимает mark — схлоп СИНХРОННО (находка 4); остальные
        // маркировки регион сохраняют (selectionRequest VM).
        if (name == MxCommands.MC_EDIT_LINES) {
            applyMcPoint(mc.state.value.masterPoint)
        }
        return true
    }

    /**
     * T-388 (S-066 FR-3): a tab that is ordinary input — outside a headline,
     * or any tab inside MC. It takes the path of a keystroke: ONE source
     * edit through the projection (T-387), fanned out at every cursor in MC.
     * An edit written into the field from outside is refused by the session
     * as a stale candidate, so this is the only way a command inserts text.
     */
    fun insertOrdinaryTab() {
        if (mcActiveNow()) {
            if (mc!!.insert("\t")) applyMcPoint(mc.state.value.masterPoint)
            return
        }
        val absolute = field.absoluteSelection
        val start = minOf(absolute.start, absolute.end)
        val end = maxOf(absolute.start, absolute.end)
        field.editSource(EditorBuffer.RangeEdit(start, end, "\t"), ProjectionSelection.point(start + 1))
    }

    /**
     * T-388 (S-066 FR-14, ADR-0027 §4): the mandatory order before any
     * visibility change of the projection — fold, sparse, narrow, widen.
     * Composing is committed first, MC is left next, only then does the
     * caller change the visibility: no hidden active MC target survives the
     * change, and the next live key after it is one visible edit.
     */
    fun beginVisibilityChange() {
        field.finishComposition()
        if (mcActiveNow()) mc?.toggleMode()
    }

    /**
     * T-388 (S-066 FR-3/FR-14): команды видимости редактора — `org-cycle`,
     * глобальный цикл, show/hide suball. Один диспетчер для клавиши Tab и
     * палитры; перед каждой сменой видимости действует обязательный порядок
     * [beginVisibilityChange].
     *
     * [fromKey] — клавиша Tab: её обычные биндинги сохраняются (таблица
     * выравнивается, строка вне заголовка получает таб, в mc-режиме таб
     * остаётся обычным вводом с fan-out — как до появления биндинга). Из
     * палитры команда — только видимость: вне заголовка сообщение, буфер
     * не меняется никогда (AC-1).
     */
    fun runOrgVisibilityCommand(id: String, fromKey: Boolean): Boolean {
        when (id) {
            MxCommands.ORG_CYCLE,
            MxCommands.ORG_GLOBAL_CYCLE,
            MxCommands.ORG_SHOW_SUBALL,
            MxCommands.OUTLINE_HIDE_SUBALL,
            -> Unit

            else -> return false
        }
        if (id == MxCommands.ORG_CYCLE && fromKey && mcActiveNow()) {
            field.finishComposition()
            // MC: an ordinary input character, exactly the pre-binding
            // behaviour — the session fans it out at every cursor.
            insertOrdinaryTab()
            return true
        }
        beginVisibilityChange()
        when (id) {
            MxCommands.ORG_CYCLE -> {
                val point = absoluteCursorOffset()
                if (fromKey) {
                    if (onTableTab(point)) return true
                    if (!onIsHeadlineLine(point)) {
                        // Outside a headline the tab is ordinary input.
                        insertOrdinaryTab()
                        return true
                    }
                } else if (!onIsHeadlineLine(point)) {
                    mxNoHeadline = true
                    return true
                }
                onOrgCycle(point)
            }

            MxCommands.ORG_GLOBAL_CYCLE -> onOrgGlobalCycle()
            MxCommands.ORG_SHOW_SUBALL -> onOrgShowSubAll()
            MxCommands.OUTLINE_HIDE_SUBALL -> onOrgHideSubAll()
        }
        return true
    }

    /**
     * T-388 (S-066 FR-4/FR-14): `org-narrow-to-subtree` / `C-x n s` — one
     * dispatcher for the key and the palette. The order of every visibility
     * change holds ([beginVisibilityChange]); without a headline under the
     * point only the message shows — composing and MC are left alone.
     */
    fun runOrgNarrowToSubtree() {
        if (onMxHeadingLine(absoluteCursorOffset()) == null) {
            mxNoHeadline = true
            return
        }
        beginVisibilityChange()
        if (!onMxNarrowToSubtree(absoluteCursorOffset())) mxNoHeadline = true
    }

    /**
     * T-388 (S-066 FR-5): `org-set-property` opens the key/value dialog on
     * the headline under the point; without a headline only the message shows.
     */
    fun openPropertyDialog() {
        val point = absoluteCursorOffset()
        if (onMxHeadingLine(point) == null) {
            mxNoHeadline = true
            return
        }
        propertyPoint = point
        propertyKey = ""
        propertyValue = ""
        propertyError = null
        propertyDialogOpen = true
    }

    /**
     * T-388 (S-066 FR-13): an explicit subtree command. It waits for the
     * parse of the current buffer version off the main thread (ADR-0027 §5);
     * a refusal is explained and changes nothing. The order of every
     * visibility change holds first: composing ends, MC is left.
     */
    fun runOrgSubtree(
        publishKill: Boolean = false,
        command: suspend OrgStructuralBinding.(Int) -> OrgSubtreeResult,
    ) {
        val binding = orgStructural
        beginVisibilityChange()
        if (binding == null) {
            mxNoHeadline = true
            return
        }
        val point = absoluteCursorOffset()
        linkScope.launch {
            val outcome = binding.command(point)
            if (outcome == OrgSubtreeResult.OK && publishKill) {
                // Keep the interprogram-paste rule of C-y consistent with M-w:
                // without this handoff a stale system clipboard would win over
                // the subtree that org-copy/org-cut just put into the ring.
                binding.killRingHead()?.let { clipboard.setText(AnnotatedString(it)) }
            }
            when (outcome) {
                OrgSubtreeResult.OK -> Unit
                OrgSubtreeResult.NO_HEADLINE -> mxNoHeadline = true
                OrgSubtreeResult.NO_SIBLING -> mxMessageRes = R.string.editor_org_no_sibling
                OrgSubtreeResult.STALE_PARSE -> mxMessageRes = R.string.editor_org_stale_parse
            }
        }
    }

    /**
     * T-388 (S-066 FR-6): `org-open-at-point` / `C-c C-o`. The link is
     * resolved from the live buffer off the main thread (the id lookup and
     * the headline parse never block the field); a target of this buffer is
     * an in-place jump through the same `jumpToLine` the find panel uses —
     * a target hidden by a fold or sparse is revealed, nothing is edited.
     */
    fun runOrgOpenAtPoint() {
        val binding = orgLink
        beginVisibilityChange()
        val point = absoluteCursorOffset()
        if (binding == null) {
            linkMessage = EditorLinkMessage(linkNone)
            return
        }
        linkScope.launch {
            when (val target = binding.resolve(point)) {
                is OrgOpenTarget.Local -> binding.jumpToLine(target.line)
                is OrgOpenTarget.File -> {
                    val open = binding.openFile
                    if (open != null) {
                        open(target.path, target.line)
                    } else {
                        linkMessage = EditorLinkMessage(linkNotFound)
                    }
                }

                OrgOpenTarget.NoLink -> linkMessage = EditorLinkMessage(linkNone)
                OrgOpenTarget.HeadingNotFound -> linkMessage = EditorLinkMessage(linkNotFound)
                OrgOpenTarget.IdNotFound -> linkMessage = EditorLinkMessage(linkIdNotFound)
                is OrgOpenTarget.External -> linkMessage = EditorLinkMessage(linkExternal, target.url)
                OrgOpenTarget.Invalid -> linkMessage = EditorLinkMessage(linkInvalid)
            }
        }
    }

    /** Высота viewport в строках для страничных команд (C-v/M-v) и M-x
     *  движений буфера (T-399): объявлена до диспетчера палитры. */
    fun viewportLines(): Int =
        if (lineHeightPx > 0f && scrollState.viewportSize > 0) {
            maxOf(1, (scrollState.viewportSize / lineHeightPx).toInt())
        } else {
            40
        }

    /**
     * Диспетчер M-x редактора (S-038 FR-E3/E4, T-235): FILE-команды буфера
     * выполняются сразу, строчные применяются к заголовку под курсором
     * (pending-режима «тапни строку» нет — FR-E6). Правки идут через VM одним
     * изменением буфера (dirty, один шаг undo, без форс-сейва); нет заголовка
     * → сообщение `editor_mx_no_headline`, буфер не меняется. Журнал:
     * `ui.mx.command` target=buffer (FR-E5), запрос палитры не логируется.
     */
    val runMxCommand: (MxCommand) -> Unit = { command ->
        field.sync()
        // S-050 FR-6: local commands are buffer commands; cross-screen
        // navigation, export and the shared file dialogs are file commands.
        val target = when (command.id) {
            MxCommands.ORG_AGENDA_LIST,
            MxCommands.ORG_CAPTURE,
            MxCommands.ORG_REFILE,
            MxCommands.ORG_VERSION_HISTORY,
            MxCommands.ORG_EXPORT,
            MxCommands.ORG_QUERY,
            MxCommands.ORG_CLOCKTABLE,
            MxCommands.PROJECT_REPLACE,
            MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
            -> "file"
            else -> "buffer"
        }
        AppLog.event(
            "ui.mx.command",
            attributes = mapOf("id" to command.id, "target" to target),
        )
        when (command.id) {
            MxCommands.SAVE_BUFFER -> onSave()
            MxCommands.UNDO -> onUndo()
            MxCommands.UNDO_REDO -> onRedo()
            // T-399: границы буфера через палитру — тот же путь, что клавишные
            // `M-<`/`M->` (run-once и в mc-режиме: whitelist fan-out их не
            // включает). Viewport для границ не участвует (point-min/max).
            MxCommands.BEGINNING_OF_BUFFER -> {
                val target = onEmacsMotion(
                    EmacsMotion.Command.BEGINNING_OF_BUFFER,
                    absoluteCursorOffset(),
                    viewportLines(),
                    "mx",
                )
                if (target != null) showSelection(ProjectionSelection.point(target))
            }
            MxCommands.END_OF_BUFFER -> {
                val target = onEmacsMotion(
                    EmacsMotion.Command.END_OF_BUFFER,
                    absoluteCursorOffset(),
                    viewportLines(),
                    "mx",
                )
                if (target != null) showSelection(ProjectionSelection.point(target))
            }
            // S-043 FR-5 (T-254): inplace-поиск буфера (панель editor-find).
            // T-256: панели взаимоисключающие — isearch останавливает replace.
            MxCommands.ISEARCH_FORWARD -> {
                onReplaceStop()
                onOpenFindPanel()
            }
            // S-044 FR-R1/FR-R3 (T-256): диалог «что/чем»; режим задаёт
            // команда (алиас replace-string ведёт сюда же, literal).
            MxCommands.QUERY_REPLACE -> {
                replaceRegexMode = false
                replaceError = null
                replaceDialogOpen = true
            }
            MxCommands.QUERY_REPLACE_REGEXP -> {
                replaceRegexMode = true
                replaceError = null
                replaceDialogOpen = true
            }
            // S-044 FR-R2/FR-R3 (T-257): проект-замена — общий диспетчер
            // (диалог ввода hoisted в AppRoot, сессия activity-scoped).
            MxCommands.PROJECT_REPLACE -> onProjectReplace?.invoke(false)
            MxCommands.PROJECT_QUERY_REPLACE_REGEXP -> onProjectReplace?.invoke(true)
            // S-045 FR-C2.1 (T-258): org-clocktable — общий диспетчер
            // (диалог scope/block hoisted в AppRoot).
            MxCommands.ORG_CLOCKTABLE -> onClocktable?.invoke()
            // FR-E4: нет сужения → no-op в VM, команда видна.
            // T-388 (S-066 FR-14): widen — тоже смена видимости: composing и MC
            // завершаются до неё (`C-x n w` идёт тем же путём).
            MxCommands.WIDEN -> {
                // Nothing to widen is a no-op for composing and MC as well.
                if (narrowing.window != null || narrowing.focusLost) beginVisibilityChange()
                onShowWholeFile()
            }
            // T-388 (S-066 FR-3): cycle/global cycle/show/hide работают
            // как visibility проекции; буфер, dirty и undo не меняются.
            MxCommands.ORG_CYCLE,
            MxCommands.ORG_GLOBAL_CYCLE,
            MxCommands.ORG_SHOW_SUBALL,
            MxCommands.OUTLINE_HIDE_SUBALL,
            -> runOrgVisibilityCommand(command.id, fromKey = false)
            // T-388 (S-066 FR-6): ссылка под курсором — тот же диспетчер, что C-c C-o.
            MxCommands.ORG_OPEN_AT_POINT -> runOrgOpenAtPoint()
            // T-388 (S-066 FR-4): sparse tree runs in the editor projection.
            MxCommands.ORG_MATCH_SPARSE_TREE -> {
                beginVisibilityChange()
                sparseDialogOpen = true
            }
            // T-388 (S-016): Emacs reads the mirror, so a dirty live buffer
            // must be saved first rather than mixed with a stale engine answer.
            MxCommands.ORG_QUERY -> {
                if (buffer.isDirty) {
                    mxMessageRes = R.string.editor_mx_save_first
                } else {
                    beginVisibilityChange()
                    orgQueryDialogOpen = true
                }
            }
            // S-048 FR-1b (T-279): режим обрезки длинных строк — флип
            // настройки (запись в DataStore делает AppRoot); текст не меняется.
            MxCommands.TOGGLE_TRUNCATE_LINES -> onToggleTruncateLines()
            // S-043 FR-12 (T-255): активный timestamp сегодня в позицию курсора
            // (один шаг undo через VM.mxInsertText); день недели EN как org.
            MxCommands.ORG_TIME_STAMP ->
                onMxInsertText(absoluteCursorOffset(), OrgTimestamp.active(LocalDate.now()))
            // S-041 FR-M2 (ред. M54, T-240): occur — regex-диалог T-239;
            // list-buffers — левая панель (null на широком экране — no-op);
            // switch-to-buffer — sheet буферов; kill-buffer — kill текущего
            // буфера (диалог T-238, если dirty). Журнал target=buffer (FR-E5).
            MxCommands.OCCUR -> onOccur?.invoke()
            MxCommands.LIST_BUFFERS -> onOpenDrawer?.invoke()
            MxCommands.SWITCH_TO_BUFFER -> onSwitchToBuffer?.invoke()
            MxCommands.KILL_BUFFER -> onKillBuffer?.invoke()
            // S-059 FR-2/FR-4/FR-5/FR-6 (T-314): запасной вход — те же
            // команды, что клавишами C-SPC/M-w/C-y/M-y.
            // S-064 FR-7 (T-364): в mc-режиме — fan-out семантика.
            MxCommands.SET_MARK_COMMAND -> {
                if (mcActive) {
                    if (mc!!.setMark()) applyMcPoint(mc.state.value.masterPoint)
                } else {
                    val point = absoluteCursorOffset()
                    if (onSetMark(point)) {
                        showSelection(ProjectionSelection.point(point))
                    }
                }
            }
            MxCommands.KILL_RING_SAVE -> {
                if (mcActive) {
                    val copied = mc!!.killRingSave()
                    if (copied == null) {
                        noMarkBanner = true
                    } else {
                        clipboard.setText(AnnotatedString(copied))
                        applyMcPoint(mc.state.value.masterPoint)
                    }
                } else {
                    val (start, end) = canonicalRegion()
                    val copied = onKillRingSave(start, end)
                    if (copied == null) {
                        noMarkBanner = true
                    } else {
                        clipboard.setText(AnnotatedString(copied))
                        val point = minOf(start, end) + copied.length
                        showSelection(ProjectionSelection.point(point))
                    }
                }
            }
            MxCommands.YANK -> if (mcActive) {
                if (mc!!.yank(clipboard.getText()?.text) != null) {
                    applyMcPoint(mc.state.value.masterPoint)
                }
            } else {
                onYank(
                    absoluteCursorOffset(),
                    // T-324: Emacs interprogram-paste — системный буфер входит в
                    // kill-ring, если не равен голове.
                    clipboard.getText()?.text,
                )?.let { applyInsertedRegion(it) }
            }
            MxCommands.YANK_POP -> if (mcActive) {
                if (mc!!.yankPop() != null) {
                    applyMcPoint(mc.state.value.masterPoint)
                }
            } else {
                onYankPop()?.let { applyInsertedRegion(it) }
            }
            // S-064 FR-8 (T-363/T-364): multiple-cursors в палитре — те же
            // диспетчеры, что клавишами (паритет keymap↔registry↔dispatcher).
            MxCommands.MC_EDIT_LINES,
            MxCommands.MC_MARK_NEXT,
            MxCommands.MC_MARK_PREVIOUS,
            MxCommands.MC_MARK_ALL,
            MxCommands.MC_MARK_NEXT_LINES,
            MxCommands.MC_MARK_PREVIOUS_LINES,
            -> runMcMarking(command.id)
            MxCommands.MC_KEYBOARD_QUIT -> {
                if (mcActive && mc!!.keyboardQuit()) {
                    applyMcPoint(mc.state.value.masterPoint)
                }
            }
            MxCommands.MC_MODE -> {
                mc?.toggleMode()
            }
            MxCommands.ORG_TODO ->
                if (!onMxCycleTodo(absoluteCursorOffset())) mxNoHeadline = true
            // T-236 (S-009 §18 FR-ID7): UUID только при отсутствии :ID:;
            // существующий не перезаписывается, буфер не меняется.
            MxCommands.ORG_ID_GET_CREATE -> {
                when (onMxCreateId(absoluteCursorOffset())) {
                    MxCreateIdResult.CREATED -> Unit
                    MxCreateIdResult.EXISTS -> {
                        mxNoHeadline = false
                        mxIdExists = true
                    }
                    MxCreateIdResult.NO_HEADLINE -> {
                        mxIdExists = false
                        mxNoHeadline = true
                    }
                }
            }
            MxCommands.ORG_SCHEDULE, MxCommands.ORG_DEADLINE -> {
                val type = if (command.id == MxCommands.ORG_SCHEDULE) {
                    PlanningDate.Type.SCHEDULED
                } else {
                    PlanningDate.Type.DEADLINE
                }
                val line = onMxHeadingLine(absoluteCursorOffset())
                if (line == null) {
                    mxNoHeadline = true
                } else {
                    // FR-P4-паттерн: начальная дата — существующая этого типа
                    // или сегодня; «Убрать дату» только при наличии записи.
                    val existing = onMxPlanningDate(line, type)
                    mxPlanning = MxPlanningTarget(
                        headlineLine = line,
                        type = type,
                        initialDate = existing ?: LocalDate.now(),
                        removable = existing != null,
                    )
                }
            }
            // S-050 FR-2: local commands over the live buffer.
            // T-388 (S-066 FR-4/FR-14): `C-x n s` — тот же диспетчер, что M-x.
            MxCommands.ORG_NARROW_TO_SUBTREE -> runOrgNarrowToSubtree()
            MxCommands.ORG_CLOCK_IN ->
                mxMessageRes = when (onMxClockIn(absoluteCursorOffset())) {
                    MxClockResult.OK -> null
                    MxClockResult.NO_HEADLINE -> R.string.editor_mx_no_headline
                    MxClockResult.ALREADY -> R.string.clock_error_already
                    MxClockResult.MALFORMED -> R.string.clock_error_malformed
                    MxClockResult.NO_ACTIVE -> R.string.clock_error_no_active
                }
            MxCommands.ORG_CLOCK_OUT ->
                mxMessageRes = when (onMxClockOut()) {
                    MxClockResult.OK -> null
                    MxClockResult.NO_ACTIVE -> R.string.clock_error_no_active
                    MxClockResult.MALFORMED -> R.string.clock_error_malformed
                    MxClockResult.NO_HEADLINE -> R.string.editor_mx_no_headline
                    MxClockResult.ALREADY -> R.string.clock_error_already
                }
            // S-050 FR-3: cross-screen commands are clean-buffer only.
            MxCommands.ORG_AGENDA_LIST ->
                if (buffer.isDirty) {
                    mxMessageRes = R.string.editor_mx_save_first
                } else {
                    onOpenAgenda?.invoke()
                }
            MxCommands.ORG_CAPTURE ->
                if (buffer.isDirty) {
                    mxMessageRes = R.string.editor_mx_save_first
                } else {
                    onOpenCapture?.invoke()
                }
            MxCommands.ORG_VERSION_HISTORY ->
                if (buffer.isDirty) {
                    mxMessageRes = R.string.editor_mx_save_first
                } else {
                    onOpenVersions?.invoke()
                }
            MxCommands.ORG_EXPORT ->
                if (buffer.isDirty) {
                    mxMessageRes = R.string.editor_mx_save_first
                } else {
                    onExport?.invoke()
                }
            // S-050 FR-3: refile keeps its cross-file semantics (clean buffer).
            MxCommands.ORG_REFILE -> {
                val line = onMxHeadingLine(absoluteCursorOffset())
                when {
                    line == null -> mxNoHeadline = true
                    buffer.isDirty -> mxMessageRes = R.string.editor_mx_save_first
                    else -> onRefile?.invoke(line)
                }
            }
            // T-388 (S-066 FR-5): the property drawer is edited in the LIVE
            // buffer — dirty is allowed, one undo step, no save.
            MxCommands.ORG_SET_PROPERTY -> openPropertyDialog()
            // T-388 (S-066 FR-13): the explicit subtree commands.
            MxCommands.ORG_CUT_SUBTREE -> runOrgSubtree(publishKill = true) { cut(it) }
            MxCommands.ORG_COPY_SUBTREE -> runOrgSubtree(publishKill = true) { copy(it) }
            // Up is the sibling before (`up = true` of the binding), down — the one after.
            MxCommands.ORG_MOVE_SUBTREE_UP -> runOrgSubtree { move(it, true) }
            MxCommands.ORG_MOVE_SUBTREE_DOWN -> runOrgSubtree { move(it, false) }
        }
    }

    /**
     * External synchronisation of the field — the buffer or the window changed
     * outside it (undo, M-x, a window shift) or the owner published a
     * selection — plus the counter-scroll correction, in one place so the
     * composing guard can defer both together. T-387: the adapter brings the
     * field to the owner's ranges and shows the selection; its session keeps
     * the canonical selection through the shift.
     *
     * `field.composition != null` means the IME is composing; in windowed mode
     * external work is parked in [pendingWindowSync] and applied when the
     * composition commits. The user's own keystrokes are never deferred: the
     * field keeps them and its adapter applies them at the next observation.
     * Below the threshold there is no guard (whole-file path untouched).
     */
    val fieldComposing = field.composition != null
    val fieldSelection = field.selection
    LaunchedEffect(
        buffer,
        windowState,
        narrowing,
        selectionRequest,
        foldingVersion,
        lineHeightPx,
        fieldComposing,
    ) {
        if (!windowed) {
            // Whole-file / narrowed path: `selectionRequest` is honoured here as
            // well (S-033 FR-B3, T-183). Before the table operations the request
            // was only ever published in windowed mode; a whole-file `Tab` on a
            // table must move the cursor too.
            val newRequest = selectionRequest?.takeIf { it.token != appliedSelectionToken }
            if (newRequest != null) appliedSelectionToken = newRequest.token
            caretFollowSuspended = false
            field.syncVm(newRequest?.let { ProjectionSelection(it.start, it.end) })
            lastWindowStartLine = Int.MIN_VALUE
            pendingWindowSync = false
            // T-376: scroll-report state belongs to the windowed path only.
            scrollShiftPending = false
            scrollAwaitingAck = false
            pendingScrollAnchor = null
            // T-389 (Maestro flow 104): a NEW whole-file request must arm the
            // caret net — the focused field's own bring-into-view is not
            // guaranteed (a traversal bar tap owns the focus, a busy frame
            // loses the race), and the viewport then rests at the top far
            // from the caret. The net is a no-op when the caret is visible.
            pendingCaretVisible = newRequest != null
            settleScroll()
            return@LaunchedEffect
        }

        val composing = fieldComposing
        val startLine = editWindow.startLine
        val previousStart = lastWindowStartLine
        val windowShifted = previousStart != Int.MIN_VALUE && startLine != previousStart
        val newRequest = selectionRequest?.takeIf { it.token != appliedSelectionToken }
        val requestIsNew = newRequest != null
        val textDiffers = field.visibleRanges != fieldHost.visibleRanges
        val hasExternalWork = textDiffers || requestIsNew || windowShifted || pendingWindowSync

        if (!shouldApplyWindowedSync(composing, hasExternalWork)) {
            if (composing) {
                // Defer: do not touch the field (composing lives there) and do
                // not move the scroll offset yet.
                pendingWindowSync = pendingWindowSync || hasExternalWork
                return@LaunchedEffect
            }
            // Nothing external to apply; keep the shift marker in sync.
            lastWindowStartLine = startLine
            // T-376: a no-op scroll report must not leak its marker into a
            // later cursor-driven shift.
            scrollShiftPending = false
            scrollAwaitingAck = false
            return@LaunchedEffect
        }

        pendingWindowSync = false
        // T-376: scroll-driven shift = a pending report AND no new external
        // selection request (cursor jumps keep the legacy counter-scroll and
        // let bring-into-view place the cursor).
        val scrollDrivenShift = scrollShiftPending && windowShifted && !requestIsNew
        scrollShiftPending = false
        scrollAwaitingAck = false
        val oldFieldText = field.text
        val oldProjection = field.projectionSnapshot
        val oldSourceBuffer = buffer
        val oldSourceEditCount = fieldHost.editCount
        if (newRequest != null) appliedSelectionToken = newRequest.token
        // The caret matters again unless the viewport itself asked for the
        // shift: then the field must not follow it (it is away from the
        // viewport by definition of a scroll).
        caretFollowSuspended = scrollDrivenShift

        if (previousStart != Int.MIN_VALUE && previousStart != startLine) {
            val delta = startLine - previousStart
            // Capture the anchor from the OLD projection BEFORE syncVm replaces
            // it. Source delta is only a direction: it is not a visible-line
            // count once folding/sparse runs intervene (T-398 C-3).
            val oldLayout = layout?.takeIf {
                it.layoutInput.text.text == oldFieldText && it.lineCount > 0
            }
            var anchor: ScrollAnchor? = null
            var oldAnchorLocal: Int? = null
            var oldStarts: IntArray? = null
            // T-376 dogfood (C-v «прыгает и обратно возвращается»): the exact
            // old-layout counter-scroll applies to CURSOR-driven shifts too —
            // the average-lineHeight estimate under-subtracts wrapped lines,
            // the viewport lands too deep and caret-into-view pulls it back.
            if (oldLayout != null && lineHeightPx > 0f) {
                val yOld = scrollState.value.toFloat().coerceAtLeast(0f)
                val visual = visualLineAt(oldLayout, yOld)
                val anchorOffset = oldLayout.getLineStart(visual)
                val starts = lineStartsCache.of(oldFieldText)
                val local = logicalLineOfOffset(starts, anchorOffset)
                oldStarts = starts
                oldAnchorLocal = local
                if (oldProjection.editCount == oldSourceEditCount) {
                    sourceLineAtVisibleLine(oldProjection, starts, local, oldSourceBuffer::lineOfOffset)
                        ?.let { absoluteLine ->
                            anchor = ScrollAnchor(
                                absoluteLine = absoluteLine,
                                sourceBuffer = oldSourceBuffer,
                                sourceEditCount = oldSourceEditCount,
                                fractionPx = yOld - oldLayout.getLineTop(visual),
                                estimatedTargetPx = 0,
                            )
                        }
                }
            }

            field.syncVm(newRequest?.let { ProjectionSelection(it.start, it.end) })

            val newStarts = lineStartsCache.of(field.text)
            val newProjection = field.projectionSnapshot
            val newAnchorLocal = anchor?.takeIf { current ->
                current.sourceBuffer === buffer &&
                    current.sourceEditCount == fieldHost.editCount &&
                    newProjection.editCount == current.sourceEditCount
            }?.let { current ->
                visibleLineAtSourceLine(
                    newProjection,
                    lineStartOffset(current.sourceBuffer, current.absoluteLine),
                    newStarts,
                )
            }
            var exactTargetPx: Int? = null
            if (delta > 0 && oldLayout != null && oldAnchorLocal != null &&
                newAnchorLocal != null && oldStarts != null
            ) {
                val removed = oldAnchorLocal - newAnchorLocal
                if (removed in 0 until oldStarts.size) {
                    val cut = oldStarts[removed]
                    val dropPx = if (cut >= oldFieldText.length) {
                        oldLayout.getLineBottom(oldLayout.lineCount - 1)
                    } else {
                        oldLayout.getLineTop(oldLayout.getLineForOffset(cut))
                    }
                    exactTargetPx = (scrollState.value - dropPx).roundToInt()
                        .coerceIn(0, maxOf(0, scrollState.maxValue))
                }
            }
            val estimatedTargetPx = when {
                anchor != null && oldAnchorLocal != null && newAnchorLocal != null ->
                    (scrollState.value - (newAnchorLocal - oldAnchorLocal) * lineHeightPx).roundToInt()
                // An exhausted giant-fold field jumps to the next visible run.
                // A cursor-driven jump is placed by bring-into-view instead.
                scrollDrivenShift -> 0
                else -> scrollState.value
            }
            val targetPx = (exactTargetPx ?: estimatedTargetPx)
                .coerceIn(0, maxOf(0, scrollState.maxValue))
            if (targetPx != scrollState.value) {
                // Relative delta: the single executor applies it after any
                // earlier queued scroll, so concurrent shifts compose.
                scrollCommands.trySend(ScrollCommand.By(targetPx - scrollState.value))
            }
            // Upshifts prepend lines whose heights the old layout cannot know:
            // the anchor refines the estimate when the NEW layout arrives.
            pendingScrollAnchor = if (newAnchorLocal == null) {
                null
            } else {
                anchor.copy(estimatedTargetPx = targetPx)
            }
        } else {
            field.syncVm(newRequest?.let { ProjectionSelection(it.start, it.end) })
        }
        lastWindowStartLine = startLine
        // T-376: the (window, text, scroll) pair is consistent again — stale
        // collector samples are discarded, new reports may flow. The settled
        // scroll offset is the new rest: only a REAL scroll away from it is
        // reported (a freshly opened window rests at scroll 0 = window top).
        settleScroll()
        scrollReportEpoch++
        // Caret into view after an external selection request or a user edit
        // (m-3; the edit's window adoption shifts with textDiffers and NO
        // scroll marker). A pure scroll-driven shift keeps the viewport where
        // the user scrolled (textDiffers is true on EVERY window rewrite).
        pendingCaretVisible = pendingCaretVisible || requestIsNew ||
            (windowShifted && !scrollDrivenShift) || (textDiffers && !scrollDrivenShift)
    }

    // T-376: residual counter-scroll correction once the NEW layout arrives.
    // An upshift prepends lines whose real heights (wrapping) the old layout
    // cannot know; the anchor's exact position refines the average estimate.
    // The correction is a DELTA over the estimate, so scrolling that happened
    // between the shift and the layout is preserved. Cursor-driven shifts
    // never set the anchor (bring-into-view owns their final position); an
    // anchor that left the window is dropped.
    LaunchedEffect(pendingScrollAnchor, layout, fieldText, windowed) {
        val anchor = pendingScrollAnchor ?: return@LaunchedEffect
        if (!windowed) {
            pendingScrollAnchor = null
            return@LaunchedEffect
        }
        val tl = layout ?: return@LaunchedEffect
        if (tl.lineCount == 0 || tl.layoutInput.text.text != field.text) {
            // Frame race (T-335 pattern): wait for the layout of the NEW text.
            return@LaunchedEffect
        }
        val currentText = field.text
        val starts = lineStartsCache.of(currentText)
        val currentProjection = field.projectionSnapshot
        val localLine = if (anchor.sourceBuffer === buffer &&
            anchor.sourceEditCount == fieldHost.editCount &&
            currentProjection.editCount == anchor.sourceEditCount
        ) {
            visibleLineAtSourceLine(
                currentProjection,
                lineStartOffset(anchor.sourceBuffer, anchor.absoluteLine),
                starts,
            )
        } else {
            null
        }
        if (localLine == null || localLine >= starts.size - 1 ||
            starts[localLine] > currentText.length
        ) {
            // The anchor line left the window (a cursor jump superseded the
            // scroll shift) — nothing to preserve.
            pendingScrollAnchor = null
            return@LaunchedEffect
        }
        val visual = tl.getLineForOffset(starts[localLine])
        val exactPx = (tl.getLineTop(visual) + anchor.fractionPx)
            .roundToInt().coerceIn(0, maxOf(0, scrollState.maxValue))
        val correction = exactPx - anchor.estimatedTargetPx
        pendingScrollAnchor = null
        if (correction != 0) {
            scrollCommands.trySend(ScrollCommand.By(correction))
        }
        scrollRestPx = scrollState.value + correction
        scrollRestSelection = field.selection
    }

    // T-376 (m-3 ревью): minimal caret bring-into-view once the NEW layout
    // arrives after typing / an external selection request. Compose's own
    // bring-into-view does not reliably fire across window rewrites; without
    // this a keystroke at a clamped caret (window scrolled away from the
    // cursor) landed off-screen. Minimal scroll: only when the caret line is
    // outside the viewport; never runs for pure scroll-driven shifts. T-387:
    // the field itself follows the caret in the same layout; this stays as the
    // net for the cases it does not cover — an unfocused field, a caret the
    // field was told not to follow — and is a no-op when the caret is visible.
    // T-389 (flow 104): whole-file selection requests need the net exactly as
    // windowed ones — the focused field's own follow is not guaranteed either.
    LaunchedEffect(pendingCaretVisible, layout, fieldText, fieldSelection, windowed) {
        if (!pendingCaretVisible) return@LaunchedEffect
        val tl = layout ?: return@LaunchedEffect
        if (tl.lineCount == 0 || tl.layoutInput.text.text != field.text) {
            // The layout of the NEW text is not published yet: wait for it.
            return@LaunchedEffect
        }
        pendingCaretVisible = false
        val offset = fieldSelection.start.coerceIn(0, fieldText.length)
        val target = caretScrollTarget(offset)
        if (target != scrollState.value) {
            scrollCommands.trySend(ScrollCommand.CaretIntoView(offset))
        } else if (pendingScrollAnchor == null && scrollCommands.isEmpty) {
            settleScroll()
        }
    }

    // Публикует canonical source-строку под курсором для `%p` (T-317/T-398):
    // projection gaps не искажают её, весь документ не сериализуется.
    LaunchedEffect(fieldSelection, fieldText) {
        // The adapter owns the canonical source point and its joint affinity;
        // visible line arithmetic is invalid after a fold/sparse gap.
        if (field.projectionSnapshot.editCount == fieldHost.editCount) {
            onCursorLineChanged(buffer.lineOfOffset(field.absoluteSelection.end))
        }
    }
    LaunchedEffect(selectionRequest) {
        // Внешний запрос выборки (загрузка, undo/redo, M-x) — курсор мог
        // переехать без события поля; строка статуса следует за ним.
        val request = selectionRequest ?: return@LaunchedEffect
        onCursorLineChanged(EditorStatus.lineOfOffset(buffer, request.start))
    }

    // S-048 FR-4 (T-280): при truncate-lines курсор остаётся видимым по
    // горизонтали — минимальный сдвиг по готовому TextLayoutResult (без новых
    // layout-проходов; при OFF механика неактивна). Источник позиции — тот же
    // `layout`, что рисует курсор-блок; срабатывает на ввод/перемещения/прыжки
    // selectionRequest и на measure (maxValue), идемпотентно.
    LaunchedEffect(
        truncateLinesEnabled,
        fieldSelection,
        fieldText,
        layout,
        hScrollState.maxValue,
    ) {
        if (!truncateLinesEnabled) return@LaunchedEffect
        val textLayout = layout ?: return@LaunchedEffect
        val viewport = hScrollState.viewportSize
        if (viewport <= 0) return@LaunchedEffect
        if (fieldText.isEmpty()) {
            if (hScrollState.value != 0) hScrollState.scrollTo(0)
            return@LaunchedEffect
        }
        val offset = fieldSelection.start.coerceIn(0, fieldText.length)
        // T-335: кадр-гонка нового текста/старого layout'а — пропустить;
        // эффект перезапустится по ключу `layout` с готовым проходом.
        if (!layoutCoversOffset(textLayout, offset)) return@LaunchedEffect
        val x = textLayout
            .getHorizontalPosition(offset, usePrimaryDirection = true)
            .roundToInt()
        val current = hScrollState.value
        val target = when {
            x < current -> x
            x > current + viewport - horizontalCursorMargin ->
                x - viewport + horizontalCursorMargin
            else -> return@LaunchedEffect
        }
        hScrollState.scrollTo(target.coerceIn(0, maxOf(0, hScrollState.maxValue)))
    }

    // ------------------------------------------------------------------
    // Emacs-клавиши редактора (S-047, T-268): аппаратные
    // Ctrl/Alt(Meta)+клавиша (FR-3). Motion-команды исполняет VM в
    // document-координатах (T-267); C-s/C-r ведут в существующую панель
    // поиска (S-043 FR-5), C-g отменяет активную операцию.
    // ------------------------------------------------------------------

    /**
     * T-393, круг 3 (dogfood: «половина символов при быстрой печати
     * пропадает»): клавиша печати аппаратной клавиатуры, которую экран
     * отпускает в поле, — счётчик журнала (`keys` в `perf.editor.keystroke`).
     * Вместе с числом команд поля он отличает символы, потерянные до поля
     * (IME, система), от потерянных внутри редактора. Счётчик адаптера —
     * `field.noteHardwareKey()`.
     */
    fun countTypingKey(native: android.view.KeyEvent) {
        if (!editorFieldFocused) return
        // С Ctrl/Alt/Meta клавиша — аккорд, поле её символ не вставляет.
        if (native.isCtrlPressed || native.isAltPressed || native.isMetaPressed) return
        if (native.keyCode != android.view.KeyEvent.KEYCODE_SPACE &&
            native.keyCode != android.view.KeyEvent.KEYCODE_ENTER &&
            native.keyCode != android.view.KeyEvent.KEYCODE_DEL &&
            native.keyCode != android.view.KeyEvent.KEYCODE_FORWARD_DEL &&
            native.unicodeChar == 0
        ) {
            return
        }
        field.noteHardwareKey()
    }

    /** › панели поиска / C-s (S-047 FR-1): следующий матч, циклически. */
    fun findNext() {
        if (findMatches.isNotEmpty()) {
            currentIndex = (currentIndex + 1) % findMatches.size
            // Запрос НЕ логируется (приватность, паттерн S-037 FR-S6).
            AppLog.event(
                "ui.editor.find_next",
                attributes = mapOf("matches" to findMatches.size.toString()),
            )
        }
    }

    /** ‹ панели поиска / C-r (S-047 FR-1): предыдущий матч, циклически. */
    fun findPrev() {
        if (findMatches.isNotEmpty()) {
            currentIndex = (currentIndex - 1 + findMatches.size) % findMatches.size
            AppLog.event(
                "ui.editor.find_prev",
                attributes = mapOf("matches" to findMatches.size.toString()),
            )
        }
    }

    /**
     * Диспетчер команд Keymap (S-047 FR-1; S-060 T-330 — вход по ИМЕНИ
     * команды, биндинги — режим EDITOR, имена = прежние журнальные logName
     * `EmacsKey`, mark/kill-ring — реестр M-x). Motion — в VM; isearch —
     * панель поиска (открыть / листать); C-g — стоп обхода replace →
     * закрыть панель поиска → снять mark (порядок отмены). `true` —
     * команда исполнена (клавиша потреблена).
     */
    fun runEditorCommand(name: String, source: String): Boolean {
        // T-387: a command reads the point and the buffer after the field has
        // caught up — its adapter applies what the IME or the semantics changed.
        field.sync()
        val motion = motionFor(name)
        // S-064 FR-7 (T-364): fan-out движения whitelist'а — от point VM
        // (находка 3 спайка T-361), логические строки ядра; визуальный путь
        // C-n/C-p ниже — только вне mc. `M-<`/`M->` — run-once (M-2 ревью):
        // fan-out схлопнул бы курсоры в offset 0. Журнал пишет VM (publishPoint).
        if (mcActiveNow() && motion != null && motion in MultiCursorState.FANOUT_MOTIONS) {
            val target = mc!!.move(motion, viewportLines(), source) ?: return false
            visualGoalColumn = null
            applyMcPoint(target)
            return true
        }
        if (motion != null) {
            // T-273 (ред. OQ-S047-3): C-n/C-p шагают по ЭКРАННЫМ (визуальным)
            // строкам текущего окна — паритет Emacs visual-line-mode; на
            // границе окна — логическая строка через VM (сдвиг окна).
            if (motion == EmacsMotion.Command.NEXT_LINE ||
                motion == EmacsMotion.Command.PREVIOUS_LINE
            ) {
                val textLayout = layout
                val text = field.text
                if (textLayout != null && textLayout.lineCount > 0 && text.isNotEmpty()) {
                    // T-371: якорь — сторона КУРСОРА региона (не selection.start,
                    // который с mark равен mark): иначе C-n/C-p не идут дальше
                    // первого шага в режиме выделения.
                    // T-388: the caret goes through the runs the field shows —
                    // a fold or sparse joint is not an offset of one window.
                    val caret = absoluteCursorOffset()
                    val local = field.visibleOffset(caret) ?: return false
                    // Compose (ui-text, MultiParagraph) относит offset
                    // символа `\n` к строке, которую он завершает; курсор в
                    // конце непустой строки L стоит на её `\n`, и probe
                    // `local − 1` даёт последний видимый символ L — иначе
                    // C-n перепрыгивает строку L+1 (dogfood-симптом «несколько
                    // строк за нажатие», T-273).
                    // ИСКЛЮЧЕНИЕ (ретест владельца, T-334): курсор на ПУСТОЙ
                    // строке стоит на её СОБСТВЕННОМ `\n` (предыдущий символ —
                    // разделитель либо начало текста); сдвиг probe назад
                    // относил его к предыдущей строке, цель C-n вычислялась
                    // в ту же пустую строку — нажатие становилось no-op
                    // («с пустой строки C-n не идёт вниз», репро
                    // emacsHardware_ctrlN_ctrlP_stepThroughEmptyLines).
                    val probe = when {
                        local < text.length && text[local] == '\n' &&
                            (local == 0 || text[local - 1] == '\n') -> local
                        local < text.length && text[local] == '\n' -> local - 1
                        else -> local.coerceAtMost(text.length - 1)
                    }
                    // T-335: кадр-гонка нового текста/старого layout'а —
                    // кламп к геометрии СТАРОГО прохода (getLineForOffset
                    // бросает за границами); следующий кадр согласован.
                    val layoutProbe = probe.coerceIn(
                        0,
                        maxOf(0, textLayout.layoutInput.text.text.length - 1),
                    )
                    val vl = textLayout.getLineForOffset(layoutProbe)
                    val tv = vl + if (motion == EmacsMotion.Command.NEXT_LINE) 1 else -1
                    if (tv in 0 until textLayout.lineCount) {
                        val goal = visualGoalColumn ?: (local - textLayout.getLineStart(vl))
                        val start = textLayout.getLineStart(tv)
                        // getLineEnd(false) включает разделитель строки: у
                        // пустой строки «длина» была бы 1 и goal прижимался
                        // к символу ЗА ней (прыжок через строку, T-273).
                        var end = textLayout.getLineEnd(tv, visibleEnd = false)
                        if (end > start && text[end - 1] == '\n') end--
                        val targetLocal = (start + minOf(goal, end - start))
                            .coerceIn(0, text.length)
                        visualGoalColumn = goal
                        // T-388: the target line is a line of the field; its absolute
                        // offset comes from the projection, never from an origin.
                        val target = field.absoluteOffset(targetLocal) ?: return false
                        val moved = onEmacsPointTo(caret, target, source, name) ?: return false
                        showSelection(ProjectionSelection.point(moved))
                        return true
                    }
                }
                visualGoalColumn = null
            } else {
                visualGoalColumn = null
            }
            val target = onEmacsMotion(motion, absoluteCursorOffset(), viewportLines(), source)
                ?: return false
            // T-272: selection СИНХРОННО — асинхронный selectionRequest
            // проигрывает гонку IME-эхо после commitText. Оконный сдвиг окна
            // VM публикует отдельно, синк-эффект перестроит текст консистентно.
            showSelection(ProjectionSelection.point(target))
            return true
        }
        visualGoalColumn = null
        when (name) {
            // S-064 FR-1/FR-8 (T-364): маркирующие команды — вход/расширение
            // mc (общий путь клавиши и M-x — runMcMarking). Журнал — общий
            // хвост диспетчера (FR-8).
            MxCommands.MC_EDIT_LINES,
            MxCommands.MC_MARK_NEXT,
            MxCommands.MC_MARK_PREVIOUS,
            MxCommands.MC_MARK_ALL,
            MxCommands.MC_MARK_NEXT_LINES,
            MxCommands.MC_MARK_PREVIOUS_LINES,
            -> {
                if (!runMcMarking(name)) return false
            }
            // S-064 FR-3/FR-6: двухступенчатый C-g и RET-выход режима MC.
            MxCommands.MC_KEYBOARD_QUIT -> {
                if (!mcActiveNow() || !mc!!.keyboardQuit()) return false
                applyMcPoint(mc.state.value.masterPoint)
            }
            MxCommands.MC_MODE -> {
                if (mc == null) return false
                mc.toggleMode()
            }
            // S-064 FR-3: DEL/C-d/C-j режима MC — fan-out удаления/newline.
            EDITOR_CMD_DELETE_BACKWARD -> {
                if (!mcActiveNow() || !mc!!.deleteBackward()) return false
                applyMcPoint(mc.state.value.masterPoint)
            }
            EDITOR_CMD_DELETE_CHAR -> {
                if (!mcActiveNow() || !mc!!.deleteForward()) return false
                applyMcPoint(mc.state.value.masterPoint)
            }
            EDITOR_CMD_NEWLINE -> {
                if (!mcActiveNow() || !mc!!.newline()) return false
                applyMcPoint(mc.state.value.masterPoint)
            }
            Keymaps.CMD_ISEARCH_FORWARD -> when {
                !findOpen -> {
                    onReplaceStop()
                    onOpenFindPanel()
                }
                findMatches.isNotEmpty() -> findNext()
                // Панель открыта, запрос пуст: листать нечего (no-op).
            }
            Keymaps.CMD_ISEARCH_BACKWARD -> when {
                !findOpen -> {
                    onReplaceStop()
                    onOpenFindPanel()
                }
                findMatches.isNotEmpty() -> findPrev()
            }
            EDITOR_CMD_RECENTER -> {
                // S-057 FR-6/§8: открытая панель поиска/замены владеет
                // клавиатурой — C-l инертен, даже если фокус ещё в поле
                // редактора (D-2 ревью S-057).
                if (findOpen || replaceSession != null) return false
                // S-057 (T-309): визуальная строка под point (паритет C-n/C-p).
                val textLayout = layout
                // N4-1 (ревью круга 4): паритет с C-n/C-p — пустой/stale layout
                // (lineCount == 0) не должен дойти до getLineTop(0).
                if (textLayout == null || textLayout.lineCount == 0 ||
                    field.text.isEmpty() || scrollState.viewportSize <= 0
                ) {
                    return false
                }
                val local = field.selection.start.coerceIn(0, field.text.length)
                // T-334 (тот же случай, что в визуальном шаге выше): курсор на
                // ПУСТОЙ строке стоит на её собственном `\n` — probe без
                // сдвига; иначе C-l центрирует предыдущую строку.
                val probe = when {
                    local < field.text.length && field.text[local] == '\n' &&
                        (local == 0 || field.text[local - 1] == '\n') -> local
                    local < field.text.length && field.text[local] == '\n' -> local - 1
                    else -> local.coerceAtMost(field.text.length - 1)
                }
                if (probe < 0) return false
                // T-335: кадр-гонка нового текста/старого layout'а — кламп
                // к геометрии СТАРОГО прохода (как в визуальном шаге выше).
                val layoutProbe = probe.coerceIn(
                    0,
                    maxOf(0, textLayout.layoutInput.text.text.length - 1),
                )
                val line = textLayout.getLineForOffset(layoutProbe)
                // Строки `TextLayout` и скролл поля — в одних координатах
                // (отступы `decorator` статичны и в них не входят, T-387):
                // «верх/центр/низ» — позиции видимой области поля.
                val target = Recenter.editorScrollOffset(
                    position = recenterPosition,
                    lineTop = textLayout.getLineTop(line).roundToInt(),
                    lineBottom = textLayout.getLineBottom(line).roundToInt(),
                    viewportHeight = scrollState.viewportSize,
                    maxScroll = maxOf(0, scrollState.maxValue),
                )
                recenterPosition = recenterPosition.next()
                // S-057 §6: прокрутка — анимированная, как в повестке
                // (D-5 ревью S-057), а не мгновенный прыжок.
                recenterScope.launch { scrollState.animateScrollTo(target) }
            }
            Keymaps.CMD_KEYBOARD_QUIT -> when {
                replaceSession != null ->
                    if (projectReplace != null) onProjectStop() else onReplaceStop()
                findOpen -> onCloseFindPanel()
                else -> {
                    pendingDatePick = null
                    // S-059 FR-2: C-g снимает mark/регион.
                    onClearMark()
                }
            }
            // S-059 FR-2 (T-314): mark = point; следующие движения расширяют
            // регион через VM (publishPoint публикует диапазон).
            // S-064 FR-7 (T-364): в mc — set-mark независимо на каждом курсоре.
            MxCommands.SET_MARK_COMMAND -> {
                if (mcActiveNow()) {
                    if (!mc!!.setMark()) return false
                    applyMcPoint(mc.state.value.masterPoint)
                } else {
                    val point = absoluteCursorOffset()
                    if (!onSetMark(point)) return false
                    // Поле получает схлопнутый регион синхронно (mark == point).
                    showSelection(ProjectionSelection.point(point))
                }
            }
            // S-059 FR-4: M-w — в системный буфер обмена + внутренний ring.
            // Источник — тач-выделение поля, иначе mark/point регион. Без
            // региона — «Mark is not set», копии нет.
            // S-064 FR-7 (T-364): в mc — join регионов всех курсоров через \n.
            MxCommands.KILL_RING_SAVE -> {
                if (mcActiveNow()) {
                    val copied = mc!!.killRingSave()
                    if (copied == null) {
                        noMarkBanner = true
                    } else {
                        clipboard.setText(AnnotatedString(copied))
                        applyMcPoint(mc.state.value.masterPoint)
                    }
                } else {
                    val (start, end) = canonicalRegion()
                    val copied = onKillRingSave(start, end)
                    if (copied == null) {
                        noMarkBanner = true
                    } else {
                        clipboard.setText(AnnotatedString(copied))
                        // Emacs `kill-ring-save` снимает mark, point — на конце
                        // региона: поле получает схлопнутый курсор СИНХРОННО
                        // (T-272), следующий C-y/движение идут оттуда.
                        val point = minOf(start, end) + copied.length
                        showSelection(ProjectionSelection.point(point))
                    }
                }
            }
            // S-059 FR-5 (ред. T-324): C-y — вставка головы ring в point
            // (регион заменяется); системный буфер входит в голову, если
            // не равен ей (Emacs interprogram-paste).
            // S-064 FR-7 (T-364): в mc — вставка на всех курсорах.
            MxCommands.YANK -> {
                if (mcActiveNow()) {
                    val inserted = mc!!.yank(clipboard.getText()?.text) ?: return false
                    applyMcPoint(mc.state.value.masterPoint)
                } else {
                    val inserted = onYank(absoluteCursorOffset(), clipboard.getText()?.text)
                        ?: return false
                    applyInsertedRegion(inserted)
                }
            }
            // S-059 FR-6: M-y — замена последней вставки более старым элементом.
            // S-064 FR-7 (T-364): в mc — якорь point − длина последнего yank.
            MxCommands.YANK_POP -> {
                if (mcActiveNow()) {
                    val inserted = mc!!.yankPop() ?: return false
                    applyMcPoint(mc.state.value.masterPoint)
                } else {
                    val inserted = onYankPop() ?: return false
                    applyInsertedRegion(inserted)
                }
            }
            // S-058 FR-4 (T-310): Alt+x открывает палитру; `x` не вставляется.
            // Журнал палитры — `ui.mx.open` — пишет контроллер; дубль
            // `ui.editor.emacs_key command=execute-extended-command` уходит
            // (паритет повестки/outline, T-328/T-329).
            Keymaps.CMD_MX -> {
                mxSheetOpen = true
                return true
            }
            // `M-s o` (T-313/T-330): резолвится префиксной картой root;
            // прежде команда не журналировалась — теперь единый инвариант
            // FR-9 (как в повестке/outline).
            Keymaps.CMD_OCCUR -> {
                onOccur?.invoke() ?: return false
            }
            // T-370 (dogfood M85 п.7): C-x C-s — тот же onSave, что кнопка
            // top bar и M-x save-buffer (взаимозаменяемы). В mc — run-once
            // (S-064 FR-7): режим переживает сохранение.
            MxCommands.SAVE_BUFFER -> onSave()
            // T-388 (S-066 FR-3): Tab/Shift+Tab из keymap — тот же путь,
            // что M-x (единый порядок composing→MC→visibility).
            MxCommands.ORG_CYCLE,
            MxCommands.ORG_GLOBAL_CYCLE,
            MxCommands.ORG_SHOW_SUBALL,
            MxCommands.OUTLINE_HIDE_SUBALL,
            -> runOrgVisibilityCommand(name, fromKey = true)
            // T-388 (S-066 FR-4): `C-x n s` / `C-x n w` — те же пути VM, что M-x.
            MxCommands.ORG_NARROW_TO_SUBTREE -> runOrgNarrowToSubtree()
            MxCommands.WIDEN -> {
                if (narrowing.window != null || narrowing.focusLost) beginVisibilityChange()
                onShowWholeFile()
            }
            // T-388 (S-066 FR-6): `C-c C-o` — org-open-at-point.
            MxCommands.ORG_OPEN_AT_POINT -> runOrgOpenAtPoint()
            else -> return false
        }
        AppLog.event(
            "ui.editor.emacs_key",
            attributes = mapOf("command" to name, "source" to source),
        )
        return true
    }

    // S-060 (T-330): контроллер видит свежие колбэк и карту (SideEffect-паттерн
    // KeyHost); журнал команд пишет runEditorCommand — journalCommands=false.
    // S-064 FR-3: в mc-режиме карта MC (потомок EDITOR: C-g/RET/DEL/C-d/C-j).
    val onHostCommand: (String, InputSource) -> Unit = { name, source ->
        runEditorCommand(name, journalSource(source))
    }
    val latestOnHostCommand by rememberUpdatedState(onHostCommand)
    SideEffect {
        hostController.keymap = if (mcActive) mcKm else editorKm
        hostController.onCommand = latestOnHostCommand
        hostController.journalCommands = false
    }

    /**
     * S-060 (T-330), S-064 (T-364): the commands that come as an IME commit.
     * Returns what to run after the field took the command back, or `null`
     * when the command is ordinary text input.
     *
     * - Вторая клавиша префикса `M-s` с экранной клавиатуры (спайк T-325:
     * `Alt+s` — key-событие, буква — коммит); резолв — через тот же Keymap
     * (T-313): `o` — occur, прочее — «undefined key»; в буфер не вставляется.
     * - Ctrl-коммит внутри окна модификаторов (ЙЦУКЕН, вердикт спайка T-361
     * OQ-S064-1): хорда резолвится, символ не вставляется. ВНЕ mc
     * потребляются только маркирующие команды пакета и префиксы (AC-4:
     * прочие ctrl-коммиты — прежний текстовый поток).
     * - RET (IME-newline) в mc — выход режима БЕЗ вставки (FR-3); с активным
     * регионом такой коммит заменяет регион (M-4).
     *
     * Команда, начатая при открытой композиции, — не коммит: её текст
     * tentative, и классификатор его не разбирает.
     */
    fun consumeImeCommit(base: ProjectedValue, candidate: ProjectedValue): (() -> Unit)? {
        if (field.composing) return null
        val old = TextFieldValue(base.text, TextRange(base.selection.start, base.selection.end))
        val new = TextFieldValue(candidate.text, TextRange(candidate.selection.start, candidate.selection.end))
        // A deferred candidate is classified after the previous action, before
        // Compose necessarily recomposes. Read the owner's live mode, not the
        // snapshot captured by this composition (RET→RET must insert once).
        val modeActive = mcActiveNow()
        hostController.keymap = if (modeActive) mcKm else editorKm
        val armed = hostController.pending
        if (armed != null && armed.active(SystemClock.elapsedRealtime())) {
            val inserted = insertedChar(old, new)
            if (inserted != null) return { hostController.inject(KeyInput.commit(inserted)) }
        }
        // T-388 (S-066 FR-3): Tab с экранной клавиатуры приходит коммитом «\t» —
        // та же команда, что аппаратная клавиша; диспетчер сохраняет табличный
        // ввод, обычный таб вне заголовка и mc fan-out.
        if (insertedChar(old, new) == '\t') return { runEditorCommand(MxCommands.ORG_CYCLE, "ime") }
        val winMods = mcMachine.currentMods()
        if (winMods.ctrl || winMods.alt) {
            // M-4 (ревью M85): коммит хорды с АКТИВНЫМ регионом —
            // односимвольная замена региона (commitText), не вставка.
            val ins = insertedChar(old, new) ?: replacedRegionChar(old, new)
            if (ins != null) {
                val commitInput = KeyInput.commit(ins, winMods.copy(shift = ins.isUpperCase()))
                val now = SystemClock.elapsedRealtime()
                val resolution = hostController.keymap.resolve(commitInput, null, now)
                val isMcMarking = resolution is Resolution.Command &&
                    resolution.name in MC_MARKING_NAMES
                val consumed = when {
                    // C-s/C-r в mc — Absorb+подсказка (FR-3): коммит ЙЦУКЕН не
                    // должен вставлять символ fan-out'ом.
                    modeActive && mcIsearchAbsorb(ins) -> {
                        mcLocalHint = "mc: поиск недоступен (C-s/C-r)"
                        true
                    }
                    // M-5 (ревью M85): префиксы C-S-c/C-c взводятся коммитом и
                    // ВНЕ mc (FR-9 исключение; других префиксов в EDITOR нет) —
                    // иначе вход edit-lines/mark-all коммитом недостижим.
                    modeActive || isMcMarking || resolution is Resolution.Prefix ->
                        resolution is Resolution.Command || resolution is Resolution.Prefix
                    else -> false
                }
                if (consumed) return { hostController.injectConsuming(commitInput) }
            }
        }
        if (modeActive && (insertedChar(old, new) == '\n' || replacedRegionChar(old, new) == '\n')) {
            return { mc?.toggleMode() }
        }
        return null
    }

    // T-387: a command that reaches the field as an IME commit and is not text
    // input is consumed before the session admits it, and the adapter reverts
    // the field. The command itself cannot run inside the transformation —
    // the field is being edited, and a command moves its selection —, so it
    // is run right after the observation of the reverted command.
    val consumedInput = remember { DeferredCommand() }

    /** Executes deferred candidates in order, classifying each after the previous action. */
    fun drainDeferredInput() {
        consumedInput.process {
            while (true) {
                when (val next = consumedInput.take() ?: break) {
                    is DeferredCommand.Entry.Action -> next.action()
                    is DeferredCommand.Entry.Candidate -> {
                        // This is an observation, not an InputTransformation. It
                        // is safe to run the command or admit its text now.
                        if (field.admitCommand(next.base, next.candidate)) {
                            field.state.edit {
                                replace(0, length, next.candidate.text)
                                selection = TextRange(next.candidate.selection.start, next.candidate.selection.end)
                            }
                        }
                        field.sync()
                    }
                }
            }
        }
    }
    SideEffect {
        field.commandInterceptor = { base, candidate ->
            // A command of the user is about the caret: the field may follow it.
            caretFollowSuspended = false
            visualGoalColumn = null
            if (consumedInput.pending && !consumedInput.processing) {
                // Do not classify against the state before the earlier command.
                consumedInput.addCandidate(base, candidate)
                true
            } else {
                val action = consumeImeCommit(base, candidate)
                if (consumedInput.processing) {
                    action?.invoke()
                } else if (action != null) {
                    consumedInput.addAction(action)
                }
                action != null
            }
        }
    }
    // T-387: the observer of the field. Every command of the IME or the
    // semantics and every selection the field chose on its own is applied
    // here: the admitted edits go to the buffer through the adapter, in order.
    LaunchedEffect(field) {
        // The owner's default zero is not the caret of a whole-file field.
        // Publish the real canonical selection before the first external M-x
        // edit can rebase the session back to that stale value (T-387).
        field.reportSelectionToOwner()
        snapshotFlow { field.observation }.collect {
            field.sync()
            drainDeferredInput()
        }
    }

    /**
     * Аппаратный аккорд → Keymap (S-060 FR-7, T-330): первый резолв — по
     * физической клавише (позиция не зависит от раскладки — тот же маппинг
     * `AndroidKeys`, что у KeyHostView); если аккорд не найден и событие
     * несёт символ — повтор по символу (позиция через Layouts: ЙЦУКЕН →
     * QWERTY; прежний fallback `forChar`, S-047 FR-2). Потребление:
     * Command/Prefix — да (символ не вставляется), Unbound — нет (в поле).
     */
    fun injectHardwareKey(event: KeyEvent): Boolean {
        val native = event.nativeKeyEvent
        val mods = AndroidKeys.toMods(native.metaState)
        val keyInput = AndroidKeys.toKeyCode(native.keyCode)?.let { KeyInput.key(it, mods) }
        var consumed = keyInput != null && hostController.injectConsuming(keyInput)
        if (!consumed && native.unicodeChar != 0) {
            consumed = hostController.injectConsuming(
                KeyInput(null, native.unicodeChar.toChar(), mods, InputSource.HARDWARE),
            )
        }
        return consumed
    }

    /**
     * T-388 (S-066 FR-3): does the active map (EDITOR or MC) bind the bare
     * [keyCode] — no modifiers? Such a key is a command, not typing.
     */
    fun editorBindsBareKey(keyCode: Int): Boolean {
        val key = AndroidKeys.toKeyCode(keyCode) ?: return false
        val resolution = hostController.keymap.resolve(KeyInput.key(key, Mods()), null, SystemClock.elapsedRealtime())
        return resolution !is Resolution.Unbound
    }

    // T-376 (S-029 «chunked-scroll polish», AC-1): the scroll→window report
    // is RESTORED without the T-162 ratchet. Gate T-161 round 1 died because
    // the collector paired a NEW scroll offset with an OLD window projection
    // (`rememberUpdatedState` lags a frame) and asked the VM to shift again —
    // 2196 `perf.editor.window` events, typing at the window edge. Defences:
    // 1. the sample reads scroll, the ranges the field ACTUALLY shows (its
    //    adapter's session, T-387), the text and its layout in ONE snapshot —
    //    the pair can never desync (T-162 lesson 3);
    // 2. the sync effect bumps `scrollReportEpoch` after rewrite + counter-
    //    scroll; samples that went stale while queued are discarded;
    // 3. while a shift is pending application (the ranges the field shows are
    //    not the VM's) or an anchor correction is pending, no new report is
    //    issued — one shift per scroll event;
    // 4. the counter-scroll of a scroll-driven shift is exact (old-layout
    //    pixel heights, anchor correction), so the post-shift emission
    //    computes the SAME absolute line and the controller stays put;
    // 5. the VM/controller still only shifts when the viewport + margin
    //    leaves the window, in `EditWindowPolicy.chunkLines` chunks.
    // The window keeps following the **cursor** as before (the adapter
    // reports the selection of the field → `onSelectionChanged` →
    // `ensureVisible`).
    val latestEditWindow by rememberUpdatedState(editWindow)
    val latestBuffer by rememberUpdatedState(buffer)
    // T-387: the ranges the field actually shows are its adapter's; they are
    // compared with the ranges the owner published in the same composition.
    val latestVisibleRanges by rememberUpdatedState(fieldHost.visibleRanges)

    /** Scroll intent at an exhausted edge, including a wrapped giant-fold headline. */
    fun reportExhaustedScroll(direction: Int): Boolean {
        val window = editWindow ?: return false
        if (!windowed || direction == 0 || scrollAwaitingAck || pendingWindowSync ||
            pendingCaretVisible || pendingScrollAnchor != null || !scrollCommands.isEmpty ||
            field.composition != null
        ) {
            return false
        }
        scrollShiftPending = true
        caretFollowSuspended = true
        lastReportedWindow = window
        scrollAwaitingAck = true
        val moved = onWindowScrollExhausted(direction)
        if (!moved) {
            scrollShiftPending = false
            scrollAwaitingAck = false
            settleScroll()
        }
        return moved
    }

    // scrollAwaitingAck is a KEY: the collector's own state writes are not
    // composition reads, so without a keyed read no recomposition (and thus
    // no SideEffect ack release) would ever happen (live telemetry 2026-12-11).
    LaunchedEffect(windowed, scrollAwaitingAck) {
        if (!windowed) return@LaunchedEffect
        snapshotFlow {
            ScrollReportSample(
                scrollPx = scrollState.value,
                visible = field.visibleRanges,
                projection = field.projectionSnapshot,
                sourceBuffer = latestBuffer,
                sourceEditCount = fieldHost.editCount,
                text = field.text,
                composing = field.composition != null,
                selection = field.selection,
                layout = layout,
                settling = pendingCaretVisible || pendingScrollAnchor != null,
                epoch = scrollReportEpoch,
            )
        }.collect { sample ->
            if (sample.epoch != scrollReportEpoch) return@collect
            // At rest = not a scroll (fresh open / post-sync settle).
            if (sample.scrollPx == scrollRestPx) return@collect
            if (sample.selection != scrollRestSelection) {
                // The caret moved since the viewport settled: the field brought
                // it into view. The new position is the rest.
                settleScroll()
                return@collect
            }
            // Single-flight: a previous report is not applied/detected yet.
            if (scrollAwaitingAck) return@collect
            // T-387: a window shift is still moving the viewport (counter-scroll,
            // caret, anchor): what it shows is not where the user scrolled.
            if (sample.settling || !scrollCommands.isEmpty) return@collect
            // The field still shows the previous window: the shift is pending.
            if (sample.visible != latestVisibleRanges) return@collect
            val window = latestEditWindow ?: return@collect
            if (sample.composing || pendingWindowSync) return@collect

            if (window != latestEditWindow) return@collect
            val tl = sample.layout ?: return@collect
            if (tl.lineCount == 0 || tl.layoutInput.text.text != sample.text) return@collect
            val y = sample.scrollPx.toFloat().coerceAtLeast(0f)
            val visual = visualLineAt(tl, y)
            val starts = lineStartsCache.of(sample.text)
            val local = logicalLineOfOffset(starts, tl.getLineStart(visual))
            val topAbs = sourceLineForScrollSample(
                sample,
                starts,
                local,
                currentBuffer = latestBuffer,
                currentEditCount = fieldHost.editCount,
            ) ?: return@collect
            if (topAbs == lastScrollReportLine &&
                window.startLine == lastScrollReportWindowStart
            ) {
                return@collect
            }
            lastScrollReportLine = topAbs
            lastScrollReportWindowStart = window.startLine
            scrollShiftPending = true
            // The viewport asked for the shift: the caret, away from it,
            // must not pull the viewport back when the field is rewritten.
            caretFollowSuspended = true
            lastReportedWindow = window
            scrollAwaitingAck = true
            onWindowScrolledToLine(topAbs)
        }
    }

    // T-376: dedup reset only on mode transitions — the collector restarts on
    // every ack transition and must NOT forget its last report (else no-op
    // reports loop forever at rest, live telemetry 2026-12-11).
    LaunchedEffect(windowed) {
        lastScrollReportLine = Int.MIN_VALUE
        lastScrollReportWindowStart = Int.MIN_VALUE
    }

    // T-376 single-flight ack: the prop equal to the reported-against window
    // proves the VM did NOT shift (no-op report) — release the collector even
    // though no sync runs, and settle the rest at the current offset so
    // at-rest samples stop reporting.
    // SideEffect, NOT LaunchedEffect: consecutive reports coalesce ack
    // true->false->true into one recomposition with UNCHANGED keys — a keyed
    // effect would never re-run and the collector would stay blocked
    // (live telemetry 2026-12-11). SideEffect runs on every recomposition.
    SideEffect {
        if (scrollAwaitingAck && editWindow == lastReportedWindow) {
            scrollAwaitingAck = false
            settleScroll()
        }
    }


    Column(
        modifier = Modifier
            .fillMaxSize()
            // T-317: imePadding теперь на корне экрана (строка статуса — над
            // клавиатурой); здесь дубль давал двойной отступ и сжимал поле.
            // S-044 FR-R1 (T-256): аппаратные клавиши обхода y/n/!/q действуют,
            // пока панель подтверждения активна (Emacs query-replace
            // перехватывает буквы на время обхода); IME-ввод (performTextInput
            // / Maestro inputText) идёт мимо key-событий и не затрагивается.
            // S-047 FR-3 (T-268; S-060 T-330): затем — Emacs-аккорды через
            // общий Keymap (точные: Meta больше не псевдоним Alt);
            // C-g во время обхода останавливает его (FR-1).
            .onPreviewKeyEvent { event ->
                // S-064 (T-364): окно модификаторов для ctrl-коммитов ЙЦУКЕН
                // (вердикт T-361): DOWN/UP кормят машину ДО логики потребления.
                val nativeForMods = event.nativeKeyEvent
                AndroidKeys.toKeyCode(nativeForMods.keyCode)?.let { k ->
                    mcMachine.onKeyEvent(
                        k,
                        if (event.type == KeyEventType.KeyDown) KeyAction.DOWN else KeyAction.UP,
                        nativeForMods.repeatCount,
                    )
                }
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else if (replaceSession != null) {
                    if (event.isCtrlPressed && event.key == Key.G) {
                        runEditorCommand(Keymaps.CMD_KEYBOARD_QUIT, "hardware")
                    } else if (projectReplace != null) {
                        // T-257: во время проект-обхода клавиши ведут в проект-
                        // сессию («все» = все-в-файле, не конец обхода).
                        when (event.utf16CodePoint) {
                            'y'.code -> { onProjectConfirm(); true }
                            'n'.code -> { onProjectSkip(); true }
                            '!'.code -> { onProjectAllFile(); true }
                            'q'.code -> { onProjectStop(); true }
                            else -> false
                        }
                    } else {
                        when (event.utf16CodePoint) {
                            'y'.code -> { onReplaceConfirm(); true }
                            'n'.code -> { onReplaceSkip(); true }
                            '!'.code -> { onReplaceAll(); true }
                            'q'.code -> { onReplaceStop(); true }
                            else -> false
                        }
                    }
                } else {
                    // S-060 (T-330): адаптер в общий Keymap — событие
                    // нормализуется в KeyInput (тот же маппинг `AndroidKeys`,
                    // что у KeyHostView) и резолвится контроллером
                    // EDITOR-режима; неразобранные аккорды проходят в поле
                    // (FR-7: набор текста — как раньше).
                    val native = event.nativeKeyEvent
                    val mods = AndroidKeys.toMods(native.metaState)
                    // Префикс `M-s` владеет СЛЕДУЮЩЕЙ клавишей целиком
                    // (T-313): `o` — occur, прочее — «undefined key»; в
                    // буфер ничего не попадает. Только при фокусе поля
                    // редактора: в поле панели «Найти» `M-s` — буква запроса
                    // (запрет T-313; ревью D-6).
                    val armed = hostController.pending
                    if (editorFieldFocused && armed != null && armed.active(SystemClock.elapsedRealtime())) {
                        val keyCode = AndroidKeys.toKeyCode(native.keyCode)
                        if (keyCode != null && keyCode.isModifier) {
                            // S-064 (находка 1 спайка T-361): модификатор после
                            // префикса — НЕ «вторая клавиша» (SHIFT DOWN приходит
                            // раньше буквы shift-хорды); окно обновлено выше,
                            // префикс жив — иначе C-S-c C-S-c / C-c C-< не работают.
                        } else if (keyCode != null) {
                            hostController.inject(KeyInput.key(keyCode, mods))
                        } else {
                            // Незнакомая клавиша — «undefined key»: префикс
                            // умирает (паритет прежнего take(null) → ABSORBED).
                            hostController.pending = null
                        }
                        true
                    } else if (!mods.any && !editorBindsBareKey(native.keyCode)) {
                        // Голые клавиши — обычный ввод (BasicTextField, FR-7);
                        // в EDITOR-карте их нет. Исключение T-388 (S-066 FR-3):
                        // клавиши, которые карта редактора связала без
                        // модификаторов (Tab = org-cycle), идут в Keymap —
                        // диспетчер сам сохраняет табличный/обычный ввод.
                        countTypingKey(native)
                        false
                    } else if (editorFieldFocused) {
                        // Поле редактора в фокусе: команды + взведение M-s.
                        // S-064 FR-3: C-s/C-r в mc — Absorb+подсказка (isearch
                        // несовместим с fan-out; карта MC гасит биндинг).
                        if (mcActive && event.isCtrlPressed &&
                            (event.key == Key.S || event.key == Key.R)
                        ) {
                            mcLocalHint = "mc: поиск недоступен (C-s/C-r)"
                            true
                        } else {
                            val consumed = injectHardwareKey(event)
                            // T-393, круг 3: Shift+буква, не ставшая командой, — ввод.
                            if (!consumed) countTypingKey(native)
                            consumed
                        }
                    } else if (findOpen && mods.ctrl) {
                        // Панель «Найти» владеет вводом (S-047 FR-3c,
                        // S-058 FR-7): уровень экрана — только экранные
                        // C-s/C-r/C-g; буквы уходят в поле запроса.
                        val screenKey = when (event.key) {
                            Key.S -> KeyCode.S
                            Key.R -> KeyCode.R
                            Key.G -> KeyCode.G
                            else -> null
                        }
                        if (screenKey == null) {
                            false
                        } else {
                            hostController.inject(KeyInput.key(screenKey, Mods(ctrl = true)))
                            true
                        }
                    } else {
                        // Диалоги (палитра M-x, дата) владеют вводом целиком.
                        false
                    }
                }
            },
    ) {
        NarrowFocusLostBanner(narrowing = narrowing)
        SaveBanner(saveState, onSaveCopy)
        // FR-E3: строчная команда без заголовка под курсором — сообщение
        // баннером (паттерн NarrowBanner/SaveBanner), буфер не меняется.
        if (mxNoHeadline) {
            Text(
                text = stringResource(R.string.editor_mx_no_headline),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("editor-mx-no-headline"),
            )
        }
        // T-388 (S-066 FR-4): a query with no matches still leaves a valid
        // caret-only projection; the banner explains the empty field.
        if (sparseNoMatches) {
            Text(
                text = stringResource(R.string.editor_sparse_no_matches),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("editor-sparse-no-matches"),
            )
        }
        // S-059 FR-4/§7 (T-314): «Mark is not set» — авто-скрывающийся баннер.
        if (noMarkBanner) {
            Text(
                text = stringResource(R.string.editor_no_mark),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("editor-no-mark"),
            )
        }
        // S-064 FR-1/FR-4 (T-364): подсказка mc — ошибки пакета («Mark a set
        // of lines first», «no more matches found.»), фолбэк M-4, isearch-absorb.
        if (mcHintVisible) {
            val hint = mcLocalHint ?: mcUi.hint
            if (hint != null) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("editor-mc-hint"),
                )
            }
        }
        // T-236 (FR-ID7): «уже есть ID» — сообщение тем же паттерном баннера.
        if (mxIdExists) {
            Text(
                text = stringResource(R.string.editor_id_exists),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("editor-id-exists"),
            )
        }
        // S-050: clock/dirty message (same auto-hiding banner pattern).
        mxMessageRes?.let { message ->
            Text(
                text = stringResource(message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("editor-mx-message"),
            )
        }
        // T-256 (S-044 FR-R1): отчёт завершённого обхода «Заменено: N».
        // T-257: во время проект-обхода буферный баннер подавлен — итог
        // показывает диалог проект-сессии (один отчёт на весь обход).
        if (replaceDone != null && !projectTraversalActive) {
            Text(
                text = stringResource(R.string.replace_done, replaceDone.count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("replace-done"),
            )
        }
        // T-256: стартовый результат «совпадений нет» (буфер не менялся).
        if (replaceNoMatches) {
            Text(
                text = stringResource(R.string.replace_no_matches),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("replace-no-matches"),
            )
        }
        // FR-E1 (ред. M53): область текста с overlay-FAB «M-x» в правом
        // нижнем углу. При открытой IME Column сжимается существующим
        // imePadding — FAB над клавиатурой и видна всегда в Loaded (решение
        // владельца 2026-11-22).
        // S-043 FR-5 (T-262): прокручиваемого нижнего отступа под панелью
        // поиска больше нет: с внутренним `ScrollState` поля отступ
        // `decorator` статичен, и матч у КОНЦА документа клампится краем
        // (дефолт B, OQ-S066-3 — доводка выше).
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            // T-387 (ADR-0027 §2): the public State-based field. The adapter
            // owns its state: every command of the IME or the semantics passes
            // its input transformation, everything the field shows is the
            // visible projection of the buffer. There is no value to put back
            // after a consumed commit — a reverted command restores the
            // buffer of the field itself (former T-313 resync tick).
            BasicTextField(
                state = field.state,
                inputTransformation = field.inputTransformation,
                modifier = Modifier
                    .fillMaxSize()
                    // S-048 FR-2 (T-280): truncate-lines — поле меряется без
                    // ограничения ширины и раскладывает строку одной линией;
                    // контент шире экрана, отсюда горизонтальный скролл. Он
                    // снаружи, вертикальный скролл поля — внутри (порядок
                    // прежний: внешний горизонтальный, внутренний
                    // вертикальный; прецедент ClocktableScreen).
                    .then(
                        if (truncateLinesEnabled) {
                            Modifier.horizontalScroll(hScrollState)
                        } else {
                            Modifier
                        },
                    )
                    .testTag("editor-text")
                    // T-387: внутренний скролл поля не публикует свой диапазон
                    // в semantics. Без него узел не «scrollable» для
                    // TalkBack/autofill (жесты прокрутки, действия
                    // ScrollForward/Backward), и его читают тесты геометрии.
                    .semantics {
                        verticalScrollAxisRange = ScrollAxisRange(
                            value = { scrollState.value.toFloat() },
                            maxValue = { scrollState.maxValue.toFloat() },
                        )
                        scrollBy { _, dy ->
                            if (dy == 0f) return@scrollBy true
                            val consumed = scrollState.dispatchRawDelta(dy)
                            val shifted = if (consumed == 0f) {
                                reportExhaustedScroll(if (dy > 0f) 1 else -1)
                            } else {
                                false
                            }
                            consumed != 0f || shifted
                        }
                    }
                    .onFocusChanged { editorFieldFocused = it.isFocused },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = AppMono,
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                // S-047 FR-5 (T-269): при блоке тонкая палочка скрыта.
                // T-387: `Color.Unspecified` выключает и курсор, и доводку
                // каретки до видимости, которую делает само поле при каждой
                // смене текста или выборки, — пока действие идёт по вьюпорту
                // (`caretFollowSuspended`), а не по каретке.
                cursorBrush = SolidColor(
                    when {
                        caretFollowSuspended -> Color.Unspecified
                        blockCursorEnabled -> Color.Transparent
                        else -> MaterialTheme.colorScheme.primary
                    },
                ),
                // S-030 FR-C1 (T-170): faces only — те же символы со стилями.
                // S-043 FR-5 (T-254): подсветка find ПОВЕРХ faces.
                // S-044 FR-R1 (T-256): текущий матч replace — тем же слоем.
                outputTransformation = editorOutputTransformation,
                scrollState = scrollState,
                decorator = { innerTextField ->
                    // T-387: отступы поля статичны — скроллится только текст
                    // внутри; координаты этого Box и есть координаты вьюпорта.
                    Box(
                        modifier = Modifier
                            .padding(
                                start = EditorContentPadding,
                                top = EditorContentPadding,
                                end = EditorContentPadding,
                            )
                            // S-047 FR-5 (T-269): курсор-блок рисуется ПОД
                            // содержимым поля в координатах текста; текст
                            // скроллится внутри этого Box, поэтому позиция
                            // курсора сдвигается на скролл, а рисование
                            // обрезано по вьюпорту. Кламп offset — прецедент
                            // T-235 (getBoundingBox требует offset < length).
                            .drawWithContent {
                                val textLayout = layout
                                val text = textLayout?.layoutInput?.text?.text
                                if (textLayout != null && text != null &&
                                    textLayout.lineCount > 0 && text.length == field.textLength
                                ) {
                                    val top = -scrollState.value.toFloat()
                                    val minWidth = 2.dp.toPx()
                                    clipRect(0f, 0f, size.width, size.height) {
                                        if (blockCursorEnabled) {
                                            val offset = field.selection.start.coerceIn(0, text.length)
                                            val box = blockCursorRect(textLayout, text, offset, lineHeightPx, minWidth)
                                            drawBlockCursor(box, top, blockCursorColor)
                                        }
                                        // S-064 FR-5 (T-364): fake-курсоры и их
                                        // регионы — спаны в координатах поля
                                        // (абсолютные → локальные); курсоры вне
                                        // edit-window/narrowing не рисуются
                                        // (правки их достигают — fan-out VM).
                                        if (mcActive) {
                                            mcUi.cursors.forEach { cursor ->
                                                // T-388: absolute → visible through the runs the field
                                                // shows; a cursor hidden by a fold is not drawn (its
                                                // edits still reach it — the fan-out is the VM's).
                                                // Регион fake-курсора — цвет выделения поля.
                                                if (cursor.mark != null && text.isNotEmpty()) {
                                                    val region = field.visibleRange(cursor.regionStart, cursor.regionEnd)
                                                    if (region != null) {
                                                        val from = region.first.coerceIn(0, text.length)
                                                        val to = (region.last + 1).coerceIn(0, text.length)
                                                        if (to > from) {
                                                            val firstLine = textLayout.getLineForOffset(from.coerceAtMost(text.length - 1))
                                                            val lastLine = textLayout.getLineForOffset((to - 1).coerceAtMost(text.length - 1))
                                                            for (line in firstLine..lastLine) {
                                                                val segStart = maxOf(from, textLayout.getLineStart(line))
                                                                val segEnd = minOf(to, textLayout.getLineEnd(line, visibleEnd = false))
                                                                if (segEnd > segStart) {
                                                                    val left = textLayout.getHorizontalPosition(segStart, true)
                                                                    val right = textLayout.getHorizontalPosition(segEnd, true)
                                                                    drawRect(
                                                                        color = mcRegionColor,
                                                                        topLeft = Offset(left, textLayout.getLineTop(line) + top),
                                                                        size = Size(
                                                                            right - left,
                                                                            textLayout.getLineBottom(line) - textLayout.getLineTop(line),
                                                                        ),
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                // Курсор — блок цвета master (FR-5).
                                                val local = field.visibleOffset(cursor.point)
                                                if (local != null && local in 0..text.length) {
                                                    val box = blockCursorRect(textLayout, text, local, lineHeightPx, minWidth)
                                                    drawBlockCursor(box, top, blockCursorColor)
                                                }
                                            }
                                        }
                                        // T-388 (S-066 FR-3): the fold
                                        // decoration — three dots at the end
                                        // of a collapsed headline line, drawn
                                        // OUTSIDE the field buffer: no
                                        // character is inserted, so the
                                        // cursor, tap and window mapping
                                        // stay byte-exact. A headline hidden
                                        // by a collapsed parent maps to null
                                        // and is skipped — only the outermost
                                        // fold of a stack is decorated.
                                        if (foldEllipsisOffsets.isNotEmpty()) {
                                            val ranges = field.visibleRanges
                                            val radius = (lineHeightPx / 6f).coerceAtLeast(1.5f)
                                            val dotGap = radius
                                            for (absolute in foldEllipsisOffsets) {
                                                val local = EditorFolding.fieldLocalOffset(absolute, ranges) ?: continue
                                                if (local !in 0..text.length) continue
                                                val probe = if (local < text.length) local else (local - 1).coerceAtLeast(0)
                                                val line = textLayout.getLineForOffset(probe)
                                                val x = textLayout.getHorizontalPosition(local, true)
                                                val lineTop = textLayout.getLineTop(line)
                                                // The decorator is static; the text and every
                                                // decoration move by the same viewport `top`.
                                                val midY = lineTop + (textLayout.getLineBottom(line) - lineTop) / 2f + top
                                                for (dot in 0..2) {
                                                    drawCircle(
                                                        color = foldDecorationColor,
                                                        radius = radius,
                                                        center = Offset(
                                                            x + radius + dot * (2 * radius + dotGap),
                                                            midY,
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                drawContent()
                            }
                            // T-398 C-3: observe every drag in Initial pass without
                            // consuming field events. An edge with no pixels left still
                            // has scroll intent when a giant fold hides the source gap.
                            .pointerInput(windowed) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(
                                        requireUnconsumed = false,
                                        pass = PointerEventPass.Initial,
                                    )
                                    var reported = false
                                    while (true) {
                                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        val drag = change.position - down.position
                                        val vertical = kotlin.math.abs(drag.y) > viewConfiguration.touchSlop &&
                                            kotlin.math.abs(drag.y) > kotlin.math.abs(drag.x)
                                        val atEdge = if (drag.y < 0f) {
                                            scrollState.value >= scrollState.maxValue
                                        } else {
                                            scrollState.value <= 0
                                        }
                                        if (!reported && vertical && atEdge) {
                                            reported = reportExhaustedScroll(if (drag.y < 0f) 1 else -1)
                                        }
                                        if (!change.pressed) break
                                    }
                                }
                            }
                            // Observe gestures in the Initial pass without consuming them:
                            // the text field still moves the cursor. A tap on a planning
                            // line opens the date picker (S-024 FR-D1).
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(
                                        requireUnconsumed = false,
                                        pass = PointerEventPass.Initial,
                                    )
                                    // T-372: тач на поле — намерение пользователя (тап/
                                    // тач-выделение), не эхо IME. Память эхо
                                    // адаптера чистится: пользовательская выборка,
                                    // совпавшая с недавней программной
                                    // (mark-регион/курсор), не должна поглощаться —
                                    // иначе mark не снимается и поле откатывает
                                    // тач-регион. Программные записи адаптера
                                    // наполняют её заново — эхо после
                                    // потреблённых коммитов снова под guard'ом.
                                    field.forgetEchoes()
                                    val up = waitForUpOrCancellation(pass = PointerEventPass.Initial) ?: return@awaitEachGesture
                                    val drag = up.position - down.position
                                    if (drag.getDistance() > viewConfiguration.touchSlop) {
                                        return@awaitEachGesture
                                    }
                                    // T-372 (S-059 FR-2): тап/long-press — пользовательская
                                    // выборка, mark снимается. Обычно это делает
                                    // наблюдение поля → onSelectionChanged, но Compose НЕ
                                    // меняет выборку при неизменившемся диапазоне (long-press
                                    // слова, уже выделенного mark-регионом) — снимаем на жесте.
                                    // Скролл/fling (drag > slop) mark не трогает.
                                    onClearMark()
                                    val textLayout = layout ?: return@awaitEachGesture
                                    val current = field.text
                                    // T-387: касание — в координатах вьюпорта, текст
                                    // поля скроллится внутри него.
                                    val offset = textLayout.getOffsetForPosition(
                                        Offset(up.position.x, up.position.y + scrollState.value),
                                    ).coerceIn(0, current.length)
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
                                        absoluteStart = field.absoluteOffset(lineStart) ?: return@awaitEachGesture,
                                        absoluteEnd = field.absoluteOffset(lineEnd) ?: return@awaitEachGesture,
                                    )
                                }
                            },
                    ) {
                        innerTextField()
                    }
                },
                // T-387: the layout is published while the text is laid out, so
                // it is always the layout of the text the field holds (the
                // former one-frame lag of T-335 is gone).
                onTextLayout = { result ->
                    val textLayout = result()
                    layout = textLayout
                    // T-395: the layout speaks for the lines of the window the
                    // field shows at this moment.
                    layoutOrigin = field.origin

                    if (textLayout != null && textLayout.lineCount > 0) {
                        val height = textLayout.getLineBottom(0) - textLayout.getLineTop(0)
                        if (height > 0f) lineHeightPx = height
                    }
                },
            )

            // FR-E1: FAB вне поля ввода — вертикальный скролл и ввод не
            // ломает; видна всегда в Loaded (Loading/Error не рендерят
            // EditorContent). Диалоги рисуются поверх неё.
            MxFab(
                onOpen = {
                    mxSheetOpen = true
                    AppLog.event("ui.mx.open", attributes = mapOf("screen" to "editor"))
                },
                testTag = "editor-mx-fab",
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
            )
        }
        // S-043 FR-5 (T-254): панель «Найти» — нижний элемент контента (паттерн
        // S-038 FR-F1): область текста с overlay-FAB выше, панель её не
        // перекрывает. ✕ нет — закрытие системной «Назад» (CloseFindPanel).
        if (findOpen) {
            EditorFindPanel(
                query = findQuery,
                matchIndex = currentIndex.coerceIn(0, maxOf(0, findMatches.size - 1)),
                matchCount = findMatches.size,
                onQueryChange = { query -> findQuery = query },
                onPrevious = { findPrev() },
                onNext = { findNext() },
                regexMode = findRegexMode,
                onToggleRegex = { findRegexMode = !findRegexMode },
                regexError = findRegexError,
            )
        }
        // S-044 FR-R1 (T-256): панель подтверждения обхода — нижний элемент
        // контента (паттерн find-панели); контекст экрана, не overlay —
        // диспетчер «Назад» не меняется (запрет T-256).
        // S-044 FR-R2 (T-257): проект-обход на этом файле рисует СВОЮ панель
        // (заменить/пропустить/все-в-файле/стоп) вместо буферной.
        if (projectReplace != null) {
            ProjectReplaceConfirmPanel(
                state = projectReplace,
                onConfirm = onProjectConfirm,
                onSkip = onProjectSkip,
                onAllFile = onProjectAllFile,
                onStop = onProjectStop,
            )
        } else if (replaceSession != null) {
            ReplaceConfirmPanel(
                session = replaceSession,
                onConfirm = onReplaceConfirm,
                onSkip = onReplaceSkip,
                onAll = onReplaceAll,
                onStop = onReplaceStop,
            )
        }
    }

    // M-x палитра (FR-E2): общий MxPaletteSheet как есть (теги mx-*, полная
    // высота, ред. T-229); выбор команды закрывает sheet и идёт в диспетчер.
    if (mxSheetOpen) {
        MxPaletteSheet(
            commands = mxCommands,
            onDismiss = { mxSheetOpen = false },
            onCommand = { command ->
                mxSheetOpen = false
                runMxCommand(command)
            },
        )
    }
    // Командный DatePicker org-schedule/org-deadline (FR-E3): ОТДЕЛЬНЫЙ от
    // существующего PlanningDateDialog (S-024 FR-D, правка по тапу на
    // timestamp) — тот не меняется. Запись — только по OK / «Убрать дату».
    mxPlanning?.let { target ->
        EditorMxPlanningDialog(
            type = target.type,
            initialDate = target.initialDate,
            removable = target.removable,
            onDismiss = { mxPlanning = null },
            onConfirm = { date ->
                mxPlanning = null
                onMxSetPlanning(target.headlineLine, target.type, date)
            },
            onRemove = {
                mxPlanning = null
                onMxSetPlanning(target.headlineLine, target.type, null)
            },
        )
    }
    // S-044 FR-R1 (T-256): диалог ввода «что/чем». Ошибка старта (пустой
    // шаблон / regex / замена) показывается ЗДЕСЬ до начала обхода — текст
    // не меняется (FR-R1.4). Успешный старт закрывает диалог и find-панель.
    if (replaceDialogOpen) {
        ReplaceInputDialog(
            regexMode = replaceRegexMode,
            pattern = replacePattern,
            replacement = replaceWith,
            error = replaceError,
            onPatternChange = { value ->
                replacePattern = value
                replaceError = null
            },
            onReplacementChange = { value ->
                replaceWith = value
                replaceError = null
            },
            onRun = {
                when (
                    val result = onReplaceStart(
                        replacePattern,
                        replaceWith,
                        replaceRegexMode,
                        absoluteCursorOffset(),
                    )
                ) {
                    ReplaceStartResult.Started -> {
                        replaceDialogOpen = false
                        replaceError = null
                        onCloseFindPanel()
                    }
                    ReplaceStartResult.NoMatches -> {
                        replaceDialogOpen = false
                        replaceError = null
                        replaceNoMatches = true
                    }
                    is ReplaceStartResult.Invalid -> replaceError = result
                }
            },
            onDismiss = {
                replaceDialogOpen = false
                replaceError = null
            },
        )
    }

    // T-388 (S-066 FR-4): sparse-tree query dialog, the same one-shot pattern
    // as query-replace/occur. A blank query is valid: it clears sparse.
    if (sparseDialogOpen) {
        SparseTreeDialog(
            query = sparseQuery,
            onQueryChange = { value ->
                sparseQuery = value
                sparseNoMatches = false
            },
            onRun = {
                sparseDialogOpen = false
                onOrgMatchSparseTree(sparseQuery)
            },
            onDismiss = { sparseDialogOpen = false },
        )
    }

    // T-388 (S-016 FR-8/FR-9): the dialog stays open on the result so the
    // Emacs source and an empty/truncated answer are explicit. Closing it only
    // hides the dialog; the sparse projection it produced stays in the editor.
    if (orgQueryDialogOpen) {
        EditorOrgQueryDialog(
            state = orgQueryState,
            onRun = onOrgQuery,
            onReset = onClearOrgQuery,
            onClose = {
                orgQueryDialogOpen = false
                onClearOrgQuery()
            },
        )
    }

    // T-388 (S-066 FR-6): the outcome of org-open-at-point that did not
    // navigate; an external link offers its address to copy and nothing else.
    val pendingLinkMessage = linkMessage
    if (pendingLinkMessage != null) {
        EditorLinkDialog(
            message = pendingLinkMessage,
            onCopy = {
                pendingLinkMessage.copyText?.let { clipboard.setText(AnnotatedString(it)) }
                linkMessage = null
            },
            onDismiss = { linkMessage = null },
        )
    }

    // T-388 (S-066 FR-5): the key/value dialog applies ONE buffer edit; a
    // refusal of the pure engine stays inline and the buffer is untouched.
    if (propertyDialogOpen) {
        EditorPropertyDialog(
            key = propertyKey,
            value = propertyValue,
            error = propertyError,
            onKeyChange = {
                propertyKey = it
                propertyError = null
            },
            onValueChange = {
                propertyValue = it
                propertyError = null
            },
            onRun = {
                val binding = orgStructural
                val point = propertyPoint
                if (binding == null || point == null) {
                    propertyDialogOpen = false
                } else {
                    when (binding.setProperty(point, propertyKey.trim(), propertyValue.trim())) {
                        MxSetPropertyResult.OK -> propertyDialogOpen = false
                        MxSetPropertyResult.NO_HEADLINE -> {
                            propertyDialogOpen = false
                            mxNoHeadline = true
                        }

                        MxSetPropertyResult.INVALID_KEY -> propertyError = R.string.editor_property_invalid_key
                        MxSetPropertyResult.INVALID_VALUE -> propertyError = R.string.editor_property_invalid_value
                        MxSetPropertyResult.MALFORMED_BLOCK -> propertyError = R.string.editor_property_malformed
                    }
                }
            },
            onCancel = { propertyDialogOpen = false },
        )
    }

    val pending = pendingDatePick
    if (pending != null) {
        PlanningDateDialog(
            pending = pending,
            onDismiss = { pendingDatePick = null },
            onDateSelected = { newDate ->
                // The buffer, the window or a composition may have changed
                // while the dialog was open; only rewrite the line when it is
                // still exactly what was tapped in the same visible range (a
                // shifted window invalidates the local offsets).
                field.finishComposition()
                val current = field.text
                // T-388: the tapped line must still be the same visible text at
                // the same place of the projection (a shift or a fold moved it
                // otherwise — the local offsets are stale).
                if (field.visibleOffset(pending.absoluteStart) == pending.lineStart &&
                    pending.lineEndExclusive <= current.length &&
                    current.substring(pending.lineStart, pending.lineEndExclusive) ==
                    pending.lineText
                ) {
                    val newLine = PlanningDate.replaceDate(
                        pending.lineText,
                        pending.target,
                        newDate,
                    )
                    // One edit of the line through the buffer (T-387), as a
                    // keystroke: one undo step, the caret after the date.
                    field.editSource(
                        EditorBuffer.RangeEdit(
                            pending.absoluteStart,
                            pending.absoluteEnd,
                            newLine,
                        ),
                        ProjectionSelection.point(pending.absoluteStart + newLine.length),
                    )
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
 * S-064 FR-8 (T-364): маркирующие команды пакета — потребляются ctrl-коммитом
 * ЙЦУКЕН и ВНЕ mc-режима (вход в режим, вердикт T-361 OQ-S064-1); прочие
 * ctrl-коммиты вне mc — прежний текстовый поток (AC-4).
 */
private val MC_MARKING_NAMES: Set<String> = setOf(
    MxCommands.MC_EDIT_LINES,
    MxCommands.MC_MARK_NEXT,
    MxCommands.MC_MARK_PREVIOUS,
    MxCommands.MC_MARK_ALL,
    MxCommands.MC_MARK_NEXT_LINES,
    MxCommands.MC_MARK_PREVIOUS_LINES,
)

/** `C-s`/`C-r` коммитом (ЙЦУКЕН `ы`/`к`) — Absorb+подсказка в mc (FR-3). */
private fun mcIsearchAbsorb(ch: Char): Boolean {
    val key = Layouts.keyFor(ch.lowercaseChar())
    return key == KeyCode.S || key == KeyCode.R
}

/**
 * Confirmation before opening a document with a pathological line (T-154,
 * switch to the long-line predicate — T-164).
 *
 * The windowed editor bounds the field by lines, so file size alone is safe;
 * one line > 96 KiB would still be handed to the platform whole and can crash
 * the autofill binder, losing unsaved input (T-150/T-151). This is a warning,
 * not a block: "Всё равно редактировать" proceeds, "Отмена" returns to the
 * previous screen (the outline already shows the note body, S-018).
 */
@Composable
private fun LargeFileWarningDialog(
    lineKilobytes: Long,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.editor_large_file_title)) },
        text = { Text(stringResource(R.string.editor_large_file_text, lineKilobytes)) },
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
 * Ячейка курсора-блока (S-047 FR-5, T-269) в КООРДИНАТАХ ТЕКСТА — тот же
 * расчёт для курсора master и для fake-курсоров mc (S-064 FR-5). Позиция
 * `\n` (конец строки, пустая строка) даёт нулевую ширину: Emacs рисует блок
 * полной шириной ячейки — берётся advance ближайшего не-`\n` символа
 * ([cellAdvance]). [offset] клампится — прецедент T-235 (getBoundingBox
 * требует offset < length).
 */
private fun blockCursorRect(
    textLayout: TextLayoutResult,
    text: CharSequence,
    offset: Int,
    lineHeightPx: Float,
    minWidth: Float,
): Rect {
    if (text.isEmpty()) {
        val height = if (lineHeightPx > 0f) lineHeightPx else textLayout.getLineBottom(0)
        return Rect(0f, 0f, minWidth, height)
    }
    val boxOffset = offset.coerceAtMost(text.length - 1)
    val charBox = textLayout.getBoundingBox(boxOffset)
    val left = if (offset > boxOffset) charBox.right else charBox.left
    val advance = cellAdvance(textLayout, text, boxOffset)
    return Rect(
        left = left,
        top = charBox.top,
        right = left + maxOf(advance, minWidth),
        bottom = charBox.bottom,
    )
}

/** Курсор-блок в [rect] координат текста, сдвинутый на скролл поля ([top] ≤ 0). */
private fun DrawScope.drawBlockCursor(rect: Rect, top: Float, color: Color) {
    drawRoundRect(
        color = color,
        topLeft = Offset(rect.left, rect.top + top),
        size = Size(rect.width, rect.height),
        cornerRadius = CornerRadius(2.dp.toPx()),
    )
}

/**
 * Абсолютный LF-offset первого символа строки [line] (координаты
 * `editableText`: один `\n` между строками); за последней строкой — конец
 * документа.
 */
private fun lineStartOffset(buffer: EditorBuffer, line: Int): Int {
    var offset = 0
    for (index in 0 until line.coerceIn(0, buffer.lineCount)) offset += buffer[index].length + 1
    return offset
}


/**
 * Ширина ячейки моноширинного текста для курсора-блока (S-047 FR-5, T-269):
 * advance ближайшего к [offset] символа, не являющегося `\n` (у переноса
 * нулевая ширина, в т.ч. на пустых строках и в конце строки). Поиск ограничен
 * ближайшим символом — O(run of newlines), не скан документа.
 */
private fun cellAdvance(layout: TextLayoutResult, text: CharSequence, offset: Int): Float {
    var index = offset
    while (index >= 0 && text[index] == '\n') index--
    if (index >= 0) return layout.getBoundingBox(index).width
    index = offset + 1
    while (index < text.length && text[index] == '\n') index++
    return if (index < text.length) layout.getBoundingBox(index).width else 0f
}

/**
 * Whether the windowed editor may apply an external sync now (T-158).
 *
 * External sync = bringing the field to the owner's ranges after a window
 * shift / selection restore / undo, plus the matching counter-scroll
 * correction. It must be deferred while the IME is composing
 * (`field.composition != null`): rewriting the field cancels the composing
 * text (ADR-0020 §4, risk T-155 §8.1). Pure decision so it is unit-testable
 * without an emulator.
 *
 * @param composing `true` while a composition is active
 * @param hasExternalWork there is sync work pending (new text, selection, window shift)
 */
internal fun shouldApplyWindowedSync(composing: Boolean, hasExternalWork: Boolean): Boolean =
    hasExternalWork && !composing

/** Visible logical line -> source line, never mixing the two line spaces (T-398 C-3). */
internal fun sourceLineAtVisibleLine(
    projection: VisibleProjection,
    visibleStarts: IntArray,
    localLine: Int,
    sourceLineOfOffset: (Int) -> Int,
): Int? {
    if (localLine !in 0 until visibleStarts.size - 1) return null
    val visibleStart = visibleStarts[localLine]
    if (!projection.isEmpty && visibleStart >= projection.visibleLength) return null
    return projection.visibleToSource(visibleStart, ProjectionAffinity.START)
        ?.let(sourceLineOfOffset)
}

/** A report may use only the immutable source buffer/version captured with its projection. */
internal fun sourceLineForScrollSample(
    sample: ScrollReportSample,
    visibleStarts: IntArray,
    localLine: Int,
    currentBuffer: EditorBuffer,
    currentEditCount: Long,
): Int? {
    if (sample.sourceBuffer !== currentBuffer ||
        sample.sourceEditCount != currentEditCount ||
        sample.projection.editCount != sample.sourceEditCount ||
        sample.projection.sourceLength != sample.sourceBuffer.editableLength
    ) {
        return null
    }
    return sourceLineAtVisibleLine(
        sample.projection,
        visibleStarts,
        localLine,
        sample.sourceBuffer::lineOfOffset,
    )
}

/** Source line -> exact visible logical line; hidden/outside lines have no anchor (T-398 C-3). */
internal fun visibleLineAtSourceLine(
    projection: VisibleProjection,
    sourceLineStart: Int,
    visibleStarts: IntArray,
): Int? {
    val visible = projection.sourceToVisible(sourceLineStart, ProjectionAffinity.START) ?: return null
    var local = logicalLineOfOffset(visibleStarts, visible)
    while (local > 0 && visibleStarts[local - 1] == visible) local--
    return local.takeIf { it in visibleStarts.indices && visibleStarts[it] == visible }
}

/**
 * T-376: viewport-top anchor of a scroll-driven window shift, captured BEFORE
 * the field rewrite. [absoluteLine] is the document line at the viewport top,
 * [fractionPx] the sub-line pixel fraction (wrapped lines keep their visual
 * position), [estimatedTargetPx] the counter-scroll value actually applied —
 * the correction effect compares the exact new-layout position against it.
 */
/**
 * T-376: one programmatic scroll of the single executor. [By] is a relative
 * delta. [CaretIntoView] brings the caret line into the viewport — computed
 * when its turn comes, after the counter-scrolls queued before it (T-387).
 */
private sealed interface ScrollCommand {
    data class By(val deltaPx: Int) : ScrollCommand

    class CaretIntoView(val offset: Int) : ScrollCommand
}

private data class ScrollAnchor(
    val absoluteLine: Int,
    val sourceBuffer: EditorBuffer,
    val sourceEditCount: Long,
    val fractionPx: Float,
    val estimatedTargetPx: Int,
)

/**
 * T-376: atomic (scroll, visible ranges, text, layout) sample of the scroll→window
 * collector — all values read in ONE snapshot so the pair can never desync
 * (the T-162 ratchet was a new scroll paired with an old window projection).
 */
internal data class ScrollReportSample(
    val scrollPx: Int,
    /** What the field shows, in source ranges: the window that owns the text. */
    val visible: List<SourceRange>,
    /** The exact projection paired with [visible] and [text] in this snapshot. */
    val projection: VisibleProjection,
    val sourceBuffer: EditorBuffer,
    val sourceEditCount: Long,
    val text: String,
    val composing: Boolean,
    val layout: TextLayoutResult?,
    /** The caret: compared with the one the viewport settled with. */
    val selection: TextRange,
    /** A window shift is still moving the viewport. */
    val settling: Boolean,
    val epoch: Int,
)

/**
 * T-376: logical-line start offsets of a field text, cached by identity.
 * `starts[l]` = offset of the first char of logical line `l`; the last entry
 * is `text.length` (the end boundary). Rebuilt only when the text instance
 * changes (a keystroke or a window rewrite), O(text) then O(log n) lookups.
 */
private class LogicalLineStartsCache {
    private var text: String? = null
    private var starts: IntArray = intArrayOf(0, 0)

    fun of(text: String): IntArray {
        if (text === this.text) return starts
        var newlines = 0
        for (index in text.indices) if (text[index] == '\n') newlines++
        val arr = IntArray(newlines + 2)
        var line = 1
        for (index in text.indices) {
            if (text[index] == '\n') arr[line++] = index + 1
        }
        arr[newlines + 1] = text.length
        this.text = text
        this.starts = arr
        return arr
    }
}

/** Logical line containing [offset] (binary search over [starts]). */
private fun logicalLineOfOffset(starts: IntArray, offset: Int): Int {
    var lo = 0
    var hi = starts.size - 1
    while (lo < hi) {
        val mid = (lo + hi + 1) / 2
        if (starts[mid] <= offset) lo = mid else hi = mid - 1
    }
    return lo
}

/** Visual line at pixel [y] of the text layout (binary search, `y >= 0`). */
private fun visualLineAt(layout: TextLayoutResult, y: Float): Int {
    var lo = 0
    var hi = layout.lineCount - 1
    while (lo < hi) {
        val mid = (lo + hi + 1) / 2
        if (layout.getLineTop(mid) <= y) lo = mid else hi = mid - 1
    }
    return lo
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
    /**
     * Absolute offsets of the tapped line (T-388): through the projection the
     * field showed when it was tapped — a fold or sparse joint is not an
     * offset of one window.
     */
    val absoluteStart: Int,
    val absoluteEnd: Int,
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
 * Заголовок, выбранный строчной M-x-командой org-schedule/org-deadline
 * (S-038 FR-E3, T-235): строка ПОЛНОГО буфера (не окна), тип даты и данные
 * для диалога (начальная дата, наличие записи для «Убрать дату»).
 */
private data class MxPlanningTarget(
    val headlineLine: Int,
    val type: PlanningDate.Type,
    val initialDate: LocalDate,
    val removable: Boolean,
)

/**
 * Командный DatePicker M-x редактора (S-038 FR-E3, паттерн FR-P4, T-235).
 *
 * Отдельный диалог от [PlanningDateDialog] (S-024 FR-D — правка существующей
 * planning-строки по тапу на timestamp, НЕ меняется). Начальная дата —
 * существующая запись этого типа или сегодня; «Убрать дату» — только при
 * наличии записи (аналог prefix-arg `C-u org-schedule`). Confirm/remove
 * сообщают наружу; запись в буфер делает VM одним изменением (FR-E3).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorMxPlanningDialog(
    type: PlanningDate.Type,
    initialDate: LocalDate,
    removable: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
    onRemove: () -> Unit,
) {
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
                    onConfirm(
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
            Row {
                if (removable) {
                    TextButton(
                        onClick = onRemove,
                        modifier = Modifier.testTag("editor-mx-planning-remove"),
                    ) {
                        Text(stringResource(R.string.outline_planning_remove))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.editor_date_picker_cancel))
                }
            }
        },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Text(
                text = stringResource(
                    if (type == PlanningDate.Type.SCHEDULED) {
                        R.string.outline_schedule_title
                    } else {
                        R.string.outline_deadline_title
                    },
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            DatePicker(
                state = dateState,
                modifier = Modifier.testTag("editor-mx-date-picker"),
            )
        }
    }
}

/** Как долго висит сообщение «под курсором нет заголовка» (FR-E3). */
private const val MX_NO_HEADLINE_TIMEOUT_MS: Long = 3000

/** Диапазон сужения, если он ещё укладывается в текущий буфер (D-14). */
private fun narrowedWindowOf(narrowing: EditorNarrowingState, lineCount: Int?): EditorWindow? {
    val window = narrowing.window ?: return null
    if (lineCount == null || lineCount <= 0) return null
    return window.takeIf { it.endExclusive <= lineCount }
}

/**
 * Единая строка статуса редактора (S-059 §7, ред. T-317).
 *
 * Одна monospace-строка у нижнего края контента, прямо над клавиатурой —
 * emacs-подобный mode line. Слева направо: флаги (`*` — есть несохранённые
 * правки), имя буфера, `(Org)`, позиция в буфере в процентах, «Сужено: …» и
 * «Mark · регион N»; справа — иконки отмены/повтора/сохранения (дискета).
 * Пустые сегменты не рендерятся, поэтому строка не растёт выше одной строки.
 *
 * Тап по имени буфера (или по «Сужено: …») при активном сужении показывает
 * весь файл — кнопка «Показать весь файл», которая раньше жила в верхнем
 * баннере (S-017 FR-7), переехала сюда.
 */
@Composable
private fun EditorStatusLine(
    fileName: String,
    dirty: Boolean,
    saving: Boolean,
    loading: Boolean,
    narrowing: EditorNarrowingState,
    mark: MarkState,
    /** S-064 FR-5: `mc:N` (0 — режим выключен, сегмент не рисуется). */
    mcCount: Int = 0,
    percent: Int?,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    onShowWholeFile: () -> Unit,
) {
    val style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val undoLabel = stringResource(R.string.editor_undo)
    val redoLabel = stringResource(R.string.editor_redo)
    val saveLabel = stringResource(R.string.editor_save)
    val showAllLabel = stringResource(R.string.outline_narrow_show_all)
    // «Сужено: …» — сегмент строки (S-017 FR-7 переехал из верхнего баннера);
    // тап по нему показывает весь файл, как прежняя кнопка «Показать весь файл».
    val narrowedLabel = if (narrowing.window != null) {
        stringResource(R.string.editor_narrow_banner, narrowing.title.orEmpty())
    } else {
        null
    }
    // Тап по строке снимает сужение/потерянный фокус — прежнее действие
    // кнопки «Показать весь файл» верхнего баннера (S-017 FR-7).
    val narrowed = narrowedLabel != null || narrowing.focusLost
    val markLabel = if (mark.active) {
        stringResource(R.string.editor_mark_region, mark.length)
    } else {
        null
    }
    val statusText = buildString {
        if (loading) {
            append(stringResource(R.string.editor_status_loading))
            append(' ')
        }
        append(fileName)
        append(' ')
        append(stringResource(R.string.editor_status_mode))
        if (!loading && percent != null) {
            append(' ')
            append(if (percent >= 100) "Bot" else "$percent%")
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp)
            .testTag("editor-status")
            // Тап по строке при сужении снимает его — прежнее действие верхнего
            // баннера («Показать весь файл»), без отдельной кнопки.
            .then(
                if (narrowed) {
                    Modifier.clickable {
                        AppLog.event("ui.editor.widen", attributes = mapOf("source" to "status"))
                        onShowWholeFile()
                    }
                } else {
                    Modifier
                },
            )
            // D-12 ревью: в «фокус потерян» кликабельная строка не содержит
            // сегмента «Сужено: …» — без подписи действие немое для TalkBack.
            .then(
                if (narrowed && narrowedLabel == null) {
                    Modifier.semantics { contentDescription = showAllLabel }
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = EditorStatus.flags(dirty),
            style = style,
            color = if (dirty) MaterialTheme.colorScheme.error else color,
            maxLines = 1,
            modifier = Modifier.testTag("editor-status-flags"),
        )
        Spacer(Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            // Сужение — собственный узел с прежним тегом баннера: строка
            // статуса заменила верхний баннер S-017, семантика сохраняется.
            narrowedLabel?.let { label ->
                Text(
                    text = label,
                    style = style,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor-narrow-banner")
                        .semantics {
                            contentDescription = "$label, $showAllLabel"
                        },
                )
            }
            Text(
                text = statusText,
                style = style,
                color = if (dirty) MaterialTheme.colorScheme.primary else color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor-status-text"),
            )
            // Mark/region — отдельный узел с прежним тегом modeline региона.
            markLabel?.let { label ->
                Text(
                    text = label,
                    style = style,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor-mark-modeline"),
                )
            }
            // S-064 FR-5 (T-364): `mc:N` рядом с Mark/Регион (N включает
            // master); отдельный узел — тесты/скриншоты читают индикатор.
            // m-2 (ревью M85): режим активен и при 1 курсоре (слияние fake) —
            // индикатор mc:1 жив, авто-выхода спека не предусматривает.
            if (mcCount > 0) {
                Text(
                    text = "mc:$mcCount",
                    style = style,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor-mc-modeline"),
                )
            }
        }
        IconButton(
            onClick = onUndo,
            enabled = canUndo && !saving,
            modifier = Modifier
                .testTag("editor-undo")
                .semantics { contentDescription = undoLabel },
        ) {
            Text(
                text = "↶",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Default,
            )
        }
        IconButton(
            onClick = onRedo,
            enabled = canRedo && !saving,
            modifier = Modifier
                .testTag("editor-redo")
                .semantics { contentDescription = redoLabel },
        ) {
            Text(
                text = "↷",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Default,
            )
        }
        // Сохранение — иконка «дискета»; disabled на чистом/сохраняющемся
        // буфере (T-029/T-030), как прежняя кнопка верхней панели.
        IconButton(
            onClick = onSave,
            enabled = dirty && !saving,
            modifier = Modifier
                .testTag("editor-save")
                .semantics { contentDescription = saveLabel },
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_editor_save),
                contentDescription = null,
            )
        }
    }
}

/**
 * Пояснение потерянного фокуса сужения (S-017 FR-9, T-103).
 *
 * Сам баннер «Сужено: …» и «Показать весь файл» переехали в единую строку
 * статуса (T-317); здесь остаётся только сообщение о сброшенном фокусе — оно
 * появляется один раз и не является постоянным сегментом строки.
 */
@Composable
private fun NarrowFocusLostBanner(narrowing: EditorNarrowingState) {
    if (!narrowing.focusLost) return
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
        )
    }
}
