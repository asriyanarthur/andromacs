package com.example.andromacs.core.parser

import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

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

/** Outcome of matching one `java.util.regex` pattern against a string (T-112). */
internal sealed interface RegexMatch {
    /** Spans of every non-empty occurrence; empty when nothing matched. */
    data class Found(val spans: List<SearchHighlightSpan>) : RegexMatch

    /** The pattern is not valid Java syntax; [message] is user-facing. */
    data class Invalid(val message: String) : RegexMatch
}

/**
 * Matches [pattern] against [text] as an occurrence (not a full match) and
 * returns the matched spans. Case sensitivity is whatever the pattern itself
 * says (`(?i)` for case-insensitive). Zero-length matches are skipped; an
 * empty pattern yields [RegexMatch.Found] with no spans.
 */
internal fun regexMatch(text: String, pattern: String): RegexMatch {
    if (pattern.isEmpty()) return RegexMatch.Found(emptyList())
    val regex = try {
        Pattern.compile(pattern)
    } catch (error: PatternSyntaxException) {
        return RegexMatch.Invalid(error.description ?: error.message ?: "invalid pattern")
    }
    return RegexMatch.Found(patternSpans(text, regex))
}

/**
 * Spans of every non-empty occurrence of an already compiled [regex]
 * (S-020 FR-B4): a whole-file scan compiles the pattern once and reuses it for
 * every line instead of compiling per line.
 */
internal fun patternSpans(text: String, regex: Pattern): List<SearchHighlightSpan> {
    val found = mutableListOf<SearchHighlightSpan>()
    val matcher = regex.matcher(text)
    while (matcher.find()) {
        if (matcher.end() > matcher.start()) {
            found += SearchHighlightSpan(matcher.start(), matcher.end())
        }
    }
    return found
}

/**
 * Simple match highlighting for search results (T-036, T-112).
 *
 * Finds every occurrence of every query term case-insensitively using the
 * original string indices (so the UI can annotate the original title), then
 * merges overlapping spans. Empty queries yield no spans. In
 * [SearchMode.REGEX] the ranges are those of the pattern occurrences; an
 * invalid pattern yields no spans — callers that need the error use
 * [ContentSearch] (the error is a value, never an exception).
 */
object SearchHighlighter {

    fun spans(title: String, query: SearchQuery): List<SearchHighlightSpan> = when (query.mode) {
        SearchMode.TEXT -> textSpans(title, query)
        SearchMode.REGEX -> when (val match = regexMatch(title, query.pattern)) {
            is RegexMatch.Found -> match.spans
            is RegexMatch.Invalid -> emptyList()
        }
    }

    private fun textSpans(title: String, query: SearchQuery): List<SearchHighlightSpan> {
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
