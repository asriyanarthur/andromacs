package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Search model/ranking tests (T-035). */
class OrgSearchTest {

    @Test
    fun `ranking is exact then prefix then substring`() {
        val rows = listOf(
            row("My Alpha", file = "c.org", start = 2),
            row("Alphabet", file = "b.org", start = 1),
            row("Alpha", file = "a.org", start = 3),
        )

        val results = OrgSearch.search(rows, SearchQuery("  ALPHA "))

        assertEquals(
            listOf(SearchMatchKind.EXACT, SearchMatchKind.PREFIX, SearchMatchKind.SUBSTRING),
            results.map { it.matchKind },
        )
        assertEquals(listOf("Alpha", "Alphabet", "My Alpha"), results.map { it.headline })
    }

    @Test
    fun `equal matches are ordered by file and start line`() {
        val rows = listOf(
            row("Same", file = "b.org", start = 1),
            row("Same", file = "a.org", start = 8),
            row("Same", file = "a.org", start = 2),
        )

        val results = OrgSearch.search(rows, SearchQuery("same"))

        assertEquals(
            listOf("a.org:2", "a.org:8", "b.org:1"),
            results.map { "${it.filePath}:${it.startLine}" },
        )
    }

    @Test
    fun `all terms must occur`() {
        val rows = listOf(
            row("Buy replacement screws"),
            row("Buy milk"),
        )

        val results = OrgSearch.search(rows, SearchQuery("buy screws"))

        assertEquals(listOf("Buy replacement screws"), results.map { it.headline })
    }

    @Test
    fun `filters by todo and planned date`() {
        val rows = listOf(
            row("Task one", file = "a.org", start = 1, todo = "TODO", planned = null),
            row("Task two", file = "a.org", start = 2, todo = "DONE", planned = "<2026-03-01 Sun>"),
            row("Task three", file = "a.org", start = 3, todo = "TODO", planned = "<2026-03-02 Mon>"),
        )

        val todo = OrgSearch.search(rows, SearchQuery("task", todo = "todo"))
        assertEquals(listOf("Task one", "Task three"), todo.map { it.headline })

        val planned = OrgSearch.search(rows, SearchQuery("task", planned = true))
        assertEquals(listOf("Task two", "Task three"), planned.map { it.headline })

        val unplanned = OrgSearch.search(rows, SearchQuery("task", planned = false))
        assertEquals(listOf("Task one"), unplanned.map { it.headline })
    }

    @Test
    fun `limit applies after deterministic ranking`() {
        val rows = (0 until 5).map { index ->
            row("Alpha $index", file = "a.org", start = index)
        }

        val results = OrgSearch.search(rows, SearchQuery("alpha", limit = 2))

        assertEquals(2, results.size)
        assertEquals(listOf(0, 1), results.map { it.startLine })
    }

    @Test
    fun `empty or whitespace query returns no results`() {
        val rows = listOf(row("Alpha"))

        assertTrue(OrgSearch.search(rows, SearchQuery("")).isEmpty())
        assertTrue(OrgSearch.search(rows, SearchQuery(" \t\n ")).isEmpty())
    }

    @Test
    fun `unicode query is case insensitive`() {
        val rows = fixtureRows("unicode.org")

        val results = OrgSearch.search(rows, SearchQuery("ОТЧЁТ"))

        assertEquals(listOf("Написать отчёт"), results.map { it.headline })
    }

    @Test
    fun `fixture headlines carry file and position`() {
        val rows = fixtureRows("todo.org")

        val result = OrgSearch.search(rows, SearchQuery("door handle")).single()

        assertEquals("todo.org", result.filePath)
        assertEquals(2, result.startLine)
        assertEquals("Fix the door handle", result.headline)
        assertEquals("", result.context)
    }

    @Test
    fun `default limit is 50`() {
        assertEquals(50, SearchQuery("x").limit)
        assertEquals("alpha", SearchQuery("  ALPHA  ").normalizedText)
    }

    private fun fixtureRows(name: String): List<HeadlineIndexRow> {
        val document = OrgDocumentReader.read(FixturePaths.org(name), documentPath = name)
        return OrgIndexMapper.map(
            document = document,
            relativePath = name,
            sha256Hex = "sha",
            sizeBytes = 1,
            mtimeMillis = null,
            syncedAtMillis = 0,
        ).headlines
    }

    private fun row(
        title: String,
        file: String = "a.org",
        start: Int = 0,
        todo: String? = null,
        planned: String? = null,
    ) = HeadlineIndexRow(
        filePath = file,
        headlineIndex = start,
        level = 1,
        todoKeyword = todo,
        priority = null,
        title = title,
        tagsJson = "[]",
        startLine = start,
        endLine = start + 1,
        plannedDate = planned,
    )
}
