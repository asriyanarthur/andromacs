package com.example.andromacs.core.parser

import java.time.LocalDate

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
    /**
     * Dated rows in the past whose date is not a planning date (T-305):
     * `dateKind == BODY` — a plain timestamp inside the task text. Emacs never
     * puts such a row into its overdue section (`overdue = scheduled only`),
     * and in the current window it is not printed at all; a shifted «Даты»
     * window still shows it under its own date. Kept apart from [overdue] so
     * the today line can never print it there.
     */
    val pastBody: List<AgendaEntry> = emptyList(),
    /** T-131: candidates received from the index. */
    val candidatesTotal: Int = 0,
    /** T-131: dropped by [AgendaSelector.isActiveTodo] (per-file done flag or no keyword). */
    val droppedByDoneKeyword: Int = 0,
    /** T-131: entries with a non-null `dueDate` beyond the week window. */
    val droppedBeyondWeek: Int = 0,
) {
    val overdueCount: Int get() = overdue.size
    val todayCount: Int get() = today.size
    val thisWeekCount: Int get() = thisWeek.size
    val noDateCount: Int get() = noDate.size
    val pastBodyCount: Int get() = pastBody.size
    val totalCount: Int get() =
        overdue.size + today.size + thisWeek.size + noDate.size + pastBody.size
    /** T-131: sum of all groups, for diagnostics. */
    val groupedTotal: Int get() = totalCount
}

/**
 * Pure agenda selection over index rows (S-007 FR-1/FR-3, T-038; S-021 FR-5
 * ред. M50, T-232).
 *
 * Rules:
 * - only headlines with a TODO keyword are candidates; a row is dropped when
 *   its [HeadlineIndexRow.isDone] flag is set. The flag is computed **per file**
 *   at index time with the effective set of that file (`#+TODO:` of the file →
 *   setting fallback → default), so the agenda mixes files with different
 *   workflows correctly — no global keyword set participates here. Keywords
 *   unknown to the file's set stay active (the flag is `false` for them).
 * - `Overdue`: **planning** date (SCHEDULED/DEADLINE) < [today] — Emacs takes
 *   overdue from scheduled/deadline only (T-305); a plain body timestamp in
 *   the past is [AgendaGroups.pastBody], never [AgendaGroups.overdue];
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
            .filter { row -> isActiveTodo(row) }
            .map { row -> AgendaEntryMapper.fromRow(row, today, weekEnd) }
            .toList()

        val droppedByDone = rows.size - candidates.size

        // T-305: only a PLANNING date can be overdue (Emacs `org-agenda`:
        // "scheduled tasks only"). An unknown kind (engine row, old index) keeps
        // the previous behaviour — it lands in overdue, as S-031 §8 requires.
        val overdue = candidates
            .filter { entry -> entry.dueDate?.isBefore(today) == true }
            .filter { entry -> entry.dateKind != AgendaDateKind.BODY }
            .sortedWith(AGENDA_ORDER)

        // A past body timestamp is not overdue at all: Emacs prints it under
        // its own date, so it only shows up in a «Даты» window that contains
        // that date (and in WEEK/LIST's dated groups it never was — its date
        // is in the past).
        val pastBody = candidates
            .filter { entry -> entry.dueDate?.isBefore(today) == true }
            .filter { entry -> entry.dateKind == AgendaDateKind.BODY }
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

        // T-305: `pastBody` is a dated bucket of its own, so it counts towards
        // the grouped sum — otherwise `droppedBeyondWeek` (dates at/after the
        // week end) would silently absorb every past body row (review D-1).
        val groupedSum = overdue.size + todayEntries.size + thisWeek.size +
            noDate.size + pastBody.size
        val droppedBeyondWeek = candidates.size - groupedSum

        return AgendaGroups(
            overdue = overdue,
            today = todayEntries,
            thisWeek = thisWeek,
            noDate = noDate,
            pastBody = pastBody,
            candidatesTotal = rows.size,
            droppedByDoneKeyword = droppedByDone,
            droppedBeyondWeek = droppedBeyondWeek,
        )
    }

    /**
     * A headline is an agenda candidate when it has a non-blank TODO keyword
     * and its per-file done flag is not set (S-021 FR-5 ред. M50, T-232).
     * The flag already encodes the effective set of the row's file, so no
     * global keyword set is consulted here.
     */
    private fun isActiveTodo(row: HeadlineIndexRow): Boolean {
        val keyword = row.todoKeyword?.trim() ?: return false
        return keyword.isNotEmpty() && !row.isDone
    }

    private val AGENDA_ORDER: Comparator<AgendaEntry> =
        compareBy<AgendaEntry> { entry -> entry.dueDate ?: LocalDate.MAX }
            .thenBy { entry -> entry.filePath }
            .thenBy { entry -> entry.startLine }
}
