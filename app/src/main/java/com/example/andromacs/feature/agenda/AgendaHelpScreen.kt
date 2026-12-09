package com.example.andromacs.feature.agenda

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.andromacs.ui.theme.AppMono
import com.example.andromacs.R

/**
 * Справка по синтаксису org-запроса (S-024 FR-F, T-135).
 *
 * Read-only экран: только текст и кнопка «Назад». Содержимое статическое —
 * без запросов к движку.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgendaHelpScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.agenda_help_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.agenda_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("agenda-help-screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.agenda_help_intro),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            item {
                HelpSection(
                    title = stringResource(R.string.agenda_help_keyword_title),
                    body = stringResource(R.string.agenda_help_keyword_body),
                )
            }
            item {
                HelpSection(
                    title = stringResource(R.string.agenda_help_tags_title),
                    body = stringResource(R.string.agenda_help_tags_body),
                )
            }
            item {
                HelpSection(
                    title = stringResource(R.string.agenda_help_dates_title),
                    body = stringResource(R.string.agenda_help_dates_body),
                )
            }
            item {
                HelpSection(
                    title = stringResource(R.string.agenda_help_file_title),
                    body = stringResource(R.string.agenda_help_file_body),
                )
            }
            item {
                HelpSection(
                    title = stringResource(R.string.agenda_help_priority_title),
                    body = stringResource(R.string.agenda_help_priority_body),
                )
            }
            item {
                HelpSection(
                    title = stringResource(R.string.agenda_help_item_title),
                    body = stringResource(R.string.agenda_help_item_body),
                )
            }
            item {
                HelpSection(
                    title = stringResource(R.string.agenda_help_examples_title),
                    body = stringResource(R.string.agenda_help_examples_body),
                )
            }
            // S-062 §7 (T-356): подсказки клавиш повестки (t/s/d/RET/C-u RET).
            item {
                HelpSection(
                    title = stringResource(R.string.agenda_help_keys_title),
                    body = stringResource(R.string.agenda_help_keys_body),
                )
            }
        }
    }
}

@Composable
private fun HelpSection(
    title: String,
    body: String,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = AppMono,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
