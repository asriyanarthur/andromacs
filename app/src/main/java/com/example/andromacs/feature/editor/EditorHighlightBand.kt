package com.example.andromacs.feature.editor

import androidx.compose.runtime.State
import androidx.compose.ui.text.TextLayoutResult
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.parser.OrgFaceScanner
import com.example.andromacs.core.parser.OrgFaceSpan
import com.example.andromacs.core.parser.TodoKeywordSet
import kotlin.math.abs

/**
 * The lines of the field text that carry face spans (T-395, circle 2).
 *
 * The field of the windowed editor draws every line of its window on every
 * frame, styled or not, and a styled line costs several plain ones. So only
 * a band of lines is styled: the lines the viewport shows plus
 * [MARGIN_LINES] on both sides.
 *
 * A change of the band is a new transformation and a new layout of the whole
 * window. So the band follows the viewport with hysteresis
 * ([HighlightBandState]): it is kept while the viewport stays well inside
 * it. Neither a keystroke nor a scroll of up to [MARGIN_LINES] −
 * [KEEP_LINES] lines rebuilds it, and a fling rebuilds it every 45 lines or
 * so, not on every frame.
 *
 * The viewport is measured in the lines of the text layout — a wrapped line
 * is several of them — and the band is named in the lines of the text, the
 * ones the scanner knows: the layout says which characters the viewport
 * shows, and the band is the lines holding them. Lines, not characters, so
 * that a keystroke inside the band leaves it as it is.
 *
 * Pure logic, tested on the JVM; the screen supplies the text of the field,
 * its scroll and the layout, and the text is read through [CharSequence]:
 * nothing here copies the window.
 */
internal object EditorHighlightBand {

    /** Lines styled on each side of the viewport (about one screen of a phone). */
    const val MARGIN_LINES: Int = 60

    /**
     * How close (in lines) the viewport may come to an edge of the band
     * before the band is rebuilt around it. It absorbs what the estimates
     * of a single frame may be off by: a line break that comes and goes, a
     * wrapped line.
     */
    const val KEEP_LINES: Int = 15

    /** Lines a viewport shows while no layout exists yet. */
    const val ASSUMED_VISIBLE_LINES: Int = 45

    /**
     * The characters of the lines [lines] of a layout: from the start of the
     * first to the end of the last — half-open, `[first, last + 1)`.
     * [lineStart] answers for a line of the layout; [lineEnd] for the end of
     * its visible characters, without its line break.
     */
    fun characters(lines: IntRange, lineStart: (Int) -> Int, lineEnd: (Int) -> Int): IntRange {
        if (lines.isEmpty()) return IntRange.EMPTY
        val first = lineStart(lines.first)
        val last = lineEnd(lines.last)
        return if (last <= first) IntRange.EMPTY else first until last
    }

    /**
     * The lines of [text] — separated by line breaks — that hold the
     * characters `[start, end)`. A line that starts before [start] and
     * continues after it (the second visual line of a wrapped line of the
     * layout begins in the middle of it) is included; so is a line that ends
     * with the line break the range ends on. An empty range of characters is
     * no line. One pass over the text, and only up to [end].
     */
    fun logicalLines(text: CharSequence, start: Int, end: Int): IntRange {
        val length = text.length
        val from = start.coerceIn(0, length)
        val to = end.coerceIn(from, length)
        if (to <= from) return IntRange.EMPTY
        var breaks = 0
        var first = 0
        for (index in 0 until to) {
            if (index == from) first = breaks
            if (text[index] == '\n') breaks++
        }
        // The character the range ends on belongs to the line it ends.
        val last = if (text[to - 1] == '\n') breaks - 1 else breaks
        return first..last
    }

    /** How many lines the [text] has: its line breaks plus one. */
    fun lineCount(text: CharSequence): Int = lineBreaks(text, 0, text.length) + 1

    /**
     * The lines whose box meets the viewport `[scrollPx, scrollPx + viewportPx)`.
     * [top] and [bottom] are the pixel edges of a line, non-decreasing in the
     * line number (a wrapped line is taller, never out of order). A viewport
     * past the end of the text shows its last line.
     */
    fun visibleLines(
        lineCount: Int,
        scrollPx: Int,
        viewportPx: Int,
        top: (Int) -> Float,
        bottom: (Int) -> Float,
    ): IntRange {
        if (lineCount <= 0) return IntRange.EMPTY
        val viewTop = scrollPx.toFloat()
        val viewBottom = viewTop + viewportPx.coerceAtLeast(1)
        var first = -1
        var last = -1
        for (line in 0 until lineCount) {
            if (bottom(line) > viewTop && top(line) < viewBottom) {
                if (first < 0) first = line
                last = line
            } else if (first >= 0) {
                break
            }
        }
        return if (first < 0) (lineCount - 1)..(lineCount - 1) else first..last
    }

    /**
     * The first line a viewport scrolled by [scrollPx] shows, from the line
     * height alone: what is known before any layout. A wrapped line above the
     * viewport makes the true number smaller, never larger.
     */
    fun estimatedFirstLine(scrollPx: Int, lineHeightPx: Float): Int =
        if (lineHeightPx <= 0f) 0 else (scrollPx / lineHeightPx).toInt().coerceAtLeast(0)

    /**
     * The lines [visible] of [oldText] as lines of [newText]: the text changed
     * by one edit — the stretch between the common prefix and the common
     * suffix of the two texts. The answer is what the viewport shows after the
     * edit, or more: an edit inside the viewport keeps its first line and
     * moves its last one by the edit's difference in line breaks in either
     * direction (a deleted line pulls the next one into the viewport, an
     * inserted one pushes it out); an edit that meets the viewport's edge
     * starts at the first replaced line and ends at the last one, moved the
     * same way; an edit below the viewport leaves it, an edit above moves it.
     *
     * It is used for the single frame between a change of the text and the
     * layout of the new text; afterwards the layout gives the exact lines,
     * and the margin of the band covers the difference until then.
     *
     * Texts of equal length are taken as the same lines: replacing a line
     * break by a character without changing the length is not an edit an
     * editor makes. The answer may name lines the new text does not have.
     */
    fun throughEdit(visible: IntRange, oldText: CharSequence, newText: CharSequence): IntRange {
        if (visible.isEmpty() || oldText.length == newText.length) return visible
        val oldLength = oldText.length
        val newLength = newText.length
        val common = minOf(oldLength, newLength)
        var prefix = 0
        while (prefix < common && oldText[prefix] == newText[prefix]) prefix++
        var suffix = 0
        while (suffix < common - prefix && oldText[oldLength - 1 - suffix] == newText[newLength - 1 - suffix]) suffix++
        val oldEnd = oldLength - suffix
        val newEnd = newLength - suffix
        val firstReplaced = lineBreaks(oldText, 0, prefix)
        val lastReplaced = firstReplaced + lineBreaks(oldText, prefix, oldEnd)
        val delta = lineBreaks(newText, prefix, newEnd) - (lastReplaced - firstReplaced)
        return when {
            firstReplaced > visible.last -> visible
            lastReplaced < visible.first -> (visible.first + delta)..(visible.last + delta)
            else -> minOf(visible.first, firstReplaced)..(maxOf(visible.last, lastReplaced) + abs(delta))
        }
    }

    private fun lineBreaks(text: CharSequence, from: Int, to: Int): Int {
        var count = 0
        for (index in from until to) {
            if (text[index] == '\n') count++
        }
        return count
    }

    // ------------------------------------------------------------------
    // What the viewport shows: from the layout to the lines of the text
    // ------------------------------------------------------------------

    /**
     * What is read from the layout of the field. A `TextLayoutResult`
     * ([asFieldLayout]), or its stand-in in a JVM test.
     */
    interface FieldLayout {
        /** Lines of the layout: a wrapped line of the text is several. */
        val lineCount: Int

        /** The text that was laid out. */
        val text: CharSequence

        fun lineTop(line: Int): Float

        fun lineBottom(line: Int): Float

        /** Offset of the first character of the line. */
        fun lineStart(line: Int): Int

        /** End of the visible characters of the line, without its line break. */
        fun lineEnd(line: Int): Int
    }

    /**
     * What the viewport shows: the lines of the text, and how many the text
     * has. [assumed] is `true` while not even the line height is known — the
     * first frames of a screen: the count of the lines is a guess then.
     */
    data class Viewport(val lines: IntRange, val lineCount: Int, val assumed: Boolean = false)

    /**
     * The lines of the field [text] that the viewport
     * `[scrollPx, scrollPx + viewportPx)` shows.
     *
     * - With no layout of this window yet — none exists, or [layout] speaks
     *   for another window ([layoutOrigin] ≠ [windowOrigin]: the frame of a
     *   shift, S-029/T-162): from the scroll and [lineHeightPx] alone, every
     *   line one row high. A wrapped line above the viewport makes the true
     *   number smaller — the margin of the band covers that until the layout
     *   arrives.
     * - With a layout of [text]: exactly, through the characters the
     *   viewport shows.
     * - With a layout of an older text (the frame between an edit and the
     *   layout of the new text): the lines of the old text, moved by the
     *   edit ([throughEdit]).
     *
     * [lineCount] is the number of lines of the [text] ([lineCount]); the
     * caller keeps it per version of the text, so that a scroll frame does
     * not walk the whole window.
     */
    fun shown(
        text: CharSequence,
        scrollPx: Int,
        viewportPx: Int,
        lineHeightPx: Float,
        layout: FieldLayout?,
        layoutOrigin: Int,
        windowOrigin: Int,
        lineCount: Int,
    ): Viewport {
        // The layout speaks for the lines of the window the field shows now,
        // or for none.
        if (layout == null || layoutOrigin != windowOrigin) {
            val first = estimatedFirstLine(scrollPx, lineHeightPx)
            val known = lineHeightPx > 0f
            val rows = if (known) (viewportPx / lineHeightPx).toInt() else ASSUMED_VISIBLE_LINES
            return Viewport(first..(first + rows), lineCount, assumed = !known)
        }
        val visual = visibleLines(layout.lineCount, scrollPx, viewportPx, layout::lineTop, layout::lineBottom)
        val chars = characters(visual, layout::lineStart, layout::lineEnd)
        val laidOut = layout.text
        if (laidOut.length == text.length) {
            // The layout is of the text the field holds.
            return Viewport(logicalLines(text, chars.first, chars.last + 1), lineCount)
        }
        // The text changed since this layout: the lines of the old text, moved by the edit.
        val lines = throughEdit(logicalLines(laidOut, chars.first, chars.last + 1), laidOut, text)
        return Viewport(lines, lineCount)
    }

    /**
     * The band to style on this update of the screen.
     *
     * While the highlight is off nothing else is computed: the switch of the
     * on-device A/B changes the faces and nothing else (AC-7 of T-395) — no
     * walk over the window on a scroll frame, no recomposition of the screen
     * when the viewport moves.
     *
     * [enabled] is a [State] on purpose: this runs inside a `derivedStateOf`
     * whose lambda is created once, and the lambda of one composition must
     * see every later value of the switch — a `Boolean` captured there would
     * stay the first one.
     */
    fun bandFor(state: HighlightBandState, enabled: State<Boolean>, viewport: () -> Viewport): IntRange =
        if (enabled.value) state.bandFor(viewport()) else IntRange.EMPTY
}

/** The layout of the field as [EditorHighlightBand.FieldLayout]. */
internal fun TextLayoutResult.asFieldLayout(): EditorHighlightBand.FieldLayout =
    object : EditorHighlightBand.FieldLayout {
        override val lineCount: Int get() = this@asFieldLayout.lineCount
        override val text: CharSequence get() = this@asFieldLayout.layoutInput.text.text

        override fun lineTop(line: Int): Float = this@asFieldLayout.getLineTop(line)

        override fun lineBottom(line: Int): Float = this@asFieldLayout.getLineBottom(line)

        override fun lineStart(line: Int): Int = this@asFieldLayout.getLineStart(line)

        override fun lineEnd(line: Int): Int = this@asFieldLayout.getLineEnd(line, visibleEnd = true)
    }

/**
 * The band in use, kept from one update of the screen to the next (T-395).
 *
 * A change of the band costs a layout of the whole window, so the band is
 * rebuilt only when it no longer serves the viewport:
 *
 * - the viewport left the band, or came within [EditorHighlightBand.KEEP_LINES]
 *   of an edge that has text beyond it;
 * - the band grew wider than the viewport plus [EditorHighlightBand.MARGIN_LINES]
 *   on each side twice over (an edit that put many lines inside the viewport
 *   estimates them generously for one frame).
 *
 * Otherwise the band stays as it is: a keystroke inside it, and a scroll of
 * up to [EditorHighlightBand.MARGIN_LINES] − [EditorHighlightBand.KEEP_LINES]
 * lines, do not rebuild it. The band is clipped at the first line of the text
 * and may run past its last one: lines typed at the very end find room in it.
 *
 * A band built on an [EditorHighlightBand.Viewport.assumed] viewport — before
 * the first layout of a screen — is replaced by the first better one.
 */
internal class HighlightBandState {
    var band: IntRange? = null
        private set

    /** The band in use was built on an [EditorHighlightBand.Viewport.assumed] viewport. */
    private var assumed = false

    /** The band to use for the [viewport]; see the class description. */
    fun bandFor(viewport: EditorHighlightBand.Viewport): IntRange {
        val current = band
        val next = if (current != null && isKept(current, viewport)) current else rebuild(viewport)
        band = next
        return next
    }

    private fun rebuild(viewport: EditorHighlightBand.Viewport): IntRange {
        val visible = viewport.lines
        assumed = viewport.assumed
        if (visible.isEmpty() || viewport.lineCount <= 0) return IntRange.EMPTY
        // Not clipped at the end of the text: a line typed at the very end of
        // the text finds room in the band instead of rebuilding it on every
        // Enter. The scanner reads no further than the text goes.
        val margin = EditorHighlightBand.MARGIN_LINES
        return (visible.first - margin).coerceAtLeast(0)..(visible.last + margin)
    }

    private fun isKept(band: IntRange, viewport: EditorHighlightBand.Viewport): Boolean {
        val visible = viewport.lines
        if (visible.isEmpty()) return false
        // Built on a guess of the viewport: replaced by a better one as soon as it comes.
        if (assumed && !viewport.assumed) return false
        val above = visible.first - band.first
        val below = band.last - visible.last
        if (above < 0 || below < 0) return false
        val keep = EditorHighlightBand.KEEP_LINES
        val limit = 2 * EditorHighlightBand.MARGIN_LINES
        val textAbove = band.first > 0
        val textBelow = band.last < viewport.lineCount - 1
        return above <= limit && below <= limit &&
            (!textAbove || above >= keep) &&
            (!textBelow || below >= keep)
    }
}

/**
 * Faces of the band's lines for whatever text the field holds (T-395): the
 * text is cut into its first lines up to the end of the band, and
 * [OrgFaceScanner.scanBand] walks them — the lines above the band only to
 * carry the block and drawer state. The lines are views of the text
 * ([CharSequence]): nothing is copied for the lines above the band.
 */
internal class BandFaceScanner(
    private val band: IntRange,
    private val keywords: TodoKeywordSet,
) : FieldFaceScanner {

    override fun spans(text: CharSequence): List<OrgFaceSpan> {
        if (band.isEmpty()) return emptyList()
        val wanted = band.last + 1
        val length = text.length
        val lines = ArrayList<CharSequence>(wanted.coerceIn(0, 512))
        var start = 0
        while (lines.size < wanted && start <= length) {
            var end = start
            while (end < length && text[end] != '\n') end++
            lines += Slice(text, start, end)
            start = end + 1
        }
        val first = band.first.coerceIn(0, lines.size)
        val last = wanted.coerceAtMost(lines.size)
        return OrgFaceScanner.scanBand(lines, first, last, keywords)
    }
}

/** `[start, end)` of a text as a character sequence: no character is copied. */
private class Slice(private val text: CharSequence, private val start: Int, private val end: Int) : CharSequence {
    override val length: Int get() = end - start

    override fun get(index: Int): Char = text[start + index]

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = Slice(text, start + startIndex, start + endIndex)

    /** Only the lines of the band are ever read as strings. */
    override fun toString(): String {
        val chars = CharArray(length)
        for (index in chars.indices) chars[index] = text[start + index]
        return String(chars)
    }
}

/**
 * What the journal gets from the band scans (T-395; S-013 FR-3/FR-8): one
 * `perf.editor.highlight` record per [every] scans — the scan now runs on the
 * UI thread, inside the layout of the field — and at most one
 * `ui.faces.scanner_error` per [errorWindowNanos]: a failing scan must not
 * flood the journal on every frame. The window is measured on a monotonic
 * clock ([now]): a wall clock that jumps back must not silence the errors.
 */
internal class HighlightDiagnostics(
    private val log: EventLog = AppLog.log,
    private val every: Int = MEASURE_EVERY,
    private val errorWindowNanos: Long = 5_000_000_000L,
    private val now: () -> Long = System::nanoTime,
) {
    private var scans = 0
    private var lastErrorAt: Long? = null

    /**
     * Runs the scan of [lines] lines; a failure yields no spans (the field is
     * painted plain, S-030 NFR-3) and is journalled.
     */
    fun scan(lines: Int, block: () -> List<OrgFaceSpan>): List<OrgFaceSpan> {
        val result = runCatching {
            if (++scans % every == 1) {
                val attributes = mutableMapOf(ATTR_LINES to lines.toString())
                log.measure(PERF_HIGHLIGHT, attributes) {
                    block().also { attributes[ATTR_SPANS] = it.size.toString() }
                }
            } else {
                block()
            }
        }
        return result.getOrElse { error ->
            val time = now()
            val last = lastErrorAt
            if (last == null || time - last >= errorWindowNanos) {
                lastErrorAt = time
                log.event(
                    SCANNER_ERROR,
                    attributes = mapOf(ATTR_ERROR to (error.message ?: error.javaClass.simpleName)),
                )
            }
            emptyList()
        }
    }

    companion object {
        const val PERF_HIGHLIGHT: String = "perf.editor.highlight"
        const val SCANNER_ERROR: String = "ui.faces.scanner_error"
        const val ATTR_LINES: String = "lines"
        const val ATTR_SPANS: String = "spans"
        const val ATTR_ERROR: String = "error"

        /** One journal record per this many scans. */
        const val MEASURE_EVERY: Int = 20
    }
}
