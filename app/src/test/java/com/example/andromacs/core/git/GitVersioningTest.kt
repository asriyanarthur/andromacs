package com.example.andromacs.core.git

import com.example.andromacs.core.io.mirror.rootIdToDirName
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.logging.TimingOutcome
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests for [GitVersioning] (S-035 TC-2, T-193).
 *
 * Real JGit repositories in a temp directory, a fake settings repository and
 * the coroutines test scheduler for the 30 s debounce. No Android types here:
 * the service takes `filesDir` and the settings interface directly.
 *
 * ⚠️ These tests live in `:app`, so they run only with an Android SDK
 * (`:app:testDebugUnitTest`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GitVersioningTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val rootId = "primary:Org"

    private lateinit var filesDir: File
    private lateinit var mirrorRoot: File
    private lateinit var settings: FakeSettingsRepository
    private lateinit var log: EventLog

    @Before
    fun setUp() {
        AppLog.reset()
        log = EventLog()
        AppLog.install(log)

        filesDir = temporaryFolder.newFolder("files")
        val dirName = requireNotNull(rootIdToDirName(rootId))
        mirrorRoot = File(filesDir, "mirror/$dirName")
        assertTrue(mirrorRoot.mkdirs())
        settings = FakeSettingsRepository(
            FolderSettings(folderUri = "content://tree", folderRootId = rootId),
        )
    }

    @After
    fun tearDown() {
        AppLog.reset()
    }

    @Test
    fun `a burst of saves becomes one commit after the debounce`() = runTest {
        val versioning = gitVersioning()

        write("a.org", "* a\n")
        versioning.onSaved(rootId, "a.org")
        write("b.org", "* b\n")
        versioning.onSaved(rootId, "b.org")
        write("c.org", "* c\n")
        versioning.onSaved(rootId, "c.org")

        advanceTimeBy(29_000)
        runCurrent()
        assertTrue(commits(versioning, "a.org").isEmpty())

        advanceTimeBy(2_000)
        runCurrent()

        val saved = commits(versioning, "a.org")
        assertEquals(1, saved.size)
        assertEquals("save: a.org, b.org, c.org", saved.single().message)
        // The perf record carries the trigger (FR-I).
        val timings = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .filter { it.name == "perf.git.commit" }
        assertEquals("save", timings.single().attributes["trigger"])
        assertEquals(TimingOutcome.SUCCESS, timings.single().outcome)
    }

    @Test
    fun `a failed commit records perf outcome failure and keeps the git error`() = runTest {
        // T-345: commitAll reports failure as a value (FR-H: never throws
        // upstream) — the perf journal must not record it as success.
        val failing = object : GitHistory {
            override fun commitAll(message: String): CommitResult =
                CommitResult.Failed("JGitInternalException: Exception caught during execution of add command")

            override fun history(relativePath: String, limit: Int): HistoryResult =
                HistoryResult.Success(emptyList())

            override fun content(relativePath: String, commitHash: String): ContentResult =
                ContentResult.Missing

            override fun reset(): CommitResult = CommitResult.NothingToCommit

            override fun close() {}
        }
        val versioning = gitVersioning(historyFactory = { _, _ -> failing })

        versioning.onSynced(rootId)
        runCurrent()

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .single { it.name == "perf.git.commit" }
        assertEquals(TimingOutcome.FAILURE, timing.outcome)
        assertTrue(
            "git.error journal line must be preserved",
            log.recentRecords().filterIsInstance<LogRecord.Event>().any { it.name == "git.error" },
        )
    }

    @Test
    fun `nothing to commit records perf outcome success`() = runTest {
        // m-6 (ревью P-007): ветка NothingToCommit маппера — SUCCESS.
        val versioning = gitVersioning(historyFactory = { _, _ -> stubHistory(CommitResult.NothingToCommit) })

        versioning.onSynced(rootId)
        runCurrent()

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .single { it.name == "perf.git.commit" }
        assertEquals(TimingOutcome.SUCCESS, timing.outcome)
    }

    @Test
    fun `a corrupt repository records perf outcome failure and the git error`() = runTest {
        // m-6 (ревью P-007): ветка Corrupt маппера — FAILURE + git.error.
        val versioning = gitVersioning(
            historyFactory = { _, _ -> stubHistory(CommitResult.Corrupt("repository is damaged")) },
        )

        versioning.onSynced(rootId)
        runCurrent()

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .single { it.name == "perf.git.commit" }
        assertEquals(TimingOutcome.FAILURE, timing.outcome)
        assertTrue(
            log.recentRecords().filterIsInstance<LogRecord.Event>().any { it.name == "git.error" },
        )
    }

    /** m-6: fake history с заданным результатом commitAll (остальное — заглушки). */
    private fun stubHistory(commitResult: CommitResult): GitHistory = object : GitHistory {
        override fun commitAll(message: String): CommitResult = commitResult
        override fun history(relativePath: String, limit: Int): HistoryResult =
            HistoryResult.Success(emptyList())
        override fun content(relativePath: String, commitHash: String): ContentResult =
            ContentResult.Missing
        override fun reset(): CommitResult = CommitResult.NothingToCommit
        override fun close() {}
    }

    @Test
    fun `a failed reset records perf outcome failure`() = runTest {
        // T-346 (m-5): resetHistory reports failure as a value (FR-H) — the
        // perf record of the reset path must not be success.
        val versioning = gitVersioning(
            historyFactory = { _, _ -> FakeHistory(resetResult = CommitResult.Failed("boom")) },
        )

        val reset = versioning.resetHistory()
        assertTrue("expected Failed, got $reset", reset is CommitResult.Failed)

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .single { it.name == "perf.git.commit" }
        assertEquals("reset", timing.attributes["trigger"])
        assertEquals(TimingOutcome.FAILURE, timing.outcome)
        assertTrue(
            log.recentRecords().filterIsInstance<LogRecord.Event>().any { it.name == "git.error" },
        )
    }

    @Test
    fun `a failed history lookup records perf outcome failure`() = runTest {
        // T-346: perf.git.history follows the returned value.
        val versioning = gitVersioning(
            historyFactory = { _, _ -> FakeHistory(historyResult = HistoryResult.Corrupt("damaged")) },
        )

        assertTrue(versioning.history("notes.org") is HistoryResult.Corrupt)

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .single { it.name == "perf.git.history" }
        assertEquals("history", timing.attributes["operation"])
        assertEquals(TimingOutcome.FAILURE, timing.outcome)
    }

    @Test
    fun `a failed content lookup records perf outcome failure`() = runTest {
        // T-346: perf.git.content follows the returned value.
        val versioning = gitVersioning(
            historyFactory = { _, _ -> FakeHistory(contentResult = ContentResult.Failed("boom")) },
        )

        assertTrue(versioning.content("notes.org", "HEAD") is ContentResult.Failed)

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .single { it.name == "perf.git.content" }
        assertEquals("content", timing.attributes["operation"])
        assertEquals(TimingOutcome.FAILURE, timing.outcome)
    }

    @Test
    fun `a commit skipped because the history is off is not a failure`() = runTest {
        // T-346 (AC-2): history off is a no-op by design — success, no error.
        settings.settings = settings.settings.copy(gitHistoryEnabled = false)
        val versioning = gitVersioning()

        versioning.onSynced(rootId)
        runCurrent()

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .single { it.name == "perf.git.commit" }
        assertEquals(TimingOutcome.SUCCESS, timing.outcome)
        assertTrue(log.recentRecords().filterIsInstance<LogRecord.Event>().isEmpty())
    }

    @Test
    fun `a repository that cannot be opened records perf outcome failure`() = runTest {
        // T-346 (AC-2): an open error is a failure of the requested commit,
        // not a no-op — the perf record agrees with the git.error line.
        val versioning = gitVersioning(
            historyFactory = { _, _ -> error("cannot open") },
        )

        assertEquals(null, versioning.commitNowSync("sync", "sync"))

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .single { it.name == "perf.git.commit" }
        assertEquals(TimingOutcome.FAILURE, timing.outcome)
        val error = log.recentRecords().filterIsInstance<LogRecord.Event>()
            .single { it.name == "git.error" }
        assertEquals("open", error.attributes["operation"])
    }

    @Test
    fun `unreadable settings record perf outcome failure for the commit`() = runTest {
        // T-346 (AC-2): same for a settings read error. The sync path starts a
        // commit attempt without reading settings first, unlike commitNowSync.
        settings.failReads = true
        val versioning = gitVersioning()

        versioning.onSynced(rootId)
        runCurrent()

        val timing = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .single { it.name == "perf.git.commit" }
        assertEquals(TimingOutcome.FAILURE, timing.outcome)
        val error = log.recentRecords().filterIsInstance<LogRecord.Event>()
            .single { it.name == "git.error" }
        assertEquals("settings", error.attributes["operation"])
    }

    @Test
    fun `unavailable history reports failure for lookups and reset`() = runTest {
        // T-346 (ревью F-2): the read/repair API answers Failed as a value when
        // the history is unavailable — the perf records follow the value.
        settings.settings = settings.settings.copy(gitHistoryEnabled = false)
        val versioning = gitVersioning()

        assertTrue(versioning.history("notes.org") is HistoryResult.Failed)
        assertTrue(versioning.content("notes.org", "HEAD") is ContentResult.Failed)
        assertTrue(versioning.resetHistory() is CommitResult.Failed)

        val timings = log.recentRecords().filterIsInstance<LogRecord.Timing>()
        assertEquals(
            listOf("perf.git.history", "perf.git.content", "perf.git.commit"),
            timings.map { it.name },
        )
        assertTrue(timings.all { it.outcome == TimingOutcome.FAILURE })
        // Unavailable by design is not an error event.
        assertTrue(log.recentRecords().filterIsInstance<LogRecord.Event>().isEmpty())
    }

    /** T-346: fake history with a programmable result for every operation. */
    private class FakeHistory(
        val commitResult: CommitResult = CommitResult.NothingToCommit,
        val historyResult: HistoryResult = HistoryResult.Success(emptyList()),
        val contentResult: ContentResult = ContentResult.Missing,
        val resetResult: CommitResult = CommitResult.NothingToCommit,
    ) : GitHistory {
        override fun commitAll(message: String): CommitResult = commitResult
        override fun history(relativePath: String, limit: Int): HistoryResult = historyResult
        override fun content(relativePath: String, commitHash: String): ContentResult = contentResult
        override fun reset(): CommitResult = resetResult
        override fun close() {}
    }

    @Test
    fun `flush commits a pending save batch immediately`() = runTest {
        val versioning = gitVersioning()

        write("notes.org", "* v1\n")
        versioning.onSaved(rootId, "notes.org")

        versioning.flush()
        runCurrent()

        val saved = commits(versioning, "notes.org")
        assertEquals(1, saved.size)
        assertEquals("save: notes.org", saved.single().message)

        // The debounce was consumed: nothing more appears after 30 s.
        advanceTimeBy(31_000)
        runCurrent()
        assertEquals(1, commits(versioning, "notes.org").size)
    }

    @Test
    fun `a sync commits immediately and drops the pending debounce`() = runTest {
        val versioning = gitVersioning()

        write("notes.org", "* v1\n")
        versioning.onSaved(rootId, "notes.org")
        versioning.onSynced(rootId)
        runCurrent()

        val saved = commits(versioning, "notes.org")
        assertEquals(1, saved.size)
        assertEquals("sync", saved.single().message)

        advanceTimeBy(31_000)
        runCurrent()
        assertEquals(1, commits(versioning, "notes.org").size)
    }

    @Test
    fun `a sync without changes creates no commit`() = runTest {
        val versioning = gitVersioning()

        write("notes.org", "* v1\n")
        versioning.onSynced(rootId)
        versioning.onSynced(rootId)
        runCurrent()

        assertEquals(1, commits(versioning, "notes.org").size)
    }

    @Test
    fun `a disabled git history creates no commits`() = runTest {
        settings.settings = settings.settings.copy(gitHistoryEnabled = false)
        val versioning = gitVersioning()

        write("notes.org", "* v1\n")
        versioning.onSaved(rootId, "notes.org")
        versioning.flush()
        versioning.onSynced(rootId)
        runCurrent()

        assertNoCommits(versioning)
        // Nothing was recorded as a git failure either: the feature is simply off.
        assertTrue(log.recentRecords().filterIsInstance<LogRecord.Event>().isEmpty())
    }

    @Test
    fun `a disabled mirror creates no commits`() = runTest {
        settings.settings = settings.settings.copy(mirrorEnabled = false)
        val versioning = gitVersioning()

        write("notes.org", "* v1\n")
        versioning.onSaved(rootId, "notes.org")
        versioning.flush()
        versioning.onSynced(rootId)
        runCurrent()

        assertNoCommits(versioning)
    }

    @Test
    fun `the save message keeps three paths and summarises the rest`() = runTest {
        val versioning = gitVersioning()

        val paths = listOf("a.org", "b.org", "c.org", "d.org", "e.org")
        paths.forEach { path ->
            write(path, "* ${path}\n")
            versioning.onSaved(rootId, path)
        }
        versioning.flush()
        runCurrent()

        val saved = commits(versioning, "a.org")
        assertEquals(1, saved.size)
        assertEquals("save: a.org, b.org, c.org … +2", saved.single().message)
    }

    @Test
    fun `a corrupt repository is journaled and never thrown`() = runTest {
        val versioning = gitVersioning()

        write("notes.org", "* v1\n")
        val first = versioning.commitNowSync("save", "save: notes.org")
        assertTrue("expected a commit, got $first", first is CommitResult.Committed)

        val dirName = requireNotNull(rootIdToDirName(rootId))
        File(filesDir, "git/$dirName/HEAD").writeText("garbage\n")

        val broken = versioning.commitNowSync("sync", "sync")
        assertTrue("expected Corrupt, got $broken", broken is CommitResult.Corrupt)

        val error = log.recentRecords().filterIsInstance<LogRecord.Event>()
            .single { it.name == "git.error" }
        assertEquals("commit", error.attributes["operation"])
        assertTrue(error.attributes["reason"].orEmpty().isNotBlank())

        // Preparation for T-194: the UI can still ask, and gets a sealed error.
        assertTrue(versioning.history("notes.org") is HistoryResult.Corrupt)

        // "Сбросить историю" recovers (FR-H).
        val reset = versioning.resetHistory()
        assertTrue("expected a baseline commit, got $reset", reset is CommitResult.Committed)
        val recovered = commits(versioning, "notes.org")
        assertEquals(1, recovered.size)
        assertEquals("init: baseline", recovered.single().message)

        // T-346: every perf record follows the returned value on the real path —
        // commit, failed commit, reset; the corrupt and the recovered lookups.
        val commitTimings = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .filter { it.name == "perf.git.commit" }
        assertEquals(
            listOf(TimingOutcome.SUCCESS, TimingOutcome.FAILURE, TimingOutcome.SUCCESS),
            commitTimings.map { it.outcome },
        )
        val historyTimings = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .filter { it.name == "perf.git.history" }
        assertEquals(
            listOf(TimingOutcome.FAILURE, TimingOutcome.SUCCESS),
            historyTimings.map { it.outcome },
        )
    }

    @Test
    fun `history and content expose previous versions`() = runTest {
        val versioning = gitVersioning()

        write("notes.org", "* v1\n")
        versioning.onSynced(rootId)
        runCurrent()
        write("notes.org", "* v2\n")
        versioning.onSynced(rootId)
        runCurrent()

        val history = commits(versioning, "notes.org")
        assertEquals(2, history.size)
        assertEquals("sync", history.first().message)

        val older = history.last()
        val content = versioning.content("notes.org", older.hash)
        assertTrue("expected content, got $content", content is ContentResult.Success)
        assertEquals(
            "* v1\n",
            (content as ContentResult.Success).bytes.toString(Charsets.UTF_8),
        )

        val missing = versioning.content("missing.org", older.hash)
        assertTrue("expected Missing, got $missing", missing is ContentResult.Missing)
        // T-346: Missing is an answer, not an error.
        val contentTimings = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .filter { it.name == "perf.git.content" }
        assertEquals(listOf(TimingOutcome.SUCCESS, TimingOutcome.SUCCESS), contentTimings.map { it.outcome })
    }

    private fun TestScope.gitVersioning(
        historyFactory: ((java.nio.file.Path, java.nio.file.Path) -> GitHistory)? = null,
    ): GitVersioning {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        return GitVersioning(
            filesDir = filesDir,
            settingsRepository = settings,
            scope = backgroundScope,
            ioDispatcher = dispatcher,
            historyFactory = historyFactory ?: { gitDir, workTree -> JGitHistory.open(gitDir, workTree) },
        )
    }

    private fun write(relativePath: String, text: String) {
        val target = File(mirrorRoot, relativePath)
        target.parentFile?.mkdirs()
        target.writeText(text)
    }

    private suspend fun commits(versioning: GitVersioning, path: String): List<CommitInfo> {
        val result = versioning.history(path, 50)
        assertTrue("expected history, got $result", result is HistoryResult.Success)
        return (result as HistoryResult.Success).commits
    }

    /**
     * History is unavailable (a `Failed` result) or genuinely empty — either
     * way no commit was created.
     */
    private suspend fun assertNoCommits(versioning: GitVersioning) {
        val result = versioning.history("notes.org", 50)
        val commits = (result as? HistoryResult.Success)?.commits.orEmpty()
        assertTrue("unexpected commits: $result", commits.isEmpty())
        val dirName = requireNotNull(rootIdToDirName(rootId))
        assertTrue(
            "the gitdir must not be created",
            !File(filesDir, "git/$dirName").exists(),
        )
    }

    private class FakeSettingsRepository(
        var settings: FolderSettings = FolderSettings(),
        /** T-346: makes every read throw, like an unreadable DataStore. */
        var failReads: Boolean = false,
    ) : FolderSettingsRepository {

        override suspend fun readFolderSettings(): FolderSettings {
            check(!failReads) { "settings are unreadable" }
            return settings
        }

        override suspend fun saveFolder(uri: String, rootId: String?) {
            settings = settings.copy(folderUri = uri, folderRootId = rootId, lastScanAt = null)
        }

        override suspend fun writeLastScanAt(epochMillis: Long) {
            settings = settings.copy(lastScanAt = epochMillis)
        }

        override suspend fun writeMirrorEnabled(enabled: Boolean) {
            settings = settings.copy(mirrorEnabled = enabled)
        }

        override suspend fun writeTodoKeywords(keywords: String?) {
            settings = settings.copy(todoKeywords = keywords)
        }

        override suspend fun writeTagsExcludeFromInheritance(value: String?) {
            settings = settings.copy(tagsExcludeFromInheritance = value)
        }

        override suspend fun writeGitHistoryEnabled(enabled: Boolean) {
            settings = settings.copy(gitHistoryEnabled = enabled)
        }

        override suspend fun writeFontSize(size: FontSize) {
            settings = settings.copy(fontSize = size)
        }

        override suspend fun writeEmacsBlockCursor(enabled: Boolean) {
            settings = settings.copy(emacsBlockCursor = enabled)
        }

        override suspend fun writeTruncateLines(enabled: Boolean) {
            settings = settings.copy(truncateLines = enabled)
        }
    }
}
