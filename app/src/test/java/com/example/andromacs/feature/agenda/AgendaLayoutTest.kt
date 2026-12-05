package com.example.andromacs.feature.agenda

import com.example.andromacs.core.parser.AgendaDateKind
import com.example.andromacs.core.parser.AgendaDayGroup
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSection
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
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
        kind: AgendaDateKind? = AgendaDateKind.SCHEDULED,
    ) = AgendaEntry(
        headline = title,
        filePath = file,
        startLine = line,
        dueDate = due,
        todoKeyword = "TODO",
        isOverdue = false,
        isToday = due == today,
        isThisWeek = due != null,
        dateKind = kind,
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
    fun cursor_isAdjacentRowStepComparesRowsNotItems() {
        val groups = AgendaGroups(
            today = listOf(
                entry(line = 1, start = LocalTime.of(9, 0)),
                entry(line = 2, start = LocalTime.of(15, 0)),
            ),
        )
        val items = AgendaLayout.items(
            state(groups, AgendaViewMode.DATES).copy(now = LocalTime.of(13, 15)),
        )
        val keys = AgendaCursor.rowKeys(items)
        assertEquals(2, keys.size)

        // T-307: the rows are neighbours, but the hour lines and `now` between
        // them make the item index jump by far more than one. This explicitly
        // excludes the old (defective) item-index predicate.
        val firstItem = AgendaCursor.itemIndexOf(items, keys[0])
        val secondItem = AgendaCursor.itemIndexOf(items, keys[1])
        assertTrue(
            "grid must separate the rows in the item list: $firstItem vs $secondItem",
            abs(secondItem - firstItem) > 1,
        )

        // Neighbouring rows separated by many grid items: still a single step.
        assertTrue(AgendaCursor.isAdjacentRowStep(items, keys[0], keys[1]))
        assertTrue(AgendaCursor.isAdjacentRowStep(items, keys[1], keys[0]))
        // Same row / unknown / null are not steps.
        assertFalse(AgendaCursor.isAdjacentRowStep(items, keys[0], keys[0]))
        assertFalse(AgendaCursor.isAdjacentRowStep(items, keys[0], null))
        assertFalse(AgendaCursor.isAdjacentRowStep(items, null, keys[0]))
        assertFalse(AgendaCursor.isAdjacentRowStep(items, "nope", keys[0]))
    }

    @Test
    fun cursor_shouldScrollOnlyFollowsAStepToANeighbouringRow() {
        // T-307 / AC-1: the screen's auto-scroll decision is a pure function,
        // so this test covers the real rule, not just the geometry.
        val groups = AgendaGroups(
            today = listOf(
                entry(line = 1, start = LocalTime.of(9, 0)),
                entry(line = 2, start = LocalTime.of(15, 0)),
                entry(line = 3, start = LocalTime.of(19, 0)),
            ),
        )
        val items = AgendaLayout.items(
            state(groups, AgendaViewMode.DATES).copy(now = LocalTime.of(13, 15)),
        )
        val keys = AgendaCursor.rowKeys(items)
        assertEquals(3, keys.size)

        // A step across the time grid scrolls in both directions.
        assertTrue(AgendaCursor.shouldScroll(items, keys[0], keys[1]))
        assertTrue(AgendaCursor.shouldScroll(items, keys[1], keys[0]))
        assertTrue(AgendaCursor.shouldScroll(items, keys[1], keys[2]))
        // Entering the screen / reloading / a filtered-out row: no scroll.
        assertFalse(AgendaCursor.shouldScroll(items, null, keys[0]))
        assertFalse(AgendaCursor.shouldScroll(items, keys[0], null))
        assertFalse(AgendaCursor.shouldScroll(items, "gone", keys[0]))
        assertFalse(AgendaCursor.shouldScroll(items, keys[0], "gone"))
        // A rebuilt list that jumps over a row does not scroll.
        assertFalse(AgendaCursor.shouldScroll(items, keys[0], keys[2]))
        // The same row is not a move.
        assertFalse(AgendaCursor.shouldScroll(items, keys[1], keys[1]))
    }

    @Test
    fun cursor_aJumpAcrossRebuildIsNotAStep() {
        // Reload/view change moves the cursor far away: no scrolling then.
        val groups = AgendaGroups(
            today = listOf(entry(line = 1), entry(line = 2), entry(line = 3)),
        )
        val items = AgendaLayout.items(state(groups, AgendaViewMode.DATES))
        val keys = AgendaCursor.rowKeys(items)

        assertFalse(AgendaCursor.isAdjacentRowStep(items, keys[0], keys[2]))
        assertFalse(AgendaCursor.shouldScroll(items, keys[0], keys[2]))
    }

    @Test
    fun dates_pastBodyRowIsNotPrintedOnTheTodayLine() {
        // T-305: Emacs takes overdue from scheduled/deadline only; a past body
        // timestamp stays outside the current window and must not appear on
        // today's line (the dogfood bug).
        val groups = AgendaGroups(
            pastBody = listOf(entry(line = 9, due = today.minusDays(2500), kind = AgendaDateKind.BODY)),
            today = listOf(entry(line = 1)),
        )
        val items = AgendaLayout.items(state(groups, AgendaViewMode.DATES))

        val keys = items.filterIsInstance<AgendaLayoutItem.Row>().map { it.key }
        assertEquals(listOf("dates-$today-a.org:1"), keys)
        assertTrue(items.none { it.key == "dates-$today-a.org:9" })
    }

    @Test
    fun dates_pastBodyRowIsShownUnderItsOwnDateInAShiftedWindow() {
        // ... and it is still a dated row: a window containing its date prints
        // it under that day, with no leader (Emacs parity).
        //
        // Known limitation (T-305 review D-5): the repeater is not expanded, so
        // `<2019-08-29 +1y>` stands under 2019-08-29 while Emacs prints its
        // nearest occurrence; recorded in OPEN-QUESTIONS as OQ-S031-3.
        val date = today.minusDays(14)
        val windowOffset = -2
        val groups = AgendaGroups(
            pastBody = listOf(entry(line = 9, due = date, kind = AgendaDateKind.BODY)),
        )
        val items = AgendaLayout.items(
            state(groups, AgendaViewMode.DATES).copy(weekOffset = windowOffset),
        )

        val row = items.filterIsInstance<AgendaLayoutItem.Row>().single()
        assertEquals("dates-$date-a.org:9", row.key)
        assertEquals("", row.leader)
    }

    @Test
    fun dates_rendersAllSevenDayHeadersAndRowsInGroupOrder() {
        // S-055 FR-W2: the week view prints every day of the window, even an
        // empty one; a day with rows keeps them right under its header.
        val groups = AgendaGroups(
            today = listOf(entry(line = 1), entry(line = 2)),
            thisWeek = listOf(entry(line = 3, due = tomorrow)),
        )
        val items = AgendaLayout.items(state(groups, AgendaViewMode.DATES))

        val headers = items.filterIsInstance<AgendaLayoutItem.DayHeader>()
        assertEquals((0L until 7L).map { today.plusDays(it) }, headers.map { it.date })
        // ISO week tag only on the first day of the window (S-055 FR-W2).
        assertEquals(listOf(true, false, false, false, false, false, false), headers.map { it.withWeek })
        assertEquals(listOf(true, false, false, false, false, false, false), headers.map { it.isToday })
        // Rows follow the header of their own day, in the presentation order.
        assertEquals(
            listOf(
                "dates-day-$today",
                "dates-$today-a.org:1",
                "dates-$today-a.org:2",
                "dates-day-$tomorrow",
                "dates-$tomorrow-a.org:3",
            ),
            items.take(5).map { it.key },
        )
    }

    @Test
    fun dates_addsTheTimeGridOfTodayOnlyWhenTheWeekHasTimedRows() {
        // S-055 FR-G3: grid + `now` only on today and only with timed rows.
        val groups = AgendaGroups(
            today = listOf(entry(line = 1, start = LocalTime.of(9, 0))),
        )
        val items = AgendaLayout.items(
            state(groups, AgendaViewMode.DATES).copy(now = LocalTime.of(13, 15)),
        )
        val gridHours = items.filterIsInstance<AgendaLayoutItem.GridHour>()
        assertEquals(AgendaWeekText.GRID_HOURS, gridHours.map { it.hour })
        val now = items.filterIsInstance<AgendaLayoutItem.NowLine>().single()
        assertEquals("dates-now-$today", now.key)
        assertTrue(now.text.contains("13:15......"))
        // The 9:00 row sits between the 8:00 and 10:00 hour lines.
        val keys = items.map { it.key }
        val rowIndex = keys.indexOf("dates-$today-a.org:1")
        assertTrue(rowIndex > keys.indexOf("dates-grid-$today-0800"))
        assertTrue(rowIndex < keys.indexOf("dates-grid-$today-1000"))
    }

    @Test
    fun dates_overdueRowsShowOnlyTheLeaderWithoutTheTimeCell() {
        // Emacs prints the time column of a row on its own day only: an
        // overdue timed row carries `Sched. Nx:` and no `10:00......`.
        val groups = AgendaGroups(
            overdue = listOf(
                entry(line = 1, due = today.minusDays(4), start = LocalTime.of(10, 0)),
            ),
            today = listOf(entry(line = 2)),
        )
        val rows = AgendaLayout.items(state(groups, AgendaViewMode.DATES))
            .filterIsInstance<AgendaLayoutItem.Row>()

        val overdue = rows.single { it.entry.startLine == 1 }
        assertEquals("", overdue.timeCell)
        assertEquals("Sched. 4x:  ", overdue.leader)
        val ownDay = rows.single { it.entry.startLine == 2 }
        assertEquals("", ownDay.timeCell)
    }

    @Test
    fun dates_gridNeedsATimedRowOnItsOwnDay() {
        // `require-timed`: an overdue timed row alone does not open the grid.
        val groups = AgendaGroups(
            overdue = listOf(
                entry(line = 1, due = today.minusDays(4), start = LocalTime.of(10, 0)),
            ),
        )
        val items = AgendaLayout.items(
            state(groups, AgendaViewMode.DATES).copy(now = LocalTime.of(13, 15)),
        )
        assertTrue(items.none { it is AgendaLayoutItem.GridHour || it is AgendaLayoutItem.NowLine })
    }

    @Test
    fun dates_overdueRowsKeepDateOrderWithTheGridOn() {
        // S-055 review D-1, checked against a live `org-agenda`: the timed rows
        // of TODAY open the grid (they come first), then every untimed row
        // follows in date order — an untimed overdue row must not be pushed
        // below a timed overdue one, and a timed overdue row is not a slot.
        val groups = AgendaGroups(
            overdue = listOf(
                entry(line = 1, due = today.minusDays(4)),
                entry(line = 2, due = today.minusDays(1), start = LocalTime.of(10, 0)),
            ),
            today = listOf(entry(line = 3, start = LocalTime.of(15, 0))),
        )
        val rows = AgendaLayout.items(
            state(groups, AgendaViewMode.DATES).copy(now = LocalTime.of(13, 15)),
        ).filterIsInstance<AgendaLayoutItem.Row>()

        assertEquals(
            listOf("a.org:3", "a.org:1", "a.org:2"),
            rows.map { "${it.entry.filePath}:${it.entry.startLine}" },
        )
        // The timed overdue row is NOT a grid slot: it has no time cell.
        assertEquals("", rows[2].timeCell)
        // `diff = today - date` = 1 day for the 1204 row (Emacs counter).
        assertEquals("Sched. 1x:  ", rows[2].leader)
    }

    @Test
    fun dates_gridNeedsATimedRowOfTodayNotJustOfTheWeek() {
        // S-055 review D-2: `require-timed` is per day — a timed row in the
        // window's future day does not open today's grid.
        val groups = AgendaGroups(
            thisWeek = listOf(entry(line = 2, due = today.plusDays(1), start = LocalTime.of(9, 0))),
        )
        val items = AgendaLayout.items(
            state(groups, AgendaViewMode.DATES).copy(now = LocalTime.of(13, 15)),
        )
        assertTrue(items.none { it is AgendaLayoutItem.GridHour || it is AgendaLayoutItem.NowLine })
        // The future row still shows its own time cell.
        val row = items.filterIsInstance<AgendaLayoutItem.Row>().single()
        assertEquals(" 9:00......", row.timeCell)
    }

    @Test
    fun dates_gridWithoutNowWhenTheClockIsUnknown() {
        // `now == null` (no clock injected): hour lines only, no `now` line.
        val groups = AgendaGroups(today = listOf(entry(line = 1, start = LocalTime.of(9, 0))))
        val items = AgendaLayout.items(state(groups, AgendaViewMode.DATES))

        assertEquals(AgendaWeekText.GRID_HOURS.size, items.count { it is AgendaLayoutItem.GridHour })
        assertTrue(items.none { it is AgendaLayoutItem.NowLine })
    }

    @Test
    fun dates_nowAtAGridHourSitsAfterTheLine() {
        // Ordering contract: row → hour line → `now` at an equal time.
        val groups = AgendaGroups(today = listOf(entry(line = 1, start = LocalTime.of(14, 0))))
        val items = AgendaLayout.items(
            state(groups, AgendaViewMode.DATES).copy(now = LocalTime.of(14, 0)),
        )
        val keys = items.map { it.key }

        assertEquals(
            "dates-grid-$today-1400",
            keys[keys.indexOf("dates-$today-a.org:1") + 1],
        )
        // `now` follows the hour line of the same time (`row → line → now`).
        val nowIndex = keys.indexOf("dates-now-$today")
        assertTrue(nowIndex > 0)
        assertEquals("dates-grid-$today-1400", keys[nowIndex - 1])
        assertTrue(keys.indexOf("dates-grid-$today-1600") > nowIndex)
    }

    @Test
    fun dates_gridIsSkippedWithoutTimedRowsAndOnShiftedWeeks() {
        val untimed = AgendaGroups(today = listOf(entry(line = 1)))
        val plain = AgendaLayout.items(state(untimed, AgendaViewMode.DATES))
        assertTrue(plain.none { it is AgendaLayoutItem.GridHour || it is AgendaLayoutItem.NowLine })

        val timed = AgendaGroups(thisWeek = listOf(entry(line = 2, due = today.plusDays(7), start = LocalTime.of(9, 0))))
        val shifted = AgendaLayout.items(
            state(timed, AgendaViewMode.DATES).copy(weekOffset = 1),
        )
        assertTrue(shifted.none { it is AgendaLayoutItem.GridHour || it is AgendaLayoutItem.NowLine })
        assertTrue(shifted.any { it is AgendaLayoutItem.Row })
    }

    @Test
    fun dates_rowsCarryTheWeekColumns() {
        // S-055 FR-R1/R3: window-wide category width and the Emacs leader.
        val groups = AgendaGroups(
            overdue = listOf(entry(file = "large-edit.org", line = 1, due = today.minusDays(306))),
            today = listOf(entry(line = 2, start = LocalTime.of(12, 0))),
        )
        val rows = AgendaLayout.items(state(groups, AgendaViewMode.DATES))
            .filterIsInstance<AgendaLayoutItem.Row>()

        val overdue = rows.single { it.entry.filePath == "large-edit.org" }
        val todayRow = rows.single { it.entry.filePath == "a.org" }
        // The timed row goes into the grid, the untimed overdue one follows it
        // (Emacs prints untimed rows below the hour lines).
        assertEquals(listOf("a.org:2", "large-edit.org:1"), rows.map { "${it.entry.filePath}:${it.entry.startLine}" })
        assertTrue(rows.all { it.categoryWidth == "large-edit:".length })
        assertEquals("Sched.306x:  ", overdue.leader)
        assertEquals("", overdue.timeCell)
        assertEquals("Scheduled:  ", todayRow.leader)
        assertEquals("12:00......", todayRow.timeCell)
    }

    @Test
    fun dates_timeCellsFollowTheEmacsFormat() {
        // S-055 FR-R2: a single time gets the dot filler, a range keeps the
        // plain `H:MM-H:MM`; the 12-column width is fixed by `AgendaWeekText`.
        val groups = AgendaGroups(
            today = listOf(
                entry(line = 1, start = LocalTime.of(9, 0)),
                entry(line = 2, start = LocalTime.of(14, 30), end = LocalTime.of(16, 0)),
            ),
        )
        val rows = AgendaLayout.items(state(groups, AgendaViewMode.DATES))
            .filterIsInstance<AgendaLayoutItem.Row>()

        assertEquals(listOf(" 9:00......", "14:30-16:00"), rows.map { it.timeCell })
    }

    @Test
    fun week_pastBodyRowIsNotShownAtOffsetZero() {
        // T-305 review D-4: the WEEK/LIST views keep the previous behaviour —
        // a past body date is not one of their dated groups, so it is absent
        // until the user opens the window of that date (Emacs parity).
        val groups = AgendaGroups(
            pastBody = listOf(entry(line = 9, due = today.minusDays(14), kind = AgendaDateKind.BODY)),
            today = listOf(entry(line = 1)),
        )
        val items = AgendaLayout.items(state(groups, AgendaViewMode.WEEK))

        assertEquals(listOf("a.org:1"), items.filterIsInstance<AgendaLayoutItem.Row>().map { "${it.entry.filePath}:${it.entry.startLine}" })
        val listItems = AgendaLayout.items(state(groups, AgendaViewMode.LIST))
        assertEquals(listOf("a.org:1"), listItems.filterIsInstance<AgendaLayoutItem.Row>().map { "${it.entry.filePath}:${it.entry.startLine}" })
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
