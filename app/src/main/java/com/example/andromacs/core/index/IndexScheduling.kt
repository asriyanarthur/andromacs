package com.example.andromacs.core.index

/**
 * Scheduling boundary for incremental indexing (T-034).
 *
 * `enqueue` is intentionally cheap and idempotent: the unique WorkManager work
 * coalesces a sync/save burst into one index pass.
 */
interface IndexScheduling {
    fun enqueue()

    fun cancel()
}

/** Default for tests/foreground code paths that do not schedule WorkManager. */
object NoOpIndexScheduling : IndexScheduling {
    override fun enqueue() = Unit

    override fun cancel() = Unit
}
