package com.example.andromacs.feature.capture

import com.example.andromacs.core.io.save.CaptureOutcome

/** CAS baseline of a capture target read from the mirror manifest (T-094). */
data class EmacsCaptureTarget(val revision: Long, val hash: String)

/**
 * Write boundary of the Emacs capture mode (T-094, ADR-0023, S-016 US-21).
 *
 * The engine only computes a proposal (`capture/render`); this boundary applies
 * it through the existing save pipeline (mirror mutex, revisions, recovery copy,
 * conflict detection). The engine never writes the file.
 */
interface EmacsCaptureWriter {

    /** Manifest revision/hash of [relativePath], or `null` when not tracked. */
    suspend fun targetState(relativePath: String): EmacsCaptureTarget?

    /**
     * Inserts [insert] at the 0-based [line] of [targetPath] through the save
     * pipeline, re-checking the compare-and-swap baseline
     * ([expectedRevision]/[expectedHash]) under the mirror mutex first. A stale
     * baseline yields [com.example.andromacs.core.io.save.SaveErrorCode.CONFLICT]
     * and writes nothing (S-016 §8: the preview is marked stale, re-render).
     */
    suspend fun captureEmacs(
        targetPath: String,
        insert: String,
        line: Int,
        expectedRevision: Long,
        expectedHash: String,
    ): CaptureOutcome
}
