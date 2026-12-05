package com.example.andromacs.core.parser

import java.time.LocalDate
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Day grouping, day headers and overdue tags (S-031 FR-B/FR-D, T-171). */
class AgendaDaysTest {

    // ------------------------------------------------------------------
    // group (FR-B1)
    // ------------------------------------------------------------------

    @Test
    fun `group sorts days ascending`() {
        val groups = AgendaDays.group(
            listOf(
                entry("c", LocalDate.of(2026, 11, 18)),
                entry("a", LocalDate.of(2026, 11, 10)),
                entry("b", LocalDate.of(2026, 11, 15)),
            ),
        )

        assertEquals(
            listOf(
                LocalDate.of(2026, 11, 10),
                LocalDate.of(2026, 11, 15),
                LocalDate.of(2026, 11, 18),
            ),
            groups.map { it.date },
        )
        assertEquals(listOf("a"), groups[0].entries.map { it.headline })
        assertEquals(listOf("b"), groups[1].entries.map { it.headline })
        assertEquals(listOf("c"), groups[2].entries.map { it.headline })
    }

    @Test
    fun `group collects entries of the same day in input order`() {
        val groups = AgendaDays.group(
            listOf(
                entry("second", LocalDate.of(2026, 11, 15)),
                entry("first", LocalDate.of(2026, 11, 15)),
            ),
        )

        assertEquals(1, groups.size)
        assertEquals(listOf("second", "first"), groups.single().entries.map { it.headline })
    }

    @Test
    fun `group puts the undated group last`() {
        val groups = AgendaDays.group(
            listOf(
                entry("undated", null),
                entry("dated", LocalDate.of(2026, 11, 15)),
            ),
        )

        assertEquals(listOf(LocalDate.of(2026, 11, 15), null), groups.map { it.date })
        assertEquals(listOf("dated"), groups[0].entries.map { it.headline })
        assertEquals(listOf("undated"), groups[1].entries.map { it.headline })
    }

    @Test
    fun `group keeps undated entries stable and together`() {
        val groups = AgendaDays.group(
            listOf(entry("u1", null), entry("u2", null)),
        )

        assertEquals(1, groups.size)
        assertNull(groups.single().date)
        assertEquals(listOf("u1", "u2"), groups.single().entries.map { it.headline })
    }

    @Test
    fun `group of empty list is empty`() {
        assertTrue(AgendaDays.group(emptyList()).isEmpty())
    }

    // ------------------------------------------------------------------
    // header (FR-B2)
    // ------------------------------------------------------------------

    @Test
    fun `header ru includes full date and iso week`() {
        assertEquals(
            "Воскресенье, 15 ноября 2026 W46",
            AgendaDays.header(LocalDate.of(2026, 11, 15), Locale.forLanguageTag("ru")),
        )
    }

    @Test
    fun `header en capitalizes the weekday`() {
        assertEquals(
            "Sunday, 15 November 2026 W46",
            AgendaDays.header(LocalDate.of(2026, 11, 15), Locale.ENGLISH),
        )
    }

    @Test
    fun `header pads the iso week and handles year boundary`() {
        assertEquals(
            "Thursday, 1 January 2026 W01",
            AgendaDays.header(LocalDate.of(2026, 1, 1), Locale.ENGLISH),
        )
    }

    // ------------------------------------------------------------------
    // weekHeader (S-055 FR-W1)
    // ------------------------------------------------------------------

    @Test
    fun `week header follows the emacs aligned date format`() {
        assertEquals(
            "Saturday    5 December 2026 W49",
            AgendaDays.weekHeader(LocalDate.of(2026, 12, 5), Locale.ENGLISH, withWeek = true),
        )
        assertEquals(
            "Sunday      6 December 2026",
            AgendaDays.weekHeader(LocalDate.of(2026, 12, 6), Locale.ENGLISH, withWeek = false),
        )
    }

    @Test
    fun `week header uses the locale month names`() {
        // Пропуски, а не перевод: ширина `%-10s` считается в символах строки.
        val header = AgendaDays.weekHeader(LocalDate.of(2026, 12, 5), Locale.forLanguageTag("ru"), true)
        assertTrue(header.startsWith("Суббота"))
        assertTrue(header.contains(" 5 декабря 2026"))
        assertTrue(header.endsWith(" W49"))
        // `%-10s` + space + `%2d`: the digit sits in the second day cell.
        assertEquals(AgendaDays.WEEKDAY_WIDTH + 2, header.indexOf("5 "))
    }

    @Test
    fun `week header pads a one digit day and a short month name`() {
        val header = AgendaDays.weekHeader(LocalDate.of(2026, 1, 1), Locale.ENGLISH, false)
        assertEquals("Thursday    1 January 2026", header)
    }

    // ------------------------------------------------------------------
    // weekLeader (S-055 FR-R3)
    // ------------------------------------------------------------------

    @Test
    fun `week leader prints Scheduled and Deadline on the task day`() {
        val today = LocalDate.of(2026, 12, 5)
        assertEquals("Scheduled:  ", AgendaDays.weekLeader(entry("s", today, AgendaDateKind.SCHEDULED), today)?.text)
        assertEquals("Deadline:   ", AgendaDays.weekLeader(entry("d", today, AgendaDateKind.DEADLINE), today)?.text)
        assertEquals(OrgFace.SCHED, AgendaDays.weekLeader(entry("s", today, AgendaDateKind.SCHEDULED), today)?.face)
    }

    @Test
    fun `week leader counts elapsed days for overdue rows`() {
        val today = LocalDate.of(2026, 12, 5)
        val scheduled = AgendaDays.weekLeader(
            entry("past", LocalDate.of(2026, 2, 3), AgendaDateKind.SCHEDULED),
            today,
        )
        assertEquals("Sched.305x:  ", scheduled?.text)
        assertEquals(OrgFace.WARNING, scheduled?.face)
        // `Sched.%2dx:` keeps the two-digit field, a long overdue counter grows.
        assertEquals("Sched. 1x:  ", AgendaDays.weekLeader(entry("p", today.minusDays(1)), today)?.text)
        assertEquals(
            " 2 d. ago:  ",
            AgendaDays.weekLeader(entry("d", today.minusDays(2), AgendaDateKind.DEADLINE), today)?.text,
        )
    }

    @Test
    fun `week leader warns ahead of a future deadline`() {
        val today = LocalDate.of(2026, 12, 5)
        assertEquals(
            "In   3 d.:  ",
            AgendaDays.weekLeader(entry("f", today.plusDays(3), AgendaDateKind.DEADLINE), today)?.text,
        )
        assertNull(AgendaDays.weekLeader(entry("f", today.plusDays(3), AgendaDateKind.SCHEDULED), today))
    }

    @Test
    fun `week leader is absent for body dated and unknown kind rows`() {
        val today = LocalDate.of(2026, 12, 5)
        // Emacs prints no leader for a row without SCHEDULED/DEADLINE; an
        // engine row has no kind at all (S-055 §8, review D-3).
        assertNull(AgendaDays.weekLeader(entry("b", today, AgendaDateKind.BODY), today))
        assertNull(AgendaDays.weekLeader(entry("b", today.minusDays(2), AgendaDateKind.BODY), today))
        assertNull(AgendaDays.weekLeader(entry("e", null, null), today))
        assertNull(AgendaDays.weekLeader(entry("legacy", today, null), today))
        // An overdue engine row still gets the scheduled warning: the row must
        // be visible as a warning, only its own-day label is dropped.
        assertEquals("Sched. 2x:  ", AgendaDays.weekLeader(entry("old", today.minusDays(2), null), today)?.text)
    }

    // ------------------------------------------------------------------
    // overdueSuffix (FR-D1, TC-5)
    // ------------------------------------------------------------------

    @Test
    fun `scheduled suffix counts days plus one`() {
        val suffix = AgendaDays.overdueSuffix(
            entry("s", LocalDate.of(2026, 11, 10), AgendaDateKind.SCHEDULED),
            today = LocalDate.of(2026, 11, 15),
        )

        assertEquals("Sched. 6x: <2026-11-10 Tue>", suffix?.text)
        assertEquals(OrgFace.SCHED, suffix?.face)
    }

    @Test
    fun `tc5 long overdue scheduled uses the formula`() {
        // days between 2020-01-01 and 2026-11-15 = 2510, so N = 2510 + 1.
        val suffix = AgendaDays.overdueSuffix(
            entry("old", LocalDate.of(2020, 1, 1), AgendaDateKind.SCHEDULED),
            today = LocalDate.of(2026, 11, 15),
        )

        assertEquals("Sched. 2511x: <2020-01-01 Wed>", suffix?.text)
    }

    @Test
    fun `deadline suffix prints minus days count`() {
        val suffix = AgendaDays.overdueSuffix(
            entry("d", LocalDate.of(2026, 11, 12), AgendaDateKind.DEADLINE),
            today = LocalDate.of(2026, 11, 15),
        )

        assertEquals("-3d.: <2026-11-12 Thu>", suffix?.text)
        assertEquals(OrgFace.WARNING, suffix?.face)
    }

    @Test
    fun `unknown kind falls back to the scheduled suffix`() {
        val suffix = AgendaDays.overdueSuffix(
            entry("legacy", LocalDate.of(2026, 11, 14), dateKind = null),
            today = LocalDate.of(2026, 11, 15),
        )

        assertEquals("Sched. 2x: <2026-11-14 Sat>", suffix?.text)
        assertEquals(OrgFace.SCHED, suffix?.face)
    }

    @Test
    fun `body kind has no overdue suffix (T-305)`() {
        // Emacs takes overdue from scheduled/deadline only: a body timestamp
        // dates the row but never makes it overdue, so no `Sched. Nx:`.
        val suffix = AgendaDays.overdueSuffix(
            entry("body", LocalDate.of(2026, 11, 14), AgendaDateKind.BODY),
            today = LocalDate.of(2026, 11, 15),
        )

        assertNull(suffix)
    }

    @Test
    fun `no suffix for today future or undated entries`() {
        val today = LocalDate.of(2026, 11, 15)

        assertNull(AgendaDays.overdueSuffix(entry("t", today), today))
        assertNull(AgendaDays.overdueSuffix(entry("f", today.plusDays(3)), today))
        assertNull(AgendaDays.overdueSuffix(entry("n", null), today))
    }

    private fun entry(
        headline: String,
        date: LocalDate?,
        dateKind: AgendaDateKind? = null,
    ): AgendaEntry = AgendaEntry(
        headline = headline,
        filePath = "agenda.org",
        startLine = 0,
        dueDate = date,
        todoKeyword = "TODO",
        isOverdue = date != null && date.isBefore(LocalDate.of(2026, 11, 15)),
        isToday = date == LocalDate.of(2026, 11, 15),
        isThisWeek = false,
        dateKind = dateKind,
    )
}
