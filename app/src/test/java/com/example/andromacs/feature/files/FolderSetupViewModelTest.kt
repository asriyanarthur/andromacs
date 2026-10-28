package com.example.andromacs.feature.files

import com.example.andromacs.core.io.FolderAccess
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
 * JVM unit tests for [FolderSetupViewModel] (S-002 TC-4, T-011).
 *
 * Android specifics (DataStore, ContentResolver) are replaced by in-memory
 * fakes, so these tests need no Android context and no emulator.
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
    fun `no saved folder leads to NoFolder`() = runTest {
        val viewModel = FolderSetupViewModel(FakeFolderSettingsRepository(), FakeFolderAccess())

        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
    }

    @Test
    fun `saved accessible folder is restored as Loaded`() = runTest {
        val viewModel = FolderSetupViewModel(
            FakeFolderSettingsRepository(savedUri = TREE_URI),
            FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
        )

        advanceUntilIdle()

        assertEquals(FolderSetupState.Loaded(TREE_URI), viewModel.state.value)
    }

    @Test
    fun `saved inaccessible folder falls back to NoFolder and keeps the stored uri`() = runTest {
        val repository = FakeFolderSettingsRepository(savedUri = TREE_URI)
        val viewModel = FolderSetupViewModel(repository, FakeFolderAccess())

        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
        assertEquals(TREE_URI, repository.savedUri)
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
        assertEquals(null, repository.savedUri)
        assertTrue(access.persistedUris.isEmpty())
    }

    @Test
    fun `picked folder is persisted and becomes Loaded`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val access = FakeFolderAccess()
        val viewModel = FolderSetupViewModel(repository, access)
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(listOf(TREE_URI), access.persistedUris)
        assertEquals(TREE_URI, repository.savedUri)
        assertEquals(FolderSetupState.Loaded(TREE_URI), viewModel.state.value)
    }

    @Test
    fun `refused persistable permission leads to NoFolder with failure flag`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val viewModel = FolderSetupViewModel(repository, FakeFolderAccess(persistResult = false))
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(accessFailed = true), viewModel.state.value)
        assertEquals(null, repository.savedUri)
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
        assertEquals(null, repository.savedUri)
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
            FakeFolderAccess(),
        )
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(accessFailed = true), viewModel.state.value)
    }

    private companion object {
        const val TREE_URI = "content://com.android.externalstorage.documents/tree/primary%3AOrg"
    }
}

private class FakeFolderSettingsRepository(
    var savedUri: String? = null,
    private val failReads: Boolean = false,
    private val failWrites: Boolean = false,
) : FolderSettingsRepository {

    override suspend fun readFolderUri(): String? {
        if (failReads) error("simulated DataStore read failure")
        return savedUri
    }

    override suspend fun writeFolderUri(uri: String?) {
        if (failWrites) error("simulated DataStore write failure")
        savedUri = uri
    }
}

private class FakeFolderAccess(
    private val persistResult: Boolean = true,
    private val accessibleUris: MutableSet<String> = mutableSetOf(),
    private val persistGrantsAccess: Boolean = true,
) : FolderAccess {

    val persistedUris = mutableListOf<String>()

    override suspend fun persistPermission(uri: String): Boolean {
        persistedUris += uri
        if (persistResult && persistGrantsAccess) {
            accessibleUris += uri
        }
        return persistResult
    }

    override suspend fun isAccessible(uri: String): Boolean = uri in accessibleUris
}
