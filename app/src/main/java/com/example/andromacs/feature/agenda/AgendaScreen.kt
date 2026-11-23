package com.example.andromacs.feature.agenda

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.emacs.AgendaSource
import com.example.andromacs.core.emacs.EmacsAgendaSource
import com.example.andromacs.core.index.IndexStatus
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.parser.AgendaDays
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaMode
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.core.parser.AgendaSectionData
import com.example.andromacs.core.parser.AgendaTimeOrder
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.feature.mx.MxCommand
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.mx.MxFab
import com.example.andromacs.feature.mx.MxPaletteSheet
import com.example.andromacs.ui.navigation.RightDrawerHost
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.theme.AppMono
import com.example.andromacs.ui.theme.LocalOrgFaces
import com.example.andromacs.ui.theme.spanStyle
import java.time.LocalDate
import java.time.temporal.IsoFields
import java.util.Locale

/** Agenda route (S-007, T-039; S-022 — повестка как домашний экран). */
@Composable
fun AgendaRoute(
    repository: AgendaRepository,
    indexStatusStore: IndexStatusStore,
    mirrorStatusStore: MirrorStatusStore,
    /**
     * `null` → повестка домашний экран (S-022): кнопки «Назад» нет, а
     * системная «Назад» выходит из приложения.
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
    emacsAgendaSource: EmacsAgendaSource? = null,
    /** Открыта ли правая панель фильтров (S-039 FR-C5; hoisted в AppRoot). */
    filterPanelOpen: Boolean = false,
    onOpenFilterPanel: () -> Unit = {},
    onCloseFilterPanel: () -> Unit = {},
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

    // Системная «Назад» — единственный диспетчер в корне (S-026 FR-3):
    // повестка сообщает об активном запросе/фильтре и отменяет его сама
    // (S-039 FR-C7, T-224): сначала запрос, следующим «Назад» — фильтр,
    // чистая повестка — выход (S-022). Ключи queryActive/filter.isActive
    // ресинхронизируют guard после смены состояния и при возврате на
    // повестку (ViewModel activity-scoped, фильтры переживают навигацию).
    // requestBack читает state через делегат — всегда актуальное значение.
    val agendaGuard = backGuard ?: remember { ScreenBackGuard() }
    LaunchedEffect(state.queryActive, state.filter.isActive) {
        agendaGuard.active = state.queryActive || state.filter.isActive
        agendaGuard.requestBack = {
            if (state.queryActive) viewModel.clearQuery() else viewModel.clearFilters()
        }
    }

    // Системная «Назад» обрабатывается единственным диспетчером в корне
    // (S-026 FR-3): повестка отдаёт действие верхней кнопки и undo-контекст
    // (guard выше).
    AgendaScreen(
        state = state,
        indexStatus = indexStatus,
        onBack = onBack,
        onModeChanged = viewModel::setMode,
        onRetry = viewModel::retry,
        onOpen = onOpen,
        onRefile = onRefile,
        onProperties = onProperties,
        onOpenDrawer = onOpenDrawer,
        onOpenHelp = onOpenHelp,
        onOpenCapture = onOpenCapture,
        onSwitchToBuffer = onSwitchToBuffer,
        onToggleTodoKeyword = viewModel::toggleTodoKeyword,
        onToggleTag = viewModel::toggleTag,
        onToggleSection = viewModel::toggleSection,
        onClearFilters = viewModel::clearFilters,
        onRunQuery = viewModel::runQuery,
        onClearQuery = viewModel::clearQuery,
        filterPanelOpen = filterPanelOpen,
        onOpenFilterPanel = onOpenFilterPanel,
        onCloseFilterPanel = onCloseFilterPanel,
        modifier = modifier,
    )
}

/**
 * Полноэкранная повестка (S-039 FR-B, T-219): тонкая monospace-шапка →
 * список на всё оставшееся пространство → тонкая строка состояния внизу
 * (modeline-стиль). Управляющие контролы (режимы, org-запрос, TODO-фильтры)
 * живут в правой выдвижной панели ([AgendaFilterPanel] + [RightDrawerHost]).
 */
@Composable
fun AgendaScreen(
    state: AgendaUiState,
    indexStatus: IndexStatus = IndexStatus(),
    /** `null` → домашний экран: кнопки «Назад» в шапке нет (S-022). */
    onBack: (() -> Unit)? = null,
    onModeChanged: (AgendaMode) -> Unit = {},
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
    onToggleTodoKeyword: (String) -> Unit = {},
    onToggleTag: (String) -> Unit = {},
    /** Свернуть/развернуть раздел повестки (S-023). */
    onToggleSection: (AgendaSection) -> Unit = {},
    onClearFilters: () -> Unit = {},
    onRunQuery: (String) -> Unit = {},
    onClearQuery: () -> Unit = {},
    /** Открыта ли правая панель фильтров (S-039 FR-C5; hoisted в AppRoot). */
    filterPanelOpen: Boolean = false,
    onOpenFilterPanel: () -> Unit = {},
    onCloseFilterPanel: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var queryText by rememberSaveable { mutableStateOf(state.query) }
    LaunchedEffect(state.query) {
        if (state.query != queryText) queryText = state.query
    }
    // S-038 FR-G2 (ред. M47, T-227): палитра M-x на повестке — только применимые
    // команды (org-capture). rememberSaveable: поворот экрана сохраняет sheet.
    var mxSheetOpen by rememberSaveable { mutableStateOf(false) }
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
    // Палитра M-x (S-038 FR-G2; ред. M54, T-240): состав — чистая функция
    // реестра (3 команды при живых колбэках: list-buffers, org-capture,
    // switch-to-buffer; occur/kill-buffer скрыты — нет текущего буфера,
    // OQ-S041-7). Выполнение — typed-навигация через колбэки роута, журнал
    // target=file (capture) / buffer (команды буферов, S-041 FR-M2).
    // Запрос палитры не логируется (приватность, §9).
    if (mxSheetOpen) {
        MxPaletteSheet(
            commands = MxCommands.forAgenda(
                captureAvailable = onOpenCapture != null,
                listBuffersAvailable = onOpenDrawer != null,
                switchBufferAvailable = onSwitchToBuffer != null,
            ),
            onDismiss = { mxSheetOpen = false },
            onCommand = { command ->
                mxSheetOpen = false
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
                    else -> onOpenCapture?.invoke()
                }
            },
        )
    }
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(filterPanelOpen) {
                var totalDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onDragCancel = { totalDrag = 0f },
                    onDragEnd = {
                        if (totalDrag > swipeThresholdPx) {
                            // Панель открыта + вправо → закрыть панель;
                            // панель закрыта + вправо → левый файловый drawer.
                            if (filterPanelOpen) onCloseFilterPanel() else onOpenDrawer?.invoke()
                        } else if (totalDrag < -swipeThresholdPx && !filterPanelOpen) {
                            // Панель закрыта + влево → правая панель фильтров.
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
            Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
                AgendaHeader(
                    state = state,
                    onBack = onBack,
                    filterPanelActive = state.filter.isActive || state.queryActive,
                    onToggleFilterPanel = {
                        if (filterPanelOpen) onCloseFilterPanel() else onOpenFilterPanel()
                    },
                    onOpenHelp = onOpenHelp,
                    onOpenDrawer = onOpenDrawer,
                )
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        state.loading && state.sections.isEmpty() -> {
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

                        state.sections.isEmpty() -> AgendaEmpty()

                        else -> LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("agenda-list"),
                            contentPadding = PaddingValues(vertical = 8.dp),
                        ) {
                            for (section in state.sections) {
                                val collapsed = section.section in state.collapsedSections
                                item(key = "section-${section.section}") {
                                    AgendaSectionHeader(
                                        section = section,
                                        collapsed = collapsed,
                                        onToggle = { onToggleSection(section.section) },
                                    )
                                }
                                // Свёрнутый раздел показывает только заголовок со
                                // счётчиком (S-023) — дневные заголовки тоже скрыты.
                                if (!collapsed) {
                                    // S-039 FR-A3/FR-D: порядок времени и колонка
                                    // времени — только в дневных группах TODAY и
                                    // THIS_WEEK; OVERDUE/NO_DATE — как раньше.
                                    val timedSection = section.section == AgendaSection.TODAY ||
                                        section.section == AgendaSection.THIS_WEEK
                                    // S-031 FR-C1: дни внутри секции, NO_DATE — без
                                    // заголовков (AgendaDays.group).
                                    for (day in AgendaDays.group(section.entries)) {
                                        val entries = if (timedSection) {
                                            AgendaTimeOrder.orderDay(day.entries)
                                        } else {
                                            day.entries
                                        }
                                        val timeColumnChars = if (timedSection) {
                                            entries.maxOfOrNull { timeTextOf(it).length } ?: 0
                                        } else {
                                            0
                                        }
                                        val date = day.date
                                        if (date != null) {
                                            item(key = "day-${section.section}-$date") {
                                                AgendaDayHeader(date = date)
                                            }
                                        }
                                        items(
                                            items = entries,
                                            key = { entry -> "${entry.filePath}:${entry.startLine}" },
                                        ) { entry ->
                                            AgendaRow(
                                                entry = entry,
                                                today = state.today,
                                                timeText = timeTextOf(entry),
                                                timeColumnChars = timeColumnChars,
                                                onOpen = { focus ->
                                                    onOpen(entry.filePath, entry.startLine, focus)
                                                },
                                                onRefile = { onRefile(entry.filePath, entry.startLine) },
                                                onProperties = {
                                                    onProperties(entry.filePath, entry.startLine)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // S-038 FR-G2 (ред. 2026-11-20, T-230): FAB — overlay в правом
                    // нижнем углу области контента, НАД modeline (modeline не
                    // перекрывает); видна во всех состояниях (loading/empty/error/list).
                    MxFab(
                        testTag = "agenda-mx-fab",
                        onOpen = {
                            mxSheetOpen = true
                            AppLog.event("ui.mx.open", attributes = mapOf("screen" to "agenda"))
                        },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                    )
                }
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
                onModeChanged = onModeChanged,
                // FR-C3 (T-224): запуск запроса закрывает панель — результат
                // или проблема видны сразу (modeline). Панель-компонент
                // остаётся dumb: закрытие — здесь, не в AgendaFilterPanel.
                onRunQuery = {
                    onRunQuery(it)
                    onCloseFilterPanel()
                },
                onClearQuery = onClearQuery,
                onToggleTodoKeyword = onToggleTodoKeyword,
                onClearFilters = onClearFilters,
                onOpenHelp = onOpenHelp,
                onClose = onCloseFilterPanel,
            )
        }
    }
}

/**
 * Тонкая шапка повестки (S-039 FR-B2): monospace-заголовок режима слева и
 * текстовые глифы-кнопки справа — панель фильтров («/»), справка («?»),
 * файловый drawer («☰»). При [onBack] != null слева добавляется «Назад».
 * Маркер-точка на кнопке фильтров — активный фильтр или запрос.
 */
@Composable
private fun AgendaHeader(
    state: AgendaUiState,
    onBack: (() -> Unit)?,
    filterPanelActive: Boolean,
    onToggleFilterPanel: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenDrawer: (() -> Unit)?,
) {
    val drawerLabel = stringResource(R.string.drawer_open)
    val helpLabel = stringResource(R.string.agenda_help_label)
    val filterLabel = stringResource(R.string.agenda_filter_panel_label)
    val filterActiveLabel = stringResource(R.string.agenda_filter_panel_active)
    val title = when (state.mode) {
        AgendaMode.TODAY -> AgendaDays.header(state.today, Locale.getDefault())
        AgendaMode.WEEK -> stringResource(
            R.string.agenda_week_header,
            state.today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
        )

        AgendaMode.NO_DATE -> stringResource(R.string.agenda_list_title)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.testTag("agenda-back"),
            ) {
                Text(stringResource(R.string.agenda_back))
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = AppMono),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        )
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
        IconButton(
            onClick = onOpenHelp,
            modifier = Modifier
                .testTag("agenda-help-button")
                .semantics { contentDescription = helpLabel },
        ) {
            Text("?")
        }
        onOpenDrawer?.let { open ->
            IconButton(
                onClick = open,
                modifier = Modifier
                    .testTag("drawer-open")
                    .semantics { contentDescription = drawerLabel },
            ) {
                Text("☰")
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
 * Колонка времени строки (S-039 FR-D1): `H:MM` (час без ведущего нуля),
 * при диапазоне — `H:MM-H:MM`; пустая строка для untimed-записи.
 */
private fun timeTextOf(entry: AgendaEntry): String {
    val start = entry.startTime ?: return ""
    val text = start.hour.toString() + ":" + start.minute.toString().padStart(2, '0')
    val end = entry.endTime ?: return text
    return text + "-" + end.hour.toString() + ":" + end.minute.toString().padStart(2, '0')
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
    section: AgendaSectionData,
    collapsed: Boolean,
    onToggle: () -> Unit,
) {
    val color = when (section.section) {
        AgendaSection.OVERDUE -> MaterialTheme.colorScheme.error
        AgendaSection.TODAY -> MaterialTheme.colorScheme.primary
        AgendaSection.THIS_WEEK -> MaterialTheme.colorScheme.secondary
        AgendaSection.NO_DATE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val title = sectionTitle(section.section)
    val foldDescription = stringResource(
        if (collapsed) R.string.agenda_expand_section else R.string.agenda_collapse_section,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("agenda-section-${section.section.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (collapsed) "▸" else "▾",
            modifier = Modifier
                .width(18.dp)
                .semantics { contentDescription = foldDescription }
                .testTag("agenda-section-toggle-${section.section.name.lowercase()}"),
            style = MaterialTheme.typography.titleSmall,
            color = color,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "$title (${section.count})",
            style = MaterialTheme.typography.titleSmall,
            color = color,
        )
    }
}

/**
 * Day header inside a section (S-031 FR-C1): «Воскресенье, 15 ноября 2026 W46»
 * from [AgendaDays.header]; painted with the `AGENDA_STRUCTURE` face (bold,
 * `titleSmall`). Hidden together with the rows when the section is collapsed
 * (S-023).
 */
@Composable
private fun AgendaDayHeader(date: LocalDate) {
    val structure = LocalOrgFaces.current.spanStyle(OrgFace.AGENDA_STRUCTURE)
    Text(
        text = AgendaDays.header(date, Locale.getDefault()),
        style = MaterialTheme.typography.titleSmall,
        color = structure.color,
        fontWeight = structure.fontWeight,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)
            .testTag("agenda-day-$date"),
    )
}

/**
 * Emacs-like row of the agenda (S-031 FR-C2/C3, T-173): one monospace line —
 * `category: TODO title  Sched. 3x: <2026-11-12 Thu>` — plus the bold tags
 * tail. Gestures and the `agenda-row-*` tag are unchanged (S-032, T-165).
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
    /** `focus = false` — «Открыть» (скролл к строке); `true` — с сужением (S-032 FR-D1). */
    onOpen: (focus: Boolean) -> Unit,
    onRefile: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
    /** Время строки (`H:MM`/диапазон); пусто для untimed (S-039 FR-D1). */
    timeText: String = "",
    /** Ширина колонки времени в символах; 0 — колонка не рендерится. */
    timeColumnChars: Int = 0,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val faces = LocalOrgFaces.current
    // S-030 NFR-4: the annotated text is memoized per entry/palette. The
    // done style comes from entry.isDone (per-file, T-232) — part of entry.
    val rowText = remember(entry, today, faces) {
        AgendaRowText.row(entry, today, faces)
    }
    val tagsText = remember(entry.tags, faces) { AgendaRowText.tags(entry.tags, faces) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("agenda-row-${entry.filePath}-${entry.startLine}")
                .combinedClickable(
                    onClick = { menuOpen = true },
                    // Долгий тап — единое движение с outline: сразу открыть
                    // файл с сужением на задаче (S-032 FR-D1).
                    onLongClick = {
                        AppLog.event(
                            "ui.agenda.row.long_press",
                            attributes = mapOf(
                                "file" to entry.filePath,
                                "line" to entry.startLine.toString(),
                                "gesture" to "long_press",
                                "action" to "focus",
                            ),
                        )
                        onOpen(true)
                    },
                )
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (timeColumnChars > 0) {
                // Monospace + padStart = выравнивание вправо, как Emacs
                // `%2d:%02d` (S-039 FR-D1). Пустая колонка untimed-строки —
                // пробелы той же ширины, невидимые для accessibility/тестов.
                Text(
                    text = timeText.padStart(timeColumnChars),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono),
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
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (entry.tags.isNotEmpty()) {
                Text(
                    text = tagsText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono),
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.agenda_row_open)) },
                onClick = {
                    menuOpen = false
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
            )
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
