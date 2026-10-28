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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Android wiring for the pure [MirrorSyncEngine] (S-003, T-018/T-019).
 *
 * Runs sync on [Dispatchers.IO], feeds SAF streams into the engine and supports
 * both a full `scan + sync` entry point (T-020) and syncing an already
 * scanned file list (the ViewModel, T-019).
 *
 * **Not verified:** no Android SDK/emulator in the current environment; the
 * pure engine/storage are covered by JVM tests.
 */
class SafMirrorSyncEngine(
    private val context: Context,
    private val folderScanner: FolderScanner,
    private val mirrorStore: MirrorStore,
) : FolderSync {

    override suspend fun sync(
        folderUri: String,
        rootId: String,
        files: List<OrgFileSummary>,
        scanComplete: Boolean,
    ): MirrorSyncResult = withContext(Dispatchers.IO) {
        val cancellationContext = coroutineContext
        val stateStore = FileStateStore(mirrorStore, rootId)
        val contentSource = SafMirrorContentSource(context, Uri.parse(folderUri))

        MirrorSyncEngine(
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

    /**
     * Convenience for T-020: scans the folder, then syncs and merges scan
     * warnings into the result. The ViewModel uses the 4-arg overload because
     * it already has a scan result.
     */
    suspend fun sync(
        folderUri: String,
        rootId: String,
    ): MirrorSyncResult = withContext(Dispatchers.IO) {
        val scan = folderScanner.scan(folderUri, rootId)
        val result = sync(
            folderUri = folderUri,
            rootId = rootId,
            files = scan.files,
            scanComplete = scan.warnings.isEmpty(),
        )
        result.copy(
            warnings = scan.warnings.map { warning ->
                MirrorSyncWarning(warning.relativePath, warning.reason)
            } + result.warnings,
        )
    }
}
