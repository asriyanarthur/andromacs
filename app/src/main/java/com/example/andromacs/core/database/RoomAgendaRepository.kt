package com.example.andromacs.core.database

import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSelector
import com.example.andromacs.feature.agenda.AgendaRepository
import java.time.LocalDate

/**
 * Room-backed agenda candidates (T-038).
 *
 * SQL selects only non-DONE TODO rows (including no-date rows); the pure
 * [AgendaSelector] does date parsing, grouping, ordering and the week boundary.
 * The raw `plannedDate` column is Org text, so a SQL date range would be
 * unreliable; the candidate limit is a safety bound.
 */
class RoomAgendaRepository(
    private val dao: IndexDao,
) : AgendaRepository {

    override suspend fun load(today: LocalDate): AgendaGroups =
        AgendaSelector.select(
            rows = dao.getAgendaCandidates(CANDIDATE_LIMIT).map { it.toRow() },
            today = today,
        )

    private companion object {
        const val CANDIDATE_LIMIT = 10_000
    }
}
