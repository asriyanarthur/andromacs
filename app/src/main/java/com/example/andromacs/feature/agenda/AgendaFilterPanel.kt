package com.example.andromacs.feature.agenda

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.AgendaMode

/**
 * Содержимое правой панели фильтров повестки (S-039 FR-C2/FR-C3, T-219).
 *
 * Переехавшие с главного экрана контролы (S-024 FR-B/FR-F): чипы режимов,
 * org-запрос и TODO-ключевики. Все testTags сохранены. Чипы тегов НЕ
 * возвращаются (OQ-S039-5 = нет). Источник/усечение живут только в нижней
 * строке состояния — testTags не дублируются (FR-C2.5).
 *
 * Выбор режима применяется сразу и закрывает панель (FR-C3). Запуск запроса
 * тоже закрывает панель — через wiring [AgendaScreen] (T-224); сам компонент
 * остаётся dumb. TODO-фильтры и сброс запроса/фильтров панель не закрывают.
 * Скролл при переполнении.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AgendaFilterPanel(
    state: AgendaUiState,
    /** Текст поля запроса hoisted в [AgendaScreen] (синхронизация с VM). */
    queryText: String,
    onQueryTextChanged: (String) -> Unit,
    onModeChanged: (AgendaMode) -> Unit,
    onRunQuery: (String) -> Unit,
    onClearQuery: () -> Unit,
    onToggleTodoKeyword: (String) -> Unit,
    onClearFilters: () -> Unit,
    /** Ссылка на справку по синтаксису org-запроса (S-024 FR-F). */
    onOpenHelp: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val closeLabel = stringResource(R.string.agenda_filter_panel_close)
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.agenda_filter_panel_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .testTag("agenda-filter-panel-close")
                    .semantics { contentDescription = closeLabel },
            ) {
                Text("✕")
            }
        }

        // Режимы (FR-C2.2): выбор закрывает панель (FR-C3).
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.mode == AgendaMode.TODAY,
                onClick = {
                    AppLog.event(
                        "ui.agenda.mode",
                        attributes = mapOf("mode" to "today"),
                    )
                    onModeChanged(AgendaMode.TODAY)
                    onClose()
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
                    onClose()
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
                    onClose()
                },
                label = { Text(stringResource(R.string.agenda_mode_no_date)) },
                modifier = Modifier.testTag("agenda-mode-no_date"),
            )
        }

        // Org-запрос (FR-C2.3): запуск по кнопке; закрытие панели после
        // запуска — wiring AgendaScreen (FR-C3, T-224), не здесь.
        OutlinedTextField(
            value = queryText,
            onValueChange = onQueryTextChanged,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("agenda-query-input"),
            label = { Text(stringResource(R.string.agenda_query_label)) },
            singleLine = true,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = {
                    AppLog.event("ui.agenda.query")
                    onRunQuery(queryText)
                },
                modifier = Modifier.testTag("agenda-query-run"),
            ) {
                Text(stringResource(R.string.agenda_query_run))
            }
            if (state.queryActive) {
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
                modifier = Modifier.testTag("agenda-query-message"),
            )
        }
        TextButton(onClick = onOpenHelp) {
            Text(stringResource(R.string.agenda_help_label))
        }

        // TODO-ключевики (FR-C2.4): фильтры панель не закрывают.
        if (state.availableTodoKeywords.isNotEmpty() || state.filter.isActive) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
    }
}