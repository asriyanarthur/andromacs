package com.example.andromacs.feature.occur

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.andromacs.R
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.ListBuffer
import com.example.andromacs.core.editor.OccurEditApply
import com.example.andromacs.core.editor.OccurEditState
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.core.parser.TextFind
import com.example.andromacs.core.parser.FindResult
import com.example.andromacs.core.parser.RegexFind
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.mx.MxCommand
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.core.keys.Binding
import com.example.andromacs.core.keys.Chord
import com.example.andromacs.core.keys.InputSource
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.KeyMode
import com.example.andromacs.core.keys.Keymap
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Layouts
import com.example.andromacs.core.keys.PrefixMap
import com.example.andromacs.ui.keys.KeyHost
import com.example.andromacs.ui.keys.KeyHostController
import com.example.andromacs.ui.keys.PageScroll
import com.example.andromacs.ui.keys.animateScrollPage
import com.example.andromacs.ui.keys.panelKeysForward
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.list.tapColumn
import com.example.andromacs.ui.list.withPointRegionSpans
import com.example.andromacs.feature.mx.MxFab
import com.example.andromacs.feature.mx.MxPaletteSheet
import com.example.andromacs.feature.mx.MxQuickPanel
import com.example.andromacs.feature.outline.OutlineDocumentRepository
import com.example.andromacs.ui.navigation.RightDrawerHost
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.scroll.MatchScrollPosition
import com.example.andromacs.ui.scroll.scrollRowToTopGap
import com.example.andromacs.ui.theme.AppMono

/**
 * Route of the `*Occur*` screen (S-041 FR-O3/O4/O7/O9, T-239; ред. M54 dogfood,
 * T-242). The ViewModel is activity-scoped under the single key `occur` (one
 * slot — one screen identity): jumping to the source and back finds the same
 * results.
 *
 * `*Occur*` is a full buffer (FR-O9): the M-x FAB/palette, the left drawer
 * (☰/swipe) and the right quick menu (swipe) are wired exactly like the outline
 * (S-038 FR-G3/G4); the panel openness is hoisted in AppRoot.
 *
 * @param onBack pop (✕ in the top bar; the system Back is the root dispatcher)
 * @param onJump push of the jump target (FR-O4 ред.: scroll-only, no narrowing);
 *   «Назад» returns here in ONE step
 * @param onOpenDrawer opens the left panel (☰/left-to-right swipe, `list-buffers`);
 *   `null` (wide screen / direct calls) — no hamburger
 * @param quickPanelOpen right quick-menu openness, hoisted in AppRoot (FR-O9)
 * @param onSwitchToBuffer `switch-to-buffer` → the hoisted buffer sheet
 * @param onKillBuffer `kill-buffer` → kill the `*Occur*` slot (AppRoot pop)
 */
@Composable
fun OccurRoute(
    registry: BufferRegistry,
    repository: OutlineDocumentRepository? = null,
    onBack: () -> Unit,
    onJump: (Screen) -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    quickPanelOpen: Boolean = false,
    onOpenQuickPanel: () -> Unit = {},
    onCloseQuickPanel: () -> Unit = {},
    /**
     * Inplace-панель «Найти» (S-043 FR-5, T-254): открытость hoisted в AppRoot
     * (паттерн quickPanelOpen); «Назад» закрывает её первой (CloseFindPanel).
     */
    findPanelOpen: Boolean = false,
    onOpenFindPanel: () -> Unit = {},
    onCloseFindPanel: () -> Unit = {},
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    /** S-052: global `org-clock-out` (any mirrored file). */
    onClockOut: (() -> Unit)? = null,
    /** S-049 FR-4: global capture from the buffer screen; `null` hides it. */
    onOpenCapture: (() -> Unit)? = null,
    /** S-049 FR-4: clocktable for the file of the occur snapshot. */
    onClocktable: ((String?) -> Unit)? = null,
    /** S-049 FR-4: typed navigation to the agenda. */
    onOpenAgenda: (() -> Unit)? = null,
    /** S-049 FR-4: project-replace pair (`true` — regexp). */
    onProjectReplace: ((Boolean) -> Unit)? = null,
    /**
     * Сессионный kill-ring приложения (S-059 NFR-2, T-322; S-061 T-353):
     * `M-w` региона кладёт копию в общий ring — редактор вставит её `C-y`.
     * `null` (прямые вызовы/тесты) — только системный буфер.
     */
    killRing: KillRing? = null,
    /**
     * S-065 FR-5 (T-368): file-path source of the occur-edit apply (the
     * mirror + one save-pipeline write). `null` (direct calls/tests) — only
     * the buffer path applies, a file source is refused as unavailable.
     */
    fileStore: OccurEditFileStore? = null,
    modifier: Modifier = Modifier,
) {
    val viewModel: OccurViewModel = viewModel(
        key = "occur",
        factory = OccurViewModel.factory(registry, repository, fileStore),
    )
    val state by viewModel.state.collectAsState()
    // S-065 (T-367): edit-состояние живёт в VM (поворот сохраняет правки,
    // ред. F-9); экран получает его с операциями-колбэками (stateless-паттерн).
    val editState by viewModel.editState.collectAsState()
    // S-065 FR-5 (T-368): исход apply — one-shot уведомление VM (сообщение).
    val editNotice by viewModel.notice.collectAsState()
    // FR-O7: one record per screen showing; `screen` is the source view
    // (outline/editor) — never the query or the match texts.
    LaunchedEffect(Unit) {
        viewModel.refresh()
        AppLog.event(
            "ui.occur.open",
            attributes = mapOf(
                "screen" to (registry.occur.value?.sourceView?.name?.lowercase() ?: "none"),
            ),
        )
    }
    // S-065 FR-7 (T-367): уход с экрана отбрасывает правки occur-edit.
    // Поворот/uimode-пересоздание — НЕ уход: isChangingConfigurations=true,
    // состояние живёт в activity-scoped VM (ред. F-9).
    val routeContext = LocalContext.current
    DisposableEffect(Unit) {
        onDispose {
            if (routeContext.findActivity()?.isChangingConfigurations != true) {
                viewModel.discardEditsOnLeave()
            }
        }
    }
    OccurScreen(
        state = state,
        onClose = onBack,
        onJump = { match -> viewModel.jumpTo(match, onJump) },
        onOpenDrawer = onOpenDrawer,
        quickPanelOpen = quickPanelOpen,
        onOpenQuickPanel = onOpenQuickPanel,
        onCloseQuickPanel = onCloseQuickPanel,
        findPanelOpen = findPanelOpen,
        onOpenFindPanel = onOpenFindPanel,
        onCloseFindPanel = onCloseFindPanel,
        onSwitchToBuffer = onSwitchToBuffer,
        onKillBuffer = onKillBuffer,
        onClockOut = onClockOut,
        onOpenCapture = onOpenCapture,
        onClocktable = onClocktable,
        onOpenAgenda = onOpenAgenda,
        onProjectReplace = onProjectReplace,
        killRing = killRing,
        editState = editState,
        editStateLive = { viewModel.editState.value },
        onEnterEdit = viewModel::enterEdit,
        onUpdateEdit = viewModel::updateEdit,
        onAbortEdit = viewModel::abortEdit,
        onCeaseEdit = viewModel::ceaseEdit,
        editNotice = editNotice,
        onNoticeShown = viewModel::dismissNotice,
        modifier = modifier,
    )
}

/**
 * The `*Occur*` buffer screen (S-041 FR-O3/§7, T-239; FR-O9 ред. M54 dogfood,
 * T-242): top bar «*Occur*» + ☰ (left panel) + ✕, subtitle «N совпадений в
 * <файл>» (+ truncation note), the stale banner (FR-O6) and the match list —
 * 1-based monospace line number + the line text with the match spans highlighted
 * on `primaryContainer` (the S-037 FR-S3 pattern). Loading/empty/unavailable are
 * explained states; an invalid regex never reaches this screen (FR-O1).
 *
 * Buffer parity (FR-O9): the M-x FAB ([MxFab], `occur-mx-fab`) overlays the
 * content area and opens the [MxPaletteSheet] with [MxCommands.forOccur]
 * (S-049: isearch + 3 buffer commands + global capture/agenda/clock-out/
 * clocktable/project pair, 10 when every callback is live); a right-to-left swipe opens
 * the right quick menu ([RightDrawerHost] + [MxQuickPanel] with
 * [MxCommands.QUICK_OCCUR]), a left-to-right swipe closes it or opens the left
 * drawer — the OutlineScreen gesture pattern (S-038 FR-G3/G4: the horizontal
 * detector consumes before the parent drawer's anchoredDraggable, the list
 * scroll/taps are untouched). The quick-panel openness is hoisted in AppRoot;
 * «Назад» closes it first (BackOutcome.CloseQuickPanel, priorities unchanged).
 *
 * Inplace find (FR-O10 ред. M54 dogfood-2, T-243): «Найти» (isearch-forward)
 * opens [OccurFindPanel] BELOW the list (the S-038 FR-F1 pattern — the FAB
 * overlay of the list area is never covered). The corpus is the text of ALL
 * snapshot matches ([TextFind.matches], substring, case-insensitive); the find
 * spans paint OVER the occur spans, the current match gets its own colour.
 * The panel state is the screen's (`rememberSaveable`), BackRouting is NOT
 * changed (the S-037 precedent).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OccurScreen(
    state: OccurUiState,
    onClose: () -> Unit,
    onJump: (OccurMatch) -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    quickPanelOpen: Boolean = false,
    onOpenQuickPanel: () -> Unit = {},
    onCloseQuickPanel: () -> Unit = {},
    /**
     * Inplace-панель «Найти» (S-043 FR-5, T-254): открытость hoisted в AppRoot;
     * «Назад» закрывает её первой (CloseFindPanel). Дефолты — прямые вызовы/тесты.
     */
    findPanelOpen: Boolean = false,
    onOpenFindPanel: () -> Unit = {},
    onCloseFindPanel: () -> Unit = {},
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    /** S-052: global `org-clock-out` (any mirrored file). */
    onClockOut: (() -> Unit)? = null,
    /** S-049 FR-4: global capture from the buffer screen; `null` hides it. */
    onOpenCapture: (() -> Unit)? = null,
    /** S-049 FR-4: clocktable for the file of the occur snapshot. */
    onClocktable: ((String?) -> Unit)? = null,
    /** S-049 FR-4: typed navigation to the agenda. */
    onOpenAgenda: (() -> Unit)? = null,
    /** S-049 FR-4: project-replace pair (`true` — regexp). */
    onProjectReplace: ((Boolean) -> Unit)? = null,
    /** S-061 (T-353): общий kill-ring приложения для `M-w` (внедряемый, T-322). */
    killRing: KillRing? = null,
    /** S-065 (T-367): edit-состояние VM — единственный владелец текстов
     *  (`null` — read-only occur). */
    editState: OccurEditState? = null,
    /** Живое чтение edit-состояния VM для обработчиков: серия клавиш обгоняет
     *  рекомпозицию (урок T-353) — композиционная проекция отстаёт. */
    editStateLive: () -> OccurEditState? = { editState },
    /** Вход в edit-режим (VM.enterEdit); `false` — нет снапшота/пустой. */
    onEnterEdit: (Int?, Int) -> Boolean = { _, _ -> false },
    /** Публикация результата чистой операции (VM.updateEdit). */
    onUpdateEdit: (OccurEditState) -> Unit = {},
    /**
     * `C-c C-k` (VM.abortEdit): число отброшенных dirty-строк; `null` — команда
     * была инертна (apply в полёте: ничего не отброшено, сообщения нет).
     */
    onAbortEdit: () -> Int? = { 0 },
    /**
     * `C-c C-c` (VM.ceaseEdit, S-065 FR-5): apply пакета; исход приходит
     * асинхронно — [editNotice].
     */
    onCeaseEdit: () -> Unit = {},
    /** One-shot исход apply (VM.notice): применённый пакет или причина отказа. */
    editNotice: OccurEditNotice? = null,
    /** Экран показал уведомление (VM.dismissNotice). */
    onNoticeShown: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val closeLabel = stringResource(R.string.drawer_buffer_close)
    val drawerLabel = stringResource(R.string.drawer_open)
    // S-065 (T-367): сообщения edit-режима (lint: stringResource, не context).
    val editEmptyMessage = stringResource(R.string.occur_edit_empty)
    val editAbortedMessage = stringResource(R.string.occur_edit_aborted)
    val editWrongModeMessage = stringResource(R.string.occur_edit_wrong_mode)

    // ------------------------------------------------------------------
    // Inplace find over the match texts (S-041 FR-O10 ред. M54 dogfood-2,
    // T-243; the OutlineScreen S-037 FR-S pattern). The panel state is the
    // screen's; closing clears the query, so the highlight disappears. The
    // corpus is snapshot.matches[].text — the WHOLE list (≤1000), substring,
    // case-insensitive (TextFind), no regex. A new query or a replaced
    // snapshot recomputes the matches and restarts at the first one.
    // ------------------------------------------------------------------
    // ред. S-043 FR-5 (T-254): the panel OPENNESS is hoisted in AppRoot
    // ([findPanelOpen], the quickPanelOpen pattern) so the single root «Назад»
    // dispatcher closes it first (BackOutcome.CloseFindPanel). The query and
    // the substring/regex mode stay the screen's; closing clears the query.
    val findOpen = findPanelOpen
    var findQuery by rememberSaveable { mutableStateOf("") }
    var findRegexMode by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(findOpen) {
        if (!findOpen) findQuery = ""
    }
    val snapshot = (state as? OccurUiState.Ready)?.snapshot
    // S-065 (T-367): edit-состояние VM — единственный владелец текстов в
    // OCCUR_EDIT; find-панель ищет по ОТОБРАЖАЕМЫМ текстам (ред. F-7).
    // currentEditState — живое значение для обработчиков (серия клавиш
    // обгоняет рекомпозицию, урок T-353).
    val currentEditState by rememberUpdatedState(editState)
    val editing = editState != null
    val findCorpus: List<String> =
        editState?.texts ?: snapshot?.matches?.map { it.text } ?: emptyList()
    val findComputation: Pair<List<OccurFindMatch>, String?> =
        remember(findCorpus, findQuery, findRegexMode) {
            if (findCorpus.isEmpty() || findQuery.isBlank()) {
                emptyList<OccurFindMatch>() to null
            } else {
                val matches = ArrayList<OccurFindMatch>()
                var regexError: String? = null
                findCorpus.forEachIndexed { index, text ->
                    val ranges: List<IntRange> = if (findRegexMode) {
                        when (val result = RegexFind.matches(text, findQuery)) {
                            is FindResult.Found -> result.ranges
                            is FindResult.InvalidRegex -> {
                                regexError = result.message
                                emptyList()
                            }
                        }
                    } else {
                        TextFind.matches(text, findQuery)
                    }
                    for (range in ranges) {
                        matches += OccurFindMatch(rowIndex = index, range = range)
                    }
                }
                matches to regexError
            }
        }
    val findMatches = findComputation.first
    val findRegexError = findComputation.second
    var currentIndex by remember(findCorpus, findQuery, findRegexMode) { mutableStateOf(0) }
    val currentMatch = findMatches.getOrNull(currentIndex)
    val matchesByRow = remember(findMatches) { findMatches.groupBy { match -> match.rowIndex } }
    // FR-O10; ред. S-043 FR-5 (T-254, T-262): the list scrolls to the row of the
    // current match positioned ~10% of the viewport height from the top — for
    // EVERY match, including a row that is already on screen (the shared
    // outline helper: scrollBy for a visible row, scrollToItem otherwise).
    val listState: LazyListState = rememberLazyListState()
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

    // ------------------------------------------------------------------
    // M-x palette of the buffer (S-041 FR-O9, T-242; ред. dogfood-2, T-243):
    // isearch-forward + the three buffer commands; the dispatcher mirrors the
    // outline runMxCommand (target=buffer).
    // ------------------------------------------------------------------
    // S-049 FR-4: global commands join the buffer palette while their live
    // callback exists (the FR-T5 pattern). `org-clocktable` also needs the
    // snapshot's file — without it the command would be a dead item.
    val mxCommands = remember(
        snapshot,
        onClockOut,
        onOpenCapture,
        onClocktable,
        onOpenAgenda,
        onProjectReplace,
    ) {
        MxCommands.forOccur().filter { command ->
            when (command.id) {
                MxCommands.ORG_CLOCK_OUT -> onClockOut != null
                MxCommands.ORG_CAPTURE -> onOpenCapture != null
                MxCommands.ORG_CLOCKTABLE ->
                    onClocktable != null && snapshot?.sourcePath != null
                MxCommands.ORG_AGENDA_LIST -> onOpenAgenda != null
                MxCommands.PROJECT_REPLACE,
                MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
                -> onProjectReplace != null
                else -> true
            }
        }
    }
    var mxSheetOpen by rememberSaveable { mutableStateOf(false) }
    // Диспетчер команд палитры (runMxCommand) объявлен НИЖЕ локальных функций
    // occur-edit (S-065 T-368): его ветки диспетчеризуют вход/apply/abort
    // через функции экрана — порядок объявлений Kotlin.
    // S-058 FR-5 (ревью D-14): панель, открытая по C-s, сразу принимает
    // запрос — фокус получает её поле, а не скрытый держатель ввода.
    // Фокус — только при открытии по клавише (C-s/C-r); открытие тапом
    // (M-x, правая панель) фокус не навязывает.
    val findFieldFocus = remember { FocusRequester() }
    var focusFindOnOpen by remember { mutableStateOf(false) }
    LaunchedEffect(findOpen) {
        if (findOpen && focusFindOnOpen) {
            focusFindOnOpen = false
            runCatching { findFieldFocus.requestFocus() }
        }
    }
    // S-060 (T-329): хост ввода KeyHostView (был EmacsKeyboardHost + поле
    // 1 dp): клавиши работают на входе без тапа (OQ-055); у occur не было
    // `M-s o` — наследованный префикс гасится поглощением. Журнал — в хосте
    // (`ui.occur.key`, `ui.mx.open screen=occur`), формат прежний.
    val pageScope = rememberCoroutineScope()
    val occurKm = remember { occurKeymap() }
    // S-065 FR-1/FR-3 (T-367): карта edit-режима — голые символы не команды.
    val occurEditKm = remember { occurEditKeymap() }
    val hostController = remember { KeyHostController("occur", occurKm) }

    // --- S-061 (T-353): буферная модель *Occur* ------------------------------
    // Буфер = тексты строк снапшота (1 match = 1 строка буфера; номер строки —
    // вне буфера, как колонка времени повестки). Пересборка только при смене
    // снапшота (NFR-1). Point/mark hoisted в экране (паттерн outline T-352).
    // S-065 FR-2 (T-367): в OCCUR_EDIT буфер пересобирается из отредактированных
    // текстов на каждое изменение текста (исключение из S-061 FR-2, снапшот
    // ≤1000 строк); ключ — структурное равенство текстов, движения point
    // (withPoint) буфер не пересобирают.
    val buffer = remember(snapshot, editState?.texts) {
        ListBuffer(editState?.texts ?: snapshot?.matches?.map { it.text } ?: emptyList())
    }
    // Ревью T-353 D-2 (класс D-4 T-352): pageCursor читает проекцию ПОСЛЕ
    // анимации — данные за это время могли пересобраться.
    val currentBuffer by rememberUpdatedState(buffer)
    var point by remember { mutableIntStateOf(0) }
    var mark by remember { mutableStateOf<Int?>(null) }
    // Ревью M86 (находка 7; круг 2 — N3/N4): строка и колонка point
    // последней edit-сессии — в координатах СТРОКИ (не offset: строки выше
    // тоже правятся). При выходе из режима тексты меняются обратно
    // (abort/отказ) — point клампится к ЭТОЙ строке и колонке, иначе
    // удлинившаяся строка уводит его на следующую (`buffer.clamp` знает
    // только общую длину). rememberSaveable: поворот восстанавливает пару.
    var lastEditRow by rememberSaveable { mutableIntStateOf(-1) }
    var lastEditCol by rememberSaveable { mutableIntStateOf(0) }
    var goalColumn by remember { mutableStateOf<Int?>(null) }
    var noMarkBanner by remember { mutableStateOf(false) }
    LaunchedEffect(noMarkBanner) {
        if (noMarkBanner) {
            delay(3000)
            noMarkBanner = false
        }
    }
    // S-061 §8: смена снапшота пересобирает буфер — point клампится, mark снят.
    // В edit-режиме пересборка идёт от правок (T-367): point/mark ведёт
    // applyEdit, сброс здесь не нужен.
    LaunchedEffect(buffer) {
        if (currentEditState == null) {
            val row = lastEditRow
            if (row >= 0 && row < buffer.lineCount) {
                // Колонка — из edit-сессии, не из offset отредактированного
                // буфера (круг 2, N3): строки выше могли изменить длину.
                point = buffer.offsetOf(row, lastEditCol.coerceIn(0, buffer.lineLength(row)))
            } else {
                point = buffer.clamp(point)
            }
            mark = null
            goalColumn = null
            lastEditRow = -1
        }
    }
    // T-367: point.edit следует за VM-состоянием — вход и поворот (правки
    // живут в VM, ред. F-9); на правках идемпотентен с applyEdit.
    LaunchedEffect(editing, buffer) {
        val es = currentEditState ?: return@LaunchedEffect
        val row = es.matches.indexOfFirst { it.line == es.pointLine }
        if (row >= 0) {
            point = buffer.offsetOf(row, es.pointColumn)
            lastEditRow = row
            lastEditCol = es.pointColumn
        }
    }
    val regionBounds = remember(mark, point) {
        mark?.let { m -> minOf(m, point) to maxOf(m, point) }
    }
    val regionChars = regionBounds?.let { it.second - it.first }
    val clipboard = LocalClipboardManager.current

    // --- S-065 (T-367): occur-edit — ввод, правки, вход/выходы ---------------
    // Подсказка входа и сообщения (abort/пустой снапшот/исход apply) —
    // авто-скрытие 3 с, паттерн noMarkBanner.
    var editHint by remember { mutableStateOf(false) }
    LaunchedEffect(editHint) {
        if (editHint) {
            delay(3000)
            editHint = false
        }
    }
    /**
     * Сообщение edit-режима. [id] отличает равные тексты (состояние сливает
     * равные значения — таймер авто-скрытия перезапускается);
     * [error] — отказ/предупреждение (errorContainer) или результат apply
     * (primaryContainer, стиль Emacs message).
     */
    class OccurMessage(val id: Int, val text: String, val error: Boolean)

    var editMessage by remember { mutableStateOf<OccurMessage?>(null) }
    var editMessageSeq by remember { mutableIntStateOf(0) }
    LaunchedEffect(editMessage) {
        if (editMessage != null) {
            delay(3000)
            editMessage = null
        }
    }

    fun showEditMessage(text: String, error: Boolean = true) {
        editMessageSeq++
        editMessage = OccurMessage(editMessageSeq, text, error)
    }

    // S-065 FR-5 (T-368): исход apply — сообщение результата/причины отказа
    // (§7, без диалога). Текст читается в композиции (stringResource), one-shot
    // VM гасится после показа.
    val editNoticeMessage: String? = if (editNotice == null) {
        null
    } else {
        when (val event = editNotice.event) {
            is OccurEditEvent.Applied -> stringResource(
                if (event.toBuffer) {
                    R.string.occur_edit_applied_buffer
                } else {
                    R.string.occur_edit_applied_file
                },
                event.count,
            )

            is OccurEditEvent.Refused -> stringResource(
                when (event.reason) {
                    OccurApplyRefusal.LINE_CHANGED,
                    OccurApplyRefusal.LINE_MISSING,
                    -> R.string.occur_edit_refused_line

                    OccurApplyRefusal.SOURCE_UNAVAILABLE -> R.string.occur_edit_refused_unavailable
                    OccurApplyRefusal.SAVE_ERROR -> R.string.occur_edit_refused_save
                    OccurApplyRefusal.BUFFER_DIRTY -> R.string.occur_edit_refused_dirty_buffer
                    OccurApplyRefusal.LINE_UNSUPPORTED -> R.string.occur_edit_refused_unsupported
                    else -> R.string.occur_edit_refused_changed
                },
            )
        }
    }
    val editNoticeIsError: Boolean = editNotice?.event is OccurEditEvent.Refused
    LaunchedEffect(editNotice) {
        if (editNotice != null) {
            showEditMessage(editNoticeMessage!!, error = editNoticeIsError)
            onNoticeShown()
        }
    }

    /**
     * Живой буфер edit-операций: тексты VM, не композиционный remember —
     * серия клавиш обгоняет рекомпозицию (урок T-353). Вне edit — прежний
     * буфер снапшота.
     */
    fun liveBuffer(): ListBuffer =
        editStateLive()?.let { ListBuffer(it.texts) } ?: buffer

    /** Синхронизация point экрана → OccurEditState (до операции/после движения). */
    fun syncEditPoint(buf: ListBuffer) {
        val es = editStateLive() ?: return
        if (buf.lineCount == 0) return
        val pos = buf.positionOf(point)
        val line = es.matches.getOrNull(pos.row)?.line ?: return
        lastEditRow = pos.row
        lastEditCol = pos.col
        onUpdateEdit(es.withPoint(line, pos.col))
    }

    /**
     * Правка строки под point (FR-2): withPoint ДО операции, point/mark ПОСЛЕ
     * ведутся синхронно; mark внутри изменённой строки клампится к её концу,
     * в остальных — пересчитывается под сдвиг offset'ов (контракт T-367).
     */
    fun applyEdit(op: (OccurEditState) -> OccurEditState) {
        val es = editStateLive() ?: return
        val buf = ListBuffer(es.texts)
        if (buf.lineCount == 0) return
        val pos = buf.positionOf(point)
        val line = es.matches.getOrNull(pos.row)?.line ?: return
        val oldMark = mark
        val updated = op(es.withPoint(line, pos.col))
        onUpdateEdit(updated)
        val newBuf = ListBuffer(updated.texts)
        val newRow = updated.matches.indexOfFirst { it.line == updated.pointLine }
        if (newRow >= 0) {
            point = newBuf.offsetOf(newRow, updated.pointColumn)
            lastEditRow = newRow
            lastEditCol = updated.pointColumn
        }
        mark = oldMark?.let { m ->
            val mp = buf.positionOf(m)
            // Mark в редактируемой строке держится за текст (Emacs): правка до
            // него сдвигает колонку, правка, накрывшая его, ставит его в начало
            // изменения (ревью M86, находка 4) — M-w копирует отредактированный
            // текст региона целиком, а не «top bod». Диапазон правки — ТОЧНЫЙ
            // (обе операции occur-edit правят в point), а не выведенный из
            // общего префикса/суффикса (круг 2, N5: повторяющиеся символы).
            val col = if (mp.row == pos.row) {
                val oldLength = buf.lineLength(pos.row)
                val newLength = newBuf.lineLength(pos.row)
                val delta = newLength - oldLength
                // Вставка: [p, p) длиной delta (p = точка после минус delta);
                // удаление: [p', p' − delta) (p' = точка после).
                val changeStart = if (delta >= 0) updated.pointColumn - delta else updated.pointColumn
                val changeEnd = if (delta >= 0) changeStart else changeStart - delta
                occurMarkColumnAfterEdit(mp.col, oldLength, changeStart, changeEnd, newLength)
            } else {
                mp.col
            }
            newBuf.offsetOf(mp.row, col)
        }
        goalColumn = null
        // Автоскролл: строка под point видна (паттерн movePoint).
        if (newRow >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == newRow }) {
            pageScope.launch { listState.animateScrollToItem(newRow) }
        }
    }

    /** Self-insert голых key-событий (FR-3): charFor; коммиты — onCommitText. */
    fun editSelfInsert(input: KeyInput) {
        val ch = selfInsertChar(input) ?: return
        applyEdit { it.insert(ch.toString()) }
    }

    /** `e` (FR-1): вход в edit-режим; пустой снапшот инертен с подсказкой (§8). */
    fun enterEditMode() {
        // S-065 (T-368, ред. F-8): команда вне своего режима — no-op + сообщение
        // (достижимо только через M-x: в edit-режиме `e` — текст).
        if (editing) {
            showEditMessage(editWrongModeMessage)
            return
        }
        val buf = buffer
        val row = buf.rowOf(point)
        val line = snapshot?.matches?.getOrNull(row)?.line
        val col = point - buf.lineStartOffset(row)
        if (onEnterEdit(line, col)) {
            lastEditRow = row
            lastEditCol = col
            editHint = true
        } else if (state is OccurUiState.Empty) {
            showEditMessage(editEmptyMessage)
        }
    }

    /** `C-c C-k` (FR-6): отброс правок + выход в read-only. */
    fun abortEditMode() {
        if (!editing) {
            // Только M-x (в read-only `C-c C-k` не связан): ред. F-8.
            showEditMessage(editWrongModeMessage)
            return
        }
        // Ревью M86 (находка 5): abort в полёте apply инертен — «Правки
        // отброшены» было бы ложью (пакет завершается успехом).
        if (onAbortEdit() != null) showEditMessage(editAbortedMessage)
    }

    /**
     * `C-c C-c` (FR-5): apply пакета. Сам режим закрывает VM (без dirty —
     * просто выход, §8); исход приходит уведомлением [editNotice].
     */
    fun ceaseEditMode() {
        if (!editing) {
            // Только M-x (в read-only `C-c C-c` — прыжок): ред. F-8.
            showEditMessage(editWrongModeMessage)
            return
        }
        onCeaseEdit()
    }

    /** Движение point по offset-ам буфера (S-061 FR-3); журнал пишет KeyHost. */
    fun movePoint(command: EmacsMotion.Command) {
        val buf = if (editing) liveBuffer() else buffer
        if (buf.lineCount == 0) return
        val result = EmacsMotion.move(buf, point, command, goalColumn = goalColumn)
        goalColumn = result.goalColumn
        // Ревью M86 (круг 2, N6): EmacsMotion считает UTF-16-единицы — point
        // не остаётся между половинами не-BMP символа: вперёд — за пару,
        // остальные движения — перед ней (OQ-S065-7 для прочих поверхностей).
        point = occurCharBoundaryOffset(buf, result.offset, forward = command == EmacsMotion.Command.FORWARD_CHAR)
        if (editing) syncEditPoint(buf)
        // Автоскролл: строка под point должна быть видна (FR-3, проекция).
        val row = buf.rowOf(point)
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == row }) {
            pageScope.launch { listState.animateScrollToItem(row) }
        }
    }

    /** Тап ставит point в символ и снимает mark (S-061 FR-4, S-059 FR-2). */
    fun setPointAt(offset: Int) {
        goalColumn = null
        mark = null
        point = occurCharBoundaryOffset(buffer, buffer.clamp(offset), forward = false)
        if (editing) syncEditPoint(liveBuffer())
    }

    /** C-SPC: mark в point, повторный снимает (S-059 FR-2); пустой буфер inert. */
    fun setMarkCommand() {
        if (buffer.lineCount == 0) return
        mark = if (mark != null) null else point
    }

    /** M-w: символьный регион в системный буфер + общий kill-ring (S-059 FR-4). */
    fun copyRegionCommand() {
        // Границы — из ЖИВЫХ mark/point (не remember-проекции): серия клавиш
        // может обогнать рекомпозицию (урок круга 1 T-353).
        val m = mark
        val bounds = m?.let { minOf(it, point) to maxOf(it, point) }
        // S-059 §8: пустой регион (mark == point) — no-op, копии нет
        // (канон версии T-316: regionText null → баннер).
        if (bounds == null || bounds.first == bounds.second) {
            noMarkBanner = true
            return
        }
        val text = (if (editing) liveBuffer() else buffer).text(bounds.first, bounds.second)
        clipboard.setText(AnnotatedString(text))
        killRing?.push(text)
        mark = null
        // S-059 FR-4: point остаётся на конце копии (оба направления региона).
        point = bounds.second
        goalColumn = null
        if (editing) syncEditPoint(liveBuffer())
        // Ревью T-353 D-7: конец копии может быть за экраном (обратный
        // регион) — окно следует за point, как в movePoint (FR-5).
        val row = buffer.rowOf(point)
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == row }) {
            pageScope.launch { listState.animateScrollToItem(row) }
        }
    }

    /** RET/двойной тап: прыжок в строку снапшота под point (S-061 FR-4). */
    fun jumpAtPoint() {
        val match = snapshot?.matches?.getOrNull(buffer.rowOf(point)) ?: return
        // T-329 (урок editorScan): прыжок уводит экран из композиции — гасим
        // фокус хоста ДО этого.
        hostController.releaseFocusForNavigation()
        onJump(match)
    }

    /**
     * `occur-mode-goto-occurrence` (FR-1): прыжок под point — только в
     * read-only. В edit-режиме прыжок уводил бы экран и отбрасывал правки
     * (FR-7; паритет инертных RET/двойного тапа) — no-op + сообщение.
     */
    fun gotoOccurrence() {
        if (editing) {
            showEditMessage(editWrongModeMessage)
            return
        }
        jumpAtPoint()
    }

    /** C-v/M-v: окно едет страницей, point прижимается к видимой строке (S-058 FR-3). */
    fun pageCursor(down: Boolean) {
        pageScope.launch {
            listState.animateScrollPage(down)
            val buf = currentBuffer
            if (buf.lineCount == 0) return@launch
            val row = buf.rowOf(point)
            val layout = listState.layoutInfo
            val visibleRows = PageScroll.visibleRowIndices(
                layout.visibleItemsInfo, layout.viewportEndOffset, down,
            )
            val target = PageScroll.clampIndex(row, visibleRows, down) ?: return@launch
            // Строка снапшота = одна строка буфера: колонка сохраняется,
            // клампится длиной целевой строки (offsetOf).
            val col = point - buf.lineStartOffset(row)
            val offset = buf.offsetOf(target, col)
            if (offset != point) {
                goalColumn = null
                point = offset
                if (editing) syncEditPoint(liveBuffer())
            }
        }
    }

    /**
     * Исполнение команд хоста (S-058, имена = прежние журнальные):
     * `Alt+x` — палитра, при открытой панели повторный `C-s`/`C-r` листает
     * матчи (ревью D-2), `C-g` закрывает панель/снимает mark, `C-v`/`M-v` —
     * страница списка с клампом point (T-311, S-061 FR-3).
     */
    fun onHostCommand(name: String, source: InputSource) {
        // S-061 FR-3 (T-353): движения point по offset-ам буфера. Страницы
        // C-v/M-v НЕ движения point: они катят окно через pageCursor —
        // исключаем SCROLL_UP/DOWN из резолва (урок круга 3 T-352).
        val motion = EmacsMotion.Command.entries.firstOrNull {
            it.logName == name &&
                it != EmacsMotion.Command.SCROLL_UP &&
                it != EmacsMotion.Command.SCROLL_DOWN
        }
        if (motion != null) {
            if (!mxSheetOpen) movePoint(motion)
            return
        }
        when (name) {
            Keymaps.CMD_MX -> mxSheetOpen = true
            Keymaps.CMD_ISEARCH_FORWARD -> {
                if (!findOpen) {
                    focusFindOnOpen = true
                    onOpenFindPanel()
                } else if (findMatches.isNotEmpty()) {
                    currentIndex = (currentIndex + 1) % findMatches.size
                }
            }
            Keymaps.CMD_ISEARCH_BACKWARD -> {
                if (!findOpen) {
                    focusFindOnOpen = true
                    onOpenFindPanel()
                } else if (findMatches.isNotEmpty()) {
                    currentIndex = (currentIndex - 1 + findMatches.size) % findMatches.size
                }
            }
            Keymaps.CMD_KEYBOARD_QUIT -> when {
                findOpen -> onCloseFindPanel()
                mark != null -> mark = null
                else -> mxSheetOpen = false
            }
            Keymaps.CMD_SCROLL_UP -> pageCursor(down = true)
            Keymaps.CMD_SCROLL_DOWN -> pageCursor(down = false)
            // S-061 FR-3/FR-4 (T-353): mark, копия региона, прыжок под point.
            "set-mark-command" -> if (!mxSheetOpen) setMarkCommand()
            "kill-ring-save" -> if (!mxSheetOpen) copyRegionCommand()
            "ret" -> if (!mxSheetOpen) jumpAtPoint()
            // S-065 (T-367/T-368): occur-edit — вход/выходы, newline-обрезка, DEL.
            // «newline»/«delete-backward-char» — фундаментальные команды
            // OCCUR_EDIT (whitelist, паритет-страж OccurKeymapParityTest).
            OCCUR_CMD_EDIT_MODE -> if (!mxSheetOpen) enterEditMode()
            OCCUR_CMD_CEASE_EDIT -> if (!mxSheetOpen) ceaseEditMode()
            OCCUR_CMD_ABORT_EDIT -> if (!mxSheetOpen) abortEditMode()
            OCCUR_CMD_GOTO_OCCURRENCE -> if (!mxSheetOpen) gotoOccurrence()
            "newline" -> if (editing && !mxSheetOpen) applyEdit { it.insert("\n") }
            "delete-backward-char" -> if (editing && !mxSheetOpen) applyEdit { it.deleteBackward() }
        }
    }
    // S-060 (T-329): фокус-менеджмент — паттерн повестки/outline (T-328):
    // диалог (палитра) гасит IME-связь хоста — первый Back закрывает её, а
    // не клавиатуру (FR-10); после закрытия фокус возвращается хосту
    // (клавиши без повторного тапа, d10), экранная клавиатура — только если
    // была до диалога (подъём по тапу, P-003); панель «Найти» открыта —
    // фокус у её поля (ревью D-14).
    LaunchedEffect(findOpen, mxSheetOpen) {
        when {
            mxSheetOpen -> {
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
    // S-065 FR-3 (T-367): self-insert голых символов в OCCUR_EDIT — hook
    // несвязанного ввода контроллера (key-события) + hook целого коммита
    // (обрезка `\n` на целом коммите, FR-2). Вне edit-режима hooks сняты —
    // поведение read-only occur прежне.
    LaunchedEffect(editing) {
        hostController.onUnboundInput =
            if (editing) { input -> editSelfInsert(input) } else null
        hostController.onCommitText =
            if (editing) { text -> applyEdit { it.insert(text) } } else null
    }
    val runMxCommand: (MxCommand) -> Unit = { command ->
        when (command.id) {
            // FR-O10: «Найти» opens the inplace panel; the query is NEVER
            // logged (privacy, the S-037 FR-S6 pattern).
            MxCommands.ISEARCH_FORWARD -> {
                onOpenFindPanel()
                AppLog.event(
                    "ui.occur.find_open",
                    attributes = mapOf("matches" to findMatches.size.toString()),
                )
            }
            MxCommands.KILL_BUFFER -> onKillBuffer?.invoke()
            MxCommands.LIST_BUFFERS -> onOpenDrawer?.invoke()
            MxCommands.SWITCH_TO_BUFFER -> onSwitchToBuffer?.invoke()
            // S-052: global clock-out.
            MxCommands.ORG_CLOCK_OUT -> onClockOut?.invoke()
            // S-049 FR-4: global capture / agenda / clocktable / project pair.
            MxCommands.ORG_CAPTURE -> onOpenCapture?.invoke()
            MxCommands.ORG_CLOCKTABLE -> onClocktable?.invoke(snapshot?.sourcePath)
            MxCommands.ORG_AGENDA_LIST -> onOpenAgenda?.invoke()
            MxCommands.PROJECT_REPLACE -> onProjectReplace?.invoke(false)
            MxCommands.PROJECT_QUERY_REPLACE_REGEXP -> onProjectReplace?.invoke(true)
            // S-065 FR-1/FR-5 (T-368): occur-edit — те же обработчики, что у
            // клавиш; команда вне своего режима — no-op + сообщение (ред. F-8).
            OCCUR_CMD_EDIT_MODE -> enterEditMode()
            OCCUR_CMD_CEASE_EDIT -> ceaseEditMode()
            OCCUR_CMD_ABORT_EDIT -> abortEditMode()
            OCCUR_CMD_GOTO_OCCURRENCE -> gotoOccurrence()
        }
        // FR-O9/FR-M2: управление буферами — target=buffer; файловые
        // диспетчеры — target=file. Запрос палитры не логируется.
        val target = when (command.id) {
            MxCommands.KILL_BUFFER,
            MxCommands.LIST_BUFFERS,
            MxCommands.SWITCH_TO_BUFFER,
            MxCommands.ISEARCH_FORWARD,
            // S-065: occur-edit правит содержимое буфера *Occur* → source.
            OCCUR_CMD_EDIT_MODE,
            OCCUR_CMD_CEASE_EDIT,
            OCCUR_CMD_ABORT_EDIT,
            OCCUR_CMD_GOTO_OCCURRENCE,
            -> "buffer"
            else -> "file"
        }
        AppLog.event(
            "ui.mx.command",
            attributes = mapOf("id" to command.id, "target" to target),
        )
    }
    if (mxSheetOpen) {
        MxPaletteSheet(
            commands = mxCommands,
            onDismiss = { mxSheetOpen = false },
            onCommand = { command ->
                mxSheetOpen = false
                runMxCommand(command)
                // Гейт M81 (класс T-329): навигационная команда могла
                // запушить экран — гасим фокус до смерти хоста.
                hostController.releaseFocusForNavigation()
            },
        )
    }

    // S-038 FR-G3/FR-G4 (ред. T-228), FR-O9: horizontal swipe on the screen root
    // (the OutlineScreen pattern, порог ≈56.dp). Right-to-left opens the quick
    // RIGHT panel; left-to-right closes it when open, otherwise opens the left
    // drawer. Keyed by quickPanelOpen so the branches see the fresh panel state;
    // the AppRoot callbacks read stable state holders (no stale captures).
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    Box(
        modifier = modifier
            .fillMaxSize()
            // S-060 (T-329): экранные C-s/C-r/C-g при фокусе в поле панели
            // (FR-7); аппаратные при фокусе хоста идут в View напрямую.
            .panelKeysForward(
                hostController,
                enabled = findOpen && !mxSheetOpen,
            )
            .testTag("occur-screen")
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
                                    "ui.occur.quick_open",
                                    attributes = mapOf("screen" to "occur"),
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
                            text = stringResource(R.string.occur_title),
                            fontFamily = AppMono,
                        )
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
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .testTag("occur-close")
                                .semantics { contentDescription = closeLabel },
                        ) {
                            Text("✕", fontFamily = FontFamily.Default)
                        }
                    },
                )
            },
        ) { padding ->
            // FR-O10 (the S-038 FR-F1 pattern, ред. T-230): the content is a
            // Column — the list area (Box, weight 1f) carries the M-x FAB as
            // its bottom-end overlay (outside the LazyColumn — the list scroll
            // is never intercepted, S-038 FR-M1/NFR-2); the find panel BELOW
            // shrinks this area, so the FAB is never covered by the panel.
            // The FAB stays available in every state: the buffer commands
            // (list/switch/kill) apply to the session, not the matches.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    // S-043 FR-5 (ред. T-262, круг 3): пока открыта клавиатура
                    // (панель поиска), контент ужимается НАД IME — иначе система
                    // панорамирует окно (adjustPan) и матч «на 10% верха списка»
                    // уходит за кромку экрана. Паттерн — как в EditorScreen;
                    // viewport списка после ужатия = видимая область, gap 10%
                    // считается от него.
                    .imePadding(),
            ) {
                // S-060 (T-329): хост ввода — KeyHostView; фокус на входе,
                // экранная клавиатура — по тапу по контенту (P-003).
                KeyHost(
                    controller = hostController,
                    keymap = if (editing) occurEditKm else occurKm,
                    onCommand = { name, source -> onHostCommand(name, source) },
                    panelOwned = findOpen || mxSheetOpen,
                    modifier = Modifier.testTag("occur-key-host"),
                )
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (state) {
                        OccurUiState.Loading -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = stringResource(R.string.occur_loading),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.testTag("occur-loading"),
                                )
                            }
                        }

                        OccurUiState.Unavailable -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.occur_unavailable),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(24.dp)
                                    .testTag("occur-unavailable"),
                            )
                        }

                        OccurUiState.Empty -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.occur_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("occur-empty"),
                            )
                        }

                        is OccurUiState.Ready -> {
                            val readySnapshot = state.snapshot
                            Column(modifier = Modifier.fillMaxSize()) {
                                Text(
                                    text = stringResource(
                                        R.string.occur_count,
                                        readySnapshot.matches.size,
                                        readySnapshot.sourcePath.substringAfterLast('/'),
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .testTag("occur-count"),
                                )
                                if (readySnapshot.truncated) {
                                    Text(
                                        text = stringResource(R.string.occur_truncated),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .padding(horizontal = 16.dp)
                                            .testTag("occur-truncated"),
                                    )
                                }
                                if (state.stale) {
                                    Text(
                                        text = stringResource(R.string.occur_stale),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.primaryContainer)
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                            .testTag("occur-stale"),
                                    )
                                }
                                // S-065 FR-4 (T-367): modeline edit-режима +
                                // dirty-счётчик — статическая строка (не overlay,
                                // не конфликтует с region-modeline).
                                if (editing) {
                                    Text(
                                        text = stringResource(
                                            R.string.occur_edit_modeline,
                                            editState?.dirtyLines?.size ?: 0,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.primaryContainer)
                                            .padding(horizontal = 16.dp, vertical = 4.dp)
                                            .testTag("occur-edit-indicator"),
                                    )
                                }
                                // S-043 FR-5 (ред. T-262): пока открыта панель
                                // поиска, у списка есть нижний отступ ≈ viewport −
                                // gap — иначе матч у КОНЦА списка не поднимается на
                                // 10% верха (скролл клампится последней строкой).
                                // viewportHeight объявлен выше — он же ключ доводки.
                                val findBottomPad = with(LocalDensity.current) {
                                    MatchScrollPosition
                                        .bottomPadding(viewportHeight, findOpen)
                                        .toDp()
                                }
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        // S-058 FR-2 (T-310): тап по контенту
                                        // поднимает экранную клавиатуру (она
                                        // не приходит при входе).
                                        .pointerInput(Unit) {
                                            detectTapGestures(onTap = { hostController.showKeyboardFromTap() })
                                        }
                                        .testTag("occur-list"),
                                    contentPadding = PaddingValues(bottom = findBottomPad),
                                ) {
                                    itemsIndexed(
                                        readySnapshot.matches,
                                        key = { _, match -> match.line },
                                    ) { index, match ->
                                        // S-061 (T-353): point/регион в
                                        // координатах строки буфера.
                                        // S-065 FR-4 (T-367): в edit-режиме
                                        // строка показывает отредактированный
                                        // текст + dirty-маркер.
                                        val rowText = editState?.currentText(match.line) ?: match.text
                                        val rowDirty = editState?.dirtyLines?.contains(match.line) == true
                                        val rowStart = buffer.lineStartOffset(index)
                                        val pointCol =
                                            if (buffer.lineCount > 0 && buffer.rowOf(point) == index) {
                                                point - rowStart
                                            } else {
                                                null
                                            }
                                        val regionCols = regionBounds?.let { (a, b) ->
                                            val s = maxOf(a, rowStart)
                                            val e = minOf(b, rowStart + rowText.length)
                                            if (e > s) (s - rowStart) until (e - rowStart) else null
                                        }
                                        OccurMatchRow(
                                            match = match,
                                            editedText = if (editing) rowText else null,
                                            dirty = editing && rowDirty,
                                            editing = editing,
                                            findHighlights = if (findOpen) {
                                                matchesByRow[index]?.map { it.range }.orEmpty()
                                            } else {
                                                emptyList()
                                            },
                                            currentHighlight = if (findOpen) {
                                                currentMatch
                                                    ?.takeIf { it.rowIndex == index }
                                                    ?.range
                                            } else {
                                                null
                                            },
                                            pointCol = pointCol,
                                            regionCols = regionCols,
                                            onTapPoint = { col -> setPointAt(rowStart + col) },
                                            // S-061 FR-4: открытие — двойной
                                            // тап/RET. Двойной тап открывает
                                            // СВОЮ строку (point мог остаться
                                            // на другой — onClick при двойном
                                            // тапе не срабатывает).
                                            // T-367: в edit-режиме двойной тап
                                            // инертен (паритет RET-обрезки;
                                            // прыжок отбросил бы правки FR-7).
                                            // Ревью M86 (находка 10): спаны снапшота относятся к
                                            // тексту СКАНА; на dirty-строке edit-режима подсветка
                                            // считается по отредактированному тексту (та же query).
                                            spans = if (editing && rowDirty) {
                                                remember(snapshot?.query, match, rowText) {
                                                    occurEditedRowSpans(snapshot?.query.orEmpty(), match.line, rowText)
                                                }
                                            } else {
                                                match.spans
                                            },
                                            onOpen = {
                                                if (!editing) {
                                                    hostController.releaseFocusForNavigation()
                                                    onJump(match)
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    MxFab(
                        testTag = "occur-mx-fab",
                        onOpen = {
                            mxSheetOpen = true
                            AppLog.event("ui.mx.open", attributes = mapOf("screen" to "occur"))
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp),
                    )
                    // S-061 §7 (T-353): modeline региона — число СИМВОЛОВ.
                    if (regionChars != null) {
                        Text(
                            text = stringResource(R.string.occur_mark_region, regionChars),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .testTag("occur-mark-modeline"),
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
                                .testTag("occur-no-mark"),
                        )
                    }
                    // S-065 §7 (T-367): подсказка входа и сообщения edit-режима
                    // (abort/seam/пустой снапшот) — авто-скрытие 3 с.
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                    ) {
                        if (editHint) {
                            Text(
                                text = stringResource(R.string.occur_edit_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .testTag("occur-edit-hint"),
                            )
                        }
                        editMessage?.let { message ->
                            // T-368: отказ/предупреждение — errorContainer,
                            // результат apply — primaryContainer (стиль
                            // Emacs message, как подсказка входа).
                            val errorStyle = message.error
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (errorStyle) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (errorStyle) {
                                            MaterialTheme.colorScheme.errorContainer
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .testTag("occur-edit-message"),
                            )
                        }
                    }
                }
                // FR-O10: the «Найти» panel is the bottom-most element of the
                // content — below the list area whose bottom-end corner holds
                // the FAB overlay (S-038 FR-F1). ✕ removes the panel and the
                // find highlight; the snapshot/file are untouched. The panel
                // is screen state — BackRouting does NOT know about it.
                if (findOpen) {
                    OccurFindPanel(
                        query = findQuery,
                        matchIndex = currentIndex,
                        matchCount = findMatches.size,
                        onQueryChange = { query -> findQuery = query },
                        onPrevious = {
                            if (findMatches.isNotEmpty()) {
                                currentIndex =
                                    (currentIndex - 1 + findMatches.size) % findMatches.size
                                // FR-O10: the query itself is NEVER logged.
                                AppLog.event(
                                    "ui.occur.find_prev",
                                    attributes = mapOf("matches" to findMatches.size.toString()),
                                )
                            }
                        },
                        onNext = {
                            if (findMatches.isNotEmpty()) {
                                currentIndex = (currentIndex + 1) % findMatches.size
                                AppLog.event(
                                    "ui.occur.find_next",
                                    attributes = mapOf("matches" to findMatches.size.toString()),
                                )
                            }
                        },
                        regexMode = findRegexMode,
                        onToggleRegex = { findRegexMode = !findRegexMode },
                        regexError = findRegexError,
                        focusRequester = findFieldFocus,
                    )
                }
            }
        }
        // S-038 FR-G3 (ред. T-228), FR-O9: the right quick menu overlays the
        // content (the AgendaScreen/OutlineScreen pattern); openness hoisted in
        // AppRoot, «Назад» closes it first (CloseQuickPanel). The composition is
        // QUICK_OCCUR — the four buffer commands of S-041 FR-O9; S-049 FR-6
        // deliberately does not add the global FAB-palette commands here.
        RightDrawerHost(
            open = quickPanelOpen,
            onClose = onCloseQuickPanel,
            scrimTag = "occur-quick-panel-scrim",
            panelTag = "occur-quick-panel",
        ) {
            MxQuickPanel(
                commands = MxCommands.QUICK_OCCUR,
                onClose = onCloseQuickPanel,
                onCommand = { command ->
                    onCloseQuickPanel()
                    runMxCommand(command)
                },
            )
        }
    }
}

/**
 * One match row: 1-based monospace number (secondary) + highlighted text.
 * The find spans (FR-O10) paint OVER the occur spans; the current find match
 * gets its own colour on top of both. S-061 (T-353): point/region spans paint
 * on top of all of them; a single tap places point ([onTapPoint], character
 * column under the tap), a double tap opens the row ([onOpen]).
 */
@Composable
private fun OccurMatchRow(
    match: OccurMatch,
    onOpen: () -> Unit,
    findHighlights: List<IntRange> = emptyList(),
    currentHighlight: IntRange? = null,
    /** Колонка point в координатах строки (`null` — point в другой строке). */
    pointCol: Int? = null,
    /** Регион в координатах строки (`until`-диапазон), либо `null`. */
    regionCols: IntRange? = null,
    /** Одиночный тап ставит point в символ под тапом (S-061 FR-4). */
    onTapPoint: (Int) -> Unit = {},
    /** S-065 FR-4 (T-367): отредактированный текст строки (edit-режим). */
    editedText: String? = null,
    /** Спаны подсветки совпадений на [rowText] (на dirty-строке — пересчитанные). */
    spans: List<SearchHighlightSpan> = match.spans,
    /** Строка dirty (текст отличается от снапшота) — маркер «●». */
    dirty: Boolean = false,
    /** Edit-режим: колонка маркера видна (пустая у чистых строк). */
    editing: Boolean = false,
) {
    val rowText = editedText ?: match.text
    // S-061 (T-353): пассивный захват позиции тапа + координаты текста для
    // разрешения offset (паттерн AgendaRowShell/OutlineRow).
    var shellOrigin by remember { mutableStateOf(Offset.Zero) }
    var tapPos by remember { mutableStateOf(Offset.Zero) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var textBounds by remember { mutableStateOf(Rect.Zero) }
    val pointColor = MaterialTheme.colorScheme.primaryContainer
    // D-3 (ревью M83): base мемоизирован по стабильным ключам — на keystroke
    // item-лямбда рекомпозирует все видимые строки (читает point), но base
    // не пересобирается (FR-5/NFR-2); меняются только pointCol/regionCols.
    val highlight = SpanStyle(
        background = MaterialTheme.colorScheme.primaryContainer,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    val findStyle = SpanStyle(
        background = MaterialTheme.colorScheme.secondary,
        color = MaterialTheme.colorScheme.onSecondary,
    )
    val currentStyle = SpanStyle(
        background = MaterialTheme.colorScheme.tertiaryContainer,
        color = MaterialTheme.colorScheme.onTertiaryContainer,
    )
    val base = remember(
        rowText, spans, findHighlights, currentHighlight,
        highlight, findStyle, currentStyle,
    ) {
        highlightedText(
            rowText, spans, findHighlights, currentHighlight,
            highlight, findStyle, currentStyle,
        )
    }
    val display = remember(base, pointCol, regionCols, pointColor) {
        withPointRegionSpans(
            base, pointCol, regionCols,
            pointColor, pointColor.copy(alpha = 0.45f),
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("occur-match-${match.line}")
            .onGloballyPositioned { shellOrigin = it.boundsInWindow().topLeft }
            .semantics { selected = pointCol != null }
            // Пассивный захват позиции тапа (Initial-pass, не консюмит).
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    tapPos = down.position
                }
            }
            // S-061 FR-4: одиночный тап ставит point (НЕ открывает), двойной
            // открывает строку. Тап по номеру строки клампится в её начало.
            .combinedClickable(
                onClick = {
                    val col = tapColumn(
                        tapPos, shellOrigin, textBounds, textLayout, rowText.length,
                    )
                    onTapPoint(col)
                },
                onDoubleClick = onOpen,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = (match.line + 1).toString(),
            fontFamily = AppMono,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp),
        )
        // S-065 FR-4 (T-367): dirty-маркер строки в edit-режиме; у чистых
        // строк — пустая колонка той же ширины (текст не смещается).
        if (editing) {
            Text(
                text = if (dirty) "●" else " ",
                fontFamily = AppMono,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier
                    .width(14.dp)
                    .then(
                        if (dirty) Modifier.testTag("occur-edit-row-${match.line}") else Modifier,
                    ),
            )
        }
        Text(
            text = display,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { textLayout = it },
            modifier = Modifier.onGloballyPositioned { textBounds = it.boundsInWindow() },
        )
    }
}

/**
 * Occur spans on `primaryContainer` (the S-037 FR-S3 / SearchScreen pattern);
 * the find layer (FR-O10) goes ON TOP: finds on `secondary` (a clearly
 * distinct background in BOTH themes — the default M3 light
 * `secondaryContainer` #E8DEF8 is nearly identical to `primaryContainer`
 * #EADDFF), the current find match on `tertiaryContainer`. Later `addStyle`
 * spans win over earlier ones on overlap, so the layering never breaks the
 * text or the line numbers.
 */
// D-3 (ревью M83): не @Composable — стили передаёт вызывающий (читает тему),
// чтобы base мемоизировался remember по стабильным ключам (FR-5/NFR-2).
private fun highlightedText(
    text: String,
    spans: List<SearchHighlightSpan>,
    findHighlights: List<IntRange>,
    currentHighlight: IntRange?,
    highlight: SpanStyle,
    findStyle: SpanStyle,
    currentStyle: SpanStyle,
): AnnotatedString {
    return buildAnnotatedString {
        append(text)
        for (span in spans) {
            addStyle(
                highlight,
                span.start.coerceIn(0, text.length),
                span.endExclusive.coerceIn(0, text.length),
            )
        }
        for (range in findHighlights) {
            addStyle(
                findStyle,
                range.first.coerceIn(0, text.length),
                (range.last + 1).coerceIn(0, text.length),
            )
        }
        if (currentHighlight != null) {
            addStyle(
                currentStyle,
                currentHighlight.first.coerceIn(0, text.length),
                (currentHighlight.last + 1).coerceIn(0, text.length),
            )
        }
    }
}
/**
 * Карта клавиш *Occur* (S-060, T-329; S-061 T-353): режим поверх общего root
 * (страницы/isearch/`C-g`/`M-x`) + символьные движения point по offset-ам
 * буфера (зеркало outlineKeymap). У occur не было `M-s o` — наследованный
 * префикс поглощается (поверхность не принимает его, как раньше).
 * S-065 FR-1 (T-367): `e` — вход в occur-edit, `C-c C-c` — прыжок к
 * вхождению (паритет Emacs `occur-mode-goto-occurrence`); `C-c C-k` в
 * read-only не связан — «undefined key», префикс умирает (T-313).
 */
internal fun occurKeymap(): Keymap =
    Keymaps.mode(KeyMode.OCCUR).apply {
        // S-061 FR-3 (T-353): движения point (страницы C-v/M-v — от root).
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
        // S-059 FR-2/FR-4: mark, копия региона; S-061 FR-4: RET — прыжок под point.
        bind(Chord(KeyCode.SPACE, ctrl = true), Binding.Command("set-mark-command"))
        bind(Chord(KeyCode.DIGIT2, ctrl = true), Binding.Command("set-mark-command"))
        bind(Chord(KeyCode.W, alt = true), Binding.Command("kill-ring-save"))
        bind(Chord(KeyCode.ENTER), Binding.Command("ret"))
        bind(Chord(KeyCode.S, alt = true), Binding.Absorb)
        // S-065 FR-1 (T-367): вход в edit-режим и прыжок по C-c C-c.
        bind(Chord(KeyCode.E), Binding.Command(OCCUR_CMD_EDIT_MODE))
        bind(
            Chord(KeyCode.C, ctrl = true),
            Binding.Prefix(
                PrefixMap(
                    id = "C-c",
                    bindings = mapOf(
                        Chord(KeyCode.C, ctrl = true) to
                            Binding.Command(OCCUR_CMD_GOTO_OCCURRENCE),
                    ),
                ),
            ),
        )
    }

/**
 * Колонка mark в строке после правки (S-065 FR-2, ревью M86: находка 4,
 * круг 2 — N5). Изменение задано ТОЧНО в координатах старого текста строки:
 * кусок `[changeStart, changeEnd)` заменён так, что новая длина строки —
 * [newLength]. Маркер держится за текст, как в Emacs:
 * - после изменения — уезжает на дельту длины; для чистой вставки
 *   (`changeStart == changeEnd`) — только строго после точки вставки: текст,
 *   вставленный «на mark», его не двигает (insertion-type nil);
 * - внутри накрывшей его правки — встаёт в начало изменения;
 * - до изменения — стоит на месте.
 */
internal fun occurMarkColumnAfterEdit(
    markCol: Int,
    oldLength: Int,
    changeStart: Int,
    changeEnd: Int,
    newLength: Int,
): Int {
    val col = markCol.coerceIn(0, oldLength)
    return when {
        col > changeStart && col >= changeEnd -> (col + (newLength - oldLength)).coerceAtMost(newLength)
        col > changeStart -> changeStart
        else -> col
    }
}

/**
 * Point не остаётся между половинами суррогатной пары (не-BMP символ):
 * [forward] округляет колонку ЗА пару, иначе — ПЕРЕД ней. Слой движений
 * (`EmacsMotion`) считает UTF-16-единицы (ревью M86, круг 2 — N6).
 */
internal fun occurCharBoundary(text: String, column: Int, forward: Boolean): Int {
    if (column <= 0 || column >= text.length) return column
    val insidePair = text[column - 1].isHighSurrogate() && text[column].isLowSurrogate()
    if (!insidePair) return column
    return if (forward) column + 1 else column - 1
}

/** [occurCharBoundary] для offset'а буфера: строка под ним + округление колонки. */
internal fun occurCharBoundaryOffset(buffer: ListBuffer, offset: Int, forward: Boolean): Int {
    val clamped = buffer.clamp(offset)
    val row = buffer.rowOf(clamped)
    val column = clamped - buffer.lineStartOffset(row)
    return buffer.lineStartOffset(row) + occurCharBoundary(buffer.line(row), column, forward)
}

/**
 * Спаны совпадений на ОТРЕДАГИРОВАННОМ тексте dirty-строки edit-режима
 * (S-065 FR-4, ревью M86 находка 10): спаны снапшота относятся к тексту
 * скана и после вставки подсвечивают не то слово. Та же query, одна строка.
 */
internal fun occurEditedRowSpans(query: String, line: Int, editedText: String): List<SearchHighlightSpan> =
    OccurEditApply.rescanMatches(
        query,
        listOf(OccurMatch(line, "", emptyList())),
        mapOf(line to editedText),
    ).first().spans

/** Имена команд occur-edit (S-065 FR-1) = идентификаторы реестра M-x (T-368). */
internal const val OCCUR_CMD_EDIT_MODE = MxCommands.OCCUR_EDIT_MODE
internal const val OCCUR_CMD_CEASE_EDIT = MxCommands.OCCUR_CEASE_EDIT
internal const val OCCUR_CMD_ABORT_EDIT = MxCommands.OCCUR_ABORT_EDIT
internal const val OCCUR_CMD_GOTO_OCCURRENCE = MxCommands.OCCUR_MODE_GOTO_OCCURRENCE

/**
 * Символ self-insert из несвязанного ввода (S-065 FR-3, T-367): голые коммиты
 * несут символ сами, key-события переводятся [Layouts.charFor] (Shift —
 * регистр/верхний символ). Ctrl/Alt/Meta — команды, не текст; непечатные
 * клавиши — `null`. Caps Lock аппаратных key-событий не учитывается (metaState
 * CAPS не входит в Mods) — UK-коммиты несут регистр сами (наблюдение T-367).
 */
internal fun selfInsertChar(input: KeyInput): Char? {
    if (input.mods.ctrl || input.mods.alt || input.mods.meta) return null
    return input.char ?: input.key?.let { Layouts.charFor(it, input.mods.shift) }
}

/**
 * Карта OCCUR_EDIT (S-065 FR-1/FR-3, T-367): родитель — root, НЕ occurKeymap
 * (голые `n`/`p`/`e`/`r` — текст, а не движения/команды). Движения-хорды,
 * mark/копия продублированы явно; self-insert голых символов идёт через
 * hook несвязанного ввода контроллера (KeyHostController.onUnboundInput).
 * `RET` — newline-обрезка (FR-2: вставка `\n` ядром обрезается в no-op),
 * `DEL` — удаление назад внутри строки (no-join, ADR-0026 п.4); прочие
 * хорды (`C-k`/`C-y`/`C-w`/`M-d`/`C-/`/Delete…) не биндятся — Unbound
 * (ред. F-7 ревью постановки). `C-g` наследован от root — keyboard-quit,
 * режим жив; `C-s`/`C-r` — наследованный поиск по отображаемому тексту.
 */
internal fun occurEditKeymap(): Keymap =
    Keymaps.mode(KeyMode.OCCUR_EDIT).apply {
        // Движения (зеркало read-only occur, S-061 FR-3).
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
        // Регион/копия — по отредактированному тексту (FR-2/FR-3).
        bind(Chord(KeyCode.SPACE, ctrl = true), Binding.Command("set-mark-command"))
        bind(Chord(KeyCode.DIGIT2, ctrl = true), Binding.Command("set-mark-command"))
        bind(Chord(KeyCode.W, alt = true), Binding.Command("kill-ring-save"))
        // Выходы: C-c C-c — apply (FR-5, T-368), C-c C-k — отброс (FR-6).
        bind(
            Chord(KeyCode.C, ctrl = true),
            Binding.Prefix(
                PrefixMap(
                    id = "C-c",
                    bindings = mapOf(
                        Chord(KeyCode.C, ctrl = true) to Binding.Command(OCCUR_CMD_CEASE_EDIT),
                        Chord(KeyCode.K, ctrl = true) to Binding.Command(OCCUR_CMD_ABORT_EDIT),
                    ),
                ),
            ),
        )
        // RET — обрезка newline (FR-2); DEL — удаление назад (no-join).
        bind(Chord(KeyCode.ENTER), Binding.Command("newline"))
        bind(Chord(KeyCode.BACKSPACE), Binding.Command("delete-backward-char"))
        // M-s поглощён — паритет read-only occur (новый occur отбросил бы
        // правки, FR-7; поверхность не принимает префикс).
        bind(Chord(KeyCode.S, alt = true), Binding.Absorb)
    }

/** Activity из Compose-контекста (FR-7 lifecycle, T-367): поворот ≠ уход. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
