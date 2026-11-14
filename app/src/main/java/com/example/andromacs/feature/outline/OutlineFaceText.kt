package com.example.andromacs.feature.outline

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.core.parser.OrgFaceScanner
import com.example.andromacs.core.parser.OrgFaceSpan
import com.example.andromacs.core.parser.OrgLink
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
