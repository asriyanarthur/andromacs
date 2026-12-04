package com.example.andromacs.feature.agenda

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Key mapping of the editable agenda (S-053 FR-2/FR-10, T-289; dogfood-ревизия
 * 2026-12-03 ночи): hardware keys are physical, IME characters are normalized
 * by physical position so the Russian ЙЦУКЕН layout commands like the Latin
 * one (the owner's Unexpected Keyboard commits «а» on the f position).
 */
class AgendaKeysTest {

    @Test
    fun hardwareUnmodifiedFAndBShiftTheWeek() {
        assertEquals(AgendaKey.NEXT_WEEK, AgendaKey.forHardwareKey(Key.F, ctrl = false, alt = false))
        assertEquals(AgendaKey.PREVIOUS_WEEK, AgendaKey.forHardwareKey(Key.B, ctrl = false, alt = false))
    }

    @Test
    fun hardwareCtrlFAndCtrlBKeepTheRowMeaning() {
        assertEquals(AgendaKey.NEXT_ROW, AgendaKey.forHardwareKey(Key.F, ctrl = true, alt = false))
        assertEquals(AgendaKey.PREVIOUS_ROW, AgendaKey.forHardwareKey(Key.B, ctrl = true, alt = false))
        assertEquals(AgendaKey.NEXT_ROW, AgendaKey.forHardwareKey(Key.N, ctrl = false, alt = false))
        assertEquals(AgendaKey.PREVIOUS_ROW, AgendaKey.forHardwareKey(Key.P, ctrl = false, alt = false))
    }

    @Test
    fun hardwareTodoAndModifiers() {
        assertEquals(AgendaKey.TODO, AgendaKey.forHardwareKey(Key.T, ctrl = false, alt = false))
        assertNull(AgendaKey.forHardwareKey(Key.T, ctrl = true, alt = false))
        assertNull(AgendaKey.forHardwareKey(Key.F, ctrl = false, alt = true))
        assertNull(AgendaKey.forHardwareKey(Key.A, ctrl = false, alt = false))
    }

    @Test
    fun hardwareEnterOpensTheRowUnderTheCursor() {
        // FR-11 (T-293): RET/Enter = org-agenda-switch-to, как короткий тап.
        assertEquals(AgendaKey.OPEN, AgendaKey.forHardwareKey(Key.Enter, ctrl = false, alt = false))
        assertEquals(
            AgendaKey.OPEN,
            AgendaKey.forHardwareKey(Key.NumPadEnter, ctrl = false, alt = false),
        )
        // C-Enter/M-Enter — не v1-команды, не потребляются.
        assertNull(AgendaKey.forHardwareKey(Key.Enter, ctrl = true, alt = false))
        assertNull(AgendaKey.forHardwareKey(Key.Enter, ctrl = false, alt = true))
    }

    @Test
    fun imeEnterStaysALineBreakAndIsTheRetCommand() {
        // Enter экранной клавиатуры: '\n', у части клавиатур '\r'.
        assertEquals('\n', AgendaKey.imeCommandChar('\n'))
        assertEquals('\n', AgendaKey.imeCommandChar('\r'))
        assertEquals("ret", AgendaKey.OPEN.logName)
    }

    @Test
    fun imeLatinLettersPassThroughLowercased() {
        assertEquals('f', AgendaKey.imeCommandChar('f'))
        assertEquals('f', AgendaKey.imeCommandChar('F'))
        assertEquals('b', AgendaKey.imeCommandChar('B'))
        assertEquals('n', AgendaKey.imeCommandChar('n'))
        assertEquals('p', AgendaKey.imeCommandChar('p'))
        assertEquals('t', AgendaKey.imeCommandChar('t'))
        assertEquals('x', AgendaKey.imeCommandChar('x'))
    }

    @Test
    fun imeRussianPositionsMapToTheCommandLetters() {
        // ЙЦУКЕН: а/и/т/з/е сидят на физических позициях f/b/n/p/t.
        assertEquals('f', AgendaKey.imeCommandChar('а'))
        assertEquals('f', AgendaKey.imeCommandChar('А'))
        assertEquals('b', AgendaKey.imeCommandChar('и'))
        assertEquals('b', AgendaKey.imeCommandChar('И'))
        assertEquals('n', AgendaKey.imeCommandChar('т'))
        assertEquals('p', AgendaKey.imeCommandChar('з'))
        assertEquals('t', AgendaKey.imeCommandChar('е'))
    }

    @Test
    fun imeUnmappedCharactersStayInert() {
        assertEquals('я', AgendaKey.imeCommandChar('я'))
        assertEquals(' ', AgendaKey.imeCommandChar(' '))
        assertEquals('1', AgendaKey.imeCommandChar('1'))
    }
}
