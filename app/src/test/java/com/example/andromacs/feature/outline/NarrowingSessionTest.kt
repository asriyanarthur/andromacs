package com.example.andromacs.feature.outline

import com.example.andromacs.core.parser.OutlineFilter
import com.example.andromacs.core.parser.OutlineFocus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the process-wide narrowing store (S-017 FR-1, TC-4, T-101).
 *
 * The store is a plain class without Android dependencies, so these tests need
 * no SDK beyond the `:app` unit-test task.
 */
class NarrowingSessionTest {

    private val session = NarrowingSession()

    private val focus = OutlineFocus(title = "Child", level = 2, startLine = 4)

    @Test
    fun `an unknown path has an empty state`() {
        assertEquals(FileNarrowing(), session.current("missing.org"))
        assertTrue(session.states.value.isEmpty())
        assertFalse(session.current("missing.org").isActive)
    }

    @Test
    fun `setFilter stores the filter and keeps the focus`() {
        session.setFocus("todo.org", focus, 4..9)

        val filter = OutlineFilter(todoKeywords = setOf("TODO"))
        session.setFilter("todo.org", filter)

        assertEquals(filter, session.current("todo.org").filter)
        assertEquals(focus, session.current("todo.org").focus)
        assertEquals(4..9, session.current("todo.org").focusRange)
    }

    @Test
    fun `setFocus stores the anchor and the resolved range`() {
        session.setFocus("todo.org", focus, 4..9)

        assertEquals(focus, session.current("todo.org").focus)
        assertEquals(4..9, session.current("todo.org").focusRange)
        assertTrue(session.current("todo.org").isActive)
    }

    @Test
    fun `setFocus with a null anchor behaves like clearFocus`() {
        session.setFocus("todo.org", focus, 4..9)
        session.setFilter("todo.org", OutlineFilter(tags = setOf("home")))

        session.setFocus("todo.org", null, null)

        assertNull(session.current("todo.org").focus)
        assertNull(session.current("todo.org").focusRange)
        assertTrue(session.current("todo.org").filter.isActive)
    }

    @Test
    fun `clearFocus keeps the filter (widen)`() {
        session.setFocus("todo.org", focus, 4..9)
        session.setFilter("todo.org", OutlineFilter(priority = 'A'))

        session.clearFocus("todo.org")

        assertNull(session.current("todo.org").focus)
        assertNull(session.current("todo.org").focusRange)
        assertEquals(OutlineFilter(priority = 'A'), session.current("todo.org").filter)
        assertTrue(session.current("todo.org").isActive)
    }

    @Test
    fun `clear drops both filter and focus of that file`() {
        session.setFocus("todo.org", focus, 4..9)
        session.setFilter("todo.org", OutlineFilter(text = "child"))

        session.clear("todo.org")

        assertEquals(FileNarrowing(), session.current("todo.org"))
        assertFalse(session.states.value.containsKey("todo.org"))
    }

    @Test
    fun `state is isolated per path`() {
        session.setFocus("a.org", focus, 4..9)
        session.setFilter("a.org", OutlineFilter(todoKeywords = setOf("TODO")))

        assertEquals(FileNarrowing(), session.current("b.org"))
        assertFalse(session.current("b.org").isActive)

        session.setFilter("b.org", OutlineFilter(text = "other"))

        assertEquals(OutlineFilter(todoKeywords = setOf("TODO")), session.current("a.org").filter)
        assertEquals(focus, session.current("a.org").focus)
        assertEquals(OutlineFilter(text = "other"), session.current("b.org").filter)
        assertNull(session.current("b.org").focus)
    }

    @Test
    fun `clearing one path does not touch another`() {
        session.setFilter("a.org", OutlineFilter(tags = setOf("home")))
        session.setFilter("b.org", OutlineFilter(tags = setOf("work")))

        session.clear("a.org")

        assertEquals(FileNarrowing(), session.current("a.org"))
        assertEquals(OutlineFilter(tags = setOf("work")), session.current("b.org").filter)
    }

    @Test
    fun `states flow publishes every change`() {
        val seen = mutableListOf<FileNarrowing>()
        session.setFilter("a.org", OutlineFilter(todoKeywords = setOf("TODO")))
        seen += session.states.value.getValue("a.org")

        session.setFocus("a.org", focus, 4..9)
        seen += session.states.value.getValue("a.org")

        session.clearFocus("a.org")
        seen += session.states.value.getValue("a.org")

        assertEquals(3, seen.size)
        assertTrue(seen[0].filter.isActive)
        assertNull(seen[0].focus)
        assertEquals(focus, seen[1].focus)
        assertNull(seen[2].focus)
        assertTrue(seen[2].filter.isActive)
    }

    @Test
    fun `asOutlineNarrowing projects filter and focus`() {
        val filter = OutlineFilter(text = "child")
        session.setFilter("todo.org", filter)
        session.setFocus("todo.org", focus, 4..9)

        val narrowing = session.current("todo.org").asOutlineNarrowing()

        assertEquals(filter, narrowing.filter)
        assertEquals(focus, narrowing.focus)
        assertTrue(narrowing.isActive)
    }
}
