package com.example.andromacs.core.io

/**
 * Android-agnostic view of a SAF document tree.
 *
 * The Android implementation wraps one `ContentResolver.query` per directory
 * (ADR-0011); tests use in-memory fakes. Implementations may throw for a
 * directory that cannot be read — [FolderTreeScanner] turns nested-directory
 * failures into warnings and propagates the root failure.
 */
interface DocumentTreeSource {

    /**
     * Lists direct children of [documentId].
     *
     * @throws Exception when the provider cannot enumerate the directory.
     *   [kotlin.coroutines.cancellation.CancellationException] must not be
     *   swallowed by callers.
     */
    fun listChildren(documentId: String): List<DocumentEntry>
}
