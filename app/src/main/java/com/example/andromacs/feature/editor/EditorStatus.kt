package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import kotlin.math.roundToInt

/**
 * Emacs-style projection of the editor buffer for the single status line
 * (S-059 §7, T-317).
 *
 * Kept pure and Android-free so the numbers are covered by JVM tests: the
 * composable only formats the values the owner asked for — the mode-line
 * flags token («-UUU:----F1»), the buffer name and the buffer percentage.
 */
internal object EditorStatus {

    /** Emacs `mode-line-format` token; the first char becomes `*` when modified. */
    const val FLAGS: String = "-UUU:----F1"

    /** Flags token of the buffer: `*` — есть несохранённые правки, `-` — нет. */
    fun flags(dirty: Boolean): String =
        if (dirty) "*" + FLAGS.substring(1) else FLAGS

    /**
     * Percentage of the buffer above [line] (Emacs `%p`), zero-based line
     * indexes of the accessible region.
     *
     * [accessibleLines] is the line count Emacs would consider accessible —
     * the narrowed range when narrowed, the whole document otherwise (the
     * windowed editor of S-029 still reports the whole buffer, like a mode
     * line does). A single-line buffer always reports `100`; the last line is
     * «Bot».
     */
    fun percent(line: Int, accessibleLines: Int): Int {
        if (accessibleLines <= 1) return 100
        val clamped = line.coerceIn(0, accessibleLines - 1)
        return (clamped * 100.0 / (accessibleLines - 1)).roundToInt().coerceIn(0, 100)
    }

    /**
     * Document line (zero-based) containing the absolute LF [offset] of
     * [buffer] — used when a selection request moves the cursor without a
     * field event (load, undo/redo, M-x jump).
     */
    fun lineOfOffset(buffer: EditorBuffer, offset: Int): Int {
        var remaining = offset.coerceAtLeast(0)
        for (index in 0 until buffer.lineCount) {
            val length = buffer[index].length
            if (remaining <= length) return index
            remaining -= length + 1
        }
        return maxOf(0, buffer.lineCount - 1)
    }
}
