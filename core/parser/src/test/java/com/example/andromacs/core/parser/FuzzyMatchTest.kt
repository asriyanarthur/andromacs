package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Emacs-like fuzzy scoring and ranking for the M-x palette (S-038 FR-M3, TC-1, T-208). */
class FuzzyMatchTest {

    private fun score(text: String, query: String): Int =
        assertNotNull(FuzzyMatch.score(text, query), "expected a match: $query in $text")

    @Test
    fun `non-adjacent query still matches as a subsequence`() {
        assertNotNull(FuzzyMatch.score("org-schedule", "osch"))
        assertNotNull(FuzzyMatch.score("org-schedule", "orgsched"))
        assertNotNull(FuzzyMatch.score("outline-hide-suball", "ohs"))
    }

    @Test
    fun `a consecutive word-start match outranks a scattered one`() {
        assertTrue(
            score("org-schedule", "sched") > score("org-schedule", "osch"),
            "compact word-start match must win over a scattered one",
        )
    }

    @Test
    fun `matching is case-insensitive`() {
        assertEquals(
            score("org-schedule", "sched"),
            score("Org-Schedule", "SCHED"),
        )
        assertEquals(score("outline-hide-suball", "hide"), score("Outline-Hide-Suball", "HIDE"))
    }

    @Test
    fun `a non-subsequence does not match`() {
        assertNull(FuzzyMatch.score("org-schedule", "xyz"))
        assertNull(FuzzyMatch.score("org-todo", "orgtodo!"))
        assertNull(FuzzyMatch.score("abc", "abcd"))
        assertNull(FuzzyMatch.score("", "a"))
    }

    @Test
    fun `an empty query matches everything with zero`() {
        assertEquals(0, FuzzyMatch.score("org-schedule", ""))
        assertEquals(0, FuzzyMatch.score("", ""))
        assertEquals(0, FuzzyMatch.score("любая строка", ""))
    }

    @Test
    fun `a prefix match gets the largest bonus`() {
        val prefix = score("org-todo", "org")
        val wordStart = score("my-org-todo", "org")
        val scattered = score("open-river-gate", "org")

        assertTrue(prefix > wordStart, "prefix $prefix must beat word start $wordStart")
        assertTrue(wordStart > scattered, "word start $wordStart must beat scattered $scattered")
    }

    @Test
    fun `consecutive matches beat the same characters spread out`() {
        val consecutive = score("abc-sched", "sched")
        val spread = score("sxcyhzed", "sched")

        assertTrue(consecutive > spread, "consecutive $consecutive must beat spread $spread")
    }

    @Test
    fun `shorter text wins when the matches are otherwise the same`() {
        assertTrue(score("sched", "sched") > score("scheduler", "sched"))
    }

    @Test
    fun `rank keeps only matching candidates, best first`() {
        val candidates = listOf("org-todo", "org-schedule", "isearch-forward")

        assertEquals(
            listOf("org-schedule"),
            FuzzyMatch.rank(candidates, "sched") { listOf(it) },
        )
    }

    @Test
    fun `rank orders by score, not by input order`() {
        val candidates = listOf("x-org", "org", "org-schedule")

        assertEquals(
            listOf("org", "org-schedule", "x-org"),
            FuzzyMatch.rank(candidates, "org") { listOf(it) },
        )
    }

    @Test
    fun `rank is stable for equal scores`() {
        val candidates = listOf("org-xa", "org-xb", "org-xc")

        assertEquals(
            candidates,
            FuzzyMatch.rank(candidates, "org-x") { listOf(it) },
        )
    }

    @Test
    fun `rank uses the best score across id and aliases`() {
        val aliases = mapOf(
            "org-schedule" to listOf("org-schedule"),
            "org-todo" to listOf("org-todo", "расписание"),
        )

        assertEquals(
            listOf("org-todo"),
            FuzzyMatch.rank(listOf("org-schedule", "org-todo"), "распис") { aliases.getValue(it) },
        )
    }

    @Test
    fun `rank takes the best score across every text of a candidate`() {
        val texts = mapOf(
            "org-schedule" to listOf("org-schedule", "расписание"),
            "org-todo" to listOf("org-todo", "расписание"),
        )

        // Both match only through the shared alias and score the same, so the
        // input order is preserved.
        assertEquals(
            listOf("org-schedule", "org-todo"),
            FuzzyMatch.rank(listOf("org-schedule", "org-todo"), "распис") { texts.getValue(it) },
        )
    }

    @Test
    fun `an empty query keeps the input order`() {
        val candidates = listOf("b", "a", "c")

        assertEquals(candidates, FuzzyMatch.rank(candidates, "") { listOf(it) })
    }

    @Test
    fun `rank with no matches is empty`() {
        assertEquals(
            emptyList(),
            FuzzyMatch.rank(listOf("org-todo", "widen"), "zzz") { listOf(it) },
        )
    }
}
