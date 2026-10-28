package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.FileFingerprint

/**
 * State of one file in the private mirror (docs/06-data-model.md, S-003 FR-3).
 *
 * @property relativePath path inside the selected folder, `/`-separated and
 *   already validated by [com.example.andromacs.core.io.ScanPath]
 * @property fingerprint content hash/size and the last known SAF mtime
 * @property revision monotonically increasing mirror revision assigned by
 *   [FileStateStore] when the app writes/records the file (starts at 1)
 * @property syncedAtEpochMillis when the mirror copy/state was last updated
 */
data class TrackedFile(
    val relativePath: String,
    val fingerprint: FileFingerprint,
    val revision: Long,
    val syncedAtEpochMillis: Long,
)

/**
 * Immutable snapshot of the mirror manifest.
 *
 * @property nextRevision next revision to assign; persisted so revisions keep
 *   growing across restarts (a missing/corrupt manifest restarts at 1 — the
 *   mirror is rebuildable, see S-003 FR-8)
 * @property files tracked files keyed by relative path
 */
data class FileState(
    val nextRevision: Long = 1L,
    val files: Map<String, TrackedFile> = emptyMap(),
) {
    operator fun get(relativePath: String): TrackedFile? = files[relativePath]
}

/**
 * Input for [FileStateStore.upsert]: the store owns the revision counter, so
 * callers provide only new content metadata and the sync timestamp.
 */
data class FileStateUpdate(
    val relativePath: String,
    val fingerprint: FileFingerprint,
    val syncedAtEpochMillis: Long,
)
