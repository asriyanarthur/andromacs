package com.example.andromacs.core.parser

/**
 * Stable identity of a folding node (T-026).
 *
 * `startLine` is unique within one parsed document and does not change while
 * the document is open. The `level` is included as a cheap structural guard:
 * if positions are reused after a reload/reparse (or a caller mixes states
 * from different documents), a line that changed its heading level will not be
 * silently treated as the same node. Folding state is per-open-document and is
 * reset when a document is reloaded; it is never persisted (OQ-006: in-memory
 * for M3/M4).
 */
data class FoldingKey(
    val startLine: Int,
    val level: Int,
) {
    init {
        require(startLine >= 0) { "startLine must be >= 0: $startLine" }
        require(level >= 1) { "level must be >= 1: $level" }
    }

    companion object {
        fun of(headline: Headline): FoldingKey = FoldingKey(
            startLine = headline.startLine,
            level = headline.level,
        )
    }
}

/**
 * Immutable folding state of one outline (S-004 FR-8, T-026).
 *
 * Operations return a new state; the UI/ViewModel holds it in memory only
 * (OQ-006). Collapsing a parent hides its whole subtree; expanding it shows
 * the children again, **including independently collapsed children** whose
 * own keys are preserved. [collapseAll] collapses every headline that has
 * children; [expandAll] clears the set.
 */
data class FoldingState(
    val collapsed: Set<FoldingKey> = emptySet(),
) {

    fun isCollapsed(headline: Headline): Boolean = FoldingKey.of(headline) in collapsed

    fun toggle(headline: Headline): FoldingState = toggle(FoldingKey.of(headline))

    fun toggle(key: FoldingKey): FoldingState = copy(
        collapsed = if (key in collapsed) collapsed - key else collapsed + key,
    )

    /** Collapses every parent (leaf headlines have nothing to hide). */
    fun collapseAll(document: OrgDocument): FoldingState = copy(
        collapsed = document.roots
            .flatMap { headline -> headline.flattenParents() }
            .map(FoldingKey::of)
            .toSet(),
    )

    /**
     * `true` when every headline with children is collapsed (S-036 FR-C3/T-197).
     *
     * The global `Shift+Tab` cycle collapses everything while at least one
     * parent is expanded and expands everything otherwise. A document without
     * parents (empty or leaf-only) is trivially "all collapsed".
     */
    fun allParentsCollapsed(document: OrgDocument): Boolean =
        document.roots
            .flatMap { headline -> headline.flattenParents() }
            .all { headline -> FoldingKey.of(headline) in collapsed }

    fun expandAll(): FoldingState = FoldingState()

    /** Visible headlines in source order, without re-parsing. */
    fun visible(document: OrgDocument): List<Headline> =
        OutlineTree.flatten(document.roots, collapsed).map { entry -> entry.headline }

    private fun Headline.flattenParents(): List<Headline> =
        (if (children.isEmpty()) emptyList() else listOf(this)) +
            children.flatMap { child -> child.flattenParents() }
}
