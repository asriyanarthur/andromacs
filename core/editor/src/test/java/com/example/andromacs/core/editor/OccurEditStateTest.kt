package com.example.andromacs.core.editor

import com.example.andromacs.core.parser.OccurMatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * TC-1 (S-065 §14, T-366): OccurEditState — insert/delete/newline
 * truncation/no-join, point, dirty set; absolute line numbers are never
 * edited. Mutation control: exact text/column assertions catch a missing
 * truncation, a join at column 0, an off-by-one point or a dirty mark that
 * survives typing back to the original.
 */
class OccurEditStateTest {

    private fun match(line: Int, text: String) = OccurMatch(line, text, emptyList())

    private fun snapshot() = listOf(
        match(2, "alpha"),
        match(5, "beta"),
        match(9, "gamma"),
    )

    @Test
    fun `enter keeps snapshot texts and puts point at first line start`() {
        val state = OccurEditState.enter(snapshot())
        assertEquals(listOf("alpha", "beta", "gamma"), state.texts)
        assertEquals(2, state.pointLine)
        assertEquals(0, state.pointColumn)
        assertFalse(state.isDirty)
        assertTrue(state.dirtyLines.isEmpty())
        assertTrue(state.editedTexts.isEmpty())
    }

    @Test
    fun `enter honors explicit point line and falls back for unknown line`() {
        val state = OccurEditState.enter(snapshot(), pointLine = 9)
        assertEquals(9, state.pointLine)
        assertEquals(0, state.pointColumn)
        val fallback = OccurEditState.enter(snapshot(), pointLine = 42)
        assertEquals(2, fallback.pointLine)
    }

    @Test
    fun `insert at point advances column and marks line dirty`() {
        val state = OccurEditState.enter(snapshot()).insert("X")
        assertEquals("Xalpha", state.currentText(2))
        assertEquals(1, state.pointColumn)
        assertEquals(2, state.pointLine)
        assertTrue(state.isDirty)
        assertEquals(setOf(2), state.dirtyLines)
        assertEquals(mapOf(2 to "Xalpha"), state.editedTexts)
        // Other lines keep their snapshot texts.
        assertEquals("beta", state.currentText(5))
        assertEquals("gamma", state.currentText(9))
        assertEquals(listOf("Xalpha", "beta", "gamma"), state.texts)
    }

    @Test
    fun `insert in middle and at end of the line`() {
        val mid = OccurEditState.enter(snapshot()).withPoint(2, 2).insert("X")
        assertEquals("alXpha", mid.currentText(2))
        assertEquals(3, mid.pointColumn)
        val end = OccurEditState.enter(snapshot()).withPoint(2, 5).insert("X")
        assertEquals("alphaX", end.currentText(2))
        assertEquals(6, end.pointColumn)
    }

    @Test
    fun `insert truncates at first newline`() {
        val state = OccurEditState.enter(snapshot()).insert("ab\ncd")
        assertEquals("abalpha", state.currentText(2))
        assertEquals(2, state.pointColumn)
        // The line count of the snapshot never changes (no new records).
        assertEquals(3, state.texts.size)
    }

    @Test
    fun `insert of pure newline is inert`() {
        val state = OccurEditState.enter(snapshot())
        assertSame(state, state.insert("\n"))
        assertSame(state, state.insert("\nmore"))
        assertSame(state, state.insert(""))
        assertFalse(state.isDirty)
    }

    @Test
    fun `insert truncates at lone CR (single-line safety)`() {
        val state = OccurEditState.enter(snapshot()).insert("ab\rcd")
        assertEquals("abalpha", state.currentText(2))
        assertEquals(2, state.pointColumn)
    }

    @Test
    fun `deleteBackward removes the unit before point`() {
        val state = OccurEditState.enter(snapshot()).withPoint(5, 2).deleteBackward()
        assertEquals("bta", state.currentText(5))
        assertEquals(1, state.pointColumn)
        assertEquals(setOf(5), state.dirtyLines)
    }

    // Ревью M86 (находка 2): не-BMP символы (суррогатные пары) — границы
    // КОДПОИНТОВ: DEL удаляет символ целиком, point не встаёт между половинами.

    @Test
    fun `deleteBackward removes a whole non-BMP character`() {
        val state = OccurEditState.enter(listOf(match(0, "a\uD83D\uDE00b")))
            .withPoint(0, 3)
            .deleteBackward()
        assertEquals("ab", state.currentText(0))
        assertEquals(1, state.pointColumn)
        assertEquals(setOf(0), state.dirtyLines)
    }

    @Test
    fun `deleteBackward after a non-BMP character removes the BMP unit before it`() {
        val state = OccurEditState.enter(listOf(match(0, "a\uD83D\uDE00b")))
            .withPoint(0, 4)
            .deleteBackward()
        assertEquals("a\uD83D\uDE00", state.currentText(0))
        assertEquals(3, state.pointColumn)
    }

    @Test
    fun `insert never splits a surrogate pair`() {
        val state = OccurEditState.enter(listOf(match(0, "\uD83D\uDE00x")))
            .withPoint(0, 1)
            .insert("y")
        assertEquals("y\uD83D\uDE00x", state.currentText(0))
        assertEquals(1, state.pointColumn)
    }

    @Test
    fun `withPoint never lands inside a surrogate pair`() {
        val state = OccurEditState.enter(listOf(match(0, "a\uD83D\uDE00b"))).withPoint(0, 2)
        assertEquals(1, state.pointColumn)
        // Границы пары — легальные позиции.
        assertEquals(3, state.withPoint(0, 3).pointColumn)
        assertEquals(4, state.withPoint(0, 99).pointColumn)
    }

    @Test
    fun `edited non-BMP text reaches the plan and the bytes whole`() {
        val edited = OccurEditState.enter(listOf(match(0, "a\uD83D\uDE00b")))
            .withPoint(0, 3)
            .deleteBackward()
            .editedTexts
        val plan = OccurEditApply.planApply(
            listOf(match(0, "a\uD83D\uDE00b")),
            edited,
            OccurApplyTargetKind.FILE,
            EditorBuffer.fromText("a\uD83D\uDE00b\n"),
        )
        val applied = plan as OccurApplyPlan.Applied
        assertEquals("ab\n", String(applied.buffer.toBytes(), Charsets.UTF_8))
    }

    @Test
    fun `deleteBackward at column zero never joins lines`() {
        val state = OccurEditState.enter(snapshot(), pointLine = 5)
        assertSame(state, state.deleteBackward())
        assertEquals("beta", state.currentText(5))
        assertEquals("alpha", state.currentText(2))
        assertFalse(state.isDirty)
    }

    @Test
    fun `deleteBackward on an empty line is inert`() {
        val state = OccurEditState.enter(listOf(match(0, "")))
        assertSame(state, state.deleteBackward())
        assertSame(state, state.insert("\n"))
    }

    @Test
    fun `typing back to original clears the dirty mark`() {
        val state = OccurEditState.enter(snapshot()).insert("X").deleteBackward()
        assertEquals("alpha", state.currentText(2))
        assertFalse(state.isDirty)
        assertTrue(state.editedTexts.isEmpty())
        assertEquals(0, state.pointColumn)
    }

    @Test
    fun `withPoint clamps column to current text length`() {
        val state = OccurEditState.enter(snapshot()).withPoint(5, 99)
        assertEquals(5, state.pointLine)
        assertEquals(4, state.pointColumn)
        val negative = state.withPoint(9, -3)
        assertEquals(9, negative.pointLine)
        assertEquals(0, negative.pointColumn)
    }

    @Test
    fun `withPoint on a line outside the snapshot is inert`() {
        val state = OccurEditState.enter(snapshot())
        assertSame(state, state.withPoint(4, 0))
        assertNull(state.currentText(4))
    }

    @Test
    fun `point clamps when the line shrinks`() {
        // Point at end of "beta"; deleting shrinks the line and point follows.
        val state = OccurEditState.enter(snapshot(), pointLine = 5)
            .withPoint(5, 4)
            .deleteBackward()
        assertEquals("bet", state.currentText(5))
        assertEquals(3, state.pointColumn)
        // A stale column beyond the new length clamps to the line end (FR-2).
        val clamped = state.withPoint(5, 4)
        assertEquals(3, clamped.pointColumn)
    }

    @Test
    fun `revert discards edits and clamps point to original length`() {
        val state = OccurEditState.enter(snapshot(), pointLine = 5)
            .withPoint(5, 4)
            .insert("XYZ")
        assertEquals("betaXYZ", state.currentText(5))
        val reverted = state.revert()
        assertFalse(reverted.isDirty)
        assertEquals(listOf("alpha", "beta", "gamma"), reverted.texts)
        assertEquals(5, reverted.pointLine)
        assertEquals(4, reverted.pointColumn)
        // Reverting a clean state is identity.
        assertSame(reverted, reverted.revert())
    }

    @Test
    fun `texts keep snapshot order and absolute numbers`() {
        val state = OccurEditState.enter(snapshot()).withPoint(9, 0).insert("!")
        assertEquals(listOf("alpha", "beta", "!gamma"), state.texts)
        assertEquals(listOf(2, 5, 9), state.matches.map { it.line })
        assertEquals(setOf(9), state.dirtyLines)
    }

    @Test
    fun `empty snapshot is inert`() {
        val state = OccurEditState.enter(emptyList())
        assertEquals(0, state.pointLine)
        assertEquals(0, state.pointColumn)
        assertTrue(state.texts.isEmpty())
        assertSame(state, state.insert("X"))
        assertSame(state, state.deleteBackward())
        assertFalse(state.isDirty)
    }

    @Test
    fun `edits on different lines accumulate independently`() {
        val state = OccurEditState.enter(snapshot())
            .insert("A")
            .withPoint(9, 5)
            .insert("B")
        assertEquals(mapOf(2 to "Aalpha", 9 to "gammaB"), state.editedTexts)
        assertEquals(listOf("Aalpha", "beta", "gammaB"), state.texts)
        // Point stays on its own line after the second edit.
        assertEquals(9, state.pointLine)
        assertEquals(6, state.pointColumn)
    }
}
