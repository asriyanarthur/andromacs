package com.example.andromacs.core.parser

import java.util.Locale

/** Search match strength; ordinal order is the ranking order (best first). */
enum class SearchMatchKind {
    EXACT,
    PREFIX,
    SUBSTRING,
}

/**
 * Normalized search request (S-006 FR-4, T-035).
 *
 * Text is trimmed, inner whitespace is collapsed and lowercased with
 * [Locale.ROOT]; every term must occur in the headline title. Filters:
 * [todo] is compared case-insensitively, [planned] selects rows with/without a
 * non-null `plannedDate`.
 */
data class SearchQuery(
    val text: String,
    val todo: String? = null,
    val planned: Boolean? = null,
    val limit: Int = DEFAULT_LIMIT,
) {
    init {
        require(limit > 0) { "limit must be > 0: $limit" }
    }

    val normalizedText: String = normalize(text)

    val terms: List<String> = normalizedText
        .split(' ')
        .filter { it.isNotEmpty() }

    val isEmpty: Boolean get() = terms.isEmpty()

    val normalizedTodo: String? = todo?.trim()?.takeUnless { it.isEmpty() }
        ?.uppercase(Locale.ROOT)

    companion object {
        const val DEFAULT_LIMIT: Int = 50

        private fun normalize(value: String): String =
            value.trim()
                .replace(WHITESPACE, " ")
                .lowercase(Locale.ROOT)

        private val WHITESPACE = Regex("\\s+")
    }
}

/**
 * One search hit. [headline] is the title, [context] is reserved for a future
 * body snippet (M5 indexes headlines only, so it is empty).
 */
data class SearchResult(
    val filePath: String,
    val startLine: Int,
    val headline: String,
    val todoKeyword: String?,
    val context: String,
    val matchKind: SearchMatchKind,
)

/**
 * Deterministic in-memory ranking over already-fetched index rows (T-035).
 *
 * Order: EXACT before PREFIX before SUBSTRING, then file path and start line.
 * This keeps results stable across equal matches and is independent of SQL
 * row order. The DAO provides candidates; the same function is used by JVM
 * tests and the app repository.
 */
object OrgSearch {

    fun search(
        rows: List<HeadlineIndexRow>,
        query: SearchQuery,
    ): List<SearchResult> {
        if (query.isEmpty) return emptyList()

        return rows.asSequence()
            .filter { row -> matchesFilters(row, query) }
            .mapNotNull { row -> toResult(row, query) }
            .sortedWith(
                compareBy<SearchResult> { it.matchKind.ordinal }
                    .thenBy { it.filePath }
                    .thenBy { it.startLine },
            )
            .take(query.limit)
            .toList()
    }

    private fun matchesFilters(row: HeadlineIndexRow, query: SearchQuery): Boolean {
        val expectedTodo = query.normalizedTodo
        if (expectedTodo != null &&
            row.todoKeyword?.uppercase(Locale.ROOT) != expectedTodo
        ) {
            return false
        }
        if (query.planned != null && (row.plannedDate != null) != query.planned) {
            return false
        }
        return true
    }

    private fun toResult(row: HeadlineIndexRow, query: SearchQuery): SearchResult? {
        val title = row.title.lowercase(Locale.ROOT)
        if (!query.terms.all { term -> title.contains(term) }) return null

        val match = when {
            title == query.normalizedText -> SearchMatchKind.EXACT
            title.startsWith(query.normalizedText) -> SearchMatchKind.PREFIX
            else -> SearchMatchKind.SUBSTRING
        }
        return SearchResult(
            filePath = row.filePath,
            startLine = row.startLine,
            headline = row.title,
            todoKeyword = row.todoKeyword,
            context = "",
            matchKind = match,
        )
    }
}
