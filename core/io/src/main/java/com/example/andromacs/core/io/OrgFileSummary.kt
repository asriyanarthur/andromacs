package com.example.andromacs.core.io

/**
 * One `.org` file found by a folder scan (S-002 FR-5).
 *
 * The scan reads metadata only; file contents are not opened (S-002 §6).
 *
 * @property relativePath path inside the selected folder, `/`-separated,
 *   for example `projects/todo.org`
 * @property displayName file name as reported by the provider
 * @property sizeBytes provider-reported size, `null` when unavailable
 * @property lastModifiedEpochMillis provider-reported mtime, `null` when
 *   unavailable (never used as the sole "content changed" signal)
 */
data class OrgFileSummary(
    val relativePath: String,
    val displayName: String,
    val sizeBytes: Long?,
    val lastModifiedEpochMillis: Long?,
)
