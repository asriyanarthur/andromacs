package com.example.andromacs.core.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the pure replacement engine (S-044 FR-R1, T-256): matches,
 * $1-groups, literal quoting, error values, wrap pick, empty pattern.
 */
class ReplaceEngineTest {

    private fun found(text: String, pattern: String, replacement: String, regex: Boolean): List<ReplaceEngine.Match> {
        val scan = ReplaceEngine.scan(text, pattern, replacement, regex)
        assertTrue("expected Found, got $scan", scan is ReplaceEngine.Scan.Found)
        return (scan as ReplaceEngine.Scan.Found).matches
    }

    @Test
    fun `literal matches are case-sensitive substrings`() {
        val matches = found("Door door DOOR", "door", "x", regex = false)
        assertEquals(listOf(5 until 9), matches.map { it.start until it.end })
        assertEquals(listOf("x"), matches.map { it.replacement })
    }

    @Test
    fun `literal pattern quotes regex metacharacters`() {
        // «a.b» как literal НЕ матчит «aXb» (Pattern.quote).
        val matches = found("a.b aXb a.b", "a.b", "Z", regex = false)
        assertEquals(listOf(0 until 3, 8 until 11), matches.map { it.start until it.end })
    }

    @Test
    fun `literal replacement keeps dollar and backslash literal`() {
        // FR-R1.4: экранирование \/$ в literal-режиме (Matcher.quoteReplacement).
        val matches = found("cost", "cost", "$1\\n", regex = false)
        assertEquals(listOf("$1\\n"), matches.map { it.replacement })
    }

    @Test
    fun `regex groups expand in replacement`() {
        val matches = found("John Smith", "(\\w+) (\\w+)", "$2 $1", regex = true)
        assertEquals(1, matches.size)
        assertEquals("Smith John", matches[0].replacement)
        assertEquals(0 until 10, matches[0].start until matches[0].end)
    }

    @Test
    fun `regex dollar-zero expands to the whole match`() {
        val matches = found("ab ab", "a.", "[$0]", regex = true)
        assertEquals(listOf("[ab]", "[ab]"), matches.map { it.replacement })
    }

    @Test
    fun `regex replacement backslash escapes dollar`() {
        val matches = found("ab", "ab", "\\$1", regex = true)
        assertEquals(listOf("$1"), matches.map { it.replacement })
    }

    @Test
    fun `empty replacement deletes the match`() {
        val matches = found("a-b-c", "-", "", regex = false)
        assertEquals(2, matches.size)
        assertTrue(matches.all { it.replacement.isEmpty() })
    }

    @Test
    fun `matches are non-overlapping and zero-width skipped`() {
        // «aa» в «aaa»: один матч (non-overlapping), затем zero-width пропуск.
        val matches = found("aaa", "aa", "x", regex = false)
        assertEquals(listOf(0 until 2), matches.map { it.start until it.end })
        // Zero-width паттерн не даёт матчей (нечего заменять).
        assertTrue(found("abc", "(?=a)", "x", regex = true).isEmpty())
        assertTrue(found("abc", "x*", "y", regex = true).isEmpty())
    }

    @Test
    fun `empty pattern is an error value before traversal`() {
        val scan = ReplaceEngine.scan("text", "", "x", regexMode = false)
        assertEquals(
            ReplaceEngine.Scan.Invalid(ReplaceEngine.InvalidReason.EMPTY_PATTERN, "empty pattern"),
            scan,
        )
    }

    @Test
    fun `invalid regex is an error value even over empty text`() {
        val scan = ReplaceEngine.scan("", "[unclosed", "x", regexMode = true)
        assertTrue(scan is ReplaceEngine.Scan.Invalid)
        assertEquals(
            ReplaceEngine.InvalidReason.BAD_REGEX,
            (scan as ReplaceEngine.Scan.Invalid).reason,
        )
        // Literal-режим тот же паттерн компилирует (quote) — ошибки нет.
        assertTrue(ReplaceEngine.scan("[unclosed", "[unclosed", "x", regexMode = false) is ReplaceEngine.Scan.Found)
    }

    @Test
    fun `invalid replacement is reported before traversal`() {
        // Неизвестная группа $9 (в паттерне одна группа).
        val noGroup = ReplaceEngine.scan("ab", "(a)b", "$9", regexMode = true)
        assertTrue(noGroup is ReplaceEngine.Scan.Invalid)
        assertEquals(
            ReplaceEngine.InvalidReason.BAD_REPLACEMENT,
            (noGroup as ReplaceEngine.Scan.Invalid).reason,
        )
        // Висячий $ в конце.
        val dangling = ReplaceEngine.scan("ab", "ab", "x$", regexMode = true)
        assertTrue(dangling is ReplaceEngine.Scan.Invalid)
        assertEquals(
            ReplaceEngine.InvalidReason.BAD_REPLACEMENT,
            (dangling as ReplaceEngine.Scan.Invalid).reason,
        )
        // Висячий backslash.
        val backslash = ReplaceEngine.scan("ab", "ab", "x\\", regexMode = true)
        assertTrue(backslash is ReplaceEngine.Scan.Invalid)
        assertEquals(
            ReplaceEngine.InvalidReason.BAD_REPLACEMENT,
            (backslash as ReplaceEngine.Scan.Invalid).reason,
        )
    }

    @Test
    fun `replacement error on a later match aborts the whole scan`() {
        // Группа 2 существует, но ошибка висячего $ — на любом матче;
        // скан обязан вернуть Invalid, а не частичный Found.
        val scan = ReplaceEngine.scan("ab ab", "(a)(b)", "$2$", regexMode = true)
        assertTrue(scan is ReplaceEngine.Scan.Invalid)
    }

    @Test
    fun `no matches is an empty Found`() {
        assertTrue(found("abc", "zzz", "x", regex = false).isEmpty())
        assertTrue(found("", "a", "x", regex = false).isEmpty())
    }

    @Test
    fun `firstFrom picks the first match at or after the offset`() {
        val matches = found("a a a", "a", "x", regex = false)
        assertEquals(0, ReplaceEngine.firstFrom(matches, 0)!!.start)
        assertEquals(2, ReplaceEngine.firstFrom(matches, 1)!!.start)
        assertEquals(4, ReplaceEngine.firstFrom(matches, 4)!!.start)
        assertNull(ReplaceEngine.firstFrom(matches, 5))
    }

    @Test
    fun `firstFrom honours the wrap limit`() {
        val matches = found("a a a", "a", "x", regex = false)
        // Wrap-фаза: только матчи ДО лимита (исходная позиция курсора).
        assertEquals(0, ReplaceEngine.firstFrom(matches, 0, wrapLimit = 3)!!.start)
        assertEquals(2, ReplaceEngine.firstFrom(matches, 2, wrapLimit = 3)!!.start)
        assertNull(ReplaceEngine.firstFrom(matches, 3, wrapLimit = 3))
        assertNull(ReplaceEngine.firstFrom(matches, 0, wrapLimit = 0))
    }

    @Test
    fun `groups expand independently per match`() {
        val matches = found("x1 y2", "(\\w)(\\d)", "$2$1", regex = true)
        assertEquals(listOf("1x", "2y"), matches.map { it.replacement })
        assertEquals(listOf(0 until 2, 3 until 5), matches.map { it.start until it.end })
    }
}
