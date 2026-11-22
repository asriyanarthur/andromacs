package com.example.andromacs.feature.links

/**
 * Result of resolving an `[[id:UUID]]` link (S-009 §18 FR-ID3, T-234).
 *
 * [Found] carries the mirror-relative file and the 0-based headline line the
 * outline scrolls to / opens at; [NotFound] covers both an unknown id and a
 * stale/empty index (the mirror-scan fallback is a non-goal of M52).
 */
sealed interface IdResolution {

    data class Found(val filePath: String, val startLine: Int) : IdResolution

    data object NotFound : IdResolution
}

/**
 * Looks up a headline by its `:ID:` property in the Room index (S-009 §18
 * FR-ID3/FR-ID4, T-234). Duplicates resolve deterministically to the FIRST
 * row in the (filePath, headlineIndex) order — no chooser dialog, like
 * `org-id-find`. The query runs on the IO dispatcher, never on main.
 */
interface IdLinkRepository {

    suspend fun resolve(id: String): IdResolution
}