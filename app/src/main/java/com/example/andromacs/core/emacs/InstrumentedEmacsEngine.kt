package com.example.andromacs.core.emacs

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * Transparent diagnostics decorator around an [EmacsEngine] (T-091, S-016
 * FR-12/§9). Lives in `:app` only — the pure JVM `:core:emacs` module must
 * not depend on the app journal (ADR-0009).
 *
 * Every protocol call produces one `perf.emacs.call` event with `method`
 * (wire name), `durationMs` and `outcome`:
 * - `success` — [EngineResult.Success];
 * - `timeout` — failure with [EmacsErrorCode.TIMEOUT];
 * - `unavailable` — failure with [EmacsErrorCode.CRASHED];
 * - `failure` — any other failure code or a thrown exception.
 *
 * Failures additionally produce `error.emacs.<method>` (kind ERROR) with the
 * numeric wire `code` and a metadata-only `message`. Privacy (S-016 §9):
 * request parameters are never logged, and the raw wire message is NOT
 * logged — the bridge echoes user input in error text (e.g. `invalid org
 * query %S` in `andromacs-bridge.el`), so the message attribute is the
 * [EmacsErrorCode] name (or `UNKNOWN` for codes outside the enum, `exception`
 * plus the exception class name for local throws).
 *
 * Transparency: results are returned 1:1, timeouts/retries/dispatching are
 * untouched (the delegate runs in the caller's context). A
 * [CancellationException] raised by the caller's scope (e.g. a new agenda
 * query cancelling the previous one) propagates without journal records —
 * it is a caller abort, not an engine outcome; protocol-level cancellation
 * still surfaces as a TIMEOUT failure from the client and is logged.
 * [availability] and [protocolVersion] delegate without logging.
 */
class InstrumentedEmacsEngine(
    private val delegate: EmacsEngine,
) : EmacsEngine {

    override val availability: Flow<EngineAvailability> get() = delegate.availability

    override val protocolVersion: String get() = delegate.protocolVersion

    override suspend fun hello(timeout: Duration): EngineResult<HelloResult> =
        logged(EmacsMethods.HELLO) { delegate.hello(timeout) }

    override suspend fun status(timeout: Duration): EngineResult<StatusResult> =
        logged(EmacsMethods.STATUS) { delegate.status(timeout) }

    override suspend fun fileIndex(
        request: FileIndexParams,
        timeout: Duration,
    ): EngineResult<FileIndexResult> =
        logged(EmacsMethods.FILE_INDEX) { delegate.fileIndex(request, timeout) }

    override suspend fun fileChanged(
        request: FileChangedParams,
        timeout: Duration,
    ): EngineResult<AckResult> =
        logged(EmacsMethods.FILE_CHANGED) { delegate.fileChanged(request, timeout) }

    override suspend fun outlineQuery(
        request: OutlineQueryParams,
        timeout: Duration,
    ): EngineResult<OutlineQueryResult> =
        logged(EmacsMethods.OUTLINE_QUERY) { delegate.outlineQuery(request, timeout) }

    override suspend fun agendaBuild(
        request: AgendaBuildParams,
        timeout: Duration,
    ): EngineResult<AgendaBuildResult> =
        logged(EmacsMethods.AGENDA_BUILD) { delegate.agendaBuild(request, timeout) }

    override suspend fun captureRender(
        request: CaptureRenderParams,
        timeout: Duration,
    ): EngineResult<CaptureRenderResult> =
        logged(EmacsMethods.CAPTURE_RENDER) { delegate.captureRender(request, timeout) }

    override suspend fun refilePlan(
        request: RefilePlanParams,
        timeout: Duration,
    ): EngineResult<RefilePlanResult> =
        logged(EmacsMethods.REFILE_PLAN) { delegate.refilePlan(request, timeout) }

    override suspend fun exportRun(
        request: ExportRunParams,
        timeout: Duration,
    ): EngineResult<ExportRunResult> =
        logged(EmacsMethods.EXPORT_RUN) { delegate.exportRun(request, timeout) }

    override suspend fun clockTable(
        request: ClockTableParams,
        timeout: Duration,
    ): EngineResult<ClockTableResult> =
        logged(EmacsMethods.CLOCK_TABLE) { delegate.clockTable(request, timeout) }

    override suspend fun configSet(
        request: ConfigSetParams,
        timeout: Duration,
    ): EngineResult<AckResult> =
        logged(EmacsMethods.CONFIG_SET) { delegate.configSet(request, timeout) }

    override suspend fun cancel(
        requestId: Long?,
        timeout: Duration,
    ): EngineResult<AckResult> =
        logged(EmacsMethods.CANCEL) { delegate.cancel(requestId, timeout) }

    override suspend fun shutdown(timeout: Duration): EngineResult<AckResult> =
        logged(EmacsMethods.SHUTDOWN) { delegate.shutdown(timeout) }

    private suspend fun <T> logged(
        method: String,
        block: suspend () -> EngineResult<T>,
    ): EngineResult<T> {
        val startedAt = System.nanoTime()
        return try {
            val result = block()
            when (result) {
                is EngineResult.Success -> recordCall(method, startedAt, OUTCOME_SUCCESS)
                is EngineResult.Failure -> {
                    recordCall(method, startedAt, outcomeOf(result.error))
                    recordError(method, result.error)
                }
            }
            result
        } catch (cancellation: CancellationException) {
            // Caller abort, not an engine outcome: propagate untouched and
            // keep the journal free of re-query noise (see class KDoc).
            throw cancellation
        } catch (error: Exception) {
            recordCall(method, startedAt, OUTCOME_FAILURE)
            recordLocalError(method, error)
            throw error
        }
    }

    private fun recordCall(method: String, startedAtNanos: Long, outcome: String) {
        val durationMs = (System.nanoTime() - startedAtNanos) / NANOS_PER_MILLI
        AppLog.event(
            PERF_EVENT,
            attributes = mapOf(
                ATTR_METHOD to method,
                ATTR_DURATION_MS to durationMs.toString(),
                ATTR_OUTCOME to outcome,
            ),
        )
    }

    private fun recordError(method: String, error: RpcError) {
        AppLog.event(
            ERROR_EVENT_PREFIX + method,
            EventKind.ERROR,
            mapOf(
                ATTR_CODE to error.code.toString(),
                // Metadata only: the wire message may echo user input (§9).
                ATTR_MESSAGE to labelOf(error.code),
            ),
        )
    }

    private fun recordLocalError(method: String, error: Exception) {
        AppLog.event(
            ERROR_EVENT_PREFIX + method,
            EventKind.ERROR,
            mapOf(
                ATTR_CODE to CODE_EXCEPTION,
                // Class name only: exception messages may carry user data.
                ATTR_MESSAGE to error.javaClass.simpleName,
            ),
        )
    }

    private fun outcomeOf(error: RpcError): String = when (error.code) {
        EmacsErrorCode.TIMEOUT.code -> OUTCOME_TIMEOUT
        EmacsErrorCode.CRASHED.code -> OUTCOME_UNAVAILABLE
        else -> OUTCOME_FAILURE
    }

    private fun labelOf(code: Int): String =
        EmacsErrorCode.entries.firstOrNull { it.code == code }?.name ?: LABEL_UNKNOWN

    companion object {
        const val PERF_EVENT: String = "perf.emacs.call"
        const val ERROR_EVENT_PREFIX: String = "error.emacs."

        const val OUTCOME_SUCCESS: String = "success"
        const val OUTCOME_FAILURE: String = "failure"
        const val OUTCOME_TIMEOUT: String = "timeout"
        const val OUTCOME_UNAVAILABLE: String = "unavailable"

        const val ATTR_METHOD: String = "method"
        const val ATTR_DURATION_MS: String = "durationMs"
        const val ATTR_OUTCOME: String = "outcome"
        const val ATTR_CODE: String = "code"
        const val ATTR_MESSAGE: String = "message"

        /** Local (non-wire) throw marker for the `code` attribute. */
        const val CODE_EXCEPTION: String = "exception"
        const val LABEL_UNKNOWN: String = "UNKNOWN"

        private const val NANOS_PER_MILLI: Long = 1_000_000L
    }
}
