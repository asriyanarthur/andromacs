package com.example.andromacs.core.emacs

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration

/** Engine contract/fake tests (T-042). */
class EmacsEngineTest {

    @Test
    fun `noop is unavailable and fails every method`() = runBlocking {
        val engine = NoopEmacsEngine()
        assertEquals(EngineAvailability.UNAVAILABLE, engine.availability.value)
        assertEquals(EmacsEngine.PROTOCOL_VERSION, engine.protocolVersion)

        val results = listOf(
            engine.hello(),
            engine.status(),
            engine.fileIndex(FileIndexParams("a.org", "sha", 1)),
            engine.fileChanged(FileChangedParams("a.org", 1)),
            engine.outlineQuery(OutlineQueryParams("a.org", "TODO")),
            engine.agendaBuild(AgendaBuildParams("TODO")),
            engine.captureRender(CaptureRenderParams("inbox.org", "* %?", revision = 1, hash = "sha")),
            engine.refilePlan(RefilePlanParams("a.org", 1, "b.org", 2, 5, "sha", 7, "sha")),
            engine.exportRun(ExportRunParams("a.org", "html")),
            engine.configSet(ConfigSetParams(listOf("ARCHIVE"))),
            engine.cancel(7),
            engine.shutdown(),
        )

        results.forEach { result ->
            val failure = assertIs<EngineResult.Failure>(result)
            assertEquals(EmacsErrorCode.CRASHED.code, failure.error.code)
        }
    }

    @Test
    fun `fake runs hello status file index agenda successfully`() = runBlocking {
        val engine = FakeEmacsEngine()
        val hello = HelloResult("1", "29.1")
        val status = StatusResult(available = true, tasks = listOf("idle"))
        val index = FileIndexResult(indexed = 12, elapsedMs = 4)
        val agenda = AgendaBuildResult(
            entries = listOf(AgendaItem("a.org", 3, "Task", "2026-03-01")),
        )
        engine.enqueueSuccess(hello)
        engine.enqueueSuccess(status)
        engine.enqueueSuccess(index)
        engine.enqueueSuccess(agenda)

        assertEquals(hello, success(engine.hello()))
        assertEquals(status, success(engine.status()))
        assertEquals(index, success(engine.fileIndex(FileIndexParams("a.org", "sha", 1))))
        assertEquals(agenda, success(engine.agendaBuild(AgendaBuildParams("TODO"))))
    }

    @Test
    fun `fake propagates error timeout and unavailable`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(RpcError.of(EmacsErrorCode.BUSY, "busy"))
        engine.enqueueTimeout()
        engine.enqueueUnavailable()

        val busy = assertIs<EngineResult.Failure>(engine.status())
        assertEquals(EmacsErrorCode.BUSY.code, busy.error.code)

        val timeout = assertIs<EngineResult.Failure>(engine.status())
        assertEquals(EmacsErrorCode.TIMEOUT.code, timeout.error.code)

        val unavailable = assertIs<EngineResult.Failure>(engine.status())
        assertEquals(EmacsErrorCode.CRASHED.code, unavailable.error.code)
    }

    @Test
    fun `availability transitions and shutdown`() = runBlocking {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.STARTING)
        val unavailable = assertIs<EngineResult.Failure>(engine.hello())
        assertEquals(EmacsErrorCode.CRASHED.code, unavailable.error.code)

        engine.setAvailability(EngineAvailability.AVAILABLE)
        engine.enqueueSuccess(HelloResult("1", "29.1"))
        assertIs<EngineResult.Success<*>>(engine.hello())

        engine.enqueueSuccess(AckResult())
        assertIs<EngineResult.Success<*>>(engine.shutdown())
        assertEquals(EngineAvailability.UNAVAILABLE, engine.availability.value)
    }

    @Test
    fun `fake runs config set successfully`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(AckResult())

        assertEquals(AckResult(), success(engine.configSet(ConfigSetParams(listOf("ARCHIVE", "project")))))

        // Both calls were served from the queue.
        val empty = assertIs<EngineResult.Failure>(engine.configSet(ConfigSetParams(emptyList())))
        assertEquals(EmacsErrorCode.CRASHED.code, empty.error.code)
    }

    @Test
    fun `empty fake queue fails without side effects`() = runBlocking {
        val engine = FakeEmacsEngine()

        val failure = assertIs<EngineResult.Failure>(engine.status())
        assertEquals(EmacsErrorCode.CRASHED.code, failure.error.code)
    }

    @Test
    fun `zero timeout returns timeout before consuming a script`() = runBlocking {
        val engine = FakeEmacsEngine()

        val failure = assertIs<EngineResult.Failure>(
            engine.hello(timeout = Duration.ZERO),
        )
        assertEquals(EmacsErrorCode.TIMEOUT.code, failure.error.code)
    }

    private fun <T> success(result: EngineResult<T>): T = when (result) {
        is EngineResult.Success -> result.value
        is EngineResult.Failure -> error("Unexpected failure: ${result.error}")
    }
}
