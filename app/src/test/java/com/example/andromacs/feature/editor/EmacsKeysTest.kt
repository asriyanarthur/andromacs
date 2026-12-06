package com.example.andromacs.feature.editor

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.andromacs.core.editor.EmacsMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests of the Emacs key mapping and the single-char insertion detector
 * (S-047 FR-2/FR-2a, T-268).
 */
class EmacsKeysTest {

    // --- forChar -------------------------------------------------------------

    @Test
    fun ctrlLBindsRecenterOnlyWithCtrl() {
        assertEquals(EmacsKey.RECENTER, EmacsKey.forChar('l', ctrl = true, alt = false))
        assertNull(EmacsKey.forChar('l', ctrl = false, alt = false))
        assertNull(EmacsKey.forChar('l', ctrl = false, alt = true))
        assertEquals(EmacsKey.RECENTER, EmacsKey.forHardwareKey(Key.L, shift = false, ctrl = true, alt = false))
        assertNull(EmacsKey.forHardwareKey(Key.L, shift = false, ctrl = false, alt = false))
    }

    @Test
    fun ctrlMapsAllCommands() {
        val expected = mapOf(
            'f' to EmacsKey.FORWARD_CHAR,
            'b' to EmacsKey.BACKWARD_CHAR,
            'n' to EmacsKey.NEXT_LINE,
            'p' to EmacsKey.PREVIOUS_LINE,
            'a' to EmacsKey.BEGINNING_OF_LINE,
            'e' to EmacsKey.END_OF_LINE,
            'v' to EmacsKey.SCROLL_UP,
            's' to EmacsKey.ISEARCH_FORWARD,
            'r' to EmacsKey.ISEARCH_BACKWARD,
            'g' to EmacsKey.KEYBOARD_QUIT,
            // S-057 (T-309): recenter-top-bottom.
            'l' to EmacsKey.RECENTER,
        )
        for ((char, key) in expected) {
            assertEquals(key, EmacsKey.forChar(char, ctrl = true, alt = false))
            assertEquals(key, EmacsKey.forChar(char.uppercaseChar(), ctrl = true, alt = false))
        }
    }

    @Test
    fun altMapsWordPageAndBufferEdges() {
        assertEquals(EmacsKey.FORWARD_WORD, EmacsKey.forChar('f', ctrl = false, alt = true))
        assertEquals(EmacsKey.BACKWARD_WORD, EmacsKey.forChar('b', ctrl = false, alt = true))
        assertEquals(EmacsKey.SCROLL_DOWN, EmacsKey.forChar('v', ctrl = false, alt = true))
        assertEquals(EmacsKey.BEGINNING_OF_BUFFER, EmacsKey.forChar('<', ctrl = false, alt = true))
        assertEquals(EmacsKey.END_OF_BUFFER, EmacsKey.forChar('>', ctrl = false, alt = true))
        assertEquals(EmacsKey.FORWARD_WORD, EmacsKey.forChar('F', ctrl = false, alt = true))
    }

    @Test
    fun altXMapsToThePaletteCommand() {
        // S-058 FR-4 (T-310): Alt+x — M-x; редактор не вставляет `x`.
        assertEquals(EmacsKey.MX, EmacsKey.forChar('x', ctrl = false, alt = true))
        assertEquals(
            EmacsKey.MX,
            EmacsKey.forHardwareKey(Key.X, shift = false, ctrl = false, alt = true),
        )
        assertEquals("execute-extended-command", EmacsKey.MX.logName)
        assertNull(EmacsKey.MX.motion)
        // Ctrl+X остаётся неиспользованным (C-x префиксы — не в S-058).
        assertNull(EmacsKey.forChar('x', ctrl = true, alt = false))
    }

    @Test
    fun unboundCharactersReturnNull() {
        assertNull(EmacsKey.forChar('j', ctrl = true, alt = false))
        assertNull(EmacsKey.forChar('ы', ctrl = true, alt = false))
        assertNull(EmacsKey.forChar('f', ctrl = false, alt = false))
        assertNull(EmacsKey.forChar('s', ctrl = false, alt = true))
    }

    @Test
    fun ctrlWinsWhenBothModifiersActive() {
        assertEquals(EmacsKey.FORWARD_CHAR, EmacsKey.forChar('f', ctrl = true, alt = true))
        assertEquals(EmacsKey.NEXT_LINE, EmacsKey.forChar('n', ctrl = true, alt = true))
    }

    // --- forHardwareKey (physical keys; utf16CodePoint is 0 under Ctrl) ------

    @Test
    fun hardwareCtrlMapsPhysicalKeys() {
        assertEquals(EmacsKey.FORWARD_CHAR, EmacsKey.forHardwareKey(Key.F, false, ctrl = true, alt = false))
        assertEquals(EmacsKey.NEXT_LINE, EmacsKey.forHardwareKey(Key.N, false, ctrl = true, alt = false))
        assertEquals(EmacsKey.ISEARCH_FORWARD, EmacsKey.forHardwareKey(Key.S, false, ctrl = true, alt = false))
        assertEquals(EmacsKey.KEYBOARD_QUIT, EmacsKey.forHardwareKey(Key.G, false, ctrl = true, alt = false))
        assertNull(EmacsKey.forHardwareKey(Key.J, false, ctrl = true, alt = false))
    }

    @Test
    fun hardwareAltMapsWordsAndBufferEdges() {
        assertEquals(EmacsKey.FORWARD_WORD, EmacsKey.forHardwareKey(Key.F, false, ctrl = false, alt = true))
        assertEquals(EmacsKey.SCROLL_DOWN, EmacsKey.forHardwareKey(Key.V, false, ctrl = false, alt = true))
        assertEquals(
            EmacsKey.BEGINNING_OF_BUFFER,
            EmacsKey.forHardwareKey(Key.Comma, shift = true, ctrl = false, alt = true),
        )
        assertEquals(
            EmacsKey.END_OF_BUFFER,
            EmacsKey.forHardwareKey(Key.Period, shift = true, ctrl = false, alt = true),
        )
        // Without shift the comma/period are unbound.
        assertNull(EmacsKey.forHardwareKey(Key.Comma, shift = false, ctrl = false, alt = true))
    }

    @Test
    fun motionCommandsCarryVmCommandAndLogName() {
        assertEquals(EmacsMotion.Command.FORWARD_CHAR, EmacsKey.FORWARD_CHAR.motion)
        assertEquals("scroll-up-command", EmacsKey.SCROLL_UP.logName)
        assertNull(EmacsKey.ISEARCH_FORWARD.motion)
        assertNull(EmacsKey.KEYBOARD_QUIT.motion)
        assertEquals("keyboard-quit", EmacsKey.KEYBOARD_QUIT.logName)
    }

    // --- S-059 (T-314): mark / kill-ring keys -------------------------------

    @Test
    fun markKey_isNotTriggeredByAPressedModifierAlone() {
        // Регресс круга 2 T-317: одиночное нажатие Ctrl/Shift/Alt приходит в
        // превью-обработчик как символ NUL (`utf16CodePoint == 0`) — до фикса
        // это включало mark. Mark ставит только C-SPC/C-@ (Ctrl+Space/@/2).
        assertNull(EmacsKey.forChar('\u0000', ctrl = true, alt = false))
        assertNull(EmacsKey.forChar('\u0000', ctrl = false, alt = false))
        assertNull(EmacsKey.forChar('\u0000', ctrl = true, alt = true))
    }

    @Test
    fun markAndKillRingKeysMapOnBothPaths() {
        // C-SPC: Ctrl+Space (Compose reports ' ') and C-@ (the '@' character;
        // the physical Ctrl+2 path is covered by forHardwareKey below).
        assertEquals(EmacsKey.SET_MARK, EmacsKey.forChar(' ', ctrl = true, alt = false))
        assertEquals(EmacsKey.SET_MARK, EmacsKey.forChar('@', ctrl = true, alt = false))
        assertEquals(
            EmacsKey.SET_MARK,
            EmacsKey.forHardwareKey(Key.Spacebar, shift = false, ctrl = true, alt = false),
        )
        assertEquals(
            EmacsKey.SET_MARK,
            EmacsKey.forHardwareKey(Key.Two, shift = true, ctrl = true, alt = false),
        )
        // M-w / M-y — kill-ring-save / yank-pop.
        assertEquals(EmacsKey.KILL_RING_SAVE, EmacsKey.forChar('w', ctrl = false, alt = true))
        assertEquals(EmacsKey.YANK_POP, EmacsKey.forChar('y', ctrl = false, alt = true))
        assertEquals(
            EmacsKey.KILL_RING_SAVE,
            EmacsKey.forHardwareKey(Key.W, shift = false, ctrl = false, alt = true),
        )
        assertEquals(
            EmacsKey.YANK_POP,
            EmacsKey.forHardwareKey(Key.Y, shift = false, ctrl = false, alt = true),
        )
        // C-y — yank.
        assertEquals(EmacsKey.YANK, EmacsKey.forChar('y', ctrl = true, alt = false))
        assertEquals(
            EmacsKey.YANK,
            EmacsKey.forHardwareKey(Key.Y, shift = false, ctrl = true, alt = false),
        )
    }

    @Test
    fun markAndKillRingKeysCarryNoMotionAndUseEmacsLogNames() {
        assertEquals("set-mark-command", EmacsKey.SET_MARK.logName)
        assertEquals("kill-ring-save", EmacsKey.KILL_RING_SAVE.logName)
        assertEquals("yank", EmacsKey.YANK.logName)
        assertEquals("yank-pop", EmacsKey.YANK_POP.logName)
        assertNull(EmacsKey.SET_MARK.motion)
        assertNull(EmacsKey.KILL_RING_SAVE.motion)
        assertNull(EmacsKey.YANK.motion)
        assertNull(EmacsKey.YANK_POP.motion)
    }

    @Test
    fun ctrlSpaceWithoutCtrlStaysUnbound() {
        assertNull(EmacsKey.forChar(' ', ctrl = false, alt = false))
        assertNull(EmacsKey.forChar('w', ctrl = true, alt = false))
        assertNull(EmacsKey.forChar('w', ctrl = false, alt = false))
    }

    // --- insertedChar ---------------------------------------------------------

    private fun value(text: String, cursor: Int) = TextFieldValue(text, TextRange(cursor))

    @Test
    fun singleCharInsertionAtCursorIsDetected() {
        assertEquals('f', EmacsKey.insertedChar(value("ab", 2), value("abf", 3)))
        assertEquals('f', EmacsKey.insertedChar(value("ab", 0), value("fab", 1)))
        assertEquals('f', EmacsKey.insertedChar(value("ab", 1), value("afb", 2)))
        assertEquals('x', EmacsKey.insertedChar(value("", 0), value("x", 1)))
        assertEquals('<', EmacsKey.insertedChar(value("ab", 1), value("a<b", 2)))
    }

    @Test
    fun multiCharInsertionPassesThrough() {
        assertNull(EmacsKey.insertedChar(value("ab", 2), value("abfoo", 5)))
        assertNull(EmacsKey.insertedChar(value("", 0), value("abc", 3)))
    }

    @Test
    fun deletionAndReplacementPassThrough() {
        assertNull(EmacsKey.insertedChar(value("abc", 3), value("ab", 2)))
        // Autocorrect replaces a word: length may even grow by one.
        assertNull(EmacsKey.insertedChar(value("teh", 3), value("the ", 4)))
    }

    @Test
    fun selectionReplacementPassesThrough() {
        val old = TextFieldValue("abc", TextRange(0, 3))
        assertNull(EmacsKey.insertedChar(old, value("x", 1)))
    }

    @Test
    fun compositionPassesThrough() {
        val composing = TextFieldValue("ab", TextRange(2), composition = TextRange(1, 2))
        assertNull(EmacsKey.insertedChar(composing, value("abc", 3)))
        val newComposing = TextFieldValue("abc", TextRange(3), composition = TextRange(2, 3))
        assertNull(EmacsKey.insertedChar(value("ab", 2), newComposing))
    }

    @Test
    fun insertionAwayFromCursorPassesThrough() {
        // IME committed a char at another position (e.g. after a tap race).
        assertNull(EmacsKey.insertedChar(value("ab", 0), value("abf", 3)))
    }
}
