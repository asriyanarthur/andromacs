package com.example.andromacs.core.io.save

import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.TrackedFile

/**
 * Pure conflict matrix for saving (S-005 FR-3, T-030).
 *
 * The decision only looks at the manifest entry and the current external
 * fingerprint. `SAVE_ERROR` is produced by the caller when reading either of
 * them throws (permission/provider/IO error); it is part of the matrix so the
 * UI has one exhaustive set of states.
 */
enum class SaveDecision {
    /** Manifest and external content agree; the write may proceed. */
    NO_CONFLICT,

    /** No manifest entry, or external content differs from the manifest. */
    CONFLICT,

    /** The external document no longer exists; never recreate it implicitly. */
    EXTERNAL_DELETED,

    /** Manifest or fingerprint could not be read. */
    SAVE_ERROR,
}

/**
 * Read-only result of [SavePipeline.preflight] (T-050 refile).
 *
 * A refile writes two files; both sides are preflighted before the first write,
 * so a conflict on either side means **nothing** is written.
 */
sealed interface SavePreflight {

    data object Ready : SavePreflight

    data class Conflict(val conflict: SaveConflict) : SavePreflight

    data class Error(val code: SaveErrorCode, val message: String?) : SavePreflight
}

/**
 * Decides the save precondition (T-030).
 *
 * | manifest | external | decision |
 * |---|---|---|
 * | tracked | same content | [SaveDecision.NO_CONFLICT] |
 * | tracked | different content | [SaveDecision.CONFLICT] |
 * | missing | present | [SaveDecision.CONFLICT] (untracked) |
 * | any | missing | [SaveDecision.EXTERNAL_DELETED] |
 *
 * `EXTERNAL_DELETED` wins over "untracked": there is nothing to compare and
 * the file must not be resurrected under the same name.
 */
fun decideSave(
    tracked: TrackedFile?,
    externalFingerprint: FileFingerprint?,
): SaveDecision = when {
    externalFingerprint == null -> SaveDecision.EXTERNAL_DELETED
    tracked == null -> SaveDecision.CONFLICT
    !tracked.fingerprint.sameContent(externalFingerprint) -> SaveDecision.CONFLICT
    else -> SaveDecision.NO_CONFLICT
}
