package com.example.andromacs.core.emacs

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/**
 * Outcome of one `clock/table` attempt (S-045 FR-C1/C2, T-258).
 *
 * The engine renders a read-only org-clocktable over the mirror; there is no
 * CAS and no write — the ASCII text is the whole result. Empty CLOCK data is
 * org's zero table ([Loaded]), not an error (FR-C1.4).
 */
sealed interface EmacsClocktableLoad {

    /** The report was built; [table] is org's ASCII text. */
    data class Loaded(val table: String, val truncated: Boolean = false) : EmacsClocktableLoad

    /** Engine is not AVAILABLE; no request is sent (FR-C2.4, ADR-0005). */
    data object Unavailable : EmacsClocktableLoad

    /** The engine did not answer within the budget (NFR-3). */
    data object Timeout : EmacsClocktableLoad

    /** Protocol/engine failure; [reason] is the wire message (FR-C2.3). */
    data class Failed(val reason: String) : EmacsClocktableLoad
}

/**
 * `clock/table` over the current engine (S-045, T-258; the [EmacsAgendaSource]
 * / [EmacsExportSource] pattern).
 *
 * Only called when the engine reports AVAILABLE. The request carries the
 * scope/block/step only — never file contents (payload guard, ADR-0006). The
 * default [timeout] is the engine's full budget: a cold call loads org-clock
 * and scans the mirror (NFR-3 — the cost is measured, not optimized here).
 */
class EmacsClocktableSource(
    private val engine: () -> EmacsEngine,
    private val timeout: Duration = DEFAULT_TIMEOUT,
) {

    suspend fun load(params: ClockTableParams): EmacsClocktableLoad {
        val current = engine()
        return try {
            var unavailable = false
            val result = withTimeoutOrNull(timeout) {
                // Readiness (and a restore, if needed) shares the caller's
                // budget (S-063 FR-3.4).
                if (current.awaitAvailability() != EngineAvailability.AVAILABLE) {
                    unavailable = true
                    null
                } else {
                    current.clockTable(params, timeout)
                }
            }
            if (unavailable) return EmacsClocktableLoad.Unavailable
            if (result == null) return EmacsClocktableLoad.Timeout
            when (result) {
                is EngineResult.Success -> EmacsClocktableLoad.Loaded(
                    table = result.value.table,
                    truncated = result.value.truncated,
                )

                is EngineResult.Failure -> when (result.error.code) {
                    EmacsErrorCode.TIMEOUT.code -> EmacsClocktableLoad.Timeout
                    EmacsErrorCode.CRASHED.code -> EmacsClocktableLoad.Unavailable
                    else -> EmacsClocktableLoad.Failed(result.error.message)
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            EmacsClocktableLoad.Failed(error.message ?: error.javaClass.simpleName)
        }
    }

    companion object {
        /**
         * Budget for one clock/table call (S-045 NFR-3): the cold call loads
         * org-clock and scans the mirror, so the engine's full default budget
         * applies (unlike the 3 s agenda probe). The UI stays responsive — the
         * dialog shows a running state and any failure is an honest message.
         */
        val DEFAULT_TIMEOUT: Duration get() = EmacsEngine.DEFAULT_TIMEOUT
    }
}