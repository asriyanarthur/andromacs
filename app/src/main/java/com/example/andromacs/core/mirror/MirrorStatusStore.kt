package com.example.andromacs.core.mirror

import com.example.andromacs.core.common.StatusStore
import kotlinx.coroutines.flow.StateFlow

/**
 * Process-wide latest mirror sync status (T-020).
 *
 * Shared by the foreground ViewModel and [MirrorSyncWorker] via the
 * application-level `AppContainer`. It is intentionally in memory: the status
 * is ephemeral UI information, and a new foreground scan/sync rebuilds it after
 * a process restart. WorkManager and the ViewModel serialize actual syncs via
 * `SafMirrorSyncEngine`'s mutex, so the latest published value is coherent.
 *
 * The storage itself is the shared [StatusStore] (S-025 FR-1); [status] and
 * [publish]/[clear] keep the API the ViewModels subscribe to.
 */
class MirrorStatusStore : StatusStore<MirrorStatus?>(null) {

    val status: StateFlow<MirrorStatus?> get() = flow
}
