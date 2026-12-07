package com.example.andromacs.feature.projectreplace

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.core.editor.ReplaceEngine
import com.example.andromacs.feature.editor.ReplaceStartResult
import com.example.andromacs.ui.theme.AppMono

/**
 * Input dialog of the project-replace (S-044 FR-R2, T-257): «что»/«чем» over
 * ALL mirrored org files (US-84/US-85). Hoisted in AppRoot — the command is
 * dispatched from agenda/outline/editor alike. The pattern/replacement state
 * is hoisted too (`rememberSaveable`); the dialog owns nothing. Start errors
 * (empty pattern / bad regex / bad replacement / scan failure) are shown HERE
 * before any text changes (edge cases S-044 §7).
 *
 * Tags: `project-replace-input` / `project-replace-with` / `project-replace-run`
 * / `project-replace-error`. Maestro taps by TEXT (the dialog is a separate
 * window — testTag is not a resource-id there, testing-flaky п.18).
 */
@Composable
fun ProjectReplaceInputDialog(
    regexMode: Boolean,
    pattern: String,
    replacement: String,
    error: ReplaceStartResult.Invalid?,
    noMatches: Boolean,
    scanError: String?,
    scanning: Boolean,
    onPatternChange: (String) -> Unit,
    onReplacementChange: (String) -> Unit,
    onRun: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    AlertDialog(
        onDismissRequest = { if (!scanning) onDismiss() },
        title = {
            Text(
                text = stringResource(
                    if (regexMode) {
                        R.string.project_replace_input_title_regex
                    } else {
                        R.string.project_replace_input_title
                    },
                ),
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = onPatternChange,
                    singleLine = true,
                    enabled = !scanning,
                    label = { Text(stringResource(R.string.replace_pattern_hint)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = AppMono),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("project-replace-input"),
                )
                OutlinedTextField(
                    value = replacement,
                    onValueChange = onReplacementChange,
                    singleLine = true,
                    enabled = !scanning,
                    label = { Text(stringResource(R.string.replace_with_hint)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = AppMono),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (!scanning) onRun() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .testTag("project-replace-with"),
                )
                if (error != null) {
                    val message = when (error.reason) {
                        ReplaceEngine.InvalidReason.EMPTY_PATTERN ->
                            stringResource(R.string.replace_empty_pattern)
                        ReplaceEngine.InvalidReason.BAD_REGEX ->
                            stringResource(R.string.search_regex_error, error.message)
                        ReplaceEngine.InvalidReason.BAD_REPLACEMENT ->
                            stringResource(R.string.replace_bad_replacement, error.message)
                    }
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("project-replace-error"),
                    )
                }
                if (noMatches) {
                    Text(
                        text = stringResource(R.string.replace_no_matches),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("project-replace-no-matches"),
                    )
                }
                if (scanError != null) {
                    val scanMessage = when (scanError) {
                        "no-folder" -> stringResource(R.string.project_replace_no_folder)
                        "scan-failed" -> stringResource(R.string.project_replace_scan_failed, "")
                        else -> stringResource(R.string.project_replace_scan_failed, scanError)
                    }
                    Text(
                        text = scanMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("project-replace-scan-error"),
                    )
                }
                if (scanning) {
                    Text(
                        text = stringResource(R.string.project_replace_scanning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("project-replace-scanning"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onRun,
                enabled = !scanning,
                modifier = Modifier.testTag("project-replace-run"),
            ) {
                Text(stringResource(R.string.replace_run))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !scanning) {
                Text(stringResource(R.string.editor_date_picker_cancel))
            }
        },
    )
}

/**
 * Dry-run preview of the project-replace (S-044 FR-R2.1, T-257): the match
 * list (file/line/context) with the HONEST truncated mark (limits 500 files /
 * 200 matches) and the «Начать обход» action. Hoisted in AppRoot like the
 * input dialog.
 *
 * Tags: `project-replace-preview` (list) / `project-replace-preview-summary` /
 * `project-replace-truncated` / `project-replace-start`.
 */
@Composable
fun ProjectReplacePreviewDialog(
    plan: ProjectReplacePlan,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.project_replace_preview_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(
                        R.string.project_replace_preview_summary,
                        plan.files.size,
                        plan.totalHits,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("project-replace-preview-summary"),
                )
                if (plan.truncated) {
                    Text(
                        text = stringResource(
                            R.string.project_replace_truncated,
                            plan.totalHits,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .testTag("project-replace-truncated"),
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .padding(top = 8.dp)
                        .testTag("project-replace-preview"),
                ) {
                    items(plan.hits) { hit ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.project_replace_hit_location,
                                    hit.filePath,
                                    hit.startLine + 1,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = hit.text,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = AppMono,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onStart,
                modifier = Modifier.testTag("project-replace-start"),
            ) {
                Text(stringResource(R.string.project_replace_start))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.editor_date_picker_cancel))
            }
        },
    )
}

/**
 * Per-match confirmation panel of the project traversal (S-044 FR-R2.2,
 * T-257): Заменить / Пропустить / Все в файле / Стоп. A bottom element of the
 * editor content (the T-256 replace-panel pattern): screen context, NOT an
 * overlay — the system Back dispatcher is untouched (BackRouting prohibition).
 * Rendered INSTEAD of the buffer replace panel while the project session
 * targets the current file.
 *
 * Tags: `project-replace-bar` / `project-replace-info` /
 * `project-replace-confirm` / `project-replace-skip` /
 * `project-replace-all-file` / `project-replace-stop`.
 */
@Composable
fun ProjectReplaceConfirmPanel(
    state: ProjectReplaceState,
    onConfirm: () -> Unit,
    onSkip: () -> Unit,
    onAllFile: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val info = buildString {
        append(
            stringResource(
                R.string.project_replace_info,
                state.fileIndex + 1,
                state.fileCount,
                state.currentPath?.substringAfterLast('/') ?: "",
            ),
        )
        append(" · ").append(stringResource(R.string.project_replace_line, state.currentLine + 1))
        append(" · ").append(stringResource(R.string.replace_count, state.replacedTotal))
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("project-replace-bar"),
    ) {
        Text(
            text = info,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .testTag("project-replace-info"),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Гейт M81 (флоу 104): моноширинный шрифт M77 сделал подписи
            // шире — четвёртая кнопка («Стоп (q)») вылезала за край экрана.
            // Равные доли ширины: все четыре видны всегда, длинная подпись
            // аккуратно переносится.
            TextButton(
                onClick = onConfirm,
                enabled = !state.busy,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("project-replace-confirm"),
            ) {
                Text(stringResource(R.string.replace_confirm))
            }
            TextButton(
                onClick = onSkip,
                enabled = !state.busy,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("project-replace-skip"),
            ) {
                Text(stringResource(R.string.replace_skip))
            }
            TextButton(
                onClick = onAllFile,
                enabled = !state.busy,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("project-replace-all-file"),
            ) {
                Text(stringResource(R.string.project_replace_all_file))
            }
            TextButton(
                onClick = onStop,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("project-replace-stop"),
            ) {
                Text(stringResource(R.string.replace_stop))
            }
        }
    }
}

/**
 * Summary dialog of a finished traversal (T-257): «Заменено: N», the honest
 * skipped-file notes (CAS conflicts / write errors, FR-R2.3) and the
 * truncated mark of the dry-run. Hoisted in AppRoot.
 *
 * Tags: `project-replace-done` / `project-replace-done-summary` /
 * `project-replace-done-skipped`.
 */
@Composable
fun ProjectReplaceDoneDialog(
    state: ProjectReplaceState,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.project_replace_done_title)) },
        text = {
            Column(modifier = Modifier.testTag("project-replace-done")) {
                Text(
                    text = stringResource(R.string.replace_done, state.replacedTotal),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("project-replace-done-summary"),
                )
                if (state.skippedFiles.isNotEmpty()) {
                    Text(
                        text = stringResource(
                            R.string.project_replace_done_skipped,
                            state.skippedFiles.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    state.skippedFiles.forEach { note ->
                        val reason = when (note.reason) {
                            "conflict" -> stringResource(R.string.project_replace_skip_conflict)
                            "error" -> stringResource(R.string.project_replace_skip_error)
                            "load-failed" -> stringResource(R.string.project_replace_skip_load)
                            else -> note.reason
                        }
                        Text(
                            text = "${note.path}: $reason",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("project-replace-done-skipped"),
                        )
                    }
                }
                if (state.plan?.truncated == true) {
                    Text(
                        text = stringResource(
                            R.string.project_replace_truncated,
                            state.plan?.totalHits ?: 0,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.project_replace_ok))
            }
        },
    )
}
