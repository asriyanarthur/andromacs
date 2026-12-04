package com.example.andromacs.core.emacs

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Protocol client over [EmacsTransport] (S-008 FR-7, T-043).
 *
 * - one active request at a time; `maxPending` bounds waiting calls (`-32003`);
 * - every request has a [timeout]; a cancellation of the active call aborts it;
 * - responses are matched by monotonic id; foreign/duplicate ids are ignored;
 * - malformed/transport failures map to `-32700`/`-32004`; parse/crash marks
 *   availability UNAVAILABLE;
 * - idempotent calls retry with exponential backoff; capture/refile/export do not;
 * - `hello` is the recovery handshake from UNAVAILABLE.
 */
class EmacsEngineClient(
    private val transport: EmacsTransport,
    private val maxPending: Int = DEFAULT_MAX_PENDING,
    private val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
    private val retryDelay: (attempt: Int) -> Duration = { attempt ->
        (100L shl (attempt - 1).coerceAtLeast(0)).milliseconds
    },
) : EmacsEngine {

    init {
        require(maxPending > 0) { "maxPending must be > 0: $maxPending" }
        require(maxAttempts > 0) { "maxAttempts must be > 0: $maxAttempts" }
    }

    private val _availability = MutableStateFlow(EngineAvailability.STARTING)

    override val availability: StateFlow<EngineAvailability> = _availability.asStateFlow()

    override val protocolVersion: String = EmacsEngine.PROTOCOL_VERSION

    private val ids = AtomicLong(0)

    private val pendingLock = Mutex()
    private var pending = 0

    private val activeLock = Mutex()

    @Volatile
    private var activeJob: Job? = null

    override suspend fun hello(timeout: Duration): EngineResult<HelloResult> =
        call(EmacsCall.Hello(), timeout, idempotent = true, decoder = EmacsResultCodec::hello)

    override suspend fun status(timeout: Duration): EngineResult<StatusResult> =
        call(EmacsCall.Status(), timeout, idempotent = true, decoder = EmacsResultCodec::status)

    override suspend fun fileIndex(
        request: FileIndexParams,
        timeout: Duration,
    ): EngineResult<FileIndexResult> =
        call(EmacsCall.FileIndex(request), timeout, true, EmacsResultCodec::fileIndex)

    override suspend fun fileChanged(
        request: FileChangedParams,
        timeout: Duration,
    ): EngineResult<AckResult> =
        call(EmacsCall.FileChanged(request), timeout, true, EmacsResultCodec::ack)

    override suspend fun outlineQuery(
        request: OutlineQueryParams,
        timeout: Duration,
    ): EngineResult<OutlineQueryResult> =
        call(EmacsCall.OutlineQuery(request), timeout, true, EmacsResultCodec::outlineQuery)

    override suspend fun agendaBuild(
        request: AgendaBuildParams,
        timeout: Duration,
    ): EngineResult<AgendaBuildResult> =
        call(EmacsCall.AgendaBuild(request), timeout, true, EmacsResultCodec::agendaBuild)

    override suspend fun captureRender(
        request: CaptureRenderParams,
        timeout: Duration,
    ): EngineResult<CaptureRenderResult> =
        call(EmacsCall.CaptureRender(request), timeout, false, EmacsResultCodec::captureRender)

    override suspend fun refilePlan(
        request: RefilePlanParams,
        timeout: Duration,
    ): EngineResult<RefilePlanResult> =
        call(EmacsCall.RefilePlan(request), timeout, false, EmacsResultCodec::refilePlan)

    override suspend fun exportRun(
        request: ExportRunParams,
        timeout: Duration,
    ): EngineResult<ExportRunResult> =
        call(EmacsCall.ExportRun(request), timeout, false, EmacsResultCodec::exportRun)

    override suspend fun clockTable(
        request: ClockTableParams,
        timeout: Duration,
    ): EngineResult<ClockTableResult> =
        call(EmacsCall.ClockTable(request), timeout, true, EmacsResultCodec::clockTable)

    override suspend fun configSet(
        request: ConfigSetParams,
        timeout: Duration,
    ): EngineResult<AckResult> =
        call(EmacsCall.ConfigSet(request), timeout, true, EmacsResultCodec::ack)

    override suspend fun cancel(
        requestId: Long?,
        timeout: Duration,
    ): EngineResult<AckResult> {
        activeJob?.cancel()
        return try {
            transport.cancelActive()
            EngineResult.Success(AckResult())
        } catch (error: Exception) {
            EngineResult.Failure(
                RpcError.of(EmacsErrorCode.CRASHED, error.message ?: "Cancel failed"),
            )
        }
    }

    override suspend fun shutdown(timeout: Duration): EngineResult<AckResult> {
        val result = call(EmacsCall.Shutdown(), timeout, true, EmacsResultCodec::ack)
        if (result is EngineResult.Success) {
            try {
                transport.close()
            } catch (error: Exception) {
                return EngineResult.Failure(
                    RpcError.of(EmacsErrorCode.CRASHED, error.message ?: "Close failed"),
                )
            }
            _availability.value = EngineAvailability.UNAVAILABLE
        }
        return result
    }

    private suspend fun <T> call(
        call: EmacsCall,
        timeout: Duration,
        idempotent: Boolean,
        decoder: (JsonValue?) -> T?,
    ): EngineResult<T> {
        val accepted = pendingLock.withLock {
            if (pending >= maxPending) {
                false
            } else {
                pending++
                true
            }
        }
        if (!accepted) {
            return EngineResult.Failure(
                RpcError.of(EmacsErrorCode.BUSY, "Request queue is full"),
            )
        }

        try {
            return activeLock.withLock {
                coroutineScope {
                    val job = async {
                        attemptLoop(call, timeout, idempotent, decoder)
                    }
                    activeJob = job
                    try {
                        job.await()
                    } catch (cancellation: CancellationException) {
                        if (!currentCoroutineContext().isActive) throw cancellation
                        EngineResult.Failure(
                            RpcError.of(EmacsErrorCode.TIMEOUT, "Request cancelled"),
                        )
                    } finally {
                        if (activeJob === job) activeJob = null
                    }
                }
            }
        } finally {
            pendingLock.withLock { pending-- }
        }
    }

    private suspend fun <T> attemptLoop(
        call: EmacsCall,
        timeout: Duration,
        idempotent: Boolean,
        decoder: (JsonValue?) -> T?,
    ): EngineResult<T> {
        var attempt = 0
        while (true) {
            val result = performOnce(call, timeout, decoder)
            if (result is EngineResult.Success) {
                _availability.value = EngineAvailability.AVAILABLE
                return result
            }
            if (result is EngineResult.Failure) {
                when (result.error.code) {
                    EmacsErrorCode.PARSE.code,
                    EmacsErrorCode.CRASHED.code,
                    -> _availability.value = EngineAvailability.UNAVAILABLE

                    else -> Unit
                }
                if (!idempotent ||
                    attempt >= maxAttempts - 1 ||
                    !isRetryable(result.error.code)
                ) {
                    return result
                }
            }
            attempt++
            delay(retryDelay(attempt).inWholeMilliseconds)
        }
    }

    private suspend fun <T> performOnce(
        call: EmacsCall,
        timeout: Duration,
        decoder: (JsonValue?) -> T?,
    ): EngineResult<T> {
        val id = ids.incrementAndGet()
        return try {
            withTimeout(timeout.inWholeMilliseconds) {
                transport.connect(timeout)
                val request = call.toRequest(id)
                // The transport owns NDJSON framing and appends the LF itself
                // (StdioEmacsTransport rejects embedded CR/LF); sending
                // encodeNdjson here would double-terminate the message.
                transport.send(JsonRpcCodec.encodeRequest(request))
                receiveFor(id, timeout, decoder)
            }
        } catch (timeout: TimeoutCancellationException) {
            EngineResult.Failure(RpcError.of(EmacsErrorCode.TIMEOUT, "Request timed out"))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: EmacsProtocolException) {
            EngineResult.Failure(error.rpcError)
        } catch (error: Exception) {
            EngineResult.Failure(
                RpcError.of(EmacsErrorCode.CRASHED, error.message ?: error.javaClass.simpleName),
            )
        }
    }

    private suspend fun <T> receiveFor(
        id: Long,
        timeout: Duration,
        decoder: (JsonValue?) -> T?,
    ): EngineResult<T> {
        return try {
            withTimeout(timeout.inWholeMilliseconds) {
                while (true) {
                    val line = transport.receive()
                        ?: return@withTimeout EngineResult.Failure(
                            RpcError.of(EmacsErrorCode.CRASHED, "Transport closed"),
                        )
                    when (val decoded = JsonRpcCodec.decode(line)) {
                        is DecodeResult.Failure -> return@withTimeout EngineResult.Failure(decoded.error)
                        is DecodeResult.Success -> when (val message = decoded.message) {
                            is JsonRpcMessage.Request -> Unit
                            is JsonRpcMessage.Response -> {
                                if (message.response.id != id) continue
                                val error = message.response.error
                                if (error != null) {
                                    return@withTimeout EngineResult.Failure(error)
                                }
                                val value = decoder(message.response.result)
                                if (value == null) {
                                    return@withTimeout EngineResult.Failure(
                                        RpcError.of(
                                            EmacsErrorCode.PARSE,
                                            "Malformed result for id $id",
                                        ),
                                    )
                                }
                                return@withTimeout EngineResult.Success(value)
                            }
                        }
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                EngineResult.Failure(RpcError.of(EmacsErrorCode.PARSE, "No response"))
            }
        } catch (timeout: TimeoutCancellationException) {
            EngineResult.Failure(RpcError.of(EmacsErrorCode.TIMEOUT, "Request timed out"))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            EngineResult.Failure(
                RpcError.of(EmacsErrorCode.CRASHED, error.message ?: error.javaClass.simpleName),
            )
        }
    }

    private fun isRetryable(code: Int): Boolean =
        code == EmacsErrorCode.TIMEOUT.code ||
            code == EmacsErrorCode.CRASHED.code ||
            code == EmacsErrorCode.BUSY.code

    companion object {
        const val DEFAULT_MAX_PENDING: Int = 8
        const val DEFAULT_MAX_ATTEMPTS: Int = 3
    }
}
