package com.example.andromacs.core.editor

import java.time.Duration
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Pure clocking rules (T-052). */
class ClockEngineTest {

    @Test
    fun `clockIn creates LOGBOOK after planning and properties`() {
        val buffer = EditorBuffer.fromText(
            """
            * TODO Task
            SCHEDULED: <2026-10-29 Thu>
            :PROPERTIES:
            :ID: x
            :END:
            Body.
            """.trimIndent() + "\n",
        )

        val result = assertIs<ClockResult.Success>(
            ClockEngine.clockIn(
                buffer,
                ClockTarget(0, buffer.lineCount),
                LocalDateTime.of(2026, 10, 29, 10, 15),
            ),
        )

        val lines = result.buffer.lines
        assertEquals("* TODO Task", lines[0])
        assertEquals("SCHEDULED: <2026-10-29 Thu>", lines[1])
        assertEquals(":PROPERTIES:", lines[2])
        assertEquals(":ID: x", lines[3])
        assertEquals(":END:", lines[4])
        assertEquals(":LOGBOOK:", lines[5])
        assertEquals("CLOCK: [2026-10-29 Thu 10:15]", lines[6])
        assertEquals(":END:", lines[7])
        assertEquals("Body.", lines[8])
    }

    @Test
    fun `clockIn appends to an existing LOGBOOK and keeps indentation`() {
        val buffer = EditorBuffer.fromText(
            """
            * H
              :LOGBOOK:
              CLOCK: [2026-10-28 Wed 09:00]--09:30
              :END:
            Body
            """.trimIndent() + "\n",
        )

        val result = assertIs<ClockResult.Success>(
            ClockEngine.clockIn(
                buffer,
                ClockTarget(0, buffer.lineCount),
                LocalDateTime.of(2026, 10, 29, 11, 0),
            ),
        )

        val lines = result.buffer.lines
        assertEquals(buffer.lines.size + 1, lines.size)
        assertEquals("  :LOGBOOK:", lines[1])
        assertEquals("  CLOCK: [2026-10-28 Wed 09:00]--09:30", lines[2])
        assertEquals("  CLOCK: [2026-10-29 Thu 11:00]", lines[3])
        assertEquals("  :END:", lines[4])
        assertEquals("Body", lines[5])
    }

    @Test
    fun `second clockIn is refused while any clock is open`() {
        val buffer = EditorBuffer.fromText(
            """
            * A
            * B
            :LOGBOOK:
            CLOCK: [2026-10-29 Thu 09:00]
            :END:
            """.trimIndent() + "\n",
        )

        val result = ClockEngine.clockIn(
            buffer,
            ClockTarget(0, 1),
            LocalDateTime.of(2026, 10, 29, 10, 0),
        )

        assertEquals(ClockResult.AlreadyClocked, result)
    }

    @Test
    fun `clockOut closes with a full org timestamp`() {
        val buffer = EditorBuffer.fromText(
            """
            * H
              :LOGBOOK:
              CLOCK: [2026-10-29 Thu 09:00]
              :END:
            """.trimIndent() + "\n",
        )

        val result = assertIs<ClockResult.Success>(
            ClockEngine.clockOut(buffer, LocalDateTime.of(2026, 10, 29, 11, 30)),
        )

        assertEquals(
            "  CLOCK: [2026-10-29 Thu 09:00]--[2026-10-29 Thu 11:30]",
            result.buffer.lines[2],
        )
        assertEquals(buffer.lines.size, result.buffer.lines.size)
    }

    @Test
    fun `clockOut across midnight writes a full closing timestamp`() {
        val buffer = EditorBuffer.fromText(
            "* H\n:LOGBOOK:\nCLOCK: [2026-10-28 Wed 23:00]\n:END:\n",
        )

        val result = assertIs<ClockResult.Success>(
            ClockEngine.clockOut(buffer, LocalDateTime.of(2026, 10, 29, 1, 15)),
        )

        assertEquals(
            "CLOCK: [2026-10-28 Wed 23:00]--[2026-10-29 Thu 01:15]",
            result.buffer.lines[2],
        )
    }

    @Test
    fun `clockOut without an active clock is rejected`() {
        val buffer = EditorBuffer.fromText("* H\nCLOCK: [2026-10-29 Thu 09:00]--10:00\n")

        assertEquals(
            ClockResult.NoActiveClock,
            ClockEngine.clockOut(buffer, LocalDateTime.of(2026, 10, 29, 11, 0)),
        )
    }

    @Test
    fun `totalTime sums closed intervals and ignores open or malformed lines`() {
        val buffer = EditorBuffer.fromText(
            """
            * H
            CLOCK: [2026-10-27 Mon 09:00]--[2026-10-27 Mon 10:30] =>  1:30
            CLOCK: [2026-10-28 Tue 22:00]--[2026-10-29 Wed 01:00]
            CLOCK: [2026-10-29 Thu 09:00]--09:45
            CLOCK: [2026-10-29 Thu 12:00]
            CLOCK: nonsense
            """.trimIndent() + "\n",
        )

        val total = ClockEngine.totalTime(buffer, ClockTarget(0, buffer.lineCount))

        assertEquals(Duration.ofMinutes(90 + 180 + 45), total)
        assertEquals("5h 15m", ClockEngine.formatDuration(total))
    }

    @Test
    fun `legacy compact closing before the start counts as the next day`() {
        val buffer = EditorBuffer.fromText(
            "* H\nCLOCK: [2026-10-29 Thu 23:30]--00:30\n",
        )

        assertEquals(
            Duration.ofMinutes(60),
            ClockEngine.totalTime(buffer, ClockTarget(0, buffer.lineCount)),
        )
    }

    @Test
    fun `totalTime only counts the requested subtree`() {
        val buffer = EditorBuffer.fromText(
            """
            * A
            CLOCK: [2026-10-29 Thu 09:00]--10:00
            * B
            CLOCK: [2026-10-29 Thu 11:00]--12:30
            """.trimIndent() + "\n",
        )

        assertEquals(
            Duration.ofMinutes(60),
            ClockEngine.totalTime(buffer, ClockTarget(0, 3)),
        )
        assertEquals(
            Duration.ofMinutes(90),
            ClockEngine.totalTime(buffer, ClockTarget(2, 4)),
        )
    }

    @Test
    fun `duration formatting`() {
        assertEquals("0m", ClockEngine.formatDuration(Duration.ZERO))
        assertEquals("45m", ClockEngine.formatDuration(Duration.ofMinutes(45)))
        assertEquals("2h", ClockEngine.formatDuration(Duration.ofHours(2)))
        assertEquals("1h 5m", ClockEngine.formatDuration(Duration.ofMinutes(65)))
    }

    @Test
    fun `timestamp uses English day abbreviations`() {
        assertEquals(
            "[2026-10-29 Thu 14:05]",
            ClockEngine.formatTimestamp(LocalDateTime.of(2026, 10, 29, 14, 5)),
        )
        assertEquals(
            "[2026-11-02 Mon 00:00]",
            ClockEngine.formatTimestamp(LocalDateTime.of(2026, 11, 2, 0, 0)),
        )
        assertEquals(
            "[2026-11-01 Sun 23:59]",
            ClockEngine.formatTimestamp(LocalDateTime.of(2026, 11, 1, 23, 59)),
        )
    }

    @Test
    fun `crlf bom and final newline survive clock actions`() {
        val buffer = EditorBuffer.fromText("\uFEFF* H\r\nBody\r\n")
        val result = assertIs<ClockResult.Success>(
            ClockEngine.clockIn(
                buffer,
                ClockTarget(0, 2),
                LocalDateTime.of(2026, 10, 29, 9, 0),
            ),
        )

        assertEquals(
            "* H\r\n:LOGBOOK:\r\nCLOCK: [2026-10-29 Thu 09:00]\r\n:END:\r\nBody\r\n",
            result.buffer.text(),
        )
        assertTrue(result.buffer.hadBom)
    }

    @Test
    fun `malformed LOGBOOK and invalid targets are rejected`() {
        val buffer = EditorBuffer.fromText("* H\n:LOGBOOK:\nBody without end\n")

        assertEquals(
            ClockResult.MalformedLogbook,
            ClockEngine.clockIn(
                buffer,
                ClockTarget(0, 3),
                LocalDateTime.of(2026, 10, 29, 10, 0),
            ),
        )
        assertEquals(
            ClockResult.HeadlineMissing,
            ClockEngine.clockIn(
                buffer,
                ClockTarget(9, 10),
                LocalDateTime.of(2026, 10, 29, 10, 0),
            ),
        )
        assertEquals(
            Duration.ZERO,
            ClockEngine.totalTime(buffer, ClockTarget(9, 10)),
        )
    }

    @Test
    fun `clockOut rewrites only the active line`() {
        val buffer = EditorBuffer.fromText(
            "* H\nbody\n:LOGBOOK:\nCLOCK: [2026-10-29 Thu 09:00]\n:END:\n",
        )

        val result = assertIs<ClockResult.Success>(
            ClockEngine.clockOut(buffer, LocalDateTime.of(2026, 10, 29, 10, 0)),
        )

        assertEquals(buffer.lines.size, result.buffer.lines.size)
        assertEquals(buffer.lines[0], result.buffer.lines[0])
        assertEquals(buffer.lines[1], result.buffer.lines[1])
        assertEquals(
            "CLOCK: [2026-10-29 Thu 09:00]--[2026-10-29 Thu 10:00]",
            result.buffer.lines[3],
        )
        assertEquals(buffer.lines[4], result.buffer.lines[4])
    }
}
