package com.example.andromacs

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.andromacs.app.AppContainer
import com.example.andromacs.feature.files.FolderSetupRoute
import com.example.andromacs.feature.files.FolderSetupViewModel
import com.example.andromacs.ui.theme.AndromacsTheme

/**
 * Single activity (docs/10-ui-flows.md). M1 shows the folder picker and the
 * `.org` file list.
 *
 * The ViewModel is activity-scoped so [onResume] can re-check folder access
 * (T-015) without adding a Compose lifecycle dependency. Files and settings
 * are never deleted when the grant is revoked; the UI switches to
 * "folder unavailable".
 */
class MainActivity : ComponentActivity() {

    private val container: AppContainer get() = (application as AndromacsApplication).container

    private val filesViewModel: FolderSetupViewModel by lazy {
        ViewModelProvider(
            this,
            FolderSetupViewModel.factory(
                settingsRepository = container.folderSettingsRepository,
                folderAccess = container.folderAccess,
                folderScanner = container.folderScanner,
                folderSync = container.mirrorSyncEngine,
                mirrorStatusStore = container.mirrorStatusStore,
                mirrorScheduling = container.mirrorScheduling,
            ),
        )[FolderSetupViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AndromacsTheme {
                FolderSetupRoute(viewModel = filesViewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Cheap access re-check on returning to the app (S-002 US-19).
        // While the first scan is running the ViewModel ignores this call.
        filesViewModel.recheckAccess()
    }
}
