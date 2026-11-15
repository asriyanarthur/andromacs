package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals

/** Inplace substring search: ranges, case-insensitivity, non-overlap (S-037 FR-S2, T-203). */
class TextFindTest {

    @Test
    fun `finds every occurrence left to right`() {
        assertEquals(
            listOf(0..3, 5..8, 10..13),
            TextFind.matches("dver dver dver", "dver"),
        )
    }

    @Test
    fun `matching is case-insensitive`() {
        assertEquals(
            listOf(0..3, 5..8),
            TextFind.matches("Door DOOR", "door"),
        )
        assertEquals(listOf(9..14), TextFind.matches("open the Window", "WINDOW"))
    }

    @Test
    fun `overlapping candidates are skipped`() {
        assertEquals(listOf(0..1, 2..3), TextFind.matches("aaaa", "aa"))
        assertEquals(listOf(0..1), TextFind.matches("aaa", "aa"))
        assertEquals(listOf(0..0, 2..2), TextFind.matches("aba", "a"))
    }

    @Test
    fun `an empty or blank query matches nothing`() {
        assertEquals(emptyList(), TextFind.matches("TODO Fix the door", ""))
        assertEquals(emptyList(), TextFind.matches("TODO Fix the door", "   "))
        assertEquals(emptyList(), TextFind.matches("", "door"))
    }

    @Test
    fun `no matches yields an empty list`() {
        assertEquals(emptyList(), TextFind.matches("TODO Fix the door", "window"))
        assertEquals(emptyList(), TextFind.matches("short", "longer than the text"))
    }

    @Test
    fun `multi-line text reports ranges at their global offsets`() {
        val text = "* TODO Door\nbody mentions the door\n* DONE Done"

        assertEquals(
            listOf(7..10, 30..33),
            TextFind.matches(text, "door"),
        )
    }

    @Test
    fun `a query containing a line break matches across lines`() {
        assertEquals(listOf(1..2), TextFind.matches("a\nb", "\nb"))
    }
}
