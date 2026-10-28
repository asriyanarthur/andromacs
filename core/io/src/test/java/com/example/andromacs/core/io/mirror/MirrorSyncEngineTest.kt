package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.ChangeType
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.FixturePaths
import com.example.andromacs.core.io.OrgFileSummary
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import kotlin.coroutines.cancellation.CancellationException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests for [MirrorSyncEngine] with an in-memory SAF source (T-018).
 */
class MirrorSyncEngineTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var mirrorStore: MirrorStore
    private lateinit var stateStore: FileStateStore
    private lateinit var source: FakeContentSource
    private lateinit var engine: MirrorSyncEngine

    @Before
    fun setUp() {
        mirrorStore = MirrorStore(File(temporaryFolder.root, "mirror"))
        stateStore = FileStateStore(mirrorStore, ROOT_ID)
        source = FakeContentSource()
        engine = MirrorSyncEngine(
            rootId = ROOT_ID,
            mirrorStore = mirrorStore,
            stateStore = stateStore,
            contentSource = source,
            now = { NOW },
        )
    }

    @Test
    fun `added files are copied and tracked`() {
        source.files = mapOf(
            "a.org" to "hello".toByteArray(),
            "dir/b.org" to "world".toByteArray(),
        )

        val result = engine.sync(
            listOf(
                summary("a.org", "hello".toByteArray()),
                summary("dir/b.org", "world".toByteArray()),
            ),
        )

        assertEquals(listOf("a.org", "dir/b.org"), result.copied.map { it.relativePath })
        assertEquals(listOf(ChangeType.ADDED, ChangeType.ADDED), result.changes.map { it.type })
        assertArrayEquals("hello".toByteArray(), mirrorStore.read(ROOT_ID, "a.org"))
        assertArrayEquals("world".toByteArray(), mirrorStore.read(ROOT_ID, "dir/b.org"))
        assertTrue(result.unchanged.isEmpty())
        assertTrue(result.deleted.isEmpty())
        assertTrue(result.externalChanges.isEmpty())
        assertTrue(result.warnings.isEmpty())

        val state = stateStore.load()
        assertEquals(1L, state["a.org"]?.revision)
        assertEquals(2L, state["dir/b.org"]?.revision)
        assertEquals(3L, state.nextRevision)
    }

    @Test
    fun `unchanged files are neither read nor copied`() {
        source.files = mapOf(
            "a.org" to "a".toByteArray(),
            "b.org" to "b".toByteArray(),
        )
        val summaries = listOf(summary("a.org", "a".toByteArray()), summary("b.org", "b".toByteArray()))
        engine.sync(summaries)
        val mirrorMtime = Files.getLastModifiedTime(File(rootDir(), "a.org").toPath()).toMillis()
        val revisions = stateStore.load().files.mapValues { (_, tracked) -> tracked.revision }
        source.openCalls.clear()

        val result = engine.sync(summaries)

        assertTrue(result.copied.isEmpty())
        assertEquals(listOf("a.org", "b.org"), result.unchanged)
        assertTrue("unchanged files must not be opened", source.openCalls.isEmpty())
        assertEquals(
            mirrorMtime,
            Files.getLastModifiedTime(File(rootDir(), "a.org").toPath()).toMillis(),
        )
        assertEquals(
            revisions,
            stateStore.load().files.mapValues { (_, tracked) -> tracked.revision },
        )
    }

    @Test
    fun `mtime-only change is unchanged and refreshes metadata`() {
        source.files = mapOf("a.org" to "same".toByteArray())
        engine.sync(listOf(summary("a.org", "same".toByteArray(), mtime = 100L)))
        val mirrorMtime = Files.getLastModifiedTime(File(rootDir(), "a.org").toPath()).toMillis()
        val revision = stateStore.load()["a.org"]!!.revision
        source.openCalls.clear()

        val result = engine.sync(listOf(summary("a.org", "same".toByteArray(), mtime = 200L)))

        assertTrue(result.copied.isEmpty())
        assertTrue(result.externalChanges.isEmpty())
        assertEquals(listOf("a.org"), result.unchanged)
        assertEquals(listOf("a.org"), source.openCalls)
        assertEquals(
            mirrorMtime,
            Files.getLastModifiedTime(File(rootDir(), "a.org").toPath()).toMillis(),
        )
        val tracked = stateStore.load()["a.org"]!!
        assertEquals(revision, tracked.revision)
        assertEquals(200L, tracked.fingerprint.lastModifiedEpochMillis)
    }

    @Test
    fun `modified content is copied, revision grows and external change is reported`() {
        source.files = mapOf("a.org" to "v1".toByteArray())
        engine.sync(listOf(summary("a.org", "v1".toByteArray(), mtime = 100L)))
        val firstRevision = stateStore.load()["a.org"]!!.revision

        source.files = mapOf("a.org" to "v2-longer".toByteArray())
        val result = engine.sync(listOf(summary("a.org", "v2-longer".toByteArray(), mtime = 200L)))

        assertEquals(ChangeType.MODIFIED, result.changes.single().type)
        assertEquals(1, result.copied.size)
        assertEquals(firstRevision + 1, result.copied.single().revision)
        assertArrayEquals("v2-longer".toByteArray(), mirrorStore.read(ROOT_ID, "a.org"))
        assertEquals(1, result.externalChanges.size)
        val external = result.externalChanges.single()
        assertEquals("a.org", external.relativePath)
        assertEquals(FileFingerprint.of("v1".toByteArray()).sha256Hex, external.previous.sha256Hex)
        assertEquals(FileFingerprint.of("v2-longer".toByteArray()).sha256Hex, external.current.sha256Hex)
    }

    @Test
    fun `deleted files leave the manifest but stay in the mirror`() {
        source.files = mapOf(
            "a.org" to "a".toByteArray(),
            "b.org" to "b".toByteArray(),
        )
        engine.sync(listOf(summary("a.org", "a".toByteArray()), summary("b.org", "b".toByteArray())))

        source.files = mapOf("a.org" to "a".toByteArray())
        val result = engine.sync(listOf(summary("a.org", "a".toByteArray())))

        assertEquals(listOf("b.org"), result.deleted)
        assertEquals(ChangeType.DELETED, result.changes.single { it.relativePath == "b.org" }.type)
        assertNull(stateStore.load()["b.org"])
        assertNotNull(stateStore.load()["a.org"])
        // Mirror file is kept until T-019 decides the delete policy.
        assertArrayEquals("b".toByteArray(), mirrorStore.read(ROOT_ID, "b.org"))

        val again = engine.sync(listOf(summary("a.org", "a".toByteArray())))
        assertTrue(again.deleted.isEmpty())
    }

    @Test
    fun `unreadable changed file becomes a warning and keeps its old state`() {
        source.files = mapOf(
            "a.org" to "a1".toByteArray(),
            "b.org" to "b1".toByteArray(),
        )
        engine.sync(
            listOf(
                summary("a.org", "a1".toByteArray(), mtime = 100L),
                summary("b.org", "b1".toByteArray(), mtime = 100L),
            ),
        )
        val bRevision = stateStore.load()["b.org"]!!.revision

        source.files = mapOf(
            "a.org" to "a2".toByteArray(),
            "b.org" to "b2".toByteArray(),
        )
        source.unreadable += "b.org"
        val result = engine.sync(
            listOf(
                summary("a.org", "a2".toByteArray(), mtime = 200L),
                summary("b.org", "b2".toByteArray(), mtime = 200L),
            ),
        )

        assertEquals(listOf("a.org"), result.copied.map { it.relativePath })
        assertEquals(1, result.warnings.size)
        assertEquals("b.org", result.warnings.single().relativePath)
        assertTrue(result.unchanged.isEmpty())
        assertArrayEquals("b1".toByteArray(), mirrorStore.read(ROOT_ID, "b.org"))
        assertEquals(bRevision, stateStore.load()["b.org"]!!.revision)
    }

    @Test
    fun `file disappeared before copy is a warning and does not block others`() {
        source.files = mapOf(
            "a.org" to "a".toByteArray(),
            "b.org" to "b".toByteArray(),
        )
        source.disappeared += "b.org"

        val result = engine.sync(
            listOf(
                summary("a.org", "a".toByteArray()),
                summary("b.org", "b".toByteArray()),
            ),
        )

        assertEquals(listOf("a.org"), result.copied.map { it.relativePath })
        assertEquals(1, result.warnings.size)
        assertEquals("b.org", result.warnings.single().relativePath)
        assertNull(stateStore.load()["b.org"])
        assertFalse(File(rootDir(), "b.org").exists())
    }

    @Test
    fun `stream failure leaves the previous mirror and manifest intact`() {
        source.files = mapOf("a.org" to "old".toByteArray())
        engine.sync(listOf(summary("a.org", "old".toByteArray(), mtime = 100L)))
        val revision = stateStore.load()["a.org"]!!.revision

        source.files = mapOf("a.org" to "new-content".toByteArray())
        source.failOnRead += "a.org"
        val result = engine.sync(listOf(summary("a.org", "new-content".toByteArray(), mtime = 200L)))

        assertTrue(result.copied.isEmpty())
        assertEquals(1, result.warnings.size)
        assertArrayEquals("old".toByteArray(), mirrorStore.read(ROOT_ID, "a.org"))
        assertEquals(revision, stateStore.load()["a.org"]!!.revision)
        assertNoTemporaryFiles()
    }

    @Test
    fun `cancellation after one file leaves a consistent partial sync`() {
        source.files = mapOf(
            "a.org" to "a1".toByteArray(),
            "b.org" to "b1".toByteArray(),
        )
        engine.sync(
            listOf(
                summary("a.org", "a1".toByteArray(), mtime = 100L),
                summary("b.org", "b1".toByteArray(), mtime = 100L),
            ),
        )
        val revisionBeforeA = stateStore.load()["a.org"]!!.revision
        val revisionBeforeB = stateStore.load()["b.org"]!!.revision

        source.files = mapOf(
            "a.org" to "a2".toByteArray(),
            "b.org" to "b2".toByteArray(),
        )
        val summaries = listOf(
            summary("a.org", "a2".toByteArray(), mtime = 200L),
            summary("b.org", "b2".toByteArray(), mtime = 200L),
        )

        assertThrows(CancellationException::class.java) {
            engine.sync(
                summaries,
                onProgress = { progress ->
                    if (progress.processedFiles == 1) {
                        throw CancellationException("cancelled by test")
                    }
                },
            )
        }

        assertArrayEquals("a2".toByteArray(), mirrorStore.read(ROOT_ID, "a.org"))
        assertArrayEquals("b1".toByteArray(), mirrorStore.read(ROOT_ID, "b.org"))
        assertTrue(stateStore.load()["a.org"]!!.revision > revisionBeforeA)
        assertEquals(revisionBeforeB, stateStore.load()["b.org"]!!.revision)
        assertNoTemporaryFiles()

        val completed = engine.sync(summaries)

        assertArrayEquals("a2".toByteArray(), mirrorStore.read(ROOT_ID, "a.org"))
        assertArrayEquals("b2".toByteArray(), mirrorStore.read(ROOT_ID, "b.org"))
        assertEquals(1, completed.copied.size)
        assertEquals("b.org", completed.copied.single().relativePath)
        assertTrue(stateStore.load()["b.org"]!!.revision > revisionBeforeB)
    }

    @Test
    fun `progress is reported for every processed change`() {
        source.files = mapOf(
            "a.org" to "a".toByteArray(),
            "b.org" to "b".toByteArray(),
        )
        val progress = mutableListOf<MirrorSyncProgress>()

        engine.sync(
            listOf(
                summary("a.org", "a".toByteArray()),
                summary("b.org", "b".toByteArray()),
            ),
            onProgress = { update -> progress += update },
        )

        assertEquals(2, progress.size)
        assertEquals(listOf(1, 2), progress.map { it.processedFiles })
        assertEquals(2, progress.last().totalFiles)
        assertEquals(2, progress.last().copiedFiles)
        assertEquals("b.org", progress.last().currentPath)
    }

    @Test
    fun `large content is hashed while streaming`() {
        val largeBytes = Files.readAllBytes(FixturePaths.org("large.org"))
        source.files = mapOf("large.org" to largeBytes)

        engine.sync(listOf(summary("large.org", largeBytes)))

        assertArrayEquals(largeBytes, mirrorStore.read(ROOT_ID, "large.org"))
        val expected = FileFingerprint.of(largeBytes)
        val tracked = stateStore.load()["large.org"]!!
        assertEquals(expected.sha256Hex, tracked.fingerprint.sha256Hex)
        assertEquals(expected.sizeBytes, tracked.fingerprint.sizeBytes)
    }

    @Test
    fun `unicode names and empty files round-trip`() {
        val unicodePath = "проекты/заметка 😀.org"
        val unicodeBytes = "Заметки\n".toByteArray()
        source.files = mapOf(
            unicodePath to unicodeBytes,
            "empty.org" to ByteArray(0),
        )

        engine.sync(
            listOf(
                summary(unicodePath, unicodeBytes),
                summary("empty.org", ByteArray(0)),
            ),
        )

        assertArrayEquals(unicodeBytes, mirrorStore.read(ROOT_ID, unicodePath))
        assertEquals(0, mirrorStore.read(ROOT_ID, "empty.org").size)
        assertEquals(
            FileFingerprint.EMPTY_SHA256,
            stateStore.load()["empty.org"]!!.fingerprint.sha256Hex,
        )
    }

    @Test
    fun `unsafe scan paths are warned and skipped`() {
        val result = engine.sync(
            listOf(
                OrgFileSummary(
                    relativePath = "../escape.org",
                    displayName = "escape.org",
                    sizeBytes = 1L,
                    lastModifiedEpochMillis = 1L,
                ),
            ),
        )

        assertEquals(1, result.warnings.size)
        assertEquals("../escape.org", result.warnings.single().relativePath)
        assertTrue(result.copied.isEmpty())
        assertTrue(result.changes.isEmpty())
        assertFalse(File(temporaryFolder.root, "escape.org").exists())
    }

    @Test
    fun `second sync does not rewrite unchanged mirror files`() {
        source.files = mapOf("a.org" to "same".toByteArray())
        val summaries = listOf(summary("a.org", "same".toByteArray(), mtime = 100L))
        engine.sync(summaries)
        val firstWrite = Files.getLastModifiedTime(File(rootDir(), "a.org").toPath())
        val firstRevision = stateStore.load()["a.org"]!!.revision

        val result = engine.sync(summaries)

        assertEquals(firstWrite, Files.getLastModifiedTime(File(rootDir(), "a.org").toPath()))
        assertEquals(firstRevision, stateStore.load()["a.org"]!!.revision)
        assertEquals(ChangeType.UNCHANGED, result.changes.single().type)
        assertNotEquals(0, result.unchanged.size)
    }

    @Test
    fun `complete sync removes stale orphans but keeps manifest and current files`() {
        mirrorStore.writeAtomically(ROOT_ID, "orphan.org", "stale".toByteArray())
        source.files = mapOf("a.org" to "a".toByteArray())

        val result = engine.sync(listOf(summary("a.org", "a".toByteArray())))

        assertEquals(listOf("orphan.org"), result.orphansDeleted)
        assertFalse(File(rootDir(), "orphan.org").exists())
        assertTrue(File(rootDir(), "a.org").isFile)
        assertTrue(File(rootDir(), FileStateStore.STATE_FILE_NAME).isFile)
    }

    @Test
    fun `fresh deletion gets one sync of grace before orphan cleanup`() {
        source.files = mapOf(
            "a.org" to "a".toByteArray(),
            "b.org" to "b".toByteArray(),
        )
        engine.sync(listOf(summary("a.org", "a".toByteArray()), summary("b.org", "b".toByteArray())))
        source.files = mapOf("a.org" to "a".toByteArray())

        val deletion = engine.sync(listOf(summary("a.org", "a".toByteArray())))

        assertEquals(listOf("b.org"), deletion.deleted)
        assertTrue(deletion.orphansDeleted.isEmpty())
        assertTrue(File(rootDir(), "b.org").exists())

        val cleanup = engine.sync(listOf(summary("a.org", "a".toByteArray())))

        assertTrue(cleanup.deleted.isEmpty())
        assertEquals(listOf("b.org"), cleanup.orphansDeleted)
        assertFalse(File(rootDir(), "b.org").exists())
    }

    @Test
    fun `incomplete scan does not delete missing files or clean orphans`() {
        source.files = mapOf(
            "a.org" to "a".toByteArray(),
            "b.org" to "b".toByteArray(),
        )
        engine.sync(listOf(summary("a.org", "a".toByteArray()), summary("b.org", "b".toByteArray())))
        mirrorStore.writeAtomically(ROOT_ID, "orphan.org", "stale".toByteArray())
        source.files = mapOf("a.org" to "a".toByteArray())

        val incomplete = engine.sync(
            listOf(summary("a.org", "a".toByteArray())),
            scanComplete = false,
        )

        assertTrue(incomplete.deleted.isEmpty())
        assertTrue(incomplete.orphansDeleted.isEmpty())
        assertNotNull(stateStore.load()["b.org"])
        assertTrue(File(rootDir(), "b.org").exists())
        assertTrue(File(rootDir(), "orphan.org").exists())

        val complete = engine.sync(listOf(summary("a.org", "a".toByteArray())))

        assertEquals(listOf("b.org"), complete.deleted)
        assertEquals(listOf("orphan.org"), complete.orphansDeleted)
        assertTrue(File(rootDir(), "b.org").exists())
        assertFalse(File(rootDir(), "orphan.org").exists())
        assertNull(stateStore.load()["b.org"])
    }

    private fun summary(
        path: String,
        content: ByteArray,
        mtime: Long? = 100L,
    ): OrgFileSummary = OrgFileSummary(
        relativePath = path,
        displayName = path.substringAfterLast('/'),
        sizeBytes = content.size.toLong(),
        lastModifiedEpochMillis = mtime,
        documentId = path,
    )

    private fun rootDir(): File = mirrorStore.rootDir(ROOT_ID)

    private fun assertNoTemporaryFiles() {
        val root = rootDir()
        if (!root.exists()) return
        Files.walk(root.toPath()).use { paths ->
            assertFalse(
                "staged temp files must be cleaned up",
                paths.anyMatch { path -> path.fileName.toString().contains(".tmp-") },
            )
        }
    }

    private companion object {
        const val ROOT_ID = "primary:Org"
        const val NOW = 1_000L
    }
}

private class FakeContentSource(
    var files: Map<String, ByteArray> = emptyMap(),
) : MirrorContentSource {

    val openCalls = mutableListOf<String>()
    val unreadable = mutableSetOf<String>()
    val disappeared = mutableSetOf<String>()
    val failOnRead = mutableSetOf<String>()

    override fun open(file: OrgFileSummary): InputStream {
        openCalls += file.relativePath
        if (file.relativePath in disappeared) {
            throw FileNotFoundException("disappeared: ${file.relativePath}")
        }
        if (file.relativePath in unreadable) {
            throw IOException("unreadable: ${file.relativePath}")
        }
        val bytes = files[file.relativePath]
            ?: throw FileNotFoundException("missing: ${file.relativePath}")
        if (file.relativePath in failOnRead) {
            return object : ByteArrayInputStream(bytes) {
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    throw IOException("simulated stream failure")
                }
            }
        }
        return ByteArrayInputStream(bytes)
    }
}
