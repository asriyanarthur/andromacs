package com.example.andromacs.feature.mx

/**
 * One command of the M-x palette (S-038 FR-M2/FR-M3, T-209).
 *
 * The [id] is the Emacs name of the command (`org-todo`, `widen`…): it is what
 * the journal writes and what the dispatch in the outline screen matches on.
 * [aliases] are the Russian search words of FR-M5 — the palette matches them
 * as well as the id (FR-M3).
 *
 * @property kind what the command needs to run: a [Kind.HEADING] command is
 *   applied to one headline (the narrowing focus or a tapped row, FR-T1/T2);
 *   a [Kind.FILE] command acts on the whole file (or navigates) immediately.
 * @property descriptionRes Russian description shown under the id in the list.
 */
data class MxCommand(
    val id: String,
    val kind: Kind,
    val descriptionRes: Int,
    val aliases: List<String> = emptyList(),
) {

    /** Target of the command: a headline (FR-T) or the whole file (FR-M4). */
    enum class Kind { HEADING, FILE }
}
