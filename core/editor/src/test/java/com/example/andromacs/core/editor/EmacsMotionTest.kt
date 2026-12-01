package com.example.andromacs.core.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests of the pure Emacs point-motion commands (S-047 FR-1, T-266).
 *
 * The document helper mirrors `EditorBuffer.editableText` semantics (LF
 * between lines, optional final `\n`); a cross-check against a real
 * [EditorBuffer] proves the offset space matches the editor's.
 */
class EmacsMotionTest {

    /** LF document of [text] with the `editableText` line-split convention. */
    private fun doc(text: String): ListMotionDocument {
        val ends = text.endsWith("\n")
        val body = if (ends) text.dropLast(1) else text
        val lines = if (body.isEmpty()) listOf("") else body.split("\n")
        return ListMotionDocument(lines, ends)
    }

    private fun move(
        text: String,
        offset: Int,
        command: EmacsMotion.Command,
        goalColumn: Int? = null,
        pageLines: Int = 1,
        pointMin: Int = 0,
        pointMax: Int = -1,
    ): PointMotion {
        val document = doc(text)
        val max = if (pointMax >= 0) pointMax else document.documentLength()
        return EmacsMotion.move(document, offset, command, pointMin, max, goalColumn, pageLines)
    }

    // --- char motions -------------------------------------------------------

    @Test
    fun forwardChar_movesOneCharAndCrossesNewline() {
        assertEquals(1, move("ab\ncd", 0, EmacsMotion.Command.FORWARD_CHAR).offset)
        assertEquals(2, move("ab\ncd", 1, EmacsMotion.Command.FORWARD_CHAR).offset)
        // On the separator itself: crosses to the next line start.
        assertEquals(3, move("ab\ncd", 2, EmacsMotion.Command.FORWARD_CHAR).offset)
    }

    @Test
    fun forwardChar_atBufferEnd_isNoOp() {
        assertEquals(2, move("ab", 2, EmacsMotion.Command.FORWARD_CHAR).offset)
        assertEquals(3, move("ab\n", 3, EmacsMotion.Command.FORWARD_CHAR).offset)
    }

    @Test
    fun backwardChar_movesOneCharAndCrossesNewline() {
        assertEquals(2, move("ab\ncd", 3, EmacsMotion.Command.BACKWARD_CHAR).offset)
        assertEquals(0, move("ab\ncd", 1, EmacsMotion.Command.BACKWARD_CHAR).offset)
    }

    @Test
    fun backwardChar_atBufferStart_isNoOp() {
        assertEquals(0, move("ab\ncd", 0, EmacsMotion.Command.BACKWARD_CHAR).offset)
    }

    // --- line motions -------------------------------------------------------

    @Test
    fun nextLine_keepsGoalColumnAcrossShortAndLongLines() {
        val text = "long line here\nhi\nanother long line"
        // Column 5 of line 0 → line 1 clamps to its length (2) …
        val first = move(text, 5, EmacsMotion.Command.NEXT_LINE)
        assertEquals(15 + 2, first.offset)
        assertEquals(5, first.goalColumn)
        // … and the goal survives to line 2 (long enough again).
        val second = EmacsMotion.move(
            doc(text), first.offset, EmacsMotion.Command.NEXT_LINE,
            goalColumn = first.goalColumn,
        )
        assertEquals(18 + 5, second.offset)
        // Back with the same goal returns to the original column.
        val back1 = EmacsMotion.move(
            doc(text), second.offset, EmacsMotion.Command.PREVIOUS_LINE,
            goalColumn = second.goalColumn,
        )
        assertEquals(15 + 2, back1.offset)
        val back2 = EmacsMotion.move(
            doc(text), back1.offset, EmacsMotion.Command.PREVIOUS_LINE,
            goalColumn = back1.goalColumn,
        )
        assertEquals(5, back2.offset)
    }

    @Test
    fun nextLine_establishesGoalFromCurrentColumn() {
        val result = move("abc\ndefgh", 2, EmacsMotion.Command.NEXT_LINE)
        assertEquals(4 + 2, result.offset)
        assertEquals(2, result.goalColumn)
    }

    @Test
    fun nextLine_atLastLine_goesToLineEnd() {
        assertEquals(5, move("ab\ncd", 3, EmacsMotion.Command.NEXT_LINE).offset)
        assertEquals(5, move("ab\ncd", 5, EmacsMotion.Command.NEXT_LINE).offset)
    }

    @Test
    fun nextLine_pastFinalNewline_isNoOp() {
        // point-max of "ab\n" is 3 (after the separator); Emacs stays.
        assertEquals(3, move("ab\n", 3, EmacsMotion.Command.NEXT_LINE).offset)
    }

    @Test
    fun previousLine_atFirstLine_goesToLineStart() {
        assertEquals(0, move("ab\ncd", 1, EmacsMotion.Command.PREVIOUS_LINE).offset)
        assertEquals(0, move("ab\ncd", 0, EmacsMotion.Command.PREVIOUS_LINE).offset)
    }

    @Test
    fun beginningAndEndOfLine_useLogicalLineBounds() {
        assertEquals(3, move("ab\ncd", 4, EmacsMotion.Command.BEGINNING_OF_LINE).offset)
        assertEquals(5, move("ab\ncd", 4, EmacsMotion.Command.END_OF_LINE).offset)
        // On the separator: still the first line.
        assertEquals(0, move("ab\ncd", 2, EmacsMotion.Command.BEGINNING_OF_LINE).offset)
        assertEquals(2, move("ab\ncd", 2, EmacsMotion.Command.END_OF_LINE).offset)
    }

    @Test
    fun horizontalCommands_resetGoalColumn() {
        assertNull(move("ab\ncd", 1, EmacsMotion.Command.FORWARD_CHAR).goalColumn)
        assertNull(move("ab\ncd", 1, EmacsMotion.Command.BEGINNING_OF_LINE).goalColumn)
        assertNull(move("ab\ncd", 1, EmacsMotion.Command.END_OF_LINE).goalColumn)
        assertNull(move("ab cd", 1, EmacsMotion.Command.FORWARD_WORD).goalColumn)
    }

    // --- word motions -------------------------------------------------------

    @Test
    fun forwardWord_landsOnWordEnd() {
        assertEquals(5, move("hello world", 0, EmacsMotion.Command.FORWARD_WORD).offset)
        assertEquals(11, move("hello world", 5, EmacsMotion.Command.FORWARD_WORD).offset)
        // Inside a word: to its end (Emacs semantics).
        assertEquals(5, move("hello world", 3, EmacsMotion.Command.FORWARD_WORD).offset)
        assertEquals(11, move("hello world", 11, EmacsMotion.Command.FORWARD_WORD).offset)
    }

    @Test
    fun forwardWord_skipsPunctuationAndWhitespace() {
        assertEquals(10, move("  -- hello", 0, EmacsMotion.Command.FORWARD_WORD).offset)
    }

    @Test
    fun forwardWord_crossesLinesAndEmptyLines() {
        // "ab\n\ncd": no word left on lines 0/1 → end of "cd".
        assertEquals(6, move("ab\n\ncd", 2, EmacsMotion.Command.FORWARD_WORD).offset)
    }

    @Test
    fun forwardWord_noWordLeft_goesToBufferEnd() {
        assertEquals(5, move("ab --", 3, EmacsMotion.Command.FORWARD_WORD).offset)
    }

    @Test
    fun backwardWord_landsOnWordStart() {
        assertEquals(6, move("hello world", 11, EmacsMotion.Command.BACKWARD_WORD).offset)
        assertEquals(0, move("hello world", 6, EmacsMotion.Command.BACKWARD_WORD).offset)
        assertEquals(6, move("hello world", 8, EmacsMotion.Command.BACKWARD_WORD).offset)
        assertEquals(0, move("hello world", 0, EmacsMotion.Command.BACKWARD_WORD).offset)
    }

    @Test
    fun backwardWord_crossesLines() {
        // From "d" of "cd": start of "cd"; from start of "cd": start of "ab".
        assertEquals(3, move("ab\ncd", 4, EmacsMotion.Command.BACKWARD_WORD).offset)
        assertEquals(0, move("ab\ncd", 3, EmacsMotion.Command.BACKWARD_WORD).offset)
    }

    @Test
    fun words_areUnicodeLettersAndDigits() {
        assertEquals(6, move("привет мир", 0, EmacsMotion.Command.FORWARD_WORD).offset)
        assertEquals(4, move("café naïve", 0, EmacsMotion.Command.FORWARD_WORD).offset)
        assertEquals(8, move("слово123 x", 0, EmacsMotion.Command.FORWARD_WORD).offset)
        assertEquals(0, move("привет мир", 6, EmacsMotion.Command.BACKWARD_WORD).offset)
    }

    // --- page motions -------------------------------------------------------

    @Test
    fun scrollUp_movesPageLinesKeepingGoal() {
        val text = (0..9).joinToString("\n") { "line$it" }
        val result = move(text, 2, EmacsMotion.Command.SCROLL_UP, pageLines = 3)
        // Line 0 col 2 → line 3 col 2 ("line3" is long enough).
        assertEquals(doc(text).lineStartOffset(3) + 2, result.offset)
        assertEquals(2, result.goalColumn)
    }

    @Test
    fun scrollDown_clampsAtBufferStart() {
        val text = (0..9).joinToString("\n") { "line$it" }
        val result = move(text, doc(text).lineStartOffset(1), EmacsMotion.Command.SCROLL_DOWN, pageLines = 5)
        assertEquals(0, result.offset)
    }

    @Test
    fun scrollUp_atLastLine_goesToLineEnd() {
        val text = "ab\ncd"
        assertEquals(5, move(text, 3, EmacsMotion.Command.SCROLL_UP, pageLines = 5).offset)
    }

    // --- buffer edges -------------------------------------------------------

    @Test
    fun bufferMotions_goToClampedEdges() {
        assertEquals(0, move("ab\ncd", 4, EmacsMotion.Command.BEGINNING_OF_BUFFER).offset)
        assertEquals(5, move("ab\ncd", 0, EmacsMotion.Command.END_OF_BUFFER).offset)
        assertEquals(3, move("ab\n", 0, EmacsMotion.Command.END_OF_BUFFER).offset)
    }

    // --- narrowing clamps (FR-4c) -------------------------------------------

    @Test
    fun narrowingBounds_clampEveryCommand() {
        val text = "a\nb\nc\nd"
        // Bounds = line 1 only: pointMin = 2 ("b" start), pointMax = 4 ("c" start).
        val min = 2
        val max = 4
        assertEquals(3, move(text, 2, EmacsMotion.Command.FORWARD_CHAR, pointMin = min, pointMax = max).offset)
        assertEquals(4, move(text, 3, EmacsMotion.Command.FORWARD_CHAR, pointMin = min, pointMax = max).offset)
        assertEquals(2, move(text, 2, EmacsMotion.Command.BACKWARD_CHAR, pointMin = min, pointMax = max).offset)
        assertEquals(4, move(text, 2, EmacsMotion.Command.NEXT_LINE, pointMin = min, pointMax = max).offset)
        assertEquals(2, move(text, 3, EmacsMotion.Command.PREVIOUS_LINE, pointMin = min, pointMax = max).offset)
        assertEquals(2, move(text, 3, EmacsMotion.Command.BEGINNING_OF_BUFFER, pointMin = min, pointMax = max).offset)
        assertEquals(4, move(text, 2, EmacsMotion.Command.END_OF_BUFFER, pointMin = min, pointMax = max).offset)
    }

    // --- empty documents ----------------------------------------------------

    @Test
    fun emptyDocument_everyCommandIsSafe() {
        val empty = ListMotionDocument(emptyList(), false)
        for (command in EmacsMotion.Command.entries) {
            val result = EmacsMotion.move(empty, 0, command)
            assertEquals(0, result.offset)
            assertNull(result.goalColumn)
        }
    }

    @Test
    fun emptyLine_motionsAreSafe() {
        assertEquals(1, move("\n", 0, EmacsMotion.Command.FORWARD_CHAR).offset)
        assertEquals(0, move("\n", 0, EmacsMotion.Command.NEXT_LINE).offset)
        assertEquals(0, move("\n", 1, EmacsMotion.Command.BACKWARD_CHAR).offset)
        assertEquals(0, move("", 0, EmacsMotion.Command.END_OF_LINE).offset)
    }

    // --- offset-space cross-check against EditorBuffer ----------------------

    @Test
    fun listMotionDocument_matchesEditorBufferEditableText() {
        val samples = listOf(
            "ab\ncd",
            "ab\n",
            "ab",
            "one\ntwo\nthree\n",
            "\n",
            "a\n\nb",
        )
        for (text in samples) {
            val buffer = EditorBuffer.fromText(text)
            val document = doc(text)
            val editable = buffer.editableText()
            assertEquals(editable.length, document.documentLength())
            assertEquals(buffer.lineCount, document.lineCount)
            assertEquals(buffer.endsWithNewline, document.endsWithNewline)
            for (offset in 0..editable.length) {
                val line = document.lineOfOffset(offset)
                val start = document.lineStartOffset(line)
                // An offset past the final `\n` clamps to the last line.
                assertEquals(
                    "lineOfOffset($offset) of «$text»",
                    minOf(editable.substring(0, offset).count { it == '\n' }, buffer.lineCount - 1),
                    line,
                )
                assertTrue(editable.startsWith(buffer.lines[line], start))
                assertEquals(buffer.lines[line], document.line(line))
            }
        }
    }
}
