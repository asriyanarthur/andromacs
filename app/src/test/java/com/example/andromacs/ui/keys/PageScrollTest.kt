package com.example.andromacs.ui.keys

import androidx.compose.foundation.lazy.LazyListItemInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Страница `C-v`/`M-v` (S-058 AC-2, T-311): перекрытие 2 строки, минимум
 * одна строка за страницу, инертность на пустом viewport и клампинг курсора
 * повестки (окно едет — курсор остаётся, пока виден).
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

    // --- distancePx: `viewport × pageRows / visible` (контракт п.2) --------

    @Test
    fun distancePx_isTheViewportMinusTwoAverageRows() {
        // 1000 px на 10 строк: строка 100 px, окно едет на 800 px.
        assertEquals(800f, PageScroll.distancePx(viewportPx = 1000, visibleRows = 10), 0.01f)
        // 1200 px на 16 строк: строка 75 px, едет 14 строк = 1050 px.
        assertEquals(1050f, PageScroll.distancePx(viewportPx = 1200, visibleRows = 16), 0.01f)
    }

    @Test
    fun distancePx_onTinyViewport_isHalfTheViewportOrMore() {
        // 2 видимые строки: страница = 1 строка = половина окна.
        assertEquals(150f, PageScroll.distancePx(viewportPx = 300, visibleRows = 2), 0.01f)
        // 1 видимая строка: едет на всё окно.
        assertEquals(300f, PageScroll.distancePx(viewportPx = 300, visibleRows = 1), 0.01f)
    }

    @Test
    fun distancePx_isInertWithoutViewportOrRows() {
        // Edge S-058 §8: пустой список/буфер — страницы инертны, без ошибок.
        assertEquals(0f, PageScroll.distancePx(viewportPx = 0, visibleRows = 10), 0f)
        assertEquals(0f, PageScroll.distancePx(viewportPx = -5, visibleRows = 10), 0f)
        assertEquals(0f, PageScroll.distancePx(viewportPx = 1000, visibleRows = 0), 0f)
        assertEquals(0f, PageScroll.distancePx(viewportPx = 1000, visibleRows = -1), 0f)
    }

    // --- rowsDistancePx: перекрытие не крадут заголовки (повестка) ----------

    @Test
    fun rowsDistancePx_isTwoRowsLessThanTheVisibleRows() {
        // 10 строк по 100 px: едет 800 px — как distancePx без заголовков.
        assertEquals(800f, PageScroll.rowsDistancePx(List(10) { 100 }), 0.01f)
        // Разные высоты: средняя × (n − 2).
        assertEquals(90f * 2, PageScroll.rowsDistancePx(listOf(60, 80, 100, 120)), 0.01f)
        assertEquals(40f, PageScroll.rowsDistancePx(listOf(40, 40)), 0.01f)
    }

    @Test
    fun rowsDistancePx_isInertWithoutRows() {
        assertEquals(0f, PageScroll.rowsDistancePx(emptyList()), 0f)
        // Строки без высоты (ещё не разложены) — не нулевое смещение «в никуда».
        assertEquals(0f, PageScroll.rowsDistancePx(listOf(0, 0)), 0f)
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

    // --- snapCutPx: доводка из снимка ДО анимации + consumed (T-379) --------

    private data class FakeItem(
        override val index: Int,
        override val offset: Int,
        override val size: Int,
    ) : LazyListItemInfo {
        override val key: Any get() = index
        override val contentType: Any? get() = null
    }

    private fun items(vararg sizes: Int): List<LazyListItemInfo> {
        var at = 0
        return sizes.mapIndexed { index, size ->
            FakeItem(index = index, offset = at, size = size).also { at += size }
        }
    }

    private fun uniform(count: Int, size: Int): List<LazyListItemInfo> =
        items(*IntArray(count) { size })

    @Test
    fun snapCut_down_snapsBackOnlyTheCutPartOfTheTopRow() {
        // 10 строк по 100 px, страница 850 px: строка 8 срезана на 50 px —
        // доводка −50 (верхний край выравнивается на строку 8).
        assertEquals(-50f, PageScroll.snapCutPx(uniform(10, 100), consumed = 850f, viewportStartOffset = 0), 0.01f)
    }

    @Test
    fun snapCut_down_alignedOrFullyVisibleRow_isNoOp() {
        // Строка 8 ровно у края — доводить нечего.
        assertEquals(0f, PageScroll.snapCutPx(uniform(10, 100), consumed = 800f, viewportStartOffset = 0), 0.01f)
        // С contentPadding (start=−21): consumed=821 → строка 8 ровно на
        // −21 = start → cut=0 → 0.
        assertEquals(0f, PageScroll.snapCutPx(uniform(10, 100), consumed = 821f, viewportStartOffset = -21), 0.01f)
        // А consumed=820 (на 1 px меньше): край −21 внутри строки 7
        // ([−120,−20]) — доводка −99 до её границы (верхняя строка целая).
        assertEquals(-99f, PageScroll.snapCutPx(uniform(10, 100), consumed = 820f, viewportStartOffset = -21), 0.01f)
    }

    @Test
    fun snapCut_up_isNoOp_newTopRowIsOutsideSnapshot() {
        // Вверх: новая первая строка — выше снимка (неизвестна) — доводки нет,
        // ошибочный snap-back невозможен.
        assertEquals(0f, PageScroll.snapCutPx(uniform(10, 100), consumed = -850f, viewportStartOffset = 0), 0.01f)
    }

    @Test
    fun snapCut_beyondSnapshotOrZero_isNoOp() {
        assertEquals(0f, PageScroll.snapCutPx(uniform(10, 100), consumed = 5000f, viewportStartOffset = 0), 0.01f)
        assertEquals(0f, PageScroll.snapCutPx(uniform(10, 100), consumed = 0f, viewportStartOffset = 0), 0.01f)
        assertEquals(0f, PageScroll.snapCutPx(emptyList(), consumed = 100f, viewportStartOffset = 0), 0.01f)
    }

    @Test
    fun snapCut_neverExceedsTheCutRowSize_staleProjectionImpossible() {
        // Высокие строки: страница 900 px, строка 500 px — доводка 400
        // (< 500 по построению). Stale-проекция прежнего кода давала cut ≈ 900
        // (откат на страницу) — здесь такое значение невозможно.
        val snap = PageScroll.snapCutPx(items(500, 500, 500), consumed = 900f, viewportStartOffset = 0)
        assertEquals(-400f, snap, 0.01f)
        assertTrue(kotlin.math.abs(snap) < 500f)
    }

    @Test
    fun snapCut_smallConsumedAtBottom_snapsOnlyThatPart() {
        // Край списка: анимация потребила лишь 30 px (кламп) — доводка −30.
        assertEquals(-30f, PageScroll.snapCutPx(uniform(10, 100), consumed = 30f, viewportStartOffset = 0), 0.01f)
    }
}
