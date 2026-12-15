package com.example.andromacs.feature.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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

/** State of the engine-backed `org-query` command (T-388, S-016 FR-8/FR-9). */
sealed interface EditorOrgQueryState {

    data object Idle : EditorOrgQueryState

    data class Loading(val query: String) : EditorOrgQueryState

    /** The matching headlines have been applied to the editor's sparse projection. */
    data class Results(
        val query: String,
        val matchCount: Int,
        val truncated: Boolean,
    ) : EditorOrgQueryState

    /** A dirty live buffer cannot be compared with the mirror read by Emacs. */
    data object Dirty : EditorOrgQueryState

    /** The buffer changed in flight, or an answer no longer names its headlines. */
    data object Stale : EditorOrgQueryState

    data object Unavailable : EditorOrgQueryState

    data class Failed(val message: String?) : EditorOrgQueryState
}

/**
 * Input and outcome of `org-query` (T-388): Emacs evaluates MATCH, while the
 * matching headlines are shown in the same editable sparse projection. There
 * is no second result list or Outline route.
 *
 * Tags: `editor-org-query-dialog/input/run/clear/close/source`.
 */
@Composable
internal fun EditorOrgQueryDialog(
    state: EditorOrgQueryState,
    onRun: (String) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.editor_org_query_title)) },
        text = {
            Column(modifier = Modifier.testTag("editor-org-query-dialog")) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.editor_org_query_hint)) },
                    textStyle = TextStyle(fontFamily = AppMono),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor-org-query-input"),
                )
                Spacer(Modifier.height(8.dp))
                when (val current = state) {
                    EditorOrgQueryState.Idle -> Unit
                    is EditorOrgQueryState.Loading -> Text(
                        text = stringResource(R.string.editor_org_query_loading),
                        style = MaterialTheme.typography.bodySmall,
                    )

                    is EditorOrgQueryState.Results -> {
                        Text(
                            text = stringResource(R.string.editor_org_query_source),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("editor-org-query-source"),
                        )
                        Text(
                            text = if (current.matchCount == 0) {
                                stringResource(R.string.editor_org_query_empty)
                            } else {
                                stringResource(R.string.editor_org_query_matches, current.matchCount)
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (current.truncated) {
                            Text(
                                text = stringResource(R.string.editor_org_query_truncated),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    EditorOrgQueryState.Dirty -> OrgQueryError(stringResource(R.string.editor_mx_save_first))
                    EditorOrgQueryState.Stale -> OrgQueryError(stringResource(R.string.editor_org_query_stale))
                    EditorOrgQueryState.Unavailable -> OrgQueryError(
                        stringResource(R.string.editor_org_query_failed),
                    )

                    is EditorOrgQueryState.Failed -> OrgQueryError(
                        current.message?.takeIf { it.isNotBlank() }?.let {
                            stringResource(R.string.editor_org_query_failed_detail, it)
                        } ?: stringResource(R.string.editor_org_query_failed),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onRun(query) },
                enabled = state !is EditorOrgQueryState.Loading,
                modifier = Modifier.testTag("editor-org-query-run"),
            ) {
                Text(stringResource(R.string.editor_org_query_run))
            }
        },
        dismissButton = {
            Row {
                if (state !is EditorOrgQueryState.Idle) {
                    TextButton(
                        onClick = {
                            query = ""
                            onReset()
                        },
                        modifier = Modifier.testTag("editor-org-query-clear"),
                    ) {
                        Text(stringResource(R.string.agenda_query_clear))
                    }
                }
                TextButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("editor-org-query-close"),
                ) {
                    Text(stringResource(R.string.editor_link_close))
                }
            }
        },
    )
}

@Composable
private fun OrgQueryError(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}
