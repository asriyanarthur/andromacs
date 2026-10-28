package com.example.andromacs.core.io

/**
 * Presentation ordering for scanned `.org` files (S-002 US-02, T-014).
 *
 * Contract:
 * - newest `lastModifiedEpochMillis` first;
 * - files without provider-reported mtime go **last**;
 * - ties (including missing mtimes) are ordered by [OrgFileSummary.relativePath]
 *   ascending, so the order is deterministic and `LazyColumn` keys stay stable.
 *
 * The scan itself returns a path-sorted list for deterministic tests; the UI
 * applies this comparator.
 */
object OrgFileSorting {

    val lastModifiedDescending: Comparator<OrgFileSummary> = Comparator { first, second ->
        val firstModified = first.lastModifiedEpochMillis ?: Long.MIN_VALUE
        val secondModified = second.lastModifiedEpochMillis ?: Long.MIN_VALUE
        if (firstModified != secondModified) {
            secondModified.compareTo(firstModified)
        } else {
            first.relativePath.compareTo(second.relativePath)
        }
    }

    fun sorted(files: List<OrgFileSummary>): List<OrgFileSummary> =
        files.sortedWith(lastModifiedDescending)
}
