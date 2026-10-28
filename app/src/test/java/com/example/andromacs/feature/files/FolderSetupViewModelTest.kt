package com.example.andromacs.feature.files

import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM unit tests for [FolderSetupViewModel] (S-002 TC-4, T-011/T-012).
 *
 * Android specifics (DataStore, ContentResolver) are replaced by in-memory
 * fakes, so these tests need no Android context and no emulator. They still
 * run through the `:app` unit-test task, which requires an Android SDK.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FolderSetupViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `starts in Loading state`() = runTest {
        val viewModel = FolderSetupViewModel(FakeFolderSettingsRepository(), FakeFolderAccess())

        assertEquals(FolderSetupState.Loading, viewModel.state.value)
        advanceUntilIdle()
    }

    @Test
    fun `no saved folder leads to NoFolder without writing settings`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val viewModel = FolderSetupViewModel(repository, FakeFolderAccess())

        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
        assertEquals(FolderSettings(), repository.settings)
    }

    @Test
    fun `saved accessible folder is restored with its root id`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID, lastScanAt = SCAN_AT),
        )
        val access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI))
        val viewModel = FolderSetupViewModel(repository, access)

        advanceUntilIdle()

        assertEquals(FolderSetupState.Loaded(TREE_URI, ROOT_ID), viewModel.state.value)
        // Restoring is read-only: no repair write, no tree id lookup.
        assertEquals(FolderSettings(TREE_URI, ROOT_ID, SCAN_AT), repository.settings)
        assertTrue(access.treeDocumentIdUris.isEmpty())
    }

    @Test
    fun `saved folder without root id is still Loaded`() = runTest {
        val repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI))
        val viewModel = FolderSetupViewModel(
            repository,
            FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
        )

        advanceUntilIdle()

        // Safe default (T-012): the folder is identified by uri only.
        assertEquals(FolderSetupState.Loaded(TREE_URI, rootId = null), viewModel.state.value)
        assertEquals(TREE_URI, repository.settings.folderUri)
        assertEquals(null, repository.settings.folderRootId)
    }

    @Test
    fun `saved inaccessible folder falls back to NoFolder and keeps stored settings`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID, lastScanAt = SCAN_AT),
        )
        val viewModel = FolderSetupViewModel(repository, FakeFolderAccess())

        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
        // OQ-011: uri, root id and scan time are not touched on failure.
        assertEquals(FolderSettings(TREE_URI, ROOT_ID, SCAN_AT), repository.settings)
    }

    @Test
    fun `cancelled picker keeps the current state and stores nothing`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val access = FakeFolderAccess()
        val viewModel = FolderSetupViewModel(repository, access)
        advanceUntilIdle()

        viewModel.onFolderPicked(null)
        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
        assertEquals(FolderSettings(), repository.settings)
        assertTrue(access.persistedUris.isEmpty())
        assertTrue(access.treeDocumentIdUris.isEmpty())
    }

    @Test
    fun `picked folder stores uri and root id and resets the scan time`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(folderUri = OLD_TREE_URI, folderRootId = OLD_ROOT_ID, lastScanAt = SCAN_AT),
        )
        val access = FakeFolderAccess(treeId = ROOT_ID)
        val viewModel = FolderSetupViewModel(repository, access)
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(listOf(TREE_URI), access.persistedUris)
        assertEquals(listOf(TREE_URI), access.treeDocumentIdUris)
        assertEquals(FolderSettings(TREE_URI, ROOT_ID, lastScanAt = null), repository.settings)
        assertEquals(FolderSetupState.Loaded(TREE_URI, ROOT_ID), viewModel.state.value)
    }

    @Test
    fun `picked folder without tree document id is Loaded with null root id`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val viewModel = FolderSetupViewModel(repository, FakeFolderAccess(treeId = null))
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(FolderSetupState.Loaded(TREE_URI, rootId = null), viewModel.state.value)
        assertEquals(TREE_URI, repository.settings.folderUri)
        assertEquals(null, repository.settings.folderRootId)
        assertTrue(repository.settings.hasFolder)
    }

    @Test
    fun `tree document id failure does not block folder selection`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val viewModel = FolderSetupViewModel(
            repository,
            FakeFolderAccess(failTreeDocumentId = true),
        )
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(FolderSetupState.Loaded(TREE_URI, rootId = null), viewModel.state.value)
        assertEquals(TREE_URI, repository.settings.folderUri)
        assertEquals(null, repository.settings.folderRootId)
    }

    @Test
    fun `refused persistable permission leads to NoFolder with failure flag`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val access = FakeFolderAccess(persistResult = false)
        val viewModel = FolderSetupViewModel(repository, access)
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(accessFailed = true), viewModel.state.value)
        assertEquals(FolderSettings(), repository.settings)
        assertTrue(access.treeDocumentIdUris.isEmpty())
    }

    @Test
    fun `folder that cannot be queried after the grant is not saved`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val viewModel = FolderSetupViewModel(
            repository,
            FakeFolderAccess(persistGrantsAccess = false),
        )
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(accessFailed = true), viewModel.state.value)
        assertEquals(FolderSettings(), repository.settings)
    }

    @Test
    fun `settings read failure does not crash and shows the picker`() = runTest {
        val viewModel = FolderSetupViewModel(
            FakeFolderSettingsRepository(failReads = true),
            FakeFolderAccess(),
        )

        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
    }

    @Test
    fun `settings write failure is reported as NoFolder with failure flag`() = runTest {
        val viewModel = FolderSetupViewModel(
            FakeFolderSettingsRepository(failWrites = true),
            FakeFolderAccess(treeId = ROOT_ID),
        )
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(accessFailed = true), viewModel.state.value)
    }

    private companion object {
        const val TREE_URI = "content://com.android.externalstorage.documents/tree/primary%3AOrg"
        const val OLD_TREE_URI = "content://com.android.externalstorage.documents/tree/primary%3AOld"
        const val ROOT_ID = "primary:Org"
        const val OLD_ROOT_ID = "primary:Old"
        const val SCAN_AT = 1_700_000_000_000L
    }
}

private class FakeFolderSettingsRepository(
    initialSettings: FolderSettings = FolderSettings(),
    private val failReads: Boolean = false,
    private val failWrites: Boolean = false,
) : FolderSettingsRepository {

    var settings: FolderSettings = initialSettings
        private set

    override suspend fun readFolderSettings(): FolderSettings {
        if (failReads) error("simulated DataStore read failure")
        return settings
    }

    override suspend fun saveFolder(uri: String, rootId: String?) {
        if (failWrites) error("simulated DataStore write failure")
        // Mirrors the repository contract: a new selection has not been scanned.
        settings = FolderSettings(folderUri = uri, folderRootId = rootId, lastScanAt = null)
    }

    override suspend fun writeLastScanAt(epochMillis: Long) {
        if (failWrites) error("simulated DataStore write failure")
        settings = settings.copy(lastScanAt = epochMillis)
    }
}

private class FakeFolderAccess(
    private val persistResult: Boolean = true,
    private val accessibleUris: MutableSet<String> = mutableSetOf(),
    private val persistGrantsAccess: Boolean = true,
    private val treeId: String? = null,
    private val failTreeDocumentId: Boolean = false,
) : FolderAccess {

    val persistedUris = mutableListOf<String>()
    val treeDocumentIdUris = mutableListOf<String>()

    override suspend fun treeDocumentId(uri: String): String? {
        treeDocumentIdUris += uri
        if (failTreeDocumentId) error("simulated DocumentsContract failure")
        return treeId
    }

    override suspend fun persistPermission(uri: String): Boolean {
        persistedUris += uri
        if (persistResult && persistGrantsAccess) {
            accessibleUris += uri
        }
        return persistResult
    }

    override suspend fun isAccessible(uri: String): Boolean = uri in accessibleUris
}
