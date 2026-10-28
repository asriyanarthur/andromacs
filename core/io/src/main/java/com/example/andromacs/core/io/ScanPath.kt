package com.example.andromacs.core.io

/**
 * Safe construction and validation of `/`-separated relative paths
 * (S-002 FR-5, docs/06-data-model.md: no `..`, no absolute paths).
 *
 * The scan builds paths from provider-reported names, so a hostile or broken
 * provider could otherwise smuggle `..` or separators into the mirror path
 * (M2). Unsafe names are skipped.
 */
object ScanPath {

    /**
     * True when [segment] is a single safe path component: non-blank, not
     * `.`/`..`, no `/`, `\` or NUL.
     */
    fun isSafeSegment(segment: String): Boolean =
        segment.isNotEmpty() &&
            segment.isNotBlank() &&
            segment != "." &&
            segment != ".." &&
            '/' !in segment &&
            '\\' !in segment &&
            '\u0000' !in segment

    /**
     * Appends [name] to [parentPath] (empty string = root).
     *
     * @return the child path or `null` when the parent or the name is unsafe.
     */
    fun childPath(parentPath: String, name: String): String? {
        if (!isSafeSegment(name)) return null
        if (parentPath.isEmpty()) return name
        if (normalize(parentPath) != parentPath) return null
        return "$parentPath/$name"
    }

    /**
     * Validates and normalizes a relative path.
     *
     * @return `""` for the root path, the unchanged path when every segment is
     *   safe, or `null` when any segment is empty, `.`/`..`, or contains a
     *   separator/NUL.
     */
    fun normalize(path: String): String? {
        if (path.isEmpty()) return ""
        val segments = path.split('/')
        if (segments.any { segment -> !isSafeSegment(segment) }) return null
        return segments.joinToString("/")
    }
}
