package com.example.andromacs.feature.occur

import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.FileStateUpdate
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.feature.editor.EditorSaveRepository
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * S-065 FR-5 (T-368): the production [OccurEditFileStore] — the mirror is a
 * real file tree in a temp folder ([MirrorStore] is pure `java.io`,
 * ADR-0009); the SAF side is a fake save repository (the
 * `MirrorPlanningRepositoryTest` pattern).
 */
class MirrorOccurEditFileStoreTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val rootId = "root-1"
    private val path = "notes.org"

    private lateinit var mirrorStore: MirrorStore
    private val settings = FakeFolderSettingsRepository()
    private val save = FakeSaveRepository()
    private lateinit var store: MirrorOccurEditFileStore

    @Before
    fun setUp() {
        mirrorStore = MirrorStore(File(temporary.root, "mirror"))
        settings.settings = FolderSettings(folderUri = "content://docs", folderRootId = rootId)
        store = MirrorOccurEditFileStore(settings, mirrorStore, save)
    }

    @Test
    fun `read returns the mirror bytes marked fresh when they match the manifest`() = runTest {
        val bytes = "* Task\r\nbody\r\n".toByteArray()
        writeMirror(bytes)

        val source = store.read(path)

        requireNotNull(source)
        assertTrue(bytes.contentEquals(source.bytes))
        assertTrue(source.fresh)
    }

    @Test
    fun `read is not fresh when the mirror changed after the manifest`() = runTest {
        writeMirror("* Task\nbody\n".toByteArray())
        // The mirror file changed, the manifest still knows the old content.
        mirrorStore.writeAtomically(rootId, path, "* Task\nbody changed\n".toByteArray())

        val source = store.read(path)

        requireNotNull(source)
        assertFalse(source.fresh)
    }

    @Test
    fun `read is null for a missing file or without a folder`() = runTest {
        writeMirror("* Task\n".toByteArray())
        assertNull(store.read("absent.org"))

        settings.settings = FolderSettings() // no folder selected
        assertNull(store.read(path))
    }

    @Test
    fun `write goes through the save pipeline with the same path and bytes`() = runTest {
        val bytes = "* Task\nbody edited\n".toByteArray()

        val outcome = store.write(path, bytes)

        assertEquals(SaveOutcome.Saved(save.success), outcome)
        assertEquals(1, save.calls)
        assertEquals(path, save.lastPath)
        assertTrue(bytes.contentEquals(save.lastBytes))
    }

    /** Writes [bytes] to the mirror and records their fingerprint. */
    private fun writeMirror(bytes: ByteArray) {
        mirrorStore.writeAtomically(rootId, path, bytes)
        FileStateStore(mirrorStore, rootId).upsert(
            listOf(
                FileStateUpdate(
                    relativePath = path,
                    fingerprint = FileFingerprint.of(bytes),
                    syncedAtEpochMillis = 0L,
                ),
            ),
        )
    }

    private class FakeSaveRepository : EditorSaveRepository {
        val success = SaveSuccess(
            relativePath = "notes.org",
            fingerprint = FileFingerprint.of("".toByteArray()),
            revision = 1,
            usedFallback = false,
        )

        var calls = 0
            private set
        var lastPath: String? = null
            private set
        var lastBytes: ByteArray? = null
            private set

        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            calls++
            lastPath = relativePath
            lastBytes = bytes
            return SaveOutcome.Saved(success)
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

        override suspend fun writeTodoKeywords(keywords: String?) = Unit

        override suspend fun writeTagsExcludeFromInheritance(value: String?) = Unit

        override suspend fun writeGitHistoryEnabled(enabled: Boolean) = Unit

        override suspend fun writeFontSize(size: FontSize) = Unit

        override suspend fun writeEmacsBlockCursor(enabled: Boolean) = Unit

        override suspend fun writeTruncateLines(enabled: Boolean) = Unit
    }
}
