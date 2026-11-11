package com.example.andromacs.core.mirror

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.AtomicReplaceOutcome
import com.example.andromacs.core.io.save.ExternalWriteResult
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveException
import com.example.andromacs.core.io.save.SaveExternalFile
import com.example.andromacs.core.io.save.decideAtomicReplace
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/**
 * SAF implementation of [SaveExternalFile] through `DocumentsContract`
 * (S-005 FR-2/FR-3, T-029).
 *
 * **Not verified on a device** in the current no-SDK environment. Strategy:
 * 1. create a sibling temp document, write the new bytes there;
 * 2. best-effort `renameDocument(temp, originalName)` (atomic replace where a
 *    provider supports it), then verify the resulting display name — providers
 *    like DocumentsUI silently create `demo (1).org` instead of replacing
 *    (T-105);
 * 3. if the rename did not replace the original (unsupported/failed/duplicate),
 *    delete the temp document and write directly with
 *    `openOutputStream(uri, "wt")`. The mirror copy written by [SavePipeline]
 *    is the recovery backup in this fallback.
 *
 * The document is resolved by walking the relative path from the tree root
 * using one cursor query per directory (ADR-0011).
 */
internal class SafExternalFile(
    context: Context,
    private val treeUri: Uri,
    private val relativePath: String,
) : SaveExternalFile {

    private val resolver: ContentResolver = context.contentResolver

    override fun currentFingerprint(): FileFingerprint? {
        val target = resolveTarget() ?: return null
        return try {
            val input = resolver.openInputStream(documentUri(target.documentId))
                ?: throw IOException("Cannot open ${target.name}")
            input.use { stream ->
                FileFingerprint.ofStream(stream, lastModifiedEpochMillis = target.lastModified)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (missing: FileNotFoundException) {
            null
        } catch (denied: SecurityException) {
            throw SaveException(SaveErrorCode.PERMISSION_DENIED, denied.message, denied)
        } catch (error: IOException) {
            throw SaveException(SaveErrorCode.PROVIDER_ERROR, error.message, error)
        }
    }

    override fun readCurrentBytes(): ByteArray? {
        val target = resolveTarget() ?: return null
        return try {
            val input = resolver.openInputStream(documentUri(target.documentId))
                ?: throw IOException("Cannot open ${target.name}")
            input.use { stream -> stream.readBytes() }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (missing: FileNotFoundException) {
            null
        } catch (denied: SecurityException) {
            throw SaveException(SaveErrorCode.PERMISSION_DENIED, denied.message, denied)
        } catch (error: IOException) {
            throw SaveException(SaveErrorCode.PROVIDER_ERROR, error.message, error)
        }
    }

    override fun copyExists(fileName: String): Boolean {
        return try {
            val parentId = resolveParent() ?: throw SaveException(
                SaveErrorCode.FILE_MISSING,
                "Parent folder is missing for $relativePath",
            )
            findChild(parentId, fileName) != null
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: SaveException) {
            throw error
        } catch (denied: SecurityException) {
            throw SaveException(SaveErrorCode.PERMISSION_DENIED, denied.message, denied)
        } catch (error: IOException) {
            throw SaveException(SaveErrorCode.PROVIDER_ERROR, error.message, error)
        }
    }

    override fun createCopy(fileName: String, bytes: ByteArray): String {
        return try {
            val parentId = resolveParent() ?: throw SaveException(
                SaveErrorCode.FILE_MISSING,
                "Parent folder is missing for $relativePath",
            )
            val parentUri = documentUri(parentId)
            val targetMime = resolveTarget()?.mimeType ?: "text/plain"
            val copyUri = DocumentsContract.createDocument(
                resolver,
                parentUri,
                targetMime,
                fileName,
            ) ?: throw IOException("Cannot create conflict copy $fileName")
            writeBytes(copyUri, bytes)
            fileName
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: SaveException) {
            throw error
        } catch (denied: SecurityException) {
            throw SaveException(SaveErrorCode.PERMISSION_DENIED, denied.message, denied)
        } catch (missing: FileNotFoundException) {
            throw SaveException(SaveErrorCode.FILE_MISSING, missing.message, missing)
        } catch (error: IOException) {
            throw SaveException(SaveErrorCode.PROVIDER_ERROR, error.message, error)
        } catch (error: Exception) {
            throw SaveException(SaveErrorCode.PROVIDER_ERROR, error.message, error)
        }
    }

    override fun create(bytes: ByteArray): ExternalWriteResult {
        return try {
            val parentId = resolveParent() ?: throw SaveException(
                SaveErrorCode.FILE_MISSING,
                "Parent folder is missing for $relativePath",
            )
            val name = relativePath.substringAfterLast('/')
            val createdUri = DocumentsContract.createDocument(
                resolver,
                documentUri(parentId),
                "text/plain",
                name,
            ) ?: throw IOException("Cannot create $relativePath")
            writeBytes(createdUri, bytes)
            ExternalWriteResult(usedFallback = false)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: SaveException) {
            throw error
        } catch (denied: SecurityException) {
            throw SaveException(SaveErrorCode.PERMISSION_DENIED, denied.message, denied)
        } catch (missing: FileNotFoundException) {
            throw SaveException(SaveErrorCode.FILE_MISSING, missing.message, missing)
        } catch (error: IOException) {
            throw SaveException(SaveErrorCode.PROVIDER_ERROR, error.message, error)
        } catch (error: Exception) {
            throw SaveException(SaveErrorCode.PROVIDER_ERROR, error.message, error)
        }
    }

    override fun write(bytes: ByteArray): ExternalWriteResult {
        val target = resolveTarget()
            ?: throw SaveException(SaveErrorCode.FILE_MISSING, "External file is missing: $relativePath")

        val parentUri = documentUri(target.parentId)
        val tempName = "${target.name}.tmp-${UUID.randomUUID()}"
        var tempUri: Uri? = null

        try {
            tempUri = DocumentsContract.createDocument(
                resolver,
                parentUri,
                target.mimeType,
                tempName,
            ) ?: throw IOException("Cannot create temp document for ${target.name}")
            val createdTemp = tempUri
                ?: throw IOException("Cannot create temp document for ${target.name}")

            writeBytes(createdTemp, bytes)

            val renamedUri = tryRename(createdTemp, target.name)
            if (renamedUri != null) {
                val renamedId = runCatching {
                    DocumentsContract.getDocumentId(renamedUri)
                }.getOrNull()
                val resultingName = renamedId?.let {
                    runCatching { displayNameOfChild(target.parentId, it) }.getOrNull()
                }

                if (decideAtomicReplace(target.name, resultingName) == AtomicReplaceOutcome.REPLACED) {
                    tempUri = null
                    return ExternalWriteResult(usedFallback = false)
                }

                // The provider created a duplicate instead of replacing (T-105):
                // delete the renamed temp document, but never the original one
                // (and never when its identity is unknown).
                if (renamedId != null && renamedId != target.documentId) {
                    deleteDocument(renamedUri)
                }
                tempUri = null
            } else {
                deleteDocument(createdTemp)
                tempUri = null
            }

            writeBytes(documentUri(target.documentId), bytes)
            return ExternalWriteResult(usedFallback = true)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (denied: SecurityException) {
            throw SaveException(SaveErrorCode.PERMISSION_DENIED, denied.message, denied)
        } catch (missing: FileNotFoundException) {
            throw SaveException(SaveErrorCode.FILE_MISSING, missing.message, missing)
        } catch (error: IOException) {
            throw SaveException(SaveErrorCode.PROVIDER_ERROR, error.message, error)
        } catch (error: SaveException) {
            throw error
        } catch (error: Exception) {
            throw SaveException(SaveErrorCode.PROVIDER_ERROR, error.message, error)
        } finally {
            tempUri?.let { uri -> deleteDocument(uri) }
        }
    }

    private fun writeBytes(uri: Uri, bytes: ByteArray) {
        val output = resolver.openOutputStream(uri, "wt")
            ?: throw IOException("Cannot open output for $uri")
        output.use { stream ->
            stream.write(bytes)
            stream.flush()
        }
    }

    /**
     * Best-effort atomic replace. Providers that cannot rename over an
     * existing document may throw, return `null`, or (DocumentsUI) silently
     * create a de-duplicated duplicate — [write] verifies the resulting name
     * with [decideAtomicReplace].
     */
    private fun tryRename(tempUri: Uri, originalName: String): Uri? =
        try {
            DocumentsContract.renameDocument(resolver, tempUri, originalName)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            null
        }

    /** Display name of [documentId] among the children of [parentId], if any. */
    private fun displayNameOfChild(parentId: String, documentId: String): String? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val cursor = resolver.query(childrenUri, PROJECTION, null, null, null)
            ?: return null
        cursor.use { rows ->
            val idColumn = rows.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
            val nameColumn = rows.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
            while (rows.moveToNext()) {
                if (rows.getString(idColumn) == documentId) {
                    return rows.getString(nameColumn)
                }
            }
        }
        return null
    }

    private fun deleteDocument(uri: Uri) {
        runCatching { DocumentsContract.deleteDocument(resolver, uri) }
    }

    private fun resolveTarget(): DocumentRef? {
        try {
            val segments = relativePath.split('/').filter { segment -> segment.isNotEmpty() }
            if (segments.isEmpty()) return null

            var parentId = DocumentsContract.getTreeDocumentId(treeUri)
            for ((index, segment) in segments.withIndex()) {
                val child = findChild(parentId, segment) ?: return null
                val isDirectory = child.mimeType == Document.MIME_TYPE_DIR
                if (index < segments.lastIndex) {
                    if (!isDirectory) return null
                    parentId = child.documentId
                } else {
                    if (isDirectory) return null
                    return child.copy(parentId = parentId)
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (denied: SecurityException) {
            throw SaveException(SaveErrorCode.PERMISSION_DENIED, denied.message, denied)
        } catch (error: Exception) {
            throw SaveException(SaveErrorCode.PROVIDER_ERROR, error.message, error)
        }
        return null
    }

    private fun resolveParent(): String? {
        try {
            val segments = relativePath.split('/').filter { segment -> segment.isNotEmpty() }
            if (segments.isEmpty()) return null
            var parentId = DocumentsContract.getTreeDocumentId(treeUri)
            for (index in 0 until segments.lastIndex) {
                val child = findChild(parentId, segments[index]) ?: return null
                if (child.mimeType != Document.MIME_TYPE_DIR) return null
                parentId = child.documentId
            }
            return parentId
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (denied: SecurityException) {
            throw SaveException(SaveErrorCode.PERMISSION_DENIED, denied.message, denied)
        } catch (error: Exception) {
            throw SaveException(SaveErrorCode.PROVIDER_ERROR, error.message, error)
        }
    }

    private fun findChild(parentId: String, name: String): DocumentRef? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val cursor = resolver.query(childrenUri, PROJECTION, null, null, null)
            ?: throw IOException("Cannot query children of $parentId")

        cursor.use { rows ->
            val idColumn = rows.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
            val nameColumn = rows.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
            val mimeColumn = rows.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)
            val sizeColumn = rows.getColumnIndexOrThrow(Document.COLUMN_SIZE)
            val mtimeColumn = rows.getColumnIndexOrThrow(Document.COLUMN_LAST_MODIFIED)

            while (rows.moveToNext()) {
                if (rows.getString(nameColumn) != name) continue
                return DocumentRef(
                    documentId = rows.getString(idColumn),
                    name = name,
                    mimeType = rows.getString(mimeColumn) ?: "text/plain",
                    sizeBytes = if (rows.isNull(sizeColumn)) null else rows.getLong(sizeColumn),
                    lastModified = if (rows.isNull(mtimeColumn)) null else rows.getLong(mtimeColumn),
                    parentId = parentId,
                )
            }
        }
        return null
    }

    private fun documentUri(documentId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)

    private data class DocumentRef(
        val documentId: String,
        val name: String,
        val mimeType: String,
        val sizeBytes: Long?,
        val lastModified: Long?,
        val parentId: String,
    )

    private companion object {
        val PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
    }
}
