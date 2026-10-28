package com.example.andromacs.feature.files

import com.example.andromacs.core.io.mirror.MirrorExternalChange
import com.example.andromacs.core.io.mirror.MirrorSyncResult
import com.example.andromacs.core.io.mirror.MirrorSyncWarning

/**
 * UI status of the last mirror sync (S-003, T-019).
 *
 * Informational only: the full "Моя / Внешняя / Копия" dialog is M4. External
 * changes are shown so the user can notice that SAF changed while the mirror
 * was current; the file list itself comes from the SAF scan.
 *
 * @property copiedFiles files added/updated in the mirror
 * @property unchangedFiles files verified unchanged
 * @property deletedFiles files deleted in SAF (mirror copies kept this round)
 * @property externalChanges tracked files changed in SAF (informational)
 * @property warnings unreadable/disappeared files or cleanup problems
 * @property orphansDeleted stale mirror copies removed after a complete sync
 * @property errorMessage sync failure; the file list is still shown
 * @property rootIdMissing no stable folder id, so no mirror could be synced
 */
data class MirrorStatus(
    val copiedFiles: Int = 0,
    val unchangedFiles: Int = 0,
    val deletedFiles: Int = 0,
    val externalChanges: List<MirrorExternalChange> = emptyList(),
    val warnings: List<MirrorSyncWarning> = emptyList(),
    val orphansDeleted: Int = 0,
    val errorMessage: String? = null,
    val rootIdMissing: Boolean = false,
)

internal fun MirrorSyncResult.toMirrorStatus(): MirrorStatus = MirrorStatus(
    copiedFiles = copied.size,
    unchangedFiles = unchanged.size,
    deletedFiles = deleted.size,
    externalChanges = externalChanges,
    warnings = warnings,
    orphansDeleted = orphansDeleted.size,
)
