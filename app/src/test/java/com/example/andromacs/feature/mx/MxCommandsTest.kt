package com.example.andromacs.feature.mx

import com.example.andromacs.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun `the registry has twenty-two commands, all ids unique`() {
        // T-096: org-export joined the FILE group (16 → 17).
        // T-236: org-id-get-create joined the HEADING group (17 → 18).
        // T-240 (S-041 FR-M1): occur/list-buffers/switch-to-buffer/kill-buffer
        // joined the FILE group (18 → 22).
        assertEquals(22, MxCommands.ALL.size)
        assertEquals(9, MxCommands.HEADING.size)
        assertEquals(13, MxCommands.FILE.size)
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

        assertEquals(20, withoutNavigation.size)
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

        assertEquals(listOf(MxCommands.AGENDA_HELP, MxCommands.ORG_CAPTURE), commands.map { it.id })
        assertTrue(commands.all { it.kind == MxCommand.Kind.FILE })
        // org-agenda-list скрыт (повестка уже открыта), строчные/файловые outline — нет.
        assertTrue(commands.none { it.id == MxCommands.ORG_AGENDA_LIST })
    }

    @Test
    fun `forAgenda without capture keeps only agenda-help`() {
        assertEquals(
            listOf(MxCommands.AGENDA_HELP),
            MxCommands.forAgenda(captureAvailable = false).map { it.id },
        )
        // helpAvailable=false (прямые вызовы/тесты без справки) — палитра пуста.
        assertEquals(
            emptyList<MxCommand>(),
            MxCommands.forAgenda(captureAvailable = false, helpAvailable = false),
        )
    }

    @Test
    fun `agenda-help is an agenda-only FILE entry outside ALL`() {
        // T-249 (S-043 FR-13): кнопка «?» убрана — справка через M-x.
        val command = MxCommands.AGENDA_FILE.single()
        assertEquals(MxCommands.AGENDA_HELP, command.id)
        assertEquals(MxCommand.Kind.FILE, command.kind)
        assertEquals(R.string.mx_desc_agenda_help, command.descriptionRes)
        assertEquals(listOf("справка", "помощь"), command.aliases)
        assertTrue(MxCommands.ALL.none { it.id == MxCommands.AGENDA_HELP })
        assertNull(MxCommands.byId(MxCommands.AGENDA_HELP))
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
    fun `forAgenda with every callback is the four commands of FR-M1 plus help`() {
        val commands = MxCommands.forAgenda(
            captureAvailable = true,
            listBuffersAvailable = true,
            switchBufferAvailable = true,
        )

        // FR-M3: файловая группа по id; occur/kill-buffer скрыты (нет
        // текущего буфера на повестке, OQ-S041-7). agenda-help — первый (T-249).
        assertEquals(
            listOf(
                MxCommands.AGENDA_HELP,
                MxCommands.LIST_BUFFERS,
                MxCommands.ORG_CAPTURE,
                MxCommands.SWITCH_TO_BUFFER,
            ),
            commands.map { it.id },
        )
        assertEquals(4, commands.size)
        assertTrue(commands.all { it.kind == MxCommand.Kind.FILE })
        assertTrue(commands.none { it.id == MxCommands.OCCUR })
        assertTrue(commands.none { it.id == MxCommands.KILL_BUFFER })
        // Каждый колбэк скрывает только свою команду (FR-T5).
        assertEquals(
            listOf(MxCommands.AGENDA_HELP, MxCommands.ORG_CAPTURE, MxCommands.SWITCH_TO_BUFFER),
            MxCommands.forAgenda(true, listBuffersAvailable = false, switchBufferAvailable = true)
                .map { it.id },
        )
        assertEquals(
            listOf(MxCommands.AGENDA_HELP, MxCommands.LIST_BUFFERS, MxCommands.ORG_CAPTURE),
            MxCommands.forAgenda(true, listBuffersAvailable = true, switchBufferAvailable = false)
                .map { it.id },
        )
        assertEquals(
            listOf(MxCommands.AGENDA_HELP, MxCommands.LIST_BUFFERS, MxCommands.SWITCH_TO_BUFFER),
            MxCommands.forAgenda(false, listBuffersAvailable = true, switchBufferAvailable = true)
                .map { it.id },
        )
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
        // AC-D2: быстрое меню левого свайпа — прежний единственный isearch.
        assertEquals(listOf(MxCommands.ISEARCH_FORWARD), MxCommands.QUICK_OUTLINE.map { it.id })
        assertEquals(1, MxCommands.QUICK_OUTLINE.size)
    }

    @Test
    fun `quick outline menu is the single isearch-forward command`() {
        assertEquals(listOf(MxCommands.ISEARCH_FORWARD), MxCommands.QUICK_OUTLINE.map { it.id })
        assertEquals(MxCommand.Kind.FILE, MxCommands.QUICK_OUTLINE.single().kind)
        // Пункт берётся из реестра (тот же объект, что в палитре).
        assertEquals(MxCommands.byId(MxCommands.ISEARCH_FORWARD), MxCommands.QUICK_OUTLINE.single())
    }

    // ------------------------------------------------------------------
    // Ред. M54 dogfood (T-242) / dogfood-2 (T-243, S-041 FR-O9/O10):
    // палитра/меню *Occur* — 4 команды (isearch-forward + 3 buffer)
    // ------------------------------------------------------------------

    @Test
    fun `forOccur is isearch-forward plus the three buffer commands by id`() {
        val commands = MxCommands.forOccur()

        // FR-O9 ред. dogfood-2: isearch-forward/kill-buffer/list-buffers/
        // switch-to-buffer, файловая группа по id.
        assertEquals(
            listOf(
                MxCommands.ISEARCH_FORWARD,
                MxCommands.KILL_BUFFER,
                MxCommands.LIST_BUFFERS,
                MxCommands.SWITCH_TO_BUFFER,
            ),
            commands.map { it.id },
        )
        assertEquals(4, commands.size)
        assertTrue(commands.all { it.kind == MxCommand.Kind.FILE })
        // Org-команды и occur неприменимы к *Occur* (нет файла/заголовков).
        assertTrue(commands.none { it.id == MxCommands.OCCUR })
        assertTrue(commands.none { it.id.startsWith("org-") })
        assertTrue(commands.none { it.kind == MxCommand.Kind.HEADING })
        // Те же объекты реестра, что в палитре outline (byId ищет ALL).
        assertEquals(MxCommands.byId(MxCommands.ISEARCH_FORWARD), commands[0])
        assertEquals(MxCommands.byId(MxCommands.KILL_BUFFER), commands[1])
        assertEquals(MxCommands.byId(MxCommands.LIST_BUFFERS), commands[2])
        assertEquals(MxCommands.byId(MxCommands.SWITCH_TO_BUFFER), commands[3])
    }

    @Test
    fun `QUICK_OCCUR mirrors forOccur`() {
        assertEquals(MxCommands.forOccur(), MxCommands.QUICK_OCCUR)
        assertEquals(4, MxCommands.QUICK_OCCUR.size)
    }

    @Test
    fun `forOccur does not change the fixed registries`() {
        // Запрет T-242: ALL=22 / QUICK_OUTLINE=1; T-249: forAgenda=4
        // (agenda-help добавлен, S-043 FR-13); T-254: forEditor=13
        // (+isearch-forward, S-043 FR-5).
        assertEquals(22, MxCommands.ALL.size)
        assertEquals(13, MxCommands.forEditor().size)
        assertEquals(4, MxCommands.forAgenda(true, true, true).size)
        assertEquals(1, MxCommands.QUICK_OUTLINE.size)
        assertEquals(listOf(MxCommands.ISEARCH_FORWARD), MxCommands.QUICK_OUTLINE.map { it.id })
        // forOccur — подмножество ALL, новых записей реестра не добавляет.
        assertTrue(MxCommands.forOccur().all { it in MxCommands.ALL })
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
    }

    // ------------------------------------------------------------------
    // Ред. M53 (T-235): палитра редактора (FR-E2) — ALL/forAgenda не меняются
    // ------------------------------------------------------------------

    @Test
    fun `forEditor is the thirteen commands of FR-E2 plus S-041 and isearch in stable order`() {
        val commands = MxCommands.forEditor()

        // Ред. M54 (T-240): +occur/list-buffers/switch-to-buffer/kill-buffer;
        // ред. M57 (T-254, S-043 FR-5): +isearch-forward (inplace-поиск буфера);
        // FR-M3 — строчная группа, затем файловая по id.
        assertEquals(
            listOf(
                MxCommands.ORG_DEADLINE,
                MxCommands.ORG_ID_GET_CREATE,
                MxCommands.ORG_SCHEDULE,
                MxCommands.ORG_TODO,
                MxCommands.ISEARCH_FORWARD,
                MxCommands.KILL_BUFFER,
                MxCommands.LIST_BUFFERS,
                MxCommands.OCCUR,
                MxCommands.SAVE_BUFFER,
                MxCommands.SWITCH_TO_BUFFER,
                MxCommands.UNDO,
                MxCommands.UNDO_REDO,
                MxCommands.WIDEN,
            ),
            commands.map { it.id },
        )
        assertEquals(13, commands.size)
        // Строчные — из реестра outline (те же объекты), файловые editor-only
        // и widen — kind FILE.
        assertEquals(
            listOf(
                MxCommand.Kind.HEADING,
                MxCommand.Kind.HEADING,
                MxCommand.Kind.HEADING,
                MxCommand.Kind.HEADING,
            ),
            commands.take(4).map { it.kind },
        )
        assertTrue(commands.drop(4).all { it.kind == MxCommand.Kind.FILE })
        assertEquals(MxCommands.byId(MxCommands.ORG_TODO), commands[3])
        assertEquals(MxCommands.byId(MxCommands.WIDEN), commands.last())
        // Буферные команды — те же объекты реестра (byId ищет ALL).
        assertEquals(MxCommands.byId(MxCommands.OCCUR), commands[7])
        assertEquals(MxCommands.byId(MxCommands.KILL_BUFFER), commands[5])
        // isearch-forward — общий объект реестра (S-043 FR-5).
        assertEquals(MxCommands.byId(MxCommands.ISEARCH_FORWARD), commands[4])
    }

    @Test
    fun `editor-only entries do not change ALL or forAgenda`() {
        // FR-E2: состав outline (22, ред. M54) и agenda (4 при живых колбэках,
        // T-249) зафиксирован; editor-only записи в них не попадают.
        assertEquals(22, MxCommands.ALL.size)
        assertEquals(9, MxCommands.HEADING.size)
        assertEquals(13, MxCommands.FILE.size)
        assertEquals(
            listOf(MxCommands.AGENDA_HELP, MxCommands.ORG_CAPTURE),
            MxCommands.forAgenda(captureAvailable = true).map { it.id },
        )
        val editorOnly = listOf(MxCommands.SAVE_BUFFER, MxCommands.UNDO, MxCommands.UNDO_REDO)
        assertTrue(MxCommands.ALL.none { it.id in editorOnly })
        assertTrue(MxCommands.forAgenda(true, true, true).none { it.id in editorOnly })
        // editor-only записи — kind FILE с описаниями и алиасами FR-E2.
        assertEquals(3, MxCommands.EDITOR_FILE.size)
        assertTrue(MxCommands.EDITOR_FILE.all { it.kind == MxCommand.Kind.FILE })
        assertTrue(MxCommands.EDITOR_FILE.all { it.descriptionRes != 0 && it.aliases.isNotEmpty() })
        assertEquals(listOf("сохранить"), MxCommands.EDITOR_FILE[0].aliases)
        assertEquals(listOf("отменить", "отмена"), MxCommands.EDITOR_FILE[1].aliases)
        assertEquals(listOf("повторить", "вернуть"), MxCommands.EDITOR_FILE[2].aliases)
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
        // Пустой запрос — весь состав в стабильном порядке.
        assertEquals(editor, MxCommands.filter(editor, ""))
        assertTrue(MxCommands.filter(editor, "неттакой").isEmpty())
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
        assertEquals(MxCommands.byId(MxCommands.ORG_ID_GET_CREATE), editor[1])
        // forAgenda/QUICK_OUTLINE не меняются (T-236; T-249: +agenda-help).
        assertEquals(
            listOf(MxCommands.AGENDA_HELP, MxCommands.ORG_CAPTURE),
            MxCommands.forAgenda(captureAvailable = true).map { it.id },
        )
        assertEquals(listOf(MxCommands.ISEARCH_FORWARD), MxCommands.QUICK_OUTLINE.map { it.id })
    }
}
