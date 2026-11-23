package com.example.andromacs.core.logging

/** Category of a user-visible event (S-013 FR-1). */
enum class EventKind {
    USER_ACTION,
    NAVIGATION,
    LIFECYCLE,
    ERROR,
}

/** Result of a measured operation (S-013 FR-3). */
enum class TimingOutcome {
    SUCCESS,
    FAILURE,

    /**
     * The operation was intentionally cancelled / superseded (S-042 FR-3.2,
     * T-247): a coalesced refresh or a caller abort. Not a failure — the work
     * was abandoned on purpose, so it must not paint the journal red. Recorded
     * only by [EventLog.measureSuspend] for [kotlinx.coroutines.CancellationException];
     * the synchronous [EventLog.measure] and genuine errors keep [FAILURE].
     */
    COALESCED,
}

/**
 * One immutable entry of the diagnostics journal (S-013 FR-1).
 *
 * Records are plain data so they can be kept in a bounded in-memory ring and
 * handed to sinks without Android types; the formatter is the only consumer
 * that knows about textual layout.
 */
sealed interface LogRecord {
    val name: String

    val timestampMillis: Long

    val attributes: Map<String, String>

    /** Something the user did or something that happened (T-072). */
    data class Event(
        override val name: String,
        val kind: EventKind = EventKind.USER_ACTION,
        override val timestampMillis: Long,
        override val attributes: Map<String, String> = emptyMap(),
    ) : LogRecord

    /** A measured operation with its outcome. */
    data class Timing(
        override val name: String,
        val durationMillis: Long,
        val outcome: TimingOutcome = TimingOutcome.SUCCESS,
        override val timestampMillis: Long,
        override val attributes: Map<String, String> = emptyMap(),
    ) : LogRecord

    /** A monotonically accumulating counter delta, with the running total. */
    data class Counter(
        override val name: String,
        val delta: Long,
        val total: Long,
        override val timestampMillis: Long,
        override val attributes: Map<String, String> = emptyMap(),
    ) : LogRecord
}
