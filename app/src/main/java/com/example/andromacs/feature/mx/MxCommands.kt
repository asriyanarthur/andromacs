package com.example.andromacs.feature.mx

import com.example.andromacs.R
import com.example.andromacs.core.parser.FuzzyMatch

/**
 * The command registry of the M-x palette (S-038 FR-M3/FR-M5, T-209;
 * S-049 FR-1/FR-2).
 *
 * [REGISTRY] is the only list of commands: one entry per Emacs id with the
 * modes where it applies. A mode's palette is a pure filter
 * ([forMode]) — the screens no longer keep hand-written command lists.
 * The order is canonical everywhere: heading commands first, then
 * file/buffer commands, each group by id (FR-M3).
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
    const val ORG_GLOBAL_CYCLE = "org-global-cycle"
    const val ORG_DEADLINE = "org-deadline"
    const val ORG_ID_GET_CREATE = "org-id-get-create"
    const val ORG_OPEN_AT_POINT = "org-open-at-point"
    const val ORG_COPY_SUBTREE = "org-copy-subtree"
    const val ORG_CUT_SUBTREE = "org-cut-subtree"
    const val ORG_MOVE_SUBTREE_UP = "org-move-subtree-up"
    const val ORG_MOVE_SUBTREE_DOWN = "org-move-subtree-down"
    const val ORG_SCHEDULE = "org-schedule"
    const val OUTLINE_HIDE_SUBALL = "outline-hide-suball"
    const val ORG_SHOW_SUBALL = "org-show-suball"
    const val WIDEN = "widen"
    const val ISEARCH_FORWARD = "isearch-forward"
    const val ORG_MATCH_SPARSE_TREE = "org-match-sparse-tree"
    const val ORG_AGENDA_LIST = "org-agenda-list"
    const val ORG_CAPTURE = "org-capture"
    const val ORG_EXPORT = "org-export"
    const val ORG_QUERY = "org-query"
    const val ORG_VERSION_HISTORY = "org-version-history"

    // Agenda-only command (S-043 FR-13, T-249): the «?» help button left the
    // agenda chrome — the help screen is reached through M-x now.
    const val AGENDA_HELP = "agenda-help"

    // S-062 FR-1/FR-2/FR-4 (T-355/T-356): agenda keymap commands acting on the
    // row under point (Emacs org-agenda names). `s`/`d` open the planning
    // picker, RET opens the row; the pending-row org-schedule/org-deadline
    // stay «только M-x» (mxOnly). C-u RET dispatches ORG_NARROW_TO_SUBTREE.
    const val ORG_AGENDA_SCHEDULE = "org-agenda-schedule"
    const val ORG_AGENDA_DEADLINE = "org-agenda-deadline"
    const val ORG_AGENDA_OPEN = "org-agenda-open"

    // Buffer commands (S-041 FR-M1, ред. M54, T-240): occur scans the current
    // buffer, the other three manage the session buffer list (T-238 registry).
    const val OCCUR = "occur"
    const val LIST_BUFFERS = "list-buffers"
    const val SWITCH_TO_BUFFER = "switch-to-buffer"
    const val KILL_BUFFER = "kill-buffer"

    // S-065 FR-1 (T-368): occur-edit of `*Occur*` — Emacs-имена replace.el.
    // Все четыре имеют клавиши (e / C-c C-c / C-c C-k; `C-c C-c` в read-only —
    // goto-occurrence, mode-зависимый паритет), режим — только OCCUR.
    const val OCCUR_EDIT_MODE = "occur-edit-mode"
    const val OCCUR_CEASE_EDIT = "occur-cease-edit"
    const val OCCUR_ABORT_EDIT = "occur-abort-edit"
    const val OCCUR_MODE_GOTO_OCCURRENCE = "occur-mode-goto-occurrence"

    // Editor-only commands (S-038 FR-E2, ред. M53, T-235): they act on the
    // editor buffer/ViewModel, not on the outline.
    const val SAVE_BUFFER = "save-buffer"
    const val UNDO = "undo"
    const val UNDO_REDO = "undo-redo"

    // T-399 (dogfood T-398 п.3): buffer-boundary motions через M-x — тот же
    // путь, что клавишные `M-<`/`M->` (S-047 FR-4). Софт-клавиатуры не могут
    // послать `Alt+Shift+,` (UEWK отправляет `<` текстом без keycode), а
    // M-x работает с любой клавиатуры.
    const val BEGINNING_OF_BUFFER = "beginning-of-buffer"
    const val END_OF_BUFFER = "end-of-buffer"

    // S-048 FR-1 (T-279; ред. T-281): `toggle-truncate-lines` toggles the
    // long-line mode (wrap ↔ no wrap + horizontal scroll) of the editor AND
    // the outline rows. A shared FILE command of the outline/editor palettes.
    const val TOGGLE_TRUNCATE_LINES = "toggle-truncate-lines"

    // S-043 FR-12 (T-255): `org-time-stamp` (alias `insert-date`) inserts an
    // active `<YYYY-MM-DD Day>` timestamp at the editor cursor.
    const val ORG_TIME_STAMP = "org-time-stamp"

    // S-059 FR-2/FR-4/FR-5/FR-6 (T-314): mark/region и kill-ring редактора —
    // запасной вход в M-x (Emacs-имена команд). Регистр/id — Emacs.
    const val SET_MARK_COMMAND = "set-mark-command"
    const val KILL_RING_SAVE = "kill-ring-save"
    const val YANK = "yank"
    const val YANK_POP = "yank-pop"

    // S-064 FR-8 (T-363): multiple-cursors — Emacs-имена пакета. Четыре
    // маркирующие команды имеют клавиши (P-009 §3.2); mc/keyboard-quit и
    // multiple-cursors-mode биндятся в режиме MC; mark-next/previous-lines —
    // только M-x (безрегионный путь C->/C-<).
    const val MC_EDIT_LINES = "mc/edit-lines"
    const val MC_MARK_NEXT = "mc/mark-next-like-this"
    const val MC_MARK_PREVIOUS = "mc/mark-previous-like-this"
    const val MC_MARK_ALL = "mc/mark-all-like-this"
    const val MC_KEYBOARD_QUIT = "mc/keyboard-quit"
    const val MC_MODE = "multiple-cursors-mode"
    const val MC_MARK_NEXT_LINES = "mc/mark-next-lines"
    const val MC_MARK_PREVIOUS_LINES = "mc/mark-previous-lines"

    // S-044 FR-R1/FR-R3 (T-256; ред. T-265): interactive buffer replacement
    // from the cursor. `replace-string` is an ALIAS of query-replace.
    const val QUERY_REPLACE = "query-replace"
    const val QUERY_REPLACE_REGEXP = "query-replace-regexp"

    // S-044 FR-R2/FR-R3 (T-257): project-replace over ALL mirrored org files.
    // The dispatcher is shared by outline/agenda/editor (and, after S-049, the
    // buffer screens occur/clocktable).
    const val PROJECT_REPLACE = "project-replace"
    const val PROJECT_QUERY_REPLACE_REGEXP = "project-query-replace-regexp"

    // S-045 FR-C2.1 (T-258): org-clocktable — read-only ASCII-отчёт времени
    // через Emacs-движок (clock/table). Shared dispatcher.
    const val ORG_CLOCKTABLE = "org-clocktable"

    // ------------------------------------------------------------------
    // Mode sets (S-049 FR-1). Keep them named after the current composition;
    // widening a mode set is a deliberate task, not an accident.
    // ------------------------------------------------------------------
    private val EDITOR_STRUCTURE = setOf(MxMode.EDITOR)
    private val EDITOR_BUFFER = setOf(MxMode.EDITOR)
    private val EDITOR_AGENDA = setOf(MxMode.EDITOR, MxMode.AGENDA)
    /**
     * Screens with a current buffer (S-049 FR-1): `kill-buffer` needs one, so
     * the agenda is excluded. S-058 FR-8 (T-310) adds the read-only buffer
     * screens — they show the buffer of their snapshot too.
     */
    private val BUFFER_MODES = setOf(
        MxMode.EDITOR,
        MxMode.OCCUR,
        MxMode.CLOCKTABLE,
        MxMode.SEARCH,
        MxMode.VERSION,
    )
    /**
     * Buffer-management commands shared by every surface that shows a list
     * (S-058 FR-8, T-310): list/switch/kill-buffer on all six list screens.
     */
    private val LIST_MODES = setOf(
        MxMode.EDITOR,
        MxMode.AGENDA,
        MxMode.OCCUR,
        MxMode.CLOCKTABLE,
        MxMode.SEARCH,
        MxMode.VERSION,
    )

    /**
     * The five pre-S-058 screens where the global commands apply. Deliberately
     * NOT `MxMode.entries`: the read-only SEARCH/VERSION palettes must not
     * grow org commands or `occur` (S-058 FR-8), they only get the explicit
     * buffer commands below.
     */
    private val ALL_MODES = setOf(
        MxMode.EDITOR,
        MxMode.AGENDA,
        MxMode.OCCUR,
        MxMode.CLOCKTABLE,
    )

    /**
     * Canonical order (FR-M3): heading group first, then file/buffer group,
     * each group by id. Every mode uses the same comparator.
     */
    private val CANONICAL_ORDER: Comparator<MxCommand> =
        compareBy({ command -> command.kind }, { command -> command.id })

    /** One entry per command: id, kind, description, aliases, modes. */
    val REGISTRY: List<MxCommand> = listOf(
        // ---- HEADING (target headline) ---------------------------------
        // S-062 (T-355): `s`/`d` повестки — планирование строки под point.
        MxCommand(
            id = ORG_AGENDA_DEADLINE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_agenda_deadline,
            aliases = listOf("срок", "дедлайн", "дедлайн повестки"),
            modes = setOf(MxMode.AGENDA),
        ),
        MxCommand(
            id = ORG_AGENDA_SCHEDULE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_agenda_schedule,
            aliases = listOf("запланировать", "расписание", "планирование повестки"),
            modes = setOf(MxMode.AGENDA),
        ),
        MxCommand(
            id = ORG_CLOCK_IN,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_clock_in,
            aliases = listOf("отсчёт", "таймер"),
            modes = EDITOR_AGENDA,
            // S-062 FR-4 (T-356): клавиши нет ни на одной поверхности.
            mxOnly = true,
        ),
        // T-388 (S-066 FR-13, ADR-0027 §5): the explicit subtree commands —
        // the only way a subtree, folded or not, is copied, cut or moved.
        MxCommand(
            id = ORG_COPY_SUBTREE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_copy_subtree,
            aliases = listOf("копировать поддерево", "поддерево"),
            modes = EDITOR_STRUCTURE,
            mxOnly = true,
        ),
        MxCommand(
            id = ORG_CUT_SUBTREE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_cut_subtree,
            aliases = listOf("вырезать поддерево", "удалить поддерево"),
            modes = EDITOR_STRUCTURE,
            mxOnly = true,
        ),
        MxCommand(
            id = ORG_CYCLE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_cycle,
            aliases = listOf("свернуть поддерево"),
            modes = EDITOR_STRUCTURE,
        ),
        // T-388 (S-066 FR-3): Shift+Tab — глобальный цикл: всё свёрнуто →
        // развернуть; иначе — свернуть каждый родитель текущего parse.
        MxCommand(
            id = ORG_GLOBAL_CYCLE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_global_cycle,
            aliases = listOf("глобальный цикл", "свернуть развернуть все"),
            modes = EDITOR_STRUCTURE,
        ),
        MxCommand(
            id = ORG_DEADLINE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_deadline,
            aliases = listOf("срок", "дедлайн"),
            modes = EDITOR_AGENDA,
            // S-062 FR-4: pending-row вариант без клавиши (`d` повестки —
            // org-agenda-deadline на строке под point).
            mxOnly = true,
        ),
        // T-236 (S-009 §18 FR-ID7): UUID-свойство :ID: заголовка — только при
        // отсутствии (существующий не перезаписывается).
        MxCommand(
            id = ORG_ID_GET_CREATE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_id_get_create,
            aliases = listOf("ид", "идентификатор", "айди"),
            modes = EDITOR_AGENDA,
            mxOnly = true, // S-062 FR-4: клавиши нет.
        ),
        MxCommand(
            id = ORG_MOVE_SUBTREE_DOWN,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_move_subtree_down,
            aliases = listOf("поддерево вниз", "вниз"),
            modes = EDITOR_STRUCTURE,
            mxOnly = true,
        ),
        MxCommand(
            id = ORG_MOVE_SUBTREE_UP,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_move_subtree_up,
            aliases = listOf("поддерево вверх", "вверх"),
            modes = EDITOR_STRUCTURE,
            mxOnly = true,
        ),
        MxCommand(
            id = ORG_NARROW_TO_SUBTREE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_narrow_to_subtree,
            aliases = listOf("сузить", "фокус"),
            modes = EDITOR_AGENDA,
        ),
        // T-388 (S-066 FR-6): the Org link under point, resolved against the
        // live buffer — the native long-press of the field stays untouched.
        MxCommand(
            id = ORG_OPEN_AT_POINT,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_open_at_point,
            aliases = listOf("ссылка", "открыть ссылку", "перейти"),
            modes = EDITOR_STRUCTURE,
        ),
        MxCommand(
            id = ORG_REFILE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_refile,
            aliases = listOf("перенести"),
            modes = EDITOR_AGENDA,
            mxOnly = true, // S-062 FR-4: клавиши нет.
        ),
        MxCommand(
            id = ORG_SCHEDULE,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_schedule,
            aliases = listOf("запланировать", "расписание"),
            modes = EDITOR_AGENDA,
            // S-062 FR-4: pending-row вариант без клавиши (`s` повестки —
            // org-agenda-schedule на строке под point).
            mxOnly = true,
        ),
        MxCommand(
            id = ORG_SET_PROPERTY,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_set_property,
            aliases = listOf("свойства"),
            modes = EDITOR_AGENDA,
            mxOnly = true, // S-062 FR-4: клавиши нет.
        ),
        MxCommand(
            id = ORG_TODO,
            kind = MxCommand.Kind.HEADING,
            descriptionRes = R.string.mx_desc_org_todo,
            aliases = listOf("статус", "пометить"),
            modes = EDITOR_AGENDA,
        ),

        // ---- FILE / buffer ---------------------------------------------
        MxCommand(
            id = ISEARCH_FORWARD,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_isearch_forward,
            // S-043 FR-5 (T-254): +алиас find (emacs-имя команды поиска).
            // S-052: +*Clocktable* (панель поиска по отчёту).
            aliases = listOf("найти", "поиск", "find"),
            // S-058 FR-8 (T-310): isearch есть и на поиске/версии; FR-5
            // (T-312) — и на повестке (литеральный поиск по строкам).
            modes = setOf(
                        MxMode.EDITOR,
                MxMode.AGENDA,
                MxMode.OCCUR,
                MxMode.CLOCKTABLE,
                MxMode.SEARCH,
                MxMode.VERSION,
            ),
        ),
        MxCommand(
            id = KILL_BUFFER,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_kill_buffer,
            aliases = listOf("закрыть буфер", "убить буфер"),
            modes = LIST_MODES,
        ),
        MxCommand(
            id = LIST_BUFFERS,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_list_buffers,
            aliases = listOf("буферы", "список буферов"),
            // S-058 FR-8 (T-310): список буферов есть и на поиске/версии.
            modes = LIST_MODES,
        ),
        // S-049 FR-4: global navigation/action commands are available in the
        // buffer screens too; the screen hides them while its callback is null.
        MxCommand(
            id = ORG_AGENDA_LIST,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_agenda_list,
            aliases = listOf("повестка", "агенда"),
            modes = setOf(
                        MxMode.EDITOR,
                MxMode.OCCUR,
                MxMode.CLOCKTABLE,
            ),
        ),
        MxCommand(
            id = OCCUR,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_occur,
            aliases = listOf("оккур", "найти строки", "совпадения"),
            modes = EDITOR_BUFFER,
        ),
        MxCommand(
            id = ORG_CAPTURE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_capture,
            aliases = listOf("захват", "заметка"),
            modes = setOf(
                        MxMode.EDITOR,
                MxMode.AGENDA,
                MxMode.OCCUR,
                MxMode.CLOCKTABLE,
            ),
        ),
        MxCommand(
            id = ORG_CLOCK_OUT,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_clock_out,
            aliases = listOf("отсчёт", "таймер"),
            modes = ALL_MODES,
        ),
        // S-045 FR-C2.1 (T-258): отчёт времени org-clocktable — движковая
        // команда («(Emacs)»), общий диспетчер agenda/outline/editor.
        MxCommand(
            id = ORG_CLOCKTABLE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_clocktable,
            aliases = listOf("таблица времени", "клоктебл", "clocktable", "время"),
            modes = setOf(
                        MxMode.EDITOR,
                MxMode.AGENDA,
                MxMode.OCCUR,
                MxMode.CLOCKTABLE,
            ),
        ),
        // T-096 (S-016 US-23): экспорт по правилам Org (ox-html/ox-ascii) —
        // нативного экспорта нет, поэтому команда движковая («(Emacs)»).
        MxCommand(
            id = ORG_EXPORT,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_export,
            aliases = listOf("экспорт", "html", "сохранить как"),
            modes = EDITOR_BUFFER,
        ),
        MxCommand(
            id = ORG_MATCH_SPARSE_TREE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_match_sparse_tree,
            aliases = listOf("фильтр"),
            modes = EDITOR_STRUCTURE,
        ),
        // S-043 FR-9/FR-10 (T-255): «Emacs-запрос…» из бывшего ⋮-меню outline.
        MxCommand(
            id = ORG_QUERY,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_query,
            aliases = listOf("запрос", "emacs-запрос", "engine-query"),
            modes = EDITOR_STRUCTURE,
        ),
        MxCommand(
            id = ORG_SHOW_SUBALL,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_show_suball,
            aliases = listOf("развернуть все"),
            modes = EDITOR_STRUCTURE,
        ),
        // S-043 FR-9/FR-10 (T-255): «История версий» из бывшего ⋮-меню outline
        // (S-035); видна только при живом колбэке истории (FR-T5).
        MxCommand(
            id = ORG_VERSION_HISTORY,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_version_history,
            aliases = listOf("версии", "история версий", "versions"),
            modes = EDITOR_BUFFER,
        ),
        MxCommand(
            id = OUTLINE_HIDE_SUBALL,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_outline_hide_suball,
            aliases = listOf("свернуть все"),
            modes = EDITOR_STRUCTURE,
        ),
        // S-044 FR-R2/FR-R3 (T-257): проект-замена по всем файлам зеркала —
        // общий диспетчер agenda/outline/editor (доступ к зеркалу есть везде).
        MxCommand(
            id = PROJECT_QUERY_REPLACE_REGEXP,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_project_query_replace_regexp,
            aliases = listOf("замена в проекте regex", "проект замена regex"),
            modes = ALL_MODES,
        ),
        MxCommand(
            id = PROJECT_REPLACE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_project_replace,
            aliases = listOf("замена в проекте", "проект замена"),
            modes = ALL_MODES,
        ),
        // S-044 FR-R1/FR-R4 (T-256/T-265): буферная пара — FILE-команды
        // outline/editor. В outline она открывает редактор того же файла.
        MxCommand(
            id = QUERY_REPLACE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_query_replace,
            aliases = listOf("заменить", "замена", "replace-string", "replace"),
            modes = EDITOR_BUFFER,
        ),
        MxCommand(
            id = QUERY_REPLACE_REGEXP,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_query_replace_regexp,
            aliases = listOf("заменить regex", "замена regex", "replace-regexp"),
            modes = EDITOR_BUFFER,
        ),
        MxCommand(
            id = SWITCH_TO_BUFFER,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_switch_to_buffer,
            aliases = listOf("переключить буфер", "буфер"),
            modes = LIST_MODES,
        ),
        // S-048 FR-1 (T-279; ред. T-281): обрезка длинных строк — общий режим
        // отображения редактора и outline (обе палитры показывают команду).
        MxCommand(
            id = TOGGLE_TRUNCATE_LINES,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_toggle_truncate_lines,
            aliases = listOf("перенос строк", "обрезать строки", "truncate", "wrap"),
            modes = EDITOR_BUFFER,
        ),
        MxCommand(
            id = WIDEN,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_widen,
            aliases = listOf("весь файл", "расширить"),
            modes = EDITOR_BUFFER,
        ),

        // ---- EDITOR-only ------------------------------------------------
        // S-059 FR-2/FR-4/FR-5/FR-6 (T-314): mark/region и kill-ring —
        // запасной вход, когда клавиатура без Ctrl/Alt (aliases — по смыслу).
        MxCommand(
            id = KILL_RING_SAVE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_kill_ring_save,
            aliases = listOf("копировать", "скопировать регион", "copy", "m-w"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = SET_MARK_COMMAND,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_set_mark_command,
            aliases = listOf("выделить", "начать выделение", "mark", "c-spc"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = YANK,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_yank,
            aliases = listOf("вставить", "вставка", "paste", "c-y"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = YANK_POP,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_yank_pop,
            aliases = listOf("история вставок", "предыдущая вставка", "yank-pop", "m-y"),
            modes = setOf(MxMode.EDITOR),
        ),
        // S-064 FR-8 (T-363/T-364): multiple-cursors — Emacs-имена пакета.
        // Четыре маркирующие команды + quit/toggle имеют клавиши (режим MC);
        // mark-next/previous-lines — только M-x (mxOnly, безрегионный путь).
        MxCommand(
            id = MC_EDIT_LINES,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_mc_edit_lines,
            aliases = listOf("курсоры на строках", "строки региона", "edit-lines", "c-s-c c-s-c"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = MC_MARK_NEXT,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_mc_mark_next,
            aliases = listOf("следующее вхождение", "mark-next", "c->"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = MC_MARK_PREVIOUS,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_mc_mark_previous,
            aliases = listOf("предыдущее вхождение", "mark-previous", "c-<"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = MC_MARK_ALL,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_mc_mark_all,
            aliases = listOf("все вхождения", "mark-all", "c-c c-<"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = MC_KEYBOARD_QUIT,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_mc_quit,
            aliases = listOf("выйти из курсоров", "mc-quit", "c-g"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = MC_MODE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_mc_mode,
            aliases = listOf("режим курсоров", "multiple-cursors", "mc-mode", "ret"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = MC_MARK_NEXT_LINES,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_mc_mark_next_lines,
            aliases = listOf("курсор на следующей строке", "mark-next-lines"),
            modes = setOf(MxMode.EDITOR),
            mxOnly = true, // S-064 FR-8: клавиши нет (безрегионный путь C->).
        ),
        MxCommand(
            id = MC_MARK_PREVIOUS_LINES,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_mc_mark_previous_lines,
            aliases = listOf("курсор на предыдущей строке", "mark-previous-lines"),
            modes = setOf(MxMode.EDITOR),
            mxOnly = true, // S-064 FR-8: клавиши нет.
        ),
        // S-043 FR-12 (T-255): активный timestamp сегодня в курсор (алиас
        // insert-date — emacs-имя org-time-stamp остаётся id).
        MxCommand(
            id = ORG_TIME_STAMP,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_time_stamp,
            aliases = listOf("дата", "вставить дату", "insert-date", "time-stamp"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = SAVE_BUFFER,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_save_buffer,
            aliases = listOf("сохранить"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = UNDO,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_undo,
            aliases = listOf("отменить", "отмена"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = UNDO_REDO,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_undo_redo,
            aliases = listOf("повторить", "вернуть"),
            modes = setOf(MxMode.EDITOR),
        ),
        // T-399: границы буфера через палитру — биндинги клавиш (`M-<`/`M->`)
        // остаются каноничными; движение run-once и в mc-режиме.
        MxCommand(
            id = BEGINNING_OF_BUFFER,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_beginning_of_buffer,
            aliases = listOf("начало буфера", "начало файла"),
            modes = setOf(MxMode.EDITOR),
        ),
        MxCommand(
            id = END_OF_BUFFER,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_end_of_buffer,
            aliases = listOf("конец буфера", "конец файла"),
            modes = setOf(MxMode.EDITOR),
        ),

        // ---- AGENDA-only ------------------------------------------------
        MxCommand(
            id = AGENDA_HELP,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_agenda_help,
            aliases = listOf("справка", "помощь"),
            modes = setOf(MxMode.AGENDA),
        ),
        // S-062 FR-2 (T-356): RET повестки — немедленная навигация к строке
        // под point (Kind.FILE, как isearch: без ожидания тапа).
        MxCommand(
            id = ORG_AGENDA_OPEN,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_org_agenda_open,
            aliases = listOf("открыть", "открыть строку", "перейти"),
            modes = setOf(MxMode.AGENDA),
        ),

        // ---- OCCUR-only: occur-edit (S-065 FR-1, T-368) ------------------
        MxCommand(
            id = OCCUR_EDIT_MODE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_occur_edit_mode,
            aliases = listOf("правка строк", "редактировать occur", "occur edit"),
            modes = setOf(MxMode.OCCUR),
        ),
        MxCommand(
            id = OCCUR_CEASE_EDIT,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_occur_cease_edit,
            aliases = listOf("применить правки", "применить"),
            modes = setOf(MxMode.OCCUR),
        ),
        MxCommand(
            id = OCCUR_ABORT_EDIT,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_occur_abort_edit,
            aliases = listOf("отменить правки occur", "отбросить правки"),
            modes = setOf(MxMode.OCCUR),
        ),
        MxCommand(
            id = OCCUR_MODE_GOTO_OCCURRENCE,
            kind = MxCommand.Kind.FILE,
            descriptionRes = R.string.mx_desc_occur_mode_goto_occurrence,
            aliases = listOf("к вхождению", "прыжок"),
            modes = setOf(MxMode.OCCUR),
        ),
    ).sortedWith(CANONICAL_ORDER)

    /** Commands of [mode], in canonical order (S-049 FR-2). */
    fun forMode(mode: MxMode): List<MxCommand> =
        REGISTRY.filter { command -> mode in command.modes }

    /**
     * Agenda-only entries: `agenda-help` (S-043 FR-13) + the S-062 keymap
     * commands `org-agenda-schedule`/`org-agenda-deadline`/`org-agenda-open`
     * (T-355/T-356).
     */
    val AGENDA_FILE: List<MxCommand> =
        REGISTRY.filter { it.modes == setOf(MxMode.AGENDA) }

    /**
     * `*Occur*`-only entries: the occur-edit quartet of S-065 FR-1 (T-368) —
     * the OCCUR counterpart of [AGENDA_FILE].
     */
    val OCCUR_FILE: List<MxCommand> =
        REGISTRY.filter { it.modes == setOf(MxMode.OCCUR) }

    /**
     * Commands of [all] matching [query] (FR-M3): fuzzy over the id **and** the
     * aliases, best score first. An empty query returns [all] in its order.
     */
    fun filter(all: List<MxCommand>, query: String): List<MxCommand> =
        FuzzyMatch.rank(all, query.trim()) { command ->
            listOf(command.id) + command.aliases
        }

    /** The command with [id] from the whole registry, or `null` (S-049 FR-2). */
    fun byId(id: String): MxCommand? =
        REGISTRY.firstOrNull { command -> command.id == id }

    /**
     * The agenda palette (S-038 FR-G2; S-041 FR-M1/M3; S-043 FR-13; S-044
     * FR-R2; S-045 FR-C2.1): the commands of [MxMode.AGENDA] while their live
     * callback exists. `agenda-help` while [helpAvailable]; `org-capture`
     * while [captureAvailable]; `list-buffers`/`switch-to-buffer` while the
     * route exposes them; the project-replace pair while
     * [projectReplaceAvailable]; `org-clocktable` while [clocktableAvailable].
     * `occur`/`kill-buffer` are not agenda commands (no current buffer).
     */
    fun forAgenda(
        captureAvailable: Boolean,
        listBuffersAvailable: Boolean = false,
        switchBufferAvailable: Boolean = false,
        helpAvailable: Boolean = true,
        projectReplaceAvailable: Boolean = false,
        clocktableAvailable: Boolean = false,
        headingAvailable: Boolean = false,
        clockOutAvailable: Boolean = false,
    ): List<MxCommand> = forMode(MxMode.AGENDA).filter { command ->
        when (command.id) {
            AGENDA_HELP -> helpAvailable
            LIST_BUFFERS -> listBuffersAvailable
            ORG_CAPTURE -> captureAvailable
            ORG_CLOCKTABLE -> clocktableAvailable
            ORG_CLOCK_OUT -> clockOutAvailable
            PROJECT_QUERY_REPLACE_REGEXP,
            PROJECT_REPLACE,
            -> projectReplaceAvailable
            SWITCH_TO_BUFFER -> switchBufferAvailable
            // S-051: the eight org actions run on a tapped agenda row.
            ORG_TODO,
            ORG_SCHEDULE,
            ORG_DEADLINE,
            ORG_ID_GET_CREATE,
            ORG_CLOCK_IN,
            ORG_REFILE,
            ORG_SET_PROPERTY,
            ORG_NARROW_TO_SUBTREE,
            -> headingAvailable
            // S-062 (T-355): `s`/`d` — планирование строки под point; нужен
            // тот же edit-колбэк (onSetPlanning), что pending-row группе.
            ORG_AGENDA_SCHEDULE,
            ORG_AGENDA_DEADLINE,
            -> headingAvailable
            // S-058 FR-5 (T-312): isearch по строкам повестки — всегда.
            ISEARCH_FORWARD -> true
            // S-062 (T-356): RET — открытие строки под point; onOpen жив
            // всегда (навигация, не edit-колбэк).
            ORG_AGENDA_OPEN -> true
            else -> false
        }
    }

    /**
     * The editor palette (S-038 §5.6; S-041; S-043; S-044; S-045; S-048;
     * S-066): the only file palette — heading commands under point plus
     * file/buffer actions and explicitly guarded temporary structural refusals.
     */
    fun forEditor(): List<MxCommand> = forMode(MxMode.EDITOR)

    /**
     * The `*Occur*` palette (S-041 FR-O9): `isearch-forward` + the three
     * buffer commands + the S-049 global commands + the S-065 occur-edit
     * quartet (14 entries).
     */
    fun forOccur(): List<MxCommand> = forMode(MxMode.OCCUR)

    /**
     * The `*Occur*` quick menu (S-041 FR-O9). S-049 FR-6 keeps its composition
     * as it was: only the four buffer commands, not the global palette
     * additions (the FAB palette carries those).
     */
    val QUICK_OCCUR: List<MxCommand> = forOccur().filter { command ->
        command.id == ISEARCH_FORWARD ||
            command.id == KILL_BUFFER ||
            command.id == LIST_BUFFERS ||
            command.id == SWITCH_TO_BUFFER
    }

    /**
     * The `*Clocktable*` palette (S-045 FR-C2.2; S-049 FR-4; S-052):
     * `isearch-forward`, the buffer commands, the global commands and the
     * global `org-clock-out` — 10 entries with the current mode set.
     */
    fun forClocktable(): List<MxCommand> = forMode(MxMode.CLOCKTABLE)

    /**
     * Палитра результатов поиска (S-058 FR-8, T-310): isearch, буферные
     * команды и список версий; org-команд и `occur` нет.
     */
    fun forSearch(): List<MxCommand> = forMode(MxMode.SEARCH)

    /**
     * Палитра просмотра версии (S-058 FR-8, T-310): isearch, буферные
     * команды; read-only снимок org-команд не принимает.
     */
    fun forVersion(): List<MxCommand> = forMode(MxMode.VERSION)
}
