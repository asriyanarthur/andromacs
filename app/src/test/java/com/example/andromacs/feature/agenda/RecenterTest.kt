package com.example.andromacs.feature.agenda

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** `C-l` recenter (S-057, T-308/T-309). */
class RecenterTest {

    // ------------------------------------------------------------------
    // Цикл позиций (FR-1)
    // ------------------------------------------------------------------

    @Test
    fun positionCyclesCenterTopBottomCenter() {
        assertEquals(RecenterPosition.TOP, RecenterPosition.CENTER.next())
        assertEquals(RecenterPosition.BOTTOM, RecenterPosition.TOP.next())
        assertEquals(RecenterPosition.CENTER, RecenterPosition.BOTTOM.next())
    }

    // ------------------------------------------------------------------
    // Геометрия строки внутри окна (FR-2/FR-4)
    // ------------------------------------------------------------------

    @Test
    fun topPutsTheLineAtTheTopEdge() {
        assertEquals(0, Recenter.lineTopInViewport(RecenterPosition.TOP, 20, 400))
    }

    @Test
    fun centerPutsTheLineMiddleOnTheViewportMiddle() {
        // 400 px окно, строка 20 px → верх строки 190, её центр 200.
        assertEquals(190, Recenter.lineTopInViewport(RecenterPosition.CENTER, 20, 400))
        // Нечётная высота: целочисленное деление не уводит центр далеко.
        assertEquals(195, Recenter.lineTopInViewport(RecenterPosition.CENTER, 11, 400))
    }

    @Test
    fun bottomPutsTheLineEndOnTheBottomEdge() {
        assertEquals(380, Recenter.lineTopInViewport(RecenterPosition.BOTTOM, 20, 400))
    }

    @Test
    fun degenerateViewportIsSafe() {
        assertEquals(0, Recenter.lineTopInViewport(RecenterPosition.CENTER, 20, 0))
        assertEquals(0, Recenter.lineTopInViewport(RecenterPosition.BOTTOM, 20, 0))
    }

    // ------------------------------------------------------------------
    // Повестка: смещение LazyColumn (отрицательный scrollOffset)
    // ------------------------------------------------------------------

    /** Смещение, которое повестка отдаёт в `animateScrollToItem`. */
    private fun agendaOffset(position: RecenterPosition, rowSize: Int, viewport: Int): Int =
        -Recenter.lineTopInViewport(position, rowSize, viewport)

    @Test
    fun agendaOffsetsPlaceTheRowAtEachStop() {
        assertEquals(0, agendaOffset(RecenterPosition.TOP, 80, 1000))
        assertEquals(-460, agendaOffset(RecenterPosition.CENTER, 80, 1000))
        assertEquals(-920, agendaOffset(RecenterPosition.BOTTOM, 80, 1000))
    }

    @Test
    fun agendaClippingIsDoneByTheList() {
        // Формула не клампит сама: у `animateScrollToItem` край списка
        // упирается в границы содержимого, и строка остаётся видимой.
        assertEquals(0, agendaOffset(RecenterPosition.TOP, 80, 1000))
    }

    // ------------------------------------------------------------------
    // Редактор: пиксельный офсет (FR-2/FR-4)
    // ------------------------------------------------------------------

    @Test
    fun editorCenterPutsTheLineMiddleOfTheViewport() {
        // Строка 1000..1020, viewport 400: её центр (1010) на середине окна.
        assertEquals(
            810,
            Recenter.editorScrollOffset(RecenterPosition.CENTER, 1000, 1020, 400, 10_000),
        )
    }

    @Test
    fun editorTopAndBottomUseTheLineEdges() {
        assertEquals(1000, Recenter.editorScrollOffset(RecenterPosition.TOP, 1000, 1020, 400, 10_000))
        assertEquals(620, Recenter.editorScrollOffset(RecenterPosition.BOTTOM, 1000, 1020, 400, 10_000))
    }

    @Test
    fun editorClampsToDocumentBounds() {
        // Малый lineTop остаётся как есть (скролл уже почти в нуле).
        assertEquals(10, Recenter.editorScrollOffset(RecenterPosition.TOP, 10, 30, 400, 10_000))
        // За нижней границей документа — maxScroll, не больше.
        assertEquals(10_000, Recenter.editorScrollOffset(RecenterPosition.BOTTOM, 14_990, 15_010, 400, 10_000))
        // Отрицательный расчёт у начала документа прижимается к нулю.
        assertEquals(0, Recenter.editorScrollOffset(RecenterPosition.CENTER, 5, 25, 400, 10_000))
    }

    @Test
    fun editorZeroViewportIsSafe() {
        assertEquals(0, Recenter.editorScrollOffset(RecenterPosition.CENTER, 100, 120, 0, 1000))
    }

    // ------------------------------------------------------------------
    // Клавиша
    // ------------------------------------------------------------------

    @Test
    fun agendaKeyBindsCtrlLOnly() {
        assertEquals(AgendaKey.RECENTER, AgendaKey.forHardwareKey(Key.L, ctrl = true, alt = false))
        assertNull(AgendaKey.forHardwareKey(Key.L, ctrl = false, alt = false))
        assertNull(AgendaKey.forHardwareKey(Key.L, ctrl = false, alt = true))
    }

    @Test
    fun agendaImeKeepsLAsAnInertLetter() {
        // `C-l` с экранной клавиатуры приходит как Ctrl-модификатор на
        // аппаратном пути; одиночная `l` командой не становится.
        assertEquals('l', AgendaKey.imeCommandChar('l'))
    }
}
