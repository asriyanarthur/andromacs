package com.example.andromacs.core.parser

import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    /**
     * T-232 (S-021 FR-5 ред. M50): the selector drops rows by their per-file
     * done flag. With the built-in set the index marks DONE/CANCELLED/CANCEL
     * done (case-insensitively, at mapping time) — those rows never appear.
     */
    @Test
    fun `rows done per the built-in set are excluded`() {
        val groups = AgendaSelector.select(
            rows = listOf(
                row("Done", due = "2026-03-10", todo = "done", done = true),
                row("Cancelled", due = "2026-03-10", todo = "CANCELLED", done = true),
                row("Cancel", due = "2026-03-10", todo = "CANCEL", done = true),
                row("Todo", due = "2026-03-10", todo = "TODO"),
            ),
            today = today,
        )

        assertEquals(listOf("Todo"), groups.today.map { it.headline })
        assertEquals(3, groups.droppedByDoneKeyword)
    }

    /**
     * AC-7: the agenda mixes files with different workflows — a CANCEL task
     * done per its file is dropped while a CANCELLED task active per its file
     * stays, even though the built-in set calls CANCELLED done.
     */
    @Test
    fun `files with different workflows are mixed by their per-row done flag`() {
        val fileSet = TodoKeywordSet(active = listOf("TODO", "NEXT", "CANCELLED"), done = listOf("DONE", "CANCEL"))
        val groups = AgendaSelector.select(
            rows = listOf(
                row("Cancel per file", due = "2026-03-10", todo = "CANCEL", file = "keywords.org", done = fileSet.isDone("CANCEL")),
                row("Cancelled per file", due = "2026-03-10", todo = "CANCELLED", file = "keywords.org", start = 1, done = fileSet.isDone("CANCELLED")),
                row("Cancelled per default", due = "2026-03-10", todo = "CANCELLED", file = "plain.org", done = TodoKeywordSet.DEFAULT.isDone("CANCELLED")),
                row("Todo", due = "2026-03-10", todo = "TODO", file = "plain.org", start = 1),
            ),
            today = today,
        )

        assertEquals(listOf("Cancelled per file", "Todo"), groups.today.map { it.headline })
        assertEquals(2, groups.droppedByDoneKeyword)
    }

    /** A keyword unknown to the file's set keeps isDone=false → active. */
    @Test
    fun `a keyword unknown to the set stays active`() {
        val groups = AgendaSelector.select(
            rows = listOf(row("Project", due = "2026-03-10", todo = "PROJ", done = false)),
            today = today,
        )

        assertEquals(listOf("Project"), groups.today.map { it.headline })
    }

    /** The flag is the source of truth: a done row is dropped whatever its keyword looks like. */
    @Test
    fun `the per-row done flag alone decides exclusion`() {
        val groups = AgendaSelector.select(
            rows = listOf(
                row("Looks active", due = "2026-03-10", todo = "TODO", done = true),
                row("Looks done", due = "2026-03-10", todo = "DONE", start = 1, done = false),
            ),
            today = today,
        )

        assertEquals(listOf("Looks done"), groups.today.map { it.headline })
    }

    /** Entries carry the flag for the row style (S-021 FR-5/FR-7). */
    @Test
    fun `entries carry isDone from their row`() {
        val groups = AgendaSelector.select(
            rows = listOf(row("Active", due = "2026-03-10", todo = "NEXT", done = false)),
            today = today,
        )

        assertEquals(false, groups.today.single().isDone)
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

    /** T-303 (S-031 FR-A5): an indexed body date puts the task into a dated group. */
    @Test
    fun `a body dated row lands in the dated groups not in no-date`() {
        val groups = AgendaSelector.select(
            rows = listOf(
                row("Body today", due = "<2026-03-10 Tue>", kind = "body", start = 5),
                row("Body later", due = "<2026-03-13 Fri 19:00>", kind = "body", start = 8),
            ),
            today = today,
        )

        assertEquals(listOf("Body today"), groups.today.map { it.headline })
        assertEquals(listOf("Body later"), groups.thisWeek.map { it.headline })
        assertEquals(emptyList<String>(), groups.noDate.map { it.headline })
        assertEquals(AgendaDateKind.BODY, groups.today.single().dateKind)
        assertEquals(LocalTime.of(19, 0), groups.thisWeek.single().startTime)
    }

    /** T-305 (S-031 FR-A6): a body timestamp is not a schedule — never overdue. */
    @Test
    fun `a past body date is not overdue but scheduled and deadline are`() {
        val groups = AgendaSelector.select(
            rows = listOf(
                row("Body past", due = "<2026-03-01 Sun>", kind = "body", start = 1),
                row("Sched past", due = "<2026-03-02 Mon>", kind = "scheduled", start = 2),
                row("Deadline past", due = "<2026-03-03 Tue>", kind = "deadline", start = 3),
                row("Body today", due = "<2026-03-10 Tue>", kind = "body", start = 4),
            ),
            today = today,
        )

        assertEquals(listOf("Sched past", "Deadline past"), groups.overdue.map { it.headline })
        assertEquals(listOf("Body past"), groups.pastBody.map { it.headline })
        assertEquals(listOf("Body today"), groups.today.map { it.headline })
        assertEquals(1, groups.pastBodyCount)
        assertEquals(4, groups.totalCount)
        // D-1 of the T-305 review: a dated past body row is grouped, not
        // "beyond week" — the diagnostic counter must stay honest.
        assertEquals(0, groups.droppedBeyondWeek)
        assertFalse(groups.pastBody.single().isOverdue)
        assertFalse(groups.overdue.any { it.dateKind == AgendaDateKind.BODY })
    }

    /** T-305: a body date in the past is not printed on the today line (Emacs). */
    @Test
    fun `a body date never lands on the today line`() {
        val groups = AgendaSelector.select(
            rows = listOf(row("Body past", due = "<2026-03-01 Sun>", kind = "body")),
            today = today,
        )

        assertTrue(groups.today.isEmpty())
        assertTrue(groups.overdue.isEmpty())
        assertEquals(listOf("Body past"), groups.pastBody.map { it.headline })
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
        val path = FixturePaths.org(name)
        val document = OrgDocumentReader.read(path, documentPath = name)
        // T-232: the indexer maps with the effective set of the file.
        val effective = OrgTodoKeywords.effectiveSet(
            String(java.nio.file.Files.readAllBytes(path), Charsets.UTF_8),
            TodoKeywordSet.DEFAULT,
        )
        return OrgIndexMapper.map(
            document = document,
            relativePath = name,
            sha256Hex = "sha",
            sizeBytes = 1,
            mtimeMillis = null,
            syncedAtMillis = 0,
            keywords = effective,
        ).headlines
    }

    private fun row(
        title: String,
        due: String?,
        todo: String? = "TODO",
        file: String = "a.org",
        start: Int = 0,
        done: Boolean = false,
        kind: String? = null,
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
        plannedKind = kind,
        isDone = done,
    )
}
