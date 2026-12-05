package com.example.andromacs.core.parser

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * A parsed agenda date and the source text it came from (T-037, T-218).
 *
 * `date` is a calendar date only. [time]/[endTime] carry the optional
 * time-of-day (and a range end) extracted for display/sorting only — the date
 * selection semantics never depend on them (S-039 FR-A1). Repeaters are still
 * not represented. [raw] keeps the original planning value for the
 * UI/diagnostics.
 */
data class AgendaDate(
    val date: LocalDate,
    val raw: String,
    val time: LocalTime? = null,
    val endTime: LocalTime? = null,
)

/**
 * v1 Org date parser (S-007 FR-2, S-039 FR-A1).
 *
 * Supported:
 * - ISO `YYYY-MM-DD`;
 * - active `<YYYY-MM-DD [Day] [HH:MM[-HH:MM]] [repeater]>`;
 * - inactive `[YYYY-MM-DD [Day] [HH:MM[-HH:MM]] [repeater]]`.
 *
 * The date is validated by [LocalDate.parse] from the first ten characters
 * (unchanged semantics, OQ-002). Weekday and repeater stay ignored; the time
 * token after the date is extracted for display only — an invalid time leaves
 * the date valid and `time = null`. Anything else returns `null` instead of
 * throwing.
 */
object AgendaDateParser {

    private val ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE
    private val DATE_TEXT = Regex("""\d{4}-\d{2}-\d{2}""")

    /** `H:MM`, `HH:MM` or a range `H:MM-H:MM` (whole token only, S-039 FR-A1). */
    private val TIME_TOKEN = Regex("""^(\d{1,2}):(\d{2})(?:-(\d{1,2}):(\d{2}))?$""")

    /**
     * One **active** timestamp anywhere in a text: `<YYYY-MM-DD …>`
     * (S-031 FR-A5). Inactive `[...]`, bare dates and links never match the
     * brackets; the match is still validated by [parse], so an invalid date
     * inside brackets is skipped and the scan continues.
     */
    private val ACTIVE_TIMESTAMP = Regex("""<\d{4}-\d{2}-\d{2}[^<>\n]*>""")

    /**
     * Link constructs of body text: `[[target][description]]`, `[[target]]` and
     * `<scheme:…>` auto-links. Their text is a link, not a date of the task, so
     * it is blanked before the timestamp scan (T-303).
     */
    private val LINK_CONSTRUCT = Regex("""\[\[[^\]]*](?:\[[^\]]*])?]|<[A-Za-z][A-Za-z0-9+.-]*:[^<>\n]*>""")

    private val WHITESPACE = Regex("""\s+""")

    /** Parses [raw], returning the date and trimmed source text. */
    fun parse(raw: String?): AgendaDate? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null

        val inner = when {
            text.length >= 2 && text.startsWith('<') && text.endsWith('>') ->
                text.substring(1, text.length - 1)

            text.length >= 2 && text.startsWith('[') && text.endsWith(']') ->
                text.substring(1, text.length - 1)

            else -> text
        }.trim()

        if (inner.length < 10) return null
        val dateText = inner.substring(0, 10)
        if (!DATE_TEXT.matches(dateText)) return null
        // Require a separator after the date (weekday/time/repeater) or end.
        if (inner.length > 10 && !inner[10].isWhitespace()) return null

        val date = try {
            LocalDate.parse(dateText, ISO_DATE)
        } catch (error: Exception) {
            return null
        }
        val (time, endTime) = parseTime(inner)
        return AgendaDate(date = date, raw = text, time = time, endTime = endTime)
    }

    /**
     * Extracts the time token that follows the date (and the optional weekday).
     *
     * Only whole whitespace-separated tokens are considered, so a repeater
     * (`+1w`) or any other trailing text is skipped. The first structurally
     * time-like token wins: if its values are out of range the entry is simply
     * untimed (S-039 FR-A1). An end time not after the start is dropped.
     */
    private fun parseTime(inner: String): Pair<LocalTime?, LocalTime?> {
        if (inner.length <= 10) return null to null
        for (token in inner.substring(10).trim().split(WHITESPACE)) {
            val match = TIME_TOKEN.matchEntire(token) ?: continue
            val groups = match.groupValues
            val start = timeOf(groups[1], groups[2]) ?: return null to null
            val end = if (groups[3].isEmpty()) null else timeOf(groups[3], groups[4])
            return start to end?.takeIf { it.isAfter(start) }
        }
        return null to null
    }

    /** `H:MM` → [LocalTime], `null` when out of the 0–23 / 0–59 range. */
    private fun timeOf(hour: String, minute: String): LocalTime? {
        val hours = hour.toIntOrNull() ?: return null
        val minutes = minute.toIntOrNull() ?: return null
        if (hours !in 0..23 || minutes !in 0..59) return null
        return LocalTime.of(hours, minutes)
    }

    /** Convenience for callers that only need the date. */
    fun parseDate(raw: String?): LocalDate? = parse(raw)?.date

    /**
     * The first **active** timestamp of free text — the body of a headline
     * (S-031 FR-A5, T-303): `<2026-12-14 Mon 19:00>`. Inactive `[...]` and
     * bare ISO dates are not dates of a task; link constructs are skipped
     * entirely, and a timestamp that does not [parse] is skipped so the next
     * one can still be found.
     */
    fun parseFirstInText(text: String?): AgendaDate? {
        val value = text ?: return null
        if (value.indexOf('<') < 0) return null
        val plain = LINK_CONSTRUCT.replace(value, " ")
        for (match in ACTIVE_TIMESTAMP.findAll(plain)) {
            parse(match.value)?.let { return it }
        }
        return null
    }

    /**
     * Deadline wins over scheduled; closed is not an active task date.
     * A malformed deadline falls back to a valid scheduled value.
     */
    fun select(headline: Headline): AgendaDate? {
        val planning = headline.planning ?: return null
        return parse(planning.deadline) ?: parse(planning.scheduled)
    }

    /**
     * The date of a task as the agenda shows it (S-031 FR-A5, T-303):
     * the planning date ([select]); when the headline has **no**
     * `SCHEDULED`/`DEADLINE` at all, the first active timestamp of its own
     * [Headline.body] — the owner's habit of writing the date in the note
     * instead of a planning keyword. A present but malformed planning value is
     * not replaced by the body, so a broken `SCHEDULED:` never changes the
     * meaning of the entry.
     */
    fun selectWithBody(headline: Headline): AgendaDate? {
        val planning = headline.planning
        if (planning?.scheduled != null || planning?.deadline != null) return select(headline)
        return parseFirstInText(headline.body)
    }
}

/**
 * The kind of planning date an [AgendaEntry] carries (T-171, S-031 FR-A2).
 *
 * `null` means "unknown" — an index row written before `plannedKind` existed
 * or an Emacs-sidecar row; the UI then falls back to the Emacs `Sched.` suffix
 * (S-031 §8).
 */
enum class AgendaDateKind {
    SCHEDULED,
    DEADLINE,
    /**
     * An active timestamp taken from the entry **body** because the headline
     * has no planning date (S-031 FR-A5, T-303). It dates the row — the task
     * appears under that date — but it is **not** a schedule: Emacs never puts
     * such a row into its overdue section, so [AgendaEntry.isOverdue] is
     * `false` for it and no `Sched. Nx:` suffix is built (T-305, S-031 FR-A6).
     */
    BODY,
}

/**
 * One agenda row built from the index or a parsed headline (T-037).
 *
 * Predicates are evaluated with the injected [today] (and an exclusive
 * [weekEnd]) by [AgendaEntryMapper], so tests never depend on the wall clock.
 * [headline] is the title; the file/line pair is the navigation key.
 */
data class AgendaEntry(
    val headline: String,
    val filePath: String,
    val startLine: Int,
    val dueDate: LocalDate?,
    val todoKeyword: String?,
    val isOverdue: Boolean,
    val isToday: Boolean,
    val isThisWeek: Boolean,
    /** Org tags of the headline (T-055); empty when the source has none. */
    val tags: List<String> = emptyList(),
    /** Whether [dueDate] came from SCHEDULED or DEADLINE (T-171); `null` = unknown. */
    val dateKind: AgendaDateKind? = null,
    /**
     * Org priority of the headline (`A`, `B`, `C`, …) without the `[#…]`
     * cookie (T-177, S-031 FR-C2); `null` when the source has none.
     *
     * Kept as [String] to mirror [HeadlineIndexRow.priority] (the index is the
     * source for [AgendaEntryMapper.fromRow]) — a single character in practice.
     */
    val priority: String? = null,
    /**
     * Start time of the day (`H:MM` of the raw planning value, T-218/S-039
     * FR-A2); `null` = untimed row (Emacs-sidecar rows, old indexes, no time).
     */
    val startTime: LocalTime? = null,
    /** End time of an `H:MM-H:MM` range; `null` when absent or not after [startTime]. */
    val endTime: LocalTime? = null,
    /**
     * Whether [todoKeyword] is done **in the effective set of the entry's file**
     * (T-232, S-021 FR-5/FR-7 ред. M50). Carried from [HeadlineIndexRow.isDone]
     * so the agenda row style never needs a global keyword set; `false` for
     * sources without the flag (Emacs-sidecar rows are active by contract).
     */
    val isDone: Boolean = false,
)

/** Builds [AgendaEntry] values with deterministic date predicates. */
object AgendaEntryMapper {

    /**
     * @param weekEnd exclusive end of the current week window; default is
     *   `today + 7 days` (a seven-day agenda window).
     */
    fun fromRow(
        row: HeadlineIndexRow,
        today: LocalDate,
        weekEnd: LocalDate = today.plusDays(7),
    ): AgendaEntry {
        val planned = AgendaDateParser.parse(row.plannedDate)
        return build(
            headline = row.title,
            filePath = row.filePath,
            startLine = row.startLine,
            dueDate = planned?.date,
            todoKeyword = row.todoKeyword,
            tags = TagJsonCodec.decode(row.tagsJson),
            dateKind = dateKindOf(row.plannedKind),
            priority = row.priority,
            startTime = planned?.time,
            endTime = planned?.endTime,
            today = today,
            weekEnd = weekEnd,
            isDone = row.isDone,
        )
    }

    fun fromHeadline(
        headline: Headline,
        filePath: String,
        today: LocalDate,
        weekEnd: LocalDate = today.plusDays(7),
    ): AgendaEntry {
        // T-303 (S-031 FR-A5): a task with no planning date but a timestamp in
        // its body is dated by that timestamp.
        val selected = AgendaDateParser.selectWithBody(headline)
        return build(
            headline = headline.title,
            filePath = filePath,
            startLine = headline.startLine,
            dueDate = selected?.date,
            todoKeyword = headline.todoKeyword,
            tags = headline.tags,
            dateKind = dateKindOf(headline.planning, headline.body),
            priority = headline.priority?.toString(),
            startTime = selected?.time,
            endTime = selected?.endTime,
            today = today,
            weekEnd = weekEnd,
        )
    }

    /** Strict `plannedKind` → enum mapping; anything else (garbage, null) is unknown. */
    private fun dateKindOf(plannedKind: String?): AgendaDateKind? = when (plannedKind) {
        "deadline" -> AgendaDateKind.DEADLINE
        "scheduled" -> AgendaDateKind.SCHEDULED
        "body" -> AgendaDateKind.BODY
        else -> null
    }

    /**
     * Deadline wins over scheduled, as in [AgendaDateParser.select] (S-031
     * FR-A2); a body timestamp (T-303) is the fallback kind — but only when the
     * headline has no planning value at all, exactly like
     * [AgendaDateParser.selectWithBody].
     */
    private fun dateKindOf(planning: Planning?, body: String): AgendaDateKind? = when {
        AgendaDateParser.parse(planning?.deadline) != null -> AgendaDateKind.DEADLINE
        AgendaDateParser.parse(planning?.scheduled) != null -> AgendaDateKind.SCHEDULED
        planning?.scheduled != null || planning?.deadline != null -> null
        AgendaDateParser.parseFirstInText(body) != null -> AgendaDateKind.BODY
        else -> null
    }

    private fun build(
        headline: String,
        filePath: String,
        startLine: Int,
        dueDate: LocalDate?,
        todoKeyword: String?,
        tags: List<String>,
        dateKind: AgendaDateKind?,
        priority: String?,
        startTime: LocalTime?,
        endTime: LocalTime?,
        today: LocalDate,
        weekEnd: LocalDate,
        isDone: Boolean = false,
    ): AgendaEntry {
        require(!weekEnd.isBefore(today)) { "weekEnd must not be before today" }
        // T-305: a plain body timestamp is a dated row, not a schedule — Emacs
        // never treats it as overdue, so neither the `Sched. Nx:` suffix nor the
        // warning should ever be built for it.
        val overdue = dueDate != null && dueDate.isBefore(today) && dateKind != AgendaDateKind.BODY
        return AgendaEntry(
            headline = headline,
            filePath = filePath,
            startLine = startLine,
            dueDate = dueDate,
            todoKeyword = todoKeyword,
            isOverdue = overdue,
            isToday = dueDate != null && dueDate == today,
            isThisWeek = dueDate != null && !dueDate.isBefore(today) && dueDate.isBefore(weekEnd),
            tags = tags,
            dateKind = dateKind,
            priority = priority,
            startTime = startTime,
            endTime = endTime,
            isDone = isDone,
        )
    }
}
