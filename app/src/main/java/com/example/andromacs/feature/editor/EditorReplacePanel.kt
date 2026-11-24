package com.example.andromacs.feature.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.example.andromacs.ui.theme.AppMono

/**
 * Input dialog of the editor query-replace (S-044 FR-R1, T-256): «что»/«чем»
 * (US-82/US-83). The pattern/replacement state is hoisted in `EditorContent`
 * (`rememberSaveable`); the dialog owns nothing. Errors of the start attempt
 * (empty pattern / bad regex / bad replacement) are shown HERE, before any
 * text changes (FR-R1.4) — the run callback reports them back.
 *
 * Tags: `replace-input` / `replace-with` / `replace-run` / `replace-error`.
 * Maestro taps by TEXT (the dialog is a separate window — testTag is not a
 * resource-id there, testing-flaky п.18).
 */
@Composable
internal fun ReplaceInputDialog(
    regexMode: Boolean,
    pattern: String,
    replacement: String,
    error: ReplaceStartResult.Invalid?,
    onPatternChange: (String) -> Unit,
    onReplacementChange: (String) -> Unit,
    onRun: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (regexMode) R.string.replace_input_title_regex else R.string.replace_input_title,
                ),
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = onPatternChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.replace_pattern_hint)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = AppMono),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("replace-input"),
                )
                OutlinedTextField(
                    value = replacement,
                    onValueChange = onReplacementChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.replace_with_hint)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = AppMono),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onRun() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .testTag("replace-with"),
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
                            .testTag("replace-error"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onRun,
                modifier = Modifier.testTag("replace-run"),
            ) {
                Text(stringResource(R.string.replace_run))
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
 * Per-match confirmation panel of the query-replace traversal (S-044 FR-R1,
 * T-256): Заменить (y) / Пропустить (n) / Все (!) / Стоп (q) — US-82. A
 * bottom element of the editor content (the S-038 FR-F1 / T-254 find-panel
 * pattern): the text area with the overlay FAB stays above it. The panel is
 * screen context, NOT an overlay — the system Back dispatcher is untouched
 * (T-256 prohibition: BackRouting is not modified).
 *
 * Tags: `replace-bar` / `replace-info` / `replace-confirm` / `replace-skip` /
 * `replace-all` / `replace-stop`.
 */
@Composable
internal fun ReplaceConfirmPanel(
    session: ReplaceSessionState,
    onConfirm: () -> Unit,
    onSkip: () -> Unit,
    onAll: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val info = buildString {
        append(stringResource(R.string.replace_info, session.pattern, session.replacement))
        if (session.wrapped) {
            append(" · ").append(stringResource(R.string.replace_wrapped))
        }
        append(" · ").append(stringResource(R.string.replace_count, session.replacedCount))
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("replace-bar"),
    ) {
        Text(
            text = info,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .testTag("replace-info"),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onConfirm,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("replace-confirm"),
            ) {
                Text(stringResource(R.string.replace_confirm))
            }
            TextButton(
                onClick = onSkip,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("replace-skip"),
            ) {
                Text(stringResource(R.string.replace_skip))
            }
            TextButton(
                onClick = onAll,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("replace-all"),
            ) {
                Text(stringResource(R.string.replace_all))
            }
            TextButton(
                onClick = onStop,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("replace-stop"),
            ) {
                Text(stringResource(R.string.replace_stop))
            }
        }
    }
}
