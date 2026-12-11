package com.example.andromacs.feature.occur

import com.example.andromacs.core.editor.ListBuffer
import com.example.andromacs.core.parser.SearchHighlightSpan
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Чистая логика строки edit-режима *Occur* (S-065 FR-2/FR-4; ревью M86:
 * находки 4, 10; круг 2 — N5, N6): колонка mark после правки его строки
 * (маркер держится за текст, Emacs; диапазон правки — точный), границы
 * кодпоинтов для point и спаны подсветки dirty-строки.
 */
class OccurEditRowLogicTest {

    // --- mark: точный диапазон правки в координатах старой строки ------------

    @Test
    fun `mark after an insertion before it shifts by the delta`() {
        // Вставка «X» в начало «top body» (point 0): [0, 0), новая длина 9.
        assertEquals(9, occurMarkColumnAfterEdit(8, 8, 0, 0, 9))
        // Вставка «X» перед «body» (point 4): [4, 4).
        assertEquals(6, occurMarkColumnAfterEdit(5, 8, 4, 4, 9))
    }

    @Test
    fun `mark exactly at the insertion point stays - text inserted on the mark does not move it`() {
        assertEquals(0, occurMarkColumnAfterEdit(0, 8, 0, 0, 9))
        assertEquals(4, occurMarkColumnAfterEdit(4, 8, 4, 4, 9))
    }

    @Test
    fun `mark before the change stays`() {
        assertEquals(1, occurMarkColumnAfterEdit(1, 8, 8, 8, 9))
        assertEquals(1, occurMarkColumnAfterEdit(1, 8, 1, 2, 7))
    }

    @Test
    fun `mark inside a deleted range collapses to the deletion start`() {
        // «top body» → «toody»: удалён диапазон [2, 5).
        assertEquals(2, occurMarkColumnAfterEdit(3, 8, 2, 5, 5))
        assertEquals(2, occurMarkColumnAfterEdit(5, 8, 2, 5, 5))
    }

    @Test
    fun `mark after a deletion or a replacement shifts by the delta`() {
        assertEquals(5, occurMarkColumnAfterEdit(8, 8, 2, 5, 5))
        assertEquals(8, occurMarkColumnAfterEdit(8, 8, 0, 3, 8))
        // «y» → «ily!»: mark в конце строки следует за концом (8 → 11).
        assertEquals(11, occurMarkColumnAfterEdit(8, 8, 7, 8, 11))
    }

    @Test
    fun `repeated characters do not hide the mark from the edit`() {
        // Ревью M86, круг 2 (N5): «ab», point 1, mark 2, ввод «b» → «abb»:
        // вставка в 1 — mark уезжает на 3 (выведенный из префикса диапазон
        // давал вставку в 2 и пустой регион).
        assertEquals(3, occurMarkColumnAfterEdit(2, 2, 1, 1, 3))
        // «x  y», point 1, mark 2, ввод пробела → «x   y».
        assertEquals(3, occurMarkColumnAfterEdit(2, 4, 1, 1, 5))
    }

    @Test
    fun `mark clamps to the old and the new line length`() {
        assertEquals(9, occurMarkColumnAfterEdit(99, 8, 0, 0, 9))
        assertEquals(5, occurMarkColumnAfterEdit(99, 8, 2, 5, 5))
    }

    @Test
    fun `an unchanged line keeps the mark`() {
        assertEquals(3, occurMarkColumnAfterEdit(3, 8, 5, 5, 8))
    }

    // --- границы кодпоинтов (N6) ---------------------------------------------

    @Test
    fun `a point between the halves of a pair rounds forward or backward`() {
        val text = "a\uD83D\uDE00b" // a(0) high(1) low(2) b(3): внутри пары — колонка 2
        assertEquals(3, occurCharBoundary(text, 2, forward = true))
        assertEquals(1, occurCharBoundary(text, 2, forward = false))
        // Легальные границы и края строки не двигаются.
        assertEquals(1, occurCharBoundary(text, 1, forward = true))
        assertEquals(3, occurCharBoundary(text, 3, forward = false))
        assertEquals(0, occurCharBoundary(text, 0, forward = false))
        assertEquals(4, occurCharBoundary(text, 4, forward = true))
        // BMP-текст: любая колонка — граница.
        assertEquals(2, occurCharBoundary("top body", 2, forward = false))
    }

    @Test
    fun `a buffer offset inside a pair snaps inside its own row`() {
        val buffer = ListBuffer(listOf("a\uD83D\uDE00b", "x"))
        assertEquals(3, occurCharBoundaryOffset(buffer, 2, forward = true))
        assertEquals(1, occurCharBoundaryOffset(buffer, 2, forward = false))
        assertEquals(6, occurCharBoundaryOffset(buffer, 6, forward = true))
        assertEquals(6, occurCharBoundaryOffset(buffer, 99, forward = false)) // length = 6
    }

    // --- spans ------------------------------------------------------------

    @Test
    fun `spans of a dirty row follow the edited text`() {
        assertEquals(
            listOf(SearchHighlightSpan(2, 6)),
            occurEditedRowSpans("body", 1, "XXbody"),
        )
        assertEquals(
            listOf(SearchHighlightSpan(0, 4), SearchHighlightSpan(9, 13)),
            occurEditedRowSpans("body", 1, "body and body"),
        )
    }

    @Test
    fun `a dirty row that stopped matching has no spans`() {
        assertEquals(emptyList<SearchHighlightSpan>(), occurEditedRowSpans("body", 1, "note"))
    }
}
