package com.example.andromacs.core.io

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException

/**
 * [DocumentTreeSource] backed by `ContentResolver`/`DocumentsContract`
 * (ADR-0011).
 *
 * One query per directory fetches `DOCUMENT_ID`, `DISPLAY_NAME`, `MIME_TYPE`,
 * `SIZE` and `LAST_MODIFIED` for all children at once — much cheaper than
 * `DocumentFile`, which queries every property separately.
 */
internal class SafDocumentTreeSource(
    private val contentResolver: ContentResolver,
    private val treeUri: Uri,
) : DocumentTreeSource {

    override fun listChildren(documentId: String): List<DocumentEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val cursor = contentResolver.query(childrenUri, PROJECTION, null, null, null)
            ?: throw IOException("Document provider returned no cursor for $childrenUri")

        cursor.use { row ->
            val idColumn = row.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameColumn =
                row.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeColumn = row.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeColumn = row.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modifiedColumn = row.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            val entries = ArrayList<DocumentEntry>(row.count)
            while (row.moveToNext()) {
                // A row without id or name cannot be addressed safely; skip it.
                val documentId = row.getStringOrNull(idColumn) ?: continue
                val displayName = row.getStringOrNull(nameColumn) ?: continue
                entries += DocumentEntry(
                    documentId = documentId,
                    displayName = displayName,
                    mimeType = row.getStringOrNull(mimeColumn),
                    sizeBytes = row.getLongOrNull(sizeColumn),
                    lastModifiedEpochMillis = row.getLongOrNull(modifiedColumn),
                )
            }
            return entries
        }
    }

    private companion object {
        val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
    }
}

private fun Cursor.getStringOrNull(columnIndex: Int): String? =
    if (columnIndex >= 0 && !isNull(columnIndex)) getString(columnIndex) else null

private fun Cursor.getLongOrNull(columnIndex: Int): Long? =
    if (columnIndex >= 0 && !isNull(columnIndex)) getLong(columnIndex) else null
