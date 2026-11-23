package com.example.andromacs.feature.mx

import com.example.andromacs.R
import com.example.andromacs.core.parser.FuzzyMatch

/**
 * The command registry of the M-x palette (S-038 FR-M3/FR-M5, T-209).
 *
 * `ALL` is a plain list in the order «heading commands, then file/navigation
 * commands, each group by id» (FR-M3): an empty query returns it untouched, so
 * the palette shows a stable order. New commands are appended by putting them
 * into [HEADING]/[FILE] — the dispatch in the outline screen already matches on
 * the id (`org-schedule`/`org-deadline` arrived with T-210).
 *
 * The ids are the Emacs names; the Russian aliases of FR-M5 make the palette
 * searchable by meaning, not only by the `org-` spell.
 */
object MxCommands {

    const val ORG_TODO = "org-todo"
    const val ORG_CLOCK_IN = "org-clock-in"
    const val ORG_CLOCK_OUT = "org-clock-out"
    const val ORG_REFILE = "org-refile"
    const val ORG_SET_PROPERTY = "org-set-property"
    const val ORG_NARROW_TO_SUBTREE = "org-narrow-to-subtree"
    const val ORG_CYCLE = "org-cycle"
    const val ORG_DEADLINE = "org-deadline"
    const val ORG_ID_GET_CREATE = "org-id-get-create"
    const val ORG_SCHEDULE = "org-schedule"
    const val OUTLINE_HIDE_SUBALL = "outline-hide-suball"
    const val ORG_SHOW_SUBALL = "org-show-suball"
    const val WIDEN = "widen"
    const val ISEARCH_FORWARD = "isearch-forward"
    const val ORG_MATCH_SPARSE_TREE = "org-match-sparse-tree"
    const val ORG_AGENDA_LIST = "org-agenda-list"
    const val ORG_CAPTURE = "org-capture"
    const val ORG_EXPORT = "org-export"

    // Editor-only commands (S-038 FR-E2, ред. M53, T-235): they act on the
    // editor buffer/ViewModel, not on the outline, so they live OUTSIDE
    // `ALL` — the outline palette (18) and the agenda palette (1) are unchanged.
    const val SAVE_BUFFER = "save-buffer"
    const val UNDO = "undo"
    const val UNDO_REDO = "undo-redo"

    /** Commands that need a target headline (FR-T1/FR-T2), by id. */
    val HEADING: List<MxCommand> = listOf(
        MxCommand(
            id = ORG_CLOCK_IN,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_clock_in,
            aliases = listOf("отсчёт", "таймер"),
        ),
        MxCommand(
            id = ORG_CYCLE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_cycle,
            aliases = listOf("свернуть поддерево"),
        ),
        MxCommand(
            id = ORG_DEADLINE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_deadline,
            aliases = listOf("срок", "дедлайн"),
        ),
        // T-236 (S-009 §18 FR-ID7): UUID-свойство :ID: заголовка — только при
        // отсутствии (существующий не перезаписывается).
        MxCommand(
            id = ORG_ID_GET_CREATE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_id_get_create,
            aliases = listOf("ид", "идентификатор", "айди"),
        ),
        MxCommand(
            id = ORG_NARROW_TO_SUBTREE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_narrow_to_subtree,
            aliases = listOf("сузить", "фокус"),
        ),
        MxCommand(
            id = ORG_REFILE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_refile,
            aliases = listOf("перенести"),
        ),
        MxCommand(
            id = ORG_SCHEDULE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_schedule,
            aliases = listOf("запланировать", "расписание"),
        ),
        MxCommand(
            id = ORG_SET_PROPERTY,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_set_property,
            aliases = listOf("свойства"),
        ),
        MxCommand(
            id = ORG_TODO,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_todo,
            aliases = listOf("статус", "пометить"),
        ),
    )

    /** Commands that act on the whole file or navigate, by id. */
    val FILE: List<MxCommand> = listOf(
        MxCommand(
            id = ISEARCH_FORWARD,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_isearch_forward,
            aliases = listOf("найти", "поиск"),
        ),
        MxCommand(
            id = ORG_AGENDA_LIST,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_agenda_list,
            aliases = listOf("повестка", "агенда"),
        ),
        MxCommand(
            id = ORG_CAPTURE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_capture,
            aliases = listOf("захват", "заметка"),
        ),
        MxCommand(
            id = ORG_CLOCK_OUT,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_clock_out,
            aliases = listOf("отсчёт", "таймер"),
        ),
        // T-096 (S-016 US-23): экспорт по правилам Org (ox-html/ox-ascii) —
        // нативного экспорта нет, поэтому команда движковая («(Emacs)»).
        MxCommand(
            id = ORG_EXPORT,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_export,
            aliases = listOf("экспорт", "html", "сохранить как"),
        ),
        MxCommand(
            id = ORG_MATCH_SPARSE_TREE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_match_sparse_tree,
            aliases = listOf("фильтр"),
        ),
        MxCommand(
            id = ORG_SHOW_SUBALL,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_show_suball,
            aliases = listOf("развернуть все"),
        ),
        MxCommand(
            id = OUTLINE_HIDE_SUBALL,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_outline_hide_suball,
            aliases = listOf("свернуть все"),
        ),
        MxCommand(
            id = WIDEN,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_widen,
            aliases = listOf("весь файл", "расширить"),
        ),
    )

    /** The 18 commands: heading first, then file/navigation (FR-M3). */
    val ALL: List<MxCommand> = HEADING + FILE

    /**
     * Editor-only FILE commands (S-038 FR-E2, ред. M53, T-235), by id. They
     * map to [com.example.andromacs.feature.editor.EditorViewModel] actions
     * (`save`/`undo`/`redo`) and are deliberately NOT part of [ALL]: the
     * outline palette does not show them.
     */
    val EDITOR_FILE: List<MxCommand> = listOf(
        MxCommand(
            id = SAVE_BUFFER,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_save_buffer,
            aliases = listOf("сохранить"),
        ),
        MxCommand(
            id = UNDO,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_undo,
            aliases = listOf("отменить", "отмена"),
        ),
        MxCommand(
            id = UNDO_REDO,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_undo_redo,
            aliases = listOf("повторить", "вернуть"),
        ),
    )

    /**
     * Commands of [all] matching [query] (FR-M3): fuzzy over the id **and** the
     * aliases, best score first. An empty query returns [all] in its order.
     */
    fun filter(all: List<MxCommand>, query: String): List<MxCommand> =
        FuzzyMatch.rank(all, query.trim()) { command ->
            listOf(command.id) + command.aliases
        }

    /** The command with [id], or `null` for an unknown id. */
    fun byId(id: String): MxCommand? = ALL.firstOrNull { command -> command.id == id }

    /**
     * The agenda palette (S-038 FR-G2, ред. M47, T-227): only the commands that
     * apply to the agenda. From the v1 registry that is `org-capture`, and only
     * while the route exposes its callback ([captureAvailable]); otherwise the
     * palette is empty (the handle strip stays). `org-agenda-list` is hidden
     * (the agenda is already open) and the outline heading/file commands do not
     * apply. Pure, JVM-testable.
     */
    fun forAgenda(captureAvailable: Boolean): List<MxCommand> =
        if (captureAvailable) listOfNotNull(byId(ORG_CAPTURE)) else emptyList()

    /**
     * The editor palette (S-038 FR-E2, ред. M53, T-235; ред. T-236): **8
     * commands** — the heading commands that apply to the headline under the
     * cursor (`org-todo`, `org-schedule`, `org-deadline`, `org-id-get-create`)
     * and the buffer actions (`save-buffer`, `undo`, `undo-redo`, `widen`).
     * Order follows FR-M3: heading group first, then file group, each by id.
     * The editor-only entries come from [EDITOR_FILE] (they are not in [ALL]);
     * `widen` is the shared registry entry. Pure, JVM-testable; [forAgenda] is
     * untouched.
     */
    fun forEditor(): List<MxCommand> =
        listOfNotNull(
            byId(ORG_DEADLINE),
            byId(ORG_ID_GET_CREATE),
            byId(ORG_SCHEDULE),
            byId(ORG_TODO),
        ) +
            EDITOR_FILE +
            listOfNotNull(byId(WIDEN))

    /**
     * The outline quick menu of the right-to-left swipe (S-038 FR-G3, ред. M47,
     * T-227): v1 is the single `isearch-forward` FILE command. Extensible — new
     * commands are appended here without a UI change.
     */
    val QUICK_OUTLINE: List<MxCommand> = listOfNotNull(byId(ISEARCH_FORWARD))
}
