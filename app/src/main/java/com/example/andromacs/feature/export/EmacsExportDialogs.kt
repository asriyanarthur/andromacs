package com.example.andromacs.feature.export

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.core.emacs.EmacsExportPath
import com.example.andromacs.ui.theme.AppMono

/**
 * Dialogs of the Emacs export flow (T-096, S-016 US-23): format choice →
 * «Emacs отвечает…» → txt text preview / SAF handoff → saved/error. The
 * engine-off case shows the FR-7 explanation instead of the format choice.
 * Stateless: all transitions go through the ViewModel callbacks.
 */
@Composable
fun EmacsExportDialogs(
    state: EmacsExportUiState,
    onChooseFormat: (String) -> Unit,
    onSaveText: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state.phase) {
        EmacsExportPhase.Idle -> Unit

        EmacsExportPhase.EngineRequired -> AlertDialog(
            onDismissRequest = onDismiss,
            modifier = modifier.testTag("export-engine-required"),
            text = { Text(stringResource(R.string.agenda_query_engine_required)) },
            confirmButton = {
                TextButton(onClick = onDismiss, modifier = Modifier.testTag("export-engine-required-ok")) {
                    Text(stringResource(R.string.export_emacs_ok))
                }
            },
        )

        EmacsExportPhase.ChoosingFormat -> AlertDialog(
            onDismissRequest = onCancel,
            modifier = modifier.testTag("export-format-dialog"),
            title = { Text(stringResource(R.string.export_emacs_title)) },
            text = { Text(stringResource(R.string.export_emacs_format_label)) },
            confirmButton = {
                Row {
                    TextButton(
                        onClick = { onChooseFormat(EmacsExportPath.FORMAT_HTML) },
                        modifier = Modifier.testTag("export-format-html"),
                    ) {
                        Text(stringResource(R.string.export_emacs_html))
                    }
                    TextButton(
                        onClick = { onChooseFormat(EmacsExportPath.FORMAT_TXT) },
                        modifier = Modifier.testTag("export-format-txt"),
                    ) {
                        Text(stringResource(R.string.export_emacs_txt))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onCancel, modifier = Modifier.testTag("export-format-cancel")) {
                    Text(stringResource(R.string.export_emacs_cancel))
                }
            },
        )

        EmacsExportPhase.Running -> AlertDialog(
            onDismissRequest = onCancel,
            modifier = modifier.testTag("export-running"),
            text = {
                Column {
                    CircularProgressIndicator(modifier = Modifier.padding(bottom = 12.dp))
                    Text(stringResource(R.string.export_emacs_running))
                }
            },
            confirmButton = {
                TextButton(onClick = onCancel, modifier = Modifier.testTag("export-running-cancel")) {
                    Text(stringResource(R.string.export_emacs_cancel))
                }
            },
        )

        EmacsExportPhase.TextReady -> AlertDialog(
            onDismissRequest = onCancel,
            modifier = modifier.testTag("export-text-dialog"),
            title = { Text(stringResource(R.string.export_emacs_text_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                        .testTag("export-text-content"),
                ) {
                    Text(
                        text = state.text.orEmpty(),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppMono),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onSaveText, modifier = Modifier.testTag("export-text-save")) {
                    Text(stringResource(R.string.export_emacs_save_saf))
                }
            },
            dismissButton = {
                TextButton(onClick = onCancel, modifier = Modifier.testTag("export-text-close")) {
                    Text(stringResource(R.string.export_emacs_close))
                }
            },
        )

        EmacsExportPhase.AwaitingSaf -> AlertDialog(
            onDismissRequest = onCancel,
            modifier = modifier.testTag("export-saf-dialog"),
            text = { Text(stringResource(R.string.export_emacs_saf_pending)) },
            confirmButton = {
                TextButton(onClick = onCancel, modifier = Modifier.testTag("export-saf-cancel")) {
                    Text(stringResource(R.string.export_emacs_cancel))
                }
            },
        )

        EmacsExportPhase.Saving -> AlertDialog(
            onDismissRequest = {},
            modifier = modifier.testTag("export-saving"),
            text = {
                Column {
                    CircularProgressIndicator(modifier = Modifier.padding(bottom = 12.dp))
                    Text(stringResource(R.string.export_emacs_saving))
                }
            },
            confirmButton = {},
        )

        EmacsExportPhase.Done -> AlertDialog(
            onDismissRequest = onDismiss,
            modifier = modifier.testTag("export-done"),
            text = { Text(stringResource(R.string.export_emacs_saved)) },
            confirmButton = {
                TextButton(onClick = onDismiss, modifier = Modifier.testTag("export-done-ok")) {
                    Text(stringResource(R.string.export_emacs_ok))
                }
            },
        )

        EmacsExportPhase.Error -> AlertDialog(
            onDismissRequest = onDismiss,
            modifier = modifier.testTag("export-error"),
            text = { Text(stringResource(errorTextRes(state.error))) },
            confirmButton = {
                TextButton(onClick = onDismiss, modifier = Modifier.testTag("export-error-ok")) {
                    Text(stringResource(R.string.export_emacs_ok))
                }
            },
        )
    }
}

private fun errorTextRes(error: EmacsExportError?): Int = when (error) {
    EmacsExportError.UNAVAILABLE -> R.string.export_emacs_unavailable
    EmacsExportError.TIMEOUT -> R.string.export_emacs_timeout
    EmacsExportError.NO_FOLDER -> R.string.export_emacs_no_folder
    EmacsExportError.COPY_FAILED -> R.string.export_emacs_copy_failed
    EmacsExportError.ENGINE, null -> R.string.export_emacs_engine_error
}
