package com.example.andromacs.core.logging

import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Facade for the in-app diagnostics journal (S-013 FR-1…FR-4).
 *
 * Callers log user actions, counters and measured operations; the journal keeps
 * the last [recentCapacity] records in memory, maintains duration aggregates and
 * fans records out to [LogSink]s. Sink failures are swallowed on purpose
 * (FR-2): diagnostics must never break the feature it observes. Measurements
 * always produce a record, even when the block throws (FR-3).
 *
 * Instances are thread-safe; a process-wide instance is installed by the app
 * layer (T-073), the core stays free of global mutable state.
 */
class EventLog(
    private val clock: () -> Long = System::currentTimeMillis,
    private val recentCapacity: Int = DEFAULT_RECENT_CAPACITY,
) {
    private val sinks = CopyOnWriteArrayList<LogSink>()
    private val recent = ArrayDeque<LogRecord>()
    private val recentLock = Any()
    private val counterTotals = ConcurrentHashMap<String, Long>()
    private val performanceCounters = PerformanceCounters()

    fun addSink(sink: LogSink) {
        sinks.addIfAbsent(sink)
    }

    fun removeSink(sink: LogSink) {
        sinks.remove(sink)
    }

    fun event(
        name: String,
        kind: EventKind = EventKind.USER_ACTION,
        attributes: Map<String, String> = emptyMap(),
    ) {
        publish(
            LogRecord.Event(
                name = name,
                kind = kind,
                timestampMillis = clock(),
                attributes = attributes,
            ),
        )
    }

    fun counter(
        name: String,
        delta: Long = 1L,
        attributes: Map<String, String> = emptyMap(),
    ) {
        val total = counterTotals.merge(name, delta) { current, added -> current + added } ?: delta
        publish(
            LogRecord.Counter(
                name = name,
                delta = delta,
                total = total,
                timestampMillis = clock(),
                attributes = attributes,
            ),
        )
    }

    /**
     * Measures a synchronous operation, always recording a [LogRecord.Timing]
     * and rethrowing any failure (including [CancellationException]).
     */
    fun <T> measure(
        name: String,
        attributes: Map<String, String> = emptyMap(),
        block: () -> T,
    ): T {
        val startedAt = System.nanoTime()
        return try {
            val result = block()
            publishTiming(name, elapsedMillis(startedAt), TimingOutcome.SUCCESS, attributes)
            result
        } catch (throwable: Throwable) {
            publishTiming(name, elapsedMillis(startedAt), TimingOutcome.FAILURE, attributes)
            throw throwable
        }
    }

    /**
     * Records a duration the caller has measured (T-393): the same
     * [LogRecord.Timing] and aggregates as [measure], for work that decides
     * whether it is worth a record only after it has run — a sampled keystroke.
     * The outcome is [TimingOutcome.SUCCESS]; a failure of the measured work is
     * reported by its own error event.
     */
    fun recordTiming(
        name: String,
        durationMillis: Long,
        attributes: Map<String, String> = emptyMap(),
    ) {
        publishTiming(name, durationMillis, TimingOutcome.SUCCESS, attributes)
    }

    /**
     * Suspend variant of [measure]. A genuine failure is recorded as
     * [TimingOutcome.FAILURE]; an intentional cancellation
     * ([CancellationException]) is recorded as [TimingOutcome.COALESCED] — the
     * work was superseded on purpose (S-042 FR-3.2, T-247), not failed. Either
     * way the throwable propagates so structured concurrency is preserved.
     *
     * [outcomeOf] (T-345) maps a *returned* result to an outcome for operations
     * that report failure as a value instead of throwing (e.g. git
     * `CommitResult.Failed` under FR-H). Defaults to [TimingOutcome.SUCCESS];
     * thrown/cancelled paths are unaffected.
     */
    suspend fun <T> measureSuspend(
        name: String,
        attributes: Map<String, String> = emptyMap(),
        outcomeOf: (T) -> TimingOutcome = { TimingOutcome.SUCCESS },
        block: suspend () -> T,
    ): T {
        val startedAt = System.nanoTime()
        return try {
            val result = block()
            publishTiming(name, elapsedMillis(startedAt), outcomeOf(result), attributes)
            result
        } catch (cancellation: CancellationException) {
            publishTiming(name, elapsedMillis(startedAt), TimingOutcome.COALESCED, attributes)
            throw cancellation
        } catch (throwable: Throwable) {
            publishTiming(name, elapsedMillis(startedAt), TimingOutcome.FAILURE, attributes)
            throw throwable
        }
    }

    /** Recent records, oldest first. */
    fun recentRecords(): List<LogRecord> = synchronized(recentLock) { recent.toList() }

    fun stats(): List<TimingStat> = performanceCounters.stats()

    fun stat(name: String): TimingStat? = performanceCounters.stat(name)

    fun clearRecent() {
        synchronized(recentLock) { recent.clear() }
    }

    fun resetCounters() {
        performanceCounters.reset()
        counterTotals.clear()
    }

    private fun publishTiming(
        name: String,
        durationMillis: Long,
        outcome: TimingOutcome,
        attributes: Map<String, String>,
    ) {
        performanceCounters.record(name, durationMillis)
        publish(
            LogRecord.Timing(
                name = name,
                durationMillis = durationMillis,
                outcome = outcome,
                timestampMillis = clock(),
                attributes = attributes,
            ),
        )
    }

    private fun publish(record: LogRecord) {
        if (recentCapacity > 0) {
            synchronized(recentLock) {
                recent.addLast(record)
                while (recent.size > recentCapacity) {
                    recent.removeFirst()
                }
            }
        }
        for (sink in sinks) {
            runCatching { sink.onRecord(record) }
        }
    }

    private fun elapsedMillis(startedAt: Long): Long =
        (System.nanoTime() - startedAt) / NANOS_PER_MILLI

    private companion object {
        const val DEFAULT_RECENT_CAPACITY = 500
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
