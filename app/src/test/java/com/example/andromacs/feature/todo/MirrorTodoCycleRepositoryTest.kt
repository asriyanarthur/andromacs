package com.example.andromacs.feature.todo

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
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.feature.editor.EditorSaveRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests of [MirrorTodoCycleRepository] (S-037 TC-4, T-204).
 *
 * The mirror is a real file tree in a temp folder ([MirrorStore] is pure
 * `java.io`, ADR-0009); the SAF side is a fake save repository. Parsing goes
 * through the Rust core, so the tests are skipped when the host library is not
 * built (as in `TestDocuments`).
 */
class MirrorTodoCycleRepositoryTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val rootId = "root-1"
    private val relativePath = "todo.org"

    private lateinit var mirrorStore: MirrorStore
    private val settings = FakeFolderSettingsRepository()
    private val save = FakeSaveRepository()
    private lateinit var repository: MirrorTodoCycleRepository

    @Before
    fun setUp() {
        assumeTrue(
            "the Rust core is not built — run ./scripts/build-rust.sh --host-only " +
                "(reason: ${NativeOrgParser.loadFailure ?: "the library file was not found"})",
            NativeOrgParser.isAvailable,
        )
        mirrorStore = MirrorStore(File(temporary.root, "mirror"))
        settings.settings = FolderSettings(folderUri = "content://docs", folderRootId = rootId)
        repository = MirrorTodoCycleRepository(
            settingsRepository = settings,
            mirrorStore = mirrorStore,
            saveRepository = save,
            keywords = { TodoKeywordSet.DEFAULT },
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    @Test
    fun `cycles TODO to the next keyword and writes one save`() = runTest {
        writeMirror(
            "* TODO Task [#A] :work:",
            "SCHEDULED: <2026-03-01 Sun>",
            "** DONE Child",
        )

        val outcome = repository.cycle(relativePath, headlineStartLine = 0)

        assertEquals(TodoCycleOutcome.Saved(from = "TODO", to = "NEXT"), outcome)
        assertEquals(1, save.calls)
        assertEquals(relativePath, save.lastPath)
        // FR-T3: only the keyword slot changes, the rest is byte-for-byte.
        val saved = save.lastBytes!!.decodeToString()
        assertEquals(
            listOf(
                "* NEXT Task [#A] :work:",
                "SCHEDULED: <2026-03-01 Sun>",
                "** DONE Child",
            ).joinToString("\n"),
            saved,
        )
    }

    @Test
    fun `a headline without a keyword gets the first active one`() = runTest {
        writeMirror("* Проект :работа:")

        val outcome = repository.cycle(relativePath, headlineStartLine = 0)

        assertEquals(TodoCycleOutcome.Saved(from = null, to = "TODO"), outcome)
        assertEquals("* TODO Проект :работа:", save.lastBytes!!.decodeToString())
    }

    @Test
    fun `last done keyword is removed`() = runTest {
        writeMirror("* CANCEL Задача")

        val outcome = repository.cycle(relativePath, headlineStartLine = 0)

        assertEquals(TodoCycleOutcome.Saved(from = "CANCEL", to = null), outcome)
        assertEquals("* Задача", save.lastBytes!!.decodeToString())
    }

    /**
     * T-232 (S-037 FR-T2 ред. M50, S-021 FR-11): the cycle order is the `all`
     * of the effective set of the FILE — `#+TODO: TODO NEXT | DONE CANCEL`
     * gives TODO→NEXT→DONE→CANCEL→removal, not the built-in order.
     */
    @Test
    fun `the cycle order comes from the file directive`() = runTest {
        val directive = "#+TODO: TODO NEXT | DONE CANCEL"
        writeMirror(directive, "* TODO Задача")
        assertEquals(
            TodoCycleOutcome.Saved(from = "TODO", to = "NEXT"),
            repository.cycle(relativePath, headlineStartLine = 1),
        )

        writeMirror(directive, "* NEXT Задача")
        assertEquals(
            TodoCycleOutcome.Saved(from = "NEXT", to = "DONE"),
            repository.cycle(relativePath, headlineStartLine = 1),
        )

        writeMirror(directive, "* DONE Задача")
        assertEquals(
            TodoCycleOutcome.Saved(from = "DONE", to = "CANCEL"),
            repository.cycle(relativePath, headlineStartLine = 1),
        )

        writeMirror(directive, "* CANCEL Задача")
        assertEquals(
            TodoCycleOutcome.Saved(from = "CANCEL", to = null),
            repository.cycle(relativePath, headlineStartLine = 1),
        )
        assertEquals("$directive\n* Задача", save.lastBytes!!.decodeToString())
    }

    /** A keyword outside the file's set is no keyword: the first active is set. */
    @Test
    fun `a keyword outside the file set gets the first active one`() = runTest {
        writeMirror("#+TODO: TODO NEXT | DONE CANCEL", "* CANCELLED Задача")

        val outcome = repository.cycle(relativePath, headlineStartLine = 1)

        // CANCELLED is not recognized by the file's set → part of the title.
        assertEquals(TodoCycleOutcome.Saved(from = null, to = "TODO"), outcome)
        assertEquals(
            "#+TODO: TODO NEXT | DONE CANCEL\n* TODO CANCELLED Задача",
            save.lastBytes!!.decodeToString(),
        )
    }

    /** Without a directive the configured fallback supplies the order. */
    @Test
    fun `without a directive the fallback set supplies the cycle order`() = runTest {
        val fallback = TodoKeywordSet(active = listOf("TODO", "NEXT"), done = listOf("DONE", "SHIPPED"))
        val custom = MirrorTodoCycleRepository(
            settingsRepository = settings,
            mirrorStore = mirrorStore,
            saveRepository = save,
            keywords = { fallback },
            ioDispatcher = Dispatchers.Unconfined,
        )
        writeMirror("* SHIPPED Задача")

        val outcome = custom.cycle(relativePath, headlineStartLine = 0)

        assertEquals(TodoCycleOutcome.Saved(from = "SHIPPED", to = null), outcome)
        assertEquals("* Задача", save.lastBytes!!.decodeToString())
    }

    @Test
    fun `unknown line is NOT_FOUND and nothing is written`() = runTest {
        writeMirror("* TODO Task")

        val outcome = repository.cycle(relativePath, headlineStartLine = 7)

        assertEquals(TodoCycleOutcome.Failed(TodoFailure.NOT_FOUND), outcome)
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

        val outcome = repository.cycle(relativePath, headlineStartLine = 0)

        assertEquals(TodoCycleOutcome.Failed(TodoFailure.MIRROR_STALE), outcome)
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

        val outcome = repository.cycle(relativePath, headlineStartLine = 0)

        assertEquals(TodoCycleOutcome.Failed(TodoFailure.CONFLICT), outcome)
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
