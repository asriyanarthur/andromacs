package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests of the editor buffer-state behaviour (S-041 FR-B5/B6, TC-5,
 * T-238): re-entry keeps a live buffer (edits/undo/dirty), a clean buffer
 * reloads only when the mirror revision moved, and kill/eviction releases
 * the buffer without touching the file.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelBufferTest {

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
        repository: FakeEditorRepository,
        registry: BufferRegistry? = null,
        saveRepository: FakeSaveRepository = FakeSaveRepository(),
    ): EditorViewModel = EditorViewModel(
        relativePath = "todo.org",
        repository = repository,
        saveRepository = saveRepository,
        ioDispatcher = UnconfinedTestDispatcher(),
        bufferRegistry = registry,
    )

    private fun loaded(
        repository: FakeEditorRepository,
        registry: BufferRegistry? = null,
    ): EditorViewModel {
        val viewModel = viewModel(repository, registry)
        viewModel.load()
        return viewModel
    }

    // --- loadOnEnter (FR-B5) -------------------------------------------------

    @Test
    fun `first entry loads the file`() = runTest {
        val repository = FakeEditorRepository(revision = 5L)
        val viewModel = viewModel(repository)

        viewModel.loadOnEnter()
        advanceUntilIdle()

        assertEquals(1, repository.calls)
        assertTrue(viewModel.state.value is EditorState.Loaded)
    }

    @Test
    fun `re-entry keeps a dirty buffer - edits and undo survive`() = runTest {
        val repository = FakeEditorRepository(revision = 5L)
        val viewModel = loaded(repository)
        advanceUntilIdle()
        viewModel.onTextChanged("* Task EDITED\n")
        assertTrue(viewModel.isDirty)
        assertTrue(viewModel.historyState.value.canUndo)

        // The mirror moved while the buffer was dirty — still no reload:
        // discarding unsaved edits on a buffer switch is forbidden (FR-B5).
        repository.revision = 9L
        viewModel.loadOnEnter()
        advanceUntilIdle()

        assertEquals(1, repository.calls)
        assertTrue(viewModel.isDirty)
        assertEquals("* Task EDITED\n", viewModel.buffer().text())
        assertTrue(viewModel.historyState.value.canUndo)
    }

    @Test
    fun `re-entry skips a clean buffer at the same revision`() = runTest {
        val repository = FakeEditorRepository(revision = 5L)
        val viewModel = loaded(repository)
        advanceUntilIdle()

        viewModel.loadOnEnter()
        advanceUntilIdle()

        assertEquals(1, repository.calls)
    }

    @Test
    fun `re-entry reloads a clean buffer whose revision moved`() = runTest {
        val repository = FakeEditorRepository(revision = 5L)
        val viewModel = loaded(repository)
        advanceUntilIdle()

        repository.revision = 6L
        repository.text = "* Task EXTERNAL\n"
        viewModel.loadOnEnter()
        advanceUntilIdle()

        assertEquals(2, repository.calls)
        assertEquals("* Task EXTERNAL\n", viewModel.buffer().text())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `re-entry keeps a clean buffer when the revision is unknown`() = runTest {
        val repository = FakeEditorRepository(revision = null)
        val viewModel = loaded(repository)
        advanceUntilIdle()

        viewModel.loadOnEnter()
        advanceUntilIdle()

        // Unknown revision: the live clean buffer wins (no reload).
        assertEquals(1, repository.calls)
    }

    @Test
    fun `known cross-screen write forces a clean reload even at the same revision`() = runTest {
        val repository = FakeEditorRepository(revision = 5L)
        val viewModel = loaded(repository)
        advanceUntilIdle()

        repository.text = "* Task REFILED\n"
        viewModel.loadOnEnter(refreshKey = 1)
        advanceUntilIdle()

        assertEquals(2, repository.calls)
        assertEquals("* Task REFILED\n", viewModel.buffer().text())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `forced cross-screen refresh never discards a dirty buffer`() = runTest {
        val repository = FakeEditorRepository(revision = 5L)
        val viewModel = loaded(repository)
        advanceUntilIdle()
        viewModel.onTextChanged("* Task DIRTY\n")

        repository.text = "* Task EXTERNAL\n"
        viewModel.loadOnEnter(refreshKey = 1)
        advanceUntilIdle()

        assertEquals(1, repository.calls)
        assertEquals("* Task DIRTY\n", viewModel.buffer().text())
        assertTrue(viewModel.isDirty)
    }

    // --- releaseBuffer (FR-B1/B4, NFR-4, AC-D2) ------------------------------

    @Test
    fun `releaseBuffer drops the buffer, undo and dirty flag`() = runTest {
        val registry = BufferRegistry()
        val repository = FakeEditorRepository(revision = 5L)
        val viewModel = loaded(repository, registry)
        advanceUntilIdle()
        registry.touch("todo.org")
        registry.attachEditor("todo.org", viewModel)
        viewModel.onTextChanged("* Task EDITED\n")
        advanceUntilIdle()
        assertTrue("todo.org" in registry.state.value.dirtyPaths)

        viewModel.releaseBuffer()
        advanceUntilIdle()

        assertEquals(EditorState.Loading, viewModel.state.value)
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
        assertFalse(viewModel.historyState.value.canRedo)
        assertFalse("todo.org" in registry.state.value.dirtyPaths)
    }

    @Test
    fun `a released buffer loads fresh on the next entry`() = runTest {
        val repository = FakeEditorRepository(revision = 5L)
        val viewModel = loaded(repository)
        advanceUntilIdle()
        viewModel.onTextChanged("* Task EDITED\n")
        viewModel.releaseBuffer()
        advanceUntilIdle()

        viewModel.loadOnEnter()
        advanceUntilIdle()

        assertEquals(2, repository.calls)
        assertEquals("* Task\n", viewModel.buffer().text())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `kill through the registry never invokes the save pipeline`() = runTest {
        val registry = BufferRegistry()
        val saveRepository = FakeSaveRepository()
        val repository = FakeEditorRepository(revision = 5L)
        val viewModel = viewModel(repository, registry, saveRepository)
        viewModel.load()
        advanceUntilIdle()
        registry.touch("todo.org")
        registry.attachEditor("todo.org", viewModel)
        viewModel.onTextChanged("* Task EDITED\n")
        advanceUntilIdle()

        registry.kill("todo.org")
        advanceUntilIdle()

        // «Не сохранять» discards in-memory edits only; the file is intact.
        assertEquals(0, saveRepository.calls)
        assertEquals(EditorState.Loading, viewModel.state.value)
    }

    private fun EditorViewModel.buffer(): EditorBuffer =
        (state.value as EditorState.Loaded).buffer

    // --- fakes ---------------------------------------------------------------

    private class FakeEditorRepository(
        var revision: Long?,
        var text: String = "* Task\n",
    ) : EditorDocumentRepository {

        var calls: Int = 0
            private set

        override suspend fun load(relativePath: String): EditorLoadResult {
            calls++
            return EditorLoadResult.Loaded(EditorBuffer.fromText(text))
        }

        override suspend fun revision(relativePath: String): Long? = revision
    }

    private class FakeSaveRepository : EditorSaveRepository {
        var calls: Int = 0
            private set

        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            calls++
            return SaveOutcome.Saved(
                SaveSuccess(
                    relativePath = relativePath,
                    fingerprint = FileFingerprint.of(bytes),
                    revision = 2L,
                    usedFallback = false,
                ),
            )
        }
    }
}