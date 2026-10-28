package com.example.andromacs.feature.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the folder selection flow of S-002 / T-011:
 *
 * 1. on start, read `folder_uri` from settings and validate that the tree is
 *    still accessible ([FolderSetupState.Loaded]) or show the picker
 *    ([FolderSetupState.NoFolder]);
 * 2. when the SAF picker returns a uri, persist READ|WRITE permission, validate,
 *    store `folder_uri` and switch to [FolderSetupState.Loaded];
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
            val savedUri = readSavedFolderUri()
            _state.value = if (savedUri != null && isFolderAccessible(savedUri)) {
                FolderSetupState.Loaded(savedUri)
            } else {
                FolderSetupState.NoFolder()
            }
            // A stale uri is intentionally kept in settings: providers can be
            // temporarily unavailable (ejected SD card, unmounted volume) and
            // silently dropping the user's choice would be worse (OQ-011).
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
            _state.value = if (saveFolderUri(uri)) {
                FolderSetupState.Loaded(uri)
            } else {
                FolderSetupState.NoFolder(accessFailed = true)
            }
        }
    }

    private suspend fun readSavedFolderUri(): String? =
        try {
            settingsRepository.readFolderUri()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            null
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

    private suspend fun saveFolderUri(uri: String): Boolean =
        try {
            settingsRepository.writeFolderUri(uri)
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
