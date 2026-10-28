package com.example.andromacs.feature.files

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.FolderAccessProblem
import com.example.andromacs.core.io.mirror.MirrorExternalChange
import com.example.andromacs.core.mirror.MirrorStatus

/**
 * Informational mirror status for the file list (S-003, T-019).
 *
 * External changes can be expanded to show old/new fingerprint details. This
 * screen never offers "Моя / Внешняя / Копия" actions — the full conflict
 * dialog is M4 (S-005); the mirror is derived from SAF and is updated by sync.
 */
@Composable
fun MirrorStatusSection(
    status: MirrorStatus,
    modifier: Modifier = Modifier,
) {
    if (status.rootIdMissing) {
        Text(
            text = stringResource(R.string.mirror_status_no_root_id),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = modifier.fillMaxWidth(),
        )
        return
    }

    val folderProblem = status.folderProblem
    if (folderProblem != null) {
        Column(modifier = modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.mirror_status_folder_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                text = folderProblemText(folderProblem),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val error = status.errorMessage
    if (error != null) {
        Column(modifier = modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.mirror_status_error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        return
    }

    var externalExpanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        if (status.copiedFiles == 0 &&
            status.deletedFiles == 0 &&
            status.externalChanges.isEmpty()
        ) {
            Text(
                text = stringResource(R.string.mirror_status_current, status.unchangedFiles),
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            Text(
                text = stringResource(
                    R.string.mirror_status_counts,
                    status.copiedFiles,
                    status.unchangedFiles,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (status.deletedFiles > 0) {
            Text(
                text = stringResource(R.string.mirror_status_deleted, status.deletedFiles),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (status.orphansDeleted > 0) {
            Text(
                text = stringResource(R.string.mirror_status_orphans, status.orphansDeleted),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (status.warnings.isNotEmpty()) {
            Text(
                text = stringResource(R.string.mirror_status_warnings, status.warnings.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (status.externalChanges.isNotEmpty()) {
            TextButton(
                onClick = { externalExpanded = !externalExpanded },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    text = stringResource(
                        if (externalExpanded) {
                            R.string.mirror_status_external_hide
                        } else {
                            R.string.mirror_status_external_show
                        },
                        status.externalChanges.size,
                    ),
                )
            }
            if (externalExpanded) {
                for (change in status.externalChanges) {
                    MirrorExternalChangeRow(change)
                }
            }
        }
    }
}

@Composable
private fun MirrorExternalChangeRow(change: MirrorExternalChange) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, bottom = 6.dp),
    ) {
        Text(
            text = change.relativePath,
            style = MaterialTheme.typography.labelLarge,
        )
        Text(
            text = stringResource(
                R.string.mirror_external_previous,
                shortHash(change.previous),
                formatSize(context, change.previous.sizeBytes),
                formatTime(change.previous.lastModifiedEpochMillis),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(
                R.string.mirror_external_current,
                shortHash(change.current),
                formatSize(context, change.current.sizeBytes),
                formatTime(change.current.lastModifiedEpochMillis),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun shortHash(fingerprint: FileFingerprint): String =
    fingerprint.sha256Hex.take(12) + "…"

@Composable
private fun folderProblemText(problem: FolderAccessProblem): String = stringResource(
    when (problem) {
        FolderAccessProblem.PERMISSION_DENIED -> R.string.folder_unavailable_permission_denied
        FolderAccessProblem.FOLDER_MISSING -> R.string.folder_unavailable_missing
        FolderAccessProblem.PROVIDER_ERROR -> R.string.folder_unavailable_provider_error
    },
)

private fun formatSize(context: Context, bytes: Long): String =
    Formatter.formatShortFileSize(context, bytes)

private fun formatTime(epochMillis: Long?): String =
    if (epochMillis == null) {
        "—"
    } else {
        DateUtils.getRelativeTimeSpanString(
            epochMillis,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        ).toString()
    }
