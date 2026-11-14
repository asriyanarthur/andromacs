package com.example.andromacs.core.parser

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Agenda date/entry tests (T-037). */
class AgendaDateTest {

    @Test
    fun `parses ISO date`() {
        val parsed = AgendaDateParser.parse("2026-10-28")!!

        assertEquals(LocalDate.of(2026, 10, 28), parsed.date)
        assertEquals("2026-10-28", parsed.raw)
    }

    @Test
    fun `parses active and inactive timestamps ignoring weekday time and repeater`() {
        assertEquals(
            LocalDate.of(2026, 4, 30),
            AgendaDateParser.parseDate("<2026-04-30 Thu>"),
        )
        assertEquals(
            LocalDate.of(2026, 3, 3),
            AgendaDateParser.parseDate("<2026-03-03 Tue 10:00>"),
        )
        assertEquals(
            LocalDate.of(2026, 3, 2),
            AgendaDateParser.parseDate("<2026-03-02 Mon +1w>"),
        )
        assertEquals(
            LocalDate.of(2026, 2, 15),
            AgendaDateParser.parseDate("[2026-02-15 Sun]"),
        )
    }

    @Test
    fun `invalid dates and formats return null`() {
        assertNull(AgendaDateParser.parseDate(null))
        assertNull(AgendaDateParser.parseDate(""))
        assertNull(AgendaDateParser.parseDate("TBD"))
        assertNull(AgendaDateParser.parseDate("2026-13-01"))
        assertNull(AgendaDateParser.parseDate("2026-02-30"))
        assertNull(AgendaDateParser.parseDate("<2026-02-30 Thu>"))
        assertNull(AgendaDateParser.parseDate("<2026-04-30 Thu"))
        assertNull(AgendaDateParser.parseDate("<2026-04-30foo>"))
        assertNull(AgendaDateParser.parseDate("2026-04-30T12:00"))
    }

    @Test
    fun `leap year is validated`() {
        assertEquals(LocalDate.of(2024, 2, 29), AgendaDateParser.parseDate("2024-02-29"))
        assertNull(AgendaDateParser.parseDate("2026-02-29"))
        assertEquals(LocalDate.of(2026, 12, 31), AgendaDateParser.parseDate("2026-12-31"))
    }

    @Test
    fun `deadline wins over scheduled and malformed deadline falls back`() {
        assertEquals(
            LocalDate.of(2026, 4, 30),
            AgendaDateParser.select(headline(planning = Planning(
                scheduled = "<2026-03-01 Sun>",
                deadline = "<2026-04-30 Thu>",
            )))?.date,
        )
        assertEquals(
            LocalDate.of(2026, 3, 1),
            AgendaDateParser.select(headline(planning = Planning(
                scheduled = "<2026-03-01 Sun>",
                deadline = "not-a-date",
            )))?.date,
        )
    }

    @Test
    fun `closed is not an active task date`() {
        val entry = AgendaEntryMapper.fromHeadline(
            headline = headline(planning = Planning(closed = "[2026-02-15 Sun]")),
            filePath = "planning.org",
            today = LocalDate.of(2026, 2, 15),
        )

        assertNull(entry.dueDate)
        assertFalse(entry.isToday)
        assertFalse(entry.isOverdue)
        assertFalse(entry.isThisWeek)
    }

    @Test
    fun `date predicates use injected today and exclusive week end`() {
        val today = LocalDate.of(2026, 3, 1)
        val weekEnd = today.plusDays(7)

        val overdue = entry("<2026-02-28 Sat>", today, weekEnd)
        assertTrue(overdue.isOverdue)
        assertFalse(overdue.isToday)
        assertFalse(overdue.isThisWeek)

        val current = entry("<2026-03-01 Sun>", today, weekEnd)
        assertFalse(current.isOverdue)
        assertTrue(current.isToday)
        assertTrue(current.isThisWeek)

        val week = entry("<2026-03-07 Sat>", today, weekEnd)
        assertTrue(week.isThisWeek)

        val afterWeek = entry("<2026-03-08 Sun>", today, weekEnd)
        assertFalse(afterWeek.isThisWeek)
    }

    @Test
    fun `entry keeps file line todo and title`() {
        val row = HeadlineIndexRow(
            filePath = "projects/todo.org",
            headlineIndex = 2,
            level = 1,
            todoKeyword = "TODO",
            priority = "A",
            title = "Fix the door",
            tagsJson = "[]",
            startLine = 12,
            endLine = 14,
            plannedDate = "<2026-03-02 Mon +1w>",
        )

        val entry = AgendaEntryMapper.fromRow(
            row = row,
            today = LocalDate.of(2026, 3, 1),
        )

        assertEquals("Fix the door", entry.headline)
        assertEquals("projects/todo.org", entry.filePath)
        assertEquals(12, entry.startLine)
        assertEquals("TODO", entry.todoKeyword)
        assertEquals(LocalDate.of(2026, 3, 2), entry.dueDate)
    }

    @Test
    fun `planning fixture selects deadline and scheduled dates`() {
        val document = OrgDocumentReader.read(
            FixturePaths.org("planning.org"),
            documentPath = "planning.org",
        )
        val rows = OrgIndexMapper.map(
            document = document,
            relativePath = "planning.org",
            sha256Hex = "sha",
            sizeBytes = 1,
            mtimeMillis = null,
            syncedAtMillis = 0,
        ).headlines
        val dates = rows.map { row ->
            row.title to AgendaEntryMapper.fromRow(
                row = row,
                today = LocalDate.of(2026, 3, 1),
            ).dueDate
        }

        assertEquals(
            listOf(
                "Submit tax declaration" to LocalDate.of(2026, 4, 30),
                "Collect documents" to null,
                "Prepare presentation" to LocalDate.of(2026, 3, 20),
                "Water the plants" to LocalDate.of(2026, 3, 2),
                "Meeting notes" to LocalDate.of(2026, 3, 3),
            ),
            dates,
        )
    }

    @Test
    fun `fromRow maps plannedKind strictly (TC-1)`() {
        val today = LocalDate.of(2026, 3, 1)

        assertEquals(
            AgendaDateKind.DEADLINE,
            AgendaEntryMapper.fromRow(row(plannedKind = "deadline"), today).dateKind,
        )
        assertEquals(
            AgendaDateKind.SCHEDULED,
            AgendaEntryMapper.fromRow(row(plannedKind = "scheduled"), today).dateKind,
        )
        assertNull(AgendaEntryMapper.fromRow(row(plannedKind = null), today).dateKind)
        assertNull(AgendaEntryMapper.fromRow(row(plannedKind = "garbage"), today).dateKind)
        assertNull(AgendaEntryMapper.fromRow(row(plannedKind = "DEADLINE"), today).dateKind)
    }

    @Test
    fun `fromHeadline maps kind with deadline priority (TC-1, TC-2)`() {
        val today = LocalDate.of(2026, 3, 1)

        assertEquals(
            AgendaDateKind.DEADLINE,
            AgendaEntryMapper.fromHeadline(
                headline = headline(planning = Planning(
                    scheduled = "<2026-03-01 Sun>",
                    deadline = "<2026-04-30 Thu>",
                )),
                filePath = "planning.org",
                today = today,
            ).dateKind,
        )
        assertEquals(
            AgendaDateKind.SCHEDULED,
            AgendaEntryMapper.fromHeadline(
                headline = headline(planning = Planning(scheduled = "<2026-03-02 Mon>")),
                filePath = "planning.org",
                today = today,
            ).dateKind,
        )
        assertNull(
            AgendaEntryMapper.fromHeadline(
                headline = headline(planning = Planning(closed = "[2026-02-15 Sun]")),
                filePath = "planning.org",
                today = today,
            ).dateKind,
        )
    }

    @Test
    fun `fromRow of a planning fixture row keeps kind and date`() {
        val rows = OrgIndexMapper.map(
            document = OrgDocumentReader.read(
                FixturePaths.org("planning.org"),
                documentPath = "planning.org",
            ),
            relativePath = "planning.org",
            sha256Hex = "sha",
            sizeBytes = 1,
            mtimeMillis = null,
            syncedAtMillis = 0,
        ).headlines

        val entry = AgendaEntryMapper.fromRow(rows[0], today = LocalDate.of(2026, 3, 1))

        assertEquals(LocalDate.of(2026, 4, 30), entry.dueDate)
        assertEquals(AgendaDateKind.DEADLINE, entry.dateKind)
    }

    @Test
    fun `fromRow carries the priority string of the index row (T-177)`() {
        val today = LocalDate.of(2026, 3, 1)
        val row = row(plannedKind = null).copy(priority = "A")

        assertEquals("A", AgendaEntryMapper.fromRow(row, today).priority)
        assertNull(AgendaEntryMapper.fromRow(row(plannedKind = null), today).priority)
    }

    @Test
    fun `fromHeadline maps the priority char to a string (T-177)`() {
        val today = LocalDate.of(2026, 3, 1)

        assertEquals(
            "B",
            AgendaEntryMapper.fromHeadline(
                headline = headline(planning = Planning(scheduled = "<2026-03-02 Mon>"))
                    .copy(priority = 'B'),
                filePath = "a.org",
                today = today,
            ).priority,
        )
        assertNull(
            AgendaEntryMapper.fromHeadline(
                headline = headline(planning = Planning(scheduled = "<2026-03-02 Mon>")),
                filePath = "a.org",
                today = today,
            ).priority,
        )
    }

    @Test
    fun `priority round-trips from a parsed document through the index mapper (T-177)`() {
        val text = """
            * TODO [#A] Urgent
            * [#B] Plain with a priority
            * TODO Without priority
        """.trimIndent() + "\n"
        val rows = OrgIndexMapper.map(
            document = OrgDocumentReader.read(
                java.io.ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)),
                path = "priority.org",
            ),
            relativePath = "priority.org",
            sha256Hex = "sha",
            sizeBytes = 1,
            mtimeMillis = null,
            syncedAtMillis = 0,
        ).headlines

        val entries = rows.map { AgendaEntryMapper.fromRow(it, today = LocalDate.of(2026, 3, 1)) }

        assertEquals(listOf("A", "B", null), rows.map { it.priority })
        assertEquals(listOf("A", "B", null), entries.map { it.priority })
    }

    private fun row(plannedKind: String?): HeadlineIndexRow = HeadlineIndexRow(
        filePath = "a.org",
        headlineIndex = 0,
        level = 1,
        todoKeyword = "TODO",
        priority = null,
        title = "Task",
        tagsJson = "[]",
        startLine = 0,
        endLine = 1,
        plannedDate = "<2026-03-02 Mon>",
        plannedKind = plannedKind,
    )

    private fun entry(raw: String, today: LocalDate, weekEnd: LocalDate): AgendaEntry =
        AgendaEntryMapper.fromHeadline(
            headline = headline(planning = Planning(deadline = raw)),
            filePath = "a.org",
            today = today,
            weekEnd = weekEnd,
        )

    private fun headline(planning: Planning) = Headline(
        level = 1,
        title = "Task",
        planning = planning,
        startLine = 0,
        endLine = 1,
    )
}
