package com.example.andromacs.core.io

/**
 * Scans a selected SAF folder for `.org` files (S-002 FR-4/FR-7/FR-8).
 *
 * Kept behind an interface so [com.example.andromacs.feature.files.FolderSetupViewModel]
 * can be tested on the JVM with a fake; the Android implementation is
 * [SafFolderScanner] (ADR-0011).
 */
interface FolderScanner {

    /**
     * Recursively scans [folderUri].
     *
     * @param rootId previously persisted tree document id (`folder_root_id`);
     *   when `null` the implementation derives it from [folderUri]
     * @param onProgress called after every processed directory; may be invoked
     *   on a background thread
     * @return found files and per-directory warnings; never contains file
     *   contents (metadata only)
     * @throws Exception when the root folder cannot be read at all or the
     *   folder uri is invalid. Nested directory failures are returned as
     *   [ScanWarning]s instead.
     */
    suspend fun scan(
        folderUri: String,
        rootId: String?,
        onProgress: (ScanProgress) -> Unit = {},
    ): ScanResult
}
