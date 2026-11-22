package com.example.andromacs.core.editor

/**
 * The headline the editor cursor sits in (S-038 FR-E3, ред. M53, T-235).
 *
 * M-x heading commands of the editor (`org-todo`, `org-schedule`,
 * `org-deadline`) apply to the headline **under the cursor**: the scan starts
 * at the cursor line and walks up to the first `^\*+ ` line. The cursor may
 * sit on the headline itself, on its planning line or anywhere in its body —
 * all resolve to that headline. A cursor before the first headline of the
 * document resolves to `null` (the caller shows `editor_mx_no_headline` and
 * does not touch the buffer).
 *
 * Works on the **whole** [EditorBuffer], never on the visible window (S-029):
 * the caller maps the window-local cursor to a document line first. Line
 * content of the buffer carries no separators, so CRLF documents and a BOM
 * (kept apart from the lines) need no special handling here.
 *
 * Known v1 limitation (FR-E3): a `* ` line inside a src block is taken for a
 * headline — revisited on real complaints, not before.
 */
object HeadingAtCursor {

    /** Org headline: one or more stars followed by a space (`^\*+ `). */
    private val HEADLINE = Regex("""^\*+ """)

    /**
     * Line index of the headline at or above [cursorLine], `null` when there
     * is none. [cursorLine] is clamped into the buffer (an out-of-range cursor
     * resolves against the nearest edge line); an empty buffer yields `null`.
     */
    fun find(buffer: EditorBuffer, cursorLine: Int): Int? {
        if (buffer.lineCount == 0) return null
        val start = cursorLine.coerceIn(0, buffer.lineCount - 1)
        for (line in start downTo 0) {
            if (HEADLINE.containsMatchIn(buffer[line])) return line
        }
        return null
    }
}
