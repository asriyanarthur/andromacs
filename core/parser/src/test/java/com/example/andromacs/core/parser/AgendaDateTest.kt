package com.example.andromacs.core.parser

import java.time.LocalDate
import java.time.LocalTime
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
    fun `parses time of day from every timestamp form (S-039 TC-1)`() {
        val active = AgendaDateParser.parse("<2026-11-16 Mon 9:00>")!!
        assertEquals(LocalDate.of(2026, 11, 16), active.date)
        assertEquals(LocalTime.of(9, 0), active.time)
        assertNull(active.endTime)

        val padded = AgendaDateParser.parse("<2026-11-16 Mon 09:00>")!!
        assertEquals(LocalTime.of(9, 0), padded.time)

        val inactive = AgendaDateParser.parse("[2026-11-16 Mon 9:00]")!!
        assertEquals(LocalDate.of(2026, 11, 16), inactive.date)
        assertEquals(LocalTime.of(9, 0), inactive.time)

        val bare = AgendaDateParser.parse("2026-11-16 9:00")!!
        assertEquals(LocalTime.of(9, 0), bare.time)

        // No time at all → untimed, date still valid.
        assertNull(AgendaDateParser.parse("<2026-11-16 Mon>")!!.time)
        assertNull(AgendaDateParser.parse("2026-11-16")!!.time)
        assertNull(AgendaDateParser.parse("[2026-11-16 Mon]")!!.time)
    }

    @Test
    fun `parses a time range into start and end (S-039 TC-2)`() {
        val active = AgendaDateParser.parse("<2026-11-16 Mon 9:00-10:30>")!!
        assertEquals(LocalTime.of(9, 0), active.time)
        assertEquals(LocalTime.of(10, 30), active.endTime)

        val inactive = AgendaDateParser.parse("[2026-11-16 Mon 22:15-23:59]")!!
        assertEquals(LocalTime.of(22, 15), inactive.time)
        assertEquals(LocalTime.of(23, 59), inactive.endTime)

        val bare = AgendaDateParser.parse("2026-11-16 9:00-10:30")!!
        assertEquals(LocalTime.of(9, 0), bare.time)
        assertEquals(LocalTime.of(10, 30), bare.endTime)
    }

    @Test
    fun `invalid time keeps the date but drops the time (S-039 TC-3)`() {
        for (raw in listOf(
            "<2026-11-16 Mon 25:99>",
            "<2026-11-16 Mon 24:00>",
            "<2026-11-16 Mon 9:60>",
            "<2026-11-16 Mon 9:7>",
            "<2026-11-16 Mon 9:00-9:7>",
        )) {
            val parsed = AgendaDateParser.parse(raw)
            assertEquals(LocalDate.of(2026, 11, 16), parsed?.date, raw)
            assertNull(parsed?.time, raw)
            assertNull(parsed?.endTime, raw)
        }
    }

    @Test
    fun `invalid range end keeps the start and drops the end (S-039 TC-3)`() {
        for (raw in listOf(
            "<2026-11-16 Mon 9:00-25:00>",
            "<2026-11-16 Mon 9:00-24:00>",
        )) {
            val parsed = AgendaDateParser.parse(raw)
            assertEquals(LocalTime.of(9, 0), parsed?.time, raw)
            assertNull(parsed?.endTime, raw)
        }
    }

    @Test
    fun `range end not after the start is dropped (S-039 TC-3)`() {
        val backwards = AgendaDateParser.parse("<2026-11-16 Mon 9:00-8:00>")!!
        assertEquals(LocalTime.of(9, 0), backwards.time)
        assertNull(backwards.endTime)

        val equal = AgendaDateParser.parse("<2026-11-16 Mon 9:00-9:00>")!!
        assertEquals(LocalTime.of(9, 0), equal.time)
        assertNull(equal.endTime)
    }

    @Test
    fun `repeater and other trailing text are ignored around the time (S-039)`() {
        val before = AgendaDateParser.parse("<2026-11-02 Mon 9:00 +1w>")!!
        assertEquals(LocalDate.of(2026, 11, 2), before.date)
        assertEquals(LocalTime.of(9, 0), before.time)
        assertNull(before.endTime)

        val range = AgendaDateParser.parse("<2026-11-02 Mon 9:00-10:30 +1w>")!!
        assertEquals(LocalTime.of(9, 0), range.time)
        assertEquals(LocalTime.of(10, 30), range.endTime)

        val after = AgendaDateParser.parse("<2026-11-02 Mon +1w 9:00>")!!
        assertEquals(LocalTime.of(9, 0), after.time)

        assertNull(AgendaDateParser.parse("<2026-11-02 Mon +1w>")!!.time)
    }

    @Test
    fun `fromRow carries the raw time of the index row (S-039 TC-4)`() {
        val today = LocalDate.of(2026, 11, 16)
        val timed = row(plannedKind = "scheduled")
            .copy(plannedDate = "<2026-11-16 Mon 9:00-10:30>")
        val entry = AgendaEntryMapper.fromRow(timed, today)

        assertEquals(LocalTime.of(9, 0), entry.startTime)
        assertEquals(LocalTime.of(10, 30), entry.endTime)

        val untimed = AgendaEntryMapper.fromRow(row(plannedKind = "scheduled"), today)
        assertNull(untimed.startTime)
        assertNull(untimed.endTime)
    }

    @Test
    fun `fromHeadline takes the time from the deadline-first selection (S-039 TC-4)`() {
        val today = LocalDate.of(2026, 11, 16)

        val deadlineWins = AgendaEntryMapper.fromHeadline(
            headline = headline(planning = Planning(
                scheduled = "<2026-11-16 Mon 8:00>",
                deadline = "<2026-11-20 Fri 9:00-10:30>",
            )),
            filePath = "a.org",
            today = today,
        )
        assertEquals(LocalDate.of(2026, 11, 20), deadlineWins.dueDate)
        assertEquals(LocalTime.of(9, 0), deadlineWins.startTime)
        assertEquals(LocalTime.of(10, 30), deadlineWins.endTime)

        val fallback = AgendaEntryMapper.fromHeadline(
            headline = headline(planning = Planning(
                scheduled = "<2026-11-16 Mon 8:00>",
                deadline = "not-a-date",
            )),
            filePath = "a.org",
            today = today,
        )
        assertEquals(LocalDate.of(2026, 11, 16), fallback.dueDate)
        assertEquals(LocalTime.of(8, 0), fallback.startTime)
        assertNull(fallback.endTime)

        val closed = AgendaEntryMapper.fromHeadline(
            headline = headline(planning = Planning(closed = "[2026-11-15 Sun 9:00]")),
            filePath = "a.org",
            today = today,
        )
        assertNull(closed.dueDate)
        assertNull(closed.startTime)
        assertNull(closed.endTime)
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

    // ------------------------------------------------------------------
    // Body timestamp fallback (S-031 FR-A5, T-303)
    // ------------------------------------------------------------------

    @Test
    fun `first active timestamp of a body text is found (TC-1)`() {
        val parsed = AgendaDateParser.parseFirstInText("встреча <2026-12-14 Mon 19:00> у входа")

        assertEquals(LocalDate.of(2026, 12, 14), parsed?.date)
        assertEquals(LocalTime.of(19, 0), parsed?.time)
        assertNull(parsed?.endTime)
    }

    @Test
    fun `inactive bare and link dates are not body dates (TC-2)`() {
        assertNull(AgendaDateParser.parseFirstInText(null))
        assertNull(AgendaDateParser.parseFirstInText(""))
        assertNull(AgendaDateParser.parseFirstInText("[2026-12-14 Mon]"))
        assertNull(AgendaDateParser.parseFirstInText("2026-12-14 19:00"))
        assertNull(AgendaDateParser.parseFirstInText("date 2020-02-02 в тексте"))
        // A link is a link, not a date of the task — even when its text or its
        // target looks like an active timestamp.
        assertNull(AgendaDateParser.parseFirstInText("[[file:a.org][<2026-12-14 Mon>]]"))
        assertNull(AgendaDateParser.parseFirstInText("[[file:<2026-12-14 Mon>]]"))
        assertNull(AgendaDateParser.parseFirstInText("<https://example.com/?d=2026-12-14>"))
    }

    @Test
    fun `a malformed first timestamp is skipped for the next one (TC-3)`() {
        val parsed = AgendaDateParser.parseFirstInText(
            "<2026-02-30 Mon> и потом <2026-12-14 Mon 19:00>",
        )

        assertEquals(LocalDate.of(2026, 12, 14), parsed?.date)
        assertEquals(LocalTime.of(19, 0), parsed?.time)
    }

    @Test
    fun `fromHeadline dates a planning-less task by its body (TC-4)`() {
        val today = LocalDate.of(2026, 12, 5)
        val entry = AgendaEntryMapper.fromHeadline(
            headline = headline(planning = Planning()).copy(body = "<2026-12-14 Mon 19:00> время"),
            filePath = "corporate.org",
            today = today,
            weekEnd = today.plusDays(14),
        )

        assertEquals(LocalDate.of(2026, 12, 14), entry.dueDate)
        assertEquals(LocalTime.of(19, 0), entry.startTime)
        assertEquals(AgendaDateKind.BODY, entry.dateKind)
        assertFalse(entry.isOverdue)
        assertFalse(entry.isToday)
        assertTrue(entry.isThisWeek)
    }

    @Test
    fun `a planning date wins over the body timestamp (TC-4)`() {
        val entry = AgendaEntryMapper.fromHeadline(
            headline = headline(planning = Planning(scheduled = "<2026-12-07 Mon>"))
                .copy(body = "<2026-12-14 Mon 19:00>"),
            filePath = "corporate.org",
            today = LocalDate.of(2026, 12, 5),
        )

        assertEquals(LocalDate.of(2026, 12, 7), entry.dueDate)
        assertEquals(AgendaDateKind.SCHEDULED, entry.dateKind)
    }

    @Test
    fun `a done keyword with a body date keeps the body date and done flag`() {
        val entry = AgendaEntryMapper.fromHeadline(
            headline = headline(planning = Planning())
                .copy(todoKeyword = "DONE", body = "<2026-12-14 Mon>"),
            filePath = "corporate.org",
            today = LocalDate.of(2026, 12, 5),
        )

        assertEquals(LocalDate.of(2026, 12, 14), entry.dueDate)
        assertEquals(AgendaDateKind.BODY, entry.dateKind)
    }

    @Test
    fun `fromRow maps the index body kind (TC-5)`() {
        val entry = AgendaEntryMapper.fromRow(
            row(plannedKind = "body").copy(plannedDate = "<2026-12-14 Mon 19:00>"),
            today = LocalDate.of(2026, 12, 5),
        )

        assertEquals(AgendaDateKind.BODY, entry.dateKind)
        assertEquals(LocalDate.of(2026, 12, 14), entry.dueDate)
        assertEquals(LocalTime.of(19, 0), entry.startTime)
    }

    /** TC-4: a present but malformed planning value never falls back to the body. */
    @Test
    fun `a malformed planning value is not replaced by the body (TC-4)`() {
        val entry = AgendaEntryMapper.fromHeadline(
            headline = headline(planning = Planning(scheduled = "not-a-date"))
                .copy(body = "<2026-12-14 Mon 19:00>"),
            filePath = "corporate.org",
            today = LocalDate.of(2026, 12, 5),
        )

        assertNull(entry.dueDate)
        assertNull(entry.dateKind)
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
