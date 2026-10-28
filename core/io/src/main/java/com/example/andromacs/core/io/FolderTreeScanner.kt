package com.example.andromacs.core.io

import kotlin.coroutines.cancellation.CancellationException

/**
 * Pure breadth-first traversal of a SAF document tree (S-002 FR-4, ADR-0011).
 *
 * Android-agnostic: [DocumentTreeSource] supplies directory listings, so this
 * class is unit-tested on the JVM with in-memory trees.
 *
 * Behaviour:
 * - only `*.org` files (case-insensitive) are returned, hidden/temporary
 *   entries are skipped ([ScanRules]);
 * - directories are traversed unless hidden/temporary; a directory named
 *   `foo.org` is still a directory;
 * - a document id is visited at most once (cycle protection); a repeated id
 *   produces a warning instead of an infinite loop;
 * - a nested directory that cannot be read produces a [ScanWarning] and the
 *   scan continues; a failure to read the **root** is propagated, because
 *   there is nothing to scan;
 * - [checkCancelled] is called before every directory and every entry; it may
 *   throw [CancellationException], which is never swallowed;
 * - the result is sorted by [OrgFileSummary.relativePath] for deterministic
 *   UI/tests, independent of provider ordering.
 */
class FolderTreeScanner(private val source: DocumentTreeSource) {

    fun scan(
        rootDocumentId: String,
        checkCancelled: () -> Unit = {},
        onProgress: (ScanProgress) -> Unit = {},
    ): ScanResult {
        val files = mutableListOf<OrgFileSummary>()
        val warnings = mutableListOf<ScanWarning>()
        val visitedDocumentIds = mutableSetOf<String>()
        val pendingDirectories = ArrayDeque<PendingDirectory>()
        pendingDirectories.addLast(PendingDirectory(rootDocumentId, relativePath = ""))
        var directoriesVisited = 0

        while (pendingDirectories.isNotEmpty()) {
            checkCancelled()
            val directory = pendingDirectories.removeFirst()

            if (!visitedDocumentIds.add(directory.documentId)) {
                // A provider returned the same document id twice (or a cycle).
                warnings += ScanWarning(
                    relativePath = directory.relativePath,
                    reason = "directory already visited (cycle protection)",
                )
                continue
            }

            val children = try {
                source.listChildren(directory.documentId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (directory.relativePath.isEmpty()) {
                    // Root unreadable: report a scan error, not an empty folder.
                    throw error
                }
                warnings += ScanWarning(
                    relativePath = directory.relativePath,
                    reason = error.message ?: error.javaClass.simpleName,
                )
                continue
            }

            directoriesVisited++

            for (entry in children) {
                checkCancelled()
                if (entry.isDirectory) {
                    if (!ScanRules.shouldEnterDirectory(entry.displayName)) continue
                    val childPath = ScanPath.childPath(directory.relativePath, entry.displayName)
                        ?: continue
                    pendingDirectories.addLast(
                        PendingDirectory(
                            documentId = entry.documentId,
                            relativePath = childPath,
                        ),
                    )
                } else {
                    if (!ScanRules.shouldIncludeFile(entry.displayName)) continue
                    val childPath = ScanPath.childPath(directory.relativePath, entry.displayName)
                        ?: continue
                    files += OrgFileSummary(
                        relativePath = childPath,
                        displayName = entry.displayName,
                        sizeBytes = entry.sizeBytes,
                        lastModifiedEpochMillis = entry.lastModifiedEpochMillis,
                        documentId = entry.documentId,
                    )
                }
            }

            onProgress(ScanProgress(directoriesVisited, files.size))
        }

        return ScanResult(
            files = files.sortedBy { file -> file.relativePath },
            warnings = warnings,
        )
    }

    private data class PendingDirectory(
        val documentId: String,
        val relativePath: String,
    )
}
