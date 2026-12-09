package com.example.andromacs.core.emacs

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/**
 * Outcome of one `capture/render` attempt (ADR-0023 §1, S-016 US-21, T-094).
 *
 * The engine only returns a *proposal*; nothing is written here. A CAS
 * mismatch is a distinct outcome ([Conflict]) so the UI can mark the preview
 * stale and offer a re-render (S-016 §8) instead of a generic error.
 */
sealed interface EmacsCaptureRender {

    /** Filled fragment plus the 0-based insertion line computed by the engine. */
    data class Proposed(val insert: String, val line: Int) : EmacsCaptureRender

    /** Engine is not AVAILABLE; no request is sent (FR-7, ADR-0005). */
    data object Unavailable : EmacsCaptureRender

    /** Compare-and-swap mismatch (-32604): the target changed (FR-6, §8). */
    data object Conflict : EmacsCaptureRender

    /** The engine did not answer within the budget (FR-9, NFR-11). */
    data object Timeout : EmacsCaptureRender

    /** Protocol/engine failure; [reason] is the wire message (FR-9). */
    data class Failed(val reason: String) : EmacsCaptureRender
}

/**
 * `capture/render` over the current engine (T-094).
 *
 * Only called when the engine reports AVAILABLE. The request carries the
 * template, the target path and its revision/hash baseline — never file
 * contents (payload guard, ADR-0006). A [timeout] bounds the wait
 * (NFR-11: capture ≤ 10 s); the caller keeps the native capture path on any
 * failure (ADR-0005).
 */
class EmacsCaptureSource(
    private val engine: () -> EmacsEngine,
    private val timeout: Duration = EmacsEngine.DEFAULT_TIMEOUT,
) {

    suspend fun render(params: CaptureRenderParams): EmacsCaptureRender {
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
                    current.captureRender(params, timeout)
                }
            }
            if (unavailable) return EmacsCaptureRender.Unavailable
            if (result == null) return EmacsCaptureRender.Timeout
            when (result) {
                is EngineResult.Success -> EmacsCaptureRender.Proposed(
                    insert = result.value.insert,
                    line = result.value.line,
                )

                is EngineResult.Failure -> when (result.error.code) {
                    EmacsErrorCode.CONFLICT.code -> EmacsCaptureRender.Conflict
                    EmacsErrorCode.TIMEOUT.code -> EmacsCaptureRender.Timeout
                    EmacsErrorCode.CRASHED.code -> EmacsCaptureRender.Unavailable
                    else -> EmacsCaptureRender.Failed(result.error.message)
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            EmacsCaptureRender.Failed(error.message ?: error.javaClass.simpleName)
        }
    }
}
