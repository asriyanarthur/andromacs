package com.example.andromacs.core.parser

/**
 * Half-open range of characters in the original line: `[start, end)`.
 *
 * Positions are 0-based and **never** normalized: they index the exact string
 * passed to [HeadlineParser.parseHeadline], so an editor can replace a part of
 * the line in place (S-004 FR-5, docs/08-local-org-parser.md).
 */
data class TextRange(
    val start: Int,
    val end: Int,
) {
    init {
        require(start >= 0) { "start must be >= 0: $start" }
        require(end >= start) { "end ($end) must be >= start ($start)" }
    }

    val length: Int get() = end - start

    fun isEmpty(): Boolean = start == end
}

/**
 * Raw positions of the headline parts (T-021).
 *
 * @property stars the leading `*` run
 * @property todoKeyword the TODO keyword, when present
 * @property priority the whole `[#A]` token (brackets included)
 * @property title the trimmed title; empty when the headline has no text
 * @property tags the tag block `:a:b:` (colons included, surrounding
 *   whitespace excluded), when present
 */
data class HeadlinePositions(
    val stars: TextRange,
    val todoKeyword: TextRange? = null,
    val priority: TextRange? = null,
    val title: TextRange,
    val tags: TextRange? = null,
)

/**
 * Parsed headline parts (S-004 FR-1, T-021).
 *
 * `title` never contains the TODO keyword, priority cookie or trailing tags;
 * inner whitespace of the title is preserved exactly as written. A headline
 * with no text is valid (`* ` → `title == ""`).
 *
 * @property level number of leading stars, `1..N`
 * @property todoKeyword matched keyword, or `null`
 * @property priority priority letter `A`..`C`, or `null`
 * @property tags trailing tags without colons, in source order
 * @property positions raw line positions, see [HeadlinePositions]
 */
data class HeadlineSpec(
    val level: Int,
    val todoKeyword: String?,
    val priority: Char?,
    val title: String,
    val tags: List<String>,
    val positions: HeadlinePositions,
)
