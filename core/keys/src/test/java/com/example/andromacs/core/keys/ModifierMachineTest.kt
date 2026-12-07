package com.example.andromacs.core.keys

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Окно хорды (S-060 FR-3, AC-1 T-326). Формы событий — из журнала спайка
 * T-325 на устройстве владельца.
 */
class ModifierMachineTest {

    @Test
    fun windowOpensOnDownAndClosesOnUp() {
        val machine = ModifierMachine()
        assertFalse(machine.currentMods().ctrl)

        machine.onKeyEvent(KeyCode.CTRL, KeyAction.DOWN, repeat = 0)
        assertTrue("коммит в окне Ctrl — хорда", machine.currentMods().ctrl)

        machine.onKeyEvent(KeyCode.CTRL, KeyAction.UP, repeat = 0)
        assertFalse("после UP коммиты — обычные буквы", machine.currentMods().ctrl)
    }

    @Test
    fun autorepeatDoesNotReopenWindow() {
        val machine = ModifierMachine()
        // «Залипший» модификатор: DOWN с repeat>0 окно НЕ открывает.
        machine.onKeyEvent(KeyCode.ALT, KeyAction.DOWN, repeat = 3)
        assertFalse(machine.currentMods().alt)

        machine.onKeyEvent(KeyCode.ALT, KeyAction.DOWN, repeat = 0)
        assertTrue(machine.currentMods().alt)

        // автоповтор при удержании — состояние не ломает
        machine.onKeyEvent(KeyCode.ALT, KeyAction.DOWN, repeat = 5)
        assertTrue(machine.currentMods().alt)

        machine.onKeyEvent(KeyCode.ALT, KeyAction.UP, repeat = 0)
        assertFalse(machine.currentMods().alt)
    }

    @Test
    fun twoModifiersTogether() {
        val machine = ModifierMachine()
        machine.onKeyEvent(KeyCode.CTRL, KeyAction.DOWN, repeat = 0)
        machine.onKeyEvent(KeyCode.ALT, KeyAction.DOWN, repeat = 0)
        val mods = machine.currentMods()
        assertTrue(mods.ctrl && mods.alt)

        machine.onKeyEvent(KeyCode.CTRL, KeyAction.UP, repeat = 0)
        assertTrue(machine.currentMods().alt)
        assertFalse(machine.currentMods().ctrl)
    }

    @Test
    fun upWithoutDownIsSafe() {
        val machine = ModifierMachine()
        machine.onKeyEvent(KeyCode.SHIFT, KeyAction.UP, repeat = 0)
        assertFalse(machine.currentMods().any)
    }

    @Test
    fun nonModifierEventsAreIgnored() {
        val machine = ModifierMachine()
        machine.onKeyEvent(KeyCode.F, KeyAction.DOWN, repeat = 0)
        assertFalse(machine.currentMods().any)
    }

    @Test
    fun resetClearsWindow() {
        val machine = ModifierMachine()
        machine.onKeyEvent(KeyCode.CTRL, KeyAction.DOWN, repeat = 0)
        assertFalse(machine.isEmpty)
        machine.reset()
        assertTrue(machine.isEmpty)
    }
}
