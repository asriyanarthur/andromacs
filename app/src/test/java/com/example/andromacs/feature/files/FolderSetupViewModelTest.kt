package com.example.andromacs.feature.files

import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.io.FolderAccessCheck
import com.example.andromacs.core.io.FolderAccessProblem
import com.example.andromacs.core.io.FolderScanner
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.ScanProgress
import com.example.andromacs.core.io.ScanResult
import com.example.andromacs.core.io.ScanWarning
import com.example.andromacs.core.io.mirror.MirrorExternalChange
import com.example.andromacs.core.io.mirror.MirrorSyncResult
import com.example.andromacs.core.io.mirror.MirrorSyncWarning
import com.example.andromacs.core.io.mirror.TrackedFile
import com.example.andromacs.core.index.IndexScheduling
import com.example.andromacs.core.mirror.FolderSync
import com.example.andromacs.core.mirror.MirrorScheduling
import com.example.andromacs.core.mirror.MirrorStatus
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM unit tests for [FolderSetupViewModel] (S-002 TC-4, T-011…T-013).
 *
 * Android specifics (DataStore, ContentResolver) are replaced by in-memory
 * fakes, so these tests need no Android context and no emulator. They still
 * run through the `:app` unit-test task, which requires an Android SDK.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FolderSetupViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()

    /** Часы теста: их двигает [clock], чтобы проверить паузу фоновой сверки. */
    private var clock: Long = 1_700_000_000_000L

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
        val viewModel = viewModel()

        assertEquals(FolderSetupState.Loading(), viewModel.state.value)
        advanceUntilIdle()
    }

    @Test
    fun `no saved folder leads to NoFolder without scanning or writing`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val scanner = FakeFolderScanner()
        val viewModel = viewModel(repository = repository, scanner = scanner)

        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
        assertEquals(FolderSettings(), repository.settings)
        assertTrue(scanner.calls.isEmpty())
    }

    @Test
    fun `saved accessible folder is scanned and Loaded with files`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID, lastScanAt = OLD_SCAN_AT),
        )
        val access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI))
        val scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE)))
        val viewModel = viewModel(repository = repository, access = access, scanner = scanner)

        advanceUntilIdle()

        assertEquals(
            FolderSetupState.Loaded(
                folderUri = TREE_URI,
                rootId = ROOT_ID,
                files = listOf(SAMPLE_FILE),
                lastScanAtEpochMillis = SCAN_AT,
            ),
            viewModel.state.value,
        )
        assertEquals(listOf(ScanCall(TREE_URI, ROOT_ID)), scanner.calls)
        assertEquals(FolderSettings(TREE_URI, ROOT_ID, SCAN_AT), repository.settings)
        // Restoring uses the stored root id instead of re-deriving it.
        assertTrue(access.treeDocumentIdUris.isEmpty())
    }

    @Test
    fun `saved folder without root id is scanned with null root id`() = runTest {
        val repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI))
        val scanner = FakeFolderScanner()
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
        )

        advanceUntilIdle()

        assertEquals(
            FolderSetupState.Loaded(
                folderUri = TREE_URI,
                rootId = null,
                files = emptyList(),
                lastScanAtEpochMillis = SCAN_AT,
            ),
            viewModel.state.value,
        )
        assertEquals(listOf(ScanCall(TREE_URI, null)), scanner.calls)
    }

    @Test
    fun `empty folder is Loaded with no files`() = runTest {
        val repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI))
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
        )

        advanceUntilIdle()

        val state = viewModel.state.value as FolderSetupState.Loaded
        assertTrue(state.files.isEmpty())
    }

    @Test
    fun `saved inaccessible folder becomes FolderUnavailable and keeps stored settings`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID, lastScanAt = OLD_SCAN_AT),
        )
        val scanner = FakeFolderScanner()
        val viewModel = viewModel(repository = repository, scanner = scanner)

        advanceUntilIdle()

        assertEquals(
            FolderSetupState.FolderUnavailable(
                folderUri = TREE_URI,
                rootId = ROOT_ID,
                problem = FolderAccessProblem.PERMISSION_DENIED,
            ),
            viewModel.state.value,
        )
        // OQ-011: uri, root id and scan time are not touched on failure.
        assertEquals(FolderSettings(TREE_URI, ROOT_ID, OLD_SCAN_AT), repository.settings)
        assertTrue(scanner.calls.isEmpty())
    }

    @Test
    fun `missing folder is reported as FolderUnavailable`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID, lastScanAt = OLD_SCAN_AT),
        )
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(accessProblem = FolderAccessProblem.FOLDER_MISSING),
        )

        advanceUntilIdle()

        assertEquals(
            FolderSetupState.FolderUnavailable(TREE_URI, ROOT_ID, FolderAccessProblem.FOLDER_MISSING),
            viewModel.state.value,
        )
        assertEquals(FolderSettings(TREE_URI, ROOT_ID, OLD_SCAN_AT), repository.settings)
    }

    @Test
    fun `provider error during access check is reported as FolderUnavailable`() = runTest {
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI)),
            access = FakeFolderAccess(accessProblem = FolderAccessProblem.PROVIDER_ERROR),
        )

        advanceUntilIdle()

        assertEquals(
            FolderSetupState.FolderUnavailable(TREE_URI, rootId = null, problem = FolderAccessProblem.PROVIDER_ERROR),
            viewModel.state.value,
        )
    }

    @Test
    fun `thrown security exception during access check is classified`() = runTest {
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI)),
            access = FakeFolderAccess(failCheck = SecurityException("revoked")),
        )

        advanceUntilIdle()

        assertEquals(
            FolderSetupState.FolderUnavailable(
                folderUri = TREE_URI,
                rootId = null,
                problem = FolderAccessProblem.PERMISSION_DENIED,
            ),
            viewModel.state.value,
        )
    }

    @Test
    fun `cancelled picker keeps the current state and scans nothing`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val access = FakeFolderAccess()
        val scanner = FakeFolderScanner()
        val viewModel = viewModel(repository = repository, access = access, scanner = scanner)
        advanceUntilIdle()

        viewModel.onFolderPicked(null)
        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
        assertEquals(FolderSettings(), repository.settings)
        assertTrue(access.persistedUris.isEmpty())
        assertTrue(scanner.calls.isEmpty())
    }

    @Test
    fun `picked folder is persisted, scanned and becomes Loaded`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val access = FakeFolderAccess(treeId = ROOT_ID)
        val scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE)))
        val viewModel = viewModel(repository = repository, access = access, scanner = scanner)
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(listOf(TREE_URI), access.persistedUris)
        assertEquals(listOf(TREE_URI), access.treeDocumentIdUris)
        assertEquals(listOf(ScanCall(TREE_URI, ROOT_ID)), scanner.calls)
        assertEquals(FolderSettings(TREE_URI, ROOT_ID, SCAN_AT), repository.settings)
        assertEquals(
            FolderSetupState.Loaded(
                folderUri = TREE_URI,
                rootId = ROOT_ID,
                files = listOf(SAMPLE_FILE),
                lastScanAtEpochMillis = SCAN_AT,
            ),
            viewModel.state.value,
        )
    }

    @Test
    fun `picked folder without tree document id is selected by uri only`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val scanner = FakeFolderScanner()
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(treeId = null),
            scanner = scanner,
        )
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(listOf(ScanCall(TREE_URI, null)), scanner.calls)
        assertEquals(TREE_URI, repository.settings.folderUri)
        assertEquals(null, repository.settings.folderRootId)
        assertEquals(
            FolderSetupState.Loaded(TREE_URI, rootId = null, lastScanAtEpochMillis = SCAN_AT),
            viewModel.state.value,
        )
    }

    @Test
    fun `tree document id failure does not block folder selection`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(failTreeDocumentId = true),
        )
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(TREE_URI, repository.settings.folderUri)
        assertEquals(null, repository.settings.folderRootId)
        assertEquals(
            FolderSetupState.Loaded(TREE_URI, rootId = null, lastScanAtEpochMillis = SCAN_AT),
            viewModel.state.value,
        )
    }

    @Test
    fun `refused persistable permission leads to NoFolder and no scan`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val scanner = FakeFolderScanner()
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(persistResult = false),
            scanner = scanner,
        )
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(accessFailed = true), viewModel.state.value)
        assertEquals(FolderSettings(), repository.settings)
        assertTrue(scanner.calls.isEmpty())
    }

    @Test
    fun `folder that cannot be queried after the grant is not saved`() = runTest {
        val repository = FakeFolderSettingsRepository()
        val scanner = FakeFolderScanner()
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(persistGrantsAccess = false),
            scanner = scanner,
        )
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(accessFailed = true), viewModel.state.value)
        assertEquals(FolderSettings(), repository.settings)
        assertTrue(scanner.calls.isEmpty())
    }

    @Test
    fun `settings read failure does not crash and shows the picker`() = runTest {
        val scanner = FakeFolderScanner()
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(failReads = true),
            scanner = scanner,
        )

        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
        assertTrue(scanner.calls.isEmpty())
    }

    @Test
    fun `settings save failure is reported before scanning`() = runTest {
        val scanner = FakeFolderScanner()
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(failWrites = true),
            access = FakeFolderAccess(treeId = ROOT_ID),
            scanner = scanner,
        )
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(accessFailed = true), viewModel.state.value)
        assertTrue(scanner.calls.isEmpty())
    }

    @Test
    fun `generic scan failure produces Error with the folder uri and message`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID, lastScanAt = OLD_SCAN_AT),
        )
        val scanner = FakeFolderScanner(error = IllegalStateException("root unreadable"))
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
        )

        advanceUntilIdle()

        assertEquals(
            FolderSetupState.Error(
                folderUri = TREE_URI,
                rootId = ROOT_ID,
                message = "root unreadable",
            ),
            viewModel.state.value,
        )
        // A failed scan does not update last_scan_at.
        assertEquals(OLD_SCAN_AT, repository.settings.lastScanAt)
    }

    @Test
    fun `access failure during scan becomes FolderUnavailable`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID, lastScanAt = OLD_SCAN_AT),
        )
        val scanner = FakeFolderScanner(error = SecurityException("revoked during scan"))
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
        )

        advanceUntilIdle()

        assertEquals(
            FolderSetupState.FolderUnavailable(
                folderUri = TREE_URI,
                rootId = ROOT_ID,
                problem = FolderAccessProblem.PERMISSION_DENIED,
            ),
            viewModel.state.value,
        )
        assertEquals(OLD_SCAN_AT, repository.settings.lastScanAt)
    }

    @Test
    fun `provider io failure during scan becomes FolderUnavailable`() = runTest {
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI)),
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = FakeFolderScanner(error = IOException("cursor is null")),
        )

        advanceUntilIdle()

        assertEquals(
            FolderSetupState.FolderUnavailable(
                folderUri = TREE_URI,
                rootId = null,
                problem = FolderAccessProblem.PROVIDER_ERROR,
            ),
            viewModel.state.value,
        )
    }

    @Test
    fun `last scan write failure keeps the scan result`() = runTest {
        val repository = FakeFolderSettingsRepository(
            initialSettings = FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID),
            failLastScanWrites = true,
        )
        val scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE)))
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
        )

        advanceUntilIdle()

        val state = viewModel.state.value as FolderSetupState.Loaded
        assertEquals(listOf(SAMPLE_FILE), state.files)
        assertEquals(SCAN_AT, state.lastScanAtEpochMillis)
        // The timestamp itself could not be persisted, but files are intact.
        assertEquals(null, repository.settings.lastScanAt)
    }

    @Test
    fun `refresh rescans the current folder`() = runTest {
        val repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI))
        val scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE)))
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
        )
        advanceUntilIdle()

        scanner.result = ScanResult(files = listOf(OTHER_FILE))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(2, scanner.calls.size)
        assertEquals(listOf(OTHER_FILE), (viewModel.state.value as FolderSetupState.Loaded).files)
    }

    @Test
    fun `refresh retries after a generic scan error`() = runTest {
        val repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI))
        val scanner = FakeFolderScanner(error = IllegalStateException("transient"))
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
        )
        advanceUntilIdle()
        assertTrue(viewModel.state.value is FolderSetupState.Error)

        scanner.error = null
        scanner.result = ScanResult(files = listOf(SAMPLE_FILE))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            FolderSetupState.Loaded(
                folderUri = TREE_URI,
                rootId = null,
                files = listOf(SAMPLE_FILE),
                lastScanAtEpochMillis = SCAN_AT,
            ),
            viewModel.state.value,
        )
    }

    @Test
    fun `recheckAccess moves Loaded to FolderUnavailable when the grant is revoked`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID),
        )
        val access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI))
        val scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE)))
        val viewModel = viewModel(repository = repository, access = access, scanner = scanner)
        advanceUntilIdle()
        assertTrue(viewModel.state.value is FolderSetupState.Loaded)

        access.accessProblem = FolderAccessProblem.PERMISSION_DENIED
        viewModel.recheckAccess()
        advanceUntilIdle()

        assertEquals(
            FolderSetupState.FolderUnavailable(TREE_URI, ROOT_ID, FolderAccessProblem.PERMISSION_DENIED),
            viewModel.state.value,
        )
        // OQ-011: no settings are rewritten and the scan is not repeated.
        assertEquals(FolderSettings(TREE_URI, ROOT_ID, SCAN_AT), repository.settings)
        assertEquals(1, scanner.calls.size)
    }

    @Test
    fun `recheckAccess keeps Loaded and does not rescan when access is still valid`() = runTest {
        val access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI))
        val scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE)))
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI)),
            access = access,
            scanner = scanner,
        )
        advanceUntilIdle()
        val loaded = viewModel.state.value

        viewModel.recheckAccess()
        advanceUntilIdle()

        assertEquals(loaded, viewModel.state.value)
        assertEquals(1, scanner.calls.size)
    }

    @Test
    fun `recheckAccess recovers from FolderUnavailable by rescanning`() = runTest {
        val accessible = mutableSetOf<String>()
        val access = FakeFolderAccess(
            accessibleUris = accessible,
            accessProblem = FolderAccessProblem.PERMISSION_DENIED,
        )
        val scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE)))
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(
                FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID, lastScanAt = OLD_SCAN_AT),
            ),
            access = access,
            scanner = scanner,
        )
        advanceUntilIdle()
        assertTrue(viewModel.state.value is FolderSetupState.FolderUnavailable)

        access.accessProblem = null
        accessible += TREE_URI
        viewModel.recheckAccess()
        advanceUntilIdle()

        assertEquals(
            FolderSetupState.Loaded(TREE_URI, ROOT_ID, listOf(SAMPLE_FILE), SCAN_AT),
            viewModel.state.value,
        )
        assertEquals(1, scanner.calls.size)
    }

    @Test
    fun `recheckAccess does nothing without a saved folder`() = runTest {
        val access = FakeFolderAccess()
        val viewModel = viewModel(repository = FakeFolderSettingsRepository(), access = access)
        advanceUntilIdle()

        viewModel.recheckAccess()
        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
    }

    @Test
    fun `refresh from FolderUnavailable rescans when access returns`() = runTest {
        val accessible = mutableSetOf<String>()
        val access = FakeFolderAccess(
            accessibleUris = accessible,
            accessProblem = FolderAccessProblem.PERMISSION_DENIED,
        )
        val scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE)))
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI)),
            access = access,
            scanner = scanner,
        )
        advanceUntilIdle()
        assertTrue(viewModel.state.value is FolderSetupState.FolderUnavailable)

        access.accessProblem = null
        accessible += TREE_URI
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(listOf(SAMPLE_FILE), (viewModel.state.value as FolderSetupState.Loaded).files)
    }

    @Test
    fun `scan warnings are exposed in Loaded`() = runTest {
        val repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI))
        val scanner = FakeFolderScanner(
            ScanResult(files = listOf(SAMPLE_FILE), warnings = listOf(SAMPLE_WARNING)),
        )
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
        )

        advanceUntilIdle()

        val state = viewModel.state.value as FolderSetupState.Loaded
        assertEquals(listOf(SAMPLE_WARNING), state.warnings)
    }

    @Test
    fun `scan results are sorted newest first with unknown mtime last`() = runTest {
        val old = OrgFileSummary("old.org", "old.org", 1L, 1_000L)
        val new = OrgFileSummary("new.org", "new.org", 1L, 9_000L)
        val unknown = OrgFileSummary("unknown.org", "unknown.org", 1L, null)
        val scanner = FakeFolderScanner(ScanResult(files = listOf(old, unknown, new)))
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI)),
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
        )

        advanceUntilIdle()

        val files = (viewModel.state.value as FolderSetupState.Loaded).files
        assertEquals(
            listOf("new.org", "old.org", "unknown.org"),
            files.map { it.relativePath },
        )
    }

    @Test
    fun `scan progress is exposed while scanning`() = runTest {
        val scanner = FakeFolderScanner(
            result = ScanResult(files = listOf(SAMPLE_FILE)),
            progress = listOf(ScanProgress(1, 0), ScanProgress(2, 1)),
        )
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI)),
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
        )
        val states = mutableListOf<FolderSetupState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.state.collect { states += it }
        }

        advanceUntilIdle()

        assertTrue(states.contains(FolderSetupState.Loading(ScanProgress(1, 0))))
        assertTrue(states.contains(FolderSetupState.Loading(ScanProgress(2, 1))))
        assertEquals(
            listOf(SAMPLE_FILE),
            (viewModel.state.value as FolderSetupState.Loaded).files,
        )
    }

    @Test
    fun `scan runs mirror sync and maps the result into status`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID),
        )
        val access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI))
        val scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE)))
        val previous = FileFingerprint.of("old".toByteArray(), lastModifiedEpochMillis = 100L)
        val current = FileFingerprint.of("new".toByteArray(), lastModifiedEpochMillis = 200L)
        val external = MirrorExternalChange("projects/todo.org", previous, current)
        val tracked = TrackedFile(
            relativePath = "projects/todo.org",
            fingerprint = current,
            revision = 1L,
            syncedAtEpochMillis = SCAN_AT,
        )
        val warning = MirrorSyncWarning("bad.org", "unreadable")
        val sync = FakeFolderSync(
            result = MirrorSyncResult(
                changes = emptyList(),
                copied = listOf(tracked),
                unchanged = listOf("notes.org"),
                deleted = listOf("gone.org"),
                externalChanges = listOf(external),
                warnings = listOf(warning),
                orphansDeleted = listOf("stale.org"),
            ),
        )
        val viewModel = viewModel(
            repository = repository,
            access = access,
            scanner = scanner,
            sync = sync,
        )

        advanceUntilIdle()

        assertEquals(
            SyncCall(
                folderUri = TREE_URI,
                rootId = ROOT_ID,
                files = listOf(SAMPLE_FILE),
                scanComplete = true,
            ),
            sync.calls.single(),
        )
        assertEquals(
            MirrorStatus(
                copiedFiles = 1,
                unchangedFiles = 1,
                deletedFiles = 1,
                externalChanges = listOf(external),
                warnings = listOf(warning),
                orphansDeleted = 1,
            ),
            viewModel.mirrorStatus.value,
        )
        assertEquals(
            listOf(SAMPLE_FILE),
            (viewModel.state.value as FolderSetupState.Loaded).files,
        )
    }

    @Test
    fun `scan warnings make the mirror sync incomplete`() = runTest {
        val scanner = FakeFolderScanner(
            ScanResult(files = listOf(SAMPLE_FILE), warnings = listOf(SAMPLE_WARNING)),
        )
        val sync = FakeFolderSync()
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(
                FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID),
            ),
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
            sync = sync,
        )

        advanceUntilIdle()

        assertFalse(sync.calls.single().scanComplete)
    }

    @Test
    fun `missing root id skips mirror sync and reports it`() = runTest {
        val sync = FakeFolderSync()
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(FolderSettings(folderUri = TREE_URI)),
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE))),
            sync = sync,
        )

        advanceUntilIdle()

        assertTrue(sync.calls.isEmpty())
        assertEquals(
            MirrorStatus(rootIdMissing = true),
            viewModel.mirrorStatus.value,
        )
        assertTrue(viewModel.state.value is FolderSetupState.Loaded)
    }

    @Test
    fun `mirror failure keeps the loaded files and reports an error status`() = runTest {
        val sync = FakeFolderSync(error = IOException("disk full"))
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(
                FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID),
            ),
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE))),
            sync = sync,
        )

        advanceUntilIdle()

        assertEquals(
            listOf(SAMPLE_FILE),
            (viewModel.state.value as FolderSetupState.Loaded).files,
        )
        assertEquals(
            MirrorStatus(errorMessage = "disk full"),
            viewModel.mirrorStatus.value,
        )
    }

    @Test
    fun `no folder does not run mirror sync`() = runTest {
        val sync = FakeFolderSync()
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(),
            scanner = FakeFolderScanner(),
            sync = sync,
        )

        advanceUntilIdle()

        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
        assertTrue(sync.calls.isEmpty())
        assertEquals(null, viewModel.mirrorStatus.value)
    }

    @Test
    fun `refresh runs mirror sync again`() = runTest {
        val sync = FakeFolderSync()
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(
                FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID),
            ),
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE))),
            sync = sync,
        )
        advanceUntilIdle()
        assertEquals(1, sync.calls.size)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(2, sync.calls.size)
    }

    @Test
    fun `mirror enabled setting is loaded and scheduling is disabled`() = runTest {
        val scheduling = FakeMirrorScheduling()
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(
                FolderSettings(
                    folderUri = TREE_URI,
                    folderRootId = ROOT_ID,
                    mirrorEnabled = false,
                ),
            ),
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE))),
            scheduling = scheduling,
        )

        advanceUntilIdle()

        assertFalse(viewModel.mirrorEnabled.value)
        assertTrue(scheduling.events.contains("enabled=false"))
        assertTrue(scheduling.events.none { it == "selected" })
    }

    @Test
    fun `enabling mirror sync persists the setting and schedules work`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(
                folderUri = TREE_URI,
                folderRootId = ROOT_ID,
                mirrorEnabled = false,
            ),
        )
        val scheduling = FakeMirrorScheduling()
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE))),
            scheduling = scheduling,
        )
        advanceUntilIdle()

        viewModel.setMirrorEnabled(true)
        advanceUntilIdle()

        assertTrue(viewModel.mirrorEnabled.value)
        assertEquals(true, repository.settings.mirrorEnabled)
        assertTrue(scheduling.events.contains("enabled=true"))
        assertEquals("manual", scheduling.events.last())
    }

    @Test
    fun `successful folder pick schedules periodic sync`() = runTest {
        val scheduling = FakeMirrorScheduling()
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(),
            access = FakeFolderAccess(treeId = ROOT_ID),
            scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE))),
            scheduling = scheduling,
        )
        advanceUntilIdle()

        viewModel.onFolderPicked(TREE_URI)
        advanceUntilIdle()

        assertTrue(scheduling.events.contains("selected"))
    }

    @Test
    fun `no folder cancels background scheduling`() = runTest {
        val scheduling = FakeMirrorScheduling()
        val viewModel = viewModel(scheduling = scheduling)

        advanceUntilIdle()

        assertEquals(listOf("cleared"), scheduling.events)
    }

    /**
     * T-128: правка .org-файла вне приложения видна повестке только после
     * sync — при выходе на передний план папка сверяется в фоне.
     */
    @Test
    fun `foreground sync rescans the folder and reindexes without a loading state`() = runTest {
        val repository = FakeFolderSettingsRepository(
            FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID),
        )
        val scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE)))
        val sync = FakeFolderSync()
        val indexScheduling = FakeIndexScheduling()
        val viewModel = viewModel(
            repository = repository,
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
            sync = sync,
            indexScheduling = indexScheduling,
        )
        advanceUntilIdle()
        assertEquals(1, scanner.calls.size)

        // Возврат на передний план: папка сверяется заново.
        clock = SCAN_AT + 120_000L
        scanner.result = ScanResult(files = listOf(OTHER_FILE))
        viewModel.syncInBackground()
        advanceUntilIdle()

        assertEquals(2, scanner.calls.size)
        assertEquals(2, sync.calls.size)
        // Переиндексация: при первом сканировании и после фоновой сверки.
        assertEquals(2, indexScheduling.calls)
        // Экран не мигает «Сканирование…», список файлов обновлён на месте.
        assertEquals(
            FolderSetupState.Loaded(
                folderUri = TREE_URI,
                rootId = ROOT_ID,
                files = listOf(OTHER_FILE),
                lastScanAtEpochMillis = clock,
            ),
            viewModel.state.value,
        )
    }

    @Test
    fun `foreground sync is throttled so app switches do not rescan`() = runTest {
        val scanner = FakeFolderScanner(ScanResult(files = listOf(SAMPLE_FILE)))
        val viewModel = viewModel(
            repository = FakeFolderSettingsRepository(
                FolderSettings(folderUri = TREE_URI, folderRootId = ROOT_ID),
            ),
            access = FakeFolderAccess(accessibleUris = mutableSetOf(TREE_URI)),
            scanner = scanner,
        )
        advanceUntilIdle()

        clock = SCAN_AT + 120_000L
        viewModel.syncInBackground()
        advanceUntilIdle()
        viewModel.syncInBackground()
        advanceUntilIdle()

        // Первая сверка прошла, вторая — внутри паузы.
        assertEquals(2, scanner.calls.size)
    }

    @Test
    fun `foreground sync does nothing without a loaded folder`() = runTest {
        val scanner = FakeFolderScanner()
        val viewModel = viewModel(scanner = scanner)
        advanceUntilIdle()

        clock = SCAN_AT + 120_000L
        viewModel.syncInBackground()
        advanceUntilIdle()

        assertEquals(0, scanner.calls.size)
        assertEquals(FolderSetupState.NoFolder(), viewModel.state.value)
    }

    private fun viewModel(
        repository: FakeFolderSettingsRepository = FakeFolderSettingsRepository(),
        access: FakeFolderAccess = FakeFolderAccess(),
        scanner: FakeFolderScanner = FakeFolderScanner(),
        sync: FakeFolderSync = FakeFolderSync(),
        statusStore: MirrorStatusStore = MirrorStatusStore(),
        scheduling: FakeMirrorScheduling = FakeMirrorScheduling(),
        indexScheduling: FakeIndexScheduling = FakeIndexScheduling(),
    ): FolderSetupViewModel = FolderSetupViewModel(
        settingsRepository = repository,
        folderAccess = access,
        folderScanner = scanner,
        folderSync = sync,
        mirrorStatusStore = statusStore,
        mirrorScheduling = scheduling,
        indexScheduling = indexScheduling,
        now = { clock },
    )

    private companion object {
        const val TREE_URI = "content://com.android.externalstorage.documents/tree/primary%3AOrg"
        const val ROOT_ID = "primary:Org"
        const val SCAN_AT = 1_700_000_000_000L
        const val OLD_SCAN_AT = 1_600_000_000_000L
        val SAMPLE_FILE = OrgFileSummary(
            relativePath = "projects/todo.org",
            displayName = "todo.org",
            sizeBytes = 42L,
            lastModifiedEpochMillis = 1_000L,
        )
        val OTHER_FILE = OrgFileSummary(
            relativePath = "notes.org",
            displayName = "notes.org",
            sizeBytes = 7L,
            lastModifiedEpochMillis = null,
        )
        val SAMPLE_WARNING = ScanWarning(relativePath = "broken", reason = "Access denied")
    }
}

private data class ScanCall(val folderUri: String, val rootId: String?)

private class FakeFolderScanner(
    var result: ScanResult = ScanResult(files = emptyList()),
    var error: Exception? = null,
    var progress: List<ScanProgress> = emptyList(),
) : FolderScanner {

    val calls = mutableListOf<ScanCall>()

    override suspend fun scan(
        folderUri: String,
        rootId: String?,
        onProgress: (ScanProgress) -> Unit,
    ): ScanResult {
        calls += ScanCall(folderUri, rootId)
        progress.forEach(onProgress)
        error?.let { throw it }
        return result
    }
}

private class FakeFolderSettingsRepository(
    initialSettings: FolderSettings = FolderSettings(),
    private val failReads: Boolean = false,
    private val failWrites: Boolean = false,
    private val failLastScanWrites: Boolean = false,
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
        settings = settings.copy(folderUri = uri, folderRootId = rootId, lastScanAt = null)
    }

    override suspend fun writeLastScanAt(epochMillis: Long) {
        if (failLastScanWrites) error("simulated DataStore write failure")
        settings = settings.copy(lastScanAt = epochMillis)
    }

    override suspend fun writeMirrorEnabled(enabled: Boolean) {
        if (failWrites) error("simulated DataStore write failure")
        settings = settings.copy(mirrorEnabled = enabled)
    }

    override suspend fun writeEmacsEngineEnabled(enabled: Boolean) {
        if (failWrites) error("simulated DataStore write failure")
        settings = settings.copy(emacsEngineEnabled = enabled)
    }

    override suspend fun writeEmacsEngineCommand(command: String?) {
        if (failWrites) error("simulated DataStore write failure")
        settings = settings.copy(emacsEngineCommand = command)
    }

    override suspend fun writeTodoKeywords(keywords: String?) {
        if (failWrites) error("simulated DataStore write failure")
        settings = settings.copy(todoKeywords = keywords)
    }

    override suspend fun writeTagsExcludeFromInheritance(value: String?) {
        if (failWrites) error("simulated DataStore write failure")
        settings = settings.copy(tagsExcludeFromInheritance = value)
    }

    override suspend fun writeGitHistoryEnabled(enabled: Boolean) {
        if (failWrites) error("simulated DataStore write failure")
        settings = settings.copy(gitHistoryEnabled = enabled)
    }

    override suspend fun writeFontSize(size: FontSize) {
        if (failWrites) error("simulated DataStore write failure")
        settings = settings.copy(fontSize = size)
    }

    override suspend fun writeEmacsBlockCursor(enabled: Boolean) {
        if (failWrites) error("simulated DataStore write failure")
        settings = settings.copy(emacsBlockCursor = enabled)
    }

    override suspend fun writeTruncateLines(enabled: Boolean) {
        if (failWrites) error("simulated DataStore write failure")
        settings = settings.copy(truncateLines = enabled)
    }
}

private class FakeFolderAccess(
    private val persistResult: Boolean = true,
    private val accessibleUris: MutableSet<String> = mutableSetOf(),
    private val persistGrantsAccess: Boolean = true,
    private val treeId: String? = null,
    private val failTreeDocumentId: Boolean = false,
    var accessProblem: FolderAccessProblem? = null,
    var failCheck: Exception? = null,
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

    override suspend fun checkAccess(uri: String): FolderAccessCheck {
        failCheck?.let { throw it }
        accessProblem?.let { problem -> return FolderAccessCheck.Inaccessible(problem) }
        return if (uri in accessibleUris) {
            FolderAccessCheck.Accessible
        } else {
            FolderAccessCheck.Inaccessible(FolderAccessProblem.PERMISSION_DENIED)
        }
    }
}

private data class SyncCall(
    val folderUri: String,
    val rootId: String,
    val files: List<OrgFileSummary>,
    val scanComplete: Boolean,
)

private class FakeFolderSync(
    var result: MirrorSyncResult = emptyMirrorSyncResult(),
    var error: Exception? = null,
) : FolderSync {

    val calls = mutableListOf<SyncCall>()

    override suspend fun sync(
        folderUri: String,
        rootId: String,
        files: List<OrgFileSummary>,
        scanComplete: Boolean,
    ): MirrorSyncResult {
        calls += SyncCall(folderUri, rootId, files, scanComplete)
        error?.let { throw it }
        return result
    }
}

private fun emptyMirrorSyncResult() = MirrorSyncResult(
    changes = emptyList(),
    copied = emptyList(),
    unchanged = emptyList(),
    deleted = emptyList(),
    externalChanges = emptyList(),
    warnings = emptyList(),
)

private class FakeMirrorScheduling : MirrorScheduling {

    val events = mutableListOf<String>()

    override fun onFolderSelected() {
        events += "selected"
    }

    override fun onFolderCleared() {
        events += "cleared"
    }

    override fun onMirrorEnabledChanged(enabled: Boolean) {
        events += "enabled=$enabled"
    }

    override fun enqueueManualSync() {
        events += "manual"
    }
}

/** Счётчик постановок переиндексации (T-128). */
private class FakeIndexScheduling : IndexScheduling {

    var calls: Int = 0
        private set

    override fun enqueue() {
        calls++
    }

    override fun cancel() {
        Unit
    }
}
