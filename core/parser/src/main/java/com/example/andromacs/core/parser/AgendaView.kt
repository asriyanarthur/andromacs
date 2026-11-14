package com.example.andromacs.core.parser

/** Agenda view mode selected by the user (T-039). */
enum class AgendaMode {
    TODAY,
    WEEK,
    NO_DATE,
}

/** Sections rendered by the agenda screen (S-007 FR-3, T-039). */
enum class AgendaSection {
    OVERDUE,
    TODAY,
    THIS_WEEK,
    NO_DATE,
}

data class AgendaSectionData(
    val section: AgendaSection,
    val entries: List<AgendaEntry>,
) {
    val count: Int get() = entries.size
}

/**
 * Pure mapping from selected mode to visible sections (T-039).
 *
 * Decisions:
 * - **Today** shows Overdue + Today only — a focused daily view;
 * - **Week** shows Overdue + Today + ThisWeek + NoDate — a full weekly overview,
 *   including undated TODO backlog.
 *
 * Empty sections are omitted so headers/counts only describe actual content;
 * an empty result means the screen shows its empty state.
 */
object AgendaView {

    fun sections(groups: AgendaGroups, mode: AgendaMode): List<AgendaSectionData> {
        val sections = when (mode) {
            AgendaMode.TODAY -> listOf(
                AgendaSectionData(AgendaSection.OVERDUE, groups.overdue),
                AgendaSectionData(AgendaSection.TODAY, groups.today),
            )

            AgendaMode.WEEK -> listOf(
                AgendaSectionData(AgendaSection.OVERDUE, groups.overdue),
                AgendaSectionData(AgendaSection.TODAY, groups.today),
                AgendaSectionData(AgendaSection.THIS_WEEK, groups.thisWeek),
                AgendaSectionData(AgendaSection.NO_DATE, groups.noDate),
            )

            AgendaMode.NO_DATE -> listOf(
                AgendaSectionData(AgendaSection.NO_DATE, groups.noDate),
            )
        }
        return sections.filter { it.entries.isNotEmpty() }
    }
}
