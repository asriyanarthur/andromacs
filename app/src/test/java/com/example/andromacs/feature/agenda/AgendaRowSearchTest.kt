package com.example.andromacs.feature.agenda

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Литеральный isearch повестки (S-058 AC-1, T-312): поиск по видимой строке,
 * счётчик, листание с заворотом.
 */
class AgendaRowSearchTest {

    private val rows = listOf(
        "TODO Продать машину      :car:",
        "DONE Купить хлеб",
        "  meeting  Встреча с Анной",
        "Сдать отчёт",
    )

    @Test
    fun matchesRowsWhoseTextContainsTheQuery() {
        assertEquals(listOf(0), AgendaRowSearch.matchRows(rows, "м"))
        assertEquals(listOf(1), AgendaRowSearch.matchRows(rows, "хлеб"))
        // Категория и лидер времени — часть отображаемого текста строки.
        assertEquals(listOf(2), AgendaRowSearch.matchRows(rows, "meeting"))
        assertEquals(listOf(2), AgendaRowSearch.matchRows(rows, "Встреча"))
        assertEquals(listOf(3), AgendaRowSearch.matchRows(rows, "отчёт"))
    }

    @Test
    fun searchIsLiteralNotRegex_andCaseInsensitive() {
        // Точка — просто точка (не «любой символ»), регистр не важен.
        assertEquals(listOf(2), AgendaRowSearch.matchRows(rows, "MEETING"))
        assertEquals(emptyList<Int>(), AgendaRowSearch.matchRows(rows, "м.шин"))
        // Спецсимвол regex — просто символ: «car:» находится, а «.ar:» нет.
        assertEquals(listOf(0), AgendaRowSearch.matchRows(rows, "car:"))
        assertEquals(emptyList<Int>(), AgendaRowSearch.matchRows(rows, ".ar:"))
    }

    @Test
    fun blankQueryMatchesNothing() {
        assertEquals(emptyList<Int>(), AgendaRowSearch.matchRows(rows, ""))
        assertEquals(emptyList<Int>(), AgendaRowSearch.matchRows(rows, "   "))
        assertEquals(emptyList<Int>(), AgendaRowSearch.matchRows(emptyList(), "x"))
    }

    @Test
    fun stepWrapsAroundLikeIsearch() {
        assertEquals(1, AgendaRowSearch.step(current = 0, size = 3, forward = true))
        assertEquals(0, AgendaRowSearch.step(current = 2, size = 3, forward = true))
        assertEquals(2, AgendaRowSearch.step(current = 0, size = 3, forward = false))
        assertEquals(1, AgendaRowSearch.step(current = 2, size = 3, forward = false))
        // Вырожденные: пустой список матчей и вышедший из диапазона индекс.
        assertEquals(0, AgendaRowSearch.step(current = 5, size = 0, forward = true))
        assertEquals(0, AgendaRowSearch.step(current = 9, size = 3, forward = true))
    }
}
