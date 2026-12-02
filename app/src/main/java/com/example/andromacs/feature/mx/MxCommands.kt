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

    // S-043 FR-9/FR-10 (T-255): the former outline ⋮-menu commands that had no
    // registry entry yet. `org-query` is the «Emacs-запрос…» dialog (engine
    // org-query over the file); `org-version-history` is «История версий»
    // (S-035). Both are FILE commands of `ALL` (the outline palette); the
    // editor/agenda/occur palettes do not show them (no dispatcher there).
    const val ORG_QUERY = "org-query"
    const val ORG_VERSION_HISTORY = "org-version-history"

    // Agenda-only command (S-043 FR-13, T-249): the «?» help button left the
    // agenda chrome — the help screen is reached through M-x now. Lives
    // OUTSIDE `ALL` (the outline palette does not show it), like EDITOR_FILE.
    const val AGENDA_HELP = "agenda-help"

    // Buffer commands (S-041 FR-M1, ред. M54, T-240): occur scans the current
    // buffer, the other three manage the session buffer list (T-238 registry).
    // They are FILE commands of `ALL`; the agenda shows only list-buffers and
    // switch-to-buffer (no current buffer there — OQ-S041-7).
    const val OCCUR = "occur"
    const val LIST_BUFFERS = "list-buffers"
    const val SWITCH_TO_BUFFER = "switch-to-buffer"
    const val KILL_BUFFER = "kill-buffer"

    // Editor-only commands (S-038 FR-E2, ред. M53, T-235): they act on the
    // editor buffer/ViewModel, not on the outline, so they live OUTSIDE
    // `ALL` — the outline palette (29) and the agenda palette (7) do not show
    // them (ред. T-265: the replace pair moved to `FILE`; the four buffer
    // commands of S-041 stay in `ALL`).
    const val SAVE_BUFFER = "save-buffer"
    const val UNDO = "undo"
    const val UNDO_REDO = "undo-redo"

    // S-048 FR-1 (T-279; ред. T-281): `toggle-truncate-lines` toggles the
    // long-line mode (wrap ↔ no wrap + horizontal scroll) of the editor AND
    // the outline rows. A shared FILE command of `ALL` (both palettes show
    // it); the value is persisted in the settings DataStore (FR-3).
    const val TOGGLE_TRUNCATE_LINES = "toggle-truncate-lines"

    // S-043 FR-12 (T-255): `org-time-stamp` (alias `insert-date`) inserts an
    // active `<YYYY-MM-DD Day>` timestamp at the editor cursor. Editor-only
    // (acts on the editor buffer), so it lives OUTSIDE `ALL` like the other
    // EDITOR_FILE entries.
    const val ORG_TIME_STAMP = "org-time-stamp"

    // S-044 FR-R1/FR-R3 (T-256): interactive buffer replacement from the
    // cursor (y/n/!/q). Since T-265 (S-044 FR-R4) the pair is a FILE command
    // of `ALL`: from the outline it opens the editor of the same file at the
    // current view position and shows the input dialog. `replace-string` is an
    // ALIAS of query-replace (S-044 FR-R3: no separate no-confirm command).
    const val QUERY_REPLACE = "query-replace"
    const val QUERY_REPLACE_REGEXP = "query-replace-regexp"

    // S-044 FR-R2/FR-R3 (T-257): project-replace over ALL mirrored org files
    // (dry-run + per-match confirmation, save through the app pipeline). The
    // dispatcher is SHARED: agenda/outline/editor — wherever the mirror is
    // reachable. They are FILE commands of `ALL` (the outline palette shows
    // them), `forEditor` picks them up by id and `forAgenda` gates them on
    // the live callback (FR-T5 pattern).
    const val PROJECT_REPLACE = "project-replace"
    const val PROJECT_QUERY_REPLACE_REGEXP = "project-query-replace-regexp"

    // S-045 FR-C2.1 (T-258): org-clocktable — read-only ASCII-отчёт времени
    // через Emacs-движок (clock/table). Общий диспетчер agenda/outline/editor
    // (диалог scope/block hoisted в AppRoot, сессия activity-scoped); результат
    // живёт в специальном буфере *Clocktable* (буфер-модель S-041).
    const val ORG_CLOCKTABLE = "org-clocktable"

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
            // S-043 FR-5 (T-254): +алиас find (emacs-имя команды поиска).
            aliases = listOf("найти", "поиск", "find"),
        ),
        // S-041 FR-M1 (ред. M54, T-240): команды буферов, по id в группе FILE.
        MxCommand(
            id = KILL_BUFFER,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_kill_buffer,
            aliases = listOf("закрыть буфер", "убить буфер"),
        ),
        MxCommand(
            id = LIST_BUFFERS,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_list_buffers,
            aliases = listOf("буферы", "список буферов"),
        ),
        MxCommand(
            id = OCCUR,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_occur,
            aliases = listOf("оккур", "найти строки", "совпадения"),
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
        // S-045 FR-C2.1 (T-258): отчёт времени org-clocktable — движковая
        // команда («(Emacs)»), общий диспетчер agenda/outline/editor.
        MxCommand(
            id = ORG_CLOCKTABLE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_clocktable,
            aliases = listOf("таблица времени", "клоктебл", "clocktable", "время"),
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
        // S-043 FR-9/FR-10 (T-255): «Emacs-запрос…» из бывшего ⋮-меню outline.
        MxCommand(
            id = ORG_QUERY,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_query,
            aliases = listOf("запрос", "emacs-запрос", "engine-query"),
        ),
        MxCommand(
            id = ORG_SHOW_SUBALL,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_show_suball,
            aliases = listOf("развернуть все"),
        ),
        // S-043 FR-9/FR-10 (T-255): «История версий» из бывшего ⋮-меню outline
        // (S-035); видна только при живом колбэке истории (FR-T5).
        MxCommand(
            id = ORG_VERSION_HISTORY,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_version_history,
            aliases = listOf("версии", "история версий", "versions"),
        ),
        MxCommand(
            id = OUTLINE_HIDE_SUBALL,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_outline_hide_suball,
            aliases = listOf("свернуть все"),
        ),
        // S-044 FR-R2/FR-R3 (T-257): проект-замена по всем файлам зеркала —
        // общий диспетчер agenda/outline/editor (доступ к зеркалу есть везде).
        MxCommand(
            id = PROJECT_QUERY_REPLACE_REGEXP,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_project_query_replace_regexp,
            aliases = listOf("замена в проекте regex", "проект замена regex"),
        ),
        MxCommand(
            id = PROJECT_REPLACE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_project_replace,
            aliases = listOf("замена в проекте", "проект замена"),
        ),
        // S-044 FR-R1/FR-R4 (T-256/T-265): буферная пара — FILE-команды `ALL`.
        // В outline она открывает редактор того же файла на позиции просмотра
        // и показывает диалог «что/чем» (замена остаётся буферной); в редакторе
        // диспетчер прежний.
        MxCommand(
            id = QUERY_REPLACE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_query_replace,
            aliases = listOf("заменить", "замена", "replace-string", "replace"),
        ),
        MxCommand(
            id = QUERY_REPLACE_REGEXP,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_query_replace_regexp,
            aliases = listOf("заменить regex", "замена regex", "replace-regexp"),
        ),
        MxCommand(
            id = SWITCH_TO_BUFFER,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_switch_to_buffer,
            aliases = listOf("переключить буфер", "буфер"),
        ),
        // S-048 FR-1 (T-279; ред. T-281): обрезка длинных строк — общий режим
        // отображения редактора и outline (обе палитры показывают команду).
        MxCommand(
            id = TOGGLE_TRUNCATE_LINES,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_toggle_truncate_lines,
            aliases = listOf("перенос строк", "обрезать строки", "truncate", "wrap"),
        ),
        MxCommand(
            id = WIDEN,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_widen,
            aliases = listOf("весь файл", "расширить"),
        ),
    )

    /** The 30 commands: heading first, then file/navigation (FR-M3; ред. M59, T-258; ред. T-265; ред. S-048/T-281). */
    val ALL: List<MxCommand> = HEADING + FILE

    /**
     * Editor-only FILE commands (S-038 FR-E2, ред. M53, T-235; ред. T-265;
     * ред. S-048/T-281): **4** — `org-time-stamp`, `save-buffer`, `undo`,
     * `undo-redo`. They map to
     * [com.example.andromacs.feature.editor.EditorViewModel] actions
     * (`save`/`undo`/`redo`) and are deliberately NOT part of [ALL]: the
     * outline palette does not show them. The buffer replace pair moved to
     * [FILE] with T-265 (S-044 FR-R4); `toggle-truncate-lines` moved to [FILE]
     * with T-281 (S-048: the outline shows it too).
     */
    val EDITOR_FILE: List<MxCommand> = listOf(
        // S-043 FR-12 (T-255): активный timestamp сегодня в курсор (алиас
        // insert-date — emacs-имя org-time-stamp остаётся id).
        MxCommand(
            id = ORG_TIME_STAMP,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_time_stamp,
            aliases = listOf("дата", "вставить дату", "insert-date", "time-stamp"),
        ),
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
     * Agenda-only FILE commands (S-043 FR-13, T-249), by id. Deliberately NOT
     * part of [ALL]: the outline palette does not show them (pattern of
     * [EDITOR_FILE]).
     */
    val AGENDA_FILE: List<MxCommand> = listOf(
        MxCommand(
            id = AGENDA_HELP,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_agenda_help,
            aliases = listOf("справка", "помощь"),
        ),
    )

    /**
     * The agenda palette (S-038 FR-G2, ред. M47, T-227; ред. M54, T-240;
     * ред. M56, T-249; ред. M59, T-258): only the commands that apply to the
     * agenda. `agenda-help` (S-043 FR-13: the «?» button is gone, help lives in
     * M-x) while [helpAvailable]; `org-capture` while the route exposes its
     * callback ([captureAvailable]); the buffer commands `list-buffers`/
     * `switch-to-buffer` (S-041 FR-M1/M3, OQ-S041-7) while the route exposes
     * theirs ([listBuffersAvailable]/[switchBufferAvailable]) — Emacs `C-x b`
     * works from anywhere; the project-replace pair (S-044 FR-R2/FR-R3, T-257)
     * while the route exposes its dispatcher ([projectReplaceAvailable]);
     * `org-clocktable` (S-045 FR-C2.1, T-258) while the route exposes its
     * dispatcher ([clocktableAvailable]). `occur`/`kill-buffer` are hidden (no
     * current buffer on the agenda), `org-agenda-list` is hidden (the agenda is
     * already open) and the outline heading/file commands do not apply. With
     * every callback present the palette holds **7** commands, by id (FR-M3).
     * Pure, JVM-testable.
     */
    fun forAgenda(
        captureAvailable: Boolean,
        listBuffersAvailable: Boolean = false,
        switchBufferAvailable: Boolean = false,
        helpAvailable: Boolean = true,
        projectReplaceAvailable: Boolean = false,
        clocktableAvailable: Boolean = false,
    ): List<MxCommand> = listOfNotNull(
        if (helpAvailable) AGENDA_FILE.first() else null,
        if (listBuffersAvailable) byId(LIST_BUFFERS) else null,
        if (captureAvailable) byId(ORG_CAPTURE) else null,
        if (clocktableAvailable) byId(ORG_CLOCKTABLE) else null,
        if (projectReplaceAvailable) byId(PROJECT_QUERY_REPLACE_REGEXP) else null,
        if (projectReplaceAvailable) byId(PROJECT_REPLACE) else null,
        if (switchBufferAvailable) byId(SWITCH_TO_BUFFER) else null,
    )

    /**
     * The editor palette (S-038 FR-E2, ред. M53, T-235; ред. T-236; ред. M54,
     * T-240; ред. M57, T-254/T-255; ред. M58, T-256/T-257; ред. M59, T-258;
     * ред. T-265; ред. S-048/T-279; ред. S-048/T-281): **20 commands** — the
     * heading commands that apply to the headline under the cursor
     * (`org-todo`, `org-schedule`, `org-deadline`, `org-id-get-create`) and
     * the file/buffer actions (`isearch-forward`, `kill-buffer`,
     * `list-buffers`, `occur`, `org-clocktable`, `org-time-stamp`,
     * `project-query-replace-regexp`, `project-replace`, `query-replace`,
     * `query-replace-regexp`, `save-buffer`, `switch-to-buffer`,
     * `toggle-truncate-lines`, `undo`, `undo-redo`, `widen`).
     * Order follows FR-M3: heading group first, then
     * file group, each by id. The editor-only entries come from [EDITOR_FILE]
     * (they are not in [ALL]); the buffer commands, `isearch-forward` (S-043
     * FR-5: the inplace find panel over the buffer text), `org-time-stamp`
     * (S-043 FR-12: active timestamp at the cursor), the buffer replace pair
     * (S-044 FR-R1, T-265: now a shared [FILE] entry — the outline opens this
     * editor with it), the project-replace pair (S-044 FR-R2: shared
     * dispatcher over the mirror), `org-clocktable` (S-045 FR-C2.1: shared
     * clocktable dispatcher) and `widen` are the shared/registry entries.
     * Pure, JVM-testable; [forAgenda] is untouched.
     */
    fun forEditor(): List<MxCommand> =
        listOfNotNull(
            byId(ORG_DEADLINE),
            byId(ORG_ID_GET_CREATE),
            byId(ORG_SCHEDULE),
            byId(ORG_TODO),
        ) +
            // Файловая группа по id (FR-M3): общие записи реестра +
            // editor-only EDITOR_FILE, сортировка одна на всю группу.
            (
                listOfNotNull(
                    byId(ISEARCH_FORWARD),
                    byId(KILL_BUFFER),
                    byId(LIST_BUFFERS),
                    byId(OCCUR),
                    byId(ORG_CLOCKTABLE),
                    byId(PROJECT_QUERY_REPLACE_REGEXP),
                    byId(PROJECT_REPLACE),
                    byId(QUERY_REPLACE),
                    byId(QUERY_REPLACE_REGEXP),
                    byId(SWITCH_TO_BUFFER),
                    // S-048 FR-1 (T-279; ред. T-281): общая FILE-запись
                    // (палитра outline показывает её же).
                    byId(TOGGLE_TRUNCATE_LINES),
                    byId(WIDEN),
                ) + EDITOR_FILE
            ).sortedBy { it.id }

    /**
     * The outline quick menu of the right-to-left swipe (S-038 FR-G3, ред. M47,
     * T-227): v1 is the single `isearch-forward` FILE command. Extensible — new
     * commands are appended here without a UI change.
     */
    val QUICK_OUTLINE: List<MxCommand> = listOfNotNull(byId(ISEARCH_FORWARD))

    /**
     * The `*Occur*` palette (S-041 FR-O9 ред. M54 dogfood-2, T-243): **4**
     * commands by id — `isearch-forward` (the inplace find panel over the
     * match texts, FR-O10), `kill-buffer` (kills the `*Occur*` slot),
     * `list-buffers` (opens the left panel) and `switch-to-buffer` (the buffer
     * sheet). The org heading/file commands do not apply (no file/headlines
     * under `*Occur*`) and `occur` itself is hidden (the results are already on
     * screen) — the same «only what applies» rule as [forAgenda]. Pure,
     * JVM-testable; the shared registry entries are reused (the same objects
     * as in [ALL]).
     */
    fun forOccur(): List<MxCommand> = listOfNotNull(
        byId(ISEARCH_FORWARD),
        byId(KILL_BUFFER),
        byId(LIST_BUFFERS),
        byId(SWITCH_TO_BUFFER),
    )

    /**
     * The `*Occur*` quick menu of the right-to-left swipe (S-041 FR-O9 ред. M54
     * dogfood-2, T-243): the same four commands as [forOccur] — the right
     * panel mirrors the FAB palette (pattern S-038 FR-G3, [QUICK_OUTLINE]).
     */
    val QUICK_OCCUR: List<MxCommand> = forOccur()

    /**
     * The `*Clocktable*` palette (S-045 FR-C2.2, T-258): **4** commands by id —
     * `kill-buffer` (kills the `*Clocktable*` slot), `list-buffers` (opens the
     * left panel), `org-clocktable` (a new report replaces the table, US-88)
     * and `switch-to-buffer` (the buffer sheet). The org heading/file commands
     * do not apply (no file/headlines under the report) — the same «only what
     * applies» rule as [forOccur]; isearch is out of v1 scope (the report is a
     * static read-only text). Pure, JVM-testable; the shared registry entries
     * are reused (the same objects as in [ALL]).
     */
    fun forClocktable(): List<MxCommand> = listOfNotNull(
        byId(KILL_BUFFER),
        byId(LIST_BUFFERS),
        byId(ORG_CLOCKTABLE),
        byId(SWITCH_TO_BUFFER),
    )
}
