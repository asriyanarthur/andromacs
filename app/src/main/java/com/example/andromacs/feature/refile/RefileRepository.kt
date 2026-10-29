package com.example.andromacs.feature.refile

import com.example.andromacs.core.parser.OrgDocument

/** Source headline selected for refile (T-050). */
data class RefileSource(
    val relativePath: String,
    val startLine: Int,
)

/**
 * Destination of a refile.
 *
 * @property startLine target headline line; `-1` inserts at the file root
 * @property level target headline level; `0` for the file root
 */
data class RefileTarget(
    val relativePath: String,
    val startLine: Int,
    val level: Int,
)

/** User-visible refile failure categories (T-050). */
enum class RefileFailure {
    SOURCE_NOT_FOUND,
    TARGET_NOT_FOUND,
    NOT_A_HEADLINE,
    TARGET_IS_SOURCE,
    TARGET_INSIDE_SOURCE,
    INVALID_TARGET,

    /** The mirror file no longer matches the manifest; rescan/sync first. */
    MIRROR_STALE,

    /** Another app changed the file since the last sync. */
    CONFLICT,
    FILE_MISSING,
    SAVE_ERROR,
    LOAD_FAILED,
}

sealed interface RefileOutcome {

    data object Moved : RefileOutcome

    data class Rejected(
        val failure: RefileFailure,
        val path: String? = null,
    ) : RefileOutcome

    /** Source was written but the target failed; [rolledBack] reports the source. */
    data class PartiallyWritten(
        val failedPath: String,
        val rolledBack: Boolean,
    ) : RefileOutcome
}

/**
 * Refile boundary (S-009 FR-1, T-050).
 *
 * The native path never needs the engine; the UI only knows this interface, so
 * tests use an in-memory fake.
 */
interface RefileRepository {

    /** Mirror-relative `.org` files that can receive a headline. */
    suspend fun listFiles(): List<String>

    /** Parsed outline of a mirror file (for the target picker). */
    suspend fun loadOutline(relativePath: String): OrgDocument

    suspend fun refile(source: RefileSource, target: RefileTarget): RefileOutcome
}
