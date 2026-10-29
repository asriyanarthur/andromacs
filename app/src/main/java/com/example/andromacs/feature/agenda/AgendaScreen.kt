package com.example.andromacs.feature.agenda

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.emacs.AgendaSource
import com.example.andromacs.core.emacs.EmacsAgendaSource
import com.example.andromacs.core.index.IndexStatus
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaMode
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.core.parser.AgendaSectionData
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** Agenda route (S-007, T-039). */
@Composable
fun AgendaRoute(
    repository: AgendaRepository,
    indexStatusStore: IndexStatusStore,
    mirrorStatusStore: MirrorStatusStore,
    onBack: () -> Unit,
    onOpen: (filePath: String, startLine: Int) -> Unit,
    emacsAgendaSource: EmacsAgendaSource? = null,
    modifier: Modifier = Modifier,
) {
    val viewModel: AgendaViewModel = viewModel(
        key = "agenda",
        factory = AgendaViewModel.factory(repository, emacsAgendaSource),
    )
    LaunchedEffect(Unit) { viewModel.refresh() }
    LaunchedEffect(indexStatusStore, mirrorStatusStore) {
        merge(
            indexStatusStore.status.drop(1)
                .filter { status -> !status.running }
                .map { Unit },
            mirrorStatusStore.status.drop(1).filterNotNull().map { Unit },
        ).collect { viewModel.scheduleRefresh() }
    }
    val state by viewModel.state.collectAsState()
    val indexStatus by indexStatusStore.status.collectAsState()

    AgendaScreen(
        state = state,
        indexStatus = indexStatus,
        onBack = onBack,
        onModeChanged = viewModel::setMode,
        onRetry = viewModel::retry,
        onOpen = onOpen,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgendaScreen(
    state: AgendaUiState,
    indexStatus: IndexStatus = IndexStatus(),
    onBack: () -> Unit = {},
    onModeChanged: (AgendaMode) -> Unit = {},
    onRetry: () -> Unit = {},
    onOpen: (filePath: String, startLine: Int) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.agenda_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.agenda_back))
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
                    onClick = { onModeChanged(AgendaMode.TODAY) },
                    label = { Text(stringResource(R.string.agenda_today)) },
                    modifier = Modifier.testTag("agenda-mode-today"),
                )
                FilterChip(
                    selected = state.mode == AgendaMode.WEEK,
                    onClick = { onModeChanged(AgendaMode.WEEK) },
                    label = { Text(stringResource(R.string.agenda_week)) },
                    modifier = Modifier.testTag("agenda-mode-week"),
                )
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
                    onRetry = onRetry,
                )

                state.sections.isEmpty() -> AgendaEmpty()

                else -> LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("agenda-list"),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    for (section in state.sections) {
                        item(key = "section-${section.section}") {
                            AgendaSectionHeader(section)
                        }
                        items(
                            items = section.entries,
                            key = { entry -> "${entry.filePath}:${entry.startLine}" },
                        ) { entry ->
                            AgendaRow(
                                entry = entry,
                                onClick = { onOpen(entry.filePath, entry.startLine) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgendaSectionHeader(section: AgendaSectionData) {
    val color = when (section.section) {
        AgendaSection.OVERDUE -> MaterialTheme.colorScheme.error
        AgendaSection.TODAY -> MaterialTheme.colorScheme.primary
        AgendaSection.THIS_WEEK -> MaterialTheme.colorScheme.secondary
        AgendaSection.NO_DATE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val title = sectionTitle(section.section)
    Text(
        text = "$title (${section.count})",
        style = MaterialTheme.typography.titleSmall,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("agenda-section-${section.section.name.lowercase()}"),
    )
}

@Composable
private fun AgendaRow(
    entry: AgendaEntry,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agenda-row-${entry.filePath}-${entry.startLine}")
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = entry.todoKeyword.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .width(64.dp)
                .padding(top = 2.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.headline,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    entry.dueDate?.let { date ->
                        append(date.toString())
                        append(" · ")
                    }
                    append(entry.filePath)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
