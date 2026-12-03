package com.example.andromacs.feature.agenda

import com.example.andromacs.core.parser.AgendaDays
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.core.parser.AgendaSectionData
import com.example.andromacs.core.parser.AgendaTimeOrder
import java.time.LocalDate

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

    /** Day header: DATES view (`dates-day-<date>`) and WEEK (`day-<section>-<date>`). */
    data class DayHeader(
        override val key: String,
        val date: LocalDate,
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
     */
    data class Row(
        override val key: String,
        val entry: AgendaEntry,
        val section: AgendaSection?,
        val timeText: String,
        val timeColumnChars: Int,
    ) : AgendaLayoutItem
}

/**
 * Pure construction of the agenda list order (S-053 FR-1, T-288).
 *
 * Mirrors exactly what [AgendaScreen] rendered before T-289:
 * - DATES: `AgendaUiState.dateGroups` day by day — header + rows in the order
 *   the presentation already fixed (overdue inside today, timed first);
 * - WEEK: sections in the canonical order, day headers inside a section;
 * - LIST: the same sections without day headers;
 * - a collapsed section keeps its header and hides its rows.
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

    /** LazyColumn key of a row — byte-identical to the pre-T-289 render. */
    fun lazyKeyOf(entry: AgendaEntry, section: AgendaSection?): String =
        if (section == null) {
            "dates-${rowKeyOf(entry)}"
        } else {
            "${section.name}-${rowKeyOf(entry)}"
        }

    /**
     * Entry identity of a row key: strips the view/section prefix of
     * [lazyKeyOf], leaving `<filePath>:<startLine>`. File paths may contain
     * `-`, so only the known prefixes are stripped.
     */
    fun identityOf(rowKey: String): String {
        if (rowKey.startsWith("dates-")) return rowKey.removePrefix("dates-")
        for (section in AgendaSection.entries) {
            val prefix = "${section.name}-"
            if (rowKey.startsWith(prefix)) return rowKey.removePrefix(prefix)
        }
        return rowKey
    }

    fun items(state: AgendaUiState): List<AgendaLayoutItem> =
        if (state.viewMode == AgendaViewMode.DATES) {
            datesItems(state)
        } else {
            sectionItems(state)
        }

    /** «Даты» (T-275): only dated groups; no section headers. */
    private fun datesItems(state: AgendaUiState): List<AgendaLayoutItem> {
        val out = ArrayList<AgendaLayoutItem>(state.dateGroups.size * 4)
        for (day in state.dateGroups) {
            val date = day.date ?: continue
            val entries = day.entries
            if (entries.isEmpty()) continue
            val timeChars = entries.maxOfOrNull { timeTextOf(it).length } ?: 0
            out += AgendaLayoutItem.DayHeader(key = "dates-day-$date", date = date)
            for (entry in entries) {
                out += AgendaLayoutItem.Row(
                    key = lazyKeyOf(entry, section = null),
                    entry = entry,
                    section = null,
                    timeText = timeTextOf(entry),
                    timeColumnChars = timeChars,
                )
            }
        }
        return out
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
                        key = lazyKeyOf(entry, section),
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

    /**
     * Time column of a row (S-039 FR-D1): `H:MM`, a range as `H:MM-H:MM`,
     * empty for an untimed entry.
     */
    fun timeTextOf(entry: AgendaEntry): String {
        val start = entry.startTime ?: return ""
        val text = start.hour.toString() + ":" + start.minute.toString().padStart(2, '0')
        val end = entry.endTime ?: return text
        return text + "-" + end.hour.toString() + ":" + end.minute.toString().padStart(2, '0')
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
    ): String? {
        val rows = items.filterIsInstance<AgendaLayoutItem.Row>()
        if (rows.isEmpty()) return null
        if (currentKey == null) return null
        if (rows.any { it.key == currentKey }) return currentKey
        val identity = AgendaLayout.identityOf(currentKey)
        rows.firstOrNull { AgendaLayout.rowKeyOf(it.entry) == identity }?.let { return it.key }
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

    data class MoveResult(val key: String?, val boundary: Boolean)
}
