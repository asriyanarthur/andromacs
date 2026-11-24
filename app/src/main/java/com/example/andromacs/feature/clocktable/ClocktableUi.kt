package com.example.andromacs.feature.clocktable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.andromacs.R

/**
 * Scope/block dialog of `M-x org-clocktable` (S-045 FR-C2.1, T-258). Hoisted
 * in AppRoot — the command is dispatched from agenda/outline/editor alike
 * (the project-replace dialog pattern). The selection lives in the
 * activity-scoped [ClocktableSession]; the dialog owns nothing.
 *
 * Engine problems are shown HERE before/without a request (FR-C2.3/C2.4, the
 * T-055 pattern): [ClocktableProblem.ENGINE_REQUIRED] when no engine is
 * configured, the rest after a failed attempt. The FILE scope is disabled
 * without a current file (the agenda may have none).
 *
 * Tags: `clocktable-scope-file` / `clocktable-scope-all` /
 * `clocktable-block-today` / `clocktable-block-week` / `clocktable-run` /
 * `clocktable-problem`. Maestro taps by TEXT (the dialog is a separate
 * window — testTag is not a resource-id there, testing-flaky п.18).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClocktableDialog(
    state: ClocktableState,
    onScopeChange: (ClocktableScope) -> Unit,
    onBlockChange: (ClocktableBlock) -> Unit,
    onRun: () -> Unit,
    onDismiss: () -> Unit,
) {
    val running = state.phase == ClocktablePhase.RUNNING
    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text(stringResource(R.string.clocktable_dialog_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.clocktable_scope_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.scope == ClocktableScope.FILE,
                        onClick = { onScopeChange(ClocktableScope.FILE) },
                        enabled = state.currentPath != null && !running,
                        label = { Text(stringResource(R.string.clocktable_scope_file)) },
                        modifier = Modifier.testTag("clocktable-scope-file"),
                    )
                    FilterChip(
                        selected = state.scope == ClocktableScope.ALL,
                        onClick = { onScopeChange(ClocktableScope.ALL) },
                        enabled = !running,
                        label = { Text(stringResource(R.string.clocktable_scope_all)) },
                        modifier = Modifier.testTag("clocktable-scope-all"),
                    )
                }
                if (state.currentPath != null && state.scope == ClocktableScope.FILE) {
                    Text(
                        text = state.currentPath.substringAfterLast('/'),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("clocktable-scope-path"),
                    )
                }
                Text(
                    text = stringResource(R.string.clocktable_block_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.block == ClocktableBlock.TODAY,
                        onClick = { onBlockChange(ClocktableBlock.TODAY) },
                        enabled = !running,
                        label = { Text(stringResource(R.string.clocktable_block_today)) },
                        modifier = Modifier.testTag("clocktable-block-today"),
                    )
                    FilterChip(
                        selected = state.block == ClocktableBlock.THISWEEK,
                        onClick = { onBlockChange(ClocktableBlock.THISWEEK) },
                        enabled = !running,
                        label = { Text(stringResource(R.string.clocktable_block_week)) },
                        modifier = Modifier.testTag("clocktable-block-week"),
                    )
                }
                if (running) {
                    Text(
                        text = stringResource(R.string.clocktable_running),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .testTag("clocktable-running"),
                    )
                }
                state.problem?.let { problem ->
                    val message = when (problem) {
                        ClocktableProblem.ENGINE_REQUIRED -> R.string.clocktable_engine_required
                        ClocktableProblem.ENGINE_UNAVAILABLE -> R.string.clocktable_engine_unavailable
                        ClocktableProblem.TIMEOUT -> R.string.clocktable_timeout
                        ClocktableProblem.FAILED -> R.string.clocktable_failed
                    }
                    Text(
                        text = stringResource(message),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("clocktable-problem"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onRun,
                enabled = !running,
                modifier = Modifier.testTag("clocktable-run"),
            ) {
                Text(stringResource(R.string.clocktable_run))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !running,
                modifier = Modifier.testTag("clocktable-cancel"),
            ) {
                Text(stringResource(R.string.clocktable_cancel))
            }
        },
    )
}