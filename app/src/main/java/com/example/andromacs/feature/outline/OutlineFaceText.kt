package com.example.andromacs.feature.outline

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.core.parser.OrgFaceScanner
import com.example.andromacs.core.parser.OrgFaceSpan
import com.example.andromacs.core.parser.OrgInlineLink
import com.example.andromacs.core.parser.OrgLink
import com.example.andromacs.core.parser.OrgLinkParser
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.ui.theme.OrgFaces
import com.example.andromacs.ui.theme.spanStyle
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Pure builders of the annotated texts of the outline row (S-030 FR-D, T-169).
 *
 * Every builder takes the palette [OrgFaces] and returns an [AnnotatedString]:
 * no `MaterialTheme`/`Color` lookups, no composition, so the styles are unit
 * testable on the JVM. The composables in `OutlineScreen` only resolve
 * resources/`LocalOrgFaces` and memoize the results with `remember(…)`
 * (S-030 NFR-4).
 *
 * The scanner ([OrgFaceScanner]) is third-party text input to the UI layer:
 * every call goes through [scanInlineGuarded], which falls back to plain text
 * and logs `ui.faces.scanner_error` (S-030 NFR-3).
 */
object OutlineFaceText {

    /** Placeholder of a headline without a title (same as the outline row). */
    const val UNTITLED: String = "—"

    /** Separator between the planning entries of one line (as before T-169). */
    const val PLANNING_SEPARATOR: String = " · "

    /** Journal event emitted when the face scanner throws (S-030 NFR-3). */
    const val SCANNER_ERROR_EVENT: String = "ui.faces.scanner_error"

    /** Journal event: the raw slice of a row does not fit the raw text (S-033 FR-D6). */
    const val RAW_SLICE_ERROR_EVENT: String = "error.outline.raw_slice"

    /** Indicator of a folded subtree at the end of the headline line (FR-D1). */
    const val ELLIPSIS: String = "…"

    /** `YYYY-MM-DD` inside a planning value (`<2026-03-01 Sun>`, `[2026-03-01 …]`). */
    private val DATE_IN_VALUE = Regex("""(\d{4})-(\d{2})-(\d{2})""")

    /**
     * Heading level clamped into the palette range (S-030 §8: level > 8 is
     * painted with `HEADING(8)`).
     */
    fun headingLevel(level: Int): Int = level.coerceIn(1, OrgFaces.HEADING_LEVEL_COUNT)

    /** Inline faces of [text]; a scanner failure yields no faces (plain text). */
    fun scanInlineGuarded(text: String): List<OrgFaceSpan> = try {
        OrgFaceScanner.scanInline(text)
    } catch (error: Throwable) {
        AppLog.event(
            SCANNER_ERROR_EVENT,
            attributes = mapOf("error" to (error::class.simpleName ?: "unknown")),
        )
        emptyList()
    }

    /**
     * The raw lines of one outline row (S-033 FR-D2): `[startLine, ownEnd)`
     * where `ownEnd = min(firstChild.startLine, endLine)` — the headline with
     * its planning, drawers and body, **without** the child headlines (they
     * are rows of their own).
     *
     * A slice outside [rawLines] (the raw text is shorter than the parsed
     * model — a race between the file and its mirror) yields an empty slice
     * and logs `error.outline.raw_slice`; the screen stays alive (FR-D6).
     */
    fun rawSlice(rawLines: List<String>, headline: Headline): List<String> {
        val start = headline.startLine
        val ownEnd = minOf(
            headline.children.firstOrNull()?.startLine ?: Int.MAX_VALUE,
            headline.endLine,
        )
        if (start < 0 || start >= rawLines.size || ownEnd < start || ownEnd > rawLines.size) {
            AppLog.event(
                RAW_SLICE_ERROR_EVENT,
                EventKind.ERROR,
                attributes = mapOf(
                    "start" to start.toString(),
                    "end" to ownEnd.toString(),
                    "lines" to rawLines.size.toString(),
                ),
            )
            return emptyList()
        }
        return rawLines.subList(start, ownEnd)
    }

    /**
     * Renders the raw slice of a row as the editor does (S-033 FR-D2/FR-D3):
     * the lines joined with `\n`, the block faces of [OrgFaceScanner.scanBlock]
     * (headings, planning, drawers, tables …) and clickable links.
     *
     * The scanner is guarded like [scanInlineGuarded]: a failure falls back to
     * plain monospace text and logs `ui.faces.scanner_error` (FR-D6). Link
     * ranges come from [OrgFaceScanner.links] line by line and are shifted
     * into the slice coordinates; the [OrgLink] passed to [onLinkClick] is the
     * one the unchanged `OrgLinkParser` produces (S-018).
     *
     * @param collapsedEllipsis `true` — the subtree of the headline is folded:
     *   `…` is inserted at the end of the **first** (headline) line, like
     *   Emacs `org-ellipsis` (S-036 FR-D1). Display-only: [slice] is not
     *   changed. Every face/link after the insertion point is shifted by one,
     *   so links stay clickable and faces cover their own ranges (FR-D2).
     * @param ellipsisStyle colour of the `…`; `null` keeps it unstyled.
     * @param highlights find ranges of the inplace search (S-037 FR-S3), in
     *   **slice coordinates** (`slice.joinToString("\n")`, the text before the
     *   `…` insertion); each `IntRange` is `first until last + 1` (the shape
     *   [com.example.andromacs.core.parser.TextFind.matches] returns). The
     *   ranges are shifted exactly like the faces/links, so a match after the
     *   `…` keeps covering its text.
     * @param currentHighlight the range of the current match, painted with
     *   [currentHighlightStyle] **on top of** [highlightStyle].
     * @param highlightStyle background of every match; `null` paints nothing.
     * @param currentHighlightStyle background of the current match.
     */
    fun rawRow(
        slice: List<String>,
        todoKeywords: TodoKeywordSet,
        faces: OrgFaces,
        collapsedEllipsis: Boolean = false,
        ellipsisStyle: SpanStyle? = null,
        highlights: List<IntRange> = emptyList(),
        currentHighlight: IntRange? = null,
        highlightStyle: SpanStyle? = null,
        currentHighlightStyle: SpanStyle? = null,
        onLinkClick: (OrgLink) -> Unit,
    ): AnnotatedString {
        val base = slice.joinToString("\n")
        val hasEllipsis = collapsedEllipsis && slice.isNotEmpty()
        val offset = if (hasEllipsis) slice[0].length else -1
        val text = if (hasEllipsis) base.substring(0, offset) + ELLIPSIS + base.substring(offset) else base

        /** Shift of an offset that lies after the inserted `…`. */
        fun shiftEnd(value: Int): Int = if (hasEllipsis && value > offset) value + 1 else value

        /** Shift of an offset that starts at or after the inserted `…`. */
        fun shiftStart(value: Int): Int = if (hasEllipsis && value >= offset) value + 1 else value

        val linkStyle = TextLinkStyles(style = faces.spanStyle(OrgFace.LINK))
        return buildAnnotatedString {
            append(text)
            for (span in scanBlockGuarded(slice, todoKeywords)) {
                val start = shiftStart(span.start.coerceIn(0, base.length)).coerceIn(0, text.length)
                val end = shiftEnd(span.end.coerceIn(0, base.length)).coerceIn(start, text.length)
                if (end > start) addStyle(faces.spanStyle(span.face, span.level), start, end)
            }
            var lineStart = 0
            for (line in slice) {
                for (link in linksGuarded(line)) {
                    val start = shiftStart((lineStart + link.start).coerceIn(0, base.length))
                        .coerceIn(0, text.length)
                    val end = shiftEnd((lineStart + link.end).coerceIn(0, base.length))
                        .coerceIn(start, text.length)
                    if (end <= start) continue
                    val raw = line.substring(link.start, link.end)
                    val parsed = OrgLinkParser.parse(raw).firstOrNull() ?: continue
                    val target = parsed.copy(start = start, end = end)
                    addLink(
                        LinkAnnotation.Clickable(
                            tag = "${target.start}:${target.target}",
                            styles = linkStyle,
                            linkInteractionListener = LinkInteractionListener { onLinkClick(target) },
                        ),
                        start,
                        end,
                    )
                }
                // Same line-pointer arithmetic as `scanBlock`.
                lineStart += line.length + 1
            }
            // S-037 FR-S3: the find highlight is a background layer on top of the
            // faces; links stay clickable (link annotations are independent).
            fun paint(range: IntRange, style: SpanStyle?) {
                if (style == null || range.isEmpty()) return
                val start = shiftStart(range.first.coerceIn(0, base.length)).coerceIn(0, text.length)
                val end = shiftEnd((range.last + 1).coerceIn(0, base.length)).coerceIn(start, text.length)
                if (end > start) addStyle(style, start, end)
            }
            for (range in highlights) paint(range, highlightStyle)
            currentHighlight?.let { range -> paint(range, currentHighlightStyle ?: highlightStyle) }
            // The `…` goes on top of the heading face (FR-D1 colour).
            if (hasEllipsis && ellipsisStyle != null) {
                addStyle(ellipsisStyle, offset, offset + ELLIPSIS.length)
            }
        }
    }

    /** Block faces of [slice]; a scanner failure yields no faces (S-033 FR-D6). */
    fun scanBlockGuarded(
        slice: List<String>,
        todoKeywords: TodoKeywordSet,
    ): List<OrgFaceSpan> = try {
        OrgFaceScanner.scanBlock(slice, todoKeywords)
    } catch (error: Throwable) {
        logScannerError(error)
        emptyList()
    }

    /** Links of one line; a scanner failure yields no links (S-033 FR-D6). */
    private fun linksGuarded(line: String): List<OrgInlineLink> = try {
        OrgFaceScanner.links(line)
    } catch (error: Throwable) {
        logScannerError(error)
        emptyList()
    }

    private fun logScannerError(error: Throwable) {
        AppLog.event(
            SCANNER_ERROR_EVENT,
            attributes = mapOf("error" to (error::class.simpleName ?: "unknown")),
        )
    }

    /**
     * Renders the TODO keyword of a headline as bold coloured text
     * (S-030 FR-D1): `TODO_KEYWORD` for active, `DONE_KEYWORD` for done ones.
     */
    fun todoKeyword(keyword: String, done: Boolean, faces: OrgFaces): AnnotatedString =
        AnnotatedString(
            text = keyword,
            spanStyle = faces.spanStyle(if (done) OrgFace.DONE_KEYWORD else OrgFace.TODO_KEYWORD),
        )

    /**
     * Renders `:tag1:tag2:` of a headline in the Emacs form (S-030 FR-D2):
     * one bold text in the `TAGS` face, no chips.
     */
    fun tags(tags: List<String>, faces: OrgFaces): AnnotatedString = AnnotatedString(
        text = tagsText(tags),
        spanStyle = faces.spanStyle(OrgFace.TAGS),
    )

    /** `:tag1:tag2:` — one colon between and around the tags (S-030 FR-D2). */
    fun tagsText(tags: List<String>): String =
        if (tags.isEmpty()) "" else tags.joinToString(separator = ":", prefix = ":", postfix = ":")

    /**
     * Renders the headline title (S-030 FR-D3): the whole text in the level
     * face `HEADING(level)` — or `HEADLINE_DONE` for a finished task — plus the
     * inline faces of [OrgFaceScanner.scanInline] on top.
     *
     * Clickable links are carried by [links] (targets of the unchanged
     * `OrgLinkParser`, so `resolveLink`/the dialog behave as before, S-018):
     * each link range becomes a `LinkAnnotation.Clickable` painted with the
     * `LINK` face. [onLinkClick] receives the very same [OrgLink] instance.
     *
     * @param title headline title as stored in the model (may be empty)
     * @param level headline level; clamped into `1..8`
     * @param done `true` when the task is finished (`HEADLINE_DONE`)
     * @param links links of [title] with offsets into it
     */
    fun title(
        title: String,
        level: Int,
        done: Boolean,
        links: List<OrgLink>,
        faces: OrgFaces,
        onLinkClick: (OrgLink) -> Unit,
    ): AnnotatedString {
        val text = title.ifEmpty { UNTITLED }
        val base = baseStyle(level, done, faces)
        val linkStyle = TextLinkStyles(style = faces.spanStyle(OrgFace.LINK))
        return buildAnnotatedString {
            append(text)
            addStyle(base, 0, text.length)
            for (span in scanInlineGuarded(text)) {
                val start = span.start.coerceIn(0, text.length)
                val end = span.end.coerceIn(start, text.length)
                if (end > start) addStyle(faces.spanStyle(span.face, span.level), start, end)
            }
            for (link in links) {
                val start = link.start.coerceIn(0, text.length)
                val end = link.end.coerceIn(start, text.length)
                if (end <= start) continue
                addLink(
                    LinkAnnotation.Clickable(
                        tag = "${link.start}:${link.target}",
                        styles = linkStyle,
                        linkInteractionListener = LinkInteractionListener { onLinkClick(link) },
                    ),
                    start,
                    end,
                )
            }
        }
    }

    /**
     * Renders the headline body with inline faces (S-030 FR-D4): emphasis,
     * links (not clickable here) and timestamps. The base colour comes from the
     * caller (`onSurfaceVariant`) — the faces inherit it.
     */
    fun body(body: String, faces: OrgFaces): AnnotatedString = buildAnnotatedString {
        append(body)
        for (span in scanInlineGuarded(body)) {
            val start = span.start.coerceIn(0, body.length)
            val end = span.end.coerceIn(start, body.length)
            if (end > start) addStyle(faces.spanStyle(span.face, span.level), start, end)
        }
    }

    /**
     * One planning entry of the summary line (S-030 FR-D5).
     *
     * @property label the resolved `"SCHEDULED: <2026-11-14 Fri>"` string
     *   (comes from a string resource, so the order is locale dependent)
     * @property value the raw planning value as stored in the model
     * @property overdue `true` when the date is before today (`WARNING`)
     */
    data class PlanningPart(
        val label: String,
        val value: String,
        val overdue: Boolean,
    )

    /**
     * Renders the planning line (S-030 FR-D5): `SCHEDULED:`/`DEADLINE:`/
     * `CLOSED:` keywords in `SPECIAL_KEYWORD`, the raw values in `TIMESTAMP`
     * (underlined) and an overdue date in `WARNING` (bold red).
     */
    fun planning(parts: List<PlanningPart>, faces: OrgFaces): AnnotatedString {
        if (parts.isEmpty()) return AnnotatedString("")
        val keywordStyle = faces.spanStyle(OrgFace.SPECIAL_KEYWORD)
        val timestampStyle = faces.spanStyle(OrgFace.TIMESTAMP)
        val warningStyle = faces.spanStyle(OrgFace.WARNING)
        return buildAnnotatedString {
            append(parts.joinToString(PLANNING_SEPARATOR) { part -> part.label })
            var offset = 0
            for (part in parts) {
                val labelEnd = offset + part.label.length
                val valueStart = valueStart(part, offset)
                val keywordEnd = if (valueStart >= 0) valueStart else labelEnd
                var trimmed = keywordEnd
                while (trimmed > offset && part.label[trimmed - offset - 1].isWhitespace()) trimmed--
                if (trimmed > offset) addStyle(keywordStyle, offset, trimmed)
                if (valueStart >= 0 && labelEnd > valueStart) {
                    addStyle(if (part.overdue) warningStyle else timestampStyle, valueStart, labelEnd)
                }
                offset = labelEnd + PLANNING_SEPARATOR.length
            }
        }
    }

    /** The `:KEY:` part of a property line in the `DRAWER` face (S-030 FR-D6). */
    fun property(key: String, value: String, faces: OrgFaces): AnnotatedString {
        val text = ":$key: $value"
        return buildAnnotatedString {
            append(text)
            addStyle(faces.spanStyle(OrgFace.DRAWER), 0, minOf(key.length + 2, text.length))
        }
    }

    /**
     * The date of a raw planning value, or `null` when it carries none
     * (`+1w`, `nil`, an unparsable string).
     */
    fun dateOf(value: String): LocalDate? {
        val match = DATE_IN_VALUE.find(value) ?: return null
        val (year, month, day) = match.destructured
        return try {
            LocalDate.parse("$year-$month-$day", DateTimeFormatter.ISO_LOCAL_DATE)
        } catch (error: RuntimeException) {
            null
        }
    }

    /** `true` when the planning value carries a date before [today] (S-030 FR-D5). */
    fun isOverdue(value: String, today: LocalDate): Boolean {
        val date = dateOf(value) ?: return false
        return date.isBefore(today)
    }

    private fun valueStart(part: PlanningPart, offset: Int): Int {
        if (part.value.isEmpty() || !part.label.endsWith(part.value)) return -1
        return offset + part.label.length - part.value.length
    }

    /** The base face of a title: the level colour, or `HEADLINE_DONE` when done. */
    private fun baseStyle(level: Int, done: Boolean, faces: OrgFaces): SpanStyle =
        if (done) {
            faces.spanStyle(OrgFace.HEADLINE_DONE)
        } else {
            faces.spanStyle(OrgFace.HEADING, headingLevel(level))
        }
}
