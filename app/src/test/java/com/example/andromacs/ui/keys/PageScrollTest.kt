package com.example.andromacs.ui.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Страница `C-v`/`M-v` (S-058 AC-2, T-311; ред. T-379): перекрытие 2 строки,
 * минимум одна строка за страницу, инертность на пустом viewport и клампинг
 * курсора повестки (окно едет — курсор остается, пока виден).
 *
 * T-379 (круг 2, решение владельца): страница списка — короткая ПРЯМАЯ
 * анимация (tween 100 мс, LinearEasing) по пиксельной дистанции
 * (средняя высота × (полные строки − 2)), БЕЗ snap-back; пиксельная
 * доводка (snapPageEdge/snapCutPx) удалена, фолбэк-дистанции
 * (distancePx/rowsDistancePx) — тоже (дистанция считается на месте).
 */
class PageScrollTest {

    // --- pageRows: `visible − 2`, но хотя бы одна строка (AC-1) ------------

    @Test
    fun pageRows_keepsTwoRowsOfContext() {
        assertEquals(8, PageScroll.pageRows(visibleRows = 10))
        assertEquals(18, PageScroll.pageRows(visibleRows = 20))
        assertEquals(23, PageScroll.pageRows(visibleRows = 25))
    }

    @Test
    fun pageRows_onTinyViewport_isAtLeastOneRow() {
        assertEquals(1, PageScroll.pageRows(visibleRows = 0))
        assertEquals(1, PageScroll.pageRows(visibleRows = 1))
        assertEquals(1, PageScroll.pageRows(visibleRows = 2))
        assertEquals(1, PageScroll.pageRows(visibleRows = 3))
    }

    // --- textDistancePx: `viewport − 2 × lineHeight` (версия, clocktable) ---

    @Test
    fun textDistancePx_isTheViewportMinusTwoLines() {
        assertEquals(920f, PageScroll.textDistancePx(viewportPx = 1000, lineHeightPx = 40f), 0.01f)
        // Дробная высота строки не теряется.
        assertEquals(947f, PageScroll.textDistancePx(viewportPx = 1000, lineHeightPx = 26.5f), 0.01f)
    }

    @Test
    fun textDistancePx_isInertWhenLessThanAPageFits() {
        // 1.5 строки в окне — страницу не показать.
        assertEquals(0f, PageScroll.textDistancePx(viewportPx = 100, lineHeightPx = 60f), 0f)
        assertEquals(0f, PageScroll.textDistancePx(viewportPx = 0, lineHeightPx = 40f), 0f)
        assertEquals(0f, PageScroll.textDistancePx(viewportPx = 1000, lineHeightPx = 0f), 0f)
    }

    // --- clampIndex: курсор повестки (AC-2, AC-3) ---------------------------

    @Test
    fun clamp_keepsTheCursorOnItsRowWhileVisible() {
        // Страница вниз и вверх: строка курсора осталась в viewport — не двигаем.
        assertNull(PageScroll.clampIndex(cursorIndex = 5, visibleRowIndices = listOf(3, 5, 9), down = true))
        assertNull(PageScroll.clampIndex(cursorIndex = 3, visibleRowIndices = listOf(3, 5, 9), down = false))
    }

    @Test
    fun clamp_movesTheCursorToTheFirstVisibleRowAfterPageDown() {
        // Окно уехало вниз: строка 2 скрылась над viewport — курсор на первую
        // видимую.
        assertEquals(
            6,
            PageScroll.clampIndex(cursorIndex = 2, visibleRowIndices = listOf(6, 7, 8, 9), down = true),
        )
    }

    @Test
    fun clamp_movesTheCursorToTheLastVisibleRowAfterPageUp() {
        assertEquals(
            5,
            PageScroll.clampIndex(cursorIndex = 12, visibleRowIndices = listOf(2, 3, 4, 5), down = false),
        )
    }

    @Test
    fun clamp_withoutCursorOrRows_isInert() {
        // Edge S-058 §8: пустой список — курсора нет, страницам нечего двигать.
        assertNull(PageScroll.clampIndex(cursorIndex = -1, visibleRowIndices = listOf(1, 2), down = true))
        assertNull(PageScroll.clampIndex(cursorIndex = 4, visibleRowIndices = emptyList(), down = true))
        assertNull(PageScroll.clampIndex(cursorIndex = 4, visibleRowIndices = emptyList(), down = false))
    }
}
