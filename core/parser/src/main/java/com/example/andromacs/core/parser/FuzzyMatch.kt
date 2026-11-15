package com.example.andromacs.core.parser

import java.util.Locale

/**
 * Emacs-like fuzzy matching for command names and aliases (S-038 FR-M3, T-208).
 *
 * A query matches when its characters form a **subsequence** of the text
 * (case-insensitive, [Locale.ROOT]). Among all ways to place the query into the
 * text the greedy placement from the first matched character is used; every
 * candidate start is tried and the best score wins, so a word-start match is
 * not lost to an earlier mid-word one.
 *
 * Scoring (fixed by tests, TC-1):
 * - every matched character: [BASE];
 * - a match at the start of a word (after `-`, `_` or a space): [WORD_START];
 * - two characters matched back to back: [CONSECUTIVE];
 * - the whole query being a prefix of the text: [PREFIX] (the largest bonus);
 * - every character of the text: `-1` (shorter texts rank higher).
 *
 * The object is pure and allocation-light: the command palette calls it on 16
 * entries per keystroke (NFR-1).
 */
object FuzzyMatch {

    private const val BASE = 1
    private const val WORD_START = 8
    private const val CONSECUTIVE = 4
    private const val PREFIX = 20

    /**
     * Score of [query] against [text], or `null` when [query] is not a
     * subsequence of [text]. An empty query matches everything with `0`.
     */
    fun score(text: String, query: String): Int? {
        val needle = query.lowercase(Locale.ROOT)
        if (needle.isEmpty()) return 0
        val haystack = text.lowercase(Locale.ROOT)
        if (haystack.isEmpty() || needle.length > haystack.length) return null

        var best: Int? = null
        for (start in haystack.indices) {
            if (haystack[start] != needle[0]) continue
            val candidate = scoreFrom(haystack, needle, start)
            if (candidate != null && (best == null || candidate > best)) best = candidate
        }
        return best
    }

    /**
     * Candidates ordered by their best [score] among the texts returned by
     * [textOf] (the command id plus its aliases, FR-M3).
     *
     * Candidates without a matching text are dropped; ties keep the input
     * order (stable sort). An empty query returns the input order untouched.
     */
    fun <T> rank(
        candidates: List<T>,
        query: String,
        textOf: (T) -> Iterable<String>,
    ): List<T> {
        if (query.isEmpty()) return candidates.toList()

        val scored = ArrayList<Scored<T>>(candidates.size)
        var order = 0
        for (candidate in candidates) {
            var best: Int? = null
            for (text in textOf(candidate)) {
                val value = score(text, query) ?: continue
                if (best == null || value > best) best = value
            }
            if (best != null) scored += Scored(candidate, best, order++)
        }
        // Stable for equal scores: `order` breaks nothing, it just keeps the
        // comparator total so ties always fall back to the input order.
        return scored.sortedWith(
            compareByDescending<Scored<T>> { it.score }.thenBy { it.order },
        ).map { it.value }
    }

    /**
     * Greedy placement of [needle] starting at [start]; `null` when the rest of
     * the text cannot complete the query.
     */
    private fun scoreFrom(haystack: String, needle: String, start: Int): Int? {
        var score = 0
        var previous = -2
        var index = start
        for (position in needle.indices) {
            val char = needle[position]
            while (index < haystack.length && haystack[index] != char) index++
            if (index >= haystack.length) return null
            score += BASE
            if (index > 0) {
                val before = haystack[index - 1]
                if (before == '-' || before == '_' || before == ' ') score += WORD_START
            }
            if (position > 0 && index == previous + 1) score += CONSECUTIVE
            previous = index
            index++
        }
        if (start == 0 && haystack.startsWith(needle)) score += PREFIX
        return score - haystack.length
    }

    private data class Scored<T>(val value: T, val score: Int, val order: Int)
}
