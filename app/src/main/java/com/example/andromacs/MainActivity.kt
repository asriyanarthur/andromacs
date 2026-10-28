package com.example.andromacs

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.andromacs.app.AppContainer
import com.example.andromacs.feature.files.FolderSetupRoute
import com.example.andromacs.ui.theme.AndromacsTheme

/**
 * Single activity (docs/10-ui-flows.md). M1 replaces the M0 bootstrap screen
 * with the folder setup flow: no folder → picker, saved folder → placeholder
 * until the file list (T-014) arrives.
 */
class MainActivity : ComponentActivity() {

    private val container: AppContainer by lazy { AppContainer(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AndromacsTheme {
                FolderSetupRoute(
                    settingsRepository = container.folderSettingsRepository,
                    folderAccess = container.folderAccess,
                    folderScanner = container.folderScanner,
                )
            }
        }
    }
}
