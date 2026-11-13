package com.example.andromacs.core.parser

import java.util.Locale

/**
 * Agenda filter (S-009 FR-6, T-055).
 *
 * - [todoKeywords]: empty = no restriction (the selector already drops the
 *   done keywords — `DONE`, `CANCELLED`, …); otherwise any of the keys matches
 *   (OR), case-insensitive.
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
        )
    }

    /** Distinct TODO keys present in [groups], without the done ones, sorted. */
    fun availableTodoKeywords(
        groups: AgendaGroups,
        keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ): List<String> =
        allEntries(groups)
            .mapNotNull { entry -> entry.todoKeyword?.trim()?.takeIf { it.isNotEmpty() } }
            .filterNot { keyword -> keywords.isDone(keyword) }
            .distinct()
            .sorted()

    /** Distinct tags present in [groups], sorted. */
    fun availableTags(groups: AgendaGroups): List<String> =
        allEntries(groups)
            .flatMap { entry -> entry.tags }
            .filter { tag -> tag.isNotBlank() }
            .distinct()
            .sorted()

    private fun allEntries(groups: AgendaGroups): List<AgendaEntry> =
        groups.overdue + groups.today + groups.thisWeek + groups.noDate
}
