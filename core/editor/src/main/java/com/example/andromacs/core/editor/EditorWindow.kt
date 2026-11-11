package com.example.andromacs.core.editor

/**
 * A half-open range of lines `[startLine, endExclusive)` in [EditorBuffer]
 * coordinates (S-017 FR-3/FR-4, T-102).
 *
 * A window is a **view** over a buffer, not a copy: the buffer stays the single
 * source of truth. [EditorBuffer.windowText] reads the range and
 * [EditorBuffer.replaceWindow] writes it back while leaving every byte outside
 * the range untouched (FR-5).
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
