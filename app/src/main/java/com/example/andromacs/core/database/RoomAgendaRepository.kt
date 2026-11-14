package com.example.andromacs.core.database

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSelector
import com.example.andromacs.core.parser.TodoKeywordSpec
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.feature.agenda.AgendaRepository
import java.time.LocalDate

/**
 * Room-backed agenda candidates (T-038; S-021 FR-9).
 *
 * SQL selects the rows with a TODO keyword (including no-date rows); the pure
 * [AgendaSelector] does date parsing, grouping, ordering, the week boundary and
 * drops the **done** keywords of the current keyword set (`DONE`, `CANCELLED`).
 * The raw `plannedDate` column is Org text, so a SQL date range would be
 * unreliable; the candidate limit is a safety bound.
 *
 * T-131: logs selection statistics to help diagnose disappearing tasks.
 */
class RoomAgendaRepository(
    private val dao: IndexDao,
    private val settingsRepository: FolderSettingsRepository,
) : AgendaRepository {

    override suspend fun load(today: LocalDate): AgendaGroups {
        val keywords = TodoKeywordSpec.fromTextOrDefault(
            settingsRepository.readFolderSettings().todoKeywords,
        )
        val rows = dao.getAgendaCandidates(CANDIDATE_LIMIT).map { it.toRow() }
        val groups = AgendaSelector.select(
            rows = rows,
            today = today,
            keywords = keywords,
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
