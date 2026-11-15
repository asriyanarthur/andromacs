package com.example.andromacs.core.mirror

import android.content.Context
import android.net.Uri
import com.example.andromacs.core.io.FolderScanner
import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.mirror.MirrorSyncEngine
import com.example.andromacs.core.io.mirror.MirrorSyncResult
import com.example.andromacs.core.io.mirror.MirrorSyncWarning
import com.example.andromacs.core.logging.AppLog
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Android wiring for the pure [MirrorSyncEngine] (S-003, T-018…T-020).
 *
 * Runs sync on [Dispatchers.IO], feeds SAF streams into the engine and supports
 * both a full `scan + sync` entry point (T-020 worker) and syncing an already
 * scanned file list (the ViewModel, T-019).
 *
 * A single [Mutex] serializes all syncs on this instance. The application
 * container exposes one shared instance to the ViewModel and the
 * [MirrorSyncWorker], so foreground and background syncs never write the mirror
 * concurrently (unique WorkManager names prevent duplicate workers on top).
 *
 * **Not verified:** no Android SDK/emulator in the current environment; the
 * pure engine/storage are covered by JVM tests.
 */
class SafMirrorSyncEngine(
    private val context: Context,
    private val folderScanner: FolderScanner,
    private val mirrorStore: MirrorStore,
    private val syncMutex: Mutex = Mutex(),
    private val onSynced: suspend (rootId: String) -> Unit = {},
) : FolderSync {

    override suspend fun sync(
        folderUri: String,
        rootId: String,
        files: List<OrgFileSummary>,
        scanComplete: Boolean,
    ): MirrorSyncResult {
        val result = syncMutex.withLock {
            AppLog.measureSuspend(PERF_MIRROR_SYNC) {
                withContext(Dispatchers.IO) {
                    syncLocked(folderUri, rootId, files, scanComplete)
                }
            }
        }
        // S-035 FR-C (T-193): the notification runs **outside** the mirror
        // mutex, so the git history hook never lengthens the sync critical
        // section (ADR-0022 §5).
        notifySynced(rootId)
        return result
    }

    /**
     * Convenience for background work: scans the folder, then syncs and merges
     * scan warnings into the result. The whole operation shares the same mutex,
     * so it cannot overlap a foreground sync.
     */
    suspend fun sync(
        folderUri: String,
        rootId: String,
    ): MirrorSyncResult {
        val result = syncMutex.withLock {
            AppLog.measureSuspend(PERF_MIRROR_SYNC) {
                withContext(Dispatchers.IO) {
                    val scan = folderScanner.scan(folderUri, rootId)
                    val synced = syncLocked(
                        folderUri = folderUri,
                        rootId = rootId,
                        files = scan.files,
                        scanComplete = scan.warnings.isEmpty(),
                    )
                    synced.copy(
                        warnings = scan.warnings.map { warning ->
                            MirrorSyncWarning(warning.relativePath, warning.reason)
                        } + synced.warnings,
                    )
                }
            }
        }
        notifySynced(rootId)
        return result
    }

    /**
     * Engine notification is best-effort (T-049): a failure here must never
     * turn a successful mirror sync into a failed one.
     */
    private suspend fun notifySynced(rootId: String) {
        try {
            onSynced(rootId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // The next sync/retry reconciles missing revisions.
        }
    }

    private suspend fun syncLocked(
        folderUri: String,
        rootId: String,
        files: List<OrgFileSummary>,
        scanComplete: Boolean,
    ): MirrorSyncResult {
        val cancellationContext = currentCoroutineContext()
        val stateStore = FileStateStore(mirrorStore, rootId)
        val contentSource = SafMirrorContentSource(context, Uri.parse(folderUri))

        return MirrorSyncEngine(
            rootId = rootId,
            mirrorStore = mirrorStore,
            stateStore = stateStore,
            contentSource = contentSource,
        ).sync(
            current = files,
            scanComplete = scanComplete,
            checkCancelled = { cancellationContext.ensureActive() },
        )
    }

    private companion object {
        const val PERF_MIRROR_SYNC = "perf.mirror.sync"
    }
}
