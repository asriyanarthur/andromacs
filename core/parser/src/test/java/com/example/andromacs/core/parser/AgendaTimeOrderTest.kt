package com.example.andromacs.core.parser

import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Day ordering of timed vs untimed agenda rows (S-039 FR-A3, T-218). */
class AgendaTimeOrderTest {

    private val today = LocalDate.of(2026, 11, 16)

    @Test
    fun `timed rows go first by start time then untimed keep input order (TC-5)`() {
        val input = listOf(
            entry("A", start = null),
            entry("B", start = LocalTime.of(10, 0)),
            entry("C", start = LocalTime.of(9, 0)),
            entry("D", start = null),
            entry("E", start = LocalTime.of(9, 0)),
        )

        assertEquals(
            listOf("C", "E", "B", "A", "D"),
            AgendaTimeOrder.orderDay(input).map { it.headline },
        )
    }

    @Test
    fun `empty input yields an empty list`() {
        assertEquals(emptyList<AgendaEntry>(), AgendaTimeOrder.orderDay(emptyList()))
    }

    @Test
    fun `all untimed rows keep the input order (TC-6)`() {
        val input = listOf(
            entry("Z", start = null),
            entry("A", start = null),
            entry("M", start = null),
        )

        assertEquals(
            listOf("Z", "A", "M"),
            AgendaTimeOrder.orderDay(input).map { it.headline },
        )
    }

    @Test
    fun `all timed rows are sorted ascending`() {
        val input = listOf(
            entry("late", start = LocalTime.of(18, 30)),
            entry("early", start = LocalTime.of(8, 0)),
            entry("mid", start = LocalTime.of(12, 0)),
        )

        assertEquals(
            listOf("early", "mid", "late"),
            AgendaTimeOrder.orderDay(input).map { it.headline },
        )
    }

    @Test
    fun `equal start times keep the input order (stable)`() {
        val input = listOf(
            entry("first", start = LocalTime.of(9, 0)),
            entry("second", start = LocalTime.of(9, 0)),
            entry("third", start = LocalTime.of(9, 0)),
        )

        assertEquals(
            listOf("first", "second", "third"),
            AgendaTimeOrder.orderDay(input).map { it.headline },
        )
    }

    @Test
    fun `undated rows are not reordered (TC-6)`() {
        val input = listOf(
            entry("no date 1", start = null, due = null),
            entry("no date 2", start = null, due = null),
        )

        assertEquals(
            listOf("no date 1", "no date 2"),
            AgendaTimeOrder.orderDay(input).map { it.headline },
        )
        assertEquals(
            listOf("no date 1", "no date 2"),
            AgendaDays.group(input).single().entries.map { it.headline },
        )
    }

    @Test
    fun `end time is carried through untouched`() {
        val input = listOf(
            entry("range", start = LocalTime.of(9, 0), end = LocalTime.of(10, 30)),
            entry("point", start = LocalTime.of(11, 0)),
        )

        val ordered = AgendaTimeOrder.orderDay(input)

        assertEquals(listOf("range", "point"), ordered.map { it.headline })
        assertEquals(LocalTime.of(9, 0), ordered[0].startTime)
        assertEquals(LocalTime.of(10, 30), ordered[0].endTime)
        assertEquals(LocalTime.of(11, 0), ordered[1].startTime)
        assertNull(ordered[1].endTime)
    }

    private fun entry(
        title: String,
        start: LocalTime?,
        end: LocalTime? = null,
        due: LocalDate? = today,
    ) = AgendaEntry(
        headline = title,
        filePath = "a.org",
        startLine = 0,
        dueDate = due,
        todoKeyword = "TODO",
        isOverdue = false,
        isToday = due == today,
        isThisWeek = due != null,
        startTime = start,
        endTime = end,
    )
}
