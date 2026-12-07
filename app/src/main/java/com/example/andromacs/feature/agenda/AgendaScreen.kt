package com.example.andromacs.feature.agenda

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.utf16CodePoint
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.emacs.AgendaSource
import com.example.andromacs.core.emacs.EmacsAgendaSource
import com.example.andromacs.core.index.IndexStatus
import com.example.andromacs.core.index.IndexStatusStore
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
import com.example.andromacs.ui.navigation.RightDrawerHost
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.theme.AppMono
import com.example.andromacs.ui.keys.PageScroll
import com.example.andromacs.ui.keys.animateScrollPage
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.list.ListKey
import com.example.andromacs.ui.theme.LocalOrgFaces
import com.example.andromacs.ui.theme.OrgFaces
import com.example.andromacs.ui.theme.spanStyle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.IsoFields
import java.util.Locale
import kotlinx.coroutines.CancellationException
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
    val viewModel: AgendaViewModel = viewModel(
        key = "agenda",
        factory = AgendaViewModel.factory(
            repository = repository,
            emacsAgendaSource = emacsAgendaSource,
            indexStatusStore = indexStatusStore,
            mirrorStatusStore = mirrorStatusStore,
        ),
    )
    LaunchedEffect(Unit) {
        // T-247 (S-042 FR-3.1): the screen entry is the leading refresh trigger;
        // journal it with source=screen (subscription triggers log their own).
        AppLog.event("perf.agenda.refresh_trigger", attributes = mapOf("source" to "screen"))
        viewModel.refresh()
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
        // S-053 (T-289): курсор строки — в VM, экран только рисует/двигает.
        // FR-7 (ред. T-294): источник нажатия (`hardware`/`ime`) приходит из
        // экрана, иначе журнал врал бы `hardware` для экранной клавиатуры.
        onCursorMove = { delta, source -> viewModel.moveCursor(delta, source = source) },
        // S-059 FR-3/FR-4 (T-315): регион повестки — в VM (переживает refresh,
        // снимок с mark при смене вида снимается ниже).
        onSetMark = { viewModel.setMark() },
        onClearMark = { viewModel.clearMark() },
        regionText = { faces -> viewModel.regionText(faces) },
        regionRows = { state -> viewModel.regionRowsOf(state) },
        killRing = killRing,
        onTodoAtCursor = { source ->
            val entry = viewModel.cursorEntry()
            if (entry != null) {
                AppLog.event(
                    "ui.agenda.key",
                    attributes = mapOf(
                        "command" to AgendaKey.TODO.logName,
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
                // FR-3: без курсора `t` только ставит курсор на первую строку.
                viewModel.moveCursor(+1, source = source, command = AgendaKey.TODO.logName)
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
        // S-058 FR-5 (T-312): прыжок поиска — курсор прямо на строку.
        onCursorTo = { key -> viewModel.setCursor(key) },
        rowTexts = { faces -> viewModel.rowTexts(faces) },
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
     * S-053 FR-2: движение курсора на [delta] строк (+1 / -1). Второй аргумент —
     * источник нажатия для журнала FR-7 (`hardware` | `ime`): буква `n`/`p` с
     * экранной клавиатуры — не аппаратная клавиша, и журнал обязан это различать.
     */
    onCursorMove: (Int, String) -> Unit = { _, _ -> },
    /**
     * S-059 FR-3 (T-315): `C-SPC` ставит mark на строку под курсором; `C-g`
     * снимает. [regionText] собирает копию региона (M-w) из модели (faces —
     * палитра экрана); [regionRows] — диапазон строк для подсветки.
     */
    onSetMark: () -> Boolean = { false },
    onClearMark: () -> Unit = {},
    regionText: (OrgFaces) -> String? = { null },
    regionRows: (AgendaUiState) -> IntRange? = { null },
    /**
     * Сессионный kill-ring приложения (S-059 NFR-2, T-322): `M-w` кладёт
     * копию строк региона сюда (и в системный буфер). `null` (прямые
     * вызовы/тесты) — только системный буфер, как до T-322.
     */
    killRing: KillRing? = null,
    /**
     * S-053 FR-3: `org-todo` на строке под курсором (или постановка курсора).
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
    /** Ставит курсор на строку по ключу (прыжок поиска); `null` — через шаг. */
    onCursorTo: ((String) -> Unit)? = null,
    /** Отображаемый текст строк в порядке списка — корпус isearch. */
    rowTexts: (OrgFaces) -> List<String> = { emptyList() },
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
    val handleRowTap: (AgendaEntry, Boolean) -> Unit = { entry, focus ->
        val pending = pendingCommand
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
                    val kind = if (type == PlanningDate.Type.SCHEDULED) {
                        AgendaDateKind.SCHEDULED
                    } else {
                        AgendaDateKind.DEADLINE
                    }
                    // S-051 FR-3: the agenda row carries only the SELECTED
                    // planning date (deadline wins over scheduled), so the
                    // existing date of the requested type is read from the
                    // file when the row's selected kind is the other one.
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
                        // The row already carries this type, or a direct
                        // call/test without the file reader: keep the old
                        // entry fallback.
                        openPicker(selected)
                    } else {
                        planningScope.launch {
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
     * FR-11 (T-293): `RET`/Enter opens the row under the cursor exactly like a
     * short tap — same [handleRowTap] path, so the pending-row branch (S-051)
     * and the plain open cannot diverge from the finger. No cursor / no rows →
     * inert: nothing opens and nothing is journalled (S-053 §7/§9).
     */
    val openRowAtCursor: (String) -> Unit = open@{ source ->
        val key = state.cursorKey ?: return@open
        val entry = AgendaLayout.items(state)
            .filterIsInstance<AgendaLayoutItem.Row>()
            .firstOrNull { it.key == key }
            ?.entry ?: return@open
        AppLog.event(
            "ui.agenda.key",
            attributes = mapOf("command" to AgendaKey.OPEN.logName, "source" to source),
        )
        handleRowTap(entry, false)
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
                // S-051: heading commands wait for a row tap; file/buffer
                // commands run immediately as before.
                if (command.kind == MxCommand.Kind.HEADING) {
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
            },
        )
    }
    // S-053 (T-289): курсор строки. Список рендерится из AgendaLayout, курсор —
    // ключ строки в AgendaUiState (переживает refresh/смену вида/фильтры).
    // Ключи — только то, что меняет состав/порядок строк: движение курсора
    // (state.cursorKey) не пересобирает layout (NFR-2 S-053).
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
    val listState = rememberLazyListState()
    // S-058 FR-3 (T-311): страницы `C-v`/`M-v` — анимация прокрутки окна и
    // прижатие курсора к видимой строке; список/курсор читаются на момент
    // конца анимации, а не нажатия.
    val pageScope = rememberCoroutineScope()
    val currentLayoutItems by rememberUpdatedState(layoutItems)
    val currentCursorKey by rememberUpdatedState(state.cursorKey)
    // S-053 FR-9/FR-10 (ред. 2026-12-03): IME-поле невидимо — оно лишь держит
    // фокус и поднимает системную клавиатуру; введённая буква уходит в команду.
    // Ревизия 2026-12-03 (ночь): TextFieldState вместо value/onValueChange —
    // legacy-обёртка не сбрасывала внутреннее состояние при неизменном value
    // (всегда ""), и повторный коммит ТОГО ЖЕ символа не менял поле: onValueChange
    // не звался, нажатие терялось («один шаг и тишина» на Unexpected Keyboard).
    // Здесь буфер очищается ЯВНО в том же проходе, что и разбор команд.
    val imeState = rememberTextFieldState()
    val imeFocus = remember { FocusRequester() }
    // Держатель фокуса экрана для диспетчера «Назад» (см. LaunchedEffect ниже).
    val rootFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Слой клавиш инертен, пока открыт диалог/панель: буквы принадлежат им (FR-4).
    // D-4 (ревью S-053): на экране ошибки/загрузки списка нет — писать `t`
    // в невидимую строку нельзя (§7).
    // §7 (ревью S-053 D-4): нет строк — нет курсора и нет записи `t`.
    val listVisible = !state.loading && state.errorMessage == null &&
        !AgendaLayout.isEmpty(state)
    // S-058 FR-5 (T-312): открытая панель isearch владеет клавиатурой —
    // клавиши списка инертны, кроме C-s/C-r/C-g уровня экрана (FR-7).
    val keysBlocked = !listVisible ||
        mxSheetOpen || filterPanelOpen || planningTarget != null || fileDrawerOpen ||
        findPanelOpen
    // Авто-скролл — только вслед за ДВИЖЕНИЕМ курсора (f/b/t), а не при
    // входе/перезагрузке: иначе первая строка поднимается к верху и прячет
    // дневной/секционный заголовок (найдено Maestro 75: «Просрочено» уезжал
    // за край).
    // S-055: вид и неделя задают другое содержимое списка — после смены
    // вида/недели список начинается с первого дня окна (иначе прокрутка
    // «Списка» уносит заголовок дня «Дат» за экран). Движение курсора
    // внутри вида по-прежнему не трогает скролл.
    // Ключ предыдущего курсора — для проверки смежности ПО СТРОКАМ (T-307)
    // и признак «курсор уже был известен» (D-4 ревью S-053: без него
    // устаревший ключ мог совпасть с соседней строкой после «пустого»
    // состояния).
    var previousKey by remember { mutableStateOf<String?>(null) }
    // S-057 (T-308): позиция recenter-top-bottom и счётчик нажатий — каждое
    // `C-l` двигает строку к следующей позиции (центр → верх → низ → центр).
    var recenterPosition by remember { mutableStateOf(RecenterPosition.CENTER) }
    var recenterRequest by remember { mutableStateOf(0) }
    var lastViewKey by remember { mutableStateOf(state.viewMode to state.weekOffset) }
    LaunchedEffect(state.viewMode, state.weekOffset) {
        val key = state.viewMode to state.weekOffset
        if (key == lastViewKey) return@LaunchedEffect
        lastViewKey = key
        previousKey = null
        // S-057 FR-1: смена вида/недели — позиция recenter снова «центр».
        recenterPosition = RecenterPosition.CENTER
        runCatching { listState.scrollToItem(0) }
    }
    LaunchedEffect(state.cursorKey, layoutItems) {
        val key = state.cursorKey
        if (key == null) {
            // Списка нет (фильтр скрыл всё / ошибка / загрузка): забываем
            // строку, иначе при возврате списка устаревший ключ может
            // оказаться соседней строкой и запустить прокрутку — контракт
            // T-307 п.3 это запрещает (D-4 ревью S-053).
            previousKey = null
            return@LaunchedEffect
        }
        // Скроллим только когда курсор шагнул на соседнюю СТРОКУ (f/b/t).
        // Вход на экран, смена вида и фильтры меняют индекс скачком — тогда
        // список остаётся как был, заголовки дня/секции не уезжают за край.
        // Смежность считается по строкам, а не по индексу в списке элементов:
        // между строками «Дат» стоят часовые линии и `now` (S-055), и на таком
        // переходе индекс в LazyColumn прыгает на несколько — курсор уезжал за
        // экран (T-307). Решение — чистая функция, чтобы JVM-тест покрывал
        // именно автоскролл, а не только геометрию (D-1 ревью S-053).
        if (AgendaCursor.shouldScroll(layoutItems, previousKey, key)) {
            val index = AgendaCursor.itemIndexOf(layoutItems, key)
            listState.animateScrollToItem(index)
        }
        previousKey = key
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
        val key = state.cursorKey ?: return@LaunchedEffect
        val index = AgendaCursor.itemIndexOf(layoutItems, key)
        if (index < 0) return@LaunchedEffect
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
    // Пустой список/ошибка: держателя ввода нет — фокус берёт корень экрана,
    // чтобы системный «Назад» и аппаратные клавиши работали. Во время
    // перезагрузки (loading=true) фокус НЕ трогаем: иначе `t` → refresh
    // закрывал бы клавиатуру на каждом нажатии.
    val listSettledEmpty = !state.loading && state.errorMessage == null &&
        AgendaLayout.isEmpty(state)
    LaunchedEffect(listSettledEmpty) {
        // В режиме ввода фокус остаётся у держателя, даже если неделя пуста:
        // иначе после `f`/`b` на пустой неделе ввод терялся и листать было
        // нечем (dogfood 2026-12-03).
        if (listSettledEmpty && !imeRequested) runCatching { rootFocus.requestFocus() }
    }
    // Перезагрузка после сдвига недели (`f`/`b`) или правки (`t`) пересоздаёт
    // список и снимает фокус — возвращаем его держателю ввода, иначе
    // клавиатура закрывается и следующая буква теряется.
    LaunchedEffect(state.groups, state.viewMode, state.weekOffset, state.loading) {
        if (!imeRequested || dialogOpenNow || state.loading || findPanelOpen) {
            return@LaunchedEffect
        }
        runCatching { imeFocus.requestFocus() }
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
        // Окно получает фокус асинхронно после старта: первый show() до этого
        // молча теряется, поэтому просим несколько раз с короткой паузой.
        repeat(6) {
            if (dialogOpenNow || findPanelNow) return@LaunchedEffect
            runCatching { imeFocus.requestFocus() }
            keyboard?.show()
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
    LaunchedEffect(dialogOpen) {
        when {
            dialogOpen -> {
                keyboard?.hide()
                rootFocus.requestFocus()
            }
            // Ввод уже включался на этом экране и клавиатура не физическая.
            imeRequested && !hardwareKeyboard && !findPanelOpen -> {
                runCatching { imeFocus.requestFocus() }
                keyboard?.show()
            }
            // Панель isearch открыта: фокус остаётся у её поля (ревью D-5).
            findPanelOpen -> Unit
            // Аппаратная клавиатура или режим ввода не включался: экранную не
            // навязываем, фокус — корню, чтобы «Назад» доходил до диспетчера
            // (S-039 FR-C7).
            else -> if (imeRequested && !findPanelOpen) rootFocus.requestFocus()
        }
    }

    // --- S-059 FR-3/FR-4 (T-315): mark/region повестки ---------------------

    val clipboard = LocalClipboardManager.current
    // Палитра faces нужна для сборки текста региона (M-w) — снята в композиции.
    val regionFaces = LocalOrgFaces.current

    /** Журнал клавиши региона повестки (S-059 FR-9: `ui.agenda.key`). */
    fun journalListKey(key: ListKey, source: String) {
        AppLog.event(
            "ui.agenda.key",
            attributes = mapOf("command" to key.logName, "source" to source),
        )
    }

    /**
     * `C-SPC` повестки (S-059 FR-2): mark на строку под курсором. `true` —
     * список не пуст (регион поставлен); без строк — inert (S-059 §8).
     */
    fun setMarkCommand(source: String): Boolean {
        if (keysBlocked) return false
        if (!onSetMark()) return false
        journalListKey(ListKey.SET_MARK, source)
        return true
    }

    /**
     * `M-w` повестки (S-059 FR-4): копия строк региона в системный буфер
     * обмена + подсказка без mark. Текст берётся из модели ([regionText]),
     * не из Compose — строки за пределами viewport тоже попадают. После
     * копии mark снимается (Emacs `kill-ring-save`, T-321/OQ-054): point —
     * строка курсора, конец построчного региона, следующий `C-y`/команда
     * не действуют на «залипший» регион. Без региона — баннер
     * «Mark is not set», копии нет.
     */
    fun copyRegionCommand(source: String): Boolean {
        if (keysBlocked) return false
        val text = regionText(regionFaces)
        if (text == null) {
            noMarkBanner = true
            return false
        }
        clipboard.setText(AnnotatedString(text))
        // T-322 (OQ-053): копия идёт и в общий ring приложения — редактор
        // вставит её `C-y` (один kill-ring на сессию, как в Emacs).
        killRing?.push(text)
        // T-321 (OQ-054): kill-ring-save деактивирует mark — как редактор
        // (T-314) и просмотр версии (T-316).
        onClearMark()
        journalListKey(ListKey.COPY_REGION, source)
        return true
    }

    // --- S-058 FR-5 (T-312): isearch по строкам повестки ---------------------

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchMatches by remember { mutableStateOf<List<Int>>(emptyList()) }
    var searchIndex by remember { mutableIntStateOf(0) }
    // Строка курсора на момент открытия поиска — туда вернёт C-g.
    var searchStartKey by remember { mutableStateOf<String?>(null) }
    val searchFocus = remember { FocusRequester() }

    /** Журнал клавиши isearch (S-058 NFR: `ui.agenda.key`); запрос не логируется. */
    fun searchJournal(command: String, source: String) {
        AppLog.event(
            "ui.agenda.key",
            attributes = mapOf("command" to command, "source" to source),
        )
    }

    /** Курсор — прямо на строку [key]: прыжок поиска с прямой прокруткой (не правило T-307). */
    fun jumpToKey(key: String) {
        val items = currentLayoutItems
        if (AgendaCursor.indexOf(items, key) < 0) return
        // S-059 FR-2: переход поиска — как тап: снимает mark (ревью D-13),
        // иначе старый регион растягивался бы до матча.
        onClearMark()
        previousKey = key
        val direct = onCursorTo
        if (direct != null) {
            direct(key)
        } else {
            val from = AgendaCursor.indexOf(items, currentCursorKey).coerceAtLeast(0)
            val target = AgendaCursor.indexOf(items, key)
            onCursorMove(target - from, "ime")
        }
        pageScope.launch { listState.animateScrollToItem(AgendaCursor.itemIndexOf(items, key)) }
    }

    /** Новый запрос: матчи по отображаемому тексту строк; курсор — на первый. */
    fun runSearch(query: String) {
        searchQuery = query
        searchMatches = AgendaRowSearch.matchRows(rowTexts(regionFaces), query)
        searchIndex = 0
        searchMatches.firstOrNull()?.let { ordinal ->
            AgendaCursor.rowKeys(currentLayoutItems).getOrNull(ordinal)?.let { jumpToKey(it) }
        }
    }

    /**
     * Открыть панель isearch (`C-s`/`C-r` при закрытой панели; M-x
     * `isearch-forward` — через [pendingIsearch]). Стартовая строка
     * запоминается для отмены по `C-g`.
     */
    fun openIsearch(source: String, forward: Boolean = true): Boolean {
        if (dialogOpenNow) return false
        if (!listVisible) return false
        searchStartKey = currentCursorKey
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
        AgendaCursor.rowKeys(currentLayoutItems).getOrNull(searchMatches[searchIndex])
            ?.let { jumpToKey(it) }
        return true
    }

    /** `C-g` в поиске: закрыть панель, вернуть курсор на стартовую строку. */
    fun cancelIsearch(source: String): Boolean {
        val start = searchStartKey
        searchQuery = ""
        searchMatches = emptyList()
        onCloseFindPanel()
        start?.let { jumpToKey(it) }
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
    // закрытия — снова держателю ввода, если нет панели/диалога (паттерн T-292).
    LaunchedEffect(findPanelOpen) {
        if (findPanelOpen) {
            runCatching { searchFocus.requestFocus() }
            keyboard?.show()
        } else if (imeRequested && !hardwareKeyboard && !dialogOpenNow && listVisible) {
            runCatching { imeFocus.requestFocus() }
        }
    }

    /**
     * `C-g` повестки: при открытой панели isearch — отменить поиск (S-058
     * FR-5: закрыть панель, курсор — на стартовую строку, запрос очищен);
     * иначе снять регион (S-059 FR-2).
     */
    fun clearRegionCommand(source: String): Boolean {
        if (mxSheetOpen || filterPanelOpen || planningTarget != null || fileDrawerOpen) return false
        if (findPanelOpen) return cancelIsearch(source)
        if (keysBlocked) return false
        if (state.markKey == null) return false
        onClearMark()
        journalListKey(ListKey.KEYBOARD_QUIT, source)
        return true
    }

    /**
     * Страница повестки (S-058 FR-3, T-311; решение владельца P-003 §2.1(2)):
     * `C-v`/`M-v` — `scroll-up-command`/`scroll-down-command`: едет **окно** на
     * `visible − 2` строки ([PageScroll]), курсор остаётся на своей строке,
     * пока она видна; уехал за viewport — прижимается к крайней видимой строке
     * (`PageScroll.clampIndex`). С активным mark курсор при прижатии уходит
     * дальше — регион следует за ним (S-059 FR-3), как от любого движения.
     *
     * Прижатие идёт мимо автоскролла «следуй за курсором» (T-307): окно уже
     * прокручено, `previousKey` обновляется сразу — эффект не считает шаг
     * смежным и не делает вторую прокрутку.
     */
    fun pageCursor(down: Boolean, source: String): Boolean {
        if (keysBlocked) return false
        journalListKey(if (down) ListKey.PAGE_DOWN else ListKey.PAGE_UP, source)
        pageScope.launch {
            val itemsAtPress = currentLayoutItems
            listState.animateScrollPage(down) { info ->
                itemsAtPress.getOrNull(info.index) is AgendaLayoutItem.Row
            }
            // Список читается ПОСЛЕ анимации: за неё он мог перезагрузиться
            // (t → refresh → сразу C-v) — прижатие идёт по новым ординалам
            // (ревью D-12).
            val items = currentLayoutItems
            // Курсор и список — на момент конца анимации: за неё список мог
            // перезагрузиться (R-DISCIPLINE: не захватывать устаревшее).
            val cursorKey = currentCursorKey
            val cursorIndex = AgendaCursor.itemIndexOf(items, cursorKey)
            // Вверх курсор прижимается только к ЦЕЛИКОМ видимой строке (низ
            // окна может быть срезан, S-058 FR-3).
            val layout = listState.layoutInfo
            val visibleRows = PageScroll.visibleRowIndices(
                visible = layout.visibleItemsInfo.filter {
                    items.getOrNull(it.index) is AgendaLayoutItem.Row
                },
                viewportEndOffset = layout.viewportEndOffset,
                down = down,
            )
            val targetIndex = PageScroll.clampIndex(cursorIndex, visibleRows, down)
                ?: return@launch
            val targetKey = (items.getOrNull(targetIndex) as? AgendaLayoutItem.Row)
                ?.key ?: return@launch
            val delta = AgendaCursor.indexOf(items, targetKey) -
                AgendaCursor.indexOf(items, cursorKey)
            if (delta == 0) return@launch
            previousKey = targetKey
            onCursorMove(delta, source)
        }
        return true
    }

    /** `M-<`/`M->` повестки (S-059 §7): курсор к первой/последней строке. */
    fun edgeCursor(toEnd: Boolean, source: String): Boolean {
        if (keysBlocked) return false
        val delta = if (toEnd) Int.MAX_VALUE else -Int.MAX_VALUE
        onCursorMove(delta, source)
        journalListKey(if (toEnd) ListKey.END else ListKey.BEGINNING, source)
        return true
    }

    /**
     * Общий диспетчер [ListKey] списковых поверхностей (S-059 FR-3): строки,
     * страницы, границы, mark, копия, снятие. `true` — клавиша потреблена.
     */
    fun runListKey(key: ListKey, source: String): Boolean = when (key) {
        ListKey.NEXT -> { onCursorMove(+1, source); true }
        ListKey.PREVIOUS -> { onCursorMove(-1, source); true }
        ListKey.PAGE_DOWN -> pageCursor(down = true, source = source)
        ListKey.PAGE_UP -> pageCursor(down = false, source = source)
        ListKey.BEGINNING -> edgeCursor(toEnd = false, source = source)
        ListKey.END -> edgeCursor(toEnd = true, source = source)
        ListKey.SET_MARK -> setMarkCommand(source)
        ListKey.COPY_REGION -> copyRegionCommand(source)
        ListKey.KEYBOARD_QUIT -> clearRegionCommand(source)
    }

    // S-059 FR-3 (T-315): диапазон строк региона mark→cursor (row-ordinals),
    // один раз на состояние — подсветка использует его для каждой видимой строки.
    val regionRowRange = remember(state.markKey, state.cursorKey) {
        regionRows(state)
    }
    val regionRowOrdinals = remember(state.markKey, state.cursorKey) {
        regionRowRange?.let { range -> range.toSet() } ?: emptySet()
    }

    /**
     * Строка [key] (layout-ключ) входит в регион? Проверяется по ordinal-у
     * строки среди настоящих строк списка (заголовки/часы не считаются).
     */
    fun inRegion(key: String): Boolean {
        if (regionRowRange == null) return false
        val ordinal = AgendaCursor.indexOf(layoutItems, key)
        return ordinal >= 0 && ordinal in regionRowOrdinals
    }

    /**
     * FR-10: a letter typed on the software keyboard becomes a command and
     * never reaches the field. The sweep in [onValueChange] may deliver a few
     * characters at once, so every one is mapped independently.
     */
    fun runImeText(text: String) {
        for (char in text) {
            // Физическая позиция клавиши, а не символ раскладки: кириллица
            // ЙЦУКЕН на позициях f/b/n/p/t — те же команды (ревизия 2026-12-03).
            val command = AgendaKey.imeCommandChar(char)
            // FR-11 (T-293): Enter на экранной клавиатуре приходит как '\n'
            // (imeCommandChar нормализует '\r'). Это «то же, что тап», но, в
            // отличие от недели, требует строки под курсором — иначе инертен.
            // Неделю листаем и на пустой неделе (`f` → пусто → `b` должен
            // вернуть): блокируют только диалоги/панели. Строки и `t` требуют
            // видимого списка (§7).
            val weekCommand = command == 'f' || command == 'b'
            if (dialogOpenNow || (!weekCommand && keysBlocked)) continue
            // S-059 FR-3 (T-315): mark/копия/снятие приходят с экранной
            // клавиатуры как C-SPC/C-@/M-w/C-g (IME-коммит символа). `n`/`p`
            // остаются прежними (они уже двигают курсор) — страницы здесь
            // недостижимы (в IME нет модификаторов), их обрабатывает
            // аппаратный путь ниже.
            val listKey = ListKey.forChar(char, ctrl = false, alt = false)
            when {
                command == '@' || command == ' ' -> {
                    setMarkCommand("ime")
                    continue
                }
                command == 'w' && state.markKey != null -> {
                    copyRegionCommand("ime")
                    continue
                }
                command == 'g' && state.markKey != null -> {
                    clearRegionCommand("ime")
                    continue
                }
            }
            if (listKey == ListKey.NEXT) {
                onCursorMove(+1, "ime")
                continue
            }
            if (listKey == ListKey.PREVIOUS) {
                onCursorMove(-1, "ime")
                continue
            }
            when (command) {
                // org-agenda: f/b — период (неделя), n/p — строки.
                'f' -> onNextWeek()
                'b' -> onPrevWeek()
                // FR-7 (ред. T-294): источник — `ime`, иначе журнал врал бы
                // `hardware` для буквы с экранной клавиатуры.
                'n' -> onCursorMove(+1, "ime")
                'p' -> onCursorMove(-1, "ime")
                // S-051: pending-row ждёт тап по строке — `t` не пишет.
                't' -> if (pendingCommand == null) onTodoAtCursor("ime")
                // FR-11: RET/Enter — открыть строку как коротким тапом.
                '\n' -> openRowAtCursor("ime")
                // Any other character is ignored: the field is not a text input
                // (не-цель S-053), and the hidden buffer must stay empty.
                else -> Unit
            }
        }
    }
    // Разбор коммитов IME: буфер очищается ДО исполнения команд — следующий
    // коммит того же символа снова меняет состояние и снова разбирается.
    // rememberUpdatedState: коллектор живёт в одном LaunchedEffect, а команды
    // читают свежие keysBlocked/pendingCommand каждой рекомпозиции (R-DISCIPLINE).
    val imeHandler by rememberUpdatedState({ text: String -> runImeText(text) })
    LaunchedEffect(imeState) {
        snapshotFlow { imeState.text.toString() }.collect { text ->
            if (text.isEmpty()) return@collect
            imeState.edit { replace(0, length, "") }
            imeHandler(text)
        }
    }
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("agenda-keyboard-root")
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else {
                    val ctrlDown = event.isCtrlPressed
                    val altDown = event.isAltPressed || event.isMetaPressed
                    // S-059 FR-3 (T-315): mark/копия/страницы/границы — общий
                    // ListKey. Голые `n`/`p` остаются за AgendaKey (те же
                    // строки, но с прежним журналом и семантикой).
                    val listKey = ListKey.forHardwareKey(
                        key = event.key,
                        shift = event.isShiftPressed,
                        ctrl = ctrlDown,
                        alt = altDown,
                    )
                    if (listKey != null && listKey != ListKey.NEXT &&
                        listKey != ListKey.PREVIOUS && !dialogOpenNow &&
                        // Панель isearch: из ListKey работает только C-g (отмена).
                        (listKey == ListKey.KEYBOARD_QUIT || !findPanelOpen)
                    ) {
                        return@onPreviewKeyEvent runListKey(listKey, "hardware")
                    }
                    // S-058 FR-5 (T-312): C-s/C-r — isearch по строкам. Корень
                    // слушает путь фокуса: клавиши доходят и при фокусе в поле
                    // панели (повтор — следующий/предыдущий матч).
                    val lowerChar = event.utf16CodePoint.toChar().lowercaseChar()
                    if (ctrlDown && !dialogOpenNow && (event.key == Key.S || lowerChar == 's')) {
                        return@onPreviewKeyEvent isearch(forward = true, source = "hardware")
                    }
                    if (ctrlDown && !dialogOpenNow && (event.key == Key.R || lowerChar == 'r')) {
                        return@onPreviewKeyEvent isearch(forward = false, source = "hardware")
                    }
                    // S-058 FR-4 (T-310): Alt+x — та же палитра, что FAB.
                    if (altDown && (event.key == Key.X || event.utf16CodePoint.toChar() == 'x')) {
                        if (panelOrDialogNow) return@onPreviewKeyEvent false
                        mxSheetOpen = true
                        AppLog.event(
                            "ui.mx.open",
                            attributes = mapOf("screen" to "agenda", "source" to "hardware"),
                        )
                        return@onPreviewKeyEvent true
                    }
                    val key = AgendaKey.forHardwareKey(
                        key = event.key,
                        ctrl = ctrlDown,
                        alt = altDown,
                    ) ?: return@onPreviewKeyEvent false
                    when {
                        // FR-4: диалоги/панель владеют клавиатурой, но неделю
                        // можно листать и на пустой неделе (иначе `f`/`b`
                        // заводят в тупик: список пуст — все клавиши инертны).
                        key == AgendaKey.NEXT_WEEK && !panelOrDialogNow -> {
                            onNextWeek()
                            true
                        }
                        key == AgendaKey.PREVIOUS_WEEK && !panelOrDialogNow -> {
                            onPrevWeek()
                            true
                        }
                        keysBlocked -> false
                        // S-053 FR-2 (ред. 2026-12-03): в org-agenda `f`/`b` —
                        // это later/earlier, т.е. листание ПЕРИОДА (недели), а
                        // строки двигают `n`/`p`.
                        key == AgendaKey.NEXT_WEEK -> { onNextWeek(); true }
                        key == AgendaKey.PREVIOUS_WEEK -> { onPrevWeek(); true }
                        // S-051: pending-row ждёт тап по строке — курсор двигаем,
                        // `t` не пишет (иначе двойная запись без подтверждения).
                        key == AgendaKey.NEXT_ROW -> { onCursorMove(+1, "hardware"); true }
                        key == AgendaKey.PREVIOUS_ROW -> { onCursorMove(-1, "hardware"); true }
                        key == AgendaKey.TODO && pendingCommand == null -> {
                            onTodoAtCursor("hardware")
                            true
                        }
                        // FR-11 (T-293): Enter — открыть строку под курсором,
                        // как короткий тап (`focus = false`). Без курсора —
                        // ключ всё равно потребляем: не отдаём Enter системе,
                        // когда повестка активна и список виден.
                        key == AgendaKey.OPEN -> { openRowAtCursor("hardware"); true }
                        // S-057 (T-308): `C-l` — recenter-top-bottom.
                        key == AgendaKey.RECENTER -> {
                            AppLog.event(
                                "ui.agenda.key",
                                attributes = mapOf(
                                    "command" to AgendaKey.RECENTER.logName,
                                    "source" to "hardware",
                                ),
                            )
                            recenterRequest += 1
                            true
                        }
                        else -> false
                    }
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
                                keyboard?.hide()
                                rootFocus.requestFocus()
                                onOpenDrawer?.invoke()
                            }
                        } else if (totalDrag < -swipeThresholdPx && !filterPanelOpen) {
                            // Панель закрыта + влево → правая панель фильтров.
                            keyboard?.hide()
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
                // S-053 FR-9/FR-10: невидимое поле — держатель фокуса ввода.
                // Размер 0: не занимает место и не рисуется; textAlign/цвет не
                // важны. Коммиты разбирает коллектор imeState и очищает буфер.
                BasicTextField(
                    state = imeState,
                    modifier = Modifier
                        .size(1.dp)
                        .focusRequester(imeFocus)
                        .testTag("agenda-ime-field"),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        // FR-11 (T-293): ImeAction остаётся None (проверенный
                        // путь T-289/T-292: он не перехватывает буквы), Enter
                        // экранной клавиатуры приходит в buffer как '\n' и
                        // разбирается как `ret`; коллектор imeState очищает
                        // буфер, поэтому строка не накапливается.
                        imeAction = ImeAction.None,
                        autoCorrectEnabled = false,
                    ),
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
                            // S-053 FR-1 (T-289): ОДИН список — AgendaLayout.items.
                            // Порядок (дни, секции, время, свёрнутые разделы)
                            // строится чистой функцией; по этому же списку ходит
                            // курсор, поэтому рендер и навигация не расходятся.
                            val items = AgendaLayout.items(state)
                            items(items = items, key = { item -> item.key }) { item ->
                                when (item) {
                                    is AgendaLayoutItem.DayHeader ->
                                        AgendaDayHeader(
                                            date = item.date,
                                            withWeek = item.withWeek,
                                            isToday = item.isToday,
                                            weekView = state.viewMode == AgendaViewMode.DATES,
                                        )

                                    is AgendaLayoutItem.SectionHeader ->
                                        AgendaSectionHeader(
                                            section = item.section,
                                            count = item.count,
                                            collapsed = item.collapsed,
                                            onToggle = { onToggleSection(item.section) },
                                        )

                                    // S-055 FR-G1/G2: time-grid and `now` lines of
                                    // the week view — structural text, no gestures,
                                    // no cursor (FR-G4).
                                    is AgendaLayoutItem.GridHour -> AgendaWeekLine(
                                        text = item.text,
                                        face = OrgFace.TIME_GRID,
                                        testTag = "agenda-grid-${item.key}",
                                    )

                                    is AgendaLayoutItem.NowLine -> AgendaWeekLine(
                                        text = item.text,
                                        face = OrgFace.AGENDA_CURRENT_TIME,
                                        testTag = "agenda-now",
                                    )

                                    is AgendaLayoutItem.Row -> if (state.viewMode == AgendaViewMode.DATES) {
                                        AgendaWeekRow(
                                            entry = item.entry,
                                            categoryWidth = item.categoryWidth,
                                            timeCell = item.timeCell,
                                            leader = item.leader,
                                            leaderFace = item.leaderFace,
                                            cursored = item.key == state.cursorKey,
                                            inRegion = inRegion(item.key),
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
                                            cursored = item.key == state.cursorKey,
                                            inRegion = inRegion(item.key),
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
                    // S-059 FR-3 (T-315): modeline региона — «Mark · регион N»
                    // при активном mark (строки), как в редакторе.
                    if (state.markKey != null && regionRowRange != null) {
                        Text(
                            text = stringResource(
                                R.string.agenda_mark_region,
                                regionRowRange.last - regionRowRange.first + 1,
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
        // поэтому ENGINE_REQUIRED/UNAVAILABLE/STALE/FAILED видны здесь —
        // error-сегмент строки состояния (строки agenda_query_*).
        state.queryProblem?.let { problem ->
            Text(
                text = stringResource(
                    when (problem) {
                        AgendaQueryProblem.ENGINE_REQUIRED ->
                            R.string.agenda_query_engine_required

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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("agenda-section-${section.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (collapsed) "▸" else "▾",
            fontFamily = FontFamily.Default,
            modifier = Modifier
                .width(18.dp)
                .semantics { contentDescription = foldDescription }
                .testTag("agenda-section-toggle-${section.name.lowercase()}"),
            style = MaterialTheme.typography.titleSmall.compactLineHeight(),
            color = color,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "$title ($count)",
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
) {
    val structure = LocalOrgFaces.current.spanStyle(OrgFace.AGENDA_STRUCTURE)
    val text = if (weekView) {
        AgendaDays.weekHeader(date, Locale.getDefault(), withWeek)
    } else {
        AgendaDays.header(date, Locale.getDefault())
    }
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall
            .copy(fontFamily = if (weekView) AppMono else null)
            .compactLineHeight(),
        color = structure.color,
        fontWeight = structure.fontWeight,
        fontStyle = if (isToday) FontStyle.Italic else null,
        // The week header is one monospace line (Emacs); the WEEK/LIST header
        // keeps its previous wrapping behaviour (S-055 review D-6).
        maxLines = if (weekView) 1 else Int.MAX_VALUE,
        overflow = if (weekView) TextOverflow.Ellipsis else TextOverflow.Clip,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 2.dp)
            .testTag("agenda-day-$date"),
    )
}

/**
 * Week-view line of the «Даты» agenda (S-055 FR-G1/G2/FR-R5): a time-grid
 * hour or the `now` line. One monospace [Text], no gestures and no
 * `agenda-row-*` tag — the cursor never lands on it (FR-G4). `hideFromAccessibility`
 * is deliberately NOT used: Maestro asserts these lines by text.
 */
@Composable
private fun AgendaWeekLine(text: String, face: OrgFace, testTag: String) {
    val style = LocalOrgFaces.current.spanStyle(face)
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono)
            .compactLineHeight(),
        color = style.color,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.dp)
            .testTag(testTag),
    )
}

/**
 * Gesture/journal/menu shell shared by every agenda row (S-032, S-043 FR-7,
 * S-053): the `agenda-row-*` tag, the cursor background, the short tap (open
 * without narrowing), the long tap (menu) and the three journal events. The
 * caller supplies only the row [content] — the «Даты» week line or the
 * WEEK/LIST line — so the two views cannot drift apart (S-055 review D-5).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgendaRowShell(
    entry: AgendaEntry,
    cursored: Boolean,
    onOpen: (focus: Boolean) -> Unit,
    onRefile: (() -> Unit)?,
    onProperties: (() -> Unit)?,
    /** S-059 FR-3 (T-315): строка внутри активного региона — фон региона. */
    inRegion: Boolean = false,
    content: @Composable () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    when {
                        // Курсор поверх региона — та же primaryContainer (Emacs
                        // hl-line побеждает region-подсветку, но обе читаемы).
                        cursored -> MaterialTheme.colorScheme.primaryContainer
                        inRegion -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else -> Color.Transparent
                    },
                )
                .testTag("agenda-row-${entry.filePath}-${entry.startLine}")
                .semantics {
                    selected = cursored
                    if (inRegion) contentDescription = "region"
                }
                .combinedClickable(
                    onClick = {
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
 * Week-view row of the «Даты» agenda (S-055 FR-R1…R5): one monospace line in
 * the `org-agenda` column order — `category:`, the 12-column time cell, the
 * Emacs leader (`Scheduled: ` / `Sched.306x: `), keyword, title and the bold
 * tags tail. The text itself is built by the pure [AgendaWeekText.row]; this
 * composable only resolves the palette and memoizes it.
 *
 * Gestures and tags are exactly those of [AgendaRow] (S-032/S-043 FR-7):
 * short tap opens the file without narrowing, long tap gives the menu.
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
    cursored: Boolean = false,
    /** S-059 FR-3 (T-315): строка внутри активного региона. */
    inRegion: Boolean = false,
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
    AgendaRowShell(
        entry = entry,
        cursored = cursored,
        inRegion = inRegion,
        onOpen = onOpen,
        onRefile = onRefile,
        onProperties = onProperties,
    ) {
        Text(
            text = rowText,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono)
                .compactLineHeight(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Emacs-like row of the agenda (S-031 FR-C2/C3, T-173): one monospace line —
 * `category: TODO title  Sched. 3x: <2026-11-12 Thu>` — plus the bold tags
 * tail. The `agenda-row-*` tag is unchanged (S-032, T-165).
 *
 * Жесты (S-043 FR-7, T-249 — инверсия S-032): короткий тап открывает файл
 * БЕЗ сужения (скролл к строке заголовка), долгий тап даёт меню («Открыть
 * с фокусом», refile, properties). Пункт «Открыть» убран — покрыт тапом.
 *
 * В дневных группах TODAY/THIS_WEEK строка начинается с колонки времени
 * (S-039 FR-D): [timeText] (`H:MM`/`H:MM-H:MM`), выровненный вправо пробелами
 * до [timeColumnChars] — ширины самой длинной формы в группе (monospace).
 * Untimed-строки получают пустую колонку той же ширины; [timeColumnChars] = 0
 * — колонки нет. Колонка — часть единой зоны `combinedClickable` (FR-D5).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgendaRow(
    entry: AgendaEntry,
    /** Reference date of the overdue tag (S-031 FR-D1). */
    today: LocalDate,
    /** `focus = false` — короткий тап (скролл к строке); `true` — с сужением (S-043 FR-7). */
    onOpen: (focus: Boolean) -> Unit,
    onRefile: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
    /** Время строки (`H:MM`/диапазон); пусто для untimed (S-039 FR-D1). */
    timeText: String = "",
    /** Ширина колонки времени в символах; 0 — колонка не рендерится. */
    timeColumnChars: Int = 0,
    /** S-053 FR-5: строка под курсором повестки (hl-line-подобная подсветка). */
    cursored: Boolean = false,
    /** S-059 FR-3 (T-315): строка внутри активного региона. */
    inRegion: Boolean = false,
) {
    val faces = LocalOrgFaces.current
    // S-030 NFR-4: the annotated text is memoized per entry/palette. The
    // done style comes from entry.isDone (per-file, T-232) — part of entry.
    val rowText = remember(entry, today, faces) {
        AgendaRowText.row(entry, today, faces)
    }
    val tagsText = remember(entry.tags, faces) { AgendaRowText.tags(entry.tags, faces) }
    AgendaRowShell(
        entry = entry,
        cursored = cursored,
        inRegion = inRegion,
        onOpen = onOpen,
        onRefile = onRefile,
        onProperties = onProperties,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (timeColumnChars > 0) {
                // Monospace + padStart = выравнивание вправо, как Emacs
                // `%2d:%02d` (S-039 FR-D1). Пустая колонка untimed-строки —
                // пробелы той же ширины, невидимые для accessibility/тестов.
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
                text = rowText,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono)
                    .compactLineHeight(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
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
