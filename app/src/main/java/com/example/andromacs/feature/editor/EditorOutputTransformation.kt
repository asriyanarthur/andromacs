package com.example.andromacs.feature.editor

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.SpanStyle
import com.example.andromacs.core.parser.OrgFaceSpan
import com.example.andromacs.ui.theme.OrgFaces
import com.example.andromacs.ui.theme.spanStyle

/** One style over `[start, end)` of the text the field shows. */
internal data class HighlightStyle(val style: SpanStyle, val start: Int, val end: Int)

/**
 * Paints the org faces of the text the editor field holds, and the matches of
 * find and query-replace on top of them, without changing a character (S-030
 * FR-C1, T-170; S-043 FR-5, T-254; S-044 FR-R1, T-256).
 *
 * The field is the State-based `BasicTextField` (ADR-0027 §2): it has no
 * `VisualTransformation`. Its [OutputTransformation] receives the text the
 * field holds and is re-run whenever that text changes. Only styles are
 * added, so the cursor, the selection, the tap on a planning date
 * (`getOffsetForPosition`, T-136), autofill, semantics and the window
 * coordinates (T-162) are untouched.
 *
 * Styles come from the single palette of the app — [OrgFaces.spanStyle]; the
 * transformation itself adds no colour, no font size and no font family
 * (FR-C3: the field stays monospace `bodyLarge`; a different size would move
 * `lineHeightPx` and the window layout).
 *
 * Out-of-range or empty ranges of a stale list are clipped, never thrown: a
 * window shift swaps the text while the previous face list is still painted
 * for one debounce (T-179). A style added later wins over an earlier one on
 * overlap, so the find layer never breaks the faces underneath.
 *
 * The class is a `data class` so an unchanged input list keeps the same
 * instance equality and the field can skip re-running it.
 *
 * @property spans faces of the field text, in the coordinates of that text
 *   (`[start, end)` half-open ranges, never intersecting — S-030 FR-A5)
 * @property faces the palette of the current theme (`LocalOrgFaces`)
 * @property findRanges matches of the find panel, field-local inclusive ranges
 * @property currentRange the current match of the find panel, field-local inclusive
 * @property replaceRange the current match of a query-replace traversal,
 *   field-local inclusive; painted last, with the style of the current match
 */
internal data class EditorOutputTransformation(
    private val spans: List<OrgFaceSpan>,
    private val faces: OrgFaces,
    private val findStyle: SpanStyle,
    private val currentStyle: SpanStyle,
    private val findRanges: List<IntRange> = emptyList(),
    private val currentRange: IntRange? = null,
    private val replaceRange: IntRange? = null,
) : OutputTransformation {

    override fun TextFieldBuffer.transformOutput() {
        stylesFor(length).forEach { addStyle(it.style, it.start, it.end) }
    }

    /**
     * Every style this transformation paints on a text of [length], in the
     * order they are added. Pure: the clipping rules are tested on the JVM,
     * where a [TextFieldBuffer] cannot be created.
     */
    fun stylesFor(length: Int): List<HighlightStyle> = buildList {
        for (span in spans) {
            val start = span.start.coerceIn(0, length)
            val end = span.end.coerceIn(0, length)
            if (end <= start) continue
            add(HighlightStyle(faces.spanStyle(span.face, span.level), start, end))
        }
        for (range in findRanges) addAll(match(range, findStyle, length))
        currentRange?.let { addAll(match(it, currentStyle, length)) }
        replaceRange?.let { addAll(match(it, currentStyle, length)) }
    }

    /** An inclusive field-local range as one half-open style, clipped to the text. */
    private fun match(range: IntRange, style: SpanStyle, length: Int): List<HighlightStyle> {
        val start = range.first.coerceIn(0, length)
        val end = (range.last + 1).coerceIn(0, length)
        return if (end > start) listOf(HighlightStyle(style, start, end)) else emptyList()
    }

    companion object {
        /**
         * Largest window the editor still highlights (S-030 FR-C4): a fragment
         * above it is painted plain rather than scanned on the UI thread.
         */
        const val MAX_HIGHLIGHT_LINES: Int = 20_000

        /** `true` when a window of [lineCount] lines may be highlighted (FR-C4). */
        fun isHighlightable(lineCount: Int): Boolean = lineCount <= MAX_HIGHLIGHT_LINES
    }
}
