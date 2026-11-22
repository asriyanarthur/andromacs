package com.example.andromacs.feature.export

import android.net.Uri
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.emacs.NoopEmacsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * JVM tests of the Emacs export flow (T-096, S-016 US-23, ADR-0023 §3). An
 * in-memory repository stands in for the mirror/SAF: the temp-file lifecycle
 * (create → handoff → delete), the engine-off explanation (FR-7), timeout /
 * failure messages (FR-9) and cancel-cleanup are provable without a device.
 * Robolectric supplies a real [Uri] for the SAF-result path.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class EmacsExportViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        repository: FakeExportRepository,
        engine: EmacsEngine,
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
    ) = EmacsExportViewModel(
        repository = repository,
        engine = { engine },
        sourcePath = "demo.org",
        ioDispatcher = UnconfinedTestDispatcher(scheduler),
    )

    @Test
    fun `engine off opens the explanation, not the format choice`() = runTest {
        val repository = FakeExportRepository()
        val viewModel = viewModel(repository, NoopEmacsEngine(), testScheduler)

        viewModel.start()
        advanceUntilIdle()

        assertEquals(EmacsExportPhase.EngineRequired, viewModel.state.value.phase)
        viewModel.dismiss()
        assertEquals(EmacsExportPhase.Idle, viewModel.state.value.phase)
    }

    @Test
    fun `html export goes to the SAF handoff and copies then deletes the temp`() = runTest {
        val repository = FakeExportRepository()
        val viewModel = viewModel(repository, FakeEmacsEngine(), testScheduler)

        viewModel.start()
        viewModel.choose("html")
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(EmacsExportPhase.AwaitingSaf, state.phase)
        assertEquals("demo.html", state.displayName)
        assertEquals(1, state.safRequest)
        val temp = state.outputPath!!
        assertTrue(repository.files.containsKey(temp))

        val uri = Uri.parse("content://documents/demo.html")
        viewModel.onSafResult(uri)
        advanceUntilIdle()

        assertEquals(EmacsExportPhase.Done, viewModel.state.value.phase)
        assertEquals(1, repository.copyCalls)
        assertEquals(uri, repository.copiedUri)
        assertEquals("exported html", repository.copiedBytes?.toString(Charsets.UTF_8))
        // AC-3: the temp file is deleted after the handoff.
        assertFalse(repository.files.containsKey(temp))
        assertEquals(1, repository.deleteCalls)
    }

    @Test
    fun `txt export shows the text first, then saves through SAF`() = runTest {
        val repository = FakeExportRepository()
        val viewModel = viewModel(repository, FakeEmacsEngine(), testScheduler)

        viewModel.start()
        viewModel.choose("txt")
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(EmacsExportPhase.TextReady, state.phase)
        assertEquals("exported txt", state.text)
        assertEquals("demo.txt", state.displayName)
        assertEquals(0, state.safRequest)

        viewModel.saveText()
        advanceUntilIdle()
        assertEquals(EmacsExportPhase.AwaitingSaf, viewModel.state.value.phase)
        assertEquals(1, viewModel.state.value.safRequest)

        viewModel.onSafResult(Uri.parse("content://documents/demo.txt"))
        advanceUntilIdle()
        assertEquals(EmacsExportPhase.Done, viewModel.state.value.phase)
        assertTrue(repository.files.isEmpty())
    }

    @Test
    fun `cancelling the SAF dialog deletes the temp without a copy`() = runTest {
        val repository = FakeExportRepository()
        val viewModel = viewModel(repository, FakeEmacsEngine(), testScheduler)

        viewModel.start()
        viewModel.choose("html")
        advanceUntilIdle()
        val temp = viewModel.state.value.outputPath!!

        viewModel.onSafResult(null)
        advanceUntilIdle()

        assertEquals(EmacsExportPhase.Idle, viewModel.state.value.phase)
        assertEquals(0, repository.copyCalls)
        assertFalse(repository.files.containsKey(temp))
    }

    @Test
    fun `closing the txt preview deletes the temp`() = runTest {
        val repository = FakeExportRepository()
        val viewModel = viewModel(repository, FakeEmacsEngine(), testScheduler)

        viewModel.start()
        viewModel.choose("txt")
        advanceUntilIdle()
        val temp = viewModel.state.value.outputPath!!

        viewModel.cancel()
        advanceUntilIdle()

        assertEquals(EmacsExportPhase.Idle, viewModel.state.value.phase)
        assertFalse(repository.files.containsKey(temp))
        assertEquals(0, repository.copyCalls)
    }

    @Test
    fun `timeout shows a message and leaves no temp`() = runTest {
        val repository = FakeExportRepository().apply {
            nextOutcome = EmacsExportOutcome.Timeout
        }
        val viewModel = viewModel(repository, FakeEmacsEngine(), testScheduler)

        viewModel.start()
        viewModel.choose("html")
        advanceUntilIdle()

        assertEquals(EmacsExportPhase.Error, viewModel.state.value.phase)
        assertEquals(EmacsExportError.TIMEOUT, viewModel.state.value.error)
        assertTrue(repository.files.isEmpty())
        viewModel.dismiss()
        assertEquals(EmacsExportPhase.Idle, viewModel.state.value.phase)
    }

    @Test
    fun `engine failure shows a message and the app stays usable`() = runTest {
        val repository = FakeExportRepository().apply {
            nextOutcome = EmacsExportOutcome.Failed("bridge error")
        }
        val viewModel = viewModel(repository, FakeEmacsEngine(), testScheduler)

        viewModel.start()
        viewModel.choose("html")
        advanceUntilIdle()

        assertEquals(EmacsExportPhase.Error, viewModel.state.value.phase)
        assertEquals(EmacsExportError.ENGINE, viewModel.state.value.error)
        viewModel.dismiss()
        assertEquals(EmacsExportPhase.Idle, viewModel.state.value.phase)
    }

    @Test
    fun `no folder shows the no-folder message`() = runTest {
        val repository = FakeExportRepository().apply {
            nextOutcome = EmacsExportOutcome.NoFolder
        }
        val viewModel = viewModel(repository, FakeEmacsEngine(), testScheduler)

        viewModel.start()
        viewModel.choose("html")
        advanceUntilIdle()

        assertEquals(EmacsExportError.NO_FOLDER, viewModel.state.value.error)
    }

    @Test
    fun `a failed SAF copy reports COPY_FAILED and still deletes the temp`() = runTest {
        val repository = FakeExportRepository().apply { copyResult = false }
        val viewModel = viewModel(repository, FakeEmacsEngine(), testScheduler)

        viewModel.start()
        viewModel.choose("html")
        advanceUntilIdle()
        val temp = viewModel.state.value.outputPath!!

        viewModel.onSafResult(Uri.parse("content://documents/demo.html"))
        advanceUntilIdle()

        assertEquals(EmacsExportPhase.Error, viewModel.state.value.phase)
        assertEquals(EmacsExportError.COPY_FAILED, viewModel.state.value.error)
        assertFalse(repository.files.containsKey(temp))
    }

    @Test
    fun `cancel during a running export discards the late answer`() = runTest {
        val repository = FakeExportRepository()
        val viewModel = viewModel(repository, FakeEmacsEngine(), testScheduler)

        viewModel.start()
        viewModel.choose("html")
        // Cancel before the export coroutine runs to completion.
        viewModel.cancel()
        advanceUntilIdle()

        assertEquals(EmacsExportPhase.Idle, viewModel.state.value.phase)
        // The late answer's temp (if any) is removed; nothing is shown.
        assertTrue(repository.files.isEmpty())
        assertNull(viewModel.state.value.outputPath)
    }

    /** In-memory mirror/SAF stand-in recording the temp-file lifecycle. */
    private class FakeExportRepository : EmacsExportRepository {
        val files = mutableMapOf<String, ByteArray>()
        var nextOutcome: EmacsExportOutcome? = null
        var deleteCalls = 0
        var copyCalls = 0
        var copyResult = true
        var copiedUri: Uri? = null
        var copiedBytes: ByteArray? = null

        override suspend fun export(relativePath: String, format: String): EmacsExportOutcome {
            nextOutcome?.let { return it }
            val path = ".exports/export-test.$format"
            files[path] = "exported $format".toByteArray()
            return EmacsExportOutcome.Exported(path)
        }

        override suspend fun readExport(outputPath: String): ByteArray? = files[outputPath]

        override suspend fun deleteExport(outputPath: String) {
            deleteCalls++
            files.remove(outputPath)
        }

        override suspend fun copyToDocument(outputPath: String, uri: Uri): Boolean {
            copyCalls++
            copiedUri = uri
            copiedBytes = files[outputPath]
            return copyResult
        }
    }
}
