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
    fun `v1 has sixteen commands, all ids unique`() {
        assertEquals(16, MxCommands.ALL.size)
        assertEquals(8, MxCommands.HEADING.size)
        assertEquals(8, MxCommands.FILE.size)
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

        assertEquals(14, withoutNavigation.size)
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
}
