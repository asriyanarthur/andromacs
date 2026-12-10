package com.example.andromacs.feature.occur

import com.example.andromacs.core.parser.SearchHighlightSpan
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Чистая логика строки edit-режима *Occur* (S-065 FR-2/FR-4; ревью M86,
 * находки 4 и 10): колонка mark после правки его строки (маркер держится за
 * текст, Emacs) и спаны подсветки dirty-строки по отредактированному тексту.
 */
class OccurEditRowLogicTest {

    // --- mark -------------------------------------------------------------

    @Test
    fun `mark after an insertion before it shifts by the delta`() {
        // C-e (mark 8), C-a, insert «X»: регион [0, 9) — вся строка с вставкой.
        assertEquals(9, occurMarkColumnAfterEdit("top body", "Xtop body", 8))
        // mark после «top b» (5) → после «top Xb» (6).
        assertEquals(6, occurMarkColumnAfterEdit("top body", "top Xbody", 5))
    }

    @Test
    fun `mark exactly at the insertion point stays - text inserted on the mark does not move it`() {
        assertEquals(0, occurMarkColumnAfterEdit("top body", "Xtop body", 0))
        assertEquals(4, occurMarkColumnAfterEdit("top body", "top Xbody", 4))
    }

    @Test
    fun `mark before the change stays`() {
        assertEquals(1, occurMarkColumnAfterEdit("top body", "top bodyX", 1))
        assertEquals(1, occurMarkColumnAfterEdit("top body", "tobody", 1))
    }

    @Test
    fun `mark inside a deleted range collapses to the deletion start`() {
        // «top body» → «toody»: удалён диапазон [2, 5).
        assertEquals(2, occurMarkColumnAfterEdit("top body", "toody", 3))
        assertEquals(2, occurMarkColumnAfterEdit("top body", "toody", 5))
    }

    @Test
    fun `mark after a deletion or a replacement shifts by the delta`() {
        assertEquals(5, occurMarkColumnAfterEdit("top body", "toody", 8))
        assertEquals(8, occurMarkColumnAfterEdit("top body", "TOP body", 8))
        // «y» → «ily!»: mark в конце строки следует за концом (8 → 11).
        assertEquals(11, occurMarkColumnAfterEdit("top body", "top bodily!", 8))
    }

    @Test
    fun `mark clamps to the old and the new line length`() {
        assertEquals(9, occurMarkColumnAfterEdit("top body", "Xtop body", 99))
        // 99 клампится к 8, затем сдвиг −3 → 5.
        assertEquals(5, occurMarkColumnAfterEdit("top body", "toody", 99))
    }

    @Test
    fun `an unchanged line keeps the mark`() {
        assertEquals(3, occurMarkColumnAfterEdit("top body", "top body", 3))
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
