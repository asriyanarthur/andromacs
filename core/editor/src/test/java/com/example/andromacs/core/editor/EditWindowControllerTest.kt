package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * JVM tests for [EditWindowController] (T-157, AC-1…AC-4).
 *
 * The controller is pure logic over a [WindowDocument], so the document here is
 * a tiny mutable double: the "edit" updates [TestDocument.lines] and then calls
 * [EditWindowController.onDocumentChanged] with the old/new line counts.
 */
class EditWindowControllerTest {

    // --- test double -------------------------------------------------------

    private class TestDocument(
        var lines: List<String>,
        override var endsWithNewline: Boolean = true,
    ) : WindowDocument {
        override val lineCount: Int get() = lines.size

        override fun lineCharLength(line: Int): Int = lines[line].length

        override fun lineByteLength(line: Int): Int =
            lines[line].toByteArray(Charsets.UTF_8).size
    }

    private fun document(lineCount: Int): TestDocument =
        TestDocument(List(lineCount) { "line $it" })

    private fun assertContains(window: EditorWindow, line: Int) {
        assertTrue(line in window.startLine until window.endExclusive, "line $line is outside $window")
    }

    // --- AC-1: shifts at boundaries / end of file --------------------------

    @Test
    fun initialWindowAtTopCoversViewport() {
        val controller = EditWindowController(document(1000))

        assertEquals(EditorWindow(0, 400), controller.window)
        assertEquals(EditorWindow(0, 40), controller.visibleRange)
        assertTrue(controller.windowBytes <= controller.policy.maxWindowBytes)
    }

    @Test
    fun ensureVisibleBelowWindowShiftsDownInChunks() {
        val controller = EditWindowController(document(10_000))

        controller.ensureVisible(EditorWindow(5000, 5001))

        assertContains(controller.window, 5000)
        assertEquals(0, controller.window.startLine % controller.policy.chunkLines)
        assertTrue(controller.window.startLine > 0)
        assertTrue(controller.window.endExclusive <= 10_000)
        assertContains(controller.visibleRange, 5000)
    }

    @Test
    fun ensureVisibleAboveWindowShiftsUpInChunks() {
        val controller = EditWindowController(document(10_000))
        controller.ensureVisible(EditorWindow(5000, 5001))

        controller.ensureVisible(EditorWindow(4700, 4701))

        assertEquals(4600, controller.window.startLine)
        assertEquals(5000, controller.window.endExclusive)
        assertContains(controller.visibleRange, 4700)
    }

    @Test
    fun ensureVisibleAtEndOfFileClampsWindowEnd() {
        val controller = EditWindowController(document(1000))

        controller.ensureVisible(EditorWindow(999, 1000))

        assertEquals(1000, controller.window.endExclusive)
        assertEquals(1000, controller.visibleRange.endExclusive)
        assertContains(controller.visibleRange, 999)
    }

    @Test
    fun cursorOutsideWindowTriggersShift() {
        val controller = EditWindowController(document(1000))
        assertEquals(EditorWindow(0, 400), controller.window)

        // A bare cursor (empty range) on a far line must still bring it in.
        controller.ensureVisible(EditorWindow(800, 800))

        assertContains(controller.window, 800)
        assertContains(controller.visibleRange, 800)
    }

    // --- AC-2: document grow/shrink, one-line and empty --------------------

    @Test
    fun scrollKeepsWindowUntilMarginIsCrossed() {
        val controller = EditWindowController(document(10_000))

        controller.onScroll(100)
        assertEquals(EditorWindow(0, 400), controller.window)
        assertEquals(100, controller.visibleRange.startLine)

        controller.onScroll(400)
        assertEquals(EditorWindow(200, 600), controller.window)
        assertEquals(500, controller.visibleRange.startLine)
    }

    @Test
    fun scrollClampsAtDocumentEdges() {
        val controller = EditWindowController(document(1000))

        controller.onScroll(100_000)
        assertEquals(960, controller.visibleRange.startLine)
        assertEquals(1000, controller.window.endExclusive)

        controller.onScroll(-100_000)
        assertEquals(0, controller.visibleRange.startLine)
        assertEquals(0, controller.window.startLine)
    }

    @Test
    fun documentGrowKeepsWindowValid() {
        val doc = document(1000)
        val controller = EditWindowController(doc)
        controller.ensureVisible(EditorWindow(500, 501))

        doc.lines = doc.lines + List(1000) { "added $it" }
        controller.onDocumentChanged(oldLineCount = 1000, newLineCount = 2000)

        assertEquals(2000, controller.lineCount)
        assertTrue(controller.window.endExclusive <= 2000)
        assertContains(controller.window, controller.visibleRange.startLine)

        controller.ensureVisible(EditorWindow(1999, 2000))
        assertContains(controller.window, 1999)
        assertEquals(2000, controller.window.endExclusive)
    }

    @Test
    fun documentShrinkClampsWindowAndViewport() {
        val doc = document(1000)
        val controller = EditWindowController(doc)
        controller.ensureVisible(EditorWindow(500, 501))
        assertEquals(EditorWindow(200, 600), controller.window)

        doc.lines = doc.lines.subList(0, 50)
        controller.onDocumentChanged(oldLineCount = 1000, newLineCount = 50)

        assertEquals(EditorWindow(0, 50), controller.window)
        assertEquals(10, controller.visibleRange.startLine)
        assertEquals(50, controller.visibleRange.endExclusive)
        assertTrue(controller.windowBytes <= controller.policy.maxWindowBytes)
    }

    @Test
    fun unknownOldLineCountIsRejected() {
        val doc = document(100)
        val controller = EditWindowController(doc)
        doc.lines = doc.lines.subList(0, 50)

        var failed = false
        try {
            controller.onDocumentChanged(oldLineCount = 999, newLineCount = 50)
        } catch (_: IllegalArgumentException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun oneLineDocumentHasSingleLineWindow() {
        val controller = EditWindowController(TestDocument(listOf("only"), endsWithNewline = false))

        assertEquals(EditorWindow(0, 1), controller.window)
        assertEquals(EditorWindow(0, 1), controller.visibleRange)
        assertEquals(4, controller.windowLength)
        assertEquals(0, controller.toLocalLine(0))
        assertEquals(0, controller.toAbsoluteLine(0))
        assertEquals(4, controller.toAbsoluteOffset(4))
    }

    @Test
    fun emptyDocumentIsStable() {
        val controller = EditWindowController(TestDocument(emptyList(), endsWithNewline = false))

        assertEquals(EditorWindow(0, 0), controller.window)
        assertEquals(0, controller.windowLength)
        assertEquals(0, controller.toLocalOffset(0))
        assertNull(controller.toLocalLine(0))

        controller.ensureVisible(EditorWindow(0, 0))
        controller.onScroll(5)
        assertEquals(EditorWindow(0, 0), controller.window)
    }

    @Test
    fun lineStartOffsetOfAnEmptyDocumentIsZeroWhateverItsFinalNewline() {
        // T-393, review round 1 (m-3): a document view with no lines is asked
        // through the default of WindowDocument.lineStartOffset; a declared
        // final newline must not make its only offset 1.
        for (endsWithNewline in listOf(false, true)) {
            val document = TestDocument(emptyList(), endsWithNewline = endsWithNewline)

            assertEquals(0, document.lineStartOffset(0), "final newline: $endsWithNewline")
            assertEquals(0, document.lineStartOffset(5), "final newline: $endsWithNewline")
            assertEquals(0, document.lineStartOffset(-1), "final newline: $endsWithNewline")
        }
    }

    // --- AC-3: narrowing window -------------------------------------------

    @Test
    fun windowStaysInsideNarrowingBounds() {
        val controller = EditWindowController(
            document(1000),
            outerBounds = EditorWindow(100, 200),
        )
        assertEquals(EditorWindow(100, 200), controller.window)

        controller.ensureVisible(EditorWindow(150, 151))
        assertTrue(controller.window.startLine >= 100)
        assertTrue(controller.window.endExclusive <= 200)

        controller.onScroll(1000)
        controller.ensureVisible(EditorWindow(900, 901))
        assertTrue(controller.window.startLine >= 100)
        assertTrue(controller.window.endExclusive <= 200)
        assertTrue(controller.visibleRange.endExclusive <= 200)
        assertEquals(200, controller.window.endExclusive)
    }

    @Test
    fun narrowingBoundsCanBeCleared() {
        val controller = EditWindowController(
            document(1000),
            outerBounds = EditorWindow(100, 200),
        )
        assertEquals(EditorWindow(100, 200), controller.window)

        controller.setOuterBounds(null)

        assertEquals(0, controller.window.startLine)
        assertTrue(controller.window.endExclusive > 200)
    }

    // --- AC-4: byte cap, mapping, determinism -----------------------------

    @Test
    fun byteCapShrinksWindowButKeepsViewport() {
        val doc = TestDocument(List(1000) { "x".repeat(1000) })
        val controller = EditWindowController(doc)

        val window = controller.window
        assertTrue(window.endExclusive - window.startLine < 400, "window: $window")
        assertTrue(
            window.endExclusive - window.startLine >= controller.policy.visibleLines,
            "window: $window",
        )
        assertTrue(controller.windowBytes <= controller.policy.maxWindowBytes)
        assertContains(window, controller.visibleRange.startLine)
        assertContains(window, controller.visibleRange.endExclusive - 1)
    }

    @Test
    fun singlePathologicalLineStillIncluded() {
        val doc = TestDocument(listOf("x".repeat(200_000)) + List(99) { "y" })
        val controller = EditWindowController(doc)

        val window = controller.window
        assertEquals(0, window.startLine)
        assertEquals(controller.policy.visibleLines, window.endExclusive)
        assertTrue(controller.windowBytes > controller.policy.maxWindowBytes)
        assertContains(window, controller.visibleRange.startLine)
    }

    @Test
    fun offsetMappingRoundTrips() {
        val controller = EditWindowController(document(300))
        controller.ensureVisible(EditorWindow(150, 151))

        val length = controller.windowLength
        assertTrue(length > 0)
        for (local in 0..length) {
            val absolute = controller.toAbsoluteOffset(local)
            assertEquals(local, controller.toLocalOffset(absolute!!), "local offset $local")
        }
        assertNull(controller.toAbsoluteOffset(length + 1))

        val windowStart = controller.toAbsoluteOffset(0)!!
        if (windowStart > 0) assertNull(controller.toLocalOffset(windowStart - 1))

        val localLines = controller.window.endExclusive - controller.window.startLine
        for (local in 0 until localLines) {
            assertEquals(controller.window.startLine + local, controller.toAbsoluteLine(local))
            assertEquals(local, controller.toLocalLine(controller.window.startLine + local))
        }
        assertNull(controller.toAbsoluteLine(localLines))
        assertNull(controller.toLocalLine(controller.window.endExclusive))
    }

    @Test
    fun mappingUsesLfTextWithNonAsciiChars() {
        // Cyrillic chars are 1 UTF-16 char but 2 UTF-8 bytes (byte cap only).
        val doc = TestDocument(List(500) { "строка $it" })
        val controller = EditWindowController(doc)
        controller.ensureVisible(EditorWindow(250, 251))

        assertEquals(controller.windowLength, controller.toAbsoluteOffset(controller.windowLength)!! -
            controller.toAbsoluteOffset(0)!!)
        val firstLineOffset = controller.toLocalOffset(
            controller.toAbsoluteOffset(0)!!,
        )!!
        assertEquals(0, firstLineOffset)
    }

    // --- T-159: adopting the exact range held by the field -----------------

    @Test
    fun setWindowAdoptsExactRangeIncludingGrowthByOne() {
        val controller = EditWindowController(document(10_000))
        val typed = EditorWindow(200, 601)

        controller.setWindow(typed)

        assertEquals(typed, controller.window)
        // The viewport stays inside the adopted window.
        assertTrue(controller.visibleRange.startLine >= typed.startLine)
        assertTrue(controller.visibleRange.endExclusive <= typed.endExclusive)
    }

    @Test
    fun setWindowClampsToNarrowingBoundsAndDocument() {
        val controller = EditWindowController(
            document(1000),
            outerBounds = EditorWindow(100, 200),
        )

        controller.setWindow(EditorWindow(150, 400))
        assertEquals(EditorWindow(150, 200), controller.window)

        controller.setWindow(EditorWindow(50, 150))
        assertEquals(EditorWindow(100, 150), controller.window)

        controller.setWindow(EditorWindow(900, 1000))
        assertTrue(controller.window.startLine >= 100)
        assertTrue(controller.window.endExclusive <= 200)
    }

    @Test
    fun setWindowKeepsOffsetsConsistent() {
        val controller = EditWindowController(document(1000))
        controller.ensureVisible(EditorWindow(500, 501))
        val adopted = EditorWindow(300, 700)

        controller.setWindow(adopted)

        assertEquals(adopted, controller.window)
        assertEquals(
            controller.windowLength,
            controller.toAbsoluteOffset(controller.windowLength)!! -
                controller.toAbsoluteOffset(0)!!,
        )
        assertEquals(controller.window.startLine, controller.toAbsoluteLine(0))
    }

    @Test
    fun sameInputProducesSameWindow() {
        val first = EditWindowController(document(10_000))
        val second = EditWindowController(document(10_000))

        val steps = listOf<(EditWindowController) -> Unit>(
            { it.ensureVisible(EditorWindow(5000, 5001)) },
            { it.onScroll(300) },
            { it.ensureVisible(EditorWindow(10, 11)) },
            { it.onScroll(7000) },
            { it.ensureVisible(EditorWindow(9999, 10_000)) },
        )
        for (step in steps) {
            step(first)
            step(second)
            assertEquals(first.window, second.window)
            assertEquals(first.visibleRange, second.visibleRange)
        }
    }

    // --- T-376: chunked scroll reports (AC-1) ------------------------------

    /**
     * The screen reports the viewport top while the user scrolls down (the
     * `onWindowScrolledToLine` shape: a viewport-sized range, not a cursor).
     * The window must walk to EOF in whole chunks with a BOUNDED number of
     * shifts — the ratchet canary (T-162 produced thousands of shifts for a
     * single typing session).
     */
    @Test
    fun scrollReportSequenceWalksToEofInBoundedChunks() {
        val lines = 8000
        val controller = EditWindowController(document(lines))
        val visible = controller.policy.visibleLines
        var previous = controller.window
        var shifts = 0
        var top = 0
        while (top < lines - visible) {
            controller.ensureVisible(EditorWindow(top, top + visible))
            if (controller.window != previous) {
                shifts++
                assertEquals(
                    0,
                    controller.window.startLine % controller.policy.chunkLines,
                    "shift must land on a chunk boundary: ${controller.window}",
                )
                previous = controller.window
            }
            assertContains(controller.window, top)
            top += visible / 2
        }
        controller.ensureVisible(EditorWindow(lines - 1, lines))
        assertEquals(lines, controller.window.endExclusive)
        val bound = lines / controller.policy.chunkLines + 4
        assertTrue(shifts in 1..bound, "shifts=$shifts must be within 1..$bound")
    }

    /** The same walk upwards from EOF: chunked, bounded, clamped at line 0. */
    @Test
    fun scrollReportSequenceWalksBackToTopInBoundedChunks() {
        val lines = 8000
        val controller = EditWindowController(document(lines), initialStartLine = lines - 1)
        val visible = controller.policy.visibleLines
        var previous = controller.window
        var shifts = 0
        var top = lines - visible
        while (top > 0) {
            controller.ensureVisible(EditorWindow(top, top + visible))
            if (controller.window != previous) {
                shifts++
                previous = controller.window
            }
            assertContains(controller.window, top)
            top -= visible / 2
        }
        controller.ensureVisible(EditorWindow(0, visible))
        assertEquals(0, controller.window.startLine)
        val bound = lines / controller.policy.chunkLines + 4
        assertTrue(shifts in 1..bound, "shifts=$shifts must be within 1..$bound")
    }

}
