package com.example.andromacs.core.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Нормализатор: все четыре канала → KeyInput (S-060 FR-2, AC-1 T-326).
 */
class KeyNormalizerTest {

    private val machine = ModifierMachine()
    private val normalizer = KeyNormalizer(machine)

    @Test
    fun keyDownEmitsWithMetaMods() {
        val out = normalizer.offer(
            RawEvent.KeyEvent(KeyCode.V, KeyAction.DOWN, Mods(ctrl = true)),
        )
        assertEquals(1, out.size)
        assertEquals(KeyCode.V, out[0].key)
        assertTrue(out[0].mods.ctrl)
        assertEquals(InputSource.HARDWARE, out[0].source)
    }

    @Test
    fun keyUpIsSwallowed() {
        assertTrue(
            normalizer.offer(
                RawEvent.KeyEvent(KeyCode.V, KeyAction.UP, Mods(ctrl = true)),
            ).isEmpty(),
        )
    }

    @Test
    fun modifierEventsUpdateWindowNotOutput() {
        assertTrue(
            normalizer.offer(
                RawEvent.KeyEvent(KeyCode.CTRL, KeyAction.DOWN, Mods(ctrl = true), source = InputSource.IME),
            ).isEmpty(),
        )
        assertTrue(machine.currentMods().ctrl)
        assertTrue(
            normalizer.offer(
                RawEvent.KeyEvent(KeyCode.CTRL, KeyAction.UP, Mods(ctrl = true), source = InputSource.IME),
            ).isEmpty(),
        )
        assertFalse(machine.currentMods().ctrl)
    }

    @Test
    fun commitOutsideWindowIsPlain() {
        val out = normalizer.offer(RawEvent.Commit("a"))
        assertEquals(1, out.size)
        assertEquals('a', out[0].char)
        assertEquals(Mods.NONE, out[0].mods)
        assertEquals(InputSource.IME, out[0].source)
    }

    @Test
    fun cyrillicCommitInsideCtrlWindowIsChord() {
        // Форма журнала владельца (спайк T-325):
        // DOWN Ctrl → commitText[а] → UP Ctrl  ⇒ хорда C-f.
        normalizer.offer(
            RawEvent.KeyEvent(KeyCode.CTRL, KeyAction.DOWN, Mods(ctrl = true), source = InputSource.IME),
        )
        val out = normalizer.offer(RawEvent.Commit("а"))
        assertEquals(1, out.size)
        assertEquals('а', out[0].char)
        assertTrue("коммит в окне Ctrl несёт хорду", out[0].mods.ctrl)
        normalizer.offer(
            RawEvent.KeyEvent(KeyCode.CTRL, KeyAction.UP, Mods(ctrl = true), source = InputSource.IME),
        )
        // после UP следующий коммит — обычная буква
        val after = normalizer.offer(RawEvent.Commit("а"))
        assertEquals(Mods.NONE, after[0].mods)
    }

    @Test
    fun commitShiftComesFromCaseNotWindow() {
        // UK шлёт Shift-окно только для key-событий; для коммитов регистр.
        normalizer.offer(
            RawEvent.KeyEvent(KeyCode.SHIFT, KeyAction.DOWN, Mods(shift = true)),
        )
        val out = normalizer.offer(RawEvent.Commit("А"))
        assertTrue(out[0].mods.shift)
        assertTrue(!out[0].mods.ctrl && !out[0].mods.alt)
        normalizer.offer(
            RawEvent.KeyEvent(KeyCode.SHIFT, KeyAction.UP, Mods(shift = true)),
        )
    }

    @Test
    fun multiCharCommitSplitsPerChar() {
        val out = normalizer.offer(RawEvent.Commit("аб"))
        assertEquals(2, out.size)
        assertEquals('а', out[0].char)
        assertEquals('б', out[1].char)
    }

    @Test
    fun deleteSurroundingMapsToBackspaceAndDelete() {
        val back = normalizer.offer(RawEvent.DeleteSurrounding(beforeLength = 1, afterLength = 0))
        assertEquals(KeyCode.BACKSPACE, back.single().key)

        val forward = normalizer.offer(RawEvent.DeleteSurrounding(beforeLength = 0, afterLength = 1))
        assertEquals(KeyCode.DELETE, forward.single().key)

        assertTrue(normalizer.offer(RawEvent.DeleteSurrounding(0, 0)).isEmpty())
    }

    @Test
    fun contextActionsMapToSyntheticKeys() {
        assertEquals(
            KeyCode.CONTEXT_COPY,
            normalizer.offer(RawEvent.ContextAction(ContextActionId.COPY)).single().key,
        )
        assertEquals(
            KeyCode.CONTEXT_PASTE,
            normalizer.offer(RawEvent.ContextAction(ContextActionId.PASTE)).single().key,
        )
        assertEquals(
            KeyCode.CONTEXT_SELECT_ALL,
            normalizer.offer(RawEvent.ContextAction(ContextActionId.SELECT_ALL)).single().key,
        )
        assertTrue(
            normalizer.offer(RawEvent.ContextAction(ContextActionId.UNKNOWN)).isEmpty(),
        )
    }

    @Test
    fun letterAutorepeatStillEmits() {
        val first = normalizer.offer(RawEvent.KeyEvent(KeyCode.N, KeyAction.DOWN, Mods.NONE))
        val repeat = normalizer.offer(
            RawEvent.KeyEvent(KeyCode.N, KeyAction.DOWN, Mods.NONE, repeat = 2),
        )
        assertEquals(1, first.size)
        assertEquals("автоповтор буквы повторяет команду (Emacs)", 1, repeat.size)
    }
}
