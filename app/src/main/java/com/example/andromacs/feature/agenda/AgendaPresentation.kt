package com.example.andromacs.feature.agenda

import com.example.andromacs.core.parser.AgendaDayGroup
import com.example.andromacs.core.parser.AgendaDays
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.core.parser.AgendaSectionData
import com.example.andromacs.core.parser.AgendaTimeOrder
import java.time.LocalDate

/**
 * View modes of the agenda (S-043 FR-13, T-249). Presentation lives in the app
 * layer — core/parser ([com.example.andromacs.core.parser.AgendaMode] /
 * `AgendaView`) is untouched and stays for compatibility.
 *
 * - [DATES] («Даты», default since T-275): the org-agenda-like week view —
 *   only the displayed week's dates (today … today+7 at offset 0), with the
 *   overdue rows attached to the first displayed day (today at offset 0, as
 *   org-agenda prints `Sched. Nx:` / `-Nd.:` on today's line); nothing
 *   undated.
 * - [WEEK] («Неделя»): the current WEEK model with day headers inside the
 *   sections; `weekOffset` shifts the THIS_WEEK window.
 * - [LIST] («Список»): all sections (including «Без даты») as a flat list
 *   WITHOUT day headers; `weekOffset` does not affect it (always the current
 *   week).
 *
 * Undated entries are shown only in WEEK/LIST («Без даты»); DATES is
 * dates-only (S-043 FR-13, ред. 2026-12-02, T-275).
 */
enum class AgendaViewMode { WEEK, LIST, DATES }

/**
 * Pure presentation over the loaded [AgendaGroups] (S-043 FR-13, T-249).
 *
 * Semantics fixed by the executor (recorded in the task report):
 * - OVERDUE and TODAY always count from the REAL today — `weekOffset` never
 *   moves them;
 * - WEEK with `weekOffset != 0`: THIS_WEEK shows the entries whose due date
 *   falls into `[today + 7*offset, today + 7*offset + 7)`. For a negative
 *   offset those entries come from the OVERDUE group and are shown in BOTH
 *   sections (OVERDUE stays collapsed by default, T-130); for a positive
 *   offset the ViewModel reloads with a widened week window, so future weeks
 *   are present in the loaded groups;
 * - LIST: THIS_WEEK is restricted to the current week `(today, today + 7)`
 *   even when a wider window was loaded for a positive offset;
 * - DATES: the dated groups cover the displayed week window
 *   `[today + 7*offset, +7)`. At offset 0 the overdue rows are prepended to
 *   the today group (Emacs org-agenda prints them on today's line); at a
 *   shifted window they appear under their own dates when they fall into the
 *   window, and rows outside it are not shown. Undated rows are NOT part of
 *   DATES (T-275). Rows are returned already ordered per day (`AgendaTimeOrder`
 *   for each day; overdue first on the today group), so the screen must not
 *   reorder them.
 */
object AgendaPresentation {

    /** First day of the shifted week window (label and grouping anchor). */
    fun weekStart(today: LocalDate, weekOffset: Int): LocalDate =
        today.plusDays(7L * weekOffset)

    /**
     * The seven days of the «Даты» window (S-055 FR-W2): `weekStart … +6`.
     * The week view prints every day of the window, even an empty one — as
     * `org-agenda` does.
     */
    fun datesWindow(today: LocalDate, weekOffset: Int): List<LocalDate> {
        val start = weekStart(today, weekOffset)
        return (0L until 7L).map { start.plusDays(it) }
    }

    /**
     * Sections visible in [viewMode]; empty sections are omitted (as before).
     * [AgendaViewMode.DATES] has no sections at all (T-275): the dated rows
     * are rendered from [dateGroups], and undated entries are available only
     * in WEEK/LIST.
     */
    fun sections(
        groups: AgendaGroups,
        viewMode: AgendaViewMode,
        weekOffset: Int,
        today: LocalDate,
    ): List<AgendaSectionData> {
        if (viewMode == AgendaViewMode.DATES) return emptyList()
        val thisWeek = when {
            // «Список»: weekOffset не влияет — всегда текущая неделя.
            viewMode == AgendaViewMode.LIST -> groups.thisWeek.filter { entry ->
                val due = entry.dueDate
                due != null && due.isBefore(today.plusDays(7))
            }

            weekOffset == 0 -> groups.thisWeek

            else -> shiftedWeek(groups, today, weekOffset)
        }
        return listOf(
            AgendaSectionData(AgendaSection.OVERDUE, groups.overdue),
            AgendaSectionData(AgendaSection.TODAY, groups.today),
            AgendaSectionData(AgendaSection.THIS_WEEK, thisWeek),
            AgendaSectionData(AgendaSection.NO_DATE, groups.noDate),
        ).filter { it.entries.isNotEmpty() }
    }

    /**
     * Dated groups of the «Даты» view (T-275, org-agenda week view): the
     * displayed week `[weekStart, +7)` as day groups ascending. At offset 0
     * all overdue rows are prepended to the today group (Emacs prints them on
     * today's line); at a shifted window only entries that fall into it are
     * shown under their dates. Undated entries are never included. Each day
     * is pre-ordered — the screen renders the returned order as is.
     */
    fun dateGroups(
        groups: AgendaGroups,
        viewMode: AgendaViewMode,
        weekOffset: Int,
        today: LocalDate,
    ): List<AgendaDayGroup> {
        if (viewMode != AgendaViewMode.DATES) return emptyList()
        val start = weekStart(today, weekOffset)
        val end = start.plusDays(7)
        val dated = (groups.overdue + groups.today + groups.thisWeek + groups.pastBody)
            .filter { entry -> entry.dueDate != null }
        val byDate = dated.groupBy { entry -> entry.dueDate as LocalDate }
        val result = mutableListOf<AgendaDayGroup>()

        if (weekOffset == 0) {
            // Emacs org-agenda: overdue rows are shown on today's date before
            // today's own entries (`Sched. Nx:` / `-Nd.:` suffixes remain).
            val overdue = groups.overdue
                .filter { entry -> entry.dueDate != null }
                .sortedWith(DATED_ORDER)
            // The selector's TODAY group is the day's own list; taking it from
            // `byDate` would duplicate index rows that are grouped as overdue
            // (tests/fixtures may use a today date in the overdue bucket).
            val todayOwn = AgendaTimeOrder.orderDay(groups.today)
            val todayEntries = overdue + todayOwn
            // An empty day is omitted (the screen keeps its empty state when
            // no row is shown at all; Emacs prints empty day headers, the
            // phone list does not).
            if (todayEntries.isNotEmpty()) {
                result += AgendaDayGroup(today, todayEntries)
            }
        }

        var day = if (weekOffset == 0) today.plusDays(1) else start
        while (day.isBefore(end)) {
            val entries = byDate[day]
            if (!entries.isNullOrEmpty()) {
                result += AgendaDayGroup(day, AgendaTimeOrder.orderDay(entries))
            }
            day = day.plusDays(1)
        }
        return result
    }

    /** Date/file/line order, same as the native selector. */
    private val DATED_ORDER: Comparator<AgendaEntry> =
        compareBy<AgendaEntry> { entry -> entry.dueDate }
            .thenBy { entry -> entry.filePath }
            .thenBy { entry -> entry.startLine }

    /**
     * Entries of the shifted week window `[today + 7*offset, +7)` collected
     * from every dated group (past weeks live in OVERDUE, future weeks in the
     * widened THIS_WEEK load). Deterministic order: date, file path, line.
     */
    private fun shiftedWeek(
        groups: AgendaGroups,
        today: LocalDate,
        weekOffset: Int,
    ): List<AgendaEntry> {
        val start = weekStart(today, weekOffset)
        val end = start.plusDays(7)
        return (groups.overdue + groups.today + groups.thisWeek + groups.pastBody)
            .filter { entry ->
                val due = entry.dueDate
                due != null && !due.isBefore(start) && due.isBefore(end)
            }
            .sortedWith(
                compareBy<AgendaEntry> { entry -> entry.dueDate }
                    .thenBy { entry -> entry.filePath }
                    .thenBy { entry -> entry.startLine },
            )
    }
}