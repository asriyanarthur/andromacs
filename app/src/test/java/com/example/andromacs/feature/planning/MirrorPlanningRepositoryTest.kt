package com.example.andromacs.feature.planning

import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.FileStateUpdate
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.parser.NativeOrgParser
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.feature.editor.EditorSaveRepository
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests of [MirrorPlanningRepository] (S-038 TC-4, T-210).
 *
 * The mirror is a real file tree in a temp folder ([MirrorStore] is pure
 * `java.io`, ADR-0009); the SAF side is a fake save repository. Parsing goes
 * through the Rust core, so the tests are skipped when the host library is not
 * built (as in `MirrorTodoCycleRepositoryTest`).
 */
class MirrorPlanningRepositoryTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val rootId = "root-1"
    private val relativePath = "todo.org"
    private val date = LocalDate.of(2026, 11, 20)

    private lateinit var mirrorStore: MirrorStore
    private val settings = FakeFolderSettingsRepository()
    private val save = FakeSaveRepository()
    private lateinit var repository: MirrorPlanningRepository

    @Before
    fun setUp() {
        assumeTrue(
            "the Rust core is not built — run ./scripts/build-rust.sh --host-only " +
                "(reason: ${NativeOrgParser.loadFailure ?: "the library file was not found"})",
            NativeOrgParser.isAvailable,
        )
        mirrorStore = MirrorStore(File(temporary.root, "mirror"))
        settings.settings = FolderSettings(folderUri = "content://docs", folderRootId = rootId)
        repository = MirrorPlanningRepository(
            settingsRepository = settings,
            mirrorStore = mirrorStore,
            saveRepository = save,
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    @Test
    fun `sets the scheduled date and writes one save`() = runTest {
        writeMirror(
            "* TODO Task",
            "Body.",
            "** Child",
        )

        val outcome = repository.setPlanning(
            relativePath,
            headlineStartLine = 0,
            type = PlanningDate.Type.SCHEDULED,
            date = date,
        )

        assertEquals(PlanningOutcome.Saved(date), outcome)
        assertEquals(1, save.calls)
        assertEquals(relativePath, save.lastPath)
        assertEquals(
            listOf(
                "* TODO Task",
                "SCHEDULED: <2026-11-20 Fri>",
                "Body.",
                "** Child",
            ).joinToString("\n"),
            save.lastBytes!!.decodeToString(),
        )
    }

    @Test
    fun `replaces an existing date of the same type`() = runTest {
        writeMirror(
            "* TODO Task",
            "SCHEDULED: <2026-11-01 Sun>",
        )

        val outcome = repository.setPlanning(
            relativePath,
            headlineStartLine = 0,
            type = PlanningDate.Type.SCHEDULED,
            date = date,
        )

        assertEquals(PlanningOutcome.Saved(date), outcome)
        assertEquals(
            listOf(
                "* TODO Task",
                "SCHEDULED: <2026-11-20 Fri>",
            ).joinToString("\n"),
            save.lastBytes!!.decodeToString(),
        )
    }

    @Test
    fun `a null date removes the entry`() = runTest {
        writeMirror(
            "* TODO Task",
            "DEADLINE: <2026-11-20 Fri>",
            "Body.",
        )

        val outcome = repository.setPlanning(
            relativePath,
            headlineStartLine = 0,
            type = PlanningDate.Type.DEADLINE,
            date = null,
        )

        assertEquals(PlanningOutcome.Saved(null), outcome)
        assertEquals(
            listOf("* TODO Task", "Body.").joinToString("\n"),
            save.lastBytes!!.decodeToString(),
        )
    }

    @Test
    fun `unknown line is NOT_FOUND and nothing is written`() = runTest {
        writeMirror("* TODO Task")

        val outcome = repository.setPlanning(
            relativePath,
            headlineStartLine = 7,
            type = PlanningDate.Type.SCHEDULED,
            date = date,
        )

        assertEquals(PlanningOutcome.Failed(PlanningFailure.NOT_FOUND), outcome)
        assertEquals(0, save.calls)
    }

    @Test
    fun `a stale mirror is MIRROR_STALE and nothing is written`() = runTest {
        writeMirror("* TODO Task")
        // The file changed after the manifest was written (external edit).
        mirrorStore.writeAtomically(
            rootId,
            relativePath,
            "* TODO Task changed externally".toByteArray(),
        )

        val outcome = repository.setPlanning(
            relativePath,
            headlineStartLine = 0,
            type = PlanningDate.Type.SCHEDULED,
            date = date,
        )

        assertEquals(PlanningOutcome.Failed(PlanningFailure.MIRROR_STALE), outcome)
        assertEquals(0, save.calls)
    }

    @Test
    fun `a save conflict is CONFLICT`() = runTest {
        writeMirror("* TODO Task")
        save.outcome = SaveOutcome.Conflict(
            SaveConflict(
                relativePath = relativePath,
                manifestFingerprint = null,
                externalFingerprint = FileFingerprint.of("* TODO other".toByteArray()),
            ),
        )

        val outcome = repository.setPlanning(
            relativePath,
            headlineStartLine = 0,
            type = PlanningDate.Type.DEADLINE,
            date = date,
        )

        assertEquals(PlanningOutcome.Failed(PlanningFailure.CONFLICT), outcome)
    }

    /** Writes [lines] to the mirror and records their fingerprint. */
    private fun writeMirror(vararg lines: String) {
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
                relativePath = "todo.org",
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
