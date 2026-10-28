package com.example.andromacs.core.settings

/**
 * Persisted user settings for the SAF folder selection (S-002 FR-3).
 *
 * The interface exists so that [com.example.andromacs.feature.files.FolderSetupViewModel]
 * can be tested on the JVM with an in-memory fake instead of DataStore
 * (see docs/13-testing-strategy.md).
 */
interface FolderSettingsRepository {

    /**
     * Returns the persisted tree uri (`folder_uri`) or `null` if the user has
     * not chosen a folder yet.
     */
    suspend fun readFolderUri(): String?

    /**
     * Persists [uri] as `folder_uri`. Passing `null` clears the stored value.
     */
    suspend fun writeFolderUri(uri: String?)
}
