package com.example.andromacs.app

import android.content.Context
import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.io.FolderScanner
import com.example.andromacs.core.io.SafFolderAccess
import com.example.andromacs.core.io.SafFolderScanner
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.mirror.AndroidMirrorStore
import com.example.andromacs.core.mirror.SafMirrorSyncEngine
import com.example.andromacs.core.settings.DataStoreFolderSettingsRepository
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.core.settings.folderSettingsDataStore

/**
 * Manual dependency container (OQ-009: no DI framework yet).
 *
 * Created by [com.example.andromacs.MainActivity] from the application context;
 * everything here is cheap, so a lazy activity-scoped container is enough.
 */
class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    val folderSettingsRepository: FolderSettingsRepository =
        DataStoreFolderSettingsRepository(appContext.folderSettingsDataStore)

    val folderAccess: FolderAccess = SafFolderAccess(appContext)

    val folderScanner: FolderScanner = SafFolderScanner(appContext)

    /** Private mirror under `filesDir/mirror` (S-003); created on first use from T-017. */
    val mirrorStore: MirrorStore by lazy { AndroidMirrorStore.create(appContext) }

    /** SAF → mirror sync wiring (T-018); scheduling/UI is T-020. */
    val mirrorSyncEngine: SafMirrorSyncEngine by lazy {
        SafMirrorSyncEngine(
            context = appContext,
            folderScanner = folderScanner,
            mirrorStore = mirrorStore,
        )
    }
}
