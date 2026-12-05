package com.example.andromacs.feature.agenda

import com.example.andromacs.core.parser.AgendaDateKind
import com.example.andromacs.core.parser.AgendaDays
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.core.parser.AgendaSectionData
import com.example.andromacs.core.parser.AgendaTimeOrder
import com.example.andromacs.core.parser.OrgFace
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/**
 * One visual item of the agenda list (S-053 FR-1, T-288): a day header, a
 * section header or a row. The list is the **single source of row order** —
 * both the `LazyColumn` of [AgendaScreen] and the row cursor walk this list,
 * so rendering and navigation cannot disagree.
 *
 * Keys are exactly the strings the screen used as `LazyColumn` keys before
 * S-053, which keeps item identity (scroll state, recomposition) unchanged.
 */
sealed interface AgendaLayoutItem {

    /** Stable identity of the item in the layout (== LazyColumn key). */
    val key: String

    /**
     * Day header: DATES view (`dates-day-<date>`) and WEEK
     * (`day-<section>-<date>`).
     *
     * [withWeek] — the ISO week tag (`W##`) is printed on the first displayed
     * day of the «Даты» window only, as `org-agenda` does (S-055 FR-W2);
     * [isToday] marks the `org-agenda-date-today` face (bold italic).
     */
    data class DayHeader(
        override val key: String,
        val date: LocalDate,
        val withWeek: Boolean = false,
        val isToday: Boolean = false,
    ) : AgendaLayoutItem

    /** Section header of WEEK/LIST; a collapsed section yields no rows below it. */
    data class SectionHeader(
        override val key: String,
        val section: AgendaSection,
        val count: Int,
        val collapsed: Boolean,
    ) : AgendaLayoutItem

    /**
     * An agenda row. [section] is `null` in the DATES view (there are no
     * sections there, T-275); [timeText]/[timeColumnChars] carry the time
     * column of the group the row belongs to (S-039 FR-D).
     *
     * The week view («Даты», S-055) additionally carries its Emacs columns:
     * [categoryWidth] (window-wide `%-12:c` equivalent), [timeCell]
     * (`" 9:00......"` / `"20:30-21:30"` / empty), [leader] (`Scheduled: `,
     * `Sched.306x: ` …) and the leader's [leaderFace].
     */
    data class Row(
        override val key: String,
        val entry: AgendaEntry,
        val section: AgendaSection?,
        val timeText: String,
        val timeColumnChars: Int,
        val categoryWidth: Int = 0,
        val timeCell: String = "",
        val leader: String = "",
        val leaderFace: OrgFace? = null,
    ) : AgendaLayoutItem

    /**
     * A time-grid hour of the «Даты» week view (S-055 FR-G1):
     * `8:00...... ----------------`. Not a task row — the cursor skips it.
     */
    data class GridHour(
        override val key: String,
        val date: LocalDate,
        val hour: Int,
        val text: String,
    ) : AgendaLayoutItem

    /**
     * The `now` line of the «Даты» week view (S-055 FR-G2):
     * `13:15...... now - - - …`. Not a task row.
     */
    data class NowLine(
        override val key: String,
        val date: LocalDate,
        val text: String,
    ) : AgendaLayoutItem
}

/**
 * Pure construction of the agenda list order (S-053 FR-1, T-288).
 *
 * The rows of every view are built here and nowhere else
 * (`feature/agenda/README.md`): `AgendaScreen` renders this list and the
 * cursor walks it, so rendering and navigation cannot disagree.
 * - DATES: the whole seven-day window of [AgendaPresentation.datesWindow] —
 *   a day header for every day, the overdue rows on today's line in date
 *   order, the `org-agenda` time grid (hour lines + `now`) on today when
 *   today itself has a timed row (S-055);
 * - WEEK: sections in the canonical order, day headers inside a section;
 * - LIST: the same sections without day headers;
 * - a collapsed section keeps its header and hides its rows.
 *
 * [AgendaPresentation.dateGroups] is **not** part of this path: it stays for
 * the empty-state helpers and compatibility, but the rendered order of the
 * «Даты» view is defined by this object only (S-055 review D-4).
 *
 * No Android dependencies: unit-testable and shared with the cursor logic.
 */
object AgendaLayout {

    /** Display order of the sections in WEEK/LIST (matches `AgendaUiState.sections`). */
    val SECTION_ORDER = listOf(
        AgendaSection.OVERDUE,
        AgendaSection.TODAY,
        AgendaSection.THIS_WEEK,
        AgendaSection.NO_DATE,
    )

    /** Entry identity carried by the cursor (`<filePath>:<startLine>`, FR-2/FR-8). */
    fun rowKeyOf(entry: AgendaEntry): String = "${entry.filePath}:${entry.startLine}"

    /**
     * LazyColumn key of a row (D-1, S-053 review 2026-12-03).
     *
     * The Emacs bridge legitimately returns one item **per planned date** of a
     * headline, so the same `file:line` can appear in two days of the DATES
     * view. The key therefore carries the day, otherwise `LazyColumn` throws
     * `Key ... was already used` and the whole list crashes.
     */
    fun lazyKeyOf(
        entry: AgendaEntry,
        section: AgendaSection?,
        day: LocalDate?,
    ): String {
        val prefix = if (section == null) "dates" else section.name
        val dayPart = day?.let { "$it-" }.orEmpty()
        return "$prefix-$dayPart${rowKeyOf(entry)}"
    }

    /** `yyyy-MM-dd-` prefix of [lazyKeyOf]; undated rows have none. */
    private val DAY_PREFIX = Regex("^\\d{4}-\\d{2}-\\d{2}-")

    /**
     * Entry identity of a row key: strips the view/section prefix and the day
     * of [lazyKeyOf], leaving `<filePath>:<startLine>`. File paths may contain
     * `-`, so only the known prefixes and a real date are stripped.
     */
    fun identityOf(rowKey: String): String {
        val rest = when {
            rowKey.startsWith("dates-") -> rowKey.removePrefix("dates-")
            else -> AgendaSection.entries
                .firstOrNull { rowKey.startsWith("${it.name}-") }
                ?.let { rowKey.removePrefix("${it.name}-") }
                ?: return rowKey
        }
        return DAY_PREFIX.replace(rest, "")
    }

    /**
     * Whether the current state renders no list at all (the screen then shows
     * its empty state). Derived from [items] so the empty state and the
     * rendered list can never disagree (S-055 review D-4).
     */
    fun isEmpty(state: AgendaUiState): Boolean = items(state).isEmpty()

    fun items(state: AgendaUiState): List<AgendaLayoutItem> =
        if (state.viewMode == AgendaViewMode.DATES) {
            datesItems(state)
        } else {
            sectionItems(state)
        }

    /**
     * «Даты» — the org-agenda week view (S-055; T-275 for the window rule):
     * every day of the seven-day window gets its header, even an empty one;
     * only the row-bearing days carry tasks. The current day additionally
     * renders the `org-agenda-time-grid` (hour lines) with the `now` line
     * interleaved by time, and the untimed rows below it — but only when the
     * week has timed rows at all (`today require-timed`).
     *
     * Overdue rows are printed on today's line (Emacs), both in the current
     * and in a shifted week; at a shifted window they fall under their own
     * dates when they lie inside it. An empty window yields no items at all,
     * so the screen keeps its empty state.
     */
    private fun datesItems(state: AgendaUiState): List<AgendaLayoutItem> {
        val window = AgendaPresentation.datesWindow(state.today, state.weekOffset)
        val today = state.today
        val currentWeek = state.weekOffset == 0

        val byDate = LinkedHashMap<LocalDate, MutableList<AgendaEntry>>()
        val seen = HashSet<String>()
        val source = state.groups.overdue + state.groups.today +
            state.groups.thisWeek + state.groups.pastBody
        for (entry in source) {
            val due = entry.dueDate ?: continue
            // Emacs prints a past PLANNED row on today's line; a past body
            // timestamp is not a plan, so it stays under its own date and
            // simply falls out of the current window (T-305). In a shifted
            // window every row keeps its own date.
            val planned = entry.dateKind != AgendaDateKind.BODY
            val date = if (currentWeek && planned && due.isBefore(today)) today else due
            if (date !in window) continue
            // The buckets are disjoint by construction, but an engine answer
            // may repeat one `file:line`; a repeated LazyColumn key crashes the
            // list (S-053 review D-1), so a day keeps one row per identity.
            if (!seen.add(date.toString() + "|" + rowKeyOf(entry))) continue
            byDate.getOrPut(date) { mutableListOf() } += entry
        }
        if (byDate.isEmpty()) return emptyList()

        val ordered = byDate.mapValues { (date, entries) ->
            if (currentWeek && date == today) {
                // Overdue rows first on today's line, in DATE order (D-1 of the
                // S-055 review: a timed overdue row must not jump over an
                // untimed one — Emacs keeps the day's rows in date order).
                val (past, own) = entries.partition {
                    it.dateKind != AgendaDateKind.BODY && it.dueDate?.isBefore(today) == true
                }
                past.sortedWith(DATED_ORDER) + AgendaTimeOrder.orderDay(own)
            } else {
                AgendaTimeOrder.orderDay(entries)
            }
        }
        val allRows = window.flatMap { ordered[it].orEmpty() }
        val categoryWidth = AgendaWeekText.categoryWidth(allRows)
        // `require-timed` of `org-agenda-time-grid` is a PER-DAY test (D-2 of
        // the S-055 review): a timed row only opens the grid of its own day, so
        // today's grid appears only when a row OF TODAY is printed with a time
        // (an overdue timed row loses its time, so it opens nothing).
        val todayGrid = currentWeek && ordered[today].orEmpty().any { row ->
            row.startTime != null && row.dueDate == today
        }

        val out = ArrayList<AgendaLayoutItem>(window.size * 6 + allRows.size)
        window.forEachIndexed { index, date ->
            val entries = ordered[date].orEmpty()
            val grid = date == today && todayGrid
            // A day with neither tasks nor the time grid is still printed.
            out += AgendaLayoutItem.DayHeader(
                key = "dates-day-$date",
                date = date,
                withWeek = index == 0,
                isToday = currentWeek && date == today,
            )
            if (grid) {
                // Emacs prints the time of a row on its OWN day only; overdue
                // rows of the today line keep their date order below the grid.
                val (timed, untimed) = entries.partition {
                    it.startTime != null && it.dueDate == date
                }
                out += gridItems(date, categoryWidth, timed, state.now)
                out += rowsOf(untimed, date, categoryWidth)
            } else {
                out += rowsOf(AgendaTimeOrder.orderDay(entries), date, categoryWidth)
            }
        }
        return out
    }

    /**
     * Hour lines of the `org-agenda-time-grid`, the timed rows and the `now`
     * line, merged by time (S-055 FR-G1/G2/G5). At an equal time an agenda
     * row comes before the hour line, as org-agenda sorts them; `now` goes
     * after both.
     */
    private fun gridItems(
        date: LocalDate,
        categoryWidth: Int,
        timed: List<AgendaEntry>,
        now: LocalTime?,
    ): List<AgendaLayoutItem> {
        data class Slot(val time: LocalTime, val rank: Int, val item: AgendaLayoutItem)

        val slots = ArrayList<Slot>(timed.size + AgendaWeekText.GRID_HOURS.size + 1)
        for (entry in timed) {
            val start = entry.startTime ?: continue
            slots += Slot(
                time = start,
                rank = 0,
                item = rowItem(entry, date, categoryWidth),
            )
        }
        for (hour in AgendaWeekText.GRID_HOURS) {
            slots += Slot(
                time = LocalTime.of(hour, 0),
                rank = 1,
                item = AgendaLayoutItem.GridHour(
                    key = "dates-grid-$date-" + hour.toString().padStart(2, '0') + "00",
                    date = date,
                    hour = hour,
                    text = AgendaWeekText.gridLine(
                        categoryWidth,
                        AgendaWeekText.gridCell(hour),
                    ),
                ),
            )
        }
        if (now != null) {
            slots += Slot(
                time = now,
                rank = 2,
                item = AgendaLayoutItem.NowLine(
                    key = "dates-now-$date",
                    date = date,
                    text = AgendaWeekText.nowLine(categoryWidth, AgendaWeekText.nowCell(now)),
                ),
            )
        }
        slots.sortWith(compareBy<Slot> { it.time }.thenBy { it.rank })
        return slots.map { it.item }
    }

    /** Week-view row items of [entries], in the given order. */
    private fun rowsOf(
        entries: List<AgendaEntry>,
        date: LocalDate,
        categoryWidth: Int,
    ): List<AgendaLayoutItem> = entries.map { entry -> rowItem(entry, date, categoryWidth) }

    private fun rowItem(
        entry: AgendaEntry,
        date: LocalDate,
        categoryWidth: Int,
    ): AgendaLayoutItem.Row {
        val leader = AgendaDays.weekLeader(entry, date)
        // Emacs prints the time column only for a row on its OWN day
        // (`current == schedule`); an overdue row shows just its leader — even
        // when the task carries a time (`Sched. 4x:` without `10:00....`).
        val ownDay = entry.dueDate == date
        return AgendaLayoutItem.Row(
            key = lazyKeyOf(entry, section = null, day = date),
            entry = entry,
            section = null,
            timeText = timeTextOf(entry),
            timeColumnChars = 0,
            categoryWidth = categoryWidth,
            timeCell = if (ownDay) AgendaWeekText.timeCell(entry) else "",
            leader = leader?.text.orEmpty(),
            leaderFace = leader?.face,
        )
    }

    /** WEEK/LIST: sections (canonical order), day headers only in WEEK. */
    private fun sectionItems(state: AgendaUiState): List<AgendaLayoutItem> {
        val bySection: Map<AgendaSection, AgendaSectionData> =
            state.sections.associateBy { it.section }
        val out = ArrayList<AgendaLayoutItem>(state.sections.size * 4 + 8)
        val dayHeaders = state.viewMode == AgendaViewMode.WEEK
        for (section in SECTION_ORDER) {
            val data = bySection[section] ?: continue
            if (data.entries.isEmpty()) continue
            val collapsed = section in state.collapsedSections
            out += AgendaLayoutItem.SectionHeader(
                key = "section-$section",
                section = section,
                count = data.count,
                collapsed = collapsed,
            )
            if (collapsed) continue
            // S-039 FR-A3/FR-D: the time column exists only in TODAY/THIS_WEEK.
            val timed = section == AgendaSection.TODAY ||
                section == AgendaSection.THIS_WEEK
            for (day in AgendaDays.group(data.entries)) {
                val entries = if (timed) {
                    AgendaTimeOrder.orderDay(day.entries)
                } else {
                    day.entries
                }
                val date = day.date
                if (date != null && dayHeaders) {
                    out += AgendaLayoutItem.DayHeader(key = "day-$section-$date", date = date)
                }
                val timeChars = if (timed) {
                    entries.maxOfOrNull { timeTextOf(it).length } ?: 0
                } else {
                    0
                }
                for (entry in entries) {
                    out += AgendaLayoutItem.Row(
                        key = lazyKeyOf(entry, section, day = date),
                        entry = entry,
                        section = section,
                        timeText = if (timed) timeTextOf(entry) else "",
                        timeColumnChars = timeChars,
                    )
                }
            }
        }
        return out
    }

    /** Date/file/line order of the overdue rows on today's line (T-275). */
    private val DATED_ORDER: Comparator<AgendaEntry> =
        compareBy<AgendaEntry> { entry -> entry.dueDate }
            .thenBy { entry -> entry.filePath }
            .thenBy { entry -> entry.startLine }

    /**
     * Time column of a row (S-039 FR-D1): `H:MM`, a range as `H:MM-H:MM`,
     * empty for an untimed entry.
     */
    fun timeTextOf(entry: AgendaEntry): String {
        val start = entry.startTime ?: return ""
        return AgendaWeekText.timeRange(start, entry.endTime)
    }
}

/**
 * Cursor movement over the agenda layout (S-053 FR-2/FR-8, T-288).
 *
 * The cursor is a **row key** of the layout, so it survives reloads that only
 * reorder rows; when the row itself is gone (its section changed, the entry
 * became DONE, a filter hid it) it is re-anchored by entry identity and finally
 * clamped by position.
 */
object AgendaCursor {

    /** All row keys of [items], in display order. */
    fun rowKeys(items: List<AgendaLayoutItem>): List<String> =
        items.mapNotNull { (it as? AgendaLayoutItem.Row)?.key }

    /**
     * Moves from [currentKey] by [delta] rows.
     *
     * - no rows → `null`;
     * - `currentKey == null` or unknown → `delta > 0` → first row, else last;
     * - movement stops at the boundaries (no wrap-around, FR-2).
     *
     * `boundary = true` means the cursor did not move although a step was
     * asked (it sits on the first/last row).
     */
    fun move(
        items: List<AgendaLayoutItem>,
        currentKey: String?,
        delta: Int,
    ): MoveResult {
        val keys = rowKeys(items)
        if (keys.isEmpty()) return MoveResult(key = null, boundary = true)
        val index = currentKey?.let { keys.indexOf(it) }?.takeIf { it >= 0 }
            ?: return MoveResult(
                key = if (delta < 0) keys.last() else keys.first(),
                boundary = false,
            )
        if (delta == 0) return MoveResult(key = keys[index], boundary = false)
        val target = index + delta
        val clamped = target.coerceIn(0, keys.lastIndex)
        return MoveResult(key = keys[clamped], boundary = clamped != target)
    }

    /**
     * Re-anchors the cursor after the list was rebuilt (FR-8): keeps
     * [currentKey] while the row exists, else finds the same entry in another
     * section/view by identity, else clamps by [previousIndex].
     */
    fun reanchor(
        items: List<AgendaLayoutItem>,
        currentKey: String?,
        previousIndex: Int,
        currentDate: LocalDate? = null,
    ): String? {
        val rows = items.filterIsInstance<AgendaLayoutItem.Row>()
        if (rows.isEmpty()) return null
        if (currentKey == null) return null
        if (rows.any { it.key == currentKey }) return currentKey
        val identity = AgendaLayout.identityOf(currentKey)
        val sameEntry = rows.filter { AgendaLayout.rowKeyOf(it.entry) == identity }
        // An engine row may be listed once per planned date (D-1): prefer the
        // row of the same day, otherwise the first occurrence of the entry.
        sameEntry.firstOrNull { it.entry.dueDate == currentDate }?.let { return it.key }
        sameEntry.firstOrNull()?.let { return it.key }
        return rows[previousIndex.coerceIn(0, rows.lastIndex)].key
    }

    /** Row index of [key] among rows, or `-1`. */
    fun indexOf(items: List<AgendaLayoutItem>, key: String?): Int {
        if (key == null) return -1
        return rowKeys(items).indexOf(key)
    }

    /** Index of any item (header or row) in [items] — for `LazyListState`. */
    fun itemIndexOf(items: List<AgendaLayoutItem>, key: String?): Int {
        if (key == null) return -1
        return items.indexOfFirst { it.key == key }
    }

    /**
     * Whether a cursor move from [previousKey] to [currentKey] was a single
     * step **by rows** (S-053 FR-9, T-307).
     *
     * The week view interleaves hour lines and the `now` line between rows, so
     * the position in the full item list jumps by more than one even for a
     * neighbouring row. Comparing row ordinals keeps the auto-scroll rule
     * ("follow a moving cursor, not a rebuilt list") intact: entering the
     * screen, switching a view/week/filter or reloading still returns `false`.
     */
    fun isAdjacentRowStep(
        items: List<AgendaLayoutItem>,
        previousKey: String?,
        currentKey: String?,
    ): Boolean {
        if (previousKey == null || currentKey == null) return false
        val previous = indexOf(items, previousKey)
        val current = indexOf(items, currentKey)
        return previous >= 0 && current >= 0 && abs(current - previous) == 1
    }

    /**
     * Whether the screen must scroll the list so [currentKey] stays visible
     * after a cursor move from [previousKey] (S-053 FR-9, T-307).
     *
     * This is the single decision used by `AgendaScreen`'s auto-scroll
     * effect: only a step to a NEIGHBOURING row scrolls. Entering the screen,
     * switching a view/week/filter or reloading the list does not
     * ([previousKey] is forgotten or is not a neighbour of [currentKey]).
     */
    fun shouldScroll(
        items: List<AgendaLayoutItem>,
        previousKey: String?,
        currentKey: String?,
    ): Boolean = isAdjacentRowStep(items, previousKey, currentKey)

    data class MoveResult(val key: String?, val boundary: Boolean)
}
