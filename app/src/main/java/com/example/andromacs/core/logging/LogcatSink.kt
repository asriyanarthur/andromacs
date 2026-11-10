package com.example.andromacs.core.logging

import android.util.Log

/**
 * Writes journal records to Logcat (T-073 / S-013 FR-5).
 *
 * Timing records slower than [slowThresholdMillis] use `Log.w` so
 * `adb logcat *:W` surfaces the operations that make the app feel slow; the
 * rest stay at info level. Platform logger failures are swallowed because
 * diagnostics must never break the feature it observes (FR-2).
 */
class LogcatSink(
    private val statOf: (String) -> TimingStat? = { null },
    private val slowThresholdMillis: Long = DEFAULT_SLOW_THRESHOLD_MILLIS,
) : LogSink {

    override fun onRecord(record: LogRecord) {
        val line = LogFormatter.format(record, statOf(record.name))
        runCatching {
            when (record) {
                is LogRecord.Event -> Log.i(TAG_EVENT, line)

                is LogRecord.Timing ->
                    if (record.durationMillis >= slowThresholdMillis) {
                        Log.w(TAG_PERF, line)
                    } else {
                        Log.i(TAG_PERF, line)
                    }

                is LogRecord.Counter -> Log.i(TAG_COUNT, line)
            }
        }
    }

    private companion object {
        const val TAG_EVENT = "AndromacsEvent"
        const val TAG_PERF = "AndromacsPerf"
        const val TAG_COUNT = "AndromacsCount"
        const val DEFAULT_SLOW_THRESHOLD_MILLIS = 500L
    }
}
