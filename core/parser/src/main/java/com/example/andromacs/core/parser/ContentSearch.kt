package com.example.andromacs.core.parser

import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Result of matching one source line against a [SearchQuery] (S-020 FR-B4,
 * T-112).
 *
 * The regex error is a **value**, never an exception: the UI shows
 * [InvalidRegex.message] next to the input (S-020 FR-B6) and the app does not
 * crash.
 */
sealed interface ContentMatch {

    /** The line matches; [spans] are the half-open highlight ranges. */
    data class Found(val spans: List<SearchHighlightSpan>) : ContentMatch

    /** The query is in [SearchMode.REGEX] mode and the pattern is invalid. */
    data class InvalidRegex(val pattern: String, val message: String) : ContentMatch

    /** The line does not match (or the query is empty). */
    data object NotFound : ContentMatch
}

/**
 * Pure line matching for the «Текст файлов» corpus (S-020 FR-B4, T-112).
 *
 * - [SearchMode.TEXT]: every term of the query occurs in the line,
 *   case-insensitively (same semantics as [OrgSearch] over headlines);
 * - [SearchMode.REGEX]: one `java.util.regex` pattern, matched as an
 *   occurrence; case sensitivity is whatever the pattern says (`(?i)`).
 *
 * No Android dependency (ADR-0009); the scan itself (mirror reading, limits,
 * cancellation) belongs to `:core:io`/`:app` (T-113).
 */
object ContentSearch {

    /** Matches [line] and returns the match kind plus highlight spans. */
    fun match(line: String, query: SearchQuery): ContentMatch = ContentMatcher(query).match(line)

    /**
     * Compiles [query] once for a whole file scan (S-020 FR-B4/FR-B7).
     *
     * A scan calls [ContentMatcher.match] for every source line; compiling the
     * regex per line is the dominant cost of the pass on ART, so callers that
     * walk a file use one matcher instead of [match].
     */
    fun matcher(query: SearchQuery): ContentMatcher = ContentMatcher(query)

    /** Convenience predicate; an invalid regex simply does not match. */
    fun matches(line: String, query: SearchQuery): Boolean =
        match(line, query) is ContentMatch.Found
}

/**
 * [SearchQuery] compiled once (S-020 FR-B4/FR-B7): the regex `Pattern` is
 * created in the constructor, and [match] only runs it over a line.
 *
 * Behavior is identical to [ContentSearch.match]: the regex error is still a
 * value ([ContentMatch.InvalidRegex]), never an exception.
 */
class ContentMatcher internal constructor(private val query: SearchQuery) {

    private val pattern: Pattern?
    private val patternError: String?

    init {
        var compiled: Pattern? = null
        var error: String? = null
        if (query.mode == SearchMode.REGEX && !query.isEmpty) {
            try {
                compiled = Pattern.compile(query.pattern)
            } catch (failure: PatternSyntaxException) {
                error = failure.description ?: failure.message ?: "invalid pattern"
            }
        }
        pattern = compiled
        patternError = error
    }

    /** Matches one source line. */
    fun match(line: String): ContentMatch {
        if (query.isEmpty) return ContentMatch.NotFound
        return when (query.mode) {
            SearchMode.TEXT -> {
                if (query.terms.all { term -> line.contains(term, ignoreCase = true) }) {
                    ContentMatch.Found(SearchHighlighter.spans(line, query))
                } else {
                    ContentMatch.NotFound
                }
            }

            SearchMode.REGEX -> when {
                patternError != null -> ContentMatch.InvalidRegex(
                    pattern = query.pattern,
                    message = patternError,
                )

                pattern == null -> ContentMatch.Found(emptyList())

                else -> {
                    val spans = patternSpans(line, pattern)
                    if (spans.isEmpty()) ContentMatch.NotFound else ContentMatch.Found(spans)
                }
            }
        }
    }
}
