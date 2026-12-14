package com.example.andromacs.feature.editor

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
 * [MARGIN_LINES] on both sides. The band follows the viewport with
 * hysteresis ([HighlightBandState]): it moves only when the viewport with
 * its margin leaves it, so a keystroke inside the band does not rebuild the
 * transformation.
 *
 * The viewport is measured in the lines of the text layout — a wrapped line
 * is several of them — and the band is named in the lines of the text, the
 * ones the scanner knows: the layout says which characters the viewport
 * shows, and the band is the lines holding them. Lines, not characters, so
 * that a keystroke inside the band leaves it as it is.
 *
 * Pure logic, tested on the JVM; the screen supplies the line boxes and the
 * line offsets of the text layout.
 */
internal object EditorHighlightBand {

    /** Lines styled on each side of the viewport (about one screen of a phone). */
    const val MARGIN_LINES: Int = 60

    /** Lines a viewport shows while no layout exists yet. */
    const val ASSUMED_VISIBLE_LINES: Int = 45

    /**
     * The lines to style around the [visible] ones of a text of [lineCount]
     * lines: [margin] on both sides, inside the text.
     */
    fun withMargin(visible: IntRange, lineCount: Int, margin: Int = MARGIN_LINES): IntRange {
        if (lineCount <= 0 || visible.isEmpty()) return IntRange.EMPTY
        return (visible.first - margin).coerceAtLeast(0)..(visible.last + margin).coerceAtMost(lineCount - 1)
    }

    /**
     * The characters of the lines [lines] of a layout: from the start of the
     * first to the end of the last, its line break included — half-open, as
     * `[first, last + 1)`. [lineStart] and [lineEnd] answer for a line of the
     * layout, [lineEnd] with its line break.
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
     * layout begins in the middle of it) is included.
     */
    fun logicalLines(text: CharSequence, start: Int, end: Int): IntRange {
        if (end <= start) return IntRange.EMPTY
        val from = start.coerceIn(0, text.length)
        val to = end.coerceIn(from, text.length)
        if (to <= from) return IntRange.EMPTY
        return lineBreaks(text, 0, from)..lineBreaks(text, 0, to - 1)
    }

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
     * editor makes. The answer is clipped by [withMargin] afterwards, so it
     * may name lines the new text does not have.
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
}

/**
 * The band in use. It is kept while it covers what the viewport needs and
 * replaced only when it does not (T-395): the transformation is not rebuilt
 * by a keystroke typed inside the band.
 */
internal class HighlightBandState {
    var band: IntRange? = null
        private set

    /** The band to use for [needed]: the current one while it covers it, else [needed]. */
    fun bandFor(needed: IntRange): IntRange {
        val current = band
        if (current != null && !needed.isEmpty() && current.first <= needed.first && current.last >= needed.last) {
            return current
        }
        band = needed
        return needed
    }
}

/**
 * Faces of the band's lines for whatever text the field holds (T-395): the
 * text is split into its first lines up to the band, and
 * [OrgFaceScanner.scanBand] walks them — the lines above the band only to
 * carry the block and drawer state.
 */
internal class BandFaceScanner(
    private val band: IntRange,
    private val keywords: TodoKeywordSet,
) : FieldFaceScanner {

    override fun spans(text: CharSequence): List<OrgFaceSpan> {
        if (band.isEmpty()) return emptyList()
        val wanted = band.last + 1
        val lines = ArrayList<String>(wanted)
        val length = text.length
        var start = 0
        while (lines.size < wanted && start <= length) {
            var end = start
            while (end < length && text[end] != '\n') end++
            lines += text.subSequence(start, end).toString()
            start = end + 1
        }
        val first = band.first.coerceAtMost(lines.size)
        val last = wanted.coerceAtMost(lines.size)
        return OrgFaceScanner.scanBand(lines, first, last, keywords)
    }
}

/**
 * What the journal gets from the band scans (T-395; S-013 FR-3/FR-8): one
 * `perf.editor.highlight` record per [every] scans — the scan now runs on
 * the UI thread, inside the layout of the field — and at most one
 * `ui.faces.scanner_error` per [errorWindowMillis]: a failing scan must not
 * flood the journal on every frame.
 */
internal class HighlightDiagnostics(
    private val log: EventLog = AppLog.log,
    private val every: Int = MEASURE_EVERY,
    private val errorWindowMillis: Long = 5_000L,
    private val now: () -> Long = System::currentTimeMillis,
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
            if (last == null || time - last >= errorWindowMillis) {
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
