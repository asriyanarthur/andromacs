package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.FileFingerprint
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests for the mirror manifest (S-003 FR-3, T-017).
 */
class FileStateStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var mirrorStore: MirrorStore
    private lateinit var stateStore: FileStateStore

    @Before
    fun setUp() {
        mirrorStore = MirrorStore(File(temporaryFolder.root, "mirror"))
        stateStore = FileStateStore(mirrorStore, ROOT_ID)
    }

    @Test
    fun `missing manifest loads as an empty state`() {
        val state = stateStore.load()

        assertEquals(1L, state.nextRevision)
        assertTrue(state.files.isEmpty())
    }

    @Test
    fun `upsert persists entries, revisions and metadata`() {
        val state = stateStore.upsert(
            listOf(
                update("a.org", content = "v1", syncedAt = 11L, mtime = 1_000L),
                update("dir/b.org", content = "v2", syncedAt = 12L),
            ),
        )

        assertEquals(1L, state["a.org"]?.revision)
        assertEquals(2L, state["dir/b.org"]?.revision)
        assertEquals(3L, state.nextRevision)
        assertEquals(1_000L, state["a.org"]?.fingerprint?.lastModifiedEpochMillis)
        assertNull(state["dir/b.org"]?.fingerprint?.lastModifiedEpochMillis)

        val reloaded = FileStateStore(mirrorStore, ROOT_ID).load()
        assertEquals(state, reloaded)
    }

    @Test
    fun `upsert replaces an entry and assigns a new revision`() {
        stateStore.upsert(listOf(update("a.org", content = "v1")))

        val state = stateStore.upsert(listOf(update("a.org", content = "v2")))

        val tracked = state["a.org"]!!
        assertEquals(2L, tracked.revision)
        assertEquals(
            FileFingerprint.of("v2".toByteArray()).sha256Hex,
            tracked.fingerprint.sha256Hex,
        )
        assertEquals(1, state.files.size)
    }

    @Test
    fun `revisions keep growing across store instances`() {
        stateStore.upsert(listOf(update("a.org")))

        val reopened = FileStateStore(mirrorStore, ROOT_ID)
        val state = reopened.upsert(listOf(update("b.org")))

        assertEquals(2L, state["b.org"]?.revision)
        assertEquals(3L, state.nextRevision)
    }

    @Test
    fun `remove deletes an entry and persists without bumping the counter`() {
        val initial = stateStore.upsert(listOf(update("a.org"), update("b.org")))

        val removed = stateStore.remove("a.org")

        assertNull(removed["a.org"])
        assertNotNull(removed["b.org"])
        assertEquals(initial.nextRevision, removed.nextRevision)
        assertEquals(removed, FileStateStore(mirrorStore, ROOT_ID).load())

        val noOp = stateStore.remove("missing.org")
        assertEquals(removed, noOp)
    }

    @Test
    fun `roundtrip preserves unicode, quotes and control characters`() {
        val paths = listOf(
            "проекты/заметка.org",
            "a \"quoted\" name.org",
            "tab\tname.org",
            "line\nbreak.org",
            "emoji 😀/file.org",
        )

        stateStore.upsert(paths.map { path -> update(path) })
        val reloaded = stateStore.load()

        assertEquals(paths.toSet(), reloaded.files.keys)
        for (path in paths) {
            assertNotNull("missing $path", reloaded[path])
        }
    }

    @Test
    fun `corrupt manifests load as empty instead of crashing`() {
        val sha = FileFingerprint.of("content".toByteArray()).sha256Hex
        val corrupt = listOf(
            "",
            "garbage",
            "andromacs-mirror-state\t2\nnextRevision\t2\n",
            "andromacs-mirror-state\t1\n",
            "andromacs-mirror-state\t1\nnextRevision\tx\n",
            "andromacs-mirror-state\t1\nnextRevision\t2\nfile\ta.org\t$sha\t7\t-\t1\n",
            "andromacs-mirror-state\t1\nnextRevision\t2\nfile\t../x.org\t$sha\t7\t-\t1\t1\n",
            "andromacs-mirror-state\t1\nnextRevision\t2\nfile\ta.org\tbad\t7\t-\t1\t1\n",
            "andromacs-mirror-state\t1\nnextRevision\t2\nfile\ta.org\t$sha\t7\t-\t1\t1\n" +
                "file\ta.org\t$sha\t7\t-\t2\t2\n",
            "andromacs-mirror-state\t1\nnextRevision\t2\nfile\ta.org\t$sha\t7\t-\t1\t1\nunknown\n",
        )

        for (case in corrupt) {
            writeRawState(case)
            assertTrue(
                "expected empty state for: ${case.take(48)}",
                stateStore.load().files.isEmpty(),
            )
        }
    }

    @Test
    fun `invalid utf8 manifest loads as empty`() {
        val root = mirrorStore.ensureRoot(ROOT_ID)
        File(root, FileStateStore.STATE_FILE_NAME)
            .writeBytes(byteArrayOf(0xC3.toByte(), 0x28, 0x00))

        assertTrue(stateStore.load().files.isEmpty())
    }

    @Test
    fun `corrupt manifest is rebuilt by the next upsert`() {
        writeRawState("garbage")

        val state = stateStore.upsert(listOf(update("a.org")))

        assertEquals(1L, state["a.org"]?.revision)
        assertEquals(2L, state.nextRevision)
        assertEquals(state, stateStore.load())
    }

    @Test
    fun `load self-heals a nextRevision below existing revisions`() {
        val sha = FileFingerprint.of("content".toByteArray()).sha256Hex
        writeRawState(
            "andromacs-mirror-state\t1\nnextRevision\t1\n" +
                "file\ta.org\t$sha\t7\t-\t5\t100\n",
        )

        val state = stateStore.load()

        assertEquals(5L, state["a.org"]?.revision)
        assertEquals(6L, state.nextRevision)
    }

    @Test
    fun `state file lives in the mirror root and clearAll removes it`() {
        stateStore.upsert(listOf(update("a.org")))
        val stateFile = File(mirrorStore.rootDir(ROOT_ID), FileStateStore.STATE_FILE_NAME)
        assertTrue(stateFile.isFile)

        assertTrue(mirrorStore.clearAll(ROOT_ID))

        assertFalse(stateFile.exists())
        assertTrue(stateStore.load().files.isEmpty())
    }

    @Test
    fun `unsafe paths are rejected without writing state`() {
        val unsafePaths = listOf("../x.org", "/abs.org", "", "a//b.org", "..", "a\\b.org")

        for (path in unsafePaths) {
            assertThrows(IllegalArgumentException::class.java) {
                stateStore.upsert(listOf(update(path)))
            }
            assertThrows(IllegalArgumentException::class.java) {
                stateStore.remove(path)
            }
        }

        assertTrue(stateStore.load().files.isEmpty())
    }

    @Test
    fun `empty upsert is a no-op and writes no file`() {
        val state = stateStore.upsert(emptyList())

        assertEquals(FileState(), state)
        assertFalse(File(mirrorStore.rootDir(ROOT_ID), FileStateStore.STATE_FILE_NAME).exists())
    }

    @Test
    fun `manifest format is v1 and entries are sorted by path`() {
        stateStore.upsert(listOf(update("b.org"), update("a.org")))

        val lines = File(mirrorStore.rootDir(ROOT_ID), FileStateStore.STATE_FILE_NAME).readLines()

        assertEquals("andromacs-mirror-state\t1", lines[0])
        assertEquals("nextRevision\t3", lines[1])
        assertTrue(lines[2].startsWith("file\ta.org\t"))
        assertTrue(lines[3].startsWith("file\tb.org\t"))
    }

    @Test
    fun `updateMetadata refreshes mtime without bumping the revision`() {
        val initial = stateStore.upsert(
            listOf(update("a.org", content = "same", mtime = 100L)),
        )
        val revision = initial["a.org"]!!.revision

        val updated = stateStore.updateMetadata(
            relativePath = "a.org",
            fingerprint = FileFingerprint.of("same".toByteArray(), lastModifiedEpochMillis = 200L),
            syncedAtEpochMillis = 300L,
        )

        val tracked = updated["a.org"]!!
        assertEquals(revision, tracked.revision)
        assertEquals(200L, tracked.fingerprint.lastModifiedEpochMillis)
        assertEquals(300L, tracked.syncedAtEpochMillis)
        assertEquals(initial.nextRevision, updated.nextRevision)
        assertEquals(updated, FileStateStore(mirrorStore, ROOT_ID).load())
    }

    @Test
    fun `updateMetadata rejects a content change`() {
        stateStore.upsert(listOf(update("a.org", content = "v1")))

        assertThrows(IllegalArgumentException::class.java) {
            stateStore.updateMetadata(
                relativePath = "a.org",
                fingerprint = FileFingerprint.of("v2".toByteArray()),
                syncedAtEpochMillis = 200L,
            )
        }
    }

    @Test
    fun `removeAll removes several paths in one atomic update`() {
        stateStore.upsert(listOf(update("a.org"), update("b.org"), update("c.org")))

        val state = stateStore.removeAll(listOf("a.org", "c.org", "missing.org"))

        assertNull(state["a.org"])
        assertNull(state["c.org"])
        assertNotNull(state["b.org"])
        assertEquals(state, FileStateStore(mirrorStore, ROOT_ID).load())
    }

    private fun update(
        path: String,
        content: String = "content",
        syncedAt: Long = 100L,
        mtime: Long? = null,
    ): FileStateUpdate = FileStateUpdate(
        relativePath = path,
        fingerprint = FileFingerprint.of(content.toByteArray(), lastModifiedEpochMillis = mtime),
        syncedAtEpochMillis = syncedAt,
    )

    private fun writeRawState(content: String) {
        val root = mirrorStore.ensureRoot(ROOT_ID)
        File(root, FileStateStore.STATE_FILE_NAME).writeText(content)
    }

    private companion object {
        const val ROOT_ID = "primary:Org"
    }
}
