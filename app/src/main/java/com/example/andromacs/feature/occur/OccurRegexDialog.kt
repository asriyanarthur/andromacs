package com.example.andromacs.feature.occur

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.ui.theme.AppMono

/**
 * Public entry point of the occur regex dialog (S-041 FR-O1, T-239): the
 * outline/editor routes render the dialog while [dialogOpen]; the M-x
 * dispatcher (T-240) calls [open] through the route callback. Instrumented
 * and visual checks use the same holder as a test hook — there is NO user
 * UI button for occur before T-240.
 *
 * In-memory Compose state (the hoisted-panel pattern of S-039 FR-C5): a
 * rotation keeps the dialog, process death does not.
 */
class OccurController {

    var dialogOpen by mutableStateOf(false)
        private set

    /** Shows the regex dialog (M-x `occur`, T-240). */
    fun open() {
        dialogOpen = true
    }

    /** Hides the dialog («Отмена», a successful run). */
    fun close() {
        dialogOpen = false
    }

    companion object {
        /** Query length cap (S-041 FR-O1, OQ-037). */
        const val MAX_QUERY_LENGTH: Int = 256
    }
}

/**
 * The occur regex input dialog (S-041 FR-O1/§7, T-239), shared by the
 * outline and editor routes: monospace field labelled «occur (regex)»,
 * pre-filled with the last query of the session, «Найти»/«Отмена».
 *
 * - the query is capped at [MAX_QUERY_LENGTH] characters (OQ-037, ReDoS);
 * - «Найти» is disabled for a blank query or while the source is not loaded
 *   ([canRun]);
 * - an invalid regex surfaces [error] inline (`occur-input-error`) — the
 *   previous `*Occur*` results stay intact (the scan never ran).
 *
 * Tags: `occur-input`, `occur-run`, `occur-cancel`, `occur-input-error`.
 */
@Composable
fun OccurRegexDialog(
    initialQuery: String,
    error: String?,
    canRun: Boolean,
    onRun: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable {
        mutableStateOf(initialQuery.take(OccurController.MAX_QUERY_LENGTH))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { value ->
                        query = value.take(OccurController.MAX_QUERY_LENGTH)
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.occur_input_label),
                            fontFamily = AppMono,
                        )
                    },
                    placeholder = { Text(stringResource(R.string.occur_input_hint)) },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = AppMono),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("occur-input"),
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("occur-input-error"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onRun(query) },
                enabled = canRun && query.isNotBlank(),
                modifier = Modifier.testTag("occur-run"),
            ) {
                Text(stringResource(R.string.occur_run))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("occur-cancel"),
            ) {
                Text(stringResource(R.string.occur_cancel))
            }
        },
    )
}