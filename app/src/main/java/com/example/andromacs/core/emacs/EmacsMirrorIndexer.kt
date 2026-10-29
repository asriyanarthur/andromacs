package com.example.andromacs.core.emacs

import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Android-side glue between the mirror manifest and [MirrorToEngineSync]
 * (T-049). It never sends file contents: only path/hash/revision reach the
 * engine (ADR-0006).
 *
 * Skips all work when `emacs_engine_enabled = false`, when no folder/root id is
 * configured, or when the manifest belongs to another root. Failures are
 * swallowed: notifying the engine must never turn a successful sync/save into
 * an error (the next reconciliation catches up).
 *
 * **Not verified:** no Android SDK/emulator; the pure reconciliation is
 * JVM-tested in `:core:emacs`.
 */
class EmacsMirrorIndexer(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    engine: () -> EmacsEngine,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    private val sync = MirrorToEngineSync(engine = engine)

    /** Called after a successful SAF→mirror sync of [rootId]. */
    suspend fun onMirrorSynced(rootId: String): MirrorEngineSyncOutcome? =
        withContext(ioDispatcher) {
            val settings = readSettings() ?: return@withContext null
            if (!settings.emacsEngineEnabled) return@withContext null
            if (settings.rootIdOrNull() != rootId) return@withContext null
            reconcile(rootId)
        }

    /** Called after a successful editor/capture save into the mirror. */
    suspend fun onFileSaved(rootId: String): MirrorEngineSyncOutcome? {
        // A full manifest diff is idempotent and also covers files the engine
        // has not seen yet; no per-file delta is tracked separately.
        return onMirrorSynced(rootId)
    }

    /**
     * Re-indexes whatever differs for the current folder (settings/retry).
     *
     * @return the reconciliation outcome, or `null` when the engine is disabled
     *   or no folder is configured (nothing was attempted)
     */
    suspend fun reconcileCurrent(): MirrorEngineSyncOutcome? = withContext(ioDispatcher) {
        val settings = readSettings() ?: return@withContext null
        if (!settings.emacsEngineEnabled) return@withContext null
        val rootId = settings.rootIdOrNull() ?: return@withContext null
        reconcile(rootId)
    }

    /**
     * `true` when every manifest revision is known to the engine. False on any
     * read problem: the engine must not answer agenda questions about a mirror
     * it has not seen.
     */
    suspend fun isAgendaFresh(): Boolean = withContext(ioDispatcher) {
        val settings = readSettings() ?: return@withContext false
        if (!settings.emacsEngineEnabled) return@withContext false
        val rootId = settings.rootIdOrNull() ?: return@withContext false
        sync.isFresh(FileStateStore(mirrorStore, rootId).load())
    }

    private suspend fun reconcile(rootId: String): MirrorEngineSyncOutcome? {
        return try {
            sync.reconcile(FileStateStore(mirrorStore, rootId).load())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Engine notification is best-effort; next sync/retry catches up.
            null
        }
    }

    private suspend fun readSettings(): FolderSettings? = try {
        settingsRepository.readFolderSettings()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
    }

    private fun FolderSettings.rootIdOrNull(): String? =
        folderRootId?.takeUnless { it.isBlank() }
}
