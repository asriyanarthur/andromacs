package com.example.andromacs.core.index

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * WorkManager scheduling for the incremental index (T-034).
 *
 * A single unique one-off work: repeated triggers after sync/save replace the
 * pending request instead of queueing duplicates. The worker is also guarded by
 * the application's shared mirror mutex, so indexing cannot race a sync/save.
 *
 * Not verified on a device (no SDK); WorkManager decision logic remains thin.
 */
class IndexScheduler(context: Context) : IndexScheduling {

    private val appContext = context.applicationContext
    private val workManager: WorkManager
        get() = WorkManager.getInstance(appContext)

    override fun enqueue() {
        workManager.enqueueUniqueWork(
            INDEX_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request(),
        )
    }

    override fun cancel() {
        workManager.cancelUniqueWork(INDEX_WORK_NAME)
    }

    private fun request(): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<IndexWorker>()
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                BACKOFF_SECONDS,
                TimeUnit.SECONDS,
            )
            .build()

    companion object {
        const val INDEX_WORK_NAME = "andromacs-org-index"
        const val BACKOFF_SECONDS = 30L
    }
}
