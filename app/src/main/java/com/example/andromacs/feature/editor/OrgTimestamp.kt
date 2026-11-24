package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.PlanningDate
import java.time.LocalDate

/**
 * Active Org timestamp formatting for the M-x `org-time-stamp` command
 * (S-043 FR-12, T-255).
 *
 * Pure and JVM-testable: [active] wraps a date as `<YYYY-MM-DD Day>` — the
 * active timestamp form of Org (angle brackets, English three-letter weekday,
 * no time component). The date+weekday body reuses [PlanningDate.formatDate]
 * (locale independent, the same formatter the planning entries use), so the
 * weekday is always the Org/Emacs English abbreviation (Mon…Sun) regardless of
 * the device locale. The inactive `[...]` variant is out of scope (FR-12
 * default: active, today, no dialog).
 */
object OrgTimestamp {

    /** Active timestamp `<YYYY-MM-DD Day>` of [date] (English weekday). */
    fun active(date: LocalDate): String = "<${PlanningDate.formatDate(date)}>"
}