package com.example.andromacs.feature.agenda

import com.example.andromacs.core.parser.AgendaGroups
import java.time.LocalDate

/**
 * Agenda query boundary (S-007 FR-1/FR-3, T-038).
 *
 * `today` is supplied by the caller so the ViewModel can use the device's local
 * date and tests can be deterministic.
 *
 * [weekEnd] (S-043 FR-13, T-249) is the exclusive end of the loaded week
 * window; the default is the current week (`today + 7`). Forward week
 * navigation widens it so future weeks are present in the loaded groups —
 * OVERDUE/TODAY still count from `today` (the presentation shifts only the
 * THIS_WEEK window, see [AgendaPresentation]).
 */
interface AgendaRepository {
    suspend fun load(
        today: LocalDate,
        weekEnd: LocalDate = today.plusDays(7),
    ): AgendaGroups
}
