package com.example.andromacs.core.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Unit tests for [DataStoreFolderSettingsRepository] against a real DataStore
 * backed by a temporary file (no Robolectric, no Android context).
 *
 * ⚠️ These tests live in `:app`, so they execute only when an Android SDK is
 * available (`./gradlew :app:testDebugUnitTest`). They were **not** run in the
 * current no-SDK environment — see docs/STATE.md.
 */
class DataStoreFolderSettingsRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    private lateinit var repository: FolderSettingsRepository

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(temporaryFolder.root, "settings.preferences_pb") },
        )
        repository = DataStoreFolderSettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `missing keys read as defaults`() = runTest {
        assertEquals(FolderSettings(), repository.readFolderSettings())
    }

    @Test
    fun `folder uri and root id round-trip`() = runTest {
        repository.saveFolder(TREE_URI, ROOT_ID)

        assertEquals(
            FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID, lastScanAt = null),
            repository.readFolderSettings(),
        )
    }

    @Test
    fun `null root id is stored as null and the folder stays selected`() = runTest {
        repository.saveFolder(TREE_URI, rootId = null)

        val settings = repository.readFolderSettings()

        assertEquals(TREE_URI, settings.folderUri)
        assertNull(settings.folderRootId)
        assertTrue(settings.hasFolder)
    }

    @Test
    fun `last scan time round-trips`() = runTest {
        repository.saveFolder(TREE_URI, ROOT_ID)
        repository.writeLastScanAt(SCAN_AT)

        assertEquals(SCAN_AT, repository.readFolderSettings().lastScanAt)
    }

    @Test
    fun `selecting a folder resets the previous scan time`() = runTest {
        repository.saveFolder(OLD_TREE_URI, OLD_ROOT_ID)
        repository.writeLastScanAt(SCAN_AT)

        repository.saveFolder(TREE_URI, ROOT_ID)

        val settings = repository.readFolderSettings()
        assertEquals(TREE_URI, settings.folderUri)
        assertEquals(ROOT_ID, settings.folderRootId)
        assertNull(settings.lastScanAt)
    }

    @Test
    fun `mirror enabled defaults to true and round-trips`() = runTest {
        assertTrue(repository.readFolderSettings().mirrorEnabled)

        repository.writeMirrorEnabled(false)
        assertFalse(repository.readFolderSettings().mirrorEnabled)

        repository.writeMirrorEnabled(true)
        assertTrue(repository.readFolderSettings().mirrorEnabled)
    }

    @Test
    fun `emacs engine flag defaults to false and round-trips`() = runTest {
        val defaults = repository.readFolderSettings()
        assertFalse(defaults.emacsEngineEnabled)
        assertNull(defaults.emacsEngineCommand)

        repository.writeEmacsEngineEnabled(true)
        repository.writeEmacsEngineCommand("/data/local/bin/emacs")
        val enabled = repository.readFolderSettings()
        assertTrue(enabled.emacsEngineEnabled)
        assertEquals("/data/local/bin/emacs", enabled.emacsEngineCommand)

        repository.writeEmacsEngineEnabled(false)
        repository.writeEmacsEngineCommand(null)
        val cleared = repository.readFolderSettings()
        assertFalse(cleared.emacsEngineEnabled)
        assertNull(cleared.emacsEngineCommand)
    }

    @Test
    fun `todo keywords default to none and round-trip`() = runTest {
        assertNull(repository.readFolderSettings().todoKeywords)

        repository.writeTodoKeywords("TODO NEXT | DONE CANCELLED")
        assertEquals(
            "TODO NEXT | DONE CANCELLED",
            repository.readFolderSettings().todoKeywords,
        )

        // An empty value restores the built-in set: the key is removed.
        repository.writeTodoKeywords("  ")
        assertNull(repository.readFolderSettings().todoKeywords)
    }

    @Test
    fun `tags exclude from inheritance defaults to none and keeps an empty string`() = runTest {
        assertNull(repository.readFolderSettings().tagsExcludeFromInheritance)

        repository.writeTagsExcludeFromInheritance("ARCHIVE project")
        assertEquals(
            "ARCHIVE project",
            repository.readFolderSettings().tagsExcludeFromInheritance,
        )

        // S-054 FR-2: an empty string is a MEANINGFUL value (empty list) —
        // unlike todo_keywords it must NOT be dropped.
        repository.writeTagsExcludeFromInheritance("")
        assertEquals("", repository.readFolderSettings().tagsExcludeFromInheritance)
        assertEquals(
            "",
            dataStore.data.first()[
                DataStoreFolderSettingsRepository.Keys.TAGS_EXCLUDE_FROM_INHERITANCE
            ],
        )

        // null removes the key (the Org default ARCHIVE applies again).
        repository.writeTagsExcludeFromInheritance(null)
        assertNull(repository.readFolderSettings().tagsExcludeFromInheritance)
        assertNull(
            dataStore.data.first()[
                DataStoreFolderSettingsRepository.Keys.TAGS_EXCLUDE_FROM_INHERITANCE
            ],
        )
    }

    @Test
    fun `git history flag defaults to true and round-trips`() = runTest {
        assertTrue(repository.readFolderSettings().gitHistoryEnabled)

        repository.writeGitHistoryEnabled(false)
        assertFalse(repository.readFolderSettings().gitHistoryEnabled)

        repository.writeGitHistoryEnabled(true)
        assertTrue(repository.readFolderSettings().gitHistoryEnabled)
    }

    @Test
    fun `font size defaults to M and round-trips every size`() = runTest {
        assertEquals(FontSize.M, repository.readFolderSettings().fontSize)

        // Every non-default size persists under its storage name (AC-2).
        listOf(FontSize.XS, FontSize.S, FontSize.L).forEach { size ->
            repository.writeFontSize(size)
            assertEquals(size, repository.readFolderSettings().fontSize)
        }

        // M restores the default: the key is removed (like todo_keywords).
        repository.writeFontSize(FontSize.M)
        assertEquals(FontSize.M, repository.readFolderSettings().fontSize)
        assertNull(
            dataStore.data.first()[DataStoreFolderSettingsRepository.Keys.FONT_SIZE],
        )
    }

    @Test
    fun `an unknown stored font size falls back to M`() = runTest {
        dataStore.edit { preferences ->
            preferences[DataStoreFolderSettingsRepository.Keys.FONT_SIZE] = "xxl"
        }

        assertEquals(FontSize.M, repository.readFolderSettings().fontSize)
    }

    @Test
    fun `block cursor defaults to on and round-trips`() = runTest {
        // S-047 FR-5 (T-269): отсутствующий ключ = ON (дефолт спеки).
        assertTrue(repository.readFolderSettings().emacsBlockCursor)

        repository.writeEmacsBlockCursor(false)
        assertFalse(repository.readFolderSettings().emacsBlockCursor)

        // ON восстанавливает дефолт: ключ удаляется (паттерн font_size).
        repository.writeEmacsBlockCursor(true)
        assertTrue(repository.readFolderSettings().emacsBlockCursor)
        assertNull(
            dataStore.data.first()[DataStoreFolderSettingsRepository.Keys.EMACS_BLOCK_CURSOR],
        )
    }

    @Test
    fun `truncate lines defaults to wrap and round-trips`() = runTest {
        // S-048 FR-3 (T-279): отсутствующий ключ = false (перенос, вид 1:1).
        assertFalse(repository.readFolderSettings().truncateLines)

        repository.writeTruncateLines(true)
        assertTrue(repository.readFolderSettings().truncateLines)

        // false восстанавливает дефолт: ключ удаляется (паттерн font_size).
        repository.writeTruncateLines(false)
        assertFalse(repository.readFolderSettings().truncateLines)
        assertNull(
            dataStore.data.first()[DataStoreFolderSettingsRepository.Keys.TRUNCATE_LINES],
        )
    }

    private companion object {
        const val TREE_URI = "content://com.android.externalstorage.documents/tree/primary%3AOrg"
        const val OLD_TREE_URI = "content://com.android.externalstorage.documents/tree/primary%3AOld"
        const val ROOT_ID = "primary:Org"
        const val OLD_ROOT_ID = "primary:Old"
        const val SCAN_AT = 1_700_000_000_000L
    }
}
