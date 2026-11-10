package com.example.andromacs.core.parser

/**
 * Criteria of a sparse-tree style outline filter (S-012 FR-1, T-069).
 *
 * The groups are combined with **AND**, the values inside one group with
 * **OR**. Empty groups do not restrict anything; a blank [text] is treated as
 * absent. TODO keywords, tags and priorities are matched exactly, like the
 * parser does; [text] is a case-insensitive substring of [Headline.title].
 *
 * @property todoKeywords accepted TODO keywords (`TODO`, `NEXT`, ...)
 * @property tags accepted tags; a headline matches when it has **any** of them
 * @property priority accepted priority character (`A`/`B`/`C`)
 * @property text substring of the headline title; blank = no text constraint
 */
data class OutlineFilter(
    val todoKeywords: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
    val priority: Char? = null,
    val text: String? = null,
) {

    /** `true` when at least one criterion group restricts the outline. */
    val isActive: Boolean
        get() = todoKeywords.isNotEmpty() ||
            tags.isNotEmpty() ||
            priority != null ||
            !text.isNullOrBlank()

    /**
     * `true` when [headline] satisfies every active criterion group.
     *
     * An inactive filter matches every headline (the outline is not narrowed).
     */
    fun matches(headline: Headline): Boolean {
        if (todoKeywords.isNotEmpty() && headline.todoKeyword !in todoKeywords) return false
        if (tags.isNotEmpty() && headline.tags.none { tag -> tag in tags }) return false
        if (priority != null && headline.priority != priority) return false
        val query = text?.trim()
        if (!query.isNullOrEmpty() && !headline.title.contains(query, ignoreCase = true)) {
            return false
        }
        return true
    }
}

/**
 * Pure narrowing/focus state of one outline (S-012 FR-1…FR-5, T-069).
 *
 * [narrow] is a pure function: the input tree is never mutated and the result
 * keeps source order and nesting. It is applied **before** folding; the row
 * key stays `startLine` (stable, like [FoldingState]).
 *
 * - **Focus** ([focusStartLine]): the tree is limited to the headline with this
 *   `startLine` and all its descendants. An unknown line leaves the tree
 *   unchanged (S-012 edge cases).
 * - **Filter** ([filter]): a node is kept when it matches or when it still has
 *   a kept descendant, so the ancestors of a match stay visible. Descendants
 *   that neither match nor lead to a match are hidden even under a matching
 *   parent (`org-sparse-tree` semantics, FR-2).
 * - **Combination** (FR-4): focus is applied first, then the filter runs inside
 *   the focused subtree.
 *
 * State is in-memory only and is not persisted (OQ-017).
 *
 * @property filter criteria of the sparse tree; empty means "no filter"
 * @property focusStartLine 0-based `startLine` of the focus headline, or `null`
 */
data class OutlineNarrowing(
    val filter: OutlineFilter = OutlineFilter(),
    val focusStartLine: Int? = null,
) {

    /** `true` when focus or filter changes what the outline shows. */
    val isActive: Boolean
        get() = filter.isActive || focusStartLine != null

    /** `true` when a focus headline is requested (it may still be unknown). */
    val focused: Boolean
        get() = focusStartLine != null

    /**
     * Returns the narrowed copy of [roots]; the input list and its headlines are
     * left untouched.
     *
     * When nothing is active the very same list is returned. Otherwise focus is
     * resolved first (an unknown `startLine` keeps the full tree) and the filter
     * prunes the resulting forest.
     */
    fun narrow(roots: List<Headline>): List<Headline> {
        val base = focusStartLine
            ?.let { line -> findSubtree(roots, line) }
            ?.let { focused -> listOf(focused) }
            ?: roots
        if (!filter.isActive) return base
        return base.mapNotNull { headline -> headline.prunedBy(filter) }
    }

    private fun findSubtree(roots: List<Headline>, startLine: Int): Headline? {
        for (root in roots) {
            findSubtree(root, startLine)?.let { found -> return found }
        }
        return null
    }

    private fun findSubtree(headline: Headline, startLine: Int): Headline? {
        if (headline.startLine == startLine) return headline
        for (child in headline.children) {
            findSubtree(child, startLine)?.let { found -> return found }
        }
        return null
    }

    /**
     * Keeps this headline when it matches [filter] or when at least one child
     * survives. Children of a matching headline are still pruned: only matching
     * descendants and their ancestor chain remain (S-012 FR-2).
     */
    private fun Headline.prunedBy(filter: OutlineFilter): Headline? {
        val keptChildren = children.mapNotNull { child -> child.prunedBy(filter) }
        if (filter.matches(this) || keptChildren.isNotEmpty()) {
            return copy(children = keptChildren)
        }
        return null
    }
}
