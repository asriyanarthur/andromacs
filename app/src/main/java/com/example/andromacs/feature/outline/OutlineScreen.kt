package com.example.andromacs.feature.outline

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.editor.ClockEngine
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EmacsExportPath
import com.example.andromacs.core.parser.AgendaDateParser
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.io.link.ResolvedLink
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgLink
import com.example.andromacs.core.parser.OutlineEntry
import com.example.andromacs.core.parser.OutlineFilter
import com.example.andromacs.core.parser.OutlineNarrowing
import com.example.andromacs.core.parser.OutlineTree
import com.example.andromacs.core.parser.Planning
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.core.parser.TextFind
import com.example.andromacs.core.parser.FindResult
import com.example.andromacs.core.parser.RegexFind
import com.example.andromacs.core.parser.resolveFocus
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.clock.ClockFailure
import com.example.andromacs.feature.clock.ClockRepository
import com.example.andromacs.feature.export.EmacsExportDialogs
import com.example.andromacs.feature.export.EmacsExportPhase
import com.example.andromacs.feature.export.EmacsExportRepository
import com.example.andromacs.feature.export.EmacsExportViewModel
import com.example.andromacs.feature.links.IdLinkRepository
import com.example.andromacs.feature.links.IdResolution
import com.example.andromacs.core.keys.Binding
import com.example.andromacs.core.keys.Chord
import com.example.andromacs.core.keys.InputSource
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyMode
import com.example.andromacs.core.keys.Keymap
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.ui.keys.KeyHost
import com.example.andromacs.ui.keys.KeyHostController
import com.example.andromacs.ui.keys.animateScrollPage
import com.example.andromacs.ui.keys.panelKeysForward
import com.example.andromacs.feature.mx.MxCommand
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.mx.MxFab
import com.example.andromacs.feature.mx.MxPaletteSheet
import com.example.andromacs.feature.mx.MxQuickPanel
import com.example.andromacs.feature.occur.OccurController
import com.example.andromacs.feature.occur.OccurCorpus
import com.example.andromacs.feature.occur.OccurLauncher
import com.example.andromacs.feature.occur.OccurRegexDialog
import com.example.andromacs.feature.occur.OccurSource
import com.example.andromacs.feature.planning.PlanningFailure
import com.example.andromacs.feature.planning.PlanningRepository
import com.example.andromacs.feature.properties.PropertiesRepository
import com.example.andromacs.feature.todo.TodoCycleRepository
import com.example.andromacs.feature.todo.TodoFailure
import com.example.andromacs.ui.navigation.RightDrawerHost
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.scroll.MatchScrollPosition
import com.example.andromacs.ui.scroll.scrollRowToTopGap
import com.example.andromacs.ui.theme.AppMono
import com.example.andromacs.ui.theme.AndromacsTheme
import com.example.andromacs.ui.theme.LocalOrgFaces
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextLayoutResult
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.ListBuffer
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.keys.PageScroll
import com.example.andromacs.ui.list.tapColumn
import com.example.andromacs.ui.list.withPointRegionSpans

/**
 * Outline screen route (S-004 FR-7/FR-8, T-025).
 *
 * The ViewModel is keyed by path and reloads on entering the screen, so
 * reopening a file after a mirror sync shows fresh content. Folding state is
 * local to this screen (T-026 may persist it).
 */
@Composable
fun OutlineRoute(
    relativePath: String,
    repository: OutlineDocumentRepository,
    narrowingSession: NarrowingSession,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    /**
     * Cross-session folding persistence (S-046, T-264): the app-private
     * `andromacs-folding.el` store. `null` (previews/direct calls) keeps the
     * pre-S-046 in-session-only behaviour (FR-1 fallback = STARTUP).
     */
    foldingStore: FoldingStateStore? = null,
    /**
     * Быстрая панель-меню левого свайпа (S-038 FR-G3 ред. T-228): открытость
     * hoisted в AppRoot (паттерн S-039 FR-C5); дефолты — прямые вызовы/тесты.
     */
    quickPanelOpen: Boolean = false,
    onOpenQuickPanel: () -> Unit = {},
    onCloseQuickPanel: () -> Unit = {},
    /**
     * Inplace-панель «Найти» (S-043 FR-5, T-254): открытость hoisted в AppRoot
     * (паттерн quickPanelOpen); «Назад» закрывает её первой среди контекстных
     * действий (BackOutcome.CloseFindPanel). Дефолты — прямые вызовы/тесты.
     */
    findPanelOpen: Boolean = false,
    onOpenFindPanel: () -> Unit = {},
    onCloseFindPanel: () -> Unit = {},
    onSearch: (() -> Unit)? = null,
    initialStartLine: Int? = null,
    /**
     * `true` — [initialStartLine] narrows the tree on open; `false` — only a
     * scroll to the line (`S-032 FR-A1/FR-B2`).
     */
    initialFocus: Boolean = true,
    refreshKey: Int = 0,
    clockRepository: ClockRepository? = null,
    /** TODO/DONE cycle of the rows (S-037 FR-T1/T4, T-204). */
    todoCycleRepository: TodoCycleRepository? = null,
    /** SCHEDULED/DEADLINE editing of the rows (S-038 FR-P2, T-210). */
    planningRepository: PlanningRepository? = null,
    /**
     * `[[id:…]]` link resolution through the Room index (S-009 §18 FR-ID3/ID5,
     * T-234); `null` — every id resolves to «не найден» (direct calls/tests).
     */
    idLinkRepository: IdLinkRepository? = null,
    /**
     * `org-id-get-create` over the mirror + save pipeline (S-009 §18 FR-ID7,
     * T-236; wiring pattern of [idLinkRepository], T-234); `null` hides the
     * command from the M-x palette (as `onOpenAgenda = null`).
     */
    propertiesRepository: PropertiesRepository? = null,
    engine: (() -> EmacsEngine)? = null,
    onRefile: ((Headline) -> Unit)? = null,
    onProperties: ((Headline) -> Unit)? = null,
    onOpenFileLink: (path: String, startLine: Int?) -> Unit = { _, _ -> },
    /** «История версий» (S-035 FR-E): `null` hides the menu entry. */
    onOpenVersions: (() -> Unit)? = null,
    /**
     * «Повестка дня» (S-038 FR-T5): `null` hides the `org-agenda-list` command
     * from the M-x palette.
     */
    onOpenAgenda: (() -> Unit)? = null,
    /**
     * «Быстрая заметка» (S-038 FR-T5): `null` hides the `org-capture` command
     * from the M-x palette.
     */
    onOpenCapture: (() -> Unit)? = null,
    /**
     * Emacs-export (T-096, S-016 US-23): `null` hides the `org-export`
     * command. When present, the M-x command opens the export flow (format
     * choice → engine → SAF handoff); the engine-off case shows the FR-7
     * explanation.
     */
    exportRepository: EmacsExportRepository? = null,
    /**
     * The TODO keyword FALLBACK of the app (S-021 FR-7/FR-9 ред. M50, T-232):
     * the faces use the effective set of the open file (the VM resolves the
     * file's `#+TODO:` against this fallback); Loading/Error keep it.
     */
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    /**
     * Контекстное действие системной «Назад» для диспетчера навигации
     * (S-026 FR-3): сужение снимает сам экран (M21).
     */
    backGuard: ScreenBackGuard? = null,
    /**
     * Session buffer registry (S-041 FR-B5, T-238): the reload-skip probe and
     * the per-buffer folding/scroll cache. `null` (direct calls/tests) keeps
     * the pre-M54 always-reload behaviour.
     */
    bufferRegistry: BufferRegistry? = null,
    /**
     * Public occur entry (S-041 FR-O1, T-239): while the controller is
     * present the route renders the regex dialog and can run the scan over
     * the full raw text (narrowing limits the range, folding does NOT).
     * The M-x command `occur` (T-240) opens it through [onOccur];
     * instrumented/visual checks use the controller as a test hook.
     * `null` (direct calls/tests) — no occur.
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
    /**
     * Project-replace entry (S-044 FR-R2/FR-R3, T-257): the shared mirror
     * dispatcher (AppRoot opens the hoisted input dialog). `null` (direct
     * calls/tests) — the project commands are hidden (FR-T5 pattern).
     */
    onProjectReplace: ((Boolean) -> Unit)? = null,
    /**
     * Buffer-replace entry from the outline (S-044 FR-R4, T-265): opens the
     * editor of the same file at `startLine` with the replace input dialog in
     * the requested mode. `null` (direct calls/tests) — the buffer pair is
     * hidden (FR-T5 pattern).
     */
    onReplaceFromOutline: ((startLine: Int, regex: Boolean) -> Unit)? = null,
    /**
     * Clocktable entry (S-045 FR-C2.1, T-258): the shared dispatcher (AppRoot
     * opens the hoisted scope/block dialog). `null` (direct calls/tests) —
     * the command is hidden (FR-T5 pattern).
     */
    onClocktable: (() -> Unit)? = null,
    /**
     * Режим обрезки длинных строк (S-048 FR-3/FR-8, T-281): `true` — строки
     * outline без переноса + горизонтальный скролл, `false` — перенос 1:1.
     * Значение приходит из настроек (DataStore, паттерн редактора).
     */
    truncateLinesEnabled: Boolean = false,
    /**
     * M-x `toggle-truncate-lines` из outline (S-048 FR-1b, T-281): флип
     * настройки и запись в DataStore. Дефолт — no-op (прямые вызовы/тесты).
     */
    onToggleTruncateLines: () -> Unit = {},
    /**
     * Сессионный kill-ring приложения (S-059 NFR-2, T-322; S-061 T-352): `M-w`
     * outline кладёт копию символьного региона в общий ring (AppContainer),
     * откуда редактор вставляет `C-y`. `null` (прямые вызовы/тесты) — только
     * системный буфер, как у повестки до проводки.
     */
    killRing: KillRing? = null,
    modifier: Modifier = Modifier,
) {
    val viewModel: OutlineViewModel = viewModel(
        // `initialStartLine` is part of the key: opening the same file again at
        // a concrete headline (from search/agenda/link) must apply the focus
        // even if the file was already open in this screen session (S-020
        // FR-B5, S-012 FR-9). Without it the retained ViewModel keeps its
        // "focus applied once" state and the file opens unfocused.
        // `initialFocus` is a part of the key too: "Открыть" (no focus) and
        // "Открыть с фокусом" of the same line must not share a ViewModel
        // (S-032 FR-A1).
        key = "outline:$relativePath:$refreshKey:${initialStartLine ?: -1}:$initialFocus",
        factory = OutlineViewModel.factory(
            relativePath = relativePath,
            repository = repository,
            narrowingSession = narrowingSession,
            clockRepository = clockRepository,
            todoCycleRepository = todoCycleRepository,
            planningRepository = planningRepository,
            idLinkRepository = idLinkRepository,
            propertiesRepository = propertiesRepository,
            engine = engine,
            initialStartLine = initialStartLine,
            initialFocus = initialFocus,
            fallbackTodoKeywords = todoKeywords,
            bufferRegistry = bufferRegistry,
            foldingStore = foldingStore,
        ),
    )
    LaunchedEffect(relativePath, refreshKey) { viewModel.load() }
    // S-046 FR-3 (T-264): flush the in-memory folding snapshot to the `.el`
    // store on ON_STOP (leaving the file / background / kill) — best-effort,
    // the debounced write is the primary path.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.flushFoldingStore()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // S-041 FR-B5 (T-238): the scroll position comes back from the registry
    // cache when returning to the buffer; the snapshot (folding + scroll) is
    // taken when the outline leaves composition. The cache is keyed by path,
    // independent of the ViewModel key (refreshKey/startLine may differ).
    val cachedView = remember(relativePath) { bufferRegistry?.outlineState(relativePath) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = cachedView?.scrollIndex ?: 0,
        initialFirstVisibleItemScrollOffset = cachedView?.scrollOffset ?: 0,
    )
    DisposableEffect(relativePath, viewModel, listState) {
        onDispose {
            bufferRegistry?.saveOutlineView(
                relativePath,
                viewModel.folding.value,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
            )
        }
    }
    // Emacs-export ViewModel (T-096): only when the route exposes a
    // repository. Keyed by path; the engine lambda resolves the current
    // engine per call (a settings toggle is picked up automatically).
    val exportViewModel: EmacsExportViewModel? = if (exportRepository != null) {
        viewModel(
            key = "export:$relativePath",
            factory = EmacsExportViewModel.factory(exportRepository, engine, relativePath),
        )
    } else {
        null
    }
    val state by viewModel.state.collectAsState()
    // T-232 (S-021 FR-7): the faces are painted with the effective set of the
    // open file (its #+TODO: → the route fallback), not the global setting.
    val fileTodoKeywords by viewModel.todoKeywords.collectAsState()
    val folding by viewModel.folding.collectAsState()
    val narrowing by viewModel.narrowing.collectAsState()
    val focusLost by viewModel.focusLost.collectAsState()
    val clockTotals by viewModel.clockTotals.collectAsState()
    val clockFailure by viewModel.clockFailure.collectAsState()
    val todoFailure by viewModel.todoFailure.collectAsState()
    val planningFailure by viewModel.planningFailure.collectAsState()
    // T-236 (S-009 §18 FR-ID7): «already has an ID» / create failure banner.
    val idCreateNotice by viewModel.idCreateNotice.collectAsState()
    val queryState by viewModel.queryState.collectAsState()
    // S-036: the visible rows live in the VM (T-198).
    val rows by viewModel.rows.collectAsState()
    // S-038 FR-T2 (T-209): the heading command waiting for a tapped row.
    val pendingCommandId by viewModel.pendingCommandId.collectAsState()
    // Hoisted out of the click lambda: querying resources via LocalContext inside
    // a composition callback is a lint error (LocalContextGetResourceValueCall).
    val linkNotFound = stringResource(R.string.outline_link_not_found)
    val linkExternal = stringResource(R.string.outline_link_external)
    val linkIdNotFound = stringResource(R.string.outline_link_id_not_found)
    val linkInvalid = stringResource(R.string.outline_link_invalid)
    val clipboard = LocalClipboardManager.current
    var linkDialog by remember { mutableStateOf<OutlineLinkDialog?>(null) }
    var scrollTarget by remember { mutableStateOf<Int?>(null) }
    // S-043 FR-8 (T-253): a widen (banner «Показать весь файл», M-x widen,
    // long-press on the focused headline) leaves the 0-based line of the task
    // in the VM — pipe it into the existing one-shot scroll target so the full
    // list stays on that task. Consumed right away: a re-entered screen never
    // replays an old anchor (the one-shot guards of OutlineContent/T-244 stay
    // untouched).
    val widenScrollAnchor by viewModel.scrollAnchor.collectAsState()
    LaunchedEffect(widenScrollAnchor) {
        val line = widenScrollAnchor ?: return@LaunchedEffect
        scrollTarget = line
        viewModel.consumeScrollAnchor()
    }
    // T-234 (S-009 §18 FR-ID5): the id lookup is a suspend index query — it
    // runs in the screen's scope, the click lambda stays non-suspending.
    val linkScope = rememberCoroutineScope()

    val onLinkClick: (OrgLink) -> Unit = { link ->
        when (val resolved = viewModel.resolveLink(link)) {
            is ResolvedLink.File -> {
                if (resolved.path == relativePath) {
                    val line = resolved.line
                        ?: resolved.heading?.let(viewModel::headlineLine)
                    if (line != null) {
                        scrollTarget = line
                    } else {
                        linkDialog = OutlineLinkDialog(
                            linkNotFound,
                        )
                    }
                } else {
                    AppLog.event(
                        "ui.outline.link_open",
                        attributes = buildMap {
                            put("file", resolved.path)
                            resolved.line?.let { put("line", it.toString()) }
                        },
                    )
                    onOpenFileLink(resolved.path, resolved.line)
                }
            }

            is ResolvedLink.Internal -> {
                val line = viewModel.headlineLine(resolved.heading)
                if (line != null) {
                    scrollTarget = line
                } else {
                    linkDialog = OutlineLinkDialog(
                        linkNotFound,
                    )
                }
            }

            is ResolvedLink.External -> linkDialog = OutlineLinkDialog(
                message = linkExternal,
                copyText = resolved.url,
            )

            is ResolvedLink.Id -> linkScope.launch {
                // T-234 (S-009 §18 FR-ID5): Found in the current file — the
                // existing scroll mechanism; another file — the existing
                // typed-navigation callback; NotFound (unknown id or a stale
                // index) — the explanation dialog, never a crash.
                when (val resolution = viewModel.resolveIdLink(resolved.id)) {
                    is IdResolution.Found -> {
                        if (resolution.filePath == relativePath) {
                            scrollTarget = resolution.startLine
                        } else {
                            onOpenFileLink(resolution.filePath, resolution.startLine)
                        }
                    }

                    IdResolution.NotFound -> linkDialog = OutlineLinkDialog(
                        linkIdNotFound,
                    )
                }
            }

            is ResolvedLink.Invalid -> linkDialog = OutlineLinkDialog(
                linkInvalid,
            )
        }
    }

    // The top-bar button always leaves the file. The system Back unwinds the
    // narrowing first: with an active narrowing (focus after a long press on a
    // row or a filter from the menu) it cancels it instead of leaving the file
    // (S-019 FR-7); the next Back leaves the file.
    val loggedBack = {
        AppLog.event("ui.outline.back")
        onBack()
    }
    // Системная «Назад» — единственный диспетчер в корне (S-026 FR-3): экран
    // сообщает, что сужение активно, и снимает его сам (M21); без сужения
    // диспетчер снимает экран.
    SideEffect {
        // S-038 FR-T3/§8: an active «tap a row» mode is also handled by the
        // screen — Back clears the pending command first, then the narrowing,
        // and only the third press leaves the file.
        backGuard?.active = narrowing.isActive || pendingCommandId != null
        backGuard?.requestBack = {
            // S-038 FR-T3 (T-209): the «tap a row» mode is left before the
            // narrowing is cancelled; the next Back widens the file as before.
            if (viewModel.pendingCommandId.value != null) {
                viewModel.setPendingCommand(null)
            } else if (viewModel.cancelNarrowing()) {
                AppLog.event(
                    "ui.outline.narrow_cancel",
                    attributes = mapOf("file" to relativePath),
                )
            }
        }
    }
    val loggedEdit = {
        AppLog.event("ui.outline.edit")
        onEdit()
    }
    OutlineScreen(
        relativePath = relativePath,
        state = state,
        folding = folding,
        onToggleFolding = viewModel::toggleFolding,
        onCollapseAll = viewModel::collapseAll,
        onExpandAll = viewModel::expandAll,
        narrowing = narrowing,
        focusLost = focusLost,
        onSetFilter = viewModel::setFilter,
        onClearNarrowing = viewModel::clearNarrowing,
        onToggleFocus = viewModel::toggleFocus,
        onBack = loggedBack,
        onEdit = loggedEdit,
        onOpenDrawer = onOpenDrawer,
        quickPanelOpen = quickPanelOpen,
        onOpenQuickPanel = onOpenQuickPanel,
        onCloseQuickPanel = onCloseQuickPanel,
        findPanelOpen = findPanelOpen,
        onOpenFindPanel = onOpenFindPanel,
        onCloseFindPanel = onCloseFindPanel,
        onSearch = onSearch,
        onRetry = viewModel::retry,
        initialStartLine = initialStartLine,
        // S-048 FR-8 (T-281): режим обрезки строк просмотра — та же настройка,
        // что у редактора; переключение из M-x пишет в DataStore.
        truncateLinesEnabled = truncateLinesEnabled,
        onToggleTruncateLines = onToggleTruncateLines,
        todoKeywords = fileTodoKeywords,
        onRefile = onRefile,
        onProperties = onProperties,
        clockTotals = clockTotals,
        clockFailure = clockFailure,
        onClockIn = viewModel::clockIn,
        onClockOut = viewModel::clockOut,
        todoFailure = todoFailure,
        onCycleTodo = viewModel::cycleTodoKeyword,
        planningFailure = planningFailure,
        onSetPlanning = viewModel::setPlanning,
        idCreateNotice = idCreateNotice,
        // T-236: the command exists only while the route exposes the
        // repository (FR-T5 pattern of onOpenAgenda).
        onCreateId = if (propertiesRepository != null) viewModel::createId else null,
        onLinkClick = onLinkClick,
        engineQuery = queryState,
        onRunEngineQuery = viewModel::runEngineQuery,
        onClearEngineQuery = viewModel::clearEngineQuery,
        onOpenEngineResult = { line -> scrollTarget = line },
        scrollTarget = scrollTarget,
        linkDialog = linkDialog,
        onDismissLinkDialog = { linkDialog = null },
        onCopyLink = { text -> clipboard.setText(AnnotatedString(text)) },
        onOpenVersions = onOpenVersions,
        rows = rows,
        pendingCommandId = pendingCommandId,
        onSetPendingCommand = viewModel::setPendingCommand,
        onOpenAgenda = onOpenAgenda,
        onOpenCapture = onOpenCapture,
        onExport = exportViewModel?.let { vm -> { vm.start() } },
        // S-041 FR-O1 (T-239): the M-x `occur` entry (wired by T-240).
        onOccur = occurController?.let { controller -> { controller.open() } },
        // S-041 FR-M2 (T-240): the buffer commands reach the AppRoot sheet
        // and the kill pipeline through the route callbacks.
        onSwitchToBuffer = onSwitchToBuffer,
        onKillBuffer = onKillBuffer,
        // S-044 FR-R2/FR-R3 (T-257): общий диспетчер проект-замены.
        onProjectReplace = onProjectReplace,
        // S-044 FR-R4 (T-265): вход буферной пары — редактор + автодиалог.
        onReplaceFromOutline = onReplaceFromOutline,
        // S-045 FR-C2.1 (T-258): общий диспетчер org-clocktable.
        onClocktable = onClocktable,
        listState = listState,
        killRing = killRing,
        modifier = modifier,
    )

    // Emacs-export flow (T-096, S-016 US-23): the dialogs and the SAF
    // ACTION_CREATE_DOCUMENT handoff live here, next to the outline. The
    // ViewModel is keyed by path so reopening a file starts a fresh flow.
    if (exportViewModel != null) {
        val exportState by exportViewModel.state.collectAsState()
        // SAF launchers: one per mime type. The system dialog returns the
        // created document Uri (null on cancel) to the ViewModel.
        val htmlSafLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("text/html"),
        ) { uri -> exportViewModel.onSafResult(uri) }
        val txtSafLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("text/plain"),
        ) { uri -> exportViewModel.onSafResult(uri) }
        // Launch the system dialog once per safRequest. The handled counter
        // is rememberSaveable so a rotation does not launch it a second time
        // (the pending result is redelivered to the re-registered launcher).
        // Keyed by path: the export ViewModel is per-file, so switching files
        // resets the counter along with it.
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

    // S-041 FR-O1/O2 (T-239): the regex dialog and the scan over the FULL
    // raw text — folding does not limit the corpus; an active narrowing
    // focus limits the line range (resolved against the current document
    // model). The launcher cancels a previous run; the screen scope cancels
    // an unfinished scan when the outline is left.
    val occurLauncher = remember(bufferRegistry) {
        bufferRegistry?.let { registry -> OccurLauncher(registry) }
    }
    if (occurController != null && occurLauncher != null && occurController.dialogOpen) {
        var occurError by remember { mutableStateOf<String?>(null) }
        val occurScope = rememberCoroutineScope()
        OccurRegexDialog(
            initialQuery = bufferRegistry?.lastOccurQuery ?: "",
            error = occurError,
            canRun = state is OutlineState.Loaded,
            onRun = { query ->
                val loaded = viewModel.state.value as? OutlineState.Loaded
                if (loaded != null) {
                    val lines = loaded.rawText.lines()
                    val range = OccurCorpus.narrowedRange(
                        document = loaded.document,
                        focus = narrowingSession.current(relativePath).focus,
                    )
                    occurLauncher.run(
                        scope = occurScope,
                        source = OccurSource(
                            path = relativePath,
                            view = BufferView.OUTLINE,
                            lines = lines,
                            startIndex = range?.first ?: 0,
                            endIndex = range?.let { it.last + 1 } ?: lines.size,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutlineScreen(
    relativePath: String,
    state: OutlineState,
    onBack: () -> Unit,
    folding: FoldingState = FoldingState(),
    onToggleFolding: (Headline) -> Unit = {},
    onCollapseAll: () -> Unit = {},
    onExpandAll: () -> Unit = {},
    narrowing: OutlineNarrowing = OutlineNarrowing(),
    focusLost: Boolean = false,
    onSetFilter: (OutlineFilter) -> Unit = {},
    onClearNarrowing: () -> Unit = {},
    onToggleFocus: (Headline) -> Unit = {},
    onEdit: (() -> Unit)? = null,
    onOpenDrawer: (() -> Unit)? = null,
    /**
     * Быстрая панель-меню левого свайпа (S-038 FR-G3 ред. T-228): открытость
     * hoisted в AppRoot (паттерн S-039 FR-C5); дефолты — прямые вызовы/тесты.
     */
    quickPanelOpen: Boolean = false,
    onOpenQuickPanel: () -> Unit = {},
    onCloseQuickPanel: () -> Unit = {},
    /**
     * Inplace-панель «Найти» (S-043 FR-5, T-254): открытость hoisted в AppRoot
     * (паттерн quickPanelOpen); «Назад» закрывает её первой (CloseFindPanel).
     * Дефолты — прямые вызовы/тесты (панель не открывается без колбэка).
     */
    findPanelOpen: Boolean = false,
    onOpenFindPanel: () -> Unit = {},
    onCloseFindPanel: () -> Unit = {},
    onSearch: (() -> Unit)? = null,
    onRetry: () -> Unit = {},
    initialStartLine: Int? = null,
    /**
     * The effective TODO keyword set of the open file (S-021 FR-7 ред. M50,
     * T-232): its done keywords get the `DONE` face. The route supplies the
     * VM-resolved set (file `#+TODO:` → app fallback); direct calls/tests may
     * pass any set.
     */
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    onRefile: ((Headline) -> Unit)? = null,
    onProperties: ((Headline) -> Unit)? = null,
    clockTotals: Map<Int, Duration> = emptyMap(),
    clockFailure: ClockFailure? = null,
    onClockIn: ((Headline) -> Unit)? = null,
    onClockOut: (() -> Unit)? = null,
    /** Последняя ошибка TODO/DONE-цикла (S-037 FR-T5). */
    todoFailure: TodoFailure? = null,
    /** Пункт «Переключить TODO/DONE» в меню строки (S-037 FR-T1); `null` — скрыт. */
    onCycleTodo: ((Headline) -> Unit)? = null,
    /** Последняя ошибка SCHEDULED/DEADLINE-правки (S-038 FR-P3). */
    planningFailure: PlanningFailure? = null,
    /**
     * Applies `org-schedule`/`org-deadline` to a headline: a `null` date removes
     * the entry (S-038 FR-P3; `null` callback — the commands are no-ops).
     */
    onSetPlanning: ((Headline, PlanningDate.Type, LocalDate?) -> Unit)? = null,
    /** Last `org-id-get-create` outcome for the banner (S-009 §18 FR-ID7, T-236). */
    idCreateNotice: IdCreateNotice? = null,
    /**
     * `org-id-get-create` (S-009 §18 FR-ID7, T-236): creates the `:ID:`
     * property of a headline only when absent; `null` — the command is not
     * shown (the route has no properties repository).
     */
    onCreateId: ((Headline) -> Unit)? = null,
    onLinkClick: (OrgLink) -> Unit = {},
    engineQuery: OutlineQueryState = OutlineQueryState.Idle,
    onRunEngineQuery: (String) -> Unit = {},
    onClearEngineQuery: () -> Unit = {},
    onOpenEngineResult: (Int) -> Unit = {},
    scrollTarget: Int? = null,
    linkDialog: OutlineLinkDialog? = null,
    onDismissLinkDialog: () -> Unit = {},
    onCopyLink: (String) -> Unit = {},
    /** «История версий»: `null` — пункт скрыт (история недоступна, S-035 FR-E). */
    onOpenVersions: (() -> Unit)? = null,
    /**
     * Visible rows of the loaded outline. The list is computed by the
     * ViewModel (T-198: flatten/narrow measures live there); the screen
     * only draws it.
     */
    rows: List<OutlineEntry> = emptyList(),
    /**
     * The M-x heading command waiting for a tapped row (S-038 FR-T2, T-209);
     * `null` — the outline is not in the «tap a row» mode.
     */
    pendingCommandId: String? = null,
    /** Enters/leaves the «tap a row» mode of [pendingCommandId]. */
    onSetPendingCommand: (String?) -> Unit = {},
    /** `org-agenda-list` (S-038 FR-T5): `null` — the command is not shown. */
    onOpenAgenda: (() -> Unit)? = null,
    /** `org-capture` (S-038 FR-T5): `null` — the command is not shown. */
    onOpenCapture: (() -> Unit)? = null,
    /**
     * `org-export` (T-096, S-016 US-23): `null` — the command is not shown.
     * The engine-off case is handled by the export flow itself (FR-7: the
     * command opens an explanation instead of exporting).
     */
    onExport: (() -> Unit)? = null,
    /**
     * Public occur entry of the outline (S-041 FR-O1, T-239): the M-x
     * `occur` command (T-240) calls this to open the regex dialog; `null` —
     * the command is not shown (the route has no occur controller).
     */
    onOccur: (() -> Unit)? = null,
    /**
     * `switch-to-buffer` (S-041 FR-M2, T-240): opens the buffer-list sheet.
     * The command is always visible (FR-M3); `null` — a no-op (direct
     * calls/tests without the AppRoot sheet).
     */
    onSwitchToBuffer: (() -> Unit)? = null,
    /**
     * `kill-buffer` (S-041 FR-M2, T-240): kills the current buffer (the
     * AppRoot dirty dialog of T-238). Always visible (FR-M3); `null` — no-op.
     */
    onKillBuffer: (() -> Unit)? = null,
    /**
     * Project-replace (S-044 FR-R2/FR-R3, T-257): `null` — the project
     * commands are hidden (FR-T5); the callback opens the hoisted input
     * dialog of the shared session (`true` — regex mode).
     */
    onProjectReplace: ((Boolean) -> Unit)? = null,
    /**
     * Buffer-replace from the outline (S-044 FR-R4, T-265): `null` — the
     * buffer pair is hidden (FR-T5); the callback opens the editor of the
     * same file at the given 0-based line with the replace input dialog
     * (`regex` — regexp mode).
     */
    onReplaceFromOutline: ((startLine: Int, regex: Boolean) -> Unit)? = null,
    /**
     * Clocktable entry (S-045 FR-C2.1, T-258): `null` — the command is hidden
     * (FR-T5); the callback opens the hoisted scope/block dialog.
     */
    onClocktable: (() -> Unit)? = null,
    /**
     * Scroll state of the outline list (S-041 FR-B5, T-238): the route hoists
     * it to restore the cached position and snapshot it on dispose. Direct
     * calls/tests get a fresh state (the pre-M54 behaviour).
     */
    listState: LazyListState = rememberLazyListState(),
    /**
     * Режим обрезки длинных строк (S-048 FR-8, T-281): `true` — raw-строки
     * строк без переноса + горизонтальный скролл; `false` — перенос 1:1.
     */
    truncateLinesEnabled: Boolean = false,
    /** M-x `toggle-truncate-lines` из outline (S-048 FR-1b, T-281). */
    onToggleTruncateLines: () -> Unit = {},
    /**
     * Сессионный kill-ring (S-059 NFR-2, T-322; S-061 T-352): `M-w` outline
     * кладёт символьный регион в общий ring. `null` — только системный буфер.
     */
    killRing: KillRing? = null,
    modifier: Modifier = Modifier,
) {
    var engineDialogOpen by remember { mutableStateOf(false) }
    var narrowDialogOpen by remember { mutableStateOf(false) }
    // S-037 FR-S1/FR-S5; ред. S-043 FR-5 (T-254): the panel OPENNESS is hoisted
    // in AppRoot ([findPanelOpen], the quickPanelOpen pattern) so the single
    // root «Назад» dispatcher closes it first (BackOutcome.CloseFindPanel).
    // The query and the substring/regex mode stay the screen's
    // (`rememberSaveable`); closing the panel clears the query, so the
    // highlight disappears.
    val findOpen = findPanelOpen
    var findQuery by rememberSaveable { mutableStateOf("") }
    var findRegexMode by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(findOpen) {
        if (!findOpen) findQuery = ""
    }
    val loadedDocument = (state as? OutlineState.Loaded)?.document

    // ------------------------------------------------------------------
    // T-244 (M54 dogfood-3): one-shot scroll effects.
    // ------------------------------------------------------------------
    // The flags live HERE (not in OutlineContent) so a reload
    // (Loaded→Loading→Loaded) does not re-apply them, while a new composition
    // (re-entering the screen) resets them. Folding/filter changes and reloads
    // re-emit `rows` but must NOT yank the scroll back to the opening target.
    var initialScrollApplied by remember(relativePath, initialStartLine) {
        mutableStateOf(false)
    }
    LaunchedEffect(rows, initialStartLine, relativePath) {
        if (initialScrollApplied || initialStartLine == null || rows.isEmpty()) {
            return@LaunchedEffect
        }
        initialScrollApplied = true
        val index = rows.indexOfFirst { entry ->
            entry.headline.startLine >= initialStartLine
        }.let { found -> if (found >= 0) found else rows.lastIndex }
        listState.scrollToItem(index)
    }
    // An explicit jump (link / search / engine result) scrolls once per NEW
    // target; later `rows` changes do not re-jump to the already-applied target.
    var appliedScrollTarget by remember(relativePath) { mutableStateOf<Int?>(null) }
    LaunchedEffect(scrollTarget, rows, relativePath) {
        val target = scrollTarget ?: return@LaunchedEffect
        if (rows.isEmpty() || target == appliedScrollTarget) return@LaunchedEffect
        appliedScrollTarget = target
        val index = rows.indexOfFirst { entry -> entry.headline.startLine >= target }
            .let { found -> if (found >= 0) found else rows.lastIndex }
        listState.animateScrollToItem(index)
    }

    // ------------------------------------------------------------------
    // M-x palette (S-038, T-209)
    // ------------------------------------------------------------------
    // FR-T5: a navigation command exists only while the route exposes its
    // callback (same rule as «История версий» in S-035 FR-E). S-041 FR-M3
    // (ред. M54, T-240): the buffer commands (list-buffers/switch-to-buffer/
    // kill-buffer) are ALWAYS visible — a null callback is a no-op, not a
    // hidden item; `occur` follows FR-T5 (no controller — no command).
    val mxCommands = remember(onOpenAgenda, onOpenCapture, onExport, onCreateId, onOccur, onClockOut, onOpenVersions, onProjectReplace, onReplaceFromOutline, onClocktable) {
        MxCommands.ALL.filter { command ->
            when (command.id) {
                MxCommands.ORG_AGENDA_LIST -> onOpenAgenda != null
                MxCommands.ORG_CAPTURE -> onOpenCapture != null
                MxCommands.ORG_EXPORT -> onExport != null
                MxCommands.ORG_ID_GET_CREATE -> onCreateId != null
                MxCommands.OCCUR -> onOccur != null
                // S-043 FR-9/FR-10 (T-255): бывшие ⋮-пункты — по живому колбэку
                // (FR-T5, как «История версий» в S-035 FR-E): clock-out скрыт
                // без колбэка, история версий — без доступной истории.
                MxCommands.ORG_CLOCK_OUT -> onClockOut != null
                MxCommands.ORG_VERSION_HISTORY -> onOpenVersions != null
                // S-044 FR-R2/FR-R3 (T-257): проект-пара — по живому диспетчеру.
                MxCommands.PROJECT_REPLACE,
                MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
                -> onProjectReplace != null
                // S-044 FR-R4 (T-265): буферная пара — по живому переходу
                // в редактор (без него команда была бы мёртвой, FR-T5).
                MxCommands.QUERY_REPLACE,
                MxCommands.QUERY_REPLACE_REGEXP,
                -> onReplaceFromOutline != null
                // S-045 FR-C2.1 (T-258): org-clocktable — по живому диспетчеру.
                MxCommands.ORG_CLOCKTABLE -> onClocktable != null
                else -> true
            }
        }
    }
    var mxSheetOpen by rememberSaveable { mutableStateOf(false) }
    // S-038 FR-P4 (T-210): the headline and the planning type of the open
    // DatePicker. A plain `remember` on purpose — the parsed [Headline] carries
    // live rows, so it is re-taken from the tapped row each time; a rotation
    // closes the dialog instead of showing a stale headline.
    var planningTarget by remember {
        mutableStateOf<Pair<Headline, PlanningDate.Type>?>(null)
    }
    // FR-T1: the target of a heading command is the re-resolved narrowing
    // focus — the very headline the rows highlight. A focus that no longer
    // resolves is no target at all (S-038 §8): the «tap a row» mode is used.
    val mxFocusTarget: Headline? = remember(loadedDocument, narrowing.focus) {
        val document = loadedDocument
        val focus = narrowing.focus
        if (document != null && focus != null) {
            resolveFocus(document.roots, focus)
        } else {
            null
        }
    }
    val mxFileCommand: (String) -> Unit = { id ->
        when (id) {
            MxCommands.ORG_CLOCK_OUT -> onClockOut?.invoke()
            MxCommands.OUTLINE_HIDE_SUBALL -> onCollapseAll()
            MxCommands.ORG_SHOW_SUBALL -> onExpandAll()
            // FR-T4: without a narrowing `clearNarrowing` is a no-op.
            MxCommands.WIDEN -> onClearNarrowing()
            MxCommands.ISEARCH_FORWARD -> onOpenFindPanel()
            MxCommands.ORG_MATCH_SPARSE_TREE -> narrowDialogOpen = true
            // S-043 FR-9/FR-10 (T-255): бывшие ⋮-команды — диспетчеры M-x.
            MxCommands.ORG_QUERY -> engineDialogOpen = true
            MxCommands.ORG_VERSION_HISTORY -> onOpenVersions?.invoke()
            MxCommands.ORG_AGENDA_LIST -> onOpenAgenda?.invoke()
            MxCommands.ORG_CAPTURE -> onOpenCapture?.invoke()
            MxCommands.ORG_EXPORT -> onExport?.invoke()
            // S-041 FR-M2 (ред. M54, T-240): occur opens the regex dialog of
            // T-239; list-buffers opens the left panel (null on a wide screen
            // — the permanent drawer already shows the buffers, no-op);
            // switch-to-buffer opens the buffer sheet; kill-buffer kills the
            // current buffer (the AppRoot dirty dialog of T-238).
            MxCommands.OCCUR -> onOccur?.invoke()
            MxCommands.LIST_BUFFERS -> onOpenDrawer?.invoke()
            MxCommands.SWITCH_TO_BUFFER -> onSwitchToBuffer?.invoke()
            MxCommands.KILL_BUFFER -> onKillBuffer?.invoke()
            // S-048 FR-1b/FR-8 (T-281): режим обрезки строк — общий для
            // outline и редактора (запись в DataStore делает AppRoot).
            MxCommands.TOGGLE_TRUNCATE_LINES -> onToggleTruncateLines()
            // S-044 FR-R2/FR-R3 (T-257): проект-замена — общий диспетчер
            // зеркала (диалог ввода hoisted в AppRoot).
            MxCommands.PROJECT_REPLACE -> onProjectReplace?.invoke(false)
            MxCommands.PROJECT_QUERY_REPLACE_REGEXP -> onProjectReplace?.invoke(true)
            // S-044 FR-R4 (T-265): буферная пара из outline — редактор того же
            // файла на верхней видимой строке + автодиалог замены. Строка
            // считается В МОМЕНТ ТАПА (не в remember): курсор просмотра мог
            // сместиться; fallback — якорь сужения, затем 0.
            MxCommands.QUERY_REPLACE,
            MxCommands.QUERY_REPLACE_REGEXP,
            -> {
                val regex = id == MxCommands.QUERY_REPLACE_REGEXP
                val startLine = rows.getOrNull(listState.firstVisibleItemIndex)
                    ?.headline?.startLine
                    ?: narrowing.focus?.startLine
                    ?: 0
                onReplaceFromOutline?.invoke(startLine, regex)
            }
            // S-045 FR-C2.1 (T-258): org-clocktable — общий диспетчер
            // (диалог scope/block hoisted в AppRoot).
            MxCommands.ORG_CLOCKTABLE -> onClocktable?.invoke()
        }
    }
    val mxHeadingCommand: (String, Headline) -> Unit = { id, headline ->
        when (id) {
            MxCommands.ORG_TODO -> onCycleTodo?.invoke(headline)
            MxCommands.ORG_CLOCK_IN -> onClockIn?.invoke(headline)
            MxCommands.ORG_REFILE -> onRefile?.invoke(headline)
            MxCommands.ORG_SET_PROPERTY -> onProperties?.invoke(headline)
            // T-236 (FR-ID7): the VM checks the ID key (ignoreCase) and writes
            // through the save pipeline only when absent (existing ID is never
            // touched).
            MxCommands.ORG_ID_GET_CREATE -> onCreateId?.invoke(headline)
            // FR-T4: the focus is already on this headline → no-op; the
            // command never widens the file (`toggleFocus` only when it is not
            // the focused headline).
            MxCommands.ORG_NARROW_TO_SUBTREE ->
                if (mxFocusTarget?.startLine != headline.startLine) onToggleFocus(headline)
            MxCommands.ORG_CYCLE -> onToggleFolding(headline)
            // FR-P4 (T-210): the dialog is opened by this screen; the actual
            // write happens only on OK / «Убрать дату».
            MxCommands.ORG_SCHEDULE -> planningTarget = headline to PlanningDate.Type.SCHEDULED
            MxCommands.ORG_DEADLINE -> planningTarget = headline to PlanningDate.Type.DEADLINE
        }
    }
    val logMxCommand: (String, String) -> Unit = { id, target ->
        AppLog.event(
            "ui.mx.command",
            attributes = mapOf("id" to id, "target" to target),
        )
    }
    // One dispatcher for the whole palette (S-038 FR-M4/FR-T1/T2): file
    // commands run at once, heading commands run on the narrowing focus or put
    // the outline into the «tap a row» mode when there is no usable focus.
    val runMxCommand: (MxCommand) -> Unit = { command ->
        when (command.kind) {
            MxCommand.Kind.FILE -> {
                onSetPendingCommand(null)
                mxFileCommand(command.id)
                // S-041 FR-M2 (ред. M54, T-240): управление буферами —
                // target=buffer; occur сканирует текст файла (как isearch) —
                // target=file. Запрос палитры не логируется (FR-M4).
                val target = when (command.id) {
                    MxCommands.LIST_BUFFERS,
                    MxCommands.SWITCH_TO_BUFFER,
                    MxCommands.KILL_BUFFER,
                    -> MX_TARGET_BUFFER
                    else -> MX_TARGET_FILE
                }
                logMxCommand(command.id, target)
            }
            MxCommand.Kind.HEADING -> {
                val target = mxFocusTarget
                if (target != null) {
                    mxHeadingCommand(command.id, target)
                    onSetPendingCommand(null)
                    logMxCommand(command.id, MX_TARGET_NARROW_FOCUS)
                } else {
                    onSetPendingCommand(command.id)
                }
            }
        }
    }
    // FR-T2: in the «tap a row» mode a short tap on a row runs the waiting
    // command on its headline instead of opening the row menu.
    val runPendingOnRow: (Headline) -> Unit = { headline ->
        val id = pendingCommandId
        if (id != null) {
            mxHeadingCommand(id, headline)
            onSetPendingCommand(null)
            logMxCommand(id, MX_TARGET_ROW)
        }
    }

    if (narrowDialogOpen && loadedDocument != null) {
        val availableTodo = remember(loadedDocument) { todoKeywordsOf(loadedDocument) }
        val availableTags = remember(loadedDocument) { tagsOf(loadedDocument) }
        NarrowingDialog(
            filter = narrowing.filter,
            todoKeywords = availableTodo,
            tags = availableTags,
            onApply = { filter ->
                narrowDialogOpen = false
                onSetFilter(filter)
            },
            onReset = { onSetFilter(OutlineFilter()) },
            onClose = { narrowDialogOpen = false },
        )
    }

    if (engineDialogOpen) {
        EngineQueryDialog(
            state = engineQuery,
            onRun = { text ->
                AppLog.event("ui.outline.query_run")
                onRunEngineQuery(text)
            },
            onClose = {
                engineDialogOpen = false
                onClearEngineQuery()
            },
            onReset = onClearEngineQuery,
            onOpenResult = { line ->
                engineDialogOpen = false
                onClearEngineQuery()
                onOpenEngineResult(line)
            },
        )
    }

    linkDialog?.let { dialog ->
        AlertDialog(
            onDismissRequest = onDismissLinkDialog,
            text = { Text(text = dialog.message) },
            confirmButton = {
                if (dialog.copyText != null) {
                    TextButton(
                        onClick = {
                            onCopyLink(dialog.copyText)
                            onDismissLinkDialog()
                        },
                        modifier = Modifier.testTag("outline-link-copy"),
                    ) {
                        Text(text = stringResource(R.string.outline_link_copy))
                    }
                } else {
                    TextButton(onClick = onDismissLinkDialog) {
                        Text(text = stringResource(R.string.outline_link_close))
                    }
                }
            },
            dismissButton = if (dialog.copyText != null) {
                {
                    TextButton(onClick = onDismissLinkDialog) {
                        Text(text = stringResource(R.string.outline_link_close))
                    }
                }
            } else {
                null
            },
        )
    }
    val pageScope = rememberCoroutineScope()
    // S-058 FR-5 (T-312; ревью D-2/D-14): матч поиска outline — состояние
    // экрана; при открытии панели по клавише фокус получает её поле.
    val outlineFindIndex = remember { mutableIntStateOf(0) }
    val outlineFindCount = remember { mutableIntStateOf(0) }
    val outlineFindFocus = remember { FocusRequester() }
    // Фокус — только при открытии ПО КЛАВИШЕ (C-s): набранный сразу запрос
    // должен попасть в поле (ревью D-14). Открытие тапом (M-x, правая панель)
    // фокус не навязывает — прежнее поведение без экранной клавиатуры.
    var focusFindOnOpen by remember { mutableStateOf(false) }
    LaunchedEffect(findPanelOpen) {
        if (findPanelOpen && focusFindOnOpen) {
            focusFindOnOpen = false
            runCatching { outlineFindFocus.requestFocus() }
        }
    }
    fun stepFind(forward: Boolean) {
        if (!findOpen) {
            focusFindOnOpen = true
            onOpenFindPanel()
        } else {
            val size = outlineFindCount.intValue
            if (size > 0) {
                val step = if (forward) 1 else size - 1
                outlineFindIndex.intValue = (outlineFindIndex.intValue + step) % size
            }
        }
    }
    // S-060 (T-329): хост ввода KeyHostView (был EmacsKeyboardHost + поле
    // 1 dp): клавиши работают на входе без тапа (OQ-055), `M-s o` —
    // префикс Keymap (T-313); без буфера (onOccur == null) префикс
    // поглощается, как раньше. Журнал — в хосте (`ui.outline.key`,
    // `ui.mx.open screen=outline`), формат прежний; occur теперь тоже
    // журналируется командой (FR-9 — единый инвариант S-060, прежде M-s o
    // в журнал не писал).
    // S-060 (T-329; ревью M81 D-1, фикс T-331): ключ remember — доступность
    // occur; без него карта «замораживалась» при первом значении.
    val outlineKm = remember(onOccur != null) { outlineKeymap(onOccur != null) }
    val hostController = remember { KeyHostController("outline", outlineKm) }
    val dialogOpenNow = mxSheetOpen || narrowDialogOpen || engineDialogOpen

    // --- S-061 (T-352): буферная модель outline ------------------------------
    // Буфер = flatten raw-slices видимых строк (OutlineFaceText.rawSlice, БЕЗ
    // ellipsis в тексте буфера). Пересборка только при смене данных/фолдинга
    // (NFR-1): rows/rawText меняются → новые slices → новый ListBuffer.
    val bufferRawText = (state as? OutlineState.Loaded)?.rawText
    val bufferRawLines = remember(bufferRawText) { bufferRawText?.lines() ?: emptyList() }
    val rowSlices = remember(rows, bufferRawLines) {
        rows.map { entry -> OutlineFaceText.rawSlice(bufferRawLines, entry.headline) }
    }
    val buffer = remember(rowSlices) { ListBuffer(rowSlices.flatten()) }
    // Кумулятивные offset-ы начала каждого элемента rows в буфере (проекция
    // row↔offset): между строками буфера всегда один `\n`, включая стык rows.
    val rowStartOffsets = remember(rowSlices) {
        IntArray(rowSlices.size).also { acc ->
            var at = 0
            for (i in rowSlices.indices) {
                acc[i] = at
                at += rowSlices[i].sumOf { line -> line.length + 1 }
            }
        }
    }
    // Ревью T-352 D-4: pageCursor читает проекцию ПОСЛЕ анимации скролла —
    // данные за это время могли пересобраться (mirror-sync); паттерн повестки
    // (rememberUpdatedState, урок D-12).
    val currentBuffer by rememberUpdatedState(buffer)
    val currentRowStarts by rememberUpdatedState(rowStartOffsets)
    var point by remember { mutableIntStateOf(0) }
    var mark by remember { mutableStateOf<Int?>(null) }
    var goalColumn by remember { mutableStateOf<Int?>(null) }
    // Меню строки hoisted: RET и двойной тап открывают меню строки под point.
    var menuRowLine by remember { mutableStateOf<Int?>(null) }
    // Ревью T-352 D-10: identity владельца меню — содержимое slice на момент
    // открытия: после вставки/удаления строк выше прежний startLine может
    // занять ДРУГАЯ строка — меню не должно «переехать» на неё.
    var menuRowSignature by remember { mutableStateOf<String?>(null) }
    var noMarkBanner by remember { mutableStateOf(false) }
    LaunchedEffect(noMarkBanner) {
        if (noMarkBanner) {
            delay(3000)
            noMarkBanner = false
        }
    }
    // S-061 §8: смена данных/фолдинга пересобирает буфер — point клампится,
    // mark снимается, меню исчезнувшей строки закрывается.
    LaunchedEffect(buffer) {
        if (buffer.lineCount == 0) return@LaunchedEffect
        // D-4 (гейт T-354): промежуточный ПУСТОЙ буфер ветки Loading не клампит
        // point в 0 необратимо (reload: Loading → Loaded): ждём реальные данные
        // и клампим в ближайшую валидную позицию, а не сбрасываем на первую
        // строку. Иначе RET после reload открывает меню первой строки (39).
        point = buffer.clamp(point)
        mark = null
        goalColumn = null
        if (menuRowLine != null) {
            val owner = rows.indexOfFirst { it.headline.startLine == menuRowLine }
            if (owner < 0 || rowSlices.getOrNull(owner)?.joinToString("\n") != menuRowSignature) {
                menuRowLine = null
                menuRowSignature = null
            }
        }
    }
    val regionBounds = remember(mark, point) {
        mark?.let { m -> minOf(m, point) to maxOf(m, point) }
    }
    val regionChars = regionBounds?.let { it.second - it.first }
    val clipboard = LocalClipboardManager.current

    /** Индекс элемента rows, содержащего buffer-offset [offset] (проекция). */
    fun rowIndexOf(offset: Int): Int? {
        val starts = currentRowStarts
        if (starts.isEmpty()) return null
        var lo = 0
        var hi = starts.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (starts[mid] <= offset) lo = mid else hi = mid - 1
        }
        return lo
    }

    /** Длина slice-текста элемента [index] (без завершающего `\n` стыка). */
    fun sliceLengthOf(index: Int): Int {
        val starts = currentRowStarts
        if (index < 0 || index >= starts.size) return 0
        val end = if (index + 1 < starts.size) starts[index + 1] - 1 else currentBuffer.length
        return (end - starts[index]).coerceAtLeast(0)
    }

    /** Движение point по offset-ам буфера (S-061 FR-3); журнал пишет KeyHost. */
    fun movePoint(command: EmacsMotion.Command) {
        if (buffer.lineCount == 0) return
        val result = EmacsMotion.move(buffer, point, command, goalColumn = goalColumn)
        goalColumn = result.goalColumn
        point = result.offset
        // Автоскролл: строка под point должна быть видна (FR-3, проекция).
        val rowIndex = rowIndexOf(point) ?: return
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == rowIndex }) {
            pageScope.launch { listState.animateScrollToItem(rowIndex) }
        }
    }

    /** Тап ставит point в символ и снимает mark (S-061 FR-4, S-059 FR-2). */
    fun setPointAt(offset: Int) {
        goalColumn = null
        mark = null
        point = buffer.clamp(offset)
    }

    /** C-SPC: mark в point, повторный снимает (S-059 FR-2). */
    fun setMarkCommand() {
        if (buffer.lineCount == 0) return
        mark = if (mark != null) null else point
    }

    /** M-w: символьный регион в системный буфер + общий kill-ring (S-059 FR-4). */
    fun copyRegionCommand() {
        // Границы — из ЖИВЫХ mark/point (не remember-проекции): серия клавиш
        // может обогнать рекомпозицию (урок круга 1 T-353, F-2 ревью M83).
        val m = mark
        val bounds = m?.let { minOf(it, point) to maxOf(it, point) }
        // S-059 §8: пустой регион (mark == point) — no-op, копии нет
        // (F-1 ревью M83; канон T-353 ×3 / версии T-316).
        if (bounds == null || bounds.first == bounds.second) {
            noMarkBanner = true
            return
        }
        val text = buffer.text(bounds.first, bounds.second)
        clipboard.setText(AnnotatedString(text))
        killRing?.push(text)
        mark = null
        // S-059 FR-4: point остаётся на конце копии.
        point = bounds.second
        goalColumn = null
    }

    /** Открыть меню элемента [rowIndex]; slice — identity владельца (D-10). */
    fun openMenuRow(rowIndex: Int) {
        val entry = rows.getOrNull(rowIndex) ?: return
        menuRowLine = entry.headline.startLine
        menuRowSignature = rowSlices.getOrNull(rowIndex)?.joinToString("\n")
    }

    /** RET: открыть меню строки под point (S-061 FR-4). */
    fun openMenuAtPoint() {
        val rowIndex = rowIndexOf(point) ?: return
        openMenuRow(rowIndex)
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == rowIndex }) {
            pageScope.launch { listState.animateScrollToItem(rowIndex) }
        }
    }

    /** C-v/M-v: окно едет страницей, point прижимается к видимой строке (S-058 FR-3). */
    fun pageCursor(down: Boolean) {
        pageScope.launch {
            listState.animateScrollPage(down)
            val rowIndex = rowIndexOf(point) ?: return@launch
            val layout = listState.layoutInfo
            val visibleRows = PageScroll.visibleRowIndices(
                layout.visibleItemsInfo, layout.viewportEndOffset, down,
            )
            val target = PageScroll.clampIndex(rowIndex, visibleRows, down) ?: return@launch
            // Ревью T-352 D-5: позиция ВНУТРИ slice (local offset), не колонка
            // логической строки буфера — иначе прыжок на заголовок цели.
            val offset = pageClampedOffset(
                currentRowStarts, rowIndex, target, point, sliceLengthOf(target),
            )
            if (offset != point) {
                goalColumn = null
                point = offset
            }
        }
    }

    /**
     * Исполнение команд хоста (S-058, имена = прежние журнальные):
     * `Alt+x` — палитра, при открытой панели повторный `C-s`/`C-r` листает
     * матчи (ревью D-2), `C-g` закрывает панель или гасит клавиатуру,
     * `C-v`/`M-v` — страница списка (T-311), `M-s o` — occur (T-313).
     */
    fun onHostCommand(name: String, source: InputSource) {
        // S-061 FR-3 (T-352): движения point по offset-ам буфера. Имя команды =
        // logName EmacsMotion. Страницы C-v/M-v — НЕ движения point outline:
        // они катят ОКНО и прижимают point к видимой строке ([pageCursor],
        // S-058 FR-3). В редакторе SCROLL_UP/DOWN двигают point на pageLines
        // (S-047), поэтому они есть в EmacsMotion.Command, но outline принадлежат
        // через `when` ниже — исключаем их из резолва движений (урок круга 3
        // повестки: иначе ветка перехватит pageCursor, журнал пуст, point на 1).
        val motion = EmacsMotion.Command.entries.firstOrNull {
            it.logName == name &&
                it != EmacsMotion.Command.SCROLL_UP &&
                it != EmacsMotion.Command.SCROLL_DOWN
        }
        if (motion != null) {
            if (!dialogOpenNow) movePoint(motion)
            return
        }
        when (name) {
            Keymaps.CMD_MX -> mxSheetOpen = true
            Keymaps.CMD_ISEARCH_FORWARD -> stepFind(forward = true)
            Keymaps.CMD_ISEARCH_BACKWARD -> stepFind(forward = false)
            Keymaps.CMD_KEYBOARD_QUIT -> {
                when {
                    findOpen -> onCloseFindPanel()
                    mark != null -> mark = null
                    else -> hostController.hideKeyboard()
                }
            }
            Keymaps.CMD_SCROLL_UP -> pageCursor(down = true)
            Keymaps.CMD_SCROLL_DOWN -> pageCursor(down = false)
            Keymaps.CMD_OCCUR -> onOccur?.invoke()
            // S-061 FR-3/FR-4 (T-352): mark, копия региона, открытие меню под point.
            "set-mark-command" -> if (!dialogOpenNow) setMarkCommand()
            "kill-ring-save" -> if (!dialogOpenNow) copyRegionCommand()
            "ret" -> if (!dialogOpenNow) openMenuAtPoint()
        }
    }
    // S-060 (T-329): фокус-менеджмент диалогов/панели — паттерн повестки
    // (T-328). Диалог владеет вводом: активная InputConnection хоста держит
    // первый Back за собой (ImeTracker: HIDE_SOFT_INPUT_BY_BACK_KEY) —
    // гасим клавиатуру и фокус, Back закрывает диалог (FR-10). После
    // закрытия фокус возвращается хосту — клавиши живут без повторного
    // тапа (d10, OQ-055); экранная клавиатура поднимается снова, только
    // если была до диалога/панели (подъём — по тапу, P-003). Панель
    // «Найти» открыта — фокус у её поля (ревью D-14).
    LaunchedEffect(findOpen, dialogOpenNow) {
        when {
            dialogOpenNow -> {
                hostController.view?.hideKeyboard()
                hostController.view?.clearFocus()
            }
            findOpen -> Unit
            else -> {
                runCatching { hostController.view?.requestFocus() }
                if (hostController.keyboardShownByTap) hostController.view?.showKeyboard()
            }
        }
    }
    if (mxSheetOpen) {
        MxPaletteSheet(
            commands = mxCommands,
            onDismiss = { mxSheetOpen = false },
            onCommand = { command ->
                mxSheetOpen = false
                runMxCommand(command)
                // Гейт M81 (класс T-329): команда могла запушить экран —
                // фокус гасим ДО смерти хоста (композиция ещё старая):
                // иначе initial-focus grant получает первый фокусируемый
                // узел следующего экрана (поле) и поднимает IME.
                hostController.releaseFocusForNavigation()
            },
        )
    }
    // S-038 FR-G3 (ред. T-228): the quick panel lives in the RightDrawerHost
    // overlay at the screen root (below); its items dispatch through the same
    // runMxCommand as the palette (isearch-forward → the find panel).
    planningTarget?.let { (headline, type) ->
        // FR-P4: the initial date is the existing entry of this very type
        // (parsed defensively, `null` → today); «Убрать дату» exists only when
        // the entry is there.
        val existing = remember(headline, type) { planningDateOf(headline, type) }
        OutlinePlanningDialog(
            type = type,
            initialDate = existing ?: LocalDate.now(),
            removable = existing != null,
            onDismiss = { planningTarget = null },
            onConfirm = { date ->
                planningTarget = null
                onSetPlanning?.invoke(headline, type, date)
            },
            onRemove = {
                planningTarget = null
                onSetPlanning?.invoke(headline, type, null)
            },
        )
    }
    val fileName = relativePath.substringAfterLast('/')
    val onEditAction = onEdit
    val drawerLabel = stringResource(R.string.drawer_open)
    // S-043 FR-9 (T-255): панель = только иконки ← и ☰. «Назад» — иконка с
    // contentDescription «Назад» (a11y/testTag сохранены); ⌕/«Редактировать»/⋮
    // убраны — поиск в M-x (isearch-forward), edit — ✎ в ряду действий,
    // ⋮-команды — в M-x (FR-10).
    val backLabel = stringResource(R.string.outline_back)
    // S-038 FR-G3/FR-G4 (ред. T-228): horizontal swipe on the outline root,
    // the AgendaScreen pattern (T-222/T-223, порог ≈56.dp). Right-to-left opens
    // the quick RIGHT panel; left-to-right closes it when open, otherwise opens
    // the file drawer via onOpenDrawer. Child gestures consume vertical/taps
    // earlier (Main pass) and do not consume horizontal, so the list scroll and
    // row taps are untouched; the swipe also works over the open panel's scrim.
    // S-048 FR-8a (T-281): в truncate-режиме длинная строка забирает
    // горизонтальный драг в Initial-проходе (скроллит себя) — экранный свайп
    // по ней не открывает панель; по зазорам/коротким строкам — работает.
    // The detector consumes horizontal before the parent DrawerHost's
    // anchoredDraggable. Keyed by quickPanelOpen (as agenda by filterPanelOpen)
    // so the branches see the fresh panel state; the AppRoot callbacks read
    // stable state holders only (no stale captures).
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    Box(
        modifier = modifier
            .fillMaxSize()
            // S-060 (T-329): экранные C-s/C-r/C-g при фокусе в поле панели
            // (FR-7); аппаратные при фокусе хоста идут в View напрямую.
            .panelKeysForward(
                hostController,
                enabled = findOpen && !dialogOpenNow,
            )
            .pointerInput(quickPanelOpen) {
                var totalDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onDragCancel = { totalDrag = 0f },
                    onDragEnd = {
                        if (totalDrag < -swipeThresholdPx) {
                            if (!quickPanelOpen) {
                                onOpenQuickPanel()
                                AppLog.event(
                                    "ui.mx.quick_open",
                                    attributes = mapOf("screen" to "outline"),
                                )
                            }
                        } else if (totalDrag > swipeThresholdPx) {
                            if (quickPanelOpen) onCloseQuickPanel() else onOpenDrawer?.invoke()
                        }
                        totalDrag = 0f
                    },
                    onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                )
            },
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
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
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .testTag("outline-back")
                                .semantics { contentDescription = backLabel },
                        ) {
                            Text("←", style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Default)
                        }
                    },
                    actions = {
                        onOpenDrawer?.let { open ->
                            IconButton(
                                onClick = open,
                                modifier = Modifier
                                    .testTag("drawer-open")
                                    .semantics { contentDescription = drawerLabel },
                            ) {
                                Text("☰", fontFamily = FontFamily.Default)
                            }
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    // S-043 FR-5 (ред. T-262, круг 3): пока открыта клавиатура
                    // (панель поиска), контент ужимается НАД IME. Без этого
                    // система панорамирует всё окно (adjustPan) и матч «на 10%
                    // верха списка» оказывается у кромки экрана/выше неё.
                    // Паттерн — как в EditorScreen; viewport списка после
                    // ужатия = видимая область, gap 10% считается от него.
                    .imePadding(),
            ) {
                // S-060 (T-329): хост ввода — KeyHostView; фокус на входе,
                // экранная клавиатура — по тапу по контенту (P-003).
                KeyHost(
                    controller = hostController,
                    keymap = outlineKm,
                    onCommand = { name, source -> onHostCommand(name, source) },
                    panelOwned = findOpen || dialogOpenNow,
                    modifier = Modifier.testTag("outline-key-host"),
                )
                // S-038 FR-T2: the «tap a row» banner sits right under the top bar,
                // above the error banners — it is the most transient state.
                pendingCommandId?.let { id ->
                    MxTargetBanner(
                        commandId = id,
                        onCancel = { onSetPendingCommand(null) },
                    )
                }
                clockFailure?.let { failure ->
                    Text(
                        text = clockFailureMessage(failure),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("outline-clock-error"),
                    )
                }
                todoFailure?.let { failure ->
                    // S-037 FR-T5: the TODO/DONE errors reuse the clock texts where
                    // the meaning is the same; only NOT_FOUND has its own wording.
                    Text(
                        text = todoFailureMessage(failure),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("outline-todo-error"),
                    )
                }
                planningFailure?.let { failure ->
                    // S-038 FR-P3: planning errors reuse the clock texts where the
                    // meaning is the same; only NOT_FOUND has its own wording.
                    Text(
                        text = planningFailureMessage(failure),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("outline-planning-error"),
                    )
                }
                idCreateNotice?.let { notice ->
                    // T-236 (S-009 §18 FR-ID7): «already has an ID» is an
                    // informational message; a load/save failure is the error
                    // banner of the planning/clock pattern.
                    val failed = notice is IdCreateNotice.Failed
                    Text(
                        text = when (notice) {
                            IdCreateNotice.Exists -> stringResource(R.string.outline_id_exists)
                            is IdCreateNotice.Failed -> stringResource(
                                R.string.outline_id_create_error,
                                notice.failure.name,
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag(if (failed) "outline-id-create-error" else "outline-id-exists"),
                    )
                }
                if (focusLost) {
                    // S-017 FR-9/US-30: the anchor did not survive the reload; the
                    // filter (if any) is kept and the whole file is shown again.
                    Text(
                        text = stringResource(R.string.outline_narrow_focus_lost),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("outline-focus-lost"),
                    )
                }
                // S-043 FR-9 (T-255): ряд действий под панелью — ✎ «Редактировать»
                // виден ВСЕГДА в Loaded (даже без сужения и для пустого файла),
                // ⤢ «Показать весь файл» — только при сужении. Текст баннера
                // сужения живёт в этом же ряду (слева), поэтому отдельной строки
                // баннера больше нет. Ряд ВЫШЕ области списка — ✎ доступна и когда
                // OutlineContent показывает пустой документ/пустое сужение.
                if (state is OutlineState.Loaded) {
                    OutlineActionRow(
                        narrowing = narrowing,
                        // T-329 (урок editorScan): ✎ уводит в редактор —
                        // гасим фокус хоста ДО навигации, иначе Android
                        // передаёт фокус утилизированного View корню и поле
                        // редактора получает навязанный IME (первый Back
                        // съедается клавиатурой).
                        onEdit = {
                            hostController.releaseFocusForNavigation()
                            onEditAction?.invoke()
                        },
                        onClearNarrowing = onClearNarrowing,
                        // S-036 §17 FR-G3 (T-378): клавиатура по тапу (P-003).
                        onShowKeyboard = { hostController.showKeyboardFromTap() },
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (state) {
                        OutlineState.Loading -> LoadingContent()
                        is OutlineState.Loaded -> OutlineContent(
                            document = state.document,
                            // Ревью T-352 D-3 (NFR-2): один split rawText на
                            // экран — буфер и рендер ссылаются на одни строки.
                            rawLines = bufferRawLines,
                            rows = rows,
                            folding = folding,
                            listState = listState,
                            onToggleFolding = onToggleFolding,
                            narrowing = narrowing,
                            onClearNarrowing = onClearNarrowing,
                            onToggleFocus = onToggleFocus,
                            onRefile = onRefile,
                            onProperties = onProperties,
                            clockTotals = clockTotals,
                            onClockIn = onClockIn,
                            onCycleTodo = onCycleTodo,
                            onLinkClick = onLinkClick,
                            todoKeywords = todoKeywords,
                            findOpen = findOpen,
                            findQuery = findQuery,
                            onFindQueryChange = { query -> findQuery = query },
                            findRegexMode = findRegexMode,
                            onToggleFindRegex = { findRegexMode = !findRegexMode },
                            pendingCommandId = pendingCommandId,
                            onCommandTarget = runPendingOnRow,
                            // S-048 FR-8 (T-281): режим обрезки строк просмотра.
                            truncateLinesEnabled = truncateLinesEnabled,
                            // S-038 FR-M1 (ред. 2026-11-20, T-230): the FAB is an
                            // overlay of the LIST AREA inside OutlineContent, so the
                            // find panel below it is never covered (FR-F1).
                            onOpenMx = {
                                mxSheetOpen = true
                                AppLog.event("ui.mx.open", attributes = mapOf("screen" to "outline"))
                            },
                            // S-058 FR-2 (T-310): тап по списку — клавиатура.
                            onShowKeyboard = { hostController.showKeyboardFromTap() },
                            findIndex = outlineFindIndex,
                            findCount = outlineFindCount,
                            findFieldFocus = outlineFindFocus,
                            // S-061 (T-352): буферная модель — point/mark/меню.
                            buffer = buffer,
                            rowStartOffsets = rowStartOffsets,
                            point = point,
                            mark = mark,
                            regionChars = regionChars,
                            noMarkBanner = noMarkBanner,
                            menuRowLine = menuRowLine,
                            onSetPoint = { offset -> setPointAt(offset) },
                            onOpenMenu = { startLine ->
                                openMenuRow(rows.indexOfFirst { it.headline.startLine == startLine })
                            },
                            onDismissMenu = { menuRowLine = null },
                        )
                        is OutlineState.Error -> ErrorContent(state = state, onRetry = onRetry)
                    }
                }
            }
        }
        // S-038 FR-G3 (ред. T-228): overlay правой быстрой панели поверх
        // контента — как панель фильтров повестки (паттерн AgendaScreen).
        // Открытость hoisted в AppRoot; «Назад» закрывает панель первой
        // (BackOutcome.CloseQuickPanel единственного диспетчера, S-026 FR-3).
        RightDrawerHost(
            open = quickPanelOpen,
            onClose = onCloseQuickPanel,
            scrimTag = "outline-quick-panel-scrim",
            panelTag = "outline-quick-panel",
        ) {
            MxQuickPanel(
                commands = MxCommands.QUICK_OUTLINE,
                onClose = onCloseQuickPanel,
                onCommand = { command ->
                    onCloseQuickPanel()
                    runMxCommand(command)
                },
            )
        }
    }
}

@Composable
private fun LoadingContent() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(text = stringResource(R.string.outline_loading))
        }
    }
}

@Composable
private fun OutlineContent(
    document: OrgDocument,
    rawLines: List<String>,
    rows: List<OutlineEntry>,
    folding: FoldingState,
    listState: LazyListState,
    onToggleFolding: (Headline) -> Unit,
    narrowing: OutlineNarrowing,
    onClearNarrowing: () -> Unit,
    onToggleFocus: (Headline) -> Unit,
    onRefile: ((Headline) -> Unit)?,
    onProperties: ((Headline) -> Unit)?,
    clockTotals: Map<Int, Duration>,
    onClockIn: ((Headline) -> Unit)?,
    onCycleTodo: ((Headline) -> Unit)?,
    onLinkClick: (OrgLink) -> Unit,
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    findOpen: Boolean = false,
    findQuery: String = "",
    onFindQueryChange: (String) -> Unit = {},
    findRegexMode: Boolean = false,
    onToggleFindRegex: () -> Unit = {},
    /** S-038 FR-T2: heading command waiting for a row (`null` — no mode). */
    pendingCommandId: String? = null,
    /** Runs the waiting command on the tapped row's headline. */
    onCommandTarget: (Headline) -> Unit = {},
    /** Режим обрезки длинных строк (S-048 FR-8, T-281); OFF — перенос 1:1. */
    truncateLinesEnabled: Boolean = false,
    /** Opens the M-x palette (S-038 FR-M1, ред. 2026-11-20, T-230). */
    onOpenMx: () -> Unit = {},
    /** S-058 FR-2 (T-310): тап по списку поднимает экранную клавиатуру. */
    onShowKeyboard: () -> Unit = {},
    /** S-058 FR-5 (ревью D-2/D-14): текущий матч поиска и фокус поля — hoisted. */
    findIndex: MutableIntState,
    findCount: MutableIntState,
    findFieldFocus: FocusRequester,
    /** S-061 (T-352): буфер видимых строк и проекция row↔offset (hoisted в экране). */
    buffer: ListBuffer,
    rowStartOffsets: IntArray,
    point: Int,
    mark: Int?,
    /** Число символов активного региона (баннер), `null` — mark не поставлен. */
    regionChars: Int?,
    noMarkBanner: Boolean,
    /** startLine строки с открытым меню (hoisted: RET и двойной тап). */
    menuRowLine: Int?,
    onSetPoint: (Int) -> Unit,
    onOpenMenu: (Int) -> Unit,
    onDismissMenu: () -> Unit,
) {
    if (document.roots.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.outline_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.outline_empty_explanation),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    // S-033 FR-D1: the rows draw the raw file text they were loaded with.
    // Ревью T-352 D-3 (NFR-2): split выполняется ОДИН раз на экран — список
    // приходит параметром от буферной проекции (`bufferRawLines`), второй
    // полный `lines()` на базе 400k дублировал бы десятки МБ.
    // S-012 FR-5: narrowing first, folding second — both live in the ViewModel
    // now (S-036 NFR-1/T-198), the screen only draws [rows].
    // Row highlight follows the re-resolved anchor, not the stale line hint
    // (S-017 FR-2): after a reload the focal headline may have moved.
    val focusedLine = remember(document, narrowing.focus) {
        narrowing.focus?.let { anchor -> resolveFocus(document.roots, anchor)?.startLine }
    }

    // S-037 FR-S2/S4; ред. S-043 FR-5 (T-254): the matches live on the VISIBLE
    // rows only (narrowing and folding are already applied by [rows]); the
    // searched text is the very `rawSlice` the row draws. A blank query yields
    // nothing (the panel shows «0/0»). Two modes: case-insensitive substring
    // (TextFind) or Java regex (RegexFind); a regex compile error is a value
    // shown in the panel (the counter stays 0/0, the text is untouched).
    // Computed only when the rows/text/query/mode change (NFR-1).
    val findComputation: Pair<List<FindMatch>, String?> =
        remember(rows, rawLines, findQuery, findRegexMode) {
            if (findQuery.isBlank()) {
                emptyList<FindMatch>() to null
            } else {
                val matches = ArrayList<FindMatch>()
                var regexError: String? = null
                rows.forEachIndexed { index, entry ->
                    val slice = OutlineFaceText.rawSlice(rawLines, entry.headline)
                        .joinToString("\n")
                    val ranges: List<IntRange> = if (findRegexMode) {
                        when (val result = RegexFind.matches(slice, findQuery)) {
                            is FindResult.Found -> result.ranges
                            is FindResult.InvalidRegex -> {
                                regexError = result.message
                                emptyList()
                            }
                        }
                    } else {
                        TextFind.matches(slice, findQuery)
                    }
                    for (range in ranges) {
                        matches += FindMatch(
                            rowIndex = index,
                            startLine = entry.headline.startLine,
                            range = range,
                        )
                    }
                }
                matches to regexError
            }
        }
    val findMatches = findComputation.first
    val findRegexError = findComputation.second
    // Edge case S-037 §8: a new match list restarts at the first match.
    // Индекс текущего матча hoisted (ревью D-2): C-s/C-r при открытой панели
    // листают матчи из экрана; размер передаётся туда же для заворота.
    LaunchedEffect(findMatches) {
        findCount.intValue = findMatches.size
        findIndex.intValue = 0
    }
    val currentIndex = findIndex.intValue
    val currentMatch = findMatches.getOrNull(currentIndex)
    val matchesByRow = remember(findMatches) { findMatches.groupBy { match -> match.rowIndex } }
    // FR-S4; ред. S-043 FR-5 (T-254, T-262): the list scrolls to the row of the
    // current match positioned ~10% of the viewport height from the top — for
    // EVERY match, including a row that is already on screen (scrollToItem does
    // not move a visible row; the helper uses scrollBy then).
    // T-262 круг 3: gap считается от ТЕКУЩЕГО viewport. Пока идёт анимация
    // IME (imePadding ужимает контент), viewport меняется ступенями — эффект
    // перезапускается по его величине и доводит строку к 10% ВИДИМОЙ области.
    val viewportHeight by remember(listState) {
        derivedStateOf { listState.layoutInfo.viewportSize.height }
    }
    LaunchedEffect(currentIndex, findMatches, viewportHeight) {
        val match = findMatches.getOrNull(currentIndex) ?: return@LaunchedEffect
        listState.scrollRowToTopGap(match.rowIndex)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // S-043 FR-9 (T-255): баннер сужения переехал в ряд действий над списком
        // (OutlineActionRow в OutlineScreen) — здесь только список/панель поиска.
        if (rows.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.outline_narrow_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.outline_narrow_empty_explanation),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = onClearNarrowing,
                        modifier = Modifier.testTag("outline-narrow-empty-reset"),
                    ) {
                        Text(stringResource(R.string.outline_narrow_reset))
                    }
                }
            }
        } else {
            // S-038 FR-M1/FR-F1 (ред. 2026-11-20, T-230): the list area is a Box;
            // the M-x FAB is its bottom-end overlay (16 dp, outside the
            // LazyColumn — scroll is never intercepted). The «Найти» panel
            // below shrinks this area, so the button stays above the panel.
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // S-043 FR-5 (ред. T-262): пока открыта панель поиска, у списка
                // есть нижний отступ ≈ viewport − gap — иначе матч у КОНЦА списка
                // не поднимается на 10% верха (скролл клампится последней строкой).
                // viewportHeight объявлен выше — он же ключ доводки скролла.
                val findBottomPad = with(LocalDensity.current) {
                    MatchScrollPosition
                        .bottomPadding(viewportHeight, findOpen)
                        .toDp()
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        // S-058 FR-2 (T-310): тап по контенту поднимает
                        // экранную клавиатуру (не при входе).
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { onShowKeyboard() })
                        }
                        .testTag("outline-list"),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp + findBottomPad),
                ) {
                    itemsIndexed(
                        items = rows,
                        key = { _, entry -> entry.headline.startLine },
                    ) { index, entry ->
                        // S-061 (T-352): проекция point/региона в slice-координаты
                        // строки (буфер без ellipsis; сдвиг «…» — в OutlineRow).
                        val rowStart = rowStartOffsets.getOrElse(index) { 0 }
                        val sliceLen = if (index + 1 < rowStartOffsets.size) {
                            rowStartOffsets[index + 1] - 1 - rowStart
                        } else {
                            buffer.length - rowStart
                        }
                        val pointLocal = if (point >= rowStart && point <= rowStart + sliceLen) {
                            point - rowStart
                        } else {
                            null
                        }
                        val regionLocal = mark?.let { m ->
                            val from = minOf(m, point)
                            val to = maxOf(m, point)
                            val a = maxOf(from, rowStart)
                            val b = minOf(to, rowStart + sliceLen)
                            if (b > a) (a - rowStart) until (b - rowStart) else null
                        }
                        OutlineRow(
                            entry = entry,
                            rawLines = rawLines,
                            truncateLinesEnabled = truncateLinesEnabled,
                            isCollapsed = folding.isCollapsed(entry.headline),
                            isFocused = focusedLine == entry.headline.startLine,
                            onToggle = onToggleFolding,
                            onToggleFocus = onToggleFocus,
                            onRefile = onRefile,
                            onProperties = onProperties,
                            onClockIn = onClockIn,
                            clockTotal = clockTotals[entry.headline.startLine],
                            onCycleTodo = onCycleTodo,
                            onLinkClick = onLinkClick,
                            todoKeywords = todoKeywords,
                            highlights = matchesByRow[index]?.map { match -> match.range }.orEmpty(),
                            currentHighlight = currentMatch
                                ?.takeIf { match -> match.rowIndex == index }
                                ?.range,
                            onPendingTap = if (pendingCommandId != null) {
                                { entry -> onCommandTarget(entry.headline) }
                            } else {
                                null
                            },
                            // S-061 (T-352): point/регион/меню/тап буферной модели.
                            sliceLength = sliceLen.coerceAtLeast(0),
                            pointCol = pointLocal,
                            regionCols = regionLocal,
                            menuOpen = menuRowLine == entry.headline.startLine,
                            onOpenMenu = { onOpenMenu(entry.headline.startLine) },
                            onDismissMenu = onDismissMenu,
                            onTapPoint = { localOffset -> onSetPoint(rowStart + localOffset) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                MxFab(
                    testTag = "outline-mx-fab",
                    onOpen = onOpenMx,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                )
                // S-061 §7 (T-352): modeline региона — число СИМВОЛОВ (не строк).
                if (regionChars != null) {
                    Text(
                        text = stringResource(R.string.outline_mark_region, regionChars),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("outline-mark-modeline"),
                    )
                }
                // S-059 FR-4/§7: «Mark is not set» — авто-скрывающийся баннер.
                if (noMarkBanner) {
                    Text(
                        text = stringResource(R.string.editor_no_mark),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("outline-no-mark"),
                    )
                }
            }
        }
        // S-038 FR-F1 (ред. 2026-11-20, T-230): the «Найти» panel is the
        // bottom-most element of the content — below the list area, whose
        // bottom-end corner carries the M-x FAB overlay (FR-M1); the button
        // never covers the panel. Its content, tags and behaviour (S-037)
        // are unchanged.
        if (findOpen) {
            OutlineFindPanel(
                query = findQuery,
                matchIndex = currentIndex,
                matchCount = findMatches.size,
                onQueryChange = onFindQueryChange,
                onPrevious = {
                    if (findMatches.isNotEmpty()) {
                        findIndex.intValue = (currentIndex - 1 + findMatches.size) % findMatches.size
                        // FR-S6: the query itself is NEVER logged (privacy).
                        AppLog.event(
                            "ui.outline.find_prev",
                            attributes = mapOf("matches" to findMatches.size.toString()),
                        )
                    }
                },
                onNext = {
                    if (findMatches.isNotEmpty()) {
                        findIndex.intValue = (currentIndex + 1) % findMatches.size
                        AppLog.event(
                            "ui.outline.find_next",
                            attributes = mapOf("matches" to findMatches.size.toString()),
                        )
                    }
                },
                regexMode = findRegexMode,
                onToggleRegex = onToggleFindRegex,
                regexError = findRegexError,
                focusRequester = findFieldFocus,
            )
        }
    }
}

/**
 * The «tap a row» banner of the M-x palette (S-038 FR-T2, T-209).
 *
 * It names the waiting command and offers «Отмена»; it is journalled by the
 * caller (`ui.mx.cancel`), the banner itself only reports the tap.
 */
@Composable
private fun MxTargetBanner(
    commandId: String,
    onCancel: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("outline-mx-target-banner"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.mx_target_banner, commandId),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onCancel,
            modifier = Modifier.testTag("outline-mx-target-cancel"),
        ) {
            Text(stringResource(R.string.mx_cancel))
        }
    }
}

/**
 * The action row under the top bar (S-043 FR-9, T-255; replaces the narrowing
 * banner of S-012 FR-8).
 *
 * ✎ «Редактировать» ([onEdit]) is visible ALWAYS in the loaded outline — even
 * without a narrowing and for an empty document (the row lives above the list
 * area, so the empty-state of [OutlineContent] does not hide it). ⤢ «Показать
 * весь файл» ([onClearNarrowing]) appears only while a narrowing/focus is
 * active, next to ✎. The narrowing description (focus title / filter criteria)
 * is the left part of the same row when active, so there is no separate banner
 * line anymore. contentDescription/testTag of both actions are preserved for
 * a11y and the instrumented/Maestro checks.
 */
@Composable
private fun OutlineActionRow(
    narrowing: OutlineNarrowing,
    onEdit: (() -> Unit)?,
    onClearNarrowing: () -> Unit,
    /** S-036 §17 FR-G3 (T-378): подъём экранной клавиатуры по тапу (P-003). */
    onShowKeyboard: (() -> Unit)? = null,
) {
    val active = narrowing.isActive
    val parts = mutableListOf<String>()
    if (active) {
        val filter = narrowing.filter
        // The title comes straight from the anchor so the banner is right even
        // before the anchor is re-resolved (S-017 FR-2, T-100).
        narrowing.focus?.let { anchor ->
            val title = anchor.title
            parts += stringResource(R.string.outline_narrow_banner_focus, title.ifEmpty { UNTITLED })
        }
        if (filter.isActive) {
            val criteria = mutableListOf<String>()
            if (filter.todoKeywords.isNotEmpty()) {
                criteria += filter.todoKeywords.sorted().joinToString(", ")
            }
            if (filter.tags.isNotEmpty()) {
                criteria += filter.tags.sorted().joinToString(" ") { tag -> ":$tag:" }
            }
            filter.priority?.let { priority ->
                criteria += stringResource(R.string.outline_priority, priority.toString())
            }
            filter.text?.trim()?.takeIf { it.isNotEmpty() }?.let { text ->
                criteria += stringResource(R.string.outline_narrow_text_value, text)
            }
            parts += stringResource(
                R.string.outline_narrow_banner_filter,
                criteria.joinToString(", "),
            )
        }
    }
    val editLabel = stringResource(R.string.outline_edit)
    val widenLabel = stringResource(R.string.outline_narrow_show_all)
    val keyboardLabel = stringResource(R.string.outline_keyboard)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("outline-action-row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (active) {
            Text(
                text = parts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .weight(1f)
                    .testTag("outline-narrow-banner"),
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        // S-036 §17 FR-G3 (T-378): видимая кнопка клавиатуры — тап по зазорам
        // списка (S-058 FR-2) не обнаруживается при полном экране строк.
        if (onShowKeyboard != null) {
            IconButton(
                onClick = onShowKeyboard,
                modifier = Modifier
                    .testTag("outline-keyboard-action")
                    .semantics { contentDescription = keyboardLabel },
            ) {
                Text("⌨", style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Default)
            }
        }
        if (onEdit != null) {
            IconButton(
                onClick = onEdit,
                modifier = Modifier
                    .testTag("outline-edit-action")
                    .semantics { contentDescription = editLabel },
            ) {
                Text("✎", style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Default)
            }
        }
        if (active) {
            IconButton(
                onClick = onClearNarrowing,
                modifier = Modifier
                    .testTag("outline-narrow-show-all")
                    .semantics { contentDescription = widenLabel },
            ) {
                Text("⤢", style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Default)
            }
        }
    }
}

/** Unique TODO keywords of [document], sorted; values drive the dialog chips. */
private fun todoKeywordsOf(document: OrgDocument): List<String> =
    document.roots
        .flatMap { headline -> headline.flattenAll() }
        .mapNotNull { headline -> headline.todoKeyword }
        .distinct()
        .sorted()

/** Unique tags of [document], sorted; values drive the dialog chips. */
private fun tagsOf(document: OrgDocument): List<String> =
    document.roots
        .flatMap { headline -> headline.flattenAll() }
        .flatMap { headline -> headline.tags }
        .distinct()
        .sorted()

private fun Headline.flattenAll(): List<Headline> = listOf(this) + children.flatMap { it.flattenAll() }

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun OutlineRow(
    entry: OutlineEntry,
    rawLines: List<String>,
    /**
     * Режим обрезки длинных строк (S-048 FR-8, T-281): `true` — raw-текст
     * строки без переноса + горизонтальный скролл; `false` — перенос 1:1.
     */
    truncateLinesEnabled: Boolean = false,
    isCollapsed: Boolean,
    isFocused: Boolean,
    onToggle: (Headline) -> Unit,
    onToggleFocus: (Headline) -> Unit,
    onRefile: ((Headline) -> Unit)?,
    onProperties: ((Headline) -> Unit)?,
    onClockIn: ((Headline) -> Unit)?,
    clockTotal: Duration?,
    onCycleTodo: ((Headline) -> Unit)?,
    onLinkClick: (OrgLink) -> Unit,
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    /** Match ranges of this row in slice coordinates (S-037 FR-S3). */
    highlights: List<IntRange> = emptyList(),
    /** The range of the current match when it belongs to this row. */
    currentHighlight: IntRange? = null,
    /**
     * S-038 FR-T2 (T-209): while the outline is in the «tap a row» mode the
     * short tap runs the waiting command instead of opening the row menu.
     */
    onPendingTap: ((OutlineEntry) -> Unit)? = null,
    /** S-061 (T-352): длина slice-текста строки (буфер, без ellipsis). */
    sliceLength: Int = 0,
    /** Колонка point в slice-координатах строки (`null` — point в другой строке). */
    pointCol: Int? = null,
    /** Регион в slice-координатах строки (`until`-диапазон), либо `null`. */
    regionCols: IntRange? = null,
    /** Меню строки открыто (hoisted в экране: RET и двойной тап). */
    menuOpen: Boolean = false,
    onOpenMenu: () -> Unit = {},
    onDismissMenu: () -> Unit = {},
    /** Одиночный тап ставит point в slice-offset под тапом (S-061 FR-4). */
    onTapPoint: (Int) -> Unit = {},
) {
    val headline = entry.headline
    val indentSteps = OutlineTree.indentLevel(headline.level)
    val faces = LocalOrgFaces.current
    val currentOnLinkClick by rememberUpdatedState(onLinkClick)
    // S-061 (T-352): пассивный захват позиции тапа + координаты текста для
    // разрешения offset (паттерн AgendaRowShell). Меню hoisted в экране.
    var shellOrigin by remember { mutableStateOf(Offset.Zero) }
    var tapPos by remember { mutableStateOf(Offset.Zero) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var textBounds by remember { mutableStateOf(Rect.Zero) }
    // S-033 FR-D2/NFR-1: the row is the raw org slice `[startLine, ownEnd)`;
    // the slice and its faces are built only when the text/palette changes —
    // no scanner pass per recomposition (same pattern as S-030 NFR-4).
    val slice = remember(rawLines, headline) { OutlineFaceText.rawSlice(rawLines, headline) }
    // FR-D1: a folded subtree is marked by «…» at the end of the headline line.
    val collapsedEllipsis = isCollapsed && entry.hasChildren
    // S-036 §7: «…» is drawn in `onSurfaceVariant`, not in the heading colour.
    val ellipsisStyle = SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)
    // S-037 FR-S3: all matches on `primaryContainer`, the current one on
    // `tertiaryContainer` (both as a background layer over the faces).
    val highlightColor = MaterialTheme.colorScheme.primaryContainer
    val currentHighlightColor = MaterialTheme.colorScheme.tertiaryContainer
    val highlightStyle = remember(highlightColor) { SpanStyle(background = highlightColor) }
    val currentHighlightStyle = remember(currentHighlightColor) {
        SpanStyle(background = currentHighlightColor)
    }
    val rawRow = remember(
        slice,
        faces,
        todoKeywords,
        collapsedEllipsis,
        ellipsisStyle,
        highlights,
        currentHighlight,
        highlightStyle,
        currentHighlightStyle,
    ) {
        OutlineFaceText.rawRow(
            slice = slice,
            todoKeywords = todoKeywords,
            faces = faces,
            onLinkClick = { link -> currentOnLinkClick(link) },
            collapsedEllipsis = collapsedEllipsis,
            ellipsisStyle = ellipsisStyle,
            highlights = highlights,
            currentHighlight = currentHighlight,
            highlightStyle = highlightStyle,
            currentHighlightStyle = currentHighlightStyle,
        )
    }
    // S-061 (T-352): point/регион в slice-координатах → display-координаты
    // (ПРЯМОЙ сдвиг «…» +1 после slice[0].length), спаны поверх rawRow. На
    // keystroke пересобирается только эта строка (rawRow стабилен, FR-5).
    val hasEllipsis = collapsedEllipsis && slice.isNotEmpty()
    val ellipsisOffset = if (hasEllipsis) slice[0].length else -1
    val displayPointCol = pointCol?.let { c ->
        if (hasEllipsis && c > ellipsisOffset) c + 1 else c
    }
    val displayRegionCols = regionCols?.let { r ->
        val start = r.first
        val end = r.last + 1
        val ds = if (hasEllipsis && start >= ellipsisOffset) start + 1 else start
        val de = if (hasEllipsis && end > ellipsisOffset) end + 1 else end
        if (de > ds) ds until de else null
    }
    val pointColor = MaterialTheme.colorScheme.primaryContainer
    val display = remember(rawRow, displayPointCol, displayRegionCols, pointColor) {
        withPointRegionSpans(
            rawRow, displayPointCol, displayRegionCols,
            pointColor, pointColor.copy(alpha = 0.45f),
        )
    }
    Box {
        // S-036 §17 FR-G1 (T-378): видимая кнопка свёртки слева — догфуд
        // владельца: меню по двойному тапу не обнаруживается, свёрнутую
        // задачу нельзя развернуть. Слот 32 dp у ВСЕХ строк (у листьев —
        // пустой): org-текст выровнен единообразно. Тап кнопки — только
        // свёртка (FR-G2): point/меню/narrowing живут на текстовой Column.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            if (entry.hasChildren) {
                val foldLabel = stringResource(
                    if (isCollapsed) {
                        R.string.outline_expand_subtree
                    } else {
                        R.string.outline_collapse_subtree
                    },
                )
                Box(
                    modifier = Modifier
                        .width(32.dp)
                        .clickable { onToggle(headline) }
                        .padding(top = 8.dp, bottom = 8.dp)
                        .testTag("outline-fold-${headline.startLine}")
                        .semantics { contentDescription = foldLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isCollapsed) "▸" else "▾",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Default,
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(32.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .testTag("outline-row-${headline.startLine}")
                    .onGloballyPositioned { shellOrigin = it.boundsInWindow().topLeft }
                    .semantics { selected = pointCol != null }
                    // S-061 (T-352): пассивный захват позиции тапа (Initial-pass,
                    // не консюмит) — разрешение offset против layout текста ниже.
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial,
                            )
                            tapPos = down.position
                        }
                    }
                    // S-061 FR-4 (T-352): одиночный тап ставит point (НЕ открывает),
                    // двойной открывает меню строки, долгий тап сужает дерево
                    // (S-032 FR-C1 — жест не меняется). Pending-тап запускает команду.
                    .combinedClickable(
                        onClick = {
                            if (onPendingTap != null) {
                                // S-038 FR-T2: «tap a row» mode — short tap is the
                                // target choice (long tap keeps narrowing below).
                                onPendingTap.invoke(entry)
                            } else {
                                val displayOffset = tapColumn(
                                    tapPos, shellOrigin, textBounds, textLayout, display.length,
                                )
                                // ОБРАТНЫЙ сдвиг ellipsis: display → slice-координаты.
                                val sliceOffset = if (hasEllipsis && displayOffset > ellipsisOffset) {
                                    displayOffset - 1
                                } else {
                                    displayOffset
                                }
                                onTapPoint(sliceOffset.coerceIn(0, sliceLength))
                            }
                        },
                        onDoubleClick = {
                            // S-061 FR-4: двойной тап открывает меню строки. В
                            // pending-режиме двойной тап — no-op (команда ждёт одиночный).
                            if (onPendingTap == null) onOpenMenu()
                        },
                        onLongClick = {
                            // state — по фокусу ДО toggle (S-032 FR-C1).
                            AppLog.event(
                                "ui.outline.row.focus_toggle",
                                attributes = mapOf(
                                    "line" to headline.startLine.toString(),
                                    "state" to if (isFocused) "widen" else "narrow",
                                ),
                            )
                            onToggleFocus(headline)
                        },
                    )
                    .padding(
                        start = 8.dp + (indentSteps * 16).dp,
                        end = 12.dp,
                        top = 8.dp,
                        bottom = 8.dp,
                    ),
            ) {
                // S-033 FR-D2: the raw file lines of the headline — stars,
                // TODO/priority/tags, planning, drawers, body and tables —
                // monospaced with the editor palette, exactly as in the editor.
                // No `maxLines`/ellipsis: the whole note is visible at once.
                // S-036 FR-A1 (ред. §17 FR-G1, T-378): текст начинается с
                // отступа уровня после слота кнопки свёртки (32 dp).
                // S-048 FR-8 (T-281): truncate-lines ON — no wrap + per-row
                // horizontal scroll (the text is measured unbounded, each logical
                // line stays one visual line); OFF — the current wrap 1:1.
                val rowScrollState = rememberScrollState()
                Text(
                    text = display,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = AppMono),
                    color = MaterialTheme.colorScheme.onSurface,
                    softWrap = !truncateLinesEnabled,
                    onTextLayout = { textLayout = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { textBounds = it.boundsInWindow() }
                        .then(
                            if (truncateLinesEnabled) {
                                Modifier
                                    .horizontalScroll(rowScrollState)
                                    // S-048 FR-8a (T-281): экранный горизонтальный
                                    // свайп (быстрая панель/drawer, OutlineScreen
                                    // root) иначе забирает драг у строки. Строка
                                    // потребляет его в Initial-проходе (parent-детектор
                                    // слушает Main) и скроллит себя; короткие строки
                                    // (maxValue==0) и вертикальные драги не трогаем —
                                    // жест экрана работает как раньше. Fling в v1 нет.
                                    .pointerInput(rowScrollState) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(
                                                requireUnconsumed = false,
                                                pass = PointerEventPass.Initial,
                                            )
                                            var dragging = false
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                val change = event.changes
                                                    .firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) break
                                                if (!dragging && rowScrollState.maxValue > 0) {
                                                    val dx = change.position.x - down.position.x
                                                    val dy = change.position.y - down.position.y
                                                    dragging = abs(dx) > viewConfiguration.touchSlop &&
                                                        abs(dx) > abs(dy)
                                                }
                                                if (dragging) {
                                                    val dx = change.positionChange().x
                                                    if (dx != 0f) {
                                                        rowScrollState.dispatchRawDelta(-dx)
                                                        change.consume()
                                                    }
                                                }
                                            }
                                        }
                                    }
                            } else {
                                Modifier
                            },
                        )
                        .testTag("outline-body-${headline.startLine}"),
                )

                // Sum of the closed clock intervals inside the subtree (T-052,
                // T-142). A zero total is not interesting: there is nothing to
                // show, and the line would only add noise to every row.
                clockTotal?.takeIf { total -> !total.isZero }?.let { total ->
                    Text(
                        text = stringResource(
                            R.string.outline_clock_total,
                            ClockEngine.formatDuration(total),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .testTag("outline-clock-${headline.startLine}"),
                    )
                }
            }
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { onDismissMenu() },
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (isFocused) {
                                R.string.outline_narrow_unfocus
                            } else {
                                R.string.outline_narrow_focus
                            },
                        ),
                    )
                },
                onClick = {
                    onDismissMenu()
                    onToggleFocus(headline)
                },
                modifier = Modifier.testTag("outline-focus-${headline.startLine}"),
            )
            if (entry.hasChildren) {
                // Свёртка/развёртка доступна и в меню: шеврон на экране мелкий,
                // а долгий тап по строке сужает дерево (S-032 FR-C3).
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                if (isCollapsed) {
                                    R.string.outline_expand_subtree
                                } else {
                                    R.string.outline_collapse_subtree
                                },
                            ),
                        )
                    },
                    onClick = {
                        onDismissMenu()
                        onToggle(headline)
                    },
                    modifier = Modifier.testTag("outline-fold-menu-${headline.startLine}"),
                )
            }
            if (onCycleTodo != null) {
                // S-037 FR-T1: `org-todo` cycle on every row, right after the
                // fold toggle (S-037 §7 menu order). The VM writes the journal.
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.outline_todo_cycle)) },
                    onClick = {
                        onDismissMenu()
                        onCycleTodo.invoke(headline)
                    },
                    modifier = Modifier.testTag("outline-todo-cycle-${headline.startLine}"),
                )
            }
            if (onClockIn != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.outline_clock_in)) },
                    onClick = {
                        onDismissMenu()
                        AppLog.event(
                            "ui.outline.clock_in",
                            attributes = mapOf("line" to headline.startLine.toString()),
                        )
                        onClockIn.invoke(headline)
                    },
                    modifier = Modifier.testTag("outline-clock-in-${headline.startLine}"),
                )
            }
            if (onRefile != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.outline_refile)) },
                    onClick = {
                        onDismissMenu()
                        AppLog.event(
                            "ui.outline.refile",
                            attributes = mapOf("line" to headline.startLine.toString()),
                        )
                        onRefile.invoke(headline)
                    },
                    modifier = Modifier.testTag("outline-refile-${headline.startLine}"),
                )
            }
            if (onProperties != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.outline_properties)) },
                    onClick = {
                        onDismissMenu()
                        AppLog.event(
                            "ui.outline.properties",
                            attributes = mapOf("line" to headline.startLine.toString()),
                        )
                        onProperties.invoke(headline)
                    },
                    modifier = Modifier.testTag("outline-properties-${headline.startLine}"),
                )
            }
        }
    }
}

@Composable
private fun clockFailureMessage(failure: ClockFailure): String = stringResource(
    when (failure) {
        ClockFailure.NOT_FOUND -> R.string.clock_error_not_found
        ClockFailure.ALREADY_CLOCKED -> R.string.clock_error_already
        ClockFailure.NO_ACTIVE_CLOCK -> R.string.clock_error_no_active
        ClockFailure.MALFORMED_LOGBOOK -> R.string.clock_error_malformed
        ClockFailure.MIRROR_STALE -> R.string.clock_error_stale
        ClockFailure.CONFLICT -> R.string.clock_error_conflict
        ClockFailure.FILE_MISSING -> R.string.clock_error_missing
        ClockFailure.SAVE_ERROR -> R.string.clock_error_save
        ClockFailure.LOAD_FAILED -> R.string.clock_error_load
    },
)

@Composable
private fun todoFailureMessage(failure: TodoFailure): String = stringResource(
    when (failure) {
        TodoFailure.NOT_FOUND -> R.string.todo_error_not_found
        // S-037 FR-T5: the rest reuse the clock texts (same meaning).
        TodoFailure.FILE_MISSING -> R.string.clock_error_missing
        TodoFailure.MIRROR_STALE -> R.string.clock_error_stale
        TodoFailure.CONFLICT -> R.string.clock_error_conflict
        TodoFailure.SAVE_ERROR -> R.string.clock_error_save
        TodoFailure.LOAD_FAILED -> R.string.clock_error_load
    },
)

@Composable
private fun planningFailureMessage(failure: PlanningFailure): String = stringResource(
    when (failure) {
        PlanningFailure.NOT_FOUND -> R.string.planning_error_not_found
        // S-038 FR-P3: the rest reuse the clock texts (same meaning).
        PlanningFailure.FILE_MISSING -> R.string.clock_error_missing
        PlanningFailure.MIRROR_STALE -> R.string.clock_error_stale
        PlanningFailure.CONFLICT -> R.string.clock_error_conflict
        PlanningFailure.SAVE_ERROR -> R.string.clock_error_save
        PlanningFailure.LOAD_FAILED -> R.string.clock_error_load
    },
)

/** The current planning date of [type] of [headline], parsed defensively. */
private fun planningDateOf(headline: Headline, type: PlanningDate.Type): LocalDate? {
    val planning = headline.planning ?: return null
    val raw = when (type) {
        PlanningDate.Type.SCHEDULED -> planning.scheduled
        PlanningDate.Type.DEADLINE -> planning.deadline
    }
    return AgendaDateParser.parseDate(raw)
}

/**
 * Material 3 date picker for `org-schedule`/`org-deadline` (S-038 FR-P4).
 *
 * The initial selection is the existing date of this very type, or today when
 * there is none (the same rule as the editor's S-024 FR-D dialog). «Убрать
 * дату» removes the entry (prefix-arg `C-u org-schedule`) and is shown only
 * when the entry exists.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OutlinePlanningDialog(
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
                        modifier = Modifier.testTag("outline-planning-remove"),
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
                modifier = Modifier.testTag("outline-planning-dialog"),
            )
        }
    }
}

@Composable
private fun ErrorContent(state: OutlineState.Error, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
        ) {
            Text(
                text = stringResource(R.string.outline_error_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    when (state.reason) {
                        OutlineErrorReason.ROOT_ID_MISSING -> R.string.outline_error_root_id
                        OutlineErrorReason.NOT_IN_MIRROR -> R.string.outline_error_not_in_mirror
                        OutlineErrorReason.PARSER_UNAVAILABLE -> R.string.parser_unavailable
                        OutlineErrorReason.READ_ERROR -> R.string.outline_error_read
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
                Text(stringResource(R.string.outline_retry))
            }
        }
    }
}

private const val UNTITLED = "—"

/** Journal `target` values of `ui.mx.command` (S-038 FR-M4, T-209). */
private const val MX_TARGET_FILE = "file"
private const val MX_TARGET_NARROW_FOCUS = "narrow-focus"
private const val MX_TARGET_ROW = "row"

/** S-041 FR-M2 (ред. M54, T-240): buffer-management commands. */
private const val MX_TARGET_BUFFER = "buffer"

/** Payload for the link action dialog shown instead of following a link. */
data class OutlineLinkDialog(
    val message: String,
    val copyText: String? = null,
)

@Preview(showBackground = true)
@Composable
private fun OutlineScreenPreview() {
    // Документ для превью собирается вручную: нативная библиотека Rust-ядра в
    // Android Studio Preview недоступна, а превью не должны зависеть от неё
    // (ADR-0017). Значения повторяют маленький todo.org.
    val document = OrgDocument(
        path = "todo.org",
        lines = 5,
        roots = listOf(
            Headline(
                level = 1,
                title = "Fix the door handle",
                todoKeyword = "TODO",
                priority = 'A',
                tags = listOf("home", "chore"),
                planning = Planning(
                    scheduled = "<2026-03-01 Sun>",
                    deadline = "<2026-04-30 Thu>",
                ),
                body = "The handle keeps falling off.",
                startLine = 0,
                endLine = 4,
                children = listOf(
                    Headline(
                        level = 2,
                        title = "Measure the screw size",
                        todoKeyword = "DONE",
                        tags = listOf("home"),
                        body = "M4 x 30 mm.",
                        startLine = 3,
                        endLine = 4,
                    ),
                ),
            ),
            Headline(
                level = 1,
                title = "Проект",
                tags = listOf("работа"),
                startLine = 4,
                endLine = 5,
            ),
        ),
    )
    // S-033 FR-D1: the preview shows the raw lines the model was parsed from.
    val rawText = listOf(
        "* TODO [#A] Fix the door handle :home:chore:",
        "SCHEDULED: <2026-03-01 Sun>",
        "DEADLINE: <2026-04-30 Thu>",
        "The handle keeps falling off.",
        "* Проект :работа:",
    ).joinToString("\n")
    AndromacsTheme {
        OutlineScreen(
            relativePath = "todo.org",
            state = OutlineState.Loaded(document, rawText),
            onBack = {},
            rows = OutlineTree.flatten(document.roots, emptySet()),
        )
    }
}

/**
 * Engine-backed outline query (S-011 FR-7/T-066): runs an org MATCH string
 * through `outline/query` and jumps to a matching headline. The document itself
 * stays native, so an unavailable or failing engine never hides the outline
 * (ADR-0024).
 *
 * S-016 parity (T-092): results carry an explicit «(Emacs)» source label
 * (FR-8), a timeout/error reads «Emacs не ответил» with a restart hint (FR-9),
 * an unavailable engine points at the settings toggle (FR-7, the agenda
 * string is reused), and «Сбросить запрос» clears the state without closing
 * the dialog ([onReset] → `clearEngineQuery`).
 */
@Composable
private fun EngineQueryDialog(
    state: OutlineQueryState,
    onRun: (String) -> Unit,
    onClose: () -> Unit,
    onReset: () -> Unit,
    onOpenResult: (Int) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(text = stringResource(R.string.outline_query_title)) },
        text = {
            Column(modifier = Modifier.testTag("outline-query-dialog")) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.outline_query_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("outline-query-input"),
                )
                Spacer(Modifier.height(8.dp))
                when (val current = state) {
                    OutlineQueryState.Idle -> Unit
                    is OutlineQueryState.Loading -> Text(
                        text = stringResource(R.string.outline_query_loading),
                        style = MaterialTheme.typography.bodySmall,
                    )

                    OutlineQueryState.Unavailable -> Text(
                        // S-063 FR-5: the engine is always on; unavailable
                        // means it did not answer, not that it is switched off.
                        text = stringResource(R.string.outline_query_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )

                    is OutlineQueryState.Failed -> Text(
                        text = current.message?.let {
                            stringResource(R.string.outline_query_failed_detail, it)
                        } ?: stringResource(R.string.outline_query_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )

                    is OutlineQueryState.Results -> {
                        // T-092 (S-016 FR-8): the engine source is explicit —
                        // the native outline behind the dialog is never mixed
                        // with these items.
                        Text(
                            text = stringResource(R.string.outline_query_source),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("outline-query-source"),
                        )
                        if (current.items.isEmpty()) {
                            Text(
                                text = stringResource(R.string.outline_query_empty),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            if (current.truncated) {
                                Text(
                                    text = stringResource(R.string.outline_query_truncated),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            LazyColumn(modifier = Modifier.testTag("outline-query-results")) {
                                items(current.items) { item ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${item.title} · " +
                                                    stringResource(
                                                        R.string.outline_query_result_line,
                                                        item.startLine + 1,
                                                    ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        onClick = { onOpenResult(item.startLine) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onRun(text) },
                enabled = state !is OutlineQueryState.Loading,
                modifier = Modifier.testTag("outline-query-run"),
            ) {
                Text(text = stringResource(R.string.outline_query_run))
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // T-092: an explicit reset clears the query state (and the
                // input) while the dialog stays open — `clearEngineQuery`
                // also cancels a running request. Closing clears as well.
                if (state !is OutlineQueryState.Idle) {
                    TextButton(
                        onClick = {
                            text = ""
                            onReset()
                        },
                        modifier = Modifier.testTag("outline-query-clear"),
                    ) {
                        Text(text = stringResource(R.string.agenda_query_clear))
                    }
                }
                TextButton(onClick = onClose) {
                    Text(text = stringResource(R.string.outline_query_close))
                }
            }
        },
    )
}

/**
 * Narrowing dialog (S-012 FR-7, T-070): sparse-tree criteria built from the
 * values of the open document — TODO keywords, tags, a priority and a title
 * substring. "Применить" narrows and closes, "Сбросить" clears the filter but
 * keeps the dialog open so the user can pick new criteria.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NarrowingDialog(
    filter: OutlineFilter,
    todoKeywords: List<String>,
    tags: List<String>,
    onApply: (OutlineFilter) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
) {
    var selectedTodo by remember(filter) { mutableStateOf(filter.todoKeywords) }
    var selectedTags by remember(filter) { mutableStateOf(filter.tags) }
    var selectedPriority by remember(filter) { mutableStateOf(filter.priority) }
    var text by remember(filter) { mutableStateOf(filter.text.orEmpty()) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(text = stringResource(R.string.outline_narrow_title)) },
        text = {
            Column(modifier = Modifier.testTag("outline-narrow-dialog")) {
                if (todoKeywords.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.outline_narrow_todo),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        todoKeywords.forEach { keyword ->
                            FilterChip(
                                selected = keyword in selectedTodo,
                                onClick = {
                                    selectedTodo = if (keyword in selectedTodo) {
                                        selectedTodo - keyword
                                    } else {
                                        selectedTodo + keyword
                                    }
                                },
                                label = { Text(keyword) },
                                modifier = Modifier.testTag("outline-narrow-todo-$keyword"),
                            )
                        }
                    }
                }
                if (tags.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.outline_narrow_tags),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tags.forEach { tag ->
                            FilterChip(
                                selected = tag in selectedTags,
                                onClick = {
                                    selectedTags = if (tag in selectedTags) {
                                        selectedTags - tag
                                    } else {
                                        selectedTags + tag
                                    }
                                },
                                label = { Text(":$tag:") },
                                modifier = Modifier.testTag("outline-narrow-tag-$tag"),
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.outline_narrow_priority_label),
                    style = MaterialTheme.typography.labelMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRIORITY_CHOICES.forEach { priority ->
                        FilterChip(
                            selected = selectedPriority == priority,
                            onClick = {
                                selectedPriority = if (selectedPriority == priority) {
                                    null
                                } else {
                                    priority
                                }
                            },
                            label = { Text(stringResource(R.string.outline_priority, "$priority")) },
                            modifier = Modifier.testTag("outline-narrow-priority-$priority"),
                        )
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.outline_narrow_text_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("outline-narrow-input"),
                )
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        selectedTodo = emptySet()
                        selectedTags = emptySet()
                        selectedPriority = null
                        text = ""
                        onReset()
                    },
                    modifier = Modifier.testTag("outline-narrow-reset"),
                ) {
                    Text(text = stringResource(R.string.outline_narrow_reset))
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        onApply(
                            OutlineFilter(
                                todoKeywords = selectedTodo,
                                tags = selectedTags,
                                priority = selectedPriority,
                                text = text.trim().takeIf { it.isNotEmpty() },
                            ),
                        )
                    },
                    modifier = Modifier.testTag("outline-narrow-apply"),
                ) {
                    Text(text = stringResource(R.string.outline_narrow_apply))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onClose,
                modifier = Modifier.testTag("outline-narrow-cancel"),
            ) {
                Text(text = stringResource(R.string.outline_narrow_cancel))
            }
        },
    )
}

private val PRIORITY_CHOICES = listOf('A', 'B', 'C')

/**
 * Карта клавиш outline (S-060, T-329): режим поверх root (страницы/isearch/
 * C-g/M-x и префикс M-s с occur — T-313). Без буфера (`occurAvailable` =
 * false) наследованный M-s поглощается — поверхность не принимает префикс.
 */
/**
 * Проекция прижатия point страницей (ревью T-352 D-5, S-058 FR-3): point
 * клампится к целевой строке с сохранением позиции ВНУТРИ slice (local
 * offset), а не колонки логической строки буфера — для многострочного slice
 * колонка прыгала бы на заголовок цели. Чистая: JVM-страж
 * `OutlinePageClampTest`.
 */
internal fun pageClampedOffset(
    starts: IntArray,
    source: Int,
    target: Int,
    point: Int,
    targetSliceLength: Int,
): Int {
    val local = point - starts[source]
    return starts[target] + minOf(local, targetSliceLength)
}

internal fun outlineKeymap(occurAvailable: Boolean): Keymap =
    Keymaps.mode(KeyMode.OUTLINE).apply {
        // S-061 FR-3 (T-352): символьные/построчные движения point по offset-ам
        // буфера (зеркало agendaKeymap; страницы C-v/M-v наследуются от root).
        bind(Chord(KeyCode.N), Binding.Command("next-line"))
        bind(Chord(KeyCode.P), Binding.Command("previous-line"))
        bind(Chord(KeyCode.N, ctrl = true), Binding.Command("next-line"))
        bind(Chord(KeyCode.P, ctrl = true), Binding.Command("previous-line"))
        bind(Chord(KeyCode.F, ctrl = true), Binding.Command("forward-char"))
        bind(Chord(KeyCode.B, ctrl = true), Binding.Command("backward-char"))
        bind(Chord(KeyCode.A, ctrl = true), Binding.Command("beginning-of-line"))
        bind(Chord(KeyCode.E, ctrl = true), Binding.Command("end-of-line"))
        bind(Chord(KeyCode.F, alt = true), Binding.Command("forward-word"))
        bind(Chord(KeyCode.B, alt = true), Binding.Command("backward-word"))
        bind(Chord(KeyCode.COMMA, alt = true, shift = true), Binding.Command("beginning-of-buffer"))
        bind(Chord(KeyCode.PERIOD, alt = true, shift = true), Binding.Command("end-of-buffer"))
        // S-059 FR-2/FR-4: mark, копия региона; S-061 FR-4: RET — меню под point.
        bind(Chord(KeyCode.SPACE, ctrl = true), Binding.Command("set-mark-command"))
        bind(Chord(KeyCode.DIGIT2, ctrl = true), Binding.Command("set-mark-command"))
        bind(Chord(KeyCode.W, alt = true), Binding.Command("kill-ring-save"))
        bind(Chord(KeyCode.ENTER), Binding.Command("ret"))
        if (!occurAvailable) {
            bind(Chord(KeyCode.S, alt = true), Binding.Absorb)
        }
    }
