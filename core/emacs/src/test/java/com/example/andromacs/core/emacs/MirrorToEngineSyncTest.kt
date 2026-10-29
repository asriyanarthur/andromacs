package com.example.andromacs.core.emacs

import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileState
import com.example.andromacs.core.io.mirror.TrackedFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlinx.coroutines.runBlocking

/** Mirror→engine revision reconciliation (T-049). */
class MirrorToEngineSyncTest {

    private fun tracked(
        path: String,
        revision: Long,
        hash: String = "hash-$path",
    ) = TrackedFile(
        relativePath = path,
        fingerprint = FileFingerprint(hash, sizeBytes = 10, lastModifiedEpochMillis = null),
        revision = revision,
        syncedAtEpochMillis = 0,
    )

    private fun manifest(vararg files: TrackedFile) = FileState(
        nextRevision = (files.maxOfOrNull { it.revision } ?: 0) + 1,
        files = files.associateBy { it.relativePath },
    )

    private class RecordingEngine(
        val delegate: FakeEmacsEngine = FakeEmacsEngine(),
    ) : EmacsEngine by delegate {

        val indexes = mutableListOf<FileIndexParams>()
        val changes = mutableListOf<FileChangedParams>()

        override suspend fun fileIndex(
            request: FileIndexParams,
            timeout: Duration,
        ): EngineResult<FileIndexResult> {
            indexes += request
            return delegate.fileIndex(request, timeout)
        }

        override suspend fun fileChanged(
            request: FileChangedParams,
            timeout: Duration,
        ): EngineResult<AckResult> {
            changes += request
            return delegate.fileChanged(request, timeout)
        }
    }

    @Test
    fun `first reconciliation indexes every manifest file`() = runBlocking<Unit> {
        val engine = RecordingEngine()
        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))
        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))
        val sync = MirrorToEngineSync(engine = { engine })
        val manifest = manifest(tracked("a.org", 1), tracked("b.org", 2))

        val outcome = sync.reconcile(manifest)

        assertEquals(MirrorEngineSyncOutcome.Synced(indexed = 2, changed = 0), outcome)
        assertEquals(listOf("a.org", "b.org"), engine.indexes.map { it.path })
        assertEquals(listOf("hash-a.org", "hash-b.org"), engine.indexes.map { it.hash })
        assertEquals(listOf(1L, 2L), engine.indexes.map { it.revision })
        assertTrue(engine.changes.isEmpty())
    }

    @Test
    fun `unchanged revisions send nothing`() = runBlocking<Unit> {
        val engine = RecordingEngine()
        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))
        val sync = MirrorToEngineSync(engine = { engine })
        val manifest = manifest(tracked("a.org", 1))
        sync.reconcile(manifest)

        val second = sync.reconcile(manifest)

        assertEquals(MirrorEngineSyncOutcome.Synced(indexed = 0, changed = 0), second)
        assertEquals(1, engine.indexes.size)
        assertTrue(sync.isFresh(manifest))
    }

    @Test
    fun `known file with a new revision uses file changed without content`() = runBlocking<Unit> {
        val engine = RecordingEngine()
        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))
        val sync = MirrorToEngineSync(engine = { engine })
        sync.reconcile(manifest(tracked("a.org", 1)))

        engine.delegate.enqueueSuccess(AckResult())
        val outcome = sync.reconcile(manifest(tracked("a.org", 2, hash = "hash-new")))

        assertEquals(MirrorEngineSyncOutcome.Synced(indexed = 0, changed = 1), outcome)
        val change = engine.changes.single()
        assertEquals("a.org", change.path)
        assertEquals(2L, change.revision)
        assertNull(change.range)
        assertNull(change.patch)
        assertEquals(1, engine.indexes.size)
    }

    @Test
    fun `unavailable engine skips silently and catches up when available`() = runBlocking<Unit> {
        val engine = RecordingEngine(FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE))
        val sync = MirrorToEngineSync(engine = { engine })
        val manifest = manifest(tracked("a.org", 1), tracked("b.org", 2))

        assertEquals(MirrorEngineSyncOutcome.EngineUnavailable, sync.reconcile(manifest))
        assertTrue(engine.indexes.isEmpty())
        assertFalse(sync.isFresh(manifest))

        engine.delegate.setAvailability(EngineAvailability.AVAILABLE)
        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))
        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))

        val caughtUp = sync.reconcile(manifest)

        assertEquals(MirrorEngineSyncOutcome.Synced(indexed = 2, changed = 0), caughtUp)
        assertEquals(listOf("a.org", "b.org"), engine.indexes.map { it.path })
        assertTrue(sync.isFresh(manifest))
    }

    @Test
    fun `failed call stops the pass and resumes from the failing file`() = runBlocking<Unit> {
        val engine = RecordingEngine()
        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))
        engine.delegate.enqueueError(RpcError.of(EmacsErrorCode.CRASHED, "index failed"))
        val sync = MirrorToEngineSync(engine = { engine })
        val manifest = manifest(tracked("a.org", 1), tracked("b.org", 2), tracked("c.org", 3))

        val failed = assertIs<MirrorEngineSyncOutcome.Failed>(sync.reconcile(manifest))
        assertEquals("index failed", failed.reason)
        assertEquals(listOf("a.org", "b.org"), engine.indexes.map { it.path })
        assertFalse(sync.isFresh(manifest))

        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))
        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))

        val resumed = sync.reconcile(manifest)

        assertEquals(MirrorEngineSyncOutcome.Synced(indexed = 2, changed = 0), resumed)
        assertEquals(listOf("a.org", "b.org", "b.org", "c.org"), engine.indexes.map { it.path })
        assertTrue(sync.isFresh(manifest))
    }

    @Test
    fun `deleted file is forgotten and indexed again when it returns`() = runBlocking<Unit> {
        val engine = RecordingEngine()
        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))
        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))
        val sync = MirrorToEngineSync(engine = { engine })
        val both = manifest(tracked("a.org", 1), tracked("b.org", 2))
        sync.reconcile(both)

        val withoutA = manifest(tracked("b.org", 2))
        assertEquals(
            MirrorEngineSyncOutcome.Synced(indexed = 0, changed = 0),
            sync.reconcile(withoutA),
        )

        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))
        val returned = sync.reconcile(both)

        assertEquals(MirrorEngineSyncOutcome.Synced(indexed = 1, changed = 0), returned)
        assertEquals(listOf("a.org", "b.org", "a.org"), engine.indexes.map { it.path })
    }

    @Test
    fun `unsafe manifest paths are never sent`() = runBlocking<Unit> {
        val engine = RecordingEngine()
        engine.delegate.enqueueSuccess(FileIndexResult(indexed = 1))
        val sync = MirrorToEngineSync(engine = { engine })
        val manifest = manifest(
            tracked("../escape.org", 1),
            tracked("/absolute.org", 2),
            tracked("safe.org", 3),
        )

        val outcome = sync.reconcile(manifest)

        assertEquals(MirrorEngineSyncOutcome.Synced(indexed = 1, changed = 0), outcome)
        assertEquals(listOf("safe.org"), engine.indexes.map { it.path })
    }

    @Test
    fun `index and change requests carry no file content`() {
        val index = EmacsCall.FileIndex(
            FileIndexParams(path = "a.org", hash = "abc", revision = 7),
        ).toRequest(id = 1)
        val change = EmacsCall.FileChanged(
            FileChangedParams(path = "a.org", revision = 8),
        ).toRequest(id = 2)

        val indexJson = JsonRpcCodec.encodeNdjson(index)
        val changeJson = JsonRpcCodec.encodeNdjson(change)

        assertTrue(indexJson.contains("\"hash\""), indexJson)
        assertTrue(indexJson.contains("\"revision\""), indexJson)
        assertTrue(!indexJson.contains("content"), indexJson)
        assertTrue(!indexJson.contains("body"), indexJson)
        assertTrue(changeJson.contains("\"patch\":null"), changeJson)
        assertTrue(!changeJson.contains("content"), changeJson)
    }
}
