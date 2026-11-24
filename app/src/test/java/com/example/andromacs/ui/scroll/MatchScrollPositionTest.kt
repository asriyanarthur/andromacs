package com.example.andromacs.ui.scroll

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * JVM-тесты чистой математики позиционирования матча (T-262): зазор 10% и
 * дельта для видимой строки. Само применение к списку (scrollBy/scrollToItem)
 * проверяется instrumented-тестами OutlineScreenTest/OccurScreenTest.
 */
class MatchScrollPositionTest {

    @Test
    fun topGap_isTenPercentOfTheViewport() {
        assertEquals(180, MatchScrollPosition.topGap(1800))
        assertEquals(100, MatchScrollPosition.topGap(1000))
        // Дробный порог округляется вверх: 1.5 → 2.
        assertEquals(2, MatchScrollPosition.topGap(15))
    }

    @Test
    fun topGap_isZeroWhileTheViewportIsUnknown() {
        // Первый проход LaunchedEffect до layout: высота 0 → без отступа.
        assertEquals(0, MatchScrollPosition.topGap(0))
        assertEquals(0, MatchScrollPosition.topGap(-1))
    }

    @Test
    fun topGap_honoursACustomFraction() {
        assertEquals(90, MatchScrollPosition.topGap(1800, fraction = 0.05f))
    }

    @Test
    fun visibleRow_movesToTheGapFromAnyOffset() {
        val visible = mapOf(2 to 40, 3 to 120, 4 to 200)
        // Строка 3 на 120 px → сдвинуть контент на +20, её верх встанет на 100.
        assertEquals(20, MatchScrollPosition.visibleScrollDelta(visible, index = 3, topGap = 100))
        // Строка 4 на 200 px → +100.
        assertEquals(100, MatchScrollPosition.visibleScrollDelta(visible, index = 4, topGap = 100))
        // Строка 2 выше зазора → отрицательная дельта (контент назад).
        assertEquals(-60, MatchScrollPosition.visibleScrollDelta(visible, index = 2, topGap = 100))
    }

    @Test
    fun visibleRow_alreadyAtTheGap_needsNoMovement() {
        assertEquals(0, MatchScrollPosition.visibleScrollDelta(mapOf(7 to 180), 7, topGap = 180))
    }

    @Test
    fun invisibleRow_hasNoDelta_theCallerFallsBackToScrollToItem() {
        assertNull(MatchScrollPosition.visibleScrollDelta(mapOf(2 to 40), index = 30, topGap = 100))
        assertNull(MatchScrollPosition.visibleScrollDelta(emptyMap(), index = 0, topGap = 100))
    }

    // --- нижний отступ под панелью поиска (круг 2, T-262) -------------------

    @Test
    fun bottomPadding_isZeroWhileTheFindPanelIsClosed() {
        // Обычный просмотр не меняется (S-043 FR-5): паддинга нет ни при какой высоте.
        assertEquals(0, MatchScrollPosition.bottomPadding(1800, findOpen = false))
        assertEquals(0, MatchScrollPosition.bottomPadding(0, findOpen = false))
    }

    @Test
    fun bottomPadding_isZeroWhileTheViewportIsUnknown() {
        // Первый кадр: высота 0 → отступ 0, дальше пересчёт после layout.
        assertEquals(0, MatchScrollPosition.bottomPadding(0, findOpen = true))
    }

    @Test
    fun bottomPadding_letsTheLastRowReachTheGap() {
        // 1800 px viewport, gap 180 → 1620 px снизу: последняя строка может встать на 10%.
        assertEquals(1620, MatchScrollPosition.bottomPadding(1800, findOpen = true))
        assertEquals(900, MatchScrollPosition.bottomPadding(1000, findOpen = true))
    }
}
