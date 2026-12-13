package com.example.andromacs.core.logging

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EventLogTest {

    private class CollectingSink : LogSink {
        val records = mutableListOf<LogRecord>()

        override fun onRecord(record: LogRecord) {
            records += record
        }
    }

    private fun fixedClock(value: Long = TIMESTAMP) = { value }

    @Test
    fun `event is stored in ring and delivered to sink`() {
        val sink = CollectingSink()
        val log = EventLog(clock = fixedClock())
        log.addSink(sink)

        log.event("ui.editor.save", EventKind.USER_ACTION, mapOf("file" to "notes/a.org"))

        val expected = LogRecord.Event(
            name = "ui.editor.save",
            kind = EventKind.USER_ACTION,
            timestampMillis = TIMESTAMP,
            attributes = mapOf("file" to "notes/a.org"),
        )
        assertEquals(listOf<LogRecord>(expected), log.recentRecords())
        assertEquals(listOf<LogRecord>(expected), sink.records)
    }

    @Test
    fun `event uses default kind and attributes`() {
        val log = EventLog(clock = fixedClock())

        log.event("nav.editor")

        assertEquals(
            LogRecord.Event(
                name = "nav.editor",
                kind = EventKind.USER_ACTION,
                timestampMillis = TIMESTAMP,
            ),
            log.recentRecords().single(),
        )
    }

    @Test
    fun `removeSink stops delivery`() {
        val sink = CollectingSink()
        val log = EventLog(clock = fixedClock())
        log.addSink(sink)
        log.removeSink(sink)

        log.event("ui.click")

        assertTrue(sink.records.isEmpty())
        assertEquals(1, log.recentRecords().size)
    }

    @Test
    fun `counter accumulates total per name`() {
        val log = EventLog(clock = fixedClock())

        log.counter("ui.editor.save")
        log.counter("ui.editor.save", delta = 2L)
        log.counter("ui.files.open")

        val records = log.recentRecords().filterIsInstance<LogRecord.Counter>()
        assertEquals(listOf(1L, 2L, 1L), records.map { it.delta })
        assertEquals(listOf(1L, 3L, 1L), records.map { it.total })
    }

    @Test
    fun `measure records success timing`() {
        val log = EventLog(clock = fixedClock())

        val result = log.measure("outline.load") {
            Thread.sleep(20)
            "done"
        }

        assertEquals("done", result)
        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>().single()
        assertEquals("outline.load", timing.name)
        assertEquals(TimingOutcome.SUCCESS, timing.outcome)
        assertTrue(timing.durationMillis >= 10, "expected >= 10ms, got ${timing.durationMillis}")
        assertEquals(1L, log.stat("outline.load")?.count)
    }

    @Test
    fun `recordTiming publishes a measured duration and feeds the aggregates`() {
        val sink = CollectingSink()
        val log = EventLog(clock = fixedClock())
        log.addSink(sink)

        log.recordTiming("perf.editor.keystroke", 12, mapOf("lines" to "10831"))
        log.recordTiming("perf.editor.keystroke", 30)

        val records = log.recentRecords()
        assertEquals(
            listOf(
                LogRecord.Timing(
                    name = "perf.editor.keystroke",
                    durationMillis = 12,
                    outcome = TimingOutcome.SUCCESS,
                    timestampMillis = TIMESTAMP,
                    attributes = mapOf("lines" to "10831"),
                ),
                LogRecord.Timing(
                    name = "perf.editor.keystroke",
                    durationMillis = 30,
                    outcome = TimingOutcome.SUCCESS,
                    timestampMillis = TIMESTAMP,
                    attributes = emptyMap(),
                ),
            ),
            records,
        )
        assertEquals(records, sink.records)
        assertEquals(
            TimingStat(
                name = "perf.editor.keystroke",
                count = 2,
                totalMillis = 42,
                minMillis = 12,
                maxMillis = 30,
                lastMillis = 30,
            ),
            log.stat("perf.editor.keystroke"),
        )
    }

    @Test
    fun `measure rethrows failure and records failed timing`() {
        val log = EventLog(clock = fixedClock())

        val error = assertFailsWith<IllegalStateException> {
            log.measure<Unit>("editor.save") { error("boom") }
        }

        assertEquals("boom", error.message)
        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>().single()
        assertEquals(TimingOutcome.FAILURE, timing.outcome)
        assertEquals("editor.save", timing.name)
    }

    @Test
    fun `measureSuspend records success timing`() = runBlocking {
        val log = EventLog(clock = fixedClock())

        val result = log.measureSuspend("search.query") {
            delay(15)
            42
        }

        assertEquals(42, result)
        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>().single()
        assertEquals(TimingOutcome.SUCCESS, timing.outcome)
        assertTrue(timing.durationMillis >= 5, "expected >= 5ms, got ${timing.durationMillis}")
    }

    @Test
    fun `measureSuspend records coalesced and rethrows cancellation`() = runBlocking {
        val log = EventLog(clock = fixedClock())

        assertFailsWith<CancellationException> {
            log.measureSuspend<Unit>("agenda.query") {
                throw CancellationException("cancelled")
            }
        }

        // T-247 (S-042 FR-3.2): an intentional cancellation is coalesced, not a
        // failure; it still propagates so structured concurrency is preserved.
        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>().single()
        assertEquals(TimingOutcome.COALESCED, timing.outcome)
    }

    @Test
    fun `measureSuspend records failure for a genuine error and rethrows`() = runBlocking {
        val log = EventLog(clock = fixedClock())

        assertFailsWith<IllegalStateException> {
            log.measureSuspend<Unit>("agenda.query") { error("boom") }
        }

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>().single()
        assertEquals(TimingOutcome.FAILURE, timing.outcome)
    }

    @Test
    fun `measureSuspend maps a returned failure value via outcomeOf`() = runBlocking {
        val log = EventLog(clock = fixedClock())

        // T-345: operations that report failure as a value (git CommitResult
        // under FR-H) must not paint the perf journal green.
        val result = log.measureSuspend(
            "git.commit",
            outcomeOf = { ok: Boolean -> if (ok) TimingOutcome.SUCCESS else TimingOutcome.FAILURE },
        ) { false }

        assertEquals(false, result)
        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>().single()
        assertEquals(TimingOutcome.FAILURE, timing.outcome)

        // Default mapper keeps the old behaviour for returning blocks.
        log.measureSuspend("git.commit") { true }
        assertEquals(
            TimingOutcome.SUCCESS,
            log.recentRecords().filterIsInstance<LogRecord.Timing>().last().outcome,
        )
    }

    @Test
    fun `sink exception does not break the caller`() {
        val log = EventLog(clock = fixedClock())
        log.addSink(object : LogSink {
            override fun onRecord(record: LogRecord) = error("sink exploded")
        })

        log.event("ui.click")
        log.counter("ui.click")
        log.measure("quick") { }

        assertEquals(3, log.recentRecords().size)
    }

    @Test
    fun `ring is bounded by recentCapacity`() {
        val log = EventLog(clock = fixedClock(), recentCapacity = 3)

        repeat(5) { index -> log.event("event.$index") }

        assertEquals(
            listOf("event.2", "event.3", "event.4"),
            log.recentRecords().map { it.name },
        )
    }

    @Test
    fun `zero recentCapacity keeps no records`() {
        val sink = CollectingSink()
        val log = EventLog(clock = fixedClock(), recentCapacity = 0)
        log.addSink(sink)

        log.event("ui.click")

        assertTrue(log.recentRecords().isEmpty())
        assertEquals(1, sink.records.size)
    }

    @Test
    fun `clearRecent empties the ring but keeps stats`() {
        val log = EventLog(clock = fixedClock())
        log.event("ui.click")
        log.measure("quick") { }

        log.clearRecent()

        assertTrue(log.recentRecords().isEmpty())
        assertEquals(1L, log.stat("quick")?.count)
    }

    @Test
    fun `resetCounters clears stats and totals`() {
        val log = EventLog(clock = fixedClock())
        log.measure("quick") { }
        log.counter("ui.click")
        log.counter("ui.click")

        log.resetCounters()

        assertTrue(log.stats().isEmpty())
        assertNull(log.stat("quick"))
        log.counter("ui.click")
        val record = log.recentRecords().filterIsInstance<LogRecord.Counter>().last()
        assertEquals(1L, record.total)
    }

    @Test
    fun `stats are aggregated per name sorted by name`() {
        val log = EventLog(clock = fixedClock())
        log.measure("b.op") { Thread.sleep(10) }
        log.measure("a.op") { }
        log.measure("b.op") { Thread.sleep(10) }

        val stats = log.stats()

        assertEquals(listOf("a.op", "b.op"), stats.map { it.name })
        assertEquals(2L, stats.last().count)
        assertTrue(stats.last().maxMillis >= stats.last().minMillis)
    }

    private companion object {
        const val TIMESTAMP = 1_762_762_522_345L
    }
}
