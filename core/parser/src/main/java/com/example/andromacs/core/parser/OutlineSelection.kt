package com.example.andromacs.core.parser

/**
 * Pure model of the outline's "selected row" — the Emacs `point` analogue
 * (S-036 FR-B, T-197).
 *
 * A selection is the `startLine` of a headline row. All functions are pure and
 * work on the already flattened [OutlineEntry] list, so moving the selection is
 * O(visible rows) and does not walk the tree (S-036 NFR-3). Tree walking is
 * needed only by [resolveVisible], when the selected row disappeared from the
 * visible list.
 */
object OutlineSelection {

    /**
     * Moves the selection by [delta] rows (±1 and more) over the visible
     * [entries] (S-036 FR-B3/TC-1).
     *
     * If [selectedLine] is not in [entries] the starting row is resolved first
     * (exact match, else the first row at or after it, else the first row).
     * On the first/last row the selection stays in place — it never wraps
     * around. An empty list yields `null`.
     */
    fun move(entries: List<OutlineEntry>, selectedLine: Int?, delta: Int): Int? {
        if (entries.isEmpty()) return null
        val start = indexOf(entries, initial(entries, selectedLine)!!)
        return entries[(start + delta).coerceIn(0, entries.lastIndex)].headline.startLine
    }

    /**
     * Re-resolves the selection when the row got hidden (S-036 FR-B5/TC-2).
     *
     * - the selected row is still visible → it stays selected;
     * - otherwise the nearest visible **ancestor** in the [roots] tree wins
     *   (walking parent→child to find the selected headline, then the chain of
     *   its ancestors nearest first);
     * - otherwise the first visible row; an empty [entries] yields `null`.
     *
     * A `null` [selectedLine] resolves to the first visible row.
     */
    fun resolveVisible(
        roots: List<Headline>,
        entries: List<OutlineEntry>,
        selectedLine: Int?,
    ): Int? {
        if (entries.isEmpty()) return null
        val firstVisible = entries.first().headline.startLine
        if (selectedLine == null) return firstVisible

        val visibleLines = entries.mapTo(HashSet(entries.size)) { it.headline.startLine }
        if (selectedLine in visibleLines) return selectedLine

        val path = findPath(roots, selectedLine) ?: return firstVisible
        return path.dropLast(1)
            .asReversed()
            .firstOrNull { headline -> headline.startLine in visibleLines }
            ?.startLine
            ?: firstVisible
    }

    /**
     * Initial selection after a document is loaded (S-036 FR-B2/TC-1).
     *
     * The exact [initialStartLine] if visible, else the first row whose
     * `startLine >= initialStartLine`, else the first row. A `null`
     * [initialStartLine] yields the first row; an empty list yields `null`.
     */
    fun initial(entries: List<OutlineEntry>, initialStartLine: Int?): Int? {
        if (entries.isEmpty()) return null
        if (initialStartLine != null) {
            entries.firstOrNull { entry -> entry.headline.startLine == initialStartLine }
                ?.let { return it.headline.startLine }
            entries.firstOrNull { entry -> entry.headline.startLine >= initialStartLine }
                ?.let { return it.headline.startLine }
        }
        return entries.first().headline.startLine
    }

    private fun indexOf(entries: List<OutlineEntry>, startLine: Int): Int =
        entries.indexOfFirst { entry -> entry.headline.startLine == startLine }
            .coerceAtLeast(0)

    /**
     * Root→leaf path of the headline with [startLine], or `null` when the line
     * is not a headline of this tree. The path includes the headline itself,
     * so its ancestors are the reversed `dropLast(1)` prefix.
     */
    private fun findPath(roots: List<Headline>, startLine: Int): List<Headline>? {
        fun search(headline: Headline, path: List<Headline>): List<Headline>? {
            if (headline.startLine == startLine) return path + headline
            headline.children.forEach { child ->
                search(child, path + headline)?.let { return it }
            }
            return null
        }

        roots.forEach { root ->
            search(root, emptyList())?.let { return it }
        }
        return null
    }
}
