package com.example.andromacs.feature.editor

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import com.example.andromacs.R
import com.example.andromacs.ui.theme.AppMono

/**
 * Input dialog of `org-match-sparse-tree` (T-388, S-066 FR-4): the query is
 * applied to the current EditorBuffer projection, never to a second outline.
 *
 * Tags: `sparse-input`, `sparse-run`, `sparse-cancel`.
 */
@Composable
internal fun SparseTreeDialog(
    query: String,
    onQueryChange: (String) -> Unit,
    onRun: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.editor_sparse_title)) },
        text = {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                label = { Text(stringResource(R.string.editor_sparse_hint)) },
                textStyle = TextStyle(fontFamily = AppMono),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sparse-input"),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onRun,
                modifier = Modifier.testTag("sparse-run"),
            ) {
                Text(stringResource(R.string.editor_sparse_run))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("sparse-cancel"),
            ) {
                Text(stringResource(R.string.editor_date_picker_cancel))
            }
        },
    )
}
