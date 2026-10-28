package com.example.andromacs.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

/** Name of the DataStore file that holds andromacs settings. */
const val SETTINGS_DATASTORE_NAME = "settings"

/**
 * Single DataStore instance per process (the delegate enforces that). Create
 * this only from a stable [Context] (the application context).
 */
val Context.folderSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = SETTINGS_DATASTORE_NAME,
)

/**
 * DataStore Preferences implementation of [FolderSettingsRepository].
 *
 * Only `folder_uri` is stored here for now; `folder_root_id` and `last_scan_at`
 * from T-012 will be added when the scan (T-013) needs them.
 */
class DataStoreFolderSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) : FolderSettingsRepository {

    override suspend fun readFolderUri(): String? =
        dataStore.data.first()[FOLDER_URI]

    override suspend fun writeFolderUri(uri: String?) {
        dataStore.edit { preferences ->
            if (uri == null) {
                preferences.remove(FOLDER_URI)
            } else {
                preferences[FOLDER_URI] = uri
            }
        }
    }

    object Keys {
        const val FOLDER_URI_NAME = "folder_uri"

        val FOLDER_URI: Preferences.Key<String> = stringPreferencesKey(FOLDER_URI_NAME)
    }
}
