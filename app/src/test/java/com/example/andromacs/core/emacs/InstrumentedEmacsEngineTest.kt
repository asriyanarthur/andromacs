package com.example.andromacs.core.emacs

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration

/**
 * Decorator tests (T-091 AC-2/AC-3, S-016 FR-12/§9): success/failure/timeout/
 * unavailable produce the right journal events, results delegate 1:1, and no
 * user data reaches the journal. A fresh [EventLog] is installed per test so
 * the process-wide [AppLog] does not leak records between tests.
 */
class InstrumentedEmacsEngineTest {

    private lateinit var log: EventLog

    @Before
    fun setUp() {
        log = EventLog()
        AppLog.install(log)
    }

    @After
    fun tearDown() {
        AppLog.reset()
    }

    @Test
    fun `success logs perf event and delegates the value 1 to 1`() = runTest {
        val fake = FakeEmacsEngine()
        val hello = HelloResult("1", "31.1")
        fake.enqueueSuccess(hello)
        val engine = InstrumentedEmacsEngine(fake)

        val result = engine.hello()

        assertSame(hello, assertSuccess(result))
        val event = perfEvents().single()
        assertEquals(InstrumentedEmacsEngine.PERF_EVENT, event.name)
        assertEquals(EmacsMethods.HELLO, event.attributes[InstrumentedEmacsEngine.ATTR_METHOD])
        assertEquals(
            InstrumentedEmacsEngine.OUTCOME_SUCCESS,
            event.attributes[InstrumentedEmacsEngine.ATTR_OUTCOME],
        )
        assertTrue(event.attributes.getValue(InstrumentedEmacsEngine.ATTR_DURATION_MS).toLong() >= 0)
        assertTrue(errorEvents().isEmpty())
    }

    @Test
    fun `failure logs error event with code and no user data`() = runTest {
        val fake = FakeEmacsEngine()
        // The bridge echoes user input in error text (`invalid org query %S`);
        // the journal must never carry it (S-016 §9).
        val secret = "invalid org query \"MY-SECRET-QUERY\": bad match"
        val error = RpcError.of(EmacsErrorCode.INVALID_PARAMS, secret)
        fake.enqueueError(error)
        val engine = InstrumentedEmacsEngine(fake)

        val result = engine.status()

        assertSame(error, assertFailure(result).error)
        assertEquals(
            InstrumentedEmacsEngine.OUTCOME_FAILURE,
            perfEvents().single().attributes[InstrumentedEmacsEngine.ATTR_OUTCOME],
        )
        val errorEvent = errorEvents().single()
        assertEquals("error.emacs.status", errorEvent.name)
        assertEquals(EventKind.ERROR, errorEvent.kind)
        assertEquals(
            EmacsErrorCode.INVALID_PARAMS.code.toString(),
            errorEvent.attributes[InstrumentedEmacsEngine.ATTR_CODE],
        )
        assertEquals("INVALID_PARAMS", errorEvent.attributes[InstrumentedEmacsEngine.ATTR_MESSAGE])
        assertNoUserData("MY-SECRET-QUERY")
    }

    @Test
    fun `timeout maps to outcome timeout with wire code`() = runTest {
        val fake = FakeEmacsEngine()
        fake.enqueueTimeout()
        val engine = InstrumentedEmacsEngine(fake)

        val result = engine.agendaBuild(AgendaBuildParams("TODO"))

        assertEquals(EmacsErrorCode.TIMEOUT.code, assertFailure(result).error.code)
        val perf = perfEvents().single()
        assertEquals(EmacsMethods.AGENDA_BUILD, perf.attributes[InstrumentedEmacsEngine.ATTR_METHOD])
        assertEquals(
            InstrumentedEmacsEngine.OUTCOME_TIMEOUT,
            perf.attributes[InstrumentedEmacsEngine.ATTR_OUTCOME],
        )
        val errorEvent = errorEvents().single()
        assertEquals("error.emacs.agenda/build", errorEvent.name)
        assertEquals(
            EmacsErrorCode.TIMEOUT.code.toString(),
            errorEvent.attributes[InstrumentedEmacsEngine.ATTR_CODE],
        )
    }

    @Test
    fun `unavailable maps to outcome unavailable with wire code`() = runTest {
        val fake = FakeEmacsEngine()
        fake.enqueueUnavailable()
        val engine = InstrumentedEmacsEngine(fake)

        val result = engine.hello()

        assertEquals(EmacsErrorCode.CRASHED.code, assertFailure(result).error.code)
        assertEquals(
            InstrumentedEmacsEngine.OUTCOME_UNAVAILABLE,
            perfEvents().single().attributes[InstrumentedEmacsEngine.ATTR_OUTCOME],
        )
        val errorEvent = errorEvents().single()
        assertEquals("error.emacs.hello", errorEvent.name)
        assertEquals(
            EmacsErrorCode.CRASHED.code.toString(),
            errorEvent.attributes[InstrumentedEmacsEngine.ATTR_CODE],
        )
    }

    @Test
    fun `busy failure maps to outcome failure`() = runTest {
        val fake = FakeEmacsEngine()
        fake.enqueueError(RpcError.of(EmacsErrorCode.BUSY, "Request queue is full"))
        val engine = InstrumentedEmacsEngine(fake)

        engine.fileIndex(FileIndexParams("a.org", "sha", 1))

        assertEquals(
            InstrumentedEmacsEngine.OUTCOME_FAILURE,
            perfEvents().single().attributes[InstrumentedEmacsEngine.ATTR_OUTCOME],
        )
        assertEquals(
            EmacsErrorCode.BUSY.code.toString(),
            errorEvents().single().attributes[InstrumentedEmacsEngine.ATTR_CODE],
        )
    }

    @Test
    fun `unknown wire code keeps the numeric code and a generic label`() = runTest {
        val fake = FakeEmacsEngine()
        // -32603 is used by the bridge's catch-all but is outside the enum.
        fake.enqueueError(RpcError(code = -32603, message = "internal MY-SECRET detail"))
        val engine = InstrumentedEmacsEngine(fake)

        engine.status()

        val errorEvent = errorEvents().single()
        assertEquals("-32603", errorEvent.attributes[InstrumentedEmacsEngine.ATTR_CODE])
        assertEquals(
            InstrumentedEmacsEngine.LABEL_UNKNOWN,
            errorEvent.attributes[InstrumentedEmacsEngine.ATTR_MESSAGE],
        )
        assertNoUserData("MY-SECRET")
    }

    @Test
    fun `every method logs its wire name and delegates results`() = runTest {
        val fake = FakeEmacsEngine()
        val hello = HelloResult("1", "31.1")
        val status = StatusResult(available = true)
        val index = FileIndexResult(indexed = 3)
        val ack = AckResult()
        val outline = OutlineQueryResult(items = listOf(OutlineItem(1, 1, "Task")))
        val agenda = AgendaBuildResult(entries = emptyList())
        val capture = CaptureRenderResult("* Note\n", 2)
        val refile = RefilePlanResult(0, 3, 5, "** Moved\nbody\n")
        val export = ExportRunResult(".exports/a.html")
        listOf(hello, status, index, ack, outline, agenda, capture, refile, export, ack, ack, ack)
            .forEach(fake::enqueueSuccess)
        val engine = InstrumentedEmacsEngine(fake)

        assertSame(hello, assertSuccess(engine.hello()))
        assertSame(status, assertSuccess(engine.status()))
        assertSame(index, assertSuccess(engine.fileIndex(FileIndexParams("a.org", "sha", 1))))
        assertSame(ack, assertSuccess(engine.fileChanged(FileChangedParams("a.org", 1))))
        assertSame(outline, assertSuccess(engine.outlineQuery(OutlineQueryParams("a.org", "TODO"))))
        assertSame(agenda, assertSuccess(engine.agendaBuild(AgendaBuildParams("TODO"))))
        assertSame(capture, assertSuccess(engine.captureRender(CaptureRenderParams("inbox.org", "* %?", revision = 1, hash = "sha"))))
        assertSame(refile, assertSuccess(engine.refilePlan(RefilePlanParams("a.org", 1, "b.org", 2, 5, "sha", 7, "sha"))))
        assertSame(export, assertSuccess(engine.exportRun(ExportRunParams("a.org", "html"))))
        assertSame(ack, assertSuccess(engine.configSet(ConfigSetParams(listOf("ARCHIVE")))))
        assertSame(ack, assertSuccess(engine.cancel(7)))
        assertSame(ack, assertSuccess(engine.shutdown()))

        val methods = perfEvents().map { it.attributes[InstrumentedEmacsEngine.ATTR_METHOD] }
        assertEquals(
            listOf(
                EmacsMethods.HELLO,
                EmacsMethods.STATUS,
                EmacsMethods.FILE_INDEX,
                EmacsMethods.FILE_CHANGED,
                EmacsMethods.OUTLINE_QUERY,
                EmacsMethods.AGENDA_BUILD,
                EmacsMethods.CAPTURE_RENDER,
                EmacsMethods.REFILE_PLAN,
                EmacsMethods.EXPORT_RUN,
                EmacsMethods.CONFIG_SET,
                EmacsMethods.CANCEL,
                EmacsMethods.SHUTDOWN,
            ),
            methods,
        )
        assertTrue(perfEvents().all {
            it.attributes[InstrumentedEmacsEngine.ATTR_OUTCOME] ==
                InstrumentedEmacsEngine.OUTCOME_SUCCESS
        })
        assertTrue(errorEvents().isEmpty())
    }

    @Test
    fun `availability and protocol version delegate without logging`() = runTest {
        val fake = FakeEmacsEngine(initialAvailability = EngineAvailability.STARTING)
        val engine = InstrumentedEmacsEngine(fake)

        assertSame(fake.availability, engine.availability)
        assertEquals(fake.protocolVersion, engine.protocolVersion)
        assertEquals(EngineAvailability.STARTING, engine.availability.first())
        fake.setAvailability(EngineAvailability.AVAILABLE)
        assertEquals(EngineAvailability.AVAILABLE, engine.availability.first())

        assertTrue(log.recentRecords().isEmpty())
    }

    @Test
    fun `shutdown delegates its availability side effect`() = runTest {
        val fake = FakeEmacsEngine()
        fake.enqueueSuccess(AckResult())
        val engine = InstrumentedEmacsEngine(fake)

        assertSuccess(engine.shutdown())

        assertEquals(EngineAvailability.UNAVAILABLE, engine.availability.first())
        assertEquals(
            EmacsMethods.SHUTDOWN,
            perfEvents().single().attributes[InstrumentedEmacsEngine.ATTR_METHOD],
        )
    }

    @Test
    fun `timeout parameter passes through unchanged`() = runTest {
        val fake = FakeEmacsEngine()
        fake.enqueueSuccess(HelloResult("1", "31.1"))
        val engine = InstrumentedEmacsEngine(fake)

        // The fake short-circuits a non-positive timeout BEFORE consuming the
        // script: a TIMEOUT failure proves the decorator forwarded the budget.
        val result = engine.hello(timeout = Duration.ZERO)

        assertEquals(EmacsErrorCode.TIMEOUT.code, assertFailure(result).error.code)
        assertEquals(
            InstrumentedEmacsEngine.OUTCOME_TIMEOUT,
            perfEvents().single().attributes[InstrumentedEmacsEngine.ATTR_OUTCOME],
        )
    }

    @Test
    fun `thrown exception logs failure with class name and rethrows`() = runTest {
        val boom = IllegalStateException("boom MY-SECRET user data")
        val engine = InstrumentedEmacsEngine(ThrowingEngine(FakeEmacsEngine(), boom))

        try {
            engine.status()
            fail("Expected the exception to propagate")
        } catch (actual: IllegalStateException) {
            assertSame(boom, actual)
        }

        assertEquals(
            InstrumentedEmacsEngine.OUTCOME_FAILURE,
            perfEvents().single().attributes[InstrumentedEmacsEngine.ATTR_OUTCOME],
        )
        val errorEvent = errorEvents().single()
        assertEquals("error.emacs.status", errorEvent.name)
        assertEquals(EventKind.ERROR, errorEvent.kind)
        assertEquals(
            InstrumentedEmacsEngine.CODE_EXCEPTION,
            errorEvent.attributes[InstrumentedEmacsEngine.ATTR_CODE],
        )
        assertEquals("IllegalStateException", errorEvent.attributes[InstrumentedEmacsEngine.ATTR_MESSAGE])
        assertNoUserData("MY-SECRET")
    }

    @Test
    fun `caller cancellation propagates without journal records`() = runTest {
        val engine = InstrumentedEmacsEngine(
            ThrowingEngine(FakeEmacsEngine(), CancellationException("cancelled by caller")),
        )

        try {
            engine.hello()
            fail("Expected cancellation to propagate")
        } catch (_: CancellationException) {
            // Structured concurrency must not be swallowed; a caller abort is
            // not an engine outcome and must not spam the journal.
        }

        assertTrue(log.recentRecords().isEmpty())
    }

    private fun perfEvents(): List<LogRecord.Event> =
        log.recentRecords().filterIsInstance<LogRecord.Event>()
            .filter { it.name == InstrumentedEmacsEngine.PERF_EVENT }

    private fun errorEvents(): List<LogRecord.Event> =
        log.recentRecords().filterIsInstance<LogRecord.Event>()
            .filter { it.name.startsWith(InstrumentedEmacsEngine.ERROR_EVENT_PREFIX) }

    /** No attribute of any record may carry user data (S-016 §9, AC-2). */
    private fun assertNoUserData(secret: String) {
        for (record in log.recentRecords()) {
            assertFalse(record.name.contains(secret))
            for (value in record.attributes.values) {
                assertFalse("User data leaked into the journal: $value", value.contains(secret))
            }
        }
    }

    private fun <T> assertSuccess(result: EngineResult<T>): T = when (result) {
        is EngineResult.Success -> result.value
        is EngineResult.Failure -> error("Expected success, got $result")
    }

    private fun assertFailure(result: EngineResult<*>): EngineResult.Failure = when (result) {
        is EngineResult.Failure -> result
        is EngineResult.Success -> error("Expected failure, got $result")
    }

    /** Delegate that throws from [hello]/[status]; everything else stays scripted. */
    private class ThrowingEngine(
        delegate: EmacsEngine,
        private val boom: Exception,
    ) : EmacsEngine by delegate {
        override suspend fun hello(timeout: Duration): EngineResult<HelloResult> = throw boom

        override suspend fun status(timeout: Duration): EngineResult<StatusResult> = throw boom
    }
}
