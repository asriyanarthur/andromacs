package com.example.andromacs.feature.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.BuildConfig
import com.example.andromacs.R
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.logging.TimingOutcome
import com.example.andromacs.core.logging.TimingStat
import com.example.andromacs.feature.editor.EditorHighlightSwitch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Diagnostics route (T-073): binds the screen to the journal installed by the app. */
@Composable
fun DiagnosticsRoute(
    eventLog: EventLog,
    logPath: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    crashLogPath: String? = null,
) {
    val viewModel: DiagnosticsViewModel = viewModel(
        key = "diagnostics",
        factory = DiagnosticsViewModel.factory(
            eventLog = eventLog,
            logPath = logPath,
            crashLogPath = crashLogPath,
        ),
    )
    val state by viewModel.state.collectAsState()

    // T-395: the on-device A/B of the syntax highlighting — debug builds only.
    val highlightEnabled = EditorHighlightSwitch.enabled.value
    DiagnosticsScreen(
        state = state,
        onBack = {
            AppLog.event("ui.diagnostics.back")
            onBack()
        },
        onRefresh = viewModel::refresh,
        onClear = viewModel::clear,
        onReport = viewModel::report,
        modifier = modifier,
        highlightEnabled = highlightEnabled,
        onHighlightEnabledChange = if (BuildConfig.DEBUG) EditorHighlightSwitch::set else null,
    )
}

/**
 * Read-only view of the in-memory journal (S-013 FR-6).
 *
 * Aggregates come first (heaviest operation on top), then the recent record
 * ring. The report action returns text to the route instead of doing the
 * clipboard work here, so the screen stays free of platform side effects.
 *
 * [onHighlightEnabledChange] is not `null` in the debug build only: the row of
 * the on-device highlight A/B (T-395) is then shown under the actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    state: DiagnosticsUiState,
    onBack: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onClear: () -> Unit = {},
    onReport: () -> String = { "" },
    modifier: Modifier = Modifier,
    highlightEnabled: Boolean = true,
    onHighlightEnabledChange: ((Boolean) -> Unit)? = null,
) {
    val clipboard = LocalClipboardManager.current
    val recent = state.recent.asReversed()

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("diagnostics-screen"),
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.diagnostics_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.diagnostics_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            AppLog.event("ui.diagnostics.refresh")
                            onRefresh()
                        },
                        modifier = Modifier.testTag("diagnostics-refresh"),
                    ) {
                        Text(text = stringResource(R.string.diagnostics_refresh))
                    }
                    TextButton(
                        onClick = {
                            AppLog.event("ui.diagnostics.copy")
                            clipboard.setText(AnnotatedString(onReport()))
                            // The list is a snapshot; refresh it so the copy
                            // action itself shows up right away.
                            onRefresh()
                        },
                        modifier = Modifier.testTag("diagnostics-copy"),
                    ) {
                        Text(text = stringResource(R.string.diagnostics_copy_report))
                    }
                    TextButton(
                        onClick = {
                            AppLog.event("ui.diagnostics.clear")
                            onClear()
                        },
                        modifier = Modifier.testTag("diagnostics-clear"),
                    ) {
                        Text(text = stringResource(R.string.diagnostics_clear))
                    }
                }
            }

            if (onHighlightEnabledChange != null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.diagnostics_highlight_switch),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = highlightEnabled,
                            onCheckedChange = onHighlightEnabledChange,
                            modifier = Modifier.testTag("diagnostics-highlight-switch"),
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(
                        R.string.diagnostics_app_version,
                        state.appVersion.release,
                        state.appVersion.buildLabel,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("diagnostics-app-version"),
                )
            }

            item {
                Text(
                    text = stringResource(
                        R.string.diagnostics_log_path,
                        state.logPath ?: stringResource(R.string.diagnostics_log_path_unavailable),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("diagnostics-log-path"),
                )
            }

            if (state.stats.isEmpty() && recent.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.diagnostics_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("diagnostics-empty"),
                    )
                }
            } else {
                if (state.stats.isNotEmpty()) {
                    item {
                        SectionHeader(text = stringResource(R.string.diagnostics_performance))
                    }
                    items(items = state.stats, key = { it.name }) { stat ->
                        StatRow(stat)
                    }
                }

                if (recent.isNotEmpty()) {
                    item {
                        SectionHeader(text = stringResource(R.string.diagnostics_recent))
                    }
                    items(items = recent) { record ->
                        RecentRow(record)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun StatRow(stat: TimingStat) {
    Text(
        text = stringResource(
            R.string.diagnostics_stat_line,
            stat.name,
            stat.count,
            stat.averageMillis,
            stat.maxMillis,
        ),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun RecentRow(record: LogRecord) {
    val time = TIME_FORMATTER.format(Instant.ofEpochMilli(record.timestampMillis))
    val kind = recordKind(record)
    val attributes = record.attributes.entries
        .sortedBy { it.key }
        .joinToString(", ") { (key, value) -> "$key=$value" }
    Text(
        text = if (attributes.isEmpty()) {
            stringResource(R.string.diagnostics_event_line, time, kind, record.name)
        } else {
            stringResource(
                R.string.diagnostics_event_line_attributes,
                time,
                kind,
                record.name,
                attributes,
            )
        },
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun recordKind(record: LogRecord): String = when (record) {
    is LogRecord.Event -> when (record.kind) {
        EventKind.USER_ACTION -> stringResource(R.string.diagnostics_kind_user_action)
        EventKind.NAVIGATION -> stringResource(R.string.diagnostics_kind_navigation)
        EventKind.LIFECYCLE -> stringResource(R.string.diagnostics_kind_lifecycle)
        EventKind.ERROR -> stringResource(R.string.diagnostics_kind_error)
    }

    is LogRecord.Timing ->
        if (record.outcome == TimingOutcome.FAILURE) {
            stringResource(R.string.diagnostics_kind_timing_failure)
        } else {
            stringResource(R.string.diagnostics_kind_timing_success)
        }

    is LogRecord.Counter -> stringResource(R.string.diagnostics_kind_counter)
}

private val TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
