package com.example.andromacs.feature.agenda

import com.example.andromacs.core.parser.AgendaDays
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.ui.theme.OrgFaces
import java.util.Locale
import kotlin.math.abs

/**
 * Canonical text of the agenda buffer (S-061 FR-2, T-352): one line per
 * [AgendaLayoutItem], in display order — day headers, section headers, the
 * time-grid/`now` lines AND the task rows. The buffer is the coordinate space
 * of point/mark; its lines are exactly the strings the screen renders, so a
 * region copy (`M-w`) and the tap→offset projection agree with what is shown.
 *
 * Pure JVM: the row text is the same Emacs format [AgendaRowText]/[AgendaWeekText]
 * build (their `.text` is palette-independent — faces only style it), the day
 * headers come from [AgendaDays] and the section titles are injected (the screen
 * resolves them from resources; tests use [defaultSectionTitle]). No Android
 * types, no composition — unit-testable like the row builders.
 */
object AgendaBufferText {

    /**
     * Section titles of the Russian-only app (strings.xml `agenda_overdue`,
     * `agenda_section_today`, `agenda_this_week`, `agenda_no_date`). The screen
     * injects the resolved resources; this default keeps the VM/test path pure.
     */
    fun defaultSectionTitle(section: AgendaSection): String = when (section) {
        AgendaSection.OVERDUE -> "Просрочено"
        AgendaSection.TODAY -> "Сегодня"
        AgendaSection.THIS_WEEK -> "На этой неделе"
        AgendaSection.NO_DATE -> "Без даты"
    }

    /**
     * Display text of one task row — the Emacs format the screen paints and the
     * region copies (S-059 FR-4). DATES uses the week columns ([AgendaWeekText]),
     * WEEK/LIST the plain row ([AgendaRowText]); the time column / tags tail the
     * WEEK/LIST screen draws separately are NOT part of the canonical line (the
     * pre-T-352 `regionText`/isearch corpus excluded them too).
     */
    fun rowText(row: AgendaLayoutItem.Row, state: AgendaUiState): String {
        val faces = OrgFaces.light()
        return if (state.viewMode == AgendaViewMode.DATES) {
            AgendaWeekText.row(
                entry = row.entry,
                categoryWidth = row.categoryWidth,
                timeCell = row.timeCell,
                leader = row.leader,
                leaderFace = row.leaderFace,
                faces = faces,
            ).text
        } else {
            AgendaRowText.row(row.entry, state.today, faces).text
        }
    }

    /** One buffer line per layout item, in display order. */
    fun lines(
        items: List<AgendaLayoutItem>,
        state: AgendaUiState,
        locale: Locale = Locale.getDefault(),
        sectionTitleOf: (AgendaSection) -> String = ::defaultSectionTitle,
    ): List<String> = items.map { item ->
        when (item) {
            is AgendaLayoutItem.DayHeader ->
                if (state.viewMode == AgendaViewMode.DATES) {
                    AgendaDays.weekHeader(item.date, locale, item.withWeek)
                } else {
                    AgendaDays.header(item.date, locale)
                }

            is AgendaLayoutItem.SectionHeader -> {
                val chevron = if (item.collapsed) "▸" else "▾"
                "$chevron ${sectionTitleOf(item.section)} (${item.count})"
            }

            is AgendaLayoutItem.GridHour -> item.text
            is AgendaLayoutItem.NowLine -> item.text
            is AgendaLayoutItem.Row -> rowText(item, state)
        }
    }

    /**
     * Buffer-line indices of the task rows (no headers/grid), in display order.
     * The isearch corpus (S-058) and the initial point (S-053 FR-9) walk these;
     * the auto-scroll rule (T-307) compares their ordinals.
     */
    fun rowLineIndices(items: List<AgendaLayoutItem>): List<Int> =
        items.mapIndexedNotNull { index, item ->
            if (item is AgendaLayoutItem.Row) index else null
        }

    /**
     * Whether the auto-scroll must follow point from [prevLine] to [curLine]
     * (S-053 FR-9 / T-307, projected to the buffer by T-352): a step to a
     * NEIGHBOURING task row (ordinals differ by 1 — the «Даты» grid lines
     * between rows do not break adjacency) OR a single buffer-line step
     * (onto/off a header). A rebuild/enter resets the previous point upstream,
     * so a jump of the list never scrolls. Pure — JVM-tested.
     */
    fun shouldFollow(
        prevLine: Int,
        curLine: Int,
        prevRowOrdinal: Int,
        curRowOrdinal: Int,
    ): Boolean =
        (prevRowOrdinal >= 0 && curRowOrdinal >= 0 &&
            abs(curRowOrdinal - prevRowOrdinal) == 1) ||
            abs(curLine - prevLine) == 1
}