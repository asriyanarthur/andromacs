package com.example.andromacs.core.mirror

/**
 * Background-sync control used by the ViewModel (T-020).
 *
 * Implemented by [MirrorSyncScheduler] with WorkManager; tests use a fake.
 * Keeping this interface in `core.mirror` avoids leaking `androidx.work` into
 * the ViewModel.
 */
interface MirrorScheduling {

    /** A folder was selected successfully: ensure periodic work is scheduled. */
    fun onFolderSelected()

    /** The folder selection is gone: cancel background work. */
    fun onFolderCleared()

    /** The `mirror_enabled` switch changed. */
    fun onMirrorEnabledChanged(enabled: Boolean)

    /** Ask for one immediate background sync (unique work). */
    fun enqueueManualSync()
}
