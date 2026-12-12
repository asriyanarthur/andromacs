package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.parser.OutlineFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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

/** S-066/T-384: one-shot editor opening focus without an Outline parser/UI. */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorInitialFocusTest {

    private val mainDispatcher = StandardTestDispatcher()
    private val text = "* A\na\n* B\nb one\n** B child\nchild\n* C\nc\n"

    @Before fun setUp() { Dispatchers.setMain(mainDispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private class Repository(text: String) : EditorDocumentRepository {
        private val buffer = EditorBuffer.fromText(text)
        var failNext = false
        override suspend fun load(relativePath: String): EditorLoadResult {
            if (failNext) {
                failNext = false
                return EditorLoadResult.Failure(EditorErrorReason.READ_ERROR, "test")
            }
            return EditorLoadResult.Loaded(buffer)
        }
        override suspend fun revision(relativePath: String): Long? = 1L
    }

    private object NoSave : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            error("opening focus must not save")
        }
    }

    private fun TestScope.viewModel(
        line: Int?,
        focus: Boolean,
        session: NarrowingSession = NarrowingSession(),
    ): EditorViewModel = EditorViewModel(
        relativePath = "todo.org",
        repository = Repository(text),
        saveRepository = NoSave,
        narrowingSession = session,
        initialStartLine = line,
        initialFocus = focus,
        ioDispatcher = UnconfinedTestDispatcher(testScheduler),
    )

    @Test
    fun `exact headline narrows once and records per-path focus without dirty or undo`() = runTest {
        val session = NarrowingSession()
        val vm = viewModel(line = 2, focus = true, session = session)

        vm.load()
        advanceUntilIdle()

        assertEquals(EditorWindow(2, 6), vm.narrowingState.value.window)
        assertEquals("B", vm.narrowingState.value.title)
        assertEquals(OutlineFocus("B", 1, 2), session.current("todo.org").focus)
        assertEquals(2..5, session.current("todo.org").focusRange)
        assertEquals(text, (vm.state.value as EditorState.Loaded).buffer.editableText())
        assertFalse(vm.isDirty)
        assertFalse(vm.historyState.value.canUndo)

        vm.showWholeFile()
        vm.loadOnEnter(2)
        advanceUntilIdle()
        assertNull(vm.narrowingState.value.window)
        assertNull(session.current("todo.org").focus)
    }

    @Test
    fun `body line and scroll-only opening stay whole`() = runTest {
        val body = viewModel(line = 3, focus = true)
        val scroll = viewModel(line = 2, focus = false)

        body.load()
        scroll.load()
        advanceUntilIdle()

        assertNull(body.narrowingState.value.window)
        assertNull(scroll.narrowingState.value.window)
        assertFalse(body.isDirty)
        assertFalse(scroll.isDirty)
    }

    @Test
    fun `new navigation intent narrows an already live editor VM`() = runTest {
        val vm = viewModel(line = null, focus = false)
        vm.load()
        advanceUntilIdle()
        assertNull(vm.narrowingState.value.window)

        vm.loadOnEnter(startLine = 2, initialFocus = true)
        advanceUntilIdle()

        assertEquals(EditorWindow(2, 6), vm.narrowingState.value.window)
        assertFalse(vm.isDirty)
    }

    @Test
    fun `ordinary reopen after failed focused open clears both focus and jump`() = runTest {
        val repository = Repository(text).apply { failNext = true }
        val vm = EditorViewModel(
            relativePath = "todo.org",
            repository = repository,
            saveRepository = NoSave,
            initialStartLine = 2,
            initialFocus = true,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        vm.loadOnEnter(startLine = 2, initialFocus = true)
        advanceUntilIdle()
        assertTrue(vm.state.value is EditorState.Error)

        vm.loadOnEnter()
        advanceUntilIdle()

        assertTrue(vm.state.value is EditorState.Loaded)
        assertNull(vm.narrowingState.value.window)
        assertNull("ordinary reopen must not replay the failed jump", vm.selectionRequest.value)
        assertFalse(vm.isDirty)
    }

    @Test
    fun `released buffer accepts the same opening focus on a fresh load`() = runTest {
        val session = NarrowingSession()
        val vm = viewModel(line = 2, focus = true, session = session)
        vm.load()
        advanceUntilIdle()
        assertEquals(EditorWindow(2, 6), vm.narrowingState.value.window)

        vm.releaseBuffer()
        session.clear("todo.org")
        vm.loadOnEnter(startLine = 2, initialFocus = true)
        advanceUntilIdle()

        assertEquals(EditorWindow(2, 6), vm.narrowingState.value.window)
        assertFalse(vm.isDirty)
    }

    @Test
    fun `opening focus overrides a different stored focus`() = runTest {
        val session = NarrowingSession()
        session.setFocus("todo.org", OutlineFocus("A", 1, 0), 0..1)
        val vm = viewModel(line = 2, focus = true, session = session)

        vm.load()
        advanceUntilIdle()

        assertEquals(EditorWindow(2, 6), vm.narrowingState.value.window)
        assertEquals(OutlineFocus("B", 1, 2), session.current("todo.org").focus)
        assertTrue(vm.isDirty.not())
    }
}
