package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Line matching for the «Текст файлов» corpus (S-020 FR-B4, T-112). */
class ContentSearchTest {

    @Test
    fun `a reusable matcher gives the same results as the one-shot match`() {
        val query = SearchQuery("TODO|DONE", mode = SearchMode.REGEX)
        val matcher = ContentSearch.matcher(query)

        val lines = listOf("TODO fix it", "just text", "DONE already", "")
        assertEquals(
            lines.map { ContentSearch.match(it, query) },
            lines.map { matcher.match(it) },
        )
    }

    @Test
    fun `a reusable matcher keeps the invalid regex as a value`() {
        val matcher = ContentSearch.matcher(SearchQuery("(", mode = SearchMode.REGEX))

        val match = matcher.match("anything")

        assertIs<ContentMatch.InvalidRegex>(match)
    }

    @Test
    fun `text mode requires all terms case-insensitively`() {
        val line = "Buy screws and door handle"

        val match = ContentSearch.match(line, SearchQuery("buy HANDLE"))

        assertEquals(
            listOf(SearchHighlightSpan(0, 3), SearchHighlightSpan(20, 26)),
            assertIs<ContentMatch.Found>(match).spans,
        )
    }

    @Test
    fun `text mode misses when a term is absent`() {
        val match = ContentSearch.match("Buy screws", SearchQuery("buy nails"))

        assertEquals(ContentMatch.NotFound, match)
    }

    @Test
    fun `regex mode finds an occurrence not a full match`() {
        val match = ContentSearch.match("TODO project alpha", regex("project .*"))

        assertEquals(
            listOf(SearchHighlightSpan(5, 18)),
            assertIs<ContentMatch.Found>(match).spans,
        )
    }

    @Test
    fun `regex mode honours inline case insensitive flag`() {
        val match = ContentSearch.match("Fix the Door", regex("(?i)door"))

        assertEquals(
            listOf(SearchHighlightSpan(8, 12)),
            assertIs<ContentMatch.Found>(match).spans,
        )
    }

    @Test
    fun `regex mode is case sensitive by default`() {
        assertEquals(ContentMatch.NotFound, ContentSearch.match("Fix the Door", regex("door")))
    }

    @Test
    fun `regex mode supports groups and alternatives`() {
        val grouped = ContentSearch.match("TODO write docs", regex("(TODO|DONE) write"))
        val alternative = ContentSearch.match("please repair it", regex("fix|repair"))

        assertEquals(
            listOf(SearchHighlightSpan(0, 10)),
            assertIs<ContentMatch.Found>(grouped).spans,
        )
        assertEquals(
            listOf(SearchHighlightSpan(7, 13)),
            assertIs<ContentMatch.Found>(alternative).spans,
        )
    }

    @Test
    fun `regex mode supports anchors`() {
        assertEquals(
            listOf(SearchHighlightSpan(0, 4)),
            assertIs<ContentMatch.Found>(
                ContentSearch.match("TODO item", regex("^TODO")),
            ).spans,
        )
        assertEquals(
            listOf(SearchHighlightSpan(5, 9)),
            assertIs<ContentMatch.Found>(
                ContentSearch.match("TODO item", regex("item$")),
            ).spans,
        )
        assertEquals(ContentMatch.NotFound, ContentSearch.match("TODO item", regex("^item")))
    }

    @Test
    fun `regex mode finds every occurrence`() {
        val match = ContentSearch.match("a-b-a", regex("a"))

        assertEquals(
            listOf(SearchHighlightSpan(0, 1), SearchHighlightSpan(4, 5)),
            assertIs<ContentMatch.Found>(match).spans,
        )
    }

    @Test
    fun `empty query never matches and is not an error`() {
        assertEquals(ContentMatch.NotFound, ContentSearch.match("anything", SearchQuery("")))
        assertEquals(
            ContentMatch.NotFound,
            ContentSearch.match("anything", SearchQuery("   ", mode = SearchMode.REGEX)),
        )
    }

    @Test
    fun `invalid regex is a value not an exception`() {
        val match = ContentSearch.match("anything", regex("("))

        val error = assertIs<ContentMatch.InvalidRegex>(match)
        assertEquals("(", error.pattern)
        assertTrue(error.message.isNotEmpty())
    }

    @Test
    fun `empty line with regex does not match`() {
        assertEquals(ContentMatch.NotFound, ContentSearch.match("", regex("a+")))
    }

    @Test
    fun `highlighting works in both modes`() {
        val text = SearchHighlighter.spans("Alpha alpha", SearchQuery("ALPHA"))
        val pattern = SearchHighlighter.spans("Alpha alpha", regex("(?i)alpha"))

        assertEquals(listOf(SearchHighlightSpan(0, 5), SearchHighlightSpan(6, 11)), text)
        assertEquals(listOf(SearchHighlightSpan(0, 5), SearchHighlightSpan(6, 11)), pattern)
    }

    @Test
    fun `highlighting an invalid regex yields no spans`() {
        assertTrue(SearchHighlighter.spans("anything", regex("(")).isEmpty())
    }

    @Test
    fun `default mode is text`() {
        assertEquals(SearchMode.TEXT, SearchQuery("alpha").mode)
        assertTrue(ContentSearch.matches("some ALPHA text", SearchQuery("alpha")))
        assertFalse(ContentSearch.matches("beta", SearchQuery("alpha")))
    }

    private fun regex(pattern: String) = SearchQuery(pattern, mode = SearchMode.REGEX)
}
