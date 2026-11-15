package com.example.andromacs.core.parser

/**
 * In-place (inplace) substring search over outline text (S-037 FR-S2, T-203).
 *
 * The model is deliberately dumb: a substring match, case-insensitive,
 * left-to-right, **non-overlapping**. Regex stays in the folder search
 * ([OrgSearch]/[ContentSearch], S-020) — the panel highlight needs plain
 * offsets, not a pattern language.
 *
 * The result ranges are indices into [text] as-is (UTF-16 code units, the
 * Kotlin `String` model), so callers can paint the highlight directly on the
 * row text (including multi-line `rawSlice` bodies: a match is reported at its
 * place inside the whole string, it never spans a line break unless the query
 * itself contains one).
 */
object TextFind {

    /**
     * Non-overlapping ranges of [query] inside [text], left to right,
     * case-insensitively.
     *
     * A blank query yields an empty list (nothing to highlight), as does text
     * without matches. After a match the scan resumes **after** it, so
     * `matches("aaaa", "aa")` is `[0..1, 2..3]` rather than two overlapping
     * hits at 0 and 1 (and `matches("aaa", "aa")` is `[0..1]`).
     */
    fun matches(text: String, query: String): List<IntRange> {
        if (query.isBlank() || text.isEmpty()) return emptyList()

        val result = ArrayList<IntRange>()
        var from = 0
        while (from <= text.length - query.length) {
            val at = text.indexOf(query, startIndex = from, ignoreCase = true)
            if (at < 0) break
            result += at until (at + query.length)
            from = at + query.length
        }
        return result
    }
}
