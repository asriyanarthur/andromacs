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

/** Day grouping, day headers and overdue tags (S-031 FR-B, FR-D). */
object AgendaDays {

    private const val WEEK_TAG = " W"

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
     * Emacs overdue tag of [entry] relative to [today] (S-031 FR-D1):
     *
     * - scheduled / unknown kind → `Sched. Nx: <yyyy-MM-dd Ddd>`, `N = days + 1`;
     * - deadline → `-Nd.: <yyyy-MM-dd Ddd>`, `N = days`;
     * - no date or a date on/after [today] → `null` (nothing is overdue).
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

            AgendaDateKind.SCHEDULED, AgendaDateKind.BODY, null ->
                OverdueSuffix(text = "Sched. ${days + 1}x: $timestamp", face = OrgFace.SCHED)
        }
    }

    private val TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd EEE", Locale.ENGLISH)
}
