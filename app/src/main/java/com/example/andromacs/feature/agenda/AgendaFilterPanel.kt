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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.core.logging.AppLog

/**
 * Содержимое правой панели фильтров повестки (S-039 FR-C2/FR-C3, T-219;
 * S-043 FR-13/FR-14, T-249).
 *
 * Контролы: чипы режимов вида (Неделя/Список/Даты — заменили TODAY/WEEK/
 * NO_DATE; «Даты» — дефолт с T-275), org-запрос, TODO-ключевики и тег-чипы
 * по всем тегам вида
 * (OQ-S039-5 закрыт решением владельца: чипы вернулись). Источник/усечение
 * живут только в нижней строке состояния — testTags не дублируются (FR-C2.5).
 *
 * Выбор режима вида применяется сразу и закрывает панель (FR-C3). Запуск
 * запроса тоже закрывает панель — через wiring [AgendaScreen] (T-224); сам
 * компонент остаётся dumb. TODO/тег-фильтры и сброс запроса/фильтров панель
 * не закрывают. Скролл при переполнении.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AgendaFilterPanel(
    state: AgendaUiState,
    /** Текст поля запроса hoisted в [AgendaScreen] (синхронизация с VM). */
    queryText: String,
    onQueryTextChanged: (String) -> Unit,
    onViewModeChanged: (AgendaViewMode) -> Unit,
    onRunQuery: (String) -> Unit,
    onClearQuery: () -> Unit,
    onToggleTodoKeyword: (String) -> Unit,
    /** Тег-чипы (S-043 FR-14, T-249): нативный toggle всегда. */
    onToggleTag: (String) -> Unit,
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
                Text("✕", fontFamily = FontFamily.Default)
            }
        }

        // Режимы вида (S-043 FR-13, T-249): выбор закрывает панель (FR-C3).
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.viewMode == AgendaViewMode.WEEK,
                onClick = {
                    onViewModeChanged(AgendaViewMode.WEEK)
                    onClose()
                },
                label = { Text(stringResource(R.string.agenda_week)) },
                modifier = Modifier.testTag("agenda-mode-week"),
            )
            FilterChip(
                selected = state.viewMode == AgendaViewMode.LIST,
                onClick = {
                    onViewModeChanged(AgendaViewMode.LIST)
                    onClose()
                },
                label = { Text(stringResource(R.string.agenda_list_title)) },
                modifier = Modifier.testTag("agenda-mode-list"),
            )
            FilterChip(
                selected = state.viewMode == AgendaViewMode.DATES,
                onClick = {
                    onViewModeChanged(AgendaViewMode.DATES)
                    onClose()
                },
                label = { Text(stringResource(R.string.agenda_view_dates)) },
                modifier = Modifier.testTag("agenda-mode-dates"),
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

        // Тег-чипы (S-043 FR-14, T-249): все теги вида, нативный toggle.
        // «Сбросить фильтры» выше сбрасывает и теги (AgendaFilter()).
        if (state.availableTags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.availableTags.forEach { tag ->
                    FilterChip(
                        selected = tag in state.filter.tags,
                        onClick = {
                            AppLog.event("ui.agenda.toggle_tag")
                            onToggleTag(tag)
                        },
                        label = { Text(tag) },
                        modifier = Modifier.testTag("agenda-filter-tag-$tag"),
                    )
                }
            }
        }
    }
}