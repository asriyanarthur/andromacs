package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.feature.outline.NarrowingSession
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests of [EditorViewModel.movePoint] (S-047 FR-4/FR-6, T-267):
 * document-coordinate motions in both editor modes, window follow, narrowing
 * clamps, goal column lifecycle, journal — and the invariant that motions
 * never touch the buffer, history or dirty state.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelMovePointTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        AppLog.reset()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        AppLog.reset()
    }

    private class FakeEditorRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))

        override suspend fun revision(relativePath: String): Long? = 5L
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
    }

    private fun TestScope.loaded(
        text: String,
        narrowingSession: NarrowingSession = NarrowingSession(),
    ): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository(text),
            saveRepository = FakeSaveRepository(),
            narrowingSession = narrowingSession,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    private fun EditorViewModel.move(
        command: EmacsMotion.Command,
        offset: Int,
        source: String = "hardware",
    ): Boolean = movePoint(command, offset, viewportLines = 40, source = source) != null

    private fun EditorViewModel.request(): EditorSelectionRequest =
        requireNotNull(selectionRequest.value)

    /** 5000 lines × 36 LF chars = 180 000 bytes > 150 KiB → windowed mode. */
    private fun largeText(): String =
        (0 until 5000).joinToString("\n") { "l" + it.toString().padStart(4, '0') + "x".repeat(30) } + "\n"

    // --- whole-file mode ----------------------------------------------------

    @Test
    fun `not loaded returns false without journal`() {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository("ab\n"),
            saveRepository = FakeSaveRepository(),
        )
        assertFalse(viewModel.move(EmacsMotion.Command.FORWARD_CHAR, 0))
        assertTrue(
            AppLog.log.recentRecords().filterIsInstance<LogRecord.Event>()
                .none { it.name == "ui.editor.emacs_key" },
        )
    }

    @Test
    fun `forward-char publishes selection and never touches buffer history dirty`() = runTest {
        val viewModel = loaded("ab\ncd\n")
        assertTrue(viewModel.move(EmacsMotion.Command.FORWARD_CHAR, 0))
        assertEquals(1, viewModel.request().start)
        assertEquals(1, viewModel.request().end)
        assertEquals("ab\ncd\n", (viewModel.state.value as EditorState.Loaded).buffer.text())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
        assertFalse(viewModel.historyState.value.canRedo)
    }

    @Test
    fun `movePoint returns the target absolute offset for synchronous apply`() = runTest {
        // T-272: экран применяет selection синхронно из возвращённого offset.
        val viewModel = loaded("ab\ncd\n")
        assertEquals(3, viewModel.movePoint(EmacsMotion.Command.NEXT_LINE, 0, 40, "hardware"))
        assertEquals(2, viewModel.movePoint(EmacsMotion.Command.END_OF_LINE, 0, 40, "hardware"))
    }

    @Test
    fun `movePointTo publishes clamped target and journals the given command`() = runTest {
        // T-273: visual-line C-n/C-p публикуются экраном через movePointTo.
        val viewModel = loaded("ab\ncd\n")
        assertEquals(3, viewModel.movePointTo(0, 3, "hardware", "next-line"))
        assertEquals(3, viewModel.request().start)
        // Кламп по границам буфера и журнал с переданным именем команды.
        assertEquals(6, viewModel.movePointTo(3, 99, "hardware", "previous-line"))
        val events = AppLog.log.recentRecords().filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.editor.emacs_key" }
        assertEquals("next-line", events[0].attributes["command"])
        assertEquals("previous-line", events[1].attributes["command"])
        assertEquals("ab\ncd\n", (viewModel.state.value as EditorState.Loaded).buffer.text())
    }

    @Test
    fun `next-line series keeps the goal column and returns`() = runTest {
        val viewModel = loaded("long line here\nhi\nanother long line\n")
        viewModel.move(EmacsMotion.Command.NEXT_LINE, 5)
        assertEquals(17, viewModel.request().start)
        viewModel.move(EmacsMotion.Command.NEXT_LINE, 17)
        assertEquals(23, viewModel.request().start)
        viewModel.move(EmacsMotion.Command.PREVIOUS_LINE, 23)
        assertEquals(17, viewModel.request().start)
        viewModel.move(EmacsMotion.Command.PREVIOUS_LINE, 17)
        assertEquals(5, viewModel.request().start)
    }

    @Test
    fun `user selection report resets the goal column`() = runTest {
        val viewModel = loaded("long line here\nhi\nanother long line\n")
        viewModel.move(EmacsMotion.Command.NEXT_LINE, 5)
        // A tap/typing report (the screen's onSelectionChanged) resets the goal.
        viewModel.onSelectionChanged(0, 0)
        viewModel.move(EmacsMotion.Command.NEXT_LINE, 0)
        assertEquals(15, viewModel.request().start)
    }

    @Test
    fun `edit resets the goal column`() = runTest {
        val viewModel = loaded("long line here\nhi\nanother long line\n")
        viewModel.move(EmacsMotion.Command.NEXT_LINE, 5)
        viewModel.onTextChanged("long line here\nhi\nanother long line!\n")
        viewModel.move(EmacsMotion.Command.NEXT_LINE, 0)
        assertEquals(15, viewModel.request().start)
    }

    @Test
    fun `buffer edges clamp in whole-file mode`() = runTest {
        val viewModel = loaded("ab\ncd\n")
        viewModel.move(EmacsMotion.Command.END_OF_BUFFER, 0)
        assertEquals(6, viewModel.request().start)
        viewModel.move(EmacsMotion.Command.FORWARD_CHAR, 6)
        assertEquals(6, viewModel.request().start)
        viewModel.move(EmacsMotion.Command.BEGINNING_OF_BUFFER, 6)
        assertEquals(0, viewModel.request().start)
        viewModel.move(EmacsMotion.Command.BACKWARD_CHAR, 0)
        assertEquals(0, viewModel.request().start)
    }

    // --- windowed mode (S-029) ----------------------------------------------

    @Test
    fun `windowed motion inside the window keeps the window`() = runTest {
        val viewModel = loaded(largeText())
        assertNotNull(viewModel.windowState.value.window)
        val before = viewModel.windowState.value.window
        viewModel.move(EmacsMotion.Command.NEXT_LINE, 0)
        assertEquals(36, viewModel.request().start)
        assertEquals(before, viewModel.windowState.value.window)
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
    }

    @Test
    fun `windowed motion past the window edge shifts the window`() = runTest {
        val viewModel = loaded(largeText())
        val initial = viewModel.windowState.value.window
        requireNotNull(initial)
        // Point on the last line of the initial window; C-n leaves it.
        val lastLine = initial.endExclusive - 1
        viewModel.move(EmacsMotion.Command.NEXT_LINE, lastLine * 36)
        assertEquals((lastLine + 1) * 36, viewModel.request().start)
        val shifted = viewModel.windowState.value.window
        requireNotNull(shifted)
        assertTrue(
            "window must follow the point: $initial → $shifted",
            shifted.startLine > initial.startLine,
        )
        assertTrue(shifted.startLine <= lastLine + 1 && shifted.endExclusive > lastLine + 1)
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `windowed buffer-end motion rebuilds the window at the end`() = runTest {
        val viewModel = loaded(largeText())
        viewModel.move(EmacsMotion.Command.END_OF_BUFFER, 0, source = "hardware")
        val documentLength = 5000 * 36
        assertEquals(documentLength, viewModel.request().start)
        val window = viewModel.windowState.value.window
        requireNotNull(window)
        assertEquals(5000, window.endExclusive)
        viewModel.move(EmacsMotion.Command.BEGINNING_OF_BUFFER, documentLength, source = "hardware")
        assertEquals(0, viewModel.request().start)
        assertEquals(0, viewModel.windowState.value.window?.startLine)
    }

    // --- narrowing (FR-4c) --------------------------------------------------

    @Test
    fun `narrowing bounds clamp every motion`() = runTest {
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
        }
        val viewModel = loaded("* A\n* B\nbody\n* C\n", narrowingSession = session)
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        // Bounds: pointMin = 4 (line 1 start), pointMax = 13 (line 3 start).
        viewModel.move(EmacsMotion.Command.END_OF_BUFFER, 4)
        assertEquals(13, viewModel.request().start)
        viewModel.move(EmacsMotion.Command.FORWARD_CHAR, 12)
        assertEquals(13, viewModel.request().start)
        viewModel.move(EmacsMotion.Command.NEXT_LINE, 8)
        assertEquals(13, viewModel.request().start)
        viewModel.move(EmacsMotion.Command.BEGINNING_OF_BUFFER, 12)
        assertEquals(4, viewModel.request().start)
        viewModel.move(EmacsMotion.Command.BACKWARD_CHAR, 4)
        assertEquals(4, viewModel.request().start)
    }

    // --- journal (FR-6) -----------------------------------------------------

    @Test
    fun `journal records command and source without buffer content`() = runTest {
        val viewModel = loaded("secret-content\n")
        viewModel.move(EmacsMotion.Command.FORWARD_WORD, 0, source = "hardware")
        val events = AppLog.log.recentRecords().filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.editor.emacs_key" }
        assertEquals(1, events.size)
        assertEquals("forward-word", events[0].attributes["command"])
        assertEquals("hardware", events[0].attributes["source"])
        for (record in AppLog.log.recentRecords()) {
            for (value in record.attributes.values) {
                assertFalse(value.contains("secret-content"))
            }
        }
    }

    @Test
    fun `selection request tokens advance so the field re-applies equal offsets`() = runTest {
        val viewModel = loaded("ab\n")
        viewModel.move(EmacsMotion.Command.FORWARD_CHAR, 0)
        val first = viewModel.request().token
        viewModel.move(EmacsMotion.Command.BACKWARD_CHAR, 1)
        val second = viewModel.request().token
        viewModel.move(EmacsMotion.Command.FORWARD_CHAR, 0)
        val third = viewModel.request().token
        assertTrue(first < second && second < third)
        assertNull(viewModel.windowState.value.window)
    }
}
