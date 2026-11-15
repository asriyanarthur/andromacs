package com.example.andromacs.feature.planning

import com.example.andromacs.core.editor.PlanningDate
import java.time.LocalDate

/** Planning (SCHEDULED/DEADLINE) failure categories (S-038 FR-P2/P3, T-210). */
enum class PlanningFailure {
    NOT_FOUND,
    FILE_MISSING,
    MIRROR_STALE,
    CONFLICT,
    SAVE_ERROR,
    LOAD_FAILED,
}

/** Result of one `org-schedule`/`org-deadline` edit (S-038 FR-P3, T-210). */
sealed interface PlanningOutcome {

    /**
     * The file was written through the save pipeline.
     *
     * @property date the date written, or `null` when the entry was removed.
     */
    data class Saved(val date: LocalDate?) : PlanningOutcome

    data class Failed(val failure: PlanningFailure, val detail: String? = null) :
        PlanningOutcome
}

/**
 * Native `org-schedule`/`org-deadline` over the mirror + save pipeline
 * (S-038 FR-P2, T-210).
 *
 * The edit goes through [com.example.andromacs.core.editor.PlanningEdit] on the
 * raw mirror bytes and exactly one save-pipeline write — the same guarantees as
 * the TODO cycle (S-037/T-204): freshness check, conflict detection and the git
 * history behave as in clock-in (S-035).
 */
interface PlanningRepository {

    /**
     * Sets the [type] planning date of the headline at [headlineStartLine] of
     * [relativePath]; a `null` [date] removes the entry.
     */
    suspend fun setPlanning(
        relativePath: String,
        headlineStartLine: Int,
        type: PlanningDate.Type,
        date: LocalDate?,
    ): PlanningOutcome
}
