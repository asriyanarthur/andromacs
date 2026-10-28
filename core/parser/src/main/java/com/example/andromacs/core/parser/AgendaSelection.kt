package com.example.andromacs.core.parser

import java.time.LocalDate
import java.util.Locale

/** Agenda group for UI rendering (S-007 FR-3, T-038). */
enum class AgendaGroup {
    OVERDUE,
    TODAY,
    THIS_WEEK,
    NO_DATE,
}

/**
 * Grouped agenda rows with deterministic order (T-038).
 *
 * Each list is sorted by due date ascending, then file path and start line.
 * No-date rows have no due date, so their order is file path/start line.
 */
data class AgendaGroups(
    val overdue: List<AgendaEntry> = emptyList(),
    val today: List<AgendaEntry> = emptyList(),
    val thisWeek: List<AgendaEntry> = emptyList(),
    val noDate: List<AgendaEntry> = emptyList(),
) {
    val overdueCount: Int get() = overdue.size
    val todayCount: Int get() = today.size
    val thisWeekCount: Int get() = thisWeek.size
    val noDateCount: Int get() = noDate.size
    val totalCount: Int get() = overdue.size + today.size + thisWeek.size + noDate.size
}

/**
 * Pure agenda selection over index rows (S-007 FR-1/FR-3, T-038).
 *
 * Rules:
 * - only headlines with a TODO keyword are candidates; `DONE` is excluded
 *   case-insensitively. Other workflow keywords (NEXT, WAITING, CANCELLED, …)
 *   are kept: Org's default DONE group is the only completed state we assume.
 * - `Overdue`: due date < [today];
 * - `Today`: due date == [today];
 * - `ThisWeek`: due date > today and < [weekEnd] (default `today + 7`,
 *   exclusive, matching [AgendaEntryMapper]);
 * - `NoDate`: TODO without a parseable due date (including malformed planning).
 *   A due date at/after [weekEnd] is not included in any dated group.
 *
 * Sorting inside every group: due date ascending, file path, start line.
 */
object AgendaSelector {

    fun select(
        rows: List<HeadlineIndexRow>,
        today: LocalDate,
        weekEnd: LocalDate = today.plusDays(7),
    ): AgendaGroups {
        require(!weekEnd.isBefore(today)) { "weekEnd must not be before today" }

        val candidates = rows.asSequence()
            .filter { row -> isActiveTodo(row.todoKeyword) }
            .map { row -> AgendaEntryMapper.fromRow(row, today, weekEnd) }
            .toList()

        val overdue = candidates
            .filter { entry -> entry.dueDate?.isBefore(today) == true }
            .sortedWith(AGENDA_ORDER)

        val todayEntries = candidates
            .filter { entry -> entry.dueDate == today }
            .sortedWith(AGENDA_ORDER)

        val thisWeek = candidates
            .filter { entry ->
                val due = entry.dueDate
                due != null && due.isAfter(today) && due.isBefore(weekEnd)
            }
            .sortedWith(AGENDA_ORDER)

        val noDate = candidates
            .filter { entry -> entry.dueDate == null }
            .sortedWith(AGENDA_ORDER)

        return AgendaGroups(
            overdue = overdue,
            today = todayEntries,
            thisWeek = thisWeek,
            noDate = noDate,
        )
    }

    private fun isActiveTodo(keyword: String?): Boolean {
        val normalized = keyword?.trim()?.uppercase(Locale.ROOT) ?: return false
        return normalized.isNotEmpty() && normalized != "DONE"
    }

    private val AGENDA_ORDER: Comparator<AgendaEntry> =
        compareBy<AgendaEntry> { entry -> entry.dueDate ?: LocalDate.MAX }
            .thenBy { entry -> entry.filePath }
            .thenBy { entry -> entry.startLine }
}
