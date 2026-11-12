package com.example.andromacs.core.parser

/**
 * Finds the headline that owns a source line (S-020 FR-B5, T-112).
 *
 * Headline ranges are half-open `[startLine, endLine)` and nested child ranges
 * are contained in their parents' ranges, so the owner is the **deepest**
 * headline whose range contains the line — the semantics of Org, where text
 * after a sub-headline belongs to that sub-headline. A line before the first
 * headline (file preamble), or outside every range, has no owner (`null`).
 *
 * The ranges come from the [OrgDocument] model provided by the Rust core
 * (ADR-0017); they are never recomputed in Kotlin.
 */
object HeadlineOwner {

    /** Returns the deepest headline containing [line], or `null`. */
    fun ownerOf(document: OrgDocument, line: Int): Headline? {
        if (line < 0) return null
        return findDeepest(document.roots, line)
    }

    private fun findDeepest(headlines: List<Headline>, line: Int): Headline? {
        val parent = headlines.firstOrNull { line >= it.startLine && line < it.endLine }
            ?: return null
        return findDeepest(parent.children, line) ?: parent
    }
}
