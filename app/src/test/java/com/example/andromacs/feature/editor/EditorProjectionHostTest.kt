package com.example.andromacs.feature.editor

import androidx.compose.ui.text.TextRange
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.ProjectedValue
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.ui.edit.KillRing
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

/**
 * T-387: the text field adapter on the real [EditorViewModel] through
 * [EditorProjectionHost], on the JVM — the contract the screen plugs into
 * `BasicTextField`. A command does what the IME does: its candidate is
 * admitted by the transformation, the field shows it, the adapter observes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorProjectionHostTest {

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

    private val shortText = "* A\n* B\nbody\n* C\n"

    /** ~300 KiB / 8000 lines — above the windowed threshold. */
    private fun largeText(lines: Int = 8000): String =
        List(lines) { "* line $it ${"x".repeat(20)}" }.joinToString("\n") + "\n"

    private fun sessionB() = NarrowingSession().apply {
        setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
    }

    private fun TestScope.viewModel(
        text: String,
        narrowingSession: NarrowingSession = NarrowingSession(),
        killRing: KillRing = KillRing(),
    ): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository(text),
            saveRepository = FakeSaveRepository(),
            narrowingSession = narrowingSession,
            killRing = killRing,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    private fun adapterOf(viewModel: EditorViewModel): StateVisibleProjectionAdapter {
        val host = EditorProjectionHost(viewModel)
        return StateVisibleProjectionAdapter(host, "todo.org", host.visibleRanges, host.selection)
    }

    private fun EditorViewModel.buffer(): EditorBuffer = (state.value as EditorState.Loaded).buffer

    private fun EditorViewModel.lineStart(line: Int): Int =
        com.example.andromacs.core.editor.ListMotionDocument(buffer().lines, buffer().endsWithNewline)
            .lineStartOffset(line)

    private fun point(offset: Int) = ProjectionSelection.point(offset)

    private fun StateVisibleProjectionAdapter.command(transform: (ProjectedValue) -> ProjectedValue): Boolean {
        val base = ProjectedValue(text, ProjectionSelection(selection.start, selection.end))
        val candidate = transform(base)
        val admitted = admitCommand(base, candidate)
        if (admitted) {
            state.edit {
                replace(0, length, candidate.text)
                selection = androidx.compose.ui.text.TextRange(candidate.selection.start, candidate.selection.end)
            }
        }
        sync()
        return admitted
    }

    private fun StateVisibleProjectionAdapter.type(inserted: String): Boolean = command { base ->
        ProjectedValue(
            base.text.replaceRange(base.selection.min, base.selection.max, inserted),
            point(base.selection.min + inserted.length),
        )
    }

    private fun EditorViewModel.windowText(): String =
        buffer().windowText(requireNotNull(windowState.value.window))

    // --- whole document -----------------------------------------------------

    @Test
    fun `typing in a whole document is one exact edit the view model owns`() = runTest {
        val viewModel = viewModel(shortText)
        val adapter = adapterOf(viewModel)
        assertEquals(shortText, adapter.text)
        assertTrue(adapter.type("X"))
        assertEquals("X* A\n* B\nbody\n* C\n", viewModel.buffer().editableText())
        assertTrue(viewModel.isDirty)
        // The caret reached the view model: one more character goes after the first.
        assertTrue(adapter.type("Y"))
        assertEquals("XY* A\n* B\nbody\n* C\n", viewModel.buffer().editableText())
        assertEquals(point(2), EditorProjectionHost(viewModel).selection)
    }

    @Test
    fun `undo and redo outside the field bring the field back to the buffer`() = runTest {
        val viewModel = viewModel(shortText)
        val adapter = adapterOf(viewModel)
        adapter.type("X")
        assertTrue(viewModel.undo())
        adapter.syncVm()
        assertEquals(shortText, adapter.text)
        // Whole document: the caret stays where it was, clamped to the text
        // (the legacy field kept it too).
        assertEquals(point(1), adapter.absoluteSelection)
        assertTrue(viewModel.redo())
        adapter.syncVm()
        assertEquals("X* A\n* B\nbody\n* C\n", adapter.text)
    }

    @Test
    fun `undo in a windowed document restores the caret of the snapshot`() = runTest {
        val text = largeText()
        val viewModel = viewModel(text)
        val adapter = adapterOf(viewModel)
        val caret = viewModel.lineStart(50) + 3
        viewModel.onSelectionChanged(caret, caret)
        adapter.syncVm(point(caret))
        assertTrue(adapter.type("Q"))
        assertTrue(viewModel.undo())
        adapter.syncVm()
        assertEquals(text, viewModel.buffer().editableText())
        assertEquals(viewModel.windowText(), adapter.text)
        assertEquals(point(caret), adapter.absoluteSelection)
    }

    @Test
    fun `an M-x edit rebases the field and stales a command of the old text`() = runTest {
        val viewModel = viewModel(shortText)
        val adapter = adapterOf(viewModel)
        val staleBase = ProjectedValue(adapter.text, point(0))
        assertTrue(viewModel.mxInsertText(4, "Z"))
        adapter.syncVm()
        assertEquals("* A\nZ* B\nbody\n* C\n", adapter.text)
        assertFalse(adapter.admitCommand(staleBase, ProjectedValue("X* A\n* B\nbody\n* C\n", point(1))))
    }

    // --- windowed -----------------------------------------------------------

    @Test
    fun `the field shows the window and an ordinary keystroke does not rewrite it`() = runTest {
        val text = largeText()
        val viewModel = viewModel(text)
        val adapter = adapterOf(viewModel)
        val window = requireNotNull(viewModel.windowState.value.window)
        assertEquals(viewModel.windowText(), adapter.text)
        assertTrue(adapter.text.length < text.length)

        val offset = viewModel.lineStart(window.startLine + 10) + 2
        adapter.syncVm(point(offset))
        assertTrue(adapter.type("Q"))

        assertEquals(window, viewModel.windowState.value.window)
        assertEquals(text.substring(0, offset) + "Q" + text.substring(offset), viewModel.buffer().editableText())
        assertEquals(viewModel.windowText(), adapter.text)
        val rewrites = adapter.reissueCount
        adapter.syncVm()
        // One rewrite: the caret the test placed. The edit itself added none.
        assertEquals(rewrites, adapter.reissueCount)
    }

    @Test
    fun `a newline at the last line of the window grows the window with the field`() = runTest {
        val text = largeText()
        val viewModel = viewModel(text)
        val adapter = adapterOf(viewModel)
        val window = requireNotNull(viewModel.windowState.value.window)
        val endOfLastLine = viewModel.lineStart(window.endExclusive) - 1
        adapter.syncVm(point(endOfLastLine))
        assertTrue(adapter.type("\n"))
        // The edit itself grows the window by the new line; the caret report
        // that follows may then move it, as after any keystroke. Whatever the
        // window is, the field shows exactly it and the caret is on the new line.
        val after = requireNotNull(viewModel.windowState.value.window)
        assertTrue(after.endExclusive > window.endExclusive || after.startLine > window.startLine)
        adapter.syncVm()
        assertEquals(viewModel.windowText(), adapter.text)
        assertEquals(point(endOfLastLine + 1), adapter.absoluteSelection)
    }

    @Test
    fun `a scroll shift moves the window and typing at the clamped caret reveals the caret first`() = runTest {
        val text = largeText()
        val viewModel = viewModel(text)
        val adapter = adapterOf(viewModel)
        val first = requireNotNull(viewModel.windowState.value.window)
        // The user puts the caret on line 10, then scrolls far below it.
        val caret = viewModel.lineStart(10)
        viewModel.onSelectionChanged(caret, caret)
        // A region is active: only an applied edit or a selection the user
        // chose ends it — never a command that was refused.
        assertTrue(viewModel.setMark(caret))
        adapter.syncVm(point(caret))
        viewModel.onWindowScrolledToLine(first.startLine + 600)
        val shifted = requireNotNull(viewModel.windowState.value.window)
        assertTrue(shifted.startLine > first.startLine)
        adapter.syncVm()
        assertEquals(viewModel.windowText(), adapter.text)
        // The caret is outside the window: it sits on the window edge.
        assertEquals(point(viewModel.lineStart(shifted.startLine)), adapter.absoluteSelection)

        // The first character is dropped; the window comes back around the caret.
        assertTrue(adapter.type("X"))
        assertEquals(text, viewModel.buffer().editableText())
        assertFalse(viewModel.isDirty)
        assertEquals(1, adapter.revealRejectCount)
        val revealed = requireNotNull(viewModel.windowState.value.window)
        assertTrue(revealed.startLine <= 10 && 10 < revealed.endExclusive)
        // Nothing is reported for a refused command: the region survives...
        assertEquals(caret, viewModel.markState.value.mark)
        // ...and the caret is where it was before the window moved — the
        // canonical selection was retained —, not the edge it was clamped to.
        assertEquals(point(caret), adapter.absoluteSelection)
        adapter.syncVm()
        assertEquals(viewModel.windowText(), adapter.text)
        assertEquals(TextRange(caret - viewModel.lineStart(revealed.startLine)), adapter.selection)
        assertFalse(viewModel.isDirty)
    }

    // --- narrowing ----------------------------------------------------------

    @Test
    fun `typing at a partial narrowing end keeps the hidden tail out of the field`() = runTest {
        val viewModel = viewModel(
            shortText,
            narrowingSession = sessionB(),
            killRing = KillRing().apply { push("rowA") },
        )
        viewModel.yank(13)
        val adapter = adapterOf(viewModel)
        assertEquals("* B\nbody\nrowA", adapter.text)
        assertEquals(17, viewModel.narrowingState.value.endOffset)

        adapter.syncVm(point(17))
        assertTrue(adapter.type("X"))

        assertEquals("* A\n* B\nbody\nrowAX* C\n", viewModel.buffer().editableText())
        assertEquals(18, viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody\nrowAX", adapter.text)
        val rewrites = adapter.reissueCount
        adapter.syncVm()
        assertEquals(rewrites, adapter.reissueCount)
    }

    @Test
    fun `widening while the field shows the narrowed slice is a visibility change`() = runTest {
        val viewModel = viewModel(shortText, narrowingSession = sessionB())
        val adapter = adapterOf(viewModel)
        assertEquals("* B\nbody\n", adapter.text)
        viewModel.showWholeFile()
        adapter.syncVm()
        assertEquals(shortText, adapter.text)
        assertNull(viewModel.narrowingState.value.window)
        assertFalse(viewModel.isDirty)
    }

    // --- multiple cursors ---------------------------------------------------

    @Test
    fun `with several cursors a typed character is repeated at every cursor`() = runTest {
        val viewModel = viewModel(shortText)
        viewModel.onSelectionChanged(8, 8)
        assertTrue(viewModel.mcMarkNextLines(8))
        assertEquals(2, viewModel.mcState.value.count)
        val adapter = adapterOf(viewModel)
        assertTrue(EditorProjectionHost(viewModel).fanOutActive)
        val edits = viewModel.editCount

        assertTrue(adapter.type("X"))

        assertEquals("* A\n* B\nXbody\nX* C\n", viewModel.buffer().editableText())
        assertEquals("* A\n* B\nXbody\nX* C\n", adapter.text)
        assertEquals(point(9), adapter.absoluteSelection)
        // One batch, one undo step.
        assertEquals(edits + 1, viewModel.editCount)

        viewModel.mcExit()
        assertTrue(adapter.type("Y"))
        assertEquals("* A\n* B\nXYbody\nX* C\n", viewModel.buffer().editableText())
    }

    @Test
    fun `a compiled deletion is classified by the side of the caret before the fan-out`() = runTest {
        // Master on "body" (8), fake on "* C" (13), both at column 0.
        fun TestScope.cursors(): EditorViewModel = viewModel(shortText).also {
            it.onSelectionChanged(8, 8)
            assertTrue(it.mcMarkNextLines(8))
        }

        // Delete at the caret: the first character of each line goes.
        val forward = cursors()
        assertTrue(forward.projectionFanOut(EditorBuffer.RangeEdit(8, 9, ""), point(8)))
        assertEquals("* A\n* B\nody\n C\n", forward.buffer().editableText())

        // Backspace with the caret after the typed character: both go.
        val backward = cursors()
        assertTrue(backward.projectionFanOut(EditorBuffer.RangeEdit(8, 8, "X"), point(8)))
        assertEquals("* A\n* B\nXbody\nX* C\n", backward.buffer().editableText())
        assertTrue(backward.projectionFanOut(EditorBuffer.RangeEdit(8, 9, ""), point(9)))
        assertEquals(shortText, backward.buffer().editableText())

        // The same deletion anywhere but at the master cursor is its fallback.
        val elsewhere = cursors()
        assertTrue(elsewhere.projectionFanOut(EditorBuffer.RangeEdit(8, 9, ""), point(9)))
        assertEquals("* A\n* B\nody\n* C\n", elsewhere.buffer().editableText())
        assertEquals(2, elsewhere.mcState.value.count)
    }
}
