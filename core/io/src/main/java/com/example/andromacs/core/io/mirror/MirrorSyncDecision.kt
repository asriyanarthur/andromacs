package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.FolderAccessProblem
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * What a background mirror sync should do next (T-020).
 *
 * Pure and Android-free so the worker's retry/failure policy is JVM-tested;
 * the WorkManager wrapper only maps this to `Result`.
 */
sealed interface MirrorSyncDecision {

    /** Run the sync. */
    data object Proceed : MirrorSyncDecision

    /** Background sync is disabled by the user — success without work. */
    data object SkipDisabled : MirrorSyncDecision

    /** No folder is selected yet — success without work. */
    data object SkipNoFolder : MirrorSyncDecision

    /** Transient provider/IO failure — retry with exponential backoff. */
    data object Retry : MirrorSyncDecision

    /**
     * Permanent failure (revoked permission, missing folder, programming
     * error). No retry: the user must reselect the folder or fix the app;
     * retrying would loop until the next periodic run.
     */
    data object Failure : MirrorSyncDecision
}

object MirrorSyncDecisionPolicy {

    fun forSettings(mirrorEnabled: Boolean, folderUri: String?): MirrorSyncDecision = when {
        !mirrorEnabled -> MirrorSyncDecision.SkipDisabled
        folderUri.isNullOrBlank() -> MirrorSyncDecision.SkipNoFolder
        else -> MirrorSyncDecision.Proceed
    }

    fun forAccess(problem: FolderAccessProblem): MirrorSyncDecision = when (problem) {
        // The user must grant access again / reconnect the volume.
        FolderAccessProblem.PERMISSION_DENIED,
        FolderAccessProblem.FOLDER_MISSING,
        -> MirrorSyncDecision.Failure

        // Provider hiccup: a retry with backoff can help.
        FolderAccessProblem.PROVIDER_ERROR -> MirrorSyncDecision.Retry
    }

    /**
     * @return the decision, or `null` when [error] is a
     *   [CancellationException] that must be rethrown (WorkManager cancellation
     *   is not a sync failure).
     */
    fun forError(error: Throwable): MirrorSyncDecision? = when (error) {
        is CancellationException -> null
        is SecurityException -> MirrorSyncDecision.Failure
        is FileNotFoundException -> MirrorSyncDecision.Failure
        is IllegalArgumentException -> MirrorSyncDecision.Failure
        is IOException -> MirrorSyncDecision.Retry
        else -> MirrorSyncDecision.Failure
    }
}
