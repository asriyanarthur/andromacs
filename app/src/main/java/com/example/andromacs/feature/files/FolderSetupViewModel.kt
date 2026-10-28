package com.example.andromacs.feature.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.io.FolderScanner
import com.example.andromacs.core.io.OrgFileSorting
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the folder + file list flow of S-002 (T-011…T-014):
 *
 * 1. on start, read `folder_uri`/`folder_root_id`, validate access and scan;
 * 2. when the SAF picker returns a uri, persist READ|WRITE permission, derive
 *    the tree id, store the selection and scan;
 * 3. [refresh] re-scans the current folder (manual "Обновить");
 * 4. a cancelled picker (`null` uri) changes nothing.
 *
 * The file list lives here too: there is one screen and one lifecycle, and a
 * separate `FilesViewModel` would duplicate the scan/folder state until
 * navigation to outline/editor exists (M3). See T-014.
 *
 * Android-specific work (DataStore, ContentResolver) is behind interfaces, so
 * this class is unit-testable on the JVM with fakes.
 */
class FolderSetupViewModel(
    private val settingsRepository: FolderSettingsRepository,
    private val folderAccess: FolderAccess,
    private val folderScanner: FolderScanner,
    private val now: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val _state = MutableStateFlow<FolderSetupState>(FolderSetupState.Loading())

    val state: StateFlow<FolderSetupState> = _state.asStateFlow()

    /** Only one restore/pick/scan chain may run at a time. */
    private var stateJob: Job? = null

    /**
     * Guards progress callbacks from a superseded scan: the scanner may invoke
     * them from an IO thread after a newer scan has started.
     */
    @Volatile
    private var scanToken: Int = 0

    init {
        restoreSavedFolder()
    }

    /** Re-reads the saved folder, validates it and scans it. */
    fun restoreSavedFolder() {
        launchStateWork {
            _state.value = FolderSetupState.Loading()
            val settings = readFolderSettings()
            val savedUri = settings.folderUri
            if (savedUri == null || !isFolderAccessible(savedUri)) {
                _state.value = FolderSetupState.NoFolder()
                return@launchStateWork
            }
            // Nothing is written on failure: an inaccessible uri, its root id
            // and last scan time are intentionally kept (OQ-011).
            scanFolder(savedUri, settings.folderRootId)
        }
    }

    /**
     * Result of [androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree].
     * `null` means the user cancelled the system dialog — the state is untouched.
     */
    fun onFolderPicked(uri: String?) {
        if (uri == null) return

        launchStateWork {
            _state.value = FolderSetupState.Loading()
            val granted = persistFolderPermission(uri) && isFolderAccessible(uri)
            if (!granted) {
                _state.value = FolderSetupState.NoFolder(accessFailed = true)
                return@launchStateWork
            }
            // A provider may reject DocumentsContract for a tree uri; then the
            // root id stays null and the folder is selected by uri only.
            val rootId = resolveRootId(uri)
            if (!saveFolder(uri, rootId)) {
                _state.value = FolderSetupState.NoFolder(accessFailed = true)
                return@launchStateWork
            }
            scanFolder(uri, rootId)
        }
    }

    /**
     * Manual "Обновить": re-scans the current folder. Without a selected
     * folder it falls back to restoring the saved selection.
     */
    fun refresh() {
        val currentFolder = when (val current = _state.value) {
            is FolderSetupState.Loaded -> current.folderUri to current.rootId
            is FolderSetupState.Error -> current.folderUri to current.rootId
            else -> null
        }
        if (currentFolder == null) {
            restoreSavedFolder()
            return
        }
        launchStateWork {
            _state.value = FolderSetupState.Loading()
            scanFolder(currentFolder.first, currentFolder.second)
        }
    }

    private suspend fun scanFolder(folderUri: String, rootId: String?) {
        val token = scanToken
        try {
            val result = folderScanner.scan(folderUri, rootId) { progress ->
                if (token == scanToken) {
                    _state.value = FolderSetupState.Loading(progress)
                }
            }
            val scannedAt = now()
            persistLastScanAt(scannedAt)
            _state.value = FolderSetupState.Loaded(
                folderUri = folderUri,
                rootId = rootId,
                files = OrgFileSorting.sorted(result.files),
                lastScanAtEpochMillis = scannedAt,
                warnings = result.warnings,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            _state.value = FolderSetupState.Error(
                folderUri = folderUri,
                rootId = rootId,
                message = error.message,
            )
        }
    }

    private suspend fun persistLastScanAt(epochMillis: Long) {
        try {
            settingsRepository.writeLastScanAt(epochMillis)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // The scan itself succeeded; a settings write failure must not
            // discard its result (the timestamp is informational).
        }
    }

    private fun launchStateWork(block: suspend () -> Unit) {
        stateJob?.cancel()
        // Invalidate progress from any superseded scan before the new one runs.
        scanToken++
        stateJob = viewModelScope.launch { block() }
    }

    private suspend fun readFolderSettings(): FolderSettings =
        try {
            settingsRepository.readFolderSettings()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            FolderSettings()
        }

    private suspend fun persistFolderPermission(uri: String): Boolean =
        try {
            folderAccess.persistPermission(uri)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            false
        }

    private suspend fun isFolderAccessible(uri: String): Boolean =
        try {
            folderAccess.isAccessible(uri)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            false
        }

    private suspend fun resolveRootId(uri: String): String? =
        try {
            folderAccess.treeDocumentId(uri)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            null
        }

    private suspend fun saveFolder(uri: String, rootId: String?): Boolean =
        try {
            settingsRepository.saveFolder(uri, rootId)
            true
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            false
        }

    companion object {
        /** Manual DI (OQ-009): build the ViewModel from an activity-level container. */
        fun factory(
            settingsRepository: FolderSettingsRepository,
            folderAccess: FolderAccess,
            folderScanner: FolderScanner,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(FolderSetupViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return FolderSetupViewModel(settingsRepository, folderAccess, folderScanner) as T
            }
        }
    }
}
