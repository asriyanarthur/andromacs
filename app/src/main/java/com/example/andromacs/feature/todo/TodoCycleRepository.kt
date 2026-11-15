package com.example.andromacs.feature.todo

/** TODO/DONE cycle failure categories (S-037 FR-T5, T-204). */
enum class TodoFailure {
    NOT_FOUND,
    FILE_MISSING,
    MIRROR_STALE,
    CONFLICT,
    SAVE_ERROR,
    LOAD_FAILED,
}

/** Result of one `org-todo` cycle on a headline (S-037 FR-T1, T-204). */
sealed interface TodoCycleOutcome {

    /**
     * The file was written through the save pipeline.
     *
     * @property from the keyword the parser saw before the edit (`null` — none)
     * @property to the keyword written (`null` — the keyword was removed)
     */
    data class Saved(val from: String?, val to: String?) : TodoCycleOutcome

    data class Failed(val failure: TodoFailure, val detail: String? = null) :
        TodoCycleOutcome
}

/**
 * TODO/DONE boundary of the outline (S-037 FR-T2/FR-T4, T-204).
 *
 * The cycle order is the configured keyword set (S-021): the current keyword
 * becomes the next one, the last keyword is removed and an absent/unknown one
 * becomes the first active keyword. The edit goes through the save pipeline,
 * so the mirror, the conflict detection and the git history behave exactly as
 * in clock-in (S-035).
 */
interface TodoCycleRepository {

    /** Cycles the keyword of the headline at [headlineStartLine] of [relativePath]. */
    suspend fun cycle(relativePath: String, headlineStartLine: Int): TodoCycleOutcome
}
