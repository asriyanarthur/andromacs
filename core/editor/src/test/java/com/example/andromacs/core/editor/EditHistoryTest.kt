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
        assertEquals(reloaded.toBytes().size.toLong(), history.totalBytes)
    }

    // --- T-151: snapshot accounting on large documents -----------------------

    /**
     * Document of [lineCount] lines, every line exactly [lineLength] characters
     * and every line LF-terminated, so its serialized size is
     * `lineCount * (lineLength + 1)` bytes and stays constant under
     * [editLine] edits.
     */
    private fun uniformBuffer(lineLength: Int, lineCount: Int): EditorBuffer {
        val text = StringBuilder(lineCount * (lineLength + 1))
        repeat(lineCount) { index ->
            text.append(('a' + index % 26).toString().repeat(lineLength)).append('\n')
        }
        return EditorBuffer.fromText(text.toString())
    }

    /** Equal-length replacement for line 0, so the snapshot size never drifts. */
    private fun editLine(lineLength: Int, index: Int): String =
        "edit-$index".padEnd(lineLength, 'x')

    @Test
    fun `totalBytes counts every snapshot exactly once`() {
        val lineLength = 64
        val buffer = uniformBuffer(lineLength, 64)
        val size = buffer.toBytes().size
        val history = EditHistory(buffer, capacity = 100, maxBytes = Int.MAX_VALUE)

        var current = buffer
        repeat(5) { index ->
            current = history.record(current.replaceLine(0, editLine(lineLength, index)))
        }

        // Five undo steps plus the current buffer, all of the same size.
        assertEquals(5, history.undoCount)
        // Compile-time guard: the accumulator is Long (no Int overflow).
        val total: Long = history.totalBytes
        assertEquals(6L * size, total)

        // Undo/redo move snapshots between stacks without re-counting them.
        repeat(3) { assertTrue(history.undo() != null) }
        assertEquals(6L * size, history.totalBytes)
        repeat(2) { assertTrue(history.redo() != null) }
        assertEquals(6L * size, history.totalBytes)
    }

    @Test
    fun `forty edits on a 400 KiB buffer keep forty undo steps`() {
        val lineLength = 63
        val lineCount = 6_384 // 6 384 × 64 = 408 576 B = 399 KiB, like large-400k.org
        val buffer = uniformBuffer(lineLength, lineCount)
        val size = buffer.toBytes().size
        assertEquals(408_576, size)
        // 41 snapshots of this size fit the 16 MiB budget.
        assertTrue(41L * size <= EditHistory.DEFAULT_MAX_BYTES)

        val history = EditHistory(buffer) // defaults: 100 steps / 16 MiB
        var current = buffer
        repeat(40) { index ->
            current = history.record(current.replaceLine(0, editLine(lineLength, index)))
            assertTrue(history.totalBytes <= EditHistory.DEFAULT_MAX_BYTES)
        }

        assertEquals(40, history.undoCount)
        assertEquals(41L * size, history.totalBytes)

        // The depth is real: all 40 steps are reachable, not just counted.
        repeat(40) { assertTrue(history.undo() != null) }
        assertFalse(history.canUndo)
    }

    @Test
    fun `byte budget caps the depth instead of overflowing`() {
        val lineLength = 63
        val buffer = uniformBuffer(lineLength, 6_384)
        val size = buffer.toBytes().size
        val history = EditHistory(buffer)

        var current = buffer
        repeat(60) { index ->
            current = history.record(current.replaceLine(0, editLine(lineLength, index)))
        }

        // 16 MiB / 408 576 B = 41 snapshots (current + 40 undo steps).
        val retained = EditHistory.DEFAULT_MAX_BYTES.toLong() / size
        assertEquals(41L, retained)
        assertEquals(retained - 1, history.undoCount.toLong())
        assertEquals(retained * size, history.totalBytes)
        assertTrue(history.totalBytes <= EditHistory.DEFAULT_MAX_BYTES)
    }
}
