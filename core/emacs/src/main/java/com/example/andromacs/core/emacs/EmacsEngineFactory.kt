package com.example.andromacs.core.emacs

import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Engine settings snapshot (T-046): `emacs_engine_enabled` + `emacs_engine_command`. */
data class EmacsEngineConfig(
    val enabled: Boolean = false,
    val command: String? = null,
    val workingDirectory: Path,
    val allowedRoot: Path,
    val environment: Map<String, String> = emptyMap(),
    val clientConfig: EmacsClientConfig = EmacsClientConfig(),
    /**
     * Bundled distribution (ADR-0012). Used only when [command] is blank;
     * an explicitly configured command always wins.
     */
    val bundled: BundledEmacsInstall? = null,
)

data class EmacsClientConfig(
    val maxPending: Int = EmacsEngineClient.DEFAULT_MAX_PENDING,
    val maxAttempts: Int = EmacsEngineClient.DEFAULT_MAX_ATTEMPTS,
    /**
     * Budget for one `agenda/build` call (OQ-016, S-011). The bundled engine
     * parses the mirror with org on first use, which does not fit in the old
     * 1 s; the native agenda takes over on timeout (ADR-0005).
     */
    val agendaTimeout: Duration = DEFAULT_AGENDA_TIMEOUT,
) {
    companion object {
        val DEFAULT_AGENDA_TIMEOUT: Duration = 3.seconds
    }
}

/**
 * Pure factory for the optional engine (T-046).
 *
 * `enabled = false`, a blank [EmacsEngineConfig.command], an invalid
 * `ProcessSpec` (relative executable, working directory outside the mirror,
 * NUL/`~`), or a launcher failure all fall back to [NoopEmacsEngine]: Emacs is
 * never required (ADR-0005) and a broken command never crashes the app.
 *
 * [EmacsEngineConfig.command] is a single absolute executable path; it is never
 * split like a shell command line.
 *
 * When no command is configured (T-057+, ADR-0012), [EmacsEngineConfig.bundled]
 * is used instead: the ELF in `nativeLibraryDir` plus the bridge module from
 * `filesDir`.  An explicitly configured (but invalid) command never silently
 * falls back to the bundled engine — it yields [NoopEmacsEngine], so a typo is
 * visible in the settings screen instead of being masked.
 */
object EmacsEngineFactory {

    fun create(
        config: EmacsEngineConfig,
        launcher: EmacsProcessLauncher,
    ): EmacsEngine {
        if (!config.enabled) return NoopEmacsEngine()
        val launch = when (val validation = EmacsCommandValidator.validate(config.command)) {
            is EmacsCommandValidation.Valid ->
                Launch(validation.executable, emptyList(), emptyMap(), emptySet())

            is EmacsCommandValidation.Invalid -> {
                val bundled = config.bundled ?: return NoopEmacsEngine()
                if (!config.command.isNullOrBlank()) return NoopEmacsEngine()
                Launch(
                    executable = bundled.executable,
                    arguments = bundled.arguments(),
                    environment = bundled.environment,
                    allowedArgumentPaths = setOf(bundled.initFile),
                )
            }
        }

        val spec = try {
            ProcessSpecBuilder.build(
                executable = launch.executable,
                arguments = launch.arguments,
                workingDirectory = config.workingDirectory,
                allowedRoot = config.allowedRoot,
                environment = config.environment + launch.environment,
                allowedArgumentPaths = launch.allowedArgumentPaths,
            )
        } catch (error: Exception) {
            return NoopEmacsEngine()
        }

        val process = try {
            launcher.launch(spec)
        } catch (error: Throwable) {
            // An optional engine must never take the app down (ADR-0005); this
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

    /** Resolved argv/env for one launch, whichever source (custom or bundled). */
    private data class Launch(
        val executable: Path,
        val arguments: List<String>,
        val environment: Map<String, String>,
        val allowedArgumentPaths: Set<Path>,
    )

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
 * Holds the current engine and swaps it when the settings change (T-046).
 *
 * Reconfiguration is serialized; an unchanged [EmacsEngineConfig] keeps the
 * same engine (no churn), a changed one creates the new engine first, shuts the
 * old one down and only then publishes the new instance. A failed creation
 * falls back to [NoopEmacsEngine], so the UI never sees an exception.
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
        if (next == config) return false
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

    /** Shuts the current engine down and exposes a [NoopEmacsEngine]. */
    suspend fun close(): Unit = mutex.withLock {
        val previous = _engine.value
        _engine.value = NoopEmacsEngine()
        config = config.copy(enabled = false, command = null)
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
