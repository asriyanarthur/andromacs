package com.example.andromacs.feature.editor

import androidx.compose.foundation.layout.Column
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
 * Input dialog of `org-set-property` (T-388, S-066 FR-5): the Emacs pair
 * "Property key" / "Value", applied to the drawer of the headline under the
 * point as ONE buffer edit. The dialog owns nothing durable; a refusal of
 * the pure engine is explained inline and the buffer stays untouched.
 *
 * Tags: `property-key`, `property-value`, `property-run`, `property-cancel`,
 * `property-error`.
 */
@Composable
internal fun EditorPropertyDialog(
    key: String,
    value: String,
    error: Int?,
    onKeyChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
    onRun: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.editor_property_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = key,
                    onValueChange = onKeyChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.editor_property_key)) },
                    textStyle = TextStyle(fontFamily = AppMono),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("property-key"),
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.editor_property_value)) },
                    textStyle = TextStyle(fontFamily = AppMono),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("property-value"),
                )
                if (error != null) {
                    Text(
                        text = stringResource(error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("property-error"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onRun,
                modifier = Modifier.testTag("property-run"),
            ) {
                Text(stringResource(R.string.editor_property_run))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("property-cancel"),
            ) {
                Text(stringResource(R.string.editor_date_picker_cancel))
            }
        },
    )
}
