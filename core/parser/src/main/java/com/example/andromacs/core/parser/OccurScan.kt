package com.example.andromacs.core.parser

/**
 * One line that matched the occur query (S-041 FR-O2, T-237).
 *
 * @property line absolute 0-based line index in the whole buffer (not relative
 *   to the narrowed range), so the UI can jump to the source line directly.
 * @property text the original, unmodified line text.
 * @property spans every occurrence of the pattern inside [text]
 *   (half-open, as [SearchHighlightSpan]).
 */
data class OccurMatch(
    val line: Int,
    val text: String,
    val spans: List<SearchHighlightSpan>,
)

/** Outcome of [OccurScan.scan]; the regex error is a value, never an exception. */
sealed interface OccurScanResult {

    /** Matching lines in buffer order; [truncated] is true when more than `limit` matched. */
    data class Success(
        val matches: List<OccurMatch>,
        val truncated: Boolean,
    ) : OccurScanResult

    /** The query is not a valid `java.util.regex` pattern; [message] is user-facing. */
    data class InvalidRegex(val message: String) : OccurScanResult
}

/**
 * Pure line scan of a buffer for `M-x occur` (S-041 FR-O2, T-237).
 *
 * Reuses the existing line matching of [ContentSearch] / [ContentMatcher] and
 * the highlight ranges of [SearchHighlightSpan]: matching is an occurrence
 * inside the line (not a full match), pattern compiled once per scan, the regex
 * error is a value. No Android dependency (ADR-0009); the scan runs outside the
 * main thread and cancellation belongs to the caller (coroutine, NFR-3).
 */
object OccurScan {

    /**
     * Scans `lines[startIndex until endIndex]` for [query].
     *
     * - `query` is a raw `java.util.regex` pattern (Java syntax, OQ-034);
     * - an empty/blank query yields [OccurScanResult.Success] with no matches;
     * - an invalid pattern yields [OccurScanResult.InvalidRegex];
     * - the range is clamped to `[0, lines.size]`; `startIndex >= endIndex`
     *   yields no matches;
     * - at most [limit] matching lines are returned, `truncated = true` when
     *   more lines matched.
     */
    fun scan(
        lines: List<String>,
        query: String,
        startIndex: Int = 0,
        endIndex: Int = lines.size,
        limit: Int = DEFAULT_LIMIT,
    ): OccurScanResult {
        val searchQuery = SearchQuery(query, mode = SearchMode.REGEX)
        if (searchQuery.isEmpty) return OccurScanResult.Success(emptyList(), truncated = false)

        val matcher = ContentSearch.matcher(searchQuery)
        // The invalid pattern is reported for any line, so probing once surfaces
        // the typed error even when the range is empty.
        (matcher.match("") as? ContentMatch.InvalidRegex)?.let { error ->
            return OccurScanResult.InvalidRegex(error.message)
        }

        val start = startIndex.coerceIn(0, lines.size)
        val end = endIndex.coerceIn(0, lines.size)
        if (start >= end || limit <= 0) return OccurScanResult.Success(emptyList(), truncated = false)

        val matches = ArrayList<OccurMatch>()
        var index = start
        while (index < end) {
            val line = lines[index]
            when (val match = matcher.match(line)) {
                is ContentMatch.Found -> {
                    matches += OccurMatch(line = index, text = line, spans = match.spans)
                    if (matches.size > limit) {
                        return OccurScanResult.Success(matches.take(limit), truncated = true)
                    }
                }

                is ContentMatch.InvalidRegex -> return OccurScanResult.InvalidRegex(match.message)

                ContentMatch.NotFound -> Unit
            }
            index++
        }
        return OccurScanResult.Success(matches, truncated = false)
    }

    /** Occur list cap (S-041 FR-O2): the UI shows «показаны первые 1000». */
    const val DEFAULT_LIMIT: Int = 1000
}
