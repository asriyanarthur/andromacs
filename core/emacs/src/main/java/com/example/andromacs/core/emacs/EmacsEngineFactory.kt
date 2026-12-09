package com.example.andromacs.core.emacs

import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
 * Holds the current engine and swaps it on request (T-046). Since ADR-0024 the
 * configuration does not change at runtime, so a swap is a (re)start.
 *
 * Reconfiguration is serialized; an unchanged [EmacsEngineConfig] keeps a
 * running engine (no churn), but starts one that is not running. A changed
 * config creates the new engine first, shuts the old one down and only then
 * publishes the new instance. A failed creation falls back to
 * [NoopEmacsEngine], so the UI never sees an exception.
 */
class EmacsEngineProvider(
    initialConfig: EmacsEngineConfig,
    private val shutdownTimeout: Duration = 1.seconds,
    private val create: (EmacsEngineConfig) -> EmacsEngine,
) {

    private val mutex = Mutex()

    private val _engine = MutableStateFlow(createSafely(initialConfig))

    /** Currently active engine; replaced by [reconfigure]. */
    val engine: StateFlow<EmacsEngine> = _engine.asStateFlow()

    private var config: EmacsEngineConfig = initialConfig

    /** `true` when the engine was replaced, `false` when nothing changed. */
    suspend fun reconfigure(next: EmacsEngineConfig): Boolean = mutex.withLock {
        if (next == config && _engine.value !is NoopEmacsEngine) return false
        val replacement = createSafely(next)
        val previous = _engine.value
        _engine.value = replacement
        config = next
        runCatching { previous.shutdown(shutdownTimeout) }
        true
    }

    /**
     * Recreates the engine with the current config (T-047 retry after a crash).
     * Always publishes a new instance, even when the config is unchanged.
     */
    suspend fun restart(): Boolean = mutex.withLock {
        val replacement = createSafely(config)
        val previous = _engine.value
        _engine.value = replacement
        runCatching { previous.shutdown(shutdownTimeout) }
        true
    }

    /**
     * Shuts the current engine down and exposes a [NoopEmacsEngine]. The
     * configuration is kept: [reconfigure] and [restart] start it again.
     */
    suspend fun close(): Unit = mutex.withLock {
        val previous = _engine.value
        _engine.value = NoopEmacsEngine()
        runCatching { previous.shutdown(shutdownTimeout) }
        Unit
    }

    private fun createSafely(config: EmacsEngineConfig): EmacsEngine =
        try {
            create(config)
        } catch (error: Throwable) {
            if (error is VirtualMachineError) throw error
            NoopEmacsEngine()
        }
}
