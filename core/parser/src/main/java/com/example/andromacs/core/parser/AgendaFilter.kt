package com.example.andromacs.core.parser

import java.util.Locale

/**
 * Agenda filter (S-009 FR-6, T-055).
 *
 * - [todoKeywords]: empty = no restriction (the selector already drops the
 *   rows done per their file's workflow — T-232); otherwise any of the keys
 *   matches (OR), case-insensitive.
 * - [tags]: empty = no restriction; otherwise a row matches when it has **any**
 *   of the tags (OR), case-insensitive.
 * - TODO and tags are combined with AND.
 *
 * Filtering never changes the order inside groups.
 */
data class AgendaFilter(
    val todoKeywords: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
) {
    val isActive: Boolean get() = todoKeywords.isNotEmpty() || tags.isNotEmpty()

    fun matches(entry: AgendaEntry): Boolean {
        val todo = entry.todoKeyword?.trim()?.uppercase(Locale.ROOT)
        val todoMatches = todoKeywords.isEmpty() ||
            (todo != null && todoKeywords.any { key -> key.trim().equals(todo, true) })
        if (!todoMatches) return false
        if (tags.isEmpty()) return true
        return entry.tags.any { tag -> tags.any { wanted -> wanted.equals(tag, true) } }
    }
}

/** Pure helpers over [AgendaGroups] (T-055). */
object AgendaFilters {

    /** Applies [filter] to every group, preserving order. */
    fun apply(groups: AgendaGroups, filter: AgendaFilter): AgendaGroups {
        if (!filter.isActive) return groups
        return AgendaGroups(
            overdue = groups.overdue.filter(filter::matches),
            today = groups.today.filter(filter::matches),
            thisWeek = groups.thisWeek.filter(filter::matches),
            noDate = groups.noDate.filter(filter::matches),
            pastBody = groups.pastBody.filter(filter::matches),
        )
    }

    /**
     * The TODO filter chips: distinct keywords of the **visible** agenda rows
     * (T-232, S-021 FR-6 ред. M50). The selector already dropped the done rows
     * per their file's set, so no global keyword set participates here — a
     * keyword outside the setting still gets a chip when a file's workflow
     * keeps it active. Order is first appearance across the groups
     * (overdue → today → thisWeek → noDate), deduplicated; stable because the
     * groups themselves are deterministically ordered.
     *
     * `pastBody` is deliberately not a source (T-305 review D-6): such a row
     * keeps its own past date, so it is not rendered in the current «Даты»
     * window — a chip built from it would offer a filter that shows nothing.
     */
    fun availableTodoKeywords(groups: AgendaGroups): List<String> =
        visibleEntries(groups)
            .mapNotNull { entry -> entry.todoKeyword?.trim()?.takeIf { it.isNotEmpty() } }
            .distinct()

    /** Distinct tags present in the visible rows of [groups], sorted. */
    fun availableTags(groups: AgendaGroups): List<String> =
        visibleEntries(groups)
            .flatMap { entry -> entry.tags }
            .filter { tag -> tag.isNotBlank() }
            .distinct()
            .sorted()

    /** Rows the screen can print; past body rows are outside the window (D-6). */
    private fun visibleEntries(groups: AgendaGroups): List<AgendaEntry> =
        groups.overdue + groups.today + groups.thisWeek + groups.noDate
}
