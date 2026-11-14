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
 * Triggered after a mirror sync via [IndexScheduling.enqueue] (unique one-off
 * work). The worker does not run the pass itself (S-025 FR-4): it delegates to
 * [IndexCoordinator], which serializes/coalesces the pass, takes the shared
 * mirror mutex and publishes [IndexStatus]. Per-file failures are reported in
 * the status and do not fail the worker; setup/provider failures return
 * `retry` (FR-7).
 *
 * WorkManager is not exercised without an SDK; the coordinator logic is
 * JVM-tested.
 */
class IndexWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as AndromacsApplication).container
        return when (
            val outcome = container.indexCoordinator.run(IndexInvalidateReason.WORKER)
        ) {
            is IndexPassOutcome.Success -> {
                if (outcome.report.result.cancelled) {
                    throw CancellationException("Indexing was cancelled")
                }
                Result.success()
            }

            is IndexPassOutcome.Failure -> Result.retry()
        }
    }
}
