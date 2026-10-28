package com.example.andromacs.feature.search

import com.example.andromacs.core.parser.SearchQuery
import com.example.andromacs.core.parser.SearchResult

/**
 * Search over the Room index (S-006 FR-4/FR-5, T-035).
 *
 * @property indexStale at least one mirror fingerprint differs from the
 *   `org_files` cache (or the index is missing); results may be incomplete.
 */
data class SearchResults(
    val results: List<SearchResult>,
    val indexStale: Boolean = false,
)

interface SearchRepository {
    suspend fun search(query: SearchQuery): SearchResults
}
