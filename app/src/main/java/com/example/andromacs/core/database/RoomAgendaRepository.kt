package com.example.andromacs.core.database

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSelector
import com.example.andromacs.feature.agenda.AgendaRepository
import java.time.LocalDate

/**
 * Room-backed agenda candidates (T-038; S-021 FR-9 ред. M50, T-232).
 *
 * SQL selects the rows with a TODO keyword (including no-date rows); the pure
 * [AgendaSelector] does date parsing, grouping, ordering, the week boundary and
 * drops the rows whose per-file `isDone` flag is set (the effective keyword set
 * of each file was applied at index time — no global set is read here).
 * The raw `plannedDate` column is Org text, so a SQL date range would be
 * unreliable; the candidate limit is a safety bound.
 *
 * T-131: logs selection statistics to help diagnose disappearing tasks.
 */
class RoomAgendaRepository(
    private val dao: IndexDao,
) : AgendaRepository {

    override suspend fun load(today: LocalDate, weekEnd: LocalDate): AgendaGroups {
        val rows = dao.getAgendaCandidates(CANDIDATE_LIMIT).map { it.toRow() }
        // T-249 (S-043 FR-13): weekEnd widens the loaded THIS_WEEK window for
        // forward week navigation; overdue/today still count from `today`.
        val groups = AgendaSelector.select(
            rows = rows,
            today = today,
            weekEnd = weekEnd,
        )
        AppLog.event(
            "perf.agenda.select",
            attributes = mapOf(
                "candidates" to groups.candidatesTotal.toString(),
                "dropped_done" to groups.droppedByDoneKeyword.toString(),
                "overdue" to groups.overdueCount.toString(),
                "today" to groups.todayCount.toString(),
                "this_week" to groups.thisWeekCount.toString(),
                "no_date" to groups.noDateCount.toString(),
                "past_body" to groups.pastBodyCount.toString(),
                "beyond_week" to groups.droppedBeyondWeek.toString(),
            ),
        )
        if (groups.totalCount == 0 && rows.isNotEmpty()) {
            AppLog.event(
                "warn.agenda.empty_after_select",
                attributes = mapOf(
                    "candidates" to rows.size.toString(),
                    "dropped_done" to groups.droppedByDoneKeyword.toString(),
                ),
            )
        }
        return groups
    }

    private companion object {
        const val CANDIDATE_LIMIT = 10_000
    }
}
