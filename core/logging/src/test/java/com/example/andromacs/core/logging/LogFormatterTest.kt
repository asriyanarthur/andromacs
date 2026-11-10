package com.example.andromacs.core.logging

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class LogFormatterTest {

    private val timestamp = Instant.parse("2026-11-10T09:15:22.345Z").toEpochMilli()

    @Test
    fun `formats event with kind token and attributes`() {
        val record = LogRecord.Event(
            name = "ui.editor.save",
            kind = EventKind.USER_ACTION,
            timestampMillis = timestamp,
            attributes = mapOf("file" to "notes/a.org"),
        )

        assertEquals(
            "2026-11-10T09:15:22.345Z EVENT action=ui name=ui.editor.save file=notes/a.org",
            LogFormatter.format(record),
        )
    }

    @Test
    fun `formats all event kinds`() {
        val expected = mapOf(
            EventKind.USER_ACTION to "ui",
            EventKind.NAVIGATION to "nav",
            EventKind.LIFECYCLE to "lifecycle",
            EventKind.ERROR to "error",
        )

        for ((kind, token) in expected) {
            val record = LogRecord.Event("e", kind, timestamp)
            assertEquals(
                "2026-11-10T09:15:22.345Z EVENT action=$token name=e",
                LogFormatter.format(record),
            )
        }
    }

    @Test
    fun `formats timing with aggregate stat`() {
        val record = LogRecord.Timing(
            name = "outline.load",
            durationMillis = 123,
            outcome = TimingOutcome.SUCCESS,
            timestampMillis = timestamp,
        )
        val stat = TimingStat(
            name = "outline.load",
            count = 4,
            totalMillis = 440,
            minMillis = 100,
            maxMillis = 300,
            lastMillis = 123,
        )

        assertEquals(
            "2026-11-10T09:15:22.345Z PERF name=outline.load duration=123ms " +
                "outcome=success count=4 avg=110ms max=300ms",
            LogFormatter.format(record, stat),
        )
    }

    @Test
    fun `formats failed timing without stat`() {
        val record = LogRecord.Timing(
            name = "editor.save",
            durationMillis = 7,
            outcome = TimingOutcome.FAILURE,
            timestampMillis = timestamp,
        )

        assertEquals(
            "2026-11-10T09:15:22.345Z PERF name=editor.save duration=7ms outcome=failure",
            LogFormatter.format(record),
        )
    }

    @Test
    fun `formats counter`() {
        val record = LogRecord.Counter(
            name = "ui.editor.save",
            delta = 1,
            total = 7,
            timestampMillis = timestamp,
        )

        assertEquals(
            "2026-11-10T09:15:22.345Z COUNT name=ui.editor.save delta=1 total=7",
            LogFormatter.format(record),
        )
    }

    @Test
    fun `prints attributes sorted by key and escaped`() {
        val record = LogRecord.Event(
            name = "ui.editor.save",
            timestampMillis = timestamp,
            attributes = mapOf(
                "zeta" to "last value",
                "alpha" to "first",
                "note" to "line1\nline2",
            ),
        )

        assertEquals(
            "2026-11-10T09:15:22.345Z EVENT action=ui name=ui.editor.save " +
                "alpha=first note=line1 line2 zeta=last_value",
            LogFormatter.format(record),
        )
    }

    @Test
    fun `formats epoch zero`() {
        val record = LogRecord.Counter("c", 1, 1, 0)

        assertEquals(
            "1970-01-01T00:00:00Z COUNT name=c delta=1 total=1",
            LogFormatter.format(record),
        )
    }
}
