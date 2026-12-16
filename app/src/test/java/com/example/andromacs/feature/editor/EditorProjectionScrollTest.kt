package com.example.andromacs.feature.editor

import androidx.compose.ui.text.TextRange
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.editor.VisibleProjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** T-398 C-3: scroll/anchor/status mapping across folded and sparse runs. */
class EditorProjectionScrollTest {

    private fun projection(buffer: EditorBuffer, ranges: List<SourceRange>): VisibleProjection =
        VisibleProjection.of("scroll", 0L, 0L, buffer.editableLength, ranges)

    private fun starts(text: String): IntArray {
        val result = mutableListOf(0)
        text.forEachIndexed { index, char -> if (char == '\n') result += index + 1 }
        result += text.length
        return result.toIntArray()
    }

    @Test
    fun visibleAndSourceLinesRoundTripAcrossArbitraryGaps() {
        val buffer = EditorBuffer.fromText((0 until 12).joinToString("\n") { "line $it" } + "\n")
        val projection = projection(
            buffer,
            listOf(
                SourceRange(buffer.lineStartOffset(1), buffer.lineStartOffset(3)),
                SourceRange(buffer.lineStartOffset(5), buffer.lineStartOffset(6)),
                SourceRange(buffer.lineStartOffset(8), buffer.lineStartOffset(9)),
            ),
        )
        val starts = starts(projection.visibleText(buffer.editableTextView()))

        assertEquals(1, sourceLineAtVisibleLine(projection, starts, 0, buffer::lineOfOffset))
        assertEquals(2, sourceLineAtVisibleLine(projection, starts, 1, buffer::lineOfOffset))
        assertEquals(5, sourceLineAtVisibleLine(projection, starts, 2, buffer::lineOfOffset))
        assertEquals(8, sourceLineAtVisibleLine(projection, starts, 3, buffer::lineOfOffset))
        assertEquals(0, visibleLineAtSourceLine(projection, buffer.lineStartOffset(1), starts))
        assertEquals(2, visibleLineAtSourceLine(projection, buffer.lineStartOffset(5), starts))
        assertEquals(3, visibleLineAtSourceLine(projection, buffer.lineStartOffset(8), starts))
        assertNull(visibleLineAtSourceLine(projection, buffer.lineStartOffset(4), starts))
        assertNull(sourceLineAtVisibleLine(projection, starts, 4, buffer::lineOfOffset))
    }

    @Test
    fun residualAnchorMapsOldVisibleLineThroughSourceIntoNewProjection() {
        val buffer = EditorBuffer.fromText((0 until 12).joinToString("\n") { "l$it" } + "\n")
        val old = projection(
            buffer,
            listOf(
                SourceRange(buffer.lineStartOffset(0), buffer.lineStartOffset(4)),
                SourceRange(buffer.lineStartOffset(8), buffer.lineStartOffset(10)),
            ),
        )
        val oldStarts = starts(old.visibleText(buffer.editableTextView()))
        val oldLocal = 4
        val sourceLine = sourceLineAtVisibleLine(old, oldStarts, oldLocal, buffer::lineOfOffset)
        val new = projection(
            buffer,
            listOf(
                SourceRange(buffer.lineStartOffset(2), buffer.lineStartOffset(3)),
                SourceRange(buffer.lineStartOffset(8), buffer.lineStartOffset(10)),
            ),
        )
        val newStarts = starts(new.visibleText(buffer.editableTextView()))

        assertEquals(8, sourceLine)
        assertEquals(1, visibleLineAtSourceLine(new, buffer.lineStartOffset(sourceLine!!), newStarts))
        assertNull(visibleLineAtSourceLine(new, buffer.lineStartOffset(3), newStarts))
    }

    @Test
    fun sourceLineLookupRejectsANewlineChangedBufferOutsideTheSnapshot() {
        val oldBuffer = EditorBuffer.fromText("* Top\na\nb\nc\n")
        val oldProjection = projection(oldBuffer, listOf(SourceRange(0, oldBuffer.editableLength)))
        val oldStarts = starts(oldProjection.visibleText(oldBuffer.editableTextView()))
        val newBuffer = EditorBuffer.fromText("* Top a\nb\nc\n")
        assertEquals(oldBuffer.editableLength, newBuffer.editableLength)
        val sample = ScrollReportSample(
            scrollPx = 0,
            visible = oldProjection.visibleRanges(),
            projection = oldProjection,
            sourceBuffer = oldBuffer,
            sourceEditCount = 0L,
            text = oldProjection.visibleText(oldBuffer.editableTextView()),
            composing = false,
            layout = null,
            selection = TextRange.Zero,
            settling = false,
            epoch = 0,
        )

        assertEquals(
            3,
            sourceLineForScrollSample(sample, oldStarts, 3, oldBuffer, currentEditCount = 0L),
        )
        assertNull(sourceLineForScrollSample(sample, oldStarts, 3, newBuffer, currentEditCount = 1L))
        // A reload with the same counter is still another immutable source index.
        assertNull(sourceLineForScrollSample(sample, oldStarts, 3, newBuffer, currentEditCount = 0L))
    }

    @Test
    fun scrollSampleRejectsNewProjectionPairedWithStaleCapturedBuffer() {
        val oldBuffer = EditorBuffer.fromText("* Top\na\nb\nc\n")
        val newBuffer = EditorBuffer.fromText("* Top\n\n\na\nb\nc\n")
        val newProjection = VisibleProjection.of(
            "editor",
            1L,
            1L,
            newBuffer.editableLength,
            listOf(SourceRange(0, newBuffer.editableLength)),
        )
        val newText = newProjection.visibleText(newBuffer.editableTextView())
        val sample = ScrollReportSample(
            scrollPx = 1,
            visible = newProjection.visibleRanges(),
            projection = newProjection,
            sourceBuffer = oldBuffer,
            sourceEditCount = 1L,
            text = newText,
            composing = false,
            layout = null,
            selection = TextRange.Zero,
            settling = false,
            epoch = 0,
        )

        assertNull(
            sourceLineForScrollSample(
                sample,
                starts(newText),
                localLine = 4,
                currentBuffer = oldBuffer,
                currentEditCount = 1L,
            ),
        )
    }

    @Test
    fun emptyProjectionAndFinalNewlineKeepOneExactCaretLine() {
        val buffer = EditorBuffer.fromText("a\nb\n")
        val caret = buffer.lineStartOffset(1)
        val projection = projection(buffer, listOf(SourceRange.point(caret)))
        val starts = starts(projection.visibleText(buffer.editableTextView()))

        assertEquals(1, sourceLineAtVisibleLine(projection, starts, 0, buffer::lineOfOffset))
        assertEquals(0, visibleLineAtSourceLine(projection, caret, starts))
        assertNull(sourceLineAtVisibleLine(projection, starts, 1, buffer::lineOfOffset))

        val whole = projection(buffer, listOf(SourceRange(0, buffer.editableLength)))
        val wholeStarts = starts(whole.visibleText(buffer.editableTextView()))
        assertNull(sourceLineAtVisibleLine(whole, wholeStarts, 2, buffer::lineOfOffset))
    }
}
