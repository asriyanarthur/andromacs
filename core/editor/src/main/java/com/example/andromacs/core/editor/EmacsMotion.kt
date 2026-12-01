package com.example.andromacs.core.editor

/**
 * Read-only LF document view for Emacs point motion (S-047, T-266).
 *
 * Offsets live in the LF-normalized editor space (`EditorBuffer.editableText`
 * semantics: one `\n` between lines, a final `\n` when [endsWithNewline]).
 * Implementations must answer lookups without rebuilding the document text:
 * the motion commands run on the keystroke path (S-047 FR-4a).
 */
interface MotionDocument {
    val lineCount: Int

    /** `true` when the LF editor text ends with a final `\n`. */
    val endsWithNewline: Boolean

    /** Content of [index] without its separator. */
    fun line(index: Int): String

    /** Absolute LF offset of the first char of [index] (clamped to the document). */
    fun lineStartOffset(index: Int): Int

    /** Document line containing the LF [offset] (clamped to the document). */
    fun lineOfOffset(offset: Int): Int

    /** Absolute LF offset just past the last char (final `\n` included). */
    fun documentLength(): Int
}

/**
 * [MotionDocument] over a plain line list with a cached line-start prefix
 * (S-047, T-266). Construction is O(lines); lookups are O(1)/O(log lines).
 * Used by tests and by callers without a cached window document.
 */
class ListMotionDocument(
    private val lines: List<String>,
    override val endsWithNewline: Boolean,
) : MotionDocument {

    private val starts: IntArray = IntArray(lines.size + 1).also { prefix ->
        var offset = 0
        for (index in lines.indices) {
            prefix[index] = offset
            offset += lines[index].length + 1
        }
        prefix[lines.size] = offset
    }

    override val lineCount: Int get() = lines.size

    override fun line(index: Int): String = lines[index]

    override fun lineStartOffset(index: Int): Int = when {
        index <= 0 -> 0
        index >= lineCount -> documentLength()
        else -> starts[index]
    }

    override fun lineOfOffset(offset: Int): Int {
        if (lineCount == 0) return 0
        val clamped = offset.coerceIn(0, documentLength())
        var low = 0
        var high = lineCount - 1
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (starts[mid] <= clamped) low = mid else high = mid - 1
        }
        return low
    }

    override fun documentLength(): Int {
        if (lineCount == 0) return 0
        val total = starts[lineCount]
        return total - 1 + if (endsWithNewline) 1 else 0
    }
}

/**
 * Result of a point motion: the new absolute LF offset and the goal column to
 * keep for consecutive vertical moves (`null` resets it — S-047 FR-1a).
 */
data class PointMotion(val offset: Int, val goalColumn: Int?)

/**
 * Pure Emacs point-motion commands (S-047 FR-1, T-266).
 *
 * Semantics follow Emacs fundamental-mode over the LF editor text: characters
 * cross line separators, lines are **logical** document lines (OQ-S047-3),
 * words are runs of Unicode letters/digits (a syntax-table simplification),
 * and pages move by [pageLines] logical lines keeping the goal column.
 * Every result is clamped to `[pointMin, pointMax]` — the narrowing bounds
 * (S-047 FR-4c) or the whole document. No command mutates the document.
 */
object EmacsMotion {

    /** The 12 motion commands of S-047 FR-1; [logName] is the journal value. */
    enum class Command(val logName: String) {
        FORWARD_CHAR("forward-char"),
        BACKWARD_CHAR("backward-char"),
        NEXT_LINE("next-line"),
        PREVIOUS_LINE("previous-line"),
        BEGINNING_OF_LINE("beginning-of-line"),
        END_OF_LINE("end-of-line"),
        FORWARD_WORD("forward-word"),
        BACKWARD_WORD("backward-word"),
        SCROLL_UP("scroll-up-command"),
        SCROLL_DOWN("scroll-down-command"),
        BEGINNING_OF_BUFFER("beginning-of-buffer"),
        END_OF_BUFFER("end-of-buffer"),
    }

    /**
     * Computes the new point of [command] from the absolute LF [offset].
     *
     * @param pointMin lower clamp (narrowing start or 0)
     * @param pointMax upper clamp (narrowing end or the document length)
     * @param goalColumn temporary goal column of consecutive vertical moves;
     *   `null` establishes it from the current column (Emacs semantics)
     * @param pageLines logical lines per page for [Command.SCROLL_UP]/
     *   [Command.SCROLL_DOWN] (viewport minus overlap, computed by the caller)
     */
    fun move(
        document: MotionDocument,
        offset: Int,
        command: Command,
        pointMin: Int = 0,
        pointMax: Int = document.documentLength(),
        goalColumn: Int? = null,
        pageLines: Int = 1,
    ): PointMotion {
        val min = pointMin.coerceAtLeast(0)
        val max = maxOf(min, pointMax)
        if (document.lineCount == 0) return PointMotion(min.coerceAtMost(max), null)
        val point = offset.coerceIn(min, max)
        val line = document.lineOfOffset(point)
        val lineStart = document.lineStartOffset(line)
        val column = point - lineStart
        val text = document.line(line)
        return when (command) {
            Command.FORWARD_CHAR -> PointMotion((point + 1).coerceAtMost(max), null)
            Command.BACKWARD_CHAR -> PointMotion((point - 1).coerceAtLeast(min), null)
            Command.BEGINNING_OF_LINE -> PointMotion(lineStart.coerceIn(min, max), null)
            Command.END_OF_LINE ->
                PointMotion((lineStart + text.length).coerceIn(min, max), null)
            Command.NEXT_LINE -> vertical(document, point, line, column, 1, goalColumn, min, max)
            Command.PREVIOUS_LINE -> vertical(document, point, line, column, -1, goalColumn, min, max)
            Command.SCROLL_UP ->
                vertical(document, point, line, column, maxOf(1, pageLines), goalColumn, min, max)
            Command.SCROLL_DOWN ->
                vertical(document, point, line, column, -maxOf(1, pageLines), goalColumn, min, max)
            Command.FORWARD_WORD -> word(document, line, column, forward = true, min, max)
            Command.BACKWARD_WORD -> word(document, line, column, forward = false, min, max)
            Command.BEGINNING_OF_BUFFER -> PointMotion(min, null)
            Command.END_OF_BUFFER -> PointMotion(max, null)
        }
    }

    /**
     * Vertical/page move by [delta] logical lines keeping the goal column.
     * Clamped at the buffer edges: Emacs goes to the end/start of the edge
     * line; a point past the final `\n` stays (next-line at point-max).
     */
    private fun vertical(
        document: MotionDocument,
        point: Int,
        line: Int,
        column: Int,
        delta: Int,
        goalColumn: Int?,
        min: Int,
        max: Int,
    ): PointMotion {
        val goal = goalColumn ?: column
        val target = (line + delta).coerceIn(0, document.lineCount - 1)
        val targetStart = document.lineStartOffset(target)
        val targetLength = document.line(target).length
        val targetOffset = when {
            target != line -> targetStart + minOf(goal, targetLength)
            delta > 0 -> maxOf(point, targetStart + targetLength)
            else -> targetStart
        }
        return PointMotion(targetOffset.coerceIn(min, max), goal)
    }

    /**
     * Word move crossing line separators (a newline is a non-word char, as in
     * Emacs). No word left in the buffer → the buffer edge.
     */
    private fun word(
        document: MotionDocument,
        line: Int,
        column: Int,
        forward: Boolean,
        min: Int,
        max: Int,
    ): PointMotion {
        if (forward) {
            var current = line
            var col = column
            while (current < document.lineCount) {
                val end = wordEndForward(document.line(current), col)
                if (end != null) {
                    return PointMotion(
                        (document.lineStartOffset(current) + end).coerceIn(min, max),
                        null,
                    )
                }
                current++
                col = 0
            }
            return PointMotion(max, null)
        }
        var current = line
        var col = column
        while (current >= 0) {
            val start = wordStartBackward(document.line(current), col)
            if (start != null) {
                return PointMotion(
                    (document.lineStartOffset(current) + start).coerceIn(min, max),
                    null,
                )
            }
            current--
            if (current >= 0) col = document.line(current).length
        }
        return PointMotion(min, null)
    }

    /** End of the word at/after [offset], or `null` when no word is left. */
    private fun wordEndForward(text: String, offset: Int): Int? {
        var index = offset.coerceIn(0, text.length)
        while (index < text.length && !text[index].isLetterOrDigit()) index++
        if (index >= text.length) return null
        while (index < text.length && text[index].isLetterOrDigit()) index++
        return index
    }

    /** Start of the word before [offset], or `null` when no word is left. */
    private fun wordStartBackward(text: String, offset: Int): Int? {
        var index = offset.coerceIn(0, text.length)
        while (index > 0 && !text[index - 1].isLetterOrDigit()) index--
        if (index == 0) return null
        while (index > 0 && text[index - 1].isLetterOrDigit()) index--
        return index
    }
}
