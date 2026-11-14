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
    /** T-131: candidates received from the index. */
    val candidatesTotal: Int = 0,
    /** T-131: dropped by [AgendaSelector.isActiveTodo] (done keyword). */
    val droppedByDoneKeyword: Int = 0,
    /** T-131: entries with a non-null `dueDate` beyond the week window. */
    val droppedBeyondWeek: Int = 0,
) {
    val overdueCount: Int get() = overdue.size
    val todayCount: Int get() = today.size
    val thisWeekCount: Int get() = thisWeek.size
    val noDateCount: Int get() = noDate.size
    val totalCount: Int get() = overdue.size + today.size + thisWeek.size + noDate.size
    /** T-131: sum of all groups, for diagnostics. */
    val groupedTotal: Int get() = totalCount
}

/**
 * Pure agenda selection over index rows (S-007 FR-1/FR-3, T-038; S-021 FR-5).
 *
 * Rules:
 * - only headlines with a TODO keyword are candidates; the **done** keywords of
 *   [TodoKeywordSet] are excluded case-insensitively. The built-in set treats
 *   `DONE` and `CANCELLED` as done (S-021); other workflow keywords (NEXT,
 *   WAITING, …) are kept, and keywords unknown to the set stay active.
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
        keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ): AgendaGroups {
        require(!weekEnd.isBefore(today)) { "weekEnd must not be before today" }

        val candidates = rows.asSequence()
            .filter { row -> isActiveTodo(row.todoKeyword, keywords) }
            .map { row -> AgendaEntryMapper.fromRow(row, today, weekEnd) }
            .toList()

        val droppedByDone = rows.size - candidates.size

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

        val groupedSum = overdue.size + todayEntries.size + thisWeek.size + noDate.size
        val droppedBeyondWeek = candidates.size - groupedSum

        return AgendaGroups(
            overdue = overdue,
            today = todayEntries,
            thisWeek = thisWeek,
            noDate = noDate,
            candidatesTotal = rows.size,
            droppedByDoneKeyword = droppedByDone,
            droppedBeyondWeek = droppedBeyondWeek,
        )
    }

    /**
     * A headline is an agenda candidate when it has a TODO keyword that is not
     * a done keyword of [keywords] (S-021 FR-5). Keywords unknown to the set
     * stay active — the parser only produces keywords it was configured with.
     */
    private fun isActiveTodo(keyword: String?, keywords: TodoKeywordSet): Boolean {
        val normalized = keyword?.trim()?.uppercase(Locale.ROOT) ?: return false
        return normalized.isNotEmpty() && !keywords.isDone(normalized)
    }

    private val AGENDA_ORDER: Comparator<AgendaEntry> =
        compareBy<AgendaEntry> { entry -> entry.dueDate ?: LocalDate.MAX }
            .thenBy { entry -> entry.filePath }
            .thenBy { entry -> entry.startLine }
}
