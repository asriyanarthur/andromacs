package com.example.andromacs.core.parser

/**
 * Stable identity of a folding node (T-026).
 *
 * `startLine` is unique within one parsed document and does not change while
 * the document is open. The `level` is included as a cheap structural guard:
 * if positions are reused after a reload/reparse (or a caller mixes states
 * from different documents), a line that changed its heading level will not be
 * silently treated as the same node. Folding state is per-open-document and is
 * reset on each reload in-session; between sessions it is persisted to the
 * app-private `andromacs-folding.el` store (S-046, T-264) — the OQ-006
 * "in-memory for M3/M4" note is superseded by the owner decision of 2026-11-27
 * (folding lives in a `.el` file, like Emacs).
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
 * Operations return a new state; the UI/ViewModel holds it in memory. In-session
 * it is reset on reload (S-040 FR-5); the cross-session persistence layer
 * (S-046, T-264) reads/writes this same state from the app-private
 * `andromacs-folding.el` store. [collapseAll] collapses every headline that has
 * children; [expandAll] clears the set.
 */
data class FoldingState(
    val collapsed: Set<FoldingKey> = emptySet(),
    /**
     * Titles captured at collapse for persistence v2 (T-388). In-memory folding
     * continues to use the controller's own map; this metadata lets a clean
     * reload reject a different headline that merely reused startLine/level.
     */
    val titles: Map<FoldingKey, String> = emptyMap(),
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

    fun expandAll(): FoldingState = FoldingState()

    /** Visible headlines in source order, without re-parsing. */
    fun visible(document: OrgDocument): List<Headline> =
        OutlineTree.flatten(document.roots, collapsed).map { entry -> entry.headline }

    private fun Headline.flattenParents(): List<Headline> =
        (if (children.isEmpty()) emptyList() else listOf(this)) +
            children.flatMap { child -> child.flattenParents() }
}
