package com.example.andromacs.core.emacs

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The engine holder and its published deputy (S-063 FR-3, T-348): restore on
 * death, rate limit, joined starts, handshake phases, cancellation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EmacsEngineProviderTest {

    private val root = Files.createTempDirectory("andromacs-provider-test")

    private val config = EmacsEngineConfig(workingDirectory = root, allowedRoot = root)

    private var now = 0L

    /** Scriptable engine: [dead] answers CRASHED and reports UNAVAILABLE. */
    private class ScriptEngine(
        val dead: Boolean = false,
        private val helloFails: Boolean = false,
    ) : EmacsEngine by NoopEmacsEngine() {

        private val state = MutableStateFlow(
            if (dead) EngineAvailability.UNAVAILABLE else EngineAvailability.AVAILABLE,
        )

        override val availability: Flow<EngineAvailability> = state

        var calls = 0
        var exports = 0
        var shutdowns = 0

        override suspend fun hello(timeout: Duration): EngineResult<HelloResult> =
            if (dead || helloFails) {
                crashed()
            } else {
                EngineResult.Success(HelloResult(protocolVersion = "1", engineVersion = "31.1"))
            }

        override suspend fun configSet(
            request: ConfigSetParams,
            timeout: Duration,
        ): EngineResult<AckResult> {
            calls++
            return if (dead) crashed() else EngineResult.Success(AckResult())
        }

        override suspend fun exportRun(
            request: ExportRunParams,
            timeout: Duration,
        ): EngineResult<ExportRunResult> {
            exports++
            return if (dead) crashed() else EngineResult.Success(ExportRunResult("out.html"))
        }

        override suspend fun shutdown(timeout: Duration): EngineResult<AckResult> {
            shutdowns++
            return EngineResult.Success(AckResult())
        }

        private fun crashed(): EngineResult.Failure =
            EngineResult.Failure(RpcError.of(EmacsErrorCode.CRASHED, "Transport closed"))
    }

    /**
     * The holder gets its own unconfined test scope: starts run inline and
     * deterministically; the scope dies with the test.
     */
    private fun kotlinx.coroutines.test.TestScope.provider(
        create: (EmacsEngineConfig) -> EmacsEngine,
        firstConfig: suspend () -> EmacsEngineConfig = { config },
        onReady: suspend (EmacsEngine) -> Boolean = { true },
        onSettled: suspend (EmacsEngine) -> Unit = {},
    ): EmacsEngineProvider {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        backgroundScope.coroutineContext[Job]?.invokeOnCompletion { scope.cancel() }
        return EmacsEngineProvider(
            scope = scope,
            firstConfig = firstConfig,
            create = create,
            onReady = onReady,
            onSettled = onSettled,
            clock = { now },
        )
    }

    @Test
    fun `a call that finds the transport dead is repeated on the restored engine`() = runTest {
        // S-063 AC-3 / TC-2: the fake dies mid-call; the same call succeeds on
        // the restored engine and exactly one new instance was created.
        val created = mutableListOf<ScriptEngine>()
        val provider = provider(create = {
            ScriptEngine(dead = created.isEmpty()).also(created::add)
        })
        advanceUntilIdle()
        val deputy = provider.engine.value

        val result = deputy.configSet(ConfigSetParams(emptyList()), 1.seconds)
        advanceUntilIdle()

        assertIs<EngineResult.Success<AckResult>>(result)
        assertEquals(2, created.size)
        assertEquals(1, created[0].calls)
        assertEquals(1, created[1].calls)
        assertEquals(1, created[0].shutdowns)
    }

    @Test
    fun `a timeout neither restarts nor repeats the call`() = runTest {
        // TC-3: TIMEOUT is not a death signal.
        val created = mutableListOf<ScriptEngine>()
        val slow = object : EmacsEngine by ScriptEngine() {
            override suspend fun configSet(
                request: ConfigSetParams,
                timeout: Duration,
            ): EngineResult<AckResult> =
                EngineResult.Failure(RpcError.of(EmacsErrorCode.TIMEOUT, "Request timed out"))
        }
        val provider = provider(create = { slow.also { created.add(ScriptEngine()) } })
        advanceUntilIdle()

        val result = provider.engine.value.configSet(ConfigSetParams(emptyList()), 1.seconds)
        advanceUntilIdle()

        assertIs<EngineResult.Failure>(result)
        assertEquals(EmacsErrorCode.TIMEOUT.code, result.error.code)
        assertEquals(1, created.size)
    }

    @Test
    fun `a second automatic start within the interval does not happen`() = runTest {
        // TC-4 / FR-3.5: the limiter counts from the start of the previous one.
        val created = mutableListOf<ScriptEngine>()
        val provider = provider(create = { ScriptEngine(dead = true).also(created::add) })
        advanceUntilIdle()
        val deputy = provider.engine.value

        assertIs<EngineResult.Failure>(deputy.configSet(ConfigSetParams(emptyList()), 1.seconds))
        advanceUntilIdle()
        assertEquals(2, created.size) // first start + one automatic restore

        assertIs<EngineResult.Failure>(deputy.configSet(ConfigSetParams(emptyList()), 1.seconds))
        advanceUntilIdle()
        assertEquals(2, created.size) // inside the 5 s window: no new start

        now += 5_000
        assertIs<EngineResult.Failure>(deputy.configSet(ConfigSetParams(emptyList()), 1.seconds))
        advanceUntilIdle()
        assertEquals(3, created.size)

        // A manual restart is never limited.
        assertTrue(provider.restart())
        advanceUntilIdle()
        assertEquals(4, created.size)
    }

    @Test
    fun `readiness restores an engine that is not running`() = runTest {
        // TC-9 / FR-3.1: a failed launch (Noop-like dead engine) is restored by
        // the readiness check, not only by a failed call.
        val created = mutableListOf<ScriptEngine>()
        val provider = provider(create = {
            ScriptEngine(dead = created.isEmpty()).also(created::add)
        })
        advanceUntilIdle()

        val state = provider.engine.value.awaitAvailability()
        advanceUntilIdle()

        assertEquals(EngineAvailability.AVAILABLE, state)
        assertEquals(2, created.size)
    }

    @Test
    fun `two concurrent calls share one restore`() = runTest {
        // TC-10 / §8: both waiters repeat on the same restored engine.
        val created = mutableListOf<ScriptEngine>()
        val provider = provider(create = {
            ScriptEngine(dead = created.isEmpty()).also(created::add)
        })
        advanceUntilIdle()
        val deputy = provider.engine.value

        val a = async { deputy.configSet(ConfigSetParams(emptyList()), 1.seconds) }
        val b = async { deputy.configSet(ConfigSetParams(emptyList()), 1.seconds) }
        advanceUntilIdle()

        assertIs<EngineResult.Success<AckResult>>(a.await())
        assertIs<EngineResult.Success<AckResult>>(b.await())
        assertEquals(2, created.size)
    }

    @Test
    fun `the handshake phases run once per start and never restore`() = runTest {
        // TC-11 / FR-3.3: a CRASHED answer to a call made inside the handshake
        // must not start another engine.
        val created = mutableListOf<ScriptEngine>()
        var readyCalls = 0
        var settledCalls = 0
        lateinit var deputy: EmacsEngine
        val provider = provider(
            create = { ScriptEngine(dead = true).also(created::add) },
            onReady = { engine ->
                readyCalls++
                // A handshake call on a dead engine: CRASHED, but no restore.
                deputy.configSet(ConfigSetParams(emptyList()), 1.seconds)
                false
            },
            onSettled = { settledCalls++ },
        )
        deputy = provider.engine.value
        advanceUntilIdle()

        assertEquals(1, created.size)
        assertEquals(1, readyCalls)
        assertEquals(0, settledCalls) // phase (b) only after a successful (a)
        assertEquals(EngineAvailability.UNAVAILABLE, provider.engine.value.awaitAvailability())
    }

    @Test
    fun `a successful start settles in the background`() = runTest {
        // TC-11: phase (b) runs once, after phase (a), without being awaited.
        var settled = 0
        val gate = CompletableDeferred<Unit>()
        val provider = provider(
            create = { ScriptEngine() },
            onSettled = {
                settled++
                gate.await()
            },
        )
        advanceUntilIdle()

        assertEquals(EngineAvailability.AVAILABLE, provider.engine.value.awaitAvailability())
        assertEquals(1, settled)
        gate.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun `exportRun is not repeated but requests a restore`() = runTest {
        // TC-13 / M-1: the bridge refuses to overwrite its output file.
        val created = mutableListOf<ScriptEngine>()
        val provider = provider(create = {
            ScriptEngine(dead = created.isEmpty()).also(created::add)
        })
        advanceUntilIdle()

        val result = provider.engine.value.exportRun(
            ExportRunParams(path = "notes.org", format = "html"),
            1.seconds,
        )
        advanceUntilIdle()

        assertIs<EngineResult.Failure>(result)
        assertEquals(1, created[0].exports)
        assertEquals(0, created[1].exports)
        assertEquals(2, created.size) // the restore was requested anyway
    }

    @Test
    fun `cancelling the waiter does not cancel the restore`() = runTest {
        // TC-15 / FR-3.4: the recovery lives in the application scope.
        val created = mutableListOf<ScriptEngine>()
        val provider = provider(
            create = { ScriptEngine().also(created::add) },
            firstConfig = {
                delay(1_000)
                config
            },
        )
        val waiter = launch { provider.engine.value.awaitAvailability() }
        advanceTimeBy(100)
        waiter.cancel()
        advanceUntilIdle()

        assertEquals(1, created.size)
        assertEquals(EngineAvailability.AVAILABLE, provider.engine.value.awaitAvailability())
    }

    @Test
    fun `the readiness wait is bounded by the caller's timeout`() = runTest {
        // TC-16 / FR-3.4: a slow start does not hold the caller past its budget.
        val provider = provider(
            create = { ScriptEngine() },
            firstConfig = {
                delay(1_000)
                config
            },
        )

        val state = withTimeoutOrNull(50.milliseconds) {
            provider.engine.value.awaitAvailability()
        }
        assertEquals(null, state)

        advanceUntilIdle()
        assertEquals(EngineAvailability.AVAILABLE, provider.engine.value.awaitAvailability())
    }

    @Test
    fun `a caller arriving before the first config waits for the app start`() = runTest {
        // TC-17 / N-2: no futile second start while the data tree is unpacked.
        val created = mutableListOf<ScriptEngine>()
        val provider = provider(
            create = { ScriptEngine().also(created::add) },
            firstConfig = {
                delay(1_000)
                config
            },
        )

        val a = async { provider.engine.value.awaitAvailability() }
        val b = async { provider.engine.value.awaitAvailability() }
        advanceUntilIdle()

        assertEquals(EngineAvailability.AVAILABLE, a.await())
        assertEquals(EngineAvailability.AVAILABLE, b.await())
        assertEquals(1, created.size)
    }

    @Test
    fun `a failed handshake leaves the engine unavailable`() = runTest {
        // TC-18 / N-4: STARTING must not stick after a failed phase (a).
        val provider = provider(
            create = { ScriptEngine(helloFails = true) },
            onReady = { engine -> engine.hello(1.seconds) is EngineResult.Success },
        )
        advanceUntilIdle()

        assertEquals(EngineAvailability.UNAVAILABLE, provider.engine.value.awaitAvailability())
        assertEquals(EngineAvailability.UNAVAILABLE, provider.engine.value.availability.first())
    }

    @Test
    fun `reconfigure keeps a running engine and starts one that is not running`() = runTest {
        val created = mutableListOf<ScriptEngine>()
        var fail = true
        val provider = provider(create = {
            if (fail) throw IllegalStateException("not unpacked yet")
            ScriptEngine().also(created::add)
        })
        advanceUntilIdle()
        assertEquals(EngineAvailability.UNAVAILABLE, provider.engine.value.awaitAvailability())

        fail = false
        assertTrue(provider.reconfigure(config))
        advanceUntilIdle()
        assertEquals(1, created.size)
        assertEquals(false, provider.reconfigure(config))
        assertEquals(1, created.size)
    }

    @Test
    fun `restart recreates the engine even with an unchanged config`() = runTest {
        val created = mutableListOf<ScriptEngine>()
        val provider = provider(create = { ScriptEngine().also(created::add) })
        advanceUntilIdle()

        assertTrue(provider.restart())
        advanceUntilIdle()

        assertEquals(2, created.size)
        assertEquals(1, created[0].shutdowns)
    }
}
