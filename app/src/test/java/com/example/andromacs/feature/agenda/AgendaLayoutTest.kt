package com.example.andromacs.feature.agenda

import com.example.andromacs.core.parser.AgendaDayGroup
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSection
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Layout order and cursor movement of the agenda (S-053 FR-1/FR-2, T-288). */
class AgendaLayoutTest {

    private val today = LocalDate.of(2026, 3, 10)
    private val tomorrow = today.plusDays(1)

    private fun entry(
        file: String = "a.org",
        line: Int = 1,
        due: LocalDate? = today,
        start: LocalTime? = null,
        end: LocalTime? = null,
        title: String = "rink",
    ) = AgendaEntry(
        headline = title,
        filePath = file,
        startLine = line,
        dueDate = due,
        todoKeyword = "TODO",
        isOverdue = false,
        isToday = due == today,
        isThisWeek = due != null,
        startTime = start,
        endTime = end,
    )

    private fun state(
        groups: AgendaGroups,
        mode: AgendaViewMode,
        collapsed: Set<AgendaSection> = emptySet(),
        cursor: String? = null,
    ) = AgendaUiState(
        viewMode = mode,
        groups = groups,
        loading = false,
        collapsedSections = collapsed,
        today = today,
        cursorKey = cursor,
    )

    @Test
    fun dates_rendersDayHeadersAndRowsInGroupOrder() {
        val groups = AgendaGroups(
            today = listOf(entry(line = 1), entry(line = 2)),
            thisWeek = listOf(entry(line = 3, due = tomorrow)),
        )
        val items = AgendaLayout.items(state(groups, AgendaViewMode.DATES))

        assertEquals(
            listOf(
                "dates-day-$today",
                "dates-$today-a.org:1",
                "dates-$today-a.org:2",
                "dates-day-$tomorrow",
                "dates-$tomorrow-a.org:3",
            ),
            items.map { it.key },
        )
        assertTrue(items.all { it is AgendaLayoutItem.DayHeader || it is AgendaLayoutItem.Row })
    }

    @Test
    fun dates_timeColumnWidensToTheLongestRowOfTheDay() {
        val groups = AgendaGroups(
            today = listOf(
                entry(line = 1, start = LocalTime.of(9, 0)),
                entry(line = 2, start = LocalTime.of(14, 30), end = LocalTime.of(16, 0)),
            ),
        )
        val rows = AgendaLayout.items(state(groups, AgendaViewMode.DATES))
            .filterIsInstance<AgendaLayoutItem.Row>()

        assertEquals(listOf("9:00", "14:30-16:00"), rows.map { it.timeText })
        // «14:30-16:00» is 11 chars, «9:00» is padded by the screen to the same width.
        assertEquals(listOf(11, 11), rows.map { it.timeColumnChars })
    }

    @Test
    fun week_hasSectionHeadersAndDayHeaders() {
        val groups = AgendaGroups(today = listOf(entry(line = 1)))
        val items = AgendaLayout.items(state(groups, AgendaViewMode.WEEK))

        assertEquals(
            listOf(
                "section-${AgendaSection.TODAY}",
                "day-${AgendaSection.TODAY}-$today",
                "${AgendaSection.TODAY.name}-$today-a.org:1",
            ),
            items.map { it.key },
        )
    }

    @Test
    fun list_hasSectionHeadersButNoDayHeaders() {
        val groups = AgendaGroups(today = listOf(entry(line = 1)))
        val items = AgendaLayout.items(state(groups, AgendaViewMode.LIST))

        assertEquals(
            listOf(
                "section-${AgendaSection.TODAY}",
                "${AgendaSection.TODAY.name}-$today-a.org:1",
            ),
            items.map { it.key },
        )
    }

    @Test
    fun collapsedSectionKeepsHeaderAndHidesItsRows() {
        val groups = AgendaGroups(today = listOf(entry(line = 1)))
        val items = AgendaLayout.items(
            state(groups, AgendaViewMode.WEEK, collapsed = setOf(AgendaSection.TODAY)),
        )

        assertEquals(listOf("section-${AgendaSection.TODAY}"), items.map { it.key })
        assertTrue((items.single() as AgendaLayoutItem.SectionHeader).collapsed)
    }

    @Test
    fun emptyAgendaHasNoItems() {
        assertTrue(AgendaLayout.items(state(AgendaGroups(), AgendaViewMode.DATES)).isEmpty())
        assertTrue(AgendaLayout.items(state(AgendaGroups(), AgendaViewMode.WEEK)).isEmpty())
    }

    @Test
    fun sectionsKeepCanonicalOrder() {
        val groups = AgendaGroups(
            overdue = listOf(entry(line = 1, due = today.minusDays(3))),
            today = listOf(entry(line = 2)),
            thisWeek = listOf(entry(line = 3, due = tomorrow)),
            noDate = listOf(entry(line = 4, due = null)),
        )
        val sections = AgendaLayout.items(state(groups, AgendaViewMode.LIST))
            .filterIsInstance<AgendaLayoutItem.SectionHeader>()
            .map { it.section }

        assertEquals(
            listOf(
                AgendaSection.OVERDUE,
                AgendaSection.TODAY,
                AgendaSection.THIS_WEEK,
                AgendaSection.NO_DATE,
            ),
            sections,
        )
    }

    // ---- Cursor ---------------------------------------------------------

    private fun rowsOf(vararg keys: String): List<AgendaLayoutItem> = keys.mapIndexed { index, key ->
        AgendaLayoutItem.Row(
            key = key,
            entry = entry(line = index + 1),
            section = null,
            timeText = "",
            timeColumnChars = 0,
        )
    }

    @Test
    fun cursor_firstPressLandsOnFirstOrLastRow() {
        val items = listOf(
            AgendaLayoutItem.DayHeader("dates-day-$today", today),
            *rowsOf("k1", "k2", "k3").toTypedArray(),
        )

        val forward = AgendaCursor.move(items, null, +1)
        val backward = AgendaCursor.move(items, null, -1)

        assertEquals("k1", forward.key)
        assertFalse(forward.boundary)
        assertEquals("k3", backward.key)
        assertFalse(backward.boundary)
    }

    @Test
    fun cursor_stepsRowByRowSkippingHeaders() {
        val items = listOf(
            AgendaLayoutItem.DayHeader("h1", today),
            *rowsOf("k1", "k2").toTypedArray(),
            AgendaLayoutItem.DayHeader("h2", tomorrow),
            *rowsOf("k3").toTypedArray(),
        )

        assertEquals("k2", AgendaCursor.move(items, "k1", +1).key)
        assertEquals("k3", AgendaCursor.move(items, "k2", +1).key)
        assertEquals("k2", AgendaCursor.move(items, "k3", -1).key)
    }

    @Test
    fun cursor_stopsAtBoundariesWithoutWrapping() {
        val items = rowsOf("k1", "k2")

        val bottom = AgendaCursor.move(items, "k2", +1)
        val top = AgendaCursor.move(items, "k1", -1)

        assertEquals("k2", bottom.key)
        assertTrue(bottom.boundary)
        assertEquals("k1", top.key)
        assertTrue(top.boundary)
    }

    @Test
    fun cursor_unknownKeyFallsBackToEdge() {
        val items = rowsOf("k1", "k2")

        assertEquals("k1", AgendaCursor.move(items, "gone", +1).key)
        assertEquals("k2", AgendaCursor.move(items, "gone", -1).key)
    }

    @Test
    fun cursor_emptyListYieldsNull() {
        val result = AgendaCursor.move(emptyList(), "k1", +1)

        assertNull(result.key)
        assertTrue(result.boundary)
    }

    @Test
    fun reanchor_keepsKeyWhenRowStillExists() {
        val items = rowsOf("today-a.org:1", "today-a.org:2")

        assertEquals("today-a.org:2", AgendaCursor.reanchor(items, "today-a.org:2", 0))
    }

    @Test
    fun reanchor_followsEntryIntoAnotherSection() {
        val next = listOf(
            AgendaLayoutItem.Row(
                key = "${AgendaSection.TODAY.name}-a.org:7",
                entry = entry(line = 7),
                section = AgendaSection.TODAY,
                timeText = "",
                timeColumnChars = 0,
            ),
            AgendaLayoutItem.Row(
                key = "${AgendaSection.THIS_WEEK.name}-a.org:8",
                entry = entry(line = 8, due = tomorrow),
                section = AgendaSection.THIS_WEEK,
                timeText = "",
                timeColumnChars = 0,
            ),
        )

        val key = AgendaCursor.reanchor(next, "dates-a.org:8", previousIndex = 0)

        assertEquals("${AgendaSection.THIS_WEEK.name}-a.org:8", key)
    }

    @Test
    fun reanchor_clampsByIndexWhenRowIsGone() {
        val next = rowsOf("k1", "k2", "k3")

        assertEquals("k3", AgendaCursor.reanchor(next, "gone", previousIndex = 9))
        assertEquals("k1", AgendaCursor.reanchor(next, "gone", previousIndex = 0))
    }

    @Test
    fun identity_stripsViewAndSectionPrefixes() {
        assertEquals("a.org:12", AgendaLayout.identityOf("dates-a.org:12"))
        assertEquals(
            "dir-with-dash/a.org:12",
            AgendaLayout.identityOf(
                "${AgendaSection.THIS_WEEK.name}-2026-03-10-dir-with-dash/a.org:12",
            ),
        )
        assertEquals("raw.org:1", AgendaLayout.identityOf("raw.org:1"))
    }

    @Test
    fun layout_coversEveryRenderedRowOnce() {
        // Инвариант FR-1: ни одна строка модели не потеряна и не задвоена.
        val groups = AgendaGroups(
            overdue = listOf(entry(line = 1, due = today.minusDays(2))),
            today = listOf(entry(line = 2), entry(line = 3)),
            thisWeek = listOf(entry(line = 4, due = tomorrow)),
        )
        for (mode in AgendaViewMode.entries) {
            val rows = AgendaLayout.items(state(groups, mode))
                .filterIsInstance<AgendaLayoutItem.Row>()
            val expected = when (mode) {
                // OVERDUE свёрнут по умолчанию? Здесь он развёрнут — считаем все
                // датированные строки; DATES собирает из dateGroups.
                AgendaViewMode.DATES -> 4
                AgendaViewMode.WEEK, AgendaViewMode.LIST -> 4
            }
            assertEquals(mode.name, expected, rows.size)
            assertEquals(mode.name, rows.size, rows.map { it.key }.toSet().size)
        }
    }

    @Test
    fun dayGroupsDriveDatesRowOrder() {
        // DATES должна уважать предустановленный порядок dateGroups (просрочка
        // в дне сегодня — перед сегодняшними), а не пересортировывать.
        val groups = AgendaGroups(
            overdue = listOf(entry(line = 1, due = today.minusDays(2))),
            today = listOf(entry(line = 2)),
        )
        val keys = AgendaLayout.items(state(groups, AgendaViewMode.DATES))
            .filterIsInstance<AgendaLayoutItem.Row>()
            .map { it.key }

        // Ключ несёт день ГРУППЫ (D-1): просрочка рисуется в дне today
        // (так её кладёт AgendaPresentation), поэтому оба ключа — с today.
        assertEquals(
            listOf("dates-$today-a.org:1", "dates-$today-a.org:2"),
            keys,
        )
    }

    @Test
    fun sectionTimedOrderUsesTimeOfDay() {
        val groups = AgendaGroups(
            today = listOf(
                entry(line = 1, start = LocalTime.of(15, 0)),
                entry(line = 2, start = LocalTime.of(9, 0)),
            ),
        )
        val rows = AgendaLayout.items(state(groups, AgendaViewMode.LIST))
            .filterIsInstance<AgendaLayoutItem.Row>()

        assertEquals(listOf("9:00", "15:00"), rows.map { it.timeText })
    }
}
