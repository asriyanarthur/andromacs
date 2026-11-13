package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * TODO badge mapping tests (T-025).
 */
class TodoBadgesTest {

    @Test
    fun `maps the default workflow keywords`() {
        assertEquals(TodoBadge.TODO, TodoBadges.badgeOf("TODO"))
        assertEquals(TodoBadge.NEXT, TodoBadges.badgeOf("NEXT"))
        assertEquals(TodoBadge.WAITING, TodoBadges.badgeOf("WAITING"))
        assertEquals(TodoBadge.DONE, TodoBadges.badgeOf("DONE"))
    }

    @Test
    fun `a done keyword of the set gets the DONE badge`() {
        assertEquals(TodoBadge.DONE, TodoBadges.badgeOf("CANCELLED"))
        assertEquals(TodoBadge.DONE, TodoBadges.badgeOf("CANCEL"))
        assertEquals(
            TodoBadge.DONE,
            TodoBadges.badgeOf(
                "SHIPPED",
                TodoKeywordSet(active = listOf("TODO"), done = listOf("SHIPPED")),
            ),
        )
        assertEquals(
            TodoBadge.OTHER,
            TodoBadges.badgeOf(
                "CANCELLED",
                TodoKeywordSet(active = listOf("TODO", "CANCELLED"), done = listOf("DONE")),
            ),
        )
    }

    @Test
    fun `no keyword has no badge`() {
        assertNull(TodoBadges.badgeOf(null))
    }

    @Test
    fun `unknown custom keyword gets a neutral badge`() {
        assertEquals(TodoBadge.OTHER, TodoBadges.badgeOf("PROJ"))
        assertEquals(TodoBadge.OTHER, TodoBadges.badgeOf("todo"))
    }
}
