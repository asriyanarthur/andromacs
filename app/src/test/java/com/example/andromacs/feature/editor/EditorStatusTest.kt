package com.example.andromacs.feature.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM-контракт единой строки статуса редактора (S-059 §7, T-317).
 *
 * Формат флагов — Emacs mode line; процент считается от доступных строк
 * (суженный диапазон), а не от всего файла; однострочный буфер — всегда Bot.
 */
class EditorStatusTest {

    @Test
    fun flags_markAModifiedBufferWithAStar() {
        assertEquals("-UUU:----F1", EditorStatus.flags(dirty = false))
        assertEquals("*UUU:----F1", EditorStatus.flags(dirty = true))
    }

    @Test
    fun percent_coversTopAndBot() {
        assertEquals(0, EditorStatus.percent(line = 0, accessibleLines = 101))
        assertEquals(50, EditorStatus.percent(line = 50, accessibleLines = 101))
        assertEquals(100, EditorStatus.percent(line = 100, accessibleLines = 101))
    }

    @Test
    fun percent_clampsOutOfRangeLines() {
        // Строка за пределами доступного диапазона (устаревший курсор) клампится.
        assertEquals(100, EditorStatus.percent(line = 999, accessibleLines = 11))
        assertEquals(0, EditorStatus.percent(line = -5, accessibleLines = 11))
    }

    @Test
    fun percent_singleLineBufferIsBot() {
        assertEquals(100, EditorStatus.percent(line = 0, accessibleLines = 1))
        assertEquals(100, EditorStatus.percent(line = 0, accessibleLines = 0))
    }

    @Test
    fun percent_usesTheNarrowedRangeLength() {
        // Сужение на 11 строк: середина диапазона — 50 %, хотя в файле 1000 строк.
        assertEquals(50, EditorStatus.percent(line = 5, accessibleLines = 11))
        assertTrue(EditorStatus.percent(line = 10, accessibleLines = 11) == 100)
    }

    @Test
    fun lineOfOffset_findsTheDocumentLine() {
        val buffer = com.example.andromacs.core.editor.EditorBuffer.fromText("one\ntwo\nthree\n")
        assertEquals(0, EditorStatus.lineOfOffset(buffer, 0))
        assertEquals(0, EditorStatus.lineOfOffset(buffer, 3)) // конец «one»
        assertEquals(1, EditorStatus.lineOfOffset(buffer, 4)) // начало «two»
        assertEquals(2, EditorStatus.lineOfOffset(buffer, 8)) // начало «three»
    }

    @Test
    fun lineOfOffset_clampsBeyondTheEnd() {
        val buffer = com.example.andromacs.core.editor.EditorBuffer.fromText("one\ntwo\n")
        assertEquals(1, EditorStatus.lineOfOffset(buffer, 10_000))
    }
}
