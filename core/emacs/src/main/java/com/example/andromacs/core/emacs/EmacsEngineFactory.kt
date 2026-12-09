package com.example.andromacs.core.emacs

import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Engine launch configuration (T-046): the bundled distribution (ADR-0012).
 * Emacs is mandatory and always on (ADR-0024) — there is no switch and no
 * external command.
 */
data class EmacsEngineConfig(
    val workingDirectory: Path,
    val allowedRoot: Path,
    val environment: Map<String, String> = emptyMap(),
    val clientConfig: EmacsClientConfig = EmacsClientConfig(),
    /**
     * The bundled distribution: the ELF in `nativeLibraryDir` plus the bridge
     * module from `filesDir`. `null` (absent from this build, or the data tree
     * is not unpacked yet) yields [NoopEmacsEngine].
     */
    val bundled: BundledEmacsInstall? = null,
)

data class EmacsClientConfig(
    val maxPending: Int = EmacsEngineClient.DEFAULT_MAX_PENDING,
    val maxAttempts: Int = EmacsEngineClient.DEFAULT_MAX_ATTEMPTS,
    /**
     * Budget for one `agenda/build` call (OQ-016, S-011). The bundled engine
     * parses the mirror with org on first use, which does not fit in the old
     * 1 s; the native agenda takes over on timeout.
     */
    val agendaTimeout: Duration = DEFAULT_AGENDA_TIMEOUT,
) {
    companion object {
        val DEFAULT_AGENDA_TIMEOUT: Duration = 3.seconds
    }
}

/**
 * Pure factory for the bundled engine (T-046; the only engine source since
 * ADR-0024).
 *
 * A missing bundled distribution, an invalid `ProcessSpec` (working directory
 * outside the mirror, NUL/`~`) or a launcher failure all fall back to
 * [NoopEmacsEngine]: a broken engine never crashes the app, and the UI reports
 * it as unavailable (ADR-0024, OQ-049).
 *
 * [EmacsEngineConfig.bundled] is the ELF in `nativeLibraryDir` plus the bridge
 * module from `filesDir` (ADR-0012). There is no external command: it was
 * removed together with the off-switch (ADR-0024, OQ-050).
 */
object EmacsEngineFactory {

    fun create(
        config: EmacsEngineConfig,
        launcher: EmacsProcessLauncher,
    ): EmacsEngine {
        val bundled = config.bundled ?: return NoopEmacsEngine()
        val spec = try {
            ProcessSpecBuilder.build(
                executable = bundled.executable,
                arguments = bundled.arguments(),
                workingDirectory = config.workingDirectory,
                allowedRoot = config.allowedRoot,
                environment = config.environment + bundled.environment,
                allowedArgumentPaths = setOf(bundled.initFile),
            )
        } catch (error: Exception) {
            return NoopEmacsEngine()
        }

        val process = try {
            launcher.launch(spec)
        } catch (error: Throwable) {
            // A broken engine must never take the app down (ADR-0024); this
            // also covers platform gaps such as NoSuchFieldError on Android.
            if (error is VirtualMachineError) throw error
            return NoopEmacsEngine()
        }

        val transport = ProcessClosingTransport(
            delegate = StdioEmacsTransport(process.input, process.output),
            process = process,
        )
        val client = EmacsEngineClient(
            transport = transport,
            maxPending = config.clientConfig.maxPending,
            maxAttempts = config.clientConfig.maxAttempts,
        )
        return ClosingEmacsEngine(client, transport)
    }

    /** Closes the sidecar even when the `shutdown` RPC times out or fails. */
    private class ClosingEmacsEngine(
        private val delegate: EmacsEngine,
        private val transport: EmacsTransport,
    ) : EmacsEngine by delegate {

        override suspend fun shutdown(timeout: Duration): EngineResult<AckResult> =
            try {
                delegate.shutdown(timeout)
            } finally {
                runCatching { transport.close() }
            }
    }

    /** Terminates the process once the stdio transport is closed. */
    private class ProcessClosingTransport(
        private val delegate: EmacsTransport,
        private val process: LaunchedEmacsProcess,
    ) : EmacsTransport by delegate {

        override suspend fun close() {
            try {
                delegate.close()
            } finally {
                runCatching { process.close() }
            }
        }
    }
}

/**
 * Holds the current engine and restores it when it dies (T-046; S-063).
 *
 * The published engine is one stable [RecoveringEngine] for the whole
 * lifetime: it forwards calls to the current engine and restores a dead one
 * (S-063 FR-3), so references taken before a restart keep working.
 *
 * Starts run in [scope] — the application scope: a caller's timeout cancels
 * only its own wait, never the recovery (FR-3.4). A start has two phases
 * (FR-3.3): (a) stop the previous process, launch the new one, [onReady]
 * (the handshake) — callers wait for this; (b) [onSettled] (tags, mirror
 * reconciliation) — detached and never awaited, so a reconciliation holding
 * the mirror-sync mutex cannot deadlock against a caller waiting for a start.
 * Both callbacks address the raw engine inside a [Handshake] context: their
 * calls never trigger another restore.
 *
 * Automatic starts are rate-limited (FR-3.5); a start in flight is joined,
 * never duplicated. The first start is registered at construction, before
 * any caller can observe the holder.
 */
class EmacsEngineProvider(
    private val scope: CoroutineScope,
    private val firstConfig: suspend () -> EmacsEngineConfig,
    private val shutdownTimeout: Duration = 1.seconds,
    private val autoRestartInterval: Duration = DEFAULT_AUTO_RESTART_INTERVAL,
    private val create: (EmacsEngineConfig) -> EmacsEngine,
    /** Phase (a): the handshake; `true` when the engine answered. */
    private val onReady: suspend (EmacsEngine) -> Boolean = { true },
    /** Phase (b): best-effort settle; never awaited by callers. */
    private val onSettled: suspend (EmacsEngine) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val mutex = Mutex()
    private val deputy = RecoveringEngine(this)

    private var config: EmacsEngineConfig? = null

    @Volatile
    private var current: EmacsEngine = NoopEmacsEngine()

    /** Phase (a) of the start in flight; `null` when no start is running. */
    @Volatile
    private var inFlight: CompletableDeferred<Unit>? = null

    private var lastAutoStartAt: Long? = null

    /** Phase (a) of the last start succeeded. */
    @Volatile
    private var ready = false

    /** Last availability reported by the current engine. */
    @Volatile
    private var known: EngineAvailability = EngineAvailability.UNAVAILABLE

    private var availabilityCollector: Job? = null

    private val _engine = MutableStateFlow<EmacsEngine>(deputy)

    /** The published engine: one stable instance for the whole lifetime. */
    val engine: StateFlow<EmacsEngine> = _engine.asStateFlow()

    init {
        val pending = CompletableDeferred<Unit>()
        inFlight = pending
        scope.launch {
            val next = try {
                firstConfig()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                null
            }
            if (next == null) {
                mutex.withLock {
                    if (inFlight === pending) inFlight = null
                    publishAvailability()
                }
                pending.complete(Unit)
            } else {
                runStart(next, pending)
            }
        }
    }

    /**
     * Starts the engine with [next] unless the same configuration is already
     * running or starting; waits for phase (a). Used by the settings screen.
     *
     * @return `true` when a start was performed
     */
    suspend fun reconfigure(next: EmacsEngineConfig): Boolean {
        val wait = mutex.withLock {
            // Join a start in flight even before its config is known: the
            // app-start refresh must not race the holder's first start into
            // a second process (T-349 gate).
            if (inFlight != null) return@withLock null
            val running = ready && known == EngineAvailability.AVAILABLE
            if (next == config && running) return@withLock null
            beginStart(next, automatic = false)
        } ?: return false
        wait.await()
        return true
    }

    /**
     * Manual restart («Перезапустить», S-063 FR-4): always starts, resets the
     * automatic-start limiter; joins a start already in flight.
     */
    suspend fun restart(): Boolean {
        val wait = mutex.withLock {
            inFlight?.let { return@withLock it }
            val next = config ?: return@withLock null
            beginStart(next, automatic = false)
        } ?: return false
        wait.await()
        return true
    }

    /** The raw engine the deputy forwards to. */
    internal fun currentEngine(): EmacsEngine = current

    /** Derived availability (S-063 FR-4). */
    internal fun stateNow(): EngineAvailability = when {
        inFlight != null -> EngineAvailability.STARTING
        ready && known == EngineAvailability.AVAILABLE -> EngineAvailability.AVAILABLE
        else -> EngineAvailability.UNAVAILABLE
    }

    /**
     * Makes the engine usable: joins a start in flight, or starts one when the
     * limiter allows (S-063 FR-3.1). Returns when phase (a) is over.
     */
    internal suspend fun ensureRunning(deadEngine: EmacsEngine? = null) {
        val wait = mutex.withLock {
            if (deadEngine == null && ready && known == EngineAvailability.AVAILABLE) {
                return@withLock null
            }
            if (deadEngine != null && current !== deadEngine) {
                // Someone already restored it: join their start, if any.
                return@withLock inFlight
            }
            inFlight?.let { return@withLock it }
            if (!autoRestartAllowed()) return@withLock null
            val next = config ?: return@withLock null
            beginStart(next, automatic = true)
        }
        wait?.await()
    }

    /** Requests a start without waiting for it (S-063 FR-3.2, exportRun). */
    internal fun requestRestart() {
        scope.launch { ensureRunning() }
    }

    /** Called under [mutex]: registers and launches a start. */
    private fun beginStart(next: EmacsEngineConfig, automatic: Boolean): CompletableDeferred<Unit> {
        val pending = CompletableDeferred<Unit>()
        inFlight = pending
        if (automatic) lastAutoStartAt = clock() else lastAutoStartAt = null
        scope.launch { runStart(next, pending) }
        return pending
    }

    private fun autoRestartAllowed(): Boolean {
        val last = lastAutoStartAt ?: return true
        return clock() - last >= autoRestartInterval.inWholeMilliseconds
    }

    private suspend fun runStart(next: EmacsEngineConfig, pending: CompletableDeferred<Unit>) {
        val (previous, engine) = mutex.withLock {
            val prev = current
            val created = createSafely(next)
            current = created
            config = next
            ready = false
            known = EngineAvailability.STARTING
            publishAvailability()
            observeAvailability(created)
            prev to created
        }
        try {
            runCatching { previous.shutdown(shutdownTimeout) }
            val ok = try {
                withContext(Handshake) { onReady(engine) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                false
            }
            val superseded = mutex.withLock {
                if (current !== engine) return@withLock true
                ready = ok
                if (ok) known = EngineAvailability.AVAILABLE
                publishAvailability()
                false
            }
            if (ok && !superseded) {
                scope.launch {
                    val still = mutex.withLock { current === engine }
                    if (still) withContext(Handshake) { runCatching { onSettled(engine) } }
                }
            }
        } finally {
            mutex.withLock {
                if (inFlight === pending) inFlight = null
                publishAvailability()
            }
            pending.complete(Unit)
        }
    }

    private fun observeAvailability(engine: EmacsEngine) {
        availabilityCollector?.cancel()
        availabilityCollector = scope.launch {
            engine.availability.collect { value ->
                mutex.withLock {
                    if (current === engine) {
                        known = value
                        publishAvailability()
                    }
                }
            }
        }
    }

    /** Called under [mutex]. */
    private fun publishAvailability() {
        deputy.setAvailability(stateNow())
    }

    private fun createSafely(config: EmacsEngineConfig): EmacsEngine =
        try {
            create(config)
        } catch (error: Throwable) {
            if (error is VirtualMachineError) throw error
            NoopEmacsEngine()
        }

    companion object {
        /** S-063 FR-3.5: at most one automatic start per this interval. */
        val DEFAULT_AUTO_RESTART_INTERVAL: Duration = 5.seconds
    }
}

/**
 * The published engine (S-063): forwards every call to the holder's current
 * engine; a call that finds the transport dead (`CRASHED`) restores the engine
 * once and repeats on the restored instance (FR-3.2). `exportRun` is not
 * repeated (the bridge refuses to overwrite its output file); `shutdown` and
 * `cancel` are plain forwards. Calls made inside a [Handshake] context — the
 * holder's own start — never restore.
 */
internal class RecoveringEngine(
    private val provider: EmacsEngineProvider,
) : EmacsEngine {

    private val _availability = MutableStateFlow(EngineAvailability.UNAVAILABLE)

    override val availability: StateFlow<EngineAvailability> = _availability.asStateFlow()

    override val protocolVersion: String = EmacsEngine.PROTOCOL_VERSION

    internal fun setAvailability(value: EngineAvailability) {
        _availability.value = value
    }

    override suspend fun awaitAvailability(): EngineAvailability {
        provider.ensureRunning()
        return provider.stateNow()
    }

    override suspend fun hello(timeout: Duration): EngineResult<HelloResult> =
        call { it.hello(timeout) }

    override suspend fun status(timeout: Duration): EngineResult<StatusResult> =
        call { it.status(timeout) }

    override suspend fun fileIndex(
        request: FileIndexParams,
        timeout: Duration,
    ): EngineResult<FileIndexResult> = call { it.fileIndex(request, timeout) }

    override suspend fun fileChanged(
        request: FileChangedParams,
        timeout: Duration,
    ): EngineResult<AckResult> = call { it.fileChanged(request, timeout) }

    override suspend fun outlineQuery(
        request: OutlineQueryParams,
        timeout: Duration,
    ): EngineResult<OutlineQueryResult> = call { it.outlineQuery(request, timeout) }

    override suspend fun agendaBuild(
        request: AgendaBuildParams,
        timeout: Duration,
    ): EngineResult<AgendaBuildResult> = call { it.agendaBuild(request, timeout) }

    override suspend fun captureRender(
        request: CaptureRenderParams,
        timeout: Duration,
    ): EngineResult<CaptureRenderResult> = call { it.captureRender(request, timeout) }

    override suspend fun refilePlan(
        request: RefilePlanParams,
        timeout: Duration,
    ): EngineResult<RefilePlanResult> = call { it.refilePlan(request, timeout) }

    override suspend fun exportRun(
        request: ExportRunParams,
        timeout: Duration,
    ): EngineResult<ExportRunResult> = callOnce { it.exportRun(request, timeout) }

    override suspend fun clockTable(
        request: ClockTableParams,
        timeout: Duration,
    ): EngineResult<ClockTableResult> = call { it.clockTable(request, timeout) }

    override suspend fun configSet(
        request: ConfigSetParams,
        timeout: Duration,
    ): EngineResult<AckResult> = call { it.configSet(request, timeout) }

    override suspend fun cancel(
        requestId: Long?,
        timeout: Duration,
    ): EngineResult<AckResult> = provider.currentEngine().cancel(requestId, timeout)

    override suspend fun shutdown(timeout: Duration): EngineResult<AckResult> =
        provider.currentEngine().shutdown(timeout)

    private suspend fun <T> call(block: suspend (EmacsEngine) -> EngineResult<T>): EngineResult<T> {
        val engine = provider.currentEngine()
        val result = block(engine)
        if (!isDead(result) || inHandshake()) return result
        // The call's own CRASHED answer is authoritative evidence of death:
        // the holder's collected availability may lag behind it.
        provider.ensureRunning(deadEngine = engine)
        val restored = provider.currentEngine()
        if (restored === engine || provider.stateNow() != EngineAvailability.AVAILABLE) return result
        return block(restored)
    }

    private suspend fun <T> callOnce(block: suspend (EmacsEngine) -> EngineResult<T>): EngineResult<T> {
        val engine = provider.currentEngine()
        val result = block(engine)
        if (isDead(result) && !inHandshake()) provider.requestRestart()
        return result
    }

    private fun isDead(result: EngineResult<*>): Boolean =
        result is EngineResult.Failure && result.error.code == EmacsErrorCode.CRASHED.code

    private suspend fun inHandshake(): Boolean = currentCoroutineContext()[Handshake.Key] != null
}

/** Marks the holder's own start calls: they address the raw engine (S-063 FR-3.3). */
internal object Handshake : AbstractCoroutineContextElement(Key) {
    object Key : CoroutineContext.Key<Handshake>
}
