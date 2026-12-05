package com.example.andromacs.feature.agenda

/**
 * The three stops of Emacs `recenter-top-bottom` (S-057, T-308/T-309):
 * each `C-l` moves the current line to the next stop and wraps around.
 *
 * Shared by the agenda (a row inside a `LazyColumn`) and the editor (a
 * visual line inside the text field), so both surfaces cannot drift apart.
 */
enum class RecenterPosition {
    CENTER,
    TOP,
    BOTTOM,
    ;

    /** The stop after this one: center → top → bottom → center. */
    fun next(): RecenterPosition = when (this) {
        CENTER -> TOP
        TOP -> BOTTOM
        BOTTOM -> CENTER
    }
}

/**
 * Pure `recenter-top-bottom` geometry (S-057 FR-2/FR-4).
 *
 * Emacs puts the current line at one of three places inside the window; the
 * only difference between the surfaces is the coordinate space (agenda rows
 * and editor pixels). [lineTopInViewport] answers the common part — "how far
 * from the viewport top should the line start?" — and each caller turns it
 * into its own scroll offset and clamps at its own bounds.
 */
object Recenter {

    /**
     * Distance in pixels from the viewport top to the top edge of a line that
     * is [lineSize] pixels high when the viewport is [viewportSize] pixels
     * high.
     *
     * - `TOP` — the line starts at the top edge (0);
     * - `CENTER` — the line's middle sits on the viewport's middle;
     * - `BOTTOM` — the line ends at the bottom edge.
     *
     * Callers convert this to a scroll offset by subtracting it from the
     * line's position in the content and clamping, so a line that cannot reach
     * a stop simply stays at the nearest edge.
     */
    fun lineTopInViewport(
        position: RecenterPosition,
        lineSize: Int,
        viewportSize: Int,
    ): Int {
        if (viewportSize <= 0) return 0
        return when (position) {
            RecenterPosition.TOP -> 0
            RecenterPosition.CENTER -> viewportSize / 2 - lineSize / 2
            RecenterPosition.BOTTOM -> viewportSize - lineSize
        }
    }

    /**
     * Scroll offset in pixels for an editor line occupying `lineTop..lineBottom`
     * when the viewport is [viewportHeight] pixels high (S-057 FR-2): the line
     * is placed at the requested stop and the result is clamped to
     * `0..maxScroll`, so the start/end of the document never overscrolls.
     */
    fun editorScrollOffset(
        position: RecenterPosition,
        lineTop: Int,
        lineBottom: Int,
        viewportHeight: Int,
        maxScroll: Int,
    ): Int {
        if (viewportHeight <= 0) return 0
        val lineSize = (lineBottom - lineTop).coerceAtLeast(0)
        val target = lineTop - lineTopInViewport(position, lineSize, viewportHeight)
        return target.coerceIn(0, maxScroll.coerceAtLeast(0))
    }
}
