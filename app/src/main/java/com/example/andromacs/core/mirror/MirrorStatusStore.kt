package com.example.andromacs.core.mirror

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide latest mirror sync status (T-020).
 *
 * Shared by the foreground ViewModel and [MirrorSyncWorker] via the
 * application-level `AppContainer`. It is intentionally in memory: the status
 * is ephemeral UI information, and a new foreground scan/sync rebuilds it after
 * a process restart. WorkManager and the ViewModel serialize actual syncs via
 * `SafMirrorSyncEngine`'s mutex, so the latest published value is coherent.
 */
class MirrorStatusStore {

    private val _status = MutableStateFlow<MirrorStatus?>(null)

    val status: StateFlow<MirrorStatus?> = _status.asStateFlow()

    fun publish(status: MirrorStatus) {
        _status.value = status
    }

    fun clear() {
        _status.value = null
    }
}
