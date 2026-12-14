package com.example.andromacs.core.editor

/**
 * Read-only view of the document that [EditWindowController] needs (T-157).
 *
 * The controller deliberately does not depend on [EditorBuffer] or on the
 * window-editing API: it only knows the number of lines, whether the document
 * ends with a newline, and the per-line character/UTF-8 byte lengths. This keeps
 * it a pure JVM class and lets the caller (T-158/T-159) adapt any source of
 * truth — the buffer or a test double.
 *
 * Character lengths are used for absolute↔local offset mapping over the
 * LF-normalized editor text (`EditorBuffer.editableText` semantics: one `\n`
 * between lines); byte lengths are used only for the hard window byte cap.
 */
interface WindowDocument {
    val lineCount: Int

    /** `true` when the LF editor text ends with a final `\n` (T-157 mapping). */
    val endsWithNewline: Boolean

    /** Length of `line` in UTF-16 chars (Kotlin [String.length]), no separator. */
    fun lineCharLength(line: Int): Int

    /** Length of `line` in UTF-8 bytes, no separator (byte cap accounting). */
    fun lineByteLength(line: Int): Int

    /**
     * Absolute LF offset of the first char of [line] (clamped to the document);
     * [lineCount] is just past the last char. The default walks the lines up to
     * it; a document that keeps a prefix or an index answers at once. The window
     * policy asks a handful of times per command and must never need a lookup
     * per line of the document (T-393). A document without lines has the one
     * offset `0`, whatever its final newline says.
     */
    fun lineStartOffset(line: Int): Int {
        if (lineCount == 0) return 0
        var offset = 0
        for (index in 0 until line.coerceIn(0, lineCount)) offset += lineCharLength(index) + 1
        return if (line < lineCount) offset else (offset - 1).coerceAtLeast(0) + if (endsWithNewline) 1 else 0
    }
}

/**
 * Sizing policy of the edit window (S-029 FR-2, ADR-0020 §1).
 *
 * Defaults follow ADR-0020: target `max(4 × [visibleLines], [minLines])` lines
 * and a hard [maxWindowBytes] cap. Every constant is a constructor parameter so
 * the final gate (T-161) can recalibrate without touching the logic.
 *
 * @property visibleLines viewport height in lines (caller supplies the real one)
 * @property minLines lower bound of the target window size (400 in ADR-0020)
 * @property marginLines look-ahead lines kept beyond the viewport before the
 *   window has to move; defaults to one viewport
 * @property chunkLines granularity of a window shift: the window advances in
 *   multiples of this value instead of a few lines at a time
 * @property maxWindowBytes hard cap of the LF text held by the window
 */
data class EditWindowPolicy(
    val visibleLines: Int = 40,
    val minLines: Int = 400,
    val marginLines: Int = visibleLines,
    val chunkLines: Int = maxOf(visibleLines, minLines / 2),
    val maxWindowBytes: Int = 64 * 1024,
) {
    init {
        require(visibleLines > 0) { "visibleLines must be > 0: $visibleLines" }
        require(minLines > 0) { "minLines must be > 0: $minLines" }
        require(marginLines >= 0) { "marginLines must be >= 0: $marginLines" }
        require(chunkLines > 0) { "chunkLines must be > 0: $chunkLines" }
        require(maxWindowBytes > 0) { "maxWindowBytes must be > 0: $maxWindowBytes" }
    }

    /** Target window size in lines (`max(4 × visible, min)` — ADR-0020 §1). */
    val targetLines: Int get() = maxOf(4 * visibleLines, minLines)
}

/**
 * Pure-JVM policy of the editor window `[startLine, endExclusive)` (T-157).
 *
 * The controller owns two related ranges over the document:
 * - [window] — the lines whose text the text field actually holds (bounded by
 *   [EditWindowPolicy.targetLines] and [EditWindowPolicy.maxWindowBytes]);
 * - [visibleRange] — the viewport, always contained in [window].
 *
 * Callers drive it with [ensureVisible] (cursor/selection moved),
 * [onScroll] (viewport moved) and [onDocumentChanged] (an edit changed the
 * number of lines). The window only moves when the viewport (plus
 * [EditWindowPolicy.marginLines]) leaves it, and then in
 * [EditWindowPolicy.chunkLines] steps. Narrowing (S-017) is expressed with
 * [setOuterBounds]: the window and viewport are always a subset of the outer
 * range.
 *
 * The controller is deterministic: the same document, policy and sequence of
 * calls produce the same windows. It performs no I/O, has no Android
 * dependencies and never mutates the document.
 *
 * @param document read-only document view (line count + line lengths)
 * @param policy sizing/clamping constants
 * @param initialStartLine optional line to center the initial window on
 *   (`initialStartLine` navigation, S-012 FR-9)
 * @param outerBounds optional narrowing window the edit window must stay inside
 */
class EditWindowController(
    private val document: WindowDocument,
    val policy: EditWindowPolicy = EditWindowPolicy(),
    initialStartLine: Int? = null,
    outerBounds: EditorWindow? = null,
) {

    /** Number of lines the controller currently assumes (see [onDocumentChanged]). */
    var lineCount: Int = document.lineCount
        private set

    private var outer: EditorWindow? = outerBounds

    /** Top line of the viewport. */
    var visibleStartLine: Int = 0
        private set

    /** Lines of the document currently held by the text field. */
    var window: EditorWindow = EditorWindow(0, 0)
        private set

    init {
        val start = if (initialStartLine == null) {
            boundsStart()
        } else {
            val target = clamp(initialStartLine, 0, maxOf(0, lineCount - 1))
            clamp(target - policy.visibleLines / 2, boundsStart(), maxVisibleStart())
        }
        visibleStartLine = start
        window = buildInitialWindow()
    }

    // --- public state ------------------------------------------------------

    /** Viewport `[top, top + visibleLines)`, clamped to the bounds/document. */
    val visibleRange: EditorWindow
        get() {
            val start = boundsStart()
            val end = boundsEnd()
            if (end <= start) return EditorWindow(start, start)
            val top = clamp(visibleStartLine, start, maxVisibleStart())
            return EditorWindow(top, minOf(top + policy.visibleLines, end))
        }

    /** Size of the LF text of [window] in UTF-8 bytes (metrics, T-160). */
    val windowBytes: Int
        get() = windowByteSize(window.startLine, window.endExclusive)

    /** Length of the LF text of [window] in chars. */
    val windowLength: Int
        get() = lineStartOffset(window.endExclusive) - lineStartOffset(window.startLine)

    // --- commands ----------------------------------------------------------

    /**
     * Makes [range] visible (cursor, selection or a search hit) and rebases the
     * window if needed.
     *
     * An empty range `[line, line)` is treated as "cursor on [line]". The range
     * is clamped to the narrowing bounds and the document; the viewport is
     * scrolled so the range is centered when it is outside the current viewport.
     */
    fun ensureVisible(range: EditorWindow) {
        val start = boundsStart()
        val end = boundsEnd()
        if (end <= start) {
            visibleStartLine = start
            window = EditorWindow(start, start)
            return
        }
        val rangeStart = clamp(range.startLine, start, end)
        var rangeEnd = clamp(range.endExclusive, rangeStart, end)
        if (rangeEnd == rangeStart && rangeStart < end) {
            rangeEnd = rangeStart + 1
        }
        val visible = visibleRange
        if (rangeStart < visible.startLine || rangeEnd > visible.endExclusive) {
            val rangeLength = rangeEnd - rangeStart
            visibleStartLine = clamp(
                rangeStart - (policy.visibleLines - rangeLength) / 2,
                start,
                maxVisibleStart(),
            )
        }
        window = ensureWindow(visibleRange)
    }

    /** Moves the viewport by [deltaLines] (`> 0` down) and rebases the window. */
    fun onScroll(deltaLines: Int) {
        val start = boundsStart()
        val end = boundsEnd()
        if (end <= start) {
            visibleStartLine = start
            window = EditorWindow(start, start)
            return
        }
        visibleStartLine = clamp(
            visibleStartLine + deltaLines,
            start,
            maxVisibleStart(),
        )
        window = ensureWindow(visibleRange)
    }

    /**
     * Reacts to an edit that changed the number of document lines.
     *
     * The caller must pass the old/new line counts and must have updated
     * [document] to the new content **before** the call (the controller reads
     * line lengths lazily). The viewport and window are clamped to the new
     * document and, if the window no longer covers the viewport, rebased.
     */
    fun onDocumentChanged(oldLineCount: Int, newLineCount: Int) {
        require(oldLineCount == lineCount) {
            "oldLineCount ($oldLineCount) does not match the current lineCount ($lineCount)"
        }
        require(newLineCount >= 0) { "newLineCount must be >= 0: $newLineCount" }
        require(newLineCount == document.lineCount) {
            "document.lines must already reflect the edit: " +
                "newLineCount=$newLineCount, document=${document.lineCount}"
        }
        lineCount = newLineCount

        val start = boundsStart()
        val end = boundsEnd()
        if (end <= start) {
            visibleStartLine = start
            window = EditorWindow(start, start)
            return
        }
        visibleStartLine = clamp(visibleStartLine, start, maxVisibleStart())
        val available = end - start
        val size = minOf(maxOf(window.endExclusive - window.startLine, 1), available)
        val windowStart = clamp(window.startLine, start, end - size)
        window = EditorWindow(windowStart, windowStart + size)
        window = ensureWindow(visibleRange)
    }

    /**
     * Adopts [newWindow] as the lines currently held by the text field (T-159).
     *
     * A window edit keeps the field text exactly equal to the range the user
     * typed ([EditorBuffer.replaceWindowEditPreservingEndings] returns that
     * range via [WindowEdit.window]): when a keystroke adds/removes a line the
     * range grows/shrinks by one, while [onDocumentChanged] keeps the previous
     * window size. Without adopting the exact range the last typed line would
     * fall outside [window] and disappear from the field.
     *
     * The window is clamped to the narrowing bounds and the document; the
     * viewport is kept inside it. Unlike the policy-driven calls this method
     * never expands a deliberately adopted (possibly tighter) window, so the
     * field text stays byte-identical to what the user typed.
     */
    fun setWindow(newWindow: EditorWindow) {
        val start = boundsStart()
        val end = boundsEnd()
        if (end <= start) {
            visibleStartLine = start
            window = EditorWindow(start, start)
            return
        }
        // Intersect the requested range with the narrowing bounds: the start is
        // kept when it is inside and the end shrinks/grows to the bounds.
        val windowStart = clamp(newWindow.startLine, start, end)
        val adopted = EditorWindow(windowStart, clamp(newWindow.endExclusive, windowStart, end))
        window = adopted
        val maxStart = maxOf(adopted.startLine, adopted.endExclusive - policy.visibleLines)
        visibleStartLine = clamp(visibleStartLine, adopted.startLine, maxStart)
    }

    /**
     * Sets (or clears with `null`) the narrowing window: [window] and
     * [visibleRange] never leave `[bounds.startLine, bounds.endExclusive)`.
     */
    fun setOuterBounds(bounds: EditorWindow?) {
        outer = bounds
        val start = boundsStart()
        val end = boundsEnd()
        if (end <= start) {
            visibleStartLine = start
            window = EditorWindow(start, start)
            return
        }
        visibleStartLine = clamp(visibleStartLine, start, maxVisibleStart())
        val available = end - start
        val size = minOf(maxOf(window.endExclusive - window.startLine, 1), available)
        val windowStart = clamp(window.startLine, start, end - size)
        window = EditorWindow(windowStart, windowStart + size)
        window = ensureWindow(visibleRange)
    }

    // --- absolute <-> local mapping ---------------------------------------

    /** Local (window) line of [absoluteLine], or `null` when outside [window]. */
    fun toLocalLine(absoluteLine: Int): Int? {
        if (absoluteLine < window.startLine || absoluteLine >= window.endExclusive) return null
        return absoluteLine - window.startLine
    }

    /** Absolute line of local [localLine], or `null` when outside [window]. */
    fun toAbsoluteLine(localLine: Int): Int? {
        if (localLine < 0 || localLine >= window.endExclusive - window.startLine) return null
        return window.startLine + localLine
    }

    /**
     * Local offset in the LF window text of an absolute offset in the LF
     * document text, or `null` when the offset is outside [window].
     *
     * The window text starts at the first char of [window]'s first line and
     * ends at the first char of its end line (i.e. includes the separator after
     * the last window line when it exists), matching
     * [EditorBuffer.windowText] for LF documents. Both ends are inclusive
     * offsets, so the offset at `windowLength` is the end boundary.
     */
    fun toLocalOffset(absoluteOffset: Int): Int? {
        val windowStart = lineStartOffset(window.startLine)
        val windowEnd = lineStartOffset(window.endExclusive)
        if (absoluteOffset < windowStart || absoluteOffset > windowEnd) return null
        return absoluteOffset - windowStart
    }

    /** Absolute LF offset of local [localOffset], or `null` when out of range. */
    fun toAbsoluteOffset(localOffset: Int): Int? {
        if (localOffset < 0) return null
        val windowStart = lineStartOffset(window.startLine)
        val windowEnd = lineStartOffset(window.endExclusive)
        if (localOffset > windowEnd - windowStart) return null
        return windowStart + localOffset
    }

    // --- window policy -----------------------------------------------------

    private fun buildInitialWindow(): EditorWindow {
        val start = boundsStart()
        val end = boundsEnd()
        if (end <= start) return EditorWindow(start, start)
        val available = end - start
        val visibleLength = minOf(policy.visibleLines, available)
        val size = maxOf(
            1,
            minOf(maxOf(policy.targetLines, visibleLength + 2 * policy.marginLines), available),
        )
        val desiredStart = visibleStartLine - (size - visibleLength) / 2
        val windowStart = clamp(desiredStart, start, end - size)
        return applyByteCap(
            EditorWindow(windowStart, windowStart + size),
            visibleStartLine,
            visibleStartLine + visibleLength,
        )
    }

    /**
     * Returns the window that covers [visible] plus margin, moving the current
     * window in [EditWindowPolicy.chunkLines] steps or recentering it when the
     * viewport jumped far away.
     */
    private fun ensureWindow(visible: EditorWindow): EditorWindow {
        val start = boundsStart()
        val end = boundsEnd()
        if (end <= start) return EditorWindow(start, start)

        val visibleStart = visible.startLine
        val visibleEnd = visible.endExclusive
        val requiredStart = maxOf(start, visibleStart - policy.marginLines)
        val requiredEnd = minOf(end, visibleEnd + policy.marginLines)

        val current = window
        val currentValid = current.startLine in start..end &&
            current.endExclusive in current.startLine..end
        if (currentValid && current.startLine <= requiredStart &&
            current.endExclusive >= requiredEnd
        ) {
            return current
        }

        val available = end - start
        val size = maxOf(
            1,
            minOf(available, maxOf(policy.targetLines, requiredEnd - requiredStart)),
        )
        val recenter = clamp(
            visibleStart - (size - (visibleEnd - visibleStart)) / 2,
            start,
            end - size,
        )

        var newStart: Int = when {
            !currentValid -> recenter

            // Viewport left the window on the top edge: move up by whole chunks.
            requiredStart < current.startLine && requiredEnd <= current.endExclusive -> {
                val need = current.startLine - requiredStart
                current.startLine - chunkCount(need) * policy.chunkLines
            }

            // Viewport left the window on the bottom edge: move down by chunks.
            requiredEnd > current.endExclusive && requiredStart >= current.startLine -> {
                val overflow = requiredEnd - current.endExclusive
                current.startLine + chunkCount(overflow) * policy.chunkLines
            }

            // Viewport jumped past both edges: recenter.
            else -> recenter
        }
        newStart = clamp(newStart, start, end - size)
        if (newStart > requiredStart || newStart + size < requiredEnd) {
            newStart = recenter
        }
        return applyByteCap(EditorWindow(newStart, newStart + size), visibleStart, visibleEnd)
    }

    /**
     * Trims the window to [EditWindowPolicy.maxWindowBytes].
     *
     * Lines are dropped from the end first, then from the start; the visible
     * range `[keepStart, keepEnd)` is never dropped, so a single pathological
     * line larger than the cap still results in a valid window (S-029 §8).
     */
    private fun applyByteCap(candidate: EditorWindow, keepStart: Int, keepEnd: Int): EditorWindow {
        var start = candidate.startLine
        var end = candidate.endExclusive
        if (end <= start) return candidate
        while (end > keepEnd && end - start > 1 &&
            byteSize(start, end) > policy.maxWindowBytes
        ) {
            end--
        }
        while (start < keepStart && end - start > 1 &&
            byteSize(start, end) > policy.maxWindowBytes
        ) {
            start++
        }
        return EditorWindow(start, end)
    }

    private fun windowByteSize(startLine: Int, endExclusive: Int): Int =
        byteSize(startLine, endExclusive)

    private fun byteSize(startLine: Int, endExclusive: Int): Int {
        if (endExclusive <= startLine) return 0
        var bytes = 0
        for (line in startLine until endExclusive) {
            bytes += document.lineByteLength(line)
        }
        // The LF window text carries a separator after every line except the
        // last one of a document that has no final newline.
        val separators = if (endExclusive < lineCount || document.endsWithNewline) {
            endExclusive - startLine
        } else {
            endExclusive - startLine - 1
        }
        return bytes + separators
    }

    private fun chunkCount(lines: Int): Int =
        (lines + policy.chunkLines - 1) / policy.chunkLines

    // --- document offsets --------------------------------------------------

    /**
     * Absolute LF offset of the first char of [line] (clamped to the document).
     * Asked of the document itself (T-393): before, the controller rebuilt a
     * prefix of every line after each edit of the buffer.
     */
    private fun lineStartOffset(line: Int): Int = document.lineStartOffset(line)

    // --- bounds ------------------------------------------------------------

    private fun boundsStart(): Int {
        val bounds = outer ?: return 0
        return minOf(maxOf(0, bounds.startLine), lineCount)
    }

    private fun boundsEnd(): Int {
        val bounds = outer ?: return lineCount
        return maxOf(boundsStart(), minOf(maxOf(0, bounds.endExclusive), lineCount))
    }

    private fun maxVisibleStart(): Int =
        maxOf(boundsStart(), boundsEnd() - policy.visibleLines)

    private fun clamp(value: Int, min: Int, max: Int): Int = when {
        value < min -> min
        value > max -> max
        else -> value
    }
}
