package com.example.andromacs.core.mirror

import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.mirror.MirrorSyncResult

/**
 * Mirror sync as seen by the ViewModel (T-019).
 *
 * The caller already scanned the folder (T-013) and passes the result, so the
 * scan is not repeated. Implemented by [SafMirrorSyncEngine]; tests use a fake.
 *
 * @param scanComplete `false` when the scan had unreadable directories; the
 *   engine then does not treat missing files as DELETED and skips orphan
 *   cleanup.
 */
interface FolderSync {
    suspend fun sync(
        folderUri: String,
        rootId: String,
        files: List<OrgFileSummary>,
        scanComplete: Boolean,
    ): MirrorSyncResult
}