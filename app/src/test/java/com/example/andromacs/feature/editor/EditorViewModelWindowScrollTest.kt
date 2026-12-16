package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.feature.editor.NarrowingSession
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * T-376 (S-029 chunked-scroll): JVM tests of the scroll→window report
 * (AC-1 — chunked shifts with a bounded counter, byte-exact typing after
 * scroll-driven shifts), the widen recenter on the cursor (AC-2) and the
 * jump-outside-narrowing decision (AC-3, owner amendment 2026-12-11 —
 * narrowing is preserved; a stale/external target clamps to its edge).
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
        killRing: KillRing = KillRing(),
    ) = EditorViewModel(
        relativePath = "todo.org",
        repository = FakeEditorRepository(text),
        saveRepository = FakeSaveRepository(),
        narrowingSession = session,
        initialStartLine = initialStartLine,
        killRing = killRing,
        ioDispatcher = UnconfinedTestDispatcher(),
    )

    private suspend fun TestScope.loadedWindowed(
        text: String = largeText(),
        session: NarrowingSession = NarrowingSession(),
        initialStartLine: Int? = null,
        killRing: KillRing = KillRing(),
    ): EditorViewModel {
        val viewModel = viewModel(text, session, initialStartLine, killRing)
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
    fun exhaustedGiantFold_movesToNextVisibleLineAndBackWithoutSourceEdit() = runTest {
        val text = buildString {
            append("* Top\n")
            repeat(1_000) { append("body $it ${"x".repeat(24)}\n") }
            append("* Next\n")
            append(largeText())
        }
        val viewModel = loadedWindowed(text)
        val original = viewModel.buffer()
        viewModel.orgCycle(0)
        advanceUntilIdle()
        assertEquals(EditorWindow(0, 400), viewModel.windowState.value.window)

        assertTrue(viewModel.onWindowScrollExhausted(1))

        val forward = viewModel.windowState.value.window!!
        assertTrue("next visible headline is outside $forward", 1_001 in forward.startLine until forward.endExclusive)
        val nextOffset = viewModel.buffer().lineStartOffset(1_001)
        assertTrue(viewModel.projectionVisibleRanges().any { nextOffset in it.start until it.endExclusive })
        assertEquals(original.editableText(), viewModel.buffer().editableText())
        assertFalse(viewModel.buffer().isDirty)
        assertFalse(viewModel.historyState.value.canUndo)

        assertTrue(viewModel.onWindowScrollExhausted(-1))

        val backward = viewModel.windowState.value.window!!
        assertTrue(0 in backward.startLine until backward.endExclusive)
        assertEquals(original.editableText(), viewModel.buffer().editableText())
        assertFalse(viewModel.buffer().isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
    }

    @Test
    fun exhaustedScrollAtEofIsANoOp() = runTest {
        val viewModel = loadedWindowed(initialStartLine = 7_999)
        val before = viewModel.windowState.value.window

        assertFalse(viewModel.onWindowScrollExhausted(1))

        assertEquals(before, viewModel.windowState.value.window)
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
        // Defensive form of the 2026-12-11 syndrome: narrowing [500, 2500)
        // and a stale externally published point outside it. Normal jumps are
        // clamped by AC-3; explicit widen must nevertheless recenter on point.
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

    // --- AC-3: narrowing survives every jump; stale targets stay inside ----

    @Test
    fun windowedJump_outsideNarrowing_keepsNarrowingAndClampsToLastLine() = runTest {
        val session = narrowedSession(500, 599)
        val viewModel = loadedWindowed(session = session)
        assertTrue(viewModel.narrowingState.value.isNarrowed)

        viewModel.jumpToLine(3000)

        assertEquals(EditorWindow(500, 600), viewModel.narrowingState.value.window)
        assertEquals("line 500", session.current("todo.org").focus?.title)
        val window = viewModel.windowState.value.window!!
        assertTrue(window.startLine >= 500 && window.endExclusive <= 600)
        assertTrue(599 in window.startLine until window.endExclusive)
        val expected = offsetOfLine(viewModel.buffer(), 599)
        assertEquals(expected, viewModel.selectionRequest.value?.start)
        assertEquals(expected, viewModel.selectionRequest.value?.end)
        assertTrue(
            AppLog.log.recentRecords().none { it.name == "ui.editor.narrow_widen" },
        )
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
    fun wholeFileNarrowedJump_outside_staysInside() = runTest {
        val text = "* A\n* B\nbody\n* C\n"
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 1, startLine = 1), 1..2)
        }
        val viewModel = viewModel(text, session)
        viewModel.load()
        advanceUntilIdle()
        assertTrue(viewModel.narrowingState.value.isNarrowed)

        viewModel.jumpToLine(3)

        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        assertEquals("B", session.current("todo.org").focus?.title)
        assertNull(viewModel.windowState.value.window)
        // Target clamps from «* C» (line 3) to «body» (line 2): 4 + 4 = 8.
        assertEquals(8, viewModel.selectionRequest.value?.start)
        assertTrue(
            AppLog.log.recentRecords().none { it.name == "ui.editor.narrow_widen" },
        )
    }

    @Test
    fun windowedJump_outsideNarrowing_aboveAndBelow_neverWidens() = runTest {
        val session = narrowedSession(500, 599)
        val viewModel = loadedWindowed(session = session)

        viewModel.jumpToLine(3000)
        assertEquals(offsetOfLine(viewModel.buffer(), 599), viewModel.selectionRequest.value?.start)
        viewModel.jumpToLine(0)

        assertEquals(EditorWindow(500, 600), viewModel.narrowingState.value.window)
        assertEquals("line 500", session.current("todo.org").focus?.title)
        assertTrue(
            AppLog.log.recentRecords().none { it.name == "ui.editor.narrow_widen" },
        )
        val window = viewModel.windowState.value.window!!
        assertTrue(500 in window.startLine until window.endExclusive)
        assertEquals(offsetOfLine(viewModel.buffer(), 500), viewModel.selectionRequest.value?.start)
        assertEquals(largeText(), viewModel.buffer().text())
    }

    @Test
    fun loadPath_initialStartLineOutsideNarrowing_staysInside() = runTest {
        // Reopening a killed buffer from a stale occur snapshot must not widen
        // the buffer: the best-effort target is the nearest accessible line.
        val session = narrowedSession(500, 599)
        val viewModel = loadedWindowed(session = session, initialStartLine = 3000)

        assertEquals(EditorWindow(500, 600), viewModel.narrowingState.value.window)
        assertEquals("line 500", session.current("todo.org").focus?.title)
        val window = viewModel.windowState.value.window!!
        assertTrue(599 in window.startLine until window.endExclusive)
        assertEquals(offsetOfLine(viewModel.buffer(), 599), viewModel.selectionRequest.value?.start)
        assertTrue(
            AppLog.log.recentRecords().none { it.name == "ui.editor.narrow_widen" },
        )
    }

    @Test
    fun wholeFileJump_emptyNarrowingAtEof_publishesAccessibleBoundary() = runTest {
        val session = NarrowingSession().apply {
            setFocus(
                "todo.org",
                OutlineFocus(title = "B", level = 1, startLine = 1),
                1..1,
            )
        }
        val viewModel = viewModel("* A\n* B\n", session)
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("")
        assertEquals(EditorWindow(1, 1), viewModel.narrowingState.value.window)

        viewModel.jumpToLine(0)

        assertEquals(EditorWindow(1, 1), viewModel.narrowingState.value.window)
        assertEquals(viewModel.buffer().editableText().length, viewModel.selectionRequest.value?.start)
    }

    @Test
    fun windowedJump_emptyNarrowingAtEof_publishesWindowOrigin() = runTest {
        val viewModel = loadedWindowed(session = narrowedSession(7999, 7999))
        viewModel.onTextChanged("")
        val empty = viewModel.narrowingState.value.window
        assertEquals(7999, empty?.startLine)
        assertEquals(empty?.startLine, empty?.endExclusive)

        viewModel.jumpToLine(0)

        val window = viewModel.windowState.value.window!!
        assertEquals(window.startLine, window.endExclusive)
        assertEquals(viewModel.windowState.value.startOffset, viewModel.selectionRequest.value?.start)
        assertEquals(viewModel.buffer().editableText().length, viewModel.selectionRequest.value?.start)
    }

    @Test
    fun windowedJump_outsideNarrowing_keepsMultipleCursors() = runTest {
        val viewModel = loadedWindowed(session = narrowedSession(500, 599))
        val point = offsetOfLine(viewModel.buffer(), 550)
        assertTrue(viewModel.mcMarkNext(point))
        val cursors = viewModel.mcState.value.cursors
        assertTrue(viewModel.mcState.value.active)

        viewModel.jumpToLine(3000)

        assertTrue(viewModel.mcState.value.active)
        assertEquals(cursors, viewModel.mcState.value.cursors)
        assertEquals(EditorWindow(500, 600), viewModel.narrowingState.value.window)
    }

    @Test
    fun replaceAllReplacesAMatchOutsideTheCurrentWindow() = runTest {
        val source = buildString {
            append("needle\n")                                        // match 1 — the window opens on it
            repeat(4_000) { append("filler $it ${"x".repeat(24)}\n") } // ~145 KiB without a match
            append("needle\n")                                        // match 2 — far beyond the first window
            repeat(500) { append("tail $it ${"x".repeat(24)}\n") }   // total >150 KiB → windowed
        }
        val viewModel = loadedWindowed(source)
        assertEquals(
            ReplaceStartResult.Started,
            viewModel.startQueryReplace("needle", "Q", regexMode = false, absoluteCursorOffset = 0),
        )

        viewModel.replaceAll()

        // FR-R1.3: ONE `!` replaces BOTH matches and finishes the session. The
        // window edge is not hidden bytes: the out-of-window match is an
        // ordinary write, not a reject (T-398 round 3, form A).
        assertFalse(
            "the out-of-window match must be replaced by one `!`",
            viewModel.buffer().editableText().contains("\nneedle\n"),
        )
        assertNull("…and the session must be finished", viewModel.replaceState.value)
    }

    @Test
    fun yankOverARegionCrossingTheCurrentWindowEdgeReplacesIt() = runTest {
        val ring = KillRing().apply { push("Y") }
        val viewModel = loadedWindowed(killRing = ring)
        val buffer = viewModel.buffer()
        assertTrue(viewModel.setMark(offsetOfLine(buffer, 10))) // C-SPC: the mark in the first window
        // Pure scroll by several windows: the mark survives (publishPoint
        // keeps it — only a user selection deactivates it, S-059 FR-2).
        viewModel.onWindowScrolledToLine(6_000)
        advanceUntilIdle()
        val point = offsetOfLine(buffer, 6_000)
        viewModel.movePointTo(point, point, "hardware", "test")

        // S-059 FR-5: C-y over the active canonical region replaces it. The
        // region is ordinary content of ONE source run even though it crosses
        // the window edge (T-398 round 3, form B).
        val inserted = viewModel.yank(point)
        assertNotNull("C-y over the active region must replace it", inserted)
        assertFalse(
            "the replaced lines are gone from the source",
            viewModel.buffer().editableText().contains("* line 5000"),
        )
    }
}
