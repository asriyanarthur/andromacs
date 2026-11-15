package com.example.andromacs.feature.versions

import com.example.andromacs.core.git.CommitInfo
import com.example.andromacs.core.git.CommitResult
import com.example.andromacs.core.git.ContentResult
import com.example.andromacs.core.git.HistoryResult
import com.example.andromacs.core.git.HistoryStatus
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.feature.editor.EditorSaveRepository
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests for [FileVersionsViewModel] (S-035 TC-4, T-194).
 *
 * A fake [VersionHistory] and a fake [EditorSaveRepository] keep the test off
 * JGit and SAF; the journal is a real [EventLog] installed through [AppLog].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FileVersionsViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()
    private lateinit var log: EventLog

    private val path = "notes.org"

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        AppLog.reset()
        log = EventLog()
        AppLog.install(log)
    }

    @After
    fun tearDown() {
        AppLog.reset()
        Dispatchers.resetMain()
    }

    @Test
    fun `history is shown newest first with a formatted date`() = runTest {
        val history = FakeHistory().apply {
            result = HistoryResult.Success(
                listOf(
                    commit("bbbbbbb", 1_700_000_000_000L, "sync"),
                    commit("aaaaaaa", 1_600_000_000_000L, "save: notes.org"),
                ),
            )
        }
        val viewModel = viewModel(history)

        viewModel.load()
        advanceUntilIdle()

        val state = viewModel.state.value as FileVersionsUiState.Versions
        assertEquals(path, state.path)
        assertEquals(listOf("bbbbbbb", "aaaaaaa"), state.items.map { it.shortHash })
        assertEquals(listOf("sync", "save: notes.org"), state.items.map { it.message })
        assertEquals(
            versionDateText(1_700_000_000_000L, ZoneOffset.UTC),
            state.items.first().dateText,
        )
        // FR-E: the list asks for at most 100 commits.
        assertEquals(100, history.lastLimit)
    }

    @Test
    fun `an empty history is the empty state`() = runTest {
        val viewModel = viewModel(FakeHistory())

        viewModel.load()
        advanceUntilIdle()

        assertEquals(FileVersionsUiState.Empty(path), viewModel.state.value)
    }

    @Test
    fun `a disabled history is the disabled state`() = runTest {
        val viewModel = viewModel(FakeHistory().apply { status = HistoryStatus.DISABLED })

        viewModel.load()
        advanceUntilIdle()

        assertEquals(FileVersionsUiState.Disabled, viewModel.state.value)
    }

    @Test
    fun `an unavailable history is the unavailable state`() = runTest {
        val viewModel = viewModel(FakeHistory().apply { status = HistoryStatus.UNAVAILABLE })

        viewModel.load()
        advanceUntilIdle()

        assertEquals(FileVersionsUiState.Unavailable, viewModel.state.value)
    }

    @Test
    fun `a corrupt repository offers reset`() = runTest {
        val history = FakeHistory().apply {
            result = HistoryResult.Corrupt("broken HEAD")
        }
        val viewModel = viewModel(history)

        viewModel.load()
        advanceUntilIdle()

        val state = viewModel.state.value as FileVersionsUiState.Error
        assertTrue(state.canReset)
        assertEquals("broken HEAD", state.message)
    }

    @Test
    fun `a failed history is an error without reset`() = runTest {
        val history = FakeHistory().apply {
            result = HistoryResult.Failed("io")
        }
        val viewModel = viewModel(history)

        viewModel.load()
        advanceUntilIdle()

        val state = viewModel.state.value as FileVersionsUiState.Error
        assertFalse(state.canReset)
    }

    @Test
    fun `restore flushes, saves the version bytes and commits the restore`() = runTest {
        val order = mutableListOf<String>()
        val history = FakeHistory(order).apply {
            result = HistoryResult.Success(listOf(commit("abcdef1234", 10L, "sync")))
            contentResult = ContentResult.Success("* old\n".toByteArray())
        }
        val saveRepository = FakeSaveRepository(order)
        val viewModel = viewModel(history, saveRepository)
        viewModel.load()
        advanceUntilIdle()
        val item = (viewModel.state.value as FileVersionsUiState.Versions).items.single()

        viewModel.requestRestore(item)
        viewModel.confirmRestore()
        advanceUntilIdle()

        // (1) the pre-restore flush comes first, then the version content,
        // (2) the write carries exactly the bytes of the version, (3) a commit
        // of the restored state follows.
        assertEquals(
            listOf(
                "commit:pre-restore",
                "content",
                "save",
                "commit:restore: notes.org @ abcdef1",
            ),
            order,
        )
        assertEquals(listOf(path to "* old\n"), saveRepository.saves)
        assertTrue(viewModel.restored.value)
        assertEquals(VersionsNotice.Restored, viewModel.notice.value)
        assertTrue(eventNames().contains("ui.versions.restore"))
    }

    @Test
    fun `an external edit is reported honestly and nothing is written`() = runTest {
        val history = FakeHistory().apply {
            result = HistoryResult.Success(listOf(commit("abcdef1234", 10L, "sync")))
            contentResult = ContentResult.Success("x".toByteArray())
        }
        val saveRepository = FakeSaveRepository().apply {
            outcome = SaveOutcome.Conflict(
                SaveConflict(path, null, FileFingerprint.of("y".toByteArray())),
            )
        }
        val viewModel = viewModel(history, saveRepository)
        viewModel.load()
        advanceUntilIdle()

        viewModel.requestRestore((viewModel.state.value as FileVersionsUiState.Versions).items.single())
        viewModel.confirmRestore()
        advanceUntilIdle()

        assertEquals(VersionsNotice.RestoreConflict, viewModel.notice.value)
        assertEquals(1, saveRepository.saves.size)
        assertFalse(viewModel.restored.value)
        // No `restore:` commit: the file was not restored.
        assertFalse(history.events.any { it.startsWith("commit:restore:") })
        assertTrue(eventNames().contains("ui.versions.restore_conflict"))
    }

    @Test
    fun `a version without the file reports the missing message`() = runTest {
        val history = FakeHistory().apply {
            result = HistoryResult.Success(listOf(commit("abcdef1234", 10L, "sync")))
            contentResult = ContentResult.Missing
        }
        val saveRepository = FakeSaveRepository()
        val viewModel = viewModel(history, saveRepository)
        viewModel.load()
        advanceUntilIdle()

        viewModel.requestRestore((viewModel.state.value as FileVersionsUiState.Versions).items.single())
        viewModel.confirmRestore()
        advanceUntilIdle()

        assertEquals(VersionsNotice.VersionMissing, viewModel.notice.value)
        assertTrue(saveRepository.saves.isEmpty())
        assertFalse(viewModel.restored.value)
    }

    @Test
    fun `a corrupt version content is a failure notice`() = runTest {
        val history = FakeHistory().apply {
            result = HistoryResult.Success(listOf(commit("abcdef1234", 10L, "sync")))
            contentResult = ContentResult.Corrupt("bad object")
        }
        val saveRepository = FakeSaveRepository()
        val viewModel = viewModel(history, saveRepository)
        viewModel.load()
        advanceUntilIdle()

        viewModel.requestRestore((viewModel.state.value as FileVersionsUiState.Versions).items.single())
        viewModel.confirmRestore()
        advanceUntilIdle()

        assertEquals(VersionsNotice.Failure("bad object"), viewModel.notice.value)
        assertTrue(saveRepository.saves.isEmpty())
    }

    @Test
    fun `a save error keeps the screen and shows the message`() = runTest {
        val history = FakeHistory().apply {
            result = HistoryResult.Success(listOf(commit("abcdef1234", 10L, "sync")))
            contentResult = ContentResult.Success("x".toByteArray())
        }
        val saveRepository = FakeSaveRepository().apply {
            outcome = SaveOutcome.Error(SaveErrorCode.PROVIDER_ERROR, "disk")
        }
        val viewModel = viewModel(history, saveRepository)
        viewModel.load()
        advanceUntilIdle()

        viewModel.requestRestore((viewModel.state.value as FileVersionsUiState.Versions).items.single())
        viewModel.confirmRestore()
        advanceUntilIdle()

        assertEquals(VersionsNotice.Failure("disk"), viewModel.notice.value)
        assertFalse(viewModel.restored.value)
    }

    @Test
    fun `reset recreates the history and reloads the list`() = runTest {
        val history = FakeHistory()
        val viewModel = viewModel(history)
        viewModel.load()
        advanceUntilIdle()
        val loadsBefore = history.historyCalls
        history.result = HistoryResult.Success(listOf(commit("abcdef1234", 10L, "init: baseline")))

        viewModel.resetHistory()
        advanceUntilIdle()

        assertEquals(1, history.resetCalls)
        assertEquals(loadsBefore + 1, history.historyCalls)
        assertEquals(
            listOf("init: baseline"),
            (viewModel.state.value as FileVersionsUiState.Versions).items.map { it.message },
        )
        assertTrue(eventNames().contains("ui.versions.reset"))
    }

    @Test
    fun `opening a version loads its text`() = runTest {
        val history = FakeHistory().apply {
            result = HistoryResult.Success(listOf(commit("abcdef1234", 10L, "sync")))
            contentResult = ContentResult.Success("* headline\n".toByteArray())
        }
        val viewModel = viewModel(history)
        viewModel.load()
        advanceUntilIdle()
        val item = (viewModel.state.value as FileVersionsUiState.Versions).items.single()

        viewModel.openVersion(item.hash, item)
        advanceUntilIdle()

        val content = viewModel.content.value as VersionContentState.Loaded
        assertEquals("* headline\n", content.text)
        assertEquals(item, content.item)
        assertTrue(eventNames().contains("ui.versions.version_open"))
    }

    @Test
    fun `a version without content shows the missing state`() = runTest {
        val history = FakeHistory().apply {
            result = HistoryResult.Success(listOf(commit("abcdef1234", 10L, "sync")))
            contentResult = ContentResult.Missing
        }
        val viewModel = viewModel(history)
        viewModel.load()
        advanceUntilIdle()

        viewModel.openVersion("abcdef1234")
        advanceUntilIdle()

        assertEquals(VersionContentState.Missing, viewModel.content.value)
    }

    @Test
    fun `the restore confirmation can be dismissed without writing`() = runTest {
        val history = FakeHistory().apply {
            result = HistoryResult.Success(listOf(commit("abcdef1234", 10L, "sync")))
        }
        val saveRepository = FakeSaveRepository()
        val viewModel = viewModel(history, saveRepository)
        viewModel.load()
        advanceUntilIdle()
        val item = (viewModel.state.value as FileVersionsUiState.Versions).items.single()

        viewModel.requestRestore(item)
        assertEquals(item, viewModel.confirmRestore.value)
        viewModel.dismissRestore()
        advanceUntilIdle()

        assertNull(viewModel.confirmRestore.value)
        assertTrue(saveRepository.saves.isEmpty())
    }

    @Test
    fun `the date text uses the local day-month-year format`() {
        // 2023-11-14T22:13:20Z
        assertEquals(
            "14.11.2023 22:13",
            versionDateText(1_700_000_000_000L, ZoneOffset.UTC),
        )
    }

    // --- helpers -----------------------------------------------------------

    private fun viewModel(
        history: FakeHistory,
        saveRepository: FakeSaveRepository = FakeSaveRepository(),
    ) = FileVersionsViewModel(
        relativePath = path,
        history = history,
        saveRepository = saveRepository,
        ioDispatcher = mainDispatcher,
        zone = ZoneOffset.UTC,
    )

    private fun commit(hash: String, timeMillis: Long, message: String) = CommitInfo(
        hash = hash,
        shortHash = hash.take(7),
        timeMillis = timeMillis,
        message = message,
    )

    private fun eventNames(): List<String> = log.recentRecords()
        .filterIsInstance<LogRecord.Event>()
        .map { it.name }

    private class FakeHistory(
        private val order: MutableList<String> = mutableListOf(),
    ) : VersionHistory {
        var status: HistoryStatus = HistoryStatus.AVAILABLE
        var result: HistoryResult = HistoryResult.Success(emptyList())
        var contentResult: ContentResult = ContentResult.Missing
        var resetResult: CommitResult = CommitResult.NothingToCommit

        val events: List<String> get() = order
        var lastLimit: Int? = null
        var historyCalls = 0
        var resetCalls = 0

        override suspend fun status(): HistoryStatus = status

        override suspend fun history(relativePath: String, limit: Int): HistoryResult {
            historyCalls += 1
            lastLimit = limit
            return result
        }

        override suspend fun content(relativePath: String, hash: String): ContentResult {
            order += "content"
            return contentResult
        }

        override suspend fun commitNowSync(trigger: String, message: String): CommitResult {
            order += "commit:$message"
            return CommitResult.NothingToCommit
        }

        override suspend fun resetHistory(): CommitResult {
            resetCalls += 1
            return resetResult
        }
    }

    private class FakeSaveRepository(
        private val order: MutableList<String> = mutableListOf(),
    ) : EditorSaveRepository {
        var outcome: SaveOutcome = SaveOutcome.Saved(
            SaveSuccess(
                relativePath = "notes.org",
                fingerprint = FileFingerprint.of(ByteArray(0)),
                revision = 1L,
                usedFallback = false,
            ),
        )
        val saves = mutableListOf<Pair<String, String>>()

        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            order += "save"
            saves += relativePath to String(bytes, Charsets.UTF_8)
            return outcome
        }

        override suspend fun resolve(
            conflict: SaveConflict,
            resolution: ConflictResolution,
            bytes: ByteArray,
        ): ConflictOutcome = error("not used")

        override suspend fun saveCopy(relativePath: String, bytes: ByteArray): ConflictOutcome =
            error("not used")
    }
}
