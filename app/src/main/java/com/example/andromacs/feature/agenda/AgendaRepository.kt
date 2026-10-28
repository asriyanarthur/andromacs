package com.example.andromacs.feature.agenda

import com.example.andromacs.core.parser.AgendaGroups
import java.time.LocalDate

/**
 * Agenda query boundary (S-007 FR-1/FR-3, T-038).
 *
 * `today` is supplied by the caller so the ViewModel can use the device's local
 * date and tests can be deterministic.
 */
interface AgendaRepository {
    suspend fun load(today: LocalDate): AgendaGroups
}
