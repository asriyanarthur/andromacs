package com.example.andromacs.core.io.save

/**
 * One side of a two-file refile (T-050).
 *
 * Implemented in `:app` by a per-path `SavePipeline` wrapper; tests use fakes.
 * [save] must re-check the conflict (a race may appear between [preflight] and
 * the write) and must not write on conflict.
 */
interface RefileSaveTarget {
    val relativePath: String

    fun preflight(): SavePreflight

    fun save(bytes: ByteArray): SaveOutcome
}

sealed interface RefileCommitOutcome {

    /** Both files were written (source first, then target). */
    data object Committed : RefileCommitOutcome

    /**
     * A preflight failed; **no file** was written. [reason] points at the side
     * that conflicted/failed.
     */
    data class Rejected(
        val relativePath: String,
        val reason: SavePreflight,
    ) : RefileCommitOutcome

    /**
     * The source was written but the target failed. Rollback of the source to
     * [RefileCommit.commit]'s `originalSourceBytes` was attempted;
     * [rolledBack] is `true` when the source no longer contains the move
     * (including the case where the source write itself failed).
     *
     * The repository stays consistent only when [rolledBack] is `true`; the UI
     * must report the partial state otherwise.
     */
    data class Partial(
        val failedPath: String,
        val failure: SaveOutcome,
        val rolledBack: Boolean,
    ) : RefileCommitOutcome
}

/**
 * Atomic-ish commit of a two-file refile over [SavePipeline]s (S-009 FR-1).
 *
 * SAF has no cross-document transaction, so the pipeline:
 * 1. preflights **both** files (conflict or missing file → [Rejected], nothing
 *    written);
 * 2. writes the source, then the target;
 * 3. if the target fails, restores the source bytes best-effort and reports
 *    [Partial].
 *
 * The caller holds the mirror mutex around [commit], so a background sync
 * cannot interleave the two writes.
 */
class RefileCommit(
    private val source: RefileSaveTarget,
    private val target: RefileSaveTarget,
) {

    fun commit(
        sourceBytes: ByteArray,
        targetBytes: ByteArray,
        originalSourceBytes: ByteArray,
    ): RefileCommitOutcome {
        val sourceCheck = source.preflight()
        if (sourceCheck !is SavePreflight.Ready) {
            return RefileCommitOutcome.Rejected(source.relativePath, sourceCheck)
        }
        val targetCheck = target.preflight()
        if (targetCheck !is SavePreflight.Ready) {
            return RefileCommitOutcome.Rejected(target.relativePath, targetCheck)
        }

        val sourceSave = source.save(sourceBytes)
        if (sourceSave !is SaveOutcome.Saved) {
            // Nothing was written; the files on disk still form a consistent pair.
            return RefileCommitOutcome.Partial(
                failedPath = source.relativePath,
                failure = sourceSave,
                rolledBack = true,
            )
        }

        val targetSave = target.save(targetBytes)
        if (targetSave is SaveOutcome.Saved) return RefileCommitOutcome.Committed

        val rolledBack = source.save(originalSourceBytes) is SaveOutcome.Saved
        return RefileCommitOutcome.Partial(
            failedPath = target.relativePath,
            failure = targetSave,
            rolledBack = rolledBack,
        )
    }
}
