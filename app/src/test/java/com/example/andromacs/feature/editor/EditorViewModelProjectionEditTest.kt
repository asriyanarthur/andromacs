package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.editor.ListMotionDocument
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * T-387 (ADR-0027 §5): [EditorViewModel.onProjectionEdit] — the write path of
 * an edit the text field projection compiled. The narrowing cases repeat the
 * T-373 characterization of the legacy whole-window diff
 * ([EditorViewModelNarrowingEndTest]) with the exact edit instead of the new
 * field text; the window cases pin that an ordinary keystroke never moves the
 * window (so the field is not rewritten) while an edit at its edge does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelProjectionEditTest {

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

    private class FakeEditorRepository(private val text: String, private val bytes: ByteArray? = null) :
        EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(
                if (bytes != null) EditorBuffer.fromBytes(bytes) else EditorBuffer.fromText(text),
            )

        override suspend fun revision(relativePath: String): Long? = 5L
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
    }

    private val text = "* A\n* B\nbody\n* C\n"

    private fun sessionB() = NarrowingSession().apply {
        setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
    }

    private fun TestScope.loaded(
        text: String = this@EditorViewModelProjectionEditTest.text,
        bytes: ByteArray? = null,
        narrowingSession: NarrowingSession = NarrowingSession(),
        killRing: KillRing = KillRing(),
    ): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository(text, bytes),
            saveRepository = FakeSaveRepository(),
            narrowingSession = narrowingSession,
            killRing = killRing,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    private fun EditorViewModel.text(): String = buffer().editableText()

    private fun EditorViewModel.buffer(): EditorBuffer = (state.value as EditorState.Loaded).buffer

    /** Visible slice: the narrowing window, clipped to EGV (parity with the field). */
    private fun EditorViewModel.visibleSlice(): String {
        val narrowing = narrowingState.value
        val window = narrowing.window ?: return text()
        val raw = buffer().windowText(window)
        val end = narrowing.endOffset ?: return raw
        val origin = ListMotionDocument(buffer().lines, buffer().endsWithNewline)
            .lineStartOffset(window.startLine)
        return raw.substring(0, (end - origin).coerceIn(0, raw.length))
    }

    private fun EditorViewModel.lineStart(line: Int): Int =
        ListMotionDocument(buffer().lines, buffer().endsWithNewline).lineStartOffset(line)

    /** Narrowing [1,3) + yank "rowA" on point-max (13) → partial EGV = 17 (pattern T-373). */
    private fun TestScope.merged(
        text: String = this@EditorViewModelProjectionEditTest.text,
        bytes: ByteArray? = null,
    ): EditorViewModel {
        val ring = KillRing().apply { push("rowA") }
        val viewModel = loaded(text, bytes, narrowingSession = sessionB(), killRing = ring)
        viewModel.yank(13)
        assertEquals(17, viewModel.narrowingState.value.endOffset)
        return viewModel
    }

    /** ~300 KiB / 8000 lines — above the windowed threshold. */
    private fun largeText(lines: Int = 8000): String =
        List(lines) { "* line $it ${"x".repeat(20)}" }.joinToString("\n") + "\n"

    // --- narrowing, partial end (T-373 with an exact edit) ------------------

    @Test
    fun `typing after boundary merge preserves the hidden tail`() = runTest {
        val viewModel = merged()
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(17, 17, "X")))
        assertEquals("* A\n* B\nbody\nrowAX* C\n", viewModel.text())
        assertEquals(18, viewModel.narrowingState.value.endOffset)
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        assertEquals("* B\nbody\nrowAX", viewModel.visibleSlice())
    }

    @Test
    fun `typing newline at partial end canonicalizes to line mode`() = runTest {
        val viewModel = merged()
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(17, 17, "\n")))
        assertEquals("* A\n* B\nbody\nrowA\n* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        assertNull(viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody\nrowA\n", viewModel.visibleSlice())
    }

    @Test
    fun `backspace at partial end shrinks the marker`() = runTest {
        val viewModel = merged()
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(16, 17, "")))
        assertEquals("* A\n* B\nbody\nrow* C\n", viewModel.text())
        assertEquals(16, viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody\nrow", viewModel.visibleSlice())
    }

    @Test
    fun `backspace eating the typed merge restores line mode`() = runTest {
        val viewModel = merged()
        // Backspaces at the partial end remove "rowA": the buffer is the
        // original one again; the end of the narrowing is a line start again.
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(13, 17, "")))
        assertEquals("* A\n* B\nbody\n* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        assertNull(viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody\n", viewModel.visibleSlice())
    }

    @Test
    fun `backspace joining the hidden tail keeps the tail hidden`() = runTest {
        val viewModel = merged()
        // The fifth Backspace deletes the separator before "rowA": "body" and
        // the hidden "* C" become one line, the end of the narrowing stays
        // where the deleted text was (Emacs markers) — nothing is revealed.
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(12, 17, "")))
        assertEquals("* A\n* B\nbody* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        assertEquals(12, viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody", viewModel.visibleSlice())
    }

    @Test
    fun `insertion inside the narrowing shifts the marker`() = runTest {
        val viewModel = merged()
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(4, 4, "Z")))
        assertEquals("* A\nZ* B\nbody\nrowA* C\n", viewModel.text())
        assertEquals(18, viewModel.narrowingState.value.endOffset)
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
    }

    @Test
    fun `undo and redo restore the marker`() = runTest {
        val viewModel = merged()
        val before = viewModel.text()
        viewModel.onProjectionEdit(EditorBuffer.RangeEdit(17, 17, "X"))
        assertTrue(viewModel.undo())
        assertEquals(before, viewModel.text())
        assertEquals(17, viewModel.narrowingState.value.endOffset)
        assertTrue(viewModel.redo())
        assertEquals("* A\n* B\nbody\nrowAX* C\n", viewModel.text())
        assertEquals(18, viewModel.narrowingState.value.endOffset)
    }

    @Test
    fun `crlf bytes survive partial typing`() = runTest {
        val bytes = "* A\r\n* B\r\nbody\r\n* C\r\n".toByteArray(Charsets.UTF_8)
        val viewModel = merged(bytes = bytes)
        viewModel.onProjectionEdit(EditorBuffer.RangeEdit(17, 17, "X"))
        assertEquals(
            "* A\r\n* B\r\nbody\r\nrowAX* C\r\n",
            String(viewModel.buffer().toBytes(), Charsets.UTF_8),
        )
    }

    // --- narrowing by lines, whole-file path --------------------------------

    @Test
    fun `a line inserted inside the narrowed range grows it`() = runTest {
        val viewModel = loaded(narrowingSession = sessionB())
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        // RET in the middle of the narrowed line "* B".
        viewModel.onProjectionEdit(EditorBuffer.RangeEdit(6, 6, "\n"))
        assertEquals("* A\n* \nB\nbody\n* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        assertNull(viewModel.narrowingState.value.endOffset)
    }

    @Test
    fun `a line deleted inside the narrowed range shrinks it`() = runTest {
        val viewModel = loaded(narrowingSession = sessionB())
        // Backspace joins "* B" and "body".
        viewModel.onProjectionEdit(EditorBuffer.RangeEdit(7, 8, ""))
        assertEquals("* A\n* Bbody\n* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 2), viewModel.narrowingState.value.window)
    }

    @Test
    fun `a line inserted at the end of the narrowed range belongs to it`() = runTest {
        val viewModel = loaded(narrowingSession = sessionB())
        // The field shows "* B\nbody\n": RET after the final separator opens a
        // line inside the narrowing (Emacs: EGV follows the typed newline).
        viewModel.onProjectionEdit(EditorBuffer.RangeEdit(13, 13, "\n"))
        assertEquals("* A\n* B\nbody\n\n* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
    }

    // --- windowed path ------------------------------------------------------

    @Test
    fun `an edit inside the window leaves the window where it is`() = runTest {
        val text = largeText()
        val viewModel = loaded(text)
        val window = requireNotNull(viewModel.windowState.value.window)
        val editsBefore = viewModel.editCount
        val offset = viewModel.lineStart(window.startLine + 10) + 2
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(offset, offset, "Q")))
        assertEquals(text.substring(0, offset) + "Q" + text.substring(offset), viewModel.text())
        assertSame(window, viewModel.windowState.value.window)
        assertEquals(editsBefore + 1, viewModel.editCount)
        assertTrue(viewModel.isDirty)
    }

    @Test
    fun `a newline at the last line of the window grows the window`() = runTest {
        val text = largeText()
        val viewModel = loaded(text)
        val window = requireNotNull(viewModel.windowState.value.window)
        // RET at the end of the last window line: the typed text opens a line
        // that belongs to the window, as after an M-x edit (T-335).
        val endOfLastLine = viewModel.lineStart(window.endExclusive) - 1
        viewModel.onProjectionEdit(EditorBuffer.RangeEdit(endOfLastLine, endOfLastLine, "\n"))
        assertEquals(
            EditorWindow(window.startLine, window.endExclusive + 1),
            viewModel.windowState.value.window,
        )
    }

    @Test
    fun `an insertion at the window end shows the whole merged line`() = runTest {
        val text = largeText()
        val viewModel = loaded(text)
        val window = requireNotNull(viewModel.windowState.value.window)
        // The caret after the final separator of the window: the character
        // merges into the first line outside it (D-1 of T-335).
        val boundary = viewModel.lineStart(window.endExclusive)
        viewModel.onProjectionEdit(EditorBuffer.RangeEdit(boundary, boundary, "x"))
        assertEquals(
            EditorWindow(window.startLine, window.endExclusive + 1),
            viewModel.windowState.value.window,
        )
    }

    @Test
    fun `a deleted line inside the window shrinks it by that line`() = runTest {
        val text = largeText()
        val viewModel = loaded(text)
        val window = requireNotNull(viewModel.windowState.value.window)
        val separator = viewModel.lineStart(window.startLine + 10) - 1
        viewModel.onProjectionEdit(EditorBuffer.RangeEdit(separator, separator + 1, ""))
        assertEquals(
            EditorWindow(window.startLine, window.endExclusive - 1),
            viewModel.windowState.value.window,
        )
    }

    // --- guards -------------------------------------------------------------

    @Test
    fun `an edit that does not fit the buffer changes nothing`() = runTest {
        val viewModel = loaded()
        val before = viewModel.text()
        val edits = viewModel.editCount
        assertFalse(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(Int.MAX_VALUE, Int.MAX_VALUE, "x")))
        assertFalse(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(5, 3, "x")))
        assertFalse(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(0, 99, "x")))
        assertEquals(before, viewModel.text())
        assertEquals(edits, viewModel.editCount)
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `no buffer to edit`() {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository(text),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = UnconfinedTestDispatcher(),
        )
        assertFalse(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(0, 0, "x")))
    }

    @Test
    fun `one edit is one undo step and typing ends the region`() = runTest {
        val viewModel = loaded()
        val before = viewModel.text()
        val edits = viewModel.editCount
        assertTrue(viewModel.setMark(2))
        assertTrue(viewModel.markState.value.active)
        viewModel.onProjectionEdit(EditorBuffer.RangeEdit(3, 3, "!"))
        viewModel.onProjectionEdit(EditorBuffer.RangeEdit(4, 4, "?"))
        assertEquals("* A!?\n* B\nbody\n* C\n", viewModel.text())
        assertNull(viewModel.markState.value.mark)
        assertEquals(edits + 2, viewModel.editCount)
        assertTrue(viewModel.undo())
        assertEquals("* A!\n* B\nbody\n* C\n", viewModel.text())
        assertTrue(viewModel.undo())
        assertEquals(before, viewModel.text())
        assertFalse(viewModel.isDirty)
    }
}
