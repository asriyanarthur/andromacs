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
 * Faces of a text the field holds, in the coordinates of that text (T-395).
 * Called on the UI thread, inside the layout of the field, with the text
 * being laid out — so the faces are always those of the text on the screen.
 *
 * An implementation must not throw: the field's scanner is wrapped by
 * [HighlightDiagnostics], which turns a failure into an empty list (S-030
 * NFR-3: highlighting must never break editing).
 */
internal fun interface FieldFaceScanner {
    /** Face spans of [text]. */
    fun spans(text: CharSequence): List<OrgFaceSpan>
}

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
 * The faces are computed by [faceScanner] for the text itself, in the same
 * layout as a change of the text (T-395): there is no second pass and no
 * frame that shows the faces of an older text. A window without a scanner
 * (`null`) gets no faces — the switch of the on-device A/B, or a window above
 * [MAX_HIGHLIGHT_LINES].
 *
 * Styles come from the single palette of the app — [OrgFaces.spanStyle]; the
 * transformation itself adds no colour, no font size and no font family
 * (FR-C3: the field stays monospace `bodyLarge`; a different size would move
 * `lineHeightPx` and the window layout).
 *
 * Out-of-range or empty ranges are clipped, never thrown. A style added later
 * wins over an earlier one on overlap, so the find layer never breaks the
 * faces underneath.
 *
 * @property faces the palette of the current theme (`LocalOrgFaces`)
 * @property faceScanner faces of the field text, or `null` for a plain field
 * @property findRanges matches of the find panel, field-local inclusive ranges
 * @property currentRange the current match of the find panel, field-local inclusive
 * @property replaceRange the current match of a query-replace traversal,
 *   field-local inclusive; painted last, with the style of the current match
 */
internal data class EditorOutputTransformation(
    private val faces: OrgFaces,
    private val faceScanner: FieldFaceScanner?,
    private val findStyle: SpanStyle,
    private val currentStyle: SpanStyle,
    private val findRanges: List<IntRange> = emptyList(),
    private val currentRange: IntRange? = null,
    private val replaceRange: IntRange? = null,
) : OutputTransformation {

    override fun TextFieldBuffer.transformOutput() {
        val text = asCharSequence()
        for (highlight in stylesFor(text)) addStyle(highlight.style, highlight.start, highlight.end)
    }

    /**
     * Every style this transformation paints on [text], in the order they
     * are added. Pure: the scanner sees the text it is asked about, and the
     * clipping rules are tested on the JVM, where a [TextFieldBuffer] cannot
     * be created.
     */
    fun stylesFor(text: CharSequence): List<HighlightStyle> = buildList {
        val length = text.length
        val scanner = faceScanner
        if (scanner != null) {
            for (span in scanner.spans(text)) {
                val start = span.start.coerceIn(0, length)
                val end = span.end.coerceIn(0, length)
                if (end <= start) continue
                add(HighlightStyle(faces.spanStyle(span.face, span.level), start, end))
            }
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

        /**
         * `true` when a transformation with these inputs would paint nothing:
         * the field then gets no `OutputTransformation` at all, and Compose
         * does not compute a transformed text for it (T-395).
         */
        fun paintsNothing(
            faceScanner: FieldFaceScanner?,
            findRanges: List<IntRange>,
            currentRange: IntRange?,
            replaceRange: IntRange?,
        ): Boolean = faceScanner == null && findRanges.isEmpty() && currentRange == null && replaceRange == null
    }
}
