package com.example.andromacs.core.index

import androidx.room.Room
import com.example.andromacs.core.database.AppDatabase
import com.example.andromacs.core.database.RoomAgendaRepository
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileState
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.FileStateUpdate
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.mirror.TrackedFile
import com.example.andromacs.core.io.save.ExternalWriteResult
import com.example.andromacs.core.io.save.SaveExternalFile
import com.example.andromacs.core.io.save.SaveMirror
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SavePipeline
import com.example.andromacs.core.io.save.SaveStateStore
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The **in-app edit** chain: save → manifest → index → agenda (T-129).
 *
 * This is the path of the user's scenario: the agenda → a task from the past →
 * the date is changed and saved → back to the agenda, where the task must
 * appear under «Сегодня».
 *
 * The save is done with the pure [SavePipeline] — the same class
 * `SafSavePipeline` delegates to — with the real manifest ([FileStateStore])
 * and the real mirror ([MirrorStore]); only the SAF document is faked. The
 * index pass is the real [SafOrgIndexer] (what the `IndexWorker` runs).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class AgendaEditChainTest {

    private lateinit var database: AppDatabase
    private lateinit var mirrorStore: MirrorStore
    private lateinit var mirrorRoot: File

    private val rootId = "primary:Org"
    private val today = LocalDate.of(2026, 11, 13)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java,
        )
        .allowMainThreadQueries()
        .build()
        mirrorRoot = File.createTempFile("andromacs-mirror", "")
        mirrorRoot.delete()
        mirrorRoot.mkdirs()
        mirrorStore = MirrorStore(mirrorRoot)
    }

    @After
    fun tearDown() {
        database.close()
        mirrorRoot.deleteRecursively()
    }

    @Test
    fun `the agenda follows an in-app edit of the scheduled date`() = runTest {
        // The task as it was: scheduled for the 8th, i.e. in the past.
        val before = "* TODO пауербанк :waiting:\nSCHEDULED: <2026-11-08 Sun>\n".toByteArray()
        val external = FakeExternalFile(before)
        syncToMirror(external.currentBytes())

        indexer().index()

        val overdue = agendaRepository().load(today)
        assertEquals(listOf("пауербанк"), overdue.overdue.map { it.headline })
        assertTrue(overdue.today.isEmpty())

        // The user changes the date to today and saves (the editor's path).
        val after = "* TODO пауербанк :waiting:\nSCHEDULED: <2026-11-13 Fri>\n".toByteArray()
        val outcome = savePipeline(external).save("home.org", after)
        assertTrue("save failed: $outcome", outcome is SaveOutcome.Saved)

        // The index pass the save triggered (IndexWorker).
        indexer().index()

        val groups = agendaRepository().load(today)
        assertEquals(emptyList<String>(), groups.overdue.map { it.headline })
        assertEquals(listOf("пауербанк"), groups.today.map { it.headline })
    }

    @Test
    fun `the index pass after the save sees the new content`() = runTest {
        val before = "* TODO пауербанк :waiting:\nSCHEDULED: <2026-11-08 Sun>\n".toByteArray()
        val external = FakeExternalFile(before)
        syncToMirror(external.currentBytes())
        indexer().index()

        val after = "* TODO пауербанк :waiting:\nSCHEDULED: <2026-11-13 Fri>\n".toByteArray()
        savePipeline(external).save("home.org", after)

        val manifest = FileStateStore(mirrorStore, rootId).load()
        assertEquals(
            FileFingerprint.of(after).sha256Hex,
            manifest["home.org"]?.fingerprint?.sha256Hex,
        )

        val result = indexer().index()

        assertEquals("the file must be re-indexed, not skipped", 1, result.indexed)
        assertEquals(emptyList<String>(), result.errors.map { it.message })
        assertEquals(
            "<2026-11-13 Fri>",
            database.indexDao().getHeadlinesByFile("home.org").first().plannedDate,
        )
    }

    /** The mirror as the SAF sync leaves it: the file plus the manifest entry. */
    private fun syncToMirror(bytes: ByteArray) {
        mirrorStore.writeAtomically(rootId, "home.org", bytes)
        FileStateStore(mirrorStore, rootId).upsert(
            listOf(
                FileStateUpdate(
                    relativePath = "home.org",
                    fingerprint = FileFingerprint.of(bytes),
                    syncedAtEpochMillis = 1L,
                ),
            ),
        )
    }

    /** The save pipeline exactly as `SafSavePipeline` builds it. */
    private fun savePipeline(external: FakeExternalFile): SavePipeline {
        val stateStore = FileStateStore(mirrorStore, rootId)
        return SavePipeline(
            stateStore = object : SaveStateStore {
                override fun load(): FileState = stateStore.load()

                override fun upsert(update: FileStateUpdate): TrackedFile =
                    stateStore.upsert(listOf(update)).files[update.relativePath]
                        ?: error("Manifest did not record ${update.relativePath}")
            },
            mirror = object : SaveMirror {
                override fun write(relativePath: String, bytes: ByteArray) {
                    mirrorStore.writeAtomically(rootId, relativePath, bytes)
                }
            },
            external = external,
        )
    }

    private fun indexer() = SafOrgIndexer(
        settingsRepository = settings(),
        mirrorStore = mirrorStore,
        indexDao = database.indexDao(),
    )

    private fun agendaRepository() = RoomAgendaRepository(dao = database.indexDao())

    private fun settings() = object : FolderSettingsRepository {
        override suspend fun readFolderSettings(): FolderSettings = FolderSettings(
            folderUri = "content://tree/test",
            folderRootId = rootId,
        )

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

    /** The SAF document: the bytes the provider holds. */
    private class FakeExternalFile(
        private var bytes: ByteArray,
    ) : SaveExternalFile {

        fun currentBytes(): ByteArray = bytes

        override fun currentFingerprint(): FileFingerprint? =
            FileFingerprint.of(bytes)

        override fun readCurrentBytes(): ByteArray? = bytes

        override fun write(bytes: ByteArray): ExternalWriteResult {
            this.bytes = bytes
            return ExternalWriteResult(usedFallback = false)
        }

        override fun create(bytes: ByteArray): ExternalWriteResult {
            this.bytes = bytes
            return ExternalWriteResult(usedFallback = false)
        }

        override fun copyExists(fileName: String): Boolean = false

        override fun createCopy(fileName: String, bytes: ByteArray): String = fileName
    }
}
