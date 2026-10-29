package com.example.andromacs.core.io.save

import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileState
import com.example.andromacs.core.io.mirror.FileStateUpdate
import com.example.andromacs.core.io.mirror.TrackedFile
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Two-file refile commit and preflight (T-050). */
class RefileCommitTest {

    private val nextBytes = "new\n".toByteArray()
    private val targetBytes = "target\n".toByteArray()
    private val originalBytes = "old\n".toByteArray()

    private fun saved(path: String, bytes: ByteArray = nextBytes): SaveOutcome =
        SaveOutcome.Saved(
            SaveSuccess(
                relativePath = path,
                fingerprint = FileFingerprint.of(bytes),
                revision = 2,
                usedFallback = false,
            ),
        )

    private class FakeTarget(
        override val relativePath: String,
        private val order: MutableList<String>,
    ) : RefileSaveTarget {

        var preflight: SavePreflight = SavePreflight.Ready
        var outcomes: MutableList<SaveOutcome> = mutableListOf()
        val saved = mutableListOf<ByteArray>()
        val preflights = mutableListOf<SavePreflight>()

        override fun preflight(): SavePreflight {
            preflights += preflight
            return preflight
        }

        override fun save(bytes: ByteArray): SaveOutcome {
            saved += bytes.copyOf()
            order += relativePath
            return outcomes.removeFirstOrNull()
                ?: error("No scripted outcome for $relativePath")
        }
    }

    private fun target(path: String, order: MutableList<String>) = FakeTarget(path, order)

    @Test
    fun `both ready writes source then target`() {
        val order = mutableListOf<String>()
        val source = target("source.org", order)
        val destination = target("target.org", order)
        source.outcomes += saved("source.org")
        destination.outcomes += saved("target.org", targetBytes)

        val outcome = RefileCommit(source, destination).commit(nextBytes, targetBytes, originalBytes)

        assertEquals(RefileCommitOutcome.Committed, outcome)
        assertEquals(listOf("source.org", "target.org"), order)
        assertContentEquals(nextBytes, source.saved.single())
        assertContentEquals(targetBytes, destination.saved.single())
    }

    @Test
    fun `source conflict writes nothing`() {
        val order = mutableListOf<String>()
        val source = target("source.org", order)
        val destination = target("target.org", order)
        source.preflight = SavePreflight.Conflict(conflict("source.org"))

        val outcome = RefileCommit(source, destination).commit(nextBytes, targetBytes, originalBytes)

        val rejected = assertIs<RefileCommitOutcome.Rejected>(outcome)
        assertEquals("source.org", rejected.relativePath)
        assertTrue(source.saved.isEmpty())
        assertTrue(destination.saved.isEmpty())
        assertTrue(destination.preflights.isEmpty())
    }

    @Test
    fun `target conflict writes nothing`() {
        val order = mutableListOf<String>()
        val source = target("source.org", order)
        val destination = target("target.org", order)
        destination.preflight = SavePreflight.Conflict(conflict("target.org"))

        val outcome = RefileCommit(source, destination).commit(nextBytes, targetBytes, originalBytes)

        val rejected = assertIs<RefileCommitOutcome.Rejected>(outcome)
        assertEquals("target.org", rejected.relativePath)
        assertTrue(source.saved.isEmpty())
        assertTrue(destination.saved.isEmpty())
    }

    @Test
    fun `target failure rolls the source back`() {
        val order = mutableListOf<String>()
        val source = target("source.org", order)
        val destination = target("target.org", order)
        source.outcomes += saved("source.org")
        destination.outcomes += SaveOutcome.Error(SaveErrorCode.PROVIDER_ERROR, "write failed")
        source.outcomes += saved("source.org", originalBytes)

        val outcome = RefileCommit(source, destination).commit(nextBytes, targetBytes, originalBytes)

        val partial = assertIs<RefileCommitOutcome.Partial>(outcome)
        assertEquals("target.org", partial.failedPath)
        assertTrue(partial.rolledBack)
        assertEquals(2, source.saved.size)
        assertContentEquals(nextBytes, source.saved[0])
        assertContentEquals(originalBytes, source.saved[1])
    }

    @Test
    fun `failed rollback is reported`() {
        val order = mutableListOf<String>()
        val source = target("source.org", order)
        val destination = target("target.org", order)
        source.outcomes += saved("source.org")
        destination.outcomes += SaveOutcome.Conflict(conflict("target.org"))
        source.outcomes += SaveOutcome.Error(SaveErrorCode.CONFLICT, "external changed")

        val outcome = RefileCommit(source, destination).commit(nextBytes, targetBytes, originalBytes)

        val partial = assertIs<RefileCommitOutcome.Partial>(outcome)
        assertEquals(false, partial.rolledBack)
    }

    @Test
    fun `source write failure leaves target untouched`() {
        val order = mutableListOf<String>()
        val source = target("source.org", order)
        val destination = target("target.org", order)
        source.outcomes += SaveOutcome.Error(SaveErrorCode.PROVIDER_ERROR, "write failed")

        val outcome = RefileCommit(source, destination).commit(nextBytes, targetBytes, originalBytes)

        val partial = assertIs<RefileCommitOutcome.Partial>(outcome)
        assertEquals(true, partial.rolledBack)
        assertTrue(destination.saved.isEmpty())
    }

    @Test
    fun `preflight reports ready conflict and missing external`() {
        val path = "notes/todo.org"
        val state = FakeStateStore(stateWith(path, FileFingerprint.of(originalBytes)))
        val external = FakeExternal(originalBytes)
        val pipeline = SavePipeline(state, FakeMirror(), external)

        assertEquals(SavePreflight.Ready, pipeline.preflight(path))
        assertTrue(FakeMirror().writes.isEmpty())
        assertTrue(external.writes.isEmpty())

        external.currentBytes = "changed\n".toByteArray()
        val conflict = assertIs<SavePreflight.Conflict>(pipeline.preflight(path))
        assertEquals(path, conflict.conflict.relativePath)
        assertEquals(FileFingerprint.of(originalBytes), conflict.conflict.manifestFingerprint)

        external.currentBytes = null
        val missing = assertIs<SavePreflight.Error>(pipeline.preflight(path))
        assertEquals(SaveErrorCode.FILE_MISSING, missing.code)

        val unsafe = assertIs<SavePreflight.Error>(pipeline.preflight("../escape.org"))
        assertEquals(SaveErrorCode.PROVIDER_ERROR, unsafe.code)
    }

    private fun conflict(path: String) = SaveConflict(
        relativePath = path,
        manifestFingerprint = null,
        externalFingerprint = FileFingerprint.of(targetBytes),
    )

    private fun stateWith(path: String, fingerprint: FileFingerprint): FileState = FileState(
        nextRevision = 2,
        files = mapOf(
            path to TrackedFile(
                relativePath = path,
                fingerprint = fingerprint,
                revision = 1,
                syncedAtEpochMillis = 0,
            ),
        ),
    )

    private class FakeStateStore(var state: FileState) : SaveStateStore {
        override fun load(): FileState = state
        override fun upsert(update: FileStateUpdate): TrackedFile = error("not used")
    }

    private class FakeMirror : SaveMirror {
        val writes = linkedMapOf<String, ByteArray>()
        override fun write(relativePath: String, bytes: ByteArray) {
            writes[relativePath] = bytes.copyOf()
        }
    }

    private class FakeExternal(var currentBytes: ByteArray?) : SaveExternalFile {
        val writes = mutableListOf<ByteArray>()
        override fun currentFingerprint(): FileFingerprint? =
            currentBytes?.let { FileFingerprint.of(it) }

        override fun readCurrentBytes(): ByteArray? = currentBytes
        override fun write(bytes: ByteArray): ExternalWriteResult {
            writes += bytes.copyOf()
            currentBytes = bytes
            return ExternalWriteResult(usedFallback = false)
        }

        override fun create(bytes: ByteArray): ExternalWriteResult = write(bytes)
        override fun copyExists(fileName: String): Boolean = false
        override fun createCopy(fileName: String, bytes: ByteArray): String = fileName
    }
}
