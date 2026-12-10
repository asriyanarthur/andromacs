package com.example.andromacs.core.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * S-065 FR-3 (T-367): печатный символ key-события для self-insert OCCUR_EDIT
 * (`Layouts.charFor`) — US-раскладка, Shift даёт регистр/верхний символ;
 * непечатные клавиши текста не вставляют.
 */
class LayoutsCharForTest {

    @Test
    fun lettersFollowShift() {
        assertEquals('a', Layouts.charFor(KeyCode.A, shift = false))
        assertEquals('A', Layouts.charFor(KeyCode.A, shift = true))
        assertEquals('z', Layouts.charFor(KeyCode.Z, shift = false))
        assertEquals('Z', Layouts.charFor(KeyCode.Z, shift = true))
        assertEquals('n', Layouts.charFor(KeyCode.N, shift = false))
        assertEquals('p', Layouts.charFor(KeyCode.P, shift = false))
        assertEquals('e', Layouts.charFor(KeyCode.E, shift = false))
        assertEquals('r', Layouts.charFor(KeyCode.R, shift = false))
    }

    @Test
    fun digitsAndShiftSymbols() {
        assertEquals('0', Layouts.charFor(KeyCode.DIGIT0, shift = false))
        assertEquals('9', Layouts.charFor(KeyCode.DIGIT9, shift = false))
        assertEquals(')', Layouts.charFor(KeyCode.DIGIT0, shift = true))
        assertEquals('!', Layouts.charFor(KeyCode.DIGIT1, shift = true))
        assertEquals('@', Layouts.charFor(KeyCode.DIGIT2, shift = true))
        assertEquals('#', Layouts.charFor(KeyCode.DIGIT3, shift = true))
        assertEquals('$', Layouts.charFor(KeyCode.DIGIT4, shift = true))
        assertEquals('%', Layouts.charFor(KeyCode.DIGIT5, shift = true))
        assertEquals('^', Layouts.charFor(KeyCode.DIGIT6, shift = true))
        assertEquals('&', Layouts.charFor(KeyCode.DIGIT7, shift = true))
        assertEquals('*', Layouts.charFor(KeyCode.DIGIT8, shift = true))
        assertEquals('(', Layouts.charFor(KeyCode.DIGIT9, shift = true))
    }

    @Test
    fun punctuationPairs() {
        assertEquals(' ', Layouts.charFor(KeyCode.SPACE, shift = false))
        assertEquals(',', Layouts.charFor(KeyCode.COMMA, shift = false))
        assertEquals('<', Layouts.charFor(KeyCode.COMMA, shift = true))
        assertEquals('.', Layouts.charFor(KeyCode.PERIOD, shift = false))
        assertEquals('>', Layouts.charFor(KeyCode.PERIOD, shift = true))
        assertEquals('/', Layouts.charFor(KeyCode.SLASH, shift = false))
        assertEquals('?', Layouts.charFor(KeyCode.SLASH, shift = true))
        assertEquals(';', Layouts.charFor(KeyCode.SEMICOLON, shift = false))
        assertEquals(':', Layouts.charFor(KeyCode.SEMICOLON, shift = true))
        assertEquals('\'', Layouts.charFor(KeyCode.APOSTROPHE, shift = false))
        assertEquals('"', Layouts.charFor(KeyCode.APOSTROPHE, shift = true))
        assertEquals('[', Layouts.charFor(KeyCode.LEFT_BRACKET, shift = false))
        assertEquals('{', Layouts.charFor(KeyCode.LEFT_BRACKET, shift = true))
        assertEquals(']', Layouts.charFor(KeyCode.RIGHT_BRACKET, shift = false))
        assertEquals('}', Layouts.charFor(KeyCode.RIGHT_BRACKET, shift = true))
        assertEquals('\\', Layouts.charFor(KeyCode.BACKSLASH, shift = false))
        assertEquals('|', Layouts.charFor(KeyCode.BACKSLASH, shift = true))
        assertEquals('`', Layouts.charFor(KeyCode.GRAVE, shift = false))
        assertEquals('~', Layouts.charFor(KeyCode.GRAVE, shift = true))
        assertEquals('-', Layouts.charFor(KeyCode.MINUS, shift = false))
        assertEquals('_', Layouts.charFor(KeyCode.MINUS, shift = true))
        assertEquals('=', Layouts.charFor(KeyCode.EQUAL, shift = false))
        assertEquals('+', Layouts.charFor(KeyCode.EQUAL, shift = true))
    }

    @Test
    fun nonPrintableKeysYieldNull() {
        assertNull(Layouts.charFor(KeyCode.ENTER, shift = false))
        assertNull(Layouts.charFor(KeyCode.TAB, shift = false))
        assertNull(Layouts.charFor(KeyCode.BACKSPACE, shift = false))
        assertNull(Layouts.charFor(KeyCode.DELETE, shift = false))
        assertNull(Layouts.charFor(KeyCode.ESCAPE, shift = false))
        assertNull(Layouts.charFor(KeyCode.ARROW_UP, shift = false))
        assertNull(Layouts.charFor(KeyCode.ARROW_DOWN, shift = true))
        assertNull(Layouts.charFor(KeyCode.PAGE_UP, shift = false))
        assertNull(Layouts.charFor(KeyCode.HOME, shift = false))
        assertNull(Layouts.charFor(KeyCode.END, shift = false))
        assertNull(Layouts.charFor(KeyCode.CTRL, shift = false))
        assertNull(Layouts.charFor(KeyCode.SHIFT, shift = true))
        assertNull(Layouts.charFor(KeyCode.CONTEXT_COPY, shift = false))
    }

    @Test
    fun charForKeyForRoundTripOnPrintables() {
        // Печатные US-символы: keyFor(char) → charFor(key) возвращает символ.
        for (ch in "abcdefghijklmnopqrstuvwxyz0123456789 ,./;'[]\\`-=<>?:\"{}|~!@#$%^&*()_+") {
            val key = Layouts.keyFor(ch)
            if (key != null) {
                val shift = ch.isUpperCase() || ch in "!@#$%^&*()_+<>?:\"{}|~"
                assertEquals("round-trip '$ch'", ch, Layouts.charFor(key, shift))
            }
        }
    }
}