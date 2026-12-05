package com.example.andromacs.feature.agenda

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.ui.theme.OrgFaces
import com.example.andromacs.ui.theme.spanStyle
import java.time.LocalTime

/**
 * Emacs `org-agenda` week-view cells of the «Даты» agenda (S-055).
 *
 * Pure JVM code — no `MaterialTheme`, no composition — so the exact text,
 * widths and faces are covered by unit tests (`AgendaWeekTextTest`). The
 * format mirrors org 9.8:
 *
 * ```
 * Saturday    5 December 2026
 *                8:00...... ----------------
 *   home:       12:00...... Scheduled:  TODO title          :tag1:tag2:
 *   home:      Sched.306x:  TODO overdue title
 * ```
 *
 * - day header: `org-agenda-format-date-aligned` (`AgendaDays.weekHeader`);
 * - row: `org-agenda-prefix-format` `" %i %-12:c%?-12t% s"` — category padded
 *   to the longest category of the window, then — **only for a timed row** —
 *   the 12-column time cell (Emacs `%?-12t` prints nothing for an untimed
 *   row), then the leader (`org-agenda-scheduled-leaders` /
 *   `org-agenda-deadline-leaders`), keyword, title and tags;
 * - time cell: `%5s` start time, dots for a single time
 *   (`org-agenda-time-grid` trailing string), a `H:MM-H:MM` range without
 *   dots, the cell padded right to [TIME_COLUMN_WIDTH];
 * - grid lines and the `now` line: `org-agenda-add-time-grid-maybe`.
 */
object AgendaWeekText {

    /** Emacs `%?-12t`: width of the time cell, in monospace characters. */
    const val TIME_COLUMN_WIDTH: Int = 12

    /** Emacs `%5s` of the time token (hour may be one digit). */
    const val TIME_TOKEN_WIDTH: Int = 5

    /** `org-agenda-time-grid` trailing string of a single time. */
    const val TIME_DOTS: String = "......"

    /** `org-agenda-time-grid` grid lines (the Emacs default 8:00…20:00). */
    val GRID_HOURS: List<Int> = listOf(8, 10, 12, 14, 16, 18, 20)

    /** `org-agenda-time-grid` fourth item — the dashed rule of a grid line. */
    const val GRID_RULE: String = "----------------"

    /** `org-agenda-current-time-string` — the `now` line tail. */
    const val NOW_TAIL: String =
        "now - - - - - - - - - - - - - - - - - - - - - - - - -"

    /** Colon that follows the category, as in Emacs `category:`. */
    private const val CATEGORY_COLON: String = ":"

    /** One space between the category column and the time/leader column. */
    const val CATEGORY_GAP: String = " "

    /**
     * `H:MM` / `H:MM-H:MM` of a time (or range), no padding, no dots — the one
     * formatter shared by the week cell ([timeCell]) and the WEEK/LIST time
     * column (`AgendaLayout.timeTextOf`, S-055 review D-10).
     */
    fun timeRange(start: LocalTime, end: LocalTime?): String {
        val text = start.hour.toString() + ":" + start.minute.toString().padStart(2, '0')
        if (end == null) return text
        return text + "-" + end.hour + ":" + end.minute.toString().padStart(2, '0')
    }

    /** `H:MM` token of [time] (`%5s`, the hour has no leading zero). */
    fun timeToken(time: LocalTime): String = timeRange(time, null).padStart(TIME_TOKEN_WIDTH)

    /**
     * Time cell of a row (S-055 FR-R2): a single time gets the dots
     * (`" 9:00......"`), a range is `"%5s-H:MM"` without dots
     * (`"20:30-21:30"`). Empty for an untimed row.
     */
    fun timeCell(entry: AgendaEntry): String {
        val start = entry.startTime ?: return ""
        val range = timeRange(start, entry.endTime)
        return if (entry.endTime == null) range.padStart(TIME_TOKEN_WIDTH) + TIME_DOTS else range
    }

    /** Time cell of a grid hour: `" 8:00......"` (S-055 FR-G1). */
    fun gridCell(hour: Int): String = timeToken(LocalTime.of(hour, 0)) + TIME_DOTS

    /** Time cell of the `now` line: `"13:15......"` (S-055 FR-G2). */
    fun nowCell(time: LocalTime): String = timeToken(time) + TIME_DOTS

    /** `category:` of [filePath] — the Emacs `%c` token. */
    fun categoryField(filePath: String): String = AgendaRowText.categoryOf(filePath) + CATEGORY_COLON

    /**
     * Width of the category column (S-055 FR-R1): the longest `category:` of
     * the window. Zero for an empty window (no padding at all).
     */
    fun categoryWidth(entries: List<AgendaEntry>): Int =
        entries.maxOfOrNull { categoryField(it.filePath).length } ?: 0

    /** Left padding of grid/now lines: the category column plus its gap. */
    fun gridIndent(categoryWidth: Int): String = " ".repeat(categoryWidth) + CATEGORY_GAP

    /** Grid line: the category indent, the time cell in 12 columns, the rule. */
    fun gridLine(categoryWidth: Int, cell: String): String =
        gridIndent(categoryWidth) + cell.padEnd(TIME_COLUMN_WIDTH) + GRID_RULE

    /** The `now` line: the category indent, the time cell in 12 columns, `now - …`. */
    fun nowLine(categoryWidth: Int, cell: String): String =
        gridIndent(categoryWidth) + cell.padEnd(TIME_COLUMN_WIDTH) + NOW_TAIL

    /**
     * One «Даты» row (S-055 FR-R1…R5) as an annotated string:
     *
     * `category:` (muted) → one space → time cell in 12 columns (only for a
     * timed row; the SCHED face) → leader (own face; `""` for none) →
     * keyword → `[#A] ` → title with the inline scanner faces → `  :tag1:tag2:`
     * (bold TAGS).
     *
     * @param categoryWidth window-wide width of the category column
     * @param timeCell the built time cell ([timeCell]); empty — no column
     * @param leader the Emacs leader text ([com.example.andromacs.core.parser.AgendaLeader.text]);
     *   `""` for none
     * @param leaderFace the face of [leader]; `null` with an empty leader
     */
    fun row(
        entry: AgendaEntry,
        categoryWidth: Int,
        timeCell: String,
        leader: String,
        leaderFace: OrgFace?,
        faces: OrgFaces,
    ): AnnotatedString = buildAnnotatedString {
        val category = categoryField(entry.filePath)
        append(category)
        addStyle(AgendaRowText.categoryStyle(faces), 0, category.length)
        if (categoryWidth > category.length) append(" ".repeat(categoryWidth - category.length))
        append(CATEGORY_GAP)

        if (timeCell.isNotEmpty()) {
            val start = length
            append(timeCell)
            addStyle(faces.spanStyle(OrgFace.SCHED), start, start + timeCell.length)
            val pad = TIME_COLUMN_WIDTH - timeCell.length
            if (pad > 0) append(" ".repeat(pad))
        }

        if (leader.isNotEmpty()) {
            val start = length
            append(leader)
            if (leaderFace != null) addStyle(faces.spanStyle(leaderFace), start, start + leader.length)
        }

        val keyword = entry.todoKeyword?.takeIf { it.isNotBlank() }
        if (keyword != null) {
            val start = length
            append(keyword)
            append(' ')
            val face = if (entry.isDone) OrgFace.DONE_KEYWORD else OrgFace.TODO_KEYWORD
            addStyle(faces.spanStyle(face), start, start + keyword.length)
        }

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
            if (entry.isDone) addStyle(faces.spanStyle(OrgFace.HEADLINE_DONE), titleStart, titleEnd)
            for (span in AgendaRowText.scanInlineGuarded(title)) {
                val start = titleStart + span.start.coerceIn(0, title.length)
                val end = titleStart + span.end.coerceIn(span.start, title.length)
                if (end > start) addStyle(faces.spanStyle(span.face, span.level), start, end)
            }
        }

        if (entry.tags.isNotEmpty()) {
            append(AgendaRowText.SUFFIX_GAP)
            val tail = AgendaRowText.tagsText(entry.tags)
            val start = length
            append(tail)
            addStyle(faces.spanStyle(OrgFace.TAGS), start, start + tail.length)
        }
    }
}
