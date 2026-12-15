package com.example.andromacs.core.emacs

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Duration

/** Scripted reply consumed by [FakeEmacsEngine] in call order. */
sealed interface FakeReply {
    data class Success(val value: Any) : FakeReply

    data class Error(val error: RpcError) : FakeReply

    data object Timeout : FakeReply

    data object Unavailable : FakeReply
}

/**
 * Deterministic engine for JVM tests and UI previews (S-008 AC-2, TC-4).
 *
 * Replies are consumed in FIFO order; an empty queue returns CRASHED. Scripted
 * [FakeReply.Timeout]/[FakeReply.Unavailable] simulate transport failures
 * without wall-clock waits. Optional [delayMillis] exercises coroutine delay;
 * timeout enforcement belongs to the T-043 client.
 */
class FakeEmacsEngine(
    initialAvailability: EngineAvailability = EngineAvailability.AVAILABLE,
    private val delayMillis: Long = 0,
    override val protocolVersion: String = EmacsEngine.PROTOCOL_VERSION,
) : EmacsEngine {

    private val _availability = MutableStateFlow(initialAvailability)

    override val availability: StateFlow<EngineAvailability> = _availability.asStateFlow()

    private val replies = ArrayDeque<FakeReply>()

    /**
     * `agenda/build` requests received (T-246, S-042 TC-2): the default agenda
     * view must never call the engine, so tests assert this stays at zero.
     */
    var agendaBuildCalls: Int = 0
        private set

    /** `outline/query` calls and the last request, for editor MATCH tests (T-388). */
    var outlineQueryCalls: Int = 0
        private set

    var lastOutlineQueryRequest: OutlineQueryParams? = null
        private set

    fun enqueueSuccess(value: Any) {
        replies += FakeReply.Success(value)
    }

    fun enqueueError(error: RpcError) {
        replies += FakeReply.Error(error)
    }

    fun enqueueTimeout() {
        replies += FakeReply.Timeout
    }

    fun enqueueUnavailable() {
        replies += FakeReply.Unavailable
    }

    fun setAvailability(availability: EngineAvailability) {
        _availability.value = availability
    }

    override suspend fun hello(timeout: Duration): EngineResult<HelloResult> =
        next(timeout)

    override suspend fun status(timeout: Duration): EngineResult<StatusResult> =
        next(timeout)

    override suspend fun fileIndex(
        request: FileIndexParams,
        timeout: Duration,
    ): EngineResult<FileIndexResult> = next(timeout)

    override suspend fun fileChanged(
        request: FileChangedParams,
        timeout: Duration,
    ): EngineResult<AckResult> = next(timeout)

    override suspend fun outlineQuery(
        request: OutlineQueryParams,
        timeout: Duration,
    ): EngineResult<OutlineQueryResult> {
        outlineQueryCalls++
        lastOutlineQueryRequest = request
        return next(timeout)
    }

    override suspend fun agendaBuild(
        request: AgendaBuildParams,
        timeout: Duration,
    ): EngineResult<AgendaBuildResult> {
        agendaBuildCalls++
        return next(timeout)
    }

    override suspend fun captureRender(
        request: CaptureRenderParams,
        timeout: Duration,
    ): EngineResult<CaptureRenderResult> = next(timeout)

    override suspend fun refilePlan(
        request: RefilePlanParams,
        timeout: Duration,
    ): EngineResult<RefilePlanResult> = next(timeout)

    override suspend fun exportRun(
        request: ExportRunParams,
        timeout: Duration,
    ): EngineResult<ExportRunResult> = next(timeout)

    override suspend fun clockTable(
        request: ClockTableParams,
        timeout: Duration,
    ): EngineResult<ClockTableResult> = next(timeout)

    override suspend fun configSet(
        request: ConfigSetParams,
        timeout: Duration,
    ): EngineResult<AckResult> = next(timeout)

    override suspend fun cancel(
        requestId: Long?,
        timeout: Duration,
    ): EngineResult<AckResult> = next(timeout)

    override suspend fun shutdown(timeout: Duration): EngineResult<AckResult> {
        val result: EngineResult<AckResult> = next(timeout)
        if (result is EngineResult.Success) {
            _availability.value = EngineAvailability.UNAVAILABLE
        }
        return result
    }

    private suspend fun <T> next(timeout: Duration): EngineResult<T> {
        if (timeout <= Duration.ZERO) {
            return EngineResult.Failure(RpcError.of(EmacsErrorCode.TIMEOUT, "Timeout"))
        }
        if (_availability.value != EngineAvailability.AVAILABLE) {
            return EngineResult.Failure(
                RpcError.of(EmacsErrorCode.CRASHED, "Emacs engine is unavailable"),
            )
        }
        if (delayMillis > 0) delay(delayMillis)

        val reply = replies.removeFirstOrNull()
            ?: return EngineResult.Failure(
                RpcError.of(EmacsErrorCode.CRASHED, "No scripted fake response"),
            )
        return when (reply) {
            is FakeReply.Success -> {
                @Suppress("UNCHECKED_CAST")
                EngineResult.Success(reply.value as T)
            }

            is FakeReply.Error -> EngineResult.Failure(reply.error)
            FakeReply.Timeout -> EngineResult.Failure(
                RpcError.of(EmacsErrorCode.TIMEOUT, "Request timed out"),
            )

            FakeReply.Unavailable -> EngineResult.Failure(
                RpcError.of(EmacsErrorCode.CRASHED, "Emacs engine is unavailable"),
            )
        }
    }
}
