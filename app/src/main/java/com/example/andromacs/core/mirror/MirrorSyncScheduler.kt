package com.example.andromacs.core.mirror

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * WorkManager scheduling for the mirror sync (S-003 FR-9, T-020).
 *
 * - periodic unique work (default every 6 h — WorkManager's minimum is 15 min);
 * - one-off unique work for a manual sync (`REPLACE`: last request wins);
 * - exponential backoff on `Result.retry()`;
 * - disabling `mirror_enabled` or clearing the folder cancels both.
 *
 * Actual syncs are also serialized by `SafMirrorSyncEngine`'s mutex, so a
 * manual/foreground sync and the worker cannot write the mirror concurrently.
 *
 * **Not verified:** WorkManager behaviour is not exercised in the no-SDK
 * environment; the pure decision policy is JVM-tested.
 */
class MirrorSyncScheduler(
    context: Context,
) : MirrorScheduling {

    private val appContext = context.applicationContext
    private val workManager: WorkManager
        get() = WorkManager.getInstance(appContext)

    override fun onFolderSelected() {
        schedulePeriodic()
    }

    override fun onFolderCleared() {
        cancelAll()
    }

    override fun onMirrorEnabledChanged(enabled: Boolean) {
        if (enabled) {
            schedulePeriodic()
        } else {
            cancelAll()
        }
    }

    override fun enqueueManualSync() {
        workManager.enqueueUniqueWork(
            MANUAL_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            manualRequest(),
        )
    }

    fun schedulePeriodic() {
        workManager.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            // UPDATE keeps the unique work while refreshing the interval/backoff.
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest(),
        )
    }

    fun cancelAll() {
        workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
        workManager.cancelUniqueWork(MANUAL_WORK_NAME)
    }

    private fun manualRequest(): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<MirrorSyncWorker>()
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                BACKOFF_SECONDS,
                TimeUnit.SECONDS,
            )
            .build()

    private fun periodicRequest(): PeriodicWorkRequest =
        PeriodicWorkRequestBuilder<MirrorSyncWorker>(
            PERIODIC_INTERVAL_HOURS,
            TimeUnit.HOURS,
        )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                BACKOFF_SECONDS,
                TimeUnit.SECONDS,
            )
            .build()

    companion object {
        const val PERIODIC_WORK_NAME = "andromacs-mirror-sync-periodic"
        const val MANUAL_WORK_NAME = "andromacs-mirror-sync-manual"

        /** Default background interval; WorkManager's hard minimum is 15 minutes. */
        const val PERIODIC_INTERVAL_HOURS = 6L

        /** Initial exponential backoff for IO/provider retries (WorkManager min 10 s). */
        const val BACKOFF_SECONDS = 30L
    }
}
