package com.example.andromacs.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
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
 * Keys: `folder_uri` (String), `folder_root_id` (String), `last_scan_at` (Long),
 * `mirror_enabled` (Boolean, default true).
 * See docs/06-data-model.md, "Настройки (DataStore Preferences)".
 */
class DataStoreFolderSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) : FolderSettingsRepository {

    override suspend fun readFolderSettings(): FolderSettings {
        val preferences = dataStore.data.first()
        return FolderSettings(
            folderUri = preferences[Keys.FOLDER_URI],
            folderRootId = preferences[Keys.FOLDER_ROOT_ID],
            lastScanAt = preferences[Keys.LAST_SCAN_AT],
            mirrorEnabled = preferences[Keys.MIRROR_ENABLED] ?: true,
        )
    }

    override suspend fun saveFolder(uri: String, rootId: String?) {
        dataStore.edit { preferences ->
            preferences[Keys.FOLDER_URI] = uri
            if (rootId == null) {
                preferences.remove(Keys.FOLDER_ROOT_ID)
            } else {
                preferences[Keys.FOLDER_ROOT_ID] = rootId
            }
            // A new selection has never been scanned; do not show a stale
            // timestamp from the previously selected folder (T-013/T-014).
            preferences.remove(Keys.LAST_SCAN_AT)
        }
    }

    override suspend fun writeLastScanAt(epochMillis: Long) {
        dataStore.edit { preferences ->
            preferences[Keys.LAST_SCAN_AT] = epochMillis
        }
    }

    override suspend fun writeMirrorEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.MIRROR_ENABLED] = enabled
        }
    }

    object Keys {
        const val FOLDER_URI_NAME = "folder_uri"
        const val FOLDER_ROOT_ID_NAME = "folder_root_id"
        const val LAST_SCAN_AT_NAME = "last_scan_at"
        const val MIRROR_ENABLED_NAME = "mirror_enabled"

        val FOLDER_URI: Preferences.Key<String> = stringPreferencesKey(FOLDER_URI_NAME)
        val FOLDER_ROOT_ID: Preferences.Key<String> = stringPreferencesKey(FOLDER_ROOT_ID_NAME)
        val LAST_SCAN_AT: Preferences.Key<Long> = longPreferencesKey(LAST_SCAN_AT_NAME)
        val MIRROR_ENABLED: Preferences.Key<Boolean> = booleanPreferencesKey(MIRROR_ENABLED_NAME)
    }
}
