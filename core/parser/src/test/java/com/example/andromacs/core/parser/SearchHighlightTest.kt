package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Search highlight tests (T-036). */
class SearchHighlightTest {

    @Test
    fun `finds case insensitive occurrences`() {
        val spans = SearchHighlighter.spans("Alpha alpha", SearchQuery("ALPHA"))

        assertEquals(listOf(SearchHighlightSpan(0, 5), SearchHighlightSpan(6, 11)), spans)
    }

    @Test
    fun `merges overlapping term matches`() {
        val spans = SearchHighlighter.spans("banana", SearchQuery("ana an"))

        assertEquals(listOf(SearchHighlightSpan(1, 6)), spans)
    }

    @Test
    fun `handles unicode query`() {
        val spans = SearchHighlighter.spans("Написать отчёт", SearchQuery("ОТЧЁТ"))

        assertEquals(listOf(SearchHighlightSpan(9, 14)), spans)
    }

    @Test
    fun `empty query or title has no spans`() {
        assertTrue(SearchHighlighter.spans("Alpha", SearchQuery(" ")).isEmpty())
        assertTrue(SearchHighlighter.spans("", SearchQuery("alpha")).isEmpty())
    }
}
