package com.example.andromacs.feature.capture

import com.example.andromacs.core.editor.CaptureFormat
import com.example.andromacs.core.emacs.CaptureRenderResult
import com.example.andromacs.core.emacs.EmacsCaptureSource
import com.example.andromacs.core.emacs.EmacsErrorCode
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.emacs.RpcError
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.CaptureOutcome
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveSuccess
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
 * JVM tests for the Emacs capture mode (T-094, S-016 US-21). The fake writer
 * models the real pipeline's compare-and-swap re-check and holds the "file"
 * bytes, so TC-5 (CAS refusal → file untouched) and TC-6 (cancel → no write)
 * are provable without SAF.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EmacsCaptureViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `render success shows a preview and writes nothing`() = runTest {
        val engine = FakeEmacsEngine().apply {
            enqueueSuccess(CaptureRenderResult("* T\nbody\n", 2))
        }
        val writer = FakeWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.onTitleChanged("T")
        viewModel.render()
        advanceUntilIdle()

        val preview = viewModel.state.value.preview
        assertNotNull(preview)
        assertEquals("* T\nbody\n", preview!!.insert)
        assertEquals(2, preview.line)
        assertEquals(0, writer.writeCalls)
        assertArrayEquals(writer.original, writer.fileBytes)
    }

    @Test
    fun `render CAS conflict marks stale and writes nothing`() = runTest {
        val engine = FakeEmacsEngine().apply {
            enqueueError(RpcError.of(EmacsErrorCode.CONFLICT, "mismatch"))
        }
        val writer = FakeWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.render()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.stale)
        assertEquals(EmacsCaptureError.STALE, viewModel.state.value.error)
        assertNull(viewModel.state.value.preview)
        assertEquals(0, writer.writeCalls)
        assertArrayEquals(writer.original, writer.fileBytes)
    }

    @Test
    fun `render timeout surfaces TIMEOUT`() = runTest {
        val engine = FakeEmacsEngine().apply { enqueueTimeout() }
        val viewModel = viewModel(engine, FakeWriter(), testScheduler)

        viewModel.render()
        advanceUntilIdle()

        assertEquals(EmacsCaptureError.TIMEOUT, viewModel.state.value.error)
    }

    @Test
    fun `render with unavailable engine surfaces UNAVAILABLE`() = runTest {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val viewModel = viewModel(engine, FakeWriter(), testScheduler)

        viewModel.render()
        advanceUntilIdle()

        assertEquals(EmacsCaptureError.UNAVAILABLE, viewModel.state.value.error)
    }

    @Test
    fun `render with untracked target surfaces NOT_SYNCED`() = runTest {
        val engine = FakeEmacsEngine()
        val writer = FakeWriter().apply { tracked = false }
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.render()
        advanceUntilIdle()

        assertEquals(EmacsCaptureError.NOT_SYNCED, viewModel.state.value.error)
        assertEquals(0, writer.writeCalls)
    }

    @Test
    fun `write applies the proposal and grows the revision`() = runTest {
        val engine = FakeEmacsEngine().apply {
            enqueueSuccess(CaptureRenderResult("* New\n", 2))
        }
        val writer = FakeWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.render()
        advanceUntilIdle()
        viewModel.write()
        advanceUntilIdle()

        assertEquals(1, writer.writeCalls)
        assertNotNull(viewModel.state.value.completed)
        assertEquals("* A\nbody\n* New\n", writer.fileBytes.toString(Charsets.UTF_8))
        assertEquals(6, writer.revision)
    }

    @Test
    fun `TC-5 write CAS refusal leaves the file untouched`() = runTest {
        val engine = FakeEmacsEngine().apply {
            enqueueSuccess(CaptureRenderResult("* New\n", 2))
        }
        val writer = FakeWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.render()
        advanceUntilIdle()
        // The file changes externally after the preview was computed.
        writer.simulateExternalEdit("* A\nbody changed\n")

        viewModel.write()
        advanceUntilIdle()

        assertEquals(1, writer.writeCalls)
        assertTrue(viewModel.state.value.stale)
        assertEquals(EmacsCaptureError.STALE, viewModel.state.value.error)
        assertNull(viewModel.state.value.completed)
        // The external version is intact; the proposal was NOT applied.
        assertEquals("* A\nbody changed\n", writer.fileBytes.toString(Charsets.UTF_8))
    }

    @Test
    fun `TC-6 cancel discards the preview and writes nothing`() = runTest {
        val engine = FakeEmacsEngine().apply {
            enqueueSuccess(CaptureRenderResult("* New\n", 2))
        }
        val writer = FakeWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.render()
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.preview)

        viewModel.cancelPreview()
        advanceUntilIdle()

        assertNull(viewModel.state.value.preview)
        assertFalse(viewModel.state.value.stale)
        assertEquals(0, writer.writeCalls)
        assertArrayEquals(writer.original, writer.fileBytes)
    }

    @Test
    fun `re-render after stale requests a fresh proposal`() = runTest {
        val engine = FakeEmacsEngine().apply {
            enqueueError(RpcError.of(EmacsErrorCode.CONFLICT, "mismatch"))
            enqueueSuccess(CaptureRenderResult("* Fresh\n", 2))
        }
        val writer = FakeWriter()
        val viewModel = viewModel(engine, writer, testScheduler)

        viewModel.render()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.stale)

        viewModel.reRender()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.stale)
        assertNotNull(viewModel.state.value.preview)
        assertEquals("* Fresh\n", viewModel.state.value.preview!!.insert)
    }

    private fun viewModel(
        engine: FakeEmacsEngine,
        writer: FakeWriter,
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
    ) = EmacsCaptureViewModel(
        source = EmacsCaptureSource(engine = { engine }),
        writer = writer,
        ioDispatcher = UnconfinedTestDispatcher(scheduler),
    )

    /** Models the save pipeline's CAS re-check over an in-memory "file". */
    private class FakeWriter : EmacsCaptureWriter {
        val original: ByteArray = "* A\nbody\n".toByteArray()
        var fileBytes: ByteArray = original.copyOf()
        var revision: Long = 5
        var hash: String = FileFingerprint.of(fileBytes).sha256Hex
        var tracked: Boolean = true
        var writeCalls: Int = 0
            private set

        fun simulateExternalEdit(content: String) {
            fileBytes = content.toByteArray()
            revision += 1
            hash = FileFingerprint.of(fileBytes).sha256Hex
        }

        override suspend fun targetState(relativePath: String): EmacsCaptureTarget? =
            if (tracked) EmacsCaptureTarget(revision, hash) else null

        override suspend fun captureEmacs(
            targetPath: String,
            insert: String,
            line: Int,
            expectedRevision: Long,
            expectedHash: String,
        ): CaptureOutcome {
            writeCalls++
            if (expectedRevision != revision || !expectedHash.equals(hash, ignoreCase = true)) {
                return CaptureOutcome.Error(SaveErrorCode.CONFLICT, "stale")
            }
            val newBytes = CaptureFormat.insertAtLine(fileBytes, line, insert)
            fileBytes = newBytes
            revision += 1
            hash = FileFingerprint.of(newBytes).sha256Hex
            return CaptureOutcome.Appended(
                SaveSuccess(targetPath, FileFingerprint.of(newBytes), revision, usedFallback = false),
            )
        }
    }
}
