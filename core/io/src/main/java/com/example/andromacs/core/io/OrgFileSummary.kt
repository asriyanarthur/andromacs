package com.example.andromacs.core.io

/**
 * One `.org` file found by a folder scan (S-002 FR-5, T-018).
 *
 * The scan reads metadata only; file contents are not opened (S-002 §6).
 *
 * @property relativePath path inside the selected folder, `/`-separated,
 *   for example `projects/todo.org`
 * @property displayName file name as reported by the provider
 * @property sizeBytes provider-reported size, `null` when unavailable
 * @property lastModifiedEpochMillis provider-reported mtime, `null` when
 *   unavailable (never used as the sole "content changed" signal)
 * @property documentId SAF document id used to open the content later
 *   (`DocumentsContract.buildDocumentUriUsingTree`); `null` in fakes or when
 *   the provider does not expose it
 */
data class OrgFileSummary(
    val relativePath: String,
    val displayName: String,
    val sizeBytes: Long?,
    val lastModifiedEpochMillis: Long?,
    val documentId: String? = null,
)
