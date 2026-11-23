package com.example.andromacs.core.io

/**
 * Pure filtering of the scanned file list (S-020 FR-A9, T-112).
 *
 * An empty (or whitespace-only) [query] keeps the whole list. Otherwise a file
 * is kept when the query occurs in its [OrgFileSummary.displayName] **or** its
 * [OrgFileSummary.relativePath], case-insensitively. The input order is
 * preserved — presentation sorting stays with [OrgFileSorting].
 *
 * The name-or-path predicate is shared with the buffer section of the drawer
 * (S-041 FR-B2 ред. M54 dogfood, T-242): [matches] is the single pure rule used
 * for both files and buffers, so `*Occur*` matches «occur» the same way a file
 * matches its name.
 */
object FileListFilter {

    fun filter(files: List<OrgFileSummary>, query: String): List<OrgFileSummary> {
        val needle = query.trim()
        if (needle.isEmpty()) return files
        return files.filter { file -> matches(file.displayName, file.relativePath, needle) }
    }

    /**
     * The shared name-or-path predicate (S-041 FR-B2 ред., T-242): an empty
     * (or whitespace-only) [query] matches everything; otherwise [displayName]
     * **or** [relativePath] must contain the trimmed query, case-insensitively.
     * Pure — used by the file list and the buffer list alike.
     */
    fun matches(displayName: String, relativePath: String, query: String): Boolean {
        val needle = query.trim()
        if (needle.isEmpty()) return true
        return displayName.contains(needle, ignoreCase = true) ||
            relativePath.contains(needle, ignoreCase = true)
    }
}
