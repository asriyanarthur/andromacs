package com.example.andromacs.core.logging

/**
 * Process-wide registry for the diagnostics journal (T-073, ADR-0013).
 *
 * UI and ViewModels log through this object so instrumentation does not have to
 * thread an [EventLog] through every factory. [com.example.andromacs.AndromacsApplication]
 * installs the production instance once; tests replace/reset it explicitly,
 * which keeps the global mutable state visible and easy to isolate.
 */
object AppLog {

    @Volatile
    private var delegate: EventLog = EventLog()

    val log: EventLog get() = delegate

    fun install(log: EventLog) {
        delegate = log
    }

    fun reset() {
        delegate = EventLog()
    }

    fun event(
        name: String,
        kind: EventKind = EventKind.USER_ACTION,
        attributes: Map<String, String> = emptyMap(),
    ) = delegate.event(name, kind, attributes)

    fun counter(
        name: String,
        delta: Long = 1L,
        attributes: Map<String, String> = emptyMap(),
    ) = delegate.counter(name, delta, attributes)

    fun <T> measure(
        name: String,
        attributes: Map<String, String> = emptyMap(),
        block: () -> T,
    ): T = delegate.measure(name, attributes, block)

    suspend fun <T> measureSuspend(
        name: String,
        attributes: Map<String, String> = emptyMap(),
        outcomeOf: (T) -> TimingOutcome = { TimingOutcome.SUCCESS },
        block: suspend () -> T,
    ): T = delegate.measureSuspend(name, attributes, outcomeOf, block)
}
