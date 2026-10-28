package com.example.andromacs.feature.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the folder selection flow of S-002 / T-011 / T-012:
 *
 * 1. on start, read the folder snapshot (`folder_uri`, `folder_root_id`) and
 *    validate that the tree is still accessible ([FolderSetupState.Loaded]) or
 *    show the picker ([FolderSetupState.NoFolder]);
 * 2. when the SAF picker returns a uri, persist READ|WRITE permission, derive
 *    the stable tree id, validate, store uri + root id + reset `last_scan_at`
 *    and switch to [FolderSetupState.Loaded];
 * 3. a cancelled picker (`null` uri) changes nothing.
 *
 * Android-specific work (DataStore, content resolver) is behind interfaces, so
 * this class is unit-testable on the JVM with fakes.
 */
class FolderSetupViewModel(
    private val settingsRepository: FolderSettingsRepository,
    private val folderAccess: FolderAccess,
) : ViewModel() {

    private val _state = MutableStateFlow<FolderSetupState>(FolderSetupState.Loading)

    val state: StateFlow<FolderSetupState> = _state.asStateFlow()

    init {
        restoreSavedFolder()
    }

    /** Re-reads and re-validates the saved folder (also used by "choose again"). */
    fun restoreSavedFolder() {
        viewModelScope.launch {
            _state.value = FolderSetupState.Loading
            val settings = readFolderSettings()
            val savedUri = settings.folderUri
            _state.value = if (savedUri != null && isFolderAccessible(savedUri)) {
                FolderSetupState.Loaded(
                    folderUri = savedUri,
                    rootId = settings.folderRootId,
                )
            } else {
                FolderSetupState.NoFolder()
            }
            // Nothing is written on failure: a stale uri, root id and scan
            // timestamp are intentionally kept. Providers can be temporarily
            // unavailable and silently dropping the user's choice would be
            // worse (OQ-011). A missing root id is also not repaired here; the
            // folder is identified by uri until the user picks again (T-012).
        }
    }

    /**
     * Result of [androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree].
     * `null` means the user cancelled the system dialog — the state is untouched.
     */
    fun onFolderPicked(uri: String?) {
        if (uri == null) return

        viewModelScope.launch {
            _state.value = FolderSetupState.Loading
            val granted = persistFolderPermission(uri) && isFolderAccessible(uri)
            if (!granted) {
                _state.value = FolderSetupState.NoFolder(accessFailed = true)
                return@launch
            }
            // A provider may reject DocumentsContract for a tree uri; then the
            // root id stays null and the folder is selected by uri only.
            val rootId = resolveRootId(uri)
            _state.value = if (saveFolder(uri, rootId)) {
                FolderSetupState.Loaded(folderUri = uri, rootId = rootId)
            } else {
                FolderSetupState.NoFolder(accessFailed = true)
            }
        }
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
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(FolderSetupViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return FolderSetupViewModel(settingsRepository, folderAccess) as T
            }
        }
    }
}
