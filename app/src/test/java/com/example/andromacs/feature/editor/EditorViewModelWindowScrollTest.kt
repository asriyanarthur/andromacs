package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * T-376 (S-029 chunked-scroll): JVM tests of the scroll→window report
 * (AC-1 — chunked shifts with a bounded counter, byte-exact typing after
 * scroll-driven shifts), the widen recenter on the cursor (AC-2) and the
 * jump-outside-narrowing decision (AC-3 — auto-widen, the occur jump shows
 * the match instead of clamping to the narrowing edge).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelWindowScrollTest {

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

    /** ~300 KiB / 8000 lines — above the 150 KiB windowed threshold. */
    private fun largeText(lines: Int = 8000): String =
        List(lines) { "* line $it ${"x".repeat(20)}" }.joinToString("\n") + "\n"

    private fun viewModel(
        text: String,
        session: NarrowingSession = NarrowingSession(),
        initialStartLine: Int? = null,
    ) = EditorViewModel(
        relativePath = "todo.org",
        repository = FakeEditorRepository(text),
        saveRepository = FakeSaveRepository(),
        narrowingSession = session,
        initialStartLine = initialStartLine,
        ioDispatcher = UnconfinedTestDispatcher(),
    )

    private suspend fun TestScope.loadedWindowed(
        text: String = largeText(),
        session: NarrowingSession = NarrowingSession(),
        initialStartLine: Int? = null,
    ): EditorViewModel {
        val viewModel = viewModel(text, session, initialStartLine)
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    private fun EditorViewModel.buffer(): EditorBuffer =
        (state.value as EditorState.Loaded).buffer

    private fun offsetOfLine(buffer: EditorBuffer, line: Int): Int =
        buffer.lines.take(line).sumOf { it.length + 1 }

    private fun narrowedSession(start: Int, last: Int): NarrowingSession =
        NarrowingSession().apply {
            setFocus(
                "todo.org",
                OutlineFocus(title = "line $start", level = 1, startLine = start),
                IntRange(start, last),
            )
        }

    private fun windowRecords() =
        AppLog.log.recentRecords().filter { it.name == "perf.editor.window" }

    // --- AC-1: scroll reports shift in chunks, bounded counter -------------

    @Test
    fun scrollReportSequence_shiftsInChunks_boundedCounter() = runTest {
        val viewModel = loadedWindowed()
        val baseline = windowRecords().size
        assertEquals(1, baseline)

        // The screen reports the viewport top every ~half viewport while the
        // user scrolls down through the whole file.
        for (top in 0 until 7960 step 20) {
            viewModel.onWindowScrolledToLine(top)
        }
        viewModel.onWindowScrolledToLine(7999)

        val window = viewModel.windowState.value.window!!
        assertEquals(8000, window.endExclusive)
        assertTrue(7999 in window.startLine until window.endExclusive)
        val shifts = windowRecords().size - baseline
        // 8000 lines / 200-line chunk + slack — NOT one shift per report
        // (the T-162 ratchet produced thousands).
        assertTrue("shifts=$shifts must be bounded", shifts in 1..44)
        // Every shift lands on a chunk boundary (deterministic short lines).
        val starts = windowRecords().drop(baseline).map { it.attributes["start"]!!.toInt() }
        for (start in starts) {
            assertEquals("chunk-aligned start: $start", 0, start % 200)
        }
    }

    @Test
    fun scrollReportSequence_backToTop_clampsAtZero() = runTest {
        val viewModel = loadedWindowed(initialStartLine = 7999)
        val baseline = windowRecords().size

        for (top in 7960 downTo 0 step 20) {
            viewModel.onWindowScrolledToLine(top)
        }

        val window = viewModel.windowState.value.window!!
        assertEquals(0, window.startLine)
        assertTrue(0 in window.startLine until window.endExclusive)
        val shifts = windowRecords().size - baseline
        assertTrue("shifts=$shifts must be bounded", shifts in 1..44)
    }

    @Test
    fun typingAfterScrollDrivenShifts_keepsDocumentByteExact() = runTest {
        val original = largeText()
        val viewModel = loadedWindowed(original)
        val buffer0 = viewModel.buffer()

        // Cursor at line 4000, then the viewport scrolls away (window shifts
        // without the cursor); typing must re-anchor and land at the CURSOR.
        viewModel.jumpToLine(4000)
        viewModel.onWindowScrolledToLine(4300)
        val cursor = offsetOfLine(buffer0, 4000)
        viewModel.onSelectionChanged(cursor, cursor)
        var window = viewModel.windowState.value.window!!
        assertTrue(4000 in window.startLine until window.endExclusive)
        var shown = viewModel.buffer().windowText(window)
        var local = cursor - viewModel.windowState.value.startOffset
        viewModel.onWindowTextChanged(window, shown.substring(0, local) + "MARK" + shown.substring(local))

        val expected1 = original.substring(0, cursor) + "MARK" + original.substring(cursor)
        assertEquals(expected1, viewModel.buffer().text())
        assertTrue(viewModel.buffer().toBytes().contentEquals(expected1.toByteArray()))

        // Scroll again, type again — the invariant survives repeated shifts.
        viewModel.onWindowScrolledToLine(5000)
        val buffer1 = viewModel.buffer()
        val cursor2 = offsetOfLine(buffer1, 5200)
        viewModel.onSelectionChanged(cursor2, cursor2)
        window = viewModel.windowState.value.window!!
        assertTrue(5200 in window.startLine until window.endExclusive)
        shown = buffer1.windowText(window)
        local = cursor2 - viewModel.windowState.value.startOffset
        viewModel.onWindowTextChanged(window, shown.substring(0, local) + "Z" + shown.substring(local))

        val expected2 = expected1.substring(0, cursor2) + "Z" + expected1.substring(cursor2)
        assertEquals(expected2, viewModel.buffer().text())
        assertTrue(viewModel.buffer().toBytes().contentEquals(expected2.toByteArray()))
    }

    // --- AC-2: widen recenters the window on the cursor --------------------

    @Test
    fun showWholeFile_pointOutsideWindow_recentersOnCursor() = runTest {
        // The 2026-12-11 syndrome: narrowing [500, 2500), a published point
        // outside it (the pre-T-376 occur jump) — the window stayed inside
        // the narrowing while the cursor lived outside the field.
        val viewModel = loadedWindowed(session = narrowedSession(500, 2499))
        assertEquals(EditorWindow(500, 2500), viewModel.narrowingState.value.window)
        val outside = offsetOfLine(viewModel.buffer(), 3000)
        viewModel.onSelectionChanged(outside, outside)
        val before = viewModel.windowState.value.window!!
        assertTrue(
            "precondition: point outside the window",
            3000 !in before.startLine until before.endExclusive,
        )

        viewModel.showWholeFile()

        assertFalse(viewModel.narrowingState.value.isNarrowed)
        val after = viewModel.windowState.value.window!!
        assertTrue(
            "window $after must contain the cursor line 3000",
            3000 in after.startLine until after.endExclusive,
        )
        assertEquals(outside, viewModel.selectionRequest.value?.start)
        assertEquals(outside, viewModel.selectionRequest.value?.end)
    }

    @Test
    fun showWholeFile_pointInsideWindow_stillContainsCursor() = runTest {
        val viewModel = loadedWindowed(session = narrowedSession(500, 2499))
        viewModel.jumpToLine(1000)
        val cursor = offsetOfLine(viewModel.buffer(), 1000)

        viewModel.showWholeFile()

        val window = viewModel.windowState.value.window!!
        assertTrue(1000 in window.startLine until window.endExclusive)
        assertEquals(cursor, viewModel.selectionRequest.value?.start)
        assertFalse(viewModel.narrowingState.value.isNarrowed)
    }

    // --- AC-3: jump outside the narrowing widens (shows the match) ---------

    @Test
    fun windowedJump_outsideNarrowing_widensAndCentersOnMatch() = runTest {
        val session = narrowedSession(500, 599)
        val viewModel = loadedWindowed(session = session)
        assertTrue(viewModel.narrowingState.value.isNarrowed)

        viewModel.jumpToLine(3000)

        assertFalse(viewModel.narrowingState.value.isNarrowed)
        assertNull(session.current("todo.org").focus)
        val window = viewModel.windowState.value.window!!
        assertTrue(3000 in window.startLine until window.endExclusive)
        val expected = offsetOfLine(viewModel.buffer(), 3000)
        assertEquals(expected, viewModel.selectionRequest.value?.start)
        assertEquals(expected, viewModel.selectionRequest.value?.end)
        val widen = AppLog.log.recentRecords().filter { it.name == "ui.editor.narrow_widen" }
        assertEquals(1, widen.size)
        assertEquals("jump", widen.single().attributes["trigger"])
        // The buffer is untouched by the view widening.
        assertEquals(largeText(), viewModel.buffer().text())
    }

    @Test
    fun windowedJump_insideNarrowing_keepsNarrowing() = runTest {
        val session = narrowedSession(500, 599)
        val viewModel = loadedWindowed(session = session)

        viewModel.jumpToLine(550)

        assertEquals(EditorWindow(500, 600), viewModel.narrowingState.value.window)
        val window = viewModel.windowState.value.window!!
        assertTrue(window.startLine >= 500 && window.endExclusive <= 600)
        assertTrue(550 in window.startLine until window.endExclusive)
        assertEquals(offsetOfLine(viewModel.buffer(), 550), viewModel.selectionRequest.value?.start)
        assertTrue(
            AppLog.log.recentRecords().none { it.name == "ui.editor.narrow_widen" },
        )
    }

    @Test
    fun wholeFileNarrowedJump_outside_widens() = runTest {
        val text = "* A\n* B\nbody\n* C\n"
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 1, startLine = 1), 1..2)
        }
        val viewModel = viewModel(text, session)
        viewModel.load()
        advanceUntilIdle()
        assertTrue(viewModel.narrowingState.value.isNarrowed)

        viewModel.jumpToLine(3)

        assertFalse(viewModel.narrowingState.value.isNarrowed)
        assertNull(viewModel.windowState.value.window)
        // «* A\n» (4) + «* B\n» (4) + «body\n» (5) = 13.
        assertEquals(13, viewModel.selectionRequest.value?.start)
    }

    @Test
    fun windowedJump_outsideNarrowing_secondJumpIsIdempotent() = runTest {
        // m-3 ревью T-376: повторный прыжок не пишет второй widen и не ломает
        // уже снятое сужение (идемпотентность widenForJumpOutsideNarrowing).
        val session = narrowedSession(500, 599)
        val viewModel = loadedWindowed(session = session)

        viewModel.jumpToLine(3000)
        viewModel.jumpToLine(3000)

        assertFalse(viewModel.narrowingState.value.isNarrowed)
        assertNull(session.current("todo.org").focus)
        val widen = AppLog.log.recentRecords().filter { it.name == "ui.editor.narrow_widen" }
        assertEquals(1, widen.size)
        val window = viewModel.windowState.value.window!!
        assertTrue(3000 in window.startLine until window.endExclusive)
        assertEquals(offsetOfLine(viewModel.buffer(), 3000), viewModel.selectionRequest.value?.start)
    }

    @Test
    fun loadPath_initialStartLineOutsideNarrowing_widens() = runTest {
        // The occur reopen of a killed buffer: Screen.Editor(initialStartLine)
        // lands outside the session focus — the match must be shown.
        val session = narrowedSession(500, 599)
        val viewModel = loadedWindowed(session = session, initialStartLine = 3000)

        assertFalse(viewModel.narrowingState.value.isNarrowed)
        assertNull(session.current("todo.org").focus)
        val window = viewModel.windowState.value.window!!
        assertTrue(3000 in window.startLine until window.endExclusive)
        assertEquals(offsetOfLine(viewModel.buffer(), 3000), viewModel.selectionRequest.value?.start)
    }
}