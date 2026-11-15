package com.example.andromacs.feature.versions

import com.example.andromacs.core.git.CommitResult
import com.example.andromacs.core.git.ContentResult
import com.example.andromacs.core.git.GitVersioning
import com.example.andromacs.core.git.HistoryResult
import com.example.andromacs.core.git.HistoryStatus

/**
 * The read/repair API the versions screen needs (S-035 FR-E/FR-G/FR-H, T-194).
 *
 * It mirrors the public part of [GitVersioning]; the interface exists so the
 * [FileVersionsViewModel] can be tested on the JVM with a fake history (TC-4).
 */
interface VersionHistory {

    /** Whether the history is available, disabled or unavailable (FR-D). */
    suspend fun status(): HistoryStatus

    /** Commits touching [relativePath], newest first, at most [limit]. */
    suspend fun history(relativePath: String, limit: Int): HistoryResult

    /** Bytes of [relativePath] in [hash]. */
    suspend fun content(relativePath: String, hash: String): ContentResult

    /** Explicit commit (FR-G: `pre-restore`/`restore`); `null` when unavailable. */
    suspend fun commitNowSync(trigger: String, message: String): CommitResult?

    /** Recreates the repository from the current mirror (FR-H). */
    suspend fun resetHistory(): CommitResult
}

/** Production adapter over [GitVersioning] (T-193); behaviour is unchanged. */
class GitVersioningHistory(
    private val versioning: GitVersioning,
) : VersionHistory {

    override suspend fun status(): HistoryStatus = versioning.status()

    override suspend fun history(relativePath: String, limit: Int): HistoryResult =
        versioning.history(relativePath, limit)

    override suspend fun content(relativePath: String, hash: String): ContentResult =
        versioning.content(relativePath, hash)

    override suspend fun commitNowSync(trigger: String, message: String): CommitResult? =
        versioning.commitNowSync(trigger, message)

    override suspend fun resetHistory(): CommitResult = versioning.resetHistory()
}
