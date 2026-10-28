package com.example.andromacs.core.io

/**
 * Pure diff between two directory snapshots keyed by relative path.
 *
 * Semantics (docs/07-file-access-and-sync.md):
 * - content (sha256 + size) decides MODIFIED;
 * - an mtime-only change with identical content is UNCHANGED — the mirror
 *   must NOT copy such a file;
 * - DELETED is reported when a path disappears from [current];
 * - ADDED when a path appears in [current] only.
 *
 * Deterministic: the result is sorted by relative path.
 */
object FileChangeDetector {

    fun detect(
        previous: Map<String, FileFingerprint>,
        current: Map<String, FileFingerprint>,
    ): List<FileChange> {
        val changes = mutableListOf<FileChange>()

        for ((path, newFingerprint) in current) {
            val oldFingerprint = previous[path]
            val type = when {
                oldFingerprint == null -> ChangeType.ADDED
                oldFingerprint.sameContent(newFingerprint) -> ChangeType.UNCHANGED
                else -> ChangeType.MODIFIED
            }
            changes += FileChange(type, path, oldFingerprint, newFingerprint)
        }

        for (path in previous.keys) {
            if (path !in current) {
                changes += FileChange(ChangeType.DELETED, path, previous[path], null)
            }
        }

        return changes.sortedBy { it.relativePath }
    }

    /**
     * True when the mirror needs to (re-)copy this file:
     * new file, or content actually changed. An mtime-only change returns false.
     */
    fun needsCopy(old: FileFingerprint?, new: FileFingerprint): Boolean =
        old == null || !old.sameContent(new)
}
