package com.example.andromacs.core.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Таблица раскладок (S-060 FR-4, AC-1 T-326): полный алфавит
 * ЙЦУКЕН→QWERTY, позиции из журнала спайка T-325.
 */
class LayoutsTest {

    @Test
    fun cyrillicAlphabetIsBijective() {
        val lower = "йцукенгшщзхъфывапролджэячсмитьбюё"
        val positions = lower.map { Layouts.keyFor(it) }
        positions.forEach { assertNotNull("буква маппится", it) }
        assertEquals("алфавит взаимно однозначен", lower.length, positions.toSet().size)
    }

    @Test
    fun spikePositionsMatchOwnerJournal() {
        // Хорды владельца 2026-12-07: а→C-f, и→C-b, ч→M-x, з→C-p.
        assertEquals(KeyCode.F, Layouts.keyFor('а'))
        assertEquals(KeyCode.B, Layouts.keyFor('и'))
        assertEquals(KeyCode.X, Layouts.keyFor('ч'))
        assertEquals(KeyCode.P, Layouts.keyFor('з'))
    }

    @Test
    fun latinAndDigitsMapToThemselves() {
        assertEquals(KeyCode.F, Layouts.keyFor('f'))
        assertEquals(KeyCode.X, Layouts.keyFor('x'))
        assertEquals(KeyCode.DIGIT2, Layouts.keyFor('2'))
    }

    @Test
    fun caseDoesNotMatter() {
        assertEquals(KeyCode.F, Layouts.keyFor('F'))
        assertEquals(KeyCode.F, Layouts.keyFor('А'))
        assertEquals(KeyCode.Z, Layouts.keyFor('Я'))
    }

    @Test
    fun spaceMaps() {
        assertEquals(KeyCode.SPACE, Layouts.keyFor(' '))
    }

    @Test
    fun unknownCharIsNull() {
        assertNull(Layouts.keyFor('!'))
        assertNull(Layouts.keyFor('€'))
    }
}
