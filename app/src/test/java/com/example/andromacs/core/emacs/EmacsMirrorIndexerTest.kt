package com.example.andromacs.core.emacs

import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.FileStateUpdate
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests for [EmacsMirrorIndexer] (S-063 FR-6, T-347): the engine is always
 * on, so reconciliation depends only on the folder, never on an engine switch.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EmacsMirrorIndexerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val rootId = "primary:Org"

    @Test
    fun `reconciliation reaches the engine whenever a folder is selected`() = runTest {
        val store = MirrorStore(temporaryFolder.newFolder("mirror"))
        FileStateStore(store, rootId).upsert(
            listOf(
                FileStateUpdate(
                    relativePath = "notes.org",
                    fingerprint = FileFingerprint(
                        sha256Hex = "a".repeat(64),
                        sizeBytes = 10,
                        lastModifiedEpochMillis = 1L,
                    ),
                    syncedAtEpochMillis = 1L,
                ),
            ),
        )
        val engine = FakeEmacsEngine().apply { enqueueSuccess(FileIndexResult(indexed = 1)) }
        val indexer = EmacsMirrorIndexer(
            settingsRepository = FakeSettingsRepository(
                FolderSettings(folderUri = "content://tree", folderRootId = rootId),
            ),
            mirrorStore = store,
            engine = { engine },
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        val outcome = indexer.reconcileCurrent()

        assertEquals(MirrorEngineSyncOutcome.Synced(indexed = 1, changed = 0), outcome)
        assertTrue(indexer.isAgendaFresh())
    }

    @Test
    fun `no folder means nothing was attempted`() = runTest {
        val store = MirrorStore(temporaryFolder.newFolder("mirror"))
        val engine = FakeEmacsEngine()
        val indexer = EmacsMirrorIndexer(
            settingsRepository = FakeSettingsRepository(FolderSettings()),
            mirrorStore = store,
            engine = { engine },
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        assertEquals(null, indexer.reconcileCurrent())
        assertTrue(!indexer.isAgendaFresh())
    }

    @Test
    fun `a death found inside reconciliation does not deadlock the settle phase`() = runTest {
        // S-063 TC-12 (B-1 of the spec review): the restore's settle phase
        // reconciles through the SAME indexer mutex the caller holds. It must
        // run detached, after the caller releases the mutex — otherwise this
        // call never returns.
        val store = MirrorStore(temporaryFolder.newFolder("mirror"))
        FileStateStore(store, rootId).upsert(
            listOf(
                FileStateUpdate(
                    relativePath = "notes.org",
                    fingerprint = FileFingerprint(
                        sha256Hex = "a".repeat(64),
                        sizeBytes = 10,
                        lastModifiedEpochMillis = 1L,
                    ),
                    syncedAtEpochMillis = 1L,
                ),
            ),
        )
        val created = mutableListOf<EmacsEngine>()
        lateinit var indexer: EmacsMirrorIndexer
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        backgroundScope.coroutineContext[Job]?.invokeOnCompletion { scope.cancel() }
        val provider = EmacsEngineProvider(
            scope = scope,
            firstConfig = {
                EmacsEngineConfig(
                    workingDirectory = temporaryFolder.root.toPath(),
                    allowedRoot = temporaryFolder.root.toPath(),
                )
            },
            create = {
                val engine = if (created.isEmpty()) DyingIndexEngine() else HealthyIndexEngine()
                created.add(engine)
                engine
            },
            onSettled = { indexer.reconcileCurrent() },
        )
        indexer = EmacsMirrorIndexer(
            settingsRepository = FakeSettingsRepository(
                FolderSettings(folderUri = "content://tree", folderRootId = rootId),
            ),
            mirrorStore = store,
            engine = { provider.engine.value },
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        val outcome = withTimeout(5_000) { indexer.onFileSaved(rootId) }

        assertEquals(MirrorEngineSyncOutcome.Synced(indexed = 1, changed = 0), outcome)
        assertEquals(2, created.size)
    }

    /** Answers `file/index` with a dead transport once (death mid-call). */
    private class DyingIndexEngine : EmacsEngine by NoopEmacsEngine() {
        private val state = MutableStateFlow(EngineAvailability.AVAILABLE)
        override val availability: Flow<EngineAvailability> = state
        override suspend fun hello(timeout: Duration): EngineResult<HelloResult> =
            EngineResult.Success(HelloResult(protocolVersion = "1", engineVersion = "31.1"))

        override suspend fun fileIndex(
            request: FileIndexParams,
            timeout: Duration,
        ): EngineResult<FileIndexResult> {
            // Like EmacsEngineClient: a dead transport marks the engine
            // UNAVAILABLE, which is what the holder's restore rules read.
            state.value = EngineAvailability.UNAVAILABLE
            return EngineResult.Failure(RpcError.of(EmacsErrorCode.CRASHED, "Transport closed"))
        }
    }

    private class HealthyIndexEngine : EmacsEngine by NoopEmacsEngine() {
        private val state = MutableStateFlow(EngineAvailability.AVAILABLE)
        override val availability: Flow<EngineAvailability> = state
        override suspend fun hello(timeout: Duration): EngineResult<HelloResult> =
            EngineResult.Success(HelloResult(protocolVersion = "1", engineVersion = "31.1"))

        override suspend fun fileIndex(
            request: FileIndexParams,
            timeout: Duration,
        ): EngineResult<FileIndexResult> = EngineResult.Success(FileIndexResult(indexed = 1))
    }

    private class FakeSettingsRepository(
        private val settings: FolderSettings,
    ) : FolderSettingsRepository {
        override suspend fun readFolderSettings(): FolderSettings = settings
        override suspend fun saveFolder(uri: String, rootId: String?) = Unit
        override suspend fun writeLastScanAt(epochMillis: Long) = Unit
        override suspend fun writeMirrorEnabled(enabled: Boolean) = Unit
        override suspend fun writeTodoKeywords(keywords: String?) = Unit
        override suspend fun writeTagsExcludeFromInheritance(value: String?) = Unit
        override suspend fun writeGitHistoryEnabled(enabled: Boolean) = Unit
        override suspend fun writeFontSize(size: FontSize) = Unit
        override suspend fun writeEmacsBlockCursor(enabled: Boolean) = Unit
        override suspend fun writeTruncateLines(enabled: Boolean) = Unit
    }
}
