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
 * `mirror_enabled` (Boolean, default true), `emacs_engine_enabled` (Boolean,
 * default false, T-046), `emacs_engine_command` (String, T-046),
 * `todo_keywords` (String, S-021 FR-8 — the Emacs keyword set, absent = the
 * built-in one), `tags_exclude_from_inheritance` (String, S-054 FR-2/T-300 —
 * non-inherited tags; absent = the Org default `ARCHIVE`, an empty string is
 * kept and means "nothing is excluded"),
 * `git_history_enabled` (Boolean, default true, S-035 FR-D),
 * `font_size` (String, S-043 FR-1/T-251 — XS/S/M/L, absent = M),
 * `emacs_block_cursor` (Boolean, default true, S-047 FR-5/T-269 — absent = on),
 * `truncate_lines` (Boolean, default false, S-048 FR-3/T-279 — absent = wrap).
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
            emacsEngineEnabled = preferences[Keys.EMACS_ENGINE_ENABLED] ?: false,
            emacsEngineCommand = preferences[Keys.EMACS_ENGINE_COMMAND],
            todoKeywords = preferences[Keys.TODO_KEYWORDS],
            tagsExcludeFromInheritance = preferences[Keys.TAGS_EXCLUDE_FROM_INHERITANCE],
            gitHistoryEnabled = preferences[Keys.GIT_HISTORY_ENABLED] ?: true,
            fontSize = FontSize.fromStorageName(preferences[Keys.FONT_SIZE]),
            emacsBlockCursor = preferences[Keys.EMACS_BLOCK_CURSOR] ?: true,
            truncateLines = preferences[Keys.TRUNCATE_LINES] ?: false,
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

    override suspend fun writeEmacsEngineEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.EMACS_ENGINE_ENABLED] = enabled
        }
    }

    override suspend fun writeEmacsEngineCommand(command: String?) {
        dataStore.edit { preferences ->
            if (command.isNullOrBlank()) {
                preferences.remove(Keys.EMACS_ENGINE_COMMAND)
            } else {
                preferences[Keys.EMACS_ENGINE_COMMAND] = command
            }
        }
    }

    override suspend fun writeTodoKeywords(keywords: String?) {
        dataStore.edit { preferences ->
            if (keywords.isNullOrBlank()) {
                // The built-in set: no key at all (S-021 FR-8).
                preferences.remove(Keys.TODO_KEYWORDS)
            } else {
                preferences[Keys.TODO_KEYWORDS] = keywords
            }
        }
    }

    override suspend fun writeTagsExcludeFromInheritance(value: String?) {
        dataStore.edit { preferences ->
            // Unlike `todo_keywords`, a blank string is a MEANINGFUL value here
            // (S-054 FR-2): an empty exclusion list (Org nil) — store it as is.
            if (value == null) {
                preferences.remove(Keys.TAGS_EXCLUDE_FROM_INHERITANCE)
            } else {
                preferences[Keys.TAGS_EXCLUDE_FROM_INHERITANCE] = value
            }
        }
    }

    override suspend fun writeGitHistoryEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.GIT_HISTORY_ENABLED] = enabled
        }
    }

    override suspend fun writeFontSize(size: FontSize) {
        dataStore.edit { preferences ->
            if (size == FontSize.M) {
                // The default look: no key at all (like todo_keywords, S-021).
                preferences.remove(Keys.FONT_SIZE)
            } else {
                preferences[Keys.FONT_SIZE] = size.storageName
            }
        }
    }

    override suspend fun writeEmacsBlockCursor(enabled: Boolean) {
        dataStore.edit { preferences ->
            if (enabled) {
                // The default look: no key at all (S-047 FR-5, T-269).
                preferences.remove(Keys.EMACS_BLOCK_CURSOR)
            } else {
                preferences[Keys.EMACS_BLOCK_CURSOR] = false
            }
        }
    }

    override suspend fun writeTruncateLines(enabled: Boolean) {
        dataStore.edit { preferences ->
            if (enabled) {
                preferences[Keys.TRUNCATE_LINES] = true
            } else {
                // The default look (wrap): no key at all (S-048 FR-3, T-279).
                preferences.remove(Keys.TRUNCATE_LINES)
            }
        }
    }

    object Keys {
        const val FOLDER_URI_NAME = "folder_uri"
        const val FOLDER_ROOT_ID_NAME = "folder_root_id"
        const val LAST_SCAN_AT_NAME = "last_scan_at"
        const val MIRROR_ENABLED_NAME = "mirror_enabled"
        const val EMACS_ENGINE_ENABLED_NAME = "emacs_engine_enabled"
        const val EMACS_ENGINE_COMMAND_NAME = "emacs_engine_command"
        const val TODO_KEYWORDS_NAME = "todo_keywords"
        const val TAGS_EXCLUDE_FROM_INHERITANCE_NAME = "tags_exclude_from_inheritance"
        const val GIT_HISTORY_ENABLED_NAME = "git_history_enabled"
        const val FONT_SIZE_NAME = "font_size"
        const val EMACS_BLOCK_CURSOR_NAME = "emacs_block_cursor"
        const val TRUNCATE_LINES_NAME = "truncate_lines"

        val FOLDER_URI: Preferences.Key<String> = stringPreferencesKey(FOLDER_URI_NAME)
        val FOLDER_ROOT_ID: Preferences.Key<String> = stringPreferencesKey(FOLDER_ROOT_ID_NAME)
        val LAST_SCAN_AT: Preferences.Key<Long> = longPreferencesKey(LAST_SCAN_AT_NAME)
        val MIRROR_ENABLED: Preferences.Key<Boolean> = booleanPreferencesKey(MIRROR_ENABLED_NAME)
        val EMACS_ENGINE_ENABLED: Preferences.Key<Boolean> =
            booleanPreferencesKey(EMACS_ENGINE_ENABLED_NAME)
        val EMACS_ENGINE_COMMAND: Preferences.Key<String> =
            stringPreferencesKey(EMACS_ENGINE_COMMAND_NAME)
        val TODO_KEYWORDS: Preferences.Key<String> = stringPreferencesKey(TODO_KEYWORDS_NAME)
        val TAGS_EXCLUDE_FROM_INHERITANCE: Preferences.Key<String> =
            stringPreferencesKey(TAGS_EXCLUDE_FROM_INHERITANCE_NAME)
        val GIT_HISTORY_ENABLED: Preferences.Key<Boolean> =
            booleanPreferencesKey(GIT_HISTORY_ENABLED_NAME)
        val FONT_SIZE: Preferences.Key<String> = stringPreferencesKey(FONT_SIZE_NAME)
        val EMACS_BLOCK_CURSOR: Preferences.Key<Boolean> =
            booleanPreferencesKey(EMACS_BLOCK_CURSOR_NAME)
        val TRUNCATE_LINES: Preferences.Key<Boolean> =
            booleanPreferencesKey(TRUNCATE_LINES_NAME)
    }
}
