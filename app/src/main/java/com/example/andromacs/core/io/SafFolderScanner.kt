package com.example.andromacs.core.io

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Android implementation of [FolderScanner] (S-002 FR-4/FR-8, ADR-0011).
 *
 * The whole scan runs on [Dispatchers.IO]; the pure traversal lives in
 * [FolderTreeScanner] so filtering/paths are unit-tested on the JVM.
 *
 * Not verified on a device in the current environment (no Android SDK);
 * see docs/tasks/T-013-saf-scan.md.
 */
class SafFolderScanner(private val context: Context) : FolderScanner {

    override suspend fun scan(
        folderUri: String,
        rootId: String?,
        onProgress: (ScanProgress) -> Unit,
    ): ScanResult = withContext(Dispatchers.IO) {
        val treeUri = Uri.parse(folderUri)
        require(treeUri.scheme == ContentResolver.SCHEME_CONTENT) {
            "Folder uri is not a content uri: $folderUri"
        }
        val treeDocumentId = (rootId ?: DocumentsContract.getTreeDocumentId(treeUri))
            .takeUnless { it.isBlank() }
            ?: throw IllegalArgumentException("Empty tree document id for $folderUri")

        val cancellationContext = coroutineContext
        val source = SafDocumentTreeSource(context.contentResolver, treeUri)
        FolderTreeScanner(source).scan(
            rootDocumentId = treeDocumentId,
            checkCancelled = { cancellationContext.ensureActive() },
            onProgress = onProgress,
        )
    }
}
