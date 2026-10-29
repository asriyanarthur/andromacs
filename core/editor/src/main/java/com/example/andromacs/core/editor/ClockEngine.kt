package com.example.andromacs.core.editor

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale
import kotlin.math.abs

/** Headline range for a clock action (T-052). */
data class ClockTarget(
    val startLine: Int,
    val endLineExclusive: Int,
)

sealed interface ClockResult {

    data class Success(val buffer: EditorBuffer) : ClockResult

    /** Another headline (or this one) already has an open `CLOCK:` line. */
    data object AlreadyClocked : ClockResult

    /** `clockOut` found no open `CLOCK:` line anywhere in the file. */
    data object NoActiveClock : ClockResult

    data object HeadlineMissing : ClockResult

    /** A `:LOGBOOK:` drawer without `:END:`. */
    data object MalformedLogbook : ClockResult
}

/**
 * Org-compatible clocking over [EditorBuffer] (S-009 FR-3, T-052).
 *
 * Format and decisions:
 * - `CLOCK: [YYYY-MM-DD Day HH:MM]` (English three-letter day, injected
 *   timestamp; locale-independent), as Org writes it;
 * - only **one active clock per file** (Org clocks out the previous task; v1
 *   refuses a second `clockIn` instead of silently moving it);
 * - `clockOut` appends the closing time to the open line: `--HH:MM` when the
 *   clock ends on the same calendar day, and the full
 *   `--[YYYY-MM-DD Day HH:MM]` when it crosses midnight (a bare `--HH:MM` would
 *   be ambiguous);
 * - clock lines live in `:LOGBOOK:`. A new drawer is created after the heading,
 *   its planning line and any leading drawers (PROPERTIES/NOTES…), i.e.
 *   `:LOGBOOK:` is the last drawer directly under the heading; an existing
 *   `:LOGBOOK:` anywhere in the subtree is reused;
 * - [totalTime] sums **closed** intervals inside the subtree, accepts Org
 *   `[start]--[end]` and the compact `[start]--HH:MM`, ignores open/invalid
 *   lines and never throws.
 *
 * Scanning is line-based (drawers are opaque in the parser); a literal
 * `CLOCK:` line inside a src block could be picked up — documented v1 limit.
 */
object ClockEngine {

    private val CLOCK_PREFIX = Regex("""^(\s*)CLOCK:\s*(.*)$""")

    private val STAMP =
        Regex("""\[(\d{4}-\d{2}-\d{2}) [A-Za-z]{3} (\d{2}):(\d{2})\]""")

    private val FULL_CLOSE =
        Regex("""^--\[(\d{4}-\d{2}-\d{2}) [A-Za-z]{3} (\d{2}):(\d{2})\]""")

    private val COMPACT_CLOSE = Regex("""^--(\d{2}):(\d{2})$""")

    private val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    /** Org timestamp text, e.g. `[2026-10-29 Thu 14:05]`. */
    fun formatTimestamp(timestamp: LocalDateTime): String {
        val day = DAYS[timestamp.dayOfWeek.value - 1]
        return "[" + timestamp.toLocalDate() + " " + day + " " +
            String.format(Locale.ROOT, "%02d:%02d", timestamp.hour, timestamp.minute) + "]"
    }

    fun clockIn(
        buffer: EditorBuffer,
        target: ClockTarget,
        timestamp: LocalDateTime,
    ): ClockResult {
        if (!isValidTarget(buffer, target)) return ClockResult.HeadlineMissing
        if (findActiveClock(buffer) != null) return ClockResult.AlreadyClocked

        val stamp = formatTimestamp(timestamp)
        val existing = findLogbook(buffer, target)
        return when (existing) {
            is Logbook.Malformed -> ClockResult.MalformedLogbook
            is Logbook.Found -> {
                val indent = buffer[existing.openLine]
                    .takeWhile { char -> char == ' ' || char == '\t' }
                ClockResult.Success(
                    buffer.insertLine(existing.closeLine, "$indent" + "CLOCK: " + stamp),
                )
            }

            Logbook.Missing -> {
                val insertAt = insertionLine(buffer, target)
                ClockResult.Success(
                    buffer.replaceRange(
                        insertAt,
                        insertAt,
                        listOf(":LOGBOOK:", "CLOCK: $stamp", ":END:"),
                    ),
                )
            }
        }
    }

    /** Closes the (single) open clock anywhere in the file. */
    fun clockOut(buffer: EditorBuffer, timestamp: LocalDateTime): ClockResult {
        val active = findActiveClock(buffer) ?: return ClockResult.NoActiveClock
        val line = buffer[active.line]
        val prefix = CLOCK_PREFIX.matchEntire(line)?.groupValues?.get(1).orEmpty()
        val stamp = active.start
        val closing = if (stamp.toLocalDate() == timestamp.toLocalDate()) {
            "--" + String.format(Locale.ROOT, "%02d:%02d", timestamp.hour, timestamp.minute)
        } else {
            "--" + formatTimestamp(timestamp)
        }
        return ClockResult.Success(
            buffer.replaceLine(active.line, "$prefix" + "CLOCK: " + active.text + closing),
        )
    }

    /** Sum of closed intervals inside `[startLine, endLineExclusive)`. */
    fun totalTime(buffer: EditorBuffer, target: ClockTarget): Duration {
        if (!isValidTarget(buffer, target)) return Duration.ZERO
        var total = Duration.ZERO
        for (index in target.startLine until target.endLineExclusive) {
            parseInterval(buffer[index])?.let { interval ->
                if (!interval.isNegative) total += interval
            }
        }
        return total
    }

    fun formatDuration(duration: Duration): String {
        val minutes = abs(duration.toMinutes())
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            hours > 0 && rest > 0 -> "${hours}h ${rest}m"
            hours > 0 -> "${hours}h"
            else -> "${rest}m"
        }
    }

    private data class ActiveClock(
        val line: Int,
        val start: LocalDateTime,
        /** Timestamp text including brackets. */
        val text: String,
    )

    private fun findActiveClock(buffer: EditorBuffer): ActiveClock? {
        var found: ActiveClock? = null
        for (index in 0 until buffer.lineCount) {
            val match = CLOCK_PREFIX.matchEntire(buffer[index]) ?: continue
            val stamp = STAMP.matchEntire(match.groupValues[2].trim()) ?: continue
            found = ActiveClock(
                line = index,
                start = stamp.toDateTime(),
                text = stamp.value,
            )
        }
        return found
    }

    /** Duration of a closed clock line, or `null` for open/invalid lines. */
    private fun parseInterval(line: String): Duration? {
        val body = CLOCK_PREFIX.matchEntire(line)?.groupValues?.get(2)?.trim() ?: return null
        val stamp = STAMP.find(body) ?: return null
        // Org may append a computed summary (`=>  1:25`) — ignore it.
        val after = body.substring(stamp.range.last + 1).substringBefore("=>").trim()
        if (after.isEmpty()) return null

        val start = stamp.toDateTime()
        FULL_CLOSE.matchEntire(after)?.let { close ->
            val end = LocalDateTime.of(
                LocalDate.parse(close.groupValues[1]),
                LocalTime.of(close.groupValues[2].toInt(), close.groupValues[3].toInt()),
            )
            return if (end.isBefore(start)) null else Duration.between(start, end)
        }
        COMPACT_CLOSE.matchEntire(after)?.let { close ->
            val end = LocalDateTime.of(
                start.toLocalDate(),
                LocalTime.of(close.groupValues[1].toInt(), close.groupValues[2].toInt()),
            ).let { candidate ->
                if (candidate.isBefore(start)) candidate.plusDays(1) else candidate
            }
            return Duration.between(start, end)
        }
        return null
    }

    private fun MatchResult.toDateTime(): LocalDateTime = LocalDateTime.of(
        LocalDate.parse(groupValues[1]),
        LocalTime.of(groupValues[2].toInt(), groupValues[3].toInt()),
    )

    private sealed interface Logbook {
        data class Found(val openLine: Int, val closeLine: Int) : Logbook
        data object Missing : Logbook
        data object Malformed : Logbook
    }

    private fun findLogbook(buffer: EditorBuffer, target: ClockTarget): Logbook {
        val limit = minOf(target.endLineExclusive, buffer.lineCount)
        var open = -1
        for (index in (target.startLine + 1) until limit) {
            if (buffer[index].trim().equals(LOGBOOK, ignoreCase = true)) {
                open = index
                break
            }
        }
        if (open < 0) return Logbook.Missing
        for (index in (open + 1) until limit) {
            if (buffer[index].trim().equals(DRAWER_END, ignoreCase = true)) {
                return Logbook.Found(openLine = open, closeLine = index)
            }
        }
        return Logbook.Malformed
    }

    /**
     * After the heading: planning lines, then any leading drawers. The new
     * LOGBOOK therefore ends up as the last drawer directly under the heading.
     */
    private fun insertionLine(buffer: EditorBuffer, target: ClockTarget): Int {
        val limit = minOf(target.endLineExclusive, buffer.lineCount)
        var index = target.startLine + 1
        while (index < limit && PLANNING.matches(buffer[index])) index++
        while (index < limit) {
            val name = drawerOpen(buffer[index]) ?: break
            var close = index + 1
            while (close < limit && !buffer[close].trim().equals(DRAWER_END, true)) close++
            if (close >= limit) break
            index = close + 1
            if (name.equals(LOGBOOK.trim(':'), ignoreCase = true)) break
        }
        return index
    }

    private fun drawerOpen(line: String): String? =
        DRAWER_OPEN.matchEntire(line)?.groupValues?.get(1)

    private fun isValidTarget(buffer: EditorBuffer, target: ClockTarget): Boolean =
        target.startLine in 0 until buffer.lineCount &&
            target.endLineExclusive in (target.startLine + 1)..buffer.lineCount

    private val PLANNING =
        Regex("""^\s*(SCHEDULED|DEADLINE|CLOSED)\s*:.*$""", RegexOption.IGNORE_CASE)
    private val DRAWER_OPEN = Regex("""^\s*:([A-Za-z0-9_@#%\-]+):\s*$""")

    private const val LOGBOOK = ":LOGBOOK:"
    private const val DRAWER_END = ":END:"
}
