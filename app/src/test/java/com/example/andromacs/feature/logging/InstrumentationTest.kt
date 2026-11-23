package com.example.andromacs.feature.logging

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.logging.TimingOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * JVM tests for the app-level instrumentation helpers (T-074 / S-013 TC-5).
 *
 * A fresh [EventLog] is installed per test so the process-wide [AppLog] does
 * not leak records between tests.
 */
class InstrumentationTest {

    @Before
    fun setUp() {
        AppLog.reset()
    }

    @After
    fun tearDown() {
        AppLog.reset()
    }

    @Test
    fun `event is recorded in the recent ring`() {
        val log = EventLog()
        AppLog.install(log)

        AppLog.event("ui.editor.save")

        val event = log.recentRecords().filterIsInstance<LogRecord.Event>().single()
        assertEquals("ui.editor.save", event.name)
        assertEquals(EventKind.USER_ACTION, event.kind)
    }

    @Test
    fun `measureSuspend records a successful timing`() = runTest {
        val log = EventLog()
        AppLog.install(log)

        val result = AppLog.measureSuspend("perf.test") { 42 }

        assertEquals(42, result)
        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>().single()
        assertEquals("perf.test", timing.name)
        assertEquals(TimingOutcome.SUCCESS, timing.outcome)
    }

    @Test
    fun `measureSuspend records a failure and rethrows`() = runTest {
        val log = EventLog()
        AppLog.install(log)

        try {
            AppLog.measureSuspend<Unit>("perf.test") { error("boom") }
            fail("Expected the block to throw")
        } catch (expected: IllegalStateException) {
            assertEquals("boom", expected.message)
        }

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>().single()
        assertEquals(TimingOutcome.FAILURE, timing.outcome)
    }

    @Test
    fun `measureSuspend propagates cancellation`() = runTest {
        val log = EventLog()
        AppLog.install(log)

        try {
            AppLog.measureSuspend<Unit>("perf.cancelled") {
                throw CancellationException("cancelled")
            }
            fail("Expected cancellation to propagate")
        } catch (_: CancellationException) {
            // Expected: structured concurrency must not be swallowed.
        }

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>().single()
        assertEquals("perf.cancelled", timing.name)
        // T-247 (S-042 FR-3.2): intentional cancellation is coalesced, not failure.
        assertEquals(TimingOutcome.COALESCED, timing.outcome)
    }

    @Test
    fun `reset leaves an empty journal`() {
        AppLog.event("ui.test")
        AppLog.measure("perf.test") { 1 }

        AppLog.reset()

        assertEquals(emptyList<LogRecord>(), AppLog.log.recentRecords())
        assertTrue(AppLog.log.stats().isEmpty())
    }
}
