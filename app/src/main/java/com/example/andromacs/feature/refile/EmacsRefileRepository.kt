package com.example.andromacs.feature.refile

import com.example.andromacs.core.io.save.RefileCommitOutcome

/** CAS baseline of one refile file read from the mirror manifest (T-095). */
data class EmacsRefileFileState(val revision: Long, val hash: String)

/**
 * An Emacs `refile/plan` proposal plus the CAS baselines of BOTH files
 * (T-095, ADR-0023). The plan removes source lines `[rangeStart, rangeEnd)`
 * and inserts [text] at the 0-based [targetLine]; the baselines are re-checked
 * under the mirror mutex before the two-file commit.
 */
data class EmacsRefileWriteRequest(
    val sourcePath: String,
    val targetPath: String,
    val rangeStart: Int,
    val rangeEnd: Int,
    val targetLine: Int,
    val text: String,
    val sourceRevision: Long,
    val sourceHash: String,
    val targetRevision: Long,
    val targetHash: String,
)

/**
 * Write boundary of the Emacs refile mode (T-095, ADR-0023, S-016 US-22).
 *
 * The engine only computes a move plan (`refile/plan`); this boundary applies
 * it through the existing save pipeline (`SafSavePipeline.refile` →
 * [RefileCommit]: preflight both files, roll the source back when the target
 * fails). The engine never writes either file.
 */
interface EmacsRefileWriter {

    /** Manifest revision/hash of [relativePath], or `null` when not tracked. */
    suspend fun fileState(relativePath: String): EmacsRefileFileState?

    /** Current mirror bytes of [relativePath] (for the preview), or `null`. */
    suspend fun readMirrorFile(relativePath: String): ByteArray?

    /**
     * Applies the plan through the two-file commit, re-checking the
     * compare-and-swap baseline of BOTH files under the mirror mutex first. A
     * stale baseline yields [RefileCommitOutcome.Rejected] with a
     * [com.example.andromacs.core.io.save.SavePreflight.Conflict] reason and
     * writes nothing (S-016 §8: the preview is marked stale, re-plan).
     */
    suspend fun refileEmacs(request: EmacsRefileWriteRequest): RefileCommitOutcome
}