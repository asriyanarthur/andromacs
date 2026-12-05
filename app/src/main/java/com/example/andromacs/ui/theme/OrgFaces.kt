package com.example.andromacs.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.example.andromacs.core.parser.OrgFace

/**
 * The org faces palette (S-030 §5.2 FR-B1, §5.5, T-168).
 *
 * A single source of colours for every [OrgFace]; the mapping to a
 * [SpanStyle] is [spanStyle]. Used by the editor (T-170), the outline (T-169)
 * and the agenda (T-173/S-031) — no screen paints its own colours.
 *
 * Colours are an *approximation* of the Emacs -Q defaults: light values match
 * Emacs on a light background, dark values are picked for contrast on a dark
 * one (S-030 OQ-S030-1: fine-tuning happens inside M38 tasks, the table in
 * §5.5 is the starting point).
 *
 * Faces that "inherit fg" (TAGS, LIST_BULLET, PRIORITY, BOLD, ITALIC,
 * UNDERLINE, STRIKE) have no colour field on purpose: their style leaves the
 * colour [Color.Unspecified] so the surrounding text colour shows through.
 *
 * @property headingLevels colours of `HEADING(1..8)` — exactly 8 entries
 * @property todoKeyword an active TODO keyword (`org-todo`)
 * @property doneKeyword a done TODO keyword (`org-done`)
 * @property headlineDone a headline that is done (`org-agenda-done`)
 * @property timestamp an Org timestamp (`org-date`)
 * @property specialKeyword a planning keyword: SCHEDULED/DEADLINE/CLOSED
 * @property link an Org link (`org-link`)
 * @property comment a `#` comment line
 * @property metaLine a `#+KEYWORD:` line (`org-meta-line`)
 * @property drawer a drawer delimiter or a property key (`org-drawer`)
 * @property blockDelim a `#+BEGIN_…`/`#+END_…` line
 * @property blockBodyBackground background of the body of a `#+BEGIN_…` block
 * @property code inline `~code~` (`org-code`)
 * @property verbatim inline `=verbatim=` (`org-verbatim`)
 * @property table a line of an Org table (`org-table`, S-033)
 * @property sched the `Scheduled:` agenda tag (`org-sched`, S-031)
 * @property upcomingDeadline a deadline coming up soon (S-031)
 * @property warning an overdue scheduled/deadline (`org-warning`)
 * @property agendaStructure agenda structural text (`org-agenda-structure`);
 *   comes from `MaterialTheme.colorScheme.onSurface` (factory parameter)
 */
@Immutable
data class OrgFaces(
    val headingLevels: List<Color>,
    val todoKeyword: Color,
    val doneKeyword: Color,
    val headlineDone: Color,
    val timestamp: Color,
    val specialKeyword: Color,
    val link: Color,
    val comment: Color,
    val metaLine: Color,
    val drawer: Color,
    val blockDelim: Color,
    val blockBodyBackground: Color,
    val code: Color,
    val verbatim: Color,
    val table: Color,
    val sched: Color,
    val upcomingDeadline: Color,
    val warning: Color,
    val agendaStructure: Color,
    /** Time-grid line of the week view (`org-time-grid`, S-055). */
    val timeGrid: Color,
    /** The `now` line of the time grid (`org-agenda-current-time`, S-055). */
    val currentTime: Color,
) {
    init {
        require(headingLevels.size == HEADING_LEVEL_COUNT) {
            "headingLevels must have $HEADING_LEVEL_COUNT entries: ${headingLevels.size}"
        }
    }

    companion object {
        /** Number of heading levels the palette carries (S-030 §5.5: 1..8). */
        const val HEADING_LEVEL_COUNT: Int = 8

        /** Material 3 `lightColorScheme().onSurface` — fallback outside a theme. */
        private val DefaultLightOnSurface = Color(0xFF1B1B1F)

        /** Material 3 `darkColorScheme().onSurface` — fallback outside a theme. */
        private val DefaultDarkOnSurface = Color(0xFFE6E1E5)

        /**
         * The light palette of S-030 §5.5.
         *
         * @param onSurface the `colorScheme.onSurface` of the active light
         *   theme; used by [OrgFace.AGENDA_STRUCTURE] (S-031)
         */
        fun light(onSurface: Color = DefaultLightOnSurface): OrgFaces = OrgFaces(
            headingLevels = listOf(
                Color(0xFF0000CC), // L1
                Color(0xFFA0522D), // L2
                Color(0xFF7D26CD), // L3
                Color(0xFFB22222), // L4
                Color(0xFF228B22), // L5
                Color(0xFF8B4513), // L6
                Color(0xFF556B2F), // L7
                Color(0xFF2F4F4F), // L8
            ),
            todoKeyword = Color(0xFFFF0000),
            doneKeyword = Color(0xFF228B22),
            headlineDone = Color(0xFF6B8E23),
            timestamp = Color(0xFFA31515),
            specialKeyword = Color(0xFFBC8F8F),
            link = Color(0xFF0000EE),
            comment = Color(0xFFB22222),
            metaLine = Color(0xFFB22222),
            drawer = Color(0xFF6A5ACD),
            blockDelim = Color(0xFFB22222),
            blockBodyBackground = Color(0xFFF0F0F0),
            code = Color(0xFF595959),
            verbatim = Color(0xFF595959),
            table = Color(0xFF0000CD),
            sched = Color(0xFFCD00CD),
            upcomingDeadline = Color(0xFFB22222),
            warning = Color(0xFFFF0000),
            agendaStructure = onSurface,
            // org-time-grid / org-agenda-current-time (LightGoldenrod-like).
            timeGrid = Color(0xFFB8860B),
            currentTime = Color(0xFFB8860B),
        )

        /**
         * The dark palette of S-030 §5.5.
         *
         * @param onSurface the `colorScheme.onSurface` of the active dark
         *   theme; used by [OrgFace.AGENDA_STRUCTURE] (S-031)
         */
        fun dark(onSurface: Color = DefaultDarkOnSurface): OrgFaces = OrgFaces(
            headingLevels = listOf(
                Color(0xFF79A8FF), // L1
                Color(0xFFE0A878), // L2
                Color(0xFFC792EA), // L3
                Color(0xFFFF7B72), // L4
                Color(0xFF7EE787), // L5
                Color(0xFFD2A477), // L6
                Color(0xFFA3B95F), // L7
                Color(0xFF8FB8B8), // L8
            ),
            todoKeyword = Color(0xFFFF6B6B),
            doneKeyword = Color(0xFF7EE787),
            headlineDone = Color(0xFF98C379),
            timestamp = Color(0xFFE3B341),
            specialKeyword = Color(0xFFD4A5A5),
            link = Color(0xFF79A8FF),
            comment = Color(0xFF9AA5B1),
            metaLine = Color(0xFF9AA5B1),
            drawer = Color(0xFFA9A3F2),
            blockDelim = Color(0xFF9AA5B1),
            blockBodyBackground = Color(0xFF26262C),
            code = Color(0xFF9DA5B4),
            verbatim = Color(0xFF9DA5B4),
            table = Color(0xFF87CEFA),
            sched = Color(0xFFE580E5),
            upcomingDeadline = Color(0xFFFF7B72),
            warning = Color(0xFFFF6B6B),
            agendaStructure = onSurface,
            // org-time-grid / org-agenda-current-time (LightGoldenrod).
            timeGrid = Color(0xFFEEDD82),
            currentTime = Color(0xFFEEDD82),
        )
    }
}

/** The light palette with the default Material light `onSurface` (S-030 §5.5). */
val LightOrgFaces: OrgFaces = OrgFaces.light()

/** The dark palette with the default Material dark `onSurface` (S-030 §5.5). */
val DarkOrgFaces: OrgFaces = OrgFaces.dark()

/**
 * The palette of the current theme, provided by [AndromacsTheme] (S-030
 * FR-B1). Outside a theme the light palette is used.
 */
val LocalOrgFaces = staticCompositionLocalOf { LightOrgFaces }

/** Grey of the strikethrough face — the same in both themes (S-030 §5.5). */
private val StrikeColor = Color(0xFF808080)

/**
 * Maps an org face to the text style that paints it (S-030 §5.2 FR-B2).
 *
 * The exhaustive `when` keeps the palette in sync with [OrgFace]: a new face
 * cannot compile until it is given a style. The function is pure and never
 * throws — any [level] is clamped into `1..8`.
 *
 * @param face the face to paint
 * @param level heading level `1..8` (`HEADING` only; other faces ignore it)
 */
fun OrgFaces.spanStyle(face: OrgFace, level: Int = 0): SpanStyle = when (face) {
    OrgFace.HEADING -> SpanStyle(
        color = headingLevels[level.coerceIn(1, headingLevels.size) - 1],
        fontWeight = FontWeight.Bold,
    )

    OrgFace.TODO_KEYWORD -> SpanStyle(
        color = todoKeyword,
        fontWeight = FontWeight.Bold,
    )

    OrgFace.DONE_KEYWORD -> SpanStyle(
        color = doneKeyword,
        fontWeight = FontWeight.Bold,
    )

    OrgFace.HEADLINE_DONE -> SpanStyle(color = headlineDone)

    // Inherits fg (S-030 §5.5), bold like Emacs org-tag.
    OrgFace.TAGS -> SpanStyle(fontWeight = FontWeight.Bold)

    OrgFace.TIMESTAMP -> SpanStyle(
        color = timestamp,
        textDecoration = TextDecoration.Underline,
    )

    OrgFace.SPECIAL_KEYWORD -> SpanStyle(color = specialKeyword)

    OrgFace.LINK -> SpanStyle(
        color = link,
        textDecoration = TextDecoration.Underline,
    )

    OrgFace.COMMENT -> SpanStyle(color = comment)

    OrgFace.META_LINE -> SpanStyle(color = metaLine)

    OrgFace.DRAWER -> SpanStyle(color = drawer)

    OrgFace.BLOCK_DELIM -> SpanStyle(color = blockDelim)

    // fg default, grey background.
    OrgFace.BLOCK_BODY -> SpanStyle(background = blockBodyBackground)

    OrgFace.CODE -> SpanStyle(color = code)

    OrgFace.VERBATIM -> SpanStyle(color = verbatim)

    // Only the colour — no bold/decorations (S-033 FR-C2, org-table).
    OrgFace.TABLE -> SpanStyle(color = table)

    // Inherits fg, bold like Emacs org-list-dt.
    OrgFace.LIST_BULLET -> SpanStyle(fontWeight = FontWeight.Bold)

    // Inherits fg (S-030 §5.5).
    OrgFace.PRIORITY -> SpanStyle()

    OrgFace.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)

    OrgFace.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)

    OrgFace.UNDERLINE -> SpanStyle(textDecoration = TextDecoration.Underline)

    OrgFace.STRIKE -> SpanStyle(
        color = StrikeColor,
        textDecoration = TextDecoration.LineThrough,
    )

    OrgFace.WARNING -> SpanStyle(
        color = warning,
        fontWeight = FontWeight.Bold,
    )

    // Agenda-only faces (S-031).
    OrgFace.SCHED -> SpanStyle(color = sched)

    OrgFace.UPCOMING_DEADLINE -> SpanStyle(color = upcomingDeadline)

    OrgFace.AGENDA_STRUCTURE -> SpanStyle(
        color = agendaStructure,
        fontWeight = FontWeight.Bold,
    )

    // Week-view time grid (S-055): a plain colour, no weight — same as
    // `org-time-grid` and its `org-agenda-current-time` heir.
    OrgFace.TIME_GRID -> SpanStyle(color = timeGrid)

    OrgFace.AGENDA_CURRENT_TIME -> SpanStyle(color = currentTime)
}
