package com.example.andromacs.core.parser

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Agenda selection/grouping tests (T-038). */
class AgendaSelectionTest {

    private val today = LocalDate.of(2026, 3, 10)

    @Test
    fun `overdue today this week and no-date groups`() {
        val groups = AgendaSelector.select(
            rows = listOf(
                row("Yesterday", due = "2026-03-09", start = 1),
                row("Today", due = "2026-03-10", start = 2),
                row("Tomorrow", due = "2026-03-11", start = 3),
                row("No date", due = null, start = 4),
            ),
            today = today,
        )

        assertEquals(listOf("Yesterday"), groups.overdue.map { it.headline })
        assertEquals(listOf("Today"), groups.today.map { it.headline })
        assertEquals(listOf("Tomorrow"), groups.thisWeek.map { it.headline })
        assertEquals(listOf("No date"), groups.noDate.map { it.headline })
        assertEquals(4, groups.totalCount)
    }

    @Test
    fun `week end is exclusive and dates after week are excluded`() {
        val groups = AgendaSelector.select(
            rows = listOf(
                row("Day 6", due = "2026-03-16"),
                row("Day 7 (weekEnd)", due = "2026-03-17"),
                row("Day 8", due = "2026-03-18"),
            ),
            today = today,
        )

        assertEquals(listOf("Day 6"), groups.thisWeek.map { it.headline })
        assertEquals(0, groups.overdue.size + groups.today.size + groups.noDate.size)
    }

    @Test
    fun `DONE, CANCELLED and CANCEL are excluded case-insensitively`() {
        val groups = AgendaSelector.select(
            rows = listOf(
                row("Done", due = "2026-03-10", todo = "done"),
                row("Cancelled", due = "2026-03-10", todo = "CANCELLED"),
                row("Cancel", due = "2026-03-10", todo = "CANCEL"),
                row("Todo", due = "2026-03-10", todo = "TODO"),
            ),
            today = today,
        )

        assertEquals(listOf("Todo"), groups.today.map { it.headline })
    }

    @Test
    fun `the done keywords of the keyword set are excluded`() {
        val groups = AgendaSelector.select(
            rows = listOf(
                row("Todo", due = "2026-03-10", todo = "TODO"),
                row("Shipped", due = "2026-03-10", todo = "SHIPPED"),
                row("Cancelled", due = "2026-03-10", todo = "CANCELLED"),
            ),
            today = today,
            keywords = TodoKeywordSet(
                active = listOf("TODO", "NEXT"),
                done = listOf("SHIPPED"),
            ),
        )

        assertEquals(listOf("Todo", "Cancelled"), groups.today.map { it.headline })
    }

    @Test
    fun `a keyword unknown to the set stays active`() {
        val groups = AgendaSelector.select(
            rows = listOf(row("Project", due = "2026-03-10", todo = "PROJ")),
            today = today,
            keywords = TodoKeywordSet(active = listOf("TODO"), done = listOf("DONE")),
        )

        assertEquals(listOf("Project"), groups.today.map { it.headline })
    }

    @Test
    fun `no todo keyword is not an agenda candidate`() {
        val groups = AgendaSelector.select(
            rows = listOf(row("Note", due = "2026-03-10", todo = null)),
            today = today,
        )

        assertEquals(0, groups.totalCount)
    }

    @Test
    fun `invalid planning date falls into no-date`() {
        val groups = AgendaSelector.select(
            rows = listOf(row("Broken date", due = "not-a-date", todo = "TODO")),
            today = today,
        )

        assertEquals(listOf("Broken date"), groups.noDate.map { it.headline })
    }

    @Test
    fun `order inside a group is due date then file then start line`() {
        val groups = AgendaSelector.select(
            rows = listOf(
                row("B", due = "2026-03-10", todo = "TODO", file = "b.org", start = 1),
                row("A2", due = "2026-03-10", todo = "TODO", file = "a.org", start = 8),
                row("A1", due = "2026-03-10", todo = "TODO", file = "a.org", start = 2),
            ),
            today = today,
        )

        assertEquals(listOf("A1", "A2", "B"), groups.today.map { it.headline })
    }

    @Test
    fun `week crosses month and year boundaries`() {
        val newYear = LocalDate.of(2026, 12, 29)
        val groups = AgendaSelector.select(
            rows = listOf(
                row("Dec 30", due = "2026-12-30", todo = "TODO"),
                row("Jan 4", due = "2027-01-04", todo = "TODO"),
                row("Jan 5", due = "2027-01-05", todo = "TODO"),
            ),
            today = newYear,
        )

        assertEquals(listOf("Dec 30", "Jan 4"), groups.thisWeek.map { it.headline })
    }

    @Test
    fun `fixtures map to expected groups`() {
        val todoRows = fixtureRows("todo.org")
        assertEquals(4, AgendaSelector.select(todoRows, today).noDate.size)

        val planningRows = fixtureRows("planning.org")
        val planning = AgendaSelector.select(planningRows, LocalDate.of(2026, 3, 1))
        assertEquals(listOf("Water the plants"), planning.thisWeek.map { it.headline })
        assertEquals(0, planning.today.size + planning.overdue.size)
    }

    @Test
    fun `empty input is empty`() {
        val groups = AgendaSelector.select(emptyList(), today)

        assertTrue(groups.overdue.isEmpty())
        assertTrue(groups.today.isEmpty())
        assertTrue(groups.thisWeek.isEmpty())
        assertTrue(groups.noDate.isEmpty())
        assertEquals(0, groups.totalCount)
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
        due: String?,
        todo: String? = "TODO",
        file: String = "a.org",
        start: Int = 0,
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
        plannedDate = due,
    )
}
