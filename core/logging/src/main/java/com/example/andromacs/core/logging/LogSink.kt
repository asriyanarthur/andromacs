package com.example.andromacs.core.logging

/**
 * Destination for journal records (Logcat, file, tests).
 *
 * Implementations must be cheap on the caller thread (S-013 FR-5 / ADR-0013);
 * [EventLog] swallows sink failures so a broken sink cannot affect the app.
 */
interface LogSink {
    fun onRecord(record: LogRecord)
}
