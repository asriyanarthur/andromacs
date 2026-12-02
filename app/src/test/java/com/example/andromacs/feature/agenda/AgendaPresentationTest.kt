package com.example.andromacs.feature.agenda

import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSection
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the agenda view presentation (S-043 FR-13, T-249): week window
 * boundaries, the three view modes (composition/order), overdue anchored to
 * the real today. Pure app-layer code — core/parser is untouched.
 */
class AgendaPresentationTest {

    private val today = LocalDate.of(2026, 3, 10) // Tuesday

    private fun entry(
        title: String,
        due: LocalDate?,
        file: String = "a.org",
        line: Int = 1,
    ) = AgendaEntry(
        headline = title,
        filePath = file,
        startLine = line,
        dueDate = due,
        todoKeyword = "TODO",
        isOverdue = due?.isBefore(today) == true,
        isToday = due == today,
        isThisWeek = due != null && due.isAfter(today) && due.isBefore(today.plusDays(7)),
    )

    /** Model loaded with a widened window (offset +1): future week present. */
    private fun groups() = AgendaGroups(
        overdue = listOf(
            entry("Ancient", today.minusDays(30), line = 1),
            entry("LastWeek", today.minusDays(3), line = 2),
        ),
        today = listOf(entry("Today", today, line = 3)),
        thisWeek = listOf(
            entry("Tomorrow", today.plusDays(1), line = 4),
            entry("NextWeek", today.plusDays(8), line = 5),
        ),
        noDate = listOf(entry("Undated", null, line = 6)),
    )

    @Test
    fun `weekStart shifts by whole weeks`() {
        assertEquals(today, AgendaPresentation.weekStart(today, 0))
        assertEquals(today.plusDays(7), AgendaPresentation.weekStart(today, 1))
        assertEquals(today.minusDays(14), AgendaPresentation.weekStart(today, -2))
    }

    @Test
    fun `week mode at offset zero is the current WEEK model`() {
        val sections = AgendaPresentation.sections(
            groups(), AgendaViewMode.WEEK, weekOffset = 0, today = today,
        )
        assertEquals(
            listOf(
                AgendaSection.OVERDUE,
                AgendaSection.TODAY,
                AgendaSection.THIS_WEEK,
                AgendaSection.NO_DATE,
            ),
            sections.map { it.section },
        )
        // THIS_WEEK как загружено (без повторной фильтрации).
        assertEquals(
            listOf("Tomorrow", "NextWeek"),
            sections[2].entries.map { it.headline },
        )
    }

    @Test
    fun `empty sections are omitted`() {
        val sections = AgendaPresentation.sections(
            AgendaGroups(today = listOf(entry("Today", today))),
            AgendaViewMode.WEEK, weekOffset = 0, today = today,
        )
        assertEquals(listOf(AgendaSection.TODAY), sections.map { it.section })
    }

    @Test
    fun `forward offset shows only the shifted week window`() {
        val sections = AgendaPresentation.sections(
            groups(), AgendaViewMode.WEEK, weekOffset = 1, today = today,
        )
        val thisWeek = sections.first { it.section == AgendaSection.THIS_WEEK }
        // Окно [today+7, today+14): Tomorrow (today+1) вне окна.
        assertEquals(listOf("NextWeek"), thisWeek.entries.map { it.headline })
        // Просрочка и сегодня — от РЕАЛЬНОГО сегодня, не смещаются.
        assertEquals(2, sections.first { it.section == AgendaSection.OVERDUE }.count)
        assertEquals(1, sections.first { it.section == AgendaSection.TODAY }.count)
    }

    @Test
    fun `backward offset collects the past week from overdue`() {
        val sections = AgendaPresentation.sections(
            groups(), AgendaViewMode.WEEK, weekOffset = -1, today = today,
        )
        val thisWeek = sections.first { it.section == AgendaSection.THIS_WEEK }
        // Окно [today-7, today): LastWeek (today-3) внутри, Ancient (-30) вне.
        assertEquals(listOf("LastWeek"), thisWeek.entries.map { it.headline })
        // OVERDUE остаётся полным (свёрнут по умолчанию, T-130).
        assertEquals(2, sections.first { it.section == AgendaSection.OVERDUE }.count)
    }

    @Test
    fun `shifted week window boundaries are inclusive-exclusive`() {
        val groups = AgendaGroups(
            thisWeek = listOf(
                entry("Start", today.plusDays(7), line = 1),
                entry("EndMinus1", today.plusDays(13), line = 2),
                entry("End", today.plusDays(14), line = 3),
            ),
        )
        val sections = AgendaPresentation.sections(
            groups, AgendaViewMode.WEEK, weekOffset = 1, today = today,
        )
        val thisWeek = sections.first { it.section == AgendaSection.THIS_WEEK }
        assertEquals(listOf("Start", "EndMinus1"), thisWeek.entries.map { it.headline })
    }

    @Test
    fun `shifted week keeps deterministic date-file-line order`() {
        val groups = AgendaGroups(
            overdue = listOf(
                entry("B", today.minusDays(2), file = "b.org", line = 1),
                entry("A", today.minusDays(2), file = "a.org", line = 9),
                entry("Earlier", today.minusDays(4), file = "z.org", line = 1),
            ),
        )
        val sections = AgendaPresentation.sections(
            groups, AgendaViewMode.WEEK, weekOffset = -1, today = today,
        )
        val thisWeek = sections.first { it.section == AgendaSection.THIS_WEEK }
        assertEquals(listOf("Earlier", "A", "B"), thisWeek.entries.map { it.headline })
    }

    @Test
    fun `list mode ignores the week offset`() {
        val atZero = AgendaPresentation.sections(
            groups(), AgendaViewMode.LIST, weekOffset = 0, today = today,
        )
        val atPlusOne = AgendaPresentation.sections(
            groups(), AgendaViewMode.LIST, weekOffset = 1, today = today,
        )
        val atMinusOne = AgendaPresentation.sections(
            groups(), AgendaViewMode.LIST, weekOffset = -1, today = today,
        )
        // «Список» всегда показывает текущую неделю (NextWeek вне окна отсечён).
        for (sections in listOf(atZero, atPlusOne, atMinusOne)) {
            assertEquals(
                listOf("Tomorrow"),
                sections.first { it.section == AgendaSection.THIS_WEEK }.entries.map { it.headline },
            )
            assertEquals(4, sections.size)
        }
    }

    @Test
    fun `dates mode shows the week with overdue on today and hides undated`() {
        val groups = groups()
        val dateGroups = AgendaPresentation.dateGroups(
            groups, AgendaViewMode.DATES, weekOffset = 0, today = today,
        )
        // Окно недели: today … today+7; +8 вне окна.
        assertEquals(listOf(today, today.plusDays(1)), dateGroups.map { it.date })
        // T-275 (как org-agenda): просрочка — в дне сегодня, перед Today;
        // записи без даты не показываются.
        assertEquals(
            listOf("Ancient", "LastWeek", "Today"),
            dateGroups[0].entries.map { it.headline },
        )
        assertEquals(
            listOf("Tomorrow"),
            dateGroups[1].entries.map { it.headline },
        )
        // Секций в «Датах» нет.
        val sections = AgendaPresentation.sections(
            groups, AgendaViewMode.DATES, weekOffset = 0, today = today,
        )
        assertTrue(sections.isEmpty())
        assertTrue(dateGroups.flatMap { it.entries }.none { it.headline == "Undated" })
    }

    @Test
    fun `dates mode shifted forward shows only that week`() {
        val dateGroups = AgendaPresentation.dateGroups(
            groups(), AgendaViewMode.DATES, weekOffset = 1, today = today,
        )
        // Окно [today+7, today+14): только NextWeek (today+8); просрочки нет.
        assertEquals(listOf(today.plusDays(8)), dateGroups.map { it.date })
        assertEquals(listOf("NextWeek"), dateGroups.single().entries.map { it.headline })
    }

    @Test
    fun `dates mode shifted backward shows the past week under its dates`() {
        val dateGroups = AgendaPresentation.dateGroups(
            groups(), AgendaViewMode.DATES, weekOffset = -1, today = today,
        )
        // Окно [today-7, today): LastWeek (today-3); Ancient (-30) вне окна.
        assertEquals(listOf(today.minusDays(3)), dateGroups.map { it.date })
        assertEquals(listOf("LastWeek"), dateGroups.single().entries.map { it.headline })
    }

    @Test
    fun `dates mode without undated entries has no sections`() {
        val groups = AgendaGroups(today = listOf(entry("Today", today)))
        assertTrue(
            AgendaPresentation.sections(groups, AgendaViewMode.DATES, 0, today).isEmpty(),
        )
        assertEquals(
            1,
            AgendaPresentation.dateGroups(groups, AgendaViewMode.DATES, 0, today).size,
        )
    }

    @Test
    fun `date groups and sections are empty outside their modes`() {
        assertTrue(
            AgendaPresentation.dateGroups(groups(), AgendaViewMode.WEEK, 0, today).isEmpty(),
        )
        assertTrue(
            AgendaPresentation.dateGroups(groups(), AgendaViewMode.LIST, 0, today).isEmpty(),
        )
    }
}