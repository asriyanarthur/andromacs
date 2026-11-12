package com.example.andromacs.core.parser

/** Kind of an opaque block tracked by the parser (S-004 FR-4, T-022). */
enum class BlockKind {
    DRAWER,
    SRC,
}

/**
 * A drawer or src block in document coordinates (T-022).
 *
 * Positions are 0-based and half-open: `[startLine, endLine)`. [endLine] is
 * one past the closing `:END:` / `#+END_SRC` line; a block that is not closed
 * before EOF ends at `OrgDocument.lines`. The opening line is included, the
 * closing line is included as the last line of the range.
 */
data class Block(
    val startLine: Int,
    val endLine: Int,
    val kind: BlockKind,
) {
    init {
        require(startLine >= 0) { "startLine must be >= 0: $startLine" }
        require(endLine >= startLine) { "endLine ($endLine) must be >= startLine ($startLine)" }
    }
}

/**
 * Planning data of a headline (S-004 FR-2, docs/06-data-model.md).
 *
 * Values are raw v1 text: `<2026-03-01 Sun>`, `[2026-02-15 Sun]`, `+1w`, etc.
 * `null` means the keyword was not present.
 */
data class Planning(
    val scheduled: String? = null,
    val deadline: String? = null,
    val closed: String? = null,
) {
    /** `true` when no planning keyword was found. */
    val isEmpty: Boolean
        get() = scheduled == null && deadline == null && closed == null
}

/**
 * One headline of an Org document (S-004 FR-5/FR-6, docs/06-data-model.md).
 *
 * [startLine] points at the headline line itself. [endLine] is **exclusive**:
 * the line of the next headline with the same or smaller level, or
 * `OrgDocument.lines` at EOF. The range `[startLine, endLine)` therefore
 * contains the headline, its planning/properties and all its children.
 *
 * [children] are nested by level; [properties] preserve source order and are
 * read-only.
 *
 * [body] is the headline's **own** content: the plain text lines that follow
 * the headline and belong to it, up to the first sub-headline. Planning lines,
 * the `:PROPERTIES:` drawer, other drawers and source blocks are metadata or
 * opaque — they are not part of it. The text of a sub-headline belongs to that
 * sub-headline.
 */
data class Headline(
    val level: Int,
    val title: String,
    val todoKeyword: String? = null,
    val priority: Char? = null,
    val tags: List<String> = emptyList(),
    val planning: Planning? = null,
    val properties: Map<String, String> = emptyMap(),
    val body: String = "",
    val startLine: Int,
    val endLine: Int,
    val children: List<Headline> = emptyList(),
) {
    init {
        require(level >= 1) { "level must be >= 1: $level" }
        require(startLine >= 0) { "startLine must be >= 0: $startLine" }
        require(endLine > startLine) { "endLine ($endLine) must be > startLine ($startLine)" }
    }
}

/**
 * Parsed outline of an Org file (S-004 FR-6, T-022).
 *
 * @property path mirror-relative path (may be empty when unknown)
 * @property lines number of source lines (a file without a final newline still
 *   counts its last line; an empty file has `0`)
 * @property roots top-level headlines, recursively nested via
 *   [Headline.children]
 * @property blocks opaque drawer/src blocks in source order; drawers are
 *   opaque except `:PROPERTIES:`, whose values are attached to [Headline]
 */
data class OrgDocument(
    val path: String,
    val lines: Int,
    val roots: List<Headline>,
    val blocks: List<Block> = emptyList(),
)
