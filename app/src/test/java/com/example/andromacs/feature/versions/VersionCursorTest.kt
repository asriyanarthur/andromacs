package com.example.andromacs.feature.versions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * point/mark read-only снимка версии (S-059 AC-1/AC-5, T-316): Emacs-семантика
 * региона, копия, визуально-строчное движение и видимость строк после страницы.
 */
class VersionCursorTest {

    // --- C-SPC / движение / регион (FR-2, FR-3) ------------------------------

    @Test
    fun setMark_putsTheMarkAtPoint_andTheRegionIsEmpty() {
        val cursor = VersionCursor(point = 5).setMark()
        assertEquals(5, cursor.mark)
        assertNull("пустой регион не копируется", cursor.regionText("hello world"))
    }

    @Test
    fun repeatedSetMark_deactivatesTheRegion() {
        // Emacs `deactivate-mark` (dogfood T-314): второй C-SPC снимает регион.
        val cursor = VersionCursor(point = 5).setMark().moved(9, length = 20).setMark()
        assertNull(cursor.mark)
        assertEquals(9, cursor.point)
    }

    @Test
    fun motion_extendsTheRegion_andTheRegionIsNormalized() {
        val forward = VersionCursor(point = 6).setMark().moved(10, length = 20)
        assertEquals("worl", forward.regionText("hello world"))
        // Движение назад за mark: регион [mark, point] сортируется.
        val backward = forward.moved(2, length = 20)
        assertEquals("llo ", backward.regionText("hello world"))
    }

    @Test
    fun motion_isClampedToTheText() {
        val cursor = VersionCursor(point = 3).moved(100, length = 10)
        assertEquals(10, cursor.point)
        assertEquals(0, cursor.moved(-5, length = 10).point)
    }

    @Test
    fun clearMark_keepsThePoint() {
        val cursor = VersionCursor(point = 9, mark = 2).clearMark()
        assertNull(cursor.mark)
        assertEquals(9, cursor.point)
    }

    @Test
    fun staleBounds_areClampedBeforeUse() {
        // Снимок сменился / границы устарели — регион не выходит за текст.
        val cursor = VersionCursor(point = 50, mark = 2).clampTo(length = 11)
        assertEquals(11, cursor.point)
        assertEquals("llo world", cursor.regionText("hello world"))
    }

    // --- kill-ring-save: point на конце копии, mark снят (FR-4) ------------

    @Test
    fun afterCopy_clearsTheMark_andLeavesThePointAtTheEndOfTheCopy() {
        val text = "hello world"
        val cursor = VersionCursor(point = 5).setMark().moved(9, length = text.length)
        val after = cursor.afterCopy()
        assertNull(after.mark)
        assertEquals("point — на конце копии", 9, after.point)
        // Без mark копии нет — курсор не меняется.
        val noRegion = VersionCursor(point = 3)
        assertEquals(noRegion, noRegion.afterCopy())
    }

    // --- C-n/C-p по визуальным строкам (паритет T-273) ----------------------

    @Test
    fun verticalTarget_establishesTheGoalColumnFromThePoint() {
        val (target, goal) = VersionCursor.verticalTarget(
            currentLineStart = 0, currentLineEnd = 30, targetLineStart = 31, targetLineEnd = 60,
            point = 12, goalColumn = null,
        )
        assertEquals(12, goal)
        assertEquals(31 + 12, target)
    }

    @Test
    fun verticalTarget_keepsTheGoalColumnOverAShortLine_andClampsAtItsEnd() {
        // goal 20, строка назначения короче (10 символов) — point в её конце.
        val (target, goal) = VersionCursor.verticalTarget(
            currentLineStart = 0, currentLineEnd = 30, targetLineStart = 31, targetLineEnd = 41,
            point = 20, goalColumn = null,
        )
        assertEquals(20, goal)
        assertEquals(41, target)
        // Колонка сохраняется и на следующей строке — Emacs goal column.
        val (next, nextGoal) = VersionCursor.verticalTarget(
            currentLineStart = 31, currentLineEnd = 41, targetLineStart = 42, targetLineEnd = 80,
            point = 41, goalColumn = goal,
        )
        assertEquals(20, nextGoal)
        assertEquals(62, next)
    }

    @Test
    fun verticalTarget_doesNotGoBeforeTheLineStart() {
        val (target, goal) = VersionCursor.verticalTarget(
            currentLineStart = 100, currentLineEnd = 110, targetLineStart = 200, targetLineEnd = 205,
            point = 90, goalColumn = null,
        )
        // point вне текущей строки (устарел) — колонка 0, цель — начало строки.
        assertEquals(0, goal)
        assertEquals(200, target)
    }

    // --- видимость строк после страницы (S-058 FR-3/FR-8) -------------------

    private val lineHeight = 20

    private fun topOf(line: Int) = line * lineHeight

    private fun bottomOf(line: Int) = (line + 1) * lineHeight

    @Test
    fun firstFullyVisibleLine_skipsTheLineCutAtTheTop() {
        // viewport начинается в середине строки 3: первая ЦЕЛАЯ строка — 4.
        assertEquals(4, VersionViewport.firstFullyVisibleLine(100, ::topOf, scrollTop = 65))
        // Выровненный край: строка 3 целиком видна с самого верха.
        assertEquals(3, VersionViewport.firstFullyVisibleLine(100, ::topOf, scrollTop = 60))
        // Весь список выше viewport (вырожденный) — такой строки нет.
        assertNull(VersionViewport.firstFullyVisibleLine(3, ::topOf, scrollTop = 100))
    }

    @Test
    fun lastFullyVisibleLine_skipsTheLineCutAtTheBottom() {
        // низ viewport в середине строки 9: последняя ЦЕЛАЯ строка — 8.
        assertEquals(8, VersionViewport.lastFullyVisibleLine(100, ::bottomOf, viewportBottom = 190))
        assertEquals(9, VersionViewport.lastFullyVisibleLine(100, ::bottomOf, viewportBottom = 200))
        // Ни одна строка не помещается целиком.
        assertNull(VersionViewport.lastFullyVisibleLine(100, ::bottomOf, viewportBottom = 10))
    }

    @Test
    fun clampLine_keepsTheVisiblePoint_andMovesItToTheEdgeOtherwise() {
        // Строка point видна — курсор не двигается (окно едет, курсор остаётся).
        assertNull(VersionViewport.clampLine(pointLineVisible = true, { 4 }, { 8 }, down = true))
        assertNull(VersionViewport.clampLine(pointLineVisible = true, { 4 }, { 8 }, down = false))
        // Уехал вверх — прижат к первой видимой; уехал вниз — к последней.
        assertEquals(7, VersionViewport.clampLine(false, { 7 }, { 8 }, down = true))
        assertEquals(8, VersionViewport.clampLine(false, { 7 }, { 8 }, down = false))
        // Видимых строк нет (вырожденный viewport) — point не теряется.
        assertNull(VersionViewport.clampLine(false, { null }, { null }, down = true))
    }

    @Test
    fun lineVisible_requiresTheWholeLine() {
        assertEquals(
            true,
            VersionViewport.lineVisible(top = 20, bottom = 40, scrollTop = 0, viewportBottom = 100),
        )
        assertEquals(
            false,
            VersionViewport.lineVisible(top = 90, bottom = 110, scrollTop = 0, viewportBottom = 100),
        )
        assertEquals(
            false,
            VersionViewport.lineVisible(top = 10, bottom = 30, scrollTop = 20, viewportBottom = 100),
        )
    }
}
