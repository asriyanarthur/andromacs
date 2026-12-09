package com.example.andromacs.feature.mx

/**
 * One command of the M-x palette (S-038 FR-M2/FR-M3, T-209; S-049 FR-1).
 *
 * The [id] is the Emacs name of the command (`org-todo`, `widen`…): it is what
 * the journal writes and what the dispatch in the screens matches on.
 * [aliases] are the Russian search words of FR-M5 — the palette matches them
 * as well as the id (FR-M3).
 *
 * @property kind what the command needs to run: a [Kind.HEADING] command is
 *   applied to one headline; a [Kind.FILE] command acts on the whole file,
 *   the buffer or navigates immediately.
 * @property descriptionRes Russian description shown under the id in the list.
 * @property modes the screens where the command is applicable (S-049 FR-1).
 *   This is the single source of the per-mode palettes: a mode's list is
 *   [MxCommands.forMode], not a hand-written list in the screen.
 * @property mxOnly «только M-x» (S-062 FR-4, T-356): the command has NO
 *   keyboard binding on any surface — the keymap↔registry parity test
 *   excludes it from the key-reachable set. Commands with a key (agenda
 *   `t`/`s`/`d`/`RET`/`C-u RET`) keep the default `false`.
 */
data class MxCommand(
    val id: String,
    val kind: Kind,
    val descriptionRes: Int,
    val aliases: List<String> = emptyList(),
    val modes: Set<MxMode>,
    val mxOnly: Boolean = false,
) {

    /** Target of the command: a headline (FR-T) or the whole file (FR-M4). */
    enum class Kind { HEADING, FILE }
}

/**
 * Screens with an M-x palette (S-049 FR-1).
 *
 * The enum is intentionally app-level, not a screen class: the registry is a
 * pure JVM object and must stay testable without Compose (ADR-0009).
 */
enum class MxMode {
    OUTLINE,
    EDITOR,
    AGENDA,
    OCCUR,
    CLOCKTABLE,

    /**
     * Результаты поиска (S-058 FR-8, T-310): только применимые команды —
     * буферы, isearch, помощь. Org- и `occur`-команд нет (у поверхности нет
     * текущего буфера).
     */
    SEARCH,

    /**
     * Просмотр версии файла (S-058 FR-8, T-310): list/switch/kill + помощь,
     * без org-команд и `occur` (read-only снимок).
     */
    VERSION,
}
