package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Inplace regex search (S-043 FR-5, T-254): ranges, case sensitivity, error as
 * a value, non-overlap and zero-width handling — the [TextFindTest] counterpart
 * for the regex mode of the «Найти» panels.
 */
class RegexFindTest {

    private fun ranges(text: String, query: String): List<IntRange> {
        val result = RegexFind.matches(text, query)
        assertIs<FindResult.Found>(result)
        return result.ranges
    }

    @Test
    fun `finds every occurrence left to right`() {
        assertEquals(listOf(0..3, 5..8, 10..13), ranges("dver dver dver", "dver"))
    }

    @Test
    fun `a character class matches alternatives`() {
        assertEquals(listOf(0..2, 4..6), ranges("cat cot cut", "c[ao]t"))
    }

    @Test
    fun `regex is case-sensitive by default`() {
        assertEquals(listOf(5..8), ranges("Door DOOR", "DOOR"))
        assertEquals(emptyList(), ranges("Door DOOR", "door"))
    }

    @Test
    fun `inline i flag makes regex case-insensitive`() {
        assertEquals(listOf(0..3, 5..8), ranges("Door DOOR", "(?i)door"))
    }

    @Test
    fun `overlapping candidates are skipped`() {
        assertEquals(listOf(0..1, 2..3), ranges("aaaa", "aa"))
        assertEquals(listOf(0..1), ranges("aaa", "aa"))
    }

    @Test
    fun `an empty query matches nothing`() {
        assertEquals(emptyList(), ranges("TODO Fix the door", ""))
        assertEquals(emptyList(), ranges("", "door"))
    }

    @Test
    fun `no matches yields an empty list`() {
        assertEquals(emptyList(), ranges("TODO Fix the door", "window"))
    }

    @Test
    fun `an invalid pattern is a value not an exception`() {
        val result = RegexFind.matches("TODO Fix the door", "[unclosed")
        assertIs<FindResult.InvalidRegex>(result)
        assertTrue(result.message.isNotEmpty())
    }

    @Test
    fun `an invalid pattern over empty text still reports the error`() {
        // The compile error is a value surfaced even when there is nothing to
        // scan — the panel shows it honestly, never a crash.
        val result = RegexFind.matches("", "[unclosed")
        assertIs<FindResult.InvalidRegex>(result)
        assertTrue(result.message.isNotEmpty())
    }

    @Test
    fun `zero-width matches are skipped without looping`() {
        assertEquals(emptyList(), ranges("abc", "x*"))
        assertEquals(listOf(0..0, 2..2), ranges("aba", "a"))
    }

    @Test
    fun `multi-line text reports ranges at their global offsets`() {
        val text = "* TODO Door\nbody mentions the door\n* DONE Done"
        assertEquals(listOf(7..10, 30..33), ranges(text, "(?i)door"))
    }

    @Test
    fun `anchors match per the whole text`() {
        assertEquals(listOf(0..2), ranges("abc def", "^abc"))
        assertEquals(listOf(4..6), ranges("abc def", "def$"))
    }
}