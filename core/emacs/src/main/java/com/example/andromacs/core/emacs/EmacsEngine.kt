package com.example.andromacs.core.emacs

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Engine state exposed to the UI and client (S-008 FR-2). */
enum class EngineAvailability {
    AVAILABLE,
    STARTING,
    UNAVAILABLE,
}

/** Typed result of an engine call; errors are wire-level [RpcError]s. */
sealed interface EngineResult<out T> {
    data class Success<T>(val value: T) : EngineResult<T>

    data class Failure(val error: RpcError) : EngineResult<Nothing>
}

/**
 * Org semantic engine (S-008, docs/09). Emacs is mandatory and always on
 * (ADR-0024): the engine starts with the app and restores itself after a
 * process death (S-063).
 *
 * The interface is typed on the T-041 protocol models. It lives in the pure
 * JVM `:core:emacs` module; Android/transport implementations are added later.
 * `availability` is a Flow so a client can observe STARTING/UNAVAILABLE without
 * blocking base scenarios.
 */
interface EmacsEngine {

    val availability: Flow<EngineAvailability>

    val protocolVersion: String

    /**
     * Makes the engine ready for a call, restoring it when it is not running
     * (S-063 FR-3.1). The default implementation returns the current state
     * without waiting; the engine holder overrides it with the restore rules.
     * Callers with a timeout budget invoke it inside their own timeout
     * (S-063 FR-3.4).
     */
    suspend fun awaitAvailability(): EngineAvailability = availability.first()

    suspend fun hello(timeout: Duration = DEFAULT_TIMEOUT): EngineResult<HelloResult>

    suspend fun status(timeout: Duration = DEFAULT_TIMEOUT): EngineResult<StatusResult>

    suspend fun fileIndex(
        request: FileIndexParams,
        timeout: Duration = DEFAULT_TIMEOUT,
    ): EngineResult<FileIndexResult>

    suspend fun fileChanged(
        request: FileChangedParams,
        timeout: Duration = DEFAULT_TIMEOUT,
    ): EngineResult<AckResult>

    suspend fun outlineQuery(
        request: OutlineQueryParams,
        timeout: Duration = DEFAULT_TIMEOUT,
    ): EngineResult<OutlineQueryResult>

    suspend fun agendaBuild(
        request: AgendaBuildParams,
        timeout: Duration = DEFAULT_TIMEOUT,
    ): EngineResult<AgendaBuildResult>

    suspend fun captureRender(
        request: CaptureRenderParams,
        timeout: Duration = DEFAULT_TIMEOUT,
    ): EngineResult<CaptureRenderResult>

    suspend fun refilePlan(
        request: RefilePlanParams,
        timeout: Duration = DEFAULT_TIMEOUT,
    ): EngineResult<RefilePlanResult>

    suspend fun exportRun(
        request: ExportRunParams,
        timeout: Duration = DEFAULT_TIMEOUT,
    ): EngineResult<ExportRunResult>

    suspend fun clockTable(
        request: ClockTableParams,
        timeout: Duration = DEFAULT_TIMEOUT,
    ): EngineResult<ClockTableResult>

    /**
     * Applies the app settings to the engine's Org configuration
     * (`config/set`, S-054 FR-4). Idempotent — a retry with the same list is
     * harmless; v1 carries only the non-inherited tag list.
     */
    suspend fun configSet(
        request: ConfigSetParams,
        timeout: Duration = DEFAULT_TIMEOUT,
    ): EngineResult<AckResult>

    suspend fun cancel(
        requestId: Long? = null,
        timeout: Duration = DEFAULT_TIMEOUT,
    ): EngineResult<AckResult>

    suspend fun shutdown(
        timeout: Duration = DEFAULT_TIMEOUT,
    ): EngineResult<AckResult>

    companion object {
        const val PROTOCOL_VERSION: String = "1"
        val DEFAULT_TIMEOUT: Duration = 10.seconds
    }
}
