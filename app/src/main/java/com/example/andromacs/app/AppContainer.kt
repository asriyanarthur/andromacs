package com.example.andromacs.app

import android.content.Context
import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.io.FolderScanner
import com.example.andromacs.core.io.SafFolderAccess
import com.example.andromacs.core.io.SafFolderScanner
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.mirror.AndroidMirrorStore
import com.example.andromacs.core.mirror.MirrorScheduling
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.mirror.MirrorSyncScheduler
import com.example.andromacs.core.mirror.SafMirrorSyncEngine
import com.example.andromacs.core.settings.DataStoreFolderSettingsRepository
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.core.settings.folderSettingsDataStore
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.MirrorEditorDocumentRepository
import com.example.andromacs.feature.outline.MirrorOutlineDocumentRepository
import com.example.andromacs.feature.outline.OutlineDocumentRepository

/**
 * Manual dependency container (OQ-009: no DI framework yet).
 *
 * Owned by [com.example.andromacs.AndromacsApplication], so the activity and
 * the WorkManager worker share the same engine, mutex and status flow (T-020).
 */
class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    val folderSettingsRepository: FolderSettingsRepository =
        DataStoreFolderSettingsRepository(appContext.folderSettingsDataStore)

    val folderAccess: FolderAccess = SafFolderAccess(appContext)

    val folderScanner: FolderScanner = SafFolderScanner(appContext)

    /** Private mirror under `filesDir/mirror` (S-003); created on first use from T-017. */
    val mirrorStore: MirrorStore by lazy { AndroidMirrorStore.create(appContext) }

    /** Shared foreground/background mirror sync status (T-020). */
    val mirrorStatusStore: MirrorStatusStore = MirrorStatusStore()

    /** SAF → mirror sync wiring; one instance serializes all syncs (T-018…T-020). */
    val mirrorSyncEngine: SafMirrorSyncEngine by lazy {
        SafMirrorSyncEngine(
            context = appContext,
            folderScanner = folderScanner,
            mirrorStore = mirrorStore,
        )
    }

    /** WorkManager scheduling for background sync (T-020). */
    val mirrorScheduling: MirrorScheduling by lazy { MirrorSyncScheduler(appContext) }

    /** Outline loading from the private mirror (T-025). */
    val outlineRepository: OutlineDocumentRepository by lazy {
        MirrorOutlineDocumentRepository(
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
        )
    }

    /** Editor loading from the private mirror (T-028). Save-back is T-029. */
    val editorRepository: EditorDocumentRepository by lazy {
        MirrorEditorDocumentRepository(
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
        )
    }
}
