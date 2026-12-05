package com.example.andromacs.core.parser

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.util.Locale

/**
 * Emacs-like day grouping of agenda entries (S-031 FR-B, FR-D; T-171).
 *
 * Pure JVM code: the UI only renders what these functions return, so the
 * formatting and the overdue counters are covered by plain unit tests.
 */

/**
 * One day of a section: a title date plus its entries (S-031 FR-B1).
 *
 * [date] is `null` for the undated group (`NO_DATE`), which is rendered last
 * and without a header.
 */
data class AgendaDayGroup(
    val date: LocalDate?,
    val entries: List<AgendaEntry>,
)

/**
 * The Emacs overdue tag appended to a row of the OVERDUE section (S-031 FR-D1).
 *
 * [text] is the ready-to-render tag (e.g. `Sched. 3x: <2026-11-12 Thu>`),
 * [face] the palette entry the UI paints it with.
 */
data class OverdueSuffix(
    val text: String,
    val face: OrgFace,
)

/**
 * The Emacs leader of a «Даты» row — the text that lives in the time column
 * of the week agenda (S-055 FR-R3): `Scheduled:`, `Deadline:`,
 * `Sched.306x:`, ` 2 d. ago:`.
 *
 * [text] is the ready-to-render leader including its trailing space (Emacs
 * `org-agenda-scheduled-leaders` / `org-agenda-deadline-leaders`), [face] the
 * palette entry the UI paints it with.
 */
data class AgendaLeader(
    val text: String,
    val face: OrgFace,
)

/** Day grouping, day headers and overdue tags (S-031 FR-B, FR-D; S-055). */
object AgendaDays {

    private const val WEEK_TAG = " W"

    /** Emacs `%-10s` width of the weekday name in a week-view day header. */
    const val WEEKDAY_WIDTH: Int = 10

    /**
     * Groups [entries] by `dueDate`, ascending, keeping the input order inside
     * a day. The undated group goes last; an empty input yields no groups.
     */
    fun group(entries: List<AgendaEntry>): List<AgendaDayGroup> {
        if (entries.isEmpty()) return emptyList()
        // `sortedWith` is stable, so equal dates keep their relative order.
        val sorted = entries.sortedWith(compareBy(nullsLast()) { it.dueDate })
        val groups = LinkedHashMap<LocalDate?, MutableList<AgendaEntry>>()
        for (entry in sorted) {
            groups.getOrPut(entry.dueDate) { mutableListOf() } += entry
        }
        return groups.map { (date, dayEntries) -> AgendaDayGroup(date, dayEntries) }
    }

    /**
     * Day header: `EEEE, d MMMM yyyy` in [locale] plus the ISO week
     * (`W##`), first character capitalized — e.g. ru
     * `Воскресенье, 15 ноября 2026 W46` (S-031 FR-B2).
     */
    fun header(date: LocalDate, locale: Locale): String {
        val day = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale).format(date)
        val week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR).toString().padStart(2, '0')
        val text = day + WEEK_TAG + week
        return text.replaceFirstChar { char ->
            if (char.isLowerCase()) char.titlecase(locale) else char.toString()
        }
    }

    /**
     * Day header of the week view «Даты» — Emacs `org-agenda-format-date-aligned`
     * (S-055 FR-W1): `%-10s %2d %s %4d` — weekday padded to 10, day `%2d`,
     * full month name of [locale], year `%4d` — plus ` W##` when [withWeek]
     * (the first displayed day only), e.g. ru
     * `Суббота     5 декабря 2026 W49`.
     */
    fun weekHeader(date: LocalDate, locale: Locale, withWeek: Boolean): String {
        val dayName = DateTimeFormatter.ofPattern("EEEE", locale).format(date)
            .replaceFirstChar { char ->
                if (char.isLowerCase()) char.titlecase(locale) else char.toString()
            }
        val month = DateTimeFormatter.ofPattern("MMMM", locale).format(date)
        val text = dayName.padEnd(WEEKDAY_WIDTH) +
            " " + date.dayOfMonth.toString().padStart(2) +
            " " + month +
            " " + date.year.toString().padStart(4)
        if (!withWeek) return text
        val week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR).toString().padStart(2, '0')
        return text + WEEK_TAG + week
    }

    /**
     * Leader of a week-view row — the Emacs text in the time column of the
     * «Даты» view (S-055 FR-R3), computed **relative to the rendered day**
     * [day]: `Scheduled: ` / `Deadline:  ` on the task's own day,
     * `Sched.%2dx: ` / `%2d d. ago: ` for a row shown on a later day
     * (overdue), `In %3d d.: ` for a future deadline. The counter is the
     * number of days between the date and [day], exactly as org-agenda prints
     * it (`diff = today - date`); the WEEK/LIST suffix keeps its own
     * `days + 1` convention (S-031 FR-D1).
     *
     * `null` — no leader: a body-dated row (`BODY`), an engine row with an
     * unknown kind, a future scheduled row, and every row without a date.
     */
    fun weekLeader(entry: AgendaEntry, day: LocalDate): AgendaLeader? {
        val date = entry.dueDate ?: return null
        val days = ChronoUnit.DAYS.between(date, day)
        return when {
            days > 0 -> when (entry.dateKind) {
                // A body timestamp is not a schedule: no overdue leader at all
                // (Emacs never prints such a row in the overdue block, T-305).
                AgendaDateKind.BODY -> null

                AgendaDateKind.DEADLINE ->
                    AgendaLeader(text = days.toString().padStart(2) + " d. ago:  ", face = OrgFace.WARNING)

                else ->
                    AgendaLeader(text = "Sched." + days.toString().padStart(2) + "x:  ", face = OrgFace.WARNING)
            }

            days < 0 -> when (entry.dateKind) {
                // Emacs warns ahead of a deadline (`In %3d d.: `). The selector
                // keeps a row under its own date, so this branch only serves
                // defensive/`In Nd` parity and pure tests.
                AgendaDateKind.DEADLINE -> AgendaLeader(
                    text = "In " + (-days).toString().padStart(3) + " d.:  ",
                    face = OrgFace.SCHED,
                )

                else -> null
            }

            else -> when (entry.dateKind) {
                AgendaDateKind.DEADLINE -> AgendaLeader("Deadline:   ", OrgFace.SCHED)
                AgendaDateKind.SCHEDULED -> AgendaLeader("Scheduled:  ", OrgFace.SCHED)
                // `BODY` (date taken from the task text) and an unknown kind
                // (an Emacs-engine row: the wire item has no `plannedKind`)
                // print no leader — Emacs does not label such a row either
                // (S-055 FR-R3, §8; D-3 of the review).
                AgendaDateKind.BODY, null -> null
            }
        }
    }

    /**
     * Emacs overdue tag of [entry] relative to [today] (S-031 FR-D1):
     *
     * - scheduled / unknown kind → `Sched. Nx: <yyyy-MM-dd Ddd>`, `N = days + 1`;
     * - deadline → `-Nd.: <yyyy-MM-dd Ddd>`, `N = days`;
     * - body timestamp and no date / a date on/after [today] → `null`:
     *   Emacs takes overdue from scheduled/deadline only (T-305, FR-A6).
     *
     * `Ddd` is the English 3-letter weekday, as printed by Org.
     */
    fun overdueSuffix(entry: AgendaEntry, today: LocalDate): OverdueSuffix? {
        val date = entry.dueDate ?: return null
        if (!date.isBefore(today)) return null

        val days = ChronoUnit.DAYS.between(date, today)
        val timestamp = "<" + date.format(TIMESTAMP) + ">"
        return when (entry.dateKind) {
            AgendaDateKind.DEADLINE ->
                OverdueSuffix(text = "-${days}d.: $timestamp", face = OrgFace.WARNING)

            AgendaDateKind.SCHEDULED, null ->
                OverdueSuffix(text = "Sched. ${days + 1}x: $timestamp", face = OrgFace.SCHED)

            AgendaDateKind.BODY ->
                null
        }
    }

    private val TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd EEE", Locale.ENGLISH)
}
