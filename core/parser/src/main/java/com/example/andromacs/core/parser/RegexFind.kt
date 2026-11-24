package com.example.andromacs.core.parser

import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Result of an inplace find pass (S-043 FR-5, T-254): the highlight ranges of
 * the matches, or a compile error of the regex query.
 *
 * The error is a **value**, never an exception (the [ContentMatch.InvalidRegex]
 * pattern of S-020 FR-B6): the panel shows [InvalidRegex.message] next to the
 * input, the counter stays at `0/0` and the text is never touched.
 */
sealed interface FindResult {

    /** Non-overlapping match ranges inside the searched text (`first until last + 1`). */
    data class Found(val ranges: List<IntRange>) : FindResult

    /** The regex query does not compile; [message] is the human-readable reason. */
    data class InvalidRegex(val message: String) : FindResult
}

/**
 * Inplace regex search over a buffer/row text (S-043 FR-5, T-254): the regex
 * counterpart of [TextFind] for the «Найти» panels of outline/occur/editor.
 *
 * One `java.util.regex` [Pattern] (OQ-034: Java regex, not Emacs syntax — the
 * [ContentMatcher] precedent of S-020 FR-B4). Case sensitivity is whatever the
 * pattern says (`(?i)` makes it insensitive); the substring mode of [TextFind]
 * stays case-insensitive. Matches are left-to-right and **non-overlapping**
 * (the scan resumes after each match, the [TextFind] rule); zero-width matches
 * are skipped — there is nothing to highlight.
 *
 * The ranges are indices into [text] as-is (UTF-16 code units), so callers paint
 * the highlight directly on the row/buffer text. No Android dependency
 * (ADR-0009).
 */
object RegexFind {

    /**
     * Non-overlapping ranges of [query] (a Java regex) inside [text], or
     * [FindResult.InvalidRegex] when the pattern does not compile.
     *
     * An empty query yields no matches (nothing to highlight), as does text
     * without matches. A blank-but-non-empty query (e.g. `" "`) is a valid
     * pattern and matches literally.
     */
    fun matches(text: String, query: String): FindResult {
        if (query.isEmpty()) return FindResult.Found(emptyList())

        // Compile first: an invalid pattern is reported even over empty text,
        // so the panel shows the error honestly (the counter stays 0/0).
        val pattern = try {
            Pattern.compile(query)
        } catch (failure: PatternSyntaxException) {
            return FindResult.InvalidRegex(
                failure.description ?: failure.message ?: "invalid pattern",
            )
        }
        if (text.isEmpty()) return FindResult.Found(emptyList())

        val matcher = pattern.matcher(text)
        val result = ArrayList<IntRange>()
        var from = 0
        while (from <= text.length && matcher.find(from)) {
            val start = matcher.start()
            val end = matcher.end()
            if (end == start) {
                // Zero-width match: nothing to highlight; advance one unit to
                // avoid an infinite loop on patterns like `x*` over "abc".
                from = end + 1
                continue
            }
            result += start until end
            from = end
        }
        return FindResult.Found(result)
    }
}