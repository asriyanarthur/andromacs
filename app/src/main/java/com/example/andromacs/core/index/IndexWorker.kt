package com.example.andromacs.core.index

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerParameters
import com.example.andromacs.AndromacsApplication
import kotlin.coroutines.cancellation.CancellationException

/**
 * Background incremental index pass (S-006 FR-2, T-034).
 *
 * Triggered after a mirror sync or a successful save/capture via
 * [IndexScheduling.enqueue] (unique one-off work). Uses the shared mirror mutex
 * in [SafOrgIndexer]; per-file failures are reported in [IndexStatus] and do
 * not fail the worker. Setup/provider failures return `retry`.
 *
 * WorkManager is not exercised without an SDK; the indexer logic is JVM-tested.
 */
class IndexWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as AndromacsApplication).container
        return try {
            val result = container.orgIndexer.index()
            if (result.cancelled) {
                throw CancellationException("Indexing was cancelled")
            }
            Result.success()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            container.indexStatusStore.publish(
                IndexStatus(
                    running = false,
                    errorMessage = error.message ?: error.javaClass.simpleName,
                ),
            )
            Result.retry()
        }
    }
}
