package com.example.andromacs.feature.agenda

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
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
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.ui.theme.LocalOrgFaces
import com.example.andromacs.ui.theme.spanStyle
import java.time.LocalDate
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
    emacsAgendaSource: EmacsAgendaSource? = null,
    /** TODO keyword set of the palette (S-021, S-031 FR-C2). */
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    modifier: Modifier = Modifier,
) {
    val viewModel: AgendaViewModel = viewModel(
        key = "agenda",
        factory = AgendaViewModel.factory(
            repository = repository,
            emacsAgendaSource = emacsAgendaSource,
            indexStatusStore = indexStatusStore,
            mirrorStatusStore = mirrorStatusStore,
            todoKeywords = todoKeywords,
        ),
    )
    LaunchedEffect(Unit) { viewModel.refresh() }
    // T-129: подписка на статус индекса/зеркала живёт в ViewModel
    // (activity-scoped), а не здесь: проход индекса завершается, пока
    // повестка закрыта, и это событие не должно теряться.
    val state by viewModel.state.collectAsState()
    val indexStatus by indexStatusStore.status.collectAsState()

    // Системная «Назад» обрабатывается единственным диспетчером в корне
    // (S-026 FR-3): повестка отдаёт только действие верхней кнопки.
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
        onToggleTodoKeyword = viewModel::toggleTodoKeyword,
        onToggleTag = viewModel::toggleTag,
        onToggleSection = viewModel::toggleSection,
        onClearFilters = viewModel::clearFilters,
        onRunQuery = viewModel::runQuery,
        onClearQuery = viewModel::clearQuery,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    onToggleTodoKeyword: (String) -> Unit = {},
    onToggleTag: (String) -> Unit = {},
    /** Свернуть/развернуть раздел повестки (S-023). */
    onToggleSection: (AgendaSection) -> Unit = {},
    onClearFilters: () -> Unit = {},
    onRunQuery: (String) -> Unit = {},
    onClearQuery: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var queryText by rememberSaveable { mutableStateOf(state.query) }
    LaunchedEffect(state.query) {
        if (state.query != queryText) queryText = state.query
    }
    val drawerLabel = stringResource(R.string.drawer_open)
    val helpLabel = stringResource(R.string.agenda_help_label)
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.agenda_title)) },
                navigationIcon = {
                    if (onBack != null) {
                        TextButton(onClick = onBack) {
                            Text(stringResource(R.string.agenda_back))
                        }
                    }
                },
                actions = {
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
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.mode == AgendaMode.TODAY,
                    onClick = {
                        AppLog.event(
                            "ui.agenda.mode",
                            attributes = mapOf("mode" to "today"),
                        )
                        onModeChanged(AgendaMode.TODAY)
                    },
                    label = { Text(stringResource(R.string.agenda_today)) },
                    modifier = Modifier.testTag("agenda-mode-today"),
                )
                FilterChip(
                    selected = state.mode == AgendaMode.WEEK,
                    onClick = {
                        AppLog.event(
                            "ui.agenda.mode",
                            attributes = mapOf("mode" to "week"),
                        )
                        onModeChanged(AgendaMode.WEEK)
                    },
                    label = { Text(stringResource(R.string.agenda_week)) },
                    modifier = Modifier.testTag("agenda-mode-week"),
                )
                FilterChip(
                    selected = state.mode == AgendaMode.NO_DATE,
                    onClick = {
                        AppLog.event(
                            "ui.agenda.mode",
                            attributes = mapOf("mode" to "no_date"),
                        )
                        onModeChanged(AgendaMode.NO_DATE)
                    },
                    label = { Text(stringResource(R.string.agenda_mode_no_date)) },
                    modifier = Modifier.testTag("agenda-mode-no_date"),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = queryText,
                    onValueChange = { queryText = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("agenda-query-input"),
                    label = { Text(stringResource(R.string.agenda_query_label)) },
                    singleLine = true,
                )
                Button(
                    onClick = {
                        AppLog.event("ui.agenda.query")
                        onRunQuery(queryText)
                    },
                    modifier = Modifier.testTag("agenda-query-run"),
                ) {
                    Text(stringResource(R.string.agenda_query_run))
                }
            }
            if (state.queryActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.agenda_query_active, state.query),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("agenda-query-active"),
                    )
                    TextButton(
                        onClick = onClearQuery,
                        modifier = Modifier.testTag("agenda-query-clear"),
                    ) {
                        Text(stringResource(R.string.agenda_query_clear))
                    }
                }
            }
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 2.dp)
                        .testTag("agenda-query-message"),
                )
            }
            if (state.availableTodoKeywords.isNotEmpty() || state.filter.isActive) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.availableTodoKeywords.forEach { keyword ->
                        FilterChip(
                            selected = keyword in state.filter.todoKeywords,
                            onClick = {
                                AppLog.event("ui.agenda.toggle_todo")
                                onToggleTodoKeyword(keyword)
                            },
                            label = { Text(keyword) },
                            modifier = Modifier.testTag("agenda-filter-todo-$keyword"),
                        )
                    }
                    if (state.filter.isActive) {
                        TextButton(
                            onClick = {
                                AppLog.event("ui.agenda.clear_filters")
                                onClearFilters()
                            },
                            modifier = Modifier.testTag("agenda-filter-clear"),
                        ) {
                            Text(stringResource(R.string.agenda_filter_clear))
                        }
                    }
                }
            }
            Text(
                text = stringResource(
                    when {
                        state.engineError -> R.string.agenda_source_native_fallback
                        state.engineStale -> R.string.agenda_source_native_stale
                        state.source == AgendaSource.EMACS -> R.string.agenda_source_emacs
                        else -> R.string.agenda_source_native
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .testTag("agenda-source"),
            )
            if (state.truncated) {
                Text(
                    text = stringResource(R.string.agenda_source_truncated),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("agenda-index-status"),
                )
            }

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
                            // S-031 FR-C1: дни внутри секции, NO_DATE — без
                            // заголовков (AgendaDays.group).
                            for (day in AgendaDays.group(section.entries)) {
                                val date = day.date
                                if (date != null) {
                                    item(key = "day-${section.section}-$date") {
                                        AgendaDayHeader(date = date)
                                    }
                                }
                                items(
                                    items = day.entries,
                                    key = { entry -> "${entry.filePath}:${entry.startLine}" },
                                ) { entry ->
                                    AgendaRow(
                                        entry = entry,
                                        today = state.today,
                                        todoKeywords = state.todoKeywords,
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
        }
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
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgendaRow(
    entry: AgendaEntry,
    /** Reference date of the overdue tag (S-031 FR-D1). */
    today: LocalDate,
    /** TODO keyword set that decides `TODO_KEYWORD`/`DONE_KEYWORD`. */
    todoKeywords: TodoKeywordSet,
    /** `focus = false` — «Открыть» (скролл к строке); `true` — с сужением (S-032 FR-D1). */
    onOpen: (focus: Boolean) -> Unit,
    onRefile: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val faces = LocalOrgFaces.current
    // S-030 NFR-4: the annotated text is memoized per entry/palette.
    val rowText = remember(entry, today, todoKeywords, faces) {
        AgendaRowText.row(entry, today, todoKeywords, faces)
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
            Text(
                text = rowText,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (entry.tags.isNotEmpty()) {
                Text(
                    text = tagsText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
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
