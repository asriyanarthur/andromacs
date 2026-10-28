package com.example.andromacs.core.parser

/** Half-open highlight range in the original title. */
data class SearchHighlightSpan(
    val start: Int,
    val endExclusive: Int,
) {
    init {
        require(start >= 0) { "start must be >= 0: $start" }
        require(endExclusive > start) { "endExclusive must be > start: $endExclusive" }
    }
}

/**
 * Simple match highlighting for search result titles (T-036).
 *
 * Finds every occurrence of every query term case-insensitively using the
 * original string indices (so the UI can annotate the original title), then
 * merges overlapping spans. Empty queries yield no spans.
 */
object SearchHighlighter {

    fun spans(title: String, query: SearchQuery): List<SearchHighlightSpan> {
        if (query.isEmpty || title.isEmpty()) return emptyList()

        val found = mutableListOf<SearchHighlightSpan>()
        for (term in query.terms) {
            var from = 0
            while (from < title.length) {
                val index = title.indexOf(term, startIndex = from, ignoreCase = true)
                if (index < 0) break
                found += SearchHighlightSpan(index, index + term.length)
                from = index + 1
            }
        }
        if (found.isEmpty()) return emptyList()

        found.sortBy { it.start }
        val merged = mutableListOf<SearchHighlightSpan>()
        for (span in found) {
            val previous = merged.lastOrNull()
            if (previous != null && span.start <= previous.endExclusive) {
                merged[merged.lastIndex] = SearchHighlightSpan(
                    start = previous.start,
                    endExclusive = maxOf(previous.endExclusive, span.endExclusive),
                )
            } else {
                merged += span
            }
        }
        return merged
    }
}
