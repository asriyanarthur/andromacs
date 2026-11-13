package com.example.andromacs.core.parser

/**
 * One visible row of the outline tree (T-025).
 *
 * @property hasChildren the headline has nested headlines, so the row can be
 *   folded (`▸`/`▾`) even when all children are currently hidden
 */
data class OutlineEntry(
    val headline: Headline,
    val hasChildren: Boolean,
)

/**
 * Pure outline presentation logic (S-004 FR-7/FR-8, T-025).
 *
 * Folding state is a set of headline `startLine`s: positions are unique and
 * stable for a parsed document. The UI owns the state (in memory; T-026 may
 * persist it) and calls [flatten] with the collapsed set.
 */
object OutlineTree {

    /**
     * Depth-first visible rows. Children of a collapsed headline are skipped
     * together with their own subtrees; sibling order is preserved.
     *
     * The collapsed set uses [FoldingKey] (`startLine` + level), so the same
     * document parsed again with shifted positions does not accidentally match
     * an old node of a different level.
     */
    fun flatten(
        roots: List<Headline>,
        collapsed: Set<FoldingKey> = emptySet(),
    ): List<OutlineEntry> {
        val result = ArrayList<OutlineEntry>()
        fun visit(headline: Headline) {
            result += OutlineEntry(headline, headline.children.isNotEmpty())
            if (FoldingKey.of(headline) !in collapsed) {
                headline.children.forEach(::visit)
            }
        }
        roots.forEach(::visit)
        return result
    }

    /**
     * 0-based indentation step for a headline level.
     *
     * Levels above [maxIndentLevel] deliberately share the last step: very deep
     * trees must not push content off screen (S-004 edge case, T-025).
     */
    fun indentLevel(
        level: Int,
        maxIndentLevel: Int = DEFAULT_MAX_INDENT_LEVEL,
    ): Int {
        require(maxIndentLevel >= 1) { "maxIndentLevel must be >= 1: $maxIndentLevel" }
        return (level - 1).coerceIn(0, maxIndentLevel - 1)
    }

    const val DEFAULT_MAX_INDENT_LEVEL: Int = 8
}

/** Visual TODO category; colors are chosen by the UI layer (T-025). */
enum class TodoBadge {
    TODO,
    NEXT,
    WAITING,
    DONE,

    /** Recognized custom keyword: text badge with neutral colors. */
    OTHER,
}

/**
 * Maps a headline TODO keyword to a badge category.
 *
 * Matching is exact/case-sensitive, like the parser. `null` means no keyword;
 * unknown keywords are still shown as [TodoBadge.OTHER] (the UI displays the
 * original text, the badge is only a color hint).
 *
 * Every **done** keyword of [keywords] (by default `DONE` and `CANCELLED`)
 * gets the [TodoBadge.DONE] badge — a cancelled task looks like a finished
 * one (S-021 FR-7).
 */
object TodoBadges {

    fun badgeOf(
        keyword: String?,
        keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ): TodoBadge? = when {
        keyword == null -> null
        keywords.isDone(keyword) -> TodoBadge.DONE
        keyword == "TODO" -> TodoBadge.TODO
        keyword == "NEXT" -> TodoBadge.NEXT
        keyword == "WAITING" -> TodoBadge.WAITING
        else -> TodoBadge.OTHER
    }
}
