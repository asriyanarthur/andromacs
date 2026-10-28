package com.example.andromacs.core.mirror

import android.content.Context
import android.net.Uri
import com.example.andromacs.core.io.FolderScanner
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.mirror.MirrorSyncEngine
import com.example.andromacs.core.io.mirror.MirrorSyncProgress
import com.example.andromacs.core.io.mirror.MirrorSyncResult
import com.example.andromacs.core.io.mirror.MirrorSyncWarning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Android wiring for the pure [MirrorSyncEngine] (S-003, T-018).
 *
 * Runs scan + sync on [Dispatchers.IO], feeds SAF streams into the engine and
 * maps scan warnings into the sync result. Scheduling/UI is T-020.
 *
 * **Not verified:** no Android SDK/emulator in the current environment; the
 * pure engine/storage are covered by JVM tests.
 */
class SafMirrorSyncEngine(
    private val context: Context,
    private val folderScanner: FolderScanner,
    private val mirrorStore: MirrorStore,
) {

    suspend fun sync(
        folderUri: String,
        rootId: String,
        onProgress: (MirrorSyncProgress) -> Unit = {},
    ): MirrorSyncResult = withContext(Dispatchers.IO) {
        val scan = folderScanner.scan(folderUri, rootId)
        val cancellationContext = coroutineContext
        val stateStore = FileStateStore(mirrorStore, rootId)
        val contentSource = SafMirrorContentSource(context, Uri.parse(folderUri))

        val result = MirrorSyncEngine(
            rootId = rootId,
            mirrorStore = mirrorStore,
            stateStore = stateStore,
            contentSource = contentSource,
        ).sync(
            current = scan.files,
            checkCancelled = { cancellationContext.ensureActive() },
            onProgress = onProgress,
        )

        result.copy(
            warnings = scan.warnings.map { warning ->
                MirrorSyncWarning(warning.relativePath, warning.reason)
            } + result.warnings,
        )
    }
}
