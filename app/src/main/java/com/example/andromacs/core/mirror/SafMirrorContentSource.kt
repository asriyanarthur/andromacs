package com.example.andromacs.core.mirror

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.mirror.MirrorContentSource
import java.io.IOException
import java.io.InputStream

/**
 * Opens SAF content for the mirror sync (T-018).
 *
 * Uses the `documentId` captured by the scan (T-013) and the selected tree URI.
 * Not verified on a device in the current environment (no Android SDK).
 */
internal class SafMirrorContentSource(
    private val context: Context,
    private val treeUri: Uri,
) : MirrorContentSource {

    override fun open(file: OrgFileSummary): InputStream {
        val documentId = file.documentId
            ?: throw IOException("No document id for ${file.relativePath}")
        val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
        return context.contentResolver.openInputStream(documentUri)
            ?: throw IOException("Cannot open ${file.relativePath}")
    }
}
