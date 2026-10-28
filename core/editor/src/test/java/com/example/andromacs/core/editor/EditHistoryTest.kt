package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Snapshot history tests (T-031). */
class EditHistoryTest {

    private val initial = EditorBuffer.fromText("one\ntwo\n")

    @Test
    fun `undo and redo walk the edit chain`() {
        val history = EditHistory(initial)
        val second = history.record(initial.replaceLine(0, "ONE"))
        val third = history.record(second.replaceLine(1, "TWO"))

        assertEquals("ONE\ntwo\n", history.undo()?.text())
        assertEquals("one\ntwo\n", history.undo()?.text())
        assertFalse(history.canUndo)
        assertNull(history.undo())

        assertEquals("ONE\ntwo\n", history.redo()?.text())
        assertEquals("ONE\nTWO\n", history.redo()?.text())
        assertFalse(history.canRedo)
        assertNull(history.redo())
        assertEquals(third.text(), history.buffer.text())
    }

    @Test
    fun `new edit after undo discards redo`() {
        val history = EditHistory(initial)
        history.record(initial.replaceLine(0, "ONE"))
        history.undo()
        assertTrue(history.canRedo)

        history.record(initial.replaceLine(1, "TWO"))

        assertFalse(history.canRedo)
        assertEquals("one\nTWO\n", history.buffer.text())
        assertNull(history.redo())
    }

    @Test
    fun `snapshot round-trip is byte exact for CRLF and BOM`() {
        val original = EditorBuffer.fromBytes(
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
                "a\r\nb\r\n".toByteArray(Charsets.UTF_8),
        )
        val history = EditHistory(original)
        history.record(original.replaceLine(0, "A"))
        history.undo()

        assertContentEquals(original.toBytes(), history.buffer.toBytes())
    }

    @Test
    fun `capacity keeps only the newest undo steps`() {
        val history = EditHistory(initial, capacity = 3)
        var buffer = initial
        repeat(6) { index ->
            buffer = history.record(buffer.replaceLine(0, "line-$index"))
        }

        assertEquals(3, history.undoCount)
        assertEquals("line-4", history.undo()?.text()?.lineSequence()?.first())
        assertEquals("line-3", history.undo()?.text()?.lineSequence()?.first())
        assertEquals("line-2", history.undo()?.text()?.lineSequence()?.first())
        assertFalse(history.canUndo)
    }

    @Test
    fun `byte budget evicts old snapshots but keeps one undo step`() {
        val history = EditHistory(initial, capacity = 100, maxBytes = 1)
        history.record(initial.replaceLine(0, "ONE"))
        history.record(initial.replaceLine(0, "TWO"))

        assertTrue(history.undoCount <= 1)
        assertEquals("ONE\ntwo\n", history.undo()?.text())
    }

    @Test
    fun `markSaved rebases dirty state of all snapshots`() {
        val history = EditHistory(initial)
        val edited = history.record(initial.replaceLine(0, "ONE"))
        assertTrue(edited.isDirty)

        val saved = history.markSaved()
        assertFalse(saved.isDirty)
        assertFalse(history.buffer.isDirty)

        val unsaved = history.undo()
        assertEquals("one\ntwo\n", unsaved?.text())
        assertTrue(unsaved?.isDirty == true)
        assertFalse(history.redo()?.isDirty == true)
    }

    @Test
    fun `undo to the saved content is clean`() {
        val history = EditHistory(initial)
        history.record(initial.replaceLine(0, "ONE"))
        history.markSaved()
        history.record(history.buffer.replaceLine(1, "TWO"))

        assertTrue(history.undo()?.isDirty == false)
        assertTrue(history.canRedo)
    }

    @Test
    fun `same buffer is not recorded twice`() {
        val history = EditHistory(initial)

        val returned = history.record(initial)

        assertSame(initial, returned)
        assertFalse(history.canUndo)
    }

    @Test
    fun `reset clears both stacks`() {
        val history = EditHistory(initial)
        history.record(initial.replaceLine(0, "ONE"))
        history.undo()
        assertTrue(history.canRedo)

        val reloaded = EditorBuffer.fromText("fresh\n")
        history.reset(reloaded)

        assertEquals("fresh\n", history.buffer.text())
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
    }
}
