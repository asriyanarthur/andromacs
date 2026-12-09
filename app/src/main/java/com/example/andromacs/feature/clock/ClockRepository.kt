package com.example.andromacs.feature.clock

import java.time.Duration

/** Clock action failure categories (T-052). */
enum class ClockFailure {
    NOT_FOUND,
    ALREADY_CLOCKED,
    NO_ACTIVE_CLOCK,
    MALFORMED_LOGBOOK,
    MIRROR_STALE,
    CONFLICT,
    FILE_MISSING,
    SAVE_ERROR,
    LOAD_FAILED,
}

sealed interface ClockOutcome {

    data object Saved : ClockOutcome

    /**
     * The operation completed but changed nothing (e.g. `clockOut` while the
     * clock belongs to another file — v1 closes only within the given file).
     */
    data object Unchanged : ClockOutcome

    data class Failed(val failure: ClockFailure) : ClockOutcome
}

/**
 * Clocking boundary (S-009 FR-3, T-052).
 *
 * Only one clock may be active per file. Totals are computed from closed
 * `CLOCK:` lines; no engine is involved (ADR-0017 §4) and nothing leaves the
 * device (ADR-0010).
 */
interface ClockRepository {

    suspend fun clockIn(relativePath: String, headlineStartLine: Int): ClockOutcome

    suspend fun clockOut(relativePath: String): ClockOutcome

    /**
     * S-052 FR-1: closes the active clock in ANY mirrored file. The default
     * implementation (fakes/tests) reports no active clock; the mirror
     * implementation scans the manifest.
     */
    suspend fun clockOutAny(): ClockOutcome =
        ClockOutcome.Failed(ClockFailure.NO_ACTIVE_CLOCK)

    /** Total closed time per headline, keyed by headline `startLine`. */
    suspend fun totals(relativePath: String): Map<Int, Duration>
}
