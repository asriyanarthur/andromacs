package com.example.andromacs.core.io

/**
 * Pure name filters used by the folder scan (S-002 FR-4).
 *
 * Decisions:
 * - `.org` matching is **case-insensitive** (OQ-005): `.org`, `.ORG`, `.Org`.
 * - hidden entries (name starts with `.`) are skipped — files and directories;
 * - temporary/backup names are skipped: `*~`, `#*#` (Emacs autosave),
 *   `.tmp`, `.temp`, `.swp`, `.swo`, `.part` suffixes;
 * - `*.org_archive` is **not** included in M1 (OQ-005 stays open);
 * - a directory named `foo.org` is a directory, not a file: it is traversed,
 *   never listed as `.org` file (S-002 edge case).
 *
 * Path safety lives in [ScanPath]; these functions only decide "skip or not".
 */
object ScanRules {

    private val TEMPORARY_SUFFIXES = listOf(".tmp", ".temp", ".swp", ".swo", ".part")

    fun isHidden(name: String): Boolean = name.startsWith(".")

    fun isTemporary(name: String): Boolean {
        val lower = name.lowercase()
        if (lower.endsWith("~")) return true
        if (lower.startsWith("#") && lower.endsWith("#")) return true
        return TEMPORARY_SUFFIXES.any { suffix -> lower.endsWith(suffix) }
    }

    /** Hidden or temporary — never traversed and never listed. */
    fun isSkipped(name: String): Boolean = isHidden(name) || isTemporary(name)

    /** Case-insensitive `*.org` check (OQ-005). */
    fun isOrgFile(name: String): Boolean = name.lowercase().endsWith(".org")

    fun shouldEnterDirectory(name: String): Boolean = !isSkipped(name)

    fun shouldIncludeFile(name: String): Boolean = !isSkipped(name) && isOrgFile(name)
}
