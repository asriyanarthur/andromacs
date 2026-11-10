package com.example.andromacs.core.logging

import java.time.Instant

/**
 * Renders a [LogRecord] as a single line for Logcat and the diagnostics file
 * (S-013 FR-1). One record is always one line: attribute values cannot inject
 * newlines, so line-based file rotation stays simple.
 */
object LogFormatter {

    fun format(record: LogRecord, stat: TimingStat? = null): String {
        val timestamp = Instant.ofEpochMilli(record.timestampMillis).toString()
        return when (record) {
            is LogRecord.Event -> buildString {
                append(timestamp)
                append(" EVENT action=")
                append(record.kind.token())
                append(" name=")
                append(record.name)
                appendAttributes(record.attributes)
            }

            is LogRecord.Timing -> buildString {
                append(timestamp)
                append(" PERF name=")
                append(record.name)
                append(" duration=")
                append(record.durationMillis)
                append("ms outcome=")
                append(record.outcome.name.lowercase())
                if (stat != null) {
                    append(" count=")
                    append(stat.count)
                    append(" avg=")
                    append(stat.averageMillis)
                    append("ms max=")
                    append(stat.maxMillis)
                    append("ms")
                }
                appendAttributes(record.attributes)
            }

            is LogRecord.Counter -> buildString {
                append(timestamp)
                append(" COUNT name=")
                append(record.name)
                append(" delta=")
                append(record.delta)
                append(" total=")
                append(record.total)
                appendAttributes(record.attributes)
            }
        }
    }

    private fun StringBuilder.appendAttributes(attributes: Map<String, String>) {
        for (key in attributes.keys.sorted()) {
            append(' ')
            append(escape(key))
            append('=')
            append(escape(attributes.getValue(key)))
        }
    }

    /** Keeps the line single-line and token-safe. */
    private fun escape(value: String): String = buildString(value.length) {
        for (char in value) {
            when (char) {
                ' ' -> append('_')
                '\r', '\n' -> append(' ')
                else -> append(char)
            }
        }
    }

    private fun EventKind.token(): String = when (this) {
        EventKind.USER_ACTION -> "ui"
        EventKind.NAVIGATION -> "nav"
        EventKind.LIFECYCLE -> "lifecycle"
        EventKind.ERROR -> "error"
    }
}
