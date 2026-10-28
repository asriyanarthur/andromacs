package com.example.andromacs.core.io

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * SAF implementation of [FolderAccess] (ADR-0002).
 *
 * Uses framework `DocumentsContract` instead of `androidx.documentfile`'s
 * `DocumentFile` (ADR-0011): the scan needs one cursor query per directory to
 * read all metadata at once, while `DocumentFile` issues a query per property
 * (`name`, `length`, `lastModified`).
 */
class SafFolderAccess(private val context: Context) : FolderAccess {

    override suspend fun treeDocumentId(uri: String): String? = withContext(Dispatchers.IO) {
        val treeUri = parseContentUri(uri) ?: return@withContext null
        try {
            DocumentsContract.getTreeDocumentId(treeUri)
                .takeUnless { it.isBlank() }
        } catch (security: SecurityException) {
            null
        } catch (illegal: IllegalArgumentException) {
            null
        }
    }

    override suspend fun persistPermission(uri: String): Boolean = withContext(Dispatchers.IO) {
        val treeUri = parseContentUri(uri) ?: return@withContext false
        if (tryTakePersistable(treeUri, READ_WRITE_FLAGS)) {
            return@withContext true
        }
        // Some providers only grant read access (S-002 edge case). Persist the
        // narrower grant instead of failing the whole selection.
        tryTakePersistable(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    override suspend fun checkAccess(uri: String): FolderAccessCheck = withContext(Dispatchers.IO) {
        val treeUri = parseContentUri(uri)
            ?: return@withContext FolderAccessCheck.Inaccessible(FolderAccessProblem.FOLDER_MISSING)

        if (!hasPersistedReadPermission(treeUri)) {
            return@withContext FolderAccessCheck.Inaccessible(FolderAccessProblem.PERMISSION_DENIED)
        }

        try {
            val documentId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
            val cursor = context.contentResolver.query(
                childrenUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null,
            ) ?: return@withContext FolderAccessCheck.Inaccessible(FolderAccessProblem.PROVIDER_ERROR)
            cursor.use {
                // An empty folder returns no rows but still proves access.
                it.moveToFirst()
            }
            FolderAccessCheck.Accessible
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            FolderAccessErrors.inaccessible(error)
                ?: FolderAccessCheck.Inaccessible(FolderAccessProblem.PROVIDER_ERROR)
        }
    }

    private fun parseContentUri(uri: String): Uri? =
        runCatching { Uri.parse(uri) }
            .getOrNull()
            ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT && it.authority != null }

    private fun tryTakePersistable(uri: Uri, flags: Int): Boolean =
        try {
            context.contentResolver.takePersistableUriPermission(uri, flags)
            true
        } catch (security: SecurityException) {
            false
        } catch (illegal: IllegalArgumentException) {
            false
        }

    private fun hasPersistedReadPermission(treeUri: Uri): Boolean =
        context.contentResolver.persistedUriPermissions.any { permission ->
            permission.isReadPermission && sameUri(permission.uri, treeUri)
        }

    private fun sameUri(first: Uri, second: Uri): Boolean =
        first.toString().trimEnd('/') == second.toString().trimEnd('/')

    private companion object {
        /** S-002 FR-2: READ|WRITE persistable grant (with a read-only fallback). */
        val READ_WRITE_FLAGS: Int =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
