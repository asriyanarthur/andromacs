package com.example.andromacs.core.io.save

import com.example.andromacs.core.io.ConflictBackups
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileState
import com.example.andromacs.core.io.mirror.FileStateUpdate
import com.example.andromacs.core.io.mirror.TrackedFile
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** Capture pipeline tests with fake SAF (T-032). */
class CapturePipelineTest {

    private val path = "inbox.org"
    private val oldBytes = "old\n".toByteArray(Charsets.UTF_8)
    private val append = { existing: ByteArray?, note: String, _: Long ->
        ((existing?.toString(Charsets.UTF_8) ?: "") + note).toByteArray(Charsets.UTF_8)
    }

    @Test
    fun `creates a missing inbox and records a revision`() {
        val state = FakeStateStore()
        val mirror = FakeMirror()
        val external = FakeExternal(null)
        val pipeline = SavePipeline(state, mirror, external, now = { SYNCED_AT })
        val capture = CapturePipeline(pipeline, external, append)

        val outcome = assertIs<CaptureOutcome.Created>(
            capture.capture(path, "buy milk", SYNCED_AT),
        )

        assertEquals(1, outcome.result.revision)
        assertContentEquals("buy milk".toByteArray(), external.currentBytes)
        assertContentEquals("buy milk".toByteArray(), mirror.writes[path])
        assertEquals(FileFingerprint.of("buy milk".toByteArray()), state.state[path]?.fingerprint)
    }

    @Test
    fun `missing target is an error when creation is disabled`() {
        val state = FakeStateStore()
        val mirror = FakeMirror()
        val external = FakeExternal(null)
        val pipeline = SavePipeline(state, mirror, external, now = { SYNCED_AT })
        val capture = CapturePipeline(pipeline, external, append, createIfMissing = false)

        val outcome = assertIs<CaptureOutcome.Error>(
            capture.capture("notes/task.org", "note", SYNCED_AT),
        )

        assertEquals(SaveErrorCode.FILE_MISSING, outcome.code)
        assertEquals(0, external.writes.size)
        assertEquals(0, mirror.writes.size)
    }

    @Test
    fun `appends to an existing tracked inbox`() {
        val state = FakeStateStore(
            FileState(nextRevision = 2, files = mapOf(path to tracked(oldBytes))),
        )
        val mirror = FakeMirror()
        val external = FakeExternal(oldBytes)
        val pipeline = SavePipeline(state, mirror, external, now = { SYNCED_AT })
        val capture = CapturePipeline(pipeline, external, append)

        val outcome = assertIs<CaptureOutcome.Appended>(
            capture.capture(path, "note", SYNCED_AT),
        )

        assertEquals(2, outcome.result.revision)
        assertContentEquals("old\nnote".toByteArray(), external.currentBytes)
        assertEquals(0, external.creates.size)
    }

    @Test
    fun `external conflict appends to the latest version and keeps a recovery copy`() {
        val externalBytes = "external\n".toByteArray()
        val state = FakeStateStore(
            FileState(nextRevision = 2, files = mapOf(path to tracked(oldBytes))),
        )
        val mirror = FakeMirror()
        val external = FakeExternal(externalBytes)
        val pipeline = SavePipeline(state, mirror, external, now = { SYNCED_AT })
        val capture = CapturePipeline(pipeline, external, append)

        val outcome = assertIs<CaptureOutcome.Appended>(
            capture.capture(path, "note", SYNCED_AT),
        )

        assertEquals(2, outcome.result.revision)
        assertContentEquals("external\nnote".toByteArray(), external.currentBytes)
        val recoveryPath = ConflictBackups.relativePath(path, SYNCED_AT)
        assertContentEquals(externalBytes, mirror.writes[recoveryPath])
        assertEquals(
            FileFingerprint.of("external\nnote".toByteArray()),
            state.state[path]?.fingerprint,
        )
    }

    @Test
    fun `provider read error becomes a capture error`() {
        val external = FakeExternal(oldBytes).apply { readError = IOException("denied") }
        val pipeline = SavePipeline(FakeStateStore(), FakeMirror(), external)
        val capture = CapturePipeline(pipeline, external, append)

        val error = assertIs<CaptureOutcome.Error>(capture.capture(path, "note", SYNCED_AT))

        assertEquals(SaveErrorCode.PROVIDER_ERROR, error.code)
    }

    @Test
    fun `unsafe path is rejected before touching SAF`() {
        val external = FakeExternal(null)
        val pipeline = SavePipeline(FakeStateStore(), FakeMirror(), external)
        val capture = CapturePipeline(pipeline, external, append)

        val error = assertIs<CaptureOutcome.Error>(capture.capture("../inbox.org", "note", SYNCED_AT))

        assertEquals(SaveErrorCode.PROVIDER_ERROR, error.code)
        assertEquals(0, external.creates.size)
    }

    @Test
    fun `blank note is rejected`() {
        val external = FakeExternal(null)
        val pipeline = SavePipeline(FakeStateStore(), FakeMirror(), external)
        val capture = CapturePipeline(pipeline, external, append)

        assertFailsWith<IllegalArgumentException> {
            capture.capture(path, "  \n", SYNCED_AT)
        }
    }

    private fun tracked(bytes: ByteArray) = TrackedFile(
        relativePath = path,
        fingerprint = FileFingerprint.of(bytes),
        revision = 1,
        syncedAtEpochMillis = 0,
    )

    private class FakeStateStore(var state: FileState = FileState()) : SaveStateStore {

        var upserts: Int = 0
            private set

        override fun load(): FileState = state

        override fun upsert(update: FileStateUpdate): TrackedFile {
            upserts++
            val revision = state.nextRevision
            val tracked = TrackedFile(
                relativePath = update.relativePath,
                fingerprint = update.fingerprint,
                revision = revision,
                syncedAtEpochMillis = update.syncedAtEpochMillis,
            )
            state = state.copy(
                nextRevision = revision + 1,
                files = state.files + (update.relativePath to tracked),
            )
            return tracked
        }
    }

    private class FakeMirror : SaveMirror {

        val writes = linkedMapOf<String, ByteArray>()

        override fun write(relativePath: String, bytes: ByteArray) {
            writes[relativePath] = bytes.copyOf()
        }
    }

    private class FakeExternal(var currentBytes: ByteArray?) : SaveExternalFile {

        val writes = mutableListOf<ByteArray>()
        val creates = mutableListOf<ByteArray>()
        var readError: Exception? = null

        override fun currentFingerprint(): FileFingerprint? =
            currentBytes?.let { FileFingerprint.of(it) }

        override fun readCurrentBytes(): ByteArray? {
            readError?.let { throw it }
            return currentBytes?.copyOf()
        }

        override fun write(bytes: ByteArray): ExternalWriteResult {
            writes += bytes.copyOf()
            currentBytes = bytes.copyOf()
            return ExternalWriteResult(usedFallback = false)
        }

        override fun create(bytes: ByteArray): ExternalWriteResult {
            creates += bytes.copyOf()
            currentBytes = bytes.copyOf()
            return ExternalWriteResult(usedFallback = false)
        }

        override fun copyExists(fileName: String): Boolean = false

        override fun createCopy(fileName: String, bytes: ByteArray): String =
            error("createCopy is not used by capture")
    }

    private companion object {
        const val SYNCED_AT = 123_456L
    }
}
