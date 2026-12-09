package com.example.andromacs.core.editor

/**
 * Immutable text of a list surface (S-061 FR-1, T-351): the canonical lines of
 * a buffer (agenda rows, outline rows, occur snapshot, clocktable table,
 * search results, version text) with a character-offset coordinate system.
 *
 * Offsets are UTF-16 code units, like Compose text indices. Lines are joined
 * with a single `\n`; the separator belongs to the end of the preceding line
 * (offset `start(row) + lineLength(row)` is the `\n` position, the next line
 * starts one further). The last line has no trailing separator.
 *
 * Point/mark live outside this model (in the surface's UiState) as offsets;
 * the buffer only maps coordinates and extracts text. Pure JVM: no Android
 * types, no dependencies.
 */
class ListBuffer(val lines: List<String>) : MotionDocument {

    /**
     * The whole buffer text, lines joined with `\n`. Lazy (T-352): a list
     * surface rebuilds the buffer on every data/folding change, and the joined
     * text is only needed for a region copy (`M-w`) — not for the coordinate
     * lookups the keystroke path runs. The outline can hold 400k lines; joining
     * them eagerly on each fold would tax `outline.load` (S-061 NFR-1).
     */
    val text: String by lazy { lines.joinToString("\n") }

    /** Length in UTF-16 code units (arithmetic — does not force [text]). */
    val length: Int get() = if (lines.isEmpty()) 0 else starts[lines.size - 1] + lines[lines.size - 1].length

    override val lineCount: Int get() = lines.size

    /** A list buffer never carries a trailing separator (S-061 FR-1). */
    override val endsWithNewline: Boolean = false

    /** Offset of the first character of each line. */
    private val starts: IntArray = IntArray(lines.size).also { acc ->
        var at = 0
        for (i in lines.indices) {
            acc[i] = at
            at += lines[i].length + 1
        }
    }

    // --- MotionDocument (T-352): reuse the pure Emacs motions of S-047 -------

    override fun line(index: Int): String = lines[index]

    override fun lineStartOffset(index: Int): Int = when {
        index <= 0 -> 0
        index >= lineCount -> length
        else -> starts[index]
    }

    override fun lineOfOffset(offset: Int): Int = rowOf(offset)

    override fun documentLength(): Int = length

    /** A coordinate inside the buffer. */
    data class Position(val row: Int, val col: Int)

    fun lineLength(row: Int): Int =
        if (lines.isEmpty()) 0 else lines[row.coerceIn(0, lineCount - 1)].length

    /** Clamps an offset into `[0, length]`. */
    fun clamp(offset: Int): Int = offset.coerceIn(0, length)

    /** Offset of `(row, col)`; both coordinates are clamped to the buffer. */
    fun offsetOf(row: Int, col: Int): Int {
        if (lineCount == 0) return 0
        val r = row.coerceIn(0, lineCount - 1)
        return starts[r] + col.coerceIn(0, lines[r].length)
    }

    /** Coordinate of an offset (clamped); the `\n` position maps to line end. */
    fun positionOf(offset: Int): Position {
        if (lineCount == 0) return Position(0, 0)
        val o = clamp(offset)
        var lo = 0
        var hi = lineCount - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (starts[mid] <= o) lo = mid else hi = mid - 1
        }
        return Position(lo, o - starts[lo])
    }

    /** Row containing the offset (clamped). */
    fun rowOf(offset: Int): Int = positionOf(offset).row

    /** Text of `[from, to)`; bounds are clamped and ordered. */
    fun text(from: Int, to: Int): String {
        val a = clamp(minOf(from, to))
        val b = clamp(maxOf(from, to))
        return text.substring(a, b)
    }
}
