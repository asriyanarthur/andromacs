package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/**
 * T-387: a session can open at the edit counter its buffer is already at, so
 * the owner that counts buffer edits (the editor view model) and the session
 * keep the same generation number.
 */
class ProjectedEditSessionInitialEditCountTest {

    private val text = "ab\ncd\n"

    @Test
    fun `session opens at the edit counter of its buffer`() {
        val session = ProjectedEditSession(
            "buf",
            text,
            listOf(SourceRange(0, text.length)),
            initialSelection = ProjectionSelection.point(2),
            revealPolicy = ProjectionRevealPolicy.ALL,
            initialEditCount = 7L,
        )
        assertEquals(7L, session.projection.editCount)
        assertEquals(ProjectionToken("buf", 7L, 0L), session.token)
    }

    @Test
    fun `an accepted edit moves the session to the next counter value`() {
        val session = ProjectedEditSession(
            "buf",
            text,
            listOf(SourceRange(0, text.length)),
            initialSelection = ProjectionSelection.point(2),
            revealPolicy = ProjectionRevealPolicy.ALL,
            initialEditCount = 7L,
        )
        val candidate = ProjectedValue("abX\ncd\n", ProjectionSelection.point(3))
        assertEquals(ProjectionDecision.ACCEPT, session.requestLive(session.fieldValue, candidate, composing = false))
        val effects = session.observe(candidate, composing = false, source = text)
        val edit = effects.single()
        assertIs<ProjectionEffect.ApplySourceEdit>(edit)
        assertEquals(EditorBuffer.RangeEdit(2, 2, "X"), edit.edit)
        assertEquals(8L, session.projection.editCount)
    }

    @Test
    fun `a negative counter is refused`() {
        assertFailsWith<IllegalArgumentException> {
            ProjectedEditSession(
                "buf",
                text,
                listOf(SourceRange(0, text.length)),
                revealPolicy = ProjectionRevealPolicy.ALL,
                initialEditCount = -1L,
            )
        }
    }

    @Test
    fun `without a counter the session still opens at zero`() {
        val session = ProjectedEditSession(
            "buf",
            text,
            listOf(SourceRange(0, text.length)),
            revealPolicy = ProjectionRevealPolicy.ALL,
        )
        assertEquals(0L, session.projection.editCount)
    }
}
