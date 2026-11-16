package com.example.andromacs.core.parser

/**
 * Emacs-like ordering of one agenda day (S-039 FR-A3, T-218).
 *
 * Timed rows go first, ascending by [AgendaEntry.startTime]; rows with equal
 * times keep their input order (`sortedWith` is stable). Untimed rows follow in
 * input order. Pure JVM code: the UI only renders what it returns.
 *
 * [AgendaDays.group] is intentionally left untouched — OVERDUE (dates
 * ascending, no time) and NO_DATE (plain list) keep their current order; the UI
 * applies [orderDay] to the TODAY/THIS_WEEK day groups only (T-219).
 */
object AgendaTimeOrder {

    /**
     * Returns [entries] as timed (ascending, stable) followed by untimed
     * (input order). The input list is not modified.
     */
    fun orderDay(entries: List<AgendaEntry>): List<AgendaEntry> {
        if (entries.isEmpty()) return emptyList()
        val (timed, untimed) = entries.partition { it.startTime != null }
        val sortedTimed = timed.sortedWith(compareBy { it.startTime })
        return sortedTimed + untimed
    }
}
