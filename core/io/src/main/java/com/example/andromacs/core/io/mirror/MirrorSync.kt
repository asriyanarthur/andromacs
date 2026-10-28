package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.FileChange
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.OrgFileSummary
import java.io.InputStream

/**
 * Opens SAF content for a scanned file (T-018).
 *
 * Implemented by the Android layer (`contentResolver.openInputStream` on the
 * document URI); tests use an in-memory source. The returned stream is owned
 * by the caller ([MirrorSyncEngine] closes it after staging) and may throw
 * when the file disappeared or the provider denied access.
 */
fun interface MirrorContentSource {
    fun open(file: OrgFileSummary): InputStream
}

/** Non-fatal problem during a mirror sync (unreadable/disappeared file). */
data class MirrorSyncWarning(
    val relativePath: String,
    val reason: String,
)

/**
 * A file that existed in the manifest and changed in SAF since the last sync.
 *
 * This is the "external change" half of a future conflict (docs/07 also
 * requires a dirty local state for a full conflict). T-019 will apply the
 * user-facing policy; the sync engine only records the fact.
 */
data class MirrorExternalChange(
    val relativePath: String,
    val previous: FileFingerprint,
    val current: FileFingerprint,
)

/** Per-file sync progress (T-020/UI). */
data class MirrorSyncProgress(
    val processedFiles: Int,
    val totalFiles: Int,
    val copiedFiles: Int,
    val currentPath: String?,
)

/**
 * Result of one mirror sync.
 *
 * @property changes full diff (ADDED/MODIFIED/UNCHANGED/DELETED) with actual
 *   current fingerprints
 * @property copied files committed to the mirror, with revisions assigned by
 *   [FileStateStore]
 * @property unchanged paths whose content was verified unchanged (metadata
 *   fast path or hash match)
 * @property deleted paths removed from the manifest; their mirror files are
 *   intentionally **kept** on disk until T-019 decides the deletion policy
 * @property externalChanges MODIFIED files that were already tracked (SAF
 *   changed since the last sync)
 * @property warnings skipped files (unreadable/disappeared) and unsafe scan
 *   paths
 * @property orphansDeleted stale mirror files removed after a complete sync
 *   (not in the manifest and not freshly deleted); empty for incomplete scans
 */
data class MirrorSyncResult(
    val changes: List<FileChange>,
    val copied: List<TrackedFile>,
    val unchanged: List<String>,
    val deleted: List<String>,
    val externalChanges: List<MirrorExternalChange>,
    val warnings: List<MirrorSyncWarning>,
    val orphansDeleted: List<String> = emptyList(),
)
