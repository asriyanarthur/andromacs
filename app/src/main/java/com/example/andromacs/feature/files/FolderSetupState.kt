package com.example.andromacs.feature.files

/**
 * UI state of the folder setup flow (S-002, T-011).
 *
 * States are deliberately tiny for now; the file list (T-014) will add its own
 * states instead of overloading these.
 */
sealed interface FolderSetupState {

    /** Restoring the saved folder or validating a freshly picked one. */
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
     * A folder is selected and its tree is accessible.
     *
     * @param rootId stable tree document id (`primary:Org`, …) persisted as
     *   `folder_root_id`; `null` when it could not be derived — the folder is
     *   then identified by [folderUri] only (T-012 safe default).
     */
    data class Loaded(
        val folderUri: String,
        val rootId: String? = null,
    ) : FolderSetupState
}
