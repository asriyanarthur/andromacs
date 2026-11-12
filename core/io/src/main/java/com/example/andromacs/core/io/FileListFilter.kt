package com.example.andromacs.core.io

/**
 * Pure filtering of the scanned file list (S-020 FR-A9, T-112).
 *
 * An empty (or whitespace-only) [query] keeps the whole list. Otherwise a file
 * is kept when the query occurs in its [OrgFileSummary.displayName] **or** its
 * [OrgFileSummary.relativePath], case-insensitively. The input order is
 * preserved — presentation sorting stays with [OrgFileSorting].
 */
object FileListFilter {

    fun filter(files: List<OrgFileSummary>, query: String): List<OrgFileSummary> {
        val needle = query.trim()
        if (needle.isEmpty()) return files
        return files.filter { file ->
            file.displayName.contains(needle, ignoreCase = true) ||
                file.relativePath.contains(needle, ignoreCase = true)
        }
    }
}
