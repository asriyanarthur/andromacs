package com.example.andromacs.core.parser

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Agenda mode/section selection tests (T-039). */
class AgendaViewTest {

    private val entry = AgendaEntry(
        headline = "Task",
        filePath = "a.org",
        startLine = 1,
        dueDate = LocalDate.of(2026, 3, 1),
        todoKeyword = "TODO",
        isOverdue = false,
        isToday = true,
        isThisWeek = true,
    )

    private val groups = AgendaGroups(
        overdue = listOf(entry.copy(headline = "Overdue")),
        today = listOf(entry.copy(headline = "Today")),
        thisWeek = listOf(entry.copy(headline = "Week")),
        noDate = listOf(entry.copy(headline = "No date")),
    )

    @Test
    fun `today mode shows overdue and today only`() {
        val sections = AgendaView.sections(groups, AgendaMode.TODAY)

        assertEquals(
            listOf(AgendaSection.OVERDUE, AgendaSection.TODAY),
            sections.map { it.section },
        )
        assertEquals(listOf(1, 1), sections.map { it.count })
    }

    @Test
    fun `week mode shows all four sections in order`() {
        val sections = AgendaView.sections(groups, AgendaMode.WEEK)

        assertEquals(
            listOf(
                AgendaSection.OVERDUE,
                AgendaSection.TODAY,
                AgendaSection.THIS_WEEK,
                AgendaSection.NO_DATE,
            ),
            sections.map { it.section },
        )
    }

    @Test
    fun `no_date mode shows only no_date section`() {
        val sections = AgendaView.sections(groups, AgendaMode.NO_DATE)

        assertEquals(
            listOf(AgendaSection.NO_DATE),
            sections.map { it.section },
        )
        assertEquals(listOf(1), sections.map { it.count })
    }

    @Test
    fun `empty sections are omitted`() {
        val emptyWeek = AgendaGroups(today = listOf(entry))

        assertEquals(
            listOf(AgendaSection.TODAY),
            AgendaView.sections(emptyWeek, AgendaMode.WEEK).map { it.section },
        )
    }

    @Test
    fun `empty groups produce no sections`() {
        assertTrue(AgendaView.sections(AgendaGroups(), AgendaMode.TODAY).isEmpty())
        assertTrue(AgendaView.sections(AgendaGroups(), AgendaMode.WEEK).isEmpty())
        assertTrue(AgendaView.sections(AgendaGroups(), AgendaMode.NO_DATE).isEmpty())
    }
}
