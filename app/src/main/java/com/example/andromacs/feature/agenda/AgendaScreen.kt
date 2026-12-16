package com.example.andromacs.feature.agenda

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import android.content.res.Configuration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.ListBuffer
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.emacs.AgendaSource
import com.example.andromacs.core.emacs.EmacsAgendaSource
import com.example.andromacs.core.index.IndexStatus
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.keys.Binding
import com.example.andromacs.core.keys.Chord
import com.example.andromacs.core.keys.InputSource
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.KeyMode
import com.example.andromacs.core.keys.Keymap
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.keys.PrefixMap
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.parser.AgendaDateKind
import com.example.andromacs.core.parser.AgendaDays
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.core.parser.AgendaSectionData
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.feature.mx.MxCommand
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.mx.MxFab
import com.example.andromacs.feature.mx.MxPaletteSheet
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.list.tapColumn
import com.example.andromacs.ui.list.withPointRegionSpans
import com.example.andromacs.ui.keys.KeyHost
import com.example.andromacs.ui.keys.KeyHostController
import com.example.andromacs.ui.keys.KeyHostRegistry
import com.example.andromacs.ui.keys.PageScroll
import com.example.andromacs.ui.keys.animateScrollPage
import com.example.andromacs.ui.keys.journalSource
import com.example.andromacs.ui.navigation.RightDrawerHost
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.theme.AppMono
import com.example.andromacs.ui.theme.LocalOrgFaces
import com.example.andromacs.ui.theme.OrgFaces
import com.example.andromacs.ui.theme.spanStyle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.IsoFields
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Agenda route (S-007, T-039; S-022 — повестка как домашний экран). */
@Composable
fun AgendaRoute(
    repository: AgendaRepository,
    indexStatusStore: IndexStatusStore,
    mirrorStatusStore: MirrorStatusStore,
    /**
     * `null` → повестка домашний экран (S-022). T-249 (S-043 FR-13): шапка
     * убрана — кнопки «Назад» больше нет, навигация только системной «Назад»
     * (единственный диспетчер корня). Параметр сохранён для совместимости
     * вызова роута (AppRoot), экран его не рисует.
     */
    onBack: (() -> Unit)?,
    onOpen: (filePath: String, startLine: Int, focus: Boolean) -> Unit,
    onRefile: (filePath: String, startLine: Int) -> Unit = { _, _ -> },
    onProperties: (filePath: String, startLine: Int) -> Unit = { _, _ -> },
    onOpenDrawer: (() -> Unit)? = null,
    /** Открыть справку по синтаксису org-запроса (S-024 FR-F). */
    onOpenHelp: () -> Unit = {},
    /**
     * `org-capture` палитры M-x (S-038 FR-G2, ред. 2026-11-20, T-230): `null` —
     * палитра agenda пуста (кнопка M-x остаётся).
     */
    onOpenCapture: (() -> Unit)? = null,
    /**
     * `switch-to-buffer` палитры M-x (S-041 FR-M1/M2, T-240): открывает sheet
     * буферов (hoisted в AppRoot). `null` — команда скрыта (паттерн FR-T5
     * S-038); `list-buffers` использует [onOpenDrawer] тем же правилом.
     */
    onSwitchToBuffer: (() -> Unit)? = null,
    /**
     * Project-replace entry (S-044 FR-R2/FR-R3, T-257): the shared mirror
     * dispatcher — AppRoot opens the hoisted input dialog (`true` — regex).
     * `null` — the project commands are hidden (FR-T5 pattern).
     */
    onProjectReplace: ((Boolean) -> Unit)? = null,
    /**
     * Clocktable entry (S-045 FR-C2.1, T-258): the shared dispatcher — AppRoot
     * opens the hoisted scope/block dialog. `null` — the command is hidden
     * (FR-T5 pattern).
     */
    onClocktable: (() -> Unit)? = null,
    /**
     * S-051: редактирующие команды agenda (pending-row). `null` — вся
     * heading-группа палитры скрыта (`headingAvailable=false`).
     */
    onCycleTodo: ((String, Int) -> Unit)? = null,
    onClockIn: ((String, Int) -> Unit)? = null,
    onCreateId: ((String, Int) -> Unit)? = null,
    onSetPlanning: ((String, Int, PlanningDate.Type, LocalDate?) -> Unit)? = null,
    /**
     * S-051 FR-3: existing date of [type] in the file (the agenda entry keeps
     * only ONE selected date — deadline wins over scheduled, so the other
     * type must be read from the headline). `null` — direct calls/tests use
     * the agenda entry as before.
     */
    onReadPlanningDate: (suspend (String, Int, PlanningDate.Type) -> LocalDate?)? = null,
    /** S-052: global `org-clock-out` (any mirrored file). */
    onClockOut: (() -> Unit)? = null,
    /** S-051 FR-4: increment → перезагрузить повестку после edit-команды. */
    refreshKey: Int = 0,
    emacsAgendaSource: EmacsAgendaSource? = null,
    /** Открыта ли правая панель фильтров (S-039 FR-C5; hoisted в AppRoot). */
    filterPanelOpen: Boolean = false,
    /**
     * Открыт ли ЛЕВЫЙ файловый drawer (T-302, ревью M73 D-3; hoisted
     * `drawerOpen` AppRoot). Входит в подавление ввода повестки: клавиатура
     * FR-9 не перекрывает низ панели при любом пути открытия.
     */
    fileDrawerOpen: Boolean = false,
    onOpenFilterPanel: () -> Unit = {},
    onCloseFilterPanel: () -> Unit = {},
    /**
     * S-058 FR-5 (T-312): панель литерального isearch по строкам — открытость
     * hoisted в AppRoot (общий флаг `findPanelOpen`: системный «Назад»
     * закрывает панель, смена экрана — тоже).
     */
    findPanelOpen: Boolean = false,
    onOpenFindPanel: () -> Unit = {},
    onCloseFindPanel: () -> Unit = {},
    /**
     * Сессионный kill-ring приложения (S-059 NFR-2, T-322): `M-w` повестки
     * кладёт копию региона в общий ring (AppContainer), откуда редактор
     * вставляет `C-y`. `null` (прямые вызовы/тесты) — только системный буфер,
     * как до T-322.
     */
    killRing: KillRing? = null,
    /**
     * Контекстное действие системной «Назад» для диспетчера корня
     * (S-026 FR-3, S-039 FR-C7): undo активного запроса/фильтра повестки.
     * `null` → локальный guard (прямые вызовы/тесты без диспетчера).
     */
    backGuard: ScreenBackGuard? = null,
    modifier: Modifier = Modifier,
) {
    // S-061 FR-2 (T-352): the buffer's day headers use the device locale and its
    // section-header lines the resolved titles — injected into the VM so its
    // copy/coordinate text matches what the screen renders.
    val bufferLocale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val sectionTitles = mapOf(
        AgendaSection.OVERDUE to stringResource(R.string.agenda_overdue),
        AgendaSection.TODAY to stringResource(R.string.agenda_section_today),
        AgendaSection.THIS_WEEK to stringResource(R.string.agenda_this_week),
        AgendaSection.NO_DATE to stringResource(R.string.agenda_no_date),
    )
    val viewModel: AgendaViewModel = viewModel(
        key = "agenda",
        factory = AgendaViewModel.factory(
            repository = repository,
            emacsAgendaSource = emacsAgendaSource,
            indexStatusStore = indexStatusStore,
            mirrorStatusStore = mirrorStatusStore,
            locale = bufferLocale,
            sectionTitleOf = { section -> sectionTitles[section] ?: section.name },
        ),
    )
    LaunchedEffect(Unit) {
        // T-247 (S-042 FR-3.1): the screen entry is the leading refresh trigger;
        // journal it with source=screen (subscription triggers log their own).
        AppLog.event("perf.agenda.refresh_trigger", attributes = mapOf("source" to "screen"))
        viewModel.refresh()
    }
    // Ревью T-352 D-6: VM переживает смену конфигурации — locale/заголовки
    // буфера синхронизируются с экраном (иначе offset-ы VM и экрана расходятся).
    LaunchedEffect(bufferLocale, sectionTitles) {
        viewModel.updateLocale(bufferLocale) { section -> sectionTitles[section] ?: section.name }
    }
    // T-129: подписка на статус индекса/зеркала живёт в ViewModel
    // (activity-scoped), а не здесь: проход индекса завершается, пока
    // повестка закрыта, и это событие не должно теряться.
    val state by viewModel.state.collectAsState()
    val indexStatus by indexStatusStore.status.collectAsState()
    // S-051: pending-row — выбранная строчная команда ждёт тапа по строке.
    var pendingCommandId by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingCommand = pendingCommandId?.let { id -> MxCommands.byId(id) }
    // All eight org actions need their live edit callbacks; otherwise the
    // heading group is hidden (the existing 7-command agenda palette).
    val headingAvailable = onCycleTodo != null && onClockIn != null &&
        onCreateId != null && onSetPlanning != null
    // S-051 FR-4: an edit command finished → reload the agenda (filters/view
    // survive: AgendaViewModel.refresh keeps them).
    LaunchedEffect(refreshKey) {
        if (refreshKey > 0) {
            AppLog.event(
                "perf.agenda.refresh_trigger",
                attributes = mapOf("source" to "edit"),
            )
            viewModel.refresh()
        }
    }

    // Системная «Назад» — единственный диспетчер в корне (S-026 FR-3):
    // повестка сообщает об активном запросе/фильтре и отменяет его сама
    // (S-039 FR-C7, T-224): сначала запрос, следующим «Назад» — фильтр,
    // чистая повестка — выход (S-022). Ключи queryActive/filter.isActive
    // ресинхронизируют guard после смены состояния и при возврате на
    // повестку (ViewModel activity-scoped, фильтры переживают навигацию).
    // requestBack читает state через делегат — всегда актуальное значение.
    val agendaGuard = backGuard ?: remember { ScreenBackGuard() }
    LaunchedEffect(state.queryActive, state.filter.isActive, pendingCommandId) {
        agendaGuard.active = pendingCommandId != null ||
            state.queryActive || state.filter.isActive
        agendaGuard.requestBack = {
            when {
                pendingCommandId != null -> {
                    AppLog.event(
                        "ui.agenda.pending.cancel",
                        attributes = mapOf("id" to pendingCommandId.orEmpty()),
                    )
                    pendingCommandId = null
                }
                state.queryActive -> viewModel.clearQuery()
                else -> viewModel.clearFilters()
            }
        }
    }

    // Системная «Назад» обрабатывается единственным диспетчером в корне
    // (S-026 FR-3): повестка отдаёт действие верхней кнопки и undo-контекст
    // (guard выше).
    AgendaScreen(
        state = state,
        indexStatus = indexStatus,
        onViewModeChanged = viewModel::setViewMode,
        onPrevWeek = viewModel::prevWeek,
        onNextWeek = viewModel::nextWeek,
        onRetry = viewModel::retry,
        onOpen = onOpen,
        onRefile = onRefile,
        onProperties = onProperties,
        onOpenDrawer = onOpenDrawer,
        onOpenHelp = onOpenHelp,
        onOpenCapture = onOpenCapture,
        onSwitchToBuffer = onSwitchToBuffer,
        onProjectReplace = onProjectReplace,
        onClocktable = onClocktable,
        // S-051: pending-row + edit actions.
        headingAvailable = headingAvailable,
        pendingCommand = pendingCommand,
        livePendingCommand = { pendingCommandId?.let { id -> MxCommands.byId(id) } },
        onPendingCommand = { command ->
            pendingCommandId = command?.id
            if (command != null) {
                AppLog.event(
                    "ui.mx.command",
                    attributes = mapOf("id" to command.id, "target" to "row"),
                )
            }
        },
        onCancelPending = {
            if (pendingCommandId != null) {
                AppLog.event(
                    "ui.agenda.pending.cancel",
                    attributes = mapOf("id" to pendingCommandId.orEmpty()),
                )
            }
            pendingCommandId = null
        },
        onCycleTodo = onCycleTodo,
        onClockIn = onClockIn,
        onCreateId = onCreateId,
        onSetPlanning = onSetPlanning,
        onReadPlanningDate = onReadPlanningDate,
        onClockOut = onClockOut,
        // S-061 FR-3 (T-352): point/mark в offset-ах буфера — в VM; экран
        // только рисует спаны и диспетчеризует движения/тап.
        onMove = { command, source -> viewModel.move(command, source = source) },
        onSetPoint = { offset -> viewModel.setPoint(offset) },
        // S-059 FR-3/FR-4 (T-315): регион повестки — в VM (mark снимается при
        // пересборке буфера, S-061 §8).
        onSetMark = { viewModel.setMark() },
        onClearMark = { viewModel.clearMark() },
        regionText = { viewModel.regionText() },
        liveState = { viewModel.state.value },
        // m-4 (ревью M84): полностью живой entry под point для write-команд.
        liveCursorEntry = { viewModel.cursorEntry() },
        killRing = killRing,
        onTodoAtCursor = { source ->
            val entry = viewModel.cursorEntry()
            if (entry != null) {
                AppLog.event(
                    "ui.agenda.key",
                    attributes = mapOf(
                        "command" to "org-todo",
                        "source" to source,
                    ),
                )
                // FR-7 (D-5, ревью S-053): исполнение `t` журналируется тем же
                // событием, что и M-x-команды, — с row-таргетом.
                AppLog.event(
                    "ui.mx.command",
                    attributes = mapOf(
                        "id" to MxCommands.ORG_TODO,
                        "target" to "agenda-row",
                    ),
                )
                onCycleTodo?.invoke(entry.filePath, entry.startLine)
            } else {
                // FR-3: point на заголовке/пусто — `t` ставит point на первую
                // строку задачи (журнал org-todo), как прежний moveCursor(+1).
                viewModel.placePointForTodo(source)
            }
        },
        onToggleTodoKeyword = viewModel::toggleTodoKeyword,
        onToggleTag = viewModel::toggleTag,
        onToggleSection = viewModel::toggleSection,
        onClearFilters = viewModel::clearFilters,
        onRunQuery = viewModel::runQuery,
        onClearQuery = viewModel::clearQuery,
        filterPanelOpen = filterPanelOpen,
        fileDrawerOpen = fileDrawerOpen,
        onOpenFilterPanel = onOpenFilterPanel,
        onCloseFilterPanel = onCloseFilterPanel,
        findPanelOpen = findPanelOpen,
        onOpenFindPanel = onOpenFindPanel,
        onCloseFindPanel = onCloseFindPanel,
        // S-058 FR-5 (T-312): прыжок поиска — point прямо на строку (offset).
        rowTexts = { viewModel.rowTexts() },
        modifier = modifier,
    )
}

/**
 * Полноэкранная повестка (S-039 FR-B, T-219; S-043 FR-13, T-249/T-275):
 * список на всё пространство → нижняя панель навигации по неделям
 * (‹ метка › фильтры) → тонкая строка состояния внизу (modeline-стиль).
 * Вид по умолчанию — «Даты» (org-agenda: неделя + просрочка, только
 * датированные записи). Верхней шапки нет (T-249): drawer — свайпом,
 * справка — M-x `agenda-help`. Управляющие контролы (режимы вида,
 * org-запрос, TODO/тег-фильтры) живут в правой выдвижной панели
 * ([AgendaFilterPanel] + [RightDrawerHost]).
 */
@Composable
fun AgendaScreen(
    state: AgendaUiState,
    indexStatus: IndexStatus = IndexStatus(),
    onViewModeChanged: (AgendaViewMode) -> Unit = {},
    /** Навигация по неделям (S-043 FR-13, T-249): ‹ / › нижней панели. */
    onPrevWeek: () -> Unit = {},
    onNextWeek: () -> Unit = {},
    onRetry: () -> Unit = {},
    onOpen: (filePath: String, startLine: Int, focus: Boolean) -> Unit = { _, _, _ -> },
    onRefile: (filePath: String, startLine: Int) -> Unit = { _, _ -> },
    onProperties: (filePath: String, startLine: Int) -> Unit = { _, _ -> },
    onOpenDrawer: (() -> Unit)? = null,
    /** Открыть справку по синтаксису org-запроса (S-024 FR-F). */
    onOpenHelp: () -> Unit = {},
    /**
     * `org-capture` палитры M-x (S-038 FR-G2, ред. 2026-11-20, T-230): `null` —
     * палитра пуста, кнопка M-x остаётся.
     */
    onOpenCapture: (() -> Unit)? = null,
    /**
     * `switch-to-buffer` палитры M-x (S-041 FR-M1/M2, T-240): `null` — команда
     * скрыта (FR-T5). `list-buffers` видна при живом [onOpenDrawer] (на
     * широком экране панели-кнопки нет — permanent-панель уже показывает
     * буферы); `occur`/`kill-buffer` на повестке скрыты всегда (OQ-S041-7).
     */
    onSwitchToBuffer: (() -> Unit)? = null,
    /**
     * Project-replace (S-044 FR-R2/FR-R3, T-257): `null` — the project
     * commands are hidden (FR-T5); the callback opens the hoisted input
     * dialog of the shared session (`true` — regex mode).
     */
    onProjectReplace: ((Boolean) -> Unit)? = null,
    /**
     * Clocktable entry (S-045 FR-C2.1, T-258): `null` — the command is hidden
     * (FR-T5); the callback opens the hoisted scope/block dialog.
     */
    onClocktable: (() -> Unit)? = null,
    /** S-051: heading group of the palette (8 org actions on a row). */
    headingAvailable: Boolean = false,
    /** S-051: selected heading command awaiting a row tap. */
    pendingCommand: MxCommand? = null,
    /**
     * m-2 (ревью M84): ЖИВОЙ pending-row для исполнителей в том же кадре, где
     * M-x org-agenda-* снял pending (`onCancelPending` пишет state роута
     * синхронно, композиционный [pendingCommand] обновится позже). Дефолт —
     * снимок композиции (прямые вызовы/тесты).
     */
    livePendingCommand: () -> MxCommand? = { pendingCommand },
    onPendingCommand: (MxCommand?) -> Unit = {},
    onCancelPending: () -> Unit = {},
    onCycleTodo: ((String, Int) -> Unit)? = null,
    onClockIn: ((String, Int) -> Unit)? = null,
    onCreateId: ((String, Int) -> Unit)? = null,
    onSetPlanning: ((String, Int, PlanningDate.Type, LocalDate?) -> Unit)? = null,
    /** S-051 FR-3: existing date of the clicked type, read from the file. */
    onReadPlanningDate: (suspend (String, Int, PlanningDate.Type) -> LocalDate?)? = null,
    /** S-052: global `org-clock-out`. */
    onClockOut: (() -> Unit)? = null,
    /**
     * S-061 FR-3 (T-352): движение point командой Emacs по offset-ам буфера.
     * Второй аргумент — источник нажатия для журнала FR-7 (`hardware` | `ime`).
     */
    onMove: (EmacsMotion.Command, String) -> Unit = { _, _ -> },
    /**
     * S-061 FR-4 (T-352): поставить point в offset буфера (тап, прыжок поиска,
     * прижатие страницы). Mark не трогает — вызывающий снимает его для тапа.
     */
    onSetPoint: (Int) -> Unit = {},
    /**
     * S-059 FR-3 (T-315): `C-SPC` ставит mark в point; `C-g` снимает.
     * [regionText] собирает копию региона (M-w) из модели буфера.
     */
    onSetMark: () -> Boolean = { false },
    onClearMark: () -> Unit = {},
    regionText: () -> String? = { null },
    /**
     * D-2 (ревью M83): ЖИВОЕ состояние VM для обработчиков команд (границы
     * копии, строка под point для RET, IME-гейт mark). Серия инъекций обгоняет
     * рекомпозицию — composition-снимок [state] в замыкании устаревает
     * (паттерн T-353: живые делегаты). Route wireит `{ viewModel.state.value }`;
     * дефолт — снимок композиции (прямые вызовы/тесты с waitForIdle).
     */
    liveState: () -> AgendaUiState = { state },
    /**
     * m-4 (ревью M84): ПОЛНОСТЬЮ живой entry под point (VM-буфер + VM-раскладка)
     * для команд открытия/планирования — без гибрида «живой point +
     * composition-снимок раскладки» (окно refresh→recomposition может увести
     * picker на чужую строку). Роут wireит `{ viewModel.cursorEntry() }`;
     * `null` (прямые вызовы/тесты) — прежняя проекция через [liveState].
     */
    liveCursorEntry: (() -> AgendaEntry?)? = null,
    /**
     * Сессионный kill-ring приложения (S-059 NFR-2, T-322): `M-w` кладёт
     * копию строк региона сюда (и в системный буфер). `null` (прямые
     * вызовы/тесты) — только системный буфер, как до T-322.
     */
    killRing: KillRing? = null,
    /**
     * S-053 FR-3: `org-todo` на строке под point (или постановка point).
     * Аргумент — источник нажатия для журнала FR-7 (`hardware` | `ime`).
     */
    onTodoAtCursor: (String) -> Unit = {},
    onToggleTodoKeyword: (String) -> Unit = {},
    onToggleTag: (String) -> Unit = {},
    /** Свернуть/развернуть раздел повестки (S-023). */
    onToggleSection: (AgendaSection) -> Unit = {},
    onClearFilters: () -> Unit = {},
    onRunQuery: (String) -> Unit = {},
    onClearQuery: () -> Unit = {},
    /** Открыта ли правая панель фильтров (S-039 FR-C5; hoisted в AppRoot). */
    filterPanelOpen: Boolean = false,
    /** Открыт ли левый файловый drawer (T-302; подавление ввода повестки). */
    fileDrawerOpen: Boolean = false,
    onOpenFilterPanel: () -> Unit = {},
    onCloseFilterPanel: () -> Unit = {},
    /** S-058 FR-5 (T-312): панель isearch по строкам (hoisted в AppRoot). */
    findPanelOpen: Boolean = false,
    onOpenFindPanel: () -> Unit = {},
    onCloseFindPanel: () -> Unit = {},
    /** Отображаемый текст строк в порядке списка — корпус isearch. */
    rowTexts: () -> List<String> = { emptyList() },
    modifier: Modifier = Modifier,
) {
    var queryText by rememberSaveable { mutableStateOf(state.query) }
    LaunchedEffect(state.query) {
        if (state.query != queryText) queryText = state.query
    }
    // S-038 FR-G2 (ред. M47, T-227): палитра M-x на повестке — только применимые
    // команды (org-capture). rememberSaveable: поворот экрана сохраняет sheet.
    var mxSheetOpen by rememberSaveable { mutableStateOf(false) }
    // M-x `isearch-forward`: палитра закрывается в том же кадре — запрос
    // исполняется эффектом позже, когда `dialogOpenNow` уже ложь.
    var pendingIsearch by remember { mutableStateOf(false) }
    // S-059 FR-4/§7 (T-315): «Mark is not set» — авто-скрывающийся баннер.
    var noMarkBanner by remember { mutableStateOf(false) }
    LaunchedEffect(noMarkBanner) {
        if (noMarkBanner) {
            delay(3000)
            noMarkBanner = false
        }
    }
    // S-051: DatePicker цели pending-row (schedule/deadline).
    var planningTarget by remember { mutableStateOf<AgendaPlanningTarget?>(null) }
    val planningScope = rememberCoroutineScope()
    // m-3 (ревью M84): burst `s`/`d` в окне асинхронного чтения даты —
    // предыдущее чтение отменяется, picker открывает ПОСЛЕДНЯЯ команда
    // (last-key wins, не last-completed).
    var planningReadJob by remember { mutableStateOf<Job?>(null) }
    // S-061 (T-352): буфер + layout объявлены ДО обработчиков тапа/RET — они
    // проецируют point в строку. Пересборка только при смене данных/раскладки.
    val bufferLocale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val sectionTitles = mapOf(
        AgendaSection.OVERDUE to stringResource(R.string.agenda_overdue),
        AgendaSection.TODAY to stringResource(R.string.agenda_section_today),
        AgendaSection.THIS_WEEK to stringResource(R.string.agenda_this_week),
        AgendaSection.NO_DATE to stringResource(R.string.agenda_no_date),
    )
    val layoutItems = remember(
        state.groups,
        state.viewMode,
        state.weekOffset,
        state.today,
        state.now,
        state.collapsedSections,
    ) {
        AgendaLayout.items(state)
    }
    val buffer = remember(layoutItems, state.viewMode, state.today, bufferLocale, sectionTitles) {
        ListBuffer(
            AgendaBufferText.lines(layoutItems, state, bufferLocale) { section ->
                sectionTitles[section] ?: section.name
            },
        )
    }
    val rowLineIndices = remember(layoutItems) { AgendaBufferText.rowLineIndices(layoutItems) }
    // S-062 FR-1 (T-355): общий открыватель planning-picker для pending-row
    // (S-051) и команд `s`/`d` на строке под point — тот же диалог и то же
    // чтение существующей даты из файла (S-051 FR-3).
    val openPlanningPicker: (AgendaEntry, PlanningDate.Type) -> Unit = { entry, type ->
        val kind = if (type == PlanningDate.Type.SCHEDULED) {
            AgendaDateKind.SCHEDULED
        } else {
            AgendaDateKind.DEADLINE
        }
        // S-051 FR-3: the agenda row carries only the SELECTED planning date
        // (deadline wins over scheduled), so the existing date of the
        // requested type is read from the file when the row's selected kind
        // is the other one.
        fun openPicker(existing: LocalDate?) {
            planningTarget = AgendaPlanningTarget(
                filePath = entry.filePath,
                startLine = entry.startLine,
                type = type,
                initialDate = existing ?: LocalDate.now(),
                removable = existing != null,
            )
        }
        val selected = entry.dueDate.takeIf { entry.dateKind == kind }
        if (selected != null || onReadPlanningDate == null) {
            // The row already carries this type, or a direct call/test
            // without the file reader: keep the old entry fallback.
            planningReadJob?.cancel()
            planningReadJob = null
            openPicker(selected)
        } else {
            // m-3 (ревью M84): отменяем предыдущее чтение — побеждает
            // последняя команда, а не порядок завершения IO.
            planningReadJob?.cancel()
            planningReadJob = planningScope.launch {
                val existing = try {
                    onReadPlanningDate.invoke(entry.filePath, entry.startLine, type)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                }
                openPicker(existing)
            }
        }
    }
    val handleRowTap: (AgendaEntry, Boolean) -> Unit = { entry, focus ->
        val pending = livePendingCommand()
        if (!focus && pending != null) {
            when (pending.id) {
                MxCommands.ORG_TODO ->
                    onCycleTodo?.invoke(entry.filePath, entry.startLine)
                MxCommands.ORG_CLOCK_IN ->
                    onClockIn?.invoke(entry.filePath, entry.startLine)
                MxCommands.ORG_ID_GET_CREATE ->
                    onCreateId?.invoke(entry.filePath, entry.startLine)
                MxCommands.ORG_REFILE ->
                    onRefile(entry.filePath, entry.startLine)
                MxCommands.ORG_SET_PROPERTY ->
                    onProperties(entry.filePath, entry.startLine)
                MxCommands.ORG_NARROW_TO_SUBTREE ->
                    onOpen(entry.filePath, entry.startLine, true)
                MxCommands.ORG_SCHEDULE, MxCommands.ORG_DEADLINE -> {
                    val type = if (pending.id == MxCommands.ORG_SCHEDULE) {
                        PlanningDate.Type.SCHEDULED
                    } else {
                        PlanningDate.Type.DEADLINE
                    }
                    // S-062 (T-355): тот же открыватель, что у `s`/`d`.
                    openPlanningPicker(entry, type)
                }
            }
            onPendingCommand(null)
        } else {
            // S-059 FR-2 (T-315): тап ставит point и снимает регион.
            if (!focus) onClearMark()
            // S-058 FR-5 (T-312): тап по строке принимает поиск (панель
            // закрывается, курсор остаётся на строке).
            if (findPanelOpen) onCloseFindPanel()
            onOpen(entry.filePath, entry.startLine, focus)
        }
    }
    /**
     * FR-11 (T-293) / S-061 FR-4 / S-062 FR-2 (T-356): `RET`/Enter opens the
     * task row under point — the same [handleRowTap] path as a double tap, so
     * the pending-row branch (S-051) and the plain open cannot diverge from
     * the finger. Point on a header / no rows → inert: nothing opens, nothing
     * journalled (S-053 §7/§9). Имя команды — реестр M-x `org-agenda-open`
     * (S-062 FR-4: журнал клавиши и M-x одинаков).
     */
    val openRowAtCursor: (String) -> Unit = open@{ source ->
        // D-2 (ревью M83): живой point — RET в burst после движений открывает
        // строку под ТЕКУЩИМ point, не под снимком композиции.
        // m-4 (ревью M84): роут даёт полностью живой VM-entry.
        val entry = liveCursorEntry?.invoke()
            ?: (layoutItems.getOrNull(buffer.rowOf(liveState().point))
                as? AgendaLayoutItem.Row)?.entry
            ?: return@open
        // m-2 (ревью M84): при взведённом pending-row RET исполняет PENDING-
        // команду — журнал называет фактически исполненную команду.
        val executed = livePendingCommand()?.id ?: MxCommands.ORG_AGENDA_OPEN
        AppLog.event(
            "ui.agenda.key",
            attributes = mapOf("command" to executed, "source" to source),
        )
        handleRowTap(entry, false)
    }
    /**
     * S-062 FR-1 (T-355): `s`/`d` — планирование строки под point. Общий
     * исполнитель клавиатурного пути и M-x (FR-4): журнал одинаков, source
     * различается (`hardware`/`ime` vs `mx`). Нет entry под point (заголовок/
     * пусто) — no-op с журналом клавиши, без записи (§8); отказ записи —
     * S-051 (refresh + журнал, AppRoot). Буфер не меняется (FR-3).
     */
    val planningAtCursor: (PlanningDate.Type, String) -> Unit = { type, source ->
        val command = if (type == PlanningDate.Type.SCHEDULED) {
            MxCommands.ORG_AGENDA_SCHEDULE
        } else {
            MxCommands.ORG_AGENDA_DEADLINE
        }
        // D-2 (ревью M83): живой point — команда в burst после движений
        // планирует строку под ТЕКУЩИМ point. m-4 (ревью M84): полностью
        // живой VM-entry роута — write-команда не таргетит чужую строку.
        val entry = liveCursorEntry?.invoke()
            ?: (layoutItems.getOrNull(buffer.rowOf(liveState().point))
                as? AgendaLayoutItem.Row)?.entry
        AppLog.event(
            "ui.agenda.key",
            attributes = mapOf("command" to command, "source" to source),
        )
        if (entry != null) {
            // FR-4: исполнение журналируется тем же событием, что и `t`
            // (S-053 FR-7 D-5) — с row-таргетом.
            AppLog.event(
                "ui.mx.command",
                attributes = mapOf("id" to command, "target" to "agenda-row"),
            )
            openPlanningPicker(entry, type)
        }
    }
    /**
     * S-062 FR-2 (T-356): `C-u RET` — открытие с сужением до поддерева строки
     * под point: та же команда `org-narrow-to-subtree`, что M-x pending-row и
     * «Открыть с сужением» меню ([handleRowTap] с focus=true). Header/пусто —
     * inert, как RET.
     */
    val openNarrowedAtCursor: (String) -> Unit = open@{ source ->
        // m-4 (ревью M84): полностью живой VM-entry роута (как planningAtCursor).
        val entry = liveCursorEntry?.invoke()
            ?: (layoutItems.getOrNull(buffer.rowOf(liveState().point))
                as? AgendaLayoutItem.Row)?.entry
            ?: return@open
        AppLog.event(
            "ui.agenda.key",
            attributes = mapOf(
                "command" to MxCommands.ORG_NARROW_TO_SUBTREE,
                "source" to source,
            ),
        )
        AppLog.event(
            "ui.mx.command",
            attributes = mapOf(
                "id" to MxCommands.ORG_NARROW_TO_SUBTREE,
                "target" to "agenda-row",
            ),
        )
        handleRowTap(entry, true)
    }
    /**
     * S-061 FR-4 (T-352): одиночный тап ставит point в символ под тапом и
     * снимает регион (S-059 FR-2); открытая панель isearch принимается
     * (S-058 FR-5). Строка НЕ открывается — открытие двойным тапом/RET.
     */
    val tapPoint: (line: Int, col: Int) -> Unit = { line, col ->
        onSetPoint(buffer.offsetOf(line, col))
        onClearMark()
        if (findPanelOpen) onCloseFindPanel()
    }
    // T-219 (круг 3) / T-222: без Scaffold фон и контент-цвет экрана даёт
    // Surface(color = background): LocalContentColor = onBackground — Text без
    // явного color читается и в dark-теме (догфид T-222: после удаления
    // Scaffold чёрный текст на тёмном фоне). fillMaxSize покрывает и область
    // статус-бара. Корневой Box остаётся ради overlay панели (RightDrawerHost
    // рисуется поверх Surface).
    // T-222 (S-039 FR-C4): свайп по содержимому открывает/закрывает панель.
    // Горизонтальный детектор на корневом Box не ломает вертикальный скролл
    // списка и тапы/long-press строк: дочерние жесты консюмят свои события
    // раньше (Main-pass), горизонталь они не консюмят; свайп проходит и по
    // scrim/листу открытой панели. Ключ filterPanelOpen перезапускает детектор
    // с актуальным состоянием панели. Порог ≈56.dp в px текущей плотности.
    // T-223 (S-020 FR-A1): детектор консюмит горизонталь раньше
    // anchoredDraggable ModalNavigationDrawer, поэтому свайп слева направо
    // при закрытой панели открывает левый drawer ЯВНЫМ вызовом onOpenDrawer
    // (на широких экранах onOpenDrawer = null — no-op). Колбэк семантически
    // стабилен (drawerState/scope — remember в AppRoot), перезапуск детектора
    // по его идентичности не нужен.
    // Палитра M-x (S-038 FR-G2; ред. M54, T-240; ред. M56, T-249; ред. M58,
    // T-257; ред. M59, T-258): состав — чистая функция реестра (7 команд при
    // живых колбэках: agenda-help, list-buffers, org-capture, org-clocktable,
    // project-query-replace-regexp, project-replace, switch-to-buffer;
    // occur/kill-buffer скрыты — нет текущего буфера, OQ-S041-7). Выполнение —
    // typed-навигация через колбэки роута, журнал target=file (capture/help/
    // проект-замена/clocktable) / buffer (команды буферов, S-041 FR-M2).
    // Запрос палитры не логируется (приватность, §9).
    if (mxSheetOpen) {
        MxPaletteSheet(
            commands = MxCommands.forAgenda(
                captureAvailable = onOpenCapture != null,
                listBuffersAvailable = onOpenDrawer != null,
                switchBufferAvailable = onSwitchToBuffer != null,
                projectReplaceAvailable = onProjectReplace != null,
                clocktableAvailable = onClocktable != null,
                headingAvailable = headingAvailable,
                clockOutAvailable = onClockOut != null,
            ),
            onDismiss = { mxSheetOpen = false },
            onCommand = { command ->
                mxSheetOpen = false
                // S-062 (T-355/T-356): org-agenda-* исполняются СРАЗУ на
                // строке под point — те же исполнители/журнал, что клавиши
                // `s`/`d`/RET (FR-4), без pending-row. m-2 (ревью M84):
                // явный выбор в палитре снимает взведённый pending-row —
                // иначе после отмены picker остался бы «второй» pending.
                if (command.id == MxCommands.ORG_AGENDA_SCHEDULE) {
                    onCancelPending()
                    planningAtCursor(PlanningDate.Type.SCHEDULED, "mx")
                } else if (command.id == MxCommands.ORG_AGENDA_DEADLINE) {
                    onCancelPending()
                    planningAtCursor(PlanningDate.Type.DEADLINE, "mx")
                } else if (command.id == MxCommands.ORG_AGENDA_OPEN) {
                    onCancelPending()
                    openRowAtCursor("mx")
                } else if (command.kind == MxCommand.Kind.HEADING) {
                    // S-051: heading commands wait for a row tap; file/buffer
                    // commands run immediately as before.
                    onPendingCommand(command)
                } else {
                    val target = when (command.id) {
                        MxCommands.LIST_BUFFERS, MxCommands.SWITCH_TO_BUFFER -> "buffer"
                        else -> "file"
                    }
                    AppLog.event(
                        "ui.mx.command",
                        attributes = mapOf("id" to command.id, "target" to target),
                    )
                    when (command.id) {
                        MxCommands.LIST_BUFFERS -> onOpenDrawer?.invoke()
                        MxCommands.SWITCH_TO_BUFFER -> onSwitchToBuffer?.invoke()
                        // T-249 (S-043 FR-13): справка переехала из «?» шапки в M-x.
                        MxCommands.AGENDA_HELP -> onOpenHelp()
                        // S-058 FR-5 (T-312): isearch по строкам — как C-s.
                        MxCommands.ISEARCH_FORWARD -> pendingIsearch = true
                        // S-044 FR-R2/FR-R3 (T-257): проект-замена с повестки.
                        MxCommands.PROJECT_REPLACE -> onProjectReplace?.invoke(false)
                        MxCommands.PROJECT_QUERY_REPLACE_REGEXP -> onProjectReplace?.invoke(true)
                        // S-045 FR-C2.1 (T-258): org-clocktable с повестки.
                        MxCommands.ORG_CLOCKTABLE -> onClocktable?.invoke()
                        // S-052: global clock-out.
                        MxCommands.ORG_CLOCK_OUT -> onClockOut?.invoke()
                        MxCommands.ORG_CAPTURE -> onOpenCapture?.invoke()
                    }
                }
                // Гейт M81 (класс T-329): команда могла запушить экран
                // (capture/clocktable/проект-замена) — гасим фокус ДО
                // смерти хоста, иначе initial-focus grant получает первый
                // фокусируемый узел следующего экрана и поднимает IME.
                // Через реестр (хост объявлен ниже по телу функции).
                KeyHostRegistry.current()?.releaseFocusForNavigation()
            },
        )
    }
    // S-061 (T-352): point/mark — offset-ы буфера в AgendaUiState (переживают
    // refresh/смену вида/фильтры). Буфер/layout объявлены выше (до тап-хендлеров).
    val listState = rememberLazyListState()
    // S-058 FR-3 (T-311): страницы `C-v`/`M-v` — анимация прокрутки окна и
    // прижатие point к видимой строке; список/point читаются на момент конца
    // анимации, а не нажатия.
    val pageScope = rememberCoroutineScope()
    val currentLayoutItems by rememberUpdatedState(layoutItems)
    val currentBuffer by rememberUpdatedState(buffer)
    val currentRowLines by rememberUpdatedState(rowLineIndices)
    val currentPoint by rememberUpdatedState(state.point)
    // S-060 (T-328, миграция повестки на KeyHostView): один держатель ввода
    // вместо невидимого поля + пары imeFocus/rootFocus + preview-слушателя
    // корня. Состав клавиш и журнал — прежние: имена команд = logName EmacsMotion.
    val agendaKeymap = remember { agendaKeymap() }
    // Журнал команд пишут сами исполнители (как раньше) — без дублей.
    val hostController = remember { KeyHostController("agenda", agendaKeymap) }
    // Слой клавиш инертен, пока открыт диалог/панель: буквы принадлежат им (FR-4).
    // D-4 (ревью S-053): на экране ошибки/загрузки списка нет — писать `t`
    // в невидимую строку нельзя (§7).
    val listVisible = !state.loading && state.errorMessage == null &&
        !AgendaLayout.isEmpty(state)
    // S-058 FR-5 (T-312): открытая панель isearch владеет клавиатурой —
    // клавиши списка инертны, кроме C-s/C-r/C-g уровня экрана (FR-7).
    val keysBlocked = !listVisible ||
        mxSheetOpen || filterPanelOpen || planningTarget != null || fileDrawerOpen ||
        findPanelOpen
    // Авто-скролл — только вслед за ДВИЖЕНИЕМ point на соседнюю строку, а не
    // при входе/перезагрузке (T-307): иначе первая строка поднимается к верху и
    // прячет дневной/секционный заголовок (Maestro 75). Пересборка layout
    // (смена вида/недели/фильтра/reload) сбрасывает previousPoint — скачок
    // индекса не считается шагом. Смежность — по ordinal-ам строк задач (между
    // ними стоят часовые линии «Дат», S-055) ИЛИ по соседней строке буфера
    // (шаг на заголовок). Чистая часть — AgendaBufferText.shouldFollow (JVM-тест).
    var previousPoint by remember { mutableStateOf<Int?>(null) }
    var previousLayout by remember { mutableStateOf<List<AgendaLayoutItem>?>(null) }
    // S-057 (T-308): позиция recenter-top-bottom и счётчик нажатий.
    var recenterPosition by remember { mutableStateOf(RecenterPosition.CENTER) }
    var recenterRequest by remember { mutableStateOf(0) }
    var lastViewKey by remember { mutableStateOf(state.viewMode to state.weekOffset) }
    LaunchedEffect(state.viewMode, state.weekOffset) {
        val key = state.viewMode to state.weekOffset
        if (key == lastViewKey) return@LaunchedEffect
        lastViewKey = key
        previousPoint = null
        // S-057 FR-1: смена вида/недели — позиция recenter снова «центр».
        recenterPosition = RecenterPosition.CENTER
        runCatching { listState.scrollToItem(0) }
    }
    LaunchedEffect(state.point, layoutItems) {
        if (buffer.lineCount == 0) {
            previousPoint = null
            previousLayout = null
            return@LaunchedEffect
        }
        val curLine = buffer.rowOf(state.point)
        val rebuilt = previousLayout !== layoutItems
        val prev = previousPoint
        if (!rebuilt && prev != null) {
            val prevLine = buffer.rowOf(prev)
            if (
                AgendaBufferText.shouldFollow(
                    prevLine = prevLine,
                    curLine = curLine,
                    prevRowOrdinal = rowLineIndices.indexOf(prevLine),
                    curRowOrdinal = rowLineIndices.indexOf(curLine),
                )
            ) {
                listState.animateScrollToItem(curLine)
            }
        }
        previousPoint = state.point
        previousLayout = layoutItems
    }
    // S-057 (T-308): `C-l` — поставить строку под курсором в центр / верх /
    // низ окна, как `recenter-top-bottom`. Курсор не двигается: прокручивается
    // только список. Строка-цель — элемент курсора в LazyColumn, поэтому
    // скролл идёт к нему с отрицательным офсетом (строка ниже собственной
    // позиции на нужное число пикселей).
    //
    // Два прохода: высота строки нужна для центра/низа, но её знает только
    // layout. Если строка уже видна, высота берётся сразу; иначе первый
    // проход анимирует её к оценке (по минимальной видимой строке — высота
    // заголовков/часовых линий не годится), второй — доводит по фактической
    // высоте. Оба прохода — те же `animateScrollToItem`/`animateScrollBy`,
    // поэтому прокрутка остаётся одной анимацией-продолжением.
    LaunchedEffect(recenterRequest) {
        if (recenterRequest == 0) return@LaunchedEffect
        // Позиция снимается и СРАЗУ сдвигается: новое нажатие во время
        // анимации отменяет эффект, но стойка уже учтена — цикл не застревает
        // (иначе авто-повтор `C-l` повторял бы центр, D-3 ревью S-057).
        val position = recenterPosition
        recenterPosition = position.next()
        if (buffer.lineCount == 0) return@LaunchedEffect
        val index = buffer.rowOf(state.point)
        val info = listState.layoutInfo
        val viewport = info.viewportEndOffset - info.viewportStartOffset
        if (viewport <= 0) return@LaunchedEffect
        val known = info.visibleItemsInfo.firstOrNull { it.index == index }?.size
        val estimate = known ?: info.visibleItemsInfo
            .filter { layoutItems.getOrNull(it.index) is AgendaLayoutItem.Row && it.size > 0 }
            .map { it.size }
            .minOrNull()
            ?: 0
        listState.animateScrollToItem(
            index,
            -Recenter.lineTopInViewport(position, estimate, viewport),
        )
        // Доводка: строка могла быть за экраном (высота — оценка) или список
        // упёрся в край. Высота viewport перечитывается после анимации: за это
        // время IME/панель могли её изменить (D-6 ревью S-057).
        val after = listState.layoutInfo
        val viewportAfter = after.viewportEndOffset - after.viewportStartOffset
        val actual = after.visibleItemsInfo.firstOrNull { it.index == index }
        if (actual != null && viewportAfter > 0) {
            val currentTop = actual.offset - after.viewportStartOffset
            val targetTop = Recenter.lineTopInViewport(position, actual.size, viewportAfter)
            val delta = currentTop - targetTop
            if (delta != 0) listState.animateScrollBy(delta.toFloat())
        }
    }
    // S-053 FR-9 (ред. 2026-12-03): повестка открывается в редактируемом режиме —
    // курсор уже стоит, а системная клавиатура поднимается САМА, один раз при
    // входе на экран. Панель/диалог забирают клавиатуру и фокус себе; после их
    // закрытия фокус возвращается КОРНЮ, а не полю ввода: иначе Compose снова
    // показывает IME, и первый системный «Назад» съедается закрытием
    // клавиатуры вместо undo фильтра (S-039 FR-C7).
    // Один раз на вход: ждём первую непустую отрисовку списка — раньше
    // держатель ввода ещё не в композиции, и фокус молча теряется. Повторно
    // после панели/диалога клавиатура не навязывается (см. ниже).
    var imeRequested by rememberSaveable { mutableStateOf(false) }
    // Панель/диалог в любой момент: цикл запроса фокуса обязан остановиться,
    // иначе отберёт ввод у поля панели.
    val dialogOpenNow by rememberUpdatedState(
        mxSheetOpen || filterPanelOpen || planningTarget != null || fileDrawerOpen,
    )
    // Панель isearch владеет клавиатурой наравне с диалогом: буквы и Alt+x
    // инертны (FR-7); исключение — экранные C-s/C-r/C-g (ревью D-4/D-5).
    val panelOrDialogNow by rememberUpdatedState(dialogOpenNow || findPanelOpen)
    // Актуальное значение для долгоживущих эффектов (стартовый цикл подъёма
    // клавиатуры): захваченный при запуске параметр уже ложь, когда панель
    // открылась, — цикл перебивал фокус поля поиска (ревью D-11).
    val findPanelNow by rememberUpdatedState(findPanelOpen)
    // S-060 (T-328): пустой список больше не особый случай фокуса — KeyHostView
    // держит ввод всегда (как и на непустой повестке). Перезагрузка (`t`,
    // `f`/`b`) не снимает фокус классического View — он вне рекомпозиции
    // списка; эффект оставлен страховкой от неожиданных потерь.
    LaunchedEffect(state.groups, state.viewMode, state.weekOffset, state.loading) {
        if (!imeRequested || dialogOpenNow || state.loading || findPanelOpen) {
            return@LaunchedEffect
        }
        runCatching { hostController.view?.requestFocus() }
    }
    // Аппаратная клавиатура подключена — экранную не навязываем (она только
    // закрывает половину повестки): буквы и так идут с физической (FR-2).
    val hardwareKeyboard = LocalConfiguration.current.hardKeyboardHidden ==
        Configuration.HARDKEYBOARDHIDDEN_NO
    LaunchedEffect(listVisible) {
        if (!listVisible || imeRequested) return@LaunchedEffect
        // Флаг НЕ входит в ключи эффекта: его запись иначе отменила бы сам
        // эффект до запроса фокуса (ключ изменился → перезапуск → ранний выход).
        imeRequested = true
        if (hardwareKeyboard) return@LaunchedEffect
        // S-060 (T-328): слепой цикл ×6 (T-289) заменён ретраями ПО РЕЗУЛЬТАТУ:
        // спайк T-325 — один show() при готовом окне возвращает true; на старте
        // приложения окно берёт фокус асинхронно, ранний show() возвращает false.
        val view = hostController.view ?: return@LaunchedEffect
        repeat(6) {
            if (dialogOpenNow || findPanelNow) return@LaunchedEffect
            if (runCatching { view.showKeyboard() }.getOrDefault(false)) {
                return@LaunchedEffect
            }
            delay(120)
        }
    }
    // Диалоги/панель: убрать клавиатуру и отдать фокус корню, чтобы «Назад»
    // доходил до диспетчера (аппаратные клавиши работают и с фокуса корня).
    // T-302 (ревью M73 D-3): файловый drawer — тоже «панель»: открытие ЛЮБЫМ
    // путём (включая edge-жест самого drawer) гасит IME, а перезапрос после
    // обновления списка (dialogOpenNow выше) не поднимает её поверх панели.
    // Клавиатуру убирают только панель/диалоги: перезагрузка списка после
    // правки (`t` → refresh) не должна её сворачивать — пользователь
    // продолжает работать с повестки.
    //
    // T-292 (S-053 FR-9 ред. 2026-12-04, dogfood владельца): после ЗАКРЫТИЯ
    // панели/диалога фокус и экранная клавиатура возвращаются держателю
    // ввода, а не корню. Раньше фокус уходил корню навсегда: тег-фильтр
    // панель не закрывает (S-039 FR-C3), его закрыли — и `f`/`b` на телефоне
    // без аппаратной клавиатуры набрать было нечем (видимого поля на
    // повестке нет). Поле уже в композиции, окно в фокусе — достаточно
    // одного запроса (без цикла: повторный show() после закрытия клавиатуры
    // пользователем снова её поднимал).
    val dialogOpen = mxSheetOpen || filterPanelOpen || planningTarget != null || fileDrawerOpen
    DisposableEffect(dialogOpen) {
        // T-400 (ревью M-1): ретраи IME-restore живут в DisposableEffect,
        // а не LaunchedEffect — onDispose (смена dialogOpen/выход из
        // композиции) снимает postDelayed-колбэки из Handler: старый цикл
        // не конкурирует с новым и не поднимает клавиатуру после ручного
        // скрытия пользователем (T-292).
        val retryRunnables = mutableListOf<Runnable>()
        when {
            dialogOpen -> {
                // Фокус уходит с хоста: активная InputConnection держит
                // системный Back за собой (ImeTracker:
                // HIDE_SOFT_INPUT_BY_BACK_KEY — первый Back съедался IME
                // вместо закрытия диалога; прежде это лечил переход фокуса
                // на не-редактор rootFocus). IME-связь гаснет — Back
                // доходит до диспетчера ADR-0019.
                // Гейт M81 (флоу 20/88/90/98/102/106): здесь ТОЛЬКО IMM-path
                // hide — он НЕ координируется insets-анимацией и не
                // отменяется ею (композ-hide отменялся PHASE_CLIENT_
                // APPLY_ANIMATION — drawer оставался под клавиатурой).
                hostController.view?.hideKeyboard()
                hostController.view?.clearFocus()
            }
            // Ввод уже включался на этом экране и клавиатура не физическая.
            imeRequested && !hardwareKeyboard && !findPanelOpen -> {
                // T-360 (dogfood M84 п.1): клавиатура обязана вернуться после
                // picker/панели. Прежний ОДИН showSoftInput гонялся с возвратом
                // фокуса окна (picker — отдельное окно) и перепривязкой IME —
                // отклонялся, клавиатура оставалась скрытой навсегда (тап по
                // строке ставит point, но IME не зовёт).
                hostController.view?.let { view ->
                // wantsSoftInput взводим ДО requestFocus: перепривязка IME при
                // возврате фокуса (onCreateInputConnection) иначе постит
                // отложенный hide (wantsSoftInput ещё false) и гасит подъём.
                // m-2 (ревью T-360): обёртка симметрична ретраям ниже.
                var restoreDone = runCatching { view.showKeyboard() }.getOrDefault(false)
                runCatching { view.requestFocus() }
                // T-400 (п.54): ретраи — по РЕАЛЬНОМУ Handler ViewRootImpl
                // (view.postDelayed), а не по часам композиции: в instrumented
                // тестах delay() LaunchedEffect схлопывается виртуальным
                // временем (mainClock.advanceTimeBy) и весь бюджет ретраев
                // сгорал за ~26 мс — окно брало фокус позже, IME оставался
                // скрытым навсегда. Попытка идёт ТОЛЬКО при hasWindowFocus():
                // showSoftInput без фокуса окна система отклоняет. Стоп после
                // принятого запроса (T-292: после ручного скрытия не поднимаем).
                repeat(8) { i ->
                    val retry = Runnable {
                        if (restoreDone || dialogOpenNow || findPanelNow) return@Runnable
                        if (!view.hasWindowFocus()) return@Runnable
                        if (runCatching { view.showKeyboard() }.getOrDefault(false)) {
                            restoreDone = true
                        }
                    }
                    retryRunnables += retry
                    view.postDelayed(retry, 150L * (i + 1))
                }
                }
            }
            // Панель isearch открыта: фокус остаётся у её поля (ревью D-5).
            findPanelOpen -> Unit
            // Аппаратная клавиатура или режим ввода не включался: экранную не
            // навязываем, фокус возвращается хосту — Back диспетчер получает
            // (View его не потребляет, спайк T-325 / OQ-S060-2).
            else -> if (imeRequested && !findPanelOpen) {
                runCatching { hostController.view?.requestFocus() }
            }
        }
        onDispose {
            // Смена цикла/выход из композиции: снять ВСЕ ещё не отработавшие
            // ретраи этого цикла — Handler больше не тащит их в новый цикл.
            val view = hostController.view
            retryRunnables.forEach { view?.removeCallbacks(it) }
        }
    }

    // --- S-059 FR-3/FR-4 (T-315, S-061 T-352): mark/region повестки ----------

    val clipboard = LocalClipboardManager.current

    /** Журнал клавиши повестки (S-059 FR-9/S-060: `ui.agenda.key`). */
    fun journalKeyCommand(command: String, source: String) {
        AppLog.event(
            "ui.agenda.key",
            attributes = mapOf("command" to command, "source" to source),
        )
    }

    /**
     * `C-SPC` повестки (S-059 FR-2): mark в point. `true` — буфер не пуст
     * (регион поставлен); пустой — inert (S-059 §8).
     */
    fun setMarkCommand(source: String): Boolean {
        if (keysBlocked) return false
        if (!onSetMark()) return false
        journalKeyCommand("set-mark-command", source)
        return true
    }

    /**
     * `M-w` повестки (S-059 FR-4, S-061 FR-3): копия символьного фрагмента
     * региона в системный буфер + общий kill-ring. Текст из модели буфера
     * ([regionText]), не из Compose — строки за пределами viewport тоже
     * попадают. После копии mark снимается (Emacs `kill-ring-save`, T-321),
     * point — в конец копии (S-059 FR-4 / S-061 FR-3; ревью T-352 D-1: при
     * обратном выделении mark > point конец копии = mark, как в outline).
     * Без региона — баннер «Mark is not set», копии нет.
     */
    fun copyRegionCommand(source: String): Boolean {
        if (keysBlocked) return false
        val text = regionText()
        if (text == null) {
            noMarkBanner = true
            return false
        }
        // Границы снять ДО очистки mark (нормализация как в regionBounds).
        // D-2 (ревью M83): живое состояние, не снимок композиции — burst
        // клавиш иначе ставит point не в конец копии (S-059 FR-4).
        val live = liveState()
        val m = live.mark
        val bounds = m?.let { minOf(it, live.point) to maxOf(it, live.point) }
        clipboard.setText(AnnotatedString(text))
        // T-322 (OQ-053): копия идёт и в общий ring приложения — редактор
        // вставит её `C-y` (один kill-ring на сессию, как в Emacs).
        killRing?.push(text)
        // T-321 (OQ-054): kill-ring-save деактивирует mark.
        onClearMark()
        bounds?.let { onSetPoint(it.second) }
        journalKeyCommand("kill-ring-save", source)
        return true
    }

    // --- S-058 FR-5 (T-312): isearch по строкам повестки ---------------------

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchMatches by remember { mutableStateOf<List<Int>>(emptyList()) }
    var searchIndex by remember { mutableIntStateOf(0) }
    // Point на момент открытия поиска — туда вернёт C-g.
    var searchStartPoint by remember { mutableStateOf<Int?>(null) }
    val searchFocus = remember { FocusRequester() }

    /** Журнал клавиши isearch (S-058 NFR: `ui.agenda.key`); запрос не логируется. */
    fun searchJournal(command: String, source: String) {
        AppLog.event(
            "ui.agenda.key",
            attributes = mapOf("command" to command, "source" to source),
        )
    }

    /** Point — прямо на строку буфера [line]: прыжок поиска с прямой прокруткой. */
    fun jumpToLine(line: Int) {
        val buf = currentBuffer
        if (line < 0 || line >= buf.lineCount) return
        // S-059 FR-2: переход поиска — как тап: снимает mark (ревью D-13).
        onClearMark()
        val offset = buf.offsetOf(line, 0)
        previousPoint = offset
        onSetPoint(offset)
        pageScope.launch { listState.animateScrollToItem(line) }
    }

    /** Новый запрос: матчи по отображаемому тексту строк; point — на первый. */
    fun runSearch(query: String) {
        searchQuery = query
        searchMatches = AgendaRowSearch.matchRows(rowTexts(), query)
        searchIndex = 0
        searchMatches.firstOrNull()?.let { ordinal ->
            currentRowLines.getOrNull(ordinal)?.let { jumpToLine(it) }
        }
    }

    /**
     * Открыть панель isearch (`C-s`/`C-r` при закрытой панели; M-x
     * `isearch-forward` — через [pendingIsearch]). Стартовый point
     * запоминается для отмены по `C-g`.
     */
    fun openIsearch(source: String, forward: Boolean = true): Boolean {
        if (dialogOpenNow) return false
        if (!listVisible) return false
        searchStartPoint = currentPoint
        searchQuery = ""
        searchMatches = emptyList()
        onOpenFindPanel()
        // Ревью D-7: открывшая панель клавиша журналируется своим именем.
        searchJournal(if (forward) "isearch-forward" else "isearch-backward", source)
        return true
    }

    /** `C-s`/`C-r`: закрытая панель — открыть; открытая — следующий/предыдущий матч. */
    fun isearch(forward: Boolean, source: String): Boolean {
        if (dialogOpenNow || !listVisible) return false
        if (!findPanelOpen) return openIsearch(source, forward)
        searchJournal(if (forward) "isearch-forward" else "isearch-backward", source)
        if (searchMatches.isEmpty()) return true
        searchIndex = AgendaRowSearch.step(searchIndex, searchMatches.size, forward)
        currentRowLines.getOrNull(searchMatches[searchIndex])?.let { jumpToLine(it) }
        return true
    }

    /** `C-g` в поиске: закрыть панель, вернуть point на стартовую строку. */
    fun cancelIsearch(source: String): Boolean {
        val start = searchStartPoint
        searchQuery = ""
        searchMatches = emptyList()
        onCloseFindPanel()
        start?.let { jumpToLine(currentBuffer.rowOf(it)) }
        searchJournal("keyboard-quit", source)
        return true
    }

    LaunchedEffect(pendingIsearch) {
        if (pendingIsearch) {
            pendingIsearch = false
            openIsearch("key")
        }
    }

    // Панель isearch: фокус — её полю (экранная клавиатура поднимается); после
    // закрытия — снова хосту ввода, если нет панели/диалога (паттерн T-292).
    // Клавиатуру поля панели поднимает Compose-контроллер (поле — Compose-узел).
    val panelKeyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(findPanelOpen) {
        if (findPanelOpen) {
            runCatching { searchFocus.requestFocus() }
            panelKeyboard?.show()
        } else if (imeRequested && !hardwareKeyboard && !dialogOpenNow && listVisible) {
            runCatching { hostController.view?.requestFocus() }
        }
    }

    /**
     * `C-g` повестки: при открытой панели isearch — отменить поиск (S-058
     * FR-5); иначе снять регион (S-059 FR-2).
     */
    fun clearRegionCommand(source: String): Boolean {
        if (mxSheetOpen || filterPanelOpen || planningTarget != null || fileDrawerOpen) return false
        if (findPanelOpen) return cancelIsearch(source)
        if (keysBlocked) return false
        if (state.mark == null) return false
        onClearMark()
        journalKeyCommand("keyboard-quit", source)
        return true
    }

    /**
     * Страница повестки (S-058 FR-3, T-311; S-061 T-352): `C-v`/`M-v` едут
     * **окном** на `visible − 2` строки ([PageScroll]); point остаётся на своей
     * строке, пока она видна, иначе прижимается к крайней видимой строке задачи
     * (колонка сохраняется). С активным mark регион следует за point. Прижатие
     * идёт мимо автоскролла T-307 — previousPoint обновляется сразу.
     */
    fun pageCursor(down: Boolean, source: String): Boolean {
        if (keysBlocked) return false
        journalKeyCommand(if (down) "scroll-up-command" else "scroll-down-command", source)
        pageScope.launch {
            val itemsAtPress = currentLayoutItems
            listState.animateScrollPage(down) { info ->
                itemsAtPress.getOrNull(info.index) is AgendaLayoutItem.Row
            }
            // Список/point читаются ПОСЛЕ анимации (ревью D-12, R-DISCIPLINE).
            val items = currentLayoutItems
            val buf = currentBuffer
            val point = currentPoint
            val cursorLine = buf.rowOf(point)
            val layout = listState.layoutInfo
            val visibleRows = PageScroll.visibleRowIndices(
                visible = layout.visibleItemsInfo.filter {
                    items.getOrNull(it.index) is AgendaLayoutItem.Row
                },
                viewportEndOffset = layout.viewportEndOffset,
                down = down,
            )
            val targetLine = PageScroll.clampIndex(cursorLine, visibleRows, down)
                ?: return@launch
            val col = buf.positionOf(point).col
            val offset = buf.offsetOf(targetLine, minOf(col, buf.lineLength(targetLine)))
            if (offset == point) return@launch
            previousPoint = offset
            onSetPoint(offset)
        }
        return true
    }

    // S-061 FR-3 (T-352): регион в offset-ах буфера — один раз на состояние.
    val regionBounds = remember(state.mark, state.point) {
        state.mark?.let { mark -> minOf(mark, state.point) to maxOf(mark, state.point) }
    }

    /** Символьный диапазон региона внутри строки буфера [line], либо `null`. */
    fun regionColsFor(line: Int): IntRange? {
        val (from, to) = regionBounds ?: return null
        val start = buffer.offsetOf(line, 0)
        val end = start + buffer.lineLength(line)
        val a = maxOf(from, start)
        val b = minOf(to, end)
        return if (b > a) (a - start) until (b - start) else null
    }

    /** Колонка point внутри строки буфера [line], либо `null` (point в другой). */
    fun pointColFor(line: Int): Int? =
        if (buffer.rowOf(state.point) == line) buffer.positionOf(state.point).col else null

    /**
     * Единый диспетчер команд KeyHost (S-060, T-328; S-061 T-352): резолв — в
     * `:core:keys` (Keymap), исполнение — функции повестки; имена команд =
     * logName EmacsMotion / реестр M-x. Диалог владеет вводом целиком (FR-4);
     * панель isearch отфильтрована режимом PANEL (экранные C-s/C-r/C-g, FR-7).
     * Легаси-псевдонимы `ime-*` — паритет безмодификаторного IME (S-059 FR-3).
     */
    fun onHostCommand(name: String, source: InputSource) {
        val src = journalSource(source)
        if (dialogOpenNow) return
        // Движения point (S-061 FR-3): имя команды = logName EmacsMotion.
        // Страницы C-v/M-v — НЕ движения point повестки: они катят ОКНО и
        // прижимают point к видимой строке ([pageCursor], S-058 FR-3). В
        // редакторе SCROLL_UP/DOWN двигают point на pageLines (S-047), поэтому
        // они есть в EmacsMotion.Command, но повестке принадлежат через
        // `when` ниже — исключаем их из резолва движений, иначе эта ветка
        // перехватит pageCursor (дефект круга 2: журнал пуст, point едет на 1).
        val motion = EmacsMotion.Command.entries.firstOrNull {
            it.logName == name &&
                it != EmacsMotion.Command.SCROLL_UP &&
                it != EmacsMotion.Command.SCROLL_DOWN
        }
        if (motion != null) {
            if (!keysBlocked) onMove(motion, src)
            return
        }
        when (name) {
            Keymaps.CMD_MX -> if (!panelOrDialogNow) mxSheetOpen = true
            Keymaps.CMD_ISEARCH_FORWARD -> isearch(forward = true, source = src)
            Keymaps.CMD_ISEARCH_BACKWARD -> isearch(forward = false, source = src)
            Keymaps.CMD_KEYBOARD_QUIT -> clearRegionCommand(src)
            Keymaps.CMD_SCROLL_UP -> pageCursor(down = true, source = src)
            Keymaps.CMD_SCROLL_DOWN -> pageCursor(down = false, source = src)
            // org-agenda: f/b — период; неделю листаем и на пустой повестке.
            "next-week" -> if (!panelOrDialogNow) onNextWeek()
            "previous-week" -> if (!panelOrDialogNow) onPrevWeek()
            // S-051: pending-row ждёт тап по строке — `t` не пишет.
            "org-todo" -> if (!keysBlocked && pendingCommand == null) onTodoAtCursor(src)
            // S-062 FR-1 (T-355): `s`/`d` — планирование строки под point
            // через тот же picker/save-pipeline; pending-row ждёт тап —
            // команды инертны (как `t`).
            MxCommands.ORG_AGENDA_SCHEDULE ->
                if (!keysBlocked && pendingCommand == null) {
                    planningAtCursor(PlanningDate.Type.SCHEDULED, src)
                }
            MxCommands.ORG_AGENDA_DEADLINE ->
                if (!keysBlocked && pendingCommand == null) {
                    planningAtCursor(PlanningDate.Type.DEADLINE, src)
                }
            // FR-11 (T-293) / S-061 FR-4 / S-062 FR-2: RET — открыть строку.
            MxCommands.ORG_AGENDA_OPEN -> if (!keysBlocked) openRowAtCursor(src)
            // S-062 FR-2 (T-356): C-u RET — открыть с сужением до поддерева.
            MxCommands.ORG_NARROW_TO_SUBTREE ->
                if (!keysBlocked) openNarrowedAtCursor(src)
            // S-057 (T-308): C-l — журнал как в прежнем слушателе.
            "recenter" -> {
                AppLog.event(
                    "ui.agenda.key",
                    attributes = mapOf("command" to "recenter", "source" to src),
                )
                recenterRequest += 1
            }
            "set-mark-command" -> setMarkCommand(src)
            "kill-ring-save" -> copyRegionCommand(src)
            // Легаси-псевдонимы безмодификаторного IME (см. KDoc выше).
            "ime-set-mark" -> setMarkCommand(src)
            "ime-kill-ring-save" -> if (liveState().mark != null) copyRegionCommand(src)
            "ime-keyboard-quit" -> if (state.mark != null) clearRegionCommand(src)
        }
    }
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("agenda-keyboard-root")
            .onPreviewKeyEvent { event ->
                // S-060 (T-328): аппаратные клавиши идут в KeyHostView напрямую
                // (классический фокус — спайк T-325). Этот слушатель — только
                // Compose-путь фокуса (поле панели isearch): экранные
                // C-s/C-r/C-g — единственные клавиши уровня экрана при открытой
                // панели (FR-7); резолв — через тот же контроллер в режиме
                // PANEL, панельный гейт делает сам контроллер.
                if (!findPanelOpen || event.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                if (!event.isCtrlPressed) return@onPreviewKeyEvent false
                val mods = Mods(ctrl = true)
                return@onPreviewKeyEvent when (event.key) {
                    Key.S -> {
                        hostController.inject(KeyInput.key(KeyCode.S, mods))
                        true
                    }
                    Key.R -> {
                        hostController.inject(KeyInput.key(KeyCode.R, mods))
                        true
                    }
                    Key.G -> {
                        hostController.inject(KeyInput.key(KeyCode.G, mods))
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(filterPanelOpen) {
                var totalDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onDragCancel = { totalDrag = 0f },
                    onDragEnd = {
                        if (totalDrag > swipeThresholdPx) {
                            // Панель открыта + вправо → закрыть панель
                            // (T-292: фокус/клавиатуру вернёт эффект закрытия
                            // панели — вручную не забираем).
                            // Панель закрыта + вправо → левый файловый drawer.
                            // S-053 FR-9: клавиатура уходит — иначе перекрывает
                            // нижнюю часть drawer (Maestro 00/70 и выбор файла).
                            if (filterPanelOpen) {
                                onCloseFilterPanel()
                            } else {
                                hostController.view?.hideKeyboard()
                                onOpenDrawer?.invoke()
                            }
                        } else if (totalDrag < -swipeThresholdPx && !filterPanelOpen) {
                            // Панель закрыта + влево → правая панель фильтров.
                            hostController.view?.hideKeyboard()
                            onOpenFilterPanel()
                        }
                        totalDrag = 0f
                    },
                    onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                )
            },
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            // T-219 (круг 2): экран без Scaffold при enableEdgeToEdge — шапка
            // иначе рисуется под статус-баром, а modeline под gesture-баром
            // (блокер T-220). systemBarsPadding: статус-бар сверху + навбар снизу.
            // S-053 FR-9: клавиатура поднимается сама, поэтому панель недель и
            // modeline сдвигаются над IME (иначе нижняя панель недоступна).
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .imePadding(),
            ) {
                // S-060 (T-328): хост ввода — KeyHostView вместо невидимого
                // поля: фокус на входе, IME-коммиты и key-события — в один
                // нормализатор; `agenda-key-host` — фокус-ассерты тестов.
                KeyHost(
                    controller = hostController,
                    keymap = agendaKeymap,
                    onCommand = { name, source -> onHostCommand(name, source) },
                    panelOwned = findPanelOpen || dialogOpenNow,
                    journalCommands = false,
                    imeKeymap = agendaImeKeymap(),
                    modifier = Modifier.testTag("agenda-key-host"),
                )
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        state.loading && AgendaLayout.isEmpty(state) -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("agenda-loading"),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }

                        state.errorMessage != null -> AgendaError(
                            onRetry = {
                                AppLog.event("ui.agenda.refresh")
                                onRetry()
                            },
                        )

                        AgendaLayout.isEmpty(state) -> AgendaEmpty()

                        else -> LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("agenda-list"),
                            contentPadding = PaddingValues(vertical = 8.dp),
                        ) {
                            // S-053 FR-1 / S-061 FR-2: ОДИН список — AgendaLayout.
                            // Индекс элемента == строка буфера; point/регион
                            // проецируются в спаны внутри строки (FR-5).
                            itemsIndexed(items = layoutItems, key = { _, item -> item.key }) { line, item ->
                                when (item) {
                                    is AgendaLayoutItem.DayHeader ->
                                        AgendaDayHeader(
                                            date = item.date,
                                            withWeek = item.withWeek,
                                            isToday = item.isToday,
                                            weekView = state.viewMode == AgendaViewMode.DATES,
                                            locale = bufferLocale,
                                            pointCol = pointColFor(line),
                                            regionCols = regionColsFor(line),
                                            onTap = { col -> tapPoint(line, col) },
                                        )

                                    is AgendaLayoutItem.SectionHeader ->
                                        AgendaSectionHeader(
                                            section = item.section,
                                            count = item.count,
                                            collapsed = item.collapsed,
                                            onToggle = { onToggleSection(item.section) },
                                            // Ревью T-352 D-2 (FR-5): point/регион
                                            // рисуются и на заголовке секции.
                                            pointCol = pointColFor(line),
                                            regionCols = regionColsFor(line),
                                        )

                                    // S-055 FR-G1/G2: time-grid and `now` lines —
                                    // structural text; тап ставит point (S-061 §8),
                                    // открытия нет.
                                    is AgendaLayoutItem.GridHour -> AgendaWeekLine(
                                        text = item.text,
                                        face = OrgFace.TIME_GRID,
                                        testTag = "agenda-grid-${item.key}",
                                        pointCol = pointColFor(line),
                                        regionCols = regionColsFor(line),
                                        onTap = { col -> tapPoint(line, col) },
                                    )

                                    is AgendaLayoutItem.NowLine -> AgendaWeekLine(
                                        text = item.text,
                                        face = OrgFace.AGENDA_CURRENT_TIME,
                                        testTag = "agenda-now",
                                        pointCol = pointColFor(line),
                                        regionCols = regionColsFor(line),
                                        onTap = { col -> tapPoint(line, col) },
                                    )

                                    is AgendaLayoutItem.Row -> if (state.viewMode == AgendaViewMode.DATES) {
                                        AgendaWeekRow(
                                            entry = item.entry,
                                            categoryWidth = item.categoryWidth,
                                            timeCell = item.timeCell,
                                            leader = item.leader,
                                            leaderFace = item.leaderFace,
                                            pointCol = pointColFor(line),
                                            regionCols = regionColsFor(line),
                                            onTap = { col ->
                                                if (pendingCommand != null) handleRowTap(item.entry, false)
                                                else tapPoint(line, col)
                                            },
                                            onOpen = { focus -> handleRowTap(item.entry, focus) },
                                            onRefile = {
                                                onRefile(item.entry.filePath, item.entry.startLine)
                                            },
                                            onProperties = {
                                                onProperties(item.entry.filePath, item.entry.startLine)
                                            },
                                        )
                                    } else {
                                        AgendaRow(
                                            entry = item.entry,
                                            today = state.today,
                                            timeText = item.timeText,
                                            timeColumnChars = item.timeColumnChars,
                                            pointCol = pointColFor(line),
                                            regionCols = regionColsFor(line),
                                            onTap = { col ->
                                                if (pendingCommand != null) handleRowTap(item.entry, false)
                                                else tapPoint(line, col)
                                            },
                                            onOpen = { focus -> handleRowTap(item.entry, focus) },
                                            onRefile = {
                                                onRefile(item.entry.filePath, item.entry.startLine)
                                            },
                                            onProperties = {
                                                onProperties(item.entry.filePath, item.entry.startLine)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // S-051: pending-row banner (over the list, below the FAB
                    // in z-order — it is drawn before the FAB).
                    if (pendingCommand != null) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .testTag("agenda-mx-target-banner"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.mx_target_banner,
                                    pendingCommand.id,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = onCancelPending,
                                modifier = Modifier.testTag("agenda-mx-target-cancel"),
                            ) {
                                Text(stringResource(R.string.mx_cancel))
                            }
                        }
                    }
                    // S-059 FR-4/§7 (T-315): «Mark is not set» — авто-скрывающийся
                    // баннер под списком (паттерн редактора editor-no-mark).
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
                                .testTag("agenda-no-mark"),
                        )
                    }
                    // S-059 FR-3 / S-061 §7 (T-352): modeline региона — «Mark ·
                    // регион N», N — число СИМВОЛОВ региона (было строк).
                    if (state.mark != null && regionBounds != null) {
                        Text(
                            text = stringResource(
                                R.string.agenda_mark_region,
                                regionBounds.second - regionBounds.first,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .testTag("agenda-mark-modeline"),
                        )
                    }
                    // S-038 FR-G2 (ред. 2026-11-20, T-230): FAB — overlay в правом
                    // нижнем углу области контента, НАД нижней панелью недель и
                    // modeline (их не перекрывает); видна во всех состояниях
                    // (loading/empty/error/list).
                    MxFab(
                        testTag = "agenda-mx-fab",
                        onOpen = {
                            mxSheetOpen = true
                            AppLog.event("ui.mx.open", attributes = mapOf("screen" to "agenda"))
                        },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                    )
                }
                // S-058 FR-5 (T-312): панель литерального поиска по строкам —
                // под списком (сужает его область), над панелью недель.
                if (findPanelOpen) {
                    AgendaSearchPanel(
                        query = searchQuery,
                        matchIndex = searchIndex,
                        matchCount = searchMatches.size,
                        onQueryChange = { runSearch(it) },
                        onPrevious = { isearch(forward = false, source = "key") },
                        onNext = { isearch(forward = true, source = "key") },
                        onClose = { cancelIsearch(source = "key") },
                        // Enter принимает поиск: курсор остаётся на матче.
                        onAccept = { onCloseFindPanel() },
                        focusRequester = searchFocus,
                    )
                }
                // T-249 (S-043 FR-13): нижняя панель навигации по неделям вместо
                // верхней шапки — ‹ метка недели › + фильтры (индикатор активности
                // сохранён). Рендерится всегда, как и modeline.
                AgendaBottomBar(
                    state = state,
                    filterPanelActive = state.filter.isActive || state.queryActive,
                    onToggleFilterPanel = {
                        if (filterPanelOpen) onCloseFilterPanel() else onOpenFilterPanel()
                    },
                    onPrevWeek = onPrevWeek,
                    onNextWeek = onNextWeek,
                )
                // Строка состояния рендерится всегда — в том числе в
                // loading/empty/error: по тексту «Agenda: …» Maestro ждёт
                // домашний экран сразу после запуска (S-039 FR-B3).
                AgendaModeline(state = state, indexStatus = indexStatus)
            }
        }
        RightDrawerHost(open = filterPanelOpen, onClose = onCloseFilterPanel) {
            AgendaFilterPanel(
                state = state,
                queryText = queryText,
                onQueryTextChanged = { queryText = it },
                onViewModeChanged = onViewModeChanged,
                // FR-C3 (T-224): запуск запроса закрывает панель — результат
                // или проблема видны сразу (modeline). Панель-компонент
                // остаётся dumb: закрытие — здесь, не в AgendaFilterPanel.
                onRunQuery = {
                    onRunQuery(it)
                    onCloseFilterPanel()
                },
                onClearQuery = onClearQuery,
                onToggleTodoKeyword = onToggleTodoKeyword,
                onToggleTag = onToggleTag,
                onClearFilters = onClearFilters,
                onOpenHelp = onOpenHelp,
                onClose = onCloseFilterPanel,
            )
        }
    }

    // S-051: planning DatePicker of the pending-row commands.
    planningTarget?.let { target ->
        AgendaPlanningDialog(
            type = target.type,
            initialDate = target.initialDate,
            removable = target.removable,
            onDismiss = { planningTarget = null },
            onConfirm = { date ->
                onSetPlanning?.invoke(target.filePath, target.startLine, target.type, date)
                planningTarget = null
            },
            onRemove = {
                onSetPlanning?.invoke(target.filePath, target.startLine, target.type, null)
                planningTarget = null
            },
        )
    }
}

/** S-051: one pending-row schedule/deadline DatePicker target. */
private data class AgendaPlanningTarget(
    val filePath: String,
    val startLine: Int,
    val type: PlanningDate.Type,
    val initialDate: LocalDate,
    val removable: Boolean,
)

/**
 * S-051: schedule/deadline DatePicker of the agenda pending-row. Same flow as
 * the outline/editor planning dialog (S-024/S-038): OK writes, «Убрать дату»
 * removes, Cancel leaves the file untouched.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgendaPlanningDialog(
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
                        modifier = Modifier.testTag("agenda-mx-planning-remove"),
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
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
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
                modifier = Modifier.testTag("agenda-mx-date-picker"),
            )
        }
    }
}

/**
 * Нижняя панель навигации по неделям (S-043 FR-13, T-249) — заменяет верхнюю
 * шапку: иконка ‹ (неделю назад), метка смещённой недели по центру, иконка ›
 * (вперёд) и кнопка фильтров (переехала из шапки, testTag сохранён).
 * Маркер-точка на кнопке фильтров — активный фильтр или запрос. Метка недели
 * всегда от смещённого окна (`today + 7*weekOffset`), в любом режиме вида.
 */
@Composable
private fun AgendaBottomBar(
    state: AgendaUiState,
    filterPanelActive: Boolean,
    onToggleFilterPanel: () -> Unit,
    onPrevWeek: () -> Unit,
    onNextWeek: () -> Unit,
) {
    val prevLabel = stringResource(R.string.agenda_week_prev)
    val nextLabel = stringResource(R.string.agenda_week_next)
    val filterLabel = stringResource(R.string.agenda_filter_panel_label)
    val filterActiveLabel = stringResource(R.string.agenda_filter_panel_active)
    val weekStart = AgendaPresentation.weekStart(state.today, state.weekOffset)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onPrevWeek,
            modifier = Modifier
                .testTag("agenda-week-prev")
                .semantics { contentDescription = prevLabel },
        ) {
            Text("‹")
        }
        Text(
            text = stringResource(
                R.string.agenda_week_header,
                weekStart.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
            ),
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = AppMono),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .testTag("agenda-week-label"),
        )
        IconButton(
            onClick = onNextWeek,
            modifier = Modifier
                .testTag("agenda-week-next")
                .semantics { contentDescription = nextLabel },
        ) {
            Text("›")
        }
        Box {
            IconButton(
                onClick = onToggleFilterPanel,
                modifier = Modifier
                    .testTag("agenda-filter-panel-button")
                    .semantics { contentDescription = filterLabel },
            ) {
                Text("/")
            }
            if (filterPanelActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 8.dp)
                        .size(6.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .semantics { contentDescription = filterActiveLabel },
                )
            }
        }
    }
}

/**
 * Нижняя строка состояния в modeline-стиле (S-039 FR-B3): monospace
 * `bodySmall`, одна строка с ellipsis. Источник показывается всегда (по нему
 * Maestro ждёт домашний экран); пустые сегменты не рендерятся.
 */
@Composable
private fun AgendaModeline(state: AgendaUiState, indexStatus: IndexStatus) {
    val style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(
                when {
                    state.engineError -> R.string.agenda_source_native_fallback
                    state.engineStale -> R.string.agenda_source_native_stale
                    state.source == AgendaSource.EMACS -> R.string.agenda_source_emacs
                    else -> R.string.agenda_source_native
                },
            ),
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .testTag("agenda-source"),
        )
        if (state.truncated) {
            Text(
                text = stringResource(R.string.agenda_source_truncated),
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .testTag("agenda-truncated"),
            )
        }
        if (indexStatus.running) {
            Text(
                text = stringResource(
                    R.string.agenda_indexing,
                    indexStatus.processed,
                    indexStatus.total,
                ),
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("agenda-index-status"),
            )
        }
        if (state.queryActive) {
            Text(
                text = stringResource(R.string.agenda_query_active, state.query),
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .testTag("agenda-query-active"),
            )
        }
        // Проблема запроса (S-039 FR-C3, T-224): после запуска панель закрыта,
        // поэтому UNAVAILABLE/STALE/FAILED видны здесь —
        // error-сегмент строки состояния (строки agenda_query_*).
        state.queryProblem?.let { problem ->
            Text(
                text = stringResource(
                    when (problem) {
                        AgendaQueryProblem.ENGINE_UNAVAILABLE ->
                            R.string.agenda_query_unavailable

                        AgendaQueryProblem.MIRROR_STALE -> R.string.agenda_query_stale
                        AgendaQueryProblem.QUERY_FAILED -> R.string.agenda_query_failed
                    },
                ),
                style = style,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .testTag("agenda-query-problem-line"),
            )
        }
        val filterCount = state.filter.todoKeywords.size + state.filter.tags.size
        if (filterCount > 0) {
            Text(
                text = stringResource(R.string.agenda_filters_count, filterCount),
                style = style,
                color = color,
                maxLines = 1,
                modifier = Modifier.testTag("agenda-filter-count"),
            )
        }
    }
}

/**
 * Компактная строка текста (T-263, M60): `lineHeight = fontSize × 1.2`.
 *
 * M3-типографика задаёт межстрочный интервал в sp (16sp у `bodySmall`, 20sp
 * у `titleSmall`), из-за чего на XS-размере шрифта разрывы доминировали над
 * текстом. Множитель применяется к ТЕКУЩЕМУ `fontSize` типографики, поэтому
 * уплотнение масштабируется вместе с настройкой шрифта (T-251).
 */
private fun TextStyle.compactLineHeight(factor: Float = 1.2f): TextStyle {
    val size = fontSize
    return if (size.isSpecified && size.type == TextUnitType.Sp) {
        copy(lineHeight = (size.value * factor).sp)
    } else {
        this
    }
}

/**
 * Header of an agenda section (S-007 FR-3; S-023 — сворачиваемый).
 *
 * The whole header is a tap target: it collapses/expands the section and
 * keeps the count visible. The chevron follows the outline's folding
 * convention ("▸" — свёрнуто, "▾" — развёрнуто).
 */
@Composable
private fun AgendaSectionHeader(
    section: AgendaSection,
    count: Int,
    collapsed: Boolean,
    onToggle: () -> Unit,
    pointCol: Int? = null,
    regionCols: IntRange? = null,
) {
    val color = when (section) {
        AgendaSection.OVERDUE -> MaterialTheme.colorScheme.error
        AgendaSection.TODAY -> MaterialTheme.colorScheme.primary
        AgendaSection.THIS_WEEK -> MaterialTheme.colorScheme.secondary
        AgendaSection.NO_DATE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val title = sectionTitle(section)
    val foldDescription = stringResource(
        if (collapsed) R.string.agenda_expand_section else R.string.agenda_collapse_section,
    )
    // Ревью T-352 D-2 (S-061 FR-5): каноническая строка буфера заголовка —
    // "$chevron $title ($count)" (AgendaBufferText): cols 0–1 — шеврон+пробел
    // (ОДИН Text, чтобы регион через стык рисовался без дыры), col >= 2 —
    // title-Text со сдвигом −2. Пробел НЕ ведёт title-Text: display-title
    // остаётся "$title ($count)" — точные матчеры тестов/Maestro не ломаются.
    val chevron = if (collapsed) "▸ " else "▾ "
    val titleText = "$title ($count)"
    val pointColor = MaterialTheme.colorScheme.primaryContainer
    val regionColor = pointColor.copy(alpha = 0.45f)
    val titlePoint = pointCol?.takeIf { it >= 2 }?.minus(2)
    val titleRegion = regionCols?.let { r ->
        val s = maxOf(r.first, 2)
        val e = minOf(r.last, titleText.length + 1)
        if (s <= e) (s - 2)..(e - 2) else null
    }
    val chevronPoint = pointCol?.takeIf { it <= 1 }
    val chevronRegion = regionCols?.let { r ->
        val s = maxOf(r.first, 0)
        val e = minOf(r.last, 1)
        if (s <= e) s..e else null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("agenda-section-${section.name.lowercase()}")
            .semantics {
                selected = pointCol != null
                if (regionCols != null) contentDescription = "region"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = withPointRegionSpans(
                AnnotatedString(chevron),
                pointCol = chevronPoint,
                regionCols = chevronRegion,
                pointColor = pointColor,
                regionColor = regionColor,
            ),
            fontFamily = FontFamily.Default,
            modifier = Modifier
                .width(18.dp)
                .semantics { contentDescription = foldDescription }
                .testTag("agenda-section-toggle-${section.name.lowercase()}"),
            style = MaterialTheme.typography.titleSmall.compactLineHeight(),
            color = color,
        )
        Text(
            text = withPointRegionSpans(
                AnnotatedString(titleText),
                pointCol = titlePoint,
                regionCols = titleRegion,
                pointColor = pointColor,
                regionColor = regionColor,
            ),
            style = MaterialTheme.typography.titleSmall.compactLineHeight(),
            color = color,
        )
    }
}

/**
 * Day header (S-031 FR-C1, S-055 FR-W1) — one monospace line:
 *
 * - «Даты» ([weekView]): Emacs `org-agenda-format-date-aligned`
 *   (`Суббота     5 декабря 2026 W49`), ISO week on the first day of the
 *   window only ([withWeek]); the current day is bold italic
 *   (`org-agenda-date-today`, [isToday]);
 * - «Неделя»: «Воскресенье, 15 ноября 2026 W46» from [AgendaDays.header].
 *
 * Painted with the `AGENDA_STRUCTURE` face; hidden with the rows when the
 * section is collapsed (S-023).
 */
@Composable
private fun AgendaDayHeader(
    date: LocalDate,
    withWeek: Boolean = false,
    isToday: Boolean = false,
    weekView: Boolean = false,
    locale: Locale = Locale.getDefault(),
    pointCol: Int? = null,
    regionCols: IntRange? = null,
    onTap: (col: Int) -> Unit = {},
) {
    val structure = LocalOrgFaces.current.spanStyle(OrgFace.AGENDA_STRUCTURE)
    val text = if (weekView) {
        AgendaDays.weekHeader(date, locale, withWeek)
    } else {
        AgendaDays.header(date, locale)
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val pointColor = MaterialTheme.colorScheme.primaryContainer
    val display = remember(text, pointCol, regionCols, pointColor) {
        withPointRegionSpans(
            AnnotatedString(text), pointCol, regionCols,
            pointColor, pointColor.copy(alpha = 0.45f),
        )
    }
    Text(
        text = display,
        style = MaterialTheme.typography.titleSmall
            .copy(fontFamily = if (weekView) AppMono else null)
            .compactLineHeight(),
        color = structure.color,
        fontWeight = structure.fontWeight,
        fontStyle = if (isToday) FontStyle.Italic else null,
        maxLines = if (weekView) 1 else Int.MAX_VALUE,
        overflow = if (weekView) TextOverflow.Ellipsis else TextOverflow.Clip,
        onTextLayout = { layout = it },
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 2.dp)
            .testTag("agenda-day-$date")
            // S-061 §8: тап по заголовку дня ставит point (открытия нет).
            .pointerInput(Unit) {
                detectTapGestures(onTap = { pos ->
                    onTap(layout?.getOffsetForPosition(pos) ?: 0)
                })
            },
    )
}

/**
 * Week-view line of the «Даты» agenda (S-055 FR-G1/G2/FR-R5): a time-grid
 * hour or the `now` line. One monospace [Text]; тап ставит point (S-061 §8),
 * открытия нет. `hideFromAccessibility` deliberately NOT used: Maestro asserts
 * these lines by text.
 */
@Composable
private fun AgendaWeekLine(
    text: String,
    face: OrgFace,
    testTag: String,
    pointCol: Int? = null,
    regionCols: IntRange? = null,
    onTap: (col: Int) -> Unit = {},
) {
    val style = LocalOrgFaces.current.spanStyle(face)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val pointColor = MaterialTheme.colorScheme.primaryContainer
    val display = remember(text, pointCol, regionCols, pointColor) {
        withPointRegionSpans(
            AnnotatedString(text), pointCol, regionCols,
            pointColor, pointColor.copy(alpha = 0.45f),
        )
    }
    Text(
        text = display,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono)
            .compactLineHeight(),
        color = style.color,
        maxLines = 1,
        softWrap = false,
        onTextLayout = { layout = it },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.dp)
            .testTag(testTag)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { pos ->
                    onTap(layout?.getOffsetForPosition(pos) ?: 0)
                })
            },
    )
}

/**
 * Gesture/journal/menu shell shared by every agenda row (S-032, S-043 FR-7,
 * S-053; S-061 FR-4/FR-5 ред. T-352): the `agenda-row-*` tag, the `selected`
 * semantics (point on the row), the SINGLE tap (sets point at the tapped
 * character — does NOT open), the DOUBLE tap (open) and the long tap (menu).
 * Point/region are painted as character spans inside the row text ([content]),
 * not as a row background. The tap position is captured passively (Initial
 * pass) and resolved against the main text's [textLayout]/[textBoundsWindow].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgendaRowShell(
    entry: AgendaEntry,
    isSelected: Boolean,
    regionCols: IntRange?,
    lineLength: Int,
    onTap: (col: Int) -> Unit,
    onOpen: (focus: Boolean) -> Unit,
    onRefile: (() -> Unit)?,
    onProperties: (() -> Unit)?,
    textLayout: TextLayoutResult?,
    textBoundsWindow: Rect,
    content: @Composable () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var shellOrigin by remember { mutableStateOf(Offset.Zero) }
    var tapPos by remember { mutableStateOf(Offset.Zero) }
    Box {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { shellOrigin = it.boundsInWindow().topLeft }
                .testTag("agenda-row-${entry.filePath}-${entry.startLine}")
                .semantics {
                    selected = isSelected
                    if (regionCols != null) contentDescription = "region"
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        tapPos = down.position
                    }
                }
                .combinedClickable(
                    onClick = {
                        onTap(tapColumn(tapPos, shellOrigin, textBoundsWindow, textLayout, lineLength))
                    },
                    onDoubleClick = {
                        AppLog.event(
                            "ui.agenda.row.open",
                            attributes = mapOf(
                                "file" to entry.filePath,
                                "line" to entry.startLine.toString(),
                                "action" to "open",
                            ),
                        )
                        onOpen(false)
                    },
                    onLongClick = {
                        AppLog.event(
                            "ui.agenda.row.long_press",
                            attributes = mapOf(
                                "file" to entry.filePath,
                                "line" to entry.startLine.toString(),
                                "gesture" to "long_press",
                                "action" to "menu",
                            ),
                        )
                        menuOpen = true
                    },
                )
                .padding(horizontal = 16.dp, vertical = 2.dp),
        ) {
            content()
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.agenda_row_open_focus)) },
                onClick = {
                    menuOpen = false
                    AppLog.event(
                        "ui.agenda.row.open_focus",
                        attributes = mapOf(
                            "file" to entry.filePath,
                            "line" to entry.startLine.toString(),
                            "action" to "focus",
                        ),
                    )
                    onOpen(true)
                },
            )
            if (onRefile != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.agenda_row_refile)) },
                    onClick = {
                        menuOpen = false
                        onRefile()
                    },
                )
            }
            if (onProperties != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.agenda_row_properties)) },
                    onClick = {
                        menuOpen = false
                        onProperties()
                    },
                )
            }
        }
    }
}

/**
 * Week-view row of the «Даты» agenda (S-055 FR-R1…R5): one monospace line.
 * Gestures/tags as [AgendaRow]: single tap sets point, double tap opens,
 * long tap gives the menu (S-061 FR-4).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgendaWeekRow(
    entry: AgendaEntry,
    categoryWidth: Int,
    timeCell: String,
    leader: String,
    leaderFace: OrgFace?,
    onOpen: (focus: Boolean) -> Unit,
    onRefile: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
    pointCol: Int? = null,
    regionCols: IntRange? = null,
    onTap: (col: Int) -> Unit = {},
) {
    val faces = LocalOrgFaces.current
    val rowText = remember(entry, categoryWidth, timeCell, leader, leaderFace, faces) {
        AgendaWeekText.row(
            entry = entry,
            categoryWidth = categoryWidth,
            timeCell = timeCell,
            leader = leader,
            leaderFace = leaderFace,
            faces = faces,
        )
    }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var textBounds by remember { mutableStateOf(Rect.Zero) }
    val pointColor = MaterialTheme.colorScheme.primaryContainer
    val display = remember(rowText, pointCol, regionCols, pointColor) {
        withPointRegionSpans(rowText, pointCol, regionCols, pointColor, pointColor.copy(alpha = 0.45f))
    }
    AgendaRowShell(
        entry = entry,
        isSelected = pointCol != null,
        regionCols = regionCols,
        lineLength = rowText.length,
        onTap = onTap,
        onOpen = onOpen,
        onRefile = onRefile,
        onProperties = onProperties,
        textLayout = textLayout,
        textBoundsWindow = textBounds,
    ) {
        Text(
            text = display,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono)
                .compactLineHeight(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { textLayout = it },
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { textBounds = it.boundsInWindow() },
        )
    }
}

/**
 * Emacs-like row of the agenda (S-031 FR-C2/C3, T-173): one monospace line plus
 * the bold tags tail. The `agenda-row-*` tag is unchanged (S-032, T-165).
 *
 * Жесты (S-061 FR-4 ред. T-352): одиночный тап ставит point в символ под тапом
 * (НЕ открывает), двойной тап открывает файл БЕЗ сужения, долгий тап даёт меню.
 * Колонка времени (S-039 FR-D) и хвост тегов — вне канонического текста буфера;
 * тап по ним клампится в начало/конец строки.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgendaRow(
    entry: AgendaEntry,
    today: LocalDate,
    onOpen: (focus: Boolean) -> Unit,
    onRefile: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
    timeText: String = "",
    timeColumnChars: Int = 0,
    pointCol: Int? = null,
    regionCols: IntRange? = null,
    onTap: (col: Int) -> Unit = {},
) {
    val faces = LocalOrgFaces.current
    val rowText = remember(entry, today, faces) { AgendaRowText.row(entry, today, faces) }
    val tagsText = remember(entry.tags, faces) { AgendaRowText.tags(entry.tags, faces) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var textBounds by remember { mutableStateOf(Rect.Zero) }
    val pointColor = MaterialTheme.colorScheme.primaryContainer
    val display = remember(rowText, pointCol, regionCols, pointColor) {
        withPointRegionSpans(rowText, pointCol, regionCols, pointColor, pointColor.copy(alpha = 0.45f))
    }
    AgendaRowShell(
        entry = entry,
        isSelected = pointCol != null,
        regionCols = regionCols,
        lineLength = rowText.length,
        onTap = onTap,
        onOpen = onOpen,
        onRefile = onRefile,
        onProperties = onProperties,
        textLayout = textLayout,
        textBoundsWindow = textBounds,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (timeColumnChars > 0) {
                Text(
                    text = timeText.padStart(timeColumnChars),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono)
                        .compactLineHeight(),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .then(
                            if (timeText.isEmpty()) {
                                Modifier.semantics { hideFromAccessibility() }
                            } else {
                                Modifier
                            },
                        ),
                )
            }
            Text(
                text = display,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono)
                    .compactLineHeight(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { textLayout = it },
                modifier = Modifier
                    .weight(1f)
                    .onGloballyPositioned { textBounds = it.boundsInWindow() },
            )
            if (entry.tags.isNotEmpty()) {
                Text(
                    text = tagsText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono)
                        .compactLineHeight(),
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

// S-061 (T-352): withPointRegionSpans/tapColumn extracted to
// ui/list/BufferRowVisuals.kt — shared with the outline (same arithmetic).

@Composable
private fun sectionTitle(section: AgendaSection): String = when (section) {
    AgendaSection.OVERDUE -> stringResource(R.string.agenda_overdue)
    AgendaSection.TODAY -> stringResource(R.string.agenda_section_today)
    AgendaSection.THIS_WEEK -> stringResource(R.string.agenda_this_week)
    AgendaSection.NO_DATE -> stringResource(R.string.agenda_no_date)
}

@Composable
private fun AgendaEmpty() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("agenda-empty"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.agenda_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AgendaError(onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.agenda_error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.agenda_retry))
        }
    }
}

/**
 * Панель литерального isearch повестки (S-058 FR-5/§7, T-312): поле запроса,
 * счётчик `N/M` (`0/0` у пустого запроса и без матчей), ‹ › и ✕. Тот же
 * вид, что панель «Найти» outline/`*Occur*`; запрос принадлежит экрану.
 */
@Composable
private fun AgendaSearchPanel(
    query: String,
    matchIndex: Int,
    matchCount: Int,
    onQueryChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    onAccept: () -> Unit,
    focusRequester: FocusRequester,
) {
    val previousLabel = stringResource(R.string.outline_find_prev)
    val nextLabel = stringResource(R.string.outline_find_next)
    val closeLabel = stringResource(R.string.outline_find_close)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agenda-search-panel"),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            label = { Text(stringResource(R.string.agenda_search_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onAccept() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .focusRequester(focusRequester)
                .testTag("agenda-search-input"),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Text(
                text = stringResource(
                    R.string.outline_find_count,
                    if (matchCount == 0) 0 else matchIndex + 1,
                    matchCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp)
                    .testTag("agenda-search-count"),
            )
            IconButton(
                onClick = onPrevious,
                enabled = matchCount > 0,
                modifier = Modifier
                    .testTag("agenda-search-prev")
                    .semantics { contentDescription = previousLabel },
            ) { Text("‹") }
            IconButton(
                onClick = onNext,
                enabled = matchCount > 0,
                modifier = Modifier
                    .testTag("agenda-search-next")
                    .semantics { contentDescription = nextLabel },
            ) { Text("›") }
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .testTag("agenda-search-close")
                    .semantics { contentDescription = closeLabel },
            ) { Text("✕", fontFamily = FontFamily.Default) }
        }
    }
}

/**
 * Карта клавиш повестки (S-060, T-328): режим AGENDA поверх общего root
 * (страницы/isearch/C-g/M-x). Имена команд = прежние журнальные имена
 * (logName таблиц AgendaKey/ListKey, S-053/S-058/S-059); команды
 * редактирования/открытия — имена реестра M-x (S-062 FR-4, T-355/T-356:
 * `s`/`d`/RET/C-u RET). M-s поглощён — повестке он не принадлежал (T-313),
 * поведение не добавляем.
 *
 * Легаси-псевдонимы `ime-*` (S-059 FR-3 эры поля): простые клавиатуры
 * коммитят «C-SPC» пробелом и «M-w»/«C-g» голыми буквами при активном
 * mark; Unexpected Keyboard шлёт настоящие key-события с metaState
 * (спайк T-325), поэтому псевдонимы диспетчер пускает только с IME.
 */
internal fun agendaKeymap(): Keymap = Keymaps.mode(KeyMode.AGENDA).apply {
    // org-agenda: f/b — период (неделя).
    bind(Chord(KeyCode.F), Binding.Command("next-week"))
    bind(Chord(KeyCode.B), Binding.Command("previous-week"))
    // S-061 FR-3 (T-352): символьные/построчные движения point по offset-ам.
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
    // S-051: `t` — org-todo на строке под point; S-053 FR-11: RET — открыть.
    bind(Chord(KeyCode.T), Binding.Command("org-todo"))
    // S-062 FR-1/FR-2 (T-355/T-356): `s`/`d` — планирование строки под point
    // (org-agenda-schedule/deadline реестра M-x); RET — org-agenda-open
    // (прежнее журнальное имя `ret` заменено именем реестра, FR-4).
    bind(Chord(KeyCode.S), Binding.Command(MxCommands.ORG_AGENDA_SCHEDULE))
    bind(Chord(KeyCode.D), Binding.Command(MxCommands.ORG_AGENDA_DEADLINE))
    bind(Chord(KeyCode.ENTER), Binding.Command(MxCommands.ORG_AGENDA_OPEN))
    // S-062 FR-2 (T-356): C-u RET — открытие с сужением до поддерева
    // (org-narrow-to-subtree на строке под point). Прочие клавиши после C-u —
    // «undefined key» (v1 обещает только RET-вариант); C-g обходит префикс.
    bind(
        Chord(KeyCode.U, ctrl = true),
        Binding.Prefix(
            PrefixMap(
                id = "C-u",
                bindings = mapOf(
                    Chord(KeyCode.ENTER) to
                        Binding.Command(MxCommands.ORG_NARROW_TO_SUBTREE),
                ),
            ),
        ),
    )
    // S-057: C-l — recenter-top-bottom.
    bind(Chord(KeyCode.L, ctrl = true), Binding.Command("recenter"))
    // S-059 FR-3/§7 (T-315 ч.1): границы, mark, копия.
    bind(Chord(KeyCode.COMMA, alt = true, shift = true), Binding.Command("beginning-of-buffer"))
    bind(Chord(KeyCode.PERIOD, alt = true, shift = true), Binding.Command("end-of-buffer"))
    bind(Chord(KeyCode.SPACE, ctrl = true), Binding.Command("set-mark-command"))
    // C-2 = C-@ — аппаратная альтернатива C-SPC (S-059).
    bind(Chord(KeyCode.DIGIT2, ctrl = true), Binding.Command("set-mark-command"))
    bind(Chord(KeyCode.W, alt = true), Binding.Command("kill-ring-save"))
    // M-s повестке не принадлежал — гасим наследованный биндинг root.
    bind(Chord(KeyCode.S, alt = true), Binding.Absorb)
}

/**
 * IME-слой (T-328): легаси-псевдонимы безмодификаторных клавиатур — только
 * для коммитов IME (source != HARDWARE); аппаратный путь их не видит, как
 * и раньше. Unexpected Keyboard шлёт настоящие key-события с metaState
 * (спайк T-325), псевдонимы — для простых клавиатур.
 */
internal fun agendaImeKeymap(): Keymap =
    Keymaps.mode(KeyMode.AGENDA, parent = agendaKeymap()).apply {
        bind(Chord(KeyCode.SPACE), Binding.Command("ime-set-mark"))
        bind(Chord(KeyCode.W), Binding.Command("ime-kill-ring-save"))
        bind(Chord(KeyCode.G), Binding.Command("ime-keyboard-quit"))
    }
