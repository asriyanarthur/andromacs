package com.example.andromacs.core.editor

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Pure rules for the editor date picker (S-024 FR-D, T-136).
 *
 * Finds `SCHEDULED:`/`DEADLINE:` planning entries on a single line and rewrites
 * their date while keeping the Org timestamp shape:
 * `<YYYY-MM-DD Day[ HH:MM[-HH:MM]][ +1w]...>`.
 *
 * Only SCHEDULED and DEADLINE are recognised — `CLOSED` and other planning
 * fields are deliberately ignored (S-024 non-goals). Line-based, no parser
 * calls: the editor edits text and the index picks the change up on save.
 */
object PlanningDate {

    /** Planning fields supported by the date picker. */
    enum class Type(val keyword: String, val logValue: String) {
        SCHEDULED("SCHEDULED", "scheduled"),
        DEADLINE("DEADLINE", "deadline"),
    }

    private val KEYWORD =
        Regex("""\b(SCHEDULED|DEADLINE)\s*:""", RegexOption.IGNORE_CASE)

    private val DATE_PREFIX = Regex("""^\d{4}-\d{2}-\d{2}""")

    private val DAY_TOKEN = Regex("""^\s+[A-Za-z]{3}(?=\s|$)""")

    private val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    /**
     * One planning entry on a line.
     *
     * Offsets are relative to the line: [keywordStart] is the first character
     * of the keyword, [keywordEndExclusive] is right after the colon.
     * [timestampStart]/[timestampEndExclusive] span the `<...>` text and are
     * `null` when the line has no timestamp yet. [date] is the parsed date, or
     * `null` when the timestamp is missing/unparseable.
     */
    data class Target(
        val type: Type,
        val keywordStart: Int,
        val keywordEndExclusive: Int,
        val timestampStart: Int?,
        val timestampEndExclusive: Int?,
        val date: LocalDate?,
    )

    /** All supported planning entries in [line], in textual order. */
    fun find(line: String): List<Target> {
        val targets = mutableListOf<Target>()
        for (match in KEYWORD.findAll(line)) {
            val type = when (match.groupValues[1].uppercase(Locale.ROOT)) {
                Type.SCHEDULED.keyword -> Type.SCHEDULED
                else -> Type.DEADLINE
            }
            val keywordStart = match.range.first
            val keywordEnd = match.range.last + 1
            var index = keywordEnd
            while (index < line.length && (line[index] == ' ' || line[index] == '\t')) index++
            val timestampStart: Int?
            val timestampEnd: Int?
            if (index < line.length && line[index] == '<') {
                val close = line.indexOf('>', index + 1)
                if (close > index) {
                    timestampStart = index
                    timestampEnd = close + 1
                } else {
                    timestampStart = null
                    timestampEnd = null
                }
            } else {
                timestampStart = null
                timestampEnd = null
            }
            val inner = if (timestampStart != null && timestampEnd != null) {
                line.substring(timestampStart + 1, timestampEnd - 1)
            } else {
                null
            }
            targets += Target(
                type = type,
                keywordStart = keywordStart,
                keywordEndExclusive = keywordEnd,
                timestampStart = timestampStart,
                timestampEndExclusive = timestampEnd,
                date = parseDate(inner),
            )
        }
        return targets
    }

    /**
     * Entry closest to [offset] (a character offset inside the line), used to
     * pick between `SCHEDULED` and `DEADLINE` when both share a line.
     */
    fun nearest(targets: List<Target>, offset: Int): Target? {
        if (targets.isEmpty()) return null
        return targets.minByOrNull { target ->
            val start = target.keywordStart
            val end = target.timestampEndExclusive ?: target.keywordEndExclusive
            when {
                offset < start -> start - offset
                offset > end -> offset - end
                else -> 0
            }
        }
    }

    /**
     * Rewrites [line] so [target] carries [newDate].
     *
     * - Parsed timestamp: only the date and day abbreviation change; the time
     *   range and repeater are preserved (FR-D3).
     * - Unparseable timestamp: the whole `<...>` body is replaced (FR-D4).
     * - No timestamp: `<YYYY-MM-DD Day>` is appended after the keyword (edge
     *   case: empty planning entry).
     */
    fun replaceDate(line: String, target: Target, newDate: LocalDate): String {
        val formatted = formatDate(newDate)
        val tsStart = target.timestampStart
        val tsEnd = target.timestampEndExclusive
        return if (tsStart != null && tsEnd != null) {
            val inner = line.substring(tsStart + 1, tsEnd - 1)
            val replacement = if (target.date != null) {
                formatted + preservedSuffix(inner)
            } else {
                formatted
            }
            line.substring(0, tsStart + 1) + replacement + line.substring(tsEnd - 1)
        } else {
            // Nothing after the colon (or malformed): insert the timestamp and
            // normalise the spacing after the keyword.
            var index = target.keywordEndExclusive
            while (index < line.length && (line[index] == ' ' || line[index] == '\t')) index++
            line.substring(0, target.keywordEndExclusive) + " <" + formatted + ">" +
                line.substring(index)
        }
    }

    /** Org-style `YYYY-MM-DD Day` (English three-letter day, locale independent). */
    fun formatDate(date: LocalDate): String {
        val day = DAYS[date.dayOfWeek.value - 1]
        return "$date $day"
    }

    /** Parses the date at the start of the timestamp body, `null` if absent. */
    fun parseDate(inner: String?): LocalDate? {
        if (inner == null) return null
        val trimmed = inner.trimStart()
        val match = DATE_PREFIX.find(trimmed) ?: return null
        if (match.range.first != 0) return null
        return try {
            LocalDate.parse(match.value)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    /**
     * Text after the date+weekday in the timestamp body (time, time range,
     * repeater), so a date change keeps it byte-for-byte.
     */
    private fun preservedSuffix(inner: String): String {
        val trimmed = inner.trimStart()
        val match = DATE_PREFIX.find(trimmed) ?: return ""
        var rest = trimmed.substring(match.range.last + 1)
        DAY_TOKEN.find(rest)?.let { day -> rest = rest.substring(day.range.last + 1) }
        return rest
    }

    // ---------------------------------------------------------------------
    // Shift+swipe timestamp editing (S-024 FR-E3, T-137)
    // ---------------------------------------------------------------------

    /** Editable component of an Org timestamp, selected by the cursor. */
    enum class Field { YEAR, MONTH, DAY, HOUR, MINUTE }

    private val TIMESTAMP_SPAN = Regex("""<[^<>]*>""")

    private val TIMESTAMP_BODY = Regex(
        """^(\d{4})-(\d{2})-(\d{2})((?:\s+[A-Za-z]{3})?)""" +
            """((?:\s+(\d{2}):(\d{2})(?:-(\d{2}):(\d{2}))?)?)(.*)$""",
    )

    /**
     * Rewrites [line] so that the timestamp component under [offset] moves by
     * [delta] units (S-024 FR-E3: Shift+swipe up is +1, down is -1).
     *
     * The unit is picked from the character under the cursor (year, month,
     * day, hour, minute). The weekday abbreviation is recomputed; a time range
     * shifts together (duration preserved) and a repeater is kept verbatim.
     * Returns `null` when [offset] is not on an editable component (weekday,
     * separator, repeater, plain text) or the timestamp cannot be parsed.
     */
    fun adjustTimestampAt(line: String, offset: Int, delta: Int): String? {
        if (delta == 0) return null
        for (span in TIMESTAMP_SPAN.findAll(line)) {
            val open = span.range.first
            val close = span.range.last
            val bodyStart = open + 1
            if (offset !in bodyStart until close) continue
            val body = line.substring(bodyStart, close)
            val match = TIMESTAMP_BODY.matchEntire(body) ?: continue
            val field = fieldAt(match, offset - bodyStart) ?: continue
            val newBody = shiftedBody(match, field, delta) ?: continue
            return line.substring(0, bodyStart) + newBody + line.substring(close)
        }
        return null
    }

    /** Character offsets inside a timestamp body (`YYYY-MM-DD Day HH:MM`). */
    private fun fieldAt(match: MatchResult, offset: Int): Field? = when (offset) {
        0, 1, 2, 3 -> Field.YEAR
        5, 6 -> Field.MONTH
        8, 9 -> Field.DAY
        else -> {
            val weekdayPart = match.groupValues[4]
            val timePart = match.groupValues[5]
            val timeStart = 10 + weekdayPart.length
            if (timePart.isEmpty() ||
                offset < timeStart ||
                offset >= timeStart + timePart.length
            ) {
                null
            } else {
                when (offset - timeStart) {
                    1, 2, 7, 8 -> Field.HOUR
                    4, 5, 10, 11 -> Field.MINUTE
                    else -> null
                }
            }
        }
    }

    private fun shiftedBody(match: MatchResult, field: Field, delta: Int): String? {
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val date = try {
            LocalDate.of(year, month, day)
        } catch (_: DateTimeException) {
            return null
        }
        val hour = match.groupValues[6].toIntOrNull()
        val minute = match.groupValues[7].toIntOrNull()
        val endHour = match.groupValues[8].toIntOrNull()
        val endMinute = match.groupValues[9].toIntOrNull()
        val time = if (hour != null && minute != null) {
            try {
                LocalTime.of(hour, minute)
            } catch (_: DateTimeException) {
                return null
            }
        } else {
            null
        }

        var newDate = date
        var newHour = hour
        var newMinute = minute
        var newEndHour = endHour
        var newEndMinute = endMinute
        when (field) {
            Field.YEAR -> newDate = date.plusYears(delta.toLong())
            Field.MONTH -> newDate = date.plusMonths(delta.toLong())
            Field.DAY -> newDate = date.plusDays(delta.toLong())
            Field.HOUR, Field.MINUTE -> {
                if (time == null) return null
                val start = LocalDateTime.of(date, time)
                val shifted = if (field == Field.HOUR) {
                    start.plusHours(delta.toLong())
                } else {
                    start.plusMinutes(delta.toLong())
                }
                newDate = shifted.toLocalDate()
                newHour = shifted.hour
                newMinute = shifted.minute
                if (endHour != null && endMinute != null) {
                    val end = LocalDateTime.of(date, LocalTime.of(endHour, endMinute))
                    val shiftedEnd = if (field == Field.HOUR) {
                        end.plusHours(delta.toLong())
                    } else {
                        end.plusMinutes(delta.toLong())
                    }
                    newEndHour = shiftedEnd.hour
                    newEndMinute = shiftedEnd.minute
                }
            }
        }
        // Org timestamps are four-digit years; refuse to produce a broken shape.
        if (newDate.year !in 1..9999) return null

        val weekdayPart = if (match.groupValues[4].isNotEmpty()) {
            " " + DAYS[newDate.dayOfWeek.value - 1]
        } else {
            ""
        }
        val hourValue = newHour
        val minuteValue = newMinute
        val endHourValue = newEndHour
        val endMinuteValue = newEndMinute
        val timePart = if (hourValue != null && minuteValue != null) {
            val base = " " + twoDigits(hourValue) + ":" + twoDigits(minuteValue)
            if (endHourValue != null && endMinuteValue != null) {
                "$base-${twoDigits(endHourValue)}:${twoDigits(endMinuteValue)}"
            } else {
                base
            }
        } else {
            ""
        }
        return newDate.toString() + weekdayPart + timePart + match.groupValues[10]
    }

    private fun twoDigits(value: Int): String = value.toString().padStart(2, '0')
}
