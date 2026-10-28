package com.example.andromacs.feature.files

import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.ScanWarning

/**
 * UI state of the folder setup + scan flow (S-002, T-011…T-013).
 *
 * The real file list screen is T-014; for now [Loaded] carries the scan
 * result so the placeholder can show counts and the future list can reuse it.
 */
sealed interface FolderSetupState {

    /** Restoring the saved folder, validating a pick or scanning. */
    data object Loading : FolderSetupState

    /**
     * No usable folder: either nothing was selected yet, or the saved folder
     * is no longer accessible.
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
     * @param files `.org` files found by the scan (metadata only), sorted by
     *   relative path; empty when the folder has no `.org` files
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
     * @param message provider/exception message for diagnostics; the UI shows
     *   a generic explanation plus this detail
     */
    data class Error(
        val folderUri: String,
        val rootId: String? = null,
        val message: String? = null,
    ) : FolderSetupState
}
