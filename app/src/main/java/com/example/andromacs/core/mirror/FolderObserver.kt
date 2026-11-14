package com.example.andromacs.core.mirror

import android.content.ContentResolver
import android.database.ContentObserver
import android.net.Uri
import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.io.FolderAccessCheck
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Registers/unregisters the folder [ContentObserver] with the platform.
 *
 * A seam for tests: the production implementation talks to [ContentResolver],
 * the tests record the calls instead of needing a real SAF provider.
 */
interface ContentObserverRegistrar {

    /** Starts delivering change notifications of [uri] and its descendants. */
    fun register(uri: Uri, observer: ContentObserver)

    /** Stops delivering notifications to [observer]. */
    fun unregister(observer: ContentObserver)
}

/** [ContentObserverRegistrar] over the application [ContentResolver] (S-027 FR-1). */
class ContentResolverObserverRegistrar(
    private val contentResolver: ContentResolver,
) : ContentObserverRegistrar {

    override fun register(uri: Uri, observer: ContentObserver) {
        // A tree uri: notifications of every document below the folder must
        // reach us, not only changes of the folder document itself.
        contentResolver.registerContentObserver(uri, true, observer)
    }

    override fun unregister(observer: ContentObserver) {
        contentResolver.unregisterContentObserver(observer)
    }
}

/**
 * ContentObserver on the selected SAF folder (S-027, T-148).
 *
 * S-027: an external edit of an `.org` file (desktop sync, another editor) is
 * picked up in seconds **while the app is open**, instead of waiting for the
 * next `onStart` reconciliation (T-128), the 6 h WorkManager pass or a manual
 * refresh. The observer is a pure accelerator: all polling paths stay exactly
 * as they are (S-027 FR-3), so a provider that never notifies degrades this to
 * a no-op (OQ-044).
 *
 * Lifecycle (FR-1/FR-5):
 * - [start] subscribes to [folderChanges] and registers the observer for the
 *   selected, accessible folder; it is idempotent (a rotation re-registers
 *   without duplicating the observer);
 * - [stop] cancels the subscription and the pending debounce, then unregisters;
 * - a changed/cleared/unavailable folder is unregistered immediately.
 *
 * Notifications are debounced by [debounceMillis]: a burst (copying 100 files)
 * produces one [onContentChanged] trigger and one `mirror.observer.changed`
 * journal event (FR-2/FR-4), not a sync per file.
 *
 * Journal (FR-4): `mirror.observer.registered`, `mirror.observer.unregistered`,
 * `mirror.observer.changed`. A `SecurityException` from the platform (revoked
 * grant, provider that refuses observers) is logged as
 * [EVENT_REGISTRATION_FAILED]/[EVENT_UNREGISTRATION_FAILED] and never crashes
 * the app: the polling paths cover the folder as before (FR-5).
 */
class FolderObserver(
    private val registrar: ContentObserverRegistrar,
    private val folderAccess: FolderAccess,
    private val folderChanges: Flow<String?>,
    private val scope: CoroutineScope,
    private val debounceMillis: Long = DEFAULT_DEBOUNCE_MS,
    private val journal: (String, EventKind) -> Unit = { name, kind -> AppLog.event(name, kind) },
) {

    private val lock = Any()

    /** Guards [observer]/[registeredUri]; also serializes register/unregister. */
    @Volatile
    private var started: Boolean = false

    private var watchJob: Job? = null

    private var debounceJob: Job? = null

    private var observer: ContentObserver? = null

    private var registeredUri: Uri? = null

    private var onFolderChanged: (() -> Unit)? = null

    /**
     * Starts observing the selected folder. [onFolderChanged] runs in [scope]
     * after the debounce window; it is the existing background sync path
     * (`FolderSetupViewModel.syncInBackground`, T-128).
     *
     * Idempotent: a second call (for example after an activity recreation)
     * only replaces the callback, it does not register a second observer.
     */
    fun start(onFolderChanged: () -> Unit) {
        synchronized(lock) {
            this.onFolderChanged = onFolderChanged
            if (started) return
            started = true
        }
        watchJob = scope.launch {
            folderChanges.collect { uri -> reconcile(uri) }
        }
    }

    /**
     * Stops observing: pending debounce is dropped and the platform observer is
     * released (S-027 FR-1/FR-5). Safe to call when nothing was registered.
     */
    fun stop() {
        synchronized(lock) {
            started = false
            onFolderChanged = null
        }
        watchJob?.cancel()
        watchJob = null
        debounceJob?.cancel()
        debounceJob = null
        synchronized(lock) { unregisterLocked() }
    }

    /**
     * Brings the registration in line with the current `folder_uri` (FR-5):
     * another folder → unregister the old one and register the new one, no
     * folder → unregister, inaccessible folder → unregister and log nothing
     * else (the UI already shows `FolderUnavailable`).
     */
    private suspend fun reconcile(folderUri: String?) {
        if (!started) return
        if (folderUri == null) {
            synchronized(lock) { unregisterLocked() }
            return
        }
        val uri = runCatching { Uri.parse(folderUri) }.getOrNull()
        if (uri == null) {
            synchronized(lock) { unregisterLocked() }
            return
        }
        if (synchronized(lock) { registeredUri == uri }) return

        val accessible = isAccessible(folderUri)
        synchronized(lock) {
            if (!started) return
            if (registeredUri == uri) return
            unregisterLocked()
            if (accessible) registerLocked(uri)
        }
    }

    /**
     * A provider notification. Every notification of the debounce window
     * restarts the timer ([debounceMillis]); only the last one produces the
     * sync trigger and the journal record.
     */
    private fun onContentChanged() {
        if (!started) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(debounceMillis)
            if (!started) return@launch
            val uri = synchronized(lock) { registeredUri } ?: return@launch
            // The folder can be revoked between onStart and the notification
            // (S-027 §8): do not schedule a sync for a dead folder.
            if (!isAccessible(uri.toString())) {
                synchronized(lock) { unregisterLocked() }
                return@launch
            }
            journal(EVENT_CHANGED, EventKind.LIFECYCLE)
            onFolderChanged?.invoke()
        }
    }

    private fun registerLocked(uri: Uri) {
        val newObserver = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) = onContentChanged()

            override fun onChange(selfChange: Boolean, changedUri: Uri?) = onContentChanged()
        }
        try {
            registrar.register(uri, newObserver)
        } catch (security: SecurityException) {
            // S-027 FR-5: work without the observer; the polling paths remain.
            journal(EVENT_REGISTRATION_FAILED, EventKind.ERROR)
            return
        }
        observer = newObserver
        registeredUri = uri
        journal(EVENT_REGISTERED, EventKind.LIFECYCLE)
    }

    private fun unregisterLocked() {
        val current = observer ?: return
        observer = null
        registeredUri = null
        try {
            registrar.unregister(current)
        } catch (security: SecurityException) {
            journal(EVENT_UNREGISTRATION_FAILED, EventKind.ERROR)
            return
        }
        journal(EVENT_UNREGISTERED, EventKind.LIFECYCLE)
    }

    private suspend fun isAccessible(folderUri: String): Boolean =
        try {
            folderAccess.checkAccess(folderUri) == FolderAccessCheck.Accessible
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }

    companion object {
        /** Debounce window (S-027 FR-2): one sync per burst, not per file. */
        const val DEFAULT_DEBOUNCE_MS: Long = 2_000L

        const val EVENT_REGISTERED = "mirror.observer.registered"
        const val EVENT_UNREGISTERED = "mirror.observer.unregistered"
        const val EVENT_CHANGED = "mirror.observer.changed"

        /** `SecurityException` while registering — warning, no observer. */
        const val EVENT_REGISTRATION_FAILED = "mirror.observer.registration_failed"

        /** `SecurityException` while releasing — warning, polling continues. */
        const val EVENT_UNREGISTRATION_FAILED = "mirror.observer.unregistration_failed"
    }
}
