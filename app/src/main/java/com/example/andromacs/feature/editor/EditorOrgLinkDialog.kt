package com.example.andromacs.feature.editor

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.example.andromacs.R

/**
 * Outcome dialog of `org-open-at-point` (T-388, S-066 FR-6): why a link was
 * not opened and, for an external one, its address to copy. The app never
 * opens a network URL (ADR-0010), so copying is the only action.
 *
 * Tags: `editor-link-dialog`, `editor-link-copy`, `editor-link-close`.
 */
@Composable
internal fun EditorLinkDialog(
    message: EditorLinkMessage,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Text(
                text = message.text,
                modifier = Modifier.testTag("editor-link-dialog"),
            )
        },
        confirmButton = {
            if (message.copyText != null) {
                TextButton(
                    onClick = onCopy,
                    modifier = Modifier.testTag("editor-link-copy"),
                ) {
                    Text(stringResource(R.string.editor_link_copy))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("editor-link-close"),
            ) {
                Text(stringResource(R.string.editor_link_close))
            }
        },
    )
}
