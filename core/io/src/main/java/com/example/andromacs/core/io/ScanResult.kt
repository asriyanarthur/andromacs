package com.example.andromacs.core.io

/**
 * Non-fatal problem found while scanning a directory.
 *
 * Nested directories that cannot be read are reported here instead of failing
 * the whole scan (S-002 edge cases). The root directory failure is propagated
 * as an exception, because without it there is no scan at all.
 *
 * @property relativePath directory path inside the selected folder; empty for
 *   the root
 * @property reason human-readable cause (usually the provider exception text)
 */
data class ScanWarning(
    val relativePath: String,
    val reason: String,
)

/** Progress of a running scan, per processed directory. */
data class ScanProgress(
    val directoriesVisited: Int,
    val filesFound: Int,
)

/** Result of [FolderTreeScanner.scan]. */
data class ScanResult(
    val files: List<OrgFileSummary>,
    val warnings: List<ScanWarning> = emptyList(),
)
