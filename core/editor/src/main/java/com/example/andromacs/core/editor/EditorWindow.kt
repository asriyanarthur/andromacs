package com.example.andromacs.core.editor

/**
 * A half-open range of lines `[startLine, endExclusive)` in [EditorBuffer]
 * coordinates (S-017 FR-3/FR-4, T-102).
 *
 * A window is a **view** over a buffer, not a copy: the buffer stays the single
 * source of truth. [EditorBuffer.windowText] reads the range (O(window) since
 * T-156) and [EditorBuffer.replaceWindow] writes it back while leaving every
 * byte outside the range untouched (FR-5). The additive
 * [EditorBuffer.replaceWindowEditPreservingEndings] additionally keeps the
 * original separators of unchanged lines inside the range (S-029/ADR-0020).
 */
data class EditorWindow(
    val startLine: Int,
    val endExclusive: Int,
) {
    init {
        require(startLine >= 0) { "startLine must be >= 0: $startLine" }
        require(endExclusive >= startLine) {
            "endExclusive ($endExclusive) must be >= startLine ($startLine)"
        }
    }
}

/**
 * Result of [EditorBuffer.replaceWindowEdit] (T-103 fix): the edited buffer and
 * the window that now covers exactly the text the user typed.
 *
 * The text of a widget can grow/shrink (lines added or removed); the caller
 * must replace its window with [window], otherwise [EditorBuffer.windowText]
 * would return only a prefix of the typed text and the next edit would drop
 * the rest of it.
 *
 * @property buffer the new document (bytes outside the old window untouched)
 * @property window the range that now holds [text] (same [EditorWindow.startLine])
 */
data class WindowEdit(
    val buffer: EditorBuffer,
    val window: EditorWindow,
)
