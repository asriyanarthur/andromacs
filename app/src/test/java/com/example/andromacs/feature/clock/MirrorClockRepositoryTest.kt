package com.example.andromacs.feature.clock

import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.FileStateUpdate
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.feature.editor.EditorSaveRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests of the S-052 global clock-out (S-052 TC-1): the mirror is a real
 * file tree, the SAF side is a fake save repository. No parser is involved —
 * `ClockEngine.clockOut` works on raw bytes.
 */
class MirrorClockRepositoryTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val rootId = "root-1"
    private lateinit var mirrorStore: MirrorStore
    private val settings = FakeFolderSettingsRepository()
    private val save = FakeSaveRepository()
    private lateinit var repository: MirrorClockRepository

    @Before
    fun setUp() {
        mirrorStore = MirrorStore(File(temporary.root, "mirror"))
        settings.settings = FolderSettings(folderUri = "content://docs", folderRootId = rootId)
        repository = MirrorClockRepository(
            settingsRepository = settings,
            mirrorStore = mirrorStore,
            saveRepository = save,
            now = { java.time.LocalDateTime.of(2026, 3, 10, 12, 30) },
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    @Test
    fun `clockOutAny closes the active clock in another file`() = runTest {
        writeMirror("a.org", "* Без отсчёта")
        writeMirror(
            "b.org",
            "* Задача",
            ":LOGBOOK:",
            "CLOCK: [2026-03-10 Tue 10:00]",
            ":END:",
        )

        val outcome = repository.clockOutAny()

        assertEquals(ClockOutcome.Saved, outcome)
        assertEquals("b.org", save.lastPath)
        val saved = save.lastBytes!!.decodeToString()
        assertTrue(saved, saved.contains("--[2026-03-10 Tue 12:30]"))
    }

    @Test
    fun `clockOutAny reports no active clock when every file is closed`() = runTest {
        writeMirror("a.org", "* Задача")
        writeMirror(
            "b.org",
            "* Задача",
            ":LOGBOOK:",
            "CLOCK: [2026-03-10 Tue 10:00]--[2026-03-10 Tue 11:00]",
            ":END:",
        )

        assertEquals(
            ClockOutcome.Failed(ClockFailure.NO_ACTIVE_CLOCK),
            repository.clockOutAny(),
        )
        assertEquals(0, save.calls)
    }

    @Test
    fun `clockOutAny reports a broken logbook without an active clock`() = runTest {
        writeMirror("a.org", "* Задача", ":LOGBOOK:", "CLOCK: [2026-03-10 Tue 10:00]--[2026-03-10 Tue 11:00]")

        assertEquals(
            ClockOutcome.Failed(ClockFailure.MALFORMED_LOGBOOK),
            repository.clockOutAny(),
        )
        assertEquals(0, save.calls)
    }

    @Test
    fun `clockOutAny refuses an active clock inside a broken logbook`() = runTest {
        writeMirror("a.org", "* Задача", ":LOGBOOK:", "CLOCK: [2026-03-10 Tue 10:00]")

        assertEquals(
            ClockOutcome.Failed(ClockFailure.MALFORMED_LOGBOOK),
            repository.clockOutAny(),
        )
        assertEquals(0, save.calls)
    }

    @Test
    fun `clockOutAny reports a save conflict and does not touch the file`() = runTest {
        writeMirror("b.org", "* Задача", ":LOGBOOK:", "CLOCK: [2026-03-10 Tue 10:00]", ":END:")
        save.outcome = SaveOutcome.Conflict(
            SaveConflict(
                relativePath = "b.org",
                manifestFingerprint = null,
                externalFingerprint = FileFingerprint.of(ByteArray(0)),
            ),
        )

        assertEquals(
            ClockOutcome.Failed(ClockFailure.CONFLICT),
            repository.clockOutAny(),
        )
        assertEquals(1, save.calls)
    }

    @Test
    fun `clockOutAny refuses a stale mirror buffer with an active clock`() = runTest {
        val original = "* Задача\n:LOGBOOK:\nCLOCK: [2026-03-10 Tue 10:00]\n:END:\n"
        writeMirror("b.org", "* Задача", ":LOGBOOK:", "CLOCK: [2026-03-10 Tue 10:00]", ":END:")
        // The manifest still tracks the original bytes; the mirror file drifted.
        mirrorStore.writeAtomically(rootId, "b.org", (original + "drift\n").toByteArray())

        assertEquals(
            ClockOutcome.Failed(ClockFailure.MIRROR_STALE),
            repository.clockOutAny(),
        )
        assertEquals(0, save.calls)
    }

    @Test
    fun `clockOutAny closes the first active clock by path order`() = runTest {
        writeMirror("b.org", "* B", ":LOGBOOK:", "CLOCK: [2026-03-10 Tue 10:00]", ":END:")
        writeMirror("c.org", "* C", ":LOGBOOK:", "CLOCK: [2026-03-10 Tue 10:05]", ":END:")

        assertEquals(ClockOutcome.Saved, repository.clockOutAny())
        assertEquals("b.org", save.lastPath)
        assertEquals(1, save.calls)
    }

    private fun writeMirror(relativePath: String, vararg lines: String) {
        val bytes = lines.joinToString("\n").toByteArray()
        mirrorStore.writeAtomically(rootId, relativePath, bytes)
        FileStateStore(mirrorStore, rootId).upsert(
            listOf(
                FileStateUpdate(
                    relativePath = relativePath,
                    fingerprint = FileFingerprint.of(bytes),
                    syncedAtEpochMillis = 0L,
                ),
            ),
        )
    }

    private class FakeSaveRepository(
        var outcome: SaveOutcome = SaveOutcome.Saved(
            SaveSuccess(
                relativePath = "b.org",
                fingerprint = FileFingerprint.of("".toByteArray()),
                revision = 1,
                usedFallback = false,
            ),
        ),
    ) : EditorSaveRepository {

        var calls: Int = 0
            private set
        var lastPath: String? = null
            private set
        var lastBytes: ByteArray? = null
            private set

        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            calls++
            lastPath = relativePath
            lastBytes = bytes
            return outcome
        }

        override suspend fun resolve(
            conflict: SaveConflict,
            resolution: ConflictResolution,
            bytes: ByteArray,
        ): ConflictOutcome = error("not used")
    }

    private class FakeFolderSettingsRepository : FolderSettingsRepository {

        var settings: FolderSettings = FolderSettings()

        override suspend fun readFolderSettings(): FolderSettings = settings

        override suspend fun saveFolder(uri: String, rootId: String?) = Unit

        override suspend fun writeLastScanAt(epochMillis: Long) = Unit

        override suspend fun writeMirrorEnabled(enabled: Boolean) = Unit

        override suspend fun writeEmacsEngineEnabled(enabled: Boolean) = Unit

        override suspend fun writeEmacsEngineCommand(command: String?) = Unit

        override suspend fun writeTodoKeywords(keywords: String?) = Unit
        override suspend fun writeTagsExcludeFromInheritance(value: String?) = Unit

        override suspend fun writeGitHistoryEnabled(enabled: Boolean) = Unit

        override suspend fun writeFontSize(size: FontSize) = Unit

        override suspend fun writeEmacsBlockCursor(enabled: Boolean) = Unit

        override suspend fun writeTruncateLines(enabled: Boolean) = Unit
    }
}
