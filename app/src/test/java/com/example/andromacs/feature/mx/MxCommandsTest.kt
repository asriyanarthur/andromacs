package com.example.andromacs.feature.mx

import com.example.andromacs.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the M-x command registry (S-038 TC-3, T-209).
 *
 * The registry is a plain object: no Android, no Compose — only ids, kinds,
 * description resources and the fuzzy filter over [MxCommands.ALL].
 */
class MxCommandsTest {

    @Test
    fun `the single registry holds every command with its modes`() {
        // S-049 FR-1/FR-2: one REGISTRY, one entry per command, modes as data.
        // S-059 (T-314): +set-mark-command/kill-ring-save/yank/yank-pop (35 → 39).
        // S-062 (T-355/T-356): +org-agenda-schedule/deadline/open (39 → 42).
        // S-064 (T-363/T-364): +8 multiple-cursors (42 → 50).
        // S-065 (T-368): +4 occur-edit (50 → 54).
        assertEquals(54, MxCommands.REGISTRY.size)
        assertEquals(
            MxCommands.REGISTRY.size,
            MxCommands.REGISTRY.map { command -> command.id }.distinct().size,
        )
        assertTrue(MxCommands.REGISTRY.all { command -> command.modes.isNotEmpty() })
        assertEquals(MxCommands.ALL, MxCommands.forMode(MxMode.OUTLINE))
        assertEquals(30, MxCommands.forMode(MxMode.OUTLINE).size)
        // S-059 (T-314): +4 mark/kill-ring команды (29 → 33).
        // S-064 (T-363/T-364): +8 multiple-cursors (33 → 41).
        assertEquals(41, MxCommands.forMode(MxMode.EDITOR).size)
        // S-058 FR-5 (T-312): +isearch-forward в палитре повестки (7 → 8).
        // S-062 (T-356): +org-agenda-open (RET, всегда) (8 → 9).
        assertEquals(9, MxCommands.forAgenda(true, true, true, true, true, true).size)
        // S-065 (T-368): +4 occur-edit в палитре *Occur* (10 → 14).
        assertEquals(14, MxCommands.forMode(MxMode.OCCUR).size)
        assertEquals(10, MxCommands.forMode(MxMode.CLOCKTABLE).size)
        // byId resolves the whole registry, including editor/agenda-only ids.
        MxCommands.REGISTRY.forEach { command ->
            assertEquals(command, MxCommands.byId(command.id))
        }
        // One canonical order in every mode: heading, then file/buffer, by id.
        MxMode.entries.forEach { mode ->
            val commands = MxCommands.forMode(mode)
            assertEquals(
                commands.sortedWith(
                    compareBy({ command -> command.kind }, { command -> command.id }),
                ),
                commands,
            )
        }
    }

    @Test
    fun `the outline registry has thirty commands, all ids unique`() {
        // T-096: org-export joined the FILE group (16 → 17).
        // T-236: org-id-get-create joined the HEADING group (17 → 18).
        // T-240 (S-041 FR-M1): occur/list-buffers/switch-to-buffer/kill-buffer
        // joined the FILE group (18 → 22).
        // T-255 (S-043 FR-9/FR-10): org-query/org-version-history (бывшие
        // ⋮-команды outline) joined the FILE group (22 → 24).
        // T-257 (S-044 FR-R2/FR-R3): project-replace/project-query-replace-regexp
        // joined the FILE group (24 → 26) — общий диспетчер agenda/outline/editor.
        // T-258 (S-045 FR-C2.1): org-clocktable joined the FILE group (26 → 27)
        // — общий диспетчер agenda/outline/editor.
        // T-265 (S-044 FR-R4): query-replace/query-replace-regexp moved from
        // EDITOR_FILE to the FILE group (27 → 29) — вход из outline.
        // T-281 (S-048 ред.): toggle-truncate-lines moved from EDITOR_FILE to
        // the FILE group (29 → 30) — режим нужен и в outline.
        assertEquals(30, MxCommands.ALL.size)
        assertEquals(9, MxCommands.HEADING.size)
        assertEquals(21, MxCommands.FILE.size)
        assertEquals(
            MxCommands.ALL.size,
            MxCommands.ALL.map { command -> command.id }.distinct().size,
        )
    }

    @Test
    fun `the order is heading commands first, then file commands`() {
        // FR-M3: heading group first, then file/navigation, each group by id.
        assertEquals(MxCommands.HEADING + MxCommands.FILE, MxCommands.ALL)
        assertEquals(MxCommands.HEADING, MxCommands.HEADING.sortedBy { it.id })
        assertEquals(MxCommands.FILE, MxCommands.FILE.sortedBy { it.id })
        assertTrue(MxCommands.HEADING.all { it.kind == MxCommand.Kind.HEADING })
        assertTrue(MxCommands.FILE.all { it.kind == MxCommand.Kind.FILE })
    }

    @Test
    fun `the schedule and deadline commands are heading commands of v1`() {
        assertEquals(MxCommand.Kind.HEADING, MxCommands.byId("org-schedule")?.kind)
        assertEquals(MxCommand.Kind.HEADING, MxCommands.byId("org-deadline")?.kind)
        assertEquals(
            MxCommands.ORG_SCHEDULE,
            MxCommands.filter(MxCommands.ALL, "sched").first().id,
        )
        assertEquals(
            MxCommands.ORG_DEADLINE,
            MxCommands.filter(MxCommands.ALL, "срок").first().id,
        )
    }

    @Test
    fun `org-export is a file command found by its russian alias`() {
        // T-096 (S-016 US-23): экспорт — файловая команда движка.
        assertEquals(MxCommand.Kind.FILE, MxCommands.byId("org-export")?.kind)
        assertEquals(
            MxCommands.ORG_EXPORT,
            MxCommands.filter(MxCommands.ALL, "экспорт").first().id,
        )
    }

    @Test
    fun `an empty query keeps the registry order`() {
        assertEquals(MxCommands.ALL, MxCommands.filter(MxCommands.ALL, ""))
    }

    @Test
    fun `hide puts outline-hide-suball first`() {
        val found = MxCommands.filter(MxCommands.ALL, "hide")

        assertEquals(MxCommands.OUTLINE_HIDE_SUBALL, found.first().id)
    }

    @Test
    fun `a russian alias finds the agenda`() {
        val found = MxCommands.filter(MxCommands.ALL, "повестка")

        assertEquals(listOf(MxCommands.ORG_AGENDA_LIST), found.map { it.id })
    }

    @Test
    fun `the russian alias of the collapse command finds it`() {
        val found = MxCommands.filter(MxCommands.ALL, "свернуть все")

        assertEquals(MxCommands.OUTLINE_HIDE_SUBALL, found.first().id)
    }

    @Test
    fun `an unmatched query yields nothing`() {
        assertEquals(emptyList<MxCommand>(), MxCommands.filter(MxCommands.ALL, "zzz"))
        assertEquals(emptyList<MxCommand>(), MxCommands.filter(MxCommands.ALL, "неттакой"))
    }

    @Test
    fun `filtering a subset keeps only that subset`() {
        // FR-T5: the screen passes the commands whose callbacks exist.
        val withoutNavigation = MxCommands.ALL.filter { command ->
            command.id != MxCommands.ORG_AGENDA_LIST && command.id != MxCommands.ORG_CAPTURE
        }

        assertEquals(28, withoutNavigation.size)
        assertTrue(MxCommands.filter(withoutNavigation, "повестка").isEmpty())
        assertEquals(
            listOf(MxCommands.ORG_CAPTURE),
            MxCommands.filter(withoutNavigation + MxCommands.byId(MxCommands.ORG_CAPTURE)!!, "capture")
                .map { command -> command.id },
        )
    }

    @Test
    fun `every command has a description and the aliases of FR-M5`() {
        assertTrue(MxCommands.ALL.all { command -> command.descriptionRes != 0 })
        val aliased = MxCommands.ALL.filter { command -> command.aliases.isNotEmpty() }
        assertEquals(MxCommands.ALL.size, aliased.size)
    }

    // ------------------------------------------------------------------
    // Ред. M47 (T-227): палитра agenda и быстрое меню outline (FR-G2/FR-G3)
    // ------------------------------------------------------------------

    @Test
    fun `forAgenda with capture available is agenda-help and org-capture`() {
        // Буферные колбэки по умолчанию false (ред. M54): состав без них —
        // agenda-help (T-249: справка переехала в M-x) + org-capture.
        val commands = MxCommands.forAgenda(captureAvailable = true)

        // S-062 (T-356): +org-agenda-open (RET — немедленная навигация).
        assertEquals(
            listOf(
                MxCommands.AGENDA_HELP,
                MxCommands.ISEARCH_FORWARD,
                MxCommands.ORG_AGENDA_OPEN,
                MxCommands.ORG_CAPTURE,
            ),
            commands.map { it.id },
        )
        assertTrue(commands.all { it.kind == MxCommand.Kind.FILE })
        // org-agenda-list скрыт (повестка уже открыта), строчные/файловые outline — нет.
        assertTrue(commands.none { it.id == MxCommands.ORG_AGENDA_LIST })
    }

    @Test
    fun `forAgenda without capture keeps only agenda-help`() {
        assertEquals(
            // S-058 FR-5 (T-312): +isearch-forward (всегда, без колбэка).
            // S-062 (T-356): +org-agenda-open (RET, всегда).
            listOf(MxCommands.AGENDA_HELP, MxCommands.ISEARCH_FORWARD, MxCommands.ORG_AGENDA_OPEN),
            MxCommands.forAgenda(captureAvailable = false).map { it.id },
        )
        // helpAvailable=false (прямые вызовы/тесты без справки) — остаётся
        // isearch + org-agenda-open (S-058 FR-5, T-312; S-062, T-356).
        assertEquals(
            listOf(MxCommands.ISEARCH_FORWARD, MxCommands.ORG_AGENDA_OPEN),
            MxCommands.forAgenda(captureAvailable = false, helpAvailable = false).map { it.id },
        )
    }

    @Test
    fun `agenda-help is an agenda-only FILE entry outside ALL`() {
        // T-249 (S-043 FR-13): кнопка «?» убрана — справка через M-x.
        // S-049 FR-2: byId ищет по всему REGISTRY, включая agenda-only запись.
        // S-062 (T-355/T-356): AGENDA_FILE = agenda-help + org-agenda-* (4),
        // канонический порядок реестра: HEADING-группа раньше FILE.
        assertEquals(
            listOf(
                MxCommands.ORG_AGENDA_DEADLINE,
                MxCommands.ORG_AGENDA_SCHEDULE,
                MxCommands.AGENDA_HELP,
                MxCommands.ORG_AGENDA_OPEN,
            ),
            MxCommands.AGENDA_FILE.map { it.id },
        )
        val command = MxCommands.byId(MxCommands.AGENDA_HELP)!!
        assertEquals(MxCommands.AGENDA_HELP, command.id)
        assertEquals(MxCommand.Kind.FILE, command.kind)
        assertEquals(R.string.mx_desc_agenda_help, command.descriptionRes)
        assertEquals(listOf("справка", "помощь"), command.aliases)
        assertTrue(MxCommands.ALL.none { it.id == MxCommands.AGENDA_HELP })
        assertEquals(command, MxCommands.byId(MxCommands.AGENDA_HELP))
        // Ищется по алиасу (FR-M5).
        assertEquals(
            MxCommands.AGENDA_HELP,
            MxCommands.filter(MxCommands.forAgenda(true), "справка").first().id,
        )
    }

    // ------------------------------------------------------------------
    // Ред. M54 (T-240, S-041 FR-M1): команды буферов — составы 22/12/3
    // ------------------------------------------------------------------

    @Test
    fun `forAgenda with headingAvailable is the fifteen S-051 commands in canonical order`() {
        val commands = MxCommands.forAgenda(
            captureAvailable = true,
            listBuffersAvailable = true,
            switchBufferAvailable = true,
            projectReplaceAvailable = true,
            clocktableAvailable = true,
            headingAvailable = true,
        )
        // S-062 (T-355/T-356): +org-agenda-deadline/schedule (HEADING, `d`/`s`)
        // и org-agenda-open (FILE, RET) — 16 → 19.
        assertEquals(
            listOf(
                MxCommands.ORG_AGENDA_DEADLINE,
                MxCommands.ORG_AGENDA_SCHEDULE,
                MxCommands.ORG_CLOCK_IN,
                MxCommands.ORG_DEADLINE,
                MxCommands.ORG_ID_GET_CREATE,
                MxCommands.ORG_NARROW_TO_SUBTREE,
                MxCommands.ORG_REFILE,
                MxCommands.ORG_SCHEDULE,
                MxCommands.ORG_SET_PROPERTY,
                MxCommands.ORG_TODO,
                MxCommands.AGENDA_HELP,
                MxCommands.ISEARCH_FORWARD,
                MxCommands.LIST_BUFFERS,
                MxCommands.ORG_AGENDA_OPEN,
                MxCommands.ORG_CAPTURE,
                MxCommands.ORG_CLOCKTABLE,
                MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
                MxCommands.PROJECT_REPLACE,
                MxCommands.SWITCH_TO_BUFFER,
            ),
            commands.map { it.id },
        )
        assertEquals(19, commands.size)
        assertEquals(
            List(10) { MxCommand.Kind.HEADING } + List(9) { MxCommand.Kind.FILE },
            commands.map { it.kind },
        )
        // S-052: the global clock-out; S-058 (T-312): +isearch-forward;
        // S-062 (T-355/T-356): +org-agenda-* (17 → 20).
        val withClockOut = MxCommands.forAgenda(
            captureAvailable = true,
            listBuffersAvailable = true,
            switchBufferAvailable = true,
            projectReplaceAvailable = true,
            clocktableAvailable = true,
            headingAvailable = true,
            clockOutAvailable = true,
        )
        assertEquals(20, withClockOut.size)
        assertTrue(withClockOut.any { it.id == MxCommands.ORG_CLOCK_OUT })
    }

    @Test
    fun `forAgenda with every callback is the seven commands of FR-M1 plus help, project and clocktable`() {
        val commands = MxCommands.forAgenda(
            captureAvailable = true,
            listBuffersAvailable = true,
            switchBufferAvailable = true,
            projectReplaceAvailable = true,
            clocktableAvailable = true,
        )

        // FR-M3: файловая группа по id; occur/kill-buffer скрыты (нет
        // текущего буфера на повестке, OQ-S041-7). agenda-help — первый (T-249);
        // org-clocktable (T-258) — между org-capture и проект-парой (T-257).
        // S-062 (T-356): +org-agenda-open (RET, всегда) — 8 → 9.
        assertEquals(
            listOf(
                MxCommands.AGENDA_HELP,
                MxCommands.ISEARCH_FORWARD,
                MxCommands.LIST_BUFFERS,
                MxCommands.ORG_AGENDA_OPEN,
                MxCommands.ORG_CAPTURE,
                MxCommands.ORG_CLOCKTABLE,
                MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
                MxCommands.PROJECT_REPLACE,
                MxCommands.SWITCH_TO_BUFFER,
            ),
            commands.map { it.id },
        )
        assertEquals(9, commands.size)
        assertTrue(commands.all { it.kind == MxCommand.Kind.FILE })
        assertTrue(commands.none { it.id == MxCommands.OCCUR })
        assertTrue(commands.none { it.id == MxCommands.KILL_BUFFER })
        // Каждый колбэк скрывает только свою команду (FR-T5).
        assertEquals(
            listOf(MxCommands.AGENDA_HELP, MxCommands.ISEARCH_FORWARD, MxCommands.ORG_AGENDA_OPEN, MxCommands.ORG_CAPTURE, MxCommands.SWITCH_TO_BUFFER),
            MxCommands.forAgenda(true, listBuffersAvailable = false, switchBufferAvailable = true)
                .map { it.id },
        )
        assertEquals(
            listOf(MxCommands.AGENDA_HELP, MxCommands.ISEARCH_FORWARD, MxCommands.LIST_BUFFERS, MxCommands.ORG_AGENDA_OPEN, MxCommands.ORG_CAPTURE),
            MxCommands.forAgenda(true, listBuffersAvailable = true, switchBufferAvailable = false)
                .map { it.id },
        )
        assertEquals(
            listOf(MxCommands.AGENDA_HELP, MxCommands.ISEARCH_FORWARD, MxCommands.LIST_BUFFERS, MxCommands.ORG_AGENDA_OPEN, MxCommands.SWITCH_TO_BUFFER),
            MxCommands.forAgenda(false, listBuffersAvailable = true, switchBufferAvailable = true)
                .map { it.id },
        )
        // Без проект-диспетчера (прямые вызовы/тесты) — прежние + org-agenda-open.
        assertEquals(6, MxCommands.forAgenda(true, true, true).size)
        // Без clocktable-диспетчера (прямые вызовы/тесты) — команда скрыта.
        assertTrue(MxCommands.forAgenda(true, true, true).none { it.id == MxCommands.ORG_CLOCKTABLE })
    }

    @Test
    fun `the buffer commands are FILE entries of ALL with the FR-M1 aliases`() {
        val expected = mapOf(
            MxCommands.OCCUR to listOf("оккур", "найти строки", "совпадения"),
            MxCommands.LIST_BUFFERS to listOf("буферы", "список буферов"),
            MxCommands.SWITCH_TO_BUFFER to listOf("переключить буфер", "буфер"),
            MxCommands.KILL_BUFFER to listOf("закрыть буфер", "убить буфер"),
        )
        expected.forEach { (id, aliases) ->
            val command = MxCommands.byId(id)
            assertEquals("byId resolves $id", id, command?.id)
            assertEquals(MxCommand.Kind.FILE, command?.kind)
            assertEquals(aliases, command?.aliases)
            assertTrue(command!!.descriptionRes != 0)
            assertTrue(command in MxCommands.FILE)
        }
        // Описания — строки ресурсов S-041 §7 (проверяются в UI-тестах).
        assertEquals(R.string.mx_desc_occur, MxCommands.byId(MxCommands.OCCUR)?.descriptionRes)
        assertEquals(
            R.string.mx_desc_list_buffers,
            MxCommands.byId(MxCommands.LIST_BUFFERS)?.descriptionRes,
        )
        assertEquals(
            R.string.mx_desc_switch_to_buffer,
            MxCommands.byId(MxCommands.SWITCH_TO_BUFFER)?.descriptionRes,
        )
        assertEquals(
            R.string.mx_desc_kill_buffer,
            MxCommands.byId(MxCommands.KILL_BUFFER)?.descriptionRes,
        )
    }

    @Test
    fun `fuzzy finds the buffer commands by the russian aliases`() {
        assertEquals(MxCommands.OCCUR, MxCommands.filter(MxCommands.ALL, "оккур").first().id)
        assertEquals(MxCommands.OCCUR, MxCommands.filter(MxCommands.ALL, "occur").first().id)
        assertEquals(
            MxCommands.OCCUR,
            MxCommands.filter(MxCommands.ALL, "найти строки").first().id,
        )
        assertEquals(
            MxCommands.LIST_BUFFERS,
            MxCommands.filter(MxCommands.ALL, "буферы").first().id,
        )
        assertEquals(
            MxCommands.LIST_BUFFERS,
            MxCommands.filter(MxCommands.ALL, "список буферов").first().id,
        )
        // «буф» — подпоследовательность всех буферных алиасов; короткий
        // алиас «буфер» (switch-to-buffer) выигрывает у «буферы» по длине.
        assertEquals(
            MxCommands.SWITCH_TO_BUFFER,
            MxCommands.filter(MxCommands.ALL, "буф").first().id,
        )
        assertEquals(
            MxCommands.SWITCH_TO_BUFFER,
            MxCommands.filter(MxCommands.ALL, "переключить буфер").first().id,
        )
        assertEquals(
            MxCommands.KILL_BUFFER,
            MxCommands.filter(MxCommands.ALL, "закрыть буфер").first().id,
        )
        assertEquals(
            MxCommands.KILL_BUFFER,
            MxCommands.filter(MxCommands.ALL, "убить буфер").first().id,
        )
        assertEquals(
            MxCommands.KILL_BUFFER,
            MxCommands.filter(MxCommands.ALL, "kill").first().id,
        )
    }

    @Test
    fun `the buffer commands do not change QUICK_OUTLINE`() {
        // AC-D2: быстрое меню левого свайпа — isearch + глобальная свёртка
        // (S-036 §17 FR-G4, T-378); буферные команды состав не меняют.
        assertEquals(
            listOf(
                MxCommands.ISEARCH_FORWARD,
                MxCommands.ORG_SHOW_SUBALL,
                MxCommands.OUTLINE_HIDE_SUBALL,
            ),
            MxCommands.QUICK_OUTLINE.map { it.id },
        )
        assertEquals(3, MxCommands.QUICK_OUTLINE.size)
    }

    @Test
    fun `quick outline menu is isearch-forward plus the fold-all pair`() {
        // S-036 §17 FR-G4 (T-378): isearch + «Развернуть/Свернуть все поддеревья».
        assertEquals(
            listOf(
                MxCommands.ISEARCH_FORWARD,
                MxCommands.ORG_SHOW_SUBALL,
                MxCommands.OUTLINE_HIDE_SUBALL,
            ),
            MxCommands.QUICK_OUTLINE.map { it.id },
        )
        assertTrue(MxCommands.QUICK_OUTLINE.all { it.kind == MxCommand.Kind.FILE })
        // Пункты берутся из реестра (те же объекты, что в палитре).
        assertEquals(MxCommands.byId(MxCommands.ISEARCH_FORWARD), MxCommands.QUICK_OUTLINE.first())
        assertEquals(MxCommands.byId(MxCommands.ORG_SHOW_SUBALL), MxCommands.QUICK_OUTLINE[1])
        assertEquals(MxCommands.byId(MxCommands.OUTLINE_HIDE_SUBALL), MxCommands.QUICK_OUTLINE[2])
    }

    // ------------------------------------------------------------------
    // Ред. M54 dogfood (T-242) / dogfood-2 (T-243, S-041 FR-O9/O10):
    // палитра/меню *Occur*; S-049 FR-4 добавляет глобальные команды.
    // ------------------------------------------------------------------

    @Test
    fun `forOccur is the buffer core plus the S-049 global commands and the S-065 occur-edit quartet by id`() {
        val commands = MxCommands.forOccur()

        // S-049 FR-4: isearch-forward + buffer core + global capture /
        // agenda / clocktable / project pair, файловая группа по id.
        // S-065 FR-1 (T-368): +квартет occur-edit (canonical order, по id).
        val ids = listOf(
            MxCommands.ISEARCH_FORWARD,
            MxCommands.KILL_BUFFER,
            MxCommands.LIST_BUFFERS,
            MxCommands.OCCUR_ABORT_EDIT,
            MxCommands.OCCUR_CEASE_EDIT,
            MxCommands.OCCUR_EDIT_MODE,
            MxCommands.OCCUR_MODE_GOTO_OCCURRENCE,
            MxCommands.ORG_AGENDA_LIST,
            MxCommands.ORG_CAPTURE,
            MxCommands.ORG_CLOCK_OUT,
            MxCommands.ORG_CLOCKTABLE,
            MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
            MxCommands.PROJECT_REPLACE,
            MxCommands.SWITCH_TO_BUFFER,
        )
        assertEquals(ids, commands.map { it.id })
        assertEquals(14, commands.size)
        assertTrue(commands.all { it.kind == MxCommand.Kind.FILE })
        // occur itself stays hidden (results are already on screen); heading
        // commands need a headline target and are not part of this palette.
        assertTrue(commands.none { it.id == MxCommands.OCCUR })
        assertTrue(commands.none { it.kind == MxCommand.Kind.HEADING })
        // Те же объекты реестра, что в остальных палитрах.
        assertEquals(ids.map { MxCommands.byId(it) }, commands)
        // У квартета есть клавиши — «только M-x» его не помечает.
        assertTrue(commands.none { it.mxOnly })
    }

    @Test
    fun `QUICK_OCCUR keeps the four buffer commands of S-041 FR-O9`() {
        // S-049 FR-6: the quick panel is not widened by the global additions
        // of the FAB palette.
        assertEquals(
            listOf(
                MxCommands.ISEARCH_FORWARD,
                MxCommands.KILL_BUFFER,
                MxCommands.LIST_BUFFERS,
                MxCommands.SWITCH_TO_BUFFER,
            ),
            MxCommands.QUICK_OCCUR.map { command -> command.id },
        )
    }

    @Test
    fun `forOccur does not change the fixed registries`() {
        // Запрет T-242: ALL=29 (ред. T-265: буферная пара в FILE); QUICK_OUTLINE=1
        // (ред. T-255: +org-query/org-version-history; ред. T-257:
        // +project-replace/-regexp; ред. T-258: +org-clocktable);
        // T-249: forAgenda=4 (agenda-help, S-043 FR-13; проект-пара — по
        // живому колбэку, T-257; clocktable — по живому колбэку, T-258);
        // T-254/T-255: forEditor=14 (+isearch-forward FR-5, +org-time-stamp FR-12);
        // T-256: forEditor=16 (+query-replace/query-replace-regexp, S-044 FR-R1);
        // T-257: forEditor=18 (+project-replace/project-query-replace-regexp);
        // T-258: forEditor=19 (+org-clocktable, S-045 FR-C2.1);
        // T-265: forEditor по-прежнему 19 (буферная пара переехала в ALL);
        // T-279: forEditor=20 (+toggle-truncate-lines, S-048 FR-1);
        // T-281: forEditor=20 (команда переехала в общий FILE).
        // S-049 FR-4: forOccur вырос до 9 (глобальные команды).
        // S-050: forEditor=29 (editor-паритет), ALL/forAgenda не изменились.
        // S-059 (T-314): forEditor=33 (+mark/kill-ring, только EDITOR).
        // S-064 (T-363/T-364): forEditor=41 (+multiple-cursors, только EDITOR).
        assertEquals(30, MxCommands.ALL.size)
        assertEquals(41, MxCommands.forEditor().size)
        // S-062 (T-356): +org-agenda-open (5 → 6).
        assertEquals(6, MxCommands.forAgenda(true, true, true).size)
        // S-036 §17 (T-378): QUICK_OUTLINE=3 (+пара глобальной свёртки).
        assertEquals(3, MxCommands.QUICK_OUTLINE.size)
        assertEquals(
            listOf(
                MxCommands.ISEARCH_FORWARD,
                MxCommands.ORG_SHOW_SUBALL,
                MxCommands.OUTLINE_HIDE_SUBALL,
            ),
            MxCommands.QUICK_OUTLINE.map { it.id },
        )
        // Буферное ядро + глобальные команды forOccur — подмножество ALL;
        // S-065 (T-368): квартет occur-edit — отдельные OCCUR-only записи.
        val occurEditIds = MxCommands.OCCUR_FILE.map { it.id }.toSet()
        assertEquals(4, occurEditIds.size)
        assertTrue(MxCommands.forOccur().filter { it.id !in occurEditIds }.all { it in MxCommands.ALL })
        assertEquals(occurEditIds, MxCommands.forOccur().map { it.id }.toSet() - MxCommands.ALL.map { it.id }.toSet())
    }

    @Test
    fun `fuzzy finds the occur palette commands by id and aliases`() {
        val occur = MxCommands.forOccur()
        // FR-O10 ред. dogfood-2: «Найти» (isearch-forward) ищется по алиасу.
        assertEquals(MxCommands.ISEARCH_FORWARD, MxCommands.filter(occur, "найти").first().id)
        assertEquals(MxCommands.ISEARCH_FORWARD, MxCommands.filter(occur, "isearch").first().id)
        assertEquals(MxCommands.KILL_BUFFER, MxCommands.filter(occur, "kill").first().id)
        assertEquals(MxCommands.LIST_BUFFERS, MxCommands.filter(occur, "буферы").first().id)
        assertEquals(MxCommands.SWITCH_TO_BUFFER, MxCommands.filter(occur, "буф").first().id)
        assertEquals(occur, MxCommands.filter(occur, ""))
        assertTrue(MxCommands.filter(occur, "org-todo").isEmpty())
        // S-065 (T-368): квартет ищется по id/алиасам.
        assertEquals(MxCommands.OCCUR_EDIT_MODE, MxCommands.filter(occur, "occur-edit-mode").first().id)
        assertEquals(MxCommands.OCCUR_CEASE_EDIT, MxCommands.filter(occur, "occur-cease").first().id)
        assertEquals(MxCommands.OCCUR_ABORT_EDIT, MxCommands.filter(occur, "occur-abort").first().id)
        assertEquals(
            MxCommands.OCCUR_MODE_GOTO_OCCURRENCE,
            MxCommands.filter(occur, "occur-mode-goto").first().id,
        )
    }

    @Test
    fun `the occur-edit quartet is OCCUR-only`() {
        // S-065 FR-1 (T-368): только палитра *Occur* (паттерн EDITOR_FILE/
        // AGENDA_FILE); прочие поверхности команду правки строк не получают.
        val quartet = setOf(
            MxCommands.OCCUR_EDIT_MODE,
            MxCommands.OCCUR_CEASE_EDIT,
            MxCommands.OCCUR_ABORT_EDIT,
            MxCommands.OCCUR_MODE_GOTO_OCCURRENCE,
        )
        assertEquals(quartet, MxCommands.OCCUR_FILE.map { it.id }.toSet())
        assertTrue(MxCommands.ALL.none { it.id in quartet })
        assertTrue(MxCommands.forEditor().none { it.id in quartet })
        assertTrue(MxCommands.forClocktable().none { it.id in quartet })
        assertTrue(MxCommands.forSearch().none { it.id in quartet })
        assertTrue(MxCommands.forVersion().none { it.id in quartet })
        assertTrue(MxCommands.forAgenda(true, true, true, true, true, true).none { it.id in quartet })
        // S-049 FR-6: правое меню не расширяется (как глобальными командами).
        assertTrue(MxCommands.QUICK_OCCUR.none { it.id in quartet })
        assertEquals(4, quartet.size)
    }

    // ------------------------------------------------------------------
    // Ред. M53 (T-235): палитра редактора (FR-E2) — ALL/forAgenda не меняются
    // ------------------------------------------------------------------

    @Test
    fun `forEditor is the forty-one S-050 S-059 S-064 commands in stable order`() {
        val commands = MxCommands.forEditor()

        // Ред. M54 (T-240): +occur/list-buffers/switch-to-buffer/kill-buffer;
        // ред. M57 (T-254, S-043 FR-5): +isearch-forward (inplace-поиск буфера);
        // ред. M57 (T-255, S-043 FR-12): +org-time-stamp (timestamp в курсор);
        // ред. M58 (T-256, S-044 FR-R1): +query-replace/query-replace-regexp;
        // ред. M58 (T-257, S-044 FR-R2): +project-replace/-regexp (общий
        // диспетчер зеркала); ред. M59 (T-258, S-045 FR-C2.1): +org-clocktable
        // (общий диспетчер отчёта времени); ред. S-048 (T-279):
        // +toggle-truncate-lines; FR-M3 — строчная группа, затем файловая по id.
        // S-064 (T-363/T-364): +8 multiple-cursors (mc/* и multiple-cursors-mode
        // встают между list-buffers и occur по id).
        assertEquals(
            listOf(
                MxCommands.ORG_CLOCK_IN,
                MxCommands.ORG_DEADLINE,
                MxCommands.ORG_ID_GET_CREATE,
                MxCommands.ORG_NARROW_TO_SUBTREE,
                MxCommands.ORG_REFILE,
                MxCommands.ORG_SCHEDULE,
                MxCommands.ORG_SET_PROPERTY,
                MxCommands.ORG_TODO,
                MxCommands.ISEARCH_FORWARD,
                MxCommands.KILL_BUFFER,
                MxCommands.KILL_RING_SAVE,
                MxCommands.LIST_BUFFERS,
                MxCommands.MC_EDIT_LINES,
                MxCommands.MC_KEYBOARD_QUIT,
                MxCommands.MC_MARK_ALL,
                MxCommands.MC_MARK_NEXT,
                MxCommands.MC_MARK_NEXT_LINES,
                MxCommands.MC_MARK_PREVIOUS,
                MxCommands.MC_MARK_PREVIOUS_LINES,
                MxCommands.MC_MODE,
                MxCommands.OCCUR,
                MxCommands.ORG_AGENDA_LIST,
                MxCommands.ORG_CAPTURE,
                MxCommands.ORG_CLOCK_OUT,
                MxCommands.ORG_CLOCKTABLE,
                MxCommands.ORG_EXPORT,
                MxCommands.ORG_TIME_STAMP,
                MxCommands.ORG_VERSION_HISTORY,
                MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
                MxCommands.PROJECT_REPLACE,
                MxCommands.QUERY_REPLACE,
                MxCommands.QUERY_REPLACE_REGEXP,
                MxCommands.SAVE_BUFFER,
                MxCommands.SET_MARK_COMMAND,
                MxCommands.SWITCH_TO_BUFFER,
                MxCommands.TOGGLE_TRUNCATE_LINES,
                MxCommands.UNDO,
                MxCommands.UNDO_REDO,
                MxCommands.WIDEN,
                MxCommands.YANK,
                MxCommands.YANK_POP,
            ),
            commands.map { it.id },
        )
        // S-059 (T-314): +4 mark/kill-ring (29 → 33); S-064: +8 mc (33 → 41).
        assertEquals(41, commands.size)
        // Строчные — из реестра outline (те же объекты), файловые editor-only
        // и widen — kind FILE.
        assertEquals(
            List(8) { MxCommand.Kind.HEADING },
            commands.take(8).map { it.kind },
        )
        assertTrue(commands.drop(8).all { it.kind == MxCommand.Kind.FILE })
        assertEquals(MxCommands.byId(MxCommands.ORG_TODO), commands[7])
        assertEquals(MxCommands.byId(MxCommands.YANK_POP), commands.last())
        // Буферные команды — те же объекты реестра (byId ищет ALL).
        assertEquals(MxCommands.byId(MxCommands.OCCUR), commands[20])
        assertEquals(MxCommands.byId(MxCommands.KILL_BUFFER), commands[9])
        // isearch-forward — общий объект реестра (S-043 FR-5).
        assertEquals(MxCommands.byId(MxCommands.ISEARCH_FORWARD), commands[8])
        // org-time-stamp — editor-only запись EDITOR_FILE (S-043 FR-12).
        // S-059: kill-ring-save вставился в FILE-группу (сдвиг индексов на 1);
        // S-064: +8 mc-записей перед occur (сдвиг ещё на 8).
        assertEquals(MxCommands.ORG_TIME_STAMP, commands[26].id)
        assertTrue(commands[26] in MxCommands.EDITOR_FILE)
        // org-clocktable — общая запись реестра (S-045 FR-C2.1).
        assertEquals(MxCommands.byId(MxCommands.ORG_CLOCKTABLE), commands[24])
    }

    @Test
    fun `editor-only entries do not change ALL or forAgenda`() {
        // FR-E2: состав outline (30, ред. T-281) и agenda (4 при живых
        // колбэках без проект-диспетчера, T-249/T-257) зафиксирован;
        // editor-only записи в них не попадают.
        assertEquals(30, MxCommands.ALL.size)
        assertEquals(9, MxCommands.HEADING.size)
        assertEquals(21, MxCommands.FILE.size)
        assertEquals(
            listOf(MxCommands.AGENDA_HELP, MxCommands.ISEARCH_FORWARD, MxCommands.ORG_AGENDA_OPEN, MxCommands.ORG_CAPTURE),
            MxCommands.forAgenda(captureAvailable = true).map { it.id },
        )
        val editorOnly = listOf(
            MxCommands.ORG_TIME_STAMP,
            MxCommands.SAVE_BUFFER,
            MxCommands.UNDO,
            MxCommands.UNDO_REDO,
        )
        assertTrue(MxCommands.ALL.none { it.id in editorOnly })
        assertTrue(MxCommands.forAgenda(true, true, true).none { it.id in editorOnly })
        // S-048 ред. T-281: toggle-truncate-lines — общая FILE-команда
        // (outline + редактор), но НЕ editor-only и НЕ на повестке.
        assertTrue(MxCommands.TOGGLE_TRUNCATE_LINES in MxCommands.ALL.map { it.id })
        assertTrue(MxCommands.TOGGLE_TRUNCATE_LINES in MxCommands.forEditor().map { it.id })
        assertTrue(MxCommands.EDITOR_FILE.none { it.id == MxCommands.TOGGLE_TRUNCATE_LINES })
        assertTrue(
            MxCommands.forAgenda(true, true, true)
                .none { it.id == MxCommands.TOGGLE_TRUNCATE_LINES },
        )
        // T-265: буферная пара больше НЕ editor-only — она в FILE/ALL.
        listOf(MxCommands.QUERY_REPLACE, MxCommands.QUERY_REPLACE_REGEXP).forEach { id ->
            assertTrue(id, MxCommands.byId(id) in MxCommands.FILE)
            assertTrue(id, MxCommands.byId(id) in MxCommands.forEditor())
            assertTrue(id, MxCommands.EDITOR_FILE.none { it.id == id })
        }
        // editor-only записи — kind FILE с описаниями и алиасами FR-E2/FR-12.
        // S-059 (T-314): +4 mark/kill-ring команды (4 → 8).
        // S-064 (T-363/T-364): +8 multiple-cursors (8 → 16).
        assertEquals(16, MxCommands.EDITOR_FILE.size)
        assertTrue(MxCommands.EDITOR_FILE.all { it.kind == MxCommand.Kind.FILE })
        assertTrue(MxCommands.EDITOR_FILE.all { it.descriptionRes != 0 && it.aliases.isNotEmpty() })
        val byId = MxCommands.EDITOR_FILE.associateBy { it.id }
        assertEquals(listOf("сохранить"), byId[MxCommands.SAVE_BUFFER]?.aliases)
        assertEquals(listOf("отменить", "отмена"), byId[MxCommands.UNDO]?.aliases)
        assertEquals(listOf("повторить", "вернуть"), byId[MxCommands.UNDO_REDO]?.aliases)
        // T-281: алиасы общей команды — в записи FILE.
        assertEquals(
            listOf("перенос строк", "обрезать строки", "truncate", "wrap"),
            MxCommands.byId(MxCommands.TOGGLE_TRUNCATE_LINES)?.aliases,
        )
        assertEquals(
            listOf("дата", "вставить дату", "insert-date", "time-stamp"),
            byId[MxCommands.ORG_TIME_STAMP]?.aliases,
        )
    }

    @Test
    fun `fuzzy finds the editor commands by id and russian aliases`() {
        val editor = MxCommands.forEditor()

        assertEquals(MxCommands.ORG_TODO, MxCommands.filter(editor, "todo").first().id)
        assertEquals(MxCommands.ORG_SCHEDULE, MxCommands.filter(editor, "sched").first().id)
        assertEquals(MxCommands.SAVE_BUFFER, MxCommands.filter(editor, "сохр").first().id)
        assertEquals(MxCommands.UNDO, MxCommands.filter(editor, "отмен").first().id)
        assertEquals(MxCommands.UNDO_REDO, MxCommands.filter(editor, "повтор").first().id)
        assertEquals(MxCommands.WIDEN, MxCommands.filter(editor, "widen").first().id)
        // S-043 FR-5 (T-254): isearch-forward ищется по алиасу find/найти.
        assertEquals(MxCommands.ISEARCH_FORWARD, MxCommands.filter(editor, "find").first().id)
        assertEquals(MxCommands.ISEARCH_FORWARD, MxCommands.filter(editor, "найти").first().id)
        // S-048 FR-1a (T-279): toggle-truncate-lines — по id и алиасам.
        assertEquals(
            MxCommands.TOGGLE_TRUNCATE_LINES,
            MxCommands.filter(editor, "truncate").first().id,
        )
        assertEquals(
            MxCommands.TOGGLE_TRUNCATE_LINES,
            MxCommands.filter(editor, "перенос").first().id,
        )
        assertEquals(
            MxCommands.TOGGLE_TRUNCATE_LINES,
            MxCommands.filter(editor, "wrap").first().id,
        )
        // Пустой запрос — весь состав в стабильном порядке.
        assertEquals(editor, MxCommands.filter(editor, ""))
        assertTrue(MxCommands.filter(editor, "неттакой").isEmpty())
    }

    // ------------------------------------------------------------------
    // S-058 FR-8 (T-310): read-only палитры поиска и версии
    // ------------------------------------------------------------------

    @Test
    fun `search and version palettes carry only buffer commands`() {
        // Канонический порядок: обе палитры — isearch + три буферные команды.
        val expected = listOf(
            MxCommands.ISEARCH_FORWARD,
            MxCommands.KILL_BUFFER,
            MxCommands.LIST_BUFFERS,
            MxCommands.SWITCH_TO_BUFFER,
        )
        assertEquals(expected, MxCommands.forSearch().map { it.id })
        assertEquals(expected, MxCommands.forVersion().map { it.id })
        // Никаких org-команд и occur (read-only снимок).
        val forbidden = setOf(
            MxCommands.OCCUR,
            MxCommands.ORG_TODO,
            MxCommands.ORG_CAPTURE,
            MxCommands.ORG_AGENDA_LIST,
            MxCommands.ORG_REFILE,
            MxCommands.SET_MARK_COMMAND,
            MxCommands.YANK,
        )
        assertTrue(MxCommands.forSearch().none { it.id in forbidden })
        assertTrue(MxCommands.forVersion().none { it.id in forbidden })
        // Составы пяти существующих режимов не изменились.
        assertEquals(30, MxCommands.ALL.size)
        assertEquals(41, MxCommands.forEditor().size)
        // S-065 (T-368): *Occur* + квартет occur-edit (10 → 14).
        assertEquals(14, MxCommands.forOccur().size)
        assertEquals(10, MxCommands.forClocktable().size)
    }

    @Test
    fun `the outline palette does not leak editor-only commands`() {
        // «сохр» в outline не должен находить save-buffer (его там нет).
        assertTrue(MxCommands.filter(MxCommands.ALL, "save-buffer").isEmpty())
        assertTrue(MxCommands.filter(MxCommands.ALL, "undo").isEmpty())
    }

    // ------------------------------------------------------------------
    // Ред. T-236 (S-009 §18 FR-ID7): org-id-get-create в реестре
    // ------------------------------------------------------------------

    @Test
    fun `org-id-get-create is a heading command found by its russian aliases`() {
        assertEquals(MxCommand.Kind.HEADING, MxCommands.byId(MxCommands.ORG_ID_GET_CREATE)?.kind)
        assertEquals(
            listOf("ид", "идентификатор", "айди"),
            MxCommands.byId(MxCommands.ORG_ID_GET_CREATE)?.aliases,
        )
        assertEquals(
            MxCommands.ORG_ID_GET_CREATE,
            MxCommands.filter(MxCommands.ALL, "ид").first().id,
        )
        assertEquals(
            MxCommands.ORG_ID_GET_CREATE,
            MxCommands.filter(MxCommands.ALL, "идентификатор").first().id,
        )
        assertEquals(
            MxCommands.ORG_ID_GET_CREATE,
            MxCommands.filter(MxCommands.ALL, "айди").first().id,
        )
        assertEquals(
            MxCommands.ORG_ID_GET_CREATE,
            MxCommands.filter(MxCommands.ALL, "org-id").first().id,
        )
    }

    @Test
    fun `forEditor finds org-id-get-create and keeps agenda untouched`() {
        val editor = MxCommands.forEditor()

        assertEquals(MxCommands.ORG_ID_GET_CREATE, MxCommands.filter(editor, "ид").first().id)
        assertEquals(
            MxCommands.ORG_ID_GET_CREATE,
            MxCommands.filter(editor, "идентификатор").first().id,
        )
        assertEquals(MxCommands.byId(MxCommands.ORG_ID_GET_CREATE), editor[2])
        // forAgenda/QUICK_OUTLINE не меняются (T-236; T-249: +agenda-help;
        // S-062/T-356: +org-agenda-open; S-036 §17/T-378: QUICK_OUTLINE=3).
        assertEquals(
            listOf(MxCommands.AGENDA_HELP, MxCommands.ISEARCH_FORWARD, MxCommands.ORG_AGENDA_OPEN, MxCommands.ORG_CAPTURE),
            MxCommands.forAgenda(captureAvailable = true).map { it.id },
        )
        assertEquals(
            listOf(
                MxCommands.ISEARCH_FORWARD,
                MxCommands.ORG_SHOW_SUBALL,
                MxCommands.OUTLINE_HIDE_SUBALL,
            ),
            MxCommands.QUICK_OUTLINE.map { it.id },
        )
    }

    // ------------------------------------------------------------------
    // Ред. M57 (T-255, S-043 FR-9/FR-10): бывшие ⋮-команды outline в реестре
    // ------------------------------------------------------------------

    @Test
    fun `org-query and org-version-history are FILE entries of ALL with aliases`() {
        // FR-9: «Emacs-запрос…» и «История версий» переехали из ⋮-меню в M-x.
        assertEquals(MxCommand.Kind.FILE, MxCommands.byId(MxCommands.ORG_QUERY)?.kind)
        assertEquals(MxCommand.Kind.FILE, MxCommands.byId(MxCommands.ORG_VERSION_HISTORY)?.kind)
        assertEquals(R.string.mx_desc_org_query, MxCommands.byId(MxCommands.ORG_QUERY)?.descriptionRes)
        assertEquals(
            R.string.mx_desc_org_version_history,
            MxCommands.byId(MxCommands.ORG_VERSION_HISTORY)?.descriptionRes,
        )
        assertTrue(MxCommands.byId(MxCommands.ORG_QUERY)!! in MxCommands.FILE)
        assertTrue(MxCommands.byId(MxCommands.ORG_VERSION_HISTORY)!! in MxCommands.FILE)
        // Алиасы (в т.ч. emacs-имя/английское «versions»/«engine-query»).
        assertEquals(
            MxCommands.ORG_QUERY,
            MxCommands.filter(MxCommands.ALL, "запрос").first().id,
        )
        assertEquals(
            MxCommands.ORG_QUERY,
            MxCommands.filter(MxCommands.ALL, "engine-query").first().id,
        )
        assertEquals(
            MxCommands.ORG_VERSION_HISTORY,
            MxCommands.filter(MxCommands.ALL, "версии").first().id,
        )
        assertEquals(
            MxCommands.ORG_VERSION_HISTORY,
            MxCommands.filter(MxCommands.ALL, "versions").first().id,
        )
    }

    @Test
    fun `org-time-stamp is an editor-only FILE entry found by insert-date alias`() {
        // FR-12: alias insert-date (emacs-имя org-time-stamp остаётся id).
        val command = MxCommands.EDITOR_FILE.first { it.id == MxCommands.ORG_TIME_STAMP }
        assertEquals(MxCommand.Kind.FILE, command.kind)
        assertEquals(R.string.mx_desc_org_time_stamp, command.descriptionRes)
        assertTrue(command in MxCommands.forEditor())
        // В outline/agenda палитре команды нет (editor-only).
        assertTrue(MxCommands.ALL.none { it.id == MxCommands.ORG_TIME_STAMP })
        assertTrue(MxCommands.forAgenda(true, true, true).none { it.id == MxCommands.ORG_TIME_STAMP })
        assertEquals(
            MxCommands.ORG_TIME_STAMP,
            MxCommands.filter(MxCommands.forEditor(), "insert-date").first().id,
        )
        assertEquals(
            MxCommands.ORG_TIME_STAMP,
            MxCommands.filter(MxCommands.forEditor(), "дата").first().id,
        )
        assertEquals(
            MxCommands.ORG_TIME_STAMP,
            MxCommands.filter(MxCommands.forEditor(), "time-stamp").first().id,
        )
    }

    // ------------------------------------------------------------------
    // Ред. M58 (T-256, S-044 FR-R1/FR-R3) + T-265 (FR-R4): буферная пара —
    // общая FILE-пара outline/editor (вход из outline открывает редактор)
    // ------------------------------------------------------------------

    @Test
    fun `query-replace pair is a shared FILE entry replace-string aliases query-replace`() {
        val literal = MxCommands.byId(MxCommands.QUERY_REPLACE)
        val regexp = MxCommands.byId(MxCommands.QUERY_REPLACE_REGEXP)
        assertEquals(MxCommand.Kind.FILE, literal?.kind)
        assertEquals(MxCommand.Kind.FILE, regexp?.kind)
        assertEquals(R.string.mx_desc_query_replace, literal?.descriptionRes)
        assertEquals(R.string.mx_desc_query_replace_regexp, regexp?.descriptionRes)
        // T-265: пара видна в outline (ALL) и в редакторе (forEditor), но НЕ
        // editor-only; agenda её не показывает (там нет текущего буфера).
        assertTrue(literal!! in MxCommands.FILE)
        assertTrue(regexp!! in MxCommands.FILE)
        assertTrue(literal in MxCommands.forEditor())
        assertTrue(regexp in MxCommands.forEditor())
        assertTrue(MxCommands.EDITOR_FILE.none { it.id == MxCommands.QUERY_REPLACE })
        assertTrue(MxCommands.EDITOR_FILE.none { it.id == MxCommands.QUERY_REPLACE_REGEXP })
        assertTrue(MxCommands.forAgenda(true, true, true).none { it.id == MxCommands.QUERY_REPLACE })
        assertTrue(
            MxCommands.forAgenda(true, true, true)
                .none { it.id == MxCommands.QUERY_REPLACE_REGEXP },
        )
        // AC-1: запрос «replace»/«замена» в outline видит ВСЕ четыре команды
        // замены (проектная и буферная пары).
        listOf("replace", "замена").forEach { query ->
            val ids = MxCommands.filter(MxCommands.ALL, query).map { it.id }
            assertTrue(
                "$query: $ids",
                ids.containsAll(
                    listOf(
                        MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
                        MxCommands.PROJECT_REPLACE,
                        MxCommands.QUERY_REPLACE,
                        MxCommands.QUERY_REPLACE_REGEXP,
                    ),
                ),
            )
        }
        // FR-R3: алиас replace-string ведёт на query-replace (отдельной
        // no-confirm команды нет); русские алиасы ищут обе команды.
        assertEquals(
            MxCommands.QUERY_REPLACE,
            MxCommands.filter(MxCommands.forEditor(), "replace-string").first().id,
        )
        assertEquals(
            MxCommands.QUERY_REPLACE,
            MxCommands.filter(MxCommands.ALL, "заменить").first().id,
        )
        assertEquals(
            MxCommands.QUERY_REPLACE_REGEXP,
            MxCommands.filter(MxCommands.forEditor(), "query-replace-regexp").first().id,
        )
        assertEquals(
            MxCommands.QUERY_REPLACE_REGEXP,
            MxCommands.filter(MxCommands.ALL, "замена regex").first().id,
        )
    }

    // ------------------------------------------------------------------
    // Ред. M58 (T-257, S-044 FR-R2/FR-R3): проект-замена — общий диспетчер
    // ------------------------------------------------------------------

    @Test
    fun `project-replace pair is shared by outline, editor and agenda`() {
        val literal = MxCommands.byId(MxCommands.PROJECT_REPLACE)
        val regexp = MxCommands.byId(MxCommands.PROJECT_QUERY_REPLACE_REGEXP)
        assertEquals(MxCommand.Kind.FILE, literal?.kind)
        assertEquals(MxCommand.Kind.FILE, regexp?.kind)
        assertEquals(R.string.mx_desc_project_replace, literal?.descriptionRes)
        assertEquals(R.string.mx_desc_project_query_replace_regexp, regexp?.descriptionRes)
        // Общий диспетчер:outline (ALL), редактор (forEditor) и повестка
        // (forAgenda при живом колбэке) показывают обе команды.
        assertTrue(literal in MxCommands.ALL)
        assertTrue(regexp in MxCommands.ALL)
        assertTrue(literal in MxCommands.forEditor())
        assertTrue(regexp in MxCommands.forEditor())
        val agenda = MxCommands.forAgenda(true, true, true, projectReplaceAvailable = true)
        assertTrue(literal in agenda)
        assertTrue(regexp in agenda)
        // Без проект-диспетчера повестка их не показывает (FR-T5).
        assertTrue(MxCommands.forAgenda(true, true, true).none { it.id == MxCommands.PROJECT_REPLACE })
        // Русские алиасы ищут команды (FR-M5).
        assertEquals(
            MxCommands.PROJECT_REPLACE,
            MxCommands.filter(MxCommands.ALL, "замена в проекте").first().id,
        )
        assertEquals(
            MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
            MxCommands.filter(MxCommands.ALL, "project-query-replace-regexp").first().id,
        )
    }

    // ------------------------------------------------------------------
    // Ред. M57 (T-255, S-043 FR-10): аудит полноты — на каждом экране реестр
    // совпадает с набором живых диспетчеров (нет мёртвых пунктов и нет команд
    // с диспетчером вне реестра). Диспетчеры живут в Compose-экранах; здесь
    // зафиксированы их id-наборы (зеркало when-веток runMxCommand/mxFileCommand).
    // ------------------------------------------------------------------

    /** FILE-диспетчер outline (OutlineScreen.mxFileCommand). */
    private val outlineFileDispatchers = setOf(
        MxCommands.ORG_CLOCK_OUT,
        MxCommands.OUTLINE_HIDE_SUBALL,
        MxCommands.ORG_SHOW_SUBALL,
        MxCommands.WIDEN,
        MxCommands.ISEARCH_FORWARD,
        MxCommands.ORG_MATCH_SPARSE_TREE,
        MxCommands.ORG_QUERY,
        MxCommands.ORG_VERSION_HISTORY,
        MxCommands.ORG_AGENDA_LIST,
        MxCommands.ORG_CAPTURE,
        MxCommands.ORG_EXPORT,
        MxCommands.OCCUR,
        MxCommands.LIST_BUFFERS,
        MxCommands.SWITCH_TO_BUFFER,
        MxCommands.KILL_BUFFER,
        MxCommands.PROJECT_REPLACE,
        MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
        // T-265 (S-044 FR-R4): буферная пара — вход из outline в редактор.
        MxCommands.QUERY_REPLACE,
        MxCommands.QUERY_REPLACE_REGEXP,
        MxCommands.ORG_CLOCKTABLE,
        // S-048 ред. T-281: общая команда outline + редактор.
        MxCommands.TOGGLE_TRUNCATE_LINES,
    )

    /** HEADING-диспетчер outline (OutlineScreen.mxHeadingCommand). */
    private val outlineHeadingDispatchers = setOf(
        MxCommands.ORG_TODO,
        MxCommands.ORG_CLOCK_IN,
        MxCommands.ORG_REFILE,
        MxCommands.ORG_SET_PROPERTY,
        MxCommands.ORG_ID_GET_CREATE,
        MxCommands.ORG_NARROW_TO_SUBTREE,
        MxCommands.ORG_CYCLE,
        MxCommands.ORG_SCHEDULE,
        MxCommands.ORG_DEADLINE,
    )

    /** Диспетчер редактора (EditorScreen.runMxCommand). */
    private val editorDispatchers = setOf(
        MxCommands.SAVE_BUFFER,
        MxCommands.UNDO,
        MxCommands.UNDO_REDO,
        MxCommands.ISEARCH_FORWARD,
        MxCommands.WIDEN,
        MxCommands.OCCUR,
        MxCommands.LIST_BUFFERS,
        MxCommands.SWITCH_TO_BUFFER,
        MxCommands.KILL_BUFFER,
        MxCommands.ORG_TODO,
        MxCommands.ORG_ID_GET_CREATE,
        MxCommands.ORG_SCHEDULE,
        MxCommands.ORG_DEADLINE,
        MxCommands.ORG_TIME_STAMP,
        MxCommands.QUERY_REPLACE,
        MxCommands.QUERY_REPLACE_REGEXP,
        MxCommands.PROJECT_REPLACE,
        MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
        MxCommands.ORG_CLOCKTABLE,
        // S-048 FR-1 (T-279): toggle-truncate-lines.
        MxCommands.TOGGLE_TRUNCATE_LINES,
        // S-050: editor parity (local + cross-screen + export).
        MxCommands.ORG_NARROW_TO_SUBTREE,
        MxCommands.ORG_CLOCK_IN,
        MxCommands.ORG_CLOCK_OUT,
        MxCommands.ORG_REFILE,
        MxCommands.ORG_SET_PROPERTY,
        MxCommands.ORG_VERSION_HISTORY,
        MxCommands.ORG_AGENDA_LIST,
        MxCommands.ORG_CAPTURE,
        MxCommands.ORG_EXPORT,
        // S-059 (T-314): mark/region + kill-ring (запасной вход M-x).
        MxCommands.SET_MARK_COMMAND,
        MxCommands.KILL_RING_SAVE,
        MxCommands.YANK,
        MxCommands.YANK_POP,
        // S-064 FR-8 (T-363/T-364): multiple-cursors (клавиши + M-x).
        MxCommands.MC_EDIT_LINES,
        MxCommands.MC_MARK_NEXT,
        MxCommands.MC_MARK_PREVIOUS,
        MxCommands.MC_MARK_ALL,
        MxCommands.MC_KEYBOARD_QUIT,
        MxCommands.MC_MODE,
        MxCommands.MC_MARK_NEXT_LINES,
        MxCommands.MC_MARK_PREVIOUS_LINES,
    )

    /** Диспетчер повестки (AgendaScreen onCommand). */
    private val agendaDispatchers = setOf(
        MxCommands.AGENDA_HELP,
        // S-058 FR-5 (T-312): isearch по строкам повестки.
        MxCommands.ISEARCH_FORWARD,
        MxCommands.LIST_BUFFERS,
        MxCommands.SWITCH_TO_BUFFER,
        MxCommands.ORG_CAPTURE,
        MxCommands.PROJECT_REPLACE,
        MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
        MxCommands.ORG_CLOCKTABLE,
        // S-051: pending-row org actions.
        MxCommands.ORG_TODO,
        MxCommands.ORG_SCHEDULE,
        MxCommands.ORG_DEADLINE,
        MxCommands.ORG_ID_GET_CREATE,
        MxCommands.ORG_CLOCK_IN,
        MxCommands.ORG_REFILE,
        MxCommands.ORG_SET_PROPERTY,
        MxCommands.ORG_NARROW_TO_SUBTREE,
        // S-062 (T-355/T-356): keymap-команды на строке под point.
        MxCommands.ORG_AGENDA_SCHEDULE,
        MxCommands.ORG_AGENDA_DEADLINE,
        MxCommands.ORG_AGENDA_OPEN,
        // S-052: global clock-out.
        MxCommands.ORG_CLOCK_OUT,
    )

    /** Диспетчер *Occur* (OccurScreen.runMxCommand; S-049 FR-4; S-065 FR-1). */
    private val occurDispatchers = setOf(
        MxCommands.ISEARCH_FORWARD,
        MxCommands.KILL_BUFFER,
        MxCommands.LIST_BUFFERS,
        MxCommands.ORG_AGENDA_LIST,
        MxCommands.ORG_CAPTURE,
        MxCommands.ORG_CLOCK_OUT,
        MxCommands.ORG_CLOCKTABLE,
        MxCommands.PROJECT_REPLACE,
        MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
        MxCommands.SWITCH_TO_BUFFER,
        // S-065 FR-1 (T-368): occur-edit квартет.
        MxCommands.OCCUR_EDIT_MODE,
        MxCommands.OCCUR_CEASE_EDIT,
        MxCommands.OCCUR_ABORT_EDIT,
        MxCommands.OCCUR_MODE_GOTO_OCCURRENCE,
    )

    /** Диспетчер *Clocktable* (ClocktableScreen.runMxCommand; S-049 FR-4). */
    private val clocktableDispatchers = setOf(
        MxCommands.ISEARCH_FORWARD,
        MxCommands.KILL_BUFFER,
        MxCommands.LIST_BUFFERS,
        MxCommands.ORG_AGENDA_LIST,
        MxCommands.ORG_CAPTURE,
        MxCommands.ORG_CLOCK_OUT,
        MxCommands.ORG_CLOCKTABLE,
        MxCommands.PROJECT_REPLACE,
        MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
        MxCommands.SWITCH_TO_BUFFER,
    )

    @Test
    fun `outline registry matches the live dispatchers exactly`() {
        val dispatchers = outlineFileDispatchers + outlineHeadingDispatchers
        val registry = MxCommands.ALL.map { it.id }.toSet()
        // Каждая команда реестра имеет диспетчер (нет мёртвых пунктов) …
        assertTrue(
            "registry ids without a dispatcher: ${registry - dispatchers}",
            registry.all { it in dispatchers },
        )
        // … и каждый диспетчер зарегистрирован (нет команд вне реестра).
        assertTrue(
            "dispatcher ids missing from the registry: ${dispatchers - registry}",
            dispatchers.all { it in registry },
        )
        assertEquals(dispatchers, registry)
        // Быстрое меню — подмножество диспетчеров outline.
        assertTrue(MxCommands.QUICK_OUTLINE.all { it.id in dispatchers })
    }

    @Test
    fun `editor registry matches the live dispatchers exactly`() {
        val registry = MxCommands.forEditor().map { it.id }.toSet()
        assertTrue(
            "editor registry ids without a dispatcher: ${registry - editorDispatchers}",
            registry.all { it in editorDispatchers },
        )
        assertTrue(
            "editor dispatcher ids missing from the registry: ${editorDispatchers - registry}",
            editorDispatchers.all { it in registry },
        )
        assertEquals(editorDispatchers, registry)
    }

    @Test
    fun `agenda registry matches the live dispatchers exactly`() {
        val registry = MxCommands.forAgenda(
            true,
            true,
            true,
            projectReplaceAvailable = true,
            clocktableAvailable = true,
            headingAvailable = true,
            clockOutAvailable = true,
        ).map { it.id }.toSet()
        assertEquals(agendaDispatchers, registry)
        // Без колбэков палитра — подмножество диспетчеров (мёртвых пунктов нет).
        assertTrue(MxCommands.forAgenda(false).all { it.id in agendaDispatchers })
    }

    @Test
    fun `occur registry matches the live dispatchers exactly`() {
        val registry = MxCommands.forOccur().map { it.id }.toSet()
        assertEquals(occurDispatchers, registry)
        assertTrue(MxCommands.QUICK_OCCUR.all { it.id in occurDispatchers })
    }

    // ------------------------------------------------------------------
    // Ред. M59 (T-258, S-045 FR-C2): org-clocktable — общий диспетчер и
    // палитра *Clocktable*
    // ------------------------------------------------------------------

    @Test
    fun `org-clocktable is a shared FILE entry found by its aliases`() {
        val command = MxCommands.byId(MxCommands.ORG_CLOCKTABLE)
        assertEquals(MxCommand.Kind.FILE, command?.kind)
        assertEquals(R.string.mx_desc_org_clocktable, command?.descriptionRes)
        assertEquals(
            listOf("таблица времени", "клоктебл", "clocktable", "время"),
            command?.aliases,
        )
        // Общий диспетчер: outline (ALL), редактор (forEditor), повестка
        // (forAgenda при живом колбэке), *Occur* (S-049 FR-4) и сам буфер
        // *Clocktable*.
        assertTrue(command!! in MxCommands.ALL)
        assertTrue(command in MxCommands.forEditor())
        assertTrue(command in MxCommands.forAgenda(true, clocktableAvailable = true))
        assertTrue(command in MxCommands.forOccur())
        assertTrue(command in MxCommands.forClocktable())
        // Без диспетчера повестка команду не показывает (FR-T5).
        assertTrue(MxCommands.forAgenda(true).none { it.id == MxCommands.ORG_CLOCKTABLE })
        // Алиасы ищут команду (FR-M5).
        assertEquals(
            MxCommands.ORG_CLOCKTABLE,
            MxCommands.filter(MxCommands.ALL, "таблица времени").first().id,
        )
        assertEquals(
            MxCommands.ORG_CLOCKTABLE,
            MxCommands.filter(MxCommands.ALL, "clocktable").first().id,
        )
    }

    @Test
    fun `forClocktable is the buffer core plus the S-049 global commands`() {
        val commands = MxCommands.forClocktable()

        // S-049 FR-4 + S-052: buffer core + isearch + global commands.
        assertEquals(
            listOf(
                MxCommands.ISEARCH_FORWARD,
                MxCommands.KILL_BUFFER,
                MxCommands.LIST_BUFFERS,
                MxCommands.ORG_AGENDA_LIST,
                MxCommands.ORG_CAPTURE,
                MxCommands.ORG_CLOCK_OUT,
                MxCommands.ORG_CLOCKTABLE,
                MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
                MxCommands.PROJECT_REPLACE,
                MxCommands.SWITCH_TO_BUFFER,
            ),
            commands.map { it.id },
        )
        assertEquals(10, commands.size)
        assertTrue(commands.all { it.kind == MxCommand.Kind.FILE })
        // Строчные команды неприменимы к статичному отчёту; isearch — S-052.
        assertTrue(commands.none { it.kind == MxCommand.Kind.HEADING })
        assertTrue(commands.any { it.id == MxCommands.ISEARCH_FORWARD })
        // Те же объекты реестра, что в палитре outline.
        assertTrue(commands.all { it in MxCommands.ALL })
    }

    @Test
    fun `clocktable registry matches the live dispatchers exactly`() {
        val registry = MxCommands.forClocktable().map { it.id }.toSet()
        assertEquals(clocktableDispatchers, registry)
    }
}
