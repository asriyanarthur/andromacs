package com.example.andromacs.feature.refile

import com.example.andromacs.core.editor.RefilePlanFormat
import com.example.andromacs.core.emacs.EmacsErrorCode
import com.example.andromacs.core.emacs.EmacsRefileSource
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.emacs.JsonValue
import com.example.andromacs.core.emacs.RefilePlanResult
import com.example.andromacs.core.emacs.RpcError
import com.example.andromacs.core.emacs.jsonObject
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.RefileCommitOutcome
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SavePreflight
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests for the Emacs refile mode (T-095, S-016 US-22). The fake writer
 * models the real pipeline's two-file compare-and-swap re-check and holds both
 * "files", so TC-5 (CAS refusal → both files untouched), cancel (no write) and
 * the rollback path are provable without SAF.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EmacsRefileViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val plan = RefilePlanResult(rangeStart = 3, rangeEnd = 6, line = 3, text = "** Moved\nmoved body\n\n")

    @Test
    fun `plan success shows a two-file preview and writes nothing`() = runTest {
        val engine = FakeEmacsEngine().apply { enqueueSuccess(plan) }
        val writer = FakeRefileWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.selectFile("target.org")
        advanceUntilIdle()
        viewModel.selectHeadline(Headline(level = 1, title = "Target", startLine = 0, endLine = 3))
        viewModel.planEmacs()
        advanceUntilIdle()

        val preview = viewModel.state.value.preview
        assertNotNull(preview)
        assertEquals("** Moved\nmoved body\n\n", preview!!.text)
        assertEquals(3, preview.rangeStart)
        assertEquals(6, preview.rangeEnd)
        assertEquals(3, preview.targetLine)
        assertEquals("* Moved\nmoved body\n", preview.removedText)
        assertEquals(0, writer.writeCalls)
        assertArrayEquals(writer.sourceOriginal, writer.sourceBytes)
        assertArrayEquals(writer.targetOriginal, writer.targetBytes)
    }

    @Test
    fun `plan CAS conflict marks stale and writes nothing`() = runTest {
        val engine = FakeEmacsEngine().apply {
            enqueueError(RpcError.of(EmacsErrorCode.CONFLICT, "mismatch"))
        }
        val writer = FakeRefileWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.selectFile("target.org")
        advanceUntilIdle()
        viewModel.selectRoot()
        viewModel.planEmacs()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.stale)
        assertEquals(EmacsRefileError.STALE, viewModel.state.value.emacsError)
        assertNull(viewModel.state.value.preview)
        assertEquals(0, writer.writeCalls)
    }

    @Test
    fun `plan timeout surfaces TIMEOUT`() = runTest {
        val engine = FakeEmacsEngine().apply { enqueueTimeout() }
        val viewModel = viewModel(engine, FakeRefileWriter(), testScheduler)

        viewModel.selectFile("target.org")
        advanceUntilIdle()
        viewModel.selectRoot()
        viewModel.planEmacs()
        advanceUntilIdle()

        assertEquals(EmacsRefileError.TIMEOUT, viewModel.state.value.emacsError)
    }

    @Test
    fun `plan with unavailable engine surfaces UNAVAILABLE`() = runTest {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val viewModel = viewModel(engine, FakeRefileWriter(), testScheduler)

        viewModel.selectFile("target.org")
        advanceUntilIdle()
        viewModel.selectRoot()
        viewModel.planEmacs()
        advanceUntilIdle()

        assertEquals(EmacsRefileError.UNAVAILABLE, viewModel.state.value.emacsError)
    }

    @Test
    fun `plan with untracked target surfaces NOT_SYNCED`() = runTest {
        val engine = FakeEmacsEngine()
        val writer = FakeRefileWriter().apply { tracked = false }
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.selectFile("target.org")
        advanceUntilIdle()
        viewModel.selectRoot()
        viewModel.planEmacs()
        advanceUntilIdle()

        assertEquals(EmacsRefileError.NOT_SYNCED, viewModel.state.value.emacsError)
        assertEquals(0, writer.writeCalls)
    }

    @Test
    fun `plan same file surfaces SAME_FILE without a request`() = runTest {
        val engine = FakeEmacsEngine()
        val writer = FakeRefileWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.selectFile("source.org")
        advanceUntilIdle()
        viewModel.selectRoot()
        viewModel.planEmacs()
        advanceUntilIdle()

        assertEquals(EmacsRefileError.SAME_FILE, viewModel.state.value.emacsError)
        assertNull(viewModel.state.value.preview)
        assertEquals(0, writer.writeCalls)
    }

    @Test
    fun `plan too-large refusal surfaces TOO_LARGE`() = runTest {
        val engine = FakeEmacsEngine().apply {
            enqueueError(
                RpcError(
                    code = EmacsErrorCode.INVALID_PARAMS.code,
                    message = "subtree is too large",
                    data = jsonObject("reason" to JsonValue.Str("too-large")),
                ),
            )
        }
        val viewModel = viewModel(engine, FakeRefileWriter(), testScheduler)

        viewModel.selectFile("target.org")
        advanceUntilIdle()
        viewModel.selectRoot()
        viewModel.planEmacs()
        advanceUntilIdle()

        assertEquals(EmacsRefileError.TOO_LARGE, viewModel.state.value.emacsError)
    }

    @Test
    fun `write applies the plan to both files and grows revisions`() = runTest {
        val engine = FakeEmacsEngine().apply { enqueueSuccess(plan) }
        val writer = FakeRefileWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.selectFile("target.org")
        advanceUntilIdle()
        viewModel.selectHeadline(Headline(level = 1, title = "Target", startLine = 0, endLine = 3))
        viewModel.planEmacs()
        advanceUntilIdle()
        viewModel.writeEmacs()
        advanceUntilIdle()

        assertEquals(1, writer.writeCalls)
        assertTrue(viewModel.state.value.moved)
        assertEquals("* Keep\nkeep body\n\n* Tail\ntail body\n", writer.sourceBytes.toString(Charsets.UTF_8))
        assertEquals(
            "* Target\nbody\n\n** Moved\nmoved body\n\n* Sibling\nsibling body\n",
            writer.targetBytes.toString(Charsets.UTF_8),
        )
        assertEquals(6, writer.sourceRevision)
        assertEquals(6, writer.targetRevision)
    }

    @Test
    fun `TC-5 write CAS refusal leaves both files untouched`() = runTest {
        val engine = FakeEmacsEngine().apply { enqueueSuccess(plan) }
        val writer = FakeRefileWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.selectFile("target.org")
        advanceUntilIdle()
        viewModel.selectHeadline(Headline(level = 1, title = "Target", startLine = 0, endLine = 3))
        viewModel.planEmacs()
        advanceUntilIdle()
        // The source changes externally after the preview was computed.
        writer.simulateExternalSourceEdit("* Keep\nkeep body changed\n\n* Moved\nmoved body\n\n* Tail\ntail body\n")

        viewModel.writeEmacs()
        advanceUntilIdle()

        assertEquals(1, writer.writeCalls)
        assertTrue(viewModel.state.value.stale)
        assertEquals(EmacsRefileError.STALE, viewModel.state.value.emacsError)
        assertFalse(viewModel.state.value.moved)
        // The external version is intact; the plan was NOT applied to either file.
        assertEquals(
            "* Keep\nkeep body changed\n\n* Moved\nmoved body\n\n* Tail\ntail body\n",
            writer.sourceBytes.toString(Charsets.UTF_8),
        )
        assertArrayEquals(writer.targetOriginal, writer.targetBytes)
    }

    @Test
    fun `cancel discards the preview and writes nothing`() = runTest {
        val engine = FakeEmacsEngine().apply { enqueueSuccess(plan) }
        val writer = FakeRefileWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.selectFile("target.org")
        advanceUntilIdle()
        viewModel.selectHeadline(Headline(level = 1, title = "Target", startLine = 0, endLine = 3))
        viewModel.planEmacs()
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.preview)

        viewModel.cancelPreview()
        advanceUntilIdle()

        assertNull(viewModel.state.value.preview)
        assertFalse(viewModel.state.value.stale)
        assertEquals(0, writer.writeCalls)
        assertArrayEquals(writer.sourceOriginal, writer.sourceBytes)
        assertArrayEquals(writer.targetOriginal, writer.targetBytes)
    }

    @Test
    fun `re-plan after stale requests a fresh proposal`() = runTest {
        val engine = FakeEmacsEngine().apply {
            enqueueError(RpcError.of(EmacsErrorCode.CONFLICT, "mismatch"))
            enqueueSuccess(plan)
        }
        val writer = FakeRefileWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.selectFile("target.org")
        advanceUntilIdle()
        viewModel.selectRoot()
        viewModel.planEmacs()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.stale)

        viewModel.rePlan()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.stale)
        assertNotNull(viewModel.state.value.preview)
    }

    @Test
    fun `write partial failure reports the source rollback`() = runTest {
        val engine = FakeEmacsEngine().apply { enqueueSuccess(plan) }
        val writer = FakeRefileWriter().apply { failTarget = true }
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.selectFile("target.org")
        advanceUntilIdle()
        viewModel.selectHeadline(Headline(level = 1, title = "Target", startLine = 0, endLine = 3))
        viewModel.planEmacs()
        advanceUntilIdle()
        viewModel.writeEmacs()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.moved)
        assertEquals(RefileFailure.SAVE_ERROR, viewModel.state.value.failure)
        assertEquals(true, viewModel.state.value.partialRolledBack)
        // The source was rolled back to its original bytes.
        assertArrayEquals(writer.sourceOriginal, writer.sourceBytes)
    }

    private fun viewModel(
        engine: FakeEmacsEngine,
        writer: FakeRefileWriter,
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
    ) = RefileViewModel(
        repository = FakeRefileRepository(),
        sourcePath = "source.org",
        sourceStartLine = 3,
        emacsSource = EmacsRefileSource(engine = { engine }),
        emacsWriter = writer,
        ioDispatcher = UnconfinedTestDispatcher(scheduler),
    )

    private class FakeRefileRepository : RefileRepository {
        override suspend fun listFiles(): List<String> = listOf("source.org", "target.org")
        override suspend fun loadOutline(relativePath: String): OrgDocument = OrgDocument(
            path = relativePath,
            lines = 5,
            roots = listOf(Headline(level = 1, title = "Target", startLine = 0, endLine = 3)),
        )
        override suspend fun refile(source: RefileSource, target: RefileTarget): RefileOutcome =
            RefileOutcome.Moved
    }

    /** Models the save pipeline's two-file CAS re-check over in-memory files. */
    private class FakeRefileWriter : EmacsRefileWriter {
        val sourceOriginal: ByteArray =
            "* Keep\nkeep body\n\n* Moved\nmoved body\n\n* Tail\ntail body\n".toByteArray()
        val targetOriginal: ByteArray = "* Target\nbody\n\n* Sibling\nsibling body\n".toByteArray()
        var sourceBytes: ByteArray = sourceOriginal.copyOf()
        var targetBytes: ByteArray = targetOriginal.copyOf()
        var sourceRevision: Long = 5
        var targetRevision: Long = 5
        var sourceHash: String = FileFingerprint.of(sourceBytes).sha256Hex
        var targetHash: String = FileFingerprint.of(targetBytes).sha256Hex
        var tracked: Boolean = true
        var failTarget: Boolean = false
        var writeCalls: Int = 0
            private set

        fun simulateExternalSourceEdit(content: String) {
            sourceBytes = content.toByteArray()
            sourceRevision += 1
            sourceHash = FileFingerprint.of(sourceBytes).sha256Hex
        }

        override suspend fun fileState(relativePath: String): EmacsRefileFileState? {
            if (!tracked) return null
            return when (relativePath) {
                "source.org" -> EmacsRefileFileState(sourceRevision, sourceHash)
                "target.org" -> EmacsRefileFileState(targetRevision, targetHash)
                else -> null
            }
        }

        override suspend fun readMirrorFile(relativePath: String): ByteArray? = when (relativePath) {
            "source.org" -> sourceBytes
            "target.org" -> targetBytes
            else -> null
        }

        override suspend fun refileEmacs(request: EmacsRefileWriteRequest): RefileCommitOutcome {
            writeCalls++
            if (request.sourceRevision != sourceRevision ||
                !request.sourceHash.equals(sourceHash, ignoreCase = true)
            ) {
                return conflict(request.sourcePath)
            }
            if (request.targetRevision != targetRevision ||
                !request.targetHash.equals(targetHash, ignoreCase = true)
            ) {
                return conflict(request.targetPath)
            }
            val applied = RefilePlanFormat.apply(
                sourceBytes, targetBytes,
                request.rangeStart, request.rangeEnd, request.targetLine, request.text,
            )
            if (failTarget) {
                // Source written then target failed: the pipeline rolls the source back.
                return RefileCommitOutcome.Partial(
                    failedPath = request.targetPath,
                    failure = SaveOutcome.Error(SaveErrorCode.PROVIDER_ERROR, "target failed"),
                    rolledBack = true,
                )
            }
            sourceBytes = applied.source
            targetBytes = applied.target
            sourceRevision += 1
            targetRevision += 1
            sourceHash = FileFingerprint.of(sourceBytes).sha256Hex
            targetHash = FileFingerprint.of(targetBytes).sha256Hex
            return RefileCommitOutcome.Committed
        }

        private fun conflict(path: String): RefileCommitOutcome.Rejected =
            RefileCommitOutcome.Rejected(
                relativePath = path,
                reason = SavePreflight.Conflict(
                    SaveConflict(path, null, FileFingerprint.of(sourceBytes)),
                ),
            )
    }
}