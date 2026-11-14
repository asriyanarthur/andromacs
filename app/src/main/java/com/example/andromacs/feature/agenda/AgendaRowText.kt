package com.example.andromacs.feature.agenda

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.AgendaDays
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.core.parser.OrgFaceScanner
import com.example.andromacs.core.parser.OrgFaceSpan
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.ui.theme.OrgFaces
import com.example.andromacs.ui.theme.spanStyle
import java.time.LocalDate

/**
 * Pure builders of the Emacs-like agenda row (S-031 FR-C2/FR-C3, T-173).
 *
 * The row is one line in the `org-agenda` order:
 *
 * ```
 * category: TODO [#A] title  Sched. 3x: <2026-11-12 Thu>   :tag1:tag2:
 * ```
 *
 * Every builder takes the palette [OrgFaces] and returns an [AnnotatedString]:
 * no `MaterialTheme`/`Color` lookups, no composition, so the styles are unit
 * testable on the JVM (same contract as `OutlineFaceText`, S-030). The
 * composable in `AgendaScreen` only resolves `LocalOrgFaces` and memoizes the
 * result with `remember(…)`.
 *
 * The scanner ([OrgFaceScanner]) is third-party text input to the UI layer:
 * every call goes through [scanInlineGuarded], which falls back to plain text
 * and logs `ui.faces.scanner_error` (S-030 NFR-3).
 */
object AgendaRowText {

    /** Journal event emitted when the face scanner throws (S-030 NFR-3). */
    const val SCANNER_ERROR_EVENT: String = "ui.faces.scanner_error"

    /** Separator between the category and the keyword, as in Emacs. */
    const val CATEGORY_SEPARATOR: String = ": "

    /** Gap between the title and the overdue tag (S-031 FR-D1). */
    const val SUFFIX_GAP: String = "  "

    /** Alpha of the muted `category:` prefix (S-031 FR-C2, FR-C3). */
    const val CATEGORY_ALPHA: Float = 0.6f

    /** The category of a file: its name without the directory and `.org`. */
    fun categoryOf(filePath: String): String =
        filePath.substringAfterLast('/').removeSuffix(".org")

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

    /** Muted [OrgFace.AGENDA_STRUCTURE] of the `category: ` prefix. */
    fun categoryStyle(faces: OrgFaces): SpanStyle {
        val base = faces.spanStyle(OrgFace.AGENDA_STRUCTURE)
        return base.copy(color = base.color.copy(alpha = CATEGORY_ALPHA))
    }

    /** `:tag1:tag2:` — one colon between and around the tags (S-030 FR-D2). */
    fun tagsText(tags: List<String>): String =
        if (tags.isEmpty()) "" else tags.joinToString(separator = ":", prefix = ":", postfix = ":")

    /** Renders the tags tail `:tag1:tag2:` in the bold `TAGS` face (S-031 FR-C2). */
    fun tags(tags: List<String>, faces: OrgFaces): AnnotatedString =
        AnnotatedString(text = tagsText(tags), spanStyle = faces.spanStyle(OrgFace.TAGS))

    /**
     * Renders the single-line part of an agenda row (S-031 FR-C2/C3):
     * category, keyword, `[#A]` priority cookie (T-177), title with inline
     * faces and — only for an overdue entry — the Emacs date tag (S-031 FR-D1).
     *
     * The cookie is the raw `entry.priority` wrapped as `[#A]`; it is omitted
     * when the entry has no priority (or a blank one), including when the row
     * has no keyword.
     *
     * A done keyword paints the whole title with `HEADLINE_DONE`; the inline
     * faces of the scanner go on top of that base colour.
     *
     * @param entry the agenda row
     * @param today the reference date of the overdue tag (injected by the VM)
     * @param todoKeywords the keyword set the app currently uses (S-021)
     * @param faces the palette of the active theme (S-030)
     */
    fun row(
        entry: AgendaEntry,
        today: LocalDate,
        todoKeywords: TodoKeywordSet,
        faces: OrgFaces,
    ): AnnotatedString {
        val category = categoryOf(entry.filePath)
        val keyword = entry.todoKeyword?.takeIf { it.isNotBlank() }
        val done = todoKeywords.isDone(keyword)
        val suffix = if (entry.isOverdue) AgendaDays.overdueSuffix(entry, today) else null
        return buildAnnotatedString {
            val prefix = category + CATEGORY_SEPARATOR
            append(prefix)
            addStyle(categoryStyle(faces), 0, prefix.length)

            if (keyword != null) {
                val start = length
                append(keyword)
                append(' ')
                val face = if (done) OrgFace.DONE_KEYWORD else OrgFace.TODO_KEYWORD
                addStyle(faces.spanStyle(face), start, start + keyword.length)
            }

            // `[#A] ` right after the keyword (S-031 FR-C2, T-177). Only the
            // cookie itself carries the PRIORITY face; the trailing space is
            // plain text, as in Emacs.
            val priority = entry.priority?.takeIf { it.isNotBlank() }
            if (priority != null) {
                val cookie = "[#" + priority + "]"
                val start = length
                append(cookie)
                addStyle(faces.spanStyle(OrgFace.PRIORITY), start, start + cookie.length)
                append(' ')
            }

            val title = entry.headline
            val titleStart = length
            append(title)
            if (title.isNotEmpty()) {
                val titleEnd = titleStart + title.length
                if (done) addStyle(faces.spanStyle(OrgFace.HEADLINE_DONE), titleStart, titleEnd)
                for (span in scanInlineGuarded(title)) {
                    val start = titleStart + span.start.coerceIn(0, title.length)
                    val end = titleStart + span.end.coerceIn(span.start, title.length)
                    if (end > start) {
                        addStyle(faces.spanStyle(span.face, span.level), start, end)
                    }
                }
            }

            if (suffix != null) {
                append(SUFFIX_GAP)
                val start = length
                append(suffix.text)
                addStyle(faces.spanStyle(suffix.face), start, start + suffix.text.length)
            }
        }
    }
}
