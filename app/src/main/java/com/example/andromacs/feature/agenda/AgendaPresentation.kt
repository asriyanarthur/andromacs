package com.example.andromacs.feature.agenda

import com.example.andromacs.core.parser.AgendaDayGroup
import com.example.andromacs.core.parser.AgendaDays
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.core.parser.AgendaSectionData
import java.time.LocalDate

/**
 * View modes of the agenda (S-043 FR-13, T-249). Presentation lives in the app
 * layer — core/parser ([com.example.andromacs.core.parser.AgendaMode] /
 * `AgendaView`) is untouched and stays for compatibility.
 *
 * - [WEEK] («Неделя», default): the current WEEK model with day headers inside
 *   the sections; `weekOffset` shifts the THIS_WEEK window.
 * - [LIST] («Список»): all sections as a flat list WITHOUT day headers;
 *   `weekOffset` does not affect it (always the current week).
 * - [DATES] («Даты»): every dated entry of the loaded model grouped by date
 *   ascending with day headers (no hour grid); undated entries go last into
 *   the collapsible «Без даты» section.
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
 * - DATES: the dated groups cover ALL dated entries of the loaded (filtered)
 *   model — overdue rows appear under their own past dates; entries beyond
 *   the loaded week window are not in the model (`droppedBeyondWeek`), so
 *   `weekOffset` shifts the grouping only through the widened load window.
 *   A negative offset does not change the DATES content (the past is already
 *   in OVERDUE).
 */
object AgendaPresentation {

    /** First day of the shifted week window (label and grouping anchor). */
    fun weekStart(today: LocalDate, weekOffset: Int): LocalDate =
        today.plusDays(7L * weekOffset)

    /**
     * Sections visible in [viewMode]; empty sections are omitted (as before).
     * For [AgendaViewMode.DATES] only the trailing «Без даты» section is
     * returned — the dated rows are rendered from [dateGroups].
     */
    fun sections(
        groups: AgendaGroups,
        viewMode: AgendaViewMode,
        weekOffset: Int,
        today: LocalDate,
    ): List<AgendaSectionData> {
        if (viewMode == AgendaViewMode.DATES) {
            return listOf(
                AgendaSectionData(AgendaSection.NO_DATE, groups.noDate),
            ).filter { it.entries.isNotEmpty() }
        }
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
     * Dated groups of the «Даты» view: all dated entries of the loaded model
     * grouped by date ascending (day format as in WEEK, [AgendaDays.group]);
     * empty for the other view modes.
     */
    fun dateGroups(groups: AgendaGroups, viewMode: AgendaViewMode): List<AgendaDayGroup> {
        if (viewMode != AgendaViewMode.DATES) return emptyList()
        val dated = (groups.overdue + groups.today + groups.thisWeek)
            .filter { entry -> entry.dueDate != null }
        return AgendaDays.group(dated)
    }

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
        return (groups.overdue + groups.today + groups.thisWeek)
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