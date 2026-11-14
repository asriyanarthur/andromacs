package com.example.andromacs.core.parser

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * A parsed agenda date and the source text it came from (T-037).
 *
 * `date` is a calendar date only; time-of-day/repeaters are intentionally not
 * represented in M6 (OQ-002). [raw] keeps the original planning value for the
 * UI/diagnostics.
 */
data class AgendaDate(
    val date: LocalDate,
    val raw: String,
)

/**
 * v1 Org date parser (S-007 FR-2, OQ-002).
 *
 * Supported:
 * - ISO `YYYY-MM-DD`;
 * - active `<YYYY-MM-DD [Day] [HH:MM] [repeater]>`;
 * - inactive `[YYYY-MM-DD [Day] [HH:MM] [repeater]]`.
 *
 * The date is validated by [LocalDate.parse]; weekday, time and repeater are
 * ignored for semantics. Anything else returns `null` instead of throwing.
 */
object AgendaDateParser {

    private val ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE
    private val DATE_TEXT = Regex("""\d{4}-\d{2}-\d{2}""")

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
        return AgendaDate(date = date, raw = text)
    }

    /** Convenience for callers that only need the date. */
    fun parseDate(raw: String?): LocalDate? = parse(raw)?.date

    /**
     * Deadline wins over scheduled; closed is not an active task date.
     * A malformed deadline falls back to a valid scheduled value.
     */
    fun select(headline: Headline): AgendaDate? {
        val planning = headline.planning ?: return null
        return parse(planning.deadline) ?: parse(planning.scheduled)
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
    ): AgendaEntry = build(
        headline = row.title,
        filePath = row.filePath,
        startLine = row.startLine,
        dueDate = AgendaDateParser.parseDate(row.plannedDate),
        todoKeyword = row.todoKeyword,
        tags = TagJsonCodec.decode(row.tagsJson),
        dateKind = dateKindOf(row.plannedKind),
        priority = row.priority,
        today = today,
        weekEnd = weekEnd,
    )

    fun fromHeadline(
        headline: Headline,
        filePath: String,
        today: LocalDate,
        weekEnd: LocalDate = today.plusDays(7),
    ): AgendaEntry = build(
        headline = headline.title,
        filePath = filePath,
        startLine = headline.startLine,
        dueDate = AgendaDateParser.select(headline)?.date,
        todoKeyword = headline.todoKeyword,
        tags = headline.tags,
        dateKind = dateKindOf(headline.planning),
        priority = headline.priority?.toString(),
        today = today,
        weekEnd = weekEnd,
    )

    /** Strict `plannedKind` → enum mapping; anything else (garbage, null) is unknown. */
    private fun dateKindOf(plannedKind: String?): AgendaDateKind? = when (plannedKind) {
        "deadline" -> AgendaDateKind.DEADLINE
        "scheduled" -> AgendaDateKind.SCHEDULED
        else -> null
    }

    /** Deadline wins over scheduled, as in [AgendaDateParser.select] (S-031 FR-A2). */
    private fun dateKindOf(planning: Planning?): AgendaDateKind? = when {
        AgendaDateParser.parse(planning?.deadline) != null -> AgendaDateKind.DEADLINE
        AgendaDateParser.parse(planning?.scheduled) != null -> AgendaDateKind.SCHEDULED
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
        today: LocalDate,
        weekEnd: LocalDate,
    ): AgendaEntry {
        require(!weekEnd.isBefore(today)) { "weekEnd must not be before today" }
        return AgendaEntry(
            headline = headline,
            filePath = filePath,
            startLine = startLine,
            dueDate = dueDate,
            todoKeyword = todoKeyword,
            isOverdue = dueDate != null && dueDate.isBefore(today),
            isToday = dueDate != null && dueDate == today,
            isThisWeek = dueDate != null && !dueDate.isBefore(today) && dueDate.isBefore(weekEnd),
            tags = tags,
            dateKind = dateKind,
            priority = priority,
        )
    }
}
