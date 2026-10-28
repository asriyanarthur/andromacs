package com.example.andromacs.core.mirror

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerParameters
import com.example.andromacs.AndromacsApplication
import com.example.andromacs.app.AppContainer
import com.example.andromacs.core.io.FolderAccessCheck
import com.example.andromacs.core.io.mirror.MirrorSyncDecision
import com.example.andromacs.core.io.mirror.MirrorSyncDecisionPolicy
import kotlin.coroutines.cancellation.CancellationException

/**
 * Background mirror sync (S-003 FR-9, T-020).
 *
 * - reads `folder_uri`/`folder_root_id`/`mirror_enabled` from settings;
 * - no folder or disabled → success without work;
 * - revoked/missing folder → failure (no pointless retries until the user
 *   reselects); transient provider/IO errors → retry with the scheduler's
 *   exponential backoff;
 * - publishes the result to the shared [MirrorStatusStore] for the UI;
 * - cancellation is rethrown, never reported as a sync failure.
 *
 * WorkManager cannot be exercised in the no-SDK environment; the decision
 * policy is JVM-tested in `:core:io`. This wrapper is **not verified on a
 * device**.
 */
class MirrorSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as AndromacsApplication).container

        val settings = try {
            container.folderSettingsRepository.readFolderSettings()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return publishError(container, error)
        }

        when (MirrorSyncDecisionPolicy.forSettings(settings.mirrorEnabled, settings.folderUri)) {
            MirrorSyncDecision.SkipDisabled,
            MirrorSyncDecision.SkipNoFolder,
            -> return Result.success()

            MirrorSyncDecision.Proceed,
            MirrorSyncDecision.Retry,
            MirrorSyncDecision.Failure,
            -> Unit
        }

        val folderUri = settings.folderUri ?: return Result.success()

        val access = try {
            container.folderAccess.checkAccess(folderUri)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return publishError(container, error)
        }

        if (access is FolderAccessCheck.Inaccessible) {
            container.mirrorStatusStore.publish(
                MirrorStatus(folderProblem = access.problem),
            )
            return MirrorSyncDecisionPolicy.forAccess(access.problem).toWorkerResult()
        }

        val rootId = settings.folderRootId
            ?.takeUnless { it.isBlank() }
            ?: try {
                container.folderAccess.treeDocumentId(folderUri)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                return publishError(container, error)
            }

        if (rootId.isNullOrBlank()) {
            container.mirrorStatusStore.publish(MirrorStatus(rootIdMissing = true))
            return Result.success()
        }

        return try {
            val result = container.mirrorSyncEngine.sync(folderUri, rootId)
            container.mirrorStatusStore.publish(result.toMirrorStatus())
            // Indexing is a separate unique work so a slow index pass never
            // delays the sync result/UI.
            container.indexScheduling.enqueue()
            Result.success()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            publishError(container, error)
        }
    }

    private fun publishError(container: AppContainer, error: Exception): Result {
        val decision = MirrorSyncDecisionPolicy.forError(error)
            ?: throw error // CancellationException is handled before this point.
        container.mirrorStatusStore.publish(
            MirrorStatus(
                errorMessage = error.message ?: error.javaClass.simpleName,
            ),
        )
        return decision.toWorkerResult()
    }
}

private fun MirrorSyncDecision.toWorkerResult(): Result = when (this) {
    MirrorSyncDecision.Retry -> Result.retry()
    MirrorSyncDecision.Failure -> Result.failure()
    MirrorSyncDecision.Proceed,
    MirrorSyncDecision.SkipDisabled,
    MirrorSyncDecision.SkipNoFolder,
    -> Result.success()
}
