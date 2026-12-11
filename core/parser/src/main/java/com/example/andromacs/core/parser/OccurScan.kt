package com.example.andromacs.core.parser

/**
 * One line that matched the occur query (S-041 FR-O2, T-237).
 *
 * @property line absolute 0-based line index in the whole buffer (not relative
 *   to the narrowed range), so the UI can jump to the source line directly.
 * @property text accessible line text; under partial narrowing (T-376 AC-3)
 *   this is only the visible prefix, so hidden matches are never displayed.
 * @property spans every occurrence of the pattern inside [text]
 *   (half-open, as [SearchHighlightSpan]).
 * @property sourceText complete scan-time source line for the occur-edit
 *   content guard. Defaults to [text] on ordinary line-based scans; when text
 *   is clipped at the narrowing end, the hidden suffix stays available for a
 *   byte-faithful apply but is never shown or searched.
 */
data class OccurMatch(
    val line: Int,
    val text: String,
    val spans: List<SearchHighlightSpan>,
    val sourceText: String = text,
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
     *   more lines matched;
     * - [accessibleEndOffset] is an optional absolute UTF-16/LF offset of the
     *   narrowing end (T-376): the last accessible line is clipped there,
     *   matches/spans cover only its visible prefix, and [OccurMatch.sourceText]
     *   retains the complete line for a byte-faithful occur-edit apply.
     */
    fun scan(
        lines: List<String>,
        query: String,
        startIndex: Int = 0,
        endIndex: Int = lines.size,
        limit: Int = DEFAULT_LIMIT,
        accessibleEndOffset: Int? = null,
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
        var lineStartOffset = 0
        for (index in 0 until start) lineStartOffset += lines[index].length + 1
        var index = start
        while (index < end) {
            val sourceLine = lines[index]
            val visibleLength = accessibleEndOffset
                ?.let { end -> (end - lineStartOffset).coerceIn(0, sourceLine.length) }
                ?: sourceLine.length
            val visibleLine = if (visibleLength == sourceLine.length) {
                sourceLine
            } else {
                sourceLine.substring(0, visibleLength)
            }
            when (val match = matcher.match(visibleLine)) {
                is ContentMatch.Found -> {
                    matches += OccurMatch(
                        line = index,
                        text = visibleLine,
                        spans = match.spans,
                        sourceText = sourceLine,
                    )
                    if (matches.size > limit) {
                        return OccurScanResult.Success(matches.take(limit), truncated = true)
                    }
                }

                is ContentMatch.InvalidRegex -> return OccurScanResult.InvalidRegex(match.message)

                ContentMatch.NotFound -> Unit
            }
            lineStartOffset += sourceLine.length + 1
            index++
        }
        return OccurScanResult.Success(matches, truncated = false)
    }

    /** Occur list cap (S-041 FR-O2): the UI shows «показаны первые 1000». */
    const val DEFAULT_LIMIT: Int = 1000
}
