package com.example.andromacs.core.git

/**
 * One history entry for a file (S-035 FR-A).
 *
 * @property hash full 40-char commit id.
 * @property shortHash first 7 chars of [hash] (as shown in the UI).
 * @property timeMillis commit time in epoch milliseconds.
 * @property message commit message (first line).
 */
data class CommitInfo(
    val hash: String,
    val shortHash: String,
    val timeMillis: Long,
    val message: String,
)

/**
 * Outcome of [GitHistory.commitAll] / [GitHistory.reset].
 *
 * Working failures never escape as exceptions (S-035 FR-A): a broken repo is
 * reported as [Corrupt] so the UI can offer "reset history", everything else
 * as [Failed].
 */
sealed interface CommitResult {
    /** A commit was created; [changed] lists the staged paths relative to the work tree. */
    data class Committed(val hash: String, val changed: List<String>) : CommitResult

    /** Nothing changed since HEAD — no empty commit is created. */
    data object NothingToCommit : CommitResult

    /** Repository is damaged / cannot be opened; `reset()` recreates it. */
    data class Corrupt(val message: String) : CommitResult

    /** Any other failure (IO, unexpected JGit error). */
    data class Failed(val message: String) : CommitResult
}

/** Outcome of [GitHistory.history]. */
sealed interface HistoryResult {
    data class Success(val commits: List<CommitInfo>) : HistoryResult
    data class Corrupt(val message: String) : HistoryResult
    data class Failed(val message: String) : HistoryResult
}

/** Outcome of [GitHistory.content]. */
sealed interface ContentResult {
    /** File bytes as stored in the requested commit. */
    data class Success(val bytes: ByteArray) : ContentResult

    /** The path did not exist in that commit (not an error). */
    data object Missing : ContentResult

    data class Corrupt(val message: String) : ContentResult
    data class Failed(val message: String) : ContentResult
}

/**
 * Local git history of the mirror work tree (S-035 FR-A, ADR-0022).
 *
 * Implementations must never throw for working failures: every method returns
 * a sealed result. The gitdir lives outside the work tree (mirror rebuilds and
 * orphan cleanup must not destroy history) and only `*.org` files are tracked.
 */
interface GitHistory : AutoCloseable {
    /**
     * Stages every change (adds, modifications, deletions) of tracked `.org`
     * files and commits it. Returns [CommitResult.NothingToCommit] when the
     * index equals HEAD (no empty commits).
     */
    fun commitAll(message: String): CommitResult

    /**
     * Commits touching [relativePath] (work-tree relative, `/`-separated),
     * newest first, at most [limit] entries.
     */
    fun history(relativePath: String, limit: Int = DEFAULT_HISTORY_LIMIT): HistoryResult

    /** Bytes of [relativePath] as of [commitHash], or [ContentResult.Missing]. */
    fun content(relativePath: String, commitHash: String): ContentResult

    /**
     * Drops the whole gitdir, recreates the repository and commits the current
     * work tree as the baseline commit (`init: baseline`). Work-tree files are
     * never touched.
     */
    fun reset(): CommitResult

    companion object {
        const val DEFAULT_HISTORY_LIMIT: Int = 100
    }
}
