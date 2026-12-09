package com.example.andromacs.core.emacs

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/**
 * Outcome of one `refile/plan` attempt (ADR-0023 §1, S-016 US-22, T-095).
 *
 * The engine only returns a move *plan*; nothing is written here. A CAS
 * mismatch on either file is a distinct outcome ([Conflict]) so the UI can mark
 * the preview stale and offer a re-plan (S-016 §8). [SameFile] and [TooLarge]
 * are honest v1 refusals (AC-7 / OQ-046) that point the user at the native
 * refile, which supports both.
 */
sealed interface EmacsRefilePlan {

    /**
     * The move plan: remove source lines `[rangeStart, rangeEnd)` and insert
     * [text] at the 0-based target [line] (levels already adapted by Org).
     */
    data class Proposed(
        val rangeStart: Int,
        val rangeEnd: Int,
        val line: Int,
        val text: String,
    ) : EmacsRefilePlan

    /** Engine is not AVAILABLE; no request is sent (FR-7, ADR-0024). */
    data object Unavailable : EmacsRefilePlan

    /** Compare-and-swap mismatch on either file (-32604): stale (FR-6, §8). */
    data object Conflict : EmacsRefilePlan

    /** The engine did not answer within the budget (FR-9, NFR-11). */
    data object Timeout : EmacsRefilePlan

    /** Protocol/engine failure; [reason] is the wire message (FR-9). */
    data class Failed(val reason: String) : EmacsRefilePlan

    /** Subtree exceeds the 16 KiB plan budget (OQ-046); use the native refile. */
    data object TooLarge : EmacsRefilePlan

    /** source == target is not supported in v1 (AC-7); use the native refile. */
    data object SameFile : EmacsRefilePlan
}

/**
 * `refile/plan` over the current engine (T-095).
 *
 * Only called when the engine reports AVAILABLE. The request carries both
 * paths, the source/target headline lines and their revision/hash baselines —
 * never file contents (payload guard, ADR-0006). A [timeout] bounds the wait
 * (NFR-11: refile ≤ 10 s); the caller keeps the native refile path on any
 * failure (ADR-0024).
 */
class EmacsRefileSource(
    private val engine: () -> EmacsEngine,
    private val timeout: Duration = EmacsEngine.DEFAULT_TIMEOUT,
) {

    suspend fun plan(params: RefilePlanParams): EmacsRefilePlan {
        // Same-file is refused locally before any request (the bridge refuses
        // it too; this keeps the distinct outcome even if the engine is off).
        if (params.sourcePath == params.targetPath) return EmacsRefilePlan.SameFile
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
                    current.refilePlan(params, timeout)
                }
            }
            if (unavailable) return EmacsRefilePlan.Unavailable
            if (result == null) return EmacsRefilePlan.Timeout
            when (result) {
                is EngineResult.Success -> EmacsRefilePlan.Proposed(
                    rangeStart = result.value.rangeStart,
                    rangeEnd = result.value.rangeEnd,
                    line = result.value.line,
                    text = result.value.text,
                )

                is EngineResult.Failure -> when (result.error.code) {
                    EmacsErrorCode.CONFLICT.code -> EmacsRefilePlan.Conflict
                    EmacsErrorCode.TIMEOUT.code -> EmacsRefilePlan.Timeout
                    EmacsErrorCode.CRASHED.code -> EmacsRefilePlan.Unavailable
                    EmacsErrorCode.INVALID_PARAMS.code -> when (reasonOf(result.error)) {
                        REASON_SAME_FILE -> EmacsRefilePlan.SameFile
                        REASON_TOO_LARGE -> EmacsRefilePlan.TooLarge
                        else -> EmacsRefilePlan.Failed(result.error.message)
                    }
                    else -> EmacsRefilePlan.Failed(result.error.message)
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            EmacsRefilePlan.Failed(error.message ?: error.javaClass.simpleName)
        }
    }

    private fun reasonOf(error: RpcError): String? =
        (error.data as? JsonValue.Obj)?.string("reason")

    companion object {
        /** Wire `error.data.reason` markers emitted by the bridge (T-095). */
        const val REASON_SAME_FILE: String = "same-file"
        const val REASON_TOO_LARGE: String = "too-large"
    }
}