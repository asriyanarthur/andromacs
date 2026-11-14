package com.example.andromacs.feature.editor

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.example.andromacs.core.parser.OrgFaceSpan
import com.example.andromacs.ui.theme.OrgFaces
import com.example.andromacs.ui.theme.spanStyle

/**
 * Paints org faces of the editor window without changing its text (S-030
 * FR-C1, T-170).
 *
 * The transformation is the only highlight hook the windowed editor gets: it
 * returns an [AnnotatedString] of **exactly the same length** as the input and
 * [OffsetMapping.Identity], so the cursor, the selection, the date-picker tap
 * (`getOffsetForPosition`, T-136), autofill and the window coordinates (T-162)
 * are untouched.
 *
 * Styles come from the single palette of the app — [OrgFaces.spanStyle]; the
 * transformation itself adds no colour, no font size and no font family
 * (FR-C3: the field stays monospace `bodyLarge`; a different size would move
 * `lineHeightPx` and the window layout).
 *
 * The class is a `data class` so an unchanged span list keeps the same instance
 * equality and Compose can skip recomputing the annotated text.
 *
 * @property spans faces of the window text, in the coordinates of that text
 *   (`[start, end)` half-open ranges, never intersecting — S-030 FR-A5);
 *   out-of-range or empty ranges of a stale list are clipped, never thrown
 * @property faces the palette of the current theme ([com.example.andromacs.ui.theme.LocalOrgFaces])
 */
data class OrgHighlightTransformation(
    private val spans: List<OrgFaceSpan>,
    private val faces: OrgFaces,
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        if (spans.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val styled = buildAnnotatedString {
            append(text)
            for (span in spans) {
                val start = span.start.coerceIn(0, text.length)
                val end = span.end.coerceIn(0, text.length)
                if (end <= start) continue
                addStyle(faces.spanStyle(span.face, span.level), start, end)
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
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
