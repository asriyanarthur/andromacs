package com.example.andromacs.feature.mx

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
    fun `the registry has eighteen commands, all ids unique`() {
        // T-096: org-export joined the FILE group (16 → 17).
        // T-236: org-id-get-create joined the HEADING group (17 → 18).
        assertEquals(18, MxCommands.ALL.size)
        assertEquals(9, MxCommands.HEADING.size)
        assertEquals(9, MxCommands.FILE.size)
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

        assertEquals(16, withoutNavigation.size)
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
    fun `forAgenda with capture available is only org-capture`() {
        val commands = MxCommands.forAgenda(captureAvailable = true)

        assertEquals(listOf(MxCommands.ORG_CAPTURE), commands.map { it.id })
        assertEquals(MxCommand.Kind.FILE, commands.single().kind)
        // org-agenda-list скрыт (повестка уже открыта), строчные/файловые outline — нет.
        assertTrue(commands.none { it.id == MxCommands.ORG_AGENDA_LIST })
        assertTrue(commands.all { it.kind == MxCommand.Kind.FILE })
    }

    @Test
    fun `forAgenda without capture is empty`() {
        assertEquals(emptyList<MxCommand>(), MxCommands.forAgenda(captureAvailable = false))
    }

    @Test
    fun `quick outline menu is the single isearch-forward command`() {
        assertEquals(listOf(MxCommands.ISEARCH_FORWARD), MxCommands.QUICK_OUTLINE.map { it.id })
        assertEquals(MxCommand.Kind.FILE, MxCommands.QUICK_OUTLINE.single().kind)
        // Пункт берётся из реестра (тот же объект, что в палитре).
        assertEquals(MxCommands.byId(MxCommands.ISEARCH_FORWARD), MxCommands.QUICK_OUTLINE.single())
    }

    // ------------------------------------------------------------------
    // Ред. M53 (T-235): палитра редактора (FR-E2) — ALL/forAgenda не меняются
    // ------------------------------------------------------------------

    @Test
    fun `forEditor is the eight commands of FR-E2 in stable order`() {
        val commands = MxCommands.forEditor()

        assertEquals(
            listOf(
                MxCommands.ORG_DEADLINE,
                MxCommands.ORG_ID_GET_CREATE,
                MxCommands.ORG_SCHEDULE,
                MxCommands.ORG_TODO,
                MxCommands.SAVE_BUFFER,
                MxCommands.UNDO,
                MxCommands.UNDO_REDO,
                MxCommands.WIDEN,
            ),
            commands.map { it.id },
        )
        assertEquals(8, commands.size)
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
    }

    @Test
    fun `editor-only entries do not change ALL or forAgenda`() {
        // FR-E2: состав outline (18, ред. T-236) и agenda (1) зафиксирован.
        assertEquals(18, MxCommands.ALL.size)
        assertEquals(9, MxCommands.HEADING.size)
        assertEquals(9, MxCommands.FILE.size)
        assertEquals(
            listOf(MxCommands.ORG_CAPTURE),
            MxCommands.forAgenda(captureAvailable = true).map { it.id },
        )
        val editorOnly = listOf(MxCommands.SAVE_BUFFER, MxCommands.UNDO, MxCommands.UNDO_REDO)
        assertTrue(MxCommands.ALL.none { it.id in editorOnly })
        assertTrue(MxCommands.forAgenda(true).none { it.id in editorOnly })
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
        // forAgenda/QUICK_OUTLINE не меняются (T-236).
        assertEquals(
            listOf(MxCommands.ORG_CAPTURE),
            MxCommands.forAgenda(captureAvailable = true).map { it.id },
        )
        assertEquals(listOf(MxCommands.ISEARCH_FORWARD), MxCommands.QUICK_OUTLINE.map { it.id })
    }
}
