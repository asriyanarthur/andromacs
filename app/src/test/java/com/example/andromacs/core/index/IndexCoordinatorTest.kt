package com.example.andromacs.core.index

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.IndexResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The single index-pass path (S-025 FR-2…FR-5, TC-1/TC-2/TC-4).
 *
 * The pass body itself is faked: what is tested here is the coordination —
 * coalescing, serialization under the shared mutex, status publication and the
 * journal record. The real pass (`SafOrgIndexer` → Room → agenda) is covered
 * by `AgendaEditChainTest`/`SafOrgIndexerTest`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IndexCoordinatorTest {

    @Test
    fun `a burst of invalidations during a pass collapses into one pending pass`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var passes = 0
        val coordinator = coordinator(this) { onStatus ->
            passes += 1
            onStatus(IndexStatus(running = true, total = 1))
            if (passes == 1) gate.await()
            report()
        }

        coordinator.invalidate(IndexInvalidateReason.SAVE)
        runCurrent()
        assertEquals("the first pass must start immediately", 1, passes)

        repeat(5) { coordinator.invalidate(IndexInvalidateReason.SAVE) }
        runCurrent()

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals("N invalidations while running => exactly one extra pass", 2, passes)
    }

    @Test
    fun `a failing pass publishes an error status`() = runTest {
        val store = IndexStatusStore()
        val coordinator = coordinator(this, store) {
            throw IllegalStateException("boom")
        }

        coordinator.invalidate(IndexInvalidateReason.MANUAL)
        advanceUntilIdle()

        val status = store.status.value
        assertFalse(status.running)
        assertEquals("boom", status.errorMessage)
        assertNotNull(status.finishedAtMillis)
    }

    @Test
    fun `a pending pass is not lost when the running pass fails`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var passes = 0
        val store = IndexStatusStore()
        val coordinator = coordinator(this, store) { onStatus ->
            passes += 1
            if (passes == 1) {
                onStatus(IndexStatus(running = true, total = 1))
                gate.await()
                throw IllegalStateException("boom")
            }
            onStatus(IndexStatus(running = true, total = 1))
            report(indexed = 1)
        }

        coordinator.invalidate(IndexInvalidateReason.SAVE)
        runCurrent()
        coordinator.invalidate(IndexInvalidateReason.SYNC)
        runCurrent()

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(2, passes)
        assertEquals("the second pass must publish its success", 1, store.status.value.indexed)
    }

    @Test
    fun `the pass runs under the shared mirror mutex`() = runTest {
        val mutex = Mutex()
        var lockedDuringPass = false
        val coordinator = coordinator(this, mutex = mutex) {
            lockedDuringPass = mutex.isLocked
            report()
        }

        coordinator.invalidate(IndexInvalidateReason.WORKER)
        advanceUntilIdle()

        assertTrue("the pass must hold the sync/save mutex", lockedDuringPass)
    }

    @Test
    fun `passes never overlap`() = runTest {
        var active = 0
        var maxActive = 0
        var passes = 0
        val coordinator = coordinator(this) {
            passes += 1
            active += 1
            maxActive = maxOf(maxActive, active)
            delay(10)
            active -= 1
            report()
        }

        repeat(3) { coordinator.invalidate(IndexInvalidateReason.SAVE) }
        advanceUntilIdle()

        assertEquals(2, passes)
        assertEquals(1, maxActive)
    }

    @Test
    fun `one pass publishes exactly one perf journal record with unchanged attributes`() = runTest {
        val log = EventLog()
        AppLog.install(log)
        try {
            val coordinator = coordinator(this) { report(indexed = 2) }

            coordinator.invalidate(IndexInvalidateReason.SAVE)
            advanceUntilIdle()

            val records = log.recentRecords()
                .filterIsInstance<LogRecord.Event>()
                .filter { it.name == "perf.index.pass" }
            assertEquals(1, records.size)
            assertEquals(
                setOf("files", "indexed", "skipped", "headlines", "with_date", "null_date"),
                records.single().attributes.keys,
            )
        } finally {
            AppLog.reset()
        }
    }

    @Test
    fun `run awaits the pass and returns its outcome`() = runTest {
        val coordinator = coordinator(this) { report(indexed = 3) }

        val outcome = coordinator.run(IndexInvalidateReason.WORKER)

        assertTrue(outcome is IndexPassOutcome.Success)
        assertEquals(3, (outcome as IndexPassOutcome.Success).report.result.indexed)
    }

    @Test
    fun `run reports a failure outcome so the worker can retry`() = runTest {
        val coordinator = coordinator(this) {
            throw IllegalStateException("boom")
        }

        val outcome = coordinator.run(IndexInvalidateReason.WORKER)

        assertTrue(outcome is IndexPassOutcome.Failure)
        assertEquals("boom", (outcome as IndexPassOutcome.Failure).error.message)
    }

    private fun coordinator(
        scope: CoroutineScope,
        store: IndexStatusStore = IndexStatusStore(),
        mutex: Mutex = Mutex(),
        body: suspend (onStatus: (IndexStatus) -> Unit) -> IndexPassReport,
    ): IndexCoordinator = IndexCoordinator(
        scope = scope,
        statusStore = store,
        mirrorMutex = mutex,
        pass = object : IndexPassRunner {
            override suspend fun run(onStatus: (IndexStatus) -> Unit): IndexPassReport =
                body(onStatus)
        },
        clock = { 1_000L },
    )

    private fun report(indexed: Int = 0): IndexPassReport = IndexPassReport(
        result = IndexResult(indexed = indexed),
        files = 1,
        finishedAtMillis = 1_000L,
    )
}
