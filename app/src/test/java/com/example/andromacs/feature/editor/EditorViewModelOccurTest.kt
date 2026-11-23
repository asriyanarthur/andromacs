package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests of the occur jump into the editor (S-041 FR-O4, S-029 FR-4,
 * T-239; the T-235 HeadingAtCursor precedent): the absolute match line maps
 * to the window/cursor in BOTH editor modes, a released buffer applies the
 * jump after the reopen load, and a dirty buffer jumps without a reload.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelOccurTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeEditorRepository(
        var revision: Long? = 5L,
        var text: String = "* Task\nbody alpha\nbody beta\n",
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
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
    }

    private fun viewModel(repository: FakeEditorRepository) = EditorViewModel(
        relativePath = "home.org",
        repository = repository,
        saveRepository = FakeSaveRepository(),
        ioDispatcher = UnconfinedTestDispatcher(),
    )

    @Test
    fun wholeFile_jump_publishesCursorAtTheLineStart() = runTest {
        val viewModel = viewModel(FakeEditorRepository())
        viewModel.load()
        advanceUntilIdle()
        assertNull(viewModel.selectionRequest.value)

        viewModel.jumpToLine(2)

        // «* Task\n» (7) + «body alpha\n» (11) = absolute LF offset 18.
        val request = viewModel.selectionRequest.value
        requireNotNull(request)
        assertEquals(18, request.start)
        assertEquals(18, request.end)
        assertNull(viewModel.windowState.value.window)
    }

    @Test
    fun windowed_jump_centersTheWindowAndTheCursorOnTheLine() = runTest {
        // 2000 × 100 chars > the 150 KiB windowed threshold (S-029 FR-6).
        val bigText = List(2_000) { "x".repeat(99) }.joinToString("\n") + "\n"
        val repository = FakeEditorRepository(text = bigText)
        val viewModel = viewModel(repository)
        viewModel.load()
        advanceUntilIdle()
        val initialWindow = viewModel.windowState.value.window
        requireNotNull(initialWindow)
        assertTrue(1_500 >= initialWindow.endExclusive)

        viewModel.jumpToLine(1_500)

        val window = viewModel.windowState.value.window
        requireNotNull(window)
        assertTrue("window $window must contain line 1500", 1_500 >= window.startLine && 1_500 < window.endExclusive)
        val request = viewModel.selectionRequest.value
        requireNotNull(request)
        assertEquals(1_500 * 100, request.start)
        assertEquals(request.start, request.end)
    }

    @Test
    fun releasedBuffer_jumpIsAppliedAfterTheReopenLoad() = runTest {
        val repository = FakeEditorRepository()
        val viewModel = viewModel(repository)
        viewModel.load()
        advanceUntilIdle()
        viewModel.releaseBuffer()
        advanceUntilIdle()

        // FR-O6 default: the killed buffer reopens at the match line.
        viewModel.jumpToLine(2)
        viewModel.loadOnEnter()
        advanceUntilIdle()

        assertEquals(2, repository.calls)
        val request = viewModel.selectionRequest.value
        requireNotNull(request)
        assertEquals(18, request.start)
    }

    @Test
    fun loadOnEnter_liveDirtyBuffer_jumpsWithoutReload() = runTest {
        val repository = FakeEditorRepository()
        val viewModel = viewModel(repository)
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("* Task EDIT\nbody alpha\nbody beta\n")
        assertTrue(viewModel.isDirty)

        viewModel.loadOnEnter(startLine = 1)
        advanceUntilIdle()

        assertEquals(1, repository.calls)
        assertTrue(viewModel.isDirty)
        // «* Task EDIT\n» = 12 chars — line 1 of the dirty buffer.
        assertEquals(12, viewModel.selectionRequest.value?.start)
    }

    @Test
    fun loadOnEnter_cleanBufferRevisionMoved_reloadsAndJumps() = runTest {
        val repository = FakeEditorRepository()
        val viewModel = viewModel(repository)
        viewModel.load()
        advanceUntilIdle()
        repository.revision = 6L
        repository.text = "* External\nnew body\n"

        viewModel.loadOnEnter(startLine = 1)
        advanceUntilIdle()

        assertEquals(2, repository.calls)
        // «* External\n» = 11 chars — the jump follows the NEW content.
        assertEquals(11, viewModel.selectionRequest.value?.start)
    }

    @Test
    fun jump_clampsAnOutOfRangeLine_bestEffort() = runTest {
        val viewModel = viewModel(FakeEditorRepository())
        viewModel.load()
        advanceUntilIdle()

        viewModel.jumpToLine(999)

        // Stale snapshot (FR-O6): clamped to the last line, never a crash.
        assertEquals(18, viewModel.selectionRequest.value?.start)
    }

    @Test
    fun loadOnEnter_withoutStartLine_keepsThePreT239Behaviour() = runTest {
        val repository = FakeEditorRepository()
        val viewModel = viewModel(repository)
        viewModel.load()
        advanceUntilIdle()

        viewModel.loadOnEnter()
        advanceUntilIdle()

        assertEquals(1, repository.calls)
        assertNull(viewModel.selectionRequest.value)
    }
}