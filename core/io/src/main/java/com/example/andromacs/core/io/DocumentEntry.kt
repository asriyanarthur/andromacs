package com.example.andromacs.core.io

/**
 * One child returned by a document tree source (SAF provider), expressed
 * without Android types so the traversal logic stays in the pure JVM module
 * (ADR-0009, ADR-0011).
 *
 * @property documentId provider-specific stable document id (unique per tree)
 * @property displayName file/folder name as shown to the user
 * @property mimeType provider MIME type; directories use
 *   [MIME_TYPE_DIRECTORY]
 * @property sizeBytes `COLUMN_SIZE` or `null` when the provider does not
 *   report it
 * @property lastModifiedEpochMillis `COLUMN_LAST_MODIFIED` or `null` when the
 *   provider does not report it (mtime is only an auxiliary signal, see
 *   docs/07-file-access-and-sync.md)
 */
data class DocumentEntry(
    val documentId: String,
    val displayName: String,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    val lastModifiedEpochMillis: Long? = null,
) {
    val isDirectory: Boolean
        get() = mimeType == MIME_TYPE_DIRECTORY

    companion object {
        /** `DocumentsContract.Document.MIME_TYPE_DIR`. */
        const val MIME_TYPE_DIRECTORY = "vnd.android.document/directory"
    }
}
