package com.example.andromacs.feature.files

import com.example.andromacs.core.io.FolderAccessProblem
import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.ScanProgress
import com.example.andromacs.core.io.ScanWarning

/**
 * UI state of the folder setup + file list flow (S-002, T-011…T-014).
 *
 * One state machine owns the folder selection, scan and list until navigation
 * to the outline/editor exists (M3); see docs/tasks/T-014-file-list-screen.md.
 */
sealed interface FolderSetupState {

    /**
     * Restoring the saved folder, validating a pick or scanning.
     *
     * @param progress per-directory progress once the scan has started;
     *   `null` while only restoring/validating
     */
    data class Loading(val progress: ScanProgress? = null) : FolderSetupState

    /**
     * No usable folder: nothing was selected yet, or the last pick could not
     * be persisted/queried. A previously selected folder that became
     * inaccessible is [FolderUnavailable], not this state.
     *
     * @param accessFailed `true` when the last pick could not be persisted or
     *   queried, so the UI can explain why nothing changed.
     */
    data class NoFolder(val accessFailed: Boolean = false) : FolderSetupState

    /**
     * The folder is selected, accessible and the scan has finished.
     *
     * @param rootId stable tree document id (`primary:Org`, …); `null` when it
     *   could not be derived — the folder is then identified by [folderUri]
     * @param files `.org` files found by the scan (metadata only), ordered
     *   newest first ([com.example.andromacs.core.io.OrgFileSorting]); empty
     *   when the folder has no `.org` files
     * @param lastScanAtEpochMillis timestamp of the successful scan shown in
     *   the UI; it stays set even if persisting it to DataStore failed. `null`
     *   only when no scan has completed yet.
     * @param warnings directories that could not be read; the scan still
     *   succeeded for the rest of the tree
     */
    data class Loaded(
        val folderUri: String,
        val rootId: String? = null,
        val files: List<OrgFileSummary> = emptyList(),
        val lastScanAtEpochMillis: Long? = null,
        val warnings: List<ScanWarning> = emptyList(),
    ) : FolderSetupState

    /**
     * The folder is selected and accessible, but the scan failed (for example
     * the root cannot be read or the uri is malformed).
     *
     * Access-related failures (revoked permission, deleted folder, provider
     * errors) use [FolderUnavailable] instead.
     *
     * @param message provider/exception message for diagnostics; the UI shows
     *   a generic explanation plus this detail
     */
    data class Error(
        val folderUri: String,
        val rootId: String? = null,
        val message: String? = null,
    ) : FolderSetupState

    /**
     * A folder was selected earlier but cannot be used now: the persisted
     * permission was revoked, the folder/volume is gone, or the provider
     * failed (S-002 US-19, T-015).
     *
     * The saved selection (`folder_uri`, `folder_root_id`, `last_scan_at`) is
     * intentionally kept (OQ-011): unavailability may be temporary, and files
     * or settings are never deleted here.
     */
    data class FolderUnavailable(
        val folderUri: String,
        val rootId: String? = null,
        val problem: FolderAccessProblem,
    ) : FolderSetupState
}
