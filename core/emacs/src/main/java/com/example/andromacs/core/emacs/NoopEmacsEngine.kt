package com.example.andromacs.core.emacs

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Duration

/**
 * Engine used when the Emacs launch failed (ADR-0024, S-008 FR-1); there is
 * no user-facing off-switch (S-063).
 *
 * Every call fails immediately with a CRASHED/unavailable error; no file or
 * state is touched. [availability] is UNAVAILABLE.
 */
class NoopEmacsEngine : EmacsEngine {

    private val _availability = MutableStateFlow(EngineAvailability.UNAVAILABLE)

    override val availability: StateFlow<EngineAvailability> = _availability.asStateFlow()

    override val protocolVersion: String = EmacsEngine.PROTOCOL_VERSION

    override suspend fun hello(timeout: Duration): EngineResult<HelloResult> = unavailable()

    override suspend fun status(timeout: Duration): EngineResult<StatusResult> = unavailable()

    override suspend fun fileIndex(
        request: FileIndexParams,
        timeout: Duration,
    ): EngineResult<FileIndexResult> = unavailable()

    override suspend fun fileChanged(
        request: FileChangedParams,
        timeout: Duration,
    ): EngineResult<AckResult> = unavailable()

    override suspend fun outlineQuery(
        request: OutlineQueryParams,
        timeout: Duration,
    ): EngineResult<OutlineQueryResult> = unavailable()

    override suspend fun agendaBuild(
        request: AgendaBuildParams,
        timeout: Duration,
    ): EngineResult<AgendaBuildResult> = unavailable()

    override suspend fun captureRender(
        request: CaptureRenderParams,
        timeout: Duration,
    ): EngineResult<CaptureRenderResult> = unavailable()

    override suspend fun refilePlan(
        request: RefilePlanParams,
        timeout: Duration,
    ): EngineResult<RefilePlanResult> = unavailable()

    override suspend fun exportRun(
        request: ExportRunParams,
        timeout: Duration,
    ): EngineResult<ExportRunResult> = unavailable()

    override suspend fun clockTable(
        request: ClockTableParams,
        timeout: Duration,
    ): EngineResult<ClockTableResult> = unavailable()

    override suspend fun configSet(
        request: ConfigSetParams,
        timeout: Duration,
    ): EngineResult<AckResult> = unavailable()

    override suspend fun cancel(
        requestId: Long?,
        timeout: Duration,
    ): EngineResult<AckResult> = unavailable()

    override suspend fun shutdown(timeout: Duration): EngineResult<AckResult> = unavailable()

    private fun unavailable(): EngineResult.Failure =
        EngineResult.Failure(
            RpcError.of(
                EmacsErrorCode.CRASHED,
                "Emacs engine is unavailable",
            ),
        )
}
