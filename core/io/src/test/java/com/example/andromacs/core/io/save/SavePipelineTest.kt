package com.example.andromacs.core.io.save

import com.example.andromacs.core.io.ConflictBackups
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.conflictCopyName
import com.example.andromacs.core.io.mirror.FileState
import com.example.andromacs.core.io.mirror.FileStateUpdate
import com.example.andromacs.core.io.mirror.TrackedFile
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * JVM tests for the pure save pipeline (S-005 TC-1…TC-3, T-029).
 */
class SavePipelineTest {

    private val path = "notes/todo.org"
    private val oldBytes = "old\n".toByteArray(Charsets.UTF_8)
    private val newBytes = "new\r\ncontent\n".toByteArray(Charsets.UTF_8)

    @Test
    fun `successful save writes mirror and external and bumps revision`() {
        val oldFingerprint = FileFingerprint.of(oldBytes)
        val state = stateWith(path, oldFingerprint)
        val mirror = FakeMirror()
        val external = FakeExternal(oldBytes)
        val pipeline = SavePipeline(
            stateStore = state,
            mirror = mirror,
            external = external,
            now = { SYNCED_AT },
        )

        val outcome = pipeline.save(path, newBytes)

        val saved = assertIs<SaveOutcome.Saved>(outcome)
        assertEquals(FileFingerprint.of(newBytes), saved.result.fingerprint)
        assertEquals(2, saved.result.revision)
        assertEquals(false, saved.result.usedFallback)
        assertContentEquals(newBytes, mirror.writes[path])
        assertContentEquals(newBytes, external.currentBytes)
        assertEquals(FileFingerprint.of(newBytes), state.state[path]?.fingerprint)
        assertEquals(2, state.state[path]?.revision)
        assertEquals(SYNCED_AT, state.state[path]?.syncedAtEpochMillis)
    }

    @Test
    fun `fallback write is reported in the result`() {
        val external = FakeExternal(oldBytes, fallback = true)
        val pipeline = pipeline(stateWith(path, FileFingerprint.of(oldBytes)), external = external)

        val saved = assertIs<SaveOutcome.Saved>(pipeline.save(path, newBytes))

        assertEquals(true, saved.result.usedFallback)
    }

    @Test
    fun `external content changed becomes a conflict and nothing is written`() {
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val mirror = FakeMirror()
        val external = FakeExternal("changed elsewhere\n".toByteArray(Charsets.UTF_8))
        val pipeline = SavePipeline(state, mirror, external)

        val conflict = assertIs<SaveOutcome.Conflict>(pipeline.save(path, newBytes))

        assertEquals(FileFingerprint.of(oldBytes), conflict.conflict.manifestFingerprint)
        assertEquals(FileFingerprint.of(external.currentBytes!!), conflict.conflict.externalFingerprint)
        assertEquals(0, state.upserts)
        assertEquals(0, mirror.writes.size)
        assertEquals(0, external.writes.size)
    }

    @Test
    fun `untracked file is a conflict with no manifest fingerprint`() {
        val state = FakeStateStore(FileState())
        val mirror = FakeMirror()
        val external = FakeExternal(oldBytes)
        val pipeline = SavePipeline(state, mirror, external)

        val conflict = assertIs<SaveOutcome.Conflict>(pipeline.save(path, newBytes))

        assertNull(conflict.conflict.manifestFingerprint)
        assertEquals(0, mirror.writes.size)
        assertEquals(0, external.writes.size)
    }

    @Test
    fun `missing external file is reported without writes`() {
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val mirror = FakeMirror()
        val external = FakeExternal(null)
        val pipeline = SavePipeline(state, mirror, external)

        val error = assertIs<SaveOutcome.Error>(pipeline.save(path, newBytes))

        assertEquals(SaveErrorCode.FILE_MISSING, error.code)
        assertEquals(0, mirror.writes.size)
        assertEquals(0, external.writes.size)
    }

    @Test
    fun `security failure on external write keeps the mirror copy and old manifest`() {
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val mirror = FakeMirror()
        val external = FakeExternal(oldBytes).apply { writeError = SecurityException("denied") }
        val pipeline = SavePipeline(state, mirror, external)

        val error = assertIs<SaveOutcome.Error>(pipeline.save(path, newBytes))

        assertEquals(SaveErrorCode.PERMISSION_DENIED, error.code)
        assertEquals(true, error.mirrorWritten)
        assertContentEquals(newBytes, mirror.writes[path])
        assertEquals(FileFingerprint.of(oldBytes), state.state[path]?.fingerprint)
        assertEquals(1, state.state[path]?.revision)
    }

    @Test
    fun `provider write failure maps to provider error`() {
        val external = FakeExternal(oldBytes).apply { writeError = IOException("provider") }
        val pipeline = pipeline(stateWith(path, FileFingerprint.of(oldBytes)), external = external)

        val error = assertIs<SaveOutcome.Error>(pipeline.save(path, newBytes))

        assertEquals(SaveErrorCode.PROVIDER_ERROR, error.code)
        assertEquals(true, error.mirrorWritten)
    }

    @Test
    fun `mirror write failure prevents external write`() {
        val mirror = FakeMirror().apply { error = IOException("mirror full") }
        val external = FakeExternal(oldBytes)
        val pipeline = pipeline(stateWith(path, FileFingerprint.of(oldBytes)), mirror = mirror, external = external)

        val error = assertIs<SaveOutcome.Error>(pipeline.save(path, newBytes))

        assertEquals(SaveErrorCode.PROVIDER_ERROR, error.code)
        assertEquals(false, error.mirrorWritten)
        assertEquals(0, external.writes.size)
    }

    @Test
    fun `repeated save without external changes does not conflict`() {
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val mirror = FakeMirror()
        val external = FakeExternal(oldBytes)
        val pipeline = SavePipeline(state, mirror, external, now = { SYNCED_AT })

        val first = assertIs<SaveOutcome.Saved>(pipeline.save(path, newBytes))
        val second = assertIs<SaveOutcome.Saved>(pipeline.save(path, newBytes))

        assertEquals(2, first.result.revision)
        assertEquals(3, second.result.revision)
    }

    @Test
    fun `unicode and CRLF bytes are written byte-for-byte`() {
        val bytes = "Привет\r\nмир 🚀\n".toByteArray(Charsets.UTF_8)
        val mirror = FakeMirror()
        val external = FakeExternal(oldBytes)
        val pipeline = pipeline(stateWith(path, FileFingerprint.of(oldBytes)), mirror = mirror, external = external)

        assertIs<SaveOutcome.Saved>(pipeline.save(path, bytes))

        assertContentEquals(bytes, mirror.writes[path])
        assertContentEquals(bytes, external.currentBytes)
    }

    @Test
    fun `mtime-only external change is not a conflict`() {
        val old = FileFingerprint.of(oldBytes, lastModifiedEpochMillis = 1)
        val state = stateWith(path, old)
        val external = FakeExternal(oldBytes, mtime = 2)
        val pipeline = pipeline(state, external = external)

        assertIs<SaveOutcome.Saved>(pipeline.save(path, newBytes))
    }

    @Test
    fun `file not found while fingerprinting maps to file missing`() {
        val external = FakeExternal(oldBytes).apply { fingerprintError = FileNotFoundException("gone") }
        val pipeline = pipeline(stateWith(path, FileFingerprint.of(oldBytes)), external = external)

        val error = assertIs<SaveOutcome.Error>(pipeline.save(path, newBytes))

        assertEquals(SaveErrorCode.FILE_MISSING, error.code)
    }

    @Test
    fun `manifest update failure after external write reports mirror copy`() {
        val state = stateWith(path, FileFingerprint.of(oldBytes)).apply {
            upsertError = IOException("manifest")
        }
        val mirror = FakeMirror()
        val external = FakeExternal(oldBytes)
        val pipeline = SavePipeline(state, mirror, external)

        val error = assertIs<SaveOutcome.Error>(pipeline.save(path, newBytes))

        assertEquals(SaveErrorCode.PROVIDER_ERROR, error.code)
        assertEquals(true, error.mirrorWritten)
        assertContentEquals(newBytes, external.currentBytes)
        assertEquals(0, state.upserts)
    }

    @Test
    fun `unsafe relative path is rejected before any read or write`() {
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val mirror = FakeMirror()
        val external = FakeExternal(oldBytes)
        val pipeline = SavePipeline(state, mirror, external)

        val error = assertIs<SaveOutcome.Error>(pipeline.save("../evil.org", newBytes))

        assertEquals(SaveErrorCode.PROVIDER_ERROR, error.code)
        assertEquals(0, mirror.writes.size)
        assertEquals(0, external.writes.size)
        assertEquals(0, state.upserts)
    }

    @Test
    fun `use mine backs up external bytes in mirror before overwriting`() {
        val externalBytes = "changed externally\n".toByteArray(Charsets.UTF_8)
        val oldFingerprint = FileFingerprint.of(oldBytes)
        val state = stateWith(path, oldFingerprint)
        val mirror = FakeMirror()
        val external = FakeExternal(externalBytes)
        val pipeline = SavePipeline(state, mirror, external, now = { SYNCED_AT })
        val conflict = SaveConflict(
            relativePath = path,
            manifestFingerprint = oldFingerprint,
            externalFingerprint = FileFingerprint.of(externalBytes),
        )

        val outcome = assertIs<ConflictOutcome.MineSaved>(
            pipeline.resolve(conflict, ConflictResolution.USE_MINE, newBytes),
        )

        val recoveryPath = ConflictBackups.relativePath(path, SYNCED_AT)
        assertEquals(recoveryPath, outcome.recoveryPath)
        assertContentEquals(externalBytes, mirror.writes[recoveryPath])
        assertContentEquals(newBytes, mirror.writes[path])
        assertContentEquals(newBytes, external.currentBytes)
        assertEquals(2, outcome.result.revision)
        assertEquals(FileFingerprint.of(newBytes), state.state[path]?.fingerprint)
    }

    @Test
    fun `use mine refuses when external changed again after the dialog`() {
        val oldFingerprint = FileFingerprint.of(oldBytes)
        val state = stateWith(path, oldFingerprint)
        val mirror = FakeMirror()
        val external = FakeExternal("changed again\n".toByteArray(Charsets.UTF_8))
        val pipeline = SavePipeline(state, mirror, external)
        val conflict = SaveConflict(
            relativePath = path,
            manifestFingerprint = oldFingerprint,
            externalFingerprint = FileFingerprint.of("stale dialog\n".toByteArray()),
        )

        val outcome = assertIs<ConflictOutcome.ConflictAgain>(
            pipeline.resolve(conflict, ConflictResolution.USE_MINE, newBytes),
        )

        assertEquals(FileFingerprint.of(external.currentBytes!!), outcome.conflict.externalFingerprint)
        assertEquals(0, mirror.writes.size)
        assertEquals(0, external.writes.size)
        assertEquals(0, state.upserts)
    }

    @Test
    fun `use mine does not overwrite when recovery backup fails`() {
        val externalBytes = "changed externally\n".toByteArray(Charsets.UTF_8)
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val mirror = FakeMirror().apply { error = IOException("backup failed") }
        val external = FakeExternal(externalBytes)
        val pipeline = SavePipeline(state, mirror, external)
        val conflict = SaveConflict(
            relativePath = path,
            manifestFingerprint = FileFingerprint.of(oldBytes),
            externalFingerprint = FileFingerprint.of(externalBytes),
        )

        val error = assertIs<ConflictOutcome.Error>(
            pipeline.resolve(conflict, ConflictResolution.USE_MINE, newBytes),
        )

        assertEquals(SaveErrorCode.PROVIDER_ERROR, error.code)
        assertEquals(0, external.writes.size)
        assertEquals(0, state.upserts)
        assertEquals(1, state.state[path]?.revision)
    }

    @Test
    fun `keep theirs reloads external bytes and updates mirror and revision`() {
        val externalBytes = "external version\n".toByteArray(Charsets.UTF_8)
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val mirror = FakeMirror()
        val external = FakeExternal(externalBytes)
        val pipeline = SavePipeline(state, mirror, external, now = { SYNCED_AT })
        val conflict = SaveConflict(
            relativePath = path,
            manifestFingerprint = FileFingerprint.of(oldBytes),
            externalFingerprint = FileFingerprint.of(externalBytes),
        )

        val outcome = assertIs<ConflictOutcome.TheirsLoaded>(
            pipeline.resolve(conflict, ConflictResolution.KEEP_THEIRS, newBytes),
        )

        assertContentEquals(externalBytes, outcome.bytes)
        assertContentEquals(externalBytes, mirror.writes[path])
        assertEquals(0, external.writes.size)
        assertEquals(2, outcome.revision)
        assertEquals(FileFingerprint.of(externalBytes), state.state[path]?.fingerprint)
    }

    @Test
    fun `keep theirs reports missing external file`() {
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val pipeline = SavePipeline(state, FakeMirror(), FakeExternal(null))
        val conflict = SaveConflict(
            relativePath = path,
            manifestFingerprint = FileFingerprint.of(oldBytes),
            externalFingerprint = FileFingerprint.of(oldBytes),
        )

        val error = assertIs<ConflictOutcome.Error>(
            pipeline.resolve(conflict, ConflictResolution.KEEP_THEIRS, newBytes),
        )

        assertEquals(SaveErrorCode.FILE_MISSING, error.code)
    }

    @Test
    fun `save copy avoids an existing name and leaves the original untouched`() {
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val mirror = FakeMirror()
        val external = FakeExternal("external\n".toByteArray(Charsets.UTF_8))
        val pipeline = SavePipeline(state, mirror, external, now = { SYNCED_AT })
        val first = conflictCopyName("todo.org", SYNCED_AT)
        external.copies[first] = "already here\n".toByteArray(Charsets.UTF_8)
        val conflict = SaveConflict(
            relativePath = path,
            manifestFingerprint = FileFingerprint.of(oldBytes),
            externalFingerprint = FileFingerprint.of(external.currentBytes!!),
        )

        val outcome = assertIs<ConflictOutcome.CopySaved>(
            pipeline.resolve(conflict, ConflictResolution.SAVE_COPY, newBytes),
        )

        assertEquals(conflictCopyName("todo.org", SYNCED_AT, 1), outcome.fileName)
        assertContentEquals(newBytes, external.copies[outcome.fileName])
        assertContentEquals("already here\n".toByteArray(Charsets.UTF_8), external.copies[first])
        assertEquals(0, mirror.writes.size)
        assertEquals(0, external.writes.size)
        assertEquals(0, state.upserts)
    }

    @Test
    fun `saving again after use mine succeeds without another conflict`() {
        val externalBytes = "external\n".toByteArray(Charsets.UTF_8)
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val external = FakeExternal(externalBytes)
        val pipeline = SavePipeline(state, FakeMirror(), external, now = { SYNCED_AT })
        val conflict = SaveConflict(
            relativePath = path,
            manifestFingerprint = FileFingerprint.of(oldBytes),
            externalFingerprint = FileFingerprint.of(externalBytes),
        )
        assertIs<ConflictOutcome.MineSaved>(
            pipeline.resolve(conflict, ConflictResolution.USE_MINE, newBytes),
        )

        val second = assertIs<SaveOutcome.Saved>(pipeline.save(path, newBytes))

        assertEquals(3, second.result.revision)
        assertEquals(FileFingerprint.of(newBytes), external.currentFingerprint())
    }

    @Test
    fun `saving a copy twice never overwrites the first copy`() {
        val externalBytes = "external\n".toByteArray(Charsets.UTF_8)
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val external = FakeExternal(externalBytes)
        val pipeline = SavePipeline(state, FakeMirror(), external, now = { SYNCED_AT })
        val conflict = SaveConflict(
            relativePath = path,
            manifestFingerprint = FileFingerprint.of(oldBytes),
            externalFingerprint = FileFingerprint.of(externalBytes),
        )

        val first = assertIs<ConflictOutcome.CopySaved>(
            pipeline.resolve(conflict, ConflictResolution.SAVE_COPY, newBytes),
        )
        val second = assertIs<ConflictOutcome.CopySaved>(
            pipeline.resolve(conflict, ConflictResolution.SAVE_COPY, newBytes),
        )

        assertEquals(conflictCopyName("todo.org", SYNCED_AT), first.fileName)
        assertEquals(conflictCopyName("todo.org", SYNCED_AT, 1), second.fileName)
        assertContentEquals(newBytes, external.copies[first.fileName])
        assertContentEquals(newBytes, external.copies[second.fileName])
    }

    @Test
    fun `save copy works when the original is missing`() {
        val state = stateWith(path, FileFingerprint.of(oldBytes))
        val mirror = FakeMirror()
        val external = FakeExternal(null)
        val pipeline = SavePipeline(state, mirror, external, now = { SYNCED_AT })

        val outcome = assertIs<ConflictOutcome.CopySaved>(
            pipeline.saveCopy(path, newBytes),
        )

        assertEquals(conflictCopyName("todo.org", SYNCED_AT), outcome.fileName)
        assertContentEquals(newBytes, external.copies[outcome.fileName])
        assertEquals(0, mirror.writes.size)
        assertEquals(0, state.upserts)
    }

    @Test
    fun `create writes a new file and records the first revision`() {
        val state = FakeStateStore(FileState())
        val mirror = FakeMirror()
        val external = FakeExternal(null)
        val pipeline = SavePipeline(state, mirror, external, now = { SYNCED_AT })

        val saved = assertIs<SaveOutcome.Saved>(pipeline.create(path, newBytes))

        assertEquals(1, saved.result.revision)
        assertContentEquals(newBytes, external.currentBytes)
        assertEquals(1, external.creates.size)
        assertEquals(0, external.writes.size)
        assertContentEquals(newBytes, mirror.writes[path])
        assertEquals(FileFingerprint.of(newBytes), state.state[path]?.fingerprint)
    }

    @Test
    fun `create refuses when the file appeared in the meantime`() {
        val state = FakeStateStore(FileState())
        val mirror = FakeMirror()
        val external = FakeExternal(oldBytes)
        val pipeline = SavePipeline(state, mirror, external)

        val conflict = assertIs<SaveOutcome.Conflict>(pipeline.create(path, newBytes))

        assertNull(conflict.conflict.manifestFingerprint)
        assertEquals(FileFingerprint.of(oldBytes), conflict.conflict.externalFingerprint)
        assertEquals(0, external.creates.size)
        assertEquals(0, mirror.writes.size)
        assertEquals(0, state.upserts)
    }

    @Test
    fun `create failure after mirror keeps the recovery copy`() {
        val state = FakeStateStore(FileState())
        val mirror = FakeMirror()
        val external = FakeExternal(null).apply {
            createError = IOException("create failed")
        }
        val pipeline = SavePipeline(state, mirror, external)

        val error = assertIs<SaveOutcome.Error>(pipeline.create(path, newBytes))

        assertEquals(SaveErrorCode.PROVIDER_ERROR, error.code)
        assertTrue(error.mirrorWritten)
        assertContentEquals(newBytes, mirror.writes[path])
        assertEquals(0, state.upserts)
    }

    @Test
    fun `cancellation is rethrown instead of becoming an error`() {
        val external = FakeExternal(oldBytes).apply {
            fingerprintError = CancellationException("cancelled")
        }
        val pipeline = pipeline(stateWith(path, FileFingerprint.of(oldBytes)), external = external)

        assertFailsWith<CancellationException> {
            pipeline.save(path, newBytes)
        }
    }

    private fun pipeline(
        state: FakeStateStore,
        mirror: FakeMirror = FakeMirror(),
        external: FakeExternal,
    ): SavePipeline = SavePipeline(state, mirror, external, now = { SYNCED_AT })

    private fun stateWith(path: String, fingerprint: FileFingerprint): FakeStateStore =
        FakeStateStore(
            FileState(
                nextRevision = 2,
                files = mapOf(
                    path to TrackedFile(
                        relativePath = path,
                        fingerprint = fingerprint,
                        revision = 1,
                        syncedAtEpochMillis = 0,
                    ),
                ),
            ),
        )

    private class FakeStateStore(var state: FileState) : SaveStateStore {

        var upserts: Int = 0
            private set
        var loadError: Exception? = null
        var upsertError: Exception? = null

        override fun load(): FileState {
            loadError?.let { throw it }
            return state
        }

        override fun upsert(update: FileStateUpdate): TrackedFile {
            upsertError?.let { throw it }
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
            upserts++
            return tracked
        }
    }

    private class FakeMirror : SaveMirror {

        val writes = linkedMapOf<String, ByteArray>()
        var error: Exception? = null

        override fun write(relativePath: String, bytes: ByteArray) {
            error?.let { throw it }
            writes[relativePath] = bytes.copyOf()
        }
    }

    private class FakeExternal(
        var currentBytes: ByteArray?,
        private val fallback: Boolean = false,
        private val mtime: Long? = null,
    ) : SaveExternalFile {

        val writes = mutableListOf<ByteArray>()
        val creates = mutableListOf<ByteArray>()
        var fingerprintError: Exception? = null
        var writeError: Exception? = null
        var createError: Exception? = null
        var readError: Exception? = null
        var copyExistsError: Exception? = null
        var copyError: Exception? = null
        var copyNameOverride: String? = null
        val copies = linkedMapOf<String, ByteArray>()

        override fun currentFingerprint(): FileFingerprint? {
            fingerprintError?.let { throw it }
            return currentBytes?.let { FileFingerprint.of(it, mtime) }
        }

        override fun readCurrentBytes(): ByteArray? {
            readError?.let { throw it }
            return currentBytes?.copyOf()
        }

        override fun write(bytes: ByteArray): ExternalWriteResult {
            writeError?.let { throw it }
            writes += bytes.copyOf()
            currentBytes = bytes.copyOf()
            return ExternalWriteResult(usedFallback = fallback)
        }

        override fun create(bytes: ByteArray): ExternalWriteResult {
            createError?.let { throw it }
            creates += bytes.copyOf()
            currentBytes = bytes.copyOf()
            return ExternalWriteResult(usedFallback = false)
        }

        override fun copyExists(fileName: String): Boolean {
            copyExistsError?.let { throw it }
            return fileName in copies
        }

        override fun createCopy(fileName: String, bytes: ByteArray): String {
            copyError?.let { throw it }
            copies[fileName] = bytes.copyOf()
            return copyNameOverride ?: fileName
        }
    }

    private companion object {
        const val SYNCED_AT = 123_456L
    }
}
