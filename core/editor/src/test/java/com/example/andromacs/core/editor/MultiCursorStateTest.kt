package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * TC-1 (S-064 §14, T-362): fan-out insert/delete/newline/move/set-mark over
 * N cursors — exact text and offsets, end→start order, coincident-point
 * merge, region-aware transient-mark semantics. Mutation control: precise
 * offset assertions catch a wrong remap direction or a missing merge.
 */
class MultiCursorStateTest {

    private fun buffer(text: String) = EditorBuffer.fromText(text)

    @Test
    fun `insert fans out to all cursors with exact offsets`() {
        val b = buffer("aaa\nbbb\nccc\n")
        val state = MultiCursorState(listOf(FakeCursor(5), FakeCursor(9)))
        val res = state.insert(b, MasterCursor(1), "X")
        assertEquals("aXaa\nbXbb\ncXcc\n", res.buffer.editableText())
        assertEquals(2, res.masterPoint)
        assertEquals(listOf(7, 12), res.cursors.map { it.point })
        assertTrue(res.cursors.all { it.mark == null })
    }

    @Test
    fun `two cursors on one line shift independently`() {
        val b = buffer("aaa\nbbb\n")
        val state = MultiCursorState(listOf(FakeCursor(2)))
        val res = state.insert(b, MasterCursor(1), "X")
        // Inserts at 1 and 2 of "aaa" → a X a X a.
        assertEquals("aXaXa\nbbb\n", res.buffer.editableText())
        assertEquals(2, res.masterPoint)
        assertEquals(listOf(4), res.cursors.map { it.point })
    }

    @Test
    fun `insert fans out to master and fake with independent shifts`() {
        val b = buffer("abcdef\n")
        // Master 1 and fake 4 both insert X: a X b c d X e f.
        val res = MultiCursorState(listOf(FakeCursor(4))).insert(b, MasterCursor(1), "X")
        assertEquals("aXbcdXef\n", res.buffer.editableText())
        assertEquals(2, res.masterPoint)
        assertEquals(listOf(6), res.cursors.map { it.point })
    }

    @Test
    fun `coincident points merge — master wins`() {
        val b = buffer("aaa\nbbb\n")
        val state = MultiCursorState(listOf(FakeCursor(2)))
        val res = state.move(b, MasterCursor(1), EmacsMotion.Command.BEGINNING_OF_LINE)
        assertEquals(0, res.masterPoint)
        assertTrue(res.cursors.isEmpty())
        assertSame(b, res.buffer)
    }

    @Test
    fun `duplicate fake points keep the first in buffer order`() {
        val merged = MultiCursorState.mergeCollisions(
            masterPoint = 5,
            masterMark = null,
            fakes = listOf(FakeCursor(5), FakeCursor(3, 1), FakeCursor(3), FakeCursor(9)),
        )
        assertEquals(listOf(FakeCursor(3, 1), FakeCursor(9)), merged)
    }

    @Test
    fun `deleteBackward at line start joins lines`() {
        val b = buffer("a\nb\n")
        val res = MultiCursorState().deleteBackward(b, MasterCursor(2))
        assertEquals("ab\n", res.buffer.editableText())
        assertEquals(1, res.masterPoint)
    }

    @Test
    fun `deleteBackward fans out`() {
        val b = buffer("aaa\nbbb\n")
        val state = MultiCursorState(listOf(FakeCursor(5)))
        val res = state.deleteBackward(b, MasterCursor(2))
        assertEquals("aa\nbb\n", res.buffer.editableText())
        assertEquals(1, res.masterPoint)
        assertEquals(listOf(3), res.cursors.map { it.point })
    }

    @Test
    fun `deleteForward fans out`() {
        val b = buffer("abc\ndef\n")
        val state = MultiCursorState(listOf(FakeCursor(4)))
        val res = state.deleteForward(b, MasterCursor(1))
        // Master 1 deletes 'b'; fake 4 deletes 'd' (line 1 col 0).
        assertEquals("ac\nef\n", res.buffer.editableText())
        assertEquals(1, res.masterPoint)
        assertEquals(listOf(3), res.cursors.map { it.point })
    }

    @Test
    fun `deleteForward clamps ranges at pointMax`() {
        // T-373 D4: граница доступной области (EGV сужения) клампится.
        val b = buffer("abc\ndef\n")
        val state = MultiCursorState(listOf(FakeCursor(4)))
        val res = state.deleteForward(b, MasterCursor(1), pointMax = 5)
        assertEquals("ac\nef\n", res.buffer.editableText())
    }

    @Test
    fun `deleteForward at pointMax is inert`() {
        // T-373 D4: C-d на EGV — end-of-buffer, скрытый хвост не удаляется.
        val b = buffer("abc\ndef\n")
        val res = MultiCursorState().deleteForward(b, MasterCursor(4), pointMax = 4)
        assertEquals("abc\ndef\n", res.buffer.editableText())
        assertEquals(4, res.masterPoint)
    }

    @Test
    fun `deleteBackward at pointMin is inert`() {
        // T-373 D4: DEL на B — beginning-of-buffer, текст до сужения цел.
        val b = buffer("aaa\nbbb\n")
        val res = MultiCursorState().deleteBackward(b, MasterCursor(4), pointMin = 4)
        assertEquals("aaa\nbbb\n", res.buffer.editableText())
        assertEquals(4, res.masterPoint)
    }

    @Test
    fun `newline fans out`() {
        val b = buffer("aaa\nbbb\n")
        val state = MultiCursorState(listOf(FakeCursor(5)))
        val res = state.newline(b, MasterCursor(1))
        assertEquals("a\naa\nb\nbb\n", res.buffer.editableText())
        assertEquals(2, res.masterPoint)
        assertEquals(listOf(7), res.cursors.map { it.point })
    }

    @Test
    fun `move fans out and keeps marks`() {
        val b = buffer("aaa\nbbb\n")
        val state = MultiCursorState(listOf(FakeCursor(5, 4)))
        val res = state.move(b, MasterCursor(1, 0), EmacsMotion.Command.FORWARD_CHAR)
        assertEquals(2, res.masterPoint)
        assertEquals(0, res.masterMark)
        assertEquals(listOf(FakeCursor(6, 4)), res.cursors)
        assertSame(b, res.buffer)
    }

    @Test
    fun `move outside the fan-out whitelist throws`() {
        val b = buffer("aaa\n")
        assertFailsWith<IllegalArgumentException> {
            MultiCursorState().move(b, MasterCursor(1), EmacsMotion.Command.BEGINNING_OF_BUFFER)
        }
        assertFailsWith<IllegalArgumentException> {
            MultiCursorState().move(b, MasterCursor(1), EmacsMotion.Command.END_OF_BUFFER)
        }
    }

    @Test
    fun `setMark toggles per cursor independently`() {
        val b = buffer("aaa\nbbb\nccc\n")
        val state = MultiCursorState(listOf(FakeCursor(5), FakeCursor(9, 3)))
        val res = state.setMark(b, MasterCursor(1))
        assertEquals(1, res.masterMark)
        assertEquals(listOf(FakeCursor(5, 5), FakeCursor(9, null)), res.cursors)
        assertSame(b, res.buffer)
        // Second C-SPC toggles per cursor: marked ones deactivate, unmarked set.
        val off = MultiCursorState(res.cursors).setMark(b, MasterCursor(res.masterPoint, res.masterMark))
        assertNull(off.masterMark)
        assertEquals(listOf(FakeCursor(5, null), FakeCursor(9, 9)), off.cursors)
    }

    @Test
    fun `master region is replaced and mark cleared, fake without mark inserts`() {
        val b = buffer("aaa\nbbb\nccc\n")
        val state = MultiCursorState(listOf(FakeCursor(5)))
        val res = state.insert(b, MasterCursor(3, 0), "X")
        assertEquals("X\nbXbb\nccc\n", res.buffer.editableText())
        assertEquals(1, res.masterPoint)
        assertNull(res.masterMark)
        assertEquals(listOf(4), res.cursors.map { it.point })
    }

    @Test
    fun `fake with mark replaces its own region`() {
        val b = buffer("aaa\nbbb\nccc\n")
        val state = MultiCursorState(listOf(FakeCursor(7, 4)))
        val res = state.insert(b, MasterCursor(1), "Y")
        assertEquals("aYaa\nY\nccc\n", res.buffer.editableText())
        assertEquals(2, res.masterPoint)
        assertEquals(listOf(6), res.cursors.map { it.point })
        assertNull(res.cursors[0].mark)
    }

    @Test
    fun `backward region orientation is preserved on replace`() {
        val b = buffer("aaa\nbbb\n")
        // Master point 0, mark 3 (backward selection): replace → point at 1.
        val res = MultiCursorState().insert(b, MasterCursor(0, 3), "X")
        assertEquals("X\nbbb\n", res.buffer.editableText())
        assertEquals(1, res.masterPoint)
        assertNull(res.masterMark)
    }

    @Test
    fun `multi-char insert fans out as one string`() {
        val b = buffer("aa\nbb\n")
        val state = MultiCursorState(listOf(FakeCursor(3)))
        val res = state.insert(b, MasterCursor(1), "XYZ")
        // Fake 3 = line 1 col 0 → XYZ before "bb".
        assertEquals("aXYZa\nXYZbb\n", res.buffer.editableText())
        assertEquals(4, res.masterPoint)
        assertEquals(listOf(9), res.cursors.map { it.point })
    }

    @Test
    fun `deleteBackward clamps at buffer start`() {
        val b = buffer("ab\n")
        val res = MultiCursorState().deleteBackward(b, MasterCursor(0))
        assertEquals("ab\n", res.buffer.editableText())
        assertEquals(0, res.masterPoint)
    }

    // --- T-364 (аддитивное ядро): M-y fan-out + remap для фолбэка -----------

    @Test
    fun `replaceLastYank replaces the anchor range at every cursor`() {
        val b = buffer("aXXa\nbXXb\n")
        // Последний yank длины 2: master point 3 (после "aXX"), fake 8.
        val state = MultiCursorState(listOf(FakeCursor(8)))
        val res = state.replaceLastYank(b, MasterCursor(3), lastLength = 2, text = "Y")
        assertEquals("aYa\nbYb\n", res.buffer.editableText())
        assertEquals(2, res.masterPoint)
        assertEquals(listOf(6), res.cursors.map { it.point })
    }

    @Test
    fun `replaceLastYank clamps the anchor to the buffer start`() {
        val b = buffer("ab\ncd\n")
        // Point 1, длина 5 → якорь clamp'ится к 0.
        val res = MultiCursorState().replaceLastYank(b, MasterCursor(1), lastLength = 5, text = "Z")
        assertEquals("Zb\ncd\n", res.buffer.editableText())
        assertEquals(1, res.masterPoint)
    }

    @Test
    fun `replaceLastYank uses the anchor, clears marks, keeps order`() {
        val b = buffer("aXXa\nbXXb\n")
        // Master region [1,3), fake с mark [6,8): якорь M-y — point − длина,
        // mark не участвует; после замены mark'и сняты.
        val state = MultiCursorState(listOf(FakeCursor(8, 6)))
        val res = state.replaceLastYank(b, MasterCursor(3, 1), lastLength = 2, text = "Y")
        assertEquals("aYa\nbYb\n", res.buffer.editableText())
        assertEquals(2, res.masterPoint)
        assertNull(res.masterMark)
        assertEquals(listOf(6), res.cursors.map { it.point })
        assertNull(res.cursors[0].mark)
    }

    @Test
    fun `remapOffset shifts after, clamps inside, keeps before`() {
        val edit = EditorBuffer.RangeEdit(2, 5, "XY")
        assertEquals(1, MultiCursorState.remapOffset(1, edit)) // до правки
        assertEquals(4, MultiCursorState.remapOffset(2, edit)) // начало → конец замены
        assertEquals(4, MultiCursorState.remapOffset(4, edit)) // внутри → clamp
        assertEquals(4, MultiCursorState.remapOffset(5, edit)) // конец → конец замены
        assertEquals(6, MultiCursorState.remapOffset(7, edit)) // после → сдвиг (delta −1)
        // Удаление: delta отрицательный.
        val del = EditorBuffer.RangeEdit(2, 5, "")
        assertEquals(2, MultiCursorState.remapOffset(4, del))
        assertEquals(4, MultiCursorState.remapOffset(7, del))
    }
}