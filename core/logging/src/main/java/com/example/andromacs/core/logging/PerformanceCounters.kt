package com.example.andromacs.core.logging

/** Aggregates for one measured operation name (S-013 FR-1). */
data class TimingStat(
    val name: String,
    val count: Long,
    val totalMillis: Long,
    val minMillis: Long,
    val maxMillis: Long,
    val lastMillis: Long,
) {
    val averageMillis: Long get() = if (count == 0L) 0L else totalMillis / count
}

/**
 * In-memory duration aggregates keyed by operation name.
 *
 * Kept separate from [EventLog] so the "where does it slow down" view
 * (S-013 US-15) does not need to keep individual timings. Thread-safe because
 * callers may measure from UI, IO and engine threads alike.
 */
class PerformanceCounters {
    private val lock = Any()
    private val measurements = HashMap<String, TimingStat>()

    fun record(name: String, durationMillis: Long) {
        synchronized(lock) {
            val previous = measurements[name]
            measurements[name] = if (previous == null) {
                TimingStat(
                    name = name,
                    count = 1L,
                    totalMillis = durationMillis,
                    minMillis = durationMillis,
                    maxMillis = durationMillis,
                    lastMillis = durationMillis,
                )
            } else {
                previous.copy(
                    count = previous.count + 1L,
                    totalMillis = previous.totalMillis + durationMillis,
                    minMillis = minOf(previous.minMillis, durationMillis),
                    maxMillis = maxOf(previous.maxMillis, durationMillis),
                    lastMillis = durationMillis,
                )
            }
        }
    }

    fun stat(name: String): TimingStat? = synchronized(lock) { measurements[name] }

    /** Snapshot sorted by name so reports are stable. */
    fun stats(): List<TimingStat> = synchronized(lock) {
        measurements.values.sortedBy { it.name }
    }

    fun reset() {
        synchronized(lock) { measurements.clear() }
    }
}
